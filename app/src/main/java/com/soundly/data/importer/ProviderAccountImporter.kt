package com.soundly.data.importer

import android.util.Base64
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.network.HttpTransport
import com.soundly.data.network.HttpTransport.awaitTextResponse
import com.soundly.data.spotify.SpotifyImportTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

internal const val WEB_PLAYER_QUERY_HEADER = "soundly-web-player-query"

class AccountImportException(message: String, val signedOut: Boolean = false) : Exception(message)

class AccountRetryLater(val seconds: Long) : Exception()

internal data class CapturedWebQuery(
    val name: String,
    val hash: String,
    val variables: JSONObject,
    val url: String,
    val post: Boolean,
    val guessed: Boolean = false,
    val seenAtMs: Long = System.currentTimeMillis(),
)

/** Credenciales y consultas capturadas mientras el usuario inicia sesión en el WebView del proveedor. */
class CapturedAccountCredentials {
    private val bearers = LinkedHashMap<String, String>()
    private val bearerSeenAt = HashMap<String, Long>()
    private val tried = HashSet<String>()
    private val sessionHeaders = HashMap<String, String>()
    private val queries = LinkedHashMap<String, CapturedWebQuery>()

    @Volatile
    var appleUserToken: String? = null
        private set

    fun addHeader(name: String, value: String, url: String) {
        val trimmed = value.trim()
        when (name.trim().lowercase()) {
            "authorization" -> {
                if (!trimmed.startsWith("Bearer ", ignoreCase = true)) return
                val token = trimmed.substring(7).trim()
                if (token.length < 20) return
                synchronized(this) {
                    bearers.remove(token)
                    bearers[token] = hostOf(url)
                    bearerSeenAt.getOrPut(token) { System.currentTimeMillis() }
                    while (bearers.size > 24) {
                        val oldest = bearers.keys.first()
                        bearers.remove(oldest)
                        bearerSeenAt.remove(oldest)
                    }
                }
            }
            "media-user-token" -> if (trimmed.length >= 20) appleUserToken = trimmed
            "client-token", "app-platform", "spotify-app-version" -> {
                if (trimmed.isNotEmpty()) synchronized(this) { sessionHeaders[name.trim().lowercase()] = trimmed }
            }
            WEB_PLAYER_QUERY_HEADER -> parseQuery(trimmed)?.let { q ->
                synchronized(this) {
                    val known = queries[q.name]
                    if (known == null || (known.guessed && !q.guessed)) queries[q.name] = q
                }
            }
        }
    }

    internal fun sessionHeaders(): Map<String, String> = synchronized(this) { HashMap(sessionHeaders) }

    internal fun queries(): List<CapturedWebQuery> = synchronized(this) { queries.values.toList() }

    fun untriedBearers(hostSuffix: String): List<String> = synchronized(this) {
        bearers.entries
            .filter { (tok, host) -> tok !in tried && (host.isEmpty() || host.endsWith(hostSuffix)) }
            .map { it.key }
            .asReversed()
    }

    fun newestBearer(hostSuffix: String): String? = synchronized(this) {
        bearers.entries.lastOrNull { (_, host) -> host.isEmpty() || host.endsWith(hostSuffix) }?.key
    }

    fun bearers(hostSuffix: String): List<String> = synchronized(this) {
        bearers.entries
            .filter { (_, host) -> host.isEmpty() || host.endsWith(hostSuffix) }
            .map { it.key }
            .asReversed()
    }

    fun bearerAgeMs(token: String): Long = synchronized(this) {
        bearerSeenAt[token]?.let { System.currentTimeMillis() - it } ?: 0L
    }

    fun isTried(key: String): Boolean = synchronized(this) { key in tried }

    fun markTried(key: String) = synchronized(this) { tried += key }

    fun clear() {
        synchronized(this) {
            bearers.clear()
            bearerSeenAt.clear()
            tried.clear()
            sessionHeaders.clear()
            queries.clear()
        }
        appleUserToken = null
    }

    private fun parseQuery(raw: String): CapturedWebQuery? = runCatching {
        val obj = JSONObject(raw)
        val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
        val hash = obj.optString("hash").takeIf { it.isNotBlank() } ?: return null
        val url = obj.optString("url").takeIf { it.isAllowedSpotifyQueryUrl() } ?: return null
        CapturedWebQuery(
            name = name,
            hash = hash,
            variables = obj.optJSONObject("variables") ?: JSONObject(),
            url = url,
            post = obj.optBoolean("post", false),
            guessed = obj.optBoolean("guessed", false),
        )
    }.getOrNull()

    private fun String.isAllowedSpotifyQueryUrl(): Boolean {
        val parsed = runCatching { URI(this) }.getOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        val host = parsed.host?.lowercase() ?: return false
        return host == "api-partner.spotify.com" || host == "spotify.com" || host.endsWith(".spotify.com")
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.lowercase().orEmpty()
}

interface RemoteAccountLibrary {
    val accountName: String?
    suspend fun playlists(): List<RemotePlaylistSummary>
    suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload
}

private object AccountHttpClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client: OkHttpClient by lazy {
        HttpTransport.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    data class HttpResult(val code: Int, val body: String, val retryAfterSec: Long?)

    suspend fun get(url: String, headers: Map<String, String>, service: String): HttpResult =
        withContext(Dispatchers.IO) {
            try {
                val builder = Request.Builder().url(url)
                headers.forEach { (k, v) -> builder.header(k, v) }
                val resp = client.awaitTextResponse(builder.build())
                HttpResult(
                    code = resp.code,
                    body = resp.body,
                    retryAfterSec = resp.retryAfterSec,
                )
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                throw AccountImportException("No se pudo conectar con $service. Revisa tu conexión.")
            }
        }

    suspend fun post(url: String, headers: Map<String, String>, body: String, service: String): HttpResult =
        withContext(Dispatchers.IO) {
            try {
                val builder = Request.Builder()
                    .url(url)
                    .post(body.toRequestBody(jsonMediaType))
                headers.forEach { (k, v) -> builder.header(k, v) }
                val resp = client.awaitTextResponse(builder.build())
                HttpResult(
                    code = resp.code,
                    body = resp.body,
                    retryAfterSec = resp.retryAfterSec,
                )
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                throw AccountImportException("No se pudo conectar con $service. Revisa tu conexión.")
            }
        }

    fun parseObject(body: String): JSONObject? = runCatching { JSONObject(body) }.getOrNull()

    suspend fun getJson(
        url: String,
        headers: Map<String, String>,
        service: String,
        notFoundAsNull: Boolean = false,
    ): JSONObject? {
        repeat(5) { attempt ->
            val res = get(url, headers, service)
            when {
                res.code in 200..299 ->
                    return parseObject(res.body) ?: throw AccountImportException("$service devolvió un formato inesperado.")
                res.code == 429 || res.code == 502 || res.code == 503 -> {
                    val waitSec = (res.retryAfterSec ?: (2L shl attempt)).coerceIn(1, 25)
                    delay(waitSec * 1000L)
                }
                res.code == 401 ->
                    throw AccountImportException("$service cerró tu sesión. Inicia sesión de nuevo.", signedOut = true)
                res.code == 404 && notFoundAsNull -> return null
                res.code == 403 ->
                    throw AccountImportException("$service no permitió acceder a esta lista (403).")
                else -> throw AccountImportException("$service respondió con error (${res.code}).")
            }
        }
        throw AccountImportException("$service está saturado en este momento. Inténtalo en un minuto.")
    }
}

// ============================================================================
// 1. Spotify Account (Web Player Pathfinder GraphQL + Web API fallback)
// ============================================================================

private object SpotifyAccountConnector {
    private const val API = "https://api.spotify.com/v1"
    private const val SERVICE = "Spotify"
    private const val LIKED_ID = "spotify:liked"
    private const val WEB_API_AFTER_MS = 22_000L
    private val LIBRARY_QUERY = Regex("""^libraryV(\d+)$""")

    suspend fun connect(credentials: CapturedAccountCredentials): RemoteAccountLibrary? {
        connectWebPlayer(credentials)?.let { return it }
        val newest = credentials.newestBearer("spotify.com") ?: return null
        val waited = credentials.bearerAgeMs(newest)
        if (waited < WEB_API_AFTER_MS) {
            throw AccountRetryLater(((WEB_API_AFTER_MS - waited) / 1000L).coerceIn(2, 8))
        }
        for (token in credentials.untriedBearers("spotify.com")) {
            val res = AccountHttpClient.get("$API/me", mapOf("Authorization" to "Bearer $token"), SERVICE)
            when (res.code) {
                200 -> {
                    val me = AccountHttpClient.parseObject(res.body)
                    if (me?.optString("id").isNullOrBlank()) {
                        credentials.markTried(token)
                        continue
                    }
                    return SpotifyWebApiLibrary(
                        token = token,
                        accountName = me?.optString("display_name")?.takeIf { it.isNotBlank() } ?: me?.optString("id"),
                    )
                }
                429 -> throw AccountRetryLater(res.retryAfterSec?.coerceIn(2, 25) ?: 5)
                else -> credentials.markTried(token)
            }
        }
        return null
    }

    private fun libraryQuery(queries: List<CapturedWebQuery>): CapturedWebQuery? =
        queries.filter { LIBRARY_QUERY.matches(it.name) }
            .maxByOrNull { LIBRARY_QUERY.find(it.name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }

    private fun likedQuery(queries: List<CapturedWebQuery>): CapturedWebQuery? =
        queries.firstOrNull { it.name == "fetchLibraryTracks" }
            ?: queries.firstOrNull { "LibraryTracks" in it.name || "LikedSongs" in it.name }

    private fun playlistQuery(queries: List<CapturedWebQuery>): CapturedWebQuery? =
        queries.firstOrNull { it.name == "fetchPlaylistContents" }
            ?: queries.firstOrNull { it.name == "fetchPlaylist" }
            ?: queries.firstOrNull { it.name.startsWith("fetchPlaylist") && "Metadata" !in it.name }

    private suspend fun connectWebPlayer(credentials: CapturedAccountCredentials): RemoteAccountLibrary? {
        val queries = credentials.queries()
        val library = libraryQuery(queries) ?: return null
        for (token in credentials.bearers("spotify.com")) {
            val key = "web-player|$token"
            if (credentials.isTried(key)) continue
            val client = SpotifyGraphClient(token, credentials.sessionHeaders())
            val firstPage = try {
                client.run(library, libraryVariables(library, offset = 0))
            } catch (e: AccountImportException) {
                if (!e.signedOut) return null
                credentials.markTried(key)
                continue
            }
            if (firstPage.optJSONObject("data")?.optJSONObject("me") == null) {
                credentials.markTried(key)
                continue
            }
            val found = LinkedHashMap<String, RemotePlaylistSummary>()
            val likedBox = IntArray(1) { -1 }
            collectPlaylists(firstPage, null, found, likedBox)
            val liked = likedQuery(queries)
            val playlist = playlistQuery(queries)
            val stillWaiting = liked == null || (found.isNotEmpty() && playlist == null)
            if (stillWaiting && System.currentTimeMillis() - library.seenAtMs < 16_000L) {
                throw AccountRetryLater(2)
            }
            return SpotifyWebPlayerLibrary(
                credentials = credentials,
                client = client,
                fallbackApi = SpotifyWebApiLibrary(token, null),
            )
        }
        return null
    }

    private fun defaultVariables(name: String): JSONObject = when {
        LIBRARY_QUERY.matches(name) -> JSONObject().apply {
            put("order", JSONObject.NULL)
            put("textFilter", "")
            put(
                "features",
                JSONArray(listOf("LIKED_SONGS", "YOUR_EPISODES_V2", "PRERELEASES", "PRERELEASES_V2", "CLIPS", "EVENTS")),
            )
            put("limit", 50)
            put("offset", 0)
            put("flatten", true)
            put("expandedFolders", JSONArray())
            put("folderUri", JSONObject.NULL)
            put("includeFoldersWhenFlattening", true)
        }
        name == "fetchPlaylist" -> JSONObject().apply {
            put("offset", 0)
            put("limit", 100)
            put("enableWatchFeedEntrypoint", false)
        }
        name == "fetchPlaylistContents" -> JSONObject().apply {
            put("offset", 0)
            put("limit", 100)
        }
        else -> JSONObject().apply {
            put("offset", 0)
            put("limit", 50)
        }
    }

    private fun cloneJson(obj: JSONObject): JSONObject = JSONObject(obj.toString())

    private fun libraryVariables(query: CapturedWebQuery, offset: Int): JSONObject {
        val base = cloneJson(if (query.guessed) defaultVariables(query.name) else query.variables)
        val limit = base.optInt("limit", 50).coerceIn(10, 100)
        base.put("offset", offset)
        base.put("limit", limit)
        if (base.has("filters")) base.put("filters", JSONArray())
        if (base.has("textFilter")) base.put("textFilter", "")
        if (base.has("flatten")) base.put("flatten", true)
        if (base.has("expandedFolders")) base.put("expandedFolders", JSONArray())
        if (base.has("folderUri")) base.put("folderUri", JSONObject.NULL)
        return base
    }

    private fun trackVariables(query: CapturedWebQuery, uri: String?, offset: Int): JSONObject {
        val base = cloneJson(if (query.guessed) defaultVariables(query.name) else query.variables)
        val limit = base.optInt("limit", 50).coerceIn(10, 100)
        base.put("offset", offset)
        base.put("limit", limit)
        if (uri != null) base.put("uri", uri)
        return base
    }

    private fun collectPlaylists(
        node: Any?,
        parentUri: String?,
        out: MutableMap<String, RemotePlaylistSummary>,
        likedCount: IntArray,
    ) {
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) collectPlaylists(node.opt(i), null, out, likedCount)
            }
            is JSONObject -> {
                val uri = node.optString("uri").takeIf { it.isNotBlank() } ?: parentUri
                val name = node.optString("name").takeIf { it.isNotBlank() }
                if (uri == "spotify:collection:tracks") {
                    val c = node.optInt("count", -1)
                    if (c >= 0) likedCount[0] = c
                }
                if (uri != null && uri.startsWith("spotify:playlist:") && name != null) {
                    val id = uri.removePrefix("spotify:playlist:")
                    out.getOrPut(id) {
                        val count = (node.optJSONObject("content") ?: node.optJSONObject("tracks"))
                            ?.optInt("totalCount", -1)
                            ?.takeIf { it >= 0 }
                        val owner = node.optJSONObject("ownerV2")?.optJSONObject("data")?.optString("name")
                            ?.takeIf { it.isNotBlank() }
                        val sources = node.optJSONObject("images")
                            ?.optJSONArray("items")
                            ?.optJSONObject(0)
                            ?.optJSONArray("sources")
                        RemotePlaylistSummary(
                            id = id,
                            name = name,
                            trackCount = count,
                            subtitle = owner,
                            coverUrl = largestImage(sources),
                        )
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val childUri = if (k == "data") node.optString("_uri").takeIf { it.isNotBlank() } else null
                    collectPlaylists(node.opt(k), childUri, out, likedCount)
                }
            }
        }
    }

    private fun collectTracks(node: Any?, parentUri: String?, out: MutableList<SpotifyImportTrack>) {
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) collectTracks(node.opt(i), null, out)
            }
            is JSONObject -> {
                val uri = node.optString("uri").takeIf { it.isNotBlank() } ?: parentUri
                val name = node.optString("name").takeIf { it.isNotBlank() }
                val isTrack = node.optString("__typename") == "Track" || uri?.startsWith("spotify:track:") == true
                if (isTrack && name != null) {
                    val artistsArr = node.optJSONObject("artists")?.optJSONArray("items")
                    val artist = buildString {
                        if (artistsArr != null) {
                            for (i in 0 until artistsArr.length()) {
                                val aObj = artistsArr.optJSONObject(i) ?: continue
                                val aName = aObj.optJSONObject("profile")?.optString("name")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: aObj.optString("name").takeIf { it.isNotBlank() }
                                    ?: continue
                                if (isNotEmpty()) append(", ")
                                append(aName)
                            }
                        }
                    }
                    val album = node.optJSONObject("albumOfTrack")?.optString("name")?.takeIf { it.isNotBlank() }
                    val durMs = (node.optJSONObject("trackDuration") ?: node.optJSONObject("duration"))
                        ?.optInt("totalMilliseconds", 0)
                        ?.coerceAtLeast(0) ?: 0
                    out += SpotifyImportTrack(title = name, artist = artist, album = album, durationMs = durMs)
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val childUri = if (k == "data") node.optString("_uri").takeIf { it.isNotBlank() } else null
                    collectTracks(node.opt(k), childUri, out)
                }
            }
        }
    }

    private fun largestImage(sources: JSONArray?): String? {
        if (sources == null) return null
        var best: String? = null
        var bestW = -1
        for (i in 0 until sources.length()) {
            val obj = sources.optJSONObject(i) ?: continue
            val u = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val w = obj.optInt("width", 0)
            if (best == null || w > bestW) {
                best = u
                bestW = w
            }
        }
        return best
    }

    private class SpotifyGraphClient(token: String, sessionHeaders: Map<String, String>) {
        private val headers = sessionHeaders + mapOf(
            "authorization" to "Bearer $token",
            "accept" to "application/json",
            "origin" to "https://open.spotify.com",
            "referer" to "https://open.spotify.com/",
            "user-agent" to DESKTOP_USER_AGENT,
        )

        suspend fun run(query: CapturedWebQuery, variables: JSONObject): JSONObject {
            val extensions = JSONObject().apply {
                put("persistedQuery", JSONObject().apply {
                    put("version", 1)
                    put("sha256Hash", query.hash)
                })
            }
            repeat(5) { attempt ->
                val res = if (query.post) {
                    val payload = JSONObject().apply {
                        put("variables", variables)
                        put("operationName", query.name)
                        put("extensions", extensions)
                    }
                    AccountHttpClient.post(query.url, headers, payload.toString(), SERVICE)
                } else {
                    val url = query.url +
                        "?operationName=" + URLEncoder.encode(query.name, "UTF-8") +
                        "&variables=" + URLEncoder.encode(variables.toString(), "UTF-8") +
                        "&extensions=" + URLEncoder.encode(extensions.toString(), "UTF-8")
                    AccountHttpClient.get(url, headers, SERVICE)
                }
                when {
                    res.code in 200..299 -> {
                        val obj = AccountHttpClient.parseObject(res.body)
                        if (obj?.optJSONObject("data") != null) return obj
                        throw AccountImportException("Spotify devolvió datos incompletos.")
                    }
                    res.code == 429 || res.code == 502 || res.code == 503 -> {
                        val waitSec = (res.retryAfterSec ?: (2L shl attempt)).coerceIn(1, 25)
                        delay(waitSec * 1000L)
                    }
                    res.code == 401 -> throw AccountImportException("Spotify cerró tu sesión. Inicia sesión de nuevo.", signedOut = true)
                    else -> throw AccountImportException("Spotify respondió con error (${res.code}).")
                }
            }
            throw AccountImportException("Spotify está ocupado. Inténtalo en un minuto.")
        }
    }

    private class SpotifyWebApiLibrary(
        token: String,
        override val accountName: String?,
    ) : RemoteAccountLibrary {
        private val headers = mapOf("Authorization" to "Bearer $token", "Accept" to "application/json")

        override suspend fun playlists(): List<RemotePlaylistSummary> {
            val out = mutableListOf<RemotePlaylistSummary>()
            val likedTotal = AccountHttpClient.getJson("$API/me/tracks?limit=1", headers, SERVICE)
                ?.optInt("total", -1)?.takeIf { it >= 0 }
            out += RemotePlaylistSummary(LIKED_ID, "Liked Songs", likedTotal, isLiked = true)

            var next: String? = "$API/me/playlists?limit=50"
            var pages = 0
            while (next != null && pages++ < 200) {
                val page = AccountHttpClient.getJson(next, headers, SERVICE) ?: break
                val items = page.optJSONArray("items") ?: break
                for (i in 0 until items.length()) {
                    val pl = items.optJSONObject(i) ?: continue
                    val id = pl.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val count = (pl.optJSONObject("tracks") ?: pl.optJSONObject("items"))
                        ?.optInt("total", -1)?.takeIf { it >= 0 }
                    out += RemotePlaylistSummary(
                        id = id,
                        name = pl.optString("name").ifBlank { "Untitled playlist" },
                        trackCount = count,
                        subtitle = pl.optJSONObject("owner")?.optString("display_name")?.takeIf { it.isNotBlank() },
                        coverUrl = largestImage(pl.optJSONArray("images")),
                    )
                }
                next = page.optString("next").takeIf { it.startsWith(API) }
            }
            return out
        }

        override suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload {
            val tracks = mutableListOf<SpotifyImportTrack>()
            var next: String? = if (playlist.isLiked) "$API/me/tracks?limit=50" else "$API/playlists/${playlist.id}/tracks?limit=100"
            var triedItems = playlist.isLiked
            var pages = 0
            while (next != null && pages++ < 250) {
                val page = AccountHttpClient.getJson(next, headers, SERVICE, notFoundAsNull = !triedItems)
                if (page == null) {
                    triedItems = true
                    next = "$API/playlists/${playlist.id}/items?limit=100"
                    continue
                }
                triedItems = true
                val items = page.optJSONArray("items") ?: break
                for (i in 0 until items.length()) {
                    val entry = items.optJSONObject(i) ?: continue
                    val track = entry.optJSONObject("track") ?: entry.optJSONObject("item") ?: continue
                    if (track.optString("type") == "episode") continue
                    val title = track.optString("name").trim()
                    if (title.isEmpty()) continue
                    val artistsArr = track.optJSONArray("artists")
                    val artist = buildString {
                        if (artistsArr != null) {
                            for (k in 0 until artistsArr.length()) {
                                val n = artistsArr.optJSONObject(k)?.optString("name")?.takeIf { it.isNotBlank() } ?: continue
                                if (isNotEmpty()) append(", ")
                                append(n)
                            }
                        }
                    }
                    tracks += SpotifyImportTrack(
                        title = title,
                        artist = artist,
                        album = track.optJSONObject("album")?.optString("name")?.takeIf { it.isNotBlank() },
                        durationMs = track.optInt("duration_ms", 0).coerceAtLeast(0),
                    )
                }
                next = page.optString("next").takeIf { it.startsWith(API) }
            }
            return ImportedPlaylistPayload(
                provider = ImportProvider.SPOTIFY,
                title = playlist.name,
                thumbnailUrl = playlist.coverUrl,
                tracks = tracks,
            )
        }
    }

    private class SpotifyWebPlayerLibrary(
        private val credentials: CapturedAccountCredentials,
        private val client: SpotifyGraphClient,
        private val fallbackApi: SpotifyWebApiLibrary,
    ) : RemoteAccountLibrary {
        override val accountName: String? = null

        override suspend fun playlists(): List<RemotePlaylistSummary> {
            val query = libraryQuery(credentials.queries()) ?: return fallbackApi.playlists()
            val out = LinkedHashMap<String, RemotePlaylistSummary>()
            val likedBox = IntArray(1) { -1 }
            var offset = 0
            var pages = 0
            var lastRaw = ""
            while (pages++ < 200) {
                val page = client.run(query, libraryVariables(query, offset))
                val before = out.size
                collectPlaylists(page, null, out, likedBox)
                val listObj = page.optJSONObject("data")?.optJSONObject("me")?.optJSONObject(query.name)
                val items = listObj?.optJSONArray("items")
                val total = listObj?.optInt("totalCount", -1) ?: -1
                val raw = items?.toString().orEmpty()
                if (items == null) {
                    if (out.size == before) break
                    offset += 50
                } else {
                    if (items.length() == 0 || raw == lastRaw) break
                    lastRaw = raw
                    offset += items.length()
                    if (total >= 0 && offset >= total) break
                }
            }
            val likedCount = likedBox[0].takeIf { it >= 0 }
            return listOf(RemotePlaylistSummary(LIKED_ID, "Liked Songs", likedCount, isLiked = true)) + out.values
        }

        override suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload {
            val queries = credentials.queries()
            val query = (if (playlist.isLiked) likedQuery(queries) else playlistQuery(queries))
                ?: return fallbackApi.readPlaylist(playlist)
            val uri = if (playlist.isLiked) null else "spotify:playlist:${playlist.id}"
            val tracks = mutableListOf<SpotifyImportTrack>()
            var offset = 0
            var pages = 0
            var lastRaw = ""
            while (pages++ < 250) {
                val page = client.run(query, trackVariables(query, uri, offset))
                val listObj = if (playlist.isLiked) {
                    page.optJSONObject("data")?.optJSONObject("me")?.optJSONObject("library")?.optJSONObject("tracks")
                } else {
                    page.optJSONObject("data")?.optJSONObject("playlistV2")?.optJSONObject("content")
                }
                val items = listObj?.optJSONArray("items")
                val found = mutableListOf<SpotifyImportTrack>()
                collectTracks(items ?: page.optJSONObject("data") ?: page, null, found)
                val raw = items?.toString().orEmpty()
                if (items != null && raw == lastRaw) break
                tracks += found
                if (items == null) {
                    if (found.isEmpty()) break
                    offset += 50
                } else {
                    val total = listObj.optInt("totalCount", -1)
                    lastRaw = raw
                    offset += items.length()
                    if (items.length() == 0 || (total >= 0 && offset >= total)) break
                }
            }
            return ImportedPlaylistPayload(
                provider = ImportProvider.SPOTIFY,
                title = playlist.name,
                thumbnailUrl = playlist.coverUrl,
                tracks = tracks,
            )
        }
    }
}

// ============================================================================
// 2. Apple Music Account (MusicKit Developer + Media-User-Token)
// ============================================================================

private object AppleMusicAccountConnector {
    private const val HOST = "https://amp-api.music.apple.com"
    private const val SERVICE = "Apple Music"
    private const val LIBRARY_SONGS_ID = "apple:library-songs"
    private val FAVORITES_NAMES = setOf("favorite songs", "favourite songs", "canciones favoritas")

    suspend fun connect(credentials: CapturedAccountCredentials): RemoteAccountLibrary? {
        val userToken = credentials.appleUserToken ?: return null
        val devTokens = credentials.untriedBearers("apple.com")
            .ifEmpty { listOfNotNull(credentials.newestBearer("apple.com")) }
        for (devToken in devTokens) {
            val pairKey = "$devToken|$userToken"
            if (credentials.isTried(pairKey)) continue
            val headers = mapOf(
                "Authorization" to "Bearer $devToken",
                "Media-User-Token" to userToken,
                "Origin" to "https://music.apple.com",
                "Referer" to "https://music.apple.com/",
                "Accept" to "application/json",
            )
            val res = AccountHttpClient.get("$HOST/v1/me/storefront", headers, SERVICE)
            when (res.code) {
                200 -> return AppleMusicAccountLibrary(headers)
                429 -> throw AccountRetryLater(res.retryAfterSec?.coerceIn(2, 25) ?: 5)
                else -> credentials.markTried(pairKey)
            }
        }
        return null
    }

    private class AppleMusicAccountLibrary(
        private val headers: Map<String, String>,
    ) : RemoteAccountLibrary {
        override val accountName: String? = null

        override suspend fun playlists(): List<RemotePlaylistSummary> {
            val out = mutableListOf<RemotePlaylistSummary>()
            forEachPage("$HOST/v1/me/library/playlists?limit=100") { item ->
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@forEachPage
                val attrs = item.optJSONObject("attributes")
                val name = attrs?.optString("name")?.takeIf { it.isNotBlank() } ?: "Untitled playlist"
                val isFav = name.lowercase() in FAVORITES_NAMES
                val cover = attrs?.optJSONObject("artwork")?.optString("url")
                    ?.takeIf { it.isNotBlank() }
                    ?.replace("{w}", "600")?.replace("{h}", "600")
                    ?.replace("{c}", "bb")?.replace("{f}", "jpg")
                out += RemotePlaylistSummary(
                    id = id,
                    name = name,
                    isLiked = isFav,
                    coverUrl = cover,
                )
            }
            out.sortBy { if (it.isLiked) 0 else 1 }
            val insertAt = out.indexOfLast { it.isLiked } + 1
            out.add(
                insertAt,
                RemotePlaylistSummary(
                    id = LIBRARY_SONGS_ID,
                    name = "Library Songs",
                    isLibrary = true,
                ),
            )
            return out
        }

        override suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload {
            val url = if (playlist.id == LIBRARY_SONGS_ID) {
                "$HOST/v1/me/library/songs?limit=100"
            } else {
                "$HOST/v1/me/library/playlists/${playlist.id}/tracks?limit=100"
            }
            val tracks = mutableListOf<SpotifyImportTrack>()
            forEachPage(url) { item ->
                val attrs = item.optJSONObject("attributes") ?: return@forEachPage
                val title = attrs.optString("name").trim()
                if (title.isEmpty()) return@forEachPage
                tracks += SpotifyImportTrack(
                    title = title,
                    artist = attrs.optString("artistName").trim(),
                    album = attrs.optString("albumName").takeIf { it.isNotBlank() },
                    durationMs = attrs.optInt("durationInMillis", 0).coerceAtLeast(0),
                )
            }
            return ImportedPlaylistPayload(
                provider = ImportProvider.APPLE_MUSIC,
                title = playlist.name,
                thumbnailUrl = playlist.coverUrl,
                tracks = tracks,
            )
        }

        private suspend fun forEachPage(firstUrl: String, onItem: (JSONObject) -> Unit) {
            var next: String? = firstUrl
            var pages = 0
            while (next != null && pages++ < 250) {
                val page = AccountHttpClient.getJson(next, headers, SERVICE, notFoundAsNull = true) ?: return
                val data = page.optJSONArray("data")
                if (data != null) {
                    for (i in 0 until data.length()) data.optJSONObject(i)?.let(onItem)
                }
                val relNext = page.optString("next").takeIf { it.startsWith("/v1/") }
                next = relNext?.let { p ->
                    HOST + p + if ("limit=" in p) "" else (if ('?' in p) "&" else "?") + "limit=100"
                }
            }
        }
    }
}

// ============================================================================
// 3. Tidal Account (Sessions API + JWT fallback)
// ============================================================================

private object TidalAccountConnector {
    private const val API = "https://api.tidal.com/v1"
    private const val SERVICE = "Tidal"
    private const val LIKED_ID = "tidal:favorites"

    suspend fun connect(credentials: CapturedAccountCredentials): RemoteAccountLibrary? {
        for (token in credentials.untriedBearers("tidal.com")) {
            val auth = mapOf("Authorization" to "Bearer $token")
            val res = AccountHttpClient.get("$API/sessions", auth, SERVICE)
            when (res.code) {
                200 -> {
                    val session = AccountHttpClient.parseObject(res.body)
                    val userId = session?.opt("userId")?.toString()?.takeIf { it.isNotBlank() }
                    val country = session?.optString("countryCode")?.takeIf { it.isNotBlank() }
                    if (userId != null && country != null) return TidalAccountLibrary(auth, userId, country)
                    credentials.markTried(token)
                }
                429 -> throw AccountRetryLater(res.retryAfterSec?.coerceIn(2, 25) ?: 5)
                else -> {
                    jwtUser(token)?.let { (uid, cc) ->
                        val probe = AccountHttpClient.get("$API/users/$uid/playlists?limit=1&countryCode=$cc", auth, SERVICE)
                        if (probe.code == 200) return TidalAccountLibrary(auth, uid, cc)
                    }
                    credentials.markTried(token)
                }
            }
        }
        return null
    }

    private fun jwtUser(token: String): Pair<String, String>? = runCatching {
        val payload = token.split('.').getOrNull(1) ?: return null
        val decoded = String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))
        val claims = JSONObject(decoded)
        val uid = claims.opt("uid")?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val cc = claims.optString("cc").takeIf { it.isNotBlank() } ?: return null
        uid to cc
    }.getOrNull()

    private class TidalAccountLibrary(
        private val headers: Map<String, String>,
        private val userId: String,
        private val country: String,
    ) : RemoteAccountLibrary {
        override val accountName: String? = null

        override suspend fun playlists(): List<RemotePlaylistSummary> {
            val safeUserId = URLEncoder.encode(userId, "UTF-8")
            val safeCountry = URLEncoder.encode(country, "UTF-8")
            val likedTotal = AccountHttpClient.getJson(
                "$API/users/$safeUserId/favorites/tracks?limit=1&countryCode=$safeCountry",
                headers,
                SERVICE,
            )?.optInt("totalNumberOfItems", -1)?.takeIf { it >= 0 }

            val out = mutableListOf(
                RemotePlaylistSummary(LIKED_ID, "My Tracks", likedTotal, isLiked = true),
            )
            val seen = HashSet<String>()
            forEachPage("$API/users/$safeUserId/playlists?countryCode=$safeCountry", 50) { item ->
                item.toSummary(null)?.takeIf { seen.add(it.id) }?.let(out::add)
            }
            forEachPage("$API/users/$safeUserId/favorites/playlists?countryCode=$safeCountry", 50) { entry ->
                entry.optJSONObject("item")?.toSummary("Saved")?.takeIf { seen.add(it.id) }?.let(out::add)
            }
            return out
        }

        override suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload {
            val safeUserId = URLEncoder.encode(userId, "UTF-8")
            val safeCountry = URLEncoder.encode(country, "UTF-8")
            val safePlaylistId = URLEncoder.encode(playlist.id, "UTF-8")
            val base = if (playlist.isLiked) {
                "$API/users/$safeUserId/favorites/tracks?countryCode=$safeCountry&order=DATE&orderDirection=DESC"
            } else {
                "$API/playlists/$safePlaylistId/items?countryCode=$safeCountry"
            }
            val tracks = mutableListOf<SpotifyImportTrack>()
            forEachPage(base, 100) { entry ->
                val type = entry.optString("type").takeIf { it.isNotBlank() }
                if (type != null && type != "track") return@forEachPage
                val track = entry.optJSONObject("item") ?: return@forEachPage
                val rawTitle = track.optString("title").trim()
                if (rawTitle.isEmpty()) return@forEachPage
                val version = track.optString("version").takeIf { it.isNotBlank() }
                val title = if (version != null && !rawTitle.contains(version, ignoreCase = true)) {
                    "$rawTitle ($version)"
                } else {
                    rawTitle
                }
                val artistsArr = track.optJSONArray("artists")
                val artist = buildString {
                    if (artistsArr != null) {
                        for (i in 0 until artistsArr.length()) {
                            val n = artistsArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() } ?: continue
                            if (isNotEmpty()) append(", ")
                            append(n)
                        }
                    }
                }.ifBlank { track.optJSONObject("artist")?.optString("name").orEmpty() }
                tracks += SpotifyImportTrack(
                    title = title,
                    artist = artist,
                    album = track.optJSONObject("album")?.optString("title")?.takeIf { it.isNotBlank() },
                    durationMs = track.optInt("duration", 0).coerceAtLeast(0) * 1000,
                )
            }
            return ImportedPlaylistPayload(
                provider = ImportProvider.TIDAL,
                title = playlist.name,
                thumbnailUrl = playlist.coverUrl,
                tracks = tracks,
            )
        }

        private fun JSONObject.toSummary(subtitle: String?): RemotePlaylistSummary? {
            val id = optString("uuid").takeIf { it.isNotBlank() } ?: return null
            val cover = optString("squareImage").takeIf { it.isNotBlank() }
                ?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/640x640.jpg" }
                ?: optString("image").takeIf { it.isNotBlank() }
                    ?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/750x500.jpg" }
            return RemotePlaylistSummary(
                id = id,
                name = optString("title").ifBlank { "Untitled playlist" },
                trackCount = optInt("numberOfTracks", -1).takeIf { it >= 0 },
                subtitle = subtitle,
                coverUrl = cover,
            )
        }

        private suspend fun forEachPage(baseUrl: String, pageSize: Int, onItem: (JSONObject) -> Unit) {
            var offset = 0
            var pages = 0
            while (pages++ < 250) {
                val page = AccountHttpClient.getJson(
                    "$baseUrl&limit=$pageSize&offset=$offset",
                    headers,
                    SERVICE,
                    notFoundAsNull = true,
                ) ?: return
                val items = page.optJSONArray("items") ?: return
                for (i in 0 until items.length()) items.optJSONObject(i)?.let(onItem)
                offset += items.length()
                val total = page.optInt("totalNumberOfItems", -1)
                if (items.length() == 0 || (total >= 0 && offset >= total)) return
            }
        }
    }
}

// ============================================================================
// 4. YouTube Music Account (directo sobre la sesión de Soundly CloudRepository)
// ============================================================================

private class YouTubeMusicAccountLibrary(
    private val cloudRepository: CloudRepository,
) : RemoteAccountLibrary {
    override val accountName: String? = null

    override suspend fun playlists(): List<RemotePlaylistSummary> {
        val remote = cloudRepository.getUserPlaylists(forceRefresh = true)
        val out = mutableListOf<RemotePlaylistSummary>()
        out += RemotePlaylistSummary(
            id = "LM",
            name = "Liked Songs",
            isLiked = true,
        )
        remote.filterNot { it.id == "LM" || it.id == "VLLM" }.forEach { pl ->
            out += RemotePlaylistSummary(
                id = pl.id.removePrefix("VL"),
                name = pl.title,
                trackCount = pl.songCount.takeIf { it > 0 },
                subtitle = pl.uploader.takeIf { it.isNotBlank() },
                coverUrl = pl.thumbnailUrl.takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    override suspend fun readPlaylist(playlist: RemotePlaylistSummary): ImportedPlaylistPayload {
        val songs: List<CloudSong> = cloudRepository.getPlaylistDetail(
            id = playlist.id.removePrefix("VL"),
            title = playlist.name,
            uploader = playlist.subtitle.orEmpty(),
        )
        val tracks = songs.map { s ->
            SpotifyImportTrack(
                title = s.title,
                artist = s.artist,
                album = s.album.takeIf { it.isNotBlank() },
                durationMs = (s.durationSeconds * 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
            )
        }
        return ImportedPlaylistPayload(
            provider = ImportProvider.YOUTUBE_MUSIC,
            title = playlist.name,
            thumbnailUrl = playlist.coverUrl ?: songs.firstOrNull()?.thumbnailUrl,
            tracks = tracks,
            preMatchedCloudSongs = songs,
        )
    }
}

// ============================================================================
// Orquestador de sesión interactiva dentro de la hoja Mochi
// ============================================================================

sealed interface ProviderAccountState {
    data object SigningIn : ProviderAccountState
    data object NeedsYouTubeSignIn : ProviderAccountState
    data class LoadingLibrary(val provider: ImportProvider) : ProviderAccountState
    data class Choosing(
        val accountName: String?,
        val playlists: List<RemotePlaylistSummary>,
        val selectedIds: Set<String>,
    ) : ProviderAccountState
    data class ReadingSelected(val currentName: String, val done: Int, val total: Int) : ProviderAccountState
    data class Ready(val payloads: List<ImportedPlaylistPayload>) : ProviderAccountState
    data class Failed(val message: String, val signedOut: Boolean = false) : ProviderAccountState
}

class ProviderAccountSession(
    val provider: ImportProvider,
    private val isYouTubeSignedIn: Boolean,
    private val cloudRepository: CloudRepository,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ProviderAccountState>(ProviderAccountState.LoadingLibrary(provider))
    val state: StateFlow<ProviderAccountState> = _state.asStateFlow()

    private val credentials = CapturedAccountCredentials()
    private val connectSignal = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var library: RemoteAccountLibrary? = null
    private var connectJob: Job? = null
    private var workJob: Job? = null
    @Volatile
    private var lastChoosing: ProviderAccountState.Choosing? = null

    fun start() {
        if (provider == ImportProvider.YOUTUBE_MUSIC) {
            if (!isYouTubeSignedIn) {
                _state.value = ProviderAccountState.NeedsYouTubeSignIn
                return
            }
            library = YouTubeMusicAccountLibrary(cloudRepository)
            workJob?.cancel()
            workJob = scope.launch(Dispatchers.IO) { loadPlaylists() }
            return
        }
        startWebSignIn()
    }

    private fun startWebSignIn() {
        library = null
        lastChoosing = null
        _state.value = ProviderAccountState.SigningIn
        connectJob?.cancel()
        connectJob = scope.launch(Dispatchers.IO) {
            for (signal in connectSignal) {
                if (library != null) break
                try {
                    val connected = when (provider) {
                        ImportProvider.SPOTIFY -> SpotifyAccountConnector.connect(credentials)
                        ImportProvider.APPLE_MUSIC -> AppleMusicAccountConnector.connect(credentials)
                        ImportProvider.TIDAL -> TidalAccountConnector.connect(credentials)
                        else -> null
                    } ?: continue
                    library = connected
                    loadPlaylists()
                    break
                } catch (c: CancellationException) {
                    currentCoroutineContext().ensureActive()
                } catch (retry: AccountRetryLater) {
                    delay(retry.seconds * 1000L)
                    connectSignal.trySend(Unit)
                } catch (_: Exception) {
                    // Esperamos al siguiente encabezado capturado del WebView.
                }
            }
        }
    }

    fun onHeader(name: String, value: String, url: String) {
        if (library != null) return
        credentials.addHeader(name, value, url)
        connectSignal.trySend(Unit)
    }

    fun onAppleProbe(raw: String?) {
        if (library != null || raw.isNullOrBlank() || raw == "null") return
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
        obj.optString("dev").takeIf { it.length > 20 && it != "null" }?.let {
            credentials.addHeader("authorization", "Bearer $it", "https://amp-api.music.apple.com/")
        }
        obj.optString("user").takeIf { it.length > 20 && it != "null" }?.let {
            credentials.addHeader("media-user-token", it, "https://amp-api.music.apple.com/")
        }
        connectSignal.trySend(Unit)
    }

    fun onAppleCookies(cookieHeader: String?) {
        if (library != null || cookieHeader.isNullOrBlank()) return
        cookieHeader.split(';').forEach { pair ->
            if (pair.substringBefore('=').trim().equals("media-user-token", ignoreCase = true)) {
                credentials.addHeader("media-user-token", pair.substringAfter('=').trim(), "https://music.apple.com/")
                connectSignal.trySend(Unit)
            }
        }
    }

    fun signInAgain() {
        workJob?.cancel()
        connectJob?.cancel()
        credentials.clear()
        library = null
        start()
    }

    fun retry() {
        if (library != null) {
            workJob?.cancel()
            workJob = scope.launch(Dispatchers.IO) { loadPlaylists() }
        } else {
            signInAgain()
        }
    }

    fun toggle(id: String) {
        _state.update { current ->
            if (current is ProviderAccountState.Choosing) {
                val next = if (id in current.selectedIds) current.selectedIds - id else current.selectedIds + id
                current.copy(selectedIds = next).also { lastChoosing = it }
            } else current
        }
    }

    fun selectAll() {
        _state.update { current ->
            if (current is ProviderAccountState.Choosing) {
                current.copy(selectedIds = current.playlists.mapTo(HashSet()) { it.id }).also { lastChoosing = it }
            } else current
        }
    }

    fun selectNone() {
        _state.update { current ->
            if (current is ProviderAccountState.Choosing) {
                current.copy(selectedIds = emptySet()).also { lastChoosing = it }
            } else current
        }
    }

    fun readSelectedPlaylists() {
        val choosing = _state.value as? ProviderAccountState.Choosing ?: return
        val lib = library ?: return
        val picked = choosing.playlists.filter { it.id in choosing.selectedIds }
        if (picked.isEmpty()) return

        workJob?.cancel()
        workJob = scope.launch(Dispatchers.IO) {
            val results = mutableListOf<ImportedPlaylistPayload>()
            var signedOut = false
            for ((idx, pl) in picked.withIndex()) {
                _state.value = ProviderAccountState.ReadingSelected(pl.name, idx, picked.size)
                try {
                    val payload = lib.readPlaylist(pl)
                    if (payload.tracks.isNotEmpty() || !payload.preMatchedCloudSongs.isNullOrEmpty()) {
                        results += payload
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: AccountImportException) {
                    if (e.signedOut) {
                        signedOut = true
                        break
                    }
                } catch (_: Exception) {
                    // Continuar con el resto de listas seleccionadas.
                }
            }
            if (signedOut) {
                library = null
                _state.value = ProviderAccountState.Failed(
                    message = "${provider.displayName} cerró tu sesión al leer las listas.",
                    signedOut = true,
                )
                return@launch
            }
            if (results.isEmpty()) {
                _state.value = lastChoosing ?: choosing
                return@launch
            }
            _state.value = ProviderAccountState.Ready(results)
        }
    }

    private suspend fun loadPlaylists() {
        val lib = library ?: return
        _state.value = ProviderAccountState.LoadingLibrary(provider)
        try {
            val lists = lib.playlists()
            val choosing = ProviderAccountState.Choosing(
                accountName = lib.accountName,
                playlists = lists,
                selectedIds = emptySet(),
            )
            lastChoosing = choosing
            _state.value = choosing
        } catch (c: CancellationException) {
            throw c
        } catch (e: AccountImportException) {
            if (e.signedOut) library = null
            _state.value = ProviderAccountState.Failed(
                message = e.message ?: "No se pudo leer tu biblioteca de ${provider.displayName}.",
                signedOut = e.signedOut,
            )
        } catch (_: Exception) {
            _state.value = ProviderAccountState.Failed(
                message = "No se pudo leer tu biblioteca de ${provider.displayName}.",
                signedOut = false,
            )
        }
    }

    fun close() {
        connectJob?.cancel()
        workJob?.cancel()
        connectSignal.close()
    }
}
