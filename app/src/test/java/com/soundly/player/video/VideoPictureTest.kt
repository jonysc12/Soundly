package com.soundly.player.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VideoPictureTest {

    private val formats = listOf(
        1f,             // 1:1
        4f / 3f,        // 4:3
        16f / 9f,       // 16:9
        2.39f,          // 2,39:1
        9f / 16f,       // 9:16
    )

    private val views = listOf(
        2000f to 896f,  // Pixel apaisado 20:9
        896f to 2000f,  // Pixel vertical 9:20
        1920f to 1080f, // 16:9 estándar
        1200f to 896f,  // Hueco restante con panel abierto
    )

    private val barCases = listOf(
        VideoBars.None,
        VideoBars(top = 0.125f, bottom = 0.125f),
        VideoBars(left = 0.125f, right = 0.125f),
        VideoBars(left = 0.20f, right = 0.20f),
    )

    @Test
    fun `nunca deforma el fotograma en ningun formato ni nivel de llenado`() {
        val fills = listOf(0f, 0.25f, 0.5f, 0.85f, 1f)
        for ((viewW, viewH) in views) {
            for (aspect in formats) {
                for (bars in barCases) {
                    for (fill in fills) {
                        val t = pictureTransform(viewW, viewH, aspect, fill, bars)
                        val renderedAspect = (t.scaleX * viewW) / (t.scaleY * viewH)
                        assertEquals(
                            "Deformación en vista=${viewW}x$viewH aspect=$aspect bars=$bars fill=$fill",
                            aspect,
                            renderedAspect,
                            1e-3f,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `entero cabe completo dentro de la vista y toca al menos un eje`() {
        for ((viewW, viewH) in views) {
            for (aspect in formats) {
                for (bars in barCases) {
                    val rect = activeRect(viewW, viewH, aspect, fill = 0f, bars = bars)
                    assertTrue(rect.width <= viewW + EPS)
                    assertTrue(rect.height <= viewH + EPS)
                    assertTrue(rect.left >= -EPS)
                    assertTrue(rect.top >= -EPS)
                    assertTrue(rect.right <= viewW + EPS)
                    assertTrue(rect.bottom <= viewH + EPS)
                    val touchesEdge = abs(rect.width - viewW) <= EPS || abs(rect.height - viewH) <= EPS
                    assertTrue(touchesEdge)
                }
            }
        }
    }

    @Test
    fun `lleno cubre toda la vista sin dejar huecos`() {
        for ((viewW, viewH) in views) {
            for (aspect in formats) {
                for (bars in barCases) {
                    val rect = activeRect(viewW, viewH, aspect, fill = 1f, bars = bars)
                    assertTrue(rect.width >= viewW - EPS)
                    assertTrue(rect.height >= viewH - EPS)
                    assertTrue(rect.left <= EPS)
                    assertTrue(rect.top <= EPS)
                    assertTrue(rect.right >= viewW - EPS)
                    assertTrue(rect.bottom >= viewH - EPS)
                    val matchesAxis = abs(rect.width - viewW) <= EPS || abs(rect.height - viewH) <= EPS
                    assertTrue(matchesAxis)
                }
            }
        }
    }

    @Test
    fun `la imagen util queda siempre centrada en la vista`() {
        val fills = listOf(0f, 0.4f, 1f)
        for ((viewW, viewH) in views) {
            for (aspect in formats) {
                for (bars in barCases) {
                    for (fill in fills) {
                        val rect = activeRect(viewW, viewH, aspect, fill, bars)
                        assertEquals(viewW / 2f, (rect.left + rect.right) / 2f, EPS)
                        assertEquals(viewH / 2f, (rect.top + rect.bottom) / 2f, EPS)
                    }
                }
            }
        }
    }

    private data class RectF(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    private fun activeRect(
        viewW: Float,
        viewH: Float,
        aspect: Float,
        fill: Float,
        bars: VideoBars,
    ): RectF {
        val t = pictureTransform(viewW, viewH, aspect, fill, bars)
        val frameW = t.scaleX * viewW
        val frameH = t.scaleY * viewH
        val left = t.translationX + frameW * bars.left
        val top = t.translationY + frameH * bars.top
        val shownW = frameW * (1f - bars.left - bars.right)
        val shownH = frameH * (1f - bars.top - bars.bottom)
        return RectF(left, top, left + shownW, top + shownH)
    }

    companion object {
        private const val EPS = 0.05f
    }
}
