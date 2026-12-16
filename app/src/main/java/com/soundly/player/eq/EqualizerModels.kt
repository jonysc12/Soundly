package com.soundly.player.eq

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

enum class EqualizerMode {
    GRAPHIC,
    DYNAMIC,
}

enum class EqFilterKind {
    BELL,
    LOW_SHELF,
    HIGH_SHELF,
}

data class EqFilterSlot(
    val kind: EqFilterKind,
    val frequencyHz: Float,
)

/**
 * Fixed 14-section DSP equalizer layout:
 * - Slots 0..9: 10 ISO graphic bands (32 Hz low-shelf, 64..8k Hz bells, 16 kHz high-shelf)
 * - Slots 10..12: Dynamic Tone Pad (250 Hz low-shelf tilt, 1 kHz mid contour, 4 kHz high-shelf tilt)
 * - Slot 13: Dedicated 80 Hz resonant low-shelf Bass Boost
 *
 * Keeping the topology constant means switching between modes, presets, or toggling on/off
 * glides coefficients silently with zero clicks or state resets.
 */
object EqLayout {
    val BAND_FREQUENCIES_HZ = floatArrayOf(
        32f, 64f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f
    )

    val BAND_LABELS = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    const val BAND_COUNT = 10
    const val RANGE_DB = 12f
    const val PREAMP_RANGE_DB = 12f
    const val GRAPHIC_BELL_Q = 1.41f
    const val GRAPHIC_SHELF_Q = 0.707f

    const val TONE_LOW_SLOT = 10
    const val TONE_MID_SLOT = 11
    const val TONE_HIGH_SLOT = 12
    const val BASS_BOOST_SLOT = 13

    const val TONE_STEPS = 5
    const val TONE_DB_PER_STEP = 1.2f
    const val BASS_BOOST_MAX_DB = 9.0f

    const val SLOTS = 14

    val slots: List<EqFilterSlot> = buildList(SLOTS) {
        BAND_FREQUENCIES_HZ.forEachIndexed { index, hz ->
            val kind = when (index) {
                0 -> EqFilterKind.LOW_SHELF
                BAND_FREQUENCIES_HZ.lastIndex -> EqFilterKind.HIGH_SHELF
                else -> EqFilterKind.BELL
            }
            add(EqFilterSlot(kind, hz))
        }
        add(EqFilterSlot(EqFilterKind.LOW_SHELF, 250f))
        add(EqFilterSlot(EqFilterKind.BELL, 1_000f))
        add(EqFilterSlot(EqFilterKind.HIGH_SHELF, 4_000f))
        add(EqFilterSlot(EqFilterKind.LOW_SHELF, 80f))
    }

    /**
     * Migrates legacy 5-band Android AudioEffect levels (millibels: -1500..1500)
     * onto the 10-band ISO layout so existing users don't lose their curve.
     */
    fun migrateLegacyBands(legacyMillibels: Map<Int, Int>): List<Float> {
        if (legacyMillibels.isEmpty()) return List(BAND_COUNT) { 0f }
        val legacy5 = FloatArray(5) { idx ->
            ((legacyMillibels[idx] ?: 0) / 100f).coerceIn(-RANGE_DB, RANGE_DB)
        }
        return listOf(
            legacy5[0],
            legacy5[0],
            (legacy5[0] + legacy5[1]) * 0.5f,
            legacy5[1],
            (legacy5[1] + legacy5[2]) * 0.5f,
            legacy5[2],
            (legacy5[2] + legacy5[3]) * 0.5f,
            legacy5[3],
            (legacy5[3] + legacy5[4]) * 0.5f,
            legacy5[4],
        )
    }
}

enum class EqualizerPreset(vararg val bandsDb: Float) {
    FLAT(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    BASS_BOOST(6.5f, 5.5f, 4.0f, 2.0f, 0.5f, 0f, 0f, 0f, 0f, 0f),
    VOCAL(-2.5f, -2.0f, -1.0f, 0.5f, 2.5f, 4.0f, 3.5f, 2.0f, 0.5f, -1.0f),
    ACOUSTIC(3.0f, 2.5f, 1.5f, 0.5f, 1.0f, 1.5f, 2.5f, 2.5f, 2.0f, 1.0f),
    ELECTRONIC(5.5f, 4.5f, 2.0f, -0.5f, -1.5f, 0f, 1.5f, 3.0f, 4.0f, 4.5f),
    ROCK(4.5f, 3.5f, 1.5f, -1.0f, -2.0f, -0.5f, 1.5f, 3.0f, 3.5f, 4.0f),
    POP(-1.0f, 1.5f, 3.0f, 3.5f, 2.0f, 0f, -1.0f, 1.0f, 2.5f, 3.0f),
    HIP_HOP(6.0f, 5.0f, 2.5f, 0.5f, -1.0f, -0.5f, 1.0f, 2.0f, 2.5f, 3.0f),
    JAZZ(3.0f, 2.0f, 1.0f, 1.5f, -1.0f, -1.0f, 0.5f, 1.5f, 2.5f, 3.0f),
    CLASSICAL(3.5f, 2.5f, 1.5f, 0.5f, -0.5f, -0.5f, 0.5f, 2.0f, 3.0f, 3.5f),
    RNB(4.5f, 5.0f, 3.0f, 0.5f, -1.5f, 0f, 1.5f, 2.5f, 3.0f, 2.0f),
    METAL(4.0f, 3.0f, 1.0f, -2.0f, -3.5f, -1.5f, 2.0f, 4.0f, 4.5f, 3.5f),
    PODCAST(-6.0f, -4.5f, -2.0f, 0.5f, 2.5f, 4.0f, 4.5f, 3.0f, 0.5f, -2.5f),
    LATE_NIGHT(2.5f, 2.0f, 1.0f, 0.5f, 1.5f, 1.5f, 0.5f, -1.0f, -2.5f, -3.5f),
    SMALL_SPEAKERS(4.5f, 4.0f, 3.0f, 2.0f, 1.0f, 0.5f, 0f, -0.5f, -1.5f, -2.0f),
    LOUDNESS(6.0f, 4.5f, 2.5f, 0f, -1.5f, -1.5f, 0f, 2.5f, 4.5f, 5.5f),
    CUSTOM;

    val bands: List<Float>
        get() = if (bandsDb.size == EqLayout.BAND_COUNT) bandsDb.toList() else List(EqLayout.BAND_COUNT) { 0f }

    companion object {
        fun fromName(name: String?): EqualizerPreset =
            entries.firstOrNull { it.name == name } ?: CUSTOM

        fun matching(bandsDb: List<Float>): EqualizerPreset =
            entries.firstOrNull { preset ->
                preset != CUSTOM &&
                    preset.bandsDb.size == bandsDb.size &&
                    preset.bandsDb.indices.all { abs(preset.bandsDb[it] - bandsDb[it]) < 0.08f }
            } ?: CUSTOM
    }
}

/**
 * Immutable DSP tuning snapshot consumed atomically on the audio thread.
 */
class EqTuning(
    val enabled: Boolean,
    val gainsDb: FloatArray,
    val qs: FloatArray,
    val preampDb: Float,
    val autoLimiter: Boolean,
    val stereoWidth: Float,
    val balance: Float,
) {
    /**
     * Exact summed analog-prototype frequency response at [hz] (in dB),
     * excluding preamp so the EQ graph centers cleanly on 0 dB.
     */
    fun responseDbAt(hz: Float): Float {
        if (!enabled) return 0f
        var sum = 0f
        for (slot in 0 until EqLayout.SLOTS) {
            sum += sectionGainDb(EqLayout.slots[slot], gainsDb[slot], qs[slot], hz)
        }
        return sum
    }

    companion object {
        val OFF = EqTuning(
            enabled = false,
            gainsDb = FloatArray(EqLayout.SLOTS),
            qs = FloatArray(EqLayout.SLOTS) { EqLayout.GRAPHIC_SHELF_Q },
            preampDb = 0f,
            autoLimiter = true,
            stereoWidth = 1f,
            balance = 0f,
        )

        fun build(
            enabled: Boolean,
            mode: EqualizerMode,
            bandsDb: List<Float>,
            toneX: Int,
            toneY: Int,
            toneFocused: Boolean,
            preampDb: Float,
            autoLimiter: Boolean,
            bassBoostStrength: Int,
            virtualizerStrength: Int,
            balance: Float,
        ): EqTuning {
            if (!enabled) return OFF

            val gains = FloatArray(EqLayout.SLOTS)
            val qs = FloatArray(EqLayout.SLOTS) { EqLayout.GRAPHIC_SHELF_Q }

            when (mode) {
                EqualizerMode.GRAPHIC -> {
                    for (i in 0 until EqLayout.BAND_COUNT) {
                        gains[i] = bandsDb.getOrElse(i) { 0f }.coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB)
                        qs[i] = if (i == 0 || i == EqLayout.BAND_COUNT - 1) {
                            EqLayout.GRAPHIC_SHELF_Q
                        } else {
                            EqLayout.GRAPHIC_BELL_Q
                        }
                    }
                }
                EqualizerMode.DYNAMIC -> {
                    val tilt = toneX.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS) * EqLayout.TONE_DB_PER_STEP
                    val contour = toneY.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS) * EqLayout.TONE_DB_PER_STEP
                    gains[EqLayout.TONE_LOW_SLOT] = -tilt
                    gains[EqLayout.TONE_HIGH_SLOT] = tilt
                    gains[EqLayout.TONE_MID_SLOT] = contour
                    val shelfQ = if (toneFocused) 0.9f else 0.52f
                    val bellQ = if (toneFocused) 2.1f else 0.72f
                    qs[EqLayout.TONE_LOW_SLOT] = shelfQ
                    qs[EqLayout.TONE_HIGH_SLOT] = shelfQ
                    qs[EqLayout.TONE_MID_SLOT] = bellQ
                }
            }

            val bassFrac = (bassBoostStrength / 1000f).coerceIn(0f, 1f)
            if (bassFrac > 0.005f) {
                gains[EqLayout.BASS_BOOST_SLOT] = bassFrac * EqLayout.BASS_BOOST_MAX_DB
                qs[EqLayout.BASS_BOOST_SLOT] = 0.78f
            }

            val autoHeadroomDb = if (autoLimiter) {
                computeMakeupAttenuationDb(gains, qs)
            } else {
                0f
            }
            val effectivePreamp = (preampDb.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB) + autoHeadroomDb)
                .coerceIn(-18f, 12f)

            val widthFrac = (virtualizerStrength / 1000f).coerceIn(0f, 1f)
            val width = 1f + widthFrac * 0.85f

            return EqTuning(
                enabled = true,
                gainsDb = gains,
                qs = qs,
                preampDb = effectivePreamp,
                autoLimiter = autoLimiter,
                stereoWidth = width,
                balance = balance.coerceIn(-1f, 1f),
            )
        }

        private fun computeMakeupAttenuationDb(gainsDb: FloatArray, qs: FloatArray): Float {
            var peak = 0f
            val points = 64
            for (i in 0 until points) {
                val hz = (20.0 * 1_000.0.pow(i.toDouble() / (points - 1))).toFloat()
                var sum = 0f
                for (slot in 0 until EqLayout.SLOTS) {
                    sum += sectionGainDb(EqLayout.slots[slot], gainsDb[slot], qs[slot], hz)
                }
                if (sum > peak) peak = sum
            }
            // Gently recover 45% of peak boost; the soft peak limiter catches brief transients cleanly.
            return -(peak * 0.45f).coerceAtMost(9f)
        }
    }
}

fun sectionGainDb(slot: EqFilterSlot, gainDb: Float, q: Float, hz: Float): Float {
    if (abs(gainDb) < 0.01f) return 0f
    val a = 10.0.pow(gainDb / 40.0)
    val a2 = a * a
    val x = (hz / slot.frequencyHz).toDouble()
    val x2 = x * x
    val qq = (q * q).toDouble().coerceAtLeast(0.01)
    val magnitude = when (slot.kind) {
        EqFilterKind.BELL -> {
            val flat = (1.0 - x2) * (1.0 - x2)
            sqrt((flat + x2 * a2 / qq) / (flat + x2 / (a2 * qq)))
        }
        EqFilterKind.LOW_SHELF -> {
            val common = x2 * a / qq
            a * sqrt(((a - x2) * (a - x2) + common) / ((1.0 - a * x2) * (1.0 - a * x2) + common))
        }
        EqFilterKind.HIGH_SHELF -> {
            val common = x2 * a / qq
            a * sqrt(((1.0 - a * x2) * (1.0 - a * x2) + common) / ((a - x2) * (a - x2) + common))
        }
    }
    return (20.0 * log10(magnitude.coerceAtLeast(1e-6))).toFloat()
}
