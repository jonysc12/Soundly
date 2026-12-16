package com.soundly.ui.screens.settings.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.repository.ThemeMode
import com.soundly.data.repository.FontMode
import com.soundly.data.repository.NavBarStyle
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.ui.theme.VisualEffectsState
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import com.soundly.ui.theme.VisualTopBarStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class InterfaceViewModel @Inject constructor(
    private val repository: UserSettingsRepository
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = repository.themeModeFlow

    val dynamicColorsEnabled: StateFlow<Boolean> = repository.dynamicColorsEnabledFlow

    val m3SeedColor: StateFlow<Int> = repository.m3SeedColorFlow

    val m3PaletteStyle: StateFlow<String> = repository.m3PaletteStyleFlow

    val vividColors: StateFlow<Boolean> = repository.vividColorsFlow

    val showHomePage: StateFlow<Boolean> = repository.showHomePageFlow

    val useLegacyAlbumDesigns: StateFlow<Boolean> = repository.useLegacyHomeAlbumDesignsFlow

    val fontMode: StateFlow<FontMode> = repository.fontModeFlow

    val animatedArtistArt: StateFlow<Boolean> = repository.animatedArtistArtFlow

    val artistLogoEnabled: StateFlow<Boolean> = repository.artistLogoFlow

    val signatureApiEnabled: StateFlow<Boolean> = repository.signatureApiEnabledFlow

    val signatureApiUrl: StateFlow<String> = repository.signatureApiUrlFlow

    val navBarStyle: StateFlow<NavBarStyle> = repository.navBarStyleFlow

    fun setNavBarStyle(style: NavBarStyle) {
        viewModelScope.launch {
            repository.updateNavBarStyle(style)
        }
    }

    val soundlyMiniPlayerBlur: StateFlow<Boolean> = repository.miniPlayerStyleFlow
        .map { it == MiniPlayerStyle.BLUR }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = repository.miniPlayerStyleFlow.value == MiniPlayerStyle.BLUR,
        )

    fun setSoundlyMiniPlayerBlur(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMiniPlayerStyle(if (enabled) MiniPlayerStyle.BLUR else MiniPlayerStyle.TINTED)
        }
    }

    val mochiNavBlurEnabled: StateFlow<Boolean> = repository.mochiNavBlurEnabledFlow

    fun setMochiNavBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMochiNavBlurEnabled(enabled)
        }
    }

    val mochiNavLiquidGlassEnabled: StateFlow<Boolean> = repository.mochiNavLiquidGlassEnabledFlow

    val visualEffects: StateFlow<VisualEffectsState> = repository.visualEffectsFlow

    fun setMochiNavLiquidGlassEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMochiNavLiquidGlassEnabled(enabled)
        }
    }

    fun setVisualRenderMode(mode: VisualRenderMode) {
        viewModelScope.launch {
            repository.updateVisualRenderMode(mode)
        }
    }

    fun setVisualGraphicsTier(tier: VisualGraphicsTier) {
        viewModelScope.launch {
            repository.updateVisualGraphicsTier(tier)
        }
    }

    fun setVisualTopBarStyle(style: VisualTopBarStyle) {
        viewModelScope.launch {
            repository.updateVisualTopBarStyle(style)
        }
    }

    fun setVisualShadowsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVisualShadowsEnabled(enabled)
        }
    }

    fun setVisualReduceMotion(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVisualReduceMotion(enabled)
        }
    }

    fun resetVisualEffectsDefaults() {
        viewModelScope.launch {
            repository.resetVisualEffectsDefaults()
        }
    }

    fun setShowHomePage(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateShowHomePage(enabled)
        }
    }

    fun setUseLegacyAlbumDesigns(useLegacy: Boolean) {
        viewModelScope.launch {
            repository.updateUseLegacyHomeAlbumDesigns(useLegacy)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.updateThemeMode(mode)
        }
    }

    fun setDynamicColorsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateDynamicColorsEnabled(enabled)
        }
    }

    fun setM3SeedColor(colorArgb: Int) {
        viewModelScope.launch {
            repository.updateM3SeedColor(colorArgb)
        }
    }

    fun setM3PaletteStyle(styleName: String) {
        viewModelScope.launch {
            repository.updateM3PaletteStyle(styleName)
        }
    }

    fun setVividColors(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVividColors(enabled)
        }
    }

    fun setFontMode(mode: FontMode) {
        viewModelScope.launch {
            repository.updateFontMode(mode)
        }
    }

    fun notifyCustomFontImported() {
        viewModelScope.launch {
            repository.notifyCustomFontUpdated()
        }
    }

    fun setAnimatedArtistArt(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAnimatedArtistArt(enabled)
        }
    }

    fun setArtistLogoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateArtistLogo(enabled)
        }
    }

    fun setSignatureApiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSignatureApiEnabled(enabled)
        }
    }

    fun setSignatureApiUrl(url: String) {
        viewModelScope.launch {
            repository.updateSignatureApiUrl(url)
        }
    }

    /** Prueba la URL configurada contra `GET {base}/v1/health`. */
    fun checkSignatureApi(baseUrl: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            onResult(com.soundly.data.canvas.ArtistSignatureRepository.checkHealth(baseUrl))
        }
    }
}
