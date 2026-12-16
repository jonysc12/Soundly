package com.soundly.ui.componentes.listas

import android.net.Uri
import com.soundly.feature.library.components.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.ui.componentes.rememberCargaPainter

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.vector.ImageVector
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest

/**
 * Representa una canción con opción de carátula real o drawable temporal.
 */
@Immutable
data class Cancion(
    val caratulaUri: Uri? = null, // Carátula real de MediaStore
    val caratulaRes: Int? = null, // Drawable temporal si no hay URI
    val titulo: String,
    val artista: String
)

private val SongThumbShape = RoundedCornerShape(18.dp)
private val AlbumCardShape = RoundedCornerShape(28.dp)
private val ArtistListRowShape = RoundedCornerShape(24.dp)
private val MiniCapsuleShape = RoundedCornerShape(50)

@Volatile
private var cachedCookie6Shape: androidx.compose.ui.graphics.Shape? = null

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberCookie6Shape(): androidx.compose.ui.graphics.Shape {
    cachedCookie6Shape?.let { return it }
    val shape = MaterialShapes.Cookie6Sided.toShape()
    cachedCookie6Shape = shape
    return shape
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ItemCancion(
    cancion: Cancion,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    menuContent: @Composable (() -> Unit)? = null,
    index: Int? = null,
    actionItem: Any = cancion,
    onMenuAt: ((Rect?) -> Unit)? = null,
) {
    val trigger = remember(cancion) { SongMenuTrigger(MediaPreviewBacking.Surface(20.dp)) }
    val actions = LocalMediaActions.current
    val prepareProfile = LocalMediaActionPreparation.current
    val haptic = LocalHapticFeedback.current
    val openActions: () -> Unit = remember(
        trigger,
        prepareProfile,
        onLongClick,
        onMenuClick,
        onMenuAt,
        actions,
        actionItem,
        onClick
    ) {
        {
            val customOpen = trigger.open
            if (customOpen != null) {
                customOpen()
            } else {
                trigger.anchor.captureAndLaunch { origin ->
                    prepareProfile {
                        val callback = onLongClick ?: onMenuClick
                        when {
                            onMenuAt != null -> onMenuAt(origin)
                            callback != null -> callback()
                            else -> actions?.invoke(MediaActionRequest(actionItem, origin, onClick))
                        }
                    }
                }
            }
            Unit
        }
    }
    val onLongClickAction = remember(haptic, openActions) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            openActions()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(trigger.anchor.modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClickAction,
            )
            .padding(vertical = 8.dp, horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // -----------------------------
        // Índice (opcional para listas populares)
        // -----------------------------
        if (index != null) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.width(28.dp),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        // -----------------------------
        // Imagen de la canción
        // -----------------------------
        val coverModel: Any = cancion.caratulaUri ?: R.drawable.carga
        val imageRequest = rememberStableCoverRequest(
            model = coverModel,
            targetSizePx = 160
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val placeholderPainter = rememberCargaPainter()
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else placeholderPainter,
            error = placeholderPainter,
            contentDescription = stringResource(R.string.cd_song_artwork),
            onSuccess = { recordCoverModelCacheKey(coverModel, it.result.memoryCacheKey) },
            modifier = Modifier
                .size(60.dp)
                .clip(SongThumbShape),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(16.dp))

        // -----------------------------
        // Título y artista
        // -----------------------------
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cancion.titulo,
                style = MaterialTheme.typography.titleSmall,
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

        // -----------------------------
        // Menú lateral
        // -----------------------------
        if (menuContent != null) {
            CompositionLocalProvider(LocalSongMenuTrigger provides trigger) { menuContent() }
        } else {
            IconButton(onClick = openActions) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    contentDescription = stringResource(R.string.cd_more_options)
                )
            }
        }
    }
}

@Composable
fun ItemAlbum(
    album: Album,
    caratulaUri: Uri,
    transitionKey: String? = null,
    actionItem: Any = album.copy(artworkUri = caratulaUri),
    onClick: () -> Unit
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "album-${album.id}-${album.name.hashCode()}",
    )
    val onAlbumClick = remember(resolvedKey, caratulaUri, onClick) {
        {
            markContainerTransformTap(resolvedKey, caratulaUri)
            onClick()
        }
    }
    Column(
        modifier = Modifier
            .mediaItemClickable(actionItem, onClick = onAlbumClick)
            .padding(8.dp)
    ) {
        val imageRequest = rememberStableCoverRequest(
            model = caratulaUri,
            containerKey = resolvedKey,
            targetSizePx = 300
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val fallbackPainter = rememberCargaPainter()
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = stringResource(R.string.cd_album_artwork),
            onSuccess = {
                val key = it.result.memoryCacheKey
                recordContainerCacheKey(resolvedKey, key)
                recordCoverModelCacheKey(caratulaUri, key)
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f) // <- Fuerza cuadrado
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 28.dp,
                    coverModel = caratulaUri,
                )
                .clip(AlbumCardShape),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 0.dp, vertical = 4.dp),

            ) {

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (album.songCount > 0) {
                    MiniCapsule(
                        icon = Icons.Rounded.MusicNote,
                        text = album.songCount.toString()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ItemArtista(
    artist: Artist,
    caratulaUri: Uri?,
    transitionKey: String? = null,
    actionItem: Any = artist.copy(artworkUri = caratulaUri),
    onClick: () -> Unit
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "artist-${artist.id}-${artist.name.hashCode()}",
    )
    val onArtistClick = remember(resolvedKey, caratulaUri, onClick) {
        {
            markContainerTransformTap(resolvedKey, caratulaUri)
            onClick()
        }
    }
    Column(
        modifier = Modifier
            .mediaItemClickable(actionItem, onClick = onArtistClick)
            .padding(4.dp)
    ) {
        val coverModel: Any = caratulaUri ?: R.drawable.carga
        val imageRequest = rememberStableCoverRequest(
            model = coverModel,
            containerKey = resolvedKey,
            targetSizePx = 300
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val fallbackPainter = rememberCargaPainter()

        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = stringResource(R.string.cd_artist_image),
            onSuccess = {
                val key = it.result.memoryCacheKey
                recordContainerCacheKey(resolvedKey, key)
                recordCoverModelCacheKey(coverModel, key)
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = CircleCornerRadius,
                    coverModel = caratulaUri,
                )
                .clip(rememberCookie6Shape()),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.height(3.dp))

        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp) // 👈 aquí
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),

        ) {

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniCapsule(
                    icon = Icons.Rounded.MusicNote,
                    text = artist.songCount.toString()
                )

                MiniCapsule(
                    icon = Icons.Rounded.Album,
                    text = artist.albumCount.toString() // 👈 aquí
                )
            }
        }
    }
}
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ItemArtistaList(
    artist: Artist,
    caratulaUri: Uri?,
    transitionKey: String? = null,
    actionItem: Any = artist.copy(artworkUri = caratulaUri),
    onClick: () -> Unit
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "artist-list-${artist.id}-${artist.name.hashCode()}",
    )
    val onArtistListClick = remember(resolvedKey, caratulaUri, onClick) {
        {
            markContainerTransformTap(resolvedKey, caratulaUri)
            onClick()
        }
    }
    val artistRowAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Surface(24.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(artistRowAnchor.modifier)
            .clip(ArtistListRowShape)
            .mediaItemClickable(actionItem, anchor = artistRowAnchor, onClick = onArtistListClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val coverModel: Any = caratulaUri ?: R.drawable.carga
        val imageRequest = rememberStableCoverRequest(
            model = coverModel,
            containerKey = resolvedKey,
            targetSizePx = 160
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val fallbackPainter = rememberCargaPainter()
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = stringResource(R.string.cd_artist_image),
            onSuccess = {
                val key = it.result.memoryCacheKey
                recordContainerCacheKey(resolvedKey, key)
                recordCoverModelCacheKey(coverModel, key)
            },
            modifier = Modifier
                .size(68.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = CircleCornerRadius,
                    coverModel = caratulaUri,
                )
                .clip(rememberCookie6Shape()),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (artist.songCount > 0) {
                    MiniCapsule(
                        icon = Icons.Rounded.MusicNote,
                        text = artist.songCount.toString()
                    )
                }
                if (artist.albumCount > 0) {
                    MiniCapsule(
                        icon = Icons.Rounded.Album,
                        text = artist.albumCount.toString()
                    )
                }
            }
        }
    }
}

@Composable
fun ItemPlaylist(
    playlist: com.soundly.data.model.Playlist,
    transitionKey: String? = null,
    onClick: () -> Unit
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "playlist-${playlist.id}-${playlist.name.hashCode()}",
    )
    val onPlaylistClick = remember(resolvedKey, playlist.artworkUri, onClick) {
        {
            markContainerTransformTap(resolvedKey, playlist.artworkUri)
            onClick()
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mediaItemClickable(
                playlist,
                onClick = onPlaylistClick,
                previewBacking = MediaPreviewBacking.Surface(18.dp),
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val coverModel: Any = playlist.artworkUri ?: R.drawable.carga
        val imageRequest = rememberStableCoverRequest(
            model = coverModel,
            containerKey = resolvedKey,
            targetSizePx = 200
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val fallbackPainter = rememberCargaPainter()
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = null,
            onSuccess = {
                val key = it.result.memoryCacheKey
                recordContainerCacheKey(resolvedKey, key)
                recordCoverModelCacheKey(coverModel, key)
            },
            modifier = Modifier
                .size(60.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 18.dp,
                    coverModel = playlist.artworkUri,
                )
                .clip(SongThumbShape),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            val playlistName = playlist.name
            Text(
                text = playlistName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (playlist.songCount > 0) {
                Text(
                    text = stringResource(R.string.playlist_song_count, playlist.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MiniCapsule(
    icon: ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(MiniCapsuleShape)
            .background(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.width(4.dp))

        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun ItemCancionAlbum(
    cancion: Cancion,
    trackNumber: Int? = null, // ← número opcional
    onClick: () -> Unit = {},
    onMenuClick: (() -> Unit)? = null,
    menuContent: @Composable (() -> Unit)? = null
) {
    val trigger = remember(cancion) { SongMenuTrigger(MediaPreviewBacking.Surface(20.dp)) }
    val actions = LocalMediaActions.current
    val prepareProfile = LocalMediaActionPreparation.current
    val haptic = LocalHapticFeedback.current
    val openActions: () -> Unit = remember(trigger, prepareProfile, onMenuClick, actions, cancion, onClick) {
        {
            val customOpen = trigger.open
            if (customOpen != null) {
                customOpen()
            } else {
                trigger.anchor.captureAndLaunch { origin ->
                    prepareProfile {
                        if (onMenuClick != null) onMenuClick() else actions?.invoke(MediaActionRequest(cancion, origin, onClick))
                    }
                }
            }
            Unit
        }
    }
    val onLongClickAction = remember(haptic, openActions) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            openActions()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(trigger.anchor.modifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClickAction,
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        // -----------------------------
        // Número contador
        // -----------------------------
        if (trackNumber != null) {
            Text(
                text = trackNumber.toString(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.width(12.dp))
        }

        // -----------------------------
        // Imagen de la canción
        // -----------------------------
        val coverModel: Any = cancion.caratulaUri ?: R.drawable.carga
        val imageRequest = rememberStableCoverRequest(
            model = coverModel,
            targetSizePx = 160
        )
        val hasCache = imageRequest.placeholderMemoryCacheKey != null
        val placeholderPainter = rememberCargaPainter()
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else placeholderPainter,
            error = placeholderPainter,
            contentDescription = stringResource(R.string.cd_song_artwork),
            onSuccess = { recordCoverModelCacheKey(coverModel, it.result.memoryCacheKey) },
            modifier = Modifier
                .size(60.dp)
                .clip(SongThumbShape),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(16.dp))

        // -----------------------------
        // Título y artista
        // -----------------------------
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cancion.titulo,
                style = MaterialTheme.typography.titleSmall,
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

        // -----------------------------
        // Menú lateral
        // -----------------------------
        if (menuContent != null) {
            CompositionLocalProvider(LocalSongMenuTrigger provides trigger) { menuContent() }
        } else {
            IconButton(onClick = openActions) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    contentDescription = stringResource(R.string.cd_more_options)
                )
            }
        }
    }
}
