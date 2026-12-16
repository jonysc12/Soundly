package com.soundly.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class MelSpectrogramTest {

    @Test
    fun `resample de 44100 a 22050 genera la mitad exacta de muestras`() {
        val input = FloatArray(44100) { sin(2.0 * Math.PI * 440.0 * it / 44100.0).toFloat() }
        val resampled = MelSpectrogram.resample(input, 44100.0, 22050.0)
        assertEquals(22050, resampled.size)
    }

    @Test
    fun `compute genera 128 bandas mel por cuadro y cantidad correcta de cuadros`() {
        // Generar 1 segundo de audio a 22050 Hz (aprox 50 cuadros a hop=441)
        val samples = FloatArray(22050) { sin(2.0 * Math.PI * 1000.0 * it / 22050.0).toFloat() }
        val spec = MelSpectrogram.compute(samples)
        assertNotNull(spec)
        assertEquals(128, spec!!.mels)
        assertTrue(spec.frames >= 48)
        assertEquals(spec.frames * 128, spec.values.size)
    }
}
