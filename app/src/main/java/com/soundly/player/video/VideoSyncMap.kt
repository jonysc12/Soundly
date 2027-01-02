package com.soundly.player.video

/** Desde [songStartMs] de la canción, el vídeo va en `canción + offsetMs`. */
data class VideoSyncSegment(val songStartMs: Long, val offsetMs: Long)

/**
 * En qué momento del videoclip suena cada momento de la canción.
 *
 * Un videoclip oficial casi nunca es la canción con imagen: trae una
 * introducción, a veces una escena a la mitad, a veces un corte. Con un solo
 * desfase cuadra un trozo y el resto va corrido, así que aquí hay uno por tramo.
 */
class VideoSyncMap(segments: List<VideoSyncSegment>) {
    val segments: List<VideoSyncSegment> = segments.sortedBy { it.songStartMs }

    /** El desfase del tramo que contiene [songMs]. El primero vale también para lo que va antes. */
    fun offsetAt(songMs: Long): Long {
        var offset = segments.firstOrNull()?.offsetMs ?: 0L
        for (segment in segments) {
            if (segment.songStartMs > songMs) break
            offset = segment.offsetMs
        }
        return offset
    }

    override fun equals(other: Any?): Boolean = other is VideoSyncMap && other.segments == segments

    override fun hashCode(): Int = segments.hashCode()

    override fun toString(): String =
        segments.joinToString(prefix = "VideoSyncMap(", postfix = ")") { "${it.songStartMs}→${it.offsetMs}" }

    companion object {
        /** Lo que suena y lo que se ve son la misma subida. */
        val Identity = VideoSyncMap(listOf(VideoSyncSegment(0L, 0L)))
    }
}
