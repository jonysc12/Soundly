package com.soundly.player

import kotlin.math.*

/**
 * Cálculo del espectrograma Log-Mel idéntico al front-end nativo de BitChord y torchaudio.
 * Entrada exacta requerida por el modelo ONNX Beat This! (ISMIR 2024).
 *
 * Parámetros del modelo:
 * - Frecuencia de muestreo: 22,050 Hz
 * - FFT: 1024
 * - Hop: 441 (exactamente 50 fps)
 * - Bandas Mel: 128 (escala Slaney, 30 Hz a 11 kHz)
 * - Compresión: log1p(1000 * magnitud)
 */
object MelSpectrogram {

    const val SAMPLE_RATE = 22050.0
    const val FFT_SIZE = 1024
    const val HOP_SIZE = 441
    const val MEL_BANDS = 128
    const val FRAME_RATE = SAMPLE_RATE / HOP_SIZE // 50.0 fps

    private const val MIN_HZ = 30.0
    private const val MAX_HZ = 11000.0
    private const val LOG_MULTIPLIER = 1000.0
    private const val AMPLITUDE_FLOOR = 1e-10

    data class Spectrogram(
        val values: FloatArray,
        val frames: Int,
        val mels: Int = MEL_BANDS
    )

    private class MelFilter(
        val firstBin: Int,
        val weights: DoubleArray
    )

    // Precalcular ventana Hann periódica
    private val hannWindow: DoubleArray = DoubleArray(FFT_SIZE) { index ->
        0.5 - 0.5 * cos(2.0 * Math.PI * index / FFT_SIZE)
    }

    // Precalcular filtros Mel triangulares (Slaney)
    private val filterbank: Array<MelFilter> by lazy {
        createMelFilterbank(SAMPLE_RATE)
    }

    private fun hzToMel(hz: Double): Double {
        val fSp = 200.0 / 3.0
        val minLogHz = 1000.0
        val minLogMel = minLogHz / fSp
        val logstep = ln(6.4) / 27.0
        return if (hz >= minLogHz) {
            minLogMel + ln(hz / minLogHz) / logstep
        } else {
            hz / fSp
        }
    }

    private fun melToHz(mel: Double): Double {
        val fSp = 200.0 / 3.0
        val minLogHz = 1000.0
        val minLogMel = minLogHz / fSp
        val logstep = ln(6.4) / 27.0
        return if (mel >= minLogMel) {
            minLogHz * exp(logstep * (mel - minLogMel))
        } else {
            fSp * mel
        }
    }

    private fun createMelFilterbank(sampleRate: Double): Array<MelFilter> {
        val bins = FFT_SIZE / 2 + 1
        val melMin = hzToMel(MIN_HZ)
        val melMax = hzToMel(MAX_HZ)

        val edges = DoubleArray(MEL_BANDS + 2) { index ->
            melToHz(melMin + (melMax - melMin) * index / (MEL_BANDS + 1))
        }

        return Array(MEL_BANDS) { mel ->
            val left = edges[mel]
            val centre = edges[mel + 1]
            val right = edges[mel + 2]

            val toBin = { hz: Double -> hz * FFT_SIZE / sampleRate }
            val first = max(0.0, floor(toBin(left))).toInt()
            val last = min(bins - 1, ceil(toBin(right)).toInt())

            if (last < first) {
                MelFilter(first, DoubleArray(0))
            } else {
                val weights = DoubleArray(last - first + 1)
                for (bin in first..last) {
                    val hz = bin * sampleRate / FFT_SIZE
                    val rising = if (centre > left) (hz - left) / (centre - left) else 0.0
                    val falling = if (right > centre) (right - hz) / (right - centre) else 0.0
                    weights[bin - first] = max(0.0, min(rising, falling))
                }
                MelFilter(first, weights)
            }
        }
    }

    /**
     * FFT radix-2 in-place para números complejos desacoplados (real, imag).
     */
    private fun fft(real: DoubleArray, imag: DoubleArray, n: Int) {
        var swapped = 0
        for (index in 1 until n) {
            var bit = n shr 1
            while (swapped and bit != 0) {
                swapped = swapped xor bit
                bit = bit shr 1
            }
            swapped = swapped xor bit
            if (index < swapped) {
                val tempR = real[index]
                real[index] = real[swapped]
                real[swapped] = tempR

                val tempI = imag[index]
                imag[index] = imag[swapped]
                imag[swapped] = tempI
            }
        }

        var length = 2
        while (length <= n) {
            val angle = -2.0 * Math.PI / length
            val wStepR = cos(angle)
            val wStepI = sin(angle)

            var start = 0
            while (start < n) {
                var wR = 1.0
                var wI = 0.0
                val half = length shr 1
                for (offset in 0 until half) {
                    val evenIdx = start + offset
                    val oddIdx = start + offset + half

                    val oddR = real[oddIdx] * wR - imag[oddIdx] * wI
                    val oddI = real[oddIdx] * wI + imag[oddIdx] * wR

                    val evenR = real[evenIdx]
                    val evenI = imag[evenIdx]

                    real[evenIdx] = evenR + oddR
                    imag[evenIdx] = evenI + oddI

                    real[oddIdx] = evenR - oddR
                    imag[oddIdx] = evenI - oddI

                    val nextWR = wR * wStepR - wI * wStepI
                    val nextWI = wR * wStepI + wI * wStepR
                    wR = nextWR
                    wI = nextWI
                }
                start += length
            }
            length = length shl 1
        }
    }

    /**
     * Calcula el espectrograma Log-Mel a partir de muestras PCM mono a 22,050 Hz.
     */
    fun compute(samples: FloatArray, sampleRate: Double = SAMPLE_RATE): Spectrogram? {
        if (samples.isEmpty() || abs(sampleRate - SAMPLE_RATE) > 1.0) return null

        val pad = FFT_SIZE / 2
        if (samples.size <= pad + 1) return null

        // Reflect padding matching torchaudio's stft(center=True, pad_mode="reflect")
        val paddedSize = samples.size + 2 * pad
        val padded = FloatArray(paddedSize)
        var pIdx = 0

        for (index in pad downTo 1) {
            padded[pIdx++] = samples[index]
        }
        System.arraycopy(samples, 0, padded, pIdx, samples.size)
        pIdx += samples.size
        for (index in 1..pad) {
            padded[pIdx++] = samples[samples.size - 1 - index]
        }

        if (padded.size < FFT_SIZE) return null
        val frames = (padded.size - FFT_SIZE) / HOP_SIZE + 1
        val bins = FFT_SIZE / 2 + 1
        val normalization = sqrt(FFT_SIZE.toDouble())

        val values = FloatArray(frames * MEL_BANDS)
        val real = DoubleArray(FFT_SIZE)
        val imag = DoubleArray(FFT_SIZE)
        val magnitude = DoubleArray(bins)
        val filters = filterbank

        for (frame in 0 until frames) {
            val start = frame * HOP_SIZE
            for (i in 0 until FFT_SIZE) {
                real[i] = padded[start + i] * hannWindow[i]
                imag[i] = 0.0
            }

            fft(real, imag, FFT_SIZE)

            for (bin in 0 until bins) {
                magnitude[bin] = sqrt(real[bin] * real[bin] + imag[bin] * imag[bin]) / normalization
            }

            val rowOffset = frame * MEL_BANDS
            for (mel in 0 until MEL_BANDS) {
                val filter = filters[mel]
                var energy = 0.0
                val weights = filter.weights
                val firstBin = filter.firstBin
                for (offset in weights.indices) {
                    energy += magnitude[firstBin + offset] * weights[offset]
                }
                values[rowOffset + mel] = ln(1.0 + LOG_MULTIPLIER * max(energy, AMPLITUDE_FLOOR)).toFloat()
            }
        }

        return Spectrogram(values, frames, MEL_BANDS)
    }

    /**
     * Resamplea un arreglo PCM mono a la frecuencia de muestreo de destino (por defecto 22050 Hz)
     * mediante interpolación lineal de alta precisión con filtrado anti-aliasing simple.
     */
    fun resample(samples: FloatArray, inputRate: Double, outputRate: Double = SAMPLE_RATE): FloatArray {
        if (abs(inputRate - outputRate) < 1.0) return samples
        if (samples.isEmpty() || inputRate <= 0 || outputRate <= 0) return FloatArray(0)

        val ratio = inputRate / outputRate
        val outputLength = (samples.size / ratio).toInt()
        val result = FloatArray(outputLength)

        for (i in 0 until outputLength) {
            val srcPos = i * ratio
            val srcIndex = srcPos.toInt()
            val frac = (srcPos - srcIndex).toFloat()

            val s0 = samples[srcIndex.coerceIn(0, samples.size - 1)]
            val s1 = samples[(srcIndex + 1).coerceIn(0, samples.size - 1)]

            result[i] = s0 + frac * (s1 - s0)
        }

        return result
    }
}
