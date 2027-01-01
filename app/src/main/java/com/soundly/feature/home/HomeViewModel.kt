package com.soundly.feature.home

import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.R
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.SearchCategory
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.UserSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Immutable
data class HomeUiState(
    val discoverAlbums: ImmutableList<Album> = persistentListOf(),
    val recents: ImmutableList<HomeRecentItem> = persistentListOf(),
    val recentlyPlayed: ImmutableList<Song> = persistentListOf(),
    val mostListenedArtists: ImmutableList<Artist> = persistentListOf(),
    val recentlyAdded: ImmutableList<Song> = persistentListOf(),
    val recommendedSongs: ImmutableList<Song> = persistentListOf(),
    val monthlyRecapSongs: ImmutableList<Song> = persistentListOf(),
    val isRecapPeriod: Boolean = false,
    val userPlaylists: ImmutableList<Playlist> = persistentListOf(),
    val cloudRecommendations: ImmutableList<com.soundly.cloud.Song> = persistentListOf(),
    val cloudSections: ImmutableList<com.soundly.cloud.CloudHomeSection> = persistentListOf(),
    val cloudSectionsWithType: ImmutableList<CloudSectionDisplay> = persistentListOf(),
    /**
     * Índice (dentro de [cloudSectionsWithType]) de la última estantería que
     * representa playlists del usuario. "Recientes" se pinta justo después.
     * -1 = antes de todas las secciones (no hay playlists en el feed).
     */
    val recentsAfterCloudIndex: Int = -1,
    val userProfile: com.soundly.cloud.YouTubeProfile? = null,
    val sectionsOrder: ImmutableList<HomeSectionType> = persistentListOf(),
    val hiddenSections: ImmutableSet<HomeSectionType> = persistentSetOf(),
    val sectionStyles: ImmutableMap<HomeSectionType, HomeSectionStyle> = persistentMapOf(),
    val isOrderCustomized: Boolean = false,
    val showSubtitles: Boolean = true,
    val useLegacyAlbumDesigns: Boolean = false,
    val isCloudEnabled: Boolean = true,
    val isInfiniteLoading: Boolean = false,
    val isLoading: Boolean = true,
    /** true mientras YouTube Music sigue entregando secciones del Home (oleadas 1 y 2). */
    val isCloudLoading: Boolean = true,
    val isGuestMode: Boolean = false,
    val homeParams: String? = null,
    val homeFilterChips: ImmutableList<HomeFilterChip> = HomeFilters.CHIPS
)

/** Chip de filtro del Home: etiqueta visible + blob `params` de InnerTube (null = vista por defecto). */
@Immutable
data class HomeFilterChip(
    val label: String,
    val params: String?,
    @StringRes val labelRes: Int = 0,
)

/**
 * Vistas del Home que YouTube Music expone reenviando el mismo `browseId = FEmusic_home`
 * con distintos `params` (blobs protobuf base64url). Cada una devuelve secciones
 * personalizadas diferentes/adicionales. Mismos valores que usa SimpMusic.
 */
object HomeFilters {
    const val RELAX = "ggM8SgQIBxADSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val SLEEP = "ggM8SgQIBxABSgQIBRADSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val ENERGIZE = "ggM8SgQIBxABSgQIBRABSgQICRADSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val SAD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChADSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val ROMANCE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRADSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val FEEL_GOOD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBADSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
    const val WORKOUT = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBADSgQIDhABSgQIAxABSgQIBhAB"
    const val PARTY = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhADSgQIAxABSgQIBhAB"
    const val COMMUTE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxADSgQIBhAB"
    const val FOCUS = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAD"

    val CHIPS: ImmutableList<HomeFilterChip> = persistentListOf(
        HomeFilterChip("All", null, R.string.home_filter_all),
        HomeFilterChip("Relax", RELAX, R.string.home_filter_relax),
        HomeFilterChip("Sleep", SLEEP, R.string.home_filter_sleep),
        HomeFilterChip("Energize", ENERGIZE, R.string.home_filter_energize),
        HomeFilterChip("Sad", SAD, R.string.home_filter_sad),
        HomeFilterChip("Romance", ROMANCE, R.string.home_filter_romance),
        HomeFilterChip("Feel good", FEEL_GOOD, R.string.home_filter_feel_good),
        HomeFilterChip("Workout", WORKOUT, R.string.home_filter_workout),
        HomeFilterChip("Party", PARTY, R.string.home_filter_party),
        HomeFilterChip("Commute", COMMUTE, R.string.home_filter_commute),
        HomeFilterChip("Focus", FOCUS, R.string.home_filter_focus)
    )

    fun localizedChips(context: Context): ImmutableList<HomeFilterChip> {
        val localized = runCatching { ContextCompat.getContextForLanguage(context) }.getOrDefault(context)
        return CHIPS.map { chip ->
            if (chip.labelRes != 0) chip.copy(label = localized.getString(chip.labelRes)) else chip
        }.toImmutableList()
    }
}

/** Tipo de visualización pre-calculado para evitar múltiples contains() en cada recomposición */
enum class CloudSectionDisplayType { TRENDING, QUICK_PICKS, MIXED, STANDARD }

@Immutable
data class CloudSectionDisplay(
    val section: com.soundly.cloud.CloudHomeSection,
    val displayType: CloudSectionDisplayType
)

/**
 * Una entrada de la sección "Recientes" (estilo BitChord). El mismo modelo sirve
 * para el historial local (con [song] y [artUri]) y para el historial de la cuenta
 * de YouTube Music en modo online ([cloudItem] con su miniatura remota).
 */
@Immutable
data class HomeRecentItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artUri: Uri? = null,
    val thumbnailUrl: String? = null,
    val song: Song? = null,
    val cloudItem: com.soundly.cloud.CloudHomeItem? = null
)

fun com.soundly.cloud.CloudHomeSection.classifyDisplayType(): CloudSectionDisplayType {
    val title = this.title
    return when {
        isMyPlaylistsShelf() || isFromLibraryShelf() -> CloudSectionDisplayType.STANDARD

        title.contains("tendencias", ignoreCase = true) ||
        title.contains("trending", ignoreCase = true) ||
        title.contains("éxitos", ignoreCase = true) ||
        this.pageName == "TRENDING_SECTION" -> CloudSectionDisplayType.TRENDING

        title.contains("selección", ignoreCase = true) ||
        title.contains("quick", ignoreCase = true) ||
        title.contains("picks", ignoreCase = true) ||
        title.contains("preferidas", ignoreCase = true) ||
        title.contains("favoritos", ignoreCase = true) -> CloudSectionDisplayType.QUICK_PICKS

        title.contains("Listen again", ignoreCase = true) ||
        title.contains("Escuchar de nuevo", ignoreCase = true) ||
        title.contains("Volver a escuchar", ignoreCase = true) ||
        title.contains("Vuelve a escuchar", ignoreCase = true) ||
        title.contains("Escuchados recientemente", ignoreCase = true) ||
        title.contains("Recientes", ignoreCase = true) ||
        (this.items.any { it.type == com.soundly.cloud.ResultType.ALBUM || it.id.startsWith("MPREb_") || it.id.startsWith("OLAK5uy_") } &&
         this.items.any { it.type == com.soundly.cloud.ResultType.ARTIST || it.id.startsWith("UC") }) -> CloudSectionDisplayType.MIXED

        else -> CloudSectionDisplayType.STANDARD
    }
}

internal fun com.soundly.cloud.CloudHomeSection.isMyPlaylistsShelf(): Boolean =
    pageName.equals("MIS_LISTAS", ignoreCase = true) ||
        pageName.equals("USER_PLAYLISTS", ignoreCase = true) ||
        title.trim().equals("Mis listas", ignoreCase = true) ||
        title.trim().equals("My playlists", ignoreCase = true)

internal fun com.soundly.cloud.CloudHomeSection.isFromLibraryShelf(): Boolean =
    title.startsWith("De tu biblioteca", ignoreCase = true) ||
        title.startsWith("From your library", ignoreCase = true) ||
        title.startsWith("Canciones de tu biblioteca", ignoreCase = true) ||
        title.startsWith("En tu biblioteca", ignoreCase = true)

fun com.soundly.cloud.CloudHomeSection.toDisplay(): CloudSectionDisplay =
    CloudSectionDisplay(section = this, displayType = classifyDisplayType())

@HiltViewModel
class HomeViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val repository: MusicRepository,
    private val cloudRepository: com.soundly.cloud.CloudRepository,
    private val userSettingsRepository: UserSettingsRepository,
    private val tasteProfileRepository: TasteProfileRepository,
) : ViewModel() {

    private var lastChipsLocaleKey: String? = null
    private var cachedLocalizedChips: ImmutableList<HomeFilterChip>? = null

    private fun currentFilterChips(): ImmutableList<HomeFilterChip> {
        val localized = runCatching { ContextCompat.getContextForLanguage(appContext) }.getOrDefault(appContext)
        val localeKey = localized.resources.configuration.locales.toLanguageTags()
        val cached = cachedLocalizedChips
        if (cached != null && lastChipsLocaleKey == localeKey) return cached
        return HomeFilters.localizedChips(localized).also {
            lastChipsLocaleKey = localeKey
            cachedLocalizedChips = it
        }
    }

    private val _uiState = MutableStateFlow(HomeUiState(homeFilterChips = currentFilterChips()))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /**
     * Modo de vista de la sección "Recientes" (filas compactas o tarjetas). Se
     * persiste en ajustes para conservarlo entre sesiones, igual que BitChord.
     * Vive fuera de [HomeUiState] para no forzar la reconstrucción de todo el
     * estado del Home cada vez que se pulsa el conmutador.
     */
    val recentsLayout: StateFlow<com.soundly.data.repository.HomeRecentsLayout> =
        userSettingsRepository.homeRecentsLayoutFlow

    private val _cloudSections = MutableStateFlow<List<com.soundly.cloud.CloudHomeSection>>(emptyList())

    /** Estantería editorial "Top Picks for You" (BitChord), con caché por hora en disco. */
    private val _topPicks = MutableStateFlow<ImmutableList<TopPick>>(persistentListOf())
    val topPicks: StateFlow<ImmutableList<TopPick>> = _topPicks.asStateFlow()

    private val _isTopPicksLoading = MutableStateFlow(false)
    val isTopPicksLoading: StateFlow<Boolean> = _isTopPicksLoading.asStateFlow()

    private val _loadingTopPickId = MutableStateFlow<String?>(null)
    val loadingTopPickId: StateFlow<String?> = _loadingTopPickId.asStateFlow()

    /**
     * Señal booleana de presencia para que `HomePage` no recomponga todo su árbol cada vez que
     * cambia `loadingTopPickId` o se rotan las tarjetas de Top Picks.
     */
    val hasTopPicksContent: StateFlow<Boolean> = combine(_topPicks, _isTopPicksLoading) { picks, loading ->
        picks.isNotEmpty() || loading
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val topPicksUserName: StateFlow<String?> = com.soundly.inicio.data.ProfilePreferences
        .getProfileFlow(appContext)
        .map { (name, _, _) -> name.takeIf { it.isNotBlank() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var topPicksJob: Job? = null
    private var topPickClickJob: Job? = null
    private var topPicksRefreshNonce = 0L
    private val topPicksHistoryLock = Any()
    private val recentTopPickIds = ArrayDeque<String>()
    private val recentTopPickArtistKeys = ArrayDeque<String>()
    private val topPicksArtistDetailCache = ConcurrentHashMap<String, com.soundly.cloud.ArtistDetailUiState>()
    @Volatile private var cachedTopPicksKey: String? = null
    @Volatile private var cachedSubscribedArtists: List<com.soundly.cloud.Artist> = emptyList()
    @Volatile private var cachedSubscribedIdentity: String? = null

    /** true mientras se recibe el Home completo de YouTube Music (oleada 1 + oleada 2). */
    private val _isCloudLoading = MutableStateFlow(true)

    /** Vista del Home seleccionada (params InnerTube). Vacío = vista por defecto "Todo". */
    private val _homeParams = MutableStateFlow("")

    /** Token de refresh manual (pull-to-refresh) acoplado al flujo principal de carga. */
    private data class HomeRefreshTrigger(
        val version: Long = 0L,
        val forceRefresh: Boolean = false,
        val completion: CompletableDeferred<Unit>? = null,
    )

    private val _refreshTrigger = MutableStateFlow(HomeRefreshTrigger())

    /** Token de la siguiente página de FEmusic_home. Null = no hay más estanterías. */
    val homeContinuation: StateFlow<String?> = cloudRepository.homeContinuation

    private val loadMoreMutex = Mutex()
    @Volatile private var homeLoadGeneration = 0
    @Volatile private var extraHomePagesLoaded = 0
    @Volatile private var loadMorePending = false
    @Volatile private var tasteGeneration = -1
    @Volatile private var homeFeedFinished = false
    @Volatile private var recentsStale = false
    private var tasteJob: Job? = null
    private var recentsRefreshJob: Job? = null

    private val _isLoadingMore = MutableStateFlow(false)
    private val _dominantColorCache = LruCache<Long, Color>(128)
    private val _albumArtUriCache = LruCache<Long, Uri>(256)
    private val _artistTopSongsCache = LruCache<String, List<com.soundly.cloud.Song>>(64)
    private val _playlistTopSongsCache = LruCache<String, List<com.soundly.cloud.Song>>(32)
    private val libraryArtistCache = LruCache<String, CloudArtist>(32)
    private var lastCatalogVersion = 0
    private var cachedDiscoverAlbums: ImmutableList<Album> = persistentListOf()
    private var lastRecKey: Int = 0
    private var cachedOfflineRecommendations: ImmutableList<Song> = persistentListOf()
    private data class CachedCloudFeed(
        val cloudSections: List<com.soundly.cloud.CloudHomeSection>,
        val tasteProfile: LocalTasteProfile?,
        val isGuestMode: Boolean,
        val orderedCloudSections: ImmutableList<com.soundly.cloud.CloudHomeSection>,
        val wovenDisplays: ImmutableList<CloudSectionDisplay>,
        val cloudRecentsItems: List<com.soundly.cloud.CloudHomeItem>,
        val mappedCloudRecents: ImmutableList<HomeRecentItem>,
    )

    private var cachedCloudFeed: CachedCloudFeed? = null
    private var lastLocalRecentsSource: List<Song>? = null
    private var lastMappedLocalRecents: ImmutableList<HomeRecentItem> = persistentListOf()
    private var lastOnlineOrderKey: Pair<List<HomeSectionType>, Set<HomeSectionType>>? = null
    private var lastOnlineOrderValue: ImmutableList<HomeSectionType> = persistentListOf()
    private var lastOfflineOrderKey: Pair<List<HomeSectionType>, Set<HomeSectionType>>? = null
    private var lastOfflineOrderValue: ImmutableList<HomeSectionType> = persistentListOf()
    private var lastPlaylistsSource: List<Playlist>? = null
    private var lastImmutablePlaylists: ImmutableList<Playlist> = persistentListOf()

    init {
        loadHomeData()
    }

    /**
     * Rankings, lanzamientos genéricos, géneros y podcasts. No salen del gusto del
     * usuario: se quedan fuera del Home (siguen en Explorar).
     */
    private fun isExploreShelf(section: com.soundly.cloud.CloudHomeSection): Boolean {
        val page = section.pageName.uppercase()
        if (page == "NUEVOS_LANZAMIENTOS" || page == "EXITOS" || page == "GENEROS" || page == "PODCASTS" || page == "PODCAST") {
            return true
        }
        val title = section.title.lowercase()
        return title.contains("nuevo lanzamiento") ||
            title.contains("new release") ||
            title.contains("ranking") ||
            title.contains("charts") ||
            title.contains("éxitos") ||
            title.contains("estado de ánimo") ||
            title.contains("moods") ||
            title.contains("género") ||
            title.contains("genero") ||
            title.contains("genre") ||
            title.contains("podcast")
    }

    /** Vídeos, podcasts y estanterías donde el vídeo es la mayoría. El Home es música. */
    private fun com.soundly.cloud.CloudHomeSection.isNonMusicShelf(): Boolean {
        val title = this.title.lowercase()
        if (NON_MUSIC_KEYWORDS.any { title.contains(it) }) {
            return true
        }
        if (items.isEmpty()) return false
        val videos = items.count { it.type == com.soundly.cloud.ResultType.VIDEO }
        return videos > 0 && videos * 2 >= items.size
    }

    /**
     * ¿Es esta sección de la nube (parte de) el historial de escucha de la cuenta?
     * Solo estas secciones alimentan "Recientes". Lo fiable es el origen: todo lo
     * que llega de `FEmusic_history` se etiqueta como `HISTORIAL`. El título sirve
     * de respaldo para la estantería de historial del Home, pero solo con frases
     * inequívocas: "Lanzamientos recientes" o "Álbumes recientes" NO son historial
     * y no deben colarse en la lista.
     */
    private fun isRecentsSection(section: com.soundly.cloud.CloudHomeSection): Boolean {
        if (section.pageName.equals("HISTORIAL", ignoreCase = true)) return true
        val title = section.title.lowercase().trim()
        if (title == "recents" || title == "recientes") return true
        return title.contains("historial") ||
            title.contains("history") ||
            title.contains("escuchados recientemente") ||
            title.contains("escuchado recientemente") ||
            title.contains("reproducido recientemente") ||
            title.contains("escuchar de nuevo") ||
            title.contains("vuelve a escuchar") ||
            title.contains("volver a escuchar") ||
            title.contains("listen again")
    }

    /**
     * ¿Este item del historial es una canción que el usuario escuchó? "Recientes"
     * no debe mezclar álbumes, artistas ni playlists: solo pistas. El tipo del
     * parser manda; el respaldo por forma del id cubre items sin tipar.
     */
    private fun com.soundly.cloud.CloudHomeItem.isListenedTrack(): Boolean {
        if (type == com.soundly.cloud.ResultType.SONG || type == com.soundly.cloud.ResultType.VIDEO) {
            return true
        }
        return id.length == 11 &&
            !id.startsWith("MPREb_") &&
            !id.startsWith("OLAK5uy_") &&
            !id.startsWith("UC") &&
            !id.startsWith("PL") &&
            !id.startsWith("VL")
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun loadHomeData() {
        viewModelScope.launch {
            val appModeFlow = userSettingsRepository.appModeFlow

            // Explorar secciones de la nube y re-explorar cuando cambien las cookies (login/logout)
            // o la vista del Home seleccionada (params por estado de ánimo).
            launch {
                var lastLoadedParams: String? = null
                var lastLoadedCookies: String? = null
                var lastAllowExplicit: Boolean? = null
                var isFirstCloudLoad = true
                combine(
                    appModeFlow,
                    userSettingsRepository.youtubeCookiesFlow,
                    _homeParams.combine(cloudRepository.playbackSettings.map { it.allowExplicit }.distinctUntilChanged(), ::Pair),
                    _refreshTrigger,
                ) { mode, cookies, request, refreshTrigger ->
                    Pair(Triple(mode == AppMode.ONLINE, cookies, request), refreshTrigger)
                }
                    .distinctUntilChanged { old, new ->
                        old.first == new.first && old.second.version == new.second.version
                    }
                    .collectLatest { (triple, refreshTrigger) ->
                        val (shouldFetchCloud, cookies, request) = triple
                        val (homeParams, allowExplicit) = request
                        if (!shouldFetchCloud) {
                            homeLoadGeneration++
                            extraHomePagesLoaded = 0
                            tasteJob?.cancel()
                            tasteGeneration = -1
                            homeFeedFinished = true
                            _cloudSections.value = emptyList()
                            _isCloudLoading.value = false
                            _isLoadingMore.value = false
                            refreshTrigger.completion?.complete(Unit)
                            return@collectLatest
                        }

                        withContext(Dispatchers.IO) {
                            cloudRepository.updateCookies(cookies)
                        }

                        val paramsChanged = lastLoadedParams != homeParams
                        val cookiesChanged = cookies != lastLoadedCookies
                        val contentChanged = lastAllowExplicit != allowExplicit
                        lastLoadedParams = homeParams
                        lastLoadedCookies = cookies
                        lastAllowExplicit = allowExplicit
                        if (cookiesChanged || contentChanged) {
                            _artistTopSongsCache.evictAll()
                            _playlistTopSongsCache.evictAll()
                        }
                        if (cookiesChanged) {
                            libraryArtistCache.evictAll()
                            synchronized(topPicksHistoryLock) {
                                recentTopPickIds.clear()
                                recentTopPickArtistKeys.clear()
                            }
                            topPicksArtistDetailCache.clear()
                            cachedSubscribedArtists = emptyList()
                            cachedSubscribedIdentity = null
                            cachedTopPicksKey = null
                            _topPicks.value = persistentListOf()
                        }
                        if (paramsChanged || cookiesChanged || contentChanged || isFirstCloudLoad || refreshTrigger.forceRefresh) {
                            homeLoadGeneration++
                            extraHomePagesLoaded = 0
                            tasteJob?.cancel()
                            tasteGeneration = -1
                            homeFeedFinished = false
                            if (!refreshTrigger.forceRefresh) {
                                _cloudSections.update { current -> current.filterNot { it.pageName == "TASTE" } }
                            }
                        }
                        isFirstCloudLoad = false

                        if (paramsChanged || cookiesChanged || contentChanged) {
                            _cloudSections.value = emptyList()
                        }
                        if (homeParams.isEmpty() && !refreshTrigger.forceRefresh) {
                            val identityKey = cookies?.hashCode()?.toString() ?: "guest"
                            val slot = TopPicksEngine.currentHourSlot()
                            val memoryKey = "$identityKey|$slot"
                            if (cachedTopPicksKey == memoryKey && _topPicks.value.isNotEmpty()) {
                                _isTopPicksLoading.value = false
                            } else {
                                val cacheFile = java.io.File(appContext.filesDir, "top_picks_cache.json")
                                val cachedPicks = withContext(Dispatchers.IO) {
                                    TopPicksEngine.readCache(cacheFile, identityKey, slot)
                                }
                                if (cachedPicks != null) {
                                    cachedTopPicksKey = memoryKey
                                    _topPicks.value = cachedPicks.toImmutableList()
                                    _isTopPicksLoading.value = false
                                } else if (_topPicks.value.isEmpty()) {
                                    _isTopPicksLoading.value = true
                                }
                            }
                        }
                        _isCloudLoading.value = _cloudSections.value.isEmpty()

                        var completedNormally = false
                        try {
                            cloudRepository.getHomeSectionsFlow(
                                homeParams = homeParams.takeIf { it.isNotEmpty() },
                                forceRefresh = refreshTrigger.forceRefresh,
                                includeExploreShelves = false
                            )
                                .chunkedWithin(CLOUD_SECTION_BATCH_WINDOW_MS)
                                .collect { batch ->
                                    applyCloudSections(batch)
                                }
                            completedNormally = true
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.util.Log.e("HomeViewModel", "Error cargando secciones cloud del Home", e)
                            completedNormally = true
                        } finally {
                            try {
                                if (completedNormally) {
                                    _isCloudLoading.value = false
                                    homeFeedFinished = true
                                    maybeLoadTasteShelves()
                                    if (homeParams.isEmpty()) {
                                        val identityKey = cookies?.hashCode()?.toString() ?: "guest"
                                        val isSignedIn = !cookies.isNullOrBlank()
                                        val forceRebuildPicks = refreshTrigger.forceRefresh || cookiesChanged
                                        val picksJob = loadTopPicks(
                                            identity = identityKey,
                                            isSignedIn = isSignedIn,
                                            rebuild = forceRebuildPicks,
                                        )
                                        if (refreshTrigger.forceRefresh && picksJob != null) {
                                            withTimeoutOrNull(5_500L) { picksJob.join() }
                                        }
                                    }
                                }
                            } finally {
                                refreshTrigger.completion?.complete(Unit)
                            }
                        }
                    }
            }

            // Refresh ligero de Recents tras registrar una reproducción (patrón BitChord):
            // marca Recientes como obsoleto al instante y re-consulta FEmusic_history tras
            // un breve margen para que YouTube consolide la entrada.
            launch {
                cloudRepository.registeredPlays
                    .drop(1)
                    .onEach { recentsStale = true }
                    .debounce(3_500L)
                    .collectLatest {
                        refreshRecentsFromCloud(homeLoadGeneration)
                    }
            }

            // Lógica para Recap Mensual
            val calendar = java.util.Calendar.getInstance()
            val isRecapPeriod = calendar.get(java.util.Calendar.DAY_OF_MONTH) >= 25
            calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
            calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
            calendar.set(java.util.Calendar.MINUTE, 0)
            calendar.set(java.util.Calendar.SECOND, 0)
            calendar.set(java.util.Calendar.MILLISECOND, 0)
            val monthStart = calendar.timeInMillis

            val uiPrefsFlow = combine(
                userSettingsRepository.homeSectionsOrderFlow,
                userSettingsRepository.homeHiddenSectionsFlow,
                userSettingsRepository.homeSectionStylesFlow,
                userSettingsRepository.homeOrderCustomizedFlow,
                userSettingsRepository.showHomeSectionSubtitlesFlow,
                userSettingsRepository.useLegacyHomeAlbumDesignsFlow,
            ) { args ->
                @Suppress("UNCHECKED_CAST")
                HomeUiPrefs(
                    sectionsOrder = (args[0] as List<HomeSectionType>).toImmutableList(),
                    hiddenSections = (args[1] as Set<HomeSectionType>).toImmutableSet(),
                    sectionStyles = (args[2] as Map<HomeSectionType, HomeSectionStyle>).toImmutableMap(),
                    isOrderCustomized = args[3] as Boolean,
                    showSubtitles = args[4] as Boolean,
                    useLegacyAlbumDesigns = args[5] as Boolean,
                )
            }.distinctUntilChanged()

            // Separación por modo (Online vs Offline): en modo Online NO nos suscribimos a
            // libraryCatalogFlow / topSongs / recentlyAdded / monthlyRecap; en modo Offline
            // NO procesamos estanterías de la nube.
            appModeFlow
                .flatMapLatest { appMode ->
                    if (appMode == AppMode.ONLINE) {
                        combine(
                            onlineHomePlaylists(),
                            repository.observeRecentSongs(30),
                            uiPrefsFlow,
                            _cloudSections,
                            _homeParams,
                            _isCloudLoading,
                            _isLoadingMore,
                            tasteProfileRepository.tasteProfile,
                            userSettingsRepository.youtubeCookiesFlow,
                        ) { args: Array<Any?> -> args }
                            .conflate()
                            .mapLatest { args ->
                                @Suppress("UNCHECKED_CAST")
                                val playlists = args[0] as List<Playlist>
                                @Suppress("UNCHECKED_CAST")
                                val recentSongs = args[1] as List<Song>
                                val prefs = args[2] as HomeUiPrefs
                                @Suppress("UNCHECKED_CAST")
                                val cloudSections = args[3] as List<com.soundly.cloud.CloudHomeSection>
                                val homeParams = args[4] as String
                                val isCloudLoading = args[5] as Boolean
                                val isLoadingMore = args[6] as Boolean
                                val tasteProfile = args[7] as LocalTasteProfile
                                val ytCookies = args[8] as String?

                                withContext(Dispatchers.Default) {
                                    buildOnlineHomeState(
                                        playlists = playlists,
                                        recentSongs = recentSongs,
                                        prefs = prefs,
                                        cloudSections = cloudSections,
                                        homeParams = homeParams,
                                        isCloudLoading = isCloudLoading,
                                        isLoadingMore = isLoadingMore,
                                        tasteProfile = tasteProfile,
                                        isGuestMode = ytCookies.isNullOrBlank(),
                                        isRecapPeriod = isRecapPeriod,
                                    )
                                }
                            }
                    } else {
                        val monthlyRecapFlow = if (isRecapPeriod) {
                            repository.observeTopSongsInRange(monthStart, 50)
                        } else {
                            flowOf(emptyList())
                        }
                        combine(
                            repository.libraryCatalogFlow,
                            repository.userPlaylistsFlow,
                            repository.observeRecentSongs(30),
                            repository.observeTopSongs(50),
                            repository.observeRecentlyAdded(15),
                            monthlyRecapFlow,
                            uiPrefsFlow,
                            _homeParams,
                            tasteProfileRepository.tasteProfile,
                        ) { args: Array<Any?> -> args }
                            .conflate()
                            .mapLatest { args ->
                                @Suppress("UNCHECKED_CAST")
                                val catalog = args[0] as com.soundly.data.model.LibraryCatalog
                                @Suppress("UNCHECKED_CAST")
                                val playlists = args[1] as List<Playlist>
                                @Suppress("UNCHECKED_CAST")
                                val recentSongs = args[2] as List<Song>
                                @Suppress("UNCHECKED_CAST")
                                val topSongs = args[3] as List<Song>
                                @Suppress("UNCHECKED_CAST")
                                val recentlyAddedItems = args[4] as List<Song>
                                @Suppress("UNCHECKED_CAST")
                                val monthlyRecap = args[5] as List<Song>
                                val prefs = args[6] as HomeUiPrefs
                                val homeParams = args[7] as String
                                val tasteProfile = args[8] as LocalTasteProfile

                                withContext(Dispatchers.Default) {
                                    buildOfflineHomeState(
                                        catalog = catalog,
                                        playlists = playlists,
                                        recentSongs = recentSongs,
                                        topSongs = topSongs,
                                        recentlyAddedItems = recentlyAddedItems,
                                        monthlyRecap = monthlyRecap,
                                        prefs = prefs,
                                        homeParams = homeParams,
                                        tasteProfile = tasteProfile,
                                        isRecapPeriod = isRecapPeriod,
                                    )
                                }
                            }
                    }
                }
                .distinctUntilChanged()
                .catch { e ->
                    android.util.Log.e("HomeViewModel", "Error en flujo principal de loadHomeData", e)
                    _uiState.update { it.copy(isLoading = false) }
                }
                .collect { newState ->
                    _uiState.value = newState
                }
        }
    }

    private data class HomeUiPrefs(
        val sectionsOrder: ImmutableList<HomeSectionType>,
        val hiddenSections: ImmutableSet<HomeSectionType>,
        val sectionStyles: ImmutableMap<HomeSectionType, HomeSectionStyle>,
        val isOrderCustomized: Boolean,
        val showSubtitles: Boolean,
        val useLegacyAlbumDesigns: Boolean,
    )

    private fun buildOnlineHomeState(
        playlists: List<Playlist>,
        recentSongs: List<Song>,
        prefs: HomeUiPrefs,
        cloudSections: List<com.soundly.cloud.CloudHomeSection>,
        homeParams: String,
        isCloudLoading: Boolean,
        isLoadingMore: Boolean,
        tasteProfile: LocalTasteProfile,
        isGuestMode: Boolean,
        isRecapPeriod: Boolean,
    ): HomeUiState {
        val orderKey = prefs.sectionsOrder to prefs.hiddenSections
        val finalSectionsOrder = if (lastOnlineOrderKey == orderKey) {
            lastOnlineOrderValue
        } else {
            prefs.sectionsOrder.filter {
                it.supportsCloud && it !in prefs.hiddenSections
            }.toImmutableList().also {
                lastOnlineOrderKey = orderKey
                lastOnlineOrderValue = it
            }
        }
        val immutablePlaylists = if (lastPlaylistsSource === playlists) {
            lastImmutablePlaylists
        } else {
            playlists.toImmutableList().also {
                lastPlaylistsSource = playlists
                lastImmutablePlaylists = it
            }
        }

        // Memoizar el procesamiento completo de estanterías cloud: reproducir una canción dispara
        // observeRecentSongs(30) y tasteProfile en Room, pero si cloudSections/isGuestMode no
        // cambiaron (y en modo autenticado tasteProfile ni siquiera altera el feed cloud),
        // preservamos referencias idénticas (`===`) evitando reconstruir y recomponer el feed entero.
        val cached = cachedCloudFeed
        val feed = if (
            cached != null &&
            cached.cloudSections === cloudSections &&
            cached.isGuestMode == isGuestMode &&
            (!isGuestMode || cached.tasteProfile == tasteProfile)
        ) {
            cached
        } else {
            val taste = cloudSections.filter { it.pageName == "TASTE" && !it.isNonMusicShelf() }
            val homeFeedDisplay = cloudSections
                .asSequence()
                .filterNot {
                    it.pageName == "TASTE" ||
                        it.pageName.equals("HISTORIAL", ignoreCase = true) ||
                        isExploreShelf(it) ||
                        it.isNonMusicShelf()
                }
                .mapNotNull { section ->
                    val music = section.items.filter { it.type != com.soundly.cloud.ResultType.VIDEO }
                    when {
                        music.isEmpty() -> null
                        music.size == 1 && !section.isMyPlaylistsShelf() && !section.isFromLibraryShelf() -> null
                        music.size == section.items.size -> section.toDisplay()
                        else -> section.copy(items = music).toDisplay()
                    }
                }
                .sortedBy { display ->
                    when (display.displayType) {
                        CloudSectionDisplayType.MIXED -> 0
                        CloudSectionDisplayType.QUICK_PICKS -> 1
                        else -> 2
                    }
                }
                .toList()

            val wovenDisplays = if (isGuestMode) {
                val guestLocalShelf = tasteProfileRepository.synthesizeGuestMixSection(tasteProfile)
                val wovenSections = weaveTasteShelves(
                    home = homeFeedDisplay.map { it.section },
                    taste = listOfNotNull(guestLocalShelf) + taste,
                )
                CatalogAdaptationScorer.adaptGuestCloudSections(wovenSections, tasteProfile)
                    .map { it.toDisplay() }
                    .toImmutableList()
            } else {
                val tasteDisplays = taste.map { it.toDisplay() }
                weaveDisplayShelves(homeFeedDisplay, tasteDisplays).toImmutableList()
            }

            val orderedCloudSections = wovenDisplays.map { it.section }.toImmutableList()
            // Prioridad 1 (igual que BitChord): historial cronológico real de FEmusic_history
            // ("Hoy" → "Ayer" → ...), sin descartar secciones de 1 sola canción ni vídeos reproducidos.
            // Prioridad 2 (respaldo): estantería "Volver a escuchar" del Home si no hay historial.
            val historyItems = cloudSections
                .asSequence()
                .filter { it.pageName.equals("HISTORIAL", ignoreCase = true) }
                .flatMap { it.items.asSequence() }
                .filter { it.isListenedTrack() }
                .distinctBy { it.id }
                .toList()
            val cloudRecentsItems = if (historyItems.isNotEmpty()) {
                historyItems
            } else {
                orderedCloudSections
                    .asSequence()
                    .filter { isRecentsSection(it) }
                    .flatMap { it.items.asSequence() }
                    .filter { it.isListenedTrack() }
                    .distinctBy { it.id }
                    .toList()
            }

            CachedCloudFeed(
                cloudSections = cloudSections,
                tasteProfile = if (isGuestMode) tasteProfile else null,
                isGuestMode = isGuestMode,
                orderedCloudSections = orderedCloudSections,
                wovenDisplays = wovenDisplays,
                cloudRecentsItems = cloudRecentsItems,
                mappedCloudRecents = mapCloudRecents(cloudRecentsItems),
            ).also { cachedCloudFeed = it }
        }

        val recents: ImmutableList<HomeRecentItem> = when {
            isGuestMode -> {
                if (recentSongs.isNotEmpty()) {
                    if (lastLocalRecentsSource === recentSongs) {
                        lastMappedLocalRecents
                    } else {
                        mapLocalRecents(recentSongs).also {
                            lastLocalRecentsSource = recentSongs
                            lastMappedLocalRecents = it
                        }
                    }
                } else {
                    feed.mappedCloudRecents
                }
            }
            feed.mappedCloudRecents.isNotEmpty() -> feed.mappedCloudRecents
            else -> {
                if (lastLocalRecentsSource === recentSongs) {
                    lastMappedLocalRecents
                } else {
                    mapLocalRecents(recentSongs).also {
                        lastLocalRecentsSource = recentSongs
                        lastMappedLocalRecents = it
                    }
                }
            }
        }

        return HomeUiState(
            recents = recents,
            isRecapPeriod = isRecapPeriod,
            userPlaylists = immutablePlaylists,
            cloudSections = feed.orderedCloudSections,
            cloudSectionsWithType = feed.wovenDisplays,
            sectionsOrder = finalSectionsOrder,
            hiddenSections = prefs.hiddenSections,
            sectionStyles = prefs.sectionStyles,
            isOrderCustomized = prefs.isOrderCustomized,
            showSubtitles = prefs.showSubtitles,
            useLegacyAlbumDesigns = prefs.useLegacyAlbumDesigns,
            isCloudEnabled = true,
            isInfiniteLoading = isLoadingMore,
            isLoading = false,
            isCloudLoading = isCloudLoading,
            isGuestMode = isGuestMode,
            homeParams = homeParams.ifEmpty { null },
            homeFilterChips = currentFilterChips()
        )
    }

    private fun buildOfflineHomeState(
        catalog: com.soundly.data.model.LibraryCatalog,
        playlists: List<Playlist>,
        recentSongs: List<Song>,
        topSongs: List<Song>,
        recentlyAddedItems: List<Song>,
        monthlyRecap: List<Song>,
        prefs: HomeUiPrefs,
        homeParams: String,
        tasteProfile: LocalTasteProfile,
        isRecapPeriod: Boolean,
    ): HomeUiState {
        val allAlbums = catalog.albums
        val catalogVersion = catalog.songs.size * 31 + allAlbums.size
        if (catalogVersion != lastCatalogVersion || cachedDiscoverAlbums.isEmpty()) {
            cachedDiscoverAlbums = allAlbums.shuffled().take(8).toImmutableList()
            lastCatalogVersion = catalogVersion
        }

        val selectedMood = CatalogAdaptationScorer.moodFromHomeParams(homeParams)
        val topArtists = deriveTopArtists(topSongs, catalog).toImmutableList()
        val recKey = 31 * (31 * (31 * catalogVersion + recentSongs.hashCode()) + selectedMood.ordinal) + tasteProfile.hashCode()
        val recommendedItems = if (recKey == lastRecKey && cachedOfflineRecommendations.isNotEmpty()) {
            cachedOfflineRecommendations
        } else {
            deriveRecommendations(
                topSongs = topSongs,
                allSongs = catalog.songs,
                recentSongs = recentSongs,
                tasteProfile = tasteProfile,
                mood = selectedMood,
            ).toImmutableList().also {
                lastRecKey = recKey
                cachedOfflineRecommendations = it
            }
        }
        val orderKey = prefs.sectionsOrder to prefs.hiddenSections
        val finalSectionsOrder = if (lastOfflineOrderKey == orderKey) {
            lastOfflineOrderValue
        } else {
            prefs.sectionsOrder.filter {
                it.supportsLocal && it !in prefs.hiddenSections
            }.toImmutableList().also {
                lastOfflineOrderKey = orderKey
                lastOfflineOrderValue = it
            }
        }
        val mappedRecents = if (lastLocalRecentsSource === recentSongs) {
            lastMappedLocalRecents
        } else {
            mapLocalRecents(recentSongs).also {
                lastLocalRecentsSource = recentSongs
                lastMappedLocalRecents = it
            }
        }
        val immutablePlaylists = if (lastPlaylistsSource === playlists) {
            lastImmutablePlaylists
        } else {
            playlists.toImmutableList().also {
                lastPlaylistsSource = playlists
                lastImmutablePlaylists = it
            }
        }

        return HomeUiState(
            discoverAlbums = cachedDiscoverAlbums,
            recents = mappedRecents,
            recentlyPlayed = recentSongs.toImmutableList(),
            mostListenedArtists = topArtists,
            recentlyAdded = recentlyAddedItems.toImmutableList(),
            recommendedSongs = recommendedItems,
            monthlyRecapSongs = monthlyRecap.toImmutableList(),
            isRecapPeriod = isRecapPeriod,
            userPlaylists = immutablePlaylists,
            sectionsOrder = finalSectionsOrder,
            hiddenSections = prefs.hiddenSections,
            sectionStyles = prefs.sectionStyles,
            isOrderCustomized = prefs.isOrderCustomized,
            showSubtitles = prefs.showSubtitles,
            useLegacyAlbumDesigns = prefs.useLegacyAlbumDesigns,
            isCloudEnabled = false,
            isInfiniteLoading = false,
            isLoading = false,
            isCloudLoading = false,
            isGuestMode = false,
            homeParams = homeParams.ifEmpty { null },
            homeFilterChips = currentFilterChips()
        )
    }

    private fun mapLocalRecents(recentSongs: List<Song>): ImmutableList<HomeRecentItem> =
        recentSongs.map { song ->
            val hasRemoteThumb = !song.thumbnailUrl.isNullOrBlank()
            HomeRecentItem(
                id = song.id.toString(),
                title = song.title,
                subtitle = song.artist,
                artUri = if (!hasRemoteThumb) getAlbumArtUri(song.albumId) else null,
                thumbnailUrl = song.thumbnailUrl,
                song = song
            )
        }.toImmutableList()

    private fun mapCloudRecents(cloudRecentsItems: List<com.soundly.cloud.CloudHomeItem>): ImmutableList<HomeRecentItem> =
        cloudRecentsItems.map { item ->
            HomeRecentItem(
                id = item.id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                cloudItem = item
            )
        }.toImmutableList()

    private fun weaveDisplayShelves(
        home: List<CloudSectionDisplay>,
        taste: List<CloudSectionDisplay>
    ): List<CloudSectionDisplay> {
        if (taste.isEmpty()) return home
        if (home.isEmpty()) return taste
        val woven = ArrayList<CloudSectionDisplay>(home.size + taste.size)
        woven += home.first()
        var homeIndex = 1
        var tasteIndex = 0
        while (tasteIndex < taste.size || homeIndex < home.size) {
            if (tasteIndex < taste.size) woven += taste[tasteIndex++]
            if (homeIndex < home.size) woven += home[homeIndex++]
        }
        return woven
    }

    /**
     * Avisar cuando la pestaña Home vuelve a primer plano (patrón BitChord `onHomeShown`):
     * si hubo escuchas registradas mientras el usuario estaba en otra pantalla o en el reproductor,
     * refresca "Recientes" desde `FEmusic_history` sin reiniciar el resto del Home.
     */
    fun onHomeVisible() {
        if (!recentsStale) return
        val gen = homeLoadGeneration
        recentsRefreshJob?.cancel()
        recentsRefreshJob = viewModelScope.launch {
            refreshRecentsFromCloud(gen)
        }
    }

    private suspend fun refreshRecentsFromCloud(expectedGeneration: Int) {
        if (userSettingsRepository.appModeFlow.first() != AppMode.ONLINE) return
        if (_cloudSections.value.isEmpty()) return
        recentsStale = false
        try {
            val freshHistory = cloudRepository.fetchHistorySections()
            if (expectedGeneration != homeLoadGeneration) return
            if (freshHistory.isNotEmpty()) {
                // Sustituir atómicamente todas las secciones HISTORIAL en el orden exacto
                // del servidor ("Hoy" primero, incluso si acaba de crearse con 1 pista).
                _cloudSections.update { current ->
                    val nonHistory = current.filterNot { it.pageName.equals("HISTORIAL", ignoreCase = true) }
                    freshHistory + nonHistory
                }
            }
            val homeShelves = cloudRepository.getBrowseSections(
                browseId = "FEmusic_home",
                label = "HOME_API",
                params = _homeParams.value.takeIf { it.isNotEmpty() },
            )
            if (expectedGeneration != homeLoadGeneration) return
            applyCloudSections(homeShelves)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("HomeViewModel", "Refresh de Recents falló: ${e.message}")
        }
    }

    /**
     * Inserta o sustituye un lote de secciones de la nube en una sola actualización atómica,
     * evitando tormentas de reconstrucción de [HomeUiState] y recomposición del `LazyColumn`
     * cuando llegan múltiples estanterías desde caché o desde una misma respuesta HTTP.
     */
    private fun applyCloudSections(sections: List<com.soundly.cloud.CloudHomeSection>) {
        if (sections.isEmpty()) return
        val accepted = ArrayList<com.soundly.cloud.CloudHomeSection>(sections.size)
        for (section in sections) {
            val isHistory = section.pageName.equals("HISTORIAL", ignoreCase = true)
            if (!isHistory && section.pageName != "TASTE" && (isExploreShelf(section) || section.isNonMusicShelf())) {
                continue
            }
            accepted.add(section)
        }
        if (accepted.isEmpty()) return

        _cloudSections.update { current ->
            val next = current.toMutableList()
            for (newSection in accepted) {
                val existingIndex = next.indexOfFirst {
                    it.title == newSection.title && it.pageName.equals(newSection.pageName, ignoreCase = true)
                }
                if (existingIndex < 0) {
                    next.add(newSection)
                } else {
                    next[existingIndex] = newSection
                }
            }
            next
        }
        if (_isCloudLoading.value) {
            _isCloudLoading.value = false
        }
        if (homeFeedFinished) {
            maybeLoadTasteShelves()
        }
    }

    /**
     * Filas de música a partir de lo escuchado: canciones parecidas y el catálogo
     * del artista. No arranca con el primer carrusel del home: espera al historial
     * o a que termine la carga.
     */
    private fun maybeLoadTasteShelves() {
        val generation = homeLoadGeneration
        if (tasteGeneration == generation) return
        val snapshot = _cloudSections.value
        val hasCloudHistory = snapshot.any { isRecentsSection(it) && it.items.any { item -> item.isListenedTrack() && item.type != com.soundly.cloud.ResultType.VIDEO } }
        if (!hasCloudHistory && !homeFeedFinished && !tasteProfileRepository.tasteProfile.value.hasPersonalData) {
            return
        }

        tasteGeneration = generation
        tasteJob?.cancel()
        tasteJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            if (generation != homeLoadGeneration) return@launch
            try {
                val currentSections = _cloudSections.value
                val cloudHistory = currentSections
                    .asSequence()
                    .filter { isRecentsSection(it) }
                    .flatMap { it.items.asSequence() }
                    .filter { it.isListenedTrack() && it.type != com.soundly.cloud.ResultType.VIDEO }
                    .toList()

                val seeds = if (cloudHistory.isNotEmpty()) {
                    cloudHistory
                } else {
                    val localSeeds = tasteProfileRepository.getCloudTasteSeeds(limit = 6)
                    localSeeds.ifEmpty {
                        currentSections
                            .asSequence()
                            .filter { it.pageName.equals("HOME_API", ignoreCase = true) && !it.isNonMusicShelf() }
                            .flatMap { it.items.asSequence() }
                            .filter { it.type == com.soundly.cloud.ResultType.SONG }
                            .toList()
                    }
                }
                    .distinctBy { it.id }
                    .distinctBy { it.subtitle.trim().lowercase().ifBlank { it.id } }
                    .take(6)

                if (seeds.isEmpty()) {
                    if (generation == homeLoadGeneration) tasteGeneration = -1
                    return@launch
                }
                cloudRepository.tasteShelves(seeds)
                    .chunkedWithin(TASTE_SECTION_BATCH_WINDOW_MS)
                    .collect { batch ->
                        if (generation != homeLoadGeneration) return@collect
                        applyCloudSections(batch)
                    }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("HomeViewModel", "Estanterías de escucha: ${e.message}")
                if (generation == homeLoadGeneration) tasteGeneration = -1
            }
        }
    }

    private fun weaveTasteShelves(
        home: List<com.soundly.cloud.CloudHomeSection>,
        taste: List<com.soundly.cloud.CloudHomeSection>
    ): List<com.soundly.cloud.CloudHomeSection> {
        if (taste.isEmpty()) return home
        if (home.isEmpty()) return taste
        val woven = ArrayList<com.soundly.cloud.CloudHomeSection>(home.size + taste.size)
        woven += home.first()
        var homeIndex = 1
        var tasteIndex = 0
        while (tasteIndex < taste.size || homeIndex < home.size) {
            if (tasteIndex < taste.size) woven += taste[tasteIndex++]
            if (homeIndex < home.size) woven += home[homeIndex++]
        }
        return woven
    }

    private fun deriveTopArtists(topSongs: List<Song>, catalog: com.soundly.data.model.LibraryCatalog): List<Artist> {
        if (topSongs.isEmpty()) return emptyList()

        // Split collab artists to count them individually, consistent with LibraryCatalog
        val artistCounts = HashMap<String, Int>()
        for (song in topSongs) {
            for (name in song.artistNames) {
                artistCounts[name] = (artistCounts[name] ?: 0) + 1
            }
        }
        val sortedArtistNames = artistCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }

        val artistsById = catalog.artistsById.ifEmpty { catalog.artists.associateBy { it.id } }

        return sortedArtistNames.take(10).mapNotNull { name ->
            val artistId = com.soundly.data.model.generateArtistId(name)
            artistsById[artistId]
        }
    }

    private fun deriveRecommendations(
        topSongs: List<Song>,
        allSongs: List<Song>,
        recentSongs: List<Song>,
        tasteProfile: LocalTasteProfile = LocalTasteProfile(),
        mood: com.soundly.data.repository.MoodFilterKind = com.soundly.data.repository.MoodFilterKind.ALL,
    ): List<Song> {
        if (allSongs.isEmpty()) return emptyList()
        val recentIds = recentSongs.mapTo(HashSet(recentSongs.size)) { it.id }
        if (tasteProfile.hasPersonalData || mood != com.soundly.data.repository.MoodFilterKind.ALL) {
            return CatalogAdaptationScorer.selectAdaptiveLocalRecommendations(
                allSongs = allSongs,
                profile = tasteProfile,
                recentIds = recentIds,
                vibeLookup = tasteProfileRepository::getCachedVibe,
                mood = mood,
                limit = 12,
                maxPerArtist = 2,
            )
        }
        val topArtistNames = topSongs.asSequence().take(10).map { it.artist }.distinct().take(3).toHashSet()
        val recs = allSongs.filter { it.artist in topArtistNames && it.id !in recentIds }
            .shuffled()
            .take(12)

        return if (recs.size < 12) {
            val recIds = recs.mapTo(HashSet(recs.size)) { it.id }
            val fill = allSongs.filter { it.id !in recentIds && it.id !in recIds }
                .shuffled()
                .take(12 - recs.size)
            recs + fill
        } else recs
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return _albumArtUriCache.get(albumId) ?: repository.getAlbumArtUri(albumId).also {
            _albumArtUriCache.put(albumId, it)
        }
    }

    /**
     * Pide la siguiente página de `FEmusic_home` cuando el usuario llega al final.
     * Las estanterías nuevas se añaden; si el título ya existe, se suman sus canciones.
     * Tope de páginas extra para no encadenar peticiones sin fin al quedar pegado al fondo.
     */
    fun loadMoreHome() {
        if (_isCloudLoading.value) return
        if (extraHomePagesLoaded >= MAX_EXTRA_HOME_PAGES) return
        if (cloudRepository.homeContinuation.value.isNullOrEmpty()) return
        val generation = homeLoadGeneration
        // Si ya hay una página en vuelo, se anota otra pasada: el bucle la recoge
        // al terminar, así el fondo del scroll no se queda en una sola página.
        loadMorePending = true
        viewModelScope.launch {
            if (!loadMoreMutex.tryLock()) return@launch
            try {
                while (
                    loadMorePending &&
                    generation == homeLoadGeneration &&
                    extraHomePagesLoaded < MAX_EXTRA_HOME_PAGES
                ) {
                    loadMorePending = false
                    val token = cloudRepository.homeContinuation.value ?: break
                    _isLoadingMore.value = true
                    val page = cloudRepository.fetchNextHomePage(
                        token,
                        _homeParams.value.takeIf { it.isNotEmpty() }
                    )
                    if (generation != homeLoadGeneration) break
                    cloudRepository.publishHomeContinuation(page.continuation)
                    if (page.sections.isNotEmpty()) {
                        appendHomeContinuation(page.sections)
                    }
                    extraHomePagesLoaded++
                    if (page.continuation.isNullOrEmpty()) break
                }
            } catch (e: Exception) {
                android.util.Log.w("HomeViewModel", "Home continuation: ${e.message}")
            } finally {
                _isLoadingMore.value = false
                loadMoreMutex.unlock()
            }
        }
    }

    private fun appendHomeContinuation(sections: List<com.soundly.cloud.CloudHomeSection>) {
        _cloudSections.update { current ->
            val next = current.toMutableList()
            for (section in sections) {
                if (section.items.isEmpty()) continue
                val existingIndex = next.indexOfFirst { it.title == section.title }
                if (existingIndex < 0) {
                    next.add(section)
                } else {
                    val existing = next[existingIndex]
                    val merged = (existing.items + section.items).distinctBy { it.id }
                    if (merged.size != existing.items.size) {
                        next[existingIndex] = existing.copy(items = merged)
                    }
                }
            }
            next
        }
    }

    /**
     * Refresca el Home desde el gesto pull-to-refresh manteniendo visible el contenido
     * actual para una transición fluida sin vaciar las secciones en pantalla.
     */
    suspend fun refresh() {
        val mode = userSettingsRepository.appModeFlow.first()
        if (mode != AppMode.ONLINE) {
            withContext(Dispatchers.IO) {
                runCatching { repository.refreshLibrarySongs() }
            }
            cachedDiscoverAlbums = persistentListOf()
            lastRecKey = 0
            return
        }
        val completion = CompletableDeferred<Unit>()
        _refreshTrigger.value = HomeRefreshTrigger(
            version = _refreshTrigger.value.version + 1L,
            forceRefresh = true,
            completion = completion,
        )
        withTimeoutOrNull(18_000L) {
            completion.await()
        } ?: completion.complete(Unit)
    }

    /**
     * Cambia la vista del Home (filtro por estado de ánimo). `null` = vista por defecto "Todo".
     * El cambio re-consulta `FEmusic_home` con el nuevo `params` y recarga las secciones.
     */
    fun setHomeParams(params: String?) {
        val normalized = params ?: ""
        if (_homeParams.value == normalized) return
        _homeParams.value = normalized
    }

    /** Alterna "Recientes" entre filas compactas y tarjetas, y lo persiste. */
    fun setRecentsLayout(layout: com.soundly.data.repository.HomeRecentsLayout) {
        viewModelScope.launch { userSettingsRepository.updateHomeRecentsLayout(layout) }
    }
    
    fun getArtistArtUri(artistId: Long): Uri? {
        return repository.libraryCatalogFlow.value.artistPrimaryAlbumId[artistId]?.let { getAlbumArtUri(it) }
    }

    fun getAlbumSongs(albumId: Long): List<Song> {
        return repository.libraryCatalogFlow.value.songsByAlbumId[albumId].orEmpty()
    }

    fun playCloudSong(cloudSong: com.soundly.cloud.Song, playbackViewModel: com.soundly.player.PlaybackViewModel) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.upsertCloudTrackFromCloudSong(cloudSong) }
        }
        val cached = cloudRepository.getCachedSong(cloudSong.id)
        val watchUrl = cloudSong.videoUrl.ifEmpty { "https://www.youtube.com/watch?v=${cloudSong.id}" }
        val localSong = Song(
            id = cloudSong.id.hashCode().toLong(),
            title = cached?.title?.takeIf { it.isNotBlank() && it != "Cloud Track" } ?: cloudSong.title,
            artist = cached?.artist?.takeIf { it.isNotBlank() && it != "YouTube Music" } ?: cloudSong.artist,
            artistId = 0L,
            album = cloudSong.album.ifEmpty { "Cloud" },
            albumId = 0L,
            dateAdded = 0L,
            duration = (cached?.durationSeconds?.takeIf { it > 0 } ?: cloudSong.durationSeconds) * 1000L,
            path = cached?.streamUrl?.takeIf { it.isNotBlank() } ?: cloudSong.streamUrl?.takeIf { it.isNotBlank() } ?: watchUrl,
            thumbnailUrl = cached?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: cloudSong.thumbnailUrl
        )
        playbackViewModel.play(localSong, listOf(localSong))
    }

    /** Reproduce la cola del artista o emisora. [shuffle] true parte en una pista al azar y deja el modo aleatorio activo. */
    fun playCloudSongs(
        songs: List<com.soundly.cloud.Song>,
        playbackViewModel: com.soundly.player.PlaybackViewModel,
        shuffle: Boolean,
        sourceTitle: String? = null,
    ) {
        if (songs.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            songs.take(20).forEach { runCatching { repository.upsertCloudTrackFromCloudSong(it) } }
        }
        val queue = songs.map { cloudSong ->
            val videoUrl = cloudSong.videoUrl.ifEmpty {
                "https://www.youtube.com/watch?v=${cloudSong.id}"
            }
            Song(
                id = cloudSong.id.hashCode().toLong(),
                title = cloudSong.title,
                artist = cloudSong.artist,
                artistId = 0L,
                album = cloudSong.album.ifEmpty { "Cloud" },
                albumId = 0L,
                dateAdded = 0L,
                duration = cloudSong.durationSeconds * 1000L,
                path = videoUrl,
                thumbnailUrl = cloudSong.thumbnailUrl
            )
        }
        playbackViewModel.playCollection(queue, shuffle, sourceTitle = sourceTitle)
    }

    /**
     * Construye o rota las tarjetas "Lo mejor para ti" (Top Picks) usando las suscripciones,
     * historial, canciones con "Me gusta", mixes de la cuenta y gustos locales.
     * Cuando [rebuild] es true (pull-to-refresh del Home), evita repetir las tarjetas y artistas
     * recientes para ofrecer recomendaciones frescas y diferentes cada vez.
     */
    private suspend fun loadTopPicks(identity: String, isSignedIn: Boolean, rebuild: Boolean): Job? {
        val cacheFile = java.io.File(appContext.filesDir, "top_picks_cache.json")
        val slot = TopPicksEngine.currentHourSlot()
        val memoryKey = "$identity|$slot"
        if (!rebuild) {
            if (cachedTopPicksKey == memoryKey && _topPicks.value.isNotEmpty()) {
                _isTopPicksLoading.value = false
                return null
            }
            val cached = withContext(Dispatchers.IO) {
                TopPicksEngine.readCache(cacheFile, identity, slot)
            }
            if (cached != null) {
                cachedTopPicksKey = memoryKey
                _topPicks.value = cached.toImmutableList()
                _isTopPicksLoading.value = false
                return null
            }
        }
        val currentDisplayed = _topPicks.value
        val (excludedIds, excludedArtists) = if (rebuild) {
            synchronized(topPicksHistoryLock) {
                val ids = LinkedHashSet<String>(recentTopPickIds)
                currentDisplayed.forEach { ids += it.id }
                val artists = LinkedHashSet<String>(recentTopPickArtistKeys)
                currentDisplayed.forEach { pick ->
                    pick.artistName?.lowercase()?.takeIf { it.isNotBlank() }?.let { artists += it }
                }
                ids to artists
            }
        } else {
            emptySet<String>() to emptySet<String>()
        }
        val rotationSeed = if (rebuild) {
            topPicksRefreshNonce++
            System.nanoTime() xor (topPicksRefreshNonce * -7046029254386353131L)
        } else {
            0L
        }

        topPicksJob?.cancel()
        val job = viewModelScope.launch(Dispatchers.IO) {
            if (_topPicks.value.isEmpty()) _isTopPicksLoading.value = true
            try {
                val subscribedArtists = if (isSignedIn) {
                    val cachedSubs = cachedSubscribedArtists
                    if (cachedSubscribedIdentity == identity && cachedSubs.isNotEmpty()) {
                        cachedSubs
                    } else {
                        val fetched = withTimeoutOrNull(4_500L) {
                            runCatching { cloudRepository.getSubscribedArtists() }.getOrNull()
                        }.orEmpty()
                        if (fetched.isNotEmpty()) {
                            cachedSubscribedArtists = fetched
                            cachedSubscribedIdentity = identity
                        }
                        fetched.ifEmpty { cachedSubs }
                    }
                } else {
                    emptyList()
                }

                val built = TopPicksEngine.build(
                    cloudRepository = cloudRepository,
                    shelves = _cloudSections.value,
                    recents = _uiState.value.recents,
                    tasteProfile = tasteProfileRepository.tasteProfile.value,
                    subscribedArtists = subscribedArtists,
                    isSignedIn = isSignedIn,
                    excludedPickIds = excludedIds,
                    excludedArtistKeys = excludedArtists,
                    rotationSeed = rotationSeed,
                    artistDetailCache = topPicksArtistDetailCache,
                )
                if (built.isNotEmpty()) {
                    synchronized(topPicksHistoryLock) {
                        built.forEach { pick ->
                            recentTopPickIds.addLast(pick.id)
                            pick.artistName?.lowercase()?.takeIf { it.isNotBlank() }?.let {
                                recentTopPickArtistKeys.addLast(it)
                            }
                        }
                        while (recentTopPickIds.size > MAX_RECENT_TOP_PICK_IDS) {
                            recentTopPickIds.removeFirst()
                        }
                        while (recentTopPickArtistKeys.size > MAX_RECENT_TOP_PICK_ARTISTS) {
                            recentTopPickArtistKeys.removeFirst()
                        }
                    }
                    if (topPicksArtistDetailCache.size > MAX_TOP_PICKS_ARTIST_CACHE) {
                        val excess = topPicksArtistDetailCache.size - MAX_TOP_PICKS_ARTIST_CACHE
                        topPicksArtistDetailCache.keys.take(excess).forEach { topPicksArtistDetailCache.remove(it) }
                    }
                    cachedTopPicksKey = memoryKey
                    _topPicks.value = built.toImmutableList()
                    TopPicksEngine.writeCache(cacheFile, identity, slot, built)
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Exception) {
                android.util.Log.w("HomeViewModel", "Error construyendo Top Picks: ${e.message}")
            } finally {
                _isTopPicksLoading.value = false
            }
        }
        topPicksJob = job
        return job
    }

    /** Gestiona el toque en una tarjeta de "Lo mejor para ti": abre lanzamiento/álbum o arranca el mix/emisora. */
    fun onTopPickClick(
        pick: TopPick,
        displayTitle: String,
        playbackViewModel: com.soundly.player.PlaybackViewModel,
        onOpenAlbum: (String, String, String, String) -> Unit,
        onOpenPlaylist: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    ) {
        if ((pick.kind == TopPickKind.LATEST_RELEASE || pick.kind == TopPickKind.RECOMMENDED_ALBUM) && !pick.browseId.isNullOrBlank()) {
            onOpenAlbum(
                pick.browseId,
                pick.title,
                pick.artistName.orEmpty(),
                pick.images.firstOrNull().orEmpty(),
            )
            return
        }
        topPickClickJob?.cancel()
        topPickClickJob = viewModelScope.launch {
            _loadingTopPickId.value = pick.id
            try {
                val songs = TopPicksEngine.resolveStationSongs(
                    pick = pick,
                    cloudRepository = cloudRepository,
                    moodLabel = displayTitle,
                )
                if (songs.isNotEmpty()) {
                    playCloudSongs(
                        songs = songs,
                        playbackViewModel = playbackViewModel,
                        shuffle = false,
                        sourceTitle = displayTitle,
                    )
                } else if (!pick.playlistId.isNullOrBlank()) {
                    onOpenPlaylist(
                        pick.playlistId,
                        displayTitle,
                        pick.subtitle,
                        pick.images.firstOrNull().orEmpty(),
                    )
                }
            } finally {
                if (_loadingTopPickId.value == pick.id) _loadingTopPickId.value = null
            }
        }
    }

    /**
     * Descargas en curso, para no lanzar dos veces la misma. Fuera de [HomeUiState]: nadie pinta el porcentaje
     * en el Home, y publicarlo recomponía la página entera en cada tanto por ciento.
     */
    private val downloadsInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun downloadCloudSong(context: android.content.Context, song: com.soundly.cloud.Song) {
        if (!downloadsInFlight.add(song.id)) return

        viewModelScope.launch {
            try {
                cloudRepository.downloadSong(context, song) { }
                delay(2000)
            } finally {
                downloadsInFlight.remove(song.id)
            }
        }
    }

    fun getCachedArtistTopSongs(id: String): List<com.soundly.cloud.Song>? = _artistTopSongsCache.get(id)

    fun getCachedPlaylistTopSongs(id: String): List<com.soundly.cloud.Song>? = _playlistTopSongsCache.get(id)

    fun getCachedLibraryArtist(name: String): CloudArtist? = libraryArtistCache.get(name)

    private fun onlineHomePlaylists(): Flow<List<Playlist>> = combine(
        repository.userPlaylistsFlow,
        cloudRepository.likedVideoIdsFlow.map { it.size }.distinctUntilChanged(),
        cloudRepository.playlistMembershipFlow.map { membership ->
            // A remote playlist can omit the count in its Home metadata.
            val counts = HashMap<String, Int>()
            val seenPerSong = HashSet<String>()
            for (ids in membership.values) {
                if (ids.isEmpty()) continue
                seenPerSong.clear()
                for (rawId in ids) {
                    val clean = rawId.removePrefix("VL")
                    if (seenPerSong.add(clean)) {
                        counts[clean] = (counts[clean] ?: 0) + 1
                    }
                }
            }
            counts
        }.distinctUntilChanged(),
    ) { playlists, likedCount, indexedCounts ->
        playlists.mapNotNull { playlist ->
            val count = when {
                playlist.isLikesPlaylist -> likedCount
                playlist.songCount > 0 -> playlist.songCount
                else -> indexedCounts[playlist.id.removePrefix("VL")] ?: 0
            }
            playlist.copy(songCount = count).takeIf { count > 0 }
        }
    }.flowOn(Dispatchers.Default).distinctUntilChanged()

    suspend fun getLibraryArtist(name: String): CloudArtist? {
        libraryArtistCache.get(name)?.let { return it }
        return cloudRepository.search(name, SearchCategory.ARTISTS)
            .filterIsInstance<CloudArtist>()
            .firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?.also { libraryArtistCache.put(name, it) }
    }

    suspend fun getArtistTopSongs(id: String, name: String, thumbnailUrl: String): List<com.soundly.cloud.Song> {
        _artistTopSongsCache.get(id)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val artist = com.soundly.cloud.Artist(id = id, name = name, thumbnailUrl = thumbnailUrl)
                val detail = cloudRepository.getArtistDetail(artist)
                val songs = detail?.songs?.take(25) ?: emptyList()
                if (songs.isNotEmpty()) {
                    _artistTopSongsCache.put(id, songs)
                }
                songs
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    suspend fun getPlaylistTopSongs(
        id: String,
        title: String = "",
        uploader: String = ""
    ): List<com.soundly.cloud.Song> {
        _playlistTopSongsCache.get(id)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val localSongs = repository.getSongsForPlaylist(id).firstOrNull()
                if (!localSongs.isNullOrEmpty()) {
                    val mapped = localSongs.take(10).map { s ->
                        val art = getAlbumArtUri(s.albumId).toString()
                        com.soundly.cloud.Song(
                            id = s.id.toString(),
                            title = s.title,
                            artist = s.artist,
                            album = s.album,
                            duration = "${s.duration / 60000}:${((s.duration % 60000) / 1000).toString().padStart(2, '0')}",
                            thumbnailUrl = art,
                            streamUrl = null,
                            videoUrl = ""
                        )
                    }
                    _playlistTopSongsCache.put(id, mapped)
                    return@withContext mapped
                }
                val browseId = if (id == "LM") "VLLM" else id
                cloudRepository.getPlaylistDetail(browseId, title, uploader)
                    .filter { it.id.length == 11 }
                    .take(10)
                    .also { songs ->
                        if (songs.isNotEmpty()) _playlistTopSongsCache.put(id, songs)
                    }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("HomeViewModel", "Error al obtener canciones de playlist: ${e.message}")
                emptyList()
            }
        }
    }

    suspend fun getDominantColor(albumId: Long, bitmap: android.graphics.Bitmap): Color {
        return _dominantColorCache.get(albumId) ?: run {
            val color = extractDominantColorSyncInternal(bitmap)
            _dominantColorCache.put(albumId, color)
            color
        }
    }

    private companion object {
        const val MAX_EXTRA_HOME_PAGES = 6
        const val MAX_RECENT_TOP_PICK_IDS = 24
        const val MAX_RECENT_TOP_PICK_ARTISTS = 14
        const val MAX_TOP_PICKS_ARTIST_CACHE = 40
        const val CLOUD_SECTION_BATCH_WINDOW_MS = 90L
        const val TASTE_SECTION_BATCH_WINDOW_MS = 120L
        val NON_MUSIC_KEYWORDS = listOf("video", "vídeo", "podcast", "episodio", "episode", "noticias", "trailer")
    }
}

/**
 * Agrupa emisiones rápidas en ráfaga dentro de una ventana [windowMs] sin pérdida de elementos.
 * Si el flujo upstream emite toda la caché y termina, vacía el lote al instante (0 ms de espera).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> Flow<T>.chunkedWithin(windowMs: Long): Flow<List<T>> = channelFlow {
    val incoming = produceIn(this)
    val batch = ArrayList<T>(16)
    var closed = false
    while (!closed) {
        val firstResult = incoming.receiveCatching()
        if (firstResult.isClosed) {
            firstResult.exceptionOrNull()?.let { throw it }
            break
        }
        batch.add(firstResult.getOrThrow())
        val deadlineNanos = System.nanoTime() + windowMs * 1_000_000L
        while (true) {
            val immediate = incoming.tryReceive()
            if (immediate.isSuccess) {
                batch.add(immediate.getOrThrow())
                continue
            }
            if (immediate.isClosed) {
                immediate.exceptionOrNull()?.let { throw it }
                closed = true
                break
            }
            val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (remainingMs <= 0L) break
            var upstreamFailure: Throwable? = null
            val timedOut = select<Boolean> {
                incoming.onReceiveCatching { res ->
                    if (res.isClosed) {
                        upstreamFailure = res.exceptionOrNull()
                        closed = true
                    } else {
                        batch.add(res.getOrThrow())
                    }
                    false
                }
                onTimeout(remainingMs) { true }
            }
            upstreamFailure?.let { throw it }
            if (timedOut || closed) break
        }
        send(batch.toList())
        batch.clear()
    }
}

private suspend fun extractDominantColorSyncInternal(bitmap: android.graphics.Bitmap): Color {
    return withContext(Dispatchers.Default) {
        if (bitmap.isRecycled) return@withContext Color.Black
        val softwareBitmap = if (bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
            bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: return@withContext Color.Black
        } else {
            bitmap
        }
        val scaledBitmap = android.graphics.Bitmap.createScaledBitmap(softwareBitmap, 24, 24, false)
        val colorInt = try {
            androidx.palette.graphics.Palette.from(scaledBitmap)
                .maximumColorCount(12)
                .generate()
                .getDominantColor(0)
        } finally {
            if (scaledBitmap !== softwareBitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
            if (softwareBitmap !== bitmap && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
        }
        if (colorInt == 0) Color.Black else Color(colorInt)
    }
}
