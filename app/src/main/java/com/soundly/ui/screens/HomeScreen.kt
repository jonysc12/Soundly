package com.soundly.home.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.drawWithContent
import com.soundly.R
import com.soundly.ui.theme.glassStripSource
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.soundly.ai.chat.ChatOrigin
import com.soundly.assistant.OutsideNotice
import com.soundly.assistant.OutsideRequests
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.LocalCloudItemActions
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.data.repository.NavBarStyle
import com.soundly.data.repository.PlayerExpansionMode
import com.soundly.debug.DebugRecompose
import com.soundly.feature.biblioteca.BibliotecaViewModel
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.components.LocalMediaActions
import com.soundly.feature.library.components.LocalMediaNavigation
import com.soundly.feature.library.components.LocalSongShareLauncher
import com.soundly.feature.library.components.MediaActionRequest
import com.soundly.feature.library.components.MediaItemActionsHost
import com.soundly.feature.library.components.MediaNavigation
import com.soundly.feature.library.components.SongShareFlowHost
import com.soundly.feature.library.components.SongShareRequest
import com.soundly.feature.library.components.shareableLines
import com.soundly.feature.search.SearchMode
import com.soundly.feature.search.SearchViewModel
import com.soundly.feature.update.HomeUpdatePrompt
import com.soundly.feature.update.rememberAppUpdateSheetState
import com.soundly.player.PlaybackProgressState
import com.soundly.player.PlaybackViewModel
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.FullPlayerOverlay
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.LocalPlaybackProgress
import com.soundly.ui.componentes.MiniPlayerMetadata
import com.soundly.ui.componentes.PlayerQueueSheet
import com.soundly.ui.componentes.ProgressiveEasing
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.componentes.SoundlyToastState
import com.soundly.ui.componentes.ai.EliseChatRequests
import com.soundly.ui.componentes.ai.SoundlyChatSheet
import com.soundly.ui.componentes.ai.directed
import com.soundly.ui.componentes.forPlayer
import com.soundly.ui.componentes.rememberCanStageContent
import com.soundly.ui.componentes.rememberDominantColor
import com.soundly.ui.navigation.BackStackCoordinator
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.screens.accounts.AccountCenterLaunchRequests
import com.soundly.ui.screens.accounts.AccountCenterRoute
import com.soundly.ui.screens.accounts.AccountCenterScreen
import com.soundly.ui.widgets.WidgetDestination
import com.soundly.ui.widgets.WidgetLaunchRequests
import com.soundly.ui.screens.accounts.decodeAccountRoute
import com.soundly.ui.screens.accounts.encodeAccountRoute
import com.soundly.ui.screens.settings.Settings
import com.soundly.ui.screens.settings.pages.AnimationsViewModel
import com.soundly.ui.theme.rememberSoundlyBackdrop
import com.soundly.viewmodel.HomeScreenViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.rememberMochiTabBarScrollBehavior
import ui.feice.mochi.effect.glass.MochiBackdrop
import kotlin.math.abs
import kotlin.math.roundToInt
import ui.feice.mochi.effect.glass.LocalMochiBackdrop

/**
 * Pantalla raíz autenticada que orquesta las pestañas principales, el reproductor expandible,
 * el centro de cuentas y el cromo flotante de navegación.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(repository: MusicRepository) {
    val updateSheetState = rememberAppUpdateSheetState()
    var mediaActionRequest by remember { mutableStateOf<MediaActionRequest?>(null) }
    var songShareRequest by remember { mutableStateOf<SongShareRequest?>(null) }
    var accountRoute by rememberSaveable(
        stateSaver = Saver<AccountCenterRoute?, String>(
            save = { it?.let(::encodeAccountRoute).orEmpty() },
            restore = { it.takeIf(String::isNotEmpty)?.let(::decodeAccountRoute) },
        )
    ) { mutableStateOf<AccountCenterRoute?>(null) }
    var accountShownRoute by remember { mutableStateOf<AccountCenterRoute?>(null) }
    val accountBackCoordinator = remember { BackStackCoordinator() }
    LaunchedEffect(Unit) {
        AccountCenterLaunchRequests.pending.collect { request ->
            if (request != null) {
                accountRoute = request
                AccountCenterLaunchRequests.pending.compareAndSet(request, null)
            }
        }
    }
    DebugRecompose("HomeScreen", logEvery = 15)

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val isWideLayout = configuration.screenWidthDp >= 600 || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val homeListState = rememberLazyListState()

    var isLibraryAlbumDetailVisible by remember { mutableStateOf(false) }
    var isLibraryArtistEdgeToEdge by remember { mutableStateOf(false) }
    var isBibliotecaDetailVisible by remember { mutableStateOf(false) }
    var isBibliotecaArtistEdgeToEdge by remember { mutableStateOf(false) }

    var currentHomeArtistId by remember { mutableStateOf<Long?>(null) }
    var currentLibraryArtistId by remember { mutableStateOf<Long?>(null) }
    var currentBibliotecaArtistId by remember { mutableStateOf<Long?>(null) }
    var currentSearchArtistId by remember { mutableStateOf<Long?>(null) }

    var externalArtistRequest by remember { mutableStateOf<Long?>(null) }

    val homeDetailStack = rememberHomeDetailNavigator("home")

    val searchDetailStack = rememberHomeDetailNavigator("search")

    val openHomeDetail: (DetailDestination) -> Unit = remember(homeDetailStack) {
        { destination -> homeDetailStack.open(destination) }
    }

    val keyboard = LocalSoftwareKeyboardController.current
    val openSearchDetail: (DetailDestination) -> Unit = remember(searchDetailStack, keyboard) {
        { destination ->
            // Si no, el teclado taparía el detalle mientras se expande.
            keyboard?.hide()
            searchDetailStack.open(destination)
        }
    }

    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val bibliotecaViewModel: BibliotecaViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()
    val homeScreenViewModel: HomeScreenViewModel = hiltViewModel()

    val animationsViewModel: AnimationsViewModel = hiltViewModel()
    val showHomePage by animationsViewModel.showHomePage.collectAsStateWithLifecycle()
    val expansionMode by animationsViewModel.expansionMode.collectAsStateWithLifecycle()
    val openPlayerOnSongClick by animationsViewModel.openPlayerOnSongClick.collectAsStateWithLifecycle()
    val appMode by animationsViewModel.appMode.collectAsStateWithLifecycle()
    val isOnlineMode = appMode == AppMode.ONLINE

    val totalPages = when {
        isOnlineMode && showHomePage -> 3
        isOnlineMode && !showHomePage -> 2
        !isOnlineMode && showHomePage -> 4
        else -> 3
    }
    val searchPageIndex = totalPages - 1

    val pagerState = rememberPagerState(pageCount = { totalPages })

    val tabHistory = rememberSaveable(
        saver = listSaver<SnapshotStateList<Int>, Int>(
            save = { it.toList() },
            restore = { mutableStateListOf<Int>().apply { addAll(it) } }
        )
    ) {
        mutableStateListOf<Int>()
    }
    var previousPageMode by rememberSaveable { mutableStateOf("${appMode.name}:$showHomePage") }
    LaunchedEffect(appMode, showHomePage) {
        val pageMode = "${appMode.name}:$showHomePage"
        if (pageMode != previousPageMode) {
            tabHistory.clear()
            pagerState.scrollToPage(0)
            previousPageMode = pageMode
        }
    }

    val latestShowHomePage = rememberUpdatedState(showHomePage)
    val latestSearchPageIndex = rememberUpdatedState(searchPageIndex)
    // El avatar es un botón de la barra Mochi de cada pestaña, para fundirse con los demás. Al deslizar
    // entre pestañas lo dibuja la cabecera flotante, que no se mueve con ellas. No basta con mirar la posición: el
    // muelle del paginador pasa varias veces por el sitio exacto antes de pararse y el relevo se repetía en cada una.
    val isAvatarInPageBar: () -> Boolean = remember(pagerState) {
        { !pagerState.isScrollInProgress && abs(pagerState.currentPageOffsetFraction) < 0.001f }
    }
    val latestAppMode = rememberUpdatedState(appMode)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (tabHistory.lastOrNull() != page) {
                tabHistory.add(page)
            }
            if (page == latestSearchPageIndex.value) {
                currentSearchArtistId = (searchDetailStack.lastOrNull() as? DetailDestination.Artist)?.id
            } else if (latestShowHomePage.value && page == 0) {
                currentHomeArtistId = (homeDetailStack.lastOrNull() as? DetailDestination.Artist)?.id
            }
        }
    }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val isSearchExpanded by remember(pagerState, searchPageIndex) {
        derivedStateOf { pagerState.currentPage == searchPageIndex }
    }
    val latestIsSearchExpanded = rememberUpdatedState(isSearchExpanded)

    val miniLeftPx = remember { mutableFloatStateOf(0f) }
    val miniTopPx = remember { mutableFloatStateOf(0f) }
    val miniWidthPx = remember { mutableFloatStateOf(0f) }
    val miniHeightPx = remember { mutableFloatStateOf(0f) }
    val screenWidthPx = remember { mutableFloatStateOf(0f) }
    val screenHeightPx = remember { mutableFloatStateOf(0f) }
    val navHeightPx = remember { mutableFloatStateOf(0f) }

    val playerProgress = remember { Animatable(0f) }
    // Aislamiento de estado para evitar recomposiciones costosas durante la animación de expansión
    val playerProgressState = remember { derivedStateOf { playerProgress.value } }

    val expandPlayer: () -> Unit = remember(scope, animationsViewModel, playerProgress, focusManager) {
        {
            if (latestIsSearchExpanded.value) {
                focusManager.clearFocus()
            }
            scope.launch {
                val speed = if (animationsViewModel.expansionMode.value == PlayerExpansionMode.ELEVATION)
                    animationsViewModel.elevationSpeed.value.duration
                else animationsViewModel.expansionSpeed.value.duration
                // Pre-mount FullPlayerContent off-alpha for 1 frame before starting the tween clock
                // so cold composition/layout doesn't consume the first 40-100ms of expansion.
                if (playerProgress.value <= 0.001f) {
                    playerProgress.snapTo(0.002f)
                    androidx.compose.runtime.withFrameNanos { }
                }
                val duration = expansionDuration(speed, from = playerProgress.value, to = 1f)
                playerProgress.animateTo(1f, tween(durationMillis = duration, easing = LinearEasing))
            }
        }
    }
    val collapsePlayer: () -> Unit = remember(scope, animationsViewModel, playerProgress) {
        {
            scope.launch {
                val speed = if (animationsViewModel.expansionMode.value == PlayerExpansionMode.ELEVATION)
                    animationsViewModel.elevationSpeed.value.duration
                else animationsViewModel.expansionSpeed.value.duration
                val duration = expansionDuration(speed, from = playerProgress.value, to = 0f)
                playerProgress.animateTo(0f, tween(durationMillis = duration, easing = LinearEasing))
            }
        }
    }

    val onDragPlayer: (Float) -> Unit = remember(scope, playerProgress) {
        { delta ->
            scope.launch { playerProgress.snapTo((playerProgress.value + delta).coerceIn(0f, 1f)) }
        }
    }

    val onFlingPlayer: (Float) -> Unit = remember(playerProgress, expandPlayer, collapsePlayer) {
        { velocity ->
            if (velocity < -1000f || (velocity < 1000f && playerProgress.value > 0.5f)) expandPlayer() else collapsePlayer()
        }
    }

    val onPlayPause: () -> Unit = remember(playbackViewModel) { { playbackViewModel.onPlayPause() } }
    val latestOpenPlayerOnSongClick = rememberUpdatedState(openPlayerOnSongClick)
    val onLibraryPlaySong: (Song, List<Song>) -> Unit = remember(playbackViewModel, expandPlayer) {
        { song, queue ->
            playbackViewModel.play(song, queue)
            if (latestOpenPlayerOnSongClick.value) {
                expandPlayer()
            }
        }
    }
    val onLibraryPlayCollection: (List<Song>, Boolean) -> Unit = remember(playbackViewModel) {
        { queue, startShuffled -> playbackViewModel.playCollection(queue, startShuffled) }
    }
    val onSettingsClick: () -> Unit = remember(context) { { context.startActivity(Intent(context, Settings::class.java)) } }
    val openAccounts = remember { { route: AccountCenterRoute -> accountRoute = route } }
    val homeBarAvatar = remember(homeScreenViewModel, isAvatarInPageBar) {
        HomeBarAvatar(visible = isAvatarInPageBar) { buttonModifier ->
            ProfileMenuButton(
                homeScreenViewModel = homeScreenViewModel,
                onOpenAccounts = openAccounts,
                onSettingsClick = onSettingsClick,
                modifier = buttonModifier,
                navId = AVATAR_NAV_ID,
            )
        }
    }

    val onAlbumDetailVisibilityChanged = remember { { visible: Boolean -> isLibraryAlbumDetailVisible = visible } }
    val onArtistEdgeToEdgeChanged = remember { { edgeToEdge: Boolean -> isLibraryArtistEdgeToEdge = edgeToEdge } }
    val onBibliotecaDetailVisibilityChanged = remember { { visible: Boolean -> isBibliotecaDetailVisible = visible } }
    val onBibliotecaArtistEdgeToEdgeChanged = remember { { edgeToEdge: Boolean -> isBibliotecaArtistEdgeToEdge = edgeToEdge } }
    val onCurrentLibraryArtistChanged = remember { { id: Long? -> currentLibraryArtistId = id } }
    val onCurrentBibliotecaArtistChanged = remember { { id: Long? -> currentBibliotecaArtistId = id } }
    val onExternalRequestConsumed = remember { { externalArtistRequest = null } }

    val launchSongShare = remember(playbackViewModel) {
        { song: Song ->
            val state = playbackViewModel.uiState.value
            val preloadedLyrics = if (state.currentSongId == song.id) {
                state.lyrics.shareableLines()
            } else {
                emptyList()
            }
            songShareRequest = SongShareRequest(song, preloadedLyrics)
        }
    }

    var showQueueSheetGlobal by remember { mutableStateOf(false) }
    var showEliseChat by remember { mutableStateOf(false) }
    val navBarStyle by animationsViewModel.navBarStyle.collectAsStateWithLifecycle()
    // Dos fondos a propósito: el vidrio de la barra solo muestrea la franja inferior ([dockCaptureHeight]).
    // Con uno solo a pantalla completa, cada fotograma de scroll desenfocaba toda la pantalla.
    val mochiBackdrop = rememberSoundlyBackdrop(MaterialTheme.colorScheme.background)
    val dockBackdrop = rememberSoundlyBackdrop(MaterialTheme.colorScheme.background)
    val playerCoversPage = remember { mutableStateOf(false) }
    val latestNavBarStyle = rememberUpdatedState(navBarStyle)
    val dockCaptureMarginPx = with(LocalDensity.current) { 56.dp.roundToPx() }
    val miniPlayerStyle = animationsViewModel.miniPlayerStyle.collectAsStateWithLifecycle()
    // El mini clásico con blur sube mientras se expande y sigue leyendo el fondo por el camino, hasta que desaparece.
    // Fuera de ese tramo basta la franja de la barra: capturar y desenfocar la pantalla entera en cada fotograma era
    // lo más caro de abrir el reproductor. Es un derivado porque la captura se repite cada vez que cambia lo que lee.
    val miniIsRising = remember(miniPlayerStyle) {
        derivedStateOf {
            val progress = playerProgress.value
            latestNavBarStyle.value != NavBarStyle.MOCHI &&
                miniPlayerStyle.value == MiniPlayerStyle.BLUR &&
                progress > 0.001f && ProgressiveEasing.transform(progress) < MINI_GLASS_GONE_AT
        }
    }
    val dockCaptureHeight: () -> Int = remember(dockCaptureMarginPx, miniIsRising) {
        { if (miniIsRising.value) Int.MAX_VALUE else navHeightPx.floatValue.roundToInt() + dockCaptureMarginPx }
    }
    val mochiTabBarScrollBehavior = rememberMochiTabBarScrollBehavior()

    val onShowQueue = remember { { showQueueSheetGlobal = true } }
    val onSearchClick = remember(searchViewModel, scope, pagerState) {
        { mode: SearchMode ->
            searchViewModel.onModeChange(mode)
            scope.launch {
                pagerState.animateScrollToPage(pagerState.pageCount - 1)
            }
            Unit
        }
    }

    // Referencias 100% estables para staticCompositionLocalOf -> 0 invalidaciones de árbol
    val cloudItemActions = remember {
        { item: CloudHomeItem, origin: Rect?, open: () -> Unit ->
            mediaActionRequest = MediaActionRequest(item, origin, open)
        }
    }
    val mediaActions = remember {
        { request: MediaActionRequest ->
            mediaActionRequest = request
        }
    }
    val mediaNavigation = remember(openHomeDetail, openSearchDetail, scope, pagerState, collapsePlayer, onShowQueue) {
        MediaNavigation(
            openAlbum = { song ->
                accountRoute = null
                val remote = song.path.startsWith("http") || (song.albumId == 0L && song.thumbnailUrl?.startsWith("http") == true)
                val destination = if (remote) DetailDestination.CloudAlbum("", song.album, song.artist, song.thumbnailUrl.orEmpty())
                else DetailDestination.Album(song.albumId)
                if (latestShowHomePage.value) { openHomeDetail(destination); scope.launch { pagerState.scrollToPage(0) } }
                else { openSearchDetail(destination); scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) } }
                collapsePlayer()
            },
            openArtist = { song ->
                accountRoute = null
                val remote = song.path.startsWith("http") || (song.albumId == 0L && song.thumbnailUrl?.startsWith("http") == true)
                val destination = if (remote) DetailDestination.CloudArtist("", song.artist, "", "")
                else DetailDestination.Artist(song.artistNames.firstOrNull()?.let(::generateArtistId) ?: song.artistId)
                if (latestShowHomePage.value) { openHomeDetail(destination); scope.launch { pagerState.scrollToPage(0) } }
                else { openSearchDetail(destination); scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) } }
                collapsePlayer()
            },
            openCloudAlbum = { album ->
                accountRoute = null
                val destination = DetailDestination.CloudAlbum(album.id, album.title, album.artist, album.thumbnailUrl)
                if (latestShowHomePage.value) { openHomeDetail(destination); scope.launch { pagerState.scrollToPage(0) } }
                else { openSearchDetail(destination); scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) } }
                collapsePlayer()
            },
            openQueue = onShowQueue,
            openPlaylist = { playlist ->
                accountRoute = null
                val destination = DetailDestination.CloudPlaylist(playlist.id, playlist.name, "", playlist.artworkUri?.toString().orEmpty())
                if (latestShowHomePage.value) { openHomeDetail(destination); scope.launch { pagerState.scrollToPage(0) } }
                else { openSearchDetail(destination); scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) } }
                collapsePlayer()
            },
        )
    }

    LaunchedEffect(Unit) {
        WidgetLaunchRequests.pending.collect { destination ->
            if (destination == null) return@collect
            WidgetLaunchRequests.pending.compareAndSet(destination, null)
            accountRoute = null
            accountShownRoute = null
            when (destination) {
                WidgetDestination.Home -> {
                    collapsePlayer()
                    scope.launch { pagerState.scrollToPage(0) }
                }
                WidgetDestination.Player -> {
                    expandPlayer()
                }
                WidgetDestination.Search -> {
                    collapsePlayer()
                    scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                }
                WidgetDestination.Library -> {
                    collapsePlayer()
                    val libraryIdx = (if (latestShowHomePage.value) 1 else 0)
                        .coerceAtMost((latestSearchPageIndex.value - 1).coerceAtLeast(0))
                    scope.launch { pagerState.scrollToPage(libraryIdx) }
                }
                WidgetDestination.Queue -> {
                    showQueueSheetGlobal = true
                }
                is WidgetDestination.Elise -> {
                    collapsePlayer()
                    EliseChatRequests.listen.value = destination.listens
                    if (EliseChatRequests.openSheets == 0) showEliseChat = true
                }
                WidgetDestination.EliseSettings -> {
                    context.startActivity(Intent(context, Settings::class.java).putExtra("initial_section", "soundly_core_ai"))
                }
                WidgetDestination.AccountCenter -> {
                    collapsePlayer()
                    context.startActivity(
                        com.soundly.ui.screens.accounts.AccountCenterActivity.createManageIntent(context)
                    )
                }
                is WidgetDestination.Playlist -> {
                    collapsePlayer()
                    val detail = if (destination.id.startsWith("VL") || destination.id == "LM") {
                        DetailDestination.CloudPlaylist(destination.id, "", "", "")
                    } else {
                        DetailDestination.Playlist(destination.id)
                    }
                    if (latestShowHomePage.value) {
                        openHomeDetail(detail)
                        scope.launch { pagerState.scrollToPage(0) }
                    } else {
                        openSearchDetail(detail)
                        scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                    }
                }
                is WidgetDestination.CloudPlaylist -> {
                    collapsePlayer()
                    val detail = DetailDestination.CloudPlaylist(
                        destination.id,
                        destination.title,
                        "",
                        destination.thumbnailUrl,
                    )
                    if (latestShowHomePage.value) {
                        openHomeDetail(detail)
                        scope.launch { pagerState.scrollToPage(0) }
                    } else {
                        openSearchDetail(detail)
                        scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                    }
                }
                is WidgetDestination.Album -> {
                    collapsePlayer()
                    val detail = DetailDestination.Album(destination.id)
                    if (latestShowHomePage.value) {
                        openHomeDetail(detail)
                        scope.launch { pagerState.scrollToPage(0) }
                    } else {
                        openSearchDetail(detail)
                        scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                    }
                }
                is WidgetDestination.CloudAlbum -> {
                    collapsePlayer()
                    val detail = DetailDestination.CloudAlbum(
                        destination.id,
                        destination.title,
                        destination.artist,
                        destination.thumbnailUrl,
                    )
                    if (latestShowHomePage.value) {
                        openHomeDetail(detail)
                        scope.launch { pagerState.scrollToPage(0) }
                    } else {
                        openSearchDetail(detail)
                        scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                    }
                }
                is WidgetDestination.Artist -> {
                    collapsePlayer()
                    val detail = DetailDestination.Artist(destination.id)
                    if (latestShowHomePage.value) {
                        openHomeDetail(detail)
                        scope.launch { pagerState.scrollToPage(0) }
                    } else {
                        openSearchDetail(detail)
                        scope.launch { pagerState.scrollToPage(latestSearchPageIndex.value) }
                    }
                }
            }
        }
    }

    val popTabHistory = remember(tabHistory, scope, pagerState) {
        {
            if (tabHistory.size > 1) {
                tabHistory.removeAt(tabHistory.lastIndex)
                val prevPage = tabHistory.last()
                scope.launch { pagerState.animateScrollToPage(prevPage) }
                true
            } else false
        }
    }

    val backStackCoordinator = remember { BackStackCoordinator() }
    val isAppDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    HomeChromeCoordinationHost(
        playerProgressState = playerProgressState,
        pagerState = pagerState,
        tabHistory = tabHistory,
        homeDetailStack = homeDetailStack,
        searchDetailStack = searchDetailStack,
        searchViewModel = searchViewModel,
        isLibraryDetailActive = isLibraryAlbumDetailVisible || isLibraryArtistEdgeToEdge,
        isBibliotecaDetailActive = isBibliotecaDetailVisible || isBibliotecaArtistEdgeToEdge,
        popTabHistory = popTabHistory,
        backStackCoordinator = backStackCoordinator,
        accountBackCoordinator = accountBackCoordinator,
        accountRoute = accountRoute,
        accountShownRoute = accountShownRoute,
        isAppDarkTheme = isAppDarkTheme,
    )

    CompositionLocalProvider(
        LocalCloudItemActions provides cloudItemActions,
        LocalMediaActions provides mediaActions,
        LocalMediaNavigation provides mediaNavigation,
        LocalSongShareLauncher provides launchSongShare,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (screenWidthPx.floatValue != w) screenWidthPx.floatValue = w
                    if (screenHeightPx.floatValue != h) screenHeightPx.floatValue = h
                }
                // El buscador y la barra comparten el espacio disponible sobre el teclado.
                .then(if (isSearchExpanded && accountRoute == null) Modifier.imePadding() else Modifier)
        ) {
            val playerTargetWidth = remember(isWideLayout, configuration.screenWidthDp, density) {
                if (isWideLayout) {
                    val sw = with(density) { configuration.screenWidthDp.dp.toPx() }
                    (sw * 0.42f).coerceIn(380.dp.toPx(density), 520.dp.toPx(density))
                } else 0f
            }

            // OPTIMIZACIÓN: Estabilización de altura para evitar recomposición masiva
            val navHeightDp by remember(density) {
                derivedStateOf { (navHeightPx.floatValue / density.density).roundToInt().dp }
            }

            // Con una sola página a la vista, la barra la lee directamente (ver [DockGlassSource]).
            val dockSource = remember(dockBackdrop, dockCaptureHeight, isAvatarInPageBar, isWideLayout) {
                DockGlassSource(dockBackdrop, dockCaptureHeight) { isAvatarInPageBar() && !isWideLayout && accountRoute == null }
            }
            // Solo el avatar flotante lee la cabecera de la pantalla, y solo existe al deslizar entre pestañas.
            val statusBars = WindowInsets.statusBars
            val avatarSource = remember(mochiBackdrop, isAvatarInPageBar, statusBars, density) {
                val belowStatusBar = with(density) { AvatarCaptureHeight.roundToPx() }
                Modifier.glassStripSource(
                    backdrop = mochiBackdrop,
                    heightPx = { statusBars.getTop(density) + belowStatusBar },
                    enabled = { !isAvatarInPageBar() },
                    fromBottom = false,
                )
            }
            CompositionLocalProvider(
                LocalNavStackHeight provides navHeightDp,
                LocalBackStackCoordinator provides backStackCoordinator,
                LocalDockGlassSource provides dockSource,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        // Tapada por el reproductor no se ve: sin dibujarla, tampoco se captura ni se desenfoca.
                        .drawWithContent { if (!playerCoversPage.value) drawContent() }
                        .then(if (navBarStyle == NavBarStyle.MOCHI) Modifier.nestedScroll(mochiTabBarScrollBehavior.nestedScrollConnection) else Modifier)
                        .then(avatarSource)
                        .then(dockSource.screen)
                        .then(
                            if (isWideLayout) {
                                Modifier.graphicsLayer {
                                    val p = playerProgress.value
                                    val easedProgress = ProgressiveEasing.transform(p)

                                    val effectiveEased = if (expansionMode == PlayerExpansionMode.ELEVATION) {
                                        val startExpansionThreshold = 0.08f
                                        if (easedProgress < startExpansionThreshold) 0f
                                        else {
                                            val ep = (easedProgress - startExpansionThreshold) / (1f - startExpansionThreshold)
                                            ProgressiveEasing.transform(ep)
                                        }
                                    } else {
                                        easedProgress
                                    }

                                    translationX = playerTargetWidth * effectiveEased
                                    compositingStrategy = CompositingStrategy.Auto
                                }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    HomeMainContent(
                        pagerState = pagerState,
                        showHomePage = showHomePage,
                        homeDetailNavigator = homeDetailStack,
                        homeBarAvatar = homeBarAvatar,
                        searchDetailNavigator = searchDetailStack,
                        isSearchExpanded = isSearchExpanded,
                        homeListState = homeListState,
                        libraryViewModel = libraryViewModel,
                        bibliotecaViewModel = bibliotecaViewModel,
                        searchViewModel = searchViewModel,
                        homeScreenViewModel = homeScreenViewModel,
                        onAlbumDetailVisibilityChanged = onAlbumDetailVisibilityChanged,
                        onArtistEdgeToEdgeChanged = onArtistEdgeToEdgeChanged,
                        onBibliotecaDetailVisibilityChanged = onBibliotecaDetailVisibilityChanged,
                        onBibliotecaArtistEdgeToEdgeChanged = onBibliotecaArtistEdgeToEdgeChanged,
                        onCurrentLibraryArtistChanged = onCurrentLibraryArtistChanged,
                        onCurrentBibliotecaArtistChanged = onCurrentBibliotecaArtistChanged,
                        externalArtistRequest = externalArtistRequest,
                        onExternalRequestConsumed = onExternalRequestConsumed,
                        onOpenHomeDetail = openHomeDetail,
                        onOpenSearchDetail = openSearchDetail,
                        onShowQueue = onShowQueue,
                        onPlaySong = onLibraryPlaySong,
                        onPlayCollection = onLibraryPlayCollection,
                        onSearchClick = onSearchClick,
                        appMode = appMode
                    )
                    accountRoute?.let { route ->
                        val accountBackEnabled by remember(playerProgressState, showQueueSheetGlobal) {
                            derivedStateOf { playerProgressState.value <= 0.05f && !showQueueSheetGlobal }
                        }
                        CompositionLocalProvider(LocalBackStackCoordinator provides accountBackCoordinator) {
                            Surface(Modifier.fillMaxSize()) {
                                key(route) {
                                    AccountCenterScreen(
                                        initialRoute = route,
                                        onClose = { accountRoute = null; accountShownRoute = null },
                                        backEnabled = accountBackEnabled,
                                        onPlaySong = onLibraryPlaySong,
                                        onPlayCollection = onLibraryPlayCollection,
                                        onViewQueue = onShowQueue,
                                        onRouteChanged = { accountShownRoute = it },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (accountRoute == null) {
                val pageDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .placeWhen { !isAvatarInPageBar() }
                        .statusBarsPadding()
                        .padding(top = 20.dp, end = 20.dp)
                        .graphicsLayer {
                            val p = playerProgress.value
                            alpha = (1f - p * 2.5f).coerceIn(0f, 1f)
                            scaleX = (1f - p * 0.5f).coerceIn(0f, 1f)
                            scaleY = (1f - p * 0.5f).coerceIn(0f, 1f)
                        }
                ) {
                    CompositionLocalProvider(LocalMochiBackdrop provides (mochiBackdrop ?: LocalMochiBackdrop.current)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(BarSpacing), verticalAlignment = Alignment.CenterVertically) {
                            homeBarAvatar.floatingFilter?.let { filter ->
                                // Acompaña a «Música», la única pestaña con filtro, como si siguiera dentro de ella.
                                TabFilterMenu(
                                    filter = filter,
                                    navId = null,
                                    modifier = Modifier.graphicsLayer {
                                        val musicPage = if (showHomePage) 1 else 0
                                        val offset = musicPage - pagerState.currentPage - pagerState.currentPageOffsetFraction
                                        translationX = offset * pageDirection * pagerState.layoutInfo.pageSize
                                    },
                                )
                            }
                            ProfileMenuButton(homeScreenViewModel, openAccounts, onSettingsClick)
                        }
                    }
                }
            }

            PlayerDock(
                onNavigate = remember { { accountRoute = null; accountShownRoute = null } },
                playbackViewModel = playbackViewModel,
                searchViewModel = searchViewModel,
                animationsViewModel = animationsViewModel,
                pagerState = pagerState,
                onPlayPause = onPlayPause,
                onSearchToggle = remember(scope, pagerState) {
                    {
                        accountRoute = null
                        accountShownRoute = null
                        val targetIdx = latestSearchPageIndex.value
                        scope.launch { pagerState.animateScrollToPage(if (pagerState.currentPage == targetIdx) (targetIdx - 1).coerceAtLeast(0) else targetIdx) }
                        Unit
                    }
                },
                onMiniPlayerClick = expandPlayer,
                mochiTabBarScrollBehavior = mochiTabBarScrollBehavior,
                mochiBackdrop = dockBackdrop,
                playerProgressState = playerProgressState,
                miniPlayerModifier = Modifier.onGloballyPositioned { c ->
                    val pos = c.positionInRoot()
                    if (abs(miniLeftPx.floatValue - pos.x) > 0.5f) miniLeftPx.floatValue = pos.x
                    if (abs(miniTopPx.floatValue - pos.y) > 0.5f) miniTopPx.floatValue = pos.y
                    val w = c.size.width.toFloat()
                    val h = c.size.height.toFloat()
                    if (abs(miniWidthPx.floatValue - w) > 0.5f) miniWidthPx.floatValue = w
                    if (abs(miniHeightPx.floatValue - h) > 0.5f) miniHeightPx.floatValue = h
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .drawWithContent { if (!playerCoversPage.value) drawContent() }
                    .onSizeChanged { size ->
                        val h = size.height.toFloat()
                        if (navHeightPx.floatValue != h) {
                            navHeightPx.floatValue = h
                        }
                    }
                    .then(
                        if (isWideLayout) {
                            Modifier.graphicsLayer {
                                val easedProgress = ProgressiveEasing.transform(playerProgress.value)
                                translationX = playerTargetWidth * easedProgress
                            }
                        } else {
                            Modifier
                        }
                    )
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 12.dp),
                onPrevious = remember(playbackViewModel) { { playbackViewModel.onPrevious() } },
                showHomePage = showHomePage,
            )

            FullPlayerOverlayHost(
                mochiBackdrop = dockBackdrop,
                progressState = playerProgressState,
                playbackViewModel = playbackViewModel,
                libraryViewModel = libraryViewModel,
                animationsViewModel = animationsViewModel,
                onPlayPause = onPlayPause,
                onCollapse = collapsePlayer,
                onDrag = onDragPlayer,
                onFling = onFlingPlayer,
                onMiniTap = expandPlayer,
                onOpenAlbum = remember(playerProgress, openHomeDetail, collapsePlayer) {
                    { aId: Long ->
                        if (playerProgress.value >= 0.8f) {
                            openHomeDetail(DetailDestination.Album(aId, transitionKey = null))
                            collapsePlayer()
                        }
                    }
                },
                onArtistClick = remember(playerProgress, pagerState, openHomeDetail, openSearchDetail, collapsePlayer) {
                    { aId: Long ->
                        if (playerProgress.value >= 0.5f) {
                            val online = latestAppMode.value == AppMode.ONLINE
                            val showHome = latestShowHomePage.value
                            val activePageIndex = if (online) {
                                if (showHome) {
                                    when (pagerState.currentPage) {
                                        0 -> 0
                                        1 -> 2
                                        2 -> 3
                                        else -> 0
                                    }
                                } else {
                                    when (pagerState.currentPage) {
                                        0 -> 2
                                        1 -> 3
                                        else -> 2
                                    }
                                }
                            } else {
                                if (showHome) pagerState.currentPage else pagerState.currentPage + 1
                            }
                            val alreadyOpen = when (activePageIndex) {
                                0 -> currentHomeArtistId == aId
                                1 -> currentLibraryArtistId == aId
                                2 -> currentBibliotecaArtistId == aId
                                3 -> currentSearchArtistId == aId
                                else -> false
                            }
                            if (!alreadyOpen) {
                                when (activePageIndex) {
                                    0 -> openHomeDetail(DetailDestination.Artist(aId, transitionKey = null))
                                    3 -> openSearchDetail(DetailDestination.Artist(aId, transitionKey = null))
                                    1, 2 -> externalArtistRequest = aId
                                }
                            }
                            collapsePlayer()
                        }
                    }
                },
                miniLeftPxState = miniLeftPx,
                miniTopPxState = miniTopPx,
                miniWidthPxState = miniWidthPx,
                miniHeightPxState = miniHeightPx,
                screenWidthPxState = screenWidthPx,
                screenHeightPxState = screenHeightPx,
                isWideLayout = isWideLayout,
                onCoversPage = { playerCoversPage.value = it },
            )
        }

        MediaItemActionsHost(
            request = mediaActionRequest,
            onDismiss = remember { { mediaActionRequest = null } },
            onOpenAlbum = mediaNavigation.openAlbum,
            onOpenArtist = mediaNavigation.openArtist,
            onViewQueue = onShowQueue,
        )

        SongShareFlowHost(
            request = songShareRequest,
            onDismiss = remember { { songShareRequest = null } },
        )

        if (showQueueSheetGlobal) {
            PlayerQueueSheetHost(
                playbackViewModel = playbackViewModel,
                libraryViewModel = libraryViewModel,
                onDismiss = { showQueueSheetGlobal = false },
                onPlayPause = onPlayPause,
            )
        }
        if (showEliseChat) EliseChatHost(onDismiss = { showEliseChat = false })
        OutsideNoticeHost()
        HomeUpdatePromptHost(
            sheetState = updateSheetState,
            enabled = showHomePage,
            pagerState = pagerState,
            homeDetailStack = homeDetailStack,
            playerProgressState = playerProgressState,
            blockedByOverlay = showQueueSheetGlobal || showEliseChat || accountRoute != null || mediaActionRequest != null || songShareRequest != null,
        )
    }
}

/** El chat abierto desde el widget: Inicio, que tiene el suyo, puede estar oculto. */
@Composable
private fun EliseChatHost(onDismiss: () -> Unit) {
    SoundlyChatSheet(origin = ChatOrigin.HOME, viewModel = hiltViewModel(), onDismiss = onDismiss)
}

/** Lo que se está abriendo desde otra app, o por qué no se pudo. */
@Composable
private fun OutsideNoticeHost() {
    val notice by OutsideRequests.notice.collectAsStateWithLifecycle()
    // Al irse todavía se lee lo que decía.
    var shown by remember { mutableStateOf<OutsideNotice?>(null) }
    LaunchedEffect(notice) { notice?.let { shown = it } }
    val latest = notice ?: shown ?: return
    SoundlyToast(
        message = stringResource(latest.text),
        isVisible = notice != null,
        state = if (latest.isError) SoundlyToastState.ERROR else SoundlyToastState.LOADING,
        onDismiss = { OutsideRequests.notice.value = null },
    )
}

/** Franja bajo la barra de estado que cubre el avatar flotante con margen para su desenfoque. */
private val AvatarCaptureHeight = 112.dp

/** Mide siempre, pero solo coloca (dibuja y recibe toques) cuando [placed]; no recompone al cambiar. */
private fun Modifier.placeWhen(placed: () -> Boolean): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { if (placed()) placeable.place(0, 0) }
}

/**
 * Aísla la coordinación de BackHandler, BackStackCoordinator e insets de barras del sistema
 * para que HomeScreen nunca se recomponga al escribir en búsqueda, navegar detalles o abrir el reproductor.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeChromeCoordinationHost(
    playerProgressState: State<Float>,
    pagerState: PagerState,
    tabHistory: SnapshotStateList<Int>,
    homeDetailStack: List<DetailDestination>,
    searchDetailStack: List<DetailDestination>,
    searchViewModel: SearchViewModel,
    isLibraryDetailActive: Boolean,
    isBibliotecaDetailActive: Boolean,
    popTabHistory: () -> Boolean,
    backStackCoordinator: BackStackCoordinator,
    accountBackCoordinator: BackStackCoordinator,
    accountRoute: AccountCenterRoute?,
    accountShownRoute: AccountCenterRoute?,
    isAppDarkTheme: Boolean,
) {
    val backHandlerEnabled by remember(playerProgressState) {
        derivedStateOf { playerProgressState.value > 0.05f }
    }
    val isSearchQueryEmpty by remember(searchViewModel) {
        searchViewModel.query.map { it.isEmpty() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = searchViewModel.query.value.isEmpty())

    val canPopTab by remember(pagerState, tabHistory, homeDetailStack, searchDetailStack, isLibraryDetailActive, isBibliotecaDetailActive) {
        derivedStateOf {
            !backHandlerEnabled &&
                tabHistory.size > 1 &&
                ((pagerState.currentPage == 0 && homeDetailStack.isEmpty()) ||
                    (pagerState.currentPage == 1 && !isLibraryDetailActive) ||
                    (pagerState.currentPage == 2 && !isBibliotecaDetailActive) ||
                    (pagerState.currentPage == 3 && searchDetailStack.isEmpty() && isSearchQueryEmpty))
        }
    }
    BackHandler(enabled = canPopTab) { popTabHistory() }

    SideEffect {
        backStackCoordinator.isOverlayActive = backHandlerEnabled || accountRoute != null
        accountBackCoordinator.isOverlayActive = backHandlerEnabled
    }

    val view = LocalView.current
    val window = remember(view) { (view.context as? Activity)?.window }
    LaunchedEffect(backHandlerEnabled, isAppDarkTheme, window, accountRoute, accountShownRoute) {
        window?.let { win ->
            val insetsController = WindowCompat.getInsetsController(win, view)
            val isExpanded = backHandlerEnabled ||
                (accountRoute != null && (accountShownRoute ?: accountRoute).let { it is AccountCenterRoute.Profile || it is AccountCenterRoute.Content })
            if (isExpanded) {
                insetsController.isAppearanceLightStatusBars = false
                insetsController.isAppearanceLightNavigationBars = false
            } else {
                insetsController.isAppearanceLightStatusBars = !isAppDarkTheme
                insetsController.isAppearanceLightNavigationBars = !isAppDarkTheme
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeUpdatePromptHost(
    sheetState: MochiSheetState,
    enabled: Boolean,
    pagerState: PagerState,
    homeDetailStack: List<DetailDestination>,
    playerProgressState: State<Float>,
    blockedByOverlay: Boolean,
) {
    val canShow by remember(pagerState, homeDetailStack, playerProgressState, blockedByOverlay) {
        derivedStateOf {
            !blockedByOverlay &&
                pagerState.settledPage == 0 &&
                !pagerState.isScrollInProgress &&
                homeDetailStack.isEmpty() &&
                playerProgressState.value <= 0.05f
        }
    }
    HomeUpdatePrompt(
        sheetState = sheetState,
        enabled = enabled,
        canShow = canShow,
    )
}

@Composable
private fun FullPlayerOverlayHost(
    mochiBackdrop: MochiBackdrop?,
    progressState: State<Float>,
    playbackViewModel: PlaybackViewModel,
    libraryViewModel: LibraryViewModel,
    animationsViewModel: AnimationsViewModel,
    onPlayPause: () -> Unit,
    onCollapse: () -> Unit,
    onDrag: (Float) -> Unit,
    onFling: (Float) -> Unit,
    onMiniTap: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    miniLeftPxState: FloatState,
    miniTopPxState: FloatState,
    miniWidthPxState: FloatState,
    miniHeightPxState: FloatState,
    screenWidthPxState: FloatState,
    screenHeightPxState: FloatState,
    isWideLayout: Boolean,
    onCoversPage: (Boolean) -> Unit,
) {
    val playbackChrome by playbackViewModel.chromeState.collectAsStateWithLifecycle()
    if (!playbackChrome.hasOverlayContent) return

    val navBarStyle by animationsViewModel.navBarStyle.collectAsStateWithLifecycle()
    val hideCollapsedMini = navBarStyle == NavBarStyle.MOCHI
    val isFullPlayerVisible by remember(progressState) {
        derivedStateOf { progressState.value > 0.001f }
    }

    // El reproductor se prepara oculto cuando la pantalla ya se asentó: abrirlo es entonces solo moverlo.
    val canPrewarm = rememberCanStageContent()
    var prewarm by remember { mutableStateOf(false) }
    LaunchedEffect(canPrewarm) {
        if (canPrewarm) {
            delay(PLAYER_PREWARM_DELAY_MS)
            prewarm = true
        }
    }

    // En modo Mochi, colapsado y sin preparar, no montamos nada.
    if (hideCollapsedMini && !isFullPlayerVisible && !prewarm) return
    val playerMounted = isFullPlayerVisible || prewarm

    // El reproductor abierto del todo es opaco y ocupa la pantalla, salvo en pantallas anchas.
    val coversPage by remember(progressState, isWideLayout) {
        derivedStateOf { !isWideLayout && progressState.value >= 1f }
    }
    val latestOnCoversPage by rememberUpdatedState(onCoversPage)
    DisposableEffect(coversPage) {
        latestOnCoversPage(coversPage)
        onDispose { latestOnCoversPage(false) }
    }

    val unknownArtist = stringResource(R.string.unknown_artist)
    val miniPlayerMetadata = remember(playbackChrome, unknownArtist) {
        MiniPlayerMetadata(
            songName = if (playbackChrome.title.isNotBlank()) playbackChrome.title else "Song name",
            artistName = playbackChrome.artist.ifBlank { unknownArtist },
            isPlaying = playbackChrome.isPlaying,
            isLoading = playbackChrome.isLoading,
            isBuffering = playbackChrome.isBuffering,
            artwork = playbackChrome.artworkUri,
            pausedPositionMs = playbackChrome.pausedPositionMs,
            durationMs = playbackChrome.durationMs,
        )
    }.directed()

    // Solo recolectamos `progressState` cuando el mini-player clásico necesita dibujar su barra.
    val playbackProgressState = if (!hideCollapsedMini) {
        playbackViewModel.progressState.collectAsStateWithLifecycle()
    } else {
        null
    }
    val miniPlayerProgressLambda: () -> Float = remember(playbackProgressState) {
        { playbackProgressState?.value?.fraction ?: 0f }
    }

    val dominantColor = rememberDominantColor(playbackChrome.artworkUri)

    val basePlayerUiState = if (playerMounted) {
        playbackViewModel.uiState.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(PlayerUiState()) }
    }
    // Derivado y sin posición: solo recompone el reproductor lo que cambia algo de lo que enseña.
    val playerUiState by remember(basePlayerUiState) { derivedStateOf { basePlayerUiState.value.forPlayer() } }
    val livePosition = rememberSettledProgress(playbackViewModel, progressState)

    val userPlaylists by if (playerMounted) {
        libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf<ImmutableList<Playlist>>(persistentListOf()) }
    }
    val playlistMembership by if (playerMounted) {
        libraryViewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(emptyMap()) }
    }

    CompositionLocalProvider(LocalPlaybackProgress provides livePosition) {
    FullPlayerOverlay(
        mochiBackdrop = mochiBackdrop,
        prewarm = prewarm,
        progressState = progressState,
        miniPlayerMetadata = miniPlayerMetadata,
        miniPlayerProgress = miniPlayerProgressLambda,
        fullPlayerState = playerUiState,
        animationsViewModel = animationsViewModel,
        onPlayPause = onPlayPause,
        onNext = remember(playbackViewModel) { { playbackViewModel.onNext() } },
        onPrevious = remember(playbackViewModel) { { playbackViewModel.onPrevious() } },
        onSeek = remember(playbackViewModel) { { position: Long -> playbackViewModel.onSeek(position) } },
        onToggleShuffle = remember(playbackViewModel) { { playbackViewModel.onToggleShuffle() } },
        onToggleFavorite = remember(playbackViewModel) { { playbackViewModel.onToggleFavorite() } },
        onCycleRepeat = remember(playbackViewModel) { { playbackViewModel.onCycleRepeat() } },
        onVocalLevelChange = remember(playbackViewModel) { { level: Float -> playbackViewModel.setVocalLevel(level) } },
        onSleepTimerSelected = remember(playbackViewModel) { { minutes: Int -> playbackViewModel.scheduleSleepTimer(minutes) } },
        onSleepTimerCancel = remember(playbackViewModel) { { playbackViewModel.cancelSleepTimer() } },
        onMoveQueueItem = remember(playbackViewModel) { { from: Int, to: Int -> playbackViewModel.moveQueueItem(from, to) } },
        onPlaySong = remember(playbackViewModel) { { song: Song -> playbackViewModel.play(song, playbackViewModel.uiState.value.queue) } },
        onPlayNext = remember(playbackViewModel) { { song: Song -> playbackViewModel.playNext(song) } },
        onAddToQueue = remember(playbackViewModel) { { song: Song -> playbackViewModel.addToQueue(song) } },
        onAddToPlaylist = remember(libraryViewModel) { { pId: String, sId: Long -> libraryViewModel.addSongToPlaylist(pId, sId) } },
        onHideSong = remember(libraryViewModel) { { sId: Long -> libraryViewModel.hideSong(sId) } },
        onOpenAlbum = onOpenAlbum,
        onArtistClick = onArtistClick,
        userPlaylists = userPlaylists,
        playlistMembershipBySong = playlistMembership,
        accentColor = dominantColor,
        onCollapse = onCollapse,
        onDrag = onDrag,
        onFling = onFling,
        onDismiss = remember(playbackViewModel) { { playbackViewModel.stop() } },
        miniLeftPx = miniLeftPxState.floatValue,
        miniTopPx = miniTopPxState.floatValue,
        miniWidthPx = miniWidthPxState.floatValue,
        miniHeightPx = miniHeightPxState.floatValue,
        screenHeightPx = screenHeightPxState.floatValue,
        screenWidthPx = screenWidthPxState.floatValue,
        onMiniTap = onMiniTap,
        isWideLayout = isWideLayout
    )
    }
}

/** Punto del recorrido en el que el vidrio del mini ya no se ve, en los dos modos de expansión. */
private const val MINI_GLASS_GONE_AT = 0.43f

/** Lo que espera el reproductor a prepararse desde que hay música, para no competir con la carga de la pantalla. */
private const val PLAYER_PREWARM_DELAY_MS = 600L

/** Un recorrido a medias (al soltar un arrastre) dura en proporción a lo que falta, no lo que uno entero. */
private fun expansionDuration(full: Int, from: Float, to: Float): Int =
    (full * abs(to - from).coerceIn(0.4f, 1f)).roundToInt()

/**
 * Posición en vivo del reproductor abierto. Al empezar a abrirse se pone al día una vez y luego se congela hasta que
 * termina, igual que al cerrarse o arrastrarse: cada avance cae en mitad de la animación. Las letras tienen su
 * propio reloj. Oculto no se actualiza.
 *
 * Es un `State` para que cada avance lo pague solo quien lo dibuja (ver [LocalPlaybackProgress]).
 */
@Composable
private fun rememberSettledProgress(
    playbackViewModel: PlaybackViewModel,
    expansion: State<Float>,
): State<PlaybackProgressState> {
    val live = playbackViewModel.progressState
    val shown = remember(live) { mutableStateOf(live.value) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(live, expansion, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow {
                val progress = expansion.value
                when {
                    progress <= 0.001f -> 0
                    progress < 1f -> 1
                    else -> 2
                }
            }.collectLatest { phase ->
                when (phase) {
                    1 -> shown.value = live.value
                    2 -> live.collect { shown.value = it }
                }
            }
        }
    }
    return shown
}

@Composable
private fun PlayerQueueSheetHost(
    playbackViewModel: PlaybackViewModel,
    libraryViewModel: LibraryViewModel,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
) {
    val playerUiState by playbackViewModel.uiState.collectAsStateWithLifecycle()
    val progress = playbackViewModel.progressState.collectAsStateWithLifecycle()
    val userPlaylists by libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
    PlayerQueueSheet(
        isOpen = true,
        onDismiss = onDismiss,
        queue = playerUiState.queue,
        currentSongId = playerUiState.currentSongId,
        currentSongIndex = playerUiState.currentSongIndex,
        isShuffleEnabled = playerUiState.isShuffleEnabled,
        repeatMode = playerUiState.repeatMode,
        isFavorite = playerUiState.isCurrentSongFavorite,
        onToggleShuffle = remember(playbackViewModel) { { playbackViewModel.onToggleShuffle() } },
        onToggleFavorite = remember(playbackViewModel) { { playbackViewModel.onToggleFavorite() } },
        onCycleRepeat = remember(playbackViewModel) { { playbackViewModel.onCycleRepeat() } },
        onMoveItem = remember(playbackViewModel) { { f: Int, t: Int -> playbackViewModel.moveQueueItem(f, t) } },
        onPlaySong = remember(playbackViewModel) { { s: Song -> playbackViewModel.play(s, playbackViewModel.uiState.value.queue) } },
        onPlayPause = onPlayPause,
        onSkipNext = remember(playbackViewModel) { { playbackViewModel.onNext() } },
        isPlaying = playerUiState.isPlaying,
        title = playerUiState.title,
        artist = playerUiState.artist,
        artworkUri = playerUiState.artworkUri,
        durationMs = playerUiState.durationMs,
        position = remember(progress) { { progress.value.positionMs } },
        containerColor = MaterialTheme.colorScheme.surface,
        onColor = MaterialTheme.colorScheme.onSurface,
        queueTiers = playerUiState.queueTiers,
        queueSourceTitle = playerUiState.queueSourceTitle,
        autoplayEnabled = playerUiState.autoplayEnabled,
        canUndoQueueChange = playerUiState.canUndoQueueChange,
        onJumpToIndex = remember(playbackViewModel) { playbackViewModel::jumpToQueueIndex },
        onRemoveItem = remember(playbackViewModel) { playbackViewModel::removeQueueItem },
        onRemoveItems = remember(playbackViewModel) { playbackViewModel::removeQueueItems },
        onClearUserQueue = remember(playbackViewModel) { playbackViewModel::clearUserQueue },
        onQueueTrack = remember(playbackViewModel) { playbackViewModel::queueTrackFromTimeline },
        onQueueTracks = remember(playbackViewModel) { playbackViewModel::queueTracksFromTimeline },
        onToggleAutoplay = remember(playbackViewModel) { playbackViewModel::toggleAutoplay },
        onUndoQueueChange = remember(playbackViewModel) { playbackViewModel::undoQueueChange },
        onDismissUndo = remember(playbackViewModel) { playbackViewModel::dismissQueueUndo },
        userPlaylists = userPlaylists,
        onAddSongsToPlaylist = remember(libraryViewModel) {
            { playlistId: String, songs: List<Song> -> libraryViewModel.addSongsToPlaylist(playlistId, songs.map { it.id }) }
        },
    )
}

private fun Dp.toPx(density: Density): Float = with(density) { toPx() }
