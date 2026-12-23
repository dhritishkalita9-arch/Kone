package com.brutal.vlc.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.brutal.vlc.core.data.LocalMediaRepository
import com.brutal.vlc.core.database.dao.WatchHistoryDao
import com.brutal.vlc.core.datastore.AppSettings
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.DoubleTapMode
import com.brutal.vlc.core.update.AppUpdateManager
import com.brutal.vlc.core.update.UpdateCheckState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val hiddenFolders: List<String> = emptyList(),
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val mediaRepository: LocalMediaRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val appUpdateManager: AppUpdateManager,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        mediaRepository.observeLibrary(),
        appUpdateManager.state,
    ) { settings, snapshot, updateState ->
        SettingsUiState(
            settings = settings,
            hiddenFolders = snapshot.hiddenFolders,
            updateState = updateState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setAmoledDark(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAmoledDark(enabled)
    }

    fun setDefaultDecoder(mode: DecoderMode) = viewModelScope.launch {
        settingsRepository.setDefaultDecoder(mode)
    }

    fun setDoubleTapMode(mode: DoubleTapMode) = viewModelScope.launch {
        settingsRepository.setDoubleTapMode(mode)
    }

    fun setHoldFor2xEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setHoldFor2xEnabled(enabled)
    }

    fun setHoldSpeedDefault(rate: Float) = viewModelScope.launch {
        settingsRepository.setHoldSpeedDefault(rate)
    }

    fun setEdgeGesturesEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setEdgeGesturesEnabled(enabled)
    }

    fun setHorizontalScrubEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setHorizontalScrubEnabled(enabled)
    }

    fun setUiSoundsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setUiSoundsEnabled(enabled)
    }

    fun setPinchZoomEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setPinchZoomEnabled(enabled)
    }

    fun setAutoPlayNextEpisode(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoPlayNextInFolder(enabled)
    }

    fun setDoubleTapSeekSeconds(sec: Int) = viewModelScope.launch {
        settingsRepository.setDoubleTapSeekSeconds(sec)
    }

    fun setQuickSkipSeconds(sec: Int) = viewModelScope.launch {
        settingsRepository.setQuickSkipSeconds(sec)
    }

    fun setRespectNoMedia(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setRespectNoMedia(enabled)
    }

    fun setShowAudioFiles(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setShowAudioFilesInLibrary(enabled)
    }

    fun setSmbForceV1(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setSmbForceV1(enabled)
    }

    fun setNetworkCachingMs(ms: Int) = viewModelScope.launch {
        settingsRepository.setNetworkCachingMs(ms)
    }

    fun setSubtitleFontSizeSp(sp: Float) = viewModelScope.launch {
        settingsRepository.setSubtitleFontSizeSp(sp)
    }

    fun setSubtitleBgOpacity(alpha: Float) = viewModelScope.launch {
        settingsRepository.setSubtitleBgOpacity(alpha)
    }

    fun saveOpenSubtitlesApiKey(key: String) = viewModelScope.launch {
        settingsRepository.setOpenSubtitlesApiKey(key)
    }

    fun unhideFolder(path: String) = viewModelScope.launch {
        mediaRepository.unhideFolder(path)
    }

    fun clearWatchHistory() = viewModelScope.launch {
        watchHistoryDao.clearAll()
    }

    fun setAutoCheckUpdates(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setAutoCheckUpdates(enabled)
    }

    fun checkForUpdatesManual() {
        appUpdateManager.checkForUpdates(manual = true)
    }

    fun setAppIconCode(code: String) = viewModelScope.launch {
        settingsRepository.setAppIconCode(code)
    }

    fun setHighRefreshRateEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setHighRefreshRateEnabled(enabled)
    }

    fun setVolumeBoostAllowed(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setVolumeBoostAllowed(enabled)
    }

    fun setVolumeGestureLocked(locked: Boolean) = viewModelScope.launch {
        settingsRepository.setVolumeGestureLocked(locked)
    }

    fun setBatterySaverSurfaceView(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setBatterySaverSurfaceView(enabled)
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val mediaRepository: LocalMediaRepository,
        private val watchHistoryDao: WatchHistoryDao,
        private val appUpdateManager: AppUpdateManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                settingsRepository,
                mediaRepository,
                watchHistoryDao,
                appUpdateManager,
            ) as T
        }
    }
}
