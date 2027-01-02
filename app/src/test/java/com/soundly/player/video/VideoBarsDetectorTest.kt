package com.soundly.player.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoBarsDetectorTest {

    @Test
    fun `detecta franjas horizontales simetricas tras seis muestras con luz y redondea hacia dentro`() {
        val detector = VideoBarsDetector()
        val sample = frame(topBars = 4, bottomBars = 4)

        repeat(5) {
            assertEquals(VideoBars.None, detector.onSample(sample, W, H))
        }

        val detected = detector.onSample(sample, W, H)
        assertTrue(detected.top > 0f)
        assertEquals(detected.top, detected.bottom, 1e-5f)
        assertEquals(0f, detected.left, 1e-5f)
        assertEquals(0f, detected.right, 1e-5f)
        // Redondeo hacia dentro: nunca alcanza ni supera las 4 filas completas (4 / 36).
        assertTrue(detected.top < 4f / H)
        assertEquals(3.5f / H, detected.top, 1e-5f)
    }

    @Test
    fun `acepta diferencia de una sola fila tomando el lado menor`() {
        val detector = VideoBarsDetector()
        val sample = frame(topBars = 5, bottomBars = 4)

        repeat(6) { detector.onSample(sample, W, H) }

        val detected = detector.bars
        assertEquals(3.5f / H, detected.top, 1e-5f)
        assertEquals(3.5f / H, detected.bottom, 1e-5f)
    }

    @Test
    fun `rechaza bandas oscuras asimetricas`() {
        val detector = VideoBarsDetector()
        val sample = frame(topBars = 6, bottomBars = 3)

        repeat(10) {
            assertEquals(VideoBars.None, detector.onSample(sample, W, H))
        }
    }

    @Test
    fun `escenas oscuras y fundidos a negro no cuentan para activar ni agrandar franjas`() {
        val detector = VideoBarsDetector()
        val fadeBlack = IntArray(W * H) { rgb(2, 2, 2) }
        val darkScene = frame(topBars = 4, bottomBars = 4, fillArgb = rgb(10, 12, 14))

        repeat(8) {
            assertEquals(VideoBars.None, detector.onSample(fadeBlack, W, H))
            assertEquals(VideoBars.None, detector.onSample(darkScene, W, H))
        }

        val lit = frame(topBars = 4, bottomBars = 4)
        repeat(5) { assertEquals(VideoBars.None, detector.onSample(lit, W, H)) }
        val expected = detector.onSample(lit, W, H)
        assertEquals(3.5f / H, expected.top, 1e-5f)

        // Un fundido a negro posterior no altera ni infla las franjas ya medidas.
        assertEquals(expected, detector.onSample(fadeBlack, W, H))
    }

    @Test
    fun `retira o reduce la franja al instante cuando aparece imagen dentro`() {
        val detector = VideoBarsDetector()
        val letterbox = frame(topBars = 4, bottomBars = 4)
        repeat(6) { detector.onSample(letterbox, W, H) }
        assertTrue(detector.bars.top > 0f)

        // Una sola muestra con imagen hasta el borde superior retira las franjas al momento.
        val fullBleed = frame(topBars = 0, bottomBars = 4)
        assertEquals(VideoBars.None, detector.onSample(fullBleed, W, H))
    }

    @Test
    fun `rechaza bandas con color o degradado que no son negras y planas`() {
        val detector = VideoBarsDetector()
        val gradientTopBottom = frame(topBars = 4, bottomBars = 4).also { px ->
            for (y in 0 until 4) {
                for (x in 0 until W) {
                    val shade = (x * 28) / W
                    px[y * W + x] = rgb(shade, shade, shade)
                    px[(H - 1 - y) * W + x] = rgb(shade, shade, shade)
                }
            }
        }
        repeat(8) {
            assertEquals(VideoBars.None, detector.onSample(gradientTopBottom, W, H))
        }
    }

    @Test
    fun `detecta pillarbox lateral y aplica el tope del veinte por ciento por lado`() {
        val detector = VideoBarsDetector()
        // 20 columnas de 64 equivalen a ~30.5 % por lado (ej. 9:16 dentro de 16:9).
        val widePillarbox = frame(leftBars = 20, rightBars = 20)

        repeat(6) { detector.onSample(widePillarbox, W, H) }

        val detected = detector.bars
        assertEquals(0.20f, detected.left, 1e-5f)
        assertEquals(0.20f, detected.right, 1e-5f)
        assertEquals(0f, detected.top, 1e-5f)
        assertEquals(0f, detected.bottom, 1e-5f)
    }

    private fun frame(
        topBars: Int = 0,
        bottomBars: Int = 0,
        leftBars: Int = 0,
        rightBars: Int = 0,
        barArgb: Int = rgb(3, 3, 3),
        fillArgb: Int = rgb(150, 120, 96),
    ): IntArray {
        val out = IntArray(W * H) { fillArgb }
        for (y in 0 until H) {
            val inHorizontalBar = y < topBars || y >= H - bottomBars
            for (x in 0 until W) {
                val inVerticalBar = x < leftBars || x >= W - rightBars
                if (inHorizontalBar || inVerticalBar) {
                    out[y * W + x] = barArgb
                }
            }
        }
        return out
    }

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    companion object {
        private const val W = 64
        private const val H = 36
    }
}
