package com.soundly.ui.componentes

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiSegmentedBehavior
import ui.feice.mochi.basic.MochiSegmentedColors
import ui.feice.mochi.basic.MochiSegmentedDefaults
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.jellyCrossScale
import ui.feice.mochi.effect.elastic.jellyStretch
import ui.feice.mochi.effect.elastic.rubberBand
import ui.feice.mochi.effect.shadow.drawMochiShadow
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val span = edge1 - edge0
    if (span <= 0f) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private val TrackPad = 2.dp
private const val ControlShadowAlpha = 0.22f
private const val SegmentMinFontScale = 0.8f

@Stable
private class VerticalSegmentedState(initialIndex: Int) {
    val pos = Animatable(initialIndex.toFloat())
    val tail = Animatable(initialIndex.toFloat())
    var pressedIndex by mutableIntStateOf(-1)
    var held by mutableStateOf(false)
    var finger by mutableFloatStateOf(initialIndex.toFloat())
    var widthPx by mutableFloatStateOf(0f)
    var rowHeightPx by mutableFloatStateOf(0f)
    var dragY by mutableFloatStateOf(0f)
}

/**
 * Selector segmentado vertical al estilo de Mochi `0.4.1`, construido sobre la física de
 * resorte, sombra suave (`drawMochiShadow` + `MochiTheme.shadows.contact`), contorno continuo G2
 * y respuesta háptica nativa de Mochi.
 */
@Composable
fun SoundlyVerticalSegmentedControl(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    items: ImmutableList<String>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    rowHeight: Dp = 42.dp,
    colors: MochiSegmentedColors = MochiSegmentedDefaults.colors(),
    behavior: MochiSegmentedBehavior = MochiSegmentedDefaults.behavior(height = rowHeight),
) {
    val n = items.size
    if (n == 0) return

    val density = LocalDensity.current
    val reduce = mochiReduceMotion()
    val haptics = rememberMochiHaptics(behavior.hapticProfile)
    val currentHaptics by rememberUpdatedState(haptics)
    val clampedInitial = selectedIndex.coerceIn(0, n - 1)
    val state = remember { VerticalSegmentedState(clampedInitial) }
    val current by rememberUpdatedState(clampedInitial)
    val currentOnSelect by rememberUpdatedState(onSelect)

    val padPx = with(density) { TrackPad.toPx() }
    val rowPx = with(density) { rowHeight.toPx() }
    val totalHeightPx = rowPx * n + padPx * 2f
    val maxPullY = with(density) { 10.dp.toPx() }
    val shadow = MochiTheme.shadows.contact
    val dark = MochiTheme.colorScheme.isDark
    val resolvedShadow = remember(shadow, density, dark) { shadow.resolve(density, dark) }
    val lift = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    val style = MochiTheme.textStyles.footnote
    val selectedStyle = remember(style) { style.copy(fontWeight = FontWeight.SemiBold) }
    val transitioning by remember(state) {
        derivedStateOf {
            state.held || abs(state.pos.value - current) > 0.001f || abs(state.tail.value - current) > 0.001f
        }
    }

    LaunchedEffect(current, reduce, n) {
        if (!state.held) {
            val target = current.toFloat()
            if (reduce) {
                state.pos.snapTo(target)
                state.tail.snapTo(target)
            } else {
                coroutineScope {
                    launch { state.pos.animateTo(target, MochiMotionTokens.Control) }
                    launch { state.tail.animateTo(target, MochiMotionTokens.Page) }
                }
            }
        }
    }

    val pullOffsetY by remember(state, n, maxPullY, reduce) {
        derivedStateOf {
            if (!state.held || reduce || state.rowHeightPx <= 0f) 0f
            else {
                val f = state.finger
                val over = when {
                    f < 0f -> f
                    f > (n - 1).toFloat() -> f - (n - 1)
                    else -> 0f
                }
                rubberBand(over * state.rowHeightPx, totalHeightPx, maxPullY)
            }
        }
    }

    fun slotRect(indexFloat: Float, containerW: Float): Rect {
        val clamped = indexFloat.coerceIn(-0.18f, (n - 1) + 0.18f)
        val top = padPx + clamped * rowPx
        return Rect(padPx, top, (containerW - padPx).coerceAtLeast(padPx), top + rowPx)
    }

    val alpha = if (enabled) 1f else MochiDefaults.DisabledAlpha

    Layout(
        modifier = modifier
            .then(if (alpha < 1f) Modifier.graphicsLayer { this.alpha = alpha } else Modifier)
            .drawBehind {
                val w = state.widthPx
                if (w <= 0f) return@drawBehind

                val lv = lift.value
                val sx = 1f + (lv - 1f) * 0.4f
                val pVal = state.pos.value
                val tVal = state.tail.value
                val rawThumb = if (behavior.trail > 0f && !reduce) {
                    val back = lerp(pVal, tVal, behavior.trail)
                    val head = slotRect(pVal, w)
                    val tail = slotRect(back, w)
                    val span = abs(pVal - back)
                    val thin = 1f - 0.12f * smoothstep(0f, 1.2f, span) * behavior.gel / 0.6f
                    Rect(head.left, min(head.top, tail.top), head.right, max(head.bottom, tail.bottom))
                        .scaleAround(thin.coerceIn(0.75f, 1f) * sx, lv)
                        .translate(Offset(0f, pullOffsetY))
                } else {
                    val vel = state.pos.velocity / max(1f, rowPx)
                    val s = if (reduce) 0f else jellyStretch(vel) * behavior.gel
                    slotRect(pVal, w)
                        .scaleAround(jellyCrossScale(s) * sx, (1f + s) * lv)
                        .translate(Offset(0f, pullOffsetY))
                }

                val trackRect = Rect(
                    left = 0f,
                    top = min(0f, rawThumb.top - padPx),
                    right = w,
                    bottom = max(totalHeightPx, rawThumb.bottom + padPx),
                ).translate(Offset(0f, pullOffsetY * 0.35f))

                val trackRadiusDp = (min(trackRect.width, rowPx + padPx * 2f) / 2f / density.density).dp
                val trackOutline = MochiRoundedRectangle(trackRadiusDp)
                    .createOutline(trackRect.size, layoutDirection, this)
                drawOutline(
                    outline = trackOutline,
                    color = colors.track,
                )

                val thumbRadius = min(rawThumb.width, rawThumb.height) / 2f
                val shadowColor = colors.shadow.copy(alpha = colors.shadow.alpha * ControlShadowAlpha)
                drawMochiShadow(
                    rect = rawThumb,
                    cornerRadius = thumbRadius,
                    shadow = resolvedShadow,
                    color = shadowColor,
                )

                val thumbOutline = MochiRoundedRectangle((thumbRadius / density.density).dp)
                    .createOutline(rawThumb.size, layoutDirection, this)
                drawContext.canvas.save()
                drawContext.canvas.translate(rawThumb.left, rawThumb.top)
                drawOutline(
                    outline = thumbOutline,
                    color = colors.thumb,
                )
                drawContext.canvas.restore()
            }
            .pointerInput(enabled, n, rowPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (state.rowHeightPx <= 0f) return@awaitEachGesture
                    fun indexAt(y: Float): Float =
                        (y - padPx - state.rowHeightPx / 2f) / state.rowHeightPx

                    val at = indexAt(down.position.y)
                    val startPos = state.pos.value
                    val onThumb = abs(at - startPos) < 0.5f
                    if (onThumb) down.consume()

                    if (onThumb) {
                        state.held = true
                        state.finger = startPos
                        state.dragY = 0f
                        scope.launch { lift.animateTo(behavior.pressScale, MochiMotionTokens.PressDown) }
                    } else {
                        state.pressedIndex = at.roundToInt().coerceIn(0, n - 1)
                    }

                    var released = false
                    var draggedThumb = false
                    var last = down.position
                    val slop = viewConfiguration.touchSlop
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                released = true
                                change.consume()
                                break
                            }
                            last = change.position
                            if (onThumb) {
                                val dy = change.position.y - down.position.y
                                if (!draggedThumb && abs(dy) > slop) draggedThumb = true
                                val nextFinger = (startPos + (indexAt(change.position.y) - at))
                                    .coerceIn(-0.4f, (n - 1) + 0.4f)
                                val prevRounded = state.finger.roundToInt().coerceIn(0, n - 1)
                                val nextRounded = nextFinger.roundToInt().coerceIn(0, n - 1)
                                if (nextRounded != prevRounded) currentHaptics.tick()
                                state.finger = nextFinger
                                state.dragY = dy
                                scope.launch {
                                    state.pos.snapTo(nextFinger.coerceIn(-0.18f, (n - 1) + 0.18f))
                                    state.tail.snapTo(nextFinger.coerceIn(-0.18f, (n - 1) + 0.18f))
                                }
                                change.consume()
                            } else {
                                state.pressedIndex = indexAt(change.position.y).roundToInt().coerceIn(0, n - 1)
                            }
                        }
                    } finally {
                        state.pressedIndex = -1
                        if (onThumb) {
                            val target = if (draggedThumb) {
                                state.finger.roundToInt().coerceIn(0, n - 1)
                            } else {
                                current
                            }
                            state.held = false
                            scope.launch { lift.animateTo(1f, MochiMotionTokens.PressRelease) }
                            scope.launch {
                                state.pos.animateTo(target.toFloat(), MochiMotionTokens.Control)
                                state.tail.animateTo(target.toFloat(), MochiMotionTokens.Page)
                            }
                            if (released && target != current) {
                                currentHaptics.tick()
                                currentOnSelect(target)
                            }
                        }
                    }

                    if (!onThumb && released) {
                        val inside = last.x in -rowPx * 0.35f..state.widthPx + rowPx * 0.35f &&
                            last.y in 0f..totalHeightPx
                        val target = indexAt(last.y).roundToInt().coerceIn(0, n - 1)
                        if (inside && target != current) {
                            currentHaptics.tick()
                            currentOnSelect(target)
                        }
                    }
                }
            },
        content = {
            items.forEachIndexed { i, label ->
                Box(
                    Modifier
                        .graphicsLayer {
                            translationY = pullOffsetY
                            this.alpha = if (state.pressedIndex == i && i != current) 0.55f else 1f
                        }
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            selected = i == current
                            if (!enabled) {
                                disabled()
                            } else {
                                onClick {
                                    if (i != current) currentHaptics.tick()
                                    currentOnSelect(i)
                                    true
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!transitioning) {
                        val isSelected = i == current
                        Text(
                            label,
                            style = if (isSelected) selectedStyle else style,
                            color = if (isSelected) colors.selectedContent else colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                            minFontScale = SegmentMinFontScale,
                        )
                    } else {
                        val p = state.pos.value
                        Text(
                            label,
                            style = style,
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                            minFontScale = SegmentMinFontScale,
                            modifier = Modifier.graphicsLayer { this.alpha = 1f - (1f - abs(p - i)).coerceIn(0f, 1f) },
                        )
                        Text(
                            label,
                            style = selectedStyle,
                            color = colors.selectedContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                            minFontScale = SegmentMinFontScale,
                            modifier = Modifier.graphicsLayer { this.alpha = (1f - abs(p - i)).coerceIn(0f, 1f) },
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val pad = padPx.roundToInt()
        val row = rowPx.roundToInt().coerceAtLeast(1)
        val totalH = row * n + pad * 2
        val naturalW = measurables.maxOf { it.maxIntrinsicWidth(row) } +
            (behavior.segmentPadding.roundToPx() * 2) + pad * 2
        val w = if (constraints.hasFixedWidth) {
            constraints.maxWidth
        } else if (constraints.hasBoundedWidth) {
            naturalW.coerceIn(constraints.minWidth, constraints.maxWidth)
        } else {
            naturalW
        }
        state.widthPx = w.toFloat()
        state.rowHeightPx = row.toFloat()

        val innerW = (w - pad * 2 - 12.dp.roundToPx()).coerceAtLeast(0)
        val itemConstraints = Constraints(maxWidth = innerW, maxHeight = row)
        val placeables = measurables.map { it.measure(itemConstraints) }
        layout(w, totalH) {
            placeables.forEachIndexed { i, p ->
                val cy = pad + row * (i + 0.5f)
                p.place((w - p.width) / 2, (cy - p.height / 2f).roundToInt())
            }
        }
    }
}

private fun Rect.scaleAround(sx: Float, sy: Float): Rect {
    val hw = width * sx / 2f
    val hh = height * sy / 2f
    val cx = center.x
    val cy = center.y
    return Rect(cx - hw, cy - hh, cx + hw, cy + hh)
}
