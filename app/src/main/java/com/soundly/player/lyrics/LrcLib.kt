package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/**
 * Letras de LRCLIB — una base de letras comunitaria, gratuita y sin clave.
 *
 * Dos llamadas: un `get` exacto por artista + título + duración, y un `search`
 * difuso cuando aquél falla (los títulos de YouTube Music llevan ruido "(From
 * ...)" y "| Official Video" que el endpoint exacto no casa). El resultado es
 * LRC sincronizado por línea `[mm:ss.xx]` — LRCLIB no tiene tiempo por palabra,
 * así que el resaltado es por línea.
 */
object LrcLib {

    private const val BASE = "https://lrclib.net/api"

    /** Letras sincronizadas para una pista, o null cuando no hay nada usable. */
    suspend fun lyrics(title: String, artist: String, durationMs: Long): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.clean()
            val cleanArtist = artist.clean()
            val seconds = (durationMs / 1000).toInt()

            val exact = runCatching { exactMatch(cleanTitle, cleanArtist, seconds) }.getOrNull()
            val synced = exact ?: runCatching { bestSearchHit(cleanTitle, cleanArtist, seconds) }
                .getOrNull()
            synced?.let(::parseLrc)?.takeIf { it.isNotEmpty() }
        }

    private fun exactMatch(title: String, artist: String, seconds: Int): String? {
        val url = "$BASE/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("duration", seconds.toString())
            .build()
        val body = lyricsGet(url.toString()) ?: return null
        return parseJsonOrNull(body)?.let { (it as? org.json.JSONObject)?.stringOrNull("syncedLyrics") }
    }

    /**
     * Fallback difuso. Prefiere la coincidencia más cercana en duración a lo que
     * de verdad se reproduce — la misma canción, distinta edición, si no
     * derivaría.
     */
    private fun bestSearchHit(title: String, artist: String, seconds: Int): String? {
        val url = "$BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .build()
        val body = lyricsGet(url.toString()) ?: return null
        val hits = parseJsonOrNull(body) as? org.json.JSONArray ?: return null
        return hits.objects()
            .filter { it.stringOrNull("syncedLyrics") != null }
            .minByOrNull { abs((it.doubleOrNull("duration") ?: 0.0) - seconds) }
            ?.stringOrNull("syncedLyrics")
    }

    /**
     * `[mm:ss.xx] palabras`. Las etiquetas de metadatos no llevan marca y caen
     * solas. Una marca sin palabras señala un silencio instrumental; se
     * conservan, pero sólo donde el silencio es lo bastante largo para valer la
     * pena — si no, la línea parpadearía entre dos frases cantadas. Una marca sin
     * nada tras ella cierra la última línea, así que siempre sobrevive.
     */
    fun parseLrc(lrc: String): List<LyricLine> {
        val all = lrc.lineSequence().mapNotNull { line ->
            val match = STAMP.find(line) ?: return@mapNotNull null
            val (minutes, seconds, fraction) = match.destructured
            // Dos dígitos son centésimas, tres son milésimas.
            val fractionMs = when (fraction.length) {
                2 -> fraction.toLong() * 10
                3 -> fraction.toLong()
                else -> 0L
            }
            val body = line.substring(match.range.last + 1)
            // Detecta el marcador RTL que escribía [toEnhancedLrc] en BitChord.
            val (text, alignment) = stripAlignmentMarker(body)
            LyricLine(
                timeMs = minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs,
                // Se quita en vez de reconstruirse desde los tramos de abajo: el
                // espaciado y la puntuación entre dos palabras pertenecen a la
                // línea, y volver a unirlas con espacios simples reescribiría en
                // silencio una línea que nunca los tuvo.
                text = text.replace(WORD_STAMP, "").trim(),
                words = parseWordRuns(text),
                alignment = alignment,
            )
        }.sortedBy { it.timeMs }.toList()

        val kept = all.filterIndexed { index, line ->
            if (!line.isGap) return@filterIndexed true
            // Una marca final cierra la última línea — ese es el outro.
            val next = all.getOrNull(index + 1) ?: return@filterIndexed true
            next.timeMs - line.timeMs >= MIN_GAP_MS
        }

        // Nada representa la intro — los archivos LRC arrancan en la primera
        // palabra cantada — así que se le da su propio silencio cuando es largo.
        val first = kept.firstOrNull() ?: return kept
        return if (!first.isGap && first.timeMs >= MIN_GAP_MS) {
            listOf(LyricLine(0L, "")) + kept
        } else {
            kept
        }
    }

    /**
     * Quita el marcador de alineación que escribía [toEnhancedLrc] y devuelve el
     * cuerpo limpio junto con la alineación recuperada.
     *
     * El marcador es `<R>` — un token con pinta de marca de palabra que nunca
     * aparece en la salida A2 genuina (las marcas de palabra usan `<mm:ss.xx>`, no
     * un `<R>` pelado). Va al principio mismo del cuerpo, antes de la primera
     * marca real.
     */
    private fun stripAlignmentMarker(body: String): Pair<String, LyricAlignment> {
        if (body.startsWith(ALIGNMENT_MARKER)) {
            return body.substringAfter(ALIGNMENT_MARKER) to LyricAlignment.End
        }
        return body to LyricAlignment.Start
    }

    private const val ALIGNMENT_MARKER = "<R>"

    /**
     * Los títulos de YouTube Music son ruidosos — "(From "Raees")", "| Official
     * Video", "(Lyrical)" — y LRCLIB casa con el nombre pelado de la canción.
     */
    private fun String.clean(): String = this
        .replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    /**
     * Los tramos `<mm:ss.xx>` de una línea "enriquecida" A2, como palabras.
     *
     * Cada tramo termina donde arranca el siguiente, por lo que una línea escrita
     * por [toEnhancedLrc] cierra con una marca desnuda: esa última no nombra
     * palabra, sólo dice dónde paró la anterior. Un tramo sin texto es por tanto
     * un terminador y no una palabra, aquí y en los archivos que producen otros
     * escritores A2.
     *
     * Vacío para una línea pelada, que es lo que mantiene honesto a
     * [LyricLine.isWordSynced] — una fuente sincronizada por línea sigue
     * sincronizada por línea a través de esto.
     */
    private fun parseWordRuns(body: String): List<LyricWord> {
        val marks = WORD_STAMP.findAll(body).toList()
        if (marks.isEmpty()) return emptyList()
        val runs = marks.mapIndexed { index, mark ->
            val until = marks.getOrNull(index + 1)?.range?.first ?: body.length
            msOf(mark) to body.substring(mark.range.last + 1, until)
        }
        // La marca del siguiente tramo es el fin de éste — incluso cuando ese
        // tramo es el terminador que cierra, que es lo único que le da un fin a la
        // última palabra de una línea. Un tramo sin espacio después es una sílaba
        // de una palabra que continúa, que es cómo [toEnhancedLrc] escribe una
        // palabra cuyas sílabas se marcaron aparte.
        return wordsFromRuns(
            runs.mapIndexed { index, (startMs, text) ->
                TimedRun(startMs, runs.getOrNull(index + 1)?.first ?: startMs, text)
            },
        )
    }

    private fun msOf(mark: MatchResult): Long {
        val (minutes, seconds, fraction) = mark.destructured
        val fractionMs = when (fraction.length) {
            2 -> fraction.toLong() * 10
            3 -> fraction.toLong()
            else -> 0L
        }
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
    }

    private val STAMP = Regex("""\[(\d{1,2}):(\d{2})[.:](\d{2,3})]""")
    private val WORD_STAMP = Regex("""<(\d{1,3}):(\d{2})[.:](\d{2,3})>""")
    private val NOISE = Regex(
        """\((?:from|feat\.?|official|lyrical|video|audio|remix)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )
}
