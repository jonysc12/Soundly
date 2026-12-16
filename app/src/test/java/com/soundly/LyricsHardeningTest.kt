package com.soundly

import com.soundly.player.LyricLane
import com.soundly.player.LyricsFormat
import com.soundly.player.LyricsParser
import com.soundly.player.LyricsRepository
import com.soundly.player.LyricsTimingMode
import com.soundly.player.lyrics.AppleMusicTokenCache
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class LyricsHardeningTest {

    @After
    fun tearDown() {
        AppleMusicTokenCache.clearCacheForTest()
    }

    private fun encodeSynchsafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun buildId3v23WithUslt(lyricsText: String): ByteArray {
        val lyricsBytes = lyricsText.toByteArray(StandardCharsets.UTF_8)
        val framePayload = ByteArrayOutputStream().apply {
            write(0x03) // UTF-8
            write("eng".toByteArray(StandardCharsets.US_ASCII))
            write(0x00) // empty descriptor terminator
            write(lyricsBytes)
        }.toByteArray()

        val tagBody = ByteArrayOutputStream().apply {
            write("USLT".toByteArray(StandardCharsets.US_ASCII))
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(framePayload.size).array())
            write(byteArrayOf(0x00, 0x00))
            write(framePayload)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.US_ASCII))
            write(0x03) // v2.3
            write(0x00)
            write(0x00)
            write(encodeSynchsafe(tagBody.size))
            write(tagBody)
        }.toByteArray()
    }

    @Test
    fun lyricsParser_parsesOffsetsBilingualTranslationsAndMultiSpeakerElrc() {
        val lrc = """
            [offset:500]
            [lang:en]
            [00:01.00][v1]<00:01.00>Hello <00:01.50>world
            [00:05.00][v2]Right verse line
            [00:08.00][bg]Harmony echoes
            [lang:es]
            [00:01.00]Hola mundo
        """.trimIndent()

        val state = LyricsParser.parse(lrc)
        assertEquals(LyricsFormat.ELRC_MULTI_PERSON, state.format)
        assertEquals(LyricsTimingMode.WORD, state.timingMode)
        assertEquals(3, state.syncedLines.size)

        val first = state.syncedLines[0]
        assertEquals(1_500L, first.timestampMs)
        assertEquals("Hola mundo", first.translation)
        assertEquals(LyricLane.LEFT, first.lane)

        assertEquals(LyricLane.RIGHT, state.syncedLines[1].lane)
        assertEquals(LyricLane.BACKGROUND, state.syncedLines[2].lane)

        val karaoke = LyricsParser.convertToKaraokeTrack(state.syncedLines)
        assertEquals(3, karaoke.lines.size)
        assertTrue(karaoke.lines[0].endMs > karaoke.lines[0].startMs)

        val plain = LyricsParser.parse("Just plain lyrics\nSecond line")
        assertEquals(LyricsFormat.PLAIN, plain.format)
        assertEquals(LyricsTimingMode.NONE, plain.timingMode)
        assertTrue(LyricsParser.parse("   ").isEmpty)
    }

    @Test
    fun appleMusicTokenCache_extractsJwtAndServesCachedBearerWithoutNetwork() = runBlocking {
        val fakeHeader = "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IldlYlBsYXlLaWQifQ"
        val fakePayload = "eyJpc3MiOiJBcHBsZU11c2ljIiwiaWF0IjoxNzAwMDAwMDAwLCJleHAiOjE5MDAwMDAwMDB9"
        val fakeSig = "abcDEF1234567890_-abcDEF1234567890_-abc"
        val fullJwt = "$fakeHeader.$fakePayload.$fakeSig"

        val jsSnippet = """const config = { developerToken: "$fullJwt" };"""
        assertEquals(fullJwt, AppleMusicTokenCache.extractJwt(jsSnippet))
        assertNull(AppleMusicTokenCache.extractJwt("const notAToken = \"short.jwt\";"))

        AppleMusicTokenCache.seedTokenForTest("Bearer $fullJwt", ttlMs = 60_000L)
        assertEquals(fullJwt, AppleMusicTokenCache.getRawJwt())
        assertEquals("Bearer $fullJwt", AppleMusicTokenCache.getBearerToken())
    }

    @Test
    fun lyricsRepository_buildCacheKeySeparatesSourcesAndNormalizesMetadata() {
        val keyA1 = LyricsRepository.buildCacheKey(
            audioFile = null,
            audioUri = null,
            videoId = null,
            title = "  Night Drive ",
            artist = "The Midnight"
        )
        val keyA2 = LyricsRepository.buildCacheKey(
            audioFile = null,
            audioUri = null,
            videoId = null,
            title = "night drive",
            artist = "the midnight"
        )
        assertEquals(keyA1, keyA2)

        val fileKey = LyricsRepository.buildCacheKey(
            audioFile = File("/music/a.mp3"),
            audioUri = null,
            videoId = "vid12345678",
            title = "Night Drive",
            artist = "The Midnight"
        )
        val videoKey = LyricsRepository.buildCacheKey(
            audioFile = null,
            audioUri = null,
            videoId = "vid12345678",
            title = "Night Drive",
            artist = "The Midnight"
        )
        assertNotEquals(fileKey, videoKey)
        assertNotEquals(videoKey, keyA1)
        assertTrue(fileKey.startsWith("file:"))
        assertTrue(videoKey.startsWith("vid:vid12345678|"))
    }

    @Test
    fun lyricsRepository_extractEmbeddedId3_rejectsOversizedOrCorruptTagsAndParsesValidUslt() {
        // 1. Oversized ID3 tag (> 4 MB) must be rejected immediately by header check
        val hugeSizeHeader = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.US_ASCII))
            write(0x04)
            write(0x00)
            write(0x00)
            write(encodeSynchsafe(16 * 1024 * 1024)) // 16 MB claimed, 0 payload bytes supplied
        }.toByteArray()
        assertNull(LyricsRepository.extractEmbeddedLyricsFromStream(ByteArrayInputStream(hugeSizeHeader)))

        // 2. Corrupt zero-length / truncated frame size must not crash
        val corruptFrameTag = ByteArrayOutputStream().apply {
            write("ID3".toByteArray(StandardCharsets.US_ASCII))
            write(0x03)
            write(0x00)
            write(0x00)
            write(encodeSynchsafe(12))
            write("USLT".toByteArray(StandardCharsets.US_ASCII))
            write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(50_000).array()) // exceeds remaining bytes
            write(byteArrayOf(0x00, 0x00, 0x03, 0x00))
        }.toByteArray()
        assertNull(LyricsRepository.extractEmbeddedLyricsFromStream(ByteArrayInputStream(corruptFrameTag)))

        // 3. Valid ID3v2.3 USLT synced lyrics frame extracts cleanly
        val lrcText = "[00:10.00]First embedded line\n[00:15.50]Second embedded line"
        val validTag = buildId3v23WithUslt(lrcText)
        val extracted = LyricsRepository.extractEmbeddedLyricsFromStream(ByteArrayInputStream(validTag))
        assertNotNull(extracted)
        assertEquals(LyricsFormat.LRC, extracted!!.formatHint)
        assertEquals(lrcText, extracted.content)
    }
}
