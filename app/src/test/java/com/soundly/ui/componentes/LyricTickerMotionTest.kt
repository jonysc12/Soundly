package com.soundly.ui.componentes

import com.soundly.player.StructuredLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricTickerMotionTest {

    private fun line(start: Long, end: Long, text: String = "verso") =
        StructuredLyricLine(text = text, startMs = start, endMs = end)

    @Test
    fun `next line is shown slightly early once the current one ended`() {
        val lines = listOf(line(1_000, 3_000), line(3_400, 5_000))

        assertEquals(2_900L, lyricTickerPosition(lines, 2_900))
        assertEquals(3_100L, lyricTickerPosition(lines, 3_100))
        assertEquals(3_400L, lyricTickerPosition(lines, 3_250))
    }

    @Test
    fun `long instrumental gaps are not cut short`() {
        val lines = listOf(line(1_000, 3_000), line(9_000, 11_000))

        assertEquals(8_900L, lyricTickerPosition(lines, 8_900))
    }

    @Test
    fun `short lines change faster than long ones`() {
        val lines = listOf(line(0, 400), line(400, 9_000))

        assertEquals(260, lyricChangeMs(lines, LyricTickerSlot(LyricTickerSlot.LINE, 0)))
        assertEquals(520, lyricChangeMs(lines, LyricTickerSlot(LyricTickerSlot.LINE, 1)))
    }

    @Test
    fun `scroll never goes back and ends at the last word`() {
        val track = buildLyricScrollTrack(1_000, 5_000) { ms -> stepped(ms) }
        val samples = (0L..7_000L step 16L).map(track::offsetAt)

        assertEquals(0f, samples.first(), 0.01f)
        assertEquals(400f, samples.last(), 0.01f)
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a - 0.01f })
    }

    @Test
    fun `scroll spreads a sudden word jump over many frames`() {
        val track = buildLyricScrollTrack(1_000, 5_000) { ms -> stepped(ms) }
        val biggestFrame = (0L..7_000L step 16L).map(track::offsetAt).zipWithNext { a, b -> b - a }.max()

        assertTrue("frame de $biggestFrame px", biggestFrame < 5f)
    }

    /** Cuatro palabras que saltan 100 px de golpe. */
    private fun stepped(ms: Long): Float = ((ms - 1_000L) / 1_000L).coerceIn(0L, 4L) * 100f
}
