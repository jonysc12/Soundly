package com.soundly.player.video

import kotlin.math.abs

/**
 * Detecta franjas negras grabadas en el contenedor del vídeo (letterbox o pillarbox)
 * a partir de muestras pequeñas del fotograma entero.
 *
 * Es deliberadamente prudente: exige que el centro tenga luz en al menos [MIN_LIT_SAMPLES]
 * muestras con márgenes simétricos y que las filas o columnas de franja sean casi negras
 * y planas en todas las muestras vistas. Si aparece imagen en una fila o columna antes
 * considerada franja, el límite retrocede en esa misma muestra.
 */
internal class VideoBarsDetector {

    private var maxTopRows = Int.MAX_VALUE
    private var maxBottomRows = Int.MAX_VALUE
    private var maxLeftCols = Int.MAX_VALUE
    private var maxRightCols = Int.MAX_VALUE

    private var sampleWidth = 0
    private var sampleHeight = 0
    private var horizontalSymmetricLitSamples = 0
    private var verticalSymmetricLitSamples = 0

    var bars: VideoBars = VideoBars.None
        private set

    fun reset() {
        maxTopRows = Int.MAX_VALUE
        maxBottomRows = Int.MAX_VALUE
        maxLeftCols = Int.MAX_VALUE
        maxRightCols = Int.MAX_VALUE
        sampleWidth = 0
        sampleHeight = 0
        horizontalSymmetricLitSamples = 0
        verticalSymmetricLitSamples = 0
        bars = VideoBars.None
    }

    fun onSample(pixels: IntArray, width: Int, height: Int): VideoBars {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION || pixels.size < width * height) {
            return bars
        }
        if (width != sampleWidth || height != sampleHeight) {
            reset()
            sampleWidth = width
            sampleHeight = height
        }

        val topDark = countDarkRows(pixels, width, height, fromTop = true)
        val bottomDark = countDarkRows(pixels, width, height, fromTop = false)
        val leftDark = countDarkCols(pixels, width, height, fromLeft = true)
        val rightDark = countDarkCols(pixels, width, height, fromLeft = false)

        // Cualquier imagen que asome en una franja la reduce o anula al instante.
        maxTopRows = minOf(maxTopRows, topDark)
        maxBottomRows = minOf(maxBottomRows, bottomDark)
        maxLeftCols = minOf(maxLeftCols, leftDark)
        maxRightCols = minOf(maxRightCols, rightDark)

        if (centerHasLight(pixels, width, height)) {
            if (minOf(topDark, bottomDark) > 0 && abs(topDark - bottomDark) <= MAX_LINE_ASYMMETRY) {
                horizontalSymmetricLitSamples++
            }
            if (minOf(leftDark, rightDark) > 0 && abs(leftDark - rightDark) <= MAX_LINE_ASYMMETRY) {
                verticalSymmetricLitSamples++
            }
        }

        bars = resolveBars(width, height)
        return bars
    }

    private fun resolveBars(width: Int, height: Int): VideoBars {
        if (maxTopRows == Int.MAX_VALUE) return VideoBars.None

        val validHorizontal = horizontalSymmetricLitSamples >= MIN_LIT_SAMPLES &&
            minOf(maxTopRows, maxBottomRows) > 0 &&
            abs(maxTopRows - maxBottomRows) <= MAX_LINE_ASYMMETRY
        val validVertical = verticalSymmetricLitSamples >= MIN_LIT_SAMPLES &&
            minOf(maxLeftCols, maxRightCols) > 0 &&
            abs(maxLeftCols - maxRightCols) <= MAX_LINE_ASYMMETRY

        // Si los cuatro bordes siguen negros a la vez es un viñeteado o foco central, no franja de formato.
        val allSidesDark = minOf(maxTopRows, maxBottomRows) > 0 && minOf(maxLeftCols, maxRightCols) > 0
        if (allSidesDark) return VideoBars.None

        if (validHorizontal) {
            val fraction = insetBarFraction(minOf(maxTopRows, maxBottomRows), height)
            return if (fraction > 0f) VideoBars(top = fraction, bottom = fraction) else VideoBars.None
        }
        if (validVertical) {
            val fraction = insetBarFraction(minOf(maxLeftCols, maxRightCols), width)
            return if (fraction > 0f) VideoBars(left = fraction, right = fraction) else VideoBars.None
        }
        return VideoBars.None
    }

    /**
     * Redondea hacia dentro de la franja restando media línea de muestreo para que
     * la cuantización de 64x36 nunca muerda píxeles reales de la imagen.
     */
    private fun insetBarFraction(darkLines: Int, totalLines: Int): Float {
        if (darkLines <= 0 || totalLines <= 0) return 0f
        return ((darkLines - 0.5f) / totalLines.toFloat())
            .coerceIn(0f, MAX_BAR_FRACTION)
    }

    private fun countDarkRows(pixels: IntArray, width: Int, height: Int, fromTop: Boolean): Int {
        val limit = height / 2
        var count = 0
        for (step in 0 until limit) {
            val y = if (fromTop) step else height - 1 - step
            val rowOffset = y * width
            if (!isNearlyBlackAndFlat(pixels, start = rowOffset, stride = 1, length = width)) break
            count++
        }
        return count
    }

    private fun countDarkCols(pixels: IntArray, width: Int, height: Int, fromLeft: Boolean): Int {
        val limit = width / 2
        var count = 0
        for (step in 0 until limit) {
            val x = if (fromLeft) step else width - 1 - step
            if (!isNearlyBlackAndFlat(pixels, start = x, stride = width, length = height)) break
            count++
        }
        return count
    }

    private fun isNearlyBlackAndFlat(pixels: IntArray, start: Int, stride: Int, length: Int): Boolean {
        var lumaSum = 0
        var minLuma = 255
        var maxLuma = 0
        var idx = start
        for (i in 0 until length) {
            val argb = pixels[idx]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val maxCh = maxOf(r, g, b)
            if (maxCh > MAX_BAR_CHANNEL) return false
            val minCh = minOf(r, g, b)
            if (maxCh - minCh > MAX_BAR_CHROMA) return false
            val luma = (r * 77 + g * 150 + b * 29) ushr 8
            lumaSum += luma
            if (luma < minLuma) minLuma = luma
            if (luma > maxLuma) maxLuma = luma
            idx += stride
        }
        if (maxLuma - minLuma > MAX_BAR_SPREAD) return false
        return lumaSum <= MAX_BAR_MEAN_LUMA * length
    }

    private fun centerHasLight(pixels: IntArray, width: Int, height: Int): Boolean {
        val x0 = width / 4
        val x1 = width - x0
        val y0 = height / 4
        val y1 = height - y0
        val total = (x1 - x0) * (y1 - y0)
        if (total <= 0) return false

        var lumaSum = 0L
        var litPixels = 0
        for (y in y0 until y1) {
            val row = y * width
            for (x in x0 until x1) {
                val argb = pixels[row + x]
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) ushr 8
                lumaSum += luma
                if (luma >= LIT_PIXEL_LUMA) litPixels++
            }
        }
        val meanLuma = lumaSum.toFloat() / total.toFloat()
        val litFraction = litPixels.toFloat() / total.toFloat()
        return meanLuma >= MIN_CENTER_MEAN_LUMA && litFraction >= MIN_CENTER_LIT_FRACTION
    }

    companion object {
        internal const val MIN_LIT_SAMPLES = 6
        internal const val MAX_BAR_FRACTION = 0.20f
        private const val MIN_DIMENSION = 8
        private const val MAX_LINE_ASYMMETRY = 1
        private const val MAX_BAR_CHANNEL = 22
        private const val MAX_BAR_CHROMA = 10
        private const val MAX_BAR_SPREAD = 12
        private const val MAX_BAR_MEAN_LUMA = 14
        private const val LIT_PIXEL_LUMA = 32
        private const val MIN_CENTER_MEAN_LUMA = 22f
        private const val MIN_CENTER_LIT_FRACTION = 0.15f
    }
}
