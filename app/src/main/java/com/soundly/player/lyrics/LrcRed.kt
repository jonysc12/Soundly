package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * lrc.red — TTML de Apple Music, por sílaba, archivado por ISRC.
 *
 * Cada documento vive en `https://lrc.red/s/{ISRC}.ttml`, así que una pista cuya
 * grabación ya se conoce cuesta una petición y no puede volver como la edición
 * equivocada. Ese es el caso habitual: [BiniLyrics] responde a sus búsquedas de
 * este mismo catálogo — su `lyricsUrl` apunta aquí — y [LyricsProviders] entrega
 * el ISRC que encuentra a cada fuente que pueda usarlo.
 *
 * Sin uno, la propia búsqueda de lrc.red (`/search.json?q=`) se consulta con el
 * título y el artista, y las coincidencias se emparejan aquí en vez de confiarse
 * en orden: la búsqueda es de texto libre y clasifica "Bohemian Rhapsody
 * (Operatic Section / 2011 A Cappella Mix)" por encima de la canción misma. Ver
 * [best].
 *
 * Las entradas sincronizadas por línea también son TTML (`lrc:timing="Line"`),
 * que [TtmlLyrics] ya lee, así que un parser cubre ambas. El `<audio
 * lyricOffset>` del propio documento se ignora, como en todo TTML de Apple aquí
 * — las marcas están escritas contra el audio del lanzamiento, que es lo que
 * suena.
 */
object LrcRed {

    private const val BASE = "https://lrc.red/"

    /**
     * Cuánto puede distar la duración de una coincidencia de la pista que suena.
     * YouTube informa segundos enteros, y lrc.red lista el remaster de 2011 de
     * "Bohemian Rhapsody" en 356.5 s contra 352.0 s del corte en vivo — lo
     * bastante cerca como para que las palabras de versión en [best] tengan que
     * hacer casi todo el trabajo, no esto.
     */
    private const val DURATION_TOLERANCE_SECONDS = 3.0

    /** `CC-XXX-YY-NNNNN` sin los guiones — y nada más entra en una ruta. */
    private val ISRC = Regex("""[A-Z]{2}[A-Z0-9]{3}\d{7}""")

    fun documentUrl(isrc: String): String? =
        isrc.trim().uppercase(Locale.ROOT).takeIf { ISRC.matches(it) }?.let { "${BASE}s/$it.ttml" }

    /**
     * [get] es cómo se busca el documento; [LyricsProviders] pasa uno que comparte
     * la descarga con [BiniLyrics], que quiere exactamente el mismo archivo.
     */
    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        isrc: String? = null,
        get: suspend (String) -> String? = { lyricsGet(it) },
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val known = isrc?.let(::documentUrl)
        if (known != null) document(known, get)?.let { return@withContext it }

        // Una grabación conocida que lrc.red no tiene —la etiqueta de un archivo
        // local nombrando un lanzamiento que nunca indexó— igual recibe una
        // búsqueda: la misma canción se cataloga a menudo bajo el código de un
        // lanzamiento hermano.
        val hit = search(title, artist, durationMs) ?: return@withContext null
        val found = hit.isrc?.let(::documentUrl)?.takeIf { it != known } ?: return@withContext null
        document(found, get)
    }

    private suspend fun document(url: String, get: suspend (String) -> String?): List<LyricLine>? =
        get(url)?.let(TtmlLyrics::parse)?.takeIf { it.isNotEmpty() }

    private fun search(title: String, artist: String, durationMs: Long): Hit? {
        val url = "${BASE}search.json".toHttpUrl().newBuilder()
            .addQueryParameter("q", "$title $artist".trim())
            .build()
        val body = lyricsGet(url.toString()) ?: return null
        val hits = runCatching {
            val root = JSONObject(body)
            root.optJSONArray("hits")?.objects()?.map { it.toHit() }
        }.getOrNull() ?: return null
        return best(hits, title, artist, durationMs)
    }

    /**
     * La coincidencia que es esta grabación, o null si ninguna lo es con
     * seguridad.
     *
     * Un fallo aquí es recuperable — las fuentes tras ésta tienen su turno — y
     * las palabras equivocadas desplazándose en tiempo con la canción correcta no
     * lo es, así que cada prueba es un requisito y no una puntuación:
     *
     *  - el título, fuera de sus corchetes y de cualquier sufijo " - ", es el
     *    mismo;
     *  - las palabras en esos corchetes que nombran una grabación distinta
     *    ([VERSION_WORDS]: live, remix, acoustic…) son las mismas en ambos lados —
     *    "Remastered" y "From 'Aashiqui 2'" no cuentan;
     *  - al menos un artista acreditado se comparte;
     *  - la duración está dentro de [DURATION_TOLERANCE_SECONDS], cuando ambas se
     *    conocen.
     *
     * De las que pasan, gana la más cercana en duración, y el propio rango de la
     * búsqueda rompe el empate.
     */
    fun best(hits: List<Hit>, title: String, artist: String, durationMs: Long): Hit? {
        val wantedTitle = coreOf(title)
        val wantedVersion = versionOf(title)
        val wantedArtists = artistsOf(artist)
        val seconds = durationMs / 1000.0

        fun distance(hit: Hit): Double =
            if (durationMs > 0 && hit.duration != null) abs(hit.duration - seconds) else 0.0

        return hits
            .filter { hit ->
                val name = hit.title ?: return@filter false
                hit.isrc?.let(::documentUrl) != null &&
                    coreOf(name) == wantedTitle &&
                    versionOf(name) == wantedVersion &&
                    (wantedArtists.isEmpty() || artistsOf(hit.artist.orEmpty()).any { it in wantedArtists }) &&
                    distance(hit) <= DURATION_TOLERANCE_SECONDS
            }
            .minByOrNull(::distance)
    }

    /** "Song (Live) - 2011 Remaster" → "song". */
    private fun coreOf(title: String): String =
        normalized(title.replace(BRACKETED, " ").substringBefore(" - "))
            .ifEmpty { normalized(title) }

    /** Las palabras de versión en las partes que [coreOf] descarta. */
    private fun versionOf(title: String): Set<String> {
        val extras = BRACKETED.findAll(title).joinToString(" ") { it.value } +
            " " + title.substringAfter(" - ", "")
        return normalized(extras).split(' ').filter { it in VERSION_WORDS }.toSet()
    }

    private fun artistsOf(artist: String): Set<String> =
        artist.split(ARTIST_SEPARATORS).map(::normalized).filter { it.isNotEmpty() }.toSet()

    /** Minúsculas, sin acentos ("ROSÉ" es "rose"), y sólo letras y dígitos. */
    private fun normalized(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            .map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .replace(WHITESPACE, " ")
            .trim()

    private val BRACKETED = Regex("""[(\[][^)\]]*[)\]]""")
    private val COMBINING_MARKS = Regex("""\p{Mn}+""")
    private val WHITESPACE = Regex("""\s+""")
    private val ARTIST_SEPARATORS = Regex(
        """\s*(?:,|&|;|/|\s+and\s+|\s+x\s+|\s+with\s+|\s+feat\.?\s+|\s+ft\.?\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )

    /** Palabras entre corchetes que la vuelven una grabación distinta, no un sello. */
    private val VERSION_WORDS = setOf(
        "live", "remix", "remixed", "mix", "acoustic", "unplugged", "instrumental",
        "karaoke", "cappella", "acapella", "demo", "edit", "version", "cover",
        "sped", "slowed", "reverb", "nightcore", "lofi", "orchestral", "extended",
    )

    data class Hit(
        val isrc: String? = null,
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val year: Int? = null,
        /** Segundos, fraccionarios. */
        val duration: Double? = null,
    )

    private fun JSONObject.toHit(): Hit = Hit(
        isrc = stringOrNull("isrc"),
        title = stringOrNull("title"),
        artist = stringOrNull("artist"),
        album = stringOrNull("album"),
        year = longOrNull("year")?.toInt(),
        duration = doubleOrNull("duration"),
    )
}
