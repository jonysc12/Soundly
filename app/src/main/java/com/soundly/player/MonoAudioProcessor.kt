package com.soundly.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * Audio processor that mixes stereo to mono in real-time.
 * It keeps 2 channels in the output but makes them identical (L=R)
 * to ensure compatibility with all hardware.
 */
@UnstableApi
class MonoAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var isMonoEnabled = false

    @Volatile
    private var externalFloatBypass = false

    fun setEnabled(enabled: Boolean) {
        isMonoEnabled = enabled
    }

    fun isEnabled(): Boolean = isMonoEnabled

    internal fun setExternalFloatBypass(bypass: Boolean) {
        externalFloatBypass = bypass
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // Keep the same format (channels and encoding); sample mixing only runs for stereo PCM.
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding

        if (!isMonoEnabled || externalFloatBypass || channels != 2) {
            // Passthrough for disabled mono, external float sink mode, mono (1ch), or multichannel (>2ch)
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        if (encoding == C.ENCODING_PCM_FLOAT) {
            val frameBytes = Float.SIZE_BYTES * 2
            while (inputBuffer.remaining() >= frameBytes) {
                val left = inputBuffer.float
                val right = inputBuffer.float
                val mixed = ((left + right) * 0.5f).coerceIn(-1f, 1f)
                outputBuffer.putFloat(mixed)
                outputBuffer.putFloat(mixed)
            }
        } else {
            val frameBytes = Short.SIZE_BYTES * 2
            while (inputBuffer.remaining() >= frameBytes) {
                val left = inputBuffer.short
                val right = inputBuffer.short
                // Mix: (L + R) / 2 using Int to avoid overflow before dividing
                val mixed = ((left.toInt() + right.toInt()) / 2).toShort()
                outputBuffer.putShort(mixed)
                outputBuffer.putShort(mixed)
            }
        }
        if (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }
}
