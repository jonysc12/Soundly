package com.soundly.cloud

import android.net.Uri
import java.util.Locale

/**
 * Cabeceras y metadatos de contenedor con los que se debe descargar cada URL de streaming.
 *
 * ## Por qué hace falta
 * El CDN de Google (`googlevideo`) valida la petición de descarga contra el cliente que emitió la
 * URL: compara el `c=`/`cver=` de la URL con el `User-Agent` (y, en clientes web, `Origin`/
 * `Referer`) de la petición. Asimismo, los proveedores de alta calidad (Tidal, Qobuz, Addons)
 * pueden requerir cabeceras o declarar explícitamente el tipo MIME (`audio/flac`, HLS, etc.)
 * en URLs sin extensión de archivo.
 */
object StreamHeaders {

    /** Identidad del cliente y tipo MIME asociado a una URL. */
    data class ClientIdentity(
        val userAgent: String?,
        val extraHeaders: Map<String, String>,
        val maxRangeBytes: Long,
        val mimeType: String? = null,
    )

    /** Máximo que `googlevideo` sirve de una sola vez a un cliente genérico. */
    private const val RANGE_BYTES = 1024L * 1024

    /** Los clientes «acotados» cortan antes: piden trozos más pequeños. */
    private const val NARROW_RANGE_BYTES = 512L * 1024

    private const val MAX_ENTRIES = 128

    private val lock = Any()

    private val identities = object : LinkedHashMap<String, ClientIdentity>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ClientIdentity>): Boolean =
            size > MAX_ENTRIES
    }

    private fun key(url: String): String =
        runCatching { Uri.parse(url).toString() }.getOrDefault(url)

    /**
     * Asocia [url] con la identidad del cliente que la emitió y, opcionalmente, su tipo MIME real.
     */
    fun register(
        url: String,
        userAgent: String?,
        extraHeaders: Map<String, String> = emptyMap(),
        mimeType: String? = null,
    ) {
        if (url.isBlank()) return
        if (userAgent.isNullOrBlank() && extraHeaders.isEmpty() && mimeType.isNullOrBlank()) return
        synchronized(lock) {
            identities[key(url)] = ClientIdentity(
                userAgent = userAgent?.takeIf { it.isNotBlank() },
                extraHeaders = extraHeaders,
                maxRangeBytes = maxRangeBytesFor(url),
                mimeType = mimeType?.takeIf { it.isNotBlank() },
            )
        }
    }

    /**
     * Máximo de bytes que el CDN sirve de una sola vez para [url].
     */
    fun maxRangeBytesFor(url: String): Long {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return Long.MAX_VALUE
        if (parsed.host?.endsWith("googlevideo.com") != true) return Long.MAX_VALUE
        val clientName = parsed.getQueryParameter("c")?.uppercase(Locale.ROOT)
        return if (clientName == "ANDROID_VR" || clientName?.startsWith("TVHTML5_SIMPLY") == true) {
            NARROW_RANGE_BYTES
        } else {
            RANGE_BYTES
        }
    }

    /** Nombre del cliente que minteó [url] (parámetro `c=`), para diagnóstico. */
    fun clientNameFor(url: String): String =
        runCatching { Uri.parse(url).getQueryParameter("c") }.getOrNull().orEmpty().ifEmpty { "?" }

    /** Identidad registrada para [url], o `null` si la URL no la necesita. */
    fun clientFor(url: String): ClientIdentity? = synchronized(lock) { identities[key(url)] }

    /** Cabeceras adicionales registradas para [url] (vacío si no hay ninguna). */
    fun extraHeadersFor(url: String): Map<String, String> =
        synchronized(lock) { identities[key(url)]?.extraHeaders } ?: emptyMap()

    /** Tipo MIME explícito registrado para [url], o `null` si debe deducirse por URL/cabeceras. */
    fun mimeTypeFor(url: String): String? =
        synchronized(lock) { identities[key(url)]?.mimeType }

    fun clear() = synchronized(lock) { identities.clear() }
}
