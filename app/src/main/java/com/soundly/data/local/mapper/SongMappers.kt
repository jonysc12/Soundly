package com.soundly.data.local.mapper

import com.soundly.data.datasource.MediaStoreDataSource
import com.soundly.data.local.AlbumRow
import com.soundly.data.local.ArtistRow
import com.soundly.data.local.JoinedSongRow
import com.soundly.data.local.SongEntity
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId

fun Song.toEntity(): SongEntity {
    return SongEntity(
        id = id,
        title = title,
        titleNormalized = title.lowercase(),
        artist = artist,
        artistId = artistId,
        album = album,
        albumId = albumId,
        dateAdded = dateAdded,
        duration = duration,
        path = path
    )
}

fun AlbumRow.toDomain(mediaStore: MediaStoreDataSource): Album {
    return Album(
        id = id,
        name = name,
        artist = artist,
        songCount = songCount,
        artworkUri = if (id != 0L) mediaStore.getAlbumArtUri(id) else null
    )
}

fun ArtistRow.toDomain(mediaStore: MediaStoreDataSource): Artist {
    return Artist(
        id = generateArtistId(name),
        name = name,
        songCount = songCount,
        albumCount = albumCount,
        artworkUri = if (primaryAlbumId != 0L) mediaStore.getAlbumArtUri(primaryAlbumId) else null
    )
}

fun JoinedSongRow.toDomain(): Song {
    return if (isLocal) {
        Song(
            id = id,
            title = title,
            artist = artist,
            artistId = artistId,
            album = album,
            albumId = albumId,
            dateAdded = dateAdded,
            duration = duration,
            path = path
        )
    } else {
        val resolvedPath = path.ifBlank {
            if (!videoId.isNullOrBlank()) "https://www.youtube.com/watch?v=$videoId" else ""
        }
        Song(
            id = id,
            title = title,
            artist = artist,
            artistId = generateArtistId(artist),
            album = album.ifBlank { "Soundly Cloud" },
            albumId = 0L,
            dateAdded = dateAdded,
            duration = duration,
            path = resolvedPath,
            thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() }
        )
    }
}

fun SongEntity.toDomain(): Song {
    return Song(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        album = album,
        albumId = albumId,
        dateAdded = dateAdded,
        duration = duration,
        path = path
    )
}
