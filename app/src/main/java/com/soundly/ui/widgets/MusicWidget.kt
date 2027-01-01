package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/**
 * Flagship Now Playing widget modeled authentically after Soundly's ModernPlayerBackdrop
 * and ModernPlayerControls:
 * - 4x4 flipped+rotated artwork mesh (no fake brand pill clutter)
 * - Real user ArtworkShape cover clipping
 * - Elapsed / -remaining timestamps (ScrubberTimestampsRow)
 * - Giant naked borderless ⏮ ⏸ ⏭ transport icons (no white circle behind Play/Pause)
 */
@UnstableApi
class MusicWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    companion object {
        val KEY_TITLE = WidgetStateKeys.TITLE
        val KEY_ARTIST = WidgetStateKeys.ARTIST
        val KEY_IS_PLAYING = WidgetStateKeys.IS_PLAYING
        val KEY_POSITION = WidgetStateKeys.POSITION
        val KEY_DURATION = WidgetStateKeys.DURATION
        val KEY_IS_FAVORITE = WidgetStateKeys.IS_FAVORITE
        val KEY_BG_COLOR = WidgetStateKeys.BG_COLOR
        val KEY_REVISION = WidgetStateKeys.REVISION
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            val uiState = mergePlayerStateWithPrefs(live, prefs)
            MusicWidgetContent(context, uiState, session)
        }
    }

    @Composable
    private fun MusicWidgetContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val isStrip = size.height < 126.dp
        val isSquare = !isStrip && size.width < 235.dp
        val isTall = size.height >= 250.dp && size.width >= 220.dp

        val style = if (isSquare) WidgetBackdropStyle.PLAYER_HERO else WidgetBackdropStyle.PLAYER_MESH
        val tokens = WidgetArtRenderer.tokensFor(uiState.currentBackgroundColor, style, uiState.artworkBitmap, session)

        WidgetCardFrame(
            cacheTag = "now3",
            cornerRadiusDp = 28.dp,
            baseColor = uiState.currentBackgroundColor,
            artwork = uiState.artworkBitmap,
            style = style,
            isDark = true,
            paddingDp = if (isStrip) 12.dp else 18.dp,
        ) {
            when {
                isStrip -> StripLayout(context, uiState, session, tokens)
                isSquare -> SquarePosterLayout(context, uiState, tokens)
                isTall -> TallQueueLayout(context, uiState, session, tokens)
                else -> WideFlagshipLayout(context, uiState, session, tokens)
            }
        }
    }

    @Composable
    private fun StripLayout(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        tokens: WidgetThemeTokens,
    ) {
        val artBmp = WidgetArtRenderer.renderShapedArtwork(uiState.artworkBitmap, 136, session.artworkShape, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(artBmp),
                contentDescription = context.getString(R.string.cd_artwork),
                modifier = GlanceModifier.size(54.dp).clickable(openPlayer),
                contentScale = ContentScale.Fit,
            )
            Spacer(GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight().clickable(openPlayer)) {
                Text(
                    text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(1.dp))
                Text(
                    text = uiState.artist.ifBlank { context.getString(R.string.widget_ready_to_play) },
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(6.dp))
                WidgetThinScrubber(
                    positionMs = uiState.positionMs,
                    durationMs = uiState.durationMs,
                    tokens = tokens,
                    showTimestamps = false,
                    barWidthPx = 220,
                    barHeightPx = 6,
                    barHeightDp = 3.dp,
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            WidgetRingPlayButton(
                context = context,
                isPlaying = uiState.isPlaying,
                positionMs = uiState.positionMs,
                durationMs = uiState.durationMs,
                tokens = tokens,
                onClick = actionRunCallback<PlayPauseAction>(),
                sizeDp = 42.dp,
            )
            Spacer(GlanceModifier.width(2.dp))
            WidgetIconButton(
                iconRes = R.drawable.ic_skip_next_rounded,
                contentDescription = context.getString(R.string.cd_next),
                tint = tokens.primaryText,
                onClick = actionRunCallback<NextAction>(),
                buttonSize = 36.dp,
                iconSize = 24.dp,
            )
        }
    }

    @Composable
    private fun SquarePosterLayout(
        context: Context,
        uiState: PlayerUiState,
        tokens: WidgetThemeTokens,
    ) {
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(GlanceModifier.defaultWeight())
                WidgetIconButton(
                    iconRes = if (uiState.isCurrentSongFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                    contentDescription = context.getString(R.string.cd_favorite),
                    tint = if (uiState.isCurrentSongFavorite) tokens.accentColor else tokens.primaryText,
                    onClick = actionRunCallback<ToggleFavoriteAction>(),
                    buttonSize = 32.dp,
                    iconSize = 18.dp,
                    backgroundColor = tokens.pillFill,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            Column(modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer)) {
                Text(
                    text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            WidgetThinScrubber(
                positionMs = uiState.positionMs,
                durationMs = uiState.durationMs,
                tokens = tokens,
                showTimestamps = false,
                barWidthPx = 200,
                barHeightPx = 8,
                barHeightDp = 4.dp,
            )
            Spacer(GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WidgetIconButton(
                    iconRes = R.drawable.ic_skip_previous_rounded,
                    contentDescription = context.getString(R.string.cd_previous),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<PreviousAction>(),
                    buttonSize = 38.dp,
                    iconSize = 26.dp,
                )
                Spacer(GlanceModifier.width(12.dp))
                WidgetIconButton(
                    iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                    contentDescription = context.getString(R.string.widget_play_pause_cd),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<PlayPauseAction>(),
                    buttonSize = 44.dp,
                    iconSize = 34.dp,
                )
                Spacer(GlanceModifier.width(12.dp))
                WidgetIconButton(
                    iconRes = R.drawable.ic_skip_next_rounded,
                    contentDescription = context.getString(R.string.cd_next),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<NextAction>(),
                    buttonSize = 38.dp,
                    iconSize = 26.dp,
                )
            }
        }
    }

    @Composable
    private fun WideFlagshipLayout(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        tokens: WidgetThemeTokens,
    ) {
        val artBmp = WidgetArtRenderer.renderShapedArtwork(uiState.artworkBitmap, 216, session.artworkShape, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Clean Soundly Player header: cover + left-aligned title/artist + right translucent ♡ (no fake brand pill!)
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(artBmp),
                    contentDescription = context.getString(R.string.cd_artwork),
                    modifier = GlanceModifier.size(82.dp).clickable(openPlayer),
                    contentScale = ContentScale.Fit,
                )
                Spacer(GlanceModifier.width(14.dp))
                Column(modifier = GlanceModifier.defaultWeight().clickable(openPlayer)) {
                    Text(
                        text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                        style = TextStyle(
                            color = ColorProvider(tokens.primaryText),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                        style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 13.sp),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                WidgetIconButton(
                    iconRes = if (uiState.isCurrentSongFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                    contentDescription = context.getString(R.string.cd_favorite),
                    tint = if (uiState.isCurrentSongFavorite) tokens.accentColor else tokens.primaryText,
                    onClick = actionRunCallback<ToggleFavoriteAction>(),
                    buttonSize = 36.dp,
                    iconSize = 19.dp,
                    backgroundColor = tokens.pillFill,
                )
            }

            Spacer(GlanceModifier.defaultWeight())

            // Exact ModernPlayerControls ScrubberTimestampsRow (elapsed left, -remaining right)
            WidgetThinScrubber(
                positionMs = uiState.positionMs,
                durationMs = uiState.durationMs,
                tokens = tokens,
                showTimestamps = true,
                barWidthPx = 340,
                barHeightPx = 12,
                barHeightDp = 5.dp,
            )

            Spacer(GlanceModifier.height(8.dp))

            // Exact Player.png naked borderless transport controls (no white circle behind Play/Pause!)
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WidgetIconButton(
                    iconRes = R.drawable.ic_shuffle,
                    contentDescription = context.getString(R.string.cd_shuffle),
                    tint = if (uiState.isShuffleEnabled) tokens.primaryText else tokens.mutedText,
                    onClick = actionRunCallback<ToggleShuffleAction>(),
                    buttonSize = 34.dp,
                    iconSize = 19.dp,
                    backgroundColor = if (uiState.isShuffleEnabled) tokens.pillFill else null,
                )
                Spacer(GlanceModifier.defaultWeight())
                WidgetIconButton(
                    iconRes = R.drawable.ic_skip_previous_rounded,
                    contentDescription = context.getString(R.string.cd_previous),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<PreviousAction>(),
                    buttonSize = 44.dp,
                    iconSize = 32.dp,
                )
                Spacer(GlanceModifier.width(18.dp))
                WidgetIconButton(
                    iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                    contentDescription = context.getString(R.string.widget_play_pause_cd),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<PlayPauseAction>(),
                    buttonSize = 48.dp,
                    iconSize = 38.dp,
                )
                Spacer(GlanceModifier.width(18.dp))
                WidgetIconButton(
                    iconRes = R.drawable.ic_skip_next_rounded,
                    contentDescription = context.getString(R.string.cd_next),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<NextAction>(),
                    buttonSize = 44.dp,
                    iconSize = 32.dp,
                )
                Spacer(GlanceModifier.defaultWeight())
                WidgetRepeatIconButton(
                    context = context,
                    repeatMode = uiState.repeatMode,
                    tokens = tokens,
                    onClick = actionRunCallback<CycleRepeatAction>(),
                    buttonSize = 34.dp,
                    iconSize = 19.dp,
                )
            }
        }
    }

    @Composable
    private fun TallQueueLayout(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        tokens: WidgetThemeTokens,
    ) {
        val nextSongs = if (uiState.queue.isNotEmpty()) {
            val start = (uiState.currentSongIndex + 1).coerceAtLeast(0)
            uiState.queue.drop(start).take(6)
        } else emptyList()
        val artBmp = WidgetArtRenderer.renderShapedArtwork(uiState.artworkBitmap, 160, session.artworkShape, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(artBmp),
                    contentDescription = context.getString(R.string.cd_artwork),
                    modifier = GlanceModifier.size(68.dp).clickable(openPlayer),
                    contentScale = ContentScale.Fit,
                )
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.defaultWeight().clickable(openPlayer)) {
                    Text(
                        text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                        style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 17.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(
                        text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                        style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WidgetIconButton(
                            iconRes = R.drawable.ic_skip_previous_rounded,
                            contentDescription = context.getString(R.string.cd_previous),
                            tint = tokens.primaryText,
                            onClick = actionRunCallback<PreviousAction>(),
                            buttonSize = 34.dp,
                            iconSize = 24.dp,
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        WidgetIconButton(
                            iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                            contentDescription = context.getString(R.string.widget_play_pause_cd),
                            tint = tokens.primaryText,
                            onClick = actionRunCallback<PlayPauseAction>(),
                            buttonSize = 38.dp,
                            iconSize = 28.dp,
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        WidgetIconButton(
                            iconRes = R.drawable.ic_skip_next_rounded,
                            contentDescription = context.getString(R.string.cd_next),
                            tint = tokens.primaryText,
                            onClick = actionRunCallback<NextAction>(),
                            buttonSize = 34.dp,
                            iconSize = 24.dp,
                        )
                    }
                }
            }
            Spacer(GlanceModifier.height(10.dp))
            WidgetThinScrubber(
                positionMs = uiState.positionMs,
                durationMs = uiState.durationMs,
                tokens = tokens,
                showTimestamps = true,
                barWidthPx = 320,
                barHeightPx = 10,
                barHeightDp = 4.dp,
            )
            Spacer(GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth().clickable(WidgetLaunchRequests.action(context, WidgetDestination.Queue)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = context.getString(R.string.widget_up_next),
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                if (nextSongs.isNotEmpty()) {
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = nextSongs.size.toString(),
                        style = TextStyle(color = ColorProvider(tokens.mutedText), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                WidgetIconButton(
                    iconRes = R.drawable.ic_widget_queue,
                    contentDescription = context.getString(R.string.widget_up_next),
                    tint = tokens.secondaryText,
                    onClick = WidgetLaunchRequests.action(context, WidgetDestination.Queue),
                    buttonSize = 26.dp,
                    iconSize = 16.dp,
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            if (nextSongs.isEmpty()) {
                Box(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = context.getString(R.string.widget_queue_empty),
                        style = TextStyle(color = ColorProvider(tokens.mutedText), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                    itemsIndexed(nextSongs) { _, song ->
                        QueueRowItem(context, song, uiState.queueArtworks[song.id], tokens)
                    }
                }
            }
        }
    }

    @Composable
    private fun QueueRowItem(
        context: Context,
        song: Song,
        artwork: Bitmap?,
        tokens: WidgetThemeTokens,
    ) {
        val thumbBmp = WidgetArtRenderer.renderRoundedArtwork(artwork, 104, 20f, context)
        WidgetSoundlyTrackRow(
            title = song.title,
            artist = song.artist,
            artworkBmp = thumbBmp,
            tokens = tokens,
            onClick = actionRunCallback<PlaySongAction>(
                actionParametersOf(PlaySongAction.KEY_SONG_ID to song.id)
            ),
            thumbSize = 38.dp,
        )
    }
}
