package com.soundly.ui.screens.settings.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AnimationSpeed
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.data.repository.MiniProgressBarThickness
import com.soundly.data.repository.MiniProgressBarType
import com.soundly.data.repository.NavBarStyle
import com.soundly.data.repository.PlayerExpansionMode
import com.soundly.data.repository.PlayerType
import com.soundly.data.repository.ProgressBarType
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.ui.theme.VisualEffectsState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AnimationsViewModel @Inject constructor(
    private val repository: UserSettingsRepository
) : ViewModel() {

    val expansionMode: StateFlow<PlayerExpansionMode> = repository.playerExpansionModeFlow

    val expansionSpeed: StateFlow<AnimationSpeed> = repository.expansionSpeedFlow

    val elevationSpeed: StateFlow<AnimationSpeed> = repository.elevationSpeedFlow

    val appMode: StateFlow<com.soundly.data.repository.AppMode> = repository.appModeFlow

    val miniPlayerStyle: StateFlow<MiniPlayerStyle> = repository.miniPlayerStyleFlow

    val navBarStyle: StateFlow<NavBarStyle> = repository.navBarStyleFlow

    val mochiNavBlurEnabled: StateFlow<Boolean> = repository.mochiNavBlurEnabledFlow

    val mochiNavLiquidGlassEnabled: StateFlow<Boolean> = repository.mochiNavLiquidGlassEnabledFlow

    val visualEffects: StateFlow<VisualEffectsState> = repository.visualEffectsFlow

    val progressBarType: StateFlow<ProgressBarType> = repository.progressBarTypeFlow

    val showThumb: StateFlow<Boolean> = repository.showThumbFlow

    val progressBarThickness: StateFlow<Float> = repository.progressBarThicknessFlow

    val artworkShape: StateFlow<ArtworkShape> = repository.artworkShapeFlow

    val playerType: StateFlow<PlayerType> = repository.playerTypeFlow

    val miniArtworkShape: StateFlow<ArtworkShape> = repository.miniArtworkShapeFlow

    val miniProgressBarType: StateFlow<MiniProgressBarType> = repository.miniProgressBarTypeFlow

    val miniProgressBarThickness: StateFlow<MiniProgressBarThickness> = repository.miniProgressBarThicknessFlow

    val showMiniPrevious: StateFlow<Boolean> = repository.showMiniPreviousFlow

    val swipeToDismiss: StateFlow<Boolean> = repository.swipeToDismissFlow

    val vividColors: StateFlow<Boolean> = repository.vividColorsFlow

    val lyricsExpansionSpeed: StateFlow<AnimationSpeed> = repository.lyricsExpansionSpeedFlow

    val useLyricsAgslAnimation: StateFlow<Boolean> = repository.useLyricsAgslAnimationFlow

    val showHomePage: StateFlow<Boolean> = repository.showHomePageFlow

    val textAlignCentered: StateFlow<Boolean> = repository.textAlignCenteredFlow

    val marqueeTextEnabled: StateFlow<Boolean> = repository.marqueeTextEnabledFlow

    val playerVideoAllowed = repository.playerVideoAllowedFlow
    val playerAnimatedArtwork = repository.playerAnimatedArtworkFlow

    val carouselEnabled: StateFlow<Boolean> = repository.carouselEnabledFlow

    val showPlayerLyricsPreview: StateFlow<Boolean> = repository.showPlayerLyricsPreviewFlow

    val modernFullBleedArtwork: StateFlow<Boolean> = repository.modernFullBleedArtworkFlow

    val openPlayerOnSongClick: StateFlow<Boolean> = repository.openPlayerOnSongClickFlow

    fun setExpansionMode(mode: PlayerExpansionMode) {
        viewModelScope.launch {
            repository.updatePlayerExpansionMode(mode)
        }
    }

    fun setExpansionSpeed(speed: AnimationSpeed) {
        viewModelScope.launch {
            repository.updateExpansionSpeed(speed)
        }
    }

    fun setElevationSpeed(speed: AnimationSpeed) {
        viewModelScope.launch {
            repository.updateElevationSpeed(speed)
        }
    }

    fun setProgressBarType(type: ProgressBarType) {
        viewModelScope.launch {
            // Prevent changes if Modern player is active
            if (playerType.value == PlayerType.MODERN) return@launch
            repository.updateProgressBarType(type)
        }
    }

    fun setShowThumb(show: Boolean) {
        viewModelScope.launch {
            // Prevent changes if Modern player is active
            if (playerType.value == PlayerType.MODERN) return@launch
            repository.updateShowThumb(show)
        }
    }

    fun setProgressBarThickness(thickness: Float) {
        viewModelScope.launch {
            // Prevent changes if Modern player is active
            if (playerType.value == PlayerType.MODERN) return@launch
            repository.updateProgressBarThickness(thickness)
        }
    }

    fun setArtworkShape(shape: ArtworkShape) {
        viewModelScope.launch {
            repository.updateArtworkShape(shape)
        }
    }

    fun setPlayerType(type: PlayerType) {
        viewModelScope.launch {
            repository.updatePlayerType(type)
            if (type == PlayerType.MODERN) {
                repository.updateProgressBarType(ProgressBarType.PLANE)
                repository.updateShowThumb(false)
                repository.updateProgressBarThickness(11f)
            }
        }
    }

    fun setMiniArtworkShape(shape: ArtworkShape) {
        viewModelScope.launch {
            repository.updateMiniArtworkShape(shape)
        }
    }

    fun setMiniProgressBarType(type: MiniProgressBarType) {
        viewModelScope.launch {
            repository.updateMiniProgressBarType(type)
        }
    }

    fun setMiniProgressBarThickness(thickness: MiniProgressBarThickness) {
        viewModelScope.launch {
            repository.updateMiniProgressBarThickness(thickness)
        }
    }

    fun setShowMiniPrevious(show: Boolean) {
        viewModelScope.launch {
            repository.updateShowMiniPrevious(show)
        }
    }

    fun setSwipeToDismiss(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSwipeToDismiss(enabled)
        }
    }

    fun setVividColors(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVividColors(enabled)
        }
    }

    fun setTextAlignCentered(centered: Boolean) {
        viewModelScope.launch {
            repository.updateTextAlignCentered(centered)
        }
    }

    fun setMarqueeTextEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMarqueeTextEnabled(enabled)
        }
    }

    fun setPlayerVideoAllowed(allowed: Boolean) {
        viewModelScope.launch {
            repository.updatePlayerVideoAllowed(allowed)
        }
    }

    fun setPlayerAnimatedArtwork(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePlayerAnimatedArtwork(enabled)
        }
    }

    fun setCarouselEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateCarouselEnabled(enabled)
        }
    }

    fun setShowPlayerLyricsPreview(show: Boolean) {
        viewModelScope.launch {
            repository.updateShowPlayerLyricsPreview(show)
        }
    }

    fun setModernFullBleedArtwork(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateModernFullBleedArtwork(enabled)
        }
    }

    fun setOpenPlayerOnSongClick(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateOpenPlayerOnSongClick(enabled)
        }
    }
}
