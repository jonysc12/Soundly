package com.soundly.cloud

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Servicio de catálogo, exploración, búsqueda, álbumes, playlists, artistas y Home
 * sobre InnerTube (`WEB_REMIX`) y NewPipe como respaldo.
 */
internal class CloudCatalogService(
    private val configClient: InnerTubeConfigClient,
    private val diskCache: CloudDiskCache,
    private val streamResolver: CloudStreamResolver,
    private val playbackSettings: StateFlow<CloudPlaybackSettings>,
    private val explicitSearchVideoIds: Set<String>,
) {
    private val _homeContinuation = MutableStateFlow<String?>(null)
    val homeContinuation: StateFlow<String?> = _homeContinuation.asStateFlow()

    private val audioVersionCache = ConcurrentHashMap<String, Song>()
    private val songRadioCache = ConcurrentHashMap<String, Pair<List<Song>, Long>>()

    /** La canción de la que nació cada radio: es lo que se sabe de un enlace suelto. */
    private val songRadioSeeds = ConcurrentHashMap<String, Song>()

    private fun localizedContext(): Context {
        val ctx = configClient.appContext
        return runCatching { ContextCompat.getContextForLanguage(ctx) }.getOrDefault(ctx)
    }

    private fun str(@StringRes resId: Int, vararg args: Any): String {
        val ctx = localizedContext()
        return if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
    }

    fun publishHomeContinuation(token: String?) {
        _homeContinuation.value = token
    }

    fun clearHomeContinuation() {
        _homeContinuation.value = null
    }

    private fun visibleTracks(tracks: List<Song>): List<Song> =
        if (playbackSettings.value.allowExplicit) tracks
        else tracks.filterNot { it.isExplicit || it.id in explicitSearchVideoIds }

    private fun visibleSection(section: CloudHomeSection): CloudHomeSection? {
        if (playbackSettings.value.allowExplicit) return section
        val items = section.items.filterNot { it.isExplicit }
        return if (items.isEmpty()) null else section.copy(items = items)
    }

    private fun isYouTubeUrl(text: String): Boolean =
        text.contains("youtube.com") || text.contains("youtu.be")

    suspend fun search(query: String, category: SearchCategory): List<Any> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        configClient.ensureInitialized()

        try {
            android.util.Log.d("CloudCatalogService", "Buscando en la nube: $query (${category.name})")
            val results = if (isYouTubeUrl(query)) {
                val song = streamResolver.resolveSingleUrl(query)
                visibleTracks(listOfNotNull(song))
            } else {
                performSearch(query, category)
            }
            android.util.Log.d("CloudCatalogService", "Búsqueda finalizada: ${results.size} resultados")
            results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "Error en search: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getAutoplayQueue(
        videoId: String,
        title: String,
        artist: String,
        limit: Int = 25,
    ): List<Song> = withContext(Dispatchers.IO) {
        val cleanArtist = artist.cleanYouTubeArtist()
        val queries = buildList {
            if (cleanArtist.isNotBlank()) add(cleanArtist)
            if (title.isNotBlank()) add("$title $cleanArtist".trim())
        }.distinct()
        if (queries.isEmpty()) return@withContext emptyList()

        val similars = LinkedHashMap<String, Song>()
        for (query in queries) {
            if (similars.size >= limit) break
            performSearch(query, SearchCategory.SONGS).forEach { item ->
                val song = item as? Song ?: return@forEach
                if (song.id.isBlank() || song.id == videoId) return@forEach
                if (similars.size < limit) similars.putIfAbsent(song.id, song)
            }
        }
        android.util.Log.d("CloudCatalogService", "getAutoplayQueue: ${similars.size} similares para \"$title\" ($cleanArtist)")
        similars.values.toList()
    }

    /**
     * Radio de YouTube Music de [videoId]: pistas afines a esa canción. Con sesión iniciada llega
     * además ajustada a la cuenta. Devuelve una lista vacía si no hay respuesta.
     */
    suspend fun getSongRadio(videoId: String): List<Song> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        songRadioCache[videoId]?.let { (cached, time) ->
            if (now - time < SONG_RADIO_TTL_MS) return@withContext visibleTracks(cached)
        }
        try {
            val apiKey = configClient.ensureInnerTubeConfig()
            val body = JSONObject().apply {
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
                put("enablePersistentPlaylistPanel", true)
                put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
                put("context", buildWebRemixClientContext(includeUserBlock = true, includeDesktopUserAgent = true))
            }.toString()
            val request = org.schabi.newpipe.extractor.downloader.Request(
                "POST",
                configClient.buildInnerTubeUrl("next", apiKey),
                configClient.buildWebRemixHeaders(includeAuthUser = true),
                body.toByteArray(),
                Localization.DEFAULT,
                true,
            )
            val response = configClient.downloader.execute(request, allowNext = true)
            if (response.responseCode() != 200) {
                android.util.Log.w("CloudCatalogService", "Radio de canción sin respuesta: ${response.responseCode()}")
                return@withContext emptyList()
            }
            val queue = JSONObject(response.responseBody() ?: "{}")
            if (songRadioSeeds.size >= SONG_RADIO_MAX_ENTRIES) songRadioSeeds.clear()
            SongRadioParser.seed(queue, videoId)?.let { songRadioSeeds[videoId] = it }
            val songs = SongRadioParser.parse(queue, videoId)
            if (songs.isNotEmpty()) {
                if (songRadioCache.size >= SONG_RADIO_MAX_ENTRIES) {
                    songRadioCache.entries.minByOrNull { it.value.second }?.let { songRadioCache.remove(it.key) }
                }
                songRadioCache[videoId] = songs to now
            }
            visibleTracks(songs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("CloudCatalogService", "Radio de canción no disponible: ${e.message}")
            emptyList()
        }
    }

    /**
     * Título, artista y carátula de un vídeo del que solo se tiene el identificador (un enlace). Nulo si no
     * existe o es privado.
     */
    suspend fun getSongDetails(videoId: String): Song? {
        songRadioSeeds[videoId]?.let { return it }
        getSongRadio(videoId)
        return songRadioSeeds[videoId] ?: withContext(Dispatchers.IO) { publicDetails(videoId) }
    }

    /** Un vídeo que no es de música no tiene radio: su ficha pública dice cómo se llama y de quién es. */
    private fun publicDetails(videoId: String): Song? = try {
        val page = "https://www.youtube.com/watch?v=$videoId"
        val response = configClient.downloader.get("https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(page, "UTF-8"))
        val json = if (response.responseCode() == 200) JSONObject(response.responseBody() ?: "{}") else JSONObject()
        json.optString("title").takeIf { it.isNotBlank() }?.let { title ->
            Song(
                id = videoId,
                title = title.trim(),
                artist = json.optString("author_name").cleanYouTubeArtist(),
                album = "",
                duration = "0:00",
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg",
                streamUrl = null,
                videoUrl = page,
                resultType = ResultType.VIDEO,
            )
        }
    } catch (e: Exception) {
        android.util.Log.w("CloudCatalogService", "Ficha de vídeo no disponible: ${e.message}")
        null
    }

    fun tasteShelves(seeds: List<CloudHomeItem>): Flow<CloudHomeSection> = channelFlow {
        if (seeds.isEmpty()) return@channelFlow
        configClient.ensureInitialized()
        val heard = seeds.map { it.id }.toSet()
        val gate = Semaphore(4)
        val emitLock = Mutex()

        val songSeeds = seeds
            .filter { it.type == ResultType.SONG && it.title.isNotBlank() }
            .distinctBy { it.subtitle.cleanYouTubeArtist().lowercase().ifBlank { it.id } }
            .take(4)
        val artistNames = seeds
            .map { it.subtitle.cleanYouTubeArtist() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(3)

        val jobs = buildList {
            songSeeds.forEach { seed ->
                add(launch(Dispatchers.IO) {
                    try {
                        gate.withPermit {
                            val shelf = shelfBecauseYouLike(seed, heard) ?: return@withPermit
                            emitLock.withLock { send(shelf) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("CloudCatalogService", "Fila por canción omitida: ${e.message}")
                    }
                })
            }
            artistNames.forEach { name ->
                add(launch(Dispatchers.IO) {
                    try {
                        gate.withPermit {
                            shelvesForArtist(name, heard).forEach { shelf ->
                                emitLock.withLock { send(shelf) }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("CloudCatalogService", "Filas de $name omitidas: ${e.message}")
                    }
                })
            }
        }
        jobs.joinAll()
    }

    suspend fun musicShelvesFromListening(seeds: List<CloudHomeItem>): List<CloudHomeSection> {
        val shelves = mutableListOf<CloudHomeSection>()
        tasteShelves(seeds).collect { shelves += it }
        return shelves
    }

    private suspend fun shelfBecauseYouLike(seed: CloudHomeItem, heard: Set<String>): CloudHomeSection? {
        val query = listOf(seed.title, seed.subtitle.cleanYouTubeArtist())
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (query.isBlank()) return null
        val songs = performSearch(query, SearchCategory.SONGS)
            .filterIsInstance<Song>()
            .filter { it.id.isNotBlank() && it.id !in heard && it.id != seed.id && it.resultType != ResultType.VIDEO }
            .distinctBy { it.id }
            .take(12)
        if (songs.size < 4) return null
        return CloudHomeSection(
            title = str(R.string.cloud_because_you_like, seed.title),
            items = songs.map { song ->
                CloudHomeItem(
                    id = song.id,
                    title = song.title,
                    subtitle = song.artist,
                    thumbnailUrl = song.thumbnailUrl,
                    type = ResultType.SONG,
                    videoUrl = song.videoUrl,
                )
            },
            pageName = "TASTE",
            isPersonalized = true,
        )
    }

    private suspend fun shelvesForArtist(name: String, heard: Set<String>): List<CloudHomeSection> {
        val artist = performSearch(name, SearchCategory.ARTISTS)
            .filterIsInstance<Artist>()
            .firstOrNull { it.id.startsWith("UC") }
            ?: return emptyList()
        val shelves = mutableListOf<CloudHomeSection>()
        fetchInnerTubeBrowse(
            browseId = artist.id,
            label = "TASTE_ARTIST",
            followContinuations = false,
        ) { section ->
            if (section.isVideoOrPodcastShelf()) return@fetchInnerTubeBrowse
            val music = section.items
                .filter { item ->
                    item.type == ResultType.SONG ||
                        item.type == ResultType.ALBUM ||
                        item.type == ResultType.PLAYLIST ||
                        item.type == ResultType.ARTIST
                }
                .filter { it.id !in heard }
                .distinctBy { it.id }
                .take(12)
            if (music.size < 4) return@fetchInnerTubeBrowse
            val title = tasteShelfTitle(section.title, name)
            val existing = shelves.indexOfFirst { it.title.equals(title, ignoreCase = true) }
            if (existing < 0) {
                shelves += CloudHomeSection(title, music, "TASTE", isPersonalized = true)
            } else {
                val merged = (shelves[existing].items + music).distinctBy { it.id }.take(12)
                shelves[existing] = shelves[existing].copy(items = merged)
            }
        }
        return shelves.take(4)
    }

    private fun tasteShelfTitle(raw: String, artist: String): String {
        val title = raw.lowercase()
        return when {
            title.contains("álbum") || title.contains("album") ||
                title.contains("sencillo") || title.contains("single") ||
                title.contains("lanzamiento") || title.contains("release") -> str(R.string.cloud_new_from_artist, artist)
            title.contains("playlist") || title.contains("lista") ||
                title.contains("featured") || title.contains("aparece") -> str(R.string.cloud_playlists_with_artist, artist)
            title.contains("fan") || title.contains("similar") ||
                title.contains("parecid") || title.contains("también") ||
                title.contains("tambien") || title.contains("oyente") -> str(R.string.cloud_similar_to_artist, artist)
            title.contains("canción") || title.contains("cancion") ||
                title.contains("song") || title.contains("popular") ||
                title.contains("top") || title.contains("escuchad") -> str(R.string.cloud_more_from_artist, artist)
            else -> "$raw · $artist"
        }
    }

    private fun CloudHomeSection.isVideoOrPodcastShelf(): Boolean {
        val title = this.title.lowercase()
        if (listOf("video", "vídeo", "podcast", "episodio", "episode", "noticias", "trailer").any { title.contains(it) }) {
            return true
        }
        if (items.isEmpty()) return false
        val videos = items.count { it.type == ResultType.VIDEO }
        return videos > 0 && videos * 2 >= items.size
    }

    suspend fun getSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        configClient.ensureInitialized()
        try {
            ServiceList.YouTube.getSuggestionExtractor().suggestionList(query)
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "Error getting suggestions: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun resolveAudioVersion(song: Song): Song = withContext(Dispatchers.IO) {
        if (!playbackSettings.value.preferStudio || song.resultType != ResultType.VIDEO) return@withContext song
        val cacheKey = "${song.id}|${playbackSettings.value.allowExplicit}"
        audioVersionCache[cacheKey]?.let { return@withContext it }

        val cleanTitle = song.title
            .replace(Regex("(?i)\\s*[\\[\\(](official|video|audio|lyrics?|visualizer|remaster(ed)?|feat\\.?|ft\\.?)[^\\]\\)]*[\\]\\)]"), "")
            .trim()
        val cleanArtist = song.artist.cleanYouTubeArtist().replace(Regex("(?i)vevo$"), "").trim()
        if (cleanTitle.isBlank()) return@withContext song

        configClient.ensureInitialized()
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        val candidates = runCatching {
            performSearch(query, SearchCategory.SONGS).filterIsInstance<Song>()
        }.getOrDefault(emptyList())

        val wantedTitle = cleanTitle.normalizeLookup()
        val wantedArtist = cleanArtist.normalizeLookup()
        val best = candidates.mapNotNull { candidate ->
            if (candidate.id == song.id) return@mapNotNull null
            val candTitle = candidate.title.normalizeLookup()
            val candArtist = candidate.artist.normalizeLookup()
            if (!containsNormalizedMatch(candTitle, wantedTitle)) return@mapNotNull null
            val artistMatch = wantedArtist.isBlank() || containsNormalizedMatch(candArtist, wantedArtist)
            if (!artistMatch) return@mapNotNull null

            val durationDiff = if (song.durationSeconds > 0 && candidate.durationSeconds > 0) {
                kotlin.math.abs(song.durationSeconds - candidate.durationSeconds)
            } else 0L
            var score = 100
            if (candTitle == wantedTitle) score += 40
            if (candArtist == wantedArtist) score += 30
            if (durationDiff <= 5) score += 30
            else if (durationDiff <= 15) score += 15
            else if (durationDiff > 45) score -= 50
            candidate to score
        }.maxByOrNull { it.second }?.first

        val resolved = best?.copy(
            album = song.album.ifBlank { best.album },
            thumbnailUrl = song.thumbnailUrl.ifBlank { best.thumbnailUrl },
        ) ?: song
        if (resolved !== song) audioVersionCache[cacheKey] = resolved
        resolved
    }

    suspend fun resolveAlbumAudio(tracks: List<Song>): List<Song> {
        if (!playbackSettings.value.preferStudio || tracks.none { it.resultType == ResultType.VIDEO }) return tracks
        val gate = Semaphore(4)
        return coroutineScope {
            tracks.map { track ->
                async {
                    if (track.resultType == ResultType.VIDEO && track.streamUrl?.startsWith("file:") != true) {
                        gate.withPermit { resolveAudioVersion(track) }
                    } else track
                }
            }.awaitAll()
        }
    }

    private fun performSearch(query: String, category: SearchCategory): List<Any> {
        configClient.ensureInitialized()
        return try {
            val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf(category.filter), "music")
            extractor.fetchPage()
            val searchInfo = SearchInfo.getInfo(extractor)

            android.util.Log.d("CloudCatalogService", "Items relacionados encontrados: ${searchInfo.relatedItems.size}")

            searchInfo.relatedItems.mapNotNull { item ->
                when (item) {
                    is StreamInfoItem -> {
                        val isOfficialSong = item.uploaderName?.endsWith(" - Topic", ignoreCase = true) == true ||
                            item.thumbnails.any { it.width == it.height }
                        val bestThumb = item.thumbnails.find { it.width == it.height }
                            ?: item.thumbnails.maxByOrNull { it.height * it.width }
                        val thumbUrl = bestThumb?.url?.forceSquareHighRes() ?: ""

                        Song(
                            id = item.url.substringAfter("v=").substringBefore("&"),
                            title = (item.name ?: str(R.string.untitled)).trim(),
                            artist = (item.uploaderName ?: str(R.string.unknown)).cleanYouTubeArtist(),
                            album = "",
                            duration = item.duration.toMinSec(),
                            thumbnailUrl = thumbUrl,
                            streamUrl = null,
                            videoUrl = item.url,
                            durationSeconds = item.duration,
                            resultType = if (category == SearchCategory.SONGS || isOfficialSong) ResultType.SONG else ResultType.VIDEO,
                        )
                    }
                    is ChannelInfoItem -> {
                        val count = item.streamCount.toInt()
                        Artist(
                            id = item.url.substringAfterLast("/"),
                            name = item.name ?: str(R.string.unknown),
                            thumbnailUrl = item.thumbnails.maxByOrNull { it.height * it.width }?.url ?: "",
                            url = item.url,
                            songCount = count.coerceAtLeast(0),
                            albumCount = 0,
                        )
                    }
                    is PlaylistInfoItem -> {
                        val count = item.streamCount.toInt()
                        if (category == SearchCategory.ALBUMS) {
                            Album(
                                id = item.url.substringAfter("list="),
                                title = item.name ?: str(R.string.untitled),
                                artist = item.uploaderName ?: str(R.string.unknown),
                                thumbnailUrl = item.thumbnails.maxByOrNull { it.height * it.width }?.url ?: "",
                                songCount = count.coerceAtLeast(0),
                            )
                        } else {
                            Playlist(
                                id = item.url.substringAfter("list="),
                                title = item.name ?: str(R.string.untitled),
                                uploader = item.uploaderName ?: str(R.string.unknown),
                                thumbnailUrl = item.thumbnails.maxByOrNull { it.height * it.width }?.url ?: "",
                                songCount = count.coerceAtLeast(0),
                            )
                        }
                    }
                    else -> null
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "Error performSearch: ${e.message}", e)
            emptyList()
        }
    }

    private fun buildWebRemixClientContext(includeUserBlock: Boolean = false, includeDesktopUserAgent: Boolean = false): JSONObject {
        val downloader = configClient.downloader
        val locale = Locale.getDefault()
        val visitorId = downloader.getVisitorData()
        return JSONObject().apply {
            put("client", JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", downloader.getClientVersion())
                put("hl", locale.language.ifBlank { "es" })
                put("gl", locale.country.ifBlank { "MX" })
                visitorId?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) }
                if (includeDesktopUserAgent) {
                    put("userAgent", InnerTubeConfigClient.WEB_USER_AGENT)
                }
            })
            if (includeUserBlock) {
                put("user", JSONObject().apply {
                    put("enableSafetyMode", false)
                    put("lockedSafetyMode", false)
                    downloader.getDataSyncId()?.takeIf { it.isNotBlank() }?.let { put("onBehalfOfUser", it) }
                })
            }
        }
    }

    private fun extractFirstTrackShelfContentsAndExtras(
        sectionListArr: JSONArray,
        uploader: String,
        albumTitle: String,
        headerArt: String = "",
    ): Pair<List<Song>, List<CloudHomeSection>> {
        val songs = mutableListOf<Song>()
        val sections = mutableListOf<CloudHomeSection>()
        var foundTrackShelf = false
        var trackShelfIndex = -1

        fun contentsOf(shelf: JSONObject?): JSONArray? =
            shelf?.optJSONArray("contents") ?: shelf?.optJSONArray("items")

        for (i in 0 until sectionListArr.length()) {
            val sectionItem = sectionListArr.optJSONObject(i) ?: continue
            val shelf = sectionItem.optJSONObject("musicPlaylistShelfRenderer")
                ?: sectionItem.optJSONObject("musicShelfRenderer")
                ?: sectionItem.optJSONObject("itemSectionRenderer")
            val contentsArr = contentsOf(shelf) ?: continue
            if (contentsArr.length() == 0) continue
            val extractedSongs = extractSongsFromItemsArray(contentsArr, uploader, albumTitle, headerArt, forceSongType = true)
            if (extractedSongs.isNotEmpty()) {
                songs.addAll(extractedSongs)
                foundTrackShelf = true
                trackShelfIndex = i
                break
            }
        }

        if (!foundTrackShelf) {
            for (i in 0 until sectionListArr.length()) {
                val sectionItem = sectionListArr.optJSONObject(i) ?: continue
                val candidate = sectionItem.optJSONObject("musicCarouselShelfRenderer")
                    ?: sectionItem.optJSONObject("gridRenderer")
                    ?: continue
                val contentsArr = contentsOf(candidate) ?: continue
                if (contentsArr.length() == 0) continue
                val extractedSongs = extractSongsFromItemsArray(contentsArr, uploader, albumTitle, headerArt, forceSongType = true)
                if (extractedSongs.isNotEmpty()) {
                    songs.addAll(extractedSongs)
                    trackShelfIndex = i
                    break
                }
            }
        }

        for (i in 0 until sectionListArr.length()) {
            if (i == trackShelfIndex) continue
            val sectionItem = sectionListArr.optJSONObject(i) ?: continue
            val shelfPlaylist = sectionItem.optJSONObject("musicPlaylistShelfRenderer")
            val shelf = sectionItem.optJSONObject("musicShelfRenderer")
            val carousel = sectionItem.optJSONObject("musicCarouselShelfRenderer")
            val grid = sectionItem.optJSONObject("gridRenderer")
            val itemSection = sectionItem.optJSONObject("itemSectionRenderer")

            val targetObj = shelfPlaylist ?: shelf ?: carousel ?: grid ?: itemSection ?: sectionItem
            val sec = parseSection("ALBUM_SECTION", targetObj) ?: continue
            if (sec.title.isBlank() || sec.items.isEmpty()) continue
            val normTitle = sec.title.trim().lowercase()
            val isTrackList = normTitle == "canciones" || normTitle == "tracks" || normTitle == "songs" ||
                normTitle == albumTitle.trim().lowercase()
            if (isTrackList) continue
            val isVideoSection = sec.items.all { it.type == ResultType.VIDEO } ||
                normTitle.contains("video") || normTitle.contains("vídeo")
            if (isVideoSection) continue
            sections.add(sec)
        }
        return songs to sections
    }

    private fun extractSectionListContentsArray(json: JSONObject): JSONArray? {
        json.optJSONObject("contents")
            ?.optJSONObject("twoColumnBrowseResultsRenderer")
            ?.optJSONObject("secondaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")?.let { if (it.length() > 0) return it }

        val tabs = json.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
        if (tabs != null) {
            for (ti in 0 until tabs.length()) {
                val tab = tabs.optJSONObject(ti)?.optJSONObject("tabRenderer") ?: continue
                val contents = tab.optJSONObject("content")
                    ?.optJSONObject("sectionListRenderer")
                    ?.optJSONArray("contents")
                if (contents != null && contents.length() > 0) return contents
            }
        }

        json.optJSONObject("contents")
            ?.optJSONObject("twoColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")?.let { t ->
                for (ti in 0 until t.length()) {
                    val tab = t.optJSONObject(ti)?.optJSONObject("tabRenderer") ?: continue
                    val contents = tab.optJSONObject("content")
                        ?.optJSONObject("sectionListRenderer")
                        ?.optJSONArray("contents")
                    if (contents != null && contents.length() > 0) return contents
                }
            }

        json.optJSONObject("contents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")?.let { if (it.length() > 0) return it }

        json.optJSONObject("continuationContents")
            ?.optJSONObject("sectionListContinuationData")
            ?.optJSONArray("contents")?.let { if (it.length() > 0) return it }

        val secListObj = findValueRecursive(json, "sectionListRenderer") as? JSONObject
        secListObj?.optJSONArray("contents")?.let { if (it.length() > 0) return it }

        return null
    }

    suspend fun getAlbumDetail(id: String, title: String, uploader: String): AlbumDetailUiState {
        val detail = getRawAlbumDetail(id, title, uploader)
        return detail.copy(
            songs = visibleTracks(detail.songs),
            sections = detail.sections.mapNotNull(::visibleSection),
        )
    }

    private suspend fun getRawAlbumDetail(id: String, title: String, uploader: String): AlbumDetailUiState =
        withContext(Dispatchers.IO) {
            configClient.ensureInitialized()
            var cleanId = when {
                id.contains("list=") -> id.substringAfter("list=").substringBefore("&")
                id.startsWith("http") -> id.substringAfter("list=", "").substringBefore("&").ifEmpty { id }
                else -> id
            }.trim()
            if (cleanId.isBlank() && title.isNotBlank()) {
                val foundAlbum = runCatching {
                    performSearch(listOf(title, uploader).filter { it.isNotBlank() }.joinToString(" "), SearchCategory.ALBUMS)
                        .filterIsInstance<Album>()
                        .firstOrNull()
                }.getOrNull()
                if (foundAlbum != null && foundAlbum.id.isNotBlank()) {
                    cleanId = foundAlbum.id
                }
            }
            val cacheKey = cleanId.ifBlank { "${title.lowercase()}|${uploader.lowercase()}" }
            diskCache.albumDetailCache[cacheKey]?.let { (cached, time) ->
                if (System.currentTimeMillis() - time < CloudDiskCache.DETAIL_CACHE_TTL_MS) return@withContext cached
            }

            try {
                val allSongs = mutableListOf<Song>()
                val sections = mutableListOf<CloudHomeSection>()
                var headerArt = ""

                val isInnerTubeAlbum = cleanId.startsWith("MPREb_") ||
                    cleanId.startsWith("FEmusic_") ||
                    cleanId.startsWith("VL") ||
                    cleanId.startsWith("OLAK5uy_") ||
                    cleanId.length > 15
                if (isInnerTubeAlbum) {
                    val apiKey = configClient.ensureInnerTubeConfig()
                    if (apiKey.isNullOrBlank()) {
                        android.util.Log.w("CloudCatalogService", "getAlbumDetail: sin InnerTube API key; usando fallback NewPipe")
                    } else {
                        try {
                            val contextObj = buildWebRemixClientContext(includeUserBlock = false)
                            val requestHeaders = configClient.buildWebRemixHeaders(includeAuthUser = false)
                            val browsePayloadId = if (cleanId.startsWith("OLAK5uy_") || cleanId.startsWith("PL")) {
                                "VL$cleanId"
                            } else {
                                cleanId
                            }
                            var currentContinuation: String? = null
                            var pageCount = 0
                            var consecutiveEmptyPages = 0
                            val seenSectionTitles = mutableSetOf<String>()

                            do {
                                val body = JSONObject().apply {
                                    if (currentContinuation != null) put("continuation", currentContinuation)
                                    else put("browseId", browsePayloadId)
                                    put("context", contextObj)
                                }.toString()

                                val extraParams = if (currentContinuation != null) {
                                    mapOf("continuation" to currentContinuation, "ctoken" to currentContinuation)
                                } else {
                                    emptyMap()
                                }
                                val requestUrl = configClient.buildInnerTubeUrl("browse", apiKey, extraParams)
                                val request = org.schabi.newpipe.extractor.downloader.Request(
                                    "POST",
                                    requestUrl,
                                    requestHeaders,
                                    body.toByteArray(),
                                    Localization.DEFAULT,
                                    true,
                                )

                                val response = configClient.downloader.execute(request)
                                if (response.responseCode() == 200) {
                                    val json = JSONObject(response.responseBody() ?: "{}")
                                    if (headerArt.isBlank()) headerArt = extractAlbumHeaderArt(json)
                                    var newSongsThisPage: List<Song> = emptyList()
                                    var newSectionsThisPage: List<CloudHomeSection> = emptyList()

                                    val sectionListContents = extractSectionListContentsArray(json)
                                    if (sectionListContents != null && sectionListContents.length() > 0) {
                                        val (songs, secs) = extractFirstTrackShelfContentsAndExtras(
                                            sectionListContents,
                                            uploader,
                                            title,
                                            headerArt,
                                        )
                                        newSongsThisPage = songs
                                        newSectionsThisPage = secs
                                    }

                                    if (newSongsThisPage.isEmpty()) {
                                        newSongsThisPage = parsePlaylistDetailJson(json, uploader, title, headerArt, forceSongType = true)
                                    }

                                    if (newSongsThisPage.isNotEmpty()) {
                                        allSongs.addAll(newSongsThisPage)
                                        consecutiveEmptyPages = 0
                                    } else {
                                        consecutiveEmptyPages++
                                    }

                                    val seenIdsThisPage = HashSet<String>(allSongs.size)
                                    val uniqueSongs = allSongs.filter { seenIdsThisPage.add(it.id) }
                                    if (uniqueSongs.size != allSongs.size) {
                                        allSongs.clear()
                                        allSongs.addAll(uniqueSongs)
                                    }

                                    newSectionsThisPage.forEach { sec ->
                                        val normalizedTitle = sec.title.trim().lowercase()
                                        val isTrackTitle = normalizedTitle == "canciones" ||
                                            normalizedTitle == "tracks" ||
                                            normalizedTitle == "songs" ||
                                            normalizedTitle == title.trim().lowercase()
                                        if (sec.title.isNotBlank() &&
                                            sec.items.isNotEmpty() &&
                                            !isTrackTitle &&
                                            seenSectionTitles.add(normalizedTitle)
                                        ) {
                                            sections.add(sec)
                                        }
                                    }

                                    if (consecutiveEmptyPages >= 3) break
                                    currentContinuation = findPlaylistContinuationToken(json)
                                } else {
                                    break
                                }
                                pageCount++
                            } while (currentContinuation != null && pageCount < 200 && consecutiveEmptyPages < 3)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e("CloudCatalogService", "Error en getAlbumDetail InnerTube: ${e.message}", e)
                        }
                    }
                }

                if (allSongs.isEmpty()) {
                    android.util.Log.w("CloudCatalogService", "Album: InnerTube no devolvió tracks, fallback a NewPipe getPlaylistDetail")
                    allSongs.addAll(getRawPlaylistDetail(id, title, uploader))
                }

                AlbumDetailUiState(
                    title = title,
                    artist = uploader,
                    thumbnailUrl = headerArt.ifBlank { allSongs.firstOrNull()?.thumbnailUrl ?: "" },
                    songs = allSongs.distinctBy { it.id },
                    sections = sections,
                ).also { result ->
                    if (result.songs.isNotEmpty()) {
                        diskCache.albumDetailCache[cacheKey] = result to System.currentTimeMillis()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CloudCatalogService", "Error fatal getAlbumDetail: ${e.message}", e)
                AlbumDetailUiState(title = title, artist = uploader, songs = emptyList())
            }
        }

    suspend fun getPlaylistDetail(
        id: String,
        title: String,
        uploader: String,
        onPage: (suspend (List<Song>) -> Unit)? = null,
    ): List<Song> {
        val publish: (suspend (List<Song>) -> Unit)? = if (onPage == null) null else { tracks ->
            onPage(visibleTracks(tracks))
        }
        return visibleTracks(getRawPlaylistDetail(id, title, uploader, publish))
    }

    internal suspend fun getRawPlaylistDetail(
        id: String,
        title: String,
        uploader: String,
        onPage: (suspend (List<Song>) -> Unit)? = null,
        bypassCache: Boolean = false,
    ): List<Song> = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        val cleanId = when {
            id.contains("list=") -> id.substringAfter("list=").substringBefore("&")
            id.startsWith("http") -> id.substringAfter("list=", "").substringBefore("&").ifEmpty { id }
            else -> id
        }
        val cacheKey = CloudDiskCache.cleanPlaylistId(cleanId)

        if (!bypassCache) {
            diskCache.playlistDetailCache[cacheKey]?.let { (cached, time) ->
                if (System.currentTimeMillis() - time < CloudDiskCache.DETAIL_CACHE_TTL_MS) return@withContext cached
            }
        }

        try {
            val allSongs = mutableListOf<Song>()
            var headerArt = ""

            val isInnerTubePlaylist = cleanId.startsWith("MPREb_") ||
                cleanId.startsWith("FEmusic_") ||
                cleanId.startsWith("VL") ||
                cleanId.startsWith("OLAK5uy_") ||
                cleanId.startsWith("PL") ||
                cleanId.length > 15
            if (isInnerTubePlaylist) {
                val apiKey = configClient.ensureInnerTubeConfig()
                if (apiKey.isNullOrBlank()) {
                    android.util.Log.w("CloudCatalogService", "getPlaylistDetail: sin InnerTube API key; usando fallback NewPipe")
                } else {
                    try {
                        val contextObj = buildWebRemixClientContext(includeUserBlock = false)
                        val requestHeaders = configClient.buildWebRemixHeaders(includeAuthUser = false)
                        val browsePayloadId = if (cleanId.startsWith("PL") || cleanId.startsWith("OLAK5uy_")) {
                            "VL$cleanId"
                        } else {
                            cleanId
                        }
                        var currentContinuation: String? = null
                        var pageCount = 0
                        var consecutiveEmptyPages = 0

                        do {
                            val body = JSONObject().apply {
                                if (currentContinuation != null) put("continuation", currentContinuation)
                                else put("browseId", browsePayloadId)
                                put("context", contextObj)
                            }.toString()

                            val extraParams = if (currentContinuation != null) {
                                mapOf("continuation" to currentContinuation, "ctoken" to currentContinuation)
                            } else {
                                emptyMap()
                            }
                            val requestUrl = configClient.buildInnerTubeUrl("browse", apiKey, extraParams)
                            val request = org.schabi.newpipe.extractor.downloader.Request(
                                "POST",
                                requestUrl,
                                requestHeaders,
                                body.toByteArray(),
                                Localization.DEFAULT,
                                true,
                            )

                            val response = configClient.downloader.execute(request)
                            if (response.responseCode() == 200) {
                                val json = JSONObject(response.responseBody() ?: "{}")
                                if (headerArt.isBlank()) headerArt = extractAlbumHeaderArt(json)
                                val parsedSongs = parsePlaylistDetailJson(json, uploader, title, headerArt)
                                val previousCount = allSongs.size
                                if (parsedSongs.isNotEmpty()) {
                                    diskCache.registerKnownVideoIds(parsedSongs.map { it.id })
                                    val pageSetIds = diskCache.playlistSetVideoIdsCache.getOrPut(cacheKey) { ConcurrentHashMap() }
                                    parsedSongs.forEach { song ->
                                        val svid = song.setVideoId
                                        if (song.id.isNotBlank() && !svid.isNullOrBlank()) {
                                            pageSetIds[song.id] = svid
                                        }
                                    }
                                    allSongs.addAll(parsedSongs)
                                    consecutiveEmptyPages = 0
                                } else {
                                    consecutiveEmptyPages++
                                }

                                val seenIdsThisPage = HashSet<String>(allSongs.size)
                                val uniqueSongs = allSongs.filter { seenIdsThisPage.add(it.id) }
                                if (uniqueSongs.size != allSongs.size) {
                                    allSongs.clear()
                                    allSongs.addAll(uniqueSongs)
                                }

                                if (onPage != null && allSongs.size > previousCount) {
                                    onPage(allSongs.toList())
                                }

                                if (consecutiveEmptyPages >= 3) break
                                currentContinuation = findPlaylistContinuationToken(json)
                            } else {
                                break
                            }
                            pageCount++
                        } while (currentContinuation != null && pageCount < 500 && consecutiveEmptyPages < 3)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("CloudCatalogService", "Error en InnerTube direct playlist detail: ${e.message}")
                    }
                }
            }

            // Fallback NewPipe Extractor
            if (allSongs.isEmpty()) {
                try {
                    val playlistUrl = when {
                        cleanId.startsWith("http") -> cleanId
                        cleanId.startsWith("MPREb_") -> "https://www.youtube.com/playlist?list=${cleanId.replace("MPREb_", "VL")}"
                        else -> "https://www.youtube.com/playlist?list=$cleanId"
                    }
                    val extractor = ServiceList.YouTube.getPlaylistExtractor(playlistUrl)
                    extractor.fetchPage()
                    var currentPage = extractor.initialPage
                    fun collect(items: List<Any>) {
                        items.forEach { item ->
                            if (item is StreamInfoItem) {
                                allSongs.add(
                                    Song(
                                        id = item.url.substringAfter("v=").substringBefore("&"),
                                        title = (item.name ?: str(R.string.untitled)).trim(),
                                        artist = (item.uploaderName ?: uploader).cleanYouTubeArtist(),
                                        album = title,
                                        duration = item.duration.toMinSec(),
                                        thumbnailUrl = item.thumbnails.maxByOrNull { it.height * it.width }?.url ?: "",
                                        streamUrl = null,
                                        videoUrl = item.url,
                                        durationSeconds = item.duration,
                                        resultType = ResultType.SONG,
                                    )
                                )
                            }
                        }
                    }
                    collect(currentPage.items)
                    var safetyCounter = 0
                    while (currentPage.hasNextPage() && allSongs.size < 1000 && safetyCounter < 20) {
                        try {
                            currentPage = extractor.getPage(currentPage.nextPage)
                            collect(currentPage.items)
                            safetyCounter++
                        } catch (_: Exception) {
                            break
                        }
                    }
                    if (onPage != null && allSongs.isNotEmpty()) {
                        onPage(allSongs.filter { it.id.isNotBlank() }.distinctBy { it.id })
                    }
                } catch (e: Exception) {
                    android.util.Log.w("CloudCatalogService", "NewPipe extractor falló para $cleanId: ${e.message}")
                }
            }

            if (allSongs.isEmpty()) {
                try {
                    val browsePayloadId = if (cleanId.startsWith("MPREb_")) cleanId.replace("MPREb_", "VL") else cleanId
                    val unknownLabel = str(R.string.unknown)
                    fetchInnerTubeBrowse(browsePayloadId, "PLAYLIST_FALLBACK", null, null, 0) { section ->
                        section.items.forEach { item ->
                            val songArtist = if (item.subtitle.isNotBlank() && item.subtitle != "Desconocido" && item.subtitle != unknownLabel) item.subtitle else uploader
                            val videoId = item.id
                            allSongs.add(
                                Song(
                                    id = videoId,
                                    title = item.title,
                                    artist = songArtist,
                                    album = title,
                                    duration = "0:00",
                                    thumbnailUrl = item.thumbnailUrl.ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                                    streamUrl = null,
                                    videoUrl = if (item.videoUrl.isNotEmpty()) item.videoUrl else "https://www.youtube.com/watch?v=$videoId",
                                    isExplicit = item.isExplicit,
                                    resultType = ResultType.SONG,
                                )
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }

            allSongs.distinctBy { it.id }.also { result ->
                if (result.isNotEmpty()) {
                    diskCache.registerKnownVideoIds(result.map { it.id })
                    val setIds = ConcurrentHashMap<String, String>()
                    result.forEach { song ->
                        val svid = song.setVideoId
                        if (song.id.isNotBlank() && !svid.isNullOrBlank()) {
                            setIds[song.id] = svid
                        }
                    }
                    if (setIds.isNotEmpty()) {
                        diskCache.playlistSetVideoIdsCache[cacheKey] = setIds
                    }
                    diskCache.playlistDetailCache[cacheKey] = result to System.currentTimeMillis()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "Error crítico en getPlaylistDetail para ID $id: ${e.message}", e)
            emptyList()
        }
    }

    fun getPlaylistDetailFlow(id: String, title: String, uploader: String): Flow<List<Song>> = channelFlow {
        var lastEmittedCount = -1
        val finalList = getPlaylistDetail(id, title, uploader) { snapshot ->
            if (snapshot.size != lastEmittedCount) {
                lastEmittedCount = snapshot.size
                send(snapshot)
            }
        }
        if (finalList.size != lastEmittedCount && finalList.isNotEmpty()) {
            send(finalList)
        }
    }

    suspend fun getArtistDetail(artist: Artist): ArtistDetailUiState? = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        try {
            val resolvedArtist = if (artist.id.startsWith("UC") || artist.url.contains("/channel/")) artist else {
                val matches = search(artist.name, SearchCategory.ARTISTS).filterIsInstance<Artist>()
                matches.firstOrNull { it.name.equals(artist.name, ignoreCase = true) }
                    ?: matches.firstOrNull()
                    ?: artist
            }
            val songs = mutableListOf<Song>()
            val albums = mutableListOf<Album>()
            val playlists = mutableListOf<Playlist>()
            val videos = mutableListOf<Song>()
            val singles = mutableListOf<Album>()
            val allSections = mutableListOf<CloudHomeSection>()
            val seenSectionTitles = mutableSetOf<String>()

            var name = resolvedArtist.name
            var avatarUrl = resolvedArtist.thumbnailUrl
            var bannerUrl = ""
            var description = ""
            var subscriberCount = ""

            fun extractArtistMetaFromJson(json: JSONObject) {
                val header = findValueRecursive(json, "musicImmersiveHeaderRenderer") as? JSONObject
                    ?: findValueRecursive(json, "musicVisualHeaderRenderer") as? JSONObject
                    ?: findValueRecursive(json, "header") as? JSONObject

                if (header != null) {
                    val thumb = findThumbnailUrlRecursive(header)
                    if (thumb.isNotEmpty()) avatarUrl = thumb

                    val titleRuns = header.optJSONObject("title")?.optJSONArray("runs")
                    if (titleRuns != null && titleRuns.length() > 0) {
                        val t = titleRuns.optJSONObject(0)?.optString("text")
                        if (!t.isNullOrBlank()) name = t
                    } else {
                        val simple = findStringRecursive(header, "title") ?: findStringRecursive(header, "name")
                        if (!simple.isNullOrBlank()) name = simple
                    }

                    val desc = findStringRecursive(header, "description")
                    if (!desc.isNullOrBlank()) description = desc

                    val subs = findStringRecursive(header, "subscriberCountText")
                        ?: findValueRecursive(header, "subscriberCountText")?.let { extractRunsText(it) }
                    if (!subs.isNullOrBlank()) subscriberCount = subs
                }

                val banners = findValueRecursive(json, "thumbnails") as? JSONArray
                if (banners != null && banners.length() > 0) {
                    val w = findStringRecursive(json, "banner") ?: findStringRecursive(json, "bannerUrl")
                    if (!w.isNullOrBlank()) bannerUrl = w
                    else {
                        val wideThumb = mutableListOf<Pair<Int, String>>()
                        for (i in 0 until banners.length()) {
                            val t = banners.optJSONObject(i) ?: continue
                            val url = t.optString("url") ?: continue
                            val w2 = t.optInt("width", 0)
                            if (w2 > 600) wideThumb.add(w2 to url)
                        }
                        if (wideThumb.isNotEmpty()) {
                            bannerUrl = wideThumb.maxByOrNull { it.first }?.second ?: ""
                        }
                    }
                }

                val fallbackBanner = findAllStringsRecursive(json, "url").filter {
                    it.contains("yt3.ggpht") || it.contains("googleusercontent") || it.contains("banner")
                }.maxByOrNull { it.length }
                if (bannerUrl.isBlank() && !fallbackBanner.isNullOrBlank()) bannerUrl = fallbackBanner
            }

            fun classifySectionIntoTypedLists(section: CloudHomeSection) {
                val sTitle = section.title.lowercase()
                val isSingleSection = sTitle.contains("single") || Regex("\\bep(s)?\\b").containsMatchIn(sTitle) || sTitle.contains("sencillo")
                val isAlbumSection = sTitle.contains("álbum") || sTitle.contains("album") || sTitle.contains("lanzamiento")

                fun addRelease(item: CloudHomeItem) {
                    val album = Album(
                        id = item.id,
                        title = item.title,
                        artist = if (item.subtitle.isNotBlank()) item.subtitle else name,
                        thumbnailUrl = item.thumbnailUrl,
                        songCount = 0,
                    )
                    if (isSingleSection) singles.add(album) else albums.add(album)
                }

                section.items.forEach { item ->
                    if (item.isExplicit && !playbackSettings.value.allowExplicit) return@forEach
                    val videoUrl = if (item.videoUrl.isNotEmpty()) item.videoUrl else "https://www.youtube.com/watch?v=${item.id}"
                    when (item.type) {
                        ResultType.SONG -> songs.add(
                            Song(
                                id = item.id,
                                title = item.title,
                                artist = if (item.subtitle.isNotBlank()) item.subtitle else name,
                                album = "",
                                duration = "0:00",
                                thumbnailUrl = item.thumbnailUrl,
                                streamUrl = null,
                                videoUrl = videoUrl,
                                resultType = ResultType.SONG,
                            )
                        )
                        ResultType.VIDEO -> videos.add(
                            Song(
                                id = item.id,
                                title = item.title,
                                artist = if (item.subtitle.isNotBlank()) item.subtitle else name,
                                album = if (sTitle.contains("actuaci") || sTitle.contains("live") || sTitle.contains("directo")) {
                                    str(R.string.cloud_live_performance)
                                } else str(R.string.cloud_video),
                                duration = "0:00",
                                thumbnailUrl = item.thumbnailUrl,
                                streamUrl = null,
                                videoUrl = videoUrl,
                                resultType = ResultType.VIDEO,
                            )
                        )
                        ResultType.ALBUM -> addRelease(item)
                        ResultType.PLAYLIST -> {
                            if (isSingleSection || isAlbumSection) {
                                addRelease(item)
                            } else {
                                playlists.add(
                                    Playlist(
                                        id = item.id,
                                        title = item.title,
                                        uploader = if (item.subtitle.isNotBlank()) item.subtitle else name,
                                        thumbnailUrl = item.thumbnailUrl,
                                        songCount = 0,
                                    )
                                )
                            }
                        }
                        ResultType.ARTIST -> Unit
                    }
                }
            }

            val artistBrowseId = when {
                resolvedArtist.id.isNotEmpty() && (resolvedArtist.id.startsWith("UC") || resolvedArtist.id.startsWith("FE") || resolvedArtist.id.startsWith("FEmusic_")) -> resolvedArtist.id
                resolvedArtist.url.contains("/channel/") -> resolvedArtist.url.substringAfter("/channel/").substringBefore("?").substringBefore("/")
                else -> ""
            }

            if (artistBrowseId.isNotEmpty()) {
                val apiKey = configClient.ensureInnerTubeConfig()
                if (apiKey.isNullOrBlank()) {
                    android.util.Log.w("CloudCatalogService", "getArtistDetail: sin InnerTube API key; usando fallback NewPipe")
                } else {
                    try {
                        val contextObj = buildWebRemixClientContext(includeUserBlock = true, includeDesktopUserAgent = true)
                        val requestHeaders = configClient.buildWebRemixHeaders(includeAuthUser = false)
                        var currentContinuation: String? = null
                        var pageCount = 0
                        var consecutiveEmptyPages = 0

                        do {
                            val body = JSONObject().apply {
                                if (currentContinuation != null) {
                                    put("continuation", currentContinuation)
                                } else {
                                    put("browseId", artistBrowseId)
                                }
                                put("context", contextObj)
                            }.toString()

                            val request = org.schabi.newpipe.extractor.downloader.Request(
                                "POST",
                                configClient.buildInnerTubeUrl("browse", apiKey),
                                requestHeaders,
                                body.toByteArray(),
                                Localization.DEFAULT,
                                true,
                            )

                            val response = configClient.downloader.execute(request)
                            if (response.responseCode() == 200) {
                                val json = JSONObject(response.responseBody() ?: "{}")
                                if (pageCount == 0) extractArtistMetaFromJson(json)

                                val results = mutableListOf<JSONObject>()
                                extractRenderersDeeply(json, results)

                                var sectionsThisPage = 0
                                results.forEach { obj ->
                                    parseSection("ARTIST_INNERTUBE", obj)?.let { sec ->
                                        val normalizedTitle = sec.title.trim().lowercase()
                                        if (sec.title.isNotBlank() && sec.items.isNotEmpty() && seenSectionTitles.add(normalizedTitle)) {
                                            allSections.add(sec)
                                            sectionsThisPage++
                                            classifySectionIntoTypedLists(sec)
                                        }
                                    }
                                }

                                if (sectionsThisPage == 0) consecutiveEmptyPages++ else consecutiveEmptyPages = 0
                                if (consecutiveEmptyPages >= 3) break

                                val nextCont = findPlaylistContinuationToken(json)
                                currentContinuation = nextCont ?: findContinuationToken(json)

                                if (nextCont == null && currentContinuation == null) {
                                    val deepActions = json.optJSONArray("onResponseReceivedActions")
                                    if (deepActions != null && deepActions.length() > 0) {
                                        for (di in 0 until deepActions.length()) {
                                            val actionObj = deepActions.optJSONObject(di) ?: continue
                                            val extras = actionObj.optJSONArray("continuationItems")
                                                ?: actionObj.optJSONObject("appendContinuationItemsAction")?.optJSONArray("continuationItems")
                                            if (extras != null) {
                                                for (ei in 0 until extras.length()) {
                                                    val extra = extras.optJSONObject(ei) ?: continue
                                                    val extraResults = mutableListOf<JSONObject>()
                                                    extractRenderersDeeply(extra, extraResults)
                                                    extraResults.forEach { obj ->
                                                        parseSection("ARTIST_EXTRA", obj)?.let { sec ->
                                                            val normalizedTitle = sec.title.trim().lowercase()
                                                            if (sec.title.isNotBlank() && sec.items.isNotEmpty() && seenSectionTitles.add(normalizedTitle)) {
                                                                allSections.add(sec)
                                                                classifySectionIntoTypedLists(sec)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                break
                            }
                            pageCount++
                        } while (currentContinuation != null && pageCount < 3 && consecutiveEmptyPages < 2)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("CloudCatalogService", "Error en InnerTube nativo para artista: ${e.message}")
                    }
                }
            }

            if (allSections.isEmpty() || (songs.isEmpty() && albums.isEmpty())) {
                val cleanUrl = resolvedArtist.url.replace("music.youtube.com", "www.youtube.com")
                if (cleanUrl.isNotEmpty()) {
                    try {
                        val channelExtractor = ServiceList.YouTube.getChannelExtractor(cleanUrl)
                        channelExtractor.fetchPage()
                        val channelInfo = ChannelInfo.getInfo(channelExtractor)

                        if (bannerUrl.isBlank()) bannerUrl = channelInfo.banners.maxByOrNull { it.height * it.width }?.url ?: ""
                        if (avatarUrl == resolvedArtist.thumbnailUrl) avatarUrl = channelInfo.avatars.maxByOrNull { it.height * it.width }?.url ?: resolvedArtist.thumbnailUrl
                        if (description.isBlank()) description = channelInfo.description ?: ""
                        if (subscriberCount.isBlank()) subscriberCount = channelInfo.subscriberCount.toString()
                        if (name == resolvedArtist.name) name = channelInfo.name ?: resolvedArtist.name

                        channelInfo.tabs.forEachIndexed { index, tab ->
                            try {
                                val tabUrl = tab.url ?: ""
                                val shouldProcess = index == 0 ||
                                    tabUrl.contains("video", true) || tabUrl.contains("album", true) ||
                                    tabUrl.contains("playlist", true) || tabUrl.contains("release", true) ||
                                    tabUrl.contains("song", true) || tabUrl.contains("music", true) ||
                                    tabUrl.contains("channel", true)
                                if (shouldProcess) {
                                    val tabExtractor = ServiceList.YouTube.getChannelTabExtractor(tab)
                                    tabExtractor.fetchPage()
                                    var currentPage = tabExtractor.initialPage
                                    currentPage.items.forEach { processItem(it, songs, albums, playlists, videos, singles) }
                                    var pCount = 0
                                    while (currentPage.hasNextPage() && pCount < 3) {
                                        try {
                                            currentPage = tabExtractor.getPage(currentPage.nextPage)
                                            currentPage.items.forEach { processItem(it, songs, albums, playlists, videos, singles) }
                                            pCount++
                                        } catch (_: Exception) {
                                            break
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                android.util.Log.e("CloudCatalogService", "Error procesando tab NewPipe: ${e.message}")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("CloudCatalogService", "Fallback NewPipe falló: ${e.message}")
                    }
                }
            }

            if (songs.isEmpty() && albums.isEmpty() && playlists.isEmpty() && allSections.isEmpty()) {
                try {
                    val cleanName = name.replace(" - Topic", "").trim()
                    val searchExt = ServiceList.YouTube.getSearchExtractor("$cleanName songs", listOf("music_songs"), "music")
                    searchExt.fetchPage()
                    SearchInfo.getInfo(searchExt).relatedItems.forEach { processItem(it, songs, albums, playlists, videos, singles) }

                    val albumExt = ServiceList.YouTube.getSearchExtractor("$cleanName albums", listOf("music_albums"), "music")
                    albumExt.fetchPage()
                    SearchInfo.getInfo(albumExt).relatedItems.forEach { processItem(it, songs, albums, playlists, videos, singles) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("CloudCatalogService", "Error en fallback búsqueda artista: ${e.message}")
                }
            }

            ArtistDetailUiState(
                id = resolvedArtist.id,
                name = name,
                avatarUrl = avatarUrl,
                bannerUrl = bannerUrl,
                description = description,
                subscriberCount = subscriberCount,
                songs = songs.distinctBy { s -> s.id },
                albums = albums.distinctBy { a -> a.id },
                playlists = playlists.distinctBy { p -> p.id },
                videos = videos.distinctBy { v -> v.id },
                singles = singles.distinctBy { s -> s.id },
                sections = allSections.mapNotNull(::visibleSection),
                isLoading = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "Error en getArtistDetail: ${e.message}", e)
            null
        }
    }

    suspend fun getPlaylistInfo(url: String): DetailUiState = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        try {
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            DetailUiState(
                id = info.url,
                title = info.name,
                uploader = info.uploaderName,
                thumbnailUrl = info.thumbnails.firstOrNull()?.url ?: "",
                items = emptyList(),
                isLoading = false,
                type = ResultType.PLAYLIST,
            )
        } catch (e: Exception) {
            DetailUiState(type = ResultType.PLAYLIST)
        }
    }

    internal suspend fun fetchInnerTubeBrowse(
        browseId: String,
        label: String,
        params: String? = null,
        continuation: String? = null,
        pageCount: Int = 0,
        followContinuations: Boolean = true,
        onContinuation: ((String) -> Unit)? = null,
        onSectionFound: suspend (CloudHomeSection) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        val maxPages = if (browseId == "FEmusic_explore") 2 else 1
        if (pageCount > maxPages) return@withContext

        try {
            val apiKey = configClient.ensureInnerTubeConfig()
            if (apiKey.isNullOrBlank()) {
                android.util.Log.w("CloudCatalogService", "[$label] sin InnerTube API key tras refrescar config")
                if (label == "ARTIST_CATALOG") error("Artist catalog request aborted: missing InnerTube API key")
                return@withContext
            }

            val contextObj = buildWebRemixClientContext(includeUserBlock = true, includeDesktopUserAgent = true)
            val requestHeaders = configClient.buildWebRemixHeaders(includeAuthUser = true)
            val body = JSONObject().apply {
                if (continuation != null) put("continuation", continuation) else put("browseId", browseId)
                if (!params.isNullOrEmpty() && continuation == null) put("params", params)
                put("context", contextObj)
            }.toString()

            val request = org.schabi.newpipe.extractor.downloader.Request(
                "POST",
                configClient.buildInnerTubeUrl("browse", apiKey),
                requestHeaders,
                body.toByteArray(),
                Localization.DEFAULT,
                true,
            )

            val response = configClient.downloader.execute(request)
            val responseBody = response.responseBody() ?: "{}"

            if (label == "ARTIST_CATALOG" && response.responseCode() != 200) {
                error("Artist catalog request failed: ${response.responseCode()}")
            }

            if (response.responseCode() == 200) {
                val json = JSONObject(responseBody)
                val results = mutableListOf<JSONObject>()
                extractRenderersDeeply(json, results)

                var foundCount = 0
                results.forEach { obj ->
                    parseSection(label, obj)?.let {
                        onSectionFound(it)
                        foundCount++
                    }
                }

                if (foundCount == 0) {
                    val items = mutableListOf<CloudHomeItem>()
                    results.forEach { obj ->
                        val contents = obj.optJSONArray("contents")
                            ?: obj.optJSONArray("items")
                            ?: obj.optJSONObject("musicPlaylistShelfRenderer")?.optJSONArray("contents")
                            ?: obj.optJSONObject("musicShelfRenderer")?.optJSONArray("contents")
                            ?: findArrayRecursive(obj, "contents")

                        if (contents != null) {
                            for (i in 0 until contents.length()) {
                                contents.optJSONObject(i)?.let { parseItemRecursive(it) }?.let { items.add(it) }
                            }
                        } else {
                            parseItemRecursive(obj)?.let { items.add(it) }
                        }
                    }
                    if (items.isNotEmpty()) {
                        val virtualTitle = when (label) {
                            "HISTORIAL" -> str(R.string.cloud_section_history)
                            "MIS_CANCIONES" -> str(R.string.cloud_section_my_songs)
                            "MIS_LISTAS" -> str(R.string.cloud_section_my_playlists)
                            "BIBLIOTECA" -> str(R.string.cloud_section_my_library)
                            "PLAYLIST_FALLBACK" -> str(R.string.category_songs)
                            "ARTIST_FALLBACK" -> str(R.string.cloud_section_artist_content)
                            else -> label.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
                        }
                        onSectionFound(
                            CloudHomeSection(
                                virtualTitle,
                                items.distinctBy { it.id }.let { if (label == "ARTIST_CATALOG") it else it.take(100) },
                                label,
                                isPersonalized = (label != "PLAYLIST_FALLBACK" && label != "ARTIST_FALLBACK"),
                            )
                        )
                    }
                }

                val nextContinuation = findContinuationToken(json) ?: findDeepContinuation(json)
                if (nextContinuation != null) {
                    val canFollow = followContinuations && pageCount < maxPages
                    if (canFollow) {
                        fetchInnerTubeBrowse(
                            browseId = browseId,
                            label = label,
                            params = params,
                            continuation = nextContinuation,
                            pageCount = pageCount + 1,
                            followContinuations = followContinuations,
                            onContinuation = onContinuation,
                            onSectionFound = onSectionFound,
                        )
                    } else {
                        onContinuation?.invoke(nextContinuation)
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException || label == "ARTIST_CATALOG") throw e
            android.util.Log.e("CloudCatalogService", "Error en InnerTube ($browseId): ${e.message}")
        }
    }

    suspend fun fetchNextHomePage(
        continuation: String,
        homeParams: String? = null,
    ): HomeContinuationPage = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        configClient.refreshInnerTubeConfig()
        val found = mutableListOf<CloudHomeSection>()
        var next: String? = null
        fetchInnerTubeBrowse(
            browseId = "FEmusic_home",
            label = "HOME_API",
            params = homeParams,
            continuation = continuation,
            pageCount = 0,
            followContinuations = false,
            onContinuation = { next = it },
        ) { section ->
            if (section.items.isNotEmpty() && section.passesHomeFilter()) {
                found.add(section)
            }
        }
        HomeContinuationPage(
            sections = found.mapNotNull(::visibleSection),
            continuation = next?.takeUnless { it == continuation },
        )
    }

    fun getHomeSectionsFlow(
        homeParams: String? = null,
        forceRefresh: Boolean = false,
        includeExploreShelves: Boolean = true,
    ): Flow<CloudHomeSection> = channelFlow<CloudHomeSection> {
        withContext(Dispatchers.IO) {
            configClient.ensureInitialized()
            diskCache.loadHomeDiskCache()
        }
        _homeContinuation.value = null

        val cookies = configClient.getCookies()
        val isLoggedIn = !cookies.isNullOrEmpty()

        val cacheKey = (if (isLoggedIn) "home_auth" else "home_guest") +
            (homeParams?.takeIf { it.isNotEmpty() }?.let { "_$it" } ?: "")
        val cachedEntry = diskCache.homeCache[cacheKey]
        if (cachedEntry != null && !forceRefresh) {
            cachedEntry.first.forEach { send(it) }
            val storedContinuation = diskCache.homeContinuationByCacheKey[cacheKey]
            if (storedContinuation != null &&
                System.currentTimeMillis() - cachedEntry.second < CloudDiskCache.HOME_CACHE_TTL_MS
            ) {
                _homeContinuation.value = storedContinuation
                return@channelFlow
            }
        }

        withContext(Dispatchers.IO) {
            configClient.refreshInnerTubeConfig()
            if (configClient.downloader.getVisitorData().isNullOrBlank()) {
                configClient.downloader.fetchVisitorData()
            }
        }

        val allEmittedTitles = ConcurrentHashMap.newKeySet<String>()
        val finalSectionsForCache = Collections.synchronizedList(mutableListOf<CloudHomeSection>())

        suspend fun emitSection(section: CloudHomeSection) {
            val normalizedTitle = section.title.lowercase().trim().replace(" ", "")
            if (HOME_GARBAGE_TERMS.any { normalizedTitle.contains(it) }) return
            if (allEmittedTitles.add(normalizedTitle)) {
                finalSectionsForCache.add(section)
                send(section)
            }
        }

        val criticalJobs = mutableListOf<Job>()

        fun launchFetch(
            target: MutableList<Job>,
            id: String,
            label: String,
            isUrl: Boolean = false,
            params: String? = null,
            followContinuations: Boolean = true,
            onContinuation: ((String) -> Unit)? = null,
        ) {
            target.add(launch(Dispatchers.IO) {
                try {
                    if (isUrl) {
                        deepExplorePageData(id, label).forEach { emitSection(it) }
                    } else {
                        fetchInnerTubeBrowse(
                            browseId = id,
                            label = label,
                            params = params,
                            continuation = null,
                            pageCount = 0,
                            followContinuations = followContinuations,
                            onContinuation = onContinuation,
                        ) { emitSection(it) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("CloudCatalogService", "Error cargando fuente $label: ${e.message}")
                }
            })
        }

        launchFetch(
            criticalJobs,
            "FEmusic_home",
            "HOME_API",
            params = homeParams,
            followContinuations = false,
            onContinuation = { token -> _homeContinuation.value = token },
        )
        if (includeExploreShelves) {
            launchFetch(criticalJobs, "FEmusic_explore", "EXPLORAR")
        }
        if (isLoggedIn) {
            launchFetch(criticalJobs, "FEmusic_history", "HISTORIAL")
            launchFetch(criticalJobs, "VLLM", "MIS_CANCIONES")
        }

        launch {
            try {
                criticalJobs.joinAll()

                if (finalSectionsForCache.isNotEmpty()) {
                    val criticalSnapshot = synchronized(finalSectionsForCache) { finalSectionsForCache.toList() }
                    diskCache.homeCache[cacheKey] = criticalSnapshot to System.currentTimeMillis()
                    _homeContinuation.value?.let { diskCache.homeContinuationByCacheKey[cacheKey] = it }
                    diskCache.persistHomeCacheAsync(cacheKey, criticalSnapshot)
                }
                val countAfterCritical = finalSectionsForCache.size

                val secondaryJobs = mutableListOf<Job>()
                if (includeExploreShelves) {
                    launchFetch(secondaryJobs, "FEmusic_charts", "EXITOS")
                    launchFetch(secondaryJobs, "FEmusic_moods_and_genres", "GENEROS")
                    launchFetch(secondaryJobs, "FEmusic_new_releases", "NUEVOS_LANZAMIENTOS")
                }
                if (isLoggedIn) {
                    launchFetch(secondaryJobs, "FEmusic_library_landing", "BIBLIOTECA")
                    launchFetch(secondaryJobs, "FEmusic_liked_playlists", "MIS_LISTAS")
                } else {
                    launchFetch(secondaryJobs, "https://music.youtube.com", "HOME_HTML", isUrl = true)
                }
                secondaryJobs.joinAll()

                if (finalSectionsForCache.size > countAfterCritical) {
                    val snapshot = synchronized(finalSectionsForCache) { finalSectionsForCache.toList() }
                    diskCache.homeCache[cacheKey] = snapshot to System.currentTimeMillis()
                    _homeContinuation.value?.let { diskCache.homeContinuationByCacheKey[cacheKey] = it }
                    diskCache.persistHomeCacheAsync(cacheKey, snapshot)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CloudCatalogService", "Error esperando jobs del Home: ${e.message}")
            }
        }
    }.mapNotNull(::visibleSection)

    suspend fun getHomeSections(): List<CloudHomeSection> = withContext(Dispatchers.IO) {
        val result = mutableListOf<CloudHomeSection>()
        getHomeSectionsFlow().collect { result.add(it) }
        result
    }

    suspend fun getArtistCatalogPage(browseId: String, params: String?, continuation: String?): ArtistCatalogPage =
        withContext(Dispatchers.IO) {
            configClient.ensureInitialized()
            configClient.refreshInnerTubeConfig()
            val items = mutableListOf<CloudHomeItem>()
            var next: String? = null
            fetchInnerTubeBrowse(
                browseId = browseId,
                label = "ARTIST_CATALOG",
                params = params,
                continuation = continuation,
                pageCount = 0,
                followContinuations = false,
                onContinuation = { next = it },
                onSectionFound = { items.addAll(it.items) },
            )
            val visibleItems = if (playbackSettings.value.allowExplicit) items else items.filterNot { it.isExplicit }
            ArtistCatalogPage(visibleItems.distinctBy { it.type to it.id }, next)
        }

    suspend fun getBrowseSections(browseId: String, label: String, params: String? = null): List<CloudHomeSection> =
        withContext(Dispatchers.IO) {
            configClient.ensureInitialized()
            val result = mutableListOf<CloudHomeSection>()
            try {
                configClient.refreshInnerTubeConfig()
                fetchInnerTubeBrowse(browseId, label, params, null, 0) { section -> result.add(section) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CloudCatalogService", "getBrowseSections($browseId) error: ${e.message}", e)
            }
            result.mapNotNull(::visibleSection)
                .filter { it.items.isNotEmpty() }
                .distinctBy { it.title.lowercase().trim() }
        }

    suspend fun fetchHistorySections(): List<CloudHomeSection> = withContext(Dispatchers.IO) {
        if (configClient.getCookies().isNullOrBlank()) return@withContext emptyList()
        val fresh = getBrowseSections("FEmusic_history", "HISTORIAL")
            .filter { it.passesHomeFilter() }
        if (fresh.isNotEmpty()) {
            diskCache.updateHomeAuthHistory(fresh)
        }
        fresh
    }

    fun getRecentsRefreshFlow(homeParams: String? = null): Flow<CloudHomeSection> = channelFlow {
        val jobs = listOf(
            launch(Dispatchers.IO) {
                try {
                    fetchHistorySections().forEach { send(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("CloudCatalogService", "Refresh Recents (FEmusic_history): ${e.message}")
                }
            },
            launch(Dispatchers.IO) {
                try {
                    getBrowseSections("FEmusic_home", "HOME_API", params = homeParams)
                        .filter { it.passesHomeFilter() }
                        .forEach { send(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("CloudCatalogService", "Refresh Recents (FEmusic_home): ${e.message}")
                }
            },
        )
        jobs.joinAll()
    }

    suspend fun getTrendingSongs(): List<Song> = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        val allSongs = mutableListOf<Song>()
        try {
            try {
                val musicExtractor = ServiceList.YouTube.kioskList.getExtractorById("Music", null)
                musicExtractor.fetchPage()
                musicExtractor.initialPage.items.filterIsInstance<StreamInfoItem>().forEach {
                    allSongs.add(mapStreamToSong(it))
                }
            } catch (_: Exception) {
            }

            if (allSongs.size < 10) {
                val searchExtractor = ServiceList.YouTube.getSearchExtractor("trending songs", listOf("music_songs"), "music")
                searchExtractor.fetchPage()
                searchExtractor.initialPage.items.filterIsInstance<StreamInfoItem>().forEach {
                    if (it.duration < 600) allSongs.add(mapStreamToSong(it))
                }
            }
            allSongs.distinctBy { it.id }.take(20)
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun CloudHomeSection.passesHomeFilter(): Boolean {
        val normalized = title.lowercase().trim().replace(" ", "")
        return HOME_GARBAGE_TERMS.none { normalized.contains(it) }
    }

    // ── Parsing helpers ────────────────────────────────────────────────────────

    private fun parseDurationToSeconds(text: String): Long {
        val parts = text.trim().split(":").map { it.trim().toLongOrNull() }
        if (parts.isEmpty() || parts.size > 3 || parts.any { it == null }) return 0L
        return parts.filterNotNull().fold(0L) { acc, v -> acc * 60 + v }
    }

    private fun extractMusicVideoType(item: JSONObject): String =
        findStringRecursive(item, "musicVideoType").orEmpty()

    private fun extractRowDuration(item: JSONObject): String {
        val fixed = item.optJSONArray("fixedColumns") ?: return ""
        for (i in 0 until fixed.length()) {
            val col = fixed.optJSONObject(i)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer") ?: continue
            val text = extractRunsText(col.optJSONObject("text") ?: col).orEmpty().trim()
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    private fun extractSongsFromItemsArray(
        contents: JSONArray,
        uploader: String,
        albumTitle: String,
        fallbackThumbnail: String = "",
        forceSongType: Boolean = false,
    ): List<Song> {
        val songs = mutableListOf<Song>()
        val itemKeys = listOf(
            "musicTwoRowItemRenderer", "musicResponsiveListItemRenderer",
            "musicItemRenderer", "gridVideoRenderer", "playlistVideoRenderer",
            "albumRenderer", "musicMultiRowItemRenderer", "musicVerticalListItemRenderer",
        )
        for (i in 0 until contents.length()) {
            val rawItem = contents.optJSONObject(i) ?: continue
            var item = rawItem
            for (k in itemKeys) {
                if (rawItem.has(k)) {
                    item = rawItem.getJSONObject(k)
                    break
                }
            }
            val videoId = findStringRecursive(item, "videoId")
            if (!videoId.isNullOrEmpty()) {
                val (title, subtitle) = extractItemTitleAndSubtitle(item)
                val unknownLabel = str(R.string.unknown)
                val artist = if (subtitle.isNotBlank() && subtitle != "Desconocido" && subtitle != unknownLabel) subtitle else uploader
                val nativeThumb = nativeArtwork(item)
                val rowThumb = if (nativeThumb.isNotBlank()) nativeThumb else findThumbnailUrlRecursive(item)
                val thumb = when {
                    nativeThumb.isNotBlank() && isGoogleImageHost(nativeThumb) -> nativeThumb.artworkAt(600)
                    fallbackThumbnail.isNotBlank() && isGoogleImageHost(fallbackThumbnail) -> fallbackThumbnail.artworkAt(600)
                    rowThumb.isNotBlank() && isGoogleImageHost(rowThumb) -> rowThumb.artworkAt(600)
                    fallbackThumbnail.isNotBlank() -> fallbackThumbnail.artworkAt(600)
                    rowThumb.isNotBlank() && !rowThumb.contains("i.ytimg.com") -> rowThumb.artworkAt(600)
                    else -> fallbackThumbnail.ifBlank { rowThumb }.let { if (it.isNotBlank()) it.forceSquareHighRes() else "" }
                }
                val durationText = extractRowDuration(item)
                val videoType = extractMusicVideoType(item)
                val isExplicitVideo = videoType.contains("OMV", ignoreCase = true) || videoType.contains("UGC", ignoreCase = true)
                val setVideoId = item.optJSONObject("playlistItemData")
                    ?.optString("playlistSetVideoId")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.optString("setVideoId").takeIf { it.isNotBlank() }
                songs.add(
                    Song(
                        id = videoId,
                        title = title,
                        artist = artist,
                        album = albumTitle,
                        duration = durationText.ifBlank { "0:00" },
                        durationSeconds = parseDurationToSeconds(durationText),
                        thumbnailUrl = thumb,
                        streamUrl = null,
                        videoUrl = "https://www.youtube.com/watch?v=$videoId",
                        isExplicit = item.hasExplicitBadge(),
                        setVideoId = setVideoId,
                        resultType = when {
                            isExplicitVideo -> ResultType.VIDEO
                            forceSongType || videoType.isBlank() || videoType.contains("ATV", ignoreCase = true) -> ResultType.SONG
                            else -> ResultType.VIDEO
                        },
                    )
                )
            }
        }
        return songs
    }

    private fun parsePlaylistDetailJson(
        json: JSONObject,
        uploader: String,
        albumTitle: String,
        fallbackThumbnail: String = "",
        forceSongType: Boolean = false,
    ): List<Song> {
        val songs = mutableListOf<Song>()

        val contContents = json.optJSONObject("continuationContents")
        if (contContents != null) {
            val shelfCont = contContents.optJSONObject("musicPlaylistShelfContinuationData")
                ?: contContents.optJSONObject("musicShelfContinuationData")
            if (shelfCont != null) {
                val contents = shelfCont.optJSONArray("contents") ?: shelfCont.optJSONArray("items")
                if (contents != null) {
                    songs.addAll(extractSongsFromItemsArray(contents, uploader, albumTitle, fallbackThumbnail, forceSongType))
                    return songs.distinctBy { it.id }
                }
            }
        }

        val actionsArr = json.optJSONArray("onResponseReceivedActions") ?: json.optJSONArray("actions")
        if (actionsArr != null && actionsArr.length() > 0) {
            for (di in 0 until actionsArr.length()) {
                val action = actionsArr.optJSONObject(di) ?: continue
                val appendAction = action.optJSONObject("appendContinuationItemsAction")
                    ?: action.optJSONObject("reloadContinuationItemsCommand")
                if (appendAction != null) {
                    val continuationItems = appendAction.optJSONArray("continuationItems")
                        ?: appendAction.optJSONArray("contents")
                    if (continuationItems != null && continuationItems.length() > 0) {
                        songs.addAll(extractSongsFromItemsArray(continuationItems, uploader, albumTitle, fallbackThumbnail, forceSongType))
                        return songs.distinctBy { it.id }
                    }
                }
            }
        }

        val playlistShelf = findValueRecursive(json, "musicPlaylistShelfRenderer") as? JSONObject
        if (playlistShelf != null) {
            val contents = playlistShelf.optJSONArray("contents") ?: playlistShelf.optJSONArray("items")
            if (contents != null) {
                songs.addAll(extractSongsFromItemsArray(contents, uploader, albumTitle, fallbackThumbnail, forceSongType))
                return songs.distinctBy { it.id }
            }
        }

        val results = mutableListOf<JSONObject>()
        extractRenderersDeeply(json, results)
        results.forEach { obj ->
            val shelfTitle = extractRunsText(obj.optJSONObject("title") ?: obj.optJSONObject("header"))?.lowercase().orEmpty()
            val isSuggestions = shelfTitle.contains("sugerencia") ||
                shelfTitle.contains("suggest") ||
                shelfTitle.contains("relacionad") ||
                shelfTitle.contains("might like")
            val isVideoShelf = shelfTitle.contains("video") ||
                shelfTitle.contains("vídeo") ||
                shelfTitle.contains("shorts") ||
                shelfTitle.contains("actuaci") ||
                shelfTitle.contains("en vivo")
            if (!isSuggestions && !isVideoShelf) {
                val shelf = obj.optJSONObject("musicPlaylistShelfRenderer")
                    ?: obj.optJSONObject("musicShelfRenderer")
                    ?: obj
                val contents = shelf.optJSONArray("contents")
                    ?: obj.optJSONArray("contents")
                    ?: obj.optJSONArray("items")
                if (contents != null) {
                    songs.addAll(extractSongsFromItemsArray(contents, uploader, albumTitle, fallbackThumbnail))
                }
            }
        }

        return songs.distinctBy { it.id }
    }

    private fun processItem(
        item: Any,
        songs: MutableList<Song>,
        albums: MutableList<Album>,
        playlists: MutableList<Playlist>,
        videos: MutableList<Song>,
        singles: MutableList<Album>,
    ) {
        when (item) {
            is StreamInfoItem -> {
                val bestThumb = item.thumbnails.find { it.width == it.height }
                    ?: item.thumbnails.maxByOrNull { it.height * it.width }
                val isSong = item.duration == 0L || item.duration < 600 || item.uploaderName?.endsWith(" - Topic", true) == true
                val song = Song(
                    id = item.url.substringAfter("v=").substringBefore("&"),
                    title = (item.name ?: str(R.string.untitled)).trim(),
                    artist = (item.uploaderName ?: "").cleanYouTubeArtist(),
                    album = "",
                    duration = item.duration.toMinSec(),
                    thumbnailUrl = bestThumb?.url?.forceSquareHighRes() ?: "",
                    streamUrl = null,
                    videoUrl = item.url,
                    durationSeconds = item.duration,
                    resultType = if (isSong) ResultType.SONG else ResultType.VIDEO,
                )
                if (isSong) {
                    if (songs.none { it.id == song.id }) songs.add(song)
                } else {
                    if (videos.none { it.id == song.id }) videos.add(song)
                }
            }
            is PlaylistInfoItem -> {
                val title = item.name ?: ""
                val id = item.url.substringAfter("list=")
                val bestThumb = item.thumbnails.find { it.width == it.height }
                    ?: item.thumbnails.maxByOrNull { it.height * it.width }
                val thumbUrl = bestThumb?.url?.forceSquareHighRes() ?: ""
                val count = item.streamCount.toInt().coerceAtLeast(0)
                val artistName = (item.uploaderName ?: "").cleanYouTubeArtist()
                val album = Album(id = id, title = title, artist = artistName, thumbnailUrl = thumbUrl, songCount = count)

                val isTopicChannel = item.uploaderName?.contains("Topic", true) == true
                val isAlbum = title.contains("Album", true) || title.contains("LP", true) ||
                    (isTopicChannel && !title.contains("Playlist", true) && !title.contains("EP", true) && !title.contains("Single", true))
                val isSingle = title.contains("Single", true) || title.contains("EP", true) || title.contains("Sencillo", true)

                when {
                    isAlbum || (isTopicChannel && !isSingle) -> if (albums.none { it.id == album.id }) albums.add(album)
                    isSingle -> if (singles.none { it.id == album.id }) singles.add(album)
                    else -> if (playlists.none { it.id == id }) {
                        playlists.add(Playlist(id, title, item.uploaderName ?: "", thumbUrl, songCount = count))
                    }
                }
            }
        }
    }

    private fun findDeepContinuation(obj: JSONObject): String? {
        val continuations = findArrayRecursive(obj, "continuations")
        if (continuations != null && continuations.length() > 0) {
            val cont = continuations.optJSONObject(0)
            return cont?.optJSONObject("nextContinuationData")?.optString("continuation")
                ?: cont?.optJSONObject("reloadContinuationData")?.optString("continuation")
        }
        return null
    }

    private fun findContinuationToken(obj: Any): String? {
        if (obj is JSONObject) {
            val keys = listOf("continuation", "continuationToken", "token", "nextContinuationData", "continuationCommand")
            for (key in keys) {
                if (obj.has(key)) {
                    val value = obj.get(key)
                    if (value is String && value.isNotEmpty()) return value
                    if (value is JSONObject) {
                        val innerToken = value.optString("continuation")
                            ?: value.optString("token")
                            ?: value.optString("continuationToken")
                        if (innerToken.isNotEmpty()) return innerToken
                        val command = value.optJSONObject("continuationCommand") ?: value.optJSONObject("command")
                        val token = command?.optString("token") ?: command?.optString("continuation")
                        if (!token.isNullOrEmpty()) return token
                    }
                }
            }

            val allKeys = obj.keys()
            while (allKeys.hasNext()) {
                val nextKey = allKeys.next()
                if (nextKey == "contents" || nextKey == "items" || nextKey == "shelfContents") {
                    val res = findContinuationToken(obj.get(nextKey))
                    if (res != null) return res
                }
            }
        } else if (obj is JSONArray) {
            for (i in 0 until obj.length()) {
                val res = findContinuationToken(obj.opt(i))
                if (res != null) return res
            }
        }
        return null
    }

    private fun extractTokenFromContinuationsArray(arr: JSONArray): String? {
        if (arr.length() == 0) return null
        for (j in 0 until arr.length()) {
            val cObj = arr.optJSONObject(j) ?: continue
            val token = cObj.optJSONObject("nextContinuationData")?.optString("continuation")
                ?.takeIf { it.isNotBlank() && it.length > 10 }
                ?: cObj.optJSONObject("reloadContinuationData")?.optString("continuation")
                    ?.takeIf { it.isNotBlank() && it.length > 10 }
                ?: cObj.optJSONObject("continuationCommand")?.optString("token")
                    ?.takeIf { it.isNotBlank() && it.length > 10 }
                ?: cObj.optString("continuation")
                    ?.takeIf { it.isNotBlank() && it.length > 10 && !it.contains(" ") }
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun findContinuationTokenFromContents(contentsArray: JSONArray): String? {
        if (contentsArray.length() == 0) return null
        for (i in contentsArray.length() - 1 downTo 0) {
            val item = contentsArray.optJSONObject(i) ?: continue
            val renderer = item.optJSONObject("continuationItemRenderer") ?: continue
            val token = extractTokenFromContinuationItemRenderer(renderer)
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun findPlaylistContinuationToken(obj: Any, depth: Int = 0): String? {
        if (obj !is JSONObject) {
            if (obj is JSONArray && depth <= 12) {
                for (i in 0 until obj.length()) {
                    val res = findPlaylistContinuationToken(obj.opt(i), depth + 1)
                    if (res != null) return res
                }
            }
            return null
        }

        val contContents = obj.optJSONObject("continuationContents")
        if (contContents != null) {
            val shelfCont = contContents.optJSONObject("musicPlaylistShelfContinuationData")
            if (shelfCont != null) {
                shelfCont.optJSONArray("continuations")?.let { arr ->
                    extractTokenFromContinuationsArray(arr)?.let { return it }
                }
                shelfCont.optJSONArray("contents")?.let { contentsArr ->
                    findContinuationTokenFromContents(contentsArr)?.let { return it }
                }
            }
        }

        val playlistShelf = obj.optJSONObject("musicPlaylistShelfRenderer")
            ?: (findValueRecursive(obj, "musicPlaylistShelfRenderer") as? JSONObject)
        if (playlistShelf != null) {
            playlistShelf.optJSONArray("continuations")?.let { arr ->
                extractTokenFromContinuationsArray(arr)?.let { return it }
            }
            playlistShelf.optJSONArray("contents")?.let { contentsArr ->
                findContinuationTokenFromContents(contentsArr)?.let { return it }
            }
        }

        val actionsArr = obj.optJSONArray("onResponseReceivedActions") ?: obj.optJSONArray("actions")
        if (actionsArr != null && actionsArr.length() > 0) {
            for (i in 0 until actionsArr.length()) {
                val action = actionsArr.optJSONObject(i) ?: continue
                val appendAction = action.optJSONObject("appendContinuationItemsAction")
                    ?: action.optJSONObject("reloadContinuationItemsCommand")
                if (appendAction != null) {
                    appendAction.optJSONArray("continuations")?.let { arr ->
                        extractTokenFromContinuationsArray(arr)?.let { return it }
                    }
                    val contItems = appendAction.optJSONArray("continuationItems")
                        ?: appendAction.optJSONArray("contents")
                    if (contItems != null && contItems.length() > 0) {
                        findContinuationTokenFromContents(contItems)?.let { return it }
                    }
                }
            }
        }

        if (contContents != null) {
            val shelfCont = contContents.optJSONObject("musicShelfContinuationData")
                ?: contContents.optJSONObject("sectionListContinuationData")
            if (shelfCont != null) {
                shelfCont.optJSONArray("continuations")?.let { arr ->
                    extractTokenFromContinuationsArray(arr)?.let { return it }
                }
                shelfCont.optJSONArray("contents")?.let { contentsArr ->
                    findContinuationTokenFromContents(contentsArr)?.let { return it }
                }
            }
        }

        if (depth > 12) return null

        val iter = obj.keys()
        while (iter.hasNext()) {
            val key = iter.next()
            if (key == "context" || key == "trackingParams" || key == "clickTrackingParams") continue
            when (val child = obj.opt(key)) {
                is JSONObject -> findPlaylistContinuationToken(child, depth + 1)?.let { return it }
                is JSONArray -> {
                    for (i in 0 until child.length()) {
                        val item = child.opt(i) ?: continue
                        if (item is JSONObject) {
                            findPlaylistContinuationToken(item, depth + 1)?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractTokenFromContinuationItemRenderer(renderer: JSONObject): String? {
        val endpoint = renderer.optJSONObject("continuationEndpoint")
            ?: renderer.optJSONObject("button")?.optJSONObject("buttonRenderer")?.optJSONObject("command")
        if (endpoint != null) {
            val token = endpoint.optJSONObject("continuationCommand")?.optString("token")
                ?.takeIf { it.isNotBlank() && it.length > 10 }
                ?: endpoint.optString("continuation")
                    .takeIf { it.isNotBlank() && it.length > 10 }
                ?: endpoint.optString("token")
                    .takeIf { it.isNotBlank() && it.length > 10 }
            if (!token.isNullOrBlank()) return token
        }
        return null
    }

    private fun String.decodeHex(): String {
        if (!contains("\\x")) return this
        val out = StringBuilder(length)
        var i = 0
        while (i < length) {
            if (i < length - 3 && this[i] == '\\' && this[i + 1] == 'x') {
                try {
                    val hex = substring(i + 2, i + 4)
                    out.append(hex.toInt(16).toChar())
                    i += 4
                    continue
                } catch (_: Exception) {
                }
            }
            out.append(this[i])
            i++
        }
        return out.toString()
    }

    private suspend fun deepExplorePageData(url: String, label: String): List<CloudHomeSection> {
        val sections = mutableListOf<CloudHomeSection>()
        try {
            val cookies = configClient.getCookies()
            val npRequest = org.schabi.newpipe.extractor.downloader.Request(
                "GET",
                url,
                mapOf(
                    "User-Agent" to listOf(InnerTubeConfigClient.WEB_USER_AGENT),
                    "Accept-Language" to listOf("es-MX,es;q=0.9,en-US;q=0.8"),
                    "Referer" to listOf("${InnerTubeConfigClient.MUSIC_ORIGIN}/"),
                    "X-YouTube-Client-Name" to listOf("1"),
                    "X-YouTube-Client-Version" to listOf("1.20240825.01.00"),
                ) + (cookies?.let { mapOf("Cookie" to listOf(it)) } ?: emptyMap()),
                null,
                Localization.DEFAULT,
                true,
            )

            val npResponse = configClient.downloader.execute(npRequest)
            val html = (npResponse.responseBody() ?: "").decodeHex()
            val jsonObjects = mutableListOf<JSONObject>()
            recursiveFind(html, jsonObjects)

            jsonObjects.forEach { obj ->
                parseSection(label, obj)?.let { sections.add(it) }
            }

            if (sections.isEmpty() && jsonObjects.isNotEmpty()) {
                val items = mutableListOf<CloudHomeItem>()
                jsonObjects.take(40).forEach { obj ->
                    parseItemRecursive(obj)?.let { items.add(it) }
                }
                if (items.size >= 2) {
                    sections.add(
                        CloudHomeSection(
                            label,
                            items,
                            "FALLBACK",
                            isPersonalized = label.contains("HOME") || label.contains("FAV"),
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "[$label] Error en scraping: ${e.message}")
        }
        return sections
    }

    private fun parseItemRecursive(obj: JSONObject): CloudHomeItem? {
        val keys = listOf(
            "musicTwoRowItemRenderer",
            "musicResponsiveListItemRenderer",
            "musicItemRenderer",
            "musicMultiRowItemRenderer",
            "musicVerticalListItemRenderer",
        )
        var item = obj
        for (key in keys) {
            if (obj.has(key)) {
                item = obj.getJSONObject(key)
                break
            }
        }

        val nav = item.optJSONObject("navigationEndpoint")
            ?: findValueRecursive(item, "navigationEndpoint") as? JSONObject
        val watch = nav?.optJSONObject("watchEndpoint")
        val browse = nav?.optJSONObject("browseEndpoint")

        val itemId = item.optString("videoId").ifEmpty { null }
            ?: item.optJSONObject("playlistItemData")?.optString("videoId")?.ifEmpty { null }
            ?: watch?.optString("videoId")?.ifEmpty { null }
            ?: browse?.optString("browseId")?.ifEmpty { null }
            ?: item.optString("browseId").ifEmpty { null }
            ?: item.optString("id").ifEmpty { null }
            ?: findIdRecursive(item)

        if (itemId == null || itemId.isEmpty()) return null

        val (itemTitle, subtitle) = extractItemTitleAndSubtitle(item)
        var thumb = findThumbnailUrlRecursive(item)
        val type = determineResultType(item, browse, watch, itemId)
        val isSong = type == ResultType.SONG
        if (thumb.isEmpty() && isSong) {
            thumb = "https://i.ytimg.com/vi/$itemId/hqdefault.jpg"
        }

        val displaySubtitle = if (type == ResultType.SONG || type == ResultType.VIDEO || type == ResultType.ALBUM) {
            extractArtistOnly(subtitle)
        } else subtitle

        return CloudHomeItem(
            itemId,
            itemTitle,
            displaySubtitle,
            thumb,
            type,
            videoUrl = if (isSong) "https://www.youtube.com/watch?v=$itemId" else "",
            isExplicit = item.hasExplicitBadge(),
        )
    }

    private fun recursiveFind(input: Any, results: MutableList<JSONObject>) {
        val text = input.toString()
        val startToken = "window[\"ytInitialData\"] ="
        val startIdx = text.indexOf(startToken)

        if (startIdx != -1) {
            val braceStart = text.indexOf('{', startIdx)
            if (braceStart != -1) {
                val braceEnd = findClosingBrace(text, braceStart)
                if (braceEnd != -1) {
                    try {
                        val mainData = JSONObject(text.substring(braceStart, braceEnd + 1))
                        extractRenderersDeeply(mainData, results)
                        return
                    } catch (e: Exception) {
                        android.util.Log.e("CloudCatalogService", "Error parseando ytInitialData: ${e.message}")
                    }
                }
            }
        }

        val sectionKeywords = listOf("musicCarouselShelfRenderer", "musicShelfRenderer", "gridRenderer")
        for (kw in sectionKeywords) {
            var idx = text.indexOf(kw)
            var count = 0
            while (idx != -1 && count < 20) {
                val start = text.lastIndexOf('{', idx)
                if (start != -1) {
                    val end = findClosingBrace(text, start)
                    if (end != -1) {
                        try {
                            val obj = JSONObject(text.substring(start, end + 1))
                            extractRenderersDeeply(obj, results)
                        } catch (_: Exception) {
                        }
                    }
                }
                idx = text.indexOf(kw, idx + kw.length)
                count++
            }
        }
    }

    private fun extractRenderersDeeply(obj: Any, results: MutableList<JSONObject>, depth: Int = 0) {
        if (depth > 18) return
        try {
            when (obj) {
                is JSONObject -> {
                    for (key in RENDERER_KEYS) {
                        if (obj.has(key)) {
                            results.add(obj)
                            if (key.contains("Shelf") || key.contains("Grid") || key == "gridRenderer") return
                        }
                    }

                    for (key in CONTAINER_KEYS) {
                        val value = obj.opt(key)
                        if (value != null) extractRenderersDeeply(value, results, depth + 1)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until minOf(obj.length(), 60)) {
                        val value = obj.opt(i)
                        if (value != null) extractRenderersDeeply(value, results, depth + 1)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun findClosingBrace(text: String, start: Int): Int {
        var count = 0
        var isEscaped = false
        var isInString = false

        for (i in start until text.length) {
            val c = text[i]
            if (isEscaped) {
                isEscaped = false
                continue
            }
            if (c == '\\') {
                isEscaped = true
                continue
            }
            if (c == '"') {
                isInString = !isInString
                continue
            }
            if (!isInString) {
                if (c == '{') count++
                else if (c == '}') {
                    count--
                    if (count == 0) return i
                }
            }
        }
        return -1
    }

    private fun parseSection(label: String, obj: JSONObject): CloudHomeSection? {
        try {
            var target = obj
            for (key in SECTION_KEYS) {
                if (obj.has(key)) {
                    target = obj.getJSONObject(key)
                    break
                }
            }

            var title: String? = null
            target.optJSONObject("header")?.let { h ->
                val r = h.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?: h.optJSONObject("musicShelfBasicHeaderRenderer")
                    ?: h.optJSONObject("musicHeaderRenderer")
                    ?: h.optJSONObject("musicSideAlignedItemRenderer")
                    ?: h
                title = r.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: r.optJSONObject("title")?.optString("text")
                    ?: r.optString("title")
                    ?: (findValueRecursive(r, "text") as? String)
            }

            if (title == null) {
                title = target.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
                    ?: target.optJSONObject("title")?.optString("text")
                    ?: target.optString("title")
                    ?: (findValueRecursive(target, "title") as? String)
                    ?: (findValueRecursive(target, "text") as? String)
            }

            if (title == null && target.has("musicCarouselShelfRenderer")) {
                val mixHeader = target.getJSONObject("musicCarouselShelfRenderer").optJSONObject("header")
                title = findStringRecursive(mixHeader ?: target, "text")
            }

            if (title == null || title.isBlank()) {
                title = when (label) {
                    "PLAYLIST_FALLBACK" -> str(R.string.category_songs)
                    "ARTIST_FALLBACK" -> str(R.string.cloud_section_content)
                    "USER_PLAYLISTS", "MIS_LISTAS", "BIBLIOTECA" -> str(R.string.cloud_section_my_playlists)
                    "USER_PODCASTS" -> str(R.string.cloud_section_my_podcasts)
                    "SUSCRIPCIONES" -> str(R.string.cloud_section_subscriptions)
                    else -> return null
                }
            }

            val forbidden = listOf(
                "Suscríbete", "Premium", "Prueba", "Join", "Membership",
                "Configuración", "Feedback", "Ayuda", "Privacidad", "Términos",
            )
            if (forbidden.any { title.contains(it, true) }) return null

            val contents = target.optJSONArray("contents")
                ?: target.optJSONArray("items")
                ?: target.optJSONArray("shelfContents")
                ?: findArrayRecursive(target, "contents")
                ?: findArrayRecursive(target, "items")

            if (contents == null || contents.length() == 0) return null

            val items = mutableListOf<CloudHomeItem>()
            for (i in 0 until contents.length()) {
                val rawItem = contents.optJSONObject(i) ?: continue
                val itemKeys = listOf(
                    "musicTwoRowItemRenderer", "musicResponsiveListItemRenderer",
                    "musicItemRenderer", "gridVideoRenderer", "playlistRenderer",
                    "albumRenderer", "musicNavigationButtonRenderer", "navigationButtonRenderer",
                    "gridPlaylistRenderer", "gridAlbumRenderer", "musicMultiRowItemRenderer",
                    "musicVerticalListItemRenderer",
                )
                var item = rawItem
                for (key in itemKeys) {
                    if (rawItem.has(key)) {
                        item = rawItem.getJSONObject(key)
                        break
                    }
                }

                val nav = item.optJSONObject("navigationEndpoint")
                    ?: (findValueRecursive(item, "navigationEndpoint") as? JSONObject)
                val watch = nav?.optJSONObject("watchEndpoint")
                val browse = nav?.optJSONObject("browseEndpoint")

                val itemId = item.optJSONObject("playlistItemData")?.optString("videoId")?.ifEmpty { null }
                    ?: item.optString("videoId").ifEmpty { null }
                    ?: watch?.optString("videoId")?.ifEmpty { null }
                    ?: browse?.optString("browseId")?.ifEmpty { null }
                    ?: item.optString("browseId").ifEmpty { null }
                    ?: item.optString("id").ifEmpty { null }
                    ?: findIdRecursive(item)

                if (itemId == null || itemId.isEmpty()) continue

                val type = determineResultType(item, browse, watch, itemId)
                val isSong = type == ResultType.SONG
                val (itemTitle, artistName) = extractItemTitleAndSubtitle(item)

                var thumbUrl = findThumbnailUrlRecursive(item)
                if (thumbUrl.isEmpty() && isSong) {
                    thumbUrl = "https://i.ytimg.com/vi/$itemId/hqdefault.jpg"
                }
                thumbUrl = thumbUrl.replace("\\/", "/").replace("\\u0026", "&")
                if (thumbUrl.startsWith("//")) thumbUrl = "https:$thumbUrl"

                val displaySubtitle = if (type == ResultType.SONG || type == ResultType.VIDEO || type == ResultType.ALBUM) {
                    extractArtistOnly(artistName)
                } else artistName

                items.add(
                    CloudHomeItem(
                        itemId,
                        itemTitle,
                        displaySubtitle,
                        thumbUrl,
                        type,
                        videoUrl = if (isSong) "https://www.youtube.com/watch?v=$itemId" else "",
                        isExplicit = item.hasExplicitBadge(),
                    )
                )
            }

            if (items.isNotEmpty()) {
                val mixIndicators = listOf("FEmusic_mix", "REMC", "mix", "personal", "parati", "escuchaste", "supermix", "mi_")
                val sectionId = target.optString("browseId").ifEmpty { findStringRecursive(target, "browseId") ?: "" }
                val headerJson = target.optJSONObject("header")?.toString() ?: ""
                val isPersonalized = mixIndicators.any { sectionId.contains(it, true) || headerJson.contains(it, true) }

                val header = target.optJSONObject("header") ?: JSONObject()
                val more = findValueRecursive(header, "moreContentButton") as? JSONObject
                val browseEndpoint = (more?.let { findValueRecursive(it, "browseEndpoint") } as? JSONObject)
                    ?: target.optJSONObject("bottomEndpoint")?.optJSONObject("browseEndpoint")
                    ?: (findValueRecursive(header, "browseEndpoint") as? JSONObject)
                return CloudHomeSection(
                    title,
                    items,
                    label,
                    isPersonalized = isPersonalized,
                    browseId = browseEndpoint?.optString("browseId")?.takeIf { it.isNotBlank() },
                    browseParams = browseEndpoint?.optString("params")?.takeIf { it.isNotBlank() },
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("CloudCatalogService", "[$label] Error en sección: ${e.message}")
        }
        return null
    }

    private fun JSONArray.bestThumbnailUrl(): String? {
        if (length() == 0) return null
        return optJSONObject(length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private fun nativeArtwork(obj: JSONObject): String =
        obj.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.bestThumbnailUrl()
            .orEmpty()

    private fun extractAlbumHeaderArt(json: JSONObject): String {
        val headerRenderer = json.optJSONObject("header")
        val candidates = listOf(
            headerRenderer?.optJSONObject("musicDetailHeaderRenderer"),
            headerRenderer?.optJSONObject("musicResponsiveHeaderRenderer"),
            headerRenderer?.optJSONObject("musicImmersiveHeaderRenderer"),
            headerRenderer?.optJSONObject("musicEditablePlaylistDetailHeaderRenderer")
                ?.optJSONObject("header")?.optJSONObject("musicDetailHeaderRenderer"),
        )
        for (header in candidates) {
            if (header == null) continue
            val url = header.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
                ?.bestThumbnailUrl()
                ?: header.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.bestThumbnailUrl()
            if (!url.isNullOrBlank()) return url
        }

        val twoColTabs = json.optJSONObject("contents")
            ?.optJSONObject("twoColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
        if (twoColTabs != null && twoColTabs.length() > 0) {
            for (ti in 0 until twoColTabs.length()) {
                val tab = twoColTabs.optJSONObject(ti)?.optJSONObject("tabRenderer") ?: continue
                val secContents = tab.optJSONObject("content")
                    ?.optJSONObject("sectionListRenderer")
                    ?.optJSONArray("contents") ?: continue
                for (ci in 0 until secContents.length()) {
                    val secItem = secContents.optJSONObject(ci) ?: continue
                    val respHeader = secItem.optJSONObject("musicResponsiveHeaderRenderer")
                        ?: secItem.optJSONObject("musicDetailHeaderRenderer")
                    if (respHeader != null) {
                        val url = nativeArtwork(respHeader).ifBlank {
                            respHeader.optJSONObject("thumbnail")
                                ?.optJSONObject("musicThumbnailRenderer")
                                ?.optJSONObject("thumbnail")
                                ?.optJSONArray("thumbnails")
                                ?.bestThumbnailUrl()
                                ?: respHeader.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.bestThumbnailUrl()
                        }
                        if (!url.isNullOrBlank()) return url
                    }
                }
            }
        }

        json.optJSONObject("background")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.bestThumbnailUrl()
            ?.let { return it }

        json.optJSONObject("microformat")
            ?.optJSONObject("microformatDataRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.bestThumbnailUrl()
            ?.let { return it }
        return ""
    }

    private fun findThumbnailUrlRecursive(obj: Any): String {
        if (obj is JSONObject) {
            nativeArtwork(obj).takeIf { it.isNotEmpty() }?.let { return it }
            val thumbnails = obj.optJSONArray("thumbnails")
                ?: obj.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?: obj.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            thumbnails?.bestThumbnailUrl()?.let { return it }

            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.opt(key)
                if (value is String) {
                    if (value.contains("googleusercontent.com") || value.contains("yt3.ggpht.com") || value.contains("i.ytimg.com")) {
                        return value
                    }
                } else if (value is JSONObject || value is JSONArray) {
                    val res = findThumbnailUrlRecursive(value)
                    if (res.isNotEmpty()) return res
                }
            }
        } else if (obj is JSONArray) {
            for (i in 0 until obj.length()) {
                val res = findThumbnailUrlRecursive(obj.opt(i))
                if (res.isNotEmpty()) return res
            }
        }
        return ""
    }

    private fun findIdRecursive(obj: Any): String? {
        when (obj) {
            is JSONObject -> {
                val videoId = obj.optString("videoId")
                if (videoId.isNotEmpty()) return videoId
                val browseId = obj.optString("browseId")
                if (browseId.isNotEmpty()) return browseId
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val child = obj.get(keys.next())
                    if (child is JSONObject || child is JSONArray) {
                        findIdRecursive(child)?.let { return it }
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until obj.length()) {
                    val child = obj.opt(i) ?: continue
                    if (child is JSONObject || child is JSONArray) {
                        findIdRecursive(child)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun findValueRecursive(obj: Any, keyToFind: String): Any? {
        if (obj is JSONObject) {
            if (obj.has(keyToFind)) return obj.get(keyToFind)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val valObj = obj.get(keys.next())
                if (valObj is JSONObject || valObj is JSONArray) {
                    val result = findValueRecursive(valObj, keyToFind)
                    if (result != null) return result
                }
            }
        } else if (obj is JSONArray) {
            for (i in 0 until obj.length()) {
                val valObj = obj.get(i)
                if (valObj is JSONObject || valObj is JSONArray) {
                    val result = findValueRecursive(valObj, keyToFind)
                    if (result != null) return result
                }
            }
        }
        return null
    }

    internal fun findStringRecursive(obj: Any, keyToFind: String): String? {
        if (obj is JSONObject) {
            val value = obj.opt(keyToFind)
            if (value is String) return value
            val keys = obj.keys()
            while (keys.hasNext()) {
                val nextVal = obj.get(keys.next())
                if (nextVal != null && (nextVal is JSONObject || nextVal is JSONArray)) {
                    val res = findStringRecursive(nextVal, keyToFind)
                    if (res != null) return res
                }
            }
        } else if (obj is JSONArray) {
            for (i in 0 until obj.length()) {
                val nextVal = obj.get(i)
                if (nextVal != null && (nextVal is JSONObject || nextVal is JSONArray)) {
                    val res = findStringRecursive(nextVal, keyToFind)
                    if (res != null) return res
                }
            }
        }
        return null
    }

    private fun findAllStringsRecursive(obj: Any, keyHint: String = ""): List<String> {
        val results = mutableListOf<String>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val it = node.keys()
                    while (it.hasNext()) {
                        val k = it.next()
                        val v = node.opt(k)
                        if (v is String && (keyHint.isBlank() || k.contains(keyHint, true) || v.contains("http", true))) {
                            results.add(v)
                        } else walk(v)
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
                is String -> if (node.contains("http", true)) results.add(node)
            }
        }
        walk(obj)
        return results.distinct()
    }

    private fun findArrayRecursive(obj: Any, keyToFind: String): JSONArray? {
        if (obj is JSONObject) {
            val value = obj.opt(keyToFind)
            if (value is JSONArray) return value
            val keys = obj.keys()
            while (keys.hasNext()) {
                val nextVal = obj.get(keys.next())
                if (nextVal != null && (nextVal is JSONObject || nextVal is JSONArray)) {
                    val res = findArrayRecursive(nextVal, keyToFind)
                    if (res != null) return res
                }
            }
        } else if (obj is JSONArray) {
            for (i in 0 until obj.length()) {
                val nextVal = obj.get(i)
                if (nextVal != null && (nextVal is JSONObject || nextVal is JSONArray)) {
                    val res = findArrayRecursive(nextVal, keyToFind)
                    if (res != null) return res
                }
            }
        }
        return null
    }

    private fun extractRunsText(obj: Any?): String? {
        if (obj == null) return null
        if (obj is String) return obj.trim().ifEmpty { null }
        if (obj is JSONObject) {
            val runs = obj.optJSONArray("runs")
            if (runs != null && runs.length() > 0) {
                val sb = StringBuilder()
                for (i in 0 until runs.length()) {
                    val text = runs.optJSONObject(i)?.optString("text")
                    if (!text.isNullOrEmpty()) sb.append(text)
                }
                val result = sb.toString().trim()
                if (result.isNotEmpty()) return result
            }
            val simpleText = obj.optString("simpleText").trim()
            if (simpleText.isNotEmpty()) return simpleText
            val textObj = obj.opt("text")
            if (textObj != null && textObj != obj) {
                extractRunsText(textObj)?.let { return it }
            }
        } else if (obj is JSONArray) {
            val sb = StringBuilder()
            for (i in 0 until obj.length()) {
                extractRunsText(obj.opt(i))?.let { sb.append(it) }
            }
            val result = sb.toString().trim()
            if (result.isNotEmpty()) return result
        }
        return null
    }

    private fun extractArtistOnly(raw: String): String {
        if (raw.isBlank()) return raw
        val parts = raw.split("•", "·", "|").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size <= 1) return raw.trim().cleanYouTubeArtist()
        val artist = parts.firstOrNull { !isNonArtistPart(it) }
        return (artist ?: raw).cleanYouTubeArtist()
    }

    private fun isNonArtistPart(part: String): Boolean {
        val p = part.lowercase()
        if (p in TYPE_LABEL_PARTS) return true
        if (p.contains("vista") || p.contains("reproducc") || p.contains("visualizac") ||
            p.contains("view") || p.contains("espectador")
        ) return true
        if (Regex("^\\d{1,2}:\\d{2}(:\\d{2})?$").matches(part)) return true
        if (Regex("^\\d{4}$").matches(part)) return true
        if (Regex(
                "^(hace\\s+)?\\d+\\s*(año|años|mes|meses|semana|semanas|día|días|hora|horas|day|days|week|weeks|month|months|year|years|hour|hours)$",
                RegexOption.IGNORE_CASE,
            ).matches(part)
        ) return true
        return false
    }

    private fun extractItemTitleAndSubtitle(item: JSONObject): Pair<String, String> {
        var title: String? = null
        var subtitle: String? = null

        val flexColumns = item.optJSONArray("flexColumns")
        if (flexColumns != null && flexColumns.length() > 0) {
            val col0 = flexColumns.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?: flexColumns.optJSONObject(0)
            title = extractRunsText(col0?.optJSONObject("text") ?: col0)

            if (flexColumns.length() > 1) {
                val col1 = flexColumns.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    ?: flexColumns.optJSONObject(1)
                subtitle = extractRunsText(col1?.optJSONObject("text") ?: col1)
            }
        }

        if (title.isNullOrBlank()) {
            title = extractRunsText(item.opt("title"))
                ?: extractRunsText(item.opt("headline"))
                ?: extractRunsText(item.opt("text"))
        }

        if (subtitle.isNullOrBlank()) {
            subtitle = extractRunsText(item.opt("subtitle"))
                ?: extractRunsText(item.opt("description"))
                ?: extractRunsText(item.opt("shortBylineText"))
                ?: extractRunsText(item.opt("longBylineText"))
                ?: extractRunsText(item.opt("bylineText"))
        }

        if (title.isNullOrBlank()) {
            val titleObj = item.optJSONObject("title") ?: item.optJSONObject("header")
            if (titleObj != null) title = extractRunsText(titleObj)
        }
        if (subtitle.isNullOrBlank()) {
            val subObj = item.optJSONObject("subtitle") ?: item.optJSONObject("shortBylineText")
            if (subObj != null) subtitle = extractRunsText(subObj)
        }

        if (title.isNullOrBlank()) title = findStringRecursive(item, "text") ?: str(R.string.untitled)
        if (subtitle.isNullOrBlank()) subtitle = findStringRecursive(item, "subtitle") ?: findStringRecursive(item, "name") ?: ""

        return Pair(title.trim(), subtitle.trim())
    }

    private fun determineResultType(item: JSONObject, browse: JSONObject?, watch: JSONObject?, itemId: String): ResultType {
        val pageType = browse?.optJSONObject("browseEndpointContextSupportedConfigs")
            ?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType")
            ?: browse?.optString("pageType")
            ?: ""

        return when {
            itemId.startsWith("MPREb_") || itemId.startsWith("OLAK5uy_") -> ResultType.ALBUM
            itemId.startsWith("UC") -> ResultType.ARTIST
            itemId.startsWith("PL") || itemId.startsWith("VL") || itemId.startsWith("RD") -> ResultType.PLAYLIST
            watch != null || item.has("videoId") || item.has("playlistItemData") || (itemId.length == 11 && !itemId.contains(" ")) -> ResultType.SONG
            pageType.contains("ALBUM", true) -> ResultType.ALBUM
            pageType.contains("ARTIST", true) || pageType.contains("CHANNEL", true) -> ResultType.ARTIST
            pageType.contains("PLAYLIST", true) -> ResultType.PLAYLIST
            browse != null -> ResultType.PLAYLIST
            else -> ResultType.SONG
        }
    }

    private fun mapStreamToSong(item: StreamInfoItem): Song {
        val bestThumb = item.thumbnails.find { it.width == it.height }
            ?: item.thumbnails.maxByOrNull { it.height * it.width }
        return Song(
            id = item.url.substringAfter("v=").substringBefore("&"),
            title = (item.name ?: str(R.string.untitled)).trim(),
            artist = (item.uploaderName ?: str(R.string.unknown)).cleanYouTubeArtist(),
            album = "",
            duration = item.duration.toMinSec(),
            thumbnailUrl = bestThumb?.url?.forceSquareHighRes() ?: "",
            streamUrl = null,
            videoUrl = item.url,
            durationSeconds = item.duration,
            resultType = ResultType.SONG,
        )
    }

    private companion object {
        const val SONG_RADIO_TTL_MS = 30 * 60 * 1000L
        const val SONG_RADIO_MAX_ENTRIES = 24

        val HOME_GARBAGE_TERMS = listOf(
            "suscríbete", "premium", "ofrecido", "join", "membership", "anuncio",
            "publicidad", "patrocinado", "feedback", "ayuda", "términos", "privacidad", "configuración",
        )
        val TYPE_LABEL_PARTS = setOf(
            "canción", "cancion", "song", "video", "vídeo", "álbum", "album",
            "sencillo", "single", "ep", "artista", "artist", "lista", "playlist",
            "mix", "mezcla",
        )
        val RENDERER_KEYS = arrayOf(
            "musicCarouselShelfRenderer", "musicShelfRenderer", "gridRenderer",
            "musicPlaylistShelfRenderer", "musicEditablePlaylistShelfRenderer",
            "musicCardShelfRenderer", "itemSectionRenderer", "musicAlbumReleaseInfoRenderer",
            "musicResponsiveListItemRenderer", "gridPlaylistRenderer", "musicTwoRowItemRenderer",
            "musicMultiRowItemRenderer",
        )
        val CONTAINER_KEYS = arrayOf(
            "contents", "items", "sectionListRenderer", "musicResponsiveListItemRenderer",
            "singleColumnBrowseResultsRenderer", "tabs", "tabRenderer", "content", "musicShelfRenderer",
            "continuationContents", "musicPlaylistShelfContinuationData", "musicShelfContinuationData",
            "sectionListContinuationData", "continuationItems", "actions", "onResponseReceivedActions",
            "gridRenderer", "gridPlaylistRenderer", "musicTwoRowItemRenderer", "musicMultiRowItemRenderer",
        )
        val SECTION_KEYS = arrayOf(
            "musicCarouselShelfRenderer", "musicShelfRenderer", "gridRenderer",
            "musicCardShelfRenderer", "itemSectionRenderer", "sectionListRenderer",
            "musicPlaylistShelfRenderer", "musicDescriptionShelfRenderer",
            "gridPlaylistRenderer", "gridAlbumRenderer", "musicMultiRowItemRenderer",
            "musicVerticalListItemRenderer",
        )
    }
}
