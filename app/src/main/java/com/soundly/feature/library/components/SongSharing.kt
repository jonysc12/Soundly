package com.soundly.feature.library.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.R
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.player.LyricsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val YOUTUBE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
private val YOUTUBE_URL_ID_REGEX = Regex("(?:[?&]v=|youtu\\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})(?:[&#?/]|$)")
private val GOOGLEVIDEO_ID_REGEX = Regex("(?:^|[?&])id=([A-Za-z0-9_-]{11})(?:&|$)")
private val YT_THUMB_SHARE_REGEX = Regex("/(?:vi|vi_webp)/([A-Za-z0-9_-]{11})/")
private val LRC_TAG_PREFIX_REGEX = Regex("^\\s*(?:\\[[^]]+])+\\s*")

internal fun youtubeShareUrl(path: String, videoId: String?): String? {
    val cleanId = videoId?.trim()
    if (!cleanId.isNullOrBlank() && YOUTUBE_VIDEO_ID_REGEX.matches(cleanId)) {
        return "https://music.youtube.com/watch?v=$cleanId"
    }
    val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
    for (candidate in sequenceOf(path, decoded)) {
        val host = runCatching { URI(candidate).host?.lowercase().orEmpty() }.getOrDefault("")
        val isYoutubeHost = host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")
        if (isYoutubeHost) {
            YOUTUBE_URL_ID_REGEX.find(candidate)?.groupValues?.getOrNull(1)?.let {
                return "https://music.youtube.com/watch?v=$it"
            }
        } else if (host == "googlevideo.com" || host.endsWith(".googlevideo.com")) {
            GOOGLEVIDEO_ID_REGEX.find(candidate)?.groupValues?.getOrNull(1)?.let {
                return "https://music.youtube.com/watch?v=$it"
            }
        }
    }
    return null
}

enum class ShareCardStyle {
    SOFT,
    VIBRANT,
    DARK,
}

internal fun isLocalShareSong(song: Song): Boolean {
    val scheme = Uri.parse(song.path).scheme
    return scheme.isNullOrBlank() || scheme == "file" || scheme == "content"
}

/** Uses the largest public artwork variant available without changing the stored song. */
internal fun shareArtworkModel(song: Song): Any {
    val thumbnail = song.thumbnailUrl.orEmpty()
    if (thumbnail.isBlank()) return song.artworkUri
    return when {
        "googleusercontent.com" in thumbnail || "ggpht.com" in thumbnail ->
            thumbnail.substringBeforeLast('=') + "=w1200-h1200-l90-rj"
        else -> {
            val id = YT_THUMB_SHARE_REGEX.find(thumbnail)?.groupValues?.getOrNull(1)
            if (id != null) "https://i.ytimg.com/vi/$id/maxresdefault.jpg" else thumbnail
        }
    }
}

@Singleton
class SongSharing @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MusicRepository,
    private val cloud: CloudRepository,
) {
    private val lyricsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { LyricsRepository(context) }
    private val imageLoader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { context.imageLoader }
    private val cardRenderer by lazy { SongShareCardRenderer(context) }
    private val artworkCache = LruCache<Long, Bitmap>(4)

    /** Compatibility fallback for screens that do not live inside the Home host. */
    suspend fun share(song: Song): Boolean = shareOriginal(song)

    suspend fun loadLyrics(song: Song): List<String> = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(song.path)
        val audioFile = when (parsed.scheme) {
            null, "" -> File(song.path).takeIf(File::isFile)
            "file" -> parsed.path?.let(::File)?.takeIf(File::isFile)
            else -> null
        }
        val audioUri = parsed.takeIf { it.scheme == "content" }
        val state = withTimeoutOrNull(12_000L) {
            lyricsRepository.loadLyrics(
                audioFile = audioFile,
                audioUri = audioUri,
                title = song.title,
                artist = song.artist,
                album = song.album,
                duration = song.duration,
                videoId = resolveKnownVideoId(song),
            )
        } ?: return@withContext emptyList()

        val lines = when {
            state.structuredLines.isNotEmpty() -> state.structuredLines.map { it.text }
            state.syncedLines.isNotEmpty() -> state.syncedLines.map { it.text }
            !state.track?.lines.isNullOrEmpty() -> state.track!!.lines.map { it.text }
            !state.plainText.isNullOrBlank() -> state.plainText.lineSequence().toList()
            else -> emptyList()
        }
        lines.asSequence()
            .map { line -> line.replace(LRC_TAG_PREFIX_REGEX, "").trim() }
            .filter { it.isNotBlank() && it.length <= 320 }
            .distinct()
            .take(250)
            .toList()
    }

    suspend fun copyLink(song: Song): Boolean {
        val link = resolveShareUrl(song) ?: return showFailure()
        return withContext(Dispatchers.Main) {
            runCatching {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(song.title, link))
                Toast.makeText(context, R.string.share_link_copied, Toast.LENGTH_SHORT).show()
            }.isSuccess
        }
    }

    suspend fun shareOriginal(song: Song): Boolean {
        val intent = withContext(Dispatchers.IO) { originalShareIntent(song) }
        if (intent == null) return showFailure()
        return launchChooser(intent)
    }

    internal suspend fun renderCard(
        song: Song,
        lyrics: List<String>,
        style: ShareCardStyle,
        isPreview: Boolean = false,
    ): Bitmap {
        val artwork = withContext(Dispatchers.IO) { loadArtwork(song) }
        val scale = if (isPreview) 0.5f else 1f
        return withContext(Dispatchers.Default) {
            cardRenderer.render(song, artwork, lyrics.take(5), style, scale = scale)
        }
    }

    internal suspend fun shareCard(song: Song, bitmap: Bitmap): Boolean {
        val file = withContext(Dispatchers.IO) {
            runCatching { saveShareCard(song, bitmap) }.getOrNull()
        } ?: return showFailure()
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull() ?: return showFailure()
        val link = resolveShareUrl(song)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, song.title)
            putExtra(
                Intent.EXTRA_TEXT,
                buildString {
                    append(song.title).append(" — ").append(song.artist)
                    if (link != null) append('\n').append(link)
                },
            )
            clipData = ClipData.newUri(context.contentResolver, song.title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launchChooser(intent)
    }

    private suspend fun resolveKnownVideoId(song: Song): String? = withContext(Dispatchers.IO) {
        cloud.findVideoIdByHash(song.id)
            ?: repository.observeCloudTracks().first()[song.id]?.videoId
            ?: song.thumbnailUrl?.let {
                YT_THUMB_SHARE_REGEX.find(it)?.groupValues?.getOrNull(1)
            }
    }

    private suspend fun resolveShareUrl(song: Song): String? = withContext(Dispatchers.IO) {
        if (isLocalShareSong(song)) return@withContext null
        youtubeShareUrl(song.path, resolveKnownVideoId(song))
            ?: "https://music.youtube.com/search?q=" +
                URLEncoder.encode("${song.title} ${song.artist}", "UTF-8")
    }

    private suspend fun originalShareIntent(song: Song): Intent? {
        localShareUri(song)?.let { localUri ->
            return Intent(Intent.ACTION_SEND).apply {
                type = context.contentResolver.getType(localUri) ?: "audio/*"
                putExtra(Intent.EXTRA_STREAM, localUri)
                putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}")
                clipData = ClipData.newUri(context.contentResolver, song.title, localUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val url = resolveShareUrl(song) ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, song.title)
            putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}\n$url")
        }
    }

    private fun localShareUri(song: Song): Uri? {
        val path = Uri.parse(song.path)
        return when {
            path.scheme == "content" -> path
            path.scheme == "file" || path.scheme.isNullOrBlank() -> {
                val filePath = if (path.scheme == "file") path.path.orEmpty() else song.path
                val file = File(filePath)
                if (!file.isFile) return null
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull() ?: resolveMediaStoreUri(song, file)
            }
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveMediaStoreUri(song: Song, file: File): Uri? {
        val canonicalPath = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        if (song.id > 0L) {
            val candidate = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id)
            val valid = runCatching {
                context.contentResolver.query(
                    candidate,
                    arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    val rowPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    rowPath.isNullOrBlank() || runCatching { File(rowPath).canonicalPath }.getOrNull() == canonicalPath
                } == true
            }.getOrDefault(false)
            if (valid) return candidate
        }
        return runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DATA} = ?",
                arrayOf(canonicalPath),
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private suspend fun launchChooser(intent: Intent): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.share_music_title)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }.onFailure {
            Toast.makeText(context, R.string.media_share_failed, Toast.LENGTH_SHORT).show()
        }.isSuccess
    }

    private suspend fun showFailure(): Boolean = withContext(Dispatchers.Main) {
        Toast.makeText(context, R.string.media_share_failed, Toast.LENGTH_SHORT).show()
        false
    }

    private fun saveShareCard(song: Song, bitmap: Bitmap): File {
        val outputDir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val expiry = System.currentTimeMillis() - 86_400_000L
        outputDir.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }

        val output = File.createTempFile("soundly_${song.id}_", ".jpg", outputDir)
        try {
            BufferedOutputStream(FileOutputStream(output), 32 * 1024).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out))
            }
        } catch (error: Exception) {
            output.delete()
            throw error
        }
        return output
    }

    private suspend fun loadArtwork(song: Song): Bitmap? {
        artworkCache.get(song.id)?.takeIf { !it.isRecycled }?.let { return it }
        val candidates = listOf(shareArtworkModel(song), song.thumbnailUrl, song.artworkUri)
            .filterNotNull()
            .distinctBy(Any::toString)
        for (candidate in candidates) {
            val request = ImageRequest.Builder(context)
                .data(candidate)
                .size(640)
                .allowHardware(false)
                .build()
            val result = imageLoader.execute(request) as? SuccessResult
            val bitmap = result?.drawable?.toBitmap(config = Bitmap.Config.ARGB_8888)
            if (bitmap != null) {
                artworkCache.put(song.id, bitmap)
                return bitmap
            }
        }
        return null
    }
}
