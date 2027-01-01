package com.soundly.cloud

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal data class AudioCacheKey(
    val videoId: String,
    val quality: CloudAudioQuality,
)

/**
 * Cachés L1 (memoria) y L2 (disco) compartidas por `CloudRepository` y sus colaboradores:
 * - Streams resueltos + metadatos en disco (`soundly_stream_cache.json`, sin persistir URLs de CDN).
 * - Secciones del Home (`soundly_home_catalog_cache.json`) y tokens de continuación.
 * - Detalles de playlist/álbum y registro O(1) hash -> videoId.
 */
internal class CloudDiskCache(
    private val context: Context,
    private val repoScope: CoroutineScope,
    private val effectiveQualityProvider: () -> CloudAudioQuality,
) {
    val resolvedStreamCache = ConcurrentHashMap<AudioCacheKey, Pair<Song, Long>>()
    val homeCache = ConcurrentHashMap<String, Pair<List<CloudHomeSection>, Long>>()
    val homeContinuationByCacheKey = ConcurrentHashMap<String, String>()
    val playlistDetailCache = ConcurrentHashMap<String, Pair<List<Song>, Long>>()
    val albumDetailCache = ConcurrentHashMap<String, Pair<AlbumDetailUiState, Long>>()
    /** Cache de playlistSetVideoId (cleanPlaylistId -> (videoId -> setVideoId)) para ACTION_REMOVE_VIDEO. */
    val playlistSetVideoIdsCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    private val knownVideoIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val videoIdByHash = ConcurrentHashMap<Long, String>()

    private val diskCacheFile by lazy { File(context.cacheDir, "soundly_stream_cache.json") }
    private val diskCacheLoadStarted = AtomicBoolean(false)
    private val diskCacheSaveMutex = Mutex()
    private var diskCacheSaveJob: Job? = null

    private val homeDiskCacheFile by lazy { File(context.cacheDir, "soundly_home_catalog_cache.json") }
    private val homeDiskCacheLock = Any()
    private var homeDiskCacheRoot: JSONObject? = null
    @Volatile
    private var homeDiskCacheLoaded = false

    fun currentAudioCacheKey(videoId: String): AudioCacheKey =
        AudioCacheKey(videoId, effectiveQualityProvider())

    fun registerKnownVideoId(videoId: String) {
        if (videoId.isBlank()) return
        knownVideoIds.add(videoId)
        videoIdByHash[videoId.hashCode().toLong()] = videoId
    }

    fun registerKnownVideoIds(ids: Iterable<String>) {
        for (id in ids) {
            if (id.isNotBlank()) {
                knownVideoIds.add(id)
                videoIdByHash[id.hashCode().toLong()] = id
            }
        }
    }

    fun findVideoIdByHash(hashLong: Long): String? = videoIdByHash[hashLong]

    fun putCachedSong(key: AudioCacheKey, song: Song) {
        registerKnownVideoId(key.videoId)
        resolvedStreamCache[key] = song to System.currentTimeMillis()
        saveDiskCacheAsync()
    }

    fun removeStreamCacheForVideoId(videoId: String) {
        resolvedStreamCache.keys.removeIf { it.videoId == videoId }
        saveDiskCacheAsync()
    }

    fun removeStreamCacheKey(key: AudioCacheKey) {
        resolvedStreamCache.remove(key)
        saveDiskCacheAsync()
    }

    fun needsAudioQualityRefresh(videoId: String, streamUrl: String): Boolean {
        val expected = currentAudioCacheKey(videoId)
        if (resolvedStreamCache[expected]?.first?.streamUrl == streamUrl) return false
        return resolvedStreamCache.entries.any { (k, pair) ->
            k.videoId == videoId && k != expected && pair.first.streamUrl == streamUrl
        }
    }

    fun getCachedSong(urlOrId: String): Song? {
        val videoId = extractVideoId(urlOrId)
        return getCachedSong(currentAudioCacheKey(videoId))
    }

    fun getCachedSong(key: AudioCacheKey): Song? {
        val cached = resolvedStreamCache[key]
        if (cached != null && !cached.first.streamUrl.isNullOrBlank() &&
            (System.currentTimeMillis() - cached.second) < STREAM_CACHE_TTL_MS
        ) {
            return cached.first
        }
        return null
    }

    fun updateHomeAuthHistory(fresh: List<CloudHomeSection>) {
        if (fresh.isEmpty()) return
        homeCache.keys.filter { it.startsWith("home_auth") }.forEach { key ->
            val cached = homeCache[key] ?: return@forEach
            val withoutHistory = cached.first.filterNot { it.pageName.equals("HISTORIAL", ignoreCase = true) }
            homeCache[key] = (fresh + withoutHistory) to cached.second
        }
    }

    fun clearSessionCachesAndHomeDisk() {
        homeCache.clear()
        homeContinuationByCacheKey.clear()
        playlistDetailCache.clear()
        albumDetailCache.clear()
        playlistSetVideoIdsCache.clear()
        synchronized(homeDiskCacheLock) {
            homeDiskCacheLoaded = false
            homeDiskCacheRoot = null
        }
        repoScope.launch(Dispatchers.IO) {
            synchronized(homeDiskCacheLock) {
                runCatching { homeDiskCacheFile.delete() }
            }
        }
    }

    fun invalidatePlaylistDetailCache(playlistId: String) {
        val cleanId = if (playlistId.startsWith("VL")) playlistId.removePrefix("VL") else playlistId
        val trimmed = cleanId.trim()
        if (trimmed.isBlank()) return
        playlistDetailCache.keys.filter { key ->
            (if (key.startsWith("VL")) key.removePrefix("VL") else key).trim() == trimmed
        }.forEach {
            playlistDetailCache.remove(it)
        }
    }

    fun loadDiskCache() {
        if (!diskCacheLoadStarted.compareAndSet(false, true)) return
        try {
            if (diskCacheFile.exists()) {
                val jsonStr = diskCacheFile.readText()
                val jsonObject = JSONObject(jsonStr)
                val now = System.currentTimeMillis()
                val keys = jsonObject.keys()
                while (keys.hasNext()) {
                    val videoId = keys.next()
                    val entry = jsonObject.optJSONObject(videoId) ?: continue
                    val timestamp = entry.optLong("timestamp", 0L)
                    if ((now - timestamp) < STREAM_CACHE_TTL_MS) {
                        val song = Song(
                            id = videoId,
                            title = entry.optString("title"),
                            artist = entry.optString("artist"),
                            album = entry.optString("album"),
                            duration = entry.optString("duration"),
                            thumbnailUrl = entry.optString("thumbnailUrl"),
                            streamUrl = "",
                            videoUrl = entry.optString("videoUrl"),
                            durationSeconds = entry.optLong("durationSeconds"),
                            isM4A = entry.optBoolean("isM4A"),
                            resultType = ResultType.SONG
                        )
                        resolvedStreamCache[AudioCacheKey(videoId, CloudAudioQuality.HIGH)] = song to timestamp
                        registerKnownVideoId(videoId)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CloudDiskCache", "Error loading disk stream cache", e)
        }
    }

    fun saveDiskCacheAsync() {
        diskCacheSaveJob?.cancel()
        diskCacheSaveJob = repoScope.launch {
            delay(1_500L)
            diskCacheSaveMutex.withLock {
                try {
                    val jsonObject = JSONObject()
                    val now = System.currentTimeMillis()
                    resolvedStreamCache.forEach { (key, pair) ->
                        val (song, timestamp) = pair
                        if ((now - timestamp) < STREAM_CACHE_TTL_MS) {
                            val entry = JSONObject().apply {
                                put("timestamp", timestamp)
                                put("title", song.title)
                                put("artist", song.artist)
                                put("album", song.album)
                                put("duration", song.duration)
                                put("thumbnailUrl", song.thumbnailUrl)
                                put("videoUrl", song.videoUrl)
                                put("durationSeconds", song.durationSeconds)
                                put("isM4A", song.isM4A)
                            }
                            val previous = jsonObject.optJSONObject(key.videoId)
                            if (previous == null || timestamp >= previous.optLong("timestamp")) {
                                jsonObject.put(key.videoId, entry)
                            }
                        }
                    }
                    val tmpFile = File(diskCacheFile.parentFile, "${diskCacheFile.name}.tmp")
                    tmpFile.writeText(jsonObject.toString())
                    if (!tmpFile.renameTo(diskCacheFile)) {
                        tmpFile.copyTo(diskCacheFile, overwrite = true)
                        tmpFile.delete()
                    }
                } catch (e: Exception) {
                    android.util.Log.e("CloudDiskCache", "Error saving disk stream cache", e)
                }
            }
        }
    }

    fun loadHomeDiskCache() {
        if (homeDiskCacheLoaded) return
        synchronized(homeDiskCacheLock) {
            if (homeDiskCacheLoaded) return
            try {
                if (!homeDiskCacheFile.exists()) return
                val root = JSONObject(homeDiskCacheFile.readText())
                homeDiskCacheRoot = root
                val now = System.currentTimeMillis()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val cacheKey = keys.next()
                    val entry = root.optJSONObject(cacheKey) ?: continue
                    val timestamp = entry.optLong("timestamp", 0L)
                    if (now - timestamp > HOME_DISK_CACHE_TTL_MS) continue
                    val sectionsArr = entry.optJSONArray("sections") ?: continue
                    val sections = ArrayList<CloudHomeSection>(sectionsArr.length())
                    for (i in 0 until sectionsArr.length()) {
                        val secObj = sectionsArr.optJSONObject(i) ?: continue
                        val title = secObj.optString("title")
                        val pageName = secObj.optString("pageName")
                        val isPersonalized = secObj.optBoolean("isPersonalized", false)
                        val itemsArr = secObj.optJSONArray("items") ?: continue
                        val items = ArrayList<CloudHomeItem>(itemsArr.length())
                        for (j in 0 until itemsArr.length()) {
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            val id = itemObj.optString("id")
                            if (id.isBlank()) continue
                            items.add(
                                CloudHomeItem(
                                    id = id,
                                    title = itemObj.optString("title"),
                                    subtitle = itemObj.optString("subtitle"),
                                    thumbnailUrl = itemObj.optString("thumbnailUrl"),
                                    type = runCatching {
                                        ResultType.valueOf(itemObj.optString("type"))
                                    }.getOrDefault(ResultType.SONG),
                                    videoUrl = itemObj.optString("videoUrl"),
                                    feedbackToken = itemObj.optString("feedbackToken").takeIf { it.isNotBlank() },
                                    isExplicit = itemObj.optBoolean("isExplicit"),
                                )
                            )
                        }
                        if (items.isNotEmpty()) {
                            sections.add(CloudHomeSection(title, items, pageName, isPersonalized))
                        }
                    }
                    if (sections.isNotEmpty()) {
                        homeCache[cacheKey] = sections to timestamp
                        android.util.Log.d("CloudDiskCache", "Home en disco restaurado: ${sections.size} secciones ($cacheKey)")
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("CloudDiskCache", "No se pudo restaurar el Home en disco: ${e.message}")
            } finally {
                homeDiskCacheLoaded = true
            }
        }
    }

    fun persistHomeCacheAsync(cacheKey: String, sections: List<CloudHomeSection>) {
        if (sections.isEmpty()) return
        repoScope.launch(Dispatchers.IO) {
            synchronized(homeDiskCacheLock) {
                try {
                    val now = System.currentTimeMillis()
                    val root = homeDiskCacheRoot ?: (if (homeDiskCacheFile.exists()) {
                        runCatching { JSONObject(homeDiskCacheFile.readText()) }.getOrElse { JSONObject() }
                    } else {
                        JSONObject()
                    }).also { homeDiskCacheRoot = it }

                    // Purgar entradas vencidas para evitar crecimiento indefinido del JSON en disco.
                    val expiredKeys = mutableListOf<String>()
                    val existingKeys = root.keys()
                    while (existingKeys.hasNext()) {
                        val key = existingKeys.next()
                        val ts = root.optJSONObject(key)?.optLong("timestamp", 0L) ?: 0L
                        if (now - ts > HOME_DISK_CACHE_TTL_MS) {
                            expiredKeys.add(key)
                        }
                    }
                    expiredKeys.forEach { root.remove(it) }

                    val sectionsArr = JSONArray()
                    sections.forEach { section ->
                        val itemsArr = JSONArray()
                        section.items.forEach { item ->
                            itemsArr.put(JSONObject().apply {
                                put("id", item.id)
                                put("title", item.title)
                                put("subtitle", item.subtitle)
                                put("thumbnailUrl", item.thumbnailUrl)
                                put("type", item.type.name)
                                put("videoUrl", item.videoUrl)
                                put("isExplicit", item.isExplicit)
                                item.feedbackToken?.let { put("feedbackToken", it) }
                            })
                        }
                        sectionsArr.put(JSONObject().apply {
                            put("title", section.title)
                            put("pageName", section.pageName)
                            put("isPersonalized", section.isPersonalized)
                            put("items", itemsArr)
                        })
                    }
                    root.put(cacheKey, JSONObject().apply {
                        put("timestamp", now)
                        put("sections", sectionsArr)
                    })
                    val tmpFile = File(homeDiskCacheFile.parentFile, "${homeDiskCacheFile.name}.tmp")
                    tmpFile.bufferedWriter().use { it.write(root.toString()) }
                    if (!tmpFile.renameTo(homeDiskCacheFile)) {
                        tmpFile.copyTo(homeDiskCacheFile, overwrite = true)
                        tmpFile.delete()
                    }
                } catch (e: Exception) {
                    android.util.Log.w("CloudDiskCache", "No se pudo persistir el Home en disco: ${e.message}")
                }
            }
        }
    }

    companion object {
        const val HOME_CACHE_TTL_MS = 5 * 60 * 1000L
        const val HOME_DISK_CACHE_TTL_MS = 24 * 60 * 60 * 1000L
        const val DETAIL_CACHE_TTL_MS = 30 * 60 * 1000L
        const val STREAM_CACHE_TTL_MS = 4 * 3600 * 1000L

        fun cleanPlaylistId(playlistId: String): String =
            if (playlistId.startsWith("VL")) playlistId.removePrefix("VL") else playlistId

        fun extractVideoId(urlOrId: String): String = when {
            urlOrId.contains("v=") -> urlOrId.substringAfter("v=").substringBefore("&")
            urlOrId.contains("youtu.be/") -> urlOrId.substringAfter("youtu.be/").substringBefore("?")
            urlOrId.length == 11 && !urlOrId.startsWith("http") -> urlOrId
            else -> urlOrId.substringAfterLast("/").substringBefore("?").takeIf { it.length == 11 } ?: urlOrId
        }
    }
}
