package com.soundly.player.crossmix

import com.soundly.player.LyricsParser
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Planned hand-over on a clock counted in the outgoing song's beats:
 * beat 0 is [outStartMs], bass changes hands and incoming [inCueMs] lands at [swapBeat],
 * and the outgoing song is gone by [lengthBeats].
 */
data class CrossmixPlan(
    val style: CrossmixStyle,
    val variation: Int,
    val lengthBeats: Int,
    val swapBeat: Int,
    val outStartMs: Long,
    val outBeatMs: Double,
    val inCueMs: Long,
    val inMediaPerBeat: Double,
    val inSpeed: Float,
    val outSpeed: Float = 1f,
    val beatMatched: Boolean,
    val inStartBeat: Float,
    val yieldAmount: Float = 0f,
    val inGainTrim: Float = 1f,
    val loudnessDeltaDb: Float = 0f,
    val outBpm: Float? = null,
    val inBpm: Float? = null,
    val outKey: String? = null,
    val inKey: String? = null,
    val outCamelot: String? = null,
    val inCamelot: String? = null,
    val harmonicMatch: HarmonicMatch = HarmonicMatch.UNKNOWN,
    val outWaveform: FloatArray = FloatArray(0),
    val inWaveform: FloatArray = FloatArray(0),
    val outBass: FloatArray = FloatArray(0),
    val inBass: FloatArray = FloatArray(0),
    val vocalSourceLabel: String = "",
    val barNudge: Int = 0,
    val isDjEarlyExit: Boolean = false,
) {
    fun inMediaAt(beat: Float): Double = inCueMs + (beat - swapBeat) * inMediaPerBeat

    val inStartMs: Long get() = inMediaAt(inStartBeat).toLong().coerceAtLeast(0L)

    fun outMediaAt(beat: Float): Double = outStartMs + beat * outBeatMs

    val outReleaseMs: Long get() = outMediaAt(lengthBeats + style.tailBeats + 1f).toLong()

    val mixDurationMs: Long get() = (lengthBeats * outBeatMs).roundToLong()
    val inAudibleStartMs: Long get() = inMediaAt(if (style.entersAtEnd) lengthBeats.toFloat() else 0f)
        .roundToLong().coerceAtLeast(0L)

    val inSettledBeat: Float get() = lengthBeats + 12f
}

data class CrossmixTrackInput(
    val mediaId: String,
    val durationMs: Long,
    val analysis: CrossmixTrackAnalysis?,
    val lyrics: String?,
)

object CrossmixPlanner {
    const val MaxLeadMs = 30_000L
    const val MaxEntryMs = 120_000L

    private const val ClashPerBeat = 0.35f
    private const val YieldCost = 0.24f
    private const val MaxOverlapMs = 16_500.0
    private const val MaxCalmOverlapMs = 24_000.0
    private const val MaxUnmatchedOverlapMs = 9_000.0
    private const val MinOverlapMs = 3_500.0
    private const val MinFastOverlapMs = 6_000.0
    private const val MaxSkippedMusicS = 14f
    private const val SharpEnergyChange = 0.18f
    private const val CalmEnergy = 0.45f
    private const val GestureBonus = 0.3f
    private const val AlwaysMixMinOverlapMs = 6_000.0
    private const val MaxProtectedIntroSkipMs = 2_000L
    private const val MaxLoudnessTrimDb = 5.5f

    fun plan(
        outgoing: CrossmixTrackInput,
        incoming: CrossmixTrackInput,
        settings: CrossmixSettings = CrossmixSettings.Default,
        cleanAutoOnly: Boolean = false,
        minOutStartMs: Long = 0L,
        recentStyles: List<CrossmixStyle> = emptyList(),
        styleOverride: CrossmixStyle? = null,
        barNudge: Int = 0,
        immediateFromMs: Long? = null,
        playedFromMs: Long = 0L,
    ): CrossmixPlan? {
        val out = outgoing.analysis
        val inc = incoming.analysis
        val naturalEnd = naturalEnd(outgoing)
        val durationMs = if (outgoing.durationMs > 0L) outgoing.durationMs else naturalEnd
        val firstAudibleMs = out?.leadingSilenceEndMs ?: 0L
        val useDjFlow = immediateFromMs == null && settings.timing == CrossmixTiming.DJ_FLOW
        val djExitWindow = if (useDjFlow) djWindow(outgoing, playedFromMs) ?: return null else null
        val djEntryWindow = if (useDjFlow) djWindow(incoming) ?: return null else null
        val defaultWindowStart = when {
            immediateFromMs != null -> immediateFromMs.coerceIn(0L, (naturalEnd - 4_000L).coerceAtLeast(0L))
            djExitWindow != null -> djExitWindow.first
            else -> (naturalEnd - MaxLeadMs).coerceAtLeast(0L)
        }
        val windowStart = max(defaultWindowStart, minOutStartMs)
        val windowEnd = when {
            immediateFromMs != null -> min(naturalEnd, windowStart + 24_000L)
            djExitWindow != null -> djExitWindow.last
            else -> naturalEnd
        }

        fun noPlan() = if (useDjFlow) null
        else fallback(outgoing, incoming, settings, cleanAutoOnly, windowStart, immediateFromMs != null)
        if (out == null || (!useDjFlow && !out.isBeatReliable) || windowStart >= windowEnd) return noPlan()
        val outGrid = if (useDjFlow) null else {
            val tailMs = (naturalEnd - 12_000L).coerceAtLeast(0L)
            val probeMs = if (immediateFromMs != null) (windowStart + 4_000L).coerceAtMost(naturalEnd) else tailMs
            out.localGrid(probeMs) ?: out.localGrid(tailMs) ?: return noPlan()
        }

        val maxSpeedUp = if (cleanAutoOnly) 0f else settings.tempoMatch.maxSpeedUp
        val tempo = tempoFactor(out, inc, maxSpeedUp)
        val rawBpmGap = computeRawBpmGap(out, inc)
        val keyReliable = out.keyConfidence > 0.28f && (inc?.keyConfidence ?: 0f) > 0.28f
        val keyDistance = if (keyReliable) CrossmixHarmony.camelotDistance(out.key, inc?.key) else null
        val harmonicMatch = if (keyReliable) CrossmixHarmony.compatibility(out.key, inc?.key) else HarmonicMatch.UNKNOWN
        val keyClash = keyDistance != null && keyDistance >= 3
        val vocalEnabled = settings.effectiveVocalProtection
        val outLines = if (vocalEnabled) parseLines(outgoing.lyrics) else emptyList()
        val inLines = if (vocalEnabled) parseLines(incoming.lyrics) else emptyList()
        val bars = out.barStartsMs()
        val inBars = inc?.barStartsMs() ?: LongArray(0)
        val djEntries = if (djEntryWindow != null && inc != null) djPoints(inc, inBars, djEntryWindow) else emptyList()
        val outVoice = Voice(outLines, out.vocal, vocalEnabled)
        val inVoice = Voice(inLines, inc?.vocal, vocalEnabled)
        val trackPeakEnergy = if (useDjFlow) computeTrackPeakEnergy(out) else 0.7f
        val exits = if (useDjFlow) {
            selectDjFlowExits(
                out = out,
                bars = bars,
                fromMs = windowStart,
                toMs = windowEnd,
                firstAudibleMs = firstAudibleMs,
                naturalEnd = naturalEnd,
                trackPeakEnergy = trackPeakEnergy,
                outLines = outLines,
                outVoice = outVoice,
            )
        } else {
            exitPoints(out, bars, requireNotNull(outGrid), windowStart, windowEnd)
        }
        if (exits.isEmpty()) return noPlan()
        val styleReferenceMs = if (useDjFlow) exits.first().swapMs else naturalEnd
        val vocalSampleStart = if (useDjFlow) (styleReferenceMs - 10_000L).coerceAtLeast(windowStart) else windowStart
        val vocalSampleEnd = if (useDjFlow) (styleReferenceMs + 10_000L).coerceAtMost(windowEnd) else windowEnd
        val vocalPair = outVoice.average(vocalSampleStart.toDouble(), vocalSampleEnd.toDouble()) *
            inVoice.average(0.0, 60_000.0)
        val canSync = if (useDjFlow) out.isBeatReliable && inc?.isBeatReliable == true else tempo != null
        val calmMatch = canSync && max(out.vibe.energy, inc?.vibe?.energy ?: 0.5f) < CalmEnergy
        val latestLanding = if (incoming.durationMs > 0L) min(MaxEntryMs, incoming.durationMs / 4) else MaxEntryMs
        val gesture = pairGesture(out, inc)
        val scratchOut = FxParams()
        val scratchIn = FxParams()
        val vocalSource = when {
            outLines.isNotEmpty() || inLines.isNotEmpty() -> "Synced lyrics"
            out.vocal.isNotEmpty() || inc?.vocal?.isNotEmpty() == true -> "Audio spectral"
            else -> "Heuristic"
        }

        data class Candidate(val plan: CrossmixPlan, val score: Float)
        val ranking = compareBy<Candidate> { it.score }
            .thenBy { it.plan.lengthBeats }
            .thenByDescending { it.plan.style.ordinal }
            .thenBy { if (useDjFlow) -it.plan.outStartMs else it.plan.outStartMs }
        var best: Candidate? = null

        fun consider(style: CrossmixStyle, picked: Boolean) {
            if (style.needsBeatMatch && !canSync) return
            if (!picked && !settings.isStyleAllowed(style)) return
            if (settings.alwaysMix && !picked && !style.blendsBoth) return
            var styleFit = styleFit(
                style = style,
                out = out,
                inc = inc,
                beatMatchable = tempo != null,
                rawBpmGap = rawBpmGap,
                keyDistance = keyDistance,
                harmonicMatch = harmonicMatch,
                outLines = outLines,
                referenceExitMs = styleReferenceMs,
                vocalPair = vocalPair,
                settings = settings,
            )
            if (picked) styleFit = max(styleFit, 0f) else if (styleFit <= -5f) return

            // Anti-repetition memory + user favorites boost in Automatic mode
            var varietyAdjustment = 0f
            if (!picked) {
                if (settings.antiRepeat && recentStyles.isNotEmpty()) {
                    val recencyIndex = recentStyles.indexOf(style)
                    if (recencyIndex >= 0) {
                        varietyAdjustment -= when (recencyIndex) {
                            0 -> 1.35f
                            1 -> 0.80f
                            2 -> 0.42f
                            else -> 0.20f
                        }
                    }
                }
                if (settings.isStyleFavorite(style)) {
                    varietyAdjustment += 0.65f
                }
            }

            val bonus = if (tempo == null && style == gesture) GestureBonus else 0f
            val locked = canSync && (style.needsBeatMatch || !style.entersAtEnd)
            for (length in style.lengths) {
                val swap = style.swapAt(length)
                for (exit in exits) {
                    val period = exit.grid.periodMs
                    if (!exit.rhythmic && style != CrossmixStyle.EqualPower) continue
                    val nudgeMs = barNudge * out.timeSignature * (outGrid?.periodMs ?: period)
                    if (!style.entersAtEnd && !overlapFits(length, length * period, locked, calmMatch, settings)) continue
                    val nudgedSwapMs = (exit.swapMs + nudgeMs).roundToLong()
                    val start = (nudgedSwapMs - swap * period).toLong()
                    val end = (start + length * period).toLong()
                    if (start < windowStart || end > naturalEnd - 150L) continue
                    if (useDjFlow && end + style.tailBeats * period > windowEnd) continue
                    if (useDjFlow && out.energyAround(nudgedSwapMs - 2_000L, 4_000L) < 0.18f) continue
                    val exitScore = if (useDjFlow) {
                        if (barNudge == 0) exit.djScore else djFeelScore(
                            out = out,
                            bars = bars,
                            grid = exit.grid,
                            swapMs = nudgedSwapMs,
                            firstAudibleMs = firstAudibleMs,
                            naturalEnd = naturalEnd,
                            trackPeakEnergy = trackPeakEnergy,
                            lines = outLines,
                            outVoice = outVoice,
                        )
                    } else {
                        exitScore(
                            out = out,
                            bars = bars,
                            grid = exit.grid,
                            swapMs = nudgedSwapMs,
                            endMs = end,
                            naturalEnd = naturalEnd,
                            lines = outLines,
                            style = style,
                            allowImmediate = immediateFromMs != null,
                        ) ?: continue
                    }
                    val landing = if (djEntryWindow != null && inc != null) {
                        pickDjLanding(
                            style = style,
                            out = out,
                            inc = inc,
                            swapMs = nudgedSwapMs,
                            swapBeat = swap,
                            length = length,
                            outBeatMs = period,
                            syncLocal = locked && exit.rhythmic,
                            maxSpeedUp = maxSpeedUp,
                            outVoice = outVoice,
                            inVoice = inVoice,
                            window = djEntryWindow,
                            points = djEntries,
                        )
                    } else {
                        pickLanding(
                            style = style,
                            out = out,
                            inc = inc,
                            bars = inBars,
                            swapMs = nudgedSwapMs,
                            swapBeat = swap,
                            outBeatMs = period,
                            tempo = tempo.takeIf { locked },
                            maxSpeedUp = maxSpeedUp,
                            outVoice = outVoice,
                            inVoice = inVoice,
                            latestMs = latestLanding,
                            preserveIntro = settings.preserveIntros,
                        )
                    } ?: continue
                    val match = landing.match
                    if (useDjFlow && match == null && !style.entersAtEnd &&
                        !overlapFits(length, length * period, matched = false, calmMatch = false, settings = settings)
                    ) continue
                    val inBeat = match?.inBeatMs ?: period
                    val heardFrom = if (style.entersAtEnd) length.toFloat() else 0f
                    val heardMs = landing.timeMs + (heardFrom - swap) * inBeat
                    val preRoll = min(4f, (heardMs / inBeat).toFloat()).coerceAtLeast(0f)
                    if (start + min(0f, heardFrom - preRoll) * period < minOutStartMs) continue
                    val incomingEnd = landing.timeMs + (length - swap) * inBeat
                    if (incoming.durationMs > 0L && incomingEnd > incoming.durationMs - 1_000L) continue

                    val (gainTrim, deltaDb) = computeLoudnessMatch(out, inc, nudgedSwapMs, landing.timeMs, settings.loudnessMatch)
                    val plan = CrossmixPlan(
                        style = style,
                        variation = if (60_000.0 / (outGrid?.periodMs ?: period) >= 118.0) 1 else 0,
                        lengthBeats = length,
                        swapBeat = swap,
                        outStartMs = start,
                        outBeatMs = period,
                        inCueMs = landing.timeMs,
                        inMediaPerBeat = inBeat,
                        inSpeed = match?.inSpeed ?: 1f,
                        outSpeed = match?.outSpeed ?: 1f,
                        beatMatched = match != null,
                        inStartBeat = heardFrom - preRoll,
                        inGainTrim = gainTrim,
                        loudnessDeltaDb = deltaDb,
                        outBpm = out.effectiveOutBpm,
                        inBpm = inc?.effectiveInBpm,
                        outKey = out.key,
                        inKey = inc?.key,
                        outCamelot = CrossmixHarmony.camelotCode(out.key),
                        inCamelot = CrossmixHarmony.camelotCode(inc?.key),
                        harmonicMatch = harmonicMatch,
                        vocalSourceLabel = vocalSource,
                        barNudge = barNudge,
                        isDjEarlyExit = useDjFlow,
                    )
                    val lengthFit = lengthFit(style, length, period, out, inc, keyClash, settings.length)
                    var chosen = plan
                    val found = vocalClash(plan, outVoice, inVoice, scratchOut, scratchIn)
                    var clash = found.beats * ClashPerBeat
                    if (!cleanAutoOnly && vocalEnabled && clash > 0.08f && !style.entersAtEnd &&
                        style != CrossmixStyle.FarAway && style != CrossmixStyle.Dampen && style != CrossmixStyle.VocalBridge
                    ) {
                        val yielding = plan.copy(yieldAmount = (found.sharedShare / 0.5f).coerceIn(0.35f, 1f))
                        val yieldClash = vocalClash(yielding, outVoice, inVoice, scratchOut, scratchIn).beats * ClashPerBeat + YieldCost
                        if (yieldClash < clash) {
                            chosen = yielding
                            clash = yieldClash
                        }
                    }
                    val tailFit = if (style.tailBeats > 0) {
                        ((durationMs - end) / (period * style.tailBeats)).coerceIn(0.0, 1.0).toFloat() * 0.3f
                    } else 0f
                    val candidate = Candidate(
                        chosen,
                        styleFit + varietyAdjustment + bonus + exitScore + landing.score + lengthFit + tailFit - clash,
                    )
                    if (best?.let { ranking.compare(candidate, it) > 0 } != false) best = candidate
                }
            }
        }

        if (cleanAutoOnly) {
            consider(CrossmixStyle.EqualPower, picked = true)
        } else {
            val forced = styleOverride ?: settings.style
            forced?.let { consider(it, picked = true) }
            if (best == null) {
                for (style in CrossmixStyle.djEntries) {
                    if (!settings.stunts && (style.use == StyleUse.Lift || style.use == StyleUse.Fall || style == CrossmixStyle.EchoOut)) {
                        if (!settings.isStyleFavorite(style)) continue
                    }
                    if (!settings.stunts && style.use == StyleUse.Flavour && settings.preset != CrossmixPreset.CHILL) {
                        if (!settings.isStyleFavorite(style)) continue
                    }
                    consider(style, picked = false)
                }
            }
            // If user's custom whitelist was too restrictive for this pair, fall back gracefully to Everyday pool
            if (best == null && settings.enabledStyles.isNotEmpty()) {
                for (style in CrossmixStyle.djEntries.filter { it.use == StyleUse.Everyday }) {
                    consider(style, picked = true)
                }
            }
        }

        if (best == null && useDjFlow && !cleanAutoOnly) consider(CrossmixStyle.EqualPower, picked = true)
        val plan = best?.plan ?: return noPlan()
        val outSpan = plan.mixDurationMs
        val inSpan = (plan.lengthBeats * plan.inMediaPerBeat).roundToLong()
        return plan.copy(
            outWaveform = out.waveformSlice(plan.outStartMs, outSpan, 42),
            inWaveform = inc?.waveformSlice(plan.inAudibleStartMs, inSpan, 42) ?: FloatArray(0),
            outBass = out.bassSlice(plan.outStartMs, outSpan, 42),
            inBass = inc?.bassSlice(plan.inAudibleStartMs, inSpan, 42) ?: FloatArray(0),
        )
    }

    private fun computeLoudnessMatch(
        out: CrossmixTrackAnalysis?,
        inc: CrossmixTrackAnalysis?,
        outMs: Long,
        inMs: Long,
        enabled: Boolean,
    ): Pair<Float, Float> {
        if (!enabled || out == null || inc == null) return 1f to 0f
        if (out.loudnessDb.isEmpty() && inc.loudnessDb.isEmpty()) return 1f to 0f
        val outDb = out.loudnessAroundDb(outMs - 4_000L, 8_000L)
        val inDb = inc.loudnessAroundDb(inMs + 4_000L, 8_000L)
        val rawDelta = (outDb - inDb)
        // Only apply meaningful correction (> 0.6 dB) and clamp safely to ±5.5 dB
        if (abs(rawDelta) < 0.6f) return 1f to 0f
        val deltaDb = rawDelta.coerceIn(-MaxLoudnessTrimDb, MaxLoudnessTrimDb)
        val linear = 10f.pow(deltaDb / 20f).coerceIn(0.53f, 1.88f)
        return linear to deltaDb
    }

    private fun computeRawBpmGap(out: CrossmixTrackAnalysis, inc: CrossmixTrackAnalysis?): Float? {
        val outBpm = out.effectiveOutBpm ?: return null
        val inBpm = inc?.effectiveInBpm ?: return null
        var best = Float.MAX_VALUE
        for (factor in BeatFactors) {
            val scaled = inBpm * factor
            val gap = abs(outBpm - scaled) / max(outBpm, scaled)
            if (gap < best) best = gap
        }
        return best
    }

    private class Voice(private val lines: List<Line>, private val curve: FloatArray?, private val enabled: Boolean) {
        fun at(ms: Double): Float {
            if (!enabled || ms < 0.0) return 0f
            if (lines.isNotEmpty()) return if (lines.any { ms >= it.start - 200 && ms <= it.end }) 1f else 0f
            val values = curve?.takeIf { it.isNotEmpty() } ?: return 0.35f
            val second = (ms / 1_000.0).toInt()
            return if (second in values.indices) values[second] * 0.85f else 0.35f
        }

        fun average(fromMs: Double, toMs: Double): Float {
            if (toMs <= fromMs) return at(fromMs)
            var sum = 0f
            var count = 0
            var t = fromMs
            while (t <= toMs) { sum += at(t); count++; t += 500.0 }
            return sum / max(1, count)
        }
    }

    private fun clarity(p: FxParams): Float {
        val words = (ln(p.highCutHz / 400f) / ln(3_500f / 400f)).coerceIn(0f, 1f)
        val body = 1f - (ln(max(p.lowCutHz, 20f) / 900f) / ln(3_200f / 900f)).coerceIn(0f, 1f)
        val pocketFactor = 1f - 0.78f * p.vocalPocket.coerceIn(0f, 1f)
        return (p.gain * p.midBand.coerceIn(0f, 1.2f) * words * body * pocketFactor * (1f - 0.5f * p.gateDepth)).coerceAtLeast(0f)
    }

    private class Clash(val beats: Float, val sharedShare: Float)

    private fun vocalClash(plan: CrossmixPlan, outVoice: Voice, inVoice: Voice, a: FxParams, b: FxParams): Clash {
        val style = plan.style
        val length = plan.lengthBeats.toFloat()
        val swap = plan.swapBeat.toFloat()
        val last = length + style.tailBeats
        var clash = 0f
        var shared = 0
        var beat = 0f
        while (beat <= last) {
            style.evaluate(CrossmixRole.Outgoing, beat, length, swap, plan.variation, a)
            style.evaluate(CrossmixRole.Incoming, beat, length, swap, plan.variation, b)
            if (plan.yieldAmount > 0f) {
                style.yieldVocals(CrossmixRole.Outgoing, beat, length, swap, plan.yieldAmount, a)
                style.yieldVocals(CrossmixRole.Incoming, beat, length, swap, plan.yieldAmount, b)
            }
            val outSings = outVoice.at(plan.outMediaAt(beat))
            val inSings = inVoice.at(plan.inMediaAt(beat))
            if (beat < length && outSings > 0.5f && inSings > 0.5f) shared++
            val both = clarity(a) * clarity(b)
            if (both > 0.02f) clash += both * outSings * inSings
            beat += 1f
        }
        return Clash(clash, shared / length.coerceAtLeast(1f))
    }

    internal fun continuity(out: CrossmixTrackAnalysis, inc: CrossmixTrackAnalysis?, beatMatchable: Boolean, keyDistance: Int?): Float {
        if (inc == null || !beatMatchable) return 0f
        val energy = 1f - (abs(inc.vibe.energy - out.vibe.energy) / 0.35f).coerceIn(0f, 1f)
        val groove = min(out.vibe.danceability, inc.vibe.danceability).coerceIn(0f, 1f)
        val key = when {
            keyDistance == null -> 0.6f
            keyDistance <= 1 -> 1f
            keyDistance == 2 -> 0.5f
            else -> 0f
        }
        val bass = 1f - abs(inc.vibe.bassWeight - out.vibe.bassWeight).coerceIn(0f, 1f)
        return (energy * 0.35f + groove * 0.3f + key * 0.25f + bass * 0.1f).coerceIn(0f, 1f)
    }

    private class Tempo(val factor: Float, val inBeatMs: Double)

    private data class Match(val inBeatMs: Double, val inSpeed: Float, val outSpeed: Float)

    private fun tempoFactor(out: CrossmixTrackAnalysis, inc: CrossmixTrackAnalysis?, maxSpeedUp: Float): Tempo? {
        if (inc == null || !inc.isBeatReliable) return null
        val outBpm = out.effectiveOutBpm ?: return null
        val inBpm = inc.effectiveInBpm ?: return null
        for (factor in BeatFactors) {
            val ratio = outBpm / (inBpm * factor)
            val tolerance = max(maxSpeedUp, 0.003f)
            if (ratio in 1f / (1f + tolerance)..(1f + tolerance)) return Tempo(factor, 60_000.0 / (inBpm * factor))
        }
        return null
    }

    /**
     * Meet-in-the-middle symmetrical tempo matching:
     * Splits the BPM adjustment evenly across outgoing & incoming using the geometric mean target,
     * halving perceptual stretch artifacts while keeping exact zero beat-clock drift:
     * `inSpeed / outSpeed == inBeat / outBeatMs`.
     */
    private fun beatMatch(grid: LocalGrid, factor: Float, outBeatMs: Double, maxSpeedUp: Float): Match? {
        val inBeat = grid.periodMs / factor
        val ratio = (inBeat / outBeatMs).toFloat()
        if (abs(ratio - 1f) < 0.003f) return Match(inBeat, 1f, 1f)
        if (maxSpeedUp <= 0f) return null
        val gap = if (ratio > 1f) ratio - 1f else (1f / ratio) - 1f
        if (gap > maxSpeedUp) return null
        val sqrtRatio = sqrt(ratio.toDouble()).toFloat()
        val inSpeed = sqrtRatio
        val outSpeed = 1f / sqrtRatio
        return Match(inBeat, inSpeed, outSpeed)
    }

    private fun pairGesture(out: CrossmixTrackAnalysis, inc: CrossmixTrackAnalysis?): CrossmixStyle {
        var hash = 17
        hash = hash * 31 + (((out.effectiveOutBpm ?: 0f) * 10f).roundToInt())
        hash = hash * 31 + (((inc?.effectiveInBpm ?: 0f) * 10f).roundToInt())
        hash = hash * 31 + (out.key?.hashCode() ?: 0)
        hash = hash * 31 + (inc?.key?.hashCode() ?: 0)
        return UnmatchedGestures[Math.floorMod(hash, UnmatchedGestures.size)]
    }

    private val UnmatchedGestures = listOf(
        CrossmixStyle.FilterSweep,
        CrossmixStyle.SilkBlend,
        CrossmixStyle.EchoOut,
        CrossmixStyle.VocalBridge,
    )

    private fun styleFit(
        style: CrossmixStyle,
        out: CrossmixTrackAnalysis,
        inc: CrossmixTrackAnalysis?,
        beatMatchable: Boolean,
        rawBpmGap: Float?,
        keyDistance: Int?,
        harmonicMatch: HarmonicMatch,
        outLines: List<Line>,
        referenceExitMs: Long,
        vocalPair: Float,
        settings: CrossmixSettings,
    ): Float {
        val outEnergy = out.energyAround(referenceExitMs - 10_000L, 16_000L)
        val tailEnergy = out.energyAround(referenceExitMs - 3_000L, 4_000L)
        val inEnergy = inc?.vibe?.energy ?: 0.5f
        val delta = inEnergy - out.vibe.energy
        val sharpEnd = tailEnergy > 0.62f
        if (style.use == StyleUse.Lift && style != CrossmixStyle.TempoGlide && delta < SharpEnergyChange) return -10f
        if (style.use == StyleUse.Fall && -delta < SharpEnergyChange) return -10f
        val dance = min(out.vibe.danceability, inc?.vibe?.danceability ?: 0.4f)
        val calm = 1f - max(out.vibe.energy, inEnergy)
        val clash = keyDistance != null && keyDistance >= 3
        val harmonic = harmonicMatch == HarmonicMatch.PERFECT || harmonicMatch == HarmonicMatch.HARMONIC
        val energyBoostKey = harmonicMatch == HarmonicMatch.ENERGY_BOOST
        val vocalsNearEnd = outLines.any { it.end in (referenceExitMs - 8_000L)..(referenceExitMs + 2_000L) }
        val outro = outEnergy < 0.45f
        val overlaps = !style.entersAtEnd
        val continuous = continuity(out, inc, beatMatchable, keyDistance)
        val bridgeCandidate = rawBpmGap != null && rawBpmGap in 0.045f..0.14f

        var score = when (style) {
            CrossmixStyle.SilkBlend -> 0.52f + dance * 0.28f + calm * 0.25f + (if (!beatMatchable) 0.22f else 0f)
            CrossmixStyle.BassSwap -> 0.38f + dance * 1.35f + out.vibe.bassWeight * 0.45f
            CrossmixStyle.ClubIsolator -> 0.42f + dance * 1.45f + out.vibe.bassWeight * 0.4f + (if (harmonic) 0.45f else 0f)
            CrossmixStyle.VocalBridge -> 0.15f + (if (vocalsNearEnd) 0.85f else 0f) + vocalPair * 1.25f + (if (harmonic) 0.25f else 0f)
            CrossmixStyle.OutroLoopExtend -> 0.18f + (if (sharpEnd) 0.95f else -0.25f) + dance * 0.95f
            CrossmixStyle.TempoGlide -> 0.12f + (if (bridgeCandidate) 1.35f else -0.6f) + max(0f, delta) * 0.7f
            CrossmixStyle.FilterSweep -> 0.46f + dance * 0.2f + (if (!beatMatchable) 0.28f else 0f) + (if (clash) 0.38f else 0f)
            CrossmixStyle.EchoOut -> 0.36f + (if (!beatMatchable) 0.28f else 0f) + max(0f, -delta) * 0.4f + (if (vocalsNearEnd) 0.15f else 0f)
            CrossmixStyle.VocalHandoff -> 0.12f + (if (vocalsNearEnd) 0.85f else -0.55f) + (if (!beatMatchable) 0.28f else 0f)
            CrossmixStyle.DropCut -> 0.12f + dance * 0.9f + inEnergy * 0.5f + max(0f, delta) * 0.4f + (if (energyBoostKey) 0.3f else 0f)
            CrossmixStyle.HarmonicGlide -> 0.22f + (if (harmonic) 1.25f else -0.75f) + dance * 0.35f
            CrossmixStyle.FarAway -> 0.08f + vocalPair * 1.35f + calm * 0.55f + (1f - dance) * 0.2f
            CrossmixStyle.Dampen -> 0.08f + vocalPair * 1.25f + dance * 0.12f
            CrossmixStyle.HighPassLift -> 0.32f + delta * 1.4f + dance * 0.3f
            CrossmixStyle.Backspin -> 0.22f + out.vibe.energy * 0.5f + delta * 0.6f
            CrossmixStyle.LoopRoll -> 0.25f + dance * 0.95f + delta * 0.65f
            CrossmixStyle.RiserBuild -> 0.16f + delta * 1.6f + dance * 0.45f
            CrossmixStyle.ThunderDrop -> 0.16f + delta * 1.35f + out.vibe.bassWeight * 0.45f
            CrossmixStyle.TapeStop -> 0.22f - delta * 0.6f + out.vibe.energy * 0.3f
            CrossmixStyle.VinylBrakeEcho -> 0.28f - delta * 0.75f + out.vibe.bassWeight * 0.35f + (if (clash) 0.3f else 0f)
            CrossmixStyle.PowerDown -> 0.16f - delta * 0.9f + (if (out.vibe.minor) 0.22f else 0f)
            CrossmixStyle.Downlifter -> 0.18f - delta * 1.3f

            // Unlocked Flavour styles — musically contextualized!
            CrossmixStyle.DubThrow -> 0.18f + out.vibe.bassWeight * 0.65f + (if (out.vibe.minor) 0.25f else 0f) + (if (clash) 0.35f else 0f)
            CrossmixStyle.ReverbWash -> 0.15f + calm * 0.95f + (if (outro) 0.35f else 0f) + (if (harmonic) 0.2f else 0f)
            CrossmixStyle.SpiralWash -> 0.18f + calm * 0.7f + (1f - out.vibe.bassWeight) * 0.3f + (if (out.vibe.minor) 0.25f else 0f)
            CrossmixStyle.RewindWash -> 0.10f + out.vibe.energy * 0.55f + (if (clash) 0.3f else 0f)
            CrossmixStyle.StutterGate -> 0.12f + dance * 1.05f + out.vibe.energy * 0.35f
            CrossmixStyle.GateFade -> 0.10f + dance * 0.85f + (if (harmonic) 0.25f else 0f)
            CrossmixStyle.PhaserGlide -> 0.14f + calm * 0.55f + out.vibe.brightness * 0.45f + (if (harmonic) 0.25f else 0f)
            CrossmixStyle.LofiMelt -> 0.12f + calm * 0.85f + (if (out.vibe.minor) 0.3f else 0f) + (if (!beatMatchable) 0.2f else 0f)
            CrossmixStyle.SpatialOrbit -> 0.14f + calm * 0.65f + out.vibe.brightness * 0.35f + (if (harmonic) 0.25f else 0f)
            CrossmixStyle.DopplerPass -> 0.10f + dance * 0.5f + out.vibe.energy * 0.35f
            CrossmixStyle.BreakdownBridge -> 0.18f + calm * 0.6f + (if (clash) 0.45f else 0f) + (if (outro) 0.25f else 0f)
            CrossmixStyle.EqualPower -> 0.5f
        }

        // Harmonic priority adjustment
        val harmonicWeight = if (settings.harmonicPriority) 1f else 0.45f
        if (overlaps && clash && style != CrossmixStyle.FilterSweep && style != CrossmixStyle.BreakdownBridge) {
            score -= 0.72f * harmonicWeight
        }
        if (!overlaps && clash) {
            score += 0.28f * harmonicWeight
        }
        if (overlaps && harmonic) {
            score += 0.25f * harmonicWeight
        }

        if (outro && style.entersAtEnd && style != CrossmixStyle.VocalHandoff && style != CrossmixStyle.EchoOut) score -= 0.3f

        score += when (style) {
            CrossmixStyle.ClubIsolator, CrossmixStyle.BassSwap, CrossmixStyle.HarmonicGlide -> continuous * 1.6f
            CrossmixStyle.OutroLoopExtend, CrossmixStyle.VocalBridge -> continuous * 1.15f
            CrossmixStyle.SilkBlend -> continuous * 1.0f
            CrossmixStyle.FilterSweep, CrossmixStyle.TempoGlide -> continuous * 0.55f
            CrossmixStyle.Backspin, CrossmixStyle.TapeStop, CrossmixStyle.VinylBrakeEcho, CrossmixStyle.PowerDown,
            CrossmixStyle.DropCut, CrossmixStyle.ThunderDrop, CrossmixStyle.LoopRoll, CrossmixStyle.RiserBuild,
            CrossmixStyle.HighPassLift, CrossmixStyle.Downlifter -> -continuous * 1.1f
            else -> -continuous * 0.3f
        }

        // DJ Personality bias
        score += when (settings.preset) {
            CrossmixPreset.PURIST -> when (style) {
                CrossmixStyle.SilkBlend, CrossmixStyle.HarmonicGlide, CrossmixStyle.FilterSweep, CrossmixStyle.ClubIsolator -> 0.65f
                else -> if (style.use == StyleUse.Everyday) 0.1f else -0.85f
            }
            CrossmixPreset.CLUB -> when (style) {
                CrossmixStyle.ClubIsolator, CrossmixStyle.BassSwap, CrossmixStyle.HarmonicGlide,
                CrossmixStyle.OutroLoopExtend, CrossmixStyle.VocalBridge, CrossmixStyle.TempoGlide -> 0.55f
                else -> 0f
            }
            CrossmixPreset.FESTIVAL -> when (style.use) {
                StyleUse.Lift, StyleUse.Fall -> 0.75f
                StyleUse.Flavour -> if (style in setOf(CrossmixStyle.DubThrow, CrossmixStyle.StutterGate, CrossmixStyle.RewindWash, CrossmixStyle.SpiralWash)) 0.65f else 0.2f
                StyleUse.Everyday -> if (style == CrossmixStyle.DropCut || style == CrossmixStyle.ClubIsolator) 0.45f else 0f
            }
            CrossmixPreset.CHILL -> when (style) {
                CrossmixStyle.ReverbWash, CrossmixStyle.SpiralWash, CrossmixStyle.FarAway, CrossmixStyle.Dampen,
                CrossmixStyle.LofiMelt, CrossmixStyle.SpatialOrbit, CrossmixStyle.PhaserGlide,
                CrossmixStyle.VocalBridge, CrossmixStyle.SilkBlend, CrossmixStyle.BreakdownBridge -> 0.75f
                CrossmixStyle.Backspin, CrossmixStyle.ThunderDrop, CrossmixStyle.LoopRoll,
                CrossmixStyle.StutterGate, CrossmixStyle.DropCut -> -1.1f
                else -> 0f
            }
            CrossmixPreset.CUSTOM -> 0f
        }
        return score
    }

    private fun overlapFits(length: Int, lengthMs: Double, matched: Boolean, calmMatch: Boolean, settings: CrossmixSettings): Boolean {
        val setting = settings.length
        val longest = when {
            !matched -> MaxUnmatchedOverlapMs
            calmMatch -> MaxCalmOverlapMs
            else -> MaxOverlapMs
        } * setting.scale
        val counted = if (60_000.0 * length / lengthMs >= 140.0) MinFastOverlapMs else MinOverlapMs
        val shortest = if (settings.alwaysMix) max(counted, AlwaysMixMinOverlapMs) else counted
        return lengthMs in shortest..max(shortest * 1.35, longest) && (length < 32 || calmMatch || setting == CrossmixLength.LONG)
    }

    private class Exit(val swapMs: Long, val grid: LocalGrid, val rhythmic: Boolean = true, val djScore: Float = 0f)

    private fun djWindow(track: CrossmixTrackInput, playedFromMs: Long = 0L): LongRange? {
        val analysis = track.analysis ?: return null
        if (analysis.energy.isEmpty()) return null
        val end = naturalEnd(track)
        val firstAudible = analysis.leadingSilenceEndMs
        val musicMs = end - firstAudible
        if (musicMs <= 0L) return null
        val minPlayMs = (musicMs / 5).coerceIn(8_000L, 38_000L)
        val start = max(firstAudible, playedFromMs) + minPlayMs
        val outroMs = (musicMs / 6).coerceIn(6_000L, 32_000L)
        val coveredMs = min(analysis.analyzedMs, analysis.energy.size * 1_000L)
        val last = min(end - outroMs, coveredMs - 4_000L)
        return (start..last).takeIf { last - start >= 4_000L }
    }

    private data class DjPoint(val timeMs: Long, val grid: LocalGrid?, val barIndex: Int, val neural: Boolean)

    private fun djPoints(track: CrossmixTrackAnalysis, bars: LongArray, window: LongRange): List<DjPoint> {
        val head = track.neuralOpeningDownbeatsMs
        val tail = track.neuralTailDownbeatsMs
        val neural = (head + tail).filter { it in window }.toHashSet()
        fun coveredByNeural(time: Long, downbeats: List<Long>): Boolean =
            downbeats.isNotEmpty() && time in downbeats.first()..downbeats.last() &&
                downbeats.binarySearch(time).let { index ->
                    if (index >= 0) true else {
                        val next = -index - 1
                        downbeats[next] - downbeats[next - 1] <= 6_000L
                    }
                }

        val rhythmicBars = if (track.isBeatReliable) bars.toList() else emptyList()
        val times = (rhythmicBars.filter { it in window && !coveredByNeural(it, head) && !coveredByNeural(it, tail) } + neural)
            .sorted()
        val points = times.map { time ->
            val grid = track.localGrid(time).takeIf { track.isBeatReliable }
            DjPoint(time, grid, nearestBar(bars, time, grid?.periodMs?.div(3) ?: 120.0), time in neural)
        }
        if (points.isNotEmpty()) return points
        // The DSP can apply a gain-only fade using elapsed time when there is no usable beat grid.
        return (window.first..window.last step 2_000L).map { DjPoint(it, null, -1, false) }
    }

    private fun nearestBar(bars: LongArray, timeMs: Long, toleranceMs: Double): Int {
        val index = bars.binarySearch(timeMs)
        if (index >= 0) return index
        val next = -index - 1
        return when {
            next > 0 && timeMs - bars[next - 1] < toleranceMs -> next - 1
            next < bars.size && bars[next] - timeMs < toleranceMs -> next
            else -> -1
        }
    }

    private fun exitPoints(out: CrossmixTrackAnalysis, bars: LongArray, grid: LocalGrid, fromMs: Long, toMs: Long): List<Exit> {
        // Prioritize neural tail downbeats if available in this window!
        val neuralBars = out.neuralTailDownbeatsMs.filter { it in fromMs..toMs }
        if (neuralBars.isNotEmpty()) {
            return neuralBars.map { bar ->
                val local = out.localGrid(bar) ?: grid
                Exit(local.snap(bar), local)
            }
        }
        val inWindow = bars.filter { it in fromMs..toMs }
        if (inWindow.isNotEmpty()) {
            return inWindow.map { bar ->
                val local = out.localGrid(bar) ?: grid
                Exit(local.snap(bar), local)
            }
        }
        val points = ArrayList<Exit>()
        var t = grid.snap(fromMs).toDouble()
        val barBeats = out.timeSignature.coerceIn(2, 6)
        while (t <= toMs) {
            if (t >= fromMs) points += Exit(t.toLong(), grid)
            t += barBeats * grid.periodMs
        }
        return points
    }

    private fun computeTrackPeakEnergy(out: CrossmixTrackAnalysis): Float {
        if (out.energy.isEmpty()) return 0.7f
        val sorted = out.energy.sortedArray()
        val p90 = sorted[((sorted.size - 1) * 0.90f).roundToInt().coerceIn(0, sorted.lastIndex)]
        return p90.coerceIn(0.35f, 1f)
    }

    private fun selectDjFlowExits(
        out: CrossmixTrackAnalysis,
        bars: LongArray,
        fromMs: Long,
        toMs: Long,
        firstAudibleMs: Long,
        naturalEnd: Long,
        trackPeakEnergy: Float,
        outLines: List<Line>,
        outVoice: Voice,
    ): List<Exit> {
        val scored = djPoints(out, bars, fromMs..toMs).mapNotNull { point ->
            val local = point.grid ?: LocalGrid(point.timeMs.toDouble(), 500.0, 0)
            val snapped = local.snap(point.timeMs)
            if (snapped !in fromMs..toMs) return@mapNotNull null
            val s = djFeelScore(
                out = out,
                bars = bars,
                grid = local,
                swapMs = snapped,
                firstAudibleMs = firstAudibleMs,
                naturalEnd = naturalEnd,
                trackPeakEnergy = trackPeakEnergy,
                lines = outLines,
                outVoice = outVoice,
            )
            Exit(snapped, local, point.grid != null, s)
        }.sortedByDescending { it.djScore }

        // Keep candidates from across the song so the landing fit can outweigh the exit score.
        val regional = scored.distinctBy { (it.swapMs - fromMs) * 12 / (toMs - fromMs + 1) }
        val picked = regional.toMutableList()
        for (exit in scored) {
            if (picked.size >= 20) break
            if (picked.none { abs(it.swapMs - exit.swapMs) < 2_000L }) picked += exit
        }
        return picked.sortedByDescending { it.djScore }
    }

    /**
     * Musical fit for exiting at [swapMs]:
     * rewards real structural section boundaries, 8/4-bar phrases, post-chorus energy/bass drops
     * (breakdowns), vocal breathing room, and leaving the track only after its first climax.
     */
    private fun djFeelScore(
        out: CrossmixTrackAnalysis,
        bars: LongArray,
        grid: LocalGrid,
        swapMs: Long,
        firstAudibleMs: Long,
        naturalEnd: Long,
        trackPeakEnergy: Float,
        lines: List<Line>,
        outVoice: Voice,
    ): Float {
        val barIndex = nearestBar(bars, swapMs, grid.periodMs / 3)
        val isSection = barIndex >= 0 && barIndex in out.sectionBars
        val isNeuralDownbeat = (out.neuralTailDownbeatsMs.any { abs(it - swapMs) < grid.periodMs / 3 } ||
            out.neuralOpeningDownbeatsMs.any { abs(it - swapMs) < grid.periodMs / 3 })

        val sectionBonus = if (isSection) 1.05f else 0f
        val phraseBonus = when {
            barIndex >= 0 -> when (out.phraseLevel(barIndex)) {
                8 -> 0.85f
                4 -> 0.45f
                2 -> 0.12f
                else -> -0.50f
            }
            isNeuralDownbeat -> 0.55f
            else -> -0.30f
        }

        // Climax → Breakdown / Post-chorus drop detection
        val beforeEnergy = out.energyAround(swapMs - 4_500L, 6_000L)
        val afterEnergy = out.energyAround(swapMs + 4_500L, 6_000L)
        val beforeBass = out.bassAround(swapMs - 4_000L, 5_000L)
        val afterBass = out.bassAround(swapMs + 4_000L, 5_000L)
        val energyDrop = (beforeEnergy - afterEnergy).coerceIn(-0.25f, 0.65f)
        val bassDrop = (beforeBass - afterBass).coerceIn(-0.20f, 0.55f)
        val dynamicFit = when {
            beforeEnergy >= trackPeakEnergy * 0.72f && (energyDrop > 0.08f || bassDrop > 0.10f) ->
                energyDrop * 1.45f + bassDrop * 0.70f
            isSection && beforeBass > 0.45f && afterBass > 0.42f && abs(energyDrop) < 0.12f ->
                0.45f
            else -> energyDrop * 0.50f
        }

        // Vocal breathing room: avoid cutting mid-sentence; love post-chorus instrumental gaps
        val midLine = lines.any { swapMs > it.start + 300L && swapMs < it.end - 200L }
        val afterLine = lines.any { swapMs - it.end in 0L..2_500L }
        val clearLyricGap = lines.isNotEmpty() && lines.none { it.start < swapMs + 3_500L && it.end > swapMs }
        val lyricScore = (if (midLine) -0.95f else 0f) +
            (if (afterLine) 0.35f else 0f) +
            (if (clearLyricGap) 0.40f else 0f)

        val vBefore = outVoice.average((swapMs - 5_000L).toDouble(), swapMs.toDouble())
        val vAfter = outVoice.average(swapMs.toDouble(), (swapMs + 6_000L).toDouble())
        val spectralVocal = (vBefore - vAfter).coerceIn(0f, 0.6f) * 0.80f + when {
            vAfter < 0.25f -> 0.28f
            vAfter > 0.68f -> -0.40f
            else -> 0f
        }

        // Satisfaction arc: ensure the song has already hit its first hook/chorus before leaving
        var peakReachedBefore = 0f
        if (out.energy.isNotEmpty()) {
            val fromSec = (firstAudibleMs / 1_000L).toInt().coerceIn(0, out.energy.lastIndex)
            val toSec = (swapMs / 1_000L).toInt().coerceIn(fromSec, out.energy.lastIndex)
            for (s in fromSec..toSec) {
                if (out.energy[s] > peakReachedBefore) peakReachedBefore = out.energy[s]
            }
        } else {
            peakReachedBefore = trackPeakEnergy
        }
        val climaxArc = when {
            peakReachedBefore >= trackPeakEnergy * 0.85f -> 0.45f
            peakReachedBefore < trackPeakEnergy * 0.70f -> -0.65f
            else -> 0f
        }

        // DJ sweet-spot lift (35%..76% of the song) while actively discouraging lingering near the outro
        val span = (naturalEnd - firstAudibleMs).coerceAtLeast(1L)
        val posFrac = ((swapMs - firstAudibleMs).toFloat() / span).coerceIn(0f, 1f)
        val sweetSpot = when {
            posFrac in 0.35f..0.76f -> 0.40f
            posFrac > 0.80f -> -0.35f
            else -> 0f
        }

        return sectionBonus + phraseBonus + dynamicFit + lyricScore + spectralVocal + climaxArc + sweetSpot
    }

    private fun exitScore(
        out: CrossmixTrackAnalysis,
        bars: LongArray,
        grid: LocalGrid,
        swapMs: Long,
        endMs: Long,
        naturalEnd: Long,
        lines: List<Line>,
        style: CrossmixStyle,
        allowImmediate: Boolean,
    ): Float? {
        val skipped = out.audibleSeconds(endMs, naturalEnd)
        if (!allowImmediate && skipped > MaxSkippedMusicS) return null
        val lateness = if (allowImmediate) 0f else -max(0f, skipped - 4f) * 0.06f
        val barIndex = bars.indexOfFirst { abs(it - swapMs) < grid.periodMs / 3 }
        val isNeuralDownbeat = out.neuralTailDownbeatsMs.any { abs(it - swapMs) < grid.periodMs / 3 }
        val phrase = when {
            barIndex >= 0 -> when (out.phraseLevel(barIndex)) {
                8 -> 1f
                4 -> 0.6f
                2 -> 0.25f
                else -> 0f
            }
            isNeuralDownbeat -> 0.65f
            else -> 0f
        }
        val drop = (out.energyAround(swapMs - 3_000L, 4_000L) - out.energyAround(swapMs + 3_000L, 4_000L)).coerceIn(-0.3f, 0.5f)
        val midLine = lines.any { swapMs > it.start + 300L && swapMs < it.end - 200L }
        val afterLine = lines.any { swapMs - it.end in 0L..2_500L }
        var lyric = (if (midLine) -0.35f else 0f) + (if (afterLine) 0.15f else 0f)
        if (style == CrossmixStyle.VocalHandoff || style == CrossmixStyle.VocalBridge) lyric *= 2f
        return phrase * 0.9f + lateness + drop * 0.6f + lyric
    }

    private data class Landing(val timeMs: Long, val score: Float, val match: Match? = null)

    private fun pickLanding(
        style: CrossmixStyle,
        out: CrossmixTrackAnalysis,
        inc: CrossmixTrackAnalysis?,
        bars: LongArray,
        swapMs: Long,
        swapBeat: Int,
        outBeatMs: Double,
        tempo: Tempo?,
        maxSpeedUp: Float,
        outVoice: Voice,
        inVoice: Voice,
        latestMs: Long,
        preserveIntro: Boolean,
    ): Landing? {
        val inBeat = tempo?.inBeatMs ?: outBeatMs
        val runUpMs = if (style.entersAtEnd) 0.0 else swapBeat * inBeat
        if (inc == null) return Landing(runUpMs.toLong(), 0f)
        val start = inc.leadingSilenceEndMs
        val outEnergy = out.energyAround(swapMs - 4_000L)
        val outSinging = if (style.entersAtEnd) 0f else outVoice.average(swapMs - swapBeat * outBeatMs, swapMs.toDouble())
        val fromTop = (start + runUpMs).toLong()
        val candidates = ArrayList<Long>()
        if (style.entersAtEnd) candidates += start
        if (!style.entersAtEnd && fromTop <= latestMs) candidates += fromTop
        for (bar in bars) if (bar in start..latestMs && bar - runUpMs >= 0.0) candidates += bar
        for (bar in inc.neuralOpeningDownbeatsMs) if (bar in start..latestMs && bar - runUpMs >= 0.0) candidates += bar
        var best: Landing? = null
        for (time in candidates.distinct()) {
            val grid = if (tempo != null) inc.localGrid(time) else null
            val landing = grid?.snap(time) ?: time
            val match = if (tempo != null && grid != null) beatMatch(grid, tempo.factor, outBeatMs, maxSpeedUp) else null
            if (style.needsBeatMatch && match == null) continue
            val actualRunUp = if (style.entersAtEnd) 0.0 else swapBeat * (match?.inBeatMs ?: outBeatMs)
            val heardFrom = landing - actualRunUp
            if (heardFrom < -1.0 || landing > latestMs) continue
            val skipped = (heardFrom - start).coerceAtLeast(0.0)
            if (preserveIntro && skipped > MaxProtectedIntroSkipMs) continue
            val barIndex = bars.indexOfFirst { abs(it - time) < 60L }
            val phrase = when {
                style.entersAtEnd && time == start -> 0.7f
                time in inc.neuralOpeningDownbeatsMs -> 0.65f
                barIndex < 0 -> 0f
                else -> when (inc.phraseLevel(barIndex)) {
                    8 -> 1f
                    4 -> 0.5f
                    else -> 0.1f
                }
            }
            val section = if (barIndex >= 0 && barIndex in inc.sectionBars) 0.3f else 0f
            val before = inc.energyAround(time - 3_000L, 4_000L)
            val after = inc.energyAround(time + 3_000L, 4_000L)
            val energyFit = if (style.entersAtEnd) {
                (after - before).coerceIn(-0.2f, 0.5f) + (1f - abs(after - max(outEnergy, 0.6f))) * 0.5f
            } else {
                val bassRise = inc.bassAround(time + 3_000L, 4_000L) - inc.bassAround(time - 3_000L, 4_000L)
                ((after - before) + 0.5f * bassRise).coerceIn(-0.2f, 0.6f) * 1.2f + (1f - abs(after - max(outEnergy, 0.55f))) * 0.3f
            }
            val skipPenalty = (skipped / 20_000.0).toFloat()
            val inSinging = if (style.entersAtEnd) 0f else inVoice.average(heardFrom, landing.toDouble())
            val score = phrase * 0.8f + section + energyFit - skipPenalty - inSinging * (0.25f + outSinging * 0.9f) +
                (if (match != null) 0.7f else 0f)
            if (best == null || score > best.score) best = Landing(landing, score, match)
        }
        return best
    }

    private val BeatFactors = listOf(1f, 2f, 0.5f)

    private fun pickDjLanding(
        style: CrossmixStyle,
        out: CrossmixTrackAnalysis,
        inc: CrossmixTrackAnalysis,
        swapMs: Long,
        swapBeat: Int,
        length: Int,
        outBeatMs: Double,
        syncLocal: Boolean,
        maxSpeedUp: Float,
        outVoice: Voice,
        inVoice: Voice,
        window: LongRange,
        points: List<DjPoint>,
    ): Landing? {
        val audibleBeat = if (style.entersAtEnd) length else 0
        val outBefore = out.energyAround(swapMs - 3_000L, 4_000L)
        val outBass = out.bassAround(swapMs - 2_000L, 4_000L)
        val outDb = out.loudnessAroundDb(swapMs - 2_000L, 5_000L)
        val outSinging = outVoice.average(swapMs - swapBeat * outBeatMs, swapMs.toDouble())
        val latestStart = window.last - (window.last - window.first) / 4
        var best: Landing? = null
        for (point in points) {
            val grid = point.grid
            val match = if (syncLocal && grid != null) {
                BeatFactors.firstNotNullOfOrNull { beatMatch(grid, it, outBeatMs, maxSpeedUp) }
            } else null
            if (style.needsBeatMatch && match == null) continue
            val cue = if (match != null && grid != null) grid.snap(point.timeMs) else point.timeMs
            val period = match?.inBeatMs ?: outBeatMs
            val audibleStart = (cue + (audibleBeat - swapBeat) * period).roundToLong()
            val overlapEnd = cue + (length - swapBeat) * period
            if (audibleStart !in window.first..latestStart || overlapEnd > window.last) continue

            val startEnergy = inc.energyAround(audibleStart + 1_500L, 3_000L)
            val before = inc.energyAround(cue - 2_000L, 4_000L)
            val after = inc.energyAround(cue + 2_000L, 4_000L)
            if (startEnergy < 0.18f || after < 0.20f) continue
            val desiredChange = when (style.use) {
                StyleUse.Lift -> 0.20f
                StyleUse.Fall -> -0.20f
                else -> 0f
            }
            val energyFit = 1.7f * (1f - abs(outBefore + desiredChange - after)) + 0.50f * (after - before)
            val bassFit = 0.45f * (1f - abs(outBass - inc.bassAround(cue + 2_000L, 4_000L)))
            val dbGap = abs(outDb - inc.loudnessAroundDb(cue + 2_000L, 5_000L))
            val loudnessCost = (dbGap / 14f).coerceAtMost(1.5f)
            val phraseFit = when {
                point.barIndex in inc.sectionBars -> 0.65f
                point.barIndex >= 0 -> inc.phraseLevel(point.barIndex) / 8f * 0.45f
                point.neural -> 0.35f
                else -> 0f
            }
            val startVoice = inVoice.at(audibleStart.toDouble())
            val alreadySinging = inVoice.at(audibleStart - 1_000.0) * startVoice
            val singingOverlap = if (style.entersAtEnd) 0f else outSinging *
                inVoice.average(audibleStart.toDouble(), overlapEnd)
            val positionCost = (audibleStart - window.first).toFloat() /
                (latestStart - window.first).coerceAtLeast(1L) * 0.45f
            val score = energyFit + bassFit + phraseFit - loudnessCost - positionCost -
                0.65f * alreadySinging - 1.15f * singingOverlap + if (match != null) 0.55f else 0f
            if (best == null || score > best.score) best = Landing(cue, score, match)
        }
        return best
    }

    private fun lengthFit(style: CrossmixStyle, length: Int, period: Double, out: CrossmixTrackAnalysis, inc: CrossmixTrackAnalysis?, keyClash: Boolean, preference: CrossmixLength): Float {
        val calm = 1f - max(out.vibe.energy, inc?.vibe?.energy ?: 0.5f)
        val longest = style.lengths.last().toFloat()
        var fit = (length / longest - 0.5f) * (calm - 0.4f) * 0.6f
        val targetMs = (if (style.entersAtEnd) 4_500.0 else 9_000.0) * preference.scale
        fit -= abs(ln(length * period / targetMs)).toFloat() * 1.1f
        if (keyClash && !style.entersAtEnd && length > 8) fit -= 0.3f
        return fit
    }

    internal fun fallback(
        outgoing: CrossmixTrackInput,
        incoming: CrossmixTrackInput,
        settings: CrossmixSettings,
        cleanAutoOnly: Boolean,
        minStartMs: Long,
        late: Boolean = false,
    ): CrossmixPlan? {
        val end = naturalEnd(outgoing) - 150L
        val cue = openingCue(incoming.analysis, incoming.durationMs)
        val incomingRoom = if (incoming.durationMs > 0L) incoming.durationMs - cue - 1_000L else Long.MAX_VALUE
        val available = min(end - minStartMs, incomingRoom)
        if (available < 1_600L) return null
        val style = if (!cleanAutoOnly && settings.alwaysMix && !late) CrossmixStyle.FilterSweep else CrossmixStyle.EqualPower
        val lines = if (settings.effectiveVocalProtection) parseLines(outgoing.lyrics) else emptyList()
        val span = ((if (style == CrossmixStyle.FilterSweep) 9_000 else 6_000) * settings.length.scale).toLong()
            .coerceAtMost(available)
        val latestStart = end - span
        val start = lines.lastOrNull { it.end in max(minStartMs, latestStart - 1_500L)..latestStart && end - it.end <= incomingRoom }
            ?.end ?: latestStart
        val beats = 8
        val beatMs = (end - start).toDouble() / beats
        val swap = style.swapAt(beats)
        val (gainTrim, deltaDb) = computeLoudnessMatch(outgoing.analysis, incoming.analysis, start + (swap * beatMs).toLong(), cue, settings.loudnessMatch)
        return CrossmixPlan(
            style = style,
            variation = 0,
            lengthBeats = beats,
            swapBeat = swap,
            outStartMs = start,
            outBeatMs = beatMs,
            inCueMs = (cue + swap * beatMs).toLong(),
            inMediaPerBeat = beatMs,
            inSpeed = 1f,
            beatMatched = false,
            inStartBeat = 0f,
            inGainTrim = gainTrim,
            loudnessDeltaDb = deltaDb,
            outBpm = outgoing.analysis?.effectiveOutBpm,
            inBpm = incoming.analysis?.effectiveInBpm,
            outKey = outgoing.analysis?.key,
            inKey = incoming.analysis?.key,
            outCamelot = CrossmixHarmony.camelotCode(outgoing.analysis?.key),
            inCamelot = CrossmixHarmony.camelotCode(incoming.analysis?.key),
            harmonicMatch = CrossmixHarmony.compatibility(outgoing.analysis?.key, incoming.analysis?.key),
        )
    }

    internal fun openingCue(analysis: CrossmixTrackAnalysis?, durationMs: Long): Long {
        val maxCue = if (durationMs > 0L) min(12_000L, durationMs / 5) else 12_000L
        return (analysis?.leadingSilenceEndMs ?: 0L).coerceIn(0L, maxCue)
    }

    private fun naturalEnd(track: CrossmixTrackInput): Long {
        val analysis = track.analysis
        val duration = if (track.durationMs > 0L) track.durationMs else (analysis?.analyzedMs ?: 0L)
        val silence = analysis?.trailingSilenceStartMs?.takeIf {
            analysis.complete && analysis.analyzedMs >= duration - 1_000L && it > duration / 2
        }
        return min(duration, silence ?: duration)
    }

    private data class Line(val start: Long, val end: Long)

    private val SyncedStamp = Regex("""\[\d{1,2}:\d{2}""")

    private fun parseLines(lyrics: String?): List<Line> {
        if (lyrics.isNullOrBlank() || !SyncedStamp.containsMatchIn(lyrics)) return emptyList()
        val entries = runCatching { LyricsParser.parse(lyrics).syncedLines }.getOrNull().orEmpty()
            .mapNotNull { line -> line.timestampMs?.takeIf { line.text.isNotBlank() } }
        return entries.mapIndexed { index, startMs ->
            val next = entries.getOrNull(index + 1) ?: (startMs + 4_000L)
            Line(startMs, min(next, startMs + 8_000L))
        }
    }
}
