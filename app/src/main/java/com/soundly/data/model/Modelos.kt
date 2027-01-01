package com.soundly.data.model

import android.content.ContentUris
import android.net.Uri
import androidx.compose.runtime.Immutable

internal val ALBUM_ART_BASE_URI: Uri by lazy { Uri.parse("content://media/external/audio/albumart") }

private val ARTIST_BRACKETS_REGEX = Regex("[()\\[\\]]")
private val ARTIST_SEPARATORS_REGEX = Regex(
    "(?:\\s*[,/;&]\\s*)|" +                        // , / ; &
    "(?:\\s+x\\s+)|" +                             // x (como en A x B)
    "(?:\\s+(?:feat|ft|featuring|with)\\.?\\s+)",  // feat. ft. featuring with
    RegexOption.IGNORE_CASE
)
/** Nombre que recibe una canción sin artista en sus etiquetas. */
internal const val UNKNOWN_ARTIST_NAME = "Unknown Artist"
private val UNKNOWN_ARTIST_LIST = listOf(UNKNOWN_ARTIST_NAME)

/**
 * 🎵 Representa una canción individual
 */
@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val dateAdded: Long,
    val duration: Long,
    val path: String,
    val thumbnailUrl: String? = null
) {
    /**
     * Devuelve una lista de nombres de artistas individuales si la canción es una colaboración.
     */
    val artistNames: List<String> get() = splitArtistNames(artist)

    /**
     * Devuelve el URI de la carátula del álbum al que pertenece la canción.
     */
    val artworkUri: Uri get() = if (albumId != 0L || thumbnailUrl.isNullOrBlank()) {
        ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId)
    } else {
        Uri.parse(thumbnailUrl)
    }
}

/**
 * Divide un string de artistas en una lista de nombres individuales.
 * Detecta separadores comunes como ",", "&", "feat.", "ft.", etc.
 */
fun splitArtistNames(artist: String): List<String> {
    if (artist.isBlank() || artist == "<unknown>" || artist == "Unknown") {
        return UNKNOWN_ARTIST_LIST
    }

    // 1. Limpiar paréntesis comunes que envuelven colaboraciones como "(feat. Artista)"
    val cleanedArtist = ARTIST_BRACKETS_REGEX.replace(artist, " ")

    // 2. Dividir y limpiar usando el Regex precompilado
    val parts = cleanedArtist.split(ARTIST_SEPARATORS_REGEX)
    if (parts.size == 1) {
        val single = parts[0].trim()
        return if (single.isEmpty()) emptyList() else listOf(single)
    }
    val seen = LinkedHashSet<String>(parts.size)
    for (part in parts) {
        val trimmed = part.trim()
        if (trimmed.isNotEmpty()) {
            seen.add(trimmed)
        }
    }
    return seen.toList()
}

/**
 * Genera un ID estable para un artista basado en su nombre.
 */
fun generateArtistId(name: String): Long {
    val id = name.lowercase(java.util.Locale.ROOT).trim().hashCode().toLong()
    if (name.isNotBlank()) artistNamesById.putIfAbsent(id, name.trim())
    return id
}

private val artistNamesById = java.util.concurrent.ConcurrentHashMap<Long, String>()

/** El nombre del que salió un ID de [generateArtistId]: un artista online no está en la biblioteca para buscarlo. */
fun artistNameOf(id: Long): String? = artistNamesById[id]

/**
 * 💿 Representa un álbum musical
 */
@Immutable
data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
    val artworkUri: android.net.Uri? = null
)

/**
 * 🎤 Representa un artista
 */
@Immutable
data class Artist(
    val id: Long,
    val name: String,
    val songCount: Int,
    val albumCount: Int,
    val artworkUri: android.net.Uri? = null
)

@Immutable
data class MusicScanFilters(
    val ignoreTempFolders: Boolean,
    val ignoreShortAudios: Boolean
)

@Immutable
data class MusicScanReport(
    val scannedSongs: Int,
    val importedSongs: Int,
    val blockedSongs: Int,
    val blockedByTempFolders: Int,
    val blockedByShortDuration: Int,
    val activeFilters: MusicScanFilters
)
