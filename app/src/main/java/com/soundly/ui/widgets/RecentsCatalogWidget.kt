package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import dagger.hilt.android.EntryPointAccessors

private val CardGap = 8.dp

/** "Recientes" de Inicio: la tarjeta grande con las pequeñas a su lado y debajo. */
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
    internal fun RecentsCatalogContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val size = LocalSize.current
        val layout = HomeWidgetLayout(size)
        val session = snapshot.session
        val songs = snapshot.recentSongs
        val openHome = WidgetLaunchRequests.action(context, WidgetDestination.Home)

        val spotlight: @Composable (Dp, Dp, Dp) -> Unit = { width, height, corner ->
            val song = songs.first()
            HomeSpotlightCard(
                context = context,
                song = song,
                width = width,
                height = height,
                cornerRadius = corner,
                session = session,
                isCurrent = song.id == currentSongId,
                isPlaying = isPlaying,
                onClick = playCatalogSong(song, PlayCatalogSongAction.SOURCE_RECENTS),
            )
        }
        val mini: @Composable (WidgetSongItem, Dp, Dp) -> Unit = { song, width, height ->
            HomeMiniCard(
                context = context,
                song = song,
                width = width,
                height = height,
                session = session,
                isCurrent = song.id == currentSongId,
                isPlaying = isPlaying,
                onClick = playCatalogSong(song, PlayCatalogSongAction.SOURCE_RECENTS),
            )
        }

        if (songs.isNotEmpty() && layout.isNarrow && size.height < 300.dp) {
            HomeWidgetFrame(session, padding = 0.dp) {
                spotlight(size.width, size.height, HomeWidgetCorner)
            }
            return
        }
        HomeSectionFrame(context, context.getString(R.string.widget_recents_title), session, layout, openHome) {
            when {
                songs.isEmpty() -> HomeEmptyState(
                    context = context,
                    message = context.getString(R.string.widget_recents_empty),
                    session = session,
                    layout = layout,
                    onAction = openHome,
                )
                layout.width < 300.dp && (layout.isNarrow || layout.bodyHeight >= 140.dp) ->
                    StackedCards(songs, layout.width, layout.bodyHeight, spotlight, mini)
                else -> BentoCards(songs, layout.width, layout.bodyHeight, spotlight, mini)
            }
        }
    }

    @Composable
    private fun StackedCards(
        songs: List<WidgetSongItem>,
        width: Dp,
        height: Dp,
        spotlight: @Composable (Dp, Dp, Dp) -> Unit,
        mini: @Composable (WidgetSongItem, Dp, Dp) -> Unit,
    ) {
        val miniHeight = 62.dp
        val count = ((height - min(width, 150.dp)) / (miniHeight + CardGap)).toInt().coerceIn(0, songs.size - 1)
        Column {
            spotlight(width, height - (miniHeight + CardGap) * count, 24.dp)
            songs.drop(1).take(count).forEach { song ->
                Spacer(GlanceModifier.height(CardGap))
                mini(song, width, miniHeight)
            }
        }
    }

    /** La tarjeta grande ocupa dos filas; las pequeñas llenan el resto de la cuadrícula. */
    @Composable
    private fun BentoCards(
        songs: List<WidgetSongItem>,
        width: Dp,
        height: Dp,
        spotlight: @Composable (Dp, Dp, Dp) -> Unit,
        mini: @Composable (WidgetSongItem, Dp, Dp) -> Unit,
    ) {
        val others = songs.drop(1)
        if (others.isEmpty()) {
            spotlight(width, height, 24.dp)
            return
        }
        val belowColumns = ((width + CardGap) / (155.dp + CardGap)).toInt().coerceAtLeast(1)
        val fittingRows = ((height + CardGap) / (64.dp + CardGap)).toInt().coerceIn(2, 6)
        val sideColumns = if (width >= 460.dp && fittingRows == 2) 2 else 1
        val side = others.take(2 * sideColumns)
        val neededRows = 2 + (others.size - side.size + belowColumns - 1) / belowColumns
        // Con pocas canciones la cuadrícula quedaría estirada.
        if (neededRows < fittingRows - 1) {
            StackedCards(songs, width, height, spotlight, mini)
            return
        }
        val rows = minOf(fittingRows, neededRows)
        val rowHeight = (height - CardGap * (rows - 1)) / rows
        val spotlightHeight = rowHeight * 2 + CardGap
        val leadWidth = (width * 0.43f).coerceIn(spotlightHeight * 0.8f, spotlightHeight * 1.35f).coerceAtMost(width * 0.5f)
        val sideRows = side.chunked(sideColumns)
        val sideRowHeight = (spotlightHeight - CardGap * (sideRows.size - 1)) / sideRows.size

        Column {
            Row {
                spotlight(leadWidth, spotlightHeight, (26f * (spotlightHeight / 208.dp)).coerceIn(20f, 26f).dp)
                Spacer(GlanceModifier.width(CardGap))
                Column { CardRows(sideRows, width - leadWidth - CardGap, sideRowHeight, mini) }
            }
            val belowRows = others.drop(side.size).take((rows - 2) * belowColumns).chunked(belowColumns)
            if (belowRows.isNotEmpty()) {
                Spacer(GlanceModifier.height(CardGap))
                CardRows(belowRows, width, rowHeight, mini)
            }
        }
    }

    @Composable
    private fun CardRows(
        rows: List<List<WidgetSongItem>>,
        width: Dp,
        rowHeight: Dp,
        mini: @Composable (WidgetSongItem, Dp, Dp) -> Unit,
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) Spacer(GlanceModifier.height(CardGap))
            val cardWidth = (width - CardGap * (row.size - 1)) / row.size
            Row {
                row.forEachIndexed { column, song ->
                    if (column > 0) Spacer(GlanceModifier.width(CardGap))
                    mini(song, cardWidth, rowHeight)
                }
            }
        }
    }
}
