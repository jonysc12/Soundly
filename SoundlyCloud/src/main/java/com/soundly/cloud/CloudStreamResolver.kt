package com.soundly.cloud

import android.net.Uri
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Motor de resolución y sondeo de URLs de streaming para pistas y videoclips:
 * - Clientes nativos InnerTube (VISIONOS JS-less primero, luego ANDROID_VR con PO tokens)
 * - NewPipe local, proxies Piped/Invidious, yt-dlp (sin `--no-check-certificate`) y Cobalt
 * - Validación real por rangos (`isStreamUrlPlayable`) + registro en `StreamHeaders` en todos los fallbacks
 * - Pool HTTP único compartido vía [deriveSharedHttpClient]
 */
internal class CloudStreamResolver(
    private val configClient: InnerTubeConfigClient,
    private val diskCache: CloudDiskCache,
    private val playbackSettings: StateFlow<CloudPlaybackSettings>,
    private val playlistSongsLoader: suspend (String) -> List<Song>,
) {
    /**
     * UA con el que ExoPlayer descarga los streams (ver PlaybackManager). La validación debe usar
     * EXACTAMENTE el mismo UA, porque YouTube valida la petición de descarga contra él.
     */
    val exoPlayerUserAgent = "com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 14; es_MX)"

    /**
     * Cliente OkHttp para sondeo de streams derivado de [sharedHttpClient]: comparte el mismo
     * ConnectionPool y HTTP/2 de modo que la conexión TLS recién abierta con `googlevideo.com`
     * queda caliente para ExoPlayer (0ms TCP/TLS al abrir el byte 0).
     */
    private val probeHttpClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(2_500, TimeUnit.MILLISECONDS)
            readTimeout(2_500, TimeUnit.MILLISECONDS)
            callTimeout(4_500, TimeUnit.MILLISECONDS)
            followRedirects(true)
            followSslRedirects(true)
        }
    }

    /**
     * Cliente OkHttp para streaming de audio/vídeo en ExoPlayer (`OkHttpDataSource`), compartiendo
     * el mismo `ConnectionPool` HTTP/2 que [sharedHttpClient] pero sin `callTimeout` global.
     */
    val streamingHttpClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(3, TimeUnit.SECONDS)
            readTimeout(6, TimeUnit.SECONDS)
            writeTimeout(6, TimeUnit.SECONDS)
            callTimeout(0, TimeUnit.MILLISECONDS)
            followRedirects(true)
            followSslRedirects(true)
        }
    }

    // Cliente HTTP dedicado para Cobalt compartiendo pool/dispatcher pero con timeout agresivo
    private val cobaltHttpClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(1, TimeUnit.SECONDS)
            readTimeout(1, TimeUnit.SECONDS)
            callTimeout(2, TimeUnit.SECONDS)
        }
    }

    // Circuit breaker para endpoints de Cobalt: si falla DNS/conexión, se inhabilita 10 min
    private val cobaltDeadUntil = ConcurrentHashMap<String, Long>()

    // Limita procesos yt-dlp concurrentes para no competir por CPU con el arranque de reproducción.
    private val ytdlpSemaphore = Semaphore(2)

    // Rechazos de cliente por canción con TTL de 10 minutos
    private val refusedClients = ConcurrentHashMap<String, Long>()

    // Coalescing + prefetch en vuelo
    private val prefetchScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val inFlightResolutions = ConcurrentHashMap<AudioCacheKey, kotlinx.coroutines.Deferred<Song?>>()
    private val prefetchSemaphore = Semaphore(2)

    internal data class ClientAttempt(
        val clientName: String,
        val clientVersion: String,
        val clientNumber: String,
        val ua: String,
        val useAuth: Boolean,
        val forceHost: String? = null,
        val usePoToken: Boolean = true,
    )

    internal fun innerTubeClientsFor(videoId: String): List<ClientAttempt> = listOf(
        ClientAttempt("VISIONOS", "1.02", "101", VISIONOS_UA, false, "https://www.youtube.com", usePoToken = false),
        ClientAttempt("ANDROID_VR", "1.65.10", "28", ANDROID_VR_UA, false, "https://www.youtube.com"),
        ClientAttempt("ANDROID_VR", "1.60.19", "28", ANDROID_VR_LEGACY_UA, false, "https://www.youtube.com"),
    ).filterNot { isClientExcluded(videoId, it.clientName, it.clientVersion) }
        .ifEmpty {
            listOf(
                ClientAttempt("VISIONOS", "1.02", "101", VISIONOS_UA, false, "https://www.youtube.com", usePoToken = false),
                ClientAttempt("ANDROID_VR", "1.65.10", "28", ANDROID_VR_UA, false, "https://www.youtube.com"),
            )
        }

    private fun clientExclusionKey(videoId: String, clientName: String, clientVersion: String) =
        "$videoId|$clientName|$clientVersion"

    private fun isClientExcluded(videoId: String, clientName: String, clientVersion: String): Boolean {
        val key = clientExclusionKey(videoId, clientName, clientVersion)
        val at = refusedClients[key] ?: return false
        if (System.currentTimeMillis() - at > CLIENT_EXCLUSION_MS) {
            refusedClients.remove(key)
            return false
        }
        return true
    }

    internal fun markClientRefused(videoId: String, clientName: String, clientVersion: String) {
        refusedClients[clientExclusionKey(videoId, clientName, clientVersion)] = System.currentTimeMillis()
    }

    internal fun appendStreamingPoToken(url: String, token: String?): String {
        if (token.isNullOrBlank() || url.contains("pot=")) return url
        return runCatching {
            Uri.parse(url).buildUpon().appendQueryParameter("pot", token).build().toString()
        }.getOrDefault(url)
    }

    internal fun isDirectStreamUrl(url: String): Boolean {
        if (url.isBlank()) return false
        if (url.contains("youtube.com/watch") || url.contains("youtu.be/")) return false
        return url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
    }

    private fun resolveFallbackUserAgent(url: String, defaultUa: String = exoPlayerUserAgent): String {
        val client = runCatching { Uri.parse(url).getQueryParameter("c")?.uppercase(Locale.ROOT) }.getOrNull()
        return when {
            client == "IOS" -> IOS_STREAM_UA
            client == "ANDROID" -> ANDROID_STREAM_UA
            client == "ANDROID_VR" -> ANDROID_VR_UA
            client == "VISIONOS" -> VISIONOS_UA
            client == "WEB" || client == "WEB_REMIX" || client == "MWEB" -> InnerTubeConfigClient.WEB_USER_AGENT
            else -> defaultUa
        }
    }

    /**
     * Comprueba que una URL de stream sea REALMENTE reproducible antes de entregarla al reproductor,
     * sondeando con el mismo rango y headers que usará la descarga real ([StreamHeaders]).
     */
    internal suspend fun isStreamUrlPlayable(url: String): Boolean = withContext(Dispatchers.IO) {
        if (!isDirectStreamUrl(url)) return@withContext false
        val identity = StreamHeaders.clientFor(url)
        val userAgent = identity?.userAgent ?: exoPlayerUserAgent

        val rangeBytes = StreamHeaders.maxRangeBytesFor(url)
        val length = Regex("[?&]clen=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
        val start = if (rangeBytes != Long.MAX_VALUE && length != null &&
            length > AUTH_BOUNDARY_BYTES + rangeBytes
        ) {
            AUTH_BOUNDARY_BYTES
        } else {
            0L
        }
        val rangeHeader = when {
            rangeBytes == Long.MAX_VALUE -> null
            length != null -> "bytes=$start-${minOf(start + rangeBytes, length) - 1}"
            else -> "bytes=$start-${start + rangeBytes - 1}"
        }
        val expectedBody = minOf(
            PROBE_READ_BYTES.toLong(),
            if (length != null) (length - start).coerceAtLeast(1L) else PROBE_READ_BYTES.toLong()
        ).toInt()

        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", userAgent)
        rangeHeader?.let { reqBuilder.header("Range", it) }
        identity?.extraHeaders?.forEach { (name, value) -> reqBuilder.header(name, value) }

        val call = probeHttpClient.newCall(reqBuilder.build())
        try {
            suspendCancellableCoroutine<Boolean> { cont ->
                cont.invokeOnCancellation { runCatching { call.cancel() } }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (!cont.isActive) return
                        if (!call.isCanceled()) {
                            android.util.Log.w("CloudStreamResolver", "isStreamUrlPlayable error: ${e.message}")
                        }
                        cont.resumeWith(Result.success(false))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        var playable = false
                        try {
                            response.use { resp ->
                                val code = resp.code
                                if (code in PROBE_REFUSAL_CODES) {
                                    android.util.Log.w(
                                        "CloudStreamResolver",
                                        "isStreamUrlPlayable: RECHAZO http=$code range=${rangeHeader ?: "abierto"} " +
                                            "c=${StreamHeaders.clientNameFor(url)} ua='${userAgent.substringBefore('/')}' " +
                                            "host=${url.substringAfter("://").substringBefore('/')}"
                                    )
                                    return@use
                                }
                                if (code !in 200..299 && code != 416) {
                                    android.util.Log.w("CloudStreamResolver", "isStreamUrlPlayable: http inesperado=$code")
                                    return@use
                                }
                                val contentType = resp.header("Content-Type").orEmpty()
                                val isHlsManifest = contentType.contains("mpegurl", ignoreCase = true) ||
                                    url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
                                if (!contentType.startsWith("audio", ignoreCase = true) &&
                                    !contentType.startsWith("video", ignoreCase = true) &&
                                    !contentType.contains("octet-stream", ignoreCase = true) &&
                                    !contentType.contains("flac", ignoreCase = true) &&
                                    !contentType.contains("ogg", ignoreCase = true) &&
                                    !isHlsManifest
                                ) {
                                    android.util.Log.w("CloudStreamResolver", "isStreamUrlPlayable: RECHAZO contentType='$contentType'")
                                    return@use
                                }
                                val stream = resp.body?.byteStream() ?: return@use
                                val buffer = ByteArray(8 * 1024)
                                var total = 0
                                while (total < expectedBody) {
                                    if (!cont.isActive) return@use
                                    val n = stream.read(buffer, 0, minOf(buffer.size, expectedBody - total))
                                    if (n <= 0) break
                                    total += n
                                }
                                android.util.Log.d(
                                    "CloudStreamResolver",
                                    "isStreamUrlPlayable: OK http=$code range=${rangeHeader ?: "abierto"} read=${total}B " +
                                        "host=${url.substringAfter("://").substringBefore('/')}"
                                )
                                playable = if (isHlsManifest) total > 0 else total >= expectedBody
                            }
                        } catch (e: Exception) {
                            if (!call.isCanceled()) {
                                android.util.Log.w("CloudStreamResolver", "isStreamUrlPlayable error: ${e.message}")
                            }
                        } finally {
                            if (cont.isActive) cont.resumeWith(Result.success(playable))
                        }
                    }
                })
            }
        } catch (e: CancellationException) {
            runCatching { call.cancel() }
            throw e
        } catch (e: Exception) {
            android.util.Log.w("CloudStreamResolver", "isStreamUrlPlayable error: ${e.message}")
            false
        }
    }

    internal fun extractBestAudioUrlFromPlayerJson(
        json: JSONObject,
        quality: CloudAudioQuality,
    ): Pair<String?, Boolean> {
        val streamingData = json.optJSONObject("streamingData") ?: return null to false
        val audioFormats = mutableListOf<JSONObject>()

        streamingData.optJSONArray("adaptiveFormats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val fmt = arr.optJSONObject(i) ?: continue
                if (fmt.optString("mimeType").contains("audio", ignoreCase = true)) {
                    audioFormats.add(fmt)
                }
            }
        }

        if (audioFormats.isEmpty()) {
            streamingData.optJSONArray("formats")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val fmt = arr.optJSONObject(i) ?: continue
                    if (fmt.optString("mimeType").contains("audio", ignoreCase = true)) {
                        audioFormats.add(fmt)
                    }
                }
            }
        }

        val validFormats = audioFormats.mapNotNull { fmt ->
            val directUrl = fmt.optString("url").takeIf { it.isNotBlank() }
            if (!directUrl.isNullOrBlank() && isDirectStreamUrl(directUrl)) {
                fmt to directUrl
            } else null
        }

        if (validFormats.isEmpty()) {
            android.util.Log.w(
                "CloudStreamResolver",
                "extractBestAudio: Sin formatos de audio directos (${audioFormats.size} totales; cliente WEB requiere JS)."
            )
        }

        val bestPair = quality.selectAudio(
            validFormats,
            bitrateKbps = { it.first.optInt("bitrate", 0) / 1000 },
            isAac = { it.first.optString("mimeType").contains("mp4", ignoreCase = true) },
        )

        if (bestPair != null) {
            val (fmt, streamUrl) = bestPair
            val isM4a = fmt.optString("mimeType").contains("mp4", ignoreCase = true)
            android.util.Log.d(
                "CloudStreamResolver",
                "extractBestAudio: ${fmt.optString("mimeType")} ${fmt.optInt("bitrate")}bps -> isM4a=$isM4a"
            )
            return streamUrl to isM4a
        }

        val hlsUrl = streamingData.optString("hlsManifestUrl").takeIf { it.isNotBlank() && isDirectStreamUrl(it) }
        if (hlsUrl != null) {
            android.util.Log.d("CloudStreamResolver", "extractBestAudio: Usando manifiesto HLS como fallback.")
            return hlsUrl to false
        }

        return null to false
    }

    internal fun extractBestVideoUrlFromPlayerJson(
        json: JSONObject,
        quality: CloudVideoQuality,
    ): Pair<String, String>? {
        val streamingData = json.optJSONObject("streamingData") ?: return null
        val formats = mutableListOf<JSONObject>()
        fun collect(name: String) {
            streamingData.optJSONArray(name)?.let { arr ->
                for (i in 0 until arr.length()) {
                    val fmt = arr.optJSONObject(i) ?: continue
                    val mime = fmt.optString("mimeType")
                    if (!mime.startsWith("video/", ignoreCase = true)) continue
                    if (!isDirectStreamUrl(fmt.optString("url"))) continue
                    if (fmt.optInt("height", 0) <= 0) continue
                    formats.add(fmt)
                }
            }
        }
        collect("adaptiveFormats")
        if (formats.isEmpty()) collect("formats")
        if (formats.isEmpty()) return null
        val best = quality.selectVideo(
            formats,
            height = { it.optInt("height", 0) },
            bitrate = { it.optInt("bitrate", 0) },
        ) ?: return null
        val mime = best.optString("mimeType").substringBefore(";").ifBlank { "video/mp4" }
        return best.optString("url") to mime
    }

    /**
     * Extrae el mejor stream progresivo multiplexado (vídeo + audio en un solo contenedor,
     * típicamente MP4 H.264 + AAC) de `streamingData.formats` para Chromecast.
     */
    internal fun extractBestMuxedVideoUrlFromPlayerJson(
        json: JSONObject,
        quality: CloudVideoQuality,
    ): CastVideoStream? {
        val streamingData = json.optJSONObject("streamingData") ?: return null
        val formats = mutableListOf<JSONObject>()
        streamingData.optJSONArray("formats")?.let { arr ->
            for (i in 0 until arr.length()) {
                val fmt = arr.optJSONObject(i) ?: continue
                val mime = fmt.optString("mimeType")
                if (!mime.startsWith("video/", ignoreCase = true)) continue
                if (!isDirectStreamUrl(fmt.optString("url"))) continue
                if (fmt.optInt("height", 0) <= 0) continue
                formats.add(fmt)
            }
        }
        if (formats.isEmpty()) return null
        val mp4Formats = formats.filter { it.optString("mimeType").contains("mp4", ignoreCase = true) }
        val pool = if (mp4Formats.isNotEmpty()) mp4Formats else formats
        val best = quality.selectVideo(
            pool,
            height = { it.optInt("height", 0) },
            bitrate = { it.optInt("bitrate", 0) },
        ) ?: return null
        val mime = best.optString("mimeType").substringBefore(";").ifBlank { "video/mp4" }
        val videoId = json.optJSONObject("videoDetails")?.optString("videoId").orEmpty()
        return CastVideoStream(
            videoId = videoId,
            url = best.optString("url"),
            mimeType = mime,
            width = best.optInt("width", 0),
            height = best.optInt("height", 0),
        )
    }

    fun prefetchStreamUrls(urlsOrIds: List<String>) {
        prefetchScope.launch {
            urlsOrIds.distinct().forEach { item ->
                if (item.isBlank()) return@forEach
                launch(Dispatchers.IO) {
                    prefetchSemaphore.withPermit {
                        try {
                            val videoId = CloudDiskCache.extractVideoId(item)
                            if (diskCache.getCachedSong(diskCache.currentAudioCacheKey(videoId)) == null) {
                                val watchUrl = if (item.startsWith("http")) item else "https://www.youtube.com/watch?v=$videoId"
                                resolveSingleUrl(watchUrl)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
    }

    suspend fun resolveSingleUrlFast(url: String, forceRefresh: Boolean = false): Song? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null

        val videoId = CloudDiskCache.extractVideoId(trimmed)
        if (videoId.isEmpty()) return null
        val key = diskCache.currentAudioCacheKey(videoId)

        if (forceRefresh) {
            refusedClients.keys.removeIf { it.startsWith("$videoId|") }
            diskCache.removeStreamCacheForVideoId(videoId)
            return resolveSingleUrlFastInternal(trimmed, key, forceRefresh = true)
        }

        inFlightResolutions[key]?.let { deferred ->
            return try {
                deferred.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        return coroutineScope {
            val deferred = async(Dispatchers.IO) { resolveSingleUrlFastInternal(trimmed, key) }
            inFlightResolutions[key] = deferred
            try {
                deferred.await()
            } finally {
                inFlightResolutions.remove(key, deferred)
            }
        }
    }

    private suspend fun resolveSingleUrlFastInternal(
        url: String,
        key: AudioCacheKey,
        forceRefresh: Boolean = false,
    ): Song? = withContext(Dispatchers.IO) {
        val videoId = key.videoId
        val quality = key.quality
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return@withContext null

        if (!forceRefresh) {
            diskCache.resolvedStreamCache[key]?.let { cached ->
                val ageMs = System.currentTimeMillis() - cached.second
                if (ageMs < CloudDiskCache.STREAM_CACHE_TTL_MS) {
                    val memoUrl = cached.first.streamUrl
                    if (ageMs < MEMO_TRUST_MS && !memoUrl.isNullOrBlank()) {
                        return@withContext cached.first
                    }
                    if (!memoUrl.isNullOrBlank() && isStreamUrlPlayable(memoUrl)) {
                        return@withContext cached.first
                    }
                    android.util.Log.w(
                        "CloudStreamResolver",
                        "Memo caducado para $videoId: la URL guardada ya no es reproducible, se vuelve a mintear"
                    )
                    diskCache.removeStreamCacheKey(key)
                }
            }
        }

        configClient.ensureInitialized()
        val watchUrl = if (trimmed.startsWith("http")) trimmed else "https://www.youtube.com/watch?v=$videoId"

        val result: Song? = try {
            withTimeoutOrNull(FAST_RACE_TIMEOUT_MS) {
                coroutineScope {
                    val channel = Channel<Song>(1)
                    val clients = innerTubeClientsFor(videoId)
                    val remaining = AtomicInteger(clients.size + 1)
                    val raceJob = SupervisorJob(coroutineContext[kotlinx.coroutines.Job])
                    val sharedPoTokens = async(Dispatchers.IO + raceJob, start = CoroutineStart.LAZY) {
                        configClient.poTokensFor(videoId)
                    }
                    val hasJsLessClient = clients.any { !it.usePoToken }

                    fun finishBranch() {
                        if (remaining.decrementAndGet() == 0) {
                            channel.close()
                        }
                    }

                    // 1. Clientes InnerTube nativos
                    clients.forEach { attempt ->
                        launch(Dispatchers.IO + raceJob) {
                            try {
                                if (attempt.usePoToken && hasJsLessClient) {
                                    delay(80)
                                }
                                val song = tryResolveViaInnerTubeClient(
                                    videoId = videoId,
                                    watchUrl = watchUrl,
                                    quality = quality,
                                    attempt = attempt,
                                    poTokensProvider = { sharedPoTokens.await() },
                                    albumFromTitle = false,
                                    classifyVideoTrack = true,
                                    logPrefix = "resolveSingleUrlFast",
                                )
                                if (song != null) {
                                    channel.trySend(song)
                                    raceJob.cancel()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                            } finally {
                                finishBranch()
                            }
                        }
                    }

                    // 2. NewPipe local en paralelo (~200ms)
                    launch(Dispatchers.IO + raceJob) {
                        try {
                            val song = tryResolveViaNewPipe(videoId, watchUrl, quality, "resolveSingleUrlFast")
                            if (song != null) {
                                channel.trySend(song)
                                raceJob.cancel()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.w(
                                "CloudStreamResolver",
                                "resolveSingleUrlFast [NewPipe] falló para $videoId: ${e.message}"
                            )
                        } finally {
                            finishBranch()
                        }
                    }

                    try {
                        channel.receiveCatching().getOrNull()
                    } finally {
                        raceJob.cancel()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        if (result?.streamUrl?.isNotBlank() == true) {
            diskCache.putCachedSong(key, result)
            android.util.Log.d("CloudStreamResolver", "resolveSingleUrlFast éxito para $videoId")
        }
        result
    }

    suspend fun resolveSingleUrl(url: String): Song? {
        val trimmed = url.trim()
        val isPlaylistId = trimmed.startsWith("PL") ||
            trimmed.startsWith("VL") ||
            trimmed.startsWith("RD") ||
            trimmed.contains("list=")
        if (isPlaylistId) {
            val playlistId = if (trimmed.contains("list=")) trimmed.substringAfter("list=").substringBefore("&") else trimmed
            try {
                val playlistSongs = playlistSongsLoader(playlistId)
                if (playlistSongs.isNotEmpty()) {
                    val firstSong = playlistSongs.first()
                    return resolveSingleUrl(firstSong.videoUrl.ifBlank { firstSong.id })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("CloudStreamResolver", "Error resolving playlist ID: $playlistId", e)
            }
            return null
        }

        val videoId = CloudDiskCache.extractVideoId(trimmed)
        val key = diskCache.currentAudioCacheKey(videoId)
        diskCache.getCachedSong(key)?.let { return it }

        inFlightResolutions[key]?.let { deferred ->
            try {
                return deferred.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        return coroutineScope {
            val deferred = async(Dispatchers.IO) { resolveSingleUrlInternal(url, key) }
            inFlightResolutions[key] = deferred
            try {
                deferred.await()
            } finally {
                inFlightResolutions.remove(key, deferred)
            }
        }
    }

    private suspend fun resolveSingleUrlInternal(url: String, key: AudioCacheKey): Song? = withContext(Dispatchers.IO) {
        val videoId = key.videoId
        val quality = key.quality
        configClient.ensureInitialized()

        diskCache.getCachedSong(key)?.let { cachedSong ->
            android.util.Log.d("CloudStreamResolver", "resolveSingleUrl: CACHE HIT para videoId=$videoId (0ms)")
            return@withContext cachedSong
        }

        val watchUrl = if (url.startsWith("http")) url else "https://www.youtube.com/watch?v=$videoId"
        android.util.Log.d("CloudStreamResolver", "resolveSingleUrl inicio para videoId=$videoId")

        try {
            val resultSong = coroutineScope {
                val channel = Channel<Song>(1)
                val combinedJob = SupervisorJob(coroutineContext[kotlinx.coroutines.Job])
                val sharedPoTokens = async(Dispatchers.IO + combinedJob, start = CoroutineStart.LAZY) {
                    configClient.poTokensFor(videoId)
                }

                // ── RACHA A: InnerTube Nativo + NewPipe Local ────────────────────
                launch(Dispatchers.IO + combinedJob) {
                    try {
                        val directClients = innerTubeClientsFor(videoId)
                        val hasJsLessClient = directClients.any { !it.usePoToken }

                        directClients.forEach { attempt ->
                            launch(Dispatchers.IO + combinedJob) {
                                try {
                                    if (attempt.usePoToken && hasJsLessClient) {
                                        delay(80)
                                    }
                                    val song = tryResolveViaInnerTubeClient(
                                        videoId = videoId,
                                        watchUrl = watchUrl,
                                        quality = quality,
                                        attempt = attempt,
                                        poTokensProvider = { sharedPoTokens.await() },
                                        albumFromTitle = true,
                                        classifyVideoTrack = false,
                                        logPrefix = "resolveSingleUrl [RachaA-InnerTube]",
                                    )
                                    if (song != null) {
                                        channel.trySend(song)
                                        combinedJob.cancel()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                }
                            }
                        }

                        launch(Dispatchers.IO + combinedJob) {
                            try {
                                val song = tryResolveViaNewPipe(videoId, watchUrl, quality, "resolveSingleUrl [RachaA-NewPipe]")
                                if (song != null) {
                                    channel.trySend(song)
                                    combinedJob.cancel()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                android.util.Log.w(
                                    "CloudStreamResolver",
                                    "resolveSingleUrl [RachaA-NewPipe] falló para $videoId: ${e.message}"
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }

                // ── RACHA B: Piped + Invidious Proxies ──────────────────────────
                launch(Dispatchers.IO + combinedJob) {
                    try {
                        delay(700)
                        data class ProxyEndpoint(val url: String, val type: String)
                        val endpoints = listOf(
                            ProxyEndpoint("https://pipedapi.kavin.rocks/streams/$videoId", "piped"),
                            ProxyEndpoint("https://api.piped.privacydev.net/streams/$videoId", "piped"),
                            ProxyEndpoint("https://pipedapi.mha.fi/streams/$videoId", "piped"),
                            ProxyEndpoint("https://invidious.privacydev.net/api/v1/videos/$videoId", "invidious"),
                            ProxyEndpoint("https://vid.puffyan.us/api/v1/videos/$videoId", "invidious"),
                        )

                        endpoints.forEach { endpoint ->
                            launch(Dispatchers.IO + combinedJob) {
                                try {
                                    val req = Request.Builder()
                                        .url(endpoint.url)
                                        .get()
                                        .header("User-Agent", InnerTubeConfigClient.WEB_USER_AGENT)
                                        .build()
                                    sharedHttpClient.newCall(req).execute().use { resp ->
                                        if (!resp.isSuccessful) return@use
                                        val bodyText = readBoundedResponseBody(resp, 8L * 1024L * 1024L)
                                        if (bodyText.isBlank()) return@use
                                        val json = JSONObject(bodyText)
                                        val formats = if (endpoint.type == "piped") {
                                            json.optJSONArray("audioStreams") ?: JSONArray()
                                        } else {
                                            json.optJSONArray("adaptiveFormats")
                                                ?: json.optJSONArray("audioStreams")
                                                ?: JSONArray()
                                        }

                                        val available = (0 until formats.length()).mapNotNull { i ->
                                            val format = formats.optJSONObject(i) ?: return@mapNotNull null
                                            val mime = format.optString("mimeType").ifBlank { format.optString("type") }
                                            if (!mime.contains("audio", ignoreCase = true)) return@mapNotNull null
                                            if (!isDirectStreamUrl(format.optString("url"))) return@mapNotNull null
                                            format to mime.contains("mp4", ignoreCase = true)
                                        }
                                        val selected = quality.selectAudio(
                                            available,
                                            bitrateKbps = {
                                                val rate = it.first.optInt("bitrate", it.first.optInt("averageBitrate", 0))
                                                if (rate >= 1000) rate / 1000 else rate
                                            },
                                            isAac = { it.second },
                                        )
                                        val bestUrl = selected?.first?.optString("url")
                                        val isM4a = selected?.second == true
                                        if (bestUrl.isNullOrBlank() || !isDirectStreamUrl(bestUrl)) return@use

                                        val selectedMime = selected.first.optString("mimeType")
                                            .ifBlank { selected.first.optString("type") }
                                            .substringBefore(';')
                                            .takeIf { it.isNotBlank() }
                                            ?: if (isM4a) "audio/mp4" else null
                                        val candidateUa = resolveFallbackUserAgent(bestUrl)
                                        StreamHeaders.register(bestUrl, candidateUa, mimeType = selectedMime)
                                        if (!isStreamUrlPlayable(bestUrl)) {
                                            android.util.Log.w(
                                                "CloudStreamResolver",
                                                "resolveSingleUrl [RachaB-Proxy] URL rechazada por sonda (${endpoint.type}) para $videoId"
                                            )
                                            return@use
                                        }

                                        val title = json.optString("title", "Cloud Track").trim()
                                        val artist = json.optString(
                                            "uploader",
                                            json.optString("author", "YouTube Music")
                                        ).cleanYouTubeArtist()
                                        val duration = json.optLong("lengthSeconds", 210L)
                                        val thumb = json.optString(
                                            "thumbnailUrl",
                                            "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
                                        ).forceSquareHighRes()
                                        android.util.Log.d(
                                            "CloudStreamResolver",
                                            "resolveSingleUrl [RachaB-Proxy] éxito via ${endpoint.type} para $videoId"
                                        )
                                        val song = Song(
                                            id = videoId,
                                            title = title,
                                            artist = artist,
                                            album = title,
                                            duration = duration.toMinSec(),
                                            thumbnailUrl = thumb,
                                            streamUrl = bestUrl,
                                            videoUrl = watchUrl,
                                            durationSeconds = duration,
                                            isM4A = isM4a,
                                            resultType = ResultType.SONG,
                                        )
                                        channel.trySend(song)
                                        combinedJob.cancel()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }

                // ── RACHA D: yt-dlp (validado sin omitir certificados TLS) ──────
                launch(Dispatchers.IO + combinedJob) {
                    try {
                        delay(800)
                        val request = YoutubeDLRequest(watchUrl).apply {
                            addOption("-f", quality.ytDlpFormat("ba[ext=m4a]/ba/best"))
                            addOption("-g")
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--no-progress")
                            addOption("--no-part")
                            addOption("--no-mtime")
                            addOption("--ignore-config")
                            addOption("--no-cache-dir")
                            addOption("--geo-bypass")
                            addOption("--socket-timeout", "3")
                            addOption("--extractor-retries", "0")
                            addOption("--retries", "0")
                            addOption("--fragment-retries", "0")
                            addOption("--extractor-args", "youtube:player_client=android,ios")
                        }

                        val response = ytdlpSemaphore.withPermit {
                            configClient.ensureYtDlpInitialized()
                            YoutubeDL.getInstance().execute(request)
                        }
                        val directUrl = response.out?.trim()?.lines()?.firstOrNull { isDirectStreamUrl(it) }
                            ?: response.err?.trim()?.lines()?.firstOrNull { isDirectStreamUrl(it) }

                        if (!directUrl.isNullOrBlank()) {
                            val isM4a = directUrl.contains("mime=audio%2fmp4") ||
                                directUrl.contains("mime=audio/mp4") ||
                                directUrl.contains(".m4a")
                            val candidateUa = resolveFallbackUserAgent(directUrl)
                            StreamHeaders.register(
                                url = directUrl,
                                userAgent = candidateUa,
                                mimeType = if (isM4a) "audio/mp4" else null,
                            )
                            if (!isStreamUrlPlayable(directUrl)) {
                                android.util.Log.w(
                                    "CloudStreamResolver",
                                    "resolveSingleUrl [RachaD-ytdlp] URL rechazada por sonda para $videoId"
                                )
                                return@launch
                            }
                            android.util.Log.d("CloudStreamResolver", "resolveSingleUrl [RachaD] éxito via yt-dlp para $videoId")
                            val song = Song(
                                id = videoId,
                                title = "Cloud Track",
                                artist = "YouTube Music",
                                album = "Cloud",
                                duration = "3:30",
                                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg".forceSquareHighRes(),
                                streamUrl = directUrl,
                                videoUrl = watchUrl,
                                durationSeconds = 210L,
                                isM4A = isM4a,
                                resultType = ResultType.SONG,
                            )
                            channel.trySend(song)
                            combinedJob.cancel()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("CloudStreamResolver", "yt-dlp fallo para $videoId: ${e.message}", e)
                    }
                }

                // ── RACHA E: Cobalt API con circuit breaker ─────────────────────
                launch(Dispatchers.IO + combinedJob) {
                    try {
                        if (quality.targetKbps != null) return@launch
                        delay(2_000)
                        val cobaltEndpoints = listOf(
                            "https://api.cobalt.tools/api/json",
                            "https://co.wuk.sh/api/json",
                        )
                        val now = System.currentTimeMillis()

                        cobaltEndpoints.forEach { cobaltUrl ->
                            if ((cobaltDeadUntil[cobaltUrl] ?: 0L) > now) {
                                android.util.Log.d("CloudStreamResolver", "Cobalt [$cobaltUrl] en circuit-break, saltando")
                                return@forEach
                            }

                            launch(Dispatchers.IO + combinedJob) {
                                try {
                                    val bodyObj = JSONObject().apply {
                                        put("url", watchUrl)
                                        put("audioFormat", "mp3")
                                    }
                                    val req = Request.Builder()
                                        .url(cobaltUrl)
                                        .post(bodyObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                                        .header("Accept", "application/json")
                                        .header("Content-Type", "application/json")
                                        .header("User-Agent", InnerTubeConfigClient.WEB_USER_AGENT)
                                        .build()

                                    cobaltHttpClient.newCall(req).execute().use { resp ->
                                        if (!resp.isSuccessful) return@use
                                        val bodyText = readBoundedResponseBody(resp, 4L * 1024L * 1024L)
                                        if (bodyText.isBlank()) return@use
                                        val json = JSONObject(bodyText)
                                        val streamUrl = json.optString("url").ifBlank {
                                            json.optJSONArray("picker")?.optJSONObject(0)?.optString("url")
                                                ?: json.optJSONObject("picker")?.optString("url")
                                                ?: ""
                                        }
                                        if (streamUrl.isNotBlank() && isDirectStreamUrl(streamUrl)) {
                                            val isM4a = !streamUrl.contains(".mp3", ignoreCase = true)
                                            StreamHeaders.register(
                                                url = streamUrl,
                                                userAgent = InnerTubeConfigClient.WEB_USER_AGENT,
                                                mimeType = if (isM4a) "audio/mp4" else "audio/mpeg",
                                            )
                                            if (!isStreamUrlPlayable(streamUrl)) {
                                                android.util.Log.w(
                                                    "CloudStreamResolver",
                                                    "resolveSingleUrl [RachaE-Cobalt] URL rechazada por sonda para $videoId"
                                                )
                                                return@use
                                            }
                                            android.util.Log.d("CloudStreamResolver", "resolveSingleUrl [RachaE] éxito via Cobalt para $videoId")
                                            val song = Song(
                                                id = videoId,
                                                title = "Cloud Track",
                                                artist = "YouTube Music",
                                                album = "Cloud",
                                                duration = "3:30",
                                                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg".forceSquareHighRes(),
                                                streamUrl = streamUrl,
                                                videoUrl = watchUrl,
                                                durationSeconds = 210L,
                                                isM4A = isM4a,
                                                resultType = ResultType.SONG,
                                            )
                                            channel.trySend(song)
                                            combinedJob.cancel()
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    val isDnsError = e.message?.contains("Unable to resolve host") == true ||
                                        e.message?.contains("Failed to connect") == true ||
                                        e.message?.contains("timeout") == true
                                    if (isDnsError) {
                                        cobaltDeadUntil[cobaltUrl] = System.currentTimeMillis() + 10 * 60 * 1000L
                                        android.util.Log.w("CloudStreamResolver", "Cobalt [$cobaltUrl] marcado como muerto 10min: ${e.message}")
                                    } else {
                                        android.util.Log.e("CloudStreamResolver", "Cobalt racha fallo: ${e.message}")
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.e("CloudStreamResolver", "Cobalt main fallo: ${e.message}")
                    }
                }

                try {
                    withTimeoutOrNull(FULL_RACE_TIMEOUT_MS) {
                        channel.receiveCatching().getOrNull()
                    }
                } finally {
                    combinedJob.cancel()
                }
            }

            if (resultSong != null) {
                android.util.Log.i("CloudStreamResolver", "resolveSingleUrl éxito SUPER-PARALELO para $videoId")
                diskCache.putCachedSong(key, resultSong)
                return@withContext resultSong
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("CloudStreamResolver", "Parallel Super-Race falló para $videoId: ${e.message}")
        }

        return@withContext null
    }

    private suspend fun tryResolveViaInnerTubeClient(
        videoId: String,
        watchUrl: String,
        quality: CloudAudioQuality,
        attempt: ClientAttempt,
        poTokensProvider: suspend () -> com.soundly.cloud.potoken.PoTokenPair?,
        albumFromTitle: Boolean,
        classifyVideoTrack: Boolean,
        logPrefix: String,
    ): Song? {
        val poTokens = if (attempt.usePoToken) poTokensProvider() else null
        val json = configClient.fetchPlayerApiData(
            videoId = videoId,
            clientName = attempt.clientName,
            clientVersion = attempt.clientVersion,
            clientNumber = attempt.clientNumber,
            userAgent = attempt.ua,
            useAuth = attempt.useAuth,
            forceHost = attempt.forceHost,
            poToken = poTokens?.playerRequestToken,
        ) ?: return null

        val (rawUrl, isM4a) = extractBestAudioUrlFromPlayerJson(json, quality)
        if (rawUrl.isNullOrBlank()) return null

        val candidateUrl = appendStreamingPoToken(rawUrl, poTokens?.streamingToken)
        StreamHeaders.register(candidateUrl, attempt.ua, mimeType = if (isM4a) "audio/mp4" else null)
        if (!isStreamUrlPlayable(candidateUrl)) {
            markClientRefused(videoId, attempt.clientName, attempt.clientVersion)
            android.util.Log.w(
                "CloudStreamResolver",
                "$logPrefix descartado: ${attempt.clientName} devolvió URL no reproducible para $videoId"
            )
            return null
        }

        val vd = json.optJSONObject("videoDetails")
        val title = vd?.optString("title")?.ifBlank { "Cloud Track" } ?: "Cloud Track"
        val rawAuthor = vd?.optString("author").orEmpty()
        val duration = vd?.optLong("lengthSeconds", 0L) ?: 0L
        val mvType = vd?.optString("musicVideoType").orEmpty()
        val isVideoTrack = classifyVideoTrack &&
            !mvType.contains("ATV", ignoreCase = true) &&
            (mvType.contains("OMV", ignoreCase = true) ||
                mvType.contains("UGC", ignoreCase = true) ||
                rawAuthor.endsWith("VEVO", ignoreCase = true))

        android.util.Log.d("CloudStreamResolver", "$logPrefix éxito via ${attempt.clientName} para $videoId")
        return Song(
            id = videoId,
            title = title,
            artist = (rawAuthor.ifBlank { "YouTube Music" }).cleanYouTubeArtist(),
            album = if (albumFromTitle) title else "Cloud",
            duration = duration.toMinSec(),
            thumbnailUrl = playerArtwork(json, videoId),
            streamUrl = candidateUrl,
            videoUrl = watchUrl,
            durationSeconds = duration,
            isM4A = isM4a,
            resultType = if (isVideoTrack) ResultType.VIDEO else ResultType.SONG,
        )
    }

    private suspend fun tryResolveViaNewPipe(
        videoId: String,
        watchUrl: String,
        quality: CloudAudioQuality,
        logPrefix: String,
    ): Song? {
        val extractor = ServiceList.YouTube.getStreamExtractor(watchUrl)
        extractor.fetchPage()
        val info = StreamInfo.getInfo(extractor)
        val bestAudio = quality.selectAudio(
            info.audioStreams,
            bitrateKbps = { it.averageBitrate },
            isAac = { it.format?.name?.contains("M4A", ignoreCase = true) == true },
        )
        val candidateUrl = bestAudio?.content?.takeIf { it.isNotBlank() && isDirectStreamUrl(it) }
        if (candidateUrl == null) {
            android.util.Log.w(
                "CloudStreamResolver",
                "$logPrefix sin streams de audio para $videoId (${info.audioStreams.size} disponibles)"
            )
            return null
        }

        val isM4a = bestAudio.format?.name?.contains("M4A", ignoreCase = true) == true
        val mimeType = bestAudio.format?.mimeType?.takeIf { it.isNotBlank() } ?: if (isM4a) "audio/mp4" else null
        StreamHeaders.register(
            url = candidateUrl,
            userAgent = resolveFallbackUserAgent(candidateUrl),
            mimeType = mimeType,
        )
        if (!isStreamUrlPlayable(candidateUrl)) {
            android.util.Log.w("CloudStreamResolver", "$logPrefix descartado: URL no reproducible para $videoId")
            return null
        }

        android.util.Log.d("CloudStreamResolver", "$logPrefix éxito para $videoId")
        return Song(
            id = info.id,
            title = (info.name ?: "Cloud Track").trim(),
            artist = (info.uploaderName ?: "YouTube Music").cleanYouTubeArtist(),
            album = "Cloud",
            duration = info.duration.toMinSec(),
            thumbnailUrl = (info.thumbnails
                .filter { it.width == it.height && it.height > 0 }
                .maxByOrNull { it.height }?.url
                ?: "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg").forceSquareHighRes(),
            streamUrl = candidateUrl,
            videoUrl = watchUrl,
            durationSeconds = info.duration,
            isM4A = isM4a,
            resultType = ResultType.SONG,
        )
    }

    private fun playerArtwork(json: JSONObject?, videoId: String): String {
        val thumbs = json?.optJSONObject("videoDetails")?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: json?.optJSONObject("microformat")?.optJSONObject("playerMicroformatRenderer")
                ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        if (thumbs != null) {
            for (i in thumbs.length() - 1 downTo 0) {
                val url = thumbs.optJSONObject(i)?.optString("url").orEmpty()
                if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
                    return url.artworkAt(600)
                }
            }
        }
        return ""
    }

    private companion object {
        const val AUTH_BOUNDARY_BYTES = 1024L * 1024
        const val PROBE_READ_BYTES = 16 * 1024
        val PROBE_REFUSAL_CODES = setOf(403, 404, 410)

        const val CLIENT_EXCLUSION_MS = 10L * 60 * 1000
        const val MEMO_TRUST_MS = 10L * 60 * 1000
        const val FAST_RACE_TIMEOUT_MS = 2_000L
        const val FULL_RACE_TIMEOUT_MS = 15_000L

        const val ANDROID_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val ANDROID_VR_LEGACY_UA =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val VISIONOS_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
        const val ANDROID_STREAM_UA =
            "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip"
        const val IOS_STREAM_UA =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    }
}
