package com.soundly.cloud

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@androidx.compose.runtime.Immutable
data class YouTubeProfile(
    val name: String,
    val avatarUrl: String,
    val email: String? = null,
)

/**
 * Fachada `@Singleton` de acceso a la nube (YouTube Music / InnerTube / NewPipe / descargas).
 * Conserva la API pública e interna consumida por UI, ViewModels y capa de datos delegando
 * en colaboradores cohesivos especializados.
 */
@Singleton
class CloudRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    internal val appContext: Context
        get() = context.applicationContext ?: context

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playbackPreferences = CloudPlaybackPreferences(context)
    private val explicitSearchVideoIds = ConcurrentHashMap.newKeySet<String>()

    val playbackSettings: StateFlow<CloudPlaybackSettings> = playbackPreferences.settings

    private val connectionMonitor = CloudConnectionMonitor(context)
    private val connection = connectionMonitor.changes.stateIn(
        repoScope,
        SharingStarted.Eagerly,
        connectionMonitor.current(),
    )

    val effectiveVideoQuality: StateFlow<CloudVideoQuality?> = combine(playbackSettings, connection) { settings, network ->
        settings.videoFor(network)
    }.stateIn(repoScope, SharingStarted.Eagerly, playbackSettings.value.videoFor(connection.value))

    private val downloadNetworkAllowed = combine(playbackSettings, connection) { settings, network ->
        settings.allowsDownload(network)
    }

    internal fun effectiveAudioQuality(): CloudAudioQuality =
        playbackSettings.value.audioFor(connection.value)

    private val diskCache = CloudDiskCache(
        context = context,
        repoScope = repoScope,
        effectiveQualityProvider = { effectiveAudioQuality() },
    )

    private val configClient: InnerTubeConfigClient = InnerTubeConfigClient(
        context = context,
        repoScope = repoScope,
        diskCache = diskCache,
        downloaderFilter = { body ->
            filterMusicSearchResponse(body, playbackSettings.value.allowExplicit) { row ->
                val videoId = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotEmpty() }
                    ?: row.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")
                    ?: catalogService.findStringRecursive(row, "videoId")
                if (videoId?.length == 11) explicitSearchVideoIds.add(videoId)
            }
        },
        onCookiesChanged = { cookiesReset ->
            this.playbackTracker.invalidateHistorySession()
            if (cookiesReset) {
                this.catalogService.clearHomeContinuation()
                this.libraryMutations.clearSessionState()
            }
        },
    )

    private val playbackTracker: CloudPlaybackTracker = CloudPlaybackTracker(
        repoScope = repoScope,
        configClient = configClient,
        playbackSettings = playbackSettings,
        connection = connection,
    )

    private val streamResolver: CloudStreamResolver = CloudStreamResolver(
        configClient = configClient,
        diskCache = diskCache,
        playbackSettings = playbackSettings,
        playlistSongsLoader = { playlistId -> this.catalogService.getPlaylistDetail(playlistId, "", "") },
    )

    private val catalogService: CloudCatalogService = CloudCatalogService(
        configClient = configClient,
        diskCache = diskCache,
        streamResolver = streamResolver,
        playbackSettings = playbackSettings,
        explicitSearchVideoIds = explicitSearchVideoIds,
    )

    private val captionsSponsorBlock: CloudCaptionsSponsorBlock = CloudCaptionsSponsorBlock(
        configClient = configClient,
        streamResolver = streamResolver,
        playbackSettings = playbackSettings,
        connectionMonitor = connectionMonitor,
    )

    private val libraryMutations: CloudLibraryMutations = CloudLibraryMutations(
        configClient = configClient,
        diskCache = diskCache,
        catalogService = catalogService,
    )

    private val publicDownloads = ConcurrentHashMap<String, Deferred<Unit>>()

    init {
        repoScope.launch {
            diskCache.loadHomeDiskCache()
            diskCache.loadDiskCache()
            configClient.warmUpConnections()
        }
    }

    // ── Configuración y red de descargas ─────────────────────────────────────

    fun updatePlaybackSettings(transform: (CloudPlaybackSettings) -> CloudPlaybackSettings) {
        val previous = playbackSettings.value.sendListeningHistory
        playbackPreferences.update(transform)
        playbackTracker.onSendListeningHistoryChanged(previous, playbackSettings.value.sendListeningHistory)
    }

    suspend fun <T> withDownloadNetwork(
        onWaiting: (Boolean) -> Unit = {},
        transfer: suspend () -> T,
    ): T {
        while (true) {
            if (!playbackSettings.value.allowsDownload(connectionMonitor.current())) {
                onWaiting(true)
            }
            downloadNetworkAllowed.first { it && playbackSettings.value.allowsDownload(connectionMonitor.current()) }
            onWaiting(false)
            val result = coroutineScope {
                val interrupted = async { downloadNetworkAllowed.first { !it } }
                val download = async(start = CoroutineStart.LAZY) {
                    if (playbackSettings.value.allowsDownload(connectionMonitor.current())) {
                        try {
                            Result.success(transfer())
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            if (playbackSettings.value.allowsDownload(connectionMonitor.current())) {
                                Result.failure(failure)
                            } else null
                        }
                    } else null
                }
                select<Result<T>?> {
                    interrupted.onAwait {
                        download.cancel()
                        null
                    }
                    download.onAwait {
                        interrupted.cancel()
                        it
                    }
                }
            }
            if (result != null) return result.getOrThrow()
        }
    }

    val streamingHttpClient: OkHttpClient
        get() = streamResolver.streamingHttpClient

    // ── Sesión, configuración InnerTube y PO Tokens ──────────────────────────

    fun getLastPlayerResponse(videoId: String): JSONObject? =
        configClient.getLastPlayerResponse(videoId)

    suspend fun fetchTrackingPlayerResponse(videoId: String): JSONObject? =
        playbackTracker.fetchTrackingPlayerResponse(videoId)

    /** @param awaitQuietUi se espera justo antes de crear el WebView, que ocupa el hilo principal. */
    fun warmUpPoTokens(awaitQuietUi: suspend () -> Unit = {}) = configClient.warmUpPoTokens(awaitQuietUi)

    fun updateCookies(cookies: String?) = configClient.updateCookies(cookies)

    fun getCookies(): String? = configClient.getCookies()

    fun getVisitorData(): String? = configClient.getVisitorData()

    suspend fun fetchYouTubeProfile(cookies: String): YouTubeProfile? =
        configClient.fetchYouTubeProfile(cookies)

    // ── Caché de streams y resolución de URLs ────────────────────────────────

    fun registerVideoId(videoId: String) = diskCache.registerKnownVideoId(videoId)

    fun needsAudioQualityRefresh(videoId: String, streamUrl: String): Boolean =
        diskCache.needsAudioQualityRefresh(videoId, streamUrl)

    fun getCachedSong(urlOrId: String): Song? = diskCache.getCachedSong(urlOrId)

    fun findVideoIdByHash(hashLong: Long): String? = diskCache.findVideoIdByHash(hashLong)

    fun prefetchStreamUrls(urlsOrIds: List<String>) = streamResolver.prefetchStreamUrls(urlsOrIds)

    suspend fun resolveSingleUrlFast(url: String, forceRefresh: Boolean = false): Song? =
        streamResolver.resolveSingleUrlFast(url, forceRefresh)

    suspend fun resolveSingleUrl(url: String): Song? =
        streamResolver.resolveSingleUrl(url)

    // ── Videoclips ────────────────────────────────

    suspend fun resolveMutedVideo(videoId: String, forceRefresh: Boolean = false): MutedVideo? =
        captionsSponsorBlock.resolveMutedVideo(videoId, forceRefresh)

    suspend fun resolveCastVideo(
        videoId: String?,
        title: String,
        artist: String,
        forceRefresh: Boolean = false,
    ): CastVideoStream? = captionsSponsorBlock.resolveCastVideo(videoId, title, artist, forceRefresh)

    suspend fun findOfficialMusicVideoId(title: String, artist: String): String? =
        captionsSponsorBlock.findOfficialMusicVideoId(title, artist)

    /** Si [videoId] es un videoclip oficial según YouTube Music. */
    suspend fun isOfficialMusicVideo(videoId: String): Boolean =
        captionsSponsorBlock.isOfficialMusicVideo(videoId)

    // ── Tracking de historial y feedback ─────────────────────────────────────

    val registeredPlays: StateFlow<Int>
        get() = playbackTracker.registeredPlays

    val historyRevision: StateFlow<Long>
        get() = playbackTracker.historyRevision

    fun setOnlineHistoryMode(enabled: Boolean) = playbackTracker.setOnlineHistoryMode(enabled)

    fun resetPlaybackTracking() = playbackTracker.resetPlaybackTracking()

    fun canSendListeningHistory(): Boolean = playbackTracker.canSendListeningHistory()

    fun onPlaybackPlaying(videoId: String, durationSeconds: Float = 0f) =
        playbackTracker.onPlaybackPlaying(videoId, durationSeconds)

    fun onPlaybackProgress(videoId: String, positionSeconds: Long) =
        playbackTracker.onPlaybackProgress(videoId, positionSeconds)

    fun onPlaybackPaused(positionSeconds: Long) = playbackTracker.onPlaybackPaused(positionSeconds)

    fun onPlaybackTrackChanged(positionSeconds: Long) =
        playbackTracker.onPlaybackTrackChanged(positionSeconds)

    fun onPlaybackFinished(positionSeconds: Long) =
        playbackTracker.onPlaybackFinished(positionSeconds)

    suspend fun sendFeedback(feedbackToken: String): Boolean =
        playbackTracker.sendFeedback(feedbackToken)

    // ── Catálogo, búsqueda y Home ────────────────────────────────────────────

    suspend fun search(query: String, category: SearchCategory): List<Any> =
        catalogService.search(query, category)

    suspend fun getAutoplayQueue(
        videoId: String,
        title: String,
        artist: String,
        limit: Int = 25,
    ): List<Song> = catalogService.getAutoplayQueue(videoId, title, artist, limit)

    /** Pistas afines a una canción concreta (la radio de YouTube Music). */
    suspend fun getSongRadio(videoId: String): List<Song> = catalogService.getSongRadio(videoId)

    /** Título, artista y carátula de un vídeo del que solo se tiene el identificador. */
    suspend fun getSongDetails(videoId: String): Song? = catalogService.getSongDetails(videoId)

    fun tasteShelves(seeds: List<CloudHomeItem>): Flow<CloudHomeSection> =
        catalogService.tasteShelves(seeds)

    suspend fun musicShelvesFromListening(seeds: List<CloudHomeItem>): List<CloudHomeSection> =
        catalogService.musicShelvesFromListening(seeds)

    suspend fun getSuggestions(query: String): List<String> = catalogService.getSuggestions(query)

    suspend fun resolveAudioVersion(song: Song): Song = catalogService.resolveAudioVersion(song)

    suspend fun resolveAlbumAudio(tracks: List<Song>): List<Song> =
        catalogService.resolveAlbumAudio(tracks)

    suspend fun getAlbumDetail(id: String, title: String, uploader: String): AlbumDetailUiState =
        catalogService.getAlbumDetail(id, title, uploader)

    suspend fun getPlaylistDetail(
        id: String,
        title: String,
        uploader: String,
        onPage: (suspend (List<Song>) -> Unit)? = null,
    ): List<Song> = catalogService.getPlaylistDetail(id, title, uploader, onPage)

    fun getPlaylistDetailFlow(id: String, title: String, uploader: String): Flow<List<Song>> =
        catalogService.getPlaylistDetailFlow(id, title, uploader)

    suspend fun getArtistDetail(artist: Artist): ArtistDetailUiState? =
        catalogService.getArtistDetail(artist)

    suspend fun getPlaylistInfo(url: String): DetailUiState = catalogService.getPlaylistInfo(url)

    val homeContinuation: StateFlow<String?>
        get() = catalogService.homeContinuation

    fun publishHomeContinuation(token: String?) = catalogService.publishHomeContinuation(token)

    suspend fun fetchNextHomePage(continuation: String, homeParams: String? = null): HomeContinuationPage =
        catalogService.fetchNextHomePage(continuation, homeParams)

    fun getHomeSectionsFlow(
        homeParams: String? = null,
        forceRefresh: Boolean = false,
        includeExploreShelves: Boolean = true,
    ): Flow<CloudHomeSection> =
        catalogService.getHomeSectionsFlow(homeParams, forceRefresh, includeExploreShelves)

    suspend fun getHomeSections(): List<CloudHomeSection> = catalogService.getHomeSections()

    suspend fun getArtistCatalogPage(browseId: String, params: String?, continuation: String?): ArtistCatalogPage =
        catalogService.getArtistCatalogPage(browseId, params, continuation)

    suspend fun getBrowseSections(browseId: String, label: String, params: String? = null): List<CloudHomeSection> =
        catalogService.getBrowseSections(browseId, label, params)

    suspend fun fetchHistorySections(): List<CloudHomeSection> = catalogService.fetchHistorySections()

    fun getRecentsRefreshFlow(homeParams: String? = null): Flow<CloudHomeSection> =
        catalogService.getRecentsRefreshFlow(homeParams)

    suspend fun getTrendingSongs(): List<Song> = catalogService.getTrendingSongs()

    // ── Descargas ────────────────────────────────────────────────────────────

    suspend fun downloadSong(context: Context, song: Song, onProgress: (Int) -> Unit = {}) {
        val progress = AtomicReference<((Int) -> Unit)?>(onProgress)
        val appContext = context.applicationContext
        val task = repoScope.async<Unit>(start = CoroutineStart.LAZY) {
            com.soundly.cloud.downloadSong(appContext, song, this@CloudRepository) { progress.get()?.invoke(it) }
        }
        val existing = publicDownloads.putIfAbsent(song.id, task)
        if (existing == null) {
            task.invokeOnCompletion { publicDownloads.remove(song.id, task) }
            task.start()
        } else {
            task.cancel()
        }
        try {
            (existing ?: task).await()
        } finally {
            progress.set(null)
        }
    }

    suspend fun downloadSongToCache(
        context: Context,
        song: Song,
        targetDir: File,
        onProgress: (Int) -> Unit = {},
        notify: Boolean = true,
        onWaitingForNetwork: (Boolean) -> Unit = {},
        onError: (String) -> Unit = {},
    ): String? {
        return com.soundly.cloud.downloadSong(
            context = context,
            song = song,
            cloud = this,
            targetDir = targetDir,
            notify = notify,
            onWaitingForNetwork = onWaitingForNetwork,
            onError = onError,
            onProgress = onProgress,
        )
    }

    // ── Biblioteca del usuario (likes, playlists, suscripciones) ─────────────

    val likedVideoIdsFlow: StateFlow<Set<String>>
        get() = libraryMutations.likedVideoIdsFlow

    val playlistMembershipFlow: StateFlow<Map<String, Set<String>>>
        get() = libraryMutations.playlistMembershipFlow

    suspend fun setArtistSubscription(channelId: String, subscribe: Boolean): Boolean =
        libraryMutations.setArtistSubscription(channelId, subscribe)

    suspend fun getSubscribedArtists(): List<Artist> = libraryMutations.getSubscribedArtists()

    suspend fun getUserPodcasts(): List<CloudHomeItem> = libraryMutations.getUserPodcasts()

    suspend fun getUserPlaylists(forceRefresh: Boolean = false): List<Playlist> =
        libraryMutations.getUserPlaylists(forceRefresh)

    suspend fun addSongToPlaylist(playlistId: String, videoId: String): Boolean =
        libraryMutations.addSongToPlaylist(playlistId, videoId)

    suspend fun removeSongFromPlaylist(
        playlistId: String,
        videoId: String,
        setVideoId: String? = null,
    ): Boolean = libraryMutations.removeSongFromPlaylist(playlistId, videoId, setVideoId)

    suspend fun deletePlaylist(playlistId: String): Boolean =
        libraryMutations.deletePlaylist(playlistId)

    suspend fun addSongsToPlaylistBatch(playlistId: String, videoIds: List<String>): Boolean =
        libraryMutations.addSongsToPlaylistBatch(playlistId, videoIds)

    fun seedPlaylistDetailCache(playlistId: String, songs: List<Song>) =
        libraryMutations.seedPlaylistDetailCache(playlistId, songs)

    suspend fun createPlaylist(
        title: String,
        videoIds: List<String> = emptyList(),
        privacyStatus: String = "PRIVATE",
        description: String = "",
        thumbnailUrl: String = "",
    ): Playlist? = libraryMutations.createPlaylist(title, videoIds, privacyStatus, description, thumbnailUrl)

    suspend fun refreshLikedVideoIds(forceRefresh: Boolean = false): Set<String> =
        libraryMutations.refreshLikedVideoIds(forceRefresh)

    fun isSongLiked(videoId: String): Boolean = libraryMutations.isSongLiked(videoId)

    suspend fun getPlaylistVideoIds(playlistId: String, forceRefresh: Boolean = false): Set<String> =
        libraryMutations.getPlaylistVideoIds(playlistId, forceRefresh)

    suspend fun syncPlaylistMembership(playlistIds: List<String>, concurrency: Int = 2): Map<String, Set<String>> =
        libraryMutations.syncPlaylistMembership(playlistIds, concurrency)

    fun markVideoAddedToPlaylist(playlistId: String, videoId: String) =
        libraryMutations.markVideoAddedToPlaylist(playlistId, videoId)

    fun markVideoRemovedFromPlaylist(playlistId: String, videoId: String) =
        libraryMutations.markVideoRemovedFromPlaylist(playlistId, videoId)

    fun markPlaylistDeleted(playlistId: String) = libraryMutations.markPlaylistDeleted(playlistId)

    fun invalidatePlaylistCache() = libraryMutations.invalidatePlaylistCache()

    suspend fun likeSong(videoId: String, isLiked: Boolean): Boolean =
        libraryMutations.likeSong(videoId, isLiked)
}
