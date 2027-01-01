package com.soundly.ui.componentes

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Album
import com.soundly.data.model.Playlist
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.home.HomeViewModel
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.feature.home.isFromLibraryShelf
import com.soundly.feature.home.isMyPlaylistsShelf
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.HomeItemCancion
import com.soundly.ui.componentes.listas.HomeItemCreatePlaylist
import com.soundly.ui.componentes.listas.ItemCancion
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.LocalContainerSectionPrefix
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import kotlin.math.abs

private val TRENDING_CHART_TILTS = floatArrayOf(7f, -8f)
private val TRENDING_CHART_LIFTS = listOf(0.dp, 22.dp)

private fun getColorForMood(title: String): Color {
    val hash = title.hashCode()
    val index = if (hash == Int.MIN_VALUE) 0 else abs(hash)
    return MOOD_ACCENT_COLORS[index % MOOD_ACCENT_COLORS.size]
}

@Composable
fun CloudVideoItemCard(
    item: CloudHomeItem,
    onClick: () -> Unit
) {
    val imageRequest = rememberStableCoverRequest(
        model = item.thumbnailUrl.ifEmpty { R.drawable.carga },
        targetSizePx = 420
    )

    Column(
        modifier = Modifier
            .width(240.dp)
            .mediaItemClickable(item, onClick = onClick)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            val hasThumbCache = imageRequest.placeholderMemoryCacheKey != null
            var isThumbLoading by remember(imageRequest) {
                mutableStateOf(!hasThumbCache && imageRequest.data != R.drawable.carga)
            }
            val fallbackPainter = rememberCargaPainter()
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = if (hasThumbCache) null else fallbackPainter,
                    error = fallbackPainter,
                    onLoading = { if (!hasThumbCache && imageRequest.data != R.drawable.carga) isThumbLoading = true },
                    onError = { isThumbLoading = false },
                    onSuccess = { state ->
                        isThumbLoading = false
                        if (item.thumbnailUrl.isNotEmpty()) {
                            recordCoverModelCacheKey(item.thumbnailUrl, state.result.memoryCacheKey)
                        }
                    }
                )
                ShimmerItemOverlay(
                    visible = isThumbLoading,
                    shape = MINI_COVER_SHAPE_16,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotEmpty() && item.subtitle != "Mood") {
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudHomeSection(
    section: CloudHomeSection,
    viewModel: HomeViewModel,
    onItemClick: (CloudHomeItem) -> Unit,
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> },
    onSongClick: (CloudHomeItem) -> Unit = onItemClick,
    onArtistClick: ((String, String, String, String) -> Unit)? = null,
    onPlaySongs: ((List<CloudSong>, Boolean) -> Unit)? = null,
    useLegacyAlbumDesigns: Boolean = false
) {
    val isLibrarySection = remember(section.title, section.pageName, section.items) {
        val isLibrary = section.isFromLibraryShelf() ||
            section.title.contains("biblioteca", ignoreCase = true) ||
            section.title.contains("library", ignoreCase = true) ||
            section.pageName.equals("BIBLIOTECA", ignoreCase = true)
        section.isMyPlaylistsShelf() || (isLibrary && section.items.any {
            it.type == ResultType.SONG || it.type == ResultType.VIDEO || it.type == ResultType.PLAYLIST
        })
    }
    if (isLibrarySection) {
        CloudLibrarySection(
            section = section,
            viewModel = viewModel,
            onItemClick = onItemClick,
            onSongClick = onSongClick,
            onArtistClick = onArtistClick,
            onPlaySongs = onPlaySongs
        )
        return
    }
    val isMoodSection = remember(section) {
        section.title.contains("Mood", ignoreCase = true) ||
            section.title.contains("Género", ignoreCase = true) ||
            section.title.contains("Genre", ignoreCase = true) ||
            section.title.contains("Moods", ignoreCase = true) ||
            section.title.contains("Generos", ignoreCase = true) ||
            section.title.contains("Moods & genres", ignoreCase = true) ||
            section.items.any { it.subtitle == "Mood" }
    }
    val isAlbumSection = remember(section.items) {
        section.items.isNotEmpty() && section.items.all { it.type == ResultType.ALBUM || it.id.startsWith("MPREb_") || it.id.startsWith("OLAK5uy_") }
    }
    val isTopSongsSection = remember(section.title) {
        section.title.contains("Top songs", ignoreCase = true) ||
            section.title.contains("Top canciones", ignoreCase = true)
    }
    val isVideoSection = remember(section.title, section.items) {
        section.items.isNotEmpty() && (
            section.title.contains("Popular episodes", ignoreCase = true) ||
                section.title.contains("New music videos", ignoreCase = true) ||
                section.title.contains("Videos", ignoreCase = true) ||
                section.title.contains("Episodes", ignoreCase = true) ||
                section.title.contains("Live performances", ignoreCase = true)
            )
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        )

        if (isAlbumSection) {
            val carouselState = rememberSoundlyCarouselState { section.items.size }
            Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                SoundlyMultiBrowseCarousel(
                    state = carouselState,
                    preferredItemWidth = 220.dp,
                    itemSpacing = 10.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) { index ->
                    val item = section.items[index]
                    val artUri = remember(item.thumbnailUrl) {
                        Uri.parse(item.thumbnailUrl.ifEmpty { "file:///android_asset/carga" })
                    }
                    val albumModel = remember(item.id, item.title, item.subtitle, artUri) {
                        Album(
                            id = item.id.hashCode().toLong(),
                            name = item.title,
                            artist = item.subtitle,
                            songCount = 0,
                            artworkUri = Uri.parse(item.thumbnailUrl)
                        )
                    }
                    val itemKey = if (item.opensDetailScreen()) {
                        rememberScopedContainerKey(null, "cloud_carousel_${item.id}")
                    } else {
                        null
                    }
                    val openItem = remember(itemKey, item, onItemClick) {
                        {
                            if (itemKey != null) markContainerTransformTap(itemKey, item.thumbnailUrl.ifEmpty { null })
                            onItemClick(item)
                        }
                    }
                    HomeAlbumCarouselItem(
                        album = albumModel,
                        artUri = artUri,
                        viewModel = viewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .mediaItemClickable(item, onClick = openItem),
                        onPlayClick = openItem,
                        selectedIndex = if (isExpanded) index else -1,
                        currentIndex = index,
                        transitionKey = itemKey,
                        useLegacyDesign = useLegacyAlbumDesigns
                    )
                }
            }
        } else if (isTopSongsSection) {
            Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                val chunkedSongs = remember(section.items) { section.items.chunked(3) }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = chunkedSongs,
                        key = { chunk -> chunk.firstOrNull()?.id ?: 0L },
                        contentType = { "cloud_top_songs_column" }
                    ) { chunk ->
                        Column(
                            modifier = Modifier.width(320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            chunk.forEach { song ->
                                val cancion = remember(song.thumbnailUrl, song.title, song.subtitle) {
                                    Cancion(
                                        caratulaUri = Uri.parse(song.thumbnailUrl),
                                        titulo = song.title,
                                        artista = song.subtitle
                                    )
                                }
                                ItemCancion(
                                    cancion = cancion,
                                    onClick = remember(song, onItemClick) { { onItemClick(song) } },
                                    actionItem = song
                                )
                            }
                        }
                    }
                }
            }
        } else if (isVideoSection) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = section.items,
                    key = { it.id + it.title },
                    contentType = { "cloud_video_card" }
                ) { item ->
                    CloudVideoItemCard(
                        item = item,
                        onClick = remember(item, onItemClick) { { onItemClick(item) } }
                    )
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = section.items,
                    key = { it.id + it.title },
                    contentType = { item -> if (isMoodSection || item.subtitle == "Mood") "cloud_mood_chip" else "cloud_minimal_card" }
                ) { item ->
                    if (isMoodSection || item.subtitle == "Mood") {
                        val moodKey = rememberScopedContainerKey(null, "cloud_mood_${item.id}_${item.title.hashCode()}")
                        CloudMoodChip(
                            item = item,
                            transitionKey = moodKey,
                            onClick = remember(item, onMoodClick) { { onMoodClick(item.id, item.title, item.thumbnailUrl) } }
                        )
                    } else {
                        val cardKey = if (item.opensDetailScreen()) {
                            rememberScopedContainerKey(null, "cloud_card_${item.id}_${item.title.hashCode()}")
                        } else {
                            null
                        }
                        CloudMinimalCard(
                            item = item,
                            transitionKey = cardKey,
                            onClick = remember(item, onItemClick) { { onItemClick(item) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudMoodChip(
    item: CloudHomeItem,
    onClick: () -> Unit,
    transitionKey: String? = null,
    modifier: Modifier = Modifier
) {
    val moodColor = remember(item.title) { getColorForMood(item.title) }
    val palette = rememberSoundlyShowcasePalette(
        accentColor = moodColor,
        focusFraction = 0.65f,
        animateAccent = false,
    )
    val borderStroke = remember(palette.cardBorderStart, palette.cardBorderMid) {
        BorderStroke(
            1.dp,
            createHalfFadeBorderBrush(
                startColor = palette.cardBorderStart,
                midColor = palette.cardBorderMid,
                midStop = 0.30f,
                fadeStop = 0.56f
            )
        )
    }
    val handleClick = remember(transitionKey, item.thumbnailUrl, onClick) {
        {
            if (transitionKey != null) markContainerTransformTap(transitionKey, item.thumbnailUrl.ifEmpty { null })
            onClick()
        }
    }

    Surface(
        modifier = modifier
            .height(58.dp)
            .widthIn(min = 148.dp)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 18.dp,
                coverModel = item.thumbnailUrl.ifEmpty { null }
            ),
        shape = TILTED_TILE_SHAPE_18,
        color = palette.cardBackground,
        border = borderStroke,
        onClick = handleClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val center = Offset(size.width * 0.14f, size.height * 0.5f)
                    val radius = size.width * 0.65f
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
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(moodColor)
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                ),
                color = palette.titleColor,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.subtitleColor.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun CloudHomeItem(
    item: CloudHomeItem,
    onClick: () -> Unit
) {
    val imageRequest = rememberStableCoverRequest(
        model = item.thumbnailUrl.ifEmpty { R.drawable.carga },
        targetSizePx = 300
    )

    Column(
        modifier = Modifier
            .width(150.dp)
            .mediaItemClickable(item, onClick = onClick)
    ) {
        Surface(
            modifier = Modifier
                .size(150.dp),
            shape = if (item.type == ResultType.ARTIST) CircleShape else COVER_SHAPE_24,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            val cardShape = if (item.type == ResultType.ARTIST) CircleShape else COVER_SHAPE_24
            val hasThumbCache = imageRequest.placeholderMemoryCacheKey != null
            var isThumbLoading by remember(imageRequest) {
                mutableStateOf(!hasThumbCache && imageRequest.data != R.drawable.carga)
            }
            val fallbackPainter = rememberCargaPainter()
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = if (hasThumbCache) null else fallbackPainter,
                    error = fallbackPainter,
                    onLoading = { if (!hasThumbCache && imageRequest.data != R.drawable.carga) isThumbLoading = true },
                    onError = { isThumbLoading = false },
                    onSuccess = { state ->
                        isThumbLoading = false
                        if (item.thumbnailUrl.isNotEmpty()) {
                            recordCoverModelCacheKey(item.thumbnailUrl, state.result.memoryCacheKey)
                        }
                    }
                )
                ShimmerItemOverlay(
                    visible = isThumbLoading,
                    shape = cardShape,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotEmpty() && item.subtitle != "Mood") {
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
fun CloudMinimalCard(
    item: CloudHomeItem,
    onClick: () -> Unit,
    transitionKey: String? = null
) {
    val coverModel = item.thumbnailUrl.ifEmpty { null }
    val imageRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 320
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null || hasCachedCover(coverModel ?: R.drawable.carga, transitionKey)
    var isImageLoading by remember(item.thumbnailUrl) { mutableStateOf(!hasCache && coverModel != null) }
    val cardShape = if (item.type == ResultType.ARTIST) CircleShape else COVER_SHAPE_24
    val cardCorner = if (item.type == ResultType.ARTIST) CircleCornerRadius else 24.dp
    val fallbackPainter = rememberCargaPainter()
    val handleClick = remember(transitionKey, coverModel, onClick) {
        {
            if (transitionKey != null) markContainerTransformTap(transitionKey, coverModel)
            onClick()
        }
    }

    Column(
        modifier = Modifier
            .width(164.dp)
            .clip(COVER_SHAPE_24)
            .mediaItemClickable(item, onClick = handleClick)
            .padding(4.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = cardCorner,
                    coverModel = coverModel
                ),
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
            tonalElevation = 1.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = if (hasCache) null else fallbackPainter,
                    error = fallbackPainter,
                    onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        if (transitionKey != null) {
                            recordContainerCacheKey(transitionKey, state.result.memoryCacheKey, coverModel)
                        } else if (coverModel != null) {
                            recordCoverModelCacheKey(coverModel, state.result.memoryCacheKey)
                        }
                    }
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = cardShape,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotEmpty() && item.subtitle != "Mood") {
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun HomeCloudUserPlaylistsGrid(
    playlists: ImmutableList<Playlist>,
    onPlaylistClick: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (playlists.isEmpty()) return
    val context = LocalContext.current
    val autoGeneratedArt = remember(context) {
        Uri.parse("android.resource://${context.packageName}/${R.drawable.playlist_favicon}")
    }
    val likedTitle = stringResource(R.string.liked_songs_title)
    val autoGenSubtitle = stringResource(R.string.playlist_auto_generated)
    val songsCountText = stringResource(R.string.songs_count)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Máximo 4 playlists (parrilla 2x2). Si no se llenan las 4, se añade
        // una tarjeta para crear una playlist nueva directamente en YouTube Music.
        val gridRows = remember(playlists) {
            val visible = playlists.take(4)
            val gridItems = if (visible.size < 4) visible + null else visible
            gridItems.chunked(2)
        }

        gridRows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rowItems.forEach { playlist ->
                    if (playlist == null) {
                        Box(modifier = Modifier.weight(1f)) {
                            HomeItemCreatePlaylist(
                                onClick = onCreatePlaylist
                            )
                        }
                    } else {
                        val cancion = remember(playlist, likedTitle, autoGenSubtitle, songsCountText, autoGeneratedArt) {
                            val playlistName = if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
                                likedTitle
                            } else {
                                playlist.name
                            }
                            Cancion(
                                caratulaUri = if (playlist.isAutoGenerated) autoGeneratedArt else playlist.artworkUri,
                                titulo = playlistName,
                                artista = if (playlist.isAutoGenerated) autoGenSubtitle else songsCountText.format(playlist.songCount)
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            HomeItemCancion(
                                cancion = cancion,
                                actionItem = playlist,
                                onClick = remember(playlist.id, onPlaylistClick) { { onPlaylistClick(playlist.id) } }
                            )
                        }
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
fun LazyListScope.cloudMixedSectionItems(
    section: CloudHomeSection,
    keyPrefix: String,
    viewModel: HomeViewModel,
    onItemClick: (CloudHomeItem) -> Unit,
    onSongClick: (CloudHomeItem) -> Unit,
    onArtistClick: (String, String, String, String) -> Unit,
    onFetchArtistSongs: suspend (String, String, String) -> List<CloudSong>,
    onPlayArtistSongs: (List<CloudSong>, Boolean) -> Unit = { _, _ -> },
    userPlaylists: ImmutableList<Playlist> = persistentListOf(),
    onPlaylistClick: (String) -> Unit = {},
    onCreatePlaylist: () -> Unit = {},
    useLegacyAlbumDesigns: Boolean = false,
    showUserPlaylists: Boolean = true,
    wrapItem: @Composable LazyItemScope.(@Composable () -> Unit) -> Unit = { it() },
) {
    val albums = section.items.filter {
        it.type == ResultType.ALBUM || it.id.startsWith("MPREb_") || it.id.startsWith("OLAK5uy_")
    }.toImmutableList()
    val songs = section.items.filter {
        it.type == ResultType.SONG || it.type == ResultType.VIDEO ||
            (!it.id.startsWith("MPREb_") && !it.id.startsWith("OLAK5uy_") && !it.id.startsWith("UC") &&
                !it.id.startsWith("PL") && !it.id.startsWith("VL") && it.id.length == 11)
    }
    val artists = section.items.filter { it.type == ResultType.ARTIST || it.id.startsWith("UC") }

    if (showUserPlaylists && userPlaylists.isNotEmpty()) {
        item(key = "${keyPrefix}_playlists", contentType = "cloud_mixed_playlists") {
            wrapItem {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                    HomeCloudUserPlaylistsGrid(
                        playlists = userPlaylists,
                        onPlaylistClick = onPlaylistClick,
                        onCreatePlaylist = onCreatePlaylist,
                    )
                }
            }
        }
    }

    if (songs.isNotEmpty()) {
        item(key = "${keyPrefix}_songs", contentType = "cloud_mixed_songs") {
            wrapItem {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text(
                        text = "Canciones",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                    )
                    Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                        val chunkedSongs = remember(songs) { songs.chunked(3) }
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = chunkedSongs,
                                key = { chunk -> chunk.firstOrNull()?.id ?: 0L },
                                contentType = { "cloud_mixed_songs_column" }
                            ) { chunk ->
                                Column(
                                    modifier = Modifier.width(320.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    chunk.forEach { song ->
                                        val cancion = remember(song.thumbnailUrl, song.title, song.subtitle) {
                                            Cancion(
                                                caratulaUri = Uri.parse(song.thumbnailUrl),
                                                titulo = song.title,
                                                artista = song.subtitle
                                            )
                                        }
                                        ItemCancion(
                                            cancion = cancion,
                                            onClick = remember(song, onSongClick) { { onSongClick(song) } },
                                            actionItem = song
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

    if (albums.isNotEmpty()) {
        item(key = "${keyPrefix}_albums", contentType = "cloud_mixed_albums") {
            wrapItem {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text(
                        text = "Álbumes",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(
                            start = 24.dp,
                            end = 24.dp,
                            bottom = if (useLegacyAlbumDesigns) 12.dp else 10.dp
                        )
                    )
                    if (useLegacyAlbumDesigns) {
                        MixedAlbumLegacySectionContent(
                            albums = albums,
                            viewModel = viewModel,
                            onItemClick = onItemClick
                        )
                    } else {
                        MixedAlbumStackedDeck(
                            albums = albums,
                            viewModel = viewModel,
                            onItemClick = onItemClick,
                            sectionKey = "cloud_mixed_albums_${section.pageName}_${section.title.hashCode()}"
                        )
                    }
                }
            }
        }
    }

    if (artists.isNotEmpty()) {
        item(key = "${keyPrefix}_artists", contentType = "cloud_mixed_artists") {
            wrapItem {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                    Text(
                        text = "Artistas",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            items = artists,
                            key = { it.id },
                            contentType = { "cloud_artist_card" }
                        ) { artist ->
                            val cachedSongs = remember(artist.id, viewModel) {
                                viewModel.getCachedArtistTopSongs(artist.id).orEmpty()
                            }
                            Box(modifier = Modifier.width(320.dp)) {
                                CloudArtistCardWithSongs(
                                    artistItem = artist,
                                    onArtistClick = onArtistClick,
                                    onSongClick = onSongClick,
                                    onFetchArtistSongs = onFetchArtistSongs,
                                    onPlayArtistSongs = onPlayArtistSongs,
                                    initialSongs = cachedSongs
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CloudMixedSection(
    section: CloudHomeSection,
    viewModel: HomeViewModel,
    onItemClick: (CloudHomeItem) -> Unit,
    onSongClick: (CloudHomeItem) -> Unit,
    onArtistClick: (String, String, String, String) -> Unit,
    onFetchArtistSongs: suspend (String, String, String) -> List<CloudSong>,
    onPlayArtistSongs: (List<CloudSong>, Boolean) -> Unit = { _, _ -> },
    userPlaylists: ImmutableList<Playlist> = persistentListOf(),
    onPlaylistClick: (String) -> Unit = {},
    onCreatePlaylist: () -> Unit = {},
    useLegacyAlbumDesigns: Boolean = false,
    showUserPlaylists: Boolean = true,
) {
    val albums = remember(section.items) {
        section.items.filter { it.type == ResultType.ALBUM || it.id.startsWith("MPREb_") || it.id.startsWith("OLAK5uy_") }.toImmutableList()
    }
    val songs = remember(section.items) {
        section.items.filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO || (!it.id.startsWith("MPREb_") && !it.id.startsWith("OLAK5uy_") && !it.id.startsWith("UC") && !it.id.startsWith("PL") && !it.id.startsWith("VL") && it.id.length == 11) }
    }
    val artists = remember(section.items) {
        section.items.filter { it.type == ResultType.ARTIST || it.id.startsWith("UC") }
    }
    // Solo playlists autogeneradas (ej. "Me gusta") y las creadas por el usuario.
    // `userPlaylists` ya viene filtrado (excluye playlists curadas/automáticas de YouTube Music).
    val playlists = userPlaylists

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        // Se quita el título principal genérico "Volver a escuchar" / "Listen again"

        // 1. PLAYLISTS (solo "Me gusta" + creadas por el usuario, diseño de parrilla del modo offline, sin título)
        if (showUserPlaylists && playlists.isNotEmpty()) {
            HomeCloudUserPlaylistsGrid(
                playlists = playlists,
                onPlaylistClick = onPlaylistClick,
                onCreatePlaylist = onCreatePlaylist,
            )
            Spacer(Modifier.height(16.dp))
        }

        // 2. CANCIONES
        if (songs.isNotEmpty()) {
            Text(
                text = "Canciones",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
            )
            Box(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                val chunkedSongs = remember(songs) { songs.chunked(3) }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = chunkedSongs,
                        key = { chunk -> chunk.firstOrNull()?.id ?: 0L },
                        contentType = { "cloud_mixed_songs_column" }
                    ) { chunk ->
                        Column(
                            modifier = Modifier.width(320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            chunk.forEach { song ->
                                val cancion = remember(song.thumbnailUrl, song.title, song.subtitle) {
                                    Cancion(
                                        caratulaUri = Uri.parse(song.thumbnailUrl),
                                        titulo = song.title,
                                        artista = song.subtitle
                                    )
                                }
                                ItemCancion(
                                    cancion = cancion,
                                    onClick = remember(song, onSongClick) { { onSongClick(song) } },
                                    actionItem = song
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        // 3. ÁLBUMES
        if (albums.isNotEmpty()) {
            Text(
                text = "Álbumes",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(
                    start = 24.dp,
                    end = 24.dp,
                    bottom = if (useLegacyAlbumDesigns) 12.dp else 10.dp
                )
            )
            if (useLegacyAlbumDesigns) {
                MixedAlbumLegacySectionContent(
                    albums = albums,
                    viewModel = viewModel,
                    onItemClick = onItemClick
                )
            } else {
                MixedAlbumStackedDeck(
                    albums = albums,
                    viewModel = viewModel,
                    onItemClick = onItemClick,
                    sectionKey = "cloud_mixed_albums_${section.pageName}_${section.title.hashCode()}"
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // 4. ARTISTAS
        if (artists.isNotEmpty()) {
            Text(
                text = "Artistas",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = artists,
                    key = { it.id },
                    contentType = { "cloud_artist_card" }
                ) { artist ->
                    val cachedSongs = remember(artist.id, viewModel) {
                        viewModel.getCachedArtistTopSongs(artist.id).orEmpty()
                    }
                    Box(modifier = Modifier.width(320.dp)) {
                        CloudArtistCardWithSongs(
                            artistItem = artist,
                            onArtistClick = onArtistClick,
                            onSongClick = onSongClick,
                            onFetchArtistSongs = onFetchArtistSongs,
                            onPlayArtistSongs = onPlayArtistSongs,
                            initialSongs = cachedSongs
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudTrendingCardSection(
    section: CloudHomeSection,
    onItemClick: (CloudHomeItem) -> Unit
) {
    if (section.items.isEmpty()) return

    val pages = remember(section.items) { section.items.chunked(3) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val coroutineScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth()
        ) { pageIndex ->
            val pageItems = pages[pageIndex]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            ) {
                TrendingArtistStyleRow(
                    sectionTitle = section.title,
                    pageItems = pageItems,
                    onItemClick = onItemClick,
                    pageIndex = pageIndex
                )
            }
        }

        if (pages.size > 1) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(pages.size) { index ->
                    key(index) {
                        TrendingPagerDot(
                            selected = pagerState.currentPage == index,
                            onClick = {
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

@Composable
private fun TrendingPagerDot(
    selected: Boolean,
    onClick: () -> Unit
) {
    val width = animateDpAsState(
        targetValue = if (selected) 22.dp else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "trendingDotWidth"
    )
    val color = animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        },
        animationSpec = tween(durationMillis = 280),
        label = "trendingDotColor"
    )
    Box(
        modifier = Modifier
            .padding(horizontal = 3.dp)
            .layout { measurable, _ ->
                val placeable = measurable.measure(
                    Constraints.fixed(width.value.roundToPx().coerceAtLeast(0), 6.dp.roundToPx())
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .clip(CircleShape)
            .drawBehind { drawRect(color.value) }
            .clickable(onClick = onClick)
    )
}

@Composable
fun TrendingArtistStyleRow(
    sectionTitle: String,
    pageItems: List<CloudHomeItem>,
    onItemClick: (CloudHomeItem) -> Unit,
    pageIndex: Int = 0
) {
    val lead = pageItems.firstOrNull()
    val leadUrl = lead?.thumbnailUrl
    var dominantColor by remember(leadUrl) {
        mutableStateOf(
            leadUrl?.takeIf { it.isNotEmpty() }?.let { CloudPaletteColorCache.get(it) } ?: Color.DarkGray
        )
    }
    val scope = rememberCoroutineScope()
    val parentPrefix = LocalContainerSectionPrefix.current
    val cardShape = CARD_SHAPE_32

    val rest = remember(pageItems) { pageItems.drop(1) }
    val leadRank = pageIndex * 3 + 1
    val fallbackPainter = rememberCargaPainter()

    val backdropRequest = rememberBackdropRequest(leadUrl)

    val wash = remember(dominantColor) {
        Brush.linearGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.28f),
                dominantColor.copy(alpha = 0.72f),
                Color.Black.copy(alpha = 0.88f)
            ),
            start = Offset(Float.POSITIVE_INFINITY, 0f),
            end = Offset(0f, Float.POSITIVE_INFINITY)
        )
    }

    fun transitionKey(item: CloudHomeItem, itemIndex: Int): String? {
        if (!item.opensDetailScreen()) return null
        val base = "cloud_trending_${sectionTitle.hashCode()}_p${pageIndex}_i${itemIndex}_${item.id}"
        return if (parentPrefix.isNullOrBlank()) base else "${parentPrefix}_$base"
    }

    fun open(item: CloudHomeItem, itemIndex: Int) {
        val key = transitionKey(item, itemIndex)
        if (key != null) markContainerTransformTap(key, item.thumbnailUrl.ifEmpty { null })
        onItemClick(item)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent,
        shape = cardShape
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(Color.Black)
        ) {
            FullBlurBackdrop(
                model = backdropRequest,
                alignment = Alignment.CenterEnd,
                zoomOrigin = TransformOrigin(1f, 0.18f),
                zoom = 1.9f,
                tint = wash,
                onBitmap = { bitmap ->
                    val cached = leadUrl?.takeIf { it.isNotEmpty() }?.let { CloudPaletteColorCache.get(it) }
                    if (cached != null) {
                        dominantColor = cached
                    } else {
                        scope.launch {
                            extractVibrantColorCached(leadUrl, bitmap)?.let { color ->
                                dominantColor = color
                            }
                        }
                    }
                }
            )

            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "En alza",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Text(
                        text = leadRank.toString().padStart(2, '0'),
                        color = Color.White.copy(alpha = 0.92f),
                        fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.displaySmall
                    )
                }

                if (lead != null) {
                    val leadKey = transitionKey(lead, 0)
                    val leadThumb = lead.thumbnailUrl.ifEmpty { null }
                    val openLead = remember(lead, pageIndex, parentPrefix, sectionTitle, onItemClick) {
                        { open(lead, 0) }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TILTED_COVER_SHAPE_22)
                            .mediaItemClickable(lead, onClick = openLead),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val leadCoverRequest = rememberStableCoverRequest(
                            model = lead.thumbnailUrl.ifEmpty { R.drawable.carga },
                            containerKey = leadKey,
                            targetSizePx = 240
                        )
                        val leadHasCache = leadCoverRequest.placeholderMemoryCacheKey != null
                        var isLeadLoading by remember(leadCoverRequest) {
                            mutableStateOf(!leadHasCache && lead.thumbnailUrl.isNotEmpty())
                        }
                        Box(
                            modifier = Modifier
                                .size(96.dp)
                                .containerTransformSource(
                                    key = leadKey,
                                    cornerRadius = 22.dp,
                                    coverModel = leadThumb
                                )
                                .clip(TILTED_COVER_SHAPE_22)
                        ) {
                            AsyncImage(
                                model = leadCoverRequest,
                                contentDescription = lead.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                placeholder = if (leadHasCache) null else fallbackPainter,
                                error = fallbackPainter,
                                onLoading = { if (!leadHasCache && lead.thumbnailUrl.isNotEmpty()) isLeadLoading = true },
                                onError = { isLeadLoading = false },
                                onSuccess = { state ->
                                    isLeadLoading = false
                                    if (leadKey != null) {
                                        recordContainerCacheKey(leadKey, state.result.memoryCacheKey, leadThumb)
                                    } else if (leadThumb != null) {
                                        recordCoverModelCacheKey(leadThumb, state.result.memoryCacheKey)
                                    }
                                }
                            )
                            ShimmerItemOverlay(
                                visible = isLeadLoading,
                                shape = TILTED_COVER_SHAPE_22,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = lead.title,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp)
                            )
                            if (lead.subtitle.isNotEmpty()) {
                                Text(
                                    text = lead.subtitle,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .mediaItemClickable(lead, onClick = { open(lead, 0) }),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Reproducir",
                                tint = Color.Black,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                if (rest.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        val rowScope = this
                        rest.forEachIndexed { offset, item ->
                            val itemIndex = offset + 1
                            val widthModifier = with(rowScope) {
                                if (rest.size == 1) Modifier.fillMaxWidth(0.48f) else Modifier.weight(1f)
                            }
                            Column(
                                modifier = widthModifier.padding(top = TRENDING_CHART_LIFTS.getOrElse(offset) { 0.dp })
                            ) {
                                TrendingChartCover(
                                    item = item,
                                    rank = (leadRank + itemIndex).toString().padStart(2, '0'),
                                    rotation = if (offset in TRENDING_CHART_TILTS.indices) TRENDING_CHART_TILTS[offset] else 0f,
                                    transitionKey = transitionKey(item, itemIndex),
                                    onClick = remember(item, itemIndex, pageIndex, onItemClick) { { open(item, itemIndex) } },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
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
private fun TrendingChartCover(
    item: CloudHomeItem,
    rank: String,
    rotation: Float,
    transitionKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverShape = TILTED_COVER_SHAPE_20
    val thumb = item.thumbnailUrl.ifEmpty { null }
    val coverRequest = rememberStableCoverRequest(
        model = thumb ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 240
    )
    val hasCache = coverRequest.placeholderMemoryCacheKey != null
    Box(
        modifier = modifier
            .graphicsLayer {
                rotationZ = rotation
                shape = coverShape
                clip = true
                shadowElevation = 12.dp.toPx()
            }
            .clickable(onClick = onClick)
    ) {
        var isCoverLoading by remember(coverRequest) {
            mutableStateOf(!hasCache && !thumb.isNullOrEmpty())
        }
        val fallbackPainter = rememberCargaPainter()
        AsyncImage(
            model = coverRequest,
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxSize()
                .containerTransformSource(
                    key = transitionKey,
                    cornerRadius = 20.dp,
                    coverModel = thumb
                ),
            contentScale = ContentScale.Crop,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            onLoading = { if (!hasCache && !thumb.isNullOrEmpty()) isCoverLoading = true },
            onError = { isCoverLoading = false },
            onSuccess = { state ->
                isCoverLoading = false
                if (transitionKey != null) {
                    recordContainerCacheKey(transitionKey, state.result.memoryCacheKey, thumb)
                } else if (thumb != null) {
                    recordCoverModelCacheKey(thumb, state.result.memoryCacheKey)
                }
            }
        )
        ShimmerItemOverlay(
            visible = isCoverLoading,
            shape = coverShape,
            modifier = Modifier.fillMaxSize()
        )
        TiltedCoverFade()
        Text(
            text = rank,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RANK_BADGE_SHAPE_8)
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Text(
                text = item.title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp)
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun TrendingArtistStyleRowPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(modifier = Modifier.padding(16.dp)) {
            TrendingArtistStyleRow(
                sectionTitle = "Tendencias",
                pageItems = listOf(
                    CloudHomeItem("1", "Éxito Uno", "Artista A", "", ResultType.SONG),
                    CloudHomeItem("2", "Éxito Dos", "Artista B", "", ResultType.SONG),
                    CloudHomeItem("3", "Éxito Tres", "Artista C", "", ResultType.SONG)
                ),
                onItemClick = {}
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun CloudTrendingCardSectionPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(modifier = Modifier.padding(16.dp)) {
            CloudTrendingCardSection(
                section = CloudHomeSection(
                    title = "Tendencias",
                    items = listOf(
                        CloudHomeItem("1", "Éxito Uno", "Artista A", "", ResultType.SONG),
                        CloudHomeItem("2", "Éxito Dos", "Artista B", "", ResultType.SONG),
                        CloudHomeItem("3", "Éxito Tres", "Artista C", "", ResultType.SONG),
                        CloudHomeItem("4", "Éxito Cuatro", "Artista D", "", ResultType.SONG),
                        CloudHomeItem("5", "Éxito Cinco", "Artista E", "", ResultType.SONG)
                    ),
                    pageName = "TRENDING"
                ),
                onItemClick = {}
            )
        }
    }
}
