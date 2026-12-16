package com.soundly.player.vocal

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.tan

/**
 * Coordinates studio-grade non-causal MDX-Net vocal removal (`MdxLookaheadWorker` +
 * `InstrumentalTrackCache`) with sample-accurate windowed-sinc mixing in Rust (`RealtimeMixer`).
 *
 * - Zero playback delay (`latencyMs = 0L`) so lyrics and seekbar stay 100% synced.
 * - Uses an emergency 3-band SVF Mid-Side fallback ONLY when a track's stream cannot be decoded
 *   ahead by `MediaExtractor`, without poisoning AI for subsequent tracks.
 */
@UnstableApi
internal class SingVocalMixer(
    context: Context,
    private val onStatusChanged: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val cache = InstrumentalTrackCache()
    private val worker = MdxLookaheadWorker(appContext, cache) {
        updateCoveringState()
        onStatusChanged()
    }
    private val dspSuppressor = MidSideVocalSuppressor()

    private val mixerLock = Any()
    private var nativeMixerHandle: Long = 0L
    private var windowScratch: ByteBuffer =
        ByteBuffer.allocateDirect(DEFAULT_WINDOW_FRAMES * 4).order(ByteOrder.nativeOrder())

    private var clockAnchored = false
    private var expectedPos44k = 0.0

    @Volatile private var level = 1f
    @Volatile var supported = false
        private set
    @Volatile var failed = false
        private set
    @Volatile private var lastPlayhead44k = 0L
    @Volatile private var playheadCovered = false
    @Volatile private var trackSourcePresent = false

    /** Lookahead MDX-Net runs ahead of the playhead, introducing 0 ms of playback latency. */
    val latencyMs: Long = 0L

    val processing: Boolean
        get() = supported &&
            level < BYPASS &&
            !worker.isDecodeFailedForCurrentTrack &&
            trackSourcePresent &&
            !playheadCovered

    val ready: Boolean
        get() = supported && level < BYPASS

    fun updatePreferences(
        modelId: VocalModelId,
        quality: VocalQualityMode,
        deepClean: Boolean = false,
        preserveBassAir: Boolean = true,
    ) {
        worker.updatePreferences(modelId, quality, deepClean, preserveBassAir)
    }

    fun setPrewarmEnabled(enabled: Boolean) {
        worker.setPrewarmEnabled(enabled && VinnetNative.isLibraryLoaded && VocalModels.isAnyInstalled(appContext))
    }

    fun setTrackSource(
        mediaId: String?,
        uri: Uri?,
        cacheKey: String?,
        dataSourceFactory: DataSource.Factory?,
    ) {
        val source = if (!mediaId.isNullOrBlank() && uri != null && dataSourceFactory != null) {
            MdxLookaheadWorker.TrackSource(
                mediaId = mediaId,
                uri = uri,
                cacheKey = cacheKey.orEmpty(),
                dataSourceFactory = dataSourceFactory,
            )
        } else {
            null
        }
        trackSourcePresent = source != null
        worker.setTrack(source)
        synchronized(mixerLock) {
            clockAnchored = false
            expectedPos44k = 0.0
            if (nativeMixerHandle != 0L) VinnetNative.mixerReset(nativeMixerHandle)
        }
        playheadCovered = false
        onStatusChanged()
    }

    fun setPlaybackActive(isPlaying: Boolean) {
        worker.setPlaybackActive(isPlaying)
    }

    @Synchronized
    fun setFormatSupported(value: Boolean) {
        if (supported == value) return
        supported = value
        if (value) {
            setLevel(level)
        } else {
            worker.setActive(false)
            playheadCovered = false
        }
        onStatusChanged()
    }

    @Synchronized
    fun setLevel(value: Float) {
        level = value
        val shouldRun = supported && value < BYPASS && VinnetNative.isLibraryLoaded && VocalModels.isAnyInstalled(appContext)
        worker.setActive(shouldRun)
        if (!shouldRun) {
            playheadCovered = false
            synchronized(mixerLock) {
                if (nativeMixerHandle != 0L) VinnetNative.mixerReset(nativeMixerHandle)
            }
        } else {
            updateCoveringState()
        }
        onStatusChanged()
    }

    @Synchronized
    fun retryOnEnable() {
        failed = false
        playheadCovered = false
        dspSuppressor.requestReset()
    }

    fun reset() {
        dspSuppressor.requestReset()
        synchronized(mixerLock) {
            clockAnchored = false
            expectedPos44k = 0.0
            if (nativeMixerHandle != 0L) VinnetNative.mixerReset(nativeMixerHandle)
        }
        playheadCovered = false
        worker.onSeek()
        onStatusChanged()
    }

    fun releaseResources() {
        worker.shutdown()
        cache.clear()
        synchronized(mixerLock) {
            if (nativeMixerHandle != 0L) {
                VinnetNative.mixerDestroy(nativeMixerHandle)
                nativeMixerHandle = 0L
            }
        }
    }

    fun mix(
        buffer: ByteBuffer,
        sampleRate: Int,
        channels: Int,
        floatPcm: Boolean,
        trackTimeUs: Long,
    ) {
        val gain = level
        if (gain >= BYPASS || sampleRate <= 0 || channels !in 1..2) return

        val bytesPerSample = if (floatPcm) 4 else 2
        val frameBytes = bytesPerSample * channels
        val frames = buffer.remaining() / frameBytes
        if (frames <= 0) return

        // Emergency fallback ONLY when the current stream cannot be decoded ahead by MediaExtractor
        // or the native vocal library could not be loaded.
        if (!VinnetNative.isLibraryLoaded || worker.isDecodeFailedForCurrentTrack || !trackSourcePresent) {
            dspSuppressor.process(buffer, sampleRate, channels, floatPcm, gain)
            return
        }

        val step44k = 44_100.0 / sampleRate.toDouble()
        val frames44k = (frames * step44k).toInt().coerceAtLeast(1)

        synchronized(mixerLock) {
            if (nativeMixerHandle == 0L) {
                nativeMixerHandle = runCatching { VinnetNative.mixerCreate() }.getOrDefault(0L)
                if (nativeMixerHandle == 0L) {
                    Log.w(TAG, "No se pudo crear mixer nativo; usando respaldo DSP")
                    dspSuppressor.process(buffer, sampleRate, channels, floatPcm, gain)
                    return
                }
            }

            val nominal44k = if (trackTimeUs >= 0L) {
                val raw = trackTimeUs * 44_100.0 / 1_000_000.0
                if (!clockAnchored || abs(raw - expectedPos44k) > 2_205.0) {
                    clockAnchored = true
                    expectedPos44k = raw
                    raw
                } else {
                    // Gently track hardware clock without per-packet jitter.
                    val smoothed = expectedPos44k + (raw - expectedPos44k) * 0.05
                    expectedPos44k = smoothed
                    smoothed
                }
            } else {
                expectedPos44k
            }
            expectedPos44k = nominal44k + frames * step44k

            val centerFrame = nominal44k.roundToLong().coerceAtLeast(0L)
            lastPlayhead44k = centerFrame
            worker.updatePlayhead(centerFrame)

            val windowStart = (centerFrame - WINDOW_MARGIN_44K).coerceAtLeast(0L)
            val windowEnd = centerFrame + frames44k + WINDOW_MARGIN_44K
            val windowFrames = (windowEnd - windowStart).toInt().coerceAtLeast(frames44k + 64)
            ensureWindowScratch(windowFrames)

            val copied = cache.copyWindow(
                windowStart44k = windowStart,
                windowFrames = windowFrames,
                coreStart44k = centerFrame,
                coreEnd44k = centerFrame + frames44k,
                dst = windowScratch,
            )

            val coveredNow = copied > 0
            if (coveredNow != playheadCovered) {
                playheadCovered = coveredNow
                onStatusChanged()
            }

            VinnetNative.mixerMix(
                handle = nativeMixerHandle,
                buffer = buffer,
                offset = buffer.position(),
                length = buffer.remaining(),
                sampleRate = sampleRate,
                channels = channels,
                floatPcm = floatPcm,
                nominalStart44k = nominal44k,
                instWindow = if (copied > 0) windowScratch else null,
                instFrames = copied,
                windowStart44k = windowStart,
                targetGain = gain,
            )
        }
    }

    private fun updateCoveringState() {
        val covered = cache.isFrameReady(lastPlayhead44k)
        if (covered != playheadCovered) {
            playheadCovered = covered
        }
    }

    private fun ensureWindowScratch(frames: Int) {
        val neededBytes = frames * 4
        if (windowScratch.capacity() < neededBytes) {
            windowScratch = ByteBuffer.allocateDirect(neededBytes.coerceAtLeast(DEFAULT_WINDOW_FRAMES * 4))
                .order(ByteOrder.nativeOrder())
        }
    }

    /**
     * Emergency zero-latency 3-band SVF Mid-Side vocal suppressor (used ONLY if a stream cannot
     * be decoded ahead by `MediaExtractor`).
     */
    private class MidSideVocalSuppressor {
        @Volatile private var resetPending = false
        private var configuredSr = 0
        private var currentGain = 1f

        private var lowA1 = 0f
        private var lowA2 = 0f
        private var lowA3 = 0f
        private var lowIc1 = 0f
        private var lowIc2 = 0f

        private var highA1 = 0f
        private var highA2 = 0f
        private var highA3 = 0f
        private var highIc1 = 0f
        private var highIc2 = 0f

        fun requestReset() {
            resetPending = true
        }

        private fun ensureConfigured(sr: Int) {
            if (resetPending) {
                resetPending = false
                lowIc1 = 0f
                lowIc2 = 0f
                highIc1 = 0f
                highIc2 = 0f
            }
            if (sr == configuredSr || sr <= 0) return
            configuredSr = sr
            lowIc1 = 0f
            lowIc2 = 0f
            highIc1 = 0f
            highIc2 = 0f

            val k = 1.4142135f
            val gLow = tan(PI.toFloat() * 180f.coerceAtMost(sr * 0.42f) / sr)
            val dLow = 1f / (1f + gLow * (gLow + k))
            lowA1 = dLow
            lowA2 = gLow * dLow
            lowA3 = gLow * (gLow * dLow)

            val gHigh = tan(PI.toFloat() * 5_200f.coerceAtMost(sr * 0.42f) / sr)
            val dHigh = 1f / (1f + gHigh * (gHigh + k))
            highA1 = dHigh
            highA2 = gHigh * dHigh
            highA3 = gHigh * (gHigh * dHigh)
        }

        fun process(buffer: ByteBuffer, sr: Int, channels: Int, floatPcm: Boolean, targetGain: Float) {
            if (sr <= 0 || channels !in 1..2) return
            ensureConfigured(sr)

            val inBuf = buffer.duplicate().order(ByteOrder.nativeOrder())
            val outBuf = buffer.duplicate().order(ByteOrder.nativeOrder())
            val bytesPerSample = if (floatPcm) 4 else 2
            val frames = inBuf.remaining() / (bytesPerSample * channels)
            if (frames <= 0) return

            val gainStep = 1f / (0.020f * sr)
            val inv16 = 1f / 32_768f

            if (channels == 2) {
                repeat(frames) {
                    val l = if (floatPcm) inBuf.float else inBuf.short * inv16
                    val r = if (floatPcm) inBuf.float else inBuf.short * inv16

                    currentGain += (targetGain - currentGain) * gainStep
                    val suppression = (1f - currentGain).coerceIn(0f, 1f)

                    val mid = (l + r) * 0.5f
                    val side = (l - r) * 0.5f

                    val lv3 = mid - lowIc2
                    val lv1 = lowA1 * lowIc1 + lowA2 * lv3
                    val lv2 = lowIc2 + lowA2 * lowIc1 + lowA3 * lv3
                    lowIc1 = 2f * lv1 - lowIc1
                    lowIc2 = 2f * lv2 - lowIc2
                    val lowMid = lv2
                    val upperMid = mid - lowMid

                    val hv3 = upperMid - highIc2
                    val hv1 = highA1 * highIc1 + highA2 * hv3
                    val hv2 = highIc2 + highA2 * highIc1 + highA3 * hv3
                    highIc1 = 2f * hv1 - highIc1
                    highIc2 = 2f * hv2 - highIc2
                    val vocalMid = hv2
                    val airMid = upperMid - vocalMid

                    val vocalScale = 1f - suppression * 0.94f
                    val airScale = 1f - suppression * 0.50f
                    val sideScale = 1f + suppression * 0.14f
                    val newMid = lowMid + vocalMid * vocalScale + airMid * airScale
                    val newSide = side * sideScale

                    val outL = softLimit(newMid + newSide)
                    val outR = softLimit(newMid - newSide)
                    if (floatPcm) {
                        outBuf.putFloat(outL)
                        outBuf.putFloat(outR)
                    } else {
                        outBuf.putShort((outL * 32_767f).roundToInt().coerceIn(-32_768, 32_767).toShort())
                        outBuf.putShort((outR * 32_767f).roundToInt().coerceIn(-32_768, 32_767).toShort())
                    }
                }
            } else {
                repeat(frames) {
                    val m = if (floatPcm) inBuf.float else inBuf.short * inv16
                    currentGain += (targetGain - currentGain) * gainStep
                    val suppression = (1f - currentGain).coerceIn(0f, 1f)

                    val lv3 = m - lowIc2
                    val lv1 = lowA1 * lowIc1 + lowA2 * lv3
                    val lv2 = lowIc2 + lowA2 * lowIc1 + lowA3 * lv3
                    lowIc1 = 2f * lv1 - lowIc1
                    lowIc2 = 2f * lv2 - lowIc2
                    val lowMid = lv2
                    val upperMid = m - lowMid

                    val hv3 = upperMid - highIc2
                    val hv1 = highA1 * highIc1 + highA2 * hv3
                    val hv2 = highIc2 + highA2 * highIc1 + highA3 * hv3
                    highIc1 = 2f * hv1 - highIc1
                    highIc2 = 2f * hv2 - highIc2
                    val vocalMid = hv2
                    val airMid = upperMid - vocalMid

                    val out = softLimit(lowMid + vocalMid * (1f - suppression * 0.65f) + airMid * (1f - suppression * 0.30f))
                    if (floatPcm) {
                        outBuf.putFloat(out)
                    } else {
                        outBuf.putShort((out * 32_767f).roundToInt().coerceIn(-32_768, 32_767).toShort())
                    }
                }
            }

            if (abs(lowIc1) < 1e-12f) lowIc1 = 0f
            if (abs(lowIc2) < 1e-12f) lowIc2 = 0f
            if (abs(highIc1) < 1e-12f) highIc1 = 0f
            if (abs(highIc2) < 1e-12f) highIc2 = 0f
        }

        private fun softLimit(x: Float): Float {
            if (!x.isFinite()) return 0f
            val a = abs(x)
            if (a <= 0.96f) return x
            val over = (a - 0.96f) / 0.04f
            val shaped = 0.96f + 0.04f * (over / (1f + over))
            return if (x < 0f) -shaped else shaped
        }
    }

    companion object {
        const val BYPASS = 0.992f
        private const val TAG = "SoundlyVocal"
        private const val WINDOW_MARGIN_44K = 2_400L // ~54 ms margin for ±40 ms cross-correlation + 16-tap sinc
        private const val DEFAULT_WINDOW_FRAMES = 16_384
    }
}
