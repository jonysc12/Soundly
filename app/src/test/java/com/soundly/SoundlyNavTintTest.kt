package com.soundly.ui.componentes

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundlyNavTintTest {

    private val darkSurfaceVariant = Color(0xFF49454F)
    private val lightSurfaceVariant = Color(0xFFE7E0EC)
    private val albumPurple = Color(0xFF8570C2)

    @Test
    fun `resolveSoundlyTintPillColor stays opaque when blur is disabled`() {
        val normalDark = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = darkSurfaceVariant,
            onBase = Color.White,
            isDark = true,
            vividColors = false,
            isBlur = false,
        )
        assertEquals(blendOnSurface(albumPurple, darkSurfaceVariant, 0.40f), normalDark)
        assertEquals(1f, normalDark.alpha, 0.0001f)

        val vividDark = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = darkSurfaceVariant,
            onBase = Color.White,
            isDark = true,
            vividColors = true,
            isBlur = false,
        )
        assertEquals(blendOnSurface(albumPurple, darkSurfaceVariant, 0.65f), vividDark)
        assertEquals(1f, vividDark.alpha, 0.0001f)
    }

    @Test
    fun `resolveSoundlyTintPillColor makes album tint translucent when Soundly blur is active`() {
        val blurredDark = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = darkSurfaceVariant,
            onBase = Color.White,
            isDark = true,
            vividColors = false,
            isBlur = true,
        )
        assertEquals(0.32f, blurredDark.alpha, 0.01f)
        // Retains the album purple hue (blue channel dominates red/green)
        assertTrue(blurredDark.blue > blurredDark.red)
        assertTrue(blurredDark.red > blurredDark.green)

        val blurredDarkVivid = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = darkSurfaceVariant,
            onBase = Color.White,
            isDark = true,
            vividColors = true,
            isBlur = true,
        )
        assertEquals(0.36f, blurredDarkVivid.alpha, 0.01f)

        val blurredLight = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = lightSurfaceVariant,
            onBase = Color.Black,
            isDark = false,
            vividColors = false,
            isBlur = true,
        )
        assertEquals(0.24f, blurredLight.alpha, 0.01f)
    }

    @Test
    fun `resolveSoundlyTintPillColor keeps near-black and light-vivid cases visible`() {
        val nearBlack = Color(0xFF060606)
        val blurredBlackCover = resolveSoundlyTintPillColor(
            adaptedAccent = nearBlack,
            surfaceVariant = Color(0xFF1A1A1A),
            onBase = Color.White,
            isDark = true,
            vividColors = false,
            isBlur = true,
        )
        assertEquals(0.32f, blurredBlackCover.alpha, 0.01f)
        assertTrue(blurredBlackCover.red > 0.15f)

        val lightVivid = resolveSoundlyTintPillColor(
            adaptedAccent = albumPurple,
            surfaceVariant = lightSurfaceVariant,
            onBase = Color.Black,
            isDark = false,
            vividColors = true,
            isBlur = true,
        )
        assertEquals(albumPurple.copy(alpha = 0.18f), lightVivid)
    }
}
