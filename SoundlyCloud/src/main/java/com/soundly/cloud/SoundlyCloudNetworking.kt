package com.soundly.cloud

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NPRequest
import org.schabi.newpipe.extractor.downloader.Response as NPResponse
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

class NewPipeDownloader(
    private val filterMusicSearch: (String) -> String = { it },
) : Downloader() {

    private data class SessionSnapshot(
        val youtubeCookies: String?,
        val visitorData: String?,
        val visitorDataIsSessionBound: Boolean,
        val innerTubeApiKey: String?,
        val identityToken: String?,
        val delegatedSessionId: String?,
        val dataSyncId: String?,
        val authUser: String,
        val clientVersion: String,
        val fullContext: org.json.JSONObject?,
        val sessionLoggedIn: Boolean,
    )

    private val sessionLock = Any()
    private var youtubeCookies: String? = null
    private var visitorData: String? = null
    private var visitorDataIsSessionBound: Boolean = false
    private var innerTubeApiKey: String? = null
    private var identityToken: String? = null
    private var delegatedSessionId: String? = null
    private var dataSyncId: String? = null
    private var authUser: String? = "0"
    private var clientVersion: String = "1.20250101.01.00"
    private var fullContext: org.json.JSONObject? = null
    private var sessionLoggedIn: Boolean = false

    private fun snapshotSession(): SessionSnapshot = synchronized(sessionLock) {
        SessionSnapshot(
            youtubeCookies = youtubeCookies,
            visitorData = visitorData,
            visitorDataIsSessionBound = visitorDataIsSessionBound,
            innerTubeApiKey = innerTubeApiKey,
            identityToken = identityToken,
            delegatedSessionId = delegatedSessionId,
            dataSyncId = dataSyncId,
            authUser = authUser?.takeIf { it.isNotBlank() } ?: "0",
            clientVersion = clientVersion,
            fullContext = fullContext,
            sessionLoggedIn = sessionLoggedIn,
        )
    }

    fun setCookies(cookies: String?) {
        synchronized(sessionLock) {
            val normalized = cookies?.takeIf { it.isNotBlank() }
            if (this.youtubeCookies != normalized) {
                // Igual que BitChord (Innertube.cookie): al cambiar/cerrar sesión se
                // descartan el alcance de cuenta y el visitorData de la sesión anterior
                // para evitar 401 o acreditar escuchas a otro perfil.
                this.visitorData = null
                this.visitorDataIsSessionBound = false
                this.identityToken = null
                this.delegatedSessionId = null
                this.dataSyncId = null
                this.authUser = "0"
                this.fullContext = null
                this.sessionLoggedIn = false
            }
            this.youtubeCookies = normalized
        }
    }

    fun getCookies(): String? = synchronized(sessionLock) { youtubeCookies }

    fun setVisitorData(data: String?) {
        synchronized(sessionLock) {
            val clean = data?.takeIf { it.isNotBlank() }
            if (clean == null) {
                this.visitorData = null
                this.visitorDataIsSessionBound = false
            } else if (!this.visitorDataIsSessionBound) {
                this.visitorData = clean
            }
        }
    }

    fun setSessionBoundVisitorData(data: String?) {
        val clean = data?.takeIf { it.isNotBlank() } ?: return
        synchronized(sessionLock) {
            this.visitorData = clean
            this.visitorDataIsSessionBound = true
        }
    }

    fun getVisitorData(): String? = synchronized(sessionLock) { visitorData }
    fun getApiKey(): String? = synchronized(sessionLock) { innerTubeApiKey }
    fun getIdentityToken(): String? = synchronized(sessionLock) { identityToken }
    /** Brand channel pageId (`DELEGATED_SESSION_ID`), enviado como `X-Goog-PageId`. */
    fun getDelegatedId(): String? = synchronized(sessionLock) { delegatedSessionId?.takeIf { it.isNotBlank() } }
    /** Cuenta activa para `context.user.onBehalfOfUser` (`pageId ?: normalizeDataSyncId(DATASYNC_ID)`). */
    fun getDataSyncId(): String? = synchronized(sessionLock) {
        delegatedSessionId?.takeIf { it.isNotBlank() } ?: dataSyncId?.takeIf { it.isNotBlank() }
    }
    fun getClientVersion(): String = synchronized(sessionLock) { clientVersion }
    fun getAuthUser(): String = synchronized(sessionLock) { authUser?.takeIf { it.isNotBlank() } ?: "0" }
    fun isSessionLoggedIn(): Boolean = synchronized(sessionLock) { sessionLoggedIn }

    fun setInnerTubeConfig(
        apiKey: String?,
        idToken: String?,
        version: String?,
        context: org.json.JSONObject? = null,
        delegatedId: String? = null,
        authUser: String? = null,
        dataSyncId: String? = null,
        loggedIn: Boolean? = null,
    ) {
        val logSummary: String
        synchronized(sessionLock) {
            if (!apiKey.isNullOrEmpty()) this.innerTubeApiKey = apiKey
            if (!version.isNullOrEmpty()) this.clientVersion = version
            if (context != null) this.fullContext = context
            if (loggedIn == false) {
                // Igual que BitChord: un shell sin sesión no debe aportar DATASYNC_ID ni
                // delegatedId; enviar un onBehalfOfUser sin sesión provoca 401.
                this.sessionLoggedIn = false
                this.identityToken = null
                this.delegatedSessionId = null
                this.dataSyncId = null
                this.authUser = "0"
            } else {
                if (loggedIn == true) this.sessionLoggedIn = true
                if (!idToken.isNullOrEmpty()) this.identityToken = idToken
                this.delegatedSessionId = delegatedId?.takeIf { it.isNotBlank() } ?: this.delegatedSessionId
                val normalizedSync = normalizeDataSyncId(dataSyncId)
                this.dataSyncId = delegatedId?.takeIf { it.isNotBlank() } ?: normalizedSync ?: this.dataSyncId
                if (!authUser.isNullOrEmpty()) this.authUser = authUser
            }
            logSummary = "LoggedIn=$sessionLoggedIn, HasToken=${!identityToken.isNullOrEmpty()}, " +
                "PageId=${delegatedSessionId ?: "none"}, HasDataSync=${!this.dataSyncId.isNullOrEmpty()}, " +
                "AuthUser=${this.authUser}, ClientVersion=$clientVersion"
        }
        android.util.Log.d("NewPipeDownloader", "Configuración InnerTube actualizada. $logSummary")
    }

    fun getFullContext(): org.json.JSONObject? = synchronized(sessionLock) { fullContext }

    internal fun generateSapisidHash(cookies: String?, origin: String): String? {
        if (cookies.isNullOrBlank()) return null

        // Igual que BitChord (Innertube.sapisidFrom): parseo exacto por nombre de cookie
        // probando SAPISID primero, luego __Secure-3PAPISID y __Secure-1PAPISID.
        val jar = cookies.split(';')
            .mapNotNull { entry ->
                val name = entry.substringBefore('=').trim()
                val value = entry.substringAfter('=', "").trim()
                if (name.isEmpty() || value.isEmpty()) null else name to value
            }
            .toMap()
        val sapisid = SAPISID_COOKIE_NAMES.firstNotNullOfOrNull { jar[it] } ?: return null

        return try {
            val timestamp = System.currentTimeMillis() / 1000
            val payload = "$timestamp $sapisid $origin"
            val digest = MessageDigest.getInstance("SHA-1")
            val hashBytes = digest.digest(payload.toByteArray())
            val hexHash = hashBytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
            "SAPISIDHASH ${timestamp}_$hexHash"
        } catch (e: Exception) {
            null
        }
    }

    suspend fun fetchVisitorData() {
        val session = snapshotSession()
        if (session.visitorData != null) return
        try {
            val locale = Locale.getDefault()
            val hl = locale.language.takeIf { it.isNotBlank() } ?: "en"
            val gl = locale.country.takeIf { it.isNotBlank() } ?: "US"
            // Usar una petición válida para obtener el Visitor ID
            val contextObj = org.json.JSONObject().apply {
                put("client", org.json.JSONObject().apply {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", "1.20241113.01.00")
                    put("hl", hl)
                    put("gl", gl)
                })
                put("user", org.json.JSONObject().apply {
                    put("lockedSafetyMode", false)
                    put("enableSafetyMode", false)
                })
            }
            val body = org.json.JSONObject().apply {
                put("browseId", "FEmusic_home")
                put("context", contextObj)
            }.toString()

            val request = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false")
                .method("POST", body.toRequestBody(null))
                .header("Content-Type", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", "1.20241021.01.00")
                .apply { session.youtubeCookies?.let { header("Cookie", it) } }
                .build()

            client.newCall(request).execute().use { response ->
                val fetched = response.header("X-Goog-Visitor-Id") ?: response.header("x-goog-visitor-id")
                    ?: run {
                        val respBody = readBoundedResponseBody(response, MAX_RESPONSE_BODY_BYTES)
                        Regex("\"visitorData\"\\s*:\\s*\"([^\"]+)\"").find(respBody)?.groupValues?.get(1)
                    }
                if (!fetched.isNullOrBlank()) {
                    synchronized(sessionLock) {
                        if (!visitorDataIsSessionBound && youtubeCookies == session.youtubeCookies) {
                            visitorData = fetched
                        }
                    }
                }

                android.util.Log.d("NewPipeDownloader", "Visitor ID obtenido (presente=${!getVisitorData().isNullOrBlank()})")
            }
        } catch (e: Exception) {
            android.util.Log.e("NewPipeDownloader", "Fallo al obtener Visitor ID inicial: ${e.message}")
        }
    }

    private val client = sharedHttpClient

    override fun execute(request: NPRequest): NPResponse = execute(request, allowNext = false)

    /**
     * [allowNext] deja pasar la petición real a [NEXT_ENDPOINT]. Solo lo pide la radio de una canción,
     * que sí usa esa respuesta; en la extracción del audio sigue atajándose.
     */
    internal fun execute(request: NPRequest, allowNext: Boolean): NPResponse {
        val url = request.url()
        val parsedUrl: HttpUrl = url.toHttpUrl()
        val isHttps = parsedUrl.isHttps
        val host = parsedUrl.host
        val isYouTube = isHttps && isAllowedYouTubeHost(host)
        val isGoogleVideo = isHttps && isAllowedGoogleVideoHost(host)
        val isInnerTube = isYouTube && parsedUrl.encodedPath.startsWith("/youtubei/v1/")
        val isNextEndpoint = isYouTube && parsedUrl.encodedPath.startsWith(NEXT_ENDPOINT)

        // Atajo para el endpoint de "relacionados" de InnerTube. NewPipe lo consulta durante la
        // extracción aunque el audio salga del `/player`, y este endpoint es el más lento de todos:
        // medido hasta ~7 s, que se sumaban íntegros al arranque de la primera canción. Su contenido
        // (videos sugeridos) no lo usa la app, así que se responde en el acto con un JSON vacío pero
        // con la misma forma que el real, y NewPipe sigue su parseo sin excepción.
        if (isNextEndpoint && !allowNext) {
            return NPResponse(
                200, "OK",
                emptyMap<String, List<String>>(),
                EMPTY_NEXT_RESPONSE,
                url
            )
        }

        val session = snapshotSession()
        val hasReqHeader = { name: String ->
            request.headers()?.any { it.key.equals(name, ignoreCase = true) } ?: false
        }

        val okRequest = Request.Builder()
            .url(parsedUrl)
            .method(request.httpMethod(), getRequestBody(request))
            .apply {
                val defaultUA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"
                header("User-Agent", defaultUA)

                if (isYouTube || isGoogleVideo) {
                    session.youtubeCookies?.let { cookies ->
                        if (isYouTube) {
                            header("Cookie", cookies)
                            if (!hasReqHeader("X-Goog-AuthUser")) {
                                header("X-Goog-AuthUser", session.authUser)
                            }
                        }
                    }

                    if (isYouTube) {
                        session.visitorData?.let { vData ->
                            if (!hasReqHeader("X-Goog-Visitor-Id")) {
                                header("X-Goog-Visitor-Id", vData)
                            }
                        }
                    }
                }

                if (isYouTube) {
                    val normalizedHost = host.lowercase(Locale.ROOT)
                    val isMusicOrigin = normalizedHost == "music.youtube.com"
                    val requestOrigin = "https://$normalizedHost"

                    if (isInnerTube) {
                        if (!hasReqHeader("X-Goog-Api-Key")) {
                            session.innerTubeApiKey?.takeIf { it.isNotEmpty() }?.let { header("X-Goog-Api-Key", it) }
                        }
                        if (!hasReqHeader("X-YouTube-Identity-Token")) {
                            session.identityToken?.takeIf { it.isNotEmpty() }?.let { header("X-YouTube-Identity-Token", it) }
                        }
                        session.delegatedSessionId?.takeIf { it.isNotEmpty() }?.let { pageId ->
                            if (!hasReqHeader("X-Goog-PageId")) header("X-Goog-PageId", pageId)
                            if (!hasReqHeader("X-YouTube-Delegated-Session-Id")) header("X-YouTube-Delegated-Session-Id", pageId)
                        }
                        if (!hasReqHeader("X-YouTube-Client-Name")) {
                            header("X-YouTube-Client-Name", "67")
                            header("X-YouTube-Client-Version", session.clientVersion)
                        }

                        if (isMusicOrigin) {
                            header("X-YouTube-Page-Label", "music")
                        }
                        header("X-Origin", requestOrigin)
                        header("Origin", requestOrigin)
                        header("Referer", "$requestOrigin/")

                        if (!hasReqHeader("Authorization")) {
                            generateSapisidHash(session.youtubeCookies, requestOrigin)?.let {
                                header("Authorization", it)
                            }
                        }
                    } else if (isMusicOrigin) {
                        header("Referer", "$requestOrigin/")
                        if (!hasReqHeader("Authorization")) {
                            generateSapisidHash(session.youtubeCookies, requestOrigin)?.let {
                                header("Authorization", it)
                            }
                        }
                    } else {
                        header("Referer", "$requestOrigin/")
                    }
                }

                request.headers()?.forEach { (key, values) ->
                    values.forEach { valStr ->
                        header(key, valStr)
                    }
                }
            }
            .build()

        return try {
            client.newCall(okRequest).execute().use { response ->
                val body = readBoundedResponseBody(response, MAX_RESPONSE_BODY_BYTES)

                // Extraer Visitor Data si viene en los headers (sin pisar un visitorData ligado a sesión).
                val newVisitorData = response.header("X-Goog-Visitor-Id") ?: response.header("x-goog-visitor-id")
                if (!newVisitorData.isNullOrBlank()) {
                    synchronized(sessionLock) {
                        if (!visitorDataIsSessionBound &&
                            youtubeCookies == session.youtubeCookies &&
                            newVisitorData != visitorData
                        ) {
                            visitorData = newVisitorData
                        }
                    }
                }

                NPResponse(
                    response.code, response.message, response.headers.toMultimap(),
                    if (response.isSuccessful &&
                        okRequest.url.host.equals("music.youtube.com", ignoreCase = true) &&
                        okRequest.url.encodedPath == "/youtubei/v1/search"
                    ) {
                        filterMusicSearch(body)
                    } else body,
                    response.request.url.toString(),
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("NewPipeDownloader", "Error en petición: $url", e)
            throw e
        }
    }

    private fun getRequestBody(request: NPRequest) = when {
        request.dataToSend() != null && request.dataToSend()!!.isNotEmpty() -> request.dataToSend()!!.toRequestBody(null)
        request.httpMethod() == "POST" -> "".toRequestBody(null)
        else -> null
    }

    internal companion object {
        val SAPISID_COOKIE_NAMES = listOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")
        private const val MAX_RESPONSE_BODY_BYTES = 16L * 1024L * 1024L

        internal fun isAllowedYouTubeHost(host: String): Boolean {
            val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
            return normalized == "youtube.com" || normalized.endsWith(".youtube.com")
        }

        internal fun isAllowedGoogleVideoHost(host: String): Boolean {
            val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
            return normalized == "googlevideo.com" || normalized.endsWith(".googlevideo.com")
        }

        /**
         * Normaliza `DATASYNC_ID` tal como hace BitChord (`normalizeDataSyncId`):
         * YouTube entrega `accountId||channelId`; la segunda mitad es la identidad
         * activa (en cuentas simples puede venir vacía y se usa la primera).
         */
        fun normalizeDataSyncId(raw: String?): String? {
            val value = raw?.takeIf { it.isNotBlank() } ?: return null
            if (!value.contains("||")) return value
            return value.substringAfter("||").takeIf { it.isNotBlank() }
                ?: value.substringBefore("||").takeIf { it.isNotBlank() }
        }

        /** Endpoint de "relacionados" de InnerTube: lento y prescindible durante la extracción. */
        const val NEXT_ENDPOINT = "/youtubei/v1/next"

        /**
         * Respuesta que se devuelve para [NEXT_ENDPOINT]. Conserva las claves que NewPipe toca
         * (`responseContext`, `contents`, `currentVideoEndpoint`, `trackingParams`) para que su
         * parseo no falle por un campo ausente.
         */
        const val EMPTY_NEXT_RESPONSE =
            """{"responseContext":{},"contents":{},"currentVideoEndpoint":{},"trackingParams":""}"""
    }
}

internal fun readBoundedResponseBody(response: Response, maxBytes: Long): String {
    val body = response.body ?: return ""
    val declaredLength = body.contentLength()
    if (declaredLength > maxBytes) {
        throw IOException("Response body too large ($declaredLength bytes > $maxBytes)")
    }
    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
    return body.byteStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val out = ByteArrayOutputStream()
        var totalRead = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            totalRead += count
            if (totalRead > maxBytes) {
                throw IOException("Response body exceeded limit of $maxBytes bytes")
            }
            out.write(buffer, 0, count)
        }
        String(out.toByteArray(), charset)
    }
}

val sharedHttpClient: OkHttpClient = OkHttpClient.Builder()
    // Timeouts acotados: un endpoint/proxy muerto no debe colgar un socket durante 15-60s.
    // Con resolución de streams en paralelo, timeouts largos saturan el Dispatcher y calientan el CPU.
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .writeTimeout(10, TimeUnit.SECONDS)
    .callTimeout(12, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .connectionPool(okhttp3.ConnectionPool(32, 5, TimeUnit.MINUTES))
    .dispatcher(okhttp3.Dispatcher().apply {
        // Límite de concurrencia real: antes 200/100 permitía miles de sockets en vuelo.
        maxRequests = 32
        maxRequestsPerHost = 8
    })
    .addNetworkInterceptor { chain ->
        val req = chain.request()
        val host = req.url.host.lowercase(Locale.ROOT)
        val isGoogleOwned = host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "google.com" || host.endsWith(".google.com") ||
            host == "googleapis.com" || host.endsWith(".googleapis.com")
        val sanitizedReq = if (!isGoogleOwned) {
            val hasSensitive = listOf(
                "Cookie",
                "X-Goog-Api-Key",
                "X-Goog-AuthUser",
                "X-Goog-PageId",
                "X-Goog-Visitor-Id",
                "X-YouTube-Identity-Token",
                "X-YouTube-Delegated-Session-Id",
                "X-YouTube-Page-Label",
            ).any { req.header(it) != null }
            if (hasSensitive) {
                req.newBuilder()
                    .removeHeader("Cookie")
                    .removeHeader("X-Goog-Api-Key")
                    .removeHeader("X-Goog-AuthUser")
                    .removeHeader("X-Goog-PageId")
                    .removeHeader("X-Goog-Visitor-Id")
                    .removeHeader("X-YouTube-Identity-Token")
                    .removeHeader("X-YouTube-Delegated-Session-Id")
                    .removeHeader("X-YouTube-Page-Label")
                    .build()
            } else {
                req
            }
        } else {
            req
        }
        chain.proceed(sanitizedReq)
    }
    .build()

/**
 * Crea un cliente OkHttp derivado del `ConnectionPool` y `Dispatcher` únicos de [sharedHttpClient]
 * para compartir sockets HTTP/2 y límites de concurrencia entre `:SoundlyCloud` y `:app`.
 */
fun deriveSharedHttpClient(configure: OkHttpClient.Builder.() -> Unit = {}): OkHttpClient =
    sharedHttpClient.newBuilder().apply(configure).build()
