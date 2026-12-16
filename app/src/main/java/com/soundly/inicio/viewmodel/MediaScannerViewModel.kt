package com.soundly.inicio.viewmodel

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.model.MusicScanReport
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class FolderGroup(
    val folderPath: String,
    val songs: List<Song>
)

enum class DialogSection {
    Scan, Folders, Songs
}

@Immutable
data class MediaScannerUiState(
    val ignoreTempFolders: Boolean = true,
    val ignoreShortAudios: Boolean = false,
    val showControlDialog: Boolean = false,
    val dialogSection: DialogSection = DialogSection.Scan,
    val isScanning: Boolean = false,
    val scanReport: MusicScanReport? = null,
    val folderGroups: List<FolderGroup> = emptyList(),
    val selectedFolder: FolderGroup? = null,
    val discoveredSongs: List<String> = emptyList(),
    val blockedFolders: Set<String> = emptySet(),
    val blockedSongIds: Set<Long> = emptySet()
)

@HiltViewModel
class MediaScannerViewModel @Inject constructor(
    private val repository: MusicRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MediaScannerUiState())
    val uiState: StateFlow<MediaScannerUiState> = _uiState.asStateFlow()

    init {
        loadSettings()
    }

    fun loadSettings() {
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) {
                repository.getCurrentScannerSettings()
            }
            _uiState.update {
                it.copy(
                    ignoreTempFolders = settings.ignoreTempFolders,
                    ignoreShortAudios = settings.ignoreShortAudios,
                    blockedFolders = settings.blockedFolders.toSet(),
                    blockedSongIds = settings.blockedSongIds.toSet()
                )
            }
        }
    }

    fun toggleIgnoreTempFolders(value: Boolean) {
        _uiState.update { it.copy(ignoreTempFolders = value) }
    }

    fun toggleIgnoreShortAudios(value: Boolean) {
        _uiState.update { it.copy(ignoreShortAudios = value) }
    }

    fun toggleFolderBlock(folderPath: String) {
        _uiState.update { currentState ->
            val updatedFolders = if (folderPath in currentState.blockedFolders) {
                currentState.blockedFolders - folderPath
            } else {
                currentState.blockedFolders + folderPath
            }
            currentState.copy(blockedFolders = updatedFolders)
        }
    }

    fun toggleSongBlock(songId: Long) {
        _uiState.update { currentState ->
            val updatedSongs = if (songId in currentState.blockedSongIds) {
                currentState.blockedSongIds - songId
            } else {
                currentState.blockedSongIds + songId
            }
            currentState.copy(blockedSongIds = updatedSongs)
        }
    }

    fun loadFoldersForManage() {
        viewModelScope.launch {
            val grouped = withContext(Dispatchers.Default) {
                val songs = repository.getLastScannedSourceSongs()
                songs
                    .groupBy { song ->
                        val normalized = song.path.replace('\\', '/')
                        normalized.substringBeforeLast('/', missingDelimiterValue = normalized)
                    }
                    .map { (folder, folderSongs) ->
                        FolderGroup(
                            folderPath = folder,
                            songs = folderSongs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }),
                        )
                    }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.folderPath })
            }

            _uiState.update {
                it.copy(
                    folderGroups = grouped,
                    dialogSection = DialogSection.Folders
                )
            }
        }
    }

    fun openFolderSongs(folderGroup: FolderGroup) {
        _uiState.update {
            it.copy(
                selectedFolder = folderGroup,
                dialogSection = DialogSection.Songs
            )
        }
    }

    fun setDialogSection(section: DialogSection) {
        _uiState.update { it.copy(dialogSection = section) }
    }

    fun dismissDialog() {
        if (!_uiState.value.isScanning) {
            _uiState.update { it.copy(showControlDialog = false) }
        }
    }

    fun startScan() {
        _uiState.update {
            it.copy(
                showControlDialog = true,
                dialogSection = DialogSection.Scan,
                selectedFolder = null,
                isScanning = true,
                scanReport = null,
                discoveredSongs = emptyList()
            )
        }

        viewModelScope.launch {
            val currentState = _uiState.value
            val ringBuffer = ArrayDeque<String>(144)
            var lastEmitMs = 0L

            val report = repository.scanSongs(
                ignoreTempFolders = currentState.ignoreTempFolders,
                ignoreShortAudios = currentState.ignoreShortAudios,
                manuallyBlockedFolders = currentState.blockedFolders,
                manuallyBlockedSongIds = currentState.blockedSongIds
            ) { batch ->
                for (entry in batch) {
                    if (ringBuffer.size >= 140) ringBuffer.removeFirst()
                    ringBuffer.addLast(entry)
                }
                val now = SystemClock.uptimeMillis()
                if (now - lastEmitMs >= 64L) {
                    lastEmitMs = now
                    val snapshot = ringBuffer.toList()
                    _uiState.update { it.copy(discoveredSongs = snapshot) }
                }
            }

            val finalSnapshot = ringBuffer.toList()
            _uiState.update {
                it.copy(
                    discoveredSongs = finalSnapshot,
                    scanReport = report,
                    isScanning = false
                )
            }
        }
    }

    fun confirmScan(onScanConfirmed: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.setScanConfirmed(true)
            }
            _uiState.update { it.copy(showControlDialog = false) }
            onScanConfirmed()
        }
    }
}
