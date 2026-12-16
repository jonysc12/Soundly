package com.soundly.feature.library.pages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.player.PlaybackViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Base común para las pantallas de detalle en la nube (Nuevos lanzamientos, Rankings,
 * Estados de ánimo y géneros, Podcasts). Carga las secciones del [browseId] indicado y
 * expone los flujos compartidos (favoritos, playlists, membresía) que consume la UI.
 */
abstract class BaseCloudDetailViewModel(
    protected val musicRepository: MusicRepository,
    protected val cloudRepository: CloudRepository
) : ViewModel() {

    private val _sections = MutableStateFlow<ImmutableList<CloudHomeSection>>(persistentListOf())
    val sections: StateFlow<ImmutableList<CloudHomeSection>> = _sections.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasLoaded = MutableStateFlow(false)
    val hasLoaded: StateFlow<Boolean> = _hasLoaded.asStateFlow()

    private var loadJob: Job? = null
    private var playJob: Job? = null

    val favoriteSongIds: StateFlow<Set<Long>> = musicRepository.favoriteSongIdsFlow

    val userPlaylists: StateFlow<ImmutableList<Playlist>> = musicRepository.userPlaylistsFlow
        .map { it.toImmutableList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    val playlistMembershipBySong: StateFlow<Map<Long, Set<String>>> =
        musicRepository.playlistMembershipBySongFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** browseId de YouTube Music que alimenta la pantalla. */
    protected abstract val browseId: String

    /** Etiqueta de origen usada en logs y parseo. */
    protected abstract val pageLabel: String

    fun loadSections(forceRefresh: Boolean = false) {
        if (_isLoading.value && !forceRefresh) return
        if (!forceRefresh && _hasLoaded.value && _sections.value.isNotEmpty()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                _sections.value = withContext(Dispatchers.IO) {
                    cloudRepository.getBrowseSections(browseId, pageLabel).toImmutableList()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("CloudDetailVM", "[$pageLabel] Error cargando secciones: ${e.message}", e)
            } finally {
                _hasLoaded.value = true
                _isLoading.value = false
            }
        }
    }

    fun toggleSongFavorite(songId: Long) {
        viewModelScope.launch { musicRepository.toggleSongFavorite(songId) }
    }

    fun addSongToPlaylist(playlistId: String, songId: Long) {
        viewModelScope.launch { musicRepository.addSongToPlaylist(playlistId, songId) }
    }

    /**
     * Inicia la reproducción de inmediato delegando la resolución única (offline caché -> memo ->
     * camino rápido -> fallback) y la cancelación de taps previos a [PlaybackManager.play].
     */
    fun playCloudItem(
        item: CloudHomeItem,
        playbackViewModel: PlaybackViewModel,
        queueItems: List<CloudHomeItem> = listOf(item)
    ) {
        playJob?.cancel()
        val toLocalSong: (CloudHomeItem) -> Song = { target ->
            val videoUrl = if (target.videoUrl.isNotEmpty()) target.videoUrl
            else "https://www.youtube.com/watch?v=${target.id}"
            val cached = cloudRepository.getCachedSong(target.id)
            Song(
                id = target.id.hashCode().toLong(),
                title = cached?.title?.takeIf { it.isNotBlank() && it != "Cloud Track" } ?: target.title,
                artist = cached?.artist?.takeIf { it.isNotBlank() && it != "YouTube Music" } ?: target.subtitle,
                artistId = 0L,
                album = "",
                albumId = 0L,
                dateAdded = 0L,
                duration = (cached?.durationSeconds?.takeIf { it > 0 } ?: 0L) * 1000L,
                path = cached?.streamUrl?.takeIf { it.isNotBlank() } ?: videoUrl,
                thumbnailUrl = cached?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: target.thumbnailUrl
            )
        }
        val localSong = toLocalSong(item)
        val queue = if (queueItems.size <= 1) {
            listOf(localSong)
        } else {
            queueItems.map(toLocalSong).ifEmpty { listOf(localSong) }
        }
        playbackViewModel.play(localSong, queue)
    }
}
