package com.brutal.vlc.ui.theme

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.brutal.vlc.core.audio.NeoSound

/**
 * Core Neo-Brutalist surface modifier:
 * - Solid unblurred hard offset shadow (`shadowOffsetX`, `shadowOffsetY`)
 * - Crisp solid outline (`borderWidth`, 2.5dp–3dp in UI or 2dp in HUD)
 * - Sharp 0dp–4dp corners
 * - Tactile press physics: translates `+3dp` X/Y on press while collapsing shadow to `0dp`.
 */
fun Modifier.neoBrutalBox(
    backgroundColor: Color,
    borderColor: Color,
    shadowColor: Color,
    borderWidth: Dp = 3.dp,
    cornerRadius: Dp = 2.dp,
    shadowOffsetX: Dp = 4.dp,
    shadowOffsetY: Dp = 4.dp,
    pressTranslate: Dp = 3.dp,
    isPressed: Boolean = false,
): Modifier = composed {
    val density = LocalDensity.current
    val effectiveShiftPx = with(density) { if (isPressed) pressTranslate.toPx() else 0f }
    val activeShadowXPx = with(density) { if (isPressed) 0f else shadowOffsetX.toPx() }
    val activeShadowYPx = with(density) { if (isPressed) 0f else shadowOffsetY.toPx() }
    val borderPx = with(density) { borderWidth.toPx() }
    val radiusPx = with(density) { cornerRadius.toPx() }

    this
        .graphicsLayer {
            translationX = effectiveShiftPx
            translationY = effectiveShiftPx
        }
        .drawWithContent {
            val cr = CornerRadius(radiusPx, radiusPx)
            if (activeShadowXPx > 0f || activeShadowYPx > 0f) {
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(activeShadowXPx, activeShadowYPx),
                    size = size,
                    cornerRadius = cr,
                )
            }
            drawRoundRect(
                color = backgroundColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = cr,
            )
            drawContent()
            if (borderPx > 0f) {
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = cr,
                    style = Stroke(width = borderPx),
                )
            }
        }
}

@Composable
fun rememberNeoPressInteraction(
    hapticOnPress: Boolean = true,
): Pair<MutableInteractionSource, Boolean> {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val view = LocalView.current
    val soundEngine = LocalNeoSoundEngine.current

    LaunchedEffect(isPressed) {
        if (isPressed && hapticOnPress) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            soundEngine?.play(NeoSound.TAP)
        }
    }
    return interactionSource to isPressed
}

fun Modifier.neoClickable(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = this.clickable(
    enabled = enabled,
    interactionSource = interactionSource,
    indication = null,
    onClick = onClick,
)
