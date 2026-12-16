package com.soundly.ui.screens.settings.pages

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AudioSettings
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.NormalizationLevel
import com.soundly.data.repository.OutputBufferProfile
import com.soundly.data.repository.OutputPcmMode
import com.soundly.data.repository.PairedDevice
import com.soundly.player.AutomixModels
import com.soundly.player.OnnxAnalyzer
import com.soundly.player.PlaybackManager
import com.soundly.player.PlayerUiState
import com.soundly.player.TrackAnalyzer
import com.soundly.player.crossmix.CrossmixCurve
import com.soundly.player.crossmix.CrossmixLength
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.player.crossmix.CrossmixPreset
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.CrossmixTempoMatch
import com.soundly.player.crossmix.CrossmixTiming
import com.soundly.player.crossmix.TransportEffect
import com.soundly.player.crossmix.VocalProtectionMode
import com.soundly.player.vocal.VocalEngineStatus
import com.soundly.player.vocal.VocalEngineTelemetry
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalModels
import com.soundly.player.vocal.VocalQualityMode
import com.soundly.player.vocal.VocalStemDiskCache
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AudioViewModel @Inject constructor(
    private val repository: AudioSettingsRepository,
    private val playbackManager: PlaybackManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val playerState: StateFlow<PlayerUiState> = playbackManager.uiState

    val settings: StateFlow<AudioSettings> = repository.audioSettingsFlow

    val automixModelState: StateFlow<AutomixModels.State> = AutomixModels.state

    val vocalModelStates: StateFlow<Map<VocalModelId, VocalModels.State>> = VocalModels.states

    val vocalTelemetry: StateFlow<VocalEngineTelemetry> = VocalEngineStatus.telemetry

    val vocalDiskCacheStats: StateFlow<VocalStemDiskCache.Stats> = VocalStemDiskCache.stats

    fun toggleVocalRemoval(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVocalRemovalEnabled(enabled)
        }
    }

    fun selectVocalModel(model: VocalModelId) {
        viewModelScope.launch {
            repository.updateVocalRemovalModel(model)
        }
    }

    fun setVocalQualityMode(quality: VocalQualityMode) {
        viewModelScope.launch {
            repository.updateVocalRemovalQuality(quality)
        }
    }

    fun toggleVocalDeepClean(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVocalDeepCleanEnabled(enabled)
        }
    }

    fun toggleVocalPreserveBassAir(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateVocalPreserveBassAir(enabled)
        }
    }

    fun refreshVocalDiskCacheStats() {
        VocalStemDiskCache.refreshStats(context)
    }

    fun clearVocalStemCache() {
        VocalStemDiskCache.clear(context)
    }

    fun downloadVocalModel(model: VocalModelId) {
        val hadAnyInstalled = VocalModels.isAnyInstalled(context)
        VocalModels.download(context, model)
        viewModelScope.launch {
            if (!hadAnyInstalled) {
                repository.updateVocalRemovalModel(model)
            }
            if (!settings.value.vocalRemovalEnabled) {
                repository.updateVocalRemovalEnabled(true)
            }
        }
    }

    fun cancelVocalModelDownload(model: VocalModelId) {
        VocalModels.cancelDownload(model)
    }

    fun deleteVocalModel(model: VocalModelId) {
        viewModelScope.launch {
            VocalModels.delete(context, model)
            if (settings.value.vocalRemovalModel == model) {
                val other = VocalModelId.entries.firstOrNull {
                    it != model && VocalModels.isInstalled(context, it)
                }
                if (other != null) {
                    repository.updateVocalRemovalModel(other)
                }
            }
        }
    }

    fun toggleGapless(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateGaplessEnabled(enabled)
        }
    }

    fun toggleMono(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMonoEnabled(enabled)
        }
    }

    fun toggleNormalization(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateNormalizationEnabled(enabled)
        }
    }

    fun setNormalizationLevel(level: NormalizationLevel) {
        viewModelScope.launch {
            repository.updateNormalizationLevel(level)
        }
    }

    fun toggleAudioFocus(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAudioFocusEnabled(enabled)
        }
    }

    fun toggleCrossfade(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateCrossfadeEnabled(enabled)
        }
    }

    fun setCrossfadeDuration(seconds: Int) {
        viewModelScope.launch {
            repository.updateCrossfadeDuration(seconds)
        }
    }

    fun setOutputPcmMode(mode: OutputPcmMode) {
        viewModelScope.launch {
            repository.updateOutputPcmMode(mode)
        }
    }

    fun togglePreferUsbDac(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePreferUsbDac(enabled)
        }
    }

    fun togglePureDirect(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePureDirectEnabled(enabled)
        }
    }

    fun setOutputBufferProfile(profile: OutputBufferProfile) {
        viewModelScope.launch {
            repository.updateOutputBufferProfile(profile)
        }
    }

    fun togglePauseOnDisconnect(enabled: Boolean) {
        viewModelScope.launch {
            repository.updatePauseOnDisconnect(enabled)
        }
    }

    fun toggleAutoMix(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoMixEnabled(enabled)
        }
    }

    fun setCrossmixMode(mode: CrossmixMode) {
        viewModelScope.launch {
            repository.updateCrossmixMode(mode)
        }
    }

    fun applyCrossmixPreset(preset: CrossmixPreset) {
        viewModelScope.launch {
            repository.applyCrossmixPreset(preset)
        }
    }

    fun setCrossmixStyle(style: String) {
        viewModelScope.launch {
            repository.updateCrossmixStyle(style)
        }
    }

    fun setCrossmixLength(length: CrossmixLength) {
        viewModelScope.launch {
            repository.updateCrossmixLength(length)
        }
    }

    fun setCrossmixTiming(timing: CrossmixTiming) {
        viewModelScope.launch {
            repository.updateCrossmixTiming(timing)
        }
    }

    fun setCrossmixTempoMatch(tempoMatch: CrossmixTempoMatch) {
        viewModelScope.launch {
            repository.updateCrossmixTempoMatch(tempoMatch)
        }
    }

    fun toggleCrossmixAlwaysMix(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateCrossmixAlwaysMix(enabled)
        }
    }

    fun toggleCrossmixStunts(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateCrossmixStunts(enabled)
        }
    }

    fun toggleCrossmixDisableForGapless(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateCrossmixDisableForGapless(enabled)
        }
    }

    fun toggleUseOnnxAnalysis(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateUseOnnxAnalysis(enabled)
            if (enabled) {
                AutomixModels.download()
            }
        }
    }

    fun setCrossmixPreserveIntros(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixPreserveIntros(enabled) }
    }

    fun setCrossmixProtectVocals(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixProtectVocals(enabled) }
    }

    fun setCrossmixVocalMode(mode: VocalProtectionMode) {
        viewModelScope.launch { repository.updateCrossmixVocalMode(mode) }
    }

    fun toggleCrossmixLoudnessMatch(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixLoudnessMatch(enabled) }
    }

    fun toggleCrossmixHarmonicPriority(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixHarmonicPriority(enabled) }
    }

    fun toggleCrossmixAntiRepeat(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixAntiRepeat(enabled) }
    }

    fun toggleCrossmixPitchLock(enabled: Boolean) {
        viewModelScope.launch { repository.updateCrossmixPitchLock(enabled) }
    }

    fun setManualCrossfadeCurve(curve: CrossmixCurve) {
        viewModelScope.launch { repository.updateManualCrossfadeCurve(curve) }
    }

    fun toggleStyleInPool(style: CrossmixStyle) {
        viewModelScope.launch {
            val current = settings.value.crossmixEnabledStyles
            val allNames = CrossmixStyle.djEntries.map { it.name }.toSet()
            val base = if (current.isEmpty()) allNames else current
            val updated = if (style.name in base) {
                val next = base - style.name
                if (next.isEmpty()) base else next
            } else {
                val next = base + style.name
                if (next.size >= allNames.size) emptySet() else next
            }
            repository.updateCrossmixEnabledStyles(updated)
        }
    }

    fun resetStylePool() {
        viewModelScope.launch { repository.updateCrossmixEnabledStyles(emptySet()) }
    }

    fun toggleFavoriteStyle(style: CrossmixStyle) {
        viewModelScope.launch {
            val current = settings.value.crossmixFavoriteStyles
            val updated = if (style.name in current) current - style.name else current + style.name
            repository.updateCrossmixFavoriteStyles(updated)
        }
    }

    fun downloadAutomixModel() {
        AutomixModels.download()
    }

    fun deleteAutomixModel() {
        viewModelScope.launch {
            // Desactivar ONNX primero (igual que BitChord) para que el siguiente análisis
            // no vuelva a descargar el modelo inmediatamente tras borrarlo.
            repository.updateUseOnnxAnalysis(false)
            OnnxAnalyzer.getInstance(context).releaseBeatSession()
            TrackAnalyzer.clearCache()
            AutomixModels.delete()
        }
    }

    fun toggleTransportFade(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateTransportFadeEnabled(enabled)
        }
    }

    fun setTransportFadeSeconds(seconds: Float) {
        viewModelScope.launch {
            repository.updateTransportFadeSeconds(seconds)
        }
    }

    fun setTransportEffect(effect: TransportEffect) {
        viewModelScope.launch {
            repository.updateTransportEffect(effect)
        }
    }

    fun toggleBlendSkips(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateBlendSkips(enabled)
        }
    }

    fun toggleBlendAhead(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateBlendAhead(enabled)
        }
    }

    fun testAutoMix() {
        playbackManager.testAutoMix()
    }

    fun mixNow() {
        playbackManager.mixNow()
    }

    fun overrideNextCrossmixStyle(style: CrossmixStyle?) {
        playbackManager.overrideNextCrossmixStyle(style)
    }

    fun nudgeNextCrossmixBars(deltaBars: Int) {
        playbackManager.nudgeNextCrossmixBars(deltaBars)
    }

    fun previewCrossmixStyle(style: CrossmixStyle) {
        playbackManager.previewCrossmixStyle(style)
    }

    fun cancelStylePreview() {
        playbackManager.cancelStylePreview()
    }

    fun toggleBluetoothAutoplay(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateBluetoothAutoplayEnabled(enabled)
        }
    }

    fun getPairedDevices(): List<PairedDevice> {
        val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bluetoothManager?.adapter
        return if (adapter != null) {
            try {
                adapter.bondedDevices.map { PairedDevice(it.name ?: "Desconocido", it.address) }
            } catch (e: SecurityException) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    fun toggleDeviceAutoplay(address: String) {
        viewModelScope.launch {
            val currentDevices = settings.value.bluetoothAutoplayDevices.toMutableSet()
            if (currentDevices.contains(address)) {
                currentDevices.remove(address)
            } else {
                currentDevices.add(address)
            }
            repository.updateBluetoothAutoplayDevices(currentDevices)
        }
    }

    // Safe Playback
    fun toggleSafePlayback(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSafePlaybackEnabled(enabled)
        }
    }

    fun toggleIgnoreSpeaker(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateIgnoreSpeakerExposure(enabled)
        }
    }

    fun setUserAge(age: Int) {
        viewModelScope.launch {
            repository.updateUserAge(age)
        }
    }

    fun toggleIntelligentVolume(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateIntelligentVolumeReduction(enabled)
        }
    }

    fun toggleForcedRest(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateForcedRestEnabled(enabled)
        }
    }

    fun toggleDbMonitoring(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateDbMonitoringEnabled(enabled)
        }
    }

    fun toggleSafeNotifications(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSafePlaybackNotificationsEnabled(enabled)
        }
    }

    fun cancelRest() {
        viewModelScope.launch {
            repository.updateIsResting(false, 0L)
        }
    }
}
