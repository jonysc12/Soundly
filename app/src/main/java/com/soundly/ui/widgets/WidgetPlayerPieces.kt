package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.PLAYER_SKIP_HEIGHT_SCALE
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Por debajo de este alto el widget es una tira de una sola fila. */
internal val PLAYER_STRIP_HEIGHT = 126.dp

/** Por debajo de este ancho no cabe una columna al lado de la portada. */
internal val PLAYER_NARROW_WIDTH = 235.dp

/** Por debajo de este ancho, una tira solo tiene sitio para el botón de reproducir. */
internal val PLAYER_TINY_STRIP_WIDTH = 300.dp

internal val PlayerUiState.widgetProgress: Float
    get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

internal fun PlayerUiState.widgetTitle(context: Context): String = title.ifBlank { context.getString(R.string.app_name) }

internal fun PlayerUiState.widgetArtist(context: Context): String = artist.ifBlank {
    context.getString(if (title.isBlank()) R.string.widget_ready_to_play else R.string.unknown_artist)
}

/** El mayor tamaño, de [size] hacia abajo, con el que el título cabe entero; si ninguno, el menor. */
internal fun Context.playerTitleSize(text: String, fonts: WidgetFonts, weight: WidgetFontWeight, size: Float, width: Dp): Float {
    val steps = listOf(1f, 0.94f, 0.88f, 0.82f).map { size * it }
    return steps.firstOrNull { homeTextFits(text, fonts, weight, it, width) } ?: steps.last()
}

/** Píxeles por dp con los que se dibuja el fondo: los del teléfono, con tope para que pese poco. */
internal fun backdropScale(context: Context, size: DpSize, maxEdgePx: Int): Float =
    min(resolveWidgetDensity(context), maxEdgePx / max(size.width.value, size.height.value).coerceAtLeast(1f))

/** Tarjeta de un reproductor: el fondo ya dibujado y, encima, los controles. Tocar el fondo abre la app. */
@UnstableApi
@Composable
internal fun PlayerWidgetFrame(
    context: Context,
    backdrop: Bitmap,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(HomeWidgetCorner)
            .clickable(WidgetLaunchRequests.action(context, WidgetDestination.Player)),
    ) {
        Image(
            provider = ImageProvider(backdrop),
            contentDescription = context.getString(R.string.cd_artwork),
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        content()
    }
}

/** Un botón con su icono y, si lleva fondo, la forma que le toque. */
@Composable
internal fun PlayerIconButton(
    @DrawableRes icon: Int,
    description: String,
    tint: Color,
    onClick: Action,
    width: Dp,
    height: Dp,
    iconSize: Dp,
    iconHeight: Dp = iconSize,
    fill: Color? = null,
    corner: Dp = height / 2,
) {
    Box(
        modifier = GlanceModifier
            .width(width)
            .height(height)
            .cornerRadius(corner)
            .then(if (fill != null) GlanceModifier.background(ColorProvider(fill)) else GlanceModifier)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            modifier = GlanceModifier.width(iconSize).height(iconHeight),
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(ColorProvider(tint)),
        )
    }
}

/** Anterior, reproducir y siguiente repartidos en tres partes iguales, como en el reproductor de la app. */
@UnstableApi
@Composable
internal fun SpreadTransport(
    context: Context,
    isPlaying: Boolean,
    playSize: Dp,
    height: Dp,
    cellWidth: Dp,
    tint: Color = Color.White.copy(alpha = 0.94f),
) {
    val skipSize = playSize * 0.72f
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(height),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerIconButton(
            icon = R.drawable.ic_player_previous,
            description = context.getString(R.string.cd_previous),
            tint = tint,
            onClick = actionRunCallback<PreviousAction>(),
            width = cellWidth,
            height = height,
            iconSize = skipSize,
            iconHeight = skipSize * PLAYER_SKIP_HEIGHT_SCALE,
        )
        PlayerIconButton(
            icon = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
            description = context.getString(if (isPlaying) R.string.cd_pause else R.string.cd_play),
            tint = tint,
            onClick = actionRunCallback<PlayPauseAction>(),
            width = cellWidth,
            height = height,
            iconSize = playSize,
        )
        PlayerIconButton(
            icon = R.drawable.ic_player_next,
            description = context.getString(R.string.cd_next),
            tint = tint,
            onClick = actionRunCallback<NextAction>(),
            width = cellWidth,
            height = height,
            iconSize = skipSize,
            iconHeight = skipSize * PLAYER_SKIP_HEIGHT_SCALE,
        )
    }
}

/** Una canción de la cola, como en la lista del reproductor. */
@UnstableApi
@Composable
internal fun PlayerQueueRow(
    context: Context,
    song: Song,
    artwork: Bitmap?,
    fonts: WidgetFonts,
    width: Dp,
    height: Dp,
    color: Color = Color.White,
) {
    val cover = (height - 8.dp).coerceAtMost(44.dp)
    val density = resolveWidgetDensity(context)
    val textWidth = width - cover - 12.dp
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(height)
            .clickable(actionRunCallback<PlaySongAction>(actionParametersOf(PlaySongAction.KEY_SONG_ID to song.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(
                WidgetArtRenderer.renderRoundedArtwork(
                    artwork = artwork,
                    sizePx = (cover.value * density).roundToInt(),
                    radiusPx = 10f * density,
                    context = context,
                ),
            ),
            contentDescription = context.getString(R.string.widget_queue_item_cd, song.title),
            modifier = GlanceModifier.size(cover),
        )
        Spacer(GlanceModifier.width(12.dp))
        Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            HomeText(context, song.title, fonts, color, 14f, textWidth, WidgetFontWeight.SemiBold)
            HomeText(context, song.artist, fonts, color.copy(alpha = 0.60f), 12f, textWidth)
        }
    }
}
