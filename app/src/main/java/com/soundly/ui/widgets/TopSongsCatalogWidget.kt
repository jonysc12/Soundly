package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import dagger.hilt.android.EntryPointAccessors

/**
 * Top Songs / Heavy Rotation ranked widget modeled verbatim after Artist.png:
 * - Bare muted rank numbers (1, 2, 3, 4) — zero boxy rank squares
 * - Real session header with avatar + active mode (Local / Guest / YT Music)
 * - Monochrome Light/Dark SOUNDLY_CARD honoring user theme
 */
@UnstableApi
class TopSongsCatalogWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetCatalogLoader.load(context)
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        provideContent {
            currentState<Preferences>()[WidgetStateKeys.CATALOG_REVISION]
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            TopSongsContent(context, snapshot, live.currentSongId, live.isPlaying)
        }
    }

    @Composable
    private fun TopSongsContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val size = LocalSize.current
        val isTall = size.height >= 245.dp
        val session = snapshot.session
        val tokens = WidgetArtRenderer.tokensFor(snapshot.dominantColor, WidgetBackdropStyle.SOUNDLY_CARD, null, session)

        WidgetCardFrame(
            cacheTag = "top3_${session.profileScope}",
            cornerRadiusDp = 28.dp,
            baseColor = snapshot.dominantColor,
            artwork = null,
            style = WidgetBackdropStyle.SOUNDLY_CARD,
            isDark = session.isDark,
            paddingDp = 16.dp,
        ) {
            if (snapshot.topSongs.isEmpty()) {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_top_songs_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    WidgetEmptyCatalog(
                        context = context,
                        message = context.getString(R.string.widget_top_empty),
                        tokens = tokens,
                        actionLabel = context.getString(R.string.widget_open_app),
                        onAction = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                }
            } else {
                val items = snapshot.topSongs.take(if (isTall) 6 else 4)
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    WidgetSessionHeader(
                        context = context,
                        title = context.getString(R.string.widget_top_songs_title),
                        session = session,
                        tokens = tokens,
                        trailingActionIconRes = R.drawable.ic_widget_refresh,
                        trailingActionCd = context.getString(R.string.widget_refresh_cd),
                        trailingAction = actionRunCallback<RefreshCatalogAction>(),
                        onTitleClick = WidgetLaunchRequests.action(context, WidgetDestination.Home),
                    )
                    Spacer(GlanceModifier.height(10.dp))
                    LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        itemsIndexed(items) { index, song ->
                            val thumb = WidgetArtRenderer.renderRoundedArtwork(song.artwork, 104, 22f, context)
                            WidgetSoundlyTrackRow(
                                title = song.title,
                                artist = song.artist,
                                artworkBmp = thumb,
                                tokens = tokens,
                                onClick = actionRunCallback<PlayCatalogSongAction>(
                                    actionParametersOf(
                                        PlayCatalogSongAction.KEY_SONG_ID to song.id,
                                        PlayCatalogSongAction.KEY_SOURCE to PlayCatalogSongAction.SOURCE_TOP,
                                        PlayCatalogSongAction.KEY_IS_CLOUD to song.isCloud,
                                        PlayCatalogSongAction.KEY_CLOUD_ID to song.cloudId,
                                        PlayCatalogSongAction.KEY_VIDEO_URL to song.videoUrl,
                                        PlayCatalogSongAction.KEY_TITLE to song.title,
                                        PlayCatalogSongAction.KEY_ARTIST to song.artist,
                                        PlayCatalogSongAction.KEY_THUMB to song.thumbnailUrl,
                                    )
                                ),
                                thumbSize = if (isTall) 40.dp else 36.dp,
                                rank = index + 1,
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
