package com.soundly.data.repository

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.soundly.data.datasource.MediaStoreDataSource
import com.soundly.feature.library.LibrarySortOption
import com.soundly.data.local.CloudTrackEntity
import com.soundly.data.local.FavoriteAlbumEntity
import com.soundly.data.local.FavoriteArtistEntity
import com.soundly.data.local.FavoriteSongEntity
import com.soundly.data.local.LibraryMetadataDao
import com.soundly.data.local.PlayEventEntity
import com.soundly.data.local.PlayHistoryEntity
import com.soundly.data.local.PlaylistEntity
import com.soundly.data.local.PlaylistSongEntity
import com.soundly.data.local.SongCacheDao
import com.soundly.data.local.SoundlyDatabase
import com.soundly.data.local.TasteSignalEntity
import com.soundly.data.local.mapper.toDomain
import com.soundly.data.local.mapper.toEntity
import com.soundly.data.network.runSuspendCatching
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.LibraryCatalog
import com.soundly.data.model.MusicScanFilters
import com.soundly.data.model.MusicScanReport
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.buildLibraryCatalog
import com.soundly.data.model.generateArtistId
import com.soundly.inicio.data.MediaScannerPreferences
import com.soundly.inicio.data.MediaScannerSettings
import com.soundly.cloud.CloudRepository
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.data.spotify.SpotifyImportDestination
import com.soundly.data.spotify.toDomainPlaylist
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicRepository @Inject constructor(
    private val mediaStore: MediaStoreDataSource,
    private val songCacheDao: SongCacheDao,
    private val libraryMetadataDao: LibraryMetadataDao,
    private val database: SoundlyDatabase,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val localCloudPlaylistStore: LocalCloudPlaylistStore,
    private val cloudSessionSync: CloudSessionSync,
    @ApplicationContext private val context: Context
) {
    private val librarySongs = MutableStateFlow<List<Song>>(emptyList())
    private val favoriteSongIds = MutableStateFlow<Set<Long>>(emptySet())
    private val favoriteAlbumIds = MutableStateFlow<Set<Long>>(emptySet())
    private val favoriteArtistIds = MutableStateFlow<Set<Long>>(emptySet())
    // Likes provenientes de YouTube Music, hasheados al mismo id que usa la UI
    // para las canciones cloud (videoId.hashCode().toLong()).
    private val cloudLikedHashIds = MutableStateFlow<Set<Long>>(emptySet())
    // Membresía remota: songId (hash) -> playlists de YouTube Music que lo contienen.
    private val cloudMembershipBySongHash = MutableStateFlow<Map<Long, Set<String>>>(emptyMap())
    private val playlistEntities = MutableStateFlow<List<PlaylistEntity>>(emptyList())
    private val playlistSongEntities = MutableStateFlow<List<PlaylistSongEntity>>(emptyList())
    private val cloudTracksMap = MutableStateFlow<Map<Long, CloudTrackEntity>>(emptyMap())
    private val playlists = MutableStateFlow<List<Playlist>>(emptyList())
    private val _cloudPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val cloudPlaylistsFlow: StateFlow<List<Playlist>> = _cloudPlaylists.asStateFlow()
    private val _deletedCloudPlaylistEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val deletedCloudPlaylistEvents: SharedFlow<String> = _deletedCloudPlaylistEvents.asSharedFlow()
    private val accountPlaylistSnapshots = MutableStateFlow<Map<String, List<Playlist>>>(emptyMap())
    private val playlistLoads = MutableStateFlow<Set<String>>(emptySet())
    val accountPlaylistLoading: StateFlow<Set<String>> = playlistLoads.asStateFlow()
    private val _lastScanReport = MutableStateFlow<MusicScanReport?>(null)
    val lastScanReport: StateFlow<MusicScanReport?> = _lastScanReport.asStateFlow()
    val librarySongsFlow: StateFlow<List<Song>> = librarySongs.asStateFlow()
    
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val activeProfileScopeFlow: StateFlow<String> = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.activeCloudAccountIdFlow
    ) { mode, activeAccountId ->
        ProfileScopeResolver.resolveActiveScope(mode, activeAccountId)
    }.distinctUntilChanged().stateIn(
        scope = repositoryScope,
        started = SharingStarted.Eagerly,
        initialValue = PROFILE_SCOPE_OFFLINE
    )

    private val isRemoteAccountActiveFlow: StateFlow<Boolean> = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.activeCloudAccountIdFlow
    ) { mode, activeAccountId ->
        ProfileScopeResolver.isRemoteAccountScope(mode, activeAccountId)
    }.distinctUntilChanged().stateIn(
        scope = repositoryScope,
        started = SharingStarted.Eagerly,
        initialValue = false
    )

    suspend fun currentProfileScope(): String {
        val mode = userSettingsRepository.appModeFlow.first()
        val activeAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
        return ProfileScopeResolver.resolveActiveScope(mode, activeAccountId)
    }

    val libraryCatalogFlow: StateFlow<LibraryCatalog> = librarySongsFlow
        .map { songs -> buildLibraryCatalog(songs) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = repositoryScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = buildLibraryCatalog(emptyList())
        )

    /**
     * Favoritos del perfil activo: biblioteca local del perfil ∪ likes de YouTube Music
     * únicamente cuando hay una sesión remota de cuenta YT activa.
     */
    val favoriteSongIdsFlow: StateFlow<Set<Long>> = combine(
        favoriteSongIds,
        cloudLikedHashIds,
        isRemoteAccountActiveFlow
    ) { local, cloud, isRemote ->
        if (!isRemote || cloud.isEmpty()) local else local + cloud
    }.stateIn(
        scope = repositoryScope,
        started = SharingStarted.Eagerly,
        initialValue = favoriteSongIds.value
    )
    val favoriteAlbumIdsFlow: StateFlow<Set<Long>> = favoriteAlbumIds.asStateFlow()
    val favoriteArtistIdsFlow: StateFlow<Set<Long>> = favoriteArtistIds.asStateFlow()
    val playlistsFlow: StateFlow<List<Playlist>> = playlists.asStateFlow()
    /**
     * Visibilidad de playlists según el modo elegido en [AppModeSelectionScreen]:
     *  - ONLINE + "Navegar carpetas" ON  → offline (locales) + online (YouTube Music)
     *  - ONLINE + "Navegar carpetas" OFF → solo online
     *  - OFFLINE + "Descargas online" ON → offline + online (ambas)
     *  - OFFLINE + "Descargas online" OFF → solo offline (locales)
     * Aplica también a las playlists autogeneradas de Soundly (son locales → offline).
     */
    val playlistVisibilityFlow: Flow<PlaylistVisibility> = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.onlineFolderNavEnabledFlow,
        userSettingsRepository.offlineDownloadsEnabledFlow,
        userSettingsRepository.youtubeCookiesFlow
    ) { mode, folderNavEnabled, downloadsEnabled, cookies ->
        val isGuest = cookies.isNullOrBlank()
        when (mode) {
            AppMode.ONLINE -> PlaylistVisibility(showOffline = folderNavEnabled || isGuest, showOnline = true)
            AppMode.OFFLINE -> PlaylistVisibility(showOffline = true, showOnline = downloadsEnabled)
            AppMode.UNDEFINED -> PlaylistVisibility(showOffline = true, showOnline = true)
        }
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val activeLocalCloudPlaylistsFlow = activeProfileScopeFlow.flatMapLatest { scope ->
        localCloudPlaylistStore.playlistsForProfile(scope)
    }

    val userPlaylistsFlow: StateFlow<List<Playlist>> = combine(
        playlistsFlow,
        _cloudPlaylists,
        activeLocalCloudPlaylistsFlow,
        playlistVisibilityFlow,
        isRemoteAccountActiveFlow
    ) { localPlaylists, cloudList, importedLocals, visibility, isRemote ->
        // Locales (incluye autogeneradas de Soundly del perfil activo): visibles según el modo.
        val locals = if (visibility.showOffline) localPlaylists else emptyList()
        val clouds = if (visibility.showOnline) {
            val yt = if (isRemote) cloudList.filter { !it.isAutoGenerated || it.isLikesPlaylist } else emptyList()
            val imported = importedLocals.map { it.toDomainPlaylist() }
            yt + imported
        } else emptyList()
        val visibleLocals = if (clouds.any { it.isLikesPlaylist }) {
            locals.filterNot { it.id == LIKED_SONGS_PLAYLIST_ID }
        } else locals
        (visibleLocals + clouds).distinctBy { it.id }
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = repositoryScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
    /**
     * Membresía canción -> playlists para el perfil activo.
     */
    val playlistMembershipBySongFlow: StateFlow<Map<Long, Set<String>>> = combine(
        playlistSongEntities.asStateFlow().map { entries ->
            entries.groupBy { it.songId }
                .mapValues { (_, songEntries) ->
                    songEntries.asSequence()
                        .map { it.playlistId }
                        .toSet()
                }
        },
        favoriteSongIdsFlow,
        cloudMembershipBySongHash,
        activeLocalCloudPlaylistsFlow,
        isRemoteAccountActiveFlow
    ) { localMembership, favoriteSongs, cloudMembership, localCloudPlaylists, isRemote ->
        val merged = localMembership.toMutableMap()
        favoriteSongs.forEach { songId ->
            val existing = merged[songId] ?: emptySet()
            merged[songId] = if (isRemote) {
                existing + LIKED_SONGS_PLAYLIST_ID + "VLLM" + "LM"
            } else {
                existing + LIKED_SONGS_PLAYLIST_ID
            }
        }
        if (isRemote) {
            cloudMembership.forEach { (songId, playlists) ->
                merged[songId] = (merged[songId] ?: emptySet()) + playlists
            }
        }
        localCloudPlaylists.forEach { lp ->
            lp.songs.forEach { cloudSong ->
                if (cloudSong.id.isNotBlank()) {
                    val key = cloudSong.id.hashCode().toLong()
                    merged[key] = (merged[key] ?: emptySet()) + lp.id
                }
            }
        }
        merged
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = repositoryScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    private val refreshMutex = Mutex()
    private val refreshScheduleLock = Any()
    private val cacheReadyDeferred = CompletableDeferred<Unit>()
    @Volatile
    private var cacheBootstrapDone = false
    @Volatile
    private var mediaStoreSyncDone = false
    @Volatile
    private var isClosed = false
    private var mediaStoreObserver: ContentObserver? = null
    private var pendingRefreshJob: Job? = null

    init {
        observeLocalCache()
        observeLibraryMetadata()
        registerMediaStoreObserver()
        observeCloudState()
        cloudSessionSync.ensureStarted()
        repositoryScope.launch {
            bootstrapFromLocalCache()
            ensureLikedSongsPlaylist(System.currentTimeMillis(), currentProfileScope())
            _isReady.value = true // La caché inicial está lista para la UI

            cloudSessionSync.syncedSession
                .filterNotNull()
                .distinctUntilChanged()
                .collectLatest { session ->
                    if (session.appMode == AppMode.ONLINE && !session.cookies.isNullOrEmpty()) {
                        val accountId = session.activeAccountId
                        coroutineScope {
                            // Playlists must not wait for the entire paginated likes library.
                            launch { runSuspendCatching { cloudRepository.refreshLikedVideoIds() } }
                            launch {
                                if (accountId != null) {
                                    refreshAccountPlaylists(accountId)
                                } else {
                                    runSuspendCatching {
                                        val remote = cloudRepository.getUserPlaylists(false)
                                        val playlists = remote.map { item ->
                                            Playlist(
                                                id = item.id,
                                                name = item.title,
                                                songCount = item.songCount,
                                                isAutoGenerated = !item.isUserCreated,
                                                artworkUri = item.thumbnailUrl.takeIf(String::isNotBlank)?.let(Uri::parse),
                                            )
                                        }
                                        publishCloudPlaylists(playlists, null)
                                    }
                                }
                            }
                        }
                    } else {
                        _cloudPlaylists.value = emptyList()
                    }
                }
        }
        repositoryScope.launch {
            // Retrasamos la sincronización pesada con MediaStore para liberar CPU al inicio
            delay(5000)
            refreshLibrarySongs(force = true)
        }
    }

    /** Loads only the selected session and tags the response before publishing it. */
    suspend fun refreshAccountPlaylists(profileId: String, forceRefresh: Boolean = false) {
        val cookies = userSettingsRepository.youtubeCookiesFlow.first()
        if (cookies.isNullOrBlank() || userSettingsRepository.activeCloudAccountIdFlow.first() != profileId) return
        playlistLoads.update { it + profileId }
        try {
            val remote = cloudRepository.getUserPlaylists(forceRefresh)
            currentCoroutineContext().ensureActive()
            if (userSettingsRepository.activeCloudAccountIdFlow.first() != profileId ||
                userSettingsRepository.youtubeCookiesFlow.first() != cookies) return
            val playlists = remote.map { item -> Playlist(
                id = item.id, name = item.title, songCount = item.songCount,
                isAutoGenerated = !item.isUserCreated,
                artworkUri = item.thumbnailUrl.takeIf(String::isNotBlank)?.let(Uri::parse),
            ) }
            publishCloudPlaylists(playlists, profileId)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("MusicRepository", "Could not refresh account playlists", error)
        } finally {
            playlistLoads.update { it - profileId }
        }
    }

    fun publishCloudPlaylists(playlists: List<Playlist>, profileId: String? = null) {
        val deduped = playlists.distinctBy { it.id.removePrefix("VL") }
        _cloudPlaylists.value = deduped
        if (profileId != null) {
            accountPlaylistSnapshots.update { it + (profileId to deduped) }
        }
    }

    fun clearCloudPlaylists() {
        _cloudPlaylists.value = emptyList()
    }

    fun isYouTubeUserPlaylistId(playlistId: String): Boolean {
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)) return false
        if (playlistId.startsWith(USER_PLAYLIST_ID_PREFIX) ||
            playlistId == LIKED_SONGS_PLAYLIST_ID ||
            playlistId == TOP_MONTH_RECAP_ID
        ) return false
        return playlistId.removePrefix("VL").startsWith("PL")
    }

    private suspend fun adjustCloudPlaylistSongCount(playlistId: String, delta: Int) {
        val normalizedId = playlistId.removePrefix("VL")
        _cloudPlaylists.update { list ->
            list.map { pl ->
                if (pl.id.removePrefix("VL") == normalizedId) {
                    pl.copy(songCount = (pl.songCount + delta).coerceAtLeast(0))
                } else pl
            }
        }
        val activeAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
        if (activeAccountId != null) {
            accountPlaylistSnapshots.update { snapshots ->
                val snapshot = snapshots[activeAccountId] ?: return@update snapshots
                snapshots + (
                    activeAccountId to snapshot.map { pl ->
                        if (pl.id.removePrefix("VL") == normalizedId) {
                            pl.copy(songCount = (pl.songCount + delta).coerceAtLeast(0))
                        } else pl
                    }
                )
            }
        }
    }

    suspend fun getSongs(): List<Song> = withContext(Dispatchers.IO) {
        mediaStore.getSongs()
    }

    suspend fun getSongsForLibrary(): List<Song> = withContext(Dispatchers.IO) {
        ensureLibrarySongsLoaded()
        librarySongs.value
    }

    suspend fun scanSongs(
        ignoreTempFolders: Boolean,
        ignoreShortAudios: Boolean,
        manuallyBlockedFolders: Set<String> = emptySet(),
        manuallyBlockedSongIds: Set<Long> = emptySet(),
        onDiscoveredBatch: suspend (List<String>) -> Unit
    ): MusicScanReport = withContext(Dispatchers.IO) {
        val imported = mutableListOf<Song>()
        val discoveredBatch = mutableListOf<String>()
        var blockedByTemp = 0
        var blockedByShort = 0
        var scannedCount = 0

        mediaStore.streamSongs { song ->
            scannedCount++
            discoveredBatch.add(song.title.ifBlank { "(Sin nombre)" })

            val blockedTemp = ignoreTempFolders && song.path.isTempFolderPath()
            val blockedShort = ignoreShortAudios && song.duration < MIN_AUDIO_DURATION_MS
            val blockedManualFolder = manuallyBlockedFolders.contains(song.folderPath())
            val blockedManualSong = manuallyBlockedSongIds.contains(song.id)
            val blocked = blockedTemp || blockedShort || blockedManualFolder || blockedManualSong

            if (blockedTemp) blockedByTemp++
            if (blockedShort) blockedByShort++
            if (!blocked) imported.add(song)

            if (discoveredBatch.size >= DISCOVERY_BATCH_SIZE) {
                val batch = discoveredBatch.toList()
                discoveredBatch.clear()
                onDiscoveredBatch(batch)
            }
        }

        if (discoveredBatch.isNotEmpty()) {
            onDiscoveredBatch(discoveredBatch.toList())
        }

        MediaScannerPreferences.saveSettings(
            context = context,
            settings = MediaScannerSettings(
                ignoreTempFolders = ignoreTempFolders,
                ignoreShortAudios = ignoreShortAudios,
                blockedFolders = manuallyBlockedFolders,
                blockedSongIds = manuallyBlockedSongIds
            )
        )

        refreshMutex.withLock {
            syncSongsIncrementally(imported)
            mediaStoreSyncDone = true
        }

        val report = MusicScanReport(
            scannedSongs = scannedCount,
            importedSongs = imported.size,
            blockedSongs = scannedCount - imported.size,
            blockedByTempFolders = blockedByTemp,
            blockedByShortDuration = blockedByShort,
            activeFilters = MusicScanFilters(
                ignoreTempFolders = ignoreTempFolders,
                ignoreShortAudios = ignoreShortAudios
            )
        )
        _lastScanReport.value = report
        report
    }

    suspend fun getCurrentScannerSettings(): MediaScannerSettings = withContext(Dispatchers.IO) {
        MediaScannerPreferences.getSettings(context)
    }

    suspend fun setScanConfirmed(confirmed: Boolean) = withContext(Dispatchers.IO) {
        MediaScannerPreferences.setScanConfirmed(context, confirmed)
    }

    suspend fun isScanConfirmed(): Boolean = withContext(Dispatchers.IO) {
        MediaScannerPreferences.isScanConfirmed(context)
    }

    suspend fun getAlbums(): List<Album> = withContext(Dispatchers.IO) {
        mediaStore.getAlbums()
    }

    suspend fun getArtists(): List<Artist> = withContext(Dispatchers.IO) {
        mediaStore.getArtists()
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return mediaStore.getAlbumArtUri(albumId)
    }

    fun getSongsPaged(sortOption: LibrarySortOption): Flow<PagingData<Song>> {
        return Pager(
            config = PagingConfig(
                pageSize = 50,
                enablePlaceholders = false,
                initialLoadSize = 100
            ),
            pagingSourceFactory = {
                when (sortOption) {
                    LibrarySortOption.TitleAsc -> songCacheDao.observeSongsPaged()
                    LibrarySortOption.TitleDesc -> songCacheDao.observeSongsPagedTitleDesc()
                    LibrarySortOption.DateAddedAsc -> songCacheDao.observeSongsPagedDateAddedAsc()
                    LibrarySortOption.DateAddedDesc -> songCacheDao.observeSongsPagedDateAddedDesc()
                }
            }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain() }
        }.flowOn(Dispatchers.Default)
    }

    fun getAlbumsPaged(): Flow<PagingData<Album>> {
        return Pager(
            config = PagingConfig(
                pageSize = 50,
                enablePlaceholders = false,
                initialLoadSize = 100
            ),
            pagingSourceFactory = { songCacheDao.observeAlbumsPaged() }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(mediaStore) }
        }.flowOn(Dispatchers.Default)
    }

    fun getArtistsPaged(): Flow<PagingData<Artist>> {
        return Pager(
            config = PagingConfig(
                pageSize = 50,
                enablePlaceholders = false,
                initialLoadSize = 100
            ),
            pagingSourceFactory = { songCacheDao.observeArtistsPaged() }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(mediaStore) }
        }.flowOn(Dispatchers.Default)
    }

    fun searchSongsPaged(query: String): Flow<PagingData<Song>> {
        val dbQuery = "%${query.trim().lowercase().replace(WHITESPACE_REGEX, "%")}%"
        return Pager(
            config = PagingConfig(pageSize = 50, enablePlaceholders = false),
            pagingSourceFactory = { songCacheDao.searchSongsPaged(dbQuery) }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain() }
        }.flowOn(Dispatchers.Default)
    }

    fun searchAlbumsPaged(query: String): Flow<PagingData<Album>> {
        val dbQuery = "%${query.trim().lowercase().replace(WHITESPACE_REGEX, "%")}%"
        return Pager(
            config = PagingConfig(pageSize = 50, enablePlaceholders = false),
            pagingSourceFactory = { songCacheDao.searchAlbumsPaged(dbQuery) }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(mediaStore) }
        }.flowOn(Dispatchers.Default)
    }

    fun searchArtistsPaged(query: String): Flow<PagingData<Artist>> {
        val dbQuery = "%${query.trim().lowercase().replace(WHITESPACE_REGEX, "%")}%"
        return Pager(
            config = PagingConfig(pageSize = 50, enablePlaceholders = false),
            pagingSourceFactory = { songCacheDao.searchArtistsPaged(dbQuery) }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain(mediaStore) }
        }.flowOn(Dispatchers.Default)
    }

    fun isSongFavorite(songId: Long): Boolean =
        favoriteSongIds.value.contains(songId) || cloudLikedHashIds.value.contains(songId)

    fun isAlbumFavorite(albumId: Long): Boolean = favoriteAlbumIds.value.contains(albumId)

    fun isArtistFavorite(artistId: Long): Boolean = favoriteArtistIds.value.contains(artistId)

    private fun findSongOrCloud(songId: Long): Song? =
        librarySongs.value.find { it.id == songId } ?: cloudTracksMap.value[songId]?.toDomain()

    /** Las que se conozcan de [ids], en el mismo orden. */
    fun songsByIds(ids: List<Long>): List<Song> = ids.mapNotNull(::findSongOrCloud)

    fun resolveSongForActions(title: String, artist: String): Song? =
        librarySongs.value.firstOrNull { it.title == title && it.artist == artist }
            ?: cloudTracksMap.value.values.firstOrNull { it.title == title && it.artist == artist }?.toDomain()

    private fun CloudTrackEntity.toDomain(): Song = Song(
        id = songId,
        title = title,
        artist = artist,
        artistId = generateArtistId(artist),
        album = album.ifBlank { "Soundly Cloud" },
        albumId = 0L,
        dateAdded = updatedAt,
        duration = durationMs,
        path = videoUrl.ifBlank { "https://www.youtube.com/watch?v=$videoId" },
        thumbnailUrl = thumbnailUrl.ifBlank { null },
    )

    private suspend fun persistCloudTrackIfApplicable(song: Song) {
        val looksRemote = song.path.startsWith("http") ||
            !song.thumbnailUrl.isNullOrBlank() ||
            cloudRepository.findVideoIdByHash(song.id) != null ||
            cloudRepository.getCachedSong(song.id.toString()) != null
        if (!looksRemote) return
        val videoId = extractYouTubeVideoId(song.id, song)
        val cached = cloudRepository.getCachedSong(videoId)
            ?: cloudRepository.getCachedSong(song.path)
        val now = System.currentTimeMillis()
        val resolvedUrl = if (videoId.isNotBlank() && videoId != song.id.toString()) {
            "https://www.youtube.com/watch?v=$videoId"
        } else {
            cached?.videoUrl?.takeIf { it.isNotBlank() }
                ?: song.path.takeIf { it.startsWith("http") }
                ?: ""
        }
        libraryMetadataDao.upsertCloudTrack(
            CloudTrackEntity(
                songId = song.id,
                videoId = videoId,
                title = song.title.ifBlank { cached?.title ?: "Track" },
                artist = song.artist.ifBlank { cached?.artist ?: "" },
                album = song.album.ifBlank { cached?.album ?: "Soundly Cloud" },
                durationMs = if (song.duration > 0L) song.duration else (cached?.durationSeconds ?: 0L) * 1000L,
                thumbnailUrl = song.thumbnailUrl?.takeIf { it.isNotBlank() } ?: cached?.thumbnailUrl.orEmpty(),
                videoUrl = resolvedUrl,
                updatedAt = now,
            )
        )
    }

    suspend fun upsertCloudTrackFromCloudSong(cloudSong: com.soundly.cloud.Song) = withContext(Dispatchers.IO) {
        if (cloudSong.id.isBlank()) return@withContext
        val songId = cloudSong.id.hashCode().toLong()
        libraryMetadataDao.upsertCloudTrack(
            CloudTrackEntity(
                songId = songId,
                videoId = cloudSong.id,
                title = cloudSong.title.ifBlank { "Track" },
                artist = cloudSong.artist,
                album = cloudSong.album.ifBlank { "Soundly Cloud" },
                durationMs = (cloudSong.durationSeconds * 1000L).coerceAtLeast(0L),
                thumbnailUrl = cloudSong.thumbnailUrl,
                videoUrl = cloudSong.videoUrl.ifBlank { "https://www.youtube.com/watch?v=${cloudSong.id}" },
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun toggleSongFavorite(songId: Long): Boolean = withContext(Dispatchers.IO) {
        val profileId = currentProfileScope()
        val isRemoteSession = isRemoteAccountActiveFlow.value
        android.util.Log.d("MusicRepository", "toggleSongFavorite called for songId=$songId profileId=$profileId")
        val song = findSongOrCloud(songId)
        val videoId = extractYouTubeVideoId(songId, song)
        val cachedCloud = cloudRepository.getCachedSong(videoId)
        if (song == null && cachedCloud != null) {
            upsertCloudTrackFromCloudSong(cachedCloud)
        } else if (song != null) {
            persistCloudTrackIfApplicable(song)
        }

        val isAlreadyLiked = libraryMetadataDao.isSongFavorite(profileId, songId) ||
            (isRemoteSession && cloudRepository.isSongLiked(videoId))
        val targetFavorite = !isAlreadyLiked

        val result = database.withTransaction {
            val now = System.currentTimeMillis()
            if (targetFavorite) {
                ensureLikedSongsPlaylist(now, profileId)
                if (!libraryMetadataDao.isSongFavorite(profileId, songId)) {
                    libraryMetadataDao.upsertFavoriteSong(
                        FavoriteSongEntity(profileId = profileId, songId = songId, createdAt = now)
                    )
                }
                android.util.Log.i("MusicRepository", "Song $songId added to favorite_songs ($profileId)")
            } else {
                libraryMetadataDao.deleteFavoriteSong(profileId, songId)
                android.util.Log.i("MusicRepository", "Song $songId removed from favorite_songs ($profileId)")
            }
            libraryMetadataDao.touchPlaylist(profileId, LIKED_SONGS_PLAYLIST_ID, now)
            targetFavorite
        }

        if (isRemoteSession) {
            runSuspendCatching {
                val cookies = cloudRepository.getCookies()
                if (!cookies.isNullOrEmpty()) {
                    android.util.Log.i("MusicRepository", "Syncing like to YouTube Music for videoId=$videoId, isFavorite=$result")
                    cloudRepository.likeSong(videoId, result)
                }
            }.onFailure { e ->
                android.util.Log.e("MusicRepository", "Error syncing like to YouTube Music: ${e.message}", e)
            }
        }

        result
    }

    suspend fun toggleAlbumFavorite(albumId: Long): Boolean = withContext(Dispatchers.IO) {
        val profileId = currentProfileScope()
        database.withTransaction {
            val isFavorite = libraryMetadataDao.isAlbumFavorite(profileId, albumId)
            if (isFavorite) {
                libraryMetadataDao.deleteFavoriteAlbum(profileId, albumId)
            } else {
                libraryMetadataDao.upsertFavoriteAlbum(
                    FavoriteAlbumEntity(
                        profileId = profileId,
                        albumId = albumId,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            !isFavorite
        }
    }

    suspend fun toggleArtistFavorite(artistId: Long): Boolean = withContext(Dispatchers.IO) {
        val profileId = currentProfileScope()
        database.withTransaction {
            val isFavorite = libraryMetadataDao.isArtistFavorite(profileId, artistId)
            if (isFavorite) {
                libraryMetadataDao.deleteFavoriteArtist(profileId, artistId)
            } else {
                libraryMetadataDao.upsertFavoriteArtist(
                    FavoriteArtistEntity(
                        profileId = profileId,
                        artistId = artistId,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            !isFavorite
        }
    }

    // --- PLAY HISTORY ---
    suspend fun recordSongPlay(songId: Long) = withContext(Dispatchers.IO) {
        findSongOrCloud(songId)?.let { persistCloudTrackIfApplicable(it) }
        recordSongPlayInternal(songId, currentProfileScope())
    }

    /** Registra la reproducción conservando metadatos de pistas Cloud para el perfil activo. */
    suspend fun recordSongPlay(song: Song) = withContext(Dispatchers.IO) {
        persistCloudTrackIfApplicable(song)
        recordSongPlayInternal(song.id, currentProfileScope())
    }

    private suspend fun recordSongPlayInternal(songId: Long, profileId: String) {
        database.withTransaction {
            val history = libraryMetadataDao.getPlayHistory(profileId, songId)
            val now = System.currentTimeMillis()

            if (history == null) {
                libraryMetadataDao.upsertPlayHistory(
                    PlayHistoryEntity(
                        profileId = profileId,
                        songId = songId,
                        lastPlayedAt = now,
                        playCount = 1
                    )
                )
            } else {
                libraryMetadataDao.upsertPlayHistory(
                    history.copy(lastPlayedAt = now, playCount = history.playCount + 1)
                )
            }

            libraryMetadataDao.insertPlayEvent(
                PlayEventEntity(profileId = profileId, songId = songId, timestamp = now)
            )
        }
    }

    /** Registra una señal implícita (completada / salto temprano) aislada al perfil activo. */
    suspend fun recordTasteSignal(songId: Long, artist: String, signalType: String, weight: Float) =
        withContext(Dispatchers.IO) {
            if (artist.isBlank() && songId == 0L) return@withContext
            val profileId = currentProfileScope()
            libraryMetadataDao.insertTasteSignal(
                TasteSignalEntity(
                    profileId = profileId,
                    songId = songId,
                    artist = artist,
                    signalType = signalType,
                    weight = weight,
                    timestamp = System.currentTimeMillis(),
                )
            )
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePlayHistory(): Flow<List<PlayHistoryEntity>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            libraryMetadataDao.observePlayHistory(profileId)
        }

    fun observePlayHistory(profileId: String): Flow<List<PlayHistoryEntity>> =
        libraryMetadataDao.observePlayHistory(profileId)

    fun observeFavoriteSongIds(profileId: String): Flow<Set<Long>> =
        libraryMetadataDao.observeFavoriteSongIds(profileId).map { it.toSet() }

    fun observeFavoriteArtistIds(profileId: String): Flow<Set<Long>> =
        libraryMetadataDao.observeFavoriteArtistIds(profileId).map { it.toSet() }

    fun observePlaylistsForProfile(profileId: String): Flow<List<Playlist>> = combine(
        libraryMetadataDao.observePlaylists(profileId),
        libraryMetadataDao.observePlaylistSongs(profileId),
        observeFavoriteSongIds(profileId),
        librarySongs,
        cloudTracksMap,
        localCloudPlaylistStore.playlistsForProfile(profileId),
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val entities = args[0] as List<PlaylistEntity>
        @Suppress("UNCHECKED_CAST")
        val playlistSongs = args[1] as List<PlaylistSongEntity>
        @Suppress("UNCHECKED_CAST")
        val favIds = args[2] as Set<Long>
        @Suppress("UNCHECKED_CAST")
        val songs = args[3] as List<Song>
        @Suppress("UNCHECKED_CAST")
        val cloudMap = args[4] as Map<Long, CloudTrackEntity>
        @Suppress("UNCHECKED_CAST")
        val localCloud = args[5] as List<com.soundly.data.spotify.LocalCloudPlaylist>

        val visibleSongIds = HashSet<Long>(songs.size + cloudMap.size).apply {
            songs.forEach { add(it.id) }
            addAll(cloudMap.keys)
        }
        val visibleLikedSongs = favIds.count { it in visibleSongIds }
        val playlistSongCounts = playlistSongs
            .groupBy { it.playlistId }
            .mapValues { (_, entries) -> entries.count { it.songId in visibleSongIds } }

        val locals = entities.map { entity ->
            entity.toDomain(
                likedSongCount = visibleLikedSongs,
                playlistSongCount = playlistSongCounts[entity.id] ?: 0
            )
        }
        val imported = localCloud.map { it.toDomainPlaylist() }
        (locals + imported).distinctBy { it.id }
    }.combine(accountPlaylistSnapshots) { local, snapshots ->
        val remote = snapshots[profileId].orEmpty().filter { !it.isAutoGenerated || it.isLikesPlaylist }
        val visibleLocal = if (remote.any { it.isLikesPlaylist }) {
            local.filterNot { it.id == LIKED_SONGS_PLAYLIST_ID }
        } else local
        (remote + visibleLocal).distinctBy { it.id.removePrefix("VL") }
    }

    /**
     * Canciones favoritas que se pueden mostrar: ids del perfil (y, si [includeActiveRemoteLikes],
     * los likes remotos de la cuenta activa) resueltos contra la biblioteca y la caché de Cloud.
     */
    fun observeResolvedFavoriteSongs(
        profileId: String,
        includeActiveRemoteLikes: Boolean,
    ): Flow<List<Song>> {
        val ids = if (includeActiveRemoteLikes) {
            favoriteSongIdsFlow
        } else {
            observeFavoriteSongIds(profileId)
        }
        return combine(ids, librarySongsFlow, cloudTracksMap) { idSet, localSongs, cloudMap ->
            val localById = localSongs.associateBy { it.id }
            idSet.mapNotNull { id -> localById[id] ?: cloudMap[id]?.toDomain() }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        }.flowOn(Dispatchers.Default)
    }

    /** Pistas de una playlist del perfil, de la más reciente a la más antigua. */
    fun observeSongsInPlaylist(profileId: String, playlistId: String): Flow<List<Song>> = combine(
        libraryMetadataDao.observePlaylistSongs(profileId),
        librarySongsFlow,
        cloudTracksMap,
    ) { links, localSongs, cloudMap ->
        val localById = localSongs.associateBy { it.id }
        links.asSequence()
            .filter { it.playlistId == playlistId }
            .sortedByDescending { it.addedAt }
            .mapNotNull { link -> localById[link.songId] ?: cloudMap[link.songId]?.toDomain() }
            .toList()
    }.flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePlayEventsSince(startTime: Long): Flow<List<PlayEventEntity>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            libraryMetadataDao.observePlayEventsSince(profileId, startTime)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRecentTasteSignals(limit: Int = 250): Flow<List<TasteSignalEntity>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            libraryMetadataDao.observeRecentTasteSignals(profileId, limit)
        }

    fun observeRecentTasteSignals(profileId: String, limit: Int = 250): Flow<List<TasteSignalEntity>> =
        libraryMetadataDao.observeRecentTasteSignals(profileId, limit)

    fun observeCloudTracks(): Flow<Map<Long, CloudTrackEntity>> = cloudTracksMap.asStateFlow()

    suspend fun clearLocalTasteHistory(profileId: String? = null) = withContext(Dispatchers.IO) {
        val targetProfile = profileId ?: currentProfileScope()
        database.withTransaction {
            libraryMetadataDao.clearPlayHistory(targetProfile)
            libraryMetadataDao.clearPlayEvents(targetProfile)
            libraryMetadataDao.clearTasteSignals(targetProfile)
        }
    }

    suspend fun clearAllProfileData(profileId: String) = withContext(Dispatchers.IO) {
        accountPlaylistSnapshots.update { it - profileId }
        database.withTransaction {
            libraryMetadataDao.clearPlayHistory(profileId)
            libraryMetadataDao.clearPlayEvents(profileId)
            libraryMetadataDao.clearTasteSignals(profileId)
            libraryMetadataDao.clearFavoriteSongs(profileId)
            libraryMetadataDao.clearFavoriteAlbums(profileId)
            libraryMetadataDao.clearFavoriteArtists(profileId)
            libraryMetadataDao.clearPlaylistSongsForProfile(profileId)
            libraryMetadataDao.clearPlaylistsForProfile(profileId)
        }
        localCloudPlaylistStore.clearForProfile(profileId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTopSongsInRange(startTime: Long, limit: Int): Flow<List<Song>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            libraryMetadataDao.observeTopSongsInRangeWithCloud(profileId, startTime, limit)
                .map { rows -> rows.map { it.toDomain() } }
        }.flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeRecentSongs(limit: Int): Flow<List<Song>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            observeRecentSongs(profileId, limit)
        }

    fun observeRecentSongs(profileId: String, limit: Int): Flow<List<Song>> =
        libraryMetadataDao.observeRecentSongsWithCloud(profileId, limit)
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    fun observeTopSongs(profileId: String, limit: Int): Flow<List<Song>> =
        libraryMetadataDao.observeTopSongsWithCloud(profileId, limit)
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeTopSongs(limit: Int): Flow<List<Song>> =
        activeProfileScopeFlow.flatMapLatest { profileId ->
            observeTopSongs(profileId, limit)
        }

    fun observeRecentlyAdded(limit: Int): Flow<List<Song>> {
        return songCacheDao.getRecentlyAdded(limit).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    suspend fun createPlaylist(
        name: String,
        artworkSourceUri: Uri?,
        forceOnline: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Playlist name cannot be blank." }

        val profileId = currentProfileScope()
        val visibility = playlistVisibilityFlow.first()
        val hasYouTubeSession = !userSettingsRepository.youtubeCookiesFlow.first().isNullOrBlank()
        if (hasYouTubeSession && (forceOnline || (visibility.showOnline && !visibility.showOffline))) {
            val created = cloudRepository.createPlaylist(trimmedName)
            if (created != null) {
                _cloudPlaylists.update { current ->
                    current + Playlist(
                        id = created.id,
                        name = created.title,
                        songCount = created.songCount,
                        isAutoGenerated = false,
                        artworkUri = if (created.thumbnailUrl.isNotBlank()) Uri.parse(created.thumbnailUrl) else null,
                        showOnHome = false
                    )
                }
                return@withContext created.id
            }
            if (!forceOnline) {
                throw IllegalStateException("No se pudo crear la playlist en YouTube Music.")
            }
        }

        createLocalPlaylist(trimmedName, artworkSourceUri, profileId)
    }

    /**
     * Crea una playlist local aislada para [profileId].
     */
    private suspend fun createLocalPlaylist(
        name: String,
        artworkSourceUri: Uri?,
        profileId: String
    ): String {
        val playlistId = USER_PLAYLIST_ID_PREFIX + UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val persistedArtworkUri = artworkSourceUri?.let {
            persistPlaylistArtwork(
                playlistId = playlistId,
                sourceUri = it
            )
        }

        libraryMetadataDao.upsertPlaylist(
            PlaylistEntity(
                profileId = profileId,
                id = playlistId,
                name = name,
                type = USER_PLAYLIST_TYPE,
                artworkUri = persistedArtworkUri,
                showOnHome = true,
                createdAt = now,
                updatedAt = now
            )
        )
        return playlistId
    }

    suspend fun createPlaylistWithSongs(
        name: String,
        artworkSourceUri: Uri?,
        songIds: List<Long>
    ): String = withContext(Dispatchers.IO) {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Playlist name cannot be blank." }
        val profileId = currentProfileScope()
        val playlistId = USER_PLAYLIST_ID_PREFIX + UUID.randomUUID().toString()
        val persistedArtworkUri = artworkSourceUri?.let {
            persistPlaylistArtwork(playlistId = playlistId, sourceUri = it)
        }
        try {
            database.withTransaction {
                val now = System.currentTimeMillis()
                libraryMetadataDao.upsertPlaylist(
                    PlaylistEntity(
                        profileId = profileId,
                        id = playlistId,
                        name = trimmedName,
                        type = USER_PLAYLIST_TYPE,
                        artworkUri = persistedArtworkUri,
                        showOnHome = true,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                val entries = songIds.map { songId ->
                    PlaylistSongEntity(
                        profileId = profileId,
                        playlistId = playlistId,
                        songId = songId,
                        addedAt = now
                    )
                }
                libraryMetadataDao.upsertPlaylistSongs(entries)
                libraryMetadataDao.touchPlaylist(profileId, playlistId, now)
                playlistId
            }
        } catch (t: Throwable) {
            deleteLocalFileUri(persistedArtworkUri)
            throw t
        }
    }

    /**
     * Crea una playlist con pistas resueltas en YouTube Music cuando el usuario elige añadirla a su
     * biblioteca y hay sesión activa; si eligió guardarla solo en Soundly, no hay sesión o la
     * creación remota falla, la guarda en [localCloudPlaylistStore] dentro del dispositivo.
     */
    suspend fun importPlaylistToCloudOrLocal(
        title: String,
        destination: SpotifyImportDestination,
        privacyStatus: String,
        thumbnailUrl: String?,
        songs: List<com.soundly.cloud.Song>
    ): ImportedCloudPlaylistOutcome = withContext(Dispatchers.IO) {
        val trimmedTitle = title.trim().ifBlank { "Spotify Import" }
        val validSongs = songs.filter { it.id.isNotBlank() }
        val videoIds = validSongs.map { it.id }.distinct()
        val effectiveThumb = thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: validSongs.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl

        var attemptedYouTube = false
        if (destination == SpotifyImportDestination.YOUTUBE_MUSIC) {
            val cookies = userSettingsRepository.youtubeCookiesFlow.first()
            if (!cookies.isNullOrBlank()) {
                attemptedYouTube = true
                cloudRepository.updateCookies(cookies)
                val created = runSuspendCatching {
                    cloudRepository.createPlaylist(
                        title = trimmedTitle,
                        videoIds = videoIds,
                        privacyStatus = privacyStatus,
                        thumbnailUrl = effectiveThumb.orEmpty()
                    )
                }.getOrNull()

                if (created != null) {
                    cloudRepository.seedPlaylistDetailCache(created.id, validSongs)
                    val resolvedThumb = created.thumbnailUrl.ifBlank { effectiveThumb.orEmpty() }
                    val domain = Playlist(
                        id = created.id,
                        name = created.title.ifBlank { trimmedTitle },
                        songCount = created.songCount.coerceAtLeast(validSongs.size),
                        isAutoGenerated = false,
                        artworkUri = if (resolvedThumb.isNotBlank()) Uri.parse(resolvedThumb) else null,
                        showOnHome = false,
                        updatedAt = System.currentTimeMillis()
                    )
                    val normalizedCreatedId = domain.id.removePrefix("VL")
                    _cloudPlaylists.update { current ->
                        listOf(domain) + current.filterNot {
                            it.id.removePrefix("VL") == normalizedCreatedId
                        }
                    }
                    return@withContext ImportedCloudPlaylistOutcome(
                        playlist = domain,
                        savedLocally = false,
                        fallbackFromYouTube = false
                    )
                }
            }
        }

        val savedLocal = localCloudPlaylistStore.savePlaylist(
            title = trimmedTitle,
            thumbnailUrl = effectiveThumb,
            songs = validSongs,
            profileId = currentProfileScope()
        )
        ImportedCloudPlaylistOutcome(
            playlist = savedLocal.toDomainPlaylist(),
            savedLocally = true,
            fallbackFromYouTube = attemptedYouTube
        )
    }

    suspend fun deletePlaylist(playlistId: String): Boolean = withContext(Dispatchers.IO) {
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)) {
            val existing = localCloudPlaylistStore.getPlaylist(playlistId)
            val removed = localCloudPlaylistStore.deletePlaylist(playlistId)
            if (removed) deleteLocalFileUri(existing?.thumbnailUrl)
            return@withContext removed
        }
        if (isYouTubeUserPlaylistId(playlistId)) {
            val cookies = userSettingsRepository.youtubeCookiesFlow.first()
            if (cookies.isNullOrBlank()) {
                android.util.Log.w("MusicRepository", "deletePlaylist: sin sesión de YouTube Music para $playlistId")
                return@withContext false
            }
            cloudRepository.updateCookies(cookies)
            val deleted = cloudRepository.deletePlaylist(playlistId)
            android.util.Log.i("MusicRepository", "Cloud deletePlaylist($playlistId) -> $deleted")
            if (!deleted) return@withContext false

            val normalizedId = playlistId.removePrefix("VL")
            _cloudPlaylists.update { current ->
                current.filterNot { it.id.removePrefix("VL") == normalizedId }
            }
            val activeAccountId = userSettingsRepository.activeCloudAccountIdFlow.first()
            if (activeAccountId != null) {
                accountPlaylistSnapshots.update { snapshots ->
                    val snapshot = snapshots[activeAccountId] ?: return@update snapshots
                    snapshots + (
                        activeAccountId to snapshot.filterNot { it.id.removePrefix("VL") == normalizedId }
                    )
                }
            }
            _deletedCloudPlaylistEvents.tryEmit(normalizedId)
            return@withContext true
        }
        val profileId = currentProfileScope()
        val (deleted, artworkToDelete) = database.withTransaction {
            val playlist = libraryMetadataDao.getPlaylistById(profileId, playlistId)
            if (playlist?.type == USER_PLAYLIST_TYPE) {
                libraryMetadataDao.deletePlaylistSongs(profileId, playlistId)
                libraryMetadataDao.deletePlaylist(profileId, playlistId)
                true to playlist.artworkUri
            } else {
                false to null
            }
        }
        if (deleted) {
            deleteLocalFileUri(artworkToDelete)
        }
        deleted
    }

    suspend fun updatePlaylist(
        id: String,
        name: String,
        artworkSourceUri: Uri?
    ) = withContext(Dispatchers.IO) {
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(id)) {
            val existing = localCloudPlaylistStore.getPlaylist(id) ?: return@withContext
            val trimmedName = name.trim()
            require(trimmedName.isNotEmpty()) { "Playlist name cannot be blank." }
            val persistedArtwork = if (artworkSourceUri != null) {
                persistPlaylistArtwork(id, artworkSourceUri)?.also { saved ->
                    if (existing.thumbnailUrl != saved) {
                        deleteLocalFileUri(existing.thumbnailUrl)
                    }
                }
            } else null
            localCloudPlaylistStore.renamePlaylist(
                id = id,
                newTitle = trimmedName,
                newArtworkUrl = persistedArtwork
            )
            return@withContext
        }
        val profileId = currentProfileScope()
        val playlist = libraryMetadataDao.getPlaylistById(profileId, id) ?: return@withContext
        if (playlist.type != USER_PLAYLIST_TYPE) return@withContext

        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "Playlist name cannot be blank." }

        val now = System.currentTimeMillis()
        var newArtworkUri = playlist.artworkUri

        if (artworkSourceUri != null) {
            val savedArtwork = persistPlaylistArtwork(id, artworkSourceUri)
            if (savedArtwork != null) {
                if (playlist.artworkUri != savedArtwork) {
                    deleteLocalFileUri(playlist.artworkUri)
                }
                newArtworkUri = savedArtwork
            }
        }

        libraryMetadataDao.updatePlaylist(
            profileId = profileId,
            playlistId = id,
            name = trimmedName,
            artworkUri = newArtworkUri,
            updatedAt = now
        )
    }

    private fun extractYouTubeVideoId(songId: Long, song: Song?): String {
        val cloudTrackVideoId = cloudTracksMap.value[songId]?.videoId?.takeIf { it.isNotBlank() && it != songId.toString() }
        if (cloudTrackVideoId != null) {
            return cloudTrackVideoId
        }
        val cloudVideoId = cloudRepository.findVideoIdByHash(songId)
        if (!cloudVideoId.isNullOrBlank()) {
            android.util.Log.d("MusicRepository", "extractYouTubeVideoId: Found videoId via cloud cache hash lookup for songId=$songId: $cloudVideoId")
            return cloudVideoId
        }

        if (song != null) {
            val cached = cloudRepository.getCachedSong(song.path)
            if (!cached?.id.isNullOrBlank()) {
                return cached.id
            }
            val path = song.path
            if (path.isNotBlank()) {
                val extracted = when {
                    path.contains("v=") -> path.substringAfter("v=").substringBefore("&").substringBefore("?")
                    path.contains("youtu.be/") -> path.substringAfter("youtu.be/").substringBefore("?").substringBefore("&")
                    path.length in 8..15 && !path.startsWith("http") && !path.startsWith("content") -> path
                    else -> null
                }
                if (!extracted.isNullOrBlank()) return extracted
            }
        }

        return songId.toString()
    }

    suspend fun addSongToPlaylist(
        playlistId: String,
        songId: Long
    ): Boolean = withContext(Dispatchers.IO) {
        android.util.Log.d("MusicRepository", "addSongToPlaylist called with playlistId=$playlistId, songId=$songId")
        val resolvedSong = findSongOrCloud(songId)
        resolvedSong?.let { persistCloudTrackIfApplicable(it) }
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)) {
            val song = resolvedSong
            val videoId = extractYouTubeVideoId(songId, song)
            val cached = cloudRepository.getCachedSong(videoId)
                ?: song?.let { cloudRepository.getCachedSong(it.path) }
            val toAdd = cached ?: song?.let { localSong ->
                if (videoId.isNotBlank() && videoId != songId.toString()) {
                    val secs = (localSong.duration / 1000L).coerceAtLeast(0L)
                    com.soundly.cloud.Song(
                        id = videoId,
                        title = localSong.title,
                        artist = localSong.artist,
                        album = localSong.album,
                        duration = "%d:%02d".format(secs / 60L, secs % 60L),
                        thumbnailUrl = localSong.artworkUri?.toString().orEmpty(),
                        streamUrl = null,
                        videoUrl = "https://www.youtube.com/watch?v=$videoId",
                        durationSeconds = secs,
                        isM4A = true,
                        resultType = com.soundly.cloud.ResultType.SONG
                    )
                } else null
            } ?: return@withContext false
            return@withContext localCloudPlaylistStore.addSong(playlistId, toAdd)
        }
        val profileId = currentProfileScope()
        val cleanPlaylistId = playlistId.removePrefix("VL")
        val isLikesPlaylist = playlistId == LIKED_SONGS_PLAYLIST_ID || cleanPlaylistId == "LM"
        if (isLikesPlaylist) {
            val song = resolvedSong
            val videoId = extractYouTubeVideoId(songId, song)
            val isRemote = isRemoteAccountActiveFlow.value
            val now = System.currentTimeMillis()
            database.withTransaction {
                ensureLikedSongsPlaylist(now, profileId)
                if (!libraryMetadataDao.isSongFavorite(profileId, songId)) {
                    libraryMetadataDao.upsertFavoriteSong(
                        FavoriteSongEntity(profileId = profileId, songId = songId, createdAt = now)
                    )
                }
                libraryMetadataDao.touchPlaylist(profileId, LIKED_SONGS_PLAYLIST_ID, now)
            }
            if (isRemote) {
                userSettingsRepository.youtubeCookiesFlow.first()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { cloudRepository.updateCookies(it) }
                val ok = cloudRepository.likeSong(videoId, true)
                android.util.Log.i("MusicRepository", "addSongToPlaylist: like real en YouTube Music (videoId=$videoId) -> $ok")
                return@withContext ok
            }
            return@withContext true
        }

        val localPlaylist = libraryMetadataDao.getPlaylistById(profileId, playlistId)

        if (localPlaylist == null || playlistId.startsWith("PL") || playlistId.startsWith("VL") || playlistId.startsWith("RD") || playlistId == "LM" || playlistId.startsWith("FEmusic_")) {
            android.util.Log.i("MusicRepository", "Playlist $playlistId is a YouTube/Cloud playlist. Routing to CloudRepository.")
            userSettingsRepository.youtubeCookiesFlow.first()
                ?.takeIf { it.isNotBlank() }
                ?.let { cloudRepository.updateCookies(it) }
            val song = resolvedSong
            val videoId = extractYouTubeVideoId(songId, song)

            val success = cloudRepository.addSongToPlaylist(playlistId, videoId)
            android.util.Log.i("MusicRepository", "Cloud addSongToPlaylist result for videoId=$videoId in playlist=$playlistId -> success=$success")
            if (success) {
                adjustCloudPlaylistSongCount(playlistId, delta = 1)
            }
            return@withContext success
        }

        database.withTransaction {
            if (localPlaylist.type != USER_PLAYLIST_TYPE) {
                android.util.Log.w("MusicRepository", "Playlist $playlistId is not a user playlist (type=${localPlaylist.type})")
                return@withTransaction false
            }
            if (libraryMetadataDao.playlistContainsSong(profileId, playlistId, songId)) {
                android.util.Log.w("MusicRepository", "Playlist $playlistId already contains song $songId")
                return@withTransaction false
            }

            val now = System.currentTimeMillis()
            libraryMetadataDao.upsertPlaylistSongs(
                listOf(
                    PlaylistSongEntity(
                        profileId = profileId,
                        playlistId = playlistId,
                        songId = songId,
                        addedAt = now
                    )
                )
            )
            libraryMetadataDao.touchPlaylist(profileId, playlistId, now)
            android.util.Log.i("MusicRepository", "Successfully added song $songId to local playlist $playlistId ($profileId)")
            true
        }
    }

    suspend fun removeSongFromPlaylist(
        playlistId: String,
        songId: Long,
        videoIdHint: String? = null,
        setVideoIdHint: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)) {
            val song = findSongOrCloud(songId)
            val videoId = videoIdHint?.takeIf { it.isNotBlank() }
                ?: extractYouTubeVideoId(songId, song).takeIf { it != songId.toString() }
            return@withContext localCloudPlaylistStore.removeSongByHashOrId(
                playlistId = playlistId,
                songHashId = songId,
                videoId = videoId
            )
        }
        val profileId = currentProfileScope()
        val cleanPlaylistId = playlistId.removePrefix("VL")
        val isLikesPlaylist = playlistId == LIKED_SONGS_PLAYLIST_ID || cleanPlaylistId == "LM"

        if (isLikesPlaylist) {
            val song = findSongOrCloud(songId)
            val videoId = videoIdHint?.takeIf { it.isNotBlank() }
                ?: extractYouTubeVideoId(songId, song)
            val isRemote = isRemoteAccountActiveFlow.value
            val wasLiked = libraryMetadataDao.isSongFavorite(profileId, songId) ||
                (isRemote && cloudRepository.isSongLiked(videoId))
            if (!wasLiked) return@withContext false

            database.withTransaction {
                libraryMetadataDao.deleteFavoriteSong(profileId, songId)
                if (libraryMetadataDao.getPlaylistById(profileId, LIKED_SONGS_PLAYLIST_ID) != null) {
                    libraryMetadataDao.touchPlaylist(profileId, LIKED_SONGS_PLAYLIST_ID, System.currentTimeMillis())
                }
            }
            if (isRemote) {
                userSettingsRepository.youtubeCookiesFlow.first()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { cloudRepository.updateCookies(it) }
                val ok = cloudRepository.likeSong(videoId, false)
                android.util.Log.i("MusicRepository", "removeSongFromPlaylist: unlike real en YouTube Music (videoId=$videoId) -> $ok")
                return@withContext ok
            }
            return@withContext true
        }

        val localPlaylist = libraryMetadataDao.getPlaylistById(profileId, playlistId)
        if (localPlaylist == null && isYouTubeUserPlaylistId(playlistId)) {
            val cookies = userSettingsRepository.youtubeCookiesFlow.first()
            if (cookies.isNullOrBlank()) {
                android.util.Log.w("MusicRepository", "removeSongFromPlaylist: sin cookies de sesión para $playlistId")
                return@withContext false
            }
            cloudRepository.updateCookies(cookies)
            val song = findSongOrCloud(songId)
            val videoId = videoIdHint?.takeIf { it.isNotBlank() }
                ?: extractYouTubeVideoId(songId, song)
            if (videoId.isBlank() || videoId == songId.toString()) {
                android.util.Log.w("MusicRepository", "removeSongFromPlaylist: no se pudo resolver videoId para songId=$songId")
                return@withContext false
            }
            val removed = cloudRepository.removeSongFromPlaylist(
                playlistId = playlistId,
                videoId = videoId,
                setVideoId = setVideoIdHint
            )
            android.util.Log.i("MusicRepository", "Cloud removeSongFromPlaylist(playlist=$playlistId, videoId=$videoId) -> $removed")
            if (removed) {
                adjustCloudPlaylistSongCount(playlistId, delta = -1)
            }
            return@withContext removed
        }

        database.withTransaction {
            val playlist = localPlaylist ?: return@withTransaction false
            if (playlist.type != USER_PLAYLIST_TYPE) return@withTransaction false
            if (!libraryMetadataDao.playlistContainsSong(profileId, playlistId, songId)) return@withTransaction false

            libraryMetadataDao.deletePlaylistSong(profileId, playlistId, songId)
            libraryMetadataDao.touchPlaylist(profileId, playlistId, System.currentTimeMillis())
            true
        }
    }

    suspend fun togglePlaylistShowOnHome(playlistId: String) = withContext(Dispatchers.IO) {
        val profileId = currentProfileScope()
        val playlist = libraryMetadataDao.getPlaylistById(profileId, playlistId) ?: return@withContext
        libraryMetadataDao.updatePlaylistShowOnHome(profileId, playlistId, !playlist.showOnHome)
    }

    fun playlistIdsContainingSong(songId: Long): Flow<Set<String>> =
        playlistMembershipBySongFlow.map { it[songId].orEmpty() }

    suspend fun hideSong(songId: Long): Boolean = withContext(Dispatchers.IO) {
        val settings = MediaScannerPreferences.getSettings(context)
        if (songId in settings.blockedSongIds) return@withContext false

        val profileId = currentProfileScope()
        database.withTransaction {
            if (libraryMetadataDao.isSongFavorite(profileId, songId)) {
                libraryMetadataDao.deleteFavoriteSong(profileId, songId)
            }
            libraryMetadataDao.deletePlaylistEntriesBySongId(profileId, songId)
        }

        MediaScannerPreferences.saveSettings(
            context = context,
            settings = settings.copy(
                blockedSongIds = settings.blockedSongIds + songId
            )
        )
        refreshLibrarySongs(force = true)
        true
    }

    fun getSongsForPlaylist(playlistId: String): Flow<List<Song>> {
        return combine(
            librarySongsFlow,
            cloudTracksMap,
            favoriteSongIdsFlow,
            playlistSongEntities.asStateFlow()
        ) { songs, cloudMap, favoriteSongs, playlistEntries ->
            val songsById = LinkedHashMap<Long, Song>(songs.size + cloudMap.size).apply {
                songs.forEach { put(it.id, it) }
                cloudMap.forEach { (id, entity) -> if (!containsKey(id)) put(id, entity.toDomain()) }
            }
            when (playlistId) {
                LIKED_SONGS_PLAYLIST_ID -> songsById.values.filter { it.id in favoriteSongs }
                else -> {
                    val orderedSongIds = playlistEntries
                        .asSequence()
                        .filter { it.playlistId == playlistId }
                        .sortedByDescending { it.addedAt }
                        .map { it.songId }
                        .toList()

                    if (orderedSongIds.isEmpty()) {
                        emptyList()
                    } else {
                        orderedSongIds.mapNotNull(songsById::get)
                    }
                }
            }
        }.flowOn(Dispatchers.Default)
    }

    suspend fun getAlbumIdForArtist(artistId: Long): Long? = withContext(Dispatchers.IO) {
        mediaStore.getAlbumIdForArtist(artistId)
    }

    suspend fun getLastScannedSourceSongs(): List<Song> = withContext(Dispatchers.IO) {
        if (!hasAudioReadPermission()) return@withContext emptyList()
        mediaStore.getSongs()
    }

    suspend fun ensureLibrarySongsLoaded() = withContext(Dispatchers.IO) {
        bootstrapFromLocalCache()
        if (!mediaStoreSyncDone) {
            refreshLibrarySongs(force = true)
        }
    }

    suspend fun refreshLibrarySongs() = withContext(Dispatchers.IO) {
        refreshLibrarySongs(force = true)
    }

    private suspend fun refreshLibrarySongs(force: Boolean) {
        refreshMutex.withLock {
            if (!force && !mediaStoreSyncDone) return@withLock

            if (!hasAudioReadPermission()) {
                // No borrar caché ni dejar favoritos/playlists/historial huérfanos en modo Online o revocación temporal.
                mediaStoreSyncDone = true
                return@withLock
            }

            val settings = MediaScannerPreferences.getSettings(context)
            val allSongs = mediaStore.getSongs()
            val filteredSongs = filterSongs(
                songs = allSongs,
                ignoreTempFolders = settings.ignoreTempFolders,
                ignoreShortAudios = settings.ignoreShortAudios,
                manuallyBlockedFolders = settings.blockedFolders,
                manuallyBlockedSongIds = settings.blockedSongIds
            )

            syncSongsIncrementally(filteredSongs)
            mediaStoreSyncDone = true
        }
    }

    private suspend fun syncSongsIncrementally(newSongs: List<Song>) {
        val incomingEntities = newSongs.map { it.toEntity() }
        val incomingIds = incomingEntities.mapTo(mutableSetOf()) { it.id }

        val currentEntities = songCacheDao.getSongs()
        val currentById = currentEntities.associateBy { it.id }

        val toUpsert = incomingEntities.filter { incoming ->
            currentById[incoming.id] != incoming
        }
        val toDeleteIds = currentById.keys.filterNot { incomingIds.contains(it) }

        database.withTransaction {
            val dao = database.songCacheDao()
            if (toUpsert.isNotEmpty()) {
                dao.upsertSongs(toUpsert)
            }
            if (toDeleteIds.isNotEmpty()) {
                toDeleteIds.chunked(500).forEach { chunk ->
                    dao.deleteSongsByIds(chunk)
                }
            }
        }

        librarySongs.value = sortSongs(newSongs)
    }

    private suspend fun clearLocalCache() {
        database.withTransaction {
            database.songCacheDao().clearAllSongs()
        }
        librarySongs.value = emptyList()
    }

    private fun observeLocalCache() {
        repositoryScope.launch {
            songCacheDao.observeSongs().collectLatest { entities ->
                val mapped = withContext(Dispatchers.Default) {
                    entities.map { it.toDomain() }
                }
                librarySongs.value = mapped
                cacheBootstrapDone = true
                cacheReadyDeferred.complete(Unit)
            }
        }
    }

    /**
     * Mantiene sincronizados los índices remotos de YouTube Music:
     *  - likes (playlist "Me gusta" de la cuenta),
     *  - membresía de cada canción en las playlists creadas por el usuario.
     */
    private fun observeCloudState() {
        repositoryScope.launch {
            cloudRepository.likedVideoIdsFlow.collect { videoIds ->
                cloudLikedHashIds.value = videoIds.mapTo(HashSet(videoIds.size)) { it.hashCode().toLong() }
            }
        }
        repositoryScope.launch {
            cloudRepository.playlistMembershipFlow.collect { membership ->
                val hashed = mutableMapOf<Long, Set<String>>()
                membership.forEach { (videoId, playlists) ->
                    if (videoId.isBlank()) return@forEach
                    val key = videoId.hashCode().toLong()
                    hashed[key] = (hashed[key] ?: emptySet()) + playlists
                }
                cloudMembershipBySongHash.value = hashed
            }
        }
        repositoryScope.launch {
            // Al cambiar las playlists del usuario se reconstruye el índice de
            // membresía; el cache por playlist evita re-descargar las ya conocidas.
            _cloudPlaylists
                .map { cloudList -> cloudList.filterNot { it.isAutoGenerated }.map { it.id } }
                .distinctUntilChanged()
                .collect { ids ->
                    if (ids.isNotEmpty()) {
                        runSuspendCatching { cloudRepository.syncPlaylistMembership(ids) }
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeLibraryMetadata() {
        repositoryScope.launch {
            activeProfileScopeFlow
                .flatMapLatest { scope -> libraryMetadataDao.observeFavoriteSongIds(scope) }
                .collectLatest { ids ->
                    favoriteSongIds.value = ids.toSet()
                }
        }
        repositoryScope.launch {
            activeProfileScopeFlow
                .flatMapLatest { scope -> libraryMetadataDao.observeFavoriteAlbumIds(scope) }
                .collectLatest { ids ->
                    favoriteAlbumIds.value = ids.toSet()
                }
        }
        repositoryScope.launch {
            activeProfileScopeFlow
                .flatMapLatest { scope -> libraryMetadataDao.observeFavoriteArtistIds(scope) }
                .collectLatest { ids ->
                    favoriteArtistIds.value = ids.toSet()
                }
        }
        repositoryScope.launch {
            activeProfileScopeFlow
                .flatMapLatest { scope -> libraryMetadataDao.observePlaylists(scope) }
                .collectLatest { entities ->
                    playlistEntities.value = entities
                }
        }
        repositoryScope.launch {
            activeProfileScopeFlow
                .flatMapLatest { scope -> libraryMetadataDao.observePlaylistSongs(scope) }
                .collectLatest { entities ->
                    playlistSongEntities.value = entities
                }
        }
        repositoryScope.launch {
            activeProfileScopeFlow.collectLatest { scope ->
                ensureLikedSongsPlaylist(System.currentTimeMillis(), scope)
            }
        }
        repositoryScope.launch {
            libraryMetadataDao.observeAllCloudTracks().collectLatest { entities ->
                cloudTracksMap.value = entities.associateBy { it.songId }
            }
        }
        repositoryScope.launch {
            combine(
                playlistEntities,
                playlistSongEntities,
                favoriteSongIds,
                librarySongs,
                cloudTracksMap
            ) { entities, playlistSongs, favoriteSongs, songs, cloudMap ->
                val visibleSongIds = HashSet<Long>(songs.size + cloudMap.size).apply {
                    songs.forEach { add(it.id) }
                    addAll(cloudMap.keys)
                }
                val visibleLikedSongs = favoriteSongs.count { it in visibleSongIds }
                val playlistSongCounts = playlistSongs
                    .groupBy { it.playlistId }
                    .mapValues { (_, entries) ->
                        entries.count { entry -> entry.songId in visibleSongIds }
                    }

                entities.map { entity ->
                    entity.toDomain(
                        likedSongCount = visibleLikedSongs,
                        playlistSongCount = playlistSongCounts[entity.id] ?: 0
                    )
                }
            }.collectLatest { currentPlaylists ->
                playlists.value = currentPlaylists
            }
        }
    }

    private suspend fun bootstrapFromLocalCache() {
        if (cacheBootstrapDone) return
        cacheReadyDeferred.await()
    }

    private suspend fun ensureLikedSongsPlaylist(now: Long, profileId: String) {
        database.withTransaction {
            if (libraryMetadataDao.getPlaylistById(profileId, LIKED_SONGS_PLAYLIST_ID) != null) return@withTransaction
            libraryMetadataDao.upsertPlaylist(
                PlaylistEntity(
                    profileId = profileId,
                    id = LIKED_SONGS_PLAYLIST_ID,
                    name = LIKED_SONGS_PLAYLIST_NAME,
                    type = LIKED_SONGS_PLAYLIST_TYPE,
                    artworkUri = null,
                    showOnHome = true,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    private fun deleteLocalFileUri(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file") {
                val path = uri.path ?: return
                File(path).takeIf { it.exists() }?.delete()
            }
        }
    }

    private fun persistPlaylistArtwork(
        playlistId: String,
        sourceUri: Uri
    ): String? {
        return runCatching {
            val artworkDirectory = File(context.filesDir, PLAYLIST_ARTWORK_DIRECTORY).apply {
                mkdirs()
            }
            val artworkFile = File(artworkDirectory, "$playlistId.jpg")
            val tempFile = File(artworkDirectory, "$playlistId.jpg.tmp")
            val copied = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
                true
            } ?: false
            if (!copied) {
                tempFile.delete()
                return null
            }
            if (!tempFile.renameTo(artworkFile)) {
                tempFile.copyTo(artworkFile, overwrite = true)
                tempFile.delete()
            }
            Uri.fromFile(artworkFile).toString()
        }.getOrNull()
    }

    private fun registerMediaStoreObserver() {
        synchronized(refreshScheduleLock) {
            if (isClosed || mediaStoreObserver != null) return

            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    scheduleStorageRefresh()
                }

                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    scheduleStorageRefresh()
                }
            }

            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            mediaStoreObserver = observer
        }
    }

    private fun scheduleStorageRefresh() {
        synchronized(refreshScheduleLock) {
            if (isClosed) return
            pendingRefreshJob?.cancel()
            pendingRefreshJob = repositoryScope.launch {
                delay(MEDIASTORE_REFRESH_DEBOUNCE_MS)
                refreshLibrarySongs(force = true)
            }
        }
    }

    fun unregisterObserver() {
        val observer = synchronized(refreshScheduleLock) {
            isClosed = true
            pendingRefreshJob?.cancel()
            pendingRefreshJob = null
            mediaStoreObserver.also { mediaStoreObserver = null }
        }
        if (observer != null) {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    fun close() {
        unregisterObserver()
        repositoryScope.cancel()
    }

    private fun hasAudioReadPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun filterSongs(
        songs: List<Song>,
        ignoreTempFolders: Boolean,
        ignoreShortAudios: Boolean,
        manuallyBlockedFolders: Set<String>,
        manuallyBlockedSongIds: Set<Long>
    ): List<Song> {
        return songs.filter { song ->
            val blockedTemp = ignoreTempFolders && song.path.isTempFolderPath()
            val blockedShort = ignoreShortAudios && song.duration < MIN_AUDIO_DURATION_MS
            val blockedManualFolder = manuallyBlockedFolders.contains(song.folderPath())
            val blockedManualSong = manuallyBlockedSongIds.contains(song.id)
            !(blockedTemp || blockedShort || blockedManualFolder || blockedManualSong)
        }
    }

    private fun sortSongs(songs: List<Song>): List<Song> {
        return songs.sortedWith(compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id })
    }

    private fun String.isTempFolderPath(): Boolean {
        val normalized = lowercase()
        return TEMP_FOLDER_PATTERNS.any { normalized.contains(it) }
    }

    private fun Song.folderPath(): String {
        val normalized = path.replace('\\', '/')
        return normalized.substringBeforeLast('/', missingDelimiterValue = normalized)
    }

    companion object {
        const val LIKED_SONGS_PLAYLIST_ID = "liked_songs"
        const val TOP_MONTH_RECAP_ID = "top_month_recap"
        const val LIKED_SONGS_PLAYLIST_TYPE = "auto_liked_songs"
        const val USER_PLAYLIST_TYPE = "user_created"
        private const val LIKED_SONGS_PLAYLIST_NAME = "Tus me gusta"
        const val USER_PLAYLIST_ID_PREFIX = "playlist_"
        private const val PLAYLIST_ARTWORK_DIRECTORY = "playlist_artwork"
        private const val MIN_AUDIO_DURATION_MS = 60_000L
        private const val DISCOVERY_BATCH_SIZE = 12
        private const val MEDIASTORE_REFRESH_DEBOUNCE_MS = 650L
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TEMP_FOLDER_PATTERNS = listOf(
            "/whatsapp/",
            "/telegram/",
            "/cache/",
            "/temp/",
            "/tmp/"
        )
    }
}

data class ImportedCloudPlaylistOutcome(
    val playlist: Playlist,
    val savedLocally: Boolean,
    val fallbackFromYouTube: Boolean = false
)

/**
 * Determina qué fuentes de playlists deben mostrarse según el modo de uso y sus switches.
 *
 *  - [showOffline]: playlists locales (incluye las autogeneradas de Soundly).
 *  - [showOnline]: playlists de YouTube Music creadas por el usuario.
 */
data class PlaylistVisibility(
    val showOffline: Boolean,
    val showOnline: Boolean
)

private fun PlaylistEntity.toDomain(
    likedSongCount: Int,
    playlistSongCount: Int
): Playlist {
    return Playlist(
        id = id,
        name = name,
        songCount = if (type == MusicRepository.LIKED_SONGS_PLAYLIST_TYPE) likedSongCount else playlistSongCount,
        isAutoGenerated = type == MusicRepository.LIKED_SONGS_PLAYLIST_TYPE,
        artworkUri = artworkUri?.let { uriStr ->
            // Cache busting: append timestamp to ensure Coil reloads if file changed
            Uri.parse("$uriStr?t=$updatedAt")
        },
        showOnHome = showOnHome,
        updatedAt = updatedAt
    )
}
