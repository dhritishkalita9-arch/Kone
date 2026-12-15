package com.brutal.vlc.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.brutal.vlc.core.database.entity.ExternalSubtitleEntity
import com.brutal.vlc.core.database.entity.FolderPreferenceEntity
import com.brutal.vlc.core.database.entity.NetworkBookmarkEntity
import com.brutal.vlc.core.database.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY lastPlayedAtMs DESC LIMIT 20")
    fun observeContinueWatching(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface FolderPreferenceDao {
    @Query("SELECT * FROM folder_preferences WHERE folderPath = :folderPath LIMIT 1")
    suspend fun getForFolder(folderPath: String): FolderPreferenceEntity?

    @Query("SELECT * FROM folder_preferences WHERE folderPath = :folderPath LIMIT 1")
    fun observeForFolder(folderPath: String): Flow<FolderPreferenceEntity?>

    @Query("SELECT folderPath FROM folder_preferences WHERE isHidden = 1")
    fun observeHiddenFolders(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: FolderPreferenceEntity)

    @Query("UPDATE folder_preferences SET isHidden = :hidden WHERE folderPath = :folderPath")
    suspend fun setHiddenDirect(folderPath: String, hidden: Boolean)
}

@Dao
interface NetworkBookmarkDao {
    @Query("SELECT * FROM network_bookmarks ORDER BY lastConnectedAtMs DESC")
    fun observeAll(): Flow<List<NetworkBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: NetworkBookmarkEntity): Long

    @Query("DELETE FROM network_bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ExternalSubtitleDao {
    @Query("SELECT * FROM external_subtitles WHERE mediaUri = :mediaUri")
    fun observeForMedia(mediaUri: String): Flow<List<ExternalSubtitleEntity>>

    @Query("SELECT * FROM external_subtitles WHERE mediaUri = :mediaUri")
    suspend fun getForMedia(mediaUri: String): List<ExternalSubtitleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sub: ExternalSubtitleEntity): Long

    @Query("DELETE FROM external_subtitles WHERE mediaUri = :mediaUri AND isSecondary = :isSecondary")
    suspend fun deleteSlot(mediaUri: String, isSecondary: Boolean)
}
