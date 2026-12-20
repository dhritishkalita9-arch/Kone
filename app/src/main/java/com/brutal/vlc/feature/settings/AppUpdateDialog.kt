package com.brutal.vlc.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.brutal.vlc.BuildConfig
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.update.AppUpdateManager
import com.brutal.vlc.core.update.UpdateCheckState
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.BrutalTheme
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoDialog
import kotlin.math.roundToInt

@Composable
fun AppUpdateDialog(
    state: UpdateCheckState,
    updateManager: AppUpdateManager,
) {
    val context = LocalContext.current
    val info = when (state) {
        is UpdateCheckState.Available -> state.info
        is UpdateCheckState.Downloading -> state.info
        is UpdateCheckState.PermissionRequired -> state.info
        is UpdateCheckState.ReadyToInstall -> state.info
        is UpdateCheckState.Error -> state.info ?: return
        else -> return
    }

    val headerColor = when (state) {
        is UpdateCheckState.Error -> BrutalTheme.colors.accentPink
        is UpdateCheckState.ReadyToInstall -> BrutalTheme.colors.accentMint
        else -> BrutalTheme.colors.accentYellow
    }
    val dialogTitle = when (state) {
        is UpdateCheckState.Available -> "UPDATE AVAILABLE"
        is UpdateCheckState.Downloading -> "DOWNLOADING UPDATE"
        is UpdateCheckState.PermissionRequired -> "ALLOW INSTALLS"
        is UpdateCheckState.ReadyToInstall -> "READY TO INSTALL"
        is UpdateCheckState.Error -> "UPDATE FAILED"
        else -> "UPDATE"
    }

    NeoDialog(
        title = dialogTitle,
        onDismiss = { updateManager.dismissDialog() },
        headerColor = headerColor,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NeoChip(
                    text = "CURRENT v${BuildConfig.VERSION_NAME}",
                    selected = false,
                )
                Text(
                    text = "→",
                    style = BrutalMonoStyles.SpeedPill,
                    color = BrutalTheme.colors.ink,
                )
                NeoChip(
                    text = "NEW ${info.tagName}",
                    selected = true,
                    selectedColor = BrutalTheme.colors.accentMint,
                )
                if (info.apkSizeBytes > 0L) {
                    NeoChip(
                        text = FormatUtils.formatFileSize(info.apkSizeBytes),
                        selected = false,
                    )
                }
            }

            if (info.releaseNotes.isNotBlank() && state is UpdateCheckState.Available) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 190.dp)
                        .background(BrutalTheme.colors.surfaceAlt)
                        .border(2.dp, BrutalTheme.colors.border)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "WHAT'S NEW",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Text(
                        text = info.releaseNotes
                            .replace("### ", "")
                            .replace("## ", "")
                            .replace("**", ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalTheme.colors.ink,
                    )
                }
            }

            when (state) {
                is UpdateCheckState.Available -> {
                    if (info.expectedSha256 != null) {
                        Text(
                            text = "SHA-256 verification enabled for this download.",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.inkMuted,
                        )
                    }
                    NeoButton(
                        text = "UPDATE NOW",
                        leadingIcon = Icons.Default.Download,
                        containerColor = BrutalTheme.colors.accentYellow,
                        onClick = { updateManager.downloadUpdate(info, context) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NeoButton(
                            text = "LATER",
                            containerColor = BrutalTheme.colors.surface,
                            contentColor = BrutalTheme.colors.ink,
                            onClick = { updateManager.dismissDialog() },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "SKIP",
                            containerColor = BrutalTheme.colors.accentPink,
                            onClick = { updateManager.skipUpdate(info.tagName) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is UpdateCheckState.Downloading -> {
                    val pct = (state.progress * 100f).roundToInt().coerceIn(0, 100)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .background(BrutalTheme.colors.surfaceAlt)
                                .border(2.dp, BrutalTheme.colors.border),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(state.progress.coerceIn(0.02f, 1f))
                                    .background(BrutalTheme.colors.accentMint),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val totalLabel = if (state.totalBytes > 0L) {
                                FormatUtils.formatFileSize(state.totalBytes)
                            } else {
                                "?"
                            }
                            Text(
                                text = "${FormatUtils.formatFileSize(state.bytesRead)} / $totalLabel",
                                style = BrutalMonoStyles.Timestamp,
                                color = BrutalTheme.colors.ink,
                            )
                            Text(
                                text = "$pct%",
                                style = BrutalMonoStyles.SpeedPill,
                                color = BrutalTheme.colors.ink,
                            )
                        }
                    }
                    NeoButton(
                        text = "CANCEL DOWNLOAD",
                        containerColor = BrutalTheme.colors.accentPink,
                        onClick = { updateManager.cancelDownload() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                is UpdateCheckState.PermissionRequired -> {
                    Text(
                        text = "Android needs one-time permission to install Kone updates from outside the Play Store. Tap Open Settings, allow \"Install unknown apps\" for Kone, then return and tap Install.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalTheme.colors.ink,
                    )
                    NeoButton(
                        text = "OPEN SETTINGS",
                        leadingIcon = Icons.Default.Security,
                        containerColor = BrutalTheme.colors.accentYellow,
                        onClick = { updateManager.openUnknownSourcesSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NeoButton(
                        text = "INSTALL NOW",
                        leadingIcon = Icons.Default.InstallMobile,
                        containerColor = BrutalTheme.colors.accentMint,
                        onClick = { updateManager.triggerInstall(context) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                is UpdateCheckState.ReadyToInstall -> {
                    Text(
                        text = "Download verified and saved. Tap Install Now if Android's installer did not open automatically.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = BrutalTheme.colors.ink,
                    )
                    NeoButton(
                        text = "INSTALL NOW",
                        leadingIcon = Icons.Default.InstallMobile,
                        containerColor = BrutalTheme.colors.accentMint,
                        onClick = { updateManager.triggerInstall(context) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    NeoButton(
                        text = "CLOSE",
                        containerColor = BrutalTheme.colors.surface,
                        contentColor = BrutalTheme.colors.ink,
                        onClick = { updateManager.dismissDialog() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                is UpdateCheckState.Error -> {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalColors.PunchPink,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NeoButton(
                            text = "RETRY",
                            leadingIcon = Icons.Default.Refresh,
                            containerColor = BrutalTheme.colors.accentYellow,
                            onClick = { updateManager.downloadUpdate(info, context) },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "CLOSE",
                            containerColor = BrutalTheme.colors.surface,
                            contentColor = BrutalTheme.colors.ink,
                            onClick = { updateManager.dismissDialog() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                else -> Unit
            }
        }
    }
}
