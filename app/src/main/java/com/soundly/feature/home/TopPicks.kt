package com.soundly.feature.home

import androidx.compose.runtime.Immutable
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.ArtistDetailUiState
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.ResultType
import com.soundly.cloud.SearchCategory
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.repository.LocalTasteProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.random.Random

/**
 * Las tarjetas del carrusel "Lo mejor para ti" (Top Picks for You),
 * adaptadas a los gustos reales del usuario logueado y con rotación en cada refresh.
 */
enum class TopPickKind {
    /** Lanzamiento reciente (sencillo o álbum) de uno de los artistas que sigue o escucha el usuario. */
    LATEST_RELEASE,

    /** Álbum o EP recomendado según el feed de la cuenta, artistas suscritos o similares. */
    RECOMMENDED_ALBUM,

    /** Mix personalizado real de la cuenta de YouTube Music (Mi Mix 1..7, Supermix, Repetición, Favoritos olvidados…). */
    PERSONAL_MIX,

    /** Emisora personal del usuario (Supermix o radio personalizada desde sus favoritos). */
    PERSONAL_STATION,

    /** Emisora de estado de ánimo acorde a la hora del día (rotativa). */
    MOOD,

    /** Artista favorito y artistas similares en collage circular. */
    ARTIST_AND_SIMILAR,

    /** Artista destacado o descubrimiento afín a pantalla completa con sus esenciales. */
    FEATURED_ARTIST,

    /** Mix de nuevos lanzamientos de YouTube Music. */
    NEW_RELEASE_MIX,

    /** Emisora de descubrimiento (Discover Mix o similares nuevos). */
    DISCOVERY_STATION,
}

/**
 * Estados de ánimo y actividades mapeados a las categorías estables de YouTube Music
 * (`FEmusic_moods_and_genres_category`).
 */
enum class TopPickMood(val params: String, val shelfWords: List<String> = emptyList()) {
    ENERGY(ENERGIZE),
    RELAX(CHILL_CATEGORY, listOf("unwind", "peaceful", "relaxing", "laidback", "relaj")),
    FEELING_BLUE(SAD, listOf("sad", "melanchol", "lonely", "trist")),
    FEEL_GOOD(FEEL_GOOD_CATEGORY),
    FOCUS(FOCUS_CATEGORY),
    HEARTBREAK(SAD, listOf("heartbreak", "breakup", "break-up", "broken", "heartache", "desamor")),
    LOVE(ROMANCE),

    AFTER_HOURS(CHILL_CATEGORY, listOf("deep grooves", "electronic", "jazz", "r&b")),
    ALONE_TIME(CHILL_CATEGORY, listOf("mellow", "acoustic", "laidback")),
    CHILL(CHILL_CATEGORY, listOf("chill", "chilled")),
    COMMUTING(COMMUTE),
    EATING_COOKING(CHILL_CATEGORY, listOf("coffee", "soul", "jazz", "r&b")),
    EVENING(CHILL_CATEGORY, listOf("unwind", "acoustic", "laidback", "jazz")),
    FITNESS(WORKOUT, listOf("gym", "cardio", "essentials")),
    GAMING(GAMING_CATEGORY),
    HOME(CHILL_CATEGORY, listOf("coffee shop", "chill pop", "laidback")),
    MORNING(FEEL_GOOD_CATEGORY, listOf("happy", "confident", "pop")),
    MOTIVATION(ENERGIZE, listOf("motivation", "power", "beast")),
    OUTDOORS(WORKOUT, listOf("outdoor", "running")),
    PARTY(PARTY_CATEGORY),
    SLEEP(SLEEP_CATEGORY),
    SOCIAL(PARTY_CATEGORY, listOf("party today", "chill party", "throwback")),
    SPORTS(ENERGIZE, listOf("beast", "power", "hip-hop")),
    SUMMERTIME(FEEL_GOOD_CATEGORY, listOf("dance", "kicking back", "feel-good pop")),
    HOLIDAY(FEEL_GOOD_CATEGORY, listOf("throwback", "happy")),
    WEEKEND(PARTY_CATEGORY, listOf("party today", "dance")),
    WELLBEING(CHILL_CATEGORY, listOf("mindfulness", "meditation", "yoga")),
    WORK(FOCUS_CATEGORY, listOf("flow", "instrumental", "reading"));

    val isCoreMood: Boolean get() = ordinal <= LOVE.ordinal

    companion object {
        const val CATEGORY_BROWSE_ID = "FEmusic_moods_and_genres_category"
    }
}

private const val CHILL_CATEGORY = "ggMPOg1uX1JOQWZFeDByc2Jm"
private const val COMMUTE = "ggMPOg1uX044Z2o5WERLckpU"
private const val ENERGIZE = "ggMPOg1uX2lRZUZiMnNrQnJW"
private const val FEEL_GOOD_CATEGORY = "ggMPOg1uXzZQbDB5eThLRTQ3"
private const val FOCUS_CATEGORY = "ggMPOg1uX0NvNGNhWThMYWRh"
private const val GAMING_CATEGORY = "ggMPOg1uX3NmUVV4Vzl3WGQ0"
private const val PARTY_CATEGORY = "ggMPOg1uX0pmQ0s2V0JRclZs"
private const val ROMANCE = "ggMPOg1uX0FzQ2FhZWtUY211"
private const val SAD = "ggMPOg1uX0JLQ0gySWZKZVY1"
private const val SLEEP_CATEGORY = "ggMPOg1uX1MxaFQ3Z0JMZkN4"
private const val WORKOUT = "ggMPOg1uX09LWkhnTjRGRUJh"

@Immutable
data class TopPick(
    val id: String,
    val kind: TopPickKind,
    val title: String = "",
    val subtitle: String = "",
    val artistName: String? = null,
    val artistBrowseId: String? = null,
    val reasonArtist: String? = null,
    val images: List<String> = emptyList(),
    val browseId: String? = null,
    val playlistId: String? = null,
    val seedVideoId: String? = null,
    val mood: TopPickMood? = null,
    val relatedArtistNames: List<String> = emptyList(),
)

/**
 * Construye y resuelve las tarjetas de "Lo mejor para ti" (Top Picks for You)
 * sobre [CloudRepository], artistas suscritos, historial, canciones que gustan,
 * mixes de cuenta y [LocalTasteProfile], rotando contenido distinto en cada refresh.
 */
object TopPicksEngine {

    private const val CACHE_VERSION = 2
    private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")
    private val METADATA_SPLIT_REGEX = Regex("""\s*[•·]\s*""")
    private val NON_ARTIST_EXACT = setOf(
        "single", "sencillo", "album", "álbum", "ep", "playlist", "lista",
        "mix", "song", "canción", "cancion", "video", "vídeo", "podcast",
        "unknown", "desconocido", "youtube music", "various artists", "artistas varios",
        "artista", "artist", "live", "directo", "explicit",
    )
    private val METADATA_FRAGMENT_REGEX = Regex(
        """(?i)(\b\d+[.,]?\d*\s*[kmb]?\s*(views|vistas|plays|reproducciones|subscribers|suscriptores|songs|canciones|tracks|temas|listeners|oyentes)\b|^\d+\s*(songs|canciones|tracks|temas)$|^(19|20)\d{2}$)"""
    )
    private val REASON_PREFIXES = listOf(
        "porque escuchaste a ",
        "porque escuchaste ",
        "porque escuchas a ",
        "because you listened to ",
        "similares a ",
        "similar to ",
        "más de ",
        "mas de ",
        "more from ",
        "para fans de ",
        "for fans of ",
    )

    internal data class ArtistCandidate(
        val name: String,
        val channelId: String?,
        val thumbnailUrl: String?,
        val tier: Int, // 0 = suscrito/reciente/liked, 1 = perfil/biblioteca, 2 = feed
    )

    internal data class AlbumCandidate(
        val id: String,
        val title: String,
        val subtitle: String,
        val artistName: String,
        val artistId: String?,
        val reasonArtist: String?,
        val thumbnailUrl: String,
        val year: Int,
        val isSingle: Boolean,
        val priority: Int,
    )

    internal data class MixCandidate(
        val id: String,
        val title: String,
        val subtitle: String,
        val thumbnailUrl: String,
        val isNewReleaseMix: Boolean,
        val isDiscoverMix: Boolean,
        val isSupermix: Boolean,
    )

    /** Slot horario YYYY-MM-DDTHH para mantener estable el carrusel mientras el usuario no refresca. */
    fun currentHourSlot(now: LocalDateTime = LocalDateTime.now()): String =
        "${now.toLocalDate()}T%02d".format(now.hour)

    /**
     * Selecciona un mood acorde a la franja horaria evitando repetir los [excludedPickIds].
     * Si [rng] se pasa (refresh manual), rota de forma diferente en cada actualización.
     */
    fun moodForTime(
        now: LocalDateTime = LocalDateTime.now(),
        excludedPickIds: Set<String> = emptySet(),
        rng: Random? = null,
    ): TopPickMood {
        val primaryPool = when (now.hour) {
            in 5..10 -> listOf(TopPickMood.MORNING, TopPickMood.FEEL_GOOD, TopPickMood.ENERGY, TopPickMood.MOTIVATION, TopPickMood.COMMUTING)
            in 11..15 -> listOf(TopPickMood.FEEL_GOOD, TopPickMood.FOCUS, TopPickMood.WORK, TopPickMood.ENERGY, TopPickMood.SUMMERTIME)
            in 16..19 -> listOf(TopPickMood.FEEL_GOOD, TopPickMood.ENERGY, TopPickMood.COMMUTING, TopPickMood.FITNESS, TopPickMood.CHILL)
            in 20..22 -> listOf(TopPickMood.CHILL, TopPickMood.EVENING, TopPickMood.RELAX, TopPickMood.LOVE, TopPickMood.EATING_COOKING)
            else -> listOf(TopPickMood.AFTER_HOURS, TopPickMood.CHILL, TopPickMood.SLEEP, TopPickMood.ALONE_TIME, TopPickMood.RELAX)
        }
        val freshPrimary = primaryPool.filter { "mood:${it.name}" !in excludedPickIds }
        val pool = when {
            freshPrimary.isNotEmpty() -> freshPrimary
            else -> TopPickMood.entries.filter { "mood:${it.name}" !in excludedPickIds }.ifEmpty { primaryPool }
        }
        if (rng != null) {
            return pool[rng.nextInt(pool.size)]
        }
        val daySeed = now.dayOfYear * 31 + now.hour
        return pool[abs(daySeed) % pool.size]
    }

    /**
     * Extrae el nombre limpio del artista desde subtítulos tipo `"Sencillo • Kenia Os • 2026"`
     * o `"Gracie Abrams • 14M reproducciones"`.
     */
    fun extractArtistName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val segments = raw.split(METADATA_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val chosen = segments.firstOrNull { seg ->
            val lower = seg.lowercase()
            lower !in NON_ARTIST_EXACT && !METADATA_FRAGMENT_REGEX.containsMatchIn(seg)
        } ?: return ""
        val clean = chosen
            .substringBefore(",")
            .substringBefore(" & ")
            .substringBefore(" feat.")
            .substringBefore(" ft.")
            .substringBefore(" x ")
            .trim()
        val lower = clean.lowercase()
        return if (clean.length < 2 || lower in NON_ARTIST_EXACT || METADATA_FRAGMENT_REGEX.containsMatchIn(clean)) {
            ""
        } else {
            clean
        }
    }

    /**
     * Ordena una lista poniendo primero los elementos no vistos ([excludedKeys]),
     * barajándolos con [rng] para garantizar rotación distinta en cada refresh.
     */
    fun <T> prioritizeFresh(
        items: List<T>,
        keySelector: (T) -> String,
        excludedKeys: Set<String>,
        rng: Random,
    ): List<T> {
        if (items.size <= 1) return items
        val (fresh, seen) = items.partition { keySelector(it) !in excludedKeys }
        return fresh.shuffled(rng) + seen.shuffled(rng)
    }

    /**
     * Construye entre 6 y 8 tarjetas editoriales profundamente personalizadas para la cuenta
     * del usuario (suscripciones, historial, "Me gusta", mixes de YouTube Music y gustos locales),
     * garantizando variedad nueva cada vez que el usuario refresca el Home.
     */
    suspend fun build(
        cloudRepository: CloudRepository,
        shelves: List<CloudHomeSection>,
        recents: List<HomeRecentItem>,
        tasteProfile: LocalTasteProfile,
        subscribedArtists: List<CloudArtist> = emptyList(),
        isSignedIn: Boolean = false,
        excludedPickIds: Set<String> = emptySet(),
        excludedArtistKeys: Set<String> = emptySet(),
        rotationSeed: Long = 0L,
        artistDetailCache: MutableMap<String, ArtistDetailUiState>? = null,
        now: LocalDateTime = LocalDateTime.now(),
    ): List<TopPick> = withContext(Dispatchers.IO) {
        val effectiveSeed = if (rotationSeed != 0L) {
            rotationSeed
        } else {
            (now.dayOfYear.toLong() shl 20) xor (now.hour.toLong() shl 8) xor recents.size.toLong()
        }
        val rng = Random(effectiveSeed)
        val isManualRotation = rotationSeed != 0L || excludedPickIds.isNotEmpty() || excludedArtistKeys.isNotEmpty()

        // 1. Reunir un grafo amplio de artistas del usuario (hasta 28 candidatos en 3 niveles de afinidad)
        val allCandidateArtists = collectCandidateArtists(
            shelves = shelves,
            recents = recents,
            tasteProfile = tasteProfile,
            subscribedArtists = subscribedArtists,
        )
        val sampledArtists = selectArtistsForRefresh(
            candidates = allCandidateArtists,
            excludedArtistKeys = excludedArtistKeys,
            limit = 5,
            rng = rng,
        )

        // 2. Consultar en paralelo (aprovechando caché de sesión) el detalle de hasta 5 artistas
        val artistDetails = coroutineScope {
            val gate = Semaphore(4)
            sampledArtists.map { candidate ->
                async(Dispatchers.IO) {
                    val cacheKey = candidate.channelId?.takeIf { it.startsWith("UC") }
                        ?: candidate.name.lowercase()
                    artistDetailCache?.get(cacheKey)?.let { return@async it }
                    gate.withPermit {
                        withTimeoutOrNull(6_000L) {
                            runCatching {
                                cloudRepository.getArtistDetail(
                                    CloudArtist(
                                        id = candidate.channelId.orEmpty(),
                                        name = candidate.name,
                                        thumbnailUrl = candidate.thumbnailUrl.orEmpty(),
                                    )
                                )
                            }.getOrNull()
                        }?.also { fetched ->
                            artistDetailCache?.put(cacheKey, fetched)
                            if (fetched.id.startsWith("UC")) {
                                artistDetailCache?.put(fetched.id, fetched)
                            }
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }

        // 3. Recolectar mixes reales de la cuenta, álbumes recomendados y semillas de canciones
        val personalMixes = collectPersonalMixes(shelves)
        val shelfAlbums = collectShelfAlbums(shelves, subscribedArtists)
        val artistDiscography = collectArtistReleases(artistDetails, now.year)
        val seedTracks = collectSeedTracks(shelves, recents)

        val usedPickIds = HashSet<String>()
        val usedArtistKeys = HashSet<String>()

        fun markUsed(pick: TopPick) {
            usedPickIds += pick.id
            pick.artistName?.lowercase()?.takeIf { it.isNotBlank() }?.let { usedArtistKeys += it }
        }

        // ---- Tarjeta A: Último lanzamiento de un artista que escucha/sigue el usuario ----
        val latestReleaseCard = pickLatestRelease(
            candidates = artistDiscography,
            currentYear = now.year,
            excludedPickIds = excludedPickIds,
            excludedArtistKeys = excludedArtistKeys,
            rng = rng,
        )?.also(::markUsed)

        // ---- Tarjeta B: Mix personalizado real de YouTube Music (Mi Mix 1..7, Repetición, Favoritos olvidados, Supermix…) ----
        val rotatedMixes = prioritizeFresh(
            items = personalMixes,
            keySelector = { mixCardId(it) },
            excludedKeys = excludedPickIds,
            rng = rng,
        )
        val primaryMixCandidate = rotatedMixes.firstOrNull { !it.isNewReleaseMix }
            ?: rotatedMixes.firstOrNull()
        val primaryMixCard = primaryMixCandidate?.toTopPick()?.also(::markUsed)

        // ---- Tarjeta C: Collage circular "Artista y similares" ----
        val collageCard = pickArtistAndSimilarCard(
            details = artistDetails,
            excludedPickIds = excludedPickIds,
            usedArtistKeys = usedArtistKeys,
            rng = rng,
        )?.also(::markUsed)

        // ---- Tarjetas D1 & D2: Álbumes recomendados para el usuario ----
        val combinedAlbums = (artistDiscography + shelfAlbums)
            .distinctBy { it.id }
            .filter { "release:${it.id}" !in usedPickIds && "album:${it.id}" !in usedPickIds }
        val recommendedAlbumCards = pickRecommendedAlbums(
            candidates = combinedAlbums,
            excludedPickIds = excludedPickIds,
            usedArtistKeys = usedArtistKeys,
            maxCount = 2,
            rng = rng,
        ).onEach(::markUsed)

        // ---- Tarjeta E: Artista destacado o descubrimiento afín ("Porque escuchas a X") ----
        val featuredArtistCard = pickFeaturedArtistCard(
            details = artistDetails,
            excludedPickIds = excludedPickIds,
            usedArtistKeys = usedArtistKeys,
            preferRelatedDiscovery = isSignedIn && rng.nextBoolean(),
            rng = rng,
        )?.also(::markUsed)

        // ---- Tarjeta F: Segundo mix de la cuenta (ej. Mix de novedades / Favoritos olvidados / otro Mi Mix) ----
        val secondaryMixCard = rotatedMixes
            .firstOrNull { candidate ->
                val id = mixCardId(candidate)
                id !in usedPickIds && candidate.id != primaryMixCandidate?.id
            }
            ?.toTopPick()
            ?.also(::markUsed)

        // ---- Tarjeta G: Emisora personal / Descubrimiento (semilla rotativa + subtítulo con artistas reales) ----
        val rotatedSeeds = prioritizeFresh(
            items = seedTracks,
            keySelector = { it.id },
            excludedKeys = excludedPickIds.mapNotNull { it.substringAfter(':', "").takeIf(String::isNotBlank) }.toSet(),
            rng = rng,
        )
        val supermixForStation = personalMixes.firstOrNull { it.isSupermix && mixCardId(it) !in usedPickIds }
        val discoverMixForStation = personalMixes.firstOrNull { it.isDiscoverMix && mixCardId(it) !in usedPickIds }
        val stationSeed = rotatedSeeds.firstOrNull()
        val discoverySeed = rotatedSeeds.drop(1).firstOrNull() ?: stationSeed
        val tasteHighlightArtists = allCandidateArtists
            .map { it.name }
            .distinctBy { it.lowercase() }
            .shuffled(rng)
            .take(3)

        val personalStationCard = if (supermixForStation != null || stationSeed != null) {
            TopPick(
                id = "personal:${stationSeed?.id ?: supermixForStation?.id ?: "default"}",
                kind = TopPickKind.PERSONAL_STATION,
                playlistId = if (isManualRotation && stationSeed != null) null else supermixForStation?.id,
                seedVideoId = stationSeed?.id,
                artistName = extractArtistName(stationSeed?.subtitle).ifBlank { tasteHighlightArtists.firstOrNull() },
                title = stationSeed?.title.orEmpty(),
                relatedArtistNames = tasteHighlightArtists,
            )
        } else null

        val discoveryStationCard = if (discoverMixForStation != null || discoverySeed != null || allCandidateArtists.isNotEmpty()) {
            val discoveryArtist = allCandidateArtists
                .filter { it.name.lowercase() !in usedArtistKeys }
                .shuffled(rng)
                .firstOrNull()?.name
                ?: extractArtistName(discoverySeed?.subtitle).ifBlank { null }
            TopPick(
                id = "discovery:${discoverMixForStation?.id ?: discoverySeed?.id ?: discoveryArtist ?: "default"}",
                kind = TopPickKind.DISCOVERY_STATION,
                playlistId = discoverMixForStation?.id,
                seedVideoId = discoverySeed?.id,
                artistName = discoveryArtist,
                title = discoverySeed?.title.orEmpty(),
            )
        } else null

        // ---- Tarjeta H: Estado de ánimo rotativo acorde al horario ----
        val mood = moodForTime(
            now = now,
            excludedPickIds = excludedPickIds,
            rng = if (isManualRotation) rng else null,
        )
        val moodCard = TopPick(
            id = "mood:${mood.name}",
            kind = TopPickKind.MOOD,
            mood = mood,
        )

        // 4. Ensamblar con ritmo editorial visual: priorizar recomendaciones reales del usuario
        //    (portadas de lanzamientos, mixes de la cuenta, collage, álbumes recomendados y retratos)
        //    alternando emisoras y 1 mood para no saturar con tarjetas genéricas.
        val visualCards = buildList {
            latestReleaseCard?.let(::add)
            primaryMixCard?.let(::add)
            collageCard?.let(::add)
            recommendedAlbumCards.getOrNull(0)?.let(::add)
            featuredArtistCard?.let(::add)
            recommendedAlbumCards.getOrNull(1)?.let(::add)
            if (size < 6) {
                secondaryMixCard?.let(::add)
            }
        }

        val showDiscoveryFirst = personalStationCard == null ||
            (isManualRotation && rng.nextBoolean() && discoveryStationCard != null && visualCards.size >= 5)

        val finalCards = buildList {
            addAll(visualCards)
            if (visualCards.size >= 5) {
                if (showDiscoveryFirst) {
                    discoveryStationCard?.let(::add)
                } else {
                    add(personalStationCard)
                }
            } else {
                personalStationCard?.let(::add)
                discoveryStationCard?.let(::add)
            }
            add(moodCard)
        }.distinctBy { it.id }

        finalCards
    }

    /** Resuelve la lista de canciones reproducibles al tocar una tarjeta estación/mix/mood/artista. */
    suspend fun resolveStationSongs(
        pick: TopPick,
        cloudRepository: CloudRepository,
        moodLabel: String = "",
    ): List<CloudSong> = withContext(Dispatchers.IO) {
        try {
            when (pick.kind) {
                TopPickKind.LATEST_RELEASE,
                TopPickKind.RECOMMENDED_ALBUM -> emptyList() // Se abre la pantalla del álbum/sencillo.

                TopPickKind.PERSONAL_MIX,
                TopPickKind.PERSONAL_STATION,
                TopPickKind.NEW_RELEASE_MIX,
                TopPickKind.DISCOVERY_STATION -> {
                    if (!pick.playlistId.isNullOrBlank()) {
                        val songs = runCatching {
                            cloudRepository.getPlaylistDetail(
                                pick.playlistId.removePrefix("VL"),
                                pick.title,
                                pick.subtitle,
                            )
                        }.getOrNull().orEmpty()
                        if (songs.isNotEmpty()) {
                            return@withContext songs
                        }
                    }
                    if (!pick.seedVideoId.isNullOrBlank()) {
                        val radio = cloudRepository.getAutoplayQueue(
                            videoId = pick.seedVideoId,
                            title = pick.title,
                            artist = pick.artistName.orEmpty(),
                            limit = 25,
                        )
                        if (radio.isNotEmpty()) {
                            return@withContext if (pick.kind == TopPickKind.DISCOVERY_STATION) radio.shuffled() else radio
                        }
                    }
                    val query = pick.artistName?.takeIf { it.isNotBlank() }
                        ?: pick.relatedArtistNames.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: pick.title.takeIf { it.isNotBlank() }
                        ?: "top hits"
                    cloudRepository.search(query, SearchCategory.SONGS)
                        .filterIsInstance<CloudSong>()
                        .take(25)
                }

                TopPickKind.MOOD -> {
                    val mood = pick.mood ?: TopPickMood.FEEL_GOOD
                    val sections = runCatching {
                        cloudRepository.getBrowseSections(
                            browseId = TopPickMood.CATEGORY_BROWSE_ID,
                            label = moodLabel.ifBlank { mood.name },
                            params = mood.params,
                        )
                    }.getOrNull().orEmpty()

                    val preferredSection = if (mood.shelfWords.isNotEmpty()) {
                        sections.firstOrNull { sec ->
                            mood.shelfWords.any { w -> sec.title.contains(w, ignoreCase = true) }
                        }
                    } else null
                    val targetSections = listOfNotNull(preferredSection) + sections.filter { it !== preferredSection }

                    for (sec in targetSections) {
                        val playlistItem = sec.items.firstOrNull {
                            it.type == ResultType.PLAYLIST || it.id.startsWith("VL") || it.id.startsWith("RD") || it.id.startsWith("PL")
                        }
                        if (playlistItem != null) {
                            val songs = runCatching {
                                cloudRepository.getPlaylistDetail(
                                    playlistItem.id.removePrefix("VL"),
                                    playlistItem.title,
                                    playlistItem.subtitle,
                                )
                            }.getOrNull().orEmpty()
                            if (songs.isNotEmpty()) {
                                return@withContext songs.shuffled()
                            }
                        }
                        val directSongs = sec.items
                            .filter { it.type == ResultType.SONG && it.id.length == 11 }
                            .map { it.toCloudSong() }
                        if (directSongs.size >= 4) {
                            return@withContext directSongs.shuffled()
                        }
                    }

                    val searchQuery = "${moodLabel.ifBlank { mood.name.replace('_', ' ').lowercase() }} music"
                    cloudRepository.search(searchQuery, SearchCategory.SONGS)
                        .filterIsInstance<CloudSong>()
                        .shuffled()
                        .take(25)
                }

                TopPickKind.ARTIST_AND_SIMILAR -> {
                    val mainArtist = pick.artistName.orEmpty()
                    val pool = LinkedHashMap<String, CloudSong>()
                    val detail = if (mainArtist.isNotBlank()) {
                        runCatching {
                            cloudRepository.getArtistDetail(
                                CloudArtist(id = pick.artistBrowseId.orEmpty(), name = mainArtist, thumbnailUrl = "")
                            )
                        }.getOrNull()
                    } else null
                    detail?.songs?.take(10)?.forEach { pool.putIfAbsent(it.id, it) }
                    for (rel in pick.relatedArtistNames.take(3)) {
                        cloudRepository.search(rel, SearchCategory.SONGS)
                            .filterIsInstance<CloudSong>()
                            .take(6)
                            .forEach { pool.putIfAbsent(it.id, it) }
                    }
                    if (pool.size < 10 && mainArtist.isNotBlank()) {
                        cloudRepository.search("$mainArtist mix", SearchCategory.SONGS)
                            .filterIsInstance<CloudSong>()
                            .take(15)
                            .forEach { pool.putIfAbsent(it.id, it) }
                    }
                    pool.values.toList().shuffled()
                }

                TopPickKind.FEATURED_ARTIST -> {
                    val name = pick.artistName ?: pick.title
                    val detail = runCatching {
                        cloudRepository.getArtistDetail(
                            CloudArtist(id = pick.artistBrowseId.orEmpty(), name = name, thumbnailUrl = "")
                        )
                    }.getOrNull()
                    val tracks = detail?.songs.orEmpty()
                    if (tracks.isNotEmpty()) {
                        tracks.shuffled()
                    } else {
                        cloudRepository.search(name, SearchCategory.SONGS)
                            .filterIsInstance<CloudSong>()
                            .take(25)
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ---- Caché ligero en disco (JSON v2) ----

    fun readCache(file: File, expectedIdentity: String, expectedSlot: String): List<TopPick>? = runCatching {
        if (!file.isFile) return null
        val root = JSONObject(file.readText())
        if (root.optInt("version", 1) != CACHE_VERSION) return null
        if (root.optString("identity") != expectedIdentity) return null
        if (root.optString("slot") != expectedSlot) return null
        val arr = root.optJSONArray("picks") ?: return null
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = runCatching { TopPickKind.valueOf(obj.getString("kind")) }.getOrNull() ?: continue
                val mood = obj.optString("mood").takeIf { it.isNotBlank() }
                    ?.let { runCatching { TopPickMood.valueOf(it) }.getOrNull() }
                val images = obj.optJSONArray("images").toStringList()
                val related = obj.optJSONArray("related").toStringList()
                add(
                    TopPick(
                        id = obj.optString("id"),
                        kind = kind,
                        title = obj.optString("title"),
                        subtitle = obj.optString("subtitle"),
                        artistName = obj.optString("artistName").takeIf { it.isNotBlank() },
                        artistBrowseId = obj.optString("artistBrowseId").takeIf { it.isNotBlank() },
                        reasonArtist = obj.optString("reasonArtist").takeIf { it.isNotBlank() },
                        images = images,
                        browseId = obj.optString("browseId").takeIf { it.isNotBlank() },
                        playlistId = obj.optString("playlistId").takeIf { it.isNotBlank() },
                        seedVideoId = obj.optString("seedVideoId").takeIf { it.isNotBlank() },
                        mood = mood,
                        relatedArtistNames = related,
                    )
                )
            }
        }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun writeCache(file: File, identity: String, slot: String, picks: List<TopPick>) {
        runCatching {
            val arr = JSONArray()
            picks.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("kind", p.kind.name)
                        put("title", p.title)
                        put("subtitle", p.subtitle)
                        p.artistName?.let { put("artistName", it) }
                        p.artistBrowseId?.let { put("artistBrowseId", it) }
                        p.reasonArtist?.let { put("reasonArtist", it) }
                        put("images", JSONArray(p.images))
                        p.browseId?.let { put("browseId", it) }
                        p.playlistId?.let { put("playlistId", it) }
                        p.seedVideoId?.let { put("seedVideoId", it) }
                        p.mood?.let { put("mood", it.name) }
                        put("related", JSONArray(p.relatedArtistNames))
                    }
                )
            }
            val root = JSONObject().apply {
                put("version", CACHE_VERSION)
                put("identity", identity)
                put("slot", slot)
                put("picks", arr)
            }
            file.parentFile?.mkdirs()
            file.writeText(root.toString())
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    // ---- Recolección de gustos del usuario ----

    private fun collectCandidateArtists(
        shelves: List<CloudHomeSection>,
        recents: List<HomeRecentItem>,
        tasteProfile: LocalTasteProfile,
        subscribedArtists: List<CloudArtist>,
    ): List<ArtistCandidate> {
        val seen = LinkedHashMap<String, ArtistCandidate>()
        fun addArtist(rawName: String?, channelId: String? = null, thumb: String? = null, tier: Int = 2) {
            val clean = extractArtistName(rawName)
            if (clean.isEmpty()) return
            val key = clean.lowercase()
            val validChannel = channelId?.takeIf { it.startsWith("UC") }
            val validThumb = thumb?.takeIf { it.isNotBlank() }
            val existing = seen[key]
            if (existing == null) {
                seen[key] = ArtistCandidate(
                    name = clean,
                    channelId = validChannel,
                    thumbnailUrl = validThumb,
                    tier = tier,
                )
            } else {
                seen[key] = existing.copy(
                    channelId = existing.channelId ?: validChannel,
                    thumbnailUrl = existing.thumbnailUrl ?: validThumb,
                    tier = minOf(existing.tier, tier),
                )
            }
        }

        // Nivel 0 (máxima afinidad): suscripciones reales de la cuenta de YouTube Music
        subscribedArtists.take(30).forEach { artist ->
            addArtist(artist.name, artist.id, artist.thumbnailUrl, tier = 0)
        }
        // Nivel 0: historial reciente del usuario
        recents.take(25).forEach { item ->
            addArtist(item.subtitle, tier = 0)
        }
        // Nivel 0: canciones con "Me gusta" (VLLM / MIS_CANCIONES) e historial cloud
        shelves.asSequence()
            .filter {
                it.pageName.equals("MIS_CANCIONES", ignoreCase = true) ||
                    it.pageName.equals("HISTORIAL", ignoreCase = true)
            }
            .flatMap { it.items.asSequence() }
            .take(40)
            .forEach { item ->
                addArtist(item.subtitle, tier = 0)
            }
        // Nivel 1: perfil de gustos local + biblioteca
        tasteProfile.topArtistsRanked.take(12).forEach { name ->
            addArtist(name, tier = 1)
        }
        shelves.asSequence()
            .filter {
                it.pageName.equals("BIBLIOTECA", ignoreCase = true) ||
                    it.pageName.equals("TASTE", ignoreCase = true)
            }
            .flatMap { it.items.asSequence() }
            .forEach { item ->
                if (item.type == ResultType.ARTIST && item.id.startsWith("UC")) {
                    addArtist(item.title, item.id, item.thumbnailUrl, tier = 1)
                } else {
                    addArtist(item.subtitle, tier = 1)
                }
            }
        // Nivel 2: resto del feed del Home personalizado
        shelves.asSequence()
            .flatMap { it.items.asSequence() }
            .forEach { item ->
                if (item.type == ResultType.ARTIST && item.id.startsWith("UC")) {
                    addArtist(item.title, item.id, item.thumbnailUrl, tier = 2)
                } else if (item.type == ResultType.SONG || item.type == ResultType.ALBUM) {
                    addArtist(item.subtitle, tier = 2)
                }
            }
        return seen.values.sortedBy { it.tier }.take(28)
    }

    private fun selectArtistsForRefresh(
        candidates: List<ArtistCandidate>,
        excludedArtistKeys: Set<String>,
        limit: Int,
        rng: Random,
    ): List<ArtistCandidate> {
        if (candidates.size <= limit) return candidates.shuffled(rng)
        val freshByTier = candidates
            .filter { it.name.lowercase() !in excludedArtistKeys }
            .groupBy { it.tier }
            .toSortedMap()
            .values
            .flatMap { it.shuffled(rng) }
        val seenByTier = candidates
            .filter { it.name.lowercase() in excludedArtistKeys }
            .groupBy { it.tier }
            .toSortedMap()
            .values
            .flatMap { it.shuffled(rng) }
        return (freshByTier + seenByTier).take(limit)
    }

    private fun collectPersonalMixes(shelves: List<CloudHomeSection>): List<MixCandidate> {
        val result = LinkedHashMap<String, MixCandidate>()
        for (section in shelves) {
            val sectionLower = section.title.lowercase()
            val isMadeForYouShelf = PERSONAL_MIX_SHELF_KEYWORDS.any { it in sectionLower }
            for (item in section.items) {
                val isPlaylistLike = item.type == ResultType.PLAYLIST ||
                    item.id.startsWith("RD") ||
                    item.id.startsWith("VL") ||
                    item.id.startsWith("PL")
                if (!isPlaylistLike || item.id.isBlank() || item.title.isBlank()) continue
                val titleLower = item.title.lowercase()
                val isNewRelease = NEW_RELEASE_MIX_KEYWORDS.any { it in titleLower }
                val isDiscover = DISCOVER_MIX_KEYWORDS.any { it in titleLower }
                val isSupermix = SUPERMIX_KEYWORDS.any { it in titleLower }
                val isKnownMix = isNewRelease || isDiscover || isSupermix ||
                    PERSONAL_MIX_TITLE_KEYWORDS.any { it in titleLower }
                if (!isKnownMix && !isMadeForYouShelf) continue
                // Excluir listas genéricas de charts/éxitos si se colaron
                if ("top 100" in titleLower || "charts" in titleLower || "ranking" in titleLower) continue
                result.putIfAbsent(
                    item.id,
                    MixCandidate(
                        id = item.id,
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        isNewReleaseMix = isNewRelease,
                        isDiscoverMix = isDiscover,
                        isSupermix = isSupermix,
                    )
                )
            }
        }
        return result.values.toList()
    }

    private fun mixCardId(mix: MixCandidate): String =
        if (mix.isNewReleaseMix) "new_release_mix:${mix.id}" else "mix:${mix.id}"

    private fun MixCandidate.toTopPick(): TopPick = TopPick(
        id = mixCardId(this),
        kind = if (isNewReleaseMix) TopPickKind.NEW_RELEASE_MIX else TopPickKind.PERSONAL_MIX,
        title = title,
        subtitle = subtitle,
        images = listOfNotNull(thumbnailUrl.takeIf { it.isNotBlank() }),
        playlistId = id,
    )

    private fun collectArtistReleases(
        details: List<ArtistDetailUiState>,
        currentYear: Int,
    ): List<AlbumCandidate> {
        val candidates = mutableListOf<AlbumCandidate>()
        details.forEach { detail ->
            detail.singles
                .filter { it.id.isNotBlank() && it.thumbnailUrl.isNotBlank() }
                .take(3)
                .forEach { single ->
                    val yr = YEAR_REGEX.find(single.artist)?.value?.toIntOrNull() ?: 0
                    candidates += AlbumCandidate(
                        id = single.id,
                        title = single.title,
                        subtitle = single.artist,
                        artistName = detail.name,
                        artistId = detail.id.takeIf { it.isNotBlank() },
                        reasonArtist = detail.name,
                        thumbnailUrl = single.thumbnailUrl,
                        year = yr,
                        isSingle = true,
                        priority = if (yr >= currentYear - 1) 0 else 1,
                    )
                }
            detail.albums
                .filter { it.id.isNotBlank() && it.thumbnailUrl.isNotBlank() }
                .take(3)
                .forEach { album ->
                    val yr = YEAR_REGEX.find(album.artist)?.value?.toIntOrNull() ?: 0
                    candidates += AlbumCandidate(
                        id = album.id,
                        title = album.title,
                        subtitle = album.artist,
                        artistName = detail.name,
                        artistId = detail.id.takeIf { it.isNotBlank() },
                        reasonArtist = detail.name,
                        thumbnailUrl = album.thumbnailUrl,
                        year = yr,
                        isSingle = false,
                        priority = if (yr >= currentYear - 1) 0 else 1,
                    )
                }
        }
        return candidates
    }

    private fun collectShelfAlbums(
        shelves: List<CloudHomeSection>,
        subscribedArtists: List<CloudArtist>,
    ): List<AlbumCandidate> {
        val subscribedSet = subscribedArtists.mapTo(HashSet()) { it.name.lowercase() }
        val result = LinkedHashMap<String, AlbumCandidate>()
        for (section in shelves) {
            if (section.pageName.equals("HISTORIAL", ignoreCase = true)) continue
            val shelfReason = extractReasonArtistFromShelfTitle(section.title)
            val sectionLower = section.title.lowercase()
            val isPersonalAlbumShelf = shelfReason != null ||
                sectionLower.contains("recomendad") ||
                sectionLower.contains("recommended") ||
                sectionLower.contains("escuchar de nuevo") ||
                sectionLower.contains("listen again") ||
                sectionLower.contains("biblioteca") ||
                sectionLower.contains("library") ||
                sectionLower.contains("para ti") ||
                sectionLower.contains("for you") ||
                section.pageName.equals("TASTE", ignoreCase = true) ||
                section.pageName.equals("BIBLIOTECA", ignoreCase = true)

            for (item in section.items) {
                val isAlbum = item.type == ResultType.ALBUM ||
                    item.id.startsWith("MPREb_") ||
                    item.id.startsWith("OLAK5uy_")
                if (!isAlbum || item.id.isBlank() || item.thumbnailUrl.isBlank()) continue
                val artistName = extractArtistName(item.subtitle)
                val yr = YEAR_REGEX.find(item.subtitle)?.value?.toIntOrNull() ?: 0
                val isSingle = item.subtitle.contains("single", ignoreCase = true) ||
                    item.subtitle.contains("sencillo", ignoreCase = true)
                val matchesSubscribed = artistName.lowercase() in subscribedSet
                val priority = when {
                    matchesSubscribed || shelfReason != null -> 0
                    isPersonalAlbumShelf -> 1
                    else -> 2
                }
                result.putIfAbsent(
                    item.id,
                    AlbumCandidate(
                        id = item.id,
                        title = item.title,
                        subtitle = item.subtitle,
                        artistName = artistName,
                        artistId = null,
                        reasonArtist = shelfReason ?: artistName.takeIf { matchesSubscribed },
                        thumbnailUrl = item.thumbnailUrl,
                        year = yr,
                        isSingle = isSingle,
                        priority = priority,
                    )
                )
            }
        }
        return result.values.toList()
    }

    private fun extractReasonArtistFromShelfTitle(sectionTitle: String): String? {
        val lower = sectionTitle.lowercase().trim()
        for (prefix in REASON_PREFIXES) {
            if (lower.startsWith(prefix)) {
                val extracted = sectionTitle.substring(prefix.length).trim()
                if (extracted.length in 2..40) return extracted
            }
        }
        return null
    }

    private fun collectSeedTracks(
        shelves: List<CloudHomeSection>,
        recents: List<HomeRecentItem>,
    ): List<CloudHomeItem> {
        val pool = LinkedHashMap<String, CloudHomeItem>()
        recents.forEach { item ->
            val cloud = item.cloudItem
            if (cloud != null && cloud.id.length == 11) {
                pool.putIfAbsent(cloud.id, cloud)
            }
        }
        // Canciones que le gustan al usuario + historial + selección rápida
        shelves.asSequence()
            .sortedBy { section ->
                when {
                    section.pageName.equals("MIS_CANCIONES", ignoreCase = true) -> 0
                    section.pageName.equals("HISTORIAL", ignoreCase = true) -> 1
                    section.pageName.equals("TASTE", ignoreCase = true) -> 2
                    else -> 3
                }
            }
            .flatMap { it.items.asSequence() }
            .filter { it.type == ResultType.SONG && it.id.length == 11 }
            .take(40)
            .forEach { pool.putIfAbsent(it.id, it) }
        return pool.values.toList()
    }

    private fun pickLatestRelease(
        candidates: List<AlbumCandidate>,
        currentYear: Int,
        excludedPickIds: Set<String>,
        excludedArtistKeys: Set<String>,
        rng: Random,
    ): TopPick? {
        if (candidates.isEmpty()) return null
        val fresh = candidates.filter {
            "release:${it.id}" !in excludedPickIds &&
                "album:${it.id}" !in excludedPickIds &&
                it.artistName.lowercase() !in excludedArtistKeys
        }
        val pool = fresh.ifEmpty {
            candidates.filter { "release:${it.id}" !in excludedPickIds && "album:${it.id}" !in excludedPickIds }
        }.ifEmpty { candidates }

        val recentTop = pool.filter { it.year >= currentYear - 1 }
        val chosenPool = recentTop.ifEmpty { pool }
        // Barajar dentro de los más recientes para que cada refresh destaque un lanzamiento distinto
        val winner = chosenPool
            .shuffled(rng)
            .sortedWith(
                compareByDescending<AlbumCandidate> { it.year >= currentYear - 1 }
                    .thenByDescending { it.year }
            )
            .take(3)
            .random(rng)

        val cleanSubtitle = winner.subtitle
            .takeIf { it.isNotBlank() && !it.equals(winner.artistName, ignoreCase = true) }
            ?: if (winner.year > 0) "${if (winner.isSingle) "Single" else "Album"} • ${winner.year}" else ""

        return TopPick(
            id = "release:${winner.id}",
            kind = TopPickKind.LATEST_RELEASE,
            title = winner.title,
            subtitle = cleanSubtitle,
            artistName = winner.artistName,
            artistBrowseId = winner.artistId,
            images = listOf(winner.thumbnailUrl),
            browseId = winner.id,
        )
    }

    private fun pickRecommendedAlbums(
        candidates: List<AlbumCandidate>,
        excludedPickIds: Set<String>,
        usedArtistKeys: Set<String>,
        maxCount: Int,
        rng: Random,
    ): List<TopPick> {
        if (candidates.isEmpty() || maxCount <= 0) return emptyList()
        val ordered = candidates
            .groupBy { it.priority }
            .toSortedMap()
            .values
            .flatMap { tierItems ->
                prioritizeFresh(
                    items = tierItems,
                    keySelector = { "album:${it.id}" },
                    excludedKeys = excludedPickIds,
                    rng = rng,
                )
            }
        val picked = mutableListOf<TopPick>()
        val localArtists = HashSet(usedArtistKeys)

        fun tryAdd(c: AlbumCandidate, enforceDistinctArtist: Boolean): Boolean {
            if (picked.size >= maxCount) return false
            val cardId = "album:${c.id}"
            if (picked.any { it.id == cardId }) return false
            val artistKey = c.artistName.lowercase()
            if (enforceDistinctArtist && artistKey.isNotBlank() && artistKey in localArtists) return false
            val cleanSubtitle = when {
                c.subtitle.isNotBlank() -> c.subtitle
                c.artistName.isNotBlank() && c.year > 0 -> "${c.artistName} • ${c.year}"
                c.artistName.isNotBlank() -> c.artistName
                else -> ""
            }
            picked += TopPick(
                id = cardId,
                kind = TopPickKind.RECOMMENDED_ALBUM,
                title = c.title,
                subtitle = cleanSubtitle,
                artistName = c.artistName.takeIf { it.isNotBlank() },
                artistBrowseId = c.artistId,
                reasonArtist = c.reasonArtist?.takeIf { !it.equals(c.title, ignoreCase = true) },
                images = listOf(c.thumbnailUrl),
                browseId = c.id,
            )
            if (artistKey.isNotBlank()) localArtists += artistKey
            return true
        }

        for (c in ordered) {
            if (picked.size >= maxCount) break
            tryAdd(c, enforceDistinctArtist = true)
        }
        if (picked.size < maxCount) {
            for (c in ordered) {
                if (picked.size >= maxCount) break
                tryAdd(c, enforceDistinctArtist = false)
            }
        }
        return picked
    }

    private fun pickArtistAndSimilarCard(
        details: List<ArtistDetailUiState>,
        excludedPickIds: Set<String>,
        usedArtistKeys: Set<String>,
        rng: Random,
    ): TopPick? {
        val eligible = details.filter { it.avatarUrl.isNotBlank() || it.bannerUrl.isNotBlank() }
        if (eligible.isEmpty()) return null

        val ranked = prioritizeFresh(
            items = eligible,
            keySelector = { "similar:${it.id.ifBlank { it.name }}" },
            excludedKeys = excludedPickIds,
            rng = rng,
        ).sortedBy { detail ->
            val hasRelated = extractRelatedArtists(detail).isNotEmpty()
            val alreadyUsed = detail.name.lowercase() in usedArtistKeys
            when {
                !alreadyUsed && hasRelated -> 0
                !alreadyUsed -> 1
                hasRelated -> 2
                else -> 3
            }
        }
        val detail = ranked.firstOrNull() ?: return null
        val related = extractRelatedArtists(detail).take(3)
        val primaryPhoto = detail.avatarUrl.ifBlank { detail.bannerUrl }
        val images = buildList {
            if (primaryPhoto.isNotBlank()) add(primaryPhoto)
            related.take(2).forEach { add(it.thumbnailUrl) }
        }
        if (images.isEmpty()) return null
        return TopPick(
            id = "similar:${detail.id.ifBlank { detail.name }}",
            kind = TopPickKind.ARTIST_AND_SIMILAR,
            artistName = detail.name,
            artistBrowseId = detail.id.takeIf { it.isNotBlank() },
            images = images,
            relatedArtistNames = related.map { it.title },
        )
    }

    private fun pickFeaturedArtistCard(
        details: List<ArtistDetailUiState>,
        excludedPickIds: Set<String>,
        usedArtistKeys: Set<String>,
        preferRelatedDiscovery: Boolean,
        rng: Random,
    ): TopPick? {
        // Opción 1: descubrir un artista afín ("Porque escuchas a <Artista>") con foto real
        val relatedPicks = details.flatMap { source ->
            extractRelatedArtists(source).map { rel ->
                TopPick(
                    id = "featured:${rel.id.ifBlank { rel.title }}",
                    kind = TopPickKind.FEATURED_ARTIST,
                    title = rel.title,
                    artistName = rel.title,
                    artistBrowseId = rel.id.takeIf { it.startsWith("UC") },
                    reasonArtist = source.name,
                    images = listOf(rel.thumbnailUrl),
                )
            }
        }.distinctBy { it.id }

        // Opción 2: uno de los artistas favoritos del usuario con foto a sangre
        val ownPicks = details
            .filter { it.avatarUrl.isNotBlank() || it.bannerUrl.isNotBlank() }
            .map { detail ->
                val photo = detail.avatarUrl.ifBlank { detail.bannerUrl }
                TopPick(
                    id = "featured:${detail.id.ifBlank { detail.name }}",
                    kind = TopPickKind.FEATURED_ARTIST,
                    title = detail.name,
                    artistName = detail.name,
                    artistBrowseId = detail.id.takeIf { it.isNotBlank() },
                    images = listOf(photo),
                )
            }

        val orderedGroups = if (preferRelatedDiscovery) {
            listOf(relatedPicks, ownPicks)
        } else {
            listOf(ownPicks, relatedPicks)
        }

        for (group in orderedGroups) {
            val fresh = prioritizeFresh(
                items = group.filter { it.artistName?.lowercase() !in usedArtistKeys },
                keySelector = { it.id },
                excludedKeys = excludedPickIds,
                rng = rng,
            )
            if (fresh.isNotEmpty()) return fresh.first()
        }
        return prioritizeFresh(
            items = ownPicks + relatedPicks,
            keySelector = { it.id },
            excludedKeys = excludedPickIds,
            rng = rng,
        ).firstOrNull()
    }

    private fun extractRelatedArtists(detail: ArtistDetailUiState): List<CloudHomeItem> =
        detail.sections
            .asSequence()
            .flatMap { it.items.asSequence() }
            .filter {
                it.type == ResultType.ARTIST &&
                    it.thumbnailUrl.isNotBlank() &&
                    !it.title.equals(detail.name, ignoreCase = true)
            }
            .distinctBy { it.title.lowercase() }
            .toList()

    private fun CloudHomeItem.toCloudSong(): CloudSong = CloudSong(
        id = id,
        title = title,
        artist = subtitle,
        album = "",
        duration = "0:00",
        thumbnailUrl = thumbnailUrl,
        streamUrl = null,
        videoUrl = videoUrl.ifBlank { "https://www.youtube.com/watch?v=$id" },
    )

    private val SUPERMIX_KEYWORDS = listOf("supermix", "my supermix")
    private val NEW_RELEASE_MIX_KEYWORDS = listOf("new release mix", "mix de novedades", "nuevos lanzamientos mix")
    private val DISCOVER_MIX_KEYWORDS = listOf("discover mix", "mix de descubrimiento")
    private val PERSONAL_MIX_TITLE_KEYWORDS = listOf(
        "my mix", "mi mix", "replay mix", "mix de repetición", "mix de repeticion",
        "forgotten favorites", "favoritos olvidados", "archive mix", "mix de archivo",
        "chill mix", "energy mix", "workout mix", "focus mix", "feel good mix",
        "party mix", "commute mix", "mix relaj", "mix para entrenar", "mix de energ",
        "mix de concentrac", "mix de bienestar", "mix de fiesta",
    )
    private val PERSONAL_MIX_SHELF_KEYWORDS = listOf(
        "mixes para ti", "mixed for you", "hecho para ti", "made for you", "tus mixes", "your mixes",
    )
}
