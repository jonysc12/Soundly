package com.soundly.ui.componentes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.soundly.player.PlaybackProgressState
import com.soundly.player.PlayerUiState

/**
 * Posición en vivo del reproductor abierto. Va aparte de [PlayerUiState] porque avanza dos veces por segundo, y
 * dentro del estado cada avance recomponía el reproductor entero. Nulo en las vistas previas.
 */
internal val LocalPlaybackProgress = staticCompositionLocalOf<State<PlaybackProgressState>?> { null }

/**
 * Lectura de la posición. Hay que llamarla lo más abajo posible (un dibujo, un efecto o la hoja que la pinta):
 * quien la lee es lo único que se actualiza cuando avanza.
 */
@Composable
internal fun rememberPlayhead(state: PlayerUiState): () -> Long {
    val live = LocalPlaybackProgress.current
    val fallback by rememberUpdatedState(state.positionMs)
    return remember(live) { { live?.value?.positionMs ?: fallback } }
}

/**
 * El estado sin lo que ningún reproductor dibuja a partir de él: la posición llega por [LocalPlaybackProgress] y el
 * resto es de los widgets o del estudio de mezcla. Así un cambio en esos campos no recompone el reproductor.
 */
internal fun PlayerUiState.forPlayer(): PlayerUiState = copy(
    positionMs = 0L,
    bufferedPositionMs = 0L,
    crossmixProgress = 0f,
    crossmixStatus = "",
    crossmixPreview = null,
    auditioningStyle = null,
    currentBackgroundColor = 0,
    backgroundGradientSquare = null,
    backgroundGradientWide = null,
    queueArtworks = emptyMap(),
)

/** Fracción recorrida, de 0 a 1. */
internal fun playheadFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

/** A partir de aquí «anterior» vuelve al principio de la canción, aunque no haya otra antes. */
internal const val PREVIOUS_RESTARTS_AFTER_MS = 3_000L

/** Ámbito propio: lo que lee la posición aquí dentro se recompone solo, sin arrastrar a quien lo llama. */
@Composable
internal fun IsolatedScope(content: @Composable () -> Unit) {
    content()
}

/** Si «anterior» hace algo. Solo avisa cuando cambia, no con cada avance. */
@Composable
internal fun rememberCanGoBack(state: PlayerUiState, playhead: () -> Long): Boolean {
    val canSkip by rememberUpdatedState(state.canSkipPrevious)
    val enabled by remember(playhead) { derivedStateOf { canSkip || playhead() > PREVIOUS_RESTARTS_AFTER_MS } }
    return enabled
}
