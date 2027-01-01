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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.StandardArtwork
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private const val MAX_ARTWORK_BYTES = 16 * 1024 * 1024
private const val ORPHAN_TEMP_MAX_AGE_MS = 60 * 60 * 1000L
private const val MIN_AUDIO_BYTES = 1024L
private const val MAX_CHUNK_RETRIES = 2
private val CONTENT_RANGE_REGEX = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)
private val CLEN_PARAM_REGEX = Regex("[?&]clen=(\\d+)")

private fun isHlsStreamUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.ROOT)
    val path = lower.substringBefore('?')
    return path.endsWith(".m3u8") ||
        lower.contains("mime=application%2fx-mpegurl") ||
        lower.contains("mime=application/x-mpegurl")
}

private fun inferAudioExtension(url: String, contentType: String, isM4aHint: Boolean): String {
    val mime = contentType.lowercase(Locale.ROOT).substringBefore(';').trim()
    val urlLower = url.lowercase(Locale.ROOT)
    val path = urlLower.substringBefore('?')
    return when {
        mime in setOf("audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac") ||
            urlLower.contains("mime=audio%2fmp4") || urlLower.contains("mime=audio/mp4") ||
            path.endsWith(".m4a") || path.endsWith(".mp4") -> "m4a"
        mime == "audio/webm" || mime == "video/webm" ||
            urlLower.contains("mime=audio%2fwebm") || urlLower.contains("mime=audio/webm") ||
            path.endsWith(".webm") -> "webm"
        mime in setOf("audio/ogg", "audio/opus", "application/ogg") ||
            path.endsWith(".ogg") || path.endsWith(".opus") -> "ogg"
        mime in setOf("audio/mpeg", "audio/mp3") || path.endsWith(".mp3") -> "mp3"
        mime == "audio/flac" || mime == "audio/x-flac" || path.endsWith(".flac") -> "flac"
        mime in setOf("audio/wav", "audio/x-wav", "audio/wave") || path.endsWith(".wav") -> "wav"
        isM4aHint -> "m4a"
        else -> "webm"
    }
}

internal fun extractYtDlpError(stdout: String?, stderr: String?): String {
    val errLines = stderr.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val outLines = stdout.orEmpty().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val primary = errLines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
        ?: errLines.lastOrNull()
        ?: outLines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
        ?: outLines.lastOrNull()
        ?: "exit code non-zero"
    return primary.take(240)
}

/**
 * Descarga un stream directo resuelto por InnerTube/NewPipe/etc. usando OkHttp y las cabeceras
 * exactas de [StreamHeaders] (con peticiones Range por bloques para `googlevideo.com`).
 *
 * @return Extensión real del contenedor (`m4a`, `webm`, `mp3`, ...) si tuvo éxito, o `null` si
 *   conviene intentar con el fallback `yt-dlp`.
 */
private suspend fun downloadDirectStream(
    cloud: CloudRepository,
    song: Song,
    outputDir: File,
    safeTempId: String,
    publishProgress: (Int) -> Unit,
): String? {
    val watchUrl = song.videoUrl.ifBlank { "https://www.youtube.com/watch?v=${song.id}" }
    val attempts = listOf<suspend () -> Song?>(
        { cloud.resolveSingleUrlFast(watchUrl, forceRefresh = false) },
        { cloud.resolveSingleUrlFast(watchUrl, forceRefresh = true) },
        { cloud.resolveSingleUrl(watchUrl) },
    )
    var lastUrl: String? = null

    for ((attemptIndex, resolver) in attempts.withIndex()) {
        val resolved = runCatching { resolver() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        val streamUrl = resolved?.streamUrl?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: continue
        if (attemptIndex > 0 && streamUrl == lastUrl) continue
        lastUrl = streamUrl
        if (isHlsStreamUrl(streamUrl)) {
            android.util.Log.d("SoundlyCloudDownload", "Stream HLS detectado para ${song.id}, delegando a yt-dlp")
            return null
        }

        val identity = StreamHeaders.clientFor(streamUrl)
        val userAgent = identity?.userAgent ?: DEFAULT_STREAM_UA
        val maxChunk = StreamHeaders.maxRangeBytesFor(streamUrl)
        val initialTotal = CLEN_PARAM_REGEX.find(streamUrl)?.groupValues?.get(1)?.toLongOrNull() ?: -1L
        val tempDownload = safeChildInDir(outputDir, "raw_${safeTempId}.part")
        if (tempDownload.exists()) tempDownload.delete()

        val resultExt = try {
            withContext(Dispatchers.IO) {
                var offset = 0L
                var totalBytes = initialTotal
                var detectedExt: String? = null
                var finished = false
                val buffer = ByteArray(64 * 1024)

                FileOutputStream(tempDownload).use { out ->
                    while (!finished) {
                        if (!coroutineContext.isActive) throw CancellationException()
                        val useRange = maxChunk != Long.MAX_VALUE
                        val endInclusive = if (useRange) {
                            if (totalBytes > 0L) minOf(offset + maxChunk - 1L, totalBytes - 1L)
                            else offset + maxChunk - 1L
                        } else {
                            -1L
                        }

                        var chunkSuccess = false
                        var retry = 0
                        while (!chunkSuccess) {
                            if (!coroutineContext.isActive) throw CancellationException()
                            val reqBuilder = Request.Builder()
                                .url(streamUrl)
                                .get()
                                .header("User-Agent", userAgent)
                            if (useRange) {
                                reqBuilder.header("Range", "bytes=$offset-$endInclusive")
                            }
                            identity?.extraHeaders?.forEach { (k, v) -> reqBuilder.header(k, v) }

                            try {
                                cloud.streamingHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                    val code = resp.code
                                    if (code == 416 && offset > MIN_AUDIO_BYTES && totalBytes > 0L && offset >= totalBytes) {
                                        finished = true
                                        chunkSuccess = true
                                        return@use
                                    }
                                    if (code == 403 || code == 404 || code == 410) {
                                        throw StreamRejectedException("HTTP $code")
                                    }
                                    if (code >= 500 && retry < MAX_CHUNK_RETRIES) {
                                        throw IOException("HTTP $code")
                                    }
                                    if (code !in 200..299) {
                                        throw IOException("HTTP inesperado $code")
                                    }

                                    val contentType = resp.header("Content-Type").orEmpty()
                                    if (contentType.startsWith("text/", ignoreCase = true) ||
                                        contentType.contains("mpegurl", ignoreCase = true)
                                    ) {
                                        throw StreamRejectedException("Content-Type no descargable: $contentType")
                                    }
                                    if (detectedExt == null) {
                                        detectedExt = inferAudioExtension(streamUrl, contentType, resolved.isM4A)
                                    }

                                    if (code == 206) {
                                        val rangeMatch = resp.header("Content-Range")?.let { CONTENT_RANGE_REGEX.find(it) }
                                        if (rangeMatch != null) {
                                            val parsedTotal = rangeMatch.groupValues[3].toLongOrNull()
                                            if (parsedTotal != null && parsedTotal > 0L) {
                                                totalBytes = parsedTotal
                                            }
                                        }
                                    } else if (offset == 0L) {
                                        val cl = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                                        if (cl > 0L) totalBytes = cl
                                    }

                                    val bodyStream = resp.body?.byteStream() ?: throw IOException("Cuerpo HTTP vacío")
                                    var chunkWritten = 0L
                                    var lastPublishedPct = -1
                                    while (true) {
                                        if (!coroutineContext.isActive) throw CancellationException()
                                        val read = bodyStream.read(buffer)
                                        if (read < 0) break
                                        out.write(buffer, 0, read)
                                        chunkWritten += read
                                        offset += read
                                        if (totalBytes > 0L) {
                                            val pct = ((offset * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                            if (pct != lastPublishedPct) {
                                                lastPublishedPct = pct
                                                publishProgress(pct)
                                            }
                                        }
                                    }

                                    if (code == 200 || !useRange) {
                                        finished = true
                                    } else if (chunkWritten == 0L) {
                                        finished = true
                                    } else if (totalBytes > 0L && offset >= totalBytes) {
                                        finished = true
                                    }
                                    chunkSuccess = true
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: StreamRejectedException) {
                                throw e
                            } catch (e: IOException) {
                                if (retry >= MAX_CHUNK_RETRIES) throw e
                                retry++
                                delay(250L * retry)
                            }
                        }
                    }
                }

                val isComplete = offset > MIN_AUDIO_BYTES && (totalBytes <= 0L || offset >= totalBytes)
                if (!isComplete) {
                    android.util.Log.w(
                        "SoundlyCloudDownload",
                        "Descarga directa incompleta para ${song.id}: $offset/$totalBytes bytes"
                    )
                    null
                } else {
                    val ext = detectedExt ?: if (resolved.isM4A) "m4a" else "webm"
                    val finalRaw = safeChildInDir(outputDir, "raw_${safeTempId}.$ext")
                    if (finalRaw.exists()) finalRaw.delete()
                    if (!tempDownload.renameTo(finalRaw)) {
                        tempDownload.inputStream().use { input ->
                            finalRaw.outputStream().use { out -> input.copyTo(out) }
                        }
                        tempDownload.delete()
                    }
                    ext
                }
            }
        } catch (e: CancellationException) {
            runCatching { tempDownload.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { tempDownload.delete() }
            android.util.Log.w(
                "SoundlyCloudDownload",
                "Descarga directa intento #${attemptIndex + 1} falló para ${song.id}: ${e.message}"
            )
            null
        }

        if (resultExt != null) {
            android.util.Log.d(
                "SoundlyCloudDownload",
                "Descarga directa exitosa para ${song.id} (.$resultExt, intento #${attemptIndex + 1})"
            )
            return resultExt
        }
    }
    return null
}

private class StreamRejectedException(message: String) : IOException(message)

private const val DEFAULT_STREAM_UA = "com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 14; es_MX)"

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

fun sanitizeOfflineId(rawId: String): String =
    rawId.replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_').take(48).ifBlank {
        rawId.hashCode().toUInt().toString(16)
    }

fun detectImageExtension(bytes: ByteArray): String = when {
    bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "png"
    bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte() -> "webp"
    else -> "jpg"
}

private fun sanitizeTempFileId(rawId: String): String = sanitizeOfflineId(rawId)

private fun safeChildInDir(baseDir: File, fileName: String): File {
    val baseCanonical = baseDir.canonicalFile
    val candidate = File(baseCanonical, fileName).canonicalFile
    val basePrefix = if (baseCanonical.path.endsWith(File.separator)) baseCanonical.path else baseCanonical.path + File.separator
    if (candidate.path != baseCanonical.path && !candidate.path.startsWith(basePrefix)) {
        throw SecurityException("Unsafe download path rejected")
    }
    return candidate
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
    onError: (String) -> Unit = {},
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

                    val safeTempId = sanitizeTempFileId(song.id)
                    val directExt = downloadDirectStream(
                        cloud = cloud,
                        song = song,
                        outputDir = outputDir,
                        safeTempId = safeTempId,
                        publishProgress = ::publishProgress,
                    )

                    val finalExt = if (directExt != null) {
                        directExt
                    } else {
                        try {
                            ensureDownloaderReady(context)
                        } catch (e: Exception) {
                            android.util.Log.e("SoundlyCloud", "Error crítico de inicialización: ${e.message}", e)
                            throw Exception(localizedContext.getString(R.string.download_init_error, e.message ?: ""))
                        }

                        val tempFile = safeChildInDir(outputDir, "raw_${safeTempId}.m4a")
                        if (tempFile.exists()) tempFile.delete()

                        val watchUrl = song.videoUrl.ifBlank { "https://www.youtube.com/watch?v=${song.id}" }
                        val request = YoutubeDLRequest(watchUrl).apply {
                            addOption("-f", cloud.effectiveAudioQuality().ytDlpFormat("bestaudio/best"))
                            addOption("-o", tempFile.absolutePath)
                            addOption("--force-overwrites")
                            addOption("--no-part")
                            addOption("--no-playlist")
                            addOption("--ignore-config")
                            addOption("--no-cache-dir")
                            addOption("--socket-timeout", "15")
                            addOption("--concurrent-fragments", "4")
                            addOption("--buffer-size", "64k")
                            addOption("--http-chunk-size", "4M")
                        }

                        val response = runInterruptible {
                            YoutubeDL.getInstance().execute(request, null) { progress, _, _ ->
                                publishProgress(progress.toInt())
                            }
                        }

                        if (response.exitCode != 0) {
                            val detail = extractYtDlpError(response.out, response.err)
                            android.util.Log.e("SoundlyCloudDownload", "yt-dlp falló para ${song.id}: $detail")
                            throw Exception(localizedContext.getString(R.string.download_ytdlp_error, detail))
                        }
                        "m4a"
                    }

                    val meta = metadataDeferred.await() ?: SongMetadata(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        artworkUrl = song.thumbnailUrl,
                    )
                    val preferredArtUrl = meta.artworkUrl.ifBlank { song.thumbnailUrl }.forceSquareHighRes()
                    val fetchedCover = runInterruptible {
                        listOf(preferredArtUrl, meta.artworkUrl, song.thumbnailUrl)
                            .filter { it.isNotBlank() }
                            .distinct()
                            .firstNotNullOfOrNull { artworkBytes(it) }
                    }
                    Triple(meta, fetchedCover, finalExt)
                }
            }

            val ytTrack = officialMeta.title.ifBlank { song.title }
            val ytArtist = officialMeta.artist
            val ytAlbum = officialMeta.album.ifBlank { song.album }.ifBlank { localizedContext.getString(R.string.soundly_cloud) }

            val safeTempId = sanitizeTempFileId(song.id)
            val downloadedFile = outputDir.listFiles()?.find { it.name.startsWith("raw_${safeTempId}") && it.length() > 1024 }
                ?: throw Exception(localizedContext.getString(R.string.download_file_not_found))

            val fixedFile = safeChildInDir(outputDir, "fixed_${safeTempId}.$downloadedExt")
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

            if (downloadedExt != "webm") {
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
            }

            val safeName = sanitizeDownloadBaseName(ytTrack, song.id)
            val finalFileName = "$safeName.$downloadedExt"
            val finalMimeType = when (downloadedExt) {
                "flac" -> "audio/flac"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "webm" -> "audio/webm"
                "ogg" -> "audio/ogg"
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
                if (coverBytes != null && coverBytes.isNotEmpty()) {
                    runCatching {
                        val coverExt = detectImageExtension(coverBytes)
                        val coverFile = safeChildInDir(targetDir, "cover_${sanitizeOfflineId(song.id)}.$coverExt")
                        val coverTmp = safeChildInDir(targetDir, "cover_${sanitizeOfflineId(song.id)}.$coverExt.tmp")
                        coverTmp.writeBytes(coverBytes)
                        if (coverFile.exists()) coverFile.delete()
                        if (!coverTmp.renameTo(coverFile)) {
                            coverTmp.copyTo(coverFile, overwrite = true)
                            coverTmp.delete()
                        }
                    }
                }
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
        onError(e.message.orEmpty())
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
