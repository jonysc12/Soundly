package com.soundly.player.video

import com.soundly.player.video.AudioFingerprint.Companion.BANDS
import com.soundly.player.video.AudioFingerprint.Companion.HOP_MS
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Encuentra cada trozo de la canción dentro del audio del videoclip.
 *
 * Trabaja con desfases en cuadros: vídeo = canción + desfase.
 */
internal object VideoAudioAligner {

    sealed interface Result {
        val coverage: Float
        val score: Float

        data class Match(val map: VideoSyncMap, override val coverage: Float, override val score: Float) : Result

        /** Otra grabación: un directo, una versión, otra canción. */
        data class Mismatch(override val coverage: Float, override val score: Float) : Result
    }

    fun align(song: AudioFingerprint, video: AudioFingerprint): Result {
        val starts = (0..song.frames - WINDOW step WINDOW_STEP).filter { song.sounds(it, WINDOW) }
        if (starts.isEmpty() || video.frames < WINDOW) return Result.Mismatch(0f, 0f)

        val candidates = candidates(song, video, starts)
        val path = bestPath(starts, candidates)
        if (path.isEmpty()) return Result.Mismatch(0f, 0f)

        val segments = segmentsOf(path)
        val kept = segments.flatMap { it.windows }
        if (kept.isEmpty()) return Result.Mismatch(0f, 0f)
        val coverage = kept.size.toFloat() / starts.size
        // La mejor mitad: un videoclip puede tener ruidos encima, pero en algún rato suena limpio.
        // Dos canciones con la misma caja de ritmos se parecen a medias de principio a fin.
        val score = kept.map { it.correlation }.sortedDescending().take((kept.size + 1) / 2).average().toFloat()
        if (coverage < MIN_COVERAGE || score < MIN_SCORE || matchedMs(kept) < MIN_MATCHED_MS) return Result.Mismatch(coverage, score)
        return Result.Match(toMap(song, video, segments), coverage, score)
    }

    private class Window(val start: Int, val offset: Double, val correlation: Float)

    private class Segment(val windows: List<Window>) {
        /** La mediana, contando cada ventana según lo bien que casa. */
        val offset: Double = run {
            val sorted = windows.sortedBy { it.offset }
            val half = sorted.sumOf { it.correlation.toDouble() } / 2
            var sum = 0.0
            sorted.first { window ->
                sum += window.correlation
                sum >= half
            }.offset
        }
    }

    // ---- Dónde podría ir cada ventana ----

    private fun candidates(song: AudioFingerprint, video: AudioFingerprint, starts: List<Int>): List<List<Window>> {
        val finder = Finder(song, video)
        val found = starts.map { start -> finder.search(start).toMutableList() }

        // En una canción hecha de un mismo compás repetido, el sitio bueno puede no estar entre
        // los mejores de una ventana, pero sí en los de otras: se prueba en todas.
        val popular = mutableListOf<Pair<Double, Float>>()
        for (window in found.flatten().sortedByDescending { it.correlation }) {
            val known = popular.indexOfFirst { abs(it.first - window.offset) <= SAME_OFFSET }
            if (known < 0) {
                popular += window.offset to window.correlation
            } else {
                popular[known] = popular[known].first to popular[known].second + window.correlation
            }
        }
        for ((offset, _) in popular.sortedByDescending { it.second }.take(POPULAR_OFFSETS)) {
            for ((i, start) in starts.withIndex()) {
                if (found[i].any { abs(it.offset - offset) <= SAME_OFFSET }) continue
                finder.refine(start, offset.roundToInt(), SAME_OFFSET)?.let { found[i] += it }
            }
        }
        return found.map { windows -> windows.filter { it.correlation >= MIN_CORRELATION } }
    }

    /** Compara una ventana de la canción con todo el vídeo: primero a grandes rasgos y luego al detalle. */
    private class Finder(private val song: AudioFingerprint, private val video: AudioFingerprint) {
        private val coarseVideo = Array(PHASES) { Coarse(video, it * POOL / PHASES) }
        private val fineSums = PrefixSums(video.values, video.frames)
        private val coarseWindow = FloatArray(WINDOW / POOL * BANDS)
        private val fineWindow = FloatArray(WINDOW * BANDS)
        private var fineStart = -1

        fun search(start: Int): List<Window> {
            pool(song.values, start, coarseWindow)
            if (!standardize(coarseWindow)) return emptyList()
            val steps = (video.frames - WINDOW) / (POOL / PHASES) + 1
            val scores = FloatArray(steps)
            for (i in 0 until steps) {
                val coarse = coarseVideo[i % PHASES]
                val at = i / PHASES
                scores[i] = if (at + WINDOW / POOL <= coarse.frames) coarse.correlate(coarseWindow, at) else 0f
            }
            val results = mutableListOf<Window>()
            repeat(PEAKS) {
                var best = 0
                for (i in 1 until steps) if (scores[i] > scores[best]) best = i
                if (scores[best] < MIN_COARSE) return results
                refine(start, best * POOL / PHASES - start, REFINE)?.let { window ->
                    if (results.none { abs(it.offset - window.offset) <= SAME_OFFSET }) results += window
                }
                for (i in max(0, best - PEAK_GAP)..min(steps - 1, best + PEAK_GAP)) scores[i] = 0f
            }
            return results
        }

        fun refine(start: Int, offset: Int, reach: Int): Window? {
            val lowest = max(-start, offset - reach)
            val highest = min(video.frames - WINDOW - start, offset + reach)
            if (lowest > highest) return null
            if (fineStart != start) {
                song.values.copyInto(fineWindow, 0, start * BANDS, (start + WINDOW) * BANDS)
                fineStart = if (standardize(fineWindow)) start else return null
            }
            val scores = FloatArray(highest - lowest + 1) { i ->
                fineSums.correlate(fineWindow, start + lowest + i, WINDOW)
            }
            var best = 0
            for (i in scores.indices) if (scores[i] > scores[best]) best = i
            return Window(start, lowest + best + peakShift(scores, best), scores[best])
        }

        /** Entre cuadro y cuadro: la cima de la parábola que pasa por los tres puntos más altos. */
        private fun peakShift(scores: FloatArray, best: Int): Double {
            if (best == 0 || best == scores.lastIndex) return 0.0
            val before = scores[best - 1].toDouble()
            val after = scores[best + 1].toDouble()
            val curve = before - 2.0 * scores[best] + after
            return if (curve < -1e-9) ((before - after) / (2.0 * curve)).coerceIn(-0.5, 0.5) else 0.0
        }
    }

    /** La huella de ocho en ocho cuadros, empezando en [shift]. */
    private class Coarse(source: AudioFingerprint, shift: Int) {
        val frames = (source.frames - shift) / POOL
        private val sums: PrefixSums

        init {
            val values = FloatArray(frames * BANDS)
            pool(source.values, shift, values)
            sums = PrefixSums(values, frames)
        }

        fun correlate(window: FloatArray, at: Int): Float = sums.correlate(window, at, WINDOW / POOL)
    }

    private class PrefixSums(private val values: FloatArray, frames: Int) {
        private val sums = DoubleArray(frames + 1)
        private val squares = DoubleArray(frames + 1)

        init {
            for (i in 0 until frames) {
                var sum = 0.0
                var square = 0.0
                for (k in i * BANDS until (i + 1) * BANDS) {
                    sum += values[k]
                    square += values[k] * values[k]
                }
                sums[i + 1] = sums[i] + sum
                squares[i + 1] = squares[i] + square
            }
        }

        /** [window] ya viene centrada y con norma 1: basta con la media y la norma del otro lado. */
        fun correlate(window: FloatArray, at: Int, count: Int): Float {
            val sum = sums[at + count] - sums[at]
            val variance = squares[at + count] - squares[at] - sum * sum / (count * BANDS)
            if (variance <= 1e-6) return 0f
            val from = at * BANDS
            var dot = 0f
            for (i in 0 until count * BANDS) dot += window[i] * values[from + i]
            return (dot / sqrt(variance)).toFloat()
        }
    }

    private fun pool(values: FloatArray, from: Int, out: FloatArray) {
        for (i in 0 until out.size / BANDS) {
            for (band in 0 until BANDS) {
                var sum = 0f
                for (k in 0 until POOL) sum += values[(from + i * POOL + k) * BANDS + band]
                out[i * BANDS + band] = sum / POOL
            }
        }
    }

    private fun standardize(window: FloatArray): Boolean {
        val mean = window.average().toFloat()
        var square = 0.0
        for (i in window.indices) {
            window[i] -= mean
            square += window[i] * window[i]
        }
        if (square <= 1e-6) return false
        val scale = (1 / sqrt(square)).toFloat()
        for (i in window.indices) window[i] *= scale
        return true
    }

    // ---- Qué sitio es el bueno ----

    /**
     * La cadena de ventanas que mejor explica el vídeo entero. Un estribillo casa igual de
     * bien en todas sus repeticiones, así que cambiar de desfase cuesta y volver atrás no vale.
     */
    private fun bestPath(starts: List<Int>, candidates: List<List<Window>>): List<Window> {
        class Step(val window: Window, val total: Float, val previous: Step?)

        val steps = ArrayList<Step>()
        var best: Step? = null
        for (i in starts.indices) {
            val known = steps.size
            for (window in candidates[i]) {
                var previous: Step? = null
                var carried = 0f
                for (k in 0 until known) {
                    val step = steps[k]
                    val forward = window.start + window.offset - step.window.start - step.window.offset
                    if (forward <= 0.0) continue
                    val same = abs(window.offset - step.window.offset) <= SAME_OFFSET
                    val total = step.total - if (same) 0f else CHANGE_COST
                    if (total > carried) {
                        carried = total
                        previous = step
                    }
                }
                val step = Step(window, carried + window.correlation - MIN_CORRELATION + MATCH_BONUS, previous)
                steps += step
                if (best == null || step.total > best.total) best = step
            }
        }
        return generateSequence(best) { it.previous }.map { it.window }.toList().asReversed()
    }

    private fun segmentsOf(path: List<Window>): List<Segment> {
        val groups = mutableListOf<MutableList<Window>>()
        for (window in path) {
            val group = groups.lastOrNull()
            // Contra la media del tramo y no contra la ventana anterior: si el vídeo va a otra
            // velocidad, el desfase crece poco a poco y hay que partir antes de que se note.
            if (group != null && abs(group.sumOf { it.offset } / group.size - window.offset) <= SEGMENT_OFFSET) {
                group += window
            } else {
                groups += mutableListOf(window)
            }
        }
        return groups
            .filter { it.size > 1 || it.single().correlation >= MIN_LONE_CORRELATION }
            .map(::Segment)
    }

    private fun matchedMs(windows: List<Window>): Double {
        var frames = 0
        var covered = 0
        for (window in windows) {
            frames += window.start + WINDOW - max(covered, window.start)
            covered = window.start + WINDOW
        }
        return frames * HOP_MS
    }

    // ---- El mapa ----

    private fun toMap(song: AudioFingerprint, video: AudioFingerprint, segments: List<Segment>): VideoSyncMap {
        val origin = video.timeMs(0.0) - song.timeMs(0.0)
        return VideoSyncMap(
            segments.mapIndexed { i, segment ->
                val start = if (i == 0) 0L else song.timeMs(border(song, video, segments[i - 1], segment).toDouble()).roundToLong()
                VideoSyncSegment(start, (origin + segment.offset * HOP_MS).roundToLong())
            },
        )
    }

    /** El cuadro de la canción donde deja de explicarla mejor un desfase y empieza a explicarla mejor el otro. */
    private fun border(song: AudioFingerprint, video: AudioFingerprint, before: Segment, after: Segment): Int {
        val from = before.windows.last().start
        val to = min(song.frames, after.windows.first().start + WINDOW)
        val first = before.offset.roundToInt()
        val second = after.offset.roundToInt()
        if (abs(first - second) <= SAME_OFFSET) return (from + to) / 2
        var balance = 0f
        var best = 0f
        var border = from
        for (frame in from until to) {
            balance += likeness(song, frame, video, frame + first) - likeness(song, frame, video, frame + second)
            if (balance > best) {
                best = balance
                border = frame + 1
            }
        }
        return border
    }

    private fun likeness(song: AudioFingerprint, frame: Int, video: AudioFingerprint, at: Int): Float {
        if (at < 0 || at >= video.frames) return 0f
        var dot = 0f
        for (band in 0 until BANDS) dot += song.values[frame * BANDS + band] * video.values[at * BANDS + band]
        return dot
    }

    /** 12 s cada 4 s. */
    private const val WINDOW = 1_032
    private const val WINDOW_STEP = 344
    private const val POOL = 8
    private const val PHASES = 2
    private const val PEAKS = 5
    private const val PEAK_GAP = 9
    private const val REFINE = 12
    private const val POPULAR_OFFSETS = 8

    private const val SAME_OFFSET = 5
    private const val SEGMENT_OFFSET = 3.4

    private const val MIN_COARSE = 0.2f
    private const val MIN_CORRELATION = 0.45f
    private const val MIN_LONE_CORRELATION = 0.7f
    private const val MATCH_BONUS = 0.05f
    private const val CHANGE_COST = 0.35f

    private const val MIN_COVERAGE = 0.6f
    private const val MIN_SCORE = 0.66f
    private const val MIN_MATCHED_MS = 20_000.0
}
