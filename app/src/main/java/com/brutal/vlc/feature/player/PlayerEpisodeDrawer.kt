package com.brutal.vlc.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brutal.vlc.BrutalVlcApp
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.playback.PlaybackQueueState
import com.brutal.vlc.core.playback.QueueMediaItem
import com.brutal.vlc.core.playback.VideoThumbnailLoader
import com.brutal.vlc.feature.library.AsyncVideoThumbnail
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoIconButton
import com.brutal.vlc.ui.theme.neoBrutalBox

@Composable
internal fun EpisodeDrawerOverlay(
    queue: PlaybackQueueState,
    autoPlayNextEnabled: Boolean,
    onSelectIndex: (Int) -> Unit,
    onToggleAutoPlayNext: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val thumbnailLoader = remember(context) {
        (context.applicationContext as BrutalVlcApp).container.thumbnailLoader
    }
    val listState = rememberLazyListState()

    LaunchedEffect(queue.currentIndex, queue.items.size) {
        if (queue.currentIndex in queue.items.indices) {
            listState.scrollToItem((queue.currentIndex - 1).coerceAtLeast(0))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val drawerWidth = if (maxWidth > 620.dp) 356.dp else (maxWidth * 0.86f)

        // Left dim scrim to close drawer on outside tap
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        // Right-docked Neo-Brutalist translucent dark Episode Switcher panel
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(drawerWidth)
                .fillMaxHeight()
                .background(BrutalColors.PlayerHudSurface.copy(alpha = 0.94f))
                .border(2.5.dp, BrutalColors.PureBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = (queue.contextTitle ?: "EPISODES & QUEUE").uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = BrutalColors.AcidYellow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val curDisp = (queue.currentIndex + 1).coerceAtLeast(1)
                    Text(
                        text = if (queue.isSeriesQueue) {
                            "SERIES • $curDisp / ${queue.items.size} EPISODES"
                        } else {
                            "QUEUE • $curDisp / ${queue.items.size} ITEMS"
                        },
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.MutedLight,
                    )
                }
                NeoIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Close episodes",
                    onClick = onDismiss,
                    containerColor = BrutalColors.WarmOffWhite,
                    contentColor = BrutalColors.PureBlack,
                    borderColor = BrutalColors.PureBlack,
                    shadowColor = BrutalColors.PureBlack,
                    size = 30.dp,
                    iconSize = 16.dp,
                    borderWidth = 2.dp,
                    shadowOffset = 2.dp,
                )
            }

            // Inline Autoplay Next Episode toggle pill + Direct Next Episode shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoChip(
                    text = if (autoPlayNextEnabled) "AUTOPLAY NEXT: ON" else "AUTOPLAY NEXT: OFF",
                    selected = autoPlayNextEnabled,
                    selectedColor = BrutalColors.ElectricMint,
                    unselectedColor = BrutalColors.PlayerHudControl,
                    unselectedContentColor = BrutalColors.PureWhite,
                    borderColor = if (autoPlayNextEnabled) BrutalColors.PureBlack else BrutalColors.PureWhite,
                    shadowColor = BrutalColors.PureBlack,
                    onClick = onToggleAutoPlayNext,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                )
                if (queue.nextItem != null) {
                    NeoChip(
                        text = "NEXT",
                        selected = true,
                        selectedColor = BrutalColors.AcidYellow,
                        borderColor = BrutalColors.PureBlack,
                        shadowColor = BrutalColors.PureBlack,
                        leadingIcon = Icons.Default.SkipNext,
                        onClick = { onSelectIndex(queue.currentIndex + 1) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                itemsIndexed(
                    items = queue.items,
                    key = { index, item -> "${index}_${item.uri}" },
                ) { index, item ->
                    EpisodeDrawerRow(
                        index = index,
                        item = item,
                        isCurrent = index == queue.currentIndex,
                        thumbnailLoader = thumbnailLoader,
                        onClick = { onSelectIndex(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeDrawerRow(
    index: Int,
    item: QueueMediaItem,
    isCurrent: Boolean,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
) {
    val bgColor = if (isCurrent) {
        Color(0xFF282616)
    } else {
        BrutalColors.PlayerHudControl
    }
    val borderColor = if (isCurrent) BrutalColors.AcidYellow else BrutalColors.PureWhite.copy(alpha = 0.55f)
    val badgeText = item.episodeLabel ?: "EP ${index + 1}"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neoBrutalBox(
                backgroundColor = bgColor,
                borderColor = borderColor,
                shadowColor = BrutalColors.PureBlack,
                borderWidth = if (isCurrent) 2.5.dp else 1.5.dp,
                shadowOffsetX = 3.dp,
                shadowOffsetY = 3.dp,
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(92.dp)
                .height(54.dp)
                .border(1.5.dp, BrutalColors.PureBlack)
                .background(BrutalColors.PureBlack),
        ) {
            AsyncVideoThumbnail(
                uriString = item.uri,
                thumbnailLoader = thumbnailLoader,
                isAudio = item.isAudioOnly,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isCurrent) 0.18f else 0.30f)),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.isAudioOnly) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .background(if (isCurrent) BrutalColors.AcidYellow else Color.Black.copy(alpha = 0.65f))
                            .border(1.dp, BrutalColors.PureWhite),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isCurrent) BrutalColors.PureBlack else BrutalColors.PureWhite,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            if (item.durationMs > 0L) {
                Text(
                    text = FormatUtils.formatDuration(item.durationMs),
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.PureWhite,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color.Black.copy(alpha = 0.85f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            if (item.durationMs > 0L && item.resumePositionMs > 1500L && !item.isWatched) {
                val frac = (item.resumePositionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0.05f, 1f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.6f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(frac)
                            .background(BrutalColors.PunchPink),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = badgeText,
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalColors.PureBlack,
                    modifier = Modifier
                        .background(if (isCurrent) BrutalColors.AcidYellow else BrutalColors.WarmOffWhite)
                        .border(1.dp, BrutalColors.PureBlack)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
                if (item.isWatched) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .background(BrutalColors.ElectricMint)
                            .border(1.dp, BrutalColors.PureBlack)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = BrutalColors.PureBlack,
                            modifier = Modifier.size(10.dp),
                        )
                        Text(
                            text = "SEEN",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalColors.PureBlack,
                        )
                    }
                } else if (item.resumePositionMs > 1500L && !isCurrent) {
                    Text(
                        text = FormatUtils.formatDuration(item.resumePositionMs),
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.PureWhite,
                        modifier = Modifier
                            .background(BrutalColors.PunchPink)
                            .border(1.dp, BrutalColors.PureBlack)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = BrutalColors.PureWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun UpNextCountdownCard(
    nextItem: QueueMediaItem,
    countdownSec: Int?,
    autoPlayNextEnabled: Boolean,
    onPlayNow: () -> Unit,
    onReplay: () -> Unit,
    onToggleAutoPlayNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbnailLoader = remember(context) {
        (context.applicationContext as BrutalVlcApp).container.thumbnailLoader
    }
    Column(
        modifier = modifier
            .width(340.dp)
            .neoBrutalBox(
                backgroundColor = BrutalColors.PlayerHudSurface.copy(alpha = 0.96f),
                borderColor = BrutalColors.AcidYellow,
                shadowColor = BrutalColors.PureBlack,
                borderWidth = 2.5.dp,
                shadowOffsetX = 4.dp,
                shadowOffsetY = 4.dp,
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (countdownSec != null) {
                    "UP NEXT IN ${countdownSec}S"
                } else {
                    "FINISHED • MARKED SEEN"
                },
                style = BrutalMonoStyles.CodecTag,
                color = if (countdownSec != null) BrutalColors.AcidYellow else BrutalColors.ElectricMint,
            )
            NeoChip(
                text = if (autoPlayNextEnabled) "AUTO: ON" else "AUTO: OFF",
                selected = autoPlayNextEnabled,
                selectedColor = BrutalColors.ElectricMint,
                unselectedColor = BrutalColors.PlayerHudControl,
                unselectedContentColor = BrutalColors.PureWhite,
                borderColor = BrutalColors.PureBlack,
                onClick = onToggleAutoPlayNext,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .height(48.dp)
                    .border(1.5.dp, BrutalColors.PureBlack)
                    .background(BrutalColors.PureBlack),
            ) {
                AsyncVideoThumbnail(
                    uriString = nextItem.uri,
                    thumbnailLoader = thumbnailLoader,
                    isAudio = nextItem.isAudioOnly,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                nextItem.episodeLabel?.let { lbl ->
                    Text(
                        text = lbl,
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.AcidYellow,
                    )
                }
                Text(
                    text = nextItem.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = BrutalColors.PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NeoButton(
                text = "PLAY NEXT",
                leadingIcon = Icons.Default.SkipNext,
                containerColor = BrutalColors.AcidYellow,
                onClick = onPlayNow,
                modifier = Modifier.weight(1f),
            )
            if (countdownSec == null) {
                NeoButton(
                    text = "REPLAY",
                    leadingIcon = Icons.Default.Replay,
                    containerColor = BrutalColors.WarmOffWhite,
                    onClick = onReplay,
                    modifier = Modifier.weight(0.85f),
                )
            } else {
                NeoButton(
                    text = "CANCEL",
                    containerColor = BrutalColors.PunchPink,
                    onClick = onDismiss,
                    modifier = Modifier.weight(0.75f),
                )
            }
        }
    }
}
