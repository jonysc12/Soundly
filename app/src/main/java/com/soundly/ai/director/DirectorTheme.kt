package com.soundly.ai.director

import com.soundly.R
import com.soundly.ai.chat.ChatText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** De qué va una sección del modo Dirigir. */
sealed interface DirectorTheme {
    /** Va de música que ya conoce; si no, es para descubrir. */
    val isFamiliar: Boolean

    data object Favorites : DirectorTheme { override val isFamiliar = true }
    data class Month(val month: YearMonth) : DirectorTheme { override val isFamiliar = true }
    data class Weekday(val day: DayOfWeek) : DirectorTheme { override val isFamiliar = true }

    /** Sonaban mucho y llevan semanas sin ponerse. */
    data object Forgotten : DirectorTheme { override val isFamiliar = true }
    data class ArtistTime(val artist: String) : DirectorTheme { override val isFamiliar = true }

    /** Parecido a [artist]; [isFromLike] cuando es porque le gustó una suya mientras sonaba. */
    data class CloseTo(val artist: String, val isFromLike: Boolean = false) : DirectorTheme { override val isFamiliar = false }
    data class Genre(val name: String) : DirectorTheme { override val isFamiliar = false }
    data object Fresh : DirectorTheme { override val isFamiliar = false }

    /** Las tiene en el teléfono y nunca las ha puesto. */
    data object Unplayed : DirectorTheme { override val isFamiliar = false }

    /** Todavía no se sabe qué le gusta. */
    data object Trending : DirectorTheme { override val isFamiliar = false }

    /**
     * Se le ocurrió al modelo: [artists] que van juntos bajo un motivo. Sin artistas es algo que se le pidió
     * y se busca por su nombre.
     */
    data class Idea(val title: String, val artists: List<String> = emptyList()) : DirectorTheme { override val isFamiliar = false }

    /** Lo pidió en el chat mientras Soundly dirigía. */
    data class Request(val title: String) : DirectorTheme { override val isFamiliar = true }

    companion object {
        internal const val SEPARATOR = '|'

        /** Lo contrario de [encoded]; nulo si el texto no es de un tema. */
        fun decode(text: String): DirectorTheme? = runCatching {
            val detail = text.substringAfter(':', "")
            when (text.substringBefore(':')) {
                "favorites" -> Favorites
                "month" -> Month(YearMonth.parse(detail))
                "weekday" -> Weekday(DayOfWeek.valueOf(detail))
                "forgotten" -> Forgotten
                "artist" -> ArtistTime(detail)
                "close" -> CloseTo(detail)
                "liked" -> CloseTo(detail, isFromLike = true)
                "genre" -> Genre(detail)
                "fresh" -> Fresh
                "unplayed" -> Unplayed
                "trending" -> Trending
                "idea" -> detail.split(SEPARATOR).let { Idea(it.first(), it.drop(1)) }
                "request" -> Request(detail)
                else -> null
            }
        }.getOrNull()
    }
}

internal fun DirectorTheme.encoded(): String = when (this) {
    DirectorTheme.Favorites -> "favorites"
    is DirectorTheme.Month -> "month:$month"
    is DirectorTheme.Weekday -> "weekday:${day.name}"
    DirectorTheme.Forgotten -> "forgotten"
    is DirectorTheme.ArtistTime -> "artist:$artist"
    is DirectorTheme.CloseTo -> if (isFromLike) "liked:$artist" else "close:$artist"
    is DirectorTheme.Genre -> "genre:$name"
    DirectorTheme.Fresh -> "fresh"
    DirectorTheme.Unplayed -> "unplayed"
    DirectorTheme.Trending -> "trending"
    is DirectorTheme.Idea -> "idea:" + (listOf(title) + artists).joinToString(DirectorTheme.SEPARATOR.toString()) { it.replace(DirectorTheme.SEPARATOR, ' ') }
    is DirectorTheme.Request -> "request:$title"
}

/** El nombre corto que se ve en el reproductor. */
fun DirectorTheme.title(): ChatText = when (this) {
    DirectorTheme.Favorites -> ChatText.of(R.string.soundly_chat_dj_favorites)
    is DirectorTheme.Month -> ChatText.of(R.string.soundly_chat_dj_month, month.spoken())
    is DirectorTheme.Weekday -> ChatText.of(weekdayTitles[day.ordinal])
    DirectorTheme.Forgotten -> ChatText.of(R.string.soundly_chat_dj_forgotten)
    is DirectorTheme.ArtistTime -> ChatText.of(R.string.soundly_chat_dj_artist, artist)
    is DirectorTheme.CloseTo -> ChatText.of(R.string.soundly_chat_dj_close, artist)
    is DirectorTheme.Genre -> ChatText.of(R.string.soundly_chat_dj_genre, name)
    DirectorTheme.Fresh -> ChatText.of(R.string.soundly_chat_dj_fresh)
    DirectorTheme.Unplayed -> ChatText.of(R.string.soundly_chat_dj_unplayed)
    DirectorTheme.Trending -> ChatText.of(R.string.soundly_chat_dj_trending)
    is DirectorTheme.Idea -> ChatText.of(R.string.soundly_chat_as_is, title)
    is DirectorTheme.Request -> ChatText(R.string.soundly_chat_as_is, listOf(title))
}

/**
 * Lo que se dice al empezar la sección. [artist] es quien abre y [turn] cuántas secciones van: con él se
 * alternan las formas de decirlo, siempre la misma para la misma sección.
 */
internal fun DirectorTheme.intro(artist: String, turn: Int): ChatText {
    fun pick(vararg options: Int) = options[turn.mod(options.size)]
    return when (this) {
        DirectorTheme.Favorites -> ChatText.of(pick(R.string.soundly_chat_dj_favorites_intro, R.string.soundly_chat_dj_favorites_intro_b), artist)
        is DirectorTheme.Month -> ChatText.of(pick(R.string.soundly_chat_dj_month_intro, R.string.soundly_chat_dj_month_intro_b), month.spoken(), artist)
        is DirectorTheme.Weekday -> ChatText.of(R.string.soundly_chat_dj_weekday_intro, artist)
        DirectorTheme.Forgotten -> ChatText.of(R.string.soundly_chat_dj_forgotten_intro, artist)
        is DirectorTheme.ArtistTime -> ChatText.of(R.string.soundly_chat_dj_artist_intro, this.artist)
        is DirectorTheme.CloseTo ->
            if (isFromLike) {
                ChatText.of(R.string.soundly_chat_dj_liked_intro, this.artist)
            } else {
                ChatText.of(pick(R.string.soundly_chat_dj_close_intro, R.string.soundly_chat_dj_close_intro_b), this.artist, artist)
            }
        is DirectorTheme.Genre -> ChatText.of(R.string.soundly_chat_dj_genre_intro, name)
        DirectorTheme.Fresh -> ChatText.of(pick(R.string.soundly_chat_dj_fresh_intro, R.string.soundly_chat_dj_fresh_intro_b), artist)
        DirectorTheme.Unplayed -> ChatText.of(R.string.soundly_chat_dj_unplayed_intro)
        DirectorTheme.Trending -> ChatText.of(R.string.soundly_chat_dj_trending_intro)
        is DirectorTheme.Idea -> ChatText.of(pick(R.string.soundly_chat_dj_idea_intro, R.string.soundly_chat_dj_idea_intro_b), title, artist)
        is DirectorTheme.Request -> ChatText.of(R.string.soundly_chat_dj_request_intro)
    }
}

/** "enero", o "enero de 2024" si no es de este año. */
private fun YearMonth.spoken(): Any {
    val name = month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
    return if (year == LocalDate.now().year) name else ChatText.of(R.string.soundly_chat_dj_month_year, name, year.toString())
}

private val weekdayTitles = intArrayOf(
    R.string.soundly_chat_dj_monday,
    R.string.soundly_chat_dj_tuesday,
    R.string.soundly_chat_dj_wednesday,
    R.string.soundly_chat_dj_thursday,
    R.string.soundly_chat_dj_friday,
    R.string.soundly_chat_dj_saturday,
    R.string.soundly_chat_dj_sunday,
)
