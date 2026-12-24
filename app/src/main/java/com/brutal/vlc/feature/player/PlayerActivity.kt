package com.brutal.vlc.feature.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.security.SecurityValidators
import com.brutal.vlc.core.ui.applyDisplayRefreshRate
import com.brutal.vlc.ui.theme.BrutalVlcTheme
import java.io.File

class PlayerActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels {
        val container = (application as BrutalVlcApp).container
        PlayerViewModel.Factory(
            appContext = applicationContext,
            engine = container.playbackEngine,
            watchHistoryDao = container.database.watchHistoryDao(),
            folderPreferenceDao = container.database.folderPreferenceDao(),
            openSubtitlesRepository = container.openSubtitlesRepository,
            captureManager = container.mediaCaptureManager,
            settingsRepository = container.settingsRepository,
            localMediaRepository = container.localMediaRepository,
            playbackQueueManager = container.playbackQueueManager,
        )
    }

    private var isInPipMode by mutableStateOf(false)
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var resumeOnAudioFocusGain: Boolean = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val eng = viewModel.engine
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, -> {
                if (eng.state.value.isPlaying) {
                    resumeOnAudioFocusGain = (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                    eng.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Keep playback active cleanly; system ducks transient sounds automatically
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnAudioFocusGain && !eng.state.value.isPlaying) {
                    resumeOnAudioFocusGain = false
                    eng.play()
                }
            }
        }
    }

    private val noisyAudioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                viewModel.engine.pause()
            }
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            when (intent.getIntExtra(EXTRA_PIP_TYPE, 0)) {
                PIP_REWIND -> viewModel.engine.seekBy(-10_000L, fast = true)
                PIP_PLAY_PAUSE -> viewModel.togglePlayPause()
                PIP_FORWARD -> viewModel.engine.seekBy(10_000L, fast = true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPipMode) {
                setPictureInPictureParams(buildPipParams(viewModel.uiState.value.engine.isPlaying))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        enableImmersiveMode()
        ContextCompat.registerReceiver(
            this,
            pipReceiver,
            IntentFilter(ACTION_PIP_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            noisyAudioReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // On process-death recreation, let Room's latest saved position beat any stale launch Intent extra
        handlePlaybackIntent(intent, ignoreExplicitStart = savedInstanceState != null)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.settings.highRefreshRateEnabled) {
                applyDisplayRefreshRate(uiState.settings.highRefreshRateEnabled)
            }

            LaunchedEffect(uiState.shouldCloseOnComplete) {
                if (uiState.shouldCloseOnComplete && !isFinishing) {
                    viewModel.persistWatchProgress(forceCompleted = true)
                    if (!uiState.audioOnlyMode) {
                        abandonVideoAudioFocus()
                        viewModel.engine.release()
                    }
                    finish()
                }
            }

            LaunchedEffect(uiState.brightnessLevel) {
                val lp = window.attributes
                lp.screenBrightness = if (uiState.brightnessLevel <= 0f) {
                    0.01f
                } else {
                    uiState.brightnessLevel.coerceIn(0.01f, 1.0f)
                }
                window.attributes = lp
            }

            LaunchedEffect(uiState.engine.isPlaying) {
                if (uiState.engine.isPlaying) {
                    requestVideoAudioFocus()
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPipMode) {
                    runCatching { setPictureInPictureParams(buildPipParams(uiState.engine.isPlaying)) }
                }
            }

            LaunchedEffect(uiState.isLandscapeLocked) {
                requestedOrientation = if (uiState.isLandscapeLocked) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                }
            }

            BrutalVlcTheme(darkTheme = true, hudMode = true) {
                PlayerScreen(
                    state = uiState,
                    viewModel = viewModel,
                    isInPipMode = isInPipMode,
                    onBack = {
                        viewModel.persistWatchProgress()
                        if (!uiState.audioOnlyMode) {
                            abandonVideoAudioFocus()
                            viewModel.engine.release()
                        }
                        finish()
                    },
                    onEnterPip = { enterPipIfSupported() },
                    onTakeScreenshot = { viewModel.takeFullResScreenshot() },
                    onQuickTrim = { viewModel.openQuickTrimSheet() },
                )
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipReceiver) }
        runCatching { unregisterReceiver(noisyAudioReceiver) }
        if (isFinishing && !isChangingConfigurations && !viewModel.isAudioOnlyActive()) {
            abandonVideoAudioFocus()
            viewModel.engine.release()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePlaybackIntent(intent, ignoreExplicitStart = false)
    }

    override fun onResume() {
        super.onResume()
        viewModel.setActivityForeground(true)
        viewModel.syncSystemVolumeLive()
        applyDisplayRefreshRate(viewModel.uiState.value.settings.highRefreshRateEnabled)
    }

    override fun onPause() {
        super.onPause()
        viewModel.setActivityForeground(false)
        viewModel.persistWatchProgress()
        val leavingWithoutPipOrAudio = !isInPictureInPictureMode && !isInPipMode && !viewModel.isAudioOnlyActive()
        if (leavingWithoutPipOrAudio && !isChangingConfigurations) {
            viewModel.engine.pause()
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.persistWatchProgress()
    }

    private fun requestVideoAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun abandonVideoAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusListener)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val ui = viewModel.uiState.value
        if (ui.engine.isPlaying && !ui.audioOnlyMode) {
            enterPipIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            !isFinishing &&
            !isDestroyed
        ) {
            val isPlaying = viewModel.uiState.value.engine.isPlaying
            runCatching { enterPictureInPictureMode(buildPipParams(isPlaying)) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(isPlaying: Boolean): PictureInPictureParams {
        val info = viewModel.uiState.value.engine.videoInfo
        val ratio = if (info.width > 0 && info.height > 0) {
            Rational(info.width.coerceAtLeast(1), info.height.coerceAtLeast(1))
        } else {
            Rational(16, 9)
        }

        val actions = listOf(
            createPipAction(
                iconRes = android.R.drawable.ic_media_rew,
                title = "-10s",
                controlType = PIP_REWIND,
            ),
            createPipAction(
                iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                title = if (isPlaying) "Pause" else "Play",
                controlType = PIP_PLAY_PAUSE,
            ),
            createPipAction(
                iconRes = android.R.drawable.ic_media_ff,
                title = "+10s",
                controlType = PIP_FORWARD,
            ),
        )

        return PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .setActions(actions)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun createPipAction(iconRes: Int, title: String, controlType: Int): RemoteAction {
        val pending = PendingIntent.getBroadcast(
            this,
            controlType,
            Intent(ACTION_PIP_CONTROL).setPackage(packageName).putExtra(EXTRA_PIP_TYPE, controlType),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return RemoteAction(
            Icon.createWithResource(this, iconRes),
            title,
            title,
            pending,
        )
    }

    private fun handlePlaybackIntent(intent: Intent?, ignoreExplicitStart: Boolean) {
        val rawUri = resolveTargetUri(intent) ?: return
        val targetUri = sanitizePlaybackUri(rawUri) ?: return
        val rawTitle = intent?.getStringExtra(EXTRA_TITLE)
            ?: targetUri.lastPathSegment
            ?: "Video Stream"
        val title = SecurityValidators.sanitizeControlChars(
            SecurityValidators.redactUrlCredentials(rawTitle),
            maxLen = 256,
        ).ifBlank { "Video Stream" }
        val folderPath = SecurityValidators.sanitizeControlChars(
            intent?.getStringExtra(EXTRA_FOLDER_PATH).orEmpty(),
            maxLen = 1024,
        )
        val startPosMs = (intent?.getLongExtra(EXTRA_START_POSITION_MS, 0L) ?: 0L).coerceAtLeast(0L)
        val audioOnly = intent?.getBooleanExtra(EXTRA_AUDIO_ONLY, false) ?: false
        val openSheet = SecurityValidators.sanitizeOpenSheet(intent?.getStringExtra(EXTRA_OPEN_SHEET))

        viewModel.startPlayback(
            uri = targetUri,
            title = title,
            folderPath = folderPath,
            explicitStartMs = startPosMs,
            audioOnly = audioOnly,
            openSheet = openSheet,
            ignoreExplicitStart = ignoreExplicitStart,
        )
    }

    private fun sanitizePlaybackUri(uri: Uri): Uri? {
        val scheme = uri.scheme?.lowercase()
        if (!SecurityValidators.isSafeMediaScheme(scheme)) return null
        if (scheme == "content" && uri.authority.equals("$packageName.provider", ignoreCase = true)) {
            return null
        }
        if (scheme == "file" || scheme == null) {
            val rawPath = uri.path ?: return null
            val canonical = runCatching { File(rawPath).canonicalPath }.getOrNull() ?: return null
            val privateDirs = listOfNotNull(
                runCatching { filesDir.canonicalPath }.getOrNull(),
                runCatching { cacheDir.canonicalPath }.getOrNull(),
                runCatching { dataDir.canonicalPath }.getOrNull(),
            )
            if (SecurityValidators.isPrivateAppPath(canonical, packageName, privateDirs)) {
                return null
            }
        }
        return uri
    }

    private fun resolveTargetUri(intent: Intent?): Uri? {
        if (intent == null) return null
        if (intent.data != null) return intent.data
        if (intent.action == Intent.ACTION_SEND) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        }
        return null
    }

    private fun enableImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_FOLDER_PATH = "extra_folder_path"
        const val EXTRA_START_POSITION_MS = "extra_start_position_ms"
        const val EXTRA_AUDIO_ONLY = "extra_audio_only"
        const val EXTRA_OPEN_SHEET = "extra_open_sheet"

        private const val ACTION_PIP_CONTROL = "com.brutal.vlc.PIP_CONTROL"
        private const val EXTRA_PIP_TYPE = "extra_pip_type"
        private const val PIP_REWIND = 1
        private const val PIP_PLAY_PAUSE = 2
        private const val PIP_FORWARD = 3

        fun createLaunchIntent(
            context: Context,
            uri: Uri,
            title: String? = null,
            folderPath: String? = null,
            startPositionMs: Long = 0L,
            audioOnly: Boolean = false,
            openSheet: String? = null,
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = uri
            if (title != null) putExtra(EXTRA_TITLE, title)
            if (folderPath != null) putExtra(EXTRA_FOLDER_PATH, folderPath)
            putExtra(EXTRA_START_POSITION_MS, startPositionMs)
            putExtra(EXTRA_AUDIO_ONLY, audioOnly)
            if (openSheet != null) putExtra(EXTRA_OPEN_SHEET, openSheet)
        }
    }
}
