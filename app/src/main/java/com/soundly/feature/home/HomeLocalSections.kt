package com.soundly.feature.home

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.ALBUM_ART_BASE_URI
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.HomeAlbumCarouselItem
import com.soundly.ui.componentes.HomeCloudUserPlaylistsGrid
import com.soundly.ui.componentes.SoundlyMultiBrowseCarousel
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.HomeItemArtistaList
import com.soundly.ui.componentes.listas.HomeItemCancion
import com.soundly.ui.componentes.listas.HomeItemCreatePlaylist
import com.soundly.ui.componentes.listas.ItemCancion
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.componentes.rememberSoundlyCarouselState
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.collections.immutable.ImmutableList
import java.util.Calendar
import java.util.Locale

private val SongCardShape = RoundedCornerShape(24.dp)
private val RecapBannerShape = RoundedCornerShape(32.dp)
private val RecapButtonShape = RoundedCornerShape(16.dp)
private val RecapCompactCardShape = RoundedCornerShape(22.dp)
private val SquareMediaCardShape = RoundedCornerShape(18.dp)
private val LocalLeadCardShape = RoundedCornerShape(22.dp)
private val LocalLeadCoverShape = RoundedCornerShape(14.dp)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeSongCard(
    song: Song,
    artUri: Uri,
    onClick: () -> Unit,
    onMenuAt: ((Rect?) -> Unit)? = null,
) {
    val imageRequest = rememberStableCoverRequest(
        model = artUri,
        targetSizePx = 280
    )
    val alreadyCached = imageRequest.placeholderMemoryCacheKey != null
    var isImageLoading by remember(artUri, alreadyCached) { mutableStateOf(!alreadyCached) }

    Column(
        modifier = Modifier
            .width(160.dp)
            .mediaItemClickable(
                item = song,
                onClick = onClick,
                onMenuAt = onMenuAt,
            )
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .clip(SongCardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            val fallbackPainter = rememberCargaPainter()
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onLoading = { if (!alreadyCached) isImageLoading = true },
                onSuccess = { state ->
                    isImageLoading = false
                    recordCoverModelCacheKey(artUri, state.result.memoryCacheKey)
                },
                onError = { isImageLoading = false },
                error = fallbackPainter
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = SongCardShape,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(8.dp))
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

@Composable
fun HomeMonthlyRecapBanner(
    songs: ImmutableList<Song>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    transitionKey: String = "home_monthly_recap"
) {
    val context = LocalContext.current
    val monthName = remember {
        val calendar = Calendar.getInstance()
        calendar.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: ""
    }
    val blurRenderEffect = remember {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            android.graphics.RenderEffect.createBlurEffect(
                20f,
                20f,
                android.graphics.Shader.TileMode.CLAMP
            ).asComposeRenderEffect()
        } else {
            null
        }
    }

    val artUris = remember(songs) {
        songs.asSequence()
            .map { it.albumId }
            .distinct()
            .take(4)
            .map { albumId ->
                android.content.ContentUris.withAppendedId(
                    ALBUM_ART_BASE_URI,
                    albumId
                )
            }
            .toList()
    }
    val firstArtUri = artUris.firstOrNull()
    val handleBannerClick = remember(transitionKey, firstArtUri, onClick) {
        {
            markContainerTransformTap(transitionKey, firstArtUri)
            onClick()
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(200.dp)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 32.dp,
                coverModel = firstArtUri
            )
            .clickable(onClick = handleBannerClick),
        shape = RecapBannerShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Un solo graphicsLayer con RenderEffect + alpha sobre el Row (1 pase GPU en vez de 4 blurs + 8 capas)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 0.3f
                        renderEffect = blurRenderEffect
                    }
            ) {
                artUris.forEachIndexed { index, uri ->
                    val imageRequest = remember(uri, context) {
                        ImageRequest.Builder(context)
                            .data(uri)
                            .crossfade(true)
                            .size(120)
                            .build()
                    }
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = null,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentScale = ContentScale.Crop,
                        onSuccess = { state ->
                            if (index == 0) {
                                recordContainerCacheKey(transitionKey, state.result.memoryCacheKey)
                            }
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.recap_banner_title, monthName),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = stringResource(R.string.recap_banner_desc, songs.size),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = handleBannerClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RecapButtonShape
                ) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.recap_explore_now))
                }
            }
        }
    }
}

@Composable
internal fun StyledUserPlaylistsSection(
    playlists: ImmutableList<Playlist>,
    style: HomeSectionStyle,
    showHeader: Boolean,
    title: String,
    subtitle: String?,
    onPlaylistClick: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    isCloud: Boolean,
) {
    val prepared = remember(playlists, isCloud) {
        val base = if (isCloud) {
            playlists
        } else {
            playlists
                .filter { it.showOnHome }
                .sortedWith(
                    compareByDescending<Playlist> { it.isAutoGenerated }
                        .thenByDescending { it.updatedAt }
                )
        }
        base.take(4)
    }

    if (isCloud && (style == HomeSectionStyle.DEFAULT || style == HomeSectionStyle.GRID)) {
        HomeCloudUserPlaylistsGrid(
            playlists = playlists,
            onPlaylistClick = onPlaylistClick,
            onCreatePlaylist = onCreatePlaylist,
            modifier = Modifier.padding(top = 12.dp, bottom = 10.dp),
        )
        return
    }

    if (prepared.isEmpty() && playlists.isNotEmpty() && !isCloud) return

    val context = LocalContext.current
    val autoGeneratedArt = remember(context) {
        Uri.parse("android.resource://${context.packageName}/${R.drawable.playlist_favicon}")
    }
    val likedTitle = stringResource(R.string.liked_songs_title)
    val autoGenSubtitle = stringResource(R.string.playlist_auto_generated)
    val songsCountText = stringResource(R.string.songs_count)
    val itemsWithCreate = remember(prepared) {
        if (prepared.size < 4) prepared + null else prepared
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        if (showHeader) {
            HomeSectionTitle(title)
            if (!subtitle.isNullOrBlank()) {
                HomeSectionSubtitle(subtitle)
            } else {
                Spacer(Modifier.height(12.dp))
            }
        }

        when (style) {
            HomeSectionStyle.COMPACT -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(
                        items = itemsWithCreate,
                        key = { it?.id ?: "create_playlist" },
                        contentType = { "home_user_pl_compact" }
                    ) { playlist ->
                        Box(modifier = Modifier.width(184.dp)) {
                            HomeUserPlaylistCardSlot(
                                playlist = playlist,
                                autoGeneratedArt = autoGeneratedArt,
                                likedTitle = likedTitle,
                                autoGenSubtitle = autoGenSubtitle,
                                songsCountText = songsCountText,
                                onPlaylistClick = onPlaylistClick,
                                onCreatePlaylist = onCreatePlaylist,
                            )
                        }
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
                    itemsWithCreate.forEach { playlist ->
                        androidx.compose.runtime.key(playlist?.id ?: "create_playlist") {
                            HomeUserPlaylistCardSlot(
                                playlist = playlist,
                                autoGeneratedArt = autoGeneratedArt,
                                likedTitle = likedTitle,
                                autoGenSubtitle = autoGenSubtitle,
                                songsCountText = songsCountText,
                                onPlaylistClick = onPlaylistClick,
                                onCreatePlaylist = onCreatePlaylist,
                            )
                        }
                    }
                }
            }
            else -> {
                val windowInfo = LocalWindowInfo.current
                val density = LocalDensity.current
                val itemWidth = remember(windowInfo.containerSize, density) {
                    val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
                    (screenWidth - 60.dp) / 2
                }
                val rows = remember(itemsWithCreate) { itemsWithCreate.chunked(2) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { playlist ->
                                androidx.compose.runtime.key(playlist?.id ?: "create_playlist") {
                                    Box(modifier = Modifier.width(itemWidth)) {
                                        HomeUserPlaylistCardSlot(
                                            playlist = playlist,
                                            autoGeneratedArt = autoGeneratedArt,
                                            likedTitle = likedTitle,
                                            autoGenSubtitle = autoGenSubtitle,
                                            songsCountText = songsCountText,
                                            onPlaylistClick = onPlaylistClick,
                                            onCreatePlaylist = onCreatePlaylist,
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.width(itemWidth))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeUserPlaylistCardSlot(
    playlist: Playlist?,
    autoGeneratedArt: Uri,
    likedTitle: String,
    autoGenSubtitle: String,
    songsCountText: String,
    onPlaylistClick: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
) {
    if (playlist != null) {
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
        HomeItemCancion(
            cancion = cancion,
            onClick = remember(playlist.id, onPlaylistClick) { { onPlaylistClick(playlist.id) } },
            actionItem = playlist,
            transitionKey = "home_user_pl_${playlist.id}"
        )
    } else {
        HomeItemCreatePlaylist(onClick = onCreatePlaylist)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StyledDiscoverAlbumsSection(
    albums: ImmutableList<Album>,
    style: HomeSectionStyle,
    title: String,
    subtitle: String?,
    useLegacyDesigns: Boolean,
    viewModel: HomeViewModel,
    onAlbumClick: (Long) -> Unit,
    onPlayAlbum: (Album) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        HomeSectionTitle(title)
        if (!subtitle.isNullOrBlank()) {
            HomeSectionSubtitle(subtitle)
        } else {
            Spacer(Modifier.height(12.dp))
        }

        when (style) {
            HomeSectionStyle.CARDS -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth().height(216.dp)
                ) {
                    itemsIndexed(
                        items = albums,
                        key = { _, album -> "disc_cards_${album.id}" },
                        contentType = { _, _ -> "discover_album_card" }
                    ) { index, album ->
                        val artUri = remember(album.id) { viewModel.getAlbumArtUri(album.id) }
                        val albumWithArt = remember(album, artUri) { album.copy(artworkUri = artUri) }
                        val albumKey = "home_discover_card_${album.id}"
                        val handleOpen = remember(albumKey, artUri, album.id, onAlbumClick) {
                            {
                                markContainerTransformTap(albumKey, artUri)
                                onAlbumClick(album.id)
                            }
                        }
                        val handlePlay = remember(albumKey, artUri, album, onPlayAlbum) {
                            {
                                markContainerTransformTap(albumKey, artUri)
                                onPlayAlbum(album)
                            }
                        }
                        HomeAlbumCarouselItem(
                            album = album,
                            artUri = artUri,
                            viewModel = viewModel,
                            modifier = Modifier
                                .width(200.dp)
                                .fillMaxHeight()
                                .mediaItemClickable(albumWithArt, onClick = handleOpen),
                            onPlayClick = handlePlay,
                            selectedIndex = index,
                            currentIndex = index,
                            transitionKey = albumKey,
                            useLegacyDesign = false
                        )
                    }
                }
            }
            HomeSectionStyle.CAROUSEL -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(albums, key = { "disc_car_${it.id}" }, contentType = { "discover_album_square" }) { album ->
                        val artUri = remember(album.id) { viewModel.getAlbumArtUri(album.id) }
                        val albumKey = "home_discover_sq_${album.id}"
                        LocalSquareAlbumTile(
                            album = album,
                            artUri = artUri,
                            transitionKey = albumKey,
                            modifier = Modifier.width(148.dp),
                            onClick = remember(albumKey, artUri, album.id, onAlbumClick) {
                                {
                                    markContainerTransformTap(albumKey, artUri)
                                    onAlbumClick(album.id)
                                }
                            }
                        )
                    }
                }
            }
            HomeSectionStyle.GRID -> {
                val rows = remember(albums) { albums.take(6).chunked(2) }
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
                            pair.forEach { album ->
                                androidx.compose.runtime.key(album.id) {
                                    val artUri = remember(album.id) { viewModel.getAlbumArtUri(album.id) }
                                    val albumKey = "home_discover_grid_${album.id}"
                                    LocalSquareAlbumTile(
                                        album = album,
                                        artUri = artUri,
                                        transitionKey = albumKey,
                                        modifier = Modifier.weight(1f),
                                        onClick = remember(albumKey, artUri, album.id, onAlbumClick) {
                                            {
                                                markContainerTransformTap(albumKey, artUri)
                                                onAlbumClick(album.id)
                                            }
                                        }
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            else -> {
                val carouselState = rememberSoundlyCarouselState { albums.size }
                Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                    SoundlyMultiBrowseCarousel(
                        state = carouselState,
                        preferredItemWidth = 220.dp,
                        itemSpacing = 10.dp,
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) { index ->
                        val album = albums[index]
                        val artUri = remember(album.id) { viewModel.getAlbumArtUri(album.id) }
                        val albumWithArt = remember(album, artUri) { album.copy(artworkUri = artUri) }
                        val albumKey = "home_discover_album_${album.id}"
                        val handleOpen = remember(albumKey, artUri, album.id, onAlbumClick) {
                            {
                                markContainerTransformTap(albumKey, artUri)
                                onAlbumClick(album.id)
                            }
                        }
                        val handlePlay = remember(albumKey, artUri, album, onPlayAlbum) {
                            {
                                markContainerTransformTap(albumKey, artUri)
                                onPlayAlbum(album)
                            }
                        }
                        HomeAlbumCarouselItem(
                            album = album,
                            artUri = artUri,
                            viewModel = viewModel,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 2.dp)
                                .mediaItemClickable(
                                    albumWithArt,
                                    onClick = handleOpen,
                                ),
                            onPlayClick = handlePlay,
                            selectedIndex = if (isExpanded) index else -1,
                            currentIndex = index,
                            transitionKey = albumKey,
                            useLegacyDesign = useLegacyDesigns
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalSquareAlbumTile(
    album: Album,
    artUri: Uri,
    transitionKey: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val albumWithArt = remember(album, artUri) { album.copy(artworkUri = artUri) }
    val request = rememberStableCoverRequest(model = artUri, containerKey = transitionKey, targetSizePx = 300)
    val hasCache = request.placeholderMemoryCacheKey != null
    val fallbackPainter = rememberCargaPainter()
    Column(
        modifier = modifier
            .clip(SquareMediaCardShape)
            .mediaItemClickable(albumWithArt, onClick = onClick)
    ) {
        AsyncImage(
            model = request,
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            onSuccess = { state ->
                recordContainerCacheKey(transitionKey, state.result.memoryCacheKey, artUri)
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .containerTransformSource(key = transitionKey, cornerRadius = 18.dp, coverModel = artUri)
                .clip(SquareMediaCardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun StyledLocalSongsSection(
    sectionType: HomeSectionType,
    songs: ImmutableList<Song>,
    style: HomeSectionStyle,
    title: String,
    subtitle: String?,
    viewModel: HomeViewModel,
    playbackViewModel: PlaybackViewModel,
    onMenuAt: (Song, Rect?) -> Unit,
) {
    val resolvedStyle = when (style) {
        HomeSectionStyle.DEFAULT -> when (sectionType) {
            HomeSectionType.RECENTLY_PLAYED -> HomeSectionStyle.COMPACT
            HomeSectionType.RECENTLY_ADDED -> HomeSectionStyle.CAROUSEL
            else -> HomeSectionStyle.LIST
        }
        else -> style
    }

    val currentQueue = rememberUpdatedState(songs)

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        HomeSectionTitle(title)
        if (!subtitle.isNullOrBlank()) {
            HomeSectionSubtitle(subtitle)
        } else {
            Spacer(Modifier.height(12.dp))
        }

        when (resolvedStyle) {
            HomeSectionStyle.CAROUSEL -> {
                Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = songs,
                            key = { "${sectionType.name}_car_${it.id}" },
                            contentType = { "home_song_card" }
                        ) { song ->
                            val artUri = remember(song.albumId) { viewModel.getAlbumArtUri(song.albumId) }
                            val onSongClick = remember(song, playbackViewModel) {
                                { playbackViewModel.play(song, currentQueue.value) }
                            }
                            val onSongMenu = remember(song, onMenuAt) {
                                { origin: Rect? -> onMenuAt(song, origin) }
                            }
                            Box(modifier = soundlyAnimateItem()) {
                                HomeSongCard(
                                    song = song,
                                    artUri = artUri,
                                    onClick = onSongClick,
                                    onMenuAt = onSongMenu
                                )
                            }
                        }
                    }
                }
            }
            HomeSectionStyle.COMPACT -> {
                val windowInfo = LocalWindowInfo.current
                val density = LocalDensity.current
                val itemWidth = remember(windowInfo.containerSize, density) {
                    val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
                    (screenWidth - 48.dp) / 2
                }
                Box(modifier = Modifier.fillMaxWidth().height(80.dp)) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = songs,
                            key = { "${sectionType.name}_cmp_${it.id}" },
                            contentType = { "home_song_item" }
                        ) { song ->
                            val artUri = remember(song.albumId) { viewModel.getAlbumArtUri(song.albumId) }
                            val cancion = remember(artUri, song.title, song.artist) {
                                Cancion(caratulaUri = artUri, titulo = song.title, artista = song.artist)
                            }
                            val onSongClick = remember(song, playbackViewModel) {
                                { playbackViewModel.play(song, currentQueue.value) }
                            }
                            val onSongMenu = remember(song, onMenuAt) {
                                { origin: Rect? -> onMenuAt(song, origin) }
                            }
                            Box(modifier = soundlyAnimateItem().width(itemWidth)) {
                                HomeItemCancion(
                                    cancion = cancion,
                                    onClick = onSongClick,
                                    onMenuAt = onSongMenu
                                )
                            }
                        }
                    }
                }
            }
            HomeSectionStyle.CARDS -> {
                val lead = songs.firstOrNull() ?: return
                val rest = remember(songs) { songs.drop(1).chunked(2) }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "${sectionType.name}_lead_${lead.id}", contentType = "home_song_lead") {
                        val artUri = remember(lead.albumId) { viewModel.getAlbumArtUri(lead.albumId) }
                        val palette = rememberSoundlyShowcasePalette(
                            accentColor = null,
                            animateAccent = false,
                        )
                        val border = remember(palette.cardBorderStart, palette.cardBorderMid) {
                            createHalfFadeBorderBrush(
                                palette.cardBorderStart,
                                palette.cardBorderMid
                            )
                        }
                        val onLeadClick = remember(lead, playbackViewModel) {
                            { playbackViewModel.play(lead, currentQueue.value) }
                        }
                        val onLeadMenu = remember(lead, onMenuAt) {
                            { origin: Rect? -> onMenuAt(lead, origin) }
                        }
                        val leadAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
                        Column(
                            modifier = Modifier
                                .width(174.dp)
                                .height(166.dp)
                                .then(leadAnchor.modifier)
                                .clip(LocalLeadCardShape)
                                .background(palette.cardBackground)
                                .border(1.dp, border, LocalLeadCardShape)
                                .mediaItemClickable(
                                    item = lead,
                                    anchor = leadAnchor,
                                    onClick = onLeadClick,
                                    onMenuAt = onLeadMenu
                                )
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            AsyncImage(
                                model = rememberStableCoverRequest(model = artUri, targetSizePx = 220),
                                contentDescription = lead.title,
                                contentScale = ContentScale.Crop,
                                onSuccess = { state ->
                                    recordCoverModelCacheKey(artUri, state.result.memoryCacheKey)
                                },
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(LocalLeadCoverShape)
                                    .background(palette.coverPlaceholderBg)
                            )
                            Column {
                                Text(
                                    text = lead.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.titleColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = lead.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.subtitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    items(
                        items = rest,
                        key = { chunk -> "${sectionType.name}_col_${chunk.first().id}" },
                        contentType = { "home_song_pair" }
                    ) { chunk ->
                        Column(
                            modifier = Modifier.width(220.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            chunk.forEach { song ->
                                androidx.compose.runtime.key(song.id) {
                                    val artUri = remember(song.albumId) { viewModel.getAlbumArtUri(song.albumId) }
                                    val cancion = remember(artUri, song.title, song.artist) {
                                        Cancion(caratulaUri = artUri, titulo = song.title, artista = song.artist)
                                    }
                                    HomeItemCancion(
                                        cancion = cancion,
                                        onClick = remember(song, playbackViewModel) {
                                            { playbackViewModel.play(song, currentQueue.value) }
                                        },
                                        onMenuAt = remember(song, onMenuAt) {
                                            { origin: Rect? -> onMenuAt(song, origin) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val perCol = if (style == HomeSectionStyle.LIST) 4 else 2
                val rowHeight = if (perCol == 4) 292.dp else 160.dp
                val chunkedSongs = remember(songs, perCol) { songs.chunked(perCol) }
                Box(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = chunkedSongs,
                            key = { chunk -> "${sectionType.name}_lst_${perCol}_${chunk.firstOrNull()?.id ?: 0L}" },
                            contentType = { "home_song_chunk" }
                        ) { chunk ->
                            Column(
                                modifier = soundlyAnimateItem().width(320.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                chunk.forEach { song ->
                                    androidx.compose.runtime.key(song.id) {
                                        val artUri = remember(song.albumId) { viewModel.getAlbumArtUri(song.albumId) }
                                        val cancion = remember(artUri, song.title, song.artist) {
                                            Cancion(caratulaUri = artUri, titulo = song.title, artista = song.artist)
                                        }
                                        ItemCancion(
                                            cancion = cancion,
                                            onClick = remember(song, playbackViewModel) {
                                                { playbackViewModel.play(song, currentQueue.value) }
                                            },
                                            onMenuAt = remember(song, onMenuAt) {
                                                { origin: Rect? -> onMenuAt(song, origin) }
                                            }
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

@Composable
internal fun StyledTopArtistsSection(
    artists: ImmutableList<Artist>,
    style: HomeSectionStyle,
    title: String,
    subtitle: String?,
    onArtistClick: (Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        HomeSectionTitle(title)
        if (!subtitle.isNullOrBlank()) {
            HomeSectionSubtitle(subtitle)
        } else {
            Spacer(Modifier.height(12.dp))
        }

        when (style) {
            HomeSectionStyle.COMPACT -> {
                val fallbackPainter = rememberCargaPainter()
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(artists, key = { "art_cmp_${it.id}" }, contentType = { "home_artist_compact" }) { artist ->
                        val onClick = remember(artist.id, onArtistClick) { { onArtistClick(artist.id) } }
                        val coverRequest = rememberStableCoverRequest(model = artist.artworkUri, targetSizePx = 120)
                        val hasCache = coverRequest.placeholderMemoryCacheKey != null
                        Row(
                            modifier = Modifier
                                .height(54.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(onClick = onClick)
                                .padding(start = 6.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = coverRequest,
                                contentDescription = artist.name,
                                contentScale = ContentScale.Crop,
                                placeholder = if (hasCache) null else fallbackPainter,
                                error = fallbackPainter,
                                onSuccess = { state ->
                                    recordCoverModelCacheKey(artist.artworkUri, state.result.memoryCacheKey)
                                },
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            HomeSectionStyle.GRID -> {
                val rows = remember(artists) { artists.take(6).chunked(3) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rows.forEach { triple ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            triple.forEach { artist ->
                                androidx.compose.runtime.key(artist.id) {
                                    HomeItemArtistaList(
                                        artist = artist,
                                        caratulaUri = artist.artworkUri,
                                        modifier = Modifier.weight(1f),
                                        onClick = remember(artist.id, onArtistClick) { { onArtistClick(artist.id) } },
                                        transitionKey = "home_top_artist_grid_${artist.id}"
                                    )
                                }
                            }
                            repeat(3 - triple.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            else -> {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp)) {
                    val windowInfo = LocalWindowInfo.current
                    val density = LocalDensity.current
                    val itemWidth = remember(windowInfo.containerSize, density) {
                        val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
                        val horizontalPadding = 48.dp
                        val spacing = 12.dp
                        val availableWidth = screenWidth - horizontalPadding
                        val preferredItemWidth = 140.dp
                        val calculatedCount = ((availableWidth + spacing).value / (preferredItemWidth + spacing).value).toInt()
                        val itemsCount = maxOf(2, calculatedCount)
                        (availableWidth - (spacing * (itemsCount - 1))) / itemsCount
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(
                            items = artists,
                            key = { it.id },
                            contentType = { "home_artist_item" }
                        ) { artist ->
                            val onClick = remember(artist.id, onArtistClick) { { onArtistClick(artist.id) } }
                            HomeItemArtistaList(
                                artist = artist,
                                caratulaUri = artist.artworkUri,
                                modifier = soundlyAnimateItem().width(itemWidth),
                                onClick = onClick,
                                transitionKey = "home_top_artist_${artist.id}"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StyledMonthlyRecapSection(
    songs: ImmutableList<Song>,
    style: HomeSectionStyle,
    onClick: () -> Unit,
) {
    if (style != HomeSectionStyle.COMPACT) {
        HomeMonthlyRecapBanner(
            songs = songs,
            onClick = onClick,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        return
    }

    val monthName = remember {
        val calendar = Calendar.getInstance()
        calendar.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: ""
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .height(84.dp),
        shape = RecapCompactCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.recap_banner_title, monthName),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.recap_banner_desc, songs.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
