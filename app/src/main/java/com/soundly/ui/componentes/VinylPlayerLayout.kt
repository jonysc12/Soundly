package com.soundly.ui.componentes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.model.splitArtistNames
import com.soundly.feature.library.components.SongMenuSource
import androidx.compose.ui.geometry.Rect
import com.soundly.feature.library.components.MediaMenuPresentation
import com.soundly.feature.library.components.SongOverflowMenu
import com.soundly.player.PlaybackViewModel
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.ai.LocalOpenSoundlyChat
import com.soundly.ui.componentes.edit.SongEditSheet
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole

private const val VINYL_TINT_FRAME_MS = 100L

@Composable
internal fun VinylPlayerLayout(
    state: PlayerUiState,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSleepTimerSelected: (Int) -> Unit,
    onSleepTimerCancel: () -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onPlaySong: (Song) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (String, Long) -> Unit,
    onHideSong: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    userPlaylists: List<Playlist>,
    playlistMembershipBySong: Map<Long, Set<String>>,
    windowInsets: WindowInsets?,
    textAlignCentered: Boolean,
    marqueeTextEnabled: Boolean,
    showLyricsPreview: Boolean = true,
    colorScheme: PlayerColorScheme,
    containerColor: () -> Color,
    modifier: Modifier = Modifier,
) {
    var showSleepSheet by remember { mutableStateOf(false) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var menuOrigin by remember { mutableStateOf<Rect?>(null) }
    var showEditSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showDeviceSheet by remember { mutableStateOf(false) }
    val deviceSheetState = rememberDeviceControlSheetState()

    val currentSong = remember(state.queue, state.currentSongId) {
        state.queue.find { it.id == state.currentSongId }
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            endsAtMs = state.sleepTimerEndsAtMs,
            durationMs = state.sleepTimerDurationMs,
            onSelect = onSleepTimerSelected,
            onCancelTimer = onSleepTimerCancel,
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showMenuSheet && currentSong != null) {
        SongOverflowMenu(
            song = currentSong,
            source = SongMenuSource.Library,
            userPlaylists = userPlaylists,
            playlistIdsContainingSong = playlistMembershipBySong[currentSong.id] ?: emptySet(),
            isFavorite = state.isCurrentSongFavorite,
            showMenu = true,
            onDismissRequest = { showMenuSheet = false },
            onPlayNext = { onPlayNext(currentSong) },
            onAddToQueue = { onAddToQueue(currentSong) },
            onOpenAlbum = { onOpenAlbum(it); onCollapse() },
            onOpenArtist = { onArtistClick(it); onCollapse() },
            onAddToPlaylist = { onAddToPlaylist(it, currentSong.id) },
            onToggleFavorite = onToggleFavorite,
            onDeleteSong = { onHideSong(currentSong.id) },
            onOpenSleepTimer = { showSleepSheet = true },
            onViewQueue = { showQueueSheet = true },
            onOpenSoundlyAi = LocalOpenSoundlyChat.current,
            onEditClick = { showEditSheet = true },
            showDeleteOption = false,
            origin = menuOrigin,
            presentation = MediaMenuPresentation.PlayerPopover,
        )
    }

    if (showEditSheet && currentSong != null) {
        SongEditSheet(
            song = currentSong,
            onDismissRequest = { showEditSheet = false }
        )
    }

    val dismissDeviceSheet = remember { { showDeviceSheet = false } }
    DeviceControlSheet(
        isOpen = showDeviceSheet,
        onDismiss = dismissDeviceSheet,
        containerColor = colorScheme.containerColor,
        onColor = colorScheme.onColor,
        isCasting = state.isCasting,
        sheetState = deviceSheetState,
    )

    val playbackViewModel = hiltViewModel<PlaybackViewModel>()

    val playhead = rememberPlayhead(state)
    if (showQueueSheet) IsolatedScope {
        PlayerQueueSheet(
            isOpen = showQueueSheet,
            onDismiss = { showQueueSheet = false },
            queue = state.queue,
            currentSongId = state.currentSongId,
            currentSongIndex = state.currentSongIndex,
            isShuffleEnabled = state.isShuffleEnabled,
            repeatMode = state.repeatMode,
            isFavorite = state.isCurrentSongFavorite,
            onToggleShuffle = onToggleShuffle,
            onToggleFavorite = onToggleFavorite,
            onCycleRepeat = onCycleRepeat,
            onMoveItem = onMoveQueueItem,
            onPlaySong = onPlaySong,
            onPlayPause = onPlayPause,
            onSkipNext = onNext,
            isPlaying = state.isPlaying,
            title = state.title,
            artist = state.artist,
            artworkUri = state.artworkUri,
            durationMs = state.durationMs,
            position = playhead,
            containerColor = containerColor(),
            onColor = colorScheme.onColor,
            queueTiers = state.queueTiers,
            queueSourceTitle = state.queueSourceTitle,
            autoplayEnabled = state.autoplayEnabled,
            canUndoQueueChange = state.canUndoQueueChange,
            onJumpToIndex = playbackViewModel::jumpToQueueIndex,
            onRemoveItem = playbackViewModel::removeQueueItem,
            onRemoveItems = playbackViewModel::removeQueueItems,
            onClearUserQueue = playbackViewModel::clearUserQueue,
            onQueueTrack = playbackViewModel::queueTrackFromTimeline,
            onQueueTracks = playbackViewModel::queueTracksFromTimeline,
            onToggleAutoplay = playbackViewModel::toggleAutoplay,
            onUndoQueueChange = playbackViewModel::undoQueueChange,
            onDismissUndo = playbackViewModel::dismissQueueUndo,
            userPlaylists = userPlaylists,
            onAddSongsToPlaylist = { playlistId, songs ->
                songs.forEach { song -> onAddToPlaylist(playlistId, song.id) }
            },
        )
    }

    val lyricsViewModel = hiltViewModel<LyricsViewModel>()
    val lyricsStyle by lyricsViewModel.lyricsStyle.collectAsStateWithLifecycle()
    val videoAllowed by lyricsViewModel.playerVideoAllowed.collectAsStateWithLifecycle()
    val videoEnabled by lyricsViewModel.musicVideoEnabled.collectAsStateWithLifecycle()
    val animateArtwork by lyricsViewModel.playerAnimatedArtwork.collectAsStateWithLifecycle()
    val songArtists = remember(currentSong, state.artist) {
        currentSong?.artistNames?.takeIf { it.isNotEmpty() } ?: splitArtistNames(state.artist)
    }
    var showArtistDialog by remember(currentSong?.id) { mutableStateOf(false) }

    MochiDialog(
        visible = showArtistDialog,
        onDismissRequest = { showArtistDialog = false },
        title = stringResource(R.string.dialog_select_artist_title),
        dismissOnOutsideTap = true,
        actions = persistentListOf(
            MochiDialogAction(
                label = stringResource(R.string.button_cancel),
                role = MochiDialogActionRole.Cancel,
                onClick = { showArtistDialog = false },
            ),
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            songArtists.forEach { name ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            showArtistDialog = false
                            onArtistClick(com.soundly.data.model.generateArtistId(name))
                        }
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Person, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }

    VinylPlayerBody(
        state = state,
        song = currentSong,
        // Solo tiñe un poco los textos: con pasos sueltos el fundido se ve igual y no recompone el plato sin parar.
        tint = rememberSteppedColor(colorScheme.containerColor, frameMs = VINYL_TINT_FRAME_MS),
        stageTint = containerColor,
        videoAllowed = videoAllowed,
        videoEnabled = videoEnabled,
        animateArtwork = animateArtwork,
        onModeChanged = lyricsViewModel::setMusicVideoEnabled,
        onOpenMenu = { rect ->
            menuOrigin = rect
            showMenuSheet = true
        },
        onOpenQueue = { showQueueSheet = true },
        onOpenDevice = { showDeviceSheet = true },
        onArtistClick = {
            when {
                songArtists.size > 1 -> showArtistDialog = true
                songArtists.size == 1 -> onArtistClick(generateArtistId(songArtists.first()))
                currentSong != null -> onArtistClick(currentSong.artistId)
            }
        },
        onToggleFavorite = onToggleFavorite,
        onPlayPause = onPlayPause,
        onPrevious = onPrevious,
        onNext = onNext,
        onSeek = onSeek,
        textAlignCentered = textAlignCentered,
        marqueeTextEnabled = marqueeTextEnabled,
        showLyricsPreview = showLyricsPreview,
        lyricsStyle = lyricsStyle,
        onVocalLevelChange = playbackViewModel::setVocalLevel,
        positionNow = playbackViewModel::positionNowMs,
        modifier = modifier,
        covered = showQueueSheet || showDeviceSheet || showMenuSheet || showSleepSheet || showEditSheet || showArtistDialog,
        windowInsets = windowInsets ?: WindowInsets.safeDrawing,
    )
}
