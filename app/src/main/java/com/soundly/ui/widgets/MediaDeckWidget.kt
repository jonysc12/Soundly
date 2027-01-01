package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/**
 * Full-bleed Hero Media Deck modeled verbatim after Soundly's Player.png:
 * sharp artwork melting downward into rich extracted color, translucent top-right action circles,
 * elapsed / -remaining scrubber, and giant naked borderless ⏮ ⏸ ⏭ icons.
 */
@UnstableApi
class MediaDeckWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            val uiState = mergePlayerStateWithPrefs(live, prefs)
            MediaDeckContent(context, uiState, session)
        }
    }

    @Composable
    private fun MediaDeckContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val isSquare = size.width < 235.dp
        val isLarge = size.height >= 240.dp
        val tokens = WidgetArtRenderer.tokensFor(
            uiState.currentBackgroundColor,
            WidgetBackdropStyle.PLAYER_HERO,
            uiState.artworkBitmap,
            session,
        )
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        WidgetCardFrame(
            cacheTag = "deck3",
            cornerRadiusDp = 28.dp,
            baseColor = uiState.currentBackgroundColor,
            artwork = uiState.artworkBitmap,
            style = WidgetBackdropStyle.PLAYER_HERO,
            isDark = true,
            paddingDp = 18.dp,
        ) {
            Column(modifier = GlanceModifier.fillMaxSize()) {
                // Clean open top area over sharp artwork with only translucent Queue & ♡ circles
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(GlanceModifier.defaultWeight())
                    if (!isSquare) {
                        WidgetIconButton(
                            iconRes = R.drawable.ic_widget_queue,
                            contentDescription = context.getString(R.string.widget_up_next),
                            tint = tokens.primaryText,
                            onClick = WidgetLaunchRequests.action(context, WidgetDestination.Queue),
                            buttonSize = 34.dp,
                            iconSize = 18.dp,
                            backgroundColor = tokens.pillFill,
                        )
                        Spacer(GlanceModifier.width(8.dp))
                    }
                    WidgetIconButton(
                        iconRes = if (uiState.isCurrentSongFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                        contentDescription = context.getString(R.string.cd_favorite),
                        tint = if (uiState.isCurrentSongFavorite) tokens.accentColor else tokens.primaryText,
                        onClick = actionRunCallback<ToggleFavoriteAction>(),
                        buttonSize = 34.dp,
                        iconSize = 18.dp,
                        backgroundColor = tokens.pillFill,
                    )
                }

                Spacer(GlanceModifier.defaultWeight())

                Column(modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer)) {
                    Text(
                        text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                        style = TextStyle(
                            color = ColorProvider(tokens.primaryText),
                            fontSize = if (isLarge) 24.sp else if (isSquare) 16.sp else 21.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(1.dp))
                    Text(
                        text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                        style = TextStyle(
                            color = ColorProvider(tokens.secondaryText),
                            fontSize = if (isSquare) 12.sp else 14.sp,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(GlanceModifier.height(if (isLarge) 12.dp else 9.dp))

                WidgetThinScrubber(
                    positionMs = uiState.positionMs,
                    durationMs = uiState.durationMs,
                    tokens = tokens,
                    showTimestamps = !isSquare,
                    barWidthPx = 340,
                    barHeightPx = if (isLarge) 14 else 12,
                    barHeightDp = if (isLarge) 6.dp else 5.dp,
                )

                Spacer(GlanceModifier.height(if (isLarge) 12.dp else 8.dp))

                // Naked borderless transport row matching Player.png verbatim
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!isSquare) {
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
                    }
                    WidgetIconButton(
                        iconRes = R.drawable.ic_skip_previous_rounded,
                        contentDescription = context.getString(R.string.cd_previous),
                        tint = tokens.primaryText,
                        onClick = actionRunCallback<PreviousAction>(),
                        buttonSize = 44.dp,
                        iconSize = if (isSquare) 26.dp else 32.dp,
                    )
                    Spacer(GlanceModifier.width(if (isSquare) 10.dp else 18.dp))
                    WidgetIconButton(
                        iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                        contentDescription = context.getString(R.string.widget_play_pause_cd),
                        tint = tokens.primaryText,
                        onClick = actionRunCallback<PlayPauseAction>(),
                        buttonSize = if (isLarge) 52.dp else 46.dp,
                        iconSize = if (isLarge) 42.dp else if (isSquare) 32.dp else 38.dp,
                    )
                    Spacer(GlanceModifier.width(if (isSquare) 10.dp else 18.dp))
                    WidgetIconButton(
                        iconRes = R.drawable.ic_skip_next_rounded,
                        contentDescription = context.getString(R.string.cd_next),
                        tint = tokens.primaryText,
                        onClick = actionRunCallback<NextAction>(),
                        buttonSize = 44.dp,
                        iconSize = if (isSquare) 26.dp else 32.dp,
                    )
                    if (!isSquare) {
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
        }
    }
}
