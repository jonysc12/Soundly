package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.abs

/**
 * Letras de la base comunitaria de SimpMusic, con llave el id del video de
 * YouTube.
 *
 * Esa llave es lo que la hace valer: todos los demás proveedores emparejan por
 * título y artista y pueden devolver la edición equivocada de la misma canción,
 * que se desfasa un estribillo adentro. Éste está buscando exactamente el tema
 * que se está reproduciendo.
 *
 * Dos advertencias vistas en vivo: el host bloquea algunas regiones del todo,
 * contestando 403 con un cuerpo "Access denied from your region" en vez de un
 * error de red — un fallo aquí puede ser permanente para cierto usuario, y la
 * cadena tiene que seguir más allá — y el rich sync llega escapado en HTML (ver
 * [EnhancedLrc.decodeEntities]).
 */
object SimpMusicLyrics {

    private const val BASE = "https://api-lyrics.simpmusic.org/v1/"

    /** Margen de duración cuando la base guarda varias ediciones de un video. */
    private const val DURATION_TOLERANCE_SECONDS = 10

    suspend fun lyrics(videoId: String, durationMs: Long): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            if (videoId.isBlank()) return@withContext null
            val body = lyricsGet(BASE + videoId) ?: return@withContext null
            val response = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
            if (response.opt("success") != true) return@withContext null

            val seconds = (durationMs / 1000).toInt()
            val tracks = response.optJSONArray("data")?.objects().orEmpty()
            val track = tracks
                .filter { seconds <= 0 || abs((it.longOrNull("duration") ?: 0L) - seconds) <= DURATION_TOLERANCE_SECONDS }
                .minByOrNull { abs((it.longOrNull("duration") ?: 0L) - seconds) }
                ?: return@withContext null

            // Tiempo por palabra primero: una respuesta por línea de aquí no es
            // mejor que la de LRCLIB, pero sigue siendo mejor que nada.
            track.stringOrNull("richSyncLyrics")
                ?.takeIf { it.isNotBlank() }
                ?.let { EnhancedLrc.parse(it) }
                ?.takeIf { it.isNotEmpty() }
                ?: track.stringOrNull("syncedLyrics")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { LrcLib.parseLrc(it) }
                    ?.takeIf { it.isNotEmpty() }
        }
}
