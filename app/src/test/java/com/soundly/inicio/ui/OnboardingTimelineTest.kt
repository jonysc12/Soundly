package com.soundly.inicio.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTimelineTest {
    private val timeline = OnboardingTimeline

    @Test
    fun startsEmptyAndEndsSettled() {
        assertEquals(0f, timeline.title(0f), 0f)
        assertEquals(0f, timeline.logoPour(0f), 0f)
        assertEquals(0f, timeline.buttonScale(0f), 0f)
        assertEquals(0f, timeline.caption(0f), 0f)

        val end = timeline.TOTAL
        assertEquals(1f, timeline.title(end), 0f)
        assertEquals(1f, timeline.sweep(end), 0f)
        assertEquals(1f, timeline.logoPour(end), 0f)
        assertEquals(1f, timeline.logoScale(end), 0.003f)
        assertEquals(1f, timeline.buttonScale(end), 0.003f)
        assertEquals(0f, timeline.buttonInk(end), 0f)
        assertEquals(1f, timeline.arrow(end), 0f)
        assertEquals(1f, timeline.caption(end), 0f)
    }

    @Test
    fun buttonAppearsExactlyWhenTheDropArrives() {
        val justBefore = timeline.LANDING - 1f
        assertTrue(timeline.drop(justBefore) < 1f)
        assertFalse(timeline.hasLanded(justBefore))
        assertEquals(1f, timeline.drop(timeline.LANDING), 0f)
        assertTrue(timeline.hasLanded(timeline.LANDING))
        assertEquals(1f, timeline.buttonInk(timeline.LANDING), 0f)
        assertFalse(timeline.isInteractive(timeline.LANDING))
    }

    @Test
    fun wakeNeverOvertakesTheFrontAndBothFinish() {
        for (step in 0..100) {
            val p = step / 100f
            assertTrue("at $p", timeline.exitWake(p) <= timeline.exitFront(p))
        }
        assertEquals(1f, timeline.exitFront(1f), 0f)
        assertEquals(1f, timeline.exitWake(1f), 0f)
    }

    @Test
    fun welcomeIsFullyCoveredBeforeTheNextScreenCanShow() {
        // Navigating and fading in take longer than this margin, so the title never shows through.
        assertTrue(timeline.exitFront(timeline.EXIT_HANDOFF) > 0.9f)
        assertTrue(timeline.exitWake(timeline.EXIT_HANDOFF_UNREHEARSED) > 0.9f)
    }

    @Test
    fun dropIsRoundWhenItLeavesAndWhenItLands() {
        assertEquals(1f, dropStretch(0f), 0.001f)
        assertEquals(1f, dropStretch(1f), 0.001f)
        assertTrue(dropStretch(0.5f) > 1.3f)
    }
}
