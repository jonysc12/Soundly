package com.soundly.feature.library.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Playlist
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MoodDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val cloudRepository: CloudRepository
) : ViewModel() {

    private val _cloudSongs = MutableStateFlow<List<CloudSong>>(emptyList())
    val cloudSongs: StateFlow<List<CloudSong>> = _cloudSongs.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private var loadedMoodId: String? = null
    private var loadJob: Job? = null

    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun loadMoodDetail(moodId: String, title: String) {
        if (loadedMoodId == moodId && (loadJob?.isActive == true || _cloudSongs.value.isNotEmpty())) return
        loadJob?.cancel()
        if (loadedMoodId != moodId) {
            _cloudSongs.value = emptyList()
        }
        loadedMoodId = moodId
        loadJob = viewModelScope.launch {
            _isCloudLoading.value = true
            try {
                val songsList = withContext(Dispatchers.IO) {
                    cloudRepository.getPlaylistDetail(moodId, title, "YouTube Music")
                }
                if (loadedMoodId == moodId && songsList.isNotEmpty()) {
                    _cloudSongs.value = songsList
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("MoodDetailVM", "Error loading mood detail for $moodId: ${e.message}", e)
            } finally {
                if (loadedMoodId == moodId) {
                    _isCloudLoading.value = false
                }
            }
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
}
