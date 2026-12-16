package com.soundly.data.canvas

import com.soundly.data.network.HttpTransport
import com.soundly.data.network.HttpTransport.awaitTextResponse
import com.soundly.data.network.runSuspendCatching
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Un GET en texto plano que devuelve el cuerpo, o null ante cualquier cosa que
 * no sea un 2xx o que lance. El canvas es decoración: ningún fallo de un
 * proveedor puede llegar al llamante, y ninguno de estos hosts es nuestro.
 */
internal suspend fun canvasGet(url: String, headers: Map<String, String> = emptyMap()): String? {
    val request = Request.Builder().url(url).apply {
        headers.forEach { (name, value) -> header(name, value) }
    }.build()
    return runSuspendCatching {
        val response = canvasClient.awaitTextResponse(request)
        if (response.isSuccessful) response.body else null
    }.getOrNull()
}

/**
 * Ejecuta una petición ya construida y devuelve el código junto al cuerpo — para
 * quien necesita cabeceras que no encajan en un mapa, como el bearer de Apple.
 */
internal suspend fun canvasCall(request: Request): Pair<Int, String?> = runSuspendCatching {
    val response = canvasClient.awaitTextResponse(request)
    response.code to if (response.isSuccessful) response.body else null
}.getOrDefault(-1 to null)

/** El User-Agent de navegador que esperan estos endpoints de catálogo; con otro responden 403. */
internal const val CANVAS_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/122.0.0.0 Safari/537.36"

// El scraping del token de Apple descarga el bundle JS del reproductor web, que
// es grande; de ahí un margen bastante más amplio que el de una búsqueda JSON.
private const val CANVAS_TIMEOUT_SECONDS = 15L

private val canvasClient: OkHttpClient by lazy {
    HttpTransport.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(CANVAS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(CANVAS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

// ---------------------------------------------------------------------------
// Cliente para los clips de vídeo
// ---------------------------------------------------------------------------

/**
 * Cliente OkHttp dedicado a los clips del canvas. Sólo es transporte.
 *
 * El almacenamiento en disco de los clips lo lleva [CanvasCache], que es un
 * `CacheDataSource` de Media3; una caché de OkHttp aquí no serviría y además
 * estorbaría, porque ExoPlayer pide rangos y el bucle depende de volver a leer
 * exactamente los mismos bytes.
 */
internal val canvasVideoClient: OkHttpClient by lazy {
    HttpTransport.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()
}

// ---------------------------------------------------------------------------
// Ayudas JSON (org.json, como el resto de Soundly)
// ---------------------------------------------------------------------------

/** El objeto JSON del texto, o null si está malformado o no es un objeto. */
internal fun canvasJsonObject(body: String): JSONObject? = runCatching { JSONObject(body) }.getOrNull()

/** El texto no vacío de [key], o null. */
internal fun JSONObject.str(key: String): String? = (opt(key) as? String)?.takeIf { it.isNotBlank() }

/** El objeto de [key], o null. */
internal fun JSONObject.obj(key: String): JSONObject? = optJSONObject(key)

/** El array de [key], o null. */
internal fun JSONObject.arr(key: String): JSONArray? = optJSONArray(key)

/** Los objetos dentro del array, descartando lo que no lo sea. */
internal fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
