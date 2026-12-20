package com.brutal.vlc.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.brutal.vlc.core.database.dao.ExternalSubtitleDao
import com.brutal.vlc.core.database.dao.FavoriteDao
import com.brutal.vlc.core.database.dao.FolderPreferenceDao
import com.brutal.vlc.core.database.dao.NetworkBookmarkDao
import com.brutal.vlc.core.database.dao.PlaylistDao
import com.brutal.vlc.core.database.dao.WatchHistoryDao
import com.brutal.vlc.core.database.entity.ExternalSubtitleEntity
import com.brutal.vlc.core.database.entity.FavoriteVideoEntity
import com.brutal.vlc.core.database.entity.FolderPreferenceEntity
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.database.entity.PlaylistEntity
import com.brutal.vlc.core.database.entity.PlaylistItemEntity
import com.brutal.vlc.core.database.entity.WatchHistoryEntity

@Database(
    entities = [
        WatchHistoryEntity::class,
        FolderPreferenceEntity::class,
        NetworkBookmarkEntity::class,
        ExternalSubtitleEntity::class,
        FavoriteVideoEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun folderPreferenceDao(): FolderPreferenceDao
    abstract fun networkBookmarkDao(): NetworkBookmarkDao
    abstract fun externalSubtitleDao(): ExternalSubtitleDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE watch_history ADD COLUMN isWatched INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `favorite_videos` (`uri` TEXT NOT NULL, `addedAtMs` INTEGER NOT NULL, PRIMARY KEY(`uri`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playlist_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `mediaUri` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_playlist_items_playlistId` ON `playlist_items` (`playlistId`)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlist_items_playlistId_mediaUri` ON `playlist_items` (`playlistId`, `mediaUri`)",
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "brutal_vlc.db",
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration()
                .build()
    }
}
