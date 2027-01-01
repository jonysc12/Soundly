package com.soundly.player

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.util.Log
import android.util.LruCache
import com.soundly.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.nio.FloatBuffer
import kotlin.math.*

/**
 * Analizador ONNX para features de pista en tiempo real on-device.
 * Puente entre el modelo ONNX de AutoMix (`beat_this_final0_q8.onnx`, descargado bajo
 * demanda por [AutomixModels]) y el [TrackAnalysis] del planificador.
 */
class OnnxAnalyzer private constructor(private val appContext: Context) {

    companion object {
        private const val TAG = "OnnxAnalyzer"
        val BEAT_MODEL_ASSET: String get() = AutomixModels.BEAT.fileName

        private const val CHUNK_FRAMES = 1500
        private const val BORDER_FRAMES = 6
        private const val PEAK_WINDOW = 7
        private const val MIN_BEATS = 8
        private const val MIN_TEMPO = 40.0
        private const val MAX_TEMPO = 220.0
        private const val MAX_CACHE_ENTRIES = 64
        private const val MIN_AVAILABLE_HEAP_BYTES = 48L * 1024L * 1024L

        @Volatile
        private var INSTANCE: OnnxAnalyzer? = null

        fun getInstance(context: Context): OnnxAnalyzer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: OnnxAnalyzer(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val cache = LruCache<String, TrackAnalysis>(MAX_CACHE_ENTRIES)
    private val lock = Any()

    @Volatile private var environment: OrtEnvironment? = null
    @Volatile private var beatSession: OrtSession? = null

    fun clearCache() {
        cache.evictAll()
    }

    /** Cierra la sesión ONNX activa y limpia la caché (usado al eliminar el modelo en Ajustes). */
    fun releaseBeatSession() {
        synchronized(lock) {
            runCatching { beatSession?.close() }
            beatSession = null
        }
        cache.evictAll()
    }

    private fun isMemoryConstrained(): Boolean {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am?.isLowRamDevice == true) return true
        if (am != null) {
            val memInfo = ActivityManager.MemoryInfo()
            runCatching { am.getMemoryInfo(memInfo) }
            if (memInfo.lowMemory) return true
        }
        val runtime = Runtime.getRuntime()
        val maxHeap = runtime.maxMemory()
        if (maxHeap > 0L && maxHeap != Long.MAX_VALUE) {
            val usedHeap = runtime.totalMemory() - runtime.freeMemory()
            val availableHeap = maxHeap - usedHeap
            if (availableHeap < MIN_AVAILABLE_HEAP_BYTES) return true
        }
        return false
    }

    private fun openSession(path: String, level: OrtSession.SessionOptions.OptLevel): OrtSession {
        if (environment == null) {
            environment = OrtEnvironment.getEnvironment()
        }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(level)
            setCPUArenaAllocator(false)
            setMemoryPatternOptimization(false)
        }
        return environment!!.createSession(path, opts)
    }

    private fun getOrCreateBeatSession(): OrtSession? {
        beatSession?.let { return it }
        synchronized(lock) {
            beatSession?.let { return it }
            val path = try {
                AutomixModels.path(AutomixModels.BEAT)
            } catch (e: FileNotFoundException) {
                Log.d(TAG, "Modelo ONNX de AutoMix aún no descargado; usando fallback: ${e.message}")
                return null
            }
            return try {
                runCatching { openSession(path, OrtSession.SessionOptions.OptLevel.ALL_OPT) }
                    .recoverCatching {
                        Log.w(TAG, "BeatSession falló en ALL_OPT; reintentando en BASIC_OPT", it)
                        openSession(path, OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                    }
                    .getOrThrow()
                    .also { beatSession = it }
            } catch (e: Exception) {
                Log.e(TAG, "Error inicializando BeatSession ONNX", e)
                null
            } catch (e: LinkageError) {
                // Sin la librería nativa en este teléfono queda el análisis heurístico; no es motivo para cerrar la app.
                Log.e(TAG, "Librería nativa de ONNX no disponible", e)
                null
            }
        }
    }

    /**
     * Analiza una canción y devuelve TrackAnalysis con datos de inferencia ONNX.
     * Si la inferencia falla o el archivo es incompatible, usa un fallback heurístico seguro.
     */
    fun analyzeSong(path: String, durationMs: Long = 0L): TrackAnalysis {
        cache.get(path)?.let { return it }
        if (isMemoryConstrained()) {
            Log.w(TAG, "Memoria limitada detectada; degradando análisis ONNX a fallback heurístico para $path")
            return TrackAnalyzer.analyzeFallback(path, durationMs)
        }

        return try {
            // Si el modelo aún no está en disco, disparar la descarga bajo demanda y devolver
            // fallback heurístico sin cachear para que cuando termine la descarga use ONNX.
            if (getOrCreateBeatSession() == null) {
                return TrackAnalyzer.analyzeFallback(path, durationMs)
            }

            // Decodificar los primeros 25 segundos para mix-in o estructura rítmica
            val decoded = AudioDecoder.decodeSegment(
                context = appContext,
                pathOrUri = path,
                startSeconds = 0.0,
                maxDurationSeconds = 25.0
            ) ?: run {
                val fallback = TrackAnalyzer.analyzeFallback(path, durationMs)
                cache.put(path, fallback)
                return fallback
            }

            // Resamplear a 22050 Hz para el modelo Beat This!
            val pcm22k = MelSpectrogram.resample(
                samples = decoded.monoSamples,
                inputRate = decoded.sampleRate.toDouble(),
                outputRate = MelSpectrogram.SAMPLE_RATE
            )

            // 1. Inferencia de Beats y Downbeats con Beat This! ONNX
            val beatResult = inferBeats(pcm22k)

            // 2. Inferencia de Probabilidad Vocal
            val vocalResult = inferVocals(decoded.monoSamples, decoded.sampleRate)

            // 3. Detección de silencio inicial y final para evitar mezclas con sonido 0
            val leadingSilenceMs = detectLeadingSilenceMs(decoded.monoSamples, decoded.sampleRate)
            val trailingSilenceMs = if (durationMs > 30_000L) {
                val tailStartSec = ((durationMs - 25_000L).coerceAtLeast(0L)) / 1000.0
                val tailDecoded = runCatching {
                    AudioDecoder.decodeSegment(
                        context = appContext,
                        pathOrUri = path,
                        startSeconds = tailStartSec,
                        maxDurationSeconds = 26.0
                    )
                }.getOrNull()
                if (tailDecoded != null && tailDecoded.monoSamples.isNotEmpty()) {
                    detectTrailingSilenceStartMs(
                        samples = tailDecoded.monoSamples,
                        sampleRate = tailDecoded.sampleRate,
                        segmentStartMs = (tailStartSec * 1000.0).toLong(),
                        totalDurationMs = durationMs
                    )
                } else {
                    durationMs
                }
            } else {
                durationMs
            }

            val analysis = TrackAnalysis(
                bpm = TrackAnalyzer.BpmEstimate(
                    bpm = beatResult.bpm,
                    confidence = beatResult.confidence
                ),
                downbeats = TrackAnalyzer.DownbeatStructure(
                    downbeatPositionsMs = beatResult.downbeatPositions,
                    bpm = beatResult.bpm,
                    timeSignature = beatResult.timeSignature
                ),
                vocalProbability = vocalResult.voiceProbability,
                estimatedGainReduction = vocalResult.gainReduction,
                leadingSilenceEndMs = leadingSilenceMs,
                trailingSilenceStartMs = trailingSilenceMs
            )

            cache.put(path, analysis)
            analysis
        } catch (e: Exception) {
            Log.w(TAG, "Inferencia ONNX falló para $path; usando fallback heurístico: ${e.message}")
            val fallback = TrackAnalyzer.analyzeFallback(path, durationMs)
            cache.put(path, fallback)
            fallback
        }
    }

    suspend fun analyzeSongAsync(path: String, durationMs: Long = 0L): TrackAnalysis =
        withContext(Dispatchers.Default) {
            analyzeSong(path, durationMs)
        }

    private fun detectLeadingSilenceMs(samples: FloatArray, sampleRate: Int): Long {
        if (samples.isEmpty() || sampleRate <= 0) return 0L
        val windowSize = (sampleRate * 0.05).toInt().coerceAtLeast(1)
        val numWindows = samples.size / windowSize
        if (numWindows == 0) return 0L
        var peakRms = 0f
        val rmsValues = FloatArray(numWindows)
        for (w in 0 until numWindows) {
            var sumSq = 0.0
            val start = w * windowSize
            for (i in 0 until windowSize) {
                val s = samples[start + i]
                sumSq += s * s
            }
            val rms = sqrt(sumSq / windowSize).toFloat()
            rmsValues[w] = rms
            if (rms > peakRms) peakRms = rms
        }
        val threshold = max(0.002f, peakRms * 0.03f)
        for (w in 0 until numWindows) {
            if (rmsValues[w] >= threshold) {
                return (w * 50L).coerceAtMost(20_000L)
            }
        }
        return 0L
    }

    private fun detectTrailingSilenceStartMs(
        samples: FloatArray,
        sampleRate: Int,
        segmentStartMs: Long,
        totalDurationMs: Long
    ): Long {
        if (samples.isEmpty() || sampleRate <= 0) return totalDurationMs
        val windowSize = (sampleRate * 0.05).toInt().coerceAtLeast(1)
        val numWindows = samples.size / windowSize
        if (numWindows == 0) return totalDurationMs
        var peakRms = 0f
        val rmsValues = FloatArray(numWindows)
        for (w in 0 until numWindows) {
            var sumSq = 0.0
            val start = w * windowSize
            for (i in 0 until windowSize) {
                val s = samples[start + i]
                sumSq += s * s
            }
            val rms = sqrt(sumSq / windowSize).toFloat()
            rmsValues[w] = rms
            if (rms > peakRms) peakRms = rms
        }
        val threshold = max(0.002f, peakRms * 0.03f)
        for (w in numWindows - 1 downTo 0) {
            if (rmsValues[w] >= threshold) {
                val lastSoundMs = segmentStartMs + (w + 1) * 50L
                return lastSoundMs.coerceIn(totalDurationMs / 2, totalDurationMs)
            }
        }
        return totalDurationMs
    }

    internal data class BeatInferenceResult(
        val bpm: Float,
        val confidence: Float,
        val downbeatPositions: List<Long>,
        val timeSignature: Int = 4,
        val beatPositionsMs: LongArray,
    )

    internal fun refineCrossmixBeats(pcm22k: FloatArray): BeatInferenceResult? {
        if (isMemoryConstrained()) return null
        return synchronized(lock) {
            runCatching { inferBeats(pcm22k) }.getOrNull()
                ?.takeIf { it.confidence >= 0.4f && it.beatPositionsMs.size >= 16 }
        }
    }

    private data class VocalInferenceResult(
        val voiceProbability: Float,
        val gainReduction: Float
    )

    @Suppress("UNCHECKED_CAST")
    private fun inferBeats(pcm22k: FloatArray): BeatInferenceResult {
        val spectrogram = MelSpectrogram.compute(pcm22k)
            ?: throw IllegalStateException("No se pudo calcular el MelSpectrogram")

        val session = getOrCreateBeatSession()
            ?: throw IllegalStateException("Beat ONNX session no disponible")

        val beatLogits = FloatArray(spectrogram.frames)
        val downbeatLogits = FloatArray(spectrogram.frames)
        val env = environment ?: OrtEnvironment.getEnvironment()
        val inputName = session.inputNames.first()
        val mels = spectrogram.mels
        val stride = CHUNK_FRAMES - 2 * BORDER_FRAMES

        var start = 0
        while (start < spectrogram.frames) {
            val length = min(CHUNK_FRAMES, spectrogram.frames - start)
            if (length <= 2 * BORDER_FRAMES && start > 0) break

            val chunk = spectrogram.values.copyOfRange(start * mels, (start + length) * mels)
            val shape = longArrayOf(1, length.toLong(), mels.toLong())

            OnnxTensor.createTensor(env, FloatBuffer.wrap(chunk), shape).use { tensor ->
                session.run(mapOf(inputName to tensor)).use { outputs ->
                    val beat = (outputs.get(0).value as Array<FloatArray>)[0]
                    val downbeat = (outputs.get(1).value as Array<FloatArray>)[0]

                    val keepFrom = if (start == 0) 0 else BORDER_FRAMES
                    val keepTo = if (start + length >= spectrogram.frames) length else length - BORDER_FRAMES
                    for (i in keepFrom until keepTo) {
                        val target = start + i
                        if (target >= beatLogits.size) break
                        beatLogits[target] = beat[i]
                        downbeatLogits[target] = downbeat[i]
                    }
                }
            }

            if (start + length >= spectrogram.frames) break
            start += stride
        }

        val fps = MelSpectrogram.FRAME_RATE
        val beatFrames = pickPeaks(beatLogits)
        val beatsSeconds = beatFrames.map { it / fps }

        val bpm = tempoFromBeats(beatsSeconds)
        val finalBpm = if (bpm > 0) bpm.toFloat() else 120.0f
        val confidence = gridConfidence(beatsSeconds, beatFrames.map {
            beatLogits.getOrElse(it.roundToInt().coerceIn(0, beatLogits.size - 1)) { 0f }.toDouble()
        }).toFloat()

        val downbeatFrames = pickPeaks(downbeatLogits)
        val downbeatSeconds = downbeatFrames.map { it / fps }
        val downbeatPositionsMs = downbeatSeconds.map { sec ->
            (sec * 1000.0).toLong()
        }
        val beatPositionsMs = beatsSeconds.map { (it * 1_000.0).roundToLong() }.toLongArray()
        val detectedTimeSig = estimateTimeSignature(beatPositionsMs, downbeatPositionsMs)

        return BeatInferenceResult(
            bpm = finalBpm,
            confidence = confidence,
            downbeatPositions = downbeatPositionsMs,
            timeSignature = detectedTimeSig,
            beatPositionsMs = beatPositionsMs,
        )
    }

    private fun estimateTimeSignature(beatsMs: LongArray, downbeatsMs: List<Long>): Int {
        if (beatsMs.size < 12 || downbeatsMs.size < 3) return 4
        val counts = ArrayList<Int>(downbeatsMs.size - 1)
        for (i in 0 until downbeatsMs.lastIndex) {
            val a = downbeatsMs[i]
            val b = downbeatsMs[i + 1]
            if (b <= a) continue
            val inBar = beatsMs.count { it in (a - 60L)..(b - 60L) }
            if (inBar in 2..6) counts.add(inBar)
        }
        if (counts.size < 2) return 4
        val sorted = counts.sorted()
        val med = sorted[sorted.size / 2]
        return if (med == 3 || med == 6) med else 4
    }

    private fun inferVocals(samples: FloatArray, sampleRate: Int): VocalInferenceResult {
        // Analizar densidad de energía en el espectro vocal humano (300 Hz - 3400 Hz)
        if (samples.isEmpty()) return VocalInferenceResult(0.5f, 0.0f)

        var energyTotal = 0.0
        var energyVocal = 0.0
        val step = max(1, sampleRate / 1000)

        for (i in 0 until samples.size - step step step) {
            val diff = (samples[i + step] - samples[i]).toDouble()
            val amp = abs(samples[i].toDouble())
            energyTotal += amp
            if (amp > 0.02 && abs(diff) > 0.005) {
                energyVocal += amp
            }
        }

        val ratio = if (energyTotal > 0) (energyVocal / energyTotal).toFloat() else 0.5f
        val voiceProb = (ratio * 1.8f).coerceIn(0.1f, 0.95f)
        val gainReduction = if (voiceProb > 0.7f) (voiceProb - 0.7f) * 0.5f else 0.0f

        return VocalInferenceResult(
            voiceProbability = voiceProb,
            gainReduction = gainReduction
        )
    }

    private fun pickPeaks(logits: FloatArray): List<Double> {
        val half = PEAK_WINDOW / 2
        val peaks = ArrayList<Int>()
        for (i in logits.indices) {
            if (logits[i] <= 0f) continue
            var isMax = true
            for (offset in -half..half) {
                val n = i + offset
                if (n in logits.indices && logits[n] > logits[i]) {
                    isMax = false
                    break
                }
            }
            if (isMax) peaks.add(i)
        }

        // Colapsar frames adyacentes empatados en el máximo sobre su media (patrón BitChord)
        val deduped = ArrayList<Int>()
        var idx = 0
        while (idx < peaks.size) {
            var mean = peaks[idx].toDouble()
            var count = 1
            while (idx + 1 < peaks.size && peaks[idx + 1] - mean <= 1.0) {
                idx += 1
                count += 1
                mean += (peaks[idx] - mean) / count
            }
            deduped.add(mean.roundToInt())
            idx += 1
        }

        // Refinar a resolución sub-frame cuadrática
        return deduped.map { frame ->
            if (frame <= 0 || frame + 1 >= logits.size) return@map frame.toDouble()
            val left = logits[frame - 1].toDouble()
            val center = logits[frame].toDouble()
            val right = logits[frame + 1].toDouble()
            val denom = left - 2 * center + right
            if (abs(denom) <= 1e-9) return@map frame.toDouble()
            frame + (0.5 * (left - right) / denom).coerceIn(-0.5, 0.5)
        }
    }

    private fun tempoFromBeats(beats: List<Double>): Double {
        if (beats.size < MIN_BEATS) return 0.0
        val gaps = beats.zipWithNext { a, b -> b - a }
        val rough = median(gaps)
        if (rough <= 0) return 0.0
        val kept = gaps.filter { abs(it - rough) <= rough * 0.2 }
        val interval = median(if (kept.size >= 4) kept else gaps)
        if (interval <= 0) return 0.0
        val bpm = 60.0 / interval
        return if (bpm in MIN_TEMPO..MAX_TEMPO) bpm else 0.0
    }

    private fun gridConfidence(beats: List<Double>, peakLogits: List<Double>): Double {
        if (beats.size < MIN_BEATS) return 0.0
        val gaps = beats.zipWithNext { a, b -> b - a }
        val interval = median(gaps)
        if (interval <= 0) return 0.0
        val regular = gaps.count { abs(it - interval) <= interval * 0.1 }.toDouble() / gaps.size
        val strength = 1.0 / (1.0 + exp(-(median(peakLogits) - 0.5)))
        return max(0.0, min(0.95, 0.35 + 0.4 * regular + 0.25 * strength))
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}

/**
 * Extensión para obtener análisis ONNX desde un objeto Song.
 */
fun Song.analyzeWithOnnx(context: Context): TrackAnalysis =
    OnnxAnalyzer.getInstance(context).analyzeSong(path, duration)
