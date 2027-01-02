package com.soundly.assistant

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Convierte un archivo de audio que manda otra app en una canción. Si ya está en la biblioteca, es esa; si no, se
 * guarda una copia: el permiso para leerlo se pierde en cuanto se cierra la app, y la cola tiene que seguir sonando.
 */
@Singleton
class SharedAudio @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
) {
    private val folder = File(context.cacheDir, "shared_audio")

    private class Source(val uri: Uri, val name: String, val size: Long)

    /** Las que se pudieron abrir, en el mismo orden. Las copias de [inUse], las de la cola, no se borran. */
    suspend fun songs(uris: List<Uri>, inUse: Set<String> = emptySet()): List<Song> = withContext(Dispatchers.IO) {
        val opened = uris.take(MAX_FILES).mapNotNull { uri ->
            try {
                open(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo abrir el audio compartido: ${e.message}")
                null
            }
        }
        prune(keep = inUse + opened.map { it.path })
        opened
    }

    private suspend fun open(uri: Uri): Song? {
        // Nada de lo que guarda la propia app, aunque otra lo pida.
        if (uri.authority?.startsWith(context.packageName) == true) return null
        if (uri.scheme == "file" && uri.path?.let { File(it).canonicalPath.startsWith(context.dataDir.canonicalPath) } != false) return null
        // La dirección de una carpeta entera: su primera canción no es lo que se quería abrir.
        if (uri.scheme == "content" && context.contentResolver.getType(uri)?.startsWith("vnd.android.cursor.dir") == true) return null
        val source = describe(uri)
        inLibrary(source)?.let { return it }
        val file = copy(source) ?: return null
        return read(file, source)
    }

    private fun describe(uri: Uri): Source {
        if (uri.scheme == "file") return File(requireNotNull(uri.path)).let { Source(uri, it.name, it.length()) }
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        context.contentResolver.query(uri, columns, null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                val name = row.getColumnIndex(columns[0]).takeIf { it >= 0 }?.let(row::getString)
                val size = row.getColumnIndex(columns[1]).takeIf { it >= 0 && !row.isNull(it) }?.let(row::getLong) ?: 0L
                return Source(uri, name ?: uri.lastPathSegment.orEmpty(), size)
            }
        }
        return Source(uri, uri.lastPathSegment.orEmpty(), 0L)
    }

    private suspend fun inLibrary(source: Source): Song? {
        val library = withTimeoutOrNull(LIBRARY_WAIT_MS) { musicRepository.librarySongsFlow.first { it.isNotEmpty() } } ?: return null
        if (source.uri.authority == MediaStore.AUTHORITY) {
            source.uri.lastPathSegment?.toLongOrNull()?.let { id -> library.firstOrNull { it.id == id } }?.let { return it }
        }
        if (source.uri.scheme == "file") library.firstOrNull { it.path == source.uri.path }?.let { return it }
        if (source.size <= 0L) return null
        return library.firstOrNull { song -> File(song.path).let { it.name == source.name && it.length() == source.size } }
    }

    /** El mismo archivo abierto dos veces usa la misma copia. */
    private fun copy(source: Source): File? {
        folder.mkdirs()
        val key = digest("${source.name}|${source.size}|${if (source.size > 0L) "" else source.uri}")
        val file = File(folder, "$key.${extension(source)}")
        if (file.exists() && (source.size <= 0L || file.length() == source.size)) return file.also { it.setLastModified(System.currentTimeMillis()) }
        val partial = File(folder, "$key.part")
        try {
            val input = context.contentResolver.openInputStream(source.uri) ?: return null
            input.use { from -> partial.outputStream().use { from.copyTo(it, COPY_BUFFER) } }
            if (partial.length() == 0L || !partial.renameTo(file)) return null
            return file
        } finally {
            partial.delete()
        }
    }

    private fun extension(source: Source): String =
        source.name.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) }
            ?: context.contentResolver.getType(source.uri)?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType)
            ?: "audio"

    private fun read(file: File, source: Source): Song? {
        val tags = MediaMetadataRetriever()
        try {
            tags.setDataSource(file.path)
            if (tags.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == null) return null
            fun tag(key: Int) = tags.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            return Song(
                id = "shared:${file.name}".hashCode().toLong(),
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: titleOf(source.name),
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty(),
                artistId = 0L,
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),
                albumId = 0L,
                dateAdded = System.currentTimeMillis(),
                duration = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                path = file.path,
                thumbnailUrl = tags.embeddedPicture?.let { cover(file, it) },
            )
        } catch (e: RuntimeException) {
            // No era audio, aunque lo dijera quien lo mandó.
            Log.w(TAG, "El archivo compartido no se puede leer: ${e.message}")
            file.delete()
            return null
        } finally {
            tags.release()
        }
    }

    private fun cover(file: File, picture: ByteArray): String {
        val cover = File(folder, "${file.nameWithoutExtension}.cover")
        if (!cover.exists()) cover.writeBytes(picture)
        return Uri.fromFile(cover).toString()
    }

    /** Se quedan las últimas copias. */
    private fun prune(keep: Set<String>) {
        val copies = folder.listFiles { file -> file.extension != "cover" }.orEmpty().sortedByDescending { it.lastModified() }
        var total = 0L
        copies.forEachIndexed { index, file ->
            total += file.length()
            if (file.path in keep || (index < MAX_COPIES && total <= MAX_BYTES)) return@forEachIndexed
            file.delete()
            File(folder, "${file.nameWithoutExtension}.cover").delete()
        }
    }

    private fun digest(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    internal companion object {
        private const val TAG = "SharedAudio"
        private const val LIBRARY_WAIT_MS = 1_500L
        private const val COPY_BUFFER = 256 * 1024
        private const val MAX_FILES = 100
        private const val MAX_COPIES = 60
        private const val MAX_BYTES = 600L * 1024 * 1024

        /** "01_mi-cancion.mp3" se lee mejor como "01 mi-cancion". */
        fun titleOf(fileName: String): String =
            fileName.substringBeforeLast('.').replace('_', ' ').replace(Regex("""\s+"""), " ").trim().ifEmpty { fileName }
    }
}
