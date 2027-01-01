package com.soundly.feature.biblioteca

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.data.service.PlaylistImportResult
import com.soundly.data.service.PlaylistImportService
import com.soundly.inicio.data.ProfilePreferences
import com.soundly.home.ui.toAppSong
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.CloudHomeItem
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.SubscriptionRepository
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.data.spotify.SpotifyImportDestination
import com.soundly.data.spotify.SpotifyImportEvent
import com.soundly.data.spotify.SpotifyImportManager
import com.soundly.data.spotify.SpotifyImportPrivacy
import com.soundly.data.spotify.toDomainPlaylist
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class BibliotecaPlaylistOrigin {
    LOCAL_DEVICE,
    SOUNDLY_CLOUD,
    YOUTUBE_MUSIC,
}

@Immutable
data class PartitionedBibliotecaPlaylists(
    val localPlaylists: ImmutableList<Playlist> = persistentListOf(),
    val youtubePlaylists: ImmutableList<Playlist> = persistentListOf(),
    val soundlyCloudPlaylists: ImmutableList<Playlist> = persistentListOf(),
) {
    val remotePlaylists: ImmutableList<Playlist>
        get() = (youtubePlaylists + soundlyCloudPlaylists).toImmutableList()

    val hasRemotePlaylists: Boolean
        get() = youtubePlaylists.isNotEmpty() || soundlyCloudPlaylists.isNotEmpty()
}

/** Clasifica el origen real de una playlist usando los prefijos conocidos del repositorio y la nube. */
fun classifyBibliotecaPlaylistOrigin(playlistId: String): BibliotecaPlaylistOrigin = when {
    playlistId.startsWith(LocalCloudPlaylistStore.ID_PREFIX) -> BibliotecaPlaylistOrigin.SOUNDLY_CLOUD
    playlistId == MusicRepository.LIKED_SONGS_PLAYLIST_ID ||
        playlistId == MusicRepository.TOP_MONTH_RECAP_ID ||
        playlistId.startsWith(MusicRepository.USER_PLAYLIST_ID_PREFIX) -> BibliotecaPlaylistOrigin.LOCAL_DEVICE
    playlistId == "VLLM" ||
        playlistId == "LM" ||
        playlistId.startsWith("VL") ||
        playlistId.startsWith("PL") ||
        playlistId.startsWith("RD") ||
        playlistId.startsWith("FEmusic_") -> BibliotecaPlaylistOrigin.YOUTUBE_MUSIC
    else -> BibliotecaPlaylistOrigin.LOCAL_DEVICE
}

/**
 * Separa y ordena las playlists de la biblioteca según origen (dispositivo local, YouTube Music,
 * Soundly Cloud) respetando visibilidad por modo/permisos y elementos fijados.
 */
fun partitionBibliotecaPlaylists(
    localList: List<Playlist>,
    cloudList: List<Playlist>,
    importedCloudList: List<Playlist>,
    showOffline: Boolean,
    showOnline: Boolean,
    pinnedIds: Set<String>,
    preferRemoteLikesInLocal: Boolean = false,
): PartitionedBibliotecaPlaylists {
    val sortComparator = compareByDescending<Playlist> { it.id in pinnedIds }
        .thenByDescending { it.updatedAt }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

    val onlineCandidates = if (showOnline) {
        (cloudList + importedCloudList).distinctBy { it.id }
    } else {
        emptyList()
    }

    val youtube = onlineCandidates
        .filter { classifyBibliotecaPlaylistOrigin(it.id) == BibliotecaPlaylistOrigin.YOUTUBE_MUSIC }
        .sortedWith(sortComparator)

    val soundlyCloud = onlineCandidates
        .filter { classifyBibliotecaPlaylistOrigin(it.id) == BibliotecaPlaylistOrigin.SOUNDLY_CLOUD }
        .sortedWith(sortComparator)

    val rawLocals = if (showOffline) localList else emptyList()
    val filteredLocals = if (preferRemoteLikesInLocal && youtube.any { it.isLikesPlaylist }) {
        rawLocals.filterNot { it.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID }
    } else {
        rawLocals
    }
    val locals = filteredLocals
        .distinctBy { it.id }
        .sortedWith(sortComparator)

    return PartitionedBibliotecaPlaylists(
        localPlaylists = locals.toImmutableList(),
        youtubePlaylists = youtube.toImmutableList(),
        soundlyCloudPlaylists = soundlyCloud.toImmutableList(),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BibliotecaViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val importService: PlaylistImportService,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val cacheDownloads: CacheDownloadRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val spotifyImportManager: SpotifyImportManager,
    private val localCloudPlaylistStore: LocalCloudPlaylistStore,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val isYouTubeSignedIn: StateFlow<Boolean> = userSettingsRepository.youtubeCookiesFlow
        .map { !it.isNullOrBlank() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )

    val activeSpotifyImports: StateFlow<ImmutableList<ActiveSpotifyImport>> =
        spotifyImportManager.activeImports
            .map { it.toImmutableList() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val spotifyImportEvents: SharedFlow<SpotifyImportEvent> =
        spotifyImportManager.events

    /** Modo de la app (Online vs Offline): gobierna toda la UI de la Biblioteca. */
    val appMode: StateFlow<AppMode> = userSettingsRepository.appModeFlow

    /** Contenido descargado en caché (álbumes y playlists) para la sección «En el dispositivo». */
    val downloadedContent: StateFlow<ImmutableList<DownloadedContent>> =
        cacheDownloads.downloadedContent
            .map { it.toImmutableList() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    /** Descargas en curso, con su progreso global. */
    val activeDownloads: StateFlow<Map<String, CacheDownloadProgress>> = cacheDownloads.activeDownloads

    /** Artistas a los que el usuario está suscrito en YouTube Music. */
    val subscriptions: StateFlow<ImmutableList<ArtistSubscription>> =
        subscriptionRepository.subscriptions
            .map { it.toImmutableList() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    private val _podcastItems = MutableStateFlow<ImmutableList<CloudHomeItem>>(persistentListOf())
    val podcastItems: StateFlow<ImmutableList<CloudHomeItem>> = _podcastItems.asStateFlow()

    private val _isPlaylistsLoading = MutableStateFlow(false)
    val isPlaylistsLoading: StateFlow<Boolean> = _isPlaylistsLoading.asStateFlow()

    private val _isPodcastsLoading = MutableStateFlow(false)
    val isPodcastsLoading: StateFlow<Boolean> = _isPodcastsLoading.asStateFlow()

    private val _isSubscriptionsLoading = MutableStateFlow(false)
    val isSubscriptionsLoading: StateFlow<Boolean> = _isSubscriptionsLoading.asStateFlow()

    private val _hasSyncedOnlineOnce = MutableStateFlow(false)
    val hasSyncedOnlineOnce: StateFlow<Boolean> = _hasSyncedOnlineOnce.asStateFlow()

    val isCatalogLoading: StateFlow<Boolean> = repository.isReady
        .map { !it }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = !repository.isReady.value
        )

    private val albumArtLruCache = android.util.LruCache<Long, Uri>(512)
    private val artistArtLruCache = android.util.LruCache<Long, Uri>(512)
    private val _userImageUri = MutableStateFlow<Uri?>(null)
    private val _userName = MutableStateFlow("")
    val userImageUri: StateFlow<Uri?> = _userImageUri.asStateFlow()
    val userName: StateFlow<String> = _userName.asStateFlow()

    private val _importState = MutableStateFlow<PlaylistImportResult>(PlaylistImportResult.Idle)
    val importState: StateFlow<PlaylistImportResult> = _importState.asStateFlow()

    val showFoldersOption: StateFlow<Boolean> = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.onlineFolderNavEnabledFlow
    ) { mode, folderNavEnabled ->
        mode == AppMode.OFFLINE || folderNavEnabled
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val catalog: StateFlow<com.soundly.data.model.LibraryCatalog> = repository.libraryCatalogFlow

    // En memoria para que el filtro responda al momento; el disco solo lo recuerda entre sesiones.
    private val _selectedFilter = MutableStateFlow<LibraryFilter?>(null)
    val selectedFilter: StateFlow<LibraryFilter?> = _selectedFilter.asStateFlow()
    private var filterChosen = false

    private val _layout = MutableStateFlow(LibraryLayout.GRID)
    val layout: StateFlow<LibraryLayout> = _layout.asStateFlow()
    private var layoutChosen = false

    val favoriteFolderPaths: StateFlow<Set<String>> =
        com.soundly.feature.library.LibraryUiPreferences.favoriteFoldersFlow(context).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val pinnedPlaylistIds: StateFlow<Set<String>> =
        BibliotecaUiPreferences.pinnedIdsFlow(context, "playlist").stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val pinnedAlbumIds: StateFlow<Set<String>> =
        BibliotecaUiPreferences.pinnedIdsFlow(context, "album").stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val pinnedArtistIds: StateFlow<Set<String>> =
        BibliotecaUiPreferences.pinnedIdsFlow(context, "artist").stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val pinnedFolderPaths: StateFlow<Set<String>> =
        BibliotecaUiPreferences.pinnedIdsFlow(context, "folder").stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val ytMusicPlaylists: StateFlow<ImmutableList<Playlist>> = repository.cloudPlaylistsFlow
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    private var playlistsJob: Job? = null
    private var podcastsJob: Job? = null
    @Volatile private var playlistsLoadToken = 0L
    @Volatile private var podcastsLoadToken = 0L

    private val combinedCloudPlaylistsFlow: Flow<List<Playlist>> = combine(
        ytMusicPlaylists,
        spotifyImportManager.importedCloudPlaylists
    ) { ytList, recentlyImported ->
        val ytFiltered = ytList.filter { !it.isAutoGenerated || it.isLikesPlaylist }
        (recentlyImported + ytFiltered).distinctBy { it.id.removePrefix("VL") }
    }

    val partitionedPlaylists: StateFlow<PartitionedBibliotecaPlaylists> =
        combine(
            repository.playlistsFlow,
            combinedCloudPlaylistsFlow,
            localCloudPlaylistStore.playlistsFlow,
            pinnedPlaylistIds,
            repository.playlistVisibilityFlow,
            appMode,
        ) { args ->
            @Suppress("UNCHECKED_CAST")
            val localList = args[0] as List<Playlist>
            @Suppress("UNCHECKED_CAST")
            val cloudsOnly = args[1] as List<Playlist>
            @Suppress("UNCHECKED_CAST")
            val importedLocalList = args[2] as List<com.soundly.data.spotify.LocalCloudPlaylist>
            @Suppress("UNCHECKED_CAST")
            val pinned = args[3] as Set<String>
            val visibility = args[4] as com.soundly.data.repository.PlaylistVisibility
            val mode = args[5] as AppMode

            partitionBibliotecaPlaylists(
                localList = localList,
                cloudList = cloudsOnly,
                importedCloudList = importedLocalList.map { it.toDomainPlaylist() },
                showOffline = visibility.showOffline,
                showOnline = visibility.showOnline,
                pinnedIds = pinned,
                // En Modo Online evitamos duplicar "Me gusta" en la fila horizontal; en Biblioteca local conservamos ambas separadas.
                preferRemoteLikesInLocal = mode == AppMode.ONLINE,
            )
        }.flowOn(Dispatchers.Default)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PartitionedBibliotecaPlaylists()
            )

    val playlists: StateFlow<ImmutableList<Playlist>> = combine(
        partitionedPlaylists,
        pinnedPlaylistIds,
        cacheDownloads.downloadedContent,
    ) { partitioned, pinned, downloaded ->
        val downloadsEntry = downloaded.firstOrNull {
            it.key == CacheDownloadRepository.SINGLE_DOWNLOADS_KEY && it.songCount > 0
        }
        val autoDownloadsPlaylist = downloadsEntry?.let { entry ->
            Playlist(
                id = CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID,
                name = context.getString(com.soundly.R.string.downloads_playlist_title),
                songCount = entry.songCount,
                isAutoGenerated = true,
                artworkUri = entry.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse),
                updatedAt = entry.downloadedAt,
            )
        }
        val combined = buildList {
            if (autoDownloadsPlaylist != null) add(autoDownloadsPlaylist)
            addAll(partitioned.localPlaylists)
            addAll(partitioned.remotePlaylists)
        }
        combined
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<Playlist> { it.id in pinned }
                    .thenByDescending { it.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID }
                    .thenByDescending { it.updatedAt }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
            .toImmutableList()
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = persistentListOf()
        )

    private val pinnedAlbumLongIds: Flow<Set<Long>> = pinnedAlbumIds
        .map { set -> set.mapNotNullTo(HashSet(set.size)) { it.toLongOrNull() } }
        .distinctUntilChanged()

    private val pinnedArtistLongIds: Flow<Set<Long>> = pinnedArtistIds
        .map { set -> set.mapNotNullTo(HashSet(set.size)) { it.toLongOrNull() } }
        .distinctUntilChanged()

    val favoriteAlbums: StateFlow<ImmutableList<Album>> =
        combine(
            catalog.map { it.albums }.distinctUntilChanged(),
            repository.favoriteAlbumIdsFlow,
            pinnedAlbumLongIds
        ) { allAlbums, favoriteIds, pinned ->
            allAlbums
                .filter { it.id in favoriteIds }
                .sortedWith(
                    compareByDescending<Album> { it.id in pinned }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                )
                .toImmutableList()
        }.flowOn(Dispatchers.Default)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = persistentListOf()
            )

    val favoriteArtists: StateFlow<ImmutableList<Artist>> =
        combine(
            catalog.map { it.artists }.distinctUntilChanged(),
            repository.favoriteArtistIdsFlow,
            pinnedArtistLongIds
        ) { allArtists, favoriteIds, pinned ->
            allArtists
                .filter { it.id in favoriteIds }
                .sortedWith(
                    compareByDescending<Artist> { it.id in pinned }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                )
                .toImmutableList()
        }.flowOn(Dispatchers.Default)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = persistentListOf()
            )

    val folders: StateFlow<ImmutableList<FolderSummary>> =
        combine(
            catalog.map { it.folders }.distinctUntilChanged(),
            pinnedFolderPaths
        ) { allFolders, pinned ->
            allFolders.sortedWith(
                compareByDescending<FolderSummary> { it.path in pinned }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
                .toImmutableList()
        }.flowOn(Dispatchers.Default)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = persistentListOf()
            )

    private val pins: Flow<LibraryPins> = combine(
        pinnedPlaylistIds,
        pinnedAlbumIds,
        pinnedArtistIds,
        pinnedFolderPaths,
    ) { playlistIds, albumIds, artistIds, folderPaths ->
        LibraryPins(playlistIds, albumIds, artistIds, folderPaths)
    }

    /** Biblioteca del dispositivo lista para pintar: el reparto por secciones no pasa por el hilo principal. */
    val offlineLibrary: StateFlow<OfflineLibraryUi> = combine(
        partitionedPlaylists,
        combine(favoriteAlbums, favoriteArtists) { albums, artists -> albums to artists },
        folders,
        favoriteFolderPaths,
        pins,
    ) { partitioned, (albums, artists), folderList, favoritePaths, pinned ->
        buildOfflineLibrary(
            playlists = partitioned,
            albums = albums,
            artists = artists,
            folders = folderList,
            favoriteFolderPaths = favoritePaths,
            pins = pinned,
            albumArtwork = ::getAlbumArtUri,
            artistArtwork = ::getArtistArtUri,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OfflineLibraryUi())

    private val cloudLikes = MutableStateFlow<CloudLikes?>(null)

    /** «Me gusta» de la más reciente a la más antigua: online, en el orden de la cuenta de YouTube Music. */
    private val likedSongs: Flow<List<Song>> = combine(
        repository.getSongsForPlaylist(MusicRepository.LIKED_SONGS_PLAYLIST_ID),
        cloudLikes,
        cloudRepository.likedVideoIdsFlow,
        userSettingsRepository.activeCloudAccountIdFlow,
        appMode,
    ) { known, likes, likedIds, accountId, mode ->
        if (mode == AppMode.ONLINE && likes != null && likes.accountId == accountId) {
            mergeCloudLikes(likes, known, likedIds)
        } else {
            known.newestFirst()
        }
    }.flowOn(Dispatchers.Default)

    /** Canciones y artistas de la tarjeta de «Me gusta», la misma en los dos modos. */
    val likedPreview: StateFlow<LikedPreview> = likedSongs
        .map(::buildLikedPreview)
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LikedPreview())

    /** Cola para reproducir «Me gusta» desde [song], en el mismo orden en que se enseña. */
    suspend fun likedQueue(song: Song): List<Song> {
        val liked = likedSongs.first()
        return if (liked.any { it.id == song.id }) liked else listOf(song) + liked
    }

    val onlineLibrary: StateFlow<OnlineLibraryUi> = combine(
        playlists,
        downloadedContent,
        folders,
        subscriptions,
        pins,
    ) { playlistList, downloaded, folderList, artists, pinned ->
        buildOnlineLibrary(playlistList, downloaded, folderList, artists, pinned)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OnlineLibraryUi())

    init {
        viewModelScope.launch {
            val savedFilter = BibliotecaUiPreferences.selectedFilterFlow(context).first()
            if (!filterChosen) _selectedFilter.value = savedFilter
            val savedLayout = BibliotecaUiPreferences.layoutFlow(context).first()
            if (!layoutChosen) _layout.value = savedLayout
        }
        viewModelScope.launch(Dispatchers.IO) {
            val (name, uri, _) = ProfilePreferences.getProfileFlow(context).first()
            _userName.value = name
            _userImageUri.value = uri
        }
        viewModelScope.launch {
            combine(
                userSettingsRepository.appModeFlow,
                userSettingsRepository.youtubeCookiesFlow
            ) { mode, cookies -> mode to cookies }
                .distinctUntilChanged()
                .collectLatest { (mode, cookies) ->
                    if (cookies.isNullOrBlank()) {
                        playlistsJob?.cancel()
                        podcastsJob?.cancel()
                        repository.clearCloudPlaylists()
                        cloudLikes.value = null
                        _podcastItems.value = persistentListOf()
                        _hasSyncedOnlineOnce.value = true
                    } else if (mode == AppMode.ONLINE) {
                        withContext(Dispatchers.IO) {
                            cloudRepository.updateCookies(cookies)
                        }
                        loadYtMusicPlaylists(forceRefresh = true)
                        loadPodcasts(forceRefresh = true)
                        launch(Dispatchers.IO) {
                            _isSubscriptionsLoading.value = true
                            try {
                                runCatching { subscriptionRepository.refresh() }
                            } finally {
                                _isSubscriptionsLoading.value = false
                            }
                        }
                        _hasSyncedOnlineOnce.value = true
                    } else {
                        _hasSyncedOnlineOnce.value = true
                    }
                }
        }
        viewModelScope.launch {
            spotifyImportManager.events.collect { event ->
                if (event is SpotifyImportEvent.Completed && !event.savedLocally) {
                    loadYtMusicPlaylists(forceRefresh = true)
                }
            }
        }
    }

    /** Sección «Podcasts» de la Biblioteca en Modo Online (exclusivamente podcasts guardados del usuario). */
    fun loadPodcasts(forceRefresh: Boolean = false) {
        if (!forceRefresh && _podcastItems.value.isNotEmpty()) return
        val token = ++podcastsLoadToken
        _isPodcastsLoading.value = true
        podcastsJob?.cancel()
        podcastsJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                _podcastItems.value = try {
                    cloudRepository.getUserPodcasts().toImmutableList()
                } finally {
                    if (podcastsLoadToken == token) {
                        _isPodcastsLoading.value = false
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("BibliotecaViewModel", "Error cargando podcasts del usuario: ${e.message}")
            }
        }
    }

    fun loadYtMusicPlaylists(forceRefresh: Boolean = false) {
        val token = ++playlistsLoadToken
        _isPlaylistsLoading.value = true
        playlistsJob?.cancel()
        playlistsJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val cookies = userSettingsRepository.youtubeCookiesFlow.first()
                if (!cookies.isNullOrEmpty()) {
                    cloudRepository.updateCookies(cookies)
                }
                // Ejecutamos el índice de "Me gusta" y la carga de playlists en paralelo
                // para eliminar la espera secuencial manteniendo el conteo real.
                val cloudPlaylists = try {
                    coroutineScope {
                        val likedDeferred = async(Dispatchers.IO) {
                            runCatching { cloudRepository.refreshLikedVideoIds(forceRefresh) }
                            loadCloudLikes()
                        }
                        val fetched = cloudRepository.getUserPlaylists(forceRefresh)
                        likedDeferred.await()
                        val likedCount = cloudRepository.likedVideoIdsFlow.value.size
                        if (likedCount > 0) {
                            fetched.map { pl ->
                                if (pl.id == "VLLM" || pl.id == "LM") pl.copy(songCount = likedCount) else pl
                            }
                        } else {
                            fetched
                        }
                    }
                } finally {
                    if (playlistsLoadToken == token) {
                        _isPlaylistsLoading.value = false
                    }
                }
                val mapped = cloudPlaylists.map { cp ->
                    Playlist(
                        id = cp.id,
                        name = cp.title,
                        songCount = cp.songCount,
                        isAutoGenerated = !cp.isUserCreated,
                        artworkUri = if (cp.thumbnailUrl.isNotBlank()) Uri.parse(cp.thumbnailUrl) else null,
                        showOnHome = false
                    )
                }
                val fetchedNormIds = mapped.mapTo(HashSet(mapped.size)) { it.id.removePrefix("VL") }
                spotifyImportManager.markCloudPlaylistSettled(fetchedNormIds)
                val activeAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
                repository.publishCloudPlaylists(mapped, activeAccountId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("BibliotecaViewModel", "Error loading YT Music playlists: ${e.message}", e)
            }
        }
    }

    /** El índice de «Me gusta» acaba de descargar esta lista: aquí sale de la caché, sin otra petición. */
    private suspend fun loadCloudLikes() {
        val likedIds = cloudRepository.likedVideoIdsFlow.value
        if (likedIds.isEmpty()) return
        val songs = try {
            cloudRepository.getPlaylistDetail("VLLM", "", "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("BibliotecaViewModel", "Sin canciones de «Me gusta»: ${e.message}")
            return
        }
        if (songs.isEmpty()) return
        cloudLikes.value = CloudLikes(
            accountId = userSettingsRepository.activeCloudAccountIdFlow.first(),
            songs = songs.map { it.toAppSong() },
            syncedIds = likedIds,
        )
    }

    suspend fun refresh() = coroutineScope {
        val localJob = async(Dispatchers.IO) {
            runCatching { repository.refreshLibrarySongs() }
        }
        val mode = appMode.value
        val cookies = userSettingsRepository.youtubeCookiesFlow.first()
        if (mode == AppMode.ONLINE && !cookies.isNullOrEmpty()) {
            withContext(Dispatchers.IO) {
                cloudRepository.updateCookies(cookies)
            }
            loadYtMusicPlaylists(forceRefresh = true)
            loadPodcasts(forceRefresh = true)
            val subsJob = async(Dispatchers.IO) {
                _isSubscriptionsLoading.value = true
                try {
                    runCatching { subscriptionRepository.refresh() }
                } finally {
                    _isSubscriptionsLoading.value = false
                }
            }
            withTimeoutOrNull(18_000L) {
                localJob.await()
                playlistsJob?.join()
                podcastsJob?.join()
                subsJob.await()
            }
        } else {
            withTimeoutOrNull(10_000L) {
                localJob.await()
            }
        }
    }

    fun setSelectedFilter(filter: LibraryFilter?) {
        filterChosen = true
        _selectedFilter.value = filter
        viewModelScope.launch {
            BibliotecaUiPreferences.setSelectedFilter(context, filter)
        }
    }

    fun setLayout(layout: LibraryLayout) {
        layoutChosen = true
        _layout.value = layout
        viewModelScope.launch {
            BibliotecaUiPreferences.setLayout(context, layout)
        }
    }

    suspend fun createPlaylist(
        name: String,
        artworkSourceUri: Uri?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            repository.createPlaylist(
                name = name,
                artworkSourceUri = artworkSourceUri
            )
        }.onSuccess {
            if (isYouTubeSignedIn.value) {
                loadYtMusicPlaylists(forceRefresh = true)
            }
        }
    }

    /**
     * Crea una playlist **siempre en YouTube Music** (botón «Nueva lista» del modo Online,
     * "Guardada en YouTube Music"). Si no hay sesión, cae a la creación local para no dejar
     * al usuario sin su lista.
     */
    suspend fun createPlaylistOnYouTube(
        name: String,
        artworkSourceUri: Uri?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            repository.createPlaylist(
                name = name,
                artworkSourceUri = artworkSourceUri,
                forceOnline = true
            )
        }.onSuccess {
            if (isYouTubeSignedIn.value) {
                loadYtMusicPlaylists(forceRefresh = true)
            }
        }
    }

    suspend fun createPlaylistWithSongs(
        name: String,
        artworkSourceUri: Uri?,
        songIds: List<Long>
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            repository.createPlaylistWithSongs(name, artworkSourceUri, songIds)
        }
    }

    fun importPlaylist(uri: Uri) {
        viewModelScope.launch {
            _importState.value = PlaylistImportResult.Loading
            val result = importService.importPlaylist(uri, catalog.value.songs)
            result.onSuccess { imported ->
                _importState.value = PlaylistImportResult.Success(imported)
            }.onFailure { error ->
                _importState.value = PlaylistImportResult.Error(error.message ?: "Error al importar")
            }
        }
    }

    fun clearImportState() {
        _importState.value = PlaylistImportResult.Idle
    }

    /**
     * Inicia la transferencia de Spotify en segundo plano (con notificación y tarjeta de carga).
     * @return `false` si el enlace no es válido.
     */
    fun startSpotifyImport(
        link: String,
        destination: SpotifyImportDestination,
        privacy: SpotifyImportPrivacy
    ): Boolean {
        val effectiveDestination = if (isYouTubeSignedIn.value) {
            destination
        } else {
            SpotifyImportDestination.SOUNDLY_ONLY
        }
        return spotifyImportManager.startImport(
            link = link,
            destination = effectiveDestination,
            privacy = privacy
        )
    }

    /** Inicia en segundo plano una o varias playlists leídas desde una cuenta conectada. */
    fun startPreparedPlaylistImports(
        payloads: List<com.soundly.data.importer.ImportedPlaylistPayload>,
        destination: SpotifyImportDestination,
        privacy: SpotifyImportPrivacy,
    ) {
        val effectiveDestination = if (isYouTubeSignedIn.value) {
            destination
        } else {
            SpotifyImportDestination.SOUNDLY_ONLY
        }
        payloads.forEach { payload ->
            spotifyImportManager.startPreparedImport(
                payload = payload,
                destination = effectiveDestination,
                privacy = privacy,
            )
        }
    }

    /** Crea una sesión interactiva de inicio de sesión y lectura de biblioteca para [provider]. */
    fun createProviderAccountSession(
        provider: com.soundly.data.importer.ImportProvider,
    ): com.soundly.data.importer.ProviderAccountSession =
        com.soundly.data.importer.ProviderAccountSession(
            provider = provider,
            isYouTubeSignedIn = isYouTubeSignedIn.value,
            cloudRepository = cloudRepository,
            scope = viewModelScope,
        )

    fun cancelSpotifyImport(importId: String) {
        spotifyImportManager.cancelImport(importId)
    }

    fun deletePlaylist(playlistId: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val deleted = repository.deletePlaylist(playlistId)
            if (deleted && playlistId in pinnedPlaylistIds.value) {
                BibliotecaUiPreferences.removePin(context, "playlist", playlistId)
            }
            onResult(deleted)
        }
    }

    suspend fun updatePlaylist(
        id: String,
        name: String,
        artworkSourceUri: Uri?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            repository.updatePlaylist(id, name, artworkSourceUri)
        }
    }

    fun togglePin(type: String, id: String) {
        viewModelScope.launch {
            BibliotecaUiPreferences.togglePin(context, type, id)
        }
    }

    fun toggleAlbumFavorite(albumId: Long) {
        viewModelScope.launch {
            repository.toggleAlbumFavorite(albumId)
            val idStr = albumId.toString()
            if (idStr in pinnedAlbumIds.value) {
                BibliotecaUiPreferences.removePin(context, "album", idStr)
            }
        }
    }

    fun toggleArtistFavorite(artistId: Long) {
        viewModelScope.launch {
            repository.toggleArtistFavorite(artistId)
            val idStr = artistId.toString()
            if (idStr in pinnedArtistIds.value) {
                BibliotecaUiPreferences.removePin(context, "artist", idStr)
            }
        }
    }

    fun togglePlaylistShowOnHome(playlistId: String) {
        viewModelScope.launch {
            repository.togglePlaylistShowOnHome(playlistId)
        }
    }

    fun getSongsForPlaylist(playlistId: String): Flow<List<Song>> {
        return repository.getSongsForPlaylist(playlistId).distinctUntilChanged()
    }

    fun getSongsForFolder(folderPath: String): Flow<List<Song>> {
        return catalog
            .map { cat -> cat.songsByFolderPath[folderPath].orEmpty() }
            .distinctUntilChanged()
    }

    fun toggleFavoriteFolder(folderPath: String) {
        viewModelScope.launch {
            com.soundly.feature.library.LibraryUiPreferences.toggleFavoriteFolder(context, folderPath)
            if (folderPath in pinnedFolderPaths.value) {
                BibliotecaUiPreferences.removePin(context, "folder", folderPath)
            }
        }
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return albumArtLruCache.get(albumId) ?: run {
            val uri = repository.getAlbumArtUri(albumId)
            albumArtLruCache.put(albumId, uri)
            uri
        }
    }

    fun getArtistArtUri(artistId: Long): Uri? {
        return artistArtLruCache.get(artistId) ?: run {
            val cat = catalog.value
            val uri = cat.artistsById[artistId]?.artworkUri
                ?: cat.artistPrimaryAlbumId[artistId]?.let(::getAlbumArtUri)
            if (uri != null) {
                artistArtLruCache.put(artistId, uri)
            }
            uri
        }
    }
}
