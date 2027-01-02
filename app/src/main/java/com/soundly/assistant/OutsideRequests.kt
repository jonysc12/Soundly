package com.soundly.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import com.soundly.MainActivity
import com.soundly.R
import com.soundly.ai.SoundlyCatalog
import com.soundly.ai.chat.ChatCommand
import com.soundly.ai.chat.MusicTarget
import com.soundly.ai.chat.SoundlyChatAgent
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.player.PlaybackManager
import com.soundly.ui.widgets.WidgetDestination
import com.soundly.ui.widgets.WidgetLaunchRequests
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Lo que se está abriendo desde fuera, o por qué no se pudo. Lo enseña la pantalla principal. */
data class OutsideNotice(@param:StringRes val text: Int, val isError: Boolean)

/**
 * Todo lo que pide música desde fuera de la app pasa por aquí: el asistente del teléfono, un enlace de YouTube o un
 * archivo de audio abierto en otra aplicación. Siempre acaba igual: empieza a sonar.
 */
@Singleton
@OptIn(UnstableApi::class)
class OutsideRequests @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playback: PlaybackManager,
    private val catalog: SoundlyCatalog,
    private val musicRepository: MusicRepository,
    private val sharedAudio: SharedAudio,
    private val agent: dagger.Lazy<SoundlyChatAgent>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var opening: Job? = null

    // ── Lo que llega a la pantalla ───────────────────────────────────────────

    /** Cumple un encargo de [intentFor]; los demás no son para aquí. */
    fun accept(intent: Intent?) {
        if (intent == null || !isRequest(intent)) return
        // Al girar la pantalla o volver desde recientes llega el mismo encargo, y ya se cumplió.
        intent.action = Intent.ACTION_MAIN
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val files = intent.clipData?.let { clip -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }.orEmpty()
        val link = intent.getStringExtra(EXTRA_LINK)
        val isSearch = intent.getBooleanExtra(EXTRA_IS_SEARCH, false)
        opening?.cancel()
        opening = scope.launch {
            notice.value = OutsideNotice(R.string.outside_opening, isError = false)
            val failure = when {
                files.isNotEmpty() -> if (playFiles(files)) null else R.string.outside_file_failed
                isSearch -> if (play(spoken(intent.getStringExtra(SearchManager.QUERY), intent.extras)) != null) null else R.string.outside_nothing_found
                link != null -> playLink(link)
                else -> R.string.outside_link_unknown
            }
            notice.value = failure?.let { OutsideNotice(it, isError = true) }
            if (failure == null) WidgetLaunchRequests.pending.value = WidgetDestination.Player
        }
    }

    // ── El asistente ─────────────────────────────────────────────────────────

    /** Desde la sesión multimedia nadie espera respuesta. */
    fun playSearch(query: String?, extras: Bundle?) {
        scope.launch { play(spoken(query, extras)) }
    }

    fun playUri(uri: Uri) {
        scope.launch {
            val isLink = uri.scheme.orEmpty().let { it.startsWith("http") || it.startsWith("vnd.youtube") }
            if (isLink) playLink(uri.toString()) else playFiles(listOf(uri))
        }
    }

    /** "Reproduce" sin nada en la cola: recién abierta, la última todavía se está recuperando. */
    fun resumeLast() {
        scope.launch { resume() }
    }

    /** Sigue con lo que hubiera; falso si no hay nada que seguir. */
    suspend fun resume(): Boolean {
        val hasTrack = playback.chromeState.value.hasTrack ||
            withTimeoutOrNull(RESTORE_WAIT_MS) { playback.chromeState.first { it.hasTrack } } != null
        if (hasTrack) playback.playFromService()
        return hasTrack
    }

    /** Pone lo que se pide y dice qué ha puesto; nulo si no encontró nada. */
    internal suspend fun play(request: SpokenRequest): String? = withLibrary {
        // "Pon música" es seguir con lo de antes; si no hay nada, algo de sus gustos.
        if (request.isAnything && resume()) return@withLibrary playback.chromeState.value.title
        val attempts = if (request.isAnything) listOf(ChatCommand.Music("", target = MusicTarget.PLAY)) else request.attempts()
        fulfil(attempts, MusicTarget.PLAY)
    }

    /** Añade lo que se pide al final de lo que viene; nulo si no encontró nada. */
    internal suspend fun enqueue(request: String): String? = withLibrary {
        fulfil(
            SpokenRequest(request).attempts().map { command ->
                when (command) {
                    is ChatCommand.Music -> command.copy(target = MusicTarget.QUEUE)
                    is ChatCommand.SingleSong -> command.copy(target = MusicTarget.QUEUE)
                    is ChatCommand.Album -> command.copy(target = MusicTarget.QUEUE)
                    is ChatCommand.OwnPlaylist -> command.copy(target = MusicTarget.QUEUE)
                    else -> command
                }
            },
            MusicTarget.QUEUE,
        )
    }

    private suspend fun fulfil(attempts: List<ChatCommand>, target: MusicTarget): String? = try {
        agent.get().fulfil(attempts, target)?.text?.resolve(context)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo cumplir lo pedido: ${e.message}")
        null
    }

    /** La biblioteca solo se carga mientras alguien la mira, y aquí puede no haber ninguna pantalla abierta. */
    private suspend fun <T> withLibrary(block: suspend () -> T): T = coroutineScope {
        val watching = launch { musicRepository.libraryCatalogFlow.collect {} }
        try {
            if (!catalog.isCloudReady) withTimeoutOrNull(LIBRARY_WAIT_MS) { musicRepository.libraryCatalogFlow.first { it.songs.isNotEmpty() } }
            block()
        } finally {
            watching.cancel()
        }
    }

    // ── Enlaces ──────────────────────────────────────────────────────────────

    /** Nulo si ya suena; si no, el texto que lo explica. */
    private suspend fun playLink(text: String): Int? {
        val link = MusicLink.find(text) ?: return R.string.outside_link_unknown
        if (!catalog.isCloudReady) return R.string.outside_link_offline
        val isPlaying = when (link) {
            is MusicLink.Track -> playTrack(link)
            is MusicLink.Playlist -> playPlaylist(link.id, startAt = null)
            is MusicLink.Album -> catalog.albumById(link.browseId)?.let { playAll(it.songs, it.title) } ?: false
            is MusicLink.Artist -> catalog.artistById(link.channelId)?.let { (name, songs) -> playAll(songs.map(catalog::toLocalSong), name) } ?: false
            is MusicLink.Search -> play(SpokenRequest(link.query)) != null
        }
        return if (isPlaying) null else R.string.outside_link_failed
    }

    private suspend fun playTrack(link: MusicLink.Track): Boolean {
        if (link.playlistId != null && playPlaylist(link.playlistId, startAt = link.videoId)) return true
        val song = catalog.toLocalSong(catalog.songById(link.videoId) ?: return false)
        playback.play(song, listOf(song))
        if (link.startSeconds > 0) seekOnceStarted(song, link.startSeconds)
        return true
    }

    /** Con [startAt] empieza por esa canción; si no está en la lista, es falso y se pone suelta. */
    private suspend fun playPlaylist(id: String, startAt: String?): Boolean = coroutineScope {
        val title = async { catalog.playlistTitle(id) }
        val songs = catalog.firstPage(id, title = "")
        val start = if (startAt == null) 0 else songs.indexOfFirst { it.id == startAt }
        if (songs.isEmpty() || start < 0) {
            title.cancel()
            return@coroutineScope false
        }
        // El nombre de la lista es un adorno: la música no lo espera.
        val name = withTimeoutOrNull(TITLE_WAIT_MS) { title.await() }
        title.cancel()
        val queue = songs.map<CloudSong, Song>(catalog::toLocalSong)
        playback.play(queue[start], queue, forceShuffle = false, sourceTitle = name)
        true
    }

    private fun playAll(songs: List<Song>, title: String): Boolean {
        if (songs.isEmpty()) return false
        playback.playCollection(songs, startShuffled = false, sourceTitle = title.ifBlank { null })
        return true
    }

    /** El enlace decía en qué segundo empezar, y antes de que cargue no hay a dónde ir. */
    private fun seekOnceStarted(song: Song, seconds: Int) {
        scope.launch {
            withTimeoutOrNull(START_WAIT_MS) { playback.uiState.first { it.currentSongId == song.id && it.isPlaying && it.durationMs > seconds * 1_000L } }
                ?.let { playback.seekTo(seconds * 1_000L) }
        }
    }

    // ── Archivos ─────────────────────────────────────────────────────────────

    private suspend fun playFiles(uris: List<Uri>): Boolean {
        val inUse = playback.uiState.value.queue.mapTo(HashSet()) { it.path }
        val songs = sharedAudio.songs(uris, inUse)
        if (songs.isEmpty()) return false
        playback.play(songs.first(), songs, forceShuffle = false)
        return true
    }

    companion object {
        private const val TAG = "OutsideRequests"
        private const val ACTION_OPEN = "com.soundly.action.OPEN_MUSIC"
        private const val EXTRA_LINK = "com.soundly.extra.LINK"
        private const val EXTRA_IS_SEARCH = "com.soundly.extra.IS_SEARCH"
        private const val RESTORE_WAIT_MS = 3_000L
        private const val LIBRARY_WAIT_MS = 3_000L
        private const val TITLE_WAIT_MS = 700L
        private const val START_WAIT_MS = 20_000L

        val notice = MutableStateFlow<OutsideNotice?>(null)

        fun isRequest(intent: Intent?): Boolean = intent?.action == ACTION_OPEN

        /** El encargo para [MainActivity] de lo que mandó otra app en [received]; nulo si no trae nada que abrir. */
        fun intentFor(context: Context, received: Intent): Intent? {
            val request = Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            when (received.action) {
                MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                    request.putExtra(EXTRA_IS_SEARCH, true)
                    SEARCH_EXTRAS.forEach { key -> received.getStringExtra(key)?.let { request.putExtra(key, it) } }
                }
                Intent.ACTION_VIEW -> {
                    val uri = received.data ?: return null
                    if (uri.scheme == "content" || uri.scheme == "file") request.carry(listOf(uri)) else request.putExtra(EXTRA_LINK, uri.toString())
                }
                Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                    val files = filesIn(received)
                    if (files.isNotEmpty()) request.carry(files) else request.putExtra(EXTRA_LINK, textIn(received) ?: return null)
                }
                else -> return null
            }
            return request
        }

        /** Con el permiso de lectura que traían: si no, la pantalla principal no podría abrirlos. */
        private fun Intent.carry(files: List<Uri>) {
            clipData = android.content.ClipData.newRawUri(null, files.first()).apply { files.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        @Suppress("DEPRECATION")
        private fun filesIn(intent: Intent): List<Uri> {
            val many = intent.takeIf { it.action == Intent.ACTION_SEND_MULTIPLE }?.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            val one = intent.takeIf { it.action == Intent.ACTION_SEND }?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            return many.ifEmpty { listOfNotNull(one) }.filter { it.scheme == "content" || it.scheme == "file" }
        }

        /** El enlace puede venir en el texto o, en algunas apps, solo en el asunto. */
        private fun textIn(intent: Intent): String? =
            listOfNotNull(intent.getStringExtra(Intent.EXTRA_TEXT), intent.getStringExtra(Intent.EXTRA_SUBJECT))
                .joinToString(" ").takeIf { it.isNotBlank() }

        private val SEARCH_EXTRAS = listOf(
            SearchManager.QUERY,
            MediaStore.EXTRA_MEDIA_TITLE,
            MediaStore.EXTRA_MEDIA_ARTIST,
            MediaStore.EXTRA_MEDIA_ALBUM,
            @Suppress("DEPRECATION") MediaStore.EXTRA_MEDIA_PLAYLIST,
            MediaStore.EXTRA_MEDIA_GENRE,
        )

        private fun spoken(query: String?, extras: Bundle?) = SpokenRequest(
            query = query.orEmpty(),
            title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE),
            artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST),
            album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM),
            playlist = @Suppress("DEPRECATION") extras?.getString(MediaStore.EXTRA_MEDIA_PLAYLIST),
            genre = extras?.getString(MediaStore.EXTRA_MEDIA_GENRE),
        )
    }
}
