package com.soundly

import androidx.compose.ui.geometry.Offset
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import com.soundly.ui.componentes.lyrics_constellation.ConstellationScripts
import com.soundly.ui.componentes.lyrics_constellation.FluidPoint
import com.soundly.ui.componentes.lyrics_constellation.FluidSpring
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstellationLyricsTest {

    @Test
    fun fluidSpringConvergesSmoothlyAndPreservesVelocityOnRetarget() {
        val drift = FluidSpring(1.15f, 0.78f)
        val critically = FluidSpring(0.50f, 1.0f)

        assertEquals(0f, drift.progress(0L), 1e-4f)
        assertTrue(drift.progress(450L) > 0.4f)
        assertTrue(drift.progress(4_000L) in 0.99f..1.01f)
        assertTrue(critically.progress(2_000L) in 0.995f..1.005f)

        val point = FluidPoint(Offset.Zero, drift)
        point.retarget(Offset(400f, 120f))
        repeat(15) { point.step(1f / 60f) }
        val midPos = point.value
        val midVel = point.velocity
        assertTrue(midPos.x > 50f)
        assertTrue(midVel.x > 10f)

        // Interrupt mid-flight: position must remain continuous on the very next frame.
        point.retarget(Offset(100f, -80f))
        val after = point.step(1f / 60f)
        assertTrue(kotlin.math.abs(after.x - midPos.x) < 40f)
    }

    @Test
    fun adapterHandlesWordSyncedHeldNotesTranslationsPlainAndInstrumental() {
        val lines = listOf(
            StructuredLyricLine(
                text = "shine bright tonight",
                startMs = 1_000L,
                endMs = 3_400L,
                words = listOf(
                    TimedWord("shine", 1_000L, 1_900L), // 900ms -> held note!
                    TimedWord("bright", 1_950L, 2_350L),
                    TimedWord("tonight", 2_400L, 3_400L), // 1000ms -> held note!
                ),
            ),
            StructuredLyricLine(
                text = "under silver skies",
                startMs = 8_000L,
                endMs = 10_200L,
                words = listOf(
                    TimedWord("under", 8_000L, 8_600L),
                    TimedWord("silver", 8_650L, 9_300L),
                    TimedWord("skies", 9_350L, 10_200L),
                ),
            ),
        )
        val translations = listOf(
            StructuredLyricLine("brilla fuerte esta noche", 1_000L, 3_400L),
            StructuredLyricLine("bajo cielos plateados", 8_000L, 10_200L),
        )
        val uiState = LyricsUiState(
            structuredLines = lines,
            timingMode = LyricsTimingMode.WORD,
        )

        val input = SoundlyConstellationAdapter.buildInput(uiState, lines, translations, durationMs = 20_000L)
        assertFalse(input.isInstrumental)
        assertEquals(2, input.lines.size)
        assertEquals("brilla fuerte esta noche", input.translations[0])

        val figures = SoundlyConstellationAdapter.chartConstellations(input, "track-42", 1080f, 1920f)
        assertEquals(2, figures.size)
        assertEquals(3, figures[0].stars.size)
        assertTrue("900ms word should be marked held", figures[0].stars[0].isHeld)
        assertFalse("400ms word should not be marked held", figures[0].stars[1].isHeld)
        assertTrue("1000ms word should be marked held", figures[0].stars[2].isHeld)
        assertEquals("brilla fuerte esta noche", figures[0].translation)

        // Plain text fallback paces into timed constellation figures.
        val plain = LyricsUiState(plainText = "First star falls\nSecond star rises", timingMode = LyricsTimingMode.NONE)
        val plainInput = SoundlyConstellationAdapter.buildInput(plain, emptyList(), durationMs = 60_000L)
        assertFalse(plainInput.isInstrumental)
        assertEquals(2, plainInput.lines.size)

        // Instrumental produces an instrumental input for the Celestial Orrery.
        val inst = LyricsUiState(plainText = "♪ Instrumental ♪", timingMode = LyricsTimingMode.NONE)
        val instInput = SoundlyConstellationAdapter.buildInput(inst, emptyList(), durationMs = 120_000L)
        assertTrue(instInput.isInstrumental)
    }

    @Test
    fun chartIsDeterministicPerTrackAndDistinctAcrossTracks() {
        val lines = listOf(
            StructuredLyricLine("one two three four", 1_000L, 4_000L),
            StructuredLyricLine("five six seven", 4_500L, 7_500L),
        )
        val ui = LyricsUiState(structuredLines = lines, timingMode = LyricsTimingMode.LINE)
        val input = SoundlyConstellationAdapter.buildInput(ui, lines, durationMs = 12_000L)

        val a1 = SoundlyConstellationAdapter.chartConstellations(input, "song-alpha", 1080f, 1920f)
        val a2 = SoundlyConstellationAdapter.chartConstellations(input, "song-alpha", 1080f, 1920f)
        val b = SoundlyConstellationAdapter.chartConstellations(input, "song-beta", 1080f, 1920f)

        assertEquals(a1[1].centre, a2[1].centre)
        assertEquals(a1[0].stars.map { it.at }, a2[0].stars.map { it.at })
        assertNotEquals(a1[1].centre, b[1].centre)
    }

    @Test
    fun unspacedCjkScriptsSplitIntoIndividualCharacterStars() {
        val units = ConstellationScripts.splitUnspacedUnits("星空の下で。")
        // '星', '空', 'の', '下', 'で。' -> 5 units (punctuation attaches to previous character)
        assertEquals(5, units.size)
        assertEquals("で。", units.last().first)
    }

    @Test
    fun disablingTranslationsSuppressesTranslatedAndEmbeddedLinesWithoutChangingFigures() {
        val lines = listOf(
            StructuredLyricLine("shine bright tonight", 1_000L, 4_000L, translation = "brilla hoy"),
            StructuredLyricLine("across the open sky", 4_500L, 7_500L, translation = "por el cielo"),
        )
        val extraSubs = listOf(
            StructuredLyricLine("brilla fuerte esta noche", 1_000L, 4_000L),
            StructuredLyricLine("a través del cielo", 4_500L, 7_500L),
        )
        val ui = LyricsUiState(structuredLines = lines, timingMode = LyricsTimingMode.LINE)

        val enabledInput = SoundlyConstellationAdapter.buildInput(
            lyrics = ui,
            lines = lines,
            translatedLines = extraSubs,
            durationMs = 12_000L,
            allowTranslations = true,
        )
        val disabledInput = SoundlyConstellationAdapter.buildInput(
            lyrics = ui,
            lines = lines,
            translatedLines = extraSubs,
            durationMs = 12_000L,
            allowTranslations = false,
        )

        assertEquals(listOf("brilla fuerte esta noche", "a través del cielo"), enabledInput.translations)
        assertEquals(listOf<String?>(null, null), disabledInput.translations)

        val enabledFigures = SoundlyConstellationAdapter.chartConstellations(enabledInput, "track-tr", 1080f, 1920f)
        val disabledFigures = SoundlyConstellationAdapter.chartConstellations(disabledInput, "track-tr", 1080f, 1920f)
        assertEquals(enabledFigures.map { it.centre }, disabledFigures.map { it.centre })
        assertTrue(disabledFigures.all { it.translation == null })
    }

    @Test
    fun interludeStateAnchorsOrreryToFinishedVerseAndHandoffsToNextVerse() {
        val lines = listOf(
            StructuredLyricLine("first verse shining bright", 3_000L, 5_000L),
            StructuredLyricLine("after long instrumental pause", 10_000L, 12_000L),
            StructuredLyricLine("quick follow up", 13_000L, 15_000L),
        )
        val ui = LyricsUiState(structuredLines = lines, timingMode = LyricsTimingMode.LINE)
        val input = SoundlyConstellationAdapter.buildInput(ui, lines, durationMs = 20_000L)
        val figures = SoundlyConstellationAdapter.chartConstellations(input, "track-interlude", 1080f, 1920f)

        assertTrue(SoundlyConstellationAdapter.hasIntroInterlude(figures))
        assertTrue(SoundlyConstellationAdapter.hasMidInterludeAfter(figures, 0))
        assertFalse(SoundlyConstellationAdapter.hasMidInterludeAfter(figures, 1))

        // Intro interlude before verse 0 anchors at figure 0 center, then condenses before start.
        val introActive = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 1_500L)
        assertTrue(introActive.inInterlude)
        assertEquals(0, introActive.anchorFigureIndex)

        val introLeadOut = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 2_900L)
        assertFalse(introLeadOut.inInterlude)
        assertEquals(0, introLeadOut.anchorFigureIndex)

        // During comet flight from verse 0's last star into verse 0 center, Orrery waits before blooming.
        val midEntryFlight = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 5_350L)
        assertFalse(midEntryFlight.inInterlude)
        assertEquals(0, midEntryFlight.anchorFigureIndex)

        // Once the comet lands, the Orrery opens anchored at verse 0 center.
        val midOpen = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 7_500L)
        assertTrue(midOpen.inInterlude)
        assertEquals(0, midOpen.anchorFigureIndex)

        // Right before verse 1 and just as verse 1 starts, the receding Orrery stays anchored at verse 0
        // (never teleporting to verse 1) so the collapse seamlessly fires the comet to verse 1.
        val midLeadOut = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 9_900L)
        assertFalse(midLeadOut.inInterlude)
        assertEquals(0, midLeadOut.anchorFigureIndex)

        val rightAtNextStart = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 10_050L)
        assertFalse(rightAtNextStart.inInterlude)
        assertEquals(0, rightAtNextStart.anchorFigureIndex)

        // Short gap between verse 1 and verse 2 does not enter an interlude.
        val shortGap = SoundlyConstellationAdapter.interludeState(figures, isInstrumental = false, atMs = 12_500L)
        assertFalse(shortGap.inInterlude)

        // Instrumental tracks keep the centered screen-space Orrery active.
        val instrumental = SoundlyConstellationAdapter.interludeState(emptyList(), isInstrumental = true, atMs = 4_000L)
        assertTrue(instrumental.inInterlude)
        assertEquals(-1, instrumental.anchorFigureIndex)
    }
}
