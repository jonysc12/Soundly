package com.soundly.cloud

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.StandardArtwork
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

private const val MAX_ARTWORK_BYTES = 16 * 1024 * 1024
private const val ORPHAN_TEMP_MAX_AGE_MS = 60 * 60 * 1000L

private val artworkBytesCache = LruCache<String, ByteArray>(32)
private val downloaderInitLock = Any()
@Volatile
private var downloaderReady = false
private val orphanCleanupStarted = AtomicBoolean(false)
private val targetDirFileLock = Any()

/** Repara el contenedor descargado reempaquetándolo a M4A sin filtrar handles nativos ante errores. */
private fun remuxToM4A(inputFile: File, outputFile: File) {
    android.util.Log.d("SoundlyCloudDownload", "Iniciando reempaquetado (remux) a contenedor M4A")
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    try {
        extractor.setDataSource(inputFile.absolutePath)

        var trackIndex = -1
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("audio/") == true) {
                trackIndex = i
                break
            }
        }

        if (trackIndex == -1) {
            throw IllegalStateException("No se encontró pista de audio")
        }

        val createdMuxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = createdMuxer
        val format = extractor.getTrackFormat(trackIndex)
        val mainTrack = createdMuxer.addTrack(format)

        createdMuxer.start()
        muxerStarted = true

        val buffer = ByteBuffer.allocate(1024 * 1024)
        val bufferInfo = android.media.MediaCodec.BufferInfo()

        extractor.selectTrack(trackIndex)
        while (true) {
            bufferInfo.offset = 0
            bufferInfo.size = extractor.readSampleData(buffer, 0)
            if (bufferInfo.size < 0) break

            bufferInfo.presentationTimeUs = extractor.sampleTime
            bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else 0
            createdMuxer.writeSampleData(mainTrack, buffer, bufferInfo)
            extractor.advance()
        }
    } finally {
        if (muxerStarted) {
            runCatching { muxer?.stop() }
        }
        runCatching { muxer?.release() }
        runCatching { extractor.release() }
    }
}

/** Inicializa yt-dlp una sola vez, incluso si hay descargas en paralelo. */
private fun ensureDownloaderReady(context: Context) {
    if (downloaderReady) return
    synchronized(downloaderInitLock) {
        if (downloaderReady) return
        YoutubeDL.getInstance().init(context.applicationContext)
        downloaderReady = true
    }
}

private fun cleanupOrphanedDownloadDirsOnce(cacheDir: File) {
    if (!orphanCleanupStarted.compareAndSet(false, true)) return
    val cutoff = System.currentTimeMillis() - ORPHAN_TEMP_MAX_AGE_MS
    runCatching {
        cacheDir.listFiles { file ->
            file.isDirectory && file.name.startsWith("cloud-download-") && file.lastModified() < cutoff
        }?.forEach { staleDir ->
            runCatching { staleDir.deleteRecursively() }
        }
    }
}

internal fun sanitizeDownloadBaseName(rawTitle: String, fallbackId: String): String {
    val cleaned = rawTitle
        .replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
        .replace(Regex("[\\s_]+"), " ")
        .trim(' ', '.', '_')
        .take(120)
    return cleaned.ifBlank { fallbackId.replace(Regex("[^\\p{L}\\p{N}_-]"), "_").ifBlank { "track" } }
}

private fun reserveTargetFile(targetDir: File, baseName: String, ext: String, songId: String): File {
    synchronized(targetDirFileLock) {
        if (!targetDir.exists()) targetDir.mkdirs()
        val primary = File(targetDir, "$baseName.$ext")
        if (!primary.exists() && primary.createNewFile()) {
            return primary
        }
        val safeIdSuffix = songId.replace(Regex("[^\\p{L}\\p{N}_-]"), "").take(11).ifBlank { "dup" }
        val withId = File(targetDir, "${baseName}_$safeIdSuffix.$ext")
        if (!withId.exists() && withId.createNewFile()) {
            return withId
        }
        var counter = 2
        while (true) {
            val candidate = File(targetDir, "${baseName}_${safeIdSuffix}_$counter.$ext")
            if (!candidate.exists() && candidate.createNewFile()) {
                return candidate
            }
            counter++
        }
    }
}

private fun artworkBytes(url: String): ByteArray? {
    if (url.isBlank()) return null
    artworkBytesCache.get(url)?.let { return it }
    return runCatching {
        sharedHttpClient.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = res.body ?: return@use null
            val declaredLength = body.contentLength()
            if (declaredLength > MAX_ARTWORK_BYTES) return@use null
            body.byteStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_ARTWORK_BYTES) return@use null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }
    }.getOrNull()?.takeIf { it.isNotEmpty() }?.also { bytes ->
        artworkBytesCache.put(url, bytes)
    }
}

private fun canPostDownloadNotifications(
    context: Context,
    notificationManager: NotificationManager,
    notify: Boolean,
): Boolean {
    if (!notify) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
    }
    return notificationManager.areNotificationsEnabled()
}

/**
 * Descarga una canción de YouTube Music.
 *
 * @param targetDir Si se indica, el archivo final se guarda en este directorio (caché privada
 *   de la app) en lugar de insertarlo en MediaStore.
 * @param notify `false` cuando quien llama emite su propia notificación agregada.
 * @return Nombre del archivo guardado dentro de [targetDir], o `null` si se insertó en MediaStore (o falló).
 */
internal suspend fun downloadSong(
    context: Context,
    song: Song,
    cloud: CloudRepository,
    targetDir: File? = null,
    notify: Boolean = true,
    onWaitingForNetwork: (Boolean) -> Unit = {},
    onProgress: (Int) -> Unit,
): String? {
    val localizedContext = runCatching { ContextCompat.getContextForLanguage(context) }.getOrDefault(context)
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channelId = "soundly_downloads"
    val notificationId = song.id.hashCode()
    val notifyLock = Any()
    var isTerminalNotification = false

    val builder = NotificationCompat.Builder(context, channelId)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(localizedContext.getString(R.string.cloud_download_in_progress))
        .setContentText(song.title)
        .setOngoing(true)
        .setProgress(100, 0, false)

    if (notify && notificationManager.getNotificationChannel(channelId) == null) {
        notificationManager.createNotificationChannel(
            NotificationChannel(
                channelId,
                localizedContext.getString(R.string.cloud_download_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
    }

    fun updateNotification(terminal: Boolean = false, mutate: NotificationCompat.Builder.() -> Unit) {
        if (!canPostDownloadNotifications(context, notificationManager, notify)) return
        synchronized(notifyLock) {
            if (!terminal && isTerminalNotification) return
            if (terminal) isTerminalNotification = true
            builder.mutate()
            notificationManager.notify(notificationId, builder.build())
        }
    }

    fun cancelNotification() {
        if (!notify) return
        synchronized(notifyLock) {
            isTerminalNotification = true
            notificationManager.cancel(notificationId)
        }
    }

    var tempDirectory: File? = null

    try {
        DownloadTracker.updateProgress(song, -1)
        val mainHandler = Handler(Looper.getMainLooper())
        val cachedFileName = withContext(Dispatchers.IO) {
            cleanupOrphanedDownloadDirsOnce(context.cacheDir)
            val outputDir = Files.createTempDirectory(context.cacheDir.toPath(), "cloud-download-")
                .toFile().also { tempDirectory = it }

            val (officialMeta, coverBytes, downloadedExt) = cloud.withDownloadNetwork(onWaiting = { waiting ->
                onWaitingForNetwork(waiting)
                val state = if (!waiting) R.string.cloud_download_in_progress
                else if (cloud.playbackSettings.value.wifiOnlyDownloads) R.string.cloud_download_waiting_wifi
                else R.string.cloud_download_waiting_connection
                updateNotification {
                    setContentTitle(localizedContext.getString(state)).setProgress(100, 0, true)
                }
            }) {
                coroutineScope {
                    val metadataDeferred = async {
                        runCatching {
                            getRealMetadata(song.title, song.artist, song.thumbnailUrl, song.id)
                        }.getOrNull()
                    }

                    val transferContext = coroutineContext
                    fun publishProgress(p: Int) {
                        if (p < 0) return
                        mainHandler.post {
                            if (!transferContext.isActive) return@post
                            onProgress(p)
                            DownloadTracker.updateProgress(song, p)
                            updateNotification {
                                setProgress(100, p, false)
                            }
                        }
                    }

                    try {
                        ensureDownloaderReady(context)
                    } catch (e: Exception) {
                        android.util.Log.e("SoundlyCloud", "Error crítico de inicialización: ${e.message}", e)
                        throw Exception(localizedContext.getString(R.string.download_init_error, e.message ?: ""))
                    }

                    val tempFile = File(outputDir, "raw_${song.id}.m4a")
                    if (tempFile.exists()) tempFile.delete()

                    val request = YoutubeDLRequest(song.videoUrl).apply {
                        addOption("-f", cloud.effectiveAudioQuality().ytDlpFormat("bestaudio/best"))
                        addOption("-o", tempFile.absolutePath)
                        addOption("--force-overwrites")
                        addOption("--no-part")
                        addOption("--concurrent-fragments", "16")
                        addOption("--buffer-size", "64k")
                        addOption("--http-chunk-size", "4M")
                        addOption("--extractor-args", "youtube:player_client=ios,android,web_safari")
                    }

                    val response = runInterruptible {
                        YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                            publishProgress(progress.toInt())
                        }
                    }

                    if (response.exitCode != 0) throw Exception(localizedContext.getString(R.string.download_ytdlp_error, response.out ?: ""))

                    val meta = metadataDeferred.await() ?: SongMetadata(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUrl = song.thumbnailUrl,
                    )
                    Triple(meta, runInterruptible { artworkBytes(meta.artworkUrl) }, "m4a")
                }
            }

            val ytTrack = officialMeta.title.ifBlank { song.title }
            val ytArtist = officialMeta.artist
            val ytAlbum = officialMeta.album.ifBlank { song.album }.ifBlank { localizedContext.getString(R.string.soundly_cloud) }

            val downloadedFile = outputDir.listFiles()?.find { it.name.startsWith("raw_${song.id}") && it.length() > 1024 }
                ?: throw Exception(localizedContext.getString(R.string.download_file_not_found))

            val fixedFile = File(outputDir, "fixed_${song.id}.$downloadedExt")
            if (downloadedExt == "m4a") {
                try {
                    remuxToM4A(downloadedFile, fixedFile)
                    downloadedFile.delete()
                } catch (_: Exception) {
                    if (!downloadedFile.renameTo(fixedFile)) {
                        downloadedFile.inputStream().use { input ->
                            fixedFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        downloadedFile.delete()
                    }
                }
            } else {
                if (!downloadedFile.renameTo(fixedFile)) {
                    downloadedFile.inputStream().use { input ->
                        fixedFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    downloadedFile.delete()
                }
            }

            try {
                val audioFile = AudioFileIO.read(fixedFile)
                val tag = audioFile.tag ?: audioFile.createDefaultTag().also { audioFile.tag = it }
                tag.setField(FieldKey.TITLE, ytTrack)
                tag.setField(FieldKey.ARTIST, ytArtist)
                tag.setField(FieldKey.ALBUM, ytAlbum)
                officialMeta.year.let { if (it.isNotBlank()) tag.setField(FieldKey.YEAR, it) }

                coverBytes?.let { bytes ->
                    val artwork = StandardArtwork()
                    artwork.binaryData = bytes
                    tag.deleteArtworkField()
                    tag.setField(artwork)
                }
                audioFile.commit()
            } catch (e: Exception) {
                android.util.Log.e("SoundlyCloudDownload", "Error al aplicar etiquetas de audio: ${e.message}")
            }

            val safeName = sanitizeDownloadBaseName(ytTrack, song.id)
            val finalFileName = "$safeName.$downloadedExt"
            val finalMimeType = when (downloadedExt) {
                "flac" -> "audio/flac"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                else -> "audio/mp4"
            }

            if (targetDir != null) {
                val cachedFile = reserveTargetFile(targetDir, safeName, downloadedExt, song.id)
                try {
                    if (!fixedFile.renameTo(cachedFile)) {
                        fixedFile.inputStream().use { input ->
                            cachedFile.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                } catch (e: Exception) {
                    runCatching { cachedFile.delete() }
                    throw e
                }
                fixedFile.delete()
                return@withContext cachedFile.name
            }

            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, finalFileName)
                put(MediaStore.Audio.Media.TITLE, ytTrack)
                put(MediaStore.Audio.Media.ARTIST, ytArtist)
                put(MediaStore.Audio.Media.ALBUM, ytAlbum)
                officialMeta.year.let { if (it.isNotBlank()) put(MediaStore.Audio.Media.YEAR, it.toIntOrNull() ?: 0) }
                put(MediaStore.Audio.Media.MIME_TYPE, finalMimeType)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SoundlyCloud")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException(localizedContext.getString(R.string.download_mediastore_entry_error))
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    fixedFile.inputStream().use { it.copyTo(out) }
                } ?: throw IOException(localizedContext.getString(R.string.download_output_stream_error, uri.toString()))
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw e
            }
            fixedFile.delete()

            null
        }

        withContext(Dispatchers.Main) {
            onProgress(100)
            updateNotification(terminal = true) {
                setContentTitle(localizedContext.getString(R.string.download_complete_title))
                    .setContentText(song.title)
                    .setOngoing(false)
                    .setProgress(0, 0, false)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
            }
            android.util.Log.d("SoundlyCloudDownload", "Descarga completada con éxito: ${song.title} (${song.id})")
        }
        return cachedFileName
    } catch (cancelled: CancellationException) {
        cancelNotification()
        throw cancelled
    } catch (e: Exception) {
        withContext(Dispatchers.Main) {
            updateNotification(terminal = true) {
                setContentTitle(localizedContext.getString(R.string.download_failed_title))
                    .setContentText(e.message)
                    .setOngoing(false)
                    .setProgress(0, 0, false)
            }
            android.util.Log.e("SoundlyCloudDownload", "Error en descarga de ${song.title}: ${e.message}", e)
        }
        return null
    } finally {
        DownloadTracker.removeActiveDownload(song.id)
        withContext(NonCancellable + Dispatchers.IO) { tempDirectory?.deleteRecursively() }
    }
}
