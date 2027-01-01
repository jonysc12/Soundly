package com.soundly.ui.componentes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientClockTest {

    @Test
    fun `los adornos que arrancan en momentos distintos despiertan a la vez`() {
        val wakeUps = listOf(1_003L, 1_020L, 1_049L).map { it + ambientDelayMs(it, AMBIENT_FRAME_MS) }
        assertEquals(listOf(1_050L, 1_050L, 1_050L), wakeUps)
    }

    @Test
    fun `justo en la marca espera un paso entero y nunca cero`() {
        assertEquals(AMBIENT_FRAME_MS, ambientDelayMs(2_000L, AMBIENT_FRAME_MS))
        for (now in 0L..200L) assertTrue(ambientDelayMs(now, AMBIENT_SMOOTH_FRAME_MS) in 1L..AMBIENT_SMOOTH_FRAME_MS)
    }

    @Test
    fun `la fase recorre el ciclo y vuelve a empezar`() {
        assertEquals(0f, ambientPhase(0L, 2_000), 0f)
        assertEquals(0.25f, ambientPhase(500L, 2_000), 1e-4f)
        assertEquals(0.25f, ambientPhase(8_500L, 2_000), 1e-4f)
        assertTrue(ambientPhase(-160L, 960) in 0f..1f)
    }

    @Test
    fun `el pulso sube, baja y no se sale de rango`() {
        assertEquals(0f, ambientPulse(0L, 520), 1e-4f)
        assertEquals(1f, ambientPulse(260L, 520), 1e-4f)
        assertEquals(0f, ambientPulse(520L, 520), 1e-4f)
        for (t in 0L..2_000L step 7) assertTrue(ambientPulse(t, 650) in 0f..1f)
    }
}
