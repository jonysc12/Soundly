package com.soundly.feature.biblioteca

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.UNKNOWN_ARTIST_NAME
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.MusicRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** Cómo se pintan las colecciones al abrir una sección completa. */
enum class LibraryLayout { GRID, LIST }

/** Elemento de la Biblioteca con todo lo que su tarjeta necesita ya resuelto. */
@Immutable
sealed interface LibraryEntry {
    val key: String
    val isPinned: Boolean

    @Immutable
    data class PlaylistItem(val playlist: Playlist, override val isPinned: Boolean) : LibraryEntry {
        override val key: String = "playlist_${playlist.id}"
    }

    @Immutable
    data class AlbumItem(val album: Album, val artwork: Uri, override val isPinned: Boolean) : LibraryEntry {
        override val key: String = "album_${album.id}"
    }

    @Immutable
    data class ArtistItem(val artist: Artist, val artwork: Uri?, override val isPinned: Boolean) : LibraryEntry {
        override val key: String = "artist_${artist.id}"
    }

    @Immutable
    data class FolderItem(val folder: FolderSummary, override val isPinned: Boolean) : LibraryEntry {
        override val key: String = "folder_${folder.path}"
    }
}

/** Identificadores fijados por el usuario, agrupados para no observar cuatro flujos en la interfaz. */
@Immutable
data class LibraryPins(
    val playlists: Set<String> = emptySet(),
    val albums: Set<String> = emptySet(),
    val artists: Set<String> = emptySet(),
    val folders: Set<String> = emptySet(),
)

@Immutable
data class OfflineLibraryUi(
    /** «Me gusta»: tiene su acceso rápido y no se repite en la cuadrícula del resumen. */
    val liked: Playlist? = null,
    val pinned: ImmutableList<LibraryEntry> = persistentListOf(),
    val playlists: ImmutableList<LibraryEntry> = persistentListOf(),
    val remotePlaylists: ImmutableList<LibraryEntry> = persistentListOf(),
    val albums: ImmutableList<LibraryEntry> = persistentListOf(),
    val artists: ImmutableList<LibraryEntry> = persistentListOf(),
    val favoriteFolders: ImmutableList<LibraryEntry> = persistentListOf(),
    val folders: ImmutableList<LibraryEntry> = persistentListOf(),
    val hasYouTube: Boolean = false,
    val hasSoundlyCloud: Boolean = false,
) {
    /** Lo que enseña el resumen: sin «Me gusta» ni lo que ya sale en «Fijado». */
    val overviewPlaylists: ImmutableList<LibraryEntry> =
        playlists.filterNot { it.isPinned || (it as? LibraryEntry.PlaylistItem)?.playlist?.id == liked?.id }.toImmutableList()

    /** El resumen solo tendría los accesos rápidos. */
    val isOverviewEmpty: Boolean
        get() = overviewPlaylists.isEmpty() && pinned.isEmpty() && remotePlaylists.isEmpty() &&
            albums.isEmpty() && artists.isEmpty() && favoriteFolders.isEmpty()
}

@Immutable
data class OnlineLibraryUi(
    val liked: Playlist? = null,
    val downloads: Playlist? = null,
    val pinned: ImmutableList<LibraryEntry> = persistentListOf(),
    val playlists: ImmutableList<LibraryEntry> = persistentListOf(),
    val downloaded: ImmutableList<DownloadedContent> = persistentListOf(),
    val folders: ImmutableList<LibraryEntry> = persistentListOf(),
    val subscriptions: ImmutableList<ArtistSubscription> = persistentListOf(),
) {
    val overviewPlaylists: ImmutableList<LibraryEntry> = playlists.filterNot { entry ->
        val id = (entry as? LibraryEntry.PlaylistItem)?.playlist?.id
        entry.isPinned || id == liked?.id || id == downloads?.id
    }.toImmutableList()
}

/** Lo que enseña la tarjeta de «Me gusta»: las últimas canciones marcadas y sus artistas. */
@Immutable
data class LikedPreview(
    val songs: ImmutableList<Song> = persistentListOf(),
    val artists: String = "",
)

/** [recent] llega ya de la más reciente a la más antigua. */
internal fun buildLikedPreview(recent: List<Song>): LikedPreview = LikedPreview(
    songs = likedTiles(recent).toImmutableList(),
    artists = firstArtists(recent).joinToString(", "),
)

/** Las canciones de la tarjeta: de discos distintos mientras se pueda y, si no llegan, las siguientes. */
private fun likedTiles(recent: List<Song>): List<Song> {
    val distinct = songsWithDistinctCover(recent, LIKED_TILES)
    val rest = recent.asSequence().filter { it !in distinct }.take(LIKED_TILES - distinct.size)
    return distinct + rest
}

/** «Me gusta» de la cuenta de YouTube Music en su orden, con los identificadores que tenía al descargarla. */
internal class CloudLikes(val accountId: String?, val songs: List<Song>, val syncedIds: Set<String>)

/**
 * Pone al día [likes] con lo marcado y desmarcado después de descargarla: lo nuevo está al final de [likedIds] y sus
 * datos, en [known].
 */
internal fun mergeCloudLikes(likes: CloudLikes, known: List<Song>, likedIds: Set<String>): List<Song> {
    val songIds = likedIds.mapTo(HashSet(likedIds.size)) { it.cloudSongId() }
    val knownById = known.associateBy { it.id }
    val added = likedIds.filter { it !in likes.syncedIds }.mapNotNull { knownById[it.cloudSongId()] }
    return added.asReversed() + likes.songs.filter { it.id in songIds }
}

/** Toda la app identifica así las canciones de YouTube. */
private fun String.cloudSongId(): Long = hashCode().toLong()

/** Las del dispositivo guardan la fecha en segundos y las de la nube en milisegundos. */
internal fun List<Song>.newestFirst(): List<Song> =
    sortedByDescending { if (it.dateAdded > MAX_EPOCH_SECONDS) it.dateAdded / 1_000 else it.dateAdded }

/** Una canción por carátula: varias del mismo disco parecerían la misma. */
internal fun songsWithDistinctCover(songs: List<Song>, limit: Int = LIKED_PREVIEW_SIZE): List<Song> = songs.asSequence()
    .filter { it.albumId != 0L || !it.thumbnailUrl.isNullOrBlank() }
    .distinctBy { if (it.albumId != 0L) it.albumId else it.thumbnailUrl }
    .take(limit)
    .toList()

internal fun firstArtists(songs: List<Song>): List<String> = songs.asSequence()
    .flatMap { it.artistNames }
    .filter { it.isNotBlank() && it != UNKNOWN_ARTIST_NAME }
    .distinct()
    .take(LIKED_PREVIEW_SIZE)
    .toList()

/** Canciones que caben en la tarjeta de «Me gusta». */
internal const val LIKED_TILES = 4
private const val LIKED_PREVIEW_SIZE = 3
private const val MAX_EPOCH_SECONDS = 100_000_000_000L

internal val Playlist.isLikedCollection: Boolean
    get() = id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || isLikesPlaylist

private fun List<Playlist>.toEntries(pinnedIds: Set<String>): ImmutableList<LibraryEntry> =
    map { LibraryEntry.PlaylistItem(it, it.id in pinnedIds) }.toImmutableList()

private fun List<FolderSummary>.toFolderEntries(pinnedPaths: Set<String>): ImmutableList<LibraryEntry> =
    map { LibraryEntry.FolderItem(it, it.path in pinnedPaths) }.toImmutableList()

/**
 * Prepara la Biblioteca local completa. Las listas llegan ya ordenadas (fijados primero), así que
 * aquí solo se reparten; se ejecuta fuera del hilo principal.
 */
internal fun buildOfflineLibrary(
    playlists: PartitionedBibliotecaPlaylists,
    albums: List<Album>,
    artists: List<Artist>,
    folders: List<FolderSummary>,
    favoriteFolderPaths: Set<String>,
    pins: LibraryPins,
    albumArtwork: (Long) -> Uri,
    artistArtwork: (Long) -> Uri?,
): OfflineLibraryUi {
    val playlistEntries = playlists.localPlaylists.toEntries(pins.playlists)
    val albumEntries = albums.map {
        LibraryEntry.AlbumItem(it, albumArtwork(it.id), it.id.toString() in pins.albums)
    }.toImmutableList()
    val artistEntries = artists.map {
        LibraryEntry.ArtistItem(it, artistArtwork(it.id), it.id.toString() in pins.artists)
    }.toImmutableList()
    val folderEntries = folders.toFolderEntries(pins.folders)
    val favoriteFolderEntries = folderEntries.filter {
        (it as LibraryEntry.FolderItem).folder.path in favoriteFolderPaths
    }.toImmutableList()
    val pinned = (playlistEntries + albumEntries + artistEntries + favoriteFolderEntries)
        .filter { it.isPinned }
        .toImmutableList()

    return OfflineLibraryUi(
        liked = playlists.localPlaylists.firstOrNull { it.isLikedCollection },
        pinned = pinned,
        playlists = playlistEntries,
        remotePlaylists = playlists.remotePlaylists.toEntries(pins.playlists),
        albums = albumEntries,
        artists = artistEntries,
        favoriteFolders = favoriteFolderEntries,
        folders = folderEntries,
        hasYouTube = playlists.youtubePlaylists.isNotEmpty(),
        hasSoundlyCloud = playlists.soundlyCloudPlaylists.isNotEmpty(),
    )
}

/** Igual que [buildOfflineLibrary] para el modo online. */
internal fun buildOnlineLibrary(
    playlists: List<Playlist>,
    downloaded: List<DownloadedContent>,
    folders: List<FolderSummary>,
    subscriptions: List<ArtistSubscription>,
    pins: LibraryPins,
): OnlineLibraryUi {
    val entries = playlists.toEntries(pins.playlists)
    val downloads = playlists.firstOrNull { it.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID }
    return OnlineLibraryUi(
        liked = playlists.firstOrNull { it.isLikedCollection },
        downloads = downloads,
        pinned = entries.filter { it.isPinned }.toImmutableList(),
        playlists = entries,
        // Las canciones sueltas ya tienen su acceso rápido.
        downloaded = downloaded.filterNot {
            downloads != null && it.key == CacheDownloadRepository.SINGLE_DOWNLOADS_KEY
        }.toImmutableList(),
        folders = folders.toFolderEntries(pins.folders),
        subscriptions = subscriptions.toImmutableList(),
    )
}
