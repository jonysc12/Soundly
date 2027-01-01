package com.soundly.feature.library.pages

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.AlbumDetailUiState
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.cloud.forceSquareHighRes
import com.soundly.data.model.Album
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.model.splitArtistNames
import com.soundly.feature.library.components.DetailActionsRow
import com.soundly.feature.library.components.DetailBackgroundHeader
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.feature.library.utils.getDetailNameColor
import com.soundly.feature.library.utils.getImmersiveBackgroundColor
import com.soundly.feature.library.utils.rememberAdaptedAccentColor
import com.soundly.feature.library.utils.rememberAlbumColors
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.AlbumAddToPlaylistSheet
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.SelectArtistDialog
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemAlbum
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.detailViewModel
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.SoundlyGlassScrollEffect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private data class PreparedAlbumSection(
    val key: String,
    val sectionPrefix: String,
    val title: String,
    val items: List<PreparedAlbumSectionCard>
)

private data class PreparedAlbumSectionCard(
    val raw: CloudHomeItem,
    val album: Album,
    val artUri: Uri
)

@Composable
fun AlbumDetailScreen(
    albumId: Long,
    cloudAlbumId: String? = null,
    cloudTitle: String? = null,
    cloudArtist: String? = null,
    cloudThumbnailUrl: String? = null,
    viewModel: AlbumDetailViewModel = detailViewModel(),
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onBack: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> }
) {
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val lyricsViewModel: com.soundly.ui.screens.settings.pages.LyricsViewModel = hiltViewModel()
    val albums by viewModel.albums.collectAsStateWithLifecycle()

    val isCloud = !cloudAlbumId.isNullOrBlank() || !cloudTitle.isNullOrBlank()
    val finalAlbumId = albumId
    val localSongsFlow = remember(viewModel, finalAlbumId, isCloud) {
        if (isCloud) flowOf(emptyList()) else viewModel.getSongsForAlbum(finalAlbumId)
    }
    val localSongs by localSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val cloudDetail by viewModel.cloudAlbumDetail.collectAsStateWithLifecycle()
    val isCloudLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()

    LaunchedEffect(cloudAlbumId, cloudTitle) {
        if (isCloud) {
            viewModel.loadCloudAlbumDetail(cloudAlbumId ?: "", cloudTitle ?: "", cloudArtist ?: "")
        }
    }

    val cloudArtUrl = cloudThumbnailUrl?.takeIf { it.isNotBlank() }
        ?: cloudDetail?.thumbnailUrl?.takeIf { it.isNotBlank() }

    val songs = remember(localSongs, cloudDetail, isCloud, cloudArtUrl, cloudTitle) {
        if (isCloud) {
            cloudDetail?.songs?.map { s ->
                Song(
                    id = s.id.hashCode().toLong(),
                    title = s.title,
                    artist = s.artist,
                    artistId = generateArtistId(s.artist),
                    album = s.album.ifEmpty { cloudTitle ?: "" },
                    albumId = 0L,
                    dateAdded = 0L,
                    duration = s.durationSeconds * 1000L,
                    path = s.streamUrl?.let { raw ->
                        if (raw.startsWith("file:", ignoreCase = true)) Uri.parse(raw).path ?: raw else raw
                    } ?: s.videoUrl,
                    thumbnailUrl = (if (!cloudArtUrl.isNullOrBlank() && (s.thumbnailUrl.isBlank() || s.thumbnailUrl.contains("i.ytimg.com"))) cloudArtUrl else s.thumbnailUrl.ifBlank { cloudArtUrl ?: "" })
                        .forceSquareHighRes()
                )
            } ?: emptyList()
        } else {
            localSongs
        }
    }

    val album = remember(albums, finalAlbumId, cloudTitle, cloudArtist, cloudArtUrl, isCloud, songs.size) {
        if (isCloud) {
            Album(
                id = 0L,
                name = cloudTitle ?: "Album",
                artist = cloudArtist ?: "",
                songCount = songs.size,
                artworkUri = if (!cloudArtUrl.isNullOrBlank()) Uri.parse(cloudArtUrl.forceSquareHighRes()) else null
            )
        } else {
            albums.find { it.id == finalAlbumId }
        }
    }

    val favoriteAlbumIds by viewModel.favoriteAlbumIds.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()

    val downloadKey = remember(isCloud, cloudAlbumId, finalAlbumId) {
        when {
            isCloud && !cloudAlbumId.isNullOrBlank() -> "album:$cloudAlbumId"
            !isCloud && finalAlbumId != 0L -> "album:$finalAlbumId"
            else -> ""
        }
    }
    val downloadProgressFlow = remember(viewModel, downloadKey) {
        if (downloadKey.isBlank()) flowOf(null)
        else viewModel.activeDownloads.map { it[downloadKey] }.distinctUntilChanged()
    }
    val downloadProgress by downloadProgressFlow.collectAsStateWithLifecycle(initialValue = null)

    val cachedEntryFlow = remember(viewModel, downloadKey) {
        if (downloadKey.isBlank()) flowOf(null)
        else viewModel.downloadedContent.map { list -> list.firstOrNull { it.key == downloadKey } }.distinctUntilChanged()
    }
    val cachedEntry by cachedEntryFlow.collectAsStateWithLifecycle(initialValue = null)

    val albumArtistNames = remember(album?.artist) {
        album?.artist?.let { splitArtistNames(it) } ?: emptyList()
    }

    val isFavorite = finalAlbumId in favoriteAlbumIds
    val handedCover = LocalActiveContainerCover.current
    val artUri = remember(album?.id, cloudThumbnailUrl, cloudArtUrl, handedCover) {
        if (album?.id != 0L && album?.id != null) viewModel.getAlbumArtUri(album.id)
        else if (!cloudArtUrl.isNullOrBlank()) Uri.parse(cloudArtUrl.forceSquareHighRes())
        else if (!cloudThumbnailUrl.isNullOrBlank()) Uri.parse(cloudThumbnailUrl.forceSquareHighRes())
        else (handedCover as? Uri) ?: (handedCover as? String)?.let(Uri::parse)
    }

    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showArtistChoice by remember { mutableStateOf(false) }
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

    val headerOptions: List<DetailHeaderOption> = if (album == null) emptyList() else buildList {
        add(
            DetailHeaderOption(
                icon = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                label = if (searchActive) stringResource(R.string.menu_search_close) else stringResource(R.string.menu_search_in_list)
            ) {
                if (searchActive) {
                    searchQuery = ""
                    searchActive = false
                } else {
                    searchActive = true
                }
            }
        )
        add(DetailHeaderOption(Icons.Rounded.PlayArrow, stringResource(R.string.quick_action_play_next)) { playbackViewModel.playNext(songs) })
        add(DetailHeaderOption(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.quick_action_in_queue)) { playbackViewModel.addToQueue(songs) })
        add(
            DetailHeaderOption(
                icon = if (isFavorite) Icons.Rounded.DeleteOutline else Icons.Rounded.AddCircleOutline,
                label = if (isFavorite) stringResource(R.string.library_remove_album) else stringResource(R.string.library_add_album)
            ) { viewModel.toggleAlbumFavorite(finalAlbumId) }
        )
        add(DetailHeaderOption(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.menu_add_to_playlist)) { showAddToPlaylist = true })
        add(
            when {
                downloadProgress != null -> DetailHeaderOption(
                    icon = Icons.Rounded.Close,
                    label = stringResource(
                        R.string.quick_action_download_progress,
                        downloadProgress!!.overallPercent
                    ),
                    progress = downloadProgress!!.overallPercent / 100f
                ) {
                    viewModel.cancelDownload(downloadKey)
                }
                cachedEntry != null && (cachedEntry!!.isComplete || cachedEntry!!.isLocal) ->
                    DetailHeaderOption(
                        icon = Icons.Rounded.DeleteOutline,
                        label = stringResource(R.string.quick_action_remove_download)
                    ) {
                        viewModel.removeDownload(downloadKey)
                    }
                else -> DetailHeaderOption(
                    icon = Icons.Rounded.Download,
                    label = stringResource(R.string.quick_action_download)
                ) {
                    viewModel.downloadAlbum(
                        isCloud = isCloud,
                        cloudAlbumId = cloudAlbumId ?: "",
                        title = album.name,
                        artist = album.artist,
                        artworkUrl = cloudThumbnailUrl ?: "",
                        localAlbumId = finalAlbumId
                    )
                }
            }
        )
        if (albumArtistNames.isNotEmpty()) {
            add(
                DetailHeaderOption(
                    icon = Icons.Rounded.Person,
                    label = if (albumArtistNames.size > 1) stringResource(R.string.menu_go_to_artist_multiple) else stringResource(R.string.menu_go_to_artist)
                ) {
                    if (albumArtistNames.size > 1) {
                        showArtistChoice = true
                    } else {
                        onArtistClick(generateArtistId(albumArtistNames.first()))
                    }
                }
            )
        }
    }

    val otherAlbums = remember(albums, finalAlbumId, album?.artist, isCloud) {
        if (isCloud) emptyList() else albums.filter { it.artist == album?.artist && it.id != finalAlbumId }
    }

    AlbumDetailContent(
        album = album,
        songs = visibleSongs,
        cloudAlbumId = cloudAlbumId,
        isCloudLoading = isCloudLoading,
        cloudDetail = cloudDetail,
        isSearchActive = searchActive,
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        onExitSearch = {
            searchQuery = ""
            searchActive = false
        },
        otherAlbums = otherAlbums,
        artUri = artUri,
        isFavorite = isFavorite,
        favoriteSongIds = favoriteSongIds,
        userPlaylists = userPlaylists,
        playlistMembershipBySong = playlistMembershipBySong,
        getAlbumArtUri = viewModel::getAlbumArtUri,
        onAlbumClick = onAlbumClick,
        onArtistClick = onArtistClick,
        onCloudAlbumClick = onCloudAlbumClick,
        onCloudArtistClick = onCloudArtistClick,
        onBack = onBack,
        onToggleFavorite = { viewModel.toggleAlbumFavorite(finalAlbumId) },
        headerOptions = headerOptions,
        onPlaySong = { s, q ->
            lyricsViewModel.setMusicVideoEnabled(false)
            onPlaySong(s, q)
        },
        onPlayCollection = { q, shuf ->
            lyricsViewModel.setMusicVideoEnabled(false)
            onPlayCollection(q, shuf)
        },
        onPlayNext = { playbackViewModel.playNext(it) },
        onAddToQueue = { playbackViewModel.addToQueue(it) },
        onAddSongToPlaylist = { playlistId, songId -> viewModel.addSongToPlaylist(playlistId, songId) },
        onToggleSongFavorite = { viewModel.toggleSongFavorite(it) },
        onHideSong = { viewModel.hideSong(it) },
        onViewQueue = onViewQueue
    )

    if (showAddToPlaylist) {
        AlbumAddToPlaylistSheet(
            userPlaylists = userPlaylists,
            onDismissRequest = { showAddToPlaylist = false },
            onAddSongsToPlaylist = { playlistId -> viewModel.addSongsToPlaylist(playlistId, songs.map { it.id }) }
        )
    }

    if (showArtistChoice) {
        SelectArtistDialog(
            artistNames = albumArtistNames,
            onDismissRequest = { showArtistChoice = false },
            onSelectArtist = { name -> onArtistClick(generateArtistId(name)) }
        )
    }
}

@Composable
private fun AlbumDetailContent(
    album: Album?,
    songs: List<Song>,
    cloudAlbumId: String? = null,
    isCloudLoading: Boolean = false,
    cloudDetail: AlbumDetailUiState? = null,
    isSearchActive: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    onExitSearch: () -> Unit = {},
    otherAlbums: List<Album>,
    artUri: Uri?,
    isFavorite: Boolean,
    favoriteSongIds: Set<Long>,
    userPlaylists: List<Playlist>,
    playlistMembershipBySong: Map<Long, Set<String>>,
    getAlbumArtUri: (Long) -> Uri,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit,
    onCloudArtistClick: (String, String, String, String) -> Unit,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    headerOptions: List<DetailHeaderOption>,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddSongToPlaylist: (String, Long) -> Unit,
    onToggleSongFavorite: (Long) -> Unit,
    onHideSong: (Long) -> Unit,
    onViewQueue: () -> Unit
) {
    val listState = rememberLazyListState()
    SoundlyGlassScrollEffect(listState)
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseBackground = MaterialTheme.colorScheme.background

    val albumColors = rememberAlbumColors(uri = artUri, isDark = isDark)
    val rawColor = albumColors[0]
    val hasColor = rawColor != Color.Transparent

    val targetImmersiveBg = remember(rawColor, isDark, baseBackground) {
        getImmersiveBackgroundColor(rawColor, isDark, baseBackground)
    }
    val immersiveBgState = animateColorAsState(
        targetValue = targetImmersiveBg,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "albumImmersiveBg"
    )

    val albumNameColor = remember(rawColor, isDark) { getDetailNameColor(rawColor, isDark) }
    val accentColor = rememberAdaptedAccentColor(rawColor, isDark)
    val actionColor = if (hasColor) accentColor else MaterialTheme.colorScheme.onSurfaceVariant

    val preparedSections = remember(cloudDetail, cloudAlbumId) {
        cloudDetail?.sections?.mapIndexedNotNull { sIdx, section ->
            val normTitle = section.title.trim().lowercase()
            val isSongsTitle = normTitle == "canciones" || normTitle == "tracks" || normTitle == "songs"
            val isVideoTitle = normTitle.contains("vídeo") || normTitle.contains("video")
            if (isSongsTitle || isVideoTitle) return@mapIndexedNotNull null
            val cards = section.items
                .filter { it.type != ResultType.VIDEO }
                .map { item ->
                    val uri = if (item.thumbnailUrl.isNotBlank()) Uri.parse(item.thumbnailUrl) else Uri.EMPTY
                    PreparedAlbumSectionCard(
                        raw = item,
                        album = Album(
                            id = item.id.hashCode().toLong(),
                            name = item.title,
                            artist = item.subtitle,
                            songCount = 0,
                            artworkUri = if (uri != Uri.EMPTY) uri else null
                        ),
                        artUri = uri
                    )
                }
            if (cards.isEmpty()) return@mapIndexedNotNull null
            PreparedAlbumSection(
                key = "album_section_${sIdx}_${section.title}",
                sectionPrefix = "album_cloud_${cloudAlbumId ?: "local"}_$sIdx",
                title = section.title,
                items = cards
            )
        }.orEmpty()
    }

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
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "album_header" }
                if (item == null) 1f
                else {
                    val scrolled = -item.offset.toFloat()
                    (scrolled / (headerHeightPx - topBarHeightPx)).coerceIn(0f, 1f)
                }
            }
        }
    }

    val navStackHeight = LocalNavStackHeight.current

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(immersiveBgState.value) }
            .nestedScroll(elasticScroll)
            .graphicsLayer { translationY = overscrollPx }
    ) {
        DetailBackgroundHeader(
            artUri = artUri,
            backgroundColorProvider = { immersiveBgState.value },
            scrollProgress = scrollProgressLambda,
            headerHeightPx = effectiveHeaderHeightPx,
        )

        if (isCloudLoading && songs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = with(density) { effectiveHeaderHeightPx.toDp() }),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = actionColor)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navStackHeight + 16.dp)
        ) {
            item(key = "album_header", contentType = "header") {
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
                        album?.let {
                            if (it.name.isNotBlank()) {
                                Text(
                                    text = it.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = albumNameColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            val countRes = if (it.songCount == 1) R.string.song_count_singular else R.string.songs_count
                            Text(
                                text = stringResource(countRes, it.songCount),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = albumNameColor.copy(alpha = 0.82f)
                            )
                        }
                    }
                }
            }

            item(key = "album_actions", contentType = "actions") {
                DetailActionsRow(
                    actionColor = actionColor,
                    isSearchActive = isSearchActive,
                    searchQuery = searchQuery,
                    searchPlaceholder = stringResource(R.string.detail_search_hint),
                    onSearchQueryChange = onSearchQueryChange,
                    onExitSearch = onExitSearch,
                    onPlay = { if (songs.isNotEmpty()) onPlayCollection(songs, false) },
                    onShuffle = { if (songs.isNotEmpty()) onPlayCollection(songs, true) },
                    leading = {
                        IconButton(
                            onClick = onToggleFavorite,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(actionColor.copy(alpha = 0.16f))
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.CheckCircle else Icons.Default.AddCircleOutline,
                                contentDescription = null,
                                tint = if (isFavorite) MaterialTheme.colorScheme.primary else actionColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                )
            }

            itemsIndexed(
                items = songs,
                key = { index, song -> "album_song_${song.id}_$index" },
                contentType = { _, _ -> "album_song" }
            ) { index, song ->
                val cancion = remember(song.title, song.artist, song.artworkUri) {
                    Cancion(
                        caratulaUri = song.artworkUri,
                        titulo = song.title,
                        artista = song.artist
                    )
                }
                ItemCancionAlbum(
                    cancion = cancion,
                    trackNumber = index + 1,
                    onClick = { onPlaySong(song, songs) },
                    menuContent = {
                        SongOverflowMenuButton(
                            song = song,
                            source = SongMenuSource.Library,
                            userPlaylists = userPlaylists,
                            playlistIdsContainingSong = playlistMembershipBySong[song.id].orEmpty(),
                            isFavorite = song.id in favoriteSongIds,
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                            onOpenAlbum = { aId ->
                                if (aId != 0L) onAlbumClick(aId)
                                else if (song.album.isNotBlank()) onCloudAlbumClick("", song.album, song.artist, "")
                            },
                            onOpenArtist = { aId ->
                                if (aId != 0L) onArtistClick(aId)
                                else onCloudArtistClick("", song.artist, "", "")
                            },
                            onAddToPlaylist = { playlistId -> onAddSongToPlaylist(playlistId, song.id) },
                            onToggleFavorite = { onToggleSongFavorite(song.id) },
                            onDeleteSong = { onHideSong(song.id) },
                            onViewQueue = onViewQueue
                        )
                    }
                )
            }

            if (otherAlbums.isNotEmpty()) {
                item(key = "more_artist_header", contentType = "section_title") {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        text = stringResource(R.string.library_option_albums),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .padding(top = 12.dp, bottom = 12.dp)
                    )
                }
                item(key = "more_artist_row", contentType = "related_row") {
                    WithContainerSection("album_more_${album?.id ?: 0L}") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(items = otherAlbums, key = { it.id }, contentType = { "related_album" }) { otherAlbum ->
                                Box(Modifier.width(160.dp)) {
                                    ItemAlbum(
                                        album = otherAlbum,
                                        caratulaUri = otherAlbum.artworkUri ?: getAlbumArtUri(otherAlbum.id),
                                        onClick = { onAlbumClick(otherAlbum.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            preparedSections.forEach { section ->
                item(key = section.key, contentType = "album_section") {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 12.dp)
                    )
                    WithContainerSection(section.sectionPrefix) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = section.items,
                                key = { it.raw.id },
                                contentType = { "album_section_item" }
                            ) { card ->
                                Box(Modifier.width(160.dp)) {
                                    ItemAlbum(
                                        album = card.album,
                                        caratulaUri = card.artUri,
                                        onClick = {
                                            val item = card.raw
                                            if (item.type == ResultType.ARTIST) {
                                                onCloudArtistClick(item.id, item.title, item.thumbnailUrl, item.videoUrl)
                                            } else {
                                                onCloudAlbumClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        RegisterDetailHeader(
            title = album?.name ?: "",
            subtitle = album?.artist,
            scrollProgress = scrollProgressLambda,
            onBack = onBack,
            options = headerOptions
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AlbumDetailScreenPreview() {
    val dummyAlbum = Album(id = 1, name = "Album de Prueba", artist = "Artista de Prueba", songCount = 5)
    val dummySongs = listOf(
        Song(id = 1, title = "Canción 1", artist = "Artista de Prueba", artistId = 1, album = "Album de Prueba", albumId = 1, dateAdded = 0, duration = 180000, path = ""),
        Song(id = 2, title = "Canción 2", artist = "Artista de Prueba", artistId = 1, album = "Album de Prueba", albumId = 1, dateAdded = 0, duration = 200000, path = "")
    )
    SoundlyTheme(darkTheme = true) {
        AlbumDetailContent(
            album = dummyAlbum,
            songs = dummySongs,
            otherAlbums = emptyList(),
            artUri = null,
            isFavorite = true,
            favoriteSongIds = setOf(1),
            userPlaylists = emptyList(),
            playlistMembershipBySong = emptyMap(),
            getAlbumArtUri = { Uri.EMPTY },
            onAlbumClick = {},
            onArtistClick = {},
            onBack = {},
            onToggleFavorite = {},
            headerOptions = emptyList(),
            onPlaySong = { _, _ -> },
            onPlayCollection = { _, _ -> },
            onPlayNext = {},
            onAddToQueue = {},
            onAddSongToPlaylist = { _, _ -> },
            onToggleSongFavorite = {},
            onHideSong = {},
            onViewQueue = {},
            onCloudAlbumClick = { _, _, _, _ -> },
            onCloudArtistClick = { _, _, _, _ -> }
        )
    }
}
