package com.soundly.ai.chat

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.soundly.R
import com.soundly.ai.BuiltAiSession
import com.soundly.ai.SavedAiPlaylist
import com.soundly.data.model.Song

/** Texto por traducir: el idioma se elige en pantalla, no aquí. Un argumento puede ser otro [ChatText]. */
@Immutable
data class ChatText(@param:StringRes @param:PluralsRes val res: Int, val args: List<Any> = emptyList(), val quantity: Int? = null) {
    companion object {
        fun of(@StringRes res: Int, vararg args: Any) = ChatText(res, args.toList())
        fun plural(@PluralsRes res: Int, quantity: Int, vararg args: Any) = ChatText(res, args.toList(), quantity)
    }

    fun resolve(context: Context): String {
        val values = args.map { if (it is ChatText) it.resolve(context) else it }.toTypedArray()
        return if (quantity == null) context.getString(res, *values) else context.resources.getQuantityString(res, quantity, *values)
    }
}

@Immutable
sealed interface ChatMessage {
    val id: Long

    data class User(override val id: Long, val text: String) : ChatMessage

    data class Soundly(
        override val id: Long,
        val text: ChatText,
        val card: MusicCard? = null,
        val undo: ChatUndo? = null,
        val isUndone: Boolean = false,
    ) : ChatMessage
}

/** Música encontrada o armada, dentro de una respuesta. */
@Immutable
data class MusicCard(
    val session: BuiltAiSession,
    val title: String,
    val subtitle: String? = null,
    /** Ya está sonando o en la cola: no hace falta ofrecer otra vez que suene. */
    val isInPlayer: Boolean = false,
    val savedPlaylist: SavedAiPlaylist? = null,
    val isSaving: Boolean = false,
    /** Un disco, una playlist suya o una canción suelta no se retocan: se vuelve a pedir otra cosa. */
    val isRefinable: Boolean = true,
) {
    val tracks: List<Song> get() = session.tracks
}

/** Cómo deshacer lo que se acaba de hacer. */
sealed interface ChatUndo {
    /** Lo que venía antes del cambio: el deshacer del reproductor caduca a los segundos y el chat no. */
    data class QueueChange(val previous: List<Song>, val sourceTitle: String?) : ChatUndo
    data class QueuedSongs(val ids: Set<Long>) : ChatUndo
    data class SavedPlaylist(val id: String) : ChatUndo
    data class AddedToPlaylist(val id: String, val songs: List<Song>) : ChatUndo
    data class RemovedFromPlaylist(val id: String, val songs: List<Song>) : ChatUndo
    data object Timer : ChatUndo
    data class Tastes(val loved: List<String>, val avoided: List<String>) : ChatUndo
}

@Immutable
data class SoundlyChatState(
    val messages: List<ChatMessage> = emptyList(),
    val isWorking: Boolean = false,
    /** Frases listas para tocar; siempre son cosas que el chat sabe hacer. */
    val suggestions: List<ChatText> = emptyList(),
    /** Al empezar un chat nuevo se puede volver al que se dejó. */
    val hasPrevious: Boolean = false,
    /** El saludo de la pantalla vacía, según la hora y con su nombre si lo dijo. */
    val greeting: ChatText? = null,
)

enum class ChatOrigin { HOME, SEARCH, PLAYER }

internal class Reply(val text: ChatText, val card: MusicCard? = null, val undo: ChatUndo? = null) {
    /** Solo anuncia que salió bien: Soundly puede decirlo con sus palabras. Lo demás lleva datos que no debe cambiar. */
    val isAnnouncement: Boolean get() = text.res in announcements

    /** No se pudo, y vale la pena probar de otra manera. */
    val isSetback: Boolean get() = text.res in setbacks

    private companion object {
        val announcements = setOf(
            R.string.soundly_chat_playing, R.string.soundly_chat_up_next, R.string.soundly_chat_song_next, R.plurals.soundly_chat_queued, R.plurals.soundly_chat_queued_like,
            R.plurals.soundly_chat_found, R.plurals.soundly_chat_found_artist, R.string.soundly_chat_found_taste, R.string.soundly_chat_found_known,
            R.string.soundly_chat_found_song, R.string.soundly_chat_found_album, R.string.soundly_chat_lyrics_match,
            R.string.soundly_chat_dj_request_now, R.string.soundly_chat_dj_request_next, R.string.soundly_chat_dj_changed,
            R.string.soundly_chat_paused, R.string.soundly_chat_resumed, R.string.soundly_chat_next_done, R.string.soundly_chat_liked, R.string.soundly_chat_disliked,
            R.string.soundly_chat_loved, R.string.soundly_chat_avoided,
        )
        val setbacks = setOf(
            R.string.soundly_chat_nothing_found, R.string.soundly_chat_nothing_on_phone, R.string.soundly_chat_not_on_phone, R.string.soundly_chat_not_found,
            R.string.soundly_chat_album_not_found, R.string.soundly_chat_lyrics_no_match, R.string.soundly_chat_not_understood, R.string.soundly_chat_playlist_not_found,
        )
    }
}

/** Qué parte del reproductor pide ver el chat. */
enum class PlayerView { COVER, LYRICS }
