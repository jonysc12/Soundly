package com.soundly.feature.library.pages

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.AlbumDetailUiState
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Album
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.CachedContentType
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AlbumDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val cloudRepository: CloudRepository,
    private val cacheDownloads: CacheDownloadRepository
) : ViewModel() {

    private val _cloudAlbumDetail = MutableStateFlow<AlbumDetailUiState?>(null)
    val cloudAlbumDetail: StateFlow<AlbumDetailUiState?> = _cloudAlbumDetail.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private var loadedAlbumId: String? = null
    private var albumLoadJob: Job? = null

    val albums: StateFlow<List<Album>> = musicRepository.libraryCatalogFlow
        .map { it.albums }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteAlbumIds: StateFlow<Set<Long>> = musicRepository.favoriteAlbumIdsFlow
    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val activeDownloads: StateFlow<Map<String, CacheDownloadProgress>> = cacheDownloads.activeDownloads
    val downloadedContent: StateFlow<List<DownloadedContent>> = cacheDownloads.downloadedContent

    fun getSongsForAlbum(albumId: Long): Flow<List<Song>> {
        return musicRepository.libraryCatalogFlow
            .map { cat -> cat.songsByAlbumId[albumId].orEmpty() }
            .distinctUntilChanged()
    }

    fun loadCloudAlbumDetail(cloudAlbumId: String, title: String, artist: String) {
        if (loadedAlbumId == cloudAlbumId &&
            (albumLoadJob?.isActive == true || _cloudAlbumDetail.value?.songs?.isNotEmpty() == true)
        ) return
        albumLoadJob?.cancel()
        if (loadedAlbumId != cloudAlbumId) {
            _cloudAlbumDetail.value = null
        }
        loadedAlbumId = cloudAlbumId

        albumLoadJob = viewModelScope.launch {
            val cacheKey = "album:$cloudAlbumId"
            // Carga inmediata desde caché en IO (0 blocking en Main thread)
            val cached = withContext(Dispatchers.IO) {
                cacheDownloads.getCachedAlbumDetail(cacheKey)
            }
            if (loadedAlbumId != cloudAlbumId) return@launch
            if (cached != null && cached.songs.isNotEmpty()) {
                _cloudAlbumDetail.value = cached
            }

            _isCloudLoading.value = _cloudAlbumDetail.value?.songs.isNullOrEmpty()
            try {
                cloudRepository.playbackSettings.map { it.preferStudio to it.allowExplicit }
                    .distinctUntilChanged()
                    .collectLatest {
                        val detail = withContext(Dispatchers.IO) {
                            val raw = cloudRepository.getAlbumDetail(cloudAlbumId, title, artist)
                            val offline = cacheDownloads.buildOfflineSongs(cacheKey, raw.songs)
                            val audio = cloudRepository.resolveAlbumAudio(offline)
                            raw.copy(songs = cacheDownloads.buildOfflineSongs(cacheKey, audio))
                        }
                        if (loadedAlbumId == cloudAlbumId) {
                            _cloudAlbumDetail.value = detail
                            _isCloudLoading.value = false
                            cacheDownloads.syncDownload(cacheKey)
                        }
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("AlbumDetailVM", "Error loading cloud album detail", e)
                if (loadedAlbumId == cloudAlbumId && _cloudAlbumDetail.value?.songs.isNullOrEmpty()) {
                    val fallback = withContext(Dispatchers.IO) {
                        cacheDownloads.getCachedAlbumDetail(cacheKey)
                    }
                    if (fallback != null && loadedAlbumId == cloudAlbumId) {
                        _cloudAlbumDetail.value = fallback
                    }
                }
            } finally {
                if (loadedAlbumId == cloudAlbumId) {
                    _isCloudLoading.value = false
                }
            }
        }
    }

    fun toggleAlbumFavorite(albumId: Long) {
        viewModelScope.launch {
            musicRepository.toggleAlbumFavorite(albumId)
        }
    }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch {
            musicRepository.toggleSongFavorite(songId)
        }
    }

    fun downloadAlbum(
        isCloud: Boolean,
        cloudAlbumId: String,
        title: String,
        artist: String,
        artworkUrl: String,
        localAlbumId: Long
    ) {
        if (isCloud && cloudAlbumId.isNotBlank()) {
            cacheDownloads.downloadCloudAlbum(cloudAlbumId, title, artist, artworkUrl)
            return
        }
        if (!isCloud && localAlbumId != 0L) {
            val album = musicRepository.libraryCatalogFlow.value.albums.find { it.id == localAlbumId }
                ?: return
            cacheDownloads.registerLocalContent(
                type = CachedContentType.ALBUM,
                id = localAlbumId.toString(),
                title = album.name,
                subtitle = album.artist,
                artworkUrl = musicRepository.getAlbumArtUri(localAlbumId).toString(),
                songCount = album.songCount
            )
        }
    }

    fun cancelDownload(key: String) {
        if (key.isNotBlank()) cacheDownloads.cancelDownload(key)
    }

    fun removeDownload(key: String) {
        if (key.isNotBlank()) cacheDownloads.removeDownload(key)
    }

    fun syncDownload(key: String) {
        if (key.isNotBlank()) cacheDownloads.syncDownload(key)
    }

    fun addSongToPlaylist(playlistId: String, songId: Long) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, songId)
        }
    }

    fun addSongsToPlaylist(playlistId: String, songIds: List<Long>) {
        if (songIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            songIds.forEach { songId ->
                musicRepository.addSongToPlaylist(playlistId, songId)
            }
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
