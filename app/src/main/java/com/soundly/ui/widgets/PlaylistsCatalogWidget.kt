package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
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
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.MusicRepository

private val TileGap = 8.dp
private val FooterHeight = 40.dp

/** Las playlists de la parte alta de Inicio, en la misma cuadrícula de mosaicos. */
@UnstableApi
class PlaylistsCatalogWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetCatalogLoader.load(context)
        provideContent {
            currentState<Preferences>()[WidgetStateKeys.CATALOG_REVISION]
            PlaylistsCatalogContent(context, snapshot)
        }
    }

    @Composable
    internal fun PlaylistsCatalogContent(context: Context, snapshot: WidgetCatalogSnapshot) {
        val size = LocalSize.current
        val layout = HomeWidgetLayout(size)
        val session = snapshot.session
        val playlists = snapshot.playlists
        val openLibrary = WidgetLaunchRequests.action(context, WidgetDestination.Library)

        if (playlists.isNotEmpty() && layout.isNarrow && layout.isShort) {
            HomeWidgetFrame(session, padding = 0.dp) {
                PlaylistTile(context, playlists.first(), size.width, size.height, session, HomeWidgetCorner)
            }
            return
        }

        HomeSectionFrame(context, context.getString(R.string.widget_playlists_title), session, layout, openLibrary) {
            if (playlists.isEmpty()) {
                HomeEmptyState(
                    context = context,
                    message = context.getString(R.string.widget_playlists_empty),
                    session = session,
                    layout = layout,
                    onAction = openLibrary,
                )
                return@HomeSectionFrame
            }
            val hasFooter = !layout.isNarrow && layout.bodyHeight >= 200.dp
            val gridHeight = if (hasFooter) layout.bodyHeight - FooterHeight - 10.dp else layout.bodyHeight
            Column {
                TileGrid(context, playlists, layout, gridHeight, session)
                if (hasFooter) {
                    Spacer(GlanceModifier.height(10.dp))
                    FooterPills(context, layout.width, session)
                }
            }
        }
    }

    @Composable
    private fun TileGrid(
        context: Context,
        playlists: List<WidgetPlaylistItem>,
        layout: HomeWidgetLayout,
        height: Dp,
        session: WidgetSessionState,
    ) {
        val columns = ((layout.width + TileGap) / (150.dp + TileGap)).toInt().coerceIn(1, 3)
        val fittingRows = ((height + TileGap) / (48.dp + TileGap)).toInt().coerceAtLeast(1)
        // El hueco que deja un número impar lleva a la biblioteca, como "Crea o importa" en Inicio.
        val neededRows = (playlists.size + columns - 1) / columns
        val rows = minOf(fittingRows, neededRows)
        val tileHeight = (height - TileGap * (rows - 1)) / rows
        val tileWidth = (layout.width - TileGap * (columns - 1)) / columns
        Column {
            repeat(rows) { row ->
                if (row > 0) Spacer(GlanceModifier.height(TileGap))
                Row {
                    repeat(columns) { column ->
                        if (column > 0) Spacer(GlanceModifier.width(TileGap))
                        val item = playlists.getOrNull(row * columns + column)
                        if (item != null) {
                            PlaylistTile(context, item, tileWidth, tileHeight, session)
                        } else {
                            LibraryTile(context, tileWidth, tileHeight, session)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PlaylistTile(
        context: Context,
        item: WidgetPlaylistItem,
        width: Dp,
        height: Dp,
        session: WidgetSessionState,
        cornerRadius: Dp? = null,
    ) {
        val name = if (item.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
            context.getString(R.string.liked_songs_title)
        } else {
            item.name
        }
        val openAction = if (item.isCloud && !item.isLikes) {
            WidgetLaunchRequests.action(context, WidgetDestination.CloudPlaylist(item.id, item.name, item.thumbnailUrl))
        } else {
            WidgetLaunchRequests.action(context, WidgetDestination.Playlist(item.id))
        }
        val playAction = actionRunCallback<PlayPlaylistAction>(
            actionParametersOf(
                PlayPlaylistAction.KEY_PLAYLIST_ID to item.id,
                PlayPlaylistAction.KEY_PLAYLIST_NAME to item.name,
                PlayPlaylistAction.KEY_SHUFFLE to false,
                PlayPlaylistAction.KEY_IS_CLOUD to item.isCloud,
                PlayPlaylistAction.KEY_THUMB to item.thumbnailUrl,
            )
        )
        HomeTile(
            context = context,
            title = name,
            subtitle = if (item.songCount > 0) {
                context.getString(R.string.widget_song_count, item.songCount)
            } else {
                context.getString(R.string.widget_badge_playlist)
            },
            width = width,
            height = height,
            session = session,
            onClick = openAction,
            cornerRadius = cornerRadius,
        ) { size, radius ->
            val cover = if (item.isLikes) {
                HomeWidgetArt.likedCover(context, size, radius)
            } else {
                HomeWidgetArt.cover(
                    context = context,
                    artworks = item.artwork?.let(::listOf) ?: item.mosaicArtworks,
                    size = size,
                    radius = radius,
                    palette = WidgetArtRenderer.showcasePalette(session, null),
                )
            }
            Image(
                provider = ImageProvider(cover),
                contentDescription = "${context.getString(R.string.widget_play)} $name",
                modifier = GlanceModifier.size(size).clickable(playAction),
                contentScale = ContentScale.Fit,
            )
        }
    }

    @Composable
    private fun LibraryTile(context: Context, width: Dp, height: Dp, session: WidgetSessionState) {
        val palette = WidgetArtRenderer.showcasePalette(session, null)
        HomeTile(
            context = context,
            title = context.getString(R.string.widget_explore),
            subtitle = context.getString(R.string.widget_library),
            width = width,
            height = height,
            session = session,
            onClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
        ) { size, radius ->
            Box(
                modifier = GlanceModifier
                    .size(size)
                    .cornerRadius(radius)
                    .background(ColorProvider(homeChipColor(session))),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_library),
                    contentDescription = null,
                    modifier = GlanceModifier.size(size * 0.36f),
                    colorFilter = ColorFilter.tint(ColorProvider(palette.titleColor)),
                )
            }
        }
    }

    @Composable
    private fun FooterPills(context: Context, width: Dp, session: WidgetSessionState) {
        val pillWidth = (width - TileGap) / 2
        val pill: @Composable (Int, Int, WidgetDestination) -> Unit = { label, icon, destination ->
            HomePill(
                context = context,
                label = context.getString(label),
                iconRes = icon,
                width = pillWidth,
                height = FooterHeight,
                maxTextWidth = pillWidth - 24.dp,
                session = session,
                isPrimary = false,
                onClick = WidgetLaunchRequests.action(context, destination),
            )
        }
        Row {
            pill(R.string.widget_search, R.drawable.ic_widget_search, WidgetDestination.Search)
            Spacer(GlanceModifier.width(TileGap))
            pill(R.string.widget_library, R.drawable.ic_widget_library, WidgetDestination.Library)
        }
    }
}
