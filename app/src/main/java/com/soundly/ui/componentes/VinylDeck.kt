package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.canvas.CanvasArtworkOverlay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Relaxed, authentic turntable platter speed (~8.7 RPM): smooth, unhurried spin while keeping artwork legible. */
private const val VINYL_TARGET_DEG_PER_SEC = 52f
private const val VINYL_SPIN_UP_TAU_SEC = 0.28f
private const val VINYL_COAST_DOWN_TAU_SEC = 0.34f

/** Un avance menor que esto no llega a un píxel en la punta de la aguja. */
private const val ARM_TICK_DEGREES = 0.1f

@Composable
internal fun VinylCover(state: PlayerUiState, preview: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    Box(modifier.background(Color(0xFF262329)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Album, null, tint = Color.White.copy(alpha = 0.55f))
        val bitmap = remember(state.artworkBitmap) { state.artworkBitmap?.takeUnless { it.isRecycled }?.asImageBitmap() }
        if (preview) {
            Image(painterResource(R.drawable.carga), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (state.artworkUri != null) {
                val request = remember(context, state.artworkUri, bitmap != null) {
                    ImageRequest.Builder(context)
                        .data(state.artworkUri)
                        .crossfade(if (bitmap != null) 0 else 360)
                        .build()
                }
                AsyncImage(request, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
internal fun VinylDeck(
    state: PlayerUiState,
    song: Song?,
    preview: Boolean,
    animateArtwork: Boolean,
    presented: Boolean,
    progress: () -> Float,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    knownSize: IntSize = IntSize.Zero,
    collapseT: () -> Float = { 0f },
    collapsedCenterX: Dp = 45.dp,
    collapsedCenterY: Dp = 33.dp,
    collapsedRadius: Dp = 25.dp,
    stageHeightOverride: Dp? = null,
    tonearmRetracted: Boolean = false,
) {
    // Realistic turntable platter physics: spins continuously while playing (including during
    // the morph into the mini-vinyl lyrics header!) with motor spin-up and coast-down inertia.
    val rotation = remember { mutableFloatStateOf(0f) }
    var angularVelocity by remember { mutableFloatStateOf(0f) }
    val spinning = state.isPlaying && presented && !preview

    LaunchedEffect(spinning) {
        if (!spinning && angularVelocity < 0.15f) {
            angularVelocity = 0f
            return@LaunchedEffect
        }
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1_000_000_000f).coerceIn(0f, 0.05f)
            previous = now
            val targetSpeed = if (spinning) VINYL_TARGET_DEG_PER_SEC else 0f
            val tau = if (spinning) VINYL_SPIN_UP_TAU_SEC else VINYL_COAST_DOWN_TAU_SEC
            val alpha = 1f - exp(-dt / tau)
            angularVelocity += (targetSpeed - angularVelocity) * alpha
            rotation.floatValue = (rotation.floatValue + angularVelocity * dt) % 360f
            if (!spinning && angularVelocity < 0.15f) {
                angularVelocity = 0f
                break
            }
        }
    }

    val haptic = LocalHapticFeedback.current
    val artworkLabel = stringResource(R.string.cd_album_artwork)
    KnownSizeBox(knownSize, modifier.clipToBounds().semantics { contentDescription = artworkLabel }) {
        val baseHeight = stageHeightOverride ?: maxHeight
        val unit = minOf(maxWidth, baseHeight / 1.26f)
        val start = (maxWidth - unit) / 2
        // Positioned higher on screen (10% of leftover vertical slack instead of 50% centered)
        val top = ((baseHeight - unit * 1.26f) * 0.10f).coerceAtLeast(0.dp)
        val cx = start + unit * 0.205f
        val cy = top + unit * 0.63f
        val radius = unit * 0.635f
        val diameter = radius * 2f
        val shadowDiameter = radius * 2.16f
        val label = radius * 1.04f

        // Unified GPU-transformed Vinyl Platter assembly (shadow + rotating grooves/cover + fixed sheen + spindle).
        // Smoothly glides & scales from the full turntable right into the top-left mini-vinyl header
        // when lyrics open, with zero recomposition or spin interruption!
        Box(
            Modifier
                .layout { measurable, _ ->
                    val d = shadowDiameter.roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(d, d))
                    layout(0, 0) {
                        placeable.place((cx - shadowDiameter / 2).roundToPx(), (cy - shadowDiameter / 2).roundToPx())
                    }
                }
                .graphicsLayer {
                    val t = collapseT().coerceIn(0f, 1f)
                    val rPx = radius.toPx().coerceAtLeast(1f)
                    val targetScale = (collapsedRadius.toPx() / rPx).coerceIn(0.05f, 1f)
                    val s = 1f + (targetScale - 1f) * t
                    scaleX = s
                    scaleY = s
                    translationX = (collapsedCenterX - cx).toPx() * t
                    translationY = (collapsedCenterY - cy).toPx() * t
                },
            contentAlignment = Alignment.Center,
        ) {
            // 1. Platter drop shadow
            Box(
                Modifier.fillMaxSize().drawWithCache {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val sr = size.minDimension / 2f
                    val shadowOffset = Offset(sr * 0.016f, sr * 0.025f)
                    val shadowBrush = Brush.radialGradient(
                        0.76f to Color.Black.copy(alpha = 0.62f),
                        0.92f to Color.Black.copy(alpha = 0.28f),
                        1.0f to Color.Transparent,
                        center = c + shadowOffset,
                        radius = sr,
                    )
                    onDrawBehind {
                        drawCircle(shadowBrush, sr, c + shadowOffset)
                    }
                },
            )

            // 2. Rotating vinyl platter: grooves, track bands, dead-wax run-out spiral, subtle radial
            // vinyl micro-grain, embossed paper label ring, and album artwork all rotate in lockstep
            Box(
                Modifier
                    .size(diameter)
                    .graphicsLayer { rotationZ = rotation.floatValue }
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Los surcos son más de cien trazos y giran sin parar: en su propia textura se pintan una vez
                        // y girar es mover la textura. Encogido en la cabecera se dibujan sueltos, que ahí reducir
                        // la textura los haría vibrar.
                        .graphicsLayer {
                            compositingStrategy =
                                if (collapseT() < 0.5f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                        }
                        .drawWithCache {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = size.minDimension / 2f
                        val baseDisc = Brush.radialGradient(
                            0.0f to Color(0xFF141316),
                            0.52f to Color(0xFF161519),
                            0.58f to Color(0xFF0A0A0C),
                            0.82f to Color(0xFF131216),
                            0.97f to Color(0xFF0B0B0D),
                            1.0f to Color(0xFF2B2A2E),
                            center = c,
                            radius = r,
                        )
                        val surfaceGrainSheen = Brush.sweepGradient(
                            0.00f to Color(0xFF18171B),
                            0.16f to Color(0xFF0C0C0E),
                            0.33f to Color(0xFF1F1E22),
                            0.50f to Color(0xFF0B0B0D),
                            0.68f to Color(0xFF1C1B20),
                            0.84f to Color(0xFF0C0C0F),
                            1.00f to Color(0xFF18171B),
                            center = c,
                        )
                        val fineGroove = Stroke((r * 0.0026f).coerceAtLeast(0.65f))
                        val bandGroove = Stroke((r * 0.0055f).coerceAtLeast(1.3f))
                        val rimGroove = Stroke((r * 0.0042f).coerceAtLeast(1.0f))

                        val spiralPath = Path().apply {
                            val steps = 120
                            val startR = r * 0.605f
                            val endR = r * 0.542f
                            for (s in 0..steps) {
                                val frac = s / steps.toFloat()
                                val theta = frac * (3.2f * 2f * PI.toFloat())
                                val sr = startR + (endR - startR) * frac
                                val px = c.x + cos(theta) * sr
                                val py = c.y + sin(theta) * sr
                                if (s == 0) moveTo(px, py) else lineTo(px, py)
                            }
                        }

                        data class GrooveArc(
                            val radiusFrac: Float,
                            val startDeg: Float,
                            val sweepDeg: Float,
                            val alpha: Float,
                        )
                        val grooveArcs = buildList {
                            var seed = 0x5A17D15CL
                            fun nextFloat(): Float {
                                seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
                                return (seed ushr 8).toFloat() / 0x01000000.toFloat()
                            }
                            for (idx in 0 until 78) {
                                val rad = 0.615f + nextFloat() * 0.355f
                                val startAngle = nextFloat() * 360f
                                val sweep = 14f + nextFloat() * 44f
                                val alpha = 0.045f + nextFloat() * 0.075f
                                add(GrooveArc(rad, startAngle, sweep, alpha))
                            }
                        }

                        onDrawBehind {
                            drawCircle(baseDisc, r, c)
                            drawCircle(surfaceGrainSheen, r * 0.99f, c, alpha = 0.55f)

                            for (i in 0..54) {
                                val frac = 0.605f + i * 0.0070f
                                val isTrackBreak = i == 0 || i == 14 || i == 29 || i == 43 || i == 54
                                if (isTrackBreak) {
                                    drawCircle(Color.Black.copy(alpha = 0.78f), r * frac, c, style = bandGroove)
                                    drawCircle(
                                        Color.White.copy(alpha = 0.11f),
                                        r * (frac + 0.003f),
                                        c,
                                        style = fineGroove,
                                    )
                                } else {
                                    val shade = if (i % 3 == 0) 0.085f else 0.045f
                                    drawCircle(Color.White.copy(alpha = shade), r * frac, c, style = fineGroove)
                                }
                            }

                            grooveArcs.forEach { arc ->
                                val ar = r * arc.radiusFrac
                                drawArc(
                                    color = Color.White.copy(alpha = arc.alpha),
                                    startAngle = arc.startDeg,
                                    sweepAngle = arc.sweepDeg,
                                    useCenter = false,
                                    topLeft = Offset(c.x - ar, c.y - ar),
                                    size = Size(ar * 2f, ar * 2f),
                                    style = fineGroove,
                                )
                            }

                            drawCircle(Color(0xFF09090B), r * 0.602f, c, style = Stroke(r * 0.055f))
                            drawPath(spiralPath, Color.White.copy(alpha = 0.14f), style = fineGroove)

                            val etchR = r * 0.572f
                            drawArc(
                                color = Color.White.copy(alpha = 0.16f),
                                startAngle = 32f,
                                sweepAngle = 22f,
                                useCenter = false,
                                topLeft = Offset(c.x - etchR, c.y - etchR),
                                size = Size(etchR * 2f, etchR * 2f),
                                style = Stroke(r * 0.0032f, cap = StrokeCap.Round),
                            )

                            drawCircle(Color.White.copy(alpha = 0.24f), r * 0.993f, c, style = rimGroove)
                            drawCircle(Color.Black.copy(alpha = 0.5f), r * 0.985f, c, style = fineGroove)
                        }
                    },
                )

                // Rotating center paper label (album artwork + embossed press ring)
                Box(
                    Modifier
                        .size(label)
                        .clip(CircleShape),
                ) {
                    VinylCover(state, preview, Modifier.fillMaxSize())
                    if (animateArtwork && presented && !preview && song != null && !tonearmRetracted) {
                        CanvasArtworkOverlay(song = song, isPlaying = state.isPlaying, modifier = Modifier.fillMaxSize())
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val lc = Offset(size.width / 2f, size.height / 2f)
                        val lr = size.minDimension / 2f
                        drawCircle(Color.Black.copy(alpha = 0.42f), lr, lc, style = Stroke(lr * 0.032f))
                        drawCircle(Color.White.copy(alpha = 0.16f), lr * 0.975f, lc, style = Stroke(lr * 0.012f))
                        drawCircle(Color.Black.copy(alpha = 0.24f), lr * 0.37f, lc, style = Stroke(lr * 0.016f))
                        drawCircle(Color.White.copy(alpha = 0.14f), lr * 0.358f, lc, style = Stroke(lr * 0.009f))
                        drawArc(
                            color = Color.White.copy(alpha = 0.18f),
                            startAngle = -35f,
                            sweepAngle = 55f,
                            useCenter = false,
                            topLeft = Offset(lc.x - lr * 0.91f, lc.y - lr * 0.91f),
                            size = Size(lr * 1.82f, lr * 1.82f),
                            style = Stroke(lr * 0.010f, cap = StrokeCap.Round),
                        )
                    }
                }
            }

            // 3. Fixed-light anisotropic specular sheen ("hourglass vinyl reflection")
            Box(
                Modifier
                    .size(diameter)
                    .graphicsLayer {
                        val shimmerDeg = sin(rotation.floatValue * PI.toFloat() / 90f) * 2.4f
                        rotationZ = -26f + shimmerDeg
                    }
                    .drawWithCache {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    val labelR = label.toPx() / 2f
                    val annulusStroke = (r - labelR).coerceAtLeast(1f)
                    val annulusMidR = labelR + annulusStroke / 2f
                    val sheen = Brush.sweepGradient(
                        0.00f to Color.White.copy(alpha = 0.16f),
                        0.10f to Color.White.copy(alpha = 0.02f),
                        0.24f to Color.Transparent,
                        0.38f to Color.White.copy(alpha = 0.02f),
                        0.48f to Color.White.copy(alpha = 0.15f),
                        0.56f to Color.White.copy(alpha = 0.03f),
                        0.72f to Color.Transparent,
                        0.88f to Color.White.copy(alpha = 0.03f),
                        1.00f to Color.White.copy(alpha = 0.16f),
                        center = center,
                    )
                    val stroke = Stroke(width = annulusStroke)
                    onDrawBehind {
                        drawCircle(
                            brush = sheen,
                            radius = annulusMidR,
                            center = center,
                            style = stroke,
                        )
                    }
                },
            )

            // 4. Machined aluminum center spindle pin (stays crisp at both full and mini-vinyl scale)
            Canvas(Modifier.size(diameter)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val boost = 1f + collapseT().coerceIn(0f, 1f) * 2.2f
                val holeR = 4.6.dp.toPx() * boost
                val pinR = 3.2.dp.toPx() * boost
                drawCircle(Color.Black.copy(alpha = 0.68f), holeR, center)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color(0xFFF0EFEF),
                        0.6f to Color(0xFFBDBABD),
                        1f to Color(0xFF6B686E),
                        center = center - Offset(pinR * 0.3f, pinR * 0.3f),
                        radius = pinR * 1.4f,
                    ),
                    radius = pinR,
                    center = center,
                )
            }
        }

        // 5. Interactive brushed-steel tonearm & stylus (retracts and sweeps gracefully away as lyrics open)
        val density = LocalDensity.current
        val u = with(density) { unit.toPx() }
        val pivot = with(density) { Offset((start + unit * 0.88f).toPx(), (top + unit * 0.14f).toPx()) }
        val needleDrag = remember(state.currentSongId) { mutableStateOf<Float?>(null) }
        var dragFraction by needleDrag
        // La aguja avanza centésimas de grado con cada lectura de la posición. Animar cada una dejaba el plato
        // recomponiéndose casi todo el tiempo: los avances pequeños se colocan sin más y solo se dibuja el brazo.
        val latestProgress by rememberUpdatedState(progress)
        val armDown by rememberUpdatedState(!tonearmRetracted && (state.isPlaying || preview))
        val retracted by rememberUpdatedState(tonearmRetracted)
        val awake by rememberUpdatedState(LocalPlayerAwake.current)
        val currentDrag by rememberUpdatedState(needleDrag)
        val armTarget = remember {
            {
                val dragged = currentDrag.value
                if (armDown || (dragged != null && !retracted)) 97f + (dragged ?: latestProgress()) * 23f else 77f
            }
        }
        val angle = remember { Animatable(Snapshot.withoutReadObservation { armTarget() }) }
        LaunchedEffect(angle) {
            snapshotFlow { armTarget() }.collectLatest { target ->
                val jump = currentDrag.value != null || !awake() || abs(target - angle.value) < ARM_TICK_DEGREES
                if (jump) angle.snapTo(target) else angle.animateTo(target, tween(420))
            }
        }
        val seek by rememberUpdatedState(onSeek)
        val duration = state.durationMs
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = collapseT().coerceIn(0f, 1f)
                    alpha = (1f - t * 2.5f).coerceIn(0f, 1f)
                    translationX = 34.dp.toPx() * t
                    translationY = -14.dp.toPx() * t
                }
                .pointerInput(pivot, u, duration, state.currentSongId, tonearmRetracted) {
                    if (duration <= 0 || preview || u <= 0f || tonearmRetracted) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val radians = angle.value * PI / 180.0
                        val tip = pivot + Offset(cos(radians).toFloat(), sin(radians).toFloat()) * (u * 0.64f)
                        if ((down.position - tip).getDistance() > 36.dp.toPx()) return@awaitEachGesture
                        val startDrag = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            ?: return@awaitEachGesture
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        fun fractionAt(point: Offset): Float {
                            val delta = point - pivot
                            val degrees = atan2(delta.y, delta.x) * 180f / PI.toFloat()
                            return ((degrees - 97f) / 23f).coerceIn(0f, 1f)
                        }
                        try {
                            dragFraction = fractionAt(startDrag.position)
                            val released = drag(startDrag.id) {
                                dragFraction = fractionAt(it.position)
                                it.consume()
                            }
                            if (released) dragFraction?.let { seek((duration * it.toDouble()).toLong()) }
                        } finally {
                            dragFraction = null
                        }
                    }
                },
        ) {
            val degrees = angle.value
            val steel = Color(0xFFBEBDBF)
            val shadowOffset = Offset(u * 0.008f, u * 0.016f)
            drawCircle(Color.Black.copy(alpha = 0.45f), u * 0.072f, pivot + Offset(0f, u * 0.010f))
            drawCircle(Color(0xFF414044), u * 0.066f, pivot)
            drawCircle(Color.White.copy(alpha = 0.14f), u * 0.065f, pivot, style = Stroke(1.dp.toPx()))
            rotate(degrees, pivot) {
                val elbow = pivot + Offset(u * 0.46f, 0f)
                val head = pivot + Offset(u * 0.60f, u * 0.025f)
                val tip = pivot + Offset(u * 0.66f, u * 0.036f)
                drawLine(Color.Black.copy(alpha = 0.28f), pivot + shadowOffset, elbow + shadowOffset, u * 0.026f, StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.28f), elbow + shadowOffset, head + shadowOffset, u * 0.020f, StrokeCap.Round)
                drawLine(Color.Black.copy(alpha = 0.34f), head + shadowOffset, tip + shadowOffset, u * 0.052f, StrokeCap.Round)
            }
            rotate(degrees, pivot) {
                val elbow = pivot + Offset(u * 0.46f, 0f)
                val head = pivot + Offset(u * 0.60f, u * 0.025f)
                val tip = pivot + Offset(u * 0.66f, u * 0.036f)
                drawLine(Color(0xFF434247), pivot, elbow, u * 0.024f, StrokeCap.Round)
                drawLine(steel, pivot, elbow, u * 0.014f, StrokeCap.Round)
                drawLine(steel, elbow, head, u * 0.015f, StrokeCap.Round)
                drawLine(Color(0xFF222126), head, tip, u * 0.049f, StrokeCap.Round)
                drawLine(Color(0xFF928F96), head, tip, u * 0.014f, StrokeCap.Round)
            }
            drawCircle(steel, u * 0.041f, pivot)
            drawCircle(Color(0xFF56545A), u * 0.021f, pivot)
        }

        // Ephemeral seek-time readout shown ONLY while actively dragging the tonearm needle
        val dragging by remember(needleDrag) { derivedStateOf { needleDrag.value != null } }
        AnimatedVisibility(
            visible = dragging && duration > 0L && !tonearmRetracted,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.offset {
                val minX = 8.dp.roundToPx()
                val maxX = (constraints.maxWidth - 64.dp.roundToPx()).coerceAtLeast(minX)
                val tipRadians = angle.value * PI / 180.0
                val tipPos = pivot + Offset(cos(tipRadians).toFloat(), sin(tipRadians).toFloat()) * (u * 0.64f)
                IntOffset(
                    x = (tipPos.x - 28.dp.toPx()).roundToInt().coerceIn(minX, maxX),
                    y = (tipPos.y - 44.dp.toPx()).roundToInt().coerceAtLeast(minX),
                )
            },
        ) {
            val previewMs = ((needleDrag.value ?: progress()) * duration.toDouble()).toLong().coerceIn(0L, duration)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.72f),
            ) {
                Text(
                    text = modernFormatTime(previewMs),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}
