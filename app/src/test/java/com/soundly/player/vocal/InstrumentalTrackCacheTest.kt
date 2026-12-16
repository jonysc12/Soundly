package com.soundly.player.vocal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class InstrumentalTrackCacheTest {

    @Test
    fun writeDirectAndCopyWindowReturnsExactStereoPcm() {
        val cache = InstrumentalTrackCache()
        cache.resetForTrack("song1|BALANCED")

        val frames = 4096
        val src = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            src.putShort(((i % 1000) * 10).toShort())
            src.putShort((-(i % 1000) * 10).toShort())
        }
        src.flip()

        cache.writeDirect("song1|BALANCED", 10_240L, src, 0, frames, 10_240L)

        assertTrue(cache.isFrameReady(10_240L))
        assertTrue(cache.isFrameReady(10_240L + frames - 1))
        assertFalse(cache.isFrameReady(0L))

        val out = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        val copied = cache.copyWindow(10_240L, frames, 10_240L, 10_240L + frames, out)
        assertEquals(frames, copied)

        val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
        for (i in 0 until frames) {
            assertEquals(((i % 1000) * 10).toShort(), shorts.get(i * 2))
            assertEquals((-(i % 1000) * 10).toShort(), shorts.get(i * 2 + 1))
        }
    }

    @Test
    fun writeCrossfadeBlendsSmoothlyBetweenChunks() {
        val cache = InstrumentalTrackCache()
        cache.resetForTrack("song2|STUDIO_HQ")

        val frames = 2048
        val chunkA = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        val chunkB = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        repeat(frames) {
            chunkA.putShort(10_000)
            chunkA.putShort(-10_000)
            chunkB.putShort(20_000)
            chunkB.putShort(-20_000)
        }
        chunkA.flip()
        chunkB.flip()

        cache.writeDirect("song2|STUDIO_HQ", 0L, chunkA, 0, frames, 0L)
        cache.writeCrossfade("song2|STUDIO_HQ", 0L, chunkB, 0, frames, 0L)

        val out = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        assertEquals(frames, cache.copyWindow(0L, frames, 0L, frames.toLong(), out))
        val s = out.order(ByteOrder.nativeOrder()).asShortBuffer()

        // Start should stay near chunkA (10000), midpoint near 15000, end near chunkB (20000)
        assertTrue(s.get(0) in 9_990..10_010)
        assertTrue(s.get((frames / 2) * 2) in 14_900..15_100)
        assertTrue(s.get((frames - 1) * 2) in 19_980..20_010)
    }

    @Test
    fun firstMissingFrameSkipsCachedRangeAndRespectsEof() {
        val cache = InstrumentalTrackCache()
        cache.resetForTrack("song3|BALANCED")

        val frames = 16_384
        val src = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        repeat(frames * 2) { src.putShort(1234) }
        src.flip()

        cache.writeDirect("song3|BALANCED", 0L, src, 0, frames, 0L)
        assertEquals(frames.toLong(), cache.firstMissingFrame(0L, 44_100L * 10))

        cache.markEof(frames.toLong())
        assertEquals(-1L, cache.firstMissingFrame(0L, 44_100L * 10))
    }

    @Test
    fun diskCacheSnapshotRoundtripAndLruEvictionWorkCleanly() {
        val dir = Files.createTempDirectory("vocal_disk_cache_test").toFile()
        try {
            val cacheA = InstrumentalTrackCache()
            val key = "song4|STUDIO_HQ|dc=true|ba=true"
            cacheA.resetForTrack(key)

            val frames = 8192
            val src = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                src.putShort(((i * 7) % 20_000).toShort())
                src.putShort((-(i * 5) % 20_000).toShort())
            }
            src.flip()
            cacheA.writeDirect(key, 0L, src, 0, frames, 0L)
            cacheA.markEof(frames.toLong())

            val snap = cacheA.exportSnapshot(key)
            assertNotNull(snap)
            assertTrue(VocalStemDiskCache.writeSnapshotFile(dir, key, snap!!))

            val stored = dir.listFiles()?.firstOrNull { it.name.endsWith(".vstem") }
            assertNotNull(stored)
            val restoredSnap = VocalStemDiskCache.readSnapshotFile(stored!!)
            assertNotNull(restoredSnap)

            val cacheB = InstrumentalTrackCache()
            cacheB.resetForTrack(key)
            assertEquals(1, cacheB.importSnapshot(key, restoredSnap!!))
            assertEquals(frames.toLong(), cacheB.eofFrame)

            val out = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
            assertEquals(frames, cacheB.copyWindow(0L, frames, 0L, frames.toLong(), out))
            val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
            for (i in 0 until frames) {
                assertEquals(((i * 7) % 20_000).toShort(), shorts.get(i * 2))
                assertEquals((-(i * 5) % 20_000).toShort(), shorts.get(i * 2 + 1))
            }

            // Add a second older file and verify LRU eviction removes the oldest first
            assertTrue(VocalStemDiskCache.writeSnapshotFile(dir, "older_key", snap))
            val files = dir.listFiles { f -> f.name.endsWith(".vstem") }!!.toList()
            assertEquals(2, files.size)
            files[0].setLastModified(1_000L)
            files[1].setLastModified(9_000L)
            VocalStemDiskCache.evictIfNeededLocked(dir, maxBytes = files[1].length())
            val remaining = dir.listFiles { f -> f.name.endsWith(".vstem") }!!.toList()
            assertEquals(1, remaining.size)
            assertEquals(files[1].name, remaining[0].name)
        } finally {
            dir.deleteRecursively()
        }
    }
}
