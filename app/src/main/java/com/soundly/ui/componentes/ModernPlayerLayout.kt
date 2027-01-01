@file:OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.soundly.ui.componentes

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.Person
import com.soundly.R
import com.soundly.player.LyricsRequestEffect
import ui.feice.mochi.basic.mochiSheetBackdrop
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable as ComposeAnimatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.soundly.ui.theme.rememberSoundlyBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as lerpRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.player.PlaybackViewModel
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.edit.SongEditSheet
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaMenuPresentation
import com.soundly.feature.library.components.SongOverflowMenu
import com.soundly.data.repository.ProgressBarType
import com.soundly.data.repository.AnimationSpeed
import com.soundly.ui.componentes.ai.DirectorPresentation
import com.soundly.ui.componentes.ai.LocalOpenSoundlyChat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.min

// ============================ BitChord constants ============================
// Geometry and motion constants transplanted verbatim from
// .bitchord-ref/sharedUi/src/jvmSharedMain/com/music/bitchord/ui/player.

private val THUMB_SIZE = 54.dp
private val HEADER_HEIGHT = 60.dp
private val ART_TITLE_GAP = 20.dp

/** How long the artwork takes to travel to the queue's header. */
private const val QUEUE_TRAVEL_MS = 420

/** How far a drag must go, as a share of travel, to carry the queue open. */
private const val QUEUE_CARRY_FRACTION = 0.3f

/** Flick velocity, px/s, that decides the queue on its own. */
private const val QUEUE_FLICK_VELOCITY = 450f

/** The handle strip above the artwork, which always hands drags to the sheet. */
private val DISMISS_STRIP_HEIGHT = 32.dp

/** The breathing room above the sleeve, needed once to apply, once to measure. */
private val ART_BOX_TOP_PAD = 8.dp

/**
 * Share of the motion-artwork banner's height given over to its dissolve.
 *
 * Generous on purpose: the banner has no card edge to stop at, so anything
 * short enough to still be reading as artwork where it ends reads as a picture
 * that was cut off rather than one that ran out.
 */
private const val HERO_FADE_FRACTION = 0.42f

/**
 * The spread [PortraitPlayerBody] settled on the last time it was laid out.
 *
 * It follows from the window, so it is very nearly the same answer on every
 * open — and the player is torn down with its sheet, so without this the first
 * frame of each open would show the unspread gaps and then step to the real
 * ones. Only a head start: the frame after re-derives it either way.
 */
private data class PortraitLayoutCache(
    val widthDp: Int = 0,
    val heightDp: Int = 0,
    val hasLyricStrip: Boolean = false,
    val controlSpreadPx: Int = 0,
    val heroHeight: Dp = 0.dp,
)

/** El hueco de la carátula y los créditos, y la holgura de controles con la que se midió. */
private data class PortraitSlot(
    val widthPx: Int,
    val heightPx: Int,
    val spreadPx: Int,
    val measured: Boolean,
)

/** Lo que medirá el hueco, para que el primer fotograma ya salga en su sitio. */
private fun estimatedPortraitSlot(
    density: Density,
    windowWidth: Dp,
    windowHeight: Dp,
    systemBars: Dp,
    hasLyricStrip: Boolean,
    spreadPx: Int,
): PortraitSlot = with(density) {
    val deck = (if (hasLyricStrip) STRIP_LINE_HEIGHT else 0.dp) + PORTRAIT_DECK_HEIGHT
    val width = dpMin((windowWidth - PLAYER_GUTTER * 2).coerceAtLeast(0.dp), PLAYER_MAX_WIDTH)
    val height = windowHeight - systemBars - DISMISS_STRIP_HEIGHT - deck - ART_BOX_TOP_PAD - 18.dp
    PortraitSlot(
        widthPx = width.roundToPx(),
        heightPx = (height.roundToPx() - spreadPx).coerceAtLeast(0),
        spreadPx = spreadPx,
        measured = false,
    )
}

/** Alto de los controles de abajo sin la tira de letra ni la holgura. */
private val PORTRAIT_DECK_HEIGHT = 298.dp

/** Lo que esperan los paneles a prepararse desde que el reproductor terminó de abrirse. */
internal const val PANEL_PREPARE_DELAY_MS = 500L

private var realPortraitCache = PortraitLayoutCache()
private var lastHeroSettled = false

/** The player's side margin. Scrollable panels reach back across it. */
internal val PLAYER_GUTTER = 30.dp

/** The widest the player's content ever gets; past this it centres itself. */
internal val PLAYER_MAX_WIDTH = 560.dp

/** From which width the player counts as tablet-sized. */
private val TABLET_PLAYER_MIN_WIDTH = 700.dp

/** From which width a landscape window splits into two columns. */
private val LANDSCAPE_PLAYER_MIN_WIDTH = 560.dp

/** The artwork's own shrunk pose in the landscape layout. */
private const val ARTWORK_PAUSE_SHRINK_SCALE = 0.88f
private const val ARTWORK_DRAG_SHRINK_SCALE = 0.94f
private val ArtworkScaleEasing = androidx.compose.animation.core.CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)
private const val ARTWORK_SCALE_DURATION_MS = 500

/** How far a tall screen pushes the transport from the blocks either side of it. */
private val CONTROL_GAP_SPREAD_MAX = 24.dp

/** How long the player stands under the lyrics untouched before standing down. */
private const val LYRICS_CONTROLS_IDLE_MS = 5_000L

/** Seek settle tolerances, from BitChord verbatim. */
private const val SEEK_SETTLE_TOLERANCE_MS = 1_500L
private const val SEEK_SETTLE_TIMEOUT_MS = 4_000L

/** Sweep threshold and damping of the skip-by-drag gesture. */
private const val SWIPE_DAMPING = 0.35f

// ============================ Volume & scrub state ==========================

/**
 * The volume bar's state: the system output level, tweened to whatever the
 * system reports, and followed exactly under a finger.
 */
internal class PlayerVolume(
    initialLevel: Float,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val setSystemLevel: (Float) -> Unit,
) {
    /** Animatable: a hardware volume step is a jump, not a glide. */
    val level = ComposeAnimatable(initialLevel)
    var dragging by mutableStateOf(false)
        private set

    fun drag(to: Float) {
        dragging = true
        scope.launch { level.snapTo(to) }
        setSystemLevel(to)
    }

    fun release() {
        dragging = false
    }
}

@Composable
internal fun rememberPlayerVolume(): PlayerVolume {
    val system = rememberSystemVolume()
    val scope = rememberCoroutineScope()
    val volume = remember(system) { PlayerVolume(system.level, scope, system::set) }
    val systemLevel = remember { derivedStateOf { system.level } }
    LaunchedEffect(systemLevel.value) {
        if (!volume.dragging) {
            volume.level.animateTo(systemLevel.value, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }
    return volume
}

/**
 * The seek bar's own state: a drag in progress, and where the handle was
 * dropped until the player's position catches up with it.
 */
internal class PlayerScrub {
    var scrubbing by mutableStateOf(false)
        private set
    var value by mutableFloatStateOf(0f)
        private set
    internal var pendingSeek by mutableStateOf<Float?>(null)

    /** Where the handle is drawn. */
    fun shown(positionMs: Long, durationMs: Long): Float {
        val fraction = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
        return when {
            scrubbing -> value
            pendingSeek != null -> pendingSeek!!
            else -> fraction.coerceIn(0f, 1f)
        }
    }

    fun drag(to: Float) {
        scrubbing = true
        value = to
    }

    fun release(seekTo: (Float) -> Unit) {
        pendingSeek = value
        seekTo(value)
        scrubbing = false
    }
}

@Composable
internal fun rememberPlayerScrub(trackId: Long?, position: () -> Long, durationMs: Long): PlayerScrub {
    val scrub = remember { PlayerScrub() }
    val latestPosition by rememberUpdatedState(position)

    LaunchedEffect(trackId) { scrub.pendingSeek = null }
    // Released when the player's own position agrees with where the handle was
    // dropped — and a few seconds later whether it agrees or not.
    LaunchedEffect(scrub.pendingSeek, durationMs) {
        val target = scrub.pendingSeek ?: return@LaunchedEffect
        if (durationMs <= 0) return@LaunchedEffect
        snapshotFlow { latestPosition() }
            .first { abs(it - (target * durationMs).toLong()) < SEEK_SETTLE_TOLERANCE_MS }
        scrub.pendingSeek = null
    }
    LaunchedEffect(scrub.pendingSeek) {
        if (scrub.pendingSeek == null) return@LaunchedEffect
        delay(SEEK_SETTLE_TIMEOUT_MS)
        scrub.pendingSeek = null
    }
    return scrub
}

// ============================ SlidingPlayerDeck =============================

/**
 * One lower-deck component, with one animation value owning both its pixels
 * and the space it occupies — BitChord's SlidingPlayerDeck, verbatim.
 */
@Composable
private fun SlidingPlayerDeck(
    visible: Boolean,
    reveal: ComposeAnimatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
    fadeIn: () -> Boolean = { false },
    content: @Composable () -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    val alpha = remember { ComposeAnimatable(1f) }

    LaunchedEffect(visible) {
        if (visible) {
            if (fadeIn() && reveal.value < 1f) {
                alpha.snapTo(0f)
                reveal.snapTo(1f)
                mounted = true
                alpha.animateTo(1f, tween(PLAYER_DECK_FADE_IN_MS, easing = LinearEasing))
            } else {
                alpha.snapTo(1f)
                mounted = true
                reveal.animateTo(1f, tween(CONTROL_DECK_MS, easing = FastOutSlowInEasing))
            }
        } else {
            reveal.animateTo(0f, tween(CONTROL_DECK_MS, easing = FastOutSlowInEasing))
            mounted = false
        }
    }

    if (mounted) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    this.alpha = alpha.value
                    // Evita un buffer intermedio: un Layer Offscreen aislaría los blends
                    // aditivos y ColorDodge de los glifos respecto al fondo de color.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    val animatedHeight = (placeable.height * reveal.value)
                        .roundToInt()
                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                    layout(placeable.width, animatedHeight) {
                        placeable.placeRelative(0, 0)
                    }
                },
        ) {
            content()
        }
    }
}

private const val CONTROL_DECK_MS = 420
private const val PLAYER_DECK_FADE_IN_MS = 700

// ============================ dragQueueIn ===================================

/**
 * The upward half of the sleeve's vertical gesture: dragged up, the artwork
 * block pulls the queue in behind it, following the finger the whole way and
 * settling to whichever end it was nearer on release. Downward is left for
 * the host sheet's collapse-and-dismiss, wherever it is implemented.
 */
private suspend fun AwaitPointerEventScope.dragQueueIn(
    down: PointerInputChange,
    travel: Float,
    slide: androidx.compose.runtime.MutableFloatState,
    onHold: (Boolean) -> Unit,
    onSettle: (Boolean) -> Unit,
) {
    if (travel < 1f) return

    var pulled = 0f
    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
        if (overSlop < 0f) {
            pulled = -overSlop
            change.consume()
        }
    }
    if (drag == null || pulled <= 0f) return

    onHold(true)
    val velocity = VelocityTracker()
    velocity.addPointerInputChange(drag)
    slide.floatValue = (pulled / travel).coerceIn(0f, 1f)
    verticalDrag(drag.id) { change ->
        velocity.addPointerInputChange(change)
        pulled -= change.positionChange().y
        slide.floatValue = (pulled / travel).coerceIn(0f, 1f)
        change.consume()
    }

    val flick = -velocity.calculateVelocity().y
    val open = when {
        flick >= QUEUE_FLICK_VELOCITY -> true
        flick <= -QUEUE_FLICK_VELOCITY -> false
        else -> slide.floatValue >= QUEUE_CARRY_FRACTION
    }
    onHold(false)
    onSettle(open)
}

// ============================ DockFrame-like corner cache ===================

/** The sleeve's corner shape, made again only when its radius moves. */
private class CornerCache {
    private var radius = Dp.Unspecified
    private var corner: Shape = RectangleShape
    fun cornerShape(value: Dp): Shape {
        if (value != radius) {
            radius = value
            corner = RoundedCornerShape(value)
        }
        return corner
    }
}

/** The placeholder tile's corners — one shape, not a new one every frame. */
private val TileShape = RoundedCornerShape(8.dp)


/**
 * Apple Music's Now Playing, as BitChord's Android player draws it: artwork
 * that shrinks when paused, a hairline scrubber with elapsed / remaining
 * either side, oversized transport glyphs, a real volume capsule flanked by
 * speaker icons, and lyrics / output / queue along the bottom. The queue and
 * the lyrics open as integrated panels that replace the artwork, Apple-style.
 */
@Composable
fun ModernPlayerLayout(
    state: PlayerUiState,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSleepTimerSelected: (Int) -> Unit,
    onSleepTimerCancel: () -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (String, Long) -> Unit,
    onHideSong: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    userPlaylists: List<Playlist>,
    playlistMembershipBySong: Map<Long, Set<String>>,
    isWideLayout: Boolean,
    progressBarType: ProgressBarType,
    showThumb: Boolean,
    progressBarThickness: Float,
    windowInsets: WindowInsets?,
    vividColors: Boolean,
    lyricsExpansionSpeed: AnimationSpeed,
    useLyricsAgslAnimation: Boolean,
    textAlignCentered: Boolean,
    marqueeTextEnabled: Boolean,
    carouselEnabled: Boolean,
    showLyricsPreview: Boolean = true,
    fullBleedArtwork: Boolean = true,
    colorScheme: PlayerColorScheme,
    containerColor: () -> Color,
    modifier: Modifier = Modifier,
) {
    val viewModel: PlaybackViewModel = hiltViewModel()
    val lyricsViewModel: LyricsViewModel = hiltViewModel()
    val lyricsStyle by lyricsViewModel.lyricsStyle.collectAsStateWithLifecycle()
    val videoAllowed by lyricsViewModel.playerVideoAllowed.collectAsStateWithLifecycle()
    val musicVideoEnabled by lyricsViewModel.musicVideoEnabled.collectAsStateWithLifecycle()
    val animatedArtwork by lyricsViewModel.playerAnimatedArtwork.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentSong = remember(state.queue, state.currentSongId, state.currentSongIndex) {
        val byIndex = state.queue.getOrNull(state.currentSongIndex)
        if (byIndex?.id == state.currentSongId) byIndex else state.queue.find { it.id == state.currentSongId }
    }

    // Sheets state
    var showSleepSheet by remember { mutableStateOf(false) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var menuOrigin by remember { mutableStateOf<Rect?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showDeviceSheet by remember { mutableStateOf(false) }
    val deviceSheetState = rememberDeviceControlSheetState()

    // The colour every secondary line and glyph is set in — the sleeve's own
    // colour lifted pale, read off the artwork bitmap the player already has.
    // Plain white until the colour is known, and for a sleeve with no colour to
    // give: BitChord falls back to white rather than to a theme colour, which
    // is what kept a tinted onColor off the subtexts and glyphs.
    val artworkUriKey = state.artworkUri?.toString()
    val verifiedStateBitmap = remember(artworkUriKey, state.artworkBitmap) {
        val bmp = state.artworkBitmap?.takeIf { !it.isRecycled }
        if (bmp == null) {
            null
        } else {
            val verifiedUri = verifiedBitmapUriOf(bmp)
            if (artworkUriKey == null || verifiedUri == null || verifiedUri == artworkUriKey) bmp else null
        }
    }
    val resolvedArtworkBitmap by androidx.compose.runtime.produceState(
        initialValue = verifiedStateBitmap,
        key1 = artworkUriKey,
        key2 = verifiedStateBitmap,
    ) {
        if (verifiedStateBitmap != null) {
            value = verifiedStateBitmap
        } else if (state.artworkUri != null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val result = runCatching {
                    context.imageLoader.execute(
                        ImageRequest.Builder(context)
                            .data(state.artworkUri)
                            .size(64)
                            .allowHardware(false)
                            .build(),
                    )
                }.getOrNull()
                (result as? SuccessResult)?.drawable?.toBitmap()?.also { decoded ->
                    if (artworkUriKey != null) markBitmapVerifiedForUri(decoded, artworkUriKey)
                }
            }
        } else {
            value = null
        }
    }
    val cachedTint = remember(resolvedArtworkBitmap) {
        cachedPlayerTintFromArtwork(resolvedArtworkBitmap, fallback = Color.White)
    }
    val artworkTint by androidx.compose.runtime.produceState(
        initialValue = cachedTint ?: Color.White,
        key1 = resolvedArtworkBitmap,
    ) {
        if (cachedTint != null) {
            value = cachedTint
        } else {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                playerTintFromArtwork(resolvedArtworkBitmap, fallback = Color.White)
            }
        }
    }
    // Llega como valor a decenas de textos y glifos: cada paso los recompone.
    val playerTint = rememberSteppedColor(artworkTint, durationMs = 360)

    // The device volume behind the volume capsule.
    val volume = rememberPlayerVolume()
    val onVolumeChange: (Float) -> Unit = volume::drag
    val onVolumeChangeFinished: () -> Unit = volume::release

    // The device the sound is playing out of, for the caption under the row.
    val output = rememberPipelineOutput()
    val deviceName = if (state.isCasting && !state.castDeviceName.isNullOrBlank()) {
        state.castDeviceName
    } else {
        outputDeviceLabel(context, output)
    }
    val deviceIcon = if (state.isCasting) Icons.Rounded.CastConnected else outputKindIcon(output.kind)
    val qualityLabel = remember(output, state.isCasting) {
        if (state.isCasting) null else modernFormatLabel(output)
    }

    // Repeat mode in the BitChord idiom (OFF / ALL / ONE).
    val repeatMode = when (state.repeatMode) {
        androidx.media3.common.Player.REPEAT_MODE_ONE -> RepeatModes.ONE
        androidx.media3.common.Player.REPEAT_MODE_ALL -> RepeatModes.ALL
        else -> RepeatModes.OFF
    }

    // AutoPlay conectado al PlaybackManager (igual que BitChord).
    val autoplayEnabled = state.autoplayEnabled

    if (showSleepSheet) {
        SleepTimerSheet(
            endsAtMs = state.sleepTimerEndsAtMs,
            durationMs = state.sleepTimerDurationMs,
            onSelect = onSleepTimerSelected,
            onCancelTimer = onSleepTimerCancel,
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showEditSheet && currentSong != null) {
        SongEditSheet(
            song = currentSong,
            onDismissRequest = { showEditSheet = false }
        )
    }

    val dismissDeviceSheet = remember { { showDeviceSheet = false } }
    DeviceControlSheet(
        isOpen = showDeviceSheet,
        onDismiss = dismissDeviceSheet,
        containerColor = colorScheme.containerColor,
        onColor = colorScheme.onColor,
        isCasting = state.isCasting,
        sheetState = deviceSheetState,
    )

    if (showMenuSheet && currentSong != null) {
        SongOverflowMenu(
            song = currentSong,
            source = SongMenuSource.Library,
            userPlaylists = userPlaylists,
            playlistIdsContainingSong = playlistMembershipBySong[currentSong.id] ?: emptySet(),
            isFavorite = state.isCurrentSongFavorite,
            showMenu = true,
            onDismissRequest = { showMenuSheet = false },
            onPlayNext = { onPlayNext(currentSong) },
            onAddToQueue = { onAddToQueue(currentSong) },
            onOpenAlbum = { onOpenAlbum(it); onCollapse() },
            onOpenArtist = { onArtistClick(it); onCollapse() },
            onAddToPlaylist = { onAddToPlaylist(it, currentSong.id) },
            onToggleFavorite = onToggleFavorite,
            onDeleteSong = { onHideSong(currentSong.id) },
            onOpenSleepTimer = { showSleepSheet = true },
            onViewQueue = com.soundly.feature.library.components.LocalMediaNavigation.current?.openQueue,
            onOpenSoundlyAi = LocalOpenSoundlyChat.current,
            onEditClick = { showEditSheet = true },
            showDeleteOption = false,
            origin = menuOrigin,
            presentation = MediaMenuPresentation.PlayerPopover,
        )
    }

    CompositionLocalProvider(LocalPlayerTint provides playerTint) {
        PlayerViewportBox(
            modifier = modifier
                .fillMaxSize()
                .drawBehind { drawRect(containerColor()) }
        ) {
            val landscape = maxWidth > maxHeight && maxWidth >= LANDSCAPE_PLAYER_MIN_WIDTH
            if (landscape) {
                LandscapePlayerBody(
                    state = state,
                    currentSong = currentSong,
                    windowWidth = maxWidth,
                    windowHeight = maxHeight,
                    isPlaying = state.isPlaying,
                    volume = volume,
                    onVolumeChange = onVolumeChange,
                    onVolumeChangeFinished = onVolumeChangeFinished,
                    onCollapse = onCollapse,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onSeek = onSeek,
                    onToggleShuffle = onToggleShuffle,
                    onToggleFavorite = onToggleFavorite,
                    onCycleRepeat = onCycleRepeat,
                    repeatMode = repeatMode,
                    shuffleEnabled = state.isShuffleEnabled,
                    autoplayEnabled = autoplayEnabled,
                    onToggleAutoplay = viewModel::toggleAutoplay,
                    onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                    onRemoveQueueItem = viewModel::removeQueueItem,
                    onRemoveQueueItems = viewModel::removeQueueItems,
                    onMoveQueueItem = viewModel::moveQueueItem,
                    onClearUserQueue = viewModel::clearUserQueue,
                    onQueueTrack = viewModel::queueTrackFromTimeline,
                    onQueueTracks = viewModel::queueTracksFromTimeline,
                    onUndoQueueChange = viewModel::undoQueueChange,
                    onDismissQueueUndo = viewModel::dismissQueueUndo,
                    userPlaylists = userPlaylists,
                    onAddSongsToPlaylist = { playlistId, songs ->
                        songs.forEach { song -> onAddToPlaylist(playlistId, song.id) }
                    },
                    onOpenMenu = { rect ->
                        menuOrigin = rect
                        showMenuSheet = true
                    },
                    onOpenOutput = { showDeviceSheet = true },
                    hasLyrics = state.lyrics.syncedLines.isNotEmpty() || state.lyrics.structuredLines.isNotEmpty() || state.lyrics.plainText != null,
                    onSeekToLyricLine = onSeek,
                    onArtistClick = onArtistClick,
                    vocalLevel = state.vocalLevel,
                    isVocalProcessing = state.isVocalProcessing,
                    vocalModelAvailable = state.vocalModelAvailable,
                    onVocalLevelChange = { viewModel.setVocalLevel(it) },
                    videoAllowed = videoAllowed,
                    musicVideoEnabled = musicVideoEnabled,
                    animatedArtwork = animatedArtwork,
                    onToggleMusicVideo = lyricsViewModel::setMusicVideoEnabled,
                    lyricsStyle = lyricsStyle,
                    marqueeTextEnabled = marqueeTextEnabled,
                    showLyricsPreview = showLyricsPreview,
                    positionNow = viewModel::positionNowMs,
                    qualityLabel = qualityLabel,
                    deviceName = deviceName,
                    deviceIcon = deviceIcon,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PortraitPlayerBody(
                    state = state,
                    currentSong = currentSong,
                    windowWidth = maxWidth,
                    windowHeight = maxHeight,
                    volume = volume,
                    onVolumeChange = onVolumeChange,
                    onVolumeChangeFinished = onVolumeChangeFinished,
                    onCollapse = onCollapse,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onSeek = onSeek,
                    onToggleShuffle = onToggleShuffle,
                    onToggleFavorite = onToggleFavorite,
                    onCycleRepeat = onCycleRepeat,
                    repeatMode = repeatMode,
                    shuffleEnabled = state.isShuffleEnabled,
                    autoplayEnabled = autoplayEnabled,
                    onToggleAutoplay = viewModel::toggleAutoplay,
                    onOpenMenu = { rect ->
                        menuOrigin = rect
                        showMenuSheet = true
                    },
                    onOpenOutput = { showDeviceSheet = true },
                    deviceName = deviceName,
                    deviceIcon = deviceIcon,
                    qualityLabel = qualityLabel,
                    marqueeTextEnabled = marqueeTextEnabled,
                    showLyricsPreview = showLyricsPreview,
                    fullBleedArtwork = fullBleedArtwork,
                    animatedArtwork = animatedArtwork,
                    resolvedArtworkBitmap = resolvedArtworkBitmap,
                    viewModel = viewModel,
                    userPlaylists = userPlaylists,
                    onAddSongsToPlaylist = { playlistId, songs ->
                        songs.forEach { song -> onAddToPlaylist(playlistId, song.id) }
                    },
                    videoAllowed = videoAllowed,
                    musicVideoEnabled = musicVideoEnabled,
                    onToggleMusicVideo = lyricsViewModel::setMusicVideoEnabled,
                    onArtistClick = onArtistClick,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * The lyrics panel, replacing the artwork: composed once the sleeve has
 * finished collapsing, hung fully offscreen while it is only being warmed.
 */
@Composable
private fun LyricsPanelSlot(
    lyricsOpen: Boolean,
    collapseDone: Boolean,
    panelFade: () -> Float,
    state: PlayerUiState,
    translationUi: LyricsTranslationUi,
    trackKey: Long?,
    onSeekToLine: (Long) -> Unit,
    onToggleControls: () -> Unit,
    onVocalLevelChange: (Float) -> Unit,
    positionNow: (() -> Long)? = null,
    modifier: Modifier = Modifier,
) {
    val visible = lyricsOpen && collapseDone
    val playhead = rememberPlayhead(state)
    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (visible) panelFade() else 0f }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = visible,
            ) { onToggleControls() },
    ) {
        LyricsPanel(
            state = state,
            subLines = translationUi.subLines,
            position = playhead,
            isPlaying = state.isPlaying,
            onSeekToLine = { ms -> onSeekToLine(ms) },
            trackKey = trackKey,
            translateCurrentLineOnly = translationUi.translateCurrentLineOnly,
            allowTranslation = translationUi.translationEnabled,
            positionNow = positionNow,
            active = visible,
            fullBleed = true,
            onBackgroundTap = onToggleControls,
            modifier = Modifier.fillMaxSize(),
        )

        val hasLyrics = state.lyrics.syncedLines.isNotEmpty() || state.lyrics.structuredLines.isNotEmpty() || state.lyrics.plainText != null
        val showTranslationButton = hasLyrics && translationUi.translationEnabled
        if (visible && (showTranslationButton || state.vocalModelAvailable)) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (showTranslationButton) {
                    TranslationToggleButton(
                        state = translationUi.translationState,
                        showingTranslation = translationUi.showingTranslation,
                        enabled = true,
                        onClick = translationUi.toggleTranslation,
                        tint = LocalPlayerTint.current,
                    )
                }
                if (state.vocalModelAvailable) {
                    VocalControlButton(
                        vocalLevel = state.vocalLevel,
                        onVocalLevelChange = onVocalLevelChange,
                        isProcessing = state.isVocalProcessing,
                        tint = LocalPlayerTint.current,
                    )
                }
            }
        }
    }
}

/**
 * The queue panel, replacing the artwork: the drag overlay runs it, so the
 * queue is already under the finger the whole way up.
 */
@Composable
private fun InlineQueueSlot(
    visible: Boolean,
    queueSlide: () -> Float,
    panelFade: () -> Float,
    state: PlayerUiState,
    viewModel: PlaybackViewModel,
    selection: QueueSelectionState,
    userPlaylists: List<Playlist>,
    onAddSongsToPlaylist: (String, List<Song>) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = if (queueSlide() <= 0.01f) 0f else panelFade()
                translationY = if (visible) (1f - queueSlide()) * 26.dp.toPx() else 0f
            },
    ) {
        InlineQueue(
            queue = state.queue,
            currentIndex = state.currentSongIndex,
            tiers = state.queueTiers,
            queueSourceTitle = state.queueSourceTitle,
            autoplayEnabled = state.autoplayEnabled,
            onToggleAutoplay = viewModel::toggleAutoplay,
            onJumpTo = viewModel::jumpToQueueIndex,
            onRemove = viewModel::removeQueueItem,
            onRemoveMultiple = viewModel::removeQueueItems,
            onMove = viewModel::moveQueueItem,
            onClear = viewModel::clearUserQueue,
            onQueueTrack = viewModel::queueTrackFromTimeline,
            onQueueTracks = viewModel::queueTracksFromTimeline,
            canUndo = state.canUndoQueueChange,
            onUndo = viewModel::undoQueueChange,
            onDismissUndo = viewModel::dismissQueueUndo,
            userPlaylists = userPlaylists,
            onAddSongsToPlaylist = onAddSongsToPlaylist,
            selection = selection,
            gesturesEnabled = visible,
            bleedParentGutter = true,
            bottomPadding = 4.dp,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ============================ Landscape body ================================

// ============================ Portrait body =================================

@Composable
internal fun PlayerStylePreview(
    videoAllowed: Boolean,
    modifier: Modifier = Modifier,
    vinyl: Boolean = false,
    fullBleedArtwork: Boolean = true,
    progressBarType: ProgressBarType = ProgressBarType.PLANE,
    showThumb: Boolean = false,
    thickness: Float = 6f,
    textAlignCentered: Boolean = false,
    marqueeTextEnabled: Boolean = false,
    showLyricsPreview: Boolean = true,
) {
    val context = LocalContext.current
    val artwork = remember(context) {
        android.net.Uri.parse("android.resource://${context.packageName}/${R.drawable.carga}")
    }
    val previewBitmap = remember(context, artwork) {
        runCatching {
            android.graphics.BitmapFactory.decodeResource(
                context.resources,
                R.drawable.carga,
                android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = 4
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                },
            )?.also { bmp ->
                seedArtworkMeshCache(artwork, bmp)
            }
        }.getOrNull()
    }
    val scope = rememberCoroutineScope()
    val volume = remember { PlayerVolume(0.66f, scope) {} }
    val title = stringResource(R.string.player_preview_song)
    val artist = stringResource(R.string.player_preview_artist)
    val lyric = stringResource(R.string.player_preview_lyric)
    val state = remember(artwork, previewBitmap, title, artist, lyric) {
        val tokens = lyric.split(' ').filter { it.isNotBlank() }
        val start = 78_000L
        val end = 90_000L
        val step = if (tokens.isNotEmpty()) (end - start) / tokens.size else 0L
        val words = tokens.mapIndexed { index, token ->
            com.soundly.player.TimedWord(
                text = token,
                startMs = start + index * step,
                endMs = if (index == tokens.lastIndex) end else start + (index + 1) * step,
            )
        }
        PlayerUiState(
            currentSongId = 1L,
            title = title,
            artist = artist,
            artworkUri = artwork,
            artworkBitmap = previewBitmap,
            isCurrentSongFavorite = true,
            isPlaying = true,
            durationMs = 225_000L,
            positionMs = 84_000L,
            canSkipNext = true,
            canSkipPrevious = true,
            lyrics = com.soundly.player.LyricsUiState(
                syncedLines = listOf(
                    com.soundly.player.LyricLine(78_000L, lyric),
                    com.soundly.player.LyricLine(90_000L, title),
                ),
                structuredLines = listOf(
                    com.soundly.player.StructuredLyricLine(
                        text = lyric,
                        startMs = 78_000L,
                        endMs = 90_000L,
                        words = words,
                    ),
                    com.soundly.player.StructuredLyricLine(
                        text = title,
                        startMs = 90_000L,
                        endMs = 94_000L,
                    ),
                ),
                timingMode = com.soundly.player.LyricsTimingMode.WORD,
            ),
        )
    }

    Layout(
        modifier = modifier.clearAndSetSemantics {},
        content = {
            Box {
                CompositionLocalProvider(LocalPlayerTint provides Color(0xFFC4D6FF)) {
                    if (vinyl) {
                        VinylPlayerBody(
                            state = state, song = null, tint = Color(0xFF756881),
                            videoAllowed = videoAllowed, videoEnabled = false, animateArtwork = false,
                            onModeChanged = {}, onOpenMenu = { _ -> },
                            onOpenQueue = {}, onOpenDevice = {}, onArtistClick = {}, onToggleFavorite = {},
                            onPlayPause = {}, onPrevious = {}, onNext = {}, onSeek = {},
                            textAlignCentered = textAlignCentered, marqueeTextEnabled = marqueeTextEnabled,
                            showLyricsPreview = showLyricsPreview, preview = true,
                            windowInsets = WindowInsets(top = 24.dp, bottom = 16.dp),
                        )
                    } else PortraitPlayerBody(
                        state = state,
                        currentSong = null,
                        windowWidth = 390.dp,
                        windowHeight = 844.dp,
                        volume = volume,
                        onVolumeChange = {},
                        onVolumeChangeFinished = {},
                        onCollapse = {},
                        onPlayPause = {},
                        onNext = {},
                        onPrevious = {},
                        onSeek = {},
                        onToggleShuffle = {},
                        onToggleFavorite = {},
                        onCycleRepeat = {},
                        repeatMode = RepeatModes.OFF,
                        shuffleEnabled = false,
                        autoplayEnabled = false,
                        onToggleAutoplay = {},
                        onOpenMenu = { _ -> },
                        onOpenOutput = {},
                        onArtistClick = {},
                        deviceName = stringResource(R.string.pipeline_output_device),
                        deviceIcon = Icons.Rounded.Speaker,
                        marqueeTextEnabled = marqueeTextEnabled,
                        showLyricsPreview = showLyricsPreview,
                        fullBleedArtwork = fullBleedArtwork,
                        animatedArtwork = false,
                        resolvedArtworkBitmap = previewBitmap,
                        viewModel = null,
                        videoAllowed = videoAllowed,
                        musicVideoEnabled = false,
                        onToggleMusicVideo = {},
                    )
                }
                // Leave scrolling to the settings page and keep the sample controls inert.
                Box(Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                })
            }
        },
    ) { measurables, constraints ->
        val width = 390.dp.roundToPx()
        val height = 844.dp.roundToPx()
        val scale = (constraints.maxWidth.toFloat() / width).coerceAtMost(1f)
        val phone = measurables.single().measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.constrainHeight((height * scale).roundToInt())) {
            phone.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
                clip = true
            }
        }
    }
}

@Composable
private fun PortraitPlayerBody(
    state: PlayerUiState,
    currentSong: Song?,
    windowWidth: Dp,
    windowHeight: Dp,
    volume: PlayerVolume,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    autoplayEnabled: Boolean,
    onToggleAutoplay: () -> Unit,
    onOpenMenu: (Rect?) -> Unit,
    onOpenOutput: () -> Unit,
    onArtistClick: (Long) -> Unit,
    deviceName: String,
    deviceIcon: androidx.compose.ui.graphics.vector.ImageVector,
    qualityLabel: String? = null,
    marqueeTextEnabled: Boolean = false,
    showLyricsPreview: Boolean = true,
    fullBleedArtwork: Boolean = true,
    animatedArtwork: Boolean = true,
    resolvedArtworkBitmap: android.graphics.Bitmap? = state.artworkBitmap,
    viewModel: PlaybackViewModel?,
    videoAllowed: Boolean,
    musicVideoEnabled: Boolean,
    onToggleMusicVideo: (Boolean) -> Unit,
    userPlaylists: List<Playlist> = emptyList(),
    onAddSongsToPlaylist: (String, List<Song>) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    val canStagePanels = rememberCanStageContent()
    val playerSettled = LocalMusicVideoPresented.current
    val playerAwake = LocalPlayerAwake.current
    val hasLyrics = state.lyrics.syncedLines.isNotEmpty() ||
        state.lyrics.structuredLines.isNotEmpty() ||
        !state.lyrics.plainText.isNullOrBlank()
    val trackKey = state.currentSongId

    val preview = viewModel == null

    // ---- Full-bleed hero state (BitChord's banner) ----
    // Whether there is a still image to blow out — a placeholder tile is a card
    // or it is nothing, and going full-bleed with one would only tint the top
    // third of the screen.
    val hasInitialArtwork = preview || state.artworkUri != null || state.artworkBitmap != null
    var artLoaded by remember(state.artworkUri) {
        mutableStateOf(hasInitialArtwork || lastHeroSettled)
    }
    // Latched, and carried across opens: settling afresh on every open would be
    // the card visibly growing out into the banner each time.
    var heroSettled by remember {
        mutableStateOf(hasInitialArtwork || lastHeroSettled)
    }
    if (hasInitialArtwork && !lastHeroSettled) {
        lastHeroSettled = true
    }
    LaunchedEffect(state.artworkUri, artLoaded) {
        if (heroSettled) return@LaunchedEffect
        if (state.artworkUri != null && artLoaded) {
            heroSettled = true
            lastHeroSettled = true
        }
    }
    val videoMode = videoAllowed && musicVideoEnabled && currentSong != null
    val mediaAspect = if (videoMode) MODERN_VIDEO_ASPECT else 1f
    val statusInsets = if (preview) WindowInsets(top = 24.dp) else WindowInsets.statusBars
    val navigationInsets = if (preview) WindowInsets(bottom = 16.dp) else WindowInsets.navigationBars
    val statusBarTop = statusInsets.asPaddingValues().calculateTopPadding()
    val navBarBottom = navigationInsets.asPaddingValues().calculateBottomPadding()
    val hasLyricStrip = remember(state.lyrics, showLyricsPreview) {
        showLyricsPreview && hasTimedLyricStrip(state)
    }
    val widthDpKey = remember(windowWidth) { windowWidth.value.roundToInt() }
    val heightDpKey = remember(windowHeight) { windowHeight.value.roundToInt() }

    val initialPortraitMetrics = remember(widthDpKey, heightDpKey, hasLyricStrip, preview, statusBarTop, navBarBottom, mediaAspect) {
        val cached = if (!preview &&
            realPortraitCache.widthDp == widthDpKey &&
            realPortraitCache.heightDp == heightDpKey &&
            realPortraitCache.hasLyricStrip == hasLyricStrip
        ) {
            realPortraitCache
        } else {
            null
        }
        if (cached != null && cached.heroHeight > 0.dp) {
            cached
        } else {
            val contentW = dpMin((windowWidth - PLAYER_GUTTER * 2).coerceAtLeast(0.dp), PLAYER_MAX_WIDTH)
            val deckBase = (if (hasLyricStrip) STRIP_LINE_HEIGHT else 0.dp) + PORTRAIT_DECK_HEIGHT
            val heroBoxRoom = (windowHeight - statusBarTop - navBarBottom - DISMISS_STRIP_HEIGHT - deckBase - ART_BOX_TOP_PAD - 18.dp).coerceAtLeast(0.dp)
            val wantArt = dpMin(contentW / mediaAspect, heroBoxRoom - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(0.dp)
            val rawSlack = (heroBoxRoom - wantArt - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(0.dp)
            val estSpreadPx = with(density) {
                val half = (rawSlack.coerceAtMost(CONTROL_GAP_SPREAD_MAX * 2).roundToPx() / 2)
                half * 2
            }
            val estSpreadDp = with(density) { estSpreadPx.toDp() }
            val settledRoom = (heroBoxRoom - estSpreadDp).coerceAtLeast(0.dp)
            val estFullArt = dpMin(wantArt, settledRoom - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(THUMB_SIZE)
            val estGroupTop = (settledRoom - estFullArt - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(0.dp) / 2
            val estHeroHeight = statusBarTop + DISMISS_STRIP_HEIGHT + ART_BOX_TOP_PAD + estGroupTop + estFullArt + ART_TITLE_GAP / 2
            PortraitLayoutCache(
                widthDp = widthDpKey,
                heightDp = heightDpKey,
                hasLyricStrip = hasLyricStrip,
                controlSpreadPx = cached?.controlSpreadPx ?: estSpreadPx,
                heroHeight = estHeroHeight,
            )
        }
    }

    var heroHeight by remember { mutableStateOf(initialPortraitMetrics.heroHeight) }
    val cornerCache = remember { CornerCache() }

    // The queue lives inside the player, Apple-style, rather than in a sheet.
    var queueOpen by remember { mutableStateOf(false) }
    val queueSelection = remember { QueueSelectionState() }
    LaunchedEffect(queueOpen) {
        if (!queueOpen) queueSelection.clear()
    }
    var lyricsOpen by remember { mutableStateOf(false) }
    val queueSlide = remember { mutableFloatStateOf(0f) }
    var queueDragging by remember { mutableStateOf(false) }
    var queueReleased by remember { mutableIntStateOf(0) }
    val playhead = rememberPlayhead(state)
    val scrub = rememberPlayerScrub(trackKey, playhead, state.durationMs)
    val shown: () -> Float = { scrub.shown(playhead(), state.durationMs) }

    LaunchedEffect(queueOpen, queueDragging, queueReleased) {
        if (queueDragging) return@LaunchedEffect
        val target = if (queueOpen) 1f else 0f
        val from = queueSlide.floatValue
        if (from == target) return@LaunchedEffect
        animate(
            initialValue = from,
            targetValue = target,
            animationSpec = tween(
                durationMillis = (QUEUE_TRAVEL_MS * abs(target - from)).roundToInt(),
                easing = FastOutSlowInEasing,
            ),
        ) { value, _ -> queueSlide.floatValue = value }
    }

    // Horizontal fling anywhere on the player skips tracks; the artwork
    // follows the finger so the gesture has something to hold on to.
    val swipeThreshold = with(density) { 72.dp.toPx() }
    val swipeSettle = remember { ComposeAnimatable(0f) }
    val swipeTargets = remember { Channel<Float>(Channel.CONFLATED) }
    LaunchedEffect(swipeTargets) {
        for (target in swipeTargets) {
            val newest = swipeTargets.tryReceive().getOrNull() ?: target
            launch {
                if (newest != swipeSettle.targetValue) {
                    swipeSettle.animateTo(newest, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
    }
    val setSwipeOffset: (Float) -> Unit = { swipeTargets.trySend(it) }
    val swipeHintShown by remember(swipeThreshold) {
        derivedStateOf { abs(swipeSettle.value) / swipeThreshold > 0.01f }
    }
    val swipeHintNext by remember { derivedStateOf { swipeSettle.value > 0f } }

    // Signature Apple Music touch: the sleeve shrinks back while paused.
    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.86f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "artScale",
    )

    val lyricsControlsOpenInPeriod = remember { mutableStateOf(true) }
    LaunchedEffect(lyricsOpen, lyricsControlsOpenInPeriod.value, scrub.scrubbing, volume.dragging) {
        val open = lyricsControlsOpenInPeriod.value
        if (lyricsOpen && open && !scrub.scrubbing && !volume.dragging) {
            delay(LYRICS_CONTROLS_IDLE_MS)
            lyricsControlsOpenInPeriod.value = false
        }
    }

    // How collapsed the sleeve is, whichever surface asked for it — one 420ms
    // ease for the queue and the lyrics both.
    val animatedCollapse = animateFloatAsState(
        targetValue = if (lyricsOpen || queueOpen) 1f else 0f,
        animationSpec = tween(durationMillis = QUEUE_TRAVEL_MS, easing = FastOutSlowInEasing),
        label = "sleeveCollapse",
    )
    // A queue tap/drag already owns a 420ms progress value. Reusing it avoids
    // driving this large layout from two independent animations on every frame.
    val p: () -> Float = {
        val queueOwnsCollapse = !lyricsOpen &&
            (queueOpen || queueDragging || queueSlide.floatValue > 0.001f)
        if (queueOwnsCollapse) queueSlide.floatValue else animatedCollapse.value
    }
    // Los umbrales van derivados: leer aquí el avance recompondría el reproductor en cada fotograma del recorrido.
    val collapseAtRest by remember { derivedStateOf { p() == 0f } }
    val nearlyExpanded by remember { derivedStateOf { p() < 0.01f } }
    val queueAtRest by remember { derivedStateOf { queueSlide.floatValue <= 0.001f } }
    val collapseDone by remember { derivedStateOf { p() >= 1f } }
    val queueVisible by remember {
        derivedStateOf {
            !lyricsOpen && (queueDragging || (queueOpen && queueSlide.floatValue > 0.01f && collapseDone))
        }
    }

    val panelFade = remember {
        ComposeAnimatable(if (collapseDone) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        snapshotFlow { collapseDone }.collectLatest { settled ->
            panelFade.animateTo(
                if (settled) 1f else 0f,
                tween(durationMillis = 200, easing = FastOutSlowInEasing),
            )
        }
    }

    val panelShown by remember { derivedStateOf { panelFade.value > 0.001f } }

    // Panel controls: a fresh visit always starts with the half player present.
    var lyricsControlsOpen by remember { mutableStateOf(false) }
    var queueControlsOpen by remember { mutableStateOf(true) }
    LaunchedEffect(lyricsOpen) { if (lyricsOpen) lyricsControlsOpenInPeriod.value = true }
    val openLyrics: () -> Unit = {
        lyricsControlsOpen = true
        lyricsControlsOpenInPeriod.value = true
        lyricsOpen = true
        queueOpen = false
        queueSelection.clear()
    }
    val closeLyrics: () -> Unit = {
        lyricsControlsOpen = false
        lyricsOpen = false
    }
    val closeQueue: () -> Unit = {
        queueOpen = false
        queueSelection.clear()
    }
    val toggleLyrics: () -> Unit = if (lyricsOpen) closeLyrics else openLyrics
    LyricsRequestEffect(openLyrics)
    val toggleQueue: () -> Unit = {
        val opening = !queueOpen
        if (opening && lyricsOpen) queueSlide.floatValue = 1f
        if (opening) queueControlsOpen = true
        if (!opening) queueSelection.clear()
        queueOpen = opening
        if (opening) closeLyrics()
    }

    // Se registra al abrir el panel: el reproductor se monta antes de verse, y el último en registrarse es quien
    // atiende el gesto de volver.
    if (lyricsOpen || queueOpen) {
        BackHandler {
            if (queueOpen) {
                if (queueSelection.active) queueSelection.clear() else closeQueue()
            } else if (lyricsOpen) {
                closeLyrics()
            }
        }
    }

    val seekToLyric: (Long) -> Unit = onSeek

    // The bottom row: lyrics / capsule / queue, plus the output caption.
    val playerActions: @Composable () -> Unit = {
        PlayerActionRow(
            lyricsOpen = lyricsOpen,
            queueOpen = queueOpen,
            shuffleEnabled = shuffleEnabled,
            repeatMode = repeatMode,
            autoplayEnabled = autoplayEnabled,
            hasUserQueue = state.queue.size > 1,
            onToggleLyrics = toggleLyrics,
            onToggleQueue = toggleQueue,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onToggleAutoplay = onToggleAutoplay,
            onOpenOutput = onOpenOutput,
            hasLyrics = hasLyrics,
            videoAllowed = videoAllowed,
            musicVideoEnabled = musicVideoEnabled,
            onToggleMusicVideo = onToggleMusicVideo,
        )
        ModernOutputFooter(deviceName, deviceIcon, onOpenOutput)
    }

    // Horizontal skip swipe lives on the whole player column in portrait.
    var lastSkipDir by remember { mutableIntStateOf(1) }

    val skipSwipeGesture = Modifier.pointerInput(queueOpen, lyricsOpen) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { setSwipeOffset(0f) },
            onDragEnd = {
                when {
                    total <= -swipeThreshold -> {
                        lastSkipDir = 1
                        onNext()
                    }
                    total >= swipeThreshold -> {
                        lastSkipDir = -1
                        onPrevious()
                    }
                }
                setSwipeOffset(0f)
            },
            onHorizontalDrag = { _, delta ->
                total += delta
                setSwipeOffset(total * SWIPE_DAMPING)
            },
        )
    }

    val topStrip = DISMISS_STRIP_HEIGHT
    val artworkShade = remember(resolvedArtworkBitmap) { modernHeaderShade(resolvedArtworkBitmap) }

    var dismissBandTop by remember { mutableFloatStateOf(0f) }
    var dismissBandBottom by remember { mutableFloatStateOf(0f) }
    var dismissBandSpace by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var playerBounds by remember {
        mutableStateOf(
            with(density) { IntSize(windowWidth.roundToPx(), windowHeight.roundToPx()) }
        )
    }
    val heroMode = fullBleedArtwork && !videoMode && playerBounds.width > 0 &&
        with(density) { playerBounds.width.toDp() } <= PLAYER_MAX_WIDTH + PLAYER_GUTTER * 2
    val heroT by animateFloatAsState(
        targetValue = if (heroMode && hasInitialArtwork && (heroSettled || artLoaded)) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "heroCanvas",
    )
    val topShade: () -> Float = {
        if (lyricsOpen || queueOpen) {
            maxOf(0.32f, artworkShade)
        } else if (preview) {
            artworkShade * heroT * 0.5f
        } else {
            artworkShade * heroT
        }
    }

    val songBackdropKey = remember(state.currentSongId, state.artworkUri, state.title) {
        Triple(state.currentSongId, state.artworkUri, state.title)
    }
    val liveBackdrop = remember(songBackdropKey) { LiveBackdropController() }
    liveBackdrop.updateMode(videoMode = videoMode, animatedArtwork = animatedArtwork)

    val playerBackdrop = rememberSoundlyBackdrop(background = Color(0xFF0D0D0F))
    val blurBackdropActive = (lyricsOpen || queueOpen) && panelShown
    val softenedChrome = !blurBackdropActive

    androidx.compose.runtime.CompositionLocalProvider(
        LocalLiveBackdropBitmapSink provides liveBackdrop::submit,
        LocalPlayerChrome provides true,
        LocalChromeSoftened provides softenedChrome,
        LocalPlayerMochiBackdrop provides playerBackdrop,
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { playerBounds = it }
            .background(Color(0xFF0d0d0f)),
    ) {
        // Backdrop: the artwork's own colours (or live frames from animated cover /
        // music video), upside down and reduced to a mesh, hung from the sleeve's
        // bottom edge — the treatment BitChord gives the phone player.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(playerBackdrop),
        ) {
            // Aparte: cada fotograma de una carátula animada recompone solo el fondo.
            IsolatedScope {
                FullArtworkBackdrop(
                    artworkUri = state.artworkUri,
                    modifier = Modifier.fillMaxSize(),
                    seam = heroHeight,
                    seamProvider = {
                        val share = if (heroHeight > 0.dp && playerBounds.width > 0) heroT else 0f
                        val collapse = (1f - p()).coerceIn(0f, 1f)
                        heroHeight * (share * collapse * collapse)
                    },
                    artworkBitmap = resolvedArtworkBitmap,
                    liveFrame = liveBackdrop.frame,
                    liveRevision = liveBackdrop.revision,
                    songKey = songBackdropKey,
                )
            }

            if (panelShown) {
                FullArtworkBlurBackdrop(
                    artworkUri = state.artworkUri,
                    artworkBitmap = resolvedArtworkBitmap,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = panelFade.value },
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(statusInsets)
                .windowInsetsPadding(navigationInsets)
                .then(skipSwipeGesture),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The artwork extends behind the status icons and handle.
            Box(
                modifier = Modifier
                    .zIndex(1f)
                    .fillMaxWidth()
                    .height(topStrip)
                    .drawWithCache {
                        val above = statusBarTop.toPx()
                        val shade = topScrimBrush(topShade(), startY = -above, endY = size.height)
                        onDrawBehind {
                            drawRect(shade, Offset(0f, -above), Size(size.width, size.height + above))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset {
                            IntOffset(x = 0, y = lerpDp(6.dp, (topStrip - 5.dp) / 2, p()).roundToPx())
                        }
                        .width(38.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .additiveChrome(true)
                        .background(chromeWhite(0.72f)),
                )
                // While the origin caption is present the handle belongs at the
                // top of the strip; it glides into the centre as the panel opens.
                if (!collapseDone) {
                    PlaybackOriginCaption(
                        text = modernPlaybackOrigin(state.queueSourceTitle, currentSong?.album),
                        onClick = onCollapse,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        contentPadding = PaddingValues(start = PLAYER_GUTTER, end = PLAYER_GUTTER, bottom = 1.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .graphicsLayer { alpha = (1f - p()) },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { dismissBandSpace = it }
                    .pointerInput(queueOpen, lyricsOpen) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val space = dismissBandSpace
                            val y = space?.localToRoot(down.position)?.y ?: down.position.y
                            val panelUp = queueOpen || lyricsOpen || queueSlide.floatValue > 0.01f
                            val bandTop: Float
                            val bandBottom: Float
                            if (panelUp) {
                                bandTop = space?.positionInRoot()?.y ?: 0f
                                bandBottom = bandTop + (ART_BOX_TOP_PAD + HEADER_HEIGHT).toPx()
                            } else {
                                bandTop = dismissBandTop
                                bandBottom = dismissBandBottom
                            }
                            if (y >= bandTop && y <= bandBottom) {
                                if (!panelUp) {
                                    dragQueueIn(
                                        down = down,
                                        travel = bandBottom - bandTop - HEADER_HEIGHT.toPx(),
                                        slide = queueSlide,
                                        onHold = { queueDragging = it },
                                        onSettle = { open ->
                                            if (open != queueOpen) {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                if (open) queueControlsOpen = true
                                                queueOpen = open
                                            }
                                            queueReleased++
                                        },
                                    )
                                }
                                return@awaitEachGesture
                            }
                            if (down.isConsumed) return@awaitEachGesture
                            val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                            }
                            if (drag != null) verticalDrag(drag.id) { it.consume() }
                        }
                    }
                    .padding(horizontal = PLAYER_GUTTER),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // ---- Top and centre: artwork, then the credits ----
                var controlSpreadPx by remember { mutableIntStateOf(initialPortraitMetrics.controlSpreadPx) }
                // El hueco se mide al colocar y se lee al componer, en vez de componer durante la medida. Mientras
                // haya un panel de por medio vale el que había en reposo: es de donde sale la carátula y a donde
                // vuelve, y así esconder o enseñar los controles no recompone nada aunque lo estiren.
                val slot = remember(windowWidth, windowHeight) {
                    mutableStateOf(
                        estimatedPortraitSlot(density, windowWidth, windowHeight, statusBarTop + navBarBottom, hasLyricStrip, controlSpreadPx),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = PLAYER_MAX_WIDTH)
                        .fillMaxWidth()
                        .padding(top = ART_BOX_TOP_PAD, bottom = 18.dp)
                        .layout { measurable, constraints ->
                            val atRest = collapseAtRest && !lyricsOpen && !queueOpen && !queueDragging
                            if (atRest || !Snapshot.withoutReadObservation { slot.value.measured }) {
                                slot.value = PortraitSlot(constraints.maxWidth, constraints.maxHeight, controlSpreadPx, measured = true)
                            }
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                        },
                ) { IsolatedScope {
                    val slotNow = slot.value
                    val maxWidthPx = slotNow.widthPx
                    val maxHeightPx = slotNow.heightPx
                    val maxWidth = with(density) { maxWidthPx.toDp() }
                    val maxHeight = with(density) { maxHeightPx.toDp() }
                    val artTitleGapPx = with(density) { ART_TITLE_GAP.roundToPx() }
                    val headerHeightPx = with(density) { HEADER_HEIGHT.roundToPx() }
                    val maxSpreadPx = with(density) { (CONTROL_GAP_SPREAD_MAX * 2).roundToPx() }
                    // La holgura con la que se midió este hueco, no la última pedida: van siempre emparejadas.
                    val roomyPx = maxHeightPx + slotNow.spreadPx
                    val wantArtPx = min(
                        (maxWidthPx / mediaAspect).roundToInt(),
                        roomyPx - artTitleGapPx - headerHeightPx,
                    ).coerceAtLeast(0)
                    val wantArt = with(density) { wantArtPx.toDp() }
                    if (slotNow.measured && slotNow.spreadPx == controlSpreadPx &&
                        !lyricsOpen && !queueOpen && !queueDragging && collapseAtRest
                    ) {
                        val rawSlackPx = (roomyPx - wantArtPx - artTitleGapPx - headerHeightPx).coerceAtLeast(0)
                        val targetSpreadPx = (rawSlackPx.coerceAtMost(maxSpreadPx) / 2) * 2
                        val diff = targetSpreadPx - controlSpreadPx
                        val nextSpreadPx = when {
                            abs(diff) <= 2 -> controlSpreadPx
                            else -> {
                                val stepped = (controlSpreadPx + diff * 0.4f).roundToInt()
                                val evenStepped = (stepped / 2) * 2
                                if (evenStepped == controlSpreadPx) {
                                    controlSpreadPx + if (diff > 0) 2 else -2
                                } else {
                                    evenStepped
                                }
                            }
                        }
                        if (nextSpreadPx != controlSpreadPx) {
                            SideEffect {
                                controlSpreadPx = nextSpreadPx
                                if (!preview) {
                                    realPortraitCache = PortraitLayoutCache(
                                        widthDp = widthDpKey,
                                        heightDp = heightDpKey,
                                        hasLyricStrip = hasLyricStrip,
                                        controlSpreadPx = nextSpreadPx,
                                        heroHeight = heroHeight,
                                    )
                                }
                            }
                        }
                    }
                    val fullArt = dpMin(wantArt, maxHeight - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(THUMB_SIZE)
                    val thumbWidth = THUMB_SIZE * mediaAspect

                    val groupTop = (maxHeight - fullArt - ART_TITLE_GAP - HEADER_HEIGHT).coerceAtLeast(0.dp) / 2
                    fun artSize(): Dp = lerpDp(fullArt, THUMB_SIZE, p())
                    fun artTop(): Dp = lerpDp(groupTop, 0.dp, p())
                    fun artStart(): Dp = lerpDp((maxWidth - fullArt * mediaAspect) / 2, 0.dp, p())
                    fun regularTitleTop(): Dp = lerpDp(groupTop + fullArt + ART_TITLE_GAP, 0.dp, p())
                    fun titleStart(): Dp = lerpDp(0.dp, thumbWidth + 12.dp, p())

                    // ---- Full-bleed hero ----
                    val bannerTopPx = with(density) {
                        -(statusBarTop.roundToPx() + topStrip.roundToPx() + ART_BOX_TOP_PAD.roundToPx())
                    }
                    // Frozen while the lyrics are up, so the backdrop stays still
                    // under the panel; the first pass is exempt so a player opened
                    // onto a panel still receives an anchor.
                    val bannerBottom = statusBarTop + topStrip + ART_BOX_TOP_PAD +
                        groupTop + fullArt + ART_TITLE_GAP / 2
                    val bannerSettled = slotNow.measured &&
                        ((!lyricsOpen && !queueOpen && !queueDragging && queueAtRest) || heroHeight == 0.dp)
                    val effectiveHeroHeight = if (bannerSettled) bannerBottom else heroHeight
                    val heroHeightPx = with(density) { effectiveHeroHeight.roundToPx() }
                    if (bannerSettled && bannerBottom != heroHeight) {
                        SideEffect {
                            heroHeight = bannerBottom
                            if (!preview) {
                                realPortraitCache = PortraitLayoutCache(
                                    widthDp = widthDpKey,
                                    heightDp = heightDpKey,
                                    hasLyricStrip = hasLyricStrip,
                                    controlSpreadPx = controlSpreadPx,
                                    heroHeight = bannerBottom,
                                )
                            }
                        }
                    } else if (slotNow.measured && !preview && (realPortraitCache.widthDp != widthDpKey || realPortraitCache.controlSpreadPx != controlSpreadPx || realPortraitCache.heroHeight != heroHeight)) {
                        SideEffect {
                            realPortraitCache = PortraitLayoutCache(
                                widthDp = widthDpKey,
                                heightDp = heightDpKey,
                                hasLyricStrip = hasLyricStrip,
                                controlSpreadPx = controlSpreadPx,
                                heroHeight = heroHeight,
                            )
                        }
                    }
                    // How far the expanded sleeve is the banner rather than the
                    // card. Zero until there is a banner to be, which is to say
                    // until [effectiveHeroHeight] and the player's width have been measured.
                    fun bannerShare(): Float =
                        if (effectiveHeroHeight > 0.dp && playerBounds.width > 0) heroT else 0f
                    // How much of the banner is on screen: its share, given up as
                    // the sleeve collapses — the same movement as the collapse
                    // rather than a fade chained after it.
                    fun shownShare(): Float = bannerShare() * (1f - p())

                    Box(
                        modifier = Modifier
                            // Measured and placed at layout time rather than in
                            // composition, so the collapse costs a layout pass and
                            // not a recomposition per frame. Reports no size of its
                            // own: the banner is wider than this box, and a child
                            // measured past its constraints gets re-centred on them.
                            .layout { measurable, constraints ->
                                val boxWidthPx = constraints.maxWidth
                                val card = with(density) {
                                    val side = artSize().roundToPx().toFloat()
                                    Rect(
                                        offset = Offset(
                                            artStart().roundToPx().toFloat(),
                                            artTop().roundToPx().toFloat(),
                                        ),
                                        size = Size(side * mediaAspect, side),
                                    )
                                }
                                val share = bannerShare()
                                val rect = if (share == 0f) card else {
                                    val banner = Rect(
                                        offset = Offset(
                                            -(playerBounds.width - boxWidthPx) / 2f,
                                            bannerTopPx.toFloat(),
                                        ),
                                        size = Size(
                                            playerBounds.width.toFloat(),
                                            heroHeightPx.toFloat(),
                                        ),
                                    )
                                    val thumbSide = with(density) { THUMB_SIZE.roundToPx().toFloat() }
                                    val thumb = Rect(Offset.Zero, Size(thumbSide * mediaAspect, thumbSide))
                                    lerpRect(card, lerpRect(banner, thumb, p()), share)
                                }
                                val placeable = measurable.measure(
                                    Constraints.fixed(rect.width.roundToInt(), rect.height.roundToInt()),
                                )
                                layout(0, 0) {
                                    placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                                }
                            }
                            .onGloballyPositioned { dismissBandTop = it.boundsInRoot().top }
                            // The paused shrink and the swipe nudge belong to the
                            // full card alone: a banner shrinking or sliding would
                            // open bare backdrop down the screen's edges.
                            .graphicsLayer {
                                val share = bannerShare()
                                val idle = artScale + (1f - artScale) * p()
                                val open = idle + (1f - idle) * share
                                scaleX = open
                                scaleY = open
                                translationX = swipeSettle.value * (1f - p()) * (1f - share)
                            }
                            // A drop shadow grounds a photo; on the flat placeholder
                            // tile there is nothing to sit behind, so only cast it
                            // once there is art — and only as a card, coming in over
                            // the second half of a collapse as the dissolve goes.
                            .graphicsLayer {
                                val shown = shownShare()
                                shadowElevation = if (artLoaded) {
                                    10.dp.toPx() * (1f - 2f * shown).coerceAtLeast(0f)
                                } else {
                                    0f
                                }
                                shape = cornerCache.cornerShape(8.dp * (1f - shown))
                                clip = artLoaded
                            }
                            // Clipped a second time, as `.shadow` and then `.clip`
                            // always did: a card's anti-aliased corners come out as
                            // they did before the banner moved in.
                            .graphicsLayer {
                                shape = cornerCache.cornerShape(8.dp * (1f - shownShare()))
                                clip = true
                                // The mask below erases part of what this layer
                                // drew, which it can only do in a buffer of its own.
                                compositingStrategy = if (shownShare() > 0f) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            // The banner dissolves into the backdrop where the card's
                            // bottom edge would have been, and firms back up into
                            // that edge as it collapses.
                            .drawWithCache {
                                val shown = shownShare()
                                val fade = if (shown > 0f) {
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Black, Color.Black.copy(alpha = 1f - shown)),
                                        startY = size.height * (1f - HERO_FADE_FRACTION),
                                        endY = size.height,
                                    )
                                } else {
                                    null
                                }
                                onDrawWithContent {
                                    drawContent()
                                    if (fade != null) drawRect(brush = fade, blendMode = BlendMode.DstIn)
                                }
                            }
                            .then(
                                if (queueOpen || lyricsOpen) {
                                    Modifier.clickable {
                                        queueOpen = false
                                        closeLyrics()
                                    }
                                } else if (currentSong != null) {
                                    Modifier.clickable { }
                                } else {
                                    Modifier
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Sleeve proper: card, banner and thumbnail in turn — see
                        // the `sleeveRect` the modifier above builds.
                        SleeveContent(
                            state = state,
                            currentSong = currentSong,
                            hiddenPercent = { p() },
                            onArtLoaded = { artLoaded = true },
                            isVideo = videoMode,
                            preview = preview,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // Se va enseguida al encoger la carátula: en miniatura no se leería.
                        if (!collapseDone) {
                            DirectorPresentation(
                                Modifier.fillMaxSize().graphicsLayer { alpha = (1f - 4f * p()).coerceIn(0f, 1f) },
                            )
                        }
                        // The swipe hint: which way a release would skip.
                        if (swipeHintShown && !collapseDone) {
                            val showNext = swipeHintNext
                            val enabled = if (showNext) state.canSkipNext else state.canSkipPrevious
                            val hintAlpha = if (enabled) 0.85f else 0.3f
                            Icon(
                                imageVector = if (showNext) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .offset { IntOffset(0, (ART_TITLE_GAP / 2).roundToPx()) }
                                    .size(16.dp)
                                    .graphicsLayer {
                                        alpha = (abs(swipeSettle.value) / swipeThreshold)
                                            .coerceIn(0f, 1f) * (1f - p()) * hintAlpha
                                    },
                            )
                        }
                    }

                    if (viewModel != null) {
                        // Los dos paneles se preparan con el reproductor ya abierto y quieto: tocar la letra o
                        // arrastrar la cola solo los enseña, en vez de componerlos en pleno recorrido.
                        val lyricsInput = remember(
                            state.lyrics, state.isPlaying, state.currentSongId, state.title, state.artist,
                            state.durationMs, state.vocalLevel, state.isVocalProcessing, state.vocalModelAvailable,
                        ) { state }
                        StagedContent(
                            visible = { lyricsOpen && collapseDone },
                            input = lyricsInput,
                            prepare = { canStagePanels && playerSettled() },
                            prepareDelayMs = PANEL_PREPARE_DELAY_MS,
                            urgent = { lyricsOpen },
                            modifier = Modifier.fillMaxSize(),
                        ) { panelState ->
                            val panelAwake = remember(playerAwake) { { lyricsOpen && playerAwake() } }
                            CompositionLocalProvider(LocalPlayerAwake provides panelAwake) {
                                val panelTrack = panelState.currentSongId
                                val modernLyricLines = remember(panelState.lyrics) { prepareModernLyricLines(panelState) }
                                val translationUi = rememberLyricsTranslation(
                                    trackId = remember(panelTrack, panelState.title) {
                                        (panelTrack?.toString() ?: panelState.title).ifBlank { "unknown" }
                                    },
                                    lines = modernLyricLines,
                                )
                                LyricsPanelSlot(
                                    lyricsOpen = lyricsOpen,
                                    collapseDone = collapseDone,
                                    panelFade = { panelFade.value },
                                    state = panelState,
                                    translationUi = translationUi,
                                    trackKey = panelTrack,
                                    onSeekToLine = seekToLyric,
                                    onToggleControls = { lyricsControlsOpenInPeriod.value = !lyricsControlsOpenInPeriod.value },
                                    onVocalLevelChange = viewModel::setVocalLevel,
                                    positionNow = viewModel::positionNowMs,
                                    modifier = Modifier.fillMaxSize().padding(top = HEADER_HEIGHT),
                                )
                            }
                        }

                        val queueInput = remember(
                            state.queue, state.currentSongIndex, state.queueTiers, state.queueSourceTitle,
                            state.autoplayEnabled, state.canUndoQueueChange, state.currentSongId, state.isPlaying,
                        ) { state }
                        StagedContent(
                            visible = { queueVisible },
                            input = queueInput,
                            prepare = { canStagePanels && playerSettled() },
                            prepareDelayMs = PANEL_PREPARE_DELAY_MS * 2,
                            urgent = { queueOpen || queueDragging },
                            modifier = Modifier.fillMaxSize(),
                        ) { panelState ->
                            val panelAwake = remember(playerAwake) { { queueVisible && playerAwake() } }
                            CompositionLocalProvider(LocalPlayerAwake provides panelAwake) {
                                InlineQueueSlot(
                                    visible = queueVisible,
                                    queueSlide = { queueSlide.floatValue },
                                    panelFade = { panelFade.value },
                                    state = panelState,
                                    viewModel = viewModel,
                                    selection = queueSelection,
                                    userPlaylists = userPlaylists,
                                    onAddSongsToPlaylist = onAddSongsToPlaylist,
                                    onCollapse = onCollapse,
                                    modifier = Modifier.fillMaxSize().padding(top = HEADER_HEIGHT),
                                )
                            }
                        }
                    }

                    // ---- Title + menu ----
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset {
                                IntOffset(
                                    x = 0,
                                    y = (regularTitleTop() - lerpDp(0.dp, (HEADER_HEIGHT - THUMB_SIZE) / 2, p())).roundToPx(),
                                )
                            }
                            .layout { measurable, constraints ->
                                val start = titleStart().roundToPx()
                                val adjusted = constraints.copy(
                                    minWidth = 0,
                                    maxWidth = (constraints.maxWidth - start).coerceAtLeast(0),
                                )
                                val placeable = measurable.measure(adjusted)
                                layout(
                                    (placeable.width + start).coerceAtMost(constraints.maxWidth),
                                    placeable.height,
                                ) { placeable.placeRelative(start, 0) }
                            }
                            .height(HEADER_HEIGHT)
                            .onGloballyPositioned { dismissBandBottom = it.boundsInRoot().bottom },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    val scale = 1f - 0.2f * p()
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                },
                        ) {
                            var titleOverflowing by remember { mutableStateOf(false) }
                            var showArtistDialog by remember { mutableStateOf(false) }
                            val songArtists = remember(currentSong, state.artist) {
                                currentSong?.artistNames?.takeIf { it.isNotEmpty() }
                                    ?: com.soundly.data.model.splitArtistNames(state.artist)
                            }
                            val scrolls = marqueeTextEnabled && !(lyricsOpen || queueOpen || queueDragging) && nearlyExpanded
                            val artistChrome = brightRowChrome()
                            val artistInk = brightRowInk()
                            SlidingSongInfo(
                                targetState = Triple(state.currentSongIndex, state.title, state.artist),
                                skipDirection = lastSkipDir,
                                dragProgressProvider = {
                                    if (abs(swipeSettle.value) > 0.5f) {
                                        (swipeSettle.value / (swipeThreshold * 1.4f)) * (1f - p())
                                    } else {
                                        0f
                                    }
                                },
                            ) { (_, title, artist) ->
                                Column {
                                    MarqueeText(
                                        text = title.ifBlank { stringResource(R.string.info_value_no_title) },
                                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                                        color = Color.White,
                                        enabled = scrolls,
                                        onOverflowChange = { titleOverflowing = it },
                                    )
                                    Box(modifier = artistChrome) {
                                        MarqueeText(
                                            text = artist.ifBlank { stringResource(R.string.info_value_unknown_artist) },
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.W500,
                                                fontSize = 20.sp,
                                            ),
                                            color = artistInk,
                                            enabled = scrolls,
                                            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                                            modifier = Modifier.clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) {
                                                when {
                                                    songArtists.size > 1 -> showArtistDialog = true
                                                    songArtists.size == 1 -> onArtistClick(com.soundly.data.model.generateArtistId(songArtists[0]))
                                                    currentSong != null -> onArtistClick(currentSong.artistId)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            if (showArtistDialog) {
                                AlertDialog(
                                    onDismissRequest = { showArtistDialog = false },
                                    confirmButton = {},
                                    dismissButton = {
                                        TextButton(onClick = { showArtistDialog = false }) { Text(stringResource(R.string.button_cancel)) }
                                    },
                                    title = { Text(stringResource(R.string.dialog_select_artist_title), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            songArtists.forEach { name ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            showArtistDialog = false
                                                            onArtistClick(com.soundly.data.model.generateArtistId(name))
                                                        }
                                                        .padding(vertical = 12.dp, horizontal = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Rounded.Person, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                                                    Spacer(Modifier.width(12.dp))
                                                    Text(name, style = MaterialTheme.typography.bodyLarge)
                                                }
                                            }
                                        }
                                    },
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(24.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        GlassDiscPair(
                            size = 36.dp,
                            spacing = 8.dp,
                            backdrop = playerBackdrop,
                            leftContent = {
                                CircleGlyph(
                                    icon = if (state.isCurrentSongFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = stringResource(if (state.isCurrentSongFavorite) R.string.cd_remove_from_favorites else R.string.cd_add_to_favorites),
                                    onClick = onToggleFavorite,
                                    active = state.isCurrentSongFavorite,
                                    size = 36.dp,
                                    frosted = false,
                                )
                            },
                            rightContent = {
                                val menuAnchor = remember { MediaMenuAnchor() }
                                Box(modifier = menuAnchor.modifier) {
                                    CircleGlyph(
                                        icon = Icons.Rounded.MoreHoriz,
                                        contentDescription = stringResource(R.string.cd_more_options),
                                        onClick = { onOpenMenu(menuAnchor.bounds()) },
                                        size = 36.dp,
                                        frosted = false,
                                    )
                                }
                            },
                        )
                    }
                } }

                // ---- Bottom: lyric strip, scrubber, transport, volume, row ----
                SlidingPlayerDeck(
                    visible = !(lyricsOpen && !lyricsControlsOpenInPeriod.value) &&
                        !(queueOpen && (!queueControlsOpen || queueSelection.active)),
                    reveal = remember { ComposeAnimatable(1f) },
                    fadeIn = { !lyricsOpen && !queueOpen && p() > 0f },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .widthIn(max = PLAYER_MAX_WIDTH)
                            .fillMaxWidth(),
                    ) {
                        if (!lyricsOpen) {
                            if (showLyricsPreview) {
                                CurrentLyricStrip(
                                    state = state,
                                    position = playhead,
                                    isPlaying = state.isPlaying && !preview,
                                    trackKey = trackKey,
                                    onClick = openLyrics,
                                    preview = preview,
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (hasLyricStrip) Modifier.height(STRIP_LINE_HEIGHT) else Modifier)
                                    .then(brightRowChrome()),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = state.lyrics.provider?.let { "Lyrics — $it" } ?: "Lyrics",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = brightRowInk(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (hasLyricStrip) Modifier else Modifier.offset(y = 6.dp).padding(vertical = 4.dp)),
                                )
                            }
                        }

                        PlayerScrubber(
                            shown = shown,
                            durationMs = state.durationMs,
                            onScrub = scrub::drag,
                            onScrubFinished = {
                                scrub.release { fraction -> onSeek((fraction * state.durationMs).toLong()) }
                            },
                            mixing = state.isMixing,
                            mixingStyleLabel = state.activeMixStyle?.label,
                            centerLabel = {
                                ModernQualityLabel(text = qualityLabel)
                            },
                        )

                        val topExtraPx = controlSpreadPx / 2
                        val bottomExtraPx = controlSpreadPx - topExtraPx
                        Spacer(
                            Modifier.layout { _, cs ->
                                val h = (8.dp.roundToPx() + topExtraPx).coerceIn(cs.minHeight, cs.maxHeight)
                                layout(0, h) {}
                            },
                        )

                        TransportRow(
                            isPlaying = state.isPlaying,
                            isLoading = state.isLoading || state.isBuffering,
                            previousEnabled = rememberCanGoBack(state, playhead),
                            nextEnabled = state.canSkipNext,
                            onPrevious = {
                                lastSkipDir = -1
                                onPrevious()
                            },
                            onPlayPause = onPlayPause,
                            onNext = {
                                lastSkipDir = 1
                                onNext()
                            },
                        )

                        Spacer(
                            Modifier.layout { _, cs ->
                                val h = (12.dp.roundToPx() + bottomExtraPx).coerceIn(cs.minHeight, cs.maxHeight)
                                layout(0, h) {}
                            },
                        )

                        VolumeRow(
                            value = { volume.level.value },
                            onValueChange = onVolumeChange,
                            onValueChangeFinished = onVolumeChangeFinished,
                        )
                        Spacer(Modifier.height(6.dp))

                        playerActions()
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        }
    }
    }
}


// ============================ The sleeve =====================================

internal fun dpMin(a: Dp, b: Dp): Dp = if (a < b) a else b

@Composable
internal fun SleeveContent(
    state: PlayerUiState,
    currentSong: Song?,
    hiddenPercent: () -> Float,
    onArtLoaded: () -> Unit = {},
    isVideo: Boolean = false,
    preview: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fallbackBitmap = remember(state.artworkBitmap) {
        state.artworkBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val hasInMemoryBitmap = fallbackBitmap != null
    // Rebuilt only when the cover changes. The sleeve recomposes on every frame
    // of the collapse, so a request assembled inline would be a new object on
    // each of those frames for an image that is already decoded.
    val request = remember(context, state.artworkUri, hasInMemoryBitmap) {
        ImageRequest.Builder(context)
            .data(state.artworkUri)
            .apply {
                if (hasInMemoryBitmap) crossfade(false) else crossfade(500)
            }
            .allowHardware(true)
            .build()
    }
    // Cuánto del clip está realmente en pantalla. La carátula fija de YT se apaga
    // con `1f - esto`, así que las dos hacen un solo cruce en vez de dos fundidos
    // independientes — que es como se veían las dos cambiando a la vez. Se
    // reinicia con la carátula, así que un tema sin clip deja la fija a la vista.
    var canvasCover by remember(state.artworkUri, currentSong?.id) { mutableFloatStateOf(0f) }
    val mediaDescription = stringResource(if (isVideo) R.string.music_video_switch_to_video else R.string.cd_album_artwork)
    Box(
        modifier = modifier.background(Color.Black.copy(alpha = 0.18f)).semantics { contentDescription = mediaDescription },
        contentAlignment = Alignment.Center,
    ) {
        // Placeholder tile. A placeholder is a card or it is nothing: the callers
        // keep it at the card's place and size, under the cover.
        Icon(
            imageVector = Icons.Rounded.Audiotrack,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    val scale = 1f - 0.5f * hiddenPercent()
                    scaleX = scale
                    scaleY = scale
                },
        )
        if (preview) {
            Image(
                painter = painterResource(R.drawable.carga),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            if (fallbackBitmap != null) {
                Image(
                    bitmap = fallbackBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - canvasCover },
                )
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { loaded ->
                    if (loaded is coil.compose.AsyncImagePainter.State.Success) onArtLoaded()
                },
                // Se apaga exactamente al ritmo del clip que va encima.
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - canvasCover },
            )
            ArtworkMotion(
                song = currentSong,
                lyrics = state.lyrics,
                position = rememberPlayhead(state),
                isPlaying = state.isPlaying,
                onCoverChanged = { canvasCover = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
