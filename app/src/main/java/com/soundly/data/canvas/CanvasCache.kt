package com.soundly.data.canvas

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Caché en disco de los clips del canvas — el vídeo en bucle que algunas
 * ediciones publican junto al tema y que se reproduce sobre la carátula.
 *
 * Sin esto, el reproductor del canvas pedía el clip directamente a la red a
 * través de un data source desnudo, repitiéndolo mientras durase el tema
 * ([androidx.media3.common.Player.REPEAT_MODE_ONE]). ExoPlayer libera el búfer
 * de una muestra en cuanto el renderer la ha consumido — no hay búfer hacia
 * atrás, ni debería haberlo del tamaño de un clip entero — así que al terminar
 * una vuelta no queda nada suyo en memoria a lo que volver, y llegar otra vez a
 * la posición cero significa que se le piden esos bytes de nuevo al data source.
 * Un clip de cinco segundos detrás de un tema de cuatro minutos da unas cincuenta
 * vueltas: sin esto, cincuenta descargas de los mismos segundos de vídeo.
 *
 * Envolver el origen en [CacheDataSource] hace que sólo la primera vuelta de un
 * clip llegue a la red; todas las siguientes, y cualquier repetición del mismo
 * tema más tarde en la sesión, se sirven desde disco.
 */
@UnstableApi
object CanvasCache {

    /**
     * Pequeña a propósito — un clip son unos segundos de vídeo, no una canción,
     * y esto sólo tiene que sobrevivir al bucle de una pantalla de reproductor,
     * no a una biblioteca. El propio evictor de [SimpleCache] recupera el resto.
     */
    private const val CACHE_LIMIT_BYTES = 150L * 1024 * 1024

    private const val CACHE_DIR = "canvas_clips"

    // SimpleCache sólo admite una instancia viva por directorio en todo el
    // proceso, así que se abre una vez y se comparte.
    @Volatile private var cache: SimpleCache? = null

    private fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: SimpleCache(
            File(context.applicationContext.cacheDir, CACHE_DIR),
            LeastRecentlyUsedCacheEvictor(CACHE_LIMIT_BYTES),
            StandaloneDatabaseProvider(context.applicationContext),
        ).also { cache = it }
    }

    /**
     * [upstream] envuelto para que un clip ya en disco no vuelva a tocar la red
     * — ver la documentación de la clase para por qué eso es justo el objetivo.
     * Una escritura de caché que falla (disco lleno, desalojada a mitad) vuelve a
     * streaming simple en lugar de aflorar como error de reproducción.
     */
    fun dataSourceFactory(context: Context, upstream: DataSource.Factory): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache(context))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Libera los clips cacheados de forma segura aunque [SimpleCache] esté abierto. */
    fun clear(context: Context) {
        val active = cache
        if (active != null) {
            runCatching {
                active.keys.toList().forEach { key ->
                    runCatching { active.removeResource(key) }
                }
            }
        } else {
            val dir = File(context.applicationContext.cacheDir, CACHE_DIR)
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
            }
        }
    }
}
