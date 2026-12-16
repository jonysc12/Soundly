package com.soundly.ui.componentes.listas

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import kotlin.math.abs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.feature.biblioteca.BibliotecaPlaylistOrigin
import com.soundly.feature.biblioteca.classifyBibliotecaPlaylistOrigin
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.R
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.feature.home.ShimmerItemOverlay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.rounded.PushPin
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun ItemBibliotecaArtistList(
    artist: Artist,
    caratulaUri: Uri?,
    onClick: () -> Unit,
    onLongClick: ((Rect?) -> Unit)? = null,
    isPinned: Boolean = false,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "bib-artist-${artist.id}",
    )
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(anchor.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .mediaItemClickable(artist,
                anchor = anchor,
                onClick = {
                    markContainerTransformTap(resolvedKey, caratulaUri)
                    onClick()
                },
                onMenuAt = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val artistCoverRequest = rememberStableCoverRequest(
            model = caratulaUri ?: R.drawable.carga,
            containerKey = resolvedKey,
            targetSizePx = 200
        )
        val hasCache = artistCoverRequest.placeholderMemoryCacheKey != null
        var isImageLoading by remember(artistCoverRequest) {
            mutableStateOf(!hasCache && caratulaUri != null)
        }
        Box(
            modifier = Modifier
                .size(84.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = CircleCornerRadius,
                    coverModel = caratulaUri,
                )
                .clip(CircleShape)
        ) {
            AsyncImage(
                model = artistCoverRequest,
                placeholder = if (hasCache) null else painterResource(id = R.drawable.carga),
                error = painterResource(id = R.drawable.carga),
                contentDescription = stringResource(R.string.library_label_artist),
                onLoading = { if (!hasCache && caratulaUri != null) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = {
                    isImageLoading = false
                    recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey)
                },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize()
            )
        }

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
                MiniCapsule(
                    icon = Icons.Rounded.MusicNote,
                    text = stringResource(if (artist.songCount == 1) R.string.song_count_singular else R.string.songs_count, artist.songCount)
                )
                MiniCapsule(
                    icon = Icons.Rounded.Album,
                    text = stringResource(if (artist.albumCount == 1) R.string.album_count_singular else R.string.albums_count, artist.albumCount)
                )
            }
        }
        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.cd_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemBibliotecaAlbumList(
    album: Album,
    caratulaUri: Uri,
    onClick: () -> Unit,
    onLongClick: ((Rect?) -> Unit)? = null,
    isPinned: Boolean = false,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "bib-album-${album.id}",
    )
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(anchor.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .mediaItemClickable(album,
                anchor = anchor,
                onClick = {
                    markContainerTransformTap(resolvedKey, caratulaUri)
                    onClick()
                },
                onMenuAt = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val artistCoverRequest = rememberStableCoverRequest(
            model = caratulaUri,
            containerKey = resolvedKey,
            targetSizePx = 200
        )
        val hasCache = artistCoverRequest.placeholderMemoryCacheKey != null
        var isImageLoading by remember(artistCoverRequest) {
            mutableStateOf(!hasCache)
        }
        val albumShape = RoundedCornerShape(18.dp)
        Box(
            modifier = Modifier
                .size(84.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 18.dp,
                    coverModel = caratulaUri,
                )
                .clip(albumShape)
        ) {
            AsyncImage(
                model = artistCoverRequest,
                placeholder = if (hasCache) null else painterResource(id = R.drawable.carga),
                error = painterResource(id = R.drawable.carga),
                contentDescription = stringResource(R.string.cd_album_artwork),
                onLoading = { if (!hasCache) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = {
                    isImageLoading = false
                    recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey)
                },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = albumShape,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniCapsule(
                    icon = Icons.Rounded.MusicNote,
                    text = stringResource(if (album.songCount == 1) R.string.song_count_singular else R.string.songs_count, album.songCount)
                )
                MiniCapsule(
                    icon = Icons.Rounded.Album,
                    text = stringResource(R.string.info_label_album)
                )
            }
        }
        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.cd_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemBibliotecaPlaylistList(
    playlist: Playlist,
    onClick: () -> Unit,
    onLongClick: ((Rect?) -> Unit)? = null,
    isPinned: Boolean = false,
    transitionKey: String? = null,
    horizontalPadding: Dp = 16.dp,
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "bib-playlist-${playlist.id}",
    )
    val coverModel = if (playlist.isAutoGenerated) null else playlist.artworkUri
    val playlistName = if (playlist.id == com.soundly.data.repository.MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
        stringResource(R.string.liked_songs_title)
    } else {
        playlist.name
    }
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .then(anchor.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .mediaItemClickable(playlist,
                anchor = anchor,
                onClick = {
                    markContainerTransformTap(resolvedKey, coverModel)
                    onClick()
                },
                onMenuAt = onLongClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val playlistCoverRequest = rememberStableCoverRequest(
            model = if (playlist.isAutoGenerated) {
                R.drawable.playlist_favicon
            } else {
                playlist.artworkUri ?: R.drawable.playlist_favicon
            },
            containerKey = coverModel?.let { resolvedKey },
            targetSizePx = 200
        )
        val hasCache = playlistCoverRequest.placeholderMemoryCacheKey != null
        var isImageLoading by remember(playlistCoverRequest) {
            mutableStateOf(!hasCache && coverModel != null)
        }
        val playlistShape = RoundedCornerShape(18.dp)
        Box(
            modifier = Modifier
                .size(84.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 18.dp,
                    coverModel = coverModel,
                )
                .clip(playlistShape)
        ) {
            AsyncImage(
                model = playlistCoverRequest,
                placeholder = if (hasCache) null else painterResource(id = R.drawable.playlist_favicon),
                error = painterResource(id = R.drawable.playlist_favicon),
                contentDescription = stringResource(R.string.cd_playlist),
                onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = {
                    isImageLoading = false
                    if (coverModel != null) {
                        recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey)
                    }
                },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = playlistShape,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlistName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            val origin = classifyBibliotecaPlaylistOrigin(playlist.id)
            val playlistSubtitle = when {
                playlist.isAutoGenerated -> stringResource(R.string.library_auto_collection)
                origin == BibliotecaPlaylistOrigin.YOUTUBE_MUSIC -> stringResource(R.string.biblioteca_source_youtube)
                origin == BibliotecaPlaylistOrigin.SOUNDLY_CLOUD -> stringResource(R.string.biblioteca_source_soundly_cloud)
                else -> stringResource(R.string.library_label_playlist)
            }

            Text(
                text = playlistSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniCapsule(
                    icon = Icons.Rounded.MusicNote,
                    text = stringResource(if (playlist.songCount == 1) R.string.song_count_singular else R.string.songs_count, playlist.songCount)
                )
                MiniCapsule(
                    icon = Icons.Rounded.Album,
                    text = if (playlist.isAutoGenerated) stringResource(R.string.label_autogenerated) else stringResource(R.string.library_label_playlist)
                )
            }
        }
        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.cd_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ItemBibliotecaCreatePlaylist(
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_create_playlist),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.button_create_playlist),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.create_playlist_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            MiniCapsule(
                icon = Icons.Rounded.Add,
                text = "Playlist"
            )
        }
    }
}

@Composable
private fun FolderListIconBox(resolvedKey: String?) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = if (abs(scheme.primary.luminance() - scheme.surfaceVariant.luminance()) > 0.22f) {
        scheme.primary
    } else {
        scheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(84.dp)
            .containerTransformSource(
                key = resolvedKey,
                cornerRadius = 18.dp,
                coverModel = null,
            )
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Folder,
            contentDescription = stringResource(R.string.library_label_folder),
            tint = iconTint,
            modifier = Modifier.size(40.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemFolderList(
    folderName: String,
    songCount: Int,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit = {},
    isPinned: Boolean = false,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "bib-folder-${folderName.hashCode()}",
    )
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(anchor.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .combinedClickable(
                onClick = {
                    markContainerTransformTap(resolvedKey, null)
                    onClick()
                },
                onLongClick = { anchor.captureAndLaunch(onLongClick) }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ){
        FolderListIconBox(resolvedKey = resolvedKey)

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folderName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            MiniCapsule(
                icon = Icons.Rounded.MusicNote,
                text = stringResource(if (songCount == 1) R.string.song_count_singular else R.string.songs_count, songCount)
            )
        }

        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.cd_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemFolderListTodo(
    folderName: String,
    songCount: Int,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit = {},
    isPinned: Boolean = false,
    transitionKey: String? = null
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = transitionKey,
        defaultEntityKey = "bib-folder-todo-${folderName.hashCode()}",
    )
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(22.dp)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(anchor.modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f))
            .combinedClickable(
                onClick = {
                    markContainerTransformTap(resolvedKey, null)
                    onClick()
                },
                onLongClick = { anchor.captureAndLaunch(onLongClick) }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ){
        FolderListIconBox(resolvedKey = resolvedKey)

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folderName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            MiniCapsule(
                icon = Icons.Rounded.MusicNote,
                text = stringResource(if (songCount == 1) R.string.song_count_singular else R.string.songs_count, songCount)
            )
        }

        if (isPinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = stringResource(R.string.cd_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
