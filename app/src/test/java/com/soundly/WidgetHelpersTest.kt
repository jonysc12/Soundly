package com.soundly

import com.soundly.player.LyricLine
import com.soundly.player.LyricsUiState
import com.soundly.player.PlayerUiState
import com.soundly.ui.widgets.formatWidgetDuration
import com.soundly.ui.widgets.formatWidgetRemaining
import com.soundly.ui.widgets.resolveCurrentLyricsWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetHelpersTest {

    @Test
    fun formatWidgetDuration_handlesEdgeCases() {
        assertEquals("0:00", formatWidgetDuration(-5_000L))
        assertEquals("0:00", formatWidgetDuration(0L))
        assertEquals("0:09", formatWidgetDuration(9_400L))
        assertEquals("2:08", formatWidgetDuration(128_000L))
        assertEquals("12:34", formatWidgetDuration((12 * 60 + 34) * 1000L))
    }

    @Test
    fun formatWidgetRemaining_handlesEdgeCases() {
        assertEquals("-3:21", formatWidgetRemaining(0L, 201_000L))
        assertEquals("-1:13", formatWidgetRemaining(128_000L, 201_000L))
        assertEquals("-0:00", formatWidgetRemaining(250_000L, 201_000L))
        assertEquals("-0:00", formatWidgetRemaining(0L, 0L))
    }

    @Test
    fun resolveCurrentLyricsWindow_picksSyncedActiveLine() {
        val state = PlayerUiState(
            positionMs = 15_000L,
            durationMs = 180_000L,
            lyrics = LyricsUiState(
                syncedLines = listOf(
                    LyricLine(timestampMs = 5_000L, text = "First line"),
                    LyricLine(timestampMs = 14_000L, text = "Active line"),
                    LyricLine(timestampMs = 24_000L, text = "Next line"),
                )
            ),
        )
        val window = resolveCurrentLyricsWindow(state)
        assertNotNull(window)
        assertTrue(window!!.isSynced)
        assertEquals("First line", window.previous)
        assertEquals("Active line", window.current)
        assertEquals("Next line", window.next)
    }

    @Test
    fun resolveCurrentLyricsWindow_handlesBeforeFirstAndAfterLastTimestamp() {
        val synced = listOf(
            LyricLine(timestampMs = 10_000L, text = "Intro"),
            LyricLine(timestampMs = 20_000L, text = "Chorus"),
        )
        val startWindow = resolveCurrentLyricsWindow(
            PlayerUiState(positionMs = 0L, lyrics = LyricsUiState(syncedLines = synced))
        )
        assertNotNull(startWindow)
        assertNull(startWindow!!.previous)
        assertEquals("Intro", startWindow.current)
        assertEquals("Chorus", startWindow.next)

        val endWindow = resolveCurrentLyricsWindow(
            PlayerUiState(positionMs = 90_000L, lyrics = LyricsUiState(syncedLines = synced))
        )
        assertNotNull(endWindow)
        assertEquals("Intro", endWindow!!.previous)
        assertEquals("Chorus", endWindow.current)
        assertNull(endWindow.next)
    }

    @Test
    fun resolveCurrentLyricsWindow_fallsBackToPlainLines() {
        val state = PlayerUiState(
            positionMs = 50_000L,
            durationMs = 100_000L,
            lyrics = LyricsUiState(
                plainText = "Line 0\nLine 1\nLine 2\nLine 3"
            ),
        )
        val window = resolveCurrentLyricsWindow(state)
        assertNotNull(window)
        assertEquals(false, window!!.isSynced)
        assertEquals("Line 2", window.current)
        assertEquals("Line 1", window.previous)
        assertEquals("Line 3", window.next)
    }

    @Test
    fun resolveCurrentLyricsWindow_returnsNullWhenEmpty() {
        assertNull(resolveCurrentLyricsWindow(PlayerUiState()))
    }
}
