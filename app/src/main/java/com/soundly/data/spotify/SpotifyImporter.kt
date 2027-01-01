package com.soundly.data.spotify

import com.soundly.R
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.SearchCategory
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.network.HttpTransport.awaitTextResponse
import com.soundly.data.network.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Privacidad de la playlist al crearla en YouTube Music. */
enum class SpotifyImportPrivacy(val apiValue: String, val labelRes: Int) {
    PRIVATE("PRIVATE", R.string.playlist_privacy_private),
    UNLISTED("UNLISTED", R.string.playlist_privacy_unlisted),
    PUBLIC("PUBLIC", R.string.playlist_privacy_public)
}

/** Destino donde se guardará la playlist importada cuando hay sesión activa. */
enum class SpotifyImportDestination(val labelRes: Int) {
    YOUTUBE_MUSIC(R.string.spotify_import_destination_yt),
    SOUNDLY_ONLY(R.string.spotify_import_destination_soundly)
}

/** Metadatos de una pista extraída de una playlist pública de Spotify. */
data class SpotifyImportTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Int = 0
)

/** Datos crudos de la playlist obtenidos desde Spotify antes de resolver en YouTube Music. */
data class SpotifyPlaylistPayload(
    val title: String,
    val thumbnailUrl: String?,
    val tracks: List<SpotifyImportTrack>
)

/**
 * Lee playlists públicas de Spotify (página embed + paginación Pathfinder para más de
 * 100 pistas) y resuelve cada tema contra YouTube Music usando [CloudRepository] y
 * [SpotifyTrackMatcher], siguiendo la lógica de BitChord.
 */
@Singleton
class SpotifyImporter @Inject constructor(
    private val cloudRepository: CloudRepository,
    baseHttpClient: OkHttpClient,
) {
    private val httpClient: OkHttpClient = baseHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Extrae el ID base-62 de 22 caracteres desde una URL o URI `spotify:playlist:...`. */
    fun extractPlaylistId(input: String): String? = parsePlaylistId(input)

    /**
     * Obtiene título, carátula opcional y la lista completa de canciones de una playlist
     * pública de Spotify.
     */
    suspend fun fetchPlaylistTracks(playlistId: String): SpotifyPlaylistPayload =
        withContext(Dispatchers.IO) {
            require(PLAYLIST_ID.matches(playlistId)) { "Invalid Spotify playlist ID" }
            val url = "https://open.spotify.com/embed/playlist/$playlistId"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            val response = httpClient.awaitTextResponse(request)
            val html = response.body
            if (!response.isSuccessful || html.isBlank()) {
                error("HTTP ${response.code}")
            }

            val match = NEXT_DATA_REGEX.find(html)
                ?: error("Could not parse Spotify playlist metadata. Make sure the playlist is public.")

            val root = JSONObject(match.groupValues[1])
            val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps")
            val stateObj = pageProps?.optJSONObject("state")
            val stateData = stateObj?.optJSONObject("data")?.optJSONObject("entity")
                ?: pageProps?.optJSONObject("entity")
                ?: error("Spotify playlist entity missing or private")

            val playlistTitle = stateData.optNonBlankString("name")
                ?: stateData.optNonBlankString("title")
                ?: "Imported Spotify Playlist"

            var thumbnailUrl = extractCoverUrl(stateData.optJSONObject("coverArt"))
                ?: extractCoverUrl(stateData.optJSONObject("visualIdentity")?.optJSONObject("image"))
                ?: extractCoverUrl(stateData.optJSONObject("images"))

            val trackListJson = stateData.optJSONArray("trackList")
                ?: stateData.optJSONArray("tracks")
                ?: JSONArray()

            val tracks = mutableListOf<SpotifyImportTrack>()
            for (i in 0 until trackListJson.length()) {
                val obj = trackListJson.optJSONObject(i) ?: continue
                val title = obj.optNonBlankString("title")
                    ?: obj.optNonBlankString("name")
                    ?: continue
                val subtitle = obj.optNonBlankString("subtitle")
                    ?: joinArtistsArray(obj.optJSONArray("artists"))
                    ?: ""
                val durationMs = obj.optInt("duration", 0).coerceAtLeast(0)
                tracks.add(
                    SpotifyImportTrack(
                        title = title.replace('\u00A0', ' ').trim(),
                        artist = subtitle.replace('\u00A0', ' ').trim(),
                        durationMs = durationMs
                    )
                )
            }

            if (tracks.isEmpty()) {
                error("No tracks found in public Spotify playlist.")
            }

            // La página embed corta en 100 pistas; si llega al límite, se pagina el resto
            // con el accessToken anónimo que entrega la propia sesión del embed.
            if (tracks.size >= EMBED_TRACK_LIMIT) {
                val token = stateObj?.optJSONObject("settings")
                    ?.optJSONObject("session")
                    ?.optNonBlankString("accessToken")
                if (token != null) {
                    runSuspendCatching { fetchRemainingTracks(playlistId, token, tracks.size) }
                        .getOrNull()
                        ?.let { extra ->
                            tracks.addAll(extra.tracks)
                            if (thumbnailUrl.isNullOrBlank()) {
                                thumbnailUrl = extra.thumbnailUrl
                            }
                        }
                }
            }

            SpotifyPlaylistPayload(
                title = playlistTitle,
                thumbnailUrl = thumbnailUrl,
                tracks = tracks
            )
        }

    /**
     * Busca cada pista de Spotify en YouTube Music (máximo 4 búsquedas en paralelo) y
     * selecciona el mejor candidato mediante [SpotifyTrackMatcher].
     */
    suspend fun resolveToSongs(
        tracks: List<SpotifyImportTrack>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): Pair<List<CloudSong>, List<SpotifyImportTrack>> = coroutineScope {
        val total = tracks.size
        if (total == 0) return@coroutineScope emptyList<CloudSong>() to emptyList()
        val completedCount = AtomicInteger(0)
        val nextIndex = AtomicInteger(0)
        val matchedArray = arrayOfNulls<CloudSong>(total)
        val unmatchedArray = arrayOfNulls<SpotifyImportTrack>(total)
        val workerCount = MATCH_PARALLELISM.coerceAtMost(total)

        val workers = List(workerCount) {
            launch(Dispatchers.IO) {
                while (true) {
                    val idx = nextIndex.getAndIncrement()
                    if (idx >= total) break
                    currentCoroutineContext().ensureActive()
                    val track = tracks[idx]
                    val matchedSong = matchTrack(track)
                    currentCoroutineContext().ensureActive()
                    if (matchedSong != null) {
                        matchedArray[idx] = matchedSong
                    } else {
                        unmatchedArray[idx] = track
                    }
                    val done = completedCount.incrementAndGet()
                    onProgress(done, total)
                }
            }
        }
        workers.forEach { it.join() }

        val songs = ArrayList<CloudSong>(total)
        val unmatched = ArrayList<SpotifyImportTrack>()
        for (i in 0 until total) {
            matchedArray[i]?.let(songs::add)
            unmatchedArray[i]?.let(unmatched::add)
        }
        songs to unmatched
    }

    private suspend fun matchTrack(track: SpotifyImportTrack): CloudSong? {
        val query = listOf(track.title, track.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (query.isEmpty()) return null

        var candidates = searchSongs(query)
        if (candidates.isEmpty() && track.artist.isNotBlank()) {
            val cleanTitle = SpotifyTrackMatcher.searchableTitle(track.title, track.artist)
            val mainArtist = SpotifyTrackMatcher.primaryArtist(track.artist)
            val fallbackQuery = listOf(cleanTitle.ifBlank { track.title }, mainArtist)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()
            if (fallbackQuery.isNotEmpty() && !fallbackQuery.equals(query, ignoreCase = true)) {
                candidates = searchSongs(fallbackQuery)
            }
        }
        if (candidates.isEmpty()) return null

        val target = SpotifyTrackMatcher.Target(
            title = track.title,
            artist = track.artist,
            durationSec = track.durationMs.takeIf { it > 0 }?.div(1000),
            album = track.album
        )
        return SpotifyTrackMatcher.best(candidates, target) ?: candidates.firstOrNull()
    }

    private suspend fun searchSongs(query: String): List<CloudSong> =
        cloudRepository.search(query, SearchCategory.SONGS)
            .filterIsInstance<CloudSong>()
            .filter { it.id.isNotBlank() }

    private data class RemainingPageResult(
        val tracks: List<SpotifyImportTrack>,
        val thumbnailUrl: String?
    )

    private suspend fun fetchRemainingTracks(
        playlistId: String,
        token: String,
        start: Int
    ): RemainingPageResult {
        val out = mutableListOf<SpotifyImportTrack>()
        var coverUrl: String? = null
        var offset = start
        while (true) {
            currentCoroutineContext().ensureActive()
            val variables = """{"uri":"spotify:playlist:$playlistId","offset":$offset,"limit":$PAGE_SIZE,"enableWatchFeedEntrypoint":false}"""
            val extensions = """{"persistedQuery":{"version":1,"sha256Hash":"$FETCH_PLAYLIST_HASH"}}"""
            val url = PATHFINDER_URL.toHttpUrl().newBuilder()
                .addQueryParameter("operationName", "fetchPlaylist")
                .addQueryParameter("variables", variables)
                .addQueryParameter("extensions", extensions)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Authorization", "Bearer $token")
                .header("App-platform", "WebPlayer")
                .header("Accept", "application/json")
                .build()
            val response = httpClient.awaitTextResponse(request)
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body
            val playlistV2 = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("playlistV2")
                ?: break
            if (coverUrl == null) {
                coverUrl = extractLargestPlaylistCover(playlistV2.optJSONObject("images"))
            }
            val content = playlistV2.optJSONObject("content") ?: break
            val items = content.optJSONArray("items") ?: break
            for (i in 0 until items.length()) {
                val data = items.optJSONObject(i)
                    ?.optJSONObject("itemV2")
                    ?.optJSONObject("data")
                    ?: continue
                val title = data.optNonBlankString("name")?.trim().orEmpty()
                if (title.isEmpty()) continue
                val artistsArray = data.optJSONObject("artists")?.optJSONArray("items")
                val artist = buildString {
                    if (artistsArray != null) {
                        for (j in 0 until artistsArray.length()) {
                            val name = artistsArray.optJSONObject(j)
                                ?.optJSONObject("profile")
                                ?.optNonBlankString("name")
                                ?: continue
                            if (isNotEmpty()) append(", ")
                            append(name)
                        }
                    }
                }
                val album = data.optJSONObject("albumOfTrack")?.optNonBlankString("name")
                val durationMs = (data.optJSONObject("trackDuration") ?: data.optJSONObject("duration"))
                    ?.optInt("totalMilliseconds", 0)
                    ?.coerceAtLeast(0)
                    ?: 0
                out.add(
                    SpotifyImportTrack(
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs
                    )
                )
            }
            val total = content.optInt("totalCount", -1)
            offset += items.length()
            if (items.length() == 0 || (total >= 0 && offset >= total)) break
        }
        return RemainingPageResult(tracks = out, thumbnailUrl = coverUrl)
    }

    private fun extractCoverUrl(container: JSONObject?): String? {
        if (container == null) return null
        val sources = container.optJSONArray("sources") ?: return extractLargestPlaylistCover(container)
        return largestSourceUrl(sources)
    }

    private fun extractLargestPlaylistCover(images: JSONObject?): String? {
        val sources = images?.optJSONArray("items")
            ?.optJSONObject(0)
            ?.optJSONArray("sources")
            ?: return null
        return largestSourceUrl(sources)
    }

    private fun largestSourceUrl(sources: JSONArray): String? {
        var bestUrl: String? = null
        var bestWidth = -1
        for (i in 0 until sources.length()) {
            val obj = sources.optJSONObject(i) ?: continue
            val url = obj.optNonBlankString("url") ?: continue
            val width = obj.optInt("width", 0)
            if (bestUrl == null || width > bestWidth) {
                bestUrl = url
                bestWidth = width
            }
        }
        return bestUrl
    }

    private fun joinArtistsArray(array: JSONArray?): String? {
        if (array == null) return null
        val names = buildList {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.optNonBlankString("name")?.let(::add)
            }
        }
        return names.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private fun JSONObject.optNonBlankString(key: String): String? =
        opt(key)?.let { it as? String }?.takeIf { it.isNotBlank() }

    companion object {
        fun parsePlaylistId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null

            if (trimmed.startsWith("spotify:playlist:")) {
                val id = trimmed.removePrefix("spotify:playlist:")
                    .substringBefore("?")
                    .substringBefore("/")
                return id.takeIf { PLAYLIST_ID.matches(it) }
            }

            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
            val host = uri.host?.lowercase().orEmpty()
            if (host != "spotify.com" && !host.endsWith(".spotify.com")) return null
            val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            val playlistIdx = segments.indexOf("playlist")
            if (playlistIdx == -1 || playlistIdx + 1 >= segments.size) return null
            return segments[playlistIdx + 1].takeIf { PLAYLIST_ID.matches(it) }
        }

        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
        private val PLAYLIST_ID = Regex("""[A-Za-z0-9]{22}""")
        private val NEXT_DATA_REGEX = Regex(
            """<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""",
            RegexOption.DOT_MATCHES_ALL
        )
        private const val EMBED_TRACK_LIMIT = 100
        private const val PAGE_SIZE = 100
        private const val MATCH_PARALLELISM = 4
        private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
        private const val FETCH_PLAYLIST_HASH = "19ff1327c29e99c208c86d7a9d8f1929cfdf3d3202a0ff4253c821f1901aa94d"
    }
}
