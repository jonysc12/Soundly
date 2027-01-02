package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import dagger.hilt.android.EntryPointAccessors

/** Las más escuchadas, numeradas como las canciones de la pantalla de un artista. */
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
    internal fun TopSongsContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val layout = HomeWidgetLayout(LocalSize.current)
        val session = snapshot.session
        val openHome = WidgetLaunchRequests.action(context, WidgetDestination.Home)
        HomeSectionFrame(context, context.getString(R.string.widget_top_songs_title), session, layout, openHome) {
            if (snapshot.topSongs.isEmpty()) {
                HomeEmptyState(
                    context = context,
                    message = context.getString(R.string.widget_top_empty),
                    session = session,
                    layout = layout,
                    onAction = openHome,
                )
            } else {
                HomeTrackList(
                    context = context,
                    songs = snapshot.topSongs,
                    width = layout.width,
                    height = layout.bodyHeight,
                    session = session,
                    currentSongId = currentSongId,
                    isPlaying = isPlaying,
                    showRank = true,
                    onClick = { playCatalogSong(it, PlayCatalogSongAction.SOURCE_TOP) },
                )
            }
        }
    }
}
