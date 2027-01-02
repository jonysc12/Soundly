package com.soundly.ui.componentes

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.LyricLane
import com.soundly.player.LyricsUiState
import com.soundly.player.PlaybackViewModel
import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.video.VideoBars
import com.soundly.player.video.VideoBarsDetector
import com.soundly.player.video.YouTubeVideoSession
import com.soundly.ui.componentes.Lyrics_fullscreen.LyricLineItem
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricClock
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationStage
import com.soundly.ui.componentes.lyrics_line.SoundlyContinuousLineStage
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private const val CONTROLS_HIDE_MS = 3_500L
private const val SEEK_STEP_MS = 10_000L
private const val SEEK_CHAIN_MS = 900L
private const val PANE_OPEN_MS = 620
private const val PANE_CLOSE_MS = 480
private const val SHADE_MOVE_MS = 700
private const val IDLE_RECENTER_DELAY_MS = 3_500L
private val CLOSE_DRAG = 48.dp
private val PANE_EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)

// Dimensiones de los controles de Mochy
private val TOP_ROW = 32.dp
private val TOP_BUTTON_SIZE = 30.dp
private val TOP_BUTTON_GAP = 10.dp
private val ART_SIZE = 48.dp
private const val WATERMARK_SCALE = 28f / 48f
private const val WATERMARK_ALPHA = 0.6f

private val PLAY_SIZE = 64.dp
private val SKIP_SIZE = 44.dp
private val TRANSPORT_GAP = 52.dp

private val SEEK_BOTTOM = 14.dp
private val SEEK_TOUCH = 28.dp
private val SEEK_THICKNESS = 5.dp
private val CHEVRON_SIZE = 30.dp

private val VOLUME_LENGTH = 100.dp
private val VOLUME_TOUCH = 40.dp
private val VOLUME_ICON = 18.dp

/** Aire entre la cámara del móvil y lo que se lee o se toca. */
private val CAMERA_GAP = 12.dp

private const val FILL_SETTLE = 0.35f
private const val SAME_FORMAT = 0.03f
private const val LIGHT_SAMPLE_MS = 380L
private const val LOADING_COVER_DELAY_MS = 900L

private val REGULAR_START_PAD = 12.dp
private val REGULAR_END_PAD = 18.dp
private val REGULAR_BOTTOM = 8.dp
private val CONTROLS_LIFT = 54.dp
private const val CONTROLS_DIM = 0.55f

private const val SHADE_WIDTH = 0.62f
private const val SHADE_HEIGHT = 0.5f
private const val SHADE_ALPHA = 0.38f

private val PANE_LIST_TOP = 40.dp
private const val PANE_REST_FRACTION = 0.2f
private val PANE_REST_MIN = 56.dp
private val PANE_RISE = 56.dp

private val HANDLE_WIDTH = 140.dp
private val HANDLE_HEIGHT = 4.dp
private val HANDLE_TOP = 16.dp
private val HANDLE_BOTTOM = 10.dp

@Immutable
internal data class SeekFlash(val forward: Boolean, val seconds: Int, val atMs: Long)

/** Las medidas de la pantalla. El vídeo llega a los bordes; lo demás se aparta de la cámara ([safe]). */
@Stable
internal class VideoFrame(val width: Dp, val height: Dp, safe: VideoSafeArea = VideoSafeArea()) {
    val upright: Boolean = height > width

    // El mismo margen a los dos lados aunque la cámara esté en uno: si no, todo queda descentrado.
    private val sides: Dp = maxOf(safe.left, safe.right).let { if (it > 0.dp) it + CAMERA_GAP else 0.dp }
    val edgeStart: Dp = maxOf(if (upright) 20.dp else 48.dp, sides)
    val edgeEnd: Dp = maxOf(if (upright) 20.dp else 54.dp, sides)
    val topRow: Dp = maxOf(TOP_ROW, safe.top + CAMERA_GAP)
    val seekBottom: Dp = maxOf(SEEK_BOTTOM, safe.bottom + CAMERA_GAP)
    val lyricStart: Dp = maxOf(REGULAR_START_PAD, sides)
    val lyricEnd: Dp = maxOf(REGULAR_END_PAD, sides)
    val lyricBottom: Dp = maxOf(REGULAR_BOTTOM, safe.bottom + CAMERA_GAP)

    val paneEnd: Dp = safe.right
    val paneTop: Dp = safe.top
    val paneWidth: Dp = if (upright) width else (width * 0.42f).coerceIn(280.dp, 440.dp) + paneEnd
    val videoSlide: Dp = if (upright) 0.dp else paneWidth * 0.4f
    val handleTop: Dp = maxOf(HANDLE_TOP, safe.top + CAMERA_GAP)

    /** El icono del altavoz, más ancho que la barra, cae en línea con la carátula. */
    val volumeStart: Dp = (edgeStart - (VOLUME_TOUCH - VOLUME_ICON) / 2).coerceAtLeast(0.dp)
    val volumeZoneEnd: Dp = volumeStart + VOLUME_TOUCH + 8.dp
}

/** Cuánto llena el vídeo la pantalla: entero, o ampliado hasta los bordes. */
@Stable
internal class VideoFraming(private val scope: CoroutineScope) {
    private val zoom = Animatable(0f)
    private var pinched = 0f

    /** El vídeo ya tiene el formato de la pantalla: no hay nada que elegir. */
    var sameFormat by mutableStateOf(false)
        private set
    var filling by mutableStateOf(false)
        private set

    /** Cuánto más grande es el vídeo llenando que entero. */
    private var span = 1f

    val fill: Float get() = if (sameFormat) 1f else zoom.value

    fun measure(videoAspect: Float, bars: VideoBars, viewAspect: Float) {
        if (videoAspect <= 0f || viewAspect <= 0f) return
        val shown = videoAspect * (1f - bars.left - bars.right) / (1f - bars.top - bars.bottom)
        span = maxOf(shown / viewAspect, viewAspect / shown)
        sameFormat = span < 1f + SAME_FORMAT
    }

    fun toggle() = settleAt(!filling)

    fun startPinch() {
        pinched = zoom.value
    }

    fun pinchBy(change: Float) {
        if (sameFormat) return
        pinched = (((1f + (span - 1f) * pinched) * change - 1f) / (span - 1f)).coerceIn(0f, 1f)
        val to = pinched
        scope.launch { zoom.snapTo(to) }
    }

    fun endPinch() = settleAt(if (filling) pinched > 1f - FILL_SETTLE else pinched > FILL_SETTLE)

    private fun settleAt(fill: Boolean) {
        filling = fill
        scope.launch { zoom.animateTo(if (fill) 1f else 0f, spring(dampingRatio = 0.86f, stiffness = 260f)) }
    }
}

@Stable
internal class VideoModeState(private val scope: CoroutineScope) {
    val pane = Animatable(0f)
    var paneMounted by mutableStateOf(false)
        private set
    var paneDragging by mutableStateOf(false)
    var controlsShown by mutableStateOf(false)
    var seekFlash by mutableStateOf<SeekFlash?>(null)
    var lastTouchMs by mutableLongStateOf(0L)
        private set
    var regularRowHeightPx = 0
    private var paneJob: Job? = null

    val paneOpen: Boolean get() = pane.targetValue > 0.5f

    fun touched() {
        lastTouchMs = SystemClock.uptimeMillis()
    }

    fun flashSeek(forward: Boolean) {
        val now = SystemClock.uptimeMillis()
        val last = seekFlash
        val chained = last != null && last.forward == forward && now - last.atMs < SEEK_CHAIN_MS
        seekFlash = SeekFlash(forward, if (chained) last.seconds + 10 else 10, now)
    }

    fun toggleControls() {
        controlsShown = !controlsShown
        touched()
    }

    fun openPane() {
        val wasMounted = paneMounted
        paneMounted = true
        paneJob?.cancel()
        paneJob = scope.launch {
            if (!wasMounted) delay(16)
            pane.animateTo(1f, tween(PANE_OPEN_MS, easing = PANE_EASING))
        }
    }

    fun closePane() {
        paneJob?.cancel()
        paneJob = scope.launch {
            pane.animateTo(0f, tween(PANE_CLOSE_MS, easing = PANE_EASING))
            paneMounted = false
        }
    }

    private var dragValue = 0f

    fun startPaneDrag() {
        paneJob?.cancel()
        paneMounted = true
        paneDragging = true
        dragValue = pane.value
    }

    fun dragPaneBy(delta: Float) {
        dragValue = (dragValue + delta).coerceIn(0f, 1f)
        val to = dragValue
        scope.launch { pane.snapTo(to) }
    }

    fun settlePane(velocity: Float) {
        paneDragging = false
        val open = when {
            velocity > 0.8f -> true
            velocity < -0.8f -> false
            else -> pane.value > 0.4f
        }
        if (open) openPane() else closePane()
    }
}

internal class MusicVolume(private val audio: AudioManager) {
    private val steps = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    var level by mutableFloatStateOf(read())
        private set
    private var dragging by mutableStateOf<Float?>(null)
    private var sentStep = -1

    val shown: Float get() = dragging ?: level
    val isDragging: Boolean get() = dragging != null

    fun read(): Float = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / steps

    fun refresh() {
        level = read()
    }

    fun drag(fraction: Float) {
        dragging = fraction
        val step = (fraction * steps).roundToInt()
        if (step == sentStep) return
        sentStep = step
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
    }

    fun release() {
        dragging = null
        sentStep = -1
        refresh()
    }
}

@Composable
internal fun rememberMusicVolume(listening: Boolean = true): MusicVolume {
    val context = LocalContext.current
    val volume = remember(context) {
        MusicVolume(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
    }
    DisposableEffect(volume, listening) {
        if (!listening) return@DisposableEffect onDispose { }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (stream == AudioManager.STREAM_MUSIC) volume.refresh()
            }
        }
        volume.refresh()
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return volume
}

/**
 * Escenario de vídeo estilo Mochy Music:
 * Reproductor de video independiente con sincronización reactiva, letras al pie con barrido
 * y panel lateral de letras completo con desenfoque acrílico, transiciones fluidas y controles completos.
 */
@Composable
internal fun MusicVideoStage(
    song: Song?,
    lyrics: LyricsUiState,
    positionMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    onClose: () -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
    vocalLevel: Float = 1f,
    isVocalProcessing: Boolean = false,
    vocalModelAvailable: Boolean = false,
    onVocalLevelChange: (Float) -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    HideSystemBars()
    val arrive = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        arrive.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 150f))
    }
    val opened = arrive.value
    val portrait = LocalConfiguration.current.screenHeightDp > LocalConfiguration.current.screenWidthDp
    var standUpright by remember { mutableStateOf(false) }
    val turned = portrait && !standUpright
    val density = LocalDensity.current
    val cutout = WindowInsets.displayCutout
    val camera = with(density) {
        VideoSafeArea(
            left = cutout.getLeft(density, LayoutDirection.Ltr).toDp(),
            top = cutout.getTop(density).toDp(),
            right = cutout.getRight(density, LayoutDirection.Ltr).toDp(),
            bottom = cutout.getBottom(density).toDp(),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .quarterTurn(turned),
    ) {
        VideoStageContent(
            song = song,
            lyrics = lyrics,
            positionMs = positionMs,
            isPlaying = isPlaying,
            durationMs = durationMs,
            vocalLevel = vocalLevel,
            isVocalProcessing = isVocalProcessing,
            vocalModelAvailable = vocalModelAvailable,
            onVocalLevelChange = onVocalLevelChange,
            onClose = onClose,
            onSeek = onSeek,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onToggleRotate = { standUpright = !standUpright },
            showRotate = portrait,
            safe = if (turned) camera.quarterTurned() else camera,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val swing = (if (portrait) -90f else 90f) * (1f - opened)
                    rotationZ = if (turned) 0f else swing
                    val scale = 0.96f + 0.04f * opened
                    scaleX = scale
                    scaleY = scale
                    alpha = if (opened < 0.45f) (opened / 0.45f).coerceIn(0f, 1f) else 1f
                },
        )
    }
}

@Composable
private fun VideoStageContent(
    song: Song?,
    lyrics: LyricsUiState,
    positionMs: Long,
    isPlaying: Boolean,
    durationMs: Long,
    onClose: () -> Unit,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleRotate: () -> Unit,
    showRotate: Boolean,
    safe: VideoSafeArea,
    vocalLevel: Float = 1f,
    isVocalProcessing: Boolean = false,
    vocalModelAvailable: Boolean = false,
    onVocalLevelChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { VideoModeState(scope) }
    val framing = remember(scope) { VideoFraming(scope) }
    val volume = rememberMusicVolume()

    val lines = remember(lyrics) {
        val parsed = prepareModernLyricLines(PlayerUiState(lyrics = lyrics))
        val timed = parsed.count { it.endMs > it.startMs && it.startMs > 0L }
        if (timed >= 2) parsed else emptyList()
    }
    val latestPosition by rememberUpdatedState(positionMs)
    val clock = rememberLyricClock(
        key = song?.id,
        positionMs = positionMs,
        isPlaying = isPlaying && song != null,
    )

    var cover by remember(song?.id) { mutableFloatStateOf(0f) }
    var blurFrame by remember(song?.id) { mutableStateOf<android.graphics.Bitmap?>(null) }

    val dominant = rememberDominantColor(song?.artworkUri)
    val ambient = remember(song?.id) {
        val initial = if (dominant != Color.Transparent) dominant else Color(0xFF1E1E1E)
        VideoAmbientState(initial, scope)
    }

    LaunchedEffect(dominant) {
        if (dominant != Color.Transparent) {
            ambient.updateBase(dominant)
        }
    }

    val glow = remember(song?.id) { VideoGlow() }
    val glowShown by animateFloatAsState(
        targetValue = if (glow.ready) 1f else 0f,
        animationSpec = tween(600, easing = FastOutSlowInEasing),
        label = "videoGlow",
    )

    // Encontrar el vídeo y casarlo puede llevar unos segundos, y puede no haberlo: mientras, la carátula.
    var showCover by remember(song?.id) { mutableStateOf(false) }
    val videoStarted = cover > 0.05f
    LaunchedEffect(song?.id, videoStarted) {
        if (!videoStarted) delay(LOADING_COVER_DELAY_MS)
        showCover = !videoStarted
    }
    val coverShown by animateFloatAsState(
        targetValue = if (showCover) 1f else 0f,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "videoCover",
    )

    val controlsFade by animateFloatAsState(
        targetValue = if (state.controlsShown && !state.paneOpen) 1f else 0f,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "videoControls",
    )
    val controls = remember(controlsFade) { { controlsFade } }

    LaunchedEffect(state.controlsShown, isPlaying, state.lastTouchMs, state.paneOpen) {
        if (state.controlsShown && isPlaying && !state.paneOpen) {
            delay(CONTROLS_HIDE_MS)
            state.controlsShown = false
        }
    }

    BackHandler {
        if (state.paneOpen) state.closePane() else onClose()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.horizontalGradient(
                        0f to ambient.backLeft.value,
                        1f to ambient.backRight.value,
                    )
                )
            },
    ) {
        val frame = remember(maxWidth, maxHeight, safe) { VideoFrame(maxWidth, maxHeight, safe) }
        val density = LocalDensity.current
        val slidePx = with(density) { frame.videoSlide.toPx() }
        val paneWidthPx = with(density) { frame.paneWidth.toPx() }
        val paneShift = paneWidthPx / 2f
        val regularMounted = state.pane.value < 0.999f || state.paneDragging

        val videoAspect by YouTubeVideoSession.videoAspect.collectAsStateWithLifecycle()
        val videoBars by YouTubeVideoSession.videoBars.collectAsStateWithLifecycle()
        val viewAspect = maxWidth / maxHeight
        LaunchedEffect(videoAspect, videoBars, viewAspect) { framing.measure(videoAspect, videoBars, viewAspect) }
        VideoLight(
            frames = { blurFrame },
            songKey = song?.id,
            viewAspect = viewAspect,
            glow = glow,
            ambient = ambient,
            visible = { framing.fill < 1f },
        )

        // Contenedor principal con gestos integrados
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(framing) {
                    // Va por delante de los demás gestos: en cuanto hay dos dedos, ellos no ven nada.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var pinching = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                if (!pinching) {
                                    pinching = true
                                    framing.startPinch()
                                }
                                framing.pinchBy(event.calculateZoom())
                            }
                            if (pinching) event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        if (pinching) framing.endPinch()
                    }
                }
                .pointerInput(state, frame, song?.id) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            val videoWidth = size.width - (paneWidthPx * state.pane.value)
                            if (offset.x < videoWidth) {
                                state.touched()
                                val forward = offset.x > videoWidth / 2f
                                val span = durationMs.coerceAtLeast(0L)
                                val target = (positionMs + if (forward) SEEK_STEP_MS else -SEEK_STEP_MS).coerceIn(0L, span)
                                onSeek(target)
                                state.flashSeek(forward)
                            }
                        },
                        onTap = { offset ->
                            val isHandle = offset.x > size.width - paneWidthPx && offset.y < (frame.handleTop + 54.dp).toPx()
                            if (isHandle) {
                                if (state.paneOpen) state.closePane() else state.openPane()
                            } else {
                                state.toggleControls()
                            }
                        },
                    )
                }
                .pointerInput(state, frame) {
                    val travel = size.height * 0.7f
                    val closePx = CLOSE_DRAG.toPx()
                    val tracker = VelocityTracker()
                    var dragMode = 0 // 0: undecided, 1: volume, 2: pane, 3: collapse
                    var pulled = 0f
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            tracker.resetTracking()
                            pulled = 0f
                            val isLeft = offset.x < frame.volumeZoneEnd.toPx()
                            val isRight = offset.x > size.width - paneWidthPx
                            dragMode = when {
                                isLeft -> 1
                                isRight || state.paneOpen -> {
                                    state.startPaneDrag()
                                    2
                                }
                                else -> 0
                            }
                        },
                        onVerticalDrag = { change, dy ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (dragMode == 0) {
                                dragMode = if (dy > 0f) 3 else 2
                                if (dragMode == 2) state.startPaneDrag()
                            }
                            when (dragMode) {
                                1 -> {
                                    change.consume()
                                    state.touched()
                                    val inset = 12.dp.toPx()
                                    val frac = (1f - (change.position.y - inset) / (size.height - inset * 2f)).coerceIn(0f, 1f)
                                    volume.drag(frac)
                                }
                                2 -> {
                                    change.consume()
                                    state.dragPaneBy(-dy / travel)
                                }
                                3 -> {
                                    change.consume()
                                    pulled += dy
                                    if (pulled > closePx) {
                                        dragMode = -1
                                        onClose()
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            if (dragMode == 1) volume.release()
                            if (dragMode == 2) state.settlePane(-tracker.calculateVelocity().y / travel)
                            dragMode = 0
                        },
                        onDragCancel = {
                            if (dragMode == 1) volume.release()
                            if (dragMode == 2) state.settlePane(0f)
                            dragMode = 0
                        },
                    )
                },
        ) {
            // Capa de video que se desliza suavemente a la izquierda al abrir el panel
            val p = state.pane.value
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = -slidePx * p }
                    .drawWithContent {
                        drawContent()
                        if (p < 0.002f) return@drawWithContent
                        // Oscurecimiento suave del 18% (PaneDim en Mochy)
                        drawRect(Color.Black.copy(alpha = 0.18f * p))
                        // Fundido del borde derecho hacia el color ambiente (PaneFadeShare = 0.55f en Mochy)
                        val fadeEnd = size.width
                        val fadeStart = fadeEnd - paneShift * 2f * 0.55f
                        val edge = ambient.backRight.value
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to edge.copy(alpha = 0f),
                                1f to edge.copy(alpha = p),
                                startX = fadeStart,
                                endX = fadeEnd,
                            ),
                            topLeft = Offset(fadeStart, 0f),
                            size = Size(fadeEnd - fadeStart, size.height),
                        )
                    },
            ) {
                VideoGlowBackdrop(glow = glow, visible = { framing.fill < 1f })

                // La carátula difuminada, hasta que el vídeo y su luz la relevan
                val veil = 1f - if (framing.fill < 1f) minOf(cover, glowShown) else cover
                if (song?.artworkUri != null && veil > 0.01f) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(song.artworkUri)
                            .crossfade(300)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = veil
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val blur = 48.dp.toPx()
                                    renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
                                }
                            },
                    )
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f * veil)))
                }
                if (song?.artworkUri != null && coverShown > 0.01f) {
                    AsyncImage(
                        model = song.artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(BiasAlignment(0f, -0.2f))
                            .size(minOf(frame.width, frame.height) * 0.52f)
                            .graphicsLayer {
                                alpha = coverShown
                                val scale = 0.94f + 0.06f * coverShown
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(20.dp)),
                    )
                }
                if (song != null) {
                    MusicVideoLayer(
                        song = song,
                        lyrics = lyrics,
                        position = { latestPosition },
                        isPlaying = isPlaying,
                        play = true,
                        showLyrics = false,
                        settleMs = 0L,
                        onTap = null,
                        onAvailability = {},
                        onCoverChanged = { cover = it },
                        landscapeTurn = false,
                        captureBlur = true,
                        onBlurFrame = { blurFrame = it },
                        pictureFill = { framing.fill },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Fondo oscuro para resaltar controles al aparecer
            if (controlsFade > 0.002f) {
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        drawRect(Color.Black.copy(alpha = 0.2f * controlsFade))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.45f * controlsFade),
                                0.28f to Color.Transparent,
                                0.62f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.55f * controlsFade),
                            ),
                        )
                    },
                )
            }

            // Línea individual de letra en la parte inferior del video (al estilo Mochy)
            if (regularMounted && lines.isNotEmpty()) {
                VideoRegularLyricLine(
                    lines = lines,
                    clock = clock,
                    frame = frame,
                    state = state,
                    controls = controlsFade,
                    onOpenLyrics = { state.openPane() },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Fondo acrílico y panel lateral de letras exactamente como en Mochy
            if (state.paneMounted) {
                VideoPaneBackdrop(
                    frame = frame,
                    state = state,
                    ambient = ambient,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
                LyricPane(
                    lyrics = lyrics,
                    lines = lines,
                    trackKey = song?.id?.toString() ?: song?.title.orEmpty(),
                    title = song?.title.orEmpty(),
                    durationMs = durationMs,
                    positionMs = positionMs,
                    isPlaying = isPlaying,
                    clock = clock,
                    open = state.pane.value,
                    width = frame.paneWidth,
                    onSeek = onSeek,
                    vocalLevel = vocalLevel,
                    isVocalProcessing = isVocalProcessing,
                    vocalModelAvailable = vocalModelAvailable,
                    onVocalLevelChange = onVocalLevelChange,
                    topInset = frame.paneTop,
                    endInset = frame.paneEnd,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }

            // Tirador / manija para abrir o cerrar el panel lateral
            VideoPaneHandle(frame = frame, state = state)

            // Animación de doble toque para adelantar/retroceder 10s
            VideoSeekFlashOverlay(frame = frame, state = state)

            // Barra superior (Watermark, Título, Artista, Botón de rotación y Cerrar)
            VideoTopBar(
                song = song,
                frame = frame,
                state = state,
                framing = framing,
                controls = controls,
                onClose = onClose,
                onToggleRotate = onToggleRotate,
                showRotate = showRotate,
            )

            // Controles de transporte central (Anterior, Play/Pause grande de 64dp, Siguiente)
            VideoTransport(
                state = state,
                controls = controls,
                isPlaying = isPlaying,
                onPlayPause = onPlayPause,
                onPrevious = onPrevious,
                onNext = onNext,
            )

            // Barra de volumen interactiva a la izquierda
            VideoVolumeBar(volume = volume, frame = frame, controls = controls)

            // Barra de progreso y scrubber inferior con tiempos
            VideoSeekRow(
                frame = frame,
                state = state,
                controls = controls,
                positionMs = positionMs,
                durationMs = durationMs,
                onSeek = onSeek,
            )
        }
    }
}

/**
 * Tirador superior del panel de letras de Mochy
 */
@Composable
private fun BoxScope.VideoPaneHandle(
    frame: VideoFrame,
    state: VideoModeState,
) {
    val density = LocalDensity.current
    val travel = with(density) { (frame.height - frame.handleTop - HANDLE_BOTTOM - HANDLE_HEIGHT).toPx() }
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = ((frame.paneWidth - HANDLE_WIDTH) / 2).coerceAtLeast(0.dp), top = frame.handleTop)
            .offset { IntOffset(0, (travel * (1f - state.pane.value)).roundToInt()) }
            .size(width = HANDLE_WIDTH, height = 32.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (state.paneOpen) state.closePane() else state.openPane() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = HANDLE_WIDTH, height = HANDLE_HEIGHT)
                .graphicsLayer { alpha = 0.15f + 0.45f * state.pane.value }
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * Barra superior del reproductor de video de Mochy
 */
@Composable
private fun BoxScope.VideoTopBar(
    song: Song?,
    frame: VideoFrame,
    state: VideoModeState,
    framing: VideoFraming,
    controls: () -> Float,
    onClose: () -> Unit,
    onToggleRotate: () -> Unit,
    showRotate: Boolean,
) {
    val c = controls()
    if (c < 0.01f) return
    Row(
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .padding(start = frame.edgeStart, end = frame.edgeEnd, top = frame.topRow)
            .graphicsLayer { alpha = c },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Watermark con carátula en miniatura
        if (song?.artworkUri != null) {
            AsyncImage(
                model = song.artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(ART_SIZE)
                    .graphicsLayer {
                        val scale = WATERMARK_SCALE + (1f - WATERMARK_SCALE) * c
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                        alpha = WATERMARK_ALPHA + (1f - WATERMARK_ALPHA) * c
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            )
            Spacer(modifier = Modifier.width(14.dp))
        }

        // Título y artista de la canción
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { translationX = -(1f - c) * 12.dp.toPx() },
        ) {
            Text(
                text = song?.title.orEmpty(),
                color = Color.White,
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song?.artist.orEmpty(),
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Botones de acción circular
        Row(horizontalArrangement = Arrangement.spacedBy(TOP_BUTTON_GAP)) {
            if (showRotate) {
                PressScaleButton(
                    icon = R.drawable.screen_rotation,
                    description = stringResource(R.string.video_mode_rotate),
                    size = TOP_BUTTON_SIZE,
                    onClick = {
                        state.touched()
                        onToggleRotate()
                    },
                )
            }
            if (!framing.sameFormat) {
                PressScaleButton(
                    icon = if (framing.filling) R.drawable.fullscreen_exit else R.drawable.fullscreen,
                    description = stringResource(
                        if (framing.filling) R.string.video_mode_show_whole else R.string.video_mode_fill_screen,
                    ),
                    size = TOP_BUTTON_SIZE,
                    onClick = {
                        state.touched()
                        framing.toggle()
                    },
                )
            }
            PressScaleButton(
                icon = Icons.Rounded.Close,
                description = stringResource(R.string.cd_close),
                size = TOP_BUTTON_SIZE,
                onClick = {
                    state.touched()
                    onClose()
                },
            )
        }
    }
}

/**
 * Botón circular con animación de presión al estilo Mochy
 */
@Composable
private fun PressScaleButton(
    icon: Any,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White.copy(alpha = 0.22f),
    iconTint: Color = Color.White,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 720f),
        label = "pressScale",
    )
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            when (icon) {
                is Int -> Image(
                    painter = painterResource(icon),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(iconTint),
                    modifier = Modifier.size(size * 0.55f),
                )
                is androidx.compose.ui.graphics.vector.ImageVector -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(size * 0.55f),
                )
            }
        }
    }
}

/**
 * Controles de transporte central (Previous, Play/Pause grande de 64dp, Next)
 */
@Composable
private fun BoxScope.VideoTransport(
    state: VideoModeState,
    controls: () -> Float,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val c = controls()
    if (c < 0.01f) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(TRANSPORT_GAP),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .align(Alignment.Center)
            .graphicsLayer {
                alpha = c
                val scale = 0.92f + 0.08f * c
                scaleX = scale
                scaleY = scale
            },
    ) {
        // Botón Anterior
        PressScaleButton(
            icon = R.drawable.ic_player_previous,
            description = stringResource(R.string.cd_previous),
            size = SKIP_SIZE,
            containerColor = Color.Transparent,
            onClick = {
                state.touched()
                onPrevious()
            },
        )

        // Botón Play / Pause grande con círculo de fondo
        PressScaleButton(
            icon = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
            description = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
            size = PLAY_SIZE,
            containerColor = Color.Black.copy(alpha = 0.38f),
            onClick = {
                state.touched()
                onPlayPause()
            },
        )

        // Botón Siguiente
        PressScaleButton(
            icon = R.drawable.ic_player_next,
            description = stringResource(R.string.cd_next),
            size = SKIP_SIZE,
            containerColor = Color.Transparent,
            onClick = {
                state.touched()
                onNext()
            },
        )
    }
}

/**
 * Barra de volumen interactiva a la izquierda
 */
@Composable
private fun BoxScope.VideoVolumeBar(
    volume: MusicVolume,
    frame: VideoFrame,
    controls: () -> Float,
) {
    val c = controls()
    if (c < 0.01f && !volume.isDragging) return
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(start = frame.volumeStart)
            .width(VOLUME_TOUCH)
            .graphicsLayer { alpha = if (volume.isDragging) 1f else c },
    ) {
        // Del alto del icono: la barra, y no el conjunto, es lo que queda centrado.
        Spacer(Modifier.height(VOLUME_ICON))
        Spacer(
            Modifier
                .size(VOLUME_TOUCH, VOLUME_LENGTH + 20.dp)
                .drawBehind {
                    val thickness = (if (volume.isDragging) 7.dp else 4.dp).toPx()
                    val length = VOLUME_LENGTH.toPx()
                    val left = (size.width - thickness) / 2f
                    val top = (size.height - length) / 2f
                    val radius = CornerRadius(thickness / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(left, top), Size(thickness, length), radius)
                    val filled = length * volume.shown.coerceIn(0f, 1f)
                    drawRoundRect(Color.White, Offset(left, top + length - filled), Size(thickness, filled), radius)
                },
        )
        Image(
            painter = painterResource(R.drawable.ic_video_volume),
            contentDescription = stringResource(R.string.video_mode_volume),
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(VOLUME_ICON),
        )
    }
}

/**
 * Barra de progreso y scrubber inferior
 */
@Composable
private fun BoxScope.VideoSeekRow(
    frame: VideoFrame,
    state: VideoModeState,
    controls: () -> Float,
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
) {
    val c = controls()
    if (c < 0.01f) return
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fill = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val currentPosition = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs

    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(start = frame.edgeStart, end = frame.edgeEnd, bottom = frame.seekBottom)
            .graphicsLayer { alpha = c },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PressScaleButton(
                icon = R.drawable.expand_less,
                description = stringResource(R.string.video_mode_open_lyrics),
                size = CHEVRON_SIZE,
                containerColor = Color.White.copy(alpha = 0.22f),
                onClick = {
                    state.touched()
                    state.openPane()
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        val elapsedSec = (currentPosition.coerceAtLeast(0L)) / 1000L
        val totalSec = (durationMs.coerceAtLeast(0L)) / 1000L
        Row(modifier = Modifier.fillMaxWidth()) {
            PlaybackTimeText(
                time = makeTimeString(elapsedSec * 1000L),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = Modifier.weight(1f))
            ui.feice.mochi.effect.content.MochiCounterText(
                value = totalSec,
                format = { makeTimeString(it * 1000L) },
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SEEK_TOUCH)
                .pointerInput(durationMs) {
                    fun fraction(x: Float): Float = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    detectHorizontalDragGestures(
                        onDragStart = {
                            state.touched()
                            dragFraction = fraction(it.x)
                        },
                        onDragEnd = {
                            dragFraction?.let { onSeek((it * durationMs).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    ) { change, _ ->
                        change.consume()
                        state.touched()
                        dragFraction = fraction(change.position.x)
                    }
                }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        state.touched()
                        val target = ((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * durationMs).toLong()
                        onSeek(target)
                    }
                }
                .drawBehind {
                    val thickness = (if (dragFraction != null) 7.dp else SEEK_THICKNESS).toPx()
                    val top = (size.height - thickness) / 2f
                    val radius = CornerRadius(thickness / 2f)
                    drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(0f, top), Size(size.width, thickness), radius)
                    val played = dragFraction ?: fill
                    drawRoundRect(Color.White, Offset(0f, top), Size(size.width * played, thickness), radius)
                },
        )
    }
}

/**
 * Animación de doble toque para adelantar/retroceder 10s al estilo Mochy
 */
@Composable
private fun BoxScope.VideoSeekFlashOverlay(
    frame: VideoFrame,
    state: VideoModeState,
) {
    val flash = state.seekFlash
    val glow = remember { Animatable(0f) }
    LaunchedEffect(flash) {
        if (flash == null) return@LaunchedEffect
        glow.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
        delay(420)
        glow.animateTo(0f, tween(360, easing = FastOutSlowInEasing))
        if (state.seekFlash === flash) state.seekFlash = null
    }
    val current = flash ?: return
    val paneWidth = with(LocalDensity.current) { frame.paneWidth.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(if (current.forward) Alignment.CenterEnd else Alignment.CenterStart)
            .fillMaxHeight()
            .width(frame.width * 0.32f)
            .graphicsLayer {
                alpha = glow.value
                if (current.forward) translationX = -paneWidth * state.pane.value
            }
            .drawBehind {
                val radius = size.height * 0.95f
                val x = if (current.forward) size.width + radius * 0.35f else -radius * 0.35f
                drawCircle(Color.White.copy(alpha = 0.14f), radius = radius, center = Offset(x, size.height / 2f))
            },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.fast_forward),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer { if (!current.forward) scaleX = -1f },
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${current.seconds} s",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Línea única de letra cantada al pie del video con barrido palabra/sílaba, glow, elevación,
 * alineación por vocal lane y puntos de silencios instrumentales interactivos.
 */
@Composable
private fun VideoRegularLyricLine(
    lines: List<StructuredLyricLine>,
    clock: androidx.compose.runtime.MutableLongState,
    frame: VideoFrame,
    state: VideoModeState,
    controls: Float,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val slot by remember(lines, clock) {
        derivedStateOf { resolveLyricTickerSlot(lines, clock.longValue) }
    }
    if (slot.kind == LyricTickerSlot.NONE) return

    val activeLane = if (slot.kind == LyricTickerSlot.LINE) {
        lines.getOrNull(slot.index)?.lane ?: LyricLane.LEFT
    } else {
        lines.getOrNull(slot.index + 1)?.lane ?: LyricLane.CENTER
    }

    val align = when (activeLane) {
        LyricLane.RIGHT -> Alignment.BottomEnd
        LyricLane.CENTER, LyricLane.DUET -> Alignment.BottomCenter
        else -> Alignment.BottomStart
    }

    val shadeSide by animateFloatAsState(
        targetValue = when (align) {
            Alignment.BottomEnd -> 1f
            Alignment.BottomCenter -> 0.5f
            else -> 0f
        },
        animationSpec = tween(SHADE_MOVE_MS, easing = FastOutSlowInEasing),
        label = "videoLyricShadeSide",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val strength = (1f - state.pane.value.coerceIn(0f, 1f) * 1.6f).coerceIn(0f, 1f)
                if (strength < 0.01f) return@drawBehind
                val radius = size.width * SHADE_WIDTH
                val center = Offset(size.width * shadeSide, size.height)
                scale(scaleX = 1f, scaleY = (size.height * SHADE_HEIGHT / radius).coerceAtLeast(0.05f), pivot = center) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color.Black.copy(alpha = SHADE_ALPHA * strength),
                            0.45f to Color.Black.copy(alpha = SHADE_ALPHA * 0.55f * strength),
                            1f to Color.Transparent,
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            },
    ) {
        VideoStyledLyricTicker(
            slot = slot,
            lines = lines,
            clock = clock,
            textStyle = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp,
            ),
            dotsAlignment = { align },
            maxLines = 3,
            glowRoom = 8.dp,
            modifier = Modifier
                .align(align)
                .fillMaxWidth(if (align == Alignment.BottomCenter) 0.72f else 0.60f)
                .padding(
                    start = if (align == Alignment.BottomEnd) 24.dp else frame.lyricStart,
                    end = if (align == Alignment.BottomStart) 24.dp else frame.lyricEnd,
                    bottom = frame.lyricBottom,
                )
                .graphicsLayer {
                    translationY = -CONTROLS_LIFT.toPx() * controls * (1f - state.pane.value)
                    val resting = 1f - (1f - CONTROLS_DIM) * controls
                    alpha = resting * (1f - state.pane.value.coerceIn(0f, 1f))
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenLyrics,
                ),
        )
    }
}

/**
 * Panel lateral de letras con el motor clásico de Soundly (LyricLineItem), auto-scroll,
 * barrido de sílabas y salto al pulsar cualquier verso.
 */
@Composable
private fun LyricPane(
    lyrics: LyricsUiState,
    lines: List<StructuredLyricLine>,
    trackKey: String,
    title: String,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    clock: androidx.compose.runtime.MutableLongState,
    open: Float,
    width: Dp,
    onSeek: (Long) -> Unit,
    vocalLevel: Float = 1f,
    isVocalProcessing: Boolean = false,
    vocalModelAvailable: Boolean = false,
    onVocalLevelChange: (Float) -> Unit = {},
    topInset: Dp = 0.dp,
    endInset: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val lyricsVm = if (LocalInspectionMode.current) null else hiltViewModel<LyricsViewModel>()
    val lyricsStyle = lyricsVm?.lyricsStyle?.collectAsStateWithLifecycle()?.value ?: LyricsStyle.STANDARD
    val playbackVm = if (LocalInspectionMode.current) null else hiltViewModel<PlaybackViewModel>()
    val translationUi = rememberLyricsTranslation(
        trackId = trackKey.ifBlank { title }.ifBlank { "unknown" },
        lines = lines,
    )
    val useContinuousLine = remember(lyricsStyle, lyrics, lines) {
        lyricsStyle == LyricsStyle.MOCHI_WRITING && SoundlyLineScriptAdapter.canRender(lyrics, lines)
    }
    val useConstellations = remember(lyricsStyle, lyrics, lines) {
        lyricsStyle == LyricsStyle.CONSTELLATION && SoundlyConstellationAdapter.canRender(lyrics, lines)
    }
    val listState = rememberLazyListState()
    val isUserScrolling by listState.interactionSource.collectIsDraggedAsState()
    var followPlayback by remember { mutableStateOf(true) }
    val index by remember(lines, clock) {
        derivedStateOf { resolveActiveLine(lines, clock.longValue) }
    }

    LaunchedEffect(isUserScrolling) {
        if (isUserScrolling) followPlayback = false
    }
    LaunchedEffect(isUserScrolling, followPlayback) {
        if (!followPlayback && !isUserScrolling) {
            delay(IDLE_RECENTER_DELAY_MS)
            followPlayback = true
        }
    }

    val density = LocalDensity.current
    LaunchedEffect(index, followPlayback, lines) {
        if (followPlayback && index in lines.indices) {
            val targetOffset = with(density) { -(PANE_REST_MIN.toPx().toInt()) }
            listState.animateScrollToItem(index, targetOffset)
        }
    }

    Box(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            .graphicsLayer {
                val slide = with(density) { width.toPx() } * (1f - open)
                translationX = slide
            }
            .padding(top = topInset, end = endInset),
    ) {
        if (useContinuousLine) {
            SoundlyContinuousLineStage(
                lyrics = lyrics,
                lines = lines,
                translatedLines = if (translationUi.translationEnabled && translationUi.showingTranslation) {
                    translationUi.subLines
                } else null,
                allowTranslations = translationUi.translationEnabled,
                trackKey = trackKey,
                title = title,
                durationMs = durationMs,
                positionMs = positionMs,
                isPlaying = isPlaying,
                inkColor = Color.White,
                accentColor = Color(0xFFBBD7FF),
                positionNow = playbackVm?.let { vm -> { vm.positionNowMs() } },
                active = open > 0.01f,
                compact = true,
                onSeek = onSeek,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.12f to Color.Black,
                                0.88f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        } else if (useConstellations) {
            SoundlyConstellationStage(
                lyrics = lyrics,
                lines = lines,
                translatedLines = if (translationUi.translationEnabled && translationUi.showingTranslation) {
                    translationUi.subLines
                } else null,
                allowTranslations = translationUi.translationEnabled,
                trackKey = trackKey,
                title = title,
                durationMs = durationMs,
                positionMs = positionMs,
                isPlaying = isPlaying,
                inkColor = Color.White,
                accentColor = Color(0xFFBBD7FF),
                positionNow = playbackVm?.let { vm -> { vm.positionNowMs() } },
                active = open > 0.01f,
                compact = true,
                onSeek = onSeek,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.12f to Color.Black,
                                0.88f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        } else if (lines.isEmpty()) {
            Text(
                text = stringResource(R.string.video_mode_no_lyrics),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 24.dp,
                    end = 20.dp,
                    top = PANE_LIST_TOP,
                    bottom = 44.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.12f to Color.Black,
                                0.88f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                itemsIndexed(lines, key = { i, line -> i to line.startMs }) { i, line ->
                    val distanceFromActive = if (index >= 0) abs(i - index) else Int.MAX_VALUE
                    val delayVal = (distanceFromActive.coerceAtMost(6)) * 0.06f
                    val t = ((open - delayVal) / (1f - delayVal)).coerceIn(0f, 1f)
                    val eased = t * t * (3f - 2f * t)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationY = (1f - eased) * 44.dp.toPx()
                                alpha = eased
                            },
                    ) {
                        val showTranslationForLine =
                            translationUi.translationEnabled &&
                                translationUi.showingTranslation &&
                                (!translationUi.translateCurrentLineOnly || i == index)
                        val subLine = if (showTranslationForLine) translationUi.subLines?.getOrNull(i) else null
                        LyricLineItem(
                            line = line,
                            subLine = subLine,
                            position = { clock.longValue },
                            clock = clock,
                            distanceFromActive = distanceFromActive,
                            onColor = Color.White,
                            room = 0.82f,
                            isUserScrolling = isUserScrolling,
                            allowTranslation = translationUi.translationEnabled,
                            sharedTransitionScope = null,
                            animatedVisibilityScope = null,
                            onLineClick = { onSeek(line.startMs) },
                        )
                    }
                }
            }
        }

        val showTranslationButton =
            translationUi.translationEnabled &&
                lines.isNotEmpty() &&
                !SoundlyLineScriptAdapter.isInstrumental(lyrics)
        if ((showTranslationButton || vocalModelAvailable) && open > 0.65f) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (showTranslationButton) {
                    TranslationToggleButton(
                        state = translationUi.translationState,
                        showingTranslation = translationUi.showingTranslation,
                        enabled = true,
                        onClick = translationUi.toggleTranslation,
                        tint = Color.White,
                    )
                }
                if (vocalModelAvailable) {
                    VocalControlButton(
                        vocalLevel = vocalLevel,
                        onVocalLevelChange = onVocalLevelChange,
                        isProcessing = isVocalProcessing,
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * Fondo del panel lateral de letras exactamente como en Mochy:
 * Un fundido horizontal acrílico de 0 a 34% (PaneBlurRamp) hacia el color ambiente (tint),
 * con viñeta vertical sutil. Cero recuadros grises, cero pixelación.
 */
@Composable
private fun BoxScope.VideoPaneBackdrop(
    frame: VideoFrame,
    state: VideoModeState,
    ambient: VideoAmbientState,
    modifier: Modifier = Modifier,
) {
    val open = state.pane.value
    if (open < 0.005f) return
    val shown = (open * 1.4f).coerceIn(0f, 1f)
    val color = ambient.pane.value

    Box(
        modifier = modifier
            .width(frame.paneWidth)
            .fillMaxHeight()
            .graphicsLayer { alpha = shown },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    // Gradiente horizontal idéntico al PaneBlurRamp (0.34f) de Mochy sin viñeta vertical
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to color.copy(alpha = 0f),
                            0.34f to color.copy(alpha = 0.88f),
                            1f to color.copy(alpha = 0.94f),
                        ),
                    )
                },
        )
    }
}

/**
 * Estado ambiental reactivo de los bordes del video y del panel de letras (Mochy VideoAmbientState).
 */
internal class VideoAmbientState(
    initialColor: Color,
    private val scope: CoroutineScope,
) {
    val backLeft = androidx.compose.animation.Animatable(tone(initialColor, 0.16f))
    val backRight = androidx.compose.animation.Animatable(tone(initialColor, 0.16f))
    private val paneTone = androidx.compose.animation.Animatable(tone(initialColor, 0.24f))
    val pane: androidx.compose.runtime.State<Color> = paneTone.asState()

    private var seenLeft: Color? = null
    private var seenRight: Color? = null

    fun updateBase(dominant: Color) {
        if (seenLeft == null) {
            val spec = tween<Color>(1400, easing = FastOutSlowInEasing)
            scope.launch { backLeft.animateTo(tone(dominant, 0.16f), spec) }
            scope.launch { backRight.animateTo(tone(dominant, 0.16f), spec) }
            scope.launch { paneTone.animateTo(tone(dominant, 0.24f), spec) }
        }
    }

    fun updateColors(left: Color, right: Color) {
        val lastL = seenLeft
        val lastR = seenRight
        if (lastL != null && lastR != null &&
            distance(lastL, left) < 0.04f &&
            distance(lastR, right) < 0.04f
        ) {
            return
        }
        seenLeft = left
        seenRight = right
        val spec = tween<Color>(1400, easing = FastOutSlowInEasing)
        scope.launch { backLeft.animateTo(tone(left, 0.16f), spec) }
        scope.launch { backRight.animateTo(tone(right, 0.16f), spec) }
        scope.launch { paneTone.animateTo(tone(right, 0.24f), spec) }
    }

    private fun distance(a: Color, b: Color): Float =
        maxOf(kotlin.math.abs(a.red - b.red), kotlin.math.abs(a.green - b.green), kotlin.math.abs(a.blue - b.blue))
}

/**
 * De cada muestra del vídeo saca sus franjas negras, la luz de alrededor y el
 * color de sus bordes. Las cuentas van fuera del hilo de la pantalla.
 */
@Composable
private fun VideoLight(
    frames: () -> android.graphics.Bitmap?,
    songKey: Any?,
    viewAspect: Float,
    glow: VideoGlow,
    ambient: VideoAmbientState,
    visible: () -> Boolean,
) {
    val currentFrames by rememberUpdatedState(frames)
    val currentVisible by rememberUpdatedState(visible)
    LaunchedEffect(songKey, viewAspect, glow, ambient) {
        val detector = VideoBarsDetector()
        var videoId: String? = null
        var fade: Job? = null
        snapshotFlow { currentFrames() }.filterNotNull().conflate().collect { bitmap ->
            val id = YouTubeVideoSession.currentVideoId ?: return@collect
            val aspect = YouTubeVideoSession.videoAspect.value
            if (aspect <= 0f) return@collect
            if (id != videoId) {
                videoId = id
                detector.reset()
            }
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            var bars = VideoBars.None
            val light = withContext(Dispatchers.Default) {
                bars = detector.onSample(pixels, width, height)
                glowPixels(pixels, width, height, bars, aspect, viewAspect)
            }
            YouTubeVideoSession.reportBars(id, bars)
            ambient.updateColors(
                left = edgeColor(pixels, width, height, bars, right = false),
                right = edgeColor(pixels, width, height, bars, right = true),
            )
            fade?.cancel()
            fade = launch { glow.show(light, animate = currentVisible()) }
            delay(LIGHT_SAMPLE_MS)
        }
    }
}

/** El color medio de uno de los lados de la imagen, sin contar sus franjas negras. */
private fun edgeColor(pixels: IntArray, width: Int, height: Int, bars: VideoBars, right: Boolean): Color {
    val first = (width * bars.left).roundToInt()
    val last = (width * (1f - bars.right)).roundToInt()
    val band = (width * 0.12f).toInt().coerceIn(1, width)
    val columns = if (right) (last - band) until last else first until first + band
    val rows = (height * bars.top).roundToInt() until (height * (1f - bars.bottom)).roundToInt()
    var red = 0
    var green = 0
    var blue = 0
    for (y in rows) {
        for (x in columns) {
            val pixel = pixels[y * width + x]
            red += (pixel ushr 16) and 0xFF
            green += (pixel ushr 8) and 0xFF
            blue += pixel and 0xFF
        }
    }
    val count = (rows.count() * columns.count()).coerceAtLeast(1)
    return Color(red / count, green / count, blue / count)
}

private fun tone(color: Color, maxLightness: Float): Color {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(
        android.graphics.Color.rgb(
            (color.red * 255).toInt().coerceIn(0, 255),
            (color.green * 255).toInt().coerceIn(0, 255),
            (color.blue * 255).toInt().coerceIn(0, 255),
        ),
        hsl,
    )
    hsl[1] = (hsl[1] * 0.8f).coerceIn(0f, 1f)
    hsl[2] = hsl[2].coerceIn(0.06f, maxLightness)
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun makeTimeString(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

/**
 * Oculta las barras del sistema para pantalla completa inmersiva y restaura
 * limpiamente el modo Edge-to-Edge al salir.
 */
@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val activity = view.context.findActivity()
        val window = activity?.window ?: return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        val previousBars = controller.systemBarsBehavior
        val prevLightStatus = controller.isAppearanceLightStatusBars
        val prevLightNav = controller.isAppearanceLightNavigationBars

        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.isAppearanceLightStatusBars = prevLightStatus
            controller.isAppearanceLightNavigationBars = prevLightNav
            val compAct = activity as? androidx.activity.ComponentActivity
            compAct?.enableEdgeToEdge()
            androidx.core.view.ViewCompat.requestApplyInsets(view)
        }
    }
}

/**
 * Gira la pantalla un cuarto de vuelta si el teléfono se sostiene en vertical
 */
private fun Modifier.quarterTurn(enabled: Boolean): Modifier = layout { measurable, constraints ->
    if (!enabled || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val placeable = measurable.measure(Constraints.fixed(h, w))
        layout(w, h) {
            placeable.placeWithLayer((w - h) / 2, (h - w) / 2) {
                rotationZ = 90f
                clip = false
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
