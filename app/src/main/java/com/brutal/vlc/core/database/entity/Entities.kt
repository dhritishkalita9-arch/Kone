package com.brutal.vlc.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val folderPath: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAtMs: Long,
    val resolutionTag: String?,
    val codecTag: String?,
    val isNetwork: Boolean,
    val isWatched: Boolean = false,
)

@Entity(tableName = "folder_preferences")
data class FolderPreferenceEntity(
    @PrimaryKey val folderPath: String,
    val playbackSpeed: Float = 1.0f,
    val preferredAudioLang: String? = null,
    val preferredAudioTrackId: Int? = null,
    val preferredSubtitleLang: String? = null,
    val preferredSubtitleTrackId: Int? = null,
    val subtitlesEnabled: Boolean = true,
    val subtitleDelayMs: Long = 0L,
    val subtitleYOffset: Float = 0.08f,
    val subtitleScale: Float = 1.0f,
    val aspectModeCode: String = "fit",
    val zoomScale: Float = 1.0f,
    val decoderModeCode: String = "hw_plus",
    val voiceBoostEnabled: Boolean = false,
    val isHidden: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "network_bookmarks")
data class NetworkBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int?,
    val path: String,
    val username: String,
    val password: String,
    val fullUrl: String,
    val lastConnectedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "external_subtitles")
data class ExternalSubtitleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val mediaUri: String,
    val subUri: String,
    val displayName: String,
    val language: String,
    val isSecondary: Boolean = false,
    val delayMs: Long = 0L,
)

@Entity(tableName = "favorite_videos")
data class FavoriteVideoEntity(
    @PrimaryKey val uri: String,
    val addedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId"), Index(value = ["playlistId", "mediaUri"], unique = true)],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playlistId: Long,
    val mediaUri: String,
    val orderIndex: Int,
    val addedAtMs: Long = System.currentTimeMillis(),
)
