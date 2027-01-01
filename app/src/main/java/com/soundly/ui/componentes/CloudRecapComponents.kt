package com.soundly.ui.componentes

import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.Artist as CloudArtist
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.cloud.artworkAt
import com.soundly.data.model.Playlist
import com.soundly.feature.home.HomeViewModel
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.feature.home.isFromLibraryShelf
import com.soundly.feature.home.isMyPlaylistsShelf
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val LIBRARY_TITLE_PREFIX_REGEX = Regex("(?i)^(De tu biblioteca|From your library|En tu biblioteca|Tu biblioteca|Canciones de tu biblioteca)[\\s:\\-·•—–|]*")
private val ARTIST_SONG_TILTS = listOf(-11f, 4f, 10f)
private val ARTIST_SONG_LIFTS = listOf(18.dp, 0.dp, 28.dp)
private val PLAYLIST_SONG_TILTS = floatArrayOf(-8f, 5f, -6f, 8f)
private val PLAYLIST_SONG_LIFTS = listOf(14.dp, 0.dp, 16.dp, 4.dp)

@Composable
fun CloudArtistCardWithSongs(
    artistItem: CloudHomeItem,
    onArtistClick: (String, String, String, String) -> Unit,
    onSongClick: (CloudHomeItem) -> Unit,
    onFetchArtistSongs: suspend (String, String, String) -> List<CloudSong>,
    onPlayArtistSongs: (List<CloudSong>, Boolean) -> Unit = { _, _ -> },
    transitionKey: String? = null,
    initialSongs: List<CloudSong> = emptyList()
) {
    var artistSongs by remember(artistItem.id) { mutableStateOf(initialSongs) }
    val surfaceVariantColor = MaterialTheme.colorScheme.surfaceContainerLow
    val artistAvatarUrl = artistItem.thumbnailUrl.ifEmpty { null }
    var dominantColor by remember(artistAvatarUrl, surfaceVariantColor) {
        mutableStateOf(
            artistAvatarUrl?.let { CloudPaletteColorCache.get(it) } ?: surfaceVariantColor
        )
    }
    val scope = rememberCoroutineScope()
    val artistKey = rememberScopedContainerKey(transitionKey, "cloud-artist-card-${artistItem.id}")

    LaunchedEffect(artistItem.id) {
        if (artistSongs.isNotEmpty()) return@LaunchedEffect
        // Espera para evitar disparos HTTP en flings rápidos por el feed.
        delay(260L)
        try {
            artistSongs = onFetchArtistSongs(artistItem.id, artistItem.title, artistItem.thumbnailUrl)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            android.util.Log.e("CloudArtistCard", "Error loading artist top songs: ${e.message}")
        }
    }

    val imageRequest = rememberBackdropRequest(artistAvatarUrl)
    val stableAvatarRequest = rememberStableCoverRequest(
        model = artistAvatarUrl ?: R.drawable.carga,
        containerKey = artistKey,
        targetSizePx = 280
    )
    val hasAvatarCache = hasCachedCover(artistAvatarUrl ?: R.drawable.carga, artistKey)

    val baseColor = if (dominantColor == surfaceVariantColor) MaterialTheme.colorScheme.primary else dominantColor
    val gradientBrush = remember(baseColor) {
        Brush.linearGradient(
            colors = listOf(
                baseColor.copy(alpha = 0.90f),
                baseColor.copy(alpha = 0.55f),
                Color.Black.copy(alpha = 0.72f)
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }
    val cardShape = CARD_SHAPE_32
    val artistShape = ARTIST_SHAPE_28
    val topSongs = remember(artistSongs) { artistSongs.take(3) }

    val artistCardAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(32.dp)) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(artistCardAnchor.modifier)
            .clip(cardShape)
            .mediaItemClickable(artistItem, anchor = artistCardAnchor, onClick = {
                markContainerTransformTap(artistKey, artistAvatarUrl)
                onArtistClick(artistItem.id, artistItem.title, artistItem.thumbnailUrl, artistItem.videoUrl)
            }),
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
                model = imageRequest,
                alignment = Alignment.TopCenter,
                zoomOrigin = TransformOrigin(0.42f, 0f),
                zoom = 2.15f,
                tint = gradientBrush,
                onBitmap = { bitmap ->
                    val cached = artistAvatarUrl?.let { CloudPaletteColorCache.get(it) }
                    if (cached != null) {
                        dominantColor = cached
                    } else {
                        scope.launch {
                            extractVibrantColorCached(artistAvatarUrl, bitmap)?.let { color ->
                                dominantColor = color
                            }
                        }
                    }
                }
            )

            Column(
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    var isAvatarLoading by remember(stableAvatarRequest) {
                        mutableStateOf(!hasAvatarCache && artistAvatarUrl != null)
                    }
                    Box(
                        modifier = Modifier
                            .size(108.dp)
                            .containerTransformSource(
                                key = artistKey,
                                cornerRadius = 28.dp,
                                coverModel = artistAvatarUrl
                            )
                            .clip(artistShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        val fallbackPainter = rememberCargaPainter()
                        AsyncImage(
                            model = stableAvatarRequest,
                            contentDescription = artistItem.title,
                            placeholder = if (hasAvatarCache) null else fallbackPainter,
                            error = fallbackPainter,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            onLoading = { if (!hasAvatarCache && artistAvatarUrl != null) isAvatarLoading = true },
                            onError = { isAvatarLoading = false },
                            onSuccess = { state ->
                                isAvatarLoading = false
                                recordContainerCacheKey(artistKey, state.result.memoryCacheKey, artistAvatarUrl)
                            }
                        )
                        ShimmerItemOverlay(
                            visible = isAvatarLoading,
                            shape = artistShape,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = artistItem.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            ),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = artistItem.subtitle.ifEmpty { "Artista" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.74f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .graphicsLayer { alpha = if (artistSongs.isEmpty()) 0.4f else 1f },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .clickable(enabled = artistSongs.isNotEmpty()) {
                                        onPlayArtistSongs(artistSongs, false)
                                    }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Play",
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable(enabled = artistSongs.isNotEmpty()) {
                                        onPlayArtistSongs(artistSongs, true)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = "Aleatorio",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (topSongs.isNotEmpty()) {
                    Text(
                        text = "Top canciones",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        topSongs.forEachIndexed { index, song ->
                            val coverShape = TILTED_COVER_SHAPE_22
                            val cloudSongItem = remember(song) {
                                CloudHomeItem(
                                    id = song.id,
                                    title = song.title,
                                    subtitle = song.artist,
                                    thumbnailUrl = song.thumbnailUrl,
                                    type = ResultType.SONG,
                                    videoUrl = song.videoUrl
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Spacer(Modifier.height(ARTIST_SONG_LIFTS[index]))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .graphicsLayer {
                                            rotationZ = ARTIST_SONG_TILTS[index]
                                            shape = coverShape
                                            clip = true
                                            shadowElevation = 10.dp.toPx()
                                        }
                                        .mediaItemClickable(cloudSongItem, onClick = remember(cloudSongItem, onSongClick) {
                                            { onSongClick(cloudSongItem) }
                                        })
                                ) {
                                    val songCoverRequest = rememberStableCoverRequest(
                                        model = song.thumbnailUrl.ifEmpty { R.drawable.carga },
                                        targetSizePx = 220
                                    )
                                    val songHasCache = songCoverRequest.placeholderMemoryCacheKey != null
                                    var isSongLoading by remember(songCoverRequest) {
                                        mutableStateOf(!songHasCache && song.thumbnailUrl.isNotEmpty())
                                    }
                                    AsyncImage(
                                        model = songCoverRequest,
                                        contentDescription = song.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        onLoading = { if (!songHasCache && song.thumbnailUrl.isNotEmpty()) isSongLoading = true },
                                        onError = { isSongLoading = false },
                                        onSuccess = { state ->
                                            isSongLoading = false
                                            if (song.thumbnailUrl.isNotEmpty()) {
                                                recordCoverModelCacheKey(song.thumbnailUrl, state.result.memoryCacheKey)
                                            }
                                        }
                                    )
                                    ShimmerItemOverlay(
                                        visible = isSongLoading,
                                        shape = coverShape,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    TiltedCoverFade()
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            ),
                                            color = Color.White,
                                            maxLines = 2,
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
}

internal fun extractArtistFromLibraryTitle(title: String, fallback: String): String {
    val clean = title.replace(LIBRARY_TITLE_PREFIX_REGEX, "").trim()
    return if (clean.isNotBlank()) clean else fallback
}

@Composable
fun CloudLibrarySection(
    section: CloudHomeSection,
    viewModel: HomeViewModel,
    onItemClick: (CloudHomeItem) -> Unit,
    onSongClick: (CloudHomeItem) -> Unit = onItemClick,
    onArtistClick: ((String, String, String, String) -> Unit)? = null,
    onPlaySongs: ((List<CloudSong>, Boolean) -> Unit)? = null,
    homePlaylists: ImmutableList<Playlist> = persistentListOf(),
    renderPlaylistShelf: (@Composable (CloudHomeSection) -> Unit)? = null,
) {
    if (section.items.isEmpty()) return

    val playlistItems = remember(section.items) {
        section.items.filter {
            it.type == ResultType.PLAYLIST || it.id.startsWith("VL") ||
                it.id.startsWith("PL") || it.id.startsWith("RDAMPL")
        }.distinctBy { it.id.removePrefix("VL") }
    }

    val hasLibraryTracks = section.isFromLibraryShelf() &&
        section.items.any { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
    if (hasLibraryTracks || (playlistItems.isEmpty() && !section.isMyPlaylistsShelf())) {
        CloudLibraryArtistSongsSection(
            section = section,
            viewModel = viewModel,
            onSongClick = onSongClick,
            onArtistClick = onArtistClick,
            onPlaySongs = onPlaySongs
        )
        return
    }

    val playlistIdsKey = remember(playlistItems) { playlistItems.map { it.id } }
    val initialCachedPreviews = remember(playlistIdsKey, viewModel) {
        buildMap<String, List<CloudSong>> {
            for (item in playlistItems) {
                viewModel.getCachedPlaylistTopSongs(item.id)?.takeIf { it.isNotEmpty() }?.let {
                    put(item.id, it)
                }
            }
        }
    }
    var previews by remember(playlistIdsKey, viewModel) { mutableStateOf(initialCachedPreviews) }
    LaunchedEffect(playlistIdsKey, viewModel) {
        val missing = playlistItems.filter { it.id !in previews }
        if (missing.isEmpty()) return@LaunchedEffect
        delay(220L)
        val gate = Semaphore(2)
        val fetched = coroutineScope {
            missing.map { item ->
                async {
                    gate.withPermit {
                        item.id to viewModel.getPlaylistTopSongs(item.id, item.title, item.subtitle)
                    }
                }
            }.awaitAll()
        }
        val nonEmpty = fetched.filter { it.second.isNotEmpty() }
        if (nonEmpty.isNotEmpty()) {
            previews = previews + nonEmpty
        }
    }
    val visiblePlaylists = remember(playlistItems, previews) {
        playlistItems.filter { it.id in previews }
    }
    if (visiblePlaylists.isEmpty()) return
    if (renderPlaylistShelf != null) {
        renderPlaylistShelf(section.copy(items = visiblePlaylists))
        return
    }

    val playlistRowState = rememberLazyListState()
    val parentPrefix = LocalContainerSectionPrefix.current
    val sectionKeyPrefix = remember(parentPrefix, section.title, section.pageName) {
        val base = "cloud_lib_${section.title.hashCode()}_${section.pageName.hashCode()}"
        if (parentPrefix.isNullOrBlank()) base else "${parentPrefix}_$base"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        )

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = (maxWidth - 72.dp).coerceIn(0.dp, 345.dp)
            LazyRow(
                state = playlistRowState,
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                flingBehavior = rememberSnapFlingBehavior(lazyListState = playlistRowState),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = visiblePlaylists,
                    key = { it.id },
                    contentType = { "cloud_library_playlist_card" }
                ) { item ->
                    Box(modifier = Modifier.width(cardWidth)) {
                        CloudPlaylistCardWithSongs(
                            playlistItem = item,
                            playlistSongs = previews.getValue(item.id),
                            onPlaylistClick = onItemClick,
                            onSongClick = onSongClick,
                            onPlaySongs = onPlaySongs,
                            transitionKey = "${sectionKeyPrefix}_playlist_${item.id}"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudLibraryArtistSongsSection(
    section: CloudHomeSection,
    viewModel: HomeViewModel,
    onSongClick: (CloudHomeItem) -> Unit,
    onArtistClick: ((String, String, String, String) -> Unit)? = null,
    onPlaySongs: ((List<CloudSong>, Boolean) -> Unit)? = null
) {
    val songs = remember(section.items) {
        section.items.filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }.distinctBy { it.id }
    }
    if (songs.isEmpty()) return

    val configuration = LocalConfiguration.current
    val parentPrefix = LocalContainerSectionPrefix.current
    val sectionKeyPrefix = remember(parentPrefix, section.title, section.pageName) {
        val base = "cloud_lib_art_${section.title.hashCode()}_${section.pageName.hashCode()}"
        if (parentPrefix.isNullOrBlank()) base else "${parentPrefix}_$base"
    }

    // Extraer artista del título si existe (ej. "De tu biblioteca Olivia Rodrigo" -> "Olivia Rodrigo")
    val titleArtist = extractArtistFromLibraryTitle(section.title, "")

    // Agrupar las canciones si vienen de un solo artista o de varios
    val artistGroups = remember(songs, titleArtist) {
        if (titleArtist.isNotBlank()) {
            listOf(titleArtist to songs)
        } else {
            songs.groupBy { it.subtitle }.toList()
        }
    }
    val onFetchArtist = remember(viewModel) { viewModel::getLibraryArtist }
    val getCachedArtist = remember(viewModel) { viewModel::getCachedLibraryArtist }

    val isSingleGroup = artistGroups.size == 1
    val cardWidth = (configuration.screenWidthDp.dp - 76.dp).coerceIn(285.dp, 350.dp)
    val artistRowState = rememberLazyListState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        if (isSingleGroup) {
            val (artistName, groupSongs) = artistGroups.first()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            ) {
                CloudLibraryArtistCard(
                    artistName = artistName,
                    songs = groupSongs,
                    onSongClick = onSongClick,
                    onArtistClick = onArtistClick,
                    onPlaySongs = onPlaySongs,
                    onFetchArtist = onFetchArtist,
                    initialArtist = remember(artistName, getCachedArtist) { getCachedArtist(artistName) },
                    transitionKey = "${sectionKeyPrefix}_single"
                )
            }
        } else {
            LazyRow(
                state = artistRowState,
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                flingBehavior = rememberSnapFlingBehavior(lazyListState = artistRowState),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = artistGroups,
                    key = { index, (name, _) -> "${name}_$index" },
                    contentType = { _, _ -> "cloud_library_artist_card" }
                ) { index, (artistName, groupSongs) ->
                    val cardKey = "${sectionKeyPrefix}_art_${artistName.hashCode()}_$index"
                    Box(modifier = Modifier.width(cardWidth)) {
                        CloudLibraryArtistCard(
                            artistName = artistName,
                            songs = groupSongs,
                            onSongClick = onSongClick,
                            onArtistClick = onArtistClick,
                            onPlaySongs = onPlaySongs,
                            onFetchArtist = onFetchArtist,
                            initialArtist = remember(artistName, getCachedArtist) { getCachedArtist(artistName) },
                            transitionKey = cardKey
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CloudLibraryArtistCard(
    artistName: String,
    songs: List<CloudHomeItem>,
    onSongClick: (CloudHomeItem) -> Unit,
    onArtistClick: ((String, String, String, String) -> Unit)? = null,
    onPlaySongs: ((List<CloudSong>, Boolean) -> Unit)? = null,
    onFetchArtist: (suspend (String) -> CloudArtist?)? = null,
    initialArtist: CloudArtist? = null,
    transitionKey: String? = null
) {
    if (songs.isEmpty()) return

    val artist by produceState<CloudArtist?>(initialArtist, artistName, onFetchArtist) {
        if (value != null || artistName.isBlank() || onFetchArtist == null) return@produceState
        // Evitar disparos HTTP durante flings rápidos del feed del Home.
        delay(90L)
        value = onFetchArtist(artistName)
    }
    val fallbackCover = remember(songs) {
        songs.firstNotNullOfOrNull { it.thumbnailUrl.takeIf(String::isNotBlank) }
    }
    val artistCover = artist?.thumbnailUrl?.takeIf(String::isNotBlank)
    val artworkOptions = remember(artistCover, fallbackCover) {
        listOfNotNull(artistCover, fallbackCover)
            .flatMap { listOf(it.artworkAt(720), it) }
            .distinct()
    }
    var artworkIndex by remember(artworkOptions) { mutableIntStateOf(0) }
    val artistPhoto = artworkOptions.getOrNull(artworkIndex)
    val artworkUri = remember(artistPhoto) { artistPhoto?.let(Uri::parse) }
    val backdrop = rememberArtworkMesh(artworkUri)
    val artistKey = rememberScopedContainerKey(transitionKey, "cloud-lib-artist-${artistName.hashCode()}")
    val cover = artistPhoto ?: R.drawable.carga
    val imageRequest = rememberStableCoverRequest(model = cover, containerKey = artistKey, targetSizePx = 720)
    val cachedCover = imageRequest.placeholderMemoryCacheKey != null || hasCachedCover(cover, artistKey)
    val fallbackPainter = rememberCargaPainter()
    val background = Color(0xFF18181E)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val artistItem = remember(artist, artistName, artistPhoto) {
        CloudHomeItem(
            id = artist?.id ?: "artist_${artistName.hashCode()}",
            title = artistName,
            subtitle = "",
            thumbnailUrl = artistPhoto.orEmpty(),
            type = ResultType.ARTIST
        )
    }
    val cloudSongs = remember(songs, artistName) {
        songs.map { item ->
            CloudSong(
                id = item.id,
                title = item.title,
                artist = item.subtitle.ifBlank { artistName },
                album = "",
                duration = "",
                thumbnailUrl = item.thumbnailUrl,
                streamUrl = null,
                videoUrl = item.videoUrl,
                isExplicit = item.isExplicit
            )
        }
    }

    BoxWithConstraints(
        Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(CARD_SHAPE_32)
    ) {
        val portraitHeight = maxWidth / 1.58f
        val stackOverlap = (portraitHeight * 0.33f).coerceAtMost(78.dp)
        ArtworkMeshBackdrop(
            mesh = backdrop,
            seam = 0.dp,
            fallback = background,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = 1.6f
                    scaleY = 1.6f
                },
            scrim = SolidColor(Color.Transparent)
        )
        Column(verticalArrangement = Arrangement.spacedBy(-stackOverlap)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(portraitHeight)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(0.84f)
                        .fillMaxHeight()
                        .containerTransformSource(
                            key = artistKey,
                            coverModel = artistPhoto
                        )
                        .mediaItemClickable(
                            artistItem,
                            enabled = onArtistClick != null && artistName.isNotBlank(),
                            onClick = {
                                markContainerTransformTap(artistKey, artistPhoto)
                                onArtistClick?.invoke(artistItem.id, artistName, artistPhoto.orEmpty(), artist?.url.orEmpty())
                            }
                        )
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithCache {
                            val horizontalFade = Brush.horizontalGradient(
                                0.43f to Color.Black,
                                0.68f to Color.Black.copy(alpha = 0.76f),
                                0.88f to Color.Black.copy(alpha = 0.22f),
                                1f to Color.Transparent,
                                startX = if (isRtl) size.width else 0f,
                                endX = if (isRtl) 0f else size.width
                            )
                            val verticalFade = Brush.verticalGradient(
                                0.47f to Color.Black,
                                0.70f to Color.Black.copy(alpha = 0.75f),
                                0.87f to Color.Black.copy(alpha = 0.19f),
                                1f to Color.Transparent,
                                endY = size.height
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(horizontalFade, blendMode = BlendMode.DstIn)
                                drawRect(verticalFade, blendMode = BlendMode.DstIn)
                            }
                        }
                ) {
                    var loading by remember(imageRequest) { mutableStateOf(!cachedCover && artistPhoto != null) }
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = artistName.takeIf { it.isNotBlank() },
                        placeholder = if (cachedCover) null else fallbackPainter,
                        error = fallbackPainter,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        onLoading = { loading = !cachedCover && artistPhoto != null },
                        onError = {
                            loading = false
                            if (artistPhoto != null && artworkOptions.getOrNull(artworkIndex) == artistPhoto) {
                                artworkIndex++
                            }
                        },
                        onSuccess = {
                            loading = false
                            recordContainerCacheKey(artistKey, it.result.memoryCacheKey, artistPhoto)
                        }
                    )
                    ShimmerItemOverlay(visible = loading, shape = RectangleShape, modifier = Modifier.fillMaxSize())
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.58f)
                        .padding(start = 18.dp, top = 24.dp, end = 18.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_from_library),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                    if (artistName.isNotBlank()) {
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val immutableSongs = remember(songs) { songs.toImmutableList() }
            key(artistName) {
                CloudLibrarySongStack(
                    songs = immutableSongs,
                    overlap = stackOverlap,
                    onSongClick = onSongClick,
                    playbackControls = if (onPlaySongs != null) {
                        {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Button(
                                    onClick = { onPlaySongs(cloudSongs, false) },
                                    modifier = Modifier.height(48.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = background
                                    )
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play")
                                }
                                FilledIconButton(
                                    onClick = { onPlaySongs(cloudSongs, true) },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = Color.White.copy(alpha = 0.16f),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = stringResource(R.string.cd_shuffle))
                                }
                            }
                        }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun CloudLibrarySongStack(
    songs: ImmutableList<CloudHomeItem>,
    overlap: Dp,
    onSongClick: (CloudHomeItem) -> Unit,
    playbackControls: (@Composable () -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val expansion = remember { Animatable(0f) }
    val isCarousel = expanded && expansion.value == 1f
    val canOpen = !expanded && expansion.value < 1f

    LaunchedEffect(expanded) {
        // Bring the original covers back into view before folding them into the pile.
        if (!expanded && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
            listState.animateScrollToItem(0)
        }
        expansion.animateTo(
            targetValue = if (expanded) 1f else 0f,
            animationSpec = tween(if (expanded) 440 else 360, easing = FastOutSlowInEasing)
        )
    }

    val openLabel = stringResource(R.string.home_expand_library_songs)
    val stackCount = songs.size.coerceAtMost(3)
    val startPadding = 18.dp
    val spacing = 10.dp
    val stackSpacing = 16.dp
    val textStyle = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val titleHeight = remember(textMeasurer, textStyle, density) {
        val line = textMeasurer.measure(text = "Ag", style = textStyle, maxLines = 1)
        with(density) { line.size.height.toDp() }
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val backThreshold = with(density) { 72.dp.toPx() }
    val maxBackPull = with(density) { 116.dp.toPx() }
    var backPull by remember { mutableFloatStateOf(0f) }
    var draggingCarousel by remember { mutableStateOf(false) }
    val pullingBack by remember { derivedStateOf { backPull > 0f } }
    val backArmed by remember(backThreshold) { derivedStateOf { backPull >= backThreshold } }
    val backEnabled by rememberUpdatedState(isCarousel)
    val backOffset = animateFloatAsState(
        targetValue = backPull * 0.46f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "library back pull"
    )
    val backScroll = remember(listState, direction, maxBackPull) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!backEnabled || source != NestedScrollSource.UserInput || available.x * direction >= 0f) {
                    return Offset.Zero
                }
                val released = minOf(backPull, -available.x * direction)
                backPull -= released
                return Offset(-released * direction, 0f)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val beyondStart = available.x * direction
                if (!backEnabled || !draggingCarousel || source != NestedScrollSource.UserInput ||
                    beyondStart <= 0f || listState.canScrollBackward
                ) {
                    return Offset.Zero
                }
                backPull = (backPull + beyondStart).coerceAtMost(maxBackPull)
                return Offset(available.x, 0f)
            }
        }
    }

    LaunchedEffect(listState, backThreshold) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> draggingCarousel = true
                is DragInteraction.Stop -> {
                    if (backEnabled && backPull >= backThreshold) expanded = false
                    backPull = 0f
                    draggingCarousel = false
                }
                is DragInteraction.Cancel -> {
                    backPull = 0f
                    draggingCarousel = false
                }
                else -> Unit
            }
        }
    }
    LaunchedEffect(isCarousel, listState.isScrollInProgress, draggingCarousel) {
        if (isCarousel && !listState.isScrollInProgress && !draggingCarousel) {
            delay(3_000)
            expanded = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val coverSize = (maxWidth * 0.33f).coerceAtMost(130.dp)
        val pileHeight = maxOf(124.dp, coverSize + 24.dp)
        val collapsedHeight = pileHeight + overlap * 0.35f
        val rowTop = overlap + if (playbackControls != null) 54.dp else 10.dp
        val expandedHeight = rowTop + coverSize + titleHeight + 25.dp
        val stackWidth = coverSize + stackSpacing * (stackCount - 1)
        val stackStart = maxWidth - stackWidth - 22.dp

        Box(
            Modifier
                .fillMaxWidth()
                .height(collapsedHeight + (expandedHeight - collapsedHeight) * expansion.value)
        ) {
            // La LazyRow solo dibuja las portadas apiladas cuando ya está expandida (carrusel activo).
            // Mientras está apilada o animándose, las dibujamos fuera de la LazyRow para evitar que
            // el recorte horizontal del viewport corte la última portada rotada.
            LazyRow(
                state = listState,
                userScrollEnabled = isCarousel,
                overscrollEffect = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .graphicsLayer {
                        translationX = backOffset.value * direction
                        translationY = rowTop.toPx() * expansion.value
                    }
                    .nestedScroll(backScroll)
                    .then(if (isCarousel) Modifier else Modifier.clearAndSetSemantics {}),
                contentPadding = PaddingValues(horizontal = startPadding),
                horizontalArrangement = Arrangement.spacedBy(spacing)
            ) {
                itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> "library_song" }) { index, song ->
                    val inStack = index < stackCount
                    LibraryStackSongTile(
                        song = song,
                        coverSize = coverSize,
                        textStyle = textStyle,
                        shadowAlpha = if (isCarousel) 0f else 1f - expansion.value,
                        titleAlpha = ((expansion.value - 0.55f) / 0.45f).coerceIn(0f, 1f),
                        enabled = isCarousel,
                        onClick = { onSongClick(song) },
                        modifier = Modifier
                            .width(coverSize)
                            .graphicsLayer {
                                val progress = expansion.value
                                val folded = 1f - progress
                                alpha = when {
                                    isCarousel -> 1f
                                    inStack -> 0f
                                    else -> ((progress - 0.42f) / 0.58f).coerceIn(0f, 1f)
                                }
                                if (!inStack) {
                                    translationX = 24.dp.toPx() * direction * folded
                                }
                            },
                    )
                }
            }

            if (!isCarousel) {
                for (index in (stackCount - 1) downTo 0) {
                    val song = songs[index]
                    key(song.id) {
                        val rowStart = startPadding + (coverSize + spacing) * index
                        val packedStart = stackStart + stackSpacing * index
                        val packedTop = (pileHeight - coverSize) / 2 + (8 - index * 8).dp
                        val tilt = if (index == 0) -7f else 4f + (index - 1) * 7f
                        LibraryStackSongTile(
                            song = song,
                            coverSize = coverSize,
                            textStyle = textStyle,
                            shadowAlpha = 1f - expansion.value,
                            titleAlpha = ((expansion.value - 0.55f) / 0.45f).coerceIn(0f, 1f),
                            enabled = false,
                            onClick = {},
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .width(coverSize)
                                .graphicsLayer {
                                    val progress = expansion.value
                                    val folded = 1f - progress
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    val scale = 1f - folded * (0.05f + index * 0.065f)
                                    scaleX = scale
                                    scaleY = scale
                                    rotationZ = tilt * direction * folded
                                    val xDp = lerpFloat(packedStart.value, rowStart.value, progress).dp
                                    translationX = xDp.toPx() * direction
                                    translationY = lerpFloat(packedTop.value, rowTop.value, progress).dp.toPx()
                                },
                        )
                    }
                }
            }

            if (isCarousel && pullingBack) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = 8.dp, y = rowTop + (coverSize - 36.dp) / 2)
                        .size(36.dp)
                        .graphicsLayer {
                            val progress = (backOffset.value / (backThreshold * 0.46f)).coerceIn(0f, 1f)
                            alpha = progress
                            scaleX = 0.75f + progress * 0.25f
                            scaleY = scaleX
                            translationX = (progress - 1f) * 14.dp.toPx() * direction
                        }
                        .clip(CircleShape)
                        .background(if (backArmed) Color.White else Color(0xFF383840)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = if (backArmed) Color(0xFF18181E) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (canOpen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(stackWidth + 26.dp)
                        .height(pileHeight)
                        .clip(MINI_COVER_SHAPE_16)
                        .clickable(role = Role.Button) { expanded = true }
                        .semantics { contentDescription = openLabel }
                )
            }

            if (playbackControls != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = startPadding)
                        .graphicsLayer {
                            translationY = lerpFloat(
                                (collapsedHeight - 58.dp).toPx(),
                                overlap.toPx(),
                                expansion.value
                            )
                        }
                ) {
                    playbackControls()
                }
            }
        }
    }
}

@Composable
private fun LibraryStackSongTile(
    song: CloudHomeItem,
    coverSize: Dp,
    textStyle: androidx.compose.ui.text.TextStyle,
    shadowAlpha: Float,
    titleAlpha: Float,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = if (enabled) {
            modifier.mediaItemClickable(song, enabled = true, onClick = onClick)
        } else {
            modifier
        }
    ) {
        val artwork = rememberStableCoverRequest(
            model = song.thumbnailUrl.ifBlank { R.drawable.carga },
            targetSizePx = 320
        )
        val artworkHasCache = artwork.placeholderMemoryCacheKey != null
        val stackFallback = rememberCargaPainter()
        AsyncImage(
            model = artwork,
            contentDescription = null,
            placeholder = if (artworkHasCache) null else stackFallback,
            error = stackFallback,
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                if (song.thumbnailUrl.isNotBlank()) {
                    recordCoverModelCacheKey(song.thumbnailUrl, state.result.memoryCacheKey)
                }
            },
            modifier = Modifier
                .size(coverSize)
                .graphicsLayer {
                    shape = MINI_COVER_SHAPE_16
                    clip = true
                    shadowElevation = 7.dp.toPx() * shadowAlpha
                }
                .background(Color(0xFF35353F))
        )
        Text(
            text = song.title,
            style = textStyle,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .graphicsLayer { alpha = titleAlpha }
                .padding(top = 8.dp)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun CloudLibraryArtistCardPreview() {
    SoundlyPreviewTheme(darkTheme = true) {
        Box(modifier = Modifier.padding(16.dp)) {
            CloudLibraryArtistCard(
                artistName = "Olivia Rodrigo",
                songs = listOf(
                    CloudHomeItem("1", "vampire", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("2", "bad idea right?", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("3", "drivers license", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("4", "deja vu", "Olivia Rodrigo", "", ResultType.SONG)
                ),
                onSongClick = {}
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFAFAFA)
@Composable
fun CloudLibraryArtistCardLightPreview() {
    SoundlyPreviewTheme(darkTheme = false) {
        Box(modifier = Modifier.padding(16.dp)) {
            CloudLibraryArtistCard(
                artistName = "Olivia Rodrigo",
                songs = listOf(
                    CloudHomeItem("1", "vampire", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("2", "bad idea right?", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("3", "drivers license", "Olivia Rodrigo", "", ResultType.SONG),
                    CloudHomeItem("4", "deja vu", "Olivia Rodrigo", "", ResultType.SONG)
                ),
                onSongClick = {}
            )
        }
    }
}

@Composable
fun CloudPlaylistCardWithSongs(
    playlistItem: CloudHomeItem,
    playlistSongs: List<CloudSong>,
    onPlaylistClick: (CloudHomeItem) -> Unit,
    onSongClick: (CloudHomeItem) -> Unit,
    onPlaySongs: ((List<CloudSong>, Boolean) -> Unit)? = null,
    transitionKey: String? = null
) {
    if (playlistSongs.isEmpty()) return

    val isInspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()
    val playlistKey = rememberScopedContainerKey(transitionKey, "cloud-playlist-card-${playlistItem.id}")
    val playlistCoverUrl = playlistItem.thumbnailUrl.ifEmpty { null }
    var dominantColor by remember(playlistCoverUrl, playlistItem.title) {
        mutableStateOf(
            playlistCoverUrl?.let { CloudPaletteColorCache.get(it) }
                ?: if (isInspection && playlistCoverUrl == null) previewAccentColorForTitle(playlistItem.title) else Color.Transparent
        )
    }

    val stableCoverRequest = rememberStableCoverRequest(
        model = playlistCoverUrl ?: R.drawable.carga,
        containerKey = playlistKey,
        targetSizePx = 300
    )
    val hasCoverCache = hasCachedCover(playlistCoverUrl ?: R.drawable.carga, playlistKey)

    val palette = rememberSoundlyShowcasePalette(
        accentColor = dominantColor.takeIf { it != Color.Transparent },
        focusFraction = 0.90f
    )
    val halfBorderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            midStop = 0.30f,
            fadeStop = 0.54f
        )
    }

    val cardShape = CARD_SHAPE_32
    val coverShape = COVER_SHAPE_24
    val topSongs = remember(playlistSongs) { playlistSongs.take(4) }

    val playlistCardAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(32.dp)) }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(playlistCardAnchor.modifier)
            .clip(cardShape)
            .border(1.dp, halfBorderBrush, cardShape)
            .mediaItemClickable(playlistItem, anchor = playlistCardAnchor, onClick = {
                markContainerTransformTap(playlistKey, playlistCoverUrl)
                onPlaylistClick(playlistItem)
            }),
        color = palette.cardBackground,
        shape = cardShape
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val center = Offset(size.width * 0.2f, 70.dp.toPx())
                    val glowRadius = 240.dp.toPx()
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(palette.accentGlow, Color.Transparent),
                        center = center,
                        radius = glowRadius
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = glowBrush,
                            radius = glowRadius,
                            center = center
                        )
                    }
                }
        ) {
            Column(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    var isCoverLoading by remember(stableCoverRequest) {
                        mutableStateOf(!hasCoverCache && playlistCoverUrl != null)
                    }
                    val fallbackPainter = rememberCargaPainter()
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .containerTransformSource(
                                key = playlistKey,
                                cornerRadius = 24.dp,
                                coverModel = playlistCoverUrl
                            )
                            .clip(coverShape)
                            .background(palette.coverPlaceholderBg)
                    ) {
                        AsyncImage(
                            model = stableCoverRequest,
                            contentDescription = playlistItem.title,
                            placeholder = if (hasCoverCache) null else fallbackPainter,
                            error = fallbackPainter,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            onLoading = { if (!hasCoverCache && playlistCoverUrl != null) isCoverLoading = true },
                            onError = { isCoverLoading = false },
                            onSuccess = { state ->
                                isCoverLoading = false
                                recordContainerCacheKey(playlistKey, state.result.memoryCacheKey, playlistCoverUrl)
                                val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                                if (bmp != null) {
                                    scope.launch {
                                        extractVibrantColorCached(playlistCoverUrl, bmp)?.let { color ->
                                            dominantColor = color
                                        }
                                    }
                                }
                            }
                        )
                        ShimmerItemOverlay(
                            visible = isCoverLoading,
                            shape = coverShape,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = playlistItem.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp
                            ),
                            color = palette.titleColor,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = playlistItem.subtitle.ifEmpty { "Playlist" },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.playButtonBackground)
                                    .clickable(enabled = onPlaySongs != null) {
                                        onPlaySongs?.invoke(playlistSongs, false)
                                    }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = palette.playButtonContent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Play",
                                    color = palette.playButtonContent,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.badgeBackground)
                                    .border(1.dp, palette.cardBorderMid, CircleShape)
                                    .clickable(enabled = onPlaySongs != null) {
                                        onPlaySongs?.invoke(playlistSongs, true)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = "Aleatorio",
                                    tint = palette.badgeContent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val spacing = 10.dp
                    val songWidth = (maxWidth - spacing * 3).coerceAtLeast(0.dp) / 4
                    Row(
                        modifier = Modifier.fillMaxWidth().height(songWidth + 24.dp).padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                    ) {
                        topSongs.forEachIndexed { index, song ->
                            PlaylistTiltedSongCover(
                                song = song,
                                tilt = PLAYLIST_SONG_TILTS[index],
                                lift = PLAYLIST_SONG_LIFTS[index],
                                modifier = Modifier.width(songWidth),
                                onSongClick = onSongClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTiltedSongCover(
    song: CloudSong,
    tilt: Float,
    lift: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    onSongClick: (CloudHomeItem) -> Unit
) {
    val coverShape = remember(cornerRadius) {
        if (cornerRadius == 18.dp) TILTED_TILE_SHAPE_18 else RoundedCornerShape(cornerRadius)
    }
    val cloudSongItem = remember(song) {
        CloudHomeItem(
            id = song.id,
            title = song.title,
            subtitle = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            type = ResultType.SONG,
            videoUrl = song.videoUrl
        )
    }
    Column(modifier = modifier) {
        if (lift > 0.dp) {
            Spacer(Modifier.height(lift))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    rotationZ = tilt
                    shape = coverShape
                    clip = true
                    shadowElevation = 10.dp.toPx()
                }
                .background(Color.White.copy(alpha = 0.08f))
                .mediaItemClickable(cloudSongItem, onClick = remember(cloudSongItem, onSongClick) {
                    { onSongClick(cloudSongItem) }
                })
        ) {
            val coverRequest = rememberStableCoverRequest(
                model = song.thumbnailUrl.ifEmpty { R.drawable.carga },
                targetSizePx = 220
            )
            val coverHasCache = coverRequest.placeholderMemoryCacheKey != null
            var isCoverLoading by remember(coverRequest) {
                mutableStateOf(!coverHasCache && song.thumbnailUrl.isNotEmpty())
            }
            AsyncImage(
                model = coverRequest,
                contentDescription = song.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onLoading = { if (!coverHasCache && song.thumbnailUrl.isNotEmpty()) isCoverLoading = true },
                onError = { isCoverLoading = false },
                onSuccess = { state ->
                    isCoverLoading = false
                    if (song.thumbnailUrl.isNotEmpty()) {
                        recordCoverModelCacheKey(song.thumbnailUrl, state.result.memoryCacheKey)
                    }
                }
            )
            ShimmerItemOverlay(
                visible = isCoverLoading,
                shape = coverShape,
                modifier = Modifier.fillMaxSize()
            )
            TiltedCoverFade()
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 7.dp, vertical = 8.dp)
            ) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        lineHeight = 13.sp
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun CloudLibraryPlaylistCardPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(modifier = Modifier.padding(16.dp)) {
            CloudPlaylistCardWithSongs(
                playlistItem = CloudHomeItem(
                    id = "VLPLtest",
                    title = "Mis Favoritas del Momento",
                    subtitle = "Playlist • 24 canciones",
                    thumbnailUrl = "",
                    type = ResultType.PLAYLIST
                ),
                onPlaylistClick = {},
                onSongClick = {},
                playlistSongs = listOf(
                    CloudSong(
                        id = "1",
                        title = "Canción Uno",
                        artist = "Artista A",
                        album = "Álbum",
                        duration = "3:30",
                        thumbnailUrl = "",
                        streamUrl = null,
                        videoUrl = ""
                    ),
                    CloudSong(
                        id = "2",
                        title = "Canción Dos",
                        artist = "Artista B",
                        album = "Álbum",
                        duration = "3:45",
                        thumbnailUrl = "",
                        streamUrl = null,
                        videoUrl = ""
                    ),
                    CloudSong(
                        id = "3",
                        title = "Canción Tres",
                        artist = "Artista C",
                        album = "Álbum",
                        duration = "2:50",
                        thumbnailUrl = "",
                        streamUrl = null,
                        videoUrl = ""
                    ),
                    CloudSong(
                        id = "4",
                        title = "Canción Cuatro",
                        artist = "Artista D",
                        album = "Álbum",
                        duration = "4:10",
                        thumbnailUrl = "",
                        streamUrl = null,
                        videoUrl = ""
                    )
                )
            )
        }
    }
}
