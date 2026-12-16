package com.soundly.data.spotify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import com.soundly.R
import com.soundly.data.importer.ImportProvider
import com.soundly.data.importer.ImportedPlaylistPayload
import com.soundly.data.importer.MultiProviderLinkImporter
import com.soundly.data.model.Playlist
import com.soundly.data.receiver.SpotifyImportActionReceiver
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class SpotifyImportPhase {
    FETCHING_PLAYLIST,
    MATCHING_TRACKS,
    SAVING_PLAYLIST
}

@Immutable
data class ActiveSpotifyImport(
    val importId: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val phase: SpotifyImportPhase = SpotifyImportPhase.FETCHING_PLAYLIST,
    val completedTracks: Int = 0,
    val totalTracks: Int = 0,
    val provider: ImportProvider = ImportProvider.SPOTIFY,
)

sealed interface SpotifyImportEvent {
    data class Completed(
        val playlist: Playlist,
        val savedLocally: Boolean,
        val fallbackFromYouTube: Boolean,
        val unmatchedTracks: List<SpotifyImportTrack>
    ) : SpotifyImportEvent

    data class Failed(
        val playlistTitle: String?,
        val message: String
    ) : SpotifyImportEvent
}

/**
 * Orquestador en segundo plano de transferencias de playlists de Spotify.
 *
 * Sobrevive al cierre de la hoja modal y a la navegación entre pantallas, publica el progreso en
 * una notificación persistente con botón de cancelar y expone las importaciones activas para que la
 * Biblioteca muestre la tarjeta de carga que luego se transforma en la playlist lista para abrirse.
 */
@Singleton
class SpotifyImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val spotifyImporter: SpotifyImporter,
    private val multiProviderLinkImporter: MultiProviderLinkImporter,
    private val musicRepository: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _activeImports = MutableStateFlow<List<ActiveSpotifyImport>>(emptyList())
    val activeImports: StateFlow<List<ActiveSpotifyImport>> = _activeImports.asStateFlow()

    /**
     * Playlists recién creadas en YouTube Music que se inyectan de inmediato en Biblioteca mientras
     * el endpoint remoto de listas propagará el nuevo ítem.
     */
    private val _importedCloudPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val importedCloudPlaylists: StateFlow<List<Playlist>> = _importedCloudPlaylists.asStateFlow()

    private val _events = MutableSharedFlow<SpotifyImportEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<SpotifyImportEvent> = _events.asSharedFlow()

    init {
        scope.launch {
            musicRepository.deletedCloudPlaylistEvents.collect { deletedNormId ->
                _importedCloudPlaylists.update { current ->
                    current.filterNot { it.id.removePrefix("VL") == deletedNormId }
                }
            }
        }
    }

    fun extractPlaylistId(link: String): String? = spotifyImporter.extractPlaylistId(link)

    fun detectProvider(link: String): ImportProvider? = multiProviderLinkImporter.detectProvider(link)

    /**
     * Valida un enlace público (Spotify, Apple Music, YouTube, Deezer o SoundCloud) e inicia la
     * transferencia en segundo plano.
     */
    fun startImport(
        link: String,
        destination: SpotifyImportDestination,
        privacy: SpotifyImportPrivacy
    ): Boolean {
        val cleanUrl = multiProviderLinkImporter.extractUrl(link) ?: return false
        val detected = multiProviderLinkImporter.detectProvider(cleanUrl) ?: return false
        if (!detected.supportsLinkImport) return false
        return launchBackgroundImport(
            provider = detected,
            initialTitle = context.getString(R.string.spotify_import_loading_card_title),
            initialThumbnail = null,
            destination = destination,
            privacy = privacy,
            loadPayload = { multiProviderLinkImporter.fetchFromLink(cleanUrl) },
        )
    }

    /**
     * Inicia la importación en segundo plano de una playlist ya leída desde una cuenta
     * (Spotify, Apple Music, YouTube Music o Tidal).
     */
    fun startPreparedImport(
        payload: ImportedPlaylistPayload,
        destination: SpotifyImportDestination,
        privacy: SpotifyImportPrivacy,
    ): Boolean = launchBackgroundImport(
        provider = payload.provider,
        initialTitle = payload.title,
        initialThumbnail = payload.thumbnailUrl,
        destination = destination,
        privacy = privacy,
        loadPayload = { payload },
    )

    private fun launchBackgroundImport(
        provider: ImportProvider,
        initialTitle: String,
        initialThumbnail: String?,
        destination: SpotifyImportDestination,
        privacy: SpotifyImportPrivacy,
        loadPayload: suspend () -> ImportedPlaylistPayload,
    ): Boolean {
        val importId = "imp_${provider.key}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val notifId = notificationId(importId)

        val initialItem = ActiveSpotifyImport(
            importId = importId,
            title = initialTitle,
            thumbnailUrl = initialThumbnail,
            phase = SpotifyImportPhase.FETCHING_PLAYLIST,
            provider = provider,
        )
        _activeImports.update { listOf(initialItem) + it }

        val job = scope.launch {
            notifyProgress(
                importId = importId,
                notificationId = notifId,
                title = initialItem.title,
                phase = SpotifyImportPhase.FETCHING_PLAYLIST,
                completed = 0,
                total = 0
            )
            var currentTitle: String? = initialTitle
            try {
                val payload = loadPayload()
                currentTitle = payload.title
                val preMatched = payload.preMatchedCloudSongs?.takeIf { it.isNotEmpty() }
                if (preMatched == null && payload.tracks.isEmpty()) {
                    val emptyMsg = context.getString(R.string.spotify_import_none)
                    notifyFailed(notifId, currentTitle, emptyMsg)
                    _events.tryEmit(SpotifyImportEvent.Failed(currentTitle, emptyMsg))
                    return@launch
                }

                val (matchedSongs, unmatchedTracks) = if (preMatched != null) {
                    updateImport(importId) {
                        it.copy(
                            title = payload.title,
                            thumbnailUrl = payload.thumbnailUrl ?: it.thumbnailUrl,
                            phase = SpotifyImportPhase.SAVING_PLAYLIST,
                            completedTracks = preMatched.size,
                            totalTracks = preMatched.size,
                            provider = payload.provider,
                        )
                    }
                    preMatched to emptyList()
                } else {
                    updateImport(importId) {
                        it.copy(
                            title = payload.title,
                            thumbnailUrl = payload.thumbnailUrl ?: it.thumbnailUrl,
                            phase = SpotifyImportPhase.MATCHING_TRACKS,
                            completedTracks = 0,
                            totalTracks = payload.tracks.size,
                            provider = payload.provider,
                        )
                    }
                    notifyProgress(
                        importId = importId,
                        notificationId = notifId,
                        title = payload.title,
                        phase = SpotifyImportPhase.MATCHING_TRACKS,
                        completed = 0,
                        total = payload.tracks.size
                    )

                    var lastUiUpdateMs = 0L
                    var lastNotifMs = 0L
                    spotifyImporter.resolveToSongs(payload.tracks) { completed, total ->
                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdateMs >= UI_THROTTLE_MS || completed == total) {
                            lastUiUpdateMs = now
                            updateImport(importId) {
                                it.copy(
                                    phase = SpotifyImportPhase.MATCHING_TRACKS,
                                    completedTracks = completed,
                                    totalTracks = total
                                )
                            }
                        }
                        if (now - lastNotifMs >= NOTIF_THROTTLE_MS || completed == total) {
                            lastNotifMs = now
                            notifyProgress(
                                importId = importId,
                                notificationId = notifId,
                                title = payload.title,
                                phase = SpotifyImportPhase.MATCHING_TRACKS,
                                completed = completed,
                                total = total
                            )
                        }
                    }
                }

                if (matchedSongs.isEmpty()) {
                    val noneRes = if (destination == SpotifyImportDestination.YOUTUBE_MUSIC) {
                        R.string.spotify_import_none
                    } else {
                        R.string.spotify_import_none_cloud
                    }
                    val noneMsg = context.getString(noneRes)
                    notifyFailed(notifId, payload.title, noneMsg)
                    _events.tryEmit(SpotifyImportEvent.Failed(payload.title, noneMsg))
                    return@launch
                }

                updateImport(importId) { it.copy(phase = SpotifyImportPhase.SAVING_PLAYLIST) }
                notifyProgress(
                    importId = importId,
                    notificationId = notifId,
                    title = payload.title,
                    phase = SpotifyImportPhase.SAVING_PLAYLIST,
                    completed = matchedSongs.size,
                    total = matchedSongs.size
                )

                val outcome = musicRepository.importPlaylistToCloudOrLocal(
                    title = payload.title,
                    destination = destination,
                    privacyStatus = privacy.apiValue,
                    thumbnailUrl = payload.thumbnailUrl,
                    songs = matchedSongs
                )

                if (!outcome.savedLocally) {
                    val normId = outcome.playlist.id.removePrefix("VL")
                    _importedCloudPlaylists.update { current ->
                        listOf(outcome.playlist) + current.filterNot {
                            it.id.removePrefix("VL") == normId
                        }
                    }
                }

                notifyCompleted(
                    notificationId = notifId,
                    title = outcome.playlist.name,
                    matchedCount = matchedSongs.size,
                    unmatchedCount = unmatchedTracks.size
                )
                _events.tryEmit(
                    SpotifyImportEvent.Completed(
                        playlist = outcome.playlist,
                        savedLocally = outcome.savedLocally,
                        fallbackFromYouTube = outcome.fallbackFromYouTube,
                        unmatchedTracks = unmatchedTracks
                    )
                )
            } catch (cancel: CancellationException) {
                notificationManager().cancel(notifId)
                throw cancel
            } catch (e: Exception) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName
                val errMsg = context.getString(R.string.spotify_import_failed, detail)
                notifyFailed(notifId, currentTitle, errMsg)
                _events.tryEmit(SpotifyImportEvent.Failed(currentTitle, errMsg))
            } finally {
                _activeImports.update { list -> list.filterNot { it.importId == importId } }
                jobs.remove(importId)
            }
        }

        jobs[importId] = job
        return true
    }

    fun cancelImport(importId: String) {
        jobs.remove(importId)?.cancel()
        _activeImports.update { list -> list.filterNot { it.importId == importId } }
        val notifId = notificationId(importId)
        scope.launch {
            runCatching { notificationManager().cancel(notifId) }
        }
    }

    fun markCloudPlaylistSettled(normalizedPlaylistIds: Set<String>) {
        if (normalizedPlaylistIds.isEmpty()) return
        _importedCloudPlaylists.update { current ->
            current.filterNot { it.id.removePrefix("VL") in normalizedPlaylistIds }
        }
    }

    private fun updateImport(
        importId: String,
        transform: (ActiveSpotifyImport) -> ActiveSpotifyImport
    ) {
        _activeImports.update { list ->
            list.map { item -> if (item.importId == importId) transform(item) else item }
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Notificaciones
    // ────────────────────────────────────────────────────────────────────────

    private fun notificationManager(): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel() {
        val manager = notificationManager()
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.spotify_import_notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.spotify_import_notif_channel_desc)
                }
            )
        }
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun notificationId(importId: String): Int =
        (importId.hashCode() and 0x0FFFFFFF) + 70_000

    private fun openAppIntent(): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP }
            ?: return null
        return PendingIntent.getActivity(
            context,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelActionIntent(importId: String): PendingIntent {
        val intent = Intent(context, SpotifyImportActionReceiver::class.java).apply {
            action = ACTION_CANCEL_IMPORT
            putExtra(SpotifyImportActionReceiver.EXTRA_IMPORT_ID, importId)
        }
        return PendingIntent.getBroadcast(
            context,
            importId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notifyProgress(
        importId: String,
        notificationId: Int,
        title: String,
        phase: SpotifyImportPhase,
        completed: Int,
        total: Int
    ) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val (contentText, maxProgress, progress, indeterminate) = when (phase) {
                SpotifyImportPhase.FETCHING_PLAYLIST -> Quad(
                    context.getString(R.string.spotify_import_fetching),
                    0,
                    0,
                    true
                )
                SpotifyImportPhase.MATCHING_TRACKS -> Quad(
                    context.getString(R.string.spotify_import_matching, completed, total),
                    total.coerceAtLeast(1),
                    completed.coerceIn(0, total.coerceAtLeast(1)),
                    total <= 0
                )
                SpotifyImportPhase.SAVING_PLAYLIST -> Quad(
                    context.getString(R.string.spotify_import_saving),
                    0,
                    0,
                    true
                )
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.mono_soundly_logo)
                .setContentTitle(context.getString(R.string.spotify_import_notif_title, title))
                .setContentText(contentText)
                .setProgress(maxProgress, progress, indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.button_cancel),
                    cancelActionIntent(importId)
                )
            openAppIntent()?.let { builder.setContentIntent(it) }
            notificationManager().notify(notificationId, builder.build())
        }
    }

    private fun notifyCompleted(
        notificationId: Int,
        title: String,
        matchedCount: Int,
        unmatchedCount: Int
    ) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val text = if (unmatchedCount > 0) {
                context.getString(R.string.spotify_import_notif_done_unmatched, matchedCount, unmatchedCount)
            } else {
                context.getString(R.string.spotify_import_notif_done_all, matchedCount)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.mono_soundly_logo)
                .setContentTitle(context.getString(R.string.spotify_import_notif_done_title, title))
                .setContentText(text)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
            openAppIntent()?.let { builder.setContentIntent(it) }
            notificationManager().notify(notificationId, builder.build())
        }
    }

    private fun notifyFailed(
        notificationId: Int,
        playlistTitle: String?,
        errorMessage: String
    ) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val contentTitle = if (!playlistTitle.isNullOrBlank()) {
                playlistTitle
            } else {
                context.getString(R.string.spotify_import_notif_failed_title)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.mono_soundly_logo)
                .setContentTitle(contentTitle)
                .setContentText(errorMessage)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
            openAppIntent()?.let { builder.setContentIntent(it) }
            notificationManager().notify(notificationId, builder.build())
        }
    }

    private data class Quad(
        val text: String,
        val max: Int,
        val progress: Int,
        val indeterminate: Boolean
    )

    companion object {
        const val CHANNEL_ID = "spotify_import_channel"
        const val ACTION_CANCEL_IMPORT = "com.soundly.action.CANCEL_SPOTIFY_IMPORT"
        private const val UI_THROTTLE_MS = 200L
        private const val NOTIF_THROTTLE_MS = 450L
    }
}
