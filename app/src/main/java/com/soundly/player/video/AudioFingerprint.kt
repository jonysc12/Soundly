package com.soundly.player.video

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dónde entra cada sonido, banda a banda, cada [HOP_MS].
 *
 * Son los golpes y no el sonido en sí: así dos copias de la misma grabación se
 * parecen aunque cambien el volumen, la ecualización o la compresión.
 */
internal class AudioFingerprint(
    val frames: Int,
    /** [BANDS] valores por cuadro. */
    val values: FloatArray,
    private val loudness: FloatArray,
) {
    private val quietBelow = (loudness.maxOrNull() ?: 0f) - QUIET_RANGE

    /** El momento del audio que describe el cuadro [frame]. */
    fun timeMs(frame: Double): Double = CENTER_MS + frame * HOP_MS

    /** Si en [count] cuadros desde [from] hay algo sonando durante un buen rato. */
    fun sounds(from: Int, count: Int): Boolean {
        var loud = 0
        for (i in from until min(from + count, frames)) if (loudness[i] > quietBelow) loud++
        return loud >= count * MIN_SOUNDING
    }

    companion object {
        const val SAMPLE_RATE = 11_025
        const val FFT_SIZE = 512
        const val HOP = 128
        const val BANDS = 16
        const val HOP_MS = HOP * 1_000.0 / SAMPLE_RATE
        private const val CENTER_MS = FFT_SIZE / 2 * 1_000.0 / SAMPLE_RATE

        /** En logaritmo natural de energía: unos 45 dB. */
        private const val QUIET_RANGE = 10.4f
        private const val MIN_SOUNDING = 0.3f
    }
}

/**
 * Convierte PCM en una [AudioFingerprint], sin guardar el audio.
 *
 * Puede hacer sólo una parte, desde el cuadro [firstFrame]; [join] las junta y sale lo mismo que
 * de una vez. Empieza un poco antes, porque cada cuadro se compara con los anteriores.
 */
internal class AudioFingerprinter(private val firstFrame: Int = 0) {
    private val warmUp = min(firstFrame, WARM_UP_FRAMES)

    /** Desde dónde hay que darle audio. */
    val fromUs: Long get() = max(0L, startUs(firstFrame - warmUp) - DECODER_PREROLL_US)

    /** Hasta dónde, para tener [count] cuadros. */
    fun untilUs(count: Int): Long = startUs(firstFrame + count) + DECODER_PREROLL_US

    private val resampler = Resampler(::onSample)
    private val spectrum = Spectrum()
    private val window = FloatArray(AudioFingerprint.FFT_SIZE)
    private var windowFill = 0
    private var placed = false
    private var toSkip = 0L

    private val bandEnergy = FloatArray(BANDS)
    private val recent = Array(FLUX_LAG) { FloatArray(BANDS) }
    private var frames = 0
    private var flux = FloatArray(BANDS * 4_096)
    private var loudness = FloatArray(4_096)

    fun feed(pcm: ByteBuffer, channels: Int, sampleRate: Int, presentationUs: Long) {
        if (channels <= 0 || sampleRate <= 0) return
        if (!placed) place(presentationUs, sampleRate)
        val samples = pcm.asShortBuffer()
        val skipped = min(toSkip, (samples.remaining() / channels).toLong()).toInt()
        toSkip -= skipped
        samples.position(samples.position() + skipped * channels)
        val count = samples.remaining() / channels
        resampler.begin(sampleRate, count)
        for (i in 0 until count) {
            var sum = 0
            for (channel in 0 until channels) sum += samples.get()
            resampler.push(sum / (channels * 32_768f))
        }
        resampler.drain()
    }

    fun finish(): AudioFingerprint? = join(listOf(this))

    /** El decodificador no empieza justo donde se le pide: se tira lo que sobra, o se rellena con silencio. */
    private fun place(presentationUs: Long, sampleRate: Int) {
        placed = true
        val from = (firstFrame - warmUp).toLong() * AudioFingerprint.HOP * sampleRate / AudioFingerprint.SAMPLE_RATE
        val at = (presentationUs * sampleRate / 1_000_000.0).roundToLong()
        toSkip = max(0L, from - at)
        var missing = at - from
        while (missing > 0L) {
            val count = min(missing, 4_096L).toInt()
            resampler.begin(sampleRate, count)
            repeat(count) { resampler.push(0f) }
            resampler.drain()
            missing -= count
        }
    }

    private fun onSample(value: Float) {
        window[windowFill++] = value
        if (windowFill < window.size) return
        addFrame()
        window.copyInto(window, 0, AudioFingerprint.HOP, window.size)
        windowFill = window.size - AudioFingerprint.HOP
    }

    private fun addFrame() {
        spectrum.bands(window, bandEnergy)
        if (frames == loudness.size) {
            loudness = loudness.copyOf(loudness.size * 2)
            flux = flux.copyOf(flux.size * 2)
        }
        val before = recent[frames % FLUX_LAG]
        var total = 0f
        for (band in 0 until BANDS) {
            val energy = bandEnergy[band]
            total += energy
            val level = ln(energy + FLOOR)
            flux[frames * BANDS + band] = if (frames < FLUX_LAG) 0f else max(0f, level - before[band])
            before[band] = level
        }
        loudness[frames] = ln(total + FLOOR)
        frames++
    }

    companion object {
        private const val BANDS = AudioFingerprint.BANDS

        /** La ventana es de cuatro saltos: contra el cuadro de justo antes, un golpe apenas sube. */
        private const val FLUX_LAG = 2
        private const val FLOOR = 2e-3f
        private const val WARM_UP_FRAMES = 8

        /** Lo que un decodificador tarda en sonar bien tras un salto; Opus es el que más pide, 80 ms. */
        private const val DECODER_PREROLL_US = 250_000L

        private fun startUs(frame: Int): Long = (frame * AudioFingerprint.HOP_MS * 1_000).toLong()

        /** Las partes de un mismo audio, en orden. Lo que a una le falte hasta la siguiente queda en silencio. */
        fun join(parts: List<AudioFingerprinter>): AudioFingerprint? {
            val last = parts.lastOrNull { it.frames > it.warmUp } ?: return null
            val total = last.firstFrame + last.frames - last.warmUp
            val flux = FloatArray(total * BANDS)
            val loudness = FloatArray(total) { ln(FLOOR) }
            for ((index, part) in parts.withIndex()) {
                val end = parts.getOrNull(index + 1)?.firstFrame ?: total
                val count = min(part.frames - part.warmUp, min(end, total) - part.firstFrame)
                if (count <= 0) continue
                part.flux.copyInto(flux, part.firstFrame * BANDS, part.warmUp * BANDS, (part.warmUp + count) * BANDS)
                part.loudness.copyInto(loudness, part.firstFrame, part.warmUp, part.warmUp + count)
            }
            return AudioFingerprint(frames = total, values = normalized(flux, total), loudness = loudness)
        }
    }
}

/** Cada banda en desviaciones de lo que es normal en sus ~4 s de alrededor. */
private fun normalized(flux: FloatArray, frames: Int): FloatArray {
    val bands = AudioFingerprint.BANDS
    val out = FloatArray(frames * bands)
    val sums = DoubleArray(frames + 1)
    val squares = DoubleArray(frames + 1)
    for (band in 0 until bands) {
        for (i in 0 until frames) {
            val value = flux[i * bands + band].toDouble()
            sums[i + 1] = sums[i] + value
            squares[i + 1] = squares[i] + value * value
        }
        val mean = sums[frames] / frames
        val floor = LOCAL_FLOOR * sqrt(max(0.0, squares[frames] / frames - mean * mean)) + 1e-6
        for (i in 0 until frames) {
            val from = max(0, i - LOCAL_RADIUS)
            val to = min(frames, i + LOCAL_RADIUS + 1)
            val count = to - from
            val localMean = (sums[to] - sums[from]) / count
            val variance = (squares[to] - squares[from]) / count - localMean * localMean
            val spread = max(floor, sqrt(max(0.0, variance)))
            out[i * bands + band] = ((flux[i * bands + band] - localMean) / spread).toFloat().coerceAtMost(MAX_VALUE)
        }
    }
    return out
}

private const val LOCAL_RADIUS = 172
private const val LOCAL_FLOOR = 0.3

/** Un golpe aislado enorme no puede decidir él solo. */
private const val MAX_VALUE = 6f

/**
 * A 11 025 Hz desde lo que venga. La posición de cada muestra sale de contarlas,
 * no de ir sumando: en cinco minutos un error pequeño por muestra serían fotogramas.
 */
private class Resampler(private val emit: (Float) -> Unit) {
    private var rate = 0
    private var step = 0.0
    private var half = 0
    private var kernel = emptyArray<FloatArray>()
    private var buffer = FloatArray(0)
    private var size = 0

    /** Muestra de entrada que hay en `buffer[0]`, contada desde el último cambio de frecuencia. */
    private var base = 0L
    private var emitted = 0L

    fun begin(sampleRate: Int, incoming: Int) {
        if (sampleRate != rate) configure(sampleRate)
        if (size + incoming > buffer.size) buffer = buffer.copyOf((size + incoming) * 2)
    }

    fun push(value: Float) {
        buffer[size++] = value
    }

    fun drain() {
        while (true) {
            val at = emitted * step - base
            val first = at.toInt() - half + 1
            if (first + kernel[0].size > size) break
            val phase = ((at - at.toInt()) * PHASES).roundToInt()
            val taps = kernel[phase]
            var sum = 0f
            for (i in taps.indices) sum += buffer[first + i] * taps[i]
            emit(sum)
            emitted++
        }
        val keepFrom = ((emitted * step - base).toInt() - half).coerceIn(0, size)
        buffer.copyInto(buffer, 0, keepFrom, size)
        size -= keepFrom
        base += keepFrom
    }

    private fun configure(sampleRate: Int) {
        rate = sampleRate
        step = sampleRate.toDouble() / AudioFingerprint.SAMPLE_RATE
        half = (max(1.0, step) * ZERO_CROSSINGS).toInt() + 1
        val cutoff = CUTOFF / max(1.0, step)
        kernel = Array(PHASES + 1) { phase ->
            val taps = FloatArray(half * 2) { i ->
                val distance = i - half + 1 - phase.toDouble() / PHASES
                val x = PI * distance * cutoff
                val sinc = if (x == 0.0) 1.0 else sin(x) / x
                val fade = if (kotlin.math.abs(distance) >= half) 0.0 else 0.5 + 0.5 * cos(PI * distance / half)
                (sinc * fade).toFloat()
            }
            val gain = taps.sum()
            FloatArray(taps.size) { taps[it] / gain }
        }
        // Media ventana de silencio delante, para que la primera muestra salga en su sitio.
        buffer = FloatArray(max(buffer.size, half * 4))
        size = half
        base = -half.toLong()
        emitted = 0L
    }

    private companion object {
        const val PHASES = 64
        const val ZERO_CROSSINGS = 6
        const val CUTOFF = 0.92
    }
}

/** Energía de una ventana en bandas de ancho musical, entre 100 y 5 000 Hz. */
private class Spectrum {
    private val n = AudioFingerprint.FFT_SIZE
    private val hann = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }
    private val cosines = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() }
    private val sines = FloatArray(n / 2) { -sin(2 * PI * it / n).toFloat() }
    private val reversed = IntArray(n) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(n)) }
    private val real = FloatArray(n)
    private val imaginary = FloatArray(n)

    /** Bordes en líneas del espectro; las bandas graves, más estrechas que una línea, toman al menos una. */
    private val edges = IntArray(AudioFingerprint.BANDS + 1).also { edges ->
        val ratio = (HIGH_HZ / LOW_HZ).pow(1.0 / AudioFingerprint.BANDS)
        for (i in edges.indices) {
            val line = (LOW_HZ * ratio.pow(i) * n / AudioFingerprint.SAMPLE_RATE).roundToInt()
            edges[i] = if (i == 0) line else max(line, edges[i - 1] + 1)
        }
    }

    fun bands(samples: FloatArray, out: FloatArray) {
        for (i in 0 until n) {
            real[reversed[i]] = samples[i] * hann[i]
            imaginary[i] = 0f
        }
        var length = 2
        while (length <= n) {
            val half = length / 2
            val stride = n / length
            var start = 0
            while (start < n) {
                for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val c = cosines[k * stride]
                    val s = sines[k * stride]
                    val re = real[b] * c - imaginary[b] * s
                    val im = real[b] * s + imaginary[b] * c
                    real[b] = real[a] - re
                    imaginary[b] = imaginary[a] - im
                    real[a] += re
                    imaginary[a] += im
                }
                start += length
            }
            length *= 2
        }
        for (band in out.indices) {
            var energy = 0f
            for (line in edges[band] until edges[band + 1]) {
                energy += real[line] * real[line] + imaginary[line] * imaginary[line]
            }
            out[band] = energy / (edges[band + 1] - edges[band])
        }
    }

    private companion object {
        const val LOW_HZ = 100.0
        const val HIGH_HZ = 5_000.0
    }
}
