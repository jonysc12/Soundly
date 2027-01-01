package com.soundly.data.repository

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.soundly.R
import com.soundly.data.canvas.CanvasCache
import com.soundly.player.AutomixModels
import com.soundly.player.MusicCacheLimit
import com.soundly.player.PlaybackManager
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalModels
import com.soundly.player.vocal.VocalStemDiskCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject
import javax.inject.Singleton

enum class CacheKind {
    STREAMING,
    VOCAL_STEMS,
    IMAGES,
    CANVAS,
    OTHER_TEMP,
}

@Immutable
data class OfflineCollectionStorage(
    val key: String,
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String,
    val songCount: Int,
    val bytes: Long,
    val isSingleDownloads: Boolean,
)

@Immutable
data class SingleTrackStorage(
    val videoId: String,
    val title: String,
    val artist: String,
    val artworkUri: String,
    val bytes: Long,
)

@Immutable
data class ModelStorageItem(
    val id: String,
    val titleRes: Int,
    val subtitleRes: Int,
    val expectedBytes: Long,
    val diskBytes: Long,
    val isInstalled: Boolean,
    val isDownloading: Boolean,
    val vocalId: VocalModelId? = null,
    val isAutomix: Boolean = false,
)

@Immutable
data class CacheStorageItem(
    val kind: CacheKind,
    val bytes: Long,
)

/** Hasta dónde ha llegado el análisis: cada etapa incluye los datos de las anteriores. */
enum class ScanStage { NONE, DEVICE, CACHES, DOWNLOADS, COMPLETE }

@Immutable
data class StorageOverview(
    val stage: ScanStage = ScanStage.NONE,
    val downloadsBytes: Long = 0L,
    val modelsBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    /** Todo lo demás que guarda la app: ajustes, componentes de reproducción, WebView… */
    val appDataBytes: Long = 0L,
    val audioCacheBytes: Long = 0L,
    val mediaAndTempCacheBytes: Long = 0L,
    val deviceTotalBytes: Long = 0L,
    val deviceFreeBytes: Long = 0L,
    val offlineCollections: List<OfflineCollectionStorage> = emptyList(),
    val singleTracks: List<SingleTrackStorage> = emptyList(),
    val models: List<ModelStorageItem> = emptyList(),
    val caches: List<CacheStorageItem> = emptyList(),
) {
    val totalAppBytes: Long
        get() = managedBytes + databaseBytes + appDataBytes

    /** Lo que el usuario puede liberar desde la pantalla de almacenamiento. */
    val managedBytes: Long
        get() = downloadsBytes + modelsBytes + totalCacheBytes

    val totalCacheBytes: Long
        get() = audioCacheBytes + mediaAndTempCacheBytes
}

@Singleton
class StorageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cacheDownloads: CacheDownloadRepository,
    private val playbackManager: dagger.Lazy<PlaybackManager>,
) {

    suspend fun scan(): StorageOverview = scanInStages().last()

    /** Analiza el almacenamiento de lo más barato a lo más caro y emite lo que ya se sabe en cada etapa. */
    fun scanInStages(): Flow<StorageOverview> = flow {
        val statFs = runCatching { StatFs(context.filesDir.path) }.getOrNull()
        val deviceTotal = statFs?.totalBytes ?: 0L
        val deviceFree = statFs?.availableBytes ?: 0L

        val deviceStage = StorageOverview(
            stage = ScanStage.DEVICE,
            deviceTotalBytes = deviceTotal,
            deviceFreeBytes = deviceFree,
        )
        emit(deviceStage)

        val cacheDirs = mapOf(
            CacheKind.STREAMING to listOf(File(context.cacheDir, "soundly_media_cache")),
            CacheKind.VOCAL_STEMS to listOf(File(context.cacheDir, "vocal_stems")),
            CacheKind.IMAGES to listOf(File(context.cacheDir, "coil_image_cache")),
            CacheKind.CANVAS to listOf(File(context.cacheDir, "canvas_clips")),
            CacheKind.OTHER_TEMP to otherTempCacheDirs(),
        )
        val cacheBytes = cacheDirs.mapValues { (_, dirs) -> dirs.sumOf { directorySizeBytes(it) } }
        val audioCacheBytes = cacheBytes.getValue(CacheKind.STREAMING) + cacheBytes.getValue(CacheKind.VOCAL_STEMS)
        val cachesStage = deviceStage.copy(
            stage = ScanStage.CACHES,
            caches = CacheKind.entries.map { CacheStorageItem(it, cacheBytes.getValue(it)) },
            audioCacheBytes = audioCacheBytes,
            mediaAndTempCacheBytes = cacheBytes.values.sum() - audioCacheBytes,
        )
        emit(cachesStage)

        val offlineRoot = File(context.filesDir, CacheDownloadRepository.OFFLINE_DIR_NAME)
        val entries = cacheDownloads.downloadedContent.value.filterNot { it.isLocal }

        val collections = ArrayList<OfflineCollectionStorage>(entries.size)
        var singleTracks: List<SingleTrackStorage> = emptyList()

        for (entry in entries) {
            val dir = File(offlineRoot, entry.id)
            val isSingle = entry.key == CacheDownloadRepository.SINGLE_DOWNLOADS_KEY
            val dirBytes = directorySizeBytes(dir)
            val cachedSongs = if (isSingle) cacheDownloads.getCachedSongs(entry.key).orEmpty() else emptyList()
            val artUri = if (isSingle) {
                cachedSongs.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl
                    ?: entry.artworkUrl
            } else {
                entry.downloadedVideoIds.firstNotNullOfOrNull { vid ->
                    cacheDownloads.getLocalCoverUriIfPresent(entry.id, vid)
                } ?: entry.artworkUrl
            }
            val displayTitle = if (isSingle) {
                context.getString(R.string.downloads_playlist_title)
            } else {
                entry.title
            }
            if (isSingle) {
                singleTracks = cachedSongs.map { song ->
                    SingleTrackStorage(
                        videoId = song.id,
                        title = song.title.ifBlank { song.id },
                        artist = song.artist,
                        artworkUri = song.thumbnailUrl,
                        bytes = cacheDownloads.songDiskBytes(
                            contentId = entry.id,
                            videoId = song.id,
                            fileName = entry.filesByVideoId[song.id],
                        ),
                    )
                }.sortedByDescending { it.bytes }
            }
            collections.add(
                OfflineCollectionStorage(
                    key = entry.key,
                    id = entry.id,
                    title = displayTitle,
                    subtitle = entry.subtitle,
                    artworkUri = artUri,
                    songCount = entry.filesByVideoId.count { it.value.isNotBlank() }.coerceAtLeast(if (isSingle) cachedSongs.size else entry.songCount),
                    bytes = dirBytes,
                    isSingleDownloads = isSingle,
                )
            )
        }
        val sortedCollections = collections.sortedWith(
            compareByDescending<OfflineCollectionStorage> { it.isSingleDownloads }
                .thenByDescending { it.bytes }
        )
        // Las colecciones ya están medidas: del directorio raíz solo falta lo que no pertenece a ninguna.
        val totalDownloadsBytes = sortedCollections.sumOf { it.bytes } +
            directorySizeBytes(offlineRoot, skip = entries.mapTo(HashSet()) { File(offlineRoot, it.id) })

        VocalModels.refreshStates()
        val vocalStates = VocalModels.states.value
        val vocalDir = File(context.filesDir, "vocal_models")
        val modelItems = buildList {
            VocalModelId.entries.forEach { modelId ->
                val state = vocalStates[modelId]
                val diskBytes = fileFamilySize(vocalDir, modelId.fileName)
                val titleRes = when (modelId) {
                    VocalModelId.BALANCED -> R.string.storage_model_vocal_balanced
                    VocalModelId.STUDIO_HQ -> R.string.storage_model_vocal_studio
                }
                val subtitleRes = when (modelId) {
                    VocalModelId.BALANCED -> R.string.storage_model_vocal_balanced_desc
                    VocalModelId.STUDIO_HQ -> R.string.storage_model_vocal_studio_desc
                }
                add(
                    ModelStorageItem(
                        id = "vocal:${modelId.name}",
                        titleRes = titleRes,
                        subtitleRes = subtitleRes,
                        expectedBytes = modelId.bytes,
                        diskBytes = diskBytes,
                        isInstalled = state is VocalModels.State.Ready || diskBytes >= modelId.bytes,
                        isDownloading = state is VocalModels.State.Downloading,
                        vocalId = modelId,
                    )
                )
            }
            val automixState = AutomixModels.state.value
            val automixBytes = fileFamilySize(context.filesDir, AutomixModels.BEAT.fileName)
            add(
                ModelStorageItem(
                    id = "automix:beat",
                    titleRes = R.string.storage_model_automix,
                    subtitleRes = R.string.storage_model_automix_desc,
                    expectedBytes = AutomixModels.BEAT.bytes,
                    diskBytes = automixBytes,
                    isInstalled = automixState is AutomixModels.State.Ready || automixBytes >= AutomixModels.BEAT.bytes,
                    isDownloading = automixState is AutomixModels.State.Downloading,
                    isAutomix = true,
                )
            )
        }
        val modelsBytes = modelItems.sumOf { it.diskBytes }

        val downloadsStage = cachesStage.copy(
            stage = ScanStage.DOWNLOADS,
            downloadsBytes = totalDownloadsBytes,
            modelsBytes = modelsBytes,
            offlineCollections = sortedCollections,
            singleTracks = singleTracks,
            models = modelItems,
        )
        emit(downloadsStage)

        val databaseDir = context.getDatabasePath("any").parentFile
        // Descargas, cachés y base de datos ya están medidas: recorrerlas otra vez duplicaría el trabajo.
        val alreadyMeasured = buildSet {
            add(offlineRoot)
            databaseDir?.let(::add)
            cacheDirs.values.forEach(::addAll)
        }
        emit(
            downloadsStage.copy(
                stage = ScanStage.COMPLETE,
                databaseBytes = databaseDir?.let { directorySizeBytes(it) } ?: 0L,
                appDataBytes = (directorySizeBytes(context.dataDir, skip = alreadyMeasured) - modelsBytes)
                    .coerceAtLeast(0L),
            )
        )
    }.flowOn(Dispatchers.IO)

    suspend fun deleteOfflineCollection(key: String) {
        cacheDownloads.removeDownloadAndAwait(key)
    }

    suspend fun deleteAllDownloads() {
        cacheDownloads.downloadedContent.value
            .filterNot { it.isLocal }
            .forEach { cacheDownloads.removeDownloadAndAwait(it.key) }
    }

    fun musicCacheLimit(): Long = MusicCacheLimit.read(context)

    suspend fun setMusicCacheLimit(bytes: Long) = playbackManager.get().setStreamCacheLimit(bytes)

    /**
     * Copia el audio descargado a la carpeta [treeUri] elegida por el usuario, con una subcarpeta
     * por descarga. Devuelve cuántas canciones se copiaron.
     */
    suspend fun exportDownloads(
        treeUri: Uri,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val root = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val collections = cacheDownloads.downloadedContent.value
            .filterNot { it.isLocal }
            .mapNotNull { entry ->
                val songs = cacheDownloads.getCachedSongs(entry.key).orEmpty().mapNotNull { song ->
                    song.streamUrl?.let { Uri.parse(it).path }?.let(::File)?.takeIf { it.isFile }?.let { song to it }
                }
                if (songs.isEmpty()) null else entry to songs
            }
        val total = collections.sumOf { it.second.size }
        var done = 0
        onProgress(done, total)
        for ((entry, songs) in collections) {
            val title = if (entry.key == CacheDownloadRepository.SINGLE_DOWNLOADS_KEY) {
                context.getString(R.string.downloads_playlist_title)
            } else {
                entry.title
            }
            val folder = DocumentsContract.createDocument(
                resolver, root, DocumentsContract.Document.MIME_TYPE_DIR, safeFileName(title),
            ) ?: throw IOException("Cannot create folder")
            for ((song, file) in songs) {
                currentCoroutineContext().ensureActive()
                val extension = file.extension.lowercase()
                val name = safeFileName(listOf(song.artist, song.title).filter { it.isNotBlank() }.joinToString(" - "))
                val document = DocumentsContract.createDocument(
                    resolver,
                    folder,
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream",
                    if (extension.isEmpty()) name else "$name.$extension",
                ) ?: throw IOException("Cannot create file")
                val output = resolver.openOutputStream(document) ?: throw IOException("Cannot write file")
                output.use { sink -> file.inputStream().use { it.copyTo(sink) } }
                onProgress(++done, total)
            }
        }
        done
    }

    private fun safeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim(' ', '.').take(120).ifBlank { "audio" }

    suspend fun deleteSingleTrack(videoId: String) {
        cacheDownloads.removeSingleSongAndAwait(videoId)
    }

    suspend fun deleteModel(item: ModelStorageItem): Boolean = withContext(Dispatchers.IO) {
        when {
            item.vocalId != null -> VocalModels.delete(context, item.vocalId)
            item.isAutomix -> AutomixModels.delete()
            else -> false
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearCache(kind: CacheKind) = withContext(Dispatchers.IO) {
        when (kind) {
            CacheKind.STREAMING -> playbackManager.get().clearStreamCache()
            CacheKind.VOCAL_STEMS -> VocalStemDiskCache.clearBlocking(context)
            CacheKind.IMAGES -> runCatching {
                context.imageLoader.diskCache?.clear()
                context.imageLoader.memoryCache?.clear()
            }
            CacheKind.CANVAS -> CanvasCache.clear(context)
            CacheKind.OTHER_TEMP -> otherTempCacheDirs().forEach { dir ->
                if (dir.isDirectory) {
                    if (dir.name.startsWith("cloud-download-")) {
                        runCatching { dir.deleteRecursively() }
                    } else {
                        dir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
                    }
                }
            }
        }
    }

    suspend fun clearAllCaches() {
        CacheKind.entries.forEach { clearCache(it) }
    }

    private fun otherTempCacheDirs(): List<File> {
        val cache = context.cacheDir
        val fixed = listOf(
            "crossmix-analysis-v2",
            "app_updates",
            "shared_cards",
            "crash_reports",
            "soundly_cache",
        ).map { File(cache, it) }
        val dynamicTemps = cache.listFiles { file ->
            file.isDirectory && file.name.startsWith("cloud-download-")
        }?.toList().orEmpty()
        return fixed + dynamicTemps
    }

    private fun fileFamilySize(dir: File, prefixFileName: String): Long {
        if (!dir.isDirectory) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name == prefixFileName || file.name.startsWith("$prefixFileName."))) {
                sum += file.length()
            }
        }
        return sum
    }

    /**
     * Suma los archivos de [root] sin seguir enlaces simbólicos ni entrar en [skip].
     * El recorrido entrega los atributos de cada archivo, así que basta una consulta al disco por archivo.
     */
    private fun directorySizeBytes(root: File, skip: Set<File> = emptySet()): Long {
        if (!root.exists()) return 0L
        val skipPaths = skip.mapTo(HashSet()) { it.toPath() }
        var total = 0L
        Files.walkFileTree(
            root.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                    if (dir in skipPaths) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (!attrs.isSymbolicLink) total += attrs.size()
                    return FileVisitResult.CONTINUE
                }

                // Un archivo puede desaparecer a mitad del recorrido: se ignora y se sigue.
                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult =
                    FileVisitResult.CONTINUE
            },
        )
        return total
    }
}
