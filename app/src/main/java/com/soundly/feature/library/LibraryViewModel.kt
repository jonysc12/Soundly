package com.soundly.feature.library

import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.soundly.cloud.AlbumDetailUiState
import com.soundly.cloud.ArtistDetailUiState
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtistRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.service.PlaylistExportService
import com.soundly.data.service.PlaylistImportResult
import com.soundly.data.service.PlaylistImportService
import com.soundly.debug.perfTrace
import com.soundly.player.ArtistUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject

data class LibrarySnapshot(
    val songs: ImmutableList<Song> = persistentListOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val artists: ImmutableList<Artist> = persistentListOf(),
    val songsByAlbumId: Map<Long, List<Song>> = emptyMap(),
    val songsByArtistId: Map<Long, List<Song>> = emptyMap(),
    val artistPrimaryAlbumId: Map<Long, Long> = emptyMap(),
    val artistsById: Map<Long, Artist> = emptyMap()
)

sealed class PlaylistExportResult {
    object Idle : PlaylistExportResult()
    object Loading : PlaylistExportResult()
    object Success : PlaylistExportResult()
    data class Error(val message: String) : PlaylistExportResult()
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val artistRepository: ArtistRepository,
    private val importService: PlaylistImportService,
    private val exportService: PlaylistExportService,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _importState = MutableStateFlow<PlaylistImportResult>(PlaylistImportResult.Idle)
    val importState: StateFlow<PlaylistImportResult> = _importState.asStateFlow()

    private val _exportState = MutableStateFlow<PlaylistExportResult>(PlaylistExportResult.Idle)
    val exportState: StateFlow<PlaylistExportResult> = _exportState.asStateFlow()

    private val _librarySnapshot = repository.libraryCatalogFlow
        .map { catalog ->
            LibrarySnapshot(
                songs = catalog.songs.toImmutableList(),
                albums = catalog.albums.toImmutableList(),
                artists = catalog.artists.toImmutableList(),
                songsByAlbumId = catalog.songsByAlbumId,
                songsByArtistId = catalog.songsByArtistId,
                artistPrimaryAlbumId = catalog.artistPrimaryAlbumId,
                artistsById = catalog.artistsById
            )
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibrarySnapshot()
        )

    val songs: StateFlow<ImmutableList<Song>> = _librarySnapshot.map { it.songs }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val albums: StateFlow<ImmutableList<Album>> = _librarySnapshot.map { it.albums }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val artists: StateFlow<ImmutableList<Artist>> = _librarySnapshot.map { it.artists }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val artistPrimaryAlbumId: StateFlow<Map<Long, Long>> = _librarySnapshot.map { it.artistPrimaryAlbumId }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val albumArtLruCache = LruCache<Long, Uri>(512)
    private val artistArtLruCache = LruCache<Long, Uri>(512)

    val songsSortOption: StateFlow<LibrarySortOption> =
        LibraryUiPreferences.songsSortFlow(context).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibrarySortOption.TitleAsc
        )

    val albumsSortOption: StateFlow<LibrarySortOption> =
        LibraryUiPreferences.albumsSortFlow(context).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibrarySortOption.TitleAsc
        )

    val artistsLayoutMode: StateFlow<ArtistsLayoutMode> =
        LibraryUiPreferences.artistsLayoutFlow(context).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ArtistsLayoutMode.Grid
        )

    val librarySongs: Flow<PagingData<Song>> =
        songsSortOption.flatMapLatest { sortOption ->
            repository.getSongsPaged(sortOption)
        }.cachedIn(viewModelScope)

    val libraryAlbums: Flow<PagingData<Album>> =
        repository.getAlbumsPaged().cachedIn(viewModelScope)

    val libraryArtists: Flow<PagingData<Artist>> =
        repository.getArtistsPaged().cachedIn(viewModelScope)

    val favoriteSongIds: StateFlow<Set<Long>> = repository.favoriteSongIdsFlow
    val favoriteAlbumIds: StateFlow<Set<Long>> = repository.favoriteAlbumIdsFlow
    val favoriteArtistIds: StateFlow<Set<Long>> = repository.favoriteArtistIdsFlow
    val userPlaylists: StateFlow<ImmutableList<Playlist>> = repository.userPlaylistsFlow
        .map { it.toImmutableList() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = persistentListOf()
        )
    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> =
        repository.playlistMembershipBySongFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyMap()
        )
    val appMode: StateFlow<AppMode> = userSettingsRepository.appModeFlow

    private val _currentArtistInfo = MutableStateFlow(ArtistUiState())
    val currentArtistInfo: StateFlow<ArtistUiState> = _currentArtistInfo.asStateFlow()
    private var artistInfoJob: Job? = null
    private var requestedArtistName: String? = null
    private var cloudPrefetchJob: Job? = null

    fun fetchArtistInfo(artistName: String) {
        if (artistName.isBlank()) return
        if (requestedArtistName == artistName &&
            (_currentArtistInfo.value.isLoading || _currentArtistInfo.value.name.equals(artistName, ignoreCase = true))
        ) return
        requestedArtistName = artistName
        artistInfoJob?.cancel()
        artistInfoJob = viewModelScope.launch(Dispatchers.IO) {
            _currentArtistInfo.value = ArtistUiState(isLoading = true)
            try {
                val info = artistRepository.getArtistInfo(artistName)
                if (info != null) {
                    _currentArtistInfo.value = ArtistUiState(
                        name = info.name,
                        description = info.bio.ifBlank { "Sin biografía disponible" },
                        imageUrl = info.imageUrl ?: ""
                    )
                } else {
                    _currentArtistInfo.value = _currentArtistInfo.value.copy(isLoading = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _currentArtistInfo.value = _currentArtistInfo.value.copy(isLoading = false)
            }
        }
    }

    val albumsPlaybackQueue: StateFlow<ImmutableList<Song>> =
        combine(
            repository.libraryCatalogFlow,
            albumsSortOption
        ) { catalog, sortOption ->
            catalog to sortOption
        }.mapLatest { (catalog, sortOption) ->
            withContext(Dispatchers.Default) {
                buildAlbumsPlaybackQueueInternal(catalog.albums, catalog.songsByAlbumId, sortOption).toImmutableList()
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = persistentListOf()
        )

    suspend fun getSortedSongsSnapshot(sortOption: LibrarySortOption = songsSortOption.value): List<Song> =
        withContext(Dispatchers.Default) {
            sortSongsForDisplay(repository.libraryCatalogFlow.value.songs, sortOption)
        }

    suspend fun getAlbumsPlaybackQueueSnapshot(sortOption: LibrarySortOption = albumsSortOption.value): List<Song> =
        withContext(Dispatchers.Default) {
            val catalog = repository.libraryCatalogFlow.value
            buildAlbumsPlaybackQueueInternal(catalog.albums, catalog.songsByAlbumId, sortOption)
        }

    private fun buildAlbumsPlaybackQueueInternal(
        albums: List<Album>,
        songsByAlbumId: Map<Long, List<Song>>,
        sortOption: LibrarySortOption
    ): List<Song> = perfTrace("LibraryViewModel.buildAlbumsPlaybackQueue") {
        val sortedAlbums = sortAlbumsForDisplay(albums, songsByAlbumId, sortOption)
        val seen = HashSet<Long>()
        val result = ArrayList<Song>()
        for (album in sortedAlbums) {
            val albumSongs = songsByAlbumId[album.id] ?: continue
            for (song in albumSongs) {
                if (seen.add(song.id)) result.add(song)
            }
        }
        result
    }

    fun loadLibraryData() {
        viewModelScope.launch {
            repository.ensureLibrarySongsLoaded()
        }
    }

    fun refreshLibraryData() {
        viewModelScope.launch {
            repository.refreshLibrarySongs()
        }
    }

    fun loadSongs() {
        loadLibraryData()
    }

    fun loadAlbums() {
        loadLibraryData()
    }

    fun loadArtists() {
        loadLibraryData()
    }

    fun getSongsForAlbum(albumId: Long): Flow<List<Song>> {
        return repository.libraryCatalogFlow
            .map { it.songsByAlbumId[albumId].orEmpty() }
            .distinctUntilChanged()
    }

    fun getSongsForArtist(artistId: Long): Flow<List<Song>> {
        return repository.libraryCatalogFlow
            .map { it.songsByArtistId[artistId].orEmpty() }
            .distinctUntilChanged()
    }

    fun getSongsForPlaylist(playlistId: String): Flow<List<Song>> {
        return if (playlistId == MusicRepository.TOP_MONTH_RECAP_ID) {
            val calendar = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            repository.observeTopSongsInRange(calendar.timeInMillis, 50).distinctUntilChanged()
        } else {
            repository.getSongsForPlaylist(playlistId).distinctUntilChanged()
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
            val catalog = repository.libraryCatalogFlow.value
            val uri = catalog.artistsById[artistId]?.artworkUri
                ?: catalog.artistPrimaryAlbumId[artistId]?.let(::getAlbumArtUri)
            if (uri != null) {
                artistArtLruCache.put(artistId, uri)
            }
            uri
        }
    }

    fun setSongsSort(option: LibrarySortOption) {
        viewModelScope.launch(Dispatchers.IO) {
            LibraryUiPreferences.setSongsSort(context, option)
        }
    }

    fun setAlbumsSort(option: LibrarySortOption) {
        viewModelScope.launch(Dispatchers.IO) {
            LibraryUiPreferences.setAlbumsSort(context, option)
        }
    }

    fun toggleArtistsLayout() {
        viewModelScope.launch(Dispatchers.IO) {
            val next = when (artistsLayoutMode.value) {
                ArtistsLayoutMode.Grid -> ArtistsLayoutMode.List
                ArtistsLayoutMode.List -> ArtistsLayoutMode.Grid
            }
            LibraryUiPreferences.setArtistsLayout(context, next)
        }
    }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch {
            repository.toggleSongFavorite(songId)
        }
    }

    fun addSongToPlaylist(
        playlistId: String,
        songId: Long
    ) {
        viewModelScope.launch {
            repository.addSongToPlaylist(playlistId, songId)
        }
    }

    fun addSongsToPlaylist(
        playlistId: String,
        songIds: List<Long>
    ) {
        if (songIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            songIds.forEach { songId ->
                repository.addSongToPlaylist(playlistId, songId)
            }
        }
    }

    fun removeSongFromPlaylist(
        playlistId: String,
        songId: Long
    ) {
        viewModelScope.launch {
            repository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun hideSong(songId: Long) {
        viewModelScope.launch {
            repository.hideSong(songId)
        }
    }

    fun toggleAlbumFavorite(albumId: Long) {
        viewModelScope.launch {
            repository.toggleAlbumFavorite(albumId)
        }
    }

    fun toggleArtistFavorite(artistId: Long) {
        viewModelScope.launch {
            repository.toggleArtistFavorite(artistId)
        }
    }

    fun togglePlaylistShowOnHome(playlistId: String) {
        viewModelScope.launch {
            repository.togglePlaylistShowOnHome(playlistId)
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

    suspend fun createPlaylist(
        name: String,
        artworkSourceUri: Uri?
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            repository.createPlaylist(
                name = name,
                artworkSourceUri = artworkSourceUri
            )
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
            val catalog = repository.libraryCatalogFlow.value
            val result = importService.importPlaylist(uri, catalog.songs)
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

    fun exportPlaylist(uri: Uri, songs: List<Song>, format: String) {
        viewModelScope.launch {
            _exportState.value = PlaylistExportResult.Loading
            exportService.exportPlaylist(uri, songs, format)
                .onSuccess {
                    _exportState.value = PlaylistExportResult.Success
                }
                .onFailure { error ->
                    _exportState.value = PlaylistExportResult.Error(error.message ?: "Error al exportar")
                }
        }
    }

    fun clearExportState() {
        _exportState.value = PlaylistExportResult.Idle
    }

    internal fun sortSongsForDisplay(
        songs: List<Song>,
        sortOption: LibrarySortOption
    ): List<Song> {
        return when (sortOption) {
            LibrarySortOption.TitleAsc -> songs.sortedWith(
                compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id }
            )

            LibrarySortOption.TitleDesc -> songs.sortedWith(
                compareByDescending<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenByDescending { it.id }
            )

            LibrarySortOption.DateAddedAsc -> songs.sortedWith(
                compareBy<Song> { it.dateAdded }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                    .thenBy { it.id }
            )

            LibrarySortOption.DateAddedDesc -> songs.sortedWith(
                compareByDescending<Song> { it.dateAdded }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                    .thenBy { it.id }
            )
        }
    }

    private fun sortAlbumsForDisplay(
        albums: List<Album>,
        songsByAlbum: Map<Long, List<Song>>,
        sortOption: LibrarySortOption
    ): List<Album> {
        return when (sortOption) {
            LibrarySortOption.TitleAsc -> albums.sortedWith(
                compareBy<Album, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id }
            )

            LibrarySortOption.TitleDesc -> albums.sortedWith(
                compareByDescending<Album, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenByDescending { it.id }
            )

            LibrarySortOption.DateAddedAsc,
            LibrarySortOption.DateAddedDesc -> {
                val maxDateByAlbum = HashMap<Long, Long>(albums.size)
                for (album in albums) {
                    var maxDate = 0L
                    val albumSongs = songsByAlbum[album.id]
                    if (albumSongs != null) {
                        for (s in albumSongs) {
                            if (s.dateAdded > maxDate) maxDate = s.dateAdded
                        }
                    }
                    maxDateByAlbum[album.id] = maxDate
                }
                if (sortOption == LibrarySortOption.DateAddedAsc) {
                    albums.sortedWith(
                        compareBy<Album> { maxDateByAlbum[it.id] ?: 0L }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                            .thenBy { it.id }
                    )
                } else {
                    albums.sortedWith(
                        compareByDescending<Album> { maxDateByAlbum[it.id] ?: 0L }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                            .thenBy { it.id }
                    )
                }
            }
        }
    }

    private fun scheduleCloudPrefetch(songs: List<com.soundly.cloud.Song>) {
        cloudPrefetchJob?.cancel()
        val targets = songs.take(4)
        if (targets.isEmpty()) return
        cloudPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            val semaphore = Semaphore(2)
            targets.forEach { song ->
                launch {
                    semaphore.withPermit {
                        runCatching { cloudRepository.resolveSingleUrl(song.videoUrl) }
                    }
                }
            }
        }
    }

    suspend fun getCloudArtistDetail(artist: com.soundly.cloud.Artist): ArtistDetailUiState? {
        return withContext(Dispatchers.IO) {
            cloudRepository.getArtistDetail(artist)
        }
    }

    suspend fun getCloudPlaylistDetail(id: String, title: String, uploader: String): List<com.soundly.cloud.Song> {
        val songs = withContext(Dispatchers.IO) {
            cloudRepository.getPlaylistDetail(id, title, uploader)
        }
        scheduleCloudPrefetch(songs)
        return songs
    }

    suspend fun getCloudAlbumDetail(id: String, title: String, uploader: String): AlbumDetailUiState {
        val detail = withContext(Dispatchers.IO) {
            cloudRepository.getAlbumDetail(id, title, uploader)
        }
        scheduleCloudPrefetch(detail.songs)
        return detail
    }
}
