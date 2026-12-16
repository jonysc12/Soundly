package com.soundly.ui.screens.settings.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AnimationSpeed
import com.soundly.data.repository.LyricsStyle
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.lyrics.LyricsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val repository: UserSettingsRepository
) : ViewModel() {

    val lyricsExpansionSpeed: StateFlow<AnimationSpeed> = repository.lyricsExpansionSpeedFlow

    val lyricsStyle: StateFlow<LyricsStyle> = repository.lyricsStyleFlow

    val useLyricsAgslAnimation: StateFlow<Boolean> = repository.useLyricsAgslAnimationFlow

    val lyricsTranslationEnabled: StateFlow<Boolean> = repository.lyricsTranslationEnabledFlow

    val translateCurrentLineOnly: StateFlow<Boolean> = repository.translateCurrentLineOnlyFlow

    val musicVideoEnabled: StateFlow<Boolean> = repository.musicVideoEnabledFlow

    val playerVideoAllowed = repository.playerVideoAllowedFlow

    val playerAnimatedArtwork = repository.playerAnimatedArtworkFlow

    val sourceOrder: StateFlow<List<LyricsSource>> = repository.lyricsSourceOrderFlow

    val sourcesEnabled: StateFlow<Set<LyricsSource>> = repository.lyricsSourcesEnabledFlow

    fun setLyricsExpansionSpeed(speed: AnimationSpeed) {
        viewModelScope.launch {
            repository.updateLyricsExpansionSpeed(speed)
        }
    }

    fun setLyricsStyle(style: LyricsStyle) {
        viewModelScope.launch {
            repository.updateLyricsStyle(style)
        }
    }

    fun setUseLyricsAgslAnimation(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateUseLyricsAgslAnimation(enabled)
        }
    }

    fun setLyricsTranslationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateLyricsTranslationEnabled(enabled)
        }
    }

    fun setTranslateCurrentLineOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateTranslateCurrentLineOnly(enabled)
        }
    }

    fun setMusicVideoEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMusicVideoEnabled(enabled)
        }
    }

    fun toggleSource(source: LyricsSource, enabled: Boolean) {
        viewModelScope.launch {
            val current = sourcesEnabled.value
            val updated = if (enabled) current + source else current - source
            repository.updateLyricsSourcesEnabled(updated)
        }
    }

    fun moveSource(source: LyricsSource, delta: Int) {
        val current = sourceOrder.value.toMutableList()
        val index = current.indexOf(source)
        if (index < 0) return
        val target = (index + delta).coerceIn(0, current.lastIndex)
        if (target == index) return
        current.removeAt(index)
        current.add(target, source)
        viewModelScope.launch {
            repository.updateLyricsSourceOrder(current)
        }
    }
}
