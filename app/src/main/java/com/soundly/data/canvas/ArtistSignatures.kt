package com.soundly.data.canvas

import android.util.Log
import com.soundly.data.network.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * Una firma manuscrita de un artista, servida por una API de firmas que el
 * usuario configura (ver https://github.com/itsmeadarsh2008/artist-signature).
 *
 * Secundaria a [AppleArtistArt.logoUrl]: el logotipo de Apple es arte tipográfico
 * para el nombre del artista, mientras que esto es tinta — una tira panorámica
 * que se lee mejor pequeña y centrada que como reemplazo del nombre. Null cuando
 * el proveedor no está configurado, el artista no tiene firma, o el nombre es
 * ambiguo (la API devuelve `matches[]` en vez de adivinar).
 *
 * [imageUrl] es la URL servida cuando existe, si no el `original_url` del
 * proveedor. [aspect] es ancho entre alto, para dimensionar sin decodificar.
 */
data class ArtistSignature(
    val imageUrl: String,
    val aspect: Float,
    /** Formato en minúsculas (`svg`, `png`, …); "" cuando se desconoce. */
    val format: String = "",
)

/**
 * Búsqueda por nombre contra una URL base configurable, con el mismo contrato
 * que [AppleArtistArtRepository]: caché LRU en memoria, nunca lanza, y `null`
 * para "nada se sabe" (nunca consultado y sabido-que-no-hay se leen igual para
 * quien decide qué pintar primero).
 */
object ArtistSignatureRepository {

    private const val TAG = "ArtistSignature"
    private const val CACHE_SIZE = 64
    private const val NEGATIVE_TTL_MS = 10L * 60 * 1000L
    const val MAX_BASE_URL_LENGTH = 500

    private class Entry(
        val signature: ArtistSignature?,
        val storedAtMs: Long = System.currentTimeMillis(),
    )

    private fun Entry.isExpired(now: Long = System.currentTimeMillis()): Boolean =
        signature == null && (now - storedAtMs > NEGATIVE_TTL_MS)

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    private val _updates = MutableStateFlow(0)

    /** Marca cada vez que una búsqueda se asienta, para que las cabeceras vuelvan a leer [cached]. */
    val updates: StateFlow<Int> = _updates

    /** Recortada, sin barra final, o "" cuando está en blanco. */
    fun normalizeBaseUrl(raw: String): String =
        raw.trim().trimEnd('/').take(MAX_BASE_URL_LENGTH)

    /** Sólo se piden URLs http(s). En blanco, nunca. */
    fun isValidBaseUrl(baseUrl: String): Boolean {
        val base = normalizeBaseUrl(baseUrl)
        if (base.isEmpty()) return false
        return base.startsWith("http://") || base.startsWith("https://")
    }

    /** Base efectiva, o null cuando el proveedor está apagado/sin configurar. */
    fun effectiveBaseUrl(enabled: Boolean, baseUrl: String): String? {
        if (!enabled) return null
        val base = normalizeBaseUrl(baseUrl)
        return base.takeIf { isValidBaseUrl(it) }
    }

    fun cached(artistName: String, baseUrl: String?): ArtistSignature? {
        if (baseUrl.isNullOrEmpty()) return null
        val key = cacheKey(artistName, baseUrl) ?: return null
        return synchronized(cache) {
            val entry = cache[key] ?: return@synchronized null
            if (entry.isExpired()) {
                cache.remove(key)
                null
            } else {
                entry.signature
            }
        }
    }

    /** La mejor firma para [artistName], o null. Nunca lanza. */
    suspend fun signatureFor(artistName: String, baseUrl: String?): ArtistSignature? {
        if (baseUrl.isNullOrEmpty()) return null
        val key = cacheKey(artistName, baseUrl) ?: return null
        synchronized(cache) {
            cache[key]?.let { entry ->
                if (entry.isExpired()) {
                    cache.remove(key)
                } else {
                    Log.d(TAG, "acierto de caché para $artistName: ${entry.signature?.imageUrl}")
                    return entry.signature
                }
            }
        }

        val entry = withContext(Dispatchers.IO) {
            runSuspendCatching { lookup(artistName, baseUrl) }
                .onFailure { Log.d(TAG, "falló la búsqueda de $artistName: $it") }
                .getOrNull()
        } ?: return null
        Log.d(TAG, "asentado para $artistName: ${entry.signature?.imageUrl}")
        synchronized(cache) { cache[key] = entry }
        _updates.update { it + 1 }
        return entry.signature
    }

    /** Olvida todo, por ejemplo tras cambiar la URL base. */
    fun clear() {
        synchronized(cache) { cache.clear() }
        _updates.update { it + 1 }
    }

    /** `true` cuando `GET base/v1/health` responde 2xx. Nunca lanza. */
    suspend fun checkHealth(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val base = normalizeBaseUrl(baseUrl)
            if (!isValidBaseUrl(base)) return@runSuspendCatching false
            val request = Request.Builder().url("$base/v1/health").get().build()
            canvasCall(request).first in 200..299
        }.getOrDefault(false)
    }

    private fun cacheKey(artistName: String, baseUrl: String): String? {
        val name = artistName.normalized()
        if (name.isEmpty()) return null
        return "${normalizeBaseUrl(baseUrl)}\n$name"
    }

    private suspend fun lookup(artistName: String, baseUrl: String): Entry? {
        val base = normalizeBaseUrl(baseUrl)
        if (!isValidBaseUrl(base)) return Entry(null)
        val url = "$base/v1/signatures?artist=${URLEncoder.encode(artistName, "UTF-8")}"
        val body = canvasGet(url) ?: return null
        return Entry(parse(body))
    }

    /**
     * Tolerante con las dos formas que la API ha documentado: `asset` como
     * objeto con `url` o como cadena pelada, y los `url` / `original_url` de
     * nivel superior heredados. Una respuesta con `matches[]` (nombre ambiguo)
     * se lee como null.
     *
     * Cuando existen varias firmas gana la mejor en vez de la primera que
     * aparezca — mismo orden que el `best()` del servidor: licencia
     * redistribuible, luego formato SVG, luego estado de verificación, luego un
     * bonus panorámico (las imágenes anchas suelen ser líneas de firma completas;
     * los lienzos cuadrados a menudo son fragmentos).
     */
    internal fun parse(body: String): ArtistSignature? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (!root.has("signatures") && root.has("matches")) return null
        val signatures = root.optJSONArray("signatures") ?: return null
        var best: ArtistSignature? = null
        var bestScore = Int.MIN_VALUE
        var bestArea = -1L
        for (i in 0 until signatures.length()) {
            val sig = signatures.optJSONObject(i) ?: continue
            val url = extractUrl(sig) ?: continue
            val score = rank(sig, url)
            // La resolución sólo desempata: un ráster más grande del mismo rango
            // se escala menos en la cabecera.
            val area = extractArea(sig)
            if (best == null || score > bestScore || (score == bestScore && area > bestArea)) {
                bestScore = score
                bestArea = area
                best = ArtistSignature(
                    imageUrl = url,
                    aspect = extractAspect(sig),
                    format = extractFormat(sig, url),
                )
            }
        }
        return best
    }

    private fun extractFormat(sig: JSONObject, url: String): String {
        sig.optJSONObject("asset")?.optString("format")?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotBlank() }?.let { return it }
        sig.optString("format").lowercase(Locale.ROOT)
            .takeIf { it.isNotBlank() }?.let { return it }
        return url.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
    }

    private fun rank(sig: JSONObject, url: String): Int {
        val status = sig.optJSONObject("license")?.optString("status").orEmpty()
            .lowercase(Locale.ROOT)
        val license = when (status) {
            "known" -> 2
            "requires_review" -> 1
            else -> 0
        }
        val formatScore = when (extractFormat(sig, url)) {
            "svg" -> 2
            "png" -> 1
            else -> 0
        }
        val verification = sig.optString("verification").lowercase(Locale.ROOT)
        val verificationScore = when (verification) {
            "artist_verified" -> 3
            "verified" -> 2
            "unverified" -> 1
            else -> 0
        }
        val panoramic = if (extractAspect(sig) >= 1.4f) 1 else 0
        return license * 1000 + formatScore * 100 + verificationScore * 10 + panoramic
    }

    private fun extractUrl(sig: JSONObject): String? {
        sig.optJSONObject("asset")?.optString("url")?.takeIf { it.startsWith("http") }?.let { return it }
        // Algunas compilaciones sirven el espejo como asset en cadena pelada.
        sig.optString("asset").takeIf { it.startsWith("http") }?.let { return it }
        sig.optString("url").takeIf { it.startsWith("http") }?.let { return it }
        sig.optString("original_url").takeIf { it.startsWith("http") }?.let { return it }
        sig.optString("originalUrl").takeIf { it.startsWith("http") }?.let { return it }
        return null
    }

    private fun extractAspect(sig: JSONObject): Float {
        val asset = sig.optJSONObject("asset")
        val w = sig.optInt("width").takeIf { it > 0 }
            ?: asset?.optInt("width")?.takeIf { it > 0 }
        val h = sig.optInt("height").takeIf { it > 0 }
            ?: asset?.optInt("height")?.takeIf { it > 0 }
        return if (w != null && h != null && h > 0) w.toFloat() / h else 2.5f
    }

    private fun extractArea(sig: JSONObject): Long {
        val asset = sig.optJSONObject("asset")
        val w = sig.optInt("width").takeIf { it > 0 }
            ?: asset?.optInt("width")?.takeIf { it > 0 } ?: return 0
        val h = sig.optInt("height").takeIf { it > 0 }
            ?: asset?.optInt("height")?.takeIf { it > 0 } ?: return 0
        return w.toLong() * h
    }

    /** El mismo plegado que la búsqueda de Apple: caja, acentos y puntuación no identifican. */
    private fun String.normalized(): String =
        java.text.Normalizer.normalize(lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .filter { it.isLetterOrDigit() }
}
