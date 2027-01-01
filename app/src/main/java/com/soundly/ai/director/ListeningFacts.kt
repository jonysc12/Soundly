package com.soundly.ai.director

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Lo que cuentan las reproducciones guardadas en el teléfono: de aquí salen los temas del pasado. */
internal data class ListeningFacts(
    /** Lo más escuchado en las últimas semanas, de más a menos, como todas las demás listas. */
    val top: List<Long> = emptyList(),
    val months: Map<YearMonth, List<Long>> = emptyMap(),
    val today: DayOfWeek = DayOfWeek.MONDAY,
    /** Lo que suele sonar este día de la semana y no tanto los demás. */
    val weekday: List<Long> = emptyList(),
    val forgotten: List<Long> = emptyList(),
    val played: Set<Long> = emptySet(),
) {
    class Play(val songId: Long, val time: Long)

    companion object {
        /** Con menos canciones no hay sección que armar. */
        const val MIN_SONGS = 4

        private const val RECENT_DAYS = 30L
        private const val WEEKDAY_SPAN_DAYS = 90L
        private const val FORGOTTEN_AFTER_DAYS = 45L
        private const val FORGOTTEN_MIN_PLAYS = 4
        private const val MAX_PER_LIST = 30

        fun from(plays: List<Play>, today: LocalDate, zone: ZoneId): ListeningFacts {
            if (plays.isEmpty()) return ListeningFacts(today = today.dayOfWeek)
            val dated = plays.map { it.songId to Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }

            val thisMonth = YearMonth.from(today)
            val months = dated.groupBy({ YearMonth.from(it.second) }, { it.first })
                // El mes pasado todavía no es un recuerdo.
                .filterKeys { it < thisMonth.minusMonths(1) }
                .mapValues { (_, ids) -> ids.ranked() }
                .filterValues { it.size >= MIN_SONGS }

            val lately = dated.filter { it.second > today.minusDays(WEEKDAY_SPAN_DAYS) }
            val totals = lately.groupingBy { it.first }.eachCount()
            val onThisDay = lately.filter { it.second.dayOfWeek == today.dayOfWeek }.groupingBy { it.first }.eachCount()
            // Repartida al azar, una canción cae en este día una de cada siete veces: se pide más del doble.
            val weekday = onThisDay.filter { (id, count) -> count >= 2 && count * 3 >= totals.getValue(id) }
                .entries.sortedByDescending { it.value }.map { it.key }.take(MAX_PER_LIST)

            val limit = today.minusDays(FORGOTTEN_AFTER_DAYS)
            val forgotten = dated.groupBy({ it.first }, { it.second })
                .filterValues { days -> days.size >= FORGOTTEN_MIN_PLAYS && days.max() < limit }
                .entries.sortedByDescending { it.value.size }.map { it.key }.take(MAX_PER_LIST)

            return ListeningFacts(
                top = dated.filter { it.second > today.minusDays(RECENT_DAYS) }.map { it.first }.ranked(),
                months = months,
                today = today.dayOfWeek,
                weekday = weekday.takeIf { it.size >= MIN_SONGS }.orEmpty(),
                forgotten = forgotten.takeIf { it.size >= MIN_SONGS }.orEmpty(),
                played = plays.mapTo(HashSet()) { it.songId },
            )
        }

        private fun List<Long>.ranked(): List<Long> =
            groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(MAX_PER_LIST)
    }
}
