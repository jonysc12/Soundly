package com.soundly.feature.library.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.soundly.data.model.Song
import com.soundly.debug.DebugRecompose
import com.soundly.feature.library.LibrarySortOption
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.ScrollFadeContainer
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemCancion
import kotlinx.coroutines.launch

@Composable
fun SongsScreen(
    viewModel: LibraryViewModel,
    songs: LazyPagingItems<Song>,
    listState: LazyListState,
    onPlaySong: (Song, List<Song>) -> Unit,
    sortOption: LibrarySortOption,
    onOpenAlbum: (Long) -> Unit = {},
    onOpenArtist: (Long) -> Unit = {},
    onViewQueue: () -> Unit = {},
    topPadding: Dp = 0.dp
) {
    DebugRecompose("SongsScreen", logEvery = 20)
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()

    val navStackHeight = LocalNavStackHeight.current
    val coroutineScope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        ScrollFadeContainer(
            listState = listState,
            bottomPadding = navStackHeight + 16.dp,
            showTopFade = false,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = topPadding,
                    start = 20.dp,
                    end = 20.dp,
                    bottom = navStackHeight
                )
            ) {
                items(
                    count = songs.itemCount,
                    key = songs.itemKey { it.id },
                    contentType = songs.itemContentType { "song_item" }
                ) { index ->
                    val song = songs[index] ?: return@items
                    val artUri = remember(song.albumId) { viewModel.getAlbumArtUri(song.albumId) }
                    val cancion = remember(artUri, song.title, song.artist) {
                        Cancion(
                            caratulaUri = artUri,
                            titulo = song.title,
                            artista = song.artist
                        )
                    }
                    ItemCancion(
                        cancion = cancion,
                        onClick = {
                            coroutineScope.launch {
                                val queue = viewModel.getSortedSongsSnapshot(sortOption)
                                onPlaySong(song, queue.ifEmpty { listOf(song) })
                            }
                        },
                        menuContent = {
                            SongOverflowMenuButton(
                                song = song,
                                source = SongMenuSource.Library,
                                userPlaylists = userPlaylists,
                                playlistIdsContainingSong = playlistMembershipBySong[song.id].orEmpty(),
                                isFavorite = song.id in favoriteSongIds,
                                onPlayNext = { playbackViewModel.playNext(song) },
                                onAddToQueue = { playbackViewModel.addToQueue(song) },
                                onOpenAlbum = onOpenAlbum,
                                onOpenArtist = onOpenArtist,
                                onAddToPlaylist = { playlistId ->
                                    viewModel.addSongToPlaylist(playlistId, song.id)
                                },
                                onToggleFavorite = {
                                    viewModel.toggleSongFavorite(song.id)
                                },
                                onDeleteSong = {
                                    viewModel.hideSong(song.id)
                                },
                                onViewQueue = onViewQueue
                            )
                        }
                    )
                }
            }
        }
    }
}
