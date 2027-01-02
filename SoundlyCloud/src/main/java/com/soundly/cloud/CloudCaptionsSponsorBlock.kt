package com.soundly.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolución de videoclips silenciosos ([MutedVideo]) y para Cast, y búsqueda del videoclip oficial.
 */
internal class CloudCaptionsSponsorBlock(
    private val configClient: InnerTubeConfigClient,
    private val streamResolver: CloudStreamResolver,
    private val playbackSettings: StateFlow<CloudPlaybackSettings>,
    private val connectionMonitor: CloudConnectionMonitor,
) {
    private val mutedVideoCache = LinkedHashMap<Pair<String, CloudVideoQuality>, Pair<MutedVideo, Long>>(16, 0.75f, true)
    private val castVideoCache = LinkedHashMap<String, Pair<CastVideoStream?, Long>>(16, 0.75f, true)
    private val officialVideoCache = LinkedHashMap<String, Pair<String?, Long>>(16, 0.75f, true)
    private val videoLookupLock = Any()

    private val videoTypeCache = ConcurrentHashMap<String, String>()

    private val musicClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(4, TimeUnit.SECONDS)
            readTimeout(6, TimeUnit.SECONDS)
            callTimeout(8, TimeUnit.SECONDS)
        }
    }

    /**
     * URL de vídeo sin audio del mismo `videoId` que suena, minteada con el
     * mismo cliente que el audio para que el CDN la acepte.
     */
    suspend fun resolveMutedVideo(videoId: String, forceRefresh: Boolean = false): MutedVideo? {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return null
        val quality = playbackSettings.value.videoFor(connectionMonitor.current()) ?: return null
        val cacheKey = videoId to quality
        if (!forceRefresh) {
            synchronized(videoLookupLock) {
                mutedVideoCache[cacheKey]?.takeIf { System.currentTimeMillis() - it.second < 20 * 60_000L }
            }?.let { return it.first }
        }
        configClient.ensureInitialized()
        val resolved = withContext(Dispatchers.IO) {
            for (attempt in streamResolver.innerTubeClientsFor(videoId)) {
                val poTokens = if (attempt.usePoToken) configClient.poTokensFor(videoId) else null
                val json = configClient.fetchPlayerApiData(
                    videoId = videoId,
                    clientName = attempt.clientName,
                    clientVersion = attempt.clientVersion,
                    clientNumber = attempt.clientNumber,
                    userAgent = attempt.ua,
                    useAuth = attempt.useAuth,
                    forceHost = attempt.forceHost,
                    poToken = poTokens?.playerRequestToken,
                ) ?: continue
                val videoDetails = json.optJSONObject("videoDetails")
                val author = videoDetails?.optString("author").orEmpty()
                val musicVideoType = videoDetails?.optString("musicVideoType").orEmpty()
                val topic = musicVideoType.contains("ATV") || author.endsWith(" - Topic", ignoreCase = true)
                val picked = streamResolver.extractBestVideoUrlFromPlayerJson(json, quality)
                if (picked == null || topic) {
                    if (topic) return@withContext MutedVideo(videoId, null, null, true)
                    continue
                }
                val candidate = streamResolver.appendStreamingPoToken(picked.first, poTokens?.streamingToken)
                StreamHeaders.register(candidate, attempt.ua, mimeType = picked.second)
                if (!streamResolver.isStreamUrlPlayable(candidate)) {
                    streamResolver.markClientRefused(videoId, attempt.clientName, attempt.clientVersion)
                    continue
                }
                return@withContext MutedVideo(videoId, candidate, picked.second, topic)
            }
            null
        } ?: return null
        synchronized(videoLookupLock) {
            mutedVideoCache[cacheKey] = resolved to System.currentTimeMillis()
            while (mutedVideoCache.size > 32) {
                val eldest = mutedVideoCache.entries.firstOrNull() ?: break
                mutedVideoCache.remove(eldest.key)
            }
        }
        return resolved
    }

    /**
     * Resuelve un stream multiplexado (vídeo + audio en un solo MP4) listo para Chromecast.
     * Si el [videoId] actual es un track Topic (carátula fija) o no hay [videoId], busca el
     * videoclip oficial por [title] y [artist].
     */
    suspend fun resolveCastVideo(
        videoId: String?,
        title: String,
        artist: String,
        forceRefresh: Boolean = false,
    ): CastVideoStream? {
        val quality = playbackSettings.value.videoQuality
        val cleanId = videoId?.trim()?.takeIf { InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(it) }
        val cacheKey = "${cleanId.orEmpty()}|${title.trim().lowercase()}|${artist.trim().lowercase()}|${quality.name}"
        if (!forceRefresh) {
            synchronized(videoLookupLock) {
                castVideoCache[cacheKey]?.takeIf { System.currentTimeMillis() - it.second < 20 * 60_000L }
            }?.let { return it.first }
        }
        configClient.ensureInitialized()

        suspend fun fetchMuxedForId(targetId: String, allowTopic: Boolean): Pair<CastVideoStream?, Boolean> =
            withContext(Dispatchers.IO) {
                var isTopic = false
                for (attempt in streamResolver.innerTubeClientsFor(targetId)) {
                    val poTokens = if (attempt.usePoToken) configClient.poTokensFor(targetId) else null
                    val json = configClient.fetchPlayerApiData(
                        videoId = targetId,
                        clientName = attempt.clientName,
                        clientVersion = attempt.clientVersion,
                        clientNumber = attempt.clientNumber,
                        userAgent = attempt.ua,
                        useAuth = attempt.useAuth,
                        forceHost = attempt.forceHost,
                        poToken = poTokens?.playerRequestToken,
                    ) ?: continue
                    val videoDetails = json.optJSONObject("videoDetails")
                    val author = videoDetails?.optString("author").orEmpty()
                    val musicVideoType = videoDetails?.optString("musicVideoType").orEmpty()
                    val topic = musicVideoType.contains("ATV") || author.endsWith(" - Topic", ignoreCase = true)
                    if (topic && !allowTopic) {
                        isTopic = true
                        return@withContext null to true
                    }
                    val picked = streamResolver.extractBestMuxedVideoUrlFromPlayerJson(json, quality) ?: continue
                    val candidate = streamResolver.appendStreamingPoToken(picked.url, poTokens?.streamingToken)
                    StreamHeaders.register(candidate, attempt.ua, mimeType = picked.mimeType)
                    if (!streamResolver.isStreamUrlPlayable(candidate)) {
                        streamResolver.markClientRefused(targetId, attempt.clientName, attempt.clientVersion)
                        continue
                    }
                    return@withContext picked.copy(videoId = targetId, url = candidate) to false
                }
                null to isTopic
            }

        var resolved: CastVideoStream? = null
        if (cleanId != null) {
            val (ownStream, _) = fetchMuxedForId(cleanId, allowTopic = false)
            resolved = ownStream
        }
        if (resolved == null && title.isNotBlank()) {
            val officialId = findOfficialMusicVideoId(title, artist)
            if (officialId != null && officialId != cleanId) {
                val (officialStream, _) = fetchMuxedForId(officialId, allowTopic = false)
                resolved = officialStream
            }
        }
        synchronized(videoLookupLock) {
            castVideoCache[cacheKey] = resolved to System.currentTimeMillis()
            while (castVideoCache.size > 32) {
                val eldest = castVideoCache.entries.firstOrNull() ?: break
                castVideoCache.remove(eldest.key)
            }
        }
        return resolved
    }

    /** Si YouTube Music tiene [videoId] por videoclip oficial. Sin respuesta, no: ante la duda, la carátula. */
    suspend fun isOfficialMusicVideo(videoId: String): Boolean {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return false
        val type = videoTypeCache[videoId] ?: withContext(Dispatchers.IO) {
            askYouTubeMusic("next") {
                put("videoId", videoId)
                put("isAudioOnly", true)
                put("enablePersistentPlaylistPanel", true)
            }?.let { MusicVideoParser.typeOf(it, videoId) }
        }?.also {
            if (videoTypeCache.size >= MAX_VIDEO_TYPES) videoTypeCache.clear()
            videoTypeCache[videoId] = it
        }
        return type == MusicVideoParser.OFFICIAL
    }

    /** El videoclip oficial de una canción que no es ella misma el vídeo. */
    suspend fun findOfficialMusicVideoId(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.cleanYouTubeArtist().trim()
        if (title.isBlank()) return@withContext null
        val key = "${title.trim().lowercase()}|${cleanArtist.lowercase()}"
        synchronized(videoLookupLock) {
            officialVideoCache[key]?.takeIf { System.currentTimeMillis() - it.second < 30 * 60_000L }
        }?.let { return@withContext it.first }

        // Sin respuesta no se sabe si lo hay: no se guarda, para volver a preguntar.
        val response = askYouTubeMusic("search") {
            put("query", "$title $cleanArtist".trim())
            put("params", VIDEOS_ONLY)
        } ?: return@withContext null
        val found = OfficialVideoPicker.pick(MusicVideoParser.candidates(response), title, cleanArtist)?.videoId

        synchronized(videoLookupLock) {
            officialVideoCache[key] = found to System.currentTimeMillis()
            while (officialVideoCache.size > 48) {
                val eldest = officialVideoCache.entries.firstOrNull() ?: break
                officialVideoCache.remove(eldest.key)
            }
        }
        found
    }

    /**
     * Pregunta a YouTube Music sin la sesión de nadie. No pasa por el descargador de la app porque
     * ése siempre añade la cuenta, y estas búsquedas automáticas acabarían en su historial.
     */
    private fun askYouTubeMusic(endpoint: String, fill: JSONObject.() -> Unit): JSONObject? = try {
        val locale = Locale.getDefault()
        val headers = configClient.buildWebRemixHeaders(
            cookies = null,
            visitorId = null,
            idToken = null,
            includeAuthUser = false,
        )
        val body = JSONObject().apply {
            fill()
            put("context", JSONObject().put("client", JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", headers.getValue("X-YouTube-Client-Version").first())
                put("hl", locale.language.ifBlank { "es" })
                put("gl", locale.country.ifBlank { "MX" })
            }))
        }.toString()
        val request = Request.Builder()
            .url(configClient.buildInnerTubeUrl(endpoint, apiKey = null))
            .post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", InnerTubeConfigClient.WEB_USER_AGENT)
            .header("Origin", "https://music.youtube.com")
            .apply { headers.forEach { (name, values) -> header(name, values.first()) } }
            .build()
        musicClient.newCall(request).execute().use { response ->
            if (response.isSuccessful) JSONObject(readBoundedResponseBody(response, MAX_ANSWER_BYTES)) else null
        }
    } catch (e: Exception) {
        android.util.Log.w("CloudMusicVideo", "$endpoint sin respuesta: ${e.message}")
        null
    }

    private companion object {
        /** Filtro «Vídeos» de la búsqueda de YouTube Music. */
        const val VIDEOS_ONLY = "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D"
        const val MAX_VIDEO_TYPES = 256
        const val MAX_ANSWER_BYTES = 8L * 1024L * 1024L
    }
}
