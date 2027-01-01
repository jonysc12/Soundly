package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import com.soundly.player.LyricsRequestEffect
import com.soundly.ui.theme.rememberSoundlyBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import com.soundly.data.repository.LyricsStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.soundly.R
import com.soundly.feature.library.components.MediaMenuAnchor
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.min
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.ai.DirectorPresentation

/**
 * The widest the two columns are allowed to get between them, centred in
 * whatever is left over.
 */
private val LANDSCAPE_PLAYER_MAX_WIDTH_X = 1100.dp

/**
 * Below this height the landscape player tightens its right column — smaller
 * transport, shorter gaps — so a phone on its side fits everything.
 */
private val LANDSCAPE_COMPACT_HEIGHT = 440.dp

/** Side margin of the landscape player's sleeve column on a phone-height window. */
private val LANDSCAPE_GUTTER_COMPACT = 20.dp

/** How the right column hands over between the player, the lyrics and the queue. */
private const val LANDSCAPE_PANE_FADE_IN_MS = 220
private const val LANDSCAPE_PANE_FADE_IN_DELAY_MS = 90
private const val LANDSCAPE_PANE_FADE_OUT_MS = 140

/** Which of its three things the player's content column is showing. */
internal enum class PlayerPane { Main, Lyrics, Queue }

/** The landscape sleeve's corner radius, at rest. */
internal val LANDSCAPE_ART_CORNER = 10.dp

/** Room above the landscape columns for the sheet's drag handle. */
private val LANDSCAPE_HANDLE_STRIP = 24.dp

/**
 * The landscape player: two columns, BitChord LandscapePlayerLayout. The left
 * one is the same in every state: the sleeve, and under it the lyrics/output/
 * queue row. The right one is that one thing: credits and transport, the lyric
 * sheet or the queue.
 */
@Composable
internal fun LandscapePlayerBody(
    state: PlayerUiState,
    currentSong: Song?,
    windowWidth: Dp,
    windowHeight: Dp,
    isPlaying: Boolean,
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
    onJumpToQueueIndex: (Int) -> Unit = {},
    onRemoveQueueItem: (Int) -> Unit = {},
    onRemoveQueueItems: (List<Int>) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearUserQueue: () -> Unit = {},
    onQueueTrack: (Int, Boolean) -> Unit = { _, _ -> },
    onQueueTracks: (List<Int>, Boolean) -> Unit = { _, _ -> },
    onUndoQueueChange: () -> Unit = {},
    onDismissQueueUndo: () -> Unit = {},
    userPlaylists: List<Playlist> = emptyList(),
    onAddSongsToPlaylist: (String, List<Song>) -> Unit = { _, _ -> },
    onOpenMenu: (Rect?) -> Unit,
    onOpenOutput: () -> Unit,
    hasLyrics: Boolean,
    onSeekToLyricLine: (Long) -> Unit,
    onArtistClick: (Long) -> Unit = {},
    vocalLevel: Float = 1f,
    isVocalProcessing: Boolean = false,
    vocalModelAvailable: Boolean = false,
    onVocalLevelChange: (Float) -> Unit = {},
    videoAllowed: Boolean = true,
    musicVideoEnabled: Boolean = false,
    animatedArtwork: Boolean = true,
    onToggleMusicVideo: (Boolean) -> Unit = {},
    lyricsStyle: LyricsStyle = LyricsStyle.STANDARD,
    marqueeTextEnabled: Boolean = false,
    showLyricsPreview: Boolean = true,
    positionNow: (() -> Long)? = null,
    qualityLabel: String?,
    deviceName: String,
    deviceIcon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val playhead = rememberPlayhead(state)
    var pane by remember { mutableStateOf(PlayerPane.Main) }
    val modernLyricLines = remember(state.lyrics) { prepareModernLyricLines(state) }
    val translationUi = rememberLyricsTranslation(
        trackId = remember(state.currentSongId, state.title, state.artist) {
            (state.currentSongId?.toString() ?: "${state.title}_${state.artist}").ifBlank { "unknown" }
        },
        lines = modernLyricLines,
    )
    val toggleLyrics: () -> Unit = {
        pane = if (pane == PlayerPane.Lyrics) PlayerPane.Main else PlayerPane.Lyrics
    }
    LyricsRequestEffect { pane = PlayerPane.Lyrics }
    val toggleQueue: () -> Unit = {
        pane = if (pane == PlayerPane.Queue) PlayerPane.Main else PlayerPane.Queue
    }

    val isCanvasLyricsOpen = pane == PlayerPane.Lyrics &&
        (lyricsStyle == LyricsStyle.MOCHI_WRITING || lyricsStyle == LyricsStyle.CONSTELLATION) &&
        hasLyrics

    val playerBackdrop = rememberSoundlyBackdrop(background = Color(0xFF0D0D0F))
    val songBackdropKey = remember(state.currentSongId, state.artworkUri, state.title) {
        Triple(state.currentSongId, state.artworkUri, state.title)
    }
    val liveBackdrop = remember(songBackdropKey) { LiveBackdropController() }
    val videoModeActive = videoAllowed && musicVideoEnabled && currentSong != null
    liveBackdrop.updateMode(videoMode = videoModeActive, animatedArtwork = animatedArtwork)
    val liveBackdropFrame = liveBackdrop.frame

    CompositionLocalProvider(
        LocalLiveBackdropBitmapSink provides liveBackdrop::submit,
        LocalPlayerChrome provides true,
        LocalChromeSoftened provides (liveBackdropFrame != null),
        LocalPlayerMochiBackdrop provides playerBackdrop,
    ) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(playerBackdrop),
        ) {
            if (liveBackdropFrame != null) {
                FullArtworkBackdrop(
                    artworkUri = state.artworkUri,
                    modifier = Modifier.fillMaxSize(),
                    artworkBitmap = state.artworkBitmap,
                    liveFrame = liveBackdropFrame,
                    liveRevision = liveBackdrop.revision,
                    songKey = songBackdropKey,
                )
            } else {
                FullArtworkBlurBackdrop(
                    artworkUri = state.artworkUri,
                    artworkBitmap = state.artworkBitmap,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter,
        ) {
            val compact = maxHeight < LANDSCAPE_COMPACT_HEIGHT
            val gutter: Dp = if (compact) LANDSCAPE_GUTTER_COMPACT else PLAYER_GUTTER

            Row(
                modifier = Modifier
                    .widthIn(max = LANDSCAPE_PLAYER_MAX_WIDTH_X)
                    .fillMaxSize()
                    .padding(
                        top = LANDSCAPE_HANDLE_STRIP,
                        bottom = if (compact) 8.dp else 20.dp,
                    ),
            ) {
                // ---- Left column: the sleeve and the actions row ----
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = gutter),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val videoMode = videoAllowed && musicVideoEnabled && currentSong != null
                        val aspect = if (videoMode) MODERN_VIDEO_ASPECT else 1f
                        val artHeight = dpMin(maxWidth / aspect, maxHeight)
                        val coverScale = animateFloatAsState(
                            targetValue = if (isPlaying || videoMode) 1f else 0.86f,
                            animationSpec = tween(500, easing = LandscapeArtworkScaleEasing),
                            label = "landscapeCover",
                        )
                        val artShape = androidx.compose.foundation.shape.RoundedCornerShape(LANDSCAPE_ART_CORNER)
                        SleeveContent(
                            state = state,
                            currentSong = currentSong,
                            hiddenPercent = { 0f },
                            isVideo = videoMode,
                            modifier = Modifier
                                .size(width = artHeight * aspect, height = artHeight)
                                .graphicsLayer { scaleX = coverScale.value; scaleY = coverScale.value }
                                .shadow(elevation = 10.dp, shape = artShape, clip = false)
                                .clip(artShape),
                        )
                        DirectorPresentation(
                            Modifier
                                .size(width = artHeight * aspect, height = artHeight)
                                .graphicsLayer { scaleX = coverScale.value; scaleY = coverScale.value }
                                .clip(artShape),
                        )
                    }
                    Spacer(Modifier.height(if (compact) 12.dp else 24.dp))
                    PlayerActionRow(
                        lyricsOpen = pane == PlayerPane.Lyrics,
                        queueOpen = pane == PlayerPane.Queue,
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
                    if (minOf(windowWidth, windowHeight) >= 600.dp) {
                        ModernOutputFooter(deviceName, deviceIcon, onOpenOutput)
                    }
                }

                // ---- Right column: the pane ----
                AnimatedContent(
                    targetState = pane,
                    transitionSpec = {
                        fadeIn(
                            tween(LANDSCAPE_PANE_FADE_IN_MS, delayMillis = LANDSCAPE_PANE_FADE_IN_DELAY_MS),
                        ) togetherWith fadeOut(tween(LANDSCAPE_PANE_FADE_OUT_MS))
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    label = "landscapePane",
                ) { shown ->
                    when (shown) {
                        PlayerPane.Main -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = gutter),
                            contentAlignment = Alignment.Center,
                        ) {
                            LandscapeMainPane(
                                compact = compact,
                                caption = modernPlaybackOrigin(state.queueSourceTitle, currentSong?.album),
                                onOpenOrigin = if (state.queueSourceTitle.isNullOrBlank()) onCollapse else toggleQueue,
                                credits = {
                                    LandscapeCredits(
                                        state = state,
                                        currentSong = currentSong,
                                        marqueeTextEnabled = marqueeTextEnabled,
                                        onToggleLike = onToggleFavorite,
                                        onOpenMenu = onOpenMenu,
                                        onArtistClick = onArtistClick,
                                    )
                                },
                                lyricStrip = if (showLyricsPreview && hasTimedLyricStrip(state)) {
                                    {
                                        CurrentLyricStrip(
                                            state = state,
                                            position = playhead,
                                            isPlaying = isPlaying,
                                            trackKey = state.currentSongId,
                                            onClick = toggleLyrics,
                                            compact = compact,
                                        )
                                    }
                                } else {
                                    null
                                },
                                scrubber = {
                                    PlayerScrubber(
                                        shown = { playheadFraction(playhead(), state.durationMs) },
                                        durationMs = state.durationMs,
                                        onScrub = { fraction -> onSeek((fraction * state.durationMs).toLong()) },
                                        onScrubFinished = {},
                                        mixing = state.isMixing,
                                        mixingStyleLabel = state.activeMixStyle?.label,
                                        centerLabel = { ModernQualityLabel(text = qualityLabel) },
                                    )
                                },
                                transport = {
                                    TransportRow(
                                        isPlaying = isPlaying,
                                        isLoading = state.isLoading || state.isBuffering,
                                        previousEnabled = rememberCanGoBack(state, playhead),
                                        nextEnabled = state.canSkipNext,
                                        onPrevious = onPrevious,
                                        onPlayPause = onPlayPause,
                                        onNext = onNext,
                                        compact = compact,
                                    )
                                },
                                volume = {
                                    VolumeRow(
                                        value = { volume.level.value },
                                        onValueChange = onVolumeChange,
                                        onValueChangeFinished = onVolumeChangeFinished,
                                    )
                                },
                            )
                        }
                        PlayerPane.Lyrics -> Box(
                            Modifier
                                .fillMaxSize()
                                .then(if (isCanvasLyricsOpen) Modifier else Modifier.padding(horizontal = PLAYER_GUTTER)),
                        ) {
                            LyricsPanel(
                                state = state,
                                subLines = translationUi.subLines,
                                position = playhead,
                                isPlaying = isPlaying,
                                onSeekToLine = onSeekToLyricLine,
                                trackKey = state.currentSongId,
                                translateCurrentLineOnly = translationUi.translateCurrentLineOnly,
                                allowTranslation = translationUi.translationEnabled,
                                positionNow = positionNow,
                                active = true,
                                fullBleed = false,
                                modifier = Modifier.fillMaxSize(),
                            )

                            val showTranslationButton = hasLyrics && translationUi.translationEnabled
                            if (showTranslationButton || vocalModelAvailable) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 16.dp, bottom = 12.dp),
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
                                    if (vocalModelAvailable) {
                                        VocalControlButton(
                                            vocalLevel = vocalLevel,
                                            onVocalLevelChange = onVocalLevelChange,
                                            isProcessing = isVocalProcessing,
                                            tint = LocalPlayerTint.current,
                                        )
                                    }
                                }
                            }
                        }
                        PlayerPane.Queue -> Box(
                            Modifier
                                .fillMaxSize(),
                        ) {
                            InlineQueue(
                                queue = state.queue,
                                currentIndex = state.currentSongIndex,
                                tiers = state.queueTiers,
                                queueSourceTitle = state.queueSourceTitle,
                                autoplayEnabled = autoplayEnabled,
                                onToggleAutoplay = onToggleAutoplay,
                                onJumpTo = onJumpToQueueIndex,
                                onRemove = onRemoveQueueItem,
                                onRemoveMultiple = onRemoveQueueItems,
                                onMove = onMoveQueueItem,
                                onClear = onClearUserQueue,
                                onQueueTrack = onQueueTrack,
                                onQueueTracks = onQueueTracks,
                                canUndo = state.canUndoQueueChange,
                                onUndo = onUndoQueueChange,
                                onDismissUndo = onDismissQueueUndo,
                                userPlaylists = userPlaylists,
                                onAddSongsToPlaylist = onAddSongsToPlaylist,
                                bleedParentGutter = false,
                                gutter = gutter,
                                bottomPadding = 12.dp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            // The sheet handle.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 8.dp)
                    .width(38.dp)
                    .height(5.dp)
                    .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                    .clip(RoundedCornerShape(3.dp))
                    .vibrantChrome(true)
                    .background(chromeWhite(0.75f)),
            )
        }
    }
    }
}

private val LandscapeArtworkScaleEasing = CubicBezierEasing(0.215f, 0.61f, 0.355f, 1f)



/**
 * The landscape player's right column in its main state: where the session
 * came from, the credits, the current line, the scrubber, the transport and
 * the volume bar — centred in the column.
 */
@Composable
private fun LandscapeMainPane(
    compact: Boolean,
    caption: String,
    onOpenOrigin: () -> Unit,
    credits: @Composable () -> Unit,
    lyricStrip: (@Composable () -> Unit)?,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    volume: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = PLAYER_MAX_WIDTH)
            .fillMaxWidth(),
    ) {
        PlaybackOriginCaption(
            text = caption,
            onClick = onOpenOrigin,
            textAlign = TextAlign.Start,
            contentPadding = PaddingValues(vertical = 2.dp),
        )
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        credits()
        if (lyricStrip != null) {
            Spacer(Modifier.height(if (compact) 2.dp else 10.dp))
            lyricStrip()
        } else {
            Spacer(Modifier.height(if (compact) 6.dp else 16.dp))
        }
        scrubber()
        Spacer(Modifier.height(if (compact) 0.dp else 8.dp))
        transport()
        if (volume != null) {
            Spacer(Modifier.height(if (compact) 0.dp else 12.dp))
            volume()
        }
    }
}

/** Title, artist, like and the three-dot menu, for the landscape player. */
@Composable
private fun LandscapeCredits(
    state: PlayerUiState,
    currentSong: Song?,
    marqueeTextEnabled: Boolean,
    onToggleLike: () -> Unit,
    onOpenMenu: (Rect?) -> Unit,
    onArtistClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val songArtists = remember(currentSong, state.artist) {
        currentSong?.artistNames?.takeIf { it.isNotEmpty() }
            ?: com.soundly.data.model.splitArtistNames(state.artist)
    }
    val artistChrome = brightRowChrome()
    val artistInk = brightRowInk()
    val playerBackdrop = LocalPlayerMochiBackdrop.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            var titleOverflowing by remember { mutableStateOf(false) }
            MarqueeText(
                text = state.title.ifBlank { stringResource(R.string.info_value_no_title) },
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                enabled = marqueeTextEnabled,
                onOverflowChange = { titleOverflowing = it },
            )
            Spacer(Modifier.height(2.dp))
            Box(modifier = artistChrome) {
                MarqueeText(
                    text = state.artist.ifBlank { stringResource(R.string.info_value_unknown_artist) },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = androidx.compose.ui.text.font.FontWeight.W500,
                    ),
                    color = artistInk,
                    enabled = marqueeTextEnabled,
                    startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        when {
                            songArtists.isNotEmpty() -> onArtistClick(com.soundly.data.model.generateArtistId(songArtists[0]))
                            currentSong != null -> onArtistClick(currentSong.artistId)
                        }
                    },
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
                    onClick = onToggleLike,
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
}
