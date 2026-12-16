package com.soundly.feature.biblioteca

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.font.FontWeight
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import com.soundly.feature.biblioteca.pages.AlbumsListPage
import com.soundly.feature.biblioteca.pages.ArtistsListPage
import com.soundly.feature.biblioteca.pages.BibliotecaOnlinePage
import com.soundly.feature.biblioteca.pages.FoldersListPage
import com.soundly.feature.biblioteca.pages.PlaylistsListPage
import com.soundly.feature.biblioteca.pages.TodoPage
import com.soundly.feature.home.ProvideSharedShimmerClock
import com.soundly.feature.library.pages.AlbumDetailScreen
import com.soundly.feature.library.pages.ArtistDetailScreen
import com.soundly.feature.library.pages.FolderDetailScreen
import com.soundly.feature.library.pages.PlaylistDetailScreen
import com.soundly.ui.componentes.HeaderMode
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.ui.componentes.OptionPillsRow
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.componentes.SoundlyToastState
import com.soundly.ui.componentes.SoundlyUserHeader
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.DetailSlideHost
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.consumePendingContainerTransformKey
import com.soundly.ui.navigation.containerOpenTransition
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@Immutable
private sealed interface BibliotecaDetailDestination {
    val transitionKey: String?

    @Immutable
    data class PlaylistDetail(
        val id: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class AlbumDetail(
        val id: Long,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class ArtistDetail(
        val id: Long,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class FolderDetail(
        val path: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class CloudAlbumDetail(
        val id: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class CloudArtistDetail(
        val id: String,
        val name: String,
        val thumbnailUrl: String,
        val url: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination

    @Immutable
    data class CloudPlaylistDetail(
        val id: String,
        val title: String,
        val uploader: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : BibliotecaDetailDestination
}

private fun isCloudPlaylistId(id: String): Boolean =
    classifyBibliotecaPlaylistOrigin(id) != BibliotecaPlaylistOrigin.LOCAL_DEVICE

private fun BibliotecaDetailDestination?.sameEntityAs(other: BibliotecaDetailDestination?): Boolean {
    if (this == null || other == null) return false
    return when (this) {
        is BibliotecaDetailDestination.PlaylistDetail -> other is BibliotecaDetailDestination.PlaylistDetail && id == other.id
        is BibliotecaDetailDestination.AlbumDetail -> other is BibliotecaDetailDestination.AlbumDetail && id == other.id
        is BibliotecaDetailDestination.ArtistDetail -> other is BibliotecaDetailDestination.ArtistDetail && id == other.id
        is BibliotecaDetailDestination.FolderDetail -> other is BibliotecaDetailDestination.FolderDetail && path == other.path
        is BibliotecaDetailDestination.CloudAlbumDetail -> other is BibliotecaDetailDestination.CloudAlbumDetail && id == other.id
        is BibliotecaDetailDestination.CloudArtistDetail -> other is BibliotecaDetailDestination.CloudArtistDetail && id == other.id
        is BibliotecaDetailDestination.CloudPlaylistDetail -> other is BibliotecaDetailDestination.CloudPlaylistDetail && id == other.id
    }
}

private fun BibliotecaDetailDestination.toPersistedValue(): String = when (this) {
    is BibliotecaDetailDestination.PlaylistDetail -> "playlist:$id"
    is BibliotecaDetailDestination.AlbumDetail -> "album:$id"
    is BibliotecaDetailDestination.ArtistDetail -> "artist:$id"
    is BibliotecaDetailDestination.FolderDetail -> "folder:$path"
    is BibliotecaDetailDestination.CloudAlbumDetail -> "cloud_album:$id|$title|$artist|$thumbnailUrl"
    is BibliotecaDetailDestination.CloudArtistDetail -> "cloud_artist:$id|$name|$thumbnailUrl|$url"
    is BibliotecaDetailDestination.CloudPlaylistDetail -> "cloud_playlist:$id|$title|$uploader|$thumbnailUrl"
}

private fun persistedValueToBibliotecaDetail(value: String): BibliotecaDetailDestination? {
    val parts = value.split(":", limit = 2)
    if (parts.size != 2) return null
    return when (parts[0]) {
        "playlist" -> BibliotecaDetailDestination.PlaylistDetail(parts[1], transitionKey = null)
        "album" -> parts[1].toLongOrNull()?.let { BibliotecaDetailDestination.AlbumDetail(it, transitionKey = null) }
        "artist" -> parts[1].toLongOrNull()?.let { BibliotecaDetailDestination.ArtistDetail(it, transitionKey = null) }
        "folder" -> BibliotecaDetailDestination.FolderDetail(parts[1], transitionKey = null)
        "cloud_album" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) BibliotecaDetailDestination.CloudAlbumDetail(sub[0], sub[1], sub[2], sub[3], transitionKey = null) else null
        }
        "cloud_artist" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) BibliotecaDetailDestination.CloudArtistDetail(sub[0], sub[1], sub[2], sub[3], transitionKey = null) else null
        }
        "cloud_playlist" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) BibliotecaDetailDestination.CloudPlaylistDetail(sub[0], sub[1], sub[2], sub[3], transitionKey = null) else null
        }
        else -> null
    }
}

private val bibliotecaDetailStackSaver = listSaver<SnapshotStateList<BibliotecaDetailDestination>, String>(
    save = { stack -> stack.map(BibliotecaDetailDestination::toPersistedValue) },
    restore = { values ->
        mutableStateListOf<BibliotecaDetailDestination>().apply {
            values.mapNotNullTo(this, ::persistedValueToBibliotecaDetail)
        }
    }
)

@Composable
fun BibliotecaPage(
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
    val detailStack = rememberSaveable(saver = bibliotecaDetailStackSaver) {
        mutableStateListOf<BibliotecaDetailDestination>()
    }
    val currentDetail = detailStack.lastOrNull()

    val onDetailVisibilityChangedStable = remember(onDetailVisibilityChanged) { { v: Boolean -> onDetailVisibilityChanged(v) } }
    val onArtistEdgeToEdgeChangedStable = remember(onArtistEdgeToEdgeChanged) { { v: Boolean -> onArtistEdgeToEdgeChanged(v) } }
    val onPlaySongStable = remember(onPlaySong) { { s: Song, q: List<Song> -> onPlaySong(s, q) } }
    val onPlayCollectionStable = remember(onPlayCollection) { { q: List<Song>, b: Boolean -> onPlayCollection(q, b) } }
    val onViewQueueStable = remember(onViewQueue) { { onViewQueue() } }

    LaunchedEffect(currentDetail) {
        onCurrentArtistChanged((currentDetail as? BibliotecaDetailDestination.ArtistDetail)?.id)
    }

    val isDetailVisible = currentDetail != null
    val isArtistDetailVisible = currentDetail is BibliotecaDetailDestination.ArtistDetail ||
        currentDetail is BibliotecaDetailDestination.CloudArtistDetail

    val openDetail: (BibliotecaDetailDestination) -> Unit = remember(detailStack) {
        { destination ->
            if (!detailStack.lastOrNull().sameEntityAs(destination)) {
                detailStack.add(destination)
            }
        }
    }

    val popDetail: () -> Unit = remember(detailStack) {
        {
            if (detailStack.isNotEmpty()) {
                detailStack.removeAt(detailStack.lastIndex)
            }
        }
    }

    val onAlbumNav: (Long) -> Unit = remember(openDetail) { { openDetail(BibliotecaDetailDestination.AlbumDetail(it)) } }
    val onArtistNav: (Long) -> Unit = remember(openDetail) { { openDetail(BibliotecaDetailDestination.ArtistDetail(it)) } }
    val onPlaylistNav: (String) -> Unit = remember(openDetail) { { openDetail(BibliotecaDetailDestination.PlaylistDetail(it)) } }
    val onFolderNav: (String) -> Unit = remember(openDetail) { { openDetail(BibliotecaDetailDestination.FolderDetail(it)) } }
    val onCloudAlbumNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, t, a, thumb -> openDetail(BibliotecaDetailDestination.CloudAlbumDetail(id, t, a, thumb)) }
    }
    val onCloudArtistNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, n, thumb, url -> openDetail(BibliotecaDetailDestination.CloudArtistDetail(id, n, thumb, url)) }
    }
    val onCloudPlaylistNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, t, u, thumb -> openDetail(BibliotecaDetailDestination.CloudPlaylistDetail(id, t, u, thumb)) }
    }

    LaunchedEffect(externalArtistRequest, isHostPageVisible) {
        if (isHostPageVisible) {
            externalArtistRequest?.let {
                openDetail(BibliotecaDetailDestination.ArtistDetail(it, transitionKey = null))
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
    val backHandlerEnabled = detailStack.isNotEmpty() && isHostPageVisible && !backStackCoordinator.isOverlayActive

    DisposableEffect(Unit) {
        onDispose {
            onDetailVisibilityChangedStable(false)
            onArtistEdgeToEdgeChangedStable(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        DetailSlideHost(
            stack = detailStack,
            backEnabled = backHandlerEnabled,
            onBack = popDetail,
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            transitionSpec = { containerOpenTransition() },
        ) { destination ->
            when (destination) {
                is BibliotecaDetailDestination.AlbumDetail -> DetailContainerTarget(key = destination.transitionKey) {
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

                is BibliotecaDetailDestination.ArtistDetail -> DetailContainerTarget(
                    key = destination.transitionKey,
                    isDarkContainer = true,
                ) {
                    ArtistDetailScreen(
                        artistId = destination.id,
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

                is BibliotecaDetailDestination.PlaylistDetail -> DetailContainerTarget(key = destination.transitionKey) {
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

                is BibliotecaDetailDestination.CloudAlbumDetail -> DetailContainerTarget(key = destination.transitionKey) {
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

                is BibliotecaDetailDestination.CloudArtistDetail -> DetailContainerTarget(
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

                is BibliotecaDetailDestination.CloudPlaylistDetail -> DetailContainerTarget(key = destination.transitionKey) {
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

                is BibliotecaDetailDestination.FolderDetail -> DetailContainerTarget(key = destination.transitionKey) {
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

                null -> BibliotecaMainContent(
                    viewModel = viewModel,
                    isHostPageVisible = isHostPageVisible,
                    onPlaylistClick = onPlaylistNav,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onFolderClick = onFolderNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onCloudPlaylistClick = onCloudPlaylistNav
                )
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
    isHostPageVisible: Boolean,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudPlaylistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val isOnlineMode = appMode == AppMode.ONLINE
    val isPlaylistsLoading by viewModel.isPlaylistsLoading.collectAsStateWithLifecycle()
    val isPodcastsLoading by viewModel.isPodcastsLoading.collectAsStateWithLifecycle()
    val isSubscriptionsLoading by viewModel.isSubscriptionsLoading.collectAsStateWithLifecycle()
    val isCatalogLoading by viewModel.isCatalogLoading.collectAsStateWithLifecycle()
    val hasSyncedOnlineOnce by viewModel.hasSyncedOnlineOnce.collectAsStateWithLifecycle()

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

    val anyLoading = if (isOnlineMode) {
        isPlaylistsLoading || isPodcastsLoading || isSubscriptionsLoading || isCatalogLoading || !hasSyncedOnlineOnce
    } else {
        isCatalogLoading || isPlaylistsLoading
    }

    ProvideSharedShimmerClock(active = anyLoading, hostVisible = isHostPageVisible) {
        Box(modifier = Modifier.fillMaxSize()) {
            Crossfade(
                targetState = isOnlineMode,
                animationSpec = tween(durationMillis = 280),
                label = "biblioteca_mode_fade"
            ) { online ->
                if (online) {
                    BibliotecaOnlineContent(
                        viewModel = viewModel,
                        isHostPageVisible = isHostPageVisible,
                        onPlaylistClick = onPlaylistClick,
                        onAlbumClick = onAlbumClick,
                        onFolderClick = onFolderClick,
                        onCloudAlbumClick = onCloudAlbumClick,
                        onCloudArtistClick = onCloudArtistClick,
                        onCloudPlaylistClick = onCloudPlaylistClick,
                        onCreatePlaylistClick = { showCreatePlaylistSheet.value = true },
                        onImportSpotifyClick = { showSpotifyImportSheet.value = true },
                        onImportingSpotifyClick = { pendingCancelImport = it },
                        onPlaylistLongClick = showPlaylistMenu
                    )
                } else {
                    BibliotecaOfflineContent(
                        viewModel = viewModel,
                        onPlaylistClick = onPlaylistClick,
                        onAlbumClick = onAlbumClick,
                        onArtistClick = onArtistClick,
                        onFolderClick = onFolderClick,
                        onCreatePlaylistClick = { showCreatePlaylistSheet.value = true },
                        onPlaylistLongClick = showPlaylistMenu,
                        onAlbumLongClick = showAlbumMenu,
                        onArtistLongClick = showArtistMenu,
                        onFolderLongClick = showFolderMenu
                    )
                }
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

@Composable
private fun BibliotecaOnlineContent(
    viewModel: BibliotecaViewModel,
    isHostPageVisible: Boolean,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCloudAlbumClick: (String, String, String, String) -> Unit,
    onCloudArtistClick: (String, String, String, String) -> Unit,
    onCloudPlaylistClick: (String, String, String, String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onImportSpotifyClick: () -> Unit,
    onImportingSpotifyClick: (ActiveSpotifyImport) -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit
) {
    val downloadedContent by viewModel.downloadedContent.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val podcastItems by viewModel.podcastItems.collectAsStateWithLifecycle()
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

    val headerComposable: @Composable () -> Unit = remember {
        {
            SoundlyUserHeader(
                mode = HeaderMode.BIBLIOTECA,
                useStatusBarsPadding = true,
                horizontalPadding = 20.dp
            )
        }
    }

    BibliotecaOnlinePage(
        downloadedContent = downloadedContent,
        activeDownloadsFlow = viewModel.activeDownloads,
        folders = folders,
        playlists = playlists,
        activeSpotifyImportsFlow = viewModel.activeSpotifyImports,
        subscriptions = subscriptions,
        podcastItems = podcastItems,
        isYouTubeSignedIn = isYouTubeSignedIn,
        isHostPageVisible = isHostPageVisible,
        isPlaylistsLoading = isPlaylistsLoading || (isYouTubeSignedIn && !hasSyncedOnlineOnce),
        isSubscriptionsLoading = isSubscriptionsLoading || (isYouTubeSignedIn && !hasSyncedOnlineOnce),
        isPodcastsLoading = isPodcastsLoading || (isYouTubeSignedIn && !hasSyncedOnlineOnce),
        isFoldersLoading = isCatalogLoading,
        onRefresh = viewModel::refresh,
        onDownloadedClick = onDownloadedClick,
        onFolderClick = onFolderClick,
        onCreatePlaylistClick = onCreatePlaylistClick,
        onImportSpotifyClick = onImportSpotifyClick,
        onImportingSpotifyClick = onImportingSpotifyClick,
        onPlaylistClick = onPlaylistClick,
        onPlaylistLongClick = onPlaylistLongClick,
        onArtistClick = onCloudArtistClick,
        onPodcastClick = onPodcastClick,
        headerContent = headerComposable
    )
}

@Composable
private fun BibliotecaOfflineContent(
    viewModel: BibliotecaViewModel,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit,
    onAlbumLongClick: (Album, Rect?) -> Unit,
    onArtistLongClick: (Artist, Rect?) -> Unit,
    onFolderLongClick: (FolderSummary, Boolean, Rect?) -> Unit
) {
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val partitionedPlaylists by viewModel.partitionedPlaylists.collectAsStateWithLifecycle()
    var remotePlaylistsExpanded by rememberSaveable { mutableStateOf(false) }
    val albums by viewModel.favoriteAlbums.collectAsStateWithLifecycle()
    val artists by viewModel.favoriteArtists.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val favoriteFolderPaths by viewModel.favoriteFolderPaths.collectAsStateWithLifecycle()
    val favoriteFolders = remember(folders, favoriteFolderPaths) {
        folders.filter { it.path in favoriteFolderPaths }
    }
    val pinnedPlaylists by viewModel.pinnedPlaylistIds.collectAsStateWithLifecycle()
    val pinnedAlbums by viewModel.pinnedAlbumIds.collectAsStateWithLifecycle()
    val pinnedArtists by viewModel.pinnedArtistIds.collectAsStateWithLifecycle()
    val pinnedFolders by viewModel.pinnedFolderPaths.collectAsStateWithLifecycle()
    val showFoldersOption by viewModel.showFoldersOption.collectAsStateWithLifecycle()
    val isCatalogLoading by viewModel.isCatalogLoading.collectAsStateWithLifecycle()
    val isPlaylistsLoading by viewModel.isPlaylistsLoading.collectAsStateWithLifecycle()

    val offlineHeaderComposable: @Composable () -> Unit = {
        SoundlyUserHeader(
            mode = HeaderMode.BIBLIOTECA,
            useStatusBarsPadding = true,
            horizontalPadding = 20.dp
        )
        OptionPillsRow(
            selected = selectedFilter,
            onSelect = viewModel::setSelectedFilter,
            showFoldersOption = showFoldersOption
        )
        Spacer(modifier = Modifier.height(10.dp))
    }

    Crossfade(
        targetState = selectedFilter,
        animationSpec = tween(durationMillis = 260),
        label = "biblioteca_filter_fade"
    ) { activeFilter ->
    when (activeFilter) {
        null -> TodoPage(
            playlists = partitionedPlaylists.localPlaylists,
            youtubePlaylists = partitionedPlaylists.youtubePlaylists,
            soundlyCloudPlaylists = partitionedPlaylists.soundlyCloudPlaylists,
            isRemotePlaylistsExpanded = remotePlaylistsExpanded,
            onToggleRemotePlaylists = { remotePlaylistsExpanded = !remotePlaylistsExpanded },
            albums = albums,
            artists = artists,
            favoriteFolders = favoriteFolders,
            pinnedPlaylists = pinnedPlaylists,
            pinnedAlbums = pinnedAlbums,
            pinnedArtists = pinnedArtists,
            pinnedFolders = pinnedFolders,
            albumArtProvider = viewModel::getAlbumArtUri,
            artistArtProvider = viewModel::getArtistArtUri,
            onPlaylistClick = onPlaylistClick,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onFolderClick = onFolderClick,
            onCreatePlaylistClick = onCreatePlaylistClick,
            onPlaylistLongClick = onPlaylistLongClick,
            onAlbumLongClick = onAlbumLongClick,
            onArtistLongClick = onArtistLongClick,
            onFolderLongClick = remember(onFolderLongClick) { { folder, origin -> onFolderLongClick(folder, true, origin) } },
            isLoading = isCatalogLoading || isPlaylistsLoading,
            onRefresh = viewModel::refresh,
            headerContent = offlineHeaderComposable
        )

        LibraryFilter.PLAYLISTS -> PlaylistsListPage(
            playlists = partitionedPlaylists.localPlaylists,
            youtubePlaylists = partitionedPlaylists.youtubePlaylists,
            soundlyCloudPlaylists = partitionedPlaylists.soundlyCloudPlaylists,
            isRemotePlaylistsExpanded = remotePlaylistsExpanded,
            onToggleRemotePlaylists = { remotePlaylistsExpanded = !remotePlaylistsExpanded },
            onPlaylistClick = onPlaylistClick,
            onCreatePlaylistClick = onCreatePlaylistClick,
            onPlaylistLongClick = onPlaylistLongClick,
            pinnedPlaylists = pinnedPlaylists,
            isLoading = isCatalogLoading || isPlaylistsLoading,
            onRefresh = viewModel::refresh,
            headerContent = offlineHeaderComposable
        )

        LibraryFilter.ALBUMS -> AlbumsListPage(
            albums = albums,
            albumArtProvider = viewModel::getAlbumArtUri,
            onAlbumClick = onAlbumClick,
            onAlbumLongClick = onAlbumLongClick,
            pinnedAlbums = pinnedAlbums,
            isLoading = isCatalogLoading,
            onRefresh = viewModel::refresh,
            headerContent = offlineHeaderComposable
        )

        LibraryFilter.ARTISTS -> ArtistsListPage(
            artists = artists,
            artistArtProvider = viewModel::getArtistArtUri,
            onArtistClick = onArtistClick,
            onArtistLongClick = onArtistLongClick,
            pinnedArtists = pinnedArtists,
            isLoading = isCatalogLoading,
            onRefresh = viewModel::refresh,
            headerContent = offlineHeaderComposable
        )

        LibraryFilter.FOLDERS -> FoldersListPage(
            folders = folders,
            onFolderClick = onFolderClick,
            onFolderLongClick = remember(onFolderLongClick) { { folder, origin -> onFolderLongClick(folder, false, origin) } },
            pinnedFolders = pinnedFolders,
            isLoading = isCatalogLoading,
            onRefresh = viewModel::refresh,
            headerContent = offlineHeaderComposable
        )
    }
    }
}
