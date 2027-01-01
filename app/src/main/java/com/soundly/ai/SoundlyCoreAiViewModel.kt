package com.soundly.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.ai.chat.SoundlyChatAgent
import com.soundly.ai.director.SoundlyDirector
import com.soundly.ai.director.SoundlyVoice
import com.soundly.data.repository.UserSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Acceso de las pantallas al chat de **Elise** y al modo Dirigir, que son los mismos en toda la app. */
@HiltViewModel
class SoundlyCoreAiViewModel @Inject constructor(
    val chat: SoundlyChatAgent,
    val director: SoundlyDirector,
    val voice: SoundlyVoice,
    private val engine: SoundlyCoreAiEngine,
    userSettingsRepository: UserSettingsRepository,
) : ViewModel() {
    val modelStatus: StateFlow<AiEngineStatus> = engine.engineStatus

    fun downloadModel() = engine.downloadGeminiNano()

    val aiSettings: StateFlow<SoundlyAiSettings> = userSettingsRepository.soundlyAiSettingsFlow

    /** Empieza a dirigir ya, sin pasar por el chat. */
    fun startDirecting(onNothingFound: () -> Unit) {
        viewModelScope.launch { if (director.start(cutsCurrent = true) == null) onNothingFound() }
    }

    /** [onProblem] recibe el texto que explica por qué no se pudo encender. */
    fun turnVoice(on: Boolean, onProblem: (Int) -> Unit) {
        viewModelScope.launch { voice.turn(on)?.let(onProblem) }
    }
}
