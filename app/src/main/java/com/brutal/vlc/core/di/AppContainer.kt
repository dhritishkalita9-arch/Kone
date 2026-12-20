package com.brutal.vlc.core.di

import android.content.Context
import com.brutal.vlc.core.audio.NeoSoundEngine
import com.brutal.vlc.core.data.LocalMediaRepository
import com.brutal.vlc.core.data.NetworkRepository
import com.brutal.vlc.core.data.OpenSubtitlesRepository
import com.brutal.vlc.core.database.AppDatabase
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.playback.LibVlcPlaybackEngine
import com.brutal.vlc.core.playback.MediaCaptureManager
import com.brutal.vlc.core.playback.PlaybackQueueManager
import com.brutal.vlc.core.playback.VideoThumbnailLoader
import com.brutal.vlc.core.update.AppUpdateManager

/**
 * Lightweight manual dependency container created once at Application startup.
 * Keeps compile times fast and guarantees singletons across activities and services.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val appUpdateManager: AppUpdateManager by lazy { AppUpdateManager(appContext, settingsRepository) }
    val soundEngine: NeoSoundEngine by lazy { NeoSoundEngine(appContext) }
    val thumbnailLoader: VideoThumbnailLoader by lazy { VideoThumbnailLoader(appContext) }
    val playbackEngine: LibVlcPlaybackEngine by lazy { LibVlcPlaybackEngine(appContext) }
    val playbackQueueManager: PlaybackQueueManager by lazy { PlaybackQueueManager() }
    val mediaCaptureManager: MediaCaptureManager by lazy { MediaCaptureManager(appContext) }
    val localMediaRepository: LocalMediaRepository by lazy {
        LocalMediaRepository(
            context = appContext,
            watchHistoryDao = database.watchHistoryDao(),
            folderPreferenceDao = database.folderPreferenceDao(),
            favoriteDao = database.favoriteDao(),
            playlistDao = database.playlistDao(),
            settingsRepository = settingsRepository,
        )
    }
    val openSubtitlesRepository: OpenSubtitlesRepository by lazy {
        OpenSubtitlesRepository(
            context = appContext,
            settingsRepository = settingsRepository,
            externalSubtitleDao = database.externalSubtitleDao(),
        )
    }
    val networkRepository: NetworkRepository by lazy {
        NetworkRepository(
            context = appContext,
            bookmarkDao = database.networkBookmarkDao(),
            settingsRepository = settingsRepository,
        )
    }
}
