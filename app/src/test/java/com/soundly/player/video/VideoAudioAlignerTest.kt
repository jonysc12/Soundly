package com.soundly.player.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Canciones inventadas, siempre las mismas, que pasan por el mismo camino que el audio de verdad. */
class VideoAudioAlignerTest {

    @Test
    fun `el mismo audio va sin desfase`() {
        val match = match(song(), song())
        assertEquals(1, match.map.segments.size)
        assertOffset(0, match.map.offsetAt(40_000), 15)
        assertTrue(match.score > 0.95f)
    }

    @Test
    fun `una introduccion corre todo el video`() {
        val match = match(song(), noise(34.2) + song())
        assertEquals(1, match.map.segments.size)
        assertOffset(34_200, match.map.offsetAt(0), 25)
    }

    @Test
    fun `una escena a la mitad parte el mapa en dos`() {
        val cut = 41.0
        val match = match(song(), noise(12.0) + song().part(0.0, cut) + noise(20.0) + song().part(cut, SONG_SECONDS))
        assertEquals(2, match.map.segments.size)
        assertOffset(12_000, match.map.offsetAt(5_000), 25)
        assertOffset(32_000, match.map.offsetAt(70_000), 25)
        assertOffset(41_000, match.map.segments[1].songStartMs, 250)
    }

    @Test
    fun `al video le falta un trozo`() {
        val match = match(song(), song().part(0.0, 30.0) + song().part(47.0, SONG_SECONDS))
        assertEquals(2, match.map.segments.size)
        assertOffset(0, match.map.offsetAt(10_000), 25)
        assertOffset(-17_000, match.map.offsetAt(70_000), 25)
        assertTrue(match.map.segments[1].songStartMs in 29_500..47_500)
    }

    @Test
    fun `otra frecuencia, otro volumen, otra ecualizacion y ruido`() {
        val random = Random(5)
        val rendered = (noise(7.3) + song(rate = 48_000))
        var low = 0f
        val worn = Audio(
            48_000,
            FloatArray(rendered.samples.size) { i ->
                low += 0.25f * (rendered.samples[i] - low)
                0.35f * (low + 0.3f * rendered.samples[i]) + 0.004f * (random.nextFloat() - 0.5f)
            },
        )
        val match = match(song(), worn)
        assertOffset(7_300, match.map.offsetAt(30_000), 25)
        // La base de tiempo no se va abriendo entre 44,1 y 48 kHz.
        assertEquals(1, match.map.segments.size)
    }

    @Test
    fun `un video algo mas lento se sigue a escalones cortos`() {
        val match = match(song(), song(stretch = 1.002))
        for (songMs in 5_000L..80_000L step 5_000L) {
            assertOffset((songMs * 0.002).toLong(), match.map.offsetAt(songMs), 45)
        }
    }

    @Test
    fun `otra cancion del mismo tempo no casa`() {
        assertTrue(align(song(), song(seed = 99)) is VideoAudioAligner.Result.Mismatch)
    }

    @Test
    fun `la misma cancion tocada de nuevo no casa`() {
        assertTrue(align(song(), song(looseness = 0.09)) is VideoAudioAligner.Result.Mismatch)
    }

    @Test
    fun `silencio o audio minimo no casa ni revienta`() {
        val silence = Audio(44_100, FloatArray(44_100 * 60))
        assertTrue(align(silence, silence) is VideoAudioAligner.Result.Mismatch)
        assertTrue(align(song().part(0.0, 3.0), song()) is VideoAudioAligner.Result.Mismatch)
        assertTrue(align(song(), song().part(0.0, 3.0)) is VideoAudioAligner.Result.Mismatch)
        assertNull(AudioFingerprinter().finish())
    }

    @Test
    fun `tres minutos contra seis no tardan`() {
        val long = Audio(44_100, song().samples + song(seed = 3).samples)
        val video = Audio(44_100, noise(60.0).samples + long.samples + noise(120.0).samples)
        val a = fingerprint(long)
        val b = fingerprint(video)
        VideoAudioAligner.align(a, b)
        val startedAt = System.nanoTime()
        VideoAudioAligner.align(a, b)
        val tookMs = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("tardó $tookMs ms", tookMs < 6_000)
    }

    @Test
    fun `por partes sale lo mismo que de una vez`() {
        for (rate in listOf(44_100, 48_000, 32_000)) {
            val audio = song(rate = rate)
            val whole = fingerprint(audio)
            val partFrames = 2_000
            val parts = List(whole.frames / partFrames + 1) { index ->
                AudioFingerprinter(firstFrame = index * partFrames).also { printer ->
                    // Como el decodificador: entra en el cuadro de audio anterior y se pasa un poco.
                    val from = (printer.fromUs * rate / 1_000_000 / 1_024).toInt() * 1_024
                    val to = (printer.untilUs(partFrames) * rate / 1_000_000).toInt()
                    feed(printer, audio, from, minOf(to, audio.samples.size))
                }
            }
            val joined = AudioFingerprinter.join(parts)!!
            assertEquals(whole.frames, joined.frames)
            val worst = whole.values.indices.maxOf { abs(whole.values[it] - joined.values[it]) }
            // Fuera de 44,1 kHz el corte cae entre dos muestras: menos de una muestra de diferencia.
            assertTrue("a $rate Hz se aparta $worst", worst < 0.1f)
        }
    }

    @Test
    fun `un audio que empieza tarde conserva su hora`() {
        val late = AudioFingerprinter().also { feed(it, song(), 0, song().samples.size, delayUs = 700_000L) }.finish()!!
        val match = VideoAudioAligner.align(fingerprint(song()), late)
        assertOffset(700, (match as VideoAudioAligner.Result.Match).map.offsetAt(30_000), 15)
    }

    @Test
    fun `si una parte se queda corta las demas no se corren`() {
        val audio = song()
        val partFrames = 2_000
        val parts = List(4) { index ->
            AudioFingerprinter(firstFrame = index * partFrames).also { printer ->
                val to = printer.untilUs(partFrames) - if (index == 1) 3_000_000L else 0L
                feed(printer, audio, (printer.fromUs * 44_100 / 1_000_000).toInt(), minOf((to * 44_100 / 1_000_000).toInt(), audio.samples.size))
            }
        }
        val match = VideoAudioAligner.align(fingerprint(audio), AudioFingerprinter.join(parts)!!)
        assertOffset(0, (match as VideoAudioAligner.Result.Match).map.offsetAt(60_000), 15)
    }

    private fun assertOffset(expected: Long, actual: Long, tolerance: Long) =
        assertTrue("esperaba $expected ± $tolerance y dio $actual", abs(expected - actual) <= tolerance)

    private fun match(song: Audio, video: Audio): VideoAudioAligner.Result.Match {
        val result = align(song, video)
        assertTrue("no casó: $result", result is VideoAudioAligner.Result.Match)
        return result as VideoAudioAligner.Result.Match
    }

    private fun align(song: Audio, video: Audio) =
        VideoAudioAligner.align(fingerprint(song), fingerprint(video))

    private fun fingerprint(audio: Audio): AudioFingerprint =
        AudioFingerprinter().also { feed(it, audio, 0, audio.samples.size) }.finish()!!

    /** En estéreo y a trozos desiguales, como los entrega el decodificador. */
    private fun feed(printer: AudioFingerprinter, audio: Audio, from: Int, to: Int, delayUs: Long = 0L) {
        var at = from
        var chunk = 1_024
        while (at < to) {
            val count = minOf(chunk, to - at)
            val pcm = ByteBuffer.allocate(count * 4).order(ByteOrder.nativeOrder())
            repeat(count) { i ->
                val value = (audio.samples[at + i].coerceIn(-1f, 1f) * 32_767).roundToInt().toShort()
                pcm.putShort(value).putShort(value)
            }
            pcm.flip()
            printer.feed(pcm, 2, audio.rate, at * 1_000_000L / audio.rate + delayUs)
            at += count
            chunk = if (chunk == 1_024) 960 else 1_024
        }
    }

    private class Audio(val rate: Int, val samples: FloatArray) {
        operator fun plus(other: Audio): Audio {
            // Lo de delante (ruido) se rehace a la frecuencia de lo que sigue.
            if (rate == other.rate) return Audio(rate, samples + other.samples)
            val resized = FloatArray((samples.size.toLong() * other.rate / rate).toInt()) {
                samples[(it.toLong() * rate / other.rate).toInt()]
            }
            return Audio(other.rate, resized + other.samples)
        }

        fun part(from: Double, to: Double) =
            Audio(rate, samples.copyOfRange((from * rate).toInt(), minOf(samples.size, (to * rate).toInt())))
    }

    private class Note(val at: Double, val hz: Double, val level: Double, val fade: Double)

    /** Estrofa, estribillo, estrofa, estribillo, puente, estribillo: los tres estribillos son idénticos. */
    private fun song(seed: Int = 1, rate: Int = 44_100, stretch: Double = 1.0, looseness: Double = 0.0): Audio {
        val chorus = section(Random(seed * 100 + 1))
        val sections = listOf(section(Random(seed * 100 + 2)), chorus, section(Random(seed * 100 + 3)), chorus, section(Random(seed * 100 + 4)), chorus)
        val human = Random(seed * 100 + 9)
        val out = FloatArray((SONG_SECONDS * stretch * rate).toInt())
        sections.forEachIndexed { index, notes ->
            for (note in notes) {
                val at = (index * SECTION_SECONDS + note.at + (human.nextDouble() - 0.5) * 2 * looseness) * stretch
                val first = (at * rate).toInt().coerceAtLeast(0)
                for (i in first until minOf(out.size, first + (note.fade * 5 * rate).toInt())) {
                    val t = i.toDouble() / rate - at
                    if (t < 0) continue
                    val body = sin(2 * PI * note.hz * t) + 0.5 * sin(4 * PI * note.hz * t) + 0.3 * sin(6 * PI * note.hz * t)
                    out[i] += (note.level * body * exp(-t / note.fade)).toFloat()
                }
            }
        }
        return Audio(rate, out)
    }

    private fun section(random: Random): List<Note> = buildList {
        val beat = 0.5
        for (i in 0 until (SECTION_SECONDS / beat * 2).toInt()) {
            val at = i * beat / 2
            if (i % 2 == 0) add(Note(at, 110.0, 0.16, 0.06))
            if (random.nextDouble() < 0.7) {
                val hz = 220 * 2.0.pow(random.nextInt(36) / 12.0)
                add(Note(at + random.nextDouble() * 0.03, hz, 0.05 + 0.08 * random.nextDouble(), 0.05 + 0.15 * random.nextDouble()))
            }
        }
    }

    private fun noise(seconds: Double): Audio {
        val random = Random(77)
        var level = 0f
        return Audio(
            44_100,
            FloatArray((seconds * 44_100).roundToInt()) { i ->
                if (i % 9_000 == 0) level = 0.05f + 0.15f * random.nextFloat()
                level * (random.nextFloat() - 0.5f)
            },
        )
    }

    private companion object {
        const val SECTION_SECONDS = 15.0
        const val SONG_SECONDS = 90.0
    }
}
