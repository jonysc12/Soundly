package com.soundly.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.soundly.cloud.StreamHeaders
import java.io.IOException

/** `C.LENGTH_UNSET` es un `Int` en media3; aquí todas las posiciones y longitudes son `Long`. */
private const val UNSET = -1L

/**
 * Traduce un rango lógico («dame desde X hasta el final») en una secuencia de peticiones HTTP
 * acotadas, sin que Media3 se entere.
 *
 * ## El problema
 * Los clientes InnerTube rápidos (`ANDROID_VR`, `TVHTML5_SIMPLY*`) sólo atienden rangos acotados:
 * ante una petición abierta —`bytes=0-` o directamente sin cabecera `Range`— el CDN responde
 * **403**. Y Media3, cuando la posición es 0 y la longitud es desconocida, **no manda `Range`**:
 * `HttpUtil.buildRangeRequestHeader(0, C.LENGTH_UNSET)` devuelve `null`. Ese es el motivo de que la
 * sonda (que pide un rango explícito) reciba `206` y ExoPlayer reciba `403` para la misma URL.
 *
 * ## Por qué no basta con recortar el `DataSpec`
 * `ProgressiveMediaPeriod.ExtractingLoadable.load()` lee en un único bucle hasta que el
 * `DataSource` devuelve `-1`. Si el recorte se expone a Media3 —devolviendo 512 KiB como longitud—
 * el extractor interpreta ese `-1` como fin de pista, `onLoadCompleted` marca
 * `loadingFinished = true` y la canción se corta a los pocos cientos de KB.
 *
 * ## Qué hace este `DataSource`
 * Abre el upstream con un `Range` siempre acotado (`bytes=X-(X+maxRangeBytes-1)`) y, cuando el trozo
 * se agota, abre el siguiente de forma transparente. Media3 ve un flujo continuo con la longitud
 * total real (deducida de `clen=` o del `Content-Range`), así que ni se entera de los trozos.
 *
 * Si la URL no tiene límite de rango ([StreamHeaders.maxRangeBytesFor] devuelve `Long.MAX_VALUE`)
 * o Media3 no pidió longitud, se comporta como un pasamanos: no altera la petición.
 */
class BoundedRangeDataSource(
    private val upstream: DataSource,
) : DataSource {

    /** Petición original de Media3, de la que se heredan flags, cabeceras y método. */
    private var spec: DataSpec? = null
    private var uri: Uri? = null

    /** Tamaño máximo de cada trozo HTTP para esta URL. */
    private var maxRangeBytes: Long = Long.MAX_VALUE

    /** Longitud total del recurso, si se conoce. */
    private var totalLength: Long = UNSET

    /** Posición absoluta del próximo byte a entregar a Media3. */
    private var nextPosition: Long = 0L

    /** Fin (exclusivo) de lo que pidió Media3, o [UNSET] si pidió hasta el final. */
    private var limit: Long = UNSET

    /** Fin (exclusivo) del trozo HTTP abierto ahora mismo. */
    private var chunkEnd: Long = 0L

    /** El trozo abierto es acotado, así que al agotarlo hay que pedir el siguiente. */
    private var chunkBounded = false

    private var responseHeaders: Map<String, List<String>> = emptyMap()
    private var opened = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        close()
        spec = dataSpec
        uri = dataSpec.uri
        maxRangeBytes = StreamHeaders.maxRangeBytesFor(dataSpec.uri.toString())
        totalLength = declaredLength(dataSpec.uri)
        nextPosition = dataSpec.position
        limit = if (dataSpec.length == UNSET) UNSET else dataSpec.position + dataSpec.length
        openNextChunk()
        opened = true
        // Lo que Media3 cree estar leyendo es el recurso completo, nunca el tamaño del trozo: si
        // devolviéramos el trozo, el extractor daría la pista por terminada al agotarlo.
        return when {
            dataSpec.length != UNSET -> dataSpec.length
            totalLength != UNSET && totalLength > dataSpec.position -> totalLength - dataSpec.position
            else -> UNSET
        }
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!opened) return C.RESULT_END_OF_INPUT
        if (nextPosition >= chunkEnd) {
            if (!chunkBounded || exhausted()) return C.RESULT_END_OF_INPUT
            openNextChunk()
            if (nextPosition >= chunkEnd) return C.RESULT_END_OF_INPUT
        }
        val wanted = if (chunkEnd == Long.MAX_VALUE) {
            length
        } else {
            minOf(length.toLong(), chunkEnd - nextPosition).toInt()
        }
        val read = upstream.read(buffer, offset, wanted)
        if (read == C.RESULT_END_OF_INPUT) {
            // El servidor cerró antes de cubrir el trozo pedido: es el final real del recurso.
            opened = false
            return C.RESULT_END_OF_INPUT
        }
        nextPosition += read
        return read
    }

    override fun getUri(): Uri? = uri

    override fun getResponseHeaders(): Map<String, List<String>> = responseHeaders

    @Throws(IOException::class)
    override fun close() {
        opened = false
        spec = null
        responseHeaders = emptyMap()
        chunkEnd = 0L
        chunkBounded = false
        upstream.close()
    }

    /** Abre el trozo que empieza en [nextPosition], acotado por rango y por el fin del recurso. */
    @Throws(IOException::class)
    private fun openNextChunk() {
        val current = spec ?: return
        val remaining = if (limit == UNSET) Long.MAX_VALUE else limit - nextPosition
        var capped = minOf(maxRangeBytes, remaining)
        if (totalLength != UNSET) capped = minOf(capped, totalLength - nextPosition)
        if (capped <= 0L) {
            chunkEnd = nextPosition
            chunkBounded = false
            return
        }
        // `Long.MAX_VALUE` como longitud equivale a "sin límite" y produciría un `Range` inválido,
        // así que en ese caso no se toca la petición.
        val chunkLength = if (capped == Long.MAX_VALUE) UNSET else capped
        if (chunkLength != UNSET) {
            android.util.Log.d(
                "BoundedRangeDataSource",
                "Range bytes=$nextPosition-${nextPosition + chunkLength - 1} " +
                    "(${chunkLength / 1024}KB) para ${current.uri.host}"
            )
        }
        val chunkSpec = current.buildUpon()
            .setPosition(nextPosition)
            .setLength(chunkLength)
            .build()
        val upstreamLength = upstream.open(chunkSpec)
        responseHeaders = upstream.responseHeaders
        chunkEnd = when {
            upstreamLength != UNSET -> nextPosition + upstreamLength
            chunkLength != UNSET -> nextPosition + chunkLength
            else -> Long.MAX_VALUE
        }
        chunkBounded = chunkLength != UNSET
        val declaredTotal = totalFromContentRange(responseHeaders)
        if (declaredTotal != UNSET) totalLength = declaredTotal
    }

    /** `true` cuando ya se entregó todo lo que Media3 pidió (o todo el recurso). */
    private fun exhausted(): Boolean =
        (limit != UNSET && nextPosition >= limit) ||
            (totalLength != UNSET && nextPosition >= totalLength)

    /**
     * Longitud total declarada en la URL (`clen=`), que `googlevideo` incluye en los enlaces de
     * streaming. Es lo que permite no pedir rangos más allá del final del archivo.
     */
    private fun declaredLength(uri: Uri): Long =
        uri.getQueryParameter("clen")?.toLongOrNull() ?: UNSET

    /** Longitud total deducida de `Content-Range: bytes A-B/TOTAL`. */
    private fun totalFromContentRange(headers: Map<String, List<String>>): Long {
        val value = headers.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value
            ?.firstOrNull()
            ?: return UNSET
        return value.substringAfter('/', "").trim().toLongOrNull() ?: UNSET
    }
}
