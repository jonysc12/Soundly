package com.soundly.ui.theme

import android.graphics.Color
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.ThemeMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.vocal.VocalRefresh
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.dynamicisland.DynamicIslandController
import com.soundly.ui.dynamicisland.DynamicIslandInAppHost
import com.soundly.ui.dynamicisland.IslandRenderTier
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * Configura los flags iniciales de ventana edge-to-edge y recorte de pantalla para Activities de `:app`.
 */
fun ComponentActivity.configureSoundlyWindowEdgeToEdge() {
    mochiEnableEdgeToEdge()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }
    window.isNavigationBarContrastEnforced = false
}

/**
 * Host visual compartido por [com.soundly.MainActivity] y [com.soundly.ui.screens.settings.Settings].
 * Centraliza `SoundlyTheme`, sincronización edge-to-edge, `VocalRefresh`, captura de fondo para Mochi
 * y la capa raíz de `DynamicIslandInAppHost`.
 */
@Composable
fun ComponentActivity.SoundlyWindowHost(
    userSettingsRepository: UserSettingsRepository,
    audioSettingsRepository: AudioSettingsRepository,
    dynamicIslandController: DynamicIslandController,
    onMaxPerformanceChanged: (Boolean) -> Unit = {},
    surfaceModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val themeState by userSettingsRepository.themeState.collectAsStateWithLifecycle()
    val maxPerformanceEnabled by remember(audioSettingsRepository) {
        audioSettingsRepository.audioSettingsFlow
            .map { it.maxPerformanceEnabled }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = audioSettingsRepository.audioSettingsFlow.value.maxPerformanceEnabled
    )
    LaunchedEffect(maxPerformanceEnabled) {
        onMaxPerformanceChanged(maxPerformanceEnabled)
        VocalRefresh.apply(window, window.decorView, maxPerformanceEnabled)
    }

    val isDark = when (themeState.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    LaunchedEffect(isDark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
        )
        window.isNavigationBarContrastEnforced = false
    }

    SoundlyTheme(
        themeMode = themeState.themeMode,
        dynamicColor = themeState.dynamicColorsEnabled,
        m3SeedColor = themeState.m3SeedColor,
        m3PaletteStyle = themeState.m3PaletteStyle,
        fontMode = themeState.fontMode,
        customFontVersion = themeState.customFontVersion,
        visualEffects = themeState.visualEffects,
    ) {
        Surface(
            modifier = surfaceModifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            val showInAppIsland by dynamicIslandController.shouldShowInAppOverlay.collectAsStateWithLifecycle()
            val islandPrefs by dynamicIslandController.preferences.collectAsStateWithLifecycle()
            val islandCaps = remember(this) {
                DeviceGraphicsCapabilities.evaluate(this)
            }
            val activeIslandTier = remember(islandPrefs.style, islandPrefs.renderMode, islandCaps) {
                islandCaps.resolveTier(islandPrefs.style, islandPrefs.renderMode)
            }
            val rootIslandBackdrop = if (showInAppIsland && activeIslandTier != IslandRenderTier.SOLID) {
                rememberMochiBackdrop(background = MaterialTheme.colorScheme.background)
            } else {
                null
            }

            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (rootIslandBackdrop != null) Modifier.mochiBackdropSource(rootIslandBackdrop)
                            else Modifier
                        ),
                ) {
                    content()
                }

                DynamicIslandInAppHost(
                    controller = dynamicIslandController,
                    mochiBackdrop = rootIslandBackdrop,
                )
            }
        }
    }
}
