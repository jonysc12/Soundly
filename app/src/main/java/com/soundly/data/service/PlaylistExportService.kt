package com.soundly.data.service

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.soundly.data.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlSerializer
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistExportService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun exportPlaylist(uri: Uri, songs: List<Song>, format: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val outputStream = contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open output stream")

            outputStream.use { stream ->
                BufferedWriter(OutputStreamWriter(stream, StandardCharsets.UTF_8)).use { writer ->
                    when (format.lowercase()) {
                        "m3u", "m3u8" -> writeM3U(writer, songs)
                        "xspf" -> writeXSPF(writer, songs)
                        else -> throw IllegalArgumentException("Unsupported format: $format")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun writeM3U(writer: BufferedWriter, songs: List<Song>) {
        writer.write("#EXTM3U")
        writer.newLine()

        songs.forEach { song ->
            val durationInSeconds = song.duration / 1000
            val safeArtist = sanitizeLine(song.artist)
            val safeTitle = sanitizeLine(song.title)
            val safePath = sanitizeLine(song.path)
            writer.write("#EXTINF:$durationInSeconds,$safeArtist - $safeTitle")
            writer.newLine()
            writer.write(safePath)
            writer.newLine()
        }
    }

    private fun sanitizeLine(value: String): String =
        value.replace("\r", " ").replace("\n", " ")

    private fun writeXSPF(writer: BufferedWriter, songs: List<Song>) {
        val serializer: XmlSerializer = Xml.newSerializer()
        val stringWriter = StringWriter()

        serializer.setOutput(stringWriter)
        serializer.startDocument("UTF-8", true)
        serializer.startTag("", "playlist")
        serializer.attribute("", "version", "1")
        serializer.attribute("", "xmlns", "http://xspf.org/ns/0/")

        serializer.startTag("", "trackList")
        songs.forEach { song ->
            serializer.startTag("", "track")

            serializer.startTag("", "location")
            val encodedPath = if (song.path.startsWith("content://") || song.path.startsWith("file://")) {
                song.path
            } else {
                android.net.Uri.fromFile(java.io.File(song.path)).toString()
            }
            serializer.text(encodedPath)
            serializer.endTag("", "location")

            serializer.startTag("", "title")
            serializer.text(song.title)
            serializer.endTag("", "title")

            serializer.startTag("", "creator")
            serializer.text(song.artist)
            serializer.endTag("", "creator")

            serializer.startTag("", "album")
            serializer.text(song.album)
            serializer.endTag("", "album")

            serializer.startTag("", "duration")
            serializer.text(song.duration.toString())
            serializer.endTag("", "duration")

            serializer.endTag("", "track")
        }
        serializer.endTag("", "trackList")
        serializer.endTag("", "playlist")
        serializer.endDocument()

        writer.write(stringWriter.toString())
    }
}
