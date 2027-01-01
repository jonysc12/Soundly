package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/**
 * Vinyl Turntable widget modeled after Soundly's VinylDeck.kt,
 * honoring Light/Dark theme + naked borderless transport icons.
 */
@UnstableApi
class VinylWidget : GlanceAppWidget() {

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
            VinylWidgetContent(context, uiState, session)
        }
    }

    @Composable
    private fun VinylWidgetContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val tokens = WidgetArtRenderer.tokensFor(
            uiState.currentBackgroundColor,
            WidgetBackdropStyle.VINYL_STAGE,
            uiState.artworkBitmap,
            session,
        )
        val isStacked = size.width < 250.dp || size.height >= 245.dp

        WidgetCardFrame(
            cacheTag = "vinyl3",
            cornerRadiusDp = 28.dp,
            baseColor = uiState.currentBackgroundColor,
            artwork = uiState.artworkBitmap,
            style = WidgetBackdropStyle.VINYL_STAGE,
            isDark = session.isDark,
            paddingDp = 16.dp,
        ) {
            if (isStacked) {
                StackedTurntableLayout(context, uiState, tokens, isLarge = size.height >= 220.dp)
            } else {
                WideTurntableLayout(context, uiState, tokens)
            }
        }
    }

    @Composable
    private fun WideTurntableLayout(
        context: Context,
        uiState: PlayerUiState,
        tokens: WidgetThemeTokens,
    ) {
        val platter = WidgetArtRenderer.renderVinylPlatter(uiState.artworkBitmap, 260, uiState.isPlaying, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(platter),
                contentDescription = context.getString(R.string.cd_artwork),
                modifier = GlanceModifier.size(138.dp).clickable(openPlayer),
                contentScale = ContentScale.Fit,
            )
            Spacer(GlanceModifier.width(14.dp))
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetMediaBadge(label = context.getString(R.string.widget_vinyl_label), tokens = tokens)
                    Spacer(GlanceModifier.defaultWeight())
                    WidgetIconButton(
                        iconRes = if (uiState.isCurrentSongFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                        contentDescription = context.getString(R.string.cd_favorite),
                        tint = if (uiState.isCurrentSongFavorite) tokens.accentColor else tokens.secondaryText,
                        onClick = actionRunCallback<ToggleFavoriteAction>(),
                        buttonSize = 30.dp,
                        iconSize = 17.dp,
                        backgroundColor = tokens.pillFill,
                    )
                }
                Spacer(GlanceModifier.height(8.dp))
                Column(modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer)) {
                    Text(
                        text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                        style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(
                        text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                        style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.height(10.dp))
                WidgetThinScrubber(
                    positionMs = uiState.positionMs,
                    durationMs = uiState.durationMs,
                    tokens = tokens,
                    showTimestamps = true,
                    barWidthPx = 220,
                    barHeightPx = 10,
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
                        buttonSize = 36.dp,
                        iconSize = 26.dp,
                    )
                    Spacer(GlanceModifier.width(14.dp))
                    WidgetIconButton(
                        iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                        contentDescription = context.getString(R.string.widget_play_pause_cd),
                        tint = tokens.primaryText,
                        onClick = actionRunCallback<PlayPauseAction>(),
                        buttonSize = 42.dp,
                        iconSize = 32.dp,
                    )
                    Spacer(GlanceModifier.width(14.dp))
                    WidgetIconButton(
                        iconRes = R.drawable.ic_skip_next_rounded,
                        contentDescription = context.getString(R.string.cd_next),
                        tint = tokens.primaryText,
                        onClick = actionRunCallback<NextAction>(),
                        buttonSize = 36.dp,
                        iconSize = 26.dp,
                    )
                }
            }
        }
    }

    @Composable
    private fun StackedTurntableLayout(
        context: Context,
        uiState: PlayerUiState,
        tokens: WidgetThemeTokens,
        isLarge: Boolean,
    ) {
        val platter = WidgetArtRenderer.renderVinylPlatter(uiState.artworkBitmap, 260, uiState.isPlaying, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WidgetMediaBadge(label = context.getString(R.string.widget_vinyl_label), tokens = tokens)
                Spacer(GlanceModifier.defaultWeight())
                WidgetIconButton(
                    iconRes = if (uiState.isCurrentSongFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                    contentDescription = context.getString(R.string.cd_favorite),
                    tint = if (uiState.isCurrentSongFavorite) tokens.accentColor else tokens.secondaryText,
                    onClick = actionRunCallback<ToggleFavoriteAction>(),
                    buttonSize = 28.dp,
                    iconSize = 16.dp,
                    backgroundColor = tokens.pillFill,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            Image(
                provider = ImageProvider(platter),
                contentDescription = context.getString(R.string.cd_artwork),
                modifier = GlanceModifier.size(if (isLarge) 128.dp else 94.dp).clickable(openPlayer),
                contentScale = ContentScale.Fit,
            )
            Spacer(GlanceModifier.height(6.dp))
            Column(
                modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                    style = TextStyle(
                        color = ColorProvider(tokens.primaryText),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = uiState.artist.ifBlank { context.getString(R.string.unknown_artist) },
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp, textAlign = TextAlign.Center),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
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
                    buttonSize = 36.dp,
                    iconSize = 24.dp,
                )
                Spacer(GlanceModifier.width(12.dp))
                WidgetIconButton(
                    iconRes = if (uiState.isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded,
                    contentDescription = context.getString(R.string.widget_play_pause_cd),
                    tint = tokens.primaryText,
                    onClick = actionRunCallback<PlayPauseAction>(),
                    buttonSize = 40.dp,
                    iconSize = 30.dp,
                )
                Spacer(GlanceModifier.width(12.dp))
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
    }
}
