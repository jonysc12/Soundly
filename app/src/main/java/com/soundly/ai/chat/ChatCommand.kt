package com.soundly.ai.chat

import com.soundly.ai.PlaylistRequest
import com.soundly.ai.SessionRefinement

/** Qué hacer con la música que se encuentre. */
enum class MusicTarget {
    /** Se enseña en el chat y la persona decide. */
    SHOW,

    /** Empieza a sonar. */
    PLAY,

    /** Se suma a lo que viene, sin quitar nada. */
    QUEUE,

    /** Sustituye lo que viene sin cortar la canción actual. */
    UP_NEXT,
}

/** Lo que una persona puede pedir en el chat, ya entendido. */
sealed interface ChatCommand {

    /** Se cumple al momento, sin buscar nada: puede ir junto a otra petición en la misma frase. */
    sealed interface Instant : ChatCommand

    /** Con [lastResult] ("ponla") se refiere a lo que se acaba de enseñar, si hay algo. */
    data class Resume(val lastResult: Boolean = false) : Instant
    data object Pause : Instant
    data object Next : Instant
    data object Previous : Instant
    data class Shuffle(val on: Boolean) : Instant
    data class Repeat(val kind: RepeatKind) : Instant
    data class Volume(val up: Boolean) : Instant
    data class Like(val liked: Boolean) : Instant
    data object DislikeCurrent : Instant
    data object ClearQueue : Instant
    data object RemoveNext : Instant
    data class SleepTimer(val minutes: Int) : Instant
    data object SleepAtEndOfSong : Instant
    data object CancelSleepTimer : Instant
    data class SleepAt(val clock: ClockTime) : Instant

    /** Adelantar o, en negativo, retroceder dentro de la canción. */
    data class SeekBy(val seconds: Int) : Instant
    data class SeekTo(val seconds: Int) : Instant
    data class Karaoke(val on: Boolean) : Instant
    data class Autoplay(val on: Boolean) : Instant
    data object WhatsNext : Instant
    data object SongLength : Instant

    data object NowPlaying : ChatCommand
    data object AskSleepTimer : ChatCommand
    data object SleepTimerStatus : ChatCommand
    data object Undo : ChatCommand

    /** Canciones de alguien, de un ambiente o de lo que sea que diga [request]. */
    data class Music(
        val request: String,
        /** Posibles artistas nombrados, en el orden en que se dijeron. */
        val names: List<String> = emptyList(),
        /** El trozo de la petición que nombra algo ("Queen y Coldplay"). */
        val subject: String = "",
        /** La petición sin ese trozo ("canciones tristes de"). */
        val rest: String = "",
        val target: MusicTarget = MusicTarget.SHOW,
        val playlist: PlaylistRequest? = null,
        val count: Int? = null,
        /** Lo que se le ocurrió al modelo para cumplirla; nulo si la entendieron las reglas. */
        val ideas: MusicIdeas? = null,
    ) : ChatCommand

    data class Album(
        val text: String,
        /** "Un disco de Queen": lo que sigue puede ser el artista y no el título. */
        val mayBeArtist: Boolean = false,
        val latest: Boolean = false,
        val target: MusicTarget = MusicTarget.SHOW,
        val playlist: PlaylistRequest? = null,
    ) : ChatCommand

    data class SingleSong(val text: String, val target: MusicTarget, val artist: String? = null) : ChatCommand

    /** "Pon una canción", "crea una playlist": falta lo principal y hay que preguntarlo. */
    data class Ask(val question: ChatQuestion) : ChatCommand

    /** Más música como la que suena; con [sameArtist], solo de quien la canta. */
    data class MoreLikeCurrent(
        val sameArtist: Boolean = false,
        val count: Int? = null,
        val playlist: PlaylistRequest? = null,
    ) : ChatCommand

    /** Una playlist suya; sin nombre, sus favoritas. */
    data class OwnPlaylist(val name: String?, val target: MusicTarget, val fallback: Music?) : ChatCommand

    /** Retoca lo último que se armó o, si no hay nada, lo que viene en la cola. */
    data class Refine(val text: String, val kind: SessionRefinement?) : ChatCommand

    /** Más canciones de lo mismo que se acaba de pedir. */
    data class More(val count: Int?, val toQueue: Boolean) : ChatCommand

    data object Another : ChatCommand
    data class Remove(val who: String, val fromQueue: Boolean) : ChatCommand
    data class Save(val name: String?) : ChatCommand
    data class SaveQueue(val name: String?) : ChatCommand
    data class NameIt(val name: String) : ChatCommand
    data class AddCurrentToPlaylist(val playlist: String) : ChatCommand

    /** Agrega [wanted] a una playlist que ya existe; nulo es lo último que se enseñó. */
    data class AddToPlaylist(val wanted: ChatCommand?, val playlist: String) : ChatCommand

    /** Sin [who], la canción que suena. */
    data class RemoveFromPlaylist(val who: String?, val playlist: String) : ChatCommand
    data class RenamePlaylist(val playlist: String, val name: String) : ChatCommand
    data class DeletePlaylist(val playlist: String, val isConfirmed: Boolean = false) : ChatCommand
    data object MyPlaylists : ChatCommand

    /** "La segunda": una canción de lo último que se enseñó, contando desde 1; −1 es la última. */
    data class Pick(val position: Int, val action: PickAction) : ChatCommand

    /** Una canción de la que solo se recuerda un trozo de la letra. */
    data class SongByLyrics(val lyrics: String, val target: MusicTarget) : ChatCommand
    data class AlbumOfCurrent(val target: MusicTarget) : ChatCommand
    data object ShowLyrics : ChatCommand
    data class Video(val on: Boolean) : ChatCommand
    data object Share : ChatCommand

    /** Descarga [wanted]; nulo es lo último que se enseñó o lo que suena ([onlyCurrent]). */
    data class Download(val wanted: ChatCommand? = null, val onlyCurrent: Boolean = false) : ChatCommand
    data class WakeUp(val clock: ClockTime) : ChatCommand

    /** Lo que se escuchó en [period]; con [isTop], lo que más. */
    data class History(val period: Period, val isTop: Boolean, val target: MusicTarget) : ChatCommand

    /** "Dirige tú": Soundly va poniendo la música por temas. */
    data object Direct : ChatCommand

    /** Dirigir con algo en mente: "dirige con puro rock de los 90". Si ya dirige, la próxima sección va de eso. */
    data class DirectAbout(val wish: String) : ChatCommand
    data object StopDirecting : ChatCommand
    data object ChangeTheme : ChatCommand

    /** Que presente los temas de viva voz, o que se calle. */
    data class Speak(val on: Boolean) : ChatCommand

    /** "¿Por qué pusiste esta?" */
    data object Why : ChatCommand

    /** "Nunca me pongas reggaetón", "me encanta Queen". */
    data class Remember(val text: String, val liked: Boolean) : ChatCommand
    data class Forget(val text: String?) : ChatCommand
    data object TasteSummary : ChatCommand

    /** Empieza una conversación en blanco. */
    data object NewChat : ChatCommand

    data class CallMe(val name: String) : ChatCommand
    data object MyName : ChatCommand

    /** Cómo se siente o qué va a hacer; [request] es la música que lo acompaña. */
    data class Feeling(val kind: FeelingKind, val request: String) : ChatCommand
    data class Talk(val kind: TalkKind) : ChatCommand

    /** "No" a lo que el chat propuso. */
    data object Declined : ChatCommand

    data object Greeting : ChatCommand
    data object Thanks : ChatCommand
    data object Help : ChatCommand

    /** Una pregunta que no es de música: es mejor admitirlo que contestar con canciones. */
    data object Question : ChatCommand
}

/** Con quién cumpliría el modelo una petición y qué nombre le pondría. */
data class MusicIdeas(val artists: List<String>, val title: String? = null)

enum class RepeatKind { OFF, ALL, ONE }

enum class PickAction { PLAY, QUEUE, REMOVE }

enum class Period { LAST, TODAY, YESTERDAY, WEEK, MONTH }

enum class FeelingKind { SAD, HEARTBROKEN, STRESSED, ANGRY, TIRED, HAPPY, BORED, IN_LOVE, BIRTHDAY, BUSY, RAINY, COLD, HOT, HUNGRY, SICK }

enum class TalkKind { LOVES_THIS, ABOUT_SONG, JOKE, HOW_ARE_YOU, FINE, WHO_ARE_YOU, PRAISE, COMPLAINT, LAUGH, BYE, GOOD_NIGHT, IN_DANGER }

/** Lo que el chat acaba de preguntar: la respuesta suele ser una palabra suelta que solo se entiende así. */
sealed interface ChatQuestion {
    data object Timer : ChatQuestion

    /**
     * De quién es la canción [title]; [options] son quienes tienen una con ese título, la más probable
     * primero. Si no [isOpen], ya se puso una y solo se espera por si había que corregirla.
     */
    data class Artist(val title: String, val options: List<String>, val target: MusicTarget, val isOpen: Boolean = true) : ChatQuestion

    data class Song(val target: MusicTarget) : ChatQuestion
    data class Album(val target: MusicTarget) : ChatQuestion
    data class Playlist(val request: PlaylistRequest, val count: Int? = null) : ChatQuestion
    data object Alarm : ChatQuestion
    data object Name : ChatQuestion

    /** Algo que el chat propuso: con un "sí" se cumple [accepted]. */
    data class Offer(val accepted: ChatCommand) : ChatQuestion
}

/** Lo que hay alrededor de la frase y cambia lo que significa. */
data class ChatContext(
    val question: ChatQuestion? = null,
    /** Hay un resultado en la conversación al que referirse. */
    val hasResult: Boolean = false,
    /** Se abrió desde el reproductor: lo que se pida es para lo que viene. */
    val fromQueue: Boolean = false,
    /** Los nombres de sus playlists: "agrega esta a Viaje" solo se entiende si hay una que se llame así. */
    val playlists: List<String> = emptyList(),
    /** Qué se hizo con la última música pedida: "¿y de Zoé?" quiere lo mismo. */
    val lastTarget: MusicTarget? = null,
    /** Está en el modo Dirigir: "otro tema" es otra sección y no otra canción. */
    val isDirecting: Boolean = false,
)
