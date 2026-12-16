package com.soundly

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import com.soundly.data.model.Song
import com.soundly.player.MonoAudioProcessor
import com.soundly.player.PersistedSongEntry
import com.soundly.player.PlaybackQueueController
import com.soundly.player.PlaybackStatePersistence
import com.soundly.player.QueueTier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PlaybackArchitectureTest {

    private fun testSong(
        id: Long,
        title: String = "Song $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        duration: Long = 180_000L,
        path: String = "/music/$id.mp3",
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = id,
        album = album,
        albumId = id,
        dateAdded = 0L,
        duration = duration,
        path = path,
    )

    private fun pcm16Buffer(vararg samples: Short): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * Short.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .apply {
                samples.forEach { putShort(it) }
                flip()
            }

    private fun float32Buffer(vararg samples: Float): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .apply {
                samples.forEach { putFloat(it) }
                flip()
            }

    @Test
    fun monoAudioProcessor_monoChannelIsPassthroughWithoutCorruption() {
        val processor = MonoAudioProcessor().apply { setEnabled(true) }

        // 1-channel PCM16 passthrough
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush()
        val inputPcm16 = pcm16Buffer(1234, -5678, Short.MAX_VALUE, Short.MIN_VALUE)
        processor.queueInput(inputPcm16)
        val outPcm16 = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(8, outPcm16.remaining())
        assertEquals(1234.toShort(), outPcm16.short)
        assertEquals((-5678).toShort(), outPcm16.short)
        assertEquals(Short.MAX_VALUE, outPcm16.short)
        assertEquals(Short.MIN_VALUE, outPcm16.short)

        // 1-channel Float32 passthrough
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_FLOAT))
        processor.flush()
        val inputFloat = float32Buffer(0.125f, -0.875f, 0.5f)
        processor.queueInput(inputFloat)
        val outFloat = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(12, outFloat.remaining())
        assertEquals(0.125f, outFloat.float, 1e-6f)
        assertEquals(-0.875f, outFloat.float, 1e-6f)
        assertEquals(0.5f, outFloat.float, 1e-6f)
    }

    @Test
    fun monoAudioProcessor_stereoPcm16AndFloat32MixLeftAndRightCleanly() {
        val processor = MonoAudioProcessor().apply { setEnabled(true) }

        // 2-channel PCM16 mixing without 16-bit overflow
        processor.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val pcmIn = pcm16Buffer(1000, 3000, -16_000, 8_000, Short.MAX_VALUE, Short.MAX_VALUE)
        processor.queueInput(pcmIn)
        val pcmOut = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(12, pcmOut.remaining())
        assertEquals(2000.toShort(), pcmOut.short)
        assertEquals(2000.toShort(), pcmOut.short)
        assertEquals((-4000).toShort(), pcmOut.short)
        assertEquals((-4000).toShort(), pcmOut.short)
        assertEquals(Short.MAX_VALUE, pcmOut.short)
        assertEquals(Short.MAX_VALUE, pcmOut.short)

        // 2-channel Float32 mixing + [-1f, 1f] clamp
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()
        val floatIn = float32Buffer(0.25f, -0.75f, 1.5f, 1.5f)
        processor.queueInput(floatIn)
        val floatOut = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(16, floatOut.remaining())
        assertEquals(-0.25f, floatOut.float, 1e-6f)
        assertEquals(-0.25f, floatOut.float, 1e-6f)
        assertEquals(1.0f, floatOut.float, 1e-6f)
        assertEquals(1.0f, floatOut.float, 1e-6f)
    }

    @Test
    fun monoAudioProcessor_respectsDisabledAndExternalFloatBypassFlags() {
        val processor = MonoAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()

        // Disabled -> passthrough
        processor.setEnabled(false)
        processor.queueInput(float32Buffer(0.8f, -0.4f))
        val outDisabled = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(0.8f, outDisabled.float, 1e-6f)
        assertEquals(-0.4f, outDisabled.float, 1e-6f)

        // Enabled but external float bypass -> passthrough
        processor.setEnabled(true)
        processor.setExternalFloatBypass(true)
        processor.queueInput(float32Buffer(0.8f, -0.4f))
        val outBypass = processor.getOutput().order(ByteOrder.nativeOrder())
        assertEquals(0.8f, outBypass.float, 1e-6f)
        assertEquals(-0.4f, outBypass.float, 1e-6f)
    }

    @Test
    fun playbackQueueController_managesTiersInsertionSourceAndUndoLifecycle() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = PlaybackQueueController(scope)
            val songs = listOf(
                testSong(1L, album = "Shared LP", path = "/a.mp3"),
                testSong(2L, album = "Shared LP", path = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
                testSong(3L, album = "Shared LP", path = "dQw4w9WgXcQ"),
                testSong(4L, album = "Shared LP", path = "https://cdn.example.com/audio.webm"),
            )
            controller.setQueue(
                songs = songs,
                tiers = listOf(QueueTier.CONTEXT, QueueTier.USER_QUEUE, QueueTier.USER_QUEUE, QueueTier.AUTOPLAY)
            )
            assertEquals(1L, controller.queueContentVersion)
            assertEquals(3, controller.userQueueInsertionEnd(currentIndex = 0))
            assertEquals("Shared LP", controller.deriveQueueSourceTitle(songs, explicit = null))
            assertEquals("Custom Mix", controller.deriveQueueSourceTitle(songs, explicit = "  Custom Mix "))
            assertNull(controller.deriveQueueSourceTitle(listOf(songs[0], songs[1].copy(album = "Different")), null))

            assertFalse(controller.isUnresolvedCloud(songs[0]))
            assertTrue(controller.isUnresolvedCloud(songs[1]))
            assertTrue(controller.isUnresolvedCloud(songs[2]))
            assertFalse(controller.isUnresolvedCloud(songs[3]))

            assertEquals(songs[1], controller.currentSong("2", index = 3))

            controller.queueSourceTitle = "Shared LP"
            controller.recordUndo(currentIndex = 1) {}
            val snapshot = controller.consumeUndoSnapshot()
            assertNotNull(snapshot)
            assertEquals(1, snapshot?.currentIndex)
            assertEquals(4, snapshot?.songs?.size)
            assertNull(controller.consumeUndoSnapshot())
            assertFalse(controller.clearUndoSnapshot())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun playbackStatePersistence_buildsUpdatesAndDecodesSnapshotsSafely() {
        val song1 = testSong(101L, duration = 200_000L)
        val song2 = testSong(202L, duration = 150_000L)
        val entries = listOf(
            PersistedSongEntry(song = song1, videoId = null),
            PersistedSongEntry(song = song2, videoId = "abc12345678"),
        )

        val initial = PlaybackStatePersistence.createPersistSnapshot(
            entries = entries,
            tiers = listOf(QueueTier.CONTEXT), // mismatched size falls back safely
            currentId = 202L,
            currentIndex = 99, // clamped to entries.lastIndex
            posMs = -50L, // clamped to 0L
            durMs = -1L,
            shuffle = true,
            repeat = Player.REPEAT_MODE_ALL,
            autoplay = false,
            sourceTitle = "Gym",
        )
        assertEquals(1, initial.currentIndex)
        assertEquals(0L, initial.posMs)
        assertEquals(0L, initial.durMs)
        assertEquals("101,202", initial.queueIdsCsv)
        assertEquals(listOf(QueueTier.CONTEXT, QueueTier.CONTEXT), initial.tiers)

        val updated = PlaybackStatePersistence.updateSnapshotPosition(
            prev = initial,
            currentId = 101L,
            posMs = 42_000L,
            durMs = 10_000L, // raised to at least song1.duration
            shuffle = false,
            repeat = Player.REPEAT_MODE_ONE,
            autoplay = true,
        )
        assertEquals(0, updated.currentIndex)
        assertEquals(42_000L, updated.posMs)
        assertEquals(200_000L, updated.durMs)
        assertEquals(Player.REPEAT_MODE_ONE, updated.repeat)

        val restored = PlaybackStatePersistence.decodeLegacyQueueFromIds(
            idsRaw = "202,999,101",
            librarySongs = listOf(song1, song2),
            savedId = 101L,
            savedPos = 999_999L, // clamped to song1.duration (200_000L)
            repeatPref = 2L,
            shuffle = true,
            autoplay = false,
        )
        assertNotNull(restored)
        assertEquals(listOf(202L, 101L), restored!!.songs.map { it.id })
        assertEquals(1, restored.startIndex)
        assertEquals(200_000L, restored.startPositionMs)
        assertEquals(Player.REPEAT_MODE_ALL, restored.repeat)
        assertTrue(restored.shuffle)
        assertFalse(restored.autoplayEnabled)

        assertNull(
            PlaybackStatePersistence.decodeLegacyQueueFromIds(
                idsRaw = "999,888",
                librarySongs = listOf(song1, song2),
                savedId = null,
                savedPos = 0L,
                repeatPref = null,
                shuffle = false,
                autoplay = true,
            )
        )
    }
}
