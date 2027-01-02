package com.soundly.ai

import com.soundly.cloud.Album as CloudAlbum
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Playlist as CloudPlaylist
import com.soundly.cloud.ResultType
import com.soundly.cloud.SearchCategory
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Un disco encontrado con sus canciones; [cloudSongs] va vacío si está en el teléfono. */
class FoundAlbum(
    val title: String,
    val artist: String,
    val coverUrl: String?,
    val songs: List<Song>,
    val cloudSongs: List<CloudSong> = emptyList(),
    /** El del catálogo en la nube; nulo si está en el teléfono. */
    val id: String? = null,
)

/** Lo que resultó ser un nombre suelto: "pon Yellow" es una canción y "pon Queen", un grupo. */
sealed interface CatalogEntry {
    data class Artist(val name: String) : CatalogEntry
    class Track(val song: FoundSong) : CatalogEntry
}

/** Una canción encontrada; [cloud] es nulo si está en el teléfono. */
class FoundSong(
    val song: Song,
    val cloud: CloudSong?,
    /** Quienes tienen una canción con ese título, el de esta primero. */
    val singers: List<String> = emptyList(),
    /** Con el título no basta para saber de quién se quería. */
    val isDoubtful: Boolean = false,
)

/**
 * Lo que Elise pregunta al catálogo: en la nube si hay, y si no en la biblioteca del teléfono.
 * Los nombres se comprueban siempre, para no poner a otro artista ni dar por bueno uno inventado.
 */
@Singleton
class SoundlyCatalog @Inject constructor(
    private val cloudRepository: CloudRepository,
    private val musicRepository: MusicRepository,
    private val userSettingsRepository: UserSettingsRepository,
) {
    private val network = Semaphore(MAX_PARALLEL_REQUESTS)
    private val requests = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val genreArtists = ConcurrentHashMap<String, Set<String>>()

    val isCloudReady: Boolean
        get() = userSettingsRepository.appModeFlow.value != AppMode.OFFLINE &&
            userSettingsRepository.cloudSearchAvailableFlow.value

    private val librarySongs: List<Song> get() = musicRepository.libraryCatalogFlow.value.songs

    // ── Buscar por nombre ────────────────────────────────────────────────────

    /** El nombre tal como lo escribe el catálogo, o nulo si nadie se llama así. */
    suspend fun findArtist(name: String): String? = if (isCloudReady) {
        findCloudArtist(name)?.name
    } else {
        val wanted = NaturalLanguageQueryDetector.normalize(name)
        librarySongs.firstOrNull { song -> TasteAffinity.keysOf(song.artist).any { it == wanted } }
            ?.artistNames
            ?.firstOrNull { NaturalLanguageQueryDetector.normalize(it) == wanted }
    }

    /** Si hay un artista y una canción con ese nombre, gana el artista solo si las canciones que salen son suyas. */
    suspend fun artistOrSong(text: String, familiar: Set<String> = emptySet()): CatalogEntry? = coroutineScope {
        if (!isCloudReady) {
            return@coroutineScope findArtist(text)?.let(CatalogEntry::Artist) ?: findSong(text, explicit = false, familiar)?.let(CatalogEntry::Track)
        }
        val artistSearch = async { findCloudArtist(text) }
        val songs = searchSongs(text)
        val artist = artistSearch.await()
        val match = CatalogMatch.match(text, songs.take(10), familiar, { it.title }, { it.artist })
        val best = match?.best?.takeIf { CatalogMatch.score(text, it.title, it.artist) >= CatalogMatch.SURE }
        if (artist != null) {
            val key = NaturalLanguageQueryDetector.normalize(artist.name)
            val own = songs.take(10).count { key in TasteAffinity.keysOf(it.artist) }
            if (best == null || own >= 3) return@coroutineScope CatalogEntry.Artist(artist.name)
        }
        best?.let { studioVersion(it) }?.let { CatalogEntry.Track(FoundSong(toLocalSong(it), it, match.singers, match.isDoubtful)) }
    }

    private suspend fun findCloudArtist(name: String): CloudArtist? {
        val wanted = NaturalLanguageQueryDetector.normalize(name)
        val found = guarded { cloudRepository.search(name, SearchCategory.ARTISTS) }.orEmpty()
            .filterIsInstance<CloudArtist>()
            .take(3)
        return found.firstOrNull { artist -> NaturalLanguageQueryDetector.normalize(artist.name).let { it == wanted || it == "the $wanted" } }
            // El buscador ya corrige "cold play" u "olivia rodriguez"; solo se acepta si de verdad se parece.
            ?: found.firstOrNull()?.takeIf { CatalogMatch.isMisspelling(name, it.name) }
    }

    suspend fun findAlbum(
        text: String,
        mayBeArtist: Boolean,
        latest: Boolean,
        familiar: Set<String> = emptySet(),
    ): FoundAlbum? = coroutineScope {
        if (!isCloudReady) return@coroutineScope findLibraryAlbum(text, mayBeArtist)
        val fromArtist = async { if (mayBeArtist || latest) albumOf(text, latest) else null }
        val byTitle = async {
            guarded { cloudRepository.search(text, SearchCategory.ALBUMS) }.orEmpty().filterIsInstance<CloudAlbum>()
        }
        val album = fromArtist.await() ?: CatalogMatch.best(text, byTitle.await(), familiar, { it.title }, { it.artist })
        album?.let { load(it) }
    }

    private suspend fun albumOf(artistName: String, latest: Boolean): CloudAlbum? {
        val artist = findCloudArtist(artistName) ?: return null
        val albums = guarded { cloudRepository.getArtistDetail(artist) }?.albums.orEmpty()
            .map { it.copy(artist = artist.name) }
        // El catálogo los da del más nuevo al más antiguo.
        return if (latest) albums.firstOrNull() else albums.take(6).randomOrNull()
    }

    private suspend fun load(album: CloudAlbum): FoundAlbum? {
        val detail = guarded { cloudRepository.getAlbumDetail(album.id, album.title, album.artist) } ?: return null
        val cover = album.thumbnailUrl.ifBlank { detail.thumbnailUrl }
        val songs = (guarded { cloudRepository.resolveAlbumAudio(detail.songs) } ?: detail.songs)
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { it.copy(album = album.title, thumbnailUrl = it.thumbnailUrl.ifBlank { cover }) }
        if (songs.isEmpty()) return null
        return FoundAlbum(
            title = album.title,
            artist = album.artist.ifBlank { songs.first().artist },
            coverUrl = cover.ifBlank { null },
            songs = songs.map(::toLocalSong),
            cloudSongs = songs,
            id = album.id.ifBlank { null },
        )
    }

    private fun findLibraryAlbum(text: String, mayBeArtist: Boolean): FoundAlbum? {
        val byAlbum = librarySongs.groupBy { it.albumId }.values
        val wanted = NaturalLanguageQueryDetector.normalize(text)
        val songs = byAlbum
            .map { songs -> songs to CatalogMatch.score(text, songs.first().album, songs.first().artist) }
            .filter { it.second >= 0.6f }
            .maxByOrNull { it.second }?.first
            ?: byAlbum.filter { songs -> mayBeArtist && wanted in TasteAffinity.keysOf(songs.first().artist) }.maxByOrNull { it.size }
            ?: return null
        return FoundAlbum(songs.first().album, songs.first().artist, coverUrl = null, songs = songs)
    }

    /** Con [explicit] ("la canción X") vale el mejor resultado; si no, solo un título que coincida. */
    suspend fun findSong(text: String, explicit: Boolean, familiar: Set<String> = emptySet()): FoundSong? {
        if (!isCloudReady) {
            return CatalogMatch.match(text, librarySongs, familiar, { it.title }, { it.artist })
                ?.takeIf { CatalogMatch.score(text, it.best.title, it.best.artist) >= if (explicit) 0.6f else CatalogMatch.SURE }
                ?.let { FoundSong(it.best, cloud = null, it.singers, it.isDoubtful) }
        }
        val found = searchSongs(text)
        val match = CatalogMatch.match(text, found, familiar, { it.title }, { it.artist }) ?: return null
        val best = match.best
        val isSure = CatalogMatch.score(text, best.title, best.artist) >= CatalogMatch.SURE
        val song = if (isSure) best else found.first().takeIf { explicit } ?: return null
        return studioVersion(song).let { FoundSong(toLocalSong(it), it, match.singers, match.isDoubtful) }
    }

    /** Canciones que dicen [text]: el buscador del catálogo también mira las letras. */
    suspend fun findByLyrics(text: String): List<FoundSong> =
        searchSongs(text).take(3).map { studioVersion(it) }.distinctBy { it.id }.map { FoundSong(toLocalSong(it), it) }

    /** Canciones de [artist] comprobando el nombre: así una propuesta inventada no trae nada. */
    suspend fun songsBy(artist: String): List<CloudSong> {
        val wanted = NaturalLanguageQueryDetector.normalize(artist)
        return searchSongs(artist).filter { song -> TasteAffinity.keysOf(song.artist).any { it == wanted || it == "the $wanted" } }
    }

    // ── Listas y radios ──────────────────────────────────────────────────────

    suspend fun radioOf(videoId: String): List<CloudSong> = guarded { cloudRepository.getSongRadio(videoId) }.orEmpty()

    suspend fun searchSongs(query: String): List<CloudSong> =
        guarded { cloudRepository.search(query, SearchCategory.SONGS) }.orEmpty()
            .filterIsInstance<CloudSong>()
            .filter { it.id.isNotBlank() }

    suspend fun searchPlaylists(query: String, scope: AudioScope): List<CloudPlaylist> =
        guarded { cloudRepository.search(query, SearchCategory.PLAYLISTS) }.orEmpty()
            .filterIsInstance<CloudPlaylist>()
            .filter { it.id.isNotBlank() && !FunctionalAudioFilter.isFunctionalPlaylist(it.title, scope) }

    suspend fun trending(): List<CloudSong> = guarded { cloudRepository.getTrendingSongs() }.orEmpty()

    /** Solo la primera página: con cien canciones sobra y no se espera a las listas de miles. */
    suspend fun firstPage(playlistId: String, title: String): List<CloudSong> =
        guarded { cloudRepository.getPlaylistDetailFlow(playlistId, title, "").firstOrNull { it.isNotEmpty() } }
            .orEmpty()
            .filter { it.id.isNotBlank() }
            .take(MAX_TRACKS_PER_PLAYLIST)
            // La lista rellena el álbum con su propio nombre, que no es el de la canción.
            .map { if (it.album == title) it.copy(album = "") else it }

    /** Quiénes hacen ese género: los títulos casi nunca lo dicen, así que "sin reggaetón" se filtra por artista. */
    suspend fun artistsOfGenres(genres: List<String>): Set<String> = coroutineScope {
        genres.take(MAX_GENRES).map { genre ->
            async {
                genreArtists[genre] ?: searchPlaylists(genre, AudioScope.SONGS).take(3)
                    .map { playlist -> async { firstPage(playlist.id, playlist.title) } }.awaitAll()
                    .flatten()
                    .mapNotNull { TasteAffinity.keysOf(it.artist).firstOrNull() }
                    .groupingBy { it }.eachCount()
                    .filterValues { it >= 2 }.keys
                    .also { if (it.isNotEmpty()) genreArtists[genre] = it }
            }
        }.awaitAll().flatten().toSet()
    }

    // ── Por su identificador: lo que trae un enlace ──────────────────────────

    suspend fun songById(videoId: String): CloudSong? = guarded { cloudRepository.getSongDetails(videoId) }

    suspend fun albumById(browseId: String): FoundAlbum? {
        val detail = guarded { cloudRepository.getAlbumDetail(browseId, "", "") } ?: return null
        return load(CloudAlbum(id = browseId, title = detail.title, artist = detail.artist, thumbnailUrl = detail.thumbnailUrl))
    }

    /** El nombre del canal y lo que se escucha de él; nulo si no es de un artista. */
    suspend fun artistById(channelId: String): Pair<String, List<CloudSong>>? =
        guarded { cloudRepository.getArtistDetail(CloudArtist(channelId, name = "", thumbnailUrl = "")) }
            ?.let { artist -> artist.name to artist.songs.ifEmpty { artist.videos }.filter { it.id.isNotBlank() } }
            ?.takeIf { it.second.isNotEmpty() }

    suspend fun playlistTitle(playlistId: String): String? =
        guarded { cloudRepository.getPlaylistInfo("https://www.youtube.com/playlist?list=$playlistId") }?.title?.takeIf { it.isNotBlank() }

    // ── Audio y portadas ─────────────────────────────────────────────────────

    /**
     * Cambia un videoclip por su versión de estudio: suena sin intros ni diálogos, y su radio llega en
     * audio. La portada se busca de nuevo porque a los videoclips de una playlist se les pone la de la lista.
     */
    suspend fun studioVersion(song: CloudSong): CloudSong {
        if (song.resultType != ResultType.VIDEO && !song.thumbnailUrl.contains("i.ytimg.com")) return song
        val studio = guarded {
            cloudRepository.resolveAudioVersion(song.copy(resultType = ResultType.VIDEO, thumbnailUrl = ""))
        }
        // De los tamaños del vídeo, este existe siempre y no trae franjas negras.
        return studio?.takeIf { it.id != song.id && it.thumbnailUrl.isNotBlank() }
            ?: song.copy(thumbnailUrl = "https://i.ytimg.com/vi/${song.id}/mqdefault.jpg")
    }

    /** Mismas posiciones que [songs]: si el estudio ya estaba en la lista, se queda el videoclip. */
    suspend fun studioVersions(songs: List<CloudSong>): List<CloudSong> = coroutineScope {
        val studio = songs.map { song -> async { studioVersion(song) } }.awaitAll()
        val used = songs.mapTo(HashSet()) { it.id }
        songs.mapIndexed { i, original ->
            val version = studio[i]
            when {
                version.id == original.id || used.add(version.id) -> version
                else -> original.copy(thumbnailUrl = version.thumbnailUrl)
            }
        }
    }

    /** El identificador en la nube de una canción que ya está en la cola, o el de la misma si es del teléfono. */
    suspend fun videoIdOf(song: Song): String? =
        cloudRepository.findVideoIdByHash(song.id)
            ?: idInPath(song.path)
            ?: if (isCloudReady) findSong("${song.title} de ${song.artist}", explicit = false)?.cloud?.id else null

    /** La canción con los datos que pide una playlist de la nube, si viene de ahí. */
    fun cloudSongOf(song: Song): CloudSong? {
        val id = cloudRepository.findVideoIdByHash(song.id) ?: idInPath(song.path) ?: return null
        cloudRepository.getCachedSong(id)?.let { return it }
        val seconds = song.duration / 1000L
        return CloudSong(
            id = id,
            title = song.title,
            artist = song.artist,
            album = song.album,
            duration = "%d:%02d".format(seconds / 60, seconds % 60),
            thumbnailUrl = song.thumbnailUrl.orEmpty(),
            streamUrl = null,
            videoUrl = "https://www.youtube.com/watch?v=$id",
            durationSeconds = seconds,
        )
    }

    private fun idInPath(path: String): String? {
        val id = when {
            "v=" in path -> path.substringAfter("v=").substringBefore('&')
            "youtu.be/" in path -> path.substringAfter("youtu.be/").substringBefore('?')
            else -> return null
        }
        return id.takeIf { it.length == VIDEO_ID_LENGTH }
    }

    fun toLocalSong(cloudSong: CloudSong): Song {
        val rawStream = cloudSong.streamUrl
        val resolvedPath = when {
            !rawStream.isNullOrBlank() && rawStream.startsWith("file:", ignoreCase = true) ->
                android.net.Uri.parse(rawStream).path ?: rawStream
            !rawStream.isNullOrBlank() && rawStream.startsWith("/") -> rawStream
            else -> cloudSong.videoUrl.ifEmpty { "https://www.youtube.com/watch?v=${cloudSong.id}" }
        }
        return Song(
            id = cloudSong.id.hashCode().toLong(),
            title = cloudSong.title,
            artist = cloudSong.artist,
            artistId = 0L,
            album = cloudSong.album.ifEmpty { "Soundly Cloud" },
            albumId = 0L,
            dateAdded = System.currentTimeMillis(),
            duration = cloudSong.durationSeconds * 1000L,
            path = resolvedPath,
            thumbnailUrl = cloudSong.thumbnailUrl,
        )
    }

    fun prefetch(tracks: List<Song>) {
        val urls = tracks.take(4).map { it.path }.filter { it.startsWith("http") }
        if (urls.isNotEmpty()) runCatching { cloudRepository.prefetchStreamUrls(urls) }
    }

    /** Una fuente lenta o caída no debe dejar a la persona esperando: la respuesta sale con las demás. */
    private suspend fun <T> guarded(block: suspend () -> T): T? = network.withPermit {
        // La petición va aparte porque la red bloquea su hilo: si no, el límite no la soltaría.
        val request = requests.async { runCatching { block() }.getOrNull() }
        try {
            withTimeoutOrNull(REQUEST_TIMEOUT_MS) { request.await() }
        } finally {
            request.cancel()
        }
    }

    private companion object {
        const val MAX_PARALLEL_REQUESTS = 6
        const val REQUEST_TIMEOUT_MS = 7_000L
        const val MAX_TRACKS_PER_PLAYLIST = 100
        const val MAX_GENRES = 4
        const val VIDEO_ID_LENGTH = 11
    }
}
