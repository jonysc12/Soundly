package com.soundly.cloud

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeTonalSpot
import ui.feice.mochi.anim.LocalMochiReduceMotion
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.theme.MochiColorScheme
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiGraphics
import ui.feice.mochi.theme.MochiGraphicsLevel
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiShadows
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.mochiGlassMaterials
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * Configura la ventana edge-to-edge y la transparencia de la barra de navegación para Activities de `:SoundlyCloud`.
 */
fun ComponentActivity.configureSoundlyCloudWindow() {
    mochiEnableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
}

/**
 * Host visual compartido para Activities de `:SoundlyCloud` (`SoundlyCloudActivity`, `DownloadManagerActivity`).
 * Sincroniza caché de tema e insets edge-to-edge en cada `ON_RESUME`.
 */
@Composable
fun ComponentActivity.SoundlyCloudWindowHost(
    content: @Composable () -> Unit,
) {
    var themeModeStr by remember { mutableStateOf("SYSTEM") }
    var dynamicColors by remember { mutableStateOf(false) }
    var m3SeedColor by remember { mutableIntStateOf(0) }

    val refreshThemeFromCache = remember(this) {
        {
            val prefs = getSharedPreferences("soundly_theme_sync_cache", Context.MODE_PRIVATE)
            val cachedMode = prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM"
            themeModeStr = intent.getStringExtra("theme_mode") ?: cachedMode
            dynamicColors = if (intent.hasExtra("dynamic_colors")) {
                intent.getBooleanExtra("dynamic_colors", false)
            } else {
                prefs.getBoolean("dynamic_colors_enabled", false)
            }
            m3SeedColor = if (intent.hasExtra("m3_seed_color")) {
                intent.getIntExtra("m3_seed_color", 0)
            } else {
                prefs.getInt("m3_seed_color", 0)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, refreshThemeFromCache) {
        refreshThemeFromCache()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshThemeFromCache()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isDark = when (themeModeStr) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }

    LaunchedEffect(isDark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { isDark },
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { isDark },
        )
        window.isNavigationBarContrastEnforced = false
    }

    SoundlyCloudTheme(
        darkTheme = isDark,
        dynamicColor = dynamicColors,
        m3SeedColor = m3SeedColor,
        content = content,
    )
}

private val SoundlyDarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color(0xFF0A0A0A),
    background = Color(0xFF0A0A0A),
    onBackground = Color.White,
    surface = Color(0xFF141414),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFFAAAAAA),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerLow = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1E1E1E),
    outline = Color(0xFF2A2A2A),
    outlineVariant = Color(0xFF2A2A2A)
)

private val SoundlyLightColors = lightColorScheme(
    primary = Color(0xFF0A0A0A),
    onPrimary = Color.White,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0A0A0A),
    surface = Color(0xFFFAFAFA),
    onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFFD0D0D0),
    onSurfaceVariant = Color(0xFF555555),
    surfaceContainer = Color(0xFFFAFAFA),
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainerHigh = Color(0xFFD0D0D0),
    outline = Color(0xFFFFFFFF),
    outlineVariant = Color(0xFFD0D0D0).copy(alpha = 0.5f)
)

private val SoundlyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 57.sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 45.sp),
    displaySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 36.sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 32.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 28.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 24.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp)
)

private fun buildSeedColorScheme(seedArgb: Int, isDark: Boolean): ColorScheme {
    val scheme = SchemeTonalSpot(
        Hct.fromInt(seedArgb),
        isDark,
        0.0,
        ColorSpec.SpecVersion.SPEC_2025
    )
    return if (isDark) {
        darkColorScheme(
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            inversePrimary = Color(scheme.inversePrimary),
            secondary = Color(scheme.secondary),
            onSecondary = Color(scheme.onSecondary),
            secondaryContainer = Color(scheme.secondaryContainer),
            onSecondaryContainer = Color(scheme.onSecondaryContainer),
            tertiary = Color(scheme.tertiary),
            onTertiary = Color(scheme.onTertiary),
            tertiaryContainer = Color(scheme.tertiaryContainer),
            onTertiaryContainer = Color(scheme.onTertiaryContainer),
            background = Color(scheme.background),
            onBackground = Color(scheme.onBackground),
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            surfaceTint = Color(scheme.surfaceTint),
            inverseSurface = Color(scheme.inverseSurface),
            inverseOnSurface = Color(scheme.inverseOnSurface),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
            errorContainer = Color(scheme.errorContainer),
            onErrorContainer = Color(scheme.onErrorContainer),
            outline = Color(scheme.outline),
            outlineVariant = Color(scheme.outlineVariant),
            scrim = Color(scheme.scrim),
            surfaceBright = Color(scheme.surfaceBright),
            surfaceDim = Color(scheme.surfaceDim),
            surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
            surfaceContainerLow = Color(scheme.surfaceContainerLow),
            surfaceContainer = Color(scheme.surfaceContainer),
            surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
            surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        )
    } else {
        lightColorScheme(
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            inversePrimary = Color(scheme.inversePrimary),
            secondary = Color(scheme.secondary),
            onSecondary = Color(scheme.onSecondary),
            secondaryContainer = Color(scheme.secondaryContainer),
            onSecondaryContainer = Color(scheme.onSecondaryContainer),
            tertiary = Color(scheme.tertiary),
            onTertiary = Color(scheme.onTertiary),
            tertiaryContainer = Color(scheme.tertiaryContainer),
            onTertiaryContainer = Color(scheme.onTertiaryContainer),
            background = Color(scheme.background),
            onBackground = Color(scheme.onBackground),
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            surfaceTint = Color(scheme.surfaceTint),
            inverseSurface = Color(scheme.inverseSurface),
            inverseOnSurface = Color(scheme.inverseOnSurface),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
            errorContainer = Color(scheme.errorContainer),
            onErrorContainer = Color(scheme.onErrorContainer),
            outline = Color(scheme.outline),
            outlineVariant = Color(scheme.outlineVariant),
            scrim = Color(scheme.scrim),
            surfaceBright = Color(scheme.surfaceBright),
            surfaceDim = Color(scheme.surfaceDim),
            surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
            surfaceContainerLow = Color(scheme.surfaceContainerLow),
            surfaceContainer = Color(scheme.surfaceContainer),
            surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
            surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        )
    }
}

@Composable
fun SoundlyCloudTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    m3SeedColor: Int = 0,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("soundly_theme_sync_cache", Context.MODE_PRIVATE)
    }
    var renderModeName by remember(prefs) {
        mutableStateOf(prefs.getString("visual_render_mode", "AUTO") ?: "AUTO")
    }
    var graphicsTierName by remember(prefs) {
        mutableStateOf(prefs.getString("visual_graphics_tier", "HIGH") ?: "HIGH")
    }
    var topBarStyleName by remember(prefs) {
        mutableStateOf(prefs.getString("visual_top_bar_style", "FROSTED") ?: "FROSTED")
    }
    var shadowsEnabled by remember(prefs) {
        mutableStateOf(prefs.getBoolean("visual_shadows_enabled", true))
    }
    var reduceMotion by remember(prefs) {
        mutableStateOf(prefs.getBoolean("visual_reduce_motion", false))
    }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { shared, _ ->
            renderModeName = shared.getString("visual_render_mode", "AUTO") ?: "AUTO"
            graphicsTierName = shared.getString("visual_graphics_tier", "HIGH") ?: "HIGH"
            topBarStyleName = shared.getString("visual_top_bar_style", "FROSTED") ?: "FROSTED"
            shadowsEnabled = shared.getBoolean("visual_shadows_enabled", true)
            reduceMotion = shared.getBoolean("visual_reduce_motion", false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val graphicsLevel = remember(graphicsTierName) {
        when (graphicsTierName) {
            "MID" -> MochiGraphicsLevel.Mid
            "ULTRA" -> MochiGraphicsLevel.Extra
            else -> MochiGraphicsLevel.High
        }
    }
    LaunchedEffect(graphicsLevel) {
        if (MochiGraphics.level != graphicsLevel) MochiGraphics.level = graphicsLevel
    }

    val colors = remember(darkTheme, dynamicColor, m3SeedColor, context) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            m3SeedColor != 0 -> buildSeedColorScheme(m3SeedColor, darkTheme)
            darkTheme -> SoundlyDarkColors
            else -> SoundlyLightColors
        }
    }
    val mochiColors = remember(colors, darkTheme) { colors.toMochiColorScheme(darkTheme) }
    val materials = remember(renderModeName, graphicsLevel, topBarStyleName) {
        val topStyle = when (topBarStyleName) {
            "GRADIENT_BLUR" -> MochiTopBarStyle.GradientBlur
            "TRANSLUCENT_FADE" -> MochiTopBarStyle.TranslucentFade
            "SOLID_FADE" -> MochiTopBarStyle.SolidFade
            else -> MochiTopBarStyle.Frosted
        }
        val effectiveRender = when (renderModeName) {
            "SHADOWS_ONLY" -> "SHADOWS_ONLY"
            "FROSTED_GLASS" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "FROSTED_GLASS" else "SHADOWS_ONLY"
            else -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && graphicsLevel >= MochiGraphicsLevel.High -> "LIQUID_GLASS"
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> "FROSTED_GLASS"
                else -> "SHADOWS_ONLY"
            }
        }
        val effectiveTop = if (effectiveRender == "SHADOWS_ONLY" || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (topStyle == MochiTopBarStyle.TranslucentFade) MochiTopBarStyle.TranslucentFade else MochiTopBarStyle.SolidFade
        } else {
            topStyle
        }
        val edge = MochiScrollEdge.of(effectiveTop)
        when (effectiveRender) {
            "LIQUID_GLASS" -> mochiGlassMaterials(MochiGlassDefaults.Regular, MochiGlassDefaults.Thick, edge)
            "FROSTED_GLASS" -> {
                val frosted = MochiGlass(style = MochiGlassStyle.Frosted)
                mochiGlassMaterials(frosted, frosted, edge)
            }
            else -> MochiMaterials(scrollEdge = edge)
        }
    }
    val shadows = remember(shadowsEnabled) { if (shadowsEnabled) MochiShadows() else MochiShadows.None }

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(darkTheme, view) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MochiTheme(
        colors = mochiColors,
        materials = materials,
        shadows = shadows,
        systemBarAppearance = false,
    ) {
        ProvideMochiOverscroll {
            CompositionLocalProvider(
                LocalMochiReduceMotion provides (if (reduceMotion) true else null),
            ) {
                MaterialTheme(
                    colorScheme = colors,
                    typography = SoundlyTypography,
                    content = content
                )
            }
        }
    }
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
