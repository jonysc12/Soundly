package com.soundly.ui.componentes

import androidx.compose.ui.unit.dp
import com.soundly.player.video.VideoBars
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStageLayoutTest {

    private val camera = VideoSafeArea(top = 52.dp)

    @Test
    fun `girado, la camara de arriba queda a la izquierda del video`() {
        assertEquals(VideoSafeArea(left = 52.dp), camera.quarterTurned())
        assertEquals(
            VideoSafeArea(left = 2.dp, top = 3.dp, right = 4.dp, bottom = 1.dp),
            VideoSafeArea(left = 1.dp, top = 2.dp, right = 3.dp, bottom = 4.dp).quarterTurned(),
        )
    }

    @Test
    fun `nada que se toque queda sobre la camara y los dos lados miden lo mismo`() {
        val frame = VideoFrame(900.dp, 410.dp, camera.quarterTurned())
        assertTrue(frame.volumeStart >= 52.dp)
        assertTrue(frame.lyricStart >= 64.dp)
        assertEquals(64.dp, frame.edgeStart)
        assertEquals(frame.edgeStart, frame.edgeEnd)
        // La zona de arrastre alcanza toda la barra.
        assertTrue(frame.volumeZoneEnd > frame.volumeStart + 40.dp)
    }

    @Test
    fun `de pie, lo de arriba baja por debajo de la camara`() {
        val frame = VideoFrame(410.dp, 900.dp, camera)
        assertTrue(frame.topRow >= 64.dp)
        assertTrue(frame.handleTop >= 64.dp)
        assertEquals(20.dp, frame.edgeStart)
    }

    @Test
    fun `sin camara todo sigue donde estaba`() {
        val frame = VideoFrame(900.dp, 410.dp)
        assertEquals(48.dp, frame.edgeStart)
        assertEquals(54.dp, frame.edgeEnd)
        assertEquals(32.dp, frame.topRow)
    }

    @Test
    fun `junto a cada borde la luz tiene el color que el video tiene ahi`() {
        // Mitad izquierda roja y derecha azul, en un 16:9 dentro de una pantalla 20:9.
        val sample = IntArray(64 * 36) { if (it % 64 < 32) 0xFFC81E1E.toInt() else 0xFF1E1EC8.toInt() }
        val glow = glowPixels(sample, 64, 36, VideoBars.None, 16f / 9f, 20f / 9f)
        val row = GLOW_HEIGHT / 2 * GLOW_WIDTH
        val left = glow[row + 6]
        val right = glow[row + GLOW_WIDTH - 7]
        assertTrue(red(left) > 3 * blue(left))
        assertTrue(blue(right) > 3 * red(right))
        // Hacia el canto de la pantalla se apaga.
        assertTrue(red(glow[row]) < red(glow[row + 9]))
    }

    @Test
    fun `las franjas negras del video no apagan la luz`() {
        val sample = IntArray(64 * 36) { if (it / 64 in 5..30) 0xFFB4B4B4.toInt() else 0xFF000000.toInt() }
        val bars = VideoBars(top = 4.5f / 36, bottom = 4.5f / 36)
        val without = glowPixels(sample, 64, 36, bars, 16f / 9f, 9f / 20f)
        val with = glowPixels(sample, 64, 36, VideoBars.None, 16f / 9f, 9f / 20f)
        val above = GLOW_HEIGHT / 4 * GLOW_WIDTH + GLOW_WIDTH / 2
        assertTrue(red(without[above]) > red(with[above]))
        assertTrue(red(without[above]) > 60)
    }

    @Test
    fun `el fundido entre dos luces pasa por en medio`() {
        val mixed = mixPixels(intArrayOf(0xFF000000.toInt()), intArrayOf(0xFFC86432.toInt()), 0.5f).single()
        assertTrue(abs(red(mixed) - 100) <= 1)
        assertEquals(0xFF, mixed ushr 24)
    }

    private fun red(pixel: Int) = (pixel ushr 16) and 0xFF

    private fun blue(pixel: Int) = pixel and 0xFF
}
