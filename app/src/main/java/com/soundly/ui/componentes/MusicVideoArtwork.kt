package com.soundly.ui.componentes

import android.view.TextureView
import android.view.ViewGroup
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.soundly.R
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.MutedVideo
import com.soundly.cloud.StreamHeaders
import com.soundly.data.model.Song
import com.soundly.player.ClientRoutingDataSource
import com.soundly.player.LyricsUiState
import com.soundly.player.PlaybackManager
import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.video.PlayingVideo
import com.soundly.player.video.VideoSyncMap
import com.soundly.player.video.YouTubeVideoSession
import com.soundly.ui.componentes.Lyrics_fullscreen.GLOW_ALPHA
import com.soundly.ui.componentes.Lyrics_fullscreen.GLOW_RADIUS_DP
import com.soundly.ui.componentes.canvas.CanvasArtworkOverlay
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricClock
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlin.math.abs

/**
 * El reproductor grande está en pantalla. Colapsado, el videoclip no se
 * decodifica: el mini reproductor no lo enseña.
 */
val LocalMusicVideoPresented = staticCompositionLocalOf<() -> Boolean> { { true } }

/** Abre el vídeo a pantalla completa. Nulo fuera del reproductor. */
val LocalOpenFullMusicVideo = staticCompositionLocalOf<(() -> Unit)?> { null }

private const val SETTLE_MS = 700L

@EntryPoint
@InstallIn(SingletonComponent::class)
private interface MusicVideoEntryPoint {
    fun cloudRepository(): CloudRepository
    fun playbackManager(): PlaybackManager
}

/**
 * Carátula animada, o el vídeo en ese mismo hueco si el estilo lo pide.
 *
 * El vídeo del hueco no lleva letra. La letra sale al tocarlo, en pantalla
 * completa. La pastilla de la esquina cambia entre las dos y se puede revertir.
 */
@Composable
fun ArtworkMotion(
    song: Song?,
    lyrics: LyricsUiState,
    position: () -> Long,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onCoverChanged: (Float) -> Unit = {},
) {
    val lyricsViewModel = hiltViewModel<LyricsViewModel>()
    val videoAllowed by lyricsViewModel.playerVideoAllowed.collectAsStateWithLifecycle()
    val musicVideoEnabled by lyricsViewModel.musicVideoEnabled.collectAsStateWithLifecycle()
    val animatedArtwork by lyricsViewModel.playerAnimatedArtwork.collectAsStateWithLifecycle()
    val presentedNow = LocalMusicVideoPresented.current
    var presented by remember { mutableStateOf(presentedNow()) }
    LaunchedEffect(presentedNow) {
        androidx.compose.runtime.snapshotFlow { presentedNow() }
            .collect { presented = it }
    }
    var canvasCover by remember(song?.id) { mutableFloatStateOf(0f) }
    var videoCover by remember(song?.id) { mutableFloatStateOf(0f) }
    val report by rememberUpdatedState(onCoverChanged)
    val openFull = LocalOpenFullMusicVideo.current
    val showVideo = presented && videoAllowed && musicVideoEnabled && song != null
    val showCanvas = presented && animatedArtwork && !showVideo
    if (!showCanvas && canvasCover != 0f) {
        canvasCover = 0f
    }
    if (!showVideo && videoCover != 0f) {
        videoCover = 0f
    }
    val effectiveCover = maxOf(if (showCanvas) canvasCover else 0f, if (showVideo) videoCover else 0f)
    androidx.compose.runtime.SideEffect {
        report(effectiveCover)
    }
    DisposableEffect(song?.id) {
        onDispose { report(0f) }
    }

    Box(modifier) {
        if (showCanvas) {
            CanvasArtworkOverlay(
                song = song,
                isPlaying = isPlaying,
                onCoverChanged = { canvasCover = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (showVideo) {
            MusicVideoLayer(
                song = song,
                lyrics = lyrics,
                position = position,
                isPlaying = isPlaying,
                play = true,
                showLyrics = false,
                settleMs = SETTLE_MS,
                onTap = openFull,
                onAvailability = {},
                onCoverChanged = { videoCover = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * El vídeo a pantalla completa, en el marco apaisado: la línea abajo, en el
 * lado de quien canta, y el resto de la letra en un panel a la derecha.
 */
@Composable
fun FullMusicVideo(
    song: Song?,
    lyrics: LyricsUiState,
    positionMs: Long,
    isPlaying: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    durationMs: Long = 0L,
    vocalLevel: Float = 1f,
    isVocalProcessing: Boolean = false,
    vocalModelAvailable: Boolean = false,
    onVocalLevelChange: (Float) -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onPlayPause: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    MusicVideoStage(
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
        modifier = modifier,
    )
}

@Composable
private fun CoverMotionChip(
    showingVideo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(
            if (showingVideo) R.string.music_video_switch_to_cover else R.string.music_video_switch_to_video,
        ),
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
internal fun MusicVideoLayer(
    song: Song,
    lyrics: LyricsUiState,
    position: () -> Long,
    isPlaying: Boolean,
    play: Boolean,
    showLyrics: Boolean,
    settleMs: Long,
    onTap: (() -> Unit)?,
    onAvailability: (Boolean) -> Unit,
    onCoverChanged: (Float) -> Unit,
    modifier: Modifier = Modifier,
    landscapeTurn: Boolean = false,
    captureBlur: Boolean = false,
    onBlurFrame: (android.graphics.Bitmap) -> Unit = {},
    /** 0: el vídeo entero. 1: llena el hueco y recorta lo que sobra. */
    pictureFill: () -> Float = { 1f },
) {
    val context = LocalContext.current
    val entry = remember {
        EntryPointAccessors.fromApplication(context, MusicVideoEntryPoint::class.java)
    }
    val cloud = remember { entry.cloudRepository() }
    val playback = remember { entry.playbackManager() }
    val lines = remember(lyrics) {
        val parsed = prepareModernLyricLines(PlayerUiState(lyrics = lyrics))
        val timed = parsed.count { it.endMs > it.startMs && it.startMs > 0L }
        if (timed >= 2) parsed else emptyList()
    }
    val clock = rememberLyricClock(key = song.id, position = position, isPlaying = isPlaying)
    var video by remember(song.id) { mutableStateOf<PlayingVideo?>(null) }
    var attempt by remember(song.id) { mutableIntStateOf(0) }
    val videoQuality by cloud.effectiveVideoQuality.collectAsStateWithLifecycle()

    val reportAvailability by rememberUpdatedState(onAvailability)
    LaunchedEffect(song.id, attempt, videoQuality) {
        if (videoQuality == null) {
            video = null
            YouTubeVideoSession.releaseImmediately()
            reportAvailability(false)
            return@LaunchedEffect
        }
        if (settleMs > 0L) delay(settleMs)
        video = lookupVideo(cloud, playback, song, forceRefresh = attempt > 0)
        reportAvailability(video != null)
    }
    DisposableEffect(song.id) {
        onDispose { reportAvailability(false) }
    }

    val current = video
    if (play && current != null && videoQuality != null) {
        ActiveVideo(
            video = current,
            reloadKey = attempt,
            clock = clock,
            audioPosition = playback::positionNowMs,
            pictureFill = pictureFill,
            isPlaying = isPlaying,
            lines = lines,
            showLyrics = showLyrics,
            onTap = onTap,
            onFailed = {
                if (attempt < 3) {
                    attempt++
                } else {
                    video = null
                    reportAvailability(false)
                }
            },
            onCoverChanged = onCoverChanged,
            landscapeTurn = landscapeTurn,
            captureBlur = captureBlur,
            onBlurFrame = onBlurFrame,
            modifier = modifier,
        )
    }
}

@Composable
private fun ActiveVideo(
    video: PlayingVideo,
    reloadKey: Int,
    clock: MutableLongState,
    audioPosition: () -> Long,
    pictureFill: () -> Float,
    isPlaying: Boolean,
    lines: List<StructuredLyricLine>,
    showLyrics: Boolean,
    onTap: (() -> Unit)?,
    onFailed: () -> Unit,
    onCoverChanged: (Float) -> Unit,
    landscapeTurn: Boolean,
    captureBlur: Boolean,
    onBlurFrame: (android.graphics.Bitmap) -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by remember(video.videoId) { mutableFloatStateOf(0f) }
    Box(modifier) {
        SyncedVideo(
            video = video,
            reloadKey = reloadKey,
            positionMs = audioPosition,
            pictureFill = pictureFill,
            isPlaying = isPlaying,
            onFailed = onFailed,
            onCoverChanged = {
                shown = it
                onCoverChanged(it)
            },
            landscapeTurn = landscapeTurn,
            captureBlur = captureBlur,
            onBlurFrame = onBlurFrame,
            modifier = Modifier.fillMaxSize(),
        )
        if (onTap != null) {
            val open = onTap
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = shown > 0.45f,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = open,
                    ),
            )
        }
        if (showLyrics && lines.isNotEmpty() && shown > 0.45f) {
            VideoLyricLine(
                lines = lines,
                clock = clock,
                onOpenLyrics = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * El videoclip oficial de [song], o nada.
 *
 * Si lo que suena ya es ese vídeo, van juntos. Si suena la versión de estudio,
 * se casan comparando los dos audios; cuando no son la misma grabación no hay
 * vídeo: mejor la carátula que un vídeo corrido.
 */
private suspend fun lookupVideo(
    cloud: CloudRepository,
    playback: PlaybackManager,
    song: Song,
    forceRefresh: Boolean,
): PlayingVideo? {
    val audioId = cloud.findVideoIdByHash(song.id) ?: youtubeIdFromPath(song.path)
    if (audioId != null && cloud.isOfficialMusicVideo(audioId)) {
        cloud.resolveMutedVideo(audioId, forceRefresh)?.toPlaying(VideoSyncMap.Identity)?.let { return it }
    }
    val officialId = cloud.findOfficialMusicVideoId(song.title, song.artist)?.takeIf { it != audioId } ?: return null
    val official = cloud.resolveMutedVideo(officialId, forceRefresh)?.takeIf { it.url != null } ?: return null
    val sync = playback.videoSyncMap(song.id, officialId) ?: return null
    return official.toPlaying(sync)
}

private fun MutedVideo.toPlaying(sync: VideoSyncMap): PlayingVideo? {
    val stream = url ?: return null
    return PlayingVideo(videoId, stream, mimeType, sync)
}

private fun youtubeIdFromPath(path: String): String? {
    val id = when {
        path.contains("v=") -> path.substringAfter("v=").substringBefore("&")
        path.contains("youtu.be/") -> path.substringAfter("youtu.be/").substringBefore("?")
        path.length == 11 && !path.startsWith("http") && !path.startsWith("content") -> path
        else -> null
    }
    return id?.takeIf { it.length == 11 }
}

/** Muestra del fotograma entero, sin el recorte de la vista: da color al ambiente y delata las franjas negras. */
private const val FRAME_SAMPLE_WIDTH = 64
private const val FRAME_SAMPLE_HEIGHT = 36

@Composable
private fun SyncedVideo(
    video: PlayingVideo,
    reloadKey: Int,
    positionMs: () -> Long,
    pictureFill: () -> Float,
    isPlaying: Boolean,
    onFailed: () -> Unit,
    onCoverChanged: (Float) -> Unit,
    landscapeTurn: Boolean,
    captureBlur: Boolean,
    onBlurFrame: (android.graphics.Bitmap) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val playing by rememberUpdatedState(isPlaying && lifecycle.isAtLeast(Lifecycle.State.STARTED))
    val readPosition by rememberUpdatedState(positionMs)
    val readFill by rememberUpdatedState(pictureFill)
    val grabBlur by rememberUpdatedState(captureBlur)
    val publishBlur by rememberUpdatedState(onBlurFrame)
    val liveBackdropSink by rememberUpdatedState(LocalLiveBackdropBitmapSink.current)

    val rendered by YouTubeVideoSession.firstFrameRendered.collectAsStateWithLifecycle()
    var texture by remember(video.videoId) { mutableStateOf<TextureView?>(null) }
    val latestOnFailed by rememberUpdatedState(onFailed)

    LaunchedEffect(video.videoId, reloadKey) {
        YouTubeVideoSession.playbackErrors.collect { failedId ->
            if (failedId == video.videoId) {
                latestOnFailed()
            }
        }
    }

    LaunchedEffect(texture, video.videoId, video.url, reloadKey) {
        val view = texture ?: return@LaunchedEffect
        if (reloadKey > 0) {
            YouTubeVideoSession.attach(
                context = context,
                textureView = view,
                video = video,
                posProvider = readPosition,
                playingProvider = { playing },
                forceReload = true,
                fill = { readFill() },
            )
        }
    }

    LaunchedEffect(texture) {
        if (texture == null) return@LaunchedEffect
        snapshotFlow { readFill() }.collect { YouTubeVideoSession.applyCropToCurrentView() }
    }

    val ownerKey = remember(video.videoId, reloadKey) { "video:${video.videoId}:$reloadKey" }

    LaunchedEffect(texture, rendered, playing, ownerKey) {
        val view = texture ?: return@LaunchedEffect
        var pausedReads = 0
        var lastPausedBucket = Long.MIN_VALUE
        while (isActive) {
            val needBackdrop = liveBackdropSink != null && rendered
            val currentBucket = readPosition() / 500L
            val pausedNeedsRefresh = !playing && (pausedReads < 4 || currentBucket != lastPausedBucket)
            if ((grabBlur || needBackdrop) && view.isAvailable && view.width >= 8 && view.height >= 8 && (playing || pausedNeedsRefresh)) {
                val targetSize = if (grabBlur) FRAME_SAMPLE_WIDTH else 24
                val targetHeight = if (grabBlur) FRAME_SAMPLE_HEIGHT else 24
                val frame = view.getBitmap(targetSize, targetHeight)
                if (frame != null) {
                    if (grabBlur) publishBlur(frame)
                    liveBackdropSink?.invoke(ownerKey, frame)
                    if (!playing) {
                        if (currentBucket != lastPausedBucket) {
                            lastPausedBucket = currentBucket
                            pausedReads = 1
                        } else {
                            pausedReads++
                        }
                    } else {
                        pausedReads = 0
                        lastPausedBucket = currentBucket
                    }
                }
                delay(if (needBackdrop) 90L else 420L)
            } else {
                delay(180L)
            }
        }
    }

    DisposableEffect(ownerKey) {
        onDispose {
            liveBackdropSink?.invoke(ownerKey, null)
            texture?.let { YouTubeVideoSession.detach(it) }
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(400, easing = FastOutSlowInEasing),
        label = "musicVideoAlpha",
    )
    val report by rememberUpdatedState(onCoverChanged)
    LaunchedEffect(alpha) { report(alpha) }
    DisposableEffect(Unit) { onDispose { report(0f) } }

    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isOpaque = false
                this.alpha = 0f
                YouTubeVideoSession.attach(
                    context = viewContext,
                    textureView = this,
                    video = video,
                    posProvider = readPosition,
                    playingProvider = { playing },
                    fill = { readFill() },
                )
            }.also { texture = it }
        },
        update = { view ->
            view.alpha = alpha
            view.isOpaque = false
            (view.parent as? android.view.ViewGroup)?.clipChildren = false
            YouTubeVideoSession.applyCropToCurrentView()
        },
        modifier = modifier,
    )
}

/**
 * La línea que se canta, abajo y del lado de quien canta. El sombreado la
 * sigue. Con los controles sube un poco; al abrir el panel se apaga, porque
 * esa misma línea ya está en la lista.
 */
@Composable
internal fun VideoLyricLine(
    lines: List<StructuredLyricLine>,
    clock: MutableLongState,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
    controls: Float = 0f,
    pane: Float = 0f,
) {
    val index by remember(lines, clock) {
        derivedStateOf { resolveActiveLine(lines, clock.longValue) }
    }
    val line = lines.getOrNull(index)?.takeIf { it.text.isNotBlank() }
    if (line != null) {
        VideoLyricBody(
            lines = lines,
            index = index,
            clock = clock,
            align = lyricAlign(line.lane),
            onOpenLyrics = onOpenLyrics,
            controls = controls,
            pane = pane,
            modifier = modifier,
        )
    }
}

private fun lyricAlign(lane: com.soundly.player.LyricLane): Alignment = when (lane) {
    com.soundly.player.LyricLane.RIGHT -> Alignment.BottomEnd
    com.soundly.player.LyricLane.CENTER, com.soundly.player.LyricLane.DUET -> Alignment.BottomCenter
    else -> Alignment.BottomStart
}

@Composable
private fun VideoLyricBody(
    lines: List<StructuredLyricLine>,
    index: Int,
    clock: MutableLongState,
    align: Alignment,
    onOpenLyrics: () -> Unit,
    controls: Float,
    pane: Float,
    modifier: Modifier = Modifier,
) {
    val shadeSide by animateFloatAsState(
        targetValue = when (align) {
            Alignment.BottomEnd -> 1f
            Alignment.BottomCenter -> 0.5f
            else -> 0f
        },
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "videoLyricShade",
    )
    val density = LocalDensity.current
    val lyricDensity = remember(density) {
        androidx.compose.ui.unit.Density(density.density, density.fontScale * 1.2f)
    }
    Box(
        modifier = modifier.drawBehind {
            val strength = (1f - pane.coerceIn(0f, 1f) * 1.6f).coerceIn(0f, 1f)
            if (strength < 0.01f) return@drawBehind
            val radius = size.width * 0.62f
            val center = Offset(size.width * shadeSide, size.height)
            // Aplastado: el sombreado sube poco y se abre hacia el lado de la línea.
            scale(
                scaleX = 1f,
                scaleY = (size.height * 0.5f / radius).coerceAtLeast(0.05f),
                pivot = center,
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.38f * strength),
                        0.45f to Color.Black.copy(alpha = 0.21f * strength),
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
        androidx.compose.runtime.CompositionLocalProvider(
            LocalDensity provides lyricDensity,
        ) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val slide = spring<IntOffset>(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessLow,
                        visibilityThreshold = IntOffset.VisibilityThreshold,
                    )
                    val fade = tween<Float>(520, easing = FastOutSlowInEasing)
                    (slideInVertically(slide) { it / 2 } + fadeIn(fade))
                        .togetherWith(slideOutVertically(slide) { -it / 2 } + fadeOut(fade))
                        .using(SizeTransform(clip = false))
                },
                modifier = Modifier
                    .align(align)
                    .fillMaxWidth(0.58f)
                    .padding(start = 12.dp, end = 18.dp, bottom = 8.dp)
                    .graphicsLayer {
                        translationY = -54.dp.toPx() * controls * (1f - pane)
                        alpha = (1f - 0.45f * controls) * (1f - pane.coerceIn(0f, 1f))
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenLyrics,
                    ),
                label = "videoLyricLine",
            ) { current ->
                val row = lines.getOrNull(current) ?: return@AnimatedContent
                val blur by transition.animateFloat(
                    transitionSpec = { tween(520, easing = FastOutSlowInEasing) },
                    label = "videoLyricBlur",
                ) { if (it == EnterExitState.Visible) 0f else 1f }
                SweptLyricLine(
                    line = row,
                    clock = clock,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    dimAlpha = 0.45f,
                    glowAlpha = GLOW_ALPHA,
                    glowRadius = GLOW_RADIUS_DP,
                    glowRoom = 8.dp,
                    feather = true,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                val radius = blur * 12.dp.toPx()
                                renderEffect = if (radius > 0.5f) {
                                    BlurEffect(radius, radius, TileMode.Clamp)
                                } else {
                                    null
                                }
                            }
                        },
                )
            }
        }
    }
}
