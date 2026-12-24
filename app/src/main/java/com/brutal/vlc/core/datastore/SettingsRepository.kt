package com.brutal.vlc.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.DoubleTapMode
import com.brutal.vlc.core.model.LibrarySortMode
import com.brutal.vlc.core.security.CredentialCipher
import com.brutal.vlc.core.security.SecurityValidators
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "brutal_vlc_settings")

data class AppSettings(
    val amoledDarkTheme: Boolean = false,
    val defaultDecoder: DecoderMode = DecoderMode.AUTO,
    val doubleTapMode: DoubleTapMode = DoubleTapMode.THREE_ZONE,
    val doubleTapSeekSeconds: Int = 10,
    val quickSkipSeconds: Int = 85,
    val holdSpeedDefault: Float = 2.0f,
    val edgeGesturesEnabled: Boolean = true,
    val holdFor2xEnabled: Boolean = true,
    val horizontalScrubEnabled: Boolean = true,
    val pinchZoomEnabled: Boolean = true,
    val respectNoMedia: Boolean = true,
    val showAudioFilesInLibrary: Boolean = false,
    val autoPlayNextInFolder: Boolean = true,
    val smbForceV1: Boolean = false,
    val networkCachingMs: Int = 1500,
    val openSubtitlesApiKey: String = "",
    val librarySortMode: LibrarySortMode = LibrarySortMode.NAME_ASC,
    val subtitleFontSizeSp: Float = 20f,
    val subtitleBgOpacity: Float = 0.72f,
    val uiSoundsEnabled: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val skippedUpdateTag: String = "",
    val appIconCode: String = "w2_glass",
    val highRefreshRateEnabled: Boolean = false,
    val volumeBoostAllowed: Boolean = false,
    val volumeGestureLocked: Boolean = false,
    val batterySaverSurfaceView: Boolean = false,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        val DEFAULT_DECODER = stringPreferencesKey("default_decoder")
        val DOUBLE_TAP_MODE = stringPreferencesKey("double_tap_mode")
        val DOUBLE_TAP_SEEK_SEC = intPreferencesKey("double_tap_seek_sec")
        val QUICK_SKIP_SEC = intPreferencesKey("quick_skip_sec")
        val HOLD_SPEED_DEFAULT = floatPreferencesKey("hold_speed_default")
        val EDGE_GESTURES = booleanPreferencesKey("edge_gestures")
        val HOLD_FOR_2X = booleanPreferencesKey("hold_for_2x")
        val HORIZONTAL_SCRUB = booleanPreferencesKey("horizontal_scrub")
        val PINCH_ZOOM = booleanPreferencesKey("pinch_zoom")
        val RESPECT_NOMEDIA = booleanPreferencesKey("respect_nomedia")
        val SHOW_AUDIO_LIBRARY = booleanPreferencesKey("show_audio_library")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val SMB_FORCE_V1 = booleanPreferencesKey("smb_force_v1")
        val NETWORK_CACHING_MS = intPreferencesKey("network_caching_ms")
        val OPENSUB_API_KEY = stringPreferencesKey("opensub_api_key")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val SUBTITLE_FONT_SP = floatPreferencesKey("subtitle_font_sp")
        val SUBTITLE_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        val UI_SOUNDS_ENABLED = booleanPreferencesKey("ui_sounds_enabled")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val APP_ICON_CODE = stringPreferencesKey("app_icon_code")
        val HIGH_REFRESH_RATE = booleanPreferencesKey("high_refresh_rate")
        val VOLUME_BOOST_ALLOWED = booleanPreferencesKey("volume_boost_allowed")
        val VOLUME_GESTURE_LOCKED = booleanPreferencesKey("volume_gesture_locked")
        val BATTERY_SAVER_SURFACE = booleanPreferencesKey("battery_saver_surface")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            amoledDarkTheme = prefs[Keys.AMOLED_DARK] ?: false,
            defaultDecoder = prefs[Keys.DEFAULT_DECODER]?.let { DecoderMode.fromCode(it) } ?: DecoderMode.AUTO,
            doubleTapMode = DoubleTapMode.fromCode(prefs[Keys.DOUBLE_TAP_MODE]),
            doubleTapSeekSeconds = prefs[Keys.DOUBLE_TAP_SEEK_SEC] ?: 10,
            quickSkipSeconds = prefs[Keys.QUICK_SKIP_SEC] ?: 85,
            holdSpeedDefault = prefs[Keys.HOLD_SPEED_DEFAULT] ?: 2.0f,
            edgeGesturesEnabled = prefs[Keys.EDGE_GESTURES] ?: true,
            holdFor2xEnabled = prefs[Keys.HOLD_FOR_2X] ?: true,
            horizontalScrubEnabled = prefs[Keys.HORIZONTAL_SCRUB] ?: true,
            pinchZoomEnabled = prefs[Keys.PINCH_ZOOM] ?: true,
            respectNoMedia = prefs[Keys.RESPECT_NOMEDIA] ?: true,
            showAudioFilesInLibrary = prefs[Keys.SHOW_AUDIO_LIBRARY] ?: false,
            autoPlayNextInFolder = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            smbForceV1 = prefs[Keys.SMB_FORCE_V1] ?: false,
            networkCachingMs = prefs[Keys.NETWORK_CACHING_MS] ?: 1500,
            openSubtitlesApiKey = CredentialCipher.decrypt(prefs[Keys.OPENSUB_API_KEY] ?: ""),
            librarySortMode = LibrarySortMode.entries.firstOrNull {
                it.name == prefs[Keys.LIBRARY_SORT]
            } ?: LibrarySortMode.NAME_ASC,
            subtitleFontSizeSp = prefs[Keys.SUBTITLE_FONT_SP] ?: 20f,
            subtitleBgOpacity = prefs[Keys.SUBTITLE_BG_OPACITY] ?: 0.72f,
            uiSoundsEnabled = prefs[Keys.UI_SOUNDS_ENABLED] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            skippedUpdateTag = prefs[Keys.SKIPPED_UPDATE_TAG] ?: "",
            appIconCode = prefs[Keys.APP_ICON_CODE] ?: "w2_glass",
            highRefreshRateEnabled = prefs[Keys.HIGH_REFRESH_RATE] ?: false,
            volumeBoostAllowed = prefs[Keys.VOLUME_BOOST_ALLOWED] ?: false,
            volumeGestureLocked = prefs[Keys.VOLUME_GESTURE_LOCKED] ?: false,
            batterySaverSurfaceView = prefs[Keys.BATTERY_SAVER_SURFACE] ?: false,
        )
    }

    suspend fun setAmoledDark(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AMOLED_DARK] = enabled }
    }

    suspend fun setDefaultDecoder(mode: DecoderMode) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_DECODER] = mode.code }
    }

    suspend fun setDoubleTapMode(mode: DoubleTapMode) {
        context.settingsDataStore.edit { it[Keys.DOUBLE_TAP_MODE] = mode.code }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.DOUBLE_TAP_SEEK_SEC] = seconds.coerceIn(3, 60) }
    }

    suspend fun setQuickSkipSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.QUICK_SKIP_SEC] = seconds.coerceIn(5, 300) }
    }

    suspend fun setHoldSpeedDefault(speed: Float) {
        context.settingsDataStore.edit { it[Keys.HOLD_SPEED_DEFAULT] = speed.coerceIn(1.25f, 3.0f) }
    }

    suspend fun setEdgeGesturesEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.EDGE_GESTURES] = enabled }
    }

    suspend fun setHoldFor2xEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HOLD_FOR_2X] = enabled }
    }

    suspend fun setHorizontalScrubEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HORIZONTAL_SCRUB] = enabled }
    }

    suspend fun setPinchZoomEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.PINCH_ZOOM] = enabled }
    }

    suspend fun setRespectNoMedia(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.RESPECT_NOMEDIA] = enabled }
    }

    suspend fun setShowAudioFilesInLibrary(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHOW_AUDIO_LIBRARY] = enabled }
    }

    suspend fun setAutoPlayNextInFolder(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun setSmbForceV1(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SMB_FORCE_V1] = enabled }
    }

    suspend fun setNetworkCachingMs(ms: Int) {
        context.settingsDataStore.edit { it[Keys.NETWORK_CACHING_MS] = ms.coerceIn(0, 15000) }
    }

    suspend fun setOpenSubtitlesApiKey(apiKey: String) {
        val cleaned = SecurityValidators.sanitizeControlChars(apiKey, maxLen = 256)
        val stored = if (cleaned.isEmpty()) "" else CredentialCipher.encrypt(cleaned)
        context.settingsDataStore.edit { it[Keys.OPENSUB_API_KEY] = stored }
    }

    suspend fun migrateLegacySecretsIfNeeded() {
        val raw = context.settingsDataStore.data.first()[Keys.OPENSUB_API_KEY].orEmpty()
        if (raw.isNotEmpty() && !SecurityValidators.isEncryptedValue(raw)) {
            val encrypted = CredentialCipher.encrypt(raw.trim())
            context.settingsDataStore.edit { it[Keys.OPENSUB_API_KEY] = encrypted }
        }
    }

    suspend fun setLibrarySortMode(mode: LibrarySortMode) {
        context.settingsDataStore.edit { it[Keys.LIBRARY_SORT] = mode.name }
    }

    suspend fun setSubtitleFontSizeSp(sp: Float) {
        context.settingsDataStore.edit { it[Keys.SUBTITLE_FONT_SP] = sp.coerceIn(12f, 40f) }
    }

    suspend fun setSubtitleBgOpacity(alpha: Float) {
        context.settingsDataStore.edit { it[Keys.SUBTITLE_BG_OPACITY] = alpha.coerceIn(0f, 1f) }
    }

    suspend fun setUiSoundsEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.UI_SOUNDS_ENABLED] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setSkippedUpdateTag(tag: String) {
        context.settingsDataStore.edit { it[Keys.SKIPPED_UPDATE_TAG] = tag.trim() }
    }

    suspend fun setAppIconCode(code: String) {
        context.settingsDataStore.edit { it[Keys.APP_ICON_CODE] = code }
    }

    suspend fun setHighRefreshRateEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIGH_REFRESH_RATE] = enabled }
    }

    suspend fun setVolumeBoostAllowed(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VOLUME_BOOST_ALLOWED] = enabled }
    }

    suspend fun setVolumeGestureLocked(locked: Boolean) {
        context.settingsDataStore.edit { it[Keys.VOLUME_GESTURE_LOCKED] = locked }
    }

    suspend fun setBatterySaverSurfaceView(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BATTERY_SAVER_SURFACE] = enabled }
    }
}
