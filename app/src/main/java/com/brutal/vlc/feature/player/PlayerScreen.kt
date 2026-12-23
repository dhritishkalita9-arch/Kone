package com.brutal.vlc.feature.player

import android.net.Uri
import android.view.SurfaceView
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.brutal.vlc.core.audio.NeoSound
import com.brutal.vlc.core.model.AspectMode
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.DoubleTapAction
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.model.PlayerGestureMath
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.LocalNeoSoundEngine
import com.brutal.vlc.ui.theme.NeoBottomSheetOverlay
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoCard
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoIconButton
import com.brutal.vlc.ui.theme.NeoSlider
import com.brutal.vlc.ui.theme.NeoTextField
import com.brutal.vlc.ui.theme.neoBrutalBox
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ActiveDragMode {
    NONE,
    HOLD_SPEED,
    HORIZONTAL_SCRUB,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
    PAN_ZOOM,
}

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    isInPipMode: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onTakeScreenshot: () -> Unit = {},
    onQuickTrim: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val soundEngine = LocalNeoSoundEngine.current
    val viewConfig = LocalViewConfiguration.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val latestState by rememberUpdatedState(state)
    var canvasSize by remember { mutableStateOf(IntSize(1080, 720)) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var lastTapAction by remember { mutableStateOf<DoubleTapAction?>(null) }
    var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }
    var pickingSecondarySub by remember { mutableStateOf(false) }

    var videoTextureRef by remember { mutableStateOf<TextureView?>(null) }
    var subtitleTextureRef by remember { mutableStateOf<TextureView?>(null) }

    LaunchedEffect(videoTextureRef, subtitleTextureRef) {
        val vt = videoTextureRef
        val st = subtitleTextureRef
        if (vt != null && st != null) {
            viewModel.attachVideoTextures(vt, st)
        }
    }

    // Smoothly lifts subtitles up clear of bottom HUD / timing bar, and slides them back down on hide
    val hudLiftDp by animateDpAsState(
        targetValue = when {
            isInPipMode -> 0.dp
            state.showLiveSubSyncBar && !state.isLocked -> 118.dp
            state.hudVisible && !state.isLocked -> 116.dp
            else -> 0.dp
        },
        animationSpec = tween(durationMillis = 180),
        label = "subtitleHudLift",
    )
    val hudLiftPx = with(density) { hudLiftDp.toPx() }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            viewModel.loadExternalSubtitleUri(pickedUri, isSecondary = pickingSecondarySub)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BrutalColors.AmoledBlack)
            .clipToBounds()
            .onSizeChanged { size ->
                canvasSize = size
            },
    ) {
        // 1. Video Rendering Layer (Aspect-fitted + Pinch-to-Zoom/Pan isolated from subtitles)
        if (!state.audioOnlyMode) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                val cw = maxWidth
                val ch = maxHeight
                val containerAspect = (cw / ch).coerceAtLeast(0.1f)
                val videoDar = state.engine.videoInfo.displayAspectRatio.coerceIn(0.25f, 4.0f)

                val (fittedW, fittedH) = when (state.engine.aspectMode) {
                    AspectMode.FIT, AspectMode.FREE_ZOOM -> {
                        if (videoDar > containerAspect) cw to (cw / videoDar) else (ch * videoDar) to ch
                    }
                    AspectMode.FILL -> {
                        if (videoDar > containerAspect) (ch * videoDar) to ch else cw to (cw / videoDar)
                    }
                    AspectMode.CROP_16_9 -> {
                        val target = 16f / 9f
                        if (target > containerAspect) (ch * target) to ch else cw to (cw / target)
                    }
                    AspectMode.CROP_4_3 -> {
                        val target = 4f / 3f
                        if (target > containerAspect) (ch * target) to ch else cw to (cw / target)
                    }
                    AspectMode.ORIGINAL -> {
                        val vw = state.engine.videoInfo.width
                        val vh = state.engine.videoInfo.height
                        if (vw > 0 && vh > 0) {
                            with(density) { vw.toDp() to vh.toDp() }
                        } else {
                            if (videoDar > containerAspect) cw to (cw / videoDar) else (ch * videoDar) to ch
                        }
                    }
                }

                if (state.settings.batterySaverSurfaceView) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).also { sv ->
                                viewModel.engine.attachVideoSurface(sv, null)
                            }
                        },
                        modifier = Modifier.requiredSize(fittedW, fittedH),
                        onRelease = {
                            viewModel.detachViews()
                        },
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                videoTextureRef = tv
                            }
                        },
                        modifier = Modifier
                            .requiredSize(fittedW, fittedH)
                            .graphicsLayer {
                                scaleX = state.zoomScale
                                scaleY = state.zoomScale
                                translationX = state.panX
                                translationY = state.panY
                            },
                        onRelease = {
                            videoTextureRef = null
                            viewModel.detachViews()
                        },
                    )
                }
            }
        } else {
            AudioOnlyCanvasOverlay(
                title = state.title,
                codec = state.engine.videoInfo.codec,
                isPlaying = state.engine.isPlaying,
                onSwitchToVideo = { viewModel.toggleAudioOnly() },
            )
        }

        // 2. Software Extra Dim Scrim Layer (< 0% brightness for pitch-dark rooms)
        if (state.brightnessLevel < 0f && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (-state.brightnessLevel).coerceIn(0f, 0.80f))),
            )
        }

        // 3A. Detached LibVLC Native Subtitle TextureView (skipped in SurfaceView battery saver mode)
        if (!state.audioOnlyMode && !state.settings.batterySaverSurfaceView) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val cw = maxWidth
                val ch = maxHeight
                val containerAspect = (cw / ch).coerceAtLeast(0.1f)
                val videoDar = state.engine.videoInfo.displayAspectRatio.coerceIn(0.25f, 4.0f)
                val (subFitW, subFitH) = if (videoDar > containerAspect) {
                    cw to (cw / videoDar)
                } else {
                    (ch * videoDar) to ch
                }
                val activeLiftPx = if (subFitH >= ch * 0.72f) hudLiftPx else 0f

                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            isOpaque = false
                        }.also { st ->
                            subtitleTextureRef = st
                        }
                    },
                    modifier = Modifier
                        .requiredSize(subFitW, subFitH)
                        .onSizeChanged { subPx ->
                            if (subPx.width > 0 && subPx.height > 0) {
                                viewModel.updateSurfaceSize(subPx.width, subPx.height)
                            }
                        }
                        .graphicsLayer {
                            translationY = -activeLiftPx
                        },
                    onRelease = {
                        subtitleTextureRef = null
                    },
                )
            }
        }

        // 3B. Draggable Single / Dual Subtitle Overlay Layer (Compose external subs — also lifts smoothly with HUD)
        if (!isInPipMode) {
            SubtitleOverlayLayer(
                primaryText = state.activePrimarySubText,
                secondaryText = state.activeSecondarySubText,
                config = state.subtitleConfig,
                baseFontSizeSp = state.settings.subtitleFontSizeSp,
                bgOpacity = state.settings.subtitleBgOpacity,
                hudBottomLiftDp = hudLiftDp,
                onVerticalDragFraction = { delta -> viewModel.adjustSubtitleYOffset(delta) },
            )
        }

        // 4. Unified Touch-First Gesture Canvas Layer
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        val touchSlop = viewConfig.touchSlop.coerceAtLeast(16f)
                        val topSystemExcludePx = with(density) { 64.dp.toPx() }
                        val bottomSystemExcludePx = with(density) { 48.dp.toPx() }
                        val outerSideExcludePx = with(density) { 20.dp.toPx() }
                        val pxPerOnePercentVol = with(density) { 5.5.dp.toPx() }.coerceAtLeast(8f)
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downX = down.position.x
                            val downY = down.position.y
                            val widthF = canvasSize.width.toFloat().coerceAtLeast(1f)
                            val heightF = canvasSize.height.toFloat().coerceAtLeast(1f)
                            val inSystemGestureZone = downY < topSystemExcludePx ||
                                downY > heightF - bottomSystemExcludePx ||
                                downX < outerSideExcludePx ||
                                downX > widthF - outerSideExcludePx

                            var dragMode = ActiveDragMode.NONE
                            var movedBeyondSlop = false
                            var totalDx = 0f
                            var totalDy = 0f
                            var holdAccumDx = 0f
                            var lastHoldRate = latestState.holdSpeedRate

                            var holdTimerJob: Job? =
                                if (!latestState.isLocked && latestState.settings.holdFor2xEnabled) {
                                    coroutineScope.launch {
                                        delay(300L)
                                        if (!movedBeyondSlop &&
                                            dragMode == ActiveDragMode.NONE &&
                                            !latestState.isLocked
                                        ) {
                                            dragMode = ActiveDragMode.HOLD_SPEED
                                            lastHoldRate = viewModel.startHoldSpeed()
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            soundEngine?.play(NeoSound.POSITIVE)
                                        }
                                    }
                                } else {
                                    null
                                }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val activeChanges = event.changes.filter { it.pressed }

                                    if (activeChanges.size >= 2) {
                                        holdTimerJob?.cancel()
                                        holdTimerJob = null
                                        if (dragMode == ActiveDragMode.HOLD_SPEED) {
                                            viewModel.endHoldSpeed()
                                            dragMode = ActiveDragMode.NONE
                                        }
                                        if (!latestState.isLocked && latestState.settings.pinchZoomEnabled) {
                                            movedBeyondSlop = true
                                            dragMode = ActiveDragMode.PAN_ZOOM
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            if (zoom != 1f || pan != Offset.Zero) {
                                                viewModel.applyPinchZoomAndPan(zoom, pan.x, pan.y)
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }
                                        continue
                                    }

                                    val primary = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                    if (primary == null || !primary.pressed) {
                                        break
                                    }

                                    val stepDelta = primary.position - primary.previousPosition
                                    totalDx += stepDelta.x
                                    totalDy += stepDelta.y

                                    if (dragMode == ActiveDragMode.HOLD_SPEED) {
                                        if (stepDelta.x != 0f) {
                                            holdAccumDx += stepDelta.x
                                            val updatedRate = viewModel.updateHoldSpeedFromSlide(holdAccumDx, widthF)
                                            if (updatedRate != lastHoldRate) {
                                                lastHoldRate = updatedRate
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                soundEngine?.play(NeoSound.TICK)
                                            }
                                        }
                                        primary.consume()
                                        continue
                                    }

                                    if (latestState.isLocked) {
                                        if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                            movedBeyondSlop = true
                                        }
                                        continue
                                    }

                                    if (dragMode == ActiveDragMode.NONE &&
                                        (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)
                                    ) {
                                        movedBeyondSlop = true
                                        holdTimerJob?.cancel()
                                        holdTimerJob = null

                                        dragMode = if (abs(totalDy) > abs(totalDx)) {
                                            when {
                                                !inSystemGestureZone &&
                                                    downX < widthF * 0.18f &&
                                                    latestState.settings.edgeGesturesEnabled -> {
                                                    ActiveDragMode.LEFT_BRIGHTNESS
                                                }
                                                !inSystemGestureZone &&
                                                    downX > widthF * 0.82f &&
                                                    latestState.settings.edgeGesturesEnabled -> {
                                                    viewModel.syncSystemVolumeLive()
                                                    ActiveDragMode.RIGHT_VOLUME
                                                }
                                                latestState.zoomScale > 1.04f -> ActiveDragMode.PAN_ZOOM
                                                else -> ActiveDragMode.NONE
                                            }
                                        } else {
                                            when {
                                                latestState.settings.horizontalScrubEnabled &&
                                                    latestState.zoomScale <= 1.04f -> {
                                                    viewModel.beginScrub()
                                                    ActiveDragMode.HORIZONTAL_SCRUB
                                                }
                                                latestState.zoomScale > 1.04f -> ActiveDragMode.PAN_ZOOM
                                                else -> ActiveDragMode.NONE
                                            }
                                        }
                                    }

                                    when (dragMode) {
                                        ActiveDragMode.LEFT_BRIGHTNESS -> {
                                            val deltaFrac = -stepDelta.y / (heightF * 0.65f)
                                            viewModel.adjustBrightnessByDelta(deltaFrac)
                                            primary.consume()
                                        }
                                        ActiveDragMode.RIGHT_VOLUME -> {
                                            val deltaVol = -stepDelta.y / pxPerOnePercentVol
                                            viewModel.adjustVolumeByDelta(deltaVol)
                                            primary.consume()
                                        }
                                        ActiveDragMode.HORIZONTAL_SCRUB -> {
                                            viewModel.updateScrubByDelta(stepDelta.x, widthF)
                                            primary.consume()
                                        }
                                        ActiveDragMode.PAN_ZOOM -> {
                                            viewModel.applyPinchZoomAndPan(1f, stepDelta.x, stepDelta.y)
                                            primary.consume()
                                        }
                                        ActiveDragMode.NONE, ActiveDragMode.HOLD_SPEED -> Unit
                                    }
                                }
                            } finally {
                                holdTimerJob?.cancel()
                                if (dragMode == ActiveDragMode.HOLD_SPEED) {
                                    viewModel.endHoldSpeed()
                                    soundEngine?.play(NeoSound.SOFT_DOWN)
                                } else if (dragMode == ActiveDragMode.HORIZONTAL_SCRUB) {
                                    viewModel.commitScrub()
                                }
                            }

                            if (!movedBeyondSlop && dragMode == ActiveDragMode.NONE) {
                                if (latestState.isLocked) {
                                    viewModel.toggleHud()
                                } else {
                                    val now = System.currentTimeMillis()
                                    val tapAction = PlayerGestureMath.resolveDoubleTapAction(
                                        mode = latestState.settings.doubleTapMode,
                                        tapX = downX,
                                        containerWidthPx = widthF,
                                    )
                                    val canDoubleTap = (now - lastTapMs) < 300L && lastTapAction == tapAction

                                    if (canDoubleTap) {
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = null
                                        when (tapAction) {
                                            DoubleTapAction.PLAY_PAUSE -> {
                                                lastTapMs = 0L
                                                lastTapAction = null
                                                viewModel.triggerDoubleTapPlayPause()
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                soundEngine?.play(NeoSound.TAP)
                                            }
                                            DoubleTapAction.SEEK_BACKWARD -> {
                                                lastTapMs = now
                                                lastTapAction = tapAction
                                                viewModel.triggerDoubleTapSeek(isForward = false)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                soundEngine?.play(NeoSound.TICK)
                                            }
                                            DoubleTapAction.SEEK_FORWARD -> {
                                                lastTapMs = now
                                                lastTapAction = tapAction
                                                viewModel.triggerDoubleTapSeek(isForward = true)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                soundEngine?.play(NeoSound.TICK)
                                            }
                                        }
                                    } else {
                                        lastTapMs = now
                                        lastTapAction = tapAction
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = coroutineScope.launch {
                                            delay(280L)
                                            viewModel.toggleHud()
                                        }
                                    }
                                }
                            }
                        }
                    },
            )
        }

        // 5. Buffering / Error Cards
        if (state.engine.isBuffering && state.engine.errorMessage == null && !isInPipMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .neoBrutalBox(
                        backgroundColor = BrutalColors.PlayerHudSurface,
                        borderColor = BrutalColors.AcidYellow,
                        shadowColor = BrutalColors.PureBlack,
                        borderWidth = 2.dp,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = BrutalColors.AcidYellow,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = "BUFFERING ${state.engine.bufferingPercent.roundToInt()}%",
                        style = BrutalMonoStyles.SpeedPill,
                        color = BrutalColors.PureWhite,
                    )
                }
            }
        }

        state.engine.errorMessage?.let { err ->
            if (!isInPipMode) {
                NeoCard(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    backgroundColor = BrutalColors.PlayerHudSheet,
                    borderColor = BrutalColors.PunchPink,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "PLAYBACK ERROR",
                            style = MaterialTheme.typography.titleMedium,
                            color = BrutalColors.PunchPink,
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = BrutalColors.PureWhite,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NeoButton(
                                text = "SWITCH TO SW",
                                containerColor = BrutalColors.AcidYellow,
                                onClick = { viewModel.switchDecoder(DecoderMode.SW) },
                            )
                            NeoButton(
                                text = "EXIT",
                                containerColor = BrutalColors.CharcoalCard,
                                contentColor = BrutalColors.PureWhite,
                                onClick = onBack,
                            )
                        }
                    }
                }
            }
        }

        // Skip all HUD chrome when OS shrinks PlayerActivity into PiP window
        if (isInPipMode) return@Box

        // 6. Status Toast Banner (Voice Boost, A-B loop, Subtitle Loaded, Screenshot, etc.)
        AnimatedVisibility(
            visible = state.toastBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp),
        ) {
            state.toastBanner?.let { msg ->
                Box(
                    modifier = Modifier
                        .neoBrutalBox(
                            backgroundColor = BrutalColors.ElectricMint,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            borderWidth = 2.dp,
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = msg,
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.PureBlack,
                    )
                }
            }
        }

        // 8. Double-Tap Play/Pause & Stacked Seek Feedback Pill
        state.doubleTapFeedback?.let { feedback ->
            when (feedback.kind) {
                DoubleTapFeedbackKind.PLAY,
                DoubleTapFeedbackKind.PAUSE, -> {
                    val isPlay = feedback.kind == DoubleTapFeedbackKind.PLAY
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .neoBrutalBox(
                                backgroundColor = BrutalColors.PlayerHudSurface,
                                borderColor = if (isPlay) BrutalColors.ElectricMint else BrutalColors.AcidYellow,
                                shadowColor = BrutalColors.PureBlack,
                                borderWidth = 2.5.dp,
                            )
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (isPlay) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (isPlay) "Playing" else "Paused",
                                tint = if (isPlay) BrutalColors.ElectricMint else BrutalColors.AcidYellow,
                                modifier = Modifier.size(26.dp),
                            )
                            Text(
                                text = if (isPlay) "PLAY" else "PAUSED",
                                style = BrutalMonoStyles.BigHudMetric,
                                color = BrutalColors.PureWhite,
                            )
                        }
                    }
                }
                DoubleTapFeedbackKind.SEEK_FORWARD,
                DoubleTapFeedbackKind.SEEK_BACKWARD, -> {
                    val isForward = feedback.kind == DoubleTapFeedbackKind.SEEK_FORWARD
                    val align = if (isForward) Alignment.CenterEnd else Alignment.CenterStart
                    Box(
                        modifier = Modifier
                            .align(align)
                            .padding(horizontal = 36.dp)
                            .neoBrutalBox(
                                backgroundColor = BrutalColors.PlayerHudSurface,
                                borderColor = BrutalColors.ElectricMint,
                                shadowColor = BrutalColors.PureBlack,
                                borderWidth = 2.5.dp,
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = if (isForward) {
                                "+${feedback.accumulatedSeconds}S >>"
                            } else {
                                "<< -${feedback.accumulatedSeconds}S"
                            },
                            style = BrutalMonoStyles.BigHudMetric,
                            color = BrutalColors.AcidYellow,
                        )
                    }
                }
            }
        }

        // 9. Pinch-to-Zoom Pill
        AnimatedVisibility(
            visible = state.showZoomBadge || (state.zoomScale > 1.03f && state.hudVisible),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 68.dp),
        ) {
            Row(
                modifier = Modifier
                    .neoBrutalBox(
                        backgroundColor = BrutalColors.PlayerHudSurface,
                        borderColor = BrutalColors.PureWhite,
                        shadowColor = BrutalColors.PureBlack,
                        borderWidth = 2.dp,
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${state.engine.aspectMode.label} // ${(state.zoomScale * 100f).roundToInt()}%",
                    style = BrutalMonoStyles.SpeedPill,
                    color = BrutalColors.AcidYellow,
                )
                if (state.zoomScale > 1.03f) {
                    NeoChip(
                        text = "RESET",
                        selected = true,
                        selectedColor = BrutalColors.ElectricMint.copy(alpha = 0.85f),
                        onClick = { viewModel.resetZoom() },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // 10. Edge Meters
        AnimatedVisibility(
            visible = state.showBrightnessMeter,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .displayCutoutPadding()
                .padding(start = 30.dp),
        ) {
            EdgeBrightnessMeter(brightness = state.brightnessLevel)
        }

        AnimatedVisibility(
            visible = state.showVolumeMeter,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .displayCutoutPadding()
                .padding(end = 30.dp),
        ) {
            EdgeVolumeMeter(
                volumePercent = state.volumePercent,
                isLocked = state.settings.volumeGestureLocked,
            )
        }

        // 11. Live Scrub Thumbnail Preview Box
        AnimatedVisibility(
            visible = state.isScrubbing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(bottom = if (state.hudVisible) 142.dp else 44.dp),
        ) {
            ScrubThumbnailPreviewBox(
                positionMs = state.scrubPositionMs,
                deltaMs = state.scrubDeltaMs,
                thumbnail = state.scrubThumbnail,
            )
        }

        // 12. Smart Screen Lock Corner Badge
        AnimatedVisibility(
            visible = state.isLocked && state.lockBadgeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            HoldToUnlockBadge(onUnlocked = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                soundEngine?.play(NeoSound.POSITIVE)
                viewModel.unlockScreen()
            })
        }

        // 13. Live Subtitle Millisecond Sync Bar over Video
        AnimatedVisibility(
            visible = state.showLiveSubSyncBar && !state.isLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            LiveSubtitleSyncStrip(
                delayMs = state.subtitleConfig.primaryDelayMs,
                label = state.primarySubName ?: "SUBTITLE SYNC",
                onAdjustDelayMs = { viewModel.adjustSubtitleDelay(it) },
                onResetDelay = { viewModel.adjustSubtitleDelay(0L, reset = true) },
                onClose = { viewModel.setLiveSubSyncBarVisible(false) },
            )
        }

        // 14. Reference-Styled Color-Blocked Neo-Brutalist HUD Controls Overlay
        AnimatedVisibility(
            visible = state.hudVisible && !state.isLocked && !state.showLiveSubSyncBar &&
                !state.showEpisodeDrawer && !isInPipMode,
            enter = fadeIn(animationSpec = tween(140)),
            exit = fadeOut(animationSpec = tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerHudOverlay(
                state = state,
                viewModel = viewModel,
                onBack = onBack,
                onEnterPip = onEnterPip,
                onTakeScreenshot = onTakeScreenshot,
                onQuickTrim = onQuickTrim,
            )
        }

        // 14B. Hold-for-2x Speed Banner (rendered above HUD & clear of top bar)
        AnimatedVisibility(
            visible = state.isHoldSpeedActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp),
        ) {
            HoldSpeedBanner(activeSpeed = state.holdSpeedRate)
        }

        // 14C. Up-Next Autoplay Countdown / Episode Finished Card
        val nextQueueItem = state.queue.nextItem
        AnimatedVisibility(
            visible = !state.isLocked && !isInPipMode && nextQueueItem != null &&
                (state.upNextCountdownSec != null || state.endedNextPromptVisible),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 12.dp, vertical = if (state.hudVisible) 136.dp else 28.dp),
        ) {
            if (nextQueueItem != null) {
                UpNextCountdownCard(
                    nextItem = nextQueueItem,
                    countdownSec = state.upNextCountdownSec,
                    autoPlayNextEnabled = state.settings.autoPlayNextInFolder,
                    onPlayNow = { viewModel.playNextEpisode() },
                    onReplay = { viewModel.replayCurrentFromStart() },
                    onToggleAutoPlayNext = { viewModel.toggleAutoPlayNextEpisode() },
                    onDismiss = { viewModel.cancelUpNextPrompt() },
                )
            }
        }

        // 14D. In-Player Sliding Series Episodes / Play Queue Switcher Drawer
        AnimatedVisibility(
            visible = state.showEpisodeDrawer && !state.isLocked && !isInPipMode,
            enter = slideInHorizontally(animationSpec = tween(220)) { it } + fadeIn(tween(160)),
            exit = slideOutHorizontally(animationSpec = tween(200)) { it } + fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize(),
        ) {
            EpisodeDrawerOverlay(
                queue = state.queue,
                autoPlayNextEnabled = state.settings.autoPlayNextInFolder,
                onSelectIndex = { idx -> viewModel.switchToQueueIndex(idx) },
                onToggleAutoPlayNext = { viewModel.toggleAutoPlayNextEpisode() },
                onDismiss = { viewModel.closeEpisodeDrawer() },
            )
        }

        // 15. Player Bottom Sheets
        when (state.activeSheet) {
            PlayerSheet.NONE -> Unit
            PlayerSheet.TRACKS_AND_DECODER -> TracksAndDecoderSheet(
                state = state,
                viewModel = viewModel,
                onDismiss = { viewModel.closeSheet() },
            )
            PlayerSheet.SUBTITLES -> SubtitlesWorkflowSheet(
                state = state,
                viewModel = viewModel,
                onPickSubFile = { isSecondary ->
                    pickingSecondarySub = isSecondary
                    subtitlePicker.launch(arrayOf("*/*"))
                },
                onDismiss = { viewModel.closeSheet() },
            )
            PlayerSheet.CHAPTERS -> ChaptersSheet(
                state = state,
                onSelectChapter = { viewModel.selectChapter(it) },
                onDismiss = { viewModel.closeSheet() },
            )
            PlayerSheet.AUDIO_FX -> AudioFxSheet(
                state = state,
                viewModel = viewModel,
                onDismiss = { viewModel.closeSheet() },
            )
            PlayerSheet.QUICK_TOOLS -> QuickToolsSheet(
                state = state,
                viewModel = viewModel,
                onTakeScreenshot = {
                    viewModel.closeSheet()
                    onTakeScreenshot()
                },
                onQuickTrim = {
                    onQuickTrim()
                },
                onDismiss = { viewModel.closeSheet() },
            )
            PlayerSheet.QUICK_TRIM -> QuickTrimSheet(
                state = state,
                onMarkStart = { viewModel.markTrimStartAtCurrent() },
                onMarkEnd = { viewModel.markTrimEndAtCurrent() },
                onExport = { viewModel.exportLosslessQuickTrim() },
                onDismiss = { viewModel.closeSheet() },
            )
        }
    }
}

@Composable
private fun HoldSpeedBanner(activeSpeed: Float) {
    val stops = listOf(1.5f, 2.0f, 2.5f, 3.0f)
    Column(
        modifier = Modifier
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface,
                borderColor = BrutalColors.AcidYellow,
                shadowColor = BrutalColors.PureBlack,
                borderWidth = 2.dp,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "${FormatUtils.formatSpeed(activeSpeed)} >> SLIDE TO ADJUST",
            style = BrutalMonoStyles.SpeedPill,
            color = BrutalColors.AcidYellow,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            stops.forEach { stop ->
                val isNearest = abs(activeSpeed - stop) < 0.14f
                Box(
                    modifier = Modifier
                        .background(
                            if (isNearest) {
                                if (stop > 2.0f) BrutalColors.ElectricMint else BrutalColors.AcidYellow
                            } else {
                                Color.Transparent
                            },
                        )
                        .border(
                            1.5.dp,
                            if (isNearest) BrutalColors.PureBlack else BrutalColors.PureWhite.copy(alpha = 0.45f),
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1fx", stop),
                        style = BrutalMonoStyles.CodecTag,
                        color = if (isNearest) BrutalColors.PureBlack else BrutalColors.PureWhite,
                    )
                }
            }
        }
    }
}

@Composable
private fun EdgeBrightnessMeter(brightness: Float) {
    val isExtraDim = brightness < 0f
    val pct = (brightness * 100f).roundToInt()
    val barFraction = if (isExtraDim) (-brightness / 0.80f).coerceIn(0f, 1f) else brightness.coerceIn(0f, 1f)
    val accent = if (isExtraDim) BrutalColors.CyanPop else BrutalColors.AcidYellow

    EdgeVerticalGauge(
        icon = Icons.Default.Brightness6,
        label = if (isExtraDim) "DIM" else "BRI",
        valueText = "$pct%",
        fraction = barFraction,
        fillColor = accent,
    )
}

@Composable
private fun EdgeVolumeMeter(
    volumePercent: Int,
    isLocked: Boolean = false,
) {
    val isBoosted = volumePercent > 100
    val accent = when {
        isLocked -> BrutalColors.AcidYellow
        volumePercent >= 150 -> BrutalColors.PunchPink
        isBoosted -> BrutalColors.BoostOrange
        else -> BrutalColors.ElectricMint
    }
    val fraction = if (isBoosted) {
        ((volumePercent - 100) / 100f).coerceIn(0f, 1f)
    } else {
        (volumePercent / 100f).coerceIn(0f, 1f)
    }

    EdgeVerticalGauge(
        icon = if (isLocked) Icons.Default.Lock else Icons.AutoMirrored.Filled.VolumeUp,
        label = when {
            isLocked -> "LOCKED"
            isBoosted -> "BOOST"
            else -> "VOL"
        },
        valueText = "$volumePercent%",
        fraction = fraction,
        fillColor = accent,
        isDoubleTier = isBoosted,
    )
}

@Composable
private fun EdgeVerticalGauge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    valueText: String,
    fraction: Float,
    fillColor: Color,
    isDoubleTier: Boolean = false,
) {
    Column(
        modifier = Modifier
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface,
                borderColor = fillColor,
                shadowColor = BrutalColors.PureBlack,
                borderWidth = 2.dp,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fillColor,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier
                .width(14.dp)
                .height(110.dp)
                .border(2.dp, BrutalColors.PureWhite)
                .background(
                    if (isDoubleTier) BrutalColors.ElectricMint.copy(alpha = 0.28f) else BrutalColors.AmoledBlack,
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val fillH = size.height * fraction.coerceIn(0f, 1f)
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, size.height - fillH),
                    size = Size(size.width, fillH),
                )
            }
        }
        Text(
            text = label,
            style = BrutalMonoStyles.CodecTag,
            color = BrutalColors.PureWhite,
        )
        Text(
            text = valueText,
            style = BrutalMonoStyles.SpeedPill,
            color = fillColor,
        )
    }
}

@Composable
private fun ScrubThumbnailPreviewBox(
    positionMs: Long,
    deltaMs: Long,
    thumbnail: ImageBitmap?,
) {
    Column(
        modifier = Modifier
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface,
                borderColor = BrutalColors.PureBlack,
                shadowColor = BrutalColors.AcidYellow,
                borderWidth = 3.dp,
                shadowOffsetX = 4.dp,
                shadowOffsetY = 4.dp,
            )
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 160.dp, height = 90.dp)
                .border(2.dp, BrutalColors.AcidYellow)
                .background(BrutalColors.CharcoalAlt),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail,
                    contentDescription = "Seek preview frame",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = FormatUtils.formatDuration(positionMs),
                    style = BrutalMonoStyles.BigHudMetric,
                    color = BrutalColors.AcidYellow,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = FormatUtils.formatDuration(positionMs),
                style = BrutalMonoStyles.Timestamp,
                color = BrutalColors.PureWhite,
            )
            Box(
                modifier = Modifier
                    .background(BrutalColors.AcidYellow)
                    .border(1.5.dp, BrutalColors.PureBlack)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = FormatUtils.formatSignedDelta(deltaMs),
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.PureBlack,
                )
            }
        }
    }
}

@Composable
private fun HoldToUnlockBadge(onUnlocked: () -> Unit) {
    var holdProgress by remember { mutableFloatStateOf(0f) }
    val latestUnlock by rememberUpdatedState(onUnlocked)

    Box(
        modifier = Modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val startMs = System.currentTimeMillis()
                    var unlocked = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        if (ev.changes.none { it.pressed }) break
                        val elapsed = System.currentTimeMillis() - startMs
                        holdProgress = (elapsed / 650f).coerceIn(0f, 1f)
                        if (holdProgress >= 1f && !unlocked) {
                            unlocked = true
                            latestUnlock()
                            break
                        }
                    }
                    holdProgress = 0f
                }
            }
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface,
                borderColor = BrutalColors.AcidYellow,
                shadowColor = BrutalColors.PureBlack,
                borderWidth = 2.dp,
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = "Hold to unlock",
                    tint = BrutalColors.AcidYellow,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "HOLD TO UNLOCK",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.PureWhite,
                )
            }
            if (holdProgress > 0f) {
                Box(
                    modifier = Modifier
                        .width(116.dp)
                        .height(5.dp)
                        .border(1.dp, BrutalColors.PureWhite)
                        .background(BrutalColors.AmoledBlack),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(holdProgress)
                            .background(BrutalColors.ElectricMint),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerHudOverlay(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onQuickTrim: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Subtle translucent edge vignettes so floating Brutalist blocks pop without dimming center video
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.54f), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                    ),
                ),
        )

        // Minimal camera viewfinder corner brackets & subtle dead-center crosshair reticle
        val layoutDirection = LocalLayoutDirection.current
        val cutoutPad = WindowInsets.displayCutout.asPaddingValues()
        val navPad = WindowInsets.navigationBars.asPaddingValues()
        val symLeft = maxOf(
            cutoutPad.calculateLeftPadding(layoutDirection) + 10.dp,
            navPad.calculateLeftPadding(layoutDirection) + 10.dp,
            24.dp,
        )
        val symRight = maxOf(
            cutoutPad.calculateRightPadding(layoutDirection) + 10.dp,
            navPad.calculateRightPadding(layoutDirection) + 10.dp,
            24.dp,
        )
        val symH = maxOf(symLeft, symRight)
        val symTop = maxOf(cutoutPad.calculateTopPadding() + 8.dp, 14.dp)
        val symBottom = maxOf(navPad.calculateBottomPadding() + 6.dp, 12.dp)

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = symH + 6.dp,
                    end = symH + 6.dp,
                    top = symTop + 48.dp,
                    bottom = symBottom + 114.dp,
                ),
        ) {
            val arm = 16.dp.toPx()
            val strokeW = 1.5.dp.toPx()
            val bracketColor = BrutalColors.PureWhite.copy(alpha = 0.42f)
            // Top-left bracket
            drawLine(bracketColor, Offset(0f, 0f), Offset(arm, 0f), strokeW)
            drawLine(bracketColor, Offset(0f, 0f), Offset(0f, arm), strokeW)
            // Top-right bracket
            drawLine(bracketColor, Offset(size.width - arm, 0f), Offset(size.width, 0f), strokeW)
            drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, arm), strokeW)
            // Bottom-left bracket
            drawLine(bracketColor, Offset(0f, size.height), Offset(arm, size.height), strokeW)
            drawLine(bracketColor, Offset(0f, size.height - arm), Offset(0f, size.height), strokeW)
            // Bottom-right bracket
            drawLine(bracketColor, Offset(size.width - arm, size.height), Offset(size.width, size.height), strokeW)
            drawLine(bracketColor, Offset(size.width, size.height - arm), Offset(size.width, size.height), strokeW)

            // Center faint reticle '+'
            val cx = size.width / 2f
            val cy = size.height / 2f
            val cross = 7.dp.toPx()
            val reticleColor = BrutalColors.PureWhite.copy(alpha = 0.28f)
            drawLine(reticleColor, Offset(cx - cross, cy), Offset(cx + cross, cy), 1.2.dp.toPx())
            drawLine(reticleColor, Offset(cx, cy - cross), Offset(cx, cy + cross), 1.2.dp.toPx())
        }

        val soundEngine = LocalNeoSoundEngine.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = symH,
                    end = symH,
                    top = symTop,
                    bottom = symBottom,
                ),
        ) {
            // 1. FLOATING SPLIT TOP BAR: Yellow KONE badge | Cream Title Card | Compact Utility Icons
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NeoIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    containerColor = BrutalColors.WarmOffWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 32.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                )

                // Acid Yellow KONE // PLAY Badge
                Column(
                    modifier = Modifier
                        .neoBrutalBox(
                            backgroundColor = BrutalColors.AcidYellow,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            borderWidth = 2.dp,
                            cornerRadius = 0.dp,
                            shadowOffsetX = 3.dp,
                            shadowOffsetY = 3.dp,
                        )
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "KONE",
                        style = BrutalMonoStyles.SpeedPill,
                        color = BrutalColors.PureBlack,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(
                                    if (state.engine.isPlaying) BrutalColors.NeonGreenTrack else BrutalColors.SignalOrange,
                                )
                                .border(0.8.dp, BrutalColors.PureBlack),
                        )
                        Text(
                            text = if (state.engine.isPlaying) "PLAY" else "PAUSED",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.PureBlack,
                        )
                    }
                }

                // Cream Brutalist Title Slab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .neoBrutalBox(
                            backgroundColor = BrutalColors.WarmOffWhite,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            borderWidth = 2.dp,
                            cornerRadius = 0.dp,
                            shadowOffsetX = 3.dp,
                            shadowOffsetY = 3.dp,
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = state.title.uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = BrutalColors.PureBlack,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Top-Right Compact Utility Cluster (Rotate + PiP + Lock)
                NeoIconButton(
                    icon = Icons.Default.ScreenRotation,
                    contentDescription = "Rotate orientation",
                    onClick = { viewModel.toggleOrientation() },
                    containerColor = BrutalColors.WarmOffWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 32.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                )
                NeoIconButton(
                    icon = Icons.Default.PictureInPictureAlt,
                    contentDescription = "Picture in Picture",
                    onClick = onEnterPip,
                    containerColor = BrutalColors.WarmOffWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 32.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                )
                NeoIconButton(
                    icon = Icons.Default.Lock,
                    contentDescription = "Lock screen",
                    onClick = { viewModel.lockScreen() },
                    containerColor = BrutalColors.PunchPink,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 32.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 3.dp,
                )
            }

            // 2. RIGHT-EDGE FLOATING ACTION CHIPS (Episodes, Next Ep, Chapters/Skip, Shot, Tools — centered vertically!)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val hasMultiQueue = state.queue.items.size > 1
                if (hasMultiQueue) {
                    val epIdx = (state.queue.currentIndex + 1).coerceAtLeast(1)
                    NeoChip(
                        text = if (state.queue.isSeriesQueue) {
                            "EP $epIdx/${state.queue.items.size}"
                        } else {
                            "QUEUE $epIdx/${state.queue.items.size}"
                        },
                        selected = state.showEpisodeDrawer,
                        selectedColor = BrutalColors.AcidYellow,
                        unselectedColor = BrutalColors.AcidYellow,
                        unselectedContentColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        leadingIcon = Icons.Default.VideoLibrary,
                        onClick = { viewModel.toggleEpisodeDrawer() },
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                    )
                }
                if (state.queue.nextItem != null) {
                    NeoChip(
                        text = "NEXT EP",
                        selected = false,
                        unselectedColor = BrutalColors.ElectricMint,
                        unselectedContentColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        leadingIcon = Icons.Default.SkipNext,
                        onClick = { viewModel.playNextEpisode() },
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                    )
                }

                if (state.engine.chapters.isNotEmpty()) {
                    NeoChip(
                        text = "CHAPTERS",
                        selected = false,
                        unselectedColor = BrutalColors.WarmOffWhite,
                        unselectedContentColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        leadingIcon = Icons.Default.Bookmark,
                        onClick = { viewModel.openSheet(PlayerSheet.CHAPTERS) },
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                    )
                } else if (!hasMultiQueue) {
                    NeoChip(
                        text = "+${state.settings.quickSkipSeconds}S",
                        selected = false,
                        unselectedColor = BrutalColors.WarmOffWhite,
                        unselectedContentColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        onClick = { viewModel.quickSkipForward() },
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                    )
                }

                NeoChip(
                    text = "SHOT",
                    selected = false,
                    unselectedColor = BrutalColors.WarmOffWhite,
                    unselectedContentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    leadingIcon = Icons.Default.CameraAlt,
                    onClick = onTakeScreenshot,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                )

                if (!hasMultiQueue) {
                    NeoChip(
                        text = "CLIP",
                        selected = false,
                        unselectedColor = BrutalColors.WarmOffWhite,
                        unselectedContentColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        leadingIcon = Icons.Default.ContentCut,
                        onClick = onQuickTrim,
                        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                    )
                }

                NeoChip(
                    text = "TOOLS",
                    selected = false,
                    unselectedColor = BrutalColors.WarmOffWhite,
                    unselectedContentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    leadingIcon = Icons.Default.Tune,
                    onClick = { viewModel.openSheet(PlayerSheet.QUICK_TOOLS) },
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 4.dp),
                )
            }

            // 3. FLOATING COLOR-BLOCKED BOTTOM STAGE (Centered & safely inset from borders!)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.speedMenuExpanded) {
                    SpeedPopoverBar(
                        currentSpeed = state.engine.playbackSpeed,
                        onNudge = { viewModel.nudgeSpeed(it) },
                        onSelectPreset = { viewModel.setPlaybackSpeed(it) },
                    )
                }

                // Frame step micro-pills neatly above Play bar only while paused
                if (!state.engine.isPlaying) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NeoChip(
                            text = "-1F",
                            selected = false,
                            unselectedColor = BrutalColors.WarmOffWhite,
                            unselectedContentColor = BrutalColors.PureBlack,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            leadingIcon = Icons.Default.SkipPrevious,
                            onClick = { viewModel.stepFrame(forward = false) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        )
                        NeoChip(
                            text = "+1F",
                            selected = false,
                            unselectedColor = BrutalColors.ElectricMint,
                            unselectedContentColor = BrutalColors.PureBlack,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            leadingIcon = Icons.Default.SkipNext,
                            onClick = { viewModel.stepFrame(forward = true) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                // A. Floating Yellow Time Flag + Neon Green Striped Seekbar + Markers
                val durationMs = state.engine.durationMs.coerceAtLeast(1L)
                val displayPosMs = if (state.isScrubbing) state.scrubPositionMs else state.engine.positionMs
                val sliderVal = (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val chapterFracs = remember(state.engine.chapters, durationMs) {
                    state.engine.chapters.map { (it.timeOffsetMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
                }
                val abRange = remember(state.abLoop, durationMs) {
                    val a = state.abLoop.pointAMs
                    val b = state.abLoop.pointBMs
                    if (a != null && b != null && b > a) {
                        (a.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)..
                            (b.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    // Floating Yellow Time Flag tracking playhead thumb cleanly
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                    ) {
                        val flagW = 54.dp
                        val offsetX = ((maxWidth * sliderVal) - (flagW / 2))
                            .coerceIn(0.dp, (maxWidth - flagW).coerceAtLeast(0.dp))
                        Box(
                            modifier = Modifier
                                .offset(x = offsetX)
                                .width(flagW)
                                .neoBrutalBox(
                                    backgroundColor = BrutalColors.AcidYellow,
                                    borderColor = BrutalColors.PureBlack,
                                    shadowColor = BrutalColors.PureBlack,
                                    borderWidth = 1.5.dp,
                                    cornerRadius = 0.dp,
                                    shadowOffsetX = 2.dp,
                                    shadowOffsetY = 2.dp,
                                )
                                .padding(vertical = 1.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = FormatUtils.formatDuration(displayPosMs),
                                style = BrutalMonoStyles.CodecTag,
                                color = BrutalColors.PureBlack,
                            )
                        }
                    }

                    NeoSlider(
                        value = sliderVal,
                        onValueChange = { frac ->
                            val targetMs = (frac * durationMs).toLong()
                            viewModel.updateScrubAbsolute(targetMs, frac)
                        },
                        onValueChangeFinished = {
                            viewModel.commitScrub()
                        },
                        trackHeight = 11.dp,
                        thumbWidth = 14.dp,
                        thumbHeight = 24.dp,
                        chapterFractions = chapterFracs,
                        abRangeFractions = abRange,
                        showBufferHazardStripes = true,
                        modifier = Modifier.fillMaxWidth(),
                        activeTrackColor = BrutalColors.NeonGreenTrack,
                        inactiveTrackColor = BrutalColors.PureWhite.copy(alpha = 0.85f),
                        thumbColor = BrutalColors.AcidYellow,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "00:00",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.PureWhite.copy(alpha = 0.85f),
                        )
                        Text(
                            text = FormatUtils.formatDuration(state.engine.durationMs),
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.PureWhite.copy(alpha = 0.85f),
                        )
                    }
                }

                // B. Symmetrically Centered Color-Blocked Button Row (PLAY dead center!)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isCompactPortrait = maxWidth < 520.dp
                    val subActive = state.subtitleConfig.dualSubEnabled || state.subtitleConfig.primaryOverlayEnabled
                    val onTogglePlay = {
                        if (state.engine.isPlaying) {
                            soundEngine?.play(NeoSound.SOFT_DOWN)
                        } else {
                            soundEngine?.play(NeoSound.POSITIVE)
                        }
                        viewModel.togglePlayPause()
                    }
                    if (isCompactPortrait) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                            ) {
                                SpeedChip(
                                    speed = state.engine.playbackSpeed,
                                    onClick = { viewModel.toggleSpeedMenu() },
                                )
                                PlaybackTransportGroup(
                                    isPlaying = state.engine.isPlaying,
                                    onPrevClick = { viewModel.triggerDoubleTapSeek(isForward = false) },
                                    onPlayPauseClick = onTogglePlay,
                                    onNextClick = { viewModel.triggerDoubleTapSeek(isForward = true) },
                                )
                                LoopChip(
                                    abLoop = state.abLoop,
                                    onClick = { viewModel.cycleAbLoop() },
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            ) {
                                SteppedVolumePill(
                                    volumePercent = state.volumePercent,
                                    voiceBoost = state.voiceBoostEnabled,
                                    onClick = { viewModel.openSheet(PlayerSheet.AUDIO_FX) },
                                )
                                CcChip(
                                    subActive = subActive,
                                    onClick = { viewModel.openSheet(PlayerSheet.SUBTITLES) },
                                )
                                AspectModeChip(
                                    aspectMode = state.engine.aspectMode,
                                    onClick = { viewModel.cycleAspectMode() },
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    SteppedVolumePill(
                                        volumePercent = state.volumePercent,
                                        voiceBoost = state.voiceBoostEnabled,
                                        onClick = { viewModel.openSheet(PlayerSheet.AUDIO_FX) },
                                    )
                                    CcChip(
                                        subActive = subActive,
                                        onClick = { viewModel.openSheet(PlayerSheet.SUBTITLES) },
                                    )
                                    SpeedChip(
                                        speed = state.engine.playbackSpeed,
                                        onClick = { viewModel.toggleSpeedMenu() },
                                    )
                                }
                            }
                            Spacer(Modifier.width(5.dp))
                            PlaybackTransportGroup(
                                isPlaying = state.engine.isPlaying,
                                onPrevClick = { viewModel.triggerDoubleTapSeek(isForward = false) },
                                onPlayPauseClick = onTogglePlay,
                                onNextClick = { viewModel.triggerDoubleTapSeek(isForward = true) },
                            )
                            Spacer(Modifier.width(5.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    LoopChip(
                                        abLoop = state.abLoop,
                                        onClick = { viewModel.cycleAbLoop() },
                                    )
                                    AspectModeChip(
                                        aspectMode = state.engine.aspectMode,
                                        onClick = { viewModel.cycleAspectMode() },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CcChip(
    subActive: Boolean,
    onClick: () -> Unit,
) {
    NeoChip(
        text = "[CC]",
        selected = true,
        selectedColor = BrutalColors.CobaltBlue,
        selectedContentColor = BrutalColors.PureWhite,
        borderColor = if (subActive) BrutalColors.NeonGreenTrack else BrutalColors.PureBlack,
        shadowColor = BrutalColors.PureBlack,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
    )
}

@Composable
private fun SpeedChip(
    speed: Float,
    onClick: () -> Unit,
) {
    NeoChip(
        text = FormatUtils.formatSpeed(speed),
        selected = true,
        selectedColor = BrutalColors.PunchPink,
        selectedContentColor = BrutalColors.PureWhite,
        borderColor = BrutalColors.PureBlack,
        shadowColor = BrutalColors.PureBlack,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
    )
}

@Composable
private fun LoopChip(
    abLoop: com.brutal.vlc.core.model.AbLoopState,
    onClick: () -> Unit,
) {
    NeoChip(
        text = when {
            abLoop.enabled -> "A–B"
            abLoop.pointAMs != null -> "SET B"
            else -> "LOOP"
        },
        selected = true,
        selectedColor = BrutalColors.CyanPop,
        selectedContentColor = BrutalColors.PureBlack,
        borderColor = if (abLoop.pointAMs != null) BrutalColors.AcidYellow else BrutalColors.PureBlack,
        shadowColor = BrutalColors.PureBlack,
        leadingIcon = Icons.Default.Repeat,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
    )
}

@Composable
private fun PlaybackTransportGroup(
    isPlaying: Boolean,
    onPrevClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        NeoIconButton(
            icon = Icons.Default.FastRewind,
            contentDescription = "Back",
            onClick = onPrevClick,
            containerColor = BrutalColors.WarmOffWhite,
            contentColor = BrutalColors.PureBlack,
            borderColor = BrutalColors.PureBlack,
            shadowColor = BrutalColors.PureBlack,
            size = 34.dp,
            iconSize = 18.dp,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
        )
        NeoIconButton(
            icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            onClick = onPlayPauseClick,
            containerColor = BrutalColors.AcidYellow,
            contentColor = BrutalColors.PureBlack,
            borderColor = BrutalColors.PureBlack,
            shadowColor = BrutalColors.PureBlack,
            size = 46.dp,
            iconSize = 24.dp,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
        )
        NeoIconButton(
            icon = Icons.Default.FastForward,
            contentDescription = "Forward",
            onClick = onNextClick,
            containerColor = BrutalColors.WarmOffWhite,
            contentColor = BrutalColors.PureBlack,
            borderColor = BrutalColors.PureBlack,
            shadowColor = BrutalColors.PureBlack,
            size = 34.dp,
            iconSize = 18.dp,
            borderWidth = 2.dp,
            shadowOffset = 3.dp,
        )
    }
}

@Composable
private fun AspectModeChip(
    aspectMode: AspectMode,
    onClick: () -> Unit,
) {
    NeoChip(
        text = aspectMode.label,
        selected = true,
        selectedColor = BrutalColors.SignalOrange,
        selectedContentColor = BrutalColors.PureBlack,
        borderColor = BrutalColors.PureBlack,
        shadowColor = BrutalColors.PureBlack,
        leadingIcon = Icons.Default.AspectRatio,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp),
    )
}

@Composable
private fun SteppedVolumePill(
    volumePercent: Int,
    voiceBoost: Boolean,
    onClick: () -> Unit,
) {
    val activeBars = ((volumePercent.coerceIn(0, 100) / 100f) * 4f).roundToInt().coerceIn(0, 4)
    val barColor = if (volumePercent > 100) BrutalColors.PunchPink else BrutalColors.PureBlack
    NeoCard(
        onClick = onClick,
        backgroundColor = if (voiceBoost) BrutalColors.ElectricMint else BrutalColors.WarmOffWhite,
        borderColor = BrutalColors.PureBlack,
        shadowColor = BrutalColors.PureBlack,
        borderWidth = 2.dp,
        cornerRadius = 0.dp,
        shadowOffset = 3.dp,
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Audio settings",
                tint = BrutalColors.PureBlack,
                modifier = Modifier.size(14.dp),
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (i in 1..4) {
                    val h = (4 + i * 2.5f).dp
                    val filled = i <= activeBars
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(h)
                            .background(if (filled) barColor else BrutalColors.PureBlack.copy(alpha = 0.2f)),
                    )
                }
            }
            Text(
                text = "${volumePercent}%",
                style = BrutalMonoStyles.CodecTag,
                color = if (volumePercent > 100) BrutalColors.PunchPink else BrutalColors.PureBlack,
                modifier = Modifier.padding(start = 2.dp),
            )
        }
    }
}

@Composable
private fun SpeedPopoverBar(
    currentSpeed: Float,
    onNudge: (Float) -> Unit,
    onSelectPreset: (Float) -> Unit,
) {
    val presets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface,
                borderColor = BrutalColors.ElectricMint,
                shadowColor = BrutalColors.PlayerHudShadow,
                borderWidth = 1.5.dp,
                shadowOffsetX = 3.dp,
                shadowOffsetY = 3.dp,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeoIconButton(
                    icon = Icons.Default.Remove,
                    contentDescription = "Decrease speed 0.05x",
                    onClick = { onNudge(-0.05f) },
                    containerColor = BrutalColors.PlayerHudControl,
                    contentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite.copy(alpha = 0.7f),
                    shadowColor = BrutalColors.PlayerHudShadow,
                    size = 34.dp,
                    iconSize = 18.dp,
                    shadowOffset = 2.dp,
                )
                Text(
                    text = FormatUtils.formatSpeed(currentSpeed),
                    style = BrutalMonoStyles.SpeedPill,
                    color = BrutalColors.AcidYellow,
                )
                NeoIconButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Increase speed 0.05x",
                    onClick = { onNudge(+0.05f) },
                    containerColor = BrutalColors.PlayerHudControl,
                    contentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite.copy(alpha = 0.7f),
                    shadowColor = BrutalColors.PlayerHudShadow,
                    size = 34.dp,
                    iconSize = 18.dp,
                    shadowOffset = 2.dp,
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                presets.forEach { preset ->
                    val active = abs(currentSpeed - preset) < 0.02f
                    NeoChip(
                        text = FormatUtils.formatSpeed(preset),
                        selected = active,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { onSelectPreset(preset) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TracksAndDecoderSheet(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Decoder & Video Scaling",
        onDismiss = onDismiss,
        headerColor = BrutalColors.AcidYellow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "HARDWARE / SOFTWARE DECODER",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.AcidYellow,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DecoderMode.entries.forEach { mode ->
                    NeoChip(
                        text = mode.label,
                        selected = mode == state.engine.decoderMode,
                        selectedColor = BrutalColors.ElectricMint.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { viewModel.switchDecoder(mode) },
                    )
                }
            }
            Text(
                text = state.engine.decoderMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = BrutalColors.MutedLight,
            )

            Text(
                text = "ASPECT RATIO",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.AcidYellow,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    AspectMode.FIT,
                    AspectMode.FILL,
                    AspectMode.CROP_16_9,
                    AspectMode.CROP_4_3,
                    AspectMode.ORIGINAL,
                ).forEach { mode ->
                    NeoChip(
                        text = mode.label,
                        selected = state.engine.aspectMode == mode,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { viewModel.engine.setAspectMode(mode) },
                    )
                }
            }

            if (state.engine.videoInfo.width > 0) {
                Text(
                    text = "STREAM: ${state.engine.videoInfo.width}x${state.engine.videoInfo.height} • ${state.engine.videoInfo.codec} • ${String.format(Locale.US, "%.2f", state.engine.videoInfo.fps)} FPS",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.MutedLight,
                )
            }
        }
    }
}

@Composable
private fun SubtitlesWorkflowSheet(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onPickSubFile: (isSecondary: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Subtitles",
        onDismiss = onDismiss,
        headerColor = BrutalColors.AcidYellow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Subtitle Tracks + Choose File
            Text(
                text = "CAPTIONS",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.AcidYellow,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoButton(
                    text = "CHOOSE FILE",
                    leadingIcon = Icons.Default.FolderOpen,
                    containerColor = BrutalColors.PureWhite,
                    onClick = { onPickSubFile(false) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                )
                NeoButton(
                    text = "ADJUST TIMING",
                    containerColor = BrutalColors.ElectricMint,
                    onClick = { viewModel.setLiveSubSyncBarVisible(true) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                )
            }

            if (state.primarySubName != null) {
                NeoCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = BrutalColors.ElectricMint.copy(alpha = 0.82f),
                    borderColor = BrutalColors.PureBlack,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Text(
                        text = "Active File: ${state.primarySubName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrutalColors.PureBlack,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (state.engine.subtitleTracks.isNotEmpty()) {
                val noneSelected = state.engine.subtitleTracks.none { it.selected } &&
                    !state.subtitleConfig.primaryOverlayEnabled
                NeoCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        viewModel.setPrimaryOverlayEnabled(false)
                        viewModel.selectSubtitleTrack(-1)
                    },
                    backgroundColor = if (noneSelected) BrutalColors.AcidYellow.copy(alpha = 0.85f) else BrutalColors.PlayerHudControl,
                    borderColor = if (noneSelected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Text(
                        text = "Off",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (noneSelected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                    )
                }

                state.engine.subtitleTracks.filter { it.id >= 0 }.forEach { sub ->
                    val cleanName = sub.name
                        .removePrefix("Track ")
                        .replace("Disable", "Off")
                    NeoCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.selectSubtitleTrack(sub.id) },
                        backgroundColor = if (sub.selected) BrutalColors.AcidYellow.copy(alpha = 0.85f) else BrutalColors.PlayerHudControl,
                        borderColor = if (sub.selected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Text(
                            text = cleanName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (sub.selected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                        )
                    }
                }
            }

            // 2. Simple Appearance Controls
            Text(
                text = "TEXT SIZE",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.ElectricMint,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0.8f to "Small",
                    1.0f to "Normal",
                    1.3f to "Large",
                    1.65f to "Extra",
                ).forEach { (scale, label) ->
                    NeoChip(
                        text = label,
                        selected = abs(state.subtitleConfig.fontScale - scale) < 0.12f,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { viewModel.setSubtitleScale(scale) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                text = "Drag subtitles directly up or down on the video to move them.",
                style = MaterialTheme.typography.bodySmall,
                color = BrutalColors.MutedLight,
            )

            // 3. Optional Dual Subtitles Toggle (Hidden until needed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Two Languages (Dual Subtitles)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrutalColors.PureWhite,
                )
                NeoChip(
                    text = if (state.subtitleConfig.dualSubEnabled) "ON" else "OFF",
                    selected = state.subtitleConfig.dualSubEnabled,
                    selectedColor = BrutalColors.ElectricMint.copy(alpha = 0.85f),
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.toggleDualSubtitles() },
                )
            }

            if (state.subtitleConfig.dualSubEnabled) {
                NeoButton(
                    text = state.secondarySubName?.let { "2ND: $it" } ?: "PICK 2ND SUBTITLE FILE",
                    leadingIcon = Icons.Default.FolderOpen,
                    containerColor = BrutalColors.ElectricMint,
                    onClick = { onPickSubFile(true) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            // 4. Online Download Search
            Text(
                text = "DOWNLOAD ONLINE",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.AcidYellow,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoTextField(
                    value = state.onlineSearchQuery,
                    onValueChange = viewModel::updateOnlineSubQuery,
                    placeholder = "Search movie or episode...",
                    leadingIcon = Icons.Default.Search,
                    modifier = Modifier.weight(1f),
                )
                NeoIconButton(
                    icon = Icons.Default.Search,
                    contentDescription = "Search subtitles",
                    onClick = { viewModel.searchOnlineSubtitles() },
                    containerColor = BrutalColors.AcidYellow,
                    contentColor = BrutalColors.PureBlack,
                )
            }

            if (state.isSearchingOnlineSubs) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = BrutalColors.AcidYellow,
                    strokeWidth = 2.5.dp,
                )
            }

            state.onlineSubError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = BrutalColors.PunchPink,
                )
            }

            state.onlineSubResults.forEach { res ->
                NeoCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = BrutalColors.PlayerHudControl,
                    borderColor = BrutalColors.PureWhite,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = res.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                color = BrutalColors.PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = res.language.uppercase(),
                                style = BrutalMonoStyles.CodecTag,
                                color = BrutalColors.MutedLight,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        NeoChip(
                            text = if (state.downloadingSubFileId == res.fileId) "..." else "APPLY",
                            selected = true,
                            selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                            leadingIcon = Icons.Default.Download,
                            onClick = { viewModel.downloadOnlineSubtitle(res, asSecondary = false) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChaptersSheet(
    state: PlayerUiState,
    onSelectChapter: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Chapters",
        onDismiss = onDismiss,
        headerColor = BrutalColors.ElectricMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.engine.chapters.forEach { chapter ->
                val active = chapter.index == state.engine.currentChapterIndex
                NeoCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onSelectChapter(chapter.index) },
                    backgroundColor = if (active) BrutalColors.AcidYellow else BrutalColors.CharcoalCard,
                    borderColor = if (active) BrutalColors.PureBlack else BrutalColors.PureWhite,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${chapter.index + 1}. ${chapter.name}",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (active) BrutalColors.PureBlack else BrutalColors.PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        NeoChip(
                            text = FormatUtils.formatDuration(chapter.timeOffsetMs),
                            selected = true,
                            selectedColor = if (active) BrutalColors.PureBlack else BrutalColors.ElectricMint,
                            selectedContentColor = if (active) BrutalColors.AcidYellow else BrutalColors.PureBlack,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioFxSheet(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Audio & Voice",
        onDismiss = onDismiss,
        headerColor = BrutalColors.ElectricMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Exact 1%-precision Volume Control + Swipe Lock
            NeoCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = BrutalColors.PlayerHudControl,
                borderColor = BrutalColors.PureWhite,
                contentPadding = PaddingValues(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "EXACT VOLUME // ${state.volumePercent}%",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.ElectricMint,
                        )
                        NeoChip(
                            text = if (state.settings.volumeGestureLocked) "SWIPE LOCKED" else "LOCK SWIPE",
                            selected = state.settings.volumeGestureLocked,
                            selectedColor = BrutalColors.AcidYellow,
                            unselectedColor = BrutalColors.PlayerHudSurface,
                            unselectedContentColor = BrutalColors.PureWhite,
                            borderColor = BrutalColors.PureWhite,
                            leadingIcon = if (state.settings.volumeGestureLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            onClick = { viewModel.toggleVolumeGestureLock() },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NeoButton(
                            text = "-5%",
                            containerColor = BrutalColors.WarmOffWhite,
                            onClick = { viewModel.nudgeVolumePercent(-5) },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "-1%",
                            containerColor = BrutalColors.AcidYellow,
                            onClick = { viewModel.nudgeVolumePercent(-1) },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "+1%",
                            containerColor = BrutalColors.AcidYellow,
                            onClick = { viewModel.nudgeVolumePercent(+1) },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "+5%",
                            containerColor = BrutalColors.ElectricMint,
                            onClick = { viewModel.nudgeVolumePercent(+5) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            NeoCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.toggleVoiceBoost() },
                backgroundColor = if (state.voiceBoostEnabled) BrutalColors.ElectricMint.copy(alpha = 0.85f) else BrutalColors.PlayerHudControl,
                borderColor = if (state.voiceBoostEnabled) BrutalColors.PureBlack else BrutalColors.PureWhite,
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Clear Voice (Night Mode)",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (state.voiceBoostEnabled) BrutalColors.PureBlack else BrutalColors.PureWhite,
                        )
                        Text(
                            text = "Makes quiet speech clearer & softens loud explosions",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.voiceBoostEnabled) BrutalColors.PureBlack else BrutalColors.MutedLight,
                        )
                    }
                    NeoChip(
                        text = if (state.voiceBoostEnabled) "ON" else "OFF",
                        selected = state.voiceBoostEnabled,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                    )
                }
            }

            if (state.engine.audioTracks.isNotEmpty()) {
                Text(
                    text = "SOUND TRACKS",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.AcidYellow,
                )
                state.engine.audioTracks.forEach { track ->
                    NeoCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { viewModel.selectAudioTrack(track.id) },
                        backgroundColor = if (track.selected) BrutalColors.AcidYellow.copy(alpha = 0.85f) else BrutalColors.PlayerHudControl,
                        borderColor = if (track.selected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Text(
                            text = track.name.removePrefix("Track "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (track.selected) BrutalColors.PureBlack else BrutalColors.PureWhite,
                        )
                    }
                }
            }

            val delaySecStr = if (state.engine.audioDelayMs == 0L) {
                "In sync"
            } else {
                String.format(Locale.US, "%+.2fs", state.engine.audioDelayMs / 1000f)
            }
            Text(
                text = "AUDIO TIMING ($delaySecStr)",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.AcidYellow,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoChip(
                    text = "-0.1s",
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.adjustAudioDelay(-100L) },
                )
                NeoChip(
                    text = "-0.05s",
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.adjustAudioDelay(-50L) },
                )
                NeoChip(
                    text = "RESET",
                    selected = state.engine.audioDelayMs == 0L,
                    selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                    onClick = { viewModel.adjustAudioDelay(0L, reset = true) },
                )
                NeoChip(
                    text = "+0.05s",
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.adjustAudioDelay(+50L) },
                )
                NeoChip(
                    text = "+0.1s",
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.adjustAudioDelay(+100L) },
                )
            }

            if (state.engine.equalizerPresets.isNotEmpty()) {
                Text(
                    text = "SOUND PRESETS",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.ElectricMint,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NeoChip(
                        text = "FLAT",
                        selected = !state.voiceBoostEnabled && state.engine.activeEqualizerPreset < 0,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { viewModel.selectEqualizerPreset(null) },
                    )
                    state.engine.equalizerPresets.forEach { preset ->
                        NeoChip(
                            text = preset.name.uppercase(),
                            selected = !state.voiceBoostEnabled && state.engine.activeEqualizerPreset == preset.index,
                            selectedColor = BrutalColors.ElectricMint.copy(alpha = 0.85f),
                            unselectedColor = BrutalColors.PlayerHudControl,
                            unselectedContentColor = BrutalColors.PureWhite,
                            borderColor = BrutalColors.PureWhite,
                            onClick = { viewModel.selectEqualizerPreset(preset.index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolsSheet(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onTakeScreenshot: () -> Unit,
    onQuickTrim: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "More Tools",
        onDismiss = onDismiss,
        headerColor = BrutalColors.AcidYellow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.queue.items.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NeoButton(
                        text = "PREV EP",
                        leadingIcon = Icons.Default.SkipPrevious,
                        containerColor = if (state.queue.previousItem != null) {
                            BrutalColors.WarmOffWhite
                        } else {
                            BrutalColors.PlayerHudControl
                        },
                        enabled = state.queue.previousItem != null,
                        onClick = {
                            viewModel.closeSheet()
                            viewModel.playPreviousEpisode()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    NeoButton(
                        text = "EPISODES",
                        leadingIcon = Icons.Default.VideoLibrary,
                        containerColor = BrutalColors.AcidYellow,
                        onClick = { viewModel.toggleEpisodeDrawer() },
                        modifier = Modifier.weight(1f),
                    )
                    NeoButton(
                        text = "NEXT EP",
                        leadingIcon = Icons.Default.SkipNext,
                        containerColor = if (state.queue.nextItem != null) {
                            BrutalColors.ElectricMint
                        } else {
                            BrutalColors.PlayerHudControl
                        },
                        enabled = state.queue.nextItem != null,
                        onClick = {
                            viewModel.closeSheet()
                            viewModel.playNextEpisode()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                NeoChip(
                    text = if (state.settings.autoPlayNextInFolder) {
                        "AUTOPLAY NEXT EPISODE: ON"
                    } else {
                        "AUTOPLAY NEXT EPISODE: OFF"
                    },
                    selected = state.settings.autoPlayNextInFolder,
                    selectedColor = BrutalColors.ElectricMint,
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite,
                    onClick = { viewModel.toggleAutoPlayNextEpisode() },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoButton(
                    text = "SKIP +${state.settings.quickSkipSeconds}S",
                    containerColor = BrutalColors.ElectricMint,
                    onClick = {
                        viewModel.quickSkipForward()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                NeoButton(
                    text = "SCREENSHOT",
                    leadingIcon = Icons.Default.CameraAlt,
                    containerColor = BrutalColors.AcidYellow,
                    onClick = onTakeScreenshot,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoButton(
                    text = when {
                        state.abLoop.enabled -> "STOP A–B"
                        state.abLoop.pointAMs != null -> "SET B"
                        else -> "REPEAT A–B"
                    },
                    leadingIcon = Icons.Default.Repeat,
                    containerColor = if (state.abLoop.pointAMs != null) {
                        BrutalColors.ElectricMint
                    } else {
                        BrutalColors.PureWhite
                    },
                    onClick = { viewModel.cycleAbLoop() },
                    modifier = Modifier.weight(1f),
                )
                NeoButton(
                    text = if (state.audioOnlyMode) "SHOW VIDEO" else "AUDIO ONLY",
                    leadingIcon = Icons.Default.Headphones,
                    containerColor = if (state.audioOnlyMode) {
                        BrutalColors.PunchPink
                    } else {
                        BrutalColors.PureWhite
                    },
                    onClick = { viewModel.toggleAudioOnly() },
                    modifier = Modifier.weight(1f),
                )
            }

            NeoButton(
                text = "TRIM & SAVE CLIP",
                leadingIcon = Icons.Default.ContentCut,
                containerColor = BrutalColors.ElectricMint,
                onClick = onQuickTrim,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "VIDEO MODE (USE SW IF STUTTERING)",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalColors.MutedLight,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DecoderMode.entries.forEach { mode ->
                    NeoChip(
                        text = mode.label,
                        selected = mode == state.engine.decoderMode,
                        selectedColor = BrutalColors.AcidYellow.copy(alpha = 0.85f),
                        unselectedColor = BrutalColors.PlayerHudControl,
                        unselectedContentColor = BrutalColors.PureWhite,
                        borderColor = BrutalColors.PureWhite,
                        onClick = { viewModel.switchDecoder(mode) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTrimSheet(
    state: PlayerUiState,
    onMarkStart: () -> Unit,
    onMarkEnd: () -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Save Video Clip",
        onDismiss = onDismiss,
        headerColor = BrutalColors.ElectricMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val clipDurMs = (state.trimEndMs - state.trimStartMs).coerceAtLeast(0L)
            Text(
                text = "Pick start & end times to save a clip to your Gallery (Movies/KONE).",
                style = MaterialTheme.typography.bodySmall,
                color = BrutalColors.MutedLight,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeoCard(
                    modifier = Modifier.weight(1f),
                    backgroundColor = BrutalColors.PlayerHudControl,
                    borderColor = BrutalColors.PureWhite,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "START",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.ElectricMint,
                        )
                        Text(
                            text = FormatUtils.formatDuration(state.trimStartMs),
                            style = BrutalMonoStyles.BigHudMetric,
                            color = BrutalColors.PureWhite,
                        )
                    }
                }
                NeoCard(
                    modifier = Modifier.weight(1f),
                    backgroundColor = BrutalColors.PlayerHudControl,
                    borderColor = BrutalColors.PureWhite,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "END",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.PunchPink,
                        )
                        Text(
                            text = FormatUtils.formatDuration(state.trimEndMs),
                            style = BrutalMonoStyles.BigHudMetric,
                            color = BrutalColors.PureWhite,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeoButton(
                    text = "START (${FormatUtils.formatDuration(state.engine.positionMs)})",
                    containerColor = BrutalColors.PureWhite,
                    onClick = onMarkStart,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                )
                NeoButton(
                    text = "END (${FormatUtils.formatDuration(state.engine.positionMs)})",
                    containerColor = BrutalColors.PureWhite,
                    onClick = onMarkEnd,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
                )
            }

            NeoButton(
                text = if (state.isExportingTrim) {
                    "SAVING CLIP..."
                } else {
                    "SAVE CLIP (${FormatUtils.formatDuration(clipDurMs)})"
                },
                leadingIcon = Icons.Default.ContentCut,
                containerColor = BrutalColors.AcidYellow,
                enabled = !state.isExportingTrim && clipDurMs >= 500L,
                onClick = onExport,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AudioOnlyCanvasOverlay(
    title: String,
    codec: String,
    isPlaying: Boolean,
    onSwitchToVideo: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BrutalColors.AmoledBlack)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        NeoCard(
            backgroundColor = BrutalColors.PlayerHudSheet,
            borderColor = BrutalColors.ElectricMint,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = null,
                    tint = BrutalColors.ElectricMint,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = if (isPlaying) "BACKGROUND AUDIO ACTIVE" else "BACKGROUND AUDIO PAUSED",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.AcidYellow,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalColors.PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (codec.isNotBlank()) {
                    NeoChip(text = codec, selected = true, selectedColor = BrutalColors.ElectricMint)
                }
                NeoButton(
                    text = "RESTORE VIDEO",
                    containerColor = BrutalColors.AcidYellow,
                    onClick = onSwitchToVideo,
                )
            }
        }
    }
}
