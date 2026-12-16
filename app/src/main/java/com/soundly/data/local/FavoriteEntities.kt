package com.soundly.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.soundly.data.repository.PROFILE_SCOPE_OFFLINE

@Entity(
    tableName = "favorite_songs",
    primaryKeys = ["profileId", "songId"]
)
data class FavoriteSongEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val songId: Long,
    val createdAt: Long
)

@Entity(
    tableName = "favorite_albums",
    primaryKeys = ["profileId", "albumId"]
)
data class FavoriteAlbumEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val albumId: Long,
    val createdAt: Long
)

@Entity(
    tableName = "favorite_artists",
    primaryKeys = ["profileId", "artistId"]
)
data class FavoriteArtistEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val artistId: Long,
    val createdAt: Long
)

@Entity(
    tableName = "playlists",
    primaryKeys = ["profileId", "id"]
)
data class PlaylistEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val id: String,
    val name: String,
    val type: String,
    val artworkUri: String?,
    val showOnHome: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["profileId", "playlistId", "songId"],
    indices = [
        Index(value = ["profileId", "addedAt"]),
        Index(value = ["playlistId"]),
        Index(value = ["songId"])
    ]
)
data class PlaylistSongEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val playlistId: String,
    val songId: Long,
    val addedAt: Long
)

@Entity(
    tableName = "play_history",
    primaryKeys = ["profileId", "songId"],
    indices = [
        Index(value = ["profileId", "lastPlayedAt"]),
        Index(value = ["profileId", "playCount"])
    ]
)
data class PlayHistoryEntity(
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val songId: Long,
    val lastPlayedAt: Long,
    val playCount: Int = 1
)

@Entity(
    tableName = "play_events",
    indices = [
        Index(value = ["profileId", "timestamp"]),
        Index(value = ["songId"])
    ]
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val songId: Long,
    val timestamp: Long
)

/** Metadatos cacheados localmente para pistas de Soundly Cloud (diccionario compartido por id). */
@Entity(
    tableName = "cloud_tracks",
    indices = [Index(value = ["updatedAt"])]
)
data class CloudTrackEntity(
    @PrimaryKey val songId: Long,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val thumbnailUrl: String,
    val videoUrl: String,
    val updatedAt: Long
)

/** Señales implícitas de gusto local (reproducción completa, salto temprano) aisladas por perfil. */
@Entity(
    tableName = "taste_signals",
    indices = [
        Index(value = ["profileId", "timestamp"]),
        Index(value = ["songId"])
    ]
)
data class TasteSignalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: String = PROFILE_SCOPE_OFFLINE,
    val songId: Long,
    val artist: String,
    val signalType: String,
    val weight: Float,
    val timestamp: Long
)
