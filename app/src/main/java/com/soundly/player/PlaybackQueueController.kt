package com.soundly.player

import android.util.Log
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.preferredArtwork
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Controlador de estado de cola (canciones, niveles `QueueTier`, undo, origen)
 * y utilidades de resolución de pistas cloud para [PlaybackManager].
 */
internal class PlaybackQueueController(
    private val scope: CoroutineScope,
    private val cloudRepository: CloudRepository? = null,
    private val cacheDownloadRepository: dagger.Lazy<CacheDownloadRepository>? = null,
) {
    internal data class QueueUndoSnapshot(
        val songs: List<Song>,
        val tiers: List<QueueTier>,
        val currentIndex: Int,
        val sourceTitle: String?,
    )

    var playlist: List<Song> = emptyList()
        private set

    var queueTiers: List<QueueTier> = emptyList()
        private set

    var queueSourceTitle: String? = null
    var autoplayEnabled: Boolean = true
    var queueContentVersion: Long = 0L
        private set

    var undoSnapshot: QueueUndoSnapshot? = null
        private set

    private var undoExpiryJob: Job? = null

    fun setQueue(songs: List<Song>, tiers: List<QueueTier> = emptyList()) {
        playlist = songs
        queueTiers = if (tiers.size == songs.size) tiers else List(songs.size) { QueueTier.CONTEXT }
        queueContentVersion++
    }

    fun replaceAt(index: Int, song: Song) {
        if (index !in playlist.indices) return
        playlist = playlist.toMutableList().apply { set(index, song) }
    }

    fun tiersSnapshot(): MutableList<QueueTier> =
        (if (queueTiers.size == playlist.size) queueTiers else List(playlist.size) { QueueTier.CONTEXT })
            .toMutableList()

    fun effectiveTiersForUi(): List<QueueTier> =
        if (queueTiers.size == playlist.size) queueTiers else List(playlist.size) { QueueTier.CONTEXT }

    fun userQueueInsertionEnd(currentIndex: Int): Int {
        var end = (currentIndex + 1).coerceAtMost(playlist.size)
        while (end < playlist.size && queueTiers.getOrNull(end) == QueueTier.USER_QUEUE) end++
        return end
    }

    fun deriveQueueSourceTitle(queue: List<Song>, explicit: String?): String? {
        explicit?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (queue.size < 2) return null
        val albums = queue.mapNotNull { it.album.trim().takeIf(String::isNotEmpty) }
        if (albums.size >= 2 && albums.distinct().size == 1) return albums.first()
        return null
    }

    fun recordUndo(currentIndex: Int, onExpired: () -> Unit) {
        undoSnapshot = QueueUndoSnapshot(
            songs = playlist.toList(),
            tiers = tiersSnapshot().toList(),
            currentIndex = currentIndex.coerceAtLeast(0),
            sourceTitle = queueSourceTitle,
        )
        undoExpiryJob?.cancel()
        undoExpiryJob = scope.launch {
            delay(6_000L)
            onExpired()
        }
    }

    fun consumeUndoSnapshot(): QueueUndoSnapshot? {
        undoExpiryJob?.cancel()
        return undoSnapshot.also { undoSnapshot = null }
    }

    fun clearUndoSnapshot(): Boolean {
        undoExpiryJob?.cancel()
        val had = undoSnapshot != null
        undoSnapshot = null
        return had
    }

    fun currentSong(mediaIdStr: String?, index: Int): Song? {
        val targetId = mediaIdStr?.toLongOrNull()
        val byIndex = playlist.getOrNull(index)
        if (byIndex != null && (targetId == null || byIndex.id == targetId)) return byIndex
        return if (targetId != null) playlist.find { it.id == targetId } else null
    }

    fun cloudVideoId(song: Song): String? {
        val path = song.path
        if (path.contains("youtube.com/watch") || path.contains("youtu.be/")) {
            val id = when {
                path.contains("v=") -> path.substringAfter("v=").substringBefore("&")
                path.contains("youtu.be/") -> path.substringAfter("youtu.be/").substringBefore("?")
                else -> null
            }
            if (!id.isNullOrBlank() && id.length == 11) return id
        }
        if (path.length in 8..15 && !path.startsWith("http") && !path.startsWith("content")) return path
        return cloudRepository?.findVideoIdByHash(song.id)
    }

    fun isUnresolvedCloud(song: Song): Boolean =
        song.path.contains("youtube.com/watch") ||
            song.path.contains("youtu.be/") ||
            (song.path.length in 8..15 && !song.path.startsWith("http") && !song.path.startsWith("content"))

    fun staleCloudAudioId(song: Song): String? {
        if (!song.path.startsWith("http", ignoreCase = true)) return null
        return cloudVideoId(song)?.takeIf { cloudRepository?.needsAudioQualityRefresh(it, song.path) == true }
    }

    fun needsCloudResolution(song: Song): Boolean = isUnresolvedCloud(song) || staleCloudAudioId(song) != null

    fun toLocalSong(cloudSong: com.soundly.cloud.Song): Song {
        val rawStream = cloudSong.streamUrl
        val resolvedPath = when {
            !rawStream.isNullOrBlank() && rawStream.startsWith("file:", ignoreCase = true) ->
                android.net.Uri.parse(rawStream).path ?: rawStream
            !rawStream.isNullOrBlank() && rawStream.startsWith("/") -> rawStream
            else -> cloudSong.videoUrl.ifEmpty { "https://www.youtube.com/watch?v=${cloudSong.id}" }
        }
        return Song(
            id = cloudSong.id.hashCode().toLong(),
            title = cloudSong.title,
            artist = cloudSong.artist,
            artistId = 0L,
            album = cloudSong.album.ifEmpty { "Cloud" },
            albumId = 0L,
            dateAdded = System.currentTimeMillis(),
            duration = cloudSong.durationSeconds * 1000L,
            path = resolvedPath,
            thumbnailUrl = cloudSong.thumbnailUrl,
        )
    }

    suspend fun resolveSongIfNeeded(song: Song, forceRefresh: Boolean = false): Song {
        if (!forceRefresh) {
            val vidForOffline = if (isUnresolvedCloud(song) || song.path.startsWith("http", ignoreCase = true)) {
                cloudVideoId(song)
            } else null
            if (!vidForOffline.isNullOrBlank()) {
                cloudRepository?.registerVideoId(vidForOffline)
                val localUri = runCatching { cacheDownloadRepository?.get()?.getLocalFileUri(vidForOffline) }.getOrNull()
                if (localUri != null) {
                    val localPath = localUri.path ?: localUri.toString()
                    return song.copy(path = localPath)
                }
            }
        }

        val hintVid = cloudVideoId(song)
            ?: song.path.takeIf { it.length in 8..15 && !it.startsWith("http") && !it.startsWith("content") }
        if (!hintVid.isNullOrBlank()) {
            cloudRepository?.registerVideoId(hintVid)
        }

        val staleAudioId = staleCloudAudioId(song)
        val cachedSong = if (forceRefresh) null else cloudRepository?.getCachedSong(staleAudioId ?: song.path)
        val effectiveSong = if (cachedSong != null && !cachedSong.streamUrl.isNullOrBlank()) {
            song.copy(
                path = cachedSong.streamUrl!!,
                thumbnailUrl = cachedSong.thumbnailUrl.ifEmpty { song.thumbnailUrl ?: "" },
                title = if (cachedSong.title != "Cloud Track" && cachedSong.title.isNotBlank()) cachedSong.title else song.title,
                artist = if (cachedSong.artist != "YouTube Music" && cachedSong.artist.isNotBlank()) cachedSong.artist else song.artist,
            )
        } else song

        val forcedVideoId = if (forceRefresh) cloudVideoId(effectiveSong) else staleAudioId.takeIf { cachedSong == null }
        val isWatchUrl = forcedVideoId != null || isUnresolvedCloud(effectiveSong)

        return if (isWatchUrl) {
            val watchUrl = forcedVideoId?.let { "https://www.youtube.com/watch?v=$it" }
                ?: if (effectiveSong.path.startsWith("http")) effectiveSong.path
                else "https://www.youtube.com/watch?v=${effectiveSong.path}"
            val resolved = withContext(Dispatchers.IO) {
                cloudRepository?.resolveSingleUrlFast(watchUrl, forceRefresh)
                    ?: cloudRepository?.resolveSingleUrl(watchUrl)
            }
            val resolvedStreamUrl = resolved?.streamUrl
            val isDirectStream = !resolvedStreamUrl.isNullOrBlank() &&
                !resolvedStreamUrl.contains("youtube.com/watch") &&
                !resolvedStreamUrl.contains("youtu.be/")
            if (isDirectStream) {
                val hasValidTitle = effectiveSong.title.isNotBlank() &&
                    effectiveSong.title != "Cloud Track" &&
                    effectiveSong.title != "Sin título"
                val hasValidArtist = effectiveSong.artist.isNotBlank() &&
                    effectiveSong.artist != "YouTube Music" &&
                    effectiveSong.artist != "Desconocido" &&
                    effectiveSong.artist != "Unknown"
                effectiveSong.copy(
                    path = resolvedStreamUrl!!,
                    thumbnailUrl = preferredArtwork(effectiveSong.thumbnailUrl, resolved!!.thumbnailUrl),
                    title = if (hasValidTitle) effectiveSong.title
                    else if (resolved.title != "Cloud Track" && resolved.title.isNotBlank()) resolved.title
                    else effectiveSong.title,
                    artist = if (hasValidArtist) effectiveSong.artist
                    else if (resolved.artist != "YouTube Music" && resolved.artist.isNotBlank()) resolved.artist
                    else effectiveSong.artist,
                )
            } else {
                runCatching { Log.w("PlaybackQueue", "resolveSongIfNeeded: no se obtuvo stream directo para ${effectiveSong.title}") }
                effectiveSong
            }
        } else effectiveSong
    }

    fun buildPersistedSongEntries(
        songs: List<Song>,
        activeId: Long,
        activeDurMs: Long,
        currentTrackVideoId: String?,
    ): List<PersistedSongEntry> {
        return songs.map { song ->
            val vid = cloudVideoId(song) ?: if (song.id == activeId) currentTrackVideoId else null
            val canonicalPath = if (!vid.isNullOrBlank() && song.path.startsWith("http", ignoreCase = true)) {
                "https://www.youtube.com/watch?v=$vid"
            } else {
                song.path
            }
            val effectiveDur = if (song.id == activeId && activeDurMs > 0L) activeDurMs else song.duration
            val normalizedSong = if (canonicalPath == song.path && effectiveDur == song.duration) {
                song
            } else {
                song.copy(path = canonicalPath, duration = effectiveDur)
            }
            PersistedSongEntry(song = normalizedSong, videoId = vid)
        }
    }
}
