package com.soundly.cloud

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SoundlyCloudViewModel @Inject constructor(
    private val cloudRepository: CloudRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var suggestionJob: Job? = null

    private var cachedTrendingSection: CloudHomeSection? = null

    private fun localizedContext(): Context {
        val ctx = cloudRepository.appContext
        return runCatching { ContextCompat.getContextForLanguage(ctx) }.getOrDefault(ctx)
    }

    init {
        android.util.Log.i("SoundlyCloudViewModel", "Inicializando SoundlyCloudViewModel. Cargando contenido principal y tendencias.")
        // Cargar home y canciones tendencia al inicio
        loadTrending()
        loadHome()
    }

    fun loadHome() {
        viewModelScope.launch {
            android.util.Log.d("SoundlyCloudViewModel", "Iniciando carga de secciones principales para inicio")
            _uiState.update { it.copy(isHomeLoading = true) }
            try {
                cloudRepository.getHomeSectionsFlow()
                    .collect { section ->
                        android.util.Log.d("SoundlyCloudViewModel", "Sección de inicio recibida: ${section.title}")
                        _uiState.update { state ->
                            val currentWithoutTrending = state.homeSections.filterNot { it.pageName == "TRENDING_SECTION" }
                            val updatedSections = (currentWithoutTrending + section)
                                .distinctBy { it.title.lowercase().trim().replace(" ", "") }
                            val finalSections = listOfNotNull(cachedTrendingSection) + updatedSections
                            state.copy(homeSections = finalSections, isHomeLoading = false)
                        }
                    }
            } catch (e: Exception) {
                android.util.Log.e("SoundlyCloudViewModel", "Error al cargar contenido de inicio: ${e.message}", e)
                _uiState.update { it.copy(isHomeLoading = false) }
            } finally {
                _uiState.update { it.copy(isHomeLoading = false) }
            }
        }
    }

    private fun loadTrending() {
        viewModelScope.launch {
            android.util.Log.d("SoundlyCloudViewModel", "Cargando canciones en tendencia")
            val trending = cloudRepository.getTrendingSongs()
            if (trending.isNotEmpty()) {
                android.util.Log.d("SoundlyCloudViewModel", "Se obtuvieron ${trending.size} canciones en tendencia")
                val trendingItems = trending.map { song ->
                    CloudHomeItem(
                        id = song.id,
                        title = song.title,
                        subtitle = song.artist,
                        thumbnailUrl = song.thumbnailUrl,
                        type = ResultType.SONG,
                        videoUrl = song.videoUrl
                    )
                }
                val trendingSection = CloudHomeSection(
                    title = localizedContext().getString(R.string.cloud_trending_title),
                    items = trendingItems,
                    pageName = "TRENDING_SECTION"
                )
                cachedTrendingSection = trendingSection

                _uiState.update { state ->
                    val currentWithoutTrending = state.homeSections.filterNot { it.pageName == "TRENDING_SECTION" }
                    val finalSections = listOf(trendingSection) + currentWithoutTrending
                    state.copy(
                        results = if (state.results.isEmpty()) trending else state.results,
                        homeSections = finalSections
                    )
                }
                // La resolución de URL se hace just-in-time al reproducir (sin prefetch masivo).
            }
        }
    }

    fun onQueryChanged(newQuery: String) {
        android.util.Log.d("SoundlyCloudViewModel", "Cambio en la consulta de búsqueda: '$newQuery'")
        _uiState.update { it.copy(query = newQuery, isSearchCommitted = false) }
        suggestionJob?.cancel()
        if (newQuery.length > 1) {
            suggestionJob = viewModelScope.launch {
                kotlinx.coroutines.delay(300)
                val suggestions = cloudRepository.getSuggestions(newQuery)
                android.util.Log.d("SoundlyCloudViewModel", "Sugerencias obtenidas: ${suggestions.size}")
                _uiState.update { it.copy(suggestions = suggestions) }
            }
        } else {
            _uiState.update { it.copy(suggestions = emptyList()) }
        }
    }

    fun onBackToSearch() {
        android.util.Log.d("SoundlyCloudViewModel", "Navegando hacia atrás en la interfaz de búsqueda")
        _uiState.update { 
            if (it.artistDetailState != null) {
                it.copy(artistDetailState = null)
            } else if (it.detailState != null) {
                it.copy(detailState = null)
            } else {
                it.copy(
                    isSearchCommitted = false,
                    results = emptyList(),
                    suggestions = emptyList()
                )
            }
        }
        if (!_uiState.value.isSearchCommitted) loadTrending()
    }

    fun loadDetail(id: String, title: String, uploader: String, thumbnailUrl: String, type: ResultType) {
        android.util.Log.i("SoundlyCloudViewModel", "Cargando detalle de $type: '$title' (ID: $id)")
        _uiState.update { 
            it.copy(detailState = DetailUiState(id, title, uploader, thumbnailUrl, isLoading = true, type = type))
        }
        
        viewModelScope.launch {
            try {
                val songs = cloudRepository.getPlaylistDetail(id, title, uploader)
                android.util.Log.i("SoundlyCloudViewModel", "Detalle cargado exitosamente con ${songs.size} canciones")
                _uiState.update { 
                    it.copy(detailState = it.detailState?.copy(items = songs, isLoading = false))
                }
                // La resolución de URL se hace just-in-time al reproducir (sin prefetch masivo).
            } catch (e: Exception) {
                android.util.Log.e("SoundlyCloudViewModel", "Error al cargar detalle de $id: ${e.message}", e)
                _uiState.update { it.copy(detailState = it.detailState?.copy(isLoading = false)) }
            }
        }
    }

    fun onCategorySelected(category: SearchCategory) {
        android.util.Log.d("SoundlyCloudViewModel", "Seleccionada categoría de búsqueda: ${category.name}")
        _uiState.update { it.copy(selectedCategory = category) }
        if (_uiState.value.isSearchCommitted && _uiState.value.query.isNotBlank()) {
            search(_uiState.value.query)
        }
    }

    fun search(query: String) {
        if (query.isBlank()) return
        
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val input = query.trim()
            android.util.Log.i("SoundlyCloudViewModel", "Iniciando búsqueda para: '$input' en categoría: ${_uiState.value.selectedCategory.name}")
            _uiState.update { 
                it.copy(
                    query = input,
                    isLoading = true, 
                    error = null, 
                    isSearchCommitted = true,
                    suggestions = emptyList()
                )
            }

            if (isYouTubeUrl(input) && input.contains("list=")) {
                loadPlaylistFromUrl(input)
                return@launch
            }

            try {
                val results = cloudRepository.search(input, _uiState.value.selectedCategory)
                android.util.Log.i("SoundlyCloudViewModel", "Búsqueda finalizada. Se encontraron ${results.size} resultados")
                _uiState.update { it.copy(results = results, isLoading = false) }
                // La resolución de URL se hace just-in-time al reproducir (sin prefetch masivo).
            } catch (e: Exception) {
                android.util.Log.e("SoundlyCloudViewModel", "Error durante la búsqueda: ${e.message}", e)
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }

    private suspend fun loadPlaylistFromUrl(url: String) {
        try {
            android.util.Log.i("SoundlyCloudViewModel", "Procesando enlace de playlist: $url")
            val detail = cloudRepository.getPlaylistInfo(url)
            if (detail.id.isNotEmpty()) {
                _uiState.update { it.copy(detailState = detail.copy(isLoading = true), isLoading = false) }
                loadDetail(detail.id, detail.title, detail.uploader, detail.thumbnailUrl, ResultType.PLAYLIST)
            } else {
                _uiState.update { it.copy(isLoading = false, error = localizedContext().getString(R.string.cloud_playlist_info_error)) }
            }
        } catch (e: Exception) {
            android.util.Log.e("SoundlyCloudViewModel", "Error al cargar la playlist desde URL: ${e.message}", e)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = localizedContext().getString(R.string.loading_playlist_error, e.message ?: "")
                )
            }
        }
    }

    private fun isYouTubeUrl(text: String): Boolean = text.contains("youtube.com") || text.contains("youtu.be")

    fun loadArtistDetail(artist: Artist) {
        android.util.Log.i("SoundlyCloudViewModel", "Cargando detalle de artista: ${artist.name}")
        _uiState.update { it.copy(artistDetailState = ArtistDetailUiState(isLoading = true, name = artist.name, avatarUrl = artist.thumbnailUrl)) }
        viewModelScope.launch(Dispatchers.IO) {
            val detail = cloudRepository.getArtistDetail(artist)
            _uiState.update { it.copy(artistDetailState = detail) }
        }
    }

    internal suspend fun downloadSong(context: Context, song: Song, onProgress: (Int) -> Unit = {}) {
        android.util.Log.i("SoundlyCloudViewModel", "Solicitando descarga de canción: ${song.title} (${song.id})")
        cloudRepository.downloadSong(context, song, onProgress)
    }

    fun downloadPlaylist(context: Context, songs: List<Song>) {
        android.util.Log.i("SoundlyCloudViewModel", "Solicitando descarga masiva de playlist (${songs.size} canciones)")
        viewModelScope.launch {
            songs.forEach { song ->
                cloudRepository.downloadSong(context, song)
                kotlinx.coroutines.delay(500)
            }
        }
    }
}
