package com.soundly.ai.director

import com.soundly.ai.NaturalLanguageQueryDetector
import kotlin.random.Random
import kotlin.reflect.KClass

/** Con qué cuenta el modo Dirigir para elegir de qué va lo siguiente. */
internal data class DirectorKnowledge(
    val facts: ListeningFacts = ListeningFacts(),
    /** Sus artistas, del que más le gusta al que menos. */
    val artists: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val avoided: Set<String> = emptySet(),
    val isOnline: Boolean = true,
) {
    val knowsTaste: Boolean get() = facts.top.isNotEmpty() || artists.isNotEmpty() || genres.isNotEmpty()
}

/** Elige el tema de la próxima sección: algo conocido, algo por descubrir y otra vez. */
internal class DirectorPlanner(private val random: Random = Random.Default) {

    /**
     * Los temas que valdrían ahora, el mejor primero: si uno no reúne canciones se prueba el siguiente.
     * [liked] son artistas de canciones que le gustaron mientras sonaban y [rejected] las clases de tema que quitó.
     */
    fun next(
        past: List<DirectorTheme>,
        knowledge: DirectorKnowledge,
        liked: List<String> = emptyList(),
        rejected: Set<KClass<out DirectorTheme>> = emptySet(),
    ): List<DirectorTheme> {
        val fromLikes = if (knowledge.isOnline) {
            liked.map { DirectorTheme.CloseTo(it, isFromLike = true) }.filterNot { theme -> past.any { it is DirectorTheme.CloseTo && it.artist == theme.artist } }
        } else {
            emptyList()
        }
        if (!knowledge.knowsTaste) return fromLikes + if (knowledge.isOnline) DirectorTheme.Trending else DirectorTheme.Unplayed

        // Lo que se pidió no cuenta para alternar: no lo eligió Soundly.
        val last = past.lastOrNull { it !is DirectorTheme.Request }
        val wantsFamiliar = last == null || !last.isFamiliar
        val recentKinds = past.takeLast(KINDS_REMEMBERED).map { it::class }
        val fresh = candidates(knowledge)
            .filterNot { isWornOut(it, past) }
            .shuffled(random)
            .sortedBy { theme ->
                (if (theme.isFamiliar == wantsFamiliar) 0 else 4) +
                    (if (theme::class in rejected) 2 else 0) +
                    (if (theme::class in recentKinds) 1 else 0)
            }
        return (if (wantsFamiliar) emptyList() else fromLikes) + fresh
    }

    private fun candidates(knowledge: DirectorKnowledge): List<DirectorTheme> = buildList {
        val facts = knowledge.facts
        val artists = knowledge.artists.filterNot { NaturalLanguageQueryDetector.normalize(it) in knowledge.avoided }.take(ARTISTS_CONSIDERED)
        add(DirectorTheme.Favorites)
        facts.months.keys.shuffled(random).take(2).forEach { add(DirectorTheme.Month(it)) }
        if (facts.weekday.isNotEmpty()) add(DirectorTheme.Weekday(facts.today))
        if (facts.forgotten.isNotEmpty()) add(DirectorTheme.Forgotten)
        artists.shuffled(random).take(2).forEach { add(DirectorTheme.ArtistTime(it)) }
        if (knowledge.isOnline) {
            add(DirectorTheme.Fresh)
            artists.shuffled(random).take(2).forEach { add(DirectorTheme.CloseTo(it)) }
            knowledge.genres.randomOrNull(random)?.let { add(DirectorTheme.Genre(it)) }
        } else {
            add(DirectorTheme.Unplayed)
        }
    }

    /** Un mes o un artista no se repite; los temas sin apellido pueden volver al cabo de un rato. */
    private fun isWornOut(theme: DirectorTheme, past: List<DirectorTheme>): Boolean = when (theme) {
        is DirectorTheme.CloseTo -> past.any { it is DirectorTheme.CloseTo && it.artist == theme.artist }
        DirectorTheme.Favorites, DirectorTheme.Fresh, DirectorTheme.Unplayed, DirectorTheme.Forgotten, is DirectorTheme.Weekday ->
            theme in past.takeLast(SECTIONS_BEFORE_REPEATING)
        else -> theme in past
    }

    private companion object {
        const val ARTISTS_CONSIDERED = 8
        const val KINDS_REMEMBERED = 3
        const val SECTIONS_BEFORE_REPEATING = 4
    }
}
