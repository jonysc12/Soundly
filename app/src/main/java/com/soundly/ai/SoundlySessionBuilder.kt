package com.soundly.ai

import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.TasteTrack
import com.soundly.data.repository.UserSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Convierte un [SessionArcPlan] en canciones reales.
 *
 * En la nube no busca palabras sueltas: parte de las canciones que más le gustan a la persona, pide
 * la radio de cada una y las cruza con playlists hechas por gente para lo que se pidió. En modo
 * local ordena la biblioteca del teléfono con los mismos criterios.
 */
@Singleton
class SoundlySessionBuilder @Inject constructor(
    private val catalog: SoundlyCatalog,
    private val musicRepository: MusicRepository,
    private val tasteProfileRepository: TasteProfileRepository,
    private val userSettingsRepository: UserSettingsRepository,
) {
    /** Lo propuesto en las últimas sesiones: volver a pedir debe traer cosas distintas. */
    private val recentlySuggested = LinkedHashSet<Long>()

    suspend fun buildSession(
        plan: SessionArcPlan,
        excludedSongIds: Set<Long> = emptySet(),
        seedVideoIdForAutoplay: String? = null,
    ): BuiltAiSession = withContext(Dispatchers.IO) {
        val profile = if (userSettingsRepository.soundlyAiSettingsFlow.value.useTasteProfile) {
            tasteProfileRepository.tasteProfile.value.withLoved(userSettingsRepository.soundlyAiSettingsFlow.value.loved)
        } else {
            LocalTasteProfile()
        }
        val session = if (catalog.isCloudReady) {
            buildOnlineSession(plan, profile, excludedSongIds, seedVideoIdForAutoplay)
                .takeIf { it.tracks.isNotEmpty() }
        } else {
            null
        } ?: buildOfflineSession(plan, profile, excludedSongIds)

        synchronized(recentlySuggested) {
            session.tracks.forEach { recentlySuggested.remove(it.id); recentlySuggested.add(it.id) }
            while (recentlySuggested.size > REMEMBERED_SUGGESTIONS) recentlySuggested.remove(recentlySuggested.first())
        }
        session
    }

    /** Adelanta los "Me gusta" de la cuenta mientras se escribe la petición. */
    suspend fun warmUp() {
        if (catalog.isCloudReady && userSettingsRepository.soundlyAiSettingsFlow.value.useTasteProfile) {
            withContext(Dispatchers.IO) { ownTracks() }
        }
    }

    // ── En la nube ───────────────────────────────────────────────────────────

    private class Taste(
        val own: List<TasteTrack> = emptyList(),
        val radios: List<SeedRadio> = emptyList(),
        val radioTracks: List<CloudSong> = emptyList(),
    )

    private class Requested(val songs: List<CloudSong>, val appearances: Map<String, Int>)

    private suspend fun buildOnlineSession(
        plan: SessionArcPlan,
        profile: LocalTasteProfile,
        excludedSongIds: Set<Long>,
        currentVideoId: String?,
    ): BuiltAiSession = coroutineScope {
        val cloudTracks = java.util.concurrent.ConcurrentHashMap<Long, CloudSong>()
        fun CloudSong.local(): Song = catalog.toLocalSong(this).also { cloudTracks.putIfAbsent(it.id, this) }

        val blocked = async { catalog.artistsOfGenres(plan.excludedGenres) }
        val taste = async { loadTaste(plan, profile, blocked.await()) }
        val current = async { currentVideoId?.let { catalog.radioOf(it) }.orEmpty() }
        val suggested = async {
            plan.suggestedArtists.take(MAX_SUGGESTED_ARTISTS)
                .map { artist -> async { catalog.songsBy(artist).take(4) } }.awaitAll().flatten()
        }
        val requested = plan.phases.map { phase -> async { loadRequested(phase.queries, plan) } }

        val reference = plan.referenceArtists.map { artist -> async { artist to catalog.songsBy(artist) } }.awaitAll()
        val referenceRadios = reference
            .mapNotNull { (_, songs) -> songs.firstOrNull() }
            .map { seed -> async { catalog.radioOf(seed.id) } }
            .awaitAll().flatten()

        val tasteData = taste.await()
        val tasteUnknown = tasteData.own.isEmpty() && tasteData.radios.isEmpty()
        val requestedByPhase = requested.awaitAll()
        val currentRadio = current.await()
        val suggestedSongs = suggested.await()
        val popular = if (tasteUnknown && plan.isTasteOnly && currentRadio.isEmpty()) {
            catalog.trending()
        } else {
            emptyList()
        }

        val affinity = TasteAffinity.from(profile, tasteData.radios, tasteData.own.map { it.song.artist })
        val ownSongs = tasteData.own.map { it.song.local() }
        val radioSongs = tasteData.radios.flatMap { it.songs }
        // Las radios entregan primero lo más afín: el puesto en la lista también es información.
        val radioRank = HashMap<Long, Float>()
        tasteData.radios.forEach { radio ->
            radio.songs.forEachIndexed { index, song ->
                radioRank.merge(song.id, 1f - index / 60f, Float::plus)
            }
        }
        val referenceSongs = reference.flatMap { it.second }.map { it.local() }
        val referenceIds = referenceSongs.mapTo(HashSet()) { it.id }
        val similarSongs = (referenceRadios + currentRadio).map { it.local() }
        val similarIds = similarSongs.mapTo(HashSet()) { it.id }
        val suggestedLocal = suggestedSongs.map { it.local() }
        val suggestedIds = suggestedLocal.mapTo(HashSet()) { it.id }
        val popularSongs = popular.map { it.local() }
        tasteData.radioTracks.forEach { it.local() }

        val requestedSongs = requestedByPhase.map { result -> result.songs.map { it.local() } }
        val requestedIds = requestedSongs.map { songs -> songs.mapTo(HashSet()) { it.id } }
        val hasExplicitRequest = requestedIds.any { it.isNotEmpty() } || referenceIds.isNotEmpty() || similarIds.isNotEmpty()
        val shown = synchronized(recentlySuggested) { recentlySuggested.toSet() }
        val random = Random(System.nanoTime())
        val jitter = HashMap<Long, Float>()

        val (tracks, markers) = SoundlySessionTrackRanker.assemblePhasedTracks(
            plan = plan,
            candidatesByPhase = requestedSongs.map { it + referenceSongs + similarSongs + suggestedLocal + ownSongs + radioSongs + popularSongs },
            profile = profile.copy(hasPersonalData = profile.hasPersonalData || !tasteUnknown),
            vibeLookup = { tasteProfileRepository.getCachedVibe(it) },
            excludedSongIds = excludedSongIds,
            maxPerArtist = maxPerArtist(plan),
            affinity = affinity,
            blockedArtists = blocked.await(),
            isRelevant = { phase, song ->
                when {
                    plan.strictReference -> song.id in referenceIds || matchesReference(song, plan)
                    !hasExplicitRequest -> true
                    else -> song.id in requestedIds[phase] || song.id in referenceIds || song.id in similarIds || song.id in suggestedIds
                }
            },
            bonus = { phase, song ->
                val repeats = cloudTracks[song.id]?.let { requestedByPhase[phase].appearances[it.id] } ?: 0
                // Estar en varias playlists de lo mismo es la mejor prueba de que encaja con lo pedido.
                (repeats - 1).coerceIn(0, 3) * 0.9f +
                    (if (song.id in suggestedIds) 0.8f else 0f) +
                    (radioRank[song.id] ?: 0f).coerceAtMost(2f) * 0.8f +
                    // Un poco de azar para que dos sesiones iguales no salgan idénticas.
                    jitter.getOrPut(song.id) { random.nextFloat() * 1.1f } -
                    (if (song.id in shown) 2.2f else 0f) -
                    // Un vídeo subido por cualquiera suena peor y trae los datos mal puestos.
                    (if (cloudTracks[song.id]?.resultType == ResultType.VIDEO) 1.5f else 0f)
            },
        )

        val reasons = explain(tracks, affinity, ownSongs.mapTo(HashSet()) { it.id })
        val chosen = tracks.mapNotNull { cloudTracks[it.id] }.let { catalog.studioVersions(it) }
        val finalTracks = chosen.map(catalog::toLocalSong)
        catalog.prefetch(finalTracks)
        BuiltAiSession(
            plan = plan,
            tracks = finalTracks,
            phaseMarkers = markers,
            isOfflineSession = false,
            reasons = finalTracks.indices.mapNotNull { i -> reasons[tracks[i].id]?.let { finalTracks[i].id to it } }.toMap(),
            cloudTracks = finalTracks.indices.associate { finalTracks[it].id to chosen[it] },
            tasteUnknown = tasteUnknown,
        )
    }

    private suspend fun loadTaste(
        plan: SessionArcPlan,
        profile: LocalTasteProfile,
        blockedArtists: Set<String>,
    ): Taste = coroutineScope {
        if (!userSettingsRepository.soundlyAiSettingsFlow.value.useTasteProfile) return@coroutineScope Taste()
        val own = ownTracks()
        val skip = blockedArtists + plan.excludedArtists.flatMap(TasteAffinity::keysOf)
        val count = if (plan.isTasteOnly) SEEDS_FOR_TASTE else SEEDS_FOR_CONTEXT
        val picked = TasteAffinity.pickSeeds(own, count, Random(System.nanoTime()), skip).map { it.song }
        // Con seguidos pero sin canciones propias, sus artistas también sirven de punto de partida.
        val seeds = picked.ifEmpty {
            profile.topArtistsRanked.filter { it !in skip }.shuffled().take(count)
                .map { artist -> async { catalog.songsBy(artist).firstOrNull() } }.awaitAll().filterNotNull()
        }
        // Lo que dijo en el chat que le encanta cuenta aunque todavía no lo haya escuchado aquí.
        val told = userSettingsRepository.soundlyAiSettingsFlow.value.loved
            .filterNot { artist -> SmartLocalIntentParser.isDescriptive(artist) || NaturalLanguageQueryDetector.normalize(artist) in skip }
            .shuffled().take(SEEDS_FROM_CHAT)
            .map { artist -> async { catalog.songsBy(artist).firstOrNull() } }.awaitAll().filterNotNull()
        // Un género que le encanta no tiene canción de partida: vale una playlist de ese género.
        val lovedGenre = userSettingsRepository.soundlyAiSettingsFlow.value.loved.filter(SmartLocalIntentParser::isDescriptive)
            .takeIf { plan.isTasteOnly }?.randomOrNull()
        val genreSongs = async {
            lovedGenre?.let { genre -> catalog.searchPlaylists(genre, plan.audioScope).firstOrNull() }
                ?.let { catalog.firstPage(it.id, it.title) }.orEmpty().shuffled().take(40)
        }
        val radios = (told + seeds).distinctBy { it.id }
            .map { seed -> async { seed to catalog.radioOf(catalog.studioVersion(seed).id) } }.awaitAll()
            .filter { (_, songs) -> songs.isNotEmpty() }
        Taste(
            own = own.filter { track -> TasteAffinity.keysOf(track.song.artist).none { it in skip } },
            radios = radios.map { (seed, songs) -> SeedRadio(seed.title, seed.artist, songs.map(catalog::toLocalSong)) } +
                listOfNotNull(lovedGenre?.takeIf { genreSongs.await().isNotEmpty() }?.let { SeedRadio(it, it, genreSongs.await().map(catalog::toLocalSong)) }),
            radioTracks = radios.flatMap { it.second } + genreSongs.await(),
        )
    }

    /** Lo escuchado y guardado en la app más los "Me gusta" de la cuenta, si hay sesión iniciada. */
    private suspend fun ownTracks(): List<TasteTrack> {
        val local = tasteProfileRepository.getTasteTracks()
        val hasAccount = !userSettingsRepository.youtubeCookiesFlow.value.isNullOrBlank()
        val liked = if (hasAccount) catalog.firstPage(LIKED_PLAYLIST_ID, "") else emptyList()
        val byId = LinkedHashMap<String, TasteTrack>()
        local.forEach { byId[it.song.id] = it }
        liked.forEachIndexed { index, song ->
            val score = LIKED_SCORE * (1f - index / (liked.size * 2f))
            val known = byId[song.id]
            if (known == null || known.score < score) byId[song.id] = TasteTrack(song, score)
        }
        return byId.values.sortedByDescending { it.score }.take(MAX_OWN_TRACKS)
    }

    /** Junta las canciones de las playlists que la gente hizo para esas palabras. */
    private suspend fun loadRequested(queries: List<String>, plan: SessionArcPlan): Requested = coroutineScope {
        if (queries.isEmpty()) return@coroutineScope Requested(emptyList(), emptyMap())
        val playlists = queries
            .map { query -> async { catalog.searchPlaylists(query, plan.audioScope).take(PLAYLISTS_PER_QUERY) } }
            .awaitAll().flatten().distinctBy { it.id }
        val lists = playlists.map { playlist -> async { catalog.firstPage(playlist.id, playlist.title) } }.awaitAll()
        val songs = lists.flatten().ifEmpty {
            queries.map { query -> async { catalog.searchSongs(query) } }.awaitAll().flatten()
        }
        Requested(songs.distinctBy { it.id }, lists.flatMap { list -> list.map { it.id }.distinct() }.groupingBy { it }.eachCount())
    }

    /** Con varios artistas pedidos se reparten por igual; con uno solo no hay tope. */
    private fun maxPerArtist(plan: SessionArcPlan): Int = when {
        !plan.strictReference -> maxOf(2, plan.totalPlannedTracks / 8)
        plan.referenceArtists.size > 1 -> (plan.totalPlannedTracks + plan.referenceArtists.size - 1) / plan.referenceArtists.size
        else -> Int.MAX_VALUE
    }

    private fun matchesReference(song: Song, plan: SessionArcPlan): Boolean {
        val keys = TasteAffinity.keysOf(song.artist)
        return plan.referenceArtists.any { NaturalLanguageQueryDetector.normalize(it) in keys }
    }

    private fun explain(tracks: List<Song>, affinity: TasteAffinity, ownIds: Set<Long>): Map<Long, TrackReason> =
        tracks.associate { song ->
            val closest = affinity.closestTo(song.artist)
            song.id to when {
                song.id in ownIds -> TrackReason.FromYourMusic
                affinity.isKnown(song.artist) -> TrackReason.ArtistYouLike
                closest != null -> TrackReason.SimilarTo(closest)
                else -> TrackReason.MatchesRequest
            }
        }

    // ── En el teléfono ───────────────────────────────────────────────────────

    private fun buildOfflineSession(
        plan: SessionArcPlan,
        profile: LocalTasteProfile,
        excludedSongIds: Set<Long>,
    ): BuiltAiSession {
        val songs = musicRepository.libraryCatalogFlow.value.songs
        val affinity = TasteAffinity.from(profile)
        val shown = synchronized(recentlySuggested) { recentlySuggested.toSet() }
        val bestSong = profile.songScores.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
        val jitter = HashMap<Long, Float>()
        val requestWords = plan.phases.map { phase ->
            phase.queries.flatMap { NaturalLanguageQueryDetector.normalize(it).split(' ') }.filter { it.length >= 4 }.toSet()
        }

        val (tracks, markers) = SoundlySessionTrackRanker.assemblePhasedTracks(
            plan = plan,
            candidatesByPhase = plan.phases.map { songs },
            profile = profile,
            vibeLookup = { tasteProfileRepository.getCachedVibe(it) },
            excludedSongIds = excludedSongIds,
            maxPerArtist = maxPerArtist(plan),
            affinity = affinity,
            isRelevant = { _, song -> !plan.strictReference || matchesReference(song, plan) },
            bonus = { phase, song ->
                val text = NaturalLanguageQueryDetector.normalize("${song.title} ${song.artist} ${song.album}")
                requestWords[phase].count { text.contains(it) } * 1.1f +
                    ((profile.songScores[song.id] ?: 0f) / bestSong).coerceIn(0f, 1f) * 1.2f +
                    jitter.getOrPut(song.id) { Random.nextFloat() * 1.1f } -
                    (if (song.id in shown) 1.4f else 0f)
            },
        )
        return BuiltAiSession(
            plan = plan,
            tracks = tracks,
            phaseMarkers = markers,
            isOfflineSession = true,
            reasons = tracks.associate { song ->
                song.id to when {
                    (profile.songScores[song.id] ?: 0f) > 0.5f -> TrackReason.FromYourMusic
                    affinity.isKnown(song.artist) -> TrackReason.ArtistYouLike
                    else -> TrackReason.MatchesRequest
                }
            },
            tasteUnknown = !profile.hasPersonalData,
        )
    }

    private companion object {
        const val REMEMBERED_SUGGESTIONS = 90
        const val SEEDS_FOR_TASTE = 5
        const val SEEDS_FOR_CONTEXT = 3
        const val SEEDS_FROM_CHAT = 2
        const val MAX_SUGGESTED_ARTISTS = 4
        const val PLAYLISTS_PER_QUERY = 2
        const val MAX_OWN_TRACKS = 120
        const val LIKED_PLAYLIST_ID = "VLLM"
        const val LIKED_SCORE = 3f
    }
}
