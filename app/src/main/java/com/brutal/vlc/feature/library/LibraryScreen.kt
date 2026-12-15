package com.brutal.vlc.feature.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brutal.vlc.core.model.ContinueWatchingItem
import com.brutal.vlc.core.model.FolderGroup
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.model.LibrarySortMode
import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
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
import com.brutal.vlc.ui.theme.NeoIconButton
import com.brutal.vlc.ui.theme.NeoTextField

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onPlayMedia: (uri: Uri, title: String?, folderPath: String?, resumeMs: Long, audioOnly: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasMediaPermissionNow(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VIDEO,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        viewModel.onPermissionUpdated(hasMediaPermissionNow())
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onPlayMedia(uri, uri.lastPathSegment, null, 0L, false)
        }
    }

    LaunchedEffect(Unit) {
        val granted = hasMediaPermissionNow()
        viewModel.onPermissionUpdated(granted)
        if (!granted) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasMediaPermissionNow()
                viewModel.onPermissionUpdated(granted)
                if (granted) {
                    viewModel.refreshLibrary()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = state.selectedSeries != null || state.selectedFolder != null) {
        if (state.selectedSeries != null) {
            viewModel.closeSeries()
        } else {
            viewModel.closeFolder()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LibraryTopBar(
                state = state,
                onBackFolder = { viewModel.closeFolder() },
                onBackSeries = { viewModel.closeSeries() },
                onOpenFile = { openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*")) },
                onOpenUrl = { viewModel.setStreamUrlDialogVisible(true) },
                onOpenHidden = { viewModel.setHiddenFoldersSheetVisible(true) },
                onOpenSort = { viewModel.setSortSheetVisible(true) },
                onRefresh = { viewModel.refreshLibrary() },
                onHideSelectedFolder = { path -> viewModel.hideFolder(path) },
            )

            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                NeoTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = when {
                        state.selectedSeries != null -> "Filter episodes in ${state.selectedSeries?.seriesName}..."
                        state.selectedFolder != null -> "Filter videos in ${state.selectedFolder?.folderName}..."
                        else -> "Search series, folders, MKV, MP4..."
                    },
                    leadingIcon = Icons.Default.Search,
                    trailingContent = if (state.searchQuery.isNotEmpty()) {
                        {
                            NeoIconButton(
                                icon = Icons.Default.Close,
                                contentDescription = "Clear search",
                                onClick = { viewModel.updateSearchQuery("") },
                                size = 28.dp,
                                iconSize = 14.dp,
                                shadowOffset = 2.dp,
                            )
                        }
                    } else {
                        null
                    },
                )
            }

            if (state.selectedSeries == null && state.selectedFolder == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NeoChip(
                        text = "FOLDERS (${state.folders.size})",
                        selected = state.viewMode == LibraryViewMode.FOLDERS,
                        selectedColor = BrutalTheme.colors.accentYellow,
                        onClick = { viewModel.setViewMode(LibraryViewMode.FOLDERS) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                    NeoChip(
                        text = "SERIES (${state.series.size})",
                        selected = state.viewMode == LibraryViewMode.SERIES,
                        selectedColor = BrutalTheme.colors.accentMint,
                        onClick = { viewModel.setViewMode(LibraryViewMode.SERIES) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                    NeoChip(
                        text = "ALL VIDEOS (${state.totalVideoCount})",
                        selected = state.viewMode == LibraryViewMode.VIDEOS,
                        selectedColor = BrutalTheme.colors.accentPink,
                        onClick = { viewModel.setViewMode(LibraryViewMode.VIDEOS) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.hasMediaPermission) {
                    item(key = "perm_banner") {
                        PermissionRequestCard(
                            onGrantClick = { permissionLauncher.launch(requiredPermissions) },
                            onOpenSafClick = {
                                openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
                            },
                        )
                    }
                }

                val selectedSeries = state.selectedSeries
                val selectedFolder = state.selectedFolder

                when {
                    selectedSeries != null -> {
                        item(key = "series_stats") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NeoChip(
                                    text = "${selectedSeries.items.size} EPISODES",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentMint,
                                )
                                NeoChip(
                                    text = "${selectedSeries.seasonCount} SEASON${if (selectedSeries.seasonCount == 1) "" else "S"}",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentYellow,
                                )
                                NeoChip(
                                    text = FormatUtils.formatFileSize(selectedSeries.totalSizeBytes),
                                    selected = false,
                                )
                            }
                        }

                        selectedSeries.resumeItem?.let { resumeEp ->
                            item(key = "series_play_next") {
                                NeoButton(
                                    text = if (resumeEp.resumePositionMs > 0L) {
                                        "RESUME: ${resumeEp.title}"
                                    } else {
                                        "PLAY EPISODE 1"
                                    },
                                    leadingIcon = Icons.Default.PlayArrow,
                                    containerColor = BrutalTheme.colors.accentYellow,
                                    onClick = {
                                        onPlayMedia(
                                            Uri.parse(resumeEp.uri),
                                            resumeEp.title,
                                            resumeEp.folderPath,
                                            resumeEp.resumePositionMs,
                                            resumeEp.isAudioOnly,
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        items(
                            items = state.filteredVideosInSelectedSeries,
                            key = { "series_ep:${it.uri}" },
                        ) { ep ->
                            VideoRowCard(
                                video = ep,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                onClick = {
                                    onPlayMedia(
                                        Uri.parse(ep.uri),
                                        ep.title,
                                        ep.folderPath,
                                        ep.resumePositionMs,
                                        ep.isAudioOnly,
                                    )
                                },
                            )
                        }
                    }

                    selectedFolder != null -> {
                        item(key = "folder_stats") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NeoChip(
                                    text = "${selectedFolder.itemCount} FILES",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentMint,
                                )
                                NeoChip(
                                    text = FormatUtils.formatDuration(selectedFolder.totalDurationMs),
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentYellow,
                                )
                                NeoChip(
                                    text = FormatUtils.formatFileSize(selectedFolder.totalSizeBytes),
                                    selected = false,
                                )
                            }
                        }

                        if (state.selectedFolderSubSeries.isNotEmpty()) {
                            item(key = "folder_subseries_header") {
                                SectionHeader(
                                    title = "SERIES IN THIS FOLDER",
                                    badge = "${state.selectedFolderSubSeries.size}",
                                    badgeColor = BrutalTheme.colors.accentMint,
                                )
                            }
                            items(
                                items = state.selectedFolderSubSeries,
                                key = { "folder_sub:${it.seriesKey}" },
                            ) { grp ->
                                SeriesRowCard(
                                    series = grp,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = { viewModel.openSeries(grp.seriesKey) },
                                )
                            }
                            if (state.selectedFolderLooseVideos.isNotEmpty()) {
                                item(key = "folder_loose_header") {
                                    SectionHeader(
                                        title = "OTHER VIDEOS",
                                        badge = "${state.selectedFolderLooseVideos.size}",
                                        badgeColor = BrutalTheme.colors.accentYellow,
                                    )
                                }
                            }
                        }

                        items(
                            items = state.selectedFolderLooseVideos,
                            key = { "vid:${it.uri}" },
                        ) { video ->
                            VideoRowCard(
                                video = video,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                onClick = {
                                    onPlayMedia(
                                        Uri.parse(video.uri),
                                        video.title,
                                        video.folderPath,
                                        video.resumePositionMs,
                                        video.isAudioOnly,
                                    )
                                },
                            )
                        }
                    }

                    state.viewMode == LibraryViewMode.SERIES -> {
                        item(key = "all_series_header") {
                            SectionHeader(
                                title = if (state.isScanning) "GROUPING SERIES..." else "TV SERIES & SHOWS",
                                badge = "${state.series.size} SERIES",
                                badgeColor = BrutalTheme.colors.accentMint,
                            )
                        }
                        if (state.series.isEmpty() && state.hasMediaPermission && !state.isScanning) {
                            item(key = "empty_series") {
                                EmptyLibraryCard(
                                    hasHiddenFolders = state.hiddenFolders.isNotEmpty(),
                                    onOpenSaf = {
                                        openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
                                    },
                                    onManageHidden = { viewModel.setHiddenFoldersSheetVisible(true) },
                                )
                            }
                        } else {
                            items(
                                items = state.series,
                                key = { "series_tab:${it.seriesKey}" },
                            ) { grp ->
                                SeriesRowCard(
                                    series = grp,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = { viewModel.openSeries(grp.seriesKey) },
                                )
                            }
                        }
                    }

                    state.viewMode == LibraryViewMode.VIDEOS -> {
                        item(key = "all_videos_header") {
                            SectionHeader(
                                title = "ALL VIDEOS",
                                badge = "${state.allVideos.size} FILES // ${state.sortMode.label}",
                                badgeColor = BrutalTheme.colors.accentPink,
                            )
                        }
                        items(
                            items = state.allVideos,
                            key = { "all_vid:${it.uri}" },
                        ) { video ->
                            VideoRowCard(
                                video = video,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                onClick = {
                                    onPlayMedia(
                                        Uri.parse(video.uri),
                                        video.title,
                                        video.folderPath,
                                        video.resumePositionMs,
                                        video.isAudioOnly,
                                    )
                                },
                            )
                        }
                    }

                    else -> {
                        if (state.continueWatching.isNotEmpty() && state.searchQuery.isBlank()) {
                            item(key = "cw_header") {
                                SectionHeader(
                                    title = "CONTINUE WATCHING",
                                    badge = "${state.continueWatching.size}",
                                    badgeColor = BrutalTheme.colors.accentPink,
                                )
                            }
                            item(key = "cw_carousel") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                ) {
                                    items(
                                        items = state.continueWatching,
                                        key = { it.uri },
                                    ) { cw ->
                                        ContinueWatchingCard(
                                            item = cw,
                                            thumbnailLoader = viewModel.thumbnailLoader,
                                            onClick = {
                                                onPlayMedia(
                                                    Uri.parse(cw.uri),
                                                    cw.title,
                                                    cw.folderPath,
                                                    cw.positionMs,
                                                    false,
                                                )
                                            },
                                            onRemove = { viewModel.removeContinueWatching(cw.uri) },
                                        )
                                    }
                                }
                            }
                        }

                        if (state.recentSeriesStrip.isNotEmpty() && state.searchQuery.isBlank()) {
                            item(key = "recent_series_header") {
                                SectionHeader(
                                    title = "SERIES & SHOWS",
                                    badge = "${state.series.size} SERIES",
                                    badgeColor = BrutalTheme.colors.accentMint,
                                )
                            }
                            item(key = "recent_series_carousel") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                ) {
                                    items(
                                        items = state.recentSeriesStrip,
                                        key = { "strip:${it.seriesKey}" },
                                    ) { grp ->
                                        SeriesStripCard(
                                            series = grp,
                                            thumbnailLoader = viewModel.thumbnailLoader,
                                            onClick = { viewModel.openSeries(grp.seriesKey) },
                                        )
                                    }
                                }
                            }
                        }

                        if (state.searchQuery.isNotBlank() && state.series.isNotEmpty()) {
                            item(key = "search_series_header") {
                                SectionHeader(
                                    title = "MATCHING SERIES",
                                    badge = "${state.series.size}",
                                    badgeColor = BrutalTheme.colors.accentMint,
                                )
                            }
                            items(
                                items = state.series,
                                key = { "search_series:${it.seriesKey}" },
                            ) { grp ->
                                SeriesRowCard(
                                    series = grp,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = { viewModel.openSeries(grp.seriesKey) },
                                )
                            }
                        }

                        item(key = "folders_header") {
                            SectionHeader(
                                title = if (state.isScanning) "SCANNING FOLDERS..." else "FOLDERS",
                                badge = "${state.folders.size} FOLDERS // ${state.sortMode.label}",
                                badgeColor = BrutalTheme.colors.accentYellow,
                            )
                        }

                        if (state.folders.isEmpty() && state.hasMediaPermission && !state.isScanning) {
                            item(key = "empty_folders") {
                                EmptyLibraryCard(
                                    hasHiddenFolders = state.hiddenFolders.isNotEmpty(),
                                    onOpenSaf = {
                                        openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
                                    },
                                    onManageHidden = { viewModel.setHiddenFoldersSheetVisible(true) },
                                )
                            }
                        } else {
                            items(
                                items = state.folders,
                                key = { "folder:${it.folderPath}" },
                            ) { folder ->
                                FolderRowCard(
                                    folder = folder,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = { viewModel.openFolder(folder.folderPath) },
                                    onHide = { viewModel.hideFolder(folder.folderPath) },
                                )
                            }
                        }

                        if (state.searchMatchedVideos.isNotEmpty()) {
                            item(key = "search_videos_header") {
                                SectionHeader(
                                    title = "MATCHING FILES",
                                    badge = "${state.searchMatchedVideos.size}",
                                    badgeColor = BrutalTheme.colors.accentMint,
                                )
                            }
                            items(
                                items = state.searchMatchedVideos,
                                key = { "search:${it.uri}" },
                            ) { video ->
                                VideoRowCard(
                                    video = video,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = {
                                        onPlayMedia(
                                            Uri.parse(video.uri),
                                            video.title,
                                            video.folderPath,
                                            video.resumePositionMs,
                                            video.isAudioOnly,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.showSortSheet) {
            NeoBottomSheetOverlay(
                title = "Sort Library",
                onDismiss = { viewModel.setSortSheetVisible(false) },
                headerColor = BrutalTheme.colors.accentYellow,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibrarySortMode.entries.forEach { mode ->
                        val active = mode == state.sortMode
                        NeoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewModel.setSortMode(mode) },
                            backgroundColor = if (active) BrutalTheme.colors.accentMint else BrutalTheme.colors.surface,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (active) BrutalColors.PureBlack else BrutalTheme.colors.ink,
                                )
                                if (active) {
                                    NeoChip(text = "ACTIVE", selected = true)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.showHiddenFoldersSheet) {
            NeoBottomSheetOverlay(
                title = "Hidden Folders",
                onDismiss = { viewModel.setHiddenFoldersSheetVisible(false) },
                headerColor = BrutalTheme.colors.accentPink,
            ) {
                if (state.hiddenFolders.isEmpty()) {
                    Text(
                        text = "No hidden folders. Tap the eye-off icon on any folder card to hide WhatsApp, Telegram, or cache clutter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrutalTheme.colors.inkMuted,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.hiddenFolders.forEach { path ->
                            NeoCard(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = path,
                                        style = BrutalMonoStyles.Timestamp,
                                        color = BrutalTheme.colors.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    NeoButton(
                                        text = "UNHIDE",
                                        leadingIcon = Icons.Default.Visibility,
                                        containerColor = BrutalTheme.colors.accentMint,
                                        onClick = { viewModel.unhideFolder(path) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.showStreamUrlDialog) {
            var urlInput by rememberSaveable { mutableStateOf("https://") }
            NeoDialog(
                title = "Open Network Stream",
                onDismiss = { viewModel.setStreamUrlDialogVisible(false) },
                headerColor = BrutalTheme.colors.accentMint,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "HTTP / HTTPS / RTSP / RTMP / HLS (.m3u8) / SMB / FTP / WebDAV",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                    NeoTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        placeholder = "rtsp:// or https://stream.m3u8",
                        textStyle = BrutalMonoStyles.Timestamp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        NeoButton(
                            text = "CANCEL",
                            containerColor = BrutalTheme.colors.surfaceAlt,
                            contentColor = BrutalTheme.colors.ink,
                            onClick = { viewModel.setStreamUrlDialogVisible(false) },
                        )
                        Spacer(Modifier.width(10.dp))
                        NeoButton(
                            text = "PLAY",
                            leadingIcon = Icons.Default.PlayArrow,
                            containerColor = BrutalTheme.colors.accentYellow,
                            enabled = urlInput.isNotBlank() && urlInput != "https://",
                            onClick = {
                                val trimmed = urlInput.trim()
                                viewModel.setStreamUrlDialogVisible(false)
                                onPlayMedia(Uri.parse(trimmed), trimmed, trimmed, 0L, false)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTopBar(
    state: LibraryUiState,
    onBackFolder: () -> Unit,
    onBackSeries: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenUrl: () -> Unit,
    onOpenHidden: () -> Unit,
    onOpenSort: () -> Unit,
    onRefresh: () -> Unit,
    onHideSelectedFolder: (String) -> Unit,
) {
    val selectedSeries = state.selectedSeries
    val selectedFolder = state.selectedFolder
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            if (selectedSeries != null) {
                NeoIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBackSeries,
                    containerColor = BrutalTheme.colors.accentMint,
                    contentColor = BrutalColors.PureBlack,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = selectedSeries.seriesName.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BrutalTheme.colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${selectedSeries.items.size} EPISODES • ${selectedSeries.seasonCount} SEASON${if (selectedSeries.seasonCount == 1) "" else "S"}",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (selectedFolder != null) {
                NeoIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to folders",
                    onClick = onBackFolder,
                    containerColor = BrutalTheme.colors.accentYellow,
                    contentColor = BrutalColors.PureBlack,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = selectedFolder.folderName.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BrutalTheme.colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selectedFolder.folderPath,
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .background(BrutalTheme.colors.accentYellow)
                                .border(2.5.dp, BrutalTheme.colors.border)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "KONE",
                                style = MaterialTheme.typography.headlineMedium,
                                color = BrutalColors.PureBlack,
                            )
                        }
                    }
                    Text(
                        text = "${state.folders.size} FOLDERS • ${state.totalVideoCount} VIDEOS",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (selectedSeries != null) {
                // Series view only shows refresh/sort when browsing
            } else if (selectedFolder != null) {
                NeoIconButton(
                    icon = Icons.Default.VisibilityOff,
                    contentDescription = "Hide this folder",
                    onClick = { onHideSelectedFolder(selectedFolder.folderPath) },
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            } else {
                NeoIconButton(
                    icon = Icons.Default.FolderOpen,
                    contentDescription = "Open file via system picker",
                    onClick = onOpenFile,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                NeoIconButton(
                    icon = Icons.Default.Link,
                    contentDescription = "Open stream URL",
                    onClick = onOpenUrl,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                NeoIconButton(
                    icon = Icons.Default.VisibilityOff,
                    contentDescription = "Hidden folders",
                    onClick = onOpenHidden,
                    containerColor = if (state.hiddenFolders.isNotEmpty()) {
                        BrutalTheme.colors.accentPink
                    } else {
                        BrutalTheme.colors.surface
                    },
                    contentColor = if (state.hiddenFolders.isNotEmpty()) {
                        BrutalColors.PureBlack
                    } else {
                        BrutalTheme.colors.ink
                    },
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
            NeoIconButton(
                icon = Icons.Default.SwapVert,
                contentDescription = "Sort library",
                onClick = onOpenSort,
                size = 38.dp,
                iconSize = 18.dp,
            )
            NeoIconButton(
                icon = Icons.Default.Refresh,
                contentDescription = "Refresh scan",
                onClick = onRefresh,
                containerColor = BrutalTheme.colors.accentYellow,
                contentColor = BrutalColors.PureBlack,
                size = 38.dp,
                iconSize = 18.dp,
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    badge: String,
    badgeColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = BrutalTheme.colors.ink,
        )
        NeoChip(
            text = badge,
            selected = true,
            selectedColor = badgeColor,
        )
    }
}

@Composable
private fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.width(230.dp),
        onClick = onClick,
        contentPadding = PaddingValues(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .border(2.dp, BrutalTheme.colors.border)
                    .background(BrutalColors.CharcoalAlt),
            ) {
                AsyncVideoThumbnail(
                    uriString = item.uri,
                    thumbnailLoader = thumbnailLoader,
                    isAudio = false,
                    modifier = Modifier.fillMaxSize(),
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item.isNetwork) {
                            OverlayTag(text = "NET", bg = BrutalTheme.colors.accentMint)
                        }
                        item.resolutionTag?.let { res ->
                            OverlayTag(text = res, bg = BrutalTheme.colors.accentYellow)
                        }
                        SeriesGrouper.shortCodecTag(item.codecTag)?.let { codec ->
                            OverlayTag(text = codec, bg = BrutalColors.PureWhite)
                        }
                    }

                    Spacer(Modifier.width(4.dp))

                    NeoIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Remove from continue watching",
                        onClick = onRemove,
                        size = 24.dp,
                        iconSize = 13.dp,
                        shadowOffset = 2.dp,
                    )
                }

                OverlayTag(
                    text = "${FormatUtils.formatDuration(item.positionMs)} / ${FormatUtils.formatDuration(item.durationMs)}",
                    bg = BrutalColors.PureBlack,
                    fg = BrutalColors.AcidYellow,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                )
            }

            BrutalProgressBar(
                fraction = item.progressFraction,
                fillColor = BrutalTheme.colors.accentYellow,
            )

            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                color = BrutalTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FolderRowCard(
    folder: FolderGroup,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
    onHide: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 86.dp, height = 62.dp)
                    .border(2.dp, BrutalTheme.colors.border)
                    .background(BrutalTheme.colors.surfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                val preview = folder.previewUri
                if (preview != null) {
                    AsyncVideoThumbnail(
                        uriString = preview,
                        thumbnailLoader = thumbnailLoader,
                        isAudio = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = BrutalTheme.colors.ink,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .background(BrutalTheme.colors.accentYellow)
                        .border(1.dp, BrutalColors.PureBlack)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = BrutalColors.PureBlack,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = folder.folderName,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = folder.folderPath,
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalTheme.colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NeoChip(
                        text = "${folder.itemCount} ${if (folder.itemCount == 1) "FILE" else "FILES"}",
                        selected = true,
                        selectedColor = BrutalTheme.colors.accentMint,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    NeoChip(
                        text = FormatUtils.formatDuration(folder.totalDurationMs),
                        selected = true,
                        selectedColor = BrutalTheme.colors.accentYellow,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    NeoChip(
                        text = FormatUtils.formatFileSize(folder.totalSizeBytes),
                        selected = false,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Spacer(Modifier.width(6.dp))

            NeoIconButton(
                icon = Icons.Default.VisibilityOff,
                contentDescription = "Hide folder ${folder.folderName}",
                onClick = onHide,
                size = 34.dp,
                iconSize = 16.dp,
                shadowOffset = 2.dp,
            )
        }
    }
}

@Composable
private fun VideoRowCard(
    video: VideoItem,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 114.dp, height = 66.dp)
                        .border(2.dp, BrutalTheme.colors.border)
                        .background(BrutalColors.CharcoalAlt),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncVideoThumbnail(
                        uriString = video.uri,
                        thumbnailLoader = thumbnailLoader,
                        isAudio = video.isAudioOnly,
                        modifier = Modifier.fillMaxSize(),
                    )
                    OverlayTag(
                        text = FormatUtils.formatDuration(video.durationMs),
                        bg = BrutalColors.PureBlack,
                        fg = BrutalColors.AcidYellow,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = BrutalTheme.colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        video.resolutionBadge?.let { res ->
                            NeoChip(
                                text = res,
                                selected = true,
                                selectedColor = BrutalTheme.colors.accentYellow,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        NeoChip(
                            text = video.containerBadge,
                            selected = true,
                            selectedColor = BrutalTheme.colors.accentMint,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        )
                        NeoChip(
                            text = FormatUtils.formatFileSize(video.sizeBytes),
                            selected = false,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    if (video.resumePositionMs > 0L) {
                        Text(
                            text = "RESUME @ ${FormatUtils.formatDuration(video.resumePositionMs)}",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.accentPink,
                        )
                    }
                }
            }

            if (video.resumePositionMs > 0L && video.durationMs > 0L) {
                BrutalProgressBar(
                    fraction = (video.resumePositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f),
                    fillColor = BrutalTheme.colors.accentPink,
                )
            }
        }
    }
}

@Composable
private fun AsyncVideoThumbnail(
    uriString: String,
    thumbnailLoader: VideoThumbnailLoader,
    isAudio: Boolean,
    modifier: Modifier = Modifier,
) {
    val cached = remember(uriString) { thumbnailLoader.getCached(uriString) }
    val bitmap by produceState<ImageBitmap?>(initialValue = cached, key1 = uriString, key2 = isAudio) {
        if (!isAudio && value == null) {
            value = thumbnailLoader.loadThumbnail(uriString)
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(BrutalColors.CharcoalAlt),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isAudio) Icons.Default.AudioFile else Icons.Default.VideoFile,
                contentDescription = null,
                tint = BrutalColors.AcidYellow,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun SeriesStripCard(
    series: SeriesGroup,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.width(178.dp),
        onClick = onClick,
        contentPadding = PaddingValues(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .border(2.dp, BrutalTheme.colors.border)
                    .background(BrutalColors.CharcoalAlt),
            ) {
                series.previewUri?.let { uri ->
                    AsyncVideoThumbnail(
                        uriString = uri,
                        thumbnailLoader = thumbnailLoader,
                        isAudio = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OverlayTag(
                        text = "${series.items.size} EP",
                        bg = BrutalTheme.colors.accentMint,
                    )
                    if (series.seasonCount > 1) {
                        OverlayTag(
                            text = "${series.seasonCount}S",
                            bg = BrutalTheme.colors.accentYellow,
                        )
                    }
                }
                OverlayTag(
                    text = FormatUtils.formatDuration(series.totalDurationMs),
                    bg = BrutalColors.PureBlack,
                    fg = BrutalColors.AcidYellow,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp),
                )
            }
            Text(
                text = series.seriesName,
                style = MaterialTheme.typography.titleSmall,
                color = BrutalTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SeriesRowCard(
    series: SeriesGroup,
    thumbnailLoader: VideoThumbnailLoader,
    onClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 64.dp)
                    .border(2.dp, BrutalTheme.colors.border)
                    .background(BrutalColors.CharcoalAlt),
                contentAlignment = Alignment.Center,
            ) {
                val preview = series.previewUri
                if (preview != null) {
                    AsyncVideoThumbnail(
                        uriString = preview,
                        thumbnailLoader = thumbnailLoader,
                        isAudio = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.VideoFile,
                        contentDescription = null,
                        tint = BrutalColors.AcidYellow,
                        modifier = Modifier.size(26.dp),
                    )
                }
                OverlayTag(
                    text = "SERIES",
                    bg = BrutalTheme.colors.accentMint,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = series.seriesName,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NeoChip(
                        text = "${series.items.size} EPISODES",
                        selected = true,
                        selectedColor = BrutalTheme.colors.accentMint,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    NeoChip(
                        text = "${series.seasonCount}S",
                        selected = true,
                        selectedColor = BrutalTheme.colors.accentYellow,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    NeoChip(
                        text = FormatUtils.formatFileSize(series.totalSizeBytes),
                        selected = false,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayTag(
    text: String,
    bg: Color,
    modifier: Modifier = Modifier,
    fg: Color = BrutalColors.PureBlack,
) {
    Box(
        modifier = modifier
            .background(bg)
            .border(1.5.dp, BrutalColors.PureBlack)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = BrutalMonoStyles.CodecTag,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun BrutalProgressBar(
    fraction: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val borderColor = BrutalTheme.colors.border
    val trackColor = BrutalTheme.colors.surfaceAlt
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(7.dp)
            .border(1.5.dp, borderColor),
    ) {
        drawRect(color = trackColor, topLeft = Offset.Zero, size = size)
        if (clamped > 0f) {
            drawRect(
                color = fillColor,
                topLeft = Offset.Zero,
                size = Size(width = size.width * clamped, height = size.height),
            )
        }
    }
}

@Composable
private fun PermissionRequestCard(
    onGrantClick: () -> Unit,
    onOpenSafClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = BrutalTheme.colors.accentYellow,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "STORAGE PERMISSION NEEDED",
                style = MaterialTheme.typography.titleMedium,
                color = BrutalColors.PureBlack,
            )
            Text(
                text = "Grant media access so KONE can group local videos by folder and load thumbnails—or pick any file directly via the system picker.",
                style = MaterialTheme.typography.bodyMedium,
                color = BrutalColors.PureBlack,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeoButton(
                    text = "GRANT ACCESS",
                    containerColor = BrutalTheme.colors.accentMint,
                    onClick = onGrantClick,
                )
                NeoButton(
                    text = "PICK FILE",
                    containerColor = BrutalColors.PureWhite,
                    onClick = onOpenSafClick,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    hasHiddenFolders: Boolean,
    onOpenSaf: () -> Unit,
    onManageHidden: () -> Unit,
) {
    NeoCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "NO VISIBLE VIDEOS FOUND",
                style = MaterialTheme.typography.titleMedium,
                color = BrutalTheme.colors.ink,
            )
            Text(
                text = "Check .nomedia folders or open any video file directly via SAF / Network stream URL.",
                style = MaterialTheme.typography.bodyMedium,
                color = BrutalTheme.colors.inkMuted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeoButton(
                    text = "OPEN FILE",
                    leadingIcon = Icons.Default.FolderOpen,
                    onClick = onOpenSaf,
                )
                if (hasHiddenFolders) {
                    NeoButton(
                        text = "HIDDEN FOLDERS",
                        containerColor = BrutalTheme.colors.accentPink,
                        onClick = onManageHidden,
                    )
                }
            }
        }
    }
}
