package com.soundly.cloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Mutaciones de biblioteca e índices en memoria sincronizados con YouTube Music:
 * - Índice de likes (`VLLM`) y endpoint `like/like` / `like/removelike`
 * - Suscripciones a artistas y podcasts guardados
 * - CRUD de playlists (`playlist/create`, `playlist/delete`, `browse/edit_playlist`) e índice inverso
 */
internal class CloudLibraryMutations(
    private val configClient: InnerTubeConfigClient,
    private val diskCache: CloudDiskCache,
    private val catalogService: CloudCatalogService,
) {
    private val _likedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val likedVideoIdsFlow: StateFlow<Set<String>> = _likedVideoIds.asStateFlow()

    private val _playlistMembership = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val playlistMembershipFlow: StateFlow<Map<String, Set<String>>> = _playlistMembership.asStateFlow()

    @Volatile
    private var cachedUserPlaylists: List<Playlist>? = null
    private val playlistVideoIdsCache = ConcurrentHashMap<String, Set<String>>()
    private val recentlyDeletedPlaylistIds = ConcurrentHashMap<String, Long>()
    private val membershipSyncMutex = Mutex()

    fun clearSessionState() {
        _likedVideoIds.value = emptySet()
        _playlistMembership.value = emptyMap()
        playlistVideoIdsCache.clear()
        recentlyDeletedPlaylistIds.clear()
        cachedUserPlaylists = null
    }

    private fun buildWebRemixMutationContext(): JSONObject {
        val downloader = configClient.downloader
        return JSONObject().apply {
            put("client", JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", downloader.getClientVersion().ifBlank { InnerTubeConfigClient.FALLBACK_WEB_REMIX_VERSION })
                put("hl", "es")
                put("gl", "MX")
                downloader.getVisitorData()?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) }
            })
        }
    }

    suspend fun setArtistSubscription(channelId: String, subscribe: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (channelId.isBlank()) return@withContext false
            try {
                configClient.ensureInitialized()
                val cookies = configClient.downloader.getCookies()?.takeIf { it.isNotBlank() } ?: run {
                    android.util.Log.w("CloudLibraryMutations", "setArtistSubscription: sin sesión de YouTube Music")
                    return@withContext false
                }
                val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                    android.util.Log.w("CloudLibraryMutations", "setArtistSubscription: sin InnerTube API key tras refrescar config")
                    return@withContext false
                }
                val endpoint = if (subscribe) "subscribe" else "unsubscribe"
                val url = configClient.buildInnerTubeUrl(
                    endpoint = "subscription/$endpoint",
                    apiKey = apiKey,
                    extraParams = mapOf("alt" to "json"),
                )

                val body = JSONObject().apply {
                    put("channelIds", JSONArray().apply { put(channelId) })
                    put("context", JSONObject().apply {
                        put("client", JSONObject().apply {
                            put("clientName", "WEB_REMIX")
                            put(
                                "clientVersion",
                                configClient.downloader.getClientVersion().ifBlank { InnerTubeConfigClient.FALLBACK_WEB_REMIX_VERSION }
                            )
                            put("hl", "es")
                            put("gl", "MX")
                        })
                        put("user", JSONObject())
                    })
                }.toString()

                val mediaType = "application/json; charset=utf-8".toMediaType()
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(body.toByteArray().toRequestBody(mediaType))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("User-Agent", InnerTubeConfigClient.WEB_USER_AGENT)
                    .header("Cookie", cookies)
                    .header("Origin", InnerTubeConfigClient.MUSIC_ORIGIN)
                    .header("X-Origin", InnerTubeConfigClient.MUSIC_ORIGIN)
                    .header("X-Goog-AuthUser", configClient.downloader.getAuthUser())

                configClient.downloader.generateSapisidHash(cookies, InnerTubeConfigClient.MUSIC_ORIGIN)?.let {
                    reqBuilder.header("Authorization", it)
                }
                configClient.downloader.getVisitorData()?.let { reqBuilder.header("X-Goog-Visitor-Id", it) }
                configClient.downloader.getIdentityToken()?.takeIf { it.isNotEmpty() }?.let {
                    reqBuilder.header("X-YouTube-Identity-Token", it)
                }

                sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val ok = resp.isSuccessful
                    android.util.Log.i(
                        "CloudLibraryMutations",
                        "${if (ok) "✅" else "⚠️"} [Subscription] ${if (subscribe) "Suscripción" else "Baja"} de $channelId | HTTP ${resp.code}"
                    )
                    ok
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CloudLibraryMutations", "Error setArtistSubscription: ${e.message}", e)
                false
            }
        }

    suspend fun getSubscribedArtists(): List<Artist> = withContext(Dispatchers.IO) {
        if (configClient.getCookies().isNullOrEmpty()) return@withContext emptyList()
        try {
            catalogService.getBrowseSections("FEmusic_library_corpus_artists", "SUSCRIPCIONES")
                .flatMap { section -> section.items }
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { it.id }
                .map { item ->
                    Artist(
                        id = item.id,
                        name = item.title,
                        thumbnailUrl = item.thumbnailUrl,
                        url = "${InnerTubeConfigClient.MUSIC_ORIGIN}/channel/${item.id}",
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error getSubscribedArtists: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getUserPodcasts(): List<CloudHomeItem> = withContext(Dispatchers.IO) {
        configClient.ensureInitialized()
        try {
            if (configClient.getCookies().isNullOrEmpty()) return@withContext emptyList()

            val libraryPodcastBrowseIds = listOf(
                "FEmusic_library_non_music_audio_list",
                "FEmusic_library_non_music_audio_channels_list",
                "FEmusic_library_podcasts",
            )
            val collected = coroutineScope {
                libraryPodcastBrowseIds.map { browseId ->
                    async(Dispatchers.IO) {
                        runCatching {
                            catalogService.getBrowseSections(browseId, "USER_PODCASTS")
                                .flatMap { it.items }
                                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }.toMutableList()

            if (collected.isEmpty()) {
                val landingPodcasts = runCatching {
                    catalogService.getBrowseSections("FEmusic_library_landing", "BIBLIOTECA")
                        .flatMap { section ->
                            val sectionIsPodcast = section.title.contains("podcast", ignoreCase = true) ||
                                section.title.contains("episodio", ignoreCase = true)
                            section.items.filter { item ->
                                sectionIsPodcast ||
                                    item.id.startsWith("MPSP") ||
                                    item.id.startsWith("VLSE") ||
                                    item.id.startsWith("VLRDPN") ||
                                    item.id.startsWith("SE") ||
                                    item.subtitle.contains("podcast", ignoreCase = true) ||
                                    item.subtitle.contains("episodio", ignoreCase = true)
                            }
                        }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                }.getOrDefault(emptyList())
                collected.addAll(landingPodcasts)
            }

            collected.distinctBy { it.id.removePrefix("VL").removePrefix("MPSP") + "|" + it.title.lowercase() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error getUserPodcasts: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun getUserPlaylists(forceRefresh: Boolean = false): List<Playlist> = withContext(Dispatchers.IO) {
        val cookies = configClient.getCookies()
        if (cookies.isNullOrEmpty()) {
            cachedUserPlaylists = null
            return@withContext emptyList()
        }

        configClient.refreshInnerTubeConfig()

        val now = System.currentTimeMillis()
        recentlyDeletedPlaylistIds.entries.removeIf { (_, ts) -> now - ts > 30_000L }

        if (!forceRefresh && cachedUserPlaylists != null) {
            val fixed = withLikedCount(
                cachedUserPlaylists!!.filterNot { recentlyDeletedPlaylistIds.containsKey(CloudDiskCache.cleanPlaylistId(it.id)) }
            )
            cachedUserPlaylists = fixed
            return@withContext fixed
        }

        val resultList = mutableListOf<Playlist>()
        val seenIds = mutableSetOf<String>()

        fun processItem(item: CloudHomeItem) {
            val isPlaylist = item.type == ResultType.PLAYLIST ||
                item.id.startsWith("VL") ||
                item.id.startsWith("PL") ||
                item.id.startsWith("RD") ||
                item.id.startsWith("FEmusic_") ||
                item.id == "VLLM"

            if (isPlaylist && item.id.isNotBlank() && seenIds.add(item.id)) {
                val digits = item.subtitle.split(" ").firstOrNull { s -> s.all { it.isDigit() } }?.toIntOrNull() ?: 0
                resultList.add(
                    Playlist(
                        id = item.id,
                        title = item.title,
                        uploader = item.subtitle.ifBlank { "YouTube Music" },
                        thumbnailUrl = item.thumbnailUrl,
                        songCount = digits,
                    )
                )
            }
        }

        val targetBrowseIds = listOf("FEmusic_liked_playlists", "FEmusic_library_playlists", "FEmusic_library_landing")
        val perBrowseSections = coroutineScope {
            targetBrowseIds.map { browseId ->
                async(Dispatchers.IO) {
                    val sections = mutableListOf<CloudHomeSection>()
                    try {
                        catalogService.fetchInnerTubeBrowse(browseId, "USER_PLAYLISTS", null, null, 0) { section ->
                            sections.add(section)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("CloudLibraryMutations", "Error fetching user playlists ($browseId): ${e.message}")
                    }
                    sections
                }
            }.awaitAll()
        }
        perBrowseSections.forEach { sections ->
            sections.forEach { section ->
                section.items.forEach { processItem(it) }
            }
        }

        val filtered = resultList.filterNot { recentlyDeletedPlaylistIds.containsKey(CloudDiskCache.cleanPlaylistId(it.id)) }
        val fixed = withLikedCount(filtered)
        cachedUserPlaylists = fixed
        fixed
    }

    private fun withLikedCount(list: List<Playlist>): List<Playlist> {
        val likedCount = _likedVideoIds.value.size
        val index = list.indexOfFirst { it.id == "VLLM" || it.id == "LM" }
        return if (index >= 0) {
            if (likedCount <= 0) {
                list
            } else {
                list.toMutableList().also { it[index] = it[index].copy(songCount = likedCount) }
            }
        } else {
            listOf(
                Playlist(
                    id = "VLLM",
                    title = "Me gusta",
                    uploader = "YouTube Music",
                    thumbnailUrl = "",
                    songCount = likedCount,
                )
            ) + list
        }
    }

    suspend fun addSongToPlaylist(playlistId: String, videoId: String): Boolean = withContext(Dispatchers.IO) {
        val success = addOrRemoveSongFromPlaylistInternal(playlistId, videoId, remove = false)
        if (success) markVideoAddedToPlaylist(playlistId, videoId)
        success
    }

    suspend fun removeSongFromPlaylist(
        playlistId: String,
        videoId: String,
        setVideoId: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanVid = videoId.trim()
        val cleanPid = CloudDiskCache.cleanPlaylistId(playlistId.trim())
        if (cleanVid.isBlank() || cleanPid.isBlank()) return@withContext false

        var resolvedSetVideoId = setVideoId?.takeIf { it.isNotBlank() }
            ?: diskCache.playlistSetVideoIdsCache[cleanPid]?.get(cleanVid)

        if (resolvedSetVideoId.isNullOrBlank()) {
            runCatching { catalogService.getRawPlaylistDetail(cleanPid, "", "", bypassCache = true) }
            resolvedSetVideoId = diskCache.playlistSetVideoIdsCache[cleanPid]?.get(cleanVid)
        }

        var success = false
        if (!resolvedSetVideoId.isNullOrBlank()) {
            success = removeSongBySetVideoIdInternal(cleanPid, cleanVid, resolvedSetVideoId)
            if (!success && setVideoId.isNullOrBlank()) {
                runCatching { catalogService.getRawPlaylistDetail(cleanPid, "", "", bypassCache = true) }
                val refreshedSetVideoId = diskCache.playlistSetVideoIdsCache[cleanPid]?.get(cleanVid)
                if (!refreshedSetVideoId.isNullOrBlank() && refreshedSetVideoId != resolvedSetVideoId) {
                    success = removeSongBySetVideoIdInternal(cleanPid, cleanVid, refreshedSetVideoId)
                }
            }
        }

        if (!success) {
            success = addOrRemoveSongFromPlaylistInternal(cleanPid, cleanVid, remove = true)
        }

        if (success) {
            markVideoRemovedFromPlaylist(playlistId, cleanVid)
            diskCache.invalidatePlaylistDetailCache(cleanPid)
        }
        success
    }

    suspend fun deletePlaylist(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanPid = CloudDiskCache.cleanPlaylistId(playlistId.trim())
            if (cleanPid.isBlank()) return@withContext false
            val cookies = configClient.downloader.getCookies()
            if (cookies.isNullOrEmpty()) {
                android.util.Log.w("CloudLibraryMutations", "deletePlaylist: sin cookies de sesión activas")
                return@withContext false
            }
            val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                android.util.Log.w("CloudLibraryMutations", "deletePlaylist: sin InnerTube API key tras refrescar config")
                return@withContext false
            }

            val body = JSONObject().apply {
                put("playlistId", cleanPid)
                put("context", buildWebRemixMutationContext())
            }.toString()

            val request = org.schabi.newpipe.extractor.downloader.Request(
                "POST",
                configClient.buildInnerTubeUrl("playlist/delete", apiKey),
                configClient.buildWebRemixHeaders(apiKey = apiKey),
                body.toByteArray(),
                Localization.DEFAULT,
                true,
            )

            val response = configClient.downloader.execute(request)
            val respBody = response.responseBody() ?: ""
            val ok = isEditPlaylistSucceeded(response.responseCode(), respBody)
            android.util.Log.i("CloudLibraryMutations", "deletePlaylist($cleanPid): code=${response.responseCode()} ok=$ok")
            if (ok) {
                recentlyDeletedPlaylistIds[cleanPid] = System.currentTimeMillis()
                markPlaylistDeleted(cleanPid)
            }
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error en deletePlaylist($playlistId): ${e.message}", e)
            false
        }
    }

    suspend fun addSongsToPlaylistBatch(playlistId: String, videoIds: List<String>): Boolean = withContext(Dispatchers.IO) {
        val cleanIds = videoIds.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return@withContext true

        var allOk = true
        for (chunk in cleanIds.chunked(50)) {
            val ok = addVideosBatchInternal(playlistId, chunk)
            if (ok) {
                diskCache.registerKnownVideoIds(chunk)
                chunk.forEach { markVideoAddedToPlaylist(playlistId, it) }
            } else {
                allOk = false
            }
        }
        allOk
    }

    fun seedPlaylistDetailCache(playlistId: String, songs: List<Song>) {
        val cleanId = CloudDiskCache.cleanPlaylistId(playlistId)
        if (cleanId.isNotBlank() && songs.isNotEmpty()) {
            diskCache.registerKnownVideoIds(songs.map { it.id }.filter { it.isNotBlank() })
            diskCache.playlistDetailCache[cleanId] = songs.distinctBy { it.id } to System.currentTimeMillis()
        }
    }

    suspend fun createPlaylist(
        title: String,
        videoIds: List<String> = emptyList(),
        privacyStatus: String = "PRIVATE",
        description: String = "",
        thumbnailUrl: String = "",
    ): Playlist? = withContext(Dispatchers.IO) {
        try {
            val cookies = configClient.downloader.getCookies()
            if (cookies.isNullOrEmpty()) {
                android.util.Log.w("CloudLibraryMutations", "createPlaylist: sin cookies de sesión activas")
                return@withContext null
            }
            val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                android.util.Log.w("CloudLibraryMutations", "createPlaylist: sin InnerTube API key tras refrescar config")
                return@withContext null
            }
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) return@withContext null

            val normalizedPrivacy = when (privacyStatus.uppercase(Locale.ROOT)) {
                "PUBLIC", "UNLISTED", "PRIVATE" -> privacyStatus.uppercase(Locale.ROOT)
                else -> "PRIVATE"
            }
            val cleanVideoIds = videoIds.map { it.trim() }.filter { it.isNotBlank() }
            val contextObj = buildWebRemixMutationContext()
            val url = configClient.buildInnerTubeUrl("playlist/create", apiKey)
            val headers = configClient.buildWebRemixHeaders(apiKey = apiKey)

            suspend fun executeCreate(initialBatch: List<String>): Pair<Int, String> {
                val body = JSONObject().apply {
                    put("title", cleanTitle)
                    put("description", description)
                    put("privacyStatus", normalizedPrivacy)
                    if (initialBatch.isNotEmpty()) {
                        put("videoIds", JSONArray(initialBatch))
                    }
                    put("context", contextObj)
                }.toString()

                val request = org.schabi.newpipe.extractor.downloader.Request(
                    "POST",
                    url,
                    headers,
                    body.toByteArray(),
                    Localization.DEFAULT,
                    true,
                )
                val response = configClient.downloader.execute(request)
                return response.responseCode() to (response.responseBody() ?: "")
            }

            val initialBatch = cleanVideoIds.take(50)
            var (code, respBody) = executeCreate(initialBatch)
            var usedInitialBatch = initialBatch.isNotEmpty()

            if ((code != 200 || runCatching { JSONObject(respBody).optString("playlistId").isBlank() }.getOrDefault(true)) && usedInitialBatch) {
                val retry = executeCreate(emptyList())
                code = retry.first
                respBody = retry.second
                usedInitialBatch = false
            }

            if (code != 200) return@withContext null

            val playlistId = runCatching {
                val root = JSONObject(respBody)
                root.optString("playlistId").ifBlank { null }
                    ?: catalogService.findStringRecursive(root, "playlistId")?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: return@withContext null

            diskCache.registerKnownVideoIds(cleanVideoIds)
            if (usedInitialBatch) {
                initialBatch.forEach { markVideoAddedToPlaylist(playlistId, it) }
                val remaining = cleanVideoIds.drop(50)
                if (remaining.isNotEmpty()) {
                    addSongsToPlaylistBatch(playlistId, remaining)
                }
            } else if (cleanVideoIds.isNotEmpty()) {
                addSongsToPlaylistBatch(playlistId, cleanVideoIds)
            }

            cachedUserPlaylists = null

            Playlist(
                id = playlistId,
                title = cleanTitle,
                uploader = "YouTube Music",
                thumbnailUrl = thumbnailUrl,
                songCount = cleanVideoIds.size,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error en createPlaylist: ${e.message}", e)
            null
        }
    }

    suspend fun refreshLikedVideoIds(forceRefresh: Boolean = false): Set<String> = withContext(Dispatchers.IO) {
        if (!forceRefresh && _likedVideoIds.value.isNotEmpty()) return@withContext _likedVideoIds.value
        if (configClient.getCookies().isNullOrEmpty()) return@withContext _likedVideoIds.value

        val loaded = runCatching {
            catalogService.getRawPlaylistDetail("VLLM", "", "")
                .map { it.id }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrNull()

        if (loaded != null) {
            _likedVideoIds.value = loaded
            diskCache.registerKnownVideoIds(loaded)
        }
        _likedVideoIds.value
    }

    fun isSongLiked(videoId: String): Boolean = videoId.isNotBlank() && videoId in _likedVideoIds.value

    private fun applyLikedStateLocally(videoId: String, isLiked: Boolean) {
        if (videoId.isBlank()) return
        _likedVideoIds.value = if (isLiked) _likedVideoIds.value + videoId else _likedVideoIds.value - videoId
    }

    suspend fun getPlaylistVideoIds(playlistId: String, forceRefresh: Boolean = false): Set<String> {
        val key = playlistId.trim()
        if (!forceRefresh) {
            playlistVideoIdsCache[key]?.let { return it }
        }
        val loaded = runCatching {
            catalogService.getRawPlaylistDetail(CloudDiskCache.cleanPlaylistId(key), "", "")
                .map { it.id }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrNull() ?: return playlistVideoIdsCache[key] ?: emptySet()

        diskCache.registerKnownVideoIds(loaded)
        playlistVideoIdsCache[key] = loaded
        return loaded
    }

    suspend fun syncPlaylistMembership(playlistIds: List<String>, concurrency: Int = 2): Map<String, Set<String>> =
        withContext(Dispatchers.IO) {
            val targets = playlistIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (targets.isEmpty()) return@withContext _playlistMembership.value

            membershipSyncMutex.withLock {
                val semaphore = Semaphore(concurrency.coerceAtLeast(1))
                val fetched = coroutineScope {
                    targets.map { id ->
                        async { semaphore.withPermit { id to getPlaylistVideoIds(id) } }
                    }.awaitAll()
                }

                val inverse = mutableMapOf<String, MutableSet<String>>()
                fetched.forEach { (playlistId, videoIds) ->
                    videoIds.forEach { videoId ->
                        inverse.getOrPut(videoId) { mutableSetOf() }.add(playlistId)
                    }
                }
                _playlistMembership.value = inverse.mapValues { it.value.toSet() }
                _playlistMembership.value
            }
        }

    fun markVideoAddedToPlaylist(playlistId: String, videoId: String) {
        if (videoId.isBlank()) return
        val key = playlistId.trim()
        val cleanId = CloudDiskCache.cleanPlaylistId(key)
        playlistVideoIdsCache.keys.filter { CloudDiskCache.cleanPlaylistId(it) == cleanId }.forEach { k ->
            playlistVideoIdsCache[k]?.let { playlistVideoIdsCache[k] = it + videoId }
        }
        playlistVideoIdsCache[key]?.let { playlistVideoIdsCache[key] = it + videoId }
        _playlistMembership.value = _playlistMembership.value.toMutableMap().apply {
            this[videoId] = (this[videoId] ?: emptySet()) + key
        }
    }

    fun markVideoRemovedFromPlaylist(playlistId: String, videoId: String) {
        if (videoId.isBlank()) return
        val cleanId = CloudDiskCache.cleanPlaylistId(playlistId.trim())
        playlistVideoIdsCache.keys.filter { CloudDiskCache.cleanPlaylistId(it) == cleanId }.forEach { k ->
            playlistVideoIdsCache[k]?.let { playlistVideoIdsCache[k] = it - videoId }
        }
        diskCache.playlistSetVideoIdsCache[cleanId]?.remove(videoId)
        _playlistMembership.value = _playlistMembership.value.toMutableMap().apply {
            val existing = this[videoId] ?: return@apply
            val updated = existing.filterNot { CloudDiskCache.cleanPlaylistId(it) == cleanId }.toSet()
            if (updated.isEmpty()) remove(videoId) else this[videoId] = updated
        }
    }

    fun markPlaylistDeleted(playlistId: String) {
        val cleanId = CloudDiskCache.cleanPlaylistId(playlistId.trim())
        if (cleanId.isBlank()) return
        diskCache.invalidatePlaylistDetailCache(cleanId)
        playlistVideoIdsCache.keys.filter { CloudDiskCache.cleanPlaylistId(it) == cleanId }.forEach { playlistVideoIdsCache.remove(it) }
        diskCache.playlistSetVideoIdsCache.remove(cleanId)
        cachedUserPlaylists = cachedUserPlaylists?.filterNot { CloudDiskCache.cleanPlaylistId(it.id) == cleanId }
        _playlistMembership.value = _playlistMembership.value.mapValues { (_, set) ->
            set.filterNot { CloudDiskCache.cleanPlaylistId(it) == cleanId }.toSet()
        }.filterValues { it.isNotEmpty() }
    }

    fun invalidatePlaylistCache() {
        playlistVideoIdsCache.clear()
        diskCache.playlistSetVideoIdsCache.clear()
        _playlistMembership.value = emptyMap()
    }

    suspend fun likeSong(videoId: String, isLiked: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = configClient.downloader.getCookies()
            if (cookies.isNullOrBlank()) {
                android.util.Log.w("CloudLibraryMutations", "likeSong: sin cookies de sesión activas")
                return@withContext false
            }
            val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                android.util.Log.w("CloudLibraryMutations", "likeSong: sin InnerTube API key tras refrescar config")
                return@withContext false
            }

            val endpoint = if (isLiked) "like/like" else "like/removelike"
            val body = JSONObject().apply {
                put("target", JSONObject().apply { put("videoId", videoId) })
                if (isLiked) put("rating", "LIKE")
                put("context", buildWebRemixMutationContext())
            }.toString()

            val request = org.schabi.newpipe.extractor.downloader.Request(
                "POST",
                configClient.buildInnerTubeUrl(endpoint, apiKey),
                configClient.buildWebRemixHeaders(apiKey = apiKey),
                body.toByteArray(),
                Localization.DEFAULT,
                true,
            )

            val response = configClient.downloader.execute(request)
            val success = response.responseCode() in 200..204
            if (success) {
                applyLikedStateLocally(videoId, isLiked)
            }
            success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error in likeSong $videoId: ${e.message}", e)
            false
        }
    }

    private fun isEditPlaylistSucceeded(code: Int, respBody: String): Boolean {
        if (code !in 200..204) return false
        val json = runCatching { JSONObject(respBody) }.getOrNull() ?: return true
        if (json.has("error")) return false
        val status = json.optString("status").takeIf { it.isNotBlank() }
        return status == null || status == "STATUS_SUCCEEDED"
    }

    private fun cacheAddedSetVideoIds(cleanPlaylistId: String, respBody: String) {
        val results = runCatching { JSONObject(respBody).optJSONArray("playlistEditResults") }.getOrNull() ?: return
        val map = diskCache.playlistSetVideoIdsCache.getOrPut(cleanPlaylistId) { ConcurrentHashMap() }
        for (i in 0 until results.length()) {
            val added = results.optJSONObject(i)
                ?.optJSONObject("playlistEditVideoAddedResultData") ?: continue
            val vid = added.optString("videoId").takeIf { it.isNotBlank() } ?: continue
            val svid = added.optString("setVideoId").takeIf { it.isNotBlank() } ?: continue
            map[vid] = svid
        }
    }

    private suspend fun executeEditPlaylist(
        cleanPlaylistId: String,
        actions: JSONArray,
        cacheSetVideoIdsOnSuccess: Boolean,
        operationLabel: String,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val cookies = configClient.downloader.getCookies()
            if (cookies.isNullOrEmpty()) {
                android.util.Log.w("CloudLibraryMutations", "$operationLabel: sin cookies de sesión activas")
                return@withContext false
            }
            val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                android.util.Log.w("CloudLibraryMutations", "$operationLabel: sin InnerTube API key tras refrescar config")
                return@withContext false
            }

            val body = JSONObject().apply {
                put("playlistId", cleanPlaylistId)
                put("actions", actions)
                put("context", buildWebRemixMutationContext())
            }.toString()

            val request = org.schabi.newpipe.extractor.downloader.Request(
                "POST",
                configClient.buildInnerTubeUrl("browse/edit_playlist", apiKey),
                configClient.buildWebRemixHeaders(apiKey = apiKey),
                body.toByteArray(),
                Localization.DEFAULT,
                true,
            )

            val response = configClient.downloader.execute(request)
            val respBody = response.responseBody() ?: ""
            val ok = isEditPlaylistSucceeded(response.responseCode(), respBody)
            android.util.Log.i("CloudLibraryMutations", "$operationLabel: code=${response.responseCode()} ok=$ok")
            if (ok) {
                if (cacheSetVideoIdsOnSuccess) cacheAddedSetVideoIds(cleanPlaylistId, respBody)
                diskCache.invalidatePlaylistDetailCache(cleanPlaylistId)
                cachedUserPlaylists = null
            }
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CloudLibraryMutations", "Error in $operationLabel: ${e.message}", e)
            false
        }
    }

    private suspend fun removeSongBySetVideoIdInternal(
        cleanPlaylistId: String,
        videoId: String,
        setVideoId: String,
    ): Boolean {
        val actions = JSONArray().apply {
            put(JSONObject().apply {
                put("action", "ACTION_REMOVE_VIDEO")
                put("setVideoId", setVideoId)
                put("removedVideoId", videoId)
            })
        }
        return executeEditPlaylist(
            cleanPlaylistId = cleanPlaylistId,
            actions = actions,
            cacheSetVideoIdsOnSuccess = false,
            operationLabel = "edit_playlist(ACTION_REMOVE_VIDEO $videoId -> $cleanPlaylistId)",
        )
    }

    private suspend fun addOrRemoveSongFromPlaylistInternal(
        playlistId: String,
        videoId: String,
        remove: Boolean,
    ): Boolean {
        val cleanPlaylistId = CloudDiskCache.cleanPlaylistId(playlistId)
        val actionName = if (remove) "ACTION_REMOVE_VIDEO_BY_VIDEO_ID" else "ACTION_ADD_VIDEO"
        val actions = JSONArray().apply {
            put(JSONObject().apply {
                put("action", actionName)
                if (remove) {
                    put("removedVideoId", videoId)
                } else {
                    put("addedVideoId", videoId)
                    put("dedupeOption", "DEDUPE_OPTION_SKIP")
                }
            })
        }
        return executeEditPlaylist(
            cleanPlaylistId = cleanPlaylistId,
            actions = actions,
            cacheSetVideoIdsOnSuccess = !remove,
            operationLabel = "edit_playlist(${if (remove) "remove" else "add"} $videoId -> $cleanPlaylistId)",
        )
    }

    private suspend fun addVideosBatchInternal(playlistId: String, videoIds: List<String>): Boolean {
        if (videoIds.isEmpty()) return true
        val cleanPlaylistId = CloudDiskCache.cleanPlaylistId(playlistId)
        val actionsArray = JSONArray().apply {
            videoIds.forEach { videoId ->
                put(JSONObject().apply {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                    put("dedupeOption", "DEDUPE_OPTION_SKIP")
                })
            }
        }
        return executeEditPlaylist(
            cleanPlaylistId = cleanPlaylistId,
            actions = actionsArray,
            cacheSetVideoIdsOnSuccess = true,
            operationLabel = "edit_playlist(batch ${videoIds.size} videos -> $cleanPlaylistId)",
        )
    }
}
