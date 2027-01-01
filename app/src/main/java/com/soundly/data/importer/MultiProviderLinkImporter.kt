package com.soundly.data.importer

import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.network.HttpTransport.awaitTextResponse
import com.soundly.data.network.runSuspendCatching
import com.soundly.data.spotify.SpotifyImportTrack
import com.soundly.data.spotify.SpotifyImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Importador de enlaces públicos multi-proveedor portado de Mochy-Music 8.4.6
 * (`LinkImporter.kt` + `SoundCloudLink.kt`) junto al soporte Pathfinder de [SpotifyImporter].
 *
 * Soporta sin inicio de sesión:
 * - Spotify (playlists y álbumes, enlaces cortos `spotify.link` / `spotify.app.link`, paginación >100)
 * - Apple Music (playlists y álbumes vía `serialized-server-data`)
 * - Deezer (playlists y álbumes vía `api.deezer.com` paginado y enlaces cortos)
 * - YouTube / YouTube Music (playlists y álbumes directos con `videoId` exacto)
 * - SoundCloud (sets/playlists/álbumes vía `api-v2.soundcloud.com` + `client_id` automático y `on.soundcloud.com`)
 */
@Singleton
class MultiProviderLinkImporter @Inject constructor(
    private val spotifyImporter: SpotifyImporter,
    private val cloudRepository: CloudRepository,
    baseHttpClient: OkHttpClient,
) {
    private val httpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var soundCloudClientId: String? = null

    /** Detecta el proveedor soportado a partir de un enlace o texto compartido. */
    fun detectProvider(input: String): ImportProvider? = detectLinkProvider(input)

    /** Extrae la URL o URI `spotify:` desde texto libre (hojas de compartir). */
    fun extractUrl(input: String): String? = extractLinkUrl(input)

    /** Descarga y parsea la lista de canciones de cualquier enlace público soportado. */
    suspend fun fetchFromLink(rawInput: String): ImportedPlaylistPayload = withContext(Dispatchers.IO) {
        val rawUrl = extractLinkUrl(rawInput)
            ?: error("No parece un enlace válido.")
        val rawHost = runCatching { URI(rawUrl).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        val resolvedUrl = if (SHORT_LINK_HOSTS.any { rawHost == it || rawHost.endsWith(".$it") }) {
            resolveShortLink(rawUrl)
        } else {
            rawUrl
        }
        val provider = detectLinkProvider(resolvedUrl) ?: detectLinkProvider(rawUrl)
            ?: error("Pega un enlace de Spotify, Apple Music, YouTube, Deezer o SoundCloud.")

        when (provider) {
            ImportProvider.SPOTIFY -> fetchSpotify(resolvedUrl)
            ImportProvider.APPLE_MUSIC -> fetchAppleMusic(resolvedUrl)
            ImportProvider.DEEZER -> fetchDeezer(resolvedUrl)
            ImportProvider.YOUTUBE_MUSIC -> fetchYouTube(resolvedUrl)
            ImportProvider.SOUNDCLOUD -> fetchSoundCloud(resolvedUrl)
            ImportProvider.TIDAL -> error("Tidal requiere iniciar sesión para importar tus playlists.")
        }
    }

    private suspend fun resolveShortLink(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        val response = httpClient.awaitTextResponse(request)
        val finalUrl = response.finalUrl
        if (listOf(SPOTIFY_REGEX, DEEZER_REGEX, YT_LIST_REGEX, SOUNDCLOUD_SET_REGEX).any { it.containsMatchIn(finalUrl) }) {
            return finalUrl
        }
        val body = response.body
        SPOTIFY_REGEX.find(body)?.let { return "https://open.spotify.com/${it.groupValues[1]}/${it.groupValues[2]}" }
        DEEZER_REGEX.find(body)?.let { return "https://www.deezer.com/${it.groupValues[1]}/${it.groupValues[2]}" }
        SOUNDCLOUD_SET_REGEX.find(body)?.let { return "https://soundcloud.com/${it.groupValues[1]}/sets/${it.groupValues[2]}" }
        return finalUrl
    }

    private suspend fun getOk(url: String, serviceName: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MOBILE_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        val response = httpClient.awaitTextResponse(request)
        return when (response.code) {
            in 200..299 -> response.body
            404 -> error("$serviceName no encontró esta lista. ¿Es pública?")
            429 -> error("$serviceName está limitando las peticiones. Inténtalo en un minuto.")
            else -> error("$serviceName respondió con error (${response.code}).")
        }
    }

    // ---- Spotify (playlists con paginación Pathfinder + álbumes vía embed) ----

    private suspend fun fetchSpotify(url: String): ImportedPlaylistPayload {
        val match = SPOTIFY_REGEX.find(url)
            ?: error("Pega un enlace de playlist o álbum de Spotify.")
        val (type, id) = match.destructured
        if (type == "playlist") {
            val payload = spotifyImporter.fetchPlaylistTracks(id)
            return ImportedPlaylistPayload(
                provider = ImportProvider.SPOTIFY,
                title = payload.title,
                thumbnailUrl = payload.thumbnailUrl,
                tracks = payload.tracks,
            )
        }
        // Álbum de Spotify vía página embed
        val html = getOk("https://open.spotify.com/embed/album/$id", "Spotify")
        val nextData = NEXT_DATA_REGEX.find(html)?.groupValues?.get(1)
            ?: error("No se pudieron leer los metadatos del álbum de Spotify.")
        val entity = JSONObject(nextData)
            .optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: error("El álbum de Spotify es privado o no existe.")
        val title = entity.optString("name").ifBlank { entity.optString("title").ifBlank { "Spotify Album" } }
        val cover = largestSpotifyImage(entity.optJSONObject("coverArt")?.optJSONArray("sources"))
        val trackList = entity.optJSONArray("trackList") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until trackList.length()) {
                val obj = trackList.optJSONObject(i) ?: continue
                val t = obj.optString("title").replace('\u00A0', ' ').trim()
                if (t.isEmpty()) continue
                add(
                    SpotifyImportTrack(
                        title = t,
                        artist = obj.optString("subtitle").replace('\u00A0', ' ').trim(),
                        album = title,
                        durationMs = obj.optInt("duration", 0).coerceAtLeast(0),
                    )
                )
            }
        }
        if (tracks.isEmpty()) error("Ese álbum de Spotify no tiene canciones legibles.")
        return ImportedPlaylistPayload(
            provider = ImportProvider.SPOTIFY,
            title = title,
            thumbnailUrl = cover,
            tracks = tracks,
        )
    }

    // ---- Apple Music (serialized-server-data) ----

    private suspend fun fetchAppleMusic(url: String): ImportedPlaylistPayload {
        val match = APPLE_REGEX.find(url)
            ?: error("Pega un enlace de playlist o álbum de Apple Music.")
        val type = match.groupValues[1]
        val html = getOk(url.substringBefore('#'), "Apple Music")
        val dataJson = APPLE_SERVER_DATA_REGEX.find(html)?.groupValues?.get(1)
            ?: error("No se pudo leer la página de Apple Music.")

        val pageData: JSONObject = run {
            val trimmed = dataJson.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                arr.optJSONObject(0)?.optJSONObject("data")
            } else {
                val root = JSONObject(trimmed)
                root.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("data")
                    ?: root.optJSONObject("data")
            }
        } ?: error("Esta lista de Apple Music es privada o no existe.")

        val sections = pageData.optJSONArray("sections") ?: JSONArray()
        var header: JSONObject? = null
        val tracks = mutableListOf<SpotifyImportTrack>()
        var albumArtist = ""
        var playlistTitle = if (type == "album") "Apple Music Album" else "Apple Music Playlist"

        for (s in 0 until sections.length()) {
            val sec = sections.optJSONObject(s) ?: continue
            val kind = sec.optString("itemKind")
            if (kind == "containerDetailHeaderLockup" && header == null) {
                header = sec.optJSONArray("items")?.optJSONObject(0)
                header?.optString("title")?.takeIf { it.isNotBlank() }?.let { playlistTitle = it }
                albumArtist = header?.optJSONArray("subtitleLinks")
                    ?.optJSONObject(0)
                    ?.optString("title")
                    .orEmpty()
            }
            if (kind == "trackLockup") {
                val items = sec.optJSONArray("items") ?: continue
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isEmpty()) continue
                    val artists = buildList {
                        val links = obj.optJSONArray("subtitleLinks")
                        if (links != null) {
                            for (k in 0 until links.length()) {
                                links.optJSONObject(k)?.optString("title")?.takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }.joinToString(", ")
                    val artist = obj.optString("artistName").ifBlank { artists.ifBlank { albumArtist } }
                    val album = if (type == "album") {
                        playlistTitle
                    } else {
                        obj.optJSONArray("tertiaryLinks")?.optJSONObject(0)?.optString("title")?.takeIf { it.isNotBlank() }
                    }
                    tracks += SpotifyImportTrack(
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = obj.optInt("duration", 0).coerceAtLeast(0),
                    )
                }
            }
        }
        if (tracks.isEmpty()) error("No se encontraron canciones en esa lista de Apple Music.")

        val cover = header?.optJSONObject("artwork")
            ?.optJSONObject("dictionary")
            ?.optString("url")
            ?.takeIf { it.isNotBlank() }
            ?.replace("{w}", "600")
            ?.replace("{h}", "600")
            ?.replace("{c}", "bb")
            ?.replace("{f}", "jpg")

        return ImportedPlaylistPayload(
            provider = ImportProvider.APPLE_MUSIC,
            title = playlistTitle,
            thumbnailUrl = cover,
            tracks = tracks,
        )
    }

    // ---- Deezer (API pública paginada) ----

    private suspend fun fetchDeezer(url: String): ImportedPlaylistPayload {
        val match = DEEZER_REGEX.find(url)
            ?: error("Pega un enlace de playlist o álbum de Deezer.")
        val (type, id) = match.destructured
        val info = deezerJson("https://api.deezer.com/$type/$id")
        val title = info.optString("title").ifBlank { "Deezer $type" }
        val albumName = if (type == "album") title else null

        val tracks = mutableListOf<SpotifyImportTrack>()
        var next: String? = "https://api.deezer.com/$type/$id/tracks?limit=100"
        var pages = 0
        while (next != null && pages++ < 100) {
            val page = deezerJson(next)
            val data = page.optJSONArray("data") ?: break
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val t = obj.optString("title").trim()
                if (t.isEmpty()) continue
                val artist = obj.optJSONObject("artist")?.optString("name").orEmpty()
                val album = albumName ?: obj.optJSONObject("album")?.optString("title")?.takeIf { it.isNotBlank() }
                val durMs = (obj.optInt("duration", 0).coerceAtLeast(0)) * 1000
                tracks += SpotifyImportTrack(title = t, artist = artist, album = album, durationMs = durMs)
            }
            next = page.optString("next").takeIf { it.startsWith("https://api.deezer.com/") }
        }
        if (tracks.isEmpty()) error("Esa lista de Deezer no tiene canciones disponibles.")
        val cover = info.optString("picture_xl").ifBlank { info.optString("cover_xl") }.takeIf { it.isNotBlank() }
        return ImportedPlaylistPayload(
            provider = ImportProvider.DEEZER,
            title = title,
            thumbnailUrl = cover,
            tracks = tracks,
        )
    }

    private suspend fun deezerJson(url: String): JSONObject {
        val obj = JSONObject(getOk(url, "Deezer"))
        val err = obj.optJSONObject("error")
        if (err != null) {
            val msg = err.optString("message")
            if (msg.contains("no data", ignoreCase = true)) {
                error("Esa lista de Deezer es privada o no existe.")
            }
            error("Deezer: ${msg.ifBlank { "error desconocido" }}")
        }
        return obj
    }

    // ---- YouTube / YouTube Music (IDs exactos vía CloudRepository) ----

    private suspend fun fetchYouTube(url: String): ImportedPlaylistPayload {
        val browseId = YT_BROWSE_REGEX.find(url)?.groupValues?.get(1)
        val listId = YT_LIST_REGEX.find(url)?.groupValues?.get(1)
        return when {
            browseId != null && browseId.startsWith("MPREb_") -> {
                val album = cloudRepository.getAlbumDetail(browseId, "", "")
                if (album.songs.isEmpty()) error("No se encontraron canciones en ese álbum de YouTube Music.")
                val tracks = album.songs.map { it.toImportTrack(album.title) }
                ImportedPlaylistPayload(
                    provider = ImportProvider.YOUTUBE_MUSIC,
                    title = album.title.ifBlank { "YouTube Music Album" },
                    thumbnailUrl = album.thumbnailUrl.takeIf { it.isNotBlank() },
                    tracks = tracks,
                    preMatchedCloudSongs = album.songs,
                )
            }
            listId != null || browseId != null -> {
                val targetId = (listId ?: browseId!!.removePrefix("VL")).trim()
                if (targetId.startsWith("RD")) {
                    error("Es un mix dinámico de YouTube; guárdalo primero como playlist para importarlo.")
                }
                val info = runSuspendCatching {
                    cloudRepository.getPlaylistInfo("https://music.youtube.com/playlist?list=$targetId")
                }.getOrNull()
                val songs = cloudRepository.getPlaylistDetail(targetId, info?.title.orEmpty(), info?.uploader.orEmpty())
                if (songs.isEmpty()) error("No se pudo abrir esa playlist de YouTube. ¿Es pública o no listada?")
                val title = info?.title?.takeIf { it.isNotBlank() } ?: "YouTube Playlist"
                val cover = info?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: songs.firstOrNull()?.thumbnailUrl
                ImportedPlaylistPayload(
                    provider = ImportProvider.YOUTUBE_MUSIC,
                    title = title,
                    thumbnailUrl = cover,
                    tracks = songs.map { it.toImportTrack() },
                    preMatchedCloudSongs = songs,
                )
            }
            else -> error("Pega un enlace de playlist o álbum de YouTube o YouTube Music.")
        }
    }

    // ---- SoundCloud (api-v2 + client_id automático) ----

    private suspend fun fetchSoundCloud(url: String): ImportedPlaylistPayload {
        val match = SOUNDCLOUD_SET_REGEX.find(url)
            ?: error("Pega un enlace de playlist o álbum (sets) de SoundCloud.")
        val (user, set) = match.destructured
        val canonical = "https://soundcloud.com/$user/sets/$set"
        val playlist = soundCloudApi(
            "https://api-v2.soundcloud.com/resolve?url=${URLEncoder.encode(canonical, "UTF-8")}",
        ) as? JSONObject ?: error("No se pudo leer la respuesta de SoundCloud.")

        val title = playlist.optString("title").ifBlank { "SoundCloud Playlist" }
        val isAlbum = playlist.optBoolean("is_album", false)
        val entries = playlist.optJSONArray("tracks") ?: JSONArray()

        val fullById = HashMap<String, JSONObject>()
        val missingIds = mutableListOf<String>()
        for (i in 0 until entries.length()) {
            val obj = entries.optJSONObject(i) ?: continue
            val id = obj.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: continue
            if (obj.optString("title").isNotBlank()) fullById[id] = obj else missingIds += id
        }
        missingIds.chunked(50).forEach { batch ->
            val resolved = soundCloudApi("https://api-v2.soundcloud.com/tracks?ids=${batch.joinToString(",")}") as? JSONArray
            if (resolved != null) {
                for (i in 0 until resolved.length()) {
                    val obj = resolved.optJSONObject(i) ?: continue
                    obj.opt("id")?.toString()?.takeIf { it.isNotBlank() }?.let { fullById[it] = obj }
                }
            }
        }

        val tracks = mutableListOf<SpotifyImportTrack>()
        var fallbackCover: String? = null
        for (i in 0 until entries.length()) {
            val id = entries.optJSONObject(i)?.opt("id")?.toString() ?: continue
            val full = fullById[id] ?: continue
            val t = full.optString("title").trim()
            if (t.isEmpty()) continue
            val artist = full.optJSONObject("publisher_metadata")?.optString("artist")
                ?.takeIf { it.isNotBlank() }
                ?: full.optJSONObject("user")?.optString("username").orEmpty()
            if (fallbackCover == null) {
                fallbackCover = full.optString("artwork_url").takeIf { it.isNotBlank() }
            }
            tracks += SpotifyImportTrack(
                title = t,
                artist = artist,
                album = if (isAlbum) title else null,
                durationMs = full.optInt("duration", 0).coerceAtLeast(0),
            )
        }
        if (tracks.isEmpty()) error("Esa lista de SoundCloud no tiene canciones disponibles.")

        val cover = (playlist.optString("artwork_url").takeIf { it.isNotBlank() } ?: fallbackCover)
            ?.replace("-large.", "-t500x500.")
        return ImportedPlaylistPayload(
            provider = ImportProvider.SOUNDCLOUD,
            title = title,
            thumbnailUrl = cover,
            tracks = tracks,
        )
    }

    private suspend fun soundCloudApi(url: String): Any {
        repeat(2) { attempt ->
            val cid = soundCloudClientId ?: readSoundCloudClientId()
            val sep = if ('?' in url) '&' else '?'
            val request = Request.Builder()
                .url("$url${sep}client_id=$cid")
                .header("User-Agent", MOBILE_UA)
                .build()
            val response = httpClient.awaitTextResponse(request)
            when (response.code) {
                in 200..299 -> {
                    val trimmed = response.body.trim()
                    return if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed)
                }
                401, 403 -> if (attempt == 0) soundCloudClientId = null
                404 -> error("Esa playlist de SoundCloud es privada o no existe.")
                429 -> error("SoundCloud está limitando las peticiones. Inténtalo en un minuto.")
                else -> error("SoundCloud respondió con error (${response.code}).")
            }
        }
        error("SoundCloud rechazó la conexión. Inténtalo de nuevo más tarde.")
    }

    private suspend fun readSoundCloudClientId(): String {
        val home = getOk("https://soundcloud.com/", "SoundCloud")
        SC_CLIENT_ID_REGEX.find(home)?.groupValues?.get(1)?.let {
            soundCloudClientId = it
            return it
        }
        // Respaldo: buscar client_id dentro de los scripts bundle de soundcloud.com
        val scriptMatches = SC_SCRIPT_REGEX.findAll(home).map { it.groupValues[1] }.toList().takeLast(6)
        for (scriptUrl in scriptMatches.asReversed()) {
            val js = runSuspendCatching { getOk(scriptUrl, "SoundCloud") }.getOrNull().orEmpty()
            SC_SCRIPT_CLIENT_ID_REGEX.find(js)?.groupValues?.get(1)?.let {
                soundCloudClientId = it
                return it
            }
        }
        error("SoundCloud cambió su página y no se pudo obtener acceso público.")
    }

    private fun largestSpotifyImage(sources: JSONArray?): String? {
        if (sources == null) return null
        var bestUrl: String? = null
        var bestW = -1
        for (i in 0 until sources.length()) {
            val obj = sources.optJSONObject(i) ?: continue
            val u = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val w = obj.optInt("width", 0)
            if (bestUrl == null || w > bestW) {
                bestUrl = u
                bestW = w
            }
        }
        return bestUrl
    }

    private fun CloudSong.toImportTrack(fallbackAlbum: String? = null) = SpotifyImportTrack(
        title = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() } ?: fallbackAlbum,
        durationMs = (durationSeconds * 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    )

    companion object {
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

        private val SPOTIFY_REGEX = Regex(
            "(?:open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(?:embed/)?|spotify:)(playlist|album)[/:]([A-Za-z0-9]{22})"
        )
        private val APPLE_REGEX = Regex(
            "music\\.apple\\.com/[a-z]{2}/(playlist|album)/(?:[^/?#]+/)?(pl\\.[A-Za-z0-9-]+|\\d+)"
        )
        private val DEEZER_REGEX = Regex("deezer\\.com/(?:[a-z]{2}/)?(playlist|album)/(\\d+)")
        private val YT_LIST_REGEX = Regex("[?&]list=([A-Za-z0-9_-]+)")
        private val YT_BROWSE_REGEX = Regex("music\\.youtube\\.com/(?:browse|playlist)/((?:VL|MPREb_)?[A-Za-z0-9_-]+)")
        private val SOUNDCLOUD_SET_REGEX = Regex("soundcloud\\.com/([^/?#]+)/sets/([^/?#]+)")
        private val SHORT_LINK_HOSTS = listOf(
            "spotify.link", "spotify.app.link", "deezer.page.link", "link.deezer.com", "on.soundcloud.com",
        )
        private val NEXT_DATA_REGEX = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        private val APPLE_SERVER_DATA_REGEX = Regex(
            """<script[^>]*id=["']serialized-server-data["'][^>]*>(.*?)</script>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        private val SC_CLIENT_ID_REGEX = Regex(""""clientId":"([A-Za-z0-9]{16,})"""")
        private val SC_SCRIPT_REGEX = Regex("""<script[^>]+src=["'](https://a-v2\.sndcdn\.com/assets/[^"']+\.js)["']""")
        private val SC_SCRIPT_CLIENT_ID_REGEX = Regex("""client_id\s*[:=]\s*["']([A-Za-z0-9]{20,40})["']""")

        /** Detecta qué proveedor de enlace corresponde al texto pegado. */
        fun detectLinkProvider(input: String): ImportProvider? {
            val text = input.trim().lowercase()
            if (text.isEmpty()) return null
            return when {
                "spotify" in text -> ImportProvider.SPOTIFY
                "music.apple.com" in text -> ImportProvider.APPLE_MUSIC
                "deezer" in text -> ImportProvider.DEEZER
                "soundcloud.com" in text -> ImportProvider.SOUNDCLOUD
                "youtube.com" in text || "youtu.be" in text -> ImportProvider.YOUTUBE_MUSIC
                else -> null
            }
        }

        /** Extrae el enlace limpio desde cualquier texto compartido. */
        fun extractLinkUrl(input: String): String? {
            val text = input.trim()
            if (text.isEmpty()) return null
            if (text.startsWith("spotify:", ignoreCase = true)) return text
            return Regex("""https?://\S+""").find(text)?.value?.trimEnd('.', ',', ')', '"', '\'')
        }
    }
}
