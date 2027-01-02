package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.data.repository.PlayerType
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.PLAYER_SKIP_HEIGHT_SCALE
import kotlin.math.roundToInt

private val QueueRowHeight = 50.dp

/** Lo mínimo que se deja ver de la portada antes de ceder sitio a la cola. */
private val MinCoverZone = 84.dp

/**
 * El reproductor moderno: la portada nítida que se disuelve en sus propios colores. Arriba si hay alto, o a la
 * izquierda si el widget es bajo y ancho; [fullBleed] la deja siempre arriba, a todo lo ancho.
 */
@UnstableApi
@Composable
internal fun ModernPlayerWidget(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    size: DpSize,
    fullBleed: Boolean = false,
    showsQueue: Boolean = false,
) {
    val isStrip = size.height < PLAYER_STRIP_HEIGHT
    val isNarrow = size.width < PLAYER_NARROW_WIDTH
    if (!isNarrow && (isStrip || (!fullBleed && size.height < 240.dp))) {
        ModernSideLayout(context, uiState, session, size, isStrip)
    } else {
        ModernCoverLayout(context, uiState, session, size, showsQueue)
    }
}

/** Zona del fondo, en dp, de la que toma el color un texto o una barra. */
private class BackdropInk(private val backdrop: Bitmap, private val size: DpSize) {
    fun at(left: Dp, top: Dp, width: Dp, height: Dp, ink: Color = WidgetInk.ArtistInk): WidgetInk = WidgetInk.fromBackdrop(
        backdrop = backdrop,
        bandTop = (top / size.height).coerceIn(0f, 1f),
        bandBottom = ((top + height) / size.height).coerceIn(0f, 1f),
        left = (left / size.width).coerceIn(0f, 1f),
        right = ((left + width) / size.width).coerceIn(0f, 1f),
        ink = ink,
    )
}

@UnstableApi
@Composable
private fun ModernCoverLayout(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    size: DpSize,
    showsQueue: Boolean,
) {
    val fonts = session.fonts
    val isNarrow = size.width < PLAYER_NARROW_WIDTH
    val isTiny = size.height < 150.dp
    val isTall = size.height >= 270.dp
    val margin = if (isTiny) 12.dp else if (isNarrow) 14.dp else 18.dp
    val width = size.width - margin * 2

    val titleSize = if (isTiny) 13f else if (isNarrow) 16f else if (isTall) 20f else 18f
    val artistSize = if (isTiny) 11.5f else if (isNarrow) 14f else if (isTall) 19f else 16f
    val titleHeight = context.homeTextHeight(fonts, WidgetFontWeight.Bold, titleSize)
    val artistHeight = context.homeTextHeight(fonts, WidgetFontWeight.Regular, artistSize)
    val creditsHeight = titleHeight + artistHeight
    val showsScrubber = !isTiny
    val showsTimes = !isNarrow
    val barHeight = if (isTall) 7.dp else 6.dp
    val scrubberHeight = when {
        !showsScrubber -> 0.dp
        showsTimes -> barHeight + 4.dp + context.homeTextHeight(fonts, WidgetFontWeight.Bold, 11f)
        else -> barHeight
    }
    val scrubberGap = if (!showsScrubber) 0.dp else if (isTall) 14.dp else 8.dp
    val playSize = if (isTiny) 24.dp else if (isTall) 50.dp else if (isNarrow) 32.dp else 34.dp
    val transportHeight = if (isTiny) 32.dp else if (isTall) 62.dp else 42.dp
    val transportGap = if (isTall) 8.dp else if (isTiny) 2.dp else 4.dp
    val controlsHeight = creditsHeight + scrubberGap + scrubberHeight + transportGap + transportHeight

    val next = if (showsQueue && isTall) nextSongs(uiState) else emptyList()
    val room = size.height - margin * 2 - controlsHeight - 6.dp - MinCoverZone
    val rows = (room / QueueRowHeight).toInt().coerceIn(0, next.size)
    val queueHeight = if (rows > 0) QueueRowHeight * rows + 6.dp else 0.dp

    val controlsTop = size.height - margin - queueHeight - controlsHeight
    val backdrop = WidgetArtRenderer.renderPlayerBackdrop(
        context = context,
        size = size,
        baseColor = uiState.currentBackgroundColor,
        artwork = uiState.artworkBitmap,
        isSide = false,
        // La portada termina de disolverse donde empiezan los textos.
        coverFraction = ((controlsTop + titleHeight) / size.height * 1.06f).coerceIn(0.42f, 0.76f),
    )
    val inks = BackdropInk(backdrop, size)
    val barTop = controlsTop + creditsHeight + scrubberGap

    val discSize = if (isNarrow) 32.dp else 38.dp
    val discs = if (isNarrow || uiState.title.isBlank()) 0 else if (size.width >= 300.dp) 2 else 1
    val discsWidth = (discSize + 8.dp) * discs
    val textWidth = width - discsWidth - if (discs > 0) 4.dp else 0.dp

    PlayerWidgetFrame(context, backdrop) {
        if (isNarrow && !isTiny && uiState.title.isNotBlank()) {
            Box(
                modifier = GlanceModifier.fillMaxSize().padding(margin),
                contentAlignment = Alignment.TopEnd,
            ) {
                FavoriteDisc(context, uiState, discSize)
            }
        }
        Column(modifier = GlanceModifier.fillMaxSize().padding(margin)) {
            Spacer(GlanceModifier.defaultWeight())
            Row(
                modifier = GlanceModifier.fillMaxWidth().height(creditsHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModernCredits(
                    context = context,
                    uiState = uiState,
                    fonts = fonts,
                    titleSize = titleSize,
                    artistSize = artistSize,
                    width = textWidth,
                    artistInk = inks.at(margin, controlsTop + titleHeight, textWidth, artistHeight),
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (discs > 0) {
                    Spacer(GlanceModifier.width(8.dp))
                    FavoriteDisc(context, uiState, discSize)
                }
                if (discs > 1) {
                    Spacer(GlanceModifier.width(8.dp))
                    QueueDisc(context, discSize)
                }
            }
            if (showsScrubber) {
                Spacer(GlanceModifier.height(scrubberGap))
                Box(modifier = GlanceModifier.fillMaxWidth().height(scrubberHeight)) {
                    WidgetPlayerScrubber(
                        positionMs = uiState.positionMs,
                        durationMs = uiState.durationMs,
                        activeInk = inks.at(margin, barTop, width, barHeight, WidgetInk.ScrubberActiveInk),
                        fonts = fonts,
                        showTimestamps = showsTimes,
                        barWidthDp = width,
                        barHeightDp = barHeight,
                    )
                }
            }
            Spacer(GlanceModifier.height(transportGap))
            SpreadTransport(context, uiState.isPlaying, playSize, transportHeight, width / 3)
            if (rows > 0) {
                Spacer(GlanceModifier.height(6.dp))
                Column(modifier = GlanceModifier.fillMaxWidth().height(QueueRowHeight * rows)) {
                    next.take(rows).forEach { song ->
                        PlayerQueueRow(context, song, uiState.queueArtworks[song.id], fonts, width, QueueRowHeight)
                    }
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun ModernSideLayout(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    size: DpSize,
    isStrip: Boolean,
) {
    val fonts = session.fonts
    val margin = if (isStrip) 14.dp else 18.dp
    val coverWidth = if (isStrip) size.height else min(size.height, size.width * 0.44f)
    val start = if (isStrip) coverWidth + 2.dp else coverWidth - 6.dp
    val width = size.width - start - margin

    val titleSize = if (isStrip) 16f else 19f
    val artistSize = if (isStrip) 14f else 17f
    val titleHeight = context.homeTextHeight(fonts, WidgetFontWeight.Bold, titleSize)
    val artistHeight = context.homeTextHeight(fonts, WidgetFontWeight.Regular, artistSize)
    val creditsHeight = titleHeight + artistHeight
    val backdrop = WidgetArtRenderer.renderPlayerBackdrop(
        context = context,
        size = size,
        baseColor = uiState.currentBackgroundColor,
        artwork = uiState.artworkBitmap,
        isSide = true,
        coverFraction = (coverWidth / size.width * 1.24f).coerceIn(0.2f, 0.68f),
    )
    val inks = BackdropInk(backdrop, size)

    PlayerWidgetFrame(context, backdrop) {
        if (isStrip) {
            val playCell = 46.dp
            val nextCell = 42.dp
            val showsNext = size.width >= PLAYER_TINY_STRIP_WIDTH
            val textWidth = width - playCell - (if (showsNext) nextCell else 0.dp) - 8.dp
            val barHeight = 5.dp
            val showsBar = size.height >= 72.dp
            val contentHeight = creditsHeight + if (showsBar) 6.dp + barHeight else 0.dp
            val top = (size.height - contentHeight) / 2
            Row(
                modifier = GlanceModifier.fillMaxSize().padding(start = start, end = margin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    ModernCredits(
                        context = context,
                        uiState = uiState,
                        fonts = fonts,
                        titleSize = titleSize,
                        artistSize = artistSize,
                        width = textWidth,
                        artistInk = inks.at(start, top + titleHeight, textWidth, artistHeight),
                    )
                    if (showsBar) {
                        Spacer(GlanceModifier.height(6.dp))
                        WidgetPlayerScrubber(
                            positionMs = uiState.positionMs,
                            durationMs = uiState.durationMs,
                            activeInk = inks.at(start, top + creditsHeight + 6.dp, textWidth, barHeight, WidgetInk.ScrubberActiveInk),
                            fonts = fonts,
                            showTimestamps = false,
                            barWidthDp = textWidth,
                            barHeightDp = barHeight,
                        )
                    }
                }
                Spacer(GlanceModifier.width(8.dp))
                PlayerIconButton(
                    icon = if (uiState.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
                    description = context.getString(if (uiState.isPlaying) R.string.cd_pause else R.string.cd_play),
                    tint = Color.White.copy(alpha = 0.94f),
                    onClick = actionRunCallback<PlayPauseAction>(),
                    width = playCell,
                    height = 48.dp,
                    iconSize = 32.dp,
                )
                if (showsNext) {
                    PlayerIconButton(
                        icon = R.drawable.ic_player_next,
                        description = context.getString(R.string.cd_next),
                        tint = Color.White.copy(alpha = 0.94f),
                        onClick = actionRunCallback<NextAction>(),
                        width = nextCell,
                        height = 48.dp,
                        iconSize = 26.dp,
                        iconHeight = 26.dp * PLAYER_SKIP_HEIGHT_SCALE,
                    )
                }
            }
        } else {
            val discSize = 36.dp
            val discs = if (uiState.title.isBlank()) 0 else if (width >= 260.dp) 2 else 1
            val textWidth = width - (discSize + 8.dp) * discs
            val barHeight = 7.dp
            val scrubberHeight = barHeight + 4.dp + context.homeTextHeight(fonts, WidgetFontWeight.Bold, 11f)
            val transportHeight = 52.dp
            val slack = size.height - margin * 2 - creditsHeight - scrubberHeight - transportHeight
            val gap = (slack / 2).coerceIn(2.dp, 16.dp)
            val top = (size.height - creditsHeight - scrubberHeight - transportHeight - gap * 2) / 2
            val barTop = top + creditsHeight + gap
            Column(
                modifier = GlanceModifier.fillMaxSize().padding(start = start, end = margin),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth().height(creditsHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModernCredits(
                        context = context,
                        uiState = uiState,
                        fonts = fonts,
                        titleSize = titleSize,
                        artistSize = artistSize,
                        width = textWidth,
                        artistInk = inks.at(start, top + titleHeight, textWidth, artistHeight),
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    if (discs > 0) {
                        Spacer(GlanceModifier.width(8.dp))
                        FavoriteDisc(context, uiState, discSize)
                    }
                    if (discs > 1) {
                        Spacer(GlanceModifier.width(8.dp))
                        QueueDisc(context, discSize)
                    }
                }
                Spacer(GlanceModifier.height(gap))
                Box(modifier = GlanceModifier.fillMaxWidth().height(scrubberHeight)) {
                    WidgetPlayerScrubber(
                        positionMs = uiState.positionMs,
                        durationMs = uiState.durationMs,
                        activeInk = inks.at(start, barTop, width, barHeight, WidgetInk.ScrubberActiveInk),
                        fonts = fonts,
                        barWidthDp = width,
                        barHeightDp = barHeight,
                    )
                }
                Spacer(GlanceModifier.height(gap))
                SpreadTransport(context, uiState.isPlaying, 40.dp, transportHeight, width / 3)
            }
        }
    }
}

@Composable
private fun ModernCredits(
    context: Context,
    uiState: PlayerUiState,
    fonts: WidgetFonts,
    titleSize: Float,
    artistSize: Float,
    width: Dp,
    artistInk: WidgetInk,
    modifier: GlanceModifier = GlanceModifier,
) {
    val title = uiState.widgetTitle(context)
    val fitted = context.playerTitleSize(title, fonts, WidgetFontWeight.Bold, titleSize, width)
    Column(modifier = modifier) {
        HomeText(context, title, fonts, Color.White, fitted, width, WidgetFontWeight.Bold)
        HomeText(
            context = context,
            text = uiState.widgetArtist(context),
            fonts = fonts,
            color = Color.White.copy(alpha = 0.74f),
            size = artistSize,
            maxWidth = width,
            brush = artistInk,
        )
    }
}

@UnstableApi
@Composable
private fun FavoriteDisc(context: Context, uiState: PlayerUiState, size: Dp) {
    val isFavorite = uiState.isCurrentSongFavorite
    GlassDisc(
        context = context,
        icon = widgetFavoriteIconRes(PlayerType.MODERN, isFavorite),
        description = context.getString(R.string.cd_favorite),
        size = size,
        isActive = isFavorite,
        onClick = actionRunCallback<ToggleFavoriteAction>(),
    )
}

@UnstableApi
@Composable
private fun QueueDisc(context: Context, size: Dp) {
    GlassDisc(
        context = context,
        icon = R.drawable.ic_widget_queue,
        description = context.getString(R.string.widget_up_next),
        size = size,
        isActive = false,
        onClick = WidgetLaunchRequests.action(context, WidgetDestination.Queue),
    )
}

/** Disco de vidrio del reproductor: relleno translúcido y el borde de luz que se apaga hacia abajo. */
@Composable
private fun GlassDisc(
    context: Context,
    icon: Int,
    description: String,
    size: Dp,
    isActive: Boolean,
    onClick: Action,
) {
    val disc = WidgetArtRenderer.renderGlassDisc(
        sizePx = (size.value * resolveWidgetDensity(context)).roundToInt(),
        strokePx = resolveWidgetDensity(context),
        isActive = isActive,
    )
    Box(modifier = GlanceModifier.size(size).clickable(onClick), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(disc),
            contentDescription = null,
            modifier = GlanceModifier.size(size),
        )
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            modifier = GlanceModifier.size(size * 0.5f),
            colorFilter = ColorFilter.tint(ColorProvider(Color.White.copy(alpha = 0.94f))),
        )
    }
}

internal fun nextSongs(uiState: PlayerUiState): List<Song> =
    if (uiState.queue.isEmpty()) emptyList() else uiState.queue.drop((uiState.currentSongIndex + 1).coerceAtLeast(0))
