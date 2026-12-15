package com.brutal.vlc.core.model

enum class DecoderMode(val code: String, val label: String, val description: String) {
    AUTO("auto", "AUTO", "VLC automatic SoC hardware fallback"),
    HW_PLUS("hw_plus", "HW+", "Full MediaCodec zero-copy direct rendering"),
    HW("hw", "HW", "Hardware decoding without direct surface copy"),
    SW("sw", "SW", "Pure software FFmpeg decoding (hi10p / fallback)"),
    ;

    companion object {
        fun fromCode(code: String?): DecoderMode =
            entries.firstOrNull { it.code == code } ?: HW_PLUS
    }
}

enum class AspectMode(val code: String, val label: String) {
    FIT("fit", "FIT"),
    FILL("fill", "FILL"),
    CROP_16_9("16:9", "16:9"),
    CROP_4_3("4:3", "4:3"),
    ORIGINAL("original", "1:1"),
    FREE_ZOOM("zoom", "ZOOM"),
    ;

    companion object {
        fun fromCode(code: String?): AspectMode =
            entries.firstOrNull { it.code == code } ?: FIT
    }
}

enum class TrackType {
    AUDIO,
    SUBTITLE,
    VIDEO,
}

data class TrackItem(
    val id: Int,
    val name: String,
    val type: TrackType,
    val selected: Boolean = false,
)

data class ChapterItem(
    val index: Int,
    val name: String,
    val timeOffsetMs: Long,
    val durationMs: Long,
)

data class AbLoopState(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val enabled: Boolean = false,
)

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class SubtitleOverlayConfig(
    val yOffsetFraction: Float = 0.08f, // distance from bottom (0.02..0.75)
    val fontScale: Float = 1.0f, // 0.6..2.2
    val primaryDelayMs: Long = 0L,
    val secondaryDelayMs: Long = 0L,
    val dualSubEnabled: Boolean = false,
    val primaryOverlayEnabled: Boolean = false, // when true, renders primary cue in Compose for live drag/resize
)

data class EqualizerPresetUi(
    val index: Int,
    val name: String,
)
