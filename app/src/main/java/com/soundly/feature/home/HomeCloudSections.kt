package com.soundly.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.opensDetailScreen
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest

private val ExploreCardShape = RoundedCornerShape(24.dp)
private val SongCardShape = RoundedCornerShape(24.dp)
private val CloudShelfListRowShape = RoundedCornerShape(14.dp)
private val CloudShelfListThumbShape = RoundedCornerShape(10.dp)
private val SquareMediaCardShape = RoundedCornerShape(18.dp)

private data class HomeExploreEntry(
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val transitionKey: String,
    val onClick: () -> Unit,
)

/**
 * Cuadrícula 2x2 al final del Home con accesos directos a los detalles de exploración:
 * Nuevos lanzamientos, Rankings, Estados de ánimo y géneros y Podcast.
 */
@Composable
fun HomeExploreGrid(
    onNewReleasesClick: () -> Unit,
    onRankingsClick: () -> Unit,
    onMoodsGenresClick: () -> Unit,
    onPodcastsClick: () -> Unit
) {
    StyledExploreSection(
        style = HomeSectionStyle.DEFAULT,
        subtitle = null,
        onNewReleasesClick = onNewReleasesClick,
        onRankingsClick = onRankingsClick,
        onMoodsGenresClick = onMoodsGenresClick,
        onPodcastsClick = onPodcastsClick
    )
}

@Composable
private fun HomeExploreCard(
    modifier: Modifier = Modifier,
    label: String,
    subtitle: String = "",
    icon: ImageVector,
    accent: Color,
    transitionKey: String,
    onClick: () -> Unit
) {
    val palette = rememberSoundlyShowcasePalette(
        accentColor = accent,
        focusFraction = 0.72f,
        animateAccent = false,
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            midStop = 0.30f,
            fadeStop = 0.56f
        )
    }
    val borderStroke = remember(borderBrush) {
        BorderStroke(1.dp, borderBrush)
    }
    val iconTint = remember(accent, palette.isDark) {
        if (palette.isDark) lerp(accent, Color.White, 0.36f)
        else lerp(accent, Color.Black, 0.28f)
    }
    val iconBadgeBg = remember(accent, palette.isDark) {
        accent.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
    }
    val handleClick = remember(transitionKey, onClick) {
        {
            markContainerTransformTap(transitionKey)
            onClick()
        }
    }

    Surface(
        modifier = modifier
            .height(104.dp)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 22.dp
            ),
        shape = ExploreCardShape,
        color = palette.cardBackground,
        border = borderStroke,
        onClick = handleClick
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val center = Offset(size.width * 0.16f, size.height * 0.24f)
                    val radius = size.width * 0.85f
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(palette.accentGlow, Color.Transparent),
                        center = center,
                        radius = radius
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = glowBrush,
                            radius = radius,
                            center = center
                        )
                    }
                }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(iconBadgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = palette.subtitleColor.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    color = palette.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = palette.subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun StyledExploreSection(
    style: HomeSectionStyle,
    subtitle: String?,
    onNewReleasesClick: () -> Unit,
    onRankingsClick: () -> Unit,
    onMoodsGenresClick: () -> Unit,
    onPodcastsClick: () -> Unit,
) {
    val entries = remember(onNewReleasesClick, onRankingsClick, onMoodsGenresClick, onPodcastsClick) {
        listOf(
            HomeExploreEntry(
                label = "Nuevos lanzamientos",
                subtitle = "Álbumes y sencillos",
                icon = Icons.Rounded.NewReleases,
                accent = Color(0xFF1DB954),
                transitionKey = "home_explore_new_releases",
                onClick = onNewReleasesClick
            ),
            HomeExploreEntry(
                label = "Rankings",
                subtitle = "Lo más escuchado",
                icon = Icons.Rounded.TrendingUp,
                accent = Color(0xFFFF6D00),
                transitionKey = "home_explore_rankings",
                onClick = onRankingsClick
            ),
            HomeExploreEntry(
                label = "Estados de ánimo y géneros",
                subtitle = "Según tu momento",
                icon = Icons.Rounded.Mood,
                accent = Color(0xFF9C27B0),
                transitionKey = "home_explore_moods",
                onClick = onMoodsGenresClick
            ),
            HomeExploreEntry(
                label = "Podcast",
                subtitle = "Shows y episodios",
                icon = Icons.Rounded.Podcasts,
                accent = Color(0xFF2196F3),
                transitionKey = "home_explore_podcasts",
                onClick = onPodcastsClick
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 16.dp)
    ) {
        HomeSectionTitle(stringResource(HomeSectionType.EXPLORE.titleRes))
        if (!subtitle.isNullOrBlank()) {
            HomeSectionSubtitle(subtitle)
        } else {
            Spacer(Modifier.height(12.dp))
        }

        when (style) {
            HomeSectionStyle.COMPACT -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(entries, key = { it.transitionKey }, contentType = { "home_explore_card" }) { entry ->
                        HomeExploreCard(
                            modifier = Modifier.width(168.dp),
                            label = entry.label,
                            subtitle = entry.subtitle,
                            icon = entry.icon,
                            accent = entry.accent,
                            transitionKey = entry.transitionKey,
                            onClick = entry.onClick
                        )
                    }
                }
            }
            HomeSectionStyle.LIST -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    entries.forEach { entry ->
                        key(entry.transitionKey) {
                            val palette = rememberSoundlyShowcasePalette(
                                accentColor = entry.accent,
                                focusFraction = 0.65f,
                                animateAccent = false,
                            )
                            val borderStroke = remember(palette.cardBorderStart, palette.cardBorderMid) {
                                BorderStroke(
                                    1.dp,
                                    createHalfFadeBorderBrush(
                                        palette.cardBorderStart,
                                        palette.cardBorderMid
                                    )
                                )
                            }
                            val iconTint = remember(entry.accent, palette.isDark) {
                                if (palette.isDark) lerp(entry.accent, Color.White, 0.36f)
                                else lerp(entry.accent, Color.Black, 0.28f)
                            }
                            val onRowClick = remember(entry.transitionKey, entry.onClick) {
                                {
                                    markContainerTransformTap(entry.transitionKey)
                                    entry.onClick()
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .containerTransformSource(key = entry.transitionKey, cornerRadius = 18.dp),
                                shape = SquareMediaCardShape,
                                color = palette.cardBackground,
                                border = borderStroke,
                                onClick = onRowClick
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(entry.accent.copy(alpha = if (palette.isDark) 0.22f else 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = entry.icon,
                                            contentDescription = null,
                                            tint = iconTint,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = palette.titleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.subtitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = palette.subtitleColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val windowInfo = LocalWindowInfo.current
                val density = LocalDensity.current
                val cellWidth = remember(windowInfo.containerSize, density) {
                    val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
                    (screenWidth - 60.dp) / 2
                }
                val rows = remember(entries) { entries.chunked(2) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { entry ->
                                HomeExploreCard(
                                    modifier = Modifier.width(cellWidth),
                                    label = entry.label,
                                    subtitle = entry.subtitle,
                                    icon = entry.icon,
                                    accent = entry.accent,
                                    transitionKey = entry.transitionKey,
                                    onClick = entry.onClick
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StyledCloudShelfSection(
    section: CloudHomeSection,
    style: HomeSectionStyle,
    onItemClick: (CloudHomeItem) -> Unit,
) {
    if (section.items.isEmpty()) return
    val placeholderPainter = rememberCargaPainter()

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        HomeSectionTitle(section.title)
        Spacer(Modifier.height(12.dp))

        when (style) {
            HomeSectionStyle.LIST -> {
                val windowInfo = LocalWindowInfo.current
                val density = LocalDensity.current
                val columnWidth = remember(windowInfo.containerSize, density) {
                    val available = with(density) { windowInfo.containerSize.width.toDp() }
                    minOf(available * 0.86f, 380.dp)
                }
                val columns = remember(section.items) { section.items.chunked(3) }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(
                        items = columns,
                        key = { idx, col -> "${section.title}_list_${idx}_${col.first().id}" },
                        contentType = { _, _ -> "styled_cloud_list_col" }
                    ) { _, column ->
                        Column(
                            modifier = Modifier.width(columnWidth),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            column.forEach { item ->
                                key(item.id) {
                                    val coverModel = item.thumbnailUrl.ifEmpty { R.drawable.carga }
                                    val transitionKey = if (item.opensDetailScreen()) {
                                        rememberScopedContainerKey(null, "cloud_list_${section.title}_${item.id}")
                                    } else {
                                        null
                                    }
                                    val onRowClick = remember(item, transitionKey, onItemClick) {
                                        {
                                            markContainerTransformTap(transitionKey, item.thumbnailUrl.ifEmpty { null })
                                            onItemClick(item)
                                        }
                                    }
                                    val rowAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(14.dp)) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(rowAnchor.modifier)
                                            .clip(CloudShelfListRowShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                            .mediaItemClickable(item, anchor = rowAnchor, onClick = onRowClick)
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        val coverRequest = rememberStableCoverRequest(
                                            model = coverModel,
                                            targetSizePx = 150
                                        )
                                        val hasCache = coverRequest.placeholderMemoryCacheKey != null
                                        AsyncImage(
                                            model = coverRequest,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            placeholder = if (hasCache) null else placeholderPainter,
                                            error = placeholderPainter,
                                            onSuccess = { state ->
                                                if (item.thumbnailUrl.isNotEmpty()) {
                                                    recordCoverModelCacheKey(item.thumbnailUrl, state.result.memoryCacheKey)
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .containerTransformSource(key = transitionKey, cornerRadius = 10.dp)
                                                .clip(CloudShelfListThumbShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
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
                        }
                    }
                }
            }
            HomeSectionStyle.GRID -> {
                val rows = remember(section.items) { section.items.take(6).chunked(2) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { item ->
                                key(item.id) {
                                    CloudSquareMediaCard(
                                        item = item,
                                        sectionTitle = section.title,
                                        placeholderPainter = placeholderPainter,
                                        modifier = Modifier.weight(1f),
                                        onClick = remember(item, onItemClick) { { onItemClick(item) } }
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            else -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(
                        items = section.items,
                        key = { idx, item -> "${section.title}_car_${idx}_${item.id}" },
                        contentType = { _, _ -> "styled_cloud_square_card" }
                    ) { _, item ->
                        CloudSquareMediaCard(
                            item = item,
                            sectionTitle = section.title,
                            placeholderPainter = placeholderPainter,
                            modifier = Modifier.width(148.dp),
                            onClick = remember(item, onItemClick) { { onItemClick(item) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudSquareMediaCard(
    item: CloudHomeItem,
    sectionTitle: String,
    placeholderPainter: Painter,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val transitionKey = if (item.opensDetailScreen()) {
        rememberScopedContainerKey(null, "cloud_square_${sectionTitle}_${item.id}")
    } else {
        null
    }
    val coverRequest = rememberStableCoverRequest(
        model = item.thumbnailUrl.ifEmpty { R.drawable.carga },
        targetSizePx = 300
    )
    val hasCache = coverRequest.placeholderMemoryCacheKey != null
    Column(
        modifier = modifier
            .clip(SquareMediaCardShape)
            .mediaItemClickable(item, onClick = {
                markContainerTransformTap(transitionKey, item.thumbnailUrl.ifEmpty { null })
                onClick()
            })
    ) {
        AsyncImage(
            model = coverRequest,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            placeholder = if (hasCache) null else placeholderPainter,
            error = placeholderPainter,
            onSuccess = { state ->
                if (item.thumbnailUrl.isNotEmpty()) {
                    recordCoverModelCacheKey(item.thumbnailUrl, state.result.memoryCacheKey)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .containerTransformSource(key = transitionKey, cornerRadius = 18.dp)
                .clip(SquareMediaCardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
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

@Composable
fun HomeCloudSearchItem(
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(160.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = "Encuentra lo que buscas",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            ),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun HomeCloudDownloadItem(
    song: CloudSong,
    progress: Int?,
    onDownloadClick: () -> Unit,
    onTitleClick: () -> Unit
) {
    val context = LocalContext.current
    val imageRequest = remember(song.thumbnailUrl) {
        ImageRequest.Builder(context)
            .data(song.thumbnailUrl)
            .crossfade(true)
            .size(320)
            .build()
    }

    val fallbackPainter = rememberCargaPainter()
    var isImageLoading by remember(song.thumbnailUrl) { mutableStateOf(true) }

    Column(
        modifier = Modifier.width(160.dp)
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .clip(SongCardShape)
                .clickable(onClick = onDownloadClick),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onLoading = { isImageLoading = true },
                onSuccess = { isImageLoading = false },
                onError = { isImageLoading = false },
                error = fallbackPainter
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = SongCardShape,
                modifier = Modifier.fillMaxSize()
            )

            if (progress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (progress == -1) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(40.dp),
                            color = Color.White,
                            strokeWidth = 3.dp
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.size(56.dp),
                                color = Color.White,
                                strokeWidth = 4.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = "${progress}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                // Indicador visual de que es descargable al tocar
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp),
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.4f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.padding(6.dp).size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Column(
            modifier = Modifier.clickable(onClick = onTitleClick)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
