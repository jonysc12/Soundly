package com.soundly.feature.search

import com.soundly.ui.componentes.SheetGutter
import com.soundly.ui.componentes.SheetColumnsRow
import com.soundly.ui.componentes.SoundlyMochiSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.*
import com.soundly.ui.componentes.listas.*
import com.soundly.data.model.Album as LocalAlbum
import com.soundly.data.model.Playlist as LocalPlaylist
import android.net.Uri

private val CloudThumbShape = RoundedCornerShape(12.dp)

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
    if (artistState != null) {
        SoundlyMochiSheet(
            title = remember(artistState.name) {
                artistState.name.replace(" - Topic", "", ignoreCase = true).trim()
            },
            onDismissRequest = onDismiss,
            expanded = true
        ) {
            ArtistDetailContent(artistState, downloadProgressMapProvider, onSongClick, onAlbumClick, onPlaylistClick)
        }
    }

    if (state != null) {
        SoundlyMochiSheet(title = state.title, onDismissRequest = onDismiss) {
            DetailContent(state, downloadProgressMapProvider, onSongClick, onDownloadAll)
        }
    }
}

/** Canciones en columnas que se recorren en horizontal. */
@Composable
private fun CloudSongColumns(
    songs: List<Song>,
    downloadProgressMapProvider: () -> Map<String, Int>,
    onSongClick: (Song) -> Unit,
    numbered: Boolean = false,
) {
    SheetColumnsRow(items = songs) { index, song ->
        val cancion = remember(song.id, song.title, song.artist, song.thumbnailUrl) {
            song.toCancionForUI()
        }
        val downloadAction: @Composable () -> Unit = {
            CloudDownloadActionIcon(
                songId = song.id,
                downloadProgressMapProvider = downloadProgressMapProvider
            )
        }
        if (numbered) {
            ItemCancion(
                cancion = cancion,
                actionItem = song,
                index = index + 1,
                onClick = { onSongClick(song) },
                menuContent = { downloadAction() }
            )
        } else {
            ItemCancion(
                cancion = cancion,
                actionItem = song,
                onClick = { onSongClick(song) },
                menuContent = { downloadAction() }
            )
        }
    }
}

@Composable
private fun CloudSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = SheetGutter, end = SheetGutter, top = 24.dp, bottom = 10.dp)
    )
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
                .padding(horizontal = SheetGutter)
                .padding(bottom = 18.dp),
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
            CloudSongColumns(
                songs = state.items,
                downloadProgressMapProvider = downloadProgressMapProvider,
                onSongClick = onSongClick
            )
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

    if (state.isLoading) {
        Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val context = LocalContext.current
    val avatarRequest = remember(context, state.avatarUrl) {
        ImageRequest.Builder(context)
            .data(state.avatarUrl)
            .size(360)
            .crossfade(true)
            .build()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        AsyncImage(
            model = avatarRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(120.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        )

        if (topSongs.isNotEmpty()) {
            CloudSectionTitle(stringResource(R.string.cloud_popular_songs))
            CloudSongColumns(topSongs, downloadProgressMapProvider, onSongClick, numbered = true)
        }

        if (state.albums.isNotEmpty()) {
            CloudSectionTitle(stringResource(R.string.library_label_albums))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = SheetGutter),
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

        if (combinedExtras.isNotEmpty()) {
            CloudSectionTitle(stringResource(R.string.search_section_cloud_extras))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = SheetGutter),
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

        if (state.videos.isNotEmpty()) {
            CloudSectionTitle(stringResource(R.string.cloud_videos))
            CloudSongColumns(state.videos, downloadProgressMapProvider, onSongClick, numbered = true)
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
