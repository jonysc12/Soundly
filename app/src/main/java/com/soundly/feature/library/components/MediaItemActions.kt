package com.soundly.feature.library.components

import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiWavyProgressBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.ResultType
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.SubscriptionRepository
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.feature.biblioteca.BibliotecaUiPreferences
import com.soundly.player.PlaybackManager
import com.soundly.ui.componentes.listas.Cancion
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private val YT_THUMB_VIDEO_ID_REGEX = Regex("/(?:vi|vi_webp)/([A-Za-z0-9_-]{11})/")
private val YT_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
private val IGNORED_ALBUM_TITLES = setOf("Cloud Album", "Soundly Cloud", "Orem Cloud", "Oren Cloud", "<unknown>", "YouTube Music", "YouTube")
private val MediaActionArtworkShape = RoundedCornerShape(16.dp)

@Immutable
data class MediaNavigation(
    val openAlbum: (Song) -> Unit,
    val openArtist: (Song) -> Unit,
    val openCloudAlbum: (com.soundly.cloud.Album) -> Unit,
    val openQueue: () -> Unit,
    val openPlaylist: (Playlist) -> Unit,
)
val LocalMediaNavigation = staticCompositionLocalOf<MediaNavigation?> { null }

@Immutable
data class MediaActionRequest(val item: Any, val origin: Rect? = null, val onOpen: () -> Unit)
val LocalMediaActions = staticCompositionLocalOf<((MediaActionRequest) -> Unit)?> { null }
val LocalMediaActionPreparation = staticCompositionLocalOf<((() -> Unit) -> Unit)> { { action -> action() } }

class SongMenuTrigger(
    backing: MediaPreviewBacking = MediaPreviewBacking.Surface(),
) {
    internal val anchor = MediaMenuAnchor(backing)
    var open: (() -> Unit)? = null
}
val LocalSongMenuTrigger = staticCompositionLocalOf<SongMenuTrigger?> { null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.mediaItemClickable(
    item: Any,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    onMenuAt: ((Rect?) -> Unit)? = null,
    previewBacking: MediaPreviewBacking = MediaPreviewBacking.Freeform,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val anchor = remember(previewBacking) { MediaMenuAnchor(previewBacking) }
    return then(anchor.modifier).mediaItemClickable(
        item = item,
        anchor = anchor,
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        onMenuAt = onMenuAt,
        interactionSource = interactionSource,
    )
}

/** Con [interactionSource], el elemento pinta su propia pulsación y no lleva la onda de Material. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.mediaItemClickable(
    item: Any,
    anchor: MediaMenuAnchor,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    onMenuAt: ((Rect?) -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
): Modifier {
    val actions = LocalMediaActions.current
    val prepare = LocalMediaActionPreparation.current
    val haptic = LocalHapticFeedback.current
    return combinedClickable(
        interactionSource = interactionSource,
        indication = if (interactionSource == null) LocalIndication.current else null,
        enabled = enabled,
        onClick = onClick,
        onLongClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            anchor.captureAndLaunch { origin ->
                prepare {
                    when {
                        onMenuAt != null -> onMenuAt(origin)
                        onLongClick != null -> onLongClick()
                        else -> actions?.invoke(MediaActionRequest(item, origin, onClick))
                    }
                }
            }
        }
    )
}

@HiltViewModel
class MediaActionsViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val cloud: CloudRepository,
    private val player: PlaybackManager,
    private val sharing: SongSharing,
    private val subscriptions: SubscriptionRepository,
    private val localPlaylists: com.soundly.data.spotify.LocalCloudPlaylistStore,
    private val cacheDownloads: CacheDownloadRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val playlists = repository.userPlaylistsFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val favorites = repository.favoriteSongIdsFlow
    val memberships = repository.playlistMembershipBySongFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val singleDownloadProgress = cacheDownloads.singleSongDownloadProgress
    val singleDownloadedVideoIds = cacheDownloads.singleDownloadedVideoIds
    val allDownloadedVideoIds = cacheDownloads.allDownloadedVideoIds
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    val albumFavorites = repository.favoriteAlbumIdsFlow
    val artistFavorites = repository.favoriteArtistIdsFlow
    val followedArtists = subscriptions.subscribedIds

    suspend fun findAlbum(song: Song): com.soundly.cloud.Album? = withContext(Dispatchers.IO) {
        val videoId = youtubeShareUrl(song.path, cloud.findVideoIdByHash(song.id))?.substringAfter("v=")
        val cached = videoId?.let(cloud::getCachedSong)
        val title = sequenceOf(song.album, cached?.album.orEmpty()).firstOrNull {
            it.isNotBlank() && it !in IGNORED_ALBUM_TITLES
        } ?: com.soundly.cloud.getRealMetadata(song.title, song.artist, song.thumbnailUrl.orEmpty(), videoId).album
        if (title.isBlank()) return@withContext null
        val matches = cloud.search("$title ${song.artist}", com.soundly.cloud.SearchCategory.ALBUMS)
            .filterIsInstance<com.soundly.cloud.Album>()
            .filter { it.title.trim().equals(title.trim(), ignoreCase = true) }
        matches.firstOrNull { it.artist.equals(song.artist, ignoreCase = true) } ?: matches.singleOrNull()
    }

    fun share(song: Song) {
        viewModelScope.launch { sharing.share(song) }
    }

    fun resolveSong(item: Any): Song? = when (item) {
        is Song -> item
        is CloudHomeItem -> if (item.id.startsWith("local_song:")) {
            val targetId = item.id.substringAfter(':').toLongOrNull()
            if (targetId != null) repository.libraryCatalogFlow.value.songs.firstOrNull { it.id == targetId } else null
        } else if (item.type == ResultType.SONG || item.type == ResultType.VIDEO) {
            cloud.getCachedSong(item.id)?.let { mediaActionItem(it) as Song } ?: item.toActionSong()
        } else null
        is Cancion -> repository.resolveSongForActions(item.titulo, item.artista)
            ?: item.caratulaUri?.toString()?.let { image ->
                YT_THUMB_VIDEO_ID_REGEX.find(image)?.groupValues?.get(1)?.let { id ->
                    CloudHomeItem(id, item.titulo, item.artista, image, ResultType.SONG).toActionSong()
                }
            }
        else -> null
    }

    private suspend fun persist(song: Song) = withContext(Dispatchers.IO) {
        if (song.path.startsWith("http")) {
            if (song.id in repository.observeCloudTracks().first()) return@withContext
            val id = youtubeShareUrl(song.path, cloud.findVideoIdByHash(song.id))?.substringAfter("v=")
                ?: return@withContext
            repository.upsertCloudTrackFromCloudSong(
                com.soundly.cloud.Song(
                    id = id,
                    title = song.title,
                    artist = song.artist,
                    album = song.album,
                    thumbnailUrl = song.thumbnailUrl.orEmpty(),
                    duration = "",
                    videoUrl = "https://music.youtube.com/watch?v=$id",
                    streamUrl = null,
                    durationSeconds = song.duration / 1000L,
                )
            )
            checkNotNull(
                withTimeoutOrNull(5_000) {
                    repository.observeCloudTracks().first { song.id in it }
                }
            ) { "Song metadata is not available" }
        }
    }

    private fun songAction(song: Song, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                persist(song)
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.media_catalog_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun prepare(song: Song, action: () -> Unit) {
        songAction(song) { action() }
    }

    fun favorite(song: Song) {
        songAction(song) { repository.toggleSongFavorite(song.id) }
    }

    fun addToPlaylist(song: Song, id: String) {
        songAction(song) {
            if (!repository.addSongToPlaylist(id, song.id)) {
                Toast.makeText(context, R.string.media_catalog_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun removeFromPlaylist(song: Song, id: String) {
        songAction(song) {
            val videoIdHint = youtubeShareUrl(song.path, cloud.findVideoIdByHash(song.id))?.substringAfter("v=")
            if (!repository.removeSongFromPlaylist(id, song.id, videoIdHint = videoIdHint)) {
                Toast.makeText(context, R.string.playlist_remove_song_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deletePlaylist(playlistId: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val deleted = repository.deletePlaylist(playlistId)
            if (deleted) {
                runCatching { BibliotecaUiPreferences.removePin(context, "playlist", playlistId) }
            } else {
                Toast.makeText(context, R.string.playlist_delete_error, Toast.LENGTH_SHORT).show()
            }
            onResult(deleted)
        }
    }

    fun playNext(song: Song) {
        player.playNext(song)
    }

    fun queue(song: Song) {
        player.addToQueue(song)
    }

    private suspend fun collectionSongs(item: Any): List<Song> {
        val catalog = repository.libraryCatalogFlow.value
        when (item) {
            is Album -> catalog.songsByAlbumId[item.id]?.let { if (it.isNotEmpty()) return it }
            is Artist -> catalog.songsByArtistId[item.id]?.let { if (it.isNotEmpty()) return it }
            is FolderSummary -> return catalog.songsByFolderPath[item.path].orEmpty()
            is Playlist -> {
                if (item.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) {
                    val cached = cacheDownloads.getCachedSongs(CacheDownloadRepository.SINGLE_DOWNLOADS_KEY).orEmpty()
                    return cached.map { s ->
                        Song(
                            id = s.id.hashCode().toLong(),
                            title = s.title,
                            artist = s.artist,
                            artistId = 0L,
                            album = s.album,
                            albumId = 0L,
                            dateAdded = 0L,
                            duration = s.durationSeconds * 1000L,
                            path = s.streamUrl?.let { raw ->
                                if (raw.startsWith("file:", ignoreCase = true)) android.net.Uri.parse(raw).path ?: raw else raw
                            } ?: s.videoUrl.ifBlank { "https://music.youtube.com/watch?v=${s.id}" },
                            thumbnailUrl = s.thumbnailUrl,
                        )
                    }
                }
                val local = repository.getSongsForPlaylist(item.id).first()
                if (local.isNotEmpty() || item.id.startsWith("playlist_") || item.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) return local
            }
            is CloudHomeItem -> {
                if (item.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) {
                    val cached = cacheDownloads.getCachedSongs(CacheDownloadRepository.SINGLE_DOWNLOADS_KEY).orEmpty()
                    return cached.map { s ->
                        Song(
                            id = s.id.hashCode().toLong(),
                            title = s.title,
                            artist = s.artist,
                            artistId = 0L,
                            album = s.album,
                            albumId = 0L,
                            dateAdded = 0L,
                            duration = s.durationSeconds * 1000L,
                            path = s.streamUrl?.let { raw ->
                                if (raw.startsWith("file:", ignoreCase = true)) android.net.Uri.parse(raw).path ?: raw else raw
                            } ?: s.videoUrl.ifBlank { "https://music.youtube.com/watch?v=${s.id}" },
                            thumbnailUrl = s.thumbnailUrl,
                        )
                    }
                }
                if (item.id.startsWith("local_album:")) {
                    val albumId = item.id.substringAfter(':').toLongOrNull()
                    return if (albumId != null) catalog.songsByAlbumId[albumId].orEmpty() else emptyList()
                }
                if (item.id.startsWith("local_song:")) {
                    val songId = item.id.substringAfter(':').toLongOrNull()
                    return if (songId != null) catalog.songs.filter { it.id == songId } else emptyList()
                }
            }
        }
        val remote = when (item) {
            is Playlist -> localPlaylists.getPlaylist(item.id)?.songs ?: cloud.getPlaylistDetail(item.id, item.name, "")
            is Album -> cloud.resolveAlbumAudio(cloud.getAlbumDetail("", item.name, item.artist).songs)
            is Artist -> cloud.getArtistDetail(com.soundly.cloud.Artist("", item.name, item.artworkUri?.toString().orEmpty(), ""))?.songs.orEmpty()
            is CloudHomeItem -> when (item.type) {
                ResultType.ARTIST -> cloud.getArtistDetail(com.soundly.cloud.Artist(item.id, item.title, item.thumbnailUrl, item.videoUrl))?.songs.orEmpty()
                ResultType.PLAYLIST -> cloud.getPlaylistDetail(item.id, item.title, item.subtitle)
                ResultType.ALBUM -> cloud.resolveAlbumAudio(cloud.getAlbumDetail(item.id, item.title, item.subtitle).songs)
                else -> emptyList()
            }
            else -> emptyList()
        }
        remote.forEach { repository.upsertCloudTrackFromCloudSong(it) }
        return remote.map {
            Song(
                id = it.id.hashCode().toLong(),
                title = it.title,
                artist = it.artist,
                artistId = 0L,
                album = it.album,
                albumId = 0L,
                dateAdded = 0L,
                duration = it.durationSeconds * 1000L,
                path = "https://music.youtube.com/watch?v=" + it.id,
                thumbnailUrl = it.thumbnailUrl
            )
        }
    }

    fun playCollection(item: Any, shuffled: Boolean, queueOnly: Boolean = false, onReady: () -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            try {
                val songs = withContext(Dispatchers.IO) { collectionSongs(item) }
                if (songs.isEmpty()) {
                    Toast.makeText(context, R.string.media_no_tracks, Toast.LENGTH_SHORT).show()
                } else {
                    if (queueOnly) player.addToQueue(songs) else player.playCollection(songs, shuffled)
                    onReady()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.media_catalog_error, Toast.LENGTH_SHORT).show()
            } finally {
                _busy.value = false
            }
        }
    }

    fun canFavorite(item: Any): Boolean {
        val catalog = repository.libraryCatalogFlow.value
        return when (item) {
            is Album -> catalog.songsByAlbumId.containsKey(item.id) || catalog.albums.any { it.id == item.id }
            is Artist -> catalog.artistsById.containsKey(item.id)
            is CloudHomeItem -> item.type == ResultType.ARTIST && item.id.startsWith("UC")
            else -> false
        }
    }

    fun favoriteCollection(item: Any) {
        viewModelScope.launch {
            try {
                when (item) {
                    is Album -> repository.toggleAlbumFavorite(item.id)
                    is Artist -> repository.toggleArtistFavorite(item.id)
                    is CloudHomeItem -> if (item.type == ResultType.ARTIST) {
                        subscriptions.toggleSubscription(item.id, item.title, item.thumbnailUrl)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Toast.makeText(context, R.string.media_catalog_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun shareCollection(item: Any) {
        val title = when (item) {
            is Album -> item.name
            is Artist -> item.name
            is Playlist -> item.name
            is CloudHomeItem -> item.title
            is Cancion -> item.titulo
            else -> return
        }
        val search = "https://music.youtube.com/search?q=" + java.net.URLEncoder.encode(title, "UTF-8")
        val link = when {
            item is CloudHomeItem && item.id.isNotBlank() && !item.id.startsWith("local_") -> when (item.type) {
                ResultType.ARTIST -> "https://music.youtube.com/channel/" + item.id
                ResultType.PLAYLIST -> "https://music.youtube.com/playlist?list=" + item.id.removePrefix("VL")
                ResultType.ALBUM -> "https://music.youtube.com/browse/" + item.id
                else -> youtubeShareUrl(item.videoUrl, item.id) ?: search
            }
            item is Playlist && (item.id.startsWith("PL") || item.id.startsWith("VL") || item.id.startsWith("RD")) ->
                "https://music.youtube.com/playlist?list=" + item.id.removePrefix("VL")
            else -> search
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "$title\n$link")
                    },
                    context.getString(R.string.cd_share)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            Toast.makeText(context, R.string.media_share_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun hide(song: Song) {
        viewModelScope.launch { repository.hideSong(song.id) }
    }

    fun resolveYouTubeVideoId(song: Song): String? {
        val fromPath = youtubeShareUrl(song.path, cloud.findVideoIdByHash(song.id))?.substringAfter("v=")
        if (!fromPath.isNullOrBlank() && YT_VIDEO_ID_REGEX.matches(fromPath)) return fromPath
        return cloud.findVideoIdByHash(song.id)?.takeIf { YT_VIDEO_ID_REGEX.matches(it) }
    }

    fun downloadSong(song: Song) {
        val videoId = resolveYouTubeVideoId(song) ?: return
        val cached = cloud.getCachedSong(videoId)
        val cloudSong = com.soundly.cloud.Song(
            id = videoId,
            title = song.title.ifBlank { cached?.title.orEmpty() },
            artist = song.artist.ifBlank { cached?.artist.orEmpty() },
            album = song.album.ifBlank { cached?.album.orEmpty() },
            duration = cached?.duration.orEmpty(),
            thumbnailUrl = song.thumbnailUrl?.takeIf { it.isNotBlank() } ?: cached?.thumbnailUrl.orEmpty(),
            streamUrl = null,
            videoUrl = "https://music.youtube.com/watch?v=$videoId",
            durationSeconds = (song.duration / 1000L).takeIf { it > 0L } ?: cached?.durationSeconds ?: 0L,
        )
        viewModelScope.launch {
            runCatching { persist(song) }
            cacheDownloads.downloadSingleSong(cloudSong)
        }
    }

    fun cancelSongDownload(videoId: String) {
        cacheDownloads.cancelSingleSongDownload(videoId)
    }

    fun removeDownloadedSong(videoId: String) {
        cacheDownloads.removeSingleSong(videoId)
    }
}

internal fun CloudHomeItem.toActionSong() = Song(
    id = id.hashCode().toLong(),
    title = title,
    artist = subtitle,
    artistId = 0L,
    album = "",
    albumId = 0L,
    dateAdded = 0L,
    duration = 0L,
    path = "https://music.youtube.com/watch?v=" + id,
    thumbnailUrl = thumbnailUrl,
)

private fun mediaActionItem(item: Any): Any = when (item) {
    is com.soundly.cloud.Song -> Song(
        id = item.id.hashCode().toLong(),
        title = item.title,
        artist = item.artist,
        artistId = 0L,
        album = item.album,
        albumId = 0L,
        dateAdded = 0L,
        duration = item.durationSeconds * 1000L,
        path = "https://music.youtube.com/watch?v=${item.id}",
        thumbnailUrl = item.thumbnailUrl,
    )
    is com.soundly.cloud.Album -> CloudHomeItem(item.id, item.title, item.artist, item.thumbnailUrl, ResultType.ALBUM)
    is com.soundly.cloud.Artist -> CloudHomeItem(item.id, item.name, "", item.thumbnailUrl, ResultType.ARTIST, item.url)
    is com.soundly.cloud.Playlist -> CloudHomeItem(item.id, item.title, item.uploader, item.thumbnailUrl, ResultType.PLAYLIST)
    else -> item
}

@Composable
fun MediaItemActionsHost(
    request: MediaActionRequest?,
    onDismiss: () -> Unit,
    onOpenAlbum: (Song) -> Unit,
    onOpenArtist: (Song) -> Unit,
    onViewQueue: () -> Unit,
) {
    if (request == null) return
    MediaItemActionsHostContent(
        request = request,
        onDismiss = onDismiss,
        onOpenAlbum = onOpenAlbum,
        onOpenArtist = onOpenArtist,
        onViewQueue = onViewQueue
    )
}

@Composable
private fun MediaItemActionsHostContent(
    request: MediaActionRequest,
    onDismiss: () -> Unit,
    onOpenAlbum: (Song) -> Unit,
    onOpenArtist: (Song) -> Unit,
    onViewQueue: () -> Unit,
    viewModel: MediaActionsViewModel = hiltViewModel(),
) {
    val item = remember(request.item) { mediaActionItem(request.item) }
    val song = remember(item) { viewModel.resolveSong(item) }
    if (song != null) {
        val playlists by viewModel.playlists.collectAsStateWithLifecycle()
        val favorites by viewModel.favorites.collectAsStateWithLifecycle()
        val memberships by viewModel.memberships.collectAsStateWithLifecycle()
        SongOverflowMenu(
            song = song,
            source = SongMenuSource.Library,
            userPlaylists = playlists,
            playlistIdsContainingSong = memberships[song.id].orEmpty(),
            isFavorite = song.id in favorites,
            showMenu = true,
            onDismissRequest = onDismiss,
            onPlayNext = { viewModel.playNext(song) },
            onAddToQueue = { viewModel.queue(song) },
            onOpenAlbum = { onOpenAlbum(song) },
            onOpenArtist = { id ->
                onOpenArtist(
                    song.copy(
                        artistId = id,
                        artist = song.artistNames.firstOrNull { com.soundly.data.model.generateArtistId(it) == id } ?: song.artist
                    )
                )
            },
            onAddToPlaylist = { viewModel.addToPlaylist(song, it) },
            onRemoveFromPlaylist = { viewModel.removeFromPlaylist(song, it) },
            onToggleFavorite = { viewModel.favorite(song) },
            onDeleteSong = { viewModel.hide(song) },
            onViewQueue = onViewQueue,
            showDeleteOption = false,
            origin = request.origin,
        )
    } else {
        val title = when (item) {
            is Album -> item.name
            is Artist -> item.name
            is Playlist -> item.name
            is CloudHomeItem -> item.title
            is Cancion -> item.titulo
            else -> ""
        }
        val busy by viewModel.busy.collectAsStateWithLifecycle()
        val userPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
        val localAlbumFavorites by viewModel.albumFavorites.collectAsStateWithLifecycle()
        val localArtistFavorites by viewModel.artistFavorites.collectAsStateWithLifecycle()
        val followed by viewModel.followedArtists.collectAsStateWithLifecycle()
        var deleteRequested by remember(item) { mutableStateOf(false) }
        var showDeletePlaylistDialog by remember(item) { mutableStateOf(false) }
        LaunchedEffect(deleteRequested, showDeletePlaylistDialog) {
            if (deleteRequested && !showDeletePlaylistDialog) {
                delay(DIALOG_EXIT_MS)
                onDismiss()
            }
        }
        var isDeletingPlaylist by remember(item) { mutableStateOf(false) }
        val deletablePlaylist: Pair<String, String>? = remember(item, userPlaylists) {
            when (item) {
                is Playlist -> {
                    if (item.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) return@remember null
                    val cleanId = item.id.removePrefix("VL")
                    val isOwnedLocal = item.id.startsWith(MusicRepository.USER_PLAYLIST_ID_PREFIX) ||
                        item.id.startsWith(LocalCloudPlaylistStore.ID_PREFIX)
                    val isOwnedYt = cleanId.startsWith("PL") &&
                        userPlaylists.any { !it.isAutoGenerated && !it.isLikesPlaylist && it.id.removePrefix("VL") == cleanId }
                    if (!item.isAutoGenerated && !item.isLikesPlaylist && (isOwnedLocal || isOwnedYt)) {
                        item.id to item.name
                    } else null
                }
                is CloudHomeItem -> {
                    if (item.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID) return@remember null
                    if (item.type == ResultType.PLAYLIST) {
                        val cleanId = item.id.removePrefix("VL")
                        val owned = cleanId.startsWith("PL") &&
                            userPlaylists.any { !it.isAutoGenerated && !it.isLikesPlaylist && it.id.removePrefix("VL") == cleanId }
                        if (owned) item.id to item.title else null
                    } else null
                }
                else -> null
            }
        }
        val canPlay = item is Album || item is Artist || item is Playlist || item is CloudHomeItem
        val canFavorite = remember(item) { viewModel.canFavorite(item) }
        val favorite = when (item) {
            is Album -> item.id in localAlbumFavorites
            is Artist -> item.id in localArtistFavorites
            is CloudHomeItem -> item.id in followed
            else -> false
        }
        val subtitle = when (item) {
            is Album -> item.artist
            is Artist -> stringResource(R.string.label_artist)
            is Playlist -> stringResource(R.string.playlist_song_count, item.songCount)
            is CloudHomeItem -> item.subtitle
            is Cancion -> item.artista
            else -> ""
        }
        val artwork = when (item) {
            is Album -> item.artworkUri
            is Artist -> item.artworkUri
            is Playlist -> item.artworkUri
            is CloudHomeItem -> item.thumbnailUrl
            is Cancion -> item.caratulaUri
            else -> null
        }
        val isArtist = item is Artist || (item is CloudHomeItem && item.type == ResultType.ARTIST)
        val fallbackIcon = when {
            isArtist -> Icons.Rounded.Person
            item is Album || (item is CloudHomeItem && item.type == ResultType.ALBUM) -> Icons.Rounded.Album
            item is Playlist || (item is CloudHomeItem && item.type == ResultType.PLAYLIST) -> Icons.AutoMirrored.Rounded.QueueMusic
            else -> Icons.Rounded.MusicNote
        }
        // El menú es una ventana aparte que taparía el diálogo: se retira en cuanto se pide borrar.
        if (!deleteRequested) MediaContextMenuDialog(
            itemKey = item,
            onDismissRequest = onDismiss,
            origin = request.origin,
            header = { close ->
                MediaContextMenuHeader(
                    title = title,
                    subtitle = subtitle,
                    artwork = artwork,
                    fallbackIcon = fallbackIcon,
                    artworkShape = if (isArtist) CircleShape else MediaActionArtworkShape,
                    onClose = close,
                )
            },
        ) {
            item(key = "open_details", contentType = "menu_item") {
                MenuItemWithIcon(
                    stringResource(R.string.media_open_details),
                    Icons.Rounded.OpenInNew,
                    onClick = { onDismiss(); request.onOpen() },
                )
            }
            if (busy) item(key = "busy_progress", contentType = "progress") {
                MochiWavyProgressBar(
                    progress = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            if (canPlay) {
                item(key = "play_all", contentType = "menu_item") {
                    MenuItemWithIcon(
                        stringResource(R.string.profile_play_all),
                        Icons.Rounded.PlayArrow,
                        enabled = !busy,
                        onClick = { viewModel.playCollection(item, false, onReady = onDismiss) }
                    )
                }
                item(key = "shuffle", contentType = "menu_item") {
                    MenuItemWithIcon(
                        stringResource(R.string.library_btn_shuffle),
                        Icons.Rounded.Shuffle,
                        enabled = !busy,
                        onClick = { viewModel.playCollection(item, true, onReady = onDismiss) }
                    )
                }
                item(key = "add_to_queue", contentType = "menu_item") {
                    MenuItemWithIcon(
                        stringResource(R.string.media_add_to_queue),
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        enabled = !busy,
                        onClick = { viewModel.playCollection(item, false, queueOnly = true, onReady = onDismiss) }
                    )
                }
            }
            if (canFavorite) item(key = "favorite", contentType = "menu_item") {
                MenuItemWithIcon(
                    stringResource(if (favorite) R.string.menu_remove_from_favorites else R.string.cd_add_to_favorites),
                    Icons.Rounded.Favorite,
                    onClick = { viewModel.favoriteCollection(item); onDismiss() }
                )
            }
            item(key = "share", contentType = "menu_item") {
                MenuItemWithIcon(
                    stringResource(R.string.cd_share),
                    Icons.Rounded.Share,
                    onClick = { viewModel.shareCollection(item); onDismiss() }
                )
            }
            if (deletablePlaylist != null) item(key = "delete_playlist", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = stringResource(R.string.menu_delete_playlist),
                    icon = Icons.Rounded.Delete,
                    tintOverride = MaterialTheme.colorScheme.error,
                    onClick = {
                        showDeletePlaylistDialog = true
                        deleteRequested = true
                    }
                )
            }
        }
        deletablePlaylist?.let { targetPlaylist ->
            MochiDialog(
                visible = showDeletePlaylistDialog,
                onDismissRequest = { if (!isDeletingPlaylist) showDeletePlaylistDialog = false },
                dismissOnBack = !isDeletingPlaylist,
                title = stringResource(R.string.dialog_delete_playlist_title),
                message = stringResource(R.string.dialog_delete_playlist_message, targetPlaylist.second),
                actions = persistentListOf(
                    MochiDialogAction(
                        label = stringResource(R.string.button_cancel),
                        role = MochiDialogActionRole.Cancel,
                        enabled = !isDeletingPlaylist,
                        onClick = { showDeletePlaylistDialog = false },
                    ),
                    MochiDialogAction(
                        label = stringResource(R.string.button_delete),
                        role = MochiDialogActionRole.Destructive,
                        enabled = !isDeletingPlaylist,
                        onClick = {
                            isDeletingPlaylist = true
                            viewModel.deletePlaylist(targetPlaylist.first) {
                                isDeletingPlaylist = false
                                showDeletePlaylistDialog = false
                                onDismiss()
                            }
                        },
                    ),
                ),
            )
        }
    }
}
