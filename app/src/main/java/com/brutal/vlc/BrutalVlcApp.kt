package com.brutal.vlc

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.brutal.vlc.core.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BrutalVlcApp : Application() {

    lateinit var container: AppContainer
        private set

    val appIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createPlaybackNotificationChannel()

        appIoScope.launch {
            runCatching { container.settingsRepository.migrateLegacySecretsIfNeeded() }
            runCatching { container.networkRepository.migrateLegacyBookmarksIfNeeded() }
            container.settingsRepository.settings.collect { settings ->
                container.soundEngine.isEnabled = settings.uiSoundsEnabled
            }
        }
    }

    private fun createPlaybackNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PLAYBACK_CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Background audio and player transport controls"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val PLAYBACK_CHANNEL_ID = "brutal_vlc_playback"
    }
}
