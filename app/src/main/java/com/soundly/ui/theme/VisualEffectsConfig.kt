@file:Suppress("ktlint:compose:compositionlocal-allowlist")

package com.soundly.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiGraphicsLevel
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiShadows
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.mochiGlassMaterials

/**
 * Canalización global de renderizado visual de Soundly respaldada íntegramente por Mochi 0.4.1
 * (Vidrio líquido AGSL, Vidrio esmerilado Mochi / RenderEffect y Sombras suaves).
 */
enum class VisualRenderMode {
    AUTO,
    LIQUID_GLASS,
    FROSTED_GLASS,
    SHADOWS_ONLY,
}

/**
 * Nivel de calidad gráfica mapeado directamente sobre [MochiGraphicsLevel].
 */
enum class VisualGraphicsTier(val mochiLevel: MochiGraphicsLevel) {
    MID(MochiGraphicsLevel.Mid),
    HIGH(MochiGraphicsLevel.High),
    ULTRA(MochiGraphicsLevel.Extra),
}

/**
 * Estilo global de desenfoque/borde en barras superiores al desplazarse contenido por debajo.
 */
enum class VisualTopBarStyle(val mochiStyle: MochiTopBarStyle) {
    FROSTED(MochiTopBarStyle.Frosted),
    GRADIENT_BLUR(MochiTopBarStyle.GradientBlur),
    TRANSLUCENT_FADE(MochiTopBarStyle.TranslucentFade),
    SOLID_FADE(MochiTopBarStyle.SolidFade),
}

@Immutable
data class VisualEffectsState(
    val renderMode: VisualRenderMode = VisualRenderMode.AUTO,
    val graphicsTier: VisualGraphicsTier = VisualGraphicsTier.HIGH,
    val topBarStyle: VisualTopBarStyle = VisualTopBarStyle.GRADIENT_BLUR,
    val shadowsEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
)

@Immutable
data class ResolvedVisualEffects(
    val configuredMode: VisualRenderMode,
    val effectiveMode: VisualRenderMode,
    val graphicsTier: VisualGraphicsTier,
    val mochiGraphicsLevel: MochiGraphicsLevel,
    val configuredTopBarStyle: VisualTopBarStyle,
    val effectiveTopBarStyle: MochiTopBarStyle,
    val shadowsEnabled: Boolean,
    val reduceMotion: Boolean,
    val capabilities: DeviceGraphicsCapabilities.Report,
    val mochiGlass: MochiGlass?,
    val mochiMaterials: MochiMaterials,
    val mochiShadows: MochiShadows,
) {
    val isLiquidGlassActive: Boolean
        get() = effectiveMode == VisualRenderMode.LIQUID_GLASS && mochiGraphicsLevel >= MochiGraphicsLevel.High

    val isFrostedGlassActive: Boolean
        get() = effectiveMode == VisualRenderMode.FROSTED_GLASS

    val isBlurActive: Boolean
        get() = effectiveMode != VisualRenderMode.SHADOWS_ONLY && capabilities.supportsMochiFrostedBlur

    val isShadowsOnly: Boolean
        get() = effectiveMode == VisualRenderMode.SHADOWS_ONLY

    val isFallbackActive: Boolean
        get() = configuredMode != VisualRenderMode.AUTO && configuredMode != effectiveMode

    val effectiveBlurScale: Float
        get() = if (mochiGraphicsLevel == MochiGraphicsLevel.Extra) 1.5f else 1f

    val mochiFrostedGlass: MochiGlass?
        get() = if (isBlurActive) FrostedMochiGlass else null

    /**
     * Resuelve la materialización Mochi para superficies flotantes o controles esmerilados:
     * - Si [forceFrosted] es true, usa siempre [MochiGlassStyle.Frosted] mientras el desenfoque esté activo.
     * - Si no, sigue al material primario ([mochiGlass], Vidrio líquido o Vidrio esmerilado).
     */
    fun resolveSurfaceGlass(
        forceFrosted: Boolean = false,
        tint: Color? = null,
        adaptive: Boolean = false,
        fallback: Color? = null,
    ): MochiGlass? {
        if (!isBlurActive) return null
        val base = if (forceFrosted) FrostedMochiGlass else (mochiGlass ?: FrostedMochiGlass)
        return base.copy(
            tint = tint ?: base.tint,
            adaptive = adaptive,
            fallback = fallback ?: base.fallback,
        )
    }
}

val LocalVisualEffects = staticCompositionLocalOf<ResolvedVisualEffects?> { null }

internal val FrostedMochiGlass = MochiGlass(style = MochiGlassStyle.Frosted)

fun resolveVisualEffects(
    state: VisualEffectsState,
    capabilities: DeviceGraphicsCapabilities.Report,
): ResolvedVisualEffects {
    val agslShadersUsable = capabilities.supportsHardwareAgsl && state.graphicsTier != VisualGraphicsTier.MID
    val effectiveMode = when (state.renderMode) {
        VisualRenderMode.AUTO -> when {
            agslShadersUsable -> VisualRenderMode.LIQUID_GLASS
            capabilities.supportsMochiFrostedBlur -> VisualRenderMode.FROSTED_GLASS
            else -> VisualRenderMode.SHADOWS_ONLY
        }
        VisualRenderMode.LIQUID_GLASS -> when {
            agslShadersUsable -> VisualRenderMode.LIQUID_GLASS
            capabilities.supportsMochiFrostedBlur -> VisualRenderMode.FROSTED_GLASS
            else -> VisualRenderMode.SHADOWS_ONLY
        }
        VisualRenderMode.FROSTED_GLASS -> when {
            capabilities.supportsMochiFrostedBlur -> VisualRenderMode.FROSTED_GLASS
            else -> VisualRenderMode.SHADOWS_ONLY
        }
        VisualRenderMode.SHADOWS_ONLY -> VisualRenderMode.SHADOWS_ONLY
    }

    val effectiveTopBarStyle = when {
        effectiveMode == VisualRenderMode.SHADOWS_ONLY -> {
            if (state.topBarStyle == VisualTopBarStyle.TRANSLUCENT_FADE) {
                MochiTopBarStyle.TranslucentFade
            } else {
                MochiTopBarStyle.SolidFade
            }
        }
        !capabilities.supportsRenderEffect && state.topBarStyle.mochiStyle.blurs -> {
            MochiTopBarStyle.SolidFade
        }
        else -> state.topBarStyle.mochiStyle
    }

    val baseScrollEdge = MochiScrollEdge.of(effectiveTopBarStyle)
    val scaledScrollEdge = if (state.graphicsTier == VisualGraphicsTier.ULTRA && effectiveTopBarStyle.blurs) {
        baseScrollEdge.copy(blur = baseScrollEdge.blur * 1.25f)
    } else {
        baseScrollEdge
    }

    val mochiGlass: MochiGlass? = when (effectiveMode) {
        VisualRenderMode.LIQUID_GLASS -> MochiGlassDefaults.Regular
        VisualRenderMode.FROSTED_GLASS -> FrostedMochiGlass
        VisualRenderMode.SHADOWS_ONLY,
        VisualRenderMode.AUTO -> null
    }

    val materials = if (mochiGlass != null) {
        val menuGlass = if (effectiveMode == VisualRenderMode.LIQUID_GLASS) {
            MochiGlassDefaults.Thick
        } else {
            FrostedMochiGlass
        }
        mochiGlassMaterials(
            glass = mochiGlass,
            menu = menuGlass,
            scrollEdge = scaledScrollEdge,
        )
    } else {
        MochiMaterials(scrollEdge = scaledScrollEdge)
    }

    val shadows = if (state.shadowsEnabled) MochiShadows() else MochiShadows.None

    return ResolvedVisualEffects(
        configuredMode = state.renderMode,
        effectiveMode = effectiveMode,
        graphicsTier = state.graphicsTier,
        mochiGraphicsLevel = state.graphicsTier.mochiLevel,
        configuredTopBarStyle = state.topBarStyle,
        effectiveTopBarStyle = effectiveTopBarStyle,
        shadowsEnabled = state.shadowsEnabled,
        reduceMotion = state.reduceMotion,
        capabilities = capabilities,
        mochiGlass = mochiGlass,
        mochiMaterials = materials,
        mochiShadows = shadows,
    )
}

object VisualEffectsSyncStore {
    const val PREFS_NAME = "soundly_theme_sync_cache"
    const val KEY_RENDER_MODE = "visual_render_mode"
    const val KEY_GRAPHICS_TIER = "visual_graphics_tier"
    const val KEY_TOP_BAR_STYLE = "visual_top_bar_style"
    const val KEY_SHADOWS_ENABLED = "visual_shadows_enabled"
    const val KEY_REDUCE_MOTION = "visual_reduce_motion"

    fun read(prefs: SharedPreferences): VisualEffectsState {
        val renderMode = enumOrDefault(prefs.getString(KEY_RENDER_MODE, null), VisualRenderMode.AUTO)
        val graphicsTier = enumOrDefault(prefs.getString(KEY_GRAPHICS_TIER, null), VisualGraphicsTier.HIGH)
        val topBarStyle = enumOrDefault(prefs.getString(KEY_TOP_BAR_STYLE, null), VisualTopBarStyle.GRADIENT_BLUR)
        val shadowsEnabled = prefs.getBoolean(KEY_SHADOWS_ENABLED, true)
        val reduceMotion = prefs.getBoolean(KEY_REDUCE_MOTION, false)
        return VisualEffectsState(
            renderMode = renderMode,
            graphicsTier = graphicsTier,
            topBarStyle = topBarStyle,
            shadowsEnabled = shadowsEnabled,
            reduceMotion = reduceMotion,
        )
    }

    fun write(prefs: SharedPreferences, state: VisualEffectsState) {
        prefs.edit()
            .putString(KEY_RENDER_MODE, state.renderMode.name)
            .putString(KEY_GRAPHICS_TIER, state.graphicsTier.name)
            .putString(KEY_TOP_BAR_STYLE, state.topBarStyle.name)
            .putBoolean(KEY_SHADOWS_ENABLED, state.shadowsEnabled)
            .putBoolean(KEY_REDUCE_MOTION, state.reduceMotion)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: fallback
}

@Composable
fun rememberSyncedVisualEffectsState(): VisualEffectsState {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(VisualEffectsSyncStore.PREFS_NAME, Context.MODE_PRIVATE)
    }
    var state by remember(prefs) { mutableStateOf(VisualEffectsSyncStore.read(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, _ ->
            state = VisualEffectsSyncStore.read(shared)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}
