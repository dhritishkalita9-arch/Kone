package com.brutal.vlc.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.model.PlaylistGroup
import com.brutal.vlc.core.model.VideoItem
import com.brutal.vlc.core.playback.VideoThumbnailLoader
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.BrutalTheme
import com.brutal.vlc.ui.theme.NeoBottomSheetOverlay
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoCard
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoDialog
import com.brutal.vlc.ui.theme.NeoTextField
import java.text.DateFormat
import java.util.Date

@Composable
fun VideoOptionsSheet(
    video: VideoItem,
    playlistCountLabel: Int,
    canBrowseParent: Boolean,
    thumbnailLoader: VideoThumbnailLoader,
    onPlay: () -> Unit,
    onPlayFromStart: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayAsAudio: () -> Unit,
    onAddToQueue: () -> Unit,
    onInsertNext: () -> Unit,
    onDownloadSubtitles: () -> Unit,
    onInformation: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleSeen: () -> Unit,
    onBrowseParent: () -> Unit,
    onCreateShortcut: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeoBottomSheetOverlay(
        title = "Video Actions",
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentYellow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header Summary Card
            NeoCard(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = BrutalTheme.colors.surfaceAlt,
                contentPadding = PaddingValues(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 76.dp, height = 46.dp)
                            .border(2.dp, BrutalTheme.colors.border)
                            .background(BrutalColors.CharcoalAlt),
                    ) {
                        AsyncVideoThumbnail(
                            uriString = video.uri,
                            thumbnailLoader = thumbnailLoader,
                            isAudio = video.isAudioOnly,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = BrutalTheme.colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "${FormatUtils.formatDuration(video.durationMs)} • ${FormatUtils.formatFileSize(video.sizeBytes)}",
                                style = BrutalMonoStyles.CodecTag,
                                color = BrutalTheme.colors.inkMuted,
                            )
                            if (video.isWatched) {
                                NeoChip(
                                    text = "SEEN",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentMint,
                                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }

            VideoMenuActionRow(
                icon = Icons.Default.PlayArrow,
                label = if (video.resumePositionMs > 0L) {
                    "Play (Resume @ ${FormatUtils.formatDuration(video.resumePositionMs)})"
                } else {
                    "Play"
                },
                accentColor = BrutalTheme.colors.accentYellow,
                onClick = onPlay,
            )
            VideoMenuActionRow(
                icon = Icons.Default.Replay,
                label = "Play from start",
                onClick = onPlayFromStart,
            )
            if (playlistCountLabel > 1) {
                VideoMenuActionRow(
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    label = "Play all ($playlistCountLabel items)",
                    onClick = onPlayAll,
                )
            }
            VideoMenuActionRow(
                icon = Icons.Default.Headphones,
                label = "Play as audio",
                onClick = onPlayAsAudio,
            )
            VideoMenuActionRow(
                icon = Icons.Default.QueueMusic,
                label = "Add to play queue",
                onClick = onAddToQueue,
            )
            VideoMenuActionRow(
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                label = "Insert next",
                onClick = onInsertNext,
            )
            VideoMenuActionRow(
                icon = Icons.Default.Subtitles,
                label = "Download subtitles",
                onClick = onDownloadSubtitles,
            )
            VideoMenuActionRow(
                icon = Icons.Default.Info,
                label = "Information",
                onClick = onInformation,
            )
            VideoMenuActionRow(
                icon = Icons.Default.PlaylistAddCheck,
                label = "Add to playlist",
                onClick = onAddToPlaylist,
            )
            VideoMenuActionRow(
                icon = if (video.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                label = if (video.isFavorite) "Remove from favourites" else "Add to favourites",
                accentColor = if (video.isFavorite) BrutalTheme.colors.accentPink else null,
                onClick = onToggleFavorite,
            )
            VideoMenuActionRow(
                icon = if (video.isWatched) Icons.Default.VisibilityOff else Icons.Default.CheckCircle,
                label = if (video.isWatched) "Mark as not played" else "Mark as seen",
                accentColor = if (!video.isWatched) BrutalTheme.colors.accentMint else null,
                onClick = onToggleSeen,
            )
            if (canBrowseParent) {
                VideoMenuActionRow(
                    icon = Icons.Default.FolderOpen,
                    label = "Browse parent (${video.folderName})",
                    onClick = onBrowseParent,
                )
            }
            VideoMenuActionRow(
                icon = Icons.Default.AddToHomeScreen,
                label = "Create a launcher shortcut",
                onClick = onCreateShortcut,
            )
            VideoMenuActionRow(
                icon = Icons.Default.Share,
                label = "Share",
                onClick = onShare,
            )
            VideoMenuActionRow(
                icon = Icons.Default.Delete,
                label = "Delete",
                accentColor = BrutalTheme.colors.accentPink,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun VideoMenuActionRow(
    icon: ImageVector,
    label: String,
    accentColor: Color? = null,
    onClick: () -> Unit,
) {
    val bg = accentColor ?: BrutalTheme.colors.surface
    val fg = if (accentColor != null) BrutalColors.PureBlack else BrutalTheme.colors.ink
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        backgroundColor = bg,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MediaInfoDialog(
    video: VideoItem,
    onDismiss: () -> Unit,
) {
    val statusText = when {
        video.isWatched -> "Seen (Completed)"
        video.resumePositionMs > 0L -> "In progress (${FormatUtils.formatDuration(video.resumePositionMs)})"
        else -> "Not played"
    }
    val dateStr = if (video.dateModifiedSec > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(video.dateModifiedSec * 1000L))
    } else {
        "Unknown"
    }
    NeoDialog(
        title = "Media Information",
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InfoRow("TITLE", video.title)
            InfoRow("FILE NAME", video.fileName)
            InfoRow("FOLDER", video.folderPath)
            InfoRow("DURATION", FormatUtils.formatDuration(video.durationMs))
            InfoRow(
                "RESOLUTION",
                if (video.width > 0 && video.height > 0) "${video.width} × ${video.height}" else "Audio / Unknown",
            )
            InfoRow("SIZE", FormatUtils.formatFileSize(video.sizeBytes))
            InfoRow("FORMAT", "${video.containerBadge} (${video.mimeType.ifBlank { "media" }})")
            InfoRow("STATUS", statusText)
            InfoRow("MODIFIED", dateStr)

            Spacer(Modifier.width(4.dp))
            NeoButton(
                text = "CLOSE",
                containerColor = BrutalTheme.colors.accentYellow,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = BrutalMonoStyles.CodecTag,
            color = BrutalTheme.colors.inkMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = BrutalTheme.colors.ink,
        )
    }
}

@Composable
fun PlaylistPickerSheet(
    video: VideoItem,
    playlists: List<PlaylistGroup>,
    onSelectPlaylist: (PlaylistGroup) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    NeoBottomSheetOverlay(
        title = "Add to Playlist",
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentMint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleSmall,
                color = BrutalTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NeoTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "New playlist name...",
                    modifier = Modifier.weight(1f),
                )
                NeoButton(
                    text = "CREATE",
                    leadingIcon = Icons.Default.Add,
                    containerColor = BrutalTheme.colors.accentYellow,
                    enabled = newName.isNotBlank(),
                    onClick = { onCreatePlaylist(newName) },
                )
            }

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one above to add this video.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrutalTheme.colors.inkMuted,
                )
            } else {
                playlists.forEach { playlist ->
                    val alreadyIn = playlist.items.any { it.uri == video.uri }
                    NeoCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { if (!alreadyIn) onSelectPlaylist(playlist) },
                        backgroundColor = if (alreadyIn) BrutalTheme.colors.surfaceAlt else BrutalTheme.colors.surface,
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = BrutalTheme.colors.ink,
                                )
                                Text(
                                    text = "${playlist.items.size} items",
                                    style = BrutalMonoStyles.CodecTag,
                                    color = BrutalTheme.colors.inkMuted,
                                )
                            }
                            NeoChip(
                                text = if (alreadyIn) "ADDED" else "ADD",
                                selected = !alreadyIn,
                                selectedColor = BrutalTheme.colors.accentMint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    video: VideoItem,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    NeoDialog(
        title = "Delete Video File?",
        onDismiss = onDismiss,
        headerColor = BrutalTheme.colors.accentPink,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "This will permanently remove \"${video.fileName}\" from your device storage.",
                style = MaterialTheme.typography.bodyMedium,
                color = BrutalTheme.colors.ink,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                NeoButton(
                    text = "CANCEL",
                    containerColor = BrutalTheme.colors.surfaceAlt,
                    contentColor = BrutalTheme.colors.ink,
                    onClick = onDismiss,
                )
                Spacer(Modifier.width(10.dp))
                NeoButton(
                    text = "DELETE",
                    leadingIcon = Icons.Default.Delete,
                    containerColor = BrutalTheme.colors.accentPink,
                    onClick = onConfirm,
                )
            }
        }
    }
}
