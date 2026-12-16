package com.soundly.ui.componentes

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.forceSquareHighRes
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.navigation.WithCardMorphSection
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest

/**
 * Emite una [CloudHomeSection] virtualizada dentro del [LazyColumn] padre reutilizando los
 * componentes visuales de Cloud ([CloudMoodChip], [CloudMinimalCard], [CloudVideoItemCard]
 * y filas de canciones agrupadas con rango numérico).
 */
fun LazyListScope.cloudDetailSectionItems(
    section: CloudHomeSection,
    sectionIndex: Int,
    onItemClick: (CloudHomeItem) -> Unit,
    onMoodClick: (String, String, String) -> Unit,
    onSongPlay: (CloudHomeItem) -> Unit,
    songMenu: (@Composable (CloudHomeItem) -> Unit)? = null,
    totalSections: Int = 1,
    showTrackRanks: Boolean = false,
    onSongPlayInQueue: ((CloudHomeItem, List<CloudHomeItem>) -> Unit)? = null
) {
    if (section.items.isEmpty()) return

    val sectionKey = "cloud_sec_${sectionIndex}_${section.pageName}_${section.title}"
    val sectionPrefix = "cloud_sec_${section.pageName}_${section.title.hashCode()}"
    val isMoodSection = section.isMoodSection()
    val isArtistSection = !isMoodSection && section.items.all { isArtistCardItem(it) }
    val isCardSection = !isMoodSection && !isArtistSection && section.items.all { isCardItem(it) }
    val isVideoSection = !isMoodSection && !isArtistSection && !isCardSection && section.items.any { it.type == ResultType.VIDEO }

    if (section.title.isNotBlank()) {
        item(key = "${sectionKey}_title", contentType = "cloud_section_title") {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 12.dp)
            )
        }
    }

    when {
        isMoodSection -> {
            val rows = section.items.chunked(2)
            itemsIndexed(
                items = rows,
                key = { rowIdx, row -> "${sectionKey}_moodrow_${rowIdx}_${row.first().id}" },
                contentType = { _, _ -> "cloud_mood_row" }
            ) { rowIdx, row ->
                WithContainerSection("${sectionPrefix}_mood") {
                    MoodGridRow(
                        row = row,
                        sectionPrefix = sectionPrefix,
                        isLastRow = rowIdx == rows.lastIndex,
                        onMoodClick = onMoodClick
                    )
                }
            }
        }

        isArtistSection -> {
            item(key = "${sectionKey}_artists", contentType = "cloud_artist_row") {
                WithContainerSection("${sectionPrefix}_artists") {
                    HorizontalCloudArtistRow(
                        items = section.items,
                        prefix = "${sectionPrefix}_art",
                        showRank = showTrackRanks,
                        onItemClick = onItemClick
                    )
                }
            }
        }

        isCardSection -> {
            val useVerticalGrid = totalSections <= 2 || sectionIndex == 0 || section.items.size >= 8
            if (useVerticalGrid) {
                val rows = section.items.chunked(2)
                itemsIndexed(
                    items = rows,
                    key = { rowIdx, row -> "${sectionKey}_cardrow_${rowIdx}_${row.first().id}" },
                    contentType = { _, _ -> "cloud_card_row" }
                ) { rowIdx, row ->
                    WithCardMorphSection("${sectionPrefix}_cards") {
                        SquareCardGridRow(
                            row = row,
                            prefix = "${sectionPrefix}_grid",
                            isLastRow = rowIdx == rows.lastIndex,
                            onItemClick = onItemClick
                        )
                    }
                }
            } else {
                item(key = "${sectionKey}_cards_carousel", contentType = "cloud_cards_carousel") {
                    WithCardMorphSection("${sectionPrefix}_cards_row") {
                        HorizontalCloudCardRow(
                            items = section.items,
                            prefix = "${sectionPrefix}_row",
                            onItemClick = onItemClick
                        )
                    }
                }
            }
        }

        isVideoSection -> item(key = "${sectionKey}_videos", contentType = "cloud_video_row") {
            HorizontalCloudVideoRow(
                items = section.items,
                onSongPlay = { item ->
                    onSongPlayInQueue?.invoke(item, section.items) ?: onSongPlay(item)
                }
            )
        }

        else -> {
            item(key = "${sectionKey}_songs_group", contentType = "cloud_songs_group") {
                CloudRankedTrackListCard(
                    items = section.items,
                    showRanks = showTrackRanks,
                    onSongPlay = { item ->
                        onSongPlayInQueue?.invoke(item, section.items) ?: onSongPlay(item)
                    },
                    songMenu = songMenu
                )
            }
            item(key = "${sectionKey}_spacer", contentType = "spacer") {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/**
 * Renderiza una [CloudHomeSection] como composable autónomo reutilizando los mismos bloques visuales.
 */
@Composable
fun CloudDetailSectionBlock(
    section: CloudHomeSection,
    onItemClick: (CloudHomeItem) -> Unit,
    onMoodClick: (String, String, String) -> Unit,
    onSongPlay: (CloudHomeItem) -> Unit,
    songMenu: (@Composable (CloudHomeItem) -> Unit)? = null
) {
    if (section.items.isEmpty()) return

    val sectionPrefix = "cloud_sec_${section.pageName}_${section.title.hashCode()}"
    val isMoodSection = section.isMoodSection()
    val isArtistSection = !isMoodSection && section.items.all { isArtistCardItem(it) }
    val isCardSection = !isMoodSection && !isArtistSection && section.items.all { isCardItem(it) }
    val isVideoSection = !isMoodSection && !isArtistSection && !isCardSection && section.items.any { it.type == ResultType.VIDEO }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        if (section.title.isNotBlank()) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
            )
        }

        when {
            isMoodSection -> WithContainerSection("${sectionPrefix}_mood") {
                val rows = section.items.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEachIndexed { idx, row ->
                        MoodGridRow(
                            row = row,
                            sectionPrefix = sectionPrefix,
                            isLastRow = idx == rows.lastIndex,
                            onMoodClick = onMoodClick
                        )
                    }
                }
            }

            isArtistSection -> WithContainerSection("${sectionPrefix}_artists") {
                HorizontalCloudArtistRow(
                    items = section.items,
                    prefix = "${sectionPrefix}_art",
                    showRank = false,
                    onItemClick = onItemClick
                )
            }

            isCardSection -> WithCardMorphSection("${sectionPrefix}_cards") {
                val rows = section.items.chunked(2)
                Column {
                    rows.forEachIndexed { idx, row ->
                        SquareCardGridRow(
                            row = row,
                            prefix = "${sectionPrefix}_grid",
                            isLastRow = idx == rows.lastIndex,
                            onItemClick = onItemClick
                        )
                    }
                }
            }

            isVideoSection -> HorizontalCloudVideoRow(
                items = section.items,
                onSongPlay = onSongPlay
            )

            else -> CloudRankedTrackListCard(
                items = section.items,
                showRanks = false,
                onSongPlay = onSongPlay,
                songMenu = songMenu
            )
        }
    }
}

@Composable
private fun MoodGridRow(
    row: List<CloudHomeItem>,
    sectionPrefix: String,
    isLastRow: Boolean,
    onMoodClick: (String, String, String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = if (isLastRow) 12.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        row.forEach { item ->
            val key = "${sectionPrefix}_m_${item.id}"
            CloudMoodChip(
                item = item,
                onClick = { onMoodClick(item.id, item.title, item.thumbnailUrl) },
                transitionKey = key,
                modifier = Modifier.weight(1f)
            )
        }
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun SquareCardGridRow(
    row: List<CloudHomeItem>,
    prefix: String,
    isLastRow: Boolean,
    onItemClick: (CloudHomeItem) -> Unit
) {
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val cellWidth = remember(windowInfo.containerSize.width, density) {
        val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
        (screenWidth - 60.dp) / 2
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = if (isLastRow) 12.dp else 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        row.forEach { item ->
            CloudSquareShowcaseCard(
                item = item,
                transitionKey = "${prefix}_${item.id}",
                modifier = Modifier.width(cellWidth),
                onClick = { onItemClick(item) }
            )
        }
        if (row.size == 1) Spacer(modifier = Modifier.width(cellWidth))
    }
}

@Composable
private fun HorizontalCloudCardRow(
    items: List<CloudHomeItem>,
    prefix: String,
    onItemClick: (CloudHomeItem) -> Unit
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        itemsIndexed(
            items = items,
            key = { idx, item -> "${prefix}_${item.id}_$idx" },
            contentType = { _, _ -> "cloud_square_card" }
        ) { _, item ->
            CloudSquareShowcaseCard(
                item = item,
                transitionKey = "${prefix}_${item.id}",
                modifier = Modifier.width(156.dp),
                onClick = { onItemClick(item) }
            )
        }
    }
}

@Composable
private fun HorizontalCloudArtistRow(
    items: List<CloudHomeItem>,
    prefix: String,
    showRank: Boolean,
    onItemClick: (CloudHomeItem) -> Unit
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        itemsIndexed(
            items = items,
            key = { idx, item -> "${prefix}_${item.id}_$idx" },
            contentType = { _, _ -> "cloud_artist_circle" }
        ) { idx, item ->
            CloudArtistCircleCard(
                item = item,
                rank = if (showRank) idx + 1 else null,
                transitionKey = "${prefix}_${item.id}",
                onClick = { onItemClick(item) }
            )
        }
    }
}

@Composable
private fun HorizontalCloudVideoRow(
    items: List<CloudHomeItem>,
    onSongPlay: (CloudHomeItem) -> Unit
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        itemsIndexed(
            items = items,
            key = { idx, item -> "${item.id}_${item.title}_$idx" },
            contentType = { _, _ -> "cloud_video" }
        ) { _, item ->
            CloudVideoItemCard(item = item, onClick = { onSongPlay(item) })
        }
    }
}

@Composable
private fun CloudSquareShowcaseCard(
    item: CloudHomeItem,
    transitionKey: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val highResUrl = remember(item.thumbnailUrl) {
        item.thumbnailUrl.forceSquareHighRes().ifEmpty { item.thumbnailUrl }
    }
    val coverModel = highResUrl.ifEmpty { null }
    val request = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 360
    )
    val coverShape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .mediaItemClickable(item, onClick = {
                markContainerTransformTap(transitionKey, coverModel)
                onClick()
            })
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = 18.dp,
                    coverModel = coverModel
                ),
            shape = coverShape,
            color = scheme.surfaceVariant,
            border = androidx.compose.foundation.BorderStroke(
                0.5.dp,
                scheme.outlineVariant.copy(alpha = 0.35f)
            )
        ) {
            AsyncImage(
                model = request,
                contentDescription = item.title,
                placeholder = painterResource(R.drawable.carga),
                error = painterResource(R.drawable.carga),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { state ->
                    recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            ),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank() && item.subtitle != "Mood") {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CloudArtistCircleCard(
    item: CloudHomeItem,
    rank: Int?,
    transitionKey: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val coverModel = item.thumbnailUrl.ifEmpty { null }
    val request = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 280
    )

    Column(
        modifier = Modifier
            .width(116.dp)
            .clip(RoundedCornerShape(18.dp))
            .mediaItemClickable(item, onClick = {
                markContainerTransformTap(transitionKey, coverModel)
                onClick()
            })
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(104.dp)) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = 52.dp,
                        coverModel = coverModel
                    ),
                shape = CircleShape,
                color = scheme.surfaceVariant,
                border = androidx.compose.foundation.BorderStroke(
                    0.5.dp,
                    scheme.outlineVariant.copy(alpha = 0.35f)
                )
            ) {
                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    placeholder = painterResource(R.drawable.carga),
                    error = painterResource(R.drawable.carga),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { state ->
                        recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                    }
                )
            }
            if (rank != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (rank <= 3) scheme.primary else scheme.surfaceContainerHigh)
                        .border(1.5.dp, scheme.surface, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$rank",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (rank <= 3) scheme.onPrimary else scheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp
            ),
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CloudRankedTrackListCard(
    items: List<CloudHomeItem>,
    showRanks: Boolean,
    onSongPlay: (CloudHomeItem) -> Unit,
    songMenu: (@Composable (CloudHomeItem) -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(22.dp)
    val hairlineBorder = scheme.outlineVariant.copy(alpha = 0.35f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clip(cardShape)
            .background(scheme.surfaceContainerLow)
            .border(0.6.dp, hairlineBorder, cardShape)
            .padding(vertical = 4.dp)
    ) {
        items.forEachIndexed { index, item ->
            val highResThumb = remember(item.thumbnailUrl) {
                item.thumbnailUrl.forceSquareHighRes().ifEmpty { item.thumbnailUrl }
            }
            val request = rememberStableCoverRequest(
                model = highResThumb.ifEmpty { R.drawable.carga },
                targetSizePx = 160
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .mediaItemClickable(item, onClick = { onSongPlay(item) })
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showRanks || items.size >= 4) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (index < 3) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 13.sp
                        ),
                        color = if (index < 3) scheme.primary else scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(22.dp)
                    )
                }

                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    placeholder = painterResource(R.drawable.carga),
                    error = painterResource(R.drawable.carga),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceVariant)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        ),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (songMenu != null) {
                    songMenu(item)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (index < items.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = if (showRanks || items.size >= 4) 94.dp else 72.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = scheme.onSurface.copy(alpha = 0.06f)
                )
            }
        }
    }
}

private fun CloudHomeSection.isMoodSection(): Boolean =
    title.contains("Mood", ignoreCase = true) ||
        title.contains("Género", ignoreCase = true) ||
        title.contains("Genre", ignoreCase = true) ||
        title.contains("Generos", ignoreCase = true) ||
        title.contains("Estados de ánimo", ignoreCase = true) ||
        items.all { it.subtitle == "Mood" }

private fun isArtistCardItem(item: CloudHomeItem): Boolean =
    item.type == ResultType.ARTIST || item.id.startsWith("UC")

/** true si el ítem debe mostrarse como tarjeta (álbum o playlist). */
private fun isCardItem(item: CloudHomeItem): Boolean =
    item.type == ResultType.ALBUM ||
        item.type == ResultType.PLAYLIST ||
        item.id.startsWith("MPREb_") ||
        item.id.startsWith("OLAK5uy_") ||
        item.id.startsWith("VL") ||
        item.id.startsWith("PL") ||
        item.id.startsWith("RD") ||
        item.id.startsWith("FEmusic_")
