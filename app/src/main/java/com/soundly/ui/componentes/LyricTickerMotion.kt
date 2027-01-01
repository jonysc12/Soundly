package com.soundly.ui.componentes

import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max

private const val LINE_LEAD_MS = 200L
private const val MIN_CHANGE_MS = 260
private const val MAX_CHANGE_MS = 520
private const val GAP_MIN_MS = 3_500L

private const val SCROLL_WINDOW_MS = 1_100L
private const val SCROLL_LEAD_MS = 160L
private const val SCROLL_STEP_MS = 40L
private const val SCROLL_MAX_SAMPLES = 1_200L

/** Duración del cambio de línea: proporcional a lo que dura el verso que entra. */
internal fun lyricChangeMs(lines: List<StructuredLyricLine>, slot: LyricTickerSlot): Int {
    val line = lines.getOrNull(slot.index)
    if (slot.kind != LyricTickerSlot.LINE || line == null) return MAX_CHANGE_MS
    return ((line.endMs - line.startMs) * 2 / 5)
        .coerceIn(MIN_CHANGE_MS.toLong(), MAX_CHANGE_MS.toLong())
        .toInt()
}

/**
 * Posición con la que se elige la línea visible. Si la actual ya terminó, adelanta un poco la
 * siguiente para que esté en su sitio cuando empieza a cantarse. Las pausas largas no se adelantan:
 * sus puntos cuentan hasta la entrada exacta.
 */
internal fun lyricTickerPosition(lines: List<StructuredLyricLine>, positionMs: Long): Long {
    val index = resolveActiveLine(lines, positionMs)
    val current = lines.getOrNull(index) ?: return positionMs
    val next = lines.getOrNull(index + 1) ?: return positionMs
    val sungAndClose = current.endMs <= positionMs && next.startMs - positionMs <= LINE_LEAD_MS
    val isLongGap = current.text.isBlank() || next.startMs - current.endMs >= GAP_MIN_MS
    return if (sungAndClose && !isLongGap) next.startMs else positionMs
}

/** Desplazamiento ya suavizado de una línea, muestreado a intervalos regulares. */
internal class LyricScrollTrack(
    private val startMs: Long,
    private val stepMs: Long,
    private val offsets: FloatArray,
) {
    fun offsetAt(positionMs: Long): Float {
        val at = ((positionMs + SCROLL_LEAD_MS - startMs).toFloat() / stepMs).coerceIn(0f, offsets.lastIndex.toFloat())
        val index = at.toInt()
        val next = (index + 1).coerceAtMost(offsets.lastIndex)
        return offsets[index] + (offsets[next] - offsets[index]) * (at - index)
    }
}

/**
 * Convierte el avance de la voz, que va a tirones de palabra en palabra, en un movimiento continuo:
 * promedia [target] en una ventana alrededor de cada instante. Como depende solo de la posición,
 * pausar o saltar en la canción no deja la animación a medias.
 */
internal fun buildLyricScrollTrack(
    startMs: Long,
    endMs: Long,
    target: (positionMs: Long) -> Float,
): LyricScrollTrack {
    val from = startMs - SCROLL_WINDOW_MS
    val span = (endMs - startMs).coerceAtLeast(0L) + SCROLL_WINDOW_MS * 2
    val step = max(SCROLL_STEP_MS, span / SCROLL_MAX_SAMPLES)
    val raw = FloatArray((span / step).toInt() + 1) { target(from + it * step) }

    val half = (SCROLL_WINDOW_MS / 2 / step).toInt().coerceAtLeast(1)
    val weights = FloatArray(half * 2 + 1) { i ->
        (1f + cos(PI * (i - half) / (half + 1)).toFloat()) / 2f
    }
    val total = weights.sum()
    val smooth = FloatArray(raw.size) { i ->
        var sum = 0f
        for (k in weights.indices) sum += raw[(i + k - half).coerceIn(0, raw.lastIndex)] * weights[k]
        sum / total
    }
    return LyricScrollTrack(from, step, smooth)
}
