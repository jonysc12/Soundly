package com.soundly.ai.director

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.soundly.ai.AudioScope
import com.soundly.ai.FunctionalAudioFilter
import com.soundly.ai.NaturalLanguageQueryDetector
import com.soundly.ai.SoundlyCatalog
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.ai.SoundlySessionBuilder
import com.soundly.ai.SmartLocalIntentParser
import com.soundly.ai.TasteAffinity
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.random.Random
import com.soundly.cloud.Song as CloudSong

/** Reúne lo que se sabe de quien escucha y las canciones que tocan a cada tema. */
internal class DirectorSongs @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: SoundlyCoreAiEngine,
    private val catalog: SoundlyCatalog,
    private val sessions: SoundlySessionBuilder,
    private val musicRepository: MusicRepository,
    private val downloads: CacheDownloadRepository,
) {
    private val librarySongs: List<Song> get() = musicRepository.libraryCatalogFlow.value.songs

    suspend fun knowledge(): DirectorKnowledge = withContext(Dispatchers.Default) {
        val settings = engine.settingsFlow.value
        val isOnline = catalog.isCloudReady && hasNetwork()
        val today = LocalDate.now()
        val plan = engine.interpret("")
        val avoided = plan.excludedArtists.flatMapTo(HashSet(), TasteAffinity::keysOf)
        if (isOnline) avoided += catalog.artistsOfGenres(plan.excludedGenres)
        if (!settings.useTasteProfile) {
            return@withContext DirectorKnowledge(ListeningFacts(today = today.dayOfWeek), avoided = avoided, isOnline = isOnline)
        }

        val zone = ZoneId.systemDefault()
        val since = today.minusDays(HISTORY_DAYS).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = withTimeoutOrNull(HISTORY_WAIT_MS) { musicRepository.observePlayEventsSince(since).first() }.orEmpty()
        val facts = ListeningFacts.from(events.map { ListeningFacts.Play(it.songId, it.timestamp) }, today, zone)
        val (genres, told) = settings.loved.partition(SmartLocalIntentParser::isDescriptive)
        // Del historial salen con su nombre bien escrito; el perfil los guarda en minúsculas.
        val heard = musicRepository.songsByIds(facts.top).mapNotNull { it.artistNames.firstOrNull()?.takeIf(String::isNotBlank) }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val artists = (told + heard + engine.tasteProfile().topArtistsRanked.take(ARTISTS_FROM_PROFILE))
            .distinctBy(NaturalLanguageQueryDetector::normalize)
            .map(::artistNameCase)
        DirectorKnowledge(facts, artists, genres, avoided, isOnline)
    }

    /** Las canciones de una sección de [theme]; vacía si no hay bastantes. */
    suspend fun forTheme(theme: DirectorTheme, used: Set<Long>, knowledge: DirectorKnowledge): List<Song> = withContext(Dispatchers.IO) {
        val facts = knowledge.facts
        val songs = when (theme) {
            DirectorTheme.Favorites -> {
                val known = remembered(facts.top, knowledge)
                val more = if (known.count { it.id !in used } < ENOUGH_TO_CHOOSE) taste(discovery = 0f, used) else emptyList()
                choose(known + more, used, knowledge)
            }
            is DirectorTheme.Month -> choose(remembered(facts.months[theme.month].orEmpty(), knowledge), used, knowledge)
            is DirectorTheme.Weekday -> choose(remembered(facts.weekday, knowledge), used, knowledge)
            DirectorTheme.Forgotten -> choose(remembered(facts.forgotten, knowledge), used, knowledge)
            is DirectorTheme.ArtistTime -> {
                val wanted = NaturalLanguageQueryDetector.normalize(theme.artist)
                if (knowledge.isOnline) {
                    fromCloud(catalog.songsBy(theme.artist), used, knowledge, maxPerArtist = SECTION_SIZE)
                } else {
                    choose(librarySongs.filter { wanted in TasteAffinity.keysOf(it.artist) }.shuffled(), used, knowledge, maxPerArtist = SECTION_SIZE)
                }
            }
            is DirectorTheme.CloseTo -> {
                val own = NaturalLanguageQueryDetector.normalize(theme.artist)
                val seed = catalog.songsBy(theme.artist).take(SEEDS).randomOrNull() ?: return@withContext emptyList()
                fromCloud(catalog.radioOf(seed.id).filter { own !in TasteAffinity.keysOf(it.artist) }, used, knowledge)
            }
            is DirectorTheme.Genre -> {
                val plan = engine.interpret(theme.name).withTrackCount(POOL)
                choose(sessions.buildSession(plan, excludedSongIds = used).tracks, used, knowledge)
            }
            DirectorTheme.Fresh -> choose(taste(discovery = 1f, used).filter { it.id !in facts.played }, used, knowledge)
            DirectorTheme.Unplayed -> {
                val favorites = knowledge.artists.mapTo(HashSet(), NaturalLanguageQueryDetector::normalize)
                val unheard = librarySongs.filter { it.id !in facts.played }.shuffled()
                choose(unheard.sortedByDescending { song -> TasteAffinity.keysOf(song.artist).any { it in favorites } }, used, knowledge)
            }
            DirectorTheme.Trending -> fromCloud(catalog.trending(), used, knowledge)
            is DirectorTheme.Idea -> {
                if (theme.artists.isEmpty()) {
                    choose(sessions.buildSession(engine.interpret(theme.title).withTrackCount(POOL), excludedSongIds = used).tracks, used, knowledge)
                } else {
                    val each = theme.artists.map { artist -> async { catalog.songsBy(artist).take(SONGS_PER_ARTIST) } }.awaitAll()
                    // Una de cada quien por vuelta: así abre la más conocida de cualquiera y no todas del primero.
                    fromCloud((0 until SONGS_PER_ARTIST).flatMap { turn -> each.mapNotNull { it.getOrNull(turn) } }, used, knowledge)
                }
            }
            is DirectorTheme.Request -> emptyList()
        }
        songs.takeIf { it.size >= MIN_SECTION }.orEmpty().also { if (knowledge.isOnline) catalog.prefetch(it) }
    }

    /** Los temas que valdrían ahora, contados con lo que se sabe de cada uno para que el modelo no invente. */
    suspend fun options(themes: List<DirectorTheme>, knowledge: DirectorKnowledge): List<DirectorOption> = withContext(Dispatchers.Default) {
        val facts = knowledge.facts
        suspend fun voices(ids: List<Long>): List<String> =
            musicRepository.songsByIds(ids.take(SAMPLE)).mapNotNull { it.artistNames.firstOrNull()?.takeIf(String::isNotBlank) }.distinct().take(3)
        themes.mapNotNull { theme ->
            var voices = emptyList<String>()
            val fact = when (theme) {
                DirectorTheme.Favorites -> {
                    voices = voices(facts.top)
                    "What they play the most lately"
                }
                is DirectorTheme.Month -> {
                    voices = voices(facts.months[theme.month].orEmpty())
                    val name = theme.month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
                    "What they had on repeat in $name ${theme.month.year}"
                }
                is DirectorTheme.Weekday -> {
                    voices = voices(facts.weekday)
                    "What they usually play on this day of the week"
                }
                DirectorTheme.Forgotten -> {
                    voices = voices(facts.forgotten)
                    "Songs they played a lot and have not heard for weeks"
                }
                is DirectorTheme.ArtistTime -> "Only songs by ${theme.artist}, one of their favorites"
                is DirectorTheme.CloseTo -> if (theme.isFromLike) "Similar to ${theme.artist}, because they just liked one of their songs" else "New to them, similar to ${theme.artist}, whom they love"
                is DirectorTheme.Genre -> "Some ${theme.name}, a genre they said they like"
                DirectorTheme.Fresh -> "Songs they have never played, chosen by their taste"
                DirectorTheme.Unplayed -> "Songs on their phone they have never played"
                DirectorTheme.Trending -> "What is popular right now"
                is DirectorTheme.Idea, is DirectorTheme.Request -> return@mapNotNull null
            }
            DirectorOption(theme, fact, voices)
        }
    }

    private suspend fun taste(discovery: Float, used: Set<Long>): List<Song> =
        sessions.buildSession(engine.interpret("").withTrackCount(POOL).copy(discoveryRatio = discovery), excludedSongIds = used).tracks

    /** Sin conexión solo valen las que están de verdad en el teléfono. */
    private suspend fun remembered(ids: List<Long>, knowledge: DirectorKnowledge): List<Song> {
        val songs = musicRepository.songsByIds(ids)
        if (knowledge.isOnline) return songs
        val library = librarySongs.mapTo(HashSet()) { it.id }
        return songs.filter { song -> song.id in library || catalog.cloudSongOf(song)?.let { downloads.getLocalFileUri(it.id) } != null }
    }

    private suspend fun fromCloud(songs: List<CloudSong>, used: Set<Long>, knowledge: DirectorKnowledge, maxPerArtist: Int = 2): List<Song> {
        val originals = HashMap<Long, CloudSong>()
        val pool = songs.map { cloud -> catalog.toLocalSong(cloud).also { originals.putIfAbsent(it.id, cloud) } }
        val chosen = choose(pool, used, knowledge, maxPerArtist).mapNotNull { originals[it.id] }
        return catalog.studioVersions(chosen).map(catalog::toLocalSong)
    }

    private fun choose(pool: List<Song>, used: Set<Long>, knowledge: DirectorKnowledge, maxPerArtist: Int = 2): List<Song> {
        val profile = engine.tasteProfile()
        val trusted = knowledge.artists.mapTo(HashSet(), NaturalLanguageQueryDetector::normalize)
        val options = pool.filter { song ->
            song.id !in used && song.id !in profile.suppressedSongIds &&
                TasteAffinity.keysOf(song.artist).none { it in knowledge.avoided } &&
                !FunctionalAudioFilter.isUnwanted(song, AudioScope.SONGS, trustedArtists = trusted)
        }
        return pickSection(options, maxPerArtist)
    }

    private fun hasNetwork(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return true
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    companion object {
        const val SECTION_SIZE = 5
        const val MIN_SECTION = 3
        private const val POOL = 14
        private const val ENOUGH_TO_CHOOSE = 8
        private const val SEEDS = 5
        private const val SONGS_PER_ARTIST = 4
        private const val SAMPLE = 8
        private const val HISTORY_DAYS = 400L
        private const val HISTORY_WAIT_MS = 3_000L
        private const val ARTISTS_FROM_PROFILE = 10

        /**
         * De [options], ordenadas de mejor a peor, unas pocas: las primeras tienen ventaja pero no salen
         * siempre las mismas, y no van seguidas dos del mismo artista si se puede evitar.
         */
        fun pickSection(options: List<Song>, maxPerArtist: Int, random: Random = Random.Default): List<Song> {
            val perArtist = HashMap<String, Int>()
            val chosen = options
                .distinctBy { NaturalLanguageQueryDetector.normalize(it.title) to TasteAffinity.keysOf(it.artist).firstOrNull() }
                .take(CONSIDERED)
                .withIndex().sortedBy { it.index + random.nextFloat() * LUCK }.map { it.value }
                .filter { song -> perArtist.merge(TasteAffinity.keysOf(song.artist).firstOrNull().orEmpty(), 1, Int::plus)!! <= maxPerArtist }
                .take(SECTION_SIZE)
            val pending = chosen.mapTo(ArrayList()) { TasteAffinity.keysOf(it.artist).firstOrNull() to it }
            return buildList {
                var before: String? = null
                while (pending.isNotEmpty()) {
                    // Si de un artista queda más de la mitad, le toca ya: dejado para el final saldría seguido.
                    val pressing = pending.groupingBy { it.first }.eachCount().entries.firstOrNull { it.value * 2 > pending.size }?.key
                    val next = pending.indexOfFirst { if (pressing != null && pressing != before) it.first == pressing else it.first != before }
                    val (artist, song) = pending.removeAt(next.coerceAtLeast(0))
                    before = artist
                    add(song)
                }
            }
        }

        private const val CONSIDERED = 16
        private const val LUCK = 9f
    }
}

/** El perfil guarda los nombres en minúsculas: "zoé" se enseña como "Zoé". */
internal fun artistNameCase(name: String): String =
    if (name != name.lowercase(Locale.ROOT)) name else name.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase(Locale.ROOT) } }
