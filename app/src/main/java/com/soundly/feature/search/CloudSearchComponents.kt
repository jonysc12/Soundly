package com.soundly.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.*
import com.soundly.ui.componentes.listas.*
import com.soundly.data.model.Album as LocalAlbum
import com.soundly.data.model.Artist as LocalArtist
import com.soundly.data.model.Playlist as LocalPlaylist
import android.net.Uri

private val CloudThumbShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudDetailSheet(
    state: DetailUiState?,
    artistState: ArtistDetailUiState?,
    downloadProgressMapProvider: () -> Map<String, Int>,
    onDismiss: () -> Unit,
    onSongClick: (Song) -> Unit,
    onDownloadAll: (List<Song>) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onPlaylistClick: (Playlist) -> Unit
) {
    if (state != null) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                DetailContent(state, downloadProgressMapProvider, onSongClick, onDownloadAll)
            }
        }
    }

    if (artistState != null) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            ArtistDetailContent(artistState, downloadProgressMapProvider, onSongClick, onAlbumClick, onPlaylistClick)
        }
    }
}

@Composable
private fun CloudDownloadActionIcon(
    songId: String,
    downloadProgressMapProvider: () -> Map<String, Int>,
) {
    val progressState = remember(songId, downloadProgressMapProvider) {
        derivedStateOf { downloadProgressMapProvider()[songId] }
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
        val progress = progressState.value
        if (progress != null) {
            if (progress == -1) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                CircularProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp,
                    strokeCap = StrokeCap.Round
                )
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun DetailContent(
    state: DetailUiState,
    downloadProgressMapProvider: () -> Map<String, Int>,
    onSongClick: (Song) -> Unit,
    onDownloadAll: (List<Song>) -> Unit
) {
    val context = LocalContext.current
    val coverRequest = remember(context, state.thumbnailUrl) {
        ImageRequest.Builder(context)
            .data(state.thumbnailUrl)
            .size(300)
            .crossfade(true)
            .build()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                modifier = Modifier
                    .size(100.dp)
                    .clip(CloudThumbShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.uploader,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onDownloadAll(state.items) },
                    shape = CloudThumbShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cloud_download_all))
                }
            }
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                itemsIndexed(
                    items = state.items,
                    key = { index, song -> "detail_song_${song.id}_$index" },
                    contentType = { _, _ -> "cloud_song_row" }
                ) { _, song ->
                    val cancion = remember(song.id, song.title, song.artist, song.thumbnailUrl) {
                        song.toCancionForUI()
                    }
                    ItemCancion(
                        cancion = cancion,
                        actionItem = song,
                        onClick = { onSongClick(song) },
                        menuContent = {
                            CloudDownloadActionIcon(
                                songId = song.id,
                                downloadProgressMapProvider = downloadProgressMapProvider
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistDetailContent(
    state: ArtistDetailUiState,
    downloadProgressMapProvider: () -> Map<String, Int>,
    onSongClick: (Song) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onPlaylistClick: (Playlist) -> Unit
) {
    val combinedExtras = remember(state.singles, state.playlists) {
        state.singles + state.playlists
    }
    val topSongs = remember(state.songs) { state.songs.take(10) }
    val cleanArtistName = remember(state.name) {
        state.name.replace(" - Topic", "", ignoreCase = true).trim()
    }

    if (state.isLoading) {
        Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val context = LocalContext.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val backdropBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.4f),
                Color.Transparent,
                surfaceColor
            )
        )
    }
    val backdropRequest = remember(context, state.avatarUrl) {
        ImageRequest.Builder(context)
            .data(state.avatarUrl)
            .size(720)
            .crossfade(true)
            .build()
    }
    val avatarRequest = remember(context, state.avatarUrl) {
        ImageRequest.Builder(context)
            .data(state.avatarUrl)
            .size(282)
            .crossfade(true)
            .build()
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 800.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item(key = "artist_header", contentType = "artist_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
            ) {
                // El fondo es la carátula del artista con un gradiente premium
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.5f,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backdropBrush)
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(24.dp)
                ) {
                    // Avatar circular con borde
                    Surface(
                        shape = CircleShape,
                        color = surfaceColor,
                        tonalElevation = 4.dp,
                        modifier = Modifier.size(94.dp)
                    ) {
                        AsyncImage(
                            model = avatarRequest,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(3.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    // Título limpio
                    Text(
                        text = cleanArtistName,
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = (-1).sp
                    )
                }
            }
        }

        if (topSongs.isNotEmpty()) {
            item(key = "popular_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.cloud_popular_songs),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp)
                )
            }
            itemsIndexed(
                items = topSongs,
                key = { index, song -> "artist_song_${song.id}_$index" },
                contentType = { _, _ -> "cloud_song_row" }
            ) { index, song ->
                val cancion = remember(song.id, song.title, song.artist, song.thumbnailUrl) {
                    song.toCancionForUI()
                }
                ItemCancion(
                    cancion = cancion,
                    actionItem = song,
                    index = index + 1,
                    onClick = { onSongClick(song) },
                    menuContent = {
                        CloudDownloadActionIcon(
                            songId = song.id,
                            downloadProgressMapProvider = downloadProgressMapProvider
                        )
                    }
                )
            }
        }

        if (state.albums.isNotEmpty()) {
            item(key = "albums_section", contentType = "albums_row") {
                Text(
                    text = stringResource(R.string.library_label_albums),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp)
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(
                        items = state.albums,
                        key = { index, album -> "artist_album_${album.id}_$index" },
                        contentType = { _, _ -> "album_card" }
                    ) { _, album ->
                        val localAlbum = remember(album.id, album.title, album.artist, album.songCount) {
                            album.toLocalAlbum()
                        }
                        val thumbUri = remember(album.thumbnailUrl) { Uri.parse(album.thumbnailUrl) }
                        Box(modifier = Modifier.width(160.dp)) {
                            ItemAlbum(
                                album = localAlbum,
                                actionItem = album,
                                caratulaUri = thumbUri,
                                onClick = { onAlbumClick(album) }
                            )
                        }
                    }
                }
            }
        }

        if (combinedExtras.isNotEmpty()) {
            item(key = "extras_section", contentType = "extras_row") {
                Text(
                    text = stringResource(R.string.search_section_cloud_extras),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp)
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(
                        items = combinedExtras,
                        key = { index, item ->
                            when (item) {
                                is Album -> "extra_album_${item.id}_$index"
                                is Playlist -> "extra_playlist_${item.id}_$index"
                                else -> "extra_$index"
                            }
                        },
                        contentType = { _, item -> if (item is Album) "album_card" else "playlist_card" }
                    ) { _, item ->
                        Box(modifier = Modifier.width(160.dp)) {
                            when (item) {
                                is Album -> {
                                    val localAlbum = remember(item.id, item.title, item.artist, item.songCount) {
                                        item.toLocalAlbum()
                                    }
                                    val thumbUri = remember(item.thumbnailUrl) { Uri.parse(item.thumbnailUrl) }
                                    ItemAlbum(
                                        album = localAlbum,
                                        actionItem = item,
                                        caratulaUri = thumbUri,
                                        onClick = { onAlbumClick(item) }
                                    )
                                }
                                is Playlist -> {
                                    val localAlbum = remember(item.id, item.title, item.uploader, item.songCount) {
                                        com.soundly.data.model.Album(
                                            id = 0L,
                                            name = item.title,
                                            artist = item.uploader,
                                            songCount = item.songCount
                                        )
                                    }
                                    val thumbUri = remember(item.thumbnailUrl) { Uri.parse(item.thumbnailUrl) }
                                    ItemAlbum(
                                        album = localAlbum,
                                        caratulaUri = thumbUri,
                                        actionItem = item,
                                        onClick = { onPlaylistClick(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.videos.isNotEmpty()) {
            item(key = "videos_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.cloud_videos),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp)
                )
            }
            itemsIndexed(
                items = state.videos,
                key = { index, video -> "artist_video_${video.id}_$index" },
                contentType = { _, _ -> "cloud_song_row" }
            ) { index, video ->
                val cancion = remember(video.id, video.title, video.artist, video.thumbnailUrl) {
                    video.toCancionForUI()
                }
                ItemCancion(
                    cancion = cancion,
                    actionItem = video,
                    index = index + 1,
                    onClick = { onSongClick(video) },
                    menuContent = {
                        CloudDownloadActionIcon(
                            songId = video.id,
                            downloadProgressMapProvider = downloadProgressMapProvider
                        )
                    }
                )
            }
        }

        if (combinedExtras.isNotEmpty()) {
            item(key = "extras_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

// Helpers for UI mapping
private fun Song.toCancionForUI(): Cancion {
    return Cancion(
        caratulaUri = Uri.parse(thumbnailUrl),
        titulo = title,
        artista = artist
    )
}

private fun Album.toLocalAlbum(): LocalAlbum {
    return LocalAlbum(id = 0L, name = title, artist = artist, songCount = songCount)
}

private fun Playlist.toLocalPlaylist(): LocalPlaylist {
    return LocalPlaylist(
        id = id,
        name = title,
        songCount = songCount,
        isAutoGenerated = false,
        artworkUri = Uri.parse(thumbnailUrl)
    )
}
