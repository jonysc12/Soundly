package com.soundly.ui.componentes

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.player.QueueTier
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private sealed interface ClassicQueueEntry {
    val key: String

    data class Header(
        override val key: String,
        val title: String,
        val isAutoplay: Boolean = false,
        val showClear: Boolean = false,
    ) : ClassicQueueEntry

    data class Track(
        override val key: String,
        val song: Song,
        val timelineIndex: Int,
        val section: QueueSection?,
        val isCurrent: Boolean,
        val isHistory: Boolean,
    ) : ClassicQueueEntry
}

/**
 * Hoja de cola para los estilos **Clásico**, **Plano** y la vista global de cola.
 * Conserva intacto el diseño original de Soundly (`QueueHeader` + `MiniPlayerBody` +
 * `PlayerSecondaryControls` + tarjetas `QueueItem` de 56dp), organizado con la lógica
 * completa de niveles (Historial, Reproduciendo ahora, Siguiente en la cola, Contexto y Autoplay).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    positionMs: Long,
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
    onToggleAutoplay: (() -> Unit)? = null,
    onUndoQueueChange: (() -> Unit)? = null,
    userPlaylists: List<Playlist> = emptyList(),
    onAddSongsToPlaylist: ((String, List<Song>) -> Unit)? = null,
) {
    if (!isOpen) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resolvedCurrentIndex = remember(queue, currentSongIndex, currentSongId) {
        when {
            currentSongIndex in queue.indices -> currentSongIndex
            currentSongId != null -> queue.indexOfFirst { it.id == currentSongId }
            else -> -1
        }
    }

    val historyHeaderTitle = stringResource(R.string.queue_previously_played)
    val userHeaderTitle = stringResource(R.string.queue_next_in_queue)
    val contextHeaderTitle = if (!queueSourceTitle.isNullOrBlank()) {
        stringResource(R.string.queue_next_from, queueSourceTitle)
    } else {
        stringResource(R.string.queue_playing_next)
    }
    val autoplayHeaderTitle = stringResource(R.string.queue_autoplay_title)

    val sourceEntries = remember(
        queue,
        queueTiers,
        resolvedCurrentIndex,
        historyHeaderTitle,
        userHeaderTitle,
        contextHeaderTitle,
        autoplayHeaderTitle,
        autoplayEnabled,
    ) {
        val split = splitQueue(queue, queueTiers, resolvedCurrentIndex)
        buildList<ClassicQueueEntry> {
            if (split.history.isNotEmpty()) {
                add(ClassicQueueEntry.Header(key = "hdr_history", title = historyHeaderTitle))
                split.history.forEach { t ->
                    add(
                        ClassicQueueEntry.Track(
                            key = t.key,
                            song = t.song,
                            timelineIndex = t.timelineIndex,
                            section = null,
                            isCurrent = false,
                            isHistory = true,
                        )
                    )
                }
            }
            if (resolvedCurrentIndex in queue.indices) {
                val currentSong = queue[resolvedCurrentIndex]
                add(
                    ClassicQueueEntry.Track(
                        key = "current_${currentSong.id}_$resolvedCurrentIndex",
                        song = currentSong,
                        timelineIndex = resolvedCurrentIndex,
                        section = null,
                        isCurrent = true,
                        isHistory = false,
                    )
                )
            }
            if (split.user.isNotEmpty()) {
                add(
                    ClassicQueueEntry.Header(
                        key = "hdr_user",
                        title = userHeaderTitle,
                        showClear = onClearUserQueue != null,
                    )
                )
                split.user.forEach { t ->
                    add(
                        ClassicQueueEntry.Track(
                            key = t.key,
                            song = t.song,
                            timelineIndex = t.timelineIndex,
                            section = QueueSection.USER,
                            isCurrent = false,
                            isHistory = false,
                        )
                    )
                }
            }
            if (split.context.isNotEmpty()) {
                add(ClassicQueueEntry.Header(key = "hdr_context", title = contextHeaderTitle))
                split.context.forEach { t ->
                    add(
                        ClassicQueueEntry.Track(
                            key = t.key,
                            song = t.song,
                            timelineIndex = t.timelineIndex,
                            section = QueueSection.CONTEXT,
                            isCurrent = false,
                            isHistory = false,
                        )
                    )
                }
            }
            if (split.autoplay.isNotEmpty()) {
                add(
                    ClassicQueueEntry.Header(
                        key = "hdr_autoplay",
                        title = autoplayHeaderTitle,
                        isAutoplay = true,
                    )
                )
                split.autoplay.forEach { t ->
                    add(
                        ClassicQueueEntry.Track(
                            key = t.key,
                            song = t.song,
                            timelineIndex = t.timelineIndex,
                            section = QueueSection.AUTOPLAY,
                            isCurrent = false,
                            isHistory = false,
                        )
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = containerColor,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        modifier = Modifier.fillMaxSize(),
    ) {
        val lazyListState = rememberLazyListState()

        // Lista local para animar el reordenamiento en vivo sin saltar índices entre secciones.
        var entries by remember(sourceEntries) { mutableStateOf(sourceEntries) }
        var dragTimelineSpan by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        var draggedTrackKey by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(isOpen) {
            if (isOpen) {
                val currentEntryIdx = entries.indexOfFirst { it is ClassicQueueEntry.Track && it.isCurrent }
                if (currentEntryIdx > 0) {
                    lazyListState.scrollToItem(currentEntryIdx)
                }
            }
        }

        val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
            val fromEntry = entries.getOrNull(from.index) as? ClassicQueueEntry.Track ?: return@rememberReorderableLazyListState
            val toEntry = entries.getOrNull(to.index) as? ClassicQueueEntry.Track ?: return@rememberReorderableLazyListState
            val section = fromEntry.section ?: return@rememberReorderableLazyListState
            if (toEntry.section != section) return@rememberReorderableLazyListState

            val startTimeline = dragTimelineSpan?.first ?: fromEntry.timelineIndex
            val activeKey = draggedTrackKey ?: fromEntry.key.also { draggedTrackKey = it }
            val reordered = entries.toMutableList().apply {
                val moved = removeAt(from.index)
                add(to.index, moved)
            }
            entries = reordered

            // Calcula el destino real en el timeline a partir del orden resultante dentro de la sección
            // (invariante incluso si el usuario sube y baja varias veces antes de soltar).
            val sectionTracks = reordered.filterIsInstance<ClassicQueueEntry.Track>().filter { it.section == section }
            val minTimeline = sectionTracks.minOfOrNull { it.timelineIndex } ?: startTimeline
            val posInSection = sectionTracks.indexOfFirst { it.key == activeKey }.coerceAtLeast(0)
            dragTimelineSpan = startTimeline to (minTimeline + posInSection)
        }

        // Sincronizar el movimiento real con PlaybackManager una sola vez al soltar la fila.
        LaunchedEffect(reorderableState.isAnyItemDragging) {
            if (!reorderableState.isAnyItemDragging) {
                dragTimelineSpan?.let { (fromTimeline, toTimeline) ->
                    if (fromTimeline != toTimeline) {
                        onMoveItem(fromTimeline, toTimeline)
                    }
                }
                dragTimelineSpan = null
                draggedTrackKey = null
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
            ) {
                QueueHeader(onDismiss, onColor)

                QueueNowPlayingSection(
                    title = title,
                    artist = artist,
                    isPlaying = isPlaying,
                    artworkUri = artworkUri,
                    durationMs = durationMs,
                    positionMs = positionMs,
                    onPlayPause = onPlayPause,
                    onSkipNext = onSkipNext,
                    onColor = onColor,
                    containerColor = containerColor,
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

                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 36.dp),
                ) {
                    items(
                        items = entries,
                        key = { it.key },
                        contentType = { entry ->
                            when (entry) {
                                is ClassicQueueEntry.Header -> "header"
                                is ClassicQueueEntry.Track -> "track"
                            }
                        },
                    ) { entry ->
                        when (entry) {
                            is ClassicQueueEntry.Header -> {
                                ClassicQueueSectionHeader(
                                    title = entry.title,
                                    isAutoplay = entry.isAutoplay,
                                    showClear = entry.showClear,
                                    onColor = onColor,
                                    onClear = { onClearUserQueue?.invoke() },
                                )
                            }

                            is ClassicQueueEntry.Track -> {
                                val canDrag = entry.section != null
                                val canSwipeRemove = onRemoveItem != null && !entry.isCurrent && !reorderableState.isAnyItemDragging
                                val currentEntry by rememberUpdatedState(entry)
                                val currentOnRemove by rememberUpdatedState(onRemoveItem)

                                ReorderableItem(
                                    state = reorderableState,
                                    key = entry.key,
                                    enabled = canDrag,
                                ) { isDragging ->
                                    val elevation by animateDpAsState(
                                        targetValue = if (isDragging) 14.dp else 0.dp,
                                        label = "dragElevation",
                                    )
                                    val rowContent: @Composable () -> Unit = {
                                        Box(
                                            modifier = Modifier
                                                .shadow(elevation, shape = RoundedCornerShape(16.dp))
                                                .background(
                                                    if (isDragging) containerColor.copy(alpha = 0.96f) else Color.Transparent,
                                                    shape = RoundedCornerShape(16.dp),
                                                ),
                                        ) {
                                            QueueItem(
                                                song = entry.song,
                                                isCurrent = entry.isCurrent,
                                                dimmed = entry.isHistory,
                                                showDragHandle = canDrag,
                                                onColor = onColor,
                                                onClick = {
                                                    if (onJumpToIndex != null) {
                                                        onJumpToIndex(entry.timelineIndex)
                                                    } else {
                                                        onPlaySong(entry.song)
                                                    }
                                                },
                                                dragHandleModifier = if (canDrag) {
                                                    Modifier.draggableHandle()
                                                } else {
                                                    Modifier
                                                },
                                                modifier = if (canDrag) {
                                                    Modifier.longPressDraggableHandle()
                                                } else {
                                                    Modifier
                                                },
                                            )
                                        }
                                    }

                                    if (canSwipeRemove) {
                                        val dismissState = rememberSwipeToDismissBoxState(
                                            confirmValueChange = { value ->
                                                val idx = currentEntry.timelineIndex
                                                if (value == SwipeToDismissBoxValue.EndToStart && idx in queue.indices && idx != resolvedCurrentIndex) {
                                                    currentOnRemove?.invoke(idx)
                                                    true
                                                } else {
                                                    false
                                                }
                                            },
                                        )
                                        SwipeToDismissBox(
                                            state = dismissState,
                                            enableDismissFromStartToEnd = false,
                                            enableDismissFromEndToStart = true,
                                            backgroundContent = {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(vertical = 4.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(Color(0xFFE35B67).copy(alpha = 0.20f))
                                                        .padding(horizontal = 20.dp),
                                                    contentAlignment = Alignment.CenterEnd,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Delete,
                                                        contentDescription = stringResource(R.string.queue_remove_action),
                                                        tint = Color(0xFFE35B67),
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            },
                                            content = { rowContent() },
                                        )
                                    } else {
                                        rowContent()
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Píldora flotante temporal de Deshacer (desaparece sola a los 6s)
            androidx.compose.animation.AnimatedVisibility(
                visible = canUndoQueueChange && onUndoQueueChange != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = onColor.copy(alpha = 0.14f),
                    shadowElevation = 6.dp,
                    modifier = Modifier.clickable { onUndoQueueChange?.invoke() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = null,
                            tint = onColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.queue_undo),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = onColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueHeader(onDismiss: () -> Unit, onColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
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
    positionMs: Long,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onColor: Color,
    containerColor: Color,
) {
    val progress = remember(positionMs, durationMs) {
        if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    }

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
            progress = { progress },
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

@Composable
private fun ClassicQueueSectionHeader(
    title: String,
    isAutoplay: Boolean,
    showClear: Boolean,
    onColor: Color,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isAutoplay) {
            Icon(
                imageVector = Icons.Rounded.AllInclusive,
                contentDescription = null,
                tint = onColor.copy(alpha = 0.65f),
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = onColor.copy(alpha = 0.65f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showClear) {
            Text(
                text = stringResource(R.string.queue_clear),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = onColor.copy(alpha = 0.78f),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun QueueItem(
    song: Song,
    isCurrent: Boolean,
    onColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    showDragHandle: Boolean = true,
    dragHandleModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val artworkUri = remember(song.albumId, song.thumbnailUrl) {
        song.artworkUri
    }

    Surface(
        color = if (isCurrent) onColor.copy(alpha = 0.15f) else Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .alpha(if (dimmed) 0.72f else 1f)
            .mediaItemClickable(song, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .padding(10.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(onColor.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(artworkUri)
                        .crossfade(true)
                        .allowHardware(true)
                        .build(),
                    contentDescription = null,
                    error = painterResource(R.drawable.carga),
                    placeholder = painterResource(R.drawable.carga),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = onColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = onColor.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showDragHandle) {
                Box(
                    modifier = dragHandleModifier
                        .size(width = 36.dp, height = 44.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.cd_reorder),
                        tint = onColor.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
