// Ported verbatim from AETHER (app.aether.ui.lyrics.line.ContinuousLine, originally PODIUM GPL-3.0)
// plus Soundly host integration helpers (stage, preview, single-line strip).
package com.soundly.ui.componentes.lyrics_line

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.Settings as SystemSettings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.lyrics_constellation.FluidSpring
import com.soundly.ui.componentes.lyrics_constellation.FluidValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

@Composable
internal fun rememberSystemReduceMotion(): Boolean {
    if (LocalInspectionMode.current) return false
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            SystemSettings.Global.getFloat(
                context.contentResolver,
                SystemSettings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

private class LineTapRipple(val x: Float, val y: Float, val startedSec: Float)

private class LineViewSnapshot {
    var camX: Float = 0f
    var camY: Float = 0f
    var zoom: Float = 1f
    var section: Int = 0
    var seconds: Float = 0f
    var widthPx: Float = 0f
    var heightPx: Float = 0f
}

private val CamFluidSpring = FluidSpring(0.58f, 0.90f)
private val ZoomFluidSpring = FluidSpring(0.74f, 0.88f)
private val SwellFluidSpring = FluidSpring(0.42f, 0.86f)
private const val TAP_RIPPLE_DURATION_S = 0.68f

/**
 * Lyrics as one line (Soundly Calligraphy / Continuous Line engine): a single luminous calligraphic
 * line writes the words by hand over the host player's backdrop, flows between phrases with
 * graceful ribbon swashes, draws musical line art through instrumental breaks, breathes subtly
 * on sustained notes, and glides with a critically-damped fluid camera.
 */
@Composable
internal fun ContinuousLine(
    positionNow: () -> Long,
    script: LineScript,
    trackKey: String,
    advancing: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    inkColor: Color = LineInk.White,
    accentColor: Color = inkColor,
    phraseTranslations: Map<Int, String> = emptyMap(),
    active: Boolean = true,
    compact: Boolean = false,
    reduced: Boolean = rememberSystemReduceMotion(),
    onSeek: ((Long) -> Unit)? = null,
    onBackgroundTap: (() -> Unit)? = null,
) {
    val density = LocalDensity.current.density
    val haptics = LocalHapticFeedback.current
    val seekCallback by rememberUpdatedState(onSeek)
    val bgTapCallback by rememberUpdatedState(onBackgroundTap)
    val isAdvancing by rememberUpdatedState(advancing)
    val isReduced by rememberUpdatedState(reduced)
    val position by rememberUpdatedState(positionNow)

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .semantics {
                contentDescription = description
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        val aspect = if (constraints.maxWidth > 0) constraints.maxHeight.toFloat() / constraints.maxWidth else 1f
        // Rounded so a resize by a pixel or two doesn't rebuild the drawing.
        val shape = (aspect * 50f).toInt() / 50f
        val effectiveViewWidth = if (compact || aspect < 0.85f) 8.1f else 7.0f
        val outlines = remember { OutlineGlyphs() }
        val composition by produceState<LineComposition?>(null, script, trackKey, shape, effectiveViewWidth) {
            value = null
            value = withContext(Dispatchers.Default) {
                LineComposition(
                    script,
                    LineComposition.seedOf(trackKey),
                    shape,
                    effectiveViewWidth,
                    { cp -> LineHand.glyph(cp) ?: outlines.glyph(cp) },
                    outlines::word,
                )
            }
        }
        val current = composition ?: return@BoxWithConstraints
        val painter = remember(density) { LinePainter(density, inkColor, accentColor) }
        SideEffect { painter.setInkColors(inkColor, accentColor) }

        val rawFrame = remember(current) { LineFrame() }
        val renderFrame = remember(current) { LineFrame() }
        val playhead = remember(current) { LinePlayhead() }
        val clock = remember(current) { LineClock() }
        val camX = remember(current) { FluidValue(0f, CamFluidSpring, unit = 0.003f) }
        val camY = remember(current) { FluidValue(0f, CamFluidSpring, unit = 0.003f) }
        val camZoom = remember(current) { FluidValue(1f, ZoomFluidSpring, unit = 0.001f) }
        val swellVal = remember(current) { FluidValue(0f, SwellFluidSpring, unit = 0.002f) }
        val snapshot = remember(current) { LineViewSnapshot() }
        val tapRipples = remember(current) { ArrayList<LineTapRipple>(4) }

        var tick by remember(current) { mutableLongStateOf(0L) }
        var activeLineIndex by remember(current) { mutableIntStateOf(-1) }

        LaunchedEffect(current, active) {
            if (!active) return@LaunchedEffect
            clock.reset()
            painter.resetMotes()
            var first = true
            var prepared = -1
            var lastNanos = -1L
            var secAccum = 0f
            var prevSection = -1
            var prevTau = 0f

            while (isActive) {
                val nanos = withFrameNanos { it }
                val dt = if (lastNanos < 0L) 1f / 60f else ((nanos - lastNanos) / 1e9f).coerceIn(0f, 0.08f)
                lastNanos = nanos

                val adv = isAdvancing
                val red = isReduced
                if (adv || tapRipples.isNotEmpty()) secAccum += dt

                // Expire old tap ripples.
                if (tapRipples.isNotEmpty()) {
                    var idx = tapRipples.lastIndex
                    while (idx >= 0) {
                        if (secAccum - tapRipples[idx].startedSec > TAP_RIPPLE_DURATION_S) {
                            tapRipples.removeAt(idx)
                        }
                        idx--
                    }
                }

                val at = clock.update(nanos, position(), adv)
                val jumped = clock.jumped && !first
                if (jumped) painter.resetMotes()

                playhead.update(current.cursorAt(at), nanos / 1_000_000, jumped, red)
                current.frameAt(playhead.shown, red, rawFrame)

                if (first || jumped || red) {
                    camX.snap(rawFrame.cameraX)
                    camY.snap(rawFrame.cameraY)
                    camZoom.snap(1f)
                    swellVal.snap(0f)
                } else {
                    camX.retarget(rawFrame.cameraX)
                    camY.retarget(rawFrame.cameraY)
                    camX.step(dt)
                    camY.step(dt)

                    // Subtle zoom breath (~4%) when sweeping between distant lines.
                    val speed = hypot(camX.velocity, camY.velocity)
                    val targetZoom = (1f - (speed / 12f).coerceIn(0f, 0.045f))
                    camZoom.retarget(targetZoom)
                    camZoom.step(dt)

                    // Gentle swell on active words and vocal holds.
                    val penVel = if (dt > 0f && rawFrame.section == prevSection) {
                        abs(rawFrame.tau - prevTau) / dt
                    } else {
                        5f
                    }
                    val targetSwell = when {
                        !adv -> 0f
                        current.sections[rawFrame.section].kind == SectionKind.PHRASE && penVel < 3.4f ->
                            0.34f + 0.06f * sin(secAccum * 2.8f)
                        else -> 0.14f + 0.05f * sin(secAccum * 2.1f)
                    }
                    swellVal.retarget(targetSwell)
                    swellVal.step(dt)
                }

                prevSection = rawFrame.section
                prevTau = rawFrame.tau

                // Keep the moving pen inside safe screen framing even if the spring trails a quick leap.
                val mx = current.viewWidth * 0.40f
                val my = current.viewHeight * 0.40f
                val clampedX = camX.value.coerceIn(rawFrame.penX - mx, rawFrame.penX + mx)
                val clampedY = camY.value.coerceIn(rawFrame.penY - my, rawFrame.penY + my)

                renderFrame.copyFrom(rawFrame)
                renderFrame.cameraX = clampedX
                renderFrame.cameraY = clampedY
                renderFrame.swell = swellVal.value

                painter.stepMotes(dt, renderFrame, adv, red)

                snapshot.camX = clampedX
                snapshot.camY = clampedY
                snapshot.zoom = camZoom.value
                snapshot.section = renderFrame.section
                snapshot.seconds = secAccum

                val lineNow = current.lineAt(playhead.shown)
                if (lineNow != activeLineIndex) activeLineIndex = lineNow

                val springsMoving = !camX.resting || !camY.resting || !camZoom.resting || !swellVal.resting
                if (first || adv || playhead.travelling || clock.jumped || springsMoving || tapRipples.isNotEmpty()) {
                    tick++
                }
                first = false

                if (renderFrame.section != prepared) {
                    prepared = renderFrame.section
                    val next = prepared + 1..minOf(prepared + 2, current.sections.lastIndex)
                    launch(Dispatchers.Default) { for (i in next) painter.prepare(current.geometry(i).path) }
                }
                if (!adv && !playhead.travelling && !springsMoving && tapRipples.isEmpty()) {
                    delay(PAUSED_POLL_MS)
                }
            }
        }

        val tapModifier = if (onSeek != null || onBackgroundTap != null) {
            Modifier.pointerInput(current) {
                detectTapGestures { tapOffset ->
                    val seek = seekCallback
                    val w = snapshot.widthPx
                    val h = snapshot.heightPx
                    if (seek != null && w > 1f && h > 1f) {
                        val scale = w / current.viewWidth
                        val z = snapshot.zoom.coerceAtLeast(0.5f)
                        val tapEmX = snapshot.camX + (tapOffset.x - w * 0.5f) / (scale * z)
                        val tapEmY = snapshot.camY + (tapOffset.y - h * 0.5f) / (scale * z)
                        val fromSec = maxOf(0, snapshot.section - LinePainter.LOOKBACK)
                        val toSec = minOf(current.sections.lastIndex, snapshot.section + 1)
                        var bestSection: Section? = null
                        var bestDist = Float.MAX_VALUE
                        val hitPad = 0.42f
                        for (i in fromSec..toSec) {
                            val sec = current.sections[i]
                            if (sec.kind != SectionKind.PHRASE) continue
                            if (tapEmX in (sec.minX - hitPad)..(sec.maxX + hitPad) &&
                                tapEmY in (sec.minY - hitPad)..(sec.maxY + hitPad)
                            ) {
                                val cx = (sec.minX + sec.maxX) * 0.5f
                                val cy = (sec.minY + sec.maxY) * 0.5f
                                val d = hypot(tapEmX - cx, tapEmY - cy)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestSection = sec
                                }
                            }
                        }
                        if (bestSection != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (tapRipples.size >= 4) tapRipples.removeAt(0)
                            tapRipples += LineTapRipple(tapEmX, tapEmY, snapshot.seconds)
                            tick++
                            seek(bestSection.startMs)
                            return@detectTapGestures
                        }
                    }
                    bgTapCallback?.invoke()
                }
            }
        } else {
            Modifier
        }

        val activeTranslation = if (phraseTranslations.isNotEmpty() && activeLineIndex >= 0) {
            phraseTranslations[activeLineIndex]
        } else {
            null
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(tapModifier),
            ) {
                @Suppress("UNUSED_EXPRESSION")
                tick // read in draw phase: redraw without recomposing
                snapshot.widthPx = size.width
                snapshot.heightPx = size.height
                painter.setInkColors(inkColor, accentColor)
                drawIntoCanvas {
                    painter.draw(
                        canvas = it.nativeCanvas,
                        widthPx = size.width,
                        heightPx = size.height,
                        composition = current,
                        frame = renderFrame,
                        reduced = reduced,
                        zoom = camZoom.value,
                    )
                }
                if (tapRipples.isNotEmpty() && size.width > 1f) {
                    val scale = size.width / current.viewWidth
                    val z = camZoom.value.coerceAtLeast(0.5f)
                    val secNow = snapshot.seconds
                    val rippleTint = lerp(inkColor, accentColor, 0.45f)
                    for (i in tapRipples.indices) {
                        val r = tapRipples[i]
                        val age = ((secNow - r.startedSec) / TAP_RIPPLE_DURATION_S).coerceIn(0f, 1f)
                        if (age >= 1f) continue
                        val eased = 1f - (1f - age) * (1f - age) * (1f - age)
                        val fade = (1f - age) * (1f - age)
                        val sx = size.width * 0.5f + (r.x - snapshot.camX) * scale * z
                        val sy = size.height * 0.5f + (r.y - snapshot.camY) * scale * z
                        drawCircle(
                            color = rippleTint.copy(alpha = 0.52f * fade),
                            radius = (8.dp.toPx() + 34.dp.toPx() * eased),
                            center = Offset(sx, sy),
                            style = Stroke(width = 1.4.dp.toPx()),
                        )
                    }
                }
            }

            if (phraseTranslations.isNotEmpty()) {
                AnimatedContent(
                    targetState = activeTranslation,
                    transitionSpec = {
                        fadeIn(tween(320)) togetherWith fadeOut(tween(220))
                    },
                    label = "continuousLineTranslation",
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = if (compact) 10.dp else 24.dp),
                ) { translation ->
                    if (!translation.isNullOrBlank()) {
                        Text(
                            text = translation,
                            style = TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Normal,
                                fontSize = if (compact) 12.sp else 14.5.sp,
                                lineHeight = if (compact) 16.sp else 19.sp,
                                textAlign = TextAlign.Center,
                            ),
                            color = inkColor.copy(alpha = 0.72f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Soundly host wrapper around [ContinuousLine] that converts [LyricsUiState] / [StructuredLyricLine]
 * into [LineScript] and bridges Soundly's playback position cleanly into [LineClock].
 */
@Composable
internal fun SoundlyContinuousLineStage(
    lyrics: LyricsUiState,
    lines: List<StructuredLyricLine>,
    trackKey: String,
    title: String,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    inkColor: Color = LineInk.White,
    accentColor: Color = inkColor,
    translatedLines: List<StructuredLyricLine>? = null,
    allowTranslations: Boolean = true,
    positionNow: (() -> Long)? = null,
    active: Boolean = true,
    compact: Boolean = false,
    onSeek: ((Long) -> Unit)? = null,
    onBackgroundTap: (() -> Unit)? = null,
) {
    val script = remember(lyrics, lines, durationMs) {
        SoundlyLineScriptAdapter.buildScript(
            lyrics = lyrics,
            lines = lines,
            translatedLines = null,
            durationMs = durationMs,
        )
    }
    val phraseTranslations = remember(lines, translatedLines, allowTranslations) {
        if (!allowTranslations) {
            emptyMap()
        } else {
            val map = HashMap<Int, String>(lines.size)
            lines.forEachIndexed { idx, line ->
                val orig = line.text.trim()
                val sub = translatedLines?.getOrNull(idx)?.text?.trim()?.takeIf { it.isNotEmpty() && it != orig }
                    ?: line.translation?.trim()?.takeIf { it.isNotEmpty() && it != orig }
                if (sub != null) map[idx] = sub
            }
            map
        }
    }

    // If no direct live PlaybackManager clock was passed, extrapolate smoothly between Soundly's
    // 500ms progress ticks so LineClock never stalls or treats tick latency as a backward seek.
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

    val isInstrumental = remember(lyrics) { SoundlyLineScriptAdapter.isInstrumental(lyrics) }
    val description = remember(title, isInstrumental) {
        if (isInstrumental) "Instrumental. This song has no words."
        else "Lyrics of ${title.ifBlank { "this song" }}, written as one line"
    }

    ContinuousLine(
        positionNow = positionNow ?: fallbackPositionNow,
        script = script,
        trackKey = trackKey.ifBlank { title.ifBlank { "soundly-line" } },
        advancing = isPlaying,
        description = description,
        inkColor = inkColor,
        accentColor = accentColor,
        phraseTranslations = phraseTranslations,
        active = active,
        compact = compact,
        onSeek = onSeek,
        onBackgroundTap = onBackgroundTap,
        modifier = modifier,
    )
}

/**
 * Live looping preview of Soundly's calligraphy [ContinuousLine] for Settings -> Lyrics page.
 */
@Composable
internal fun ContinuousLinePreview(
    modifier: Modifier = Modifier,
    inkColor: Color = LineInk.White,
    accentColor: Color = inkColor,
    active: Boolean = true,
) {
    val sampleScript = remember {
        LineScript.synced(
            lines = listOf(
                LineInputLine(
                    startMs = 550L,
                    text = "'til the two lines formed a circle",
                    endMs = 3_150L,
                    words = listOf(
                        LineInputWord(550L, "'til", 880L),
                        LineInputWord(880L, "the", 1_080L),
                        LineInputWord(1_080L, "two", 1_400L),
                        LineInputWord(1_400L, "lines", 1_800L),
                        LineInputWord(1_800L, "formed", 2_240L),
                        LineInputWord(2_240L, "a", 2_420L),
                        LineInputWord(2_420L, "circle", 3_120L),
                    ),
                ),
                LineInputLine(
                    startMs = 3_620L,
                    text = "and i melt with you",
                    endMs = 6_200L,
                    words = listOf(
                        LineInputWord(3_620L, "and", 3_960L),
                        LineInputWord(3_960L, "i", 4_180L),
                        LineInputWord(4_180L, "melt", 4_700L),
                        LineInputWord(4_700L, "with", 5_120L),
                        LineInputWord(5_120L, "you", 6_150L),
                    ),
                ),
                // Musical interlude so the preview showcases fluid instrumental calligraphy motifs.
                LineInputLine(
                    startMs = 9_400L,
                    text = "now i see the world in purple",
                    endMs = 12_300L,
                    words = listOf(
                        LineInputWord(9_400L, "now", 9_680L),
                        LineInputWord(9_680L, "i", 9_860L),
                        LineInputWord(9_860L, "see", 10_200L),
                        LineInputWord(10_200L, "the", 10_420L),
                        LineInputWord(10_420L, "world", 10_960L),
                        LineInputWord(10_960L, "in", 11_220L),
                        LineInputWord(11_220L, "purple", 12_250L),
                    ),
                ),
            ),
            durationMs = 14_200L,
        )
    }

    val startNs = remember { System.nanoTime() }
    val loopMs = remember { mutableLongStateOf(2_200L) }
    LaunchedEffect(startNs, active) {
        if (!active) return@LaunchedEffect
        val offsetMs = loopMs.longValue
        val baseNs = System.nanoTime() - offsetMs * 1_000_000L
        while (isActive) {
            withFrameNanos { frameNs ->
                loopMs.longValue = ((frameNs - baseNs) / 1_000_000L) % 14_200L
            }
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val t = loopMs.longValue
            alpha = when {
                t < 450L -> t / 450f
                t > 13_650L -> ((14_200L - t) / 550f).coerceIn(0f, 1f)
                else -> 1f
            }
        },
    ) {
        ContinuousLine(
            positionNow = { loopMs.longValue },
            script = sampleScript,
            trackKey = "soundly-line-preview",
            advancing = active,
            description = "Line lyrics style preview",
            inkColor = inkColor,
            accentColor = accentColor,
            compact = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Compact single-line handwritten strip for ModernPlayer's `CurrentLyricStrip`, rendered
 * with Soundly's calligraphic variable-width ink, subtle dual-color glow, glistening wet-ink tip,
 * smooth entrance glide, and frozen exit state so transitions never snap abruptly.
 */
@Composable
internal fun ContinuousLineSingleStrip(
    line: StructuredLyricLine,
    timingMode: LyricsTimingMode,
    clock: MutableLongState,
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    holdOnExit: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val reduced = rememberSystemReduceMotion()
    val outlines = remember { OutlineGlyphs() }

    val groupedWords = remember(line, timingMode) {
        if (timingMode == LyricsTimingMode.WORD && line.words.isNotEmpty()) {
            SoundlyLineScriptAdapter.groupTimedWords(line.words)
        } else {
            emptyList()
        }
    }

    val lineText = remember(line, groupedWords) {
        if (groupedWords.isNotEmpty()) {
            groupedWords.joinToString(" ") { it.text }.trim()
        } else {
            line.text.trim()
        }
    }

    val phraseData = remember(line, lineText, groupedWords, timingMode) {
        if (lineText.isBlank()) return@remember null
        val inputLine = if (groupedWords.isNotEmpty()) {
            val matched = if (groupedWords.size == LineWordTiming.words(lineText).size) groupedWords else emptyList()
            LineInputLine(line.startMs, lineText, line.words.lastOrNull()?.endMs, matched)
        } else {
            LineInputLine(line.startMs, lineText, line.endMs.takeIf { it > line.startMs }, emptyList())
        }
        val wordStarts = LineWordTiming.starts(inputLine, line.endMs.takeIf { it > line.startMs }).toLongArray()
        val endMs = LineWordTiming.end(inputLine, line.endMs.takeIf { it > line.startMs })
        val layout = LinePhraseSetter.layout(
            text = lineText,
            left = 0f,
            top = 0f,
            maxWidth = 10_000f, // single row, camera pans horizontally if wider than strip
            maxHeight = 10f,
            glyphOf = { cp -> LineHand.glyph(cp) ?: outlines.glyph(cp) },
            wordOf = outlines::word,
        )
        val b = InkPathBuilder()
        val wordTaus = FloatArray(layout.words.size)
        var exit: PenPoint? = null
        var exitJoins = false
        layout.words.forEachIndexed { w, word ->
            val first = word.glyphs.firstOrNull()
            if (first == null) {
                wordTaus[w] = b.time
                return@forEachIndexed
            }
            val previous = exit
            if (previous == null) {
                b.moveTo(first.entryX, first.entryY)
            } else if (exitJoins && first.glyph.joins) {
                b.connect(previous, first.entryX, first.entryY, first.glyph.arrivalX, first.glyph.arrivalY, Ink.HAIR)
            } else {
                b.moveTo(first.entryX, first.entryY)
            }
            wordTaus[w] = b.time
            var prevGlyph: PlacedGlyph? = null
            for (placed in word.glyphs) {
                val before = prevGlyph
                if (before != null) {
                    if (before.glyph.joins && placed.glyph.joins) {
                        b.connect(
                            PenPoint(before.exitX, before.exitY, before.glyph.exitX, before.glyph.exitY),
                            placed.entryX,
                            placed.entryY,
                            placed.glyph.arrivalX,
                            placed.glyph.arrivalY,
                            Ink.LETTER,
                        )
                    } else {
                        b.moveTo(placed.entryX, placed.entryY)
                    }
                }
                val glyph = placed.glyph
                for (stroke in glyph.strokes) {
                    b.stroke(stroke.points, placed.x, placed.baseline, placed.scale, Ink.LETTER, traced = glyph.traced)
                }
                if (glyph.exitStroke != glyph.strokes.lastIndex) {
                    b.moveTo(placed.exitX, placed.exitY)
                }
                prevGlyph = placed
            }
            val last = word.glyphs.last()
            exit = PenPoint(last.exitX, last.exitY, last.glyph.exitX, last.glyph.exitY)
            exitJoins = last.glyph.joins
        }
        val path = b.build()
        val length = path.length
        val times: LongArray
        val fractions: FloatArray
        if (length > 0f && wordTaus.size == wordStarts.size && wordStarts.isNotEmpty()) {
            val outTimes = ArrayList<Long>(wordStarts.size * 2)
            val outFracs = ArrayList<Float>(wordStarts.size * 2)
            for (i in wordStarts.indices) {
                val t0 = wordStarts[i]
                val t1 = if (i + 1 < wordStarts.size) wordStarts[i + 1] else endMs
                val f0 = (wordTaus[i] / length).coerceIn(0f, 1f)
                val f1 = (if (i + 1 < wordStarts.size) wordTaus[i + 1] / length else 1f).coerceIn(f0, 1f)
                outTimes += t0
                outFracs += f0
                val spanMs = t1 - t0
                val dTau = (f1 - f0) * length
                if (dTau > 0.05f && spanMs > 0L) {
                    val naturalMs = (dTau / 13.5f * 1000f).toLong().coerceIn(200L, 840L)
                    if (spanMs > naturalMs + 160L) {
                        val writeEnd = t0 + naturalMs
                        val fWrite = (f0 + (f1 - f0) * 0.94f).coerceIn(f0, f1)
                        if (writeEnd > t0 && writeEnd < t1 && fWrite > f0 && fWrite < f1) {
                            outTimes += writeEnd
                            outFracs += fWrite
                        }
                    }
                }
            }
            outTimes += maxOf(endMs, outTimes.last())
            outFracs += 1f
            times = outTimes.toLongArray()
            fractions = outFracs.toFloatArray()
        } else {
            times = longArrayOf(line.startMs, maxOf(line.startMs + 1L, endMs))
            fractions = floatArrayOf(0f, 1f)
        }
        SingleStripPhrase(
            path = path,
            times = times,
            fractions = fractions,
            slopes = monotoneSlopes(times, fractions),
            centerY = (layout.top + layout.bottom) * 0.5f,
            contentWidth = (layout.right - layout.left).coerceAtLeast(0.01f),
        )
    }

    val opaqueInk = remember(inkColor) { inkColor.copy(alpha = 1f) }
    val opaqueAccent = remember(accentColor) { accentColor.copy(alpha = 1f) }
    val isLightInk = remember(opaqueInk) { opaqueInk.luminance() > 0.45f }
    val glowTint = remember(opaqueInk, opaqueAccent, isLightInk) {
        if (isLightInk) lerp(opaqueInk, opaqueAccent, 0.40f) else lerp(opaqueAccent, opaqueInk, 0.22f)
    }
    val wetTint = remember(opaqueInk, opaqueAccent, isLightInk) {
        if (isLightInk) lerp(Color.White, opaqueAccent, 0.28f) else lerp(opaqueAccent, opaqueInk, 0.22f)
    }

    val strokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val penGlowPaint = remember(density, glowTint, opaqueAccent, isLightInk) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                0f, 0f, 10.5f * density,
                if (isLightInk) {
                    intArrayOf(
                        Color.White.copy(alpha = 0.56f).toArgb(),
                        glowTint.copy(alpha = 0.24f).toArgb(),
                        opaqueAccent.copy(alpha = 0.05f).toArgb(),
                        0,
                    )
                } else {
                    intArrayOf(
                        opaqueAccent.copy(alpha = 0.30f).toArgb(),
                        opaqueAccent.copy(alpha = 0.08f).toArgb(),
                        0,
                    )
                },
                if (isLightInk) floatArrayOf(0f, 0.36f, 0.72f, 1f) else floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
    }
    val smoothScroll = remember(phraseData) { floatArrayOf(Float.NaN) }
    val lastDrawNs = remember(phraseData) { longArrayOf(-1L) }
    val frozenClockMs = remember(phraseData) { longArrayOf(-1L) }
    val stripTiers = remember { floatArrayOf(0.72f, 0.81f, 0.91f, 1.00f, 1.10f, 1.21f, 1.31f) }
    val entryProgress = remember(phraseData) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(phraseData, reduced) {
        if (reduced) {
            entryProgress.snapTo(1f)
        } else {
            entryProgress.snapTo(0f)
            entryProgress.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = entryProgress.value.coerceIn(0f, 1f)
                val eased = p * p * (3f - 2f * p)
                alpha = eased
                translationY = (1f - eased) * 5.dp.toPx()
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.05f to Color.Black,
                        0.92f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        val data = phraseData ?: return@Canvas
        val path = data.path
        if (path.count < 2 || path.length <= 0f) return@Canvas

        val rawNowMs = clock.longValue
        val effectiveMs = if (holdOnExit) {
            val held = frozenClockMs[0]
            if (held >= 0L) held else data.times.last()
        } else {
            frozenClockMs[0] = rawNowMs
            rawNowMs
        }
        val nowMs = effectiveMs.toDouble()
        val frac = data.fractionAt(nowMs)
        val reveal = frac * path.length

        val emScale = (size.height * 0.68f) / (LineHand.ASCENT + LineHand.DESCENT)
        val px = 1f / emScale
        val viewW = size.width / emScale

        if (reveal <= 0f) {
            // Antes del primer trazo, muestra el brillo suave de la pluma preparada al inicio
            // para evitar un recorte completamente vacío al entrar la frase.
            val pulse = 0.55f + 0.45f * kotlin.math.sin((System.nanoTime() / 220_000_000.0)).toFloat()
            val initX = path.xAt(0f)
            val initY = path.yAt(0f)
            drawIntoCanvas { composeCanvas ->
                val canvas = composeCanvas.nativeCanvas
                canvas.save()
                canvas.translate(0f, size.height * 0.5f)
                canvas.scale(emScale, emScale)
                canvas.translate(0.14f, -data.centerY)
                if (!reduced) {
                    canvas.save()
                    canvas.translate(initX, initY)
                    canvas.scale(px * (0.75f + 0.25f * pulse), px * (0.75f + 0.25f * pulse))
                    canvas.drawCircle(0f, 0f, 9f * density, penGlowPaint)
                    canvas.restore()
                }
                fillPaint.color = opaqueInk.copy(alpha = 0.45f * pulse).toArgb()
                canvas.drawCircle(initX, initY, 1.8f * density * px, fillPaint)
                canvas.restore()
            }
            return@Canvas
        }

        val nowNs = System.nanoTime()
        val dt = if (lastDrawNs[0] < 0L) 1f / 60f else ((nowNs - lastDrawNs[0]) / 1e9f).coerceIn(0.001f, 0.05f)
        lastDrawNs[0] = nowNs

        val penX = path.xAt(reveal)
        val penY = path.yAt(reveal)
        val penDown = path.inkAt(reveal) && frac > 0f && frac < 1f

        val targetScrollLeft = if (data.contentWidth <= viewW - 0.3f) {
            -0.14f
        } else {
            (penX - viewW * 0.74f).coerceIn(-0.14f, (data.contentWidth - viewW + 0.32f).coerceAtLeast(-0.14f))
        }
        val scrollLeft = if (smoothScroll[0].isNaN() || reduced) {
            targetScrollLeft
        } else {
            val blend = 1f - exp(-dt * 8f)
            smoothScroll[0] + (targetScrollLeft - smoothScroll[0]) * blend
        }
        smoothScroll[0] = scrollLeft

        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            canvas.save()
            canvas.clipRect(0f, 0f, size.width, size.height)
            canvas.translate(0f, size.height * 0.5f)
            canvas.scale(emScale, emScale)
            canvas.translate(-scrollLeft, -data.centerY)

            val full = reveal >= path.length
            val segment = if (full) path.segments else path.segmentAt(reveal)
            val segFrac = if (full) 0f else path.fractionIn(segment, reveal)
            val runs = path.runs
            val weights = path.runWeights

            // 1. Whisper-soft outer glow pass behind strokes (saveLayerAlpha prevents joint beading).
            if (!reduced && isLightInk) {
                val glowSave = canvas.saveLayerAlpha(scrollLeft - 0.5f, data.centerY - 2f, scrollLeft + viewW + 0.5f, data.centerY + 2f, 42)
                strokePaint.color = glowTint.toArgb()
                strokePaint.strokeWidth = 3.8f * density * px
                var rGlow = 0
                while (rGlow < runs.size) {
                    val start = runs[rGlow]
                    val end = runs[rGlow + 1]
                    val kind = runs[rGlow + 2].toByte()
                    rGlow += 3
                    if (start >= segment && !(start == segment && segFrac > 0f)) break
                    if (kind == Ink.LIFT || kind == Ink.HAIR) continue
                    val whole = minOf(end, segment) - start
                    if (whole > 0) canvas.drawLines(path.lines, start * 4, whole * 4, strokePaint)
                    if (segment in start until end && segFrac > 0f) {
                        val i = segment * 4
                        val l = path.lines
                        canvas.drawLine(l[i], l[i + 1], l[i] + (l[i + 2] - l[i]) * segFrac, l[i + 1] + (l[i + 3] - l[i + 1]) * segFrac, strokePaint)
                    }
                }
                canvas.restoreToCount(glowSave)
            }

            // 2. Quiet hairlines first (bounded alpha layer avoids overlap beading), then crisp letters.
            val hairSave = canvas.saveLayerAlpha(scrollLeft - 0.5f, data.centerY - 2f, scrollLeft + viewW + 0.5f, data.centerY + 2f, 88)
            strokePaint.color = opaqueInk.toArgb()
            strokePaint.strokeWidth = 0.95f * density * px
            var rHair = 0
            while (rHair < runs.size) {
                val start = runs[rHair]
                val end = runs[rHair + 1]
                val kind = runs[rHair + 2].toByte()
                rHair += 3
                if (start >= segment && !(start == segment && segFrac > 0f)) break
                if (kind != Ink.HAIR) continue
                val whole = minOf(end, segment) - start
                if (whole > 0) canvas.drawLines(path.lines, start * 4, whole * 4, strokePaint)
                if (segment in start until end && segFrac > 0f) {
                    val i = segment * 4
                    val l = path.lines
                    canvas.drawLine(l[i], l[i + 1], l[i] + (l[i + 2] - l[i]) * segFrac, l[i + 1] + (l[i + 3] - l[i + 1]) * segFrac, strokePaint)
                }
            }
            canvas.restoreToCount(hairSave)

            // 3. Calligraphic variable-width lettering pass (opaque ink).
            var r = 0
            var runIdx = 0
            strokePaint.color = opaqueInk.toArgb()
            while (r < runs.size) {
                val start = runs[r]
                val end = runs[r + 1]
                val kind = runs[r + 2].toByte()
                r += 3
                val tier = if (runIdx < weights.size) weights[runIdx].toInt() else InkPath.NEUTRAL_WEIGHT_TIER.toInt()
                runIdx++
                if (start >= segment && !(start == segment && segFrac > 0f)) break
                if (kind != Ink.LETTER) continue
                val mult = stripTiers[tier.coerceIn(0, stripTiers.lastIndex)]
                strokePaint.strokeWidth = 1.72f * mult * density * px
                val whole = minOf(end, segment) - start
                if (whole > 0) {
                    canvas.drawLines(path.lines, start * 4, whole * 4, strokePaint)
                }
                if (segment in start until end && segFrac > 0f) {
                    val i = segment * 4
                    val l = path.lines
                    canvas.drawLine(l[i], l[i + 1], l[i] + (l[i + 2] - l[i]) * segFrac, l[i + 1] + (l[i + 3] - l[i + 1]) * segFrac, strokePaint)
                }
            }

            // 4. Wet-ink highlight trailing the nib + refined pen tip.
            if (penDown || (reveal > 0f && reveal < path.length)) {
                if (!reduced && penDown && reveal > 0f) {
                    val wetFrom = (reveal - 0.55f).coerceAtLeast(0f)
                    val a = path.segmentAt(wetFrom)
                    val bSeg = path.segmentAt(reveal)
                    val l = path.lines
                    val wetAlphaInt = if (isLightInk) 92 else 72
                    val wetSave = canvas.saveLayerAlpha(scrollLeft - 0.5f, data.centerY - 2f, scrollLeft + viewW + 0.5f, data.centerY + 2f, wetAlphaInt)
                    strokePaint.color = wetTint.toArgb()
                    strokePaint.strokeWidth = 2.25f * density * px
                    for (seg in a..bSeg) {
                        if (path.kinds[seg] == Ink.LIFT) continue
                        val f0 = if (seg == a) path.fractionIn(seg, wetFrom) else 0f
                        val f1 = if (seg == bSeg) path.fractionIn(seg, reveal) else 1f
                        if (f1 <= f0) continue
                        val k = seg * 4
                        val dx = l[k + 2] - l[k]
                        val dy = l[k + 3] - l[k + 1]
                        canvas.drawLine(l[k] + dx * f0, l[k + 1] + dy * f0, l[k] + dx * f1, l[k + 1] + dy * f1, strokePaint)
                    }
                    canvas.restoreToCount(wetSave)
                }
                val liftScale = if (penDown) 1f else 0.42f
                if (!reduced) {
                    canvas.save()
                    canvas.translate(penX, penY)
                    canvas.scale(px * liftScale, px * liftScale)
                    canvas.drawCircle(0f, 0f, 10.5f * density, penGlowPaint)
                    if (penDown) {
                        strokePaint.color = (if (isLightInk) Color.White else wetTint).copy(alpha = 0.40f).toArgb()
                        strokePaint.strokeWidth = 0.8f * density
                        val arm = 4.2f * density
                        canvas.drawLine(-arm, 0f, arm, 0f, strokePaint)
                        canvas.drawLine(0f, -arm, 0f, arm, strokePaint)
                    }
                    canvas.restore()
                }
                fillPaint.color = if (penDown) opaqueInk.toArgb() else opaqueInk.copy(alpha = 0.30f).toArgb()
                canvas.drawCircle(penX, penY, 1.95f * liftScale * density * px, fillPaint)
            }
            canvas.restore()
        }
    }
}

private class SingleStripPhrase(
    val path: InkPath,
    val times: LongArray,
    val fractions: FloatArray,
    val slopes: FloatArray,
    val centerY: Float,
    val contentWidth: Float,
) {
    fun fractionAt(timeMs: Double): Float {
        if (timeMs <= times[0]) return fractions[0]
        if (timeMs >= times[times.size - 1]) return fractions[fractions.size - 1]
        var i = 0
        while (i < times.size - 2 && times[i + 1] <= timeMs) i++
        val span = (times[i + 1] - times[i]).toFloat()
        if (span <= 0f) return fractions[i + 1]
        val t = ((timeMs - times[i]) / span).toFloat()
        val t2 = t * t
        val t3 = t2 * t
        val f = (2 * t3 - 3 * t2 + 1) * fractions[i] + (t3 - 2 * t2 + t) * span * slopes[i] +
            (-2 * t3 + 3 * t2) * fractions[i + 1] + (t3 - t2) * span * slopes[i + 1]
        return f.coerceIn(fractions[i], fractions[i + 1])
    }
}

/**
 * Characters the hand doesn't write (another script, a symbol), traced from the system font's
 * outline so the pen still draws them as line. Slanted like the hand, sized to its
 * x-height, cached; thread-safe (the composition is prepared off the main thread).
 */
internal class OutlineGlyphs {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT
        textSize = TEXT_SIZE
    }
    private val path = Path()
    private val cache = HashMap<Int, Glyph?>()
    private val words = HashMap<String, Glyph?>()

    fun glyph(codePoint: Int): Glyph? = synchronized(this) {
        if (cache.containsKey(codePoint)) return cache[codePoint]
        build(codePoint).also { cache[codePoint] = it }
    }

    /**
     * A word with letters the hand doesn't write, traced whole; null for a word it does. Joined
     * scripts only take their right shapes as words: traced one by one, Urdu's letters came out
     * unjoined and backwards, and Hindi's lost their vowel signs' places. Upright, as the script's own
     * forms are, and gone through in reading order.
     */
    fun word(word: String): Glyph? = synchronized(this) {
        if (handWrites(word)) return null
        if (words.containsKey(word)) return words[word]
        buildWord(word).also { words[word] = it }
    }

    private fun handWrites(word: String): Boolean {
        var i = 0
        while (i < word.length) {
            val cp = word.codePointAt(i)
            if (Character.isLetter(cp) && LineHand.glyph(cp) == null) return false
            i += Character.charCount(cp)
        }
        return true
    }

    private fun buildWord(word: String): Glyph? {
        path.reset()
        paint.getTextPath(word, 0, word.length, 0f, 0f, path)
        // Joined letters overlap: as one outline, the pen doesn't draw the seams between them.
        val whole = Path()
        val traced = contours(if (whole.op(path, Path.Op.UNION)) whole else path, slant = 0f)
        val ordered = if (LinePhraseSetter.isRightToLeft(word)) traced.sortedByDescending { edge(it, right = true) } else traced.sortedBy { edge(it, right = false) }
        return Glyph.traced(ordered, (paint.measureText(word) / 100f).coerceAtLeast(0.2f))
    }

    /** The contour's furthest x on one side (x and y alternate in it). */
    private fun edge(contour: FloatArray, right: Boolean): Float {
        var at = contour[0]
        for (i in contour.indices step 2) at = if (right) maxOf(at, contour[i]) else minOf(at, contour[i])
        return at
    }

    private fun build(codePoint: Int): Glyph? {
        if (Character.isWhitespace(codePoint) || Character.getType(codePoint) == Character.CONTROL.toInt()) return null
        val text = String(Character.toChars(codePoint))
        path.reset()
        paint.getTextPath(text, 0, text.length, 0f, 0f, path)
        val advance = paint.measureText(text) / 100f
        return Glyph.traced(contours(path, SLANT), advance.coerceAtLeast(0.2f))
    }

    private fun contours(path: Path, slant: Float): List<FloatArray> {
        val points = path.approximate(0.6f)
        val contours = ArrayList<FloatArray>()
        val current = FloatList(64)
        var lastFraction = -1f
        var i = 0
        while (i + 2 < points.size) {
            val fraction = points[i]
            // Two points with the same fraction: the path moves to a new contour.
            if (fraction == lastFraction && current.size > 0) {
                if (current.size >= 4) contours += current.toArray()
                current.clear()
            }
            val x = points[i + 1]
            val y = points[i + 2]
            current.add((x - y * slant) / 100f, y / 100f)
            lastFraction = fraction
            i += 3
        }
        if (current.size >= 4) contours += current.toArray()
        return contours
    }

    private companion object {
        /** Sized so the system font's x-height meets the hand's (half an em). */
        const val TEXT_SIZE = 92f
        const val SLANT = 0.16f
    }
}

private const val PAUSED_POLL_MS = 100L
