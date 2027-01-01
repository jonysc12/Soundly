package com.soundly.ai

import com.soundly.data.model.Song
import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.TrackVibeFeatures
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Clasificador y filtro puro para pistas de sesiones de Elise (100 % testeable en JVM).
 *
 * Aplica los filtros negativos (artistas, palabras, pistas suprimidas y lo que no es una canción),
 * quita repetidas, reparte lo conocido y lo nuevo según el equilibrio elegido y ordena cada fase.
 */
object SoundlySessionTrackRanker {

    private val vocalClueWords = setOf("karaoke", "acapella", "a cappella", "podcast", "interview", "entrevista", "audiobook")
    private val instrumentalBonusWords = setOf("instrumental", "lofi", "lo-fi", "piano", "ambient", "orchestral", "score", "soundtrack", "acoustic", "beats", "synthwave")
    private val titleExtras = Regex(
        """\s*[(\[][^)\]]*[)\]]|\s+-\s+(?:\d{4}\s+)?(?:remaster|live|en vivo|en directo|radio edit|single version|versi[oó]n).*$""",
        RegexOption.IGNORE_CASE,
    )
    private val voiceKeywords = setOf("letra", "letras", "voz", "voces", "vocals", "lyrics")

    fun matchesExclusions(
        song: Song,
        plan: SessionArcPlan,
        suppressedSongIds: Set<Long> = emptySet(),
        excludedSongIds: Set<Long> = emptySet(),
        blockedArtists: Set<String> = emptySet(),
        trustedArtists: Set<String> = emptySet(),
    ): Boolean {
        if (song.id in suppressedSongIds || song.id in excludedSongIds) return true
        val titleNorm = NaturalLanguageQueryDetector.normalize(song.title)
        val artistNorm = NaturalLanguageQueryDetector.normalize(song.artist)
        val albumNorm = NaturalLanguageQueryDetector.normalize(song.album)
        val combined = "$titleNorm $artistNorm $albumNorm"

        for (rawArtist in plan.excludedArtists) {
            val ex = NaturalLanguageQueryDetector.normalize(rawArtist)
            if (ex.length >= 2 && (artistNorm.contains(ex) || titleNorm.contains(ex))) return true
        }
        for (rawKeyword in plan.excludedKeywords) {
            val ex = NaturalLanguageQueryDetector.normalize(rawKeyword)
            if (ex.length < 2 || ex in voiceKeywords) continue
            if (combined.contains(ex)) return true
        }
        if (blockedArtists.isNotEmpty() && TasteAffinity.keysOf(song.artist).any { it in blockedArtists }) return true
        if (plan.instrumentalOnly && vocalClueWords.any { combined.contains(it) }) return true
        return FunctionalAudioFilter.isUnwanted(
            song = song,
            scope = plan.audioScope,
            normalizedPrompt = NaturalLanguageQueryDetector.normalize(plan.originalPrompt),
            trustedArtists = trustedArtists,
        )
    }

    fun dedupKey(song: Song): String {
        val t = NaturalLanguageQueryDetector.normalize(
            song.title.replace(titleExtras, ""),
        ).ifEmpty { NaturalLanguageQueryDetector.normalize(song.title) }
        val a = TasteAffinity.keysOf(song.artist).firstOrNull() ?: NaturalLanguageQueryDetector.normalize(song.artist)
        return "$t::$a"
    }

    fun scoreCandidateForPhase(
        song: Song,
        phase: SessionPhase,
        plan: SessionArcPlan,
        affinity: TasteAffinity,
        vibe: TrackVibeFeatures?,
    ): Float {
        // Sin análisis de la pista, el ambiente solo se adivina por el título: que apenas cuente.
        val moodWeight = if (vibe != null) 2.0f else 0.3f
        var score = CatalogAdaptationScorer.scoreMoodMatch(vibe, song.title, phase.mood) * moodWeight

        if (vibe != null) {
            score += (1f - abs(vibe.energy - phase.targetEnergy)).coerceIn(0f, 1f) * 3.0f
            val bpm = vibe.bpm
            if (bpm != null && phase.minBpm != null && phase.maxBpm != null) {
                val midBpm = (phase.minBpm + phase.maxBpm) * 0.5f
                val dist = abs(bpm - midBpm)
                score += (1f - (dist / 45f)).coerceIn(-0.4f, 1f) * 1.8f
            }
        }

        val normTitle = NaturalLanguageQueryDetector.normalize(song.title)
        val normArtist = NaturalLanguageQueryDetector.normalize(song.artist)

        if (plan.instrumentalOnly && instrumentalBonusWords.any { normTitle.contains(it) || normArtist.contains(it) }) {
            score += 2.2f
        }
        if (plan.referenceArtists.any { ref -> normArtist.contains(NaturalLanguageQueryDetector.normalize(ref)) }) {
            score += if (plan.strictReference) 6f else 1.6f
        }
        score += affinity.of(song.artist) * 2.4f

        if (song.duration in 90_000L..420_000L) score += 0.5f
        return score
    }

    /**
     * Selecciona y ordena pistas por fase garantizando variedad de artistas,
     * respeto de exclusiones y flujo de energía coherente con la curva.
     *
     * [isRelevant] dice si la pista responde a lo pedido; el resto solo se usa si faltan canciones.
     * [bonus] suma lo que sabe quien reunió las candidatas (de dónde salió cada una).
     */
    fun assemblePhasedTracks(
        plan: SessionArcPlan,
        candidatesByPhase: List<List<Song>>,
        profile: LocalTasteProfile,
        vibeLookup: (Song) -> TrackVibeFeatures? = { null },
        excludedSongIds: Set<Long> = emptySet(),
        maxPerArtist: Int = 2,
        affinity: TasteAffinity = TasteAffinity.from(profile),
        blockedArtists: Set<String> = emptySet(),
        isRelevant: (phase: Int, Song) -> Boolean = { _, _ -> true },
        bonus: (phase: Int, Song) -> Float = { _, _ -> 0f },
    ): Pair<List<Song>, List<SessionPhaseMarker>> {
        val usedKeys = HashSet<String>()
        val usedIds = HashSet<Long>(excludedSongIds)
        val artistCounts = HashMap<String, Int>()
        val result = ArrayList<Song>()
        val markers = ArrayList<SessionPhaseMarker>()
        val trusted = profile.favoriteArtistNames

        plan.phases.forEachIndexed { phaseIdx, phase ->
            val scored = candidatesByPhase.getOrElse(phaseIdx) { emptyList() }
                .filter { song ->
                    song.id !in usedIds &&
                        !matchesExclusions(song, plan, profile.suppressedSongIds, excludedSongIds, blockedArtists, trusted)
                }
                .distinctBy { it.id }
                .map { song -> song to scoreCandidateForPhase(song, phase, plan, affinity, vibeLookup(song)) + bonus(phaseIdx, song) }
                .sortedByDescending { it.second }
                .map { it.first }
            val (relevant, others) = scored.partition { isRelevant(phaseIdx, it) }

            fun take(from: List<Song>, limit: Int, into: MutableList<Song>, enforceArtistCap: Boolean = true) {
                for (song in from) {
                    if (into.size >= limit) break
                    val key = dedupKey(song)
                    if (key in usedKeys || song.id in usedIds) continue
                    val artistKey = TasteAffinity.keysOf(song.artist).firstOrNull().orEmpty()
                    if (enforceArtistCap && artistKey.isNotEmpty() && (artistCounts[artistKey] ?: 0) >= maxPerArtist) continue
                    usedKeys += key
                    usedIds += song.id
                    if (artistKey.isNotEmpty()) artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
                    into += song
                }
            }

            val familiar = ArrayList<Song>()
            val fresh = ArrayList<Song>()
            if (profile.hasPersonalData && !plan.strictReference) {
                val goal = ((1f - plan.discoveryRatio) * phase.trackCount).roundToInt()
                val (known, unknown) = relevant.partition { affinity.isKnown(it.artist) }
                take(known, goal, familiar)
                take(unknown, phase.trackCount - familiar.size, fresh)
            }
            val picked = interleave(familiar, fresh).toMutableList()
            take(relevant, phase.trackCount, picked)
            // Antes repetir artista que colar algo que no se pidió; y con pocas, mejor pocas y buenas.
            if (picked.size < phase.trackCount) take(relevant, phase.trackCount, picked, enforceArtistCap = false)
            if (picked.size < minOf(phase.trackCount, FEWEST_TRACKS)) take(others, minOf(phase.trackCount, FEWEST_TRACKS), picked)

            val ordered = when (plan.curve) {
                EnergyCurveKind.BUILD_UP -> picked.sortedBy { vibeLookup(it)?.energy ?: phase.targetEnergy }
                EnergyCurveKind.WIND_DOWN -> picked.sortedByDescending { vibeLookup(it)?.energy ?: phase.targetEnergy }
                else -> separateArtists(picked)
            }
            if (ordered.isNotEmpty()) {
                markers += SessionPhaseMarker(name = phase.name, startIndex = result.size, targetEnergy = phase.targetEnergy)
                result += ordered
            }
        }
        return result to markers
    }

    /** Reparte lo nuevo entre lo conocido en vez de dejarlo todo al final. */
    internal fun <T> interleave(first: List<T>, second: List<T>): List<T> {
        if (first.isEmpty() || second.isEmpty()) return first + second
        val merged = ArrayList<T>(first.size + second.size)
        var i = 0
        var j = 0
        while (i < first.size || j < second.size) {
            val firstIsBehind = i * second.size <= j * first.size
            if (i < first.size && (firstIsBehind || j >= second.size)) merged += first[i++] else merged += second[j++]
        }
        return merged
    }

    /**
     * Evita dos canciones seguidas del mismo artista sin alterar el orden más de lo necesario: solo
     * adelanta a quien, de esperar más, acabaría repitiéndose al final.
     */
    internal fun separateArtists(songs: List<Song>): List<Song> {
        val pending = songs.toMutableList()
        val ordered = ArrayList<Song>(songs.size)
        var last: String? = null
        fun artistOf(song: Song) = TasteAffinity.keysOf(song.artist).firstOrNull()
        while (pending.isNotEmpty()) {
            val urgent = pending.groupingBy(::artistOf).eachCount().maxBy { it.value }
                .takeIf { it.key != last && it.value * 2 > pending.size }?.key
            val index = if (urgent != null) {
                pending.indexOfFirst { artistOf(it) == urgent }
            } else {
                pending.indexOfFirst { artistOf(it) != last }.coerceAtLeast(0)
            }
            val next = pending.removeAt(index)
            last = artistOf(next)
            ordered += next
        }
        return ordered
    }

    private const val FEWEST_TRACKS = 8
}
