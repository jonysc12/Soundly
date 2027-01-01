package com.soundly.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/** Límite de la caché de streaming elegido por el usuario en Ajustes › Almacenamiento. */
object MusicCacheLimit {
    const val NONE = 0L
    const val UNLIMITED = Long.MAX_VALUE
    private const val MB = 1024L * 1024L
    const val DEFAULT = 150L * MB

    /** Pasos del selector, de menor a mayor. */
    val STEPS: List<Long> = listOf(NONE, DEFAULT, 512L * MB, 1024L * MB, 2048L * MB, 5120L * MB, UNLIMITED)

    private const val PREFS_NAME = "storage_prefs"
    private const val KEY_LIMIT = "music_cache_limit_bytes"

    // SharedPreferences y no DataStore: el reproductor necesita el valor de forma síncrona.
    fun read(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LIMIT, DEFAULT)
            .coerceAtLeast(NONE)

    fun write(context: Context, bytes: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LIMIT, bytes.coerceAtLeast(NONE))
            .apply()
    }
}

/**
 * Igual que `LeastRecentlyUsedCacheEvictor`, pero con un límite que puede cambiar en caliente:
 * `SimpleCache` no permite sustituir su evictor mientras está abierta.
 *
 * `SimpleCache` invoca todos los callbacks con su propio monitor tomado; [updateLimit] toma ese
 * mismo monitor para no competir con ellos.
 */
@UnstableApi
internal class AdjustableLruCacheEvictor(initialLimit: Long) : CacheEvictor {
    private var maxBytes = initialLimit
    private var currentBytes = 0L
    private val spans = TreeSet<CacheSpan> { a, b ->
        val byTime = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
        if (byTime != 0) byTime else a.compareTo(b)
    }

    fun updateLimit(cache: Cache, bytes: Long) {
        synchronized(cache) {
            maxBytes = bytes
            evict(cache, 0L)
        }
    }

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        currentBytes += span.length
        evict(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        spans.remove(span)
        currentBytes -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evict(cache: Cache, requiredBytes: Long) {
        // Resta en lugar de suma para no desbordar con el límite «ilimitado».
        while (currentBytes > maxBytes - requiredBytes && spans.isNotEmpty()) {
            cache.removeSpan(spans.first())
        }
    }
}
