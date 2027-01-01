package com.soundly.data.repository

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.Song as CloudSong
import com.soundly.cloud.detectImageExtension
import com.soundly.cloud.sanitizeOfflineId
import com.soundly.data.network.runSuspendCatching
import com.soundly.data.receiver.CacheDownloadActionReceiver
import com.soundly.data.spotify.LocalCloudPlaylistStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private val Context.cacheDownloadsDataStore by preferencesDataStore(name = "cache_downloads")

enum class CachedContentType { ALBUM, PLAYLIST }

/**
 * Una descarga terminada que vive en la caché privada de la app y que se muestra en la
 * sección "En el dispositivo" del modo Online.
 *
 * @param key Clave única, p. ej. `album:MPREb_x` o `playlist:PLxxx`.
 * @param downloadedVideoIds Videos ya guardados: sirven para reanudar sin repetir descargas.
 */
@Immutable
data class DownloadedContent(
    val key: String,
    val type: CachedContentType,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val songCount: Int = 0,
    val downloadedAt: Long = 0L,
    val isLocal: Boolean = false,
    val downloadedVideoIds: List<String> = emptyList(),
    /** videoId → nombre del archivo dentro de la carpeta de esta descarga. */
    val filesByVideoId: Map<String, String> = emptyMap(),
    /** Última comprobación contra el álbum/playlist original. */
    val checkedAt: Long = 0L
) {
    /**
     * `true` cuando la caché tiene todas las canciones del original. Es lo que decide si el
     * menú ⋯ muestra «Descargar» o «Quitar de descargas».
     */
    val isComplete: Boolean
        get() = !isLocal && songCount > 0 && downloadedVideoIds.size >= songCount
}

/** Estado en tiempo real de una descarga en curso (para la notificación y la UI). */
@Immutable
data class CacheDownloadProgress(
    val key: String,
    val title: String,
    val completedSongs: Int = 0,
    val totalSongs: Int = 0,
    val currentSongPercent: Int = 0,
    val error: String? = null
) {
    /** Progreso global 0..100 teniendo en cuenta la canción que se está bajando ahora. */
    val overallPercent: Int
        get() = if (totalSongs <= 0) 0
        else (((completedSongs * 100) + currentSongPercent) / totalSongs).coerceIn(0, 100)
}

/**
 * Descarga álbumes y playlists de YouTube Music a la caché privada de la app.
 *
 * Cada descarga emite una notificación con barra de progreso (porcentaje global) que se
 * actualiza en tiempo real, y deja el resultado en [downloadedContent] para que la sección
 * "En el dispositivo" lo muestre sin consultar la red.
 */
@Singleton
class CacheDownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cloudRepository: CloudRepository,
    private val localCloudPlaylistStore: LocalCloudPlaylistStore
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val downloadsKey = stringPreferencesKey("downloaded_content_json")

    private val _downloadedContent = MutableStateFlow<List<DownloadedContent>>(emptyList())
    val downloadedContent: StateFlow<List<DownloadedContent>> = _downloadedContent.asStateFlow()

    private val _activeDownloads = MutableStateFlow<Map<String, CacheDownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, CacheDownloadProgress>> = _activeDownloads.asStateFlow()

    /** Progreso en tiempo real (0..100) de descargas individuales por `videoId`. */
    private val _singleSongDownloadProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val singleSongDownloadProgress: StateFlow<Map<String, Int>> = _singleSongDownloadProgress.asStateFlow()

    /** Conjunto de `videoId` guardados en la playlist autogenerada «Descargas». */
    private val _singleDownloadedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val singleDownloadedVideoIds: StateFlow<Set<String>> = _singleDownloadedVideoIds.asStateFlow()

    /** Conjunto global de `videoId` con archivo offline válido (individual, álbum o playlist). */
    private val _allDownloadedVideoIds = MutableStateFlow<Set<String>>(emptySet())
    val allDownloadedVideoIds: StateFlow<Set<String>> = _allDownloadedVideoIds.asStateFlow()

    /** Trabajo de cada descarga activa, para poder pausarla o cancelarla. */
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Trabajos activos de descargas individuales indexados por `videoId`. */
    private val singleSongJobs = ConcurrentHashMap<String, Job>()

    /** Serializa mutaciones sobre `songs.json` y metadatos de «Descargas». */
    private val singleSongsMutex = Mutex()

    /**
     * Claves cuya descarga el usuario pausó o canceló: se deja de refrescar su progreso
     * mientras el trabajo en curso se cierra.
     */
    private val suppressedKeys = Collections.synchronizedSet(mutableSetOf<String>())

    /** Serializa el inicio check-then-act de descargas. */
    private val startMutex = Mutex()

    /** Serializa las mutaciones y escrituras a DataStore de [_downloadedContent]. */
    private val statePersistMutex = Mutex()

    /** Garantiza que ninguna mutación o lectura inicial pierda el estado cargado de disco. */
    private val loadedDeferred = CompletableDeferred<Unit>()

    /** Directorio base persistente de las descargas offline (evita purga de `cacheDir`). */
    private fun baseDir(): File = File(context.filesDir, OFFLINE_DIR_NAME)

    private fun legacyCacheBaseDir(): File = File(context.cacheDir, LEGACY_CACHE_DIR_NAME)

    private fun safeChildFile(parent: File, childName: String): File? {
        if (childName.isBlank() || childName == "." || childName == "..") return null
        if (childName.contains('/') || childName.contains('\\') || childName.indexOf('\u0000') >= 0) return null
        return runCatching {
            val parentCanonical = parent.canonicalFile
            val candidate = File(parentCanonical, childName).canonicalFile
            val prefix = if (parentCanonical.path.endsWith(File.separator)) {
                parentCanonical.path
            } else {
                parentCanonical.path + File.separator
            }
            if (candidate.path.startsWith(prefix)) candidate else null
        }.getOrNull()
    }

    private fun resolveContentDir(rawId: String): File? = safeChildFile(baseDir(), rawId)

    private fun findLocalCoverFile(dir: File, videoId: String): File? {
        val safeId = sanitizeOfflineId(videoId)
        for (ext in COVER_EXTENSIONS) {
            val candidate = safeChildFile(dir, "cover_$safeId.$ext")
            if (candidate != null && candidate.isFile && candidate.length() > 0L) return candidate
        }
        return null
    }

    private fun deleteLocalCoverFiles(dir: File, videoId: String) {
        val safeId = sanitizeOfflineId(videoId)
        for (ext in COVER_EXTENSIONS) {
            safeChildFile(dir, "cover_$safeId.$ext")?.takeIf { it.exists() }?.delete()
            safeChildFile(dir, "cover_$safeId.$ext.tmp")?.takeIf { it.exists() }?.delete()
        }
    }

    private fun extractEmbeddedCoverIfMissing(dir: File, audioFile: File?, videoId: String): File? {
        findLocalCoverFile(dir, videoId)?.let { return it }
        if (audioFile == null || !audioFile.isFile) return null
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            val bytes = retriever.embeddedPicture ?: return null
            if (bytes.isEmpty()) return null
            val safeId = sanitizeOfflineId(videoId)
            val ext = detectImageExtension(bytes)
            val target = safeChildFile(dir, "cover_$safeId.$ext") ?: return null
            val tmp = safeChildFile(dir, "cover_$safeId.$ext.tmp") ?: return null
            tmp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.takeIf { it.isFile && it.length() > 0L }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readLocalAudioDurationSeconds(audioFile: File?): Long {
        if (audioFile == null || !audioFile.isFile) return 0L
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            val ms = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (ms > 0L) (ms + 500L) / 1000L else 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun resolveOfflineArtworkUri(
        dir: File,
        videoId: String,
        audioFile: File?,
        remoteFallback: String,
    ): String {
        val localCover = extractEmbeddedCoverIfMissing(dir, audioFile, videoId)
        return if (localCover != null) android.net.Uri.fromFile(localCover).toString() else remoteFallback
    }

    private fun migrateLegacyCacheIfNeeded() {
        val legacy = legacyCacheBaseDir()
        if (!legacy.isDirectory) return
        val dest = baseDir()
        if (!dest.exists()) dest.mkdirs()
        legacy.listFiles()?.forEach { oldChild ->
            val target = safeChildFile(dest, oldChild.name) ?: return@forEach
            if (target.exists()) return@forEach
            if (!oldChild.renameTo(target)) {
                runCatching {
                    oldChild.copyRecursively(target, overwrite = false)
                    oldChild.deleteRecursively()
                }
            }
        }
        if (legacy.listFiles().isNullOrEmpty()) {
            runCatching { legacy.delete() }
        }
    }

    init {
        scope.launch {
            loadFromDisk()
            // La caché se mantiene igual que el original desde el arranque: si una canción se
            // añadió a un álbum/playlist ya descargado, se baja sola.
            syncDownloadedContent()
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // API pública
    // ────────────────────────────────────────────────────────────────────────

    /** Descarga un álbum de YouTube Music a la caché. Idempotente: no duplica descargas activas. */
    fun downloadCloudAlbum(cloudAlbumId: String, title: String, artist: String, artworkUrl: String) {
        if (cloudAlbumId.isBlank()) return
        startDownload(
            key = "album:$cloudAlbumId",
            type = CachedContentType.ALBUM,
            id = cloudAlbumId,
            title = title.ifBlank { artist },
            subtitle = artist,
            artworkUrl = artworkUrl
        ) {
            cloudRepository.getAlbumDetail(cloudAlbumId, title, artist).songs
        }
    }

    /** Descarga una playlist de YouTube Music a la caché. */
    fun downloadCloudPlaylist(playlistId: String, title: String, owner: String, artworkUrl: String) {
        if (playlistId.isBlank() || playlistId == SINGLE_DOWNLOADS_PLAYLIST_ID) return
        startDownload(
            key = "playlist:$playlistId",
            type = CachedContentType.PLAYLIST,
            id = playlistId,
            title = title,
            subtitle = owner,
            artworkUrl = artworkUrl
        ) {
            fetchPlaylistSongs(playlistId, title, owner)
        }
    }

    /**
     * Descarga una canción individual de YouTube Music a la caché persistente
     * (`filesDir/soundly_offline/soundly_downloads/`) y la añade a la playlist autogenerada «Descargas».
     */
    fun downloadSingleSong(song: CloudSong) {
        val videoId = song.id.trim()
        if (videoId.isBlank()) return
        cloudRepository.registerVideoId(videoId)
        val existingJob = singleSongJobs[videoId]
        if (existingJob?.isActive == true) return
        if (videoId in _singleDownloadedVideoIds.value) return

        val songTitle = song.title.ifBlank { videoId }
        val job = scope.launch {
            val notifId = ("single:$videoId").hashCode()
            var lastNotifMs = 0L
            var lastPercent = -1
            _singleSongDownloadProgress.update { it + (videoId to 0) }
            try {
                loadedDeferred.await()
                val alreadyExists = _downloadedContent.value
                    .firstOrNull { it.key == SINGLE_DOWNLOADS_KEY }
                    ?.filesByVideoId?.get(videoId)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { fname ->
                        resolveContentDir(SINGLE_DOWNLOADS_PLAYLIST_ID)
                            ?.let { dir -> safeChildFile(dir, fname)?.isFile == true }
                    } == true
                if (alreadyExists) {
                    refreshDownloadedVideoIdSets(_downloadedContent.value)
                    return@launch
                }

                val targetDir = resolveContentDir(SINGLE_DOWNLOADS_PLAYLIST_ID)
                    ?: throw SecurityException("Unsafe offline folder identifier")
                withContext(Dispatchers.IO) {
                    if (!targetDir.exists()) targetDir.mkdirs()
                }

                val downloadsTitle = context.getString(com.soundly.R.string.downloads_playlist_title)
                fun showWait(waiting: Boolean) {
                    if (!waiting) return
                    val label = if (cloudRepository.playbackSettings.value.wifiOnlyDownloads) {
                        com.soundly.cloud.R.string.cloud_download_waiting_wifi
                    } else com.soundly.cloud.R.string.cloud_download_waiting_connection
                    notifyProgress(
                        key = "single:$videoId",
                        notificationId = notifId,
                        title = songTitle,
                        percent = 0,
                        completed = 0,
                        total = 1,
                        waitingText = context.getString(label),
                    )
                }

                notifyProgress("single:$videoId", notifId, songTitle, 0, 0, 1)
                var lastError: String? = null
                val fileName = cloudRepository.downloadSongToCache(
                    context = context,
                    song = song,
                    targetDir = targetDir,
                    onProgress = { rawPercent ->
                        val percent = rawPercent.coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            _singleSongDownloadProgress.update { it + (videoId to percent) }
                            val now = System.currentTimeMillis()
                            if (percent >= 100 || now - lastNotifMs >= PROGRESS_NOTIF_THROTTLE_MS) {
                                lastNotifMs = now
                                notifyProgress("single:$videoId", notifId, songTitle, percent, 0, 1)
                            }
                        }
                    },
                    notify = false,
                    onWaitingForNetwork = { showWait(it) },
                    onError = { msg -> if (msg.isNotBlank()) lastError = msg },
                )

                if (fileName.isNullOrBlank()) {
                    throw IllegalStateException(lastError?.takeIf { it.isNotBlank() } ?: "Download failed")
                }

                singleSongsMutex.withLock {
                    val savedAudioFile = safeChildFile(targetDir, fileName)
                    val localArtworkUri = withContext(Dispatchers.IO) {
                        resolveOfflineArtworkUri(targetDir, videoId, savedAudioFile, song.thumbnailUrl)
                    }
                    val resolvedDurationSeconds = if (song.durationSeconds > 0L) {
                        song.durationSeconds
                    } else {
                        withContext(Dispatchers.IO) { readLocalAudioDurationSeconds(savedAudioFile) }
                    }
                    val existingSongs = readSongsJson(targetDir).filterNot { it.id == videoId }
                    val cleanSong = song.copy(
                        id = videoId,
                        title = songTitle,
                        videoUrl = song.videoUrl.ifBlank { "https://www.youtube.com/watch?v=$videoId" },
                        thumbnailUrl = song.thumbnailUrl.ifBlank { localArtworkUri },
                        durationSeconds = resolvedDurationSeconds,
                        streamUrl = null,
                    )
                    val updatedSongs = listOf(cleanSong) + existingSongs
                    writeSongsJson(targetDir, updatedSongs)

                    val previous = _downloadedContent.value.firstOrNull { it.key == SINGLE_DOWNLOADS_KEY }
                    val updatedFiles = (previous?.filesByVideoId ?: emptyMap()) + (videoId to fileName)
                    val validFiles = updatedFiles.filterValues { it.isNotBlank() }
                    val ids = updatedSongs.map { it.id }.filter { it in validFiles.keys }
                    val artwork = localArtworkUri.ifBlank {
                        cleanSong.thumbnailUrl.ifBlank { previous?.artworkUrl.orEmpty() }
                    }
                    val now = System.currentTimeMillis()
                    val entry = DownloadedContent(
                        key = SINGLE_DOWNLOADS_KEY,
                        type = CachedContentType.PLAYLIST,
                        id = SINGLE_DOWNLOADS_PLAYLIST_ID,
                        title = downloadsTitle,
                        subtitle = context.getString(com.soundly.R.string.app_name),
                        artworkUrl = artwork,
                        songCount = ids.size,
                        downloadedAt = now,
                        downloadedVideoIds = ids,
                        filesByVideoId = validFiles,
                        checkedAt = now,
                    )
                    mutateAndPersist { current ->
                        val mutable = current.toMutableList()
                        val idx = mutable.indexOfFirst { it.key == SINGLE_DOWNLOADS_KEY }
                        if (idx >= 0) mutable[idx] = entry else mutable.add(entry)
                        mutable
                    }
                }
                notifyCompleted(notifId, songTitle)
            } catch (cancel: CancellationException) {
                runCatching { notificationManager().cancel(notifId) }
                throw cancel
            } catch (e: Exception) {
                android.util.Log.e("CacheDownloads", "Error descargando canción $videoId: ${e.message}", e)
                notifyError(notifId, songTitle, e.message)
            } finally {
                _singleSongDownloadProgress.update { it - videoId }
                singleSongJobs.remove(videoId)
            }
        }
        singleSongJobs[videoId] = job
    }

    /** Cancela la descarga individual en curso para [videoId] sin afectar el resto de «Descargas». */
    fun cancelSingleSongDownload(videoId: String) {
        if (videoId.isBlank()) return
        val existing = singleSongJobs.remove(videoId)
        _singleSongDownloadProgress.update { it - videoId }
        existing?.cancel()
        runCatching { notificationManager().cancel(("single:$videoId").hashCode()) }
    }

    /** Elimina una canción individual de la playlist autogenerada «Descargas» y borra su archivo. */
    fun removeSingleSong(videoId: String) {
        if (videoId.isBlank()) return
        scope.launch { removeSingleSongAndAwait(videoId) }
    }

    /** Variante suspendida para refrescar métricas de almacenamiento de forma determinista. */
    suspend fun removeSingleSongAndAwait(videoId: String) {
        if (videoId.isBlank()) return
        cancelSingleSongDownload(videoId)
        loadedDeferred.await()
        singleSongsMutex.withLock {
            val previous = _downloadedContent.value.firstOrNull { it.key == SINGLE_DOWNLOADS_KEY }
                ?: return@withLock
            val targetDir = resolveContentDir(SINGLE_DOWNLOADS_PLAYLIST_ID)
            val removedFile = previous.filesByVideoId[videoId]
            if (targetDir != null) {
                withContext(Dispatchers.IO) {
                    if (!removedFile.isNullOrBlank()) {
                        safeChildFile(targetDir, removedFile)?.takeIf { it.exists() }?.delete()
                    }
                    deleteLocalCoverFiles(targetDir, videoId)
                }
            }
            val updatedFiles = previous.filesByVideoId.toMutableMap().apply { remove(videoId) }
                .filterValues { it.isNotBlank() }
            val remainingSongs = if (targetDir != null) {
                readSongsJson(targetDir).filterNot { it.id == videoId || it.id !in updatedFiles.keys }
            } else emptyList()

            if (updatedFiles.isEmpty()) {
                if (targetDir != null) {
                    withContext(Dispatchers.IO) {
                        if (targetDir.exists()) targetDir.deleteRecursively()
                    }
                }
                mutateAndPersist { current -> current.filterNot { it.key == SINGLE_DOWNLOADS_KEY } }
            } else {
                if (targetDir != null) {
                    writeSongsJson(targetDir, remainingSongs)
                }
                val ids = remainingSongs.map { it.id }.ifEmpty { updatedFiles.keys.toList() }
                val newArtwork = remainingSongs.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl
                    ?: previous.artworkUrl
                val updatedEntry = previous.copy(
                    title = context.getString(com.soundly.R.string.downloads_playlist_title),
                    artworkUrl = newArtwork,
                    songCount = ids.size,
                    downloadedVideoIds = ids,
                    filesByVideoId = updatedFiles,
                    checkedAt = System.currentTimeMillis(),
                )
                mutateAndPersist { current ->
                    current.map { if (it.key == SINGLE_DOWNLOADS_KEY) updatedEntry else it }
                }
            }
        }
    }

    private fun readSongsJson(targetDir: File): List<CloudSong> {
        val songsFile = safeChildFile(targetDir, "songs.json") ?: return emptyList()
        if (!songsFile.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(songsFile.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        com.soundly.cloud.Song(
                            id = id,
                            title = obj.optString("title"),
                            artist = obj.optString("artist"),
                            album = obj.optString("album"),
                            duration = obj.optString("duration"),
                            thumbnailUrl = obj.optString("thumbnailUrl"),
                            streamUrl = null,
                            videoUrl = obj.optString("videoUrl"),
                            durationSeconds = obj.optLong("durationSeconds"),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun writeSongsJson(targetDir: File, songs: List<CloudSong>) {
        withContext(Dispatchers.IO) {
            if (!targetDir.exists()) targetDir.mkdirs()
            val jsonArr = JSONArray()
            songs.forEach { s ->
                jsonArr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("artist", s.artist)
                    put("album", s.album)
                    put("duration", s.duration)
                    put("thumbnailUrl", s.thumbnailUrl)
                    put("durationSeconds", s.durationSeconds)
                    put("videoUrl", s.videoUrl)
                })
            }
            val file = safeChildFile(targetDir, "songs.json") ?: return@withContext
            file.writeText(jsonArr.toString())
        }
    }

    private fun refreshDownloadedVideoIdSets(entries: List<DownloadedContent>) {
        val singleIds = entries
            .firstOrNull { it.key == SINGLE_DOWNLOADS_KEY }
            ?.filesByVideoId
            ?.filterValues { it.isNotBlank() }
            ?.keys
            ?.toSet()
            .orEmpty()
        val allIds = buildSet {
            entries.forEach { entry ->
                entry.filesByVideoId.forEach { (vid, fileName) ->
                    if (vid.isNotBlank() && fileName.isNotBlank()) {
                        add(vid)
                        cloudRepository.registerVideoId(vid)
                    }
                }
            }
        }
        _singleDownloadedVideoIds.value = singleIds
        _allDownloadedVideoIds.value = allIds
    }

    private suspend fun fetchPlaylistSongs(
        playlistId: String,
        title: String,
        owner: String
    ): List<CloudSong> {
        if (localCloudPlaylistStore.isLocalCloudPlaylistId(playlistId)) {
            return localCloudPlaylistStore.getPlaylist(playlistId)?.songs.orEmpty()
        }
        return cloudRepository.getPlaylistDetail(playlistId, title, owner)
    }

    /**
     * Registra contenido que ya vive en el dispositivo (archivos locales) como "En el
     * dispositivo": no hay nada que descargar, pero así la sección lo lista junto a las
     * descargas de la nube.
     */
    fun registerLocalContent(
        type: CachedContentType,
        id: String,
        title: String,
        subtitle: String = "",
        artworkUrl: String = "",
        songCount: Int = 0
    ) {
            val key = "${type.name.lowercase()}:$id"
            scope.launch {
                mutateAndPersist { current ->
                    if (current.any { it.key == key }) return@mutateAndPersist current
                    current + DownloadedContent(
                        key = key,
                        type = type,
                        id = id,
                        title = title,
                        subtitle = subtitle,
                        artworkUrl = artworkUrl,
                        songCount = songCount,
                        downloadedAt = System.currentTimeMillis(),
                        isLocal = true
                    )
                }
            }
    }

    /** Elimina una descarga de la caché y de la sección "En el dispositivo". */
    fun removeDownload(key: String) {
        scope.launch { removeDownloadAndAwait(key) }
    }

    /** Variante suspendida para refrescar métricas de almacenamiento sin carreras. */
    suspend fun removeDownloadAndAwait(key: String) {
        if (key == SINGLE_DOWNLOADS_KEY) {
            singleSongJobs.keys.toList().forEach { cancelSingleSongDownload(it) }
        } else {
            jobs[key]?.cancelAndJoin()
            jobs.remove(key)
        }
        deleteDownloaded(key)
    }

    /** Resuelve el archivo de portada local para [videoId] dentro de [contentId] si existe. */
    fun getLocalCoverUriIfPresent(contentId: String, videoId: String): String? {
        val dir = resolveContentDir(contentId) ?: return null
        return findLocalCoverFile(dir, videoId)?.let { android.net.Uri.fromFile(it).toString() }
    }

    /** Calcula el tamaño en disco de un archivo de audio (y su portada local) dentro de [contentId]. */
    fun songDiskBytes(contentId: String, videoId: String, fileName: String?): Long {
        val dir = resolveContentDir(contentId) ?: return 0L
        val audioBytes = fileName?.takeIf { it.isNotBlank() }
            ?.let { safeChildFile(dir, it)?.takeIf { f -> f.isFile }?.length() } ?: 0L
        val coverBytes = findLocalCoverFile(dir, videoId)?.length() ?: 0L
        return audioBytes + coverBytes
    }

    /**
     * Cancela la descarga de [key] y borra lo que ya se había guardado.
     *
     * Funciona tanto con una descarga en curso como con una pausada, y deja limpia la
     * sección "En el dispositivo".
     */
    fun cancelDownload(key: String) {
        suppressedKeys.add(key)
        // La UI y la notificación se limpian al instante; el borrado de los archivos va aparte.
        _activeDownloads.update { it - key }
        scope.launch {
            runCatching { notificationManager().cancel(notificationId(key)) }
            val existing = jobs[key]
            existing?.cancelAndJoin()
            if (existing != null) jobs.remove(key, existing)
            deleteDownloaded(key)
            suppressedKeys.remove(key)
        }
    }

    /**
     * Pausa la descarga de [key]: detiene el trabajo pero **conserva** las canciones ya
     * descargadas, de modo que al reanudar continúe donde se quedó.
     */
    fun pauseDownload(key: String) {
        val job = jobs[key] ?: return
        if (!suppressedKeys.add(key)) return
        // La notificación cambia a "en pausa" al instante; el trabajo real termina de cerrar
        // la canción en curso y se detiene sin perder lo ya descargado.
        val progress = _activeDownloads.value[key]
        job.cancel()
        scope.launch {
            notifyPaused(
                key = key,
                title = progress?.title.orEmpty(),
                completed = progress?.completedSongs ?: 0,
                total = progress?.totalSongs ?: 0
            )
        }
    }

    /** Reanuda una descarga pausada sin volver a bajar las canciones que ya estaban. */
    fun resumeDownload(key: String) {
        suppressedKeys.remove(key)
        val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return
        scope.launch {
            // Si la pausa todavía está cerrando la canción en curso, se espera a que suelte.
            jobs[key]?.join()
            _activeDownloads.update { it - key }
            when (entry.type) {
                CachedContentType.ALBUM ->
                    downloadCloudAlbum(entry.id, entry.title, entry.subtitle, entry.artworkUrl)
                CachedContentType.PLAYLIST ->
                    downloadCloudPlaylist(entry.id, entry.title, entry.subtitle, entry.artworkUrl)
            }
        }
    }

    fun isDownloaded(key: String): Boolean = _downloadedContent.value.any { it.key == key }

    /**
     * Devuelve el URI file:// de una canción cacheada, o `null` si no está descargada.
     * Úsalo para reproducir offline sin tocar la red.
     */
    suspend fun getLocalFileUri(videoId: String): android.net.Uri? = withContext(Dispatchers.IO) {
        loadedDeferred.await()
        val entry = _downloadedContent.value.firstOrNull { it.filesByVideoId.containsKey(videoId) }
            ?: return@withContext null
        val fileName = entry.filesByVideoId[videoId]?.takeIf { it.isNotBlank() } ?: return@withContext null
        val dir = resolveContentDir(entry.id) ?: return@withContext null
        val file = safeChildFile(dir, fileName) ?: return@withContext null
        if (file.exists()) android.net.Uri.fromFile(file) else null
    }

    /**
     * Devuelve el contenido descargado (DownloadedContent) para una clave dada, o null si no existe.
     */
    fun getDownloadedEntry(key: String): DownloadedContent? =
        _downloadedContent.value.firstOrNull { it.key == key }

    /**
     * Construye una lista de Songs con URIs locales para reproducción offline.
     * Para cada song del entry descargado, si tiene archivo local sustituye streamUrl por el
     * URI file:// correspondiente. El campo `id` de [com.soundly.cloud.Song] se usa como videoId.
     */
    suspend fun buildOfflineSongs(key: String, originalSongs: List<com.soundly.cloud.Song>): List<com.soundly.cloud.Song> =
        withContext(Dispatchers.IO) {
            loadedDeferred.await()
            val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return@withContext originalSongs
            val dirId = entry.id.ifBlank { entry.key.substringAfter(':') }
            val dir = resolveContentDir(dirId) ?: return@withContext originalSongs
            originalSongs.map { song ->
                val fileName = entry.filesByVideoId[song.id]?.takeIf { it.isNotBlank() }
                if (fileName != null) {
                    val file = safeChildFile(dir, fileName)
                    if (file != null && file.exists()) {
                        val art = resolveOfflineArtworkUri(dir, song.id, file, song.thumbnailUrl)
                        song.copy(
                            streamUrl = android.net.Uri.fromFile(file).toString(),
                            thumbnailUrl = art,
                        )
                    } else song
                } else song
            }
        }

    /**
     * Obtiene la lista de canciones guardadas en caché para un álbum o playlist.
     * Lee `songs.json` de la carpeta de la descarga o reconstruye la lista desde los archivos locales,
     * permitiendo ver y reproducir el contenido incluso cuando no hay conexión a internet ni datos.
     */
    suspend fun getCachedSongs(key: String): List<com.soundly.cloud.Song>? = withContext(Dispatchers.IO) {
        loadedDeferred.await()
        val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return@withContext null
        val dirId = entry.id.ifBlank { entry.key.substringAfter(':') }
        val targetDir = resolveContentDir(dirId) ?: return@withContext null
        val songsFile = safeChildFile(targetDir, "songs.json") ?: return@withContext null

        if (songsFile.exists()) {
            val list = runCatching {
                val array = JSONArray(songsFile.readText())
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val videoId = obj.optString("id")
                        val fileName = entry.filesByVideoId[videoId]
                        val audioFile = if (!fileName.isNullOrBlank()) {
                            safeChildFile(targetDir, fileName)?.takeIf { it.exists() }
                        } else null
                        val localUri = audioFile?.let { android.net.Uri.fromFile(it).toString() }
                        val remoteThumb = obj.optString("thumbnailUrl")
                        val artworkUri = if (audioFile != null) {
                            resolveOfflineArtworkUri(targetDir, videoId, audioFile, remoteThumb)
                        } else remoteThumb
                        val storedDuration = obj.optLong("durationSeconds")
                        val durationSeconds = if (storedDuration > 0L) storedDuration else readLocalAudioDurationSeconds(audioFile)
                        add(
                            com.soundly.cloud.Song(
                                id = videoId,
                                title = obj.optString("title"),
                                artist = obj.optString("artist"),
                                album = obj.optString("album"),
                                duration = obj.optString("duration"),
                                thumbnailUrl = artworkUri,
                                streamUrl = localUri,
                                videoUrl = obj.optString("videoUrl"),
                                durationSeconds = durationSeconds
                            )
                        )
                    }
                }
            }.getOrNull()
            if (!list.isNullOrEmpty()) return@withContext list
        }

        // Fallback: Si no existe songs.json (descargas previas), reconstruir desde filesByVideoId
        if (entry.filesByVideoId.isNotEmpty()) {
            return@withContext entry.filesByVideoId.mapNotNull { (videoId, fileName) ->
                if (fileName.isBlank()) return@mapNotNull null
                val f = safeChildFile(targetDir, fileName) ?: return@mapNotNull null
                val titleFromName = fileName.substringBeforeLast('.').replace('_', ' ')
                val audioFile = f.takeIf { it.exists() }
                val artworkUri = if (audioFile != null) {
                    resolveOfflineArtworkUri(targetDir, videoId, audioFile, entry.artworkUrl)
                } else entry.artworkUrl
                com.soundly.cloud.Song(
                    id = videoId,
                    title = titleFromName,
                    artist = entry.subtitle.ifBlank { entry.title },
                    album = entry.title,
                    duration = "",
                    thumbnailUrl = artworkUri,
                    streamUrl = audioFile?.let { android.net.Uri.fromFile(it).toString() },
                    videoUrl = "https://www.youtube.com/watch?v=$videoId",
                    durationSeconds = readLocalAudioDurationSeconds(audioFile)
                )
            }.takeIf { it.isNotEmpty() }
        }
        null
    }

    /**
     * Devuelve el detalle del álbum guardado en caché para visualización offline inmediata.
     */
    suspend fun getCachedAlbumDetail(key: String): com.soundly.cloud.AlbumDetailUiState? {
        val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return null
        val songs = getCachedSongs(key) ?: return null
        val cover = songs.firstOrNull { it.thumbnailUrl.startsWith("file:", ignoreCase = true) }?.thumbnailUrl
            ?: entry.artworkUrl
        return com.soundly.cloud.AlbumDetailUiState(
            title = entry.title,
            artist = entry.subtitle,
            thumbnailUrl = cover,
            songs = songs
        )
    }

    // ────────────────────────────────────────────────────────────────────────
    // Sincronización con el original (álbum / playlist vinculados)
    // ────────────────────────────────────────────────────────────────────────

    /**
     * Comprueba todas las descargas contra su álbum/playlist original: baja las canciones
     * nuevas y borra las que ya no están. Así lo descargado es siempre «lo mismo» que el
     * original y no una foto del día que se descargó.
     */
    fun syncDownloadedContent() {
        scope.launch {
            loadedDeferred.await()
            _downloadedContent.value.filterNot { it.isLocal }.forEach { entry ->
                runSuspendCatching { syncEntry(entry, minIntervalMs = AUTO_SYNC_INTERVAL_MS) }
                    .onFailure {
                        android.util.Log.e(
                            "CacheDownloads",
                            "Error sincronizando ${entry.key}: ${it.message}", it
                        )
                    }
            }
        }
    }

    /** Sincroniza una descarga concreta (al abrir su pantalla de detalle, por ejemplo). */
    fun syncDownload(key: String) {
        if (key.isBlank()) return
        scope.launch {
            loadedDeferred.await()
            val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return@launch
            runSuspendCatching { syncEntry(entry, minIntervalMs = 0L) }.onFailure {
                android.util.Log.e("CacheDownloads", "Error sincronizando $key: ${it.message}", it)
            }
        }
    }

    /**
     * Compara la caché de [entry] con la lista actual del álbum/playlist del servidor y
     * lanza una descarga incremental solo si algo cambió.
     */
    private suspend fun syncEntry(entry: DownloadedContent, minIntervalMs: Long) {
        val key = entry.key
        if (entry.isLocal || entry.id.isBlank() || key == SINGLE_DOWNLOADS_KEY || entry.id == SINGLE_DOWNLOADS_PLAYLIST_ID) return
        if (jobs[key]?.isActive == true) return
        if (_activeDownloads.value.containsKey(key)) return
        // Una descarga en pausa la reanuda el usuario, no la sincronización automática.
        if (key in suppressedKeys) return
        if (minIntervalMs > 0 && System.currentTimeMillis() - entry.checkedAt < minIntervalMs) return

        val songs = runSuspendCatching {
            when (entry.type) {
                CachedContentType.ALBUM ->
                    cloudRepository.getAlbumDetail(entry.id, entry.title, entry.subtitle).songs
                CachedContentType.PLAYLIST ->
                    fetchPlaylistSongs(entry.id, entry.title, entry.subtitle)
            }
        }.getOrNull().orEmpty()

        if (songs.isEmpty()) return

        val remoteIds = songs.map { it.id }.toSet()
        val cachedIds = entry.downloadedVideoIds.toSet()
        val missing = remoteIds - cachedIds
        val orphans = cachedIds - remoteIds
        val countChanged = entry.songCount != songs.size

        if (missing.isEmpty() && orphans.isEmpty() && !countChanged) {
            val checkedNow = System.currentTimeMillis()
            mutateAndPersist { current ->
                current.map { if (it.key == key) it.copy(checkedAt = checkedNow) else it }
            }
            return
        }

        startDownload(
            key = key,
            type = entry.type,
            id = entry.id,
            title = entry.title,
            subtitle = entry.subtitle,
            artworkUrl = entry.artworkUrl,
            fetchSongs = { songs }
        )
    }

    private fun notificationId(key: String): Int = key.hashCode()

    private suspend fun deleteDownloaded(key: String) {
        val removed = _downloadedContent.value.firstOrNull { it.key == key }
        val folderId = removed?.id?.takeIf { it.isNotBlank() }
        if (folderId != null) {
            withContext(Dispatchers.IO) {
                val dir = resolveContentDir(folderId) ?: return@withContext
                if (dir.exists()) dir.deleteRecursively()
            }
        }
        mutateAndPersist { current -> current.filterNot { it.key == key } }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Descarga
    // ────────────────────────────────────────────────────────────────────────

    private fun startDownload(
        key: String,
        type: CachedContentType,
        id: String,
        title: String,
        subtitle: String,
        artworkUrl: String,
        fetchSongs: suspend () -> List<CloudSong>
    ) {
        scope.launch {
            while (true) {
                val jobToAwait: Job? = startMutex.withLock {
                    loadedDeferred.await()
                    val running = jobs[key]
                    if (running?.isActive == true) {
                        if (suppressedKeys.remove(key)) {
                            // Descarga pausada cerrando la canción en curso: esperar fuera del lock y reintentar.
                            return@withLock running
                        }
                        return@launch
                    }
                    if (_activeDownloads.value.containsKey(key)) return@launch
                    suppressedKeys.remove(key)

                    val previous = _downloadedContent.value.firstOrNull { it.key == key }
                    val filesByVideo = Collections.synchronizedMap(
                        previous?.filesByVideoId?.toMutableMap() ?: mutableMapOf<String, String>()
                    )
                    previous?.downloadedVideoIds.orEmpty().forEach { videoId ->
                        if (!filesByVideo.containsKey(videoId)) filesByVideo[videoId] = ""
                    }

                    updateProgress(
                        CacheDownloadProgress(key = key, title = title, totalSongs = 0)
                    )

                    lateinit var downloadJob: Job
                    downloadJob = scope.launch(start = CoroutineStart.LAZY) {
                        val notifId = notificationId(key)
                        val percents = Collections.synchronizedMap(mutableMapOf<String, Int>())
                        try {
                            fun showNetworkWait(waiting: Boolean, completed: Int = 0, total: Int = 0) {
                                if (!waiting) return
                                val label = if (cloudRepository.playbackSettings.value.wifiOnlyDownloads) {
                                    com.soundly.cloud.R.string.cloud_download_waiting_wifi
                                } else com.soundly.cloud.R.string.cloud_download_waiting_connection
                                notifyProgress(key, notifId, title, 0, completed, total, context.getString(label))
                            }
                            val songs = cloudRepository.withDownloadNetwork(
                                onWaiting = { showNetworkWait(it) },
                                transfer = fetchSongs,
                            )
                            if (songs.isEmpty()) {
                                throw IllegalStateException("No se encontraron canciones para descargar.")
                            }

                            val targetDir = resolveContentDir(id.ifBlank { key.substringAfter(':') })
                                ?: throw SecurityException("Unsafe offline folder identifier")
                            withContext(Dispatchers.IO) {
                                if (!targetDir.exists()) targetDir.mkdirs()
                                runCatching {
                                    val jsonArr = JSONArray()
                                    songs.forEach { s ->
                                        jsonArr.put(JSONObject().apply {
                                            put("id", s.id)
                                            put("title", s.title)
                                            put("artist", s.artist)
                                            put("album", s.album)
                                            put("duration", s.duration)
                                            put("thumbnailUrl", s.thumbnailUrl)
                                            put("durationSeconds", s.durationSeconds)
                                            put("videoUrl", s.videoUrl)
                                        })
                                    }
                                    File(targetDir, "songs.json").writeText(jsonArr.toString())
                                }
                            }

                            // ── Espejo del original: fuera lo que ya no está en el álbum/lista ──
                            val remoteIds = songs.map { it.id }.toSet()
                            val orphans = synchronized(filesByVideo) {
                                filesByVideo.keys.filterNot { it in remoteIds }
                            }
                            if (orphans.isNotEmpty()) {
                                withContext(Dispatchers.IO) {
                                    orphans.forEach { orphanId ->
                                        val fileName = filesByVideo.remove(orphanId)
                                        if (!fileName.isNullOrBlank()) {
                                            safeChildFile(targetDir, fileName)?.takeIf { it.exists() }?.delete()
                                        }
                                    }
                                }
                            }

                            suspend fun persistEntry() {
                                val snapshot = synchronized(filesByVideo) { filesByVideo.toMap() }
                                val now = System.currentTimeMillis()
                                val entry = DownloadedContent(
                                    key = key,
                                    type = type,
                                    id = id,
                                    title = title,
                                    subtitle = subtitle,
                                    artworkUrl = artworkUrl,
                                    songCount = songs.size,
                                    downloadedAt = now,
                                    downloadedVideoIds = snapshot.keys.toList(),
                                    filesByVideoId = snapshot,
                                    checkedAt = now
                                )
                                mutateAndPersist { current ->
                                    val mutable = current.toMutableList()
                                    val existing = mutable.indexOfFirst { it.key == key }
                                    if (existing >= 0) mutable[existing] = entry else mutable.add(entry)
                                    mutable
                                }
                            }

                            val progressLock = Any()
                            var lastUiPublishMs = 0L
                            var lastNotifPublishMs = 0L
                            var lastPublishedOverall = -1
                            var lastPublishedCompleted = -1

                            fun publishProgress(force: Boolean = false) {
                                val now = System.currentTimeMillis()
                                val (completed, overall, shouldUpdateUi, shouldUpdateNotif) = synchronized(progressLock) {
                                    val (comp, sum) = synchronized(percents) {
                                        var c = 0
                                        var s = 0
                                        for (songItem in songs) {
                                            val p = (percents[songItem.id] ?: 0).coerceIn(0, 100)
                                            if (p >= 100) c++
                                            s += p
                                        }
                                        c to s
                                    }
                                    val ov = sum / songs.size
                                    val changed = ov != lastPublishedOverall || comp != lastPublishedCompleted
                                    val emitUi = force || (changed && now - lastUiPublishMs >= PROGRESS_UI_THROTTLE_MS)
                                    val emitNotif = force || (changed && now - lastNotifPublishMs >= PROGRESS_NOTIF_THROTTLE_MS)
                                    if (emitUi) {
                                        lastUiPublishMs = now
                                        lastPublishedOverall = ov
                                        lastPublishedCompleted = comp
                                    }
                                    if (emitNotif) {
                                        lastNotifPublishMs = now
                                    }
                                    ProgressTick(comp, ov, emitUi, emitNotif)
                                }
                                if (shouldUpdateUi) {
                                    val completedPercent = (completed * 100) / songs.size
                                    updateProgress(
                                        CacheDownloadProgress(
                                            key = key,
                                            title = title,
                                            completedSongs = completed,
                                            totalSongs = songs.size,
                                            currentSongPercent = (overall - completedPercent).coerceIn(0, 99)
                                        )
                                    )
                                }
                                if (shouldUpdateNotif) {
                                    notifyProgress(key, notifId, title, overall, completed, songs.size)
                                }
                            }

                            persistEntry()
                            publishProgress(force = true)

                            val pending = synchronized(filesByVideo) {
                                songs.filterNot { it.id in filesByVideo.keys }
                            }
                            if (pending.isEmpty()) {
                                notifyCompleted(notifId, title)
                                return@launch
                            }

                            val gate = Semaphore(MAX_PARALLEL_DOWNLOADS)
                            coroutineScope {
                                pending.map { song ->
                                    async {
                                        gate.withPermit {
                                            percents[song.id] = 0
                                            val fileName = runSuspendCatching {
                                                cloudRepository.downloadSongToCache(
                                                    context = context,
                                                    song = song,
                                                    targetDir = targetDir,
                                                    onProgress = { percent ->
                                                        percents[song.id] = percent.coerceIn(0, 100)
                                                        publishProgress(force = false)
                                                    },
                                                    notify = false,
                                                    onWaitingForNetwork = {
                                                        showNetworkWait(it, filesByVideo.size, songs.size)
                                                    },
                                                    onError = { msg ->
                                                        android.util.Log.w("CacheDownloads", "Fallo descargando ${song.id} en $key: $msg")
                                                    },
                                                )
                                            }.getOrNull()

                                            if (fileName.isNullOrBlank()) {
                                                percents.remove(song.id)
                                            } else {
                                                filesByVideo[song.id] = fileName
                                                percents[song.id] = 100
                                                persistEntry()
                                            }
                                            publishProgress(force = true)
                                        }
                                    }
                                }.awaitAll()
                            }

                            notifyCompleted(notifId, title)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (e: Exception) {
                            android.util.Log.e("CacheDownloads", "Error descargando $key: ${e.message}", e)
                            notifyError(notifId, title, e.message)
                        } finally {
                            _activeDownloads.update { it - key }
                            jobs.remove(key, downloadJob)
                        }
                    }
                    jobs[key] = downloadJob
                    downloadJob.start()
                    return@launch
                }
                jobToAwait?.join()
                _activeDownloads.update { it - key }
            }
        }
    }

    private fun updateProgress(progress: CacheDownloadProgress) {
        // Una descarga pausada o cancelada deja de refrescar la UI mientras se cierra.
        if (progress.key in suppressedKeys) return
        _activeDownloads.update { it + (progress.key to progress) }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Notificaciones de progreso
    // ────────────────────────────────────────────────────────────────────────

    private fun notificationManager(): NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel() {
        val manager = notificationManager()
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Descargas en caché",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "Progreso de las descargas de la Biblioteca" }
            )
        }
    }

    private fun notifyProgress(
        key: String,
        notificationId: Int,
        title: String,
        percent: Int,
        completed: Int,
        total: Int,
        waitingText: String? = null,
    ) {
        if (!hasNotificationPermission() || key in suppressedKeys) return
        runCatching {
            ensureChannel()
            val text = if (total > 0) "$completed de $total canciones" else "Preparando descarga…"
            val builder = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(if (waitingText == null) "Descargando $title · $percent%" else title)
                .setContentText(waitingText ?: text)
                .setProgress(100, percent.coerceIn(0, 100), waitingText != null)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
                .addAction(
                    android.R.drawable.ic_media_pause,
                    "Pausar",
                    actionIntent(key, ACTION_PAUSE_DOWNLOAD)
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Cancelar",
                    actionIntent(key, ACTION_CANCEL_DOWNLOAD)
                )
            notificationManager().notify(notificationId, builder.build())
        }
    }

    /** Descarga detenida por el usuario: se puede reanudar o descartar desde la notificación. */
    private fun notifyPaused(key: String, title: String, completed: Int, total: Int) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val text = if (total > 0) "$completed de $total canciones · en pausa" else "En pausa"
            val builder = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("$title en pausa")
                .setContentText(text)
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW)
                .addAction(
                    android.R.drawable.ic_media_play,
                    "Reanudar",
                    actionIntent(key, ACTION_RESUME_DOWNLOAD)
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Cancelar",
                    actionIntent(key, ACTION_CANCEL_DOWNLOAD)
                )
            notificationManager().notify(notificationId(key), builder.build())
        }
    }

    private fun actionIntent(key: String, action: String): PendingIntent {
        val intent = Intent(context, CacheDownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(CacheDownloadActionReceiver.EXTRA_DOWNLOAD_KEY, key)
        }
        return PendingIntent.getBroadcast(
            context,
            (key + action).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notifyCompleted(notificationId: Int, title: String) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val builder = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("$title guardado")
                .setContentText("Disponible en «En el dispositivo»")
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
            notificationManager().notify(notificationId, builder.build())
        }
    }

    private fun notifyError(notificationId: Int, title: String, message: String?) {
        if (!hasNotificationPermission()) return
        runCatching {
            ensureChannel()
            val builder = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("No se pudo descargar $title")
                .setContentText(message ?: "Error desconocido")
                .setProgress(0, 0, false)
                .setOngoing(false)
                .setAutoCancel(true)
            notificationManager().notify(notificationId, builder.build())
        }
    }

    private fun hasNotificationPermission(): Boolean =
        android.os.Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    // ────────────────────────────────────────────────────────────────────────
    // Persistencia
    // ────────────────────────────────────────────────────────────────────────

    private suspend fun loadFromDisk() {
        try {
            statePersistMutex.withLock {
                withContext(Dispatchers.IO) {
                    runCatching { migrateLegacyCacheIfNeeded() }
                }
                runSuspendCatching {
                    val raw = context.cacheDownloadsDataStore.data.first()[downloadsKey] ?: return@runSuspendCatching
                    val loaded = parse(raw)
                    _downloadedContent.value = loaded
                    refreshDownloadedVideoIdSets(loaded)
                }.onFailure {
                    android.util.Log.e("CacheDownloads", "Error leyendo descargas: ${it.message}")
                }
            }
        } finally {
            loadedDeferred.complete(Unit)
        }
    }

    private suspend fun mutateAndPersist(transform: (List<DownloadedContent>) -> List<DownloadedContent>) {
        loadedDeferred.await()
        statePersistMutex.withLock {
            var sortedSnapshot: List<DownloadedContent> = emptyList()
            _downloadedContent.update { current ->
                transform(current)
                    .sortedByDescending { it.downloadedAt }
                    .also {
                        sortedSnapshot = it
                        refreshDownloadedVideoIdSets(it)
                    }
            }
            runSuspendCatching {
                context.cacheDownloadsDataStore.edit { prefs ->
                    prefs[downloadsKey] = serialize(sortedSnapshot)
                }
            }.onFailure {
                android.util.Log.e("CacheDownloads", "Error guardando descargas: ${it.message}")
            }
        }
    }

    private fun serialize(list: List<DownloadedContent>): String {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("key", item.key)
                    put("type", item.type.name)
                    put("id", item.id)
                    put("title", item.title)
                    put("subtitle", item.subtitle)
                    put("artworkUrl", item.artworkUrl)
                    put("songCount", item.songCount)
                    put("downloadedAt", item.downloadedAt)
                    put("isLocal", item.isLocal)
                    put("videoIds", JSONArray(item.downloadedVideoIds))
                    put("files", JSONObject().apply {
                        item.filesByVideoId.forEach { (videoId, fileName) -> put(videoId, fileName) }
                    })
                    put("checkedAt", item.checkedAt)
                }
            )
        }
        return array.toString()
    }

    private fun parse(raw: String): List<DownloadedContent> {
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val typeName = obj.optString("type", CachedContentType.ALBUM.name)
                val videoIds = obj.optJSONArray("videoIds")
                val files = obj.optJSONObject("files")
                add(
                    DownloadedContent(
                        key = obj.optString("key"),
                        type = runCatching { CachedContentType.valueOf(typeName) }
                            .getOrDefault(CachedContentType.ALBUM),
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        subtitle = obj.optString("subtitle"),
                        artworkUrl = obj.optString("artworkUrl"),
                        songCount = obj.optInt("songCount"),
                        downloadedAt = obj.optLong("downloadedAt"),
                        isLocal = obj.optBoolean("isLocal"),
                        downloadedVideoIds = buildList {
                            if (videoIds != null) {
                                for (j in 0 until videoIds.length()) add(videoIds.optString(j))
                            }
                        },
                        filesByVideoId = buildMap {
                            if (files != null) {
                                files.keys().forEach { videoId -> put(videoId, files.optString(videoId)) }
                            }
                        },
                        checkedAt = obj.optLong("checkedAt")
                    )
                )
            }
        }
    }

    private data class ProgressTick(
        val completed: Int,
        val overall: Int,
        val shouldUpdateUi: Boolean,
        val shouldUpdateNotif: Boolean
    )

    companion object {
        /** Canciones que se descargan a la vez desde un mismo álbum/playlist. */
        const val MAX_PARALLEL_DOWNLOADS = 4

        /** Cada cuánto se re-comprueba una descarga contra su original en segundo plano. */
        const val AUTO_SYNC_INTERVAL_MS = 10 * 60 * 1000L

        private const val PROGRESS_UI_THROTTLE_MS = 200L
        private const val PROGRESS_NOTIF_THROTTLE_MS = 500L

        const val CHANNEL_ID = "soundly_cache_downloads"
        const val SINGLE_DOWNLOADS_PLAYLIST_ID = "soundly_downloads"
        const val SINGLE_DOWNLOADS_KEY = "playlist:$SINGLE_DOWNLOADS_PLAYLIST_ID"
        const val OFFLINE_DIR_NAME = "soundly_offline"
        private const val LEGACY_CACHE_DIR_NAME = "soundly_cache"
        private val COVER_EXTENSIONS = listOf("jpg", "png", "webp")

        const val ACTION_PAUSE_DOWNLOAD = "com.soundly.action.PAUSE_CACHE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.soundly.action.RESUME_CACHE_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.soundly.action.CANCEL_CACHE_DOWNLOAD"
    }
}
