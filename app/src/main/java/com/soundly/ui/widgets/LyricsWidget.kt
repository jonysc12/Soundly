package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors
import kotlin.math.roundToInt

private val SideButton = 44.dp

/** La letra de lo que suena, con el estilo elegido en la app, sobre el fondo del reproductor. */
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
    internal fun LyricsWidgetContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        val fonts = session.fonts
        // Muy bajo: todo el sitio es para la letra.
        val isLow = size.height < 150.dp
        val isNarrow = size.width < PLAYER_NARROW_WIDTH
        val isTall = size.height >= 270.dp
        val margin = if (isNarrow || isLow) 14.dp else 18.dp
        val width = size.width - margin * 2
        val headerHeight = if (isLow) 0.dp else if (isTall) 44.dp else 38.dp
        val headerGap = if (isLow) 0.dp else if (isTall) 14.dp else 8.dp
        val footerHeight = if (isTall) {
            12.dp + 7.dp + 4.dp + context.homeTextHeight(fonts, WidgetFontWeight.Bold, 11f)
        } else {
            0.dp
        }
        val hasSideButton = isLow && !isNarrow
        val lyricsTop = margin + headerHeight + headerGap
        val lyricsWidth = if (hasSideButton) width - SideButton - 4.dp else width
        val lyricsHeight = size.height - margin - footerHeight - lyricsTop
        val moment = resolveWidgetLyrics(uiState)
        val backdrop = WidgetArtRenderer.renderPlayerMesh(
            context = context,
            size = size,
            baseColor = uiState.currentBackgroundColor,
            artwork = uiState.artworkBitmap,
            // La constelación es un cielo de noche: necesita el fondo más oscuro.
            dim = if (session.lyricsStyle == LyricsStyle.CONSTELLATION) 0.46f else 0.10f,
        )

        PlayerWidgetFrame(context, backdrop) {
            if (moment != null) {
                val area = DpRect(margin, lyricsTop, margin + lyricsWidth, lyricsTop + lyricsHeight)
                Image(
                    provider = ImageProvider(WidgetLyricsArt.render(context, uiState, session, moment, size, area)),
                    contentDescription = moment.current?.shownText ?: context.getString(R.string.lyrics_title),
                    modifier = GlanceModifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds,
                )
            }
            if (hasSideButton) {
                Box(
                    modifier = GlanceModifier.fillMaxSize().padding(end = margin),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    PlayButton(context, uiState, height = 56.dp)
                }
            }
            Column(modifier = GlanceModifier.fillMaxSize().padding(margin)) {
                if (!isLow) {
                    LyricsHeader(context, uiState, session, width, headerHeight, showsCover = !isNarrow)
                    Spacer(GlanceModifier.height(headerGap))
                }
                if (moment != null) {
                    Spacer(GlanceModifier.height(lyricsHeight))
                } else {
                    NoLyrics(context, session, lyricsWidth, lyricsHeight)
                }
                if (isTall) {
                    Spacer(GlanceModifier.height(12.dp))
                    val barTop = (size.height - margin - footerHeight + 12.dp) / size.height
                    WidgetPlayerScrubber(
                        positionMs = uiState.positionMs,
                        durationMs = uiState.durationMs,
                        activeInk = WidgetInk.fromBackdrop(
                            backdrop = backdrop,
                            bandTop = barTop,
                            bandBottom = (barTop + 0.04f).coerceAtMost(1f),
                            left = margin / size.width,
                            right = 1f - margin / size.width,
                            ink = WidgetInk.ScrubberActiveInk,
                        ),
                        fonts = fonts,
                        barWidthDp = width,
                        barHeightDp = 7.dp,
                    )
                }
            }
        }
    }

    @Composable
    private fun PlayButton(context: Context, uiState: PlayerUiState, height: Dp) {
        PlayerIconButton(
            icon = if (uiState.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
            description = context.getString(if (uiState.isPlaying) R.string.cd_pause else R.string.cd_play),
            tint = Color.White.copy(alpha = 0.94f),
            onClick = actionRunCallback<PlayPauseAction>(),
            width = SideButton,
            height = height,
            iconSize = 28.dp,
        )
    }

    @Composable
    private fun LyricsHeader(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        width: Dp,
        height: Dp,
        showsCover: Boolean,
    ) {
        val density = resolveWidgetDensity(context)
        val cover = WidgetArtRenderer.renderRoundedArtwork(
            artwork = uiState.artworkBitmap,
            sizePx = (height.value * density).roundToInt(),
            radiusPx = 10f * density,
            context = context,
        )
        val title = uiState.widgetTitle(context)
        val textWidth = width - SideButton - 4.dp - if (showsCover) height + 12.dp else 0.dp
        val titleSize = context.playerTitleSize(title, session.fonts, WidgetFontWeight.Bold, 14.5f, textWidth)
        Row(
            modifier = GlanceModifier.width(width).height(height),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showsCover) {
                Image(
                    provider = ImageProvider(cover),
                    contentDescription = context.getString(R.string.cd_artwork),
                    modifier = GlanceModifier.size(height),
                )
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                HomeText(context, title, session.fonts, Color.White, titleSize, textWidth, WidgetFontWeight.Bold)
                HomeText(
                    context, uiState.widgetArtist(context), session.fonts, Color.White.copy(alpha = 0.66f), 12.5f, textWidth,
                )
            }
            Spacer(GlanceModifier.width(4.dp))
            PlayButton(context, uiState, height)
        }
    }

    @Composable
    private fun NoLyrics(context: Context, session: WidgetSessionState, width: Dp, height: Dp) {
        val color = Color.White.copy(alpha = 0.62f)
        val showsIcon = height >= 64.dp
        Column(
            modifier = GlanceModifier.width(width).height(height),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showsIcon) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_lyrics),
                    contentDescription = null,
                    modifier = GlanceModifier.size(26.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(color)),
                )
                Spacer(GlanceModifier.height(8.dp))
            }
            HomeText(
                context = context,
                text = context.getString(R.string.widget_lyrics_empty),
                fonts = session.fonts,
                color = color,
                size = 14f,
                maxWidth = width,
                weight = WidgetFontWeight.SemiBold,
                maxLines = 2,
                align = TextAlign.Center,
            )
        }
    }
}
