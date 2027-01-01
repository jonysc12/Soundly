package com.soundly.home.ui

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.cloud.SoundlyCloudScreen
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.biblioteca.BibliotecaPage
import com.soundly.feature.biblioteca.BibliotecaViewModel
import com.soundly.feature.home.HomePage
import com.soundly.feature.library.LibraryPage
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.pages.AlbumDetailScreen
import com.soundly.feature.library.pages.ArtistDetailScreen
import com.soundly.feature.library.pages.FolderDetailScreen
import com.soundly.feature.library.pages.MoodDetailScreen
import com.soundly.feature.library.pages.MoodsGenresDetailScreen
import com.soundly.feature.library.pages.NewReleasesDetailScreen
import com.soundly.feature.library.pages.PlaylistDetailScreen
import com.soundly.feature.library.pages.PodcastsDetailScreen
import com.soundly.feature.library.pages.RankingsDetailScreen
import com.soundly.feature.search.SearchCollectionCard
import com.soundly.feature.search.SearchCollectionDetailScreen
import com.soundly.feature.search.SearchMode
import com.soundly.feature.search.SearchPage
import com.soundly.feature.search.SearchViewModel
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.consumePendingContainerTransformKey
import com.soundly.viewmodel.HomeScreenViewModel
import kotlinx.coroutines.launch

@Immutable
internal sealed interface DetailDestination {
    val transitionKey: String?

    data class Album(
        val id: Long,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Artist(
        val id: Long,
        override val transitionKey: String? = null,
        val name: String = "",
    ) : DetailDestination

    /** "Ver todo" de un artista: [artist] es el destino serializado de su página. */
    data class ArtistCatalog(
        val artist: String,
        val title: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Playlist(
        val id: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Folder(
        val path: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class CloudAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class CloudArtist(
        val id: String,
        val name: String,
        val thumbnailUrl: String,
        val url: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class CloudPlaylist(
        val id: String,
        val title: String,
        val uploader: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Mood(
        val id: String,
        val title: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class CloudHome(
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class NewReleases(
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Rankings(
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class MoodsGenres(
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class Podcasts(
        override val transitionKey: String? = null,
    ) : DetailDestination

    data class SearchCollection(
        val id: String,
        val title: String,
        val subtitle: String,
        val thumbnailUrl: String,
        val accentArgb: Long,
        val isLocal: Boolean,
        override val transitionKey: String? = null,
    ) : DetailDestination

    /** Detalle abierto desde Cuentas: [route] es su ruta serializada, que incluye el perfil. */
    data class Account(
        val route: String,
        override val transitionKey: String? = null,
    ) : DetailDestination
}

internal fun DetailDestination?.sameEntityAs(other: DetailDestination?): Boolean {
    if (this == null || other == null) return false
    return when (this) {
        is DetailDestination.Album -> other is DetailDestination.Album && id == other.id
        is DetailDestination.Artist -> other is DetailDestination.Artist && id == other.id
        is DetailDestination.Playlist -> other is DetailDestination.Playlist && id == other.id
        is DetailDestination.Folder -> other is DetailDestination.Folder && path == other.path
        is DetailDestination.CloudAlbum -> other is DetailDestination.CloudAlbum && id == other.id
        // Sin ID (abierto por su nombre) solo el nombre los distingue.
        is DetailDestination.CloudArtist -> other is DetailDestination.CloudArtist && id == other.id &&
            (id.isNotBlank() || name.equals(other.name, ignoreCase = true))
        is DetailDestination.ArtistCatalog ->
            other is DetailDestination.ArtistCatalog && artist == other.artist && title == other.title
        is DetailDestination.CloudPlaylist -> other is DetailDestination.CloudPlaylist && id == other.id
        is DetailDestination.Mood -> other is DetailDestination.Mood && id == other.id
        is DetailDestination.CloudHome -> other is DetailDestination.CloudHome
        is DetailDestination.NewReleases -> other is DetailDestination.NewReleases
        is DetailDestination.Rankings -> other is DetailDestination.Rankings
        is DetailDestination.MoodsGenres -> other is DetailDestination.MoodsGenres
        is DetailDestination.Podcasts -> other is DetailDestination.Podcasts
        is DetailDestination.SearchCollection -> other is DetailDestination.SearchCollection && id == other.id
        is DetailDestination.Account -> other is DetailDestination.Account && route == other.route
    }
}

/**
 * Convierte un ítem de la nube en el destino de detalle correspondiente, replicando la
 * heurística que usa el Home para decidir entre álbum, artista y playlist.
 */
private fun cloudItemToDestination(
    item: CloudHomeItem,
    transitionKey: String? = null,
): DetailDestination = when {
    item.type == ResultType.ALBUM ||
        item.id.startsWith("MPREb_") ||
        item.id.startsWith("OLAK5uy_") ->
        DetailDestination.CloudAlbum(
            id = item.id,
            title = item.title,
            artist = item.subtitle,
            thumbnailUrl = item.thumbnailUrl,
            transitionKey = transitionKey,
        )

    item.type == ResultType.ARTIST || item.id.startsWith("UC") ->
        DetailDestination.CloudArtist(
            id = item.id,
            name = item.title,
            thumbnailUrl = item.thumbnailUrl,
            url = item.videoUrl,
            transitionKey = transitionKey,
        )

    else -> DetailDestination.CloudPlaylist(
        id = item.id,
        title = item.title,
        uploader = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        transitionKey = transitionKey,
    )
}

internal fun com.soundly.cloud.Song.toAppSong(): Song {
    val watchUrl = videoUrl.ifBlank { "https://www.youtube.com/watch?v=$id" }
    return Song(
        id = id.hashCode().toLong(),
        title = title,
        artist = artist,
        artistId = 0L,
        album = album.ifBlank { "Cloud" },
        albumId = 0L,
        dateAdded = 0L,
        duration = durationSeconds * 1000L,
        path = streamUrl?.takeIf { it.isNotBlank() } ?: watchUrl,
        thumbnailUrl = thumbnailUrl.takeIf { it.isNotBlank() },
    )
}

internal fun DetailDestination.toPersistedValue(): String = when (this) {
    is DetailDestination.Album -> "album:$id"
    is DetailDestination.Artist -> if (name.isBlank()) "artist:$id" else "artist:$id|${Uri.encode(name)}"
    is DetailDestination.ArtistCatalog -> "artistcatalog:${Uri.encode(artist)}|${Uri.encode(title)}"
    is DetailDestination.Playlist -> "playlist:$id"
    is DetailDestination.Folder -> "folder:$path"
    is DetailDestination.CloudAlbum -> listOf(
        "cloudalbum:${Uri.encode(id)}",
        Uri.encode(title),
        Uri.encode(artist),
        Uri.encode(thumbnailUrl),
    ).joinToString("|")
    is DetailDestination.CloudArtist -> listOf(
        "cloudartist:${Uri.encode(id)}",
        Uri.encode(name),
        Uri.encode(thumbnailUrl),
        Uri.encode(url),
    ).joinToString("|")
    is DetailDestination.CloudPlaylist -> listOf(
        "cloudplaylist:${Uri.encode(id)}",
        Uri.encode(title),
        Uri.encode(uploader),
        Uri.encode(thumbnailUrl),
    ).joinToString("|")
    is DetailDestination.Mood -> listOf(
        "mood:${Uri.encode(id)}",
        Uri.encode(title),
        Uri.encode(thumbnailUrl),
    ).joinToString("|")
    is DetailDestination.CloudHome -> "cloudhome"
    is DetailDestination.NewReleases -> "newreleases"
    is DetailDestination.Rankings -> "rankings"
    is DetailDestination.MoodsGenres -> "moodsgenres"
    is DetailDestination.Podcasts -> "podcasts"
    is DetailDestination.SearchCollection -> listOf(
        "searchcollection:${Uri.encode(id)}",
        Uri.encode(title),
        Uri.encode(subtitle),
        Uri.encode(thumbnailUrl),
        accentArgb.toString(),
        isLocal.toString(),
    ).joinToString("|")
    is DetailDestination.Account -> "account:$route"
}

internal fun persistedValueToDetail(value: String): DetailDestination? {
    val parts = value.split(":", limit = 2)
    if (value == "cloudhome") return DetailDestination.CloudHome(transitionKey = null)
    if (value == "newreleases") return DetailDestination.NewReleases(transitionKey = null)
    if (value == "rankings") return DetailDestination.Rankings(transitionKey = null)
    if (value == "moodsgenres") return DetailDestination.MoodsGenres(transitionKey = null)
    if (value == "podcasts") return DetailDestination.Podcasts(transitionKey = null)
    if (parts.size != 2) return null
    return when (parts[0]) {
        "album" -> parts[1].toLongOrNull()?.let { DetailDestination.Album(it, transitionKey = null) }
        "artist" -> {
            val sub = parts[1].split("|")
            sub[0].toLongOrNull()?.let { id ->
                DetailDestination.Artist(id, transitionKey = null, name = sub.getOrNull(1)?.let(Uri::decode).orEmpty())
            }
        }
        "artistcatalog" -> {
            val sub = parts[1].split("|")
            if (sub.size == 2) {
                DetailDestination.ArtistCatalog(artist = Uri.decode(sub[0]), title = Uri.decode(sub[1]))
            } else null
        }
        "playlist" -> DetailDestination.Playlist(parts[1], transitionKey = null)
        "folder" -> DetailDestination.Folder(parts[1], transitionKey = null)
        "account" -> DetailDestination.Account(parts[1], transitionKey = null)
        "cloudalbum" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) {
                DetailDestination.CloudAlbum(
                    id = Uri.decode(sub[0]),
                    title = Uri.decode(sub[1]),
                    artist = Uri.decode(sub[2]),
                    thumbnailUrl = Uri.decode(sub[3]),
                    transitionKey = null,
                )
            } else null
        }
        "cloudplaylist" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) {
                DetailDestination.CloudPlaylist(
                    id = Uri.decode(sub[0]),
                    title = Uri.decode(sub[1]),
                    uploader = Uri.decode(sub[2]),
                    thumbnailUrl = Uri.decode(sub[3]),
                    transitionKey = null,
                )
            } else null
        }
        "cloudartist" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) {
                DetailDestination.CloudArtist(
                    id = Uri.decode(sub[0]),
                    name = Uri.decode(sub[1]),
                    thumbnailUrl = Uri.decode(sub[2]),
                    url = Uri.decode(sub[3]),
                    transitionKey = null,
                )
            } else null
        }
        "mood" -> {
            val sub = parts[1].split("|")
            if (sub.size == 3) {
                DetailDestination.Mood(
                    id = Uri.decode(sub[0]),
                    title = Uri.decode(sub[1]),
                    thumbnailUrl = Uri.decode(sub[2]),
                    transitionKey = null,
                )
            } else null
        }
        "searchcollection" -> {
            val sub = parts[1].split("|")
            if (sub.size == 6) {
                DetailDestination.SearchCollection(
                    id = Uri.decode(sub[0]),
                    title = Uri.decode(sub[1]),
                    subtitle = Uri.decode(sub[2]),
                    thumbnailUrl = Uri.decode(sub[3]),
                    accentArgb = sub[4].toLongOrNull() ?: 0xFF1E5F74L,
                    isLocal = sub[5].toBooleanStrictOrNull() ?: false,
                    transitionKey = null,
                )
            } else null
        }
        else -> null
    }
}

/**
 * Contenido principal paginado de [HomeScreen] (Home, Librería, Biblioteca y Búsqueda).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeMainContent(
    pagerState: PagerState,
    showHomePage: Boolean,
    homeDetailNavigator: HomeDetailNavigator,
    homeBarAvatar: HomeBarAvatar,
    searchDetailNavigator: HomeDetailNavigator,
    isSearchExpanded: Boolean,
    homeListState: LazyListState,
    libraryViewModel: LibraryViewModel,
    bibliotecaViewModel: BibliotecaViewModel,
    searchViewModel: SearchViewModel,
    homeScreenViewModel: HomeScreenViewModel,
    onAlbumDetailVisibilityChanged: (Boolean) -> Unit,
    onArtistEdgeToEdgeChanged: (Boolean) -> Unit,
    onBibliotecaDetailVisibilityChanged: (Boolean) -> Unit,
    onBibliotecaArtistEdgeToEdgeChanged: (Boolean) -> Unit,
    onCurrentLibraryArtistChanged: (Long?) -> Unit,
    onCurrentBibliotecaArtistChanged: (Long?) -> Unit,
    externalArtistRequest: Long?,
    onExternalRequestConsumed: () -> Unit,
    onOpenHomeDetail: (DetailDestination) -> Unit,
    onOpenSearchDetail: (DetailDestination) -> Unit,
    onShowQueue: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onSearchClick: (SearchMode) -> Unit,
    appMode: AppMode = AppMode.ONLINE
) {
    val scope = rememberCoroutineScope()
    val isOnlineMode = appMode == AppMode.ONLINE
    val isPagerMoving = remember(pagerState) { { pagerState.isScrollInProgress } }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            beyondViewportPageCount = 1,
            userScrollEnabled = !isSearchExpanded,
            key = { page -> page }
        ) { page ->
            val pageIndex = if (isOnlineMode) {
                if (showHomePage) {
                    when (page) {
                        0 -> 0
                        1 -> 2
                        2 -> 3
                        else -> 0
                    }
                } else {
                    when (page) {
                        0 -> 2
                        1 -> 3
                        else -> 2
                    }
                }
            } else {
                if (showHomePage) page else page + 1
            }
            // La página se activa al terminar el deslizamiento: hacerlo a mitad (`currentPage`) recalculaba la que sale y
            // la que entra en plena animación, y eran los fotogramas más largos del cambio de pestaña.
            val isActivePage by remember(pagerState, page) {
                derivedStateOf { pagerState.settledPage == page }
            }

            CompositionLocalProvider(LocalDetailHeaderHostActive provides isActivePage) {
                PagerNeighbor(pagerState, page) {
                    Box(Modifier.drawWhileOnScreen(pagerState, page)) {
                        when (pageIndex) {
                            0 -> HomeDetailPage(
                                navigator = homeDetailNavigator,
                                avatar = homeBarAvatar,
                                libraryViewModel = libraryViewModel,
                                homeScreenViewModel = homeScreenViewModel,
                                homeListState = homeListState,
                                onOpenDetail = onOpenHomeDetail,
                                onShowQueue = onShowQueue,
                                onPlaySong = onPlaySong,
                                onPlayCollection = onPlayCollection,
                                onSearchClick = onSearchClick
                            )
                            1 -> LibraryPage(
                                viewModel = libraryViewModel,
                                avatar = homeBarAvatar,
                                onAlbumDetailVisibilityChanged = onAlbumDetailVisibilityChanged,
                                onArtistEdgeToEdgeChanged = onArtistEdgeToEdgeChanged,
                                onCurrentArtistChanged = onCurrentLibraryArtistChanged,
                                onViewQueue = onShowQueue,
                                onPlaySong = onPlaySong,
                                onPlayCollection = onPlayCollection,
                                externalArtistRequest = externalArtistRequest,
                                onExternalRequestConsumed = onExternalRequestConsumed,
                                isHostPageVisible = isActivePage,
                                isHostPagerMoving = isPagerMoving,
                            )
                            2 -> BibliotecaPage(
                                viewModel = bibliotecaViewModel,
                                avatar = homeBarAvatar,
                                onDetailVisibilityChanged = onBibliotecaDetailVisibilityChanged,
                                onArtistEdgeToEdgeChanged = onBibliotecaArtistEdgeToEdgeChanged,
                                onCurrentArtistChanged = onCurrentBibliotecaArtistChanged,
                                onViewQueue = onShowQueue,
                                onPlaySong = onPlaySong,
                                onPlayCollection = onPlayCollection,
                                externalArtistRequest = externalArtistRequest,
                                onExternalRequestConsumed = onExternalRequestConsumed,
                                isHostPageVisible = isActivePage
                            )
                            3 -> SearchDetailPage(
                                navigator = searchDetailNavigator,
                                avatar = homeBarAvatar,
                                libraryViewModel = libraryViewModel,
                                searchViewModel = searchViewModel,
                                homeScreenViewModel = homeScreenViewModel,
                                onOpenDetail = onOpenSearchDetail,
                                onShowQueue = onShowQueue,
                                onPlaySong = onPlaySong,
                                onPlayCollection = onPlayCollection,
                                onBackToBiblioteca = remember(scope, pagerState, showHomePage) {
                                    { scope.launch { pagerState.animateScrollToPage(if (showHomePage) 2 else 1) }; Unit }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailDestinationContent(
    dest: DetailDestination,
    libraryViewModel: LibraryViewModel,
    homeScreenViewModel: HomeScreenViewModel,
    onOpenDetail: (DetailDestination) -> Unit,
    onPopDetail: () -> Unit,
    onShowQueue: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
) {
    when (dest) {
        is DetailDestination.Album -> DetailContainerTarget(key = dest.transitionKey) {
            AlbumDetailScreen(
                albumId = dest.id,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.Artist -> DetailContainerTarget(
            key = dest.transitionKey,
            isDarkContainer = true,
        ) {
            ArtistDetailScreen(
                artistId = dest.id,
                artistNameHint = dest.name,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudPlaylistClick = { id, t, u, thumb ->
                    onOpenDetail(DetailDestination.CloudPlaylist(id, t, u, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.Playlist -> DetailContainerTarget(key = dest.transitionKey) {
            val userPlaylists by libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
            val recapTitle = stringResource(R.string.recap_playlist_title)
            val downloadsTitle = stringResource(R.string.downloads_playlist_title)
            val playlist = remember(userPlaylists, dest.id, recapTitle, downloadsTitle) {
                userPlaylists.find { it.id == dest.id }
                    ?: if (dest.id == com.soundly.data.repository.CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) {
                        Playlist(
                            id = com.soundly.data.repository.CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID,
                            name = downloadsTitle,
                            songCount = 0,
                            isAutoGenerated = true,
                            artworkUri = null,
                            showOnHome = true,
                            updatedAt = 0L
                        )
                    } else if (dest.id == MusicRepository.TOP_MONTH_RECAP_ID) {
                        Playlist(
                            id = MusicRepository.TOP_MONTH_RECAP_ID,
                            name = recapTitle,
                            songCount = 0,
                            isAutoGenerated = true,
                            artworkUri = null,
                            showOnHome = true,
                            updatedAt = 0L
                        )
                    } else if (dest.id.startsWith("VL") || dest.id.startsWith("PL") || dest.id.startsWith("MPREb_") || dest.id.startsWith("sp_local_")) {
                        Playlist(
                            id = dest.id,
                            name = "Playlist",
                            songCount = 0,
                            isAutoGenerated = false,
                            artworkUri = null,
                            showOnHome = false,
                            updatedAt = 0L
                        )
                    } else null
            }

            val playlistSongsFlow = remember(libraryViewModel, dest.id) {
                libraryViewModel.getSongsForPlaylist(dest.id)
            }
            val playlistSongs by playlistSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            if (playlist != null) {
                val finalPlaylist = remember(playlist, dest.id, playlistSongs.size) {
                    if (dest.id == MusicRepository.TOP_MONTH_RECAP_ID) {
                        playlist.copy(songCount = playlistSongs.size)
                    } else playlist
                }

                val homeProfileState by homeScreenViewModel.uiState.collectAsStateWithLifecycle()
                PlaylistDetailScreen(
                    playlist = finalPlaylist,
                    songs = playlistSongs,
                    ownerName = homeProfileState.username,
                    ownerImageUri = homeProfileState.imageUri,
                    albumArtProvider = libraryViewModel::getAlbumArtUri,
                    isCloud = dest.id == com.soundly.data.repository.CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID,
                    onAlbumClick = {
                        onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                    },
                    onArtistClick = {
                        onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                    },
                    onCloudAlbumClick = { id, t, a, thumb ->
                        onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                    },
                    onCloudArtistClick = { id, n, thumb, url ->
                        onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                    },
                    onBack = onPopDetail,
                    onViewQueue = onShowQueue,
                    onPlaySong = onPlaySong,
                    onPlayCollection = onPlayCollection
                )
            } else Box(Modifier.fillMaxSize())
        }
        is DetailDestination.Folder -> DetailContainerTarget(key = dest.transitionKey) {
            FolderDetailScreen(
                folderPath = dest.path,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.CloudAlbum -> DetailContainerTarget(key = dest.transitionKey) {
            AlbumDetailScreen(
                albumId = 0L,
                cloudAlbumId = dest.id,
                cloudTitle = dest.title,
                cloudArtist = dest.artist,
                cloudThumbnailUrl = dest.thumbnailUrl,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.CloudArtist -> DetailContainerTarget(
            key = dest.transitionKey,
            isDarkContainer = true,
        ) {
            ArtistDetailScreen(
                artistId = 0L,
                cloudArtistId = dest.id,
                cloudName = dest.name,
                cloudThumbnailUrl = dest.thumbnailUrl,
                cloudUrl = dest.url,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudPlaylistClick = { id, t, u, thumb ->
                    onOpenDetail(DetailDestination.CloudPlaylist(id, t, u, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.CloudHome -> DetailContainerTarget(key = dest.transitionKey) {
            SoundlyCloudScreen(
                onArtistClick = { id, name, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, name, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onAlbumClick = { id, title, artist, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, title, artist, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onPlaylistClick = { id, title, uploader, thumb ->
                    onOpenDetail(DetailDestination.CloudPlaylist(id, title, uploader, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onSongClick = { cloudSong, queue ->
                    val localQueue = queue.map { it.toAppSong() }
                    val target = localQueue.firstOrNull { it.id == cloudSong.id.hashCode().toLong() } ?: cloudSong.toAppSong()
                    onPlaySong(target, localQueue.ifEmpty { listOf(target) })
                },
                onBack = onPopDetail
            )
        }
        is DetailDestination.CloudPlaylist -> DetailContainerTarget(key = dest.transitionKey) {
            val isDownloadsPlaylist = dest.id == com.soundly.data.repository.CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID
            val downloadsTitle = stringResource(R.string.downloads_playlist_title)
            val cloudPlaylist = remember(dest.id, dest.title, dest.thumbnailUrl, isDownloadsPlaylist, downloadsTitle) {
                Playlist(
                    id = dest.id,
                    name = if (isDownloadsPlaylist) downloadsTitle else dest.title,
                    songCount = 0,
                    isAutoGenerated = isDownloadsPlaylist,
                    artworkUri = if (dest.thumbnailUrl.isNotEmpty()) Uri.parse(dest.thumbnailUrl) else null
                )
            }
            PlaylistDetailScreen(
                playlist = cloudPlaylist,
                songs = emptyList(),
                ownerName = dest.uploader,
                ownerImageUri = null,
                albumArtProvider = libraryViewModel::getAlbumArtUri,
                isCloud = true,
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.Mood -> DetailContainerTarget(key = dest.transitionKey) {
            MoodDetailScreen(
                moodId = dest.id,
                moodTitle = dest.title,
                moodThumbnailUrl = dest.thumbnailUrl,
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection
            )
        }
        is DetailDestination.NewReleases -> DetailContainerTarget(key = dest.transitionKey) {
            NewReleasesDetailScreen(
                onBack = onPopDetail,
                onItemClick = { item ->
                    onOpenDetail(cloudItemToDestination(item, transitionKey = consumePendingContainerTransformKey()))
                },
                onMoodClick = { id, title, thumb ->
                    onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
                }
            )
        }
        is DetailDestination.Rankings -> DetailContainerTarget(key = dest.transitionKey) {
            RankingsDetailScreen(
                onBack = onPopDetail,
                onItemClick = { item ->
                    onOpenDetail(cloudItemToDestination(item, transitionKey = consumePendingContainerTransformKey()))
                },
                onMoodClick = { id, title, thumb ->
                    onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
                }
            )
        }
        is DetailDestination.MoodsGenres -> DetailContainerTarget(key = dest.transitionKey) {
            MoodsGenresDetailScreen(
                onBack = onPopDetail,
                onItemClick = { item ->
                    onOpenDetail(cloudItemToDestination(item, transitionKey = consumePendingContainerTransformKey()))
                },
                onMoodClick = { id, title, thumb ->
                    onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
                }
            )
        }
        is DetailDestination.Podcasts -> DetailContainerTarget(key = dest.transitionKey) {
            PodcastsDetailScreen(
                onBack = onPopDetail,
                onItemClick = { item ->
                    onOpenDetail(cloudItemToDestination(item, transitionKey = consumePendingContainerTransformKey()))
                },
                onMoodClick = { id, title, thumb ->
                    onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
                }
            )
        }
        is DetailDestination.SearchCollection -> DetailContainerTarget(key = dest.transitionKey) {
            SearchCollectionDetailScreen(
                collectionId = dest.id,
                fallbackTitle = dest.title,
                fallbackSubtitle = dest.subtitle,
                fallbackCoverUrl = dest.thumbnailUrl,
                fallbackAccentArgb = dest.accentArgb,
                isLocalFallback = dest.isLocal,
                searchViewModel = hiltViewModel(),
                onAlbumClick = {
                    onOpenDetail(DetailDestination.Album(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onArtistClick = {
                    onOpenDetail(DetailDestination.Artist(it, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudAlbumClick = { id, t, a, thumb ->
                    onOpenDetail(DetailDestination.CloudAlbum(id, t, a, thumb, transitionKey = consumePendingContainerTransformKey()))
                },
                onCloudArtistClick = { id, n, thumb, url ->
                    onOpenDetail(DetailDestination.CloudArtist(id, n, thumb, url, transitionKey = consumePendingContainerTransformKey()))
                },
                onBack = onPopDetail,
                onViewQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection,
            )
        }
        // AccountCenterScreen dibuja los suyos.
        is DetailDestination.Account -> Unit
        // HomeDetailMochiHost lo dibuja con la página de su artista.
        is DetailDestination.ArtistCatalog -> Unit
    }
}

@Composable
private fun HomeDetailPage(
    navigator: HomeDetailNavigator,
    avatar: HomeBarAvatar,
    libraryViewModel: LibraryViewModel,
    homeScreenViewModel: HomeScreenViewModel,
    homeListState: LazyListState,
    onOpenDetail: (DetailDestination) -> Unit,
    onShowQueue: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onSearchClick: (SearchMode) -> Unit
) {
    val hostActive = LocalDetailHeaderHostActive.current
    val overlayActive = LocalBackStackCoordinator.current.isOverlayActive

    val onAlbumClick = remember(onOpenDetail) {
        { id: Long -> onOpenDetail(DetailDestination.Album(id, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onArtistClick = remember(onOpenDetail) {
        { id: Long -> onOpenDetail(DetailDestination.Artist(id, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onCloudAlbumClick = remember(onOpenDetail) {
        { id: String, title: String, artist: String, thumb: String ->
            onOpenDetail(DetailDestination.CloudAlbum(id, title, artist, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onCloudArtistClick = remember(onOpenDetail) {
        { id: String, name: String, thumb: String, url: String ->
            onOpenDetail(DetailDestination.CloudArtist(id, name, thumb, url, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onCloudPlaylistClick = remember(onOpenDetail) {
        { id: String, title: String, uploader: String, thumb: String ->
            onOpenDetail(DetailDestination.CloudPlaylist(id, title, uploader, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onMoodClick = remember(onOpenDetail) {
        { id: String, title: String, thumb: String ->
            onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onPlaylistClick = remember(onOpenDetail) {
        { id: String ->
            val key = consumePendingContainerTransformKey()
            if (id == "cloud_home") onOpenDetail(DetailDestination.CloudHome(transitionKey = key))
            else onOpenDetail(DetailDestination.Playlist(id, transitionKey = key))
        }
    }
    val onNewReleasesClick = remember(onOpenDetail) {
        { onOpenDetail(DetailDestination.NewReleases(transitionKey = consumePendingContainerTransformKey())) }
    }
    val onRankingsClick = remember(onOpenDetail) {
        { onOpenDetail(DetailDestination.Rankings(transitionKey = consumePendingContainerTransformKey())) }
    }
    val onMoodsGenresClick = remember(onOpenDetail) {
        { onOpenDetail(DetailDestination.MoodsGenres(transitionKey = consumePendingContainerTransformKey())) }
    }
    val onPodcastsClick = remember(onOpenDetail) {
        { onOpenDetail(DetailDestination.Podcasts(transitionKey = consumePendingContainerTransformKey())) }
    }

    HomeDetailMochiHost(
        navigator = navigator,
        avatar = avatar,
        backEnabled = navigator.isNotEmpty() && hostActive && !overlayActive,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        root = {
            HomePage(
                listState = homeListState,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onCloudAlbumClick = onCloudAlbumClick,
                onCloudArtistClick = onCloudArtistClick,
                onCloudPlaylistClick = onCloudPlaylistClick,
                onMoodClick = onMoodClick,
                onPlaylistClick = onPlaylistClick,
                onNewReleasesClick = onNewReleasesClick,
                onRankingsClick = onRankingsClick,
                onMoodsGenresClick = onMoodsGenresClick,
                onPodcastsClick = onPodcastsClick,
                onViewQueue = onShowQueue,
                onSearchClick = onSearchClick
            )
        },
        detail = { dest ->
            DetailDestinationContent(
                dest = dest,
                libraryViewModel = libraryViewModel,
                homeScreenViewModel = homeScreenViewModel,
                onOpenDetail = onOpenDetail,
                onPopDetail = navigator::pop,
                onShowQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection,
            )
        },
    )
}

@Composable
private fun SearchDetailPage(
    navigator: HomeDetailNavigator,
    avatar: HomeBarAvatar,
    libraryViewModel: LibraryViewModel,
    searchViewModel: SearchViewModel,
    homeScreenViewModel: HomeScreenViewModel,
    onOpenDetail: (DetailDestination) -> Unit,
    onShowQueue: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onBackToBiblioteca: () -> Unit
) {
    val hostActive = LocalDetailHeaderHostActive.current
    val overlayActive = LocalBackStackCoordinator.current.isOverlayActive

    val onAlbumClick = remember(onOpenDetail) {
        { id: Long -> onOpenDetail(DetailDestination.Album(id, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onArtistClick = remember(onOpenDetail) {
        { id: Long -> onOpenDetail(DetailDestination.Artist(id, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onCloudAlbumClick = remember(onOpenDetail) {
        { id: String, title: String, artist: String, thumb: String ->
            onOpenDetail(DetailDestination.CloudAlbum(id, title, artist, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onCloudArtistClick = remember(onOpenDetail) {
        { id: String, name: String, thumb: String, url: String ->
            onOpenDetail(DetailDestination.CloudArtist(id, name, thumb, url, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onCloudPlaylistClick = remember(onOpenDetail) {
        { id: String, title: String, uploader: String, thumb: String ->
            onOpenDetail(DetailDestination.CloudPlaylist(id, title, uploader, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onPlaylistClick = remember(onOpenDetail) {
        { id: String -> onOpenDetail(DetailDestination.Playlist(id, transitionKey = consumePendingContainerTransformKey())) }
    }
    val onCollectionClick = remember(onOpenDetail) {
        { card: SearchCollectionCard ->
            val primaryCover = card.coverUrls.firstOrNull()
                ?: card.localCoverUris.firstOrNull()?.toString()
                ?: ""
            onOpenDetail(
                DetailDestination.SearchCollection(
                    id = card.id,
                    title = card.title,
                    subtitle = card.subtitle,
                    thumbnailUrl = primaryCover,
                    accentArgb = card.accentArgb,
                    isLocal = card.isLocal,
                    transitionKey = consumePendingContainerTransformKey(),
                )
            )
        }
    }
    val onMoodClick = remember(onOpenDetail) {
        { id: String, title: String, thumb: String ->
            onOpenDetail(DetailDestination.Mood(id, title, thumb, transitionKey = consumePendingContainerTransformKey()))
        }
    }
    val onMoodsGenresClick = remember(onOpenDetail) {
        { onOpenDetail(DetailDestination.MoodsGenres(transitionKey = consumePendingContainerTransformKey())) }
    }

    HomeDetailMochiHost(
        navigator = navigator,
        avatar = avatar,
        backEnabled = navigator.isNotEmpty() && hostActive && !overlayActive,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        root = {
            SearchPage(
                viewModel = searchViewModel,
                onSongClick = onPlaySong,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onCloudAlbumClick = onCloudAlbumClick,
                onCloudArtistClick = onCloudArtistClick,
                onCloudPlaylistClick = onCloudPlaylistClick,
                onPlaylistClick = onPlaylistClick,
                onCollectionClick = onCollectionClick,
                onMoodClick = onMoodClick,
                onMoodsGenresClick = onMoodsGenresClick,
                onBackToBiblioteca = onBackToBiblioteca,
                onViewQueue = onShowQueue,
                // Sigue compuesta bajo los detalles: su "atrás" borraría la búsqueda en vez de cerrarlos.
                isHostPageVisible = hostActive && navigator.isEmpty(),
            )
        },
        detail = { dest ->
            DetailDestinationContent(
                dest = dest,
                libraryViewModel = libraryViewModel,
                homeScreenViewModel = homeScreenViewModel,
                onOpenDetail = onOpenDetail,
                onPopDetail = navigator::pop,
                onShowQueue = onShowQueue,
                onPlaySong = onPlaySong,
                onPlayCollection = onPlayCollection,
            )
        },
    )
}
