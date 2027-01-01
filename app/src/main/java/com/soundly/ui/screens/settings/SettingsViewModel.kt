package com.soundly.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

import androidx.annotation.StringRes
import com.soundly.R

sealed class SettingsSection(@StringRes val titleRes: Int) {
    object Main : SettingsSection(R.string.settings_title)
    object Profile : SettingsSection(R.string.profile_screen_title)
    object GuestProfile : SettingsSection(R.string.profile_screen_title)
    object Scan : SettingsSection(R.string.settings_scan_title)
    object Audio : SettingsSection(R.string.settings_audio_title)
    object AudioOutput : SettingsSection(R.string.audio_output_config_title)
    object Equalizer : SettingsSection(R.string.equalizer_title)
    object AutoMix : SettingsSection(R.string.automix_screen_title)
    object VocalRemoval : SettingsSection(R.string.vocal_studio_screen_title)
    object General : SettingsSection(R.string.settings_general_title)
    object Soundly : SettingsSection(R.string.soundly_settings_title)
    object SoundCloud : SettingsSection(R.string.soundcloud_settings_title)
    object SoundlyCoreAi : SettingsSection(R.string.soundly_ai_title)
    object Storage : SettingsSection(R.string.storage_settings_title)
    object Interface : SettingsSection(R.string.settings_interface_title)
    object DynamicIsland : SettingsSection(R.string.dynamic_island_title)
    object Theme : SettingsSection(R.string.interface_theme_title)
    object VisualEffects : SettingsSection(R.string.visual_effects_title)
    object Home : SettingsSection(R.string.interface_customize_home_title)
    object Player : SettingsSection(R.string.player_settings_title)
    object MiniPlayer : SettingsSection(R.string.interface_mini_player_title)
    object PlayerAnimations : SettingsSection(R.string.animations_title)
    object PlayerStyle : SettingsSection(R.string.player_style_title)
    object Lyrics : SettingsSection(R.string.lyrics_title)
    object Connection : SettingsSection(R.string.connection_title)
    object SafePlayback : SettingsSection(R.string.audio_safe_playback_title)
    object Language : SettingsSection(R.string.language_selection_title)
    object FontSelection : SettingsSection(R.string.interface_section_font)
    object AppModeSelection : SettingsSection(R.string.settings_title)
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val repository: MusicRepository,
    private val userSettingsRepository: UserSettingsRepository
) : ViewModel() {

    val appMode = userSettingsRepository.appModeFlow

    val onlineFolderNavEnabled = userSettingsRepository.onlineFolderNavEnabledFlow

    val offlineDownloadsEnabled = userSettingsRepository.offlineDownloadsEnabledFlow

    private val sectionStack = MutableStateFlow<List<SettingsSection>>(listOf(SettingsSection.Main))
    val currentSection: StateFlow<SettingsSection> = sectionStack
        .map { it.lastOrNull() ?: SettingsSection.Main }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsSection.Main)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun navigateTo(section: SettingsSection) {
        if (section == SettingsSection.Main) {
            sectionStack.value = listOf(SettingsSection.Main)
        } else if (sectionStack.value.lastOrNull() != section) {
            sectionStack.value = sectionStack.value + section
        }
    }

    fun updateAppMode(mode: com.soundly.data.repository.AppMode) {
        viewModelScope.launch {
            userSettingsRepository.updateAppMode(mode)
        }
    }

    fun updateOnlineFolderNavEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettingsRepository.updateOnlineFolderNavEnabled(enabled)
        }
    }

    fun updateOfflineDownloadsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userSettingsRepository.updateOfflineDownloadsEnabled(enabled)
        }
    }

    fun handleBack(): Boolean {
        val current = sectionStack.value
        if (current.size > 1) {
            sectionStack.value = current.dropLast(1)
            return true
        }
        return false
    }
}
