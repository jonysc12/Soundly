package com.soundly.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.model.Album
import com.soundly.data.model.Song
import com.soundly.data.repository.HomeRecentsLayout
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.feature.biblioteca.CreatePlaylistBottomSheet
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.components.LocalMediaActions
import com.soundly.feature.library.components.MediaActionRequest
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenu
import com.soundly.feature.search.SearchMode
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.CloudHomeCarouselSection
import com.soundly.ui.componentes.CloudHomeSection
import com.soundly.ui.componentes.CloudLibrarySection
import com.soundly.ui.componentes.CloudMixedSection
import com.soundly.ui.componentes.CloudTrendingCardSection
import com.soundly.ui.componentes.HeaderMode
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.OptionPill
import com.soundly.ui.componentes.SoundlyUserHeader
import com.soundly.ui.componentes.edit.SongEditSheet
import com.soundly.ui.componentes.isDirectPlayItem
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.soundlyTopEdgeScrim
import kotlinx.collections.immutable.ImmutableList

/**
 * Página principal del feed Home (modo nube y biblioteca local).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomePage(
    listState: LazyListState = rememberLazyListState(),
    viewModel: HomeViewModel = hiltViewModel(),
    playbackViewModel: PlaybackViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel(),
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudPlaylistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onPlaylistClick: (String) -> Unit = {},
    onViewQueue: () -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> },
    onNewReleasesClick: () -> Unit = {},
    onRankingsClick: () -> Unit = {},
    onMoodsGenresClick: () -> Unit = {},
    onPodcastsClick: () -> Unit = {},
    onSearchClick: (SearchMode) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val hasTopPicksContent by viewModel.hasTopPicksContent.collectAsStateWithLifecycle()
    val hostActive = LocalDetailHeaderHostActive.current

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onHomeVisible()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        viewModel.onHomeVisible()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val onAlbumClickStable = onAlbumClick
    val onArtistClickStable = onArtistClick
    val onCloudAlbumClickStable = onCloudAlbumClick
    val onCloudArtistClickStable = onCloudArtistClick
    val onCloudPlaylistClickStable = onCloudPlaylistClick
    val onPlaylistClickStable = onPlaylistClick
    val onMoodClickStable = onMoodClick

    // Handler memoizado para items de la nube
    val cloudItemClickHandler = remember(onCloudAlbumClickStable, onCloudArtistClickStable, onCloudPlaylistClickStable, viewModel, playbackViewModel) {
        { item: CloudHomeItem ->
            val isSong = item.isDirectPlayItem()
            when {
                isSong -> {
                    val videoUrl = if (item.videoUrl.isNotEmpty()) item.videoUrl
                    else "https://www.youtube.com/watch?v=${item.id}"
                    val cloudSong = CloudSong(
                        id = item.id,
                        title = item.title,
                        artist = item.subtitle,
                        album = "",
                        duration = "0:00",
                        thumbnailUrl = item.thumbnailUrl,
                        streamUrl = null,
                        videoUrl = videoUrl
                    )
                    viewModel.playCloudSong(cloudSong, playbackViewModel)
                }
                item.type == ResultType.ALBUM || item.id.startsWith("MPREb_") || item.id.startsWith("OLAK5uy_") ->
                    onCloudAlbumClickStable(item.id, item.title, item.subtitle, item.thumbnailUrl)
                item.type == ResultType.ARTIST || item.id.startsWith("UC") ->
                    onCloudArtistClickStable(item.id, item.title, item.thumbnailUrl, item.videoUrl)
                else ->
                    onCloudPlaylistClickStable(item.id, item.title, item.subtitle, item.thumbnailUrl)
            }
        }
    }

    var menuSong by remember { mutableStateOf<Pair<Song, Rect?>?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var songToEdit by remember { mutableStateOf<Song?>(null) }
    var showCreatePlaylistSheet by remember { mutableStateOf(false) }

    // "Recientes": usamos rememberUpdatedState para que onRecentsClick no se invalide cada vez que cambia uiState.recents.
    val recentsQueue = remember(uiState.recents) { uiState.recents.mapNotNull { it.song } }
    val latestRecentsQueue = rememberUpdatedState(recentsQueue)
    val onRecentsClick = remember(cloudItemClickHandler, playbackViewModel) {
        { item: HomeRecentItem ->
            val song = item.song
            if (song != null) {
                playbackViewModel.play(song, latestRecentsQueue.value)
            } else {
                item.cloudItem?.let { cloudItemClickHandler(it) }
            }
            Unit
        }
    }
    val globalMediaActions = LocalMediaActions.current
    val onRecentsLongClick = remember(globalMediaActions, onRecentsClick) {
        { item: HomeRecentItem, origin: Rect? ->
            when {
                item.song != null -> menuSong = item.song to origin
                item.cloudItem != null -> globalMediaActions?.invoke(
                    MediaActionRequest(item.cloudItem, origin) { onRecentsClick(item) }
                )
            }
            Unit
        }
    }

    val recentsBelowCloudFeed =
        uiState.isCloudEnabled &&
            uiState.isGuestMode &&
            !uiState.isOrderCustomized &&
            uiState.cloudSectionsWithType.isNotEmpty() &&
            HomeSectionType.RECENTS in uiState.sectionsOrder &&
            HomeSectionType.CLOUD_RECOMMENDATIONS in uiState.sectionsOrder

    val onSetRecentsLayout = remember(viewModel) { { layout: HomeRecentsLayout -> viewModel.setRecentsLayout(layout) } }
    val onFetchArtistSongs = remember(viewModel) {
        suspend { id: String, name: String, thumb: String -> viewModel.getArtistTopSongs(id, name, thumb) }
    }
    val onPlayCloudSongs = remember(viewModel, playbackViewModel) {
        { songs: List<CloudSong>, shuffle: Boolean ->
            viewModel.playCloudSongs(songs, playbackViewModel, shuffle)
        }
    }
    val onCreatePlaylist = remember { { showCreatePlaylistSheet = true } }
    val onSongMenuAt = remember { { song: Song, origin: Rect? -> menuSong = song to origin } }
    val onTopPickClick = remember(viewModel, playbackViewModel, onCloudAlbumClickStable, onCloudPlaylistClickStable) {
        { pick: TopPick, displayTitle: String ->
            viewModel.onTopPickClick(
                pick = pick,
                displayTitle = displayTitle,
                playbackViewModel = playbackViewModel,
                onOpenAlbum = onCloudAlbumClickStable,
                onOpenPlaylist = onCloudPlaylistClickStable,
            )
        }
    }
    val onPlayAlbum = remember(viewModel, playbackViewModel, onAlbumClickStable) {
        { album: Album ->
            val albumSongs = viewModel.getAlbumSongs(album.id)
            if (albumSongs.isNotEmpty()) {
                playbackViewModel.play(albumSongs.first(), albumSongs)
            }
            onAlbumClickStable(album.id)
        }
    }
    val onRecapClick = remember(onPlaylistClickStable) {
        { onPlaylistClickStable(com.soundly.data.repository.MusicRepository.TOP_MONTH_RECAP_ID) }
    }

    val recentsSection: @Composable (HomeSectionStyle) -> Unit = remember(
        uiState.recents,
        uiState.showSubtitles,
        uiState.isCloudEnabled,
        onRecentsClick,
        onRecentsLongClick,
        onSetRecentsLayout,
        viewModel,
        playbackViewModel,
    ) {
        { style ->
            HomeRecentsSection(
                items = uiState.recents,
                title = stringResource(HomeSectionType.RECENTS.titleRes),
                subtitle = if (uiState.showSubtitles) {
                    stringResource(R.string.home_section_recents_desc)
                } else {
                    null
                },
                layoutFlow = viewModel.recentsLayout,
                onSetLayout = onSetRecentsLayout,
                nowPlayingKeyFlow = playbackViewModel.nowPlayingKey,
                onClick = onRecentsClick,
                onLongClick = onRecentsLongClick,
                sectionStyle = style,
                isCloudShowcase = uiState.isCloudEnabled,
            )
        }
    }

    val cloudSectionContent: @Composable (CloudSectionDisplay, HomeSectionStyle) -> Unit = remember(
        cloudItemClickHandler,
        viewModel,
        onCloudArtistClickStable,
        onPlaylistClickStable,
        onMoodClickStable,
        onFetchArtistSongs,
        onPlayCloudSongs,
        onCreatePlaylist,
        uiState.useLegacyAlbumDesigns,
        uiState.homeParams,
        uiState.userPlaylists,
    ) {
        { sectionDisplay, sectionStyle ->
            val isStyledShelf = sectionStyle == HomeSectionStyle.CAROUSEL ||
                sectionStyle == HomeSectionStyle.LIST ||
                sectionStyle == HomeSectionStyle.GRID
            if (sectionDisplay.section.isMyPlaylistsShelf()) {
                CloudLibrarySection(
                    section = sectionDisplay.section,
                    viewModel = viewModel,
                    onItemClick = cloudItemClickHandler,
                    onPlaySongs = onPlayCloudSongs,
                    homePlaylists = uiState.userPlaylists,
                    renderPlaylistShelf = if (isStyledShelf) {
                        { section -> StyledCloudShelfSection(section, sectionStyle, cloudItemClickHandler) }
                    } else null,
                )
            } else if (isStyledShelf) {
                StyledCloudShelfSection(sectionDisplay.section, sectionStyle, cloudItemClickHandler)
            } else {
                val effectiveLegacy = if (sectionStyle == HomeSectionStyle.CARDS) false else uiState.useLegacyAlbumDesigns
                when (sectionDisplay.displayType) {
                    CloudSectionDisplayType.TRENDING -> CloudTrendingCardSection(
                        section = sectionDisplay.section,
                        onItemClick = cloudItemClickHandler
                    )
                    CloudSectionDisplayType.QUICK_PICKS -> CloudHomeCarouselSection(
                        section = sectionDisplay.section,
                        viewModel = viewModel,
                        onItemClick = cloudItemClickHandler
                    )
                    CloudSectionDisplayType.MIXED -> CloudMixedSection(
                        section = sectionDisplay.section,
                        viewModel = viewModel,
                        onItemClick = cloudItemClickHandler,
                        onSongClick = cloudItemClickHandler,
                        onArtistClick = onCloudArtistClickStable,
                        onFetchArtistSongs = onFetchArtistSongs,
                        onPlayArtistSongs = onPlayCloudSongs,
                        userPlaylists = uiState.userPlaylists,
                        onPlaylistClick = onPlaylistClickStable,
                        onCreatePlaylist = onCreatePlaylist,
                        useLegacyAlbumDesigns = effectiveLegacy,
                        showUserPlaylists = uiState.homeParams != null,
                    )
                    CloudSectionDisplayType.STANDARD -> CloudHomeSection(
                        section = sectionDisplay.section,
                        viewModel = viewModel,
                        onItemClick = cloudItemClickHandler,
                        onMoodClick = onMoodClickStable,
                        onSongClick = cloudItemClickHandler,
                        onArtistClick = onCloudArtistClickStable,
                        onPlaySongs = onPlayCloudSongs,
                        useLegacyAlbumDesigns = effectiveLegacy
                    )
                }
            }
        }
    }

    val shimmerClockActive = uiState.isLoading || uiState.isCloudLoading || uiState.isInfiniteLoading
    val shimmerHostVisible = hostActive && !LocalBackStackCoordinator.current.isOverlayActive
    val isDark = LocalIsDarkTheme.current

    val onRefreshHome: suspend () -> Unit = remember(viewModel) {
        { viewModel.refresh() }
    }
    val isHomeScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val topEdgeAlpha by animateFloatAsState(
        targetValue = if (isHomeScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "home_top_scrim_alpha",
    )

    ProvideSharedShimmerClock(active = shimmerClockActive, hostVisible = shimmerHostVisible) {
        MochiRefreshLazyColumn(
            onRefresh = onRefreshHome,
            listState = listState,
            modifier = Modifier.fillMaxSize().testTag("home_page_list"),
            contentPadding = PaddingValues(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            scrollEdgeBlurTop = 88.dp,
            scrollEdgeBlurAlpha = { topEdgeAlpha },
            indicatorModifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp),
            overlayContent = {
                HomeTopScrollScrim(
                    visible = isHomeScrolled || topEdgeAlpha > 0.001f,
                    alpha = { topEdgeAlpha },
                    isDark = isDark,
                )
            }
        ) {
            item(
                key = "home_user_header",
                contentType = "home_user_header"
            ) {
                Crossfade(
                    targetState = uiState.isLoading,
                    animationSpec = tween(durationMillis = 300),
                    label = "home_user_header_fade"
                ) { loading ->
                    if (loading) {
                        ShimmerUserHeader(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)
                        )
                    } else {
                        val headerStyle = MaterialTheme.typography.headlineMedium
                        val scaledHeaderStyle = remember(headerStyle) {
                            val scale = 1.1f
                            val fontSize = headerStyle.fontSize
                            val lineHeight = headerStyle.lineHeight
                            headerStyle.copy(
                                fontSize = if (fontSize.isSpecified) fontSize * scale else fontSize,
                                lineHeight = if (lineHeight.isSpecified) lineHeight * scale else lineHeight,
                            )
                        }
                        SoundlyUserHeader(
                            mode = HeaderMode.HOME,
                            useStatusBarsPadding = true,
                            horizontalPadding = 20.dp,
                            titleStyle = scaledHeaderStyle,
                            modifier = Modifier.padding(bottom = 15.dp)
                        )
                    }
                }
            }

            // Barra de vistas del Home
            if (uiState.isCloudEnabled || !uiState.isLoading) {
                item(
                    key = "home_filter_chips",
                    contentType = "home_filter_chips"
                ) {
                    Crossfade(
                        targetState = uiState.isLoading,
                        animationSpec = tween(durationMillis = 300),
                        label = "home_filter_chips_fade"
                    ) { loading ->
                        if (loading) {
                            ShimmerChipRow(modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                        } else {
                            HomeFilterChipRow(
                                chips = uiState.homeFilterChips,
                                selectedParams = uiState.homeParams,
                                onSelect = viewModel::setHomeParams
                            )
                        }
                    }
                }
            }

            if (uiState.isLoading && !uiState.isCloudEnabled) {
                item(key = "local_shimmer_recents", contentType = "home_shimmer_recents") {
                    ShimmerRecentsSection(modifier = soundlyAnimateItem())
                }
                item(key = "local_shimmer_playlists", contentType = "home_shimmer_playlists") {
                    ShimmerPlaylistGridSection(modifier = soundlyAnimateItem())
                }
                item(key = "local_shimmer_albums", contentType = "home_shimmer_albums") {
                    ShimmerAlbumCarouselSection(modifier = soundlyAnimateItem())
                }
                item(key = "local_shimmer_artists", contentType = "home_shimmer_artists") {
                    ShimmerArtistCardsSection(modifier = soundlyAnimateItem())
                }
            }

            if (!uiState.isLoading) {
                uiState.sectionsOrder.forEach { sectionType ->
                    val sectionStyle = uiState.sectionStyles[sectionType] ?: HomeSectionStyle.DEFAULT

                    if (recentsBelowCloudFeed && sectionType == HomeSectionType.RECENTS) {
                        return@forEach
                    }

                    when (sectionType) {
                        HomeSectionType.USER_PLAYLISTS -> {
                            if (uiState.isCloudEnabled) {
                                val showCloudPlaylists = uiState.homeParams == null && uiState.userPlaylists.isNotEmpty()
                                if (showCloudPlaylists) {
                                    item(
                                        key = "home_cloud_user_playlists",
                                        contentType = "home_cloud_user_playlists"
                                    ) {
                                        Box(modifier = soundlyAnimateItem()) {
                                            StyledUserPlaylistsSection(
                                                playlists = uiState.userPlaylists,
                                                style = sectionStyle,
                                                showHeader = sectionStyle != HomeSectionStyle.DEFAULT && sectionStyle != HomeSectionStyle.GRID,
                                                title = stringResource(sectionType.titleRes),
                                                subtitle = if (uiState.showSubtitles) stringResource(R.string.home_section_user_playlists_desc) else null,
                                                onPlaylistClick = onPlaylistClickStable,
                                                onCreatePlaylist = onCreatePlaylist,
                                                isCloud = true,
                                            )
                                        }
                                    }
                                }
                            } else if (uiState.userPlaylists.any { it.showOnHome } || uiState.userPlaylists.isEmpty()) {
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledUserPlaylistsSection(
                                            playlists = uiState.userPlaylists,
                                            style = sectionStyle,
                                            showHeader = true,
                                            title = stringResource(sectionType.titleRes),
                                            subtitle = if (uiState.showSubtitles) stringResource(R.string.home_section_user_playlists_desc) else null,
                                            onPlaylistClick = onPlaylistClickStable,
                                            onCreatePlaylist = onCreatePlaylist,
                                            isCloud = false,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.TOP_PICKS -> {
                            if (uiState.isCloudEnabled && uiState.homeParams == null && hasTopPicksContent) {
                                item(key = "home_top_picks", contentType = "home_top_picks") {
                                    Box(modifier = soundlyAnimateItem()) {
                                        HomeTopPicksHost(
                                            viewModel = viewModel,
                                            fallbackUserName = uiState.userProfile?.name,
                                            sectionStyle = sectionStyle,
                                            onPickClick = onTopPickClick,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.CLOUD_RECOMMENDATIONS -> {
                            if (uiState.isCloudEnabled) {
                                val cloudSections = uiState.cloudSectionsWithType
                                if (cloudSections.isNotEmpty()) {
                                    val firstDisplay = cloudSections[0]
                                    item(
                                        key = "cloud_${firstDisplay.section.pageName}_${firstDisplay.section.title}",
                                        contentType = "cloud_${firstDisplay.displayType.name}"
                                    ) {
                                        Box(modifier = soundlyAnimateItem()) {
                                            WithContainerSection(prefix = "home_cloud_${firstDisplay.section.pageName}_${firstDisplay.section.title}") {
                                                cloudSectionContent(firstDisplay, sectionStyle)
                                            }
                                        }
                                    }

                                    if (recentsBelowCloudFeed && uiState.recents.isNotEmpty()) {
                                        val recentsStyle = uiState.sectionStyles[HomeSectionType.RECENTS] ?: HomeSectionStyle.DEFAULT
                                        item(key = HomeSectionType.RECENTS.name, contentType = HomeSectionType.RECENTS.name) {
                                            Box(modifier = soundlyAnimateItem()) {
                                                recentsSection(recentsStyle)
                                            }
                                        }
                                    }

                                    if (cloudSections.size > 1) {
                                        items(
                                            count = cloudSections.size - 1,
                                            key = { idx ->
                                                val section = cloudSections[idx + 1].section
                                                "cloud_${section.pageName}_${section.title}"
                                            },
                                            contentType = { idx -> "cloud_${cloudSections[idx + 1].displayType.name}" }
                                        ) { idx ->
                                            val sectionDisplay = cloudSections[idx + 1]
                                            Box(modifier = soundlyAnimateItem()) {
                                                WithContainerSection(prefix = "home_cloud_${sectionDisplay.section.pageName}_${sectionDisplay.section.title}") {
                                                    cloudSectionContent(sectionDisplay, sectionStyle)
                                                }
                                            }
                                        }
                                    }
                                }

                                if (uiState.isCloudLoading) {
                                    val expectedCloudShelves = 5
                                    val remainingCount = (expectedCloudShelves - cloudSections.size).coerceAtLeast(1)
                                    val showCloudTop = HomeSectionType.USER_PLAYLISTS !in uiState.hiddenSections &&
                                        uiState.homeParams == null &&
                                        uiState.userPlaylists.isNotEmpty()
                                    items(
                                        count = remainingCount,
                                        key = { offset -> "cloud_shimmer_${cloudSections.size + offset}" },
                                        contentType = { offset -> "cloud_shimmer_slot_${(cloudSections.size + offset).coerceAtMost(4)}" }
                                    ) { offset ->
                                        val slotIndex = cloudSections.size + offset
                                        Box(modifier = soundlyAnimateItem()) {
                                            when (slotIndex) {
                                                0 -> if (showCloudTop) {
                                                    ShimmerSongColumnsSection()
                                                } else {
                                                    ShimmerPlaylistGrid(modifier = Modifier.padding(vertical = 12.dp))
                                                }
                                                1 -> ShimmerSongColumnsSection()
                                                2 -> ShimmerAlbumCarouselSection()
                                                3 -> ShimmerArtistCardsSection()
                                                else -> ShimmerWideItemRowSection()
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HomeSectionType.EXPLORE -> {
                            if (uiState.isCloudEnabled) {
                                item(key = "home_explore_grid", contentType = "home_explore_grid") {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledExploreSection(
                                            style = sectionStyle,
                                            subtitle = if (uiState.showSubtitles) null else null,
                                            onNewReleasesClick = onNewReleasesClick,
                                            onRankingsClick = onRankingsClick,
                                            onMoodsGenresClick = onMoodsGenresClick,
                                            onPodcastsClick = onPodcastsClick,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.RECENTS -> {
                            if (uiState.recents.isNotEmpty()) {
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        recentsSection(sectionStyle)
                                    }
                                }
                            }
                        }

                        HomeSectionType.DISCOVER_ALBUMS -> {
                            if (uiState.discoverAlbums.isNotEmpty()) {
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledDiscoverAlbumsSection(
                                            albums = uiState.discoverAlbums,
                                            style = sectionStyle,
                                            title = stringResource(sectionType.titleRes),
                                            subtitle = if (uiState.showSubtitles) stringResource(R.string.home_section_discover_albums_desc) else null,
                                            useLegacyDesigns = uiState.useLegacyAlbumDesigns,
                                            viewModel = viewModel,
                                            onAlbumClick = onAlbumClickStable,
                                            onPlayAlbum = onPlayAlbum,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.RECENTLY_PLAYED,
                        HomeSectionType.RECENTLY_ADDED,
                        HomeSectionType.RECOMMENDED -> {
                            val songs = when (sectionType) {
                                HomeSectionType.RECENTLY_PLAYED -> uiState.recentlyPlayed
                                HomeSectionType.RECENTLY_ADDED -> uiState.recentlyAdded
                                else -> uiState.recommendedSongs
                            }
                            if (songs.isNotEmpty()) {
                                val descRes = when (sectionType) {
                                    HomeSectionType.RECENTLY_PLAYED -> R.string.home_section_recently_played_desc
                                    HomeSectionType.RECENTLY_ADDED -> R.string.home_section_recently_added_desc
                                    else -> R.string.home_section_recommended_desc
                                }
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledLocalSongsSection(
                                            sectionType = sectionType,
                                            songs = songs,
                                            style = sectionStyle,
                                            title = stringResource(sectionType.titleRes),
                                            subtitle = if (uiState.showSubtitles) stringResource(descRes) else null,
                                            viewModel = viewModel,
                                            playbackViewModel = playbackViewModel,
                                            onMenuAt = onSongMenuAt,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.TOP_ARTISTS -> {
                            if (uiState.mostListenedArtists.isNotEmpty()) {
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledTopArtistsSection(
                                            artists = uiState.mostListenedArtists,
                                            style = sectionStyle,
                                            title = stringResource(sectionType.titleRes),
                                            subtitle = if (uiState.showSubtitles) stringResource(R.string.home_section_top_artists_desc) else null,
                                            onArtistClick = onArtistClickStable,
                                        )
                                    }
                                }
                            }
                        }

                        HomeSectionType.MONTHLY_RECAP -> {
                            if (uiState.isRecapPeriod && uiState.monthlyRecapSongs.isNotEmpty()) {
                                item(key = sectionType.name, contentType = sectionType.name) {
                                    Box(modifier = soundlyAnimateItem()) {
                                        StyledMonthlyRecapSection(
                                            songs = uiState.monthlyRecapSongs,
                                            style = sectionStyle,
                                            onClick = onRecapClick,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.isInfiniteLoading && !uiState.isCloudLoading) {
                item(key = "infinite_loading_indicator", contentType = "home_shimmer_section") {
                    HomeShimmerSection(modifier = soundlyAnimateItem())
                }
            }

            item(key = "home_bottom_spacer", contentType = "home_bottom_spacer") {
                val navStackHeight = LocalNavStackHeight.current
                Spacer(modifier = Modifier.height(navStackHeight + 24.dp))
            }
        }
    }

    menuSong?.let { (song, origin) ->
        HomeSongOverflowMenuHost(
            song = song,
            origin = origin,
            libraryViewModel = libraryViewModel,
            playbackViewModel = playbackViewModel,
            onAlbumClick = onAlbumClick,
            onArtistClick = onArtistClick,
            onViewQueue = onViewQueue,
            onDismiss = { menuSong = null },
            onEditClick = {
                songToEdit = song
                showEditSheet = true
            }
        )
    }

    if (showEditSheet && songToEdit != null) {
        SongEditSheet(
            song = songToEdit!!,
            onDismissRequest = {
                showEditSheet = false
                songToEdit = null
            }
        )
    }

    if (showCreatePlaylistSheet) {
        HomeCreatePlaylistSheetHost(
            libraryViewModel = libraryViewModel,
            isYouTubeDestination = uiState.isCloudEnabled && !uiState.isGuestMode,
            onDismiss = { showCreatePlaylistSheet = false }
        )
    }
}

@Composable
private fun HomeSongOverflowMenuHost(
    song: Song,
    origin: Rect?,
    libraryViewModel: LibraryViewModel,
    playbackViewModel: PlaybackViewModel,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onViewQueue: () -> Unit,
    onDismiss: () -> Unit,
    onEditClick: () -> Unit,
) {
    val userPlaylists by libraryViewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembership by libraryViewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    val favoriteSongIds by libraryViewModel.favoriteSongIds.collectAsStateWithLifecycle()
    SongOverflowMenu(
        song = song,
        source = SongMenuSource.Library,
        userPlaylists = userPlaylists,
        playlistIdsContainingSong = playlistMembership[song.id] ?: emptySet(),
        isFavorite = song.id in favoriteSongIds,
        showMenu = true,
        origin = origin,
        onDismissRequest = onDismiss,
        onPlayNext = { playbackViewModel.playNext(song) },
        onAddToQueue = { playbackViewModel.addToQueue(song) },
        onOpenAlbum = onAlbumClick,
        onOpenArtist = onArtistClick,
        onAddToPlaylist = { libraryViewModel.addSongToPlaylist(it, song.id) },
        onToggleFavorite = { libraryViewModel.toggleSongFavorite(song.id) },
        onDeleteSong = { libraryViewModel.hideSong(song.id) },
        onViewQueue = onViewQueue,
        onEditClick = onEditClick
    )
}

@Composable
private fun HomeCreatePlaylistSheetHost(
    libraryViewModel: LibraryViewModel,
    isYouTubeDestination: Boolean,
    onDismiss: () -> Unit,
) {
    val importState by libraryViewModel.importState.collectAsStateWithLifecycle()
    CreatePlaylistBottomSheet(
        visible = true,
        onDismiss = onDismiss,
        onCreatePlaylist = libraryViewModel::createPlaylist,
        isYouTubeDestination = isYouTubeDestination,
        onImportPlaylist = libraryViewModel::importPlaylist,
        importState = importState,
        onClearImportState = libraryViewModel::clearImportState,
        onCreatePlaylistWithSongs = libraryViewModel::createPlaylistWithSongs
    )
}

@Composable
private fun HomeTopPicksHost(
    viewModel: HomeViewModel,
    fallbackUserName: String?,
    sectionStyle: HomeSectionStyle,
    onPickClick: (TopPick, String) -> Unit,
) {
    val topPicks by viewModel.topPicks.collectAsStateWithLifecycle()
    val isTopPicksLoading by viewModel.isTopPicksLoading.collectAsStateWithLifecycle()
    val loadingTopPickId by viewModel.loadingTopPickId.collectAsStateWithLifecycle()
    val topPicksUserName by viewModel.topPicksUserName.collectAsStateWithLifecycle()

    TopPicksShelf(
        picks = topPicks,
        loadingPickId = loadingTopPickId,
        isLoadingInitial = isTopPicksLoading,
        userName = topPicksUserName ?: fallbackUserName,
        onPickClick = onPickClick,
        sectionStyle = sectionStyle,
    )
}

@Composable
private fun BoxScope.HomeTopScrollScrim(
    visible: Boolean,
    alpha: () -> Float,
    isDark: Boolean,
) {
    if (!visible) return

    val tintColor = if (isDark) Color(0xFF0A0A0A) else Color(0xFFFFFFFF)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp)
            .align(Alignment.TopCenter)
            .soundlyTopEdgeScrim(
                pageBackground = tintColor,
                extent = 28.dp,
                alpha = alpha,
            )
    )
}

@Composable
fun UserProfileHeader(profile: YouTubeProfile) {
    val avatarModel: Any = profile.avatarUrl.ifEmpty { R.drawable.carga }
    val avatarRequest = rememberStableCoverRequest(
        model = avatarModel,
        targetSizePx = 128
    )
    val avatarHasCache = profile.avatarUrl.isEmpty() || avatarRequest.placeholderMemoryCacheKey != null
    val fallbackPainter = rememberCargaPainter()
    var isAvatarLoading by remember(profile.avatarUrl) { mutableStateOf(!avatarHasCache) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholder = if (avatarHasCache) null else fallbackPainter,
                error = fallbackPainter,
                onLoading = { if (!avatarHasCache) isAvatarLoading = true },
                onSuccess = {
                    isAvatarLoading = false
                    recordCoverModelCacheKey(avatarModel, it.result.memoryCacheKey)
                },
                onError = { isAvatarLoading = false }
            )
            ShimmerItemOverlay(
                visible = isAvatarLoading,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column {
            Text(
                text = "Hola,",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun HomeSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp
        ),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 24.dp)
    )
}

@Composable
fun HomeSectionSubtitle(subtitle: String) {
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp)
    )
    Spacer(Modifier.height(8.dp))
}

/**
 * Fila de chips para cambiar la vista del Home (filtro por estado de ánimo). Cada chip envía
 * sus `params` al ViewModel, que re-consulta YouTube Music (`FEmusic_home`) con ese filtro
 * para obtener secciones personalizadas adicionales.
 */
@Composable
fun HomeFilterChipRow(
    chips: ImmutableList<HomeFilterChip>,
    selectedParams: String?,
    onSelect: (String?) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(chips, key = { it.label }, contentType = { "home_filter_chip" }) { chip ->
            val selected = (chip.params ?: "") == (selectedParams ?: "")
            val onChipClick = remember(selected, chip.params, onSelect) {
                { onSelect(if (selected) null else chip.params) }
            }
            // Mismo lenguaje visual que los OptionPill de la biblioteca: al tocar el chip
            // activo se vuelve a la vista por defecto ("Todo").
            OptionPill(
                text = chip.label,
                selected = selected,
                onClick = onChipClick
            )
        }
    }
}
