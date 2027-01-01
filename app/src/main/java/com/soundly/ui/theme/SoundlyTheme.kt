package com.soundly.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.core.view.WindowCompat
import com.soundly.data.repository.FontMode
import com.soundly.data.repository.ThemeMode
import com.soundly.ui.componentes.GlobalFeatureInDevelopmentHost
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import java.io.File
import ui.feice.mochi.anim.LocalMochiReduceMotion
import ui.feice.mochi.effect.content.MochiThemeRevealHost
import ui.feice.mochi.effect.content.MochiThemeRevealState
import ui.feice.mochi.effect.content.rememberMochiThemeRevealState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.LocalMochiControlPalette
import ui.feice.mochi.theme.MochiColorScheme
import ui.feice.mochi.theme.MochiControlPalette
import ui.feice.mochi.theme.MochiGraphics
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiTextStyles
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.PaletteStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.animateMochiColorScheme
import ui.feice.mochi.theme.defaultTextStyles

const val SOUNDLY_MONOCHROME_SEED = 0

private object SoundlyMono {
    val LightBackground = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFAFAFA)
    val LightSurfaceVariant = Color(0xFFD0D0D0)
    val LightOnBackground = Color(0xFF0A0A0A)
    val LightOnSurfaceVariant = Color(0xFF555555)

    val DarkBackground = Color(0xFF0A0A0A)
    val DarkSurface = Color(0xFF141414)
    val DarkSurfaceVariant = Color(0xFF1E1E1E)
    val DarkOnBackground = Color.White
    val DarkOnSurfaceVariant = Color(0xFFAAAAAA)
    val DarkOutline = Color(0xFF2A2A2A)
}

private val SoundlyLightColors = lightColorScheme(
    primary = SoundlyMono.LightOnBackground,
    onPrimary = Color.White,
    primaryContainer = SoundlyMono.LightSurfaceVariant,
    onPrimaryContainer = SoundlyMono.LightOnBackground,
    secondary = SoundlyMono.LightOnSurfaceVariant,
    onSecondary = Color.White,
    secondaryContainer = SoundlyMono.LightSurface,
    onSecondaryContainer = SoundlyMono.LightOnBackground,
    background = SoundlyMono.LightBackground,
    onBackground = SoundlyMono.LightOnBackground,
    surface = SoundlyMono.LightSurface,
    onSurface = SoundlyMono.LightOnBackground,
    surfaceVariant = SoundlyMono.LightSurfaceVariant,
    onSurfaceVariant = SoundlyMono.LightOnSurfaceVariant,
    surfaceContainerLowest = SoundlyMono.LightBackground,
    surfaceContainerLow = SoundlyMono.LightSurface,
    surfaceContainer = SoundlyMono.LightSurface,
    surfaceContainerHigh = SoundlyMono.LightSurfaceVariant,
    surfaceContainerHighest = SoundlyMono.LightSurfaceVariant,
    outline = SoundlyMono.LightOnSurfaceVariant.copy(alpha = 0.5f),
    outlineVariant = SoundlyMono.LightSurfaceVariant.copy(alpha = 0.5f)
)

private val SoundlyDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = SoundlyMono.DarkBackground,
    primaryContainer = SoundlyMono.DarkSurfaceVariant,
    onPrimaryContainer = Color.White,
    secondary = SoundlyMono.DarkOnSurfaceVariant,
    onSecondary = Color.Black,
    secondaryContainer = SoundlyMono.DarkSurface,
    onSecondaryContainer = Color.White,
    background = SoundlyMono.DarkBackground,
    onBackground = SoundlyMono.DarkOnBackground,
    surface = SoundlyMono.DarkSurface,
    onSurface = SoundlyMono.DarkOnBackground,
    surfaceVariant = SoundlyMono.DarkSurfaceVariant,
    onSurfaceVariant = SoundlyMono.DarkOnSurfaceVariant,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = SoundlyMono.DarkSurface,
    surfaceContainer = SoundlyMono.DarkSurfaceVariant,
    surfaceContainerHigh = SoundlyMono.DarkOutline,
    surfaceContainerHighest = Color(0xFF333333),
    outline = SoundlyMono.DarkOutline,
    outlineVariant = SoundlyMono.DarkOutline
)

val LocalIsDarkTheme = staticCompositionLocalOf { false }
val LocalMochiThemeRevealState = staticCompositionLocalOf<MochiThemeRevealState?> { null }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SoundlyTheme(
    themeMode: ThemeMode? = null,
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    m3SeedColor: Int = SOUNDLY_MONOCHROME_SEED,
    m3PaletteStyle: String = PaletteStyle.TonalSpot.name,
    fontMode: FontMode = FontMode.SOUNDLY,
    customFontVersion: Long = 0L,
    typography: Typography? = null,
    visualEffects: VisualEffectsState? = null,
    materials: MochiMaterials? = null,
    content: @Composable () -> Unit
) {
    val isDark = if (themeMode != null) {
        when (themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
    } else {
        darkTheme
    }

    val colorSchemeMode = when (themeMode) {
        ThemeMode.LIGHT -> if (dynamicColor) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
        ThemeMode.DARK -> if (dynamicColor) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
        ThemeMode.SYSTEM -> if (dynamicColor) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        null -> if (isDark) {
            if (dynamicColor) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
        } else {
            if (dynamicColor) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
        }
    }

    // Siempre en modo Tonal (TonalSpot)
    val resolvedPaletteStyle = PaletteStyle.TonalSpot

    val controller = remember {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = Color(m3SeedColor),
            paletteStyle = resolvedPaletteStyle,
        )
    }
    SideEffect {
        if (controller.colorSchemeMode != colorSchemeMode) {
            controller.colorSchemeMode = colorSchemeMode
        }
        val keyColorValue = Color(m3SeedColor)
        if (controller.keyColor != keyColorValue) {
            controller.keyColor = keyColorValue
        }
        if (controller.paletteStyle != resolvedPaletteStyle) {
            controller.paletteStyle = resolvedPaletteStyle
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isForegroundResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var pendingSnapOnResume by remember(lifecycleOwner) {
        mutableStateOf(!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    isForegroundResumed = false
                    pendingSnapOnResume = true
                }
                Lifecycle.Event.ON_START -> {
                    pendingSnapOnResume = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    isForegroundResumed = true
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isForegroundResumed, pendingSnapOnResume) {
        if (isForegroundResumed && pendingSnapOnResume) {
            withFrameNanos { }
            pendingSnapOnResume = false
        }
    }

    val revealState = rememberMochiThemeRevealState()
    val useMonochrome = !dynamicColor && m3SeedColor == SOUNDLY_MONOCHROME_SEED
    val targetMochiColors = if (useMonochrome) {
        remember(isDark) {
            (if (isDark) SoundlyDarkColors else SoundlyLightColors).toMochiColorScheme(isDark)
        }
    } else {
        controller.currentColorScheme()
    }
    val animatedMochiColors = animateMochiColorScheme(
        target = targetMochiColors,
        animate = !revealState.isRevealing && isForegroundResumed && !pendingSnapOnResume,
    )
    val m3Colors = remember(animatedMochiColors) { animatedMochiColors.toM3ColorScheme() }

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(isDark, view) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val context = LocalContext.current
    val syncedVisualEffects = visualEffects ?: rememberSyncedVisualEffectsState()
    val graphicsCaps = remember(context) { DeviceGraphicsCapabilities.evaluate(context) }
    val resolvedEffects = remember(syncedVisualEffects, graphicsCaps) {
        resolveVisualEffects(syncedVisualEffects, graphicsCaps)
    }
    LaunchedEffect(resolvedEffects.mochiGraphicsLevel) {
        if (MochiGraphics.level != resolvedEffects.mochiGraphicsLevel) {
            MochiGraphics.level = resolvedEffects.mochiGraphicsLevel
        }
    }
    val effectiveMaterials = materials ?: resolvedEffects.mochiMaterials
    val effectiveShadows = resolvedEffects.mochiShadows

    val resolvedCustomFontVersion = remember(fontMode, customFontVersion) {
        when {
            fontMode != FontMode.CUSTOM -> 0L
            customFontVersion > 0L -> customFontVersion
            else -> File(context.filesDir, "fonts/custom_font.ttf").lastModified()
        }
    }
    val resolvedTypography = remember(fontMode, typography, resolvedCustomFontVersion) {
        typography ?: getTypographyForMode(context, fontMode)
    }
    val mochiTextStyles = remember(resolvedTypography, fontMode, resolvedCustomFontVersion) {
        defaultTextStyles().withFontFamily(resolvedTypography.bodyLarge.fontFamily)
    }

    MochiThemeRevealHost(revealState, Modifier.fillMaxSize()) {
        MochiTheme(
            colors = animatedMochiColors,
            textStyles = mochiTextStyles,
            materials = effectiveMaterials,
            shadows = effectiveShadows,
            systemBarAppearance = false,
        ) {
            ProvideMochiOverscroll {
                MaterialTheme(
                    colorScheme = m3Colors,
                    motionScheme = MotionScheme.expressive(),
                    typography = resolvedTypography,
                ) {
                    val baseControlPalette = LocalMochiControlPalette.current
                    val resolvedControlPalette = remember(baseControlPalette, isDark, animatedMochiColors.primary) {
                        val primaryLum = animatedMochiColors.primary.luminance()
                        if (isDark && primaryLum > 0.55f) {
                            // MochiSwitch usa thumb blanco por defecto; oscurecer el track cuando primary es
                            // blanco (monocromático oscuro) o pastel claro evita que el switch se vea plano.
                            val darkenAmount = ((primaryLum - 0.55f) / 0.45f).coerceIn(0.24f, 0.50f)
                            val trackColor = lerp(animatedMochiColors.primary, Color(0xFF141416), darkenAmount)
                            baseControlPalette?.copy(switchTrack = trackColor)
                                ?: MochiControlPalette(thumb = Color.White, switchTrack = trackColor)
                        } else {
                            baseControlPalette
                        }
                    }
                    CompositionLocalProvider(
                        LocalMochiControlPalette provides resolvedControlPalette,
                        LocalIsDarkTheme provides isDark,
                        LocalMochiThemeRevealState provides revealState,
                        LocalVisualEffects provides resolvedEffects,
                        LocalMochiReduceMotion provides (if (resolvedEffects.reduceMotion) true else null),
                    ) {
                        GlobalFeatureInDevelopmentHost {
                            content()
                        }
                    }
                }
            }
        }
    }
}

private fun MochiTextStyles.withFontFamily(fontFamily: FontFamily?): MochiTextStyles {
    if (fontFamily == null) return this
    return copy(
        displayLarge = displayLarge.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        displayMedium = displayMedium.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        displaySmall = displaySmall.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        headlineLarge = headlineLarge.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        headlineMedium = headlineMedium.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        headlineSmall = headlineSmall.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        titleLarge = titleLarge.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        titleMedium = titleMedium.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        titleSmall = titleSmall.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        bodyLarge = bodyLarge.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        bodyMedium = bodyMedium.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        bodySmall = bodySmall.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        labelLarge = labelLarge.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        labelMedium = labelMedium.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        labelSmall = labelSmall.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        largeTitle = largeTitle.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        navTitle = navTitle.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        body = body.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        subhead = subhead.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
        footnote = footnote.copy(fontFamily = fontFamily, fontSynthesis = FontSynthesis.Weight),
    )
}

private fun ColorScheme.toMochiColorScheme(isDark: Boolean): MochiColorScheme = MochiColorScheme(
    isDark = isDark,
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    inversePrimary = inversePrimary,
    secondary = secondary,
    onSecondary = onSecondary,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
    tertiary = tertiary,
    onTertiary = onTertiary,
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = onTertiaryContainer,
    background = background,
    onBackground = onBackground,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onSurfaceVariant,
    surfaceTint = surfaceTint,
    inverseSurface = inverseSurface,
    inverseOnSurface = inverseOnSurface,
    error = error,
    onError = onError,
    errorContainer = errorContainer,
    onErrorContainer = onErrorContainer,
    outline = outline,
    outlineVariant = outlineVariant,
    scrim = scrim,
    shadow = Color.Black,
    surfaceBright = surfaceBright,
    surfaceDim = surfaceDim,
    surfaceContainerLowest = surfaceContainerLowest,
    surfaceContainerLow = surfaceContainerLow,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHighest,
)

private fun MochiColorScheme.toM3ColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        inversePrimary = inversePrimary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = outlineVariant,
        surfaceTint = surfaceTint,
        scrim = scrim,
        surfaceBright = surfaceBright,
        surfaceDim = surfaceDim,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
    )
}
