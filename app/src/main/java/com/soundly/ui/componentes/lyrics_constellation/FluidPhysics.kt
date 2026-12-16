// Ported from AETHER (app.aether.core.designsystem.theme.Fluid, GPL-3.0).
package com.soundly.ui.componentes.lyrics_constellation

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Closed-form damped harmonic oscillator (Apple WWDC18 fluid physics), solved analytically at
 * elapsed time so motion is identical at 60/90/120 Hz and retargeting mid-flight preserves velocity
 * with zero discontinuity.
 */
internal class FluidSpring(val response: Float, val damping: Float) {
    /** Natural angular frequency (mass = 1): ωn = 2π / response. */
    val omega: Float = (2.0 * PI / response).toFloat()

    /**
     * Position offset from target and velocity after [t] seconds, released at offset [x0] with
     * initial velocity [v0].
     */
    fun solve(x0: Float, v0: Float, t: Float): Pair<Float, Float> {
        if (t <= 0f) return x0 to v0
        val w = omega
        val z = damping
        return when {
            abs(z - 1f) < 1e-5f -> {
                val a = x0
                val b = v0 + w * x0
                val e = exp(-w * t)
                (a + b * t) * e to (b - w * (a + b * t)) * e
            }
            z < 1f -> {
                val wd = w * sqrt(1f - z * z)
                val a = x0
                val b = (v0 + z * w * x0) / wd
                val e = exp(-z * w * t)
                val c = cos(wd * t)
                val s = sin(wd * t)
                e * (a * c + b * s) to e * ((b * wd - a * z * w) * c - (a * wd + b * z * w) * s)
            }
            else -> {
                val g = sqrt(z * z - 1f)
                val r1 = -w * (z - g)
                val r2 = -w * (z + g)
                val c2 = (v0 - r1 * x0) / (r2 - r1)
                val c1 = x0 - c2
                val e1 = exp(r1 * t)
                val e2 = exp(r2 * t)
                c1 * e1 + c2 * e2 to c1 * r1 * e1 + c2 * r2 * e2
            }
        }
    }

    /** Normalized 0..1 progress from rest, [ms] milliseconds after triggering. */
    fun progress(ms: Long): Float = if (ms <= 0L) 0f else (1f + solve(-1f, 0f, ms / 1000f).first)

    companion object {
        fun atRest(offset: Float, velocity: Float): Boolean = abs(offset) < 0.5f && abs(velocity) < 5f
    }
}

/** Frame-loop scalar following a target on a [FluidSpring]. */
internal class FluidValue(
    initial: Float,
    private val spring: FluidSpring,
    private val unit: Float = 1f,
) {
    var value: Float = initial
        private set
    var velocity: Float = 0f
        private set
    var target: Float = initial
        private set

    private var from = initial
    private var startVelocity = 0f
    private var elapsed = 0f

    fun retarget(to: Float) {
        if (to == target) return
        from = value
        startVelocity = velocity
        target = to
        elapsed = 0f
    }

    fun snap(to: Float) {
        value = to
        target = to
        from = to
        velocity = 0f
        startVelocity = 0f
        elapsed = 0f
    }

    fun step(dt: Float): Float {
        elapsed += dt
        val (offset, v) = spring.solve(from - target, startVelocity, elapsed)
        if (FluidSpring.atRest(offset / unit, v / unit)) {
            value = target
            velocity = 0f
        } else {
            value = target + offset
            velocity = v
        }
        return value
    }

    val resting: Boolean get() = value == target && velocity == 0f
}

/** Two-axis [FluidValue] for camera / sky drift. */
internal class FluidPoint(initial: Offset, spring: FluidSpring) {
    private val x = FluidValue(initial.x, spring)
    private val y = FluidValue(initial.y, spring)

    val value: Offset get() = Offset(x.value, y.value)
    val velocity: Offset get() = Offset(x.velocity, y.velocity)

    fun retarget(to: Offset) {
        x.retarget(to.x)
        y.retarget(to.y)
    }

    fun snap(to: Offset) {
        x.snap(to.x)
        y.snap(to.y)
    }

    fun step(dt: Float): Offset = Offset(x.step(dt), y.step(dt))
}
