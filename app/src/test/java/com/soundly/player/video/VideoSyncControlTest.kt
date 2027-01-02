package com.soundly.player.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VideoSyncControlTest {

    @Test
    fun `un desfase de medio segundo largo se corrige en menos de cuatro sin saltar`() {
        for (start in listOf(600.0, -600.0, 90.0, -45.0)) {
            var drift = start
            repeat(40) {
                val correction = VideoSyncControl.correct(drift.toLong())
                assertTrue("saltó con $drift", correction is VideoCorrection.Speed)
                drift += TICK_MS * ((correction as VideoCorrection.Speed).value - 1f)
            }
            assertTrue("empezó en $start y quedó en $drift", abs(drift) < 40.0)
        }
    }

    @Test
    fun `cuando ya va bien no se toca y cuando va muy lejos se salta`() {
        assertEquals(VideoCorrection.Speed(1f), VideoSyncControl.correct(15))
        assertEquals(VideoCorrection.Speed(1f), VideoSyncControl.correct(-20))
        assertEquals(VideoCorrection.Jump, VideoSyncControl.correct(1_500))
        assertEquals(VideoCorrection.Jump, VideoSyncControl.correct(-1_500))
    }

    @Test
    fun `aprende lo que tarda en caer un salto`() {
        // Cayó 200 ms tarde: el siguiente se adelanta 200 más.
        assertEquals(350L, VideoSyncControl.learnLead(150, -200))
        assertEquals(50L, VideoSyncControl.learnLead(150, 100))
        assertEquals(0L, VideoSyncControl.learnLead(50, 400))
    }

    private companion object {
        const val TICK_MS = 100.0
    }
}
