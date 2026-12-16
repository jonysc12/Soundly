package com.soundly.player.crossmix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class CrossmixNativeInstrumentedTest {
    @Test
    fun floatTransitionStartsSilentAndReturnsToDryAudio() {
        val processor = CrossmixTransitionAudioProcessor()
        try {
            processor.configureFromSink(48_000, 2)
            processor.arm(script())
            val input = buffer(8 + 32 * 2 * Float.SIZE_BYTES)
            input.putFloat(0, -0.75f)
            fillStereo(input, 32)
            processor.onInputTimestamp(0)
            processor.processFloatInPlace(input, 32, 2)

            assertEquals(8, input.position())
            assertEquals(-0.75f, input.getFloat(0), 0f)
            while (input.hasRemaining()) assertEquals(0f, input.float, 0f)

            processor.finish()
            val tail = buffer(8 + 4_096 * 2 * Float.SIZE_BYTES)
            fillStereo(tail, 4_096)
            processor.onInputTimestamp(1_500_000)
            processor.processFloatInPlace(tail, 4_096, 2)
            assertTrue(processor.idle)
            assertEquals(0.25f, tail.getFloat(tail.limit() - 8), 1e-6f)
            assertEquals(-0.5f, tail.getFloat(tail.limit() - 4), 1e-6f)
        } finally {
            processor.reset()
        }
    }

    @Test
    fun pcm16TransitionConsumesTheInputWindowAndPreservesPartialFrame() {
        val processor = CrossmixTransitionAudioProcessor()
        try {
            processor.configure(AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
            processor.arm(script())
            val input = buffer(2 + 32 * Short.SIZE_BYTES + 1)
            input.position(2)
            repeat(32) { input.putShort(8192) }
            input.put(73)
            input.flip().position(2)
            processor.onInputTimestamp(0)
            processor.queueInput(input)

            assertEquals(input.limit(), input.position())
            val output = processor.output
            repeat(32) { assertEquals(0, output.short.toInt()) }
            assertEquals(73, output.get().toInt())
            assertEquals(0, output.remaining())
        } finally {
            processor.reset()
        }
    }

    @Test
    fun bassHandoffUsesTheSameFilterOnBothStereoChannels() {
        val processor = CrossmixTransitionAudioProcessor()
        try {
            processor.configureFromSink(48_000, 2)
            processor.arm(script().copy(role = CrossmixRole.Outgoing, style = CrossmixStyle.SilkBlend))
            val frames = 4_096
            val input = buffer(frames * 2 * Float.SIZE_BYTES)
            repeat(frames) { frame ->
                val sample = 0.3f * kotlin.math.sin(2.0 * Math.PI * 82.4 * frame / 48_000).toFloat()
                input.putFloat(sample).putFloat(sample)
            }
            input.flip()
            processor.onInputTimestamp(2_825_000)
            processor.processFloatInPlace(input, frames, 2)

            repeat(frames) { assertEquals(input.float, input.float, 1e-6f) }
        } finally {
            processor.reset()
        }
    }

    @Test
    fun analyzerResamplesAcrossDecoderBuffersWithNonzeroOffsets() {
        StreamingTrackAnalyzer().use { analyzer ->
            val pcm = buffer(1 + 8 * Short.SIZE_BYTES)
            fun feed(first: Int, second: Int): FloatArray {
                pcm.clear().position(1)
                repeat(2) { pcm.putShort(first.toShort()) }
                repeat(2) { pcm.putShort(second.toShort()) }
                pcm.flip().position(1)
                val count = analyzer.feed(pcm, channels = 2, sampleRate = 44_100, capture = true)
                assertEquals(1, pcm.position())
                return FloatArray(count).also(analyzer::captureInto)
            }

            assertArrayEquals(floatArrayOf(0f, 0.25f), feed(4_096, 8_192), 0f)
            assertArrayEquals(floatArrayOf(0.5f), feed(12_288, 16_384), 0f)
        }
    }

    private fun script() = CrossmixTransitionAudioProcessor.Script(
        role = CrossmixRole.Incoming,
        style = CrossmixStyle.EqualPower,
        variation = 0,
        lengthBeats = 4f,
        anchorMs = 1_000.0,
        mediaPerBeatMs = 500.0,
        musicalBeatMs = 500.0,
        endBeat = 4f,
        calibrationMs = 0.0,
        calibrationNanos = 0L,
    )

    private fun buffer(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())

    private fun fillStereo(buffer: ByteBuffer, frames: Int) {
        buffer.position(8)
        repeat(frames) { buffer.putFloat(0.25f).putFloat(-0.5f) }
        buffer.flip().position(8)
    }
}
