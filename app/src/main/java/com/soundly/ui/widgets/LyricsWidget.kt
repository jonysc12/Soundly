package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/**
 * Synced Lyrics spotlight modeled after ModernPlayerBackdrop + MiniPlayPauseButton ring:
 * airy vertical spacing, ArtworkShape cover, elapsed / -remaining scrubber well inset from corners.
 */
@UnstableApi
class LyricsWidget : GlanceAppWidget() {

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
            LyricsWidgetContent(context, uiState, session)
        }
    }

    @Composable
    private fun LyricsWidgetContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val tokens = WidgetArtRenderer.tokensFor(
            uiState.currentBackgroundColor,
            WidgetBackdropStyle.PLAYER_MESH,
            uiState.artworkBitmap,
            session,
        )
        val isTall = size.height >= 175.dp
        val lyrics = resolveCurrentLyricsWindow(uiState)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)
        val artBmp = WidgetArtRenderer.renderShapedArtwork(uiState.artworkBitmap, 128, session.artworkShape, context)

        WidgetCardFrame(
            cacheTag = "lyrics3",
            cornerRadiusDp = 28.dp,
            baseColor = uiState.currentBackgroundColor,
            artwork = uiState.artworkBitmap,
            style = WidgetBackdropStyle.PLAYER_MESH,
            isDark = true,
            paddingDp = 18.dp,
        ) {
            Column(modifier = GlanceModifier.fillMaxSize()) {
                // Header: user ArtworkShape cover + title/artist + Soundly progress-ring Play/Pause
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(artBmp),
                        contentDescription = context.getString(R.string.cd_artwork),
                        modifier = GlanceModifier.size(42.dp).clickable(openPlayer),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(GlanceModifier.width(10.dp))
                    Column(modifier = GlanceModifier.defaultWeight().clickable(openPlayer)) {
                        Text(
                            text = uiState.title.ifBlank { context.getString(R.string.app_name) },
                            style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                        Text(
                            text = uiState.artist.ifBlank { context.getString(R.string.lyrics_title) },
                            style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp),
                            maxLines = 1,
                        )
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    WidgetRingPlayButton(
                        context = context,
                        isPlaying = uiState.isPlaying,
                        positionMs = uiState.positionMs,
                        durationMs = uiState.durationMs,
                        tokens = tokens,
                        onClick = actionRunCallback<PlayPauseAction>(),
                        sizeDp = 38.dp,
                    )
                }

                Spacer(GlanceModifier.height(10.dp))
                Spacer(GlanceModifier.defaultWeight())

                // Editorial lyrics stack with generous breathing room
                if (lyrics != null) {
                    Column(
                        modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        if (isTall && !lyrics.previous.isNullOrBlank()) {
                            Text(
                                text = lyrics.previous,
                                style = TextStyle(
                                    color = ColorProvider(tokens.mutedText),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                            Spacer(GlanceModifier.height(6.dp))
                        }
                        Text(
                            text = lyrics.current,
                            style = TextStyle(
                                color = ColorProvider(tokens.primaryText),
                                fontSize = if (isTall) 20.sp else 17.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 2,
                        )
                        if (!lyrics.next.isNullOrBlank()) {
                            Spacer(GlanceModifier.height(5.dp))
                            Text(
                                text = lyrics.next,
                                style = TextStyle(
                                    color = ColorProvider(tokens.secondaryText),
                                    fontSize = if (isTall) 14.sp else 12.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = GlanceModifier.fillMaxWidth().clickable(openPlayer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = GlanceModifier
                                .cornerRadius(16.dp)
                                .background(ColorProvider(tokens.pillFill))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_widget_lyrics),
                                contentDescription = null,
                                modifier = GlanceModifier.size(16.dp),
                                colorFilter = ColorFilter.tint(ColorProvider(tokens.secondaryText)),
                            )
                            Spacer(GlanceModifier.width(6.dp))
                            Text(
                                text = context.getString(R.string.widget_lyrics_empty),
                                style = TextStyle(
                                    color = ColorProvider(tokens.secondaryText),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.height(6.dp))

                // Inset scrubber bar with elapsed / -remaining timestamps well clear of bottom corner
                Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 2.dp)) {
                    WidgetThinScrubber(
                        positionMs = uiState.positionMs,
                        durationMs = uiState.durationMs,
                        tokens = tokens,
                        showTimestamps = isTall,
                        barWidthPx = 320,
                        barHeightPx = 10,
                        barHeightDp = 4.dp,
                    )
                }
            }
        }
    }
}
