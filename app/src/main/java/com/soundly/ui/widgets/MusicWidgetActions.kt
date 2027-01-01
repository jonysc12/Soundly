package com.soundly.ui.widgets

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.PlaybackManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@UnstableApi
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playbackManager(): PlaybackManager
    fun musicRepository(): MusicRepository
    fun userSettingsRepository(): UserSettingsRepository
    fun cloudRepository(): CloudRepository
}

@UnstableApi
class PlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.playPause()
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.next()
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class PreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.previous()
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class ToggleFavoriteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.toggleCurrentSongFavorite()
        }
        syncPlayerWidgetsSnapshot(context, pm)
        WidgetSessionLoader.invalidate()
        WidgetCatalogLoader.refreshAllCatalogWidgets(context, forceReload = true)
    }
}

@UnstableApi
class ToggleShuffleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.toggleShuffle()
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class CycleRepeatAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        withContext(Dispatchers.Main) {
            pm.cycleRepeatMode()
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class PlaySongAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val songId = parameters[KEY_SONG_ID] ?: return
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        val repo = entryPoint.musicRepository()
        val queue = pm.uiState.value.queue
        val inQueue = queue.find { it.id == songId }
        if (inQueue != null) {
            withContext(Dispatchers.Main) {
                pm.play(inQueue, queue)
            }
            syncPlayerWidgetsSnapshot(context, pm)
            return
        }
        val allSongs = runCatching { repo.getSongs() }.getOrDefault(emptyList())
        val fallback = allSongs.find { it.id == songId }
        if (fallback != null) {
            withContext(Dispatchers.Main) {
                pm.play(fallback, allSongs)
            }
            syncPlayerWidgetsSnapshot(context, pm)
        }
    }

    companion object {
        val KEY_SONG_ID = ActionParameters.Key<Long>("song_id")
    }
}

@UnstableApi
class PlayCatalogSongAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val songId = parameters[KEY_SONG_ID] ?: return
        val source = parameters[KEY_SOURCE] ?: SOURCE_RECENTS
        val isCloud = parameters[KEY_IS_CLOUD] ?: false
        val cloudId = parameters[KEY_CLOUD_ID].orEmpty()
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        val repo = entryPoint.musicRepository()
        val cloud = entryPoint.cloudRepository()
        val sourceTitle = when (source) {
            SOURCE_TOP -> context.getString(R.string.widget_top_songs_title)
            SOURCE_FAVORITES -> context.getString(R.string.widget_favorites_title)
            else -> context.getString(R.string.widget_recents_title)
        }

        if (isCloud && cloudId.isNotBlank()) {
            val videoUrl = parameters[KEY_VIDEO_URL].orEmpty().ifBlank { "https://www.youtube.com/watch?v=$cloudId" }
            val title = parameters[KEY_TITLE].orEmpty().ifBlank { "Track" }
            val artist = parameters[KEY_ARTIST].orEmpty()
            val thumb = parameters[KEY_THUMB].orEmpty()
            val resolved = withTimeoutOrNull(4_500) {
                runCatching { cloud.resolveSingleUrlFast(videoUrl) }.getOrNull()
            }
            val cloudSong = resolved ?: com.soundly.cloud.Song(
                id = cloudId,
                title = title,
                artist = artist,
                album = "YouTube Music",
                duration = "",
                thumbnailUrl = thumb,
                streamUrl = null,
                videoUrl = videoUrl,
                durationSeconds = 0L,
            )
            runCatching { repo.upsertCloudTrackFromCloudSong(cloudSong) }
            val target = cloudSong.toWidgetLocalSong()
            withContext(Dispatchers.Main) {
                pm.play(target, listOf(target), sourceTitle = sourceTitle)
            }
            syncPlayerWidgetsSnapshot(context, pm)
            return
        }

        val session = WidgetSessionLoader.load(context)
        val profileId = session.profileScope
        val includeRemoteLikes = session.isYouTubeSignedIn
        val list = when (source) {
            SOURCE_TOP -> runCatching { repo.observeTopSongs(profileId, 25).first() }.getOrDefault(emptyList())
            SOURCE_FAVORITES -> runCatching {
                repo.observeResolvedFavoriteSongs(profileId, includeActiveRemoteLikes = includeRemoteLikes).first()
            }.getOrDefault(emptyList())
            else -> runCatching { repo.observeRecentSongs(profileId, 25).first() }.getOrDefault(emptyList())
        }.ifEmpty {
            if (session.kind == WidgetSessionKind.OFFLINE || session.onlineFolderNavEnabled) {
                runCatching { repo.getSongs() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
        val target = list.find { it.id == songId } ?: list.firstOrNull() ?: return
        withContext(Dispatchers.Main) {
            pm.play(target, list, sourceTitle = sourceTitle)
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }

    companion object {
        val KEY_SONG_ID = ActionParameters.Key<Long>("song_id")
        val KEY_SOURCE = ActionParameters.Key<String>("catalog_source")
        val KEY_IS_CLOUD = ActionParameters.Key<Boolean>("is_cloud")
        val KEY_CLOUD_ID = ActionParameters.Key<String>("cloud_id")
        val KEY_VIDEO_URL = ActionParameters.Key<String>("video_url")
        val KEY_TITLE = ActionParameters.Key<String>("song_title")
        val KEY_ARTIST = ActionParameters.Key<String>("song_artist")
        val KEY_THUMB = ActionParameters.Key<String>("song_thumb")
        const val SOURCE_RECENTS = "recents"
        const val SOURCE_TOP = "top"
        const val SOURCE_FAVORITES = "favorites"
    }
}

@UnstableApi
class PlayPlaylistAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val playlistId = parameters[KEY_PLAYLIST_ID] ?: return
        val shuffle = parameters[KEY_SHUFFLE] ?: false
        val playlistName = parameters[KEY_PLAYLIST_NAME].orEmpty()
        val thumb = parameters[KEY_THUMB].orEmpty()
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        val repo = entryPoint.musicRepository()
        val cloud = entryPoint.cloudRepository()
        val session = WidgetSessionLoader.load(context)
        val profileId = session.profileScope

        val isLikes = playlistId == MusicRepository.LIKED_SONGS_PLAYLIST_ID ||
            playlistId.removePrefix("VL") == "LM"
        val isCloudPl = playlistId.startsWith("VL") || playlistId == "LM" || (parameters[KEY_IS_CLOUD] == true)

        val songs = if (isLikes) {
            runCatching {
                repo.observeResolvedFavoriteSongs(profileId, includeActiveRemoteLikes = session.isYouTubeSignedIn).first()
            }.getOrDefault(emptyList())
        } else if (isCloudPl && session.isOnline) {
            val remote = withTimeoutOrNull(6_000) {
                runCatching { cloud.getPlaylistDetail(playlistId, playlistName, "") }.getOrDefault(emptyList())
            }.orEmpty()
            remote.onEach { runCatching { repo.upsertCloudTrackFromCloudSong(it) } }
                .map { it.toWidgetLocalSong() }
        } else {
            runCatching { repo.observeSongsInPlaylist(profileId, playlistId).first() }
                .getOrDefault(emptyList())
        }

        if (songs.isEmpty()) {
            Log.d("MusicWidgetActions", "Playlist $playlistId is empty; opening app")
            val dest = if (isCloudPl && !isLikes) {
                WidgetDestination.CloudPlaylist(playlistId, playlistName, thumb)
            } else {
                WidgetDestination.Playlist(playlistId)
            }
            context.startActivity(WidgetLaunchRequests.createIntent(context, dest))
            return
        }
        withContext(Dispatchers.Main) {
            pm.playCollection(songs, startShuffled = shuffle, sourceTitle = playlistName.ifBlank { null })
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }

    companion object {
        val KEY_PLAYLIST_ID = ActionParameters.Key<String>("playlist_id")
        val KEY_PLAYLIST_NAME = ActionParameters.Key<String>("playlist_name")
        val KEY_SHUFFLE = ActionParameters.Key<Boolean>("shuffle")
        val KEY_IS_CLOUD = ActionParameters.Key<Boolean>("is_cloud")
        val KEY_THUMB = ActionParameters.Key<String>("pl_thumb")
    }
}

@UnstableApi
class PlayAlbumAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val albumId = parameters[KEY_ALBUM_ID] ?: 0L
        val isCloud = parameters[KEY_IS_CLOUD] ?: false
        val cloudAlbumId = parameters[KEY_CLOUD_ALBUM_ID].orEmpty()
        val albumTitle = parameters[KEY_ALBUM_TITLE].orEmpty()
        val albumArtist = parameters[KEY_ALBUM_ARTIST].orEmpty()
        val thumb = parameters[KEY_THUMB].orEmpty()
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        val repo = entryPoint.musicRepository()
        val cloud = entryPoint.cloudRepository()

        val songs = if (isCloud && cloudAlbumId.isNotBlank()) {
            val detail = withTimeoutOrNull(6_000) {
                runCatching { cloud.getAlbumDetail(cloudAlbumId, albumTitle, albumArtist) }.getOrNull()
            }
            detail?.songs.orEmpty()
                .onEach { runCatching { repo.upsertCloudTrackFromCloudSong(it) } }
                .map { it.toWidgetLocalSong() }
        } else {
            runCatching { repo.getSongs().filter { it.albumId == albumId } }.getOrDefault(emptyList())
        }

        if (songs.isEmpty()) {
            val dest = if (isCloud && cloudAlbumId.isNotBlank()) {
                WidgetDestination.CloudAlbum(cloudAlbumId, albumTitle, albumArtist, thumb)
            } else {
                WidgetDestination.Album(albumId)
            }
            context.startActivity(WidgetLaunchRequests.createIntent(context, dest))
            return
        }
        withContext(Dispatchers.Main) {
            pm.play(songs.first(), songs, sourceTitle = albumTitle.ifBlank { songs.firstOrNull()?.album })
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }

    companion object {
        val KEY_ALBUM_ID = ActionParameters.Key<Long>("album_id")
        val KEY_IS_CLOUD = ActionParameters.Key<Boolean>("is_cloud")
        val KEY_CLOUD_ALBUM_ID = ActionParameters.Key<String>("cloud_album_id")
        val KEY_ALBUM_TITLE = ActionParameters.Key<String>("album_title")
        val KEY_ALBUM_ARTIST = ActionParameters.Key<String>("album_artist")
        val KEY_THUMB = ActionParameters.Key<String>("album_thumb")
    }
}

@UnstableApi
class ShuffleFavoritesAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val pm = entryPoint.playbackManager()
        val repo = entryPoint.musicRepository()
        val session = WidgetSessionLoader.load(context)
        val profileId = session.profileScope
        val songs = runCatching {
            repo.observeResolvedFavoriteSongs(profileId, includeActiveRemoteLikes = session.isYouTubeSignedIn).first()
        }.getOrDefault(emptyList()).ifEmpty {
            if (session.kind == WidgetSessionKind.OFFLINE || session.onlineFolderNavEnabled) {
                runCatching { repo.getSongs() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
        if (songs.isEmpty()) {
            context.startActivity(WidgetLaunchRequests.createIntent(context, WidgetDestination.Playlist(MusicRepository.LIKED_SONGS_PLAYLIST_ID)))
            return
        }
        withContext(Dispatchers.Main) {
            pm.playCollection(songs, startShuffled = true, sourceTitle = context.getString(R.string.widget_favorites_title))
        }
        syncPlayerWidgetsSnapshot(context, pm)
    }
}

@UnstableApi
class RefreshCatalogAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetSessionLoader.invalidate()
        WidgetCatalogLoader.refreshAllCatalogWidgets(context, forceReload = true)
    }
}

internal fun com.soundly.cloud.Song.toWidgetLocalSong(): Song {
    val rawStream = streamUrl
    val resolvedPath = when {
        !rawStream.isNullOrBlank() && rawStream.startsWith("file:", ignoreCase = true) ->
            android.net.Uri.parse(rawStream).path ?: rawStream
        !rawStream.isNullOrBlank() && rawStream.startsWith("/") -> rawStream
        else -> videoUrl.ifEmpty { "https://www.youtube.com/watch?v=$id" }
    }
    return Song(
        id = id.hashCode().toLong(),
        title = title.ifBlank { "Track" },
        artist = artist,
        artistId = 0L,
        album = album.ifEmpty { "YouTube Music" },
        albumId = 0L,
        dateAdded = System.currentTimeMillis(),
        duration = (durationSeconds * 1000L).coerceAtLeast(0L),
        path = resolvedPath,
        thumbnailUrl = thumbnailUrl.ifBlank { null },
    )
}

@UnstableApi
internal suspend fun syncPlayerWidgetsSnapshot(context: Context, pm: PlaybackManager) {
    val live = pm.currentLiveUiState()
    val rev = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
    WidgetCatalogLoader.refreshAllPlayerWidgets(context) { prefs ->
        prefs[WidgetStateKeys.TITLE] = live.title
        prefs[WidgetStateKeys.ARTIST] = live.artist
        prefs[WidgetStateKeys.IS_PLAYING] = live.isPlaying
        prefs[WidgetStateKeys.POSITION] = live.positionMs
        prefs[WidgetStateKeys.DURATION] = live.durationMs
        prefs[WidgetStateKeys.IS_FAVORITE] = live.isCurrentSongFavorite
        prefs[WidgetStateKeys.IS_SHUFFLE] = live.isShuffleEnabled
        prefs[WidgetStateKeys.REPEAT_MODE] = live.repeatMode
        prefs[WidgetStateKeys.BG_COLOR] = live.currentBackgroundColor
        prefs[WidgetStateKeys.REVISION] = rev
    }
}
