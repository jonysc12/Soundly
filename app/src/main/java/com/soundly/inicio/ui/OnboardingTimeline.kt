package com.soundly.inicio.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The whole welcome screen is driven by one clock, in milliseconds. Every value on screen is a pure function of
 * it, so the entrance can be skipped, restored or tested at any instant without the pieces falling out of step.
 *
 * 1. "Welcome to" and "Soundly" come into focus as a single wave.
 * 2. [IGNITION]: the wordmark lights up while the emblem pours out from a drop of ink.
 * 3. A second drop leaves the emblem, falls, and lands as the continue button.
 */
internal object OnboardingTimeline {
    const val TITLE_DURATION = 1_040f
    const val LOGO_START = 620f
    const val LOGO_POUR = 780f
    const val IGNITION = 840f
    const val SWEEP_DURATION = 860f
    const val DROP_START = 1_120f
    const val LANDING = 1_560f
    const val INTERACTIVE = 1_640f
    const val TOTAL = 2_300f

    const val EXIT_DURATION_MS = 1_100
    /** The next screen is asked for here, so that it fades in while the last of the wave is still leaving. */
    const val EXIT_HANDOFF = 0.54f

    /** If it has not been rehearsed yet, building it would freeze the wave: better to wait until it is gone. */
    const val EXIT_HANDOFF_UNREHEARSED = 0.80f
    const val REDUCED_EXIT_DURATION_MS = 220

    private val Sweep = CubicBezierEasing(0.22f, 0.90f, 0.24f, 1f)
    private val Pour = CubicBezierEasing(0.30f, 0.10f, 0.20f, 1f)
    private val Fall = CubicBezierEasing(0.50f, 0.02f, 0.78f, 0.62f)
    private val Settle = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    private val Flood = CubicBezierEasing(0.52f, 0f, 0.36f, 1f)

    /** Linear on purpose: each letter applies its own easing inside the focus wave. */
    fun title(time: Float): Float = span(time, 0f, TITLE_DURATION)

    fun sweep(time: Float): Float = span(time, IGNITION, SWEEP_DURATION, Sweep)

    fun logoPour(time: Float): Float = span(time, LOGO_START, LOGO_POUR, Pour)

    fun logoScale(time: Float): Float = 0.72f + 0.28f * spring(time - LOGO_START, damping = 0.62f, frequency = 10.5f)

    /** Flight of the drop, from the emblem (0) to the button (1). */
    fun drop(time: Float): Float = span(time, DROP_START, LANDING - DROP_START, Fall)

    fun hasLanded(time: Float): Boolean = time >= LANDING

    fun buttonScale(time: Float): Float =
        if (!hasLanded(time)) 0f else 0.74f + 0.26f * spring(time - LANDING, damping = 0.46f, frequency = 17f)

    /** Blue still left in the button after landing; it drains to reveal the glass underneath. */
    fun buttonInk(time: Float): Float = 1f - span(time, LANDING + 90f, 380f, Settle)

    fun arrow(time: Float): Float = span(time, LANDING + 110f, 420f, Settle)

    fun caption(time: Float): Float = span(time, LANDING - 40f, 460f, Settle)

    fun isInteractive(time: Float): Boolean = time >= INTERACTIVE

    /** The button fills with ink again before the wave starts to grow. */
    fun exitInk(progress: Float): Float = span(progress, 0f, 0.08f)

    /** Leading edge of the exit wave, as a fraction of the distance to the farthest corner. */
    fun exitFront(progress: Float): Float = span(progress, 0f, 0.66f, Flood)

    /** Trailing edge: what it leaves behind is already the next screen's background. */
    fun exitWake(progress: Float): Float = span(progress, 0.30f, 0.70f, Flood)

    private fun span(value: Float, start: Float, duration: Float, easing: Easing? = null): Float {
        val linear = ((value - start) / duration).coerceIn(0f, 1f)
        return easing?.transform(linear) ?: linear
    }

    /** Closed form of an underdamped spring from 0 to 1. [frequency] is in radians per second. */
    private fun spring(elapsedMs: Float, damping: Float, frequency: Float): Float {
        if (elapsedMs <= 0f) return 0f
        val t = elapsedMs / 1_000f
        val damped = frequency * sqrt(1f - damping * damping)
        val decay = exp(-damping * frequency * t)
        return 1f - decay * (cos(damped * t) + damping * frequency / damped * sin(damped * t))
    }
}

/** Squash and stretch of the falling drop: longest mid-flight, round at both ends. */
internal fun dropStretch(flight: Float): Float = 1f + 0.42f * sin(flight.coerceIn(0f, 1f) * PI.toFloat())
