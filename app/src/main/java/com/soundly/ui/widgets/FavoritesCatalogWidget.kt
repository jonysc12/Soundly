package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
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
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.TextAlign
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.EntryPointAccessors

/** Violeta de la portada de "Me gusta". */
private val LikedAccent = Color(0xFF6A4DFF)

/** "Me gusta" con su portada, el botón blanco y el aleatorio de la app, y las últimas canciones. */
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
    internal fun FavoritesHubContent(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        currentSongId: Long?,
        isPlaying: Boolean,
    ) {
        val size = LocalSize.current
        val layout = HomeWidgetLayout(size)
        val session = snapshot.session
        val list: @Composable (Dp, Dp) -> Unit = { width, height ->
            if (snapshot.favoriteSongs.isEmpty()) {
                EmptyHint(context, session, width)
            } else {
                HomeTrackList(
                    context = context,
                    songs = snapshot.favoriteSongs,
                    width = width,
                    height = height,
                    session = session,
                    currentSongId = currentSongId,
                    isPlaying = isPlaying,
                    showRank = false,
                    onClick = { playCatalogSong(it, PlayCatalogSongAction.SOURCE_FAVORITES) },
                )
            }
        }
        // Por debajo de este ancho la lista no cabe al lado de la portada.
        val isSlim = layout.width < 290.dp
        HomeWidgetFrame(session, layout.margin) {
            when {
                isSlim && size.height < 300.dp ->
                    LikedPanel(context, snapshot, layout.width, layout.height, centered = true)
                isSlim || size.height >= 250.dp -> {
                    val headerHeight = if (isSlim) min(layout.width * 1.15f, layout.height * 0.55f) else 108.dp
                    Column(modifier = GlanceModifier.fillMaxSize()) {
                        if (isSlim) {
                            LikedPanel(context, snapshot, layout.width, headerHeight, centered = true)
                        } else {
                            LikedHeader(context, snapshot, layout.width, headerHeight)
                        }
                        Spacer(GlanceModifier.height(12.dp))
                        list(layout.width, layout.height - headerHeight - 12.dp)
                    }
                }
                else -> {
                    val panelWidth = (layout.width * 0.38f).coerceIn(112.dp, 168.dp)
                    Row(modifier = GlanceModifier.fillMaxSize()) {
                        LikedPanel(context, snapshot, panelWidth, layout.height, centered = false)
                        Spacer(GlanceModifier.width(16.dp))
                        Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                            list(layout.width - panelWidth - 16.dp, layout.height)
                        }
                    }
                }
            }
        }
    }

    /** Portada arriba, nombre y botones debajo. */
    @Composable
    private fun LikedPanel(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        width: Dp,
        height: Dp,
        centered: Boolean,
    ) {
        val fonts = snapshot.session.fonts
        val titleSize = if (height >= 140.dp) 16f else 14f
        val buttonHeight = if (height >= 140.dp) 38.dp else 32.dp
        val titleHeight = context.homeTextHeight(fonts, WidgetFontWeight.Bold, titleSize)
        val countHeight = context.homeTextHeight(fonts, WidgetFontWeight.Regular, 12.5f)
        val withoutCount = height - titleHeight - buttonHeight - 14.dp
        val showCount = withoutCount - countHeight >= 44.dp
        val cover = min(if (showCount) withoutCount - countHeight else withoutCount, width).coerceAtLeast(28.dp)
        Column(
            modifier = GlanceModifier.width(width).height(height),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            LikedCover(context, cover)
            Spacer(GlanceModifier.defaultWeight())
            LikedTexts(context, snapshot, width, titleSize, 12.5f, showCount)
            Spacer(GlanceModifier.height(8.dp))
            LikedButtons(context, snapshot.session, width, buttonHeight)
        }
    }

    /** Portada a la izquierda y el resto a su lado, para los tamaños altos. */
    @Composable
    private fun LikedHeader(context: Context, snapshot: WidgetCatalogSnapshot, width: Dp, height: Dp) {
        val sideWidth = width - height - 16.dp
        Row(modifier = GlanceModifier.width(width).height(height)) {
            LikedCover(context, height)
            Spacer(GlanceModifier.width(16.dp))
            Column(modifier = GlanceModifier.width(sideWidth).height(height)) {
                Spacer(GlanceModifier.defaultWeight())
                LikedTexts(context, snapshot, sideWidth, 21f, 14f, showCount = true)
                Spacer(GlanceModifier.defaultWeight())
                LikedButtons(context, snapshot.session, sideWidth, 42.dp)
            }
        }
    }

    @Composable
    private fun LikedCover(context: Context, size: Dp) {
        Image(
            provider = ImageProvider(HomeWidgetArt.likedCover(context, size, size * 0.22f)),
            contentDescription = context.getString(R.string.liked_songs_title),
            modifier = GlanceModifier.size(size).clickable(openLikes(context)),
            contentScale = ContentScale.Fit,
        )
    }

    @Composable
    private fun LikedTexts(
        context: Context,
        snapshot: WidgetCatalogSnapshot,
        width: Dp,
        titleSize: Float,
        countSize: Float,
        showCount: Boolean,
    ) {
        val fonts = snapshot.session.fonts
        val palette = WidgetArtRenderer.showcasePalette(snapshot.session, null)
        HomeText(
            context = context,
            text = context.getString(R.string.liked_songs_title),
            fonts = fonts,
            color = palette.titleColor,
            size = titleSize,
            maxWidth = width,
            weight = WidgetFontWeight.Bold,
        )
        if (showCount) {
            HomeText(
                context = context,
                text = context.getString(R.string.widget_song_count, snapshot.favoriteCount),
                fonts = fonts,
                color = palette.subtitleColor,
                size = countSize,
                maxWidth = width,
            )
        }
    }

    @Composable
    private fun LikedButtons(context: Context, session: WidgetSessionState, width: Dp, height: Dp) {
        val palette = WidgetArtRenderer.showcasePalette(session, null)
        val playWidth = min(width - height - 8.dp, 128.dp)
        val shuffleFill = LikedAccent.copy(alpha = if (session.isDark) 0.24f else 0.14f).compositeOver(palette.homeBackground)
        val shuffleInk = if (session.isDark) ensureContrastByLightening(LikedAccent, wcagLuminance(shuffleFill)) else LikedAccent
        Row(verticalAlignment = Alignment.CenterVertically) {
            HomePill(
                context = context,
                label = context.getString(R.string.widget_play),
                iconRes = R.drawable.ic_play_rounded,
                width = playWidth,
                height = height,
                maxTextWidth = playWidth - 20.dp,
                session = session,
                isPrimary = true,
                onClick = actionRunCallback<PlayPlaylistAction>(
                    actionParametersOf(
                        PlayPlaylistAction.KEY_PLAYLIST_ID to MusicRepository.LIKED_SONGS_PLAYLIST_ID,
                        PlayPlaylistAction.KEY_PLAYLIST_NAME to context.getString(R.string.liked_songs_title),
                        PlayPlaylistAction.KEY_SHUFFLE to false,
                    )
                ),
            )
            Spacer(GlanceModifier.width(8.dp))
            WidgetIconButton(
                iconRes = R.drawable.ic_shuffle,
                contentDescription = context.getString(R.string.cd_shuffle),
                tint = shuffleInk,
                onClick = actionRunCallback<ShuffleFavoritesAction>(),
                buttonSize = height,
                iconSize = height * 0.46f,
                backgroundColor = shuffleFill,
            )
        }
    }

    @Composable
    private fun EmptyHint(context: Context, session: WidgetSessionState, width: Dp) {
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HomeText(
                context = context,
                text = context.getString(R.string.widget_favorites_empty),
                fonts = session.fonts,
                color = WidgetArtRenderer.showcasePalette(session, null).subtitleColor,
                size = 13.5f,
                maxWidth = width,
                maxLines = 3,
                align = TextAlign.Center,
            )
        }
    }

    private fun openLikes(context: Context) =
        WidgetLaunchRequests.action(context, WidgetDestination.Playlist(MusicRepository.LIKED_SONGS_PLAYLIST_ID))
}
