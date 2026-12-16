package com.soundly.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SongEntity::class,
        FavoriteSongEntity::class,
        FavoriteAlbumEntity::class,
        FavoriteArtistEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        PlayHistoryEntity::class,
        PlayEventEntity::class,
        CloudTrackEntity::class,
        TasteSignalEntity::class
    ],
    version = 11,
    exportSchema = true
)
abstract class SoundlyDatabase : RoomDatabase() {
    abstract fun songCacheDao(): SongCacheDao
    abstract fun libraryMetadataDao(): LibraryMetadataDao

    companion object {
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_albumId ON songs(albumId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_artistId ON songs(artistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_dateAdded ON songs(dateAdded)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_titleNormalized ON songs(titleNormalized)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_playlistId ON playlist_songs(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_songId ON playlist_songs(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_addedAt ON playlist_songs(addedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_lastPlayedAt ON play_history(lastPlayedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_playCount ON play_history(playCount)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_songId ON play_events(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_timestamp ON play_events(timestamp)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cloud_tracks (
                        songId INTEGER NOT NULL PRIMARY KEY,
                        videoId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        album TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        thumbnailUrl TEXT NOT NULL,
                        videoUrl TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cloud_tracks_updatedAt ON cloud_tracks(updatedAt)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS taste_signals (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        songId INTEGER NOT NULL,
                        artist TEXT NOT NULL,
                        signalType TEXT NOT NULL,
                        weight REAL NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_songId ON taste_signals(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_timestamp ON taste_signals(timestamp)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS favorite_songs_new (
                        profileId TEXT NOT NULL,
                        songId INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(profileId, songId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO favorite_songs_new(profileId, songId, createdAt) SELECT 'offline', songId, createdAt FROM favorite_songs"
                )
                db.execSQL("DROP TABLE favorite_songs")
                db.execSQL("ALTER TABLE favorite_songs_new RENAME TO favorite_songs")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_favorite_songs_profileId ON favorite_songs(profileId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS favorite_albums_new (
                        profileId TEXT NOT NULL,
                        albumId INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(profileId, albumId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO favorite_albums_new(profileId, albumId, createdAt) SELECT 'offline', albumId, createdAt FROM favorite_albums"
                )
                db.execSQL("DROP TABLE favorite_albums")
                db.execSQL("ALTER TABLE favorite_albums_new RENAME TO favorite_albums")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_favorite_albums_profileId ON favorite_albums(profileId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS favorite_artists_new (
                        profileId TEXT NOT NULL,
                        artistId INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(profileId, artistId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO favorite_artists_new(profileId, artistId, createdAt) SELECT 'offline', artistId, createdAt FROM favorite_artists"
                )
                db.execSQL("DROP TABLE favorite_artists")
                db.execSQL("ALTER TABLE favorite_artists_new RENAME TO favorite_artists")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_favorite_artists_profileId ON favorite_artists(profileId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlists_new (
                        profileId TEXT NOT NULL,
                        id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        type TEXT NOT NULL,
                        artworkUri TEXT,
                        showOnHome INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(profileId, id)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO playlists_new(profileId, id, name, type, artworkUri, showOnHome, createdAt, updatedAt) SELECT 'offline', id, name, type, artworkUri, showOnHome, createdAt, updatedAt FROM playlists"
                )
                db.execSQL("DROP TABLE playlists")
                db.execSQL("ALTER TABLE playlists_new RENAME TO playlists")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlists_profileId ON playlists(profileId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_songs_new (
                        profileId TEXT NOT NULL,
                        playlistId TEXT NOT NULL,
                        songId INTEGER NOT NULL,
                        addedAt INTEGER NOT NULL,
                        PRIMARY KEY(profileId, playlistId, songId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO playlist_songs_new(profileId, playlistId, songId, addedAt) SELECT 'offline', playlistId, songId, addedAt FROM playlist_songs"
                )
                db.execSQL("DROP TABLE playlist_songs")
                db.execSQL("ALTER TABLE playlist_songs_new RENAME TO playlist_songs")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_profileId ON playlist_songs(profileId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_playlistId ON playlist_songs(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_songId ON playlist_songs(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_addedAt ON playlist_songs(addedAt)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS play_history_new (
                        profileId TEXT NOT NULL,
                        songId INTEGER NOT NULL,
                        lastPlayedAt INTEGER NOT NULL,
                        playCount INTEGER NOT NULL,
                        PRIMARY KEY(profileId, songId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO play_history_new(profileId, songId, lastPlayedAt, playCount) SELECT 'offline', songId, lastPlayedAt, playCount FROM play_history"
                )
                db.execSQL("DROP TABLE play_history")
                db.execSQL("ALTER TABLE play_history_new RENAME TO play_history")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_profileId ON play_history(profileId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_lastPlayedAt ON play_history(lastPlayedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_playCount ON play_history(playCount)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS play_events_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        profileId TEXT NOT NULL,
                        songId INTEGER NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO play_events_new(id, profileId, songId, timestamp) SELECT id, 'offline', songId, timestamp FROM play_events"
                )
                db.execSQL("DROP TABLE play_events")
                db.execSQL("ALTER TABLE play_events_new RENAME TO play_events")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_profileId ON play_events(profileId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_songId ON play_events(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_timestamp ON play_events(timestamp)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS taste_signals_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        profileId TEXT NOT NULL,
                        songId INTEGER NOT NULL,
                        artist TEXT NOT NULL,
                        signalType TEXT NOT NULL,
                        weight REAL NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT INTO taste_signals_new(id, profileId, songId, artist, signalType, weight, timestamp) SELECT id, 'offline', songId, artist, signalType, weight, timestamp FROM taste_signals"
                )
                db.execSQL("DROP TABLE taste_signals")
                db.execSQL("ALTER TABLE taste_signals_new RENAME TO taste_signals")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_profileId ON taste_signals(profileId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_songId ON taste_signals(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_timestamp ON taste_signals(timestamp)")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reemplazar índices simples redundantes sobre profileId / orden por índices compuestos
                db.execSQL("DROP INDEX IF EXISTS index_favorite_songs_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_favorite_albums_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_favorite_artists_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_playlists_profileId")

                db.execSQL("DROP INDEX IF EXISTS index_playlist_songs_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_playlist_songs_addedAt")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_songs_profileId_addedAt ON playlist_songs(profileId, addedAt)")

                db.execSQL("DROP INDEX IF EXISTS index_play_history_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_play_history_lastPlayedAt")
                db.execSQL("DROP INDEX IF EXISTS index_play_history_playCount")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_profileId_lastPlayedAt ON play_history(profileId, lastPlayedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_profileId_playCount ON play_history(profileId, playCount)")

                db.execSQL("DROP INDEX IF EXISTS index_play_events_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_play_events_timestamp")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_play_events_profileId_timestamp ON play_events(profileId, timestamp)")

                db.execSQL("DROP INDEX IF EXISTS index_taste_signals_profileId")
                db.execSQL("DROP INDEX IF EXISTS index_taste_signals_timestamp")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_taste_signals_profileId_timestamp ON taste_signals(profileId, timestamp)")

                db.execSQL("DROP INDEX IF EXISTS index_songs_dateAdded")
                db.execSQL("DROP INDEX IF EXISTS index_songs_titleNormalized")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_titleNormalized_id ON songs(titleNormalized, id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_dateAdded_titleNormalized ON songs(dateAdded, titleNormalized)")
            }
        }
    }
}
