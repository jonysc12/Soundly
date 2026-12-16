package com.soundly.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ActiveDownload(
    val songId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val progress: Int = -1 // -1 means preparing
)

object DownloadTracker {
    private val _activeDownloads = MutableStateFlow<Map<String, ActiveDownload>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, ActiveDownload>> = _activeDownloads.asStateFlow()

    fun updateProgress(song: Song, progress: Int) {
        android.util.Log.d("DownloadTracker", "Actualizando progreso de descarga de '${song.title}': $progress%")
        _activeDownloads.update { current ->
            current + (song.id to ActiveDownload(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                thumbnailUrl = song.thumbnailUrl,
                progress = progress
            ))
        }
    }

    fun removeActiveDownload(songId: String) {
        android.util.Log.d("DownloadTracker", "Finalizando y eliminando descarga activa con ID de canción: $songId")
        _activeDownloads.update { current ->
            if (songId in current) current - songId else current
        }
    }
}
