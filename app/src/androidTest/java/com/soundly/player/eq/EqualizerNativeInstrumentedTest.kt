package com.soundly.player.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class EqualizerNativeInstrumentedTest {
    @Test
    fun disabledPcm16IsBitExact() {
        val processor = SoundlyEqualizerProcessor()
        try {
            processor.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
            processor.flush()
            val input = buffer(10)
            input.position(2)
            input.putShort(Short.MIN_VALUE).putShort(Short.MAX_VALUE).putShort(-1).putShort(0)
            input.flip().position(2)
            processor.queueInput(input)

            assertEquals(10, input.position())
            val output = processor.output.order(ByteOrder.nativeOrder())
            assertEquals(Short.MIN_VALUE, output.short)
            assertEquals(Short.MAX_VALUE, output.short)
            assertEquals(-1, output.short.toInt())
            assertEquals(0, output.short.toInt())
        } finally {
            processor.reset()
        }
    }

    @Test
    fun limiterProtectsTheFirstPeakWithOneGainForBothChannels() {
        val processor = SoundlyEqualizerProcessor()
        try {
            processor.setTuning(tuning(preamp = 12f, limiter = true))
            processor.configureFromSink(48_000, 2)
            val input = buffer(12)
            input.putFloat(-0.75f).putFloat(1f).putFloat(0.5f).flip().position(4)
            processor.processFloatInPlace(input, frames = 1, ch = 2)

            assertEquals(4, input.position())
            assertEquals(-0.75f, input.getFloat(0), 0f)
            assertEquals(0.96f, input.float, 1e-6f)
            assertEquals(0.48f, input.float, 1e-6f)
        } finally {
            processor.reset()
        }
    }

    @Test
    fun tuningGlideFollowsFramesAcrossDifferentBufferSizes() {
        fun render(bufferFrames: Int): FloatArray {
            val processor = SoundlyEqualizerProcessor()
            try {
                processor.configureFromSink(48_000, 1)
                processor.setTuning(tuning(preamp = 6f))
                val input = buffer(bufferFrames * Float.SIZE_BYTES)
                val output = FloatArray(2_048)
                for (start in output.indices step bufferFrames) {
                    val frames = minOf(output.size - start, bufferFrames)
                    input.clear()
                    repeat(frames) { input.putFloat(0.1f) }
                    input.flip()
                    processor.processFloatInPlace(input, frames, 1)
                    repeat(frames) { output[start + it] = input.float }
                }
                return output
            } finally {
                processor.reset()
            }
        }

        val regular = render(64)
        assertArrayEquals(regular, render(137), 1e-6f)
        assertTrue(regular.first() in 0.1f..0.11f)
        assertTrue(regular.last() > 0.18f)
    }

    @Test
    fun bellFilterBoostsItsCenterFrequencyByTheConfiguredAmount() {
        val processor = SoundlyEqualizerProcessor()
        try {
            val gains = FloatArray(EqLayout.SLOTS)
            gains[5] = 6f
            processor.setTuning(tuning(gains = gains))
            processor.configureFromSink(48_000, 1)
            val frames = 4_800
            val input = buffer(frames * Float.SIZE_BYTES)
            repeat(frames) { frame ->
                input.putFloat((0.1 * sin(2 * PI * 1_000 * frame / 48_000)).toFloat())
            }
            input.flip()
            processor.processFloatInPlace(input, frames, 1)
            var sumSquares = 0.0
            for (frame in frames / 2 until frames) {
                val sample = input.getFloat(frame * Float.SIZE_BYTES)
                sumSquares += sample * sample
            }
            assertEquals(0.1 * Math.pow(10.0, 6.0 / 20.0) / sqrt(2.0), sqrt(sumSquares / (frames / 2)), 1e-4)
        } finally {
            processor.reset()
        }
    }

    private fun tuning(preamp: Float = 0f, limiter: Boolean = false, gains: FloatArray = FloatArray(EqLayout.SLOTS)) =
        EqTuning(true, gains, FloatArray(EqLayout.SLOTS) { EqLayout.GRAPHIC_BELL_Q }, preamp, limiter, 1f, 0f)

    private fun buffer(bytes: Int): ByteBuffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
}
