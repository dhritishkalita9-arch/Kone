package com.brutal.vlc.core.playback

import android.net.Uri
import android.view.SurfaceView
import android.view.TextureView
import com.brutal.vlc.core.model.AspectMode
import com.brutal.vlc.core.model.ChapterItem
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.EqualizerPresetUi
import com.brutal.vlc.core.model.TrackItem
import kotlinx.coroutines.flow.StateFlow
import org.videolan.libvlc.util.VLCVideoLayout

data class VideoMetaInfo(
    val width: Int = 0,
    val height: Int = 0,
    val fps: Float = 24f,
    val codec: String = "",
    val bitrate: Int = 0,
    val displayAspectRatio: Float = 16f / 9f,
)

data class PlaybackEngineState(
    val isPrepared: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val bufferingPercent: Float = 0f,
    val isSeekable: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val decoderMode: DecoderMode = DecoderMode.HW_PLUS,
    val aspectMode: AspectMode = AspectMode.FIT,
    val audioTracks: List<TrackItem> = emptyList(),
    val subtitleTracks: List<TrackItem> = emptyList(),
    val chapters: List<ChapterItem> = emptyList(),
    val currentChapterIndex: Int = -1,
    val audioDelayMs: Long = 0L,
    val spuDelayMs: Long = 0L,
    val engineVolume: Int = 100,
    val videoInfo: VideoMetaInfo = VideoMetaInfo(),
    val equalizerPresets: List<EqualizerPresetUi> = emptyList(),
    val activeEqualizerPreset: Int = -1,
    val errorMessage: String? = null,
    val hasEnded: Boolean = false,
)

/**
 * Clean abstraction over LibVLC playback so UI/ViewModels remain decoupled from JNI wrappers.
 */
interface PlaybackEngine {
    val state: StateFlow<PlaybackEngineState>

    fun attachVideoLayout(layout: VLCVideoLayout)
    fun attachVideoTextures(videoTexture: TextureView, subtitleTexture: TextureView)
    fun attachVideoSurface(videoSurface: SurfaceView, subtitleSurface: SurfaceView? = null)
    fun detachViews()
    fun updateSurfaceSize(width: Int, height: Int)

    fun loadMedia(
        uri: Uri,
        decoderMode: DecoderMode,
        networkCachingMs: Int = 1500,
        smbForceV1: Boolean = false,
        startPositionMs: Long = 0L,
        audioOnly: Boolean = false,
    )

    fun reloadWithDecoder(decoderMode: DecoderMode, networkCachingMs: Int = 1500, smbForceV1: Boolean = false)

    fun play()
    fun pause()
    fun togglePlayPause()
    fun stop()
    fun release()

    fun seekTo(positionMs: Long, fast: Boolean = false)
    fun seekBy(deltaMs: Long, fast: Boolean = false)
    fun stepFrame(forward: Boolean)

    fun setSpeed(rate: Float, debounceMs: Long = 0L)
    fun setAspectMode(mode: AspectMode)
    fun setEngineVolume(volumePercent: Int)

    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int)
    fun setSubtitleTrackVisible(visible: Boolean)
    fun addExternalSubtitle(uri: Uri, selectImmediately: Boolean = true): Boolean
    fun setAudioDelayMs(delayMs: Long)
    fun setSubtitleDelayMs(delayMs: Long)

    fun selectChapter(chapterIndex: Int)
    fun applyEqualizerPreset(presetIndex: Int?)
    fun setVoiceBoostPreset(enabled: Boolean)

    fun currentAudioSessionId(): Int?
}
