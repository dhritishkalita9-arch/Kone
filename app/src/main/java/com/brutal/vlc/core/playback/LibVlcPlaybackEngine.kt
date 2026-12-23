package com.brutal.vlc.core.playback

import android.content.ContentResolver
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.SurfaceView
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import com.brutal.vlc.BuildConfig
import com.brutal.vlc.core.model.AspectMode
import com.brutal.vlc.core.model.ChapterItem
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.EqualizerPresetUi
import com.brutal.vlc.core.model.TrackItem
import com.brutal.vlc.core.model.TrackType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IVLCVout
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToLong

class LibVlcPlaybackEngine(
    private val context: Context,
) : PlaybackEngine {

    private val _state = MutableStateFlow(PlaybackEngineState())
    override val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var attachedLayout: VLCVideoLayout? = null
    private var attachedVideoTexture: TextureView? = null
    private var attachedSubTexture: TextureView? = null
    private var attachedVideoSurface: SurfaceView? = null
    private var attachedSubSurface: SurfaceView? = null
    private var lastWindowWidth: Int = 0
    private var lastWindowHeight: Int = 0
    private var activeSmbV1: Boolean = false
    private val audioSessionId: Int = runCatching {
        (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.generateAudioSessionId() ?: 0
    }.getOrDefault(0)
    private val rateLock = Any()
    private val rateExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "KoneRateThread").apply { isDaemon = true }
    }
    private var pendingRateTask: ScheduledFuture<*>? = null
    @Volatile
    private var targetPlaybackSpeed: Float = 1.0f

    private val newVideoLayoutListener =
        IVLCVout.OnNewVideoLayoutListener { _, width, height, visibleWidth, visibleHeight, sarNum, sarDen ->
            if (width <= 0 || height <= 0) return@OnNewVideoLayoutListener
            val vw = (if (visibleWidth > 0) visibleWidth else width).coerceAtLeast(1)
            val vh = (if (visibleHeight > 0) visibleHeight else height).coerceAtLeast(1)
            val sar = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen.toFloat() else 1f
            val rawDar = (vw.toFloat() * sar) / vh.toFloat()
            val vt = runCatching { mediaPlayer?.currentVideoTrack }.getOrNull()
            val swapped = vt != null && (vt.orientation == 5 || vt.orientation == 6)
            val dar = (if (swapped) 1f / rawDar else rawDar).coerceIn(0.25f, 4.0f)
            _state.update {
                it.copy(
                    videoInfo = it.videoInfo.copy(
                        width = if (swapped) vh else vw,
                        height = if (swapped) vw else vh,
                        displayAspectRatio = dar,
                    ),
                )
            }
        }

    private var activeUri: Uri? = null
    private var activeAudioOnly: Boolean = false
    private var activeNetworkCachingMs: Int = 1500
    private var activePfd: ParcelFileDescriptor? = null
    private var pendingStartSeekMs: Long = 0L
    private var hasTriedSwFallback: Boolean = false

    private val eventListener = MediaPlayer.EventListener { event ->
        val player = mediaPlayer ?: return@EventListener
        when (event.type) {
            MediaPlayer.Event.Opening -> {
                _state.update {
                    it.copy(
                        isBuffering = true,
                        errorMessage = null,
                        hasEnded = false,
                    )
                }
            }

            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                _state.update {
                    it.copy(
                        isBuffering = pct < 100f,
                        bufferingPercent = pct,
                    )
                }
            }

            MediaPlayer.Event.Playing -> {
                if (pendingStartSeekMs > 0L) {
                    val seekTarget = pendingStartSeekMs
                    pendingStartSeekMs = 0L
                    player.setTime(seekTarget, false)
                }
                val desiredRate = targetPlaybackSpeed
                // Avoid re-applying rate on startup when already playing at 1.0x (prevents AudioTrack dropouts)
                if ((abs(desiredRate - 1.0f) > 0.01f) && abs(player.rate - desiredRate) > 0.01f) {
                    scheduleRateApply(desiredRate, 0L)
                }
                refreshMetadataAndTracks(player)
                _state.update {
                    it.copy(
                        isPrepared = true,
                        isPlaying = true,
                        isBuffering = false,
                        hasEnded = false,
                        durationMs = player.length.coerceAtLeast(it.durationMs),
                        positionMs = player.time.coerceAtLeast(0L),
                        isSeekable = player.isSeekable,
                        playbackSpeed = desiredRate,
                    )
                }
            }

            MediaPlayer.Event.Paused -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = player.time.coerceAtLeast(it.positionMs),
                    )
                }
            }

            MediaPlayer.Event.Stopped -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                    )
                }
            }

            MediaPlayer.Event.EndReached -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        hasEnded = true,
                        positionMs = it.durationMs,
                    )
                }
            }

            MediaPlayer.Event.EncounteredError -> {
                val curState = _state.value
                val uri = activeUri
                if (!curState.isPrepared && !hasTriedSwFallback && curState.decoderMode != DecoderMode.SW && uri != null) {
                    hasTriedSwFallback = true
                    loadMedia(
                        uri = uri,
                        decoderMode = DecoderMode.SW,
                        networkCachingMs = activeNetworkCachingMs,
                        smbForceV1 = activeSmbV1,
                        startPositionMs = pendingStartSeekMs.coerceAtLeast(curState.positionMs),
                        audioOnly = activeAudioOnly,
                    )
                } else {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "LibVLC failed to play this stream or file. Try switching decoder to SW.",
                        )
                    }
                }
            }

            MediaPlayer.Event.TimeChanged -> {
                val nowMs = event.timeChanged.coerceAtLeast(0L)
                val chapterIdx = player.chapter
                _state.update {
                    it.copy(
                        positionMs = nowMs,
                        currentChapterIndex = chapterIdx,
                    )
                }
            }

            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged.coerceAtLeast(0L)
                _state.update { it.copy(durationMs = len) }
                refreshMetadataAndTracks(player)
            }

            MediaPlayer.Event.SeekableChanged -> {
                _state.update { it.copy(isSeekable = event.seekable) }
            }

            MediaPlayer.Event.Vout,
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESDeleted,
            MediaPlayer.Event.ESSelected, -> {
                refreshMetadataAndTracks(player)
            }
        }
    }

    private fun ensurePlayer(smbForceV1: Boolean): MediaPlayer {
        val existingPlayer = mediaPlayer
        if (existingPlayer != null && libVlc != null && activeSmbV1 == smbForceV1) {
            return existingPlayer
        }

        detachAndReleaseInternal(clearUri = false)
        activeSmbV1 = smbForceV1

        // Lightweight Android AudioTrack config matching official VLC defaults (no heavy soxr, no custom HAL session ID)
        val options = arrayListOf(
            "--aout=audiotrack",
            "--audio-time-stretch",
            "--avcodec-skiploopfilter", "1",
            "--avcodec-skip-frame", "0",
            "--avcodec-skip-idct", "0",
            "--subsdec-encoding=UTF-8",
        )
        if (smbForceV1) {
            options.add("--smb-force-v1")
        }

        val instance = LibVLC(context, options).apply {
            setUserAgent("KONE", "KONE/${BuildConfig.VERSION_NAME}")
        }
        val player = MediaPlayer(instance).apply {
            setEventListener(eventListener)
            setVideoTitleDisplay(MediaPlayer.Position.Disable, 0)
        }

        libVlc = instance
        mediaPlayer = player

        val presetCount = runCatching { MediaPlayer.Equalizer.getPresetCount() }.getOrDefault(0)
        val presets = (0 until presetCount).mapNotNull { idx ->
            val name = runCatching { MediaPlayer.Equalizer.getPresetName(idx) }.getOrNull()
            if (name.isNullOrBlank()) null else EqualizerPresetUi(idx, name)
        }
        _state.update { it.copy(equalizerPresets = presets) }

        return player
    }

    private fun reattachCurrentViews(player: MediaPlayer) {
        val videoTex = attachedVideoTexture
        val subTex = attachedSubTexture
        if (videoTex != null && subTex != null) {
            runCatching {
                val vout = player.vlcVout
                if (vout.areViewsAttached()) {
                    vout.detachViews()
                }
                vout.setVideoView(videoTex)
                vout.setSubtitlesView(subTex)
                vout.attachViews(newVideoLayoutListener)
                if (lastWindowWidth > 0 && lastWindowHeight > 0) {
                    vout.setWindowSize(lastWindowWidth, lastWindowHeight)
                }
                player.aspectRatio = null
                player.scale = 0f
            }
            return
        }
        val layout = attachedLayout
        if (layout != null) {
            runCatching {
                if (player.vlcVout.areViewsAttached()) {
                    player.detachViews()
                }
                layout.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                player.attachViews(layout, null, false, false)
                applyAspectModeInternal(player, _state.value.aspectMode)
            }
            return
        }
        val surface = attachedVideoSurface
        if (surface != null) {
            runCatching {
                val vout = player.vlcVout
                if (vout.areViewsAttached()) {
                    vout.detachViews()
                }
                vout.setVideoView(surface)
                attachedSubSurface?.let { vout.setSubtitlesView(it) }
                vout.attachViews()
            }
        }
    }

    override fun attachVideoLayout(layout: VLCVideoLayout) {
        attachedLayout = layout
        attachedVideoTexture = null
        attachedSubTexture = null
        attachedVideoSurface = null
        attachedSubSurface = null
        val player = mediaPlayer ?: return
        reattachCurrentViews(player)
    }

    override fun attachVideoTextures(videoTexture: TextureView, subtitleTexture: TextureView) {
        attachedLayout = null
        attachedVideoTexture = videoTexture
        attachedSubTexture = subtitleTexture
        attachedVideoSurface = null
        attachedSubSurface = null
        val player = mediaPlayer ?: return
        reattachCurrentViews(player)
    }

    override fun attachVideoSurface(videoSurface: SurfaceView, subtitleSurface: SurfaceView?) {
        attachedLayout = null
        attachedVideoTexture = null
        attachedSubTexture = null
        attachedVideoSurface = videoSurface
        attachedSubSurface = subtitleSurface
        val player = mediaPlayer ?: return
        runCatching {
            val vout = player.vlcVout
            if (vout.areViewsAttached()) {
                vout.detachViews()
            }
            vout.setVideoView(videoSurface)
            if (subtitleSurface != null) {
                vout.setSubtitlesView(subtitleSurface)
            }
            vout.attachViews()
        }
    }

    override fun detachViews() {
        attachedLayout = null
        attachedVideoTexture = null
        attachedSubTexture = null
        attachedVideoSurface = null
        attachedSubSurface = null
        val player = mediaPlayer ?: return
        runCatching {
            if (player.vlcVout.areViewsAttached()) {
                player.detachViews()
            }
        }
    }

    override fun updateSurfaceSize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        lastWindowWidth = width
        lastWindowHeight = height
        val player = mediaPlayer ?: return
        runCatching {
            player.vlcVout.setWindowSize(width, height)
        }
    }

    fun findVideoTextureView(): TextureView? {
        attachedVideoTexture?.let { return it }
        val layout = attachedLayout ?: return null
        return findFirstTextureView(layout)
    }

    private fun findFirstTextureView(group: ViewGroup): TextureView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is TextureView && child.visibility == android.view.View.VISIBLE) {
                return child
            }
            if (child is ViewGroup) {
                findFirstTextureView(child)?.let { return it }
            }
        }
        return null
    }

    fun findVideoSurfaceView(): SurfaceView? {
        val layout = attachedLayout ?: return attachedVideoSurface
        return findFirstSurfaceView(layout)
    }

    private fun findFirstSurfaceView(group: ViewGroup): SurfaceView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is SurfaceView && child.visibility == android.view.View.VISIBLE) {
                return child
            }
            if (child is ViewGroup) {
                findFirstSurfaceView(child)?.let { return it }
            }
        }
        return null
    }

    override fun loadMedia(
        uri: Uri,
        decoderMode: DecoderMode,
        networkCachingMs: Int,
        smbForceV1: Boolean,
        startPositionMs: Long,
        audioOnly: Boolean,
    ) {
        if (activeUri != uri) {
            hasTriedSwFallback = false
        }
        activeUri = uri
        activeAudioOnly = audioOnly
        activeNetworkCachingMs = networkCachingMs
        pendingStartSeekMs = startPositionMs.coerceAtLeast(0L)

        val player = ensurePlayer(smbForceV1)
        val instance = libVlc ?: return

        runCatching {
            if (player.isPlaying) player.stop()
        }
        closeActivePfd()
        _state.update {
            it.copy(
                decoderMode = decoderMode,
                isPrepared = false,
                isBuffering = true,
                errorMessage = null,
                hasEnded = false,
                positionMs = startPositionMs.coerceAtLeast(0L),
            )
        }

        val media = createMediaForUri(instance, uri)
        try {
            applyDecoderOptions(media, decoderMode, networkCachingMs, startPositionMs, audioOnly)
            player.media = media
        } finally {
            media.release()
        }

        if (!audioOnly && !player.vlcVout.areViewsAttached()) {
            reattachCurrentViews(player)
        }
        player.play()
    }

    override fun reloadWithDecoder(
        decoderMode: DecoderMode,
        networkCachingMs: Int,
        smbForceV1: Boolean,
    ) {
        val uri = activeUri ?: return
        val resumePos = _state.value.positionMs.coerceAtLeast(0L)
        loadMedia(
            uri = uri,
            decoderMode = decoderMode,
            networkCachingMs = networkCachingMs,
            smbForceV1 = smbForceV1,
            startPositionMs = resumePos,
            audioOnly = activeAudioOnly,
        )
    }

    private fun createMediaForUri(instance: LibVLC, uri: Uri): Media {
        val scheme = uri.scheme?.lowercase()
        if (scheme == null) {
            return Media(instance, uri.toString())
        }
        if (scheme == ContentResolver.SCHEME_FILE) {
            val filePath = uri.path
            if (!filePath.isNullOrBlank() && File(filePath).canRead()) {
                return Media(instance, filePath)
            }
            return Media(instance, uri)
        }
        if (scheme == ContentResolver.SCHEME_CONTENT) {
            val resolvedPath = resolveReadableMediaStorePath(uri)
            if (resolvedPath != null) {
                return Media(instance, resolvedPath)
            }
            val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd != null) {
                activePfd = pfd
                return Media(instance, pfd.fileDescriptor)
            }
        }
        return Media(instance, uri)
    }

    private fun resolveReadableMediaStorePath(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (idx >= 0) {
                        val path = cursor.getString(idx)
                        if (!path.isNullOrBlank() && File(path).canRead()) {
                            return@runCatching path
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun applyDecoderOptions(
        media: Media,
        decoderMode: DecoderMode,
        networkCachingMs: Int,
        startPositionMs: Long,
        audioOnly: Boolean,
    ) {
        when (decoderMode) {
            DecoderMode.HW_PLUS -> media.setHWDecoderEnabled(true, true)
            DecoderMode.HW -> {
                media.setHWDecoderEnabled(true, true)
                media.addOption(":no-mediacodec-dr")
                media.addOption(":no-omxil-dr")
            }
            DecoderMode.SW -> media.setHWDecoderEnabled(false, false)
            DecoderMode.AUTO -> media.setHWDecoderEnabled(true, false)
        }

        media.addOption(":network-caching=${networkCachingMs.coerceIn(200, 15000)}")
        // Match VLC's larger local buffer so complex MKV/5.1 audio tracks don't underrun into silence
        media.addOption(":file-caching=1500")
        media.addOption(":live-caching=1500")
        if (audioOnly) {
            media.addOption(":no-video")
        }
        if (startPositionMs > 1_000L) {
            val startSec = startPositionMs / 1000.0
            media.addOption(":start-time=$startSec")
        }
    }

    override fun play() {
        val player = mediaPlayer ?: return
        if (_state.value.hasEnded) {
            val uri = activeUri ?: return
            loadMedia(
                uri = uri,
                decoderMode = _state.value.decoderMode,
                networkCachingMs = activeNetworkCachingMs,
                smbForceV1 = activeSmbV1,
                startPositionMs = 0L,
                audioOnly = activeAudioOnly,
            )
            return
        }
        player.play()
        _state.update { it.copy(isPlaying = true) }
    }

    override fun pause() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        }
        _state.update { it.copy(isPlaying = false) }
    }

    override fun togglePlayPause() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    override fun stop() {
        mediaPlayer?.stop()
        _state.update { it.copy(isPlaying = false) }
    }

    override fun release() {
        detachAndReleaseInternal(clearUri = true)
    }

    private fun detachAndReleaseInternal(clearUri: Boolean) {
        synchronized(rateLock) {
            pendingRateTask?.cancel(false)
            pendingRateTask = null
        }
        runCatching { mediaPlayer?.setEventListener(null) }
        runCatching { mediaPlayer?.stop() }
        runCatching {
            if (mediaPlayer?.vlcVout?.areViewsAttached() == true) {
                mediaPlayer?.detachViews()
            }
        }
        runCatching { mediaPlayer?.release() }
        runCatching { libVlc?.release() }
        closeActivePfd()
        mediaPlayer = null
        libVlc = null
        if (clearUri) {
            attachedLayout = null
            attachedVideoTexture = null
            attachedSubTexture = null
            attachedVideoSurface = null
            attachedSubSurface = null
            activeUri = null
            _state.update {
                it.copy(
                    isPlaying = false,
                    isPrepared = false,
                    isBuffering = false,
                    hasEnded = false,
                )
            }
        }
    }

    private fun closeActivePfd() {
        runCatching { activePfd?.close() }
        activePfd = null
    }

    override fun seekTo(positionMs: Long, fast: Boolean) {
        val player = mediaPlayer ?: return
        val maxDur = _state.value.durationMs.coerceAtLeast(0L)
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)
        player.setTime(clamped, fast)
        _state.update { it.copy(positionMs = clamped) }
    }

    override fun seekBy(deltaMs: Long, fast: Boolean) {
        val current = mediaPlayer?.time?.takeIf { it >= 0L } ?: _state.value.positionMs
        seekTo(current + deltaMs, fast = fast)
    }

    override fun stepFrame(forward: Boolean) {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        }
        val fps = _state.value.videoInfo.fps.coerceIn(1f, 240f)
        val frameMs = (1000f / fps).roundToLong().coerceAtLeast(16L)
        val current = player.time.takeIf { it >= 0L } ?: _state.value.positionMs
        val duration = player.length.coerceAtLeast(_state.value.durationMs)
        val target = (current + if (forward) frameMs else -frameMs)
            .let { if (duration > 0L) it.coerceIn(0L, duration) else it.coerceAtLeast(0L) }
        player.setTime(target, false)
        _state.update {
            it.copy(
                isPlaying = false,
                positionMs = target,
            )
        }
    }

    override fun setSpeed(rate: Float, debounceMs: Long) {
        val clamped = rate.coerceIn(0.25f, 4.0f)
        targetPlaybackSpeed = clamped
        _state.update { it.copy(playbackSpeed = clamped) }
        if (mediaPlayer == null) return
        scheduleRateApply(clamped, debounceMs)
    }

    private fun scheduleRateApply(targetRate: Float, debounceMs: Long) {
        synchronized(rateLock) {
            pendingRateTask?.cancel(false)
            val delayMs = debounceMs.coerceAtLeast(0L)
            val task = Runnable {
                val player = mediaPlayer ?: return@Runnable
                if (player.isReleased) return@Runnable
                val latestTarget = targetPlaybackSpeed
                if (abs(player.rate - latestTarget) > 0.01f) {
                    runCatching { player.rate = latestTarget }
                }
            }
            pendingRateTask = rateExecutor.schedule(task, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    override fun setAspectMode(mode: AspectMode) {
        _state.update { it.copy(aspectMode = mode) }
        val player = mediaPlayer ?: return
        applyAspectModeInternal(player, mode)
    }

    private fun applyAspectModeInternal(player: MediaPlayer, mode: AspectMode) {
        if (attachedVideoTexture != null) {
            // Compose sizes the video TextureView independently so subtitle TextureView stays uncropped at 1.0x
            runCatching {
                player.aspectRatio = null
                player.scale = 0f
            }
            return
        }
        val scaleType = when (mode) {
            AspectMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            AspectMode.FILL -> MediaPlayer.ScaleType.SURFACE_FILL
            AspectMode.CROP_16_9 -> MediaPlayer.ScaleType.SURFACE_16_9
            AspectMode.CROP_4_3 -> MediaPlayer.ScaleType.SURFACE_4_3
            AspectMode.ORIGINAL -> MediaPlayer.ScaleType.SURFACE_ORIGINAL
            AspectMode.FREE_ZOOM -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
        }
        runCatching { player.setVideoScale(scaleType) }
    }

    override fun setEngineVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        mediaPlayer?.volume = clamped
        _state.update { it.copy(engineVolume = clamped) }
    }

    override fun selectAudioTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        player.audioTrack = trackId
        refreshMetadataAndTracks(player)
    }

    override fun selectSubtitleTrack(trackId: Int) {
        val player = mediaPlayer ?: return
        player.spuTrack = trackId
        refreshMetadataAndTracks(player)
    }

    override fun setSubtitleTrackVisible(visible: Boolean) {
        val player = mediaPlayer ?: return
        if (!visible) {
            player.spuTrack = -1
        } else {
            val firstSub = _state.value.subtitleTracks.firstOrNull { it.id >= 0 }
            if (firstSub != null) {
                player.spuTrack = firstSub.id
            }
        }
        refreshMetadataAndTracks(player)
    }

    override fun addExternalSubtitle(uri: Uri, selectImmediately: Boolean): Boolean {
        val player = mediaPlayer ?: return false
        val added = player.addSlave(IMedia.Slave.Type.Subtitle, uri, selectImmediately)
        refreshMetadataAndTracks(player)
        return added
    }

    override fun setAudioDelayMs(delayMs: Long) {
        val player = mediaPlayer ?: return
        player.audioDelay = delayMs * 1000L // LibVLC expects microseconds
        _state.update { it.copy(audioDelayMs = delayMs) }
    }

    override fun setSubtitleDelayMs(delayMs: Long) {
        val player = mediaPlayer ?: return
        player.spuDelay = delayMs * 1000L // LibVLC expects microseconds
        _state.update { it.copy(spuDelayMs = delayMs) }
    }

    override fun selectChapter(chapterIndex: Int) {
        val player = mediaPlayer ?: return
        player.chapter = chapterIndex
        _state.update { it.copy(currentChapterIndex = chapterIndex) }
    }

    override fun applyEqualizerPreset(presetIndex: Int?) {
        val player = mediaPlayer ?: return
        if (presetIndex == null || presetIndex < 0) {
            player.setEqualizer(null)
            _state.update { it.copy(activeEqualizerPreset = -1) }
            return
        }
        val eq = runCatching { MediaPlayer.Equalizer.createFromPreset(presetIndex) }.getOrNull()
        if (eq != null) {
            player.setEqualizer(eq)
            _state.update { it.copy(activeEqualizerPreset = presetIndex) }
        }
    }

    override fun setVoiceBoostPreset(enabled: Boolean) {
        val player = mediaPlayer ?: return
        if (!enabled) {
            val presetIdx = _state.value.activeEqualizerPreset
            if (presetIdx >= 0) {
                applyEqualizerPreset(presetIdx)
            } else {
                player.setEqualizer(null)
            }
            return
        }

        // Boost 1kHz–4kHz speech intelligibility + mild sub-bass attenuation for clear dialogue
        val eq = runCatching { MediaPlayer.Equalizer.create() }.getOrNull() ?: return
        val bandCount = MediaPlayer.Equalizer.getBandCount()
        val speechBoostDb = floatArrayOf(-3f, -2f, 0f, 1.5f, 3.5f, 5.5f, 5.0f, 3.0f, 1.0f, 0f)
        eq.preAmp = 2.0f
        for (band in 0 until bandCount) {
            val gain = speechBoostDb.getOrElse(band) { 0f }
            eq.setAmp(band, gain)
        }
        player.setEqualizer(eq)
    }

    override fun currentAudioSessionId(): Int? = audioSessionId.takeIf { it > 0 }

    fun pollCurrentPositionMs(): Long {
        val player = mediaPlayer ?: return _state.value.positionMs
        return runCatching { player.time.takeIf { it >= 0L } }.getOrNull() ?: _state.value.positionMs
    }

    fun seekSyncPositionEstimate(positionMs: Long) {
        _state.update { it.copy(positionMs = positionMs) }
    }

    private fun refreshMetadataAndTracks(player: MediaPlayer) {
        val currentAudio = player.audioTrack
        val audioTracks = player.audioTracks?.map { desc ->
            TrackItem(
                id = desc.id,
                name = desc.name ?: "Audio ${desc.id}",
                type = TrackType.AUDIO,
                selected = desc.id == currentAudio,
            )
        } ?: emptyList()

        val currentSpu = player.spuTrack
        val spuTracks = player.spuTracks?.map { desc ->
            TrackItem(
                id = desc.id,
                name = desc.name ?: "Subtitle ${desc.id}",
                type = TrackType.SUBTITLE,
                selected = desc.id == currentSpu,
            )
        } ?: emptyList()

        val titleIndex = player.title.takeIf { it >= 0 } ?: 0
        val rawChapters = runCatching {
            player.getChapters(titleIndex) ?: player.getChapters(-1)
        }.getOrNull()
        val chapters = rawChapters?.mapIndexed { idx, ch ->
            ChapterItem(
                index = idx,
                name = ch.name?.takeIf { it.isNotBlank() } ?: "Chapter ${idx + 1}",
                timeOffsetMs = ch.timeOffset.coerceAtLeast(0L),
                durationMs = ch.duration.coerceAtLeast(0L),
            )
        } ?: emptyList()

        val vt = runCatching { player.currentVideoTrack }.getOrNull()
        val fps = if (vt != null && vt.frameRateNum > 0 && vt.frameRateDen > 0) {
            (vt.frameRateNum.toFloat() / vt.frameRateDen.toFloat()).coerceIn(1f, 240f)
        } else {
            _state.value.videoInfo.fps
        }

        val videoMeta = if (vt != null) {
            val swapped = vt.orientation == 5 || vt.orientation == 6
            val rawW = vt.width.coerceAtLeast(1)
            val rawH = vt.height.coerceAtLeast(1)
            val sar = if (vt.sarNum > 0 && vt.sarDen > 0) vt.sarNum.toFloat() / vt.sarDen.toFloat() else 1f
            val rawDar = (rawW.toFloat() * sar) / rawH.toFloat()
            val dar = (if (swapped) 1f / rawDar else rawDar).coerceIn(0.25f, 4.0f)
            VideoMetaInfo(
                width = if (swapped) vt.height else vt.width,
                height = if (swapped) vt.width else vt.height,
                fps = fps,
                codec = (vt.originalCodec ?: vt.codec ?: "").uppercase(),
                bitrate = vt.bitrate,
                displayAspectRatio = dar,
            )
        } else {
            _state.value.videoInfo
        }

        _state.update {
            it.copy(
                audioTracks = audioTracks,
                subtitleTracks = spuTracks,
                chapters = chapters,
                videoInfo = videoMeta,
            )
        }
    }
}
