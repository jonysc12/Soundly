package com.soundly.cloud

import android.content.Context
import com.soundly.cloud.potoken.PoTokenPair
import com.soundly.cloud.potoken.PoTokenProvider
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Cliente de configuración, sesión, autenticación InnerTube, PO tokens (BotGuard)
 * e inicialización de NewPipe / yt-dlp compartido por los servicios de `SoundlyCloud`.
 */
internal class InnerTubeConfigClient(
    private val context: Context,
    private val repoScope: CoroutineScope,
    private val diskCache: CloudDiskCache,
    private val downloaderFilter: (String) -> String,
    private val onCookiesChanged: (cookiesReset: Boolean) -> Unit,
) {
    internal val appContext: Context
        get() = context.applicationContext ?: context

    val downloader = NewPipeDownloader(downloaderFilter)

    @Volatile
    private var isInitialized = false

    @Volatile
    private var configLoaded = false
    private val configMutex = Mutex()

    @Volatile
    private var cachedProfile: Pair<String, YouTubeProfile>? = null

    @Volatile
    private var lastAppliedCookies: String? = null

    @Volatile
    private var hasAppliedCookies: Boolean = false
    private val cookieUpdateLock = Any()

    @Volatile
    private var ytDlpInitialized: Boolean = false
    private val ytDlpInitLock = Any()

    @Volatile
    private var cachedSignatureTimestamp: Int? = null

    val lastPlayerResponseCache = ConcurrentHashMap<String, JSONObject>()

    private val poTokenProvider by lazy { PoTokenProvider(context) }
    private val poTokenScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun ensureInitialized() {
        if (!isInitialized) {
            synchronized(this) {
                if (!isInitialized) {
                    try {
                        android.util.Log.d("InnerTubeConfigClient", "Inicializando NewPipe...")
                        NewPipe.init(downloader, Localization.DEFAULT)
                        isInitialized = true
                        diskCache.loadDiskCache()
                        diskCache.loadHomeDiskCache()
                        android.util.Log.d("InnerTubeConfigClient", "NewPipe inicializado correctamente")
                    } catch (e: Exception) {
                        if (e.message?.contains("already initialized") == true) {
                            isInitialized = true
                        } else {
                            android.util.Log.e("InnerTubeConfigClient", "Error al inicializar NewPipe: ${e.message}", e)
                        }
                    }
                }
            }
        }
    }

    fun ensureYtDlpInitialized() {
        if (ytDlpInitialized) return
        synchronized(ytDlpInitLock) {
            if (ytDlpInitialized) return
            YoutubeDL.getInstance().init(context.applicationContext)
            ytDlpInitialized = true
        }
    }

    fun warmUpConnections() {
        repoScope.launch {
            try {
                val request = Request.Builder().url("https://www.youtube.com").head().build()
                sharedHttpClient.newCall(request).execute().close()
            } catch (_: Exception) {
            }
        }
    }

    fun updateCookies(cookies: String?) {
        val normalized = cookies?.takeIf { it.isNotBlank() }
        val shouldResetCaches: Boolean
        val shouldDeleteDiskCache: Boolean
        synchronized(cookieUpdateLock) {
            if (hasAppliedCookies && normalized == lastAppliedCookies) {
                downloader.setCookies(normalized)
                return
            }
            shouldDeleteDiskCache = hasAppliedCookies && normalized != lastAppliedCookies
            shouldResetCaches = true
            hasAppliedCookies = true
            lastAppliedCookies = normalized
            configLoaded = false
            lastPlayerResponseCache.clear()
            downloader.setCookies(normalized)
            onCookiesChanged(shouldDeleteDiskCache)
        }

        if (!shouldResetCaches) return

        if (shouldDeleteDiskCache) {
            diskCache.clearSessionCachesAndHomeDisk()
        }

        if (normalized != null) {
            repoScope.launch {
                refreshInnerTubeConfig()
            }
        }
    }

    fun getCookies(): String? = downloader.getCookies()
    fun getVisitorData(): String? = downloader.getVisitorData()
    fun getLastPlayerResponse(videoId: String): JSONObject? = lastPlayerResponseCache[videoId]

    fun isConfigLoaded(): Boolean = configLoaded

    /**
     * Garantiza que existe una `INNERTUBE_API_KEY` válida (refrescando la configuración
     * desde `music.youtube.com` si aún no está cargada o si falta la API key).
     * Devuelve `null` si no se pudo obtener, evitando enviar `key=null` o claves truncadas.
     */
    suspend fun ensureInnerTubeConfig(): String? {
        downloader.getApiKey()?.takeIf { it.isNotBlank() }?.let { existing ->
            if (configLoaded) return existing
        }
        refreshInnerTubeConfig(force = downloader.getApiKey().isNullOrBlank())
        return downloader.getApiKey()?.takeIf { it.isNotBlank() }
    }

    suspend fun refreshInnerTubeConfig(force: Boolean = false): Unit = withContext(Dispatchers.IO) {
        if (configLoaded && !force && !downloader.getApiKey().isNullOrBlank()) return@withContext
        val cookiesSnapshot = downloader.getCookies()
        configMutex.withLock {
            if (configLoaded && !force && !downloader.getApiKey().isNullOrBlank()) return@withLock
            try {
                if (downloader.getCookies() != cookiesSnapshot) return@withLock
                loadInnerTubeConfig(downloader)
                if (downloader.getCookies() == cookiesSnapshot && !downloader.getApiKey().isNullOrBlank()) {
                    configLoaded = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("InnerTubeConfigClient", "Error al refrescar config InnerTube", e)
            }
        }
    }

    fun buildInnerTubeUrl(
        endpoint: String,
        apiKey: String?,
        extraParams: Map<String, String> = emptyMap(),
    ): String {
        val cleanEndpoint = endpoint.trimStart('/')
        val builder = "$MUSIC_ORIGIN/youtubei/v1/$cleanEndpoint".toHttpUrl().newBuilder()
        apiKey?.takeIf { it.isNotBlank() }?.let { builder.addQueryParameter("key", it) }
        builder.addQueryParameter("prettyPrint", "false")
        extraParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build().toString()
    }

    fun buildWebRemixHeaders(
        apiKey: String? = null,
        cookies: String? = downloader.getCookies(),
        visitorId: String? = downloader.getVisitorData(),
        idToken: String? = downloader.getIdentityToken(),
        clientVersion: String = downloader.getClientVersion().ifBlank { FALLBACK_WEB_REMIX_VERSION },
        includeAuthUser: Boolean = true,
    ): Map<String, List<String>> {
        val headers = linkedMapOf(
            "Content-Type" to listOf("application/json"),
            "X-YouTube-Client-Name" to listOf("67"),
            "X-YouTube-Client-Version" to listOf(clientVersion),
            "Referer" to listOf("$MUSIC_ORIGIN/"),
            "Accept-Language" to listOf("es-MX,es;q=0.9,en-US;q=0.8"),
        )
        if (!apiKey.isNullOrBlank()) headers["X-Goog-Api-Key"] = listOf(apiKey)
        if (includeAuthUser) headers["X-Goog-AuthUser"] = listOf(downloader.getAuthUser())
        if (!cookies.isNullOrBlank()) headers["Cookie"] = listOf(cookies)
        if (!idToken.isNullOrBlank()) headers["X-YouTube-Identity-Token"] = listOf(idToken)
        if (!visitorId.isNullOrBlank()) headers["X-Goog-Visitor-Id"] = listOf(visitorId)
        return headers
    }

    fun loadInnerTubeConfig(session: NewPipeDownloader): String {
        val locale = Locale.getDefault()
        val lang = locale.language.ifBlank { "es" }
        val country = locale.country.ifBlank { "MX" }
        val request = org.schabi.newpipe.extractor.downloader.Request(
            "GET", "$MUSIC_ORIGIN/",
            mapOf(
                "User-Agent" to listOf(WEB_USER_AGENT),
                "Accept-Language" to listOf("$lang-$country,$lang;q=0.9,en-US;q=0.8"),
            ),
            null, Localization.DEFAULT, true
        )
        val html = session.execute(request).responseBody().orEmpty()
        val apiKey = readMusicPageConfig(html, "INNERTUBE_API_KEY|API_KEY|innertubeApiKey")
        val clientVersion = readMusicPageConfig(html, "INNERTUBE_CLIENT_VERSION|clientVersion")

        val signedIn = Regex("""["']LOGGED_IN["']\s*:\s*(true|false)""").find(html)?.groupValues?.get(1) == "true"
        val hasCookies = !session.getCookies().isNullOrBlank()

        if (hasCookies && !signedIn) {
            android.util.Log.w("InnerTubeConfigClient", "loadInnerTubeConfig: music.youtube.com devolvió shell sin sesión; conservando solo clientVersion/apiKey")
            session.setInnerTubeConfig(
                apiKey = apiKey,
                idToken = null,
                version = clientVersion,
                loggedIn = false,
            )
            return html
        }

        val idToken = if (signedIn) {
            readMusicPageConfig(html, "ID_TOKEN|idToken|identityToken|IDENTITY_TOKEN|X-YouTube-Identity-Token")
        } else null
        val delegatedId = if (signedIn) {
            readMusicPageConfig(html, "DELEGATED_SESSION_ID|delegatedSessionId")
        } else null
        val dataSyncId = if (signedIn) {
            readMusicPageConfig(html, "DATASYNC_ID|datasyncId")
        } else null
        val authUser = if (signedIn) {
            Regex("""["'](?:SESSION_INDEX|authUser|SESSION_USER)["']\s*:\s*["']?(\d+)""")
                .find(html)?.groupValues?.get(1)
                ?: Regex("""ytcfg\.set\s*\(\s*["']SESSION_INDEX["']\s*,\s*["']?(\d+)""")
                    .find(html)?.groupValues?.get(1)
                ?: "0"
        } else "0"

        session.setInnerTubeConfig(
            apiKey = apiKey,
            idToken = idToken,
            version = clientVersion,
            delegatedId = delegatedId,
            authUser = authUser,
            dataSyncId = dataSyncId,
            loggedIn = signedIn,
        )
        val visitor = readMusicPageConfig(html, "VISITOR_DATA|visitorData")
        if (signedIn && !visitor.isNullOrBlank()) {
            session.setSessionBoundVisitorData(visitor)
        } else if (!visitor.isNullOrBlank()) {
            session.setVisitorData(visitor)
        }
        return html
    }

    suspend fun fetchYouTubeProfile(cookies: String): YouTubeProfile? = withContext(Dispatchers.IO) {
        if (cookies.isBlank()) return@withContext null
        cachedProfile?.takeIf { it.first == cookies }?.let { return@withContext it.second }

        val session = NewPipeDownloader().apply { setCookies(cookies) }
        val page = try {
            loadInnerTubeConfig(session)
        } catch (e: java.io.IOException) {
            android.util.Log.w("InnerTubeConfigClient", "No se pudo cargar la configuración del perfil", e)
            ""
        }
        val clientVersion = session.getClientVersion()
        val locale = Locale.getDefault()
        val contextObj = JSONObject().apply {
            put("client", JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", clientVersion)
                put("hl", locale.language.ifBlank { "es" })
                put("gl", locale.country.ifBlank { "MX" })
            })
            put("user", JSONObject().apply {
                put("enableSafetyMode", false)
                put("lockedSafetyMode", false)
                session.getDataSyncId()?.let { put("onBehalfOfUser", it) }
            })
        }
        val headers = mapOf(
            "Content-Type" to listOf("application/json"),
            "X-YouTube-Client-Name" to listOf("67"),
            "X-YouTube-Client-Version" to listOf(clientVersion),
        )
        val sessionKey = session.getApiKey()?.takeIf { it.isNotBlank() }

        fun requestProfile(endpoint: String, browseId: String? = null): YouTubeProfile? {
            return try {
                val body = JSONObject().apply {
                    put("context", contextObj)
                    browseId?.let { put("browseId", it) }
                }
                val requestUrl = buildInnerTubeUrl(endpoint, sessionKey)
                val request = org.schabi.newpipe.extractor.downloader.Request(
                    "POST", requestUrl,
                    headers, body.toString().toByteArray(), Localization.DEFAULT, true
                )
                val response = session.execute(request)
                if (response.responseCode() !in 200..299) return null
                findAccountHeader(JSONObject(response.responseBody()))?.let(::parseProfileFromAccountHeader)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("InnerTubeConfigClient", "No se pudo leer el perfil de YouTube Music", e)
                null
            }
        }

        val profile = requestProfile("account/account_menu")
            ?: parseProfileFromMusicPage(page)
            ?: requestProfile("browse", "FEmusic_home")
        if (profile != null && profile.avatarUrl.isNotBlank()) cachedProfile = cookies to profile
        profile
    }

    fun warmUpPoTokens(awaitQuietUi: suspend () -> Unit = {}) {
        poTokenScope.launch {
            try {
                if (downloader.getVisitorData().isNullOrBlank()) downloader.fetchVisitorData()
                val visitorData = downloader.getVisitorData()?.takeIf { it.isNotBlank() } ?: return@launch
                awaitQuietUi()
                poTokenProvider.warmUp(visitorData)
            } catch (e: Exception) {
                android.util.Log.d("InnerTubeConfigClient", "Precalentado de PO tokens omitido: ${e.message}")
            }
        }
    }

    suspend fun poTokensFor(
        videoId: String,
        budgetMs: Long = PO_TOKEN_PLAY_BUDGET_MS,
    ): PoTokenPair? {
        if (!poTokenProvider.isAvailable) return null
        val visitorData = downloader.getVisitorData()?.takeIf { it.isNotBlank() } ?: return null
        return withTimeoutOrNull(budgetMs) { poTokenProvider.tokensFor(videoId, visitorData) }
    }

    suspend fun getSignatureTimestamp(videoId: String, forceRefresh: Boolean = false): Int? {
        if (!forceRefresh) cachedSignatureTimestamp?.let { return it }
        return withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                runCatching {
                    ensureInitialized()
                    org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
                        .getSignatureTimestamp(videoId)
                }.onFailure {
                    android.util.Log.w("InnerTubeConfigClient", "NewPipe getSignatureTimestamp($videoId) falló: ${it.message}")
                }.getOrNull()?.let { sts ->
                    android.util.Log.i("InnerTubeConfigClient", "signatureTimestamp obtenido vía NewPipe: $sts")
                    cachedSignatureTimestamp = sts
                    return@withContext sts
                }
            }

            try {
                val shell = org.schabi.newpipe.extractor.downloader.Request(
                    "GET", "$MUSIC_ORIGIN/", mapOf("User-Agent" to listOf(WEB_USER_AGENT)), null,
                    Localization.DEFAULT, true
                )
                val html = downloader.execute(shell).responseBody() ?: ""
                val jsPath = Regex("\"jsUrl\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
                    ?: Regex("""/s/player/[A-Za-z0-9_\-./]+?base\.js""").find(html)?.value
                if (jsPath.isNullOrBlank()) {
                    android.util.Log.e("InnerTubeConfigClient", "signatureTimestamp: sin URL del player JS en el shell")
                    return@withContext null
                }
                val jsUrl = if (jsPath.startsWith("http")) jsPath else "$MUSIC_ORIGIN$jsPath"
                val jsReq = org.schabi.newpipe.extractor.downloader.Request(
                    "GET", jsUrl, mapOf("User-Agent" to listOf(WEB_USER_AGENT)), null,
                    Localization.DEFAULT, true
                )
                val js = downloader.execute(jsReq).responseBody() ?: ""
                val sts = Regex("""signatureTimestamp["\s:]+(\d+)""").find(js)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex(""""sts":"?(\d+)""").find(js)?.groupValues?.get(1)?.toIntOrNull()
                if (sts == null) {
                    android.util.Log.e("InnerTubeConfigClient", "signatureTimestamp: patrón no encontrado en el player JS")
                    return@withContext null
                }
                android.util.Log.i("InnerTubeConfigClient", "signatureTimestamp extraído del player JS: $sts")
                cachedSignatureTimestamp = sts
                sts
            } catch (e: Exception) {
                android.util.Log.e("InnerTubeConfigClient", "signatureTimestamp falló: ${e.message}")
                null
            }
        }
    }

    suspend fun fetchTrackingPlayerResponse(
        videoId: String,
        currentRevision: Long,
        hasActiveCookies: () -> Boolean,
    ): JSONObject? {
        if (!hasActiveCookies()) return null
        ensureInitialized()
        ensureInnerTubeConfig()
        if (downloader.getVisitorData().isNullOrBlank()) {
            runCatching { downloader.fetchVisitorData() }
        }
        if (!hasActiveCookies()) return null

        val sts = getSignatureTimestamp(videoId, forceRefresh = false)
            ?: getSignatureTimestamp(videoId, forceRefresh = true)
            ?: return null
        if (!hasActiveCookies()) return null

        val json = fetchPlayerApiData(
            videoId = videoId,
            clientName = "WEB_REMIX",
            clientVersion = downloader.getClientVersion().ifBlank { FALLBACK_WEB_REMIX_VERSION },
            clientNumber = "67",
            userAgent = WEB_USER_AGENT,
            useAuth = true,
            signatureTimestamp = sts
        )
        val hasTracking = json?.optJSONObject("playbackTracking")
            ?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.isNotBlank() == true
        if (hasTracking && hasActiveCookies()) return json

        cachedSignatureTimestamp = null
        val freshSts = getSignatureTimestamp(videoId, forceRefresh = true) ?: return null
        if (freshSts != sts && hasActiveCookies()) {
            val retryJson = fetchPlayerApiData(
                videoId = videoId,
                clientName = "WEB_REMIX",
                clientVersion = downloader.getClientVersion().ifBlank { FALLBACK_WEB_REMIX_VERSION },
                clientNumber = "67",
                userAgent = WEB_USER_AGENT,
                useAuth = true,
                signatureTimestamp = freshSts
            )
            val retryHasTracking = retryJson?.optJSONObject("playbackTracking")
                ?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.isNotBlank() == true
            if (retryHasTracking && hasActiveCookies()) return retryJson
        }
        return null
    }

    suspend fun fetchPlayerApiData(
        videoId: String,
        clientName: String,
        clientVersion: String,
        clientNumber: String,
        userAgent: String,
        useAuth: Boolean = false,
        forceHost: String? = null,
        poToken: String? = null,
        signatureTimestamp: Int? = null
    ): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val isAndroidClient = clientName.startsWith("ANDROID", ignoreCase = true)
            val isTvClient = clientName.contains("TV", ignoreCase = true)
            val isIosClient = clientName.startsWith("IOS", ignoreCase = true)
            val isWebClient = clientName.startsWith("WEB", ignoreCase = true)
            val isVisionOsClient = clientName.equals("VISIONOS", ignoreCase = true)

            val baseHost = forceHost ?: when {
                isAndroidClient || isTvClient || isIosClient || isVisionOsClient -> "https://www.youtube.com"
                else -> MUSIC_ORIGIN
            }

            val apiKey = when {
                isVisionOsClient -> null
                isIosClient -> IOS_INNERTUBE_KEY
                isAndroidClient -> ANDROID_INNERTUBE_KEY
                else -> ensureInnerTubeConfig() ?: downloader.getApiKey()?.takeIf { it.isNotBlank() }
            }
            val playerUrl = if (!apiKey.isNullOrBlank()) {
                "$baseHost/youtubei/v1/player?key=$apiKey&prettyPrint=false"
            } else {
                "$baseHost/youtubei/v1/player?prettyPrint=false"
            }

            val clientObj = JSONObject().apply {
                put("clientName", clientName)
                put("clientVersion", clientVersion)
                put("hl", "es")
                put("gl", "MX")
                downloader.getVisitorData()?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) }
                if (clientName.contains("EMBEDDED", ignoreCase = true)) {
                    put("clientScreen", "EMBED")
                }
                if (clientName == "ANDROID_TESTSUITE") {
                    put("androidSdkVersion", 30)
                    put("osName", "Android")
                    put("osVersion", "11")
                    put("platform", "MOBILE")
                } else if (clientName == "ANDROID") {
                    put("androidSdkVersion", 30)
                    put("osName", "Android")
                    put("osVersion", "11")
                    put("platform", "MOBILE")
                    put("userAgent", userAgent)
                } else if (clientName == "ANDROID_VR") {
                    put("androidSdkVersion", 32)
                    put("osName", "Android")
                    put("osVersion", "12L")
                    put("platform", "MOBILE")
                    put("deviceMake", "Oculus")
                    put("deviceModel", "Quest 3")
                    put("userAgent", userAgent)
                } else if (isAndroidClient) {
                    put("androidSdkVersion", 34)
                    put("osName", "Android")
                    put("osVersion", "14")
                    put("platform", "MOBILE")
                    put("deviceMake", "Google")
                    put("deviceModel", "Pixel 7")
                    put("userAgent", userAgent)
                } else if (isVisionOsClient) {
                    put("deviceMake", "Apple")
                    put("deviceModel", "RealityDevice17,1")
                    put("osName", "visionOS")
                    put("osVersion", "26.5.23O471")
                    put("userAgent", userAgent)
                }
                if (isIosClient) {
                    put("osName", "iPhone")
                    put("osVersion", "18.3.2.22D82")
                    put("platform", "MOBILE")
                    put("deviceMake", "Apple")
                    put("deviceModel", "iPhone16,2")
                    put("userInterfaceTheme", "USER_INTERFACE_THEME_DARK")
                    put("timeZone", "UTC")
                }
                if (isTvClient) {
                    put("platform", "TV")
                    put("userAgent", userAgent)
                }
                if (isWebClient) {
                    put("platform", "DESKTOP")
                }
            }

            val body = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", clientObj)
                    if (useAuth) {
                        put("user", JSONObject().apply {
                            put("lockedSafetyMode", false)
                            downloader.getDataSyncId()?.let { put("onBehalfOfUser", it) }
                        })
                        put("request", JSONObject().apply {
                            put("useSsl", true)
                        })
                    }
                    if (clientName.contains("EMBEDDED", ignoreCase = true)) {
                        put("thirdParty", JSONObject().apply {
                            put("embedUrl", "https://google.com")
                        })
                    }
                })
                if (!poToken.isNullOrBlank()) {
                    put("serviceIntegrityDimensions", JSONObject().apply {
                        put("poToken", poToken)
                    })
                }
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                if (signatureTimestamp != null) {
                    put("playbackContext", JSONObject().apply {
                        put("contentPlaybackContext", JSONObject().apply {
                            put("html5Preference", "HTML5_PREF_WANTS")
                            put("referer", "$MUSIC_ORIGIN/watch?v=$videoId")
                            put("signatureTimestamp", signatureTimestamp)
                        })
                    })
                }
            }.toString()

            val jsonMediaType = "application/json; charset=utf-8".toMediaType()
            val locale = Locale.getDefault()
            val lang = locale.language.ifBlank { "es" }
            val country = locale.country.ifBlank { "MX" }
            val reqBuilder = Request.Builder()
                .url(playerUrl)
                .post(body.toByteArray().toRequestBody(jsonMediaType))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", userAgent)
                .header("Accept-Language", "$lang-$country,$lang;q=0.9,en-US;q=0.8")
                .header("X-YouTube-Client-Name", clientNumber)
                .header("X-YouTube-Client-Version", clientVersion)

            if (!isAndroidClient && !isIosClient) {
                reqBuilder.header("Origin", baseHost)
                reqBuilder.header("X-Origin", baseHost)
                reqBuilder.header("Referer", "$baseHost/")
            }

            downloader.getVisitorData()
                ?.takeIf { it.isNotBlank() }
                ?.let { reqBuilder.header("X-Goog-Visitor-Id", it) }

            if (useAuth) {
                val cookies = downloader.getCookies()
                if (!cookies.isNullOrBlank()) {
                    reqBuilder.header("Cookie", cookies)
                    reqBuilder.header("X-Goog-AuthUser", downloader.getAuthUser())

                    val sapisidHash = downloader.generateSapisidHash(cookies, baseHost)
                    if (sapisidHash != null) {
                        reqBuilder.header("Authorization", sapisidHash)
                    }
                }
                downloader.getIdentityToken()?.takeIf { it.isNotEmpty() }?.let {
                    reqBuilder.header("X-YouTube-Identity-Token", it)
                }
                downloader.getDelegatedId()?.takeIf { it.isNotEmpty() }?.let { pageId ->
                    reqBuilder.header("X-Goog-PageId", pageId)
                    reqBuilder.header("X-YouTube-Delegated-Session-Id", pageId)
                }
            }

            sharedHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val respBody = readBoundedResponseBody(response, MAX_PLAYER_RESPONSE_BYTES)
                if (response.isSuccessful && respBody.isNotEmpty()) {
                    val json = JSONObject(respBody)
                    val playabilityStatus = json.optJSONObject("playabilityStatus")
                    val status = playabilityStatus?.optString("status") ?: "OK"
                    val hasTracking = json.optJSONObject("playbackTracking")
                        ?.optJSONObject("videostatsPlaybackUrl")?.optString("baseUrl")?.isNotBlank() == true
                    if (status == "OK" || (useAuth && signatureTimestamp != null && hasTracking)) {
                        android.util.Log.d(
                            "InnerTubeConfigClient",
                            "fetchPlayerApiData ($clientName, auth=$useAuth) éxito code=${response.code} status=$status hasTracking=$hasTracking"
                        )
                        if (useAuth && hasTracking) {
                            if (lastPlayerResponseCache.size >= 32) {
                                lastPlayerResponseCache.keys.firstOrNull()?.let { lastPlayerResponseCache.remove(it) }
                            }
                            lastPlayerResponseCache[videoId] = json
                        }
                        json
                    } else {
                        android.util.Log.w(
                            "InnerTubeConfigClient",
                            "fetchPlayerApiData ($clientName, auth=$useAuth) rechazado por YouTube. " +
                                "status=$status reason=${playabilityStatus?.optString("reason")} sts=$signatureTimestamp"
                        )
                        null
                    }
                } else {
                    android.util.Log.w(
                        "InnerTubeConfigClient",
                        "fetchPlayerApiData ($clientName) falló code=${response.code}: ${respBody.take(200)}"
                    )
                    null
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("InnerTubeConfigClient", "Error fetchPlayerApiData ($clientName): ${e.message}")
            null
        }
    }

    private fun readMusicPageConfig(html: String, keys: String): String? =
        Regex("[\"'](?:$keys)[\"']\\s*:\\s*[\"']([^\"']+)[\"']").find(html)?.groupValues?.get(1)
            ?: Regex("ytcfg\\.set\\s*\\(\\s*[\"'](?:$keys)[\"']\\s*,\\s*[\"']([^\"']+)[\"']").find(html)?.groupValues?.get(1)

    private fun findAccountHeader(obj: Any, depth: Int = 0): JSONObject? {
        if (depth > 18) return null
        try {
            when (obj) {
                is JSONObject -> {
                    if (obj.has("activeAccountHeaderRenderer")) {
                        return obj.getJSONObject("activeAccountHeaderRenderer")
                    }
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val child = obj.opt(key)
                        if (child != null) {
                            val found = findAccountHeader(child, depth + 1)
                            if (found != null) return found
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until minOf(obj.length(), 60)) {
                        val child = obj.opt(i)
                        if (child != null) {
                            val found = findAccountHeader(child, depth + 1)
                            if (found != null) return found
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return null
    }

    private fun parseProfileFromAccountHeader(header: JSONObject): YouTubeProfile? {
        fun text(key: String): String? {
            val value = header.opt(key)
            return when (value) {
                is String -> value
                is JSONObject -> (value.opt("simpleText") as? String)?.takeIf(String::isNotBlank)
                    ?: value.optJSONArray("runs")?.optJSONObject(0)?.opt("text") as? String
                else -> null
            }?.takeIf(String::isNotBlank)
        }

        val name = text("accountName") ?: text("title") ?: return null
        val avatarUrl = sequenceOf("accountPhoto", "thumbnail").mapNotNull { key ->
            header.optJSONObject(key)?.optJSONArray("thumbnails")?.optJSONObject(
                (header.optJSONObject(key)?.optJSONArray("thumbnails")?.length() ?: 1) - 1
            )?.optString("url")?.takeIf(String::isNotBlank)
        }.firstOrNull()
        val accountLabel = text("email") ?: text("channelHandle") ?: text("handle")
        return YouTubeProfile(name, avatarUrl.orEmpty(), accountLabel)
    }

    private fun parseProfileFromMusicPage(html: String): YouTubeProfile? {
        val initialData = Regex(
            """(?:window\["ytInitialData"\]|var ytInitialData)\s*=\s*(\{.*?\});\s*</script>""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(html)?.groupValues?.get(1)
        if (initialData != null) {
            try {
                findAccountHeader(JSONObject(initialData))?.let(::parseProfileFromAccountHeader)?.let { return it }
            } catch (_: org.json.JSONException) {
            }
        }

        val name = readMusicPageConfig(html, "ACCOUNT_NAME") ?: return null
        val avatarUrl = readMusicPageConfig(html, "ACCOUNT_PHOTO_URL").orEmpty()
            .replace("\\/", "/").replace("\\u0026", "&")
        return YouTubeProfile(name, avatarUrl, readMusicPageConfig(html, "ACCOUNT_EMAIL"))
    }

    companion object {
        const val MUSIC_ORIGIN = "https://music.youtube.com"
        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
        const val FALLBACK_WEB_REMIX_VERSION = "1.20250101.01.00"
        private const val PO_TOKEN_PLAY_BUDGET_MS = 3_000L
        private const val MAX_PLAYER_RESPONSE_BYTES = 16L * 1024L * 1024L
        private const val IOS_INNERTUBE_KEY = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc"
        private const val ANDROID_INNERTUBE_KEY = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"
        val YOUTUBE_VIDEO_ID_REGEX = Regex("""[A-Za-z0-9_-]{11}""")
    }
}
