package com.soundly.ui.componentes

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Lo que la cámara del móvil ocupa en cada lado de la pantalla. */
@Immutable
internal data class VideoSafeArea(
    val left: Dp = 0.dp,
    val top: Dp = 0.dp,
    val right: Dp = 0.dp,
    val bottom: Dp = 0.dp,
) {
    /**
     * Lo mismo visto desde el vídeo cuando se dibuja girado un cuarto de vuelta (90° en el
     * sentido del reloj) sobre un móvil en vertical: su izquierda es la parte de arriba del móvil.
     */
    fun quarterTurned(): VideoSafeArea = VideoSafeArea(left = top, top = right, right = bottom, bottom = left)
}
