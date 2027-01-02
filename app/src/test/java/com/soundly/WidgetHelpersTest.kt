package com.soundly

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.soundly.player.LyricLine
import com.soundly.player.LyricsUiState
import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import com.soundly.ui.widgets.WidgetCoverVariant
import com.soundly.ui.widgets.WidgetInk
import com.soundly.ui.widgets.applyVibrantChromeColor
import com.soundly.ui.widgets.buildWidgetShowcasePalette
import com.soundly.ui.widgets.computeWidgetHomeBackground
import com.soundly.ui.widgets.constellationWindow
import com.soundly.ui.widgets.formatWidgetDuration
import com.soundly.ui.widgets.formatWidgetRemaining
import com.soundly.ui.widgets.gapDotLight
import com.soundly.ui.widgets.resolveWidgetLyrics
import com.soundly.ui.widgets.showcaseCoverCornerRadius
import com.soundly.ui.widgets.vinylArmDegrees
import com.soundly.ui.widgets.wcagContrastRatio
import com.soundly.ui.widgets.wcagLuminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun resolveWidgetLyrics_picksSyncedActiveLine() {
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
        val moment = resolveWidgetLyrics(state)
        assertNotNull(moment)
        assertTrue(moment!!.isSynced)
        assertNull(moment.gap)
        assertEquals("First line", moment.lines[moment.index - 1].text)
        assertEquals("Active line", moment.current?.text)
        assertEquals("Next line", moment.lines[moment.index + 1].text)
        // Sin tiempos por palabra, la línea se enciende entera, como en la app.
        assertEquals("Active line".length.toFloat(), moment.revealed, 0.001f)
    }

    @Test
    fun resolveWidgetLyrics_handlesBeforeFirstAndAfterLastTimestamp() {
        val synced = listOf(
            LyricLine(timestampMs = 10_000L, text = "Intro"),
            LyricLine(timestampMs = 20_000L, text = "Chorus"),
        )
        val start = resolveWidgetLyrics(PlayerUiState(positionMs = 0L, lyrics = LyricsUiState(syncedLines = synced)))
        assertNotNull(start)
        // Antes de la primera línea hay una pausa: se ven los puntos y lo que viene después.
        assertEquals(-1, start!!.index)
        assertNull(start.current)
        assertEquals(0.025f, start.gap!!, 0.001f)
        assertEquals("Intro", start.lines[start.index + 1].text)

        val end = resolveWidgetLyrics(PlayerUiState(positionMs = 90_000L, lyrics = LyricsUiState(syncedLines = synced)))
        assertNotNull(end)
        assertEquals("Chorus", end!!.current?.text)
        assertEquals("Intro", end.lines[end.index - 1].text)
        assertEquals(end.lines.lastIndex, end.index)
    }

    @Test
    fun resolveWidgetLyrics_fallsBackToPlainLines() {
        val state = PlayerUiState(
            positionMs = 50_000L,
            durationMs = 100_000L,
            lyrics = LyricsUiState(
                plainText = "Line 0\nLine 1\n\nLine 2\nLine 3"
            ),
        )
        val moment = resolveWidgetLyrics(state)
        assertNotNull(moment)
        assertEquals(false, moment!!.isSynced)
        assertEquals(listOf("Line 0", "Line 1", "Line 2", "Line 3"), moment.lines.map { it.text })
        assertEquals("Line 2", moment.current?.text)
    }

    @Test
    fun resolveWidgetLyrics_returnsNullWhenEmpty() {
        assertNull(resolveWidgetLyrics(PlayerUiState()))
        assertNull(resolveWidgetLyrics(PlayerUiState(lyrics = LyricsUiState(plainText = " \n "))))
    }

    @Test
    fun resolveWidgetLyrics_sweepsWordByWord() {
        val line = StructuredLyricLine(
            text = "one two",
            startMs = 1_000L,
            endMs = 3_000L,
            words = listOf(TimedWord("one", 1_000L, 2_000L), TimedWord("two", 2_000L, 3_000L)),
        )
        fun revealedAt(positionMs: Long): Float {
            val moment = resolveWidgetLyrics(
                PlayerUiState(positionMs = positionMs - 250L, lyrics = LyricsUiState(structuredLines = listOf(line))),
            )
            return moment!!.revealed
        }
        assertEquals(1.5f, revealedAt(1_500L), 0.01f)
        assertEquals(5.5f, revealedAt(2_500L), 0.01f)
        assertEquals(7f, revealedAt(3_200L), 0.01f)
    }

    @Test
    fun resolveWidgetLyrics_countsInstrumentalGap() {
        val lines = listOf(
            StructuredLyricLine("before", startMs = 1_000L, endMs = 2_000L),
            StructuredLyricLine("after", startMs = 12_000L, endMs = 14_000L),
        )
        val moment = resolveWidgetLyrics(
            PlayerUiState(positionMs = 6_750L, lyrics = LyricsUiState(structuredLines = lines)),
        )
        assertEquals(0, moment!!.index)
        assertEquals(0.5f, moment.gap!!, 0.001f)
        assertEquals(1f, gapDotLight(0, 0.5f), 0.001f)
        assertEquals(0.909f, gapDotLight(1, 0.5f), 0.001f)
        assertEquals(0f, gapDotLight(2, 0.5f), 0.001f)
    }

    @Test
    fun constellationWindow_keepsTheSungWordInView() {
        assertEquals(0 until 5, constellationWindow(count = 5, singing = 2, capacity = 6))
        for (singing in 0 until 9) {
            val window = constellationWindow(count = 9, singing = singing, capacity = 6)
            assertTrue(singing in window)
            assertTrue(window.count() <= 6)
            assertTrue(window.last < 9)
        }
    }

    @Test
    fun vinylArm_restsOffTheRecordWhenPaused() {
        assertEquals(77f, vinylArmDegrees(isPlaying = false, progress = 0.5f), 0.001f)
        assertEquals(97f, vinylArmDegrees(isPlaying = true, progress = 0f), 0.001f)
        assertEquals(120f, vinylArmDegrees(isPlaying = true, progress = 2f), 0.001f)
    }

    @Test
    fun showcasePalette_matchesSoundlyMonoAndInterpolatesFocusLinearly() {
        val tolerance = 2.01f / 255f
        assertEquals(Color(0xFF0A0A0A), computeWidgetHomeBackground(isDark = true, seedColor = 0))
        assertEquals(Color(0xFFFFFFFF), computeWidgetHomeBackground(isDark = false, seedColor = 0))
        assertNotEquals(
            Color(0xFF0A0A0A),
            computeWidgetHomeBackground(isDark = true, seedColor = 0xFF4C6EF5.toInt()),
        )

        val darkMono = buildWidgetShowcasePalette(isDark = true, accent = null, focus = 1f, seedColor = 0)
        assertEquals(Color.White, darkMono.titleColor)
        assertEquals(Color(0xFFAAAAAA), darkMono.subtitleColor)
        assertEquals(Color.White, darkMono.playButtonBackground)
        assertEquals(Color(0xFF0A0A0A), darkMono.playButtonContent)

        val lightMono = buildWidgetShowcasePalette(isDark = false, accent = null, focus = 1f, seedColor = 0)
        assertEquals(Color(0xFF0A0A0A), lightMono.titleColor)
        assertEquals(Color(0xFF555555), lightMono.subtitleColor)
        assertEquals(Color(0xFF0A0A0A), lightMono.playButtonBackground)
        assertEquals(Color.White, lightMono.playButtonContent)

        val accents = listOf(Color(0xFFE91E63), Color(0xFF00BCD4), Color(0xFFFF9800))
        for (isDark in listOf(true, false)) {
            for (accent in accents) {
                val rest = buildWidgetShowcasePalette(isDark = isDark, accent = accent, focus = 0f)
                val focused = buildWidgetShowcasePalette(isDark = isDark, accent = accent, focus = 1f)
                assertEquals(rest.badgeBackground, focused.badgeBackground)
                assertEquals(rest.badgeContent, focused.badgeContent)
                assertEquals(rest.playHaloColor, focused.playHaloColor)

                for (step in 0..10) {
                    val f = step / 10f
                    val current = buildWidgetShowcasePalette(isDark = isDark, accent = accent, focus = f)
                    assertColorApprox(current.cardBackground, lerp(rest.cardBackground, focused.cardBackground, f), tolerance)
                    assertColorApprox(current.cardBorderStart, lerp(rest.cardBorderStart, focused.cardBorderStart, f), tolerance)
                    assertColorApprox(current.cardBorderMid, lerp(rest.cardBorderMid, focused.cardBorderMid, f), tolerance)
                    assertColorApprox(current.accentGlow, lerp(rest.accentGlow, focused.accentGlow, f), tolerance)
                }
            }
        }
    }

    @Test
    fun showcaseCoverCornerRadius_preservesSpotlightAndMiniRatios() {
        assertEquals(16f, showcaseCoverCornerRadius(92.dp, WidgetCoverVariant.Spotlight).value, 0.001f)
        assertEquals(14f, showcaseCoverCornerRadius(72.dp, WidgetCoverVariant.Mini).value, 0.001f)
        assertEquals(8f, showcaseCoverCornerRadius(46.dp, WidgetCoverVariant.Spotlight).value, 0.001f)
        assertEquals(7f, showcaseCoverCornerRadius(36.dp, WidgetCoverVariant.Mini).value, 0.001f)
    }

    @Test
    fun vibrantChromeColor_reproducesFloorPlusColorDodge() {
        val backdrop = Color(red = 0.28f, green = 0.14f, blue = 0.06f)
        val ink = Color(0xFFAAAAAA)
        val floor = 0.12f
        val dodged = applyVibrantChromeColor(backdrop = backdrop, ink = ink, floor = floor)

        val s = 0xAA / 255f
        val expectedR = ((backdrop.red + s * floor) / (1f - s)).coerceIn(0f, 1f)
        val expectedG = ((backdrop.green + s * floor) / (1f - s)).coerceIn(0f, 1f)
        val expectedB = ((backdrop.blue + s * floor) / (1f - s)).coerceIn(0f, 1f)
        // Un color guarda 8 bits por canal: el resultado puede variar medio paso.
        assertColorApprox(Color(expectedR, expectedG, expectedB, 1f), dodged, 0.5f / 255f + 1e-4f)
        assertTrue(dodged.red > dodged.green && dodged.green > dodged.blue)

        // Incluso sobre negro puro, el piso aditivo evita que ColorDodge colapse a cero.
        val onBlack = applyVibrantChromeColor(backdrop = Color.Black, ink = ink, floor = floor)
        assertTrue(wcagLuminance(onBlack) > 0.03f)
    }

    @Test
    fun widgetInkFromSamples_preservesGradientAndGuaranteesContrast() {
        val orangeToGreenBand = listOf(
            Color(0xFF472410),
            Color(0xFF3E2612),
            Color(0xFF2F2B16),
            Color(0xFF242E1A),
        )
        val ink = WidgetInk.fromSamples(orangeToGreenBand)
        val stops = ink.stops
        assertEquals(4, stops.size)
        // Extremo izquierdo cálido (naranja) y extremo derecho verdoso, como en Player.png.
        assertTrue(stops.first().red > stops.first().green && stops.first().green > stops.first().blue)
        assertTrue(stops.last().green > stops.last().red && stops.last().red > stops.last().blue)

        for (i in orangeToGreenBand.indices) {
            assertTrue(wcagContrastRatio(stops[i], orangeToGreenBand[i]) >= 4.5f)
        }

        // Sobre fondos muy oscuros donde ColorDodge puro no llega a 4.5:1, se aclara manteniendo el tinte.
        val deepNavyBand = listOf(Color(0xFF050814), Color(0xFF070C1C), Color(0xFF04060E))
        val liftedInk = WidgetInk.fromSamples(deepNavyBand)
        liftedInk.stops.forEachIndexed { idx, stop ->
            val ratio = wcagContrastRatio(stop, deepNavyBand[idx])
            assertTrue("Contraste insuficiente: $ratio", ratio >= 4.5f)
            assertTrue(stop.blue >= stop.red)
        }

        // Sobre fondo blanco brillante donde ningún aclarado alcanza 4.5:1, satura limpiamente en blanco.
        val brightBand = listOf(Color(0xFFE0E0E0), Color(0xFFF0F0F0))
        val brightInk = WidgetInk.fromSamples(brightBand)
        brightInk.stops.forEach { stop ->
            assertEquals(Color.White, stop)
        }
    }

    private fun assertColorApprox(expected: Color, actual: Color, tolerance: Float) {
        assertEquals(expected.red, actual.red, tolerance)
        assertEquals(expected.green, actual.green, tolerance)
        assertEquals(expected.blue, actual.blue, tolerance)
        assertEquals(expected.alpha, actual.alpha, tolerance)
    }
}
