package com.soundly

import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.dynamicisland.IslandRenderTier
import com.soundly.ui.theme.VisualEffectsState
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import com.soundly.ui.theme.VisualTopBarStyle
import com.soundly.ui.theme.resolveVisualEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiGraphicsLevel
import ui.feice.mochi.theme.MochiShadows
import ui.feice.mochi.theme.MochiTopBarStyle

class VisualEffectsResolutionTest {

    private fun report(
        sdkInt: Int,
        supportsAgsl: Boolean,
        supportsBlur: Boolean,
        supportsSoftShadows: Boolean = true,
    ) = DeviceGraphicsCapabilities.Report(
        sdkInt = sdkInt,
        totalRamBytes = 8L * 1024L * 1024L * 1024L,
        isLowRamDevice = false,
        glEsVersion = 0x30002,
        gpuRenderer = "Test GPU",
        isSoftwareGpu = false,
        supportsRenderEffect = supportsBlur,
        supportsAgslRuntimeShader = supportsAgsl,
        supportsCrossWindowBlur = supportsBlur,
        supportsSoftShadows = supportsSoftShadows,
        supportsWideColorGamut = sdkInt >= 26,
        maxRefreshRateHz = 120f,
        supportsHardwareAgsl = supportsAgsl,
        supportsMochiLiquidGlass = supportsAgsl,
        supportsMochiFrostedBlur = supportsBlur,
        hardwareAgslUnsupportedReason = if (supportsAgsl) null else "AGSL unavailable",
        mochiUnsupportedReason = if (supportsAgsl) null else "AGSL unavailable",
        mochiFrostedUnsupportedReason = if (supportsBlur) null else "Blur unavailable",
        bestSupportedTier = when {
            supportsAgsl -> IslandRenderTier.MOCHI_LIQUID_GLASS
            supportsBlur -> IslandRenderTier.MOCHI_FROSTED_GLASS
            else -> IslandRenderTier.SOLID
        },
    )

    @Test
    fun autoMode_picksLiquidGlassOnAgslCapableDevice() {
        val hw = report(sdkInt = 35, supportsAgsl = true, supportsBlur = true)
        val resolved = resolveVisualEffects(VisualEffectsState(), hw)

        assertEquals(VisualRenderMode.LIQUID_GLASS, resolved.effectiveMode)
        assertTrue(resolved.isLiquidGlassActive)
        assertTrue(resolved.isBlurActive)
        assertFalse(resolved.isFallbackActive)
        assertEquals(MochiGlassStyle.Regular, resolved.mochiGlass?.style)
        assertEquals(MochiGraphicsLevel.High, resolved.mochiGraphicsLevel)
        assertEquals(MochiTopBarStyle.GradientBlur, resolved.effectiveTopBarStyle)
    }

    @Test
    fun midTier_downgradesAgslShadersToFrostedGlass() {
        val hw = report(sdkInt = 35, supportsAgsl = true, supportsBlur = true)
        val state = VisualEffectsState(
            renderMode = VisualRenderMode.AUTO,
            graphicsTier = VisualGraphicsTier.MID,
        )
        val resolved = resolveVisualEffects(state, hw)

        assertEquals(VisualRenderMode.FROSTED_GLASS, resolved.effectiveMode)
        assertFalse(resolved.isLiquidGlassActive)
        assertTrue(resolved.isFrostedGlassActive)
        assertEquals(MochiGlassStyle.Frosted, resolved.mochiGlass?.style)
    }

    @Test
    fun android12_fallsBackToFrostedGlassWhenLiquidGlassRequested() {
        val hw = report(sdkInt = 31, supportsAgsl = false, supportsBlur = true)
        val state = VisualEffectsState(renderMode = VisualRenderMode.LIQUID_GLASS)
        val resolved = resolveVisualEffects(state, hw)

        assertEquals(VisualRenderMode.FROSTED_GLASS, resolved.effectiveMode)
        assertTrue(resolved.isFrostedGlassActive)
        assertTrue(resolved.isFallbackActive)
        assertEquals(MochiGlassStyle.Frosted, resolved.mochiGlass?.style)
    }

    @Test
    fun legacyAndroid_fallsBackToShadowsOnlyAndSolidFadeTopBar() {
        val hw = report(sdkInt = 28, supportsAgsl = false, supportsBlur = false)
        val resolved = resolveVisualEffects(
            VisualEffectsState(
                renderMode = VisualRenderMode.AUTO,
                topBarStyle = VisualTopBarStyle.GRADIENT_BLUR,
            ),
            hw,
        )

        assertEquals(VisualRenderMode.SHADOWS_ONLY, resolved.effectiveMode)
        assertTrue(resolved.isShadowsOnly)
        assertFalse(resolved.isBlurActive)
        assertNull(resolved.mochiGlass)
        assertEquals(MochiTopBarStyle.SolidFade, resolved.effectiveTopBarStyle)
    }

    @Test
    fun shadowsDisabledAndUltraTier_propagateToMochiPrimitives() {
        val hw = report(sdkInt = 35, supportsAgsl = true, supportsBlur = true)
        val state = VisualEffectsState(
            renderMode = VisualRenderMode.LIQUID_GLASS,
            graphicsTier = VisualGraphicsTier.ULTRA,
            shadowsEnabled = false,
            reduceMotion = true,
        )
        val resolved = resolveVisualEffects(state, hw)

        assertEquals(MochiGraphicsLevel.Extra, resolved.mochiGraphicsLevel)
        assertEquals(1.5f, resolved.effectiveBlurScale)
        assertEquals(MochiShadows.None, resolved.mochiShadows)
        assertFalse(resolved.shadowsEnabled)
        assertTrue(resolved.reduceMotion)
        assertNotNull(resolved.mochiMaterials.scrollEdge)
    }
}
