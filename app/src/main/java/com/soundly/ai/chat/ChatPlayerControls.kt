package com.soundly.ai.chat

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.player.PlaybackManager
import com.soundly.player.PlayerUiState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import javax.inject.Inject

/** Las órdenes al reproductor. Cada respuesta dice lo que pasó de verdad, también cuando no había nada que hacer. */
@OptIn(UnstableApi::class)
internal class ChatPlayerControls @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playback: PlaybackManager,
    private val musicRepository: MusicRepository,
) {
    private val state: PlayerUiState get() = playback.uiState.value

    val currentSong: Song? get() = state.run { queue.getOrNull(currentSongIndex) ?: queue.firstOrNull { it.id == currentSongId } }

    val upcoming: List<Song> get() = state.run { if (currentSongIndex < 0) emptyList() else queue.drop(currentSongIndex + 1) }

    val hasTrack: Boolean get() = playback.chromeState.value.hasTrack

    /** Cargar también cuenta: quien pide pausa mientras carga no quiere que empiece a sonar. */
    fun isLiked(): Boolean = state.isCurrentSongFavorite

    val isPlaying: Boolean get() = state.run { isPlaying || isLoading || isBuffering }

    suspend fun run(command: ChatCommand.Instant): Reply = when (command) {
        is ChatCommand.Resume -> resume()
        ChatCommand.Pause -> pause()
        ChatCommand.Next -> skip(forward = true)
        ChatCommand.Previous -> skip(forward = false)
        is ChatCommand.Shuffle -> shuffle(command.on)
        is ChatCommand.Repeat -> repeat(command.kind)
        is ChatCommand.Volume -> volume(command.up)
        is ChatCommand.Like -> like(command.liked)
        ChatCommand.DislikeCurrent -> dislike()
        ChatCommand.ClearQueue -> clearQueue()
        ChatCommand.RemoveNext -> removeNext()
        ChatCommand.WhatsNext -> whatsNext()
        ChatCommand.SongLength -> songLength()
        is ChatCommand.SleepTimer -> sleepIn(command.minutes)
        ChatCommand.SleepAtEndOfSong -> sleepAtEndOfSong()
        ChatCommand.CancelSleepTimer -> cancelTimer()
        is ChatCommand.SleepAt -> sleepAt(command.clock)
        is ChatCommand.SeekBy -> seekTo(playback.positionNowMs() + command.seconds * 1_000L)
        is ChatCommand.SeekTo -> seekTo(command.seconds * 1_000L)
        is ChatCommand.Karaoke -> karaoke(command.on)
        is ChatCommand.Autoplay -> autoplay(command.on)
    }

    fun nowPlaying(): Reply =
        if (!hasTrack) nothingPlaying() else Reply(ChatText.of(R.string.soundly_chat_now_playing, state.title, state.artist))

    private fun nothingPlaying() = Reply(ChatText.of(R.string.soundly_chat_nothing_playing))

    private fun resume(): Reply = when {
        !hasTrack -> nothingPlaying()
        isPlaying -> Reply(ChatText.of(R.string.soundly_chat_already_playing, state.title))
        else -> {
            playback.playFromService()
            Reply(ChatText.of(R.string.soundly_chat_resumed, state.title))
        }
    }

    private fun pause(): Reply = when {
        !hasTrack -> nothingPlaying()
        !isPlaying -> Reply(ChatText.of(R.string.soundly_chat_already_paused))
        else -> {
            playback.pauseFromService()
            Reply(ChatText.of(R.string.soundly_chat_paused))
        }
    }

    private suspend fun skip(forward: Boolean): Reply {
        if (!hasTrack) return nothingPlaying()
        val before = playback.chromeState.value.currentSongId
        if (forward && !state.canSkipNext) return Reply(ChatText.of(R.string.soundly_chat_no_next))
        if (forward) playback.next() else playback.previous()
        val now = withTimeoutOrNull(TRACK_CHANGE_WAIT_MS) { playback.chromeState.first { it.currentSongId != before } }
        return when {
            now != null -> Reply(ChatText.of(R.string.soundly_chat_now_plays, now.title, now.artist))
            forward -> Reply(ChatText.of(R.string.soundly_chat_next_done))
            else -> Reply(ChatText.of(R.string.soundly_chat_restarted))
        }
    }

    private fun whatsNext(): Reply {
        if (!hasTrack) return nothingPlaying()
        val next = upcoming.firstOrNull() ?: return Reply(ChatText.of(R.string.soundly_chat_queue_already_empty))
        val name = ChatText.of(R.string.soundly_chat_song_by, next.title, next.artist)
        val more = upcoming.size - 1
        return Reply(if (more == 0) ChatText.of(R.string.soundly_chat_whats_next, name) else ChatText.plural(R.plurals.soundly_chat_whats_next_more, more, name, more))
    }

    private fun songLength(): Reply {
        if (!hasTrack) return nothingPlaying()
        val total = state.durationMs
        if (total <= 0) return Reply(ChatText.of(R.string.soundly_chat_length_unknown))
        return Reply(ChatText.of(R.string.soundly_chat_length, clock(total), clock(playback.positionNowMs().coerceIn(0L, total))))
    }

    private fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1_000 % 60)

    private fun seekTo(positionMs: Long): Reply {
        if (!hasTrack) return nothingPlaying()
        val end = state.durationMs.takeIf { it > 0 }?.minus(1_000L) ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, maxOf(0L, end))
        playback.seekTo(target)
        if (target == 0L) return Reply(ChatText.of(R.string.soundly_chat_restarted))
        return Reply(ChatText.of(R.string.soundly_chat_seek_done, clock(target)))
    }

    private fun karaoke(on: Boolean): Reply {
        if (!hasTrack) return nothingPlaying()
        if (!state.vocalModelAvailable) return Reply(ChatText.of(R.string.soundly_chat_karaoke_unavailable))
        playback.setVocalLevel(if (on) 0f else 1f)
        return Reply(ChatText.of(if (on) R.string.soundly_chat_karaoke_on else R.string.soundly_chat_karaoke_off))
    }

    private fun autoplay(on: Boolean): Reply {
        if (state.autoplayEnabled != on) playback.toggleAutoplay()
        return Reply(ChatText.of(if (on) R.string.soundly_chat_autoplay_on else R.string.soundly_chat_autoplay_off))
    }

    private fun shuffle(on: Boolean): Reply {
        if (state.isShuffleEnabled != on) playback.toggleShuffle()
        return Reply(ChatText.of(if (on) R.string.soundly_chat_shuffle_on else R.string.soundly_chat_shuffle_off))
    }

    private fun repeat(kind: RepeatKind): Reply {
        playback.setRepeatMode(
            when (kind) {
                RepeatKind.OFF -> Player.REPEAT_MODE_OFF
                RepeatKind.ALL -> Player.REPEAT_MODE_ALL
                RepeatKind.ONE -> Player.REPEAT_MODE_ONE
            },
        )
        return Reply(
            ChatText.of(
                when (kind) {
                    RepeatKind.OFF -> R.string.soundly_chat_repeat_off
                    RepeatKind.ALL -> R.string.soundly_chat_repeat_all
                    RepeatKind.ONE -> R.string.soundly_chat_repeat_one
                },
            ),
        )
    }

    private fun volume(up: Boolean): Reply {
        val audio = context.getSystemService(AudioManager::class.java)
        repeat(VOLUME_STEPS) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        }
        return Reply(ChatText.of(if (up) R.string.soundly_chat_louder else R.string.soundly_chat_quieter))
    }

    private fun like(liked: Boolean): Reply {
        if (!hasTrack) return nothingPlaying()
        if (state.isCurrentSongFavorite != liked) playback.toggleCurrentSongFavorite()
        return Reply(ChatText.of(if (liked) R.string.soundly_chat_liked else R.string.soundly_chat_unliked, state.title))
    }

    private suspend fun dislike(): Reply {
        val song = currentSong ?: return nothingPlaying()
        musicRepository.recordTasteSignal(song.id, song.artist, signalType = "chat_dislike", weight = DISLIKE_WEIGHT)
        if (state.canSkipNext) playback.next()
        return Reply(ChatText.of(R.string.soundly_chat_disliked, song.title))
    }

    private fun clearQueue(): Reply {
        val count = upcoming.size
        if (count == 0) return Reply(ChatText.of(R.string.soundly_chat_queue_already_empty))
        val undo = queueSnapshot()
        playback.clearQueue()
        return Reply(ChatText.plural(R.plurals.soundly_chat_queue_cleared, count, count), undo = undo)
    }

    private fun removeNext(): Reply {
        val next = upcoming.firstOrNull() ?: return Reply(ChatText.of(R.string.soundly_chat_queue_already_empty))
        val undo = queueSnapshot()
        playback.removeQueueItems(listOf(state.currentSongIndex + 1))
        return Reply(ChatText.of(R.string.soundly_chat_next_removed, next.title), undo = undo)
    }

    fun queueSnapshot() = ChatUndo.QueueChange(upcoming, state.queueSourceTitle)

    fun restoreQueue(undo: ChatUndo.QueueChange) =
        if (undo.previous.isEmpty()) playback.clearQueue() else playback.replaceUpcomingQueue(undo.previous, undo.sourceTitle)

    /** Quita de lo que viene las canciones que cumplen [matches] y dice cuántas eran. */
    fun removeUpcoming(matches: (Song) -> Boolean): Int {
        val first = state.currentSongIndex + 1
        val indices = upcoming.mapIndexedNotNull { i, song -> if (matches(song)) first + i else null }
        playback.removeQueueItems(indices)
        return indices.size
    }

    // ── Temporizador ─────────────────────────────────────────────────────────

    private fun sleepIn(minutes: Int): Reply {
        playback.scheduleSleepTimer(minutes * 60_000L)
        return Reply(ChatText.of(R.string.soundly_chat_timer_set, duration(minutes)), undo = ChatUndo.Timer)
    }

    private fun sleepAt(clock: ClockTime): Reply {
        val now = LocalTime.now()
        val minutes = clock.minutesFrom(now.hour * 60 + now.minute)
        playback.scheduleSleepTimer(minutes * 60_000L - now.second * 1_000L)
        val at = now.plusMinutes(minutes.toLong())
        return Reply(ChatText.of(R.string.soundly_chat_timer_at, clockText(context, at.hour, at.minute), duration(minutes)), undo = ChatUndo.Timer)
    }

    private fun sleepAtEndOfSong(): Reply {
        val remaining = state.durationMs - playback.positionNowMs()
        if (!hasTrack || state.durationMs <= 0L || remaining <= 0L) return nothingPlaying()
        playback.scheduleSleepTimer(remaining)
        return Reply(ChatText.of(R.string.soundly_chat_timer_end_of_song), undo = ChatUndo.Timer)
    }

    private fun cancelTimer(): Reply {
        if (state.sleepTimerEndsAtMs == null) return Reply(ChatText.of(R.string.soundly_chat_timer_none))
        playback.cancelSleepTimer()
        return Reply(ChatText.of(R.string.soundly_chat_timer_cancelled))
    }

    fun timerStatus(): Reply {
        val left = state.sleepTimerEndsAtMs?.minus(SystemClock.elapsedRealtime())?.takeIf { it > 0 }
            ?: return Reply(ChatText.of(R.string.soundly_chat_timer_none))
        return Reply(ChatText.of(R.string.soundly_chat_timer_left, duration(((left + 59_999) / 60_000).toInt())), undo = ChatUndo.Timer)
    }

    private fun duration(minutes: Int): ChatText = when {
        minutes < 60 -> ChatText.plural(R.plurals.soundly_chat_minutes, minutes, minutes)
        minutes % 60 == 0 -> ChatText.plural(R.plurals.soundly_chat_hours, minutes / 60, minutes / 60)
        else -> ChatText.of(R.string.soundly_chat_hours_minutes, minutes / 60, minutes % 60)
    }

    private companion object {
        const val TRACK_CHANGE_WAIT_MS = 1_500L
        const val VOLUME_STEPS = 2

        /** Por debajo de −1,2 el perfil deja de proponer esa canción. */
        const val DISLIKE_WEIGHT = -1.5f
    }
}
