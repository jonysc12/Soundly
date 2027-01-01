package com.soundly.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LiveUiStateTest {

    private val published = PlayerUiState(currentSongId = 7L, positionMs = 1_000L, durationMs = 200_000L)
    private val progress = PlaybackProgressState(positionMs = 95_000L, durationMs = 200_000L)

    @Test
    fun `setting a sleep timer keeps the live position`() {
        val next = reduceLiveUiState(published, progress) {
            it.copy(sleepTimerEndsAtMs = 600_000L, sleepTimerDurationMs = 600_000L)
        }

        assertEquals(95_000L, next?.positionMs)
        assertEquals(200_000L, next?.durationMs)
        assertEquals(600_000L, next?.sleepTimerEndsAtMs)
    }

    @Test
    fun `an update that changes nothing is not published`() {
        assertNull(reduceLiveUiState(published, progress) { it })
    }

    @Test
    fun `a seek in the transform wins over the live position`() {
        val next = reduceLiveUiState(published, progress) { it.copy(positionMs = 0L) }

        assertEquals(0L, next?.positionMs)
    }

    @Test
    fun `matching progress returns the same instance`() {
        val same = PlaybackProgressState(positionMs = 1_000L, durationMs = 200_000L)

        assertSame(published, published.withLiveProgress(same))
    }
}
