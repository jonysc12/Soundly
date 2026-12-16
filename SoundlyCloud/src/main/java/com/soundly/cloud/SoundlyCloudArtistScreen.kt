package com.soundly.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator

/**
 * Pantalla de detalle de artista para el módulo Soundly Cloud.
 */
@Composable
fun ArtistDetailScreen(
    state: ArtistDetailUiState,
    viewModel: SoundlyCloudViewModel,
    transitionKey: String? = LocalActiveContainerKey.current,
    onBack: (() -> Unit)? = null,
    onDownloadManagerClick: (() -> Unit)? = null,
    onPlaylistClick: ((String, String, String, String) -> Unit)? = null,
    onSongClick: ((Song, List<Song>) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadProgress by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val handedCover = remember(transitionKey) { containerTransformCover(transitionKey) }
        ?: LocalActiveContainerCover.current
    val handedCacheKey = remember(transitionKey) { containerTransformCacheKey(transitionKey) }
        ?: LocalActiveContainerCacheKey.current
    val avatarModel = state.avatarUrl.takeIf { it.isNotBlank() } ?: handedCover

    CompositionLocalProvider(
        LocalActiveContainerKey provides transitionKey,
        LocalActiveContainerCover provides handedCover,
        LocalActiveContainerCacheKey provides handedCacheKey,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .containerTransformTarget(
                    key = transitionKey,
                    sourceCornerRadius = CircleCornerRadius,
                )
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 100.dp)
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (onBack != null) 280.dp else 250.dp)
                    ) {
                        if (state.bannerUrl.isNotEmpty()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(state.bannerUrl)
                                    .crossfade(true)
                                    .allowHardware(true)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.background),
                                        startY = 100f
                                    )
                                )
                        )
                        val isMorphActive = isContainerTransitionActive()
                        val displayAvatar = if (isMorphActive && handedCover != null) handedCover else (avatarModel ?: handedCover)
                        val avatarRequest = rememberStableCoverRequest(
                            model = displayAvatar,
                            targetSizePx = 300
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(16.dp)
                        ) {
                            AsyncImage(
                                model = avatarRequest,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(100.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = state.name,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.subscriberCount.isNotEmpty()) {
                                Text(
                                    text = "${state.subscriberCount} ${stringResource(R.string.subscribers)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (state.isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                MochiActivityIndicator(size = 28.dp)
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    stringResource(R.string.loading_artist_profile, state.name),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                } else {
                    if (state.description.isNotEmpty()) {
                        item {
                            Text(
                                text = state.description,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (state.songs.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.popular_songs),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                        items(state.songs) { song ->
                            val progress = downloadProgress[song.id]
                            Box(modifier = Modifier.then(if (onBack != null) Modifier.padding(horizontal = 16.dp) else Modifier)) {
                                SongItem(song, progress) {
                                    if (onSongClick != null) {
                                        onSongClick(song, state.songs)
                                    } else if (progress == null) {
                                        downloadProgress = downloadProgress + (song.id to -1)
                                        scope.launch {
                                            viewModel.downloadSong(context, song) { p ->
                                                downloadProgress = downloadProgress + (song.id to p)
                                            }
                                            downloadProgress = downloadProgress - song.id
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.playlists.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.albums_playlists),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                        itemsIndexed(state.playlists) { index, playlist ->
                            val itemKey = if (playlist.id.isNotBlank()) {
                                "sc_artist_playlist_${index}_${playlist.id}"
                            } else {
                                null
                            }
                            Box(modifier = Modifier.then(if (onBack != null) Modifier.padding(horizontal = 16.dp) else Modifier)) {
                                PlaylistItem(playlist, transitionKey = itemKey) {
                                    if (onPlaylistClick != null) {
                                        onPlaylistClick(playlist.id, playlist.title, playlist.uploader, playlist.thumbnailUrl)
                                    } else {
                                        viewModel.onBackToSearch()
                                        viewModel.loadDetail(playlist.id, playlist.title, playlist.uploader, playlist.thumbnailUrl, ResultType.PLAYLIST)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (onBack != null) {
                SoundlyCloudHeader(
                    onBack = onBack,
                    title = state.name,
                    onDownloadManagerClick = onDownloadManagerClick
                )
            }
        }
    }
}
