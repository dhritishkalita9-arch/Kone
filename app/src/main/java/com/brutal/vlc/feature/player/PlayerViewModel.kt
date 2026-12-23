package com.brutal.vlc.feature.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.TextureView
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.audio.NeoSound
import com.brutal.vlc.core.data.LocalMediaRepository
import com.brutal.vlc.core.data.OpenSubtitlesRepository
import com.brutal.vlc.core.database.dao.FolderPreferenceDao
import com.brutal.vlc.core.database.dao.WatchHistoryDao
import com.brutal.vlc.core.database.entity.FolderPreferenceEntity
import com.brutal.vlc.core.database.entity.WatchHistoryEntity
import com.brutal.vlc.core.datastore.AppSettings
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.AbLoopState
import com.brutal.vlc.core.model.AspectMode
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.OpenSubtitleResult
import com.brutal.vlc.core.model.PlayerGestureMath
import com.brutal.vlc.core.model.SubtitleCue
import com.brutal.vlc.core.model.SubtitleOverlayConfig
import com.brutal.vlc.core.playback.LibVlcPlaybackEngine
import com.brutal.vlc.core.playback.MediaCaptureManager
import com.brutal.vlc.core.playback.PlaybackEngineState
import com.brutal.vlc.core.playback.PlaybackQueueManager
import com.brutal.vlc.core.playback.PlaybackQueueState
import com.brutal.vlc.core.playback.PlaybackService
import com.brutal.vlc.core.playback.ScrubThumbnailExtractor
import com.brutal.vlc.core.playback.SubtitleParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import kotlin.math.roundToInt

enum class PlayerSheet {
    NONE,
    TRACKS_AND_DECODER,
    SUBTITLES,
    CHAPTERS,
    AUDIO_FX,
    QUICK_TOOLS,
    QUICK_TRIM,
}

enum class DoubleTapFeedbackKind {
    SEEK_BACKWARD,
    SEEK_FORWARD,
    PLAY,
    PAUSE,
}

data class DoubleTapFeedback(
    val kind: DoubleTapFeedbackKind,
    val accumulatedSeconds: Int = 0,
    val nonce: Long = 0L,
)

data class PlayerUiState(
    val title: String = "",
    val mediaUri: String = "",
    val folderPath: String = "",
    val isNetwork: Boolean = false,
    val audioOnlyMode: Boolean = false,
    val engine: PlaybackEngineState = PlaybackEngineState(),
    val settings: AppSettings = AppSettings(),
    val hudVisible: Boolean = true,
    val isLocked: Boolean = false,
    val lockBadgeVisible: Boolean = false,
    val speedMenuExpanded: Boolean = false,
    val activeSheet: PlayerSheet = PlayerSheet.NONE,
    val isLandscapeLocked: Boolean = true,

    // Hold-for-2x slide state
    val isHoldSpeedActive: Boolean = false,
    val holdSpeedRate: Float = 2.0f,

    // Double-tap seek feedback
    val doubleTapFeedback: DoubleTapFeedback? = null,

    // Horizontal scrub + live thumbnail preview
    val isScrubbing: Boolean = false,
    val scrubPositionMs: Long = 0L,
    val scrubDeltaMs: Long = 0L,
    val scrubThumbnail: ImageBitmap? = null,
    val seekbarPreviewFraction: Float? = null,

    // Pinch-to-zoom & pan (1.0f..4.0f)
    val zoomScale: Float = 1.0f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val showZoomBadge: Boolean = false,

    // Brightness (-0.80f Extra Dim .. +1.0f max) & Volume (0..200%)
    val brightnessLevel: Float = 0.55f,
    val showBrightnessMeter: Boolean = false,
    val volumePercent: Int = 65,
    val showVolumeMeter: Boolean = false,

    // M4: Subtitles, A-B Loop, Voice Boost, Toast Status
    val subtitleConfig: SubtitleOverlayConfig = SubtitleOverlayConfig(),
    val primarySubCues: List<SubtitleCue> = emptyList(),
    val secondarySubCues: List<SubtitleCue> = emptyList(),
    val primarySubName: String? = null,
    val secondarySubName: String? = null,
    val activePrimarySubText: String? = null,
    val activeSecondarySubText: String? = null,
    val showLiveSubSyncBar: Boolean = false,
    val onlineSearchQuery: String = "",
    val onlineSearchLanguage: String = "en",
    val isSearchingOnlineSubs: Boolean = false,
    val onlineSubResults: List<OpenSubtitleResult> = emptyList(),
    val onlineSubError: String? = null,
    val downloadingSubFileId: Long? = null,

    val abLoop: AbLoopState = AbLoopState(),
    val voiceBoostEnabled: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 10_000L,
    val isExportingTrim: Boolean = false,
    val toastBanner: String? = null,

    // Series Episodes & Queue Switcher + Up-Next Autoplay
    val queue: PlaybackQueueState = PlaybackQueueState(),
    val showEpisodeDrawer: Boolean = false,
    val upNextCountdownSec: Int? = null,
    val endedNextPromptVisible: Boolean = false,
    val shouldCloseOnComplete: Boolean = false,
)

class PlayerViewModel(
    private val appContext: Context,
    val engine: LibVlcPlaybackEngine,
    private val watchHistoryDao: WatchHistoryDao,
    private val folderPreferenceDao: FolderPreferenceDao,
    private val openSubtitlesRepository: OpenSubtitlesRepository,
    private val captureManager: MediaCaptureManager,
    private val settingsRepository: SettingsRepository,
    private val localMediaRepository: LocalMediaRepository,
    private val playbackQueueManager: PlaybackQueueManager,
) : ViewModel() {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scrubExtractor = ScrubThumbnailExtractor(appContext)

    private val internalState = MutableStateFlow(PlayerUiState())
    private var hudAutoHideJob: Job? = null
    private var doubleTapClearJob: Job? = null
    private var zoomBadgeHideJob: Job? = null
    private var edgeMeterHideJob: Job? = null
    private var lockBadgeHideJob: Job? = null
    private var scrubFrameJob: Job? = null
    private var toastClearJob: Job? = null
    private var upNextCountdownJob: Job? = null
    @Volatile
    private var isActivityForeground: Boolean = true
    private var volumeFracAccum: Float = 0f
    private var lastAppliedStreamVol: Int = -1
    private var lastPreparedScrubUri: String? = null
    private var activeMediaUri: Uri? = null

    private var preHoldSpeed: Float = 1.0f
    private var doubleTapAccumSeconds: Int = 0
    private var doubleTapLastForward: Boolean? = null

    // Applied lazily once tracks populate after LibVLC opens media
    private var pendingPreferredAudioTrackId: Int? = null
    private var pendingPreferredSubTrackId: Int? = null
    private var pendingSubtitlesEnabled: Boolean = true
    private var lastAbJumpTimestampMs: Long = 0L

    val uiState: StateFlow<PlayerUiState> = combine(
        internalState,
        engine.state,
        settingsRepository.settings,
        playbackQueueManager.state,
    ) { ui, engineState, settings, queueState ->
        val activePrimary = if (ui.subtitleConfig.primaryOverlayEnabled && ui.primarySubCues.isNotEmpty()) {
            SubtitleParser.findActiveText(
                cues = ui.primarySubCues,
                mediaPositionMs = engineState.positionMs,
                delayMs = ui.subtitleConfig.primaryDelayMs,
            )
        } else {
            null
        }
        val activeSecondary = if (ui.subtitleConfig.dualSubEnabled && ui.secondarySubCues.isNotEmpty()) {
            SubtitleParser.findActiveText(
                cues = ui.secondarySubCues,
                mediaPositionMs = engineState.positionMs,
                delayMs = ui.subtitleConfig.secondaryDelayMs,
            )
        } else {
            null
        }

        ui.copy(
            engine = engineState,
            settings = settings,
            queue = queueState,
            activePrimarySubText = activePrimary,
            activeSecondarySubText = activeSecondary,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(),
    )

    init {
        syncInitialSystemVolume()

        // Monitor engine state for auto-hide trigger, per-folder track restore, A-B Loop & completion
        viewModelScope.launch {
            var wasPlaying = false
            var wasEnded = false
            engine.state.collect { eng ->
                val becamePlaying = !wasPlaying && eng.isPlaying
                wasPlaying = eng.isPlaying
                if (becamePlaying && internalState.value.hudVisible) {
                    scheduleHudAutoHide()
                }

                val becameEnded = !wasEnded && eng.hasEnded
                wasEnded = eng.hasEnded
                if (becameEnded) {
                    onPlaybackCompleted()
                }

                // Lazy apply folder preferred audio track
                val wantedAudio = pendingPreferredAudioTrackId
                if (wantedAudio != null && eng.audioTracks.any { it.id == wantedAudio }) {
                    pendingPreferredAudioTrackId = null
                    engine.selectAudioTrack(wantedAudio)
                }

                // Lazy apply folder preferred subtitle track
                if (!pendingSubtitlesEnabled && eng.subtitleTracks.isNotEmpty()) {
                    pendingSubtitlesEnabled = true
                    pendingPreferredSubTrackId = null
                    engine.setSubtitleTrackVisible(false)
                } else {
                    val wantedSub = pendingPreferredSubTrackId
                    if (wantedSub != null && eng.subtitleTracks.any { it.id == wantedSub }) {
                        pendingPreferredSubTrackId = null
                        engine.selectSubtitleTrack(wantedSub)
                    }
                }

                // A-B Loop enforcement with debounce to prevent double-triggers while seeking
                val ab = internalState.value.abLoop
                val aMs = ab.pointAMs
                val bMs = ab.pointBMs
                if (ab.enabled && aMs != null && bMs != null && bMs > aMs) {
                    val nowSys = System.currentTimeMillis()
                    if (eng.positionMs >= bMs && eng.positionMs < bMs + 4_500L && (nowSys - lastAbJumpTimestampMs) > 600L) {
                        lastAbJumpTimestampMs = nowSys
                        engine.seekTo(aMs, fast = false)
                    }
                }
            }
        }

        // Adaptive low-battery polling: sleeps gently when paused/backgrounded/HUD hidden
        viewModelScope.launch {
            var lastSaveMs = System.currentTimeMillis()
            while (true) {
                val eng = engine.state.value
                val st = internalState.value
                val delayMs = when {
                    !eng.isPlaying -> 600L
                    isActivityForeground && (st.hudVisible || st.showLiveSubSyncBar || st.subtitleConfig.primaryOverlayEnabled) -> 160L
                    else -> 1_000L
                }
                delay(delayMs)
                if (eng.isPlaying && !st.isHoldSpeedActive && isActivityForeground &&
                    (st.hudVisible || st.showLiveSubSyncBar || st.subtitleConfig.primaryOverlayEnabled)
                ) {
                    val liveMs = engine.pollCurrentPositionMs()
                    if (liveMs > eng.positionMs) {
                        engine.seekSyncPositionEstimate(liveMs)
                    }
                }
                val nowMs = System.currentTimeMillis()
                if (eng.isPlaying && nowMs - lastSaveMs >= 5_000L) {
                    lastSaveMs = nowMs
                    persistWatchProgress()
                }
            }
        }
    }

    fun setActivityForeground(foreground: Boolean) {
        isActivityForeground = foreground
    }

    fun isAudioOnlyActive(): Boolean = internalState.value.audioOnlyMode

    fun syncSystemVolumeLive() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val curPct = internalState.value.volumePercent
        // Resync if hardware volume buttons changed the stream volume or we haven't synced yet
        if (lastAppliedStreamVol < 0 || curVol != lastAppliedStreamVol || curPct <= 100 && kotlin.math.abs(((curVol.toFloat() / maxVol) * 100f).roundToInt() - curPct) > 7) {
            lastAppliedStreamVol = curVol
            val pct = ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
            volumeFracAccum = 0f
            internalState.update { it.copy(volumePercent = pct) }
        }
    }

    private fun syncInitialSystemVolume() {
        syncSystemVolumeLive()
    }

    fun startPlayback(
        uri: Uri,
        title: String,
        folderPath: String,
        explicitStartMs: Long,
        audioOnly: Boolean,
        openSheet: String? = null,
        ignoreExplicitStart: Boolean = false,
    ) {
        val isNet = uri.scheme?.lowercase() in setOf(
            "http", "https", "rtsp", "rtmp", "rtp", "smb", "ftp", "ftps", "ftpes",
            "sftp", "webdav", "webdavs", "mms", "mmsh", "udp",
        )
        val uriString = uri.toString()
        val needsContentMetaLookup = title.isBlank() || title.all { it.isDigit() } || folderPath.isBlank()
        val requestedSheet = when (openSheet) {
            "SUBTITLES" -> PlayerSheet.SUBTITLES
            else -> PlayerSheet.NONE
        }

        upNextCountdownJob?.cancel()
        activeMediaUri = uri
        lastPreparedScrubUri = null
        volumeFracAccum = 0f
        engine.setEngineVolume(100)
        syncSystemVolumeLive()

        internalState.update {
            it.copy(
                title = title,
                mediaUri = uriString,
                folderPath = folderPath,
                isNetwork = isNet,
                audioOnlyMode = audioOnly,
                hudVisible = true,
                onlineSearchQuery = cleanTitleForSubSearch(title),
                abLoop = AbLoopState(),
                showEpisodeDrawer = false,
                upNextCountdownSec = null,
                endedNextPromptVisible = false,
                shouldCloseOnComplete = false,
                activeSheet = requestedSheet,
                speedMenuExpanded = false,
            )
        }

        if (needsContentMetaLookup && uri.scheme?.lowercase() == "content") {
            viewModelScope.launch {
                val (resolvedTitle, resolvedFolder) = withContext(Dispatchers.IO) {
                    resolveContentMetadata(uri)
                }
                val finalTitle = resolvedTitle?.takeIf { it.isNotBlank() } ?: title
                val finalFolder = folderPath.ifBlank { resolvedFolder.orEmpty() }
                if (finalTitle != internalState.value.title || finalFolder != internalState.value.folderPath) {
                    internalState.update {
                        it.copy(
                            title = finalTitle,
                            folderPath = finalFolder,
                            onlineSearchQuery = cleanTitleForSubSearch(finalTitle),
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            val uriMatchesQueue = playbackQueueManager.setCurrentUri(uriString)
            val curQueue = playbackQueueManager.state.value
            if (!isNet && (!uriMatchesQueue || (!curQueue.isSeriesQueue && curQueue.items.size <= 1))) {
                val series = localMediaRepository.ensureScannedAndFindSeries(uriString)
                if (series != null && series.items.size > 1) {
                    playbackQueueManager.replaceFromSeries(series, uriString)
                }
            }
        }

        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            val folderPref = if (folderPath.isNotBlank()) {
                folderPreferenceDao.getForFolder(folderPath)
            } else {
                null
            }
            val savedHistory = watchHistoryDao.getByUri(uriString)
            val resumeMs = when {
                !ignoreExplicitStart && explicitStartMs > 0L -> explicitStartMs
                savedHistory != null && !savedHistory.isWatched && savedHistory.positionMs > 1500L -> {
                    savedHistory.positionMs
                }
                else -> 0L
            }

            val decoder = folderPref?.let { DecoderMode.fromCode(it.decoderModeCode) }
                ?: settings.defaultDecoder
            val aspect = folderPref?.let { AspectMode.fromCode(it.aspectModeCode) } ?: AspectMode.FIT
            val zoom = folderPref?.zoomScale?.coerceIn(1f, 4f) ?: 1.0f
            val speed = folderPref?.playbackSpeed?.coerceIn(0.25f, 4.0f) ?: 1.0f
            val voiceBoost = folderPref?.voiceBoostEnabled ?: false

            // Guard against stale/disabled (-1) audio track IDs muting another movie in the same folder
            pendingPreferredAudioTrackId = folderPref?.preferredAudioTrackId?.takeIf { it >= 0 }
            pendingPreferredSubTrackId = folderPref?.preferredSubtitleTrackId
            pendingSubtitlesEnabled = folderPref?.subtitlesEnabled ?: true

            val (savedPrimary, savedSecondary) = openSubtitlesRepository.restoreSavedSubtitles(uriString)

            internalState.update {
                it.copy(
                    zoomScale = zoom,
                    voiceBoostEnabled = voiceBoost,
                    primarySubCues = savedPrimary?.cues ?: emptyList(),
                    primarySubName = savedPrimary?.displayName,
                    secondarySubCues = savedSecondary?.cues ?: emptyList(),
                    secondarySubName = savedSecondary?.displayName,
                    subtitleConfig = SubtitleOverlayConfig(
                        yOffsetFraction = folderPref?.subtitleYOffset ?: 0.08f,
                        fontScale = folderPref?.subtitleScale ?: 1.0f,
                        primaryDelayMs = folderPref?.subtitleDelayMs ?: 0L,
                        dualSubEnabled = savedSecondary != null,
                        primaryOverlayEnabled = savedPrimary != null,
                    ),
                )
            }

            engine.loadMedia(
                uri = uri,
                decoderMode = decoder,
                networkCachingMs = settings.networkCachingMs,
                smbForceV1 = settings.smbForceV1,
                startPositionMs = resumeMs,
                audioOnly = audioOnly,
            )
            engine.setAspectMode(aspect)
            engine.setSpeed(speed)
            engine.setSubtitleDelayMs(folderPref?.subtitleDelayMs ?: 0L)
            if (voiceBoost) {
                engine.setVoiceBoostPreset(true)
            }

            if (savedPrimary != null && savedPrimary.cues.isEmpty()) {
                engine.addExternalSubtitle(savedPrimary.uri, selectImmediately = true)
            }

            if (audioOnly) {
                PlaybackService.startAudioService(appContext, title, uriString, folderPath)
            }
            if (requestedSheet == PlayerSheet.NONE) {
                scheduleHudAutoHide()
            } else {
                cancelHudAutoHide()
            }
        }
    }

    private fun cleanTitleForSubSearch(rawTitle: String): String {
        return rawTitle
            .substringBeforeLast('.')
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun resolveContentMetadata(uri: Uri): Pair<String?, String?> {
        var displayName: String? = null
        var parentFolder: String? = null
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(
                    OpenableColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.TITLE,
                    MediaStore.MediaColumns.DATA,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val titleIdx = cursor.getColumnIndex(MediaStore.MediaColumns.TITLE)
                    val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val rawName = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val rawTitle = if (titleIdx >= 0) cursor.getString(titleIdx) else null
                    displayName = rawName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                        ?: rawTitle?.takeIf { it.isNotBlank() }
                    val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    if (!rawPath.isNullOrBlank()) {
                        parentFolder = File(rawPath).parent
                    }
                }
            }
        }
        return displayName to parentFolder
    }

    fun attachVideoLayout(layout: VLCVideoLayout) {
        engine.attachVideoLayout(layout)
    }

    fun attachVideoTextures(videoTexture: TextureView, subtitleTexture: TextureView) {
        engine.attachVideoTextures(videoTexture, subtitleTexture)
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        engine.updateSurfaceSize(width, height)
    }

    fun detachViews() {
        engine.detachViews()
    }

    fun togglePlayPause() {
        engine.togglePlayPause()
        scheduleHudAutoHide()
    }

    fun play() {
        engine.play()
        scheduleHudAutoHide()
    }

    fun pause() {
        engine.pause()
        cancelHudAutoHide()
        internalState.update { it.copy(hudVisible = true) }
    }

    fun toggleHud() {
        val state = internalState.value
        if (state.isLocked) {
            revealLockBadgeBriefly()
            return
        }
        val next = !state.hudVisible
        internalState.update {
            it.copy(
                hudVisible = next,
                speedMenuExpanded = if (next) it.speedMenuExpanded else false,
            )
        }
        if (next) scheduleHudAutoHide() else cancelHudAutoHide()
    }

    fun toggleSpeedMenu() {
        internalState.update {
            it.copy(
                hudVisible = true,
                speedMenuExpanded = !it.speedMenuExpanded,
            )
        }
        if (internalState.value.speedMenuExpanded) {
            cancelHudAutoHide()
        } else {
            scheduleHudAutoHide()
        }
    }

    fun setPlaybackSpeed(rate: Float, persistToFolder: Boolean = true) {
        val rounded = ((rate * 20f).roundToInt() / 20f).coerceIn(0.25f, 4.0f)
        engine.setSpeed(rounded)
        if (persistToFolder) {
            saveFolderPreference { copy(playbackSpeed = rounded) }
        }
        scheduleHudAutoHide()
    }

    fun nudgeSpeed(delta: Float) {
        val current = engine.state.value.playbackSpeed
        setPlaybackSpeed(current + delta)
    }

    // --- Hold-for-2x with Horizontal Slide-to-Adjust ---
    fun startHoldSpeed(): Float {
        val state = uiState.value
        if (state.isLocked || !state.settings.holdFor2xEnabled) return state.engine.playbackSpeed
        preHoldSpeed = state.engine.playbackSpeed
        val target = state.settings.holdSpeedDefault.coerceIn(1.5f, 3.0f)
        engine.setSpeed(target, debounceMs = 0L)
        cancelHudAutoHide()
        internalState.update {
            it.copy(
                hudVisible = false,
                isHoldSpeedActive = true,
                holdSpeedRate = target,
                speedMenuExpanded = false,
            )
        }
        return target
    }

    fun updateHoldSpeedFromSlide(accumulatedDxPx: Float, containerWidthPx: Float): Float {
        val prev = internalState.value.holdSpeedRate
        val base = uiState.value.settings.holdSpeedDefault.coerceIn(1.5f, 3.0f)
        val next = PlayerGestureMath.quantizeHoldSpeed(
            baseRate = base,
            accumulatedDxPx = accumulatedDxPx,
            containerWidthPx = containerWidthPx,
            currentRate = prev,
        )
        if (next != prev) {
            internalState.update { it.copy(holdSpeedRate = next) }
            engine.setSpeed(next, debounceMs = 75L)
        }
        return next
    }

    fun endHoldSpeed() {
        if (!internalState.value.isHoldSpeedActive) return
        engine.setSpeed(preHoldSpeed, debounceMs = 0L)
        internalState.update { it.copy(isHoldSpeedActive = false) }
        scheduleHudAutoHide()
    }

    // --- Double-Tap Play/Pause & Stacked Seek ---
    fun triggerDoubleTapPlayPause() {
        if (internalState.value.isLocked) return
        val willPlay = !engine.state.value.isPlaying
        engine.togglePlayPause()
        if (internalState.value.hudVisible) {
            if (willPlay) scheduleHudAutoHide() else cancelHudAutoHide()
        }
        doubleTapAccumSeconds = 0
        doubleTapLastForward = null
        internalState.update {
            it.copy(
                doubleTapFeedback = DoubleTapFeedback(
                    kind = if (willPlay) DoubleTapFeedbackKind.PLAY else DoubleTapFeedbackKind.PAUSE,
                    accumulatedSeconds = 0,
                    nonce = System.nanoTime(),
                ),
            )
        }
        doubleTapClearJob?.cancel()
        doubleTapClearJob = viewModelScope.launch {
            delay(650L)
            internalState.update { it.copy(doubleTapFeedback = null) }
        }
    }

    fun triggerDoubleTapSeek(isForward: Boolean) {
        val stepSec = uiState.value.settings.doubleTapSeekSeconds.coerceIn(5, 30)
        if (doubleTapLastForward == isForward && doubleTapClearJob?.isActive == true) {
            doubleTapAccumSeconds += stepSec
        } else {
            doubleTapAccumSeconds = stepSec
        }
        doubleTapLastForward = isForward

        val deltaMs = (if (isForward) stepSec else -stepSec) * 1000L
        engine.seekBy(deltaMs, fast = true)

        internalState.update {
            it.copy(
                doubleTapFeedback = DoubleTapFeedback(
                    kind = if (isForward) DoubleTapFeedbackKind.SEEK_FORWARD else DoubleTapFeedbackKind.SEEK_BACKWARD,
                    accumulatedSeconds = doubleTapAccumSeconds,
                    nonce = System.nanoTime(),
                ),
            )
        }

        doubleTapClearJob?.cancel()
        doubleTapClearJob = viewModelScope.launch {
            delay(750L)
            doubleTapAccumSeconds = 0
            doubleTapLastForward = null
            internalState.update { it.copy(doubleTapFeedback = null) }
        }
    }

    // --- Horizontal Swipe Scrub + Live Thumbnail Preview Box ---
    fun beginScrub() {
        val currentMs = engine.state.value.positionMs
        // Prepare scrub frame decoder lazily only when the user actually scrubs (saves RAM & battery)
        val uri = activeMediaUri
        if (uri != null && lastPreparedScrubUri != uri.toString()) {
            lastPreparedScrubUri = uri.toString()
            scrubExtractor.prepare(uri)
        }
        cancelHudAutoHide()
        internalState.update {
            it.copy(
                isScrubbing = true,
                scrubPositionMs = currentMs,
                scrubDeltaMs = 0L,
            )
        }
        requestScrubThumbnail(currentMs)
    }

    fun updateScrubByDelta(deltaDxPx: Float, containerWidthPx: Float) {
        val duration = engine.state.value.durationMs
        if (duration <= 0L) return
        val fullSweepMs = duration.coerceAtMost(180_000L).coerceAtLeast(30_000L)
        val ratio = deltaDxPx / containerWidthPx.coerceAtLeast(300f)
        val deltaMs = (ratio * fullSweepMs).toLong()
        val currentTarget = (internalState.value.scrubPositionMs + deltaMs).coerceIn(0L, duration)
        val totalDelta = currentTarget - engine.state.value.positionMs

        internalState.update {
            it.copy(
                scrubPositionMs = currentTarget,
                scrubDeltaMs = totalDelta,
                seekbarPreviewFraction = (currentTarget.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
            )
        }
        requestScrubThumbnail(currentTarget)
    }

    fun updateScrubAbsolute(targetMs: Long, fraction: Float?) {
        val duration = engine.state.value.durationMs.coerceAtLeast(1L)
        val clamped = targetMs.coerceIn(0L, duration)
        if (!internalState.value.isScrubbing) {
            beginScrub()
        }
        internalState.update {
            it.copy(
                scrubPositionMs = clamped,
                scrubDeltaMs = clamped - engine.state.value.positionMs,
                seekbarPreviewFraction = fraction ?: (clamped.toFloat() / duration.toFloat()),
            )
        }
        requestScrubThumbnail(clamped)
    }

    fun commitScrub() {
        if (!internalState.value.isScrubbing) return
        val target = internalState.value.scrubPositionMs
        engine.seekTo(target, fast = false)
        internalState.update {
            it.copy(
                isScrubbing = false,
                scrubDeltaMs = 0L,
                seekbarPreviewFraction = null,
            )
        }
        scheduleHudAutoHide()
    }

    private fun requestScrubThumbnail(positionMs: Long) {
        if (scrubFrameJob?.isActive == true) return
        scrubFrameJob = viewModelScope.launch {
            val frame = scrubExtractor.getFrameForPosition(positionMs)
            internalState.update { it.copy(scrubThumbnail = frame) }
        }
    }

    // --- Quick Skip, Chapters, A-B Loop & Frame Step ---
    fun quickSkipForward() {
        val skipSec = uiState.value.settings.quickSkipSeconds.coerceIn(10, 300)
        engine.seekBy(skipSec * 1000L, fast = true)
        showToast("+${skipSec}S SKIPPED")
        scheduleHudAutoHide()
    }

    fun stepFrame(forward: Boolean) {
        cancelHudAutoHide()
        engine.stepFrame(forward)
    }

    fun selectChapter(chapterIndex: Int) {
        engine.selectChapter(chapterIndex)
        val ch = engine.state.value.chapters.getOrNull(chapterIndex)
        if (ch != null) showToast("CHAPTER: ${ch.name}")
        closeSheet()
    }

    fun cycleAbLoop() {
        val pos = engine.state.value.positionMs.coerceAtLeast(0L)
        val cur = internalState.value.abLoop
        val next = when {
            cur.pointAMs == null -> {
                showToast("A POINT SET")
                AbLoopState(pointAMs = pos, pointBMs = null, enabled = false)
            }
            cur.pointBMs == null -> {
                val b = maxOf(pos, cur.pointAMs + 500L)
                showToast("A-B LOOP ACTIVE")
                AbLoopState(pointAMs = cur.pointAMs, pointBMs = b, enabled = true)
            }
            else -> {
                showToast("A-B LOOP CLEARED")
                AbLoopState()
            }
        }
        internalState.update { it.copy(abLoop = next) }
        scheduleHudAutoHide()
    }

    fun clearAbLoop() {
        internalState.update { it.copy(abLoop = AbLoopState()) }
        showToast("A-B LOOP CLEARED")
    }

    // --- Voice Boost / Night Mode & Equalizer ---
    fun toggleVoiceBoost() {
        val next = !internalState.value.voiceBoostEnabled
        internalState.update { it.copy(voiceBoostEnabled = next) }
        engine.setVoiceBoostPreset(next)
        saveFolderPreference { copy(voiceBoostEnabled = next) }
        showToast(if (next) "VOICE BOOST // NIGHT MODE ON" else "VOICE BOOST OFF")
    }

    fun selectEqualizerPreset(presetIndex: Int?) {
        internalState.update { it.copy(voiceBoostEnabled = false) }
        engine.applyEqualizerPreset(presetIndex)
        saveFolderPreference { copy(voiceBoostEnabled = false) }
    }

    // --- Upgraded Subtitle Workflow (Live Drag, Resize, Millisecond Sync, Dual Sub, Online Download) ---
    fun adjustSubtitleYOffset(deltaFraction: Float) {
        val updated = (internalState.value.subtitleConfig.yOffsetFraction + deltaFraction)
            .coerceIn(0.03f, 0.78f)
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(yOffsetFraction = updated))
        }
        saveFolderPreference { copy(subtitleYOffset = updated) }
    }

    fun setSubtitleScale(scale: Float) {
        val clamped = scale.coerceIn(0.6f, 2.2f)
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(fontScale = clamped))
        }
        saveFolderPreference { copy(subtitleScale = clamped) }
    }

    fun setPrimaryOverlayEnabled(enabled: Boolean) {
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(primaryOverlayEnabled = enabled))
        }
        if (enabled && internalState.value.primarySubCues.isNotEmpty()) {
            engine.setSubtitleTrackVisible(false)
        } else if (!enabled) {
            engine.setSubtitleTrackVisible(true)
        }
    }

    fun toggleDualSubtitles() {
        val next = !internalState.value.subtitleConfig.dualSubEnabled
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(dualSubEnabled = next))
        }
        showToast(if (next) "DUAL SUBTITLES ON" else "DUAL SUBTITLES OFF")
    }

    fun setLiveSubSyncBarVisible(visible: Boolean) {
        internalState.update {
            it.copy(
                showLiveSubSyncBar = visible,
                activeSheet = if (visible) PlayerSheet.NONE else it.activeSheet,
            )
        }
        if (visible) cancelHudAutoHide() else scheduleHudAutoHide()
    }

    fun adjustSubtitleDelay(deltaMs: Long, reset: Boolean = false) {
        val nextDelay = if (reset) 0L else (internalState.value.subtitleConfig.primaryDelayMs + deltaMs)
            .coerceIn(-30_000L, 30_000L)
        engine.setSubtitleDelayMs(nextDelay)
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(primaryDelayMs = nextDelay))
        }
        saveFolderPreference { copy(subtitleDelayMs = nextDelay) }
    }

    fun adjustAudioDelay(deltaMs: Long, reset: Boolean = false) {
        val cur = engine.state.value.audioDelayMs
        val nextDelay = if (reset) 0L else (cur + deltaMs).coerceIn(-10_000L, 10_000L)
        engine.setAudioDelayMs(nextDelay)
    }

    fun loadExternalSubtitleUri(uri: Uri, isSecondary: Boolean) {
        val mediaUri = internalState.value.mediaUri
        if (mediaUri.isBlank()) return
        viewModelScope.launch {
            val res = openSubtitlesRepository.loadSubtitleFromUri(
                subUri = uri,
                mediaUri = mediaUri,
                isSecondary = isSecondary,
            )
            res.onSuccess { loaded ->
                if (!isSecondary) {
                    val useOverlay = loaded.cues.isNotEmpty()
                    if (!useOverlay) {
                        engine.addExternalSubtitle(loaded.uri, selectImmediately = true)
                    } else {
                        engine.addExternalSubtitle(loaded.uri, selectImmediately = false)
                        engine.setSubtitleTrackVisible(false)
                    }
                    internalState.update {
                        it.copy(
                            primarySubCues = loaded.cues,
                            primarySubName = loaded.displayName,
                            subtitleConfig = it.subtitleConfig.copy(primaryOverlayEnabled = useOverlay),
                        )
                    }
                } else {
                    internalState.update {
                        it.copy(
                            secondarySubCues = loaded.cues,
                            secondarySubName = loaded.displayName,
                            subtitleConfig = it.subtitleConfig.copy(dualSubEnabled = true),
                        )
                    }
                }
                showToast("LOADED SUB: ${loaded.displayName}")
            }.onFailure { err ->
                showToast(err.message ?: "Failed to load subtitle")
            }
        }
    }

    fun updateOnlineSubQuery(query: String) {
        internalState.update { it.copy(onlineSearchQuery = query) }
    }

    fun updateOnlineSubLang(lang: String) {
        internalState.update { it.copy(onlineSearchLanguage = lang) }
    }

    fun searchOnlineSubtitles() {
        val query = internalState.value.onlineSearchQuery
        val lang = internalState.value.onlineSearchLanguage
        viewModelScope.launch {
            internalState.update { it.copy(isSearchingOnlineSubs = true, onlineSubError = null) }
            val result = openSubtitlesRepository.searchSubtitles(query, lang)
            result.onSuccess { items ->
                internalState.update {
                    it.copy(
                        isSearchingOnlineSubs = false,
                        onlineSubResults = items,
                        onlineSubError = if (items.isEmpty()) "No subtitles found for \"$query\" ($lang)." else null,
                    )
                }
            }.onFailure { err ->
                internalState.update {
                    it.copy(
                        isSearchingOnlineSubs = false,
                        onlineSubError = err.message ?: "Search failed",
                    )
                }
            }
        }
    }

    fun downloadOnlineSubtitle(item: OpenSubtitleResult, asSecondary: Boolean) {
        val mediaUri = internalState.value.mediaUri
        if (mediaUri.isBlank()) return
        viewModelScope.launch {
            internalState.update { it.copy(downloadingSubFileId = item.fileId, onlineSubError = null) }
            val res = openSubtitlesRepository.downloadSubtitle(item, mediaUri, asSecondary)
            res.onSuccess { loaded ->
                if (!asSecondary) {
                    val useOverlay = loaded.cues.isNotEmpty()
                    if (!useOverlay) {
                        engine.addExternalSubtitle(loaded.uri, selectImmediately = true)
                    } else {
                        engine.setSubtitleTrackVisible(false)
                    }
                    internalState.update {
                        it.copy(
                            downloadingSubFileId = null,
                            primarySubCues = loaded.cues,
                            primarySubName = loaded.displayName,
                            subtitleConfig = it.subtitleConfig.copy(primaryOverlayEnabled = useOverlay),
                        )
                    }
                } else {
                    internalState.update {
                        it.copy(
                            downloadingSubFileId = null,
                            secondarySubCues = loaded.cues,
                            secondarySubName = loaded.displayName,
                            subtitleConfig = it.subtitleConfig.copy(dualSubEnabled = true),
                        )
                    }
                }
                showToast("SUBTITLE READY: ${loaded.displayName}")
            }.onFailure { err ->
                internalState.update {
                    it.copy(
                        downloadingSubFileId = null,
                        onlineSubError = err.message ?: "Download failed",
                    )
                }
            }
        }
    }

    // --- Pinch-to-Zoom & Pan + Aspect Mode ---
    fun applyPinchZoomAndPan(zoomFactor: Float, panDx: Float, panDy: Float) {
        if (!uiState.value.settings.pinchZoomEnabled || internalState.value.isLocked) return
        val currentZoom = internalState.value.zoomScale
        val nextZoom = (currentZoom * zoomFactor).coerceIn(1.0f, 4.0f)
        val maxPan = ((nextZoom - 1f) * 650f).coerceAtLeast(0f)
        val nextPanX = if (nextZoom <= 1.02f) 0f else (internalState.value.panX + panDx).coerceIn(-maxPan, maxPan)
        val nextPanY = if (nextZoom <= 1.02f) 0f else (internalState.value.panY + panDy).coerceIn(-maxPan, maxPan)

        if (nextZoom > 1.02f && engine.state.value.aspectMode != AspectMode.FREE_ZOOM) {
            engine.setAspectMode(AspectMode.FREE_ZOOM)
        } else if (nextZoom <= 1.02f && engine.state.value.aspectMode == AspectMode.FREE_ZOOM) {
            engine.setAspectMode(AspectMode.FIT)
        }

        internalState.update {
            it.copy(
                zoomScale = nextZoom,
                panX = nextPanX,
                panY = nextPanY,
                showZoomBadge = true,
            )
        }
        saveFolderPreference { copy(zoomScale = nextZoom) }
        zoomBadgeHideJob?.cancel()
        zoomBadgeHideJob = viewModelScope.launch {
            delay(1400L)
            internalState.update { it.copy(showZoomBadge = false) }
        }
    }

    fun cycleAspectMode() {
        val modes = listOf(AspectMode.FIT, AspectMode.FILL, AspectMode.CROP_16_9, AspectMode.CROP_4_3, AspectMode.ORIGINAL)
        val cur = engine.state.value.aspectMode
        val idx = modes.indexOf(cur)
        val next = modes[(idx + 1) % modes.size]
        engine.setAspectMode(next)
        internalState.update {
            it.copy(
                zoomScale = 1.0f,
                panX = 0f,
                panY = 0f,
                showZoomBadge = true,
            )
        }
        saveFolderPreference { copy(aspectModeCode = next.code, zoomScale = 1.0f) }
        zoomBadgeHideJob?.cancel()
        zoomBadgeHideJob = viewModelScope.launch {
            delay(1400L)
            internalState.update { it.copy(showZoomBadge = false) }
        }
        scheduleHudAutoHide()
    }

    fun resetZoom() {
        engine.setAspectMode(AspectMode.FIT)
        internalState.update {
            it.copy(
                zoomScale = 1.0f,
                panX = 0f,
                panY = 0f,
                showZoomBadge = false,
            )
        }
        saveFolderPreference { copy(aspectModeCode = AspectMode.FIT.code, zoomScale = 1.0f) }
    }

    // --- Left Edge Brightness (-0.80 Extra Dim .. 1.0 max) ---
    fun adjustBrightnessByDelta(deltaFraction: Float) {
        if (!uiState.value.settings.edgeGesturesEnabled) return
        val next = (internalState.value.brightnessLevel + deltaFraction).coerceIn(-0.80f, 1.0f)
        internalState.update {
            it.copy(
                brightnessLevel = next,
                showBrightnessMeter = true,
                showVolumeMeter = false,
            )
        }
        scheduleEdgeMeterHide()
    }

    // --- Right Edge Volume (True 1% precision + Volume Lock + Optional >100% Boost) ---
    fun setExactVolumePercent(targetPercent: Int, showMeter: Boolean = true) {
        val maxAllowed = if (uiState.value.settings.volumeBoostAllowed) 200 else 100
        val next = targetPercent.coerceIn(0, maxAllowed)
        val maxStream = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        if (next == 0) {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            lastAppliedStreamVol = 0
            engine.setEngineVolume(100)
        } else if (next <= 100) {
            // Ceiling hardware notch + fine LibVLC sub-step trim gives real 1% volume accuracy (e.g. exact 30%)
            val ceilStream = kotlin.math.ceil((next / 100.0) * maxStream).toInt().coerceIn(1, maxStream)
            val hwPct = (ceilStream * 100.0) / maxStream
            val trimVol = ((next / hwPct) * 100.0).roundToInt().coerceIn(0, 100)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, ceilStream, 0)
            lastAppliedStreamVol = ceilStream
            engine.setEngineVolume(trimVol)
        } else {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxStream, 0)
            lastAppliedStreamVol = maxStream
            engine.setEngineVolume(next)
        }
        internalState.update {
            it.copy(
                volumePercent = next,
                showVolumeMeter = if (showMeter) true else it.showVolumeMeter,
                showBrightnessMeter = if (showMeter) false else it.showBrightnessMeter,
            )
        }
        if (showMeter) scheduleEdgeMeterHide()
    }

    fun adjustVolumeByDelta(deltaPercent: Float) {
        val settings = uiState.value.settings
        if (!settings.edgeGesturesEnabled) return
        if (settings.volumeGestureLocked) {
            internalState.update { it.copy(showVolumeMeter = true, showBrightnessMeter = false) }
            scheduleEdgeMeterHide()
            return
        }
        volumeFracAccum += deltaPercent
        val wholeStep = volumeFracAccum.toInt()
        if (wholeStep == 0) return
        volumeFracAccum -= wholeStep
        setExactVolumePercent(internalState.value.volumePercent + wholeStep, showMeter = true)
    }

    fun nudgeVolumePercent(delta: Int) {
        volumeFracAccum = 0f
        setExactVolumePercent(internalState.value.volumePercent + delta, showMeter = true)
    }

    fun toggleVolumeGestureLock() {
        viewModelScope.launch {
            val next = !settingsRepository.settings.first().volumeGestureLocked
            settingsRepository.setVolumeGestureLocked(next)
            showToast(if (next) "VOLUME SWIPE LOCKED" else "VOLUME SWIPE UNLOCKED")
        }
    }

    private fun scheduleEdgeMeterHide() {
        edgeMeterHideJob?.cancel()
        edgeMeterHideJob = viewModelScope.launch {
            delay(1000L)
            internalState.update {
                it.copy(
                    showBrightnessMeter = false,
                    showVolumeMeter = false,
                )
            }
        }
    }

    // --- Smart Lock / Rotation / Sheets / Decoder ---
    fun lockScreen() {
        cancelHudAutoHide()
        internalState.update {
            it.copy(
                isLocked = true,
                hudVisible = false,
                speedMenuExpanded = false,
                activeSheet = PlayerSheet.NONE,
                showLiveSubSyncBar = false,
                lockBadgeVisible = true,
            )
        }
        scheduleLockBadgeHide()
    }

    fun unlockScreen() {
        lockBadgeHideJob?.cancel()
        internalState.update {
            it.copy(
                isLocked = false,
                lockBadgeVisible = false,
                hudVisible = true,
            )
        }
        scheduleHudAutoHide()
    }

    private fun revealLockBadgeBriefly() {
        internalState.update { it.copy(lockBadgeVisible = true) }
        scheduleLockBadgeHide()
    }

    private fun scheduleLockBadgeHide() {
        lockBadgeHideJob?.cancel()
        lockBadgeHideJob = viewModelScope.launch {
            delay(2500L)
            internalState.update { it.copy(lockBadgeVisible = false) }
        }
    }

    fun toggleOrientation() {
        internalState.update { it.copy(isLandscapeLocked = !it.isLandscapeLocked) }
        scheduleHudAutoHide()
    }

    fun openSheet(sheet: PlayerSheet) {
        cancelHudAutoHide()
        internalState.update {
            it.copy(
                activeSheet = sheet,
                showEpisodeDrawer = false,
                speedMenuExpanded = false,
            )
        }
    }

    fun toggleEpisodeDrawer() {
        val next = !internalState.value.showEpisodeDrawer
        internalState.update {
            it.copy(
                showEpisodeDrawer = next,
                activeSheet = PlayerSheet.NONE,
                speedMenuExpanded = false,
                hudVisible = true,
            )
        }
        if (next) cancelHudAutoHide() else scheduleHudAutoHide()
    }

    fun closeEpisodeDrawer() {
        internalState.update { it.copy(showEpisodeDrawer = false) }
        scheduleHudAutoHide()
    }

    fun switchToQueueIndex(index: Int) {
        val curUri = internalState.value.mediaUri
        if (curUri.isNotBlank()) {
            persistWatchProgress()
        }
        upNextCountdownJob?.cancel()
        val nextItem = playbackQueueManager.setCurrentIndex(index) ?: return
        val audioMode = nextItem.isAudioOnly || internalState.value.audioOnlyMode
        val startMs = if (nextItem.isWatched) 0L else nextItem.resumePositionMs
        (appContext.applicationContext as? BrutalVlcApp)?.container?.soundEngine?.play(NeoSound.TAP)
        startPlayback(
            uri = Uri.parse(nextItem.uri),
            title = nextItem.title,
            folderPath = nextItem.folderPath,
            explicitStartMs = startMs,
            audioOnly = audioMode,
        )
    }

    fun playNextEpisode(): Boolean {
        val queueState = playbackQueueManager.state.value
        val nextIdx = queueState.currentIndex + 1
        if (queueState.nextItem == null || nextIdx !in queueState.items.indices) return false
        switchToQueueIndex(nextIdx)
        return true
    }

    fun playPreviousEpisode(): Boolean {
        val queueState = playbackQueueManager.state.value
        val prevIdx = queueState.currentIndex - 1
        if (queueState.previousItem == null || prevIdx !in queueState.items.indices) return false
        switchToQueueIndex(prevIdx)
        return true
    }

    fun cancelUpNextPrompt() {
        upNextCountdownJob?.cancel()
        upNextCountdownJob = null
        internalState.update {
            it.copy(
                upNextCountdownSec = null,
                endedNextPromptVisible = false,
            )
        }
        scheduleHudAutoHide()
    }

    fun replayCurrentFromStart() {
        cancelUpNextPrompt()
        val uri = internalState.value.mediaUri
        if (uri.isNotBlank()) {
            playbackQueueManager.syncItemState(uri, 0L, isWatched = false)
        }
        engine.seekTo(0L, fast = false)
        if (!engine.state.value.isPlaying) {
            engine.togglePlayPause()
        }
        scheduleHudAutoHide()
    }

    fun toggleAutoPlayNextEpisode() {
        viewModelScope.launch {
            val next = !settingsRepository.settings.first().autoPlayNextInFolder
            settingsRepository.setAutoPlayNextInFolder(next)
            showToast(if (next) "Autoplay next episode: ON" else "Autoplay next episode: OFF")
        }
    }

    private fun onPlaybackCompleted() {
        persistWatchProgress(forceCompleted = true)
        val nextItem = playbackQueueManager.state.value.nextItem
        if (nextItem == null) {
            // Directly close back to Library instead of leaving a blank black screen
            internalState.update { it.copy(shouldCloseOnComplete = true) }
            return
        }
        viewModelScope.launch {
            val autoplay = settingsRepository.settings.first().autoPlayNextInFolder
            if (autoplay) {
                upNextCountdownJob?.cancel()
                cancelHudAutoHide()
                upNextCountdownJob = viewModelScope.launch {
                    for (sec in 4 downTo 1) {
                        internalState.update {
                            it.copy(
                                upNextCountdownSec = sec,
                                endedNextPromptVisible = false,
                                hudVisible = true,
                            )
                        }
                        delay(1_000L)
                    }
                    internalState.update { it.copy(upNextCountdownSec = null) }
                    playNextEpisode()
                }
            } else {
                cancelHudAutoHide()
                internalState.update {
                    it.copy(
                        upNextCountdownSec = null,
                        endedNextPromptVisible = true,
                        hudVisible = true,
                    )
                }
            }
        }
    }

    fun closeSheet() {
        internalState.update { it.copy(activeSheet = PlayerSheet.NONE) }
        scheduleHudAutoHide()
    }

    fun switchDecoder(mode: DecoderMode) {
        val settings = uiState.value.settings
        engine.reloadWithDecoder(
            decoderMode = mode,
            networkCachingMs = settings.networkCachingMs,
            smbForceV1 = settings.smbForceV1,
        )
        saveFolderPreference { copy(decoderModeCode = mode.code) }
        showToast("DECODER: ${mode.label}")
    }

    fun selectAudioTrack(id: Int) {
        engine.selectAudioTrack(id)
        if (id >= 0) {
            saveFolderPreference { copy(preferredAudioTrackId = id) }
        }
    }

    fun selectSubtitleTrack(id: Int) {
        internalState.update {
            it.copy(subtitleConfig = it.subtitleConfig.copy(primaryOverlayEnabled = false))
        }
        engine.selectSubtitleTrack(id)
        saveFolderPreference { copy(preferredSubtitleTrackId = id, subtitlesEnabled = id >= 0) }
    }

    fun toggleAudioOnly() {
        val nextAudioOnly = !internalState.value.audioOnlyMode
        val uriStr = internalState.value.mediaUri
        if (uriStr.isNotBlank()) {
            val pos = engine.state.value.positionMs
            val settings = uiState.value.settings
            internalState.update { it.copy(audioOnlyMode = nextAudioOnly) }
            engine.loadMedia(
                uri = Uri.parse(uriStr),
                decoderMode = engine.state.value.decoderMode,
                networkCachingMs = settings.networkCachingMs,
                smbForceV1 = settings.smbForceV1,
                startPositionMs = pos,
                audioOnly = nextAudioOnly,
            )
            if (nextAudioOnly) {
                PlaybackService.startAudioService(
                    context = appContext,
                    title = internalState.value.title,
                    uri = uriStr,
                    folderPath = internalState.value.folderPath,
                )
                showToast("BACKGROUND AUDIO ACTIVE")
            } else {
                PlaybackService.stopAudioService(appContext)
                showToast("VIDEO RESTORED")
            }
        }
    }

    fun takeFullResScreenshot() {
        val tex = engine.findVideoTextureView()
        val surface = if (tex == null) engine.findVideoSurfaceView() else null
        if (tex == null && surface == null) {
            showToast("NO VIDEO FRAME TO CAPTURE")
            return
        }
        val info = engine.state.value.videoInfo
        val titleHint = internalState.value.title
        viewModelScope.launch {
            val res = if (tex != null) {
                captureManager.captureTextureScreenshot(
                    textureView = tex,
                    titleHint = titleHint,
                    targetWidth = info.width,
                    targetHeight = info.height,
                )
            } else {
                captureManager.captureScreenshot(
                    surfaceView = surface!!,
                    titleHint = titleHint,
                    targetWidth = info.width,
                    targetHeight = info.height,
                )
            }
            res.onSuccess { captured ->
                (appContext.applicationContext as? BrutalVlcApp)?.container?.soundEngine?.play(NeoSound.POSITIVE)
                showToast("SHOT SAVED: ${captured.displayName}")
            }.onFailure { err ->
                (appContext.applicationContext as? BrutalVlcApp)?.container?.soundEngine?.play(NeoSound.SOFT_DOWN)
                showToast(err.message ?: "Screenshot failed")
            }
        }
    }

    fun openQuickTrimSheet() {
        val pos = engine.state.value.positionMs.coerceAtLeast(0L)
        val dur = engine.state.value.durationMs.coerceAtLeast(pos + 5_000L)
        val defaultStart = (pos - 10_000L).coerceAtLeast(0L)
        val defaultEnd = minOf(dur, (defaultStart + 15_000L).coerceAtLeast(pos))
        internalState.update {
            it.copy(
                trimStartMs = defaultStart,
                trimEndMs = defaultEnd,
                activeSheet = PlayerSheet.QUICK_TRIM,
                speedMenuExpanded = false,
            )
        }
        cancelHudAutoHide()
    }

    fun markTrimStartAtCurrent() {
        val pos = engine.state.value.positionMs.coerceAtLeast(0L)
        internalState.update { st ->
            val end = maxOf(st.trimEndMs, pos + 1_000L)
            st.copy(trimStartMs = pos, trimEndMs = end)
        }
    }

    fun markTrimEndAtCurrent() {
        val pos = engine.state.value.positionMs.coerceAtLeast(1_000L)
        internalState.update { st ->
            val start = minOf(st.trimStartMs, (pos - 1_000L).coerceAtLeast(0L))
            st.copy(trimStartMs = start, trimEndMs = pos)
        }
    }

    fun exportLosslessQuickTrim() {
        val st = internalState.value
        val uriStr = st.mediaUri
        if (uriStr.isBlank() || st.isExportingTrim) return
        viewModelScope.launch {
            internalState.update { it.copy(isExportingTrim = true) }
            val res = captureManager.trimClipLossless(
                sourceUri = Uri.parse(uriStr),
                titleHint = st.title,
                startMs = st.trimStartMs,
                endMs = st.trimEndMs,
            )
            internalState.update {
                it.copy(
                    isExportingTrim = false,
                    activeSheet = PlayerSheet.NONE,
                )
            }
            res.onSuccess { exported ->
                (appContext.applicationContext as? BrutalVlcApp)?.container?.soundEngine?.play(NeoSound.POSITIVE)
                showToast("CLIP EXPORTED: ${exported.displayName}")
            }.onFailure { err ->
                (appContext.applicationContext as? BrutalVlcApp)?.container?.soundEngine?.play(NeoSound.SOFT_DOWN)
                showToast(err.message ?: "Trim export failed")
            }
            scheduleHudAutoHide()
        }
    }

    fun showToast(message: String) {
        internalState.update { it.copy(toastBanner = message) }
        toastClearJob?.cancel()
        toastClearJob = viewModelScope.launch {
            delay(2_200L)
            internalState.update { it.copy(toastBanner = null) }
        }
    }

    fun persistWatchProgress(forceCompleted: Boolean = false) {
        // Read live backing flows directly instead of WhileSubscribed uiState (which goes stale when idle in background)
        val st = internalState.value
        val eng = engine.state.value
        val uri = st.mediaUri
        if (uri.isBlank()) return
        val duration = eng.durationMs
        val rawPos = maxOf(eng.positionMs, engine.pollCurrentPositionMs())
        // Do not overwrite saved progress with empty 0/0 state after engine.stop() unless explicitly ended.
        if (!forceCompleted && duration <= 0L && rawPos <= 0L) return
        val finishedNow = forceCompleted ||
            eng.hasEnded ||
            (duration > 10_000L && rawPos >= (duration * 0.92f).toLong())
        val posToSave = if (finishedNow) 0L else rawPos
        val resTag = when {
            eng.videoInfo.height >= 2160 -> "4K"
            eng.videoInfo.height >= 1080 -> "1080P"
            eng.videoInfo.height >= 720 -> "720P"
            eng.videoInfo.height > 0 -> "${eng.videoInfo.height}P"
            else -> null
        }
        val titleSnapshot = st.title
        val folderSnapshot = st.folderPath
        val codecSnapshot = eng.videoInfo.codec.takeIf { it.isNotBlank() }
        val isNetworkSnapshot = st.isNetwork
        val nowMs = System.currentTimeMillis()
        val persistScope = (appContext.applicationContext as? BrutalVlcApp)?.appIoScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        persistScope.launch {
            val existing = watchHistoryDao.getByUri(uri)
            val nextWatched = when {
                finishedNow -> true
                rawPos > 3_000L -> false
                else -> existing?.isWatched ?: false
            }
            watchHistoryDao.upsert(
                WatchHistoryEntity(
                    uri = uri,
                    title = titleSnapshot,
                    folderPath = folderSnapshot,
                    positionMs = posToSave,
                    durationMs = duration.coerceAtLeast(existing?.durationMs ?: 0L),
                    lastPlayedAtMs = nowMs,
                    resolutionTag = resTag ?: existing?.resolutionTag,
                    codecTag = codecSnapshot ?: existing?.codecTag,
                    isNetwork = isNetworkSnapshot,
                    isWatched = nextWatched,
                ),
            )
            playbackQueueManager.syncItemState(uri, posToSave, nextWatched)
        }
    }

    private fun saveFolderPreference(transform: FolderPreferenceEntity.() -> FolderPreferenceEntity) {
        val folderPath = internalState.value.folderPath
        if (folderPath.isBlank()) return
        val persistScope = (appContext.applicationContext as? BrutalVlcApp)?.appIoScope
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        persistScope.launch {
            val existing = folderPreferenceDao.getForFolder(folderPath)
                ?: FolderPreferenceEntity(folderPath = folderPath)
            val updated = existing.transform().copy(updatedAtMs = System.currentTimeMillis())
            folderPreferenceDao.upsert(updated)
        }
    }

    fun scheduleHudAutoHide() {
        hudAutoHideJob?.cancel()
        val st = internalState.value
        if (!st.hudVisible || st.speedMenuExpanded || st.activeSheet != PlayerSheet.NONE ||
            st.showEpisodeDrawer || st.upNextCountdownSec != null || st.endedNextPromptVisible ||
            st.isScrubbing || st.isHoldSpeedActive || st.showLiveSubSyncBar
        ) {
            return
        }
        hudAutoHideJob = viewModelScope.launch {
            delay(2_800L)
            if (engine.state.value.isPlaying &&
                !internalState.value.speedMenuExpanded &&
                internalState.value.activeSheet == PlayerSheet.NONE &&
                !internalState.value.showEpisodeDrawer &&
                internalState.value.upNextCountdownSec == null &&
                !internalState.value.endedNextPromptVisible &&
                !internalState.value.isScrubbing &&
                !internalState.value.isHoldSpeedActive &&
                !internalState.value.showLiveSubSyncBar
            ) {
                internalState.update { it.copy(hudVisible = false) }
            }
        }
    }

    private fun cancelHudAutoHide() {
        hudAutoHideJob?.cancel()
    }

    override fun onCleared() {
        persistWatchProgress()
        scrubExtractor.release()
        super.onCleared()
    }

    class Factory(
        private val appContext: Context,
        private val engine: LibVlcPlaybackEngine,
        private val watchHistoryDao: WatchHistoryDao,
        private val folderPreferenceDao: FolderPreferenceDao,
        private val openSubtitlesRepository: OpenSubtitlesRepository,
        private val captureManager: MediaCaptureManager,
        private val settingsRepository: SettingsRepository,
        private val localMediaRepository: LocalMediaRepository,
        private val playbackQueueManager: PlaybackQueueManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PlayerViewModel(
                appContext = appContext,
                engine = engine,
                watchHistoryDao = watchHistoryDao,
                folderPreferenceDao = folderPreferenceDao,
                openSubtitlesRepository = openSubtitlesRepository,
                captureManager = captureManager,
                settingsRepository = settingsRepository,
                localMediaRepository = localMediaRepository,
                playbackQueueManager = playbackQueueManager,
            ) as T
        }
    }
}
