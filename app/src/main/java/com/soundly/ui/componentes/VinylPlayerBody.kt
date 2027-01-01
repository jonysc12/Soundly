package com.soundly.ui.componentes

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.LyricsRequestEffect
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.ai.DirectorCaption
import com.soundly.ui.componentes.ai.DirectorPresentation
import com.soundly.ui.componentes.ai.LocalDirecting
import com.soundly.ui.componentes.ai.PresentationScrim
import com.soundly.ui.theme.rememberSoundlyBackdrop
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.mochiBackdropSource
import kotlin.math.roundToInt

/** Silky exponential ease-out curve for the Vinyl <-> Lyrics continuous choreography. */
private val VinylMorphEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private const val VINYL_MORPH_MS = 500
private val HEADER_TOP = 6.dp
private val MINI_VINYL_SIZE = 50.dp
private val MINI_VINYL_RADIUS = MINI_VINYL_SIZE / 2
private val MINI_CRT_WIDTH = 66.dp
private val MINI_VINYL_START = 20.dp
private val LYRICS_STAGE_TOP = HEADER_TOP + MINI_VINYL_SIZE + 10.dp

@Composable
internal fun VinylPlayerBody(
    state: PlayerUiState,
    song: Song?,
    tint: Color,
    videoAllowed: Boolean,
    videoEnabled: Boolean,
    animateArtwork: Boolean,
    onModeChanged: (Boolean) -> Unit,
    onOpenMenu: (androidx.compose.ui.geometry.Rect?) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDevice: () -> Unit,
    onArtistClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    textAlignCentered: Boolean,
    marqueeTextEnabled: Boolean,
    showLyricsPreview: Boolean = true,
    modifier: Modifier = Modifier,
    lyricsStyle: LyricsStyle = LyricsStyle.STANDARD,
    onVocalLevelChange: (Float) -> Unit = {},
    positionNow: (() -> Long)? = null,
    preview: Boolean = false,
    covered: Boolean = false,
    windowInsets: WindowInsets = WindowInsets.safeDrawing,
    stageTint: () -> Color = { tint },
) {
    val slot = LocalMusicVideoPresented.current
    val expanded by remember(slot) { derivedStateOf { slot() } }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val presented = expanded && !covered && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val video = videoAllowed && videoEnabled
    val stageColor = lerp(Color(0xFF171518), tint, 0.34f)
    val ink = lerp(Color.White, tint, 0.16f)
    val playhead = rememberPlayhead(state)
    val durationMs = state.durationMs
    val progress: () -> Float = remember(playhead, durationMs) { { playheadFraction(playhead(), durationMs) } }
    val canStageLyrics = rememberCanStageContent() && !preview
    val playerAwake = LocalPlayerAwake.current

    var lyricsOpen by remember { mutableStateOf(false) }
    val hasLyrics = state.lyrics.syncedLines.isNotEmpty() ||
        state.lyrics.structuredLines.isNotEmpty() ||
        !state.lyrics.plainText.isNullOrBlank()

    // Single continuous morph progress driving the Vinyl flight, tonearm lift,
    // staggered pill exit, gliding title/artist credits, and rising lyrics stage.
    val lyricsProgressState = animateFloatAsState(
        targetValue = if (lyricsOpen) 1f else 0f,
        animationSpec = tween(durationMillis = VINYL_MORPH_MS, easing = VinylMorphEasing),
        label = "vinylLyricsMorph",
    )
    val lyricsT: () -> Float = { lyricsProgressState.value }
    val lyricsMounted by remember { derivedStateOf { lyricsProgressState.value > 0.01f } }
    val lyricsInteractive by remember { derivedStateOf { lyricsProgressState.value > 0.65f } }
    val leftMenuMounted by remember { derivedStateOf { lyricsProgressState.value < 0.42f } }

    LaunchedEffect(expanded) {
        if (!expanded) lyricsOpen = false
    }
    // Solo desplegado: al plegarse se cierra la letra, y una petición atendida antes se perdería.
    if (expanded && !preview) LyricsRequestEffect { lyricsOpen = true }

    // Se registra al abrir la letra: el reproductor se monta antes de verse, y atiende el gesto el último en llegar.
    if (lyricsOpen) {
        BackHandler { lyricsOpen = false }
    }

    val toggleLyrics: () -> Unit = {
        lyricsOpen = !lyricsOpen
    }
    val headerMediaWidth by animateDpAsState(
        targetValue = if (video) MINI_CRT_WIDTH else MINI_VINYL_SIZE,
        animationSpec = tween(durationMillis = 360, easing = VinylMorphEasing),
        label = "vinylHeaderMediaWidth",
    )

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = 19.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Bold,
    )
    val artistStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 14.sp,
        lineHeight = 18.sp,
    )

    val vinylBackdrop = rememberSoundlyBackdrop(background = stageColor)
    CompositionLocalProvider(
        LocalPlayerTint provides ink,
        LocalPlayerMochiBackdrop provides vinylBackdrop,
    ) {
        Box(
            modifier
                .fillMaxSize(),
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .mochiBackdropSource(vinylBackdrop)
                    .drawWithCache {
                        val stage = Brush.verticalGradient(
                            listOf(lerp(Color(0xFF171518), stageTint(), 0.34f), Color(0xFF100F12)),
                        )
                        onDrawBehind { drawRect(stage) }
                    },
            )
            // Lo que medirá la zona útil, para componerla con el resto y no durante la medida.
            val viewport = LocalPlayerViewport.current
            val density = LocalDensity.current
            val layoutDirection = LocalLayoutDirection.current
            val expectedRoot = remember(viewport, density, layoutDirection, windowInsets) {
                if (viewport == IntSize.Zero) IntSize.Zero else Snapshot.withoutReadObservation {
                    IntSize(
                        viewport.width - windowInsets.getLeft(density, layoutDirection) -
                            windowInsets.getRight(density, layoutDirection),
                        viewport.height - windowInsets.getTop(density) - windowInsets.getBottom(density),
                    )
                }
            }
            KnownSizeBox(
                expectedRoot,
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(windowInsets),
            ) {
            val rootSize = IntSize(constraints.maxWidth, constraints.maxHeight)
            val rootW = maxWidth
            val rootH = maxHeight
            val wide = rootW > rootH && rootW >= 540.dp
            val short = rootH < 610.dp
            val sideControls = !wide && !short && !video
            val previousAvailable = rememberCanGoBack(state, playhead)
            val swipeNext by rememberUpdatedState(onNext)
            val swipePrevious by rememberUpdatedState(onPrevious)
            val swipeRecord = if (preview || lyricsOpen) {
                Modifier
            } else {
                Modifier.pointerInput(state.currentSongId, state.canSkipNext, previousAvailable) {
                    var travel = 0f
                    val threshold = 72.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { travel = 0f },
                        onDragEnd = {
                            if (travel <= -threshold && state.canSkipNext) swipeNext()
                            if (travel >= threshold && previousAvailable) swipePrevious()
                        },
                        onHorizontalDrag = { _, delta -> travel += delta },
                    )
                }
            }

            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Minimal subtle drag handle — no top buttons
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val directing = LocalDirecting.current
                    Box(
                        modifier = Modifier
                            .height(4.dp)
                            .then(
                                if (directing != null) {
                                    Modifier
                                } else {
                                    Modifier.width(36.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.28f))
                                },
                            ),
                    ) {
                        // Ocupa el sitio del asa y nada más: el disco llega casi hasta arriba.
                        if (directing != null) {
                            DirectorCaption(
                                directing = directing,
                                style = MaterialTheme.typography.labelSmall,
                                color = ink.copy(alpha = 0.82f),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .wrapContentHeight(unbounded = true)
                                    .offset(y = (-3).dp)
                                    .widthIn(max = 320.dp),
                            )
                        }
                    }
                }

                // ==================== MAIN STAGE + INTEGRATED CHOREOGRAPHED MORPH ====================
                if (!wide && !short) {
                    // Lo que dejan el asa de arriba y la fila de botones de abajo.
                    val expectedStage = remember(rootSize, viewport, density) {
                        if (viewport == IntSize.Zero) IntSize.Zero else with(density) {
                            IntSize(
                                rootSize.width,
                                rootSize.height - (10.dp.roundToPx() + 4.dp.roundToPx() * 2) -
                                    (8.dp.roundToPx() + 14.dp.roundToPx() + BOTTOM_ACTION_SIZE.roundToPx()),
                            )
                        }
                    }
                    KnownSizeBox(
                        expectedStage,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        val stageSize = IntSize(constraints.maxWidth, constraints.maxHeight)
                        val bodyW = maxWidth
                        val bodyH = maxHeight
                        val sideInset = ((bodyW - 540.dp) / 2).coerceAtLeast(0.dp)
                        val creditsHeight = 50.dp
                        val lyricStripHeight = 56.dp
                        val horizontalRailHeight = if (sideControls) 0.dp else 54.dp

                        // Generous separation between song credits & bottom buttons,
                        // preview lyrics perched higher above the song credits,
                        // and playback pills positioned lower while the vinyl stays higher up.
                        val creditsRestY = (bodyH - creditsHeight - 22.dp).coerceAtLeast(LYRICS_STAGE_TOP)
                        val lyricStripRestY = (creditsRestY - lyricStripHeight - 12.dp).coerceAtLeast(0.dp)
                        val horizontalRailRestY = (
                            (if (showLyricsPreview) lyricStripRestY else creditsRestY) - horizontalRailHeight - 10.dp
                            ).coerceAtLeast(0.dp)
                        val stageH = (
                            when {
                                !sideControls -> horizontalRailRestY - 6.dp
                                showLyricsPreview -> lyricStripRestY - 6.dp
                                else -> creditsRestY - 12.dp
                            }
                            ).coerceAtLeast(180.dp)
                        val sideRailTop = (stageH - 208.dp).coerceAtLeast(16.dp)

                        // 1. Hardware Deck (Vinyl turntable morphs continuously into Mini Vinyl;
                        //    Retro CRT-VHS deck morphs its live curved CRT screen directly into Mini CRT!)
                        AnimatedContent(
                            targetState = video,
                            transitionSpec = {
                                (scaleIn(
                                    initialScale = if (lyricsOpen) 0.84f else 0.90f,
                                    animationSpec = tween(380, easing = VinylMorphEasing),
                                ) + slideInVertically(
                                    animationSpec = tween(380, easing = VinylMorphEasing),
                                ) { if (lyricsOpen) 0 else it / 16 } + fadeIn(tween(280))) togetherWith (scaleOut(
                                    targetScale = if (lyricsOpen) 0.86f else 0.92f,
                                    animationSpec = tween(220),
                                ) + slideOutVertically(
                                    animationSpec = tween(220),
                                ) { if (lyricsOpen) 0 else -it / 20 } + fadeOut(tween(180)))
                            },
                            label = "vinylHardwareMode",
                            modifier = Modifier.fillMaxSize(),
                        ) { showVideo ->
                            if (showVideo) {
                                // LIVE CURVED CRT MONITOR — glides & scales directly into the top-left
                                // lyrics header while the outer cabinet & VHS bay gently dissolve away!
                                VinylVideoDeck(
                                    state = state,
                                    song = song,
                                    tint = tint,
                                    presented = presented && video,
                                    preview = preview,
                                    progress = progress,
                                    onSeek = onSeek,
                                    collapseT = lyricsT,
                                    collapsedCenterX = sideInset + MINI_VINYL_START + MINI_CRT_WIDTH / 2,
                                    collapsedCenterY = HEADER_TOP + MINI_VINYL_RADIUS,
                                    collapsedWidth = MINI_CRT_WIDTH,
                                    stageHeightOverride = stageH,
                                    lyricsOpen = lyricsOpen,
                                    knownSize = stageSize,
                                    modifier = Modifier.fillMaxSize().then(swipeRecord),
                                )
                            } else {
                                // THE REAL SPINNING VINYL PLATTER — flies & shrinks continuously into
                                // (MINI_VINYL_START + 25.dp, HEADER_TOP + 25.dp) without stopping its spin!
                                VinylDeck(
                                    state = state,
                                    song = song,
                                    preview = preview,
                                    animateArtwork = animateArtwork,
                                    presented = presented && !video,
                                    progress = progress,
                                    onSeek = onSeek,
                                    collapseT = lyricsT,
                                    collapsedCenterX = sideInset + MINI_VINYL_START + MINI_VINYL_RADIUS,
                                    collapsedCenterY = HEADER_TOP + MINI_VINYL_RADIUS,
                                    collapsedRadius = MINI_VINYL_RADIUS,
                                    stageHeightOverride = stageH,
                                    tonearmRetracted = lyricsOpen,
                                    knownSize = stageSize,
                                    modifier = Modifier.fillMaxSize().then(swipeRecord),
                                )
                            }
                        }

                        // La presentación de cada tema, sobre el disco.
                        DirectorPresentation(
                            scrim = PresentationScrim.HALO,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(minOf(stageH, bodyW * 1.3f))
                                .graphicsLayer { alpha = (1f - 3f * lyricsT()).coerceIn(0f, 1f) },
                        )

                        // 2. Staggered side transport pills (Audio mode) or horizontal transport rail (Video mode)
                        if (sideControls) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(y = sideRailTop)
                                    .padding(end = 16.dp),
                            ) {
                                VinylTransport(
                                    state = state,
                                    horizontal = false,
                                    onLike = onToggleFavorite,
                                    onPrevious = onPrevious,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    exitProgress = lyricsT,
                                    interactive = !lyricsOpen,
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 540.dp)
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .offset { IntOffset(0, horizontalRailRestY.roundToPx()) }
                                    .padding(horizontal = 24.dp)
                                    .graphicsLayer {
                                        val t = lyricsT()
                                        val remain = (1f - t * 2.4f).coerceIn(0f, 1f)
                                        alpha = remain
                                        translationY = 18.dp.toPx() * t
                                        val s = 0.92f + 0.08f * remain
                                        scaleX = s
                                        scaleY = s
                                    },
                            ) {
                                VinylTransport(
                                    state = state,
                                    horizontal = true,
                                    onLike = onToggleFavorite,
                                    onPrevious = onPrevious,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    interactive = !lyricsOpen,
                                )
                            }
                        }

                        // 3. Live single-line lyric strip — lifts & dissolves gracefully into the rising LyricsPanel
                        if (showLyricsPreview && leftMenuMounted) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 540.dp)
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .offset {
                                        val t = lyricsT()
                                        IntOffset(0, (lyricStripRestY.toPx() - 28.dp.toPx() * t).roundToInt())
                                    }
                                    .padding(horizontal = 24.dp)
                                    .graphicsLayer {
                                        alpha = (1f - lyricsT() * 3.0f).coerceIn(0f, 1f)
                                    },
                            ) {
                                CurrentLyricStrip(
                                    state = state,
                                    position = playhead,
                                    isPlaying = state.isPlaying && presented && !preview && !lyricsOpen,
                                    trackKey = state.currentSongId,
                                    onClick = { if (!lyricsOpen) lyricsOpen = true },
                                    preview = preview,
                                    centerWhenFits = textAlignCentered,
                                )
                            }
                        }

                        // 4. Rising Full-Height Lyrics Stage (mounted only while visible, zero inline style bar!)
                        //    La letra se prepara con el reproductor ya abierto y quieto; al tocarla solo sube.
                        val lyricsInput = remember(
                            state.lyrics, state.isPlaying, state.currentSongId, state.title, state.artist,
                            state.durationMs, state.vocalLevel, state.isVocalProcessing, state.vocalModelAvailable,
                        ) { state }
                        StagedContent(
                            visible = { lyricsMounted },
                            input = lyricsInput,
                            prepare = { canStageLyrics && expanded },
                            prepareDelayMs = PANEL_PREPARE_DELAY_MS,
                            urgent = { lyricsOpen },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = LYRICS_STAGE_TOP)
                                .graphicsLayer {
                                    val panelT = ((lyricsT() - 0.16f) / 0.84f).coerceIn(0f, 1f)
                                    alpha = panelT
                                    translationY = (1f - panelT) * 44.dp.toPx()
                                    val s = 0.965f + 0.035f * panelT
                                    scaleX = s
                                    scaleY = s
                                },
                        ) { panelState ->
                            val panelAwake = remember(playerAwake) { { lyricsMounted && playerAwake() } }
                            CompositionLocalProvider(LocalPlayerAwake provides panelAwake) {
                                VinylLyricsStage(
                                    state = panelState,
                                    lyricsStyle = lyricsStyle,
                                    onSeek = onSeek,
                                    onVocalLevelChange = onVocalLevelChange,
                                    positionNow = positionNow,
                                    active = presented && lyricsOpen,
                                    preview = preview,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        // 5. Left-side Vertical Three-Dots Menu Button at rest (to the LEFT of song title & artist!)
                        //    Gracefully shrinks & fades out in place as the credits lift into the lyrics header,
                        //    unmounting before the Mini Vinyl docks so taps never collide.
                        if (leftMenuMounted) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset {
                                        val t = lyricsT()
                                        IntOffset(
                                            x = (sideInset + 24.dp).roundToPx(),
                                            y = (creditsRestY + 7.dp - 14.dp * t).roundToPx(),
                                        )
                                    }
                                    .graphicsLayer {
                                        val remain = (1f - lyricsT() * 2.6f).coerceIn(0f, 1f)
                                        alpha = remain
                                        val s = 0.72f + 0.28f * remain
                                        scaleX = s
                                        scaleY = s
                                    },
                            ) {
                                VinylMenuButton(
                                    tint = ink,
                                    onClick = { rect -> if (!lyricsOpen) onOpenMenu(rect) },
                                )
                            }
                        }

                        // 6. Gliding Song Title + Artist Name — travels smoothly up along the exact vertical rail
                        //    from beside the left menu button straight into the Lyrics Header beside the Mini Vinyl,
                        //    measured in the layout phase for zero per-frame recompositions.
                        val headerRightReserve = 116.dp
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .layout { measurable, constraints ->
                                    val t = lyricsT()
                                    val startX = lerpDp(
                                        sideInset + 76.dp,
                                        sideInset + MINI_VINYL_START + headerMediaWidth + 12.dp,
                                        t,
                                    ).roundToPx()
                                    val endPad = lerpDp(sideInset + 24.dp, sideInset + headerRightReserve, t).roundToPx()
                                    val y = lerpDp(creditsRestY, HEADER_TOP + 4.dp, t).roundToPx()
                                    val room = (constraints.maxWidth - startX - endPad).coerceAtLeast(100.dp.roundToPx())
                                    // En vuelo el ancho avanza a saltos: volver a componer las dos líneas de texto en
                                    // cada fotograma no se nota y era lo más caro del recorrido.
                                    val step = if (t > 0f && t < 1f && !textAlignCentered) 8.dp.roundToPx() else 1
                                    val targetW = room - room % step
                                    val placeable = measurable.measure(
                                        Constraints(
                                            minWidth = targetW,
                                            maxWidth = targetW,
                                            minHeight = 0,
                                            maxHeight = constraints.maxHeight,
                                        ),
                                    )
                                    layout(0, 0) {
                                        placeable.place(startX, y)
                                    }
                                }
                                .graphicsLayer {
                                    val s = 1f - 0.06f * lyricsT()
                                    scaleX = s
                                    scaleY = s
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .then(
                                    if (lyricsInteractive) {
                                        Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { lyricsOpen = false }
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            SongMetadata(
                                title = state.title,
                                artist = state.artist,
                                onColor = Color.White,
                                subColor = ink.copy(alpha = 0.74f),
                                titleStyle = titleStyle,
                                artistStyle = artistStyle,
                                marqueeTextEnabled = marqueeTextEnabled,
                                textAlignCentered = textAlignCentered && !lyricsOpen,
                                isUltraShortScreen = false,
                                isTinyScreen = false,
                                onArtistClick = {
                                    if (lyricsOpen) lyricsOpen = false else onArtistClick()
                                },
                            )
                        }

                        // 7. Tap target on the morphed Mini Spinning Vinyl or Mini Live CRT in the top-left header
                        if (lyricsInteractive) {
                            Box(
                                modifier = Modifier
                                    .offset(x = sideInset + MINI_VINYL_START - 4.dp, y = HEADER_TOP - 4.dp)
                                    .size(width = headerMediaWidth + 8.dp, height = MINI_VINYL_SIZE + 8.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { lyricsOpen = false },
                            )
                        }

                        // 8. Lyrics Header Right Controls (Compact Play/Pause + Rounded Vertical Menu)
                        //    bloom smoothly into place as the credits dock into the header.
                        if (lyricsMounted) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(y = HEADER_TOP + 6.dp)
                                    .padding(end = sideInset + 20.dp)
                                    .graphicsLayer {
                                        val enter = ((lyricsT() - 0.42f) / 0.58f).coerceIn(0f, 1f)
                                        alpha = enter
                                        val s = 0.74f + 0.26f * enter
                                        scaleX = s
                                        scaleY = s
                                        translationX = (1f - enter) * 14.dp.toPx()
                                    },
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VinylHeaderPlayButton(
                                    isPlaying = state.isPlaying,
                                    isLoading = state.isLoading || state.isBuffering,
                                    tint = ink,
                                    onClick = onPlayPause,
                                )
                                VinylMenuButton(
                                    tint = ink,
                                    onClick = onOpenMenu,
                                )
                            }
                        }
                    }
                } else {
                    // ==================== WIDE (LANDSCAPE) & SHORT WINDOW LAYOUT ====================
                    val compactStageHeight = (rootH - 230.dp)
                        .coerceIn(174.dp, maxOf(174.dp, rootW * 1.26f))
                    AnimatedContent(
                        targetState = lyricsOpen,
                        transitionSpec = {
                            (fadeIn(tween(340, easing = VinylMorphEasing)) +
                                slideInVertically(tween(360, easing = VinylMorphEasing)) { it / 14 }) togetherWith
                                (fadeOut(tween(200)) + slideOutVertically(tween(220)) { -it / 18 })
                        },
                        label = "vinylCompactLyrics",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) { showingLyrics ->
                        if (showingLyrics) {
                            Column(Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MiniSpinningVinyl(
                                        state = state,
                                        spinning = state.isPlaying && presented && !preview,
                                        preview = preview,
                                        onClick = { lyricsOpen = false },
                                        modifier = Modifier.size(46.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Box(Modifier.weight(1f)) {
                                        SongMetadata(
                                            title = state.title,
                                            artist = state.artist,
                                            onColor = Color.White,
                                            subColor = ink.copy(alpha = 0.74f),
                                            titleStyle = titleStyle,
                                            artistStyle = artistStyle,
                                            marqueeTextEnabled = marqueeTextEnabled,
                                            textAlignCentered = false,
                                            isUltraShortScreen = true,
                                            isTinyScreen = false,
                                            onArtistClick = onArtistClick,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    VinylHeaderPlayButton(
                                        isPlaying = state.isPlaying,
                                        isLoading = state.isLoading || state.isBuffering,
                                        tint = ink,
                                        onClick = onPlayPause,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    VinylMenuButton(tint = ink, onClick = onOpenMenu)
                                }
                                VinylLyricsStage(
                                    state = state,
                                    lyricsStyle = lyricsStyle,
                                    onSeek = onSeek,
                                    onVocalLevelChange = onVocalLevelChange,
                                    positionNow = positionNow,
                                    active = presented,
                                    preview = preview,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        } else if (wide) {
                            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    Box(Modifier.fillMaxWidth().weight(1f)) {
                                        if (video) {
                                            VinylVideoDeck(
                                                state = state, song = song, tint = tint,
                                                presented = presented && video, preview = preview,
                                                progress = progress, onSeek = onSeek,
                                                modifier = Modifier.fillMaxSize().then(swipeRecord),
                                            )
                                        } else {
                                            VinylDeck(
                                                state = state, song = song, preview = preview,
                                                animateArtwork = animateArtwork, presented = presented && !video,
                                                progress = progress, onSeek = onSeek,
                                                modifier = Modifier.fillMaxSize().then(swipeRecord),
                                            )
                                        }
                                        DirectorPresentation(Modifier.fillMaxSize(), PresentationScrim.HALO)
                                    }
                                    if (showLyricsPreview) {
                                        CurrentLyricStrip(
                                            state = state, position = playhead,
                                            isPlaying = state.isPlaying && presented && !preview,
                                            trackKey = state.currentSongId, onClick = { lyricsOpen = true },
                                            modifier = Modifier.padding(horizontal = 24.dp), preview = preview,
                                            centerWhenFits = textAlignCentered,
                                        )
                                    }
                                }
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    VinylTransport(state, true, onToggleFavorite, onPrevious, onPlayPause, onNext)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        VinylMenuButton(tint = ink, onClick = onOpenMenu)
                                        Spacer(Modifier.width(14.dp))
                                        Box(Modifier.weight(1f)) {
                                            SongMetadata(
                                                title = state.title, artist = state.artist,
                                                onColor = Color.White, subColor = ink.copy(alpha = 0.74f),
                                                titleStyle = titleStyle, artistStyle = artistStyle,
                                                marqueeTextEnabled = marqueeTextEnabled,
                                                textAlignCentered = textAlignCentered,
                                                isUltraShortScreen = short, isTinyScreen = false,
                                                onArtistClick = onArtistClick,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Box(Modifier.fillMaxWidth().height(compactStageHeight)) {
                                        if (video) {
                                            VinylVideoDeck(
                                                state = state, song = song, tint = tint,
                                                presented = presented && video, preview = preview,
                                                progress = progress, onSeek = onSeek,
                                                modifier = Modifier.fillMaxSize().then(swipeRecord),
                                            )
                                        } else {
                                            VinylDeck(
                                                state = state, song = song, preview = preview,
                                                animateArtwork = animateArtwork, presented = presented && !video,
                                                progress = progress, onSeek = onSeek,
                                                modifier = Modifier.fillMaxSize().then(swipeRecord),
                                            )
                                        }
                                        DirectorPresentation(Modifier.fillMaxSize(), PresentationScrim.HALO)
                                    }
                                    if (showLyricsPreview) {
                                        CurrentLyricStrip(
                                            state = state, position = playhead,
                                            isPlaying = state.isPlaying && presented && !preview,
                                            trackKey = state.currentSongId, onClick = { lyricsOpen = true },
                                            modifier = Modifier.padding(horizontal = 24.dp), preview = preview,
                                            centerWhenFits = textAlignCentered,
                                        )
                                    }
                                }
                                Column(
                                    Modifier
                                        .widthIn(max = 540.dp)
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VinylTransport(state, true, onToggleFavorite, onPrevious, onPlayPause, onNext)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        VinylMenuButton(tint = ink, onClick = onOpenMenu)
                                        Spacer(Modifier.width(14.dp))
                                        Box(Modifier.weight(1f)) {
                                            SongMetadata(
                                                title = state.title, artist = state.artist,
                                                onColor = Color.White, subColor = ink.copy(alpha = 0.74f),
                                                titleStyle = titleStyle, artistStyle = artistStyle,
                                                marqueeTextEnabled = marqueeTextEnabled,
                                                textAlignCentered = textAlignCentered,
                                                isUltraShortScreen = true, isTinyScreen = false,
                                                onArtistClick = onArtistClick,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ==================== MODERN BOTTOM ACTION ROW ====================
                Box(Modifier.padding(top = 8.dp, bottom = 14.dp)) {
                    VinylModernBottomRow(
                        lyricsOpen = lyricsOpen,
                        hasLyrics = hasLyrics,
                        videoAllowed = videoAllowed,
                        videoEnabled = videoEnabled,
                        onToggleLyrics = toggleLyrics,
                        onOpenDevice = onOpenDevice,
                        onToggleVideo = onModeChanged,
                        onOpenQueue = onOpenQueue,
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun VinylModernBottomRow(
    lyricsOpen: Boolean,
    hasLyrics: Boolean,
    videoAllowed: Boolean,
    videoEnabled: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenDevice: () -> Unit,
    onToggleVideo: (Boolean) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomGlyph(
            icon = BitChordIcons.LyricsQuote,
            contentDescription = stringResource(R.string.lyrics_title),
            onClick = onToggleLyrics,
            highlighted = lyricsOpen && hasLyrics,
        )
        OutputPill(
            onOutput = onOpenDevice,
            videoAllowed = videoAllowed,
            musicVideoEnabled = videoEnabled,
            onToggleMusicVideo = onToggleVideo,
        )
        BottomGlyph(
            icon = BitChordIcons.Queue,
            contentDescription = stringResource(R.string.cd_queue),
            onClick = onOpenQueue,
        )
    }
}

@Composable
private fun VinylTransport(
    state: PlayerUiState,
    horizontal: Boolean,
    onLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    exitProgress: () -> Float = { 0f },
    interactive: Boolean = true,
) {
    // Heart spring bounce on favorite toggle
    val heartBounce = remember { Animatable(1f) }
    var initializedFav by remember { mutableStateOf(false) }
    LaunchedEffect(state.isCurrentSongFavorite) {
        if (initializedFav && state.isCurrentSongFavorite) {
            heartBounce.snapTo(1.28f)
            heartBounce.animateTo(1f, spring(dampingRatio = 0.44f, stiffness = 460f))
        }
        initializedFav = true
    }

    val previousEnabled = rememberCanGoBack(state, rememberPlayhead(state))

    fun Modifier.staggeredExit(index: Int): Modifier = if (horizontal) {
        this
    } else {
        this.graphicsLayer {
            val t = exitProgress().coerceIn(0f, 1f)
            val delay = index * 0.055f
            val local = ((t - delay) / 0.36f).coerceIn(0f, 1f)
            alpha = 1f - local
            translationX = 42.dp.toPx() * local
            val s = 1f - 0.14f * local
            scaleX = s
            scaleY = s
        }
    }

    val buttons: @Composable () -> Unit = {
        VinylVectorPill(
            icon = if (state.isCurrentSongFavorite) BitChordIcons.HeartFilled else BitChordIcons.Heart,
            label = stringResource(
                if (state.isCurrentSongFavorite) R.string.cd_remove_from_favorites else R.string.cd_add_to_favorites,
            ),
            onClick = onLike,
            enabled = interactive,
            highlighted = state.isCurrentSongFavorite,
            iconSize = 21.dp,
            iconScale = { heartBounce.value },
            modifier = Modifier.staggeredExit(0),
        )
        VinylPainterPill(
            painter = painterResource(R.drawable.ic_player_previous),
            label = stringResource(R.string.cd_previous),
            onClick = onPrevious,
            enabled = interactive && previousEnabled,
            iconSize = 24.dp,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            modifier = Modifier.staggeredExit(1),
        )
        VinylPlayPausePill(
            isPlaying = state.isPlaying,
            loading = state.isLoading || state.isBuffering,
            enabled = interactive,
            onClick = onPlayPause,
            modifier = Modifier.staggeredExit(2),
        )
        VinylPainterPill(
            painter = painterResource(R.drawable.ic_player_next),
            label = stringResource(R.string.cd_next),
            onClick = onNext,
            enabled = interactive && state.canSkipNext,
            iconSize = 24.dp,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            modifier = Modifier.staggeredExit(3),
        )
    }
    if (horizontal) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { buttons() }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
    }
}

@Composable
private fun VinylVectorPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    loading: Boolean = false,
    iconSize: Dp = 22.dp,
    iconScale: () -> Float = { 1f },
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (highlighted) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f),
        modifier = modifier
            .size(width = 58.dp, height = 48.dp)
            .mochiPressDeform(scale = 0.90f)
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                PlayerLoadingDots(color = Color.White, dotSize = 4.dp, spaceBetween = 3.dp)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = if (enabled) 1f else 0.32f),
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            scaleX = iconScale()
                            scaleY = iconScale()
                        },
                )
            }
        }
    }
}

@Composable
private fun VinylPlayPausePill(
    isPlaying: Boolean,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.20f),
        modifier = modifier
            .size(width = 58.dp, height = 48.dp)
            .mochiPressDeform(scale = 0.90f)
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                PlayerLoadingDots(color = Color.White, dotSize = 4.dp, spaceBetween = 3.dp)
            } else {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (scaleIn(
                            initialScale = 0.65f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
                        ) + fadeIn(tween(150))) togetherWith (scaleOut(
                            targetScale = 0.72f,
                            animationSpec = tween(110),
                        ) + fadeOut(tween(110)))
                    },
                    label = "vinylPlayPauseGlyph",
                ) { playing ->
                    Icon(
                        painter = painterResource(if (playing) R.drawable.ic_player_pause else R.drawable.ic_player_play),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = if (enabled) 1f else 0.32f),
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VinylPainterPill(
    painter: Painter,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    loading: Boolean = false,
    iconSize: Dp = 26.dp,
    heightScale: Float = 1f,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (highlighted) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f),
        modifier = modifier
            .size(width = 58.dp, height = 48.dp)
            .mochiPressDeform(scale = 0.90f)
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                PlayerLoadingDots(color = Color.White, dotSize = 4.dp, spaceBetween = 3.dp)
            } else {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = if (enabled) 1f else 0.32f),
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            if (heightScale != 1f) scaleY = heightScale
                        },
                )
            }
        }
    }
}
