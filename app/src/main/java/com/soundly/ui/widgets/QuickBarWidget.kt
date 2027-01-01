package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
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
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/**
 * True floating Soundly MiniPlayer capsule + Search button directly mirroring Home.png & Artist.png!
 * Respects user's Light/Dark theme, MiniPlayerStyle (SOLID / TINTED / BLUR), and ArtworkShape,
 * with the signature circular progress ring wrapping Play/Pause.
 */
@UnstableApi
class QuickBarWidget : GlanceAppWidget() {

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
            QuickBarContent(context, uiState, session)
        }
    }

    @Composable
    private fun QuickBarContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val tokens = WidgetArtRenderer.tokensFor(
            uiState.currentBackgroundColor,
            WidgetBackdropStyle.SOUNDLY_CARD,
            uiState.artworkBitmap,
            session,
        )
        val showShortcuts = size.height >= 132.dp
        val artBmp = WidgetArtRenderer.renderShapedArtwork(uiState.artworkBitmap, 128, session.artworkShape, context)
        val openPlayer = WidgetLaunchRequests.action(context, WidgetDestination.Player)

        val rawAccent = WidgetArtRenderer.resolveAccent(uiState.artworkBitmap, uiState.currentBackgroundColor)
        val pillSurface = resolveMiniPlayerSurface(session, rawAccent)

        val ringBg = if (session.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)

        Box(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Floating MiniPlayer capsule matching Home.png / Artist.png
                    Row(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(64.dp)
                            .cornerRadius(32.dp)
                            .background(ColorProvider(pillSurface))
                            .padding(start = 10.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            provider = ImageProvider(artBmp),
                            contentDescription = context.getString(R.string.cd_artwork),
                            modifier = GlanceModifier.size(44.dp).clickable(openPlayer),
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
                                text = uiState.artist.ifBlank { context.getString(R.string.widget_ready_to_play) },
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
                            sizeDp = 40.dp,
                            bgColor = ringBg,
                            inkColor = tokens.primaryText,
                        )
                        Spacer(GlanceModifier.width(2.dp))
                        WidgetIconButton(
                            iconRes = R.drawable.ic_skip_next_rounded,
                            contentDescription = context.getString(R.string.cd_next),
                            tint = tokens.primaryText,
                            onClick = actionRunCallback<NextAction>(),
                            buttonSize = 34.dp,
                            iconSize = 22.dp,
                        )
                    }

                    Spacer(GlanceModifier.width(10.dp))

                    // Floating Search circle matching Home.png verbatim
                    Box(
                        modifier = GlanceModifier
                            .size(64.dp)
                            .cornerRadius(32.dp)
                            .background(ColorProvider(pillSurface))
                            .clickable(WidgetLaunchRequests.action(context, WidgetDestination.Search)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_search),
                            contentDescription = context.getString(R.string.widget_search),
                            modifier = GlanceModifier.size(23.dp),
                            colorFilter = ColorFilter.tint(ColorProvider(tokens.primaryText)),
                        )
                    }
                }

                if (showShortcuts) {
                    Spacer(GlanceModifier.height(10.dp))
                    val avatarBmp = WidgetArtRenderer.renderProfileAvatar(
                        context = context,
                        avatar = session.avatarBitmap,
                        displayName = session.displayName,
                        sizePx = 88,
                        isDark = session.isDark,
                    )
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Active profile chip -> opens AccountCenter to switch Local/Guest/YT
                        Box(
                            modifier = GlanceModifier
                                .size(46.dp)
                                .cornerRadius(23.dp)
                                .background(ColorProvider(pillSurface))
                                .clickable(WidgetLaunchRequests.action(context, WidgetDestination.AccountCenter)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                provider = ImageProvider(avatarBmp),
                                contentDescription = context.getString(R.string.widget_switch_profile_cd),
                                modifier = GlanceModifier.size(34.dp),
                                contentScale = ContentScale.Crop,
                            )
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        FloatingShortcutPill(
                            label = context.getString(R.string.widget_home),
                            iconRes = R.drawable.ic_widget_home,
                            surface = pillSurface,
                            fg = tokens.primaryText,
                            onClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        FloatingShortcutPill(
                            label = context.getString(R.string.widget_library),
                            iconRes = R.drawable.ic_widget_library,
                            surface = pillSurface,
                            fg = tokens.primaryText,
                            onClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                            modifier = GlanceModifier.defaultWeight(),
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        FloatingShortcutPill(
                            label = context.getString(R.string.widget_shuffle_short),
                            iconRes = R.drawable.ic_shuffle,
                            surface = tokens.playCircleBg,
                            fg = tokens.playCircleFg,
                            onClick = actionRunCallback<ShuffleFavoritesAction>(),
                            modifier = GlanceModifier.defaultWeight(),
                        )
                    }
                }
            }
        }
    }

    private fun resolveMiniPlayerSurface(session: WidgetSessionState, rawAccent: Int): Color {
        val baseMono = if (session.isDark) 0xFF1A1A20.toInt() else 0xFFFFFFFF.toInt()
        val blended = when (session.miniPlayerStyle) {
            MiniPlayerStyle.SOLID -> baseMono
            MiniPlayerStyle.TINTED -> ColorUtils.blendARGB(baseMono, rawAccent, if (session.isDark) 0.24f else 0.10f)
            MiniPlayerStyle.BLUR -> ColorUtils.blendARGB(baseMono, rawAccent, if (session.isDark) 0.16f else 0.06f)
        }
        val alpha = when (session.miniPlayerStyle) {
            MiniPlayerStyle.SOLID -> 1.0f
            MiniPlayerStyle.TINTED -> 0.94f
            MiniPlayerStyle.BLUR -> 0.86f
        }
        return Color(blended).copy(alpha = alpha)
    }

    @Composable
    private fun FloatingShortcutPill(
        label: String,
        iconRes: Int,
        surface: Color,
        fg: Color,
        onClick: androidx.glance.action.Action,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Box(
            modifier = modifier
                .height(46.dp)
                .cornerRadius(23.dp)
                .background(ColorProvider(surface))
                .clickable(onClick)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = label,
                    modifier = GlanceModifier.size(15.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(fg)),
                )
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    text = label,
                    style = TextStyle(color = ColorProvider(fg), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}
