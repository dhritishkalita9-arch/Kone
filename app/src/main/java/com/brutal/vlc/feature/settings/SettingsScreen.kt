package com.brutal.vlc.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brutal.vlc.BuildConfig
import com.brutal.vlc.core.model.DecoderMode
import com.brutal.vlc.core.model.DoubleTapMode
import com.brutal.vlc.core.ui.AppIconManager
import com.brutal.vlc.core.ui.AppIconVariant
import com.brutal.vlc.core.update.UpdateCheckState
import com.brutal.vlc.ui.theme.BrutalColors
import com.brutal.vlc.ui.theme.BrutalMonoStyles
import com.brutal.vlc.ui.theme.BrutalTheme
import com.brutal.vlc.ui.theme.NeoButton
import com.brutal.vlc.ui.theme.NeoCard
import com.brutal.vlc.ui.theme.NeoChip
import com.brutal.vlc.ui.theme.NeoIconButton
import com.brutal.vlc.ui.theme.NeoSlider
import com.brutal.vlc.ui.theme.NeoTextField
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    var apiKeyDraft by remember { mutableStateOf(s.openSubtitlesApiKey) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var keySavedBanner by remember { mutableStateOf(false) }
    var activeIcon by remember { mutableStateOf(AppIconManager.currentVariant(context)) }

    LaunchedEffect(s.openSubtitlesApiKey) {
        if (apiKeyDraft.isEmpty() && s.openSubtitlesApiKey.isNotEmpty()) {
            apiKeyDraft = s.openSubtitlesApiKey
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)) {
                Text(
                    text = "SETTINGS & ENGINE",
                    style = MaterialTheme.typography.headlineSmall,
                    color = BrutalTheme.colors.ink,
                )
                Text(
                    text = "NEO-BRUTALIST SURFACE • GESTURES • DECODER • OPENSUBTITLES",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalTheme.colors.inkMuted,
                )
            }
        }

        // 1. Appearance: Warm Light vs AMOLED Pure Black
        item(key = "theme") {
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSectionTitle("SURFACE THEME")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NeoButton(
                            text = "WARM LIGHT",
                            leadingIcon = Icons.Default.LightMode,
                            containerColor = if (!s.amoledDarkTheme) BrutalTheme.colors.accentYellow else BrutalTheme.colors.surfaceAlt,
                            contentColor = if (!s.amoledDarkTheme) BrutalColors.PureBlack else BrutalTheme.colors.ink,
                            onClick = { viewModel.setAmoledDark(false) },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = "AMOLED DARK",
                            leadingIcon = Icons.Default.DarkMode,
                            containerColor = if (s.amoledDarkTheme) BrutalTheme.colors.accentMint else BrutalTheme.colors.surfaceAlt,
                            contentColor = if (s.amoledDarkTheme) BrutalColors.PureBlack else BrutalTheme.colors.ink,
                            onClick = { viewModel.setAmoledDark(true) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    SettingsToggleRow(
                        title = "AESTHETIC TACTILE SOUNDS",
                        subtitle = "Subtle mechanical pops & chimes paired with haptic feedback",
                        checked = s.uiSoundsEnabled,
                        onToggle = { viewModel.setUiSoundsEnabled(!s.uiSoundsEnabled) },
                    )
                    SettingsToggleRow(
                        title = "FORCE 120Hz HIGH REFRESH",
                        subtitle = "Keep OFF for better battery life (uses adaptive 60Hz / OS mode)",
                        checked = s.highRefreshRateEnabled,
                        onToggle = { viewModel.setHighRefreshRateEnabled(!s.highRefreshRateEnabled) },
                    )
                    SettingsToggleRow(
                        title = "BATTERY SAVER VIDEO SURFACE",
                        subtitle = "Use hardware SurfaceView (cooler/lower GPU; disables zoom subtitle isolation)",
                        checked = s.batterySaverSurfaceView,
                        onToggle = { viewModel.setBatterySaverSurfaceView(!s.batterySaverSurfaceView) },
                    )
                }
            }
        }

        // 1B. Dedicated App Icon Picker Feature (W2 Orange Glass default + Obsidian + W3 Flat)
        item(key = "app_icon_picker") {
            var iconStatusBanner by remember { mutableStateOf<String?>(null) }
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsSectionTitle("APP ICON PICKER")
                        NeoChip(
                            text = activeIcon.label,
                            selected = true,
                            selectedColor = BrutalTheme.colors.accentYellow,
                        )
                    }
                    Text(
                        text = "Choose any KONE icon below — it updates on your home screen automatically without reinstalling.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalTheme.colors.inkMuted,
                    )

                    AppIconVariant.entries.forEach { variant ->
                        val isSelected = activeIcon == variant
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isSelected) BrutalTheme.colors.accentYellow else BrutalTheme.colors.surfaceAlt,
                                )
                                .border(
                                    width = if (isSelected) 3.dp else 2.dp,
                                    color = BrutalTheme.colors.border,
                                )
                                .clickable {
                                    if (activeIcon != variant) {
                                        activeIcon = variant
                                        AppIconManager.applyVariant(context, variant)
                                        viewModel.setAppIconCode(variant.code)
                                        iconStatusBanner = "Switched to ${variant.label}. Your launcher will refresh shortly."
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = variant.previewRes),
                                contentDescription = variant.label,
                                modifier = Modifier.size(56.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = variant.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isSelected) BrutalColors.PureBlack else BrutalTheme.colors.ink,
                                    )
                                    if (variant.isDefault) {
                                        NeoChip(
                                            text = "DEFAULT",
                                            selected = true,
                                            selectedColor = BrutalColors.BoostOrange,
                                            contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = variant.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) BrutalColors.PureBlack else BrutalTheme.colors.inkMuted,
                                )
                            }
                            NeoChip(
                                text = if (isSelected) "ACTIVE" else "USE",
                                selected = isSelected,
                                selectedColor = BrutalTheme.colors.accentMint,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    iconStatusBanner?.let { msg ->
                        Text(
                            text = msg,
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.ink,
                        )
                    }
                }
            }
        }

        // 2. LibVLC Decoder & Network Engine
        item(key = "decoder_net") {
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSectionTitle("DEFAULT VIDEO DECODER")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DecoderMode.entries.forEach { mode ->
                            NeoChip(
                                text = mode.label,
                                selected = s.defaultDecoder == mode,
                                selectedColor = BrutalTheme.colors.accentMint,
                                onClick = { viewModel.setDefaultDecoder(mode) },
                            )
                        }
                    }
                    Text(
                        text = s.defaultDecoder.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalTheme.colors.inkMuted,
                    )

                    SettingsToggleRow(
                        title = "FORCE SMBv1 LEGACY PROTOCOL",
                        subtitle = "Enable for older routers, PS2 OPL shares, or Windows XP boxes",
                        checked = s.smbForceV1,
                        onToggle = { viewModel.setSmbForceV1(!s.smbForceV1) },
                    )

                    Text(
                        text = "NETWORK STREAM BUFFER (${s.networkCachingMs} MS)",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(500, 1500, 3000, 5000).forEach { ms ->
                            NeoChip(
                                text = "${ms}MS",
                                selected = s.networkCachingMs == ms,
                                selectedColor = BrutalTheme.colors.accentYellow,
                                onClick = { viewModel.setNetworkCachingMs(ms) },
                            )
                        }
                    }
                }
            }
        }

        // 3. Touch Gestures & Playback Controls
        item(key = "gestures") {
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSectionTitle("TOUCH-FIRST GESTURES")

                    SettingsToggleRow(
                        title = "HOLD-FOR-2X WITH SLIDE SPEED",
                        subtitle = "Long-press video canvas to jump to 2.0x; slide horizontally 1.5x–3.0x",
                        checked = s.holdFor2xEnabled,
                        onToggle = { viewModel.setHoldFor2xEnabled(!s.holdFor2xEnabled) },
                    )

                    Text(
                        text = "DEFAULT HOLD SPEED",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.5f, 2.0f, 2.5f, 3.0f).forEach { spd ->
                            NeoChip(
                                text = "${spd}X",
                                selected = kotlin.math.abs(s.holdSpeedDefault - spd) < 0.05f,
                                selectedColor = BrutalTheme.colors.accentYellow,
                                onClick = { viewModel.setHoldSpeedDefault(spd) },
                            )
                        }
                    }

                    SettingsToggleRow(
                        title = "EDGE BRIGHTNESS & VOLUME",
                        subtitle = "Left-edge vertical for brightness + Extra Dim; right-edge 1% exact volume",
                        checked = s.edgeGesturesEnabled,
                        onToggle = { viewModel.setEdgeGesturesEnabled(!s.edgeGesturesEnabled) },
                    )
                    SettingsToggleRow(
                        title = "LOCK TOUCH VOLUME SWIPE",
                        subtitle = "Disable right-edge volume swipes (use hardware keys or fine -1%/+1%)",
                        checked = s.volumeGestureLocked,
                        onToggle = { viewModel.setVolumeGestureLocked(!s.volumeGestureLocked) },
                    )
                    SettingsToggleRow(
                        title = "ALLOW VOLUME BOOST (>100%)",
                        subtitle = "Keep OFF to cap volume cleanly at 100% with no distortion",
                        checked = s.volumeBoostAllowed,
                        onToggle = { viewModel.setVolumeBoostAllowed(!s.volumeBoostAllowed) },
                    )
                    SettingsToggleRow(
                        title = "HORIZONTAL THUMBNAIL SCRUB",
                        subtitle = "Swipe anywhere across video canvas with live frame preview",
                        checked = s.horizontalScrubEnabled,
                        onToggle = { viewModel.setHorizontalScrubEnabled(!s.horizontalScrubEnabled) },
                    )
                    SettingsToggleRow(
                        title = "PINCH TO ZOOM & PAN (400%)",
                        subtitle = "Smooth 2-finger continuous zoom up to 400%",
                        checked = s.pinchZoomEnabled,
                        onToggle = { viewModel.setPinchZoomEnabled(!s.pinchZoomEnabled) },
                    )
                    SettingsToggleRow(
                        title = "AUTOPLAY NEXT EPISODE",
                        subtitle = "Auto-advance to the next episode or queued video on finish",
                        checked = s.autoPlayNextInFolder,
                        onToggle = { viewModel.setAutoPlayNextEpisode(!s.autoPlayNextInFolder) },
                    )

                    Text(
                        text = "DOUBLE-TAP ACTION",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DoubleTapMode.entries.forEach { mode ->
                            NeoChip(
                                text = mode.label,
                                selected = s.doubleTapMode == mode,
                                selectedColor = BrutalTheme.colors.accentYellow,
                                onClick = { viewModel.setDoubleTapMode(mode) },
                            )
                        }
                    }
                    Text(
                        text = s.doubleTapMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalTheme.colors.inkMuted,
                    )

                    Text(
                        text = "DOUBLE-TAP SEEK INTERVAL (${s.doubleTapSeekSeconds}S)",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { sec ->
                            NeoChip(
                                text = "${sec}S",
                                selected = s.doubleTapSeekSeconds == sec,
                                selectedColor = BrutalTheme.colors.accentMint,
                                onClick = { viewModel.setDoubleTapSeekSeconds(sec) },
                            )
                        }
                    }

                    Text(
                        text = "QUICK SKIP BUTTON (+${s.quickSkipSeconds}S)",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 85, 90).forEach { sec ->
                            NeoChip(
                                text = "+${sec}S",
                                selected = s.quickSkipSeconds == sec,
                                selectedColor = BrutalTheme.colors.accentYellow,
                                onClick = { viewModel.setQuickSkipSeconds(sec) },
                            )
                        }
                    }
                }
            }
        }

        // 4. Subtitles & OpenSubtitles REST API
        item(key = "subtitles") {
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSectionTitle("SUBTITLES & OPENSUBTITLES.COM")

                    Text(
                        text = "OVERLAY FONT SIZE (${s.subtitleFontSizeSp.roundToInt()} SP)",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    NeoSlider(
                        value = s.subtitleFontSizeSp,
                        onValueChange = { viewModel.setSubtitleFontSizeSp(it) },
                        valueRange = 14f..32f,
                    )

                    Text(
                        text = "OVERLAY BACKDROP OPACITY (${(s.subtitleBgOpacity * 100f).roundToInt()}%)",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    NeoSlider(
                        value = s.subtitleBgOpacity,
                        onValueChange = { viewModel.setSubtitleBgOpacity(it) },
                        valueRange = 0f..0.95f,
                    )

                    Text(
                        text = "OPENSUBTITLES V1 API KEY",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NeoTextField(
                            value = apiKeyDraft,
                            onValueChange = {
                                apiKeyDraft = it
                                keySavedBanner = false
                            },
                            placeholder = "Paste OpenSubtitles REST Api-Key",
                            textStyle = BrutalMonoStyles.Timestamp,
                            visualTransformation = if (apiKeyVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingContent = {
                                NeoIconButton(
                                    icon = if (apiKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (apiKeyVisible) "Hide API key" else "Show API key",
                                    onClick = { apiKeyVisible = !apiKeyVisible },
                                    size = 28.dp,
                                    iconSize = 15.dp,
                                    shadowOffset = 2.dp,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        NeoButton(
                            text = if (keySavedBanner) "SAVED" else "SAVE",
                            leadingIcon = Icons.Default.Save,
                            containerColor = BrutalTheme.colors.accentYellow,
                            onClick = {
                                viewModel.saveOpenSubtitlesApiKey(apiKeyDraft)
                                keySavedBanner = true
                            },
                        )
                    }
                }
            }
        }

        // 5. Library & Privacy
        item(key = "library_prefs") {
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsSectionTitle("LIBRARY & WATCH HISTORY")

                    SettingsToggleRow(
                        title = "RESPECT .NOMEDIA FILES",
                        subtitle = "Skip folders containing a .nomedia marker file",
                        checked = s.respectNoMedia,
                        onToggle = { viewModel.setRespectNoMedia(!s.respectNoMedia) },
                    )
                    SettingsToggleRow(
                        title = "INCLUDE AUDIO FILES IN LIBRARY",
                        subtitle = "Group FLAC, MP3, OPUS, M4A music folders into Library view",
                        checked = s.showAudioFilesInLibrary,
                        onToggle = { viewModel.setShowAudioFiles(!s.showAudioFilesInLibrary) },
                    )

                    if (state.hiddenFolders.isNotEmpty()) {
                        Text(
                            text = "HIDDEN FOLDERS (${state.hiddenFolders.size})",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.accentPink,
                        )
                        state.hiddenFolders.forEach { path ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = path,
                                    style = BrutalMonoStyles.Timestamp,
                                    color = BrutalTheme.colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                NeoChip(
                                    text = "RESTORE",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentMint,
                                    leadingIcon = Icons.Default.Visibility,
                                    onClick = { viewModel.unhideFolder(path) },
                                )
                            }
                        }
                    }

                    NeoButton(
                        text = "CLEAR CONTINUE WATCHING HISTORY",
                        leadingIcon = Icons.Default.CleaningServices,
                        containerColor = BrutalTheme.colors.accentPink,
                        onClick = { viewModel.clearWatchHistory() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 6. App Updates (GitHub Releases)
        item(key = "app_updates") {
            val uState = state.updateState
            NeoCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SettingsSectionTitle("APP UPDATES")
                        NeoChip(
                            text = "v${BuildConfig.VERSION_NAME}",
                            selected = true,
                            selectedColor = BrutalTheme.colors.accentMint,
                        )
                    }

                    SettingsToggleRow(
                        title = "AUTO-CHECK ON LAUNCH",
                        subtitle = "Quietly check GitHub Releases for newer Kone APKs on startup",
                        checked = s.autoCheckUpdates,
                        onToggle = { viewModel.setAutoCheckUpdates(!s.autoCheckUpdates) },
                    )

                    val statusText = when (uState) {
                        UpdateCheckState.Checking -> "Checking GitHub Releases..."
                        is UpdateCheckState.UpToDate -> "You're up to date (v${uState.currentVersion})."
                        is UpdateCheckState.Available -> "Update available: ${uState.info.tagName}"
                        is UpdateCheckState.Downloading -> "Downloading ${uState.info.tagName}..."
                        is UpdateCheckState.PermissionRequired -> "Permission needed to install ${uState.info.tagName}."
                        is UpdateCheckState.ReadyToInstall -> "${uState.info.tagName} is ready to install."
                        is UpdateCheckState.Error -> uState.message
                        UpdateCheckState.Idle -> null
                    }
                    if (statusText != null) {
                        Text(
                            text = statusText,
                            style = BrutalMonoStyles.Timestamp,
                            color = if (uState is UpdateCheckState.Error) {
                                BrutalColors.PunchPink
                            } else {
                                BrutalTheme.colors.inkMuted
                            },
                        )
                    }

                    NeoButton(
                        text = if (uState is UpdateCheckState.Checking) "CHECKING..." else "CHECK FOR UPDATES",
                        leadingIcon = Icons.Default.SystemUpdate,
                        containerColor = BrutalTheme.colors.accentYellow,
                        enabled = uState !is UpdateCheckState.Checking && uState !is UpdateCheckState.Downloading,
                        onClick = { viewModel.checkForUpdatesManual() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = BrutalTheme.colors.ink,
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = BrutalTheme.colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = BrutalTheme.colors.inkMuted,
            )
        }
        Spacer(Modifier.width(10.dp))
        NeoChip(
            text = if (checked) "ON" else "OFF",
            selected = checked,
            selectedColor = BrutalTheme.colors.accentMint,
            onClick = onToggle,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}
