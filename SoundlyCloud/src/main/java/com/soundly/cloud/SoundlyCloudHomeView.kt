package com.soundly.cloud

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiWavyProgressBar

val LocalCloudItemActions = staticCompositionLocalOf<((CloudHomeItem, Rect?, () -> Unit) -> Unit)?> { null }

@Composable
fun CloudHomeItemView(
    item: CloudHomeItem,
    showTitle: Boolean = true,
    sectionPrefix: String = "default",
    onClick: () -> Unit
) {
    val isArtist = item.type == ResultType.ARTIST
    val opensDetail = isArtist || item.type == ResultType.ALBUM || item.type == ResultType.PLAYLIST
    val transitionKey = remember(opensDetail, sectionPrefix, item.id) {
        if (opensDetail && item.id.isNotBlank()) "sc_home_${sectionPrefix}_${item.id}" else null
    }
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }
    val coverCornerRadius = if (isArtist) CircleCornerRadius else 8.dp

    Column(
        modifier = Modifier
            .width(if (isArtist) 110.dp else 140.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (transitionKey != null) {
                        markContainerTransformTap(transitionKey, item.thumbnailUrl, loadedCacheKey)
                    }
                    onClick()
                }
            ),
        horizontalAlignment = if (isArtist) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(if (isArtist) 100.dp else 140.dp)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = coverCornerRadius,
                    coverModel = item.thumbnailUrl,
                )
                .clip(if (isArtist) CircleShape else RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val coverRequest = rememberStableCoverRequest(
                model = item.thumbnailUrl,
                containerKey = transitionKey,
                targetSizePx = if (isArtist) 200 else 300
            )
            AsyncImage(
                model = coverRequest,
                onSuccess = { state ->
                    val cacheKey = state.result.memoryCacheKey
                    loadedCacheKey = cacheKey
                    recordContainerCacheKey(transitionKey, cacheKey)
                },
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        if (showTitle) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            if (!isArtist && item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
fun CloudHomeSectionView(
    section: CloudHomeSection,
    onItemClick: (CloudHomeItem) -> Unit,
    sectionPrefix: String = section.pageName.ifBlank { section.title }
) {
    val isListenAgain = section.title.contains("volver a escuchar", ignoreCase = true) ||
        section.title.contains("listen again", ignoreCase = true) ||
        section.title.contains("vuelve a escuchar", ignoreCase = true) ||
        section.title.contains("escuchar de nuevo", ignoreCase = true) ||
        section.title.contains("escuchados recientemente", ignoreCase = true) ||
        section.title.contains("recientes", ignoreCase = true)

    val isTrending = section.title.contains("trending", ignoreCase = true) ||
        section.title.contains("tendencias", ignoreCase = true) ||
        section.title.contains("éxitos", ignoreCase = true) ||
        section.title.contains("lo más escuchado", ignoreCase = true) ||
        section.pageName == "TRENDING_SECTION"

    val isQuickPicks = section.title.contains("rápidas", ignoreCase = true) ||
        section.title.contains("picks", ignoreCase = true) ||
        section.title.contains("reproducir", ignoreCase = true)

    when {
        isListenAgain -> {
            val songs = section.items.filter { it.type == ResultType.SONG }
            val albums = section.items.filter { it.type == ResultType.ALBUM }
            val artists = section.items.filter { it.type == ResultType.ARTIST }
            val playlists = section.items.filter { it.type == ResultType.PLAYLIST }

            Column(modifier = Modifier.fillMaxWidth()) {
                if (songs.isNotEmpty()) {
                    SubCategorySectionView(
                        title = "Canciones",
                        items = songs,
                        sectionPrefix = "${sectionPrefix}_songs",
                        onItemClick = onItemClick
                    )
                }
                if (albums.isNotEmpty()) {
                    SubCategorySectionView(
                        title = "Álbumes",
                        items = albums,
                        sectionPrefix = "${sectionPrefix}_albums",
                        onItemClick = onItemClick
                    )
                }
                if (artists.isNotEmpty()) {
                    SubCategorySectionView(
                        title = "Artistas",
                        items = artists,
                        sectionPrefix = "${sectionPrefix}_artists",
                        onItemClick = onItemClick
                    )
                }
                if (playlists.isNotEmpty()) {
                    SubCategorySectionView(
                        title = "Playlists",
                        items = playlists,
                        sectionPrefix = "${sectionPrefix}_playlists",
                        onItemClick = onItemClick
                    )
                }
            }
        }
        isTrending -> {
            TrendingCardSection(
                title = section.title,
                items = section.items,
                sectionPrefix = "${sectionPrefix}_trending",
                onItemClick = onItemClick
            )
        }
        isQuickPicks && section.items.size >= 8 -> {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 23.dp, vertical = 8.dp)
                )
                val rows = 4
                val chunks = section.items.chunked(rows)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 23.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    itemsIndexed(chunks) { colIdx, columnItems ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            columnItems.forEachIndexed { rowIdx, item ->
                                QuickPickItem(
                                    item = item,
                                    sectionPrefix = "${sectionPrefix}_qp_${colIdx}_${rowIdx}",
                                    onClick = { onItemClick(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
        else -> {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 23.dp, vertical = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 23.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(section.items, key = { it.id }) { item ->
                        CloudHomeItemView(item = item, sectionPrefix = sectionPrefix) { onItemClick(item) }
                    }
                }
            }
        }
    }
}

@Composable
fun SubCategorySectionView(
    title: String,
    items: List<CloudHomeItem>,
    onItemClick: (CloudHomeItem) -> Unit,
    sectionPrefix: String = title
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 23.dp, vertical = 8.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 23.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(items, key = { it.id }) { item ->
                CloudHomeItemView(
                    item = item,
                    showTitle = true,
                    sectionPrefix = sectionPrefix,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
fun TrendingCardSection(
    title: String,
    items: List<CloudHomeItem>,
    onItemClick: (CloudHomeItem) -> Unit,
    sectionPrefix: String = "trending"
) {
    if (items.isEmpty()) return

    val pages = remember(items) { items.chunked(3) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 23.dp, vertical = 8.dp)
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 23.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth()
                ) { pageIndex ->
                    val pageItems = pages[pageIndex]
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pageItems.forEachIndexed { rowIdx, item ->
                            TrendingArtistStyleRowItem(
                                item = item,
                                sectionPrefix = "${sectionPrefix}_p${pageIndex}_${rowIdx}",
                                onClick = { onItemClick(item) }
                            )
                        }
                    }
                }

                if (pages.size > 1) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(pages.size) { index ->
                            val isSelected = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .size(
                                        width = if (isSelected) 18.dp else 6.dp,
                                        height = 6.dp
                                    )
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    )
                                    .clickable {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrendingArtistStyleRowItem(
    item: CloudHomeItem,
    sectionPrefix: String = "trending",
    onClick: () -> Unit
) {
    val opensDetail = item.type == ResultType.ARTIST || item.type == ResultType.ALBUM || item.type == ResultType.PLAYLIST
    val transitionKey = remember(opensDetail, sectionPrefix, item.id) {
        if (opensDetail && item.id.isNotBlank()) "sc_home_${sectionPrefix}_${item.id}" else null
    }
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                if (transitionKey != null) {
                    markContainerTransformTap(transitionKey, item.thumbnailUrl, loadedCacheKey)
                }
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = CircleCornerRadius,
                    coverModel = item.thumbnailUrl,
                )
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.thumbnailUrl)
                    .crossfade(300)
                    .allowHardware(true)
                    .build(),
                onSuccess = { state ->
                    val cacheKey = state.result.memoryCacheKey
                    loadedCacheKey = cacheKey
                    recordContainerCacheKey(transitionKey, cacheKey)
                },
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickPickItem(
    item: CloudHomeItem,
    sectionPrefix: String = "quickpicks",
    onClick: () -> Unit
) {
    val opensDetail = item.type == ResultType.ARTIST || item.type == ResultType.ALBUM || item.type == ResultType.PLAYLIST
    val transitionKey = remember(opensDetail, sectionPrefix, item.id) {
        if (opensDetail && item.id.isNotBlank()) "sc_home_${sectionPrefix}_${item.id}" else null
    }
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }

    val actions = LocalCloudItemActions.current
    val coordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    var showMenu by remember(item.id) { mutableStateOf(false) }
    val openMenu: () -> Unit = {
        if (actions != null) {
            val origin = coordinates.value?.takeIf { it.isAttached }?.let { layout ->
                val start = layout.localToScreen(Offset.Zero)
                val end = layout.localToScreen(Offset(layout.size.width.toFloat(), layout.size.height.toFloat()))
                val valid = start.x.isFinite() && start.y.isFinite() && end.x.isFinite() && end.y.isFinite()
                if (valid && end.x > start.x && end.y > start.y) Rect(start.x, start.y, end.x, end.y) else null
            }
            actions(item, origin, onClick)
        } else showMenu = true
    }
    Row(
        modifier = Modifier
            .width(280.dp)
            .onGloballyPositioned { coordinates.value = it }
            .combinedClickable(onLongClick = openMenu, onClick = {
                if (transitionKey != null) {
                    markContainerTransformTap(transitionKey, item.thumbnailUrl, loadedCacheKey)
                }
                onClick()
            }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = 8.dp,
                    coverModel = item.thumbnailUrl,
                )
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.thumbnailUrl)
                    .crossfade(300)
                    .allowHardware(true)
                    .build(),
                onSuccess = { state ->
                    val cacheKey = state.result.memoryCacheKey
                    loadedCacheKey = cacheKey
                    recordContainerCacheKey(transitionKey, cacheKey)
                },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = openMenu) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.cloud_more_options))
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.cloud_open_details)) }, onClick = {
                    showMenu = false
                    onClick()
                })
            }
        }
    }
}

@Composable
fun SoundlyCloudHomeScreen(
    sections: List<CloudHomeSection>,
    isLoading: Boolean,
    onItemClick: (CloudHomeItem) -> Unit,
    onRefresh: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (isLoading && sections.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MochiActivityIndicator(size = 30.dp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 10.dp, bottom = 32.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 23.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.explore),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        IconButton(onClick = onRefresh, enabled = !isLoading) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                }

                if (isLoading) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 23.dp, vertical = 4.dp)) {
                            MochiWavyProgressBar(
                                progress = null,
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                trackColor = Color.Transparent,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Buscando más recomendaciones...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                itemsIndexed(sections, key = { _, section -> section.title + section.pageName }) { sectionIndex, section ->
                    CloudHomeSectionView(
                        section = section,
                        onItemClick = onItemClick,
                        sectionPrefix = "sec${sectionIndex}_${section.title.hashCode()}"
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeSuggestions(onSuggestionClick: (String) -> Unit) {
    val suggestions = listOf("Pop Hits", "Lo-Fi Beats", "Rock Classics", "Jazz Vibes", "Electronic Dance", "Indie Pop")
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.explore),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { suggestion ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { onSuggestionClick(suggestion) }
                ) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
