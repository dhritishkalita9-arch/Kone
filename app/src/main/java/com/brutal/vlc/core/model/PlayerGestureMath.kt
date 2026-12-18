package com.brutal.vlc.core.model

import kotlin.math.abs
import kotlin.math.roundToInt

enum class DoubleTapMode(val code: String, val label: String, val description: String) {
    THREE_ZONE(
        code = "three_zone",
        label = "SIDES SEEK + CENTER PLAY/PAUSE",
        description = "Left 32% rewinds, middle 36% toggles Play/Pause, right 32% skips forward",
    ),
    PLAY_PAUSE_ANYWHERE(
        code = "anywhere",
        label = "PLAY/PAUSE ANYWHERE",
        description = "Double-tap anywhere to Play/Pause (swipe horizontally or use HUD buttons to seek)",
    ),
    ;

    companion object {
        fun fromCode(code: String?): DoubleTapMode =
            entries.firstOrNull { it.code == code } ?: THREE_ZONE
    }
}

enum class DoubleTapAction {
    PLAY_PAUSE,
    SEEK_BACKWARD,
    SEEK_FORWARD,
}

/**
 * Shared pure-Kotlin gesture math for double-tap zone routing and hysteresis-stabilized
 * hold-for-speed quantization.
 */
object PlayerGestureMath {

    private const val MIN_HOLD_SPEED = 1.5f
    private const val MAX_HOLD_SPEED = 3.0f
    private const val HOLD_SPEED_RANGE = MAX_HOLD_SPEED - MIN_HOLD_SPEED

    fun resolveDoubleTapAction(
        mode: DoubleTapMode,
        tapX: Float,
        containerWidthPx: Float,
    ): DoubleTapAction {
        if (mode == DoubleTapMode.PLAY_PAUSE_ANYWHERE || containerWidthPx <= 0f) {
            return DoubleTapAction.PLAY_PAUSE
        }
        val fraction = (tapX / containerWidthPx).coerceIn(0f, 1f)
        return when {
            fraction < 0.32f -> DoubleTapAction.SEEK_BACKWARD
            fraction > 0.68f -> DoubleTapAction.SEEK_FORWARD
            else -> DoubleTapAction.PLAY_PAUSE
        }
    }

    /**
     * Maps horizontal hold-slide delta to crisp 0.25x steps (1.50x..3.00x) with a hysteresis
     * deadband around step midpoints so touch noise never bounces between adjacent rates.
     */
    fun quantizeHoldSpeed(
        baseRate: Float,
        accumulatedDxPx: Float,
        containerWidthPx: Float,
        currentRate: Float,
    ): Float {
        val clampedBase = baseRate.coerceIn(MIN_HOLD_SPEED, MAX_HOLD_SPEED)
        val clampedCurrent = ((currentRate.coerceIn(MIN_HOLD_SPEED, MAX_HOLD_SPEED) * 4f).roundToInt() / 4f)
            .coerceIn(MIN_HOLD_SPEED, MAX_HOLD_SPEED)
        val spanPx = (containerWidthPx * 0.50f).coerceAtLeast(180f)
        val deltaRate = (accumulatedDxPx / spanPx) * HOLD_SPEED_RANGE
        val raw = (clampedBase + deltaRate).coerceIn(MIN_HOLD_SPEED, MAX_HOLD_SPEED)
        val candidate = ((raw * 4f).roundToInt() / 4f).coerceIn(MIN_HOLD_SPEED, MAX_HOLD_SPEED)

        if (candidate != clampedCurrent && abs(raw - clampedCurrent) < 0.16f) {
            return clampedCurrent
        }
        return candidate
    }
}
