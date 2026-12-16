package com.soundly.feature.library.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.feature.library.components.LocalMediaActionPreparation
import com.soundly.feature.library.components.LocalMediaActions
import com.soundly.feature.library.components.LocalSongMenuTrigger
import com.soundly.feature.library.components.MediaActionRequest
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.SongMenuTrigger
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.fadingEdge
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import ui.feice.mochi.effect.elastic.mochiPressDeform

@Immutable
internal data class ArtistImmersivePalette(
    val rawColor: Color,
    val lightTint: Color,
    val saturatedTint: Color,
    val hasColor: Boolean,
    val isDark: Boolean,
    val titleColor: Color,
    val actionColor: Color,
)

internal enum class ArtistCatalogKind {
    SONGS,
    ALBUMS,
    VIDEOS,
    ARTISTS,
    PLAYLISTS,
    MIXED,
}

internal fun resolveArtistCatalogKind(
    categoryKey: String,
    items: List<CloudHomeItem>,
): ArtistCatalogKind {
    when (categoryKey) {
        "songs" -> return ArtistCatalogKind.SONGS
        "videos" -> return ArtistCatalogKind.VIDEOS
        "albums", "singles" -> return ArtistCatalogKind.ALBUMS
    }
    if (items.isEmpty()) return ArtistCatalogKind.MIXED
    val counts = items.groupingBy { it.type }.eachCount()
    val total = items.size
    return when {
        (counts[ResultType.ARTIST] ?: 0) >= total * 0.7f -> ArtistCatalogKind.ARTISTS
        (counts[ResultType.VIDEO] ?: 0) >= total * 0.7f -> ArtistCatalogKind.VIDEOS
        (counts[ResultType.SONG] ?: 0) + (counts[ResultType.VIDEO] ?: 0) >= total * 0.7f -> ArtistCatalogKind.SONGS
        (counts[ResultType.PLAYLIST] ?: 0) >= total * 0.7f -> ArtistCatalogKind.PLAYLISTS
        (counts[ResultType.ALBUM] ?: 0) >= total * 0.7f -> ArtistCatalogKind.ALBUMS
        else -> ArtistCatalogKind.MIXED
    }
}

private val CatalogGridCardShape = RoundedCornerShape(22.dp)
private val CatalogVideoCardShape = RoundedCornerShape(18.dp)
private val CatalogVideoRowThumbShape = RoundedCornerShape(12.dp)
private val CatalogSongRowThumbShape = RoundedCornerShape(14.dp)
private val CatalogAlbumRowThumbShape = RoundedCornerShape(16.dp)
private val ExplicitBadgeShape = RoundedCornerShape(4.dp)

private val CatalogSharpHeroFadeMask = Brush.verticalGradient(
    0.00f to Color.Black,
    0.48f to Color.Black,
    0.82f to Color.Transparent,
    1.00f to Color.Transparent,
)

private val CatalogBlurredHeroFadeMask = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.36f to Color.Transparent,
    0.64f to Color.Black,
    0.86f to Color.Black,
    0.98f to Color.Transparent,
    1.00f to Color.Transparent,
)

/**
 * Full artist section ("Ver todo") with shared Artist immersive color palette,
 * dual-layer blurred-melt hero, elastic overscroll, inline search, type-aware layouts,
 * and container-transform continuity into child details.
 */
@Composable
internal fun ArtistCatalogScreen(
    artistName: String,
    title: String,
    categoryKey: String,
    artwork: Any?,
    avatarArtwork: Any?,
    palette: ArtistImmersivePalette,
    backgroundColorProvider: () -> Color,
    state: ArtistCatalogState,
    registerHeader: Boolean,
    onBack: () -> Unit,
    onItemClick: (CloudHomeItem, List<CloudHomeItem>) -> Unit,
    onPlayAll: (List<CloudHomeItem>, Boolean) -> Unit,
    onLoadNext: () -> Unit,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val navStackHeight = LocalNavStackHeight.current

    val catalogKind = remember(categoryKey, state.items) {
        resolveArtistCatalogKind(categoryKey, state.items)
    }
    val defaultGrid = catalogKind != ArtistCatalogKind.SONGS
    var isGrid by rememberSaveable(title, defaultGrid) { mutableStateOf(defaultGrid) }
    var searchActive by rememberSaveable(title) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(title) { mutableStateOf("") }

    val displayedItems = remember(state.items, searchActive, searchQuery) {
        val q = searchQuery.trim()
        if (searchActive && q.isNotEmpty()) {
            state.items.filter { item ->
                item.title.contains(q, ignoreCase = true) ||
                    item.subtitle.contains(q, ignoreCase = true)
            }
        } else {
            state.items
        }
    }

    val hasPlayableItems = remember(catalogKind, displayedItems) {
        (catalogKind == ArtistCatalogKind.SONGS || catalogKind == ArtistCatalogKind.VIDEOS) &&
            displayedItems.any { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
    }

    val gridState = rememberLazyGridState()
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val statusBarHeightDp = with(density) { statusBarHeightPx.toDp() }
    val heroBannerHeightDp = remember(configuration.screenWidthDp, statusBarHeightDp) {
        statusBarHeightDp + (configuration.screenWidthDp * 0.56f).dp.coerceIn(196.dp, 256.dp)
    }
    val fallbackHeroHeightPx = remember(heroBannerHeightDp, density) {
        with(density) { heroBannerHeightDp.roundToPx() }
    }
    var measuredHeroHeightPx by remember { mutableIntStateOf(0) }
    val effectiveHeroHeightPx = if (measuredHeroHeightPx > 0) measuredHeroHeightPx else fallbackHeroHeightPx
    val topBarHeightPx = statusBarHeightPx + with(density) { 56.dp.toPx() }

    val scrollProgress = remember(gridState, effectiveHeroHeightPx, topBarHeightPx) {
        {
            if (effectiveHeroHeightPx <= 0) 0f
            else {
                val hero = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "catalog_hero" }
                if (hero == null) 1f
                else {
                    val scrolled = -hero.offset.y.toFloat()
                    (scrolled / (effectiveHeroHeightPx - topBarHeightPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
            }
        }
    }

    var overscrollPx by remember { mutableFloatStateOf(0f) }
    val maxOverscrollPx = remember(density) { with(density) { 120.dp.toPx() } }
    val elasticScroll = remember(maxOverscrollPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (overscrollPx <= 0f || available.y >= 0f) return Offset.Zero
                val consumed = available.y.coerceAtLeast(-overscrollPx)
                overscrollPx = (overscrollPx + consumed).coerceAtLeast(0f)
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                overscrollPx = (overscrollPx + available.y * 0.4f).coerceIn(0f, maxOverscrollPx)
                return Offset(0f, available.y)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                animate(
                    overscrollPx,
                    0f,
                    animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
                ) { v, _ -> overscrollPx = v }
                return Velocity.Zero
            }
        }
    }

    val latestState by rememberUpdatedState(state)
    val latestOnLoadNext by rememberUpdatedState(onLoadNext)
    LaunchedEffect(gridState) {
        snapshotFlow {
            val s = latestState
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            !s.loading && !s.failed && s.continuation != null && total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { shouldLoad -> if (shouldLoad) latestOnLoadNext() }
    }

    val tintSurface = remember(palette) {
        palette.actionColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)
    }
    val activeTintSurface = remember(palette) {
        palette.actionColor.copy(alpha = if (palette.isDark) 0.28f else 0.20f)
    }
    val subtleBorder = remember(palette) {
        palette.actionColor.copy(alpha = if (palette.isDark) 0.22f else 0.16f)
    }
    val primaryFill = if (palette.hasColor) palette.actionColor else MaterialTheme.colorScheme.primary
    val onPrimaryFill = remember(primaryFill, palette.hasColor) {
        if (!palette.hasColor) Color.Unspecified
        else if (primaryFill.luminance() > 0.46f) Color(0xFF111111) else Color.White
    }.let { if (it == Color.Unspecified) MaterialTheme.colorScheme.onPrimary else it }

    val searchOptionLabel = stringResource(if (searchActive) R.string.menu_search_close else R.string.menu_search_in_list)
    val toggleViewOptionLabel = stringResource(if (isGrid) R.string.media_list_view else R.string.media_grid_view)
    val headerOptions = remember(searchActive, isGrid, state.items.isNotEmpty(), searchOptionLabel, toggleViewOptionLabel) {
        buildList {
            if (state.items.isNotEmpty()) {
                add(
                    DetailHeaderOption(
                        icon = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                        label = searchOptionLabel,
                    ) {
                        if (searchActive) {
                            searchQuery = ""
                            searchActive = false
                        } else {
                            searchActive = true
                        }
                    }
                )
            }
            add(
                DetailHeaderOption(
                    icon = if (isGrid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                    label = toggleViewOptionLabel,
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isGrid = !isGrid
                }
            )
        }
    }

    val columns = remember(isGrid, catalogKind) {
        if (!isGrid) {
            GridCells.Fixed(1)
        } else {
            when (catalogKind) {
                ArtistCatalogKind.VIDEOS -> GridCells.Adaptive(240.dp)
                ArtistCatalogKind.ARTISTS -> GridCells.Adaptive(112.dp)
                else -> GridCells.Adaptive(156.dp)
            }
        }
    }

    val sectionScopeKey = remember(artistName, title) {
        "artist_catalog_${artistName.hashCode()}_${title.hashCode()}"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(backgroundColorProvider()) }
            .nestedScroll(elasticScroll),
    ) {
        // Passive background absorber so stray taps on empty canvas never leak to ArtistDetailScreen underneath.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        )

        ArtistCatalogHeroBackground(
            artwork = artwork,
            palette = palette,
            backgroundColorProvider = backgroundColorProvider,
            scrollProgress = scrollProgress,
            overscrollFraction = { (overscrollPx / maxOverscrollPx).coerceIn(0f, 1f) },
            headerHeightPx = effectiveHeroHeightPx,
        )

        WithContainerSection(sectionScopeKey) {
            LazyVerticalGrid(
                columns = columns,
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = overscrollPx },
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = navStackHeight + 32.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (isGrid) 14.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(if (isGrid) 18.dp else 4.dp),
            ) {
                // ── 1. Open Hero Typography (over the blurred melt) ──
                item(
                    key = "catalog_hero",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "hero",
                ) {
                    ArtistCatalogHeroForeground(
                        artistName = artistName,
                        title = title,
                        avatarArtwork = avatarArtwork,
                        totalCount = state.items.size,
                        filteredCount = displayedItems.size,
                        isFiltering = searchActive && searchQuery.isNotBlank(),
                        isLoadingMore = state.loading && state.items.isNotEmpty(),
                        heroHeight = heroBannerHeightDp,
                        palette = palette,
                        scrollProgress = scrollProgress,
                        onHeightMeasured = { measuredHeroHeightPx = it },
                    )
                }

                // ── 2. Contextual Utility & Action Bar + Inline Search ──
                item(
                    key = "catalog_controls",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "controls",
                ) {
                    ArtistCatalogControlStrip(
                        hasPlayableItems = hasPlayableItems,
                        canSearch = state.items.isNotEmpty(),
                        isGrid = isGrid,
                        searchActive = searchActive,
                        searchQuery = searchQuery,
                        palette = palette,
                        primaryFill = primaryFill,
                        onPrimaryFill = onPrimaryFill,
                        tintSurface = tintSurface,
                        activeTintSurface = activeTintSurface,
                        subtleBorder = subtleBorder,
                        onPlay = { onPlayAll(displayedItems, false) },
                        onShuffle = { onPlayAll(displayedItems, true) },
                        onToggleSearch = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (searchActive) {
                                searchQuery = ""
                                searchActive = false
                            } else {
                                searchActive = true
                            }
                        },
                        onSearchQueryChange = { searchQuery = it },
                        onExitSearch = {
                            searchQuery = ""
                            searchActive = false
                        },
                        onSelectGrid = { nextGrid ->
                            if (isGrid != nextGrid) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isGrid = nextGrid
                            }
                        },
                    )
                }

                // ── 3. Initial Skeleton Loader ──
                if (state.loading && state.items.isEmpty()) {
                    item(
                        key = "catalog_skeleton",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "skeleton",
                    ) {
                        ArtistCatalogSkeleton(
                            isGrid = isGrid,
                            kind = catalogKind,
                            palette = palette,
                        )
                    }
                } else if (searchActive && searchQuery.isNotBlank() && displayedItems.isEmpty()) {
                    // ── 4. Search Empty State ──
                    item(
                        key = "catalog_search_empty",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "search_empty",
                    ) {
                        ArtistCatalogSearchEmpty(
                            query = searchQuery.trim(),
                            palette = palette,
                            tintSurface = tintSurface,
                            onClear = { searchQuery = "" },
                        )
                    }
                } else {
                    // ── 5. Catalog Items ──
                    itemsIndexed(
                        items = displayedItems,
                        key = { _, item -> item.type.name + ":" + item.id },
                        contentType = { _, item ->
                            val layout = if (isGrid) "grid" else "list"
                            "${layout}_${item.type.name}"
                        },
                    ) { index, item ->
                        ArtistCatalogEntry(
                            item = item,
                            index = index,
                            catalogKind = catalogKind,
                            isGrid = isGrid,
                            palette = palette,
                            onClick = { onItemClick(item, displayedItems) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                // ── 6. Pagination / Retry / Empty Footer ──
                item(
                    key = "catalog_status",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "status",
                ) {
                    ArtistCatalogFooterStatus(
                        state = state,
                        isSearching = searchActive && searchQuery.isNotBlank(),
                        palette = palette,
                        tintSurface = tintSurface,
                        onRetry = onLoadNext,
                    )
                }
            }
        }

        if (registerHeader) {
            RegisterDetailHeader(
                title = title,
                subtitle = artistName,
                scrollProgress = scrollProgress,
                onBack = onBack,
                options = headerOptions,
            )
        }
    }
}

@Composable
private fun ArtistCatalogHeroBackground(
    artwork: Any?,
    palette: ArtistImmersivePalette,
    backgroundColorProvider: () -> Color,
    scrollProgress: () -> Float,
    overscrollFraction: () -> Float,
    headerHeightPx: Int,
) {
    val density = LocalDensity.current
    val sharpRequest = rememberStableCoverRequest(model = artwork, targetSizePx = 1000)
    val blurRequest = rememberStableCoverRequest(model = artwork, targetSizePx = 256)
    val fallbackPainter = painterResource(R.drawable.carga)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { headerHeightPx.toDp() } + 36.dp)
            .clipToBounds()
            .graphicsLayer {
                val p = scrollProgress()
                val stretch = 1f + overscrollFraction() * 0.08f
                scaleX = stretch
                scaleY = stretch
                translationY = -p * 28.dp.toPx()
                alpha = (1f - p * 1.45f).coerceIn(0f, 1f)
            },
    ) {
        // 1. Sharp upper layer
        AsyncImage(
            model = sharpRequest,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdge(CatalogSharpHeroFadeMask),
        )

        // 2. Live 32.dp blurred lower melt layer (256px source for GPU speed)
        AsyncImage(
            model = blurRequest,
            placeholder = null,
            error = null,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = 32.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                .fadingEdge(CatalogBlurredHeroFadeMask),
        )

        // 3. Subtle ambient radial aura + top scrim + seamless multi-stop melt into immersiveBg
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val h = size.height
                    val w = size.width
                    val topScrimHeight = 96.dp.toPx().coerceAtMost(h * 0.42f)
                    val topScrim = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = if (palette.isDark) 0.36f else 0.18f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = topScrimHeight,
                    )
                    val auraBrush = if (palette.hasColor) {
                        val auraTint = if (palette.isDark) palette.saturatedTint else palette.rawColor
                        Brush.radialGradient(
                            colors = listOf(
                                auraTint.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.5f, h * 0.38f),
                            radius = maxOf(w, h) * 0.78f,
                        )
                    } else null

                    var cachedBg = Color.Unspecified
                    var cachedMelt: Brush? = null

                    onDrawBehind {
                        val bg = backgroundColorProvider()
                        val bottomMelt = if (cachedMelt != null && cachedBg == bg) {
                            cachedMelt!!
                        } else {
                            cachedBg = bg
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.34f to Color.Transparent,
                                0.56f to bg.copy(alpha = 0.36f),
                                0.76f to bg.copy(alpha = 0.78f),
                                0.91f to bg.copy(alpha = 0.96f),
                                1.00f to bg,
                                startY = 0f,
                                endY = h,
                            ).also { cachedMelt = it }
                        }

                        if (auraBrush != null) {
                            drawRect(brush = auraBrush, size = Size(w, h))
                        }
                        drawRect(brush = topScrim, size = Size(w, topScrimHeight))
                        drawRect(brush = bottomMelt, size = Size(w, h))
                    }
                },
        )
    }
}

@Composable
private fun ArtistCatalogHeroForeground(
    artistName: String,
    title: String,
    avatarArtwork: Any?,
    totalCount: Int,
    filteredCount: Int,
    isFiltering: Boolean,
    isLoadingMore: Boolean,
    heroHeight: Dp,
    palette: ArtistImmersivePalette,
    scrollProgress: () -> Float,
    onHeightMeasured: (Int) -> Unit,
) {
    val context = LocalContext.current
    val avatarRequest = remember(context, avatarArtwork) {
        ImageRequest.Builder(context)
            .data(avatarArtwork)
            .size(96)
            .crossfade(true)
            .build()
    }
    val fallbackPainter = painterResource(R.drawable.carga)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .onSizeChanged { onHeightMeasured(it.height) },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .padding(bottom = 14.dp)
                .graphicsLayer {
                    alpha = (1f - scrollProgress() * 2.2f).coerceIn(0f, 1f)
                },
        ) {
            // Artist context eyebrow with mini circular portrait
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AsyncImage(
                    model = avatarRequest,
                    placeholder = fallbackPainter,
                    error = fallbackPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .border(1.dp, palette.actionColor.copy(alpha = 0.45f), CircleShape),
                )
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.titleColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    letterSpacing = (-0.6).sp,
                ),
                fontWeight = FontWeight.ExtraBold,
                color = palette.titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val countText = if (isFiltering) {
                    "$filteredCount / $totalCount"
                } else {
                    stringResource(R.string.media_catalog_count, totalCount)
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = palette.titleColor.copy(alpha = 0.68f),
                    maxLines = 1,
                )
                if (isLoadingMore) {
                    CircularProgressIndicator(
                        color = palette.actionColor,
                        trackColor = palette.actionColor.copy(alpha = 0.2f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistCatalogControlStrip(
    hasPlayableItems: Boolean,
    canSearch: Boolean,
    isGrid: Boolean,
    searchActive: Boolean,
    searchQuery: String,
    palette: ArtistImmersivePalette,
    primaryFill: Color,
    onPrimaryFill: Color,
    tintSurface: Color,
    activeTintSurface: Color,
    subtleBorder: Color,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onExitSearch: () -> Unit,
    onSelectGrid: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (hasPlayableItems) {
                // Play primary pill
                Row(
                    modifier = Modifier
                        .height(44.dp)
                        .mochiPressDeform(scale = 0.96f)
                        .clip(CircleShape)
                        .background(primaryFill)
                        .clickable(onClick = onPlay)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = onPrimaryFill,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.library_btn_play),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = onPrimaryFill,
                    )
                }

                // Shuffle circle button
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .mochiPressDeform(scale = 0.92f)
                        .clip(CircleShape)
                        .background(tintSurface)
                        .border(0.75.dp, subtleBorder, CircleShape)
                        .clickable(onClick = onShuffle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.library_btn_shuffle),
                        tint = palette.actionColor,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(Modifier.weight(1f))

                if (canSearch) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .mochiPressDeform(scale = 0.92f)
                            .clip(CircleShape)
                            .background(if (searchActive) activeTintSurface else tintSurface)
                            .border(0.75.dp, subtleBorder, CircleShape)
                            .clickable(onClick = onToggleSearch),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(
                                if (searchActive) R.string.menu_search_close else R.string.menu_search_in_list
                            ),
                            tint = palette.actionColor,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            } else {
                if (canSearch) {
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .mochiPressDeform(scale = 0.96f)
                            .clip(CircleShape)
                            .background(if (searchActive) activeTintSurface else tintSurface)
                            .border(0.75.dp, subtleBorder, CircleShape)
                            .clickable(onClick = onToggleSearch)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.actionColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(if (searchActive) R.string.menu_search_close else R.string.search_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.actionColor,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))
            }

            CatalogViewModeToggle(
                isGrid = isGrid,
                palette = palette,
                tintSurface = tintSurface,
                subtleBorder = subtleBorder,
                primaryFill = primaryFill,
                onPrimaryFill = onPrimaryFill,
                onSelectGrid = onSelectGrid,
            )
        }

        AnimatedVisibility(
            visible = searchActive,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            ) + fadeIn(tween(180)),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium),
            ) + fadeOut(tween(140)),
        ) {
            CatalogInlineSearchBar(
                query = searchQuery,
                palette = palette,
                tintSurface = tintSurface,
                subtleBorder = subtleBorder,
                onQueryChange = onSearchQueryChange,
                onExit = onExitSearch,
            )
        }
    }
}

@Composable
private fun CatalogViewModeToggle(
    isGrid: Boolean,
    palette: ArtistImmersivePalette,
    tintSurface: Color,
    subtleBorder: Color,
    primaryFill: Color,
    onPrimaryFill: Color,
    onSelectGrid: (Boolean) -> Unit,
) {
    val thumbProgress by animateFloatAsState(
        targetValue = if (isGrid) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "catalogViewThumb",
    )
    val gridIconColor by animateColorAsState(
        targetValue = if (isGrid) onPrimaryFill else palette.actionColor.copy(alpha = 0.72f),
        animationSpec = tween(180),
        label = "gridIconTint",
    )
    val listIconColor by animateColorAsState(
        targetValue = if (!isGrid) onPrimaryFill else palette.actionColor.copy(alpha = 0.72f),
        animationSpec = tween(180),
        label = "listIconTint",
    )

    val slotWidth = 38.dp
    val slotHeight = 32.dp
    val padding = 4.dp

    Box(
        modifier = Modifier
            .height(slotHeight + padding * 2)
            .clip(CircleShape)
            .background(tintSurface)
            .border(0.75.dp, subtleBorder, CircleShape)
            .padding(padding),
    ) {
        // Sliding spring capsule indicator
        Box(
            modifier = Modifier
                .size(width = slotWidth, height = slotHeight)
                .graphicsLayer {
                    translationX = thumbProgress * slotWidth.toPx()
                }
                .clip(CircleShape)
                .background(primaryFill),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = slotWidth, height = slotHeight)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectGrid(true) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = stringResource(R.string.media_grid_view),
                    tint = gridIconColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(width = slotWidth, height = slotHeight)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectGrid(false) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ViewList,
                    contentDescription = stringResource(R.string.media_list_view),
                    tint = listIconColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CatalogInlineSearchBar(
    query: String,
    palette: ArtistImmersivePalette,
    tintSurface: Color,
    subtleBorder: Color,
    onQueryChange: (String) -> Unit,
    onExit: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CircleShape)
            .background(tintSurface)
            .border(1.dp, subtleBorder, CircleShape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = palette.actionColor,
            modifier = Modifier.size(19.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.detail_search_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(palette.actionColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
        IconButton(
            onClick = {
                if (query.isNotEmpty()) {
                    onQueryChange("")
                } else {
                    keyboardController?.hide()
                    onExit()
                }
            },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.filter_clear_desc),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ArtistCatalogEntry(
    item: CloudHomeItem,
    index: Int,
    catalogKind: ArtistCatalogKind,
    isGrid: Boolean,
    palette: ArtistImmersivePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isArtist = item.type == ResultType.ARTIST || catalogKind == ArtistCatalogKind.ARTISTS
    val isVideo = item.type == ResultType.VIDEO && catalogKind == ArtistCatalogKind.VIDEOS
    val isSong = item.type == ResultType.SONG || (item.type == ResultType.VIDEO && !isVideo)
    val supportsMorph = item.type == ResultType.ALBUM || item.type == ResultType.ARTIST || item.type == ResultType.PLAYLIST

    val resolvedArtUrl = remember(item.thumbnailUrl) { item.thumbnailUrl.toHighResArtworkUrl() }
    val morphPrefix = when (item.type) {
        ResultType.ARTIST -> "artist"
        ResultType.PLAYLIST -> "playlist"
        else -> "album"
    }
    val containerKey = if (supportsMorph) {
        rememberScopedContainerKey(
            explicitKey = null,
            defaultEntityKey = "$morphPrefix-${item.id}-${item.title.hashCode()}",
        )
    } else null

    val onOpen: () -> Unit = {
        if (containerKey != null) markContainerTransformTap(containerKey, resolvedArtUrl)
        onClick()
    }

    if (isGrid) {
        when {
            isArtist -> CatalogArtistGridCard(
                item = item,
                artUrl = resolvedArtUrl,
                containerKey = containerKey,
                onClick = onOpen,
                modifier = modifier,
            )
            isVideo -> CatalogVideoGridCard(
                item = item,
                artUrl = resolvedArtUrl,
                onClick = onOpen,
                modifier = modifier,
            )
            else -> CatalogSquareGridCard(
                item = item,
                artUrl = resolvedArtUrl,
                containerKey = containerKey,
                showPlayPill = isSong,
                palette = palette,
                onClick = onOpen,
                modifier = modifier,
            )
        }
    } else {
        when {
            isArtist -> CatalogArtistListRow(
                item = item,
                artUrl = resolvedArtUrl,
                containerKey = containerKey,
                onClick = onOpen,
                modifier = modifier,
            )
            isVideo -> CatalogVideoListRow(
                item = item,
                artUrl = resolvedArtUrl,
                onClick = onOpen,
                modifier = modifier,
            )
            isSong -> CatalogSongListRow(
                item = item,
                trackNumber = index + 1,
                artUrl = resolvedArtUrl,
                palette = palette,
                onClick = onOpen,
                modifier = modifier,
            )
            else -> CatalogCollectionListRow(
                item = item,
                artUrl = resolvedArtUrl,
                containerKey = containerKey,
                onClick = onOpen,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun CatalogSquareGridCard(
    item: CloudHomeItem,
    artUrl: String,
    containerKey: String?,
    showPlayPill: Boolean,
    palette: ArtistImmersivePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val request = rememberStableCoverRequest(
        model = artUrl.ifBlank { R.drawable.carga },
        containerKey = containerKey,
        targetSizePx = 420,
    )
    val hasCache = hasCachedCover(artUrl, containerKey)
    val fallbackPainter = painterResource(R.drawable.carga)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.97f)
            .clip(CatalogGridCardShape)
            .mediaItemClickable(item, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(
                    if (containerKey != null) {
                        Modifier.containerTransformSource(
                            key = containerKey,
                            cornerRadius = 22.dp,
                            coverModel = artUrl,
                        )
                    } else Modifier
                )
                .clip(CatalogGridCardShape),
        ) {
            AsyncImage(
                model = request,
                placeholder = if (hasCache) null else fallbackPainter,
                error = fallbackPainter,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onSuccess = {
                    if (containerKey != null) recordContainerCacheKey(containerKey, it.result.memoryCacheKey)
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (showPlayPill) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        CatalogTitleAndSubtitle(
            title = item.title,
            subtitle = item.subtitle,
            isExplicit = item.isExplicit,
            titleMaxLines = 2,
            palette = palette,
        )
    }
}

@Composable
private fun CatalogArtistGridCard(
    item: CloudHomeItem,
    artUrl: String,
    containerKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val request = rememberStableCoverRequest(
        model = artUrl.ifBlank { R.drawable.carga },
        containerKey = containerKey,
        targetSizePx = 360,
    )
    val hasCache = hasCachedCover(artUrl, containerKey)
    val fallbackPainter = painterResource(R.drawable.carga)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.96f)
            .clip(RoundedCornerShape(18.dp))
            .mediaItemClickable(item, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = request,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            onSuccess = {
                if (containerKey != null) recordContainerCacheKey(containerKey, it.result.memoryCacheKey)
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(
                    if (containerKey != null) {
                        Modifier.containerTransformSource(
                            key = containerKey,
                            cornerRadius = CircleCornerRadius,
                            coverModel = artUrl,
                        )
                    } else Modifier
                )
                .clip(CircleShape),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CatalogVideoGridCard(
    item: CloudHomeItem,
    artUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(context, artUrl) {
        ImageRequest.Builder(context)
            .data(artUrl.ifBlank { R.drawable.carga })
            .size(640, 360)
            .crossfade(true)
            .allowHardware(true)
            .build()
    }
    val fallbackPainter = painterResource(R.drawable.carga)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.98f)
            .clip(CatalogVideoCardShape)
            .mediaItemClickable(item, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(CatalogVideoCardShape),
        ) {
            AsyncImage(
                model = request,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.library_btn_play),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CatalogItemOverflowButton(item = item, onOpen = onClick)
        }
    }
}

@Composable
private fun CatalogSongListRow(
    item: CloudHomeItem,
    trackNumber: Int,
    artUrl: String,
    palette: ArtistImmersivePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val request = rememberStableCoverRequest(
        model = artUrl.ifBlank { R.drawable.carga },
        targetSizePx = 180,
    )
    val fallbackPainter = painterResource(R.drawable.carga)
    val numberColor = if (trackNumber <= 3 && palette.hasColor) {
        palette.actionColor
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val rowTrigger = remember(item) { SongMenuTrigger(MediaPreviewBacking.Surface(16.dp)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(rowTrigger.anchor.modifier)
            .clip(RoundedCornerShape(16.dp))
            .mediaItemClickable(item, anchor = rowTrigger.anchor, onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = trackNumber.toString(),
            style = MaterialTheme.typography.labelLarge.copy(
                fontFeatureSettings = "tnum",
                fontWeight = if (trackNumber <= 3) FontWeight.Bold else FontWeight.Medium,
            ),
            color = numberColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        Spacer(Modifier.width(8.dp))
        AsyncImage(
            model = request,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(54.dp)
                .clip(CatalogSongRowThumbShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            CatalogTitleAndSubtitle(
                title = item.title,
                subtitle = item.subtitle,
                isExplicit = item.isExplicit,
                titleMaxLines = 1,
                palette = palette,
            )
        }
        CompositionLocalProvider(LocalSongMenuTrigger provides rowTrigger) {
            CatalogItemOverflowButton(item = item, onOpen = onClick)
        }
    }
}

@Composable
private fun CatalogVideoListRow(
    item: CloudHomeItem,
    artUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(context, artUrl) {
        ImageRequest.Builder(context)
            .data(artUrl.ifBlank { R.drawable.carga })
            .size(320, 180)
            .crossfade(true)
            .allowHardware(true)
            .build()
    }
    val fallbackPainter = painterResource(R.drawable.carga)

    val rowTrigger = remember(item) { SongMenuTrigger(MediaPreviewBacking.Surface(16.dp)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(rowTrigger.anchor.modifier)
            .clip(RoundedCornerShape(16.dp))
            .mediaItemClickable(item, anchor = rowTrigger.anchor, onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .aspectRatio(16f / 9f)
                .clip(CatalogVideoRowThumbShape),
        ) {
            AsyncImage(
                model = request,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        CompositionLocalProvider(LocalSongMenuTrigger provides rowTrigger) {
            CatalogItemOverflowButton(item = item, onOpen = onClick)
        }
    }
}

@Composable
private fun CatalogArtistListRow(
    item: CloudHomeItem,
    artUrl: String,
    containerKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val request = rememberStableCoverRequest(
        model = artUrl.ifBlank { R.drawable.carga },
        containerKey = containerKey,
        targetSizePx = 200,
    )
    val hasCache = hasCachedCover(artUrl, containerKey)
    val fallbackPainter = painterResource(R.drawable.carga)

    val rowAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Surface(16.dp)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(rowAnchor.modifier)
            .clip(RoundedCornerShape(16.dp))
            .mediaItemClickable(item, anchor = rowAnchor, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = request,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            onSuccess = {
                if (containerKey != null) recordContainerCacheKey(containerKey, it.result.memoryCacheKey)
            },
            modifier = Modifier
                .size(58.dp)
                .then(
                    if (containerKey != null) {
                        Modifier.containerTransformSource(
                            key = containerKey,
                            cornerRadius = CircleCornerRadius,
                            coverModel = artUrl,
                        )
                    } else Modifier
                )
                .clip(CircleShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CatalogCollectionListRow(
    item: CloudHomeItem,
    artUrl: String,
    containerKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val request = rememberStableCoverRequest(
        model = artUrl.ifBlank { R.drawable.carga },
        containerKey = containerKey,
        targetSizePx = 220,
    )
    val hasCache = hasCachedCover(artUrl, containerKey)
    val fallbackPainter = painterResource(R.drawable.carga)

    val rowAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Surface(16.dp)) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(rowAnchor.modifier)
            .clip(RoundedCornerShape(16.dp))
            .mediaItemClickable(item, anchor = rowAnchor, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = request,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            onSuccess = {
                if (containerKey != null) recordContainerCacheKey(containerKey, it.result.memoryCacheKey)
            },
            modifier = Modifier
                .size(62.dp)
                .then(
                    if (containerKey != null) {
                        Modifier.containerTransformSource(
                            key = containerKey,
                            cornerRadius = 16.dp,
                            coverModel = artUrl,
                        )
                    } else Modifier
                )
                .clip(CatalogAlbumRowThumbShape),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CatalogTitleAndSubtitle(
    title: String,
    subtitle: String,
    isExplicit: Boolean,
    titleMaxLines: Int,
    palette: ArtistImmersivePalette,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = titleMaxLines,
        overflow = TextOverflow.Ellipsis,
    )
    if (subtitle.isNotBlank() || isExplicit) {
        Spacer(Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isExplicit) {
                Box(
                    modifier = Modifier
                        .clip(ExplicitBadgeShape)
                        .background(palette.actionColor.copy(alpha = if (palette.isDark) 0.22f else 0.14f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "E",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = palette.actionColor,
                    )
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CatalogItemOverflowButton(
    item: CloudHomeItem,
    onOpen: () -> Unit,
) {
    val actions = LocalMediaActions.current ?: return
    val prepare = LocalMediaActionPreparation.current
    val parentTrigger = LocalSongMenuTrigger.current
    val fallbackAnchor = remember { MediaMenuAnchor() }
    IconButton(
        onClick = {
            val targetAnchor = parentTrigger?.anchor ?: fallbackAnchor
            targetAnchor.captureAndLaunch { origin ->
                prepare { actions(MediaActionRequest(item, origin, onOpen)) }
            }
        },
        modifier = fallbackAnchor.modifier.size(48.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = stringResource(R.string.cd_more_options),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun ArtistCatalogSkeleton(
    isGrid: Boolean,
    kind: ArtistCatalogKind,
    palette: ArtistImmersivePalette,
) {
    val transition = rememberInfiniteTransition(label = "catalogSkeletonPulse")
    val pulse by transition.animateFloat(
        initialValue = if (palette.isDark) 0.07f else 0.05f,
        targetValue = if (palette.isDark) 0.16f else 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    val base = if (palette.hasColor) palette.actionColor else palette.titleColor
    val shimmerColor = base.copy(alpha = pulse)

    if (isGrid && kind != ArtistCatalogKind.VIDEOS) {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(2) {
                        Column(modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(if (kind == ArtistCatalogKind.ARTISTS) CircleShape else CatalogGridCardShape)
                                    .background(shimmerColor),
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.76f)
                                    .height(13.dp)
                                    .clip(CircleShape)
                                    .background(shimmerColor),
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.48f)
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(shimmerColor),
                            )
                        }
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(6) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(if (kind == ArtistCatalogKind.ARTISTS) CircleShape else CatalogSongRowThumbShape)
                            .background(shimmerColor),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(13.dp)
                                .clip(CircleShape)
                                .background(shimmerColor),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.42f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(shimmerColor),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistCatalogSearchEmpty(
    query: String,
    palette: ArtistImmersivePalette,
    tintSurface: Color,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 44.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(tintSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = palette.actionColor,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = stringResource(R.string.search_no_results_title, query),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.search_no_results_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .mochiPressDeform(scale = 0.96f)
                .clip(CircleShape)
                .background(tintSurface)
                .clickable(onClick = onClear)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = palette.actionColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.filter_clear_desc),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.actionColor,
            )
        }
    }
}

@Composable
private fun ArtistCatalogFooterStatus(
    state: ArtistCatalogState,
    isSearching: Boolean,
    palette: ArtistImmersivePalette,
    tintSurface: Color,
    onRetry: () -> Unit,
) {
    if (isSearching) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            state.loading && state.items.isNotEmpty() -> {
                CircularProgressIndicator(
                    color = palette.actionColor,
                    trackColor = palette.actionColor.copy(alpha = 0.18f),
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(26.dp),
                )
            }
            state.failed -> {
                Text(
                    text = stringResource(R.string.media_catalog_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(
                    modifier = Modifier
                        .mochiPressDeform(scale = 0.96f)
                        .clip(CircleShape)
                        .background(tintSurface)
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = palette.actionColor,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = stringResource(R.string.media_retry),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.actionColor,
                    )
                }
            }
            !state.loading && state.items.isEmpty() -> {
                Text(
                    text = stringResource(R.string.account_profile_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
