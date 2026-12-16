package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import java.net.URLEncoder
import java.util.Locale

/**
 * Raspador de letras de Genius.com.
 *
 * Sólo como último recurso: cuando ninguna de las fuentes con tiempo (LRCLIB,
 * Musixmatch, BetterLyrics, KuGou, ...) tiene nada para la pista. Genius no da
 * tiempos, pero su catálogo es enorme. El proceso:
 *
 *  1. Busca en el multi-search abierto de Genius (sin clave de API).
 *  2. Elige al mejor candidato y toma la URL de su página.
 *  3. Descarga el HTML y extrae los `data-lyrics-container` con Jsoup.
 *  4. Limpia el metadato de Genius (encabezados, enlaces de traducción, "You
 *     might also like", "Embed").
 *  5. Conserva los encabezados de sección ("[Verse 1]", "[Chorus]").
 *
 * El User-Agent no finge un navegador, y a propósito: Genius va tras Cloudflare,
 * que hoy desafía a un UA de navegador cuya huella TLS y cabeceras `sec-ch-ua`
 * no lo respaldan. Un UA plano contesta 200 con el JSON y el HTML; reclamar ser
 * Chrome era exactamente lo que se estaba bloqueando.
 */
object Genius {

    private const val USER_AGENT = "Soundly"

    suspend fun lyrics(title: String, artist: String): List<LyricLine>? =
        withContext(Dispatchers.IO) { runCatching { scrapeLyrics(title, artist) }.getOrNull() }

    private fun scrapeLyrics(title: String, artist: String): List<LyricLine>? {
        val cleanTitle = cleanQuery(title)
        val cleanArtist = cleanQuery(artist)

        // Si el título viene como "Artista - Título", sacar cada parte.
        val titleParts = if (cleanTitle.contains(TITLE_SEPARATOR)) {
            cleanTitle.split(TITLE_SEPARATOR, limit = 2)
        } else null

        val extractedTitle = when {
            titleParts != null && titleParts[0].trim().equals(cleanArtist, true) -> titleParts[1].trim()
            titleParts != null && titleParts[1].trim().equals(cleanArtist, true) -> titleParts[0].trim()
            titleParts != null && titleParts[0].isNotBlank() && titleParts[1].isNotBlank() -> titleParts[1].trim()
            else -> cleanTitle
        }

        val extractedArtist = when {
            titleParts != null && titleParts[0].trim().equals(cleanArtist, true) -> cleanArtist
            titleParts != null && titleParts[1].trim().equals(cleanArtist, true) -> cleanArtist
            titleParts != null && cleanArtist.isBlank() -> titleParts[0].trim()
            else -> cleanArtist
        }

        val titleWithoutBrackets = extractedTitle
            .replace(BRACKETED_CONTENT, " ")
            .replace(NON_ALPHANUMERIC, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val attempts = mutableListOf<SearchAttempt>()

        if (extractedArtist.isNotBlank() && extractedTitle.isNotBlank()) {
            attempts += SearchAttempt("$extractedArtist $extractedTitle".trim(), extractedTitle, extractedArtist)
        }
        if (extractedArtist.isNotBlank() && titleWithoutBrackets.isNotBlank() &&
            titleWithoutBrackets != extractedTitle
        ) {
            attempts += SearchAttempt("$extractedArtist $titleWithoutBrackets".trim(), titleWithoutBrackets, extractedArtist)
        }
        if (cleanTitle != extractedTitle) {
            attempts += SearchAttempt("$cleanArtist $cleanTitle".trim(), cleanTitle, extractedArtist)
            attempts += SearchAttempt(cleanTitle, extractedTitle, extractedArtist)
        }
        if (titleWithoutBrackets.isNotBlank()) {
            attempts += SearchAttempt(titleWithoutBrackets, titleWithoutBrackets, extractedArtist)
        } else if (extractedTitle.isNotBlank()) {
            attempts += SearchAttempt(extractedTitle, extractedTitle, extractedArtist)
        }

        val songUrl = attempts.distinctBy { it.query }.asSequence()
            .mapNotNull { attempt -> searchSongUrl(attempt.query, attempt.title, attempt.artist) }
            .firstOrNull() ?: return null

        val html = httpGet(songUrl)
        if (html.isNullOrBlank()) return null
        val lines = parseHtml(html)
        return lines.takeIf { it.isNotEmpty() }
    }

    /** Busca la pista en Genius y devuelve la URL de su página. */
    internal fun searchSongUrl(cleanTitle: String, cleanArtist: String): String? =
        searchSongUrl("$cleanArtist $cleanTitle".trim(), cleanTitle, cleanArtist)

    private fun searchSongUrl(query: String, targetTitle: String, targetArtist: String): String? {
        val url = "https://genius.com/api/search/multi?q=${URLEncoder.encode(query, "UTF-8")}"
        val body = httpGet(url) ?: return null
        return runCatching {
            val root = JSONObject(body).optJSONObject("response") ?: return null
            val sections = root.optJSONArray("sections") ?: return null
            val songSection = sections.objects().firstOrNull { it.stringOrNull("type") == "song" }
                ?: return null
            val candidates = songSection.optJSONArray("hits")?.objects().orEmpty()
                .mapNotNull { it.optJSONObject("result") }
            bestMatch(candidates, targetTitle, targetArtist)?.stringOrNull("url")
        }.getOrNull()
    }

    private fun bestMatch(
        candidates: List<JSONObject>,
        targetTitle: String,
        targetArtist: String,
    ): JSONObject? {
        if (candidates.isEmpty()) return null
        val normTitle = targetTitle.lowercase(Locale.ROOT)
        val normArtist = targetArtist.lowercase(Locale.ROOT)

        val scored = candidates.mapNotNull { item ->
            val title = item.stringOrNull("title")?.lowercase(Locale.ROOT) ?: ""
            val artist = item.stringOrNull("artist_names")?.lowercase(Locale.ROOT) ?: ""
            var score = 0

            val titleMatches = normTitle.isNotBlank() &&
                (title == normTitle || title.contains(normTitle) || normTitle.contains(title))
            val artistMatches = normArtist.isNotBlank() &&
                (artist == normArtist || artist.contains(normArtist) || normArtist.contains(artist))

            if (!titleMatches && !artistMatches) return@mapNotNull null

            if (title == normTitle) score += 50
            else if (titleMatches) score += 25

            if (artistMatches) {
                if (artist == normArtist) score += 40
                else score += 20
            }

            // Penализar traducciones, instrumentales y reseñas salvo que se pidan.
            val path = item.stringOrNull("path") ?: ""
            if (path.contains("translation", true) && !normTitle.contains("translation")) score -= 30
            if (path.contains("türkçe", true) || path.contains("polskie-tlumaczenie", true)) score -= 40
            if (path.contains("tracklist", true) || path.contains("album-art", true)) score -= 50

            if (score <= 0) return@mapNotNull null
            item to score
        }
        return scored.maxByOrNull { it.second }?.first
    }

    /** Extrae el texto de la página conservando estrofas y encabezados. */
    fun parseHtml(html: String): List<LyricLine> = runCatching { parseHtmlUnsafe(html) }
        .getOrDefault(emptyList())

    private fun parseHtmlUnsafe(html: String): List<LyricLine> {
        val doc = Jsoup.parse(html)

        // Genius moderno usa data-lyrics-container; las páginas viejas, div.lyrics.
        var containers = doc.select("div[data-lyrics-container=true]")
        if (containers.isEmpty()) containers = doc.select("div.lyrics")
        if (containers.isEmpty()) return emptyList()

        val fullText = StringBuilder()
        for (container in containers) {
            // Quitar encabezados, colaboradores, enlaces de traducción, botones.
            container.select(
                "[data-exclude-from-selection=true], " +
                    ".LyricsHeader__Container, .SongBioPreview__Container, " +
                    ".InreadAd__Container, button, script, style",
            ).remove()

            // <br> antes que nada se vuelve salto de línea explícito.
            container.select("br").forEach { it.replaceWith(TextNode("\n")) }
            container.select("p").forEach { it.prepend("\n") }

            val text = container.wholeText()
            if (text.isNotBlank()) fullText.append(text).append('\n')
        }

        val raw = fullText.toString()
        if (raw.isBlank()) return emptyList()
        return textToLyricLines(stripArtifacts(raw))
    }

    /** Rastros típicos de raspado: espacios especiales, promociones, "Embed". */
    fun stripArtifacts(raw: String): String = raw
        .replace('\u00A0', ' ')
        .replace('\u200B', ' ')
        .replace('\uFEFF', ' ')
        .replace(YOU_MIGHT_ALSO_LIKE, "")
        .trim()
        .replace(TRAILING_EMBED, "")
        .trim()

    /** Convierte el texto limpio en líneas; los huecos se vuelven líneas vacías. */
    fun textToLyricLines(text: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        var lastWasGap = false
        for (rawLine in text.lines()) {
            val line = rawLine.trim().replace(TRAILING_EMBED, "").trim()
            if (line.isEmpty()) {
                if (!lastWasGap && result.isNotEmpty()) {
                    result += LyricLine(timeMs = 0L, text = "")
                    lastWasGap = true
                }
            } else {
                result += LyricLine(timeMs = 0L, text = line)
                lastWasGap = false
            }
        }
        while (result.isNotEmpty() && result.first().isGap) result.removeAt(0)
        while (result.isNotEmpty() && result.last().isGap) result.removeAt(result.lastIndex)
        return result
    }

    private fun cleanQuery(text: String): String {
        val cleaned = text
            .replace(DECORATIVE_CHARS, " ")
            .replace(NOISE, " ")
            .replace(PRODUCER_TAGS, " ")
            .substringBefore(" | ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return cleaned.ifBlank { text.trim() }
    }

    private data class SearchAttempt(val query: String, val title: String, val artist: String)

    private fun httpGet(url: String): String? = runCatching {
        lyricsGetBrowser(
            url = url,
            accept = "text/html,application/xhtml+xml,application/xml;q=0.9,application/json,*/*;q=0.8",
        )
    }.getOrNull()

    private val TITLE_SEPARATOR = Regex("""\s*[-–—:]\s*""")
    private val DECORATIVE_CHARS = Regex("""[♪♫★☆【】《》「」~_]""")
    private val PRODUCER_TAGS = Regex("""(?i)\b(?:prod(?:uced)?\.?(?:\s+by)?)\s+.*$""")
    private val NOISE = Regex(
        """\s*[(\[]\s*(?:from|feat\.?|ft\.?|featuring|with|prod\.?|produced by|official|lyrical|video|audio|remix|music video|visualizer|mv|hd|4k|hq|full song)[^)\]]*[)\]]|""" +
            """\s*\b(?:official\s+(?:music\s+)?(?:video|audio)|lyrical(?:\s+video)?|full\s+song|4k\s+video|hd\s+video|music\s+video)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETED_CONTENT = Regex("""\s*[(\[].*?[)\]]""")
    private val NON_ALPHANUMERIC = Regex("""[^\p{L}\p{N}\s]""")
    private val YOU_MIGHT_ALSO_LIKE = Regex("""\d*You might also like""", RegexOption.IGNORE_CASE)
    private val TRAILING_EMBED = Regex("""\d*Embed\s*$""", RegexOption.IGNORE_CASE)
}
