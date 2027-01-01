package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/**
 * Discover Albums poster showcase modeled verbatim after Home.png:
 * - Honors Light/Dark monochrome Soundly theme (SOUNDLY_CARD)
 * - Active session header (local / guest / YT Music home feed albums!)
 * - Crisp top-left disc icon badge + bottom-left title/artist + WidgetHaloPlayButton
 */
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
    private fun AlbumsCatalogContent(context: Context, snapshot: WidgetCatalogSnapshot) {
        val size = LocalSize.current
        val isSingle = size.width < 235.dp
        val isQuad = size.height >= 245.dp && size.width >= 235.dp
        val session = snapshot.session
        val tokens = WidgetArtRenderer.tokensFor(snapshot.dominantColor, WidgetBackdropStyle.SOUNDLY_CARD, null, session)

        WidgetCardFrame(
            cacheTag = "albums3_${session.profileScope}",
            cornerRadiusDp = 28.dp,
            baseColor = snapshot.dominantColor,
            artwork = null,
            style = WidgetBackdropStyle.SOUNDLY_CARD,
            isDark = session.isDark,
            paddingDp = if (isSingle) 10.dp else 16.dp,
        ) {
            if (snapshot.albums.isEmpty()) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_albums_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    WidgetEmptyCatalog(
                        context = context,
                        message = context.getString(R.string.widget_albums_empty),
                        tokens = tokens,
                        actionLabel = context.getString(R.string.widget_open_app),
                        onAction = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                }
            } else if (isSingle) {
                AlbumPosterCard(context, snapshot.albums.first(), tokens, 260, 260, GlanceModifier.fillMaxSize())
            } else if (isQuad) {
                val items = snapshot.albums.take(4)
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_albums_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        items.getOrNull(0)?.let {
                            AlbumPosterCard(context, it, tokens, 200, 200, GlanceModifier.defaultWeight().fillMaxSize())
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        items.getOrNull(1)?.let {
                            AlbumPosterCard(context, it, tokens, 200, 200, GlanceModifier.defaultWeight().fillMaxSize())
                        } ?: Spacer(GlanceModifier.defaultWeight())
                    }
                    Spacer(GlanceModifier.height(8.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        items.getOrNull(2)?.let {
                            AlbumPosterCard(context, it, tokens, 200, 200, GlanceModifier.defaultWeight().fillMaxSize())
                        } ?: Spacer(GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(8.dp))
                        items.getOrNull(3)?.let {
                            AlbumPosterCard(context, it, tokens, 200, 200, GlanceModifier.defaultWeight().fillMaxSize())
                        } ?: Spacer(GlanceModifier.defaultWeight())
                    }
                }
            } else {
                val items = snapshot.albums.take(2)
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_albums_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        items.getOrNull(0)?.let {
                            AlbumPosterCard(context, it, tokens, 240, 210, GlanceModifier.defaultWeight().fillMaxSize())
                        }
                        Spacer(GlanceModifier.width(10.dp))
                        items.getOrNull(1)?.let {
                            AlbumPosterCard(context, it, tokens, 240, 210, GlanceModifier.defaultWeight().fillMaxSize())
                        } ?: Spacer(GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }

    @Composable
    private fun AlbumPosterCard(
        context: Context,
        album: WidgetAlbumItem,
        tokens: WidgetThemeTokens,
        cardW: Int,
        cardH: Int,
        modifier: GlanceModifier,
    ) {
        val poster = WidgetArtRenderer.renderHeroCoverCard(album.artwork, cardW, cardH, 34f, context)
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
        // Always white ink over dark-scrimmed poster artwork.
        val posterTokens = tokens.copy(
            playCircleBg = Color.White,
            playCircleFg = Color(0xFF0A0A0A),
            playHaloColor = Color.White.copy(alpha = 0.24f),
        )
        Box(
            modifier = modifier.cornerRadius(20.dp).clickable(openAlbum),
            contentAlignment = Alignment.TopStart,
        ) {
            Image(
                provider = ImageProvider(poster),
                contentDescription = album.name,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Column(modifier = GlanceModifier.fillMaxSize().padding(10.dp)) {
                // Exact Home.png top-left white disc badge
                Box(
                    modifier = GlanceModifier
                        .size(22.dp)
                        .cornerRadius(11.dp)
                        .background(ColorProvider(Color.Black.copy(alpha = 0.30f))),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_album),
                        contentDescription = null,
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(Color.White.copy(alpha = 0.94f))),
                    )
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = album.name,
                            style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                        Text(
                            text = album.artist,
                            style = TextStyle(color = ColorProvider(Color.White.copy(alpha = 0.78f)), fontSize = 11.sp),
                            maxLines = 1,
                        )
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    WidgetHaloPlayButton(
                        context = context,
                        tokens = posterTokens,
                        onClick = playAlbum,
                        sizeDp = 34.dp,
                    )
                }
            }
        }
    }
}
