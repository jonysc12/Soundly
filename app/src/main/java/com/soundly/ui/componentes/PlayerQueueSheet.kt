package com.soundly.ui.componentes

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.player.QueueTier

/**
 * Hoja de cola para los estilos **Clásico**, **Plano** y la vista global de cola.
 * La cabecera, el mini reproductor, los controles y los colores son los del estilo clásico; la lista es la misma
 * [InlineQueue] del estilo moderno, así que ambos comparten filas, secciones, gestos y selección múltiple.
 */
@Composable
fun PlayerQueueSheet(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    queue: List<Song>,
    currentSongId: Long?,
    currentSongIndex: Int,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    isFavorite: Boolean,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    onMoveItem: (from: Int, to: Int) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    isPlaying: Boolean,
    title: String,
    artist: String,
    artworkUri: Uri?,
    durationMs: Long,
    position: () -> Long,
    containerColor: Color,
    onColor: Color,
    queueTiers: List<QueueTier> = emptyList(),
    queueSourceTitle: String? = null,
    autoplayEnabled: Boolean = true,
    canUndoQueueChange: Boolean = false,
    onJumpToIndex: ((Int) -> Unit)? = null,
    onRemoveItem: ((Int) -> Unit)? = null,
    onRemoveItems: ((List<Int>) -> Unit)? = null,
    onClearUserQueue: (() -> Unit)? = null,
    onQueueTrack: ((Int, Boolean) -> Unit)? = null,
    onQueueTracks: ((List<Int>, Boolean) -> Unit)? = null,
    onToggleAutoplay: (() -> Unit)? = null,
    onUndoQueueChange: (() -> Unit)? = null,
    onDismissUndo: (() -> Unit)? = null,
    userPlaylists: List<Playlist> = emptyList(),
    onAddSongsToPlaylist: ((String, List<Song>) -> Unit)? = null,
) {
    if (!isOpen) return

    val resolvedCurrentIndex = remember(queue, currentSongIndex, currentSongId) {
        when {
            currentSongIndex in queue.indices -> currentSongIndex
            currentSongId != null -> queue.indexOfFirst { it.id == currentSongId }
            else -> -1
        }
    }

    SoundlyMochiSheet(
        title = stringResource(R.string.menu_playback_queue),
        onDismissRequest = onDismiss,
        expanded = true,
        scrollable = false,
        color = containerColor,
        header = { close ->
            QueueHeader(
                onDismiss = close,
                onColor = onColor,
            )
        },
    ) {
        Column(Modifier.padding(horizontal = SheetGutter)) {
            QueueNowPlayingSection(
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                artworkUri = artworkUri,
                durationMs = durationMs,
                position = position,
                onPlayPause = onPlayPause,
                onSkipNext = onSkipNext,
                onColor = onColor,
            )
            QueueSecondarySection(
                isShuffleEnabled = isShuffleEnabled,
                repeatMode = repeatMode,
                isFavorite = isFavorite,
                autoplayEnabled = autoplayEnabled,
                onToggleShuffle = onToggleShuffle,
                onToggleFavorite = onToggleFavorite,
                onCycleRepeat = onCycleRepeat,
                onToggleAutoplay = onToggleAutoplay,
                onColor = onColor,
            )
        }
        InlineQueue(
            queue = queue,
            currentIndex = resolvedCurrentIndex,
            tiers = queueTiers,
            onJumpTo = { index -> if (onJumpToIndex != null) onJumpToIndex(index) else queue.getOrNull(index)?.let(onPlaySong) },
            onRemove = { index -> onRemoveItem?.invoke(index) },
            onMove = onMoveItem,
            onClear = { onClearUserQueue?.invoke() },
            queueSourceTitle = queueSourceTitle,
            autoplayEnabled = autoplayEnabled,
            onToggleAutoplay = onToggleAutoplay,
            onQueueTrack = onQueueTrack,
            onQueueTracks = onQueueTracks,
            onRemoveMultiple = onRemoveItems,
            canUndo = canUndoQueueChange,
            onUndo = onUndoQueueChange,
            onDismissUndo = onDismissUndo,
            userPlaylists = userPlaylists,
            onAddSongsToPlaylist = onAddSongsToPlaylist,
            bleedParentGutter = false,
            contentColor = onColor,
            accentColor = onColor,
            surfaceColor = remember(containerColor, onColor) { onColor.copy(alpha = 0.12f).compositeOver(containerColor) },
            gutter = SheetGutter,
            bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            keepScrollInside = false,
            stagedEntrance = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QueueHeader(
    onDismiss: () -> Unit,
    onColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.button_close), tint = onColor)
        }
        Text(
            text = stringResource(R.string.menu_playback_queue),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = onColor,
        )
        Box(Modifier.size(48.dp))
    }
}

@Composable
private fun QueueNowPlayingSection(
    title: String,
    artist: String,
    isPlaying: Boolean,
    artworkUri: Uri?,
    durationMs: Long,
    position: () -> Long,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onColor: Color,
) {
    Box(
        modifier = Modifier
            .height(72.dp)
            .fillMaxWidth(),
    ) {
        MiniPlayerBody(
            metadata = MiniPlayerMetadata(
                songName = title,
                artistName = artist,
                isPlaying = isPlaying,
                artwork = artworkUri ?: R.drawable.carga,
            ),
            onPlayPauseClick = onPlayPause,
            onNextClick = onSkipNext,
            textColor = onColor,
            subTextColor = onColor.copy(alpha = 0.7f),
            buttonBg = onColor.copy(alpha = 0.12f),
            buttonIconColor = onColor,
            progress = remember(position, durationMs) { { playheadFraction(position(), durationMs) } },
        )
    }
}

@Composable
private fun QueueSecondarySection(
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    isFavorite: Boolean,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: (() -> Unit)?,
    onColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            PlayerSecondaryControls(
                isShuffleEnabled = isShuffleEnabled,
                repeatMode = repeatMode,
                isFavorite = isFavorite,
                onToggleShuffle = onToggleShuffle,
                onToggleFavorite = onToggleFavorite,
                onCycleRepeat = onCycleRepeat,
                onColor = onColor,
                compact = false,
                horizontalArrangement = Arrangement.Start,
            )
        }
        if (onToggleAutoplay != null) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (autoplayEnabled) onColor.copy(alpha = 0.18f)
                        else onColor.copy(alpha = 0.07f),
                    )
                    .clickable(onClick = onToggleAutoplay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AllInclusive,
                    contentDescription = stringResource(R.string.queue_autoplay_title),
                    tint = if (autoplayEnabled) onColor else onColor.copy(alpha = 0.48f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
