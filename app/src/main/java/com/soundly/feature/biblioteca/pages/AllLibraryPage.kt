package com.soundly.feature.biblioteca.pages

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.feature.biblioteca.ShimmerBibliotecaTodoContent
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.listas.ItemBibliotecaAlbumList
import com.soundly.ui.componentes.listas.ItemBibliotecaArtistList
import com.soundly.ui.componentes.listas.ItemBibliotecaCreatePlaylist
import com.soundly.ui.componentes.listas.ItemBibliotecaPlaylistList
import com.soundly.ui.componentes.listas.ItemFolderListTodo
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.soundlyAnimateItem

/**
 * Vista "Todo" de la biblioteca: combina playlists locales/remotas, carpetas favoritas,
 * álbumes y artistas priorizando los elementos fijados.
 */
@Composable
fun TodoPage(
    playlists: List<Playlist>,
    youtubePlaylists: List<Playlist> = emptyList(),
    soundlyCloudPlaylists: List<Playlist> = emptyList(),
    isRemotePlaylistsExpanded: Boolean = false,
    onToggleRemotePlaylists: () -> Unit = {},
    albums: List<Album>,
    artists: List<Artist>,
    favoriteFolders: List<FolderSummary> = emptyList(),
    pinnedPlaylists: Set<String> = emptySet(),
    pinnedAlbums: Set<String> = emptySet(),
    pinnedArtists: Set<String> = emptySet(),
    pinnedFolders: Set<String> = emptySet(),
    albumArtProvider: (Long) -> Uri,
    artistArtProvider: (Long) -> Uri?,
    onPlaylistClick: (String) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onFolderClick: (String) -> Unit = {},
    onCreatePlaylistClick: () -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit = { _, _ -> },
    onAlbumLongClick: (Album, Rect?) -> Unit = { _, _ -> },
    onArtistLongClick: (Artist, Rect?) -> Unit = { _, _ -> },
    onFolderLongClick: (FolderSummary, Rect?) -> Unit = { _, _ -> },
    isLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    headerContent: @Composable () -> Unit = {},
) {
    val navStackHeight = LocalNavStackHeight.current
    val hasRemotePlaylists = youtubePlaylists.isNotEmpty() || soundlyCloudPlaylists.isNotEmpty()
    val isEmpty = playlists.isEmpty() && albums.isEmpty() && artists.isEmpty() && favoriteFolders.isEmpty() && !hasRemotePlaylists
    val revealTracker = rememberSoundlyRevealTracker("bib_todo_ready_${!isEmpty}")

    val partitioned = remember(
        playlists,
        albums,
        artists,
        favoriteFolders,
        pinnedPlaylists,
        pinnedAlbums,
        pinnedArtists,
        pinnedFolders,
    ) {
        val pinnedAlbumIds = pinnedAlbums.mapNotNullTo(HashSet(pinnedAlbums.size)) { it.toLongOrNull() }
        val pinnedArtistIds = pinnedArtists.mapNotNullTo(HashSet(pinnedArtists.size)) { it.toLongOrNull() }
        val (pinnedPlaylistList, unpinnedPlaylistList) = playlists.partition { it.id in pinnedPlaylists }
        val (pinnedFolderList, unpinnedFolderList) = favoriteFolders.partition { it.path in pinnedFolders }
        val (pinnedAlbumList, unpinnedAlbumList) = albums.partition { it.id in pinnedAlbumIds }
        val (pinnedArtistList, unpinnedArtistList) = artists.partition { it.id in pinnedArtistIds }
        AllLibraryPartitionedLists(
            pinnedPlaylists = pinnedPlaylistList,
            unpinnedPlaylists = unpinnedPlaylistList,
            pinnedFolders = pinnedFolderList,
            unpinnedFolders = unpinnedFolderList,
            pinnedAlbums = pinnedAlbumList,
            unpinnedAlbums = unpinnedAlbumList,
            pinnedArtists = pinnedArtistList,
            unpinnedArtists = unpinnedArtistList,
        )
    }

    val offsets = remember(partitioned, hasRemotePlaylists) {
        val o0 = if (hasRemotePlaylists) 2 else 1
        val o1 = o0 + partitioned.pinnedPlaylists.size
        val o2 = o1 + partitioned.pinnedFolders.size
        val o3 = o2 + partitioned.pinnedAlbums.size
        val o4 = o3 + partitioned.pinnedArtists.size
        val o5 = o4 + partitioned.unpinnedPlaylists.size
        val o6 = o5 + partitioned.unpinnedFolders.size
        val o7 = o6 + partitioned.unpinnedAlbums.size
        listOf(o0, o1, o2, o3, o4, o5, o6, o7)
    }

    MochiRefreshLazyColumn(
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = navStackHeight + 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        indicatorModifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = 8.dp),
    ) {
        item(key = "header_content", contentType = "header") {
            headerContent()
        }

        item(key = "create_playlist", contentType = "action") {
            SoundlyStaggeredReveal(
                index = 0,
                itemKey = "todo_create_playlist",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaCreatePlaylist(onClick = onCreatePlaylistClick)
            }
        }

        if (hasRemotePlaylists) {
            item(key = "remote_playlists_bridge_card", contentType = "remote_bridge_card") {
                SoundlyStaggeredReveal(
                    index = 1,
                    itemKey = "todo_remote_bridge",
                    tracker = revealTracker,
                    modifier = soundlyAnimateItem(),
                ) {
                    CloudPlaylistsSeparatorCard(
                        youtubePlaylists = youtubePlaylists,
                        soundlyCloudPlaylists = soundlyCloudPlaylists,
                        pinnedPlaylists = pinnedPlaylists,
                        isExpanded = isRemotePlaylistsExpanded,
                        transitionScope = "bib_todo_tab",
                        onToggleExpand = onToggleRemotePlaylists,
                        onPlaylistClick = onPlaylistClick,
                        onPlaylistLongClick = onPlaylistLongClick,
                    )
                }
            }
        }

        if (isEmpty && isLoading) {
            item(key = "shimmer_loading", contentType = "shimmer") {
                ShimmerBibliotecaTodoContent(modifier = soundlyAnimateItem())
            }
        } else if (isEmpty) {
            item(key = "empty_state", contentType = "empty") {
                Box(modifier = soundlyAnimateItem()) {
                    BibliotecaInlineEmptyState(
                        title = stringResource(R.string.library_empty_title),
                        message = stringResource(R.string.library_empty_message),
                    )
                }
            }
        }

        // --- SECTION: ALL PINNED LOCAL ITEMS ---
        itemsIndexed(
            items = partitioned.pinnedPlaylists,
            key = { _, it -> "playlist_${it.id}" },
            contentType = { _, _ -> "playlist" },
        ) { index, playlist ->
            SoundlyStaggeredReveal(
                index = offsets[0] + index,
                itemKey = "todo_pl_${playlist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaPlaylistList(
                    playlist = playlist,
                    onClick = { onPlaylistClick(playlist.id) },
                    onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                    isPinned = true,
                    transitionKey = "bib_todo_playlist_${playlist.id}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.pinnedFolders,
            key = { _, it -> "folder_${it.path}" },
            contentType = { _, _ -> "folder" },
        ) { index, folder ->
            SoundlyStaggeredReveal(
                index = offsets[1] + index,
                itemKey = "todo_folder_${folder.path}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemFolderListTodo(
                    folderName = folder.name,
                    songCount = folder.songCount,
                    onClick = { onFolderClick(folder.path) },
                    onLongClick = { origin -> onFolderLongClick(folder, origin) },
                    isPinned = true,
                    transitionKey = "bib_todo_folder_${folder.path}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.pinnedAlbums,
            key = { _, it -> "album_${it.id}" },
            contentType = { _, _ -> "album" },
        ) { index, album ->
            SoundlyStaggeredReveal(
                index = offsets[2] + index,
                itemKey = "todo_album_${album.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaAlbumList(
                    album = album,
                    caratulaUri = albumArtProvider(album.id),
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { origin -> onAlbumLongClick(album, origin) },
                    isPinned = true,
                    transitionKey = "bib_todo_album_${album.id}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.pinnedArtists,
            key = { _, it -> "artist_${it.id}" },
            contentType = { _, _ -> "artist" },
        ) { index, artist ->
            SoundlyStaggeredReveal(
                index = offsets[3] + index,
                itemKey = "todo_artist_${artist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaArtistList(
                    artist = artist,
                    caratulaUri = artistArtProvider(artist.id),
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { origin -> onArtistLongClick(artist, origin) },
                    isPinned = true,
                    transitionKey = "bib_todo_artist_${artist.id}",
                )
            }
        }

        // --- SECTION: UNPINNED LOCAL ITEMS ---
        itemsIndexed(
            items = partitioned.unpinnedPlaylists,
            key = { _, it -> "playlist_${it.id}" },
            contentType = { _, _ -> "playlist" },
        ) { index, playlist ->
            SoundlyStaggeredReveal(
                index = offsets[4] + index,
                itemKey = "todo_pl_${playlist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaPlaylistList(
                    playlist = playlist,
                    onClick = { onPlaylistClick(playlist.id) },
                    onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                    isPinned = false,
                    transitionKey = "bib_todo_playlist_${playlist.id}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.unpinnedFolders,
            key = { _, it -> "folder_${it.path}" },
            contentType = { _, _ -> "folder" },
        ) { index, folder ->
            SoundlyStaggeredReveal(
                index = offsets[5] + index,
                itemKey = "todo_folder_${folder.path}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemFolderListTodo(
                    folderName = folder.name,
                    songCount = folder.songCount,
                    onClick = { onFolderClick(folder.path) },
                    onLongClick = { origin -> onFolderLongClick(folder, origin) },
                    isPinned = false,
                    transitionKey = "bib_todo_folder_${folder.path}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.unpinnedAlbums,
            key = { _, it -> "album_${it.id}" },
            contentType = { _, _ -> "album" },
        ) { index, album ->
            SoundlyStaggeredReveal(
                index = offsets[6] + index,
                itemKey = "todo_album_${album.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaAlbumList(
                    album = album,
                    caratulaUri = albumArtProvider(album.id),
                    onClick = { onAlbumClick(album.id) },
                    onLongClick = { origin -> onAlbumLongClick(album, origin) },
                    isPinned = false,
                    transitionKey = "bib_todo_album_${album.id}",
                )
            }
        }

        itemsIndexed(
            items = partitioned.unpinnedArtists,
            key = { _, it -> "artist_${it.id}" },
            contentType = { _, _ -> "artist" },
        ) { index, artist ->
            SoundlyStaggeredReveal(
                index = offsets[7] + index,
                itemKey = "todo_artist_${artist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemBibliotecaArtistList(
                    artist = artist,
                    caratulaUri = artistArtProvider(artist.id),
                    onClick = { onArtistClick(artist.id) },
                    onLongClick = { origin -> onArtistLongClick(artist, origin) },
                    isPinned = false,
                    transitionKey = "bib_todo_artist_${artist.id}",
                )
            }
        }
    }
}

private data class AllLibraryPartitionedLists(
    val pinnedPlaylists: List<Playlist>,
    val unpinnedPlaylists: List<Playlist>,
    val pinnedFolders: List<FolderSummary>,
    val unpinnedFolders: List<FolderSummary>,
    val pinnedAlbums: List<Album>,
    val unpinnedAlbums: List<Album>,
    val pinnedArtists: List<Artist>,
    val unpinnedArtists: List<Artist>,
)

@Composable
internal fun BibliotecaInlineEmptyState(
    title: String,
    message: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
