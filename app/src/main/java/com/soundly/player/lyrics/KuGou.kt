package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.Base64
import kotlin.math.abs
import kotlin.math.min

/**
 * Letras sincronizadas por línea desde los endpoints públicos de KuGou — un
 * catálogo chino que, además, guarda muchísimos temas en inglés e hindi que
 * las otras fuentes simplemente no tienen.
 *
 * Tres llamadas encadenadas sin autenticación: buscar la canción para obtener
 * su huella (`hash`), buscar candidatos de letra contra esa huella y descargar
 * la ganadora. La búsqueda por palabra clave (sin pasar por el hash) queda como
 * lo que recoge lo que las dos primeras se dejaron.
 */
object KuGou {

    private const val DURATION_TOLERANCE_SECONDS = 8

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val keyword = keyword(title, artist, album)
        val seconds = (durationMs / 1000).toInt()

        val candidate = searchSongs(keyword, seconds)?.firstNotNullOfOrNull { hash ->
            searchLyrics(hash = hash)?.firstOrNull()
        } ?: searchLyrics(keyword = keyword, seconds = seconds)?.firstOrNull()
            ?: return@withContext null

        val lrc = download(candidate.id, candidate.accesskey) ?: return@withContext null
        LrcLib.parseLrc(lrc).takeIf { it.isNotEmpty() }
    }

    /**
     * Los hashes que vale la pena probar, limitados a las versiones que quedan a
     * [DURATION_TOLERANCE_SECONDS] del tema que se reproduce — si no, el
     * primero de un título común es tan probable una cubierta como la grabación
     * buscada — y del más cercano al menos.
     */
    private fun searchSongs(keyword: Keyword, seconds: Int): List<String>? {
        val url = "https://mobileservice.kugou.com/api/v3/search/song".toHttpUrl().newBuilder()
            .addQueryParameter("version", "9108")
            .addQueryParameter("plat", "0")
            .addQueryParameter("pagesize", "8")
            .addQueryParameter("showtype", "0")
            .addQueryParameter("keyword", keyword.query)
            .build()
        val body = lyricsGet(url.toString()) ?: return null
        val response = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val info = response.optJSONObject("data")?.optJSONArray("info")?.objects().orEmpty()
        return info.mapNotNull { song ->
            val hash = song.stringOrNull("hash") ?: return@mapNotNull null
            hash to (song.longOrNull("duration") ?: -1L)
        }
            .filter { seconds <= 0 || abs(it.second - seconds) <= DURATION_TOLERANCE_SECONDS }
            .sortedBy { abs(it.second - seconds) }
            .map { it.first }
    }

    private fun searchLyrics(
        hash: String? = null,
        keyword: Keyword? = null,
        seconds: Int = -1,
    ): List<Candidate>? {
        val builder = "https://lyrics.kugou.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "pc")
        when {
            hash != null -> builder.addQueryParameter("hash", hash)
            keyword != null -> {
                builder.addQueryParameter("keyword", keyword.query)
                if (seconds > 0) builder.addQueryParameter("duration", (seconds * 1000).toString())
            }
            else -> return null
        }
        val body = lyricsGet(builder.build().toString()) ?: return null
        val response = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return response.optJSONArray("candidates")?.objects().orEmpty().mapNotNull { candidate ->
            val id = candidate.stringOrNull("id") ?: return@mapNotNull null
            val accessKey = candidate.stringOrNull("accesskey") ?: return@mapNotNull null
            Candidate(id, accessKey)
        }
    }

    private fun download(id: String, accessKey: String): String? {
        val url = "https://lyrics.kugou.com/download".toHttpUrl().newBuilder()
            .addQueryParameter("fmt", "lrc")
            .addQueryParameter("charset", "utf8")
            .addQueryParameter("client", "pc")
            .addQueryParameter("ver", "1")
            .addQueryParameter("id", id)
            .addQueryParameter("accesskey", accessKey)
            .build()
        val body = lyricsGet(url.toString()) ?: return null
        val content = runCatching { JSONObject(body) }.getOrNull()
            ?.stringOrNull("content") ?: return null
        val decoded = runCatching {
            Base64.getDecoder().decode(content).toString(Charsets.UTF_8)
        }.getOrNull() ?: return null
        return decoded.stripCredits()
    }

    private fun keyword(title: String, artist: String, album: String?) = Keyword(
        buildString {
            append(title.stripParenthetical())
            append(" - ")
            append(artist.stripParenthetical())
            if (!album.isNullOrBlank()) append(' ').append(album)
        },
    )

    private fun String.stripParenthetical(): String =
        replace(Regex("""[(（].*?[)）]"""), "").trim().ifBlank { this }

    /**
     * Los archivos de KuGou abren y cierran con líneas sin crédito — autor,
     * compositor, arreglista — con marca de tiempo real, que de otro modo se
     * cantarían como primera y última línea de la canción. Se corta igual que
     * el cliente de origen: de cada extremo hasta la primera/última línea con
     * forma de "etiqueta: valor", y sólo dentro de las primeras y últimas 30
     * para no tocar una letra legítica con dos puntos en medio de la canción.
     */
    private fun String.stripCredits(): String {
        val lines = lineSequence().filter { STAMPED.matches(it) }.toList()
        if (lines.isEmpty()) return ""
        val headLimit = min(30, lines.lastIndex)
        val headCut = (headLimit downTo 0).firstOrNull { CREDIT.matches(lines[it]) }?.let { it + 1 } ?: 0
        val body = lines.drop(headCut)
        val tailLimit = min(30, body.lastIndex)
        val tailCut = (0..tailLimit).firstOrNull { CREDIT.matches(body[body.lastIndex - it]) }?.let { it + 1 } ?: 0
        return body.dropLast(tailCut).joinToString("\n")
    }

    private val STAMPED = Regex("""\[\d{2}:\d{2}\.\d{2,3}].*""")
    private val CREDIT = Regex(""".+][^\[]+[:：].+""")

    private class Keyword(val query: String)

    private data class Candidate(val id: String, val accesskey: String)
}
