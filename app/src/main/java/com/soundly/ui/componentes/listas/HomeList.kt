package com.soundly.ui.componentes.listas

import android.net.Uri
import com.soundly.feature.library.components.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.LocalContainerForceCardMorph
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest

private val HOME_SONG_CARD_SHAPE = RoundedCornerShape(22.dp)
private val HOME_THUMB_SHAPE = RoundedCornerShape(18.dp)
private val HOME_CARD_SHAPE_24 = RoundedCornerShape(24.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeItemCancion(
    cancion: Cancion,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    menuContent: @Composable (() -> Unit)? = null,
    transitionKey: String? = null,
    actionItem: Any = cancion,
    onMenuAt: ((Rect?) -> Unit)? = null,
) {
    val actions = LocalMediaActions.current
    val prepare = LocalMediaActionPreparation.current
    val trigger = remember(actionItem) { SongMenuTrigger(MediaPreviewBacking.Rounded(22.dp)) }
    val latestOnClick = rememberUpdatedState(onClick)
    val latestOnLongClick = rememberUpdatedState(onLongClick)
    val latestOnMenuClick = rememberUpdatedState(onMenuClick)
    val latestOnMenuAt = rememberUpdatedState(onMenuAt)
    val openActions: () -> Unit = remember(trigger, actions, prepare, actionItem) {
        {
            val customOpen = trigger.open
            if (customOpen != null) {
                customOpen()
            } else {
                trigger.anchor.captureAndLaunch { origin ->
                    prepare {
                        val callback = latestOnMenuClick.value ?: latestOnLongClick.value
                        when {
                            latestOnMenuAt.value != null -> latestOnMenuAt.value?.invoke(origin)
                            callback != null -> callback()
                            else -> actions?.invoke(MediaActionRequest(actionItem, origin, latestOnClick.value))
                        }
                    }
                }
            }
            Unit
        }
    }

    val forcePrefix = LocalContainerForceCardMorph.current
    val resolvedKey = transitionKey ?: forcePrefix?.let {
        "$it:card_${cancion.titulo.hashCode()}_${cancion.artista.hashCode()}"
    }
    val imageRequest = rememberStableCoverRequest(
        model = cancion.caratulaUri ?: R.drawable.carga,
        containerKey = resolvedKey,
        targetSizePx = 140
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null

    Surface(
        modifier = Modifier.fillMaxWidth().then(trigger.anchor.modifier),
        shape = HOME_SONG_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .combinedClickable(
                    onClick = {
                        if (resolvedKey != null) {
                            markContainerTransformTap(resolvedKey, cancion.caratulaUri)
                        }
                        onClick()
                    },
                    onLongClick = openActions
                )
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var isImageLoading by remember(imageRequest) {
                mutableStateOf(!hasCache && cancion.caratulaUri != null)
            }
            val fallbackPainter = rememberCargaPainter()
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .containerTransformSource(
                        key = resolvedKey,
                        cornerRadius = 18.dp,
                        coverModel = cancion.caratulaUri
                    )
                    .clip(HOME_THUMB_SHAPE)
            ) {
                AsyncImage(
                    model = imageRequest,
                    placeholder = if (hasCache) null else fallbackPainter,
                    error = fallbackPainter,
                    contentDescription = stringResource(R.string.cd_song_artwork),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onLoading = { if (!hasCache && cancion.caratulaUri != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        if (resolvedKey != null) {
                            recordContainerCacheKey(resolvedKey, state.result.memoryCacheKey, cancion.caratulaUri)
                        } else if (cancion.caratulaUri != null) {
                            recordCoverModelCacheKey(cancion.caratulaUri, state.result.memoryCacheKey)
                        }
                    }
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = HOME_THUMB_SHAPE,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cancion.titulo,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = cancion.artista,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (menuContent != null) {
                CompositionLocalProvider(LocalSongMenuTrigger provides trigger) { menuContent() }
            } else if (onMenuClick != null || onMenuAt != null) {
                IconButton(onClick = openActions) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeItemArtistaList(
    artist: Artist,
    caratulaUri: Uri?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(transitionKey, "artist-${artist.id}")
    val imageRequest = rememberStableCoverRequest(
        model = caratulaUri ?: R.drawable.carga,
        containerKey = resolvedKey,
        targetSizePx = 280
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null

    Surface(
        modifier = modifier.mediaItemClickable(
            artist.copy(artworkUri = caratulaUri),
            onClick = { markContainerTransformTap(resolvedKey, caratulaUri); onClick() },
            previewBacking = MediaPreviewBacking.Rounded(24.dp),
        ),
        shape = HOME_CARD_SHAPE_24,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            var isImageLoading by remember(imageRequest) {
                mutableStateOf(!hasCache && caratulaUri != null)
            }
            val fallbackPainter = rememberCargaPainter()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .containerTransformSource(
                        key = resolvedKey,
                        cornerRadius = CircleCornerRadius,
                        coverModel = caratulaUri
                    )
                    .clip(CircleShape)
            ) {
                AsyncImage(
                    model = imageRequest,
                    placeholder = if (hasCache) null else fallbackPainter,
                    error = fallbackPainter,
                    contentDescription = stringResource(R.string.cd_artist_image),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onLoading = { if (!hasCache && caratulaUri != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        recordContainerCacheKey(resolvedKey, state.result.memoryCacheKey, caratulaUri)
                    }
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniCapsule(
                        icon = Icons.Rounded.MusicNote,
                        text = artist.songCount.toString()
                    )
                    MiniCapsule(
                        icon = Icons.Rounded.Album,
                        text = artist.albumCount.toString()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomePlaylistItem(
    playlist: Playlist,
    artUri: Uri?,
    onClick: () -> Unit,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(transitionKey, "playlist-${playlist.id}")
    val imageRequest = rememberStableCoverRequest(
        model = artUri ?: R.drawable.carga,
        containerKey = resolvedKey,
        targetSizePx = 240
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null

    Surface(
        modifier = Modifier
            .width(130.dp)
            .mediaItemClickable(
                playlist.copy(artworkUri = artUri),
                onClick = {
                    markContainerTransformTap(resolvedKey, artUri)
                    onClick()
                },
            ),
        shape = HOME_CARD_SHAPE_24,
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .containerTransformSource(
                        key = resolvedKey,
                        cornerRadius = 18.dp,
                        coverModel = artUri
                    )
                    .clip(HOME_THUMB_SHAPE)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                var isImageLoading by remember(imageRequest) {
                    mutableStateOf(!hasCache && artUri != null)
                }
                val fallbackPainter = rememberCargaPainter()
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholder = if (hasCache) null else fallbackPainter,
                    error = fallbackPainter,
                    onLoading = { if (!hasCache && artUri != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        recordContainerCacheKey(resolvedKey, state.result.memoryCacheKey, artUri)
                    }
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = HOME_THUMB_SHAPE,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(8.dp))
            val playlistName = if (playlist.id == com.soundly.data.repository.MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
                stringResource(R.string.liked_songs_title)
            } else {
                playlist.name
            }
            Text(
                text = playlistName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun HomeItemCreatePlaylist(
    onClick: () -> Unit = {}
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HOME_SONG_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(HOME_THUMB_SHAPE)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_create_playlist),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.button_create_playlist),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.create_playlist_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
