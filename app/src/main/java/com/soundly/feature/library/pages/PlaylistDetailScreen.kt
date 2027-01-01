package com.soundly.feature.library.pages

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.feature.biblioteca.CreatePlaylistBottomSheet
import com.soundly.feature.library.PlaylistExportResult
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
import com.soundly.ui.componentes.PlaylistExportSheet
import com.soundly.ui.componentes.PlaylistTransferSheet
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.componentes.SoundlyToastState
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.detailViewModel
import com.soundly.ui.theme.SoundlyGlassScrollEffect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    songs: List<Song>,
    ownerName: String,
    viewModel: PlaylistDetailViewModel = detailViewModel(),
    ownerImageUri: Uri?,
    albumArtProvider: (Long) -> Uri = { viewModel.getAlbumArtUri(it) },
    isCloud: Boolean = false,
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
    val context = LocalContext.current
    val density = LocalDensity.current

    val isDownloadsPlaylist = playlist.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID
    val isLocalCloudPlaylist = playlist.id.startsWith(LocalCloudPlaylistStore.ID_PREFIX)
    val isLocalPlaylist = playlist.id.startsWith("playlist_") || playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID
    val isReallyCloud = isDownloadsPlaylist || (!isLocalPlaylist && (isCloud || isLocalCloudPlaylist || playlist.id.startsWith("http") || playlist.id.length > 15 || playlist.id.startsWith("VL") || playlist.id.startsWith("MPREb_") || playlist.id.startsWith("PL") || playlist.id.startsWith("RD") || playlist.id.startsWith("FEmusic_") || playlist.id == "VLLM" || playlist.id == "LM"))
    val cloudSongs by viewModel.cloudSongs.collectAsStateWithLifecycle()
    val isCloudLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()

    LaunchedEffect(playlist.id) {
        if (isReallyCloud) {
            viewModel.loadCloudPlaylist(playlist.id, playlist.name, ownerName)
        }
    }

    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    val cleanPlaylistId = remember(playlist.id) { playlist.id.removePrefix("VL") }
    val isLikesPlaylist = playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || cleanPlaylistId == "LM"
    val isLocalUserPlaylist = playlist.id.startsWith(MusicRepository.USER_PLAYLIST_ID_PREFIX) && !playlist.isAutoGenerated
    val isOwnedYtPlaylist = remember(playlist.id, playlist.isAutoGenerated, isLikesPlaylist, cleanPlaylistId, userPlaylists) {
        !playlist.isAutoGenerated &&
            !isLikesPlaylist &&
            cleanPlaylistId.startsWith("PL") &&
            userPlaylists.any {
                !it.isAutoGenerated && !it.isLikesPlaylist && it.id.removePrefix("VL") == cleanPlaylistId
            }
    }
    val canDeletePlaylist = !isDownloadsPlaylist && (isLocalUserPlaylist || isLocalCloudPlaylist || isOwnedYtPlaylist)
    val canRemoveSongsFromThisPlaylist = isDownloadsPlaylist || isLocalUserPlaylist || isLocalCloudPlaylist || isLikesPlaylist || isOwnedYtPlaylist

    val displaySongs = remember(songs, cloudSongs, isReallyCloud, playlist.id, playlist.name) {
        if (isReallyCloud) {
            cloudSongs.map { s ->
                Song(
                    id = s.id.hashCode().toLong(),
                    title = s.title,
                    artist = s.artist,
                    artistId = generateArtistId(s.artist),
                    album = s.album.ifEmpty { playlist.name },
                    albumId = 0L,
                    dateAdded = 0L,
                    duration = s.durationSeconds * 1000L,
                    path = s.streamUrl?.let { raw ->
                        if (raw.startsWith("file:", ignoreCase = true)) Uri.parse(raw).path ?: raw else raw
                    } ?: s.videoUrl,
                    thumbnailUrl = s.thumbnailUrl
                )
            }
        } else {
            songs
        }
    }

    val handedCover = LocalActiveContainerCover.current
    val handedCoverUri = remember(handedCover) {
        (handedCover as? Uri) ?: (handedCover as? String)?.let(Uri::parse)
    }
    val accentUri = playlist.artworkUri ?: displaySongs.firstOrNull()?.artworkUri ?: handedCoverUri
    val playlistMeta = if (isCloudLoading) "Cargando canciones..." else stringResource(if (displaySongs.size == 1) R.string.song_count_singular else R.string.songs_count, displaySongs.size)
    val scope = rememberCoroutineScope()

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val visibleSongs = remember(displaySongs, searchActive, searchQuery) {
        if (searchActive && searchQuery.isNotBlank()) {
            displaySongs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.artist.contains(searchQuery, ignoreCase = true) ||
                    it.album.contains(searchQuery, ignoreCase = true)
            }
        } else {
            displaySongs
        }
    }

    val listState = rememberLazyListState()
    SoundlyGlassScrollEffect(listState)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseBackground = MaterialTheme.colorScheme.background

    val plColors = rememberAlbumColors(uri = accentUri, isDark = isDark)
    val rawColor = plColors[0]
    val hasColor = rawColor != Color.Transparent

    val targetImmersiveBg = remember(rawColor, isDark, baseBackground) {
        getImmersiveBackgroundColor(rawColor, isDark, baseBackground)
    }
    val immersiveBgState = animateColorAsState(
        targetValue = targetImmersiveBg,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "playlistImmersiveBg"
    )

    val plNameColor = remember(rawColor, isDark) { getDetailNameColor(rawColor, isDark) }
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
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "pl_header" }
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

    val downloadKey = remember(playlist.id) { "playlist:${playlist.id}" }
    val downloadProgressFlow = remember(viewModel, downloadKey) {
        viewModel.activeDownloads.map { it[downloadKey] }.distinctUntilChanged()
    }
    val downloadProgress by downloadProgressFlow.collectAsStateWithLifecycle(initialValue = null)

    val cachedEntryFlow = remember(viewModel, downloadKey) {
        viewModel.downloadedContent.map { list -> list.firstOrNull { it.key == downloadKey } }.distinctUntilChanged()
    }
    val cachedEntry by cachedEntryFlow.collectAsStateWithLifecycle(initialValue = null)

    var showTransferSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showDeletePlaylistDialog by remember { mutableStateOf(false) }
    var isDeletingPlaylist by remember { mutableStateOf(false) }
    var selectedFormat by remember { mutableStateOf("m3u") }

    val headerOptions: List<DetailHeaderOption> = buildList {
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
        add(DetailHeaderOption(Icons.Rounded.PlayArrow, stringResource(R.string.quick_action_play_next)) { playbackViewModel.playNext(displaySongs) })
        add(DetailHeaderOption(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.quick_action_in_queue)) { playbackViewModel.addToQueue(displaySongs) })
        if (playlist.isAutoGenerated) {
            add(
                DetailHeaderOption(Icons.AutoMirrored.Rounded.PlaylistAddCheck, stringResource(R.string.menu_save_as_playlist)) {
                    scope.launch {
                        viewModel.createPlaylistWithSongs(
                            name = playlist.name,
                            artworkSourceUri = accentUri,
                            songIds = displaySongs.map { it.id }
                        )
                    }
                }
            )
        }
        if (!playlist.isAutoGenerated && !isDownloadsPlaylist && (!isReallyCloud || isLocalCloudPlaylist)) {
            add(DetailHeaderOption(Icons.Rounded.Edit, stringResource(R.string.menu_edit)) { showEditSheet = true })
        }
        if (!isDownloadsPlaylist) {
            add(DetailHeaderOption(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.menu_transfer_playlist)) { showTransferSheet = true })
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
                    else -> DetailHeaderOption(Icons.Rounded.Download, stringResource(R.string.quick_action_download)) {
                        viewModel.downloadPlaylist(
                            playlistId = playlist.id,
                            title = playlist.name,
                            owner = ownerName,
                            artworkUrl = playlist.artworkUri?.toString() ?: "",
                            isCloud = isReallyCloud
                        )
                    }
                }
            )
        }
        add(DetailHeaderOption(Icons.Rounded.IosShare, stringResource(R.string.menu_export_playlist)) { showExportSheet = true })
        if (canDeletePlaylist) {
            add(
                DetailHeaderOption(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.menu_delete_playlist),
                    isDestructive = true
                ) {
                    showDeletePlaylistDialog = true
                }
            )
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.exportPlaylist(uri, displaySongs, selectedFormat)
            }
        }
    )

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

        if (isCloudLoading && displaySongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = with(density) { effectiveHeaderHeightPx.toDp() }),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = actionColor)
            }
        }

        SoundlyToast(
            isVisible = exportState != PlaylistExportResult.Idle,
            message = when (val st = exportState) {
                is PlaylistExportResult.Loading -> stringResource(R.string.toast_importing)
                is PlaylistExportResult.Success -> stringResource(R.string.toast_export_success)
                is PlaylistExportResult.Error -> st.message
                else -> ""
            },
            state = when (exportState) {
                is PlaylistExportResult.Loading -> SoundlyToastState.LOADING
                is PlaylistExportResult.Success -> SoundlyToastState.SUCCESS
                is PlaylistExportResult.Error -> SoundlyToastState.ERROR
                else -> SoundlyToastState.INFO
            },
            onDismiss = { viewModel.clearExportState() }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navStackHeight + 16.dp)
        ) {
            item(key = "pl_header", contentType = "header") {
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
                        val plTitle = when (playlist.id) {
                            MusicRepository.LIKED_SONGS_PLAYLIST_ID -> stringResource(R.string.liked_songs_title)
                            CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID -> stringResource(R.string.downloads_playlist_title)
                            else -> playlist.name
                        }
                        if (plTitle.isNotBlank()) {
                            Text(
                                text = plTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = plNameColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            text = playlistMeta,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = plNameColor.copy(alpha = 0.82f)
                        )
                    }
                }
            }
            item(key = "pl_actions", contentType = "actions") {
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
                    onPlay = { if (displaySongs.isNotEmpty()) onPlayCollection(displaySongs, false) },
                    onShuffle = { if (displaySongs.isNotEmpty()) onPlayCollection(displaySongs, true) },
                    leading = {
                        IconButton(
                            onClick = { },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(actionColor.copy(alpha = 0.16f))
                        ) {
                            Icon(imageVector = Icons.Default.AddCircleOutline, contentDescription = null, tint = actionColor, modifier = Modifier.size(20.dp))
                        }
                    }
                )
            }
            itemsIndexed(
                items = visibleSongs,
                key = { index, s -> "playlist_song_${s.id}_$index" },
                contentType = { _, _ -> "playlist_song" }
            ) { index, s ->
                val cancion = remember(s.title, s.artist, s.artworkUri) {
                    Cancion(
                        caratulaUri = s.artworkUri,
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
                            source = SongMenuSource.Playlist(playlist.id, playlist.isAutoGenerated || isDownloadsPlaylist),
                            userPlaylists = userPlaylists,
                            playlistIdsContainingSong = playlistMembershipBySong[s.id].orEmpty(),
                            isFavorite = s.id in favoriteSongIds,
                            onPlayNext = { playbackViewModel.playNext(s) },
                            onAddToQueue = { playbackViewModel.addToQueue(s) },
                            onOpenAlbum = { aId ->
                                if (aId != 0L) onAlbumClick(aId)
                                else if (s.album.isNotBlank()) onCloudAlbumClick("", s.album, s.artist, "")
                            },
                            onOpenArtist = { aId ->
                                if (aId != 0L) onArtistClick(aId)
                                else onCloudArtistClick("", s.artist, "", "")
                            },
                            onAddToPlaylist = { viewModel.addSongToPlaylist(it, s.id) },
                            onRemoveFromPlaylist = { targetPlaylistId ->
                                viewModel.removeSongFromPlaylist(targetPlaylistId, s.id) { removed ->
                                    if (!removed) {
                                        Toast.makeText(context, R.string.playlist_remove_song_error, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onToggleFavorite = { viewModel.toggleSongFavorite(s.id) },
                            onDeleteSong = {
                                if (canRemoveSongsFromThisPlaylist) {
                                    viewModel.removeSongFromPlaylist(playlist.id, s.id) { removed ->
                                        if (!removed) {
                                            Toast.makeText(context, R.string.playlist_remove_song_error, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            showDeleteOption = canRemoveSongsFromThisPlaylist,
                            onViewQueue = onViewQueue
                        )
                    }
                )
            }
        }

        RegisterDetailHeader(
            title = when (playlist.id) {
                MusicRepository.LIKED_SONGS_PLAYLIST_ID -> stringResource(R.string.liked_songs_title)
                CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID -> stringResource(R.string.downloads_playlist_title)
                else -> playlist.name
            },
            subtitle = ownerName.ifBlank { if (playlist.isAutoGenerated || isDownloadsPlaylist) stringResource(R.string.app_name) else stringResource(R.string.label_your_profile) },
            scrollProgress = scrollProgressLambda,
            onBack = onBack,
            options = headerOptions
        )
    }

    if (showTransferSheet) {
        PlaylistTransferSheet(
            playlist = playlist,
            userPlaylists = userPlaylists,
            onDismissRequest = { showTransferSheet = false },
            onTransferToPlaylist = { targetId ->
                viewModel.addSongsToPlaylist(targetId, displaySongs.map { it.id })
            }
        )
    }

    if (showExportSheet) {
        PlaylistExportSheet(
            onDismissRequest = { showExportSheet = false },
            onExportClick = { format ->
                selectedFormat = format
                exportLauncher.launch("${playlist.name}.${format}")
            }
        )
    }

    if (showEditSheet) {
        CreatePlaylistBottomSheet(
            visible = true,
            onDismiss = { showEditSheet = false },
            onCreatePlaylist = { _, _ -> Result.success("") },
            initialPlaylistId = playlist.id,
            initialName = playlist.name,
            initialArtworkUri = playlist.artworkUri,
            onUpdatePlaylist = { id, name, uri ->
                viewModel.updatePlaylist(id, name, uri)
                Result.success(Unit)
            }
        )
    }

    if (showDeletePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingPlaylist) showDeletePlaylistDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.dialog_delete_playlist_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_delete_playlist_message, playlist.name),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                FilledTonalButton(
                    enabled = !isDeletingPlaylist,
                    onClick = {
                        isDeletingPlaylist = true
                        viewModel.deletePlaylist(playlist.id) { deleted ->
                            isDeletingPlaylist = false
                            showDeletePlaylistDialog = false
                            if (deleted) {
                                onBack()
                            } else {
                                Toast.makeText(context, R.string.playlist_delete_error, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text(stringResource(R.string.button_delete))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingPlaylist,
                    onClick = { showDeletePlaylistDialog = false }
                ) {
                    Text(stringResource(R.string.button_cancel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp)
        )
    }
}
