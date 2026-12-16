package com.soundly.feature.home

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.player.NowPlayingKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.repository.HomeRecentsLayout
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.ui.componentes.BitChordIcons
import com.soundly.ui.componentes.CloudPaletteColorCache
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.MediaTypeBadge
import com.soundly.ui.componentes.ShowcasePlayCircleButton
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.extractVibrantColorCached
import com.soundly.ui.componentes.opensDetailScreen
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import com.soundly.ui.componentes.soundlyAnimateItem
import kotlinx.collections.immutable.ImmutableList
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

private val TrackCoverShape = RoundedCornerShape(7.dp)
private val HeroCardShape = RoundedCornerShape(18.dp)
private val BentoSpotlightShape = RoundedCornerShape(26.dp)
private val BentoSpotlightCoverShape = RoundedCornerShape(16.dp)
private val BentoMiniCardShape = RoundedCornerShape(22.dp)
private val BentoMiniCoverShape = RoundedCornerShape(14.dp)
private val CarouselSquareShape = RoundedCornerShape(20.dp)
private val HeroCardScrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
private val PlayingBarsPlateColor = Color.Black.copy(alpha = 0.52f)

private enum class RecentsDisplayMode {
    BENTO_SHOWCASE,
    LIST_4_ROWS,
    COMPACT_2_ROWS,
    CAROUSEL_SQUARE,
    GRID_HERO
}

/**
 * Sección "Recientes":
 * - En modo Local predeterminado conserva la lista de BitChord (LIST/GRID) con su conmutador.
 * - En Cloud predeterminado utiliza tarjetas Bento Showcase (Spotlight + pares horizontales) para
 *   diferenciarse visualmente de la lista de canciones superior y armonizar con las tarjetas Cloud.
 * - Desde Ajustes el usuario puede fijar cualquiera de los estilos disponibles para ambos modos.
 */
@Composable
fun HomeRecentsSection(
    items: ImmutableList<HomeRecentItem>,
    title: String,
    subtitle: String?,
    layoutFlow: StateFlow<HomeRecentsLayout>,
    onSetLayout: (HomeRecentsLayout) -> Unit,
    nowPlayingKeyFlow: StateFlow<NowPlayingKey>,
    onClick: (HomeRecentItem) -> Unit,
    onLongClick: (HomeRecentItem, Rect?) -> Unit,
    modifier: Modifier = Modifier,
    sectionStyle: HomeSectionStyle = HomeSectionStyle.DEFAULT,
    isCloudShowcase: Boolean = false
) {
    if (items.isEmpty()) return

    val layout by layoutFlow.collectAsStateWithLifecycle()
    val nowPlayingState = nowPlayingKeyFlow.collectAsStateWithLifecycle()
    val onToggleLayout = remember(layoutFlow, onSetLayout) {
        {
            onSetLayout(
                if (layoutFlow.value == HomeRecentsLayout.LIST) HomeRecentsLayout.GRID
                else HomeRecentsLayout.LIST
            )
        }
    }

    val resolvedMode = when (sectionStyle) {
        HomeSectionStyle.CARDS -> RecentsDisplayMode.BENTO_SHOWCASE
        HomeSectionStyle.LIST -> RecentsDisplayMode.LIST_4_ROWS
        HomeSectionStyle.COMPACT -> RecentsDisplayMode.COMPACT_2_ROWS
        HomeSectionStyle.CAROUSEL -> RecentsDisplayMode.CAROUSEL_SQUARE
        HomeSectionStyle.GRID -> RecentsDisplayMode.GRID_HERO
        HomeSectionStyle.DEFAULT -> when {
            isCloudShowcase && layout == HomeRecentsLayout.LIST -> RecentsDisplayMode.BENTO_SHOWCASE
            layout == HomeRecentsLayout.GRID -> RecentsDisplayMode.GRID_HERO
            else -> RecentsDisplayMode.LIST_4_ROWS
        }
    }

    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val availableWidth = remember(windowInfo.containerSize.width, density) {
        with(density) { windowInfo.containerSize.width.toDp() }
    }
    val placeholderPainter = rememberCargaPainter()

    Column(modifier = modifier.padding(vertical = 12.dp)) {
        RecentsHeader(
            title = title,
            subtitle = subtitle,
            layout = layout,
            showLayoutToggle = sectionStyle == HomeSectionStyle.DEFAULT,
            onToggleLayout = onToggleLayout
        )

        Crossfade(
            targetState = resolvedMode,
            animationSpec = tween(durationMillis = 280),
            label = "recents_layout_fade"
        ) { mode ->
            when (mode) {
                RecentsDisplayMode.BENTO_SHOWCASE -> {
                    val bentoLayoutState = rememberLazyListState()
                    RecentsShowcaseBentoRow(
                        items = items,
                        listState = bentoLayoutState,
                        nowPlayingState = nowPlayingState,
                        placeholderPainter = placeholderPainter,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                }
                RecentsDisplayMode.CAROUSEL_SQUARE -> {
                    val carouselLayoutState = rememberLazyListState()
                    RecentsSquareCarouselRow(
                        items = items,
                        listState = carouselLayoutState,
                        nowPlayingState = nowPlayingState,
                        placeholderPainter = placeholderPainter,
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                }
                RecentsDisplayMode.COMPACT_2_ROWS, RecentsDisplayMode.LIST_4_ROWS -> {
                    val perColumn = if (mode == RecentsDisplayMode.COMPACT_2_ROWS) 2 else RECENT_TRACKS_PER_COLUMN
                    val state = rememberLazyListState()
                    val columnWidth = recentsTrackColumnWidth(availableWidth)
                    val chunkedItems = remember(items, perColumn) { items.chunked(perColumn) }
                    LazyRow(
                        state = state,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        flingBehavior = rememberSnapFlingBehavior(lazyListState = state)
                    ) {
                        itemsIndexed(
                            items = chunkedItems,
                            key = { colIdx, _ -> "recents_col_${perColumn}_$colIdx" },
                            contentType = { _, _ -> "recents_column" }
                        ) { _, column ->
                            Column(modifier = Modifier.width(columnWidth)) {
                                column.forEach { item ->
                                    key(item.id) {
                                        val cloudItem = item.cloudItem
                                        val rowKey = if (item.song == null && cloudItem != null && cloudItem.opensDetailScreen()) {
                                            "home_recents_row_${cloudItem.id}"
                                        } else {
                                            null
                                        }
                                        RecentsTrackRow(
                                            item = item,
                                            onClick = remember(item, onClick) { { onClick(item) } },
                                            onLongClick = remember(item, onLongClick) { { origin: Rect? -> onLongClick(item, origin) } },
                                            nowPlayingState = nowPlayingState,
                                            placeholderPainter = placeholderPainter,
                                            transitionKey = rowKey
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                RecentsDisplayMode.GRID_HERO -> {
                    val heroLayoutState = rememberLazyListState()
                    val cardWidth = recentsHeroCardWidth(availableWidth)
                    LazyRow(
                        state = heroLayoutState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        flingBehavior = rememberSnapFlingBehavior(lazyListState = heroLayoutState)
                    ) {
                        itemsIndexed(
                            items = items,
                            key = { _, item -> "recents_card_${item.id}" },
                            contentType = { _, _ -> "recents_card" }
                        ) { _, item ->
                            val cloudItem = item.cloudItem
                            val heroKey = if (item.song == null && cloudItem != null && cloudItem.opensDetailScreen()) {
                                "home_recents_hero_${cloudItem.id}"
                            } else {
                                null
                            }
                            Box(modifier = soundlyAnimateItem()) {
                                RecentsHeroCard(
                                    item = item,
                                    onClick = remember(item, onClick) { { onClick(item) } },
                                    onLongClick = remember(item, onLongClick) { { origin: Rect? -> onLongClick(item, origin) } },
                                    nowPlayingState = nowPlayingState,
                                    width = cardWidth,
                                    placeholderPainter = placeholderPainter,
                                    transitionKey = heroKey
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Cuántas canciones apila cada columna del modo lista, igual que en BitChord. */
private const val RECENT_TRACKS_PER_COLUMN = 4

/**
 * ¿Esta entrada es la canción que se está reproduciendo ahora mismo? Para las
 * canciones de la nube el reproductor usa el mismo hash de videoId que asigna
 * `HomeViewModel.playCloudSong`, así que la comparación vale para ambos orígenes.
 */
private fun HomeRecentItem.matchesSong(currentSongId: Long?): Boolean {
    if (currentSongId == null) return false
    val id = song?.id ?: cloudItem?.let { it.id.hashCode().toLong() }
    return id == currentSongId
}

@Composable
private fun RecentsHeader(
    title: String,
    subtitle: String?,
    layout: HomeRecentsLayout,
    showLayoutToggle: Boolean,
    onToggleLayout: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showLayoutToggle) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleLayout),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (layout == HomeRecentsLayout.LIST) {
                        BitChordIcons.GridView
                    } else {
                        BitChordIcons.ListView
                    },
                    contentDescription = stringResource(
                        if (layout == HomeRecentsLayout.LIST) R.string.layout_grid else R.string.layout_list
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
    Spacer(Modifier.height(if (subtitle.isNullOrBlank()) 12.dp else 8.dp))
}

@Composable
private fun RecentsShowcaseBentoRow(
    items: ImmutableList<HomeRecentItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    nowPlayingState: State<NowPlayingKey>,
    placeholderPainter: Painter,
    onClick: (HomeRecentItem) -> Unit,
    onLongClick: (HomeRecentItem, Rect?) -> Unit
) {
    val lead = items.firstOrNull() ?: return
    val pairedColumns = remember(items) { items.drop(1).chunked(2) }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    ) {
        item(key = "recents_bento_lead_${lead.id}", contentType = "recents_bento_lead") {
            RecentsSpotlightCard(
                item = lead,
                nowPlayingState = nowPlayingState,
                placeholderPainter = placeholderPainter,
                onClick = remember(lead, onClick) { { onClick(lead) } },
                onLongClick = remember(lead, onLongClick) { { origin -> onLongClick(lead, origin) } }
            )
        }

        itemsIndexed(
            items = pairedColumns,
            key = { idx, pair -> "recents_bento_col_${idx}_${pair.first().id}" },
            contentType = { _, _ -> "recents_bento_pair" }
        ) { _, pair ->
            Column(
                modifier = Modifier.width(220.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { item ->
                    key(item.id) {
                        RecentsBentoMiniCard(
                            item = item,
                            nowPlayingState = nowPlayingState,
                            placeholderPainter = placeholderPainter,
                            onClick = remember(item, onClick) { { onClick(item) } },
                            onLongClick = remember(item, onLongClick) { { origin -> onLongClick(item, origin) } }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsSpotlightCard(
    item: HomeRecentItem,
    nowPlayingState: State<NowPlayingKey>,
    placeholderPainter: Painter,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isCurrent by remember(item, nowPlayingState) {
        derivedStateOf { item.matchesSong(nowPlayingState.value.currentSongId) }
    }
    val isPlaying by remember(item, nowPlayingState) {
        derivedStateOf {
            val np = nowPlayingState.value
            np.isPlaying && item.matchesSong(np.currentSongId)
        }
    }
    val coverModel = item.artUri ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    val urlKey = remember(coverModel) { coverModel?.toString() }
    var accentColor by remember(urlKey) {
        mutableStateOf(urlKey?.let { CloudPaletteColorCache.get(it) } ?: Color.Transparent)
    }

    val cloudItem = item.cloudItem
    val transitionKey = if (item.song == null && cloudItem != null && cloudItem.opensDetailScreen()) {
        "home_recents_lead_${cloudItem.id}"
    } else null
    val coverRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 360
    )
    val hasCache = coverRequest.placeholderMemoryCacheKey != null
    var isImageLoading by remember(coverRequest) {
        mutableStateOf(!hasCache && coverModel != null)
    }

    val palette = rememberSoundlyShowcasePalette(
        accentColor = accentColor.takeIf { it != Color.Transparent },
        focusFraction = if (isCurrent) 1f else 0.85f
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            midStop = 0.30f,
            fadeStop = 0.54f
        )
    }
    val coverRim = remember(palette.coverRimStart) {
        createHalfFadeBorderBrush(
            startColor = palette.coverRimStart,
            midColor = palette.coverRimStart.copy(alpha = palette.coverRimStart.alpha * 0.25f),
            midStop = 0.38f,
            fadeStop = 0.56f
        )
    }
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(28.dp)) }
    val handleTap = remember(transitionKey, coverModel, onClick) {
        {
            if (transitionKey != null) markContainerTransformTap(transitionKey, coverModel)
            onClick()
        }
    }
    val handleLongTap = remember(anchor, onLongClick) {
        { anchor.captureAndLaunch(onLongClick) }
    }

    Column(
        modifier = Modifier
            .width(182.dp)
            .height(208.dp)
            .then(anchor.modifier)
            .clip(BentoSpotlightShape)
            .background(palette.cardBackground)
            .border(1.dp, borderBrush, BentoSpotlightShape)
            .drawWithCache {
                val center = Offset(size.width * 0.28f, size.height * 0.28f)
                val glowR = size.width * 0.9f
                val glowBrush = Brush.radialGradient(
                    colors = listOf(palette.accentGlow, Color.Transparent),
                    center = center,
                    radius = glowR
                )
                onDrawBehind {
                    drawCircle(
                        brush = glowBrush,
                        radius = glowR,
                        center = center
                    )
                }
            }
            .combinedClickable(
                onClick = handleTap,
                onLongClick = handleLongTap
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = 16.dp,
                        coverModel = coverModel
                    )
                    .clip(BentoSpotlightCoverShape)
                    .border(1.dp, coverRim, BentoSpotlightCoverShape)
                    .background(palette.coverPlaceholderBg)
            ) {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = if (hasCache) null else placeholderPainter,
                    error = placeholderPainter,
                    onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        if (transitionKey != null) {
                            recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                        } else if (coverModel != null) {
                            recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                        }
                        val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                        if (bmp != null) {
                            scope.launch {
                                extractVibrantColorCached(urlKey, bmp)?.let { color ->
                                    accentColor = color
                                }
                            }
                        }
                    }
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = BentoSpotlightCoverShape,
                    modifier = Modifier.fillMaxSize()
                )
                if (isCurrent && isPlaying) {
                    RecentsPlayingBars(Modifier.align(Alignment.Center))
                }
            }

            ShowcasePlayCircleButton(
                palette = palette,
                onClick = handleTap,
                size = 34.dp,
                haloProgress = if (isCurrent) 1f else 0.7f
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            MediaTypeBadge(
                label = if (isCurrent && isPlaying) "SONANDO" else "RECIENTE",
                icon = Icons.Rounded.History,
                palette = palette
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    lineHeight = 18.sp
                ),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else palette.titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = palette.subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsBentoMiniCard(
    item: HomeRecentItem,
    nowPlayingState: State<NowPlayingKey>,
    placeholderPainter: Painter,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isCurrent by remember(item, nowPlayingState) {
        derivedStateOf { item.matchesSong(nowPlayingState.value.currentSongId) }
    }
    val isPlaying by remember(item, nowPlayingState) {
        derivedStateOf {
            val np = nowPlayingState.value
            np.isPlaying && item.matchesSong(np.currentSongId)
        }
    }
    val coverModel = item.artUri ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    val urlKey = remember(coverModel) { coverModel?.toString() }
    var accentColor by remember(urlKey) {
        mutableStateOf(urlKey?.let { CloudPaletteColorCache.get(it) } ?: Color.Transparent)
    }

    val cloudItem = item.cloudItem
    val transitionKey = if (item.song == null && cloudItem != null && cloudItem.opensDetailScreen()) {
        "home_recents_bento_${cloudItem.id}"
    } else null
    val coverRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 220
    )
    val hasCache = coverRequest.placeholderMemoryCacheKey != null
    var isImageLoading by remember(coverRequest) {
        mutableStateOf(!hasCache && coverModel != null)
    }

    val palette = rememberSoundlyShowcasePalette(
        accentColor = accentColor.takeIf { it != Color.Transparent },
        focusFraction = if (isCurrent) 0.90f else 0.38f
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            midStop = 0.28f,
            fadeStop = 0.52f
        )
    }
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(20.dp)) }
    val handleClick = remember(transitionKey, coverModel, onClick) {
        {
            if (transitionKey != null) markContainerTransformTap(transitionKey, coverModel)
            onClick()
        }
    }
    val handleLongClick = remember(anchor, onLongClick) {
        { anchor.captureAndLaunch(onLongClick) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(99.dp)
            .then(anchor.modifier)
            .clip(BentoMiniCardShape)
            .background(palette.cardBackground)
            .border(1.dp, borderBrush, BentoMiniCardShape)
            .combinedClickable(
                onClick = handleClick,
                onLongClick = handleLongClick
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = 14.dp,
                    coverModel = coverModel
                )
                .clip(BentoMiniCoverShape)
                .background(palette.coverPlaceholderBg)
        ) {
            AsyncImage(
                model = coverRequest,
                contentDescription = stringResource(R.string.cd_song_artwork),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                placeholder = if (hasCache) null else placeholderPainter,
                error = placeholderPainter,
                onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = { state ->
                    isImageLoading = false
                    if (transitionKey != null) {
                        recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                    } else if (coverModel != null) {
                        recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                    }
                    val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                    if (bmp != null) {
                        scope.launch {
                            extractVibrantColorCached(urlKey, bmp)?.let { color ->
                                accentColor = color
                            }
                        }
                    }
                }
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = BentoMiniCoverShape,
                modifier = Modifier.fillMaxSize()
            )
            if (isCurrent && isPlaying) {
                RecentsPlayingBars(Modifier.align(Alignment.Center))
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    lineHeight = 16.sp
                ),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else palette.titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = palette.subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable(onClick = handleLongClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = null,
                tint = palette.subtitleColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsSquareCarouselRow(
    items: ImmutableList<HomeRecentItem>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    nowPlayingState: State<NowPlayingKey>,
    placeholderPainter: Painter,
    onClick: (HomeRecentItem) -> Unit,
    onLongClick: (HomeRecentItem, Rect?) -> Unit
) {
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    ) {
        itemsIndexed(
            items = items,
            key = { _, item -> "recents_sq_${item.id}" },
            contentType = { _, _ -> "recents_sq_card" }
        ) { _, item ->
            val isCurrent by remember(item, nowPlayingState) {
                derivedStateOf { item.matchesSong(nowPlayingState.value.currentSongId) }
            }
            val isPlaying by remember(item, nowPlayingState) {
                derivedStateOf {
                    val np = nowPlayingState.value
                    np.isPlaying && item.matchesSong(np.currentSongId)
                }
            }
            val coverModel = item.artUri ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
            val cloudItem = item.cloudItem
            val transitionKey = if (item.song == null && cloudItem != null && cloudItem.opensDetailScreen()) {
                "home_recents_sq_${cloudItem.id}"
            } else null
            val request = rememberStableCoverRequest(
                model = coverModel ?: R.drawable.carga,
                containerKey = transitionKey,
                targetSizePx = 300
            )
            val hasCache = request.placeholderMemoryCacheKey != null
            var isImageLoading by remember(request) {
                mutableStateOf(!hasCache && coverModel != null)
            }
            val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Freeform) }
            Column(
                modifier = Modifier
                    .width(142.dp)
                    .then(anchor.modifier)
                    .combinedClickable(
                        onClick = {
                            if (transitionKey != null) markContainerTransformTap(transitionKey, coverModel)
                            onClick(item)
                        },
                        onLongClick = { anchor.captureAndLaunch { onLongClick(item, it) } }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(142.dp)
                        .containerTransformSource(
                            key = transitionKey,
                            cornerRadius = 20.dp,
                            coverModel = coverModel
                        )
                        .clip(CarouselSquareShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(R.string.cd_song_artwork),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        placeholder = if (hasCache) null else placeholderPainter,
                        error = placeholderPainter,
                        onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                        onError = { isImageLoading = false },
                        onSuccess = { state ->
                            isImageLoading = false
                            if (transitionKey != null) {
                                recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                            } else if (coverModel != null) {
                                recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                            }
                        }
                    )
                    ShimmerItemOverlay(
                        visible = isImageLoading,
                        shape = CarouselSquareShape,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isCurrent && isPlaying) {
                        RecentsPlayingBars(Modifier.align(Alignment.Center))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsTrackRow(
    item: HomeRecentItem,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit,
    nowPlayingState: State<NowPlayingKey>,
    placeholderPainter: Painter,
    transitionKey: String? = null
) {
    // Solo las 1-2 filas afectadas por cambio de pista/play-pause se recomponen.
    val isCurrent by remember(item, nowPlayingState) {
        derivedStateOf { item.matchesSong(nowPlayingState.value.currentSongId) }
    }
    val isPlaying by remember(item, nowPlayingState) {
        derivedStateOf {
            val np = nowPlayingState.value
            np.isPlaying && item.matchesSong(np.currentSongId)
        }
    }
    val coverModel = item.artUri ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    val trackCoverRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 150
    )
    val hasTrackCache = trackCoverRequest.placeholderMemoryCacheKey != null
    var isImageLoading by remember(trackCoverRequest) {
        mutableStateOf(!hasTrackCache && coverModel != null)
    }
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Surface(16.dp)) }
    val openMenu = remember(anchor, onLongClick) { { anchor.captureAndLaunch(onLongClick) } }
    val handleClick = remember(transitionKey, coverModel, onClick) {
        {
            if (transitionKey != null) {
                markContainerTransformTap(transitionKey, coverModel)
            }
            onClick()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(anchor.modifier)
            .combinedClickable(
                onClick = handleClick,
                onLongClick = openMenu
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(48.dp)) {
            AsyncImage(
                model = trackCoverRequest,
                contentDescription = stringResource(R.string.cd_song_artwork),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = 7.dp,
                        coverModel = coverModel
                    )
                    .clip(TrackCoverShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                placeholder = if (hasTrackCache) null else placeholderPainter,
                error = placeholderPainter,
                onLoading = { if (!hasTrackCache && coverModel != null) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = { state ->
                    isImageLoading = false
                    if (transitionKey != null) {
                        recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                    } else if (coverModel != null) {
                        recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                    }
                }
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = TrackCoverShape,
                modifier = Modifier.fillMaxSize()
            )
            if (isCurrent && isPlaying) {
                RecentsPlayingBars(Modifier.align(Alignment.Center))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // Tanto el contenido local como el de la nube abre el menú contextual global.
        if (item.song != null || item.cloudItem != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = openMenu),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.cd_more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentsHeroCard(
    item: HomeRecentItem,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit,
    nowPlayingState: State<NowPlayingKey>,
    width: Dp,
    placeholderPainter: Painter,
    transitionKey: String? = null
) {
    val isCurrent by remember(item, nowPlayingState) {
        derivedStateOf { item.matchesSong(nowPlayingState.value.currentSongId) }
    }
    val isPlaying by remember(item, nowPlayingState) {
        derivedStateOf {
            val np = nowPlayingState.value
            np.isPlaying && item.matchesSong(np.currentSongId)
        }
    }
    val coverModel = item.artUri ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    val heroCoverRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 500
    )
    val hasHeroCache = heroCoverRequest.placeholderMemoryCacheKey != null
    var isImageLoading by remember(heroCoverRequest) {
        mutableStateOf(!hasHeroCache && coverModel != null)
    }
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(RECENTS_HERO_CARD_RATIO)
            .then(anchor.modifier)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 18.dp,
                coverModel = coverModel
            )
            .clip(HeroCardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = {
                    if (transitionKey != null) {
                        markContainerTransformTap(transitionKey, coverModel)
                    }
                    onClick()
                },
                onLongClick = { anchor.captureAndLaunch(onLongClick) }
            )
    ) {
        AsyncImage(
            model = heroCoverRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            placeholder = if (hasHeroCache) null else placeholderPainter,
            error = placeholderPainter,
            onLoading = { if (!hasHeroCache && coverModel != null) isImageLoading = true },
            onError = { isImageLoading = false },
            onSuccess = { state ->
                isImageLoading = false
                if (transitionKey != null) {
                    recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                } else if (coverModel != null) {
                    recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                }
            }
        )
        ShimmerItemOverlay(
            visible = isImageLoading,
            shape = HeroCardShape,
            modifier = Modifier.fillMaxSize()
        )
        if (isCurrent && isPlaying) {
            RecentsPlayingBars(Modifier.align(Alignment.Center))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .background(HeroCardScrim)
                .padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = 14.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Proporción de la tarjeta grande de "Recientes": algo más alta que ancha. */
private const val RECENTS_HERO_CARD_RATIO = 0.92f

/** Ancho máximo de una tarjeta grande, para que una tablet no la convierta en póster. */
private val RECENTS_HERO_CARD_MAX_WIDTH = 320.dp

/** Ancho máximo de una columna de filas, para que no se estire en pantallas grandes. */
private val RECENTS_TRACK_COLUMN_MAX_WIDTH = 400.dp

/** Ancho de la columna de filas: casi todo el ancho, dejando asomar la siguiente. */
fun recentsTrackColumnWidth(available: Dp): Dp =
    minOf(available * 0.88f, RECENTS_TRACK_COLUMN_MAX_WIDTH)

/** Ancho de la tarjeta grande: un 70% del ancho, con techo en [RECENTS_HERO_CARD_MAX_WIDTH]. */
fun recentsHeroCardWidth(available: Dp): Dp =
    minOf(available * 0.70f, RECENTS_HERO_CARD_MAX_WIDTH)

/**
 * Tres barras latiendo sobre la carátula de la canción en curso. Réplica del
 * `SearchPlayingBars` de BitChord: la placa es un cuadrado fijo y solo se mueven
 * las barras, para que la caja no cambie de tamaño con la animación.
 */
@Composable
private fun RecentsPlayingBars(modifier: Modifier = Modifier) {
    val hostVisible = LocalDetailHeaderHostActive.current && !LocalBackStackCoordinator.current.isOverlayActive
    if (!hostVisible) {
        // Pausar completamente la animación cuando Home no está visible (beyondViewportPageCount=1 o player abierto)
        Spacer(
            modifier = modifier
                .size(24.dp)
                .drawBehind {
                    val plateR = 6.dp.toPx()
                    drawRoundRect(PlayingBarsPlateColor, cornerRadius = CornerRadius(plateR, plateR))
                }
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "recents_playing_bars")
    val bar0 = transition.animateFloat(
        initialValue = 0.38f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 520
                0.38f at 0
                1f at 260
                0.38f at 520
            },
            repeatMode = RepeatMode.Reverse
        ),
        label = "recents_bar_0"
    )
    val bar1 = transition.animateFloat(
        initialValue = 0.78f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.78f at 0
                1f at 310
                0.78f at 650
            },
            repeatMode = RepeatMode.Reverse
        ),
        label = "recents_bar_1"
    )
    val bar2 = transition.animateFloat(
        initialValue = 0.52f,
        targetValue = 0.76f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 780
                0.52f at 0
                1f at 360
                0.52f at 780
            },
            repeatMode = RepeatMode.Reverse
        ),
        label = "recents_bar_2"
    )
    Spacer(
        modifier = modifier
            .size(24.dp)
            .drawBehind {
                val plateR = 6.dp.toPx()
                drawRoundRect(PlayingBarsPlateColor, cornerRadius = CornerRadius(plateR, plateR))
                val barW = 3.dp.toPx()
                val gap = 2.dp.toPx()
                val maxH = 14.dp.toPx()
                val barR = 2.dp.toPx()
                val totalW = barW * 3f + gap * 2f
                val startX = (size.width - totalW) / 2f
                val bottomY = (size.height + maxH) / 2f
                val corner = CornerRadius(barR, barR)

                val h0 = maxH * bar0.value
                drawRoundRect(Color.White, Offset(startX, bottomY - h0), Size(barW, h0), corner)
                val h1 = maxH * bar1.value
                drawRoundRect(Color.White, Offset(startX + barW + gap, bottomY - h1), Size(barW, h1), corner)
                val h2 = maxH * bar2.value
                drawRoundRect(Color.White, Offset(startX + (barW + gap) * 2f, bottomY - h2), Size(barW, h2), corner)
            }
    )
}
