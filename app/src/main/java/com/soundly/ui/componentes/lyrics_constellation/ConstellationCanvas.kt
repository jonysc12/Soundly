// Soundly Celestial Constellations engine: ported from AETHER's Constellations.kt (GPL-3.0)
// and extended with transparent theme-aware rendering (no black background), chromatic artwork
// starlight, 3-layer parallax sky & ambient shooting stars, curved inter-constellation comet
// leaps, active-star astrolabe rings, held-note harmonic pulse, interactive tap-to-seek ripples,
// translation float, and a Harmonic Celestial Orrery for instrumentals & long interludes.
package com.soundly.ui.componentes.lyrics_constellation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.lyrics_line.LineClock
import com.soundly.ui.componentes.lyrics_line.LineInputLine
import com.soundly.ui.componentes.lyrics_line.LineInputWord
import com.soundly.ui.componentes.lyrics_line.LineWordTiming
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import com.soundly.ui.componentes.lyrics_line.rememberSystemReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---- Exact AETHER fluid springs + Soundly comet spring ----
private val CameraSpring = FluidSpring(1.15f, 0.78f)
private val ZoomSpring = FluidSpring(0.70f, 0.82f)
private val PopSpring = FluidSpring(0.52f, 0.62f)
private val BloomSpring = FluidSpring(0.38f, 0.82f)
private val FadeSpring = FluidSpring(0.34f, 1.0f)
private val DrawSpring = FluidSpring(0.50f, 1.0f)
private val DimSpring = FluidSpring(0.95f, 1.0f)
private val CometSpring = FluidSpring(0.72f, 0.92f)

private const val PAUSED_POLL_MS = 100L
private const val COMET_DURATION_MS = 780L
private const val ARRIVAL_RIPPLE_MS = 560L
private const val TAP_RIPPLE_DURATION_S = 0.85f

/** Multi-depth parallax sky dust particle. */
private class SkyDust(
    val x: Float,
    val y: Float,
    val radius: Float,
    val alpha: Float,
    val phase: Float,
    val parallax: Float,
    val tinted: Boolean,
)

/** Expanding celestial shockwave spawned when the listener taps a star to seek. */
private class TapRipple(val skyAt: Offset, val startedSec: Float)

/** Shared mutable snapshot updated by the frame loop and read inside pointer hit-testing. */
private class CameraSnapshot {
    var cam: Offset = Offset.Zero
    var zoom: Float = 1f
    var focus: Offset = Offset.Zero
    var timeMs: Long = 0L
    var seconds: Float = 0f
}

/**
 * Core Celestial Constellations canvas. Renders transparently over whatever backdrop the host
 * player provides (AGSL shader, artwork mesh, tinted card, acrylic video pane, or Material surface).
 */
@Composable
internal fun ConstellationsCanvas(
    input: ConstellationInput,
    trackKey: String,
    positionNow: () -> Long,
    advancing: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    active: Boolean = true,
    compact: Boolean = false,
    reduced: Boolean = rememberSystemReduceMotion(),
    onSeek: ((Long) -> Unit)? = null,
    onBackgroundTap: (() -> Unit)? = null,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val isAdvancing by rememberUpdatedState(advancing)
    val isReduced by rememberUpdatedState(reduced)
    val positionProvider by rememberUpdatedState(positionNow)
    val seekCallback by rememberUpdatedState(onSeek)
    val bgTapCallback by rememberUpdatedState(onBackgroundTap)

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        if (w <= 1f || h <= 1f) return@BoxWithConstraints

        val isNarrow = compact || w < with(density) { 330.dp.toPx() } || h < with(density) { 290.dp.toPx() }
        val figures = remember(input, trackKey, w, h, isNarrow) {
            SoundlyConstellationAdapter.chartConstellations(input, trackKey, w, h, compact = isNarrow)
        }
        val latestFigures by rememberUpdatedState(figures)
        val latestInput by rememberUpdatedState(input)
        val viewportW by rememberUpdatedState(w)
        val viewportH by rememberUpdatedState(h)
        val narrowViewport by rememberUpdatedState(isNarrow)
        val sprites = remember(density, inkColor, accentColor) {
            makeConstellationSprites(density, inkColor, accentColor)
        }
        val isLightInk = sprites.isLightInk
        val starAccent = remember(inkColor, accentColor, isLightInk) {
            val ink = inkColor.copy(alpha = 1f)
            val acc = accentColor.copy(alpha = 1f)
            if (isLightInk) lerp(acc, Color.White, 0.36f) else lerp(acc, ink, 0.35f)
        }

        // 3-depth parallax sky dust (far pinpoints, mid stars, subtle foreground gleam).
        val dust = remember(w, h, isNarrow, trackKey) {
            val count = if (isNarrow) 76 else 132
            val rnd = Random(trackKey.hashCode() * 31 + 2026)
            List(count) { idx ->
                val tier = idx % 10
                val parallax = when {
                    tier < 5 -> 0.10f
                    tier < 8 -> 0.25f
                    else -> 0.46f
                }
                val baseRadius = when {
                    tier < 5 -> 0.55f + rnd.nextFloat() * 0.55f
                    tier < 8 -> 0.85f + rnd.nextFloat() * 0.85f
                    else -> 1.35f + rnd.nextFloat() * 1.15f
                }
                val baseAlpha = when {
                    tier < 5 -> 0.10f + rnd.nextFloat() * 0.18f
                    tier < 8 -> 0.16f + rnd.nextFloat() * 0.24f
                    else -> 0.12f + rnd.nextFloat() * 0.22f
                }
                SkyDust(
                    x = rnd.nextFloat() * w,
                    y = rnd.nextFloat() * h,
                    radius = baseRadius * density.density * 0.55f,
                    alpha = baseAlpha,
                    phase = rnd.nextFloat() * (2f * PI.toFloat()),
                    parallax = parallax,
                    tinted = rnd.nextFloat() < 0.38f,
                )
            }
        }

        val bigFontSize = if (isNarrow) 23.sp else 33.sp
        val bigLineHeight = if (isNarrow) 27.sp else 37.sp
        val smallFontSize = if (isNarrow) 9.5.sp else 10.5.sp
        val translationFontSize = if (isNarrow) 12.sp else 14.sp

        val bigStyle = remember(bigFontSize, bigLineHeight) {
            TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.W500,
                fontSize = bigFontSize,
                lineHeight = bigLineHeight,
            )
        }
        val smallStyle = remember(smallFontSize) {
            TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.W500,
                fontSize = smallFontSize,
                lineHeight = (smallFontSize.value + 3f).sp,
            )
        }
        val translationStyle = remember(translationFontSize) {
            TextStyle(
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Normal,
                fontSize = translationFontSize,
                lineHeight = (translationFontSize.value + 4f).sp,
            )
        }

        // Key physics, camera, clock, and label caches on lyric identity rather than recomputed
        // `figures` or viewport height `h`, so toggling player controls / translations or resizing
        // never snaps the camera back to line 0 or restarts the clock.
        val labels = remember(trackKey, input.lines, bigStyle, smallStyle, density) {
            HashMap<String, TextLayoutResult>()
        }
        val translationLayouts = remember(trackKey, input.lines, input.translations, translationStyle, w, density) {
            HashMap<Int, TextLayoutResult>()
        }
        val lineClock = remember(trackKey, input.lines, input.isInstrumental) { LineClock() }
        val zoom = remember(trackKey, input.lines, input.isInstrumental) {
            FluidValue(1f, ZoomSpring, unit = 1f / 400f)
        }
        val orreryFade = remember(trackKey, input.lines, input.isInstrumental) {
            FluidValue(if (input.isInstrumental) 1f else 0f, FadeSpring, unit = 1f / 200f)
        }
        val snapshot = remember(trackKey, input.lines, input.isInstrumental) { CameraSnapshot() }
        val tapRipples = remember(trackKey, input.lines, input.isInstrumental) { ArrayList<TapRipple>(4) }

        var frame by remember(trackKey, input.lines, input.isInstrumental) { mutableLongStateOf(0L) }
        var seconds by remember(trackKey, input.lines, input.isInstrumental) { mutableFloatStateOf(0f) }
        var clockMs by remember(trackKey, input.lines, input.isInstrumental) { mutableLongStateOf(positionProvider()) }
        val camera = remember(trackKey, input.lines, input.isInstrumental) {
            val initialIdx = figures.indexOfLast { it.startMs <= clockMs }.coerceAtLeast(0)
            FluidPoint(figures.getOrNull(initialIdx)?.centre ?: Offset.Zero, CameraSpring)
        }

        LaunchedEffect(trackKey, input.lines, input.isInstrumental, active) {
            if (!active) return@LaunchedEffect
            lineClock.reset()
            val resumePos = positionProvider()
            clockMs = resumePos
            val initialFigs = latestFigures
            val resumeIdx = initialFigs.indexOfLast { it.startMs <= resumePos }.coerceAtLeast(0)
            initialFigs.getOrNull(resumeIdx)?.centre?.let { camera.snap(it) }
            var measuredUpTo = -1
            var measuredFiguresRef: List<ConstellationFigure>? = null
            var measuredTranslationsRef: List<String?>? = null
            var lastNanos = -1L
            while (isActive) {
                val now = withFrameNanos { it }
                val dt = if (lastNanos < 0L) 1f / 60f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
                lastNanos = now
                val advancingNow = isAdvancing
                val reducedNow = isReduced
                val currentFigures = latestFigures
                val currentInput = latestInput
                val curW = viewportW
                val curH = viewportH
                val curNarrow = narrowViewport
                val at = lineClock.update(now, positionProvider(), advancingNow).toLong()
                clockMs = at
                if (advancingNow || tapRipples.isNotEmpty() || currentInput.isInstrumental) {
                    seconds += dt
                }
                // Prune expired tap ripples.
                if (tapRipples.isNotEmpty()) {
                    var idx = tapRipples.lastIndex
                    while (idx >= 0) {
                        if (seconds - tapRipples[idx].startedSec > TAP_RIPPLE_DURATION_S) {
                            tapRipples.removeAt(idx)
                        }
                        idx--
                    }
                }

                val current = currentFigures.indexOfLast { it.startMs <= at }
                val targetIndex = current.coerceAtLeast(0)

                // Pre-measure active & next constellation labels off the drawing phase.
                val needsMeasure = (
                    targetIndex != measuredUpTo ||
                        currentFigures !== measuredFiguresRef ||
                        currentInput.translations !== measuredTranslationsRef
                    ) && currentFigures.isNotEmpty()
                if (needsMeasure) {
                    measuredUpTo = targetIndex
                    measuredFiguresRef = currentFigures
                    measuredTranslationsRef = currentInput.translations
                    val maxWidthPx = (curW * 0.82f).toInt().coerceAtLeast(100)
                    for (fi in targetIndex..min(targetIndex + 1, currentFigures.lastIndex)) {
                        val fig = currentFigures[fi]
                        fig.stars.forEach { star ->
                            cachedLabel(measurer, labels, star.word, bigStyle, smallStyle, big = true, density = density)
                            cachedLabel(measurer, labels, star.reading, bigStyle, smallStyle, big = false, density = density)
                        }
                        fig.translation?.let { tr ->
                            translationLayouts.getOrPut(fi) {
                                measurer.measure(
                                    text = tr,
                                    style = translationStyle,
                                    overflow = TextOverflow.Ellipsis,
                                    maxLines = 2,
                                    constraints = Constraints(maxWidth = maxWidthPx),
                                    density = density,
                                )
                            }
                        }
                    }
                }

                // Determine whether we are in an instrumental track or long interlude.
                val interlude = SoundlyConstellationAdapter.interludeState(
                    figures = currentFigures,
                    isInstrumental = currentInput.isInstrumental,
                    atMs = at,
                )
                orreryFade.retarget(if (interlude.inInterlude) 1f else 0f)
                orreryFade.step(dt)

                val target = currentFigures.getOrNull(targetIndex)?.centre ?: Offset.Zero
                if (reducedNow) {
                    camera.snap(target)
                    zoom.snap(1f)
                } else {
                    camera.retarget(target)
                    camera.step(dt)
                    val speed = hypot(camera.velocity.x, camera.velocity.y)
                    zoom.retarget(1f - (speed / (curW * 3.1f)).coerceIn(0f, 0.14f))
                    zoom.step(dt)
                }

                snapshot.cam = camera.value
                snapshot.zoom = zoom.value
                snapshot.focus = Offset(curW / 2f, curH * if (curNarrow) 0.52f else 0.48f)
                snapshot.timeMs = at
                snapshot.seconds = seconds

                frame++

                val cameraSettled = reducedNow || (hypot(camera.velocity.x, camera.velocity.y) < 1f && zoom.resting)
                if (!advancingNow && cameraSettled && orreryFade.resting && tapRipples.isEmpty() && !currentInput.isInstrumental) {
                    delay(PAUSED_POLL_MS)
                }
            }
        }

        val tapModifier = if (onSeek != null || onBackgroundTap != null) {
            Modifier.pointerInput(trackKey, input.lines, input.isInstrumental, density) {
                val hitRadiusPx = 38.dp.toPx()
                detectTapGestures { tapOffset ->
                    val seek = seekCallback
                    val tapFigures = latestFigures
                    if (seek != null && tapFigures.isNotEmpty()) {
                        val cam = snapshot.cam
                        val k = snapshot.zoom.coerceAtLeast(0.5f)
                        val focus = snapshot.focus
                        val skyTap = (tapOffset - focus) / k + cam
                        val t = snapshot.timeMs
                        val current = tapFigures.indexOfLast { it.startMs <= t }
                        val from = max(0, current - 3)
                        val to = min(tapFigures.lastIndex, max(current, 0))
                        var bestStar: ConstellationStar? = null
                        var bestDist = hitRadiusPx / k
                        for (fi in from..to) {
                            val fig = tapFigures[fi]
                            val shown = if (fi == current) fig.stars.count { it.startMs <= t } else fig.stars.size
                            for (j in 0 until shown) {
                                val star = fig.stars[j]
                                val d = hypot(star.at.x - skyTap.x, star.at.y - skyTap.y)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestStar = star
                                }
                            }
                        }
                        if (bestStar != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (tapRipples.size >= 4) tapRipples.removeAt(0)
                            tapRipples += TapRipple(bestStar.at, snapshot.seconds)
                            frame++
                            seek(bestStar.startMs)
                            return@detectTapGestures
                        }
                    }
                    bgTapCallback?.invoke()
                }
            }
        } else {
            Modifier
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(tapModifier),
        ) {
            @Suppress("UNUSED_EXPRESSION")
            frame // read in draw phase to redraw without recomposing
            val t = clockMs
            val cam = camera.value
            val k = zoom.value
            val focus = Offset(size.width / 2f, size.height * if (isNarrow) 0.52f else 0.48f)
            val origin = focus - cam
            val sec = seconds
            val ink = inkColor.copy(alpha = 1f)
            val dustAlphaBoost = if (isLightInk) 1f else 0.85f

            // 1. Multi-depth 3-layer parallax starfield.
            for (i in dust.indices) {
                val d = dust[i]
                val px = ((d.x - cam.x * d.parallax) % size.width + size.width) % size.width
                val py = ((d.y - cam.y * d.parallax) % size.height + size.height) % size.height
                val twinkle = 0.55f + 0.45f * sin(sec * (0.75f + d.parallax * 0.9f) + d.phase)
                val color = if (d.tinted) starAccent else ink
                drawCircle(
                    color = color.copy(alpha = (d.alpha * twinkle * dustAlphaBoost).coerceIn(0f, 1f)),
                    radius = d.radius,
                    center = Offset(px, py),
                )
            }

            // 2. Ambient shooting star gliding gracefully across the deep sky.
            if (!isReduced) {
                drawAmbientShootingStar(
                    sec = sec,
                    ink = ink,
                    accent = starAccent,
                    sprites = sprites,
                    boost = if (orreryFade.value > 0.2f) 1.35f else 1f,
                )
            }

            // 3. Harmonic Celestial Orrery for instrumentals/empty tracks (centered in screen space).
            val orreryAlpha = orreryFade.value.coerceIn(0f, 1f)
            val interlude = SoundlyConstellationAdapter.interludeState(
                figures = figures,
                isInstrumental = input.isInstrumental,
                atMs = t,
            )
            val orreryBaseRadius = min(size.width, size.height) * if (isNarrow) 0.28f else 0.25f
            if (orreryAlpha > 0.01f && interlude.anchorFigureIndex !in figures.indices) {
                drawCelestialOrrery(
                    centre = focus,
                    radius = orreryBaseRadius,
                    sec = sec,
                    alpha = orreryAlpha,
                    ink = ink,
                    accent = starAccent,
                    sprites = sprites,
                    reduced = isReduced,
                )
            }

            if (figures.isEmpty()) return@Canvas

            val current = figures.indexOfLast { it.startMs <= t }
            val from = max(0, current - 3)
            val to = min(figures.lastIndex, max(current, 0))

            scale(k, k, pivot = focus) {
                // 4. Whisper-faint curved celestial bridges & comet leaps (including interlude Orrery links).
                if (current >= 0 && from == 0 && SoundlyConstellationAdapter.hasIntroInterlude(figures)) {
                    val first = figures[0]
                    if (first.stars.isNotEmpty()) {
                        val introBridgeAlpha = when {
                            current == 0 -> 1f
                            current == 1 -> 1f - 0.72f * DimSpring.progress(t - figures[1].startMs)
                            else -> 0.28f / current
                        }
                        if (introBridgeAlpha > 0.01f) {
                            drawInterConstellationComet(
                                fromStar = origin + first.centre,
                                toStar = origin + first.stars.first().at,
                                curveSign = 1f,
                                live = current == 0,
                                sinceLaunchMs = t - first.startMs,
                                alpha = introBridgeAlpha,
                                ink = ink,
                                accent = starAccent,
                                sprites = sprites,
                                reduced = isReduced,
                            )
                        }
                    }
                }
                for (fi in max(1, from)..to) {
                    val prev = figures[fi - 1]
                    val curr = figures[fi]
                    if (prev.stars.isEmpty() || curr.stars.isEmpty()) continue
                    val bridgeAlpha = when {
                        fi == current -> 1f
                        fi == current - 1 -> 1f - 0.72f * DimSpring.progress(t - figures[current].startMs)
                        fi < current -> 0.28f / (current - fi)
                        else -> 0f
                    }
                    if (bridgeAlpha <= 0.01f) continue
                    val curveSign = if (fi % 2 == 0) 1f else -1f
                    if (SoundlyConstellationAdapter.hasMidInterludeAfter(figures, fi - 1)) {
                        drawInterConstellationComet(
                            fromStar = origin + prev.stars.last().at,
                            toStar = origin + prev.centre,
                            curveSign = -curveSign,
                            live = false,
                            sinceLaunchMs = COMET_DURATION_MS,
                            alpha = bridgeAlpha,
                            ink = ink,
                            accent = starAccent,
                            sprites = sprites,
                            reduced = isReduced,
                        )
                        drawInterConstellationComet(
                            fromStar = origin + prev.centre,
                            toStar = origin + curr.stars.first().at,
                            curveSign = curveSign,
                            live = fi == current,
                            sinceLaunchMs = t - curr.startMs,
                            alpha = bridgeAlpha,
                            ink = ink,
                            accent = starAccent,
                            sprites = sprites,
                            reduced = isReduced,
                        )
                    } else {
                        drawInterConstellationComet(
                            fromStar = origin + prev.stars.last().at,
                            toStar = origin + curr.stars.first().at,
                            curveSign = curveSign,
                            live = fi == current,
                            sinceLaunchMs = t - curr.startMs,
                            alpha = bridgeAlpha,
                            ink = ink,
                            accent = starAccent,
                            sprites = sprites,
                            reduced = isReduced,
                        )
                    }
                }
                if (current >= 0 && SoundlyConstellationAdapter.hasMidInterludeAfter(figures, current)) {
                    val curFig = figures[current]
                    val entryLaunchMs = curFig.endMs + SoundlyConstellationAdapter.INTERLUDE_ENTRY_DELAY_MS
                    if (t >= entryLaunchMs && curFig.stars.isNotEmpty()) {
                        val curveSign = if ((current + 1) % 2 == 0) -1f else 1f
                        drawInterConstellationComet(
                            fromStar = origin + curFig.stars.last().at,
                            toStar = origin + curFig.centre,
                            curveSign = curveSign,
                            live = true,
                            sinceLaunchMs = t - entryLaunchMs,
                            alpha = 1f,
                            ink = ink,
                            accent = starAccent,
                            sprites = sprites,
                            reduced = isReduced,
                        )
                    }
                }

                // Connected Harmonic Celestial Orrery anchored to its sky constellation node (blooming out of & back into starlight).
                if (orreryAlpha > 0.01f && interlude.anchorFigureIndex in figures.indices) {
                    val orreryPos = origin + figures[interlude.anchorFigureIndex].centre
                    val bloomScale = 0.20f + 0.80f * orreryAlpha
                    scale(bloomScale, bloomScale, pivot = orreryPos) {
                        drawCelestialOrrery(
                            centre = orreryPos,
                            radius = orreryBaseRadius,
                            sec = sec,
                            alpha = orreryAlpha,
                            ink = ink,
                            accent = starAccent,
                            sprites = sprites,
                            reduced = isReduced,
                        )
                    }
                }

                // 5. Constellation figures (hairlines, astrolabe rings, LightCross stars, words).
                for (fi in from..to) {
                    val f = figures[fi]
                    val baseAlpha = when {
                        fi == current -> 1f
                        fi == current - 1 -> 1f - 0.72f * DimSpring.progress(t - figures[current].startMs)
                        fi < current -> 0.28f / (current - fi)
                        else -> 0f
                    }
                    // Softly dim settled figures while the Harmonic Orrery owns a long interlude.
                    val figureAlpha = if (fi == interlude.anchorFigureIndex && orreryAlpha > 0.01f) {
                        baseAlpha * (1f - 0.55f * orreryAlpha)
                    } else {
                        baseAlpha
                    }
                    if (figureAlpha <= 0.01f) continue
                    drawConstellationFigure(
                        figure = f,
                        live = fi == current,
                        t = t,
                        sec = sec,
                        alpha = figureAlpha,
                        origin = origin,
                        ink = ink,
                        accent = starAccent,
                        sprites = sprites,
                        measurer = measurer,
                        labels = labels,
                        bigStyle = bigStyle,
                        smallStyle = smallStyle,
                        isNarrow = isNarrow,
                        reduced = isReduced,
                    )
                }

                // 6. Interactive tap-to-seek celestial shockwave ripples.
                for (i in tapRipples.indices) {
                    val ripple = tapRipples[i]
                    val age = ((sec - ripple.startedSec) / TAP_RIPPLE_DURATION_S).coerceIn(0f, 1f)
                    if (age >= 1f) continue
                    val eased = 1f - (1f - age) * (1f - age) * (1f - age)
                    val fade = (1f - age) * (1f - age)
                    val at = origin + ripple.skyAt
                    val r1 = (8.dp.toPx() + 42.dp.toPx() * eased)
                    val r2 = (4.dp.toPx() + 26.dp.toPx() * eased)
                    drawCircle(
                        color = starAccent.copy(alpha = 0.58f * fade),
                        radius = r1,
                        center = at,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                    drawCircle(
                        color = ink.copy(alpha = 0.42f * fade),
                        radius = r2,
                        center = at,
                        style = Stroke(width = 0.9.dp.toPx()),
                    )
                }
            }

            // 7. Translated line floating subtly beneath the active constellation (if enabled).
            if (current in figures.indices && orreryAlpha < 0.7f) {
                val trLayout = translationLayouts[current]
                if (trLayout != null) {
                    val trSince = t - figures[current].startMs
                    val trAlpha = FadeSpring.progress(trSince).coerceIn(0f, 1f) * (1f - orreryAlpha)
                    if (trAlpha > 0.02f) {
                        val trX = (size.width - trLayout.size.width) / 2f
                        val trY = (focus.y + size.height * if (isNarrow) 0.26f else 0.25f)
                            .coerceAtMost(size.height - trLayout.size.height - 16.dp.toPx())
                        drawText(
                            textLayoutResult = trLayout,
                            color = ink.copy(alpha = (if (isLightInk) 0.72f else 0.68f) * trAlpha),
                            topLeft = Offset(trX, trY),
                        )
                    }
                }
            }
        }
    }
}

/** Draws a delicate curved celestial bridge and animated comet leaping between two constellations. */
private fun DrawScope.drawInterConstellationComet(
    fromStar: Offset,
    toStar: Offset,
    curveSign: Float,
    live: Boolean,
    sinceLaunchMs: Long,
    alpha: Float,
    ink: Color,
    accent: Color,
    sprites: ConstellationSprites,
    reduced: Boolean,
) {
    val dx = toStar.x - fromStar.x
    val dy = toStar.y - fromStar.y
    val dist = hypot(dx, dy)
    if (dist < 4f) return
    val nx = -dy / dist
    val ny = dx / dist
    val arcLift = min(dist * 0.24f, 110.dp.toPx()) * curveSign
    val control = Offset(
        (fromStar.x + toStar.x) * 0.5f + nx * arcLift,
        (fromStar.y + toStar.y) * 0.5f + ny * arcLift,
    )

    fun quadAt(u: Float): Offset {
        val inv = 1f - u
        return Offset(
            inv * inv * fromStar.x + 2f * inv * u * control.x + u * u * toStar.x,
            inv * inv * fromStar.y + 2f * inv * u * control.y + u * u * toStar.y,
        )
    }

    val bridgeProgress = if (live && !reduced) CometSpring.progress(sinceLaunchMs).coerceIn(0f, 1f) else 1f

    // Whisper-faint permanent curved filament linking consecutive constellations (zero-alloc lines).
    val filamentSteps = 12
    val filamentColor = accent.copy(alpha = (if (sprites.isLightInk) 0.14f else 0.12f) * alpha)
    val filamentStroke = 0.8.dp.toPx()
    var prevP = fromStar
    for (s in 1..filamentSteps) {
        val u = (s.toFloat() / filamentSteps) * bridgeProgress
        val p = quadAt(u)
        drawLine(
            color = filamentColor,
            start = prevP,
            end = p,
            strokeWidth = filamentStroke,
            cap = StrokeCap.Round,
        )
        prevP = p
    }

    // Luminous comet head & tapered tail soaring when the new constellation launches.
    if (live && !reduced && sinceLaunchMs in 0L..COMET_DURATION_MS) {
        val raw = (sinceLaunchMs.toFloat() / COMET_DURATION_MS).coerceIn(0f, 1f)
        val headU = 1f - (1f - raw) * (1f - raw) * (1f - raw)
        val tailLen = 0.24f
        val tailStart = (headU - tailLen).coerceAtLeast(0f)
        val fadeOut = 1f - ((raw - 0.65f) / 0.35f).coerceIn(0f, 1f)
        val tailSegs = 6
        for (s in 0 until tailSegs) {
            val u0 = tailStart + (headU - tailStart) * (s.toFloat() / tailSegs)
            val u1 = tailStart + (headU - tailStart) * ((s + 1).toFloat() / tailSegs)
            val frac = (s + 1).toFloat() / tailSegs
            val p0 = quadAt(u0)
            val p1 = quadAt(u1)
            drawLine(
                color = lerp(accent, ink, frac * 0.6f).copy(alpha = 0.55f * frac * frac * fadeOut),
                start = p0,
                end = p1,
                strokeWidth = (0.8f + 2.0f * frac).dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        val headPos = quadAt(headU)
        stampSprite(
            image = sprites.sparkle,
            at = headPos,
            extent = 18.dp.toPx() * (0.5f + 0.5f * fadeOut),
            alpha = 0.92f * fadeOut,
            blendMode = sprites.stampBlendMode,
        )
    }
}

/** One constellation at [t]: hairlines, active astrolabe, LightCross stars, held breath, words. */
private fun DrawScope.drawConstellationFigure(
    figure: ConstellationFigure,
    live: Boolean,
    t: Long,
    sec: Float,
    alpha: Float,
    origin: Offset,
    ink: Color,
    accent: Color,
    sprites: ConstellationSprites,
    measurer: TextMeasurer,
    labels: HashMap<String, TextLayoutResult>,
    bigStyle: TextStyle,
    smallStyle: TextStyle,
    isNarrow: Boolean,
    reduced: Boolean,
) {
    val shown = if (live) figure.stars.count { it.startMs <= t } else figure.stars.size
    if (shown == 0) return

    val glowWidth = (if (isNarrow) 4.5f else 6.0f).dp.toPx()
    val lineWidth = (if (isNarrow) 0.9f else 1.1f).dp.toPx()
    val haloAlpha = if (sprites.isLightInk) 0.14f else 0.10f
    val coreLineAlpha = if (sprites.isLightInk) 0.52f else 0.42f

    // 1. Hairlines joining sung stars in sequence (with soft colored outer halo + crisp core).
    for (j in 1 until shown) {
        val a = origin + figure.stars[j - 1].at
        val b = origin + figure.stars[j].at
        val reach = if (live && !reduced) DrawSpring.progress(t - figure.stars[j].startMs).coerceIn(0f, 1.05f) else 1f
        val end = a + (b - a) * reach
        drawLine(
            color = accent.copy(alpha = haloAlpha * alpha),
            start = a,
            end = end,
            strokeWidth = glowWidth,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ink.copy(alpha = coreLineAlpha * alpha),
            start = a,
            end = end,
            strokeWidth = lineWidth,
            cap = StrokeCap.Round,
        )
    }

    val crossLiveBase = (if (isNarrow) 32f else 42f).dp.toPx()
    val crossSettledMin = (if (isNarrow) 14f else 18f).dp.toPx()
    val crossSettledExtra = (if (isNarrow) 14f else 20f).dp.toPx()
    val wordGap = (if (isNarrow) 11f else 14f).dp.toPx()

    // 2. Stars & words.
    for (j in 0 until shown) {
        val s = figure.stars[j]
        val at = origin + s.at
        val over = if (j + 1 < shown) {
            figure.stars[j + 1].startMs
        } else if (live && t >= figure.endMs) {
            figure.endMs
        } else {
            Long.MAX_VALUE
        }
        val singing = live && t < over
        val small = cachedLabel(measurer, labels, s.reading, bigStyle, smallStyle, big = false, density = this)

        if (singing) {
            val since = (t - s.startMs).coerceAtLeast(0L)
            val pop = if (reduced) 1f else PopSpring.progress(since)
            val bloom = if (reduced) 1f else BloomSpring.progress(since)
            val seen = if (reduced) 1f else FadeSpring.progress(since).coerceIn(0f, 1f)

            val heldBreath = if (s.isHeld && !reduced && since > 240L) {
                val ramp = ((since - 240L) / 380f).coerceIn(0f, 1f)
                ramp * (0.5f + 0.5f * sin(sec * 4.8f + j * 0.7f))
            } else {
                0f
            }

            stampSprite(
                image = sprites.accentGlow,
                at = at,
                extent = (if (isNarrow) 140f else 198f).dp.toPx() * (1f + 0.14f * heldBreath),
                alpha = (if (sprites.isLightInk) 0.15f else 0.17f) * seen * (1f + 0.35f * heldBreath),
                blendMode = sprites.stampBlendMode,
            )

            if (!reduced && since in 0L..ARRIVAL_RIPPLE_MS) {
                val p = (since.toFloat() / ARRIVAL_RIPPLE_MS).coerceIn(0f, 1f)
                val eased = 1f - (1f - p) * (1f - p) * (1f - p)
                val rippleAlpha = (1f - p) * (1f - p) * (if (sprites.isLightInk) 0.44f else 0.36f)
                drawCircle(
                    color = accent.copy(alpha = rippleAlpha),
                    radius = (5f + (if (isNarrow) 26f else 36f) * eased).dp.toPx(),
                    center = at,
                    style = Stroke(width = 1.1.dp.toPx()),
                )
            }

            if (!reduced) {
                drawAstrolabeRing(
                    centre = at,
                    radius = (if (isNarrow) 14f else 19f).dp.toPx() * (0.68f + 0.32f * bloom) * (1f + 0.07f * heldBreath),
                    angleDeg = sec * 22f + j * 47f,
                    alpha = seen * (if (sprites.isLightInk) 0.42f else 0.35f) * (1f + 0.25f * heldBreath),
                    ink = ink,
                    accent = accent,
                )
            }

            stampSprite(
                image = sprites.cross,
                at = at,
                extent = crossLiveBase * (1.60f - 0.60f * bloom) * (1f + 0.10f * heldBreath),
                alpha = 1f,
                blendMode = sprites.stampBlendMode,
            )

            val big = cachedLabel(measurer, labels, s.word, bigStyle, smallStyle, big = true, density = this)
            val grow = 0.72f + 0.28f * pop
            val rise = (1f - pop) * (if (isNarrow) 7f else 10f).dp.toPx()
            scale(grow, grow, pivot = at) {
                val topLeft = at - Offset(big.size.width / 2f, big.size.height + wordGap - rise)
                stampSprite(
                    image = sprites.glow,
                    at = topLeft + Offset(big.size.width / 2f, big.size.height / 2f),
                    extent = big.size.height * 2.2f,
                    alpha = (if (sprites.isLightInk) 0.24f else 0.16f) * seen,
                    blendMode = sprites.stampBlendMode,
                    stretch = (big.size.width / big.size.height.toFloat().coerceAtLeast(1f) * 0.6f).coerceAtLeast(1f),
                )
                drawText(
                    textLayoutResult = big,
                    color = ink,
                    topLeft = topLeft,
                    alpha = seen,
                )
            }
        } else {
            val since = if (over == Long.MAX_VALUE) Long.MAX_VALUE else (t - over).coerceAtLeast(0L)
            val settled = if (since == Long.MAX_VALUE || reduced) 1f else FadeSpring.progress(since).coerceIn(0f, 1f)
            stampSprite(
                image = sprites.cross,
                at = at,
                extent = crossSettledMin + crossSettledExtra * (1f - settled),
                alpha = 0.76f * alpha,
                blendMode = sprites.stampBlendMode,
            )
            if (settled < 0.995f && live) {
                val big = cachedLabel(measurer, labels, s.word, bigStyle, smallStyle, big = true, density = this)
                val shrink = 1f - 0.45f * settled
                scale(shrink, shrink, pivot = at) {
                    drawText(
                        textLayoutResult = big,
                        color = ink,
                        topLeft = at - Offset(big.size.width / 2f, big.size.height + wordGap),
                        alpha = (1f - settled) * alpha,
                    )
                }
            }
            drawText(
                textLayoutResult = small,
                color = ink,
                topLeft = at + Offset(5.dp.toPx(), 4.dp.toPx()),
                alpha = 0.92f * alpha * settled,
            )
        }
    }
}

/** Soundly's signature delicate rotating celestial astrolabe ring around the active star. */
private fun DrawScope.drawAstrolabeRing(
    centre: Offset,
    radius: Float,
    angleDeg: Float,
    alpha: Float,
    ink: Color,
    accent: Color,
) {
    if (alpha <= 0.01f || radius <= 2f) return
    val topLeft = Offset(centre.x - radius, centre.y - radius)
    val arcSize = Size(radius * 2f, radius * 2f)
    val stroke = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
    val ringColor = lerp(accent, ink, 0.35f).copy(alpha = alpha)

    // Two graceful opposing celestial arcs.
    drawArc(
        color = ringColor,
        startAngle = angleDeg,
        sweepAngle = 122f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = stroke,
    )
    drawArc(
        color = ringColor,
        startAngle = angleDeg + 180f,
        sweepAngle = 122f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = stroke,
    )

    // Tiny orbital pearls sitting in the gaps between the arcs.
    val rad1 = ((angleDeg + 151f) * PI / 180.0).toFloat()
    val rad2 = ((angleDeg + 331f) * PI / 180.0).toFloat()
    val dotR = 1.15.dp.toPx()
    drawCircle(
        color = ink.copy(alpha = (alpha * 1.25f).coerceAtMost(1f)),
        radius = dotR,
        center = Offset(centre.x + cos(rad1) * radius, centre.y + sin(rad1) * radius),
    )
    drawCircle(
        color = ink.copy(alpha = (alpha * 1.25f).coerceAtMost(1f)),
        radius = dotR,
        center = Offset(centre.x + cos(rad2) * radius, centre.y + sin(rad2) * radius),
    )
}

/** Occasional gossamer ambient shooting star drifting across the background sky. */
private fun DrawScope.drawAmbientShootingStar(
    sec: Float,
    ink: Color,
    accent: Color,
    sprites: ConstellationSprites,
    boost: Float,
) {
    val cycle = 6.8f
    val periodIndex = (sec / cycle).toInt()
    val local = sec - periodIndex * cycle
    val flightDuration = 1.15f
    if (local > flightDuration) return

    val u = (local / flightDuration).coerceIn(0f, 1f)
    val fade = sin(u * PI.toFloat())
    val rnd = Random(periodIndex * 4999 + 137)
    val startX = size.width * (0.12f + rnd.nextFloat() * 0.65f)
    val startY = size.height * (0.08f + rnd.nextFloat() * 0.42f)
    val angle = (22f + rnd.nextFloat() * 24f) * (PI.toFloat() / 180f)
    val travel = min(size.width, size.height) * (0.36f + rnd.nextFloat() * 0.22f)
    val head = Offset(startX + cos(angle) * travel * u, startY + sin(angle) * travel * u)
    val tailLen = travel * 0.28f * fade
    val tail = Offset(head.x - cos(angle) * tailLen, head.y - sin(angle) * tailLen)
    val baseAlpha = (if (sprites.isLightInk) 0.42f else 0.34f) * fade * boost

    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(Color.Transparent, accent.copy(alpha = baseAlpha * 0.6f), ink.copy(alpha = baseAlpha)),
            start = tail,
            end = head,
        ),
        start = tail,
        end = head,
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round,
    )
    stampSprite(
        image = sprites.sparkle,
        at = head,
        extent = 10.dp.toPx(),
        alpha = (baseAlpha * 1.4f).coerceAtMost(0.95f),
        blendMode = sprites.stampBlendMode,
    )
}

/**
 * Soundly's Harmonic Celestial Orrery for instrumental tracks and long musical interludes:
 * 3 tilted gossamer orbital rings, a breathing central LightCross, and 3 orbiting star satellites.
 */
private fun DrawScope.drawCelestialOrrery(
    centre: Offset,
    radius: Float,
    sec: Float,
    alpha: Float,
    ink: Color,
    accent: Color,
    sprites: ConstellationSprites,
    reduced: Boolean,
) {
    val breath = if (reduced) 0.5f else 0.5f + 0.5f * sin(sec * 1.4f)
    stampSprite(
        image = sprites.accentGlow,
        at = centre,
        extent = radius * (2.2f + 0.22f * breath),
        alpha = (if (sprites.isLightInk) 0.16f else 0.14f) * alpha,
        blendMode = sprites.stampBlendMode,
    )
    stampSprite(
        image = sprites.cross,
        at = centre,
        extent = (34f + 8f * breath).dp.toPx(),
        alpha = 0.88f * alpha,
        blendMode = sprites.stampBlendMode,
    )

    val tilts = floatArrayOf(-24f, 18f, 56f)
    val scales = floatArrayOf(0.62f, 0.88f, 1.12f)
    val speeds = floatArrayOf(0.55f, -0.34f, 0.23f)
    val stroke = Stroke(width = 0.9.dp.toPx())
    val ringTint = lerp(accent, ink, 0.35f)

    for (i in 0 until 3) {
        val rx = radius * scales[i]
        val ry = rx * (0.44f + i * 0.06f)
        val tilt = tilts[i]
        rotate(tilt, centre) {
            drawOval(
                color = ringTint.copy(alpha = (0.24f - i * 0.04f) * alpha),
                topLeft = Offset(centre.x - rx, centre.y - ry),
                size = Size(rx * 2f, ry * 2f),
                style = stroke,
            )
            val theta = (if (reduced) i * 2.1f else sec * speeds[i] + i * 2.1f)
            val sat = Offset(centre.x + cos(theta) * rx, centre.y + sin(theta) * ry)
            stampSprite(
                image = sprites.sparkle,
                at = sat,
                extent = (14f - i * 1.5f).dp.toPx(),
                alpha = 0.88f * alpha,
                blendMode = sprites.stampBlendMode,
            )
        }
    }
}

private fun cachedLabel(
    measurer: TextMeasurer,
    cache: HashMap<String, TextLayoutResult>,
    word: String,
    bigStyle: TextStyle,
    smallStyle: TextStyle,
    big: Boolean,
    density: Density,
): TextLayoutResult = cache.getOrPut((if (big) "B:" else "s:") + word) {
    measurer.measure(word, if (big) bigStyle else smallStyle, density = density)
}

/**
 * Soundly host wrapper around [ConstellationsCanvas] bridging [LyricsUiState] & playback clock
 * cleanly into the Celestial Constellations sky across all player styles.
 */
@Composable
internal fun SoundlyConstellationStage(
    lyrics: LyricsUiState,
    lines: List<StructuredLyricLine>,
    trackKey: String,
    title: String,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    translatedLines: List<StructuredLyricLine>? = null,
    allowTranslations: Boolean = true,
    positionNow: (() -> Long)? = null,
    active: Boolean = true,
    compact: Boolean = false,
    onSeek: ((Long) -> Unit)? = null,
    onBackgroundTap: (() -> Unit)? = null,
) {
    val input = remember(lyrics, lines, translatedLines, durationMs, allowTranslations) {
        SoundlyConstellationAdapter.buildInput(
            lyrics = lyrics,
            lines = lines,
            translatedLines = if (allowTranslations) translatedLines else null,
            durationMs = durationMs,
            allowTranslations = allowTranslations,
        )
    }

    // Smoothly extrapolate between 500ms progress ticks when no direct PlaybackManager clock is supplied.
    val anchorPos = remember { mutableLongStateOf(positionMs) }
    val anchorNanos = remember { mutableLongStateOf(System.nanoTime()) }
    val latestPlaying by rememberUpdatedState(isPlaying)
    SideEffect {
        if (anchorPos.longValue != positionMs) {
            anchorPos.longValue = positionMs
            anchorNanos.longValue = System.nanoTime()
        }
    }
    LaunchedEffect(isPlaying) {
        anchorPos.longValue = positionMs
        anchorNanos.longValue = System.nanoTime()
    }
    val fallbackPositionNow = remember {
        {
            val base = anchorPos.longValue
            if (latestPlaying) {
                base + ((System.nanoTime() - anchorNanos.longValue) / 1_000_000L).coerceAtLeast(0L)
            } else {
                base
            }
        }
    }

    val description = remember(title, input.isInstrumental) {
        if (input.isInstrumental) {
            "Instrumental. Celestial orrery visualization."
        } else {
            "Lyrics of ${title.ifBlank { "this song" }} as constellations"
        }
    }

    ConstellationsCanvas(
        input = input,
        trackKey = trackKey.ifBlank { title.ifBlank { "soundly-constellation" } },
        positionNow = positionNow ?: fallbackPositionNow,
        advancing = isPlaying,
        description = description,
        inkColor = inkColor,
        accentColor = accentColor,
        active = active,
        compact = compact,
        onSeek = onSeek,
        onBackgroundTap = onBackgroundTap,
        modifier = modifier,
    )
}

/**
 * Live looping preview of Soundly's Celestial Constellations for Settings -> Lyrics.
 * Renders transparently over the Settings preview card (surface + AGSL / radial blur).
 */
@Composable
internal fun ConstellationPreview(
    modifier: Modifier = Modifier,
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    active: Boolean = true,
) {
    val sampleInput = remember {
        ConstellationInput(
            lines = listOf(
                LineInputLine(
                    startMs = 450L,
                    text = "we drift across the silver sky",
                    endMs = 3_600L,
                    words = listOf(
                        LineInputWord(450L, "we", 820L),
                        LineInputWord(820L, "drift", 1_350L),
                        LineInputWord(1_350L, "across", 1_850L),
                        LineInputWord(1_850L, "the", 2_120L),
                        LineInputWord(2_120L, "silver", 2_720L),
                        LineInputWord(2_720L, "sky", 3_550L),
                    ),
                ),
                LineInputLine(
                    startMs = 4_150L,
                    text = "each word becomes a guiding star",
                    endMs = 7_550L,
                    words = listOf(
                        LineInputWord(4_150L, "each", 4_550L),
                        LineInputWord(4_550L, "word", 5_020L),
                        LineInputWord(5_020L, "becomes", 5_640L),
                        LineInputWord(5_640L, "a", 5_880L),
                        LineInputWord(5_880L, "guiding", 6_520L),
                        LineInputWord(6_520L, "star", 7_500L),
                    ),
                ),
                LineInputLine(
                    startMs = 8_250L,
                    text = "until the night begins to shine",
                    endMs = 11_700L,
                    words = listOf(
                        LineInputWord(8_250L, "until", 8_750L),
                        LineInputWord(8_750L, "the", 9_020L),
                        LineInputWord(9_020L, "night", 9_620L),
                        LineInputWord(9_620L, "begins", 10_240L),
                        LineInputWord(10_240L, "to", 10_520L),
                        LineInputWord(10_520L, "shine", 11_650L),
                    ),
                ),
            ),
            translations = listOf(null, null, null),
            isInstrumental = false,
            durationMs = 12_800L,
        )
    }

    val startNs = remember { System.nanoTime() }
    val loopPositionNow = remember(startNs) {
        { ((System.nanoTime() - startNs) / 1_000_000L) % 12_800L }
    }

    ConstellationsCanvas(
        input = sampleInput,
        trackKey = "soundly-constellation-preview",
        positionNow = loopPositionNow,
        advancing = active,
        description = "Constellation lyrics style preview",
        inkColor = inkColor,
        accentColor = accentColor,
        compact = true,
        modifier = modifier,
    )
}

/**
 * Compact single-line Constellation strip for ModernPlayer's 36.dp `CurrentLyricStrip`:
 * displays a luminous mini star-thread along the line with a blooming LightCross on the active
 * word over ModernPlayer's transparent artwork backdrop.
 */
@Composable
internal fun ConstellationSingleStrip(
    line: StructuredLyricLine,
    timingMode: LyricsTimingMode,
    clock: MutableLongState,
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val sprites = remember(density, inkColor, accentColor) {
        makeConstellationSprites(density, inkColor, accentColor)
    }

    val groupedWords = remember(line, timingMode) {
        if (timingMode == LyricsTimingMode.WORD && line.words.isNotEmpty()) {
            SoundlyLineScriptAdapter.groupTimedWords(line.words)
        } else {
            emptyList()
        }
    }

    val units = remember(line, groupedWords, timingMode) {
        val text = if (groupedWords.isNotEmpty()) {
            groupedWords.joinToString(" ") { it.text }.trim()
        } else {
            line.text.trim()
        }
        if (text.isEmpty()) return@remember emptyList()
        val matched = if (groupedWords.isNotEmpty() && groupedWords.size == LineWordTiming.words(text).size) {
            groupedWords
        } else {
            emptyList()
        }
        val inputLine = LineInputLine(
            startMs = line.startMs,
            text = text,
            endMs = line.endMs.takeIf { it > line.startMs },
            words = matched,
        )
        SoundlyConstellationAdapter.units(inputLine, line.endMs.takeIf { it > line.startMs })
    }

    val wordStyle = remember {
        TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            lineHeight = 18.sp,
        )
    }
    val layouts = remember(units, wordStyle) {
        units.map { u -> measurer.measure(u.text, wordStyle, maxLines = 1, density = density) }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (units.isEmpty() || layouts.isEmpty()) return@Canvas
        clipRect {
            val t = clock.longValue
            val activeIdx = units.indexOfLast { it.startMs <= t }.coerceAtLeast(0)
            val starGap = 15.dp.toPx()
            val wordPad = 5.dp.toPx()
            val midY = size.height * 0.54f
            val starY = size.height * 0.24f

            // Compute horizontal layout of words so the active word stays comfortably centered.
            val positions = FloatArray(units.size)
            var cursorX = 8.dp.toPx()
            for (i in units.indices) {
                positions[i] = cursorX
                cursorX += layouts[i].size.width + starGap
            }
            val totalW = cursorX
            val activeCenterX = positions[activeIdx] + layouts[activeIdx].size.width / 2f
            val scrollX = if (totalW <= size.width) {
                0f
            } else {
                (activeCenterX - size.width * 0.45f).coerceIn(0f, (totalW - size.width + 8.dp.toPx()).coerceAtLeast(0f))
            }

            val ink = inkColor.copy(alpha = 1f)
            val acc = accentColor.copy(alpha = 1f)

            // Draw constellation star-thread along the top of the strip.
            val litCount = units.count { it.startMs <= t }.coerceAtLeast(1)
            for (i in 1 until units.size) {
                val prevX = positions[i - 1] + layouts[i - 1].size.width * 0.5f - scrollX
                val nextX = positions[i] + layouts[i].size.width * 0.5f - scrollX
                if (nextX < -24f || prevX > size.width + 24f) continue
                val isLit = i < litCount
                val reach = if (i == litCount - 1) {
                    DrawSpring.progress(t - units[i].startMs).coerceIn(0f, 1f)
                } else if (isLit) {
                    1f
                } else {
                    0f
                }
                drawLine(
                    color = ink.copy(alpha = 0.14f),
                    start = Offset(prevX, starY),
                    end = Offset(nextX, starY),
                    strokeWidth = 0.8.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (reach > 0.01f) {
                    val endX = prevX + (nextX - prevX) * reach
                    drawLine(
                        color = acc.copy(alpha = 0.26f),
                        start = Offset(prevX, starY),
                        end = Offset(endX, starY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = ink.copy(alpha = 0.60f),
                        start = Offset(prevX, starY),
                        end = Offset(endX, starY),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            // Draw stars and words.
            for (i in units.indices) {
                val layout = layouts[i]
                val x = positions[i] - scrollX
                if (x + layout.size.width < -24f || x > size.width + 24f) continue
                val starCenter = Offset(x + layout.size.width * 0.5f, starY)
                val isActive = i == activeIdx && units[i].startMs <= t
                val isSung = i < activeIdx

                if (isActive) {
                    val since = (t - units[i].startMs).coerceAtLeast(0L)
                    val bloom = BloomSpring.progress(since)
                    stampSprite(
                        image = sprites.cross,
                        at = starCenter,
                        extent = 19.dp.toPx() * (1.45f - 0.45f * bloom),
                        alpha = 1f,
                        blendMode = sprites.stampBlendMode,
                    )
                    drawText(
                        textLayoutResult = layout,
                        color = ink,
                        topLeft = Offset(x, midY - layout.size.height * 0.35f + wordPad * 0.1f),
                        alpha = 1f,
                    )
                } else {
                    if (isSung) {
                        stampSprite(
                            image = sprites.cross,
                            at = starCenter,
                            extent = 10.dp.toPx(),
                            alpha = 0.72f,
                            blendMode = sprites.stampBlendMode,
                        )
                    } else {
                        drawCircle(
                            color = ink.copy(alpha = 0.24f),
                            radius = 1.4.dp.toPx(),
                            center = starCenter,
                        )
                    }
                    drawText(
                        textLayoutResult = layout,
                        color = ink,
                        topLeft = Offset(x, midY - layout.size.height * 0.35f + wordPad * 0.1f),
                        alpha = if (isSung) 0.72f else 0.34f,
                    )
                }
            }
        }
    }
}
