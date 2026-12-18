package com.brutal.vlc.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerGestureMathTest {

    @Test
    fun `double tap anywhere resolves to play pause regardless of x coordinate`() {
        val width = 2400f
        assertEquals(
            DoubleTapAction.PLAY_PAUSE,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.PLAY_PAUSE_ANYWHERE, 80f, width),
        )
        assertEquals(
            DoubleTapAction.PLAY_PAUSE,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.PLAY_PAUSE_ANYWHERE, 1200f, width),
        )
        assertEquals(
            DoubleTapAction.PLAY_PAUSE,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.PLAY_PAUSE_ANYWHERE, 2320f, width),
        )
    }

    @Test
    fun `three zone double tap maps edges to seek and center to play pause`() {
        assertEquals(DoubleTapMode.THREE_ZONE, DoubleTapMode.fromCode(null))
        val width = 1000f
        assertEquals(
            DoubleTapAction.SEEK_BACKWARD,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.THREE_ZONE, 300f, width),
        )
        assertEquals(
            DoubleTapAction.PLAY_PAUSE,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.THREE_ZONE, 330f, width),
        )
        assertEquals(
            DoubleTapAction.PLAY_PAUSE,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.THREE_ZONE, 670f, width),
        )
        assertEquals(
            DoubleTapAction.SEEK_FORWARD,
            PlayerGestureMath.resolveDoubleTapAction(DoubleTapMode.THREE_ZONE, 700f, width),
        )
    }

    @Test
    fun `quantizeHoldSpeed snaps cleanly to quarter steps with hysteresis`() {
        // Near 2.00x midpoint noise (< 0.16x deviation) holds steady at 2.00x without flickering
        val tinyJitterRight = PlayerGestureMath.quantizeHoldSpeed(
            baseRate = 2.0f,
            accumulatedDxPx = 90f, // delta ~ 90 / 1000 * 1.5 = +0.135 -> raw = 2.135 (< 0.16 from 2.0)
            containerWidthPx = 2000f,
            currentRate = 2.0f,
        )
        assertEquals(2.0f, tinyJitterRight, 0.001f)

        // Deliberate slide past hysteresis threshold snaps cleanly to 2.25x
        val deliberateRight = PlayerGestureMath.quantizeHoldSpeed(
            baseRate = 2.0f,
            accumulatedDxPx = 180f, // delta = +0.27 -> raw = 2.27 -> 2.25x
            containerWidthPx = 2000f,
            currentRate = 2.0f,
        )
        assertEquals(2.25f, deliberateRight, 0.001f)

        // Clamps within [1.50x, 3.00x]
        val clampedMin = PlayerGestureMath.quantizeHoldSpeed(
            baseRate = 2.0f,
            accumulatedDxPx = -900f,
            containerWidthPx = 2000f,
            currentRate = 1.75f,
        )
        assertEquals(1.5f, clampedMin, 0.001f)

        val clampedMax = PlayerGestureMath.quantizeHoldSpeed(
            baseRate = 2.0f,
            accumulatedDxPx = 1200f,
            containerWidthPx = 2000f,
            currentRate = 2.75f,
        )
        assertEquals(3.0f, clampedMax, 0.001f)
    }
}
