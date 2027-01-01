package com.soundly

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietUiGateTest {

    private fun now() = System.nanoTime() / 1_000_000L

    private suspend fun QuietUiGate.elapsed(quietMs: Long, maxWaitMs: Long): Long {
        val start = now()
        awaitQuiet(quietMs, maxWaitMs)
        return now() - start
    }

    private fun CoroutineScope.touchEvery(gate: QuietUiGate, periodMs: Long, times: Int): Job = launch {
        repeat(times) {
            delay(periodMs)
            gate.onInteraction()
        }
    }

    @Test
    fun `sin interfaz no espera`() = runBlocking {
        assertTrue(QuietUiGate(::now).elapsed(quietMs = 5_000, maxWaitMs = 5_000) < 1_000)
    }

    @Test
    fun `espera a que se pare de tocar`() = runBlocking {
        val gate = QuietUiGate(::now)
        gate.onInteraction()
        val touches = touchEvery(gate, periodMs = 50, times = 6)
        val elapsed = gate.elapsed(quietMs = 200, maxWaitMs = 10_000)
        assertTrue("$elapsed", elapsed >= 450)
        assertTrue(touches.isCompleted)
    }

    @Test
    fun `si no se para, no espera mas del maximo`() = runBlocking {
        val gate = QuietUiGate(::now)
        gate.onInteraction()
        val touches = touchEvery(gate, periodMs = 20, times = 500)
        val elapsed = gate.elapsed(quietMs = 2_000, maxWaitMs = 300)
        assertTrue("$elapsed", elapsed in 290..1_900)
        touches.cancel()
    }

    @Test
    fun `los que esperan salen de uno en uno`() = runBlocking {
        val gate = QuietUiGate(::now)
        gate.onInteraction()
        val exits = java.util.Collections.synchronizedList(mutableListOf<Long>())
        List(3) {
            launch {
                gate.awaitQuiet(quietMs = 100, maxWaitMs = 10_000)
                exits += now()
            }
        }.forEach { it.join() }
        assertTrue("$exits", exits.sorted().zipWithNext { a, b -> b - a }.all { it >= 250 })
    }
}
