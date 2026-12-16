package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * Una base de letras aportada por la comunidad, y la única fuente aquí cuyos
 * contenidos se contribuyen en vez de licenciarse.
 *
 * Ese es todo su carácter. Todas las demás fuentes son una ventana al catálogo
 * de alguien —el de Apple, el de Musixmatch, el de KuGou— y traen lo que ese
 * catálogo tenga. Ésta trae lo que la gente ha subido, lo que significa que de
 * vez en cuando tiene una pista que ninguna otra tiene, y significa que su
 * cobertura es fina y desigual en todo lo demás. Va baja en el orden por
 * defecto justo por eso.
 *
 * Cada entrada se vota, y la respuesta lo dice: un `score`, un `voteCount` y una
 * `confidence`. Nada de eso se actúa aquí. Un envío reciente es
 * `confidence: "low"` sin votos, así que rechazarlos rechazaría casi toda la
 * base, y la alternativa a una entrada poco votada es normalmente ninguna letra
 * en vez de mejores.
 *
 * Vuelven tres formas, y lo dice: TTML estilo Apple, LRC normal por línea, o
 * texto pelado sin tiempo.
 */
object Unison {

    private const val BASE = "https://unison.boidu.dev/lyrics"

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val url = BASE.toHttpUrl().newBuilder()
            .addQueryParameter("song", title)
            .addQueryParameter("artist", artist)
            .apply {
                if (!album.isNullOrBlank()) addQueryParameter("album", album)
                val seconds = durationMs / 1000
                if (seconds > 0) addQueryParameter("duration", seconds.toString())
            }
            .build()

        val body = lyricsGet(url.toString()) ?: return@withContext null
        val response = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        if (response.opt("success") != true) return@withContext null
        val data = response.optJSONObject("data") ?: return@withContext null
        linesOf(
            lyrics = data.stringOrNull("lyrics"),
            format = data.stringOrNull("format"),
            syncType = data.stringOrNull("syncType") ?: data.stringOrNull("sync_type"),
        )
    }

    /** Las tres formas, distinguidas por lo que la entrada dice ser. */
    fun linesOf(lyrics: String?, format: String?, syncType: String?): List<LyricLine>? {
        val text = lyrics?.takeIf { it.isNotBlank() } ?: return null
        val lines = when {
            format.equals(TTML, ignoreCase = true) -> TtmlLyrics.parse(text)
            syncType.equals(PLAIN, ignoreCase = true) -> plain(text)
            // Las marcas de palabra primero: el campo format sólo dice "lrc", y un
            // archivo enriquecido sigue siendo uno. [EnhancedLrc] vuelve vacío
            // cuando no hay marcas de palabra, que es la señal para caer hacia
            // abajo en vez de un fallo.
            else -> EnhancedLrc.parse(text).takeIf { it.isNotEmpty() } ?: LrcLib.parseLrc(text)
        }
        return lines.takeIf { it.isNotEmpty() }
    }

    /**
     * Letras sin tiempo: una línea cada una, todas marcadas a cero, que es como
     * toda fuente sin sincronizar aquí dice lo mismo — el panel lo lee como
     * palabras para desplazar a mano en vez de seguir.
     */
    private fun plain(text: String): List<LyricLine> = text.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { LyricLine(timeMs = 0, text = it) }
        .toList()

    private const val TTML = "ttml"
    private const val PLAIN = "plain"
}
