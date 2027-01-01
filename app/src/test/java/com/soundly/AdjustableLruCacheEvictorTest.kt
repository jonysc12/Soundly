package com.soundly

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import com.soundly.player.AdjustableLruCacheEvictor
import com.soundly.player.MusicCacheLimit
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AdjustableLruCacheEvictorTest {

    private val removed = mutableListOf<String>()

    private fun cacheFor(evictor: AdjustableLruCacheEvictor): Cache {
        lateinit var cache: Cache
        cache = Proxy.newProxyInstance(
            Cache::class.java.classLoader,
            arrayOf(Cache::class.java),
        ) { _, method, args ->
            check(method.name == "removeSpan") { "Unexpected call: ${method.name}" }
            val span = args[0] as CacheSpan
            removed += span.key
            evictor.onSpanRemoved(cache, span)
            null
        } as Cache
        return cache
    }

    private fun span(key: String, length: Long, touchedAt: Long) =
        CacheSpan(key, 0L, length, touchedAt, File(key))

    @Test
    fun `evicts the least recently used spans over the limit`() {
        val evictor = AdjustableLruCacheEvictor(100L)
        val cache = cacheFor(evictor)
        evictor.onSpanAdded(cache, span("new", 60L, 2L))
        evictor.onSpanAdded(cache, span("old", 40L, 1L))
        assertEquals(emptyList<String>(), removed)
        evictor.onSpanAdded(cache, span("newest", 10L, 3L))
        assertEquals(listOf("old"), removed)
    }

    @Test
    fun `lowering the limit evicts only what no longer fits`() {
        val evictor = AdjustableLruCacheEvictor(100L)
        val cache = cacheFor(evictor)
        evictor.onSpanAdded(cache, span("a", 30L, 1L))
        evictor.onSpanAdded(cache, span("b", 30L, 2L))
        evictor.onSpanAdded(cache, span("c", 30L, 3L))
        evictor.updateLimit(cache, 65L)
        assertEquals(listOf("a"), removed)
        evictor.updateLimit(cache, MusicCacheLimit.NONE)
        assertEquals(listOf("a", "b", "c"), removed)
    }

    @Test
    fun `unlimited never evicts`() {
        val evictor = AdjustableLruCacheEvictor(MusicCacheLimit.UNLIMITED)
        val cache = cacheFor(evictor)
        evictor.onSpanAdded(cache, span("a", 1L shl 40, 1L))
        evictor.onStartFile(cache, "b", 0L, 1L shl 40)
        assertEquals(emptyList<String>(), removed)
    }
}
