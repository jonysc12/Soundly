package com.soundly.data.canvas

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import kotlin.math.roundToInt

/**
 * Convierte una firma escaneada (tinta oscura sobre papel blanco) en trazos
 * blancos sobre transparencia, para que se lea sobre la foto oscura del artista
 * igual que los SVG teñidos.
 *
 * Mapea el alfa de cada píxel a su oscuridad (blanco-a-alfa al estilo GIMP) y
 * pinta de blanco los supervivientes. Sólo corre para cargas de firma ráster —
 * ver ArtistDetailScreen — y rechaza las imágenes que no se leen como escaneos:
 * cuando menos de [SCAN_WHITE_FRACTION] de los píxeles están casi en blanco, la
 * entrada se devuelve intacta, de modo que la *foto* de un autógrafo en persona
 * nunca se convierte en manchas blancas. La tinta PNG ya transparente pasa por
 * la misma matemática sin daño (lo transparente sigue transparente, los trazos
 * oscuros se vuelven blancos).
 */
object SignatureInkTransformation : Transformation {

    override val cacheKey = "signature-ink-v1"

    /** Luminancia por encima de esto cuenta como papel, no tinta (0..1). */
    private const val PAPER_LUMINANCE = 0.92f

    /** Proporción de papel necesaria antes de tratar la imagen como escaneo. */
    private const val SCAN_WHITE_FRACTION = 0.55f

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (width <= 0 || height <= 0) return input

        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)

        var paper = 0
        for (pixel in pixels) {
            if (luminance(pixel) >= PAPER_LUMINANCE) paper++
        }
        if (paper.toFloat() / pixels.size < SCAN_WHITE_FRACTION) return input

        for (i in pixels.indices) {
            val pixel = pixels[i]
            val inAlpha = (pixel ushr 24) / 255f
            if (inAlpha <= 0f) continue
            val darkness = 1f - luminance(pixel)
            if (darkness <= 0f) {
                pixels[i] = 0
                continue
            }
            val outAlpha = (darkness * inAlpha * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (outAlpha shl 24) or 0x00FFFFFF
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun luminance(pixel: Int): Float {
        val r = ((pixel ushr 16) and 0xFF) / 255f
        val g = ((pixel ushr 8) and 0xFF) / 255f
        val b = (pixel and 0xFF) / 255f
        return 0.299f * r + 0.587f * g + 0.114f * b
    }
}
