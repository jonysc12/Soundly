package com.soundly.ui.componentes.Lyrics_fullscreen

import android.graphics.PathMeasure
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import android.graphics.Path as AndroidPath

/**
 * Tipografía cursiva manuscrita profesional (`Satisfy-Regular.ttf`).
 */
internal val HandwritingFontFamily: FontFamily = FontFamily(Font(R.font.mochi_cursive))

private val MochiStrokeEasing = CubicBezierEasing(0.3f, 0.15f, 0.35f, 1f)
private val MochiLetterEasing = CubicBezierEasing(0.32f, 0.12f, 0.5f, 0.9f)

private const val FAST_WORD_THRESHOLD_MS = 220L
private const val FAST_WORD_MIN_VISUAL_MS = 155L

/**
 * Determina si las letras actuales tienen sincronización palabra por palabra real
 * (necesaria para el estilo de escritura manuscrita Mochi).
 */
internal fun hasWordByWordLyrics(
    lyrics: LyricsUiState,
    lines: List<StructuredLyricLine> = lyrics.structuredLines,
): Boolean {
    if (lyrics.timingMode == LyricsTimingMode.GENERATED_WORD) return false
    if (lyrics.timingMode == LyricsTimingMode.LINE) return false
    return lyrics.timingMode == LyricsTimingMode.WORD || lines.any { it.words.isNotEmpty() }
}

private data class LineAnchorPoints(
    val startLocal: Offset,
    val endLocal: Offset,
)

/**
 * Escenario de letras en estilo "Escritura" (Handwritten Cursive):
 * - Usa tipografía manuscrita profesional (`Satisfy`) con revelado continuo suave
 *   de punta de tinta (sin cortes duros ni doble contorno artificial).
 * - Mantiene un `LazyColumn` con auto-scroll centrado para que la línea actual
 *   siempre sea visible y el historial suba suavemente atenuado.
 * - Une el final de cada línea con el principio de la siguiente mediante un lazo
 *   caligráfico fino y delicado.
 */
@Composable
internal fun MochiWritingLyricsStage(
    lines: List<StructuredLyricLine>,
    clock: MutableLongState,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 38.sp,
        lineHeight = 48.sp,
        fontWeight = FontWeight.Normal,
    ),
    textColor: Color = Color.White,
    nibColor: Color = textColor,
    textAlign: TextAlign = TextAlign.Start,
    showTranslation: Boolean = true,
    onStageTap: (() -> Unit)? = null,
) {
    val cursiveStyle = remember(textStyle, textAlign) {
        textStyle.copy(
            fontFamily = HandwritingFontFamily,
            fontWeight = FontWeight.Normal,
            textAlign = textAlign,
        )
    }

    val activeIndex by remember(lines, clock) {
        derivedStateOf { resolveActiveLine(lines, clock.longValue) }
    }
    val effectiveIndex = activeIndex.coerceAtLeast(0).coerceAtMost((lines.size - 1).coerceAtLeast(0))

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = effectiveIndex)
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var isUserScrolling by remember { mutableStateOf(false) }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            isUserScrolling = true
        } else if (isUserScrolling) {
            delay(2800)
            isUserScrolling = false
        }
    }

    LaunchedEffect(lines) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(effectiveIndex)
        }
    }

    // Auto-scroll centrado garantizado en cada cambio de línea
    LaunchedEffect(effectiveIndex, isUserScrolling, lines.size) {
        if (lines.isEmpty() || isUserScrolling) return@LaunchedEffect
        val layoutInfo = listState.layoutInfo
        val viewportHeight = layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
        if (viewportHeight > 0) {
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == effectiveIndex }
            val itemHeight = targetItem?.size ?: (viewportHeight / 4)
            val centerOffset = -(viewportHeight / 2 - itemHeight / 2)
            if (targetItem == null && abs(listState.firstVisibleItemIndex - effectiveIndex) > 6) {
                listState.scrollToItem(index = effectiveIndex, scrollOffset = centerOffset)
            } else {
                listState.animateScrollToItem(index = effectiveIndex, scrollOffset = centerOffset)
            }
        } else {
            listState.animateScrollToItem(index = effectiveIndex)
        }
    }

    val lineCoords = remember(lines) { mutableStateMapOf<Int, LayoutCoordinates>() }
    val lineAnchors = remember(lines) { mutableStateMapOf<Int, LineAnchorPoints>() }
    var stageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var stageHeightPx by remember { mutableIntStateOf(0) }

    val clickModifier = if (onStageTap != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onStageTap,
        )
    } else {
        Modifier
    }

    val density = LocalDensity.current
    val connectorStrokePx = with(density) { 1.6.dp.toPx() }
    val connectorStroke = remember(connectorStrokePx) {
        Stroke(width = connectorStrokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val scratchMeasure = remember { PathMeasure() }
    val scratchAndroid = remember { AndroidPath() }
    val scratchSegment = remember { AndroidPath() }
    val scratchCompose = remember { Path() }
    val connectorPosTan = remember { FloatArray(2) }

    val verticalPadDp = with(density) { (stageHeightPx * 0.36f).toDp() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(clickModifier)
            .clipToBounds()
            .onSizeChanged { stageHeightPx = it.height }
            .onGloballyPositioned { stageCoords = it }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val maskBrush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.16f to Color.Black,
                    0.88f to Color.Black,
                    1f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
                }
            }
            .padding(horizontal = 26.dp),
    ) {
        // Lazo caligráfico fino conectando la última palabra de la línea anterior con la siguiente
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sCoords = stageCoords
            if (sCoords != null && sCoords.isAttached) {
                val nowMs = clock.longValue
                val visible = listState.layoutInfo.visibleItemsInfo
                for (item in visible) {
                    val idx = item.index
                    if (idx <= 0 || idx > effectiveIndex) continue
                    val prevCoords = lineCoords[idx - 1]?.takeIf { it.isAttached } ?: continue
                    val currCoords = lineCoords[idx]?.takeIf { it.isAttached } ?: continue
                    val prevAnchor = lineAnchors[idx - 1] ?: continue
                    val currAnchor = lineAnchors[idx] ?: continue
                    val prevLine = lines.getOrNull(idx - 1) ?: continue
                    val currLine = lines.getOrNull(idx) ?: continue

                    val from = sCoords.localPositionOf(prevCoords, prevAnchor.endLocal)
                    val to = sCoords.localPositionOf(currCoords, currAnchor.startLocal)

                    val gap = currLine.startMs - prevLine.endMs
                    val animStartMs: Long
                    val animDurMs: Long
                    if (gap > 70L) {
                        animStartMs = prevLine.endMs
                        animDurMs = gap.coerceIn(150L, 420L)
                    } else {
                        animStartMs = (currLine.startMs - 110L).coerceAtLeast(0L)
                        animDurMs = 200L
                    }

                    val progress = if (idx < effectiveIndex) {
                        1f
                    } else {
                        val t = ((nowMs - animStartMs).toFloat() / animDurMs).coerceIn(0f, 1f)
                        MochiStrokeEasing.transform(t)
                    }
                    if (progress <= 0.01f) continue

                    val age = effectiveIndex - idx
                    val connectorAlpha = when (age) {
                        0 -> 0.52f
                        1 -> 0.28f
                        else -> 0.12f
                    }

                    drawDelicateConnector(
                        from = from,
                        to = to,
                        progress = progress,
                        isActive = idx == effectiveIndex,
                        baseColor = textColor,
                        nibColor = nibColor,
                        alpha = connectorAlpha,
                        strokePx = connectorStrokePx,
                        stroke = connectorStroke,
                        measure = scratchMeasure,
                        androidPath = scratchAndroid,
                        segmentPath = scratchSegment,
                        composePath = scratchCompose,
                        posTan = connectorPosTan,
                    )
                }
            }
        }

        val blurSteps = 4
        val maxBlurPx = with(density) { 1.2.dp.toPx() }
        val cachedBlurEffects = remember(maxBlurPx) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && maxBlurPx > 0.5f) {
                Array<RenderEffect?>(blurSteps + 1) { step ->
                    if (step == 0) {
                        null
                    } else {
                        val radius = maxBlurPx * step / blurSteps
                        AndroidRenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).asComposeRenderEffect()
                    }
                }
            } else {
                null
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = verticalPadDp, bottom = verticalPadDp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            userScrollEnabled = true,
        ) {
            itemsIndexed(lines, key = { idx, line -> "${idx}_${line.startMs}" }) { idx, line ->
                val isCurrent = idx == effectiveIndex
                val isPast = idx < effectiveIndex
                val distance = abs(idx - effectiveIndex)

                val targetAlpha = when {
                    isCurrent -> 1f
                    isPast && distance == 1 -> 0.42f
                    isPast && distance == 2 -> 0.22f
                    isPast -> 0.10f
                    else -> 0f
                }
                val lineAlphaState = animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    label = "mochiLineAlpha_$idx",
                )
                val targetBlurPx = with(density) {
                    when {
                        isCurrent -> 0f
                        isPast && distance >= 2 -> 1.2.dp.toPx()
                        else -> 0f
                    }
                }
                val lineBlurPxState = animateFloatAsState(
                    targetValue = targetBlurPx,
                    animationSpec = tween(durationMillis = 320),
                    label = "mochiLineBlur_$idx",
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { lineCoords[idx] = it }
                        .graphicsLayer {
                            alpha = lineAlphaState.value
                            renderEffect = if (cachedBlurEffects != null && maxBlurPx > 0.5f) {
                                val step = ((lineBlurPxState.value / maxBlurPx).coerceIn(0f, 1f) * blurSteps)
                                    .roundToInt()
                                    .coerceIn(0, blurSteps)
                                cachedBlurEffects[step]
                            } else {
                                null
                            }
                        },
                ) {
                    MochiWritingLineView(
                        line = line,
                        clock = clock,
                        textStyle = cursiveStyle,
                        textColor = textColor,
                        nibColor = nibColor,
                        textAlign = textAlign,
                        showTranslation = showTranslation && isCurrent,
                        forceCompleted = isPast,
                        onAnchorsMeasured = { startLocal, endLocal ->
                            lineAnchors[idx] = LineAnchorPoints(startLocal, endLocal)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDelicateConnector(
    from: Offset,
    to: Offset,
    progress: Float,
    isActive: Boolean,
    baseColor: Color,
    nibColor: Color,
    alpha: Float,
    strokePx: Float,
    stroke: Stroke,
    measure: PathMeasure,
    androidPath: AndroidPath,
    segmentPath: AndroidPath,
    composePath: Path,
    posTan: FloatArray,
) {
    val dy = (to.y - from.y).coerceAtLeast(16f)
    val midY = (from.y + to.y) * 0.5f
    val outX = (from.x + 38f).coerceAtMost(size.width - 8f)
    val inX = (to.x - 28f).coerceAtLeast(6f)
    val midX = ((from.x + to.x) * 0.5f).coerceIn(20f, size.width - 20f)

    androidPath.reset()
    androidPath.moveTo(from.x, from.y)
    androidPath.cubicTo(
        outX,
        from.y + dy * 0.14f,
        outX + 6f,
        midY - dy * 0.05f,
        midX,
        midY,
    )
    androidPath.cubicTo(
        inX - 16f,
        midY + dy * 0.12f,
        inX,
        to.y + dy * 0.08f,
        to.x,
        to.y,
    )

    measure.setPath(androidPath, false)
    val totalLen = measure.length
    if (totalLen <= 1f) return

    val drawLen = totalLen * progress.coerceIn(0f, 1f)
    segmentPath.reset()
    measure.getSegment(0f, drawLen, segmentPath, true)
    composePath.asAndroidPath().set(segmentPath)

    drawPath(
        path = composePath,
        brush = Brush.linearGradient(
            colors = listOf(
                baseColor.copy(alpha = alpha * 0.35f),
                baseColor.copy(alpha = alpha),
            ),
            start = from,
            end = to,
        ),
        style = stroke,
    )

    if (isActive && progress < 0.99f && measure.getPosTan(drawLen, posTan, null)) {
        val tip = Offset(posTan[0], posTan[1])
        drawGlowingNib(tip = tip, nibColor = nibColor, radiusPx = strokePx * 4.5f)
    }
}

private fun DrawScope.drawGlowingNib(
    tip: Offset,
    nibColor: Color,
    radiusPx: Float,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f),
                nibColor.copy(alpha = 0.45f),
                nibColor.copy(alpha = 0f),
            ),
            center = tip,
            radius = radiusPx,
        ),
        radius = radiusPx,
        center = tip,
    )
    drawCircle(
        color = Color.White,
        radius = radiusPx * 0.22f,
        center = tip,
    )
}

@Composable
internal fun MochiWritingLineView(
    line: StructuredLyricLine,
    clock: MutableLongState,
    textStyle: TextStyle,
    textColor: Color,
    nibColor: Color,
    textAlign: TextAlign,
    showTranslation: Boolean,
    modifier: Modifier = Modifier,
    forceCompleted: Boolean = false,
    onAnchorsMeasured: ((startLocal: Offset, endLocal: Offset) -> Unit)? = null,
) {
    val words = line.words
    val lineText = remember(line.text, words) {
        if (words.isEmpty()) line.text else buildLineText(words)
    }
    val spans = remember(lineText, words) { wordSpans(lineText, words) }
    val alignedStyle = remember(textStyle, textAlign) {
        textStyle.copy(
            fontFamily = HandwritingFontFamily,
            fontWeight = FontWeight.Normal,
            textAlign = textAlign,
        )
    }

    val lineEndEffectiveMs = remember(words, line.startMs, line.endMs) {
        if (words.isEmpty()) {
            line.startMs
        } else {
            val lastWord = words.last()
            val lastRawDur = (lastWord.endMs - lastWord.startMs).coerceAtLeast(1L)
            val lastEffectiveEnd = lastWord.startMs +
                if (lastRawDur < FAST_WORD_THRESHOLD_MS) lastRawDur.coerceAtLeast(FAST_WORD_MIN_VISUAL_MS) else lastRawDur
            maxOf(lastEffectiveEnd, line.endMs)
        }
    }
    val firstWordStartMs = remember(words, line.startMs) {
        words.firstOrNull()?.startMs ?: line.startMs
    }
    val phase by remember(forceCompleted, firstWordStartMs, lineEndEffectiveMs, clock, words) {
        derivedStateOf {
            if (forceCompleted) {
                PHASE_AFTER
            } else {
                val now = clock.longValue
                when {
                    words.isEmpty() -> if (now >= line.startMs) PHASE_AFTER else PHASE_BEFORE
                    now < firstWordStartMs -> PHASE_BEFORE
                    now >= lineEndEffectiveMs -> PHASE_AFTER
                    else -> PHASE_MOVING
                }
            }
        }
    }

    var textLayout by remember(lineText, alignedStyle) { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val featherWidthPx = with(density) { 22.dp.toPx() }
    val nibRadiusPx = with(density) { 8.dp.toPx() }

    LaunchedEffect(textLayout, lineText) {
        val layout = textLayout ?: return@LaunchedEffect
        if (onAnchorsMeasured != null && lineText.isNotEmpty()) {
            val firstIdx = lineText.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val lastIdx = lineText.indexOfLast { it.isLetterOrDigit() }.takeIf { it >= 0 }
                ?: lineText.indexOfLast { !it.isWhitespace() }.coerceAtLeast(0)
            val firstBox = layout.getBoundingBox(firstIdx)
            val lastBox = layout.getBoundingBox(lastIdx)
            val firstLine = layout.getLineForOffset(firstIdx)
            val lastLine = layout.getLineForOffset(lastIdx)
            val startLocal = Offset(firstBox.left, layout.getLineBaseline(firstLine) - firstBox.height * 0.22f)
            val endLocal = Offset(lastBox.right, layout.getLineBaseline(lastLine) - lastBox.height * 0.12f)
            onAnchorsMeasured(startLocal, endLocal)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = lineText,
                style = alignedStyle,
                color = textColor,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        compositingStrategy = if (phase == PHASE_MOVING) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .drawWithContent {
                        when (phase) {
                            PHASE_BEFORE -> return@drawWithContent
                            PHASE_AFTER -> {
                                drawContent()
                                return@drawWithContent
                            }
                        }
                        val layout = textLayout
                        if (layout == null || words.isEmpty()) {
                            drawContent()
                            return@drawWithContent
                        }

                        val nowMs = clock.longValue
                        val penState = computePenStateAt(
                            layout = layout,
                            text = lineText,
                            words = words,
                            spans = spans,
                            lineStartMs = line.startMs,
                            lineEndMs = line.endMs,
                            nowMs = nowMs,
                        )

                        if (penState.isAllHidden) return@drawWithContent
                        if (penState.isAllDone) {
                            drawContent()
                            return@drawWithContent
                        }

                        // Dibujamos cada renglón del TextLayoutResult revelado hasta `penState.penX`
                        val activeRow = penState.activeRow
                        for (row in 0 until layout.lineCount) {
                            val rowTop = layout.getLineTop(row) - 10f
                            val rowBottom = layout.getLineBottom(row) + 10f
                            val rowLeft = layout.getLineLeft(row) - 16f
                            val rowRight = layout.getLineRight(row) + 24f

                            if (row < activeRow) {
                                clipRect(rowLeft, rowTop, rowRight, rowBottom) {
                                    this@drawWithContent.drawContent()
                                }
                            } else if (row == activeRow) {
                                val revealX = penState.penX
                                val fadeStart = (revealX - featherWidthPx).coerceAtLeast(rowLeft)
                                val fadeEnd = (revealX + featherWidthPx * 0.35f).coerceAtMost(rowRight)

                                clipRect(rowLeft, rowTop, fadeEnd, rowBottom) {
                                    this@drawWithContent.drawContent()
                                    if (fadeEnd > fadeStart + 1f) {
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                0f to Color.Black,
                                                ((fadeStart - rowLeft) / (fadeEnd - rowLeft)).coerceIn(0f, 1f) to Color.Black,
                                                1f to Color.Transparent,
                                                startX = rowLeft,
                                                endX = fadeEnd,
                                            ),
                                            topLeft = Offset(rowLeft, rowTop),
                                            size = androidx.compose.ui.geometry.Size(fadeEnd - rowLeft, rowBottom - rowTop),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                            }
                        }

                        // Punta luminosa delicada en el frente de escritura
                        penState.nibTip?.let { tip ->
                            drawGlowingNib(tip = tip, nibColor = nibColor, radiusPx = nibRadiusPx)
                        }
                    },
            )
        }

        if (showTranslation && !line.translation.isNullOrBlank()) {
            val transStarted by remember(line.startMs, clock) { derivedStateOf { clock.longValue >= line.startMs } }
            val transProgress = animateFloatAsState(
                targetValue = if (transStarted) 1f else 0f,
                animationSpec = tween(durationMillis = 320, easing = MochiLetterEasing),
                label = "mochiTranslationReveal",
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = line.translation,
                style = remember(alignedStyle, textStyle) {
                    alignedStyle.copy(
                        fontFamily = FontFamily.Default,
                        fontSize = (textStyle.fontSize.value * 0.44f).sp,
                        lineHeight = (textStyle.lineHeight.value * 0.44f).sp,
                        fontWeight = FontWeight.Medium,
                    )
                },
                color = textColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = 0.65f * transProgress.value },
            )
        }
    }
}

private data class PenWriteState(
    val isAllHidden: Boolean = false,
    val isAllDone: Boolean = false,
    val activeRow: Int = 0,
    val penX: Float = 0f,
    val nibTip: Offset? = null,
)

private fun computePenStateAt(
    layout: TextLayoutResult,
    text: String,
    words: List<TimedWord>,
    spans: List<IntRange>,
    lineStartMs: Long,
    lineEndMs: Long,
    nowMs: Long,
): PenWriteState {
    if (text.isEmpty() || words.isEmpty()) {
        return if (nowMs >= lineStartMs) PenWriteState(isAllDone = true) else PenWriteState(isAllHidden = true)
    }

    val firstWordStart = words.first().startMs
    if (nowMs < firstWordStart) return PenWriteState(isAllHidden = true)

    val lastWord = words.last()
    val lastRawDur = (lastWord.endMs - lastWord.startMs).coerceAtLeast(1L)
    val lastEffectiveEnd = lastWord.startMs + (if (lastRawDur < FAST_WORD_THRESHOLD_MS) lastRawDur.coerceAtLeast(FAST_WORD_MIN_VISUAL_MS) else lastRawDur)
    if (nowMs >= lastEffectiveEnd && nowMs >= lineEndMs) {
        return PenWriteState(isAllDone = true)
    }

    for (wIdx in words.indices) {
        val word = words[wIdx]
        val span = spans.getOrNull(wIdx) ?: continue
        if (span.isEmpty()) continue

        val rawDur = (word.endMs - word.startMs).coerceAtLeast(1L)
        val effectiveDur = if (rawDur < FAST_WORD_THRESHOLD_MS) rawDur.coerceAtLeast(FAST_WORD_MIN_VISUAL_MS) else rawDur
        val wordEnd = word.startMs + effectiveDur

        if (nowMs < word.startMs) {
            // Estamos en la pausa entre la palabra anterior y esta: dejamos la pluma en el final de la palabra anterior
            val prevSpan = spans.getOrNull(wIdx - 1) ?: return PenWriteState(isAllHidden = true)
            val endChar = prevSpan.last.coerceIn(0, text.lastIndex)
            val box = layout.getBoundingBox(endChar)
            val row = layout.getLineForOffset(endChar)
            val tipY = layout.getLineBaseline(row) - box.height * 0.22f
            return PenWriteState(
                activeRow = row,
                penX = box.right,
                nibTip = Offset(box.right, tipY),
            )
        }

        if (nowMs < wordEnd) {
            val rawFrac = ((nowMs - word.startMs).toFloat() / effectiveDur).coerceIn(0f, 1f)
            val easedFrac = MochiLetterEasing.transform(rawFrac)
            val charProgress = easedFrac * span.count()
            val wholeIdx = floor(charProgress).toInt().coerceIn(0, span.count() - 1)
            val charFrac = (charProgress - wholeIdx).coerceIn(0f, 1f)

            val activeCharIndex = (span.first + wholeIdx).coerceIn(0, text.lastIndex)
            val box = layout.getBoundingBox(activeCharIndex)
            val row = layout.getLineForOffset(activeCharIndex)
            val penX = box.left + box.width * charFrac
            val tipY = layout.getLineBaseline(row) - box.height * (0.20f + 0.14f * kotlin.math.sin(charFrac * Math.PI).toFloat())

            return PenWriteState(
                activeRow = row,
                penX = penX,
                nibTip = Offset(penX, tipY),
            )
        }
    }

    return PenWriteState(isAllDone = true)
}

/**
 * Vista previa en vivo para la pantalla de Ajustes de Letras.
 */
@Composable
internal fun MochiWritingPreview(
    modifier: Modifier = Modifier,
    textColor: Color = LocalContentColor.current,
    nibColor: Color = MaterialTheme.colorScheme.primary,
) {
    val sampleLines = remember {
        listOf(
            StructuredLyricLine(
                text = "'til the two lines formed a circle",
                startMs = 0L,
                endMs = 2_400L,
                words = listOf(
                    TimedWord("'til", 0L, 320L),
                    TimedWord("the", 320L, 520L),
                    TimedWord("two", 520L, 840L),
                    TimedWord("lines", 840L, 1_240L),
                    TimedWord("formed", 1_240L, 1_660L),
                    TimedWord("a", 1_660L, 1_820L),
                    TimedWord("circle", 1_820L, 2_380L),
                ),
            ),
            StructuredLyricLine(
                text = "and i melt with you",
                startMs = 2_650L,
                endMs = 4_850L,
                words = listOf(
                    TimedWord("and", 2_650L, 3_000L),
                    TimedWord("i", 3_000L, 3_250L),
                    TimedWord("melt", 3_250L, 3_780L),
                    TimedWord("with", 3_780L, 4_220L),
                    TimedWord("you", 4_220L, 4_820L),
                ),
            ),
            StructuredLyricLine(
                text = "now i see the world in purple",
                startMs = 5_100L,
                endMs = 7_600L,
                words = listOf(
                    TimedWord("now", 5_100L, 5_310L),
                    TimedWord("i", 5_310L, 5_470L),
                    TimedWord("see", 5_470L, 5_790L),
                    TimedWord("the", 5_790L, 5_970L),
                    TimedWord("world", 5_970L, 6_500L),
                    TimedWord("in", 6_500L, 6_730L),
                    TimedWord("purple", 6_730L, 7_520L),
                ),
            ),
        )
    }

    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val totalLoopMs = 8_200L
        val startNs = System.nanoTime()
        while (isActive) {
            withFrameNanos { frameNs ->
                clock.longValue = ((frameNs - startNs) / 1_000_000L) % totalLoopMs
            }
        }
    }

    MochiWritingLyricsStage(
        lines = sampleLines,
        clock = clock,
        textStyle = MaterialTheme.typography.titleLarge.copy(
            fontSize = 27.sp,
            lineHeight = 35.sp,
            fontWeight = FontWeight.Normal,
        ),
        textColor = textColor,
        nibColor = nibColor,
        showTranslation = false,
        modifier = modifier,
    )
}
