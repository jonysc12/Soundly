package com.soundly.ui.screens.settings.pages

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.dynamicisland.DynamicIslandAnimation
import com.soundly.ui.dynamicisland.DynamicIslandController
import com.soundly.ui.dynamicisland.DynamicIslandPreferences
import com.soundly.ui.dynamicisland.DynamicIslandRenderMode
import com.soundly.ui.dynamicisland.DynamicIslandState
import com.soundly.ui.dynamicisland.DynamicIslandStyle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DynamicIslandViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val controller: DynamicIslandController,
) : ViewModel() {

    val capabilities: DeviceGraphicsCapabilities.Report = DeviceGraphicsCapabilities.evaluate(context)
    val preferences: StateFlow<DynamicIslandPreferences> = controller.preferences
    val liveIslandState: StateFlow<DynamicIslandState> = controller.state
    val isAccessibilityServiceRunning: StateFlow<Boolean> = controller.isAccessibilityServiceRunning

    private val _isAccessibilityEnabledInSettings = MutableStateFlow(controller.isAccessibilityEnabledInSystem())
    val isAccessibilityEnabledInSettings: StateFlow<Boolean> = _isAccessibilityEnabledInSettings.asStateFlow()

    val requiresRestrictedSettingsHint: Boolean = controller.requiresRestrictedSettingsHint()

    fun refreshAccessibilityStatus() {
        _isAccessibilityEnabledInSettings.value = controller.isAccessibilityEnabledInSystem()
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            controller.preferencesRepository.setEnabled(enabled)
        }
    }

    fun setGlobalModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            controller.preferencesRepository.setGlobalModeEnabled(enabled)
        }
    }

    fun setStyle(style: DynamicIslandStyle) {
        if (!capabilities.isStyleSupported(style)) return
        viewModelScope.launch {
            controller.preferencesRepository.setStyle(style)
        }
    }

    fun setRenderMode(mode: DynamicIslandRenderMode) {
        if (!capabilities.isRenderModeSupported(mode)) return
        viewModelScope.launch {
            controller.preferencesRepository.setRenderMode(mode)
        }
    }

    fun setAnimation(animation: DynamicIslandAnimation) {
        viewModelScope.launch {
            controller.preferencesRepository.setAnimation(animation)
        }
    }

    fun setOffsetXdp(value: Float) {
        viewModelScope.launch {
            controller.preferencesRepository.setOffsetXdp(value)
        }
    }

    fun setOffsetYdp(value: Float) {
        viewModelScope.launch {
            controller.preferencesRepository.setOffsetYdp(value)
        }
    }

    fun setScale(value: Float) {
        viewModelScope.launch {
            controller.preferencesRepository.setScale(value)
        }
    }

    fun resetCalibration() {
        viewModelScope.launch {
            controller.preferencesRepository.resetCalibration()
        }
    }

    fun accessibilitySettingsIntent(): Intent = controller.createAccessibilitySettingsIntent()

    fun appDetailsSettingsIntent(): Intent = controller.createAppDetailsSettingsIntent()
}
