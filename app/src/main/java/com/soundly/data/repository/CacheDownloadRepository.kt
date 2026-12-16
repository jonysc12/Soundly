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

    /** Trabajo de cada descarga activa, para poder pausarla o cancelarla. */
    private val jobs = ConcurrentHashMap<String, Job>()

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

    /** Directorio base de la caché de descargas. */
    private fun baseDir(): File = File(context.cacheDir, "soundly_cache")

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
        if (playlistId.isBlank()) return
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
        scope.launch { deleteDownloaded(key) }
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
        val entry = _downloadedContent.value.firstOrNull { it.filesByVideoId.containsKey(videoId) }
            ?: return@withContext null
        val fileName = entry.filesByVideoId[videoId]?.takeIf { it.isNotBlank() } ?: return@withContext null
        val file = File(File(baseDir(), entry.id), fileName)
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
            val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return@withContext originalSongs
            val dirId = entry.id.ifBlank { entry.key.substringAfter(':') }
            originalSongs.map { song ->
                val fileName = entry.filesByVideoId[song.id]?.takeIf { it.isNotBlank() }
                if (fileName != null) {
                    val file = File(File(baseDir(), dirId), fileName)
                    if (file.exists()) {
                        song.copy(streamUrl = android.net.Uri.fromFile(file).toString())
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
        val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return@withContext null
        val dirId = entry.id.ifBlank { entry.key.substringAfter(':') }
        val targetDir = File(baseDir(), dirId)
        val songsFile = File(targetDir, "songs.json")

        if (songsFile.exists()) {
            val list = runCatching {
                val array = JSONArray(songsFile.readText())
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val videoId = obj.optString("id")
                        val fileName = entry.filesByVideoId[videoId]
                        val localUri = if (!fileName.isNullOrBlank()) {
                            val f = File(targetDir, fileName)
                            if (f.exists()) android.net.Uri.fromFile(f).toString() else null
                        } else null
                        add(
                            com.soundly.cloud.Song(
                                id = videoId,
                                title = obj.optString("title"),
                                artist = obj.optString("artist"),
                                album = obj.optString("album"),
                                duration = obj.optString("duration"),
                                thumbnailUrl = obj.optString("thumbnailUrl"),
                                streamUrl = localUri,
                                videoUrl = obj.optString("videoUrl"),
                                durationSeconds = obj.optLong("durationSeconds")
                            )
                        )
                    }
                }
            }.getOrNull()
            if (!list.isNullOrEmpty()) return@withContext list
        }

        // Fallback: Si no existe songs.json (descargas previas), reconstruir desde filesByVideoId
        if (entry.filesByVideoId.isNotEmpty()) {
            return@withContext entry.filesByVideoId.map { (videoId, fileName) ->
                val f = File(targetDir, fileName)
                val titleFromName = fileName.substringBeforeLast('.').replace('_', ' ')
                com.soundly.cloud.Song(
                    id = videoId,
                    title = titleFromName,
                    artist = entry.subtitle.ifBlank { entry.title },
                    album = entry.title,
                    duration = "",
                    thumbnailUrl = entry.artworkUrl,
                    streamUrl = if (f.exists()) android.net.Uri.fromFile(f).toString() else null,
                    videoUrl = "https://www.youtube.com/watch?v=$videoId",
                    durationSeconds = 0L
                )
            }
        }
        null
    }

    /**
     * Devuelve el detalle del álbum guardado en caché para visualización offline inmediata.
     */
    suspend fun getCachedAlbumDetail(key: String): com.soundly.cloud.AlbumDetailUiState? {
        val entry = _downloadedContent.value.firstOrNull { it.key == key } ?: return null
        val songs = getCachedSongs(key) ?: return null
        return com.soundly.cloud.AlbumDetailUiState(
            title = entry.title,
            artist = entry.subtitle,
            thumbnailUrl = entry.artworkUrl,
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
        if (entry.isLocal || entry.id.isBlank()) return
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
                val dir = File(baseDir(), folderId)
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

                            val targetDir = File(baseDir(), id.ifBlank { key.substringAfter(':') })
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
                                            File(targetDir, fileName).takeIf { it.exists() }?.delete()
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
                runSuspendCatching {
                    val raw = context.cacheDownloadsDataStore.data.first()[downloadsKey] ?: return@runSuspendCatching
                    _downloadedContent.value = parse(raw)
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
                    .also { sortedSnapshot = it }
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

        const val ACTION_PAUSE_DOWNLOAD = "com.soundly.action.PAUSE_CACHE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.soundly.action.RESUME_CACHE_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.soundly.action.CANCEL_CACHE_DOWNLOAD"
    }
}
