package com.brutal.vlc.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.brutal.vlc.core.database.dao.ExternalSubtitleDao
import com.brutal.vlc.core.database.dao.FolderPreferenceDao
import com.brutal.vlc.core.database.dao.NetworkBookmarkDao
import com.brutal.vlc.core.database.dao.WatchHistoryDao
import com.brutal.vlc.core.database.entity.ExternalSubtitleEntity
import com.brutal.vlc.core.database.entity.FolderPreferenceEntity
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.database.entity.WatchHistoryEntity

@Database(
    entities = [
        WatchHistoryEntity::class,
        FolderPreferenceEntity::class,
        NetworkBookmarkEntity::class,
        ExternalSubtitleEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun folderPreferenceDao(): FolderPreferenceDao
    abstract fun networkBookmarkDao(): NetworkBookmarkDao
    abstract fun externalSubtitleDao(): ExternalSubtitleDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "brutal_vlc.db",
            ).fallbackToDestructiveMigration().build()
    }
}
