package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * PaxSenix: Apple Music público sin clave, más dos rutas autenticadas
 * opcionales (Spotify y Musixmatch) para quien tenga API key.
 *
 * La ruta sin clave busca el id de la pista en el catálogo de Apple (con un
 * token web raspado de music.apple.com) y luego pide el TTML al proxy público.
 * Las rutas autenticadas van contra `api.paxsenix.org` con bearer — sin clave
 * simplemente no responden, y la cadena sigue de largo.
 *
 * El proxy devuelve también su estructura "timed apple" con sílabas propias
 * ([parseTimedApple]), que es lo que conserva el tiempo por palabra.
 */
object PaxSenix {

    private const val API = "https://api.paxsenix.org"
    private const val PUBLIC_PROXY = "https://lyrics.paxsenix.org"
    private const val APPLE_SEARCH = "https://amp-api.music.apple.com/v1/catalog/us/search"
    private const val MINIMUM_MATCH_SCORE = 10

    @Volatile
    private var apiKey: String = ""

    fun setApiKey(value: String) {
        apiKey = normalizePaxSenixApiKey(value)
    }

    /** La ruta original sin clave que usaba el id de fuente PAXSENIX. */
    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val id = searchPublicAppleTrackId(title, artist, durationMs)
            ?: return@withContext null
        val url = publicUrl("apple-music/lyrics")
            .addQueryParameter("id", id)
            .addQueryParameter("ttml", "true")
            .build()
        lyricsGet(url.toString())?.let(::parseResponse)
    }

    suspend fun spotifyLyrics(
        title: String,
        artist: String,
        durationMs: Long,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val id = searchTrackId("spotify/search", title, artist, durationMs)
        id?.let {
            apiBody(apiUrl("lyrics/spotify").addQueryParameter("id", it).build())
                ?.let(::parseResponse)
        } ?: genericAuthenticatedLyrics(title, artist, durationMs)
    }

    suspend fun musixmatchLyrics(
        title: String,
        artist: String,
        durationMs: Long,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val url = apiUrl("lyrics/musixmatch")
            .addQueryParameter("t", title)
            .addQueryParameter("a", artist)
            .addQueryParameter("d", (durationMs / 1000).toString())
            .build()
        apiBody(url)?.let(::parseResponse)
            ?: genericAuthenticatedLyrics(title, artist, durationMs)
    }

    private suspend fun searchPublicAppleTrackId(
        title: String,
        artist: String,
        durationMs: Long,
    ): String? {
        val token = appleToken() ?: return null
        val url = APPLE_SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("term", "$title $artist")
            .addQueryParameter("types", "songs")
            .addQueryParameter("limit", "10")
            .addQueryParameter("l", "en-US")
            .build()
        val root = lyricsGetAuthorized(url.toString(), token)
            ?.let { runCatching { parseJsonOrNull(it) }.getOrNull() }
            ?: return null
        return bestCandidate(root, title, artist, durationMs)?.id
    }

    private suspend fun appleToken(): String? = AppleMusicTokenCache.getRawJwt()

    private fun searchTrackId(
        path: String,
        title: String,
        artist: String,
        durationMs: Long,
    ): String? {
        val url = apiUrl(path).addQueryParameter("q", "$title $artist").build()
        val root = apiBody(url)?.let { runCatching { parseJsonOrNull(it) }.getOrNull() }
            ?: return null
        return bestCandidate(root, title, artist, durationMs)?.id
    }

    private fun genericAuthenticatedLyrics(
        title: String,
        artist: String,
        durationMs: Long,
    ): List<LyricLine>? {
        val url = apiUrl("lyrics/lrcget").addQueryParameter("q", "$title $artist").build()
        return apiBody(url)?.let { parseLrcGet(it, title, artist, durationMs) }
    }

    /**
     * El endpoint general devuelve candidatos de búsqueda, no líneas. Parsear su
     * array como un solo documento concatena cada candidato y hace reiniciar los
     * tiempos en cero, que se ve como líneas repetidas que no logran seguir.
     * Hay que elegir una grabación antes que parsear sus letras.
     */
    fun parseLrcGet(
        raw: String,
        title: String,
        artist: String,
        durationMs: Long,
    ): List<LyricLine>? {
        val root = runCatching { parseJsonOrNull(raw) }.getOrNull() ?: return null
        val payload = (root as? JSONObject)?.optJSONArray("lyrics")
        val documents = (0 until (payload?.length() ?: 0)).mapNotNull { payload?.optJSONObject(it) }
        if (documents.isEmpty()) return parseResponse(raw)

        return documents.mapNotNull { document ->
            val lines = parseResponse(document.toString()) ?: return@mapNotNull null
            val score = document.candidateScore(title, artist, durationMs)
            ParsedDocument(lines, score, durationDistance(lines, durationMs))
        }.maxWithOrNull(
            compareBy<ParsedDocument> { it.metadataScore }
                .thenBy { -it.durationDistanceMs }
                .thenBy { doc -> doc.lines.count { it.timeMs > 0L } }
                .thenBy { doc -> doc.lines.count { it.isWordSynced } },
        )?.lines
    }

    private fun durationDistance(lines: List<LyricLine>, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        val lastTimestamp = lines.maxOfOrNull { line ->
            maxOf(
                line.timeMs,
                line.sungUntilMs ?: 0L,
                line.words.maxOfOrNull(LyricWord::endMs) ?: 0L,
            )
        } ?: return Long.MAX_VALUE
        return abs(lastTimestamp - durationMs)
    }

    private fun JSONObject.candidateScore(title: String, artist: String, durationMs: Long): Int {
        val details = optJSONObject("attributes") ?: this
        val candidate = Candidate(
            id = firstString(ID_KEYS) ?: "",
            title = details.firstString(TITLE_KEYS).orEmpty(),
            artist = details.firstString(ARTIST_KEYS) ?: details.artistNames().orEmpty(),
            durationMs = details.firstLong(DURATION_KEYS).toDurationMs(),
        )
        return candidate.score(title, artist, durationMs)
    }

    private fun bestCandidate(root: Any?, title: String, artist: String, durationMs: Long): Candidate? {
        val candidates = mutableListOf<Candidate>()
        root.collectCandidates(candidates)
        return candidates.map { it to it.score(title, artist, durationMs) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= MINIMUM_MATCH_SCORE }
            ?.first
    }

    private fun parseResponse(raw: String): List<LyricLine>? =
        parseTimedApple(raw) ?: ProviderLyrics.parse(raw)

    /** Conserva el tiempo por palabra cuando PaxSenix devuelve su Apple estructurado. */
    fun parseTimedApple(raw: String): List<LyricLine>? {
        val root = runCatching { parseJsonOrNull(raw) }.getOrNull() ?: return null
        val content = root.findTimedContent() ?: return null
        val rows = content.objects()
        val lines = rows.mapIndexedNotNull { index, row ->
            val start = row.longOrNull("timestamp") ?: return@mapIndexedNotNull null
            val wordRows = row.optJSONArray("text") ?: return@mapIndexedNotNull null
            val texts = wordRows.objects().mapNotNull { it.stringOrNull("text") }
            if (texts.isEmpty()) return@mapIndexedNotNull null
            val nextLine = rows.getOrNull(index + 1)?.longOrNull("timestamp")
            // Cada entrada es una sílaba. `part` marca la que se va seguido a la
            // siguiente — "e" y luego "nough" — así que el espacio va sólo cuando
            // es falsa; unidas con espacio por todas partes se leería "long e nough".
            val entries = wordRows.objects()
            val runs = entries.mapIndexedNotNull { wordIndex, word ->
                val text = word.stringOrNull("text")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return@mapIndexedNotNull null
                val wordStart = word.longOrNull("timestamp") ?: return@mapIndexedNotNull null
                val wordEnd = word.longOrNull("endtime")
                    ?: entries.getOrNull(wordIndex + 1)?.longOrNull("timestamp")
                    ?: nextLine ?: wordStart + 800
                val joinsNext = word.opt("part") == true
                TimedRun(wordStart, wordEnd, if (joinsNext) text else "$text ")
            }
            val timed = wordsFromRuns(runs, spacingIsExplicit = true)
            // Una sílaba sin sello deja la línea sin con qué medirse; el texto es
            // entonces la entradas tal como llegaron.
            val untimed = runs.size != texts.count { it.isNotBlank() }
            LyricLine(
                timeMs = minOf(start, timed.firstOrNull()?.startMs ?: start),
                text = if (untimed) {
                    texts.joinToString(" ") { it.trim() }
                } else {
                    timed.joinToString(" ") { it.text }
                },
                words = if (untimed) emptyList() else timed,
                sungUntilMs = nextLine,
            )
        }
        return lines.withInstrumentalGaps().takeIf { list -> list.any { it.text.isNotBlank() } }
    }

    private fun Any?.findTimedContent(): JSONArray? = when (this) {
        is JSONObject -> {
            optJSONArray("content")
                ?.takeIf { array -> array.objects().any { it.has("timestamp") } }
                ?: keys().asSequence().mapNotNull { opt(it).findTimedContent() }.firstOrNull()
        }
        is JSONArray -> (0 until length()).asSequence().mapNotNull { opt(it).findTimedContent() }.firstOrNull()
        else -> null
    }

    private fun Any?.collectCandidates(into: MutableList<Candidate>) {
        when (this) {
            is JSONArray -> for (i in 0 until length()) opt(i).collectCandidates(into)
            is JSONObject -> {
                toCandidate()?.let(into::add)
                keys().forEach { opt(it).collectCandidates(into) }
            }
            else -> Unit
        }
    }

    private fun JSONObject.toCandidate(): Candidate? {
        val details = optJSONObject("attributes") ?: this
        val id = firstString(ID_KEYS) ?: details.firstString(ID_KEYS) ?: return null
        val title = firstString(TITLE_KEYS) ?: return null
        val artist = firstString(ARTIST_KEYS) ?: details.artistNames().orEmpty()
        return Candidate(id, title, artist, details.firstLong(DURATION_KEYS).toDurationMs())
    }

    private fun JSONObject.artistNames(): String? {
        val artists = opt("artists") ?: opt("artist") ?: return null
        return when (artists) {
            is String -> artists.takeIf { it.isNotBlank() }
            is JSONObject -> ARTIST_NAME_KEYS.firstNotNullOfOrNull { artists.stringOrNull(it) }
            is JSONArray -> artists.objects().mapNotNull { entry ->
                when (entry) {
                    else -> entry.stringOrNull("name")
                        ?: entry.firstString(ARTIST_NAME_KEYS)
                }
            }.joinToString(", ").takeIf { it.isNotBlank() }
            else -> null
        }
    }

    private fun Long?.toDurationMs(): Long = when {
        this == null || this <= 0 -> 0
        this < 10_000 -> this * 1000
        else -> this
    }

    private fun Candidate.score(wantedTitle: String, wantedArtist: String, wantedDuration: Long): Int {
        var score = textScore(title, wantedTitle, 20, 10) + textScore(artist, wantedArtist, 15, 5)
        if (wantedDuration > 0 && durationMs > 0) score += when {
            abs(durationMs - wantedDuration) < 3_000 -> 10
            abs(durationMs - wantedDuration) < 10_000 -> 5
            else -> 0
        }
        return score
    }

    private fun textScore(candidate: String, wanted: String, exact: Int, partial: Int): Int = when {
        candidate.isBlank() || wanted.isBlank() -> 0
        candidate.equals(wanted, ignoreCase = true) -> exact
        candidate.contains(wanted, ignoreCase = true) || wanted.contains(candidate, ignoreCase = true) -> partial
        else -> 0
    }

    private fun apiUrl(path: String) = "$API/$path".toHttpUrl().newBuilder()

    private fun publicUrl(path: String) = "$PUBLIC_PROXY/$path".toHttpUrl().newBuilder()

    private fun apiBody(url: HttpUrl): String? = apiKey.takeIf { it.isNotBlank() }
        ?.let { key -> lyricsGetBearer(url.toString(), key) }

    private fun JSONObject.firstString(keys: List<String>): String? =
        keys.firstNotNullOfOrNull { stringOrNull(it) }

    private data class Candidate(val id: String, val title: String, val artist: String, val durationMs: Long)

    private data class ParsedDocument(
        val lines: List<LyricLine>,
        val metadataScore: Int,
        val durationDistanceMs: Long,
    )

    private val ID_KEYS = listOf("id", "trackId", "track_id", "realId")
    private val TITLE_KEYS = listOf("name", "title", "trackName", "track_name")
    private val ARTIST_KEYS = listOf("artistName", "artist_name")
    private val ARTIST_NAME_KEYS = listOf("name", "artistName", "title")
    private val DURATION_KEYS = listOf("durationInMillis", "durationMs", "duration_ms", "duration")
}

/** Deja la clave de PaxSenix como cuerpo puro, sin el prefijo "Bearer". */
fun normalizePaxSenixApiKey(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
        trimmed.substringAfter(' ').trim()
    } else {
        trimmed
    }
}
