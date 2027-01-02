package com.soundly.ui.componentes

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import com.soundly.player.video.VideoBars
import kotlin.math.roundToInt
import kotlin.random.Random

internal const val GLOW_WIDTH = 96
internal const val GLOW_HEIGHT = 54

/**
 * La luz que el vídeo echa a su alrededor cuando no llena la pantalla.
 *
 * Todo el difuminado se hace una vez por muestra sobre una imagen diminuta; al
 * dibujar sólo se estira. Difuminar la pantalla en cada fotograma es lo que
 * hacía ir a tirones otras partes del reproductor.
 */
@Stable
internal class VideoGlow {
    private var from by mutableStateOf<ImageBitmap?>(null)
    private var to by mutableStateOf<ImageBitmap?>(null)
    private val mix = Animatable(1f)
    private var fromPixels: IntArray? = null
    private var toPixels: IntArray? = null

    val ready: Boolean get() = to != null

    /**
     * Funde hacia [pixels]. Si llega otra a medio camino, se sigue desde lo que se estaba
     * viendo. Sin [animate], cuando la luz no se ve, sólo se queda preparada.
     */
    suspend fun show(pixels: IntArray, animate: Boolean) {
        val visible = toPixels?.takeIf { animate }?.let { mixPixels(fromPixels ?: it, it, mix.value) }
        mix.snapTo(if (visible == null) 1f else 0f)
        fromPixels = visible
        toPixels = pixels
        from = visible?.toImage()
        to = pixels.toImage()
        if (visible != null) mix.animateTo(1f, tween(GLOW_FADE_MS, easing = LinearEasing))
    }

    fun drawOn(scope: DrawScope) = with(scope) {
        val whole = IntSize(size.width.roundToInt(), size.height.roundToInt())
        from?.let { drawImage(it, dstSize = whole, filterQuality = FilterQuality.Low) }
        to?.let { drawImage(it, dstSize = whole, alpha = mix.value, filterQuality = FilterQuality.Low) }
    }

    private fun IntArray.toImage(): ImageBitmap =
        Bitmap.createBitmap(this, GLOW_WIDTH, GLOW_HEIGHT, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
internal fun VideoGlowBackdrop(glow: VideoGlow, visible: () -> Boolean, modifier: Modifier = Modifier) {
    // Un velo de grano: en los tonos oscuros, un degradado tan ancho se vería a escalones.
    val grain = remember { ShaderBrush(ImageShader(grainImage(), TileMode.Repeated, TileMode.Repeated)) }
    Spacer(
        modifier
            .fillMaxSize()
            .graphicsLayer { }
            .drawBehind {
                if (!visible()) return@drawBehind
                glow.drawOn(this)
                drawRect(grain)
            },
    )
}

private fun grainImage(): ImageBitmap {
    val random = Random(7)
    val pixels = IntArray(GRAIN_SIZE * GRAIN_SIZE) {
        val alpha = random.nextInt(GRAIN_ALPHA)
        if (random.nextBoolean()) (alpha shl 24) or 0xFFFFFF else alpha shl 24
    }
    return Bitmap.createBitmap(pixels, GRAIN_SIZE, GRAIN_SIZE, Bitmap.Config.ARGB_8888).asImageBitmap()
}

internal fun mixPixels(a: IntArray, b: IntArray, t: Float): IntArray {
    if (t >= 1f) return b
    val k = (t.coerceAtLeast(0f) * 256f).toInt()
    return IntArray(b.size) { i ->
        val x = a[i]
        val y = b[i]
        fun channel(shift: Int): Int {
            val from = (x ushr shift) and 0xFF
            return (from + (((((y ushr shift) and 0xFF) - from) * k) shr 8)) shl shift
        }
        OPAQUE or channel(16) or channel(8) or channel(0)
    }
}

/**
 * Del fotograma entero ([sample], sin recortar) a la luz de toda la pantalla.
 *
 * Fuera de la imagen el vídeo sigue como en un espejo, así que junto a cada
 * borde la luz tiene el color que el vídeo tiene ahí; de ahí hacia el canto de la
 * pantalla se va apagando.
 */
internal fun glowPixels(
    sample: IntArray,
    width: Int,
    height: Int,
    bars: VideoBars,
    videoAspect: Float,
    viewAspect: Float,
): IntArray {
    val shownWidth = 1f - bars.left - bars.right
    val shownHeight = 1f - bars.top - bars.bottom
    val shownAspect = videoAspect * shownWidth / shownHeight
    val pictureWidth = minOf(1f, shownAspect / viewAspect)
    val pictureHeight = minOf(1f, viewAspect / shownAspect)

    val light = FloatArray(GLOW_WIDTH * GLOW_HEIGHT * 3)
    val columns = IntArray(GLOW_WIDTH) { x ->
        val at = mirrored(((x + 0.5f) / GLOW_WIDTH - 0.5f) / pictureWidth + 0.5f)
        ((bars.left + at * shownWidth) * width).toInt().coerceIn(0, width - 1)
    }
    for (y in 0 until GLOW_HEIGHT) {
        val at = mirrored(((y + 0.5f) / GLOW_HEIGHT - 0.5f) / pictureHeight + 0.5f)
        val row = ((bars.top + at * shownHeight) * height).toInt().coerceIn(0, height - 1) * width
        for (x in 0 until GLOW_WIDTH) {
            val pixel = sample[row + columns[x]]
            val i = (y * GLOW_WIDTH + x) * 3
            light[i] = ((pixel ushr 16) and 0xFF).toFloat()
            light[i + 1] = ((pixel ushr 8) and 0xFF).toFloat()
            light[i + 2] = (pixel and 0xFF).toFloat()
        }
    }
    val spare = FloatArray(light.size)
    repeat(BLUR_PASSES) {
        blurLines(light, spare, lines = GLOW_HEIGHT, length = GLOW_WIDTH, step = 3, nextLine = GLOW_WIDTH * 3)
        blurLines(spare, light, lines = GLOW_WIDTH, length = GLOW_HEIGHT, step = GLOW_WIDTH * 3, nextLine = 3)
    }

    return IntArray(GLOW_WIDTH * GLOW_HEIGHT) { index ->
        val u = ((index % GLOW_WIDTH) + 0.5f) / GLOW_WIDTH
        val v = ((index / GLOW_WIDTH) + 0.5f) / GLOW_HEIGHT
        val away = maxOf(beyond(u, pictureWidth), beyond(v, pictureHeight))
        val gain = GLOW_NEAR + (GLOW_FAR - GLOW_NEAR) * away
        val i = index * 3
        val grey = light[i] * 0.3f + light[i + 1] * 0.59f + light[i + 2] * 0.11f
        fun channel(value: Float): Int =
            ((grey + (value - grey) * GLOW_SATURATION) * gain).roundToInt().coerceIn(0, 255)
        OPAQUE or (channel(light[i]) shl 16) or (channel(light[i + 1]) shl 8) or channel(light[i + 2])
    }
}

/** Dentro de la imagen, tal cual; fuera, de vuelta hacia dentro y más despacio. */
private fun mirrored(at: Float): Float = when {
    at < 0f -> -at * MIRROR_PACE
    at > 1f -> 1f - (at - 1f) * MIRROR_PACE
    else -> at
}.coerceIn(0f, 1f)

/** 0 en el borde de la imagen, 1 en el canto de la pantalla. */
private fun beyond(at: Float, picture: Float): Float {
    val margin = (1f - picture) / 2f
    if (margin <= 0f) return 0f
    val outside = maxOf(margin - at, at - (1f - margin), 0f) / margin
    return outside * outside * (3f - 2f * outside)
}

/** Media móvil a lo largo de cada línea, con el extremo repetido. */
private fun blurLines(from: FloatArray, into: FloatArray, lines: Int, length: Int, step: Int, nextLine: Int) {
    val span = 2 * BLUR_RADIUS + 1
    for (line in 0 until lines) {
        for (channel in 0 until 3) {
            val base = line * nextLine + channel
            val last = base + (length - 1) * step
            var sum = from[base] * (BLUR_RADIUS + 1)
            for (i in 1..BLUR_RADIUS) sum += from[minOf(base + i * step, last)]
            for (i in 0 until length) {
                into[base + i * step] = sum / span
                sum += from[minOf(base + (i + BLUR_RADIUS + 1) * step, last)]
                sum -= from[maxOf(base + (i - BLUR_RADIUS) * step, base)]
            }
        }
    }
}

private const val OPAQUE = 0xFF shl 24
private const val GLOW_FADE_MS = 700
private const val GLOW_NEAR = 0.74f
private const val GLOW_FAR = 0.36f
private const val GLOW_SATURATION = 1.15f
private const val MIRROR_PACE = 0.6f
private const val BLUR_RADIUS = 4
private const val BLUR_PASSES = 3
private const val GRAIN_SIZE = 64
private const val GRAIN_ALPHA = 7
