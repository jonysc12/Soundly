package com.soundly.feature.library.pages

import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.ArtistDetailUiState
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtistRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.SubscriptionRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.ArtistUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Lo ya descargado de cada artista, común a todas las páginas: cada una tiene su propio ViewModel. */
@Singleton
class ArtistDetailCache @Inject constructor() {
    internal val artists = LruCache<String, ArtistDetailUiState>(8)
    internal val catalogs = LruCache<String, ArtistCatalogState>(10)

    internal fun clear() {
        artists.evictAll()
        catalogs.evictAll()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val artistRepository: ArtistRepository,
    private val cloudRepository: CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val cache: ArtistDetailCache,
) : ViewModel() {

    val appMode: StateFlow<AppMode> = userSettingsRepository.appModeFlow

    private val _activeCloudArtistId = MutableStateFlow<String?>(null)
    val activeCloudArtistId: StateFlow<String?> = _activeCloudArtistId.asStateFlow()

    private val _cloudArtistDetail = MutableStateFlow<ArtistDetailUiState?>(null)
    val cloudArtistDetail: StateFlow<ArtistDetailUiState?> = _cloudArtistDetail.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private val _currentArtistInfo = MutableStateFlow<ArtistUiState?>(null)
    val currentArtistInfo: StateFlow<ArtistUiState?> = _currentArtistInfo.asStateFlow()

    private val _catalog = MutableStateFlow(ArtistCatalogState())
    val catalog: StateFlow<ArtistCatalogState> = _catalog.asStateFlow()

    val subscribedArtistIds: StateFlow<Set<String>> = subscriptionRepository.subscribedIds

    /** La carátula animada del artista (foto de héroe + vídeo de Apple). */
    val animatedArtistArt: StateFlow<Boolean> = userSettingsRepository.animatedArtistArtFlow

    /** El logotipo del artista en lugar del nombre en texto plano. */
    val artistLogoEnabled: StateFlow<Boolean> = userSettingsRepository.artistLogoFlow

    /** true si hay cuenta de YouTube Music activa; false en modo Invitado (Guest). */
    val isYouTubeSignedIn: StateFlow<Boolean> = userSettingsRepository.youtubeCookiesFlow
        .map { !it.isNullOrBlank() }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** El proveedor de firmas manuscritas, fuera por defecto hasta configurarlo. */
    val signatureApiEnabled: StateFlow<Boolean> = userSettingsRepository.signatureApiEnabledFlow

    val signatureApiUrl: StateFlow<String> = userSettingsRepository.signatureApiUrlFlow

    val artists: StateFlow<List<Artist>> = musicRepository.libraryCatalogFlow
        .map { it.artists }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            musicRepository.libraryCatalogFlow.value.artists,
        )

    val albums: StateFlow<List<Album>> = musicRepository.libraryCatalogFlow
        .map { it.albums }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            musicRepository.libraryCatalogFlow.value.albums,
        )

    val favoriteArtistIds: StateFlow<Set<Long>> = musicRepository.favoriteArtistIdsFlow
    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun getSongsSnapshotForArtist(artistId: Long): List<Song> {
        return musicRepository.libraryCatalogFlow.value.songsByArtistId[artistId].orEmpty()
    }

    fun getSongsForArtist(artistId: Long): Flow<List<Song>> {
        return musicRepository.libraryCatalogFlow
            .map { cat -> cat.songsByArtistId[artistId].orEmpty() }
            .distinctUntilChanged()
    }

    fun getAlbumsForArtist(artistId: Long): Flow<List<Album>> {
        return musicRepository.libraryCatalogFlow
            .map { cat -> cat.albums.filter { generateArtistId(it.artist) == artistId } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }

    private var artistLoadJob: Job? = null
    private var infoLoadJob: Job? = null
    private var catalogJob: Job? = null
    private var loadedCloudArtistId: String? = null
    private var fetchedArtistName: String? = null
    private var catalogSection: CloudHomeSection? = null

    init {
        viewModelScope.launch {
            userSettingsRepository.appModeFlow.collect { mode ->
                if (mode == AppMode.OFFLINE) {
                    clearRemoteArtistState(evictCaches = true)
                }
            }
        }
    }

    private fun isOfflineMode(): Boolean = userSettingsRepository.appModeFlow.value == AppMode.OFFLINE

    /**
     * Limpia cualquier estado/caché de artistas en línea (YouTube Music, bio remota, catálogo en la nube)
     * para evitar contaminación cruzada entre artistas o fugas en Modo Offline.
     */
    fun clearRemoteArtistState(evictCaches: Boolean = false) {
        artistLoadJob?.cancel()
        artistLoadJob = null
        infoLoadJob?.cancel()
        infoLoadJob = null
        catalogJob?.cancel()
        catalogJob = null
        loadedCloudArtistId = null
        fetchedArtistName = null
        catalogSection = null
        _activeCloudArtistId.value = null
        _cloudArtistDetail.value = null
        _isCloudLoading.value = false
        _currentArtistInfo.value = null
        _catalog.value = ArtistCatalogState()
        if (evictCaches) {
            cache.clear()
        }
    }

    fun loadCloudArtistDetail(artist: CloudArtist) {
        if (isOfflineMode()) {
            clearRemoteArtistState(evictCaches = true)
            return
        }
        if (loadedCloudArtistId == artist.id && (artistLoadJob?.isActive == true || _cloudArtistDetail.value != null)) return
        artistLoadJob?.cancel()
        loadedCloudArtistId = artist.id
        _activeCloudArtistId.value = artist.id
        val cached = cache.artists.get(artist.id)
        _cloudArtistDetail.value = cached
        if (cached != null) {
            _isCloudLoading.value = false
            return
        }
        artistLoadJob = viewModelScope.launch {
            _isCloudLoading.value = true
            try {
                val detail = withContext(Dispatchers.IO) { cloudRepository.getArtistDetail(artist) }
                if (!isOfflineMode() && loadedCloudArtistId == artist.id) {
                    _cloudArtistDetail.value = detail
                    if (detail != null) cache.artists.put(artist.id, detail)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.e("ArtistDetailVM", "Artist loading failed", error)
            } finally {
                if (loadedCloudArtistId == artist.id) _isCloudLoading.value = false
            }
        }
    }

    fun fetchArtistInfo(artistName: String, fallbackImageUrl: String? = null) {
        if (isOfflineMode()) {
            infoLoadJob?.cancel()
            infoLoadJob = null
            fetchedArtistName = null
            _currentArtistInfo.value = null
            return
        }
        if (artistName.isBlank()) return
        if (fetchedArtistName.equals(artistName, ignoreCase = true) &&
            (infoLoadJob?.isActive == true || _currentArtistInfo.value != null)
        ) {
            // Si ya tenemos la bio pero no tenía imagen, rellenar el fallback sin re-consultar red.
            val current = _currentArtistInfo.value
            if (current != null && !current.isLoading && current.imageUrl.isBlank() && !fallbackImageUrl.isNullOrBlank()) {
                _currentArtistInfo.value = current.copy(imageUrl = fallbackImageUrl)
            }
            return
        }
        infoLoadJob?.cancel()
        fetchedArtistName = artistName
        _currentArtistInfo.value = ArtistUiState(name = artistName, isLoading = true)
        infoLoadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val info = artistRepository.getArtistInfo(artistName)
                if (isOfflineMode() || !fetchedArtistName.equals(artistName, ignoreCase = true)) return@launch
                if (info != null) {
                    val resolvedImageUrl = info.imageUrl?.takeIf { it.isNotBlank() } ?: fallbackImageUrl ?: ""
                    _currentArtistInfo.value = ArtistUiState(
                        name = info.name,
                        description = info.bio,
                        imageUrl = resolvedImageUrl,
                        isLoading = false
                    )
                } else {
                    _currentArtistInfo.value = ArtistUiState(isLoading = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (fetchedArtistName.equals(artistName, ignoreCase = true)) {
                    _currentArtistInfo.value = ArtistUiState(isLoading = false)
                }
            }
        }
    }

    fun openCatalog(section: CloudHomeSection) {
        if (isOfflineMode()) {
            catalogJob?.cancel()
            catalogJob = null
            val localOnlyItems = section.items
                .filter { it.id.startsWith("local_album:") || it.id.startsWith("local_song:") }
                .distinctBy { it.type to it.id }
            catalogSection = section.copy(items = localOnlyItems, browseId = null, browseParams = null)
            _catalog.value = ArtistCatalogState(items = localOnlyItems, complete = true)
            return
        }
        if (catalogSection == section) return
        catalogJob?.cancel()
        catalogSection = section
        val key = section.browseId.orEmpty() + ":" + section.browseParams.orEmpty() + ":" + section.title
        val cached = cache.catalogs.get(key)
        _catalog.value = cached ?: ArtistCatalogState(items = section.items.distinctBy { it.type to it.id })
        if (cached == null && !section.browseId.isNullOrBlank()) loadCatalogPage()
    }

    fun loadCatalogPage() {
        if (isOfflineMode()) return
        val section = catalogSection ?: return
        val browseId = section.browseId ?: return
        if (catalogJob?.isActive == true) return
        val previous = _catalog.value
        if (previous.complete && !previous.failed) return
        catalogJob = viewModelScope.launch {
            _catalog.value = previous.copy(loading = true, failed = false)
            try {
                val page = withContext(Dispatchers.IO) {
                    cloudRepository.getArtistCatalogPage(browseId, section.browseParams, previous.continuation)
                }
                if (isOfflineMode() || catalogSection != section) return@launch
                val mergedItems = withContext(Dispatchers.Default) {
                    (previous.items + page.items).distinctBy { it.type to it.id }
                }
                val next = page.continuation?.takeIf { it != previous.continuation }
                val state = ArtistCatalogState(
                    items = mergedItems,
                    continuation = next,
                    complete = next == null,
                )
                _catalog.value = state
                cache.catalogs.put(section.browseId.orEmpty() + ":" + section.browseParams.orEmpty() + ":" + section.title, state)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (!isOfflineMode() && catalogSection == section) {
                    _catalog.value = previous.copy(loading = false, failed = true)
                }
            }
        }
    }

    fun toggleArtistFavorite(artistId: Long) {
        viewModelScope.launch {
            musicRepository.toggleArtistFavorite(artistId)
        }
    }

    fun subscribeArtist(cloudArtistId: String, artistName: String, thumbnailUrl: String = "") {
        if (isOfflineMode()) return
        viewModelScope.launch {
            subscriptionRepository.subscribe(cloudArtistId, artistName, thumbnailUrl)
        }
    }

    fun unsubscribeArtist(cloudArtistId: String) {
        if (isOfflineMode()) return
        viewModelScope.launch {
            subscriptionRepository.unsubscribe(cloudArtistId)
        }
    }

    fun toggleArtistSubscription(
        cloudArtistId: String,
        artistName: String,
        thumbnailUrl: String = ""
    ) {
        if (isOfflineMode() || cloudArtistId.isBlank()) return
        viewModelScope.launch {
            subscriptionRepository.toggleSubscription(cloudArtistId, artistName, thumbnailUrl)
        }
    }

    fun refreshSubscriptions() {
        if (isOfflineMode() || !isYouTubeSignedIn.value) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { subscriptionRepository.refresh() }
        }
    }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch {
            musicRepository.toggleSongFavorite(songId)
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: Long) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, songId)
        }
    }

    fun hideSong(songId: Long) {
        viewModelScope.launch {
            musicRepository.hideSong(songId)
        }
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return musicRepository.getAlbumArtUri(albumId)
    }

    fun getArtistArtUri(artistId: Long): Uri? {
        val cat = musicRepository.libraryCatalogFlow.value
        return cat.artistsById[artistId]?.artworkUri
            ?: cat.artistPrimaryAlbumId[artistId]?.let { musicRepository.getAlbumArtUri(it) }
    }
}

@Immutable
data class ArtistCatalogState(
    val items: List<CloudHomeItem> = emptyList(),
    val continuation: String? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val complete: Boolean = false,
)
