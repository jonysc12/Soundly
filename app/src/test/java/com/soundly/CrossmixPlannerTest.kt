package com.soundly

import com.soundly.player.crossmix.CrossmixCurve
import com.soundly.player.crossmix.CrossmixHarmony
import com.soundly.player.crossmix.CrossmixLength
import com.soundly.player.crossmix.CrossmixPlanner
import com.soundly.player.crossmix.CrossmixPreset
import com.soundly.player.crossmix.CrossmixRole
import com.soundly.player.crossmix.CrossmixSettings
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.CrossmixTempoMatch
import com.soundly.player.crossmix.CrossmixTiming
import com.soundly.player.crossmix.CrossmixTrackAnalysis
import com.soundly.player.crossmix.CrossmixTrackInput
import com.soundly.player.crossmix.FxParams
import com.soundly.player.crossmix.HarmonicMatch
import com.soundly.player.crossmix.Vibe
import com.soundly.player.crossmix.sampleCrossmixStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CrossmixPlannerTest {
    @Test
    fun autoUsesOnlyVolumeAndKeepsOriginalTempo() {
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()),
            track("in", analysis(periodMs = 515L)),
            settings = CrossmixSettings(style = CrossmixStyle.EchoOut, alwaysMix = true),
            cleanAutoOnly = true,
        ))
        assertEquals(CrossmixStyle.EqualPower, plan.style)
        assertEquals(1f, plan.inSpeed)
        assertEquals(1f, plan.outSpeed)
        assertFalse(plan.beatMatched)

        val out = FxParams()
        val inc = FxParams()
        plan.style.evaluate(CrossmixRole.Outgoing, 4f, 8f, 4f, 0, out)
        plan.style.evaluate(CrossmixRole.Incoming, 4f, 8f, 4f, 0, inc)
        assertEquals(1f, out.gain * out.gain + inc.gain * inc.gain, 0.0001f)
        assertEquals(0f, inc.lowCutHz)
        assertEquals(FxParams.OpenHz, out.highCutHz)
        // Regression test: EqualPower (Auto mode) must NEVER cut sub-bass!
        assertEquals(0f, out.bassCut)
        assertEquals(0f, inc.bassCut)
    }

    @Test
    fun meetInTheMiddleSplitsTempoSymmetricallyWithZeroDrift() {
        val outA = analysis(periodMs = 500L) // 120 BPM
        val inB = analysis(periodMs = 476L)  // ~126 BPM (+5%)
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", outA),
            track("in", inB),
            settings = CrossmixSettings(tempoMatch = CrossmixTempoMatch.FULL, style = CrossmixStyle.ClubIsolator),
        ))
        assertTrue(plan.beatMatched)
        // Outgoing speeds up slightly, incoming slows down slightly (meet-in-the-middle!)
        assertTrue("outSpeed should be > 1.0: ${plan.outSpeed}", plan.outSpeed > 1.005f)
        assertTrue("inSpeed should be < 1.0: ${plan.inSpeed}", plan.inSpeed < 0.995f)
        // Exact beat-clock invariant: inSpeed / outSpeed == inMediaPerBeat / outBeatMs
        val expectedRatio = (plan.inMediaPerBeat / plan.outBeatMs).toFloat()
        assertEquals(expectedRatio, plan.inSpeed / plan.outSpeed, 0.002f)
    }

    @Test
    fun windowedLoudnessMatchBalancesVolumeDelta() {
        val quietOut = analysis().copy(loudnessDb = FloatArray(120) { -18f }, integratedLufs = -18f)
        val loudIn = analysis().copy(loudnessDb = FloatArray(120) { -10f }, integratedLufs = -10f)
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", quietOut),
            track("in", loudIn),
            settings = CrossmixSettings(loudnessMatch = true),
        ))
        // Incoming is 8 dB louder -> clamped to -5.5 dB trim (linear < 1.0)
        assertEquals(-5.5f, plan.loudnessDeltaDb, 0.1f)
        assertTrue("inGainTrim should attenuate louder incoming: ${plan.inGainTrim}", plan.inGainTrim in 0.50f..0.56f)
    }

    @Test
    fun antiRepetitionRotatesAwayFromRecentStyle() {
        val first = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()),
            track("in", analysis()),
            settings = CrossmixSettings(antiRepeat = true, preset = CrossmixPreset.CLUB),
        ))
        val second = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()),
            track("in", analysis()),
            settings = CrossmixSettings(antiRepeat = true, preset = CrossmixPreset.CLUB),
            recentStyles = listOf(first.style),
        ))
        assertNotEquals("Anti-repeat should choose a different style", first.style, second.style)
    }

    @Test
    fun stylePoolAndCamelotWheelWorkAccurately() {
        assertEquals("8B", CrossmixHarmony.camelotCode("C major"))
        assertEquals("8A", CrossmixHarmony.camelotCode("A minor"))
        assertEquals("9B", CrossmixHarmony.camelotCode("G major"))
        assertEquals("7B", CrossmixHarmony.camelotCode("F major"))
        assertEquals(HarmonicMatch.PERFECT, CrossmixHarmony.compatibility("C major", "C major"))
        assertEquals(HarmonicMatch.HARMONIC, CrossmixHarmony.compatibility("C major", "G major"))
        assertEquals(HarmonicMatch.HARMONIC, CrossmixHarmony.compatibility("C major", "A minor"))
        assertEquals(HarmonicMatch.CLASH, CrossmixHarmony.compatibility("C major", "F# major"))

        val poolPlan = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()),
            track("in", analysis()),
            settings = CrossmixSettings(enabledStyles = setOf(CrossmixStyle.VocalBridge.name)),
        ))
        assertEquals(CrossmixStyle.VocalBridge, poolPlan.style)
    }

    @Test
    fun allDjStylesAndManualCurvesEvaluateCleanly() {
        val params = FxParams()
        for (style in CrossmixStyle.entries) {
            val curves = sampleCrossmixStyle(style)
            assertTrue("${style.name} curves should not be empty", curves.out.isNotEmpty() && curves.inc.isNotEmpty())
            assertTrue("${style.name} out finite", curves.out.all { it.isFinite() && it in 0f..1f })
            assertTrue("${style.name} inc finite", curves.inc.all { it.isFinite() && it in 0f..1f })
            style.evaluate(CrossmixRole.Outgoing, 4f, 16f, 8f, 0, params)
            assertTrue("${style.name} gain finite", params.gain.isFinite())
        }
        for (curve in CrossmixCurve.entries) {
            val (oStart, iStart) = curve.evaluate(0f)
            val (oEnd, iEnd) = curve.evaluate(1f)
            assertTrue(abs(oStart - 1f) < 0.01f && abs(iStart) < 0.01f)
            assertTrue(abs(oEnd) < 0.01f && abs(iEnd - 1f) < 0.01f)
        }
    }

    @Test
    fun localGridUsesNeuralTailForOutgoingMixWindow() {
        val tailStart = 80_000L
        val tailBeats = LongArray(60) { tailStart + it * 500L + 90L }
        val analysis = analysis().copy(
            neuralTailStartMs = tailStart,
            neuralTailBeatsMs = tailBeats,
            neuralTailBpm = 120f,
        )
        assertEquals(100_090L, analysis.localGrid(100_095L)?.snap(100_095L))
    }

    @Test
    fun autoRespectsLengthEvenWithoutAnalysis() {
        val outgoing = track("out")
        val incoming = track("in")
        val short = requireNotNull(CrossmixPlanner.plan(outgoing, incoming, CrossmixSettings(length = CrossmixLength.SHORT), cleanAutoOnly = true))
        val long = requireNotNull(CrossmixPlanner.plan(outgoing, incoming, CrossmixSettings(length = CrossmixLength.LONG), cleanAutoOnly = true))
        assertTrue(long.mixDurationMs > short.mixDurationMs)
        assertEquals(0L, long.inAudibleStartMs)
        assertEquals(short.outStartMs + short.mixDurationMs, long.outStartMs + long.mixDurationMs)
    }

    @Test
    fun introProtectionLimitsSkippedMusicEvenWhenALaterPhraseIsStronger() {
        val incoming = analysis(leadingSilenceMs = 1_000L, sectionTimeMs = 16_000L)
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()), track("in", incoming), CrossmixSettings(preserveIntros = true),
        ))
        assertTrue(plan.inAudibleStartMs <= incoming.leadingSilenceEndMs + 2_000L)
        assertTrue(plan.inStartMs <= plan.inAudibleStartMs)
    }

    @Test
    fun lateFallbackFitsBothTracksAndCanDecline() {
        val out = CrossmixTrackInput("out", 100_000L, null, null)
        val inc = CrossmixTrackInput("in", 5_000L, null, null)
        val plan = requireNotNull(CrossmixPlanner.fallback(out, inc, CrossmixSettings.Default, true, 94_000L, late = true))
        assertTrue(plan.outStartMs >= 94_000L)
        assertTrue(plan.outStartMs + plan.mixDurationMs <= out.durationMs)
        assertTrue(plan.inMediaAt(plan.lengthBeats.toFloat()) <= inc.durationMs - 1_000L)
        assertNull(CrossmixPlanner.fallback(out, inc, CrossmixSettings.Default, true, 99_000L, late = true))
    }

    @Test
    fun incompleteAnalysisCannotSilenceTheUnanalyzedTail() {
        val out = track("out", analysis().copy(analyzedMs = 70_000L, trailingSilenceStartMs = 60_000L))
        val plan = requireNotNull(CrossmixPlanner.plan(out, track("in"), cleanAutoOnly = true))
        assertTrue(plan.outStartMs > 100_000L)
    }

    @Test
    fun localGridUsesNeuralOpeningAndRejectsUnstableOrUncoveredRegions() {
        val opening = LongArray(50) { it * 500L + 125L }
        val analysis = analysis().copy(neuralOpeningBeatsMs = opening, neuralOpeningBpm = 120f)
        assertEquals(4_125L, analysis.localGrid(4_130L)?.snap(4_130L))
        assertEquals(60_000L, analysis.localGrid(60_010L)?.snap(60_010L))
        assertNull(analysis.localGrid(130_000L))
        val irregular = analysis.copy(neuralOpeningBeatsMs = LongArray(0), beatsMs = LongArray(40) { it * 500L + if (it % 2 == 0) 0L else 200L })
        assertNull(irregular.localGrid(6_000L))
    }

    @Test
    fun djFlowCanUseAGoodPhraseBeforeFiftySecondsOnShorterTracks() {
        val durationSec = 90
        val outAnalysis = structuredAnalysis(
            durationSec = durationSec,
            sectionSeconds = intArrayOf(0, 8, 32, 48),
            energyFn = { s ->
                when {
                    s in 16..31 -> 0.92f // Early hook
                    s in 32..48 -> 0.26f
                    else -> 0.72f
                }
            },
            bassFn = { s -> if (s in 32..48) 0.15f else 0.65f },
            vocalFn = { s -> if (s in 32..48) 0.05f else 0.75f },
        )
        val outTrack = CrossmixTrackInput("out", durationSec * 1_000L, outAnalysis, null)
        val inTrack = track("in", analysis())
        val plan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            inTrack,
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW, preset = CrossmixPreset.CLUB),
        ))
        assertTrue(
            "Expected a phrase around the first breakdown: ${plan.outStartMs}",
            plan.outStartMs in 18_000L..42_000L,
        )
    }

    @Test
    fun djFlowExitsAtPostChorusBreakdownAfter50Seconds() {
        val durationSec = 210
        // Intro 0..16, Chorus 1 (high energy + vocals) 16..88, clean Post-Chorus Breakdown 88..112,
        // Verse/Chorus 2 112..210 (sung right up to end).
        val outAnalysis = structuredAnalysis(
            durationSec = durationSec,
            sectionSeconds = intArrayOf(0, 16, 88, 112, 144),
            energyFn = { s ->
                when {
                    s < 16 -> 0.40f
                    s in 16..87 -> 0.90f
                    s in 88..111 -> 0.30f
                    else -> 0.80f
                }
            },
            bassFn = { s ->
                when {
                    s in 16..87 -> 0.85f
                    s in 88..111 -> 0.25f
                    else -> 0.75f
                }
            },
            vocalFn = { s ->
                when {
                    s in 88..111 -> 0.05f // Instrumental breathing room after Chorus 1!
                    else -> 0.82f
                }
            },
        )
        val outTrack = CrossmixTrackInput("out", durationSec * 1_000L, outAnalysis, null)
        val inTrack = track("in", analysis())

        val outroPlan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            inTrack,
            settings = CrossmixSettings(timing = CrossmixTiming.OUTRO, preset = CrossmixPreset.CLUB),
        ))
        assertFalse("OUTRO timing must not mark early DJ exit", outroPlan.isDjEarlyExit)
        assertTrue("OUTRO timing should mix near the end: ${outroPlan.outStartMs}", outroPlan.outStartMs >= 175_000L)

        val djPlan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            inTrack,
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW, preset = CrossmixPreset.CLUB),
        ))
        assertTrue("DJ Flow should pick the post-chorus breakdown (~88s), got ${djPlan.outStartMs} ms", djPlan.outStartMs in 70_000L..110_000L)
        assertTrue("DJ Flow should mark isDjEarlyExit", djPlan.isDjEarlyExit)
    }

    @Test
    fun djFlowAllowsTheSongToPlayAfterADeepIncomingCue() {
        val durationSec = 200
        val leadingSilenceMs = 5_000L
        val outAnalysis = structuredAnalysis(
            durationSec = durationSec,
            leadingSilenceMs = leadingSilenceMs,
            sectionSeconds = intArrayOf(0, 52, 96, 160),
            energyFn = { s ->
                when {
                    s in 12..51 -> 0.92f
                    s in 52..68 -> 0.28f
                    s in 69..95 -> 0.90f
                    s in 96..114 -> 0.30f
                    else -> 0.78f
                }
            },
            bassFn = { s -> if (s in 52..68 || s in 96..114) 0.20f else 0.80f },
            vocalFn = { s -> if (s in 52..68 || s in 96..114) 0.05f else 0.80f },
        )
        val outTrack = CrossmixTrackInput("out", durationSec * 1_000L, outAnalysis, null)
        val plan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            track("in", analysis()),
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW, preset = CrossmixPreset.CLUB),
            playedFromMs = 55_000L,
        ))
        assertTrue(
            "A track cued at 55s needs time to play before another mix: ${plan.outStartMs}",
            plan.outStartMs >= 93_000L,
        )
    }

    @Test
    fun djFlowAvoidsEdgesInBothSmartAndSmoothModes() {
        val durationSec = 210
        val flatAnalysis = structuredAnalysis(
            durationSec = durationSec,
            sectionSeconds = intArrayOf(0, 64, 128, 192),
            energyFn = { 0.72f },
            bassFn = { 0.65f },
            vocalFn = { 0.35f },
        )
        val outTrack = CrossmixTrackInput("out", durationSec * 1_000L, flatAnalysis, null)
        val inTrack = track("in", analysis())

        val smartPlan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            inTrack,
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW, preset = CrossmixPreset.CLUB),
            cleanAutoOnly = false,
        ))
        val smoothPlan = requireNotNull(CrossmixPlanner.plan(
            outTrack,
            inTrack,
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW),
            cleanAutoOnly = true,
        ))
        for (plan in listOf(smartPlan, smoothPlan)) {
            assertTrue(plan.isDjEarlyExit)
            assertTrue(plan.outStartMs >= 38_000L)
            assertTrue(plan.outStartMs + plan.mixDurationMs <= 178_000L)
            assertTrue(plan.inAudibleStartMs in 24_000L..85_000L)
        }
        assertEquals(CrossmixStyle.EqualPower, smoothPlan.style)
        assertEquals(1f, smoothPlan.inSpeed)
        assertEquals(1f, smoothPlan.outSpeed)
    }

    @Test
    fun djFlowChoosesAnInteriorLandingThatMatchesTheOutgoingEnergy() {
        val incoming = structuredAnalysis(
            durationSec = 120,
            sectionSeconds = intArrayOf(0, 24, 64, 84),
            energyFn = { if (it in 60..75) 0.65f else 0.23f },
            bassFn = { if (it in 60..75) 0.50f else 0.15f },
            vocalFn = { if (it in 60..75) 0.05f else 0.75f },
        )
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", analysis()),
            track("in", incoming),
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW, preserveIntros = true),
            cleanAutoOnly = true,
        ))
        assertTrue("Expected the compatible section around 1:04: ${plan.inAudibleStartMs}", plan.inAudibleStartMs in 58_000L..70_000L)
    }

    @Test
    fun djFlowCanFadeOnEnergyWhenBeatsAreUnreliable() {
        val beatless = analysis().copy(bpm = null, beatsMs = LongArray(0), barBeats = IntArray(0))
        val plan = requireNotNull(CrossmixPlanner.plan(
            track("out", beatless),
            track("in", beatless),
            settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW),
        ))
        assertEquals(CrossmixStyle.EqualPower, plan.style)
        assertFalse(plan.beatMatched)
        assertTrue(plan.inAudibleStartMs >= 24_000L)
    }

    @Test
    fun djFlowDeclinesWhenItsWindowHasPassedOrAudioIsUnavailable() {
        val settings = CrossmixSettings(timing = CrossmixTiming.DJ_FLOW)
        assertNull(CrossmixPlanner.plan(track("out", analysis()), track("in", analysis()), settings, minOutStartMs = 98_000L))
        assertNull(CrossmixPlanner.plan(track("out", analysis()), track("in"), settings))
        val partial = analysis().copy(analyzedMs = 27_000L, complete = false)
        assertNull(CrossmixPlanner.plan(track("out", analysis()), track("in", partial), settings))
    }

    private fun structuredAnalysis(
        durationSec: Int,
        periodMs: Long = 500L,
        leadingSilenceMs: Long = 0L,
        sectionSeconds: IntArray,
        energyFn: (Int) -> Float,
        bassFn: (Int) -> Float,
        vocalFn: (Int) -> Float,
    ): CrossmixTrackAnalysis {
        val durationMs = durationSec * 1_000L
        val beats = LongArray((durationMs / periodMs).toInt()) { it * periodMs }
        val bars = beats.indices.filter { it % 4 == 0 }.toIntArray()
        val sections = sectionSeconds.map { sec -> ((sec * 1_000L) / (4L * periodMs)).toInt() }.toIntArray()
        return CrossmixTrackAnalysis(
            analyzedMs = durationMs,
            complete = true,
            bpm = 60_000f / periodMs,
            bpmConfidence = 0.92f,
            beatsMs = beats,
            barBeats = bars,
            sectionBars = sections,
            key = "C major",
            keyConfidence = 0.9f,
            leadingSilenceEndMs = leadingSilenceMs,
            trailingSilenceStartMs = durationMs,
            energy = FloatArray(durationSec) { energyFn(it) },
            bass = FloatArray(durationSec) { bassFn(it) },
            brightness = FloatArray(durationSec) { 0.5f },
            vibe = Vibe(0.75f, 0.78f, 0.55f, 0.70f, false),
            vocal = FloatArray(durationSec) { vocalFn(it) },
        )
    }

    private fun track(id: String, analysis: CrossmixTrackAnalysis? = null) = CrossmixTrackInput(id, 120_000L, analysis, null)

    private fun analysis(periodMs: Long = 500L, leadingSilenceMs: Long = 0L, sectionTimeMs: Long = 0L): CrossmixTrackAnalysis {
        val beats = LongArray((120_000L / periodMs).toInt()) { it * periodMs }
        val bars = beats.indices.filter { it % 4 == 0 }.toIntArray()
        val sections = intArrayOf((sectionTimeMs / (4L * periodMs)).toInt())
        return CrossmixTrackAnalysis(
            analyzedMs = 120_000L, complete = true, bpm = 60_000f / periodMs, bpmConfidence = 0.9f,
            beatsMs = beats, barBeats = bars, sectionBars = sections, key = "C major", keyConfidence = 0.9f,
            leadingSilenceEndMs = leadingSilenceMs, trailingSilenceStartMs = 120_000L,
            energy = FloatArray(120) { if (it >= sectionTimeMs / 1_000L) 0.65f else 0.35f },
            bass = FloatArray(120) { 0.5f }, brightness = FloatArray(120) { 0.5f },
            vibe = Vibe(0.65f, 0.65f, 0.5f, 0.5f, false),
        )
    }
}
