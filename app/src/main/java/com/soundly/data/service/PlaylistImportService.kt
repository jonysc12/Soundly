package com.soundly.data.service

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.util.Xml
import com.soundly.data.model.Song
import com.soundly.data.utils.fixEncoding
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

sealed class PlaylistImportResult {
    object Idle : PlaylistImportResult()
    object Loading : PlaylistImportResult()
    data class Success(val data: ImportedPlaylist) : PlaylistImportResult()
    data class Error(val message: String) : PlaylistImportResult()
}

data class ImportedPlaylist(
    val name: String,
    val songIds: List<Long>,
    val totalInFile: Int,
    val foundCount: Int
)

@Singleton
class PlaylistImportService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    internal companion object {
        const val MAX_FILE_SIZE = 512L * 1024L // 512 KB
        const val UNKNOWN_LENGTH = -1L

        fun isDeclaredSizeAllowed(declaredSize: Long?): Boolean =
            declaredSize == null || declaredSize == UNKNOWN_LENGTH || declaredSize in 1L..MAX_FILE_SIZE

        fun readBoundedBytes(inputStream: InputStream, maxBytes: Long = MAX_FILE_SIZE): ByteArray {
            val maxRead = maxBytes + 1L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val output = ByteArrayOutputStream()
            var total = 0L
            while (true) {
                val remainingToCap = (maxRead - total).coerceAtMost(buffer.size.toLong()).toInt()
                if (remainingToCap <= 0) break
                val count = inputStream.read(buffer, 0, remainingToCap)
                if (count < 0) break
                total += count
                if (total > maxBytes) {
                    throw IllegalArgumentException("File too large (Max 512KB)")
                }
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }

        fun parseM3U(inputStream: InputStream): List<PlaylistEntry> {
            val entries = mutableListOf<PlaylistEntry>()
            BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
                var line: String?
                var currentTitle: String? = null
                var currentArtist: String? = null

                while (reader.readLine().also { line = it } != null) {
                    val trimmedLine = line?.trim() ?: continue
                    if (trimmedLine.isEmpty()) continue

                    if (trimmedLine.startsWith("#EXTINF:")) {
                        val info = trimmedLine.substringAfter("#EXTINF:").substringAfter(",")
                        if (info.contains(" - ")) {
                            currentArtist = info.substringBefore(" - ").trim().fixEncoding()
                            currentTitle = info.substringAfter(" - ").trim().fixEncoding()
                        } else {
                            currentTitle = info.trim().fixEncoding()
                        }
                    } else if (!trimmedLine.startsWith("#")) {
                        entries.add(PlaylistEntry(path = trimmedLine, title = currentTitle, artist = currentArtist))
                        currentTitle = null
                        currentArtist = null
                    }
                }
            }
            return entries
        }

        fun findMatch(
            entry: PlaylistEntry,
            songsByPath: Map<String, Song>,
            songsByName: Map<String, List<Song>>,
            songsByMetadata: Map<String, List<Song>>
        ): Song? {
            songsByPath[entry.path]?.let { return it }
            val normalizedPath = entry.path.replace('\\', '/')
            songsByPath[normalizedPath]?.let { return it }
            val entryFileName = getFileNameWithoutExtension(entry.path).lowercase(Locale.ROOT)
            songsByName[entryFileName]?.firstOrNull()?.let { return it }
            if (entry.title != null && entry.artist != null) {
                val metaKey = "${entry.title.lowercase(Locale.ROOT)}|${entry.artist.lowercase(Locale.ROOT)}"
                songsByMetadata[metaKey]?.firstOrNull()?.let { return it }
            } else if (entry.title != null) {
                songsByName[entry.title.lowercase(Locale.ROOT)]?.firstOrNull()?.let { return it }
            }
            return null
        }

        fun getFileNameWithoutExtension(path: String): String {
            val fileName = path.substringAfterLast('/').substringAfterLast('\\')
            return fileName.substringBeforeLast('.')
        }
    }

    suspend fun importPlaylist(uri: Uri, librarySongs: List<Song>): Result<ImportedPlaylist> = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val fileName = getFileNameFromUri(uri) ?: "Imported Playlist"
            val pName = fileName.substringBeforeLast(".")
            val extension = fileName.substringAfterLast(".", "").lowercase(Locale.ROOT)
            if (extension !in setOf("m3u", "m3u8", "xspf")) {
                throw IllegalArgumentException("Unsupported format: $extension")
            }

            // Check reported size when available; -1L (UNKNOWN_LENGTH) is still bounded during read.
            val declaredSize = runCatching {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            }.getOrNull()
            if (declaredSize != null && declaredSize != AssetFileDescriptor.UNKNOWN_LENGTH &&
                !isDeclaredSizeAllowed(declaredSize)
            ) {
                throw IllegalArgumentException("Invalid file size ($declaredSize bytes, max $MAX_FILE_SIZE bytes)")
            }

            val rawBytes = contentResolver.openInputStream(uri)?.use { inputStream ->
                readBoundedBytes(inputStream, MAX_FILE_SIZE)
            } ?: throw IllegalStateException("Cannot open file")

            val fileSize = rawBytes.size.toLong()
            if (fileSize <= 0L || fileSize > MAX_FILE_SIZE) {
                throw IllegalArgumentException("File empty or too large (Max 512KB)")
            }

            val entries = ByteArrayInputStream(rawBytes).use { boundedStream ->
                when (extension) {
                    "m3u", "m3u8" -> parseM3U(boundedStream)
                    "xspf" -> parseXSPF(boundedStream)
                    else -> throw IllegalArgumentException("Unsupported format: $extension")
                }
            }

            if (entries.isEmpty()) {
                throw IllegalArgumentException("File is empty or invalid")
            }

            val foundIds = mutableListOf<Long>()
            var foundCount = 0

            // Index library for faster fuzzy matching
            val songsByPath = librarySongs.associateBy { it.path }
            val songsByName = librarySongs.groupBy { getFileNameWithoutExtension(it.path).lowercase(Locale.ROOT) }
            val songsByMetadata = librarySongs.groupBy {
                "${it.title.lowercase(Locale.ROOT)}|${it.artist.lowercase(Locale.ROOT)}"
            }

            val coroutineContext = currentCoroutineContext()
            entries.forEach { entry ->
                coroutineContext.ensureActive()
                val matchedSong = findMatch(entry, songsByPath, songsByName, songsByMetadata)
                if (matchedSong != null) {
                    foundIds.add(matchedSong.id)
                    foundCount++
                }
            }

            Result.success(
                ImportedPlaylist(
                    name = pName,
                    songIds = foundIds,
                    totalInFile = entries.size,
                    foundCount = foundCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseXSPF(inputStream: InputStream): List<PlaylistEntry> {
        val entries = mutableListOf<PlaylistEntry>()
        val parser = Xml.newPullParser()
        runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        parser.setInput(inputStream, "UTF-8")

        var eventType = parser.eventType
        var currentPath: String? = null
        var currentTitle: String? = null
        var currentArtist: String? = null
        var inTrack = false

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tagName = parser.name
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    if (tagName == "track") inTrack = true
                    if (inTrack) {
                        when (tagName) {
                            "location" -> {
                                val raw = parser.nextText().trim()
                                currentPath = if (raw.startsWith("file://", ignoreCase = true)) {
                                    android.net.Uri.parse(raw).path ?: raw.removePrefix("file://")
                                } else {
                                    raw
                                }
                            }
                            "title" -> currentTitle = parser.nextText().trim().fixEncoding()
                            "creator" -> currentArtist = parser.nextText().trim().fixEncoding()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tagName == "track") {
                        currentPath?.let {
                            entries.add(PlaylistEntry(it, currentTitle, currentArtist))
                        }
                        currentPath = null
                        currentTitle = null
                        currentArtist = null
                        inTrack = false
                    }
                }
            }
            eventType = parser.next()
        }
        return entries
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1) result = cursor.getString(index)
                }
            }
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/') ?: -1
            if (cut != -1) result = result?.substring(cut + 1)
        }
        return result
    }

    internal data class PlaylistEntry(
        val path: String,
        val title: String? = null,
        val artist: String? = null
    )
}
