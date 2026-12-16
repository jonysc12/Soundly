package com.soundly.ui.screens.settings.pages

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.preferences.LanguagePreferences
import com.soundly.data.repository.AudioSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GeneralViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioSettingsRepository: AudioSettingsRepository,
) : ViewModel() {

    val selectedLanguageCode: StateFlow<String?> = LanguagePreferences.getLanguageCode(context)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = ""
        )

    val maxPerformance: StateFlow<Boolean> = audioSettingsRepository.audioSettingsFlow
        .map { it.maxPerformanceEnabled }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = audioSettingsRepository.audioSettingsFlow.value.maxPerformanceEnabled,
        )

    fun setMaxPerformance(enabled: Boolean) {
        viewModelScope.launch {
            audioSettingsRepository.updateMaxPerformanceEnabled(enabled)
        }
    }
}
