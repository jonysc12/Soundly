package com.soundly.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.soundly.player.crossmix.CrossmixTransitionAudioProcessor
import com.soundly.player.eq.SoundlyEqualizerProcessor
import com.soundly.player.vocal.SingVocalMixer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Abre el AudioTrack en flotante de 32 bits aunque el decodificador entregue
 * PCM de 16 bits.
 *
 * Media3 solo usa flotante si la entrada ya es de alta resolución. En una
 * canción AAC eso nunca pasa, así que el ajuste no cambiaría nada. Aquí la
 * muestra se convierte antes de llegar al sink, y el mono se aplica en este
 * mismo paso: la rama flotante de Media3 no ejecuta los procesadores propios.
 */
@UnstableApi
internal class OutputPrecisionSink(
    private val delegate: AudioSink,
    private val enableFloatOutput: Boolean,
    private val mono: MonoAudioProcessor,
    private val equalizer: SoundlyEqualizerProcessor? = null,
    private val crossmix: CrossmixTransitionAudioProcessor? = null,
    private val vocal: SingVocalMixer? = null,
    private val audible: () -> Boolean,
) : ForwardingAudioSink(delegate) {

    private var precision = false
    private var inputEncoding = C.ENCODING_INVALID
    private var channelCount = 0
    private var sampleRate = 0
    private var scratchBuffer: ByteBuffer = EMPTY
    private var pending: ByteBuffer = EMPTY
    private var bypassPending = false
    private var pendingTimeUs = 0L
    private var pendingUnits = 0
    private var lastTimestampUs = Long.MIN_VALUE
    private var streamOffsetUs = 0L

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        pending = EMPTY
        bypassPending = false
        sampleRate = inputFormat.sampleRate
        val linear = isLinearPcm(inputFormat.pcmEncoding)
        if (enableFloatOutput && linear && inputFormat.sampleRate > 0 && inputFormat.channelCount > 0) {
            val floatFormat = inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build()
            try {
                delegate.configure(floatFormat, specifiedBufferSize, outputChannels)
                precision = true
                inputEncoding = inputFormat.pcmEncoding
                channelCount = inputFormat.channelCount
                updateVocalFormat(supported = true)
                mono.setExternalFloatBypass(true)
                equalizer?.configureFromSink(inputFormat.sampleRate, inputFormat.channelCount)
                crossmix?.configureFromSink(inputFormat.sampleRate, inputFormat.channelCount)
                if (audible()) AudioOutputStatus.updateFormat(inputFormat.sampleRate, floatActive = true)
                return
            } catch (_: Exception) {
                precision = false
            }
        }
        precision = false
        mono.setExternalFloatBypass(false)
        inputEncoding = inputFormat.pcmEncoding
        channelCount = inputFormat.channelCount
        delegate.configure(inputFormat, specifiedBufferSize, outputChannels)
        updateVocalFormat(
            supported = inputEncoding == C.ENCODING_PCM_16BIT || inputEncoding == C.ENCODING_PCM_FLOAT
        )
        if (audible() && inputFormat.sampleRate > 0) {
            AudioOutputStatus.updateFormat(inputFormat.sampleRate, floatActive = false)
        }
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (presentationTimeUs != lastTimestampUs) {
            lastTimestampUs = presentationTimeUs
            crossmix?.onInputTimestamp(presentationTimeUs)
        }
        if (!drainPending()) return false
        if (!precision) {
            val mixer = vocal
            val vocalPcmSupported =
                inputEncoding == C.ENCODING_PCM_16BIT || inputEncoding == C.ENCODING_PCM_FLOAT
            // DefaultAudioSink expects the same input buffer until it accepts it.
            if (bypassPending || !vocalPcmSupported || mixer?.ready != true) {
                scratchBuffer = EMPTY
                bypassPending = !delegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                return !bypassPending
            }
            if (!buffer.hasRemaining()) return true
            val out = ensure(buffer.remaining())
            out.put(buffer).flip()
            val trackTimeUs = if (presentationTimeUs != C.TIME_UNSET && presentationTimeUs >= streamOffsetUs) {
                presentationTimeUs - streamOffsetUs
            } else -1L
            mixer.mix(out, sampleRate, channelCount, floatPcm = inputEncoding == C.ENCODING_PCM_FLOAT, trackTimeUs = trackTimeUs)
            pending = out
            pendingTimeUs = presentationTimeUs
            pendingUnits = encodedAccessUnitCount
            return drainPending()
        }
        if (!buffer.hasRemaining()) return true
        encode(buffer, presentationTimeUs, encodedAccessUnitCount)
        buffer.position(buffer.limit())
        return drainPending()
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
        crossmix?.onStreamOffset(outputStreamOffsetUs)
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun flush() {
        pending = EMPTY
        bypassPending = false
        lastTimestampUs = Long.MIN_VALUE
        vocal?.reset()
        if (precision) {
            equalizer?.flush()
            crossmix?.flush()
        }
        super.flush()
    }

    override fun reset() {
        val wasPrecision = precision
        pending = EMPTY
        bypassPending = false
        scratchBuffer = EMPTY
        precision = false
        lastTimestampUs = Long.MIN_VALUE
        streamOffsetUs = 0L
        vocal?.setFormatSupported(false)
        mono.setExternalFloatBypass(false)
        if (wasPrecision) {
            equalizer?.reset()
            crossmix?.reset()
        }
        super.reset()
    }

    private fun drainPending(): Boolean {
        if (pending === EMPTY) return true
        val accepted = delegate.handleBuffer(pending, pendingTimeUs, pendingUnits)
        if (accepted) pending = EMPTY
        return accepted
    }

    private fun encode(input: ByteBuffer, presentationTimeUs: Long, accessUnits: Int) {
        val frames = completeFrames(input.remaining())
        if (frames == 0) return
        val out = ensure(frames * channelCount * 4)
        val mixStereo = mono.isEnabled() && channelCount == 2
        val source = input.duplicate().order(ByteOrder.nativeOrder())
        val frameBytes = bytesPerFrame()
        var left = frames
        while (left > 0 && source.remaining() >= frameBytes) {
            if (mixStereo) {
                val mixed = ((readSample(source) + readSample(source)) * 0.5f).coerceIn(-1f, 1f)
                out.putFloat(mixed)
                out.putFloat(mixed)
            } else {
                repeat(channelCount) { out.putFloat(readSample(source).coerceIn(-1f, 1f)) }
            }
            left--
        }
        out.flip()
        val trackTimeUs = if (presentationTimeUs != C.TIME_UNSET && presentationTimeUs >= streamOffsetUs) {
            presentationTimeUs - streamOffsetUs
        } else -1L
        vocal?.mix(out, sampleRate, channelCount, floatPcm = true, trackTimeUs = trackTimeUs)
        equalizer?.processFloatInPlace(out, frames, channelCount)
        crossmix?.processFloatInPlace(out, frames, channelCount)
        pending = out
        pendingTimeUs = presentationTimeUs
        pendingUnits = accessUnits
    }

    private fun completeFrames(bytes: Int): Int {
        val frame = bytesPerFrame()
        if (frame <= 0) return 0
        return bytes / frame
    }

    private fun updateVocalFormat(supported: Boolean) {
        vocal?.setFormatSupported(supported && sampleRate in 8_000..384_000 && channelCount in 1..2)
    }

    private fun bytesPerFrame(): Int {
        val sample = when (inputEncoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }
        return sample * channelCount.coerceAtLeast(1)
    }

    private fun readSample(input: ByteBuffer): Float = when (inputEncoding) {
        C.ENCODING_PCM_8BIT -> ((input.get().toInt() and 0xFF) - 128) / 128f
        C.ENCODING_PCM_16BIT -> input.short / 32768f
        C.ENCODING_PCM_24BIT -> {
            val b0 = input.get().toInt() and 0xFF
            val b1 = input.get().toInt() and 0xFF
            val b2 = input.get().toInt() and 0xFF
            var value = b0 or (b1 shl 8) or (b2 shl 16)
            if (value and 0x800000 != 0) value = value or -0x1000000
            value / 8388608f
        }
        C.ENCODING_PCM_32BIT -> input.int / 2147483648f
        C.ENCODING_PCM_FLOAT -> input.float
        else -> 0f
    }

    private fun ensure(bytes: Int): ByteBuffer {
        if (scratchBuffer.capacity() < bytes || scratchBuffer === EMPTY) {
            scratchBuffer = ByteBuffer.allocateDirect(bytes.coerceAtLeast(64)).order(ByteOrder.nativeOrder())
        }
        scratchBuffer.clear()
        return scratchBuffer
    }

    private fun isLinearPcm(encoding: Int): Boolean = when (encoding) {
        C.ENCODING_PCM_8BIT,
        C.ENCODING_PCM_16BIT,
        C.ENCODING_PCM_24BIT,
        C.ENCODING_PCM_32BIT,
        C.ENCODING_PCM_FLOAT,
        -> true
        else -> false
    }

    private companion object {
        val EMPTY: ByteBuffer = ByteBuffer.allocate(0).order(ByteOrder.nativeOrder())
    }
}
