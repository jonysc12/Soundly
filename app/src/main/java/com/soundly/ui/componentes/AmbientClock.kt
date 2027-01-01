package com.soundly.ui.componentes

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos

/** Cadencia de los adornos que viven dentro de una página que el vidrio captura (20 por segundo). */
internal const val AMBIENT_FRAME_MS = 50L

/** Cadencia de los adornos con movimiento más marcado, fuera de páginas capturadas (30 por segundo). */
internal const val AMBIENT_SMOOTH_FRAME_MS = 33L

/**
 * Reloj de los adornos que se mueven solos (barritas, ondas, fondos fluidos): milisegundos transcurridos.
 *
 * Una `InfiniteTransition` redibuja en cada refresco de la pantalla, y si el adorno está dentro de una página
 * capturada por el vidrio, cada redibujo obliga a capturar y desenfocar la página entera otra vez. Este reloj
 * avanza a [frameMs] y todos los adornos comparten la misma rejilla de tiempo, así que varios a la vez
 * cuestan un solo fotograma. Con [running] en falso, o con las animaciones del sistema apagadas, no dibuja nada.
 * Dentro de un reproductor que aún no se ve, espera dormido (ver [LocalPlayerAwake]).
 */
@Composable
internal fun rememberAmbientClock(
    running: Boolean = true,
    frameMs: Long = AMBIENT_FRAME_MS,
): LongState {
    val elapsed = remember { mutableLongStateOf(0L) }
    val awake = LocalPlayerAwake.current
    LaunchedEffect(running, frameMs, awake) {
        if (!running) return@LaunchedEffect
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        while (true) {
            awaitPlayerAwake(awake)
            val resumedFrom = elapsed.longValue
            val start = withFrameMillis { it }
            while (awake()) {
                elapsed.longValue = resumedFrom + awaitAmbientFrame(frameMs) - start
            }
        }
    }
    return elapsed
}

/** Duerme hasta la siguiente marca de la rejilla común y devuelve la hora de ese fotograma. */
internal suspend fun awaitAmbientFrame(frameMs: Long): Long {
    delay(ambientDelayMs(SystemClock.uptimeMillis(), frameMs))
    return withFrameMillis { it }
}

internal fun ambientDelayMs(nowMs: Long, frameMs: Long): Long = frameMs - nowMs.mod(frameMs)

/** Fracción recorrida, de 0 a 1, de un ciclo de [periodMs]. */
internal fun ambientPhase(elapsedMs: Long, periodMs: Int): Float =
    elapsedMs.mod(periodMs.toLong()).toFloat() / periodMs

/** Sube de 0 a 1 y vuelve a 0 en [periodMs], sin esquinas en los extremos. */
internal fun ambientPulse(elapsedMs: Long, periodMs: Int): Float =
    0.5f - 0.5f * cos(ambientPhase(elapsedMs, periodMs) * 2f * PI.toFloat())
