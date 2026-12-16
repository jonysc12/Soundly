package com.soundly.player.lyrics

import com.soundly.cloud.deriveSharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fontanería compartida de los proveedores de letras.
 *
 * Todos compiten entre sí (ver [LyricsProviders]), así que un proveedor que se
 * cuelga retrasa toda la búsqueda. [LYRICS_TIMEOUT_SECONDS] es a propósito mucho
 * más corto que los timeouts orientados a streaming de Soundly: una letra que
 * llega tras el segundo estribillo no le sirve a nadie.
 */
private const val LYRICS_TIMEOUT_SECONDS = 6L

internal const val LYRICS_AGENT = "Soundly"

private val client: OkHttpClient by lazy {
    deriveSharedHttpClient {
        callTimeout(LYRICS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        connectTimeout(3, TimeUnit.SECONDS)
        followRedirects(true)
    }
}

// Las rutas autenticadas de PaxSenix a menudo tienen que consultar un catálogo
// upstream antes de responder; se les da más margen para no descartar peticiones
// válidas mientras su backend resuelve el track.
private val authenticatedClient: OkHttpClient by lazy {
    deriveSharedHttpClient {
        callTimeout(15, TimeUnit.SECONDS)
        connectTimeout(10, TimeUnit.SECONDS)
        followRedirects(true)
    }
}

/** Cuerpo de un GET exitoso, o null ante cualquier fallo. */
internal fun lyricsGet(url: String): String? = runCatching {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }
}.getOrNull()

/** Cuerpo de un GET autenticado, sin cabeceras de navegador específicas. */
internal fun lyricsGetBearer(url: String, bearer: String): String? = runCatching {
    if (bearer.isBlank()) return null
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json, text/plain, */*")
        .header("Authorization", "Bearer $bearer")
        .build()
    authenticatedClient.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }
}.getOrNull()

/**
 * [lyricsGet] con un bearer y las cabeceras que envía el reproductor web de
 * Apple: `amp-api.music.apple.com` responde con 403 a un token sin `Origin`.
 */
internal fun lyricsGetAuthorized(url: String, bearer: String): String? = runCatching {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $bearer")
        .header("Origin", "https://music.apple.com")
        .header("Referer", "https://music.apple.com/")
        .build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }
}.getOrNull()

/** GET con cabeceras de navegador (usado por Musixmatch y Genius). */
internal fun lyricsGetBrowser(url: String, accept: String, cookie: String? = null): String? = runCatching {
    val request = Request.Builder().url(url)
        .header("User-Agent", BROWSER_AGENT)
        .header(
            "Accept-Language",
            "en-US,en;q=0.9",
        )
        .header("Accept", accept)
        .apply { if (cookie != null) header("Cookie", cookie) }
        .build()
    client.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body?.string() else null
    }
}.getOrNull()

/**
 * Caché compartido con TTL (1 hora) para el JWT público web de Apple Music,
 * reutilizado entre [PaxSenix] y `LyricsRepository` evitando raspados redundantes.
 */
internal object AppleMusicTokenCache {
    private const val TTL_MS = 3_600_000L
    private val mutex = Mutex()
    @Volatile
    private var cachedRawJwt: String? = null
    @Volatile
    private var expiresAtMs: Long = 0L

    private val PRIVILEGED_JWT = Regex(
        """(eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IldlYlBsYXlLaWQifQ\.[A-Za-z0-9\-_]+\.[A-Za-z0-9\-_]+)"""
    )
    private val QUOTED_JWT = Regex(""""(eyJ[A-Za-z0-9\-_]+\.eyJ[A-Za-z0-9\-_]+\.[A-Za-z0-9\-_]+)"""")
    private val BARE_JWT = Regex("""(?=eyJh)(eyJ[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+)""")
    private val GENERIC_JWT = Regex("""eyJ[a-zA-Z0-9\-_]+\.eyJ[a-zA-Z0-9\-_]+\.[a-zA-Z0-9\-_]+""")

    private val SCRIPT_PATTERNS = listOf(
        Regex("""src=["'](/assets/index[~-][^"']+\.js)["']"""),
        Regex("""src=["'](/assets/index-legacy[~-][^"']+\.js)["']"""),
        Regex("""src=["'](/assets/[^"']*index[^"']*\.js)["']"""),
        Regex("""["'](/assets/index[~-][a-z0-9]+\.js)["']"""),
        Regex("""(/assets/index~[a-f0-9]+\.js)"""),
        Regex("""(/assets/index-legacy~[a-f0-9]+\.js)"""),
    )

    suspend fun getRawJwt(): String? {
        val now = System.currentTimeMillis()
        cachedRawJwt?.takeIf { now < expiresAtMs }?.let { return it }

        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val lockedNow = System.currentTimeMillis()
                cachedRawJwt?.takeIf { lockedNow < expiresAtMs }?.let { return@withLock it }
                val fresh = scrapeAppleJwt()?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotBlank() }
                if (fresh != null) {
                    cachedRawJwt = fresh
                    expiresAtMs = System.currentTimeMillis() + TTL_MS
                }
                fresh
            }
        }
    }

    suspend fun getBearerToken(): String? = getRawJwt()?.let { "Bearer $it" }

    internal fun seedTokenForTest(rawJwt: String?, ttlMs: Long = TTL_MS) {
        cachedRawJwt = rawJwt?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotBlank() }
        expiresAtMs = if (cachedRawJwt != null) System.currentTimeMillis() + ttlMs else 0L
    }

    internal fun clearCacheForTest() {
        cachedRawJwt = null
        expiresAtMs = 0L
    }

    private fun scrapeAppleJwt(): String? {
        val homeUrls = listOf(
            "https://music.apple.com/us/browse",
            "https://music.apple.com/us/new",
            "https://music.apple.com",
            "https://beta.music.apple.com",
        )
        var html: String? = null
        var baseUrl = "https://music.apple.com"
        for (url in homeUrls) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            val body = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull()
            if (!body.isNullOrBlank()) {
                html = body
                baseUrl = when {
                    url.startsWith("https://beta.music.apple.com") -> "https://beta.music.apple.com"
                    else -> "https://music.apple.com"
                }
                break
            }
        }
        if (html.isNullOrBlank()) return null

        extractJwt(html)?.let { return it }

        val scriptPaths = linkedSetOf<String>()
        for (pattern in SCRIPT_PATTERNS) {
            pattern.findAll(html).forEach { match ->
                val path = match.groupValues.getOrNull(1) ?: match.value
                if (path.startsWith("/assets/")) scriptPaths.add(path)
            }
        }
        Regex("""<script[^>]+type=["']module["'][^>]+src=["']([^"']+)["']""")
            .findAll(html)
            .forEach { scriptPaths.add(it.groupValues[1]) }

        for (scriptPath in scriptPaths) {
            val fullUrl = if (scriptPath.startsWith("http")) scriptPath else "$baseUrl$scriptPath"
            val req = Request.Builder()
                .url(fullUrl)
                .header("User-Agent", BROWSER_AGENT)
                .header("Accept", "*/*")
                .header("Referer", "$baseUrl/")
                .build()
            val js = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull() ?: continue
            extractJwt(js)?.let { return it }
        }
        return null
    }

    internal fun extractJwt(content: String): String? {
        PRIVILEGED_JWT.find(content)?.groupValues?.get(1)?.let { return it }
        QUOTED_JWT.find(content)?.groupValues?.get(1)?.let { token ->
            if (token.length > 200) return token
        }
        BARE_JWT.findAll(content)
            .map { it.groupValues[1] }
            .filter { it.length > 300 }
            .maxByOrNull { it.length }
            ?.let { return it }
        return GENERIC_JWT.findAll(content)
            .map { it.value }
            .filter { it.length > 300 }
            .maxByOrNull { it.length }
    }
}

internal const val BROWSER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
