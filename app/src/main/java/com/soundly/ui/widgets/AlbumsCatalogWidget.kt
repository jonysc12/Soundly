package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import androidx.glance.appwidget.cornerRadius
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
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import kotlin.math.roundToInt

private val PosterGap = 8.dp

/** Álbumes con los pósters de "Lo mejor para ti". */
@UnstableApi
class AlbumsCatalogWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetCatalogLoader.load(context)
        provideContent {
            currentState<Preferences>()[WidgetStateKeys.CATALOG_REVISION]
            AlbumsCatalogContent(context, snapshot)
        }
    }

    @Composable
    internal fun AlbumsCatalogContent(context: Context, snapshot: WidgetCatalogSnapshot) {
        val size = LocalSize.current
        val layout = HomeWidgetLayout(size)
        val session = snapshot.session
        val albums = snapshot.albums
        val openLibrary = WidgetLaunchRequests.action(context, WidgetDestination.Library)

        if (albums.isNotEmpty() && layout.isNarrow && size.height < 300.dp) {
            HomeWidgetFrame(session, padding = 0.dp) {
                AlbumPoster(context, albums.first(), size.width, size.height, HomeWidgetCorner, session)
            }
            return
        }
        HomeSectionFrame(context, context.getString(R.string.widget_albums_title), session, layout, openLibrary) {
            if (albums.isEmpty()) {
                HomeEmptyState(
                    context = context,
                    message = context.getString(R.string.widget_albums_empty),
                    session = session,
                    layout = layout,
                    onAction = openLibrary,
                )
                return@HomeSectionFrame
            }
            val rows = if (layout.bodyHeight >= 240.dp && albums.size > 1) 2 else 1
            val posterHeight = (layout.bodyHeight - PosterGap * (rows - 1)) / rows
            val fittingColumns = ((layout.width + PosterGap) / (posterHeight * 0.86f + PosterGap)).roundToInt()
            val widestColumns = ((layout.width + PosterGap) / (100.dp + PosterGap)).toInt()
            val columns = fittingColumns.coerceAtMost(widestColumns).coerceIn(1, (albums.size + rows - 1) / rows)
            Column {
                albums.take(rows * columns).chunked(columns).forEachIndexed { index, row ->
                    if (index > 0) Spacer(GlanceModifier.height(PosterGap))
                    val posterWidth = (layout.width - PosterGap * (row.size - 1)) / row.size
                    Row {
                        row.forEachIndexed { column, album ->
                            if (column > 0) Spacer(GlanceModifier.width(PosterGap))
                            AlbumPoster(context, album, posterWidth, posterHeight, 16.dp, session)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AlbumPoster(
        context: Context,
        album: WidgetAlbumItem,
        width: Dp,
        height: Dp,
        corner: Dp,
        session: WidgetSessionState,
    ) {
        val fonts = session.fonts
        val scale = minOf(width / 236.dp, height / 315.dp).coerceIn(0.5f, 1f)
        val pad = (16f * scale).coerceIn(10f, 16f).dp
        val textWidth = width - pad * 2
        val titleSize = (20f * scale).coerceIn(13.5f, 20f)
        val detailSize = (13f * scale).coerceIn(11.5f, 13f)
        val titleLines = context.homeTitleLines(album.name, fonts, WidgetFontWeight.Bold, titleSize, textWidth)
        val openAlbum = if (album.isCloud && album.cloudId.isNotBlank()) {
            WidgetLaunchRequests.action(
                context,
                WidgetDestination.CloudAlbum(album.cloudId, album.name, album.artist, album.thumbnailUrl),
            )
        } else {
            WidgetLaunchRequests.action(context, WidgetDestination.Album(album.id))
        }
        val playAlbum = actionRunCallback<PlayAlbumAction>(
            actionParametersOf(
                PlayAlbumAction.KEY_ALBUM_ID to album.id,
                PlayAlbumAction.KEY_IS_CLOUD to album.isCloud,
                PlayAlbumAction.KEY_CLOUD_ALBUM_ID to album.cloudId,
                PlayAlbumAction.KEY_ALBUM_TITLE to album.name,
                PlayAlbumAction.KEY_ALBUM_ARTIST to album.artist,
                PlayAlbumAction.KEY_THUMB to album.thumbnailUrl,
            )
        )
        // Sobre la portada el botón es siempre el claro, también con el tema claro.
        val playPalette = buildWidgetShowcasePalette(isDark = true, accent = Color.White)
        Box(
            modifier = GlanceModifier.width(width).height(height).cornerRadius(corner).clickable(openAlbum),
        ) {
            Image(
                provider = ImageProvider(HomeWidgetArt.poster(context, album.artwork, width, height, corner)),
                contentDescription = null,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            Column(modifier = GlanceModifier.fillMaxSize().padding(pad)) {
                Row(modifier = GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    WidgetShowcasePlayButton(
                        palette = playPalette,
                        onClick = playAlbum,
                        size = (38f * scale).coerceIn(28f, 38f).dp,
                        contentDescription = "${context.getString(R.string.widget_play)} ${album.name}",
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                if (height >= 150.dp) {
                    HomeText(
                        context = context,
                        text = context.getString(R.string.widget_badge_album),
                        fonts = fonts,
                        color = Color.White.copy(alpha = 0.76f),
                        size = detailSize,
                        maxWidth = textWidth,
                        weight = WidgetFontWeight.SemiBold,
                    )
                }
                HomeText(
                    context = context,
                    text = album.name,
                    fonts = fonts,
                    color = Color.White,
                    size = titleSize,
                    maxWidth = textWidth,
                    weight = WidgetFontWeight.Bold,
                    maxLines = if (height >= 112.dp) titleLines else 1,
                )
                HomeText(context, album.artist, fonts, Color.White.copy(alpha = 0.78f), detailSize, textWidth)
            }
        }
    }
}
