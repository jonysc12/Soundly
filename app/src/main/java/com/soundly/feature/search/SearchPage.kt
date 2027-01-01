package com.soundly.feature.search

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.soundly.ai.NaturalLanguageQueryDetector
import com.soundly.ai.SoundlyCoreAiViewModel
import com.soundly.ai.chat.ChatOrigin
import com.soundly.ui.componentes.ai.SoundlyChatSheet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.soundly.R
import com.soundly.cloud.Album as CloudAlbum
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.Playlist as CloudPlaylist
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.matchingSearchHistory
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenu
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.HeaderMode
import com.soundly.ui.componentes.ScrollFadeContainer
import com.soundly.ui.componentes.SoundlyUserHeader
import com.soundly.ui.componentes.edit.SongEditSheet
import com.soundly.ui.componentes.listas.*
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.SoundlyGlassScrollEffect
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow

private val SuggestionItemShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchPage(
    viewModel: SearchViewModel = hiltViewModel(),
    playbackViewModel: PlaybackViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudPlaylistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onPlaylistClick: (String) -> Unit = {},
    onCollectionClick: (SearchCollectionCard) -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> },
    onMoodsGenresClick: () -> Unit = {},
    onBackToBiblioteca: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    isHostPageVisible: Boolean = true,
) {
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val isSearchSubmitted by viewModel.isSearchSubmitted.collectAsStateWithLifecycle()
    val isSearchSettled by viewModel.isSearchSettled.collectAsStateWithLifecycle()
    val isSongsExpanded by viewModel.isSongsExpanded.collectAsStateWithLifecycle()
    val isLocalSearchAllowed by viewModel.isLocalSearchAllowed.collectAsStateWithLifecycle()
    val isCloudEnabled by viewModel.isCloudEnabled.collectAsStateWithLifecycle()
    val isOfflineCloudExpanded by viewModel.isOfflineCloudExpanded.collectAsStateWithLifecycle()
    val isOfflineCloudDiscoveryExpanded by viewModel.isOfflineCloudDiscoveryExpanded.collectAsStateWithLifecycle()

    val localSearchResults by viewModel.localSearchResults.collectAsStateWithLifecycle()
    val cloudResults by viewModel.cloudResults.collectAsStateWithLifecycle()
    val isCloudLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val onlineCollections by viewModel.onlineCollections.collectAsStateWithLifecycle()
    val localCollections by viewModel.localCollections.collectAsStateWithLifecycle()
    val discoveryMoods by viewModel.discoveryMoods.collectAsStateWithLifecycle()
    val isDiscoveryLoading by viewModel.isDiscoveryLoading.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()

    val cloudDetailState by viewModel.cloudDetailState.collectAsStateWithLifecycle()
    val cloudArtistDetailState by viewModel.cloudArtistDetailState.collectAsStateWithLifecycle()
    val downloadProgressMapState = viewModel.downloadProgress.collectAsStateWithLifecycle()

    LaunchedEffect(isHostPageVisible, appMode, isCloudEnabled, isLocalSearchAllowed, query.isBlank()) {
        if (isHostPageVisible) {
            if (isLocalSearchAllowed) {
                viewModel.ensureLocalLibraryReadyIfNeeded()
            }
            if (appMode == AppMode.ONLINE && isCloudEnabled && query.isBlank()) {
                viewModel.ensureOnlineRecommendationsLoaded()
            }
        }
    }

    val onSongClickStable = remember(viewModel, onSongClick) {
        { s: Song, q: List<Song> ->
            viewModel.rememberCurrentQuery()
            onSongClick(s, q)
        }
    }
    val onAlbumClickStable = remember(viewModel, onAlbumClick) {
        { id: Long ->
            viewModel.rememberCurrentQuery()
            onAlbumClick(id)
        }
    }
    val onArtistClickStable = remember(viewModel, onArtistClick) {
        { id: Long ->
            viewModel.rememberCurrentQuery()
            onArtistClick(id)
        }
    }
    val onPlaylistClickStable = remember(viewModel, onPlaylistClick) {
        { id: String ->
            viewModel.rememberCurrentQuery()
            onPlaylistClick(id)
        }
    }
    val onViewQueueStable = remember(onViewQueue) { { onViewQueue() } }

    var menuSong by remember { mutableStateOf<Pair<Song, Rect?>?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var songToEdit by remember { mutableStateOf<Song?>(null) }
    var showSoundlyAiSheet by remember { mutableStateOf(false) }
    var soundlyAiInitialPrompt by remember { mutableStateOf<String?>(null) }
    var soundlyAiAutoGenerate by remember { mutableStateOf(false) }

    val soundlyAiViewModel: SoundlyCoreAiViewModel = hiltViewModel()
    val soundlyAiSettings by soundlyAiViewModel.aiSettings.collectAsStateWithLifecycle()
    val showSearchAiAssist = soundlyAiSettings.enabled && soundlyAiSettings.showSearchAssist

    val backStackCoordinator = LocalBackStackCoordinator.current
    val backHandlerEnabled by remember(query, isHostPageVisible, backStackCoordinator) {
        derivedStateOf { isHostPageVisible && query.isNotEmpty() && !backStackCoordinator.isOverlayActive }
    }

    androidx.activity.compose.BackHandler(enabled = backHandlerEnabled) {
        viewModel.onQueryChange("")
    }

    val onToggleSongsStable = remember(viewModel) { { viewModel.toggleSongsExpansion() } }
    val onCloudSongClickStable = remember(viewModel, playbackViewModel) {
        { song: CloudSong -> viewModel.playCloudSong(song, playbackViewModel) }
    }
    val onCloudArtistClickStable = remember(onCloudArtistClick) {
        { artist: CloudArtist -> onCloudArtistClick(artist.id, artist.name, artist.thumbnailUrl, "") }
    }
    val onCloudAlbumClickStable = remember(onCloudAlbumClick) {
        { album: CloudAlbum -> onCloudAlbumClick(album.id, album.title, album.artist, album.thumbnailUrl) }
    }
    val onCloudPlaylistClickStable = remember(onCloudPlaylistClick) {
        { playlist: CloudPlaylist -> onCloudPlaylistClick(playlist.id, playlist.title, playlist.uploader, playlist.thumbnailUrl) }
    }
    val focusManager = LocalFocusManager.current
    val onSuggestionClickStable = remember(viewModel, focusManager) {
        { suggestion: String ->
            // El teclado taparía los resultados recién pedidos.
            focusManager.clearFocus()
            viewModel.onSuggestionClick(suggestion)
        }
    }
    val onSongLongClickStable = remember { { song: Song, origin: Rect? -> menuSong = song to origin } }
    val downloadProgressProvider = remember(downloadProgressMapState) { { downloadProgressMapState.value } }
    val onToggleOfflineCloudSearch = remember(viewModel, isOfflineCloudExpanded) {
        {
            if (isOfflineCloudExpanded) viewModel.collapseOfflineCloudSearch()
            else viewModel.expandOfflineCloudSearch()
        }
    }
    val onToggleOfflineCloudDiscovery = remember(viewModel, isOfflineCloudDiscoveryExpanded) {
        {
            if (isOfflineCloudDiscoveryExpanded) viewModel.collapseOfflineCloudDiscovery()
            else viewModel.expandOfflineCloudDiscovery()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        SoundlyUserHeader(
            mode = HeaderMode.SEARCH,
            useStatusBarsPadding = true,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
        ) {
            SearchContent(
                searchResult = searchResult,
                localSearchResults = localSearchResults,
                localSongsFlow = viewModel.localSongsPaging,
                localAlbumsFlow = viewModel.localAlbumsPaging,
                localArtistsFlow = viewModel.localArtistsPaging,
                isSearchSubmitted = isSearchSubmitted,
                isSearchSettled = isSearchSettled,
                appMode = appMode,
                isSongsExpanded = isSongsExpanded,
                isLocalSearchAllowed = isLocalSearchAllowed,
                isCloudEnabled = isCloudEnabled,
                isOfflineCloudExpanded = isOfflineCloudExpanded,
                isOfflineCloudDiscoveryExpanded = isOfflineCloudDiscoveryExpanded,
                cloudResults = cloudResults,
                isCloudLoading = isCloudLoading,
                suggestions = suggestions,
                searchHistory = searchHistory,
                onHistoryRemove = viewModel::removeFromHistory,
                onHistoryClear = viewModel::clearHistory,
                onlineCollections = onlineCollections,
                localCollections = localCollections,
                discoveryMoods = discoveryMoods,
                isDiscoveryLoading = isDiscoveryLoading,
                downloadProgressMapProvider = downloadProgressProvider,
                onToggleSongs = onToggleSongsStable,
                onToggleOfflineCloudSearch = onToggleOfflineCloudSearch,
                onToggleOfflineCloudDiscovery = onToggleOfflineCloudDiscovery,
                onSongClick = onSongClickStable,
                onAlbumClick = onAlbumClickStable,
                onArtistClick = onArtistClickStable,
                onPlaylistClick = onPlaylistClickStable,
                onCollectionClick = onCollectionClick,
                onMoodClick = onMoodClick,
                onMoodsGenresClick = onMoodsGenresClick,
                onCloudSongClick = onCloudSongClickStable,
                onCloudArtistClick = onCloudArtistClickStable,
                onCloudAlbumClick = onCloudAlbumClickStable,
                onCloudPlaylistClick = onCloudPlaylistClickStable,
                onSuggestionClick = onSuggestionClickStable,
                libraryViewModel = libraryViewModel,
                query = query,
                onSongLongClick = onSongLongClickStable,
                showSoundlyAiAssist = showSearchAiAssist,
                onOpenSoundlyAi = { prompt, autoGen ->
                    focusManager.clearFocus()
                    soundlyAiInitialPrompt = prompt
                    soundlyAiAutoGenerate = autoGen
                    showSoundlyAiSheet = true
                },
            )
        }
    }

    if (cloudDetailState != null || cloudArtistDetailState != null) {
        CloudDetailSheet(
            state = cloudDetailState,
            artistState = cloudArtistDetailState,
            downloadProgressMapProvider = downloadProgressProvider,
            onDismiss = {
                viewModel.dismissCloudDetail()
                viewModel.dismissCloudArtistDetail()
            },
            onSongClick = onCloudSongClickStable,
            onDownloadAll = { /* Implementar si es necesario */ },
            onAlbumClick = { viewModel.loadCloudDetail(it.id, it.title, it.artist, it.thumbnailUrl, ResultType.ALBUM) },
            onPlaylistClick = { viewModel.loadCloudDetail(it.id, it.title, it.uploader, it.thumbnailUrl, ResultType.PLAYLIST) },
        )
    }

    menuSong?.let { (song, origin) ->
        SearchSongOverflowMenuHost(
            song = song,
            origin = origin,
            playbackViewModel = playbackViewModel,
            libraryViewModel = libraryViewModel,
            onDismissRequest = { menuSong = null },
            onOpenAlbum = onAlbumClickStable,
            onOpenArtist = onArtistClickStable,
            onViewQueue = onViewQueueStable,
            onEditClick = {
                songToEdit = song
                showEditSheet = true
            },
        )
    }

    if (showEditSheet && songToEdit != null) {
        SongEditSheet(
            song = songToEdit!!,
            onDismissRequest = {
                showEditSheet = false
                songToEdit = null
            },
        )
    }

    if (showSoundlyAiSheet) {
        SoundlyChatSheet(
            origin = ChatOrigin.SEARCH,
            viewModel = soundlyAiViewModel,
            initialMessage = soundlyAiInitialPrompt,
            sendInitialMessage = soundlyAiAutoGenerate,
            onDismiss = {
                showSoundlyAiSheet = false
                soundlyAiInitialPrompt = null
                soundlyAiAutoGenerate = false
            },
            onOpenPlaylist = onPlaylistClickStable,
        )
    }
}

@Composable
private fun SearchSongOverflowMenuHost(
    song: Song,
    origin: Rect?,
    playbackViewModel: PlaybackViewModel,
    libraryViewModel: LibraryViewModel,
    onDismissRequest: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onViewQueue: () -> Unit,
    onEditClick: () -> Unit,
) {
    val userPlaylists by libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembership by libraryViewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    val favoriteSongIds by libraryViewModel.favoriteSongIds.collectAsStateWithLifecycle()

    SongOverflowMenu(
        song = song,
        source = SongMenuSource.Library,
        userPlaylists = userPlaylists,
        playlistIdsContainingSong = playlistMembership[song.id] ?: emptySet(),
        isFavorite = song.id in favoriteSongIds,
        showMenu = true,
        origin = origin,
        onDismissRequest = onDismissRequest,
        onPlayNext = { playbackViewModel.playNext(song) },
        onAddToQueue = { playbackViewModel.addToQueue(song) },
        onOpenAlbum = onOpenAlbum,
        onOpenArtist = onOpenArtist,
        onAddToPlaylist = { libraryViewModel.addSongToPlaylist(it, song.id) },
        onToggleFavorite = { libraryViewModel.toggleSongFavorite(song.id) },
        onDeleteSong = { libraryViewModel.hideSong(song.id) },
        onViewQueue = onViewQueue,
        onEditClick = onEditClick,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchContent(
    searchResult: SearchResult,
    localSearchResults: LocalSearchResults,
    isSearchSubmitted: Boolean,
    isSearchSettled: Boolean = true,
    isSongsExpanded: Boolean,
    isLocalSearchAllowed: Boolean,
    isCloudEnabled: Boolean,
    isOfflineCloudExpanded: Boolean,
    isOfflineCloudDiscoveryExpanded: Boolean,
    cloudResults: CloudSearchResults,
    isCloudLoading: Boolean,
    suggestions: List<String>,
    searchHistory: ImmutableList<String> = persistentListOf(),
    onHistoryRemove: (String) -> Unit = {},
    onHistoryClear: () -> Unit = {},
    onlineCollections: List<SearchCollectionCard>,
    localCollections: List<SearchCollectionCard>,
    discoveryMoods: List<CloudHomeItem>,
    isDiscoveryLoading: Boolean,
    downloadProgressMapProvider: () -> Map<String, Int>,
    onToggleSongs: () -> Unit,
    onToggleOfflineCloudSearch: () -> Unit = {},
    onToggleOfflineCloudDiscovery: () -> Unit = {},
    localSongsFlow: Flow<PagingData<Song>>? = null,
    localAlbumsFlow: Flow<PagingData<Album>>? = null,
    localArtistsFlow: Flow<PagingData<Artist>>? = null,
    appMode: AppMode = AppMode.ONLINE,
    onSongClick: (Song, List<Song>) -> Unit = { _, _ -> },
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onPlaylistClick: (String) -> Unit = {},
    onCollectionClick: (SearchCollectionCard) -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> },
    onMoodsGenresClick: () -> Unit = {},
    onCloudSongClick: (CloudSong) -> Unit = {},
    onCloudArtistClick: (CloudArtist) -> Unit = {},
    onCloudAlbumClick: (CloudAlbum) -> Unit = {},
    onCloudPlaylistClick: (CloudPlaylist) -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    libraryViewModel: LibraryViewModel? = null,
    query: String = "",
    onSongLongClick: (Song, Rect?) -> Unit = { _, _ -> },
    showSoundlyAiAssist: Boolean = false,
    onOpenSoundlyAi: (prompt: String?, autoGenerate: Boolean) -> Unit = { _, _ -> },
) {
    val scrollState = rememberLazyListState()
    SoundlyGlassScrollEffect(scrollState)
    val navStackHeight = com.soundly.ui.componentes.LocalNavStackHeight.current
    val trimmedQuery = query.trim()

    val songsPagingItems = if (isLocalSearchAllowed) localSongsFlow?.collectAsLazyPagingItems() else null
    val albumsPagingItems = if (isLocalSearchAllowed) localAlbumsFlow?.collectAsLazyPagingItems() else null
    val artistsPagingItems = if (isLocalSearchAllowed) localArtistsFlow?.collectAsLazyPagingItems() else null

    var isCloudArtistsExpanded by remember(cloudResults) { mutableStateOf(false) }
    var isCloudSongsExpanded by remember(cloudResults) { mutableStateOf(false) }

    val isOnlinePrimary = appMode == AppMode.ONLINE
    val isCloudPrimary = isOnlinePrimary && isCloudEnabled

    val showLocalBridgeCard = shouldShowContextualBridgeCard(
        trimmedQuery = trimmedQuery,
        isCloudPrimary = isCloudPrimary,
        isSearchSubmitted = isSearchSubmitted,
        isCloudLoading = isCloudLoading,
        isSearchSettled = isSearchSettled,
        hasTargetContent = isLocalSearchAllowed && !localSearchResults.isEmpty,
    )
    val showOfflineCloudBridgeCard = shouldShowContextualBridgeCard(
        trimmedQuery = trimmedQuery,
        isCloudPrimary = false,
        isSearchSubmitted = isSearchSubmitted,
        isCloudLoading = isCloudLoading,
        isSearchSettled = isSearchSettled,
        hasTargetContent = isCloudEnabled,
    )

    val suggestionsReveal = rememberSearchRevealTracker("sugg_$trimmedQuery")
    // Con el teclado abierto el usuario va a buscar: el historial pasa a lista completa.
    val isTyping = WindowInsets.isImeVisible
    val historyMatches = remember(searchHistory, trimmedQuery) {
        matchingSearchHistory(searchHistory, trimmedQuery, limit = 3)
    }
    val cloudReveal = rememberSearchRevealTracker(
        "cloud_${trimmedQuery}_${isSearchSubmitted}_${isOfflineCloudExpanded}_${cloudResults.songs.firstOrNull()?.id}_${cloudResults.artists.firstOrNull()?.id}"
    )
    val localReveal = rememberSearchRevealTracker("local_${trimmedQuery}_$isCloudPrimary")

    ScrollFadeContainer(listState = scrollState) {
        LazyColumn(
            state = scrollState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = navStackHeight + 16.dp,
                top = 12.dp,
                start = 20.dp,
                end = 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (trimmedQuery.isBlank()) {
                if (showSoundlyAiAssist) {
                    item(key = "search_soundly_ai_empty_cta", contentType = "search_soundly_ai_cta") {
                        SearchSoundlyAiEmptyBanner(onClick = { onOpenSoundlyAi(null, false) })
                    }
                }
                searchHistorySection(
                    history = searchHistory,
                    expanded = isTyping,
                    onQueryClick = onSuggestionClick,
                    onRemove = onHistoryRemove,
                    onClear = onHistoryClear,
                )
                idleDiscoverySections(
                    isOnlinePrimary = isOnlinePrimary,
                    isLocalSearchAllowed = isLocalSearchAllowed,
                    isCloudEnabled = isCloudEnabled,
                    isOfflineCloudDiscoveryExpanded = isOfflineCloudDiscoveryExpanded,
                    onlineCollections = onlineCollections,
                    localCollections = localCollections,
                    discoveryMoods = discoveryMoods,
                    isDiscoveryLoading = isDiscoveryLoading,
                    onCollectionClick = onCollectionClick,
                    onMoodClick = onMoodClick,
                    onMoodsGenresClick = onMoodsGenresClick,
                    onToggleOfflineCloudDiscovery = onToggleOfflineCloudDiscovery,
                )
            } else {
                if (showSoundlyAiAssist && NaturalLanguageQueryDetector.isNaturalMusicPrompt(trimmedQuery)) {
                    item(key = "search_soundly_ai_prompt_card", contentType = "search_soundly_ai_prompt_card") {
                        SearchSoundlyAiPromptCard(
                            query = trimmedQuery,
                            onClick = { onOpenSoundlyAi(trimmedQuery, true) },
                        )
                    }
                }
                if (isCloudPrimary) {
                    if (!isSearchSubmitted) {
                        historyMatchesSection(historyMatches, onSuggestionClick)
                        verticalSuggestionsSection(
                            suggestions = suggestions.filterNot { suggestion ->
                                historyMatches.any { it.equals(suggestion, ignoreCase = true) }
                            },
                            revealTracker = suggestionsReveal,
                            onSuggestionClick = onSuggestionClick,
                        )
                    } else {
                        if (showLocalBridgeCard) {
                            item(key = "online_local_top_card", contentType = "local_top_card") {
                                SearchStaggeredReveal(
                                    index = 0,
                                    itemKey = "online_local_card_$trimmedQuery",
                                    tracker = cloudReveal,
                                    modifier = soundlyAnimateItem(),
                                ) {
                                    LocalMatchesTopCard(
                                        localResults = localSearchResults,
                                        libraryViewModel = libraryViewModel,
                                        onSongClick = onSongClick,
                                        onSongLongClick = onSongLongClick,
                                        onAlbumClick = onAlbumClick,
                                        onArtistClick = onArtistClick,
                                        onPlaylistClick = onPlaylistClick,
                                    )
                                }
                            }
                        }
                        cloudSection(
                            results = cloudResults,
                            isLoading = isCloudLoading,
                            isArtistsExpanded = isCloudArtistsExpanded,
                            isSongsExpanded = isCloudSongsExpanded,
                            revealTracker = cloudReveal,
                            onToggleArtists = { isCloudArtistsExpanded = !isCloudArtistsExpanded },
                            onToggleSongs = { isCloudSongsExpanded = !isCloudSongsExpanded },
                            downloadProgressProvider = downloadProgressMapProvider,
                            onSongClick = onCloudSongClick,
                            onArtistClick = onCloudArtistClick,
                            onAlbumClick = onCloudAlbumClick,
                            onPlaylistClick = onCloudPlaylistClick,
                            showEmptyMessage = localSearchResults.isEmpty,
                        )
                    }
                } else {
                    // Modo Offline (con acceso opcional a resultados Cloud solo cuando el usuario termine de buscar)
                    if (showOfflineCloudBridgeCard) {
                        item(key = "offline_cloud_bridge_card", contentType = "cloud_bridge_card") {
                            val bridgeCovers = remember(cloudResults) {
                                (cloudResults.songs.map { it.thumbnailUrl } + cloudResults.albums.map { it.thumbnailUrl })
                                    .filter { it.isNotBlank() }
                                    .distinct()
                                    .take(2)
                            }
                            SearchStaggeredReveal(
                                index = 0,
                                itemKey = "offline_cloud_card_$trimmedQuery",
                                tracker = localReveal,
                                modifier = soundlyAnimateItem(),
                            ) {
                                OfflineCloudBridgeCard(
                                    title = stringResource(
                                        if (isOfflineCloudExpanded) R.string.search_cloud_results_hide
                                        else R.string.search_cloud_results_title
                                    ),
                                    subtitle = stringResource(
                                        if (isOfflineCloudExpanded) R.string.search_cloud_results_hide_desc
                                        else R.string.search_cloud_results_desc,
                                        trimmedQuery,
                                    ),
                                    isExpanded = isOfflineCloudExpanded,
                                    isLoading = isCloudLoading && isOfflineCloudExpanded,
                                    previewCoverUrls = bridgeCovers,
                                    onToggleClick = onToggleOfflineCloudSearch,
                                )
                            }
                        }
                    }
                    if (isCloudEnabled && isOfflineCloudExpanded) {
                        cloudSection(
                            results = cloudResults,
                            isLoading = isCloudLoading,
                            isArtistsExpanded = isCloudArtistsExpanded,
                            isSongsExpanded = isCloudSongsExpanded,
                            revealTracker = cloudReveal,
                            onToggleArtists = { isCloudArtistsExpanded = !isCloudArtistsExpanded },
                            onToggleSongs = { isCloudSongsExpanded = !isCloudSongsExpanded },
                            downloadProgressProvider = downloadProgressMapProvider,
                            onSongClick = onCloudSongClick,
                        onArtistClick = onCloudArtistClick,
                        onAlbumClick = onCloudAlbumClick,
                        onPlaylistClick = onCloudPlaylistClick,
                        showEmptyMessage = true,
                    )
                }

                val hasPagedSongs = (songsPagingItems?.itemCount ?: 0) > 0
                val hasPagedAlbums = (albumsPagingItems?.itemCount ?: 0) > 0
                val hasPagedArtists = (artistsPagingItems?.itemCount ?: 0) > 0
                val localPlaylists = (searchResult as? SearchResult.Success)?.playlists
                    ?.ifEmpty { localSearchResults.playlists }
                    ?: localSearchResults.playlists
                val hasLocalHits = hasPagedSongs || hasPagedAlbums || hasPagedArtists || localPlaylists.isNotEmpty()

                if (!hasLocalHits && !isOfflineCloudExpanded && isSearchSettled) {
                    item(key = "local_no_results", contentType = "no_results") {
                        SearchStaggeredReveal(
                            index = 0,
                            itemKey = "no_results_$trimmedQuery",
                            tracker = localReveal,
                            modifier = soundlyAnimateItem(),
                        ) {
                            NoResultsState(query = trimmedQuery)
                        }
                    }
                } else if (hasLocalHits) {
                    val priority = (searchResult as? SearchResult.Success)?.priority ?: SearchPriority.SONG
                    val sections = when (priority) {
                        SearchPriority.ARTIST -> listOf("artists", "songs", "albums", "playlists")
                        SearchPriority.ALBUM -> listOf("albums", "artists", "playlists", "songs")
                        SearchPriority.SONG -> listOf("songs", "albums", "playlists", "artists")
                        SearchPriority.PLAYLIST -> listOf("playlists", "albums", "artists", "songs")
                    }
                        sections.forEach { section ->
                            when (section) {
                                "artists" -> artistsSection(artistsPagingItems, localReveal, onArtistClick, libraryViewModel)
                                "songs" -> songsSection(songsPagingItems, isSongsExpanded, localReveal, onToggleSongs, onSongClick, onSongLongClick)
                                "albums" -> albumsSection(albumsPagingItems, localReveal, onAlbumClick, libraryViewModel)
                                "playlists" -> playlistsSection(localPlaylists, localReveal, onPlaylistClick)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSoundlyAiEmptyBanner(onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = stringResource(R.string.soundly_ai_search_empty_cta),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SearchSoundlyAiPromptCard(
    query: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape = RoundedCornerShape(20.dp),
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.soundly_ai_search_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.soundly_ai_search_card_desc, query),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun LazyListScope.idleDiscoverySections(
    isOnlinePrimary: Boolean,
    isLocalSearchAllowed: Boolean,
    isCloudEnabled: Boolean,
    isOfflineCloudDiscoveryExpanded: Boolean,
    onlineCollections: List<SearchCollectionCard>,
    localCollections: List<SearchCollectionCard>,
    discoveryMoods: List<CloudHomeItem>,
    isDiscoveryLoading: Boolean,
    onCollectionClick: (SearchCollectionCard) -> Unit,
    onMoodClick: (String, String, String) -> Unit,
    onMoodsGenresClick: () -> Unit,
    onToggleOfflineCloudDiscovery: () -> Unit,
) {
    if (isOnlinePrimary) {
        item(key = "online_discovery_header", contentType = "section_header") {
            Box(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_discovery_for_you))
            }
        }
        if (onlineCollections.isEmpty() && isDiscoveryLoading) {
            item(key = "online_discovery_loading", contentType = "loading") {
                Box(soundlyAnimateItem().fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }
        } else if (onlineCollections.isNotEmpty()) {
            item(key = "online_discovery_grid", contentType = "discovery_grid") {
                Box(modifier = soundlyAnimateItem()) {
                    SearchCollectionGrid(
                        collections = onlineCollections,
                        sectionPrefix = "search_online_col",
                        onCollectionClick = onCollectionClick,
                    )
                }
            }
        }

        if (discoveryMoods.isNotEmpty()) {
            item(key = "online_discovery_moods", contentType = "mood_grid") {
                Column(modifier = soundlyAnimateItem()) {
                    Spacer(Modifier.height(4.dp))
                    SearchMoodCategoryGrid(
                        moods = discoveryMoods,
                        onMoodClick = onMoodClick,
                        onSeeAllClick = onMoodsGenresClick,
                    )
                }
            }
        }

        if (isLocalSearchAllowed && localCollections.isNotEmpty()) {
            item(key = "online_local_discovery_header", contentType = "section_header") {
                Column(modifier = soundlyAnimateItem()) {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(stringResource(R.string.search_discovery_local))
                }
            }
            item(key = "online_local_discovery_grid", contentType = "discovery_grid") {
                Box(modifier = soundlyAnimateItem()) {
                    SearchCollectionGrid(
                        collections = localCollections,
                        sectionPrefix = "search_online_local_col",
                        onCollectionClick = onCollectionClick,
                    )
                }
            }
        }
        return
    }

    // Modo Offline: tarjetas locales + opción de recomendaciones Cloud solo si el ajuste está activado
    if (localCollections.isNotEmpty()) {
        item(key = "offline_discovery_header", contentType = "section_header") {
            Box(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_discovery_local))
            }
        }
        item(key = "offline_discovery_grid", contentType = "discovery_grid") {
            Box(modifier = soundlyAnimateItem()) {
                SearchCollectionGrid(
                    collections = localCollections,
                    sectionPrefix = "search_offline_col",
                    onCollectionClick = onCollectionClick,
                )
            }
        }
    } else if (!isCloudEnabled) {
        item(key = "offline_empty_state", contentType = "empty_state") {
            Box(modifier = soundlyAnimateItem()) {
                EmptySearchState()
            }
        }
    }

    if (isCloudEnabled) {
        item(key = "offline_cloud_discovery_card", contentType = "cloud_bridge_card") {
            val discoveryCovers = remember(onlineCollections) {
                onlineCollections.flatMap { it.coverUrls }.filter { it.isNotBlank() }.distinct().take(2)
            }
            Column(modifier = soundlyAnimateItem()) {
                Spacer(Modifier.height(4.dp))
                OfflineCloudBridgeCard(
                    title = stringResource(
                        if (isOfflineCloudDiscoveryExpanded) R.string.search_discovery_cloud_hide
                        else R.string.search_discovery_cloud_title
                    ),
                    subtitle = stringResource(R.string.search_discovery_cloud_desc),
                    isExpanded = isOfflineCloudDiscoveryExpanded,
                    isLoading = isDiscoveryLoading && isOfflineCloudDiscoveryExpanded,
                    previewCoverUrls = discoveryCovers,
                    onToggleClick = onToggleOfflineCloudDiscovery,
                )
            }
        }

        if (isOfflineCloudDiscoveryExpanded) {
            if (onlineCollections.isEmpty() && isDiscoveryLoading) {
                item(key = "offline_cloud_discovery_loading", contentType = "loading") {
                    Box(soundlyAnimateItem().fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                }
            } else {
                if (onlineCollections.isNotEmpty()) {
                    item(key = "offline_cloud_discovery_grid", contentType = "discovery_grid") {
                        Box(modifier = soundlyAnimateItem()) {
                            SearchCollectionGrid(
                                collections = onlineCollections,
                                sectionPrefix = "search_offline_cloud_col",
                                onCollectionClick = onCollectionClick,
                            )
                        }
                    }
                }
                if (discoveryMoods.isNotEmpty()) {
                    item(key = "offline_cloud_discovery_moods", contentType = "mood_grid") {
                        Box(modifier = soundlyAnimateItem()) {
                            SearchMoodCategoryGrid(
                                moods = discoveryMoods,
                                onMoodClick = onMoodClick,
                                onSeeAllClick = onMoodsGenresClick,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.verticalSuggestionsSection(
    suggestions: List<String>,
    revealTracker: SearchRevealTracker,
    onSuggestionClick: (String) -> Unit,
) {
    val limited = suggestions.take(5)
    if (limited.isEmpty()) return

    itemsIndexed(
        items = limited,
        key = { index, s -> "suggestion_${index}_$s" },
        contentType = { _, _ -> "suggestion_row" },
    ) { index, suggestion ->
        SearchStaggeredReveal(
            index = index,
            itemKey = "sugg_${index}_$suggestion",
            tracker = revealTracker,
            modifier = soundlyAnimateItem(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SuggestionItemShape)
                    .clickable { onSuggestionClick(suggestion) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = suggestion,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun LazyListScope.cloudSection(
    results: CloudSearchResults,
    isLoading: Boolean,
    isArtistsExpanded: Boolean,
    isSongsExpanded: Boolean,
    revealTracker: SearchRevealTracker,
    onToggleArtists: () -> Unit,
    onToggleSongs: () -> Unit,
    downloadProgressProvider: () -> Map<String, Int>,
    onSongClick: (CloudSong) -> Unit,
    onArtistClick: (CloudArtist) -> Unit,
    onAlbumClick: (CloudAlbum) -> Unit,
    onPlaylistClick: (CloudPlaylist) -> Unit,
    showEmptyMessage: Boolean = true,
) {
    if (isLoading) {
        item(key = "cloud_loading", contentType = "loading") {
            Box(soundlyAnimateItem().fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), color = MaterialTheme.colorScheme.primary)
            }
        }
        return
    }

    if (results.isEmpty) {
        if (showEmptyMessage) {
            item(key = "cloud_empty", contentType = "empty") {
                Text(
                    text = stringResource(R.string.search_no_results_cloud),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = soundlyAnimateItem().padding(16.dp),
                )
            }
        }
        return
    }

    val artists = results.artists
    val songs = results.songs
    val albums = results.albums
    val playlists = results.playlists

    if (artists.isNotEmpty()) {
        item(key = "cloud_artists_header", contentType = "section_header") {
            Row(
                modifier = soundlyAnimateItem().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeader(stringResource(R.string.search_section_cloud_artists))
                if (artists.size > 2) {
                    TextButton(onClick = onToggleArtists) {
                        Text(
                            text = if (isArtistsExpanded) stringResource(R.string.button_see_less) else stringResource(R.string.button_see_all),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Icon(
                            imageVector = if (isArtistsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        val displayArtists = if (isArtistsExpanded) artists else artists.take(2)
        itemsIndexed(
            items = displayArtists,
            key = { index, artist -> "cloud_artist_${artist.id}_$index" },
            contentType = { _, _ -> "artist_item" },
        ) { index, artist ->
            val localArtist = remember(artist.id, artist.name) { artist.toLocalArtist() }
            val thumbUri = remember(artist.thumbnailUrl) { Uri.parse(artist.thumbnailUrl) }
            val staggerIdx = if (isArtistsExpanded && index >= 2) (index - 2) else index
            SearchStaggeredReveal(
                index = staggerIdx,
                itemKey = "cloud_artist_${artist.id}_$index",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemArtistaList(
                    artist = localArtist,
                    actionItem = artist,
                    caratulaUri = thumbUri,
                    transitionKey = "search_cloud_artists:artist-${artist.id}",
                    onClick = { onArtistClick(artist) },
                )
            }
        }
    }

    if (songs.isNotEmpty()) {
        item(key = "cloud_songs_header", contentType = "section_header") {
            Row(
                modifier = soundlyAnimateItem().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeader(stringResource(R.string.search_section_cloud_songs))
                if (songs.size > 5) {
                    TextButton(onClick = onToggleSongs) {
                        Text(
                            text = if (isSongsExpanded) stringResource(R.string.button_see_less) else stringResource(R.string.button_see_all),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Icon(
                            imageVector = if (isSongsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        val displaySongs = if (isSongsExpanded) songs else songs.take(5)
        itemsIndexed(
            items = displaySongs,
            key = { index, song -> "cloud_song_${song.id}_$index" },
            contentType = { _, _ -> "cloud_song_item" },
        ) { index, item ->
            val cancion = remember(item.id, item.title, item.artist, item.thumbnailUrl) {
                item.toCancionForUI()
            }
            val staggerIdx = if (isSongsExpanded && index >= 5) ((index - 5) % 6) else (artists.size.coerceAtMost(2) + index)
            SearchStaggeredReveal(
                index = staggerIdx,
                itemKey = "cloud_song_${item.id}_$index",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemCancion(
                    cancion = cancion,
                    actionItem = item,
                    onClick = { onSongClick(item) },
                )
            }
        }
    }

    if (albums.isNotEmpty()) {
        item(key = "cloud_albums_section", contentType = "albums_row") {
            Column(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_section_cloud_albums))
                WithContainerSection("search_cloud_albums") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        itemsIndexed(
                            items = albums,
                            key = { index, album -> "cloud_album_${album.id}_$index" },
                            contentType = { _, _ -> "album_card" },
                        ) { index, album ->
                            val localAlbum = remember(album.id, album.title, album.artist, album.thumbnailUrl) {
                                album.toLocalAlbum()
                            }
                            val thumbUri = remember(album.thumbnailUrl) { Uri.parse(album.thumbnailUrl) }
                            SearchStaggeredReveal(
                                index = index.coerceAtMost(5),
                                itemKey = "cloud_album_${album.id}_$index",
                                tracker = revealTracker,
                                modifier = soundlyAnimateItem().width(160.dp),
                            ) {
                                ItemAlbum(
                                    album = localAlbum,
                                    actionItem = album,
                                    caratulaUri = thumbUri,
                                    onClick = { onAlbumClick(album) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (playlists.isNotEmpty()) {
        item(key = "cloud_playlists_section", contentType = "playlists_row") {
            Column(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_section_cloud_playlists))
                WithContainerSection("search_cloud_playlists") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        itemsIndexed(
                            items = playlists,
                            key = { index, playlist -> "cloud_playlist_${playlist.id}_$index" },
                            contentType = { _, _ -> "playlist_card" },
                        ) { index, playlist ->
                            val localPlaylist = remember(playlist.id, playlist.title, playlist.thumbnailUrl) {
                                playlist.toLocalPlaylist()
                            }
                            SearchStaggeredReveal(
                                index = index.coerceAtMost(5),
                                itemKey = "cloud_pl_${playlist.id}_$index",
                                tracker = revealTracker,
                                modifier = soundlyAnimateItem().width(160.dp),
                            ) {
                                ItemPlaylist(
                                    playlist = localPlaylist,
                                    onClick = { onPlaylistClick(playlist) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun CloudArtist.toLocalArtist(): Artist = Artist(
    id = id.hashCode().toLong(),
    name = name,
    songCount = 0,
    albumCount = 0,
)

private fun CloudAlbum.toLocalAlbum(): Album = Album(
    id = id.hashCode().toLong(),
    name = title,
    artist = artist,
    songCount = 0,
    artworkUri = Uri.parse(thumbnailUrl),
)

private fun CloudPlaylist.toLocalPlaylist(): Playlist = Playlist(
    id = id,
    name = title,
    songCount = 0,
    isAutoGenerated = false,
    artworkUri = Uri.parse(thumbnailUrl),
    updatedAt = 0L,
)

private fun LazyListScope.songsSection(
    songs: LazyPagingItems<Song>?,
    isExpanded: Boolean,
    revealTracker: SearchRevealTracker,
    onToggleSongs: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongLongClick: (Song, Rect?) -> Unit,
) {
    if (songs != null && songs.itemCount > 0) {
        item(key = "local_songs_header", contentType = "section_header") {
            Row(
                modifier = soundlyAnimateItem().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionHeader(stringResource(R.string.search_section_songs))
                if (songs.itemCount > 5) {
                    TextButton(onClick = onToggleSongs) {
                        Text(
                            text = if (isExpanded) stringResource(R.string.button_see_less) else stringResource(R.string.button_see_all),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        val count = if (isExpanded) songs.itemCount else songs.itemCount.coerceAtMost(5)

        items(
            count = count,
            key = songs.itemKey { "song_${it.id}" },
            contentType = songs.itemContentType { "song_item" },
        ) { index ->
            val song = songs[index] ?: return@items
            val cancion = remember(song.id, song.title, song.artist, song.artworkUri) {
                song.toCancion()
            }
            val staggerIdx = if (isExpanded && index >= 5) ((index - 5) % 6) else index
            SearchStaggeredReveal(
                index = staggerIdx,
                itemKey = "loc_song_${song.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemCancion(
                    cancion = cancion,
                    onClick = {
                        val queue = songs.itemSnapshotList.items
                        onSongClick(song, if (queue.isNotEmpty()) queue else listOf(song))
                    },
                    onMenuAt = { origin -> onSongLongClick(song, origin) },
                )
            }
        }
    }
}

private fun LazyListScope.albumsSection(
    albums: LazyPagingItems<Album>?,
    revealTracker: SearchRevealTracker,
    onAlbumClick: (Long) -> Unit,
    libraryViewModel: LibraryViewModel?,
) {
    if (albums != null && albums.itemCount > 0) {
        item(key = "local_albums_header", contentType = "section_header") {
            Box(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_section_albums))
            }
        }
        item(key = "local_albums_row", contentType = "albums_row") {
            WithContainerSection("search_local_albums") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(
                        count = albums.itemCount,
                        key = albums.itemKey { "album_${it.id}" },
                        contentType = albums.itemContentType { "album_item" },
                    ) { index ->
                        val album = albums[index] ?: return@items
                        val artworkUri = album.artworkUri ?: libraryViewModel?.getAlbumArtUri(album.id) ?: Uri.EMPTY
                        SearchStaggeredReveal(
                            index = index.coerceAtMost(5),
                            itemKey = "loc_album_${album.id}",
                            tracker = revealTracker,
                            modifier = soundlyAnimateItem(),
                        ) {
                            ItemAlbum(
                                album = album,
                                caratulaUri = artworkUri,
                                onClick = { onAlbumClick(album.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.artistsSection(
    artists: LazyPagingItems<Artist>?,
    revealTracker: SearchRevealTracker,
    onArtistClick: (Long) -> Unit,
    libraryViewModel: LibraryViewModel?,
) {
    if (artists != null && artists.itemCount > 0) {
        item(key = "local_artists_header", contentType = "section_header") {
            Box(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_section_artists))
            }
        }
        items(
            count = artists.itemCount,
            key = artists.itemKey { "artist_${it.id}" },
            contentType = artists.itemContentType { "artist_item" },
        ) { index ->
            val artist = artists[index] ?: return@items
            val artworkUri = artist.artworkUri ?: libraryViewModel?.getArtistArtUri(artist.id)
            SearchStaggeredReveal(
                index = index.coerceAtMost(5),
                itemKey = "loc_artist_${artist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemArtistaList(
                    artist = artist,
                    caratulaUri = artworkUri,
                    transitionKey = "search_local_artists:artist-list-${artist.id}",
                    onClick = { onArtistClick(artist.id) },
                )
            }
        }
    }
}

private fun LazyListScope.playlistsSection(
    playlists: List<Playlist>,
    revealTracker: SearchRevealTracker,
    onPlaylistClick: (String) -> Unit,
) {
    if (playlists.isNotEmpty()) {
        item(key = "local_playlists_header", contentType = "section_header") {
            Box(modifier = soundlyAnimateItem()) {
                SectionHeader(stringResource(R.string.search_section_playlists))
            }
        }
        itemsIndexed(
            items = playlists,
            key = { _, playlist -> "playlist_${playlist.id}" },
            contentType = { _, _ -> "playlist_item" },
        ) { index, playlist ->
            SearchStaggeredReveal(
                index = index.coerceAtMost(5),
                itemKey = "loc_playlist_${playlist.id}",
                tracker = revealTracker,
                modifier = soundlyAnimateItem(),
            ) {
                ItemPlaylist(
                    playlist = playlist,
                    transitionKey = "search_local_playlists:playlist-${playlist.id}",
                    onClick = { onPlaylistClick(playlist.id) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
    )
}

@Composable
private fun EmptySearchState() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            modifier = Modifier.size(50.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.search_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun NoResultsState(query: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.search_no_results_title, query),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.search_no_results_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

private fun Song.toCancion(): Cancion = Cancion(
    caratulaUri = artworkUri,
    titulo = title,
    artista = artist,
)

private fun CloudSong.toCancionForUI(): Cancion = Cancion(
    caratulaUri = Uri.parse(thumbnailUrl),
    titulo = title,
    artista = artist,
)

@Preview(showBackground = true)
@Composable
fun SearchPagePreview() {
    SoundlyTheme {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            SearchContent(
                searchResult = SearchResult.Idle,
                localSearchResults = LocalSearchResults(),
                isSearchSubmitted = false,
                isSongsExpanded = false,
                isLocalSearchAllowed = false,
                isCloudEnabled = true,
                isOfflineCloudExpanded = false,
                isOfflineCloudDiscoveryExpanded = false,
                cloudResults = CloudSearchResults(),
                isCloudLoading = false,
                suggestions = emptyList(),
                onlineCollections = listOf(
                    SearchCollectionCard("p1", "Para ti", "18 temas", "Selección", 0xFF1E5F74L),
                    SearchCollectionCard("p2", "En tendencia", "20 temas", "Tendencias", 0xFFE05A47L),
                ),
                localCollections = emptyList(),
                discoveryMoods = emptyList(),
                isDiscoveryLoading = false,
                downloadProgressMapProvider = { emptyMap() },
                onToggleSongs = {},
            )
        }
    }
}
