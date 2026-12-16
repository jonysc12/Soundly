package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * Otra vez TTML de Apple Music, de un tercer host — y el único aquí que
 * responderá a una grabación en vez de a un nombre.
 *
 * El catálogo es el mismo que sirve [BetterLyrics]; en una pista que ambos
 * tienen, los documentos vuelven idénticos byte a byte. Lo que añade es un
 * emparejador distinto sobre ese catálogo, que no es poco — encuentra pistas que
 * [BetterLyrics] falla, sobre todo fuera de los lanzamientos en inglés — y, más
 * importante, un índice por ISRC.
 *
 * ### Por qué importa el ISRC
 *
 * Todas las demás fuentes aquí se piden por un título, un artista y una
 * duración, y esperan. "Dracula" de Tame Impala existe como single de 205
 * segundos y como corte de álbum de 206, con palabras distintas en sitios, y
 * nada en un match difuso los distingue con fiabilidad. Un ISRC nombra una
 * grabación y sólo esa grabación, así que una búsqueda que tiene uno no puede
 * volver con la edición equivocada.
 *
 * Una búsqueda aquí también *informa* del ISRC de lo que emparejó, que es de
 * donde [LyricsProviders] obtiene uno para entregar a las fuentes que pueden
 * usarlo. Ese es todo el arreglo: esto pregunta por nombre una vez, y todo lo
 * posterior puede preguntar por grabación.
 */
object BiniLyrics {

    private const val BASE = "https://lyrics-api.binimum.org/"

    /** Letras, y el ISRC de la grabación con la que se emparejaron. */
    data class Match(val isrc: String?, val lines: List<LyricLine>)

    /**
     * Qué grabación es ésta, sin buscar sus palabras.
     *
     * La búsqueda es pequeña —unos cientos de bytes— y es la única petición que
     * hace cualquier fuente aquí cuya respuesta sea útil a las *otras* fuentes.
     * [LyricsProviders] la corre por su cuenta, antes de pedir letras a nadie,
     * para que todo lo de abajo pueda nombrar la grabación en vez de describirla.
     */
    internal suspend fun identify(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        isrc: String? = null,
    ): Hit? = withContext(Dispatchers.IO) {
        val url = BASE.toHttpUrl().newBuilder()
            .apply {
                if (!isrc.isNullOrBlank()) {
                    // Nada más merece enviarse: la grabación está nombrada, y un
                    // título junto a ella sólo podría contradecirla.
                    addQueryParameter("isrc", isrc)
                } else {
                    addQueryParameter("track", title)
                    addQueryParameter("artist", artist)
                    if (!album.isNullOrBlank()) addQueryParameter("album", album)
                    val seconds = durationMs / 1000
                    if (seconds > 0) addQueryParameter("duration", seconds.toString())
                }
            }
            .build()

        // Un fallo es un 404 aquí en vez de un conjunto vacío, que [lyricsGet] ya
        // convierte en un null.
        val body = lyricsGet(url.toString()) ?: return@withContext null
        val response = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        response.optJSONArray("results")?.objects()?.firstOrNull()?.toHit()
    }

    /**
     * El documento que una búsqueda ya encontró, descargado y parseado. Ahora son
     * archivos de [LrcRed], así que [LyricsProviders] pasa un [get] que comparte
     * la descarga entre las dos.
     */
    suspend fun lyricsFor(
        hit: Hit,
        get: suspend (String) -> String? = { lyricsGet(it) },
    ): Match? = withContext(Dispatchers.IO) {
        val document = hit.lyricsUrl?.takeIf { it.isNotBlank() } ?: return@withContext null
        val ttml = get(document) ?: return@withContext null
        val lines = TtmlLyrics.parse(ttml).takeIf { it.isNotEmpty() } ?: return@withContext null
        Match(hit.isrc?.takeIf { it.isNotBlank() }, lines)
    }

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        isrc: String? = null,
        get: suspend (String) -> String? = { lyricsGet(it) },
    ): Match? = identify(title, artist, durationMs, album, isrc)?.let { lyricsFor(it, get) }

    data class Hit(
        val trackName: String? = null,
        val artistName: String? = null,
        val albumName: String? = null,
        val duration: Int? = null,
        val isrc: String? = null,
        /** `word` o `line`; el documento mismo es la autoridad. */
        val timingType: String? = null,
        val lyricsUrl: String? = null,
    )

    private fun JSONObject.toHit(): Hit = Hit(
        trackName = stringOrNull("track_name"),
        artistName = stringOrNull("artist_name"),
        albumName = stringOrNull("album_name"),
        duration = longOrNull("duration")?.toInt(),
        isrc = stringOrNull("isrc"),
        timingType = stringOrNull("timing_type"),
        lyricsUrl = stringOrNull("lyricsUrl") ?: stringOrNull("lyrics_url"),
    )
}
