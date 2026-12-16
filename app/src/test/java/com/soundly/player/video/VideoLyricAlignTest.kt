package com.soundly.player.video

import com.soundly.cloud.TimedCaption
import com.soundly.player.StructuredLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoLyricAlignTest {

    @Test
    fun `un intro del videoclip adelanta el reloj del video`() {
        val lines = verses("one two", "three four", "five six", "seven eight")
        val cues = lines.map { TimedCaption(it.startMs + 8_000L, it.text) }
        assertEquals(8_000L, videoOffsetMs(lines, cues))
    }

    @Test
    fun `subtitulos que no coinciden no inventan un desfase`() {
        val lines = verses("one two", "three four", "five six", "seven eight")
        val cues = listOf(
            TimedCaption(0, "otra cosa distinta"),
            TimedCaption(4_000, "nada que ver aqui"),
            TimedCaption(8_000, "completamente ajeno"),
            TimedCaption(12_000, "sin palabras comunes"),
        )
        assertNull(videoOffsetMs(lines, cues))
    }

    private fun verses(vararg texts: String): List<StructuredLyricLine> =
        texts.mapIndexed { index, text ->
            StructuredLyricLine(
                text = text,
                startMs = index * 4_000L,
                endMs = (index + 1) * 4_000L,
            )
        }
}
