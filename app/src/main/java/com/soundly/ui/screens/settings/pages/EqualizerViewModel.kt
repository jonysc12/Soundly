package com.soundly.ui.screens.settings.pages

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.R
import com.soundly.data.repository.AudioSettings
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.player.PlaybackManager
import com.soundly.player.eq.EqLayout
import com.soundly.player.eq.EqualizerMode
import com.soundly.player.eq.EqualizerPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val repository: AudioSettingsRepository,
    private val playbackManager: PlaybackManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val draft = MutableStateFlow<AudioSettings?>(null)
    private var persistJob: Job? = null
    private var pendingPersist: (suspend () -> Unit)? = null

    val settings: StateFlow<AudioSettings> = combine(
        repository.audioSettingsFlow,
        draft,
    ) { persisted, override ->
        override ?: persisted
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = repository.audioSettingsFlow.value,
    )

    private fun applyLive(
        debounceMs: Long,
        transform: (AudioSettings) -> AudioSettings,
        persist: suspend (AudioSettings) -> Unit,
    ) {
        val next = transform(settings.value)
        draft.value = next
        playbackManager.previewEqualizerTuning(next.toEqTuning())
        pendingPersist = { persist(next) }
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            persist(next)
            if (draft.value === next) {
                draft.value = null
                pendingPersist = null
            }
        }
    }

    fun commitPendingChanges() {
        val currentDraft = draft.value ?: return
        val action = pendingPersist ?: return
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            action()
            if (draft.value === currentDraft) {
                draft.value = null
                pendingPersist = null
            }
        }
    }

    fun toggleEqualizer(enabled: Boolean) {
        applyLive(
            debounceMs = 0L,
            transform = { it.copy(equalizerEnabled = enabled) },
            persist = { repository.updateEqualizerEnabled(it.equalizerEnabled) },
        )
    }

    fun setMode(mode: EqualizerMode) {
        applyLive(
            debounceMs = 0L,
            transform = { it.copy(equalizerMode = mode) },
            persist = { repository.updateEqualizerMode(it.equalizerMode) },
        )
    }

    fun selectPreset(preset: EqualizerPreset) {
        if (preset == EqualizerPreset.CUSTOM) return
        val bands = preset.bands
        applyLive(
            debounceMs = 0L,
            transform = {
                it.copy(
                    equalizerMode = EqualizerMode.GRAPHIC,
                    equalizerPreset = preset.name,
                    equalizerBandsDb = bands,
                )
            },
            persist = {
                repository.updateEqualizerMode(EqualizerMode.GRAPHIC)
                repository.updateEqualizerPresetAndBands(preset, bands)
            },
        )
    }

    fun setBandGainDb(index: Int, db: Float) {
        if (index !in 0 until EqLayout.BAND_COUNT) return
        val snapped = db.coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB).let {
            if (abs(it) < 0.08f) 0f else it
        }
        applyLive(
            debounceMs = 220L,
            transform = { cur ->
                val updated = cur.equalizerBandsDb.toMutableList()
                while (updated.size < EqLayout.BAND_COUNT) updated.add(0f)
                updated[index] = snapped
                cur.copy(
                    equalizerBandsDb = updated,
                    equalizerPreset = EqualizerPreset.matching(updated).name,
                )
            },
            persist = { repository.updateEqualizerBands(it.equalizerBandsDb) },
        )
    }

    fun resetBand(index: Int) {
        setBandGainDb(index, 0f)
        commitPendingChanges()
    }

    fun setPreampDb(db: Float) {
        val clamped = db.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB).let {
            if (abs(it) < 0.12f) 0f else it
        }
        applyLive(
            debounceMs = 200L,
            transform = { it.copy(equalizerPreampDb = clamped) },
            persist = { repository.updateEqualizerPreamp(it.equalizerPreampDb) },
        )
    }

    fun toggleLimiter(enabled: Boolean) {
        applyLive(
            debounceMs = 0L,
            transform = { it.copy(equalizerLimiterEnabled = enabled) },
            persist = { repository.updateEqualizerLimiter(it.equalizerLimiterEnabled) },
        )
    }

    fun toggleMono(enabled: Boolean) {
        val next = settings.value.copy(monoEnabled = enabled)
        draft.value = next
        playbackManager.previewMono(enabled)
        pendingPersist = { repository.updateMonoEnabled(enabled) }
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            repository.updateMonoEnabled(enabled)
            if (draft.value === next) {
                draft.value = null
                pendingPersist = null
            }
        }
    }

    fun setBassBoost(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        applyLive(
            debounceMs = 200L,
            transform = { it.copy(bassBoostStrength = clamped) },
            persist = { repository.updateBassBoostStrength(it.bassBoostStrength) },
        )
    }

    fun setStereoWidth(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        applyLive(
            debounceMs = 200L,
            transform = { it.copy(virtualizerStrength = clamped) },
            persist = { repository.updateVirtualizerStrength(it.virtualizerStrength) },
        )
    }

    fun setBalance(balance: Float) {
        val clamped = balance.coerceIn(-1f, 1f).let {
            if (abs(it) < 0.025f) 0f else it
        }
        applyLive(
            debounceMs = 200L,
            transform = { it.copy(equalizerBalance = clamped) },
            persist = { repository.updateEqualizerBalance(it.equalizerBalance) },
        )
    }

    fun setTonePad(x: Int, y: Int) {
        val cx = x.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        val cy = y.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        applyLive(
            debounceMs = 180L,
            transform = { it.copy(equalizerToneX = cx, equalizerToneY = cy) },
            persist = { repository.updateEqualizerTone(it.equalizerToneX, it.equalizerToneY) },
        )
    }

    fun setToneFocused(focused: Boolean) {
        applyLive(
            debounceMs = 0L,
            transform = { it.copy(equalizerToneFocused = focused) },
            persist = { repository.updateEqualizerToneFocused(it.equalizerToneFocused) },
        )
    }

    fun resetEqualizer() {
        applyLive(
            debounceMs = 0L,
            transform = {
                it.copy(
                    equalizerPreset = EqualizerPreset.FLAT.name,
                    equalizerBandsDb = EqualizerPreset.FLAT.bands,
                    equalizerPreampDb = 0f,
                    equalizerLimiterEnabled = true,
                    equalizerBalance = 0f,
                    equalizerToneX = 0,
                    equalizerToneY = 0,
                    equalizerToneFocused = false,
                    bassBoostStrength = 0,
                    virtualizerStrength = 0,
                )
            },
            persist = { repository.resetEqualizer() },
        )
    }

    fun openSystemEqualizer() {
        try {
            val sessionId = playbackManager.getActiveAudioSessionId()
            val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
            } else {
                Toast.makeText(context, R.string.equalizer_system_unavailable, Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, R.string.equalizer_system_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
}
