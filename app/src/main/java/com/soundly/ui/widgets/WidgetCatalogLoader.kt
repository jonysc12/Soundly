package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toBitmap
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.ResultType
import com.soundly.data.model.Album
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

internal data class WidgetSongItem(
    val id: Long,
    val title: String,
    val artist: String,
    val artwork: Bitmap?,
    val accentColor: Int,
    val isCloud: Boolean = false,
    val cloudId: String = "",
    val thumbnailUrl: String = "",
    val videoUrl: String = "",
)

internal data class WidgetPlaylistItem(
    val id: String,
    val name: String,
    val songCount: Int,
    val isLikes: Boolean,
    val artwork: Bitmap?,
    val mosaicArtworks: List<Bitmap>,
    val isCloud: Boolean = false,
    val thumbnailUrl: String = "",
)

internal data class WidgetAlbumItem(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
    val artwork: Bitmap?,
    val isCloud: Boolean = false,
    val cloudId: String = "",
    val thumbnailUrl: String = "",
)

internal data class WidgetCatalogSnapshot(
    val session: WidgetSessionState = WidgetSessionState(),
    val recentSongs: List<WidgetSongItem> = emptyList(),
    val topSongs: List<WidgetSongItem> = emptyList(),
    val favoriteSongs: List<WidgetSongItem> = emptyList(),
    val favoriteCount: Int = 0,
    val playlists: List<WidgetPlaylistItem> = emptyList(),
    val albums: List<WidgetAlbumItem> = emptyList(),
    val dominantColor: Int = 0xFF1E1E28.toInt(),
    val cacheKey: String = "",
    val loadedAtMs: Long = 0L,
)

@UnstableApi
internal object WidgetCatalogLoader {
    private const val TAG = "WidgetCatalogLoader"
    private const val CACHE_TTL_MS = 12_000L
    private const val THUMB_PX = 216
    private const val HERO_PX = 360
    private const val RECENTS = 8
    private const val PLAYLISTS = 6

    private val mutex = Mutex()
    private val revisionCounter = AtomicInteger(1)

    @Volatile
    private var cachedSnapshot: WidgetCatalogSnapshot? = null

    suspend fun load(context: Context, forceRefresh: Boolean = false): WidgetCatalogSnapshot =
        withContext(Dispatchers.IO) {
            val session = WidgetSessionLoader.load(context, forceRefresh = forceRefresh)
            val key = "${session.profileScope}|${session.kind}|${session.isDark}|${session.onlineFolderNavEnabled}|${session.seedColor}|${session.fonts.id}|${session.playerType}|${session.lyricsStyle}"
            val existing = cachedSnapshot
            if (!forceRefresh && existing != null && existing.cacheKey == key &&
                System.currentTimeMillis() - existing.loadedAtMs < CACHE_TTL_MS
            ) {
                return@withContext existing
            }
            mutex.withLock {
                val rechecked = cachedSnapshot
                if (!forceRefresh && rechecked != null && rechecked.cacheKey == key &&
                    System.currentTimeMillis() - rechecked.loadedAtMs < CACHE_TTL_MS
                ) {
                    return@withLock rechecked
                }
                val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
                val snapshot = fetchSnapshot(
                    context = context.applicationContext,
                    session = session,
                    cacheKey = key,
                    repo = entryPoint.musicRepository(),
                    cloud = entryPoint.cloudRepository(),
                )
                cachedSnapshot = snapshot
                snapshot
            }
        }

    fun invalidate() {
        cachedSnapshot = null
    }

    private suspend fun fetchSnapshot(
        context: Context,
        session: WidgetSessionState,
        cacheKey: String,
        repo: MusicRepository,
        cloud: CloudRepository,
    ): WidgetCatalogSnapshot {
        val profileId = session.profileScope
        val includeRemoteLikes = session.isYouTubeSignedIn
        val allowLocalCatalogFallback = session.kind == WidgetSessionKind.OFFLINE || session.onlineFolderNavEnabled

        val recentLocal = runCatching { repo.observeRecentSongs(profileId, RECENTS).first() }.getOrDefault(emptyList())
        val topLocal = runCatching { repo.observeTopSongs(profileId, 6).first() }.getOrDefault(emptyList())
        val favoritesRaw = runCatching {
            repo.observeResolvedFavoriteSongs(profileId, includeActiveRemoteLikes = includeRemoteLikes).first()
        }.getOrDefault(emptyList())

        val homeSections: List<CloudHomeSection> = if (session.isOnline) {
            withTimeoutOrNull(4_000) {
                runCatching { cloud.getHomeSections() }.getOrDefault(emptyList())
            }.orEmpty()
        } else {
            emptyList()
        }

        val historySections: List<CloudHomeSection> = if (session.isYouTubeSignedIn) {
            withTimeoutOrNull(3_500) {
                runCatching { cloud.fetchHistorySections() }.getOrDefault(emptyList())
            }.orEmpty()
        } else {
            emptyList()
        }

        val localSongsFallback = if (allowLocalCatalogFallback && (recentLocal.isEmpty() || topLocal.isEmpty())) {
            runCatching { repo.getSongs() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val uriBitmapCache = HashMap<String, Bitmap?>()
        suspend fun decodeUri(uri: Uri?, px: Int): Bitmap? {
            if (uri == null) return null
            val key = "${uri}_$px"
            if (uriBitmapCache.containsKey(key)) return uriBitmapCache[key]
            val bmp = loadSmallBitmap(context, uri, px)
            uriBitmapCache[key] = bmp
            return bmp
        }

        suspend fun mapLocalSong(song: Song, px: Int, fallbackAccent: Int = 0xFF282834.toInt()): WidgetSongItem {
            val art = decodeUri(resolveSongArtUri(repo, song), px)
            val accent = if (art != null && px >= HERO_PX) extractAccent(art) else fallbackAccent
            val isYt = song.path.contains("youtube.com", ignoreCase = true) || song.path.contains("youtu.be", ignoreCase = true)
            val vidId = if (isYt) extractVideoId(song.path) else ""
            return WidgetSongItem(
                id = song.id,
                title = song.title,
                artist = song.artist,
                artwork = art,
                accentColor = accent,
                isCloud = isYt && vidId.isNotBlank(),
                cloudId = vidId,
                thumbnailUrl = song.thumbnailUrl.orEmpty(),
                videoUrl = if (isYt) song.path else "",
            )
        }

        suspend fun mapCloudSong(item: CloudHomeItem, px: Int): WidgetSongItem {
            val thumbUri = item.thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse)
            val art = decodeUri(thumbUri, px)
            val accent = if (art != null && px >= HERO_PX) extractAccent(art) else 0xFF282834.toInt()
            val url = item.videoUrl.ifBlank { "https://www.youtube.com/watch?v=${item.id}" }
            return WidgetSongItem(
                id = item.id.hashCode().toLong(),
                title = item.title,
                artist = item.subtitle,
                artwork = art,
                accentColor = accent,
                isCloud = true,
                cloudId = item.id,
                thumbnailUrl = item.thumbnailUrl,
                videoUrl = url,
            )
        }

        // Recents: strictly isolated per session kind.
        val recentItems: List<WidgetSongItem> = buildList {
            when (session.kind) {
                WidgetSessionKind.OFFLINE -> {
                    val chosen = recentLocal.ifEmpty { localSongsFallback.take(RECENTS) }
                    chosen.take(RECENTS).forEachIndexed { idx, song ->
                        add(mapLocalSong(song, if (idx == 0) HERO_PX else THUMB_PX))
                    }
                }
                WidgetSessionKind.YOUTUBE_ACCOUNT -> {
                    val cloudHistory = historySections.flatMap { it.items }
                        .filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                        .distinctBy { it.id }
                    val mergedCount = ArrayList<Any>()
                    val seenTitles = HashSet<String>()
                    recentLocal.forEach { song ->
                        if (seenTitles.add("${song.title.lowercase()}|${song.artist.lowercase()}")) mergedCount.add(song)
                    }
                    cloudHistory.forEach { item ->
                        if (mergedCount.size < RECENTS && seenTitles.add("${item.title.lowercase()}|${item.subtitle.lowercase()}")) {
                            mergedCount.add(item)
                        }
                    }
                    if (mergedCount.isEmpty()) {
                        homeSections.flatMap { it.items }
                            .filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                            .distinctBy { it.id }
                            .take(RECENTS)
                            .forEach { mergedCount.add(it) }
                    }
                    if (mergedCount.isEmpty()) {
                        localSongsFallback.take(RECENTS).forEach { mergedCount.add(it) }
                    }
                    mergedCount.take(RECENTS).forEachIndexed { idx, entry ->
                        val px = if (idx == 0) HERO_PX else THUMB_PX
                        when (entry) {
                            is Song -> add(mapLocalSong(entry, px))
                            is CloudHomeItem -> add(mapCloudSong(entry, px))
                        }
                    }
                }
                WidgetSessionKind.GUEST -> {
                    // Guest NEVER sees signed-in private history.
                    val guestSource: List<Any> = if (recentLocal.isNotEmpty()) {
                        recentLocal
                    } else {
                        homeSections.flatMap { it.items }
                            .filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                            .distinctBy { it.id }
                            .ifEmpty { localSongsFallback }
                    }
                    guestSource.take(RECENTS).forEachIndexed { idx, entry ->
                        val px = if (idx == 0) HERO_PX else THUMB_PX
                        when (entry) {
                            is Song -> add(mapLocalSong(entry, px))
                            is CloudHomeItem -> add(mapCloudSong(entry, px))
                        }
                    }
                }
            }
        }

        // Top Songs: local ranking first, falling back cleanly to session's home/recent tracks.
        val topItems: List<WidgetSongItem> = if (topLocal.isNotEmpty()) {
            topLocal.take(6).map { mapLocalSong(it, THUMB_PX) }
        } else if (session.isOnline) {
            homeSections.flatMap { it.items }
                .filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                .distinctBy { it.id }
                .take(6)
                .map { mapCloudSong(it, THUMB_PX) }
                .ifEmpty { recentItems }
        } else {
            localSongsFallback.take(6).map { mapLocalSong(it, THUMB_PX) }.ifEmpty { recentItems }
        }

        val favoriteItems = favoritesRaw.take(6).map { mapLocalSong(it, THUMB_PX, 0xFF7B61FF.toInt()) }

        // Playlists: OFFLINE = local profile only; GUEST = local guest only (never private YT); YT = merged userPlaylistsFlow.
        val playlistsRaw: List<Playlist> = when (session.kind) {
            WidgetSessionKind.YOUTUBE_ACCOUNT -> {
                val merged = runCatching { repo.userPlaylistsFlow.first() }.getOrDefault(emptyList())
                val remoteFallback = if (merged.none { it.id.startsWith("VL") || it.id == "LM" }) {
                    withTimeoutOrNull(4_500) {
                        runCatching { cloud.getUserPlaylists(false) }.getOrDefault(emptyList())
                    }.orEmpty().map {
                        Playlist(
                            id = it.id,
                            name = it.title,
                            songCount = it.songCount,
                            isAutoGenerated = it.id == "LM" || it.id == "VLLM",
                            artworkUri = it.thumbnailUrl.takeIf(String::isNotBlank)?.let(Uri::parse),
                        )
                    }
                } else {
                    emptyList()
                }
                val localScoped = runCatching { repo.observePlaylistsForProfile(profileId).first() }.getOrDefault(emptyList())
                (localScoped + merged + remoteFallback).distinctBy { it.id }
            }
            WidgetSessionKind.GUEST,
            WidgetSessionKind.OFFLINE -> {
                runCatching { repo.observePlaylistsForProfile(profileId).first() }.getOrDefault(emptyList())
            }
        }

        val prioritizedPlaylists = prioritizePlaylists(playlistsRaw).take(PLAYLISTS)
        val playlistItems = prioritizedPlaylists.map { pl ->
            val isCloudPl = pl.id.startsWith("VL") || pl.id == "LM"
            val isLikes = pl.isLikesPlaylist || pl.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || pl.id.removePrefix("VL") == "LM"
            val art = decodeUri(pl.artworkUri, THUMB_PX)
            val mosaic = if (art == null && !isLikes && !isCloudPl) {
                val plSongs = runCatching { repo.observeSongsInPlaylist(profileId, pl.id).first() }
                    .getOrDefault(emptyList())
                    .take(4)
                plSongs.mapNotNull { decodeUri(resolveSongArtUri(repo, it), THUMB_PX / 2) }
            } else {
                emptyList()
            }
            WidgetPlaylistItem(
                id = pl.id,
                name = pl.name,
                songCount = if (isLikes && pl.songCount == 0) favoritesRaw.size else pl.songCount,
                isLikes = isLikes,
                artwork = art,
                mosaicArtworks = mosaic,
                isCloud = isCloudPl,
                thumbnailUrl = pl.artworkUri?.toString().orEmpty(),
            )
        }

        // Albums: ONLINE pulls Home feed albums (real Discover Albums!) + local if enabled; OFFLINE pulls local only.
        val cloudAlbums: List<CloudHomeItem> = if (session.isOnline) {
            homeSections.flatMap { it.items }
                .filter { it.type == ResultType.ALBUM }
                .distinctBy { it.id }
                .take(4)
        } else {
            emptyList()
        }
        val localAlbumsRaw: List<Album> = if (allowLocalCatalogFallback) {
            prioritizeAlbums(
                runCatching { repo.getAlbums() }.getOrDefault(emptyList()),
                recentLocal,
            ).take(4)
        } else {
            emptyList()
        }

        val albumItems = buildList {
            cloudAlbums.forEach { item ->
                val thumbUri = item.thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse)
                add(
                    WidgetAlbumItem(
                        id = item.id.hashCode().toLong(),
                        name = item.title,
                        artist = item.subtitle,
                        songCount = 0,
                        artwork = decodeUri(thumbUri, HERO_PX),
                        isCloud = true,
                        cloudId = item.id,
                        thumbnailUrl = item.thumbnailUrl,
                    )
                )
            }
            if (size < 4) {
                localAlbumsRaw.take(4 - size).forEach { album ->
                    val uri = album.artworkUri ?: repo.getAlbumArtUri(album.id)
                    add(
                        WidgetAlbumItem(
                            id = album.id,
                            name = album.name,
                            artist = album.artist,
                            songCount = album.songCount,
                            artwork = decodeUri(uri, HERO_PX),
                        )
                    )
                }
            }
        }

        val dominant = recentItems.firstOrNull()?.accentColor?.takeIf { it != 0 && it != 0xFF282834.toInt() }
            ?: albumItems.firstOrNull()?.artwork?.let(::extractAccent)?.takeIf { it != 0 }
            ?: session.seedColor

        return WidgetCatalogSnapshot(
            session = session,
            recentSongs = recentItems,
            topSongs = topItems,
            favoriteSongs = favoriteItems,
            favoriteCount = favoritesRaw.size,
            playlists = playlistItems,
            albums = albumItems,
            dominantColor = dominant,
            cacheKey = cacheKey,
            loadedAtMs = System.currentTimeMillis(),
        )
    }

    private fun extractVideoId(path: String): String {
        val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return ""
        uri.getQueryParameter("v")?.takeIf { it.isNotBlank() }?.let { return it }
        if (path.contains("youtu.be/", ignoreCase = true)) {
            return uri.lastPathSegment.orEmpty()
        }
        return ""
    }

    private fun prioritizePlaylists(playlists: List<Playlist>): List<Playlist> {
        val likes = playlists.filter {
            it.isLikesPlaylist || it.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || it.id.removePrefix("VL") == "LM"
        }
        val others = playlists
            .filterNot {
                it.isLikesPlaylist || it.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || it.id.removePrefix("VL") == "LM"
            }
            .sortedWith(compareByDescending<Playlist> { it.showOnHome }.thenByDescending { it.updatedAt })
        return (likes + others).distinctBy { it.id }
    }

    private fun prioritizeAlbums(albums: List<Album>, recentSongs: List<Song>): List<Album> {
        if (albums.isEmpty()) return emptyList()
        val byId = albums.associateBy { it.id }
        val seen = LinkedHashSet<Long>()
        val result = ArrayList<Album>()
        for (song in recentSongs) {
            if (song.albumId != 0L && seen.add(song.albumId)) {
                byId[song.albumId]?.let(result::add)
            }
        }
        for (album in albums) {
            if (result.size >= 4) break
            if (seen.add(album.id)) result.add(album)
        }
        return result
    }

    private fun resolveSongArtUri(repo: MusicRepository, song: Song): Uri? {
        return song.thumbnailUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)
            ?: song.albumId.takeIf { it != 0L }?.let { repo.getAlbumArtUri(it) }
    }

    private suspend fun loadSmallBitmap(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        return try {
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(sizePx, sizePx)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            if (result is SuccessResult) result.drawable.toBitmap() else null
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.d(TAG, "Skipping widget art $uri: ${e.message}")
            null
        }
    }

    private fun extractAccent(bitmap: Bitmap): Int =
        WidgetArtRenderer.extractCoverAccent(bitmap)?.toArgb() ?: 0

    suspend fun refreshAllCatalogWidgets(context: Context, forceReload: Boolean = true) {
        val manager = GlanceAppWidgetManager(context)
        val targets: List<GlanceAppWidget> = listOf(
            PlaylistsCatalogWidget(),
            RecentsCatalogWidget(),
            AlbumsCatalogWidget(),
            FavoritesCatalogWidget(),
            TopSongsCatalogWidget(),
            EliseWidget(),
        )
        val activeWidgets = targets.mapNotNull { widget ->
            val ids = runCatching { manager.getGlanceIds(widget::class.java) }.getOrDefault(emptyList())
            if (ids.isEmpty()) null else widget to ids
        }
        if (activeWidgets.isEmpty()) {
            WidgetPresence.setHasCatalogWidgets(false)
            return
        }
        WidgetPresence.setHasCatalogWidgets(true)
        if (forceReload) {
            WidgetSessionLoader.invalidate()
            invalidate()
            load(context, forceRefresh = true)
        }
        val rev = revisionCounter.incrementAndGet()
        for ((widget, ids) in activeWidgets) {
            for (id in ids) {
                try {
                    updateAppWidgetState(context, id) { prefs ->
                        prefs[WidgetStateKeys.CATALOG_REVISION] = rev
                    }
                    widget.update(context, id)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.e(TAG, "Failed updating catalog widget ${widget::class.simpleName}", e)
                }
            }
        }
    }

    suspend fun refreshAllPlayerWidgets(
        context: Context,
        updatePrefs: (androidx.datastore.preferences.core.MutablePreferences) -> Unit,
    ) {
        val manager = GlanceAppWidgetManager(context)
        val targets: List<GlanceAppWidget> = listOf(
            MusicWidget(),
            MediaDeckWidget(),
            VinylWidget(),
            LyricsWidget(),
            QuickBarWidget(),
        )
        var anyFound = false
        for (widget in targets) {
            val ids = runCatching { manager.getGlanceIds(widget::class.java) }.getOrDefault(emptyList())
            if (ids.isEmpty()) continue
            anyFound = true
            for (id in ids) {
                try {
                    updateAppWidgetState(context, id) { prefs ->
                        updatePrefs(prefs)
                    }
                    widget.update(context, id)
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.e(TAG, "Failed updating player widget ${widget::class.simpleName}", e)
                }
            }
        }
        WidgetPresence.setHasWidgets(anyFound)
    }
}
