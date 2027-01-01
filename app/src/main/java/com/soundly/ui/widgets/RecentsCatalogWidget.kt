package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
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
import dagger.hilt.android.EntryPointAccessors

/**
 * Recently Played Bento Showcase modeled verbatim after HomeRecentsSection.kt:
 * - Spotlight card (cover + WidgetHaloPlayButton + SONANDO/RECIENTE badge + bold title)
 * - Right-column mini bento tiles in theme-matched tileColor
 * - Real session header with avatar + active mode (Local / Guest / YT Music)
 */
@UnstableApi
class RecentsCatalogWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetCatalogLoader.load(context)
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        provideContent {
            currentState<Preferences>()[WidgetStateKeys.CATALOG_REVISION]
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            RecentsCatalogContent(context, snapshot, live.currentSongId, live.isPlaying)
        }
    }

    @Composable
    private fun RecentsCatalogContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val size = LocalSize.current
        val isCompact = size.width < 235.dp
        val isTall = size.height >= 245.dp
        val session = snapshot.session
        val tokens = WidgetArtRenderer.tokensFor(snapshot.dominantColor, WidgetBackdropStyle.SOUNDLY_CARD, null, session)

        WidgetCardFrame(
            cacheTag = "recents3_${session.profileScope}",
            cornerRadiusDp = 28.dp,
            baseColor = snapshot.dominantColor,
            artwork = null,
            style = WidgetBackdropStyle.SOUNDLY_CARD,
            isDark = session.isDark,
            paddingDp = if (isCompact) 13.dp else 16.dp,
        ) {
            if (snapshot.recentSongs.isEmpty()) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_recents_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    WidgetEmptyCatalog(
                        context = context,
                        message = context.getString(R.string.widget_recents_empty),
                        tokens = tokens,
                        actionLabel = context.getString(R.string.widget_open_app),
                        onAction = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                }
            } else if (isCompact) {
                val songs = snapshot.recentSongs.take(4)
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_recents_title),
                        session = session,
                        tokens = tokens,
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    Spacer(GlanceModifier.height(8.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        songs.getOrNull(0)?.let { MiniCoverCell(context, it, GlanceModifier.defaultWeight().fillMaxSize()) }
                        Spacer(GlanceModifier.width(6.dp))
                        songs.getOrNull(1)?.let { MiniCoverCell(context, it, GlanceModifier.defaultWeight().fillMaxSize()) }
                            ?: Spacer(GlanceModifier.defaultWeight())
                    }
                    Spacer(GlanceModifier.height(6.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        songs.getOrNull(2)?.let { MiniCoverCell(context, it, GlanceModifier.defaultWeight().fillMaxSize()) }
                            ?: Spacer(GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(6.dp))
                        songs.getOrNull(3)?.let { MiniCoverCell(context, it, GlanceModifier.defaultWeight().fillMaxSize()) }
                            ?: Spacer(GlanceModifier.defaultWeight())
                    }
                }
            } else if (isTall) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_recents_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        itemsIndexed(snapshot.recentSongs.take(6)) { _, song ->
                            val thumb = WidgetArtRenderer.renderShapedArtwork(song.artwork, 112, session.artworkShape, context)
                            WidgetSoundlyTrackRow(
                                title = song.title,
                                artist = song.artist,
                                artworkBmp = thumb,
                                tokens = tokens,
                                onClick = songPlayAction(song),
                                thumbSize = 42.dp,
                                isCurrent = song.id == currentSongId,
                                isPlaying = isPlaying,
                            )
                        }
                    }
                }
            } else {
                val hero = snapshot.recentSongs.first()
                val others = snapshot.recentSongs.drop(1).take(3)
                val heroCover = WidgetArtRenderer.renderRoundedArtwork(hero.artwork, 168, 28f, context)
                val heroIsPlaying = hero.id == currentSongId && isPlaying
                val heroClick = songPlayAction(hero)
                val badgeLabel = context.getString(
                    if (heroIsPlaying) R.string.widget_badge_playing else R.string.widget_badge_recent
                )

                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_recents_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        // Exact RecentsSpotlightCard from HomeRecentsSection.kt
                        Column(
                            modifier = GlanceModifier
                                .width(138.dp)
                                .fillMaxSize()
                                .cornerRadius(18.dp)
                                .background(ColorProvider(tokens.tileColor))
                                .clickable(heroClick)
                                .padding(10.dp),
                        ) {
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Image(
                                    provider = ImageProvider(heroCover),
                                    contentDescription = hero.title,
                                    modifier = GlanceModifier.size(56.dp),
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(GlanceModifier.defaultWeight())
                                WidgetHaloPlayButton(
                                    context = context,
                                    tokens = tokens,
                                    onClick = heroClick,
                                    sizeDp = 34.dp,
                                )
                            }
                            Spacer(GlanceModifier.defaultWeight())
                            WidgetMediaBadge(label = badgeLabel, tokens = tokens)
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                text = hero.title,
                                style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                maxLines = 1,
                            )
                            Text(
                                text = hero.artist,
                                style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 10.sp),
                                maxLines = 1,
                            )
                        }
                        Spacer(GlanceModifier.width(10.dp))
                        // RecentsBentoMiniCard column
                        Column(
                            modifier = GlanceModifier.defaultWeight().fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            others.forEachIndexed { idx, song ->
                                if (idx > 0) Spacer(GlanceModifier.height(6.dp))
                                val thumb = WidgetArtRenderer.renderRoundedArtwork(song.artwork, 96, 20f, context)
                                Row(
                                    modifier = GlanceModifier
                                        .fillMaxWidth()
                                        .defaultWeight()
                                        .cornerRadius(14.dp)
                                        .background(ColorProvider(if (song.id == currentSongId) tokens.pillFill else tokens.tileColor))
                                        .clickable(songPlayAction(song))
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Image(
                                        provider = ImageProvider(thumb),
                                        contentDescription = song.title,
                                        modifier = GlanceModifier.size(32.dp),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Spacer(GlanceModifier.width(8.dp))
                                    Column(modifier = GlanceModifier.defaultWeight()) {
                                        Text(
                                            text = song.title,
                                            style = TextStyle(
                                                color = ColorProvider(if (song.id == currentSongId) tokens.accentColor else tokens.primaryText),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = song.artist,
                                            style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 10.sp),
                                            maxLines = 1,
                                        )
                                    }
                                    if (song.id == currentSongId) {
                                        Spacer(GlanceModifier.width(4.dp))
                                        Image(
                                            provider = ImageProvider(
                                                WidgetArtRenderer.renderEqBarsBadge(
                                                    if (tokens.isDark) Color.White else tokens.primaryText,
                                                    isPlaying,
                                                    24,
                                                    18,
                                                )
                                            ),
                                            contentDescription = null,
                                            modifier = GlanceModifier.width(12.dp).height(9.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun songPlayAction(song: WidgetSongItem) = actionRunCallback<PlayCatalogSongAction>(
        actionParametersOf(
            PlayCatalogSongAction.KEY_SONG_ID to song.id,
            PlayCatalogSongAction.KEY_SOURCE to PlayCatalogSongAction.SOURCE_RECENTS,
            PlayCatalogSongAction.KEY_IS_CLOUD to song.isCloud,
            PlayCatalogSongAction.KEY_CLOUD_ID to song.cloudId,
            PlayCatalogSongAction.KEY_VIDEO_URL to song.videoUrl,
            PlayCatalogSongAction.KEY_TITLE to song.title,
            PlayCatalogSongAction.KEY_ARTIST to song.artist,
            PlayCatalogSongAction.KEY_THUMB to song.thumbnailUrl,
        )
    )

    @Composable
    private fun MiniCoverCell(context: Context, song: WidgetSongItem, modifier: GlanceModifier) {
        val art = WidgetArtRenderer.renderRoundedArtwork(song.artwork, 128, 24f, context)
        Image(
            provider = ImageProvider(art),
            contentDescription = song.title,
            modifier = modifier.clickable(songPlayAction(song)),
            contentScale = ContentScale.Crop,
        )
    }
}
