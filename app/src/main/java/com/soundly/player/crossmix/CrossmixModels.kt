package com.soundly.player.crossmix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class CrossmixMode {
    OFF,
    AUTO,
    MANUAL,
    CROSSMIX
}

enum class CrossmixLength(val scale: Double) {
    SHORT(0.7),
    MEDIUM(1.0),
    LONG(1.45)
}

enum class CrossmixTiming {
    /** Classic handoff near the natural outro of each track. */
    OUTRO,
    /** Selects a compatible exit and entry within the body of each track. */
    DJ_FLOW,
}

enum class CrossmixTempoMatch(val maxSpeedUp: Float) {
    OFF(0f),
    GENTLE(0.035f),
    FULL(0.065f),
    BRIDGE(0.12f),
}

enum class CrossmixPreset {
    PURIST,
    CLUB,
    FESTIVAL,
    CHILL,
    CUSTOM,
}

enum class CrossmixCurve {
    EQUAL_POWER,
    S_CURVE,
    LINEAR,
    DJ_CUT;

    fun evaluate(tRaw: Float): Pair<Float, Float> {
        val t = tRaw.coerceIn(0f, 1f)
        return when (this) {
            EQUAL_POWER -> fadeOut(t) to fadeIn(t)
            S_CURVE -> (1f - smooth(t)) to smooth(t)
            LINEAR -> (1f - t) to t
            DJ_CUT -> {
                val outG = if (t < 0.65f) 1f - 0.12f * (t / 0.65f) else fadeOut((t - 0.65f) / 0.35f) * 0.88f
                val inG = if (t < 0.35f) fadeIn(t / 0.35f) * 0.92f else 0.92f + 0.08f * ((t - 0.35f) / 0.65f)
                outG.coerceIn(0f, 1f) to inG.coerceIn(0f, 1f)
            }
        }
    }
}

enum class VocalProtectionMode {
    OFF,
    MID_SIDE_POCKET,
    NEURAL_STEM,
}

enum class StyleTag {
    BEAT_SYNC,
    EQ_MIX,
    VOCAL_SAFE,
    FX,
    TURNTABLE,
    SPATIAL,
    ENERGY_UP,
    ENERGY_DOWN,
    LOOP,
}

enum class TransportEffect(val label: String) {
    OFF("Volume"),
    ECHO("Echo"),
    REWIND("Rewind"),
    TAPE_STOP("Tape stop"),
    FAR_AWAY("Fade to far"),
    REVERB("Reverb"),
    FILTER("Filter")
}

data class CrossmixSettings(
    val style: CrossmixStyle? = null,
    val length: CrossmixLength = CrossmixLength.MEDIUM,
    val timing: CrossmixTiming = CrossmixTiming.OUTRO,
    val tempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.GENTLE,
    val alwaysMix: Boolean = false,
    val stunts: Boolean = true,
    val disableForGapless: Boolean = false,
    val preserveIntros: Boolean = true,
    val protectVocals: Boolean = true,
    val neuralBeatAnalysis: Boolean = false,
    val vocalMode: VocalProtectionMode = VocalProtectionMode.MID_SIDE_POCKET,
    val loudnessMatch: Boolean = true,
    val harmonicPriority: Boolean = true,
    val antiRepeat: Boolean = true,
    val pitchLock: Boolean = true,
    val preset: CrossmixPreset = CrossmixPreset.CLUB,
    val enabledStyles: Set<String> = emptySet(),
    val favoriteStyles: Set<String> = emptySet(),
) {
    val effectiveVocalProtection: Boolean
        get() = protectVocals && vocalMode != VocalProtectionMode.OFF

    fun isStyleAllowed(candidate: CrossmixStyle): Boolean =
        enabledStyles.isEmpty() || candidate.name in enabledStyles

    fun isStyleFavorite(candidate: CrossmixStyle): Boolean =
        candidate.name in favoriteStyles

    companion object {
        val Default = CrossmixSettings()
    }
}

class FxParams {
    var gain = 1f
    var lowCutHz = 0f
    var highCutHz = OpenHz
    var resonance = 0.707f
    var lowBand = 1f
    var midBand = 1f
    var highBand = 1f
    var bassCut = 0f
    var vocalPocket = 0f
    var vocalSolo = 0f
    var echoSend = 0f
    var echoBeats = 0.75f
    var echoFeedback = 0.45f
    var echoTone = 0.6f
    var echoPingPong = false
    var spiralMix = 0f
    var reverbSend = 0f
    var reverbSize = 0.84f
    var reverbFreeze = 0f
    var gateDepth = 0f
    var gateDivision = 4f
    var gateDuty = 0.5f
    var flangerMix = 0f
    var flangerRateHz = 0.3f
    var crush = 0f
    var lofiWarmth = 0f
    var pan = 0f
    var width = 1f
    var orbit = 0f
    var orbitBeats = 8f
    var noiseLevel = 0f
    var noiseHz = 1_000f
    var deck = Deck.Live
    var deckAmount = 0f
    var deckMark = 0f

    fun reset() {
        gain = 1f; lowCutHz = 0f; highCutHz = OpenHz; resonance = 0.707f
        lowBand = 1f; midBand = 1f; highBand = 1f; bassCut = 0f
        vocalPocket = 0f; vocalSolo = 0f
        echoSend = 0f; echoBeats = 0.75f; echoFeedback = 0.45f; echoTone = 0.6f; echoPingPong = false
        spiralMix = 0f
        reverbSend = 0f; reverbSize = 0.84f; reverbFreeze = 0f
        gateDepth = 0f; gateDivision = 4f; gateDuty = 0.5f
        flangerMix = 0f; flangerRateHz = 0.3f; crush = 0f; lofiWarmth = 0f
        pan = 0f; width = 1f; orbit = 0f; orbitBeats = 8f
        noiseLevel = 0f; noiseHz = 1_000f
        deck = Deck.Live; deckAmount = 0f; deckMark = 0f
    }

    enum class Deck { Live, Loop, SpinBack, TapeStop }

    companion object {
        const val OpenHz = 20_000f
    }
}

enum class CrossmixRole { Outgoing, Incoming }

enum class StyleUse { Everyday, Lift, Fall, Flavour }

enum class CrossmixStyle(
    val label: String,
    val needsBeatMatch: Boolean,
    val entersAtEnd: Boolean,
    val lengths: IntArray,
    val tailBeats: Int = 0,
    val use: StyleUse = StyleUse.Flavour,
    val tags: Set<StyleTag> = emptySet(),
) {
    SilkBlend("Silk blend", false, false, intArrayOf(8, 16), use = StyleUse.Everyday, tags = setOf(StyleTag.EQ_MIX)),
    BassSwap("Bass swap", true, false, intArrayOf(8, 16, 32), use = StyleUse.Everyday, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.EQ_MIX)),
    ClubIsolator("Club isolator", true, false, intArrayOf(16, 32), use = StyleUse.Everyday, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.EQ_MIX)),
    VocalBridge("Vocal bridge", false, false, intArrayOf(8, 16), tailBeats = 10, use = StyleUse.Everyday, tags = setOf(StyleTag.VOCAL_SAFE, StyleTag.FX)),
    OutroLoopExtend("Loop extend", true, false, intArrayOf(8, 16), tailBeats = 4, use = StyleUse.Everyday, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.LOOP)),
    FilterSweep("Filter sweep", false, false, intArrayOf(8, 16), use = StyleUse.Everyday, tags = setOf(StyleTag.EQ_MIX)),
    HighPassLift("High-pass lift", false, true, intArrayOf(8, 16), use = StyleUse.Lift, tags = setOf(StyleTag.ENERGY_UP, StyleTag.EQ_MIX)),
    TempoGlide("Tempo glide", false, false, intArrayOf(16, 24), tailBeats = 4, use = StyleUse.Lift, tags = setOf(StyleTag.ENERGY_UP, StyleTag.EQ_MIX, StyleTag.FX)),
    EchoOut("Echo out", false, true, intArrayOf(4, 8), tailBeats = 12, use = StyleUse.Everyday, tags = setOf(StyleTag.FX, StyleTag.VOCAL_SAFE)),
    DubThrow("Dub throw", false, true, intArrayOf(8), tailBeats = 16, use = StyleUse.Flavour, tags = setOf(StyleTag.FX, StyleTag.SPATIAL)),
    ReverbWash("Reverb wash", false, false, intArrayOf(16, 24), tailBeats = 16, use = StyleUse.Flavour, tags = setOf(StyleTag.SPATIAL, StyleTag.VOCAL_SAFE)),
    SpiralWash("Spiral wash", false, false, intArrayOf(16, 24), tailBeats = 12, use = StyleUse.Flavour, tags = setOf(StyleTag.FX, StyleTag.SPATIAL)),
    Backspin("Backspin", false, true, intArrayOf(4, 8), use = StyleUse.Lift, tags = setOf(StyleTag.TURNTABLE, StyleTag.ENERGY_UP)),
    RewindWash("Rewind wash", false, true, intArrayOf(8), tailBeats = 12, use = StyleUse.Flavour, tags = setOf(StyleTag.TURNTABLE, StyleTag.SPATIAL)),
    TapeStop("Tape stop", false, true, intArrayOf(4, 8), use = StyleUse.Fall, tags = setOf(StyleTag.TURNTABLE, StyleTag.ENERGY_DOWN)),
    VinylBrakeEcho("Vinyl brake", false, true, intArrayOf(4, 8), tailBeats = 12, use = StyleUse.Fall, tags = setOf(StyleTag.TURNTABLE, StyleTag.FX, StyleTag.ENERGY_DOWN)),
    PowerDown("Power down", false, true, intArrayOf(8), tailBeats = 8, use = StyleUse.Fall, tags = setOf(StyleTag.TURNTABLE, StyleTag.ENERGY_DOWN)),
    LoopRoll("Loop roll", false, true, intArrayOf(8, 16), use = StyleUse.Lift, tags = setOf(StyleTag.LOOP, StyleTag.ENERGY_UP)),
    StutterGate("Stutter gate", true, false, intArrayOf(16, 32), use = StyleUse.Flavour, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.FX)),
    RiserBuild("Riser build", false, true, intArrayOf(16, 32), tailBeats = 4, use = StyleUse.Lift, tags = setOf(StyleTag.ENERGY_UP, StyleTag.FX)),
    Downlifter("Downlifter", false, false, intArrayOf(8, 16), tailBeats = 8, use = StyleUse.Fall, tags = setOf(StyleTag.ENERGY_DOWN, StyleTag.FX)),
    PhaserGlide("Phaser glide", false, false, intArrayOf(16, 32), use = StyleUse.Flavour, tags = setOf(StyleTag.FX, StyleTag.SPATIAL)),
    LofiMelt("Lo-fi melt", false, false, intArrayOf(16, 24), use = StyleUse.Flavour, tags = setOf(StyleTag.FX)),
    SpatialOrbit("Spatial orbit", false, false, intArrayOf(16, 32), tailBeats = 8, use = StyleUse.Flavour, tags = setOf(StyleTag.SPATIAL)),
    DopplerPass("Doppler pass", false, false, intArrayOf(8, 16), use = StyleUse.Flavour, tags = setOf(StyleTag.SPATIAL)),
    VocalHandoff("Vocal hand-off", false, true, intArrayOf(4, 8), tailBeats = 8, use = StyleUse.Everyday, tags = setOf(StyleTag.VOCAL_SAFE, StyleTag.SPATIAL)),
    DropCut("Drop cut", true, true, intArrayOf(8, 16), use = StyleUse.Everyday, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.ENERGY_UP)),
    GateFade("Gate fade", true, false, intArrayOf(16, 32), use = StyleUse.Flavour, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.FX)),
    HarmonicGlide("Harmonic glide", true, false, intArrayOf(16, 32), use = StyleUse.Everyday, tags = setOf(StyleTag.BEAT_SYNC, StyleTag.EQ_MIX)),
    BreakdownBridge("Breakdown bridge", false, false, intArrayOf(16, 24), tailBeats = 4, use = StyleUse.Flavour, tags = setOf(StyleTag.EQ_MIX, StyleTag.SPATIAL)),
    ThunderDrop("Thunder drop", false, true, intArrayOf(8, 16), tailBeats = 12, use = StyleUse.Lift, tags = setOf(StyleTag.ENERGY_UP, StyleTag.FX)),
    FarAway("Fade to far", false, false, intArrayOf(8, 16), tailBeats = 8, use = StyleUse.Everyday, tags = setOf(StyleTag.VOCAL_SAFE, StyleTag.SPATIAL)),
    Dampen("Dampen", false, false, intArrayOf(8, 16), tailBeats = 6, use = StyleUse.Everyday, tags = setOf(StyleTag.VOCAL_SAFE, StyleTag.EQ_MIX)),
    EqualPower("Crossfade", false, false, intArrayOf(8, 16, 24));

    fun swapAt(length: Int): Int = if (entersAtEnd) length else length - min(8, length / 2)

    val blendsBoth: Boolean get() = !entersAtEnd && this != FarAway && this != Dampen

    fun evaluate(role: CrossmixRole, beat: Float, length: Float, swap: Float, variation: Int, out: FxParams) {
        out.reset()
        val p = (beat / length).coerceIn(0f, 1f)
        val swapShare = (swap / length).coerceIn(0.1f, 1f)
        val outgoing = role == CrossmixRole.Outgoing
        when (this) {
            EqualPower -> out.gain = if (outgoing) fadeOut(p) else fadeIn(p)

            SilkBlend -> if (outgoing) {
                out.gain = if (beat <= swap) 1f else fadeOut(ramp(beat, swap, length))
                out.highCutHz = sweepDown(ramp(beat, swap, length).pow(0.8f), OpenHz, 1_600f)
            } else {
                out.gain = fadeIn(ramp(beat, 0f, swap))
                out.lowCutHz = entryHighPass(p, 900f, 0.8f * swapShare)
            }

            BassSwap -> if (outgoing) {
                out.gain = if (beat <= swap) 1f else fadeOut(ramp(beat, swap, length))
                out.lowBand = 1f - smooth(ramp(beat, swap - 0.5f, swap + 0.15f))
                out.highCutHz = sweepDown(ramp(p, 0.3f, 1f), OpenHz, 2_200f)
            } else {
                out.gain = fadeIn(ramp(beat, 0f, swap))
                out.lowBand = smooth(ramp(beat, swap - 0.15f, swap + 0.5f))
                out.lowCutHz = entryHighPass(p, 520f, 0.9f * swapShare)
            }

            ClubIsolator -> if (outgoing) {
                // Pioneer DJM / Xone 3-band isolator handoff: highs ease, mids glide, crisp LR4 bass kill at swap
                out.lowBand = 1f - smooth(ramp(beat, swap - 0.35f, swap + 0.1f))
                out.midBand = 1f - 0.55f * smooth(ramp(p, 0.25f, 0.85f))
                out.highBand = 1f - 0.7f * smooth(ramp(p, 0.45f, 1f))
                out.gain = if (beat <= swap) 1f else fadeOut(ramp(beat, swap, length))
            } else {
                // Highs tease in first, mids arrive smoothly, full bass punches in cleanly on swap downbeat
                out.highBand = 0.25f + 0.75f * smooth(ramp(p, 0f, 0.45f))
                out.midBand = 0.15f + 0.85f * smooth(ramp(p, 0.15f, swapShare))
                out.lowBand = smooth(ramp(beat, swap - 0.1f, swap + 0.35f))
                out.gain = fadeIn(ramp(beat, 0f, swap * 0.75f))
            }

            VocalBridge -> if (outgoing) {
                // Isolate outgoing lead vocals and float them in stereo hall + subtle echo over incoming beat
                val soloCurve = smooth(ramp(p, 0.1f, 0.55f))
                out.vocalSolo = 0.88f * soloCurve
                out.lowCutHz = sweepUp(soloCurve, 20f, 340f)
                out.reverbSend = 0.48f * smooth(ramp(p, 0.2f, 0.85f)) * cutAt(beat, length + 0.5f)
                out.reverbSize = 0.88f
                out.echoBeats = 0.5f
                out.echoPingPong = true
                out.echoSend = 0.42f * ramp(beat, swap, length - 0.2f) * cutAt(beat, length + 0.1f)
                out.echoFeedback = 0.46f
                out.echoTone = 0.55f
                out.gain = fadeOut(ramp(beat, swap * 0.8f, length))
            } else {
                // Incoming instrumental grooves underneath with center vocal pocket open until outgoing fades
                out.gain = fadeIn(ramp(beat, 0f, swap * 0.85f))
                out.vocalPocket = 0.85f * (1f - smooth(ramp(beat, swap * 0.85f, length)))
                out.lowCutHz = entryHighPass(p, 420f, 0.65f * swapShare)
            }

            OutroLoopExtend -> if (outgoing) {
                // Lock outgoing into a clean 4-beat groove loop during the final half, sweeping HPF out cleanly
                val loopStartBeat = max(0f, swap - 2f)
                if (beat >= loopStartBeat) {
                    val elapsed = beat - loopStartBeat
                    val step = if (elapsed >= 4f && length >= 12f) 1 else 0
                    out.deck = FxParams.Deck.Loop
                    out.deckAmount = if (step == 0) 4f else 2f
                    out.deckMark = loopStartBeat + if (step == 0) 0f else 4f
                }
                out.lowCutHz = sweepUp(ramp(beat, loopStartBeat, length), 20f, 1_150f)
                out.echoBeats = 0.75f
                out.echoSend = 0.35f * ramp(beat, swap, length) * cutAt(beat, length + 0.1f)
                out.echoFeedback = 0.44f
                out.gain = if (beat <= swap) 1f else fadeOut(ramp(beat, swap, length))
            } else {
                out.gain = fadeIn(ramp(beat, 0f, swap))
                out.lowCutHz = entryHighPass(p, 580f, 0.85f * swapShare)
            }

            TempoGlide -> if (outgoing) {
                // Smooth filtered bridge built to mask gradual BPM ramping across wider tempo deltas
                val dip = sin(PI.toFloat() * p)
                out.highCutHz = sweepDown(smooth(ramp(p, 0.05f, 0.85f)), OpenHz, 520f)
                out.lowCutHz = sweepUp(ramp(p, 0.25f, 1f), 20f, 480f)
                out.resonance = 0.75f + 0.42f * dip
                out.reverbSend = 0.42f * dip * cutAt(beat, length + 0.2f)
                out.noiseLevel = 0.14f * ramp(p, 0.35f, 0.92f).pow(1.4f) * cutAt(beat, length)
                out.noiseHz = sweepUp(ramp(p, 0.35f, 1f), 450f, 6_500f)
                out.gain = fadeOut(ramp(p, 0.35f, 1f))
            } else {
                out.highCutHz = sweepUp(smooth(ramp(p, 0.35f, 1f)), 650f, OpenHz)
                out.lowCutHz = entryHighPass(p, 950f, 0.72f)
                out.resonance = 0.75f + 0.28f * (1f - ramp(p, 0.5f, 1f))
                out.gain = fadeIn(ramp(p, 0.2f, 0.75f))
            }

            FilterSweep -> if (outgoing) {
                out.highCutHz = sweepDown(p.pow(0.6f), OpenHz, 300f)
                out.resonance = 0.707f + 0.15f * sin(PI.toFloat() * p)
                out.gain = fadeOut(ramp(p, 0.6f, 1f))
            } else {
                out.lowCutHz = entryHighPass(p, 1_200f, 0.6f)
                out.gain = fadeIn(ramp(p, 0f, 0.5f))
            }

            HighPassLift -> if (outgoing) {
                out.lowCutHz = sweepUp(ramp(p, 0f, 1f).pow(1.4f), 20f, 1_900f)
                out.resonance = 0.9f
                out.reverbSend = 0.25f * p
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.25f)
            }

            EchoOut -> if (outgoing) {
                out.echoBeats = 1f
                out.echoSend = ramp(beat, length - 1f, length - 0.05f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.echoFeedback = 0.45f
                out.echoTone = 0.55f
                out.highCutHz = sweepDown(ramp(beat, length - 1f, length), OpenHz, 9_000f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.5f)
                out.lowCutHz = sweepDown(ramp(beat, length, length + 2f), 420f, 0f)
            }

            DubThrow -> if (outgoing) {
                out.echoBeats = 0.5f
                out.echoPingPong = true
                out.echoSend = ramp(beat, length - 6f, length - 1f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.echoFeedback = 0.72f
                out.echoTone = 0.25f
                out.lofiWarmth = 0.35f * ramp(beat, length - 6f, length)
                out.reverbSend = 0.18f * ramp(beat, length - 4f, length)
                out.highCutHz = sweepDown(ramp(beat, length - 4f, length), OpenHz, 1_800f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 1f)
                out.highCutHz = sweepUp(ramp(beat, length, length + 4f), 900f, OpenHz)
            }

            ReverbWash -> if (outgoing) {
                out.reverbSend = 0.95f * smooth(p)
                out.reverbSize = 0.9f
                out.reverbFreeze = ramp(p, 0.8f, 1f) * 0.6f
                out.highCutHz = sweepDown(ramp(p, 0.3f, 1f), OpenHz, 2_200f)
                out.gain = fadeOut(ramp(p, 0.15f, 0.9f))
                out.reverbSend *= cutAt(beat, length + 0.01f).coerceAtLeast(0f)
            } else {
                out.gain = fadeIn(ramp(p, 0.35f, 1f))
                out.highCutHz = sweepUp(ramp(p, 0.35f, 1f), 1_200f, OpenHz)
                out.reverbSend = 0.3f * (1f - ramp(p, 0.6f, 1f))
            }

            SpiralWash -> if (outgoing) {
                out.spiralMix = 0.85f * smooth(ramp(p, 0.15f, 0.9f))
                out.echoBeats = 0.375f
                out.echoPingPong = true
                out.echoSend = 0.68f * smooth(ramp(p, 0.2f, 0.95f)) * cutAt(beat, length + 0.1f)
                out.echoFeedback = 0.66f
                out.echoTone = 0.72f
                out.reverbSend = 0.55f * smooth(ramp(p, 0.25f, 1f)) * cutAt(beat, length + 0.1f)
                out.reverbSize = 0.92f
                out.lowCutHz = sweepUp(ramp(p, 0.25f, 1f), 20f, 900f)
                out.width = 1f + 0.45f * p
                out.gain = fadeOut(ramp(p, 0.3f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0.25f, 0.95f))
                out.highCutHz = sweepUp(ramp(p, 0.25f, 0.95f), 1_400f, OpenHz)
                out.lowCutHz = entryHighPass(p, 520f, 0.55f)
            }

            Backspin -> if (outgoing) {
                val spinBeats = if (variation % 2 == 0) 2f else 1.5f
                val t = ramp(beat, length - spinBeats, length)
                if (t > 0f) { out.deck = FxParams.Deck.SpinBack; out.deckAmount = t }
                out.highCutHz = sweepDown(t, OpenHz, 2_400f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.12f)
            }

            RewindWash -> if (outgoing) {
                val t = ramp(beat, length - 2f, length)
                if (t > 0f) { out.deck = FxParams.Deck.SpinBack; out.deckAmount = t }
                out.reverbSend = 0.75f * ramp(beat, length - 3f, length - 1f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.reverbSize = 0.92f
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.25f)
                out.highCutHz = sweepUp(ramp(beat, length, length + 4f), 700f, OpenHz)
            }

            TapeStop -> if (outgoing) {
                val stopBeats = if (variation % 2 == 0) 2f else 3f
                val t = ramp(beat, length - stopBeats, length)
                if (t > 0f) { out.deck = FxParams.Deck.TapeStop; out.deckAmount = t }
                out.highCutHz = sweepDown(t, OpenHz, 1_600f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.12f)
            }

            VinylBrakeEcho -> if (outgoing) {
                val stopBeats = 2.5f
                val t = ramp(beat, length - stopBeats, length)
                if (t > 0f) { out.deck = FxParams.Deck.TapeStop; out.deckAmount = t }
                out.lofiWarmth = 0.45f * t
                out.echoBeats = 0.5f
                out.echoPingPong = true
                out.echoSend = 0.78f * ramp(beat, length - 3f, length - 1.2f) * cutAt(beat, length - 0.15f).coerceAtLeast(0f)
                out.echoFeedback = 0.58f
                out.echoTone = 0.45f
                out.highCutHz = sweepDown(t, OpenHz, 1_400f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.08f)
                out.lowBand = 1f + 0.15f * (1f - ramp(beat, length, length + 1.5f))
            }

            PowerDown -> if (outgoing) {
                val t = ramp(beat, length - 4f, length)
                if (t > 0f) { out.deck = FxParams.Deck.TapeStop; out.deckAmount = t }
                out.highCutHz = sweepDown(t, OpenHz, 900f)
                out.reverbSend = 0.5f * t * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 2f)
                out.lowCutHz = sweepDown(ramp(beat, length, length + 4f), 650f, 0f)
            }

            LoopRoll -> if (outgoing) {
                val rollStart = length - 4f
                if (beat >= rollStart) {
                    val step = (beat - rollStart).toInt().coerceIn(0, 3)
                    out.deck = FxParams.Deck.Loop
                    out.deckAmount = 1f / (1 shl step)
                    out.deckMark = rollStart + step
                }
                out.lowCutHz = sweepUp(ramp(beat, rollStart - 4f, length), 20f, 1_300f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.06f)
            }

            StutterGate -> if (outgoing) {
                out.gateDivision = if (variation % 2 == 0) 4f else 2f
                out.gateDepth = 0.9f * smooth(ramp(p, 0.1f, 0.8f))
                out.gateDuty = 0.55f - 0.3f * p
                out.echoSend = 0.18f * ramp(p, 0.5f, 1f)
                out.echoBeats = 0.25f
                out.gain = fadeOut(ramp(p, 0.75f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0.35f, 0.85f))
            }

            RiserBuild -> if (outgoing) {
                out.noiseLevel = 0.3f * ramp(p, 0.2f, 1f).pow(1.6f) * cutAt(beat, length)
                out.noiseHz = sweepUp(ramp(p, 0.2f, 1f), 350f, 9_000f)
                out.lowCutHz = sweepUp(ramp(p, 0.3f, 1f), 20f, 850f)
                out.reverbSend = 0.35f * ramp(p, 0.4f, 1f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.03f)
                out.lowBand = 1f + 0.18f * (1f - ramp(beat, length, length + 1f))
            }

            Downlifter -> if (outgoing) {
                out.noiseLevel = 0.22f * (1f - ramp(p, 0.05f, 0.6f)) * ramp(p, 0f, 0.05f)
                out.noiseHz = sweepDown(ramp(p, 0f, 0.6f), 7_000f, 280f)
                out.highCutHz = sweepDown(ramp(p, 0f, 0.8f), OpenHz, 600f)
                out.reverbSend = 0.45f * ramp(p, 0.1f, 0.7f)
                out.gain = fadeOut(ramp(p, 0.2f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0.3f, 1f))
                out.highCutHz = sweepUp(ramp(p, 0.3f, 1f), 1_800f, OpenHz)
            }

            PhaserGlide -> if (outgoing) {
                out.flangerMix = 0.65f * smooth(ramp(p, 0f, 0.6f))
                out.flangerRateHz = 0.2f + 0.3f * p
                out.gain = fadeOut(ramp(p, 0.2f, 1f))
            } else {
                out.flangerMix = 0.5f * (1f - ramp(p, 0.4f, 1f))
                out.flangerRateHz = 0.35f
                out.gain = fadeIn(ramp(p, 0f, 0.8f))
            }

            LofiMelt -> if (outgoing) {
                out.crush = 0.85f * smooth(ramp(p, 0f, 0.8f))
                out.lofiWarmth = 0.65f * smooth(ramp(p, 0f, 0.8f))
                out.highCutHz = sweepDown(ramp(p, 0f, 1f), OpenHz, 2_800f)
                out.width = 1f - 0.6f * p
                out.gain = fadeOut(ramp(p, 0.25f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0.1f, 0.9f))
                out.highCutHz = sweepUp(ramp(p, 0.1f, 1f), 2_800f, OpenHz)
                out.crush = 0.35f * (1f - ramp(p, 0.2f, 0.7f))
                out.lofiWarmth = 0.3f * (1f - ramp(p, 0.2f, 0.7f))
            }

            SpatialOrbit -> if (outgoing) {
                out.orbit = smooth(ramp(p, 0f, 0.8f))
                out.orbitBeats = if (variation % 2 == 0) 8f else 16f
                out.width = 1f + 0.6f * p
                out.reverbSend = 0.55f * ramp(p, 0.2f, 1f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.gain = fadeOut(ramp(p, 0.3f, 1f))
            } else {
                out.pan = -0.75f * (1f - smooth(ramp(p, 0.2f, 1f)))
                out.width = 0.3f + 0.7f * ramp(p, 0.3f, 1f)
                out.gain = fadeIn(ramp(p, 0.15f, 0.9f))
            }

            DopplerPass -> if (outgoing) {
                out.pan = 0.85f * smooth(p)
                out.highCutHz = sweepDown(ramp(p, 0.3f, 1f), OpenHz, 1_500f)
                out.gain = fadeOut(ramp(p, 0.2f, 1f))
            } else {
                out.pan = -0.85f * (1f - smooth(p))
                out.highCutHz = sweepUp(ramp(p, 0f, 0.7f), 1_500f, OpenHz)
                out.gain = fadeIn(ramp(p, 0f, 0.8f))
            }

            VocalHandoff -> if (outgoing) {
                out.vocalSolo = 0.5f * ramp(beat, length - 2f, length)
                out.reverbSend = 0.7f * ramp(beat, length - 1f, length) * cutAt(beat, length + 1f).coerceAtLeast(0f)
                out.reverbSize = 0.88f
                out.gain = cutAt(beat, length + 0.5f)
                out.highCutHz = sweepDown(ramp(beat, length - 1f, length + 0.5f), OpenHz, 3_000f)
            } else {
                out.gain = entry(beat, length, 1f)
                out.lowCutHz = sweepDown(ramp(beat, length, length + 2f), 300f, 0f)
            }

            DropCut -> if (outgoing) {
                out.lowCutHz = sweepUp(ramp(beat, length - 2f, length), 20f, 650f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.03f)
            }

            GateFade -> if (outgoing) {
                out.gateDivision = 2f
                out.gateDepth = smooth(ramp(p, 0f, 0.4f))
                out.gateDuty = 0.9f - 0.75f * p
                out.gain = fadeOut(ramp(p, 0.6f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0f, 0.6f))
            }

            HarmonicGlide -> if (outgoing) {
                out.midBand = 1f - 0.4f * ramp(p, 0.3f, 0.7f)
                out.highCutHz = sweepDown(ramp(p, 0.4f, 1f), OpenHz, 8_000f)
                out.gain = if (beat <= swap) 1f else fadeOut(ramp(beat, swap, length))
            } else {
                out.midBand = 0.5f + 0.5f * ramp(p, 0.3f, 0.7f)
                out.gain = fadeIn(ramp(beat, 0f, swap))
                out.lowCutHz = entryHighPass(p, 320f, 0.8f * swapShare)
            }

            BreakdownBridge -> if (outgoing) {
                out.highCutHz = sweepDown(ramp(p, 0f, 0.35f), OpenHz, 480f)
                out.resonance = 0.85f
                out.reverbSend = 0.3f * ramp(p, 0.2f, 0.7f)
                out.gain = fadeOut(ramp(p, 0.4f, 0.85f))
            } else {
                out.highCutHz = sweepUp(ramp(p, 0.6f, 1f), 480f, OpenHz)
                out.resonance = 0.85f - 0.15f * ramp(p, 0.6f, 1f)
                out.gain = fadeIn(ramp(p, 0.15f, 0.55f))
            }

            FarAway -> if (outgoing) {
                out.recede(smooth(ramp(p, 0f, 0.8f)), if (variation % 2 == 0) -1f else 1f)
                out.gain *= fadeOut(ramp(p, 0.55f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0f, 0.3f))
                out.lowCutHz = entryHighPass(p, 700f, 0.5f)
            }

            Dampen -> if (outgoing) {
                out.recede(0.85f * smooth(ramp(p, 0f, 0.35f)), 0f, room = 0.6f)
                out.gain *= fadeOut(ramp(p, 0.4f, 1f))
            } else {
                out.gain = fadeIn(ramp(p, 0f, 0.3f))
                out.lowCutHz = entryHighPass(p, 500f, 0.4f)
            }

            ThunderDrop -> if (outgoing) {
                out.lowBand = 1f - ramp(beat, length - 2f, length - 1f)
                out.echoBeats = 0.75f
                out.echoSend = 0.7f * ramp(beat, length - 2f, length - 0.5f) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.echoFeedback = 0.55f
                out.reverbSend = 0.45f * ramp(beat, length - 2f, length) * cutAt(beat, length + 0.01f).coerceAtLeast(0f)
                out.gain = cutAt(beat, length)
            } else {
                out.gain = entry(beat, length, 0.03f)
                out.lowBand = 1f + 0.25f * (1f - ramp(beat, length, length + 1f))
            }
        }
        // Only apply automatic bass-cut handoff on DJ styles — NEVER on pure volume EqualPower (Auto mode)!
        if (!entersAtEnd && this != EqualPower && this != ClubIsolator && this != BassSwap) {
            val handed = ramp(beat, swap - 0.5f, swap)
            out.bassCut = if (outgoing) handed else 1f - handed
        }
        if (outgoing) {
            val feed = cutAt(beat, length + 1f)
            out.echoSend *= feed
            out.reverbSend *= feed
            out.noiseLevel *= feed
        } else if (beat < 0f) {
            out.gain = 0f
            out.echoSend = 0f
            out.reverbSend = 0f
            out.noiseLevel = 0f
        }
    }

    /**
     * Studio-grade Mid-Side vocal clash protection: carves the center vocal pocket (240 Hz - 4.4 kHz)
     * instead of muffling the entire outgoing track's stereo instruments and cymbals.
     */
    fun yieldVocals(role: CrossmixRole, beat: Float, length: Float, swap: Float, amount: Float, out: FxParams) {
        val a = amount.coerceIn(0f, 1f)
        if (a <= 0f) return
        val p = (beat / length).coerceIn(0f, 1f)
        if (role == CrossmixRole.Outgoing) {
            val pocket = a * smooth(ramp(p, 0.08f, 0.55f))
            out.vocalPocket = max(out.vocalPocket, pocket * 0.92f)
            // Keep stereo highs crisp; apply only a gentle presence soften on high-intensity overlaps.
            out.highCutHz = minOf(out.highCutHz, sweepDown(a * 0.45f * smooth(ramp(p, 0.2f, 0.75f)), OpenHz, 4_800f))
            out.gain *= 1f - 0.16f * a * smooth(ramp(p, 0.15f, 0.65f))
            out.gain *= 1f - 0.65f * a * smooth(ramp(beat, swap, swap + (length - swap) * 0.55f))
        } else if (beat >= 0f) {
            val openBy = (swap / length).coerceIn(0.1f, 1f)
            val preSwap = 1f - smooth(ramp(p, openBy * 0.35f, openBy))
            out.vocalPocket = max(out.vocalPocket, a * 0.65f * preSwap)
            val top = 420f + 900f * a
            out.lowCutHz = max(out.lowCutHz, sweepDown(ramp(p, openBy * (0.25f + 0.35f * a), openBy), top, 0f))
        }
    }

    companion object {
        fun fromSetting(raw: String): CrossmixStyle? = entries.firstOrNull { it != EqualPower && it.name == raw }

        val djEntries: List<CrossmixStyle> = entries.filter { it != EqualPower }
    }
}

private const val RewindMaxMs = 2_500f
private const val TapeStopMaxMs = 3_000f

fun TransportEffect.evaluate(role: CrossmixRole, p: Float, lengthMs: Float, out: FxParams) {
    out.reset()
    val t = p.coerceIn(0f, 1f)
    val leaving = role == CrossmixRole.Outgoing
    when (this) {
        TransportEffect.OFF -> out.gain = if (leaving) 1f - smooth(t) else smooth(t)

        TransportEffect.ECHO -> if (leaving) {
            out.gain = 1f - smooth(ramp(t, 0.05f, 0.7f))
            out.echoBeats = 0.75f
            out.echoSend = 0.85f * smooth(ramp(t, 0f, 0.4f))
            out.echoFeedback = 0.55f + 0.2f * ramp(t, 0.3f, 0.75f)
            out.echoTone = 0.55f - 0.25f * ramp(t, 0.5f, 1f)
            out.highCutHz = sweepDown(ramp(t, 0.45f, 1f), FxParams.OpenHz, 4_500f)
        } else {
            out.gain = smooth(ramp(t, 0f, 0.75f))
            out.echoBeats = 0.5f
            out.echoSend = 0.6f * smooth(ramp(t, 0f, 0.15f)) * (1f - smooth(ramp(t, 0.15f, 0.85f)))
            out.echoFeedback = 0.45f
            out.echoTone = 0.5f
            out.lowCutHz = sweepDown(ramp(t, 0f, 0.6f), 300f, 0f)
        }

        TransportEffect.REWIND -> if (leaving) {
            val spinStart = 1f - min(RewindMaxMs / lengthMs, 0.6f)
            val spin = ramp(t, spinStart, 1f)
            if (spin > 0f) { out.deck = FxParams.Deck.SpinBack; out.deckAmount = spin }
            out.highCutHz = sweepDown(spin, FxParams.OpenHz, 2_400f)
            out.reverbSend = 0.35f * spin
            out.gain = (1f - 0.25f * smooth(ramp(t, 0f, spinStart))) * (1f - smooth(ramp(spin, 0.6f, 1f)))
        } else {
            out.gain = smooth(ramp(t, 0f, 0.8f))
            out.highCutHz = sweepUp(ramp(t, 0f, 0.9f), 700f, FxParams.OpenHz)
            out.reverbSend = 0.4f * smooth(ramp(t, 0f, 0.15f)) * (1f - ramp(t, 0.3f, 1f))
        }

        TransportEffect.TAPE_STOP -> if (leaving) {
            val stopStart = 1f - min(TapeStopMaxMs / lengthMs, 0.7f)
            val stop = ramp(t, stopStart, 1f)
            if (stop > 0f) { out.deck = FxParams.Deck.TapeStop; out.deckAmount = stop }
            out.lofiWarmth = 0.35f * stop
            out.highCutHz = sweepDown(stop, FxParams.OpenHz, 1_600f)
            out.gain = (1f - 0.2f * smooth(ramp(t, 0f, stopStart))) * (1f - smooth(ramp(stop, 0.7f, 1f)))
        } else {
            out.gain = smooth(ramp(t, 0f, 0.7f))
            out.highCutHz = sweepUp(ramp(t, 0f, 1f), 900f, FxParams.OpenHz)
            out.crush = 0.3f * (1f - ramp(t, 0f, 0.6f))
        }

        TransportEffect.FAR_AWAY -> if (leaving) {
            out.gain = 1f - smooth(ramp(t, 0.5f, 1f))
            out.recede(smooth(ramp(t, 0f, 0.85f)), side = -1f)
        } else {
            out.gain = smooth(ramp(t, 0f, 0.35f))
            out.recede(1f - smooth(ramp(t, 0.1f, 0.95f)), side = 1f)
        }

        TransportEffect.REVERB -> if (leaving) {
            out.gain = 1f - smooth(ramp(t, 0.1f, 0.75f))
            out.reverbSend = 0.9f * smooth(ramp(t, 0f, 0.6f))
            out.reverbSize = 0.9f
            out.reverbFreeze = 0.6f * ramp(t, 0.7f, 1f)
            out.highCutHz = sweepDown(ramp(t, 0.2f, 1f), FxParams.OpenHz, 2_200f)
        } else {
            out.gain = smooth(ramp(t, 0.15f, 0.9f))
            out.reverbSend = 0.6f * smooth(ramp(t, 0f, 0.15f)) * (1f - smooth(ramp(t, 0.3f, 1f)))
            out.highCutHz = sweepUp(ramp(t, 0.1f, 0.9f), 1_200f, FxParams.OpenHz)
        }

        TransportEffect.FILTER -> if (leaving) {
            out.highCutHz = sweepDown(smooth(t), FxParams.OpenHz, 260f)
            out.resonance = 0.707f + 0.55f * sin(PI.toFloat() * t)
            out.gain = 1f - smooth(ramp(t, 0.55f, 1f))
        } else {
            out.lowCutHz = sweepDown(smooth(t), 1_400f, 0f)
            out.resonance = 0.707f + 0.35f * sin(PI.toFloat() * t)
            out.gain = smooth(ramp(t, 0f, 0.5f))
        }
    }
}

internal fun entryHighPass(p: Float, topHz: Float, openBy: Float): Float {
    val remaining = 1f - ramp(p, 0f, openBy)
    if (remaining <= 0f) return 0f
    return 20f * (topHz / 20f).pow(remaining.pow(0.35f))
}

fun headroom(own: Float, other: Float): Float {
    val power = own * own + other * other
    return if (power > 1f) 1f / sqrt(power) else 1f
}

fun FxParams.recede(distance: Float, side: Float, room: Float = 1f) {
    val d = distance.coerceIn(0f, 1f)
    if (d <= 0f) return
    gain *= 10f.pow(-12f * d.pow(1.25f) / 20f)
    highCutHz = minOf(highCutHz, sweep(d.pow(0.85f), OpenHz, 950f))
    resonance += (0.62f - resonance) * d
    midBand *= 1f - 0.4f * d
    width *= 1f - 0.8f * d
    pan = (pan + side * 0.6f * d).coerceIn(-1f, 1f)
    reverbSend = max(reverbSend, 0.3f * room * d)
}

private const val OpenHz = FxParams.OpenHz

internal fun ramp(x: Float, a: Float, b: Float): Float =
    if (b <= a) (if (x >= b) 1f else 0f) else ((x - a) / (b - a)).coerceIn(0f, 1f)

internal fun smooth(x: Float): Float = x * x * (3f - 2f * x)

internal fun fadeOut(x: Float): Float = cos(x.coerceIn(0f, 1f) * PI.toFloat() / 2f)
internal fun fadeIn(x: Float): Float = sin(x.coerceIn(0f, 1f) * PI.toFloat() / 2f)

internal fun cutAt(beat: Float, at: Float): Float = 1f - ramp(beat, at - 0.0625f, at)

internal fun entry(beat: Float, at: Float, overBeats: Float): Float = fadeIn(ramp(beat, at, at + overBeats))

internal fun sweepDown(t: Float, from: Float, to: Float): Float = sweep(t, from, to)
internal fun sweepUp(t: Float, from: Float, to: Float): Float = sweep(t, from, to)

private fun sweep(t: Float, from: Float, to: Float): Float {
    if (t <= 0f) return from
    if (t >= 1f) return to
    val a = from.coerceAtLeast(20f)
    val b = to.coerceAtLeast(20f)
    val value = a * (b / a).pow(t)
    return if (to <= 0f && t >= 0.98f) 0f else value
}

/** UI curve sampling helpers for Transition Studio 2.0 & Style Gallery */
class StyleCurves(
    val out: FloatArray,
    val inc: FloatArray,
    val swapShare: Float,
    val fxFilter: FloatArray = FloatArray(0),
    val fxSpace: FloatArray = FloatArray(0),
    val fxVocal: FloatArray = FloatArray(0),
    val fxDeck: FloatArray = FloatArray(0),
    val lengthBeats: Int = 16,
)

fun sampleCrossmixStyle(style: CrossmixStyle, points: Int = 72, plan: CrossmixPlan? = null): StyleCurves {
    val length = (plan?.lengthBeats ?: style.lengths.first()).toFloat()
    val swap = (plan?.swapBeat ?: style.swapAt(length.toInt())).toFloat()
    val variation = plan?.variation ?: 0
    val vocalYield = plan?.yieldAmount ?: 0f
    val span = length + max(style.tailBeats, if (style.entersAtEnd) 4 else 0)
    val out = FloatArray(points)
    val inc = FloatArray(points)
    val fxFilter = FloatArray(points)
    val fxSpace = FloatArray(points)
    val fxVocal = FloatArray(points)
    val fxDeck = FloatArray(points)
    val params = FxParams()
    var echoTail = 0f
    var reverbTail = 0f
    for (i in 0 until points) {
        val beat = span * i / (points - 1)
        style.evaluate(CrossmixRole.Outgoing, beat, length, swap, variation, params)
        if (vocalYield > 0f) style.yieldVocals(CrossmixRole.Outgoing, beat, length, swap, vocalYield, params)
        val filterShare = (ln(params.highCutHz.coerceAtLeast(80f) / 80f) / ln(FxParams.OpenHz / 80f)).coerceIn(0.25f, 1f) *
            (1f - 0.55f * (ln(params.lowCutHz.coerceAtLeast(20f) / 20f) / ln(2_000f / 20f)).coerceIn(0f, 1f))
        val gate = if (params.gateDepth > 0.05f) {
            val phase = (beat * params.gateDivision) % 1f
            if (phase < params.gateDuty) 1f else 1f - params.gateDepth * 0.75f
        } else 1f
        val deckWobble = when (params.deck) {
            FxParams.Deck.SpinBack -> 0.55f + 0.35f * sin(beat * 9f)
            FxParams.Deck.TapeStop -> (1f - params.deckAmount * 0.7f)
            FxParams.Deck.Loop -> 0.7f + 0.25f * sin(beat * 12f)
            FxParams.Deck.Live -> 1f
        }
        val outFilterAct = max(
            if (params.highCutHz < 18_000f) (1f - filterShare) * 1.4f else 0f,
            max(params.bassCut, 1f - params.lowBand),
        ).coerceIn(0f, 1f)
        val outSpaceAct = max(params.echoSend, max(params.reverbSend, max(params.spiralMix, params.orbit))).coerceIn(0f, 1f)
        val outVocalAct = max(params.vocalPocket, params.vocalSolo).coerceIn(0f, 1f)
        val outDeckAct = if (params.deck != FxParams.Deck.Live) max(0.6f, params.deckAmount) else max(params.gateDepth, params.crush)

        echoTail = max(params.echoSend * 0.7f, echoTail * 0.91f)
        reverbTail = max(params.reverbSend * 0.65f, reverbTail * 0.94f)
        val outGain = params.gain
        val tail = max(echoTail, max(reverbTail, params.noiseLevel * 1.6f))

        style.evaluate(CrossmixRole.Incoming, beat, length, swap, variation, params)
        if (vocalYield > 0f) style.yieldVocals(CrossmixRole.Incoming, beat, length, swap, vocalYield, params)
        val inFilter = (1f - 0.45f * (ln(params.lowCutHz.coerceAtLeast(20f) / 20f) / ln(1_500f / 20f)).coerceIn(0f, 1f))
        val dry = outGain * headroom(outGain, params.gain) * filterShare * gate * deckWobble
        out[i] = max(dry, tail).coerceIn(0f, 1f)
        inc[i] = (params.gain * headroom(params.gain, outGain) * inFilter).coerceIn(0f, 1f)

        fxFilter[i] = max(outFilterAct, if (params.lowCutHz > 40f) 1f - inFilter else 0f).coerceIn(0f, 1f)
        fxSpace[i] = max(outSpaceAct, max(echoTail, reverbTail)).coerceIn(0f, 1f)
        fxVocal[i] = max(outVocalAct, params.vocalPocket).coerceIn(0f, 1f)
        fxDeck[i] = outDeckAct.coerceIn(0f, 1f)
    }
    return StyleCurves(
        out = out,
        inc = inc,
        swapShare = swap / span,
        fxFilter = fxFilter,
        fxSpace = fxSpace,
        fxVocal = fxVocal,
        fxDeck = fxDeck,
        lengthBeats = length.toInt(),
    )
}

fun sampleManualCurve(curve: CrossmixCurve, points: Int = 72): StyleCurves {
    val out = FloatArray(points)
    val inc = FloatArray(points)
    for (i in 0 until points) {
        val t = i.toFloat() / (points - 1).coerceAtLeast(1)
        val (o, n) = curve.evaluate(t)
        out[i] = o
        inc[i] = n
    }
    return StyleCurves(out = out, inc = inc, swapShare = 0.5f, lengthBeats = 8)
}

fun sampleTransportEffect(effect: TransportEffect, seconds: Float, points: Int = 72): StyleCurves {
    val lengthMs = (seconds * 1_000f).coerceAtLeast(200f)
    val out = FloatArray(points)
    val inc = FloatArray(points)
    val params = FxParams()
    var echoTail = 0f
    var reverbTail = 0f
    for (i in 0 until points) {
        val p = i.toFloat() / (points - 1)
        effect.evaluate(CrossmixRole.Outgoing, p, lengthMs, params)
        val filterShare = (ln(params.highCutHz.coerceAtLeast(80f) / 80f) / ln(FxParams.OpenHz / 80f)).coerceIn(0.25f, 1f)
        val deckWobble = when (params.deck) {
            FxParams.Deck.SpinBack -> 0.55f + 0.35f * sin(p * 28f)
            FxParams.Deck.TapeStop -> 1f - params.deckAmount * 0.7f
            else -> 1f
        }
        echoTail = max(params.echoSend * 0.65f, echoTail * 0.93f)
        reverbTail = max(params.reverbSend * 0.65f, reverbTail * 0.95f)
        out[i] = max(params.gain * filterShare * deckWobble, max(echoTail, reverbTail)).coerceIn(0f, 1f)

        effect.evaluate(CrossmixRole.Incoming, p, lengthMs, params)
        val inFilter = (ln(params.highCutHz.coerceAtLeast(80f) / 80f) / ln(FxParams.OpenHz / 80f)).coerceIn(0.35f, 1f) *
            (1f - 0.4f * (ln(params.lowCutHz.coerceAtLeast(20f) / 20f) / ln(1_500f / 20f)).coerceIn(0f, 1f))
        inc[i] = (params.gain * inFilter).coerceIn(0f, 1f)
    }
    return StyleCurves(out, inc, 0.5f)
}
