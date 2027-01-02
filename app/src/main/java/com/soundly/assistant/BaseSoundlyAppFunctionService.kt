package com.soundly.assistant

import android.content.Context
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionServiceEntryPoint
import androidx.media3.common.util.UnstableApi
import com.soundly.ai.chat.ChatCommand
import com.soundly.ai.chat.ChatPlayerControls
import com.soundly.ai.chat.Reply
import com.soundly.ai.director.SoundlyDirector
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Lo que un asistente como Gemini puede hacer con Soundly en Android 16 o posterior. Los comentarios en inglés de
 * cada función no son para quien programa: son lo que lee el asistente para saber cuándo usarla.
 *
 * Solo hay acciones que se deshacen con otra: nada que borre música ni listas.
 */
@RequiresApi(36)
@OptIn(UnstableApi::class)
@AndroidEntryPoint
@AppFunctionServiceEntryPoint(
    serviceName = "SoundlyAppFunctionService",
    appFunctionXmlFileName = "soundly_app_function_service",
)
abstract class BaseSoundlyAppFunctionService : AppFunctionService() {
    @Inject internal lateinit var outside: OutsideRequests
    @Inject internal lateinit var controls: ChatPlayerControls
    @Inject internal lateinit var director: dagger.Lazy<SoundlyDirector>

    /**
     * Finds music and starts playing it right away, replacing what is playing. Works with a song, an artist, an
     * album, one of the user's playlists, a genre, a mood or an activity.
     *
     * @param request What to play, in the user's own words and language, without the app name (e.g., "Bohemian
     *   Rhapsody by Queen", "my gym playlist", "something calm to study"). An empty text resumes the last session or
     *   plays music the user likes.
     * @return A sentence that says what is playing now, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun playMusic(request: String): String =
        outside.play(SpokenRequest(request.trim())) ?: throw AppFunctionElementNotFoundException("No music found for: $request")

    /**
     * Finds music and adds it to the queue, without interrupting what is playing. A single song plays next.
     *
     * @param request What to add, in the user's own words and language (e.g., "Yellow by Coldplay").
     * @return A sentence that says what was added, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun addToQueue(request: String): String {
        if (request.isBlank()) throw AppFunctionInvalidArgumentException("Say which song, artist or album to add.")
        return outside.enqueue(request.trim()) ?: throw AppFunctionElementNotFoundException("No music found for: $request")
    }

    /**
     * Resumes the music that was paused, or the last session if the app was closed.
     *
     * @return A sentence that says what is playing now, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun resumeMusic(): String {
        if (!outside.resume()) throw AppFunctionElementNotFoundException("There is nothing to resume. Use playMusic instead.")
        return say(controls.nowPlaying())
    }

    /**
     * Pauses the music.
     *
     * @return A sentence that confirms it, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun pauseMusic(): String = run(ChatCommand.Pause)

    /**
     * Skips to the next song of the queue.
     *
     * @return A sentence that says what is playing now, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun skipToNextSong(): String = run(ChatCommand.Next)

    /**
     * Goes back to the previous song, or to the start of the current one.
     *
     * @return A sentence that says what is playing now, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun skipToPreviousSong(): String = run(ChatCommand.Previous)

    /**
     * Tells which song is playing and who sings it.
     *
     * @return A sentence with the title and the artist, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getCurrentSong(): String = onMain { say(controls.nowPlaying()) }

    /**
     * Adds the song that is playing to the user's liked songs, or removes it from them.
     *
     * @param isLiked True to like the song, false to remove the like.
     * @return A sentence that confirms it, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setCurrentSongLiked(isLiked: Boolean): String = run(ChatCommand.Like(isLiked))

    /**
     * Turns shuffle on or off for the music that is playing.
     *
     * @param isOn True to shuffle, false to play in order.
     * @return A sentence that confirms it, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setShuffle(isOn: Boolean): String = run(ChatCommand.Shuffle(isOn))

    /**
     * Sets a sleep timer that stops the music after some minutes, or cancels the one that is set.
     *
     * @param minutes Minutes until the music stops, from 1 to 720. Use 0 to cancel the timer.
     * @return A sentence that confirms it, in the language of the app.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setSleepTimer(minutes: Int): String = when (minutes) {
        0 -> run(ChatCommand.CancelSleepTimer)
        in 1..MAX_TIMER_MINUTES -> run(ChatCommand.SleepTimer(minutes))
        else -> throw AppFunctionInvalidArgumentException("The timer goes from 1 to $MAX_TIMER_MINUTES minutes.")
    }

    /**
     * Lets Elise, the DJ of the app, choose the music: she plays blocks of a few songs, each with its own theme, and
     * keeps going until the user plays something else. Use it when the user wants a DJ or does not know what to play.
     *
     * @param wish What the music should be about, in the user's own words (e.g., "nineties rock"). Omit it to let her decide.
     * @return The name of the first theme.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun startDj(wish: String? = null): String = onMain {
        val section = director.get().start(cutsCurrent = true, wish = wish?.trim()?.ifEmpty { null })
            ?: throw AppFunctionElementNotFoundException("No music found to start with.")
        section.title.resolve(context())
    }

    private fun context(): Context = this

    private suspend fun run(command: ChatCommand.Instant): String = onMain { say(controls.run(command)) }

    private fun say(reply: Reply): String = reply.text.resolve(context())

    private suspend fun <T> onMain(block: suspend () -> T): T = withContext(Dispatchers.Main.immediate) { block() }

    private companion object {
        const val MAX_TIMER_MINUTES = 720
    }
}
