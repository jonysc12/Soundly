package com.soundly.ui.screens.settings.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.data.repository.UserSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeSettingsViewModel @Inject constructor(
    private val repository: UserSettingsRepository
) : ViewModel() {

    val homeSectionsOrder: StateFlow<List<HomeSectionType>> = repository.homeSectionsOrderFlow

    val hiddenSections: StateFlow<Set<HomeSectionType>> = repository.homeHiddenSectionsFlow

    val sectionStyles: StateFlow<Map<HomeSectionType, HomeSectionStyle>> = repository.homeSectionStylesFlow

    val showSubtitles: StateFlow<Boolean> = repository.showHomeSectionSubtitlesFlow

    val useLegacyAlbumDesigns: StateFlow<Boolean> = repository.useLegacyHomeAlbumDesignsFlow

    val appMode: StateFlow<AppMode> = repository.appModeFlow

    fun updateOrder(newOrder: List<HomeSectionType>) {
        viewModelScope.launch {
            repository.updateHomeSectionsOrder(newOrder)
        }
    }

    fun setSectionVisible(section: HomeSectionType, visible: Boolean) {
        viewModelScope.launch {
            repository.setHomeSectionVisible(section, visible)
        }
    }

    fun updateSectionStyle(section: HomeSectionType, style: HomeSectionStyle) {
        viewModelScope.launch {
            repository.updateHomeSectionStyle(section, style)
        }
    }

    fun updateShowSubtitles(show: Boolean) {
        viewModelScope.launch {
            repository.updateShowHomeSectionSubtitles(show)
        }
    }

    fun updateUseLegacyAlbumDesigns(useLegacy: Boolean) {
        viewModelScope.launch {
            repository.updateUseLegacyHomeAlbumDesigns(useLegacy)
        }
    }

    fun resetDefaults() {
        viewModelScope.launch {
            repository.resetHomeCustomization()
        }
    }
}
