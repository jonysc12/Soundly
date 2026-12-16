package com.soundly.feature.library.pages

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.biblioteca.BibliotecaUiPreferences
import com.soundly.feature.library.LibraryUiPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FolderDetailViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val favoriteFolderPaths: StateFlow<Set<String>> = LibraryUiPreferences.favoriteFoldersFlow(context)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<List<Playlist>> = musicRepository.userPlaylistsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> = musicRepository.playlistMembershipBySongFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun getSongsForFolder(folderPath: String): Flow<List<Song>> {
        return musicRepository.libraryCatalogFlow
            .map { cat -> cat.songsByFolderPath[folderPath].orEmpty() }
            .distinctUntilChanged()
    }

    fun toggleFolderFavorite(folderPath: String) {
        viewModelScope.launch {
            val wasFavorite = folderPath in favoriteFolderPaths.value
            LibraryUiPreferences.toggleFavoriteFolder(context, folderPath)
            if (wasFavorite) {
                val pinned = BibliotecaUiPreferences.pinnedIdsFlow(context, "folder").first()
                if (folderPath in pinned) {
                    BibliotecaUiPreferences.removePin(context, "folder", folderPath)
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

    fun getAlbumArtUri(albumId: Long): Uri {
        return musicRepository.getAlbumArtUri(albumId)
    }
}
