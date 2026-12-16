package com.soundly.ui.screens.accounts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.flow.Flow
import androidx.compose.runtime.key
import androidx.hilt.navigation.compose.hiltViewModel
import com.soundly.data.model.Song
import com.soundly.feature.library.pages.AlbumDetailScreen
import com.soundly.feature.library.pages.ArtistDetailScreen
import com.soundly.feature.library.pages.PlaylistDetailScreen

/** Uses the library's real detail screens, with a separate ViewModel for each destination. */
@Composable
internal fun AccountContentDetailScreen(
    target: AccountProfileTarget,
    destination: AccountDetailDestination,
    uiState: AccountCenterUiState,
    onBack: () -> Unit,
    onOpenDetail: (AccountDetailDestination) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    songsForPlaylist: (AccountProfileTarget, String) -> Flow<List<Song>>,
    onViewQueue: () -> Unit,
) {
    val presentation = rememberProfilePresentation(target, uiState)
    val openAlbum: (Long) -> Unit = { onOpenDetail(AccountDetailDestination.Album(localId = it)) }
    val openArtist: (Long) -> Unit = { onOpenDetail(AccountDetailDestination.Artist(localId = it)) }
    val openCloudAlbum: (String, String, String, String) -> Unit = { id, title, artist, image ->
        onOpenDetail(AccountDetailDestination.Album(cloudId = id, title = title, artist = artist, thumbnailUrl = image))
    }
    val openCloudArtist: (String, String, String, String) -> Unit = { id, name, image, url ->
        onOpenDetail(AccountDetailDestination.Artist(cloudId = id, name = name, thumbnailUrl = image, url = url))
    }
    key(target, destination) {
        val parentOwner = LocalViewModelStoreOwner.current
        val owner = remember(parentOwner) {
            object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {
                override val viewModelStore = ViewModelStore()
                override val defaultViewModelProviderFactory =
                    (parentOwner as? HasDefaultViewModelProviderFactory)?.defaultViewModelProviderFactory
                        ?: ViewModelProvider.NewInstanceFactory()
                override val defaultViewModelCreationExtras =
                    (parentOwner as? HasDefaultViewModelProviderFactory)?.defaultViewModelCreationExtras
                        ?: CreationExtras.Empty
            }
        }
        DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
        val detailKey = "account:$target:$destination"
        when (destination) {
            is AccountDetailDestination.Playlist -> {
                val localSongs by remember(target, destination.playlist.id) {
                    songsForPlaylist(target, destination.playlist.id)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                PlaylistDetailScreen(
                    playlist = destination.playlist,
                    songs = localSongs,
                    ownerName = presentation.title,
                    ownerImageUri = presentation.avatarModel?.toString()?.let(android.net.Uri::parse),
                    viewModel = hiltViewModel(viewModelStoreOwner = owner, key = detailKey),
                    onBack = onBack,
                    onViewQueue = onViewQueue,
                    onAlbumClick = openAlbum,
                    onArtistClick = openArtist,
                    onCloudAlbumClick = openCloudAlbum,
                    onCloudArtistClick = openCloudArtist,
                    onPlaySong = onPlaySong,
                    onPlayCollection = onPlayCollection,
                )
            }
            is AccountDetailDestination.Artist -> ArtistDetailScreen(
                artistId = destination.localId,
                cloudArtistId = destination.cloudId,
                cloudName = destination.name,
                cloudThumbnailUrl = destination.thumbnailUrl,
                cloudUrl = destination.url,
                viewModel = hiltViewModel(viewModelStoreOwner = owner, key = detailKey),
                onBack = onBack,
                onViewQueue = onViewQueue,
                onAlbumClick = openAlbum,
                onArtistClick = openArtist,
                onCloudAlbumClick = openCloudAlbum,
                onCloudArtistClick = openCloudArtist,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection,
                onCloudPlaylistClick = { id, title, _, image ->
                    onOpenDetail(AccountDetailDestination.Playlist(com.soundly.data.model.Playlist(
                        id = id, name = title, songCount = 0, isAutoGenerated = false,
                        artworkUri = image.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse),
                    )))
                },
            )
            is AccountDetailDestination.Album -> AlbumDetailScreen(
                albumId = destination.localId,
                cloudAlbumId = destination.cloudId,
                cloudTitle = destination.title,
                cloudArtist = destination.artist,
                cloudThumbnailUrl = destination.thumbnailUrl,
                viewModel = hiltViewModel(viewModelStoreOwner = owner, key = detailKey),
                onBack = onBack,
                onViewQueue = onViewQueue,
                onAlbumClick = openAlbum,
                onArtistClick = openArtist,
                onCloudAlbumClick = openCloudAlbum,
                onCloudArtistClick = openCloudArtist,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection,
            )
        }
    }
}
