package com.soundly.player.eq

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.soundly.player.NativeAudioDsp
import java.nio.ByteBuffer

/** Media3 adapter for the native equalizer shared by the PCM16 and Float32 output paths. */
@UnstableApi
class SoundlyEqualizerProcessor : BaseAudioProcessor() {
    @Volatile
    private var target = EqTuning.OFF

    // Media3 owns the native state on its playback thread.
    private var sampleRate = 0
    private var channels = 0
    private var inputEncoding = C.ENCODING_PCM_16BIT
    @Volatile
    private var sinkPrecision = false
    private var handle = 0L
    private var pendingSnap: EqTuning? = EqTuning.OFF
    private var applied: EqTuning? = null
    private var bypassed = false

    fun setTuning(tuning: EqTuning) {
        target = tuning
    }

    fun configureFromSink(sr: Int, ch: Int) {
        if (sr !in 1_000..768_000 || ch !in 1..32) return
        sinkPrecision = true
        inputEncoding = C.ENCODING_PCM_FLOAT
        configureFormat(sr, ch)
    }

    private fun configureFormat(sr: Int, ch: Int) {
        if (sr != sampleRate || ch != channels) {
            releaseEngine()
            sampleRate = sr
            channels = ch
        }
        onFlush()
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) ||
            inputAudioFormat.sampleRate !in 1_000..768_000 ||
            inputAudioFormat.channelCount !in 1..32
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sinkPrecision = false
        inputEncoding = enc
        configureFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        pendingSnap = target
        bypassed = false
    }

    override fun onReset() {
        releaseEngine()
        sinkPrecision = false
        sampleRate = 0
        channels = 0
        inputEncoding = C.ENCODING_PCM_16BIT
        pendingSnap = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        if (!sinkPrecision && channels > 0) {
            val floatPcm = inputEncoding == C.ENCODING_PCM_FLOAT
            val bytesPerSample = if (floatPcm) Float.SIZE_BYTES else Short.SIZE_BYTES
            val bytesPerFrame = bytesPerSample * channels
            val frames = size / bytesPerFrame
            if (frames > 0 && render(inputBuffer, output, frames, floatPcm = floatPcm)) {
                val rendered = frames * bytesPerFrame
                inputBuffer.position(inputBuffer.position() + rendered)
                output.position(rendered)
            }
        }
        output.put(inputBuffer)
        output.flip()
    }

    fun processFloatInPlace(buffer: ByteBuffer, frames: Int, ch: Int) {
        if (sampleRate <= 0 || ch !in 1..32 || frames <= 0 ||
            frames > buffer.remaining() / (ch * Float.SIZE_BYTES)
        ) return
        if (ch != channels) configureFromSink(sampleRate, ch)
        render(buffer, buffer, frames, floatPcm = true)
    }

    private fun render(input: ByteBuffer, output: ByteBuffer, frames: Int, floatPcm: Boolean): Boolean {
        val tuning = target
        val snap = pendingSnap
        if (bypassed && applied === tuning) return false
        if (handle == 0L) {
            if ((tuning === EqTuning.OFF && (snap == null || snap === EqTuning.OFF)) ||
                !input.isDirect || !output.isDirect || !NativeAudioDsp.available
            ) return false
            handle = EqualizerNative.create(sampleRate, channels, Frequencies, Kinds)
            if (handle == 0L) return false
        }
        if (snap != null) {
            if (!applyTuning(snap, reset = true)) return false
            pendingSnap = null
        }
        if (applied !== tuning && !applyTuning(tuning, reset = applied == null)) return false

        val status = EqualizerNative.process(
            handle, input, input.position(), output, output.position(), frames, channels, floatPcm,
        )
        bypassed = status == EqualizerNative.BYPASS
        return status == EqualizerNative.RENDERED
    }

    private fun applyTuning(tuning: EqTuning, reset: Boolean): Boolean {
        if (!EqualizerNative.setTuning(
                handle, tuning.gainsDb, tuning.qs, tuning.preampDb, tuning.stereoWidth,
                tuning.balance, tuning.autoLimiter, reset,
            )
        ) return false
        applied = tuning
        return true
    }

    private fun releaseEngine() {
        if (handle != 0L) EqualizerNative.destroy(handle)
        handle = 0L
        applied = null
        bypassed = false
    }

    private companion object {
        val Frequencies = FloatArray(EqLayout.SLOTS) { EqLayout.slots[it].frequencyHz }
        val Kinds = IntArray(EqLayout.SLOTS) {
            when (EqLayout.slots[it].kind) {
                EqFilterKind.BELL -> 0
                EqFilterKind.LOW_SHELF -> 1
                EqFilterKind.HIGH_SHELF -> 2
            }
        }
    }
}
