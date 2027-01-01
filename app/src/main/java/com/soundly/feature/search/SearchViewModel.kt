package com.soundly.feature.search

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.soundly.R
import com.soundly.cloud.Album as CloudAlbum
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.ArtistDetailUiState
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.DetailUiState
import com.soundly.cloud.Playlist as CloudPlaylist
import com.soundly.cloud.ResultType
import com.soundly.cloud.SearchCategory
import com.soundly.cloud.Song as CloudSong
import com.soundly.cloud.forceSquareHighRes
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.SearchHistoryRepository
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.PlaybackViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

enum class SearchMode { OFFLINE, ONLINE }

enum class SearchCollectionKind {
    PERSONALIZED,
    TRENDING,
    ARTIST_MIX,
    DISCOVERY,
    LOCAL_FAVORITES,
    LOCAL_TOP,
    LOCAL_RECENT,
    LOCAL_ADDED,
}

@Immutable
data class CloudSearchResults(
    val songs: ImmutableList<CloudSong> = persistentListOf(),
    val albums: ImmutableList<CloudAlbum> = persistentListOf(),
    val artists: ImmutableList<CloudArtist> = persistentListOf(),
    val playlists: ImmutableList<CloudPlaylist> = persistentListOf(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

@Immutable
data class LocalSearchResults(
    val songs: ImmutableList<Song> = persistentListOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val artists: ImmutableList<Artist> = persistentListOf(),
    val playlists: ImmutableList<Playlist> = persistentListOf(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()

    val totalCount: Int
        get() = songs.size + albums.size + artists.size + playlists.size
}

@Immutable
data class SearchCollectionCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val accentArgb: Long,
    val coverUrls: ImmutableList<String> = persistentListOf(),
    val localCoverUris: ImmutableList<Uri> = persistentListOf(),
    val cloudSongs: ImmutableList<CloudSong> = persistentListOf(),
    val localSongs: ImmutableList<Song> = persistentListOf(),
    val kind: SearchCollectionKind = SearchCollectionKind.PERSONALIZED,
) {
    val isLocal: Boolean get() = localSongs.isNotEmpty() && cloudSongs.isEmpty()
    val trackCount: Int get() = if (cloudSongs.isNotEmpty()) cloudSongs.size else localSongs.size
}

@Immutable
data class SearchSourcePolicy(
    val primaryIsCloud: Boolean,
    val canUseLocal: Boolean,
    val canUseCloud: Boolean,
)

/** Ordena las píldoras de búsqueda poniendo primero la fuente acorde al modo de la app. */
fun orderedSearchModesFor(appMode: AppMode): List<SearchMode> = when (appMode) {
    AppMode.OFFLINE -> listOf(SearchMode.OFFLINE, SearchMode.ONLINE)
    AppMode.ONLINE, AppMode.UNDEFINED -> listOf(SearchMode.ONLINE, SearchMode.OFFLINE)
}

/** Modo de búsqueda inicial según el modo de uso activo y disponibilidad de la nube. */
fun defaultSearchModeFor(appMode: AppMode, isCloudEnabled: Boolean): SearchMode = when {
    !isCloudEnabled -> SearchMode.OFFLINE
    appMode == AppMode.OFFLINE -> SearchMode.OFFLINE
    else -> SearchMode.ONLINE
}

/** Determina si se permite buscar o mostrar contenido local según el modo y ajuste de carpetas locales. */
fun isLocalSearchPermitted(appMode: AppMode, onlineFolderNavEnabled: Boolean): Boolean = when (appMode) {
    AppMode.OFFLINE -> true
    AppMode.ONLINE, AppMode.UNDEFINED -> onlineFolderNavEnabled
}

/** Calcula qué fuentes de búsqueda y descubrimiento están permitidas para la configuración activa. */
fun resolveSearchSourcePolicy(
    appMode: AppMode,
    onlineFolderNavEnabled: Boolean,
    offlineDownloadsEnabled: Boolean,
): SearchSourcePolicy = when (appMode) {
    AppMode.ONLINE -> SearchSourcePolicy(
        primaryIsCloud = true,
        canUseLocal = onlineFolderNavEnabled,
        canUseCloud = true,
    )
    AppMode.OFFLINE -> SearchSourcePolicy(
        primaryIsCloud = false,
        canUseLocal = true,
        canUseCloud = offlineDownloadsEnabled,
    )
    AppMode.UNDEFINED -> SearchSourcePolicy(
        primaryIsCloud = false,
        canUseLocal = onlineFolderNavEnabled,
        canUseCloud = false,
    )
}

/** Determina si la tarjeta contextual superior debe mostrarse solo tras finalizar la búsqueda activa. */
fun shouldShowContextualBridgeCard(
    trimmedQuery: String,
    isCloudPrimary: Boolean,
    isSearchSubmitted: Boolean,
    isCloudLoading: Boolean,
    isSearchSettled: Boolean,
    hasTargetContent: Boolean,
): Boolean {
    if (trimmedQuery.isBlank() || !hasTargetContent) return false
    return if (isCloudPrimary) {
        isSearchSubmitted && !isCloudLoading && isSearchSettled
    } else {
        isSearchSettled
    }
}

/** Filtra canciones, álbumes, artistas y playlists locales que coincidan con [query]. */
fun buildLocalSearchResults(
    query: String,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<Artist>,
    playlists: List<Playlist>,
): LocalSearchResults {
    val trimmed = query.trim()
    if (trimmed.isBlank()) return LocalSearchResults()
    val terms = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }

    fun matchesAll(vararg candidates: String): Boolean = terms.all { term ->
        candidates.any { it.contains(term, ignoreCase = true) }
    }

    val matchedSongs = songs.filter { matchesAll(it.title, it.artist, it.album) }.toImmutableList()
    val matchedAlbums = albums.filter { matchesAll(it.name, it.artist) }.toImmutableList()
    val matchedArtists = artists.filter { matchesAll(it.name) }.toImmutableList()
    val matchedPlaylists = playlists.filter { matchesAll(it.name) }.toImmutableList()
    return LocalSearchResults(
        songs = matchedSongs,
        albums = matchedAlbums,
        artists = matchedArtists,
        playlists = matchedPlaylists,
    )
}

private fun formatTrackCountLabel(localizedContext: Context?, count: Int): String =
    localizedContext?.resources?.getQuantityString(R.plurals.search_count_tracks, count, count)
        ?: if (count == 1) "1 track" else "$count tracks"

internal fun buildOfflineDiscoveryCollections(
    catalogSongs: List<Song>,
    topSongs: List<Song>,
    recentSongs: List<Song>,
    recentlyAdded: List<Song>,
    favoriteSongIds: Set<Long>,
    context: Context? = null,
): ImmutableList<SearchCollectionCard> {
    if (catalogSongs.isEmpty()) return persistentListOf()
    val localized = context?.let { runCatching { ContextCompat.getContextForLanguage(it) }.getOrDefault(it) }
    val cards = mutableListOf<SearchCollectionCard>()

    fun Song.distinctArtKey(): Long = if (albumId != 0L) albumId else id
    fun coversFor(items: List<Song>): ImmutableList<Uri> = items
        .distinctBy { it.distinctArtKey() }
        .take(2)
        .mapNotNull { runCatching { it.artworkUri }.getOrNull() }
        .toImmutableList()

    val favoriteSongs = catalogSongs.filter { it.id in favoriteSongIds }
    if (favoriteSongs.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "local_favorites",
            title = localized?.getString(R.string.search_col_favorites) ?: "Favorites",
            subtitle = formatTrackCountLabel(localized, favoriteSongs.size),
            badge = localized?.getString(R.string.search_col_library_badge) ?: "Library",
            accentArgb = 0xFFE05A47L,
            localCoverUris = coversFor(favoriteSongs),
            localSongs = favoriteSongs.take(30).toImmutableList(),
            kind = SearchCollectionKind.LOCAL_FAVORITES,
        )
    }

    if (topSongs.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "local_top",
            title = localized?.getString(R.string.search_col_top_songs) ?: "Most played",
            subtitle = formatTrackCountLabel(localized, topSongs.size),
            badge = localized?.getString(R.string.search_col_history_badge) ?: "Your history",
            accentArgb = 0xFF4C6EF5L,
            localCoverUris = coversFor(topSongs),
            localSongs = topSongs.take(25).toImmutableList(),
            kind = SearchCollectionKind.LOCAL_TOP,
        )
    }

    if (recentSongs.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "local_recent",
            title = localized?.getString(R.string.search_col_recent_songs) ?: "Recently played",
            subtitle = formatTrackCountLabel(localized, recentSongs.size),
            badge = localized?.getString(R.string.search_col_recent_badge) ?: "Recents",
            accentArgb = 0xFF12B886L,
            localCoverUris = coversFor(recentSongs),
            localSongs = recentSongs.take(25).toImmutableList(),
            kind = SearchCollectionKind.LOCAL_RECENT,
        )
    }

    if (recentlyAdded.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "local_added",
            title = localized?.getString(R.string.search_col_recently_added) ?: "Recently added",
            subtitle = formatTrackCountLabel(localized, recentlyAdded.size),
            badge = localized?.getString(R.string.search_col_new_badge) ?: "New",
            accentArgb = 0xFF9C36B5L,
            localCoverUris = coversFor(recentlyAdded),
            localSongs = recentlyAdded.take(25).toImmutableList(),
            kind = SearchCollectionKind.LOCAL_ADDED,
        )
    }

    if (cards.size < 2) {
        val groupedByArtist = catalogSongs
            .filter { it.artist.isNotBlank() && !it.artist.equals("<unknown>", ignoreCase = true) }
            .groupBy { it.artist }
            .entries
            .sortedByDescending { it.value.size }
        groupedByArtist.firstOrNull()?.takeIf { it.value.size >= 2 }?.let { (artistName, artistTracks) ->
            cards += SearchCollectionCard(
                id = "local_artist_spotlight_${generateArtistId(artistName)}",
                title = artistName,
                subtitle = formatTrackCountLabel(localized, artistTracks.size),
                badge = localized?.getString(R.string.search_col_local_artist_badge) ?: "Local artist",
                accentArgb = 0xFF0CA678L,
                localCoverUris = coversFor(artistTracks),
                localSongs = artistTracks.take(25).toImmutableList(),
                kind = SearchCollectionKind.LOCAL_TOP,
            )
        }
        val discoverPool = catalogSongs.sortedByDescending { it.dateAdded }.take(25)
        if (discoverPool.isNotEmpty() && cards.size < 4) {
            cards += SearchCollectionCard(
                id = "local_discover_mix",
                title = localized?.getString(R.string.search_col_your_library) ?: "Your library",
                subtitle = formatTrackCountLabel(localized, discoverPool.size),
                badge = localized?.getString(R.string.search_col_device_badge) ?: "Device",
                accentArgb = 0xFFF08C00L,
                localCoverUris = coversFor(discoverPool),
                localSongs = discoverPool.toImmutableList(),
                kind = SearchCollectionKind.LOCAL_RECENT,
            )
        }
    }

    return cards.take(6).toImmutableList()
}

internal fun buildOnlineDiscoveryCollections(
    profile: LocalTasteProfile,
    trending: List<CloudSong>,
    supplementalMixes: List<Triple<String, String, List<CloudSong>>>,
    context: Context? = null,
): ImmutableList<SearchCollectionCard> {
    val localized = context?.let { runCatching { ContextCompat.getContextForLanguage(it) }.getOrDefault(it) }
    val cards = mutableListOf<SearchCollectionCard>()

    fun coversFor(songs: List<CloudSong>): ImmutableList<String> = songs
        .mapNotNull { song -> song.thumbnailUrl.takeIf { it.isNotBlank() }?.forceSquareHighRes() }
        .distinct()
        .take(2)
        .toImmutableList()

    val allPersonalizedPool = (supplementalMixes.flatMap { it.third } + trending)
        .distinctBy { it.id }
        .sortedByDescending { song ->
            val artistNorm = CatalogAdaptationScorer.normalizeArtist(song.artist)
            val matchScore = profile.artistScores.entries
                .filter { (key, _) -> artistNorm.contains(key) || key.contains(artistNorm) }
                .maxOfOrNull { it.value } ?: 0f
            val songScore = profile.songScores[song.id.hashCode().toLong()] ?: 0f
            if (song.id.hashCode().toLong() in profile.suppressedSongIds) -10f
            else matchScore + songScore
        }
        .take(20)

    if (allPersonalizedPool.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "online_for_you",
            title = localized?.getString(R.string.search_col_for_you) ?: "For you",
            subtitle = formatTrackCountLabel(localized, allPersonalizedPool.size),
            badge = localized?.getString(R.string.search_col_personal_badge) ?: "Personal pick",
            accentArgb = 0xFF1E5F74L,
            coverUrls = coversFor(allPersonalizedPool),
            cloudSongs = allPersonalizedPool.toImmutableList(),
            kind = SearchCollectionKind.PERSONALIZED,
        )
    }

    val topIds = allPersonalizedPool.take(4).mapTo(HashSet()) { it.id }
    val trendingSlice = (trending.filterNot { it.id in topIds } + trending.filter { it.id in topIds })
        .distinctBy { it.id }
        .take(20)
    if (trendingSlice.isNotEmpty()) {
        cards += SearchCollectionCard(
            id = "online_trending",
            title = localized?.getString(R.string.search_col_trending) ?: "Trending",
            subtitle = formatTrackCountLabel(localized, trendingSlice.size),
            badge = localized?.getString(R.string.search_col_trending_badge) ?: "Charts",
            accentArgb = 0xFFE05A47L,
            coverUrls = coversFor(trendingSlice),
            cloudSongs = trendingSlice.toImmutableList(),
            kind = SearchCollectionKind.TRENDING,
        )
    }

    val artistBadge = localized?.getString(R.string.search_col_favorite_artist_badge)
    val extraPalette = listOf(0xFF9C36B5L, 0xFF0CA678L, 0xFF4C6EF5L, 0xFFF08C00L)
    supplementalMixes.forEachIndexed { idx, (title, badge, songs) ->
        val distinctSongs = songs.distinctBy { it.id }.take(18)
        if (distinctSongs.isNotEmpty()) {
            val accent = extraPalette[idx % extraPalette.size]
            val isArtistMix = (artistBadge != null && badge == artistBadge) ||
                badge.contains("Artista", ignoreCase = true) ||
                badge.contains("Artist", ignoreCase = true)
            val kind = if (isArtistMix) {
                SearchCollectionKind.ARTIST_MIX
            } else {
                SearchCollectionKind.DISCOVERY
            }
            cards += SearchCollectionCard(
                id = "online_mix_${idx}_${title.hashCode()}",
                title = title,
                subtitle = formatTrackCountLabel(localized, distinctSongs.size),
                badge = badge,
                accentArgb = accent,
                coverUrls = coversFor(distinctSongs),
                cloudSongs = distinctSongs.toImmutableList(),
                kind = kind,
            )
        }
    }

    return cards.take(6).toImmutableList()
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val musicRepository: MusicRepository,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val tasteProfileRepository: TasteProfileRepository,
    private val searchHistoryRepository: SearchHistoryRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Búsquedas recientes, de la más nueva a la más antigua. */
    val searchHistory: StateFlow<ImmutableList<String>> = searchHistoryRepository.history
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val appMode: StateFlow<AppMode> = userSettingsRepository.appModeFlow

    val onlineFolderNavEnabled: StateFlow<Boolean> = userSettingsRepository.onlineFolderNavEnabledFlow

    val isLocalSearchAllowed: StateFlow<Boolean> = combine(appMode, onlineFolderNavEnabled) { mode, folderNav ->
        isLocalSearchPermitted(mode, folderNav)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        isLocalSearchPermitted(appMode.value, onlineFolderNavEnabled.value),
    )

    val isCloudEnabled: StateFlow<Boolean> = userSettingsRepository.cloudSearchAvailableFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val sourcePolicy: StateFlow<SearchSourcePolicy> = combine(
        appMode,
        onlineFolderNavEnabled,
        isCloudEnabled,
    ) { mode, folderNav, cloudAvailable ->
        resolveSearchSourcePolicy(mode, folderNav, cloudAvailable)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        resolveSearchSourcePolicy(appMode.value, onlineFolderNavEnabled.value, isCloudEnabled.value),
    )

    private val _searchMode = MutableStateFlow(SearchMode.ONLINE)
    val searchMode: StateFlow<SearchMode> = _searchMode.asStateFlow()

    private val _isSearchSubmitted = MutableStateFlow(false)
    val isSearchSubmitted: StateFlow<Boolean> = _isSearchSubmitted.asStateFlow()

    private val _isSearchSettled = MutableStateFlow(false)
    val isSearchSettled: StateFlow<Boolean> = _isSearchSettled.asStateFlow()

    private val _isOfflineCloudExpanded = MutableStateFlow(false)
    val isOfflineCloudExpanded: StateFlow<Boolean> = _isOfflineCloudExpanded.asStateFlow()

    private val _isOfflineCloudDiscoveryExpanded = MutableStateFlow(false)
    val isOfflineCloudDiscoveryExpanded: StateFlow<Boolean> = _isOfflineCloudDiscoveryExpanded.asStateFlow()

    private val _searchResult = MutableStateFlow<SearchResult>(SearchResult.Idle)
    val searchResult: StateFlow<SearchResult> = _searchResult.asStateFlow()

    private val ensuredLocalLibrary = AtomicBoolean(false)

    @OptIn(FlowPreview::class)
    private val localQueryFlow: Flow<String> = combine(_query, isLocalSearchAllowed) { q, allowed ->
        if (allowed) q.trim() else ""
    }
        .debounce(180L)
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val localSongsPaging: Flow<PagingData<Song>> = localQueryFlow
        .flatMapLatest { q ->
            if (q.isBlank()) flowOf(PagingData.empty()) else musicRepository.searchSongsPaged(q)
        }
        .cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val localAlbumsPaging: Flow<PagingData<Album>> = localQueryFlow
        .flatMapLatest { q ->
            if (q.isBlank()) flowOf(PagingData.empty()) else musicRepository.searchAlbumsPaged(q)
        }
        .cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val localArtistsPaging: Flow<PagingData<Artist>> = localQueryFlow
        .flatMapLatest { q ->
            if (q.isBlank()) flowOf(PagingData.empty()) else musicRepository.searchArtistsPaged(q)
        }
        .cachedIn(viewModelScope)

    @OptIn(ExperimentalCoroutinesApi::class)
    val localSearchResults: StateFlow<LocalSearchResults> = localQueryFlow
        .flatMapLatest { q ->
            if (q.isBlank()) {
                flowOf(LocalSearchResults())
            } else {
                combine(
                    musicRepository.libraryCatalogFlow,
                    musicRepository.playlistsFlow,
                ) { catalog, playlists ->
                    buildLocalSearchResults(
                        query = q,
                        songs = catalog.songs,
                        albums = catalog.albums,
                        artists = catalog.artists,
                        playlists = playlists,
                    )
                }.flowOn(Dispatchers.Default)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalSearchResults())

    @OptIn(ExperimentalCoroutinesApi::class)
    val localCollections: StateFlow<ImmutableList<SearchCollectionCard>> = isLocalSearchAllowed
        .flatMapLatest { allowed ->
            if (!allowed) {
                flowOf(persistentListOf())
            } else {
                combine(
                    musicRepository.libraryCatalogFlow,
                    musicRepository.observeTopSongs(25),
                    musicRepository.observeRecentSongs(25),
                    musicRepository.observeRecentlyAdded(25),
                    musicRepository.favoriteSongIdsFlow,
                ) { catalog, topSongs, recentSongs, recentlyAdded, favoriteIds ->
                    buildOfflineDiscoveryCollections(
                        catalogSongs = catalog.songs,
                        topSongs = topSongs,
                        recentSongs = recentSongs,
                        recentlyAdded = recentlyAdded,
                        favoriteSongIds = favoriteIds,
                        context = appContext,
                    )
                }.flowOn(Dispatchers.Default)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    // Estados para la Nube
    private val _cloudResults = MutableStateFlow(CloudSearchResults())
    val cloudResults: StateFlow<CloudSearchResults> = _cloudResults.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private val _onlineRecommendations = MutableStateFlow<List<CloudSong>>(emptyList())
    val onlineRecommendations: StateFlow<List<CloudSong>> = _onlineRecommendations.asStateFlow()

    private val _onlineCollections = MutableStateFlow<ImmutableList<SearchCollectionCard>>(persistentListOf())
    val onlineCollections: StateFlow<ImmutableList<SearchCollectionCard>> = _onlineCollections.asStateFlow()

    private val _discoveryMoods = MutableStateFlow<List<CloudHomeItem>>(emptyList())
    val discoveryMoods: StateFlow<List<CloudHomeItem>> = _discoveryMoods.asStateFlow()

    private val _isDiscoveryLoading = MutableStateFlow(false)
    val isDiscoveryLoading: StateFlow<Boolean> = _isDiscoveryLoading.asStateFlow()

    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow
    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var suggestionJob: Job? = null
    private var cloudSearchJob: Job? = null
    private var recommendationsJob: Job? = null
    private var settleJob: Job? = null
    private var detailJob: Job? = null
    private var artistDetailJob: Job? = null
    private var lastSubmittedCloudQuery: String? = null
    private var lastDiscoverySeedKey: String? = null

    private val _cloudDetailState = MutableStateFlow<DetailUiState?>(null)
    val cloudDetailState: StateFlow<DetailUiState?> = _cloudDetailState.asStateFlow()

    private val _cloudArtistDetailState = MutableStateFlow<ArtistDetailUiState?>(null)
    val cloudArtistDetailState: StateFlow<ArtistDetailUiState?> = _cloudArtistDetailState.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Int>> = _downloadProgress.asStateFlow()

    private val _isSongsExpanded = MutableStateFlow(false)
    val isSongsExpanded: StateFlow<Boolean> = _isSongsExpanded.asStateFlow()

    init {
        cloudRepository.playbackSettings.map { it.allowExplicit }
            .distinctUntilChanged()
            .drop(1)
            .onEach {
                cloudSearchJob?.cancelAndJoin()
                recommendationsJob?.cancelAndJoin()
                val hadDiscovery = _onlineCollections.value.isNotEmpty() || _onlineRecommendations.value.isNotEmpty()
                _onlineRecommendations.value = emptyList()
                _onlineCollections.value = persistentListOf()
                _discoveryMoods.value = emptyList()
                _cloudResults.value = CloudSearchResults()
                lastSubmittedCloudQuery = null
                lastDiscoverySeedKey = null
                if (isCloudEnabled.value && (appMode.value == AppMode.ONLINE || _isOfflineCloudExpanded.value)) {
                    val query = _query.value.trim()
                    if (query.isNotBlank() && (_isSearchSubmitted.value || _isOfflineCloudExpanded.value)) {
                        searchInCloudInternal(query)
                    }
                    if (hadDiscovery && (appMode.value == AppMode.ONLINE || _isOfflineCloudDiscoveryExpanded.value)) {
                        ensureOnlineRecommendationsLoaded()
                    }
                }
            }
            .launchIn(viewModelScope)

        @OptIn(FlowPreview::class)
        combine(_query, appMode, isLocalSearchAllowed, isCloudEnabled) { q, mode, localAllowed, cloudEnabled ->
            SearchQueryInput(q.trim(), mode, localAllowed, cloudEnabled)
        }
            .distinctUntilChanged()
            .debounce(180L)
            .onEach { input ->
                if (input.query.isBlank()) {
                    suggestionJob?.cancel()
                    cloudSearchJob?.cancel()
                    settleJob?.cancel()
                    lastSubmittedCloudQuery = null
                    _searchResult.value = SearchResult.Idle
                    _cloudResults.value = CloudSearchResults()
                    _isCloudLoading.value = false
                    _suggestions.value = emptyList()
                    _isSearchSubmitted.value = false
                    _isSearchSettled.value = false
                    _isSongsExpanded.value = false
                    _isOfflineCloudExpanded.value = false
                } else {
                    if (input.localAllowed) {
                        ensureLocalLibraryReadyIfNeeded()
                        val localPlaylists = musicRepository.playlistsFlow.value.filter {
                            it.name.contains(input.query, ignoreCase = true)
                        }
                        _searchResult.value = SearchResult.Success(
                            query = input.query,
                            playlists = localPlaylists,
                            priority = SearchPriority.SONG,
                        )
                    } else {
                        _searchResult.value = SearchResult.Idle
                    }

                    if (input.mode == AppMode.ONLINE && input.cloudEnabled) {
                        if (!_isSearchSubmitted.value) {
                            fetchSuggestions(input.query)
                        } else if (input.query != lastSubmittedCloudQuery) {
                            _isSearchSettled.value = false
                            searchInCloudInternal(input.query)
                        }
                    } else {
                        suggestionJob?.cancel()
                        _suggestions.value = emptyList()
                        if (input.query != lastSubmittedCloudQuery && !input.cloudEnabled) {
                            _isOfflineCloudExpanded.value = false
                            _cloudResults.value = CloudSearchResults()
                        }
                        scheduleOfflineSearchSettle(input.query)
                    }
                }
            }
            .launchIn(viewModelScope)

        combine(appMode, isCloudEnabled) { mode, cloudEnabled ->
            defaultSearchModeFor(mode, cloudEnabled)
        }
            .distinctUntilChanged()
            .onEach { defaultMode ->
                _searchMode.value = defaultMode
                if (!isCloudEnabled.value) {
                    _isOfflineCloudExpanded.value = false
                    _isOfflineCloudDiscoveryExpanded.value = false
                }
            }
            .launchIn(viewModelScope)

        combine(isLocalSearchAllowed, musicRepository.playlistsFlow, _query) { allowed, playlists, q ->
            Triple(allowed, playlists, q.trim())
        }
            .onEach { (allowed, playlists, trimmed) ->
                if (allowed && trimmed.isNotBlank()) {
                    val matched = playlists.filter { it.name.contains(trimmed, ignoreCase = true) }
                    val current = _searchResult.value
                    if (current is SearchResult.Success && current.query == trimmed && current.playlists != matched) {
                        _searchResult.value = current.copy(playlists = matched)
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    fun ensureLocalLibraryReadyIfNeeded() {
        if (!isLocalSearchAllowed.value) return
        if (musicRepository.libraryCatalogFlow.value.songs.isNotEmpty()) return
        if (ensuredLocalLibrary.compareAndSet(false, true)) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { musicRepository.ensureLibrarySongsLoaded() }
            }
        }
    }

    /** Carga las colecciones recomendadas y categorías musicales en la nube de forma perezosa. */
    fun ensureOnlineRecommendationsLoaded(forceRefresh: Boolean = false) {
        if (!isCloudEnabled.value) return
        if (appMode.value == AppMode.OFFLINE && !_isOfflineCloudDiscoveryExpanded.value) return

        val profile = tasteProfileRepository.tasteProfile.value
        val seedKey = profile.topArtistsRanked.take(2).joinToString("|")
        val alreadyLoaded = _onlineCollections.value.isNotEmpty() && lastDiscoverySeedKey == seedKey
        if (!forceRefresh && (alreadyLoaded || recommendationsJob?.isActive == true)) return

        lastDiscoverySeedKey = seedKey
        recommendationsJob?.cancel()
        recommendationsJob = viewModelScope.launch(Dispatchers.IO) {
            _isDiscoveryLoading.value = true
            try {
                val topArtists = profile.topArtistsRanked.take(2)
                val (trending, moodsSections, supplementalMixes) = coroutineScope {
                    val trendingDeferred = async {
                        runCatching { cloudRepository.getTrendingSongs() }.getOrDefault(emptyList())
                    }
                    val moodsDeferred = async {
                        runCatching {
                            cloudRepository.getBrowseSections("FEmusic_moods_and_genres", "SEARCH_MOODS")
                        }.getOrDefault(emptyList())
                    }
                    val mixJobs = mutableListOf<kotlinx.coroutines.Deferred<Triple<String, String, List<CloudSong>>>>()
                    val localized = runCatching { ContextCompat.getContextForLanguage(appContext) }.getOrDefault(appContext)

                    topArtists.forEach { artistName ->
                        mixJobs += async {
                            val tracks = runCatching {
                                cloudRepository.search(artistName, SearchCategory.SONGS)
                                    .filterIsInstance<CloudSong>()
                                    .take(16)
                            }.getOrDefault(emptyList())
                            Triple(
                                localized.getString(R.string.search_col_radar_title, artistName),
                                localized.getString(R.string.search_col_favorite_artist_badge),
                                tracks,
                            )
                        }
                    }

                    val vibeSeeds = if (topArtists.isEmpty()) {
                        listOf(
                            Triple(
                                localized.getString(R.string.search_col_chill_vibe),
                                localized.getString(R.string.search_col_ambient_badge),
                                "chill acoustic indie pop mix",
                            ),
                            Triple(
                                localized.getString(R.string.search_col_energy_rhythm),
                                localized.getString(R.string.search_col_rhythm_badge),
                                "pop dance upbeat hits",
                            ),
                        )
                    } else {
                        listOf(
                            Triple(
                                localized.getString(R.string.search_col_night_vibe),
                                localized.getString(R.string.search_col_discovery_badge),
                                "${topArtists.first()} similar chill songs",
                            ),
                        )
                    }

                    vibeSeeds.forEach { (title, badge, querySeed) ->
                        mixJobs += async {
                            val tracks = runCatching {
                                cloudRepository.search(querySeed, SearchCategory.SONGS)
                                    .filterIsInstance<CloudSong>()
                                    .take(16)
                            }.getOrDefault(emptyList())
                            Triple(title, badge, tracks)
                        }
                    }

                    Triple(
                        trendingDeferred.await(),
                        moodsDeferred.await(),
                        mixJobs.awaitAll(),
                    )
                }

                val mergedSongs = withContext(Dispatchers.Default) {
                    (supplementalMixes.flatMap { it.third } + trending)
                        .distinctBy { it.id }
                        .take(20)
                }
                val cards = withContext(Dispatchers.Default) {
                    buildOnlineDiscoveryCollections(
                        profile = profile,
                        trending = trending,
                        supplementalMixes = supplementalMixes,
                        context = appContext,
                    )
                }
                val moodItems = withContext(Dispatchers.Default) {
                    moodsSections
                        .flatMap { it.items }
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                        .distinctBy { it.id }
                        .take(8)
                }

                _onlineRecommendations.value = mergedSongs
                _onlineCollections.value = cards
                if (moodItems.isNotEmpty()) {
                    _discoveryMoods.value = moodItems
                }
                if (mergedSongs.isNotEmpty()) {
                    cloudRepository.prefetchStreamUrls(mergedSongs.take(8).map { it.id })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchViewModel", "Error cargando descubrimiento online: ${e.message}")
            } finally {
                _isDiscoveryLoading.value = false
            }
        }
    }

    private fun fetchSuggestions(q: String) {
        suggestionJob?.cancel()
        suggestionJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val list = cloudRepository.getSuggestions(q)
                _suggestions.value = list
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _suggestions.value = emptyList()
            }
        }
    }

    fun onQueryChange(newQuery: String) {
        val cleaned = newQuery.trimStart()
        if (_query.value == cleaned) return
        settleJob?.cancel()
        _query.value = cleaned
        _isSearchSubmitted.value = false
        _isSearchSettled.value = false
        lastSubmittedCloudQuery = null
        _isOfflineCloudExpanded.value = false
        if (appMode.value == AppMode.OFFLINE) {
            _cloudResults.value = CloudSearchResults()
        }
    }

    private fun scheduleOfflineSearchSettle(expectedQuery: String) {
        if (_isSearchSettled.value && _query.value.trim() == expectedQuery) return
        settleJob?.cancel()
        settleJob = viewModelScope.launch {
            delay(650L)
            if (_query.value.trim() == expectedQuery && expectedQuery.isNotBlank()) {
                _isSearchSettled.value = true
            }
        }
    }

    fun submitSearch() {
        val trimmed = _query.value.trim()
        if (trimmed.isBlank()) return
        suggestionJob?.cancel()
        settleJob?.cancel()
        _isSearchSubmitted.value = true
        _suggestions.value = emptyList()
        rememberQuery(trimmed)
        ensureLocalLibraryReadyIfNeeded()
        if (isCloudEnabled.value && (appMode.value == AppMode.ONLINE || _isOfflineCloudExpanded.value)) {
            _isSearchSettled.value = false
            searchInCloudInternal(trimmed)
        } else {
            _isSearchSettled.value = true
        }
    }

    /**
     * Guarda la búsqueda actual cuando el usuario abre un resultado. Sin conexión los resultados salen al
     * escribir y nadie pulsa «Buscar», así que abrir uno es la señal de que la búsqueda le sirvió.
     */
    fun rememberCurrentQuery() = rememberQuery(_query.value)

    private fun rememberQuery(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch { searchHistoryRepository.record(query) }
    }

    fun removeFromHistory(query: String) {
        viewModelScope.launch { searchHistoryRepository.remove(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { searchHistoryRepository.clear() }
    }

    fun onSuggestionClick(suggestion: String) {
        val trimmed = suggestion.trim()
        suggestionJob?.cancel()
        settleJob?.cancel()
        _query.value = trimmed
        _isSearchSubmitted.value = true
        _suggestions.value = emptyList()
        rememberQuery(trimmed)
        ensureLocalLibraryReadyIfNeeded()
        if (trimmed.isNotBlank() && isCloudEnabled.value && (appMode.value == AppMode.ONLINE || _isOfflineCloudExpanded.value)) {
            _isSearchSettled.value = false
            searchInCloudInternal(trimmed)
        } else if (trimmed.isNotBlank()) {
            _isSearchSettled.value = true
        }
    }

    /** Despliega los resultados Cloud bajo demanda cuando el modo activo es Offline y el usuario lo permite. */
    fun expandOfflineCloudSearch() {
        if (!isCloudEnabled.value) return
        _isOfflineCloudExpanded.value = true
        _isSearchSubmitted.value = true
        _isSearchSettled.value = true
        val trimmed = _query.value.trim()
        if (trimmed.isNotBlank()) {
            searchInCloudInternal(trimmed)
        }
    }

    fun collapseOfflineCloudSearch() {
        _isOfflineCloudExpanded.value = false
    }

    fun expandOfflineCloudDiscovery() {
        if (!isCloudEnabled.value) return
        _isOfflineCloudDiscoveryExpanded.value = true
        ensureOnlineRecommendationsLoaded()
    }

    fun collapseOfflineCloudDiscovery() {
        _isOfflineCloudDiscoveryExpanded.value = false
    }

    fun onModeChange(newMode: SearchMode) {
        if (isCloudEnabled.value || newMode == SearchMode.OFFLINE) {
            _searchMode.value = newMode
            if (newMode == SearchMode.ONLINE && appMode.value == AppMode.OFFLINE) {
                if (_query.value.isBlank()) expandOfflineCloudDiscovery()
                else expandOfflineCloudSearch()
            }
        }
    }

    fun collectionById(id: String): SearchCollectionCard? =
        _onlineCollections.value.firstOrNull { it.id == id }
            ?: localCollections.value.firstOrNull { it.id == id }

    fun ensureCollectionAvailable(id: String) {
        if (collectionById(id) != null) return
        if (id.startsWith("online_") && isCloudEnabled.value) {
            if (appMode.value == AppMode.OFFLINE) _isOfflineCloudDiscoveryExpanded.value = true
            ensureOnlineRecommendationsLoaded()
        } else if (id.startsWith("local_")) {
            ensureLocalLibraryReadyIfNeeded()
        }
    }

    fun playCloudSong(cloudSong: CloudSong, playbackViewModel: PlaybackViewModel) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { musicRepository.upsertCloudTrackFromCloudSong(cloudSong) }
        }
        val localSong = cloudSong.toDomainSong(cloudRepository.getCachedSong(cloudSong.id)?.streamUrl)
        playbackViewModel.play(localSong, listOf(localSong))
    }

    fun prepareCloudCollectionPlayback(songs: List<CloudSong>) {
        if (songs.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            songs.take(15).forEach { song ->
                runCatching { musicRepository.upsertCloudTrackFromCloudSong(song) }
            }
            runCatching { cloudRepository.prefetchStreamUrls(songs.take(8).map { it.id }) }
        }
    }

    fun cloudSongsToDomain(songs: List<CloudSong>, fallbackAlbum: String): List<Song> =
        songs.map { s ->
            val cachedUrl = cloudRepository.getCachedSong(s.id)?.streamUrl
            s.toDomainSong(cachedUrl, fallbackAlbum)
        }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch { musicRepository.toggleSongFavorite(songId) }
    }

    fun addSongToPlaylist(playlistId: String, songId: Long) {
        viewModelScope.launch { musicRepository.addSongToPlaylist(playlistId, songId) }
    }

    fun addSongsToPlaylist(playlistId: String, songIds: List<Long>) {
        viewModelScope.launch {
            songIds.forEach { songId -> musicRepository.addSongToPlaylist(playlistId, songId) }
        }
    }

    fun hideSong(songId: Long) {
        viewModelScope.launch { musicRepository.hideSong(songId) }
    }

    private fun searchInCloudInternal(q: String) {
        if (q == lastSubmittedCloudQuery && (cloudSearchJob?.isActive == true || !_cloudResults.value.isEmpty)) {
            if (cloudSearchJob?.isActive != true) {
                _isSearchSettled.value = true
            }
            return
        }
        lastSubmittedCloudQuery = q
        cloudSearchJob?.cancel()
        cloudSearchJob = viewModelScope.launch(Dispatchers.IO) {
            _isCloudLoading.value = true
            try {
                val results = coroutineScope {
                    val songsDeferred = async { cloudRepository.search(q, SearchCategory.SONGS) }
                    val albumsDeferred = async { cloudRepository.search(q, SearchCategory.ALBUMS) }
                    val artistsDeferred = async { cloudRepository.search(q, SearchCategory.ARTISTS) }
                    val playlistsDeferred = async { cloudRepository.search(q, SearchCategory.PLAYLISTS) }

                    val songs = songsDeferred.await().filterIsInstance<CloudSong>()
                    val cloudSongIds = songs.take(10).map { it.id }
                    if (cloudSongIds.isNotEmpty()) {
                        cloudRepository.prefetchStreamUrls(cloudSongIds)
                    }

                    CloudSearchResults(
                        songs = songs.toImmutableList(),
                        albums = albumsDeferred.await().filterIsInstance<CloudAlbum>().toImmutableList(),
                        artists = artistsDeferred.await().filterIsInstance<CloudArtist>().toImmutableList(),
                        playlists = playlistsDeferred.await().filterIsInstance<CloudPlaylist>().toImmutableList(),
                    )
                }
                _cloudResults.value = results
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchViewModel", "Error buscando en la nube: ${e.message}", e)
            } finally {
                _isCloudLoading.value = false
                if (currentCoroutineContext().isActive && _query.value.trim() == q && _isSearchSubmitted.value) {
                    _isSearchSettled.value = true
                }
            }
        }
    }

    fun loadCloudDetail(id: String, title: String, uploader: String, thumbnailUrl: String, type: ResultType) {
        detailJob?.cancel()
        _cloudDetailState.value = DetailUiState(id, title, uploader, thumbnailUrl, isLoading = true, type = type)
        detailJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val songs = cloudRepository.getPlaylistDetail(id, title, uploader)
                val songIds = songs.take(10).map { it.id }
                if (songIds.isNotEmpty()) {
                    cloudRepository.prefetchStreamUrls(songIds)
                }
                _cloudDetailState.update { it?.copy(items = songs, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _cloudDetailState.update { it?.copy(isLoading = false) }
            }
        }
    }

    fun loadCloudArtistDetail(artist: CloudArtist) {
        artistDetailJob?.cancel()
        _cloudArtistDetailState.value = ArtistDetailUiState(isLoading = true, name = artist.name, avatarUrl = artist.thumbnailUrl)
        artistDetailJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val detail = cloudRepository.getArtistDetail(artist)
                _cloudArtistDetailState.value = detail
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _cloudArtistDetailState.update { it?.copy(isLoading = false) }
            }
        }
    }

    fun downloadSong(context: Context, song: CloudSong) {
        if (_downloadProgress.value.containsKey(song.id)) return

        viewModelScope.launch(Dispatchers.IO) {
            _downloadProgress.update { it + (song.id to -1) }
            var lastProgress = -1
            try {
                cloudRepository.downloadSong(context, song) { p ->
                    if (p != lastProgress) {
                        lastProgress = p
                        _downloadProgress.update { it + (song.id to p) }
                    }
                }
            } finally {
                _downloadProgress.update { it - song.id }
            }
        }
    }

    fun downloadCollectionSongs(context: Context, songs: List<CloudSong>) {
        songs.forEach { song -> downloadSong(context, song) }
    }

    fun dismissCloudDetail() {
        detailJob?.cancel()
        _cloudDetailState.value = null
    }

    fun dismissCloudArtistDetail() {
        artistDetailJob?.cancel()
        _cloudArtistDetailState.value = null
    }

    fun toggleSongsExpansion() {
        _isSongsExpanded.value = !_isSongsExpanded.value
    }

    private data class SearchQueryInput(
        val query: String,
        val mode: SearchModeSupport,
        val localAllowed: Boolean,
        val cloudEnabled: Boolean,
    )

    private fun CloudSong.toDomainSong(cachedStreamUrl: String?, fallbackAlbum: String = "Cloud"): Song {
        val watchUrl = videoUrl.ifBlank { "https://www.youtube.com/watch?v=$id" }
        return Song(
            id = id.hashCode().toLong(),
            title = title,
            artist = artist,
            artistId = generateArtistId(artist),
            album = album.ifEmpty { fallbackAlbum },
            albumId = 0L,
            dateAdded = 0L,
            duration = durationSeconds * 1000L,
            path = cachedStreamUrl ?: streamUrl ?: watchUrl,
            thumbnailUrl = thumbnailUrl.forceSquareHighRes().ifBlank { thumbnailUrl },
        )
    }
}

private typealias SearchModeSupport = AppMode

enum class SearchPriority {
    ARTIST, ALBUM, SONG, PLAYLIST
}

sealed interface SearchResult {
    data object Idle : SearchResult
    data object Loading : SearchResult
    @Immutable
    data class Success(
        val query: String,
        val playlists: List<Playlist> = emptyList(),
        val priority: SearchPriority = SearchPriority.SONG,
    ) : SearchResult
}
