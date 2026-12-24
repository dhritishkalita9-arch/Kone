package com.brutal.vlc.core.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.session.MediaButtonReceiver
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.security.SecurityValidators
import com.brutal.vlc.feature.player.PlayerActivity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground MediaBrowserServiceCompat + MediaSessionCompat for uninterrupted
 * background audio playback and lock-screen / headset transport controls.
 */
class PlaybackService : MediaBrowserServiceCompat() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: LibVlcPlaybackEngine
    private lateinit var audioManager: AudioManager
    private lateinit var mediaSession: MediaSessionCompat
    private var collectorJob: Job? = null

    private var currentTitle: String = "KONE Audio"
    private var currentUri: String = ""
    private var currentFolder: String = ""
    private var focusRequest: AudioFocusRequest? = null
    private var lastMetadataKey: Triple<String, Long, Boolean>? = null
    private var lastNotificationKey: String? = null
    private var lastStatePushMs: Long = 0L
    private var lastStatePlaying: Boolean? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, -> {
                if (::engine.isInitialized && engine.state.value.isPlaying) {
                    engine.pause()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (::engine.isInitialized) {
                    engine.setEngineVolume(engine.state.value.engineVolume.coerceAtLeast(100))
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        engine = (application as BrutalVlcApp).container.playbackEngine
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        mediaSession = MediaSessionCompat(this, "BrutalVlcSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    requestAudioFocus()
                    engine.play()
                }

                override fun onPause() {
                    engine.pause()
                }

                override fun onStop() {
                    stopPlaybackService()
                }

                override fun onSeekTo(pos: Long) {
                    engine.seekTo(pos, fast = false)
                }

                override fun onFastForward() {
                    engine.seekBy(10_000L, fast = true)
                }

                override fun onRewind() {
                    engine.seekBy(-10_000L, fast = true)
                }
            })
            isActive = true
        }
        sessionToken = mediaSession.sessionToken

        collectorJob = serviceScope.launch {
            engine.state.collect { st ->
                val nowMs = System.currentTimeMillis()
                val stateChanged = lastStatePlaying != st.isPlaying
                if (stateChanged || nowMs - lastStatePushMs >= 2_000L) {
                    lastStatePushMs = nowMs
                    lastStatePlaying = st.isPlaying
                    syncMediaSession(st)
                }
                val notifKey = "$currentTitle|${st.isPlaying}|${st.playbackSpeed}|${st.durationMs}"
                if ((st.isPrepared || st.isPlaying) && notifKey != lastNotificationKey) {
                    lastNotificationKey = notifKey
                    postForegroundNotification(st)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        MediaButtonReceiver.handleIntent(mediaSession, intent)

        when (intent?.action) {
            ACTION_START_FOREGROUND -> {
                intent.getStringExtra(EXTRA_TITLE)?.let {
                    currentTitle = SecurityValidators.sanitizeControlChars(
                        SecurityValidators.redactUrlCredentials(it),
                        maxLen = 256,
                    ).ifBlank { currentTitle }
                }
                intent.getStringExtra(EXTRA_URI)?.let { raw ->
                    val parsed = runCatching { Uri.parse(raw) }.getOrNull()
                    val isSafe = parsed != null &&
                        SecurityValidators.isSafeMediaScheme(parsed.scheme) &&
                        !(parsed.scheme.equals("content", ignoreCase = true) &&
                            parsed.authority.equals("$packageName.provider", ignoreCase = true)) &&
                        !isPrivateFileUri(parsed)
                    if (isSafe) {
                        currentUri = raw
                    }
                }
                intent.getStringExtra(EXTRA_FOLDER)?.let {
                    currentFolder = SecurityValidators.sanitizeControlChars(it, maxLen = 1024)
                }
                requestAudioFocus()
                postForegroundNotification(engine.state.value)
            }
            ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            ACTION_SEEK_BACK -> engine.seekBy(-10_000L, fast = true)
            ACTION_SEEK_FWD -> engine.seekBy(10_000L, fast = true)
            ACTION_STOP_SERVICE -> stopPlaybackService()
        }

        return START_STICKY
    }

    private fun isPrivateFileUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "file" && scheme != null) return false
        val canonical = runCatching { File(uri.path ?: return true).canonicalPath }.getOrNull() ?: return true
        val privateDirs = listOfNotNull(
            runCatching { filesDir.canonicalPath }.getOrNull(),
            runCatching { cacheDir.canonicalPath }.getOrNull(),
            runCatching { dataDir.canonicalPath }.getOrNull(),
        )
        return SecurityValidators.isPrivateAppPath(canonical, packageName, privateDirs)
    }

    private fun stopPlaybackService() {
        engine.pause()
        abandonAudioFocus()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    private fun syncMediaSession(st: PlaybackEngineState) {
        val stateCode = if (st.isPlaying) {
            PlaybackStateCompat.STATE_PLAYING
        } else if (st.isBuffering) {
            PlaybackStateCompat.STATE_BUFFERING
        } else {
            PlaybackStateCompat.STATE_PAUSED
        }

        val pbState = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_STOP or
                    PlaybackStateCompat.ACTION_SEEK_TO or
                    PlaybackStateCompat.ACTION_FAST_FORWARD or
                    PlaybackStateCompat.ACTION_REWIND,
            )
            .setState(stateCode, st.positionMs, st.playbackSpeed)
            .build()
        mediaSession.setPlaybackState(pbState)

        val metaKey = Triple(currentTitle, st.durationMs, st.isPlaying)
        if (metaKey != lastMetadataKey) {
            lastMetadataKey = metaKey
            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, currentTitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "KONE Background Audio")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, st.durationMs)
                .build()
            mediaSession.setMetadata(metadata)
        }
    }

    private fun postForegroundNotification(st: PlaybackEngineState) {
        val openPlayerIntent = if (currentUri.isNotBlank()) {
            PlayerActivity.createLaunchIntent(
                context = this,
                uri = Uri.parse(currentUri),
                title = currentTitle,
                folderPath = currentFolder,
                startPositionMs = st.positionMs,
                audioOnly = true,
            )
        } else {
            Intent(this, PlayerActivity::class.java)
        }.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val contentPending = PendingIntent.getActivity(
            this,
            100,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rewPending = PendingIntent.getService(
            this,
            101,
            Intent(this, PlaybackService::class.java).setAction(ACTION_SEEK_BACK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val playPausePending = PendingIntent.getService(
            this,
            102,
            Intent(this, PlaybackService::class.java).setAction(ACTION_PLAY_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val fwdPending = PendingIntent.getService(
            this,
            103,
            Intent(this, PlaybackService::class.java).setAction(ACTION_SEEK_FWD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPending = PendingIntent.getService(
            this,
            104,
            Intent(this, PlaybackService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val playPauseIcon = if (st.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }

        val notification = NotificationCompat.Builder(this, BrutalVlcApp.PLAYBACK_CHANNEL_ID)
            .setContentTitle(currentTitle)
            .setContentText(if (st.isPlaying) "Playing in background • ${st.playbackSpeed}x" else "Paused")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(contentPending)
            .setDeleteIntent(stopPending)
            .setOngoing(st.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_rew, "-10s", rewPending)
            .addAction(playPauseIcon, if (st.isPlaying) "Pause" else "Play", playPausePending)
            .addAction(android.R.drawable.ic_media_ff, "+10s", fwdPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPending)
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?,
    ): BrowserRoot = BrowserRoot("brutal_vlc_root", null)

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
    ) {
        result.sendResult(mutableListOf())
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        abandonAudioFocus()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7001
        const val ACTION_START_FOREGROUND = "com.brutal.vlc.action.START_FOREGROUND"
        const val ACTION_PLAY_PAUSE = "com.brutal.vlc.action.PLAY_PAUSE"
        const val ACTION_SEEK_BACK = "com.brutal.vlc.action.SEEK_BACK"
        const val ACTION_SEEK_FWD = "com.brutal.vlc.action.SEEK_FWD"
        const val ACTION_STOP_SERVICE = "com.brutal.vlc.action.STOP_SERVICE"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_URI = "extra_uri"
        const val EXTRA_FOLDER = "extra_folder"

        fun startAudioService(context: Context, title: String, uri: String, folderPath: String) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                action = ACTION_START_FOREGROUND
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_URI, uri)
                putExtra(EXTRA_FOLDER, folderPath)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopAudioService(context: Context) {
            val intent = Intent(context, PlaybackService::class.java).setAction(ACTION_STOP_SERVICE)
            context.startService(intent)
        }
    }
}
