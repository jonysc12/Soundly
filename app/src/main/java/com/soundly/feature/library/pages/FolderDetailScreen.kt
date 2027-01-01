package com.soundly.feature.library.pages

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.feature.library.components.DetailActionsRow
import com.soundly.feature.library.components.DetailBackgroundHeader
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.feature.library.utils.getDetailNameColor
import com.soundly.feature.library.utils.getImmersiveBackgroundColor
import com.soundly.feature.library.utils.rememberAdaptedAccentColor
import com.soundly.feature.library.utils.rememberAlbumColors
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.detailViewModel
import com.soundly.ui.theme.SoundlyGlassScrollEffect

@Composable
fun FolderDetailScreen(
    folderPath: String,
    viewModel: FolderDetailViewModel = detailViewModel(),
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onBack: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> }
) {
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val density = LocalDensity.current
    val songsFlow = remember(viewModel, folderPath) { viewModel.getSongsForFolder(folderPath) }
    val songs by songsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val folderName = remember(folderPath) { folderPath.substringAfterLast("/") }
    val playlistMeta = stringResource(if (songs.size == 1) R.string.song_count_singular else R.string.songs_count, songs.size)
    val favoriteFolderPaths by viewModel.favoriteFolderPaths.collectAsStateWithLifecycle()
    val isFavoriteFolder = folderPath in favoriteFolderPaths
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    val handedCover = LocalActiveContainerCover.current
    val handedCoverUri = remember(handedCover) {
        (handedCover as? Uri) ?: (handedCover as? String)?.let(Uri::parse)
    }
    val accentUri = remember(songs, handedCoverUri) {
        handedCoverUri ?: songs.firstOrNull()?.let { viewModel.getAlbumArtUri(it.albumId) }
    }

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val visibleSongs = remember(songs, searchActive, searchQuery) {
        if (searchActive && searchQuery.isNotBlank()) {
            songs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.artist.contains(searchQuery, ignoreCase = true) ||
                    it.album.contains(searchQuery, ignoreCase = true)
            }
        } else {
            songs
        }
    }

    val searchCloseLabel = stringResource(R.string.menu_search_close)
    val searchInListLabel = stringResource(R.string.menu_search_in_list)
    val headerOptions = remember(searchActive, searchCloseLabel, searchInListLabel) {
        listOf(
            DetailHeaderOption(
                icon = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                label = if (searchActive) searchCloseLabel else searchInListLabel
            ) {
                if (searchActive) {
                    searchQuery = ""
                    searchActive = false
                } else {
                    searchActive = true
                }
            }
        )
    }

    val listState = rememberLazyListState()
    SoundlyGlassScrollEffect(listState)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseBackground = MaterialTheme.colorScheme.background

    val folderColors = rememberAlbumColors(uri = accentUri, isDark = isDark)
    val rawColor = folderColors[0]
    val hasColor = rawColor != Color.Transparent

    val targetImmersiveBg = remember(rawColor, isDark, baseBackground) {
        getImmersiveBackgroundColor(rawColor, isDark, baseBackground)
    }
    val immersiveBgState = animateColorAsState(
        targetValue = targetImmersiveBg,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "folderImmersiveBg"
    )

    val folderNameColor = remember(rawColor, isDark) { getDetailNameColor(rawColor, isDark) }
    val accentColor = rememberAdaptedAccentColor(rawColor, isDark)
    val actionColor = if (hasColor) accentColor else MaterialTheme.colorScheme.onSurfaceVariant

    var headerHeightPx by remember { mutableIntStateOf(0) }
    val configuration = LocalConfiguration.current
    val fallbackHeaderHeightPx = remember(configuration, density) {
        with(density) { (configuration.screenWidthDp.dp / 0.88f + 132.dp).roundToPx() }
    }
    val effectiveHeaderHeightPx = if (headerHeightPx > 0) headerHeightPx else fallbackHeaderHeightPx
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val topBarHeightPx = statusBarHeightPx + with(density) { 56.dp.toPx() }

    val scrollProgressLambda = remember(listState, headerHeightPx, topBarHeightPx) {
        {
            if (headerHeightPx == 0) 0f
            else {
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "f_header" }
                if (item == null) 1f
                else {
                    val scrolled = -item.offset.toFloat()
                    (scrolled / (headerHeightPx - topBarHeightPx)).coerceIn(0f, 1f)
                }
            }
        }
    }

    var overscrollPx by remember { mutableFloatStateOf(0f) }
    val maxOverscrollPx = remember(density) { with(density) { 140.dp.toPx() } }

    val elasticScroll = remember(maxOverscrollPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (overscrollPx <= 0f || available.y >= 0f) return Offset.Zero
                val consumed = available.y.coerceAtLeast(-overscrollPx)
                overscrollPx = (overscrollPx + consumed).coerceAtLeast(0f)
                return Offset(0f, consumed)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                overscrollPx = (overscrollPx + available.y * 0.4f).coerceIn(0f, maxOverscrollPx)
                return Offset(0f, available.y)
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                animate(overscrollPx, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { v, _ -> overscrollPx = v }
                return Velocity.Zero
            }
        }
    }

    val navStackHeight = LocalNavStackHeight.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(immersiveBgState.value) }
            .nestedScroll(elasticScroll)
            .graphicsLayer { translationY = overscrollPx }
    ) {
        DetailBackgroundHeader(
            artUri = accentUri,
            backgroundColorProvider = { immersiveBgState.value },
            scrollProgress = scrollProgressLambda,
            headerHeightPx = effectiveHeaderHeightPx,
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navStackHeight + 16.dp)
        ) {
            item(key = "f_header", contentType = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { headerHeightPx = it.height }
                ) {
                    Spacer(modifier = Modifier.aspectRatio(0.88f).fillMaxWidth())

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 28.dp)
                            .graphicsLayer {
                                alpha = (1f - scrollProgressLambda() * 2.5f).coerceIn(0f, 1f)
                            }
                    ) {
                        if (folderName.isNotBlank()) {
                            Text(
                                text = folderName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = folderNameColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            text = playlistMeta,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = folderNameColor.copy(alpha = 0.82f)
                        )
                    }
                }
            }
            item(key = "f_actions", contentType = "actions") {
                DetailActionsRow(
                    actionColor = actionColor,
                    isSearchActive = searchActive,
                    searchQuery = searchQuery,
                    searchPlaceholder = stringResource(R.string.detail_search_hint),
                    onSearchQueryChange = { searchQuery = it },
                    onExitSearch = {
                        searchQuery = ""
                        searchActive = false
                    },
                    onPlay = { if (songs.isNotEmpty()) onPlayCollection(songs, false) },
                    onShuffle = { if (songs.isNotEmpty()) onPlayCollection(songs, true) },
                    leading = {
                        IconButton(
                            onClick = { viewModel.toggleFolderFavorite(folderPath) },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(actionColor.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = if (isFavoriteFolder) Icons.Default.CheckCircle else Icons.Default.AddCircleOutline,
                                contentDescription = null,
                                tint = if (isFavoriteFolder) accentColor else actionColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                )
            }
            itemsIndexed(
                items = visibleSongs,
                key = { _, s -> "folder_song_${s.id}" },
                contentType = { _, _ -> "folder_song" }
            ) { index, s ->
                val cancion = remember(s.title, s.artist, s.albumId) {
                    Cancion(
                        caratulaUri = viewModel.getAlbumArtUri(s.albumId),
                        titulo = s.title,
                        artista = s.artist
                    )
                }
                ItemCancionAlbum(
                    cancion = cancion,
                    trackNumber = index + 1,
                    onClick = { onPlaySong(s, visibleSongs) },
                    menuContent = {
                        SongOverflowMenuButton(
                            song = s,
                            source = SongMenuSource.Library,
                            userPlaylists = userPlaylists,
                            playlistIdsContainingSong = playlistMembershipBySong[s.id].orEmpty(),
                            isFavorite = s.id in favoriteSongIds,
                            onPlayNext = { playbackViewModel.playNext(s) },
                            onAddToQueue = { playbackViewModel.addToQueue(s) },
                            onOpenAlbum = { aId -> if (aId != 0L) onAlbumClick(aId) },
                            onOpenArtist = { aId -> if (aId != 0L) onArtistClick(aId) },
                            onAddToPlaylist = { viewModel.addSongToPlaylist(it, s.id) },
                            onToggleFavorite = { viewModel.toggleSongFavorite(s.id) },
                            onDeleteSong = {},
                            onViewQueue = onViewQueue
                        )
                    }
                )
            }
        }

        RegisterDetailHeader(
            title = folderName,
            subtitle = folderPath,
            scrollProgress = scrollProgressLambda,
            onBack = onBack,
            options = headerOptions
        )
    }
}
