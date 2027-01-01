package com.soundly.data.repository

import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import kotlin.math.abs

/** Características acústicas resumidas de una pista (compatibles con la caché de Crossmix). */
data class TrackVibeFeatures(
    val bpm: Float? = null,
    val energy: Float = 0.5f,
    val danceability: Float = 0.5f,
    val brightness: Float = 0.5f,
    val bassWeight: Float = 0.5f,
    val minor: Boolean = false,
)

enum class MoodFilterKind {
    ALL, RELAX, SLEEP, ENERGIZE, SAD, ROMANCE, FEEL_GOOD, WORKOUT, PARTY, COMMUTE, FOCUS
}

/** Perfil de gustos construido 100 % en local a partir de reproducciones, likes, suscripciones y saltos. */
data class LocalTasteProfile(
    val artistScores: Map<String, Float> = emptyMap(),
    val songScores: Map<Long, Float> = emptyMap(),
    val suppressedSongIds: Set<Long> = emptySet(),
    val favoriteArtistNames: Set<String> = emptySet(),
    val topArtistsRanked: List<String> = emptyList(),
    val targetVibe: TrackVibeFeatures? = null,
    val hasPersonalData: Boolean = false,
)

/** Canción online con señales de gusto a favor; [score] crece con favoritos y reproducciones. */
data class TasteTrack(
    val song: CloudSong,
    val score: Float,
)

/**
 * Motor puro de puntuación y adaptación del catálogo para modo Guest (nube sin cuenta)
 * y modo Offline (biblioteca local).
 */
object CatalogAdaptationScorer {

    private const val PARAM_RELAX = "ggM8SgQIBxADSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_SLEEP = "ggM8SgQIBxABSgQIBRADSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_ENERGIZE = "ggM8SgQIBxABSgQIBRABSgQICRADSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_SAD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChADSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_ROMANCE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRADSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_FEEL_GOOD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBADSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_WORKOUT = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBADSgQIDhABSgQIAxABSgQIBhAB"
    private const val PARAM_PARTY = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhADSgQIAxABSgQIBhAB"
    private const val PARAM_COMMUTE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxADSgQIBhAB"
    private const val PARAM_FOCUS = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAD"

    fun moodFromHomeParams(params: String?): MoodFilterKind = when (params) {
        null, "" -> MoodFilterKind.ALL
        PARAM_RELAX -> MoodFilterKind.RELAX
        PARAM_SLEEP -> MoodFilterKind.SLEEP
        PARAM_ENERGIZE -> MoodFilterKind.ENERGIZE
        PARAM_SAD -> MoodFilterKind.SAD
        PARAM_ROMANCE -> MoodFilterKind.ROMANCE
        PARAM_FEEL_GOOD -> MoodFilterKind.FEEL_GOOD
        PARAM_WORKOUT -> MoodFilterKind.WORKOUT
        PARAM_PARTY -> MoodFilterKind.PARTY
        PARAM_COMMUTE -> MoodFilterKind.COMMUTE
        PARAM_FOCUS -> MoodFilterKind.FOCUS
        else -> MoodFilterKind.ALL
    }

    private val artistSplitRegex = Regex("""[,&;]|\b(?:feat|ft)(?:\.|\b)""", RegexOption.IGNORE_CASE)

    fun normalizeArtist(name: String): String = name.trim().lowercase()

    fun extractSplitArtists(rawArtist: String): List<String> =
        rawArtist.split(artistSplitRegex)
            .asSequence()
            .map { normalizeArtist(it) }
            .filter { it.isNotBlank() }
            .toList()

    fun vibeSimilarity(a: TrackVibeFeatures, b: TrackVibeFeatures): Float {
        val diff = abs(a.energy - b.energy) * 1.2f +
            abs(a.danceability - b.danceability) * 1.1f +
            abs(a.brightness - b.brightness) * 0.8f +
            abs(a.bassWeight - b.bassWeight) * 0.7f +
            (if (a.minor == b.minor) 0f else 0.25f) +
            if (a.bpm != null && b.bpm != null) (abs(a.bpm - b.bpm) / 60f).coerceAtMost(0.5f) else 0f
        return (1f - diff / 4.55f).coerceIn(0f, 1f)
    }

    fun scoreMoodMatch(
        vibe: TrackVibeFeatures?,
        title: String,
        mood: MoodFilterKind,
    ): Float {
        if (mood == MoodFilterKind.ALL) return 0f
        if (vibe != null) {
            val bpm = vibe.bpm ?: 110f
            return when (mood) {
                MoodFilterKind.RELAX -> ((1f - vibe.energy) * 1.6f + (1f - vibe.brightness) * 0.8f + if (bpm < 105f) 0.5f else 0f)
                MoodFilterKind.SLEEP -> ((1f - vibe.energy) * 2.0f + (1f - vibe.danceability) * 1.0f + (1f - vibe.brightness) * 1.0f)
                MoodFilterKind.ENERGIZE -> (vibe.energy * 1.7f + vibe.brightness * 0.9f + if (bpm >= 115f) 0.6f else 0f)
                MoodFilterKind.SAD -> ((if (vibe.minor) 1.2f else 0f) + (1f - vibe.brightness) * 1.0f + (1f - vibe.energy) * 0.8f)
                MoodFilterKind.ROMANCE -> ((if (!vibe.minor) 0.7f else 0.2f) + (1f - abs(vibe.energy - 0.48f)) * 1.2f + vibe.brightness * 0.6f)
                MoodFilterKind.FEEL_GOOD -> ((if (!vibe.minor) 1.1f else 0f) + vibe.danceability * 1.1f + vibe.brightness * 0.8f)
                MoodFilterKind.WORKOUT -> (vibe.energy * 1.8f + vibe.danceability * 1.0f + vibe.bassWeight * 0.8f + if (bpm >= 122f) 0.7f else 0f)
                MoodFilterKind.PARTY -> (vibe.danceability * 1.8f + vibe.energy * 1.2f + vibe.bassWeight * 1.0f)
                MoodFilterKind.COMMUTE -> (vibe.danceability * 1.0f + (1f - abs(vibe.energy - 0.62f)) * 1.2f)
                MoodFilterKind.FOCUS -> ((1f - abs(vibe.energy - 0.4f)) * 1.1f + (1f - vibe.bassWeight) * 0.8f + if (bpm in 75f..118f) 0.5f else 0f)
                MoodFilterKind.ALL -> 0f
            }
        }
        val lower = title.lowercase()
        val keywords = when (mood) {
            MoodFilterKind.RELAX -> listOf("acoustic", "acústic", "chill", "lo-fi", "lofi", "ambient")
            MoodFilterKind.SLEEP -> listOf("sleep", "dormir", "nocturne", "lullaby", "rain", "piano")
            MoodFilterKind.ENERGIZE, MoodFilterKind.WORKOUT -> listOf("remix", "mix", "power", "run", "gym", "beast")
            MoodFilterKind.SAD -> listOf("sad", "triste", "cry", "alone", "miss", "tears")
            MoodFilterKind.ROMANCE -> listOf("love", "amor", "heart", "corazón", "kiss", "beso")
            MoodFilterKind.FEEL_GOOD -> listOf("happy", "sun", "summer", "verano", "good", "smile")
            MoodFilterKind.PARTY -> listOf("party", "fiesta", "club", "dance", "baila", "perreo")
            MoodFilterKind.COMMUTE -> listOf("drive", "night", "road", "highway", "viaje")
            MoodFilterKind.FOCUS -> listOf("instrumental", "study", "focus", "theme", "score")
            MoodFilterKind.ALL -> emptyList()
        }
        return if (keywords.any { lower.contains(it) }) 1.2f else 0f
    }

    /** Puntúa una canción local combinando afinidad por artista, likes, señales y estado de ánimo. */
    fun scoreLocalSong(
        song: Song,
        profile: LocalTasteProfile,
        recentIds: Set<Long>,
        vibe: TrackVibeFeatures? = null,
        mood: MoodFilterKind = MoodFilterKind.ALL,
    ): Float {
        if (song.id in profile.suppressedSongIds) return -10f
        val artists = extractSplitArtists(song.artist)
        val artistAffinity = artists.maxOfOrNull { profile.artistScores[it] ?: 0f } ?: 0f
        val favoriteArtistBonus = if (artists.any { it in profile.favoriteArtistNames }) 2.5f else 0f
        val directSongSignal = (profile.songScores[song.id] ?: 0f).coerceIn(-3f, 4f)
        val noveltyBonus = if (song.id !in recentIds) 1.0f else -1.2f
        val vibeBonus = if (profile.targetVibe != null && vibe != null) {
            vibeSimilarity(profile.targetVibe, vibe) * 2.5f
        } else 0f
        val moodBonus = scoreMoodMatch(vibe, song.title, mood) * 2.2f
        return artistAffinity * 1.4f + favoriteArtistBonus + directSongSignal + noveltyBonus + vibeBonus + moodBonus
    }

    /** Selecciona recomendaciones locales adaptadas manteniendo variedad de artistas. */
    fun selectAdaptiveLocalRecommendations(
        allSongs: List<Song>,
        profile: LocalTasteProfile,
        recentIds: Set<Long>,
        vibeLookup: (Song) -> TrackVibeFeatures? = { null },
        mood: MoodFilterKind = MoodFilterKind.ALL,
        limit: Int = 12,
        maxPerArtist: Int = 2,
    ): List<Song> {
        if (allSongs.isEmpty()) return emptyList()
        val scored = allSongs.asSequence()
            .filterNot { it.id in profile.suppressedSongIds }
            .map { song ->
                val score = scoreLocalSong(
                    song = song,
                    profile = profile,
                    recentIds = recentIds,
                    vibe = vibeLookup(song),
                    mood = mood,
                )
                song to score
            }
            .sortedByDescending { it.second }
            .toList()

        val selected = mutableListOf<Song>()
        val selectedIds = HashSet<Long>(limit)
        val artistCounts = HashMap<String, Int>()

        for ((song, _) in scored) {
            if (selected.size >= limit) break
            val key = normalizeArtist(song.artist).ifBlank { song.id.toString() }
            if ((artistCounts[key] ?: 0) >= maxPerArtist) continue
            selected += song
            selectedIds += song.id
            artistCounts[key] = (artistCounts[key] ?: 0) + 1
        }
        if (selected.size < limit) {
            for ((song, _) in scored) {
                if (selected.size >= limit) break
                if (selectedIds.add(song.id)) selected += song
            }
        }
        return selected
    }

    /** Puntúa un ítem remoto de Soundly Cloud frente al perfil local del usuario Guest. */
    fun scoreCloudItemAffinity(
        item: CloudHomeItem,
        profile: LocalTasteProfile,
    ): Float {
        if (!profile.hasPersonalData) return 0f
        val hashedId = item.id.hashCode().toLong()
        if (hashedId in profile.suppressedSongIds) return -10f
        val subtitleLower = item.subtitle.lowercase()
        val titleLower = item.title.lowercase()
        var best = profile.songScores[hashedId] ?: 0f
        for ((artist, score) in profile.artistScores) {
            if (artist.length >= 2 && (subtitleLower.contains(artist) || titleLower.contains(artist))) {
                best = maxOf(best, score)
            }
        }
        if (profile.favoriteArtistNames.any { it.length >= 2 && (subtitleLower.contains(it) || titleLower.contains(it)) }) {
            best += 2.0f
        }
        return best
    }

    /** Reordena estanterías e ítems en modo Guest según afinidad con los gustos locales. */
    fun adaptGuestCloudSections(
        sections: List<CloudHomeSection>,
        profile: LocalTasteProfile,
    ): List<CloudHomeSection> {
        if (sections.isEmpty() || !profile.hasPersonalData) return sections
        return sections.mapIndexed { idx, section ->
            val filtered = section.items
                .filterNot { it.id.hashCode().toLong() in profile.suppressedSongIds }
                .ifEmpty { section.items }
            val avgAffinity = if (filtered.isNotEmpty()) {
                filtered.take(8).map { scoreCloudItemAffinity(it, profile) }.average().toFloat()
            } else 0f
            val sortedItems = if (section.pageName == "TASTE" || section.pageName == "GUEST_LOCAL") {
                filtered
            } else {
                filtered.sortedByDescending { scoreCloudItemAffinity(it, profile) }
            }
            Triple(section.copy(items = sortedItems), avgAffinity, idx)
        }.sortedWith(
            compareByDescending<Triple<CloudHomeSection, Float, Int>> {
                it.first.pageName == "GUEST_LOCAL" || it.first.pageName == "TASTE" || it.second > 0.5f
            }.thenByDescending { it.second }
                .thenBy { it.third }
        ).map { it.first }
    }
}
