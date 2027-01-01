package com.soundly.feature.biblioteca

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.CachedContentType
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.MusicRepository
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.data.spotify.SpotifyImportEvent
import com.soundly.feature.biblioteca.pages.LibraryEntryActions
import com.soundly.feature.biblioteca.pages.LibraryOfflinePage
import com.soundly.feature.biblioteca.pages.LibraryOnlinePage
import com.soundly.feature.biblioteca.pages.OnlineLibraryLoading
import com.soundly.feature.biblioteca.pages.source
import com.soundly.feature.library.components.MediaActionsViewModel
import com.soundly.feature.library.pages.AlbumDetailScreen
import com.soundly.feature.library.pages.ArtistDetailScreen
import com.soundly.feature.library.pages.FolderDetailScreen
import com.soundly.feature.library.pages.PlaylistDetailScreen
import com.soundly.home.ui.DetailDestination
import com.soundly.home.ui.HomeBarAvatar
import com.soundly.home.ui.HomeDetailMochiHost
import com.soundly.home.ui.rememberHomeDetailNavigator
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.componentes.SoundlyToastState
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.consumePendingContainerTransformKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private fun isCloudPlaylistId(id: String): Boolean =
    classifyBibliotecaPlaylistOrigin(id) != BibliotecaPlaylistOrigin.LOCAL_DEVICE

@Composable
internal fun BibliotecaPage(
    avatar: HomeBarAvatar,
    viewModel: BibliotecaViewModel = hiltViewModel(),
    onDetailVisibilityChanged: (Boolean) -> Unit = {},
    onArtistEdgeToEdgeChanged: (Boolean) -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> },
    onViewQueue: () -> Unit = {},
    externalArtistRequest: Long? = null,
    onExternalRequestConsumed: () -> Unit = {},
    onCurrentArtistChanged: (Long?) -> Unit = {},
    isHostPageVisible: Boolean = true
) {
    val navigator = rememberHomeDetailNavigator("biblioteca")
    val currentDetail = navigator.lastOrNull()

    val onDetailVisibilityChangedStable = remember(onDetailVisibilityChanged) { { v: Boolean -> onDetailVisibilityChanged(v) } }
    val onArtistEdgeToEdgeChangedStable = remember(onArtistEdgeToEdgeChanged) { { v: Boolean -> onArtistEdgeToEdgeChanged(v) } }
    val onPlaySongStable = remember(onPlaySong) { { s: Song, q: List<Song> -> onPlaySong(s, q) } }
    val onPlayCollectionStable = remember(onPlayCollection) { { q: List<Song>, b: Boolean -> onPlayCollection(q, b) } }
    val onViewQueueStable = remember(onViewQueue) { { onViewQueue() } }

    LaunchedEffect(currentDetail) {
        onCurrentArtistChanged((currentDetail as? DetailDestination.Artist)?.id)
    }

    val isDetailVisible = currentDetail != null
    val isArtistDetailVisible = currentDetail is DetailDestination.Artist ||
        currentDetail is DetailDestination.CloudArtist ||
        currentDetail is DetailDestination.ArtistCatalog

    val openDetail: (DetailDestination) -> Unit = remember(navigator) { navigator::open }
    val popDetail: () -> Unit = remember(navigator) { navigator::pop }

    val onAlbumNav: (Long) -> Unit = remember(openDetail) { { openDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey())) } }
    val onArtistNav: (Long) -> Unit = remember(openDetail) { { openDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey())) } }
    val onPlaylistNav: (String) -> Unit = remember(openDetail) { { openDetail(DetailDestination.Playlist(it, transitionKey = consumePendingContainerTransformKey())) } }
    val onFolderNav: (String) -> Unit = remember(openDetail) { { openDetail(DetailDestination.Folder(it, transitionKey = consumePendingContainerTransformKey())) } }
    val onCloudAlbumNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, t, a, thumb -> openDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onCloudArtistNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, n, thumb, url -> openDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onCloudPlaylistNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, t, u, thumb -> openDetail(DetailDestination.CloudPlaylist(id, t, u, thumb, transitionKey = consumePendingContainerTransformKey())) }
    }

    LaunchedEffect(externalArtistRequest, isHostPageVisible) {
        if (isHostPageVisible) {
            externalArtistRequest?.let {
                openDetail(DetailDestination.Artist(it))
                onExternalRequestConsumed()
            }
        }
    }

    LaunchedEffect(isDetailVisible) {
        onDetailVisibilityChangedStable(isDetailVisible)
    }
    LaunchedEffect(isArtistDetailVisible) {
        onArtistEdgeToEdgeChangedStable(isArtistDetailVisible)
    }

    val backStackCoordinator = LocalBackStackCoordinator.current
    val backHandlerEnabled = navigator.isNotEmpty() && isHostPageVisible && !backStackCoordinator.isOverlayActive

    DisposableEffect(Unit) {
        onDispose {
            onDetailVisibilityChangedStable(false)
            onArtistEdgeToEdgeChangedStable(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeDetailMochiHost(
            navigator = navigator,
            avatar = avatar,
            backEnabled = backHandlerEnabled,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            root = {
                BibliotecaMainContent(
                    viewModel = viewModel,
                    backEnabled = isHostPageVisible && !isDetailVisible && !backStackCoordinator.isOverlayActive,
                    onPlaylistClick = onPlaylistNav,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onFolderClick = onFolderNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onCloudPlaylistClick = onCloudPlaylistNav,
                    onPlaySong = onPlaySongStable,
                )
            },
        ) { destination ->
            when (destination) {
                is DetailDestination.Album -> DetailContainerTarget(key = destination.transitionKey) {
                    AlbumDetailScreen(
                        albumId = destination.id,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.Artist -> DetailContainerTarget(
                    key = destination.transitionKey,
                    isDarkContainer = true,
                ) {
                    ArtistDetailScreen(
                        artistId = destination.id,
                        artistNameHint = destination.name,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onCloudPlaylistClick = onCloudPlaylistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.Playlist -> DetailContainerTarget(key = destination.transitionKey) {
                    BibliotecaPlaylistDetailHost(
                        playlistId = destination.id,
                        viewModel = viewModel,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.CloudAlbum -> DetailContainerTarget(key = destination.transitionKey) {
                    AlbumDetailScreen(
                        albumId = 0L,
                        cloudAlbumId = destination.id,
                        cloudTitle = destination.title,
                        cloudArtist = destination.artist,
                        cloudThumbnailUrl = destination.thumbnailUrl,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.CloudArtist -> DetailContainerTarget(
                    key = destination.transitionKey,
                    isDarkContainer = true,
                ) {
                    ArtistDetailScreen(
                        artistId = 0L,
                        cloudArtistId = destination.id,
                        cloudName = destination.name,
                        cloudThumbnailUrl = destination.thumbnailUrl,
                        cloudUrl = destination.url,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onCloudPlaylistClick = onCloudPlaylistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.CloudPlaylist -> DetailContainerTarget(key = destination.transitionKey) {
                    val cloudPlaylist = remember(destination.id, destination.title, destination.thumbnailUrl) {
                        Playlist(
                            id = destination.id,
                            name = destination.title,
                            songCount = 0,
                            isAutoGenerated = false,
                            artworkUri = if (destination.thumbnailUrl.isNotEmpty()) Uri.parse(destination.thumbnailUrl) else null,
                            updatedAt = 0L
                        )
                    }
                    PlaylistDetailScreen(
                        playlist = cloudPlaylist,
                        songs = emptyList(),
                        ownerName = destination.uploader,
                        ownerImageUri = null,
                        albumArtProvider = viewModel::getAlbumArtUri,
                        isCloud = true,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onCloudAlbumClick = onCloudAlbumNav,
                        onCloudArtistClick = onCloudArtistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                is DetailDestination.Folder -> DetailContainerTarget(key = destination.transitionKey) {
                    FolderDetailScreen(
                        folderPath = destination.path,
                        onAlbumClick = onAlbumNav,
                        onArtistClick = onArtistNav,
                        onBack = popDetail,
                        onViewQueue = onViewQueueStable,
                        onPlaySong = onPlaySongStable,
                        onPlayCollection = onPlayCollectionStable
                    )
                }

                // Los demás destinos solo se abren desde Inicio y Búsqueda.
                else -> Unit
            }
        }

        SpotifyImportToastOverlay(viewModel = viewModel)
    }
}

@Composable
private fun BibliotecaPlaylistDetailHost(
    playlistId: String,
    viewModel: BibliotecaViewModel,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit,
    onCloudArtistClick: (String, String, String, String) -> Unit,
    onBack: () -> Unit,
    onViewQueue: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit
) {
    val playlistFlow = remember(viewModel, playlistId) {
        viewModel.playlists
            .map { list -> list.firstOrNull { it.id == playlistId } }
            .distinctUntilChanged()
    }
    val playlist by playlistFlow.collectAsStateWithLifecycle(initialValue = null)
    var lastKnownPlaylist by remember(playlistId) { mutableStateOf(playlist) }
    if (playlist != null) {
        lastKnownPlaylist = playlist
    }
    val isCloudPlaylist = remember(playlistId) { isCloudPlaylistId(playlistId) }
    val songsFlow = remember(viewModel, playlistId, isCloudPlaylist) {
        if (isCloudPlaylist) flowOf(emptyList()) else viewModel.getSongsForPlaylist(playlistId)
    }
    val songs by songsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val userName by viewModel.userName.collectAsStateWithLifecycle()
    val userImageUri by viewModel.userImageUri.collectAsStateWithLifecycle()

    val resolvedPlaylist = playlist ?: lastKnownPlaylist
    if (resolvedPlaylist != null) {
        PlaylistDetailScreen(
            playlist = resolvedPlaylist,
            songs = songs,
            ownerName = userName,
            ownerImageUri = userImageUri,
            albumArtProvider = viewModel::getAlbumArtUri,
            isCloud = isCloudPlaylist,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onCloudAlbumClick = onCloudAlbumClick,
            onCloudArtistClick = onCloudArtistClick,
            onBack = onBack,
            onViewQueue = onViewQueue,
            onPlaySong = onPlaySong,
            onPlayCollection = onPlayCollection
        )
    } else {
        Box(Modifier.fillMaxSize())
    }
}

@Composable
private fun SpotifyImportToastOverlay(viewModel: BibliotecaViewModel) {
    val rootContext = LocalContext.current
    var spotifyToastMessage by remember { mutableStateOf<String?>(null) }
    var spotifyToastState by remember { mutableStateOf(SoundlyToastState.INFO) }

    LaunchedEffect(viewModel) {
        viewModel.spotifyImportEvents.collect { event ->
            when (event) {
                is SpotifyImportEvent.Completed -> {
                    when {
                        event.fallbackFromYouTube -> {
                            spotifyToastMessage = rootContext.getString(
                                R.string.spotify_import_local_fallback,
                                event.playlist.name
                            )
                            spotifyToastState = SoundlyToastState.INFO
                        }
                        event.unmatchedTracks.isNotEmpty() -> {
                            spotifyToastMessage = rootContext.getString(
                                R.string.spotify_import_done_unmatched,
                                event.playlist.name,
                                event.unmatchedTracks.size
                            )
                            spotifyToastState = SoundlyToastState.INFO
                        }
                        else -> {
                            spotifyToastMessage = rootContext.getString(
                                R.string.spotify_import_done,
                                event.playlist.name
                            )
                            spotifyToastState = SoundlyToastState.SUCCESS
                        }
                    }
                }
                is SpotifyImportEvent.Failed -> {
                    spotifyToastMessage = event.message
                    spotifyToastState = SoundlyToastState.ERROR
                }
            }
        }
    }

    SoundlyToast(
        message = spotifyToastMessage.orEmpty(),
        isVisible = !spotifyToastMessage.isNullOrBlank(),
        state = spotifyToastState,
        onDismiss = { spotifyToastMessage = null }
    )
}

@Composable
private fun BibliotecaMainContent(
    viewModel: BibliotecaViewModel,
    backEnabled: Boolean,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudPlaylistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onPlaySong: (Song, List<Song>) -> Unit,
) {
    val context = LocalContext.current
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val isOnlineMode = appMode == AppMode.ONLINE

    val showCreatePlaylistSheet = rememberSaveable { mutableStateOf(false) }
    val showSpotifyImportSheet = rememberSaveable { mutableStateOf(false) }
    val showEditPlaylistSheet = remember { mutableStateOf(false) }
    val editingPlaylist = remember { mutableStateOf<Playlist?>(null) }
    var pendingCancelImport by remember { mutableStateOf<ActiveSpotifyImport?>(null) }
    var pendingDeletePlaylist by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isDeletingPlaylist by remember { mutableStateOf(false) }
    val showMenu = remember { mutableStateOf(false) }
    val menuData = remember { mutableStateOf<LibraryItemMenuData?>(null) }

    val showPlaylistMenu: (Playlist, Rect?) -> Unit = remember(viewModel, context) {
        { playlist, origin ->
            val playlistName = if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
                context.getString(R.string.liked_songs_title)
            } else {
                playlist.name
            }
            val isYtPlaylist = classifyBibliotecaPlaylistOrigin(playlist.id) == BibliotecaPlaylistOrigin.YOUTUBE_MUSIC
            menuData.value = LibraryItemMenuData(
                origin = origin,
                title = playlistName,
                subtitle = if (playlist.isAutoGenerated) context.getString(R.string.library_auto_collection)
                else context.getString(R.string.songs_count, playlist.songCount),
                artworkUri = if (playlist.isAutoGenerated) R.drawable.playlist_favicon else playlist.artworkUri,
                type = if (playlist.isAutoGenerated) LibraryItemMenuType.AutoPlaylist(playlist.id)
                else LibraryItemMenuType.UserPlaylist(playlist.id),
                isPinned = playlist.id in viewModel.pinnedPlaylistIds.value,
                isFromHome = playlist.showOnHome,
                isYouTubePlaylist = isYtPlaylist
            )
            showMenu.value = true
        }
    }

    val showAlbumMenu: (Album, Rect?) -> Unit = remember(viewModel, context) {
        { album, origin ->
            menuData.value = LibraryItemMenuData(
                origin = origin,
                title = album.name,
                subtitle = "${album.artist} • ${context.getString(R.string.songs_count, album.songCount)}",
                artworkUri = viewModel.getAlbumArtUri(album.id),
                type = LibraryItemMenuType.Album(album.id),
                isPinned = album.id.toString() in viewModel.pinnedAlbumIds.value
            )
            showMenu.value = true
        }
    }

    val showArtistMenu: (Artist, Rect?) -> Unit = remember(viewModel, context) {
        { artist, origin ->
            menuData.value = LibraryItemMenuData(
                origin = origin,
                title = artist.name,
                subtitle = "${context.getString(R.string.library_label_artist)} • ${context.getString(R.string.songs_count, artist.songCount)}",
                artworkUri = viewModel.getArtistArtUri(artist.id),
                type = LibraryItemMenuType.Artist(artist.id),
                isPinned = artist.id.toString() in viewModel.pinnedArtistIds.value
            )
            showMenu.value = true
        }
    }

    val showFolderMenu: (FolderSummary, Boolean, Rect?) -> Unit = remember(viewModel, context) {
        { folder, isFromTodo, origin ->
            menuData.value = LibraryItemMenuData(
                origin = origin,
                title = folder.name,
                subtitle = "${context.getString(R.string.library_label_folder)} • ${context.getString(R.string.songs_count, folder.songCount)}",
                artworkUri = null,
                type = LibraryItemMenuType.Folder(folder.path),
                isPinned = folder.path in viewModel.pinnedFolderPaths.value,
                isFromTodo = isFromTodo,
                isFavorite = folder.path in viewModel.favoriteFolderPaths.value
            )
            showMenu.value = true
        }
    }

    val menus = remember(showPlaylistMenu, showAlbumMenu, showArtistMenu, showFolderMenu) {
        LibraryMenus(showPlaylistMenu, showAlbumMenu, showArtistMenu, showFolderMenu)
    }

    if (showMenu.value && menuData.value != null) {
        LibraryItemMenuBottomSheet(
            visible = true,
            data = menuData.value,
            onDismiss = { showMenu.value = false },
            onPinClick = {
                menuData.value?.let { data ->
                    val typeStr = when (data.type) {
                        is LibraryItemMenuType.UserPlaylist, is LibraryItemMenuType.AutoPlaylist -> "playlist"
                        is LibraryItemMenuType.Album -> "album"
                        is LibraryItemMenuType.Artist -> "artist"
                        is LibraryItemMenuType.Folder -> "folder"
                    }
                    val id = when (val t = data.type) {
                        is LibraryItemMenuType.UserPlaylist -> t.id
                        is LibraryItemMenuType.AutoPlaylist -> t.id
                        is LibraryItemMenuType.Album -> t.id.toString()
                        is LibraryItemMenuType.Artist -> t.id.toString()
                        is LibraryItemMenuType.Folder -> t.path
                    }
                    if (typeStr.isNotEmpty() && id.isNotEmpty()) {
                        viewModel.togglePin(typeStr, id)
                    }
                }
            },
            onShowOnHomeClick = {
                menuData.value?.let { data ->
                    val id = when (val t = data.type) {
                        is LibraryItemMenuType.UserPlaylist -> t.id
                        is LibraryItemMenuType.AutoPlaylist -> t.id
                        else -> null
                    }
                    id?.let { viewModel.togglePlaylistShowOnHome(it) }
                }
            },
            onEditClick = {
                menuData.value?.let { data ->
                    if (data.type is LibraryItemMenuType.UserPlaylist) {
                        editingPlaylist.value = viewModel.playlists.value.find { it.id == data.type.id }
                        showEditPlaylistSheet.value = true
                    }
                }
            },
            onDeleteClick = {
                menuData.value?.let { data ->
                    when (val t = data.type) {
                        is LibraryItemMenuType.UserPlaylist -> {
                            pendingDeletePlaylist = t.id to data.title
                        }
                        is LibraryItemMenuType.AutoPlaylist -> Unit
                        is LibraryItemMenuType.Album -> viewModel.toggleAlbumFavorite(t.id)
                        is LibraryItemMenuType.Artist -> viewModel.toggleArtistFavorite(t.id)
                        is LibraryItemMenuType.Folder -> viewModel.toggleFavoriteFolder(t.path)
                    }
                }
            }
        )
    }

    if (showCreatePlaylistSheet.value) {
        CreatePlaylistSheetHost(
            viewModel = viewModel,
            isOnlineMode = isOnlineMode,
            onDismiss = { showCreatePlaylistSheet.value = false }
        )
    }

    if (showEditPlaylistSheet.value) {
        CreatePlaylistBottomSheet(
            visible = true,
            onDismiss = {
                showEditPlaylistSheet.value = false
                editingPlaylist.value = null
            },
            onCreatePlaylist = viewModel::createPlaylist,
            initialPlaylistId = editingPlaylist.value?.id,
            initialName = editingPlaylist.value?.name,
            initialArtworkUri = editingPlaylist.value?.artworkUri,
            onUpdatePlaylist = viewModel::updatePlaylist
        )
    }

    if (showSpotifyImportSheet.value) {
        val isYouTubeSignedIn by viewModel.isYouTubeSignedIn.collectAsStateWithLifecycle()
        PlaylistImportMochiSheet(
            visible = true,
            isYouTubeSignedIn = isYouTubeSignedIn,
            createAccountSession = viewModel::createProviderAccountSession,
            onDismiss = { showSpotifyImportSheet.value = false },
            onStartLinkImport = viewModel::startSpotifyImport,
            onStartAccountImports = viewModel::startPreparedPlaylistImports,
        )
    }

    var lastCancelImport by remember { mutableStateOf(pendingCancelImport) }
    if (pendingCancelImport != null) lastCancelImport = pendingCancelImport
    lastCancelImport?.let { cancelling ->
        MochiDialog(
            visible = pendingCancelImport != null,
            onDismissRequest = { pendingCancelImport = null },
            title = stringResource(R.string.spotify_import_cancel_title),
            message = stringResource(R.string.spotify_import_cancel_body, cancelling.title),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.spotify_import_keep),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { pendingCancelImport = null },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.spotify_import_stop),
                    role = MochiDialogActionRole.Destructive,
                    onClick = {
                        viewModel.cancelSpotifyImport(cancelling.importId)
                        pendingCancelImport = null
                    },
                ),
            ),
        )
    }

    var lastDeletePlaylist by remember { mutableStateOf(pendingDeletePlaylist) }
    if (pendingDeletePlaylist != null) lastDeletePlaylist = pendingDeletePlaylist
    lastDeletePlaylist?.let { (deletingId, deletingTitle) ->
        MochiDialog(
            visible = pendingDeletePlaylist != null,
            onDismissRequest = { if (!isDeletingPlaylist) pendingDeletePlaylist = null },
            dismissOnBack = !isDeletingPlaylist,
            title = stringResource(R.string.dialog_delete_playlist_title),
            message = stringResource(R.string.dialog_delete_playlist_message, deletingTitle),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.button_cancel),
                    role = MochiDialogActionRole.Cancel,
                    enabled = !isDeletingPlaylist,
                    onClick = { pendingDeletePlaylist = null },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.button_delete),
                    role = MochiDialogActionRole.Destructive,
                    enabled = !isDeletingPlaylist,
                    onClick = {
                        isDeletingPlaylist = true
                        viewModel.deletePlaylist(deletingId) { deleted ->
                            isDeletingPlaylist = false
                            pendingDeletePlaylist = null
                            if (!deleted) {
                                Toast.makeText(context, R.string.playlist_delete_error, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                ),
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = isOnlineMode,
            animationSpec = tween(durationMillis = 280),
            label = "biblioteca_mode_fade"
        ) { online ->
            if (online) {
                BibliotecaOnlineContent(
                    viewModel = viewModel,
                    backEnabled = backEnabled,
                    onPlaylistClick = onPlaylistClick,
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    onFolderClick = onFolderClick,
                    onCloudAlbumClick = onCloudAlbumClick,
                    onCloudArtistClick = onCloudArtistClick,
                    onCloudPlaylistClick = onCloudPlaylistClick,
                    onCreatePlaylistClick = { showCreatePlaylistSheet.value = true },
                    onImportSpotifyClick = { showSpotifyImportSheet.value = true },
                    onImportingSpotifyClick = { pendingCancelImport = it },
                    onPlaySong = onPlaySong,
                    menus = menus,
                )
            } else {
                BibliotecaOfflineContent(
                    viewModel = viewModel,
                    backEnabled = backEnabled,
                    onPlaylistClick = onPlaylistClick,
                    onAlbumClick = onAlbumClick,
                    onArtistClick = onArtistClick,
                    onFolderClick = onFolderClick,
                    onCreatePlaylistClick = { showCreatePlaylistSheet.value = true },
                    onPlaySong = onPlaySong,
                    menus = menus,
                )
            }
        }
    }
}

@Composable
private fun CreatePlaylistSheetHost(
    viewModel: BibliotecaViewModel,
    isOnlineMode: Boolean,
    onDismiss: () -> Unit
) {
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val isYouTubeSignedIn by viewModel.isYouTubeSignedIn.collectAsStateWithLifecycle()
    val isYtDestination = isOnlineMode && isYouTubeSignedIn
    val onCreatePlaylist: suspend (String, Uri?) -> Result<String> =
        if (isYtDestination) viewModel::createPlaylistOnYouTube else viewModel::createPlaylist

    CreatePlaylistBottomSheet(
        visible = true,
        onDismiss = onDismiss,
        onCreatePlaylist = onCreatePlaylist,
        isYouTubeDestination = isYtDestination,
        onImportPlaylist = viewModel::importPlaylist,
        importState = importState,
        onClearImportState = viewModel::clearImportState,
        onCreatePlaylistWithSongs = viewModel::createPlaylistWithSongs
    )
}

/** Abre y muestra el menú de cualquier elemento; una sola instancia para todas las tarjetas. */
@Composable
private fun rememberLibraryActions(
    isOverview: Boolean,
    viewModel: BibliotecaViewModel,
    player: MediaActionsViewModel,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    menus: LibraryMenus,
): LibraryEntryActions {
    val scope = rememberCoroutineScope()
    return remember(
        isOverview, viewModel, player, onPlaylistClick, onAlbumClick, onArtistClick, onFolderClick, onPlaySong, menus, scope,
    ) {
        LibraryEntryActions(
            open = { entry ->
                when (entry) {
                    is LibraryEntry.PlaylistItem -> onPlaylistClick(entry.playlist.id)
                    is LibraryEntry.AlbumItem -> onAlbumClick(entry.album.id)
                    is LibraryEntry.ArtistItem -> onArtistClick(entry.artist.id)
                    is LibraryEntry.FolderItem -> onFolderClick(entry.folder.path)
                }
            },
            showMenu = { entry, origin ->
                when (entry) {
                    is LibraryEntry.PlaylistItem -> menus.playlist(entry.playlist, origin)
                    is LibraryEntry.AlbumItem -> menus.album(entry.album, origin)
                    is LibraryEntry.ArtistItem -> menus.artist(entry.artist, origin)
                    is LibraryEntry.FolderItem -> menus.folder(entry.folder, isOverview, origin)
                }
            },
            play = { entry -> player.playCollection(entry.source, shuffled = false) {} },
            shuffle = { entry -> player.playCollection(entry.source, shuffled = true) {} },
            playLiked = { song -> scope.launch { onPlaySong(song, viewModel.likedQueue(song)) } },
        )
    }
}

@Stable
private class LibraryMenus(
    val playlist: (Playlist, Rect?) -> Unit,
    val album: (Album, Rect?) -> Unit,
    val artist: (Artist, Rect?) -> Unit,
    val folder: (FolderSummary, Boolean, Rect?) -> Unit,
)

@Composable
private fun BibliotecaOnlineContent(
    viewModel: BibliotecaViewModel,
    backEnabled: Boolean,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit,
    onCloudArtistClick: (String, String, String, String) -> Unit,
    onCloudPlaylistClick: (String, String, String, String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onImportSpotifyClick: () -> Unit,
    onImportingSpotifyClick: (ActiveSpotifyImport) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    menus: LibraryMenus,
    player: MediaActionsViewModel = hiltViewModel(),
) {
    val likedPreview by viewModel.likedPreview.collectAsStateWithLifecycle()
    val library by viewModel.onlineLibrary.collectAsStateWithLifecycle()
    val podcastItems by viewModel.podcastItems.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val showFoldersOption by viewModel.showFoldersOption.collectAsStateWithLifecycle()
    val isYouTubeSignedIn by viewModel.isYouTubeSignedIn.collectAsStateWithLifecycle()
    val isPlaylistsLoading by viewModel.isPlaylistsLoading.collectAsStateWithLifecycle()
    val isPodcastsLoading by viewModel.isPodcastsLoading.collectAsStateWithLifecycle()
    val isSubscriptionsLoading by viewModel.isSubscriptionsLoading.collectAsStateWithLifecycle()
    val isCatalogLoading by viewModel.isCatalogLoading.collectAsStateWithLifecycle()
    val hasSyncedOnlineOnce by viewModel.hasSyncedOnlineOnce.collectAsStateWithLifecycle()

    val onDownloadedClick: (DownloadedContent) -> Unit = remember(
        onAlbumClick,
        onCloudAlbumClick,
        onPlaylistClick,
        onCloudPlaylistClick
    ) {
        { item ->
            when {
                item.type == CachedContentType.ALBUM && item.isLocal ->
                    item.id.toLongOrNull()?.let(onAlbumClick)
                item.type == CachedContentType.ALBUM ->
                    onCloudAlbumClick(item.id, item.title, item.subtitle, item.artworkUrl)
                item.isLocal || item.id.startsWith(LocalCloudPlaylistStore.ID_PREFIX) ->
                    onPlaylistClick(item.id)
                else -> onCloudPlaylistClick(item.id, item.title, item.subtitle, item.artworkUrl)
            }
        }
    }

    val onPodcastClick: (CloudHomeItem) -> Unit = remember(
        onCloudAlbumClick,
        onCloudArtistClick,
        onCloudPlaylistClick
    ) {
        { item ->
            val isAlbum = item.type == ResultType.ALBUM ||
                item.id.startsWith("MPREb_") || item.id.startsWith("OLAK5uy_")
            val isArtist = item.type == ResultType.ARTIST ||
                item.id.startsWith("UC")
            when {
                isAlbum -> onCloudAlbumClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
                isArtist -> onCloudArtistClick(item.id, item.title, item.thumbnailUrl, "")
                else -> onCloudPlaylistClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
            }
        }
    }

    // Sin sesión no hay primera sincronización que esperar.
    val isFirstSync = isYouTubeSignedIn && !hasSyncedOnlineOnce
    LibraryOnlinePage(
        library = library,
        podcasts = podcastItems,
        activeDownloads = viewModel.activeDownloads,
        activeImports = viewModel.activeSpotifyImports,
        selectedFilter = selectedFilter,
        layout = layout,
        showFoldersFilter = showFoldersOption,
        isYouTubeSignedIn = isYouTubeSignedIn,
        loading = OnlineLibraryLoading(
            playlists = isPlaylistsLoading || isFirstSync,
            subscriptions = isSubscriptionsLoading || isFirstSync,
            podcasts = isPodcastsLoading || isFirstSync,
            folders = isCatalogLoading,
        ),
        backEnabled = backEnabled,
        // Online se listan todas las carpetas, no solo las favoritas: su menú es el de la sección completa.
        actions = rememberLibraryActions(
            false, viewModel, player, onPlaylistClick, onAlbumClick, onArtistClick, onFolderClick, onPlaySong, menus,
        ),
        onFilterSelected = viewModel::setSelectedFilter,
        onLayoutChange = viewModel::setLayout,
        onCreatePlaylistClick = onCreatePlaylistClick,
        onImportClick = onImportSpotifyClick,
        onActiveImportClick = onImportingSpotifyClick,
        onDownloadedClick = onDownloadedClick,
        onSubscriptionClick = { artist ->
            onCloudArtistClick(artist.id, artist.name, artist.thumbnailUrl, "https://music.youtube.com/channel/${artist.id}")
        },
        onPodcastClick = onPodcastClick,
        onRefresh = viewModel::refresh,
        likedPreview = likedPreview,
    )
}

@Composable
private fun BibliotecaOfflineContent(
    viewModel: BibliotecaViewModel,
    backEnabled: Boolean,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    menus: LibraryMenus,
    player: MediaActionsViewModel = hiltViewModel(),
) {
    val likedPreview by viewModel.likedPreview.collectAsStateWithLifecycle()
    val library by viewModel.offlineLibrary.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val showFoldersOption by viewModel.showFoldersOption.collectAsStateWithLifecycle()
    val isCatalogLoading by viewModel.isCatalogLoading.collectAsStateWithLifecycle()
    val isPlaylistsLoading by viewModel.isPlaylistsLoading.collectAsStateWithLifecycle()

    LibraryOfflinePage(
        library = library,
        filter = selectedFilter,
        layout = layout,
        showFoldersFilter = showFoldersOption,
        isLoading = isCatalogLoading || isPlaylistsLoading,
        backEnabled = backEnabled,
        actions = rememberLibraryActions(
            selectedFilter == null, viewModel, player, onPlaylistClick, onAlbumClick, onArtistClick, onFolderClick, onPlaySong, menus,
        ),
        onFilterSelected = viewModel::setSelectedFilter,
        onLayoutChange = viewModel::setLayout,
        onCreatePlaylistClick = onCreatePlaylistClick,
        onRefresh = viewModel::refresh,
        likedPreview = likedPreview,
    )
}
