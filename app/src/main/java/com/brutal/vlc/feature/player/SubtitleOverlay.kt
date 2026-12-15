package com.brutal.vlc.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.model.SubtitleOverlayConfig
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.SpaceGroteskFontFamily
import com.brutal.vlc.ui.theme.neoBrutalBox

/**
 * Renders live draggable primary & optional dual secondary subtitle lines in Compose.
 * Dragging vertically directly repositions subtitles anywhere on screen (persisted per folder).
 */
@Composable
fun SubtitleOverlayLayer(
    primaryText: String?,
    secondaryText: String?,
    config: SubtitleOverlayConfig,
    baseFontSizeSp: Float,
    bgOpacity: Float,
    hudBottomLiftDp: Dp = 0.dp,
    onVerticalDragFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showPrimary = config.primaryOverlayEnabled && !primaryText.isNullOrBlank()
    val showSecondary = config.dualSubEnabled && !secondaryText.isNullOrBlank()
    if (!showPrimary && !showSecondary) return

    val density = LocalDensity.current
    val latestOnDrag by rememberUpdatedState(onVerticalDragFraction)
    val scaledPrimarySp = (baseFontSizeSp * config.fontScale).coerceIn(12f, 44f).sp
    val scaledSecondarySp = (baseFontSizeSp * config.fontScale * 0.90f).coerceIn(11f, 38f).sp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(300f)
        val bottomPaddingDp = (maxHeight * config.yOffsetFraction.coerceIn(0.03f, 0.78f)) + hudBottomLiftDp

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPaddingDp)
                .pointerInput(totalHeightPx) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        // Dragging UP increases distance from bottom
                        latestOnDrag(-dragAmount / totalHeightPx)
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showSecondary) {
                SubtitleLinePill(
                    text = secondaryText!!,
                    fontSizeSp = scaledSecondarySp,
                    textColor = BrutalColors.AcidYellow,
                    borderColor = BrutalColors.ElectricMint,
                    bgAlpha = bgOpacity,
                )
            }
            if (showPrimary) {
                SubtitleLinePill(
                    text = primaryText!!,
                    fontSizeSp = scaledPrimarySp,
                    textColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureBlack,
                    bgAlpha = bgOpacity,
                )
            }
        }
    }
}

@Composable
private fun SubtitleLinePill(
    text: String,
    fontSizeSp: androidx.compose.ui.unit.TextUnit,
    textColor: Color,
    borderColor: Color,
    bgAlpha: Float,
) {
    val effectiveAlpha = bgAlpha.coerceIn(0f, 0.95f)
    Box(
        modifier = Modifier
            .then(
                if (effectiveAlpha > 0.04f) {
                    Modifier
                        .background(Color.Black.copy(alpha = effectiveAlpha))
                        .border(1.5.dp, borderColor)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                } else {
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                },
            ),
    ) {
        Text(
            text = text,
            color = textColor,
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSizeSp,
                lineHeight = fontSizeSp * 1.25f,
                shadow = Shadow(
                    color = Color.Black,
                    offset = Offset(2f, 2f),
                    blurRadius = 0f,
                ),
            ),
        )
    }
}

/**
 * Floating live subtitle sync bar rendered over active video so users see dialogue sync cleanly.
 */
@Composable
fun LiveSubtitleSyncStrip(
    delayMs: Long,
    label: String,
    onAdjustDelayMs: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSheet,
                borderColor = BrutalColors.ElectricMint,
                shadowColor = BrutalColors.PlayerHudShadow,
                borderWidth = 2.dp,
                shadowOffsetX = 3.dp,
                shadowOffsetY = 3.dp,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val offsetLabel = if (delayMs == 0L) {
                "In sync"
            } else {
                String.format(java.util.Locale.US, "%+.2fs", delayMs / 1000f)
            }
            Text(
                text = "Subtitle Timing: $offsetLabel",
                style = BrutalMonoStyles.SpeedPill,
                color = BrutalColors.AcidYellow,
            )
            NeoChip(
                text = "DONE",
                selected = true,
                selectedColor = BrutalColors.ElectricMint,
                onClick = onClose,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(-250L to "-0.25s", -50L to "-0.05s", +50L to "+0.05s", +250L to "+0.25s").forEach { (step, caption) ->
                NeoChip(
                    text = caption,
                    selected = false,
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = BrutalColors.PureWhite.copy(alpha = 0.7f),
                    onClick = { onAdjustDelayMs(step) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.width(2.dp))
            NeoChip(
                text = "RESET",
                selected = delayMs == 0L,
                selectedColor = BrutalColors.AcidYellow,
                unselectedColor = BrutalColors.PlayerHudControl,
                unselectedContentColor = BrutalColors.PureWhite,
                borderColor = BrutalColors.PureWhite.copy(alpha = 0.7f),
                onClick = onResetDelay,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}
