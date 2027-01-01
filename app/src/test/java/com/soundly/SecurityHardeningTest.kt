package com.soundly

import com.soundly.feature.update.isExpectedReleaseDownloadUrl
import com.soundly.player.LocalAudioServer
import com.soundly.ui.screens.login.YouTubeLoginActivity
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityHardeningTest {

    @Test
    fun youtubeLoginAllowlist_acceptsOnlyHttpsGoogleAndYoutubeDomains() {
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "accounts.google.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "accounts.youtube.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "music.youtube.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "youtube.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "www.youtube.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "myaccount.google.com"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "accounts.google.es"))
        assertTrue(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "accounts.google.co.uk"))

        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("http", "accounts.google.com"))
        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("javascript", "accounts.google.com"))
        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("file", null))
        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "accounts.google.com.evil.com"))
        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "evil-youtube.com"))
        assertFalse(YouTubeLoginActivity.isAllowedAuthSchemeAndHost("https", "example.com"))
    }

    @Test
    fun localAudioServer_parsesValidAndInvalidHttpByteRanges() {
        assertEquals(0L to 99L, LocalAudioServer.parseHttpByteRange("bytes=0-99", 1000L))
        assertEquals(500L to 999L, LocalAudioServer.parseHttpByteRange("bytes=500-", 1000L))
        assertEquals(900L to 999L, LocalAudioServer.parseHttpByteRange("bytes=900-5000", 1000L))
        assertEquals(800L to 999L, LocalAudioServer.parseHttpByteRange("bytes=-200", 1000L))
        assertEquals(0L to 999L, LocalAudioServer.parseHttpByteRange("bytes=-5000", 1000L))

        assertNull(LocalAudioServer.parseHttpByteRange("bytes=1000-", 1000L))
        assertNull(LocalAudioServer.parseHttpByteRange("bytes=500-400", 1000L))
        assertNull(LocalAudioServer.parseHttpByteRange("bytes=0-10", 0L))
        assertNull(LocalAudioServer.parseHttpByteRange("items=0-10", 1000L))
        assertNull(LocalAudioServer.parseHttpByteRange("bytes=invalid", 1000L))
    }

    @Test
    fun localAudioServer_proxyUrlAllowlistBlocksSsrfAndHttp() {
        assertTrue(LocalAudioServer.isAllowedProxyUrl("https://rr1---sn-4g5ednsl.googlevideo.com/videoplayback?expire=1"))
        assertTrue(LocalAudioServer.isAllowedProxyUrl("https://www.youtube.com/watch?v=abcdefghijk"))
        assertTrue(LocalAudioServer.isAllowedProxyUrl("https://i.ytimg.com/vi/abc/hqdefault.jpg"))
        assertTrue(LocalAudioServer.isAllowedProxyUrl("https://lh3.googleusercontent.com/abc"))

        assertFalse(LocalAudioServer.isAllowedProxyUrl("http://rr1.googlevideo.com/videoplayback"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("https://127.0.0.1/secret"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("https://localhost/secret"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("https://192.168.1.1/admin"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("https://10.0.0.1/admin"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("https://evil.example/videoplayback"))
        assertFalse(LocalAudioServer.isAllowedProxyUrl("file:///etc/passwd"))
    }

    @Test
    fun appUpdate_acceptsSoundlyAndLegacyApkAndRejectsTamperedUrls() {
        val soundlyUrl = "https://github.com/jonysc12/Soundly/releases/download/v2.1/Soundly-3.apk"
        val legacyOrenUrl = "https://github.com/jonysc12/Soundly/releases/download/v2.1/OrenMusic-3.apk"
        val evilUrl = "https://evil.example/jonysc12/Soundly/releases/download/v2.1/Soundly-3.apk"

        assertTrue(isExpectedReleaseDownloadUrl(soundlyUrl.toHttpUrl(), "v2.1"))
        assertTrue(isExpectedReleaseDownloadUrl(legacyOrenUrl.toHttpUrl(), "v2.1"))
        val abiUrl = soundlyUrl.replace("-3.apk", "-3-arm64-v8a.apk")
        assertTrue(isExpectedReleaseDownloadUrl(abiUrl.toHttpUrl(), "v2.1"))
        assertFalse(isExpectedReleaseDownloadUrl(abiUrl.replace("arm64-v8a", "mips").toHttpUrl(), "v2.1"))
        assertFalse(isExpectedReleaseDownloadUrl(evilUrl.toHttpUrl(), "v2.1"))
        assertFalse(isExpectedReleaseDownloadUrl(soundlyUrl.replace("https://", "http://").toHttpUrl(), "v2.1"))
        assertFalse(isExpectedReleaseDownloadUrl(soundlyUrl.toHttpUrl(), "v9.9"))
        assertFalse(
            isExpectedReleaseDownloadUrl(
                "https://github.com/jonysc12/Soundly/releases/download/v2.1/evil.apk".toHttpUrl(),
                "v2.1",
            )
        )
        assertFalse(
            isExpectedReleaseDownloadUrl(
                "https://github.com/jonysc12/Soundly/releases/download/v2.1/Soundly-0.apk".toHttpUrl(),
                "v2.1",
            )
        )
    }
}
