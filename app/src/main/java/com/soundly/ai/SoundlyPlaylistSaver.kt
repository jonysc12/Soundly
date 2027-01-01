package com.soundly.ai

import androidx.compose.runtime.Immutable
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.spotify.SpotifyImportDestination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Playlist recién creada por el asistente. */
@Immutable
data class SavedAiPlaylist(
    val id: String,
    val name: String,
    val trackCount: Int,
)

/** Guarda en la Biblioteca las sesiones de Elise. */
@Singleton
class SoundlyPlaylistSaver @Inject constructor(
    private val musicRepository: MusicRepository,
    private val userSettingsRepository: UserSettingsRepository,
) {
    /**
     * Crea la playlist donde la crearía el botón de la Biblioteca: en la cuenta de YouTube Music solo
     * si es lo único que se muestra ahí; si no, dentro de la app. En la cuenta queda siempre privada.
     */
    suspend fun save(session: BuiltAiSession, name: String): Result<SavedAiPlaylist> = try {
        val cloudSongs = session.tracks.mapNotNull { session.cloudTracks[it.id] }
        val id = if (cloudSongs.isEmpty()) {
            musicRepository.createPlaylistWithSongs(name, artworkSourceUri = null, songIds = session.tracks.map { it.id })
        } else {
            val visibility = musicRepository.playlistVisibilityFlow.first()
            val hasAccount = !userSettingsRepository.youtubeCookiesFlow.value.isNullOrBlank()
            val inAccount = hasAccount && visibility.showOnline && !visibility.showOffline
            musicRepository.importPlaylistToCloudOrLocal(
                title = name,
                destination = if (inAccount) SpotifyImportDestination.YOUTUBE_MUSIC else SpotifyImportDestination.SOUNDLY_ONLY,
                privacyStatus = "PRIVATE",
                thumbnailUrl = null,
                songs = cloudSongs,
            ).playlist.id
        }
        Result.success(SavedAiPlaylist(id = id, name = name, trackCount = session.tracks.size))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun removeTrack(playlistId: String, song: Song) {
        val videoId = song.path.substringAfter("v=", "").substringBefore('&')
        musicRepository.removeSongFromPlaylist(playlistId, song.id, videoIdHint = videoId.ifBlank { null })
    }

    suspend fun delete(playlistId: String): Boolean = musicRepository.deletePlaylist(playlistId)
}
