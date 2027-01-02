package com.soundly.player.video

/** Franjas negras que vienen grabadas en el propio vídeo, en fracción (0..1) de su alto o su ancho. */
data class VideoBars(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    companion object {
        val None = VideoBars()
    }
}

/** Escala y desplazamiento, con origen en la esquina, de una vista a la que el vídeo llena estirándose. */
internal data class PictureTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float,
)

/**
 * Coloca el vídeo en la vista sin deformarlo nunca.
 *
 * Con [fill] en 0 se ve entero; en 1 llena la vista y recorta lo que sobra. Lo
 * de en medio es el camino entre los dos, para poder animarlo. [bars] no cuenta
 * como imagen: lo que se encaja es lo que hay dentro de las franjas.
 */
internal fun pictureTransform(
    viewWidth: Float,
    viewHeight: Float,
    videoAspect: Float,
    fill: Float,
    bars: VideoBars = VideoBars.None,
): PictureTransform {
    val shownWidth = 1f - bars.left - bars.right
    val shownHeight = 1f - bars.top - bars.bottom
    if (viewWidth <= 0f || viewHeight <= 0f || videoAspect <= 0f || shownWidth <= 0f || shownHeight <= 0f) {
        return PictureTransform(1f, 1f, 0f, 0f)
    }
    val shownAspect = videoAspect * shownWidth / shownHeight
    val whole = minOf(viewHeight, viewWidth / shownAspect)
    val filled = maxOf(viewHeight, viewWidth / shownAspect)
    val shownPx = whole + (filled - whole) * fill.coerceIn(0f, 1f)
    val frameHeight = shownPx / shownHeight
    val frameWidth = frameHeight * videoAspect
    return PictureTransform(
        scaleX = frameWidth / viewWidth,
        scaleY = frameHeight / viewHeight,
        translationX = viewWidth / 2f - frameWidth * (bars.left + shownWidth / 2f),
        translationY = viewHeight / 2f - frameHeight * (bars.top + shownHeight / 2f),
    )
}
