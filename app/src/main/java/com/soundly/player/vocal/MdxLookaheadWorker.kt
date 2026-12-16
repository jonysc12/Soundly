package com.soundly.player.vocal

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.locks.LockSupport
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Lookahead non-causal MDX-Net separation engine with:
 * - Read-only Media3 CacheDataSource / local MediaExtractor decoding (never blocks ExoPlayer)
 * - Rust 16-tap Blackman-Harris windowed-sinc resampling to 44.1 kHz
 * - XNNPACK-accelerated ONNX inference with zero thread-pool spinning
 * - Raised-cosine (Hann) crossfaded chunk stitching with trimmed STFT margins
 * - Race-to-idle buffering (~18 s lookahead, then 0% CPU sleep) and PowerManager thermal pacing
 */
@UnstableApi
internal class MdxLookaheadWorker(
    context: Context,
    private val cache: InstrumentalTrackCache,
    private val onStateChanged: () -> Unit,
) {
    data class TrackSource(
        val mediaId: String,
        val uri: Uri,
        val cacheKey: String,
        val dataSourceFactory: DataSource.Factory,
    )

    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    @Volatile private var active = false
    @Volatile private var prewarmEnabled = false
    @Volatile private var playing = true
    @Volatile private var desiredModelId = VocalModelId.BALANCED
    @Volatile private var qualityMode = VocalQualityMode.BALANCED
    @Volatile private var deepCleanEnabled = false
    @Volatile private var preserveBassAirEnabled = true
    @Volatile private var currentTrack: TrackSource? = null
    @Volatile private var playhead44k: Long = 0L
    @Volatile private var generation: Long = 0L
    @Volatile private var decodeFailedForTrackKey: String? = null
    @Volatile private var runtimeUnavailable = false

    private var workerThread: Thread? = null
    private var lastIdleAtMs = 0L

    val isDecodeFailedForCurrentTrack: Boolean
        get() {
            val t = currentTrack ?: return false
            return runtimeUnavailable || decodeFailedForTrackKey == t.mediaId
        }

    fun updatePreferences(
        modelId: VocalModelId,
        quality: VocalQualityMode,
        deepClean: Boolean,
        preserveBassAir: Boolean,
    ) {
        val pipelineChanged = desiredModelId != modelId ||
            deepCleanEnabled != deepClean ||
            preserveBassAirEnabled != preserveBassAir
        desiredModelId = modelId
        qualityMode = quality
        deepCleanEnabled = deepClean
        preserveBassAirEnabled = preserveBassAir
        if (pipelineChanged) {
            generation++
            wake()
        }
    }

    fun setTrack(source: TrackSource?) {
        val prev = currentTrack
        if (prev?.mediaId == source?.mediaId && prev?.uri == source?.uri) return
        currentTrack = source
        decodeFailedForTrackKey = null
        playhead44k = 0L
        generation++
        if (source == null) {
            cache.clear()
        }
        wake()
    }

    fun updatePlayhead(frame44k: Long) {
        val prev = playhead44k
        playhead44k = frame44k.coerceAtLeast(0L)
        if (active && (abs(frame44k - prev) > 22_050L || !cache.isFrameReady(frame44k + LOW_WATERMARK_FRAMES))) {
            wake()
        }
    }

    fun setPlaybackActive(isPlaying: Boolean) {
        if (playing == isPlaying) return
        playing = isPlaying
        if (isPlaying && active) wake()
    }

    fun onSeek() {
        generation++
        wake()
    }

    @Synchronized
    fun setPrewarmEnabled(enabled: Boolean) {
        if (prewarmEnabled == enabled) return
        prewarmEnabled = enabled
        if (enabled && !runtimeUnavailable) {
            if (!VinnetNative.isLibraryLoaded) {
                runtimeUnavailable = true
                onStateChanged()
                return
            }
            lastIdleAtMs = 0L
            ensureThreadLocked()
            wake()
        } else if (!active) {
            lastIdleAtMs = SystemClock.elapsedRealtime()
            wake()
        }
    }

    @Synchronized
    fun setActive(enabled: Boolean) {
        if (active == enabled) {
            if (enabled) wake()
            return
        }
        active = enabled
        if (enabled) {
            if (!VinnetNative.isLibraryLoaded) {
                runtimeUnavailable = true
                decodeFailedForTrackKey = null
                onStateChanged()
                return
            }
            runtimeUnavailable = false
            decodeFailedForTrackKey = null
            lastIdleAtMs = 0L
            ensureThreadLocked()
            wake()
        } else {
            lastIdleAtMs = SystemClock.elapsedRealtime()
            wake()
        }
    }

    @Synchronized
    fun shutdown() {
        active = false
        prewarmEnabled = false
        val t = workerThread
        workerThread = null
        if (t != null) {
            t.interrupt()
            LockSupport.unpark(t)
        }
    }

    private fun ensureThreadLocked() {
        val existing = workerThread
        if (existing != null && existing.isAlive) return
        val thread = Thread(::loop, "SoundlyVocalAI").apply { isDaemon = true }
        workerThread = thread
        thread.start()
    }

    private fun wake() {
        workerThread?.let { LockSupport.unpark(it) }
    }

    private fun currentThermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }
                .getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }

    private fun toThermalState(thermalStatus: Int): VocalThermalState = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> VocalThermalState.THROTTLED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            thermalStatus >= PowerManager.THERMAL_STATUS_LIGHT -> VocalThermalState.WARM
        else -> VocalThermalState.COOL
    }

    private fun loop() {
        if (!VinnetNative.isLibraryLoaded) {
            runtimeUnavailable = true
            onStateChanged()
            return
        }
        runCatching { VinnetNative.mdxPinWorkerThread() }

        var sessionHandle = 0L
        var loadedModelId: VocalModelId? = null
        var loadedModelPath: String? = null
        var activeDimT = 0
        var biasCalibrated = false
        var chunkSize = 0
        var mixBuf: ByteBuffer? = null
        var outBuf: ByteBuffer? = null

        var decoder: TrackDecoder? = null
        var decoderMediaKey = ""
        var activeTrackKey = ""
        var dirtyChunks = 0
        var savedFinalForTrack = false
        var emaSinglePassMs = 0f

        fun flushDiskCacheIfNeeded(force: Boolean) {
            if (activeTrackKey.isEmpty() || savedFinalForTrack) return
            val threshold = if (force) 1 else 6
            if (dirtyChunks >= threshold) {
                VocalStemDiskCache.saveAsync(appContext, activeTrackKey, cache)
                dirtyChunks = 0
                if (cache.eofFrame < Long.MAX_VALUE) {
                    savedFinalForTrack = true
                }
            }
        }

        fun ensureSessionReady(modelId: VocalModelId, modelFile: java.io.File, desiredDimT: Int): Boolean {
            if (sessionHandle != 0L && loadedModelId == modelId && loadedModelPath == modelFile.absolutePath) {
                return true
            }
            if (sessionHandle != 0L) {
                VinnetNative.mdxDestroy(sessionHandle)
                sessionHandle = 0L
            }
            if (!VinnetNative.isLibraryLoaded || !VinnetNative.available()) {
                runtimeUnavailable = true
                onStateChanged()
                return false
            }
            val thermal = currentThermalStatus()
            val threads = computeThreads(modelId, thermal)
            val h = VinnetNative.mdxCreate(
                path = modelFile.absolutePath,
                threads = threads,
                nFft = modelId.nFft,
                hop = modelId.hop,
                dimF = modelId.dimF,
                dimT = desiredDimT,
                compensate = modelId.compensate,
                outputsVocals = modelId.outputsVocals,
            )
            if (h == 0L) {
                Log.w(TAG, "No se pudo abrir sesión MDX para ${modelFile.name}")
                runtimeUnavailable = true
                onStateChanged()
                return false
            }
            sessionHandle = h
            loadedModelId = modelId
            loadedModelPath = modelFile.absolutePath
            activeDimT = desiredDimT
            biasCalibrated = false
            emaSinglePassMs = if (modelId == VocalModelId.STUDIO_HQ) 2_100f else 650f
            chunkSize = VinnetNative.mdxChunkSize(h)
            val maxBytes = modelId.chunkSize * 4
            mixBuf = ByteBuffer.allocateDirect(maxBytes).order(ByteOrder.nativeOrder())
            outBuf = ByteBuffer.allocateDirect(maxBytes).order(ByteOrder.nativeOrder())
            val cachedBiasPath = VocalModels.biasFile(appContext, modelId, modelId.dimT)?.absolutePath
            if (desiredDimT == modelId.dimT && cachedBiasPath != null) {
                biasCalibrated = VinnetNative.mdxCalibrateBias(h, cachedBiasPath, allowRun = false)
            }
            Log.i(
                TAG,
                "MDX listo: ${modelId.fileName} (dimT=$activeDimT, chunk=$chunkSize, threads=$threads, biasCached=$biasCalibrated)",
            )
            return true
        }

        try {
            while (!Thread.currentThread().isInterrupted) {
                if (!active) {
                    flushDiskCacheIfNeeded(force = true)
                    VocalEngineStatus.markIdle()
                    decoder?.close()
                    decoder = null
                    decoderMediaKey = ""

                    // Pre-warm MNN session in 0% CPU state when Estudio Vocal is enabled in Settings
                    // so tapping the player mic starts vocal separation without cold open lag.
                    if (prewarmEnabled && !runtimeUnavailable) {
                        val resolved = VocalModels.resolveInstalled(appContext, desiredModelId)
                        if (resolved != null) {
                            val (modelId, modelFile) = resolved
                            val targetPrewarmT = if (sessionHandle != 0L && loadedModelId == modelId) {
                                activeDimT
                            } else {
                                modelId.fastDimT
                            }
                            ensureSessionReady(modelId, modelFile, targetPrewarmT)
                        }
                        LockSupport.park()
                        continue
                    }

                    // Keep MNN session warm for 20 s on quick off/on toggles, then release RAM.
                    if (sessionHandle != 0L) {
                        val idleFor = SystemClock.elapsedRealtime() - lastIdleAtMs
                        if (idleFor >= IDLE_SESSION_TTL_MS) {
                            VinnetNative.mdxDestroy(sessionHandle)
                            sessionHandle = 0L
                            loadedModelId = null
                            loadedModelPath = null
                            activeDimT = 0
                            biasCalibrated = false
                            mixBuf = null
                            outBuf = null
                            Log.i(TAG, "Sesión MDX liberada por inactividad")
                            break
                        }
                        LockSupport.parkNanos((IDLE_SESSION_TTL_MS - idleFor).coerceAtLeast(100L) * 1_000_000L)
                        continue
                    }
                    break
                }

                val track = currentTrack
                if (track == null) {
                    LockSupport.parkNanos(250_000_000L)
                    continue
                }

                // Resolve installed model (preferred or fallback installed).
                val resolved = VocalModels.resolveInstalled(appContext, desiredModelId)
                if (resolved == null) {
                    VocalEngineStatus.markIdle()
                    LockSupport.parkNanos(500_000_000L)
                    continue
                }
                val (modelId, modelFile) = resolved
                val deepClean = deepCleanEnabled
                val preserveBassAir = preserveBassAirEnabled
                val trackKey = "${track.mediaId}|${modelId.name}|dc=$deepClean|ba=$preserveBassAir"

                if (cache.trackKey != trackKey) {
                    flushDiskCacheIfNeeded(force = true)
                    cache.resetForTrack(trackKey)
                    activeTrackKey = trackKey
                    dirtyChunks = 0
                    savedFinalForTrack = false
                    val loadedPages = VocalStemDiskCache.loadInto(appContext, trackKey, cache)
                    val thermalNow = toThermalState(currentThermalStatus())
                    VocalEngineStatus.update {
                        it.copy(
                            activeModel = modelId,
                            fromDiskCache = loadedPages > 0,
                            deepCleanActive = deepClean,
                            thermalState = thermalNow,
                            engineActive = true,
                        )
                    }
                    onStateChanged()
                }

                // Determine exact contiguous audio buffered ahead of playhead.
                val head = playhead44k
                val lookaheadTarget = if (playing) LOOKAHEAD_FRAMES else PAUSED_LOOKAHEAD_FRAMES
                val missingFrame = cache.firstMissingFrame(head, lookaheadTarget)
                val bufferedAhead = if (missingFrame < 0L) lookaheadTarget else (missingFrame - head).coerceAtLeast(0L)
                val playheadUncovered = !cache.isFrameReady(head)

                // Progressive fast-start dim_t: start at compact burst (T=64 for 9703, T=96 for Kim)
                // and only step UP once safely buffered ahead — never resize back down unless uncovered!
                val targetDimT = when {
                    playheadUncovered -> modelId.fastDimT
                    activeDimT == 0 -> modelId.dimT
                    activeDimT < modelId.midDimT && bufferedAhead >= MID_STEP_AHEAD_FRAMES -> modelId.midDimT
                    activeDimT < modelId.dimT && bufferedAhead >= FULL_STEP_AHEAD_FRAMES -> modelId.dimT
                    else -> activeDimT.coerceAtLeast(modelId.fastDimT)
                }

                if (!ensureSessionReady(modelId, modelFile, targetDimT)) {
                    LockSupport.parkNanos(1_000_000_000L)
                    continue
                }
                if (activeDimT != targetDimT) {
                    if (VinnetNative.mdxSetDimT(sessionHandle, targetDimT)) {
                        activeDimT = targetDimT
                        chunkSize = VinnetNative.mdxChunkSize(sessionHandle)
                        if (targetDimT == modelId.dimT && !biasCalibrated) {
                            val bp = VocalModels.biasFile(appContext, modelId, modelId.dimT)?.absolutePath
                            biasCalibrated = VinnetNative.mdxCalibrateBias(sessionHandle, bp, allowRun = false)
                        }
                    }
                }

                if (missingFrame < 0L) {
                    // Race-to-idle: lookahead window is full. Do any one-time idle maintenance cleanly!
                    if (activeDimT == modelId.dimT && !biasCalibrated && !deepClean) {
                        val bp = VocalModels.biasFile(appContext, modelId, modelId.dimT)?.absolutePath
                        if (VinnetNative.mdxCalibrateBias(sessionHandle, bp, allowRun = true)) {
                            biasCalibrated = true
                            Log.d(TAG, "Bias M(0) calculado y guardado en segundo plano (${modelId.name})")
                        }
                    }
                    flushDiskCacheIfNeeded(force = false)
                    LockSupport.parkNanos(300_000_000L)
                    continue
                }

                val aheadFrames = bufferedAhead
                val urgent = aheadFrames < URGENT_AHEAD_FRAMES
                // Keep worker on normal/favorable priority while actively buffering so EAS keeps
                // MNN workers on Prime/Big cores; race-to-idle sleep guarantees low average CPU!
                Process.setThreadPriority(
                    if (urgent) Process.THREAD_PRIORITY_MORE_FAVORABLE
                    else Process.THREAD_PRIORITY_DEFAULT,
                )

                // Open/reuse sequential MediaCodec decoder keyed ONLY by track mediaId+uri so
                // switching models or DSP flags reuses the 24 s rolling PCM ring without re-buffering!
                val mediaKey = "${track.mediaId}|${track.uri}"
                if (decoder == null || decoderMediaKey != mediaKey) {
                    decoder?.close()
                    decoder = runCatching { TrackDecoder(appContext, track) }.onFailure { err ->
                        Log.w(TAG, "No se pudo abrir decodificador lookahead para ${track.mediaId}: ${err.message}")
                    }.getOrNull()
                    decoderMediaKey = mediaKey
                    if (decoder == null) {
                        decodeFailedForTrackKey = track.mediaId
                        onStateChanged()
                        LockSupport.parkNanos(500_000_000L)
                        continue
                    }
                }

                val genBefore = generation
                val trim = modelId.trim
                val thermal = currentThermalStatus()
                val overlapRatio = effectiveOverlap(qualityMode, thermal)
                val overlapFrames = (chunkSize * overlapRatio).toInt().coerceAtLeast(trim * 2 + 4096)

                // Position chunk start so `missingFrame` falls cleanly inside `[trim .. chunkSize - trim)`.
                val hasPrevAudio = missingFrame > trim && cache.isFrameReady((missingFrame - 1024L).coerceAtLeast(0L))
                val chunkStart = if (hasPrevAudio) {
                    (missingFrame - (overlapFrames - trim)).coerceAtLeast(0L)
                } else {
                    (missingFrame - trim - START_LEAD_FRAMES).coerceAtLeast(0L)
                }

                val inDirect = mixBuf ?: continue
                val outDirect = outBuf ?: continue
                val readFrames = decoder.readRange44k(chunkStart, chunkSize, inDirect)
                if (readFrames <= 0) {
                    if (decoder.reachedEof) {
                        cache.markEof(decoder.eofFrame44k)
                        flushDiskCacheIfNeeded(force = true)
                        onStateChanged()
                    } else {
                        decodeFailedForTrackKey = track.mediaId
                        decoder.close()
                        decoder = null
                        decoderMediaKey = ""
                        onStateChanged()
                        LockSupport.parkNanos(500_000_000L)
                    }
                    continue
                }

                if (decoder.reachedEof) {
                    cache.markEof(decoder.eofFrame44k)
                }

                // If user sought or switched track while decoding, skip stale inference.
                if (!active || generation != genBefore) continue

                // Opportunistically load persisted M(0) bias in <3 ms without running M(0) live,
                // or compute it once when heavily ahead (>=14s) on non-deepClean sessions.
                if (!biasCalibrated && activeDimT == modelId.dimT && !deepClean) {
                    val bp = VocalModels.biasFile(appContext, modelId, modelId.dimT)?.absolutePath
                    val canRunNow = aheadFrames >= 44_100L * 14L
                    biasCalibrated = VinnetNative.mdxCalibrateBias(sessionHandle, bp, allowRun = canRunNow)
                }

                // Adaptive DeepClean guard: never let 2-pass UVR5 cause a buffer underrun on heavy
                // models like Estudio Pro (only run 2nd pass once cushioned ahead with safe margin).
                val aheadMs = (aheadFrames * 1000f) / 44_100f
                val thermalSevere = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    thermal >= PowerManager.THERMAL_STATUS_SEVERE
                val effectiveDeepClean = deepClean &&
                    !playheadUncovered &&
                    !thermalSevere &&
                    activeDimT == modelId.dimT &&
                    (emaSinglePassMs < 1_000f && aheadFrames >= 44_100L * 3L ||
                        aheadFrames >= DEEP_CLEAN_GUARD_FRAMES && aheadMs > emaSinglePassMs * 3.1f)

                val t0 = SystemClock.elapsedRealtime()
                val ok = VinnetNative.mdxProcessChunk(
                    handle = sessionHandle,
                    mixBuffer = inDirect,
                    outBuffer = outDirect,
                    frames = chunkSize,
                    deepClean = effectiveDeepClean,
                    preserveBassAir = preserveBassAir,
                )
                val elapsedMs = (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
                if (!ok) {
                    Log.w(TAG, "Fallo en inferencia MDX (${elapsedMs}ms)")
                    LockSupport.parkNanos(250_000_000L)
                    continue
                }
                val singlePassEstimate = if (effectiveDeepClean) elapsedMs * 0.5f else elapsedMs.toFloat()
                if (activeDimT == modelId.dimT) {
                    emaSinglePassMs = emaSinglePassMs * 0.6f + singlePassEstimate * 0.4f
                }

                val chunkAudioMs = (chunkSize * 1000f) / 44_100f
                val speedFactor = chunkAudioMs / elapsedMs.toFloat()
                Log.d(
                    TAG,
                    "MDX ${modelId.name} T=$activeDimT dc=$effectiveDeepClean en ${elapsedMs}ms (${"%.1f".format(speedFactor)}x, ahead=${aheadFrames / 44_100}s)",
                )

                // Publish valid interior `[validOffset .. validEnd)` discarding STFT border `trim`.
                val validStartOffset = if (chunkStart == 0L) 0 else trim
                val rawEndOffset = if (readFrames < chunkSize) readFrames else (chunkSize - trim)
                val validFrames = (rawEndOffset - validStartOffset).coerceAtLeast(0)
                if (validFrames > 0) {
                    val publishStart = chunkStart + validStartOffset
                    val crossfadeLen = if (hasPrevAudio) {
                        (missingFrame - publishStart).toInt().coerceIn(0, validFrames)
                    } else {
                        0
                    }
                    if (crossfadeLen > 0) {
                        cache.writeCrossfade(
                            expectedTrackKey = trackKey,
                            startFrame44k = publishStart,
                            stereoSrc = outDirect,
                            srcOffsetFrames = validStartOffset,
                            countFrames = crossfadeLen,
                            playhead44k = playhead44k,
                        )
                    }
                    val directLen = validFrames - crossfadeLen
                    if (directLen > 0) {
                        cache.writeDirect(
                            expectedTrackKey = trackKey,
                            startFrame44k = publishStart + crossfadeLen,
                            stereoSrc = outDirect,
                            srcOffsetFrames = validStartOffset + crossfadeLen,
                            countFrames = directLen,
                            playhead44k = playhead44k,
                        )
                    }
                    dirtyChunks++
                    if (decoder.reachedEof) {
                        flushDiskCacheIfNeeded(force = true)
                    }
                    VocalEngineStatus.update {
                        it.copy(
                            activeModel = modelId,
                            lastChunkMs = elapsedMs,
                            speedFactor = speedFactor,
                            fromDiskCache = false,
                            deepCleanActive = effectiveDeepClean,
                            thermalState = toThermalState(thermal),
                            engineActive = true,
                        )
                    }
                    onStateChanged()
                }

                // Thermal cool-down breathing space between chunks when safely ahead of the playhead.
                if (!urgent && activeDimT == modelId.dimT) {
                    val cooldownMs = effectiveCooldownMs(qualityMode, thermal)
                    if (cooldownMs > 0L) {
                        LockSupport.parkNanos(cooldownMs * 1_000_000L)
                    }
                }
            }
        } catch (_: InterruptedException) {
            // Shutdown requested
        } finally {
            flushDiskCacheIfNeeded(force = true)
            VocalEngineStatus.markIdle()
            decoder?.close()
            if (sessionHandle != 0L) VinnetNative.mdxDestroy(sessionHandle)
            synchronized(this) {
                if (workerThread === Thread.currentThread()) {
                    workerThread = null
                }
            }
        }
    }

    private fun computeThreads(modelId: VocalModelId, thermalStatus: Int): Int =
        VocalDeviceAdvice.recommendedThreads(modelId, thermalStatus)

    private fun effectiveOverlap(mode: VocalQualityMode, thermalStatus: Int): Float = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> 0.14f
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 0.16f
        else -> mode.overlapRatio
    }

    private fun effectiveCooldownMs(mode: VocalQualityMode, thermalStatus: Int): Long = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> 300L
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 160L
        else -> mode.cooldownMs
    }

    /**
     * Sequential MediaCodec decoder backed by Soundly's read-only Media3 CacheDataSource (or local
     * file/URI) with a rolling 44.1 kHz stereo PCM buffer resampled via Rust's 16-tap Blackman-Harris
     * windowed-sinc resampler.
     */
    private class TrackDecoder(
        context: Context,
        private val track: TrackSource,
    ) {
        private val extractor = MediaExtractor()
        private var mediaDataSource: ReadOnlyMedia3DataSource? = null
        private var codec: MediaCodec? = null
        private var resamplerHandle: Long = 0L

        private var sampleRate = 44_100
        private var channels = 2
        private var inputDone = false
        private var outputDone = false

        // Rolling 44.1 kHz stereo ring/window of decoded PCM so overlapping chunks never double-decode.
        private val pcmRing = ShortArray(RING_FRAMES * 2)
        private var ringStartFrame = 0L
        private var ringEndFrame = 0L
        private var trackMinPtsFrame = 0L
        private var anchored = false

        private val resampOutDirect: ByteBuffer =
            ByteBuffer.allocateDirect(RESAMP_OUT_FRAMES * 4).order(ByteOrder.nativeOrder())
        private val resampInDirect: ByteBuffer =
            ByteBuffer.allocateDirect(RESAMP_IN_BYTES).order(ByteOrder.nativeOrder())

        var reachedEof = false
            private set
        var eofFrame44k = Long.MAX_VALUE
            private set

        init {
            check(VinnetNative.isLibraryLoaded) { "Vinnet native library unavailable" }
            try {
                val uri = track.uri
                val scheme = uri.scheme?.lowercase()
                when {
                    scheme == "http" || scheme == "https" -> {
                        val ds = ReadOnlyMedia3DataSource(track.dataSourceFactory, uri, track.cacheKey)
                        mediaDataSource = ds
                        extractor.setDataSource(ds)
                    }
                    scheme == "content" -> {
                        extractor.setDataSource(context, uri, null)
                    }
                    scheme == "file" && !uri.path.isNullOrBlank() -> {
                        extractor.setDataSource(uri.path!!)
                    }
                    else -> {
                        val raw = uri.toString()
                        val file = File(raw)
                        if (file.isFile) extractor.setDataSource(file.absolutePath)
                        else {
                            val ds = ReadOnlyMedia3DataSource(track.dataSourceFactory, uri, track.cacheKey)
                            mediaDataSource = ds
                            extractor.setDataSource(ds)
                        }
                    }
                }

                var trackIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        trackIdx = i
                        format = f
                        break
                    }
                }
                require(trackIdx >= 0 && format != null) { "No audio track found" }
                extractor.selectTrack(trackIdx)
                sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 384_000)
                } else {
                    44_100
                }
                channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                } else {
                    2
                }
                val mime = format.getString(MediaFormat.KEY_MIME) ?: error("No audio MIME")
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }
                resamplerHandle = VinnetNative.resamplerCreate(sampleRate)
                check(resamplerHandle != 0L) { "Failed to create native resampler" }
            } catch (error: Throwable) {
                close()
                throw error
            }
        }

        /**
         * Fills [outDirect] with `frames` stereo 44.1 kHz `i16` frames starting at [startFrame44k],
         * zero-padding past EOF. Returns the number of real (non-padded) frames copied.
         */
        fun readRange44k(startFrame44k: Long, frames: Int, outDirect: ByteBuffer): Int {
            val needStart = startFrame44k.coerceAtLeast(0L)
            val needEnd = needStart + frames

            // Seek only if target is clearly before our rolling buffer (> 200 ms) or far ahead (> 5 s).
            val belowRing = anchored && (needStart + 8_820L) < ringStartFrame && ringStartFrame > trackMinPtsFrame
            if (belowRing || needStart > ringEndFrame + SEEK_JUMP_THRESHOLD_FRAMES) {
                seekToFrame44k(needStart)
            }

            // Decode forward until `ringEndFrame >= needEnd` or EOF.
            while (ringEndFrame < needEnd && !outputDone) {
                if (!decodeStep()) break
            }

            val leadingPad = (ringStartFrame - needStart).coerceAtLeast(0L).toInt().coerceAtMost(frames)
            val copyStart = needStart + leadingPad
            val availEnd = ringEndFrame.coerceAtMost(needEnd)
            val validCopy = (availEnd - copyStart).coerceAtLeast(0L).toInt().coerceAtMost(frames - leadingPad)

            outDirect.clear()
            val dst = outDirect.order(ByteOrder.nativeOrder()).asShortBuffer()
            if (leadingPad > 0) {
                repeat(leadingPad * 2) { dst.put(0) }
            }
            if (validCopy > 0) {
                var pos = copyStart
                var left = validCopy
                while (left > 0) {
                    val slot = (pos % RING_FRAMES).toInt()
                    val take = left.coerceAtMost(RING_FRAMES - slot)
                    dst.put(pcmRing, slot * 2, take * 2)
                    pos += take
                    left -= take
                }
            }
            val trailingPad = frames - leadingPad - validCopy
            if (trailingPad > 0) {
                repeat(trailingPad * 2) { dst.put(0) }
            }
            outDirect.position(0)
            outDirect.limit(frames * 4)
            return leadingPad + validCopy
        }

        private fun seekToFrame44k(targetFrame44k: Long) {
            val c = codec ?: return
            // Seek slightly before target so encoder priming & keyframe alignment settle cleanly.
            val targetUs = ((targetFrame44k * 1_000_000.0) / 44_100.0).roundToLong()
            val seekUs = (targetUs - 200_000L).coerceAtLeast(0L)
            extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            c.flush()
            inputDone = false
            outputDone = false
            reachedEof = false
            eofFrame44k = Long.MAX_VALUE
            anchored = false
            VinnetNative.resamplerReset(resamplerHandle, sampleRate)
            val landedUs = extractor.sampleTime.coerceAtLeast(0L)
            val landedFrame = ((landedUs * 44_100.0) / 1_000_000.0).roundToLong()
            ringStartFrame = landedFrame
            ringEndFrame = landedFrame
        }

        private fun decodeStep(): Boolean {
            val c = codec ?: return false
            val info = MediaCodec.BufferInfo()
            var produced = false
            var spins = 0
            while (!produced && !outputDone && spins < 32) {
                spins++
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(1_000L)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx)
                        val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (size < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = c.dequeueOutputBuffer(info, 1_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = c.outputFormat
                        val newRate = if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8_000, 384_000)
                        } else sampleRate
                        val newCh = if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                        } else channels
                        val enc = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else AudioFormat.ENCODING_PCM_16BIT
                        if (enc != AudioFormat.ENCODING_PCM_16BIT) {
                            Log.w(TAG, "Unsupported MediaCodec PCM encoding: $enc")
                            return false
                        }
                        if (newRate != sampleRate) {
                            sampleRate = newRate
                            VinnetNative.resamplerReset(resamplerHandle, sampleRate)
                        }
                        channels = newCh
                    }
                    outIdx >= 0 -> {
                        val outBuf = c.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            // Anchor exact timestamp on the first decoded output buffer after open/seek.
                            if (!anchored && info.presentationTimeUs >= 0L) {
                                val ptsFrame = ((info.presentationTimeUs * 44_100.0) / 1_000_000.0).roundToLong()
                                ringStartFrame = ptsFrame
                                ringEndFrame = ptsFrame
                                if (trackMinPtsFrame == 0L || ptsFrame < trackMinPtsFrame) {
                                    trackMinPtsFrame = ptsFrame
                                }
                                anchored = true
                            }
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            appendDecodedPcm(outBuf)
                            produced = true
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            reachedEof = true
                            eofFrame44k = ringEndFrame
                        }
                    }
                }
            }
            return produced || !outputDone
        }

        private fun appendDecodedPcm(buf: ByteBuffer) {
            val frameBytes = channels * 2
            var offset = buf.position()
            var remainingBytes = buf.remaining()
            val directSrc: ByteBuffer
            if (buf.isDirect) {
                directSrc = buf
            } else {
                if (remainingBytes > resampInDirect.capacity()) return
                resampInDirect.clear()
                resampInDirect.put(buf)
                resampInDirect.flip()
                directSrc = resampInDirect
                offset = 0
            }

            while (remainingBytes >= frameBytes) {
                val maxInFrames = (RESAMP_OUT_FRAMES / 2).coerceAtLeast(1024)
                val inFrames = (remainingBytes / frameBytes).coerceAtMost(maxInFrames)
                val outFrames = VinnetNative.resamplerProcessI16(
                    handle = resamplerHandle,
                    inBuffer = directSrc,
                    inOffset = offset,
                    inFrames = inFrames,
                    inChannels = channels,
                    outBuffer = resampOutDirect,
                    outCapacityFrames = RESAMP_OUT_FRAMES,
                )
                if (outFrames > 0) {
                    val srcShorts = resampOutDirect.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
                    var written = 0
                    while (written < outFrames) {
                        val slot = (ringEndFrame % RING_FRAMES).toInt()
                        val take = (outFrames - written).coerceAtMost(RING_FRAMES - slot)
                        srcShorts.position(written * 2)
                        srcShorts.get(pcmRing, slot * 2, take * 2)
                        ringEndFrame += take
                        written += take
                    }
                    if (ringEndFrame - ringStartFrame > RING_FRAMES) {
                        ringStartFrame = ringEndFrame - RING_FRAMES
                    }
                }
                val consumedBytes = inFrames * frameBytes
                offset += consumedBytes
                remainingBytes -= consumedBytes
            }
        }

        fun close() {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            codec = null
            runCatching { extractor.release() }
            runCatching { mediaDataSource?.close() }
            mediaDataSource = null
            if (resamplerHandle != 0L) {
                VinnetNative.resamplerDestroy(resamplerHandle)
                resamplerHandle = 0L
            }
        }

        companion object {
            // 24 seconds rolling 44.1 kHz decoded PCM buffer (~4.2 MB)
            private const val RING_FRAMES = 44_100 * 24
            private const val SEEK_JUMP_THRESHOLD_FRAMES = 44_100L * 5
            private const val RESAMP_OUT_FRAMES = 16_384
            private const val RESAMP_IN_BYTES = 128 * 1024
        }
    }

    private class ReadOnlyMedia3DataSource(
        private val factory: DataSource.Factory,
        private val uri: Uri,
        private val key: String,
    ) : MediaDataSource() {
        private var source: DataSource? = null
        private var position = 0L
        private var length = C.LENGTH_UNSET.toLong()
        private var ended = false

        override fun readAt(offset: Long, buffer: ByteArray, bufferOffset: Int, size: Int): Int {
            if (size == 0) return 0
            if (length != C.LENGTH_UNSET.toLong() && offset >= length) return -1
            if (source == null || offset != position) {
                if (!reopen(offset)) return -1
            }
            var total = 0
            var reopened = false
            while (total < size) {
                val current = source ?: break
                val read = current.read(buffer, bufferOffset + total, size - total)
                if (read == C.RESULT_END_OF_INPUT) {
                    if (length != C.LENGTH_UNSET.toLong() && position >= length) break
                    if (reopened || ended || !reopen(position)) break
                    reopened = true
                    continue
                }
                reopened = false
                total += read
                position += read
            }
            return if (total == 0) -1 else total
        }

        override fun getSize(): Long {
            if (length == C.LENGTH_UNSET.toLong() && source == null) runCatching { reopen(0L) }
            return if (length == C.LENGTH_UNSET.toLong()) -1L else length
        }

        override fun close() {
            runCatching { source?.close() }
            source = null
        }

        private fun reopen(offset: Long): Boolean {
            close()
            val next = factory.createDataSource()
            val specBuilder = DataSpec.Builder().setUri(uri).setPosition(offset)
            if (key.isNotBlank()) specBuilder.setKey(key)
            val opened = try {
                next.open(specBuilder.build())
            } catch (error: HttpDataSource.InvalidResponseCodeException) {
                runCatching { next.close() }
                if (error.responseCode == 416 && offset > 0) {
                    ended = true
                    if (length == C.LENGTH_UNSET.toLong()) length = offset
                    return false
                }
                throw error
            }
            val headers = next.responseHeaders
            val cr = headers.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
            if (cr != null) length = cr
            if (length == C.LENGTH_UNSET.toLong() && headers.isEmpty() && opened != C.LENGTH_UNSET.toLong()) {
                length = offset + opened
            }
            source = next
            position = offset
            return true
        }
    }

    companion object {
        private const val TAG = "MdxLookaheadWorker"
        private const val LOOKAHEAD_FRAMES = 44_100L * 18L // Keep 18 s separated ahead, then sleep
        private const val PAUSED_LOOKAHEAD_FRAMES = 44_100L * 6L
        private const val LOW_WATERMARK_FRAMES = 44_100L * 10L
        private const val URGENT_AHEAD_FRAMES = 44_100L * 5L
        private const val MID_STEP_AHEAD_FRAMES = 44_100L * 2L
        private const val FULL_STEP_AHEAD_FRAMES = (44_100L * 42L) / 10L // 4.2 s safe cushion before T=256
        private const val DEEP_CLEAN_GUARD_FRAMES = 44_100L * 8L
        private const val START_LEAD_FRAMES = 6_615L // 0.15 s before playhead for instant cross-correlation lock
        private const val IDLE_SESSION_TTL_MS = 20_000L
    }
}
