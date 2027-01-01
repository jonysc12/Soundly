package com.soundly.ai.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.text.format.DateFormat
import com.soundly.R
import com.soundly.ai.FoundAlbum
import com.soundly.ai.SoundlyCatalog
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.library.components.SongSharing
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import com.soundly.cloud.Song as CloudSong

/** La hora como la escribe el teléfono, con 12 o 24 horas. */
internal fun clockText(context: Context, hour: Int, minute: Int): String {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }
    return DateFormat.getTimeFormat(context).format(time.time)
}

/** Lo que el chat hace con la música además de ponerla: descargarla, compartirla o editar sus playlists. */
@Singleton
internal class ChatSongActions @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val catalog: SoundlyCatalog,
    private val musicRepository: MusicRepository,
    private val downloads: CacheDownloadRepository,
    private val sharing: SongSharing,
) {
    // ── Descargar ────────────────────────────────────────────────────────────

    suspend fun download(songs: List<Song>): Reply {
        val cloud = songs.mapNotNull(catalog::cloudSongOf)
        val missing = cloud.filter { it.id !in downloads.singleDownloadedVideoIds.value }
        if (missing.isEmpty()) return Reply(ChatText.of(R.string.soundly_chat_download_already))
        if (!catalog.isCloudReady) return Reply(ChatText.of(R.string.soundly_chat_download_offline))
        missing.forEach {
            musicRepository.upsertCloudTrackFromCloudSong(it)
            downloads.downloadSingleSong(it)
        }
        return missing.singleOrNull()?.let { Reply(ChatText.of(R.string.soundly_chat_download_song, it.title)) }
            ?: Reply(ChatText.plural(R.plurals.soundly_chat_download_many, missing.size, missing.size))
    }

    suspend fun download(album: FoundAlbum): Reply {
        val id = album.id ?: return download(album.songs)
        if (downloads.isDownloaded("album:$id")) return Reply(ChatText.of(R.string.soundly_chat_download_already))
        downloads.downloadCloudAlbum(id, album.title, album.artist, album.coverUrl.orEmpty())
        return Reply(ChatText.of(R.string.soundly_chat_download_album, album.title))
    }

    fun download(playlist: Playlist): Reply {
        if (!catalog.isCloudReady) return Reply(ChatText.of(R.string.soundly_chat_download_offline))
        if (downloads.isDownloaded("playlist:${playlist.id}")) return Reply(ChatText.of(R.string.soundly_chat_download_already))
        downloads.downloadCloudPlaylist(playlist.id, playlist.name, owner = "", artworkUrl = playlist.artworkUri?.toString().orEmpty())
        return Reply(ChatText.of(R.string.soundly_chat_download_playlist, playlist.name))
    }

    /** Abre el menú de compartir del teléfono: con quién, lo elige la persona. */
    suspend fun share(song: Song): Reply = Reply(
        ChatText.of(if (sharing.shareOriginal(song)) R.string.soundly_chat_share_opening else R.string.soundly_chat_share_failed, song.title),
    )

    /** Abre el reloj con la alarma puesta y la persona la confirma allí: despertar a alguien no puede depender de la red. */
    fun setAlarm(clock: ClockTime): Reply {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, clock.alarmHour)
            .putExtra(AlarmClock.EXTRA_MINUTES, clock.minute)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Reply(ChatText.of(R.string.soundly_chat_alarm_set, clockText(context, clock.alarmHour, clock.minute)))
        } catch (_: ActivityNotFoundException) {
            Reply(ChatText.of(R.string.soundly_chat_alarm_failed))
        }
    }

    // ── Editar playlists ─────────────────────────────────────────────────────

    /** Agrega las que falten y devuelve las que de verdad entraron. */
    suspend fun addTo(playlist: Playlist, songs: List<Song>, cloud: Map<Long, CloudSong>, present: Set<Long>): List<Song> =
        songs.filter { it.id !in present }.filter { song ->
            (cloud[song.id] ?: catalog.cloudSongOf(song))?.let { musicRepository.upsertCloudTrackFromCloudSong(it) }
            musicRepository.addSongToPlaylist(playlist.id, song.id)
        }

    suspend fun removeFrom(playlistId: String, songs: List<Song>): List<Song> = songs.filter { song ->
        musicRepository.removeSongFromPlaylist(playlistId, song.id, videoIdHint = catalog.cloudSongOf(song)?.id)
    }

    suspend fun addBack(playlistId: String, songs: List<Song>) = songs.forEach { musicRepository.addSongToPlaylist(playlistId, it.id) }
}
