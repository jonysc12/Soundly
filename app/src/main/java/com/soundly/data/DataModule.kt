package com.soundly.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.soundly.cloud.CloudRepository
import com.soundly.data.datasource.MediaStoreDataSource
import com.soundly.data.local.LibraryMetadataDao
import com.soundly.data.local.SongCacheDao
import com.soundly.data.local.SoundlyDatabase
import com.soundly.data.repository.CloudSessionSync
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.spotify.LocalCloudPlaylistStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    private const val DATABASE_NAME = "soundly_music_cache.db"

    @Provides
    @Singleton
    fun provideMediaStoreDataSource(@ApplicationContext context: Context): MediaStoreDataSource {
        return MediaStoreDataSource(context)
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SoundlyDatabase {
        return Room.databaseBuilder(
            context,
            SoundlyDatabase::class.java,
            DATABASE_NAME
        )
            .addMigrations(
                SoundlyDatabase.MIGRATION_7_8,
                SoundlyDatabase.MIGRATION_8_9,
                SoundlyDatabase.MIGRATION_9_10,
                SoundlyDatabase.MIGRATION_10_11
            )
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .fallbackToDestructiveMigrationFrom(dropAllTables = false, 1, 2, 3, 4, 5, 6)
            .build()
    }

    @Provides
    @Singleton
    fun provideSongCacheDao(database: SoundlyDatabase): SongCacheDao {
        return database.songCacheDao()
    }

    @Provides
    @Singleton
    fun provideLibraryMetadataDao(database: SoundlyDatabase): LibraryMetadataDao {
        return database.libraryMetadataDao()
    }

    @Provides
    @Singleton
    fun provideMusicRepository(
        mediaStoreDataSource: MediaStoreDataSource,
        songCacheDao: SongCacheDao,
        libraryMetadataDao: LibraryMetadataDao,
        database: SoundlyDatabase,
        cloudRepository: CloudRepository,
        userSettingsRepository: UserSettingsRepository,
        localCloudPlaylistStore: LocalCloudPlaylistStore,
        cloudSessionSync: CloudSessionSync,
        @ApplicationContext context: Context
    ): MusicRepository {
        return MusicRepository(
            mediaStore = mediaStoreDataSource,
            songCacheDao = songCacheDao,
            libraryMetadataDao = libraryMetadataDao,
            database = database,
            cloudRepository = cloudRepository,
            userSettingsRepository = userSettingsRepository,
            localCloudPlaylistStore = localCloudPlaylistStore,
            cloudSessionSync = cloudSessionSync,
            context = context
        )
    }
}
