package com.soundly.ui.componentes.Lyrics_fullscreen

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.soundly.player.StructuredLyricLine
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * Curva unificada para el salto de línea en letras: arranque suave sin tirón
 * y desaceleración larga y sedosa al asentar la línea activa.
 */
internal val LYRIC_JUMP_EASING = CubicBezierEasing(0.25f, 0.06f, 0.12f, 1f)
internal const val LYRIC_SETTLE_MS = 460
internal const val LYRIC_SCROLL_LEAD_MIN_MS = 380L
internal const val LYRIC_SCROLL_LEAD_MAX_MS = 540L

private const val STAGGER_STEPS = 4
private const val STAGGER_FRACTION = 0.055f

internal class LyricScrollRun(
    val id: Int,
    val delta: Float,
    val durationMs: Int,
    val targetIndex: Int,
) {
    val spanMs: Float get() = durationMs * (1f + STAGGER_FRACTION * STAGGER_STEPS)
}

/**
 * Calcula cuánto antes empieza a desplazarse la lista hacia la siguiente línea
 * y la duración del movimiento, acotado para que nunca se sienta brusco ni lento.
 */
internal fun computeLyricScrollLead(lines: List<StructuredLyricLine>, positionMs: Long): Long {
    val current = lines.indexOfLast { it.startMs <= positionMs }
    if (current < 0) return LYRIC_SCROLL_LEAD_MIN_MS
    val next = lines.getOrNull(current + 1) ?: return LYRIC_SCROLL_LEAD_MIN_MS
    val gap = next.startMs - lines[current].endMs
    return gap.coerceIn(LYRIC_SCROLL_LEAD_MIN_MS, LYRIC_SCROLL_LEAD_MAX_MS)
}

@Stable
internal class LyricJumpController(
    internal val listState: LazyListState,
) {
    var run by mutableStateOf(LyricScrollRun(0, 0f, LYRIC_SETTLE_MS, -1))
        internal set

    val elapsedMs = mutableFloatStateOf(0f)

    var lastPlacedKey by mutableStateOf<Any?>(null)
        internal set

    var lastIndex by mutableIntStateOf(-1)
        internal set

    /**
     * Desplazamiento vertical escalonado por fila (leído dentro de `graphicsLayer`
     * para animar a 60/120fps sin recomposiciones).
     */
    fun staggerTranslationY(index: Int): Float {
        val currentRun = run
        if (currentRun.id == 0 || currentRun.targetIndex < 0 || abs(currentRun.delta) < 1f) {
            return 0f
        }
        val behind = if (currentRun.delta >= 0f) {
            index - currentRun.targetIndex
        } else {
            currentRun.targetIndex - index
        }
        val step = behind.coerceIn(0, STAGGER_STEPS)
        if (step <= 0) return 0f

        val staggerDelay = step * STAGGER_FRACTION * currentRun.durationMs
        val t = elapsedMs.floatValue
        val leadProgress = LYRIC_JUMP_EASING.transform((t / currentRun.durationMs).coerceIn(0f, 1f))
        val rowProgress = LYRIC_JUMP_EASING.transform(((t - staggerDelay) / currentRun.durationMs).coerceIn(0f, 1f))
        return currentRun.delta * (leadProgress - rowProgress)
    }
}

/**
 * Controlador unificado de salto de línea para todos los estilos de reproductor
 * (Moderno, Clásico, Plano y Fullscreen).
 *
 * @param anchorMode `TOP` fija la línea arriba (panel moderno); `CENTER` la centra en el viewport.
 */
internal enum class LyricAnchorMode {
    TOP,
    CENTER,
}

@Composable
internal fun rememberLyricJumpController(
    listState: LazyListState,
    lines: List<StructuredLyricLine>,
    trackKey: Any?,
    targetIndex: Int,
    enabled: Boolean,
    anchorMode: LyricAnchorMode,
    positionMsProvider: () -> Long,
): LyricJumpController {
    val controller = remember(listState, lines) { LyricJumpController(listState) }

    LaunchedEffect(controller.run.id) {
        val currentRun = controller.run
        if (currentRun.id == 0) return@LaunchedEffect
        animate(
            initialValue = 0f,
            targetValue = currentRun.spanMs,
            animationSpec = tween(durationMillis = currentRun.spanMs.toInt(), easing = LinearEasing),
        ) { value, _ ->
            controller.elapsedMs.floatValue = value
        }
    }

    LaunchedEffect(trackKey) {
        controller.lastPlacedKey = null
        controller.lastIndex = -1
    }

    LaunchedEffect(targetIndex, enabled, trackKey, lines.size) {
        if (!enabled || targetIndex < 0 || targetIndex !in lines.indices) return@LaunchedEffect

        snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        val visible = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }

        val desiredTopOffset = when (anchorMode) {
            LyricAnchorMode.TOP -> 0
            LyricAnchorMode.CENTER -> {
                val itemSize = visible?.size ?: 100
                (viewportHeight / 2 - itemSize / 2).coerceAtLeast(0)
            }
        }

        if (controller.lastPlacedKey != trackKey) {
            val scrollOffset = when (anchorMode) {
                LyricAnchorMode.TOP -> 0
                LyricAnchorMode.CENTER -> -desiredTopOffset
            }
            listState.scrollToItem(targetIndex, scrollOffset = scrollOffset)
            controller.lastPlacedKey = trackKey
            controller.lastIndex = targetIndex
            return@LaunchedEffect
        }

        if (targetIndex == controller.lastIndex) return@LaunchedEffect
        controller.lastIndex = targetIndex

        if (visible != null) {
            val delta = (visible.offset - desiredTopOffset).toFloat()
            val span = computeLyricScrollLead(lines, positionMsProvider()).toInt()
            controller.run = LyricScrollRun(
                id = controller.run.id + 1,
                delta = delta,
                durationMs = span,
                targetIndex = targetIndex,
            )
            listState.animateScrollBy(
                value = delta,
                animationSpec = tween(durationMillis = span, easing = LYRIC_JUMP_EASING),
            )
        } else {
            val scrollOffset = when (anchorMode) {
                LyricAnchorMode.TOP -> 0
                LyricAnchorMode.CENTER -> -desiredTopOffset
            }
            listState.animateScrollToItem(index = targetIndex, scrollOffset = scrollOffset)
        }
    }

    return controller
}

internal fun Modifier.lyricJumpStagger(
    controller: LyricJumpController,
    index: Int,
): Modifier = this.graphicsLayer {
    translationY = controller.staggerTranslationY(index)
}
