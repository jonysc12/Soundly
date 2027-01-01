package com.soundly.feature.biblioteca.pages

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.LibraryLayout
import com.soundly.feature.biblioteca.LikedPreview
import com.soundly.feature.biblioteca.OfflineLibraryUi
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.ui.componentes.soundlyAnimateItem

/** Biblioteca del dispositivo. */
@Composable
internal fun LibraryOfflinePage(
    library: OfflineLibraryUi,
    filter: LibraryFilter?,
    layout: LibraryLayout,
    showFoldersFilter: Boolean,
    isLoading: Boolean,
    backEnabled: Boolean,
    actions: LibraryEntryActions,
    onFilterSelected: (LibraryFilter?) -> Unit,
    onLayoutChange: (LibraryLayout) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onRefresh: suspend () -> Unit,
    likedPreview: LikedPreview = LikedPreview(),
) {
    val columns = rememberLibraryColumns()
    val liked = rememberLikedEntry(library.liked, library.pinned)
    val tiles = rememberOfflineTiles(
        library = library,
        showFolders = showFoldersFilter,
        onCreatePlaylistClick = onCreatePlaylistClick,
        onFoldersClick = { onFilterSelected(LibraryFilter.FOLDERS) },
    )
    val playlistCount = library.playlists.size + library.remotePlaylists.size
    val playlistsText = pluralStringResource(R.plurals.search_count_playlists, playlistCount, playlistCount)
    val albumsText = pluralStringResource(R.plurals.search_count_albums, library.albums.size, library.albums.size)
    val artistsText = pluralStringResource(R.plurals.search_count_artists, library.artists.size, library.artists.size)

    val pinnedTitle = stringResource(R.string.cd_pinned)
    val playlistsTitle = stringResource(R.string.online_playlists_section_title)
    val albumsTitle = stringResource(R.string.online_albums_section_title)
    val artistsTitle = stringResource(R.string.online_artists_section_title)
    val foldersTitle = stringResource(R.string.online_folders_section_title)
    val remoteTitle = stringResource(
        when {
            library.hasYouTube && library.hasSoundlyCloud -> R.string.library_cloud_section_title
            library.hasYouTube -> R.string.biblioteca_source_youtube
            else -> R.string.biblioteca_source_soundly_cloud
        }
    )

    LibraryScaffold(
        filter = filter,
        showAlbumsFilter = true,
        showFoldersFilter = showFoldersFilter,
        backEnabled = backEnabled,
        onFilterSelected = onFilterSelected,
        onRefresh = onRefresh,
    ) { seeAll ->
        when (filter) {
            null -> {
                libraryMosaic(liked, likedPreview, isLoading && library.playlists.isEmpty(), tiles, isWide = columns > 3, actions = actions)
                libraryPinned(title = pinnedTitle, entries = library.pinned, columns = columns, actions = actions)
                if (library.overviewPlaylists.isNotEmpty()) {
                    val shown = library.overviewPlaylists.take(columns * OVERVIEW_GRID_ROWS)
                    librarySectionTitle(
                        key = "playlists",
                        title = playlistsTitle,
                        count = playlistCount,
                        onSeeAll = { seeAll.open(LibraryFilter.PLAYLISTS) },
                    )
                    libraryEntries("todo_playlists", shown, LibraryLayout.GRID, columns, actions)
                }
                libraryEntryCarousel("todo_remote", remoteTitle, library.remotePlaylists, actions) {
                    seeAll.open(LibraryFilter.PLAYLISTS)
                }
                libraryEntryCarousel("todo_artists", artistsTitle, library.artists, actions) {
                    seeAll.open(LibraryFilter.ARTISTS)
                }
                // En una ventana ancha el mazo quedaría perdido: allí los álbumes van en tira.
                if (columns <= 3) {
                    libraryAlbumDeck(albumsTitle, library.albums, actions) { seeAll.open(LibraryFilter.ALBUMS) }
                } else {
                    libraryEntryCarousel("todo_albums", albumsTitle, library.albums, actions) { seeAll.open(LibraryFilter.ALBUMS) }
                }
                libraryEntryCarousel("todo_folders", foldersTitle, library.favoriteFolders, actions) {
                    seeAll.open(LibraryFilter.FOLDERS)
                }
                if (library.isOverviewEmpty) {
                    if (isLoading) librarySkeleton(LibrarySkeletonKind.Spotlight, columns, topPadding = 16.dp)
                    else item(key = "empty_todo", contentType = "empty") {
                        LibraryEmptyState(
                            title = stringResource(R.string.library_empty_title),
                            message = stringResource(R.string.library_empty_message),
                            modifier = soundlyAnimateItem(),
                        )
                    }
                }
            }

            LibraryFilter.PLAYLISTS -> {
                item(key = "bar_playlists", contentType = "bar") {
                    LibraryCollectionBar(playlistsText, layout, onLayoutChange, onCreate = onCreatePlaylistClick)
                }
                libraryEntries("playlists", library.playlists, layout, columns, actions)
                if (library.remotePlaylists.isNotEmpty()) {
                    librarySectionTitle(key = "remote", title = remoteTitle)
                    libraryEntries("remote", library.remotePlaylists, layout, columns, actions)
                }
                if (playlistCount == 0) {
                    libraryEmptyOrLoading(
                        isLoading, LibrarySkeletonKind.Spotlight, columns, R.string.playlists_empty_title, R.string.playlists_empty_message, onCreatePlaylistClick,
                    )
                }
            }

            LibraryFilter.ALBUMS -> libraryCollection(
                section = "albums",
                kind = LibrarySkeletonKind.Spotlight,
                countText = albumsText,
                entries = library.albums,
                layout = layout,
                columns = columns,
                actions = actions,
                isLoading = isLoading,
                emptyTitle = R.string.albums_empty_title,
                emptyMessage = R.string.albums_empty_message,
                onLayoutChange = onLayoutChange,
            )

            LibraryFilter.ARTISTS -> libraryCollection(
                section = "artists",
                kind = LibrarySkeletonKind.Portrait,
                countText = artistsText,
                entries = library.artists,
                layout = layout,
                columns = columns + 1,
                actions = actions,
                isLoading = isLoading,
                emptyTitle = R.string.artists_empty_title,
                emptyMessage = R.string.artists_empty_message,
                onLayoutChange = onLayoutChange,
            )

            LibraryFilter.FOLDERS -> libraryCollection(
                section = "folders",
                kind = LibrarySkeletonKind.Folder,
                countText = foldersTitle,
                entries = library.folders,
                layout = layout,
                columns = columns,
                actions = actions,
                isLoading = isLoading,
                emptyTitle = R.string.folders_empty_title,
                emptyMessage = R.string.folders_empty_message,
                onLayoutChange = onLayoutChange,
            )
        }
    }
}

@Composable
private fun rememberOfflineTiles(
    library: OfflineLibraryUi,
    showFolders: Boolean,
    onCreatePlaylistClick: () -> Unit,
    onFoldersClick: () -> Unit,
): List<LibraryTile> {
    val createTile = rememberCreateTile(stringResource(R.string.downloaded_badge_local), onCreatePlaylistClick)
    val foldersTile = rememberFoldersTile(library.folders, onFoldersClick).takeIf { showFolders }
    return remember(createTile, foldersTile) { listOfNotNull(foldersTile, createTile) }
}

/** «Me gusta» como elemento de la Biblioteca, para abrirlo, reproducirlo y sacar su menú igual que los demás. */
@Composable
internal fun rememberLikedEntry(liked: Playlist?, pinned: List<LibraryEntry>): LibraryEntry.PlaylistItem? = remember(liked, pinned) {
    liked?.let { playlist -> LibraryEntry.PlaylistItem(playlist, isPinned = pinned.any { it.key == "playlist_${playlist.id}" }) }
}

/** Acceso para crear una lista; [destination] dice dónde se guardará. */
@Composable
internal fun rememberCreateTile(destination: String, onClick: () -> Unit): LibraryTile {
    val title = stringResource(R.string.online_create_playlist_btn)
    return remember(title, destination, onClick) { LibraryTile("create", title, Icons.Rounded.Add, CreateAccent, destination, onClick = onClick) }
}

/** Acceso a las carpetas con las canciones que suman; sin carpetas no hay acceso. */
@Composable
internal fun rememberFoldersTile(folders: List<LibraryEntry>, onClick: () -> Unit): LibraryTile? {
    if (folders.isEmpty()) return null
    val title = stringResource(R.string.online_folders_section_title)
    val songCount = remember(folders) { folders.sumOf { (it as? LibraryEntry.FolderItem)?.folder?.songCount ?: 0 } }
    val songs = songsCountText(songCount)
    return remember(title, songs, onClick) { LibraryTile("folders", title, Icons.Rounded.Folder, FoldersAccent, songs, onClick = onClick) }
}

internal fun LazyListScope.libraryEntryCarousel(
    section: String,
    title: String,
    entries: List<LibraryEntry>,
    actions: LibraryEntryActions,
    onSeeAll: () -> Unit,
) {
    libraryCarousel(
        key = section,
        title = title,
        items = entries,
        itemKey = { it.key },
        onSeeAll = onSeeAll,
    ) { entry -> LibraryEntryCard(entry, section, actions, Modifier.width(entry.carouselWidth)) }
}

private val LibraryEntry.carouselWidth: Dp
    get() = when (this) {
        is LibraryEntry.ArtistItem -> LibraryArtistWidth
        is LibraryEntry.FolderItem -> LibraryFolderWidth
        else -> LibrarySpotlightWidth
    }

internal fun LazyListScope.libraryCollection(
    section: String,
    kind: LibrarySkeletonKind,
    countText: String,
    entries: List<LibraryEntry>,
    layout: LibraryLayout,
    columns: Int,
    actions: LibraryEntryActions,
    isLoading: Boolean,
    emptyTitle: Int,
    emptyMessage: Int,
    onLayoutChange: (LibraryLayout) -> Unit,
) {
    if (entries.isEmpty()) {
        libraryEmptyOrLoading(isLoading, kind, columns, emptyTitle, emptyMessage)
        return
    }
    item(key = "bar_$section", contentType = "bar") {
        LibraryCollectionBar(countText, layout, onLayoutChange, modifier = soundlyAnimateItem())
    }
    libraryEntries(section, entries, layout, columns, actions)
}

internal fun LazyListScope.libraryEmptyOrLoading(
    isLoading: Boolean,
    kind: LibrarySkeletonKind,
    columns: Int,
    emptyTitle: Int,
    emptyMessage: Int,
    onCreate: (() -> Unit)? = null,
) {
    if (isLoading) {
        librarySkeleton(kind, columns, rows = if (kind == LibrarySkeletonKind.Folder) 3 else 2)
        return
    }
    item(key = "empty_$emptyTitle", contentType = "empty") {
        LibraryEmptyState(
            title = stringResource(emptyTitle),
            message = stringResource(emptyMessage),
            modifier = soundlyAnimateItem(),
            onCreate = onCreate,
        )
    }
}
