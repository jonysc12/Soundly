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
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.EntryPointAccessors

/**
 * Liked Songs Hub modeled after Soundly's Home.png & Artist.png:
 * - Monochrome Light/Dark SOUNDLY_CARD (no jarring full-card purple wash!)
 * - Blue-violet gradient heart squircle tile ONLY on the Liked Songs icon
 * - Artist.png-style pill Shuffle button + active session label
 * - Supports both local & cloud favorite playback
 */
@UnstableApi
class FavoritesCatalogWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetCatalogLoader.load(context)
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        provideContent {
            currentState<Preferences>()[WidgetStateKeys.CATALOG_REVISION]
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            FavoritesHubContent(context, snapshot, live.currentSongId, live.isPlaying)
        }
    }

    @Composable
    private fun FavoritesHubContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val size = LocalSize.current
        val isCompact = size.width < 235.dp
        val isTall = size.height >= 245.dp
        val session = snapshot.session
        // Subtle blue-violet corner glow on a crisp Light/Dark monochrome Soundly card.
        val tokens = WidgetArtRenderer.tokensFor(0xFF7B61FF.toInt(), WidgetBackdropStyle.SOUNDLY_CARD, null, session)
        val likedTile = WidgetArtRenderer.renderLikedTileArt(context, 144, 34f)
        val openLikes = WidgetLaunchRequests.action(
            context,
            WidgetDestination.Playlist(MusicRepository.LIKED_SONGS_PLAYLIST_ID),
        )
        val avatarBmp = WidgetArtRenderer.renderProfileAvatar(
            context = context,
            avatar = session.avatarBitmap,
            displayName = session.displayName,
            sizePx = 56,
            isDark = session.isDark,
        )

        WidgetCardFrame(
            cacheTag = "fav3_${session.profileScope}",
            cornerRadiusDp = 28.dp,
            baseColor = 0xFF7B61FF.toInt(),
            artwork = null,
            style = WidgetBackdropStyle.SOUNDLY_CARD,
            isDark = session.isDark,
            paddingDp = 16.dp,
        ) {
            if (isCompact) {
                Column(
                    modifier = GlanceModifier.fillMaxSize().clickable(openLikes),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(likedTile),
                        contentDescription = context.getString(R.string.widget_favorites_title),
                        modifier = GlanceModifier.size(62.dp),
                    )
                    Spacer(GlanceModifier.height(8.dp))
                    Text(
                        text = context.getString(R.string.widget_favorites_title),
                        style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        maxLines = 1,
                    )
                    Text(
                        text = "${context.getString(R.string.widget_song_count, snapshot.favoriteCount)} · ${session.modeLabel}",
                        style = TextStyle(color = ColorProvider(tokens.mutedText), fontSize = 10.sp),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    ShufflePillButton(context, tokens)
                }
            } else {
                val songs = snapshot.favoriteSongs
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            provider = ImageProvider(likedTile),
                            contentDescription = context.getString(R.string.widget_favorites_title),
                            modifier = GlanceModifier.size(48.dp).clickable(openLikes),
                        )
                        Spacer(GlanceModifier.width(12.dp))
                        Column(modifier = GlanceModifier.defaultWeight().clickable(openLikes)) {
                            Text(
                                text = context.getString(R.string.widget_favorites_title),
                                style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 16.sp, fontWeight = FontWeight.Bold),
                                maxLines = 1,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    provider = ImageProvider(avatarBmp),
                                    contentDescription = session.displayName,
                                    modifier = GlanceModifier.size(14.dp).clickable(
                                        WidgetLaunchRequests.action(context, WidgetDestination.AccountCenter)
                                    ),
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(GlanceModifier.width(5.dp))
                                Text(
                                    text = "${context.getString(R.string.widget_song_count, snapshot.favoriteCount)} · ${session.modeLabel}",
                                    style = TextStyle(color = ColorProvider(tokens.mutedText), fontSize = 11.sp),
                                    maxLines = 1,
                                )
                            }
                        }
                        ShufflePillButton(context, tokens)
                    }
                    Spacer(GlanceModifier.height(10.dp))
                    if (songs.isEmpty()) {
                        Box(
                            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = context.getString(R.string.widget_favorites_empty),
                                style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp, textAlign = TextAlign.Center),
                                maxLines = 2,
                            )
                        }
                    } else {
                        LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                            itemsIndexed(songs.take(if (isTall) 6 else 3)) { _, song ->
                                val thumb = WidgetArtRenderer.renderRoundedArtwork(song.artwork, 104, 20f, context)
                                WidgetSoundlyTrackRow(
                                    title = song.title,
                                    artist = song.artist,
                                    artworkBmp = thumb,
                                    tokens = tokens,
                                    onClick = actionRunCallback<PlayCatalogSongAction>(
                                        actionParametersOf(
                                            PlayCatalogSongAction.KEY_SONG_ID to song.id,
                                            PlayCatalogSongAction.KEY_SOURCE to PlayCatalogSongAction.SOURCE_FAVORITES,
                                            PlayCatalogSongAction.KEY_IS_CLOUD to song.isCloud,
                                            PlayCatalogSongAction.KEY_CLOUD_ID to song.cloudId,
                                            PlayCatalogSongAction.KEY_VIDEO_URL to song.videoUrl,
                                            PlayCatalogSongAction.KEY_TITLE to song.title,
                                            PlayCatalogSongAction.KEY_ARTIST to song.artist,
                                            PlayCatalogSongAction.KEY_THUMB to song.thumbnailUrl,
                                        )
                                    ),
                                    thumbSize = 38.dp,
                                    isCurrent = song.id == currentSongId,
                                    isPlaying = isPlaying,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** Exact Artist.png-style pill Shuffle button (translucent tinted capsule). */
    @Composable
    private fun ShufflePillButton(context: Context, tokens: WidgetThemeTokens) {
        Box(
            modifier = GlanceModifier
                .height(34.dp)
                .cornerRadius(17.dp)
                .background(ColorProvider(tokens.badgeFill))
                .clickable(actionRunCallback<ShuffleFavoritesAction>())
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(R.drawable.ic_shuffle),
                    contentDescription = context.getString(R.string.cd_shuffle),
                    modifier = GlanceModifier.size(14.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(tokens.badgeContent)),
                )
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    text = context.getString(R.string.widget_shuffle_short),
                    style = TextStyle(color = ColorProvider(tokens.badgeContent), fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}
