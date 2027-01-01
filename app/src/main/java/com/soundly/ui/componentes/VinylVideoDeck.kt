package com.soundly.ui.componentes

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.player.PlayerUiState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Relaxed, realistic VCR tape reel angular speed (~7–9 RPM). */
private const val VHS_BASE_REEL_DEG_PER_SEC = 42f
private const val VHS_SPIN_UP_TAU_SEC = 0.28f
private const val VHS_COAST_DOWN_TAU_SEC = 0.34f
private const val CRT_ASPECT_RATIO = 16f / 9.6f

/**
 * Analog retro-hardware counterpart to [VinylDeck] for Video mode:
 * a dark brushed-metal CRT TV / VHS VCR combo deck featuring a curved glass screen
 * (with subtle scanlines, specular glass reflection, retro VCR OSD, and static tuning snow)
 * paired with a smoked-glass VHS cassette bay whose twin tape reels spin calmly with
 * constant-linear-velocity inertia and support tactile drag-to-FF/REW scrubbing.
 *
 * When lyrics open (`collapseT: 0f -> 1f`), the outer cabinet and VHS bay gently recede while
 * the live curved CRT screen itself glides and scales continuously into a sleek mini live CRT
 * in the top-left lyrics header with zero video interruption.
 */
@Composable
internal fun VinylVideoDeck(
    state: PlayerUiState,
    song: Song?,
    tint: Color,
    presented: Boolean,
    preview: Boolean,
    progress: () -> Float,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    knownSize: IntSize = IntSize.Zero,
    collapseT: () -> Float = { 0f },
    collapsedCenterX: Dp = 53.dp,
    collapsedCenterY: Dp = 31.dp,
    collapsedWidth: Dp = 66.dp,
    stageHeightOverride: Dp? = null,
    lyricsOpen: Boolean = false,
) {
    val openFull = LocalOpenFullMusicVideo.current
    val haptic = LocalHapticFeedback.current
    var available by remember(song?.id) { mutableStateOf<Boolean?>(null) }
    var frameVisible by remember(song?.id) { mutableStateOf(false) }

    // Interactive tape scrub state (replaces modern progress bar with tactile VCR FF/REW)
    val tapeDrag = remember(state.currentSongId) { mutableStateOf<Float?>(null) }
    var dragFraction by tapeDrag
    var scrubDirection by remember(state.currentSongId) { mutableIntStateOf(1) } // 1 = FF, -1 = REW
    val playedFraction by rememberUpdatedState(progress)
    // Solo la leen el bucle de los carretes y los dibujos de la cinta y del dial.
    val displayProgress: () -> Float = remember(tapeDrag) {
        { (tapeDrag.value ?: playedFraction()).coerceIn(0f, 1f) }
    }
    val latestOnSeek by rememberUpdatedState(onSeek)
    val duration = state.durationMs

    // Independent left & right reel rotation states (gentle constant-linear-velocity physics)
    val leftReelAngle = remember { mutableFloatStateOf(18f) }
    val rightReelAngle = remember { mutableFloatStateOf(74f) }
    var reelVelocity by remember { mutableFloatStateOf(0f) }
    val scrubbing by remember(tapeDrag) { derivedStateOf { tapeDrag.value != null } }
    val running = state.isPlaying && presented && !preview && !lyricsOpen && !scrubbing

    LaunchedEffect(running) {
        if (!running && reelVelocity < 0.2f) {
            reelVelocity = 0f
            return@LaunchedEffect
        }
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1_000_000_000f).coerceIn(0f, 0.05f)
            previous = now
            val target = if (running) VHS_BASE_REEL_DEG_PER_SEC else 0f
            val tau = if (running) VHS_SPIN_UP_TAU_SEC else VHS_COAST_DOWN_TAU_SEC
            reelVelocity += (target - reelVelocity) * (1f - exp(-dt / tau))

            val p = displayProgress()
            val leftRadiusFactor = 1.0f - p * 0.22f
            val rightRadiusFactor = 0.78f + p * 0.22f
            leftReelAngle.floatValue = (leftReelAngle.floatValue - (reelVelocity / leftRadiusFactor) * dt) % 360f
            rightReelAngle.floatValue = (rightReelAngle.floatValue - (reelVelocity / rightRadiusFactor) * dt) % 360f

            if (!running && reelVelocity < 0.2f) {
                reelVelocity = 0f
                break
            }
        }
    }

    // Subtle CRT OSD brightness: bright on play/track change, dims softly so it never distracts
    var osdBright by remember(state.currentSongId, state.isPlaying) { mutableStateOf(true) }
    LaunchedEffect(state.currentSongId, state.isPlaying, frameVisible) {
        osdBright = true
        if (state.isPlaying && frameVisible) {
            delay(2400L)
            osdBright = false
        }
    }
    val osdAlpha = animateFloatAsState(
        targetValue = when {
            scrubbing -> 0.96f
            !state.isPlaying -> 0.84f
            !frameVisible -> 0.86f
            osdBright -> 0.78f
            else -> 0.24f
        },
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "vcrOsdAlpha",
    )

    // Stepped retro static snow clock: ONLY runs when buffering or unavailable (zero cost while video plays!)
    val showStaticSnow = !preview && presented && (song == null || available == false || !frameVisible)
    val staticFrame = remember { mutableIntStateOf(0) }
    LaunchedEffect(showStaticSnow) {
        if (!showStaticSnow) return@LaunchedEffect
        while (true) {
            staticFrame.intValue = (staticFrame.intValue + 1) and 0x7FFF
            delay(75L)
        }
    }

    val screenGlowAlpha by animateFloatAsState(
        targetValue = if (state.isPlaying && frameVisible) 0.30f else 0.14f,
        animationSpec = tween(500),
        label = "crtGlow",
    )

    val videoDeckCd = stringResource(R.string.cd_vinyl_video_deck)
    val tapeScrubCd = stringResource(R.string.cd_vhs_tape_scrub)

    KnownSizeBox(
        expected = knownSize,
        modifier = modifier.semantics { contentDescription = videoDeckCd },
    ) {
        val baseHeight = stageHeightOverride ?: maxHeight
        val availWidth = (maxWidth - 28.dp).coerceAtLeast(180.dp)
        val availHeight = (baseHeight - 10.dp).coerceAtLeast(160.dp)

        // Responsive cabinet math guaranteeing zero clipping across portrait, landscape, and compact windows
        val widthFromHeight = ((availHeight - 20.dp) / 0.835f).coerceAtLeast(180.dp)
        val cabinetWidth = minOf(availWidth, widthFromHeight, 460.dp)
        val deckHeight = (cabinetWidth * 0.23f).coerceIn(58.dp, 86.dp)
        val innerScreenWidth = (cabinetWidth - 24.dp).coerceAtLeast(140.dp)
        val screenHeight = (innerScreenWidth / CRT_ASPECT_RATIO)
            .coerceAtMost((availHeight - deckHeight - 36.dp).coerceAtLeast(92.dp))
        val cabinetHeight = 12.dp + screenHeight + 17.5.dp + deckHeight + 11.dp
        val cabinetLeft = (maxWidth - cabinetWidth) / 2
        val cabinetTop = ((baseHeight - cabinetHeight) * 0.42f).coerceAtLeast(6.dp)
        val crtCenterX0 = cabinetLeft + cabinetWidth / 2
        val crtCenterY0 = cabinetTop + 12.dp + screenHeight / 2

        val cabinetShape = RoundedCornerShape(24.dp)
        val bezelShape = RoundedCornerShape(17.dp)
        val glassShape = RoundedCornerShape(14.dp)

        // ==================== LAYER A: OUTER CABINET CHASSIS + VCR TAPE BAY ====================
        // Smoothly recedes & fades out as lyrics open so the live CRT screen breaks free cleanly.
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val wPx = cabinetWidth.roundToPx().coerceAtLeast(1)
                    val hPx = cabinetHeight.roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                    layout(0, 0) {
                        placeable.place(cabinetLeft.roundToPx(), cabinetTop.roundToPx())
                    }
                }
                .graphicsLayer {
                    val t = collapseT().coerceIn(0f, 1f)
                    val remain = (1f - t * 2.2f).coerceIn(0f, 1f)
                    alpha = remain
                    val s = 0.90f + 0.10f * remain
                    scaleX = s
                    scaleY = s
                    translationY = -20.dp.toPx() * t
                }
                .drawWithCache {
                    val glowCenter = Offset(size.width / 2f, size.height * 0.36f)
                    val glowRadius = size.maxDimension * 0.78f
                    val glowBrush = Brush.radialGradient(
                        0.0f to tint.copy(alpha = 0.50f),
                        0.58f to tint.copy(alpha = 0.16f),
                        1.0f to Color.Transparent,
                        center = glowCenter,
                        radius = glowRadius,
                    )
                    val shadowExpand = 14.dp.toPx()
                    val shadowOffsetY = 10.dp.toPx()
                    val shadowCorner = CornerRadius(30.dp.toPx(), 30.dp.toPx())
                    onDrawBehind {
                        drawCircle(glowBrush, glowRadius, glowCenter, alpha = screenGlowAlpha)
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.42f),
                            topLeft = Offset(-shadowExpand * 0.4f, shadowOffsetY),
                            size = Size(size.width + shadowExpand * 0.8f, size.height + shadowExpand * 0.3f),
                            cornerRadius = shadowCorner,
                        )
                    }
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cabinetShape)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFF232229),
                            0.18f to Color(0xFF19181E),
                            0.82f to Color(0xFF121116),
                            1.0f to Color(0xFF0D0C10),
                        ),
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.22f),
                            0.45f to Color.White.copy(alpha = 0.08f),
                            1.0f to Color.Black.copy(alpha = 0.70f),
                        ),
                        shape = cabinetShape,
                    )
                    .drawWithCache {
                        val screwInset = 10.dp.toPx()
                        val screwR = 1.8.dp.toPx()
                        onDrawWithContent {
                            drawContent()
                            val corners = listOf(
                                Offset(screwInset, screwInset),
                                Offset(size.width - screwInset, screwInset),
                                Offset(screwInset, size.height - screwInset),
                                Offset(size.width - screwInset, size.height - screwInset),
                            )
                            corners.forEach { pt ->
                                drawCircle(Color.Black.copy(alpha = 0.55f), screwR * 1.25f, pt)
                                drawCircle(Color(0xFF6B6970), screwR, pt)
                            }
                        }
                    }
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 11.dp),
            ) {
                // Reserved opening for Zone 1 (rendered independently on Layer B so it morphs live!)
                Spacer(Modifier.fillMaxWidth().height(screenHeight))

                // Brushed-metal recessed fascia seam between CRT tube and VCR cassette bay
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.5.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.75f),
                                1f to Color.White.copy(alpha = 0.10f),
                            ),
                        ),
                )
                Spacer(Modifier.height(8.dp))

                // ==================== ZONE 2: INTEGRATED VCR TAPE DECK ====================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(deckHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VcrStatusAndVents(
                        isPlaying = state.isPlaying,
                        isTuning = !preview && presented && !frameVisible && available != false && song != null,
                        modifier = Modifier
                            .width(42.dp)
                            .fillMaxHeight(),
                    )

                    VhsCassetteWindow(
                        leftAngleProvider = { leftReelAngle.floatValue },
                        rightAngleProvider = { rightReelAngle.floatValue },
                        progress = displayProgress,
                        scrubbing = scrubbing,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { contentDescription = tapeScrubCd }
                            .pointerInput(duration, preview, state.currentSongId, lyricsOpen) {
                                if (duration <= 0L || preview || lyricsOpen) return@pointerInput
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = true)
                                    val startDrag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                        change.consume()
                                    } ?: return@awaitEachGesture
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    var current = displayProgress()
                                    dragFraction = current
                                    try {
                                        val released = horizontalDrag(startDrag.id) { change ->
                                            val dx = change.positionChange().x
                                            if (dx != 0f) {
                                                scrubDirection = if (dx > 0f) 1 else -1
                                                val deltaFrac = dx / size.width.coerceAtLeast(1)
                                                current = (current + deltaFrac).coerceIn(0f, 1f)
                                                dragFraction = current
                                                val spinDelta = deltaFrac * 620f
                                                leftReelAngle.floatValue = (leftReelAngle.floatValue - spinDelta) % 360f
                                                rightReelAngle.floatValue = (rightReelAngle.floatValue - spinDelta) % 360f
                                            }
                                            change.consume()
                                        }
                                        if (released) {
                                            dragFraction?.let { latestOnSeek((duration * it.toDouble()).toLong()) }
                                        }
                                    } finally {
                                        dragFraction = null
                                    }
                                }
                            },
                    )

                    VcrRotaryDial(
                        progress = displayProgress,
                        modifier = Modifier
                            .size(deckHeight.coerceAtMost(56.dp))
                            .pointerInput(duration, preview, state.currentSongId, lyricsOpen) {
                                if (duration <= 0L || preview || lyricsOpen) return@pointerInput
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = true)
                                    val startDrag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                        change.consume()
                                    } ?: return@awaitEachGesture
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    var current = displayProgress()
                                    dragFraction = current
                                    try {
                                        val released = horizontalDrag(startDrag.id) { change ->
                                            val dx = change.positionChange().x
                                            if (dx != 0f) {
                                                scrubDirection = if (dx > 0f) 1 else -1
                                                val deltaFrac = dx / (size.width * 2.4f).coerceAtLeast(1f)
                                                current = (current + deltaFrac).coerceIn(0f, 1f)
                                                dragFraction = current
                                                val spinDelta = deltaFrac * 620f
                                                leftReelAngle.floatValue = (leftReelAngle.floatValue - spinDelta) % 360f
                                                rightReelAngle.floatValue = (rightReelAngle.floatValue - spinDelta) % 360f
                                            }
                                            change.consume()
                                        }
                                        if (released) {
                                            dragFraction?.let { latestOnSeek((duration * it.toDouble()).toLong()) }
                                        }
                                    } finally {
                                        dragFraction = null
                                    }
                                }
                            },
                    )
                }
            }
        }

        // ==================== LAYER B: LIVE MORPHING CURVED CRT SCREEN ====================
        // Glides & scales live directly from the CRT-VHS cabinet into the top-left lyrics header
        // without detaching or interrupting the video stream.
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val wPx = innerScreenWidth.roundToPx().coerceAtLeast(1)
                    val hPx = screenHeight.roundToPx().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                    layout(0, 0) {
                        placeable.place((cabinetLeft + 12.dp).roundToPx(), (cabinetTop + 12.dp).roundToPx())
                    }
                }
                .graphicsLayer {
                    val t = collapseT().coerceIn(0f, 1f)
                    val wPx = innerScreenWidth.toPx().coerceAtLeast(1f)
                    val targetScale = (collapsedWidth.toPx() / wPx).coerceIn(0.10f, 1f)
                    val s = 1f + (targetScale - 1f) * t
                    scaleX = s
                    scaleY = s
                    translationX = (collapsedCenterX - crtCenterX0).toPx() * t
                    translationY = (collapsedCenterY - crtCenterY0).toPx() * t
                }
                .clip(bezelShape)
                .background(Color(0xFF070709))
                .border(
                    width = 1.4.dp,
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.22f),
                        0.5f to Color.Black.copy(alpha = 0.78f),
                        1.0f to Color.White.copy(alpha = 0.16f),
                    ),
                    shape = bezelShape,
                )
                .padding(3.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(glassShape)
                    .background(Color(0xFF0B0B0E)),
                contentAlignment = Alignment.Center,
            ) {
                VinylCover(state, preview, Modifier.fillMaxSize())
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (frameVisible) 0.08f else 0.56f)),
                )

                // Live synchronized MusicVideoLayer (keeps playing smoothly even while morphed into header!)
                if (song != null && presented && !preview) {
                    MusicVideoLayer(
                        song = song,
                        lyrics = state.lyrics,
                        position = rememberPlayhead(state),
                        isPlaying = state.isPlaying,
                        play = true,
                        showLyrics = false,
                        settleMs = 250L,
                        onTap = if (lyricsOpen) null else openFull,
                        onAvailability = { available = it },
                        onCoverChanged = { frameVisible = it > 0.95f },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Analog CRT static snow (ONLY drawn while tuning or unavailable)
                if (showStaticSnow) {
                    Canvas(Modifier.fillMaxSize()) {
                        val tick = staticFrame.intValue
                        var seed = (tick * 2654435761L) xor 0x3C6EF372L
                        fun next(): Float {
                            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
                            return (seed ushr 8).toFloat() / 0x01000000.toFloat()
                        }
                        val snowAlpha = if (song == null || available == false) 0.16f else 0.12f
                        val lineH = 2.dp.toPx()
                        for (i in 0 until 46) {
                            val x = next() * size.width
                            val y = next() * size.height
                            val w = (10f + next() * 38f).dp.toPx()
                            val a = snowAlpha * (0.4f + next() * 0.6f)
                            drawRect(
                                color = Color.White.copy(alpha = a),
                                topLeft = Offset(x, y),
                                size = Size(w, lineH),
                            )
                        }
                        val barY = ((tick * 7) % 100) / 100f * size.height
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.5f to Color.White.copy(alpha = 0.08f),
                                1f to Color.Transparent,
                                startY = barY - 14.dp.toPx(),
                                endY = barY + 14.dp.toPx(),
                            ),
                            topLeft = Offset(0f, barY - 14.dp.toPx()),
                            size = Size(size.width, 28.dp.toPx()),
                        )
                    }
                }

                // Cached CRT glass optics: delicate scanlines, curved edge vignette, & top-left glass glare
                val scanAlpha = if (frameVisible && state.isPlaying) 0.055f else 0.11f
                val showPauseTrack = !state.isPlaying && frameVisible && !preview && !lyricsOpen
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val spacing = 2.8.dp.toPx()
                            val vignette = Brush.radialGradient(
                                0.58f to Color.Transparent,
                                0.88f to Color.Black.copy(alpha = 0.18f),
                                1.00f to Color.Black.copy(alpha = 0.48f),
                                center = Offset(w / 2f, h / 2f),
                                radius = maxOf(w, h) * 0.72f,
                            )
                            val glassGlare = Brush.linearGradient(
                                0.00f to Color.White.copy(alpha = 0.11f),
                                0.22f to Color.White.copy(alpha = 0.03f),
                                0.44f to Color.Transparent,
                                start = Offset(0f, 0f),
                                end = Offset(w * 0.58f, h * 0.58f),
                            )
                            val cornerR = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                            val innerRim = Stroke(1.2.dp.toPx())
                            onDrawBehind {
                                var y = 0f
                                val lineColor = Color.Black.copy(alpha = scanAlpha)
                                while (y < h) {
                                    drawLine(lineColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                                    y += spacing
                                }
                                if (showPauseTrack) {
                                    val bandY = h * 0.80f
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            0.45f to Color.White.copy(alpha = 0.14f),
                                            0.55f to Color(0xFF98FFB3).copy(alpha = 0.08f),
                                            1f to Color.Transparent,
                                            startY = bandY,
                                            endY = bandY + 10.dp.toPx(),
                                        ),
                                        topLeft = Offset(0f, bandY),
                                        size = Size(w, 10.dp.toPx()),
                                    )
                                }
                                drawRect(glassGlare)
                                drawRect(vignette)
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.10f),
                                    cornerRadius = cornerR,
                                    style = innerRim,
                                )
                            }
                        },
                )

                // Retro VCR On-Screen Display (fades cleanly away as CRT shrinks into the mini lyrics header)
                val osdPhosphor = Color(0xFF9EF7B4)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .graphicsLayer {
                            alpha = (1f - collapseT().coerceIn(0f, 1f) * 2.8f).coerceIn(0f, 1f)
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val osdStyle = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.85f),
                            offset = Offset(0f, 1f),
                            blurRadius = 3f,
                        ),
                    )
                    // Al rebobinar, el texto cambia con cada movimiento del dedo: que cambie solo él.
                    IsolatedScope {
                        val activeDrag = tapeDrag.value
                        val osdText = when {
                            activeDrag != null && duration > 0L -> {
                                val targetMs = (activeDrag * duration.toDouble()).toLong().coerceIn(0L, duration)
                                val prefix = if (scrubDirection >= 0) "▶▶ FF" else "◀◀ REW"
                                "$prefix  ${modernFormatTime(targetMs)}"
                            }
                            !preview && (song == null || available == false) -> "AV-1 · VHS"
                            !preview && presented && !frameVisible -> "CH 03 · TUNING"
                            !state.isPlaying -> "❚❚ PAUSE"
                            else -> "▶ PLAY · SP"
                        }
                        val osdColor = if (activeDrag != null) osdPhosphor else Color.White
                        BasicText(
                            text = osdText,
                            style = osdStyle.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.9.sp,
                            ),
                            color = { osdColor.copy(alpha = osdAlpha.value) },
                        )
                    }
                    if (!scrubbing && frameVisible) {
                        BasicText(
                            text = "HI-FI",
                            style = osdStyle.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 9.sp,
                                letterSpacing = 1.sp,
                            ),
                            color = { Color.White.copy(alpha = osdAlpha.value * 0.78f) },
                        )
                    }
                }

                // Centered NO SIGNAL overlay (also fades cleanly when minimized into the header)
                androidx.compose.animation.AnimatedVisibility(
                    visible = !preview && !lyricsOpen && (song == null || available == false),
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(180)),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.54f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "NO SIGNAL",
                            color = osdPhosphor.copy(alpha = 0.92f),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 2.sp,
                        )
                        Text(
                            text = stringResource(R.string.vinyl_video_unavailable),
                            color = Color.White.copy(alpha = 0.82f),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VcrStatusAndVents(
    isPlaying: Boolean,
    isTuning: Boolean,
    modifier: Modifier = Modifier,
) {
    val tuningAlpha = if (isTuning) {
        val pulse = rememberInfiniteTransition(label = "vcrLed")
        pulse.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
            label = "vcrLedPulse",
        )
    } else {
        null
    }
    val ledColor = when {
        isTuning -> Color(0xFFF5C35E)
        isPlaying -> Color(0xFF5CE89A)
        else -> Color(0xFFD64E5B)
    }
    val steadyStrength = if (isPlaying) 1f else 0.72f

    Column(
        modifier = modifier.padding(vertical = 3.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Canvas(Modifier.size(9.dp)) {
                val ledStrength = tuningAlpha?.value ?: steadyStrength
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to ledColor.copy(alpha = 0.65f * ledStrength),
                        1f to Color.Transparent,
                        center = c,
                        radius = size.minDimension * 0.95f,
                    ),
                    radius = size.minDimension * 0.95f,
                    center = c,
                )
                drawCircle(Color(0xFF0A0A0D), size.minDimension * 0.38f, c)
                drawCircle(ledColor.copy(alpha = ledStrength), size.minDimension * 0.28f, c)
            }
            Text(
                text = "VHS",
                color = Color(0xFF9C9AA2),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                letterSpacing = 0.8.sp,
            )
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .padding(horizontal = 3.dp),
        ) {
            val slots = 4
            val slotH = 2.4.dp.toPx()
            val gap = (size.height - slots * slotH) / (slots - 1).coerceAtLeast(1)
            val corner = CornerRadius(slotH / 2f, slotH / 2f)
            for (i in 0 until slots) {
                val y = i * (slotH + gap)
                drawRoundRect(
                    color = Color(0xFF070709),
                    topLeft = Offset(0f, y),
                    size = Size(size.width, slotH),
                    cornerRadius = corner,
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(slotH / 2f, y + slotH + 0.5f),
                    end = Offset(size.width - slotH / 2f, y + slotH + 0.5f),
                    strokeWidth = 0.7f,
                )
            }
        }
    }
}

@Composable
private fun VhsCassetteWindow(
    leftAngleProvider: () -> Float,
    rightAngleProvider: () -> Float,
    progress: () -> Float,
    scrubbing: Boolean,
    modifier: Modifier = Modifier,
) {
    val windowShape = RoundedCornerShape(11.dp)
    val rimColor = if (scrubbing) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.13f)

    Box(
        modifier = modifier
            .clip(windowShape)
            .background(Color(0xFF09090C))
            .border(1.dp, rimColor, windowShape),
    ) {
        // Los carretes giran en cada fotograma: todo lo que no depende de su ángulo se calcula aparte y se guarda.
        // La cinta que lleva cada uno cambia con la canción, dos veces por segundo.
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val w = size.width
                val h = size.height
                val cy = h * 0.48f
                val leftCx = w * 0.28f
                val rightCx = w * 0.72f
                val played = progress()

                val bay = Brush.verticalGradient(
                    0f to Color(0xFF101014),
                    0.5f to Color(0xFF0A0A0D),
                    1f to Color(0xFF070709),
                )

                val maxPackR = minOf(h * 0.43f, w * 0.21f)
                val hubOuterR = maxPackR * 0.54f
                val minPackR = hubOuterR + (maxPackR - hubOuterR) * 0.16f
                val leftPackR = minPackR + (maxPackR - minPackR) * (1f - played)
                val rightPackR = minPackR + (maxPackR - minPackR) * played

                val guideY = h * 0.84f
                val leftGuide = Offset(w * 0.13f, guideY)
                val rightGuide = Offset(w * 0.87f, guideY)
                val tapeWidth = 1.6.dp.toPx()
                val tapeColor = Color(0xFF34323A)
                val rollerR = 2.4.dp.toPx()

                val leftReel = VhsReelDrawing(this, Offset(leftCx, cy), leftPackR, hubOuterR)
                val rightReel = VhsReelDrawing(this, Offset(rightCx, cy), rightPackR, hubOuterR)

                val railStart = w * 0.15f
                val railEnd = w * 0.85f
                val railY = h - 4.5.dp.toPx()
                val needleX = railStart + (railEnd - railStart) * played
                val needleColor = if (scrubbing) Color(0xFF9EF7B4) else Color.White.copy(alpha = 0.72f)
                val glare = Brush.linearGradient(
                    0.0f to Color.White.copy(alpha = 0.09f),
                    0.35f to Color.White.copy(alpha = 0.02f),
                    0.55f to Color.Transparent,
                    start = Offset(0f, 0f),
                    end = Offset(w * 0.55f, h),
                )

                onDrawBehind {
                    drawRect(bay)
                    drawLine(tapeColor, Offset(leftCx - leftPackR * 0.82f, cy + leftPackR * 0.48f), leftGuide, tapeWidth)
                    drawLine(tapeColor, leftGuide, rightGuide, tapeWidth)
                    drawLine(tapeColor, rightGuide, Offset(rightCx + rightPackR * 0.82f, cy + rightPackR * 0.48f), tapeWidth)
                    drawCircle(Color(0xFF8C8A92), rollerR, leftGuide)
                    drawCircle(Color(0xFF8C8A92), rollerR, rightGuide)

                    with(leftReel) { draw(leftAngleProvider()) }
                    with(rightReel) { draw(rightAngleProvider()) }

                    for (t in 0..8) {
                        val tx = railStart + (railEnd - railStart) * (t / 8f)
                        val tickH = if (t % 4 == 0) 3.2.dp.toPx() else 1.8.dp.toPx()
                        drawLine(
                            color = Color.White.copy(alpha = 0.14f),
                            start = Offset(tx, railY - tickH),
                            end = Offset(tx, railY),
                            strokeWidth = 0.8.dp.toPx(),
                        )
                    }
                    drawLine(
                        color = needleColor,
                        start = Offset(needleX, railY - 4.5.dp.toPx()),
                        end = Offset(needleX, railY + 0.5.dp.toPx()),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawRect(glare)
                }
            },
        )
    }
}

/** Un carrete con sus pinceles y posiciones ya calculados. */
private class VhsReelDrawing(
    density: Density,
    private val center: Offset,
    private val packRadius: Float,
    private val hubRadius: Float,
) {
    private val pack = Brush.radialGradient(
        0.0f to Color(0xFF1F1D24),
        0.78f to Color(0xFF141318),
        1.0f to Color(0xFF28262E),
        center = center,
        radius = packRadius,
    )
    private val layerStroke = Stroke(with(density) { 0.7.dp.toPx() })
    private val rimStroke = Stroke(with(density) { 0.8.dp.toPx() })
    private val toothWidth = (hubRadius * 0.24f).coerceAtLeast(with(density) { 1.8.dp.toPx() })
    private val toothStarts = List(TEETH) { tooth(it, hubRadius * 0.44f) }
    private val toothEnds = List(TEETH) { tooth(it, hubRadius * 0.80f) }

    private fun tooth(index: Int, radius: Float): Offset {
        val rad = (index * 360.0 / TEETH) * PI / 180.0
        return center + Offset(cos(rad).toFloat() * radius, sin(rad).toFloat() * radius)
    }

    fun DrawScope.draw(angleDeg: Float) {
        drawCircle(brush = pack, radius = packRadius, center = center)
        for (i in 1..LAYERS) {
            drawCircle(
                color = Color.White.copy(alpha = 0.07f),
                radius = hubRadius + (packRadius - hubRadius) * (i / (LAYERS + 0.5f)),
                center = center,
                style = layerStroke,
            )
        }
        drawCircle(Color.White.copy(alpha = 0.14f), packRadius, center, style = rimStroke)

        rotate(degrees = angleDeg, pivot = center) {
            drawCircle(Color(0xFFD5D4D8), hubRadius, center)
            drawCircle(Color(0xFF1A191E), hubRadius * 0.74f, center)
            for (i in 0 until TEETH) {
                drawLine(
                    color = if (i == 0) Color.White else Color(0xFFC5C3CA),
                    start = toothStarts[i],
                    end = toothEnds[i],
                    strokeWidth = toothWidth,
                    cap = StrokeCap.Butt,
                )
            }
            drawCircle(Color(0xFF0A0A0D), hubRadius * 0.42f, center)
            drawCircle(Color(0xFF47454C), hubRadius * 0.22f, center)
        }
    }

    private companion object {
        const val TEETH = 6
        const val LAYERS = 3
    }
}

@Composable
private fun VcrRotaryDial(
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f * 0.90f
            val dialAngle = -135f + progress() * 270f

            drawCircle(Color.Black.copy(alpha = 0.55f), r * 1.06f, c + Offset(0f, 1.5.dp.toPx()))
            drawCircle(Color(0xFF28272D), r, c)

            rotate(degrees = dialAngle, pivot = c) {
                val ridges = 18
                for (i in 0 until ridges) {
                    val rad = (i * 360.0 / ridges) * PI / 180.0
                    val inner = c + Offset(cos(rad).toFloat() * r * 0.84f, sin(rad).toFloat() * r * 0.84f)
                    val outer = c + Offset(cos(rad).toFloat() * r * 0.98f, sin(rad).toFloat() * r * 0.98f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.16f),
                        start = inner,
                        end = outer,
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(0xFF4C4A52),
                        0.7f to Color(0xFF2E2D33),
                        1.0f to Color(0xFF1D1C21),
                        center = c - Offset(r * 0.2f, r * 0.2f),
                        radius = r * 1.1f,
                    ),
                    radius = r * 0.80f,
                    center = c,
                )
                drawCircle(Color(0xFFBEBDBF).copy(alpha = 0.55f), r * 0.79f, c, style = Stroke(0.9.dp.toPx()))
                drawLine(
                    color = Color(0xFFEAE9EC),
                    start = c + Offset(0f, -r * 0.30f),
                    end = c + Offset(0f, -r * 0.70f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            drawCircle(Color(0xFF5A5860), r * 0.18f, c)
        }
    }
}
