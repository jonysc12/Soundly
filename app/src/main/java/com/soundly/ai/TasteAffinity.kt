package com.soundly.ai

import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.TasteTrack
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/** Suma al perfil los artistas que la persona dijo en el chat que le encantan, por delante de los demás. */
fun LocalTasteProfile.withLoved(loved: List<String>): LocalTasteProfile {
    val artists = loved.filterNot(SmartLocalIntentParser::isDescriptive)
    if (artists.isEmpty()) return this
    val top = maxOf(5f, artistScores.values.maxOrNull() ?: 0f)
    val keys = artists.map { it.lowercase() }
    return copy(
        artistScores = artistScores + keys.associateWith { top },
        favoriteArtistNames = favoriteArtistNames + keys,
        topArtistsRanked = (keys + topArtistsRanked).distinct(),
        hasPersonalData = true,
    )
}

/** Pistas afines a una canción que le gusta a la persona. */
data class SeedRadio(
    val seedTitle: String,
    val seedArtist: String,
    val songs: List<com.soundly.data.model.Song>,
)

/**
 * Cuánto encaja un artista con los gustos de la persona, de 0 a 1.
 *
 * Los suyos puntúan por sus favoritos y reproducciones. Los demás, por aparecer en las radios de
 * sus canciones: quien sale en varias a la vez es la mejor apuesta para descubrir algo.
 */
class TasteAffinity private constructor(
    private val direct: Map<String, Float>,
    private val neighbours: Map<String, Neighbour>,
) {
    private data class Neighbour(val seeds: Int, val closestTo: String)

    fun isKnown(rawArtist: String): Boolean = keysOf(rawArtist).any { it in direct }

    fun of(rawArtist: String): Float = keysOf(rawArtist).maxOfOrNull { key ->
        direct[key] ?: neighbours[key]?.let { (0.30f + 0.12f * (it.seeds - 1)).coerceAtMost(0.66f) } ?: 0f
    } ?: 0f

    /** El artista suyo por el que llega esta recomendación, si llegó por ahí. */
    fun closestTo(rawArtist: String): String? = keysOf(rawArtist).firstNotNullOfOrNull { neighbours[it]?.closestTo }

    companion object {
        private const val KNOWN_FROM = 0.3f

        fun keysOf(rawArtist: String): List<String> =
            CatalogAdaptationScorer.extractSplitArtists(rawArtist)
                .map(NaturalLanguageQueryDetector::normalize)
                .filter { it.isNotEmpty() }

        fun from(profile: LocalTasteProfile, radios: List<SeedRadio> = emptyList(), ownArtists: List<String> = emptyList()): TasteAffinity {
            val known = profile.artistScores.filterValues { it > KNOWN_FROM }
            val top = known.values.maxOrNull() ?: 1f
            val direct = HashMap<String, Float>()
            // La raíz evita que un solo artista muy escuchado deje a todos los demás en cero.
            known.forEach { (name, score) ->
                direct.merge(NaturalLanguageQueryDetector.normalize(name), 0.45f + 0.55f * sqrt(score / top), ::maxOf)
            }
            ownArtists.flatMap(::keysOf).forEach { direct.putIfAbsent(it, 0.55f) }

            val neighbours = HashMap<String, Neighbour>()
            radios.forEach { radio ->
                radio.songs.flatMap { keysOf(it.artist) }.distinct().filter { it !in direct }.forEach { key ->
                    val previous = neighbours[key]
                    neighbours[key] = Neighbour((previous?.seeds ?: 0) + 1, previous?.closestTo ?: radio.seedArtist)
                }
            }
            return TasteAffinity(direct, neighbours)
        }

        /**
         * Elige las canciones de las que partir. Es un sorteo con más papeletas para las más queridas:
         * así cada sesión sale distinta sin dejar de sonar a la persona. Una por artista.
         */
        fun pickSeeds(
            tracks: List<TasteTrack>,
            count: Int,
            random: Random,
            skipArtists: Set<String> = emptySet(),
        ): List<TasteTrack> = tracks
            .filter { track -> track.score > 0f && keysOf(track.song.artist).none { it in skipArtists } }
            .map { it to random.nextDouble().pow(1.0 / it.score) }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { keysOf(it.song.artist).firstOrNull() ?: it.song.id }
            .take(count)
    }
}
