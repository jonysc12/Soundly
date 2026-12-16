package com.soundly.player

import com.soundly.data.model.Song
import com.soundly.player.crossmix.CrossmixLength
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.player.crossmix.CrossmixSettings
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.StyleUse
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class MixStyle {
    /** Fundido de potencia constante (sin/cos). */
    EQUAL_POWER,

    /** Hermanos de álbum: un empalme corto, no una mezcla. */
    GAPLESS,

    /** Motor DSP Crossmix con los 27 estilos de DJ, filtros, eco, reverb y plato. */
    CROSSMIX_DSP,
}

data class MixPlan(
    val blocked: Boolean = false,
    val shouldStart: Boolean = false,
    val reason: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val fadeMs: Long = 0L,
    val style: MixStyle = MixStyle.EQUAL_POWER,
    val preloadAtMs: Long = 0L,
    val analysis: TrackAnalysis? = null,
    val crossmixStyle: CrossmixStyle = CrossmixStyle.SilkBlend,
    val variation: Int = 0,
    val lengthBeats: Int = 16,
    val swapBeat: Int = 8,
    val outBeatMs: Double = 500.0,
    val inMediaPerBeat: Double = 500.0,
    val inCueMs: Long = 0L,
    val inSpeed: Float = 1f,
    val outSpeed: Float = 1f,
    val beatMatched: Boolean = false,
    val yieldAmount: Float = 0f,
    val statusSummary: String = "",
) {
    fun shouldPreload(positionMs: Long): Boolean = !blocked && positionMs >= preloadAtMs
}

object AutoMixPlanner {

    private const val MIN_TRACK_MS = 45_000L
    private const val MIX_WINDOW_MS = 30_000L
    private const val DEFAULT_OVERLAP_MS = 12_000L
    private const val MIN_OVERLAP_MS = 4_000L
    private const val MAX_OVERLAP_MS = 22_000L
    const val PRELOAD_LEAD_MS = 15_000L
    private const val GAPLESS_OVERLAP_MS = 2_500L

    private val BLOCKED_TEXT = Regex(
        """\b(podcast|episode|audiobook|live|concert|performance)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun plan(
        current: Song?,
        next: Song?,
        positionMs: Long,
        durationMs: Long,
        repeatOne: Boolean,
        hasNext: Boolean,
        analysis: TrackAnalysis? = null,
        currentAnalysis: TrackAnalysis? = null,
        albumSequential: Boolean = false,
        crossmixMode: CrossmixMode = CrossmixMode.CROSSMIX,
        settings: CrossmixSettings = CrossmixSettings.Default,
    ): MixPlan {
        if (durationMs <= 0L) return blocked("no-duration")
        if (repeatOne) return blocked("repeat-one")
        if (!hasNext || next == null) return blocked("nothing-to-mix")
        if (durationMs < MIN_TRACK_MS) return blocked("short-duration-guard")
        if (isBlockedContent(current) || isBlockedContent(next)) return blocked("blocked-speech-or-live")

        val naturalEnd = if (currentAnalysis != null && currentAnalysis.trailingSilenceStartMs > durationMs / 2) {
            min(durationMs, currentAnalysis.trailingSilenceStartMs)
        } else {
            durationMs
        }
        val nextCapMs = if (next.duration > 0L) min(45_000L, next.duration / 3) else 45_000L
        val rawLeadingSilence = (analysis?.leadingSilenceEndMs ?: 0L).coerceIn(0L, nextCapMs)
        val inCueMs = snapToEntryDownbeat(rawLeadingSilence, nextCapMs, analysis)

        val isSequentialAlbum = (albumSequential || settings.disableForGapless) && sameAlbum(current, next)
        if (isSequentialAlbum) {
            val earliestStart = max(0L, naturalEnd - MIX_WINDOW_MS)
            val start = max(earliestStart, naturalEnd - GAPLESS_OVERLAP_MS)
            val actualFade = (naturalEnd - start).coerceAtLeast(1L)
            return MixPlan(
                shouldStart = positionMs >= start,
                reason = "automix-same-album",
                startMs = start,
                endMs = naturalEnd,
                fadeMs = actualFade,
                style = MixStyle.GAPLESS,
                preloadAtMs = (start - PRELOAD_LEAD_MS).coerceAtLeast(0L),
                analysis = analysis,
                inCueMs = inCueMs,
                statusSummary = "Álbum continuo · reproducción sin pausas",
            )
        }

        val outBpm = (currentAnalysis?.bpm?.bpm ?: analysis?.bpm?.bpm ?: 120f).coerceIn(68f, 180f)
        val inBpm = (analysis?.bpm?.bpm ?: outBpm).coerceIn(68f, 180f)
        val vocalProb = max(currentAnalysis?.vocalProbability ?: 0f, analysis?.vocalProbability ?: 0f)

        // Modo AUTO (Auto Crossfade inteligente sin efectos DSP pesados)
        if (crossmixMode == CrossmixMode.AUTO) {
            val baseDurationMs = when {
                outBpm in 125f..165f -> 14_000L
                outBpm in 95f..124f  -> 11_000L
                outBpm in 70f..94f   -> 9_000L
                else                 -> 8_000L
            }
            val vocalAdjustedMs = if (vocalProb > 0.75f) {
                min(8_000L, baseDurationMs).coerceAtLeast(6_000L)
            } else {
                baseDurationMs
            }
            val scaledMs = (vocalAdjustedMs * settings.length.scale).toLong()
            val cap = min(naturalEnd / 4, if (next.duration > 0L) next.duration / 4 else Long.MAX_VALUE)
            val calculatedFade = min(scaledMs, cap).coerceAtLeast(min(MIN_OVERLAP_MS, cap)).coerceAtLeast(4_000L)
            val earliestStart = max(0L, naturalEnd - MIX_WINDOW_MS)
            val rawStart = max(earliestStart, naturalEnd - calculatedFade)
            val alignedStart = snapToDownbeat(rawStart, earliestStart, naturalEnd, currentAnalysis ?: analysis)
            val actualFade = (naturalEnd - alignedStart).coerceAtLeast(3_000L)
            return MixPlan(
                shouldStart = positionMs >= alignedStart,
                reason = "automix-auto-crossfade",
                startMs = alignedStart,
                endMs = naturalEnd,
                fadeMs = actualFade,
                style = MixStyle.EQUAL_POWER,
                preloadAtMs = (alignedStart - PRELOAD_LEAD_MS).coerceAtLeast(0L),
                analysis = analysis,
                inCueMs = inCueMs,
                statusSummary = "Auto Crossfade · ${actualFade / 1000}s · ${outBpm.roundToInt()} BPM",
            )
        }

        // Modo CROSSMIX (Motor completo de DJ con 27 estilos de Mochy-Music)
        val tempoMatch = computeTempoMatch(outBpm, inBpm, settings.tempoMatch.maxSpeedUp)
        val chosenStyle = chooseCrossmixStyle(
            current = current,
            next = next,
            outBpm = outBpm,
            inBpm = inBpm,
            vocalProb = vocalProb,
            beatMatched = tempoMatch.matched,
            settings = settings,
        )
        val lengths = chosenStyle.lengths
        val lengthBeats = when (settings.length) {
            CrossmixLength.SHORT -> lengths.first()
            CrossmixLength.MEDIUM -> lengths[lengths.size / 2]
            CrossmixLength.LONG -> lengths.last()
        }
        val swapBeat = chosenStyle.swapAt(lengthBeats)
        val outBeatMs = 60_000.0 / (outBpm * tempoMatch.outSpeed)
        val inBeatMs = 60_000.0 / (inBpm * tempoMatch.inSpeed)
        val variation = if (outBpm >= 118f) 1 else 0

        val rawOverlapMs = (lengthBeats * outBeatMs).toLong()
        val cap = min(naturalEnd / 3, if (next.duration > 0L) next.duration / 3 else Long.MAX_VALUE)
        val overlapMs = min(rawOverlapMs, cap).coerceIn(3_200L, MAX_OVERLAP_MS)
        val effectiveBeatMs = overlapMs.toDouble() / lengthBeats.coerceAtLeast(1)

        val earliestStart = max(0L, naturalEnd - MIX_WINDOW_MS)
        val rawStart = max(earliestStart, naturalEnd - overlapMs)
        val alignedStart = snapToDownbeat(rawStart, earliestStart, naturalEnd, currentAnalysis ?: analysis)
        val actualFade = (naturalEnd - alignedStart).coerceAtLeast(3_200L)

        val yieldAmount = if (vocalProb > 0.6f && !chosenStyle.entersAtEnd) {
            ((vocalProb - 0.5f) * 1.6f).coerceIn(0.35f, 0.9f)
        } else 0f

        val startClock = formatClock(alignedStart)
        val summary = buildString {
            append("${chosenStyle.label} a las $startClock")
            if (settings.style == chosenStyle) append(" · tu elección")
            if (tempoMatch.matched) append(" · sincronizado (${outBpm.roundToInt()} BPM)")
            if (yieldAmount > 0f) append(" · voces separadas")
        }

        return MixPlan(
            shouldStart = positionMs >= alignedStart,
            reason = "crossmix-${chosenStyle.name.lowercase()}",
            startMs = alignedStart,
            endMs = naturalEnd,
            fadeMs = actualFade,
            style = MixStyle.CROSSMIX_DSP,
            preloadAtMs = (alignedStart - PRELOAD_LEAD_MS).coerceAtLeast(0L),
            analysis = analysis,
            crossmixStyle = chosenStyle,
            variation = variation,
            lengthBeats = lengthBeats,
            swapBeat = swapBeat,
            outBeatMs = effectiveBeatMs,
            inMediaPerBeat = inBeatMs.coerceAtLeast(250.0),
            inCueMs = inCueMs,
            inSpeed = tempoMatch.inSpeed,
            outSpeed = tempoMatch.outSpeed,
            beatMatched = tempoMatch.matched,
            yieldAmount = yieldAmount,
            statusSummary = summary,
        )
    }

    private data class TempoMatchResult(
        val matched: Boolean,
        val inSpeed: Float,
        val outSpeed: Float,
    )

    private fun computeTempoMatch(outBpm: Float, inBpm: Float, maxSpeedUp: Float): TempoMatchResult {
        if (maxSpeedUp <= 0f) {
            val close = abs(outBpm - inBpm) / outBpm < 0.015f
            return TempoMatchResult(close, 1f, 1f)
        }
        for (factor in floatArrayOf(1f, 2f, 0.5f)) {
            val scaledIn = inBpm * factor
            val ratio = outBpm / scaledIn
            if (abs(ratio - 1f) < 0.004f) return TempoMatchResult(true, 1f, 1f)
            if (ratio > 1f && ratio - 1f <= maxSpeedUp) {
                return TempoMatchResult(true, ratio.coerceIn(1f, 1f + maxSpeedUp), 1f)
            }
            val inv = 1f / ratio
            if (inv > 1f && inv - 1f <= maxSpeedUp) {
                return TempoMatchResult(true, 1f, inv.coerceIn(1f, 1f + maxSpeedUp))
            }
        }
        return TempoMatchResult(false, 1f, 1f)
    }

    private fun chooseCrossmixStyle(
        current: Song?,
        next: Song?,
        outBpm: Float,
        inBpm: Float,
        vocalProb: Float,
        beatMatched: Boolean,
        settings: CrossmixSettings,
    ): CrossmixStyle {
        settings.style?.let { return it }

        val pairSeed = ((current?.title?.hashCode() ?: 0) * 31 + (next?.title?.hashCode() ?: 0)) and 0x7FFFFFFF
        val bpmDelta = inBpm - outBpm

        if (settings.alwaysMix) {
            val blendCandidates = if (beatMatched) {
                listOf(
                    CrossmixStyle.BassSwap,
                    CrossmixStyle.SilkBlend,
                    CrossmixStyle.HarmonicGlide,
                    CrossmixStyle.FilterSweep,
                )
            } else {
                listOf(
                    CrossmixStyle.SilkBlend,
                    CrossmixStyle.FilterSweep,
                )
            }
            return blendCandidates[pairSeed % blendCandidates.size]
        }

        if (settings.stunts && abs(bpmDelta) >= 14f) {
            val stuntCandidates = if (bpmDelta > 0f) {
                listOf(
                    CrossmixStyle.HighPassLift,
                    CrossmixStyle.RiserBuild,
                    CrossmixStyle.LoopRoll,
                    CrossmixStyle.Backspin,
                    CrossmixStyle.ThunderDrop,
                )
            } else {
                listOf(
                    CrossmixStyle.TapeStop,
                    CrossmixStyle.PowerDown,
                    CrossmixStyle.Downlifter,
                )
            }
            return stuntCandidates[pairSeed % stuntCandidates.size]
        }

        if (vocalProb > 0.72f) {
            val vocalCandidates = listOf(
                CrossmixStyle.Dampen,
                CrossmixStyle.FarAway,
                CrossmixStyle.VocalHandoff,
                CrossmixStyle.FilterSweep,
            )
            return vocalCandidates[pairSeed % vocalCandidates.size]
        }

        val everydayPool = if (beatMatched) {
            listOf(
                CrossmixStyle.BassSwap,
                CrossmixStyle.SilkBlend,
                CrossmixStyle.HarmonicGlide,
                CrossmixStyle.FilterSweep,
                CrossmixStyle.DropCut,
                CrossmixStyle.EchoOut,
            )
        } else {
            listOf(
                CrossmixStyle.SilkBlend,
                CrossmixStyle.FilterSweep,
                CrossmixStyle.EchoOut,
                CrossmixStyle.Dampen,
                CrossmixStyle.FarAway,
                CrossmixStyle.VocalHandoff,
            )
        }
        return everydayPool[pairSeed % everydayPool.size]
    }

    private fun snapToEntryDownbeat(
        leadingSilenceMs: Long,
        maxCueMs: Long,
        analysis: TrackAnalysis?,
    ): Long {
        val downbeats = analysis?.downbeats?.downbeatPositionsMs
        if (downbeats.isNullOrEmpty()) return leadingSilenceMs
        // Si hay silencio inicial, saltar al primer compás real después del silencio (hasta +3.5s)
        val candidate = downbeats.firstOrNull { it >= leadingSilenceMs && it <= leadingSilenceMs + 3_500L && it <= maxCueMs }
        return candidate ?: leadingSilenceMs
    }

    private fun snapToDownbeat(
        rawStart: Long,
        earliestStart: Long,
        durationMs: Long,
        analysis: TrackAnalysis?,
    ): Long {
        val structure = analysis?.downbeats ?: return rawStart
        val downbeats = structure.downbeatPositionsMs
        if (downbeats.isEmpty()) return rawStart

        val maxStart = durationMs - 2_500L
        if (maxStart <= earliestStart) return rawStart

        // 1. Buscar directamente si ya hay downbeats detectados en la ventana final
        val direct = downbeats
            .filter { it in earliestStart..maxStart }
            .minByOrNull { abs(it - rawStart) }
        if (direct != null && abs(direct - rawStart) <= 2_200L) {
            return direct
        }

        // 2. Extrapolar la grilla de compases desde el último downbeat detectado hasta el final de la pista
        val bpm = structure.bpm.takeIf { it in 50f..220f } ?: analysis.bpm.bpm.takeIf { it in 50f..220f } ?: return rawStart
        val timeSig = structure.timeSignature.coerceIn(2, 6)
        val barMs = (60_000.0 / bpm) * timeSig
        if (barMs < 400.0) return rawStart

        val anchor = downbeats.last()
        val barsFromAnchor = kotlin.math.round((rawStart - anchor) / barMs).toLong()
        val extrapolated = anchor + (barsFromAnchor * barMs).toLong()
        return if (extrapolated in earliestStart..maxStart && abs(extrapolated - rawStart) <= (barMs * 0.65).toLong()) {
            extrapolated
        } else {
            rawStart
        }
    }

    private fun formatClock(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }

    private fun sameAlbum(current: Song?, next: Song?): Boolean {
        if (current == null || next == null) return false
        if (current.album.equals("Cloud", ignoreCase = true) || next.album.equals("Cloud", ignoreCase = true)) return false
        if (current.album.isBlank() || current.artist.isBlank()) return false
        if (current.albumId != 0L && current.albumId == next.albumId && current.artist == next.artist) return true
        return current.album == next.album && current.artist == next.artist
    }

    private fun isBlockedContent(song: Song?): Boolean {
        if (song == null) return false
        val text = listOf(song.title, song.artist, song.album)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return BLOCKED_TEXT.containsMatchIn(text)
    }

    private fun blocked(reason: String) = MixPlan(blocked = true, reason = reason)
}
