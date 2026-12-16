package com.soundly.player

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.soundly.cloud.StreamHeaders
import java.io.IOException

/**
 * Enruta cada descarga al `DefaultHttpDataSource` cuyo `User-Agent` coincide con el cliente que
 * emitió la URL (la identidad se registra con [StreamHeaders.register]).
 *
 * Media3 fija el `User-Agent` en el `DataSource`, no en el `DataSpec`, así que un único
 * `DefaultHttpDataSource` con un UA global no puede descargar URLs de clientes distintos: el CDN
 * de Google compara el `c=`/`cver=` de la URL con el UA de la petición y responde **403** cuando
 * no coinciden.
 *
 * Los delegados se crean **a demanda** —uno por UA la primera vez que aparece— en lugar de exigir
 * un mapa con todas las identidades por adelantado: así añadir un cliente al catálogo de resolución
 * (`CloudRepository`) no obliga a tocar esta clase, y una URL nunca puede acabar descargándose con
 * el UA de otro cliente (que es justo el 403 que este enrutado existe para evitar).
 */
class ClientRoutingDataSource private constructor(
    private val createDataSourceFor: (String) -> DataSource,
    private val fallback: DataSource,
) : DataSource {

    private var delegate: DataSource = fallback

    /** Delegado por UA, creado la primera vez que una URL lo necesita. */
    private val delegates = HashMap<String, DataSource>()

    /** Listeners registrados por Media3: hay que aplicarlos también a los delegados nuevos. */
    private val listeners = mutableListOf<TransferListener>()

    /**
     * El listener se registra en TODOS los delegados: el que realmente abra la conexión tiene que
     * poder reportar bytes y progreso, y no se sabe cuál será hasta ver la URL.
     */
    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        delegates.values.forEach { it.addTransferListener(transferListener) }
        fallback.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val userAgent = StreamHeaders.clientFor(dataSpec.uri.toString())?.userAgent
        delegate = if (userAgent != null) {
            delegates.getOrPut(userAgent) {
                createDataSourceFor(userAgent).also { created ->
                    // Media3 registró sus listeners ANTES de que este delegado existiera: sin
                    // esto, el delegado nuevo no reportaría bytes y se perdería el progreso.
                    listeners.forEach { created.addTransferListener(it) }
                }
            }
        } else {
            if (dataSpec.uri.host?.contains("googlevideo") == true) {
                // Si esto aparece, la URL se está descargando con un UA que no es el del cliente
                // que la emitió: el CDN la contestará con 403.
                android.util.Log.w(
                    "ClientRoutingDataSource",
                    "Sin identidad registrada para ${dataSpec.uri.host}: se descarga con el UA por defecto"
                )
            }
            fallback
        }
        return delegate.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate.read(buffer, offset, length)

    override fun getUri(): Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    @Throws(IOException::class)
    override fun close() {
        delegate.close()
    }

    class Factory(
        /** Crea un `DataSource` nuevo, ya atado al `User-Agent` con el que viajará la petición. */
        private val createDataSourceFor: (String) -> DataSource,
        private val fallback: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = ClientRoutingDataSource(
            // Cada delegado va envuelto en [BoundedRangeDataSource]: algunos clientes (ANDROID_VR)
            // contestan 403 a las peticiones sin `Range`, que es justo lo que manda Media3.
            createDataSourceFor = { userAgent ->
                BoundedRangeDataSource(createDataSourceFor(userAgent))
            },
            fallback = BoundedRangeDataSource(fallback.createDataSource()),
        )
    }
}
