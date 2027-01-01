package com.soundly.ui.componentes

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Las tarjetas interpolan al dibujar entre las dos puntas de la paleta: el color tiene que ser el de siempre. */
class ShowcaseFocusPaletteTest {

    private val accents = listOf(Color(0xFFE91E63), Color(0xFF00BCD4), Color(0xFFFFC107), Color(0xFF101418), Color.White)

    /** Dos escalones de 8 bits: lo que se pierde al redondear los extremos. */
    private val tolerance = 2.01f / 255f

    @Test
    fun `interpolar las puntas equivale a calcular la paleta de cada foco`() {
        for (isDark in listOf(true, false)) {
            val scheme = if (isDark) darkColorScheme() else lightColorScheme()
            for (accent in accents) {
                val rest = buildSoundlyShowcasePalette(scheme, isDark, accent, 0f)
                val focused = buildSoundlyShowcasePalette(scheme, isDark, accent, 1f)
                for (step in 0..20) {
                    val focus = step / 20f
                    val exact = buildSoundlyShowcasePalette(scheme, isDark, accent, focus)
                    val at = "oscuro=$isDark acento=$accent foco=$focus"
                    assertColor("fondo $at", exact.cardBackground, lerp(rest.cardBackground, focused.cardBackground, focus))
                    assertColor("borde $at", exact.cardBorderStart, lerp(rest.cardBorderStart, focused.cardBorderStart, focus))
                    assertColor("borde medio $at", exact.cardBorderMid, lerp(rest.cardBorderMid, focused.cardBorderMid, focus))
                    assertColor("brillo $at", exact.accentGlow, lerp(rest.accentGlow, focused.accentGlow, focus))
                }
            }
        }
    }

    @Test
    fun `los colores que las tarjetas leen una sola vez no dependen del foco`() {
        for (isDark in listOf(true, false)) {
            val scheme = if (isDark) darkColorScheme() else lightColorScheme()
            for (accent in accents) {
                val rest = buildSoundlyShowcasePalette(scheme, isDark, accent, 0f)
                val focused = buildSoundlyShowcasePalette(scheme, isDark, accent, 1f)
                assertEquals(
                    focused,
                    rest.copy(
                        cardBackground = focused.cardBackground,
                        cardBorderStart = focused.cardBorderStart,
                        cardBorderMid = focused.cardBorderMid,
                        accentGlow = focused.accentGlow,
                    ),
                )
            }
        }
    }

    private fun assertColor(what: String, expected: Color, actual: Color) {
        assertEquals("$what rojo", expected.red, actual.red, tolerance)
        assertEquals("$what verde", expected.green, actual.green, tolerance)
        assertEquals("$what azul", expected.blue, actual.blue, tolerance)
        assertEquals("$what alfa", expected.alpha, actual.alpha, tolerance)
    }
}
