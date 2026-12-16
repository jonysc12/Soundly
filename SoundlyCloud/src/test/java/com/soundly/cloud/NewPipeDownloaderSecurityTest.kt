package com.soundly.cloud

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okhttp3.MediaType
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

class NewPipeDownloaderSecurityTest {

    @Test
    fun hostValidation_acceptsOnlyExactOrSubdomains() {
        assertTrue(NewPipeDownloader.isAllowedYouTubeHost("youtube.com"))
        assertTrue(NewPipeDownloader.isAllowedYouTubeHost("music.youtube.com"))
        assertTrue(NewPipeDownloader.isAllowedYouTubeHost("www.youtube.com"))
        assertTrue(NewPipeDownloader.isAllowedYouTubeHost("MUSIC.YOUTUBE.COM."))

        assertFalse(NewPipeDownloader.isAllowedYouTubeHost("notyoutube.com"))
        assertFalse(NewPipeDownloader.isAllowedYouTubeHost("youtube.com.evil.com"))
        assertFalse(NewPipeDownloader.isAllowedYouTubeHost("evil.com"))

        assertTrue(NewPipeDownloader.isAllowedGoogleVideoHost("googlevideo.com"))
        assertTrue(NewPipeDownloader.isAllowedGoogleVideoHost("rr3---sn-a5mekn7k.googlevideo.com"))

        assertFalse(NewPipeDownloader.isAllowedGoogleVideoHost("notgooglevideo.com"))
        assertFalse(NewPipeDownloader.isAllowedGoogleVideoHost("googlevideo.com.evil.net"))
    }

    @Test
    fun sapisidHash_usesRealOriginAndSha1Digest() {
        val downloader = NewPipeDownloader()
        val cookies = "SID=abc; SAPISID=secret_value; OTHER=1"

        val musicAuth = downloader.generateSapisidHash(cookies, "https://music.youtube.com")
        val wwwAuth = downloader.generateSapisidHash(cookies, "https://www.youtube.com")

        assertNotNull(musicAuth)
        assertNotNull(wwwAuth)
        assertNotEquals(musicAuth, wwwAuth)
        assertTrue(musicAuth!!.startsWith("SAPISIDHASH "))
        assertTrue(wwwAuth!!.startsWith("SAPISIDHASH "))

        val ts = musicAuth.substringAfter("SAPISIDHASH ").substringBefore('_')
        val expectedHex = MessageDigest.getInstance("SHA-1")
            .digest("$ts secret_value https://music.youtube.com".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("SAPISIDHASH ${ts}_$expectedHex", musicAuth)

        assertNull(downloader.generateSapisidHash("SID=only_sid", "https://music.youtube.com"))
    }

    @Test
    fun setCookies_clearsPreviousAccountSessionStateAtomically() {
        val downloader = NewPipeDownloader()
        downloader.setCookies("SAPISID=acc1")
        downloader.setSessionBoundVisitorData("visitor_acc1")
        downloader.setInnerTubeConfig(
            apiKey = "key1",
            idToken = "id_tok_1",
            version = "1.0",
            delegatedId = "page_1",
            authUser = "1",
            dataSyncId = "acc||chan1",
            loggedIn = true,
        )

        assertTrue(downloader.isSessionLoggedIn())
        assertEquals("visitor_acc1", downloader.getVisitorData())
        assertEquals("page_1", downloader.getDelegatedId())

        downloader.setCookies("SAPISID=acc2")
        assertNull(downloader.getVisitorData())
        assertNull(downloader.getIdentityToken())
        assertNull(downloader.getDelegatedId())
        assertNull(downloader.getDataSyncId())
        assertEquals("0", downloader.getAuthUser())
        assertFalse(downloader.isSessionLoggedIn())
    }

    @Test
    fun readBoundedResponseBody_enforcesLimitEvenWithUnknownContentLength() {
        val req = Request.Builder().url("https://music.youtube.com/test").build()
        val smallResp = Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("hello world".toResponseBody("text/plain".toMediaType()))
            .build()
        assertEquals("hello world", smallResp.use { readBoundedResponseBody(it, 64) })

        val unknownLengthOverLimit = object : ResponseBody() {
            override fun contentType(): MediaType? = "text/plain".toMediaType()
            override fun contentLength(): Long = -1L
            override fun source(): BufferedSource = Buffer().writeUtf8("A".repeat(256))
        }
        val largeResp = Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(unknownLengthOverLimit)
            .build()

        var threw = false
        try {
            largeResp.use { readBoundedResponseBody(it, 128) }
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Expected IOException when stream exceeds cap", threw)
    }

    @Test
    fun downloadTracker_handlesConcurrentUpdatesSafely() {
        val pool = Executors.newFixedThreadPool(4)
        val count = 40
        val latch = CountDownLatch(count)
        try {
            for (i in 0 until count) {
                pool.submit {
                    try {
                        val song = Song(
                            id = "track_$i",
                            title = "Title $i",
                            artist = "Artist",
                            album = "Album",
                            duration = "3:00",
                            thumbnailUrl = "",
                            streamUrl = null,
                            videoUrl = "https://music.youtube.com/watch?v=track_$i",
                        )
                        DownloadTracker.updateProgress(song, 50)
                    } finally {
                        latch.countDown()
                    }
                }
            }
            latch.await()
            val snapshot = DownloadTracker.activeDownloads.value
            for (i in 0 until count) {
                assertEquals(50, snapshot["track_$i"]?.progress)
            }
        } finally {
            for (i in 0 until count) {
                DownloadTracker.removeActiveDownload("track_$i")
            }
            pool.shutdownNow()
        }
        assertTrue(DownloadTracker.activeDownloads.value.isEmpty())
    }
}
