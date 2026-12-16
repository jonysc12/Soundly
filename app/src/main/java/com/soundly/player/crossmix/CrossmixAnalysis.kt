package com.soundly.player.crossmix

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class HarmonicMatch {
    PERFECT,
    HARMONIC,
    ENERGY_BOOST,
    CLASH,
    UNKNOWN,
}

data class CrossmixTrackAnalysis(
    val analyzedMs: Long,
    val complete: Boolean,
    val bpm: Float?,
    val bpmConfidence: Float,
    val beatsMs: LongArray,
    val barBeats: IntArray,
    val sectionBars: IntArray,
    val key: String?,
    val keyConfidence: Float,
    val leadingSilenceEndMs: Long,
    val trailingSilenceStartMs: Long,
    val energy: FloatArray,
    val bass: FloatArray,
    val brightness: FloatArray,
    val vibe: Vibe,
    val vocal: FloatArray = FloatArray(0),
    val neuralOpeningBeatsMs: LongArray = LongArray(0),
    val neuralOpeningDownbeatsMs: List<Long> = emptyList(),
    val neuralOpeningBpm: Float? = null,
    val neuralTailStartMs: Long = 0L,
    val neuralTailBeatsMs: LongArray = LongArray(0),
    val neuralTailDownbeatsMs: List<Long> = emptyList(),
    val neuralTailBpm: Float? = null,
    val loudnessDb: FloatArray = FloatArray(0),
    val integratedLufs: Float = -14f,
    val timeSignature: Int = 4,
) {
    val beatMs: Float? get() = bpm?.let { 60_000f / it }

    val isBeatReliable: Boolean
        get() = neuralOpeningBpm != null || neuralTailBpm != null || (bpm != null && bpmConfidence >= 0.35f && beatsMs.size >= 16)

    val effectiveOutBpm: Float? get() = neuralTailBpm ?: bpm
    val effectiveInBpm: Float? get() = neuralOpeningBpm ?: bpm

    fun barStartsMs(): LongArray = LongArray(barBeats.size) { beatsMs[barBeats[it]] }

    fun phraseLevel(index: Int): Int {
        var previous = 0
        var next = -1
        for (bar in sectionBars) {
            if (bar <= index) previous = bar else { next = bar; break }
        }
        val fromPrevious = phraseLevelOf(index - previous)
        return if (next < 0) fromPrevious else max(fromPrevious, phraseLevelOf(next - index))
    }

    private fun phraseLevelOf(bars: Int): Int = when {
        bars % 8 == 0 -> 8
        bars % 4 == 0 -> 4
        bars % 2 == 0 -> 2
        else -> 1
    }

    fun energyAround(ms: Long, windowMs: Long = 4_000L): Float = averageOver(energy, ms, windowMs)

    fun bassAround(ms: Long, windowMs: Long = 4_000L): Float = averageOver(bass, ms, windowMs)

    /**
     * Windowed absolute loudness in dBFS around [ms], used for cross-track LUFS gain matching.
     * Falls back to [integratedLufs] when per-second loudness data is unavailable.
     */
    fun loudnessAroundDb(ms: Long, windowMs: Long = 8_000L): Float {
        if (loudnessDb.isEmpty()) return integratedLufs
        val from = ((ms - windowMs / 2) / 1_000L).toInt().coerceIn(0, loudnessDb.lastIndex)
        val to = ((ms + windowMs / 2) / 1_000L).toInt().coerceIn(from, loudnessDb.lastIndex)
        var powerSum = 0.0
        var count = 0
        for (i in from..to) {
            val db = loudnessDb[i]
            if (db > -60f) {
                powerSum += Math.pow(10.0, db / 10.0)
                count++
            }
        }
        if (count == 0) return integratedLufs
        return (10.0 * log10(powerSum / count + 1e-12)).toFloat().coerceIn(-42f, -1f)
    }

    fun waveformSlice(startMs: Long, durationMs: Long, points: Int = 40): FloatArray =
        sampleCurveSlice(energy, startMs, durationMs, points, defaultValue = 0.5f)

    fun bassSlice(startMs: Long, durationMs: Long, points: Int = 40): FloatArray =
        sampleCurveSlice(bass, startMs, durationMs, points, defaultValue = 0.4f)

    private fun sampleCurveSlice(
        values: FloatArray,
        startMs: Long,
        durationMs: Long,
        points: Int,
        defaultValue: Float,
    ): FloatArray {
        if (points <= 0) return FloatArray(0)
        if (values.isEmpty() || durationMs <= 0L) return FloatArray(points) { defaultValue }
        return FloatArray(points) { idx ->
            val tMs = startMs + durationMs * (idx.toDouble() / (points - 1).coerceAtLeast(1))
            val pos = (tMs / 1_000.0).toFloat()
            val i0 = pos.toInt().coerceIn(0, values.lastIndex)
            val i1 = (i0 + 1).coerceIn(0, values.lastIndex)
            val frac = (pos - i0).coerceIn(0f, 1f)
            (values[i0] + (values[i1] - values[i0]) * frac).coerceIn(0f, 1f)
        }
    }

    fun audibleSeconds(fromMs: Long, toMs: Long): Float {
        if (toMs <= fromMs || energy.isEmpty()) return 0f
        val from = (fromMs / 1_000L).toInt().coerceIn(0, energy.size)
        val to = (toMs / 1_000L).toInt().coerceIn(from, energy.size)
        var seconds = 0
        for (s in from until to) if (energy[s] >= AudibleEnergy) seconds++
        return seconds.toFloat()
    }

    fun localGrid(ms: Long, span: Int = 12): LocalGrid? {
        val tail = neuralTailBeatsMs
        val head = neuralOpeningBeatsMs
        val sourceBeats = when {
            tail.size >= 4 && ms in (tail.first() - 750L)..(tail.last() + 750L) -> tail
            head.size >= 4 && ms in (head.first() - 500L)..(head.last() + 500L) -> head
            else -> beatsMs
        }
        return fitLocalGrid(sourceBeats, ms, span)
            ?: if (sourceBeats !== beatsMs) fitLocalGrid(beatsMs, ms, span) else null
    }

    private fun fitLocalGrid(source: LongArray, ms: Long, span: Int): LocalGrid? {
        if (source.size < 4) return null
        if (ms !in source.first() - 1_500L..source.last() + 1_500L) return null
        val found = source.binarySearch(ms)
        val nearest = if (found >= 0) found else {
            val after = (-found - 1).coerceAtMost(source.lastIndex)
            if (after > 0 && abs(source[after - 1] - ms) < abs(source[after] - ms)) after - 1 else after
        }
        val from = (nearest - span).coerceAtLeast(0)
        val to = (nearest + span).coerceAtMost(source.lastIndex)
        val count = to - from + 1
        if (count < 4) return null
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        for (i in from..to) {
            val x = (i - from).toDouble(); val y = source[i].toDouble()
            sx += x; sy += y; sxx += x * x; sxy += x * y
        }
        val denominator = count * sxx - sx * sx
        if (denominator == 0.0) return null
        val period = (count * sxy - sx * sy) / denominator
        val intercept = (sy - period * sx) / count
        if (period <= 200.0 || period >= 1_500.0) return null
        val meanError = (from..to).sumOf { abs(source[it] - (intercept + (it - from) * period)) } / count
        if (meanError > period * 0.15) return null
        return LocalGrid(firstBeatMs = intercept, periodMs = period, firstIndex = from)
    }

    private fun averageOver(values: FloatArray, ms: Long, windowMs: Long): Float {
        if (values.isEmpty()) return 0.5f
        val from = ((ms - windowMs / 2) / 1_000L).toInt().coerceIn(0, values.lastIndex)
        val to = ((ms + windowMs / 2) / 1_000L).toInt().coerceIn(from, values.lastIndex)
        var sum = 0f
        for (i in from..to) sum += values[i]
        return sum / (to - from + 1)
    }
}

private const val AudibleEnergy = 0.35f

data class LocalGrid(val firstBeatMs: Double, val periodMs: Double, val firstIndex: Int) {
    fun snap(ms: Long): Long {
        val n = ((ms - firstBeatMs) / periodMs).roundToInt()
        return (firstBeatMs + n * periodMs).roundToLong()
    }

    private fun Double.roundToLong(): Long = kotlin.math.round(this).toLong()
}

data class Vibe(
    val energy: Float,
    val danceability: Float,
    val brightness: Float,
    val bassWeight: Float,
    val minor: Boolean,
)

internal class StreamingTrackAnalyzer : AutoCloseable {
    private var handle = if (CrossmixNative.available) CrossmixNative.createAnalyzer() else 0L

    val isAvailable: Boolean get() = handle != 0L

    fun feed(pcm: ByteBuffer, channels: Int, sampleRate: Int, capture: Boolean): Int {
        val currentHandle = handle
        if (currentHandle == 0L) return 0
        val count = CrossmixNative.feedAnalyzer(
            currentHandle, pcm, pcm.position(), pcm.remaining(), channels, sampleRate, capture,
        )
        return if (count < 0) 0 else count
    }

    fun captureInto(samples: FloatArray) {
        val currentHandle = handle
        if (currentHandle == 0L) return
        CrossmixNative.readAnalyzerPcm(currentHandle, samples)
    }

    override fun close() {
        if (handle != 0L) CrossmixNative.destroyAnalyzer(handle)
        handle = 0L
    }

    // Native results start with aggregate chroma followed by a 21-float row per spectral frame.
    private class SpectralFrames(private val values: FloatArray) {
        val size = (values.size - ChromaBins) / FeaturesPerFrame

        fun feature(index: Int): FloatArray = FloatArray(size) { frame ->
            values[ChromaBins + frame * FeaturesPerFrame + index]
        }

        fun chroma(): FloatArray = values.copyOf(ChromaBins)

        fun harmony(): FloatArray {
            val result = FloatArray(size * ChromaBins)
            for (frame in 0 until size) {
                val start = ChromaBins + frame * FeaturesPerFrame + FeaturesPerFrame - ChromaBins
                values.copyInto(result, frame * ChromaBins, start, start + ChromaBins)
            }
            return result
        }
    }

    private val analyzedMs: Long
        get() = handle.takeIf { it != 0L }?.let(CrossmixNative::analysisDuration) ?: 0L

    fun finish(complete: Boolean): CrossmixTrackAnalysis? {
        val currentHandle = handle
        if (currentHandle == 0L) return null
        val raw = CrossmixNative.readAnalysis(currentHandle) ?: return null
        if (raw.size < ChromaBins) return null
        val frames = SpectralFrames(raw)
        if (frames.size < FramesPerSecondF * 8) return null

        val onset = onsetEnvelope(frames.feature(0))
        val tempo = estimateTempo(onset)
        val beats = tempo?.let { trackBeats(onset, it.first) } ?: LongArray(0)
        val rmsArray = frames.feature(1)
        val lowArray = frames.feature(2)
        val centroidArray = frames.feature(3)
        val bars = if (beats.size >= 8) {
            CrossmixBars.find(
                beatFrames = IntArray(beats.size) { msToFrame(beats[it]) },
                frames = CrossmixBars.Frames(
                    onset, frames.feature(7), frames.feature(8), frames.harmony(), rmsArray, lowArray, centroidArray,
                ),
            )
        } else {
            CrossmixBars.None
        }
        val key = estimateKey(frames.chroma())
        val silence = silenceBounds(rmsArray)
        val perSecond = perSecondCurves(rmsArray, lowArray, centroidArray)
        val integratedLufs = integratedLoudnessDb(perSecond.loudnessDb)
        val vocal = vocalCurve(frames.feature(4), frames.feature(5), frames.feature(6), rmsArray)

        val vibe = Vibe(
            energy = overallEnergy(rmsArray, onset),
            danceability = ((tempo?.second ?: 0f) * 0.7f + pulseStrength(beats, onset) * 0.3f).coerceIn(0f, 1f),
            brightness = perSecond.brightness.averageOfLoud(perSecond.energy),
            bassWeight = perSecond.bass.averageOfLoud(perSecond.energy),
            minor = key.first?.endsWith("minor") == true,
        )

        return CrossmixTrackAnalysis(
            analyzedMs = analyzedMs,
            complete = complete,
            bpm = tempo?.first,
            bpmConfidence = tempo?.second ?: 0f,
            beatsMs = beats,
            barBeats = bars.bars,
            sectionBars = bars.sections,
            key = key.first,
            keyConfidence = key.second,
            leadingSilenceEndMs = silence.first,
            trailingSilenceStartMs = silence.second,
            energy = perSecond.energy,
            bass = perSecond.bass,
            brightness = perSecond.brightness,
            vibe = vibe,
            vocal = vocal,
            loudnessDb = perSecond.loudnessDb,
            integratedLufs = integratedLufs,
        )
    }

    private fun vocalCurve(lead: FloatArray, share: FloatArray, tonal: FloatArray, rms: FloatArray): FloatArray {
        val seconds = (lead.size / FramesPerSecondF).toInt().coerceAtLeast(1)
        val leadDb = FloatArray(seconds)
        val shareMean = FloatArray(seconds)
        val tonalMean = FloatArray(seconds)
        val quiet = FloatArray(seconds)
        val peakRms = (rms.maxOrNull() ?: 0f).coerceAtLeast(1e-6f)
        for (s in 0 until seconds) {
            val from = (s * FramesPerSecondF).toInt().coerceAtMost(lead.size)
            val to = min(lead.size, ((s + 1) * FramesPerSecondF).toInt())
            var power = 0.0; var shareSum = 0f; var tonalSum = 0f; var level = 0f
            for (f in from until to) { power += lead[f]; shareSum += share[f]; tonalSum += tonal[f]; level = max(level, rms[f]) }
            val count = max(1, to - from)
            leadDb[s] = (10.0 * log10(power / count + 1e-12)).toFloat()
            shareMean[s] = shareSum / count
            tonalMean[s] = tonalSum / count
            quiet[s] = if (level < peakRms * 0.03f) 0f else 1f
        }
        val leadN = normalised(leadDb)
        val shareN = normalised(shareMean)
        val tonalN = normalised(tonalMean)
        val raw = FloatArray(seconds) { (0.45f * leadN[it] + 0.35f * shareN[it] + 0.2f * tonalN[it]) * quiet[it] }
        return FloatArray(seconds) { s ->
            val a = raw[max(0, s - 1)]; val b = raw[s]; val c = raw[min(seconds - 1, s + 1)]
            ((a + 2f * b + c) / 4f).coerceIn(0f, 1f)
        }
    }

    private fun normalised(values: FloatArray): FloatArray {
        if (values.isEmpty()) return values
        val sorted = values.sortedArray()
        val low = sorted[(sorted.size * 0.2f).toInt().coerceAtMost(sorted.size - 1)]
        val high = sorted[(sorted.size * 0.95f).toInt().coerceAtMost(sorted.size - 1)]
        val span = (high - low).takeIf { it > 1e-6f } ?: return FloatArray(values.size)
        return FloatArray(values.size) { ((values[it] - low) / span).coerceIn(0f, 1f) }
    }

    private fun onsetEnvelope(raw: FloatArray): FloatArray {
        val half = (FramesPerSecondF / 2).roundToInt()
        val prefix = DoubleArray(raw.size + 1)
        for (i in raw.indices) prefix[i + 1] = prefix[i] + raw[i]
        val out = FloatArray(raw.size)
        var peak = 0f
        for (i in raw.indices) {
            val from = (i - half).coerceAtLeast(0)
            val to = (i + half).coerceAtMost(raw.size)
            val mean = ((prefix[to] - prefix[from]) / (to - from)).toFloat()
            val value = max(0f, raw[i] - mean)
            out[i] = value
            if (value > peak) peak = value
        }
        if (peak > 0f) for (i in out.indices) out[i] /= peak
        return out
    }

    private fun estimateTempo(onset: FloatArray): Pair<Float, Float>? {
        val minLag = (60f / 200f * FramesPerSecondF).roundToInt()
        val maxLag = min((60f / 60f * FramesPerSecondF).roundToInt(), onset.size / 3)
        if (maxLag <= minLag + 2) return null
        val acf = FloatArray(maxLag + 2)
        val n = onset.size
        for (lag in minLag..maxLag + 1) {
            var sum = 0.0
            var i = 0
            while (i + lag < n) { sum += onset[i] * onset[i + lag]; i++ }
            acf[lag] = (sum / (n - lag)).toFloat()
        }
        var bestLag = -1
        var bestScore = 0f
        var total = 0f
        for (lag in minLag..maxLag) {
            val bpm = 60f * FramesPerSecondF / lag
            val prior = exp(-0.5f * (ln(bpm / 120f) / ln(2f) / 0.9f).let { it * it })
            val score = acf[lag] * prior
            total += acf[lag]
            if (score > bestScore) { bestScore = score; bestLag = lag }
        }
        if (bestLag <= 0 || bestScore <= 0f) return null
        val y0 = acf[bestLag - 1]; val y1 = acf[bestLag]; val y2 = acf[bestLag + 1]
        val curvature = y0 - 2 * y1 + y2
        val shift = if (curvature < 0f) (0.5f * (y0 - y2) / curvature).coerceIn(-0.5f, 0.5f) else 0f
        var bpm = 60f * FramesPerSecondF / (bestLag + shift)
        while (bpm < 78f) bpm *= 2f
        while (bpm > 168f) bpm /= 2f
        val mean = total / (maxLag - minLag + 1)
        val confidence = if (mean > 0f) ((acf[bestLag] / mean - 1.2f) / 2.5f).coerceIn(0f, 1f) else 0f
        return bpm to confidence
    }

    private fun trackBeats(onset: FloatArray, bpm: Float): LongArray {
        val period = 60f * FramesPerSecondF / bpm
        val n = onset.size
        val score = FloatArray(n)
        val back = IntArray(n) { -1 }
        val tightness = 400f
        val longest = (2f * period).roundToInt()
        val shortest = (period / 2f).roundToInt().coerceAtLeast(1)
        val penalty = FloatArray(longest + 1) { d ->
            if (d == 0) 0f else -tightness * ln(d / period).let { it * it }
        }
        for (t in onset.indices) {
            var best = 0f
            var bestFrom = -1
            val from = (t - longest).coerceAtLeast(0)
            val to = t - shortest
            var tau = from
            while (tau <= to) {
                val candidate = score[tau] + penalty[t - tau]
                if (bestFrom < 0 || candidate > best) { best = candidate; bestFrom = tau }
                tau++
            }
            score[t] = onset[t] + if (bestFrom >= 0) max(0f, best) else 0f
            back[t] = if (bestFrom >= 0 && best > 0f) bestFrom else -1
        }
        var t = (n - period.roundToInt()).coerceAtLeast(0)
        var end = t
        var endScore = -1f
        while (t < n) { if (score[t] > endScore) { endScore = score[t]; end = t }; t++ }
        val frames = ArrayList<Int>()
        var cursor = end
        while (cursor >= 0) { frames += cursor; cursor = back[cursor] }
        frames.reverse()
        return LongArray(frames.size) { index ->
            val f = frames[index]
            val y0 = onset.getOrElse(f - 1) { 0f }; val y1 = onset[f]; val y2 = onset.getOrElse(f + 1) { 0f }
            val curvature = y0 - 2 * y1 + y2
            val shift = if (curvature < 0f) (0.5f * (y0 - y2) / curvature).coerceIn(-0.5f, 0.5f) else 0f
            frameToMs(f + shift)
        }
    }

    private fun pulseStrength(beats: LongArray, onset: FloatArray): Float {
        if (beats.isEmpty()) return 0f
        var sum = 0f
        for (beat in beats) sum += onset[msToFrame(beat).coerceIn(0, onset.lastIndex)]
        val onBeat = sum / beats.size
        val overall = onset.average().toFloat().coerceAtLeast(1e-4f)
        return ((onBeat / overall - 1f) / 3f).coerceIn(0f, 1f)
    }

    private fun estimateKey(chroma: FloatArray): Pair<String?, Float> {
        if (chroma.sum() <= 0f) return null to 0f
        var bestLabel: String? = null
        var bestScore = -1f
        for (root in 0 until 12) {
            for ((suffix, template) in listOf(" major" to MajorProfile, " minor" to MinorProfile)) {
                val score = correlation(chroma, template, root)
                if (score > bestScore) { bestScore = score; bestLabel = NoteNames[root] + suffix }
            }
        }
        return bestLabel to bestScore.coerceIn(0f, 1f)
    }

    private fun correlation(chroma: FloatArray, template: FloatArray, rotation: Int): Float {
        val xMean = chroma.average().toFloat()
        val yMean = template.average().toFloat()
        var numerator = 0f; var xEnergy = 0f; var yEnergy = 0f
        for (i in 0 until 12) {
            val x = chroma[(i + rotation) % 12] - xMean
            val y = template[i] - yMean
            numerator += x * y; xEnergy += x * x; yEnergy += y * y
        }
        return if (xEnergy == 0f || yEnergy == 0f) 0f else numerator / sqrt(xEnergy * yEnergy)
    }

    /** Where real audio starts and ends: -38 dB below peak with a hard digital-zero floor. */
    private fun silenceBounds(rms: FloatArray): Pair<Long, Long> {
        val threshold = max(0.0015f, (rms.maxOrNull() ?: 0f) * 0.012f)
        val first = rms.indexOfFirst { it > threshold }.coerceAtLeast(0)
        val last = rms.indexOfLast { it > threshold }.coerceAtLeast(first)
        return frameToMs(first.toFloat()) to min(frameToMs(last + 1f), analyzedMs)
    }

    private class PerSecondCurves(
        val energy: FloatArray,
        val bass: FloatArray,
        val brightness: FloatArray,
        val loudnessDb: FloatArray,
    )

    private fun perSecondCurves(rms: FloatArray, lowShare: FloatArray, centroidHz: FloatArray): PerSecondCurves {
        val seconds = (rms.size / FramesPerSecondF).toInt().coerceAtLeast(1)
        val db = FloatArray(seconds)
        val bass = FloatArray(seconds)
        val bright = FloatArray(seconds)
        for (s in 0 until seconds) {
            var energy = 0.0; var lowSum = 0f; var centroidSum = 0f
            val from = (s * FramesPerSecondF).toInt().coerceAtMost(rms.size)
            val to = min(rms.size, ((s + 1) * FramesPerSecondF).toInt())
            for (f in from until to) { energy += rms[f] * rms[f]; lowSum += lowShare[f]; centroidSum += centroidHz[f] }
            val count = max(1, to - from)
            db[s] = (10.0 * log10(energy / count + 1e-12)).toFloat().coerceIn(-70f, 0f)
            bass[s] = (lowSum / count * 2.5f).coerceIn(0f, 1f)
            bright[s] = ((centroidSum / count - 600f) / 3_400f).coerceIn(0f, 1f)
        }
        val peak = db.maxOrNull() ?: 0f
        val loudness = FloatArray(seconds) { ((db[it] - (peak - 24f)) / 24f).coerceIn(0f, 1f) }
        return PerSecondCurves(loudness, bass, bright, db)
    }

    /** EBU R128-inspired gated integrated loudness estimate from per-second dBFS blocks. */
    private fun integratedLoudnessDb(db: FloatArray): Float {
        if (db.isEmpty()) return -14f
        val audible = db.filter { it > -55f }
        if (audible.isEmpty()) return -24f
        val roughMeanPower = audible.sumOf { Math.pow(10.0, it / 10.0) } / audible.size
        val roughDb = (10.0 * log10(roughMeanPower + 1e-12)).toFloat()
        val gate = roughDb - 10f
        val gated = audible.filter { it >= gate }
        val pool = if (gated.isNotEmpty()) gated else audible
        val power = pool.sumOf { Math.pow(10.0, it / 10.0) } / pool.size
        return (10.0 * log10(power + 1e-12)).toFloat().coerceIn(-40f, -1f)
    }

    private fun overallEnergy(rms: FloatArray, onset: FloatArray): Float {
        val sorted = rms.sortedArray()
        val loud = sorted.copyOfRange((sorted.size * 0.4f).toInt(), sorted.size)
        val meanSquare = loud.fold(0.0) { acc, v -> acc + v * v } / max(1, loud.size)
        val db = 10.0 * log10(meanSquare + 1e-12)
        val loudness = ((db + 30.0) / 22.0).toFloat().coerceIn(0f, 1f)
        val density = (onset.count { it > 0.3f } / (onset.size / FramesPerSecondF) / 6f).coerceIn(0f, 1f)
        return (loudness * 0.65f + density * 0.35f).coerceIn(0f, 1f)
    }

    private fun FloatArray.averageOfLoud(loudness: FloatArray): Float {
        var sum = 0f; var count = 0
        for (i in indices) if (loudness.getOrElse(i) { 0f } > 0.5f) { sum += this[i]; count++ }
        return if (count == 0) (if (isEmpty()) 0.5f else average().toFloat()) else sum / count
    }

    private val onsetLagSamples = FrameSize * 0.27f

    private fun frameToMs(frame: Float): Long = ((frame * HopSize + FrameSize / 2f + onsetLagSamples) * 1_000f / SampleRate).toLong()

    private fun msToFrame(ms: Long): Int = ((ms * SampleRate / 1_000f - FrameSize / 2f - onsetLagSamples) / HopSize).roundToInt()

    companion object {
        const val SampleRate = 22_050
        private const val FrameSize = 1_024
        private const val HopSize = 256
        private const val FramesPerSecondF = 22_050f / 256f
        private const val ChromaBins = 12
        private const val FeaturesPerFrame = 21
        private val MajorProfile = floatArrayOf(6.35f, 2.23f, 3.48f, 2.33f, 4.38f, 4.09f, 2.52f, 5.19f, 2.39f, 3.66f, 2.29f, 2.88f)
        private val MinorProfile = floatArrayOf(6.33f, 2.68f, 3.52f, 5.38f, 2.60f, 3.53f, 2.54f, 4.75f, 3.98f, 2.69f, 3.34f, 3.17f)
        private val NoteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    }
}

object CrossmixHarmony {
    private val Names = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun pitchClass(key: String?): Int? = key?.substringBefore(' ')?.let(Names::indexOf)?.takeIf { it >= 0 }

    /** Standard DJ Camelot Wheel label: e.g., C major = "8B", A minor = "8A", G major = "9B". */
    fun camelotCode(key: String?): String? {
        val c = camelot(key) ?: return null
        // Circle of fifths offset so C major (0) -> 8B, G major (1) -> 9B, ..., F major (11) -> 7B
        val wheel = ((c.first + 7) % 12) + 1
        return "$wheel${if (c.second) 'A' else 'B'}"
    }

    fun camelotDistance(a: String?, b: String?): Int? {
        val ca = camelot(a) ?: return null
        val cb = camelot(b) ?: return null
        val ring = abs(ca.first - cb.first).let { min(it, 12 - it) }
        return if (ca.second == cb.second) ring else if (ring == 0) 1 else ring + 1
    }

    fun compatibility(a: String?, b: String?): HarmonicMatch {
        val ca = camelot(a) ?: return HarmonicMatch.UNKNOWN
        val cb = camelot(b) ?: return HarmonicMatch.UNKNOWN
        val dist = camelotDistance(a, b) ?: return HarmonicMatch.UNKNOWN
        if (dist == 0) return HarmonicMatch.PERFECT
        if (dist == 1) return HarmonicMatch.HARMONIC
        // Classic DJ Energy Boost: +2 steps (whole tone up) or +7 steps (semitone up) in same mode
        val cwDelta = (cb.first - ca.first + 12) % 12
        if (ca.second == cb.second && (cwDelta == 2 || cwDelta == 7)) return HarmonicMatch.ENERGY_BOOST
        if (dist == 2) return HarmonicMatch.ENERGY_BOOST
        return HarmonicMatch.CLASH
    }

    private fun camelot(key: String?): Pair<Int, Boolean>? {
        val pc = pitchClass(key) ?: return null
        val minor = key!!.endsWith("minor")
        val majorRoot = if (minor) (pc + 3) % 12 else pc
        val number = (majorRoot * 7) % 12
        return number to minor
    }
}
