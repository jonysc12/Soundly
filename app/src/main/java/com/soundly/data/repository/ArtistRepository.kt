package com.soundly.data.repository

import android.util.LruCache
import com.soundly.data.network.HttpTransport.awaitTextResponse
import com.soundly.data.network.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class ScrapedArtist(
    val name: String,
    val imageUrl: String?,
    val bio: String
)

/**
 * La foto y la biografía que acompañan a un artista en su página.
 *
 * Wikipedia es la fuente: su API pública responde sin clave ni JavaScript, y su
 * resumen de introducción ya trae texto redactado y la imagen principal. Antes
 * se raspaba Last.fm, pero hoy contesta con una página que exige JavaScript y su
 * único párrafo legible es "Please enable JavaScript to proceed" — eso era lo
 * que se colaba como biografía.
 *
 * Se busca primero en el idioma del dispositivo (la biografía llega en el
 * idioma del usuario cuando existe) y, si esa Wikipedia no tiene al artista, se
 * reintenta en inglés. Cualquier sorpresa —sin resultados, sin red, sin página—
 * devuelve null y la sección de biografía simplemente no se dibuja.
 */
@Singleton
class ArtistRepository @Inject constructor(
    baseHttpClient: OkHttpClient,
) {

    private data class CachedArtist(
        val value: ScrapedArtist?,
        val storedAtMs: Long,
    )

    private val cache = LruCache<String, CachedArtist>(64)

    private val client = baseHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * Consulta únicamente la caché en memoria (0ms, sin red).
     * Devuelve `Pair(hit, value)` para distinguir entre "no consultado" y "no encontrado".
     */
    fun getCachedArtistInfo(artistName: String): Pair<Boolean, ScrapedArtist?> {
        val key = artistName.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return true to null
        val entry = synchronized(cache) { cache.get(key) } ?: return false to null
        if (System.currentTimeMillis() - entry.storedAtMs > CACHE_TTL_MS) {
            synchronized(cache) { cache.remove(key) }
            return false to null
        }
        return true to entry.value
    }

    suspend fun getArtistInfo(artistName: String): ScrapedArtist? = withContext(Dispatchers.IO) {
        val name = artistName.trim()
        if (name.isEmpty()) return@withContext null

        val (hit, cached) = getCachedArtistInfo(name)
        if (hit) return@withContext cached

        val deviceLanguage = Locale.getDefault().language.lowercase(Locale.ROOT)
            .takeIf { it.length in 2..3 } ?: "en"
        var found: ScrapedArtist? = null
        for (language in listOf(deviceLanguage, "en").distinct()) {
            val result = search(language, name)
            if (result != null) {
                found = result
                break
            }
        }
        val key = name.lowercase(Locale.ROOT)
        synchronized(cache) {
            cache.put(key, CachedArtist(found, System.currentTimeMillis()))
        }
        found
    }

    private suspend fun search(language: String, artistName: String): ScrapedArtist? {
        val url = "https://$language.wikipedia.org/w/api.php?action=query&generator=search" +
            "&gsrsearch=${URLEncoder.encode(artistName, "UTF-8")}&gsrlimit=6" +
            "&prop=pageimages%7Cextracts&exintro=1&explaintext=1" +
            "&piprop=thumbnail%7Coriginal&pithumbsize=900&pilicense=any&format=json&formatversion=2"
        val body = get(url) ?: return null
        val pages = JSONObject(body).optJSONObject("query")?.optJSONArray("pages") ?: return null

        // El resultado más arriba en la búsqueda suele ser el artista; se
        // descartan los que se delatan como canción, álbum o película.
        val candidates = (0 until pages.length())
            .mapNotNull { pages.optJSONObject(it) }
            .filter { isArtistPage(it) }
            .sortedBy { it.optInt("index", Int.MAX_VALUE) }

        val wanted = artistName.normalized()
        val chosen = candidates.firstOrNull { it.optString("title").normalized() == wanted }
            ?: candidates.firstOrNull()
            ?: return null

        val extract = chosen.optString("extract").cleanText().take(MAX_BIO_LENGTH)
        if (extract.isEmpty()) return null

        val imageUrl = (chosen.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.startsWith("http") }
            ?: chosen.optJSONObject("original")?.optString("source")?.takeIf { it.startsWith("http") })

        return ScrapedArtist(name = artistName, imageUrl = imageUrl, bio = extract)
    }

    /** `false` para páginas de canciones, álbumes, películas y otras obras. */
    private fun isArtistPage(page: JSONObject): Boolean {
        val title = page.optString("title")
        if (title.startsWith("Anexo:", true) || title.startsWith("List of", true)) return false
        if (WORK_TITLE.containsMatchIn(title)) return false

        val lead = page.optString("extract").take(160)
        if (WORK_LEAD.containsMatchIn(lead)) return false
        return true
    }

    private fun String.cleanText(): String = replace("\u200B", "")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun String.normalized(): String =
        java.text.Normalizer.normalize(lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .filter { it.isLetterOrDigit() }

    private suspend fun get(url: String): String? = runSuspendCatching {
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val response = client.awaitTextResponse(request)
        if (response.isSuccessful) response.body else null
    }.getOrNull()

    private companion object {
        const val CACHE_TTL_MS = 30 * 60 * 1000L
        const val MAX_BIO_LENGTH = 4000

        const val USER_AGENT =
            "Soundly/1.0 (https://github.com/soundly; contact@soundly.app)"

        val WORK_TITLE = Regex(
            "\\((canci[oó]n|cancion|song|sencillo|single|[aá]lbum|album|banda sonora|soundtrack|" +
                "pel[ií]cula|film|serie|telenovela)[^)]*\\)",
            RegexOption.IGNORE_CASE
        )

        val WORK_LEAD = Regex(
            "es (una|un) (canci[oó]n|sencillo|[aá]lbum|disco|obra)|" +
                "is (a|an|the) (song|single|album|soundtrack)|^«",
            RegexOption.IGNORE_CASE
        )
    }
}
