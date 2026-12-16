package com.soundly

import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import com.soundly.ui.componentes.lyrics_line.Ink
import com.soundly.ui.componentes.lyrics_line.InkPathBuilder
import com.soundly.ui.componentes.lyrics_line.LineClock
import com.soundly.ui.componentes.lyrics_line.LineComposition
import com.soundly.ui.componentes.lyrics_line.LineFrame
import com.soundly.ui.componentes.lyrics_line.LineHand
import com.soundly.ui.componentes.lyrics_line.LineInputLine
import com.soundly.ui.componentes.lyrics_line.LineInputWord
import com.soundly.ui.componentes.lyrics_line.LineMotifs
import com.soundly.ui.componentes.lyrics_line.LinePhraseSetter
import com.soundly.ui.componentes.lyrics_line.LinePlayhead
import com.soundly.ui.componentes.lyrics_line.LineScript
import com.soundly.ui.componentes.lyrics_line.LineWordTiming
import com.soundly.ui.componentes.lyrics_line.SectionKind
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ContinuousLineTest {

    @Test
    fun lineHandCoversLatinAccentsNumeralsAndPunctuation() {
        val sample = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,'\"!?¡¿-–—:;()[]&/+…éñüáíóúç"
        for (ch in sample) {
            val g = LineHand.glyph(ch.code)
            assertNotNull("Missing glyph for '$ch'", g)
            assertTrue("Empty strokes for '$ch'", g!!.strokes.isNotEmpty())
            assertTrue("Non-positive advance for '$ch'", g.advance > 0f)
            if (ch.isLetter()) {
                assertTrue("Letter '$ch' should join", g.joins)
            } else {
                assertFalse("Non-letter '$ch' should not join", g.joins)
            }
        }
    }

    @Test
    fun motifsHaveLengthBeadsAndCrossings() {
        for (m in LineMotifs.WEAVE + LineMotifs.SWOOP) {
            assertTrue("Motif ${m.name} length <= 0", m.length > 0f)
            assertTrue("Motif ${m.name} width <= 0", m.width > 0f)
        }
        assertEquals(4, LineMotifs.BEATS.beads.size)
        assertEquals(3, LineMotifs.RIPPLE.beads.size)
        assertTrue("Figure eight should detect crossings", LineMotifs.EIGHT.glints.isNotEmpty())
        assertTrue("Loop should detect crossings", LineMotifs.LOOP.glints.isNotEmpty())
        assertTrue("Knot should detect crossings", LineMotifs.KNOT.glints.isNotEmpty())
        assertTrue("Cadence should detect crossings", LineMotifs.CADENCE.glints.isNotEmpty())
    }

    @Test
    fun inkPathSimplifiesGlowAndInterpolatesPoints() {
        val b = InkPathBuilder()
        b.moveTo(0f, 0f)
        b.cubicTo(0.5f, 1f, 1.5f, -1f, 2f, 0f, Ink.LETTER)
        val path = b.build()
        assertTrue(path.count > 2)
        assertTrue(path.length > 2f)
        assertTrue(path.glowStrokes.isNotEmpty())
        assertEquals(path.runs.size / 3, path.runWeights.size)
        assertTrue("Calligraphic curve should modulate multiple weight tiers", path.runWeights.toSet().size >= 2)
        assertEquals(0f, path.xAt(0f), 1e-4f)
        assertEquals(2f, path.xAt(path.length), 1e-4f)
        val dxMid = path.dxAt(path.length * 0.5f)
        val dyMid = path.dyAt(path.length * 0.5f)
        assertEquals(1f, kotlin.math.hypot(dxMid, dyMid), 1e-3f)
        assertTrue(path.inkAt(path.length * 0.5f))
    }

    @Test
    fun compositionIsDeterministicAndBoundedInMemory() {
        val lines = List(20) { i ->
            val start = 5_000L + i * 8_000L
            LineInputLine(
                startMs = start,
                text = "Line number ${i + 1} flows across the black page",
                endMs = start + 2_200L,
            )
        }
        val script = LineScript.synced(lines, durationMs = 190_000L)
        val c1 = LineComposition(script, LineComposition.seedOf("track-42"), 2.0f, LineHand::glyph) { null }
        val c2 = LineComposition(script, LineComposition.seedOf("track-42"), 2.0f, LineHand::glyph) { null }

        assertEquals(c1.sections.size, c2.sections.size)
        assertTrue(c1.sections.any { it.kind == SectionKind.BETWEEN && it.hasMotifs })

        val f1 = LineFrame()
        val f2 = LineFrame()
        for (ms in 0L..185_000L step 3_500L) {
            c1.frameAt(c1.cursorAt(ms), reduced = false, out = f1)
            c2.frameAt(c2.cursorAt(ms), reduced = false, out = f2)
            assertEquals("Frame mismatch at $ms ms", f1, f2)
            assertTrue(f1.penX.isFinite() && f1.penY.isFinite())
            assertTrue(f1.cameraX.isFinite() && f1.cameraY.isFinite())
        }
        assertTrue("Cache exceeded limit", c1.cachedSections <= LineComposition.CACHE_SECTIONS)
    }

    @Test
    fun adapterHandlesWordSyncedLineSyncedPlainInstrumentalAndTranslated() {
        // 1. Word-synced with separated punctuation
        val wordLines = listOf(
            StructuredLyricLine(
                text = "hello, world",
                startMs = 2_000L,
                endMs = 4_000L,
                words = listOf(
                    TimedWord("hello", 2_000L, 2_700L),
                    TimedWord(",", 2_700L, 2_800L),
                    TimedWord("world", 3_000L, 3_900L),
                ),
            ),
            StructuredLyricLine(
                text = "next line",
                startMs = 14_000L,
                endMs = 16_000L,
                words = listOf(
                    TimedWord("next", 14_000L, 14_500L),
                    TimedWord("line", 14_600L, 15_500L),
                ),
            ),
        )
        val wordUi = LyricsUiState(structuredLines = wordLines, timingMode = LyricsTimingMode.WORD)
        val wordScript = SoundlyLineScriptAdapter.buildScript(wordUi, wordLines, durationMs = 30_000L)
        assertEquals(2, wordScript.phrases.size)
        assertFalse(wordScript.phrases[0].estimated)
        assertEquals(2_000L, wordScript.phrases[0].wordStarts[0])
        assertEquals(3_000L, wordScript.phrases[0].wordStarts[1])
        assertEquals(3_900L, wordScript.phrases[0].endMs)

        // 2. Line-synced: caps line duration so long gap becomes instrumental motifs
        val lineSyncedUi = LyricsUiState(structuredLines = wordLines.map { it.copy(words = emptyList()) }, timingMode = LyricsTimingMode.LINE)
        val lineScript = SoundlyLineScriptAdapter.buildScript(lineSyncedUi, lineSyncedUi.structuredLines, durationMs = 30_000L)
        assertTrue(lineScript.phrases[0].estimated)
        assertTrue(lineScript.phrases[0].endMs < 6_000L)

        // 3. Translated lyrics override text cleanly
        val translated = listOf(
            StructuredLyricLine("hola mundo", 2_000L, 4_000L),
            StructuredLyricLine("siguiente línea", 14_000L, 16_000L),
        )
        val translatedScript = SoundlyLineScriptAdapter.buildScript(wordUi, wordLines, translatedLines = translated, durationMs = 30_000L)
        assertEquals("hola mundo", translatedScript.phrases[0].text)
        assertEquals("siguiente línea", translatedScript.phrases[1].text)

        // 4. Plain lyrics paced across song duration, skipping [Chorus] label
        val plainUi = LyricsUiState(
            plainText = "[Chorus]\nFirst plain line\nSecond plain line",
            timingMode = LyricsTimingMode.NONE,
        )
        val plainScript = SoundlyLineScriptAdapter.buildScript(plainUi, emptyList(), durationMs = 120_000L)
        assertTrue(plainScript.timed)
        assertEquals(2, plainScript.phrases.size)
        assertEquals("First plain line", plainScript.phrases[0].text)

        // 5. Instrumental track draws motifs across entire duration
        val instUi = LyricsUiState(plainText = "♪ Instrumental ♪", timingMode = LyricsTimingMode.NONE)
        assertTrue(SoundlyLineScriptAdapter.isInstrumental(instUi))
        assertTrue(SoundlyLineScriptAdapter.canRender(instUi, emptyList()))
        val instScript = SoundlyLineScriptAdapter.buildScript(instUi, emptyList(), durationMs = 90_000L)
        assertTrue(instScript.phrases.isEmpty())
        val instComp = LineComposition(instScript, LineComposition.seedOf("inst"), 2.0f, LineHand::glyph) { null }
        assertEquals(1, instComp.sections.size)
        assertEquals(SectionKind.CODA, instComp.sections[0].kind)
        assertTrue(instComp.sections[0].hasMotifs)
    }

    @Test
    fun clockAndPlayheadSmoothDriftAndRetraceOnSeek() {
        val clock = LineClock()
        val playhead = LinePlayhead()

        val t0 = clock.update(1_000_000_000L, 1_000L, advancing = true)
        assertEquals(1_000.0, t0, 1e-3)
        assertTrue(clock.jumped)
        playhead.update(1.0, 1_000L, jumped = false, reduced = false)

        // Small 16ms frame with tiny 5ms drift -> no jump, smooth lean
        val t1 = clock.update(1_016_000_000L, 1_021L, advancing = true)
        assertFalse(clock.jumped)
        assertTrue(abs(t1 - 1_016.0) < 3.0)

        // Big seek -> clock.jumped == true and playhead starts travelling smoothly
        val tSeek = clock.update(1_032_000_000L, 25_000L, advancing = true)
        assertTrue(clock.jumped)
        assertEquals(25_000.0, tSeek, 1e-3)

        val mid = playhead.update(8.0, 1_032L, jumped = true, reduced = false)
        assertTrue(playhead.travelling)
        assertTrue(mid < 8.0)

        val landed = playhead.update(8.0, 2_500L, jumped = false, reduced = false)
        assertFalse(playhead.travelling)
        assertEquals(8.0, landed, 1e-6)
    }

    @Test
    fun phraseSetterHandlesRtlDetection() {
        assertTrue(LinePhraseSetter.isRightToLeft("مرحبا بالعالم"))
        assertFalse(LinePhraseSetter.isRightToLeft("Hello world"))
        assertTrue(LineWordTiming.syllables("everything") >= 3)
    }

    @Test
    fun sustainedWordsWriteAtNaturalPaceAndConnectorGetsBreathingRoom() {
        val lines = listOf(
            LineInputLine(
                startMs = 1_000L,
                text = "melt with you",
                endMs = 4_200L,
                words = listOf(
                    LineInputWord(1_000L, "melt", 1_450L),
                    LineInputWord(1_450L, "with", 1_800L),
                    LineInputWord(1_800L, "you", 4_200L),
                ),
            ),
            LineInputLine(
                startMs = 4_250L,
                text = "next line",
                endMs = 5_500L,
                words = listOf(
                    LineInputWord(4_250L, "next", 4_750L),
                    LineInputWord(4_750L, "line", 5_500L),
                ),
            ),
        )
        val script = LineScript.synced(lines, durationMs = 10_000L)
        val gapMs = script.phrases[1].startMs - script.phrases[0].endMs
        assertTrue("Expected connector breathing gap >= ${LineScript.MIN_CONNECTOR_MS}ms, was $gapMs", gapMs >= LineScript.MIN_CONNECTOR_MS)

        val comp = LineComposition(
            script,
            LineComposition.seedOf("held-test"),
            aspect = 1.8f,
            overrideViewWidth = 7.0f,
            glyphOf = LineHand::glyph,
            wordOf = { null },
        )
        assertEquals(7.0f, comp.viewWidth, 1e-4f)
        val phraseSec = comp.sections[comp.sectionOfPhrase(0)]
        // Sustained last word ("you") should complete ~90%+ of its stroke well before 1000ms into the hold.
        val cursorAtMidHold = comp.cursorAt(2_750L) - comp.sectionOfPhrase(0)
        assertTrue("Held word should mostly finish writing naturally, fraction=$cursorAtMidHold", cursorAtMidHold > 0.90)
        assertTrue("Key fractions must remain monotone", phraseSec.keyFractions.toList().zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun punctuationDoesNotJoinHairlinesAcrossWords() {
        val script = LineScript.synced(
            listOf(LineInputLine(startMs = 500L, text = "hello! world", endMs = 2_200L)),
            durationMs = 5_000L,
        )
        val comp = LineComposition(script, LineComposition.seedOf("punct"), 1.6f, LineHand::glyph) { null }
        val phraseIdx = comp.sectionOfPhrase(0)
        val path = comp.geometry(phraseIdx).path
        var hasHair = false
        for (r in 0 until path.runs.size step 3) {
            if (path.runs[r + 2].toByte() == Ink.HAIR) hasHair = true
        }
        assertFalse("Exclamation mark before next word should lift cleanly without a hairline", hasHair)
    }
}
