package com.soundly.player.crossmix

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@UnstableApi
@Suppress("DEPRECATION")
class CrossmixTransitionAudioProcessor : AudioProcessor {

    data class Script(
        val role: CrossmixRole,
        val style: CrossmixStyle,
        val variation: Int,
        val lengthBeats: Float,
        val anchorMs: Double,
        val mediaPerBeatMs: Double,
        val musicalBeatMs: Double,
        val endBeat: Float,
        val calibrationMs: Double,
        val calibrationNanos: Long,
        val yieldAmount: Float = 0f,
        val swapBeat: Float = lengthBeats,
        val transport: TransportEffect? = null,
        val transportLengthMs: Float = 0f,
        val gainTrim: Float = 1f,
        /** Non-destructive live style preview: returns smoothly to dry audio instead of silencing at end. */
        val auditionMode: Boolean = false,
    )

    @Volatile private var script: Script? = null
    @Volatile private var pendingTimestampUs = Long.MIN_VALUE
    @Volatile private var streamOffsetUs = 0L
    @Volatile private var targetDelayMs = 0.0
    @Volatile private var finishing = false
    @Volatile private var fadingOut = false
    @Volatile private var silenced = false

    @Volatile var currentBeat = Float.NaN
        private set
    @Volatile var currentProgress = 0f
        private set
    @Volatile var currentDelayMs = 0.0
        private set
    @Volatile var idle = true
        private set

    @Volatile private var sampleRate = 0
    @Volatile private var channels = 0
    @Volatile private var inputEncoding = C.ENCODING_PCM_16BIT
    @Volatile private var sinkPrecision = false
    private var buffer = EmptyBuffer
    private var outputBuffer = EmptyBuffer
    private var inputEnded = false

    @Volatile private var mediaFrame = 0.0
    @Volatile private var clockValid = false
    @Volatile private var scriptHeard = false
    @Volatile private var calibrated = false
    @Volatile private var clockCorrectionMs = 0.0

    private val params = FxParams()
    private val otherParams = FxParams()
    private val dsp = Dsp()

    fun arm(script: Script) {
        finishing = false
        fadingOut = false
        silenced = false
        currentBeat = Float.NaN
        currentProgress = 0f
        scriptHeard = false
        calibrated = false
        clockCorrectionMs = 0.0
        targetDelayMs = 0.0
        this.script = script
        idle = false
    }

    fun setBeatLockDelay(delayMs: Double) {
        targetDelayMs = delayMs.coerceIn(0.0, MaxDelayMs - 10.0)
    }

    fun finish() {
        finishing = true
        targetDelayMs = 0.0
    }

    fun fadeOutNow() {
        fadingOut = true
    }

    fun clear() {
        script = null
        finishing = false
        fadingOut = false
        silenced = false
        targetDelayMs = 0.0
        currentBeat = Float.NaN
        currentProgress = 0f
        idle = true
    }

    fun onInputTimestamp(presentationTimeUs: Long) {
        pendingTimestampUs = presentationTimeUs
    }

    fun onStreamOffset(offsetUs: Long) {
        streamOffsetUs = offsetUs
    }

    fun configureFromSink(sr: Int, ch: Int) {
        if (sr <= 0 || ch !in 1..2) {
            supported = false
            sampleRate = 0
            sinkPrecision = false
            return
        }
        supported = true
        sinkPrecision = true
        sampleRate = sr
        channels = ch
        inputEncoding = C.ENCODING_PCM_FLOAT
        format = "$sr Hz, $ch ch, float32"
        if (script != null) dsp.ensure(sr)
    }

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        val encSupported = enc == C.ENCODING_PCM_16BIT ||
            enc == C.ENCODING_PCM_24BIT ||
            enc == C.ENCODING_PCM_32BIT ||
            enc == C.ENCODING_PCM_FLOAT
        supported = encSupported && inputAudioFormat.channelCount in 1..2 && inputAudioFormat.sampleRate > 0
        format = "${inputAudioFormat.sampleRate} Hz, ${inputAudioFormat.channelCount} ch, encoding $enc"
        sinkPrecision = false
        if (!supported) {
            sampleRate = 0
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        inputEncoding = enc
        if (script != null) dsp.ensure(sampleRate)
        return inputAudioFormat
    }

    @Volatile private var supported = true

    @Volatile var format = "not set up yet"
        private set

    val configured: Boolean get() = sampleRate > 0 || !supported
    val unsupported: Boolean get() = !supported || !CrossmixNative.available
    val canRender: Boolean get() = supported && sampleRate > 0 && CrossmixNative.available

    override fun isActive(): Boolean = supported


    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val bytesPerFrame = bytesPerSample(inputEncoding) * channels
        if (bytesPerFrame <= 0) return
        val output = replaceOutputBuffer(size)
        val frames = size / bytesPerFrame
        syncTimestamp()

        val active = script
        if (sinkPrecision || active == null || frames == 0 || sampleRate <= 0 || !dsp.ensure(sampleRate)) {
            output.put(inputBuffer)
            if (!sinkPrecision) {
                mediaFrame += frames
                if (active == null) idle = true
            }
        } else if (silenced) {
            repeat(size) { output.put(0) }
            inputBuffer.position(inputBuffer.limit())
            mediaFrame += frames
        } else {
            if (dsp.render(inputBuffer, output, frames, channels, active, nativeEncoding(inputEncoding))) {
                val rendered = frames * bytesPerFrame
                inputBuffer.position(inputBuffer.position() + rendered)
                output.position(rendered)
                silenceWhenDone(active)
            } else {
                mediaFrame += frames
            }
            // Preserve any partial frame at the end of a buffer.
            output.put(inputBuffer)
        }
        output.flip()
    }

    /** Processes a Float32 buffer in place when OutputPrecisionSink is active. */
    fun processFloatInPlace(buffer: ByteBuffer, frames: Int, channelCount: Int) {
        if (frames <= 0 || channelCount !in 1..2 || frames > buffer.remaining() / (channelCount * Float.SIZE_BYTES)) return
        syncTimestamp()

        val active = script
        if (active == null || sampleRate <= 0 || !dsp.ensure(sampleRate)) {
            mediaFrame += frames
            if (active == null) idle = true
        } else if (silenced) {
            val start = buffer.position()
            repeat(frames * channelCount) { buffer.putFloat(start + it * Float.SIZE_BYTES, 0f) }
            mediaFrame += frames
        } else if (dsp.render(buffer, buffer, frames, channelCount, active, nativeEncoding(C.ENCODING_PCM_FLOAT))) {
            silenceWhenDone(active)
        } else {
            mediaFrame += frames
        }
    }

    private fun syncTimestamp() {
        val timestamp = pendingTimestampUs
        if (timestamp != Long.MIN_VALUE && sampleRate > 0) {
            pendingTimestampUs = Long.MIN_VALUE
            mediaFrame = (timestamp - streamOffsetUs) * sampleRate / 1_000_000.0
            clockValid = mediaFrame > -sampleRate
        }
    }

    private fun silenceWhenDone(active: Script) {
        if (script === active && !active.auditionMode && active.role == CrossmixRole.Outgoing && currentBeat > active.endBeat) {
            silenced = true
        }
    }


    override fun queueEndOfStream() { inputEnded = true }
    override fun getOutput(): ByteBuffer = outputBuffer.also { outputBuffer = EmptyBuffer }
    override fun isEnded(): Boolean = inputEnded && outputBuffer === EmptyBuffer

    @Deprecated("Deprecated in Java")
    override fun flush() {
        outputBuffer = EmptyBuffer
        inputEnded = false
        clockValid = false
        dsp.clearState()
        if (scriptHeard) {
            if (script?.role == CrossmixRole.Incoming || script?.auditionMode == true) clear() else fadingOut = true
        }
    }

    @Deprecated("Deprecated in Java")
    override fun reset() {
        flush()
        clear()
        buffer = EmptyBuffer
        sinkPrecision = false
        sampleRate = 0
        channels = 0
        dsp.release()
        idle = true
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private fun replaceOutputBuffer(size: Int): ByteBuffer {
        if (buffer.capacity() < size || buffer === EmptyBuffer) {
            buffer = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }
        outputBuffer = buffer
        return buffer
    }


    // Media3 owns these buffers and the native renderer on its audio thread.
    private inner class Dsp {
        private var handle = 0L
        private var rate = 0
        private var controls = EmptyBuffer

        fun ensure(sampleRate: Int): Boolean {
            if (rate == sampleRate && handle != 0L) return true
            release()
            if (!CrossmixNative.available) return false
            handle = CrossmixNative.createRenderer(sampleRate)
            if (handle == 0L) return false
            rate = sampleRate
            return true
        }

        fun clearState() {
            if (handle != 0L) CrossmixNative.resetRenderer(handle)
        }

        fun release() {
            if (handle != 0L) CrossmixNative.destroyRenderer(handle)
            handle = 0L
            rate = 0
            controls = EmptyBuffer
        }

        fun render(
            input: ByteBuffer,
            output: ByteBuffer,
            frames: Int,
            channelCount: Int,
            s: Script,
            encoding: Int,
        ): Boolean {
            val sr = rate.toDouble()
            val blockCount = (frames - 1) / BlockFrames + 1
            val controlBytes = Int.SIZE_BYTES + blockCount * BlockBytes
            if (controls.capacity() < controlBytes) {
                controls = ByteBuffer.allocateDirect(max(controlBytes, 64 * BlockBytes + Int.SIZE_BYTES))
                    .order(ByteOrder.nativeOrder())
            }
            controls.clear()
            // The native renderer writes the end state into the first word.
            controls.position(Int.SIZE_BYTES)
            var processed = 0
            var beat = Float.NaN
            while (processed < frames) {
                val block = min(BlockFrames, frames - processed)
                if (clockValid && !calibrated) calibrate(s, sr)
                beat = if (clockValid) {
                    ((mediaFrame * 1_000.0 / sr + clockCorrectionMs - s.anchorMs) / s.mediaPerBeatMs).toFloat()
                } else {
                    Float.NaN
                }
                evaluate(s, beat)
                writeControls(beat)
                processed += block
                mediaFrame += block
            }

            val flags = (if (s.role == CrossmixRole.Incoming) IncomingFlag else 0) or
                (if (s.auditionMode) AuditionFlag else 0) or
                (if (finishing) FinishingFlag else 0) or
                (if (fadingOut) FadingOutFlag else 0)
            val delayMs = CrossmixNative.render(
                handle, input, input.position(), output, output.position(), frames, channelCount,
                encoding, controls, controlBytes, s.mediaPerBeatMs, s.musicalBeatMs, targetDelayMs, flags,
            )
            if (!delayMs.isFinite()) {
                mediaFrame -= frames
                if (script === s) clear()
                return false
            }
            if (!beat.isNaN()) {
                currentBeat = beat
                currentProgress = (beat / max(1f, s.lengthBeats)).coerceIn(0f, 1f)
                if (beat >= -0.5f) scriptHeard = true
            }
            currentDelayMs = delayMs
            val state = controls.getInt(0)
            val tailsQuiet = state and QuietFlag != 0
            val finished = state and FinishedFlag != 0
            val settledDelay = abs(delayMs) < 0.05
            val done = beat > s.endBeat && settledDelay && targetDelayMs <= 0.05 && tailsQuiet
            val auditionOver = s.auditionMode && beat >= s.lengthBeats && tailsQuiet
            val incomingOver = s.role == CrossmixRole.Incoming && ((finishing && finished && settledDelay) || done)
            if ((auditionOver || incomingOver) && script === s) {
                script = null
                idle = true
            }
            return true
        }

        private fun writeControls(beat: Float) {
            val orbit = if (params.orbit > 0f && !beat.isNaN()) {
                (params.orbit * sin(2.0 * PI * beat / params.orbitBeats)).toFloat()
            } else {
                0f
            }
            // Field order matches Block in crossmix_renderer.rs.
            controls.putFloat(beat)
            controls.putFloat(params.gain)
            controls.putFloat(params.lowCutHz)
            controls.putFloat(params.highCutHz)
            controls.putFloat(params.resonance)
            controls.putFloat(params.lowBand)
            controls.putFloat(params.midBand)
            controls.putFloat(params.highBand)
            controls.putFloat(params.bassCut)
            controls.putFloat(params.vocalPocket)
            controls.putFloat(params.vocalSolo)
            controls.putFloat(params.echoSend)
            controls.putFloat(params.echoBeats)
            controls.putFloat(params.echoFeedback)
            controls.putFloat(params.echoTone)
            controls.putFloat(if (params.echoPingPong) 1f else 0f)
            controls.putFloat(params.spiralMix)
            controls.putFloat(params.reverbSend)
            controls.putFloat(params.reverbSize)
            controls.putFloat(params.reverbFreeze)
            controls.putFloat(params.gateDepth)
            controls.putFloat(params.gateDivision)
            controls.putFloat(params.gateDuty)
            controls.putFloat(params.flangerMix)
            controls.putFloat(params.flangerRateHz)
            controls.putFloat(params.crush)
            controls.putFloat(params.lofiWarmth)
            controls.putFloat((params.pan + orbit).coerceIn(-1f, 1f))
            controls.putFloat(params.width)
            controls.putFloat(params.noiseLevel)
            controls.putFloat(params.noiseHz)
            controls.putFloat(params.deck.ordinal.toFloat())
            controls.putFloat(params.deckAmount)
            controls.putFloat(params.deckMark)
        }


        private fun evaluate(s: Script, beat: Float) {
            if (beat.isNaN()) {
                params.reset()
                params.gain = if (s.role == CrossmixRole.Outgoing) 1f else 0f
            } else {
                val move = s.transport
                if (move != null) {
                    move.evaluate(s.role, beat / s.lengthBeats, s.transportLengthMs, params)
                } else if (s.auditionMode) {
                    // Live style audition: hear the outgoing FX curve over ~75% then glide seamlessly back to dry!
                    val p = (beat / s.lengthBeats).coerceIn(0f, 1f)
                    val evalBeat = beat.coerceAtMost(s.lengthBeats * 0.85f)
                    s.style.evaluate(CrossmixRole.Outgoing, evalBeat, s.lengthBeats, s.swapBeat, s.variation, params)
                    // Prevent hard drop-to-zero during live audition; gently blend back to unity over final 20%
                    val recover = smooth(ramp(p, 0.78f, 1f))
                    params.gain = max(params.gain, 0.25f) * (1f - recover) + recover
                    params.highCutHz = params.highCutHz + (FxParams.OpenHz - params.highCutHz) * recover
                    params.lowCutHz *= (1f - recover)
                    params.lowBand = params.lowBand + (1f - params.lowBand) * recover
                    params.midBand = params.midBand + (1f - params.midBand) * recover
                    params.highBand = params.highBand + (1f - params.highBand) * recover
                    params.bassCut *= (1f - recover)
                    params.vocalPocket *= (1f - recover)
                    params.vocalSolo *= (1f - recover)
                    params.gateDepth *= (1f - recover)
                    params.crush *= (1f - recover)
                    params.flangerMix *= (1f - recover)
                    params.spiralMix *= (1f - recover)
                    params.noiseLevel *= (1f - recover)
                    params.echoSend *= (1f - recover)
                    params.reverbSend *= (1f - recover)
                    if (recover > 0.25f) params.deck = FxParams.Deck.Live
                } else {
                    s.style.evaluate(s.role, beat, s.lengthBeats, s.swapBeat, s.variation, params)
                    val other = if (s.role == CrossmixRole.Outgoing) CrossmixRole.Incoming else CrossmixRole.Outgoing
                    s.style.evaluate(other, beat, s.lengthBeats, s.swapBeat, s.variation, otherParams)
                    if (s.yieldAmount > 0f) {
                        s.style.yieldVocals(s.role, beat, s.lengthBeats, s.swapBeat, s.yieldAmount, params)
                        s.style.yieldVocals(other, beat, s.lengthBeats, s.swapBeat, s.yieldAmount, otherParams)
                    }
                    params.gain *= headroom(params.gain, otherParams.gain)
                    // Windowed LUFS loudness compensation on incoming, relaxing smoothly to 1.0 over 12 beats after overlap.
                    if (s.role == CrossmixRole.Incoming && abs(s.gainTrim - 1f) > 0.005f) {
                        val settle = smooth(ramp(beat, s.lengthBeats, s.lengthBeats + 12f))
                        val trimNow = s.gainTrim + (1f - s.gainTrim) * settle
                        params.gain *= trimNow
                    }
                }
            }
        }

        private fun calibrate(s: Script, sr: Double) {
            calibrated = true
            val elapsed = if (s.calibrationNanos > 0L) (System.nanoTime() - s.calibrationNanos) / 1_000_000.0 else 0.0
            val expected = s.calibrationMs + elapsed
            val clockMs = mediaFrame * 1_000.0 / sr
            clockCorrectionMs = if (abs(clockMs - expected) < 5_000.0) 0.0 else expected + 250.0 - clockMs
        }

    }

    private fun nativeEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 0
        C.ENCODING_PCM_24BIT -> 1
        C.ENCODING_PCM_32BIT -> 2
        C.ENCODING_PCM_FLOAT -> 3
        else -> -1
    }

    private companion object {
        val EmptyBuffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        const val BlockFrames = 32
        const val BlockBytes = 34 * Float.SIZE_BYTES
        const val MaxDelayMs = 450.0
        const val IncomingFlag = 1
        const val AuditionFlag = 2
        const val FinishingFlag = 4
        const val FadingOutFlag = 8
        const val QuietFlag = 1
        const val FinishedFlag = 2
    }
}
