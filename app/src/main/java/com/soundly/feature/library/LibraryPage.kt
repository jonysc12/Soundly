package com.soundly.feature.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.debug.DebugRecompose
import com.soundly.feature.library.pages.AlbumDetailScreen
import com.soundly.feature.library.pages.AlbumsScreen
import com.soundly.feature.library.pages.ArtistDetailScreen
import com.soundly.feature.library.pages.ArtistsScreen
import com.soundly.feature.library.pages.SongsScreen
import com.soundly.ui.componentes.HeaderMode
import com.soundly.ui.componentes.ListOptionsLeadingAction
import com.soundly.ui.componentes.ListOptionsMenuItem
import com.soundly.ui.componentes.ListOptionsTrailingAction
import com.soundly.ui.componentes.List_options
import com.soundly.ui.componentes.RegisterFloatingTabFilter
import com.soundly.ui.componentes.SoundlyUserHeader
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.DetailSlideHost
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.consumePendingContainerTransformKey
import com.soundly.ui.navigation.containerOpenTransition
import com.soundly.ui.theme.soundlyTopEdgeScrim
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
private sealed interface LibraryDetailDestination {
    val transitionKey: String?

    @Immutable
    data class Album(
        val id: Long,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : LibraryDetailDestination

    @Immutable
    data class Artist(
        val id: Long,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : LibraryDetailDestination

    @Immutable
    data class CloudAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val thumbnailUrl: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : LibraryDetailDestination

    @Immutable
    data class CloudArtist(
        val id: String,
        val name: String,
        val thumbnailUrl: String,
        val url: String,
        override val transitionKey: String? = consumePendingContainerTransformKey(),
    ) : LibraryDetailDestination
}

private fun LibraryDetailDestination?.sameEntityAs(other: LibraryDetailDestination?): Boolean {
    if (this == null || other == null) return false
    return when (this) {
        is LibraryDetailDestination.Album -> other is LibraryDetailDestination.Album && id == other.id
        is LibraryDetailDestination.Artist -> other is LibraryDetailDestination.Artist && id == other.id
        is LibraryDetailDestination.CloudAlbum -> other is LibraryDetailDestination.CloudAlbum && id == other.id
        is LibraryDetailDestination.CloudArtist -> other is LibraryDetailDestination.CloudArtist && id == other.id
    }
}

private fun LibraryDetailDestination.toPersistedValue(): String = when (this) {
    is LibraryDetailDestination.Album -> "album:$id"
    is LibraryDetailDestination.Artist -> "artist:$id"
    is LibraryDetailDestination.CloudAlbum -> "cloud_album:$id|$title|$artist|$thumbnailUrl"
    is LibraryDetailDestination.CloudArtist -> "cloud_artist:$id|$name|$thumbnailUrl|$url"
}

private fun persistedValueToDestination(value: String): LibraryDetailDestination? {
    val parts = value.split(":", limit = 2)
    if (parts.size != 2) return null
    return when (parts[0]) {
        "album" -> parts[1].toLongOrNull()?.let { LibraryDetailDestination.Album(it, transitionKey = null) }
        "artist" -> parts[1].toLongOrNull()?.let { LibraryDetailDestination.Artist(it, transitionKey = null) }
        "cloud_album" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) LibraryDetailDestination.CloudAlbum(sub[0], sub[1], sub[2], sub[3], transitionKey = null) else null
        }
        "cloud_artist" -> {
            val sub = parts[1].split("|")
            if (sub.size == 4) LibraryDetailDestination.CloudArtist(sub[0], sub[1], sub[2], sub[3], transitionKey = null) else null
        }
        else -> null
    }
}

private val detailStackSaver = listSaver<SnapshotStateList<LibraryDetailDestination>, String>(
    save = { stack -> stack.map { it.toPersistedValue() } },
    restore = { values ->
        mutableStateListOf<LibraryDetailDestination>().apply {
            values.mapNotNullTo(this, ::persistedValueToDestination)
        }
    }
)

@Composable
fun LibraryPage(
    viewModel: LibraryViewModel,
    onAlbumDetailVisibilityChanged: (Boolean) -> Unit,
    onArtistEdgeToEdgeChanged: (Boolean) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onViewQueue: () -> Unit = {},
    externalArtistRequest: Long? = null,
    onExternalRequestConsumed: () -> Unit = {},
    onCurrentArtistChanged: (Long?) -> Unit = {},
    isHostPageVisible: Boolean = true
) {
    DebugRecompose("LibraryPage", logEvery = 15)
    val detailStack = rememberSaveable(saver = detailStackSaver) { mutableStateListOf<LibraryDetailDestination>() }
    val currentDetail = detailStack.lastOrNull()

    val onAlbumDetailVisibilityChangedStable = remember(onAlbumDetailVisibilityChanged) { { v: Boolean -> onAlbumDetailVisibilityChanged(v) } }
    val onArtistEdgeToEdgeChangedStable = remember(onArtistEdgeToEdgeChanged) { { v: Boolean -> onArtistEdgeToEdgeChanged(v) } }
    val onPlaySongStable = remember(onPlaySong) { { s: Song, q: List<Song> -> onPlaySong(s, q) } }
    val onPlayCollectionStable = remember(onPlayCollection) { { q: List<Song>, b: Boolean -> onPlayCollection(q, b) } }
    val onViewQueueStable = remember(onViewQueue) { { onViewQueue() } }

    LaunchedEffect(currentDetail) {
        onCurrentArtistChanged((currentDetail as? LibraryDetailDestination.Artist)?.id)
    }

    val openDetail: (LibraryDetailDestination) -> Unit = remember(detailStack) {
        { destination ->
            if (!detailStack.lastOrNull().sameEntityAs(destination)) {
                detailStack.add(destination)
            }
        }
    }

    val popDetail: () -> Unit = remember(detailStack) {
        {
            if (detailStack.isNotEmpty()) {
                detailStack.removeAt(detailStack.lastIndex)
            }
        }
    }

    val onAlbumNav: (Long) -> Unit = remember(openDetail) { { openDetail(LibraryDetailDestination.Album(it)) } }
    val onArtistNav: (Long) -> Unit = remember(openDetail) { { openDetail(LibraryDetailDestination.Artist(it)) } }
    val onCloudAlbumNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, t, a, thumb -> openDetail(LibraryDetailDestination.CloudAlbum(id, t, a, thumb)) }
    }
    val onCloudArtistNav: (String, String, String, String) -> Unit = remember(openDetail) {
        { id, n, thumb, url -> openDetail(LibraryDetailDestination.CloudArtist(id, n, thumb, url)) }
    }

    LaunchedEffect(externalArtistRequest, isHostPageVisible) {
        if (isHostPageVisible) {
            externalArtistRequest?.let {
                openDetail(LibraryDetailDestination.Artist(it, transitionKey = null))
                onExternalRequestConsumed()
            }
        }
    }

    val songsLabel = stringResource(R.string.library_option_songs)
    val albumsLabel = stringResource(R.string.library_option_albums)
    val artistsLabel = stringResource(R.string.library_option_artists)
    val options = remember(songsLabel, albumsLabel, artistsLabel) {
        persistentListOf(songsLabel, albumsLabel, artistsLabel)
    }

    val pagerState = rememberPagerState { options.size }
    val songsListState = rememberLazyListState()
    val albumsGridState = rememberLazyGridState()
    val artistsGridState = rememberLazyGridState()
    val artistsListState = rememberLazyListState()

    val isArtistDetailVisible = currentDetail is LibraryDetailDestination.Artist ||
        currentDetail is LibraryDetailDestination.CloudArtist

    LaunchedEffect(currentDetail != null) { onAlbumDetailVisibilityChangedStable(currentDetail != null) }
    LaunchedEffect(isArtistDetailVisible) { onArtistEdgeToEdgeChangedStable(isArtistDetailVisible) }

    val backStackCoordinator = LocalBackStackCoordinator.current
    val backHandlerEnabled = detailStack.isNotEmpty() && isHostPageVisible && !backStackCoordinator.isOverlayActive

    DisposableEffect(Unit) {
        onDispose {
            onAlbumDetailVisibilityChangedStable(false)
            onArtistEdgeToEdgeChangedStable(false)
        }
    }

    DetailSlideHost(
        stack = detailStack,
        backEnabled = backHandlerEnabled,
        onBack = popDetail,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        transitionSpec = { containerOpenTransition() },
    ) { destination ->
        when (destination) {
            is LibraryDetailDestination.Album -> DetailContainerTarget(key = destination.transitionKey) {
                AlbumDetailScreen(
                    albumId = destination.id,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onBack = popDetail,
                    onViewQueue = onViewQueueStable,
                    onPlaySong = onPlaySongStable,
                    onPlayCollection = onPlayCollectionStable
                )
            }
            is LibraryDetailDestination.Artist -> DetailContainerTarget(
                key = destination.transitionKey,
                isDarkContainer = true,
            ) {
                ArtistDetailScreen(
                    artistId = destination.id,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onBack = popDetail,
                    onViewQueue = onViewQueueStable,
                    onPlaySong = onPlaySongStable,
                    onPlayCollection = onPlayCollectionStable
                )
            }
            is LibraryDetailDestination.CloudAlbum -> DetailContainerTarget(key = destination.transitionKey) {
                AlbumDetailScreen(
                    albumId = 0L,
                    cloudAlbumId = destination.id,
                    cloudTitle = destination.title,
                    cloudArtist = destination.artist,
                    cloudThumbnailUrl = destination.thumbnailUrl,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onBack = popDetail,
                    onViewQueue = onViewQueueStable,
                    onPlaySong = onPlaySongStable,
                    onPlayCollection = onPlayCollectionStable
                )
            }
            is LibraryDetailDestination.CloudArtist -> DetailContainerTarget(
                key = destination.transitionKey,
                isDarkContainer = true,
            ) {
                ArtistDetailScreen(
                    artistId = 0L,
                    cloudArtistId = destination.id,
                    cloudName = destination.name,
                    cloudThumbnailUrl = destination.thumbnailUrl,
                    cloudUrl = destination.url,
                    onAlbumClick = onAlbumNav,
                    onArtistClick = onArtistNav,
                    onCloudAlbumClick = onCloudAlbumNav,
                    onCloudArtistClick = onCloudArtistNav,
                    onBack = popDetail,
                    onViewQueue = onViewQueueStable,
                    onPlaySong = onPlaySongStable,
                    onPlayCollection = onPlayCollectionStable
                )
            }
            null -> LibraryMainContent(
                viewModel = viewModel,
                options = options,
                pagerState = pagerState,
                songsListState = songsListState,
                albumsGridState = albumsGridState,
                artistsGridState = artistsGridState,
                artistsListState = artistsListState,
                isMainVisible = currentDetail == null,
                onAlbumClick = onAlbumNav,
                onArtistClick = onArtistNav,
                onViewQueue = onViewQueueStable,
                onPlaySong = onPlaySongStable,
                onPlayCollection = onPlayCollectionStable
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryMainContent(
    viewModel: LibraryViewModel,
    options: ImmutableList<String>,
    pagerState: PagerState,
    songsListState: LazyListState,
    albumsGridState: LazyGridState,
    artistsGridState: LazyGridState,
    artistsListState: LazyListState,
    isMainVisible: Boolean,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onViewQueue: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val songsSortOption by viewModel.songsSortOption.collectAsStateWithLifecycle()
    val albumsSortOption by viewModel.albumsSortOption.collectAsStateWithLifecycle()
    val artistsLayoutMode by viewModel.artistsLayoutMode.collectAsStateWithLifecycle()

    val displayedPage by remember(pagerState) {
        derivedStateOf { if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage }
    }
    val density = LocalDensity.current
    val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val fixedTitleAreaDp = 74.dp
    // Altura determinista de la sub-cabecera colapsable (List_options 48dp + Spacer 12dp)
    val defaultSubHeaderDp = 60.dp
    val defaultSubHeaderPx = remember(density) { with(density) { defaultSubHeaderDp.toPx() } }
    var subHeaderHeightPx by remember(defaultSubHeaderPx) { mutableFloatStateOf(defaultSubHeaderPx) }
    var subHeaderOffsetPx by remember { mutableFloatStateOf(0f) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    RegisterFloatingTabFilter(
        title = stringResource(R.string.nav_music),
        options = options,
        selectedIndex = { displayedPage },
        revealProgress = { 1f },
        onSelect = { index ->
            coroutineScope.launch {
                pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 320f)
                )
            }
        },
        enabled = isMainVisible,
    )

    fun activeTabScrollOffsetPx(): Float? {
        return when (displayedPage) {
            0 -> if (songsListState.firstVisibleItemIndex == 0) songsListState.firstVisibleItemScrollOffset.toFloat() else null
            1 -> if (albumsGridState.firstVisibleItemIndex == 0) albumsGridState.firstVisibleItemScrollOffset.toFloat() else null
            2 -> when (artistsLayoutMode) {
                ArtistsLayoutMode.Grid -> if (artistsGridState.firstVisibleItemIndex == 0) artistsGridState.firstVisibleItemScrollOffset.toFloat() else null
                ArtistsLayoutMode.List -> if (artistsListState.firstVisibleItemIndex == 0) artistsListState.firstVisibleItemScrollOffset.toFloat() else null
            }
            else -> 0f
        }
    }

    fun settleSubHeaderTo(targetPx: Float) {
        settleJob?.cancel()
        if (abs(subHeaderOffsetPx - targetPx) < 0.5f) {
            subHeaderOffsetPx = targetPx
            return
        }
        settleJob = coroutineScope.launch {
            animate(
                initialValue = subHeaderOffsetPx,
                targetValue = targetPx,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f)
            ) { value, _ ->
                subHeaderOffsetPx = value
            }
        }
    }

    // Conexión de scroll:
    // - La sub-cabecera (tab + botones) solo vive arriba del todo; se oculta 1:1 con el inicio de la lista.
    // - Si el usuario está más abajo y escrolea hacia arriba, la tab NO reaparece hasta llegar arriba de la lista.
    val nestedScrollConnection = remember(
        songsListState,
        albumsGridState,
        artistsGridState,
        artistsListState,
        coroutineScope,
    ) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val dy = consumed.y
                if (abs(dy) < 0.01f) return Offset.Zero
                settleJob?.cancel()
                val maxHide = subHeaderHeightPx.coerceAtLeast(1f)
                val topScrollPx = activeTabScrollOffsetPx()
                subHeaderOffsetPx = if (topScrollPx != null && topScrollPx <= maxHide) {
                    (-topScrollPx).coerceIn(-maxHide, 0f)
                } else {
                    -maxHide
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val maxHide = subHeaderHeightPx.coerceAtLeast(1f)
                val topScrollPx = activeTabScrollOffsetPx()
                val target = if (topScrollPx != null && topScrollPx <= maxHide) {
                    (-topScrollPx).coerceIn(-maxHide, 0f)
                } else {
                    -maxHide
                }
                settleSubHeaderTo(target)
                return Velocity.Zero
            }
        }
    }

    // Al cambiar de pestaña, sincronizamos suavemente la sub-cabecera con la posición superior de la nueva pestaña.
    LaunchedEffect(displayedPage, artistsLayoutMode) {
        val maxHide = subHeaderHeightPx.coerceAtLeast(1f)
        val topScrollPx = activeTabScrollOffsetPx()
        val target = if (topScrollPx != null && topScrollPx <= maxHide) {
            (-topScrollPx).coerceIn(-maxHide, 0f)
        } else {
            -maxHide
        }
        settleSubHeaderTo(target)
    }

    val context = LocalContext.current
    val topPadding = statusBarTopDp + fixedTitleAreaDp + with(density) { subHeaderHeightPx.toDp() }
    val pageBackgroundColor = MaterialTheme.colorScheme.background

    val sortMenuItems = remember(context) {
        LibrarySortOption.entries.map {
            ListOptionsMenuItem(it.storageValue, context.getString(it.labelResId))
        }
    }
    val playLabel = stringResource(R.string.library_btn_play)
    val shuffleLabel = stringResource(R.string.library_btn_shuffle)
    val sortLabel = stringResource(R.string.library_btn_sort)
    val formatLabel = stringResource(R.string.library_btn_format)

    val songsLeadingActions = remember(viewModel, songsSortOption, playLabel, shuffleLabel, onPlayCollection) {
        listOf(
            ListOptionsLeadingAction(Icons.Rounded.PlayArrow, playLabel) {
                coroutineScope.launch {
                    val queue = viewModel.getSortedSongsSnapshot(songsSortOption)
                    if (queue.isNotEmpty()) onPlayCollection(queue, false)
                }
            },
            ListOptionsLeadingAction(Icons.Rounded.Shuffle, shuffleLabel) {
                coroutineScope.launch {
                    val queue = viewModel.getSortedSongsSnapshot(songsSortOption)
                    if (queue.isNotEmpty()) onPlayCollection(queue, true)
                }
            }
        )
    }

    val albumsLeadingActions = remember(viewModel, albumsSortOption, shuffleLabel, onPlayCollection) {
        listOf(
            ListOptionsLeadingAction(Icons.Rounded.Shuffle, shuffleLabel) {
                coroutineScope.launch {
                    val queue = viewModel.getAlbumsPlaybackQueueSnapshot(albumsSortOption)
                    if (queue.isNotEmpty()) onPlayCollection(queue, true)
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        // CAPA 1: Contenido a pantalla completa con blur progresivo superior nativo de Mochi
        HorizontalPager(
            state = pagerState,
            key = { page -> "library_tab_$page" },
            modifier = Modifier
                .fillMaxSize()
                .mochiScrollEdgeBlur(top = statusBarTopDp + 104.dp),
            beyondViewportPageCount = 2
        ) { page ->
            when (page) {
                0 -> SongsTabHost(
                    viewModel = viewModel,
                    listState = songsListState,
                    sortOption = songsSortOption,
                    onPlaySong = onPlaySong,
                    onOpenAlbum = onAlbumClick,
                    onOpenArtist = onArtistClick,
                    onViewQueue = onViewQueue,
                    topPadding = topPadding
                )
                1 -> AlbumsTabHost(
                    viewModel = viewModel,
                    gridState = albumsGridState,
                    sortOption = albumsSortOption,
                    onAlbumClick = onAlbumClick,
                    topPadding = topPadding
                )
                2 -> ArtistsTabHost(
                    viewModel = viewModel,
                    gridState = artistsGridState,
                    listState = artistsListState,
                    layoutMode = artistsLayoutMode,
                    onArtistClick = onArtistClick,
                    topPadding = topPadding
                )
            }
        }

        // CAPA 2A: Borde superior unificado con Mochi VisualEffects (blur progresivo + fundido)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusBarTopDp + 114.dp)
                .align(Alignment.TopCenter)
                .soundlyTopEdgeScrim(
                    pageBackground = pageBackgroundColor,
                    extent = 32.dp,
                )
        )

        // CAPA 2B: Barra colapsable de opciones de lista (MochiButtonGroup + MochiDropdown) bajo "Music"
        // El cambio de pestaña (Songs/Albums/Artists) se maneja siempre desde el Header flotante.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = statusBarTopDp + fixedTitleAreaDp)
                .align(Alignment.TopCenter)
                .clipToBounds()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, subHeaderOffsetPx.roundToInt()) }
                    .onSizeChanged { size ->
                        if (size.height > 0) {
                            val measured = size.height.toFloat()
                            if (abs(subHeaderHeightPx - measured) > 1f) {
                                subHeaderHeightPx = measured
                            }
                        }
                    }
            ) {
                // Opciones de lista con componentes Mochi (MochiButtonGroup + MochiDropdown)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .graphicsLayer {
                            val collapse = (-subHeaderOffsetPx / subHeaderHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val raw = (collapse / 0.52f).coerceIn(0f, 1f)
                            val fade = raw * raw * (3f - 2f * raw)
                            alpha = 1f - fade
                            val s = 1f - 0.04f * fade
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                ) {
                    Crossfade(
                        targetState = displayedPage,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                        label = "libraryListOptions"
                    ) { page ->
                        when (page) {
                            0 -> List_options(
                                leadingActions = songsLeadingActions,
                                trailingAction = ListOptionsTrailingAction.Menu(
                                    label = context.getString(songsSortOption.labelResId),
                                    options = sortMenuItems,
                                    selectedOptionId = songsSortOption.storageValue,
                                    onOptionSelected = { viewModel.setSongsSort(LibrarySortOption.fromStorage(it)) },
                                    icon = Icons.Rounded.Sort,
                                    contentDescription = sortLabel
                                ),
                                topPadding = 6.dp,
                                horizontalPadding = 0.dp,
                            )
                            1 -> List_options(
                                leadingActions = albumsLeadingActions,
                                trailingAction = ListOptionsTrailingAction.Menu(
                                    label = context.getString(albumsSortOption.labelResId),
                                    options = sortMenuItems,
                                    selectedOptionId = albumsSortOption.storageValue,
                                    onOptionSelected = { viewModel.setAlbumsSort(LibrarySortOption.fromStorage(it)) },
                                    icon = Icons.Rounded.Sort,
                                    contentDescription = sortLabel
                                ),
                                topPadding = 6.dp,
                                horizontalPadding = 0.dp,
                            )
                            else -> List_options(
                                leadingActions = emptyList(),
                                trailingAction = ListOptionsTrailingAction.Toggle(
                                    label = context.getString(artistsLayoutMode.labelResId),
                                    icon = if (artistsLayoutMode == ArtistsLayoutMode.Grid) Icons.Rounded.GridView else Icons.Rounded.ViewAgenda,
                                    onClick = { viewModel.toggleArtistsLayout() },
                                    contentDescription = formatLabel
                                ),
                                topPadding = 6.dp,
                                horizontalPadding = 0.dp,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // CAPA 3: Título "Music" SIEMPRE fijo y visible arriba sobre el blur progresivo de Mochi
        SoundlyUserHeader(
            mode = HeaderMode.LIBRARY,
            useStatusBarsPadding = false,
            horizontalPadding = 20.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTopDp + 10.dp, end = 160.dp)
        )
    }
}

@Composable
private fun SongsTabHost(
    viewModel: LibraryViewModel,
    listState: LazyListState,
    sortOption: LibrarySortOption,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onViewQueue: () -> Unit,
    topPadding: Dp
) {
    val songs = viewModel.librarySongs.collectAsLazyPagingItems()
    SongsScreen(
        viewModel = viewModel,
        songs = songs,
        listState = listState,
        onPlaySong = onPlaySong,
        sortOption = sortOption,
        onOpenAlbum = onOpenAlbum,
        onOpenArtist = onOpenArtist,
        onViewQueue = onViewQueue,
        topPadding = topPadding
    )
}

@Composable
private fun AlbumsTabHost(
    viewModel: LibraryViewModel,
    gridState: LazyGridState,
    sortOption: LibrarySortOption,
    onAlbumClick: (Long) -> Unit,
    topPadding: Dp
) {
    val albums = viewModel.libraryAlbums.collectAsLazyPagingItems()
    AlbumsScreen(
        viewModel = viewModel,
        albums = albums,
        onAlbumClick = onAlbumClick,
        gridState = gridState,
        sortOption = sortOption,
        topPadding = topPadding
    )
}

@Composable
private fun ArtistsTabHost(
    viewModel: LibraryViewModel,
    gridState: LazyGridState,
    listState: LazyListState,
    layoutMode: ArtistsLayoutMode,
    onArtistClick: (Long) -> Unit,
    topPadding: Dp
) {
    val artists = viewModel.libraryArtists.collectAsLazyPagingItems()
    ArtistsScreen(
        viewModel = viewModel,
        artists = artists,
        onArtistClick = onArtistClick,
        gridState = gridState,
        listState = listState,
        layoutMode = layoutMode,
        topPadding = topPadding
    )
}


