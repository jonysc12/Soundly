package com.soundly

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Espera a que nadie esté usando la pantalla para hacer lo que solo puede hacerse en el hilo principal y lo ocupa
 * más de un fotograma (crear un WebView, arrancar Cast). Hecho mientras se desliza, se nota como un tirón.
 *
 * Quienes esperan salen de uno en uno: juntos sumarían una sola congelación larga.
 *
 * Abrir la app cuenta como tocarla: así tampoco cae sobre los primeros fotogramas. Sin interfaz, por ejemplo si
 * solo arranca el servicio de reproducción, no espera nada.
 */
internal class QuietUiGate(private val now: () -> Long) {

    @Volatile
    private var lastInteraction = NEVER
    private val turn = Mutex()

    fun onInteraction() {
        lastInteraction = now()
    }

    /** Si llevan al menos [forMs] sin tocar la pantalla. */
    fun isQuiet(forMs: Long): Boolean = lastInteraction == NEVER || now() - lastInteraction >= forMs

    /** Vuelve cuando llevan [quietMs] sin tocar la pantalla o, si no se paran, a los [maxWaitMs]. */
    suspend fun awaitQuiet(quietMs: Long = QUIET_MS, maxWaitMs: Long = MAX_WAIT_MS) {
        if (lastInteraction == NEVER) return
        val deadline = now() + maxWaitMs
        turn.withLock {
            // El hueco va antes de salir: lo que haga quien sale ya no retiene el turno.
            delay(TURN_GAP_MS)
            while (true) {
                val pending = minOf(lastInteraction + quietMs, deadline) - now()
                if (pending <= 0L) return
                delay(pending)
            }
        }
    }

    private companion object {
        const val NEVER = Long.MIN_VALUE

        /** Deja acabar el deslizamiento que sigue solo al levantar el dedo. */
        const val QUIET_MS = 1_000L
        const val MAX_WAIT_MS = 8_000L
        const val TURN_GAP_MS = 300L
    }
}

internal val QuietUi = QuietUiGate(SystemClock::uptimeMillis)
