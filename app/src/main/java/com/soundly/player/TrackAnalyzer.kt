package com.soundly.player

import android.content.Context
import com.soundly.data.model.Song
import java.io.File
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Analizador on-device de features de pista (BPM, compases, voz).
 * Diseñado con arquitectura idéntica a BitChord:
 * - Consultas en tiempo real no-bloqueantes (0 ms) para el hilo de reproducción.
 * - Inferencia ONNX ejecutada en un ejecutor monohilo de fondo dedicado.
 * - Estimación heurística inmediata mientras la inferencia está en camino.
 */
class TrackAnalyzer {

    /** BPM estimado de la pista (beats per minute). */
    data class BpmEstimate(
        val bpm: Float,
        val confidence: Float = 1.0f,
        val analyzedMs: Long = 0L
    )

    /** Estructura de downbeats (compases fuertes). */
    data class DownbeatStructure(
        val downbeatPositionsMs: List<Long>,
        val bpm: Float,
        val timeSignature: Int = 4
    )

    /** Probabilidad de que haya voz en un segmento determinado. */
    data class VocalProbability(
        val voiceProbability: Float,
        val analyzedMs: Long = 0L
    )

    /** Resultado completo del análisis. */
    data class AnalysisResult(
        val bpm: BpmEstimate,
        val downbeats: DownbeatStructure,
        val vocalProfile: VocalProbability,
        val durationMs: Long
    )

    companion object {
        private val random = Random()
        private val cache = ConcurrentHashMap<Long, TrackAnalysis>()
        private val inFlight = ConcurrentHashMap.newKeySet<Long>()

        private val analysisExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "soundly-smart-analysis").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
            }
        }

        fun clearCache() {
            cache.clear()
        }

        /**
         * Obtiene el análisis si ya está disponible en la memoria caché.
         * NUNCA bloquea el hilo de la interfaz de usuario ni ejecuta decodificación.
         */
        fun getAnalysisIfAvailable(song: Song): TrackAnalysis? {
            return cache[song.id]
        }

        /**
         * Retorna el análisis en caché si está listo, o una estimación instantánea en memoria (0 ms)
         * para que el motor de transición tome decisiones sin ningún retardo.
         */
        fun analyzeFast(song: Song): TrackAnalysis {
            return cache[song.id] ?: estimateFast(song)
        }

        /**
         * Analiza la pista de forma no bloqueante:
         * Retorna inmediatamente el análisis en caché o la estimación rápida (0 ms),
         * y encola la inferencia ONNX en segundo plano si aún no se ha procesado.
         */
        fun analyze(
            song: Song,
            useOnnx: Boolean = true,
            context: Context? = null
        ): TrackAnalysis {
            cache[song.id]?.let { return it }

            if (useOnnx && context != null) {
                requestAnalysisAsync(context, song)
            }

            return estimateFast(song)
        }

        /**
         * Encola el análisis ONNX en segundo plano sin congelar la interfaz ni la reproducción.
         */
        fun requestAnalysisAsync(
            context: Context,
            song: Song,
            resolvedStreamUrl: String? = null
        ) {
            if (cache.containsKey(song.id) || !inFlight.add(song.id)) return

            analysisExecutor.execute {
                try {
                    val localCandidate = if (song.path.startsWith("file:", ignoreCase = true)) {
                        android.net.Uri.parse(song.path).path ?: song.path
                    } else song.path
                    val pathToAnalyze = when {
                        File(localCandidate).exists() -> localCandidate
                        !resolvedStreamUrl.isNullOrBlank() && !resolvedStreamUrl.contains("youtube.com/watch") -> resolvedStreamUrl
                        song.path.startsWith("http") && !song.path.contains("youtube.com/watch") && !song.path.contains("youtu.be/") -> song.path
                        else -> null
                    }

                    val analysis = if (pathToAnalyze != null) {
                        try {
                            OnnxAnalyzer.getInstance(context).analyzeSong(pathToAnalyze, song.duration)
                        } catch (_: Throwable) {
                            estimateFast(song)
                        }
                    } else {
                        estimateFast(song)
                    }

                    cache[song.id] = analysis
                } catch (_: Throwable) {
                    cache[song.id] = estimateFast(song)
                } finally {
                    inFlight.remove(song.id)
                }
            }
        }

        /**
         * Estimación matemática e inmediata basada en metadatos (0 ms, sin I/O, sin red).
         */
        fun estimateFast(song: Song): TrackAnalysis {
            val estimatedBpm = estimateBpmHeuristic(song.duration, song.title, song.artist)
            val downbeats = estimateDownbeats(song.duration, estimatedBpm)
            val vocalLikelihood = detectVocalLikelihood(song.title, song.artist)

            return TrackAnalysis(
                bpm = BpmEstimate(bpm = estimatedBpm, confidence = 0.5f),
                downbeats = DownbeatStructure(
                    downbeatPositionsMs = downbeats,
                    bpm = estimatedBpm
                ),
                vocalProbability = vocalLikelihood,
                estimatedGainReduction = 0f
            )
        }

        /**
         * Fallback heurístico seguro sin requerir objeto Song.
         */
        fun analyzeFallback(
            path: String,
            durationMs: Long = 0L,
            songTitle: String = "",
            songArtist: String = ""
        ): TrackAnalysis {
            val estimatedBpm = estimateBpmHeuristic(durationMs, songTitle, songArtist)
            val downbeats = estimateDownbeats(durationMs, estimatedBpm)
            val vocalLikelihood = detectVocalLikelihood(songTitle, songArtist)

            return TrackAnalysis(
                bpm = BpmEstimate(bpm = estimatedBpm, confidence = 0.5f),
                downbeats = DownbeatStructure(
                    downbeatPositionsMs = downbeats,
                    bpm = estimatedBpm
                ),
                vocalProbability = vocalLikelihood,
                estimatedGainReduction = 0f
            )
        }

        private fun estimateBpmHeuristic(durationMs: Long, title: String, artist: String): Float {
            var bpm = 120f
            val lowerTitle = ("$title $artist").lowercase()

            if (lowerTitle.contains("slow") || lowerTitle.contains("ballad") || lowerTitle.contains("acoustic")) {
                bpm = 85f + (random.nextFloat() * 15f)
            } else if (lowerTitle.contains("fast") || lowerTitle.contains("dance") || lowerTitle.contains("rock") || lowerTitle.contains("edm")) {
                bpm = 135f + (random.nextFloat() * 20f)
            } else if (lowerTitle.contains("house") || lowerTitle.contains("techno") || lowerTitle.contains("club")) {
                bpm = 128f
            }

            return bpm.coerceIn(60f, 200f)
        }

        private fun estimateDownbeats(durationMs: Long, bpm: Float): List<Long> {
            val beatIntervalMs = (60_000f / bpm).coerceAtLeast(200f)
            val barIntervalMs = beatIntervalMs * 4f

            val positions = ArrayList<Long>()
            var position = 0L
            val limit = min(durationMs.coerceAtLeast(60_000L), 60_000L)

            while (position < limit) {
                positions.add(position)
                position += barIntervalMs.toLong()
            }
            return positions
        }

        private fun detectVocalLikelihood(title: String, artist: String): Float {
            val text = ("$title $artist").lowercase()
            if (text.contains("instrumental") || text.contains("karaoke") || text.contains("backing track")) {
                return 0.1f
            }
            if (text.contains("acapella") || text.contains("vocal")) {
                return 0.95f
            }
            if (text.contains("live") || text.contains("acoustic") || text.contains("remix")) {
                return 0.7f
            }
            return 0.5f
        }
    }
}
