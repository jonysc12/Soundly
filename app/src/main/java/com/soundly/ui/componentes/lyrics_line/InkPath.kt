// Ported verbatim from AETHER (app.aether.ui.lyrics.line, originally PODIUM GPL-3.0).
package com.soundly.ui.componentes.lyrics_line

import kotlin.math.hypot

/** What a piece of the pen's route draws. */
internal object Ink {
    /** The pen in the air: moves, draws nothing. */
    const val LIFT: Byte = 0

    /** Lettering. */
    const val LETTER: Byte = 1

    /** The hairline between two words. */
    const val HAIR: Byte = 2

    /** The line between phrases, and the instrumental motifs. */
    const val FLOURISH: Byte = 3

    /** How long the pen takes over a unit of each kind, relative to lettering: lifts are swift. */
    fun weight(kind: Byte): Float = when (kind) {
        LIFT -> 0.11f
        HAIR -> 0.65f
        else -> 1f
    }
}

/**
 * The pen's route through one section of the composition, prepared once: [count] points, the kind
 * of each segment between consecutive points, and the cumulative pen-time [tau] at each point
 * (length weighted by [Ink.weight], so lifts pass quickly). [lines] holds every segment as
 * (x0, y0, x1, y1) so a revealed prefix is one `drawLines` call per [runs] entry, with no
 * allocation and no path building while drawing. [runWeights] holds a calligraphic nib-pressure tier
 * (`0..WEIGHT_TIERS-1`) per run so downstrokes swell gracefully and upstrokes stay delicate.
 * Coordinates are em, y down.
 *
 * The glow around the line is drawn from a simpler copy of the inked route: each run
 * simplified to within [GLOW_TOLERANCE] (a pixel or two, inside a glow many times wider), as
 * vertices ([glowXs], [glowYs], with their pen-time in [glowTau]), cut into [glowStrokes] (first
 * vertex, last vertex, kind) of at most [STROKE_SEGMENTS] segments, consecutive strokes of a run
 * sharing their end vertex. The painter makes each into a platform path once.
 */
internal class InkPath(
    val xs: FloatArray,
    val ys: FloatArray,
    val count: Int,
    val kinds: ByteArray,
    val tau: FloatArray,
    val lines: FloatArray,
    /** Consecutive segments of one kind & calligraphic tier, as triples (first segment, end segment exclusive, kind). */
    val runs: IntArray,
    /** Calligraphic stroke-weight tier (`0..WEIGHT_TIERS-1`) parallel to each triple in [runs]. */
    val runWeights: ByteArray,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
    val glowXs: FloatArray = FloatArray(0),
    val glowYs: FloatArray = FloatArray(0),
    val glowTau: FloatArray = FloatArray(0),
    val glowStrokes: IntArray = IntArray(0),
) {
    val length: Float get() = if (count == 0) 0f else tau[count - 1]
    val segments: Int get() = (count - 1).coerceAtLeast(0)

    /** The segment containing pen-time [t]: the last i with tau[i] <= t, clamped to the segments. */
    fun segmentAt(t: Float): Int {
        if (count < 2 || t <= 0f) return 0
        if (t >= length) return count - 2
        var lo = 0
        var hi = count - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (tau[mid] <= t) lo = mid else hi = mid
        }
        return lo
    }

    /** How far along segment [segment] pen-time [t] is (0–1). */
    fun fractionIn(segment: Int, t: Float): Float {
        if (count < 2) return 0f
        val a = tau[segment]
        val b = tau[segment + 1]
        return if (b <= a) 1f else ((t - a) / (b - a)).coerceIn(0f, 1f)
    }

    fun xAt(t: Float): Float {
        if (count == 0) return 0f
        if (count == 1) return xs[0]
        val s = segmentAt(t)
        val f = fractionIn(s, t)
        return xs[s] + (xs[s + 1] - xs[s]) * f
    }

    fun yAt(t: Float): Float {
        if (count == 0) return 0f
        if (count == 1) return ys[0]
        val s = segmentAt(t)
        val f = fractionIn(s, t)
        return ys[s] + (ys[s + 1] - ys[s]) * f
    }

    /** Normalized x-direction of the pen at pen-time [t]. */
    fun dxAt(t: Float): Float {
        if (count < 2) return 1f
        val s = segmentAt(t)
        val dx = xs[s + 1] - xs[s]
        val dy = ys[s + 1] - ys[s]
        val len = hypot(dx, dy)
        return if (len > 1e-6f) dx / len else 1f
    }

    /** Normalized y-direction of the pen at pen-time [t]. */
    fun dyAt(t: Float): Float {
        if (count < 2) return 0f
        val s = segmentAt(t)
        val dx = xs[s + 1] - xs[s]
        val dy = ys[s + 1] - ys[s]
        val len = hypot(dx, dy)
        return if (len > 1e-6f) dy / len else 0f
    }

    /** Whether the pen is touching the paper at pen-time [t]. */
    fun inkAt(t: Float): Boolean = count >= 2 && kinds[segmentAt(t)] != Ink.LIFT

    companion object {
        const val WEIGHT_TIERS = 7
        const val NEUTRAL_WEIGHT_TIER: Byte = 3

        val EMPTY = InkPath(
            FloatArray(0), FloatArray(0), 0, ByteArray(0), FloatArray(0), FloatArray(0),
            IntArray(0), ByteArray(0), 0f, 0f, 0f, 0f,
        )

        /** How far the glow's route may stray from the line's, in em (about 2 px on a phone). */
        const val GLOW_TOLERANCE = 0.012f

        /** The most segments in one glow stroke: what the painter rebuilds, at most, for the stroke under the pen. */
        const val STROKE_SEGMENTS = 48
    }
}

/** Builds an [InkPath] from moves, lines, polylines and cubic curves. */
internal class InkPathBuilder {
    private var xs = FloatArray(256)
    private var ys = FloatArray(256)
    private var tau = FloatArray(256)
    private var kinds = ByteArray(256)
    private var tracedFlags = BooleanArray(256)
    private var n = 0
    private val scratch = FloatList(64)

    val isEmpty: Boolean get() = n == 0
    val x: Float get() = xs[n - 1]
    val y: Float get() = ys[n - 1]

    /** Pen-time so far (for timing keyframes). */
    val time: Float get() = if (n == 0) 0f else tau[n - 1]

    /** Starts the route at a point, or lifts the pen to it. */
    fun moveTo(x: Float, y: Float) {
        if (n == 0) add(x, y, Ink.LIFT, traced = false) else lineTo(x, y, Ink.LIFT, traced = false)
    }

    fun lineTo(x: Float, y: Float, kind: Byte, traced: Boolean = false) {
        if (n == 0) {
            add(x, y, kind, traced)
            return
        }
        if (x == xs[n - 1] && y == ys[n - 1]) return
        add(x, y, kind, traced)
    }

    /** A stroke given as (x, y) pairs, placed at ([dx], [dy]) and scaled by [scale]: lifts to its start. */
    fun stroke(points: FloatArray, dx: Float, dy: Float, scale: Float, kind: Byte, traced: Boolean = false) {
        moveTo(dx + points[0] * scale, dy + points[1] * scale)
        for (i in 2 until points.size step 2) {
            lineTo(dx + points[i] * scale, dy + points[i + 1] * scale, kind, traced)
        }
    }

    fun cubicTo(c1x: Float, c1y: Float, c2x: Float, c2y: Float, x: Float, y: Float, kind: Byte, tolerance: Float = 0.0028f) {
        scratch.clear()
        cubic(scratch, this.x, this.y, c1x, c1y, c2x, c2y, x, y, tolerance)
        val p = scratch.raw
        for (i in 0 until scratch.size step 2) lineTo(p[i], p[i + 1], kind, traced = false)
    }

    private fun add(x: Float, y: Float, kind: Byte, traced: Boolean) {
        if (n == xs.size) {
            val size = xs.size * 2
            xs = xs.copyOf(size)
            ys = ys.copyOf(size)
            tau = tau.copyOf(size)
            kinds = kinds.copyOf(size)
            tracedFlags = tracedFlags.copyOf(size)
        }
        xs[n] = x
        ys[n] = y
        if (n == 0) {
            tau[0] = 0f
        } else {
            val segIdx = n - 1
            kinds[segIdx] = kind
            tracedFlags[segIdx] = traced
            tau[n] = tau[segIdx] + hypot(x - xs[segIdx], y - ys[segIdx]) * Ink.weight(kind)
        }
        n++
    }

    fun build(): InkPath {
        if (n == 0) return InkPath.EMPTY
        val segments = (n - 1).coerceAtLeast(0)
        val lines = FloatArray(segments * 4)
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (i in 0 until n) {
            minX = minOf(minX, xs[i])
            minY = minOf(minY, ys[i])
            maxX = maxOf(maxX, xs[i])
            maxY = maxOf(maxY, ys[i])
        }
        for (i in 0 until segments) {
            lines[i * 4] = xs[i]
            lines[i * 4 + 1] = ys[i]
            lines[i * 4 + 2] = xs[i + 1]
            lines[i * 4 + 3] = ys[i + 1]
        }
        val segmentWeights = computeCalligraphicTiers(segments)
        val runs = ArrayList<Int>()
        val runWeights = ArrayList<Byte>()
        var start = 0
        for (i in 1..segments) {
            val split = i == segments || kinds[i] != kinds[start] || segmentWeights[i] != segmentWeights[start]
            if (split) {
                runs += start
                runs += i
                runs += kinds[start].toInt()
                runWeights += segmentWeights[start]
                start = i
            }
        }
        val glow = glow(segments)
        return InkPath(
            xs.copyOf(n), ys.copyOf(n), n, kinds.copyOf(segments), tau.copyOf(n), lines,
            runs.toIntArray(), runWeights.toByteArray(), minX, minY, maxX, maxY,
            glow.xs, glow.ys, glow.tau, glow.strokes,
        )
    }

    /**
     * Computes smoothed nib-pressure tiers (`0..WEIGHT_TIERS-1`) for every inked segment:
     * downward cursive strokes gently swell while upward return strokes and flourish ends taper
     * smoothly, giving handwriting authentic fountain-pen contrast without per-frame allocation.
     */
    private fun computeCalligraphicTiers(segments: Int): ByteArray {
        val tiers = ByteArray(segments) { InkPath.NEUTRAL_WEIGHT_TIER }
        var seg = 0
        while (seg < segments) {
            val kind = kinds[seg]
            var end = seg + 1
            while (end < segments && kinds[end] == kind && tracedFlags[end] == tracedFlags[seg]) end++
            if (kind == Ink.LETTER || kind == Ink.FLOURISH) {
                val isTraced = tracedFlags[seg]
                val runTauStart = tau[seg]
                val runTauSpan = (tau[end] - runTauStart).coerceAtLeast(1e-4f)
                for (i in seg until end) {
                    // Smooth tangent across a 5-segment window within the same inked run so curves
                    // modulate seamlessly without stair-step jitter.
                    var sx = 0f
                    var sy = 0f
                    val winStart = maxOf(seg, i - 2)
                    val winEnd = minOf(end - 1, i + 2)
                    for (j in winStart..winEnd) {
                        val w = if (j == i) 2f else 1f
                        sx += (xs[j + 1] - xs[j]) * w
                        sy += (ys[j + 1] - ys[j]) * w
                    }
                    val len = hypot(sx, sy)
                    val ux = if (len > 1e-5f) sx / len else 1f
                    val uy = if (len > 1e-5f) sy / len else 0f
                    // Pointed-nib pressure: downward strokes swell, upward strokes stay slender.
                    var bias = uy * 0.84f - ux * 0.16f
                    if (isTraced) bias *= 0.42f
                    if (kind == Ink.FLOURISH) {
                        // Gently taper flourishes at their entry and exit ends.
                        val posInRun = (tau[i] + tau[i + 1]) * 0.5f - runTauStart
                        val edge = minOf(posInRun, runTauSpan - posInRun)
                        val taper = (edge / 0.14f).coerceIn(0f, 1f)
                        bias = -0.35f * (1f - taper) + bias * (0.45f + 0.55f * taper)
                    }
                    val norm = (bias * 0.5f + 0.5f).coerceIn(0f, 1f)
                    val tier = (norm * (InkPath.WEIGHT_TIERS - 1) + 0.5f).toInt()
                        .coerceIn(0, InkPath.WEIGHT_TIERS - 1)
                    tiers[i] = tier.toByte()
                }
            }
            seg = end
        }
        return tiers
    }

    private class Glow(val xs: FloatArray, val ys: FloatArray, val tau: FloatArray, val strokes: IntArray)

    /**
     * The inked runs simplified (Douglas–Peucker, [InkPath.GLOW_TOLERANCE]) for the glow: each kept
     * vertex keeps its pen-time, so the glow is revealed with the line.
     */
    private fun glow(segments: Int): Glow {
        val points = FloatList(256)
        val taus = FloatList(128)
        val strokes = ArrayList<Int>()
        val keep = BooleanArray(n)
        val stack = IntArray(n * 2 + 2)
        var start = 0
        while (start < segments) {
            var end = start
            while (end < segments && kinds[end] == kinds[start]) end++
            if (kinds[start] != Ink.LIFT) {
                // Points start..end (segments start until end).
                simplify(start, end, keep, stack)
                var first = taus.size
                for (i in start..end) {
                    if (!keep[i]) continue
                    points.add(xs[i], ys[i])
                    taus.add(tau[i])
                    if (taus.size - 1 - first == InkPath.STROKE_SEGMENTS) {
                        strokes += first
                        strokes += taus.size - 1
                        strokes += kinds[start].toInt()
                        first = taus.size - 1
                    }
                }
                if (taus.size - 1 > first) {
                    strokes += first
                    strokes += taus.size - 1
                    strokes += kinds[start].toInt()
                }
            }
            start = end
        }
        val p = points.toArray()
        return Glow(FloatArray(p.size / 2) { p[it * 2] }, FloatArray(p.size / 2) { p[it * 2 + 1] }, taus.toArray(), strokes.toIntArray())
    }

    private fun simplify(from: Int, to: Int, keep: BooleanArray, stack: IntArray) {
        for (i in from..to) keep[i] = false
        keep[from] = true
        keep[to] = true
        var top = 0
        stack[top++] = from
        stack[top++] = to
        val tolerance = InkPath.GLOW_TOLERANCE
        while (top > 0) {
            val b = stack[--top]
            val a = stack[--top]
            if (b - a < 2) continue
            val ax = xs[a]
            val ay = ys[a]
            val dx = xs[b] - ax
            val dy = ys[b] - ay
            val length = hypot(dx, dy)
            var worst = -1f
            var at = -1
            for (i in a + 1 until b) {
                val d = if (length < 1e-6f) hypot(xs[i] - ax, ys[i] - ay) else kotlin.math.abs((xs[i] - ax) * dy - (ys[i] - ay) * dx) / length
                if (d > worst) {
                    worst = d
                    at = i
                }
            }
            if (worst > tolerance) {
                keep[at] = true
                stack[top++] = a
                stack[top++] = at
                stack[top++] = at
                stack[top++] = b
            }
        }
    }
}
