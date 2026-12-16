package com.soundly.player.crossmix

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import com.soundly.player.AutomixModels
import com.soundly.player.OnnxAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Analyses tracks for Crossmix on a quiet background thread and caches results on disk. */
@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
class CrossmixAnalysisRepository(
    context: Context,
    private val dataSourceFactory: () -> DataSource.Factory,
) {
    private val memory = ConcurrentHashMap<String, CrossmixTrackAnalysis>()
    private val neuralOpenings = ConcurrentHashMap<String, CrossmixTrackAnalysis>()
    private val neuralAnalyzer = OnnxAnalyzer.getInstance(context)
    private val inFlight = ConcurrentHashMap<String, Deferred<CrossmixTrackAnalysis?>>()
    private val failures = ConcurrentHashMap<String, String>()
    private val cacheDir = File(context.cacheDir, "crossmix-analysis-v2").also { it.mkdirs() }

    private val dispatcher = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "crossmix-analysis").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    suspend fun analyze(item: MediaItem, wholeTrack: Boolean, preferNeural: Boolean = false): CrossmixTrackAnalysis? {
        val localConfig = item.localConfiguration ?: return null
        val uri = localConfig.uri
        val mediaId = item.mediaId.ifBlank { uri.toString() }
        val streamCacheKey = localConfig.customCacheKey.orEmpty()
        val useNeural = preferNeural && AutomixModels.state.value == AutomixModels.State.Ready
        usable(memory[mediaId], wholeTrack, useNeural)?.let { return it }
        if (useNeural && !wholeTrack) {
            usable(neuralOpenings[mediaId], wholeTrack = false, requireNeural = true)?.let { return it }
        }

        val key = "$mediaId|$wholeTrack|$useNeural"
        val job = inFlight.getOrPut(key) {
            scope.async(start = CoroutineStart.LAZY) {
                val progress = Progress()
                val timeoutMs = if (wholeTrack) 60_000L else 40_000L
                try {
                    usable(read(mediaId), wholeTrack, useNeural)?.also {
                        memory[mediaId] = it
                        if (it.neuralOpeningBpm != null) neuralOpenings[mediaId] = it
                        failures.remove(mediaId)
                    }
                        ?: (
                            withTimeoutOrNull(timeoutMs) { decodeAndAnalyze(uri, streamCacheKey, wholeTrack, progress, useNeural) }
                                ?: null.also {
                                    failures[mediaId] = "timed out after ${timeoutMs / 1_000} s with " +
                                        "${progress.decodedUs / 1_000_000} s of audio decoded"
                                }
                            )?.also { analysis ->
                            failures.remove(mediaId)
                            android.util.Log.i(
                                "Crossmix",
                                "analysed $mediaId: ${analysis.analyzedMs / 1_000} s of audio in " +
                                    "${(System.currentTimeMillis() - progress.startedAt) / 1_000} s, " +
                                    "bpm ${analysis.bpm}, ${analysis.beatsMs.size} beats, " +
                                    "neuralHead=${analysis.neuralOpeningBpm != null}, neuralTail=${analysis.neuralTailBpm != null}, " +
                                    "lufs=${"%.1f".format(analysis.integratedLufs)}, complete=${analysis.complete}",
                            )
                            if (analysis.neuralOpeningBpm != null) neuralOpenings[mediaId] = analysis
                            synchronized(memory) {
                                val prev = memory[mediaId]
                                val merged = mergeAnalyses(prev, analysis)
                                memory[mediaId] = merged
                                write(mediaId, merged)
                            }
                        }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failures[mediaId] = error.message ?: error.javaClass.simpleName
                    null
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        job.start()
        return job.await()
    }

    fun cached(mediaId: String, preferNeural: Boolean = false): CrossmixTrackAnalysis? {
        val main = memory[mediaId]
        if (main != null && (!preferNeural || main.neuralOpeningBpm != null || main.neuralTailBpm != null)) {
            return main
        }
        return neuralOpenings[mediaId]?.takeIf { preferNeural && AutomixModels.state.value == AutomixModels.State.Ready } ?: main
    }

    fun lastFailure(mediaId: String): String? = failures[mediaId]

    fun release() {
        scope.cancel()
        dispatcher.close()
    }

    private class Progress {
        val startedAt = System.currentTimeMillis()
        @Volatile var decodedUs = 0L
    }

    private fun usable(analysis: CrossmixTrackAnalysis?, wholeTrack: Boolean, requireNeural: Boolean = false): CrossmixTrackAnalysis? {
        if (analysis == null) return null
        if (wholeTrack && !analysis.complete) return null
        if (requireNeural) {
            val hasNeededNeural = if (wholeTrack) {
                analysis.neuralTailBpm != null || (analysis.analyzedMs <= NeuralWindowSec * 1_000L && analysis.neuralOpeningBpm != null)
            } else {
                analysis.neuralOpeningBpm != null
            }
            if (!hasNeededNeural) return null
        }
        return analysis
    }

    private fun mergeAnalyses(existing: CrossmixTrackAnalysis?, incoming: CrossmixTrackAnalysis): CrossmixTrackAnalysis {
        if (existing == null) return incoming
        // Prefer the complete analysis as base, preserving neural data from whichever pass has it.
        val base = if (incoming.complete || !existing.complete) incoming else existing
        val other = if (base === incoming) existing else incoming
        return base.copy(
            neuralOpeningBeatsMs = if (base.neuralOpeningBeatsMs.isNotEmpty()) base.neuralOpeningBeatsMs else other.neuralOpeningBeatsMs,
            neuralOpeningDownbeatsMs = if (base.neuralOpeningDownbeatsMs.isNotEmpty()) base.neuralOpeningDownbeatsMs else other.neuralOpeningDownbeatsMs,
            neuralOpeningBpm = base.neuralOpeningBpm ?: other.neuralOpeningBpm,
            neuralTailStartMs = if (base.neuralTailBeatsMs.isNotEmpty()) base.neuralTailStartMs else other.neuralTailStartMs,
            neuralTailBeatsMs = if (base.neuralTailBeatsMs.isNotEmpty()) base.neuralTailBeatsMs else other.neuralTailBeatsMs,
            neuralTailDownbeatsMs = if (base.neuralTailDownbeatsMs.isNotEmpty()) base.neuralTailDownbeatsMs else other.neuralTailDownbeatsMs,
            neuralTailBpm = base.neuralTailBpm ?: other.neuralTailBpm,
        )
    }

    private suspend fun decodeAndAnalyze(uri: Uri, cacheKey: String, wholeTrack: Boolean, progress: Progress, useNeural: Boolean): CrossmixTrackAnalysis {
        val limitUs = if (wholeTrack) MaxTrackMs * 1_000L else HeadMs * 1_000L
        val neuralWindowSamples = NeuralWindowSec * StreamingTrackAnalyzer.SampleRate
        val opening = if (useNeural) FloatArray(neuralWindowSamples) else null
        var openingSize = 0
        // Rolling ring buffer of the final 45 seconds when decoding the full track for Beat This! tail inference.
        val tailRing = if (useNeural && wholeTrack) FloatArray(neuralWindowSamples) else null
        var tailWrite = 0
        var totalFedSamples = 0L

        var resampled = FloatArray(0)
        var result = StreamingTrackAnalyzer().use { analyzer ->
            val outcome = StreamPcmDecoder.decode(dataSourceFactory(), uri, cacheKey, limitUs) { pcm, channels, sampleRate, presentationUs ->
                val count = analyzer.feed(pcm, channels, sampleRate, capture = (opening != null && openingSize < opening.size) || tailRing != null)
                if (count > 0) {
                    if (resampled.size < count) resampled = FloatArray(maxOf(8_192, count))
                    analyzer.captureInto(resampled)
                    if (opening != null && openingSize < opening.size) {
                        val copied = minOf(count, opening.size - openingSize)
                        resampled.copyInto(opening, destinationOffset = openingSize, endIndex = copied)
                        openingSize += copied
                    }
                    if (tailRing != null) {
                        var srcPos = 0
                        while (srcPos < count) {
                            val chunk = minOf(count - srcPos, tailRing.size - tailWrite)
                            resampled.copyInto(tailRing, destinationOffset = tailWrite, startIndex = srcPos, endIndex = srcPos + chunk)
                            tailWrite = (tailWrite + chunk) % tailRing.size
                            srcPos += chunk
                        }
                        totalFedSamples += count
                    }
                }
                progress.decodedUs = presentationUs
            }
            val lastPresentationUs = outcome.lastPresentationUs
            val durationUs = outcome.durationUs
            val wholeStream = outcome.reachedEnd && (durationUs <= 0L || lastPresentationUs >= durationUs - 5_000_000L)
            val complete = wholeStream || lastPresentationUs >= MaxTrackMs * 1_000L
            if (wholeTrack && !complete) {
                error("stream ended at ${lastPresentationUs / 1_000_000} s of ${durationUs / 1_000_000} s")
            }
            analyzer.finish(complete) ?: error("only ${lastPresentationUs / 1_000_000} s of audio came through")
        }

        val minNeuralSamples = 8 * StreamingTrackAnalyzer.SampleRate
        if (opening != null && openingSize >= minNeuralSamples) {
            val headAudio = if (openingSize == opening.size) opening else opening.copyOf(openingSize)
            neuralAnalyzer.refineCrossmixBeats(headAudio)?.let { neural ->
                result = result.copy(
                    neuralOpeningBeatsMs = neural.beatPositionsMs,
                    neuralOpeningDownbeatsMs = neural.downbeatPositions,
                    neuralOpeningBpm = neural.bpm,
                    timeSignature = neural.timeSignature,
                )
            }
        }
        if (tailRing != null && totalFedSamples > neuralWindowSamples + 4 * StreamingTrackAnalyzer.SampleRate) {
            val tailLinear = FloatArray(neuralWindowSamples)
            val firstPart = neuralWindowSamples - tailWrite
            tailRing.copyInto(tailLinear, destinationOffset = 0, startIndex = tailWrite, endIndex = neuralWindowSamples)
            if (tailWrite > 0) {
                tailRing.copyInto(tailLinear, destinationOffset = firstPart, startIndex = 0, endIndex = tailWrite)
            }
            val tailStartMs = ((totalFedSamples - neuralWindowSamples) * 1_000L) / StreamingTrackAnalyzer.SampleRate
            neuralAnalyzer.refineCrossmixBeats(tailLinear)?.let { neural ->
                val shiftedBeats = LongArray(neural.beatPositionsMs.size) { neural.beatPositionsMs[it] + tailStartMs }
                val shiftedDownbeats = neural.downbeatPositions.map { it + tailStartMs }
                result = result.copy(
                    neuralTailStartMs = tailStartMs,
                    neuralTailBeatsMs = shiftedBeats,
                    neuralTailDownbeatsMs = shiftedDownbeats,
                    neuralTailBpm = neural.bpm,
                    timeSignature = neural.timeSignature,
                )
            }
        } else if (tailRing != null && result.neuralOpeningBpm != null && totalFedSamples <= neuralWindowSamples + 4 * StreamingTrackAnalyzer.SampleRate) {
            // Short track completely covered by the opening neural window.
            result = result.copy(
                neuralTailStartMs = 0L,
                neuralTailBeatsMs = result.neuralOpeningBeatsMs,
                neuralTailDownbeatsMs = result.neuralOpeningDownbeatsMs,
                neuralTailBpm = result.neuralOpeningBpm,
            )
        }
        return result
    }

    private fun read(mediaId: String): CrossmixTrackAnalysis? = runCatching {
        val file = cacheFile(mediaId)
        if (!file.exists()) return null
        DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
            if (input.readInt() != CacheVersion) return null
            CrossmixTrackAnalysis(
                analyzedMs = input.readLong(),
                complete = input.readBoolean(),
                bpm = input.readFloat().takeUnless { it.isNaN() },
                bpmConfidence = input.readFloat(),
                beatsMs = input.readLongArray(),
                barBeats = input.readIntArray(),
                sectionBars = input.readIntArray(),
                key = input.readUTF().ifBlank { null },
                keyConfidence = input.readFloat(),
                leadingSilenceEndMs = input.readLong(),
                trailingSilenceStartMs = input.readLong(),
                energy = input.readFloatArray(),
                bass = input.readFloatArray(),
                brightness = input.readFloatArray(),
                vibe = Vibe(
                    energy = input.readFloat(),
                    danceability = input.readFloat(),
                    brightness = input.readFloat(),
                    bassWeight = input.readFloat(),
                    minor = input.readBoolean(),
                ),
                vocal = input.readFloatArray(),
                neuralOpeningBeatsMs = input.readLongArray(),
                neuralOpeningDownbeatsMs = input.readLongArray().toList(),
                neuralOpeningBpm = input.readFloat().takeUnless { it.isNaN() },
                neuralTailStartMs = input.readLong(),
                neuralTailBeatsMs = input.readLongArray(),
                neuralTailDownbeatsMs = input.readLongArray().toList(),
                neuralTailBpm = input.readFloat().takeUnless { it.isNaN() },
                loudnessDb = input.readFloatArray(),
                integratedLufs = input.readFloat(),
                timeSignature = input.readInt().coerceIn(2, 6),
            ).takeIf { analysis -> analysis.barBeats.all { it in analysis.beatsMs.indices } }
        }
    }.getOrNull()

    private fun write(mediaId: String, analysis: CrossmixTrackAnalysis) = runCatching {
        val target = cacheFile(mediaId)
        val temp = File(target.parentFile, target.name + ".tmp")
        DataOutputStream(BufferedOutputStream(temp.outputStream())).use { out ->
            out.writeInt(CacheVersion)
            out.writeLong(analysis.analyzedMs)
            out.writeBoolean(analysis.complete)
            out.writeFloat(analysis.bpm ?: Float.NaN)
            out.writeFloat(analysis.bpmConfidence)
            out.writeLongArray(analysis.beatsMs)
            out.writeIntArray(analysis.barBeats)
            out.writeIntArray(analysis.sectionBars)
            out.writeUTF(analysis.key.orEmpty())
            out.writeFloat(analysis.keyConfidence)
            out.writeLong(analysis.leadingSilenceEndMs)
            out.writeLong(analysis.trailingSilenceStartMs)
            out.writeFloatArray(analysis.energy)
            out.writeFloatArray(analysis.bass)
            out.writeFloatArray(analysis.brightness)
            out.writeFloat(analysis.vibe.energy)
            out.writeFloat(analysis.vibe.danceability)
            out.writeFloat(analysis.vibe.brightness)
            out.writeFloat(analysis.vibe.bassWeight)
            out.writeBoolean(analysis.vibe.minor)
            out.writeFloatArray(analysis.vocal)
            out.writeLongArray(analysis.neuralOpeningBeatsMs)
            out.writeLongArray(analysis.neuralOpeningDownbeatsMs.toLongArray())
            out.writeFloat(analysis.neuralOpeningBpm ?: Float.NaN)
            out.writeLong(analysis.neuralTailStartMs)
            out.writeLongArray(analysis.neuralTailBeatsMs)
            out.writeLongArray(analysis.neuralTailDownbeatsMs.toLongArray())
            out.writeFloat(analysis.neuralTailBpm ?: Float.NaN)
            out.writeFloatArray(analysis.loudnessDb)
            out.writeFloat(analysis.integratedLufs)
            out.writeInt(analysis.timeSignature)
        }
        temp.renameTo(target)
    }

    private fun cacheFile(mediaId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(mediaId.toByteArray())
        return File(cacheDir, digest.joinToString("") { "%02x".format(it) })
    }

    private fun DataInputStream.readLongArray(): LongArray = LongArray(readInt().coerceIn(0, MaxCachedArray)) { readLong() }
    private fun DataInputStream.readFloatArray(): FloatArray = FloatArray(readInt().coerceIn(0, MaxCachedArray)) { readFloat() }
    private fun DataInputStream.readIntArray(): IntArray = IntArray(readInt().coerceIn(0, MaxCachedArray)) { readInt() }

    private fun DataOutputStream.writeLongArray(values: LongArray) {
        writeInt(values.size)
        values.forEach(::writeLong)
    }

    private fun DataOutputStream.writeFloatArray(values: FloatArray) {
        writeInt(values.size)
        values.forEach(::writeFloat)
    }

    private fun DataOutputStream.writeIntArray(values: IntArray) {
        writeInt(values.size)
        values.forEach(::writeInt)
    }

    private companion object {
        const val CacheVersion = 8
        const val MaxCachedArray = 200_000
        const val NeuralWindowSec = 45
        const val HeadMs = 150_000L
        const val MaxTrackMs = 15 * 60_000L
    }
}
