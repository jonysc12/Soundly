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
 * Your Playlists Bento 2x2 catalog widget modeled directly after Home.png:
 * - Honors Light/Dark monochrome Soundly theme (SOUNDLY_CARD)
 * - Circular active-profile avatar + "name · mode" header (Local / Guest / YT Music)
 * - Rounded tileColor tiles with iconic blue-violet Liked Songs squircle
 * - Supports both local & cloud playlists cleanly
 */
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
    private fun PlaylistsCatalogContent(context: Context, snapshot: WidgetCatalogSnapshot) {
        val size = LocalSize.current
        val isCompact = size.width < 235.dp
        val isTall = size.height >= 245.dp
        val session = snapshot.session
        val tokens = WidgetArtRenderer.tokensFor(snapshot.dominantColor, WidgetBackdropStyle.SOUNDLY_CARD, null, session)

        WidgetCardFrame(
            cacheTag = "pl3_${session.profileScope}",
            cornerRadiusDp = 28.dp,
            baseColor = snapshot.dominantColor,
            artwork = null,
            style = WidgetBackdropStyle.SOUNDLY_CARD,
            isDark = session.isDark,
            paddingDp = if (isCompact) 13.dp else 16.dp,
        ) {
            if (snapshot.playlists.isEmpty()) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_playlists_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    WidgetEmptyCatalog(
                        context = context,
                        message = context.getString(R.string.widget_playlists_empty),
                        tokens = tokens,
                        actionLabel = context.getString(R.string.widget_open_app),
                        onAction = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                }
            } else if (isCompact) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_playlists_title),
                        session = session,
                        tokens = tokens,
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    snapshot.playlists.take(2).forEachIndexed { idx, item ->
                        if (idx > 0) Spacer(GlanceModifier.height(8.dp))
                        PlaylistTile(context, item, tokens, compact = true, modifier = GlanceModifier.fillMaxWidth().defaultWeight())
                    }
                }
            } else {
                val items = snapshot.playlists.take(4)
                val row1 = items.take(2)
                val row2 = items.drop(2).take(2)
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_playlists_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        row1.getOrNull(0)?.let {
                            PlaylistTile(context, it, tokens, compact = false, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        if (row1.size > 1) {
                            PlaylistTile(context, row1[1], tokens, compact = false, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        } else {
                            AddOrExploreTile(context, tokens, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        }
                    }
                    Spacer(GlanceModifier.height(8.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        if (row2.isNotEmpty()) {
                            PlaylistTile(context, row2[0], tokens, compact = false, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        } else {
                            AddOrExploreTile(context, tokens, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        if (row2.size > 1) {
                            PlaylistTile(context, row2[1], tokens, compact = false, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        } else {
                            AddOrExploreTile(context, tokens, modifier = GlanceModifier.defaultWeight().fillMaxSize())
                        }
                    }
                    if (isTall) {
                        Spacer(GlanceModifier.height(10.dp))
                        Row(modifier = GlanceModifier.fillMaxWidth()) {
                            FooterActionPill(
                                label = context.getString(R.string.widget_search),
                                iconRes = R.drawable.ic_widget_search,
                                tokens = tokens,
                                onClick = WidgetLaunchRequests.action(context, WidgetDestination.Search),
                                modifier = GlanceModifier.defaultWeight(),
                            )
                            Spacer(GlanceModifier.width(8.dp))
                            FooterActionPill(
                                label = context.getString(R.string.widget_library),
                                iconRes = R.drawable.ic_widget_library,
                                tokens = tokens,
                                onClick = WidgetLaunchRequests.action(context, WidgetDestination.Library),
                                modifier = GlanceModifier.defaultWeight(),
                            )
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
        tokens: WidgetThemeTokens,
        compact: Boolean,
        modifier: GlanceModifier,
    ) {
        val coverBmp = if (item.isLikes && item.artwork == null) {
            WidgetArtRenderer.renderLikedTileArt(context, 128, 28f)
        } else if (item.artwork != null) {
            WidgetArtRenderer.renderRoundedArtwork(item.artwork, 128, 28f, context)
        } else {
            WidgetArtRenderer.renderPlaylistCover(
                context = context,
                artworks = item.mosaicArtworks,
                sizePx = 128,
                radiusPx = 28f,
                tintColor = if (tokens.isDark) 0xFF2B2F3C.toInt() else 0xFFD9DCE6.toInt(),
            )
        }
        val subtitle = context.getString(R.string.widget_song_count, item.songCount)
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
        Row(
            modifier = modifier
                .cornerRadius(18.dp)
                .background(ColorProvider(tokens.tileColor))
                .clickable(openAction)
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(coverBmp),
                contentDescription = item.name,
                modifier = GlanceModifier.size(if (compact) 38.dp else 44.dp).clickable(playAction),
                contentScale = ContentScale.Crop,
            )
            Spacer(GlanceModifier.width(9.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = if (item.isLikes) context.getString(R.string.widget_favorites_title) else item.name,
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun AddOrExploreTile(context: Context, tokens: WidgetThemeTokens, modifier: GlanceModifier) {
        val badgeBg = if (tokens.isDark) 0xFF282830.toInt() else 0xFFE2E4EC.toInt()
        val badgeFg = if (tokens.isDark) 0xFFFFFFFF.toInt() else 0xFF101014.toInt()
        Row(
            modifier = modifier
                .cornerRadius(18.dp)
                .background(ColorProvider(tokens.tileColor))
                .clickable(WidgetLaunchRequests.action(context, WidgetDestination.Library))
                .padding(horizontal = 9.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                provider = ImageProvider(
                    WidgetArtRenderer.renderIconBadge(context, R.drawable.ic_widget_library, 112, badgeBg, badgeFg, radiusPx = 28f)
                ),
                contentDescription = context.getString(R.string.widget_library),
                modifier = GlanceModifier.size(44.dp),
            )
            Spacer(GlanceModifier.width(9.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = context.getString(R.string.widget_explore),
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = context.getString(R.string.widget_library),
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }

    @Composable
    private fun FooterActionPill(
        label: String,
        iconRes: Int,
        tokens: WidgetThemeTokens,
        onClick: androidx.glance.action.Action,
        modifier: GlanceModifier,
    ) {
        Box(
            modifier = modifier
                .height(38.dp)
                .cornerRadius(19.dp)
                .background(ColorProvider(tokens.tileColor))
                .clickable(onClick),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = label,
                    modifier = GlanceModifier.size(15.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(tokens.primaryText)),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = label,
                    style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}
