package com.soundly.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class JoinedSongRow(
    val id: Long,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val dateAdded: Long,
    val duration: Long,
    val path: String,
    val thumbnailUrl: String?,
    val videoId: String?,
    val isLocal: Boolean,
)

@Dao
interface LibraryMetadataDao {

    @Query("SELECT songId FROM favorite_songs WHERE profileId = :profileId")
    fun observeFavoriteSongIds(profileId: String): Flow<List<Long>>

    @Query("SELECT COUNT(*) > 0 FROM favorite_songs WHERE profileId = :profileId AND songId = :songId")
    suspend fun isSongFavorite(profileId: String, songId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteSong(entity: FavoriteSongEntity)

    @Query("DELETE FROM favorite_songs WHERE profileId = :profileId AND songId = :songId")
    suspend fun deleteFavoriteSong(profileId: String, songId: Long)

    @Query("SELECT albumId FROM favorite_albums WHERE profileId = :profileId")
    fun observeFavoriteAlbumIds(profileId: String): Flow<List<Long>>

    @Query("SELECT COUNT(*) > 0 FROM favorite_albums WHERE profileId = :profileId AND albumId = :albumId")
    suspend fun isAlbumFavorite(profileId: String, albumId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteAlbum(entity: FavoriteAlbumEntity)

    @Query("DELETE FROM favorite_albums WHERE profileId = :profileId AND albumId = :albumId")
    suspend fun deleteFavoriteAlbum(profileId: String, albumId: Long)

    @Query("SELECT artistId FROM favorite_artists WHERE profileId = :profileId")
    fun observeFavoriteArtistIds(profileId: String): Flow<List<Long>>

    @Query("SELECT COUNT(*) > 0 FROM favorite_artists WHERE profileId = :profileId AND artistId = :artistId")
    suspend fun isArtistFavorite(profileId: String, artistId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoriteArtist(entity: FavoriteArtistEntity)

    @Query("DELETE FROM favorite_artists WHERE profileId = :profileId AND artistId = :artistId")
    suspend fun deleteFavoriteArtist(profileId: String, artistId: Long)

    @Query("SELECT * FROM playlists WHERE profileId = :profileId ORDER BY updatedAt DESC, createdAt DESC")
    fun observePlaylists(profileId: String): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlist_songs WHERE profileId = :profileId ORDER BY addedAt DESC")
    fun observePlaylistSongs(profileId: String): Flow<List<PlaylistSongEntity>>

    @Query("SELECT COUNT(*) > 0 FROM playlist_songs WHERE profileId = :profileId AND playlistId = :playlistId AND songId = :songId")
    suspend fun playlistContainsSong(profileId: String, playlistId: String, songId: Long): Boolean

    @Query("SELECT * FROM playlists WHERE profileId = :profileId AND id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(profileId: String, playlistId: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(entity: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistSongs(entities: List<PlaylistSongEntity>)

    @Query("DELETE FROM playlist_songs WHERE profileId = :profileId AND playlistId = :playlistId")
    suspend fun deletePlaylistSongs(profileId: String, playlistId: String)

    @Query("DELETE FROM playlist_songs WHERE profileId = :profileId AND playlistId = :playlistId AND songId = :songId")
    suspend fun deletePlaylistSong(profileId: String, playlistId: String, songId: Long)

    @Query("DELETE FROM playlist_songs WHERE profileId = :profileId AND songId = :songId")
    suspend fun deletePlaylistEntriesBySongId(profileId: String, songId: Long)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE profileId = :profileId AND id = :playlistId")
    suspend fun touchPlaylist(profileId: String, playlistId: String, updatedAt: Long)

    @Query("DELETE FROM playlists WHERE profileId = :profileId AND id = :playlistId")
    suspend fun deletePlaylist(profileId: String, playlistId: String)

    @Query("UPDATE playlists SET name = :name, artworkUri = :artworkUri, updatedAt = :updatedAt WHERE profileId = :profileId AND id = :playlistId")
    suspend fun updatePlaylist(profileId: String, playlistId: String, name: String, artworkUri: String?, updatedAt: Long)

    @Query("UPDATE playlists SET showOnHome = :showOnHome WHERE profileId = :profileId AND id = :playlistId")
    suspend fun updatePlaylistShowOnHome(profileId: String, playlistId: String, showOnHome: Boolean)

    // --- PLAY HISTORY ---
    @Query("SELECT * FROM play_history WHERE profileId = :profileId ORDER BY lastPlayedAt DESC")
    fun observePlayHistory(profileId: String): Flow<List<PlayHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlayHistory(entity: PlayHistoryEntity)

    @Query("SELECT * FROM play_history WHERE profileId = :profileId AND songId = :songId LIMIT 1")
    suspend fun getPlayHistory(profileId: String, songId: Long): PlayHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlayEvent(entity: PlayEventEntity)

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN play_events e ON s.id = e.songId
        WHERE e.profileId = :profileId AND e.timestamp >= :startTime
        GROUP BY s.id
        ORDER BY COUNT(e.id) DESC
        LIMIT :limit
    """)
    fun observeTopSongsInRangeJoined(profileId: String, startTime: Long, limit: Int): Flow<List<SongEntity>>

    @Query("SELECT songId FROM play_history WHERE profileId = :profileId ORDER BY playCount DESC LIMIT :limit")
    fun observeTopSongs(profileId: String, limit: Int): Flow<List<Long>>

    @Query("SELECT songId FROM play_history WHERE profileId = :profileId ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentSongs(profileId: String, limit: Int): Flow<List<Long>>

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN play_history h ON s.id = h.songId
        WHERE h.profileId = :profileId
        ORDER BY h.lastPlayedAt DESC LIMIT :limit
    """)
    fun observeRecentSongsJoined(profileId: String, limit: Int): Flow<List<SongEntity>>

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN play_history h ON s.id = h.songId
        WHERE h.profileId = :profileId
        ORDER BY h.playCount DESC LIMIT :limit
    """)
    fun observeTopSongsJoined(profileId: String, limit: Int): Flow<List<SongEntity>>

    @Query("""
        SELECT
            e.songId AS id,
            COALESCE(s.title, c.title, '') AS title,
            COALESCE(s.artist, c.artist, '') AS artist,
            COALESCE(s.artistId, 0) AS artistId,
            COALESCE(s.album, c.album, '') AS album,
            COALESCE(s.albumId, 0) AS albumId,
            COALESCE(s.dateAdded, c.updatedAt, 0) AS dateAdded,
            COALESCE(s.duration, c.durationMs, 0) AS duration,
            COALESCE(s.path, c.videoUrl, '') AS path,
            CASE WHEN s.id IS NULL THEN c.thumbnailUrl ELSE NULL END AS thumbnailUrl,
            CASE WHEN s.id IS NULL THEN c.videoId ELSE NULL END AS videoId,
            (s.id IS NOT NULL) AS isLocal
        FROM play_events e
        LEFT JOIN songs s ON s.id = e.songId
        LEFT JOIN cloud_tracks c ON c.songId = e.songId
        WHERE e.profileId = :profileId
          AND e.timestamp >= :startTime
          AND (s.id IS NOT NULL OR c.songId IS NOT NULL)
        GROUP BY e.songId
        ORDER BY COUNT(e.id) DESC
        LIMIT :limit
    """)
    fun observeTopSongsInRangeWithCloud(profileId: String, startTime: Long, limit: Int): Flow<List<JoinedSongRow>>

    @Query("""
        SELECT
            h.songId AS id,
            COALESCE(s.title, c.title, '') AS title,
            COALESCE(s.artist, c.artist, '') AS artist,
            COALESCE(s.artistId, 0) AS artistId,
            COALESCE(s.album, c.album, '') AS album,
            COALESCE(s.albumId, 0) AS albumId,
            COALESCE(s.dateAdded, c.updatedAt, 0) AS dateAdded,
            COALESCE(s.duration, c.durationMs, 0) AS duration,
            COALESCE(s.path, c.videoUrl, '') AS path,
            CASE WHEN s.id IS NULL THEN c.thumbnailUrl ELSE NULL END AS thumbnailUrl,
            CASE WHEN s.id IS NULL THEN c.videoId ELSE NULL END AS videoId,
            (s.id IS NOT NULL) AS isLocal
        FROM play_history h
        LEFT JOIN songs s ON s.id = h.songId
        LEFT JOIN cloud_tracks c ON c.songId = h.songId
        WHERE h.profileId = :profileId
          AND (s.id IS NOT NULL OR c.songId IS NOT NULL)
        ORDER BY h.lastPlayedAt DESC
        LIMIT :limit
    """)
    fun observeRecentSongsWithCloud(profileId: String, limit: Int): Flow<List<JoinedSongRow>>

    @Query("""
        SELECT
            h.songId AS id,
            COALESCE(s.title, c.title, '') AS title,
            COALESCE(s.artist, c.artist, '') AS artist,
            COALESCE(s.artistId, 0) AS artistId,
            COALESCE(s.album, c.album, '') AS album,
            COALESCE(s.albumId, 0) AS albumId,
            COALESCE(s.dateAdded, c.updatedAt, 0) AS dateAdded,
            COALESCE(s.duration, c.durationMs, 0) AS duration,
            COALESCE(s.path, c.videoUrl, '') AS path,
            CASE WHEN s.id IS NULL THEN c.thumbnailUrl ELSE NULL END AS thumbnailUrl,
            CASE WHEN s.id IS NULL THEN c.videoId ELSE NULL END AS videoId,
            (s.id IS NOT NULL) AS isLocal
        FROM play_history h
        LEFT JOIN songs s ON s.id = h.songId
        LEFT JOIN cloud_tracks c ON c.songId = h.songId
        WHERE h.profileId = :profileId
          AND (s.id IS NOT NULL OR c.songId IS NOT NULL)
        ORDER BY h.playCount DESC
        LIMIT :limit
    """)
    fun observeTopSongsWithCloud(profileId: String, limit: Int): Flow<List<JoinedSongRow>>

    @Query("SELECT * FROM play_events WHERE profileId = :profileId AND timestamp >= :startTime ORDER BY timestamp DESC")
    fun observePlayEventsSince(profileId: String, startTime: Long): Flow<List<PlayEventEntity>>

    // --- CLOUD TRACKS CACHE (Diccionario compartido de metadatos por songId) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCloudTrack(entity: CloudTrackEntity)

    @Query("SELECT * FROM cloud_tracks ORDER BY updatedAt DESC")
    fun observeAllCloudTracks(): Flow<List<CloudTrackEntity>>

    @Query("SELECT * FROM cloud_tracks WHERE songId = :songId LIMIT 1")
    suspend fun getCloudTrackById(songId: Long): CloudTrackEntity?

    // --- TASTE SIGNALS (Adaptación aislada por perfil) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasteSignal(entity: TasteSignalEntity)

    @Query("SELECT * FROM taste_signals WHERE profileId = :profileId ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentTasteSignals(profileId: String, limit: Int = 250): Flow<List<TasteSignalEntity>>

    @Query("DELETE FROM play_history WHERE profileId = :profileId")
    suspend fun clearPlayHistory(profileId: String)

    @Query("DELETE FROM play_events WHERE profileId = :profileId")
    suspend fun clearPlayEvents(profileId: String)

    @Query("DELETE FROM taste_signals WHERE profileId = :profileId")
    suspend fun clearTasteSignals(profileId: String)

    @Query("DELETE FROM favorite_songs WHERE profileId = :profileId")
    suspend fun clearFavoriteSongs(profileId: String)

    @Query("DELETE FROM favorite_albums WHERE profileId = :profileId")
    suspend fun clearFavoriteAlbums(profileId: String)

    @Query("DELETE FROM favorite_artists WHERE profileId = :profileId")
    suspend fun clearFavoriteArtists(profileId: String)

    @Query("DELETE FROM playlist_songs WHERE profileId = :profileId")
    suspend fun clearPlaylistSongsForProfile(profileId: String)

    @Query("DELETE FROM playlists WHERE profileId = :profileId")
    suspend fun clearPlaylistsForProfile(profileId: String)
}
