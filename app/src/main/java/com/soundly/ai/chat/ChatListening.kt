package com.soundly.ai.chat

import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Lo que se ha escuchado en este teléfono, para poder hablar de ello. No sale del teléfono. */
@Singleton
internal class ChatListening @Inject constructor(private val musicRepository: MusicRepository) {

    /** Lo escuchado en [period]: primero lo más reciente o, con [isTop], lo que más veces sonó. */
    suspend fun songs(period: Period, isTop: Boolean): List<Song> {
        if (period == Period.LAST) return musicRepository.observeRecentSongs(MAX_SONGS).firstOrNull().orEmpty()
        val range = rangeOf(period, LocalDate.now(), ZoneId.systemDefault())
        val events = withTimeoutOrNull(WAIT_MS) { musicRepository.observePlayEventsSince(range.first).first() }.orEmpty()
            .filter { it.timestamp in range }
        val ids = if (isTop) {
            events.groupingBy { it.songId }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        } else {
            events.map { it.songId }.distinct()
        }
        return musicRepository.songsByIds(ids.take(MAX_SONGS))
    }

    suspend fun lastSong(): Song? = withTimeoutOrNull(WAIT_MS) { musicRepository.observeRecentSongs(1).first() }?.firstOrNull()

    companion object {
        private const val MAX_SONGS = 50
        private const val WAIT_MS = 1_500L

        /** De la medianoche con la que empieza [period] al final de su último día, en milisegundos. */
        fun rangeOf(period: Period, today: LocalDate, zone: ZoneId): LongRange {
            fun startOf(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val first = when (period) {
                Period.TODAY, Period.LAST -> today
                Period.YESTERDAY -> today.minusDays(1)
                Period.WEEK -> today.minusDays(6)
                Period.MONTH -> today.minusDays(29)
            }
            val end = if (period == Period.YESTERDAY) today else today.plusDays(1)
            return startOf(first) until startOf(end)
        }

        fun salutation(time: LocalTime): Int = when (time.hour) {
            in 5..11 -> R.string.soundly_chat_hello_morning
            in 12..18 -> R.string.soundly_chat_hello_afternoon
            else -> R.string.soundly_chat_hello_night
        }

        /** Los dos artistas que más aparecen, si de verdad destacan. */
        fun mainArtists(songs: List<Song>): List<String> =
            songs.mapNotNull { it.artistNames.firstOrNull()?.takeIf(String::isNotBlank) }
                .groupingBy { it }.eachCount().entries
                .filter { it.value >= 2 }.sortedByDescending { it.value }.take(2).map { it.key }
    }
}
