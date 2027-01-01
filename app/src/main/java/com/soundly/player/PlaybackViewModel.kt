package com.soundly.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import com.soundly.data.model.Song

@HiltViewModel
class PlaybackViewModel @Inject constructor(
    private val playbackManager: PlaybackManager
) : ViewModel() {

    /**
     * Estado sin ticks de 500ms: solo emite ante cambios reales de pista, estado o cola.
     */
    val uiState: StateFlow<PlayerUiState> = playbackManager.uiState

    /**
     * Estado ligero de cromado precomputado directamente en el hilo `SoundlyPlayback`
     * (cero trabajo `.map`/`.stateIn` en el hilo Main).
     */
    val chromeState: StateFlow<PlaybackChromeState> = playbackManager.chromeState

    /**
     * Progreso aislado actualizado cada 500ms en el hilo `SoundlyPlayback`.
     */
    val progressState: StateFlow<PlaybackProgressState> = playbackManager.progressState

    /**
     * Identidad mínima de reproducción (songId + isPlaying) precomputada en `SoundlyPlayback`.
     */
    val nowPlayingKey: StateFlow<NowPlayingKey> = playbackManager.nowPlayingKey

    /**
     * Estado completo con posición en vivo SOLO mientras un colector (FullPlayer visible) esté suscrito.
     * En Home Screen (reproductor colapsado) permanece completamente inactivo (0 trabajo en Main).
     */
    val liveUiState: StateFlow<PlayerUiState> = combine(
        playbackManager.uiState,
        playbackManager.progressState,
    ) { ui, prog ->
        if (ui.positionMs == prog.positionMs && ui.durationMs == prog.durationMs) {
            ui
        } else {
            ui.copy(positionMs = prog.positionMs, durationMs = prog.durationMs)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(0),
            initialValue = playbackManager.currentLiveUiState()
        )

    fun currentLiveUiState(): PlayerUiState = playbackManager.currentLiveUiState()
    fun positionNowMs(): Long = playbackManager.positionNowMs()

    init {
        playbackManager.prewarm()
    }

    fun onPlayPause() = playbackManager.playPause()
    fun onNext() = playbackManager.next()
    fun onPrevious() = playbackManager.previous()
    fun onSeek(positionMs: Long) = playbackManager.seekTo(positionMs)
    fun play(song: Song, queue: List<Song>, sourceTitle: String? = null) =
        playbackManager.play(song, queue, sourceTitle = sourceTitle)
    fun playCollection(queue: List<Song>, startShuffled: Boolean, sourceTitle: String? = null) =
        playbackManager.playCollection(queue, startShuffled, sourceTitle = sourceTitle)
    fun playNext(song: Song) = playbackManager.playNext(song)
    fun playNext(songs: List<Song>) = playbackManager.playNext(songs)
    fun addToQueue(song: Song) = playbackManager.addToQueue(song)
    fun addToQueue(songs: List<Song>) = playbackManager.addToQueue(songs)
    fun jumpToQueueIndex(index: Int) = playbackManager.jumpToQueueIndex(index)
    fun moveQueueItem(from: Int, to: Int) = playbackManager.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = playbackManager.removeQueueItem(index)
    fun removeQueueItems(indices: Collection<Int>) = playbackManager.removeQueueItems(indices)
    fun clearQueue() = playbackManager.clearQueue()
    fun clearUserQueue() = playbackManager.clearUserQueue()
    fun replaceUpcomingQueue(newUpcoming: List<Song>, sourceTitle: String? = null) =
        playbackManager.replaceUpcomingQueue(newUpcoming, sourceTitle)
    fun setVoicePromptDucking(ducked: Boolean) = playbackManager.setVoicePromptDucking(ducked)
    fun queueTrackFromTimeline(index: Int, playNext: Boolean) =
        playbackManager.queueTrackFromTimeline(index, playNext)
    fun queueTracksFromTimeline(indices: Collection<Int>, playNext: Boolean) =
        playbackManager.queueTracksFromTimeline(indices, playNext)
    fun toggleAutoplay() = playbackManager.toggleAutoplay()
    fun undoQueueChange() = playbackManager.undoQueueChange()
    fun dismissQueueUndo() = playbackManager.dismissQueueUndo()
    fun onToggleShuffle() = playbackManager.toggleShuffle()
    fun onToggleFavorite() = playbackManager.toggleCurrentSongFavorite()
    fun onCycleRepeat() = playbackManager.cycleRepeatMode()
    fun scheduleSleepTimer(minutes: Int) = playbackManager.scheduleSleepTimer(minutes * 60_000L)
    fun cancelSleepTimer() = playbackManager.cancelSleepTimer()
    fun setVocalLevel(level: Float) = playbackManager.setVocalLevel(level)
    fun setCastVideoEnabled(enabled: Boolean) = playbackManager.setCastVideoEnabled(enabled)
    fun stop() = playbackManager.stopPlayback()
}
