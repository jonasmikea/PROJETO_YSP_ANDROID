package com.ysp.player.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloads ADD COLUMN playlistBatchId TEXT")
            db.execSQL("ALTER TABLE downloads ADD COLUMN playlistName TEXT")
            db.execSQL("ALTER TABLE downloads ADD COLUMN targetPlaylistId INTEGER")
            db.execSQL("ALTER TABLE downloads ADD COLUMN playlistPosition INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): YspDatabase =
        Room.databaseBuilder(
            context,
            YspDatabase::class.java,
            "ysp_database.db"
        )
            .addMigrations(MIGRATION_1_2)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideDownloadDao(db: YspDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun provideMediaDao(db: YspDatabase): MediaDao = db.mediaDao()

    @Provides
    fun providePlaylistDao(db: YspDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun providePlaybackHistoryDao(db: YspDatabase): PlaybackHistoryDao = db.playbackHistoryDao()

    @Provides
    fun provideSearchHistoryDao(db: YspDatabase): SearchHistoryDao = db.searchHistoryDao()
}
