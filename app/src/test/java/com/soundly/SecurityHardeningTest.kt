package com.soundly

import com.soundly.player.LocalAudioServer
import com.soundly.ui.screens.login.YouTubeLoginActivity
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
}
