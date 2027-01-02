package com.soundly.player.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoSyncMapTest {

    @Test
    fun `cada momento usa el desfase de su tramo`() {
        val map = VideoSyncMap(listOf(VideoSyncSegment(41_000, 32_000), VideoSyncSegment(5_000, 12_000)))
        assertEquals(12_000L, map.offsetAt(0))
        assertEquals(12_000L, map.offsetAt(40_999))
        assertEquals(32_000L, map.offsetAt(41_000))
        assertEquals(32_000L, map.offsetAt(900_000))
    }

    @Test
    fun `sin tramos o con la misma subida no hay desfase`() {
        assertEquals(0L, VideoSyncMap(emptyList()).offsetAt(1_000))
        assertEquals(0L, VideoSyncMap.Identity.offsetAt(1_000))
    }
}
