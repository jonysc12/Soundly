package com.soundly.player

import android.graphics.Bitmap
import android.net.Uri

/**
 * Puente desacoplado entre la capa de reproducción (`com.soundly.player`) y la capa UI/widgets
 * (`com.soundly.ui`). Evita que [PlaybackManager] dependa directamente de cachés internos de
 * Compose o de clases de Glance (`MusicWidget`).
 */
interface PlaybackUiBridge {
    suspend fun refreshWidgetPresence()
    fun hasWidgetsCached(): Boolean
    fun onArtworkExtracted(artworkUri: Uri, accentColor: Int?, bitmap: Bitmap)
    suspend fun updateWidget(stateSnapshot: PlayerUiState, positionMs: Long, durationMs: Long, revision: Int)
}
