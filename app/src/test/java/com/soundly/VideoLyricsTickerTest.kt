package com.soundly.ui.componentes

import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLyricsTickerTest {

    @Test
    fun `isTimedLyricPreview accepts positively timed lines and timed modes`() {
        val plainUntimed = listOf(
            StructuredLyricLine(text = "Line 1", startMs = 0L, endMs = 0L),
            StructuredLyricLine(text = "Line 2", startMs = 0L, endMs = 0L),
        )
        assertFalse(isTimedLyricPreview(LyricsUiState(timingMode = LyricsTimingMode.NONE), plainUntimed))
        assertFalse(isTimedLyricPreview(LyricsUiState(timingMode = LyricsTimingMode.WORD), emptyList()))

        val syncedLines = listOf(
            StructuredLyricLine(
                text = "Line 1",
                startMs = 500L,
                endMs = 2500L,
                words = listOf(TimedWord("Line", 500L, 1200L), TimedWord("1", 1200L, 2500L)),
            ),
            StructuredLyricLine(text = "Line 2", startMs = 2500L, endMs = 4500L),
        )
        assertTrue(isTimedLyricPreview(LyricsUiState(timingMode = LyricsTimingMode.NONE), syncedLines))

        val singleZeroStartLine = listOf(
            StructuredLyricLine(text = "Only", startMs = 0L, endMs = 3000L),
        )
        assertTrue(isTimedLyricPreview(LyricsUiState(timingMode = LyricsTimingMode.LINE), singleZeroStartLine))
    }

    @Test
    fun `resolveLyricTickerSlot shows intro dots when intro is at least 3500ms`() {
        val lines = listOf(
            StructuredLyricLine(text = "First sung line", startMs = 5000L, endMs = 8000L),
            StructuredLyricLine(text = "Second sung line", startMs = 8000L, endMs = 11000L),
        )

        val introSlot = resolveLyricTickerSlot(lines, positionMs = 1200L)
        assertEquals(LyricTickerSlot(LyricTickerSlot.GAP, -1), introSlot)
        assertEquals(0L to 5000L, resolveGapWindow(lines, introSlot))
    }

    @Test
    fun `resolveLyricTickerSlot reveals first line inside 1500ms lead-in for short intro`() {
        val lines = listOf(
            StructuredLyricLine(text = "Quick start", startMs = 2200L, endMs = 5000L),
        )

        assertEquals(
            LyricTickerSlot(LyricTickerSlot.NONE, -1),
            resolveLyricTickerSlot(lines, positionMs = 400L),
        )
        assertEquals(
            LyricTickerSlot(LyricTickerSlot.LINE, 0),
            resolveLyricTickerSlot(lines, positionMs = 1000L),
        )
    }

    @Test
    fun `resolveLyricTickerSlot detects blank instrumental line and mid-song gap`() {
        val lines = listOf(
            StructuredLyricLine(text = "Verse 1", startMs = 1000L, endMs = 4000L),
            StructuredLyricLine(text = "   ", startMs = 4000L, endMs = 8000L),
            StructuredLyricLine(text = "Bridge", startMs = 8000L, endMs = 10000L),
            StructuredLyricLine(text = "Chorus", startMs = 15000L, endMs = 18000L),
        )

        assertEquals(
            LyricTickerSlot(LyricTickerSlot.LINE, 0),
            resolveLyricTickerSlot(lines, positionMs = 2500L),
        )

        val blankSlot = resolveLyricTickerSlot(lines, positionMs = 5500L)
        assertEquals(LyricTickerSlot(LyricTickerSlot.GAP, 1), blankSlot)
        assertEquals(4000L to 8000L, resolveGapWindow(lines, blankSlot))

        val midGapSlot = resolveLyricTickerSlot(lines, positionMs = 12000L)
        assertEquals(LyricTickerSlot(LyricTickerSlot.GAP, 2), midGapSlot)
        assertEquals(10000L to 15000L, resolveGapWindow(lines, midGapSlot))
    }
}
