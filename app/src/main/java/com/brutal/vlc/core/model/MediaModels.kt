package com.brutal.vlc.core.model

import java.util.Locale

data class VideoItem(
    val id: Long,
    val uri: String,
    val path: String,
    val title: String,
    val fileName: String,
    val folderPath: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val extension: String,
    val isAudioOnly: Boolean = false,
    val resumePositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val isFavorite: Boolean = false,
) {
    val resolutionBadge: String?
        get() = when {
            height >= 2160 || width >= 3840 -> "4K"
            height >= 1440 -> "1440P"
            height >= 1080 -> "1080P"
            height >= 720 -> "720P"
            height > 0 -> "${height}P"
            else -> null
        }

    val containerBadge: String
        get() = extension.removePrefix(".").uppercase(Locale.US).ifBlank { "MEDIA" }
}

data class FolderGroup(
    val folderPath: String,
    val folderName: String,
    val itemCount: Int,
    val totalDurationMs: Long,
    val totalSizeBytes: Long,
    val previewUri: String?,
    val items: List<VideoItem>,
)

data class PlaylistGroup(
    val id: Long,
    val name: String,
    val items: List<VideoItem>,
    val totalDurationMs: Long,
    val totalSizeBytes: Long,
)

data class ContinueWatchingItem(
    val uri: String,
    val title: String,
    val folderPath: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastPlayedAtMs: Long,
    val resolutionTag: String?,
    val codecTag: String?,
    val isNetwork: Boolean,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class LibrarySortMode(val label: String) {
    NAME_ASC("A–Z"),
    DATE_DESC("RECENT"),
    DURATION_DESC("LONGEST"),
    SIZE_DESC("LARGEST"),
    COUNT_DESC("MOST FILES"),
}

/**
 * Exact extension parity audited from org.videolan.libvlc.util.Extensions.<clinit>.
 */
object MediaExtensions {
    val VIDEO = setOf(
        ".3g2", ".3gp", ".3gp2", ".3gpp", ".amv", ".asf", ".avi", ".bik", ".divx", ".drc",
        ".dv", ".f4v", ".flv", ".gvi", ".gxf", ".h264", ".ismv", ".iso", ".m1v", ".m2v",
        ".m2t", ".m2ts", ".m4v", ".mkv", ".mov", ".mp2", ".mp2v", ".mp4", ".mp4v", ".mpe",
        ".mpeg", ".mpeg1", ".mpeg2", ".mpeg4", ".mpg", ".mpv2", ".mts", ".mtv", ".mxf",
        ".mxg", ".nsv", ".nut", ".nuv", ".ogm", ".ogv", ".ogx", ".ps", ".rec", ".rm",
        ".rmvb", ".rpl", ".thp", ".tod", ".ts", ".tts", ".vob", ".vro", ".webm", ".wm",
        ".wmv", ".wtv", ".xesc",
    )

    val AUDIO = setOf(
        ".3ga", ".669", ".a52", ".aac", ".ac3", ".adt", ".adts", ".aif", ".aifc", ".aiff",
        ".alac", ".amr", ".aob", ".ape", ".au", ".awb", ".caf", ".dts", ".flac", ".it",
        ".m4a", ".m4b", ".m4p", ".mid", ".mka", ".mlp", ".mod", ".mpa", ".mp1", ".mp2",
        ".mp3", ".mpc", ".mpga", ".oga", ".ogg", ".oma", ".opus", ".qcp", ".ra", ".ram",
        ".rmi", ".s3m", ".snd", ".spx", ".tta", ".voc", ".vqf", ".w64", ".wav", ".wma",
        ".wv", ".xa", ".xm",
    )

    val SUBTITLES = setOf(
        ".idx", ".sub", ".srt", ".ssa", ".ass", ".smi", ".utf", ".utf8", ".utf-8", ".rt",
        ".aqt", ".txt", ".usf", ".jss", ".cdg", ".psb", ".mpsub", ".mpl2", ".pjs", ".dks",
        ".stl", ".vtt", ".ttml", ".mks",
    )

    val PLAYLISTS = setOf(".m3u", ".asx", ".b4s", ".pls", ".wpl", ".xspf")
}

object FormatUtils {
    fun formatDuration(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSec = safeMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatSignedDelta(deltaMs: Long): String {
        val sign = if (deltaMs >= 0L) "+" else "-"
        val absSec = kotlin.math.abs(deltaMs) / 1000L
        return "$sign${absSec}s"
    }

    fun formatSignedMillis(deltaMs: Long): String {
        if (deltaMs == 0L) return "0ms"
        val sign = if (deltaMs > 0L) "+" else "-"
        return "$sign${kotlin.math.abs(deltaMs)}ms"
    }

    fun formatSpeed(rate: Float): String = String.format(Locale.US, "%.2fx", rate)

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "${bytes}B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0fKB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1fMB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2fGB", gb)
    }
}
