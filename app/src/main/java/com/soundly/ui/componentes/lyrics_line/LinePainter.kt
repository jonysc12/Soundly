// Ported from AETHER (app.aether.ui.lyrics.line, originally PODIUM GPL-3.0)
// and adapted to draw transparently over any player backdrop without overlap beading.
package com.soundly.ui.componentes.lyrics_line

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Relative luminance/opacity levels of the Continuous line palette.
 * Drawn as opaque ink inside tightly bounded `saveLayerAlpha` passes so the line sits cleanly over
 * any player backdrop (AGSL shader, artwork mesh, light or dark surface) while overlapping segments
 * and self-crossings still never bead.
 */
internal object LineInk {
    val White = Color(0xFFFFFFFF)

    const val SETTLED_ALPHA = 0.46f
    const val HAIR_ALPHA = 0.30f
    const val SETTLED_HAIR_ALPHA = 0.16f
    const val FLOURISH_ALPHA = 0.74f
    const val SETTLED_FLOURISH_ALPHA = 0.34f
}

/**
 * Draws a [LineFrame] of a [LineComposition] onto a transparent canvas over the host player's
 * backdrop: calligraphic nib-pressure strokes, soft dual-color harmony, glistening wet-ink edge,
 * smooth zero-popping age fade, subtle floating ink motes, and a luminous nib tip.
 */
internal class LinePainter(
    private val density: Float,
    initialInk: Color = LineInk.White,
    initialAccent: Color = initialInk,
) {

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    // Not anti-aliased: drawn by the GPU, never rasterised on the render thread.
    private val glowPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val penGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var inkKey: Int = 0
    private var accentKey: Int = 0
    private var isLightInk: Boolean = true
    private var inkArgb: Int = 0
    private var glowTintArgb: Int = 0
    private var flourishTintArgb: Int = 0
    private var wetTintArgb: Int = 0
    private var flourishBeadArgb: Int = 0
    private var liftedPenArgb: Int = 0

    // Zero-allocation circular buffer of delicate fading ink motes shed softly behind the moving nib.
    private val moteX = FloatArray(MAX_MOTES)
    private val moteY = FloatArray(MAX_MOTES)
    private val moteVx = FloatArray(MAX_MOTES)
    private val moteVy = FloatArray(MAX_MOTES)
    private val moteAge = FloatArray(MAX_MOTES)
    private val moteLife = FloatArray(MAX_MOTES)
    private val moteSize = FloatArray(MAX_MOTES)
    private var moteHead = 0
    private var moteSeq = 0
    private var moteTravel = 0f
    private var lastPenX = Float.NaN
    private var lastPenY = Float.NaN
    private var lastSection = -1

    init {
        setInkColors(initialInk, initialAccent)
    }

    /** Updates the ink & accent colours without discarding cached glow paths. */
    fun setInkColor(ink: Color) {
        setInkColors(ink, ink)
    }

    fun setInkColors(ink: Color, accent: Color = ink) {
        val opaqueInk = ink.copy(alpha = 1f)
        val opaqueAccent = accent.copy(alpha = 1f)
        val nextInkKey = opaqueInk.toArgb()
        val nextAccentKey = opaqueAccent.toArgb()
        if (nextInkKey == inkKey && nextAccentKey == accentKey) return
        inkKey = nextInkKey
        accentKey = nextAccentKey

        isLightInk = opaqueInk.luminance() > 0.45f
        inkArgb = nextInkKey

        val glowTint = if (isLightInk) {
            lerp(opaqueInk, opaqueAccent, 0.42f)
        } else {
            lerp(opaqueAccent, opaqueInk, 0.22f)
        }
        val flourishTint = if (isLightInk) {
            lerp(opaqueInk, opaqueAccent, 0.22f)
        } else {
            lerp(opaqueInk, opaqueAccent, 0.28f)
        }
        val wetTint = if (isLightInk) {
            lerp(Color.White, opaqueAccent, 0.28f)
        } else {
            lerp(opaqueAccent, opaqueInk, 0.22f)
        }

        glowTintArgb = glowTint.toArgb()
        flourishTintArgb = flourishTint.toArgb()
        wetTintArgb = wetTint.toArgb()
        flourishBeadArgb = flourishTint.copy(alpha = LineInk.FLOURISH_ALPHA).toArgb()
        liftedPenArgb = opaqueInk.copy(alpha = 0.30f).toArgb()

        penGlow.shader = if (isLightInk) {
            RadialGradient(
                0f, 0f, GLOW_DP * density,
                intArrayOf(
                    Color.White.copy(alpha = 0.56f).toArgb(),
                    glowTint.copy(alpha = 0.24f).toArgb(),
                    opaqueAccent.copy(alpha = 0.06f).toArgb(),
                    0,
                ),
                floatArrayOf(0f, 0.34f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            RadialGradient(
                0f, 0f, GLOW_DP * density,
                intArrayOf(
                    opaqueAccent.copy(alpha = 0.32f).toArgb(),
                    opaqueAccent.copy(alpha = 0.10f).toArgb(),
                    0,
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }

    /** Clears transient pen motes (on track change or large seek). */
    fun resetMotes() {
        moteLife.fill(0f)
        moteTravel = 0f
        lastPenX = Float.NaN
        lastPenY = Float.NaN
    }

    /** Advances subtle ink motes without allocating. */
    fun stepMotes(dt: Float, frame: LineFrame, advancing: Boolean, reduced: Boolean) {
        if (dt <= 0f) return
        for (i in 0 until MAX_MOTES) {
            if (moteLife[i] > 0f) {
                moteAge[i] += dt
                if (moteAge[i] >= moteLife[i]) {
                    moteLife[i] = 0f
                } else {
                    moteX[i] += moteVx[i] * dt
                    moteY[i] += moteVy[i] * dt
                }
            }
        }
        if (reduced || !advancing || !frame.penDown) {
            lastPenX = frame.penX
            lastPenY = frame.penY
            lastSection = frame.section
            return
        }
        if (lastSection != frame.section || lastPenX.isNaN()) {
            lastPenX = frame.penX
            lastPenY = frame.penY
            lastSection = frame.section
            return
        }
        val d = hypot(frame.penX - lastPenX, frame.penY - lastPenY)
        lastPenX = frame.penX
        lastPenY = frame.penY
        if (d > 1.2f) {
            moteTravel = 0f
            return
        }
        moteTravel += d
        if (moteTravel >= MOTE_SPAWN_EM) {
            moteTravel -= MOTE_SPAWN_EM
            val idx = moteHead
            moteHead = (moteHead + 1) % MAX_MOTES
            val angle = (moteSeq * 2.39996f)
            moteSeq++
            moteX[idx] = frame.penX
            moteY[idx] = frame.penY
            moteVx[idx] = kotlin.math.cos(angle) * 0.14f
            moteVy[idx] = sin(angle) * 0.10f - 0.14f
            moteAge[idx] = 0f
            moteLife[idx] = 0.44f + (moteSeq % 3) * 0.07f
            moteSize[idx] = 0.9f + (moteSeq % 3) * 0.28f
        }
    }

    /** Draw counters for tests and diagnostics (the last frame). */
    var lastLineCalls = 0
        private set
    var lastSegments = 0
        private set
    var lastGlowSegments = 0
        private set

    /** One route's glow as platform paths: each glow stroke, and all of them together. */
    private class GlowPaths(val strokes: Array<Path>, val all: Path, val segments: Int)

    // A few routes' glow paths, least recently used out first (the composition keeps eight routes).
    private val glows = object : LinkedHashMap<InkPath, GlowPaths>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<InkPath, GlowPaths>?): Boolean = size > MAX_ROUTES
    }

    // The section being written: its finished glow strokes so far, and the one under the pen.
    private var growingOf: InkPath? = null
    private var growingStrokes = 0
    private var growingSegments = 0
    private val growing = Path()
    private val underPen = Path()
    private var underPenOn = false

    /** Makes [path]'s glow paths ahead of drawing it; any thread. */
    fun prepare(path: InkPath) {
        if (synchronized(glows) { glows.containsKey(path) }) return
        val built = build(path)
        synchronized(glows) { if (!glows.containsKey(path)) glows[path] = built }
    }

    private fun glowOf(path: InkPath): GlowPaths =
        synchronized(glows) { glows[path] } ?: build(path).also { synchronized(glows) { glows[path] = it } }

    private fun build(p: InkPath): GlowPaths {
        val gs = p.glowStrokes
        var segments = 0
        val strokes = Array(gs.size / 3) { k ->
            segments += gs[k * 3 + 1] - gs[k * 3]
            Path().apply {
                moveTo(p.glowXs[gs[k * 3]], p.glowYs[gs[k * 3]])
                for (i in gs[k * 3] + 1..gs[k * 3 + 1]) lineTo(p.glowXs[i], p.glowYs[i])
            }
        }
        val all = Path()
        for (g in strokes) all.addPath(g)
        return GlowPaths(strokes, all, segments)
    }

    /**
     * Brings the glow of the section being written up to [reveal]: finished glow strokes join the
     * growing path (all of them again after a step back), and the one under the pen is rebuilt.
     */
    private fun advance(path: InkPath, reveal: Float) {
        val glow = glowOf(path)
        val gs = path.glowStrokes
        val gt = path.glowTau
        if (growingOf !== path || (growingStrokes > 0 && gt[gs[(growingStrokes - 1) * 3 + 1]] > reveal)) {
            growingOf = path
            growingStrokes = 0
            growingSegments = 0
            growing.rewind()
        }
        val n = gs.size / 3
        while (growingStrokes < n && gt[gs[growingStrokes * 3 + 1]] <= reveal) {
            growing.addPath(glow.strokes[growingStrokes])
            growingSegments += gs[growingStrokes * 3 + 1] - gs[growingStrokes * 3]
            growingStrokes++
        }
        underPenOn = false
        if (growingStrokes < n) {
            val a = gs[growingStrokes * 3]
            val b = gs[growingStrokes * 3 + 1]
            if (gt[a] < reveal) {
                underPen.rewind()
                underPen.moveTo(path.glowXs[a], path.glowYs[a])
                var i = a + 1
                while (i <= b && gt[i] <= reveal) {
                    underPen.lineTo(path.glowXs[i], path.glowYs[i])
                    i++
                }
                underPen.lineTo(path.xAt(reveal), path.yAt(reveal))
                underPenOn = true
            }
        }
    }

    fun draw(
        canvas: Canvas,
        widthPx: Float,
        heightPx: Float,
        composition: LineComposition,
        frame: LineFrame,
        reduced: Boolean,
        zoom: Float = 1f,
    ) {
        lastLineCalls = 0
        lastSegments = 0
        lastGlowSegments = 0
        val scale = widthPx / composition.viewWidth
        val viewH = heightPx / scale
        val left = frame.cameraX - composition.viewWidth / 2f
        val top = frame.cameraY - viewH / 2f
        val swell = if (reduced) 0f else frame.swell.coerceIn(0f, 1f)
        val totalScale = (if (swell > 0f) 1f + SWELL_SCALE * swell else 1f) * zoom.coerceIn(0.85f, 1.15f)
        canvas.save()
        canvas.clipRect(0f, 0f, widthPx, heightPx)
        if (totalScale != 1f) {
            canvas.scale(totalScale, totalScale, widthPx / 2f, heightPx / 2f)
        }
        canvas.scale(scale, scale)
        canvas.translate(-left, -top)
        val px = 1f / scale // one pixel in em
        val sections = composition.sections
        val s = frame.section
        val sLen = sections[s].length
        val sectionProgress = if (sLen > 0f) (frame.tau / sLen).coerceIn(0f, 1f) else 1f

        // The phrase being written (or last written): full ink; earlier phrases melt softly away.
        var currentPhrase = -1
        for (i in s downTo 0) if (sections[i].kind == SectionKind.PHRASE && (i < s || frame.tau > 0f)) {
            currentPhrase = i
            break
        }
        val right = left + composition.viewWidth
        val bottom = top + viewH
        val margin = 0.55f
        val first = maxOf(0, s - LOOKBACK)
        var visible = 0
        for (i in first..s) {
            val section = sections[i]
            if (section.maxX < left - margin || section.minX > right + margin || section.maxY < top - margin || section.minY > bottom + margin) continue
            visible = visible or (1 shl (s - i))
        }

        // The section being written, up to the pen (whether or not it is in view: it is where the pen is).
        advance(composition.geometry(s).path, frame.tau)
        val glowPad = LETTER_DP * GLOW_WIDTHS[0] * density * px
        val strokePad = LETTER_DP * density * px * 1.6f
        val boost = 1f + GLOW_SWELL * swell
        val glowThemeGain = if (isLightInk) 1f else LIGHT_THEME_GLOW_GAIN

        // Soft tinted glow layers first, outer then inner.
        for (layer in (if (reduced) GLOW_LAYERS - 1 else 0) until GLOW_LAYERS) {
            for (i in first..s) {
                if (visible and (1 shl (s - i)) == 0) continue
                val sec = sections[i]
                val phrase = sec.kind == SectionKind.PHRASE
                val ageGain = sectionAgeAlpha(i, s, sectionProgress, currentPhrase)
                if (ageGain <= 0.01f) continue
                val bLeft = maxOf(left - margin, sec.minX - glowPad)
                val bTop = maxOf(top - margin, sec.minY - glowPad)
                val bRight = minOf(right + margin, sec.maxX + glowPad)
                val bBottom = minOf(bottom + margin, sec.maxY + glowPad)
                if (bRight <= bLeft || bBottom <= bTop) continue
                drawGlow(
                    canvas, composition.geometry(i).path, i == s, phrase,
                    ageGain, layer, boost * glowThemeGain, px, bLeft, bTop, bRight, bBottom,
                )
            }
        }

        // Inked paths with smooth age falloff so older lines fade peacefully without popping.
        for (i in first..s) {
            if (visible and (1 shl (s - i)) == 0) continue
            val sec = sections[i]
            val ageGain = sectionAgeAlpha(i, s, sectionProgress, currentPhrase)
            if (ageGain <= 0.01f) continue
            val geometry = composition.geometry(i)
            val reveal = if (i < s) Float.MAX_VALUE else frame.tau
            val bLeft = maxOf(left - margin, sec.minX - strokePad)
            val bTop = maxOf(top - margin, sec.minY - strokePad)
            val bRight = minOf(right + margin, sec.maxX + strokePad)
            val bBottom = minOf(bottom + margin, sec.maxY + strokePad)
            if (bRight > bLeft && bBottom > bTop) {
                drawPath(canvas, geometry.path, reveal, ageGain, i == currentPhrase, i >= s - 1, px, bLeft, bTop, bRight, bBottom)
            }
            if ((i == s || i == s - 1) && ageGain > 0.1f) drawBeads(canvas, geometry, reveal, ageGain, px)
        }

        val section = sections[s]
        val geometry = composition.geometry(s)
        if (!reduced) {
            drawGlints(canvas, geometry, frame.tau, px)
            if (section.kind != SectionKind.PHRASE && s > 0 && sections[s - 1].kind == SectionKind.PHRASE && frame.tau < SHIMMER_SPAN) {
                drawShimmer(canvas, composition.geometry(s - 1), frame.tau / SHIMMER_SPAN, px)
            }
            drawMotes(canvas, px)
        }
        if (frame.penDown || (frame.tau > 0f && frame.tau < section.length)) {
            drawPen(canvas, geometry.path, frame, reduced, swell, px)
        }
        canvas.restore()
    }

    /** Continuous fade factor (`0f..1f`) by section age so old verses melt smoothly out of view. */
    private fun sectionAgeAlpha(i: Int, s: Int, sectionProgress: Float, currentPhrase: Int): Float {
        if (i == s) return 1f
        if (i == currentPhrase && s == currentPhrase + 1) {
            val settle = (sectionProgress / 0.78f).coerceIn(0f, 1f)
            val eased = settle * settle * (3f - 2f * settle)
            return 1f - 0.44f * eased
        }
        val dist = (s - i) + sectionProgress
        return when {
            dist <= 1.2f -> 0.84f
            dist <= 2.0f -> 0.84f - (dist - 1.2f) / 0.8f * 0.28f // 0.84 -> 0.56
            dist <= 4.0f -> 0.56f - (dist - 2.0f) / 2.0f * 0.30f // 0.56 -> 0.26
            dist <= 6.8f -> (0.26f * (1f - (dist - 4.0f) / 2.8f)).coerceAtLeast(0f) // 0.26 -> 0.0
            else -> 0f
        }
    }

    /**
     * One glow [layer] (0 the outermost) of [path], brightened by [boost]: drawn with opaque
     * [glowTintArgb] inside a tightly bounded `saveLayerAlpha` so the halo blends smoothly over any
     * backdrop without beading.
     */
    private fun drawGlow(
        canvas: Canvas,
        path: InkPath,
        writing: Boolean,
        phrase: Boolean,
        ageGain: Float,
        layer: Int,
        boost: Float,
        px: Float,
        bLeft: Float,
        bTop: Float,
        bRight: Float,
        bBottom: Float,
    ) {
        if (path.glowStrokes.isEmpty()) return
        if (writing && growing.isEmpty && !underPenOn) return
        val presence = (0.35f + 0.65f * ageGain) * (if (phrase) 1f else FLOURISH_GLOW)
        val alpha = (GLOW_LIGHT[layer] * boost * presence).coerceIn(0f, 1f)
        val alphaInt = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        if (alphaInt == 0) return

        glowPaint.strokeWidth = (if (phrase) LETTER_DP else FLOURISH_DP) * density * px * GLOW_WIDTHS[layer]
        glowPaint.color = glowTintArgb
        val save = canvas.saveLayerAlpha(bLeft, bTop, bRight, bBottom, alphaInt)
        if (!writing) {
            val glow = glowOf(path)
            canvas.drawPath(glow.all, glowPaint)
            lastLineCalls++
            lastGlowSegments += glow.segments
        } else {
            if (!growing.isEmpty) {
                canvas.drawPath(growing, glowPaint)
                lastLineCalls++
                lastGlowSegments += growingSegments
            }
            if (underPenOn) {
                canvas.drawPath(underPen, glowPaint)
                lastLineCalls++
            }
        }
        canvas.restoreToCount(save)
    }

    private fun drawPath(
        canvas: Canvas,
        path: InkPath,
        reveal: Float,
        ageGain: Float,
        current: Boolean,
        recent: Boolean,
        px: Float,
        bLeft: Float,
        bTop: Float,
        bRight: Float,
        bBottom: Float,
    ) {
        if (path.count < 2) return
        val full = reveal >= path.length
        val segment = if (full) path.segments else path.segmentAt(reveal)
        val fraction = if (full) 0f else path.fractionIn(segment, reveal)
        val runs = path.runs

        var kindMask = 0
        var r = 0
        while (r < runs.size) {
            val start = runs[r]
            val kind = runs[r + 2].toByte()
            r += 3
            if (start >= segment && !(start == segment && fraction > 0f)) break
            if (kind != Ink.LIFT) kindMask = kindMask or (1 shl kind.toInt())
        }
        if (kindMask == 0) return

        // Draw quieter hairlines first, then flourishes, then primary calligraphic lettering on top.
        if (kindMask and (1 shl Ink.HAIR.toInt()) != 0) {
            val base = if (current) LineInk.HAIR_ALPHA else LineInk.SETTLED_HAIR_ALPHA * 1.4f
            drawKindRuns(canvas, path, segment, fraction, Ink.HAIR, HAIR_DP * density * px, null, inkArgb, base * ageGain, bLeft, bTop, bRight, bBottom)
        }
        if (kindMask and (1 shl Ink.FLOURISH.toInt()) != 0) {
            val base = if (recent) LineInk.FLOURISH_ALPHA else LineInk.SETTLED_FLOURISH_ALPHA * 1.5f
            drawKindRuns(canvas, path, segment, fraction, Ink.FLOURISH, FLOURISH_DP * density * px, FLOURISH_TIERS, flourishTintArgb, base * ageGain, bLeft, bTop, bRight, bBottom)
        }
        if (kindMask and (1 shl Ink.LETTER.toInt()) != 0) {
            drawKindRuns(canvas, path, segment, fraction, Ink.LETTER, LETTER_DP * density * px, LETTER_TIERS, inkArgb, ageGain, bLeft, bTop, bRight, bBottom)
        }
    }

    private fun drawKindRuns(
        canvas: Canvas,
        path: InkPath,
        segment: Int,
        fraction: Float,
        targetKind: Byte,
        baseWidthPx: Float,
        tierTable: FloatArray?,
        colorArgb: Int,
        alpha: Float,
        bLeft: Float,
        bTop: Float,
        bRight: Float,
        bBottom: Float,
    ) {
        val alphaInt = (alpha * 255f + 0.5f).toInt().coerceIn(0, 255)
        if (alphaInt == 0) return
        val needsLayer = alphaInt < 255
        val save = if (needsLayer) canvas.saveLayerAlpha(bLeft, bTop, bRight, bBottom, alphaInt) else -1
        stroke.color = colorArgb
        val runs = path.runs
        val weights = path.runWeights
        var r = 0
        var runIdx = 0
        while (r < runs.size) {
            val start = runs[r]
            val end = runs[r + 1]
            val kind = runs[r + 2].toByte()
            r += 3
            val tier = if (runIdx < weights.size) weights[runIdx].toInt() else InkPath.NEUTRAL_WEIGHT_TIER.toInt()
            runIdx++
            if (start >= segment && !(start == segment && fraction > 0f)) break
            if (kind != targetKind) continue
            val mult = if (tierTable != null) tierTable[tier.coerceIn(0, tierTable.lastIndex)] else 1f
            stroke.strokeWidth = baseWidthPx * mult
            val whole = minOf(end, segment) - start
            if (whole > 0) {
                canvas.drawLines(path.lines, start * 4, whole * 4, stroke)
                lastLineCalls++
                lastSegments += whole
            }
            if (segment in start until end && fraction > 0f) {
                val i = segment * 4
                val l = path.lines
                canvas.drawLine(l[i], l[i + 1], l[i] + (l[i + 2] - l[i]) * fraction, l[i + 1] + (l[i + 3] - l[i + 1]) * fraction, stroke)
                lastLineCalls++
            }
        }
        if (needsLayer) canvas.restoreToCount(save)
    }

    /** Beat dots: lit as the pen passes; the latest one brightest. */
    private fun drawBeads(canvas: Canvas, geometry: SectionGeometry, reveal: Float, ageGain: Float, px: Float) {
        val b = geometry.beads
        var latest = -1
        for (i in 0 until b.size / 3) if (b[i * 3] <= reveal) latest = i
        for (i in 0..latest) {
            val isFresh = i == latest && reveal - b[i * 3] < BEAD_SPAN
            val col = if (isFresh) wetTintArgb else flourishBeadArgb
            val a = (((col ushr 24) / 255f) * ageGain * 255f + 0.5f).toInt().coerceIn(0, 255)
            fill.color = (a shl 24) or (col and 0x00FFFFFF)
            val rad = BEAD_DP * (if (isFresh) 1.25f else 1f) * density * px
            canvas.drawCircle(b[i * 3 + 1], b[i * 3 + 2], rad, fill)
        }
    }

    /** Where a motif crosses itself, a short glint as the pen closes the crossing. */
    private fun drawGlints(canvas: Canvas, geometry: SectionGeometry, reveal: Float, px: Float) {
        val g = geometry.glints
        for (i in 0 until g.size / 3) {
            val age = reveal - g[i * 3]
            if (age < 0f || age > GLINT_SPAN) continue
            val k = 1f - age / GLINT_SPAN
            val r = GLINT_DP * density * px * (0.4f + 0.6f * k)
            val a = (k * (if (isLightInk) 0.78f else 0.52f) * 255f).toInt().coerceIn(0, 255)
            stroke.color = (a shl 24) or (wetTintArgb and 0x00FFFFFF)
            stroke.strokeWidth = HAIR_DP * density * px
            val x = g[i * 3 + 1]
            val y = g[i * 3 + 2]
            canvas.drawLine(x - r, y, x + r, y, stroke)
            canvas.drawLine(x, y - r, x, y + r, stroke)
            fill.color = (a shl 24) or (inkArgb and 0x00FFFFFF)
            canvas.drawCircle(x, y, BEAD_DP * density * px * k, fill)
            lastLineCalls += 2
        }
    }

    /** Soft luminous liquid-light wave travelling across the phrase's final word on completion. */
    private fun drawShimmer(canvas: Canvas, phrase: SectionGeometry, progress: Float, px: Float) {
        val path = phrase.path
        if (path.count < 2 || phrase.wordTaus.isEmpty()) return
        val from = phrase.wordTaus.last()
        val head = from + (path.length - from + SHIMMER_WINDOW) * progress
        val sheenAlpha = (sin(progress * Math.PI).toFloat() * (if (isLightInk) 0.36f else 0.24f) * 255f)
            .toInt().coerceIn(0, 255)
        if (sheenAlpha == 0) return
        val col = (sheenAlpha shl 24) or (wetTintArgb and 0x00FFFFFF)
        drawWindow(canvas, path, head - SHIMMER_WINDOW, head, col, LETTER_DP * 1.48f * density * px, Ink.LETTER)
    }

    private fun drawMotes(canvas: Canvas, px: Float) {
        val baseRgb = wetTintArgb and 0x00FFFFFF
        val peakAlpha = if (isLightInk) 0.44f else 0.30f
        for (i in 0 until MAX_MOTES) {
            val life = moteLife[i]
            if (life <= 0f) continue
            val t = (moteAge[i] / life).coerceIn(0f, 1f)
            val fade = (1f - t) * (1f - t)
            val a = (fade * peakAlpha * 255f).toInt().coerceIn(0, 255)
            if (a <= 1) continue
            fill.color = (a shl 24) or baseRgb
            val r = moteSize[i] * (0.55f + 0.45f * (1f - t)) * density * px
            canvas.drawCircle(moteX[i], moteY[i], r, fill)
        }
    }

    private fun drawPen(canvas: Canvas, path: InkPath, frame: LineFrame, reduced: Boolean, swell: Float, px: Float) {
        // Fresh glistening wet-ink sheen tapering softly behind the nib.
        if (!reduced && frame.penDown && frame.tau > 0f) {
            val baseRgb = wetTintArgb and 0x00FFFFFF
            val w1 = ((if (isLightInk) 0.16f else 0.14f) * 255f).toInt()
            val w2 = ((if (isLightInk) 0.28f else 0.22f) * 255f).toInt()
            val w3 = ((if (isLightInk) 0.44f else 0.34f) * 255f).toInt()
            drawWindow(canvas, path, frame.tau - WET_SPAN, frame.tau - WET_SPAN * 0.45f, (w1 shl 24) or baseRgb, LETTER_DP * 1.18f * density * px, null)
            drawWindow(canvas, path, frame.tau - WET_SPAN * 0.45f, frame.tau - WET_SPAN * 0.16f, (w2 shl 24) or baseRgb, LETTER_DP * 1.28f * density * px, null)
            drawWindow(canvas, path, frame.tau - WET_SPAN * 0.16f, frame.tau, (w3 shl 24) or baseRgb, LETTER_DP * 1.38f * density * px, null)
        }

        val liftScale = if (frame.penDown) 1f else 0.40f
        if (!reduced) {
            canvas.save()
            canvas.translate(frame.penX, frame.penY)
            val bloom = (1f + PEN_SWELL * swell) * liftScale
            canvas.scale(px * bloom, px * bloom)
            canvas.drawCircle(0f, 0f, GLOW_DP * density, penGlow)
            // Dainty 4-point specular nib flare only while writing on paper.
            if (frame.penDown) {
                val glintRgb = (if (isLightInk) 0x00FFFFFF else (wetTintArgb and 0x00FFFFFF))
                val glintA = ((if (isLightInk) 0.42f else 0.28f) * 255f).toInt()
                stroke.color = (glintA shl 24) or glintRgb
                stroke.strokeWidth = 0.9f * density
                val arm = NIB_GLINT_DP * density
                canvas.drawLine(-arm, 0f, arm, 0f, stroke)
                canvas.drawLine(0f, -arm, 0f, arm, stroke)
            }
            canvas.restore()
        }
        fill.color = if (frame.penDown) inkArgb else liftedPenArgb
        canvas.drawCircle(frame.penX, frame.penY, PEN_DP * liftScale * density * px, fill)
        if (!reduced && frame.penDown) {
            fill.color = if (isLightInk) 0xFFFFFFFF.toInt() else wetTintArgb
            canvas.drawCircle(frame.penX, frame.penY, PEN_DP * 0.50f * density * px, fill)
        }
    }

    /** The inked segments of [path] between pen-times [from] and [to], in [color]. */
    private fun drawWindow(canvas: Canvas, path: InkPath, from: Float, to: Float, color: Int, width: Float, only: Byte?) {
        if (path.count < 2 || to <= 0f || to <= from) return
        stroke.color = color
        stroke.strokeWidth = width
        val a = path.segmentAt(from.coerceAtLeast(0f))
        val b = path.segmentAt(to.coerceAtMost(path.length))
        val l = path.lines
        for (i in a..b) {
            val kind = path.kinds[i]
            if (kind == Ink.LIFT || (only != null && kind != only)) continue
            val f0 = if (i == a) path.fractionIn(i, from) else 0f
            val f1 = if (i == b) path.fractionIn(i, to) else 1f
            if (f1 <= f0) continue
            val k = i * 4
            val dx = l[k + 2] - l[k]
            val dy = l[k + 3] - l[k + 1]
            canvas.drawLine(l[k] + dx * f0, l[k + 1] + dy * f0, l[k] + dx * f1, l[k + 1] + dy * f1, stroke)
            lastLineCalls++
        }
    }

    companion object {
        /** Sections before the pen's that may still be in view (smoothly faded to zero at edge). */
        const val LOOKBACK = 6

        /** Routes whose glow paths are kept. */
        private const val MAX_ROUTES = 14
        private const val MAX_MOTES = 16
        private const val MOTE_SPAWN_EM = 0.38f

        // Refined fountain-pen base stroke widths and calligraphic contrast tables.
        const val LETTER_DP = 2.35f
        const val FLOURISH_DP = 1.65f
        const val HAIR_DP = 1.15f
        const val PEN_DP = 2.45f
        const val GLOW_DP = 15f
        const val NIB_GLINT_DP = 5.4f
        const val BEAD_DP = 1.9f
        const val GLINT_DP = 5.2f

        private val LETTER_TIERS = floatArrayOf(0.70f, 0.80f, 0.90f, 1.00f, 1.11f, 1.22f, 1.33f)
        private val FLOURISH_TIERS = floatArrayOf(0.68f, 0.78f, 0.88f, 0.98f, 1.08f, 1.18f, 1.26f)

        const val GLOW_LAYERS = 2
        private val GLOW_WIDTHS = floatArrayOf(4.6f, 2.2f)
        private val GLOW_LIGHT = floatArrayOf(0.058f, 0.145f)
        private const val LIGHT_THEME_GLOW_GAIN = 0.36f

        /** Written phrases glow softly as they recede. */
        const val SETTLED_GLOW = 0.52f
        const val FLOURISH_GLOW = 0.82f

        /** Subtle breathing swell on phrase onsets and held notes. */
        const val SWELL_SCALE = 0.012f
        const val GLOW_SWELL = 0.55f
        const val PEN_SWELL = 0.28f

        /** Pen-time spans (em) of the liquid-ink & sparkle accents. */
        const val WET_SPAN = 0.85f
        const val GLINT_SPAN = 0.9f
        const val BEAD_SPAN = 0.7f
        const val SHIMMER_SPAN = 1.4f
        const val SHIMMER_WINDOW = 0.52f
    }
}
