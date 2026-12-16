package com.soundly.cloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Motor de historial de YouTube Music (`playbackTracking` / `watchtime` / `atr`)
 * y señales de feedback (`/youtubei/v1/feedback`).
 */
internal class CloudPlaybackTracker(
    private val repoScope: CoroutineScope,
    private val configClient: InnerTubeConfigClient,
    private val playbackSettings: StateFlow<CloudPlaybackSettings>,
    private val connection: StateFlow<CloudConnection>,
) {
    private val _registeredPlays = MutableStateFlow(0)
    val registeredPlays: StateFlow<Int> = _registeredPlays

    private val historyLock = Any()
    private var historyOnline = false
    private val activeHistoryCalls = mutableSetOf<Call>()
    private val mutableHistoryRevision = MutableStateFlow(0L)
    val historyRevision = mutableHistoryRevision.asStateFlow()

    private val trackingMutex = Mutex()
    @Volatile private var activeTrackingSession: PlaybackTrackingSession? = null
    @Volatile private var openingTrackingVideoId: String? = null

    fun setOnlineHistoryMode(enabled: Boolean) {
        synchronized(historyLock) {
            if (historyOnline == enabled) return
            historyOnline = enabled
            invalidateHistorySession()
        }
    }

    fun invalidateHistorySession() {
        synchronized(historyLock) {
            mutableHistoryRevision.value += 1
            activeHistoryCalls.forEach { it.cancel() }
            activeTrackingSession = null
            openingTrackingVideoId = null
        }
    }

    fun onSendListeningHistoryChanged(previous: Boolean, current: Boolean) {
        synchronized(historyLock) {
            if (previous != current) invalidateHistorySession()
        }
    }

    fun resetPlaybackTracking() {
        activeTrackingSession = null
        openingTrackingVideoId = null
    }

    fun canSendListeningHistory(): Boolean = historyCookies(historyRevision.value) != null

    private fun historyCookies(revision: Long): String? = synchronized(historyLock) {
        if (revision != historyRevision.value || !historyOnline || !playbackSettings.value.sendListeningHistory) {
            null
        } else configClient.downloader.getCookies()?.takeIf(String::isNotBlank)
    }

    private fun <T> executeHistoryRequest(
        request: Request,
        revision: Long,
        cookies: String,
        read: (Response) -> T,
    ): T? {
        val call = synchronized(historyLock) {
            if (historyCookies(revision) != cookies) return null
            sharedHttpClient.newCall(request).also { activeHistoryCalls.add(it) }
        }
        return try {
            call.execute().use(read)
        } finally {
            synchronized(historyLock) { activeHistoryCalls.remove(call) }
        }
    }

    private fun applyStatsHeaders(reqBuilder: Request.Builder, cookies: String) {
        val downloader = configClient.downloader
        reqBuilder
            .header("X-Origin", InnerTubeConfigClient.MUSIC_ORIGIN)
            .header("Origin", InnerTubeConfigClient.MUSIC_ORIGIN)
            .header("Referer", "${InnerTubeConfigClient.MUSIC_ORIGIN}/")
            .header("User-Agent", InnerTubeConfigClient.WEB_USER_AGENT)
            .header("Cookie", cookies)
            .header("X-Goog-AuthUser", downloader.getAuthUser())

        downloader.getVisitorData()?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("X-Goog-Visitor-Id", it)
        }
        downloader.getDelegatedId()?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("X-Goog-PageId", it)
        }
        downloader.generateSapisidHash(cookies, InnerTubeConfigClient.MUSIC_ORIGIN)?.let {
            reqBuilder.header("Authorization", it)
        }
    }

    suspend fun fetchTrackingPlayerResponse(videoId: String): JSONObject? {
        val revision = historyRevision.value
        return configClient.fetchTrackingPlayerResponse(
            videoId = videoId,
            currentRevision = revision,
            hasActiveCookies = { historyCookies(revision) != null },
        )
    }

    fun onPlaybackPlaying(videoId: String, durationSeconds: Float = 0f) {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return
        val revision = historyRevision.value
        if (historyCookies(revision) == null) return
        if (connection.value == CloudConnection.OFFLINE) return
        if (activeTrackingSession?.videoId == videoId || openingTrackingVideoId == videoId) return

        openingTrackingVideoId = videoId
        repoScope.launch {
            try {
                openTrackingWithRetries(videoId, durationSeconds, revision)
            } finally {
                if (openingTrackingVideoId == videoId) openingTrackingVideoId = null
            }
        }
    }

    fun onPlaybackProgress(videoId: String, positionSeconds: Long) {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return
        val current = activeTrackingSession ?: return
        if (current.videoId != videoId) return
        if (historyCookies(current.historyRevision) == null) return

        if (!current.atrSent && positionSeconds >= current.atrAfterSeconds) {
            current.atrSent = true
            val atrUrl = current.atrUrl
            if (atrUrl != null) {
                repoScope.launch {
                    runCatching { pingAtrInternal(current, atrUrl) }
                        .onFailure {
                            android.util.Log.w("YouTubeSync", "⚠️ [ATR] Falló para $videoId: ${it.message}")
                        }
                }
            }
        }

        val lastMark = maxOf(current.reportedSeconds, current.flushingTo)
        val shouldFlushEarly = lastMark == 0L && positionSeconds >= EARLY_WATCHTIME_SECONDS
        val shouldFlushInterval = positionSeconds - lastMark >= WATCHTIME_INTERVAL_SECONDS
        if (!shouldFlushEarly && !shouldFlushInterval) return

        repoScope.launch {
            runCatching { flushWatchtimeInternal(current, positionSeconds, state = "playing", final = false) }
                .onFailure {
                    android.util.Log.w("YouTubeSync", "⚠️ [Watchtime] Falló para $videoId: ${it.message}")
                }
        }
    }

    fun onPlaybackPaused(positionSeconds: Long) {
        val current = activeTrackingSession ?: return
        if (positionSeconds <= 0L) return
        if (historyCookies(current.historyRevision) == null) return
        repoScope.launch {
            runCatching { flushWatchtimeInternal(current, positionSeconds, state = "paused", final = false) }
                .onFailure {
                    android.util.Log.w("YouTubeSync", "⚠️ [Watchtime Pausa] Falló para ${current.videoId}: ${it.message}")
                }
        }
    }

    fun onPlaybackTrackChanged(positionSeconds: Long) {
        openingTrackingVideoId = null
        val closing = activeTrackingSession ?: return
        activeTrackingSession = null
        repoScope.launch {
            runCatching { flushWatchtimeInternal(closing, positionSeconds, state = "paused", final = true) }
                .onFailure {
                    android.util.Log.w("YouTubeSync", "⚠️ [Watchtime Final] Falló para ${closing.videoId}: ${it.message}")
                }
        }
    }

    fun onPlaybackFinished(positionSeconds: Long) {
        openingTrackingVideoId = null
        val closing = activeTrackingSession ?: return
        activeTrackingSession = null
        repoScope.launch {
            withContext(NonCancellable) {
                runCatching { flushWatchtimeInternal(closing, positionSeconds, state = "paused", final = true) }
                    .onFailure {
                        android.util.Log.w("YouTubeSync", "⚠️ [Watchtime Cierre] Falló para ${closing.videoId}: ${it.message}")
                    }
            }
        }
    }

    private suspend fun openTrackingWithRetries(videoId: String, durationSeconds: Float, revision: Long) {
        repeat(TRACKING_OPEN_ATTEMPTS) { attempt ->
            if (openingTrackingVideoId != videoId || historyCookies(revision) == null) return
            val settled = try {
                openTrackingOnce(videoId, durationSeconds, revision)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.w(
                    "YouTubeSync",
                    "⚠️ [Historial] Error abriendo sesión para $videoId (intento ${attempt + 1}/$TRACKING_OPEN_ATTEMPTS): ${e.message}"
                )
                false
            }
            if (settled) return
            if (attempt < TRACKING_OPEN_ATTEMPTS - 1) {
                delay(TRACKING_OPEN_RETRY_DELAY_MS)
            }
        }
    }

    private suspend fun openTrackingOnce(videoId: String, durationSeconds: Float, revision: Long): Boolean =
        trackingMutex.withLock {
            if (openingTrackingVideoId != videoId) return@withLock true
            if (activeTrackingSession?.videoId == videoId) return@withLock true
            val cookies = historyCookies(revision) ?: return@withLock true

            val playerResponse = fetchTrackingPlayerResponse(videoId)
            if (openingTrackingVideoId != videoId || historyCookies(revision) != cookies) return@withLock true
            if (playerResponse == null) {
                android.util.Log.w("YouTubeSync", "⚠️ [Tracking] Sin respuesta playbackTracking para $videoId; reintentando si quedan intentos")
                return@withLock false
            }

            val fresh = PlaybackTrackingSession.fromPlayerResponse(videoId, playerResponse, durationSeconds)
                ?.also { it.historyRevision = revision }
                ?: run {
                    android.util.Log.w("YouTubeSync", "⚠️ [Tracking] Player declinó playbackTracking para $videoId")
                    return@withLock true
                }

            val status = pingPlaybackInternal(fresh) ?: return@withLock false
            if (openingTrackingVideoId != videoId || historyCookies(revision) != cookies) return@withLock true
            if (status !in 200..299) {
                android.util.Log.w("YouTubeSync", "⚠️ [Ping Inicial] HTTP $status para $videoId")
                return@withLock false
            }

            activeTrackingSession = fresh
            _registeredPlays.value += 1
            android.util.Log.i(
                "YouTubeSync",
                "✅ [Historial] Entrada creada en YouTube | videoId=$videoId | cpn=${fresh.cpn} | HTTP $status"
            )
            true
        }

    private suspend fun pingPlaybackInternal(session: PlaybackTrackingSession): Int? {
        val revision = session.historyRevision
        val cookies = historyCookies(revision) ?: return null
        if (!configClient.isConfigLoaded()) configClient.refreshInnerTubeConfig()
        val url = commonStatsUrl(session.playbackUrl, session.cpn)
        val reqBuilder = Request.Builder().url(url).get()
        applyStatsHeaders(reqBuilder, cookies)
        return executeHistoryRequest(reqBuilder.build(), revision, cookies) { resp ->
            android.util.Log.i(
                "YouTubeSync",
                "▶️ [Ping Inicial] videostatsPlaybackUrl | videoId=${session.videoId} | cpn=${session.cpn} | HTTP ${resp.code}"
            )
            resp.code
        }
    }

    private suspend fun pingAtrInternal(session: PlaybackTrackingSession, atrUrl: String): Int? {
        val revision = session.historyRevision
        val cookies = historyCookies(revision) ?: return null
        if (!configClient.isConfigLoaded()) configClient.refreshInnerTubeConfig()
        val separator = if (atrUrl.contains("?")) "&" else "?"
        val url = "$atrUrl${separator}cpn=${session.cpn}"
        val reqBuilder = Request.Builder().url(url).get()
        applyStatsHeaders(reqBuilder, cookies)
        return executeHistoryRequest(reqBuilder.build(), revision, cookies) { resp ->
            android.util.Log.i(
                "YouTubeSync",
                "🎯 [ATR] videoId=${session.videoId} | cpn=${session.cpn} | HTTP ${resp.code}"
            )
            resp.code
        }
    }

    private suspend fun flushWatchtimeInternal(
        session: PlaybackTrackingSession,
        positionSeconds: Long,
        state: String,
        final: Boolean,
    ) {
        val watchtimeUrl = session.watchtimeUrl ?: return
        val clampedSeconds = positionSeconds.coerceAtLeast(0L)
        if (!final && clampedSeconds <= session.reportedSeconds) return
        val revision = session.historyRevision
        val cookies = historyCookies(revision) ?: return
        if (!configClient.isConfigLoaded()) configClient.refreshInnerTubeConfig()

        session.flushingTo = maxOf(session.flushingTo, clampedSeconds)
        trackingMutex.withLock {
            val activeCookies = historyCookies(revision) ?: return@withLock
            val secStr = clampedSeconds.toString()
            val url = commonStatsUrl(watchtimeUrl, session.cpn) +
                "&st=0" +
                "&et=$secStr" +
                "&cmt=$secStr" +
                "&state=${if (final) "paused" else state}" +
                (if (final) "&final=1" else "")

            val reqBuilder = Request.Builder().url(url).get()
            applyStatsHeaders(reqBuilder, activeCookies)
            val status = executeHistoryRequest(reqBuilder.build(), revision, activeCookies) { it.code }
            if (status != null) {
                val prevReported = session.reportedSeconds
                session.reportedSeconds = maxOf(session.reportedSeconds, clampedSeconds)
                val icon = if (status in 200..299) "✅" else "⚠️"
                android.util.Log.i(
                    "YouTubeSync",
                    "$icon [Watchtime] videoId=${session.videoId} | cpn=${session.cpn} | ${secStr}s" +
                        "${if (final) " (final)" else ""} | state=${if (final) "paused" else state} | HTTP $status"
                )
                if (status in 200..299 && prevReported < EARLY_WATCHTIME_SECONDS && clampedSeconds >= EARLY_WATCHTIME_SECONDS) {
                    _registeredPlays.value += 1
                }
            }
        }
    }

    private fun commonStatsUrl(baseUrl: String, cpn: String): String {
        val separator = if (baseUrl.contains("?")) "&" else "?"
        val clientVersion = runCatching { configClient.downloader.getClientVersion() }
            .getOrDefault("").ifBlank { InnerTubeConfigClient.FALLBACK_WEB_REMIX_VERSION }
        val locale = Locale.getDefault()
        val hl = locale.language.ifBlank { "es" }
        val cr = locale.country.ifBlank { "MX" }
        return buildString {
            append(baseUrl)
            append(separator)
            append("ver=2")
            append("&c=WEB_REMIX")
            append("&cver=").append(clientVersion)
            append("&cpn=").append(cpn)
            append("&cplayer=UNIPLAYER")
            append("&cbr=Chrome")
            append("&cbrver=141.0.0.0")
            append("&cos=Windows")
            append("&cosver=10.0")
            append("&hl=").append(hl)
            append("&cr=").append(cr)
        }
    }

    suspend fun sendFeedback(feedbackToken: String): Boolean = withContext(Dispatchers.IO) {
        if (feedbackToken.isBlank()) return@withContext false
        try {
            configClient.ensureInitialized()
            val downloader = configClient.downloader
            val cookies = downloader.getCookies() ?: return@withContext false
            val apiKey = configClient.ensureInnerTubeConfig() ?: run {
                android.util.Log.w("YouTubeSync", "sendFeedback: sin InnerTube API key tras refrescar config")
                return@withContext false
            }
            val url = configClient.buildInnerTubeUrl("feedback", apiKey)

            val body = JSONObject().apply {
                put("feedbackTokens", JSONArray().apply { put(feedbackToken) })
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", downloader.getClientVersion())
                        put("hl", "es")
                        put("gl", "MX")
                    })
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
                .header("X-Goog-AuthUser", downloader.getAuthUser())

            downloader.generateSapisidHash(cookies, InnerTubeConfigClient.MUSIC_ORIGIN)?.let {
                reqBuilder.header("Authorization", it)
            }
            downloader.getVisitorData()?.let { reqBuilder.header("X-Goog-Visitor-Id", it) }
            downloader.getIdentityToken()?.takeIf { it.isNotEmpty() }?.let {
                reqBuilder.header("X-YouTube-Identity-Token", it)
            }

            sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val ok = resp.code == 200 || resp.code == 204
                android.util.Log.i(
                    "YouTubeSync",
                    "${if (ok) "✅" else "⚠️"} [Feedback] Señal enviada | HTTP ${resp.code}"
                )
                ok
            }
        } catch (e: Exception) {
            android.util.Log.e("YouTubeSync", "❌ [Feedback] Error: ${e.message}")
            false
        }
    }

    private companion object {
        const val WATCHTIME_INTERVAL_SECONDS = 30L
        const val EARLY_WATCHTIME_SECONDS = 10L
        const val TRACKING_OPEN_ATTEMPTS = 3
        const val TRACKING_OPEN_RETRY_DELAY_MS = 2_000L
    }
}
