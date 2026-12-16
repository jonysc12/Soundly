package com.soundly.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class AlbumRow(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
)

data class ArtistRow(
    val id: Long,
    val name: String,
    val songCount: Int,
    val albumCount: Int,
    val primaryAlbumId: Long,
)

@Dao
interface SongCacheDao {

    @Query("SELECT * FROM songs ORDER BY titleNormalized ASC, id ASC")
    fun observeSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs ORDER BY titleNormalized ASC, id ASC")
    fun observeSongsPaged(): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs ORDER BY titleNormalized DESC, id DESC")
    fun observeSongsPagedTitleDesc(): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs ORDER BY dateAdded ASC, titleNormalized ASC")
    fun observeSongsPagedDateAddedAsc(): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs ORDER BY dateAdded DESC, titleNormalized ASC")
    fun observeSongsPagedDateAddedDesc(): PagingSource<Int, SongEntity>

    @Query("SELECT * FROM songs WHERE titleNormalized LIKE :query OR LOWER(artist) LIKE :query OR LOWER(album) LIKE :query ORDER BY titleNormalized ASC, id ASC")
    fun searchSongsPaged(query: String): PagingSource<Int, SongEntity>

    @Query(
        """
        SELECT
            albumId AS id,
            MIN(album) AS name,
            MIN(artist) AS artist,
            COUNT(*) AS songCount
        FROM songs
        GROUP BY albumId
        ORDER BY MIN(album) COLLATE NOCASE ASC, albumId ASC
        """
    )
    fun observeAlbumsPaged(): PagingSource<Int, AlbumRow>

    @Query(
        """
        SELECT
            albumId AS id,
            MIN(album) AS name,
            MIN(artist) AS artist,
            COUNT(*) AS songCount
        FROM songs
        WHERE LOWER(album) LIKE :query OR LOWER(artist) LIKE :query
        GROUP BY albumId
        ORDER BY MIN(album) COLLATE NOCASE ASC, albumId ASC
        """
    )
    fun searchAlbumsPaged(query: String): PagingSource<Int, AlbumRow>

    @Query(
        """
        SELECT
            MIN(artistId) AS id,
            MIN(artist) AS name,
            COUNT(*) AS songCount,
            COUNT(DISTINCT albumId) AS albumCount,
            MIN(albumId) AS primaryAlbumId
        FROM songs
        GROUP BY LOWER(TRIM(artist))
        ORDER BY MIN(artist) COLLATE NOCASE ASC, MIN(artistId) ASC
        """
    )
    fun observeArtistsPaged(): PagingSource<Int, ArtistRow>

    @Query(
        """
        SELECT
            MIN(artistId) AS id,
            MIN(artist) AS name,
            COUNT(*) AS songCount,
            COUNT(DISTINCT albumId) AS albumCount,
            MIN(albumId) AS primaryAlbumId
        FROM songs
        WHERE LOWER(artist) LIKE :query
        GROUP BY LOWER(TRIM(artist))
        ORDER BY MIN(artist) COLLATE NOCASE ASC, MIN(artistId) ASC
        """
    )
    fun searchArtistsPaged(query: String): PagingSource<Int, ArtistRow>

    @Query("SELECT * FROM songs ORDER BY titleNormalized ASC, id ASC")
    suspend fun getSongs(): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(songs: List<SongEntity>)

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteSongsByIds(ids: List<Long>)

    @Query("DELETE FROM songs")
    suspend fun clearAllSongs()

    @Query("SELECT * FROM songs ORDER BY dateAdded DESC LIMIT :limit")
    fun getRecentlyAdded(limit: Int): Flow<List<SongEntity>>
}
