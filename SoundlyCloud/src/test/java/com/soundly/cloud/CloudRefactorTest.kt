package com.soundly.cloud

import android.content.ContextWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CloudRefactorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun downloadTracker_handlesConcurrentProgressUpdatesAndRemovalsSafely() {
        val threadCount = 16
        val perThreadOps = 25
        val executor = Executors.newFixedThreadPool(threadCount)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(threadCount)
        val createdIds = (0 until threadCount).map { "concurrent_song_$it" }

        try {
            for (t in 0 until threadCount) {
                val songId = createdIds[t]
                executor.submit {
                    try {
                        startLatch.await()
                        val song = Song(
                            id = songId,
                            title = "Track $t",
                            artist = "Artist $t",
                            album = "Album",
                            duration = "3:00",
                            thumbnailUrl = "",
                            streamUrl = null,
                            videoUrl = "https://youtube.com/watch?v=$songId",
                        )
                        for (pct in 0 until perThreadOps) {
                            DownloadTracker.updateProgress(song, (pct * 4).coerceAtMost(100))
                        }
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            startLatch.countDown()
            assertTrue(doneLatch.await(10, TimeUnit.SECONDS))

            val snapshot = DownloadTracker.activeDownloads.value
            createdIds.forEach { id ->
                assertTrue("Expected $id to be tracked", snapshot.containsKey(id))
                assertEquals(96, snapshot[id]?.progress)
            }

            createdIds.forEach { id -> DownloadTracker.removeActiveDownload(id) }
            createdIds.forEach { id ->
                assertFalse(DownloadTracker.activeDownloads.value.containsKey(id))
            }
        } finally {
            createdIds.forEach { DownloadTracker.removeActiveDownload(it) }
            executor.shutdownNow()
        }
    }

    @Test
    fun cloudUtils_normalizesLookupStripsTagsAndMatchesSubstrings() {
        assertEquals(
            "bohemian rhapsody remastered",
            "Bohemian Rhapsody (Official Music Video) [HD] - Remastered!".normalizeLookup()
        )
        assertEquals("The Midnight", "The Midnight - Topic • 5M views".cleanYouTubeArtist())

        assertTrue(containsNormalizedMatch("midnight city m83 remix", "midnight city"))
        assertTrue(containsNormalizedMatch("midnight", "midnight city"))
        assertFalse(containsNormalizedMatch("", "midnight"))
        assertFalse(containsNormalizedMatch("midnight", "   "))
    }

    @Test
    fun sanitizeDownloadBaseName_preservesUnicodeCjkAccentsAndNeutralizesPaths() {
        assertEquals(
            "Canción de Otoño Élan Ñoño",
            sanitizeDownloadBaseName("Canción de Otoño / (Élan) [Ñoño]", "fallback1")
        )
        assertEquals(
            "夜に駆ける - YOASOBI",
            sanitizeDownloadBaseName("夜に駆ける - YOASOBI", "fallback2")
        )
        assertEquals(
            "밤편지",
            sanitizeDownloadBaseName("밤편지", "fallback3")
        )

        val traversal = sanitizeDownloadBaseName("../../etc/passwd", "id_safe")
        assertFalse(traversal.contains("/"))
        assertFalse(traversal.contains("\\"))
        assertFalse(traversal.contains(".."))

        assertEquals("vid_123", sanitizeDownloadBaseName("///:::***", "vid:123"))
        assertEquals("track", sanitizeDownloadBaseName("   ", ""))
        assertEquals(120, sanitizeDownloadBaseName("A".repeat(200), "fallback").length)
    }

    @Test
    fun cloudDiskCache_managesQualityKeysKnownIdsAndUnicodePlaylistInvalidation() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val fakeContext = object : ContextWrapper(null) {
                override fun getCacheDir(): File = tempFolder.root
            }
            var currentQuality = CloudAudioQuality.HIGH
            val cache = CloudDiskCache(
                context = fakeContext,
                repoScope = scope,
                effectiveQualityProvider = { currentQuality },
            )

            assertEquals("PL12345", CloudDiskCache.cleanPlaylistId("VLPL12345"))
            assertEquals("abc12345678", CloudDiskCache.extractVideoId("https://www.youtube.com/watch?v=abc12345678&list=PL1"))
            assertEquals("abc12345678", CloudDiskCache.extractVideoId("https://youtu.be/abc12345678?si=xyz"))

            cache.registerKnownVideoIds(listOf("abc12345678", "日本語Id12345"))
            assertEquals("abc12345678", cache.findVideoIdByHash("abc12345678".hashCode().toLong()))
            assertEquals("日本語Id12345", cache.findVideoIdByHash("日本語Id12345".hashCode().toLong()))

            val songHigh = Song(
                id = "abc12345678",
                title = "東京フラッシュ",
                artist = "Vaundy",
                album = "strobo",
                duration = "4:20",
                thumbnailUrl = "",
                streamUrl = "https://cdn.example/high.m4a",
                videoUrl = "https://www.youtube.com/watch?v=abc12345678",
            )
            cache.resolvedStreamCache[AudioCacheKey("abc12345678", CloudAudioQuality.HIGH)] =
                songHigh to System.currentTimeMillis()

            assertNotNull(cache.getCachedSong("https://www.youtube.com/watch?v=abc12345678"))
            assertFalse(cache.needsAudioQualityRefresh("abc12345678", "https://cdn.example/high.m4a"))

            currentQuality = CloudAudioQuality.DATA_SAVER
            assertNull(cache.getCachedSong("abc12345678"))
            assertTrue(cache.needsAudioQualityRefresh("abc12345678", "https://cdn.example/high.m4a"))

            cache.playlistDetailCache["VLPL_TEST"] = listOf(songHigh) to System.currentTimeMillis()
            cache.invalidatePlaylistDetailCache("PL_TEST")
            assertFalse(cache.playlistDetailCache.containsKey("VLPL_TEST"))
        } finally {
            scope.cancel()
        }
    }
}
