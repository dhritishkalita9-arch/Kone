package com.brutal.vlc.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NeoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    backgroundColor: Color = BrutalTheme.colors.surface,
    borderColor: Color = BrutalTheme.colors.border,
    shadowColor: Color = BrutalTheme.colors.shadow,
    borderWidth: Dp = BrutalTheme.colors.cardBorderWidth,
    cornerRadius: Dp = 2.dp,
    shadowOffset: Dp = BrutalTheme.colors.shadowOffset,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val interactive = onClick != null || onLongClick != null
    val (interactionSource, isPressed) = rememberNeoPressInteraction(hapticOnPress = interactive)
    val clickModifier = when {
        onLongClick != null -> Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = { onClick?.invoke() },
            onLongClick = onLongClick,
        )
        onClick != null -> Modifier.neoClickable(
            interactionSource = interactionSource,
            onClick = onClick,
        )
        else -> Modifier
    }

    Box(
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .neoBrutalBox(
                backgroundColor = backgroundColor,
                borderColor = borderColor,
                shadowColor = shadowColor,
                borderWidth = borderWidth,
                cornerRadius = cornerRadius,
                shadowOffsetX = shadowOffset,
                shadowOffsetY = shadowOffset,
                isPressed = interactive && isPressed,
            )
            .then(clickModifier)
            .padding(contentPadding),
    ) {
        CompositionLocalProvider(LocalContentColor provides BrutalTheme.colors.ink) {
            content()
        }
    }
}

@Composable
fun NeoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    containerColor: Color = BrutalTheme.colors.accentYellow,
    contentColor: Color = BrutalColors.PureBlack,
    borderColor: Color = BrutalTheme.colors.border,
    shadowColor: Color = BrutalTheme.colors.shadow,
    borderWidth: Dp = BrutalTheme.colors.cardBorderWidth,
    shadowOffset: Dp = BrutalTheme.colors.shadowOffset,
    cornerRadius: Dp = 2.dp,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    val (interactionSource, isPressed) = rememberNeoPressInteraction(hapticOnPress = enabled)
    val effectiveContainer = if (enabled) containerColor else BrutalTheme.colors.surfaceAlt
    val effectiveContent = if (enabled) contentColor else BrutalTheme.colors.inkMuted

    Box(
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .neoBrutalBox(
                backgroundColor = effectiveContainer,
                borderColor = borderColor,
                shadowColor = shadowColor,
                borderWidth = borderWidth,
                cornerRadius = cornerRadius,
                shadowOffsetX = shadowOffset,
                shadowOffsetY = shadowOffset,
                isPressed = enabled && isPressed,
            )
            .neoClickable(
                enabled = enabled,
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = effectiveContent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = effectiveContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun NeoIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = BrutalTheme.colors.surface,
    contentColor: Color = BrutalTheme.colors.ink,
    borderColor: Color = BrutalTheme.colors.border,
    shadowColor: Color = BrutalTheme.colors.shadow,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    borderWidth: Dp = BrutalTheme.colors.borderWidth,
    shadowOffset: Dp = 3.dp,
    enabled: Boolean = true,
) {
    val (interactionSource, isPressed) = rememberNeoPressInteraction(hapticOnPress = enabled)
    Box(
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .size(size)
            .neoBrutalBox(
                backgroundColor = if (enabled) containerColor else BrutalTheme.colors.surfaceAlt,
                borderColor = borderColor,
                shadowColor = shadowColor,
                borderWidth = borderWidth,
                cornerRadius = 2.dp,
                shadowOffsetX = shadowOffset,
                shadowOffsetY = shadowOffset,
                isPressed = enabled && isPressed,
            )
            .neoClickable(
                enabled = enabled,
                interactionSource = interactionSource,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) contentColor else BrutalTheme.colors.inkMuted,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun NeoChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    selectedColor: Color = BrutalTheme.colors.accentYellow,
    unselectedColor: Color = BrutalTheme.colors.surface,
    selectedContentColor: Color = BrutalColors.PureBlack,
    unselectedContentColor: Color = BrutalTheme.colors.ink,
    borderColor: Color = BrutalTheme.colors.border,
    shadowColor: Color = BrutalTheme.colors.shadow,
    monoText: Boolean = true,
    leadingIcon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
) {
    val (interactionSource, isPressed) = rememberNeoPressInteraction(hapticOnPress = onClick != null)
    val shadowOffset = if (onClick != null) 3.dp else 0.dp
    val bgColor = if (selected) selectedColor else unselectedColor
    val fgColor = if (selected) selectedContentColor else unselectedContentColor
    val clickModifier = if (onClick != null) {
        Modifier.neoClickable(interactionSource = interactionSource, onClick = onClick)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .neoBrutalBox(
                backgroundColor = bgColor,
                borderColor = borderColor,
                shadowColor = shadowColor,
                borderWidth = if (onClick != null) BrutalTheme.colors.borderWidth else 2.dp,
                cornerRadius = 2.dp,
                shadowOffsetX = shadowOffset,
                shadowOffsetY = shadowOffset,
                pressTranslate = 2.dp,
                isPressed = onClick != null && isPressed,
            )
            .then(clickModifier)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = text,
                style = if (monoText) BrutalMonoStyles.CodecTag else MaterialTheme.typography.labelLarge,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Chunky Neo-Brutalist Slider with optional chapter tick marks and A-B loop range highlight.
 */
@Composable
fun NeoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeTrackColor: Color = BrutalTheme.colors.accentYellow,
    inactiveTrackColor: Color = BrutalTheme.colors.surface,
    thumbColor: Color = BrutalTheme.colors.accentMint,
    borderColor: Color = BrutalTheme.colors.border,
    shadowColor: Color = BrutalTheme.colors.shadow,
    trackHeight: Dp = 12.dp,
    thumbWidth: Dp = 18.dp,
    thumbHeight: Dp = 26.dp,
    chapterFractions: List<Float> = emptyList(),
    abRangeFractions: ClosedFloatingPointRange<Float>? = null,
    showBufferHazardStripes: Boolean = false,
    onDragOffsetPxChanged: ((Float?) -> Unit)? = null,
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestOnOffset by rememberUpdatedState(onDragOffsetPxChanged)
    var dragX by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .height(thumbHeight + 6.dp)
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    val tappedFraction = (offset.x / width).coerceIn(0f, 1f)
                    latestOnValueChange(valueRange.start + tappedFraction * span)
                    latestOnFinished?.invoke()
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragX = offset.x
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val f = (dragX / width).coerceIn(0f, 1f)
                        latestOnOffset?.invoke(dragX)
                        latestOnValueChange(valueRange.start + f * span)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragX += dragAmount
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val f = (dragX / width).coerceIn(0f, 1f)
                        latestOnOffset?.invoke(dragX.coerceIn(0f, width))
                        latestOnValueChange(valueRange.start + f * span)
                    },
                    onDragEnd = {
                        latestOnOffset?.invoke(null)
                        latestOnFinished?.invoke()
                    },
                    onDragCancel = {
                        latestOnOffset?.invoke(null)
                        latestOnFinished?.invoke()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tHeight = trackHeight.toPx()
            val tTop = (size.height - tHeight) / 2f
            val borderPx = 2.dp.toPx()
            val shadowPx = 2.dp.toPx()
            val thumbW = thumbWidth.toPx()
            val thumbH = thumbHeight.toPx()
            val trackRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

            // Hard offset shadow under track
            drawRoundRect(
                color = shadowColor,
                topLeft = Offset(shadowPx, tTop + shadowPx),
                size = Size(size.width, tHeight),
                cornerRadius = trackRadius,
            )

            // Inactive track base
            drawRoundRect(
                color = inactiveTrackColor,
                topLeft = Offset(0f, tTop),
                size = Size(size.width, tHeight),
                cornerRadius = trackRadius,
            )

            // Active progress fill
            val fillWidth = (size.width * fraction).coerceIn(0f, size.width)
            if (fillWidth > 0f) {
                if (showBufferHazardStripes) {
                    // Solid green lead bar transitioning into crisp diagonal striped segment ahead
                    val solidEnd = (fillWidth * 0.72f).coerceIn(0f, fillWidth)
                    if (solidEnd > 0f) {
                        drawRoundRect(
                            color = activeTrackColor,
                            topLeft = Offset(0f, tTop),
                            size = Size(solidEnd, tHeight),
                            cornerRadius = trackRadius,
                        )
                    }
                    clipRect(left = solidEnd, top = tTop, right = fillWidth, bottom = tTop + tHeight) {
                        drawRect(
                            color = activeTrackColor,
                            topLeft = Offset(solidEnd, tTop),
                            size = Size(fillWidth - solidEnd, tHeight),
                        )
                        val stripeW = 8.dp.toPx()
                        var sx = solidEnd - tHeight
                        while (sx < fillWidth + tHeight) {
                            val p = Path().apply {
                                moveTo(sx, tTop + tHeight)
                                lineTo(sx + tHeight * 0.65f, tTop)
                                lineTo(sx + tHeight * 0.65f + stripeW * 0.5f, tTop)
                                lineTo(sx + stripeW * 0.5f, tTop + tHeight)
                                close()
                            }
                            drawPath(p, color = BrutalColors.PureBlack)
                            sx += stripeW
                        }
                    }
                } else {
                    drawRoundRect(
                        color = activeTrackColor,
                        topLeft = Offset(0f, tTop),
                        size = Size(fillWidth, tHeight),
                        cornerRadius = trackRadius,
                    )
                }
            }

            // A-B Loop Highlight Band
            abRangeFractions?.let { ab ->
                val aX = (ab.start.coerceIn(0f, 1f) * size.width)
                val bX = (ab.endInclusive.coerceIn(0f, 1f) * size.width)
                if (bX > aX) {
                    drawRect(
                        color = BrutalColors.PunchPink.copy(alpha = 0.65f),
                        topLeft = Offset(aX, tTop),
                        size = Size(bX - aX, tHeight),
                    )
                }
                drawLine(
                    color = BrutalColors.PunchPink,
                    start = Offset(aX, tTop - 4.dp.toPx()),
                    end = Offset(aX, tTop + tHeight + 4.dp.toPx()),
                    strokeWidth = 3.dp.toPx(),
                )
                drawLine(
                    color = BrutalColors.PunchPink,
                    start = Offset(bX, tTop - 4.dp.toPx()),
                    end = Offset(bX, tTop + tHeight + 4.dp.toPx()),
                    strokeWidth = 3.dp.toPx(),
                )
            }

            // Chapter markers
            chapterFractions.forEach { cf ->
                val cx = (cf.coerceIn(0f, 1f) * size.width)
                drawLine(
                    color = borderColor,
                    start = Offset(cx, tTop),
                    end = Offset(cx, tTop + tHeight),
                    strokeWidth = 2.dp.toPx(),
                )
            }

            // Track outline
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(0f, tTop),
                size = Size(size.width, tHeight),
                cornerRadius = trackRadius,
                style = Stroke(width = borderPx),
            )

            // Chunky Rectangular Thumb
            val thumbLeft = (fillWidth - thumbW / 2f).coerceIn(0f, (size.width - thumbW).coerceAtLeast(0f))
            val thumbTop = (size.height - thumbH) / 2f
            drawRoundRect(
                color = shadowColor,
                topLeft = Offset(thumbLeft + shadowPx, thumbTop + shadowPx),
                size = Size(thumbW, thumbH),
                cornerRadius = trackRadius,
            )
            drawRoundRect(
                color = thumbColor,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = trackRadius,
            )
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(thumbLeft, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = trackRadius,
                style = Stroke(width = borderPx),
            )
        }
    }
}

@Composable
fun NeoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = BrutalTheme.colors
    Box(
        modifier = modifier
            .padding(end = 3.dp, bottom = 3.dp)
            .neoBrutalBox(
                backgroundColor = colors.surface,
                borderColor = colors.border,
                shadowColor = colors.shadow,
                borderWidth = colors.borderWidth,
                cornerRadius = 2.dp,
                shadowOffsetX = 3.dp,
                shadowOffsetY = 3.dp,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    textStyle = textStyle.copy(color = colors.ink),
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(colors.accentPink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (trailingContent != null) {
                Spacer(Modifier.width(8.dp))
                trailingContent()
            }
        }
    }
}

@Composable
fun NeoBottomSheetOverlay(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    headerColor: Color = BrutalTheme.colors.accentYellow,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BrutalTheme.colors
    val backdropAlpha = if (colors.isHud) 0.22f else 0.62f
    val headerFill = if (colors.isHud) headerColor.copy(alpha = 0.86f) else headerColor
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = backdropAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val maxSheetH = (maxHeight * 0.88f).coerceAtLeast(240.dp)
        Column(
            modifier = modifier
                .navigationBarsPadding()
                .displayCutoutPadding()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = maxSheetH)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .padding(end = 4.dp, bottom = 4.dp)
                .neoBrutalBox(
                    backgroundColor = if (colors.isHud) colors.surfaceAlt else colors.surface,
                    borderColor = colors.border,
                    shadowColor = colors.shadow,
                    borderWidth = 3.dp,
                    cornerRadius = 4.dp,
                    shadowOffsetX = 4.dp,
                    shadowOffsetY = 4.dp,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // Bold Neo-Brutalist Header Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerFill)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = BrutalColors.PureBlack,
                )
                NeoIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    containerColor = BrutalColors.PureWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 34.dp,
                    iconSize = 18.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(colors.border),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(14.dp),
                content = content,
            )
        }
    }
}

@Composable
fun NeoDialog(
    title: String,
    onDismiss: () -> Unit,
    headerColor: Color = BrutalTheme.colors.accentYellow,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = BrutalTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 290.dp, max = 440.dp)
                .fillMaxWidth(0.9f)
                .padding(end = 6.dp, bottom = 6.dp)
                .neoBrutalBox(
                    backgroundColor = if (colors.isHud) colors.surfaceAlt else colors.surface,
                    borderColor = colors.border,
                    shadowColor = colors.shadow,
                    borderWidth = 3.dp,
                    cornerRadius = 4.dp,
                    shadowOffsetX = 6.dp,
                    shadowOffsetY = 6.dp,
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerColor)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalColors.PureBlack,
                )
                NeoIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    containerColor = BrutalColors.PureWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 32.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(colors.border),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                content = content,
            )
        }
    }
}
