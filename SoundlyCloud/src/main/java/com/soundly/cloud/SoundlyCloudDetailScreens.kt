package com.soundly.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator

/**
 * Pantalla de detalle para álbumes y playlists dentro de Soundly Cloud.
 */
@Composable
fun DetailScreen(
    state: DetailUiState,
    viewModel: SoundlyCloudViewModel,
    transitionKey: String? = LocalActiveContainerKey.current,
    onBack: (() -> Unit)? = null,
    onDownloadManagerClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloadProgress by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    val handedCover = remember(transitionKey) { containerTransformCover(transitionKey) }
        ?: LocalActiveContainerCover.current
    val handedCacheKey = remember(transitionKey) { containerTransformCacheKey(transitionKey) }
        ?: LocalActiveContainerCacheKey.current
    val heroModel = state.thumbnailUrl.takeIf { it.isNotBlank() } ?: handedCover

    CompositionLocalProvider(
        LocalActiveContainerKey provides transitionKey,
        LocalActiveContainerCover provides handedCover,
        LocalActiveContainerCacheKey provides handedCacheKey,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .containerTransformTarget(key = transitionKey)
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (onBack != null) Modifier.padding(horizontal = 16.dp) else Modifier)
            ) {
                if (onBack != null) {
                    Spacer(modifier = Modifier.statusBarsPadding())
                    Spacer(modifier = Modifier.height(70.dp))
                }

                val isMorphActive = isContainerTransitionActive()
                val displayHero = if (isMorphActive && handedCover != null) handedCover else (heroModel ?: handedCover)
                val heroRequest = rememberStableCoverRequest(
                    model = displayHero,
                    targetSizePx = 400
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = heroRequest,
                        contentDescription = null,
                        modifier = Modifier
                            .size(120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.uploader,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                if (state.items.isNotEmpty()) {
                                    viewModel.downloadPlaylist(context, state.items)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.download_all))
                        }
                    }
                }

                if (state.isLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        MochiActivityIndicator(size = 28.dp)
                    }
                } else if (state.items.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.no_songs_in_content), style = MaterialTheme.typography.bodyLarge)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(state.items) { song ->
                            val progress = downloadProgress[song.id]
                            SongItem(song, progress) {
                                if (progress == null) {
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
            }

            if (onBack != null) {
                SoundlyCloudHeader(
                    onBack = onBack,
                    title = state.title,
                    onDownloadManagerClick = onDownloadManagerClick
                )
            }
        }
    }
}
