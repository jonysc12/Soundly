package com.soundly.feature.library.pages

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.CachedContentType
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.MusicRepository
import com.soundly.data.service.PlaylistExportService
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.feature.biblioteca.BibliotecaUiPreferences
import com.soundly.feature.library.PlaylistExportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val cloudRepository: CloudRepository,
    private val exportService: PlaylistExportService,
    private val cacheDownloads: CacheDownloadRepository,
    private val localCloudPlaylistStore: LocalCloudPlaylistStore,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _cloudSongs = MutableStateFlow<List<CloudSong>>(emptyList())
    val cloudSongs: StateFlow<List<CloudSong>> = _cloudSongs.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private var loadedPlaylistId: String? = null
    private var cloudLoadJob: Job? = null

    private val _exportState = MutableStateFlow<PlaylistExportResult>(PlaylistExportResult.Idle)
    val exportState: StateFlow<PlaylistExportResult> = _exportState.asStateFlow()

    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val activeDownloads: StateFlow<Map<String, CacheDownloadProgress>> = cacheDownloads.activeDownloads
    val downloadedContent: StateFlow<List<DownloadedContent>> = cacheDownloads.downloadedContent

    fun getSongsForPlaylist(playlistId: String): Flow<List<Song>> {
        return musicRepository.getSongsForPlaylist(playlistId).distinctUntilChanged()
    }

    fun loadCloudPlaylist(playlistId: String, name: String, ownerName: String) {
        val isLocalCloud = localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)
        if (loadedPlaylistId == playlistId) {
            if (isLocalCloud && cloudLoadJob?.isActive == true) return
            if (!isLocalCloud && (cloudLoadJob?.isActive == true || _cloudSongs.value.isNotEmpty())) return
        }
        cloudLoadJob?.cancel()
        if (loadedPlaylistId != playlistId) {
            _cloudSongs.value = emptyList()
        }
        loadedPlaylistId = playlistId

        if (playlistId == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) {
            _isCloudLoading.value = false
            cloudLoadJob = viewModelScope.launch {
                cacheDownloads.downloadedContent.collectLatest {
                    val cached = withContext(Dispatchers.IO) {
                        cacheDownloads.getCachedSongs(CacheDownloadRepository.SINGLE_DOWNLOADS_KEY).orEmpty()
                    }
                    if (loadedPlaylistId == playlistId) {
                        _cloudSongs.value = cached
                    }
                }
            }
            return
        }

        if (isLocalCloud) {
            _cloudSongs.value = localCloudPlaylistStore.getPlaylist(playlistId)?.songs.orEmpty()
            _isCloudLoading.value = false
            cacheDownloads.syncDownload("playlist:$playlistId")
            cloudLoadJob = viewModelScope.launch {
                localCloudPlaylistStore.playlistsFlow.collectLatest { list ->
                    list.firstOrNull { it.id == playlistId }?.let { local ->
                        _cloudSongs.value = local.songs
                    }
                }
            }
            return
        }

        cloudLoadJob = viewModelScope.launch {
            val cacheKey = "playlist:$playlistId"
            // Sembrar desde la caché local en IO sin bloquear el Main thread.
            if (_cloudSongs.value.isEmpty()) {
                val cached = withContext(Dispatchers.IO) {
                    cacheDownloads.getCachedSongs(cacheKey)
                }
                if (loadedPlaylistId != playlistId) return@launch
                if (!cached.isNullOrEmpty()) {
                    _cloudSongs.value = cached
                }
            }
            cacheDownloads.syncDownload(cacheKey)

            _isCloudLoading.value = _cloudSongs.value.isEmpty()
            try {
                cloudRepository.getPlaylistDetailFlow(playlistId, name, ownerName).collect { songsList ->
                    if (songsList.isNotEmpty()) {
                        _cloudSongs.value = songsList
                        if (_isCloudLoading.value) _isCloudLoading.value = false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("PlaylistDetailVM", "Error loading cloud playlist detail", e)
            } finally {
                if (loadedPlaylistId == playlistId) {
                    _isCloudLoading.value = false
                }
            }
        }
    }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch {
            musicRepository.toggleSongFavorite(songId)
            if (loadedPlaylistId != CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID &&
                !musicRepository.isSongFavorite(songId)
            ) {
                _cloudSongs.value = _cloudSongs.value.filter { cloudSong ->
                    cloudSong.id.hashCode().toLong() != songId && cloudSong.id != songId.toString()
                }
            }
        }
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

    fun downloadPlaylist(
        playlistId: String,
        title: String,
        owner: String = "",
        artworkUrl: String = "",
        isCloud: Boolean
    ) {
        if (playlistId.isBlank()) return
        if (isCloud || localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId) ||
            playlistId.length > 15 || playlistId.startsWith("PL") ||
            playlistId.startsWith("VL") || playlistId.startsWith("RD") ||
            playlistId.startsWith("FEmusic_")
        ) {
            cacheDownloads.downloadCloudPlaylist(playlistId, title, owner, artworkUrl)
            return
        }
        val localCount = userPlaylists.value
            .firstOrNull { it.id == playlistId }
            ?.songCount ?: 0
        cacheDownloads.registerLocalContent(
            type = CachedContentType.PLAYLIST,
            id = playlistId,
            title = title,
            subtitle = owner,
            artworkUrl = artworkUrl,
            songCount = localCount
        )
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

    fun removeSongFromPlaylist(
        playlistId: String,
        songId: Long,
        onResult: (Boolean) -> Unit = {}
    ) {
        if (playlistId == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) {
            val matchingCloudSong = _cloudSongs.value.firstOrNull { cloudSong ->
                cloudSong.id.hashCode().toLong() == songId || cloudSong.id == songId.toString()
            }
            if (matchingCloudSong != null) {
                cacheDownloads.removeSingleSong(matchingCloudSong.id)
                onResult(true)
            } else {
                onResult(false)
            }
            return
        }
        viewModelScope.launch {
            val isCurrentLoadedPlaylist = loadedPlaylistId?.removePrefix("VL") == playlistId.removePrefix("VL")
            val matchingCloudSong = _cloudSongs.value.firstOrNull { cloudSong ->
                cloudSong.id.hashCode().toLong() == songId || cloudSong.id == songId.toString()
            }
            val removed = musicRepository.removeSongFromPlaylist(
                playlistId = playlistId,
                songId = songId,
                videoIdHint = matchingCloudSong?.id,
                setVideoIdHint = if (isCurrentLoadedPlaylist) matchingCloudSong?.setVideoId else null
            )
            if (removed && isCurrentLoadedPlaylist) {
                _cloudSongs.value = _cloudSongs.value.filter { cloudSong ->
                    cloudSong.id.hashCode().toLong() != songId && cloudSong.id != songId.toString()
                }
            }
            onResult(removed)
        }
    }

    fun deletePlaylist(playlistId: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val deleted = musicRepository.deletePlaylist(playlistId)
            if (deleted) {
                runCatching { BibliotecaUiPreferences.removePin(context, "playlist", playlistId) }
            }
            onResult(deleted)
        }
    }

    fun updatePlaylist(id: String, name: String, uri: Uri?) {
        viewModelScope.launch {
            musicRepository.updatePlaylist(id, name, uri)
        }
    }

    fun createPlaylistWithSongs(name: String, artworkSourceUri: Uri?, songIds: List<Long>) {
        viewModelScope.launch {
            musicRepository.createPlaylistWithSongs(name, artworkSourceUri, songIds)
        }
    }

    fun exportPlaylist(targetUri: Uri, songs: List<Song>, format: String) {
        viewModelScope.launch {
            _exportState.value = PlaylistExportResult.Loading
            val result = exportService.exportPlaylist(targetUri, songs, format)
            _exportState.value = if (result.isSuccess) {
                PlaylistExportResult.Success
            } else {
                PlaylistExportResult.Error(result.exceptionOrNull()?.message ?: "Error exportando playlist")
            }
        }
    }

    fun clearExportState() {
        _exportState.value = PlaylistExportResult.Idle
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return musicRepository.getAlbumArtUri(albumId)
    }
}
