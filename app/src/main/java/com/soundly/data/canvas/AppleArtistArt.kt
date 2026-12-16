package com.soundly.data.canvas

import android.util.Log
import com.soundly.data.network.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * Lo que Apple Music muestra en lo alto de la página de un artista: una foto de
 * héroe, normalmente el logotipo del nombre dibujado encima como imagen aparte,
 * y para algunos artistas un vídeo en bucle que sustituye a la foto.
 *
 * [logoUrl] es un PNG transparente — el "texto personalizado" del artista — y es
 * null para la mayoría, que no tienen. [logoAspect] es su ancho entre su alto,
 * para poder dimensionarlo sin esperar a que la imagen decodifique. [videoUrl] es
 * una lista HLS, la carátula animada.
 *
 * [background] y [accent] son los colores que Apple da a la foto (ARGB), para
 * poder teñir la página sin decodificar la imagen para encontrarlos.
 */
data class AppleArtistArt(
    val heroUrl: String,
    val logoUrl: String?,
    val logoAspect: Float,
    val videoUrl: String?,
    val background: Int,
    val accent: Int,
    /** El color con el que Apple rellena el botón de reproducir; ausente en algunos. */
    val keyColor: Int?,
)

/**
 * Encuentra [AppleArtistArt] a partir sólo del nombre de un artista.
 *
 * Dos peticiones públicas y sin autenticación: la API de búsqueda de iTunes
 * convierte el nombre en un id de artista de Apple Music, y la propia página
 * music.apple.com lleva su arte de cabecera en el JSON que incrusta para
 * hidratar. Ese JSON no es una API que Apple publique, así que cada paso trata
 * cualquier sorpresa como "sin arte" — la miniatura que ya tiene Soundly siempre
 * está debajo.
 *
 * Una búsqueda devolverá encantada a otro artista, así que la respuesta sólo se
 * acepta cuando el nombre que Apple devuelve es el nombre que se pidió. La
 * mayoría no tiene logotipo; esos, y todos los fallos, se cachean para que
 * volver a la página no cueste nada.
 */
object AppleArtistArtRepository {

    private const val TAG = "AppleArtistArt"
    private const val CACHE_SIZE = 64
    private const val HERO_WIDTH = 1200
    private const val LOGO_WIDTH = 1000
    private const val NEGATIVE_TTL_MS = 10L * 60 * 1000L

    private class Entry(
        val art: AppleArtistArt?,
        val storedAtMs: Long = System.currentTimeMillis(),
    )

    private fun Entry.isExpired(now: Long = System.currentTimeMillis()): Boolean =
        art == null && (now - storedAtMs > NEGATIVE_TTL_MS)

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    private val _updates = MutableStateFlow(0)

    /**
     * Marca cada vez que una búsqueda se asienta. Quien pidió el arte no es lo
     * único que se tiñe con él, así que cualquiera que lea [cached] vuelve a
     * leerlo con esto.
     */
    val updates: StateFlow<Int> = _updates

    /**
     * Lo que ya se sabe de [artistName], sin pedir nada — null tanto para un
     * nombre nunca consultado como para uno del que ya se sabe que no hay nada,
     * que es lo mismo para quien sólo decide qué pintar primero.
     */
    fun cached(artistName: String): AppleArtistArt? {
        val key = artistName.normalized()
        return synchronized(cache) {
            val entry = cache[key] ?: return@synchronized null
            if (entry.isExpired()) {
                cache.remove(key)
                null
            } else {
                entry.art
            }
        }
    }

    /** El arte de cabecera de [artistName], o null cuando Apple no tiene. Nunca lanza. */
    suspend fun artFor(artistName: String): AppleArtistArt? {
        val key = artistName.normalized()
        if (key.isEmpty()) return null
        if (key == "unknown artist" || key == "unknownartist") return null
        synchronized(cache) {
            cache[key]?.let { entry ->
                if (entry.isExpired()) {
                    cache.remove(key)
                } else {
                    return entry.art
                }
            }
        }

        // Un null aquí es un tropiezo de red, no una respuesta: sólo un
        // resultado asentado —incluido un "no hay logotipo" genuino— merece
        // recordarse.
        val entry = withContext(Dispatchers.IO) {
            runSuspendCatching { lookup(artistName, key) }
                .onFailure { Log.d(TAG, "falló la búsqueda de $artistName: $it") }
                .getOrNull()
        } ?: return null
        synchronized(cache) { cache[key] = entry }
        _updates.update { it + 1 }
        return entry.art
    }

    private suspend fun lookup(artistName: String, key: String): Entry? {
        val search = get(
            "https://itunes.apple.com/search?term=${URLEncoder.encode(artistName, "UTF-8")}" +
                "&entity=musicArtist&limit=5",
        ) ?: return null
        val results = JSONObject(search).optJSONArray("results") ?: JSONArray()
        var page: String? = null
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            if (r.optString("artistName").normalized() == key) {
                // El enlace trae el slug del artista; el id pelado responde con
                // una redirección a él, un viaje más para la misma página.
                page = r.optString("artistLinkUrl").substringBefore('?').takeIf { it.isNotBlank() }
                    ?: r.optLong("artistId").takeIf { it > 0 }
                        ?.let { "https://music.apple.com/us/artist/$it" }
                break
            }
        }
        if (page == null) return Entry(null)

        val html = get(page) ?: return null
        return Entry(parse(html))
    }

    private fun parse(html: String): AppleArtistArt? {
        val marker = html.indexOf("id=\"serialized-server-data\"")
        if (marker < 0) return null
        val start = html.indexOf('>', marker) + 1
        val end = html.indexOf("</script>", start)
        if (start <= 0 || end < 0) return null
        val header = findHeader(
            JSONObject(html.substring(start, end).let { "{\"d\":$it}" }).get("d"),
        ) ?: return null

        // Ausente en la mayoría: la clave está y es null.
        val logo = header.optJSONObject("artistLogo")?.optJSONObject("dictionary")
        val hero = (header.optJSONObject("artwork") ?: header.optJSONObject("colorBackdropArtwork"))
            ?.optJSONObject("dictionary") ?: return null

        val logoW = logo?.optInt("width") ?: 0
        val logoH = logo?.optInt("height") ?: 0
        val heroW = hero.optInt("width").takeIf { it > 0 } ?: return null
        val heroH = hero.optInt("height").takeIf { it > 0 } ?: return null

        val heroUrl = hero.optString("url")
            .fill(HERO_WIDTH, (HERO_WIDTH.toLong() * heroH / heroW).toInt(), "jpg")
            ?: return null
        val logoUrl = if (logo != null && logoW > 0 && logoH > 0) {
            logo.optString("url")
                .fill(LOGO_WIDTH, (LOGO_WIDTH.toLong() * logoH / logoW).toInt(), "png")
        } else {
            null
        }
        val clip = header.optJSONObject("videoArtwork")?.optJSONObject("dictionary")
            ?.optJSONObject("motionArtistSquare1x1")
        val video = clip?.optString("video")?.takeIf { it.startsWith("http") }
        // El clip es otra imagen distinta de la fija, con sus propios colores —
        // la página tiene que casar con el que esté en pantalla.
        val colours = clip?.optJSONObject("previewFrame")?.takeIf { video != null } ?: hero
        val background = colours.optString("bgColor").toArgb()
            ?: hero.optString("bgColor").toArgb() ?: return null
        val accent = colours.optString("textColor1").toArgb() ?: background
        return AppleArtistArt(
            heroUrl = heroUrl,
            logoUrl = logoUrl,
            logoAspect = if (logoUrl != null) logoW.toFloat() / logoH else 1f,
            videoUrl = video,
            background = background,
            accent = accent,
            keyColor = header.optString("keyColor").toArgb(),
        )
    }

    /** El primer objeto en cualquier parte de [node] que tenga una clave `artistLogo`. */
    private fun findHeader(node: Any?): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has("artistLogo")) return node
                val keys = node.keys()
                while (keys.hasNext()) findHeader(node.opt(keys.next()))?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) {
                findHeader(node.opt(i))?.let { return it }
            }
        }
        return null
    }

    /** Los colores de Apple son seis dígitos hex sin prefijo. */
    private fun String.toArgb(): Int? =
        takeIf { it.length == 6 }?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }

    private fun String.fill(w: Int, h: Int, format: String): String? {
        if (isBlank() || !contains("{w}")) return null
        return replace("{w}", w.toString())
            .replace("{h}", h.toString())
            .replace("{c}", "bb")
            .replace("{f}", format)
    }

    private suspend fun get(url: String): String? =
        canvasGet(url, mapOf("User-Agent" to CANVAS_UA))

    /** Mayúsculas, acentos y puntuación no son lo que hace distintos a dos nombres. */
    private fun String.normalized(): String =
        java.text.Normalizer.normalize(lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .filter { it.isLetterOrDigit() }
}
