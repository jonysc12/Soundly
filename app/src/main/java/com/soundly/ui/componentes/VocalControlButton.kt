package com.soundly.ui.componentes

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Floating translucent sparkle-microphone control for real-time neural vocal level (`0f..1f`).
 *
 * Collapsed as a compact floating circular pill; on tap, smoothly expands upward into an Apple
 * Music Sing-inspired vertical glass capsule with bottom-up level fill and anchored sparkle-mic.
 */
@Composable
fun VocalControlButton(
    vocalLevel: Float,
    onVocalLevelChange: (Float) -> Unit,
    isProcessing: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    collapsedSize: Dp = 38.dp,
    expandedWidth: Dp = 54.dp,
    expandedHeight: Dp = 196.dp,
    onUserInteraction: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var expanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableLongStateOf(0L) }
    var localLevel by remember { mutableFloatStateOf(vocalLevel.coerceIn(0f, 1f)) }
    var nextGestureAllowedAtMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(vocalLevel, isDragging) {
        if (!isDragging) {
            val next = vocalLevel.coerceIn(0f, 1f)
            if (localLevel < 0.992f && next >= 0.992f) {
                expanded = false
            }
            localLevel = next
        }
    }

    val latestOnLevelChange by rememberUpdatedState(onVocalLevelChange)
    val latestOnInteract by rememberUpdatedState(onUserInteraction)
    val latestExpanded by rememberUpdatedState(expanded)

    // Auto-collapse smoothly after inactivity when not actively dragging.
    LaunchedEffect(expanded, isDragging, interactionTick) {
        if (expanded && !isDragging) {
            delay(4_500L)
            expanded = false
        }
    }

    val width by animateDpAsState(
        targetValue = if (expanded) expandedWidth else collapsedSize,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "vocalWidth",
    )
    val height by animateDpAsState(
        targetValue = if (expanded) expandedHeight else collapsedSize,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "vocalHeight",
    )

    val isAttenuated = localLevel < 0.992f
    val containerBg by animateColorAsState(
        targetValue = when {
            expanded -> Color.Black.copy(alpha = 0.30f)
            isAttenuated -> tint.copy(alpha = 0.34f)
            else -> tint.copy(alpha = 0.18f)
        },
        label = "vocalContainerBg",
    )

    val fillAnim by animateFloatAsState(
        targetValue = localLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        label = "vocalFill",
    )
    // Bypass spring animation while dragging so glass level tracks the finger 1:1 at 120 Hz.
    val visualLevel = if (isDragging) localLevel.coerceIn(0f, 1f) else fillAnim

    val footerDp = 48.dp
    val footerPx = with(density) { footerDp.toPx() }
    val topPadPx = with(density) { 10.dp.toPx() }

    val shape = RoundedCornerShape(50)

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(containerBg)
            .border(
                width = 0.75.dp,
                color = tint.copy(alpha = if (expanded || isAttenuated) 0.24f else 0.12f),
                shape = shape,
            )
            .semantics {
                role = Role.Button
                contentDescription = "Control de volumen vocal"
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val currentlyExpanded = latestExpanded
                    val startY = down.position.y
                    var lastY = startY
                    var totalMove = 0f
                    var movedBeyondSlop = false
                    var lastUpY = startY
                    var lockedFeedbackPlayed = false
                    val gestureStartMs = android.os.SystemClock.uptimeMillis()
                    val inCooldown = gestureStartMs < nextGestureAllowedAtMs

                    latestOnInteract()
                    interactionTick++

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            lastUpY = change.position.y
                            change.consume()
                            break
                        }
                        val dy = change.position.y - lastY
                        lastY = change.position.y
                        totalMove += abs(dy)
                        if (!movedBeyondSlop && totalMove > viewConfiguration.touchSlop) {
                            movedBeyondSlop = true
                            if (!currentlyExpanded) {
                                expanded = true
                            }
                            if (!inCooldown) {
                                isDragging = true
                            }
                        }
                        if (movedBeyondSlop && (currentlyExpanded || latestExpanded)) {
                            change.consume()
                            if (inCooldown) {
                                if (!lockedFeedbackPlayed) {
                                    lockedFeedbackPlayed = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                continue
                            }
                            val trackBottom = (size.height - footerPx).coerceAtLeast(topPadPx + 1f)
                            val trackSpan = (trackBottom - topPadPx).coerceAtLeast(1f)
                            val prev = localLevel
                            val clampedDy = dy.coerceIn(-trackSpan * 0.35f, trackSpan * 0.35f)
                            val next = (prev - clampedDy / trackSpan).coerceIn(0f, 1f)
                            localLevel = next
                            latestOnLevelChange(next)
                            latestOnInteract()
                            interactionTick++
                            if ((prev > 0.04f && next <= 0.04f) || (prev < 0.992f && next >= 0.992f)) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }

                    if (!movedBeyondSlop) {
                        if (!currentlyExpanded) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (localLevel >= 0.992f) {
                                localLevel = 0f
                                latestOnLevelChange(0f)
                            }
                            expanded = true
                            interactionTick++
                        } else if (lastUpY >= size.height - footerPx) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            localLevel = 1f
                            latestOnLevelChange(1f)
                            expanded = false
                        } else if (inCooldown) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        } else {
                            val trackBottom = (size.height - footerPx).coerceAtLeast(topPadPx + 1f)
                            val trackSpan = (trackBottom - topPadPx).coerceAtLeast(1f)
                            val frac = (1f - (lastUpY - topPadPx) / trackSpan).coerceIn(0f, 1f)
                            localLevel = frac
                            latestOnLevelChange(frac)
                            nextGestureAllowedAtMs = android.os.SystemClock.uptimeMillis() + 260L
                            if (frac <= 0.01f || frac >= 0.99f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    } else if (isDragging) {
                        latestOnLevelChange(localLevel)
                        nextGestureAllowedAtMs = android.os.SystemClock.uptimeMillis() + 220L
                    }
                    isDragging = false
                    interactionTick++
                }
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (expanded) {
            // Draw bottom-up glass fill in a Canvas so 120 Hz swipes perform zero layout/measure passes.
            val minFraction = (footerDp.value / expandedHeight.value).coerceIn(0.18f, 0.35f)
            val fillColor = tint.copy(alpha = 0.24f)
            Canvas(modifier = Modifier.matchParentSize()) {
                val fraction = (minFraction + (1f - minFraction) * visualLevel).coerceIn(0f, 1f)
                val fillH = size.height * fraction
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, size.height - fillH),
                    size = Size(size.width, fillH),
                )
            }
        }

        // Anchored sparkle-mic footer zone.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (expanded) footerDp else collapsedSize)
                .padding(bottom = if (expanded) 2.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isProcessing && (expanded || isAttenuated)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (expanded) 34.dp else (collapsedSize - 6.dp)),
                    color = tint.copy(alpha = 0.8f),
                    strokeWidth = 1.8.dp,
                )
            }
            val iconAlpha = if (expanded || isAttenuated) 0.96f else 0.85f
            Canvas(
                modifier = Modifier.size(if (expanded) 24.dp else 19.dp),
            ) {
                drawSparkleMic(tint.copy(alpha = iconAlpha))
            }
        }
    }
}

private fun DrawScope.drawSparkleMic(color: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.50f
    val cy = h * 0.50f

    // Tilted microphone silhouette (pointing 45 degrees up-right).
    rotate(degrees = -45f, pivot = Offset(cx, cy)) {
        val headR = w * 0.145f
        val headCenter = Offset(cx + w * 0.13f, cy)
        drawCircle(
            color = color,
            radius = headR,
            center = headCenter,
        )
        val collarOffset = headCenter.x - headR - w * 0.025f
        drawLine(
            color = color,
            start = Offset(collarOffset, cy - headR * 0.78f),
            end = Offset(collarOffset, cy + headR * 0.78f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round,
        )
        val handleStart = collarOffset - w * 0.05f
        val handleEnd = cx - w * 0.28f
        val handlePath = Path().apply {
            moveTo(handleStart, cy - headR * 0.65f)
            lineTo(handleEnd, cy - headR * 0.30f)
            lineTo(handleEnd, cy + headR * 0.30f)
            lineTo(handleStart, cy + headR * 0.65f)
            close()
        }
        drawPath(
            path = handlePath,
            color = color,
            style = Stroke(width = w * 0.065f, join = StrokeJoin.Round, cap = StrokeCap.Round),
        )
    }

    // 4-point sparkles top-left and bottom-right matching reference layout.
    drawFourPointStar(Offset(w * 0.24f, h * 0.27f), w * 0.085f, color)
    drawFourPointStar(Offset(w * 0.14f, h * 0.42f), w * 0.055f, color)
    drawFourPointStar(Offset(w * 0.80f, h * 0.65f), w * 0.115f, color)
    drawFourPointStar(Offset(w * 0.54f, h * 0.83f), w * 0.075f, color)
    drawFourPointStar(Offset(w * 0.68f, h * 0.86f), w * 0.048f, color)
}

private fun DrawScope.drawFourPointStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}
