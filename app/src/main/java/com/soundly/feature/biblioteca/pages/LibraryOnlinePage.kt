package com.soundly.feature.biblioteca.pages

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.LibraryLayout
import com.soundly.feature.biblioteca.LikedPreview
import com.soundly.feature.biblioteca.OnlineLibraryUi
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.ui.componentes.soundlyAnimateItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Qué partes de la Biblioteca online siguen cargando. */
internal data class OnlineLibraryLoading(
    val playlists: Boolean,
    val subscriptions: Boolean,
    val podcasts: Boolean,
    val folders: Boolean,
)

/** Biblioteca del modo online: mismas secciones que la del dispositivo más descargas, artistas seguidos y podcasts. */
@Composable
internal fun LibraryOnlinePage(
    library: OnlineLibraryUi,
    podcasts: ImmutableList<CloudHomeItem>,
    activeDownloads: StateFlow<Map<String, CacheDownloadProgress>>,
    activeImports: StateFlow<ImmutableList<ActiveSpotifyImport>>,
    selectedFilter: LibraryFilter?,
    layout: LibraryLayout,
    showFoldersFilter: Boolean,
    isYouTubeSignedIn: Boolean,
    loading: OnlineLibraryLoading,
    backEnabled: Boolean,
    actions: LibraryEntryActions,
    onFilterSelected: (LibraryFilter?) -> Unit,
    onLayoutChange: (LibraryLayout) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onImportClick: () -> Unit,
    onActiveImportClick: (ActiveSpotifyImport) -> Unit,
    onDownloadedClick: (DownloadedContent) -> Unit,
    onSubscriptionClick: (ArtistSubscription) -> Unit,
    onPodcastClick: (CloudHomeItem) -> Unit,
    onRefresh: suspend () -> Unit,
    likedPreview: LikedPreview = LikedPreview(),
) {
    // El filtro se comparte con el modo offline; los que aquí no existen equivalen al resumen.
    val filter = selectedFilter.takeUnless {
        it == LibraryFilter.ALBUMS || (it == LibraryFilter.FOLDERS && !showFoldersFilter)
    }
    val columns = rememberLibraryColumns()
    // YouTube puede repetir un programa y la fila necesita claves únicas.
    val uniquePodcasts = remember(podcasts) { podcasts.distinctBy { it.id to it.title } }
    val liked = rememberLikedEntry(library.liked, library.pinned)
    val tiles = rememberOnlineTiles(
        library = library,
        showFolders = showFoldersFilter,
        isYouTubeSignedIn = isYouTubeSignedIn,
        actions = actions,
        onCreatePlaylistClick = onCreatePlaylistClick,
        onImportClick = onImportClick,
        onFoldersClick = { onFilterSelected(LibraryFilter.FOLDERS) },
    )
    // Solo cambia cuando empieza o termina una importación; cada fila observa su propio avance.
    val importIdsFlow = remember(activeImports) {
        activeImports.map { list -> list.map { it.importId } }.distinctUntilChanged()
    }
    val importIds by importIdsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val playlistsText = pluralStringResource(R.plurals.search_count_playlists, library.playlists.size, library.playlists.size)
    val artistsText = pluralStringResource(R.plurals.search_count_artists, library.subscriptions.size, library.subscriptions.size)

    val pinnedTitle = stringResource(R.string.cd_pinned)
    val playlistsTitle = stringResource(R.string.online_playlists_section_title)
    val downloadedTitle = stringResource(R.string.online_device_section_title)
    val foldersTitle = stringResource(R.string.online_downloads_local_section_title)
    val foldersCountTitle = stringResource(R.string.online_folders_section_title)
    val podcastsTitle = stringResource(R.string.online_podcasts_section_title)
    val artistsTitle = stringResource(
        if (isYouTubeSignedIn) R.string.online_subscriptions_section_title else R.string.guest_artists_section_title
    )

    LibraryScaffold(
        filter = filter,
        showAlbumsFilter = false,
        showFoldersFilter = showFoldersFilter,
        backEnabled = backEnabled,
        onFilterSelected = onFilterSelected,
        onRefresh = onRefresh,
    ) { seeAll ->
        when (filter) {
            null, LibraryFilter.ALBUMS -> {
                libraryMosaic(liked, likedPreview, loading.playlists && library.playlists.isEmpty(), tiles, isWide = columns > 3, actions = actions)
                libraryActiveImports(importIds, activeImports, onActiveImportClick)
                libraryPinned(title = pinnedTitle, entries = library.pinned, columns = columns, actions = actions)
                if (library.overviewPlaylists.isNotEmpty()) {
                    librarySectionTitle(
                        key = "playlists",
                        title = playlistsTitle,
                        count = library.playlists.size,
                        onSeeAll = { seeAll.open(LibraryFilter.PLAYLISTS) },
                    )
                    libraryEntries(
                        section = "online_playlists",
                        entries = library.overviewPlaylists.take(columns * OVERVIEW_GRID_ROWS),
                        layout = LibraryLayout.GRID,
                        columns = columns,
                        actions = actions,
                    )
                } else if (loading.playlists && library.playlists.isEmpty()) {
                    librarySectionTitle(key = "playlists", title = playlistsTitle)
                    librarySkeleton(LibrarySkeletonKind.Spotlight, columns)
                }
                libraryStripCarousel(
                    key = "online_downloaded",
                    title = downloadedTitle,
                    items = library.downloaded,
                    itemKey = { it.key },
                    columns = columns,
                ) { item, modifier ->
                    LibraryDownloadedCard(
                        item = item,
                        activeDownloads = activeDownloads,
                        onClick = { onDownloadedClick(item) },
                        modifier = modifier,
                    )
                }
                if (library.subscriptions.isEmpty() && loading.subscriptions) {
                    libraryCarouselSkeleton("online_artists", artistsTitle, LibrarySkeletonKind.Portrait)
                }
                libraryCarousel(
                    key = "online_artists",
                    title = artistsTitle,
                    items = library.subscriptions,
                    itemKey = { it.id },
                    onSeeAll = { seeAll.open(LibraryFilter.ARTISTS) },
                ) { subscription ->
                    LibrarySubscriptionCard(
                        subscription = subscription,
                        section = "online",
                        onClick = { onSubscriptionClick(subscription) },
                        modifier = Modifier.width(LibraryArtistWidth),
                    )
                }
                if (isYouTubeSignedIn) {
                    if (podcasts.isEmpty() && loading.podcasts) {
                        libraryCarouselSkeleton("online_podcasts", podcastsTitle, LibrarySkeletonKind.Square)
                    }
                    libraryCarousel(
                        key = "online_podcasts",
                        title = podcastsTitle,
                        items = uniquePodcasts,
                        itemKey = { "${it.id}_${it.title}" },
                    ) { podcast ->
                        LibraryPodcastCard(
                            item = podcast,
                            onClick = { onPodcastClick(podcast) },
                            modifier = Modifier.width(LibrarySquareWidth),
                        )
                    }
                }
                libraryCarousel(
                    key = "online_folders",
                    title = foldersTitle,
                    items = library.folders,
                    itemKey = { it.key },
                    onSeeAll = if (showFoldersFilter) ({ seeAll.open(LibraryFilter.FOLDERS) }) else null,
                ) { entry ->
                    LibraryEntryCard(
                        entry = entry,
                        section = "online_folders",
                        actions = actions,
                        modifier = Modifier.width(LibraryFolderWidth),
                    )
                }
            }

            LibraryFilter.PLAYLISTS -> {
                item(key = "bar_playlists", contentType = "bar") {
                    LibraryCollectionBar(playlistsText, layout, onLayoutChange, onCreate = onCreatePlaylistClick)
                }
                libraryActiveImports(importIds, activeImports, onActiveImportClick)
                libraryEntries("online_all_playlists", library.playlists, layout, columns, actions)
                if (library.playlists.isEmpty()) {
                    libraryEmptyOrLoading(
                        loading.playlists, LibrarySkeletonKind.Spotlight, columns, R.string.playlists_empty_title, R.string.playlists_empty_message, onCreatePlaylistClick,
                    )
                }
            }

            LibraryFilter.ARTISTS -> {
                if (library.subscriptions.isEmpty()) {
                    libraryEmptyOrLoading(
                        loading.subscriptions, LibrarySkeletonKind.Portrait, columns + 1, R.string.artists_empty_title, R.string.artists_empty_message,
                    )
                } else {
                    item(key = "bar_artists", contentType = "bar") {
                        LibraryCollectionBar(artistsText, layout = null, onLayoutChange = onLayoutChange)
                    }
                    libraryGrid(
                        key = "online_all_artists",
                        count = library.subscriptions.size,
                        columns = columns + 1,
                        cellKey = { library.subscriptions[it].id },
                        rowGap = 20.dp,
                    ) { index, modifier ->
                        val subscription = library.subscriptions[index]
                        LibrarySubscriptionCard(
                            subscription = subscription,
                            section = "online_all",
                            onClick = { onSubscriptionClick(subscription) },
                            modifier = modifier,
                        )
                    }
                }
            }

            LibraryFilter.FOLDERS -> libraryCollection(
                section = "online_all_folders",
                kind = LibrarySkeletonKind.Folder,
                countText = foldersCountTitle,
                entries = library.folders,
                layout = layout,
                columns = columns,
                actions = actions,
                isLoading = loading.folders,
                emptyTitle = R.string.folders_empty_title,
                emptyMessage = R.string.folders_empty_message,
                onLayoutChange = onLayoutChange,
            )
        }
    }
}

private fun LazyListScope.libraryActiveImports(
    importIds: List<String>,
    activeImports: StateFlow<ImmutableList<ActiveSpotifyImport>>,
    onClick: (ActiveSpotifyImport) -> Unit,
) {
    items(items = importIds, key = { "importing_$it" }, contentType = { "importing" }) { importId ->
        val itemFlow = remember(activeImports, importId) {
            activeImports.map { list -> list.firstOrNull { it.importId == importId } }.distinctUntilChanged()
        }
        val item by itemFlow.collectAsStateWithLifecycle(
            initialValue = activeImports.value.firstOrNull { it.importId == importId },
        )
        item?.let { importing ->
            LibraryImportRow(
                item = importing,
                onClick = { onClick(importing) },
                modifier = soundlyAnimateItem().padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun rememberOnlineTiles(
    library: OnlineLibraryUi,
    showFolders: Boolean,
    isYouTubeSignedIn: Boolean,
    actions: LibraryEntryActions,
    onCreatePlaylistClick: () -> Unit,
    onImportClick: () -> Unit,
    onFoldersClick: () -> Unit,
): List<LibraryTile> {
    val downloads = library.downloads
    val downloadsCount = downloads?.songCount?.takeIf { it > 0 }?.let { songsCountText(it) }
    val downloadsTitle = stringResource(R.string.downloads_playlist_title)
    val importTitle = stringResource(R.string.import_playlists_card_title)
    val importSources = stringResource(R.string.import_playlists_card_subtitle)
    // Con la cuenta conectada, la lista se crea en YouTube Music.
    val createTile = rememberCreateTile(
        destination = stringResource(if (isYouTubeSignedIn) R.string.biblioteca_source_youtube else R.string.downloaded_badge_local),
        onClick = onCreatePlaylistClick,
    )
    val foldersTile = rememberFoldersTile(library.folders, onFoldersClick).takeIf { showFolders }
    return remember(downloads, library.pinned, downloadsTitle, foldersTile, createTile, importSources, actions, onImportClick) {
        buildList {
            if (downloads != null) {
                val entry = LibraryEntry.PlaylistItem(downloads, isPinned = library.pinned.any { it.key == "playlist_${downloads.id}" })
                add(
                    LibraryTile(
                        id = "downloads",
                        title = downloadsTitle,
                        icon = Icons.Rounded.Download,
                        accent = DownloadsAccent,
                        supporting = downloadsCount,
                        entry = entry,
                        onClick = { actions.open(entry) },
                    )
                )
            }
            if (foldersTile != null) add(foldersTile)
            add(createTile)
            add(LibraryTile("import", importTitle, Icons.Rounded.LibraryAdd, ImportAccent, importSources, onClick = onImportClick))
        }
    }
}
