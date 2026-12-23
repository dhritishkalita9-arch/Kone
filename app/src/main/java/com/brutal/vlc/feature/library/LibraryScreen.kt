package com.brutal.vlc.feature.library

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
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
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.brutal.vlc.R
import com.brutal.vlc.core.model.ContinueWatchingItem
import com.brutal.vlc.core.model.FolderGroup
import com.brutal.vlc.core.model.FormatUtils
import com.brutal.vlc.core.model.LibrarySortMode
import com.brutal.vlc.core.model.PlaylistGroup
import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
import com.brutal.vlc.core.playback.VideoThumbnailLoader
import com.brutal.vlc.ui.theme.neoBrutalBox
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
    onPlayMedia: (uri: Uri, title: String?, folderPath: String?, resumeMs: Long, audioOnly: Boolean, openSheet: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDeleteVideo by remember { mutableStateOf<VideoItem?>(null) }
    var pendingDeleteBatch by remember { mutableStateOf<List<VideoItem>>(emptyList()) }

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
            onPlayMedia(uri, uri.lastPathSegment, null, 0L, false, null)
        }
    }

    val deleteIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val target = pendingDeleteVideo
        pendingDeleteVideo = null
        if (result.resultCode == Activity.RESULT_OK && target != null) {
            viewModel.onVideoDeletedFromDevice(target)
        }
    }

    val batchDeleteIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val targets = pendingDeleteBatch
        pendingDeleteBatch = emptyList()
        if (result.resultCode == Activity.RESULT_OK && targets.isNotEmpty()) {
            viewModel.onVideosDeletedFromDevice(targets)
        }
    }

    fun launchVideo(
        video: VideoItem,
        contextList: List<VideoItem>,
        contextTitle: String?,
        isSeries: Boolean,
        fromStart: Boolean = false,
        audioOnly: Boolean = false,
        openSheet: String? = null,
    ) {
        viewModel.prepareQueueForPlay(
            video = video,
            contextList = contextList,
            contextTitle = contextTitle,
            isSeries = isSeries,
            audioOnly = audioOnly,
        )
        onPlayMedia(
            Uri.parse(video.uri),
            video.title,
            video.folderPath,
            if (fromStart) 0L else video.resumePositionMs,
            audioOnly || video.isAudioOnly,
            openSheet,
        )
    }

    fun shareVideo(video: VideoItem) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = video.mimeType.ifBlank { "video/*" }
            putExtra(Intent.EXTRA_STREAM, Uri.parse(video.uri))
            putExtra(Intent.EXTRA_SUBJECT, video.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share ${video.title}"))
        }.onFailure {
            viewModel.showBanner("UNABLE TO SHARE FILE")
        }
    }

    fun createShortcutForVideo(video: VideoItem) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            viewModel.showBanner("LAUNCHER DOES NOT SUPPORT SHORTCUTS")
            return
        }
        val launchIntent = com.brutal.vlc.feature.player.PlayerActivity.createLaunchIntent(
            context = context,
            uri = Uri.parse(video.uri),
            title = video.title,
            folderPath = video.folderPath,
            startPositionMs = 0L,
            audioOnly = video.isAudioOnly,
        )
        val cachedBmp = viewModel.thumbnailLoader.getCached(video.uri)
        val iconRes = com.brutal.vlc.core.ui.AppIconManager.currentVariant(context).mipmapRes
        val shortcut = ShortcutInfoCompat.Builder(context, "kone_vid_${video.id}")
            .setShortLabel(video.title.take(24).ifBlank { "Kone Video" })
            .setLongLabel(video.title.ifBlank { video.fileName })
            .setIcon(IconCompat.createWithResource(context, iconRes))
            .setIntent(launchIntent)
            .build()
        val ok = runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
        if (ok) {
            viewModel.showBanner("SHORTCUT SENT TO LAUNCHER")
        } else {
            viewModel.showBanner("COULD NOT PIN SHORTCUT")
        }
    }

    fun shareVideos(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        if (videos.size == 1) {
            shareVideo(videos.first())
            return
        }
        val uris = ArrayList(videos.map { Uri.parse(it.uri) })
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "video/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share ${videos.size} videos"))
        }.onFailure {
            viewModel.showBanner("UNABLE TO SHARE FILES")
        }
    }

    fun executeBatchDelete(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        val uris = videos.map { Uri.parse(it.uri) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pending = MediaStore.createDeleteRequest(context.contentResolver, uris)
                pendingDeleteBatch = videos
                batchDeleteIntentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            }.onFailure {
                pendingDeleteBatch = emptyList()
                viewModel.dismissBatchDeleteConfirm()
                viewModel.showBanner("DELETE FAILED: ${it.message ?: "Denied"}")
            }
        } else {
            val deleted = videos.filter { vid ->
                runCatching { context.contentResolver.delete(Uri.parse(vid.uri), null, null) }.getOrDefault(0) > 0
            }
            if (deleted.isNotEmpty()) {
                viewModel.onVideosDeletedFromDevice(deleted)
            } else {
                viewModel.dismissBatchDeleteConfirm()
                viewModel.showBanner("COULD NOT DELETE FILES")
            }
        }
    }

    fun executeDeleteVideo(video: VideoItem) {
        val parsedUri = Uri.parse(video.uri)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val pending = MediaStore.createDeleteRequest(context.contentResolver, listOf(parsedUri))
                pendingDeleteVideo = video
                deleteIntentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            }.onFailure {
                pendingDeleteVideo = null
                viewModel.dismissDeleteConfirm()
                viewModel.showBanner("DELETE FAILED: ${it.message ?: "Denied"}")
            }
        } else {
            val rows = runCatching { context.contentResolver.delete(parsedUri, null, null) }.getOrDefault(0)
            if (rows > 0) {
                viewModel.onVideoDeletedFromDevice(video)
            } else {
                viewModel.dismissDeleteConfirm()
                viewModel.showBanner("COULD NOT DELETE FILE")
            }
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
                    // Throttled resume refresh (skips full MediaStore scan if scanned < 30s ago)
                    viewModel.refreshLibrary(force = false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(
        enabled = state.isSelectionMode ||
            state.selectedPlaylist != null ||
            state.selectedSeries != null ||
            state.selectedFolder != null,
    ) {
        when {
            state.isSelectionMode -> viewModel.clearSelection()
            state.selectedPlaylist != null -> viewModel.closePlaylist()
            state.selectedSeries != null -> viewModel.closeSeries()
            else -> viewModel.closeFolder()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LibraryTopBar(
                state = state,
                onBackFolder = { viewModel.closeFolder() },
                onBackSeries = { viewModel.closeSeries() },
                onBackPlaylist = { viewModel.closePlaylist() },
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

            if (state.selectedSeries == null && state.selectedFolder == null && state.selectedPlaylist == null) {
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
                        text = "MOVIES (${state.movies.size + state.movieCollections.size})",
                        selected = state.viewMode == LibraryViewMode.MOVIES,
                        selectedColor = BrutalColors.BoostOrange,
                        onClick = { viewModel.setViewMode(LibraryViewMode.MOVIES) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                    NeoChip(
                        text = "ALL VIDEOS (${state.totalVideoCount})",
                        selected = state.viewMode == LibraryViewMode.VIDEOS,
                        selectedColor = BrutalTheme.colors.accentPink,
                        onClick = { viewModel.setViewMode(LibraryViewMode.VIDEOS) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    )
                    NeoChip(
                        text = "PLAYLISTS (${state.playlists.size})",
                        selected = state.viewMode == LibraryViewMode.PLAYLISTS,
                        selectedColor = BrutalTheme.colors.accentCyan,
                        onClick = { viewModel.setViewMode(LibraryViewMode.PLAYLISTS) },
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
                val selectedPlaylist = state.selectedPlaylist

                when {
                    selectedPlaylist != null -> {
                        item(key = "playlist_actions") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selectedPlaylist.items.isNotEmpty()) {
                                    NeoButton(
                                        text = "PLAY ALL (${selectedPlaylist.items.size})",
                                        leadingIcon = Icons.Default.PlayArrow,
                                        containerColor = BrutalTheme.colors.accentYellow,
                                        onClick = {
                                            launchVideo(
                                                video = selectedPlaylist.items.first(),
                                                contextList = selectedPlaylist.items,
                                                contextTitle = selectedPlaylist.name,
                                                isSeries = false,
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                NeoButton(
                                    text = "DELETE PLAYLIST",
                                    leadingIcon = Icons.Default.Delete,
                                    containerColor = BrutalTheme.colors.accentPink,
                                    onClick = { viewModel.deletePlaylist(selectedPlaylist.id) },
                                )
                            }
                        }
                        if (selectedPlaylist.items.isEmpty()) {
                            item(key = "empty_pl") {
                                NeoCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "This playlist is empty. Tap the 3-dot menu on any video to add items here.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrutalTheme.colors.inkMuted,
                                    )
                                }
                            }
                        } else {
                            items(
                                items = selectedPlaylist.items,
                                key = { "pl_item:${it.uri}" },
                            ) { video ->
                                VideoRowCard(
                                    video = video,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = {
                                        launchVideo(
                                            video = video,
                                            contextList = selectedPlaylist.items,
                                            contextTitle = selectedPlaylist.name,
                                            isSeries = false,
                                        )
                                    },
                                    onMoreClick = {
                                        viewModel.openVideoMenu(
                                            video = video,
                                            contextList = selectedPlaylist.items,
                                            contextTitle = selectedPlaylist.name,
                                            isSeries = false,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    selectedSeries != null -> {
                        val epList = state.filteredVideosInSelectedSeries
                        item(key = "series_stats") {
                            val watchedCount = selectedSeries.items.count { it.isWatched }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NeoChip(
                                    text = "${selectedSeries.items.size} EPISODES",
                                    selected = true,
                                    selectedColor = BrutalTheme.colors.accentMint,
                                )
                                NeoChip(
                                    text = "$watchedCount/${selectedSeries.items.size} SEEN",
                                    selected = watchedCount > 0,
                                    selectedColor = BrutalTheme.colors.accentYellow,
                                )
                                NeoChip(
                                    text = "${selectedSeries.seasonCount} SEASON${if (selectedSeries.seasonCount == 1) "" else "S"}",
                                    selected = false,
                                )
                                NeoChip(
                                    text = FormatUtils.formatFileSize(selectedSeries.totalSizeBytes),
                                    selected = false,
                                )
                            }
                        }

                        selectedSeries.resumeItem?.let { resumeEp ->
                            val epIdx = selectedSeries.items.indexOfFirst { it.uri == resumeEp.uri }.coerceAtLeast(0)
                            item(key = "series_play_next") {
                                NeoButton(
                                    text = when {
                                        resumeEp.resumePositionMs > 0L -> "RESUME EP ${epIdx + 1}: ${resumeEp.title}"
                                        epIdx > 0 -> "PLAY NEXT: EP ${epIdx + 1}"
                                        else -> "PLAY EPISODE 1"
                                    },
                                    leadingIcon = Icons.Default.PlayArrow,
                                    containerColor = BrutalTheme.colors.accentYellow,
                                    onClick = {
                                        launchVideo(
                                            video = resumeEp,
                                            contextList = selectedSeries.items,
                                            contextTitle = selectedSeries.seriesName,
                                            isSeries = true,
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        items(
                            items = epList,
                            key = { "series_ep:${it.uri}" },
                        ) { ep ->
                            val isSelected = ep.uri in state.selectedVideoUris
                            VideoRowCard(
                                video = ep,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                isSelected = isSelected,
                                onClick = {
                                    if (state.isVideoSelectionMode) {
                                        viewModel.toggleVideoSelection(ep.uri)
                                    } else {
                                        launchVideo(
                                            video = ep,
                                            contextList = selectedSeries.items,
                                            contextTitle = selectedSeries.seriesName,
                                            isSeries = !selectedSeries.isMovieCollection,
                                        )
                                    }
                                },
                                onLongClick = { viewModel.toggleVideoSelection(ep.uri) },
                                onMoreClick = {
                                    viewModel.openVideoMenu(
                                        video = ep,
                                        contextList = selectedSeries.items,
                                        contextTitle = selectedSeries.seriesName,
                                        isSeries = !selectedSeries.isMovieCollection,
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
                            val isSelected = video.uri in state.selectedVideoUris
                            VideoRowCard(
                                video = video,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                isSelected = isSelected,
                                onClick = {
                                    if (state.isVideoSelectionMode) {
                                        viewModel.toggleVideoSelection(video.uri)
                                    } else {
                                        launchVideo(
                                            video = video,
                                            contextList = state.selectedFolderLooseVideos,
                                            contextTitle = selectedFolder.folderName,
                                            isSeries = false,
                                        )
                                    }
                                },
                                onLongClick = { viewModel.toggleVideoSelection(video.uri) },
                                onMoreClick = {
                                    viewModel.openVideoMenu(
                                        video = video,
                                        contextList = state.selectedFolderLooseVideos,
                                        contextTitle = selectedFolder.folderName,
                                        isSeries = false,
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

                    state.viewMode == LibraryViewMode.MOVIES -> {
                        if (state.movieCollections.isNotEmpty()) {
                            item(key = "movie_collections_header") {
                                SectionHeader(
                                    title = "MOVIE COLLECTIONS",
                                    badge = "${state.movieCollections.size}",
                                    badgeColor = BrutalColors.BoostOrange,
                                )
                            }
                            items(
                                items = state.movieCollections,
                                key = { "movie_col:${it.seriesKey}" },
                            ) { col ->
                                SeriesRowCard(
                                    series = col,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = { viewModel.openSeries(col.seriesKey) },
                                )
                            }
                        }
                        item(key = "movies_header") {
                            SectionHeader(
                                title = "MOVIES",
                                badge = "${state.movies.size} FILMS",
                                badgeColor = BrutalTheme.colors.accentYellow,
                            )
                        }
                        if (state.movies.isEmpty() && state.movieCollections.isEmpty() && state.hasMediaPermission && !state.isScanning) {
                            item(key = "empty_movies") {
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
                                items = state.movies,
                                key = { "movie:${it.uri}" },
                            ) { movie ->
                                val isSelected = movie.uri in state.selectedVideoUris
                                VideoRowCard(
                                    video = movie,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (state.isVideoSelectionMode) {
                                            viewModel.toggleVideoSelection(movie.uri)
                                        } else {
                                            launchVideo(
                                                video = movie,
                                                contextList = state.movies,
                                                contextTitle = "Movies",
                                                isSeries = false,
                                            )
                                        }
                                    },
                                    onLongClick = { viewModel.toggleVideoSelection(movie.uri) },
                                    onMoreClick = {
                                        viewModel.openVideoMenu(
                                            video = movie,
                                            contextList = state.movies,
                                            contextTitle = "Movies",
                                            isSeries = false,
                                        )
                                    },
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
                            val isSelected = video.uri in state.selectedVideoUris
                            VideoRowCard(
                                video = video,
                                thumbnailLoader = viewModel.thumbnailLoader,
                                isSelected = isSelected,
                                onClick = {
                                    if (state.isVideoSelectionMode) {
                                        viewModel.toggleVideoSelection(video.uri)
                                    } else {
                                        launchVideo(
                                            video = video,
                                            contextList = state.allVideos,
                                            contextTitle = "All Videos",
                                            isSeries = false,
                                        )
                                    }
                                },
                                onLongClick = { viewModel.toggleVideoSelection(video.uri) },
                                onMoreClick = {
                                    viewModel.openVideoMenu(
                                        video = video,
                                        contextList = state.allVideos,
                                        contextTitle = "All Videos",
                                        isSeries = false,
                                    )
                                },
                            )
                        }
                    }

                    state.viewMode == LibraryViewMode.PLAYLISTS -> {
                        item(key = "create_playlist_bar") {
                            var newPlName by rememberSaveable { mutableStateOf("") }
                            NeoCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    NeoTextField(
                                        value = newPlName,
                                        onValueChange = { newPlName = it },
                                        placeholder = "New playlist name...",
                                        modifier = Modifier.weight(1f),
                                    )
                                    NeoButton(
                                        text = "NEW",
                                        leadingIcon = Icons.Default.Add,
                                        containerColor = BrutalTheme.colors.accentYellow,
                                        enabled = newPlName.isNotBlank(),
                                        onClick = {
                                            viewModel.createEmptyPlaylist(newPlName)
                                            newPlName = ""
                                        },
                                    )
                                }
                            }
                        }

                        if (state.favoriteVideos.isNotEmpty()) {
                            item(key = "fav_header") {
                                SectionHeader(
                                    title = "FAVOURITES",
                                    badge = "${state.favoriteVideos.size}",
                                    badgeColor = BrutalTheme.colors.accentPink,
                                )
                            }
                            items(
                                items = state.favoriteVideos,
                                key = { "fav:${it.uri}" },
                            ) { video ->
                                VideoRowCard(
                                    video = video,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    onClick = {
                                        launchVideo(
                                            video = video,
                                            contextList = state.favoriteVideos,
                                            contextTitle = "Favourites",
                                            isSeries = false,
                                        )
                                    },
                                    onMoreClick = {
                                        viewModel.openVideoMenu(
                                            video = video,
                                            contextList = state.favoriteVideos,
                                            contextTitle = "Favourites",
                                            isSeries = false,
                                        )
                                    },
                                )
                            }
                        }

                        item(key = "playlists_header") {
                            SectionHeader(
                                title = "CUSTOM PLAYLISTS",
                                badge = "${state.playlists.size}",
                                badgeColor = BrutalTheme.colors.accentCyan,
                            )
                        }

                        if (state.playlists.isEmpty()) {
                            item(key = "no_playlists") {
                                NeoCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "No playlists yet. Create one above or tap 3-dots on any video -> Add to playlist.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = BrutalTheme.colors.inkMuted,
                                    )
                                }
                            }
                        } else {
                            items(
                                items = state.playlists,
                                key = { "pl:${it.id}" },
                            ) { pl ->
                                PlaylistRowCard(
                                    playlist = pl,
                                    onClick = { viewModel.openPlaylist(pl.id) },
                                )
                            }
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
                                                val matchVid = state.series
                                                    .flatMap { it.items }
                                                    .firstOrNull { it.uri == cw.uri }
                                                if (matchVid != null) {
                                                    launchVideo(
                                                        video = matchVid.copy(resumePositionMs = cw.positionMs),
                                                        contextList = emptyList(),
                                                        contextTitle = null,
                                                        isSeries = false,
                                                    )
                                                } else {
                                                    onPlayMedia(
                                                        Uri.parse(cw.uri),
                                                        cw.title,
                                                        cw.folderPath,
                                                        cw.positionMs,
                                                        false,
                                                        null,
                                                    )
                                                }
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
                                val isSel = folder.folderPath in state.selectedFolderPaths
                                FolderRowCard(
                                    folder = folder,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    isSelected = isSel,
                                    onClick = {
                                        if (state.isFolderSelectionMode) {
                                            viewModel.toggleFolderSelection(folder.folderPath)
                                        } else {
                                            viewModel.openFolder(folder.folderPath)
                                        }
                                    },
                                    onLongClick = { viewModel.toggleFolderSelection(folder.folderPath) },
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
                                val isSelected = video.uri in state.selectedVideoUris
                                VideoRowCard(
                                    video = video,
                                    thumbnailLoader = viewModel.thumbnailLoader,
                                    isSelected = isSelected,
                                    onClick = {
                                        if (state.isVideoSelectionMode) {
                                            viewModel.toggleVideoSelection(video.uri)
                                        } else {
                                            launchVideo(
                                                video = video,
                                                contextList = state.searchMatchedVideos,
                                                contextTitle = "Search Results",
                                                isSeries = false,
                                            )
                                        }
                                    },
                                    onLongClick = { viewModel.toggleVideoSelection(video.uri) },
                                    onMoreClick = {
                                        viewModel.openVideoMenu(
                                            video = video,
                                            contextList = state.searchMatchedVideos,
                                            contextTitle = "Search Results",
                                            isSeries = false,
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
                                onPlayMedia(Uri.parse(trimmed), trimmed, trimmed, 0L, false, null)
                            },
                        )
                    }
                }
            }
        }

        state.activeMenuVideo?.let { menuVideo ->
            VideoOptionsSheet(
                video = menuVideo,
                playlistCountLabel = state.activeMenuList.size,
                canBrowseParent = state.selectedFolder == null,
                thumbnailLoader = viewModel.thumbnailLoader,
                onPlay = {
                    viewModel.closeVideoMenu()
                    launchVideo(
                        video = menuVideo,
                        contextList = state.activeMenuList,
                        contextTitle = state.activeMenuTitle,
                        isSeries = state.activeMenuIsSeries,
                    )
                },
                onPlayFromStart = {
                    viewModel.closeVideoMenu()
                    launchVideo(
                        video = menuVideo,
                        contextList = state.activeMenuList,
                        contextTitle = state.activeMenuTitle,
                        isSeries = state.activeMenuIsSeries,
                        fromStart = true,
                    )
                },
                onPlayAll = {
                    viewModel.closeVideoMenu()
                    launchVideo(
                        video = menuVideo,
                        contextList = state.activeMenuList,
                        contextTitle = state.activeMenuTitle,
                        isSeries = state.activeMenuIsSeries,
                    )
                },
                onPlayAsAudio = {
                    viewModel.closeVideoMenu()
                    launchVideo(
                        video = menuVideo,
                        contextList = state.activeMenuList,
                        contextTitle = state.activeMenuTitle,
                        isSeries = state.activeMenuIsSeries,
                        audioOnly = true,
                    )
                },
                onAddToQueue = { viewModel.enqueueVideoLast(menuVideo) },
                onInsertNext = { viewModel.insertVideoNext(menuVideo) },
                onDownloadSubtitles = {
                    viewModel.closeVideoMenu()
                    launchVideo(
                        video = menuVideo,
                        contextList = state.activeMenuList,
                        contextTitle = state.activeMenuTitle,
                        isSeries = state.activeMenuIsSeries,
                        openSheet = "SUBTITLES",
                    )
                },
                onInformation = { viewModel.openInfoDialog(menuVideo) },
                onAddToPlaylist = { viewModel.openPlaylistPicker(menuVideo) },
                onToggleFavorite = { viewModel.toggleVideoFavorite(menuVideo) },
                onToggleSeen = { viewModel.toggleVideoSeen(menuVideo) },
                onBrowseParent = { viewModel.browseParentFolder(menuVideo) },
                onCreateShortcut = {
                    viewModel.closeVideoMenu()
                    createShortcutForVideo(menuVideo)
                },
                onShare = {
                    viewModel.closeVideoMenu()
                    shareVideo(menuVideo)
                },
                onDelete = { viewModel.requestDeleteConfirm(menuVideo) },
                onDismiss = { viewModel.closeVideoMenu() },
            )
        }

        state.infoDialogVideo?.let { infoVid ->
            MediaInfoDialog(
                video = infoVid,
                onDismiss = { viewModel.closeInfoDialog() },
            )
        }

        state.playlistPickerVideo?.let { targetVid ->
            PlaylistPickerSheet(
                video = targetVid,
                playlists = state.playlists,
                onSelectPlaylist = { pl -> viewModel.addVideoToPlaylist(pl.id, pl.name, targetVid) },
                onCreatePlaylist = { name -> viewModel.createPlaylistAndAddVideo(name, targetVid) },
                onDismiss = { viewModel.closePlaylistPicker() },
            )
        }

        state.confirmDeleteVideo?.let { delVid ->
            DeleteConfirmDialog(
                video = delVid,
                onConfirm = { executeDeleteVideo(delVid) },
                onDismiss = { viewModel.dismissDeleteConfirm() },
            )
        }

        if (state.confirmDeleteBatchVideos.isNotEmpty()) {
            val batch = state.confirmDeleteBatchVideos
            DeleteConfirmDialog(
                video = batch.first().copy(
                    title = "${batch.size} selected videos",
                    fileName = "${batch.size} files (${FormatUtils.formatFileSize(batch.sumOf { it.sizeBytes })})",
                ),
                onConfirm = { executeBatchDelete(batch) },
                onDismiss = { viewModel.dismissBatchDeleteConfirm() },
            )
        }

        if (state.batchPlaylistPickerVisible) {
            val selectedVideos = viewModel.getSelectedVideos()
            if (selectedVideos.isNotEmpty()) {
                PlaylistPickerSheet(
                    video = selectedVideos.first().copy(title = "${selectedVideos.size} selected videos"),
                    playlists = state.playlists,
                    onSelectPlaylist = { pl -> viewModel.addSelectedToPlaylist(pl.id, pl.name) },
                    onCreatePlaylist = { name -> viewModel.createPlaylistAndAddSelected(name) },
                    onDismiss = { viewModel.closeBatchPlaylistPicker() },
                )
            }
        }

        // VLC-Style Animated Multi-Select Action Bar
        AnimatedVisibility(
            visible = state.isSelectionMode,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .neoBrutalBox(
                        backgroundColor = BrutalColors.PureBlack,
                        borderColor = BrutalColors.AcidYellow,
                        shadowColor = BrutalColors.PureBlack,
                        borderWidth = 2.5.dp,
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (state.isFolderSelectionMode) {
                            "${state.selectedFolderPaths.size} FOLDERS SELECTED"
                        } else {
                            "${state.selectedVideoUris.size} VIDEOS SELECTED"
                        },
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.AcidYellow,
                    )
                    NeoIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Clear selection",
                        onClick = { viewModel.clearSelection() },
                        size = 26.dp,
                        iconSize = 14.dp,
                        containerColor = BrutalColors.WarmOffWhite,
                        contentColor = BrutalColors.PureBlack,
                        shadowOffset = 2.dp,
                    )
                }

                if (state.isFolderSelectionMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NeoChip(
                            text = "HIDE",
                            selected = true,
                            selectedColor = BrutalColors.PunchPink,
                            leadingIcon = Icons.Default.VisibilityOff,
                            onClick = { viewModel.hideSelectedFolders() },
                        )
                    }
                } else {
                    val activeVisibleVideos = when {
                        state.selectedSeries != null -> state.filteredVideosInSelectedSeries
                        state.selectedFolder != null -> state.selectedFolderLooseVideos
                        state.selectedPlaylist != null -> state.selectedPlaylist?.items ?: emptyList()
                        state.viewMode == LibraryViewMode.MOVIES -> state.movies
                        state.viewMode == LibraryViewMode.VIDEOS -> state.allVideos
                        state.searchMatchedVideos.isNotEmpty() -> state.searchMatchedVideos
                        else -> state.allVideos
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NeoChip(
                            text = "ALL",
                            selected = true,
                            selectedColor = BrutalColors.WarmOffWhite,
                            leadingIcon = Icons.Default.SelectAll,
                            onClick = { viewModel.selectAllVideos(activeVisibleVideos) },
                        )
                        NeoChip(
                            text = "PLAY",
                            selected = true,
                            selectedColor = BrutalColors.AcidYellow,
                            leadingIcon = Icons.Default.PlayArrow,
                            onClick = {
                                val first = viewModel.prepareSelectedQueue() ?: return@NeoChip
                                onPlayMedia(
                                    Uri.parse(first.uri),
                                    first.title,
                                    first.folderPath,
                                    first.resumePositionMs,
                                    first.isAudioOnly,
                                    null,
                                )
                            },
                        )
                        NeoChip(
                            text = "QUEUE",
                            selected = true,
                            selectedColor = BrutalColors.ElectricMint,
                            leadingIcon = Icons.Default.QueueMusic,
                            onClick = { viewModel.enqueueSelectedVideos() },
                        )
                        NeoChip(
                            text = "SEEN",
                            selected = true,
                            selectedColor = BrutalColors.ElectricMint,
                            leadingIcon = Icons.Default.DoneAll,
                            onClick = { viewModel.markSelectedSeen(true) },
                        )
                        NeoChip(
                            text = "UNSEEN",
                            selected = false,
                            onClick = { viewModel.markSelectedSeen(false) },
                        )
                        NeoChip(
                            text = "PLAYLIST",
                            selected = true,
                            selectedColor = BrutalColors.AcidYellow,
                            leadingIcon = Icons.Default.PlaylistAdd,
                            onClick = { viewModel.openBatchPlaylistPicker() },
                        )
                        NeoChip(
                            text = "SHARE",
                            selected = true,
                            selectedColor = BrutalColors.WarmOffWhite,
                            leadingIcon = Icons.Default.Share,
                            onClick = {
                                val list = viewModel.getSelectedVideos()
                                viewModel.clearSelection()
                                shareVideos(list)
                            },
                        )
                        NeoChip(
                            text = "DELETE",
                            selected = true,
                            selectedColor = BrutalColors.PunchPink,
                            leadingIcon = Icons.Default.Delete,
                            onClick = { viewModel.requestBatchDeleteConfirm() },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            state.statusBanner?.let { msg ->
                Box(
                    modifier = Modifier
                        .neoBrutalBox(
                            backgroundColor = BrutalTheme.colors.accentYellow,
                            borderColor = BrutalColors.PureBlack,
                            shadowColor = BrutalColors.PureBlack,
                            borderWidth = 2.dp,
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = msg,
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalColors.PureBlack,
                    )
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
    onBackPlaylist: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenUrl: () -> Unit,
    onOpenHidden: () -> Unit,
    onOpenSort: () -> Unit,
    onRefresh: () -> Unit,
    onHideSelectedFolder: (String) -> Unit,
) {
    val selectedSeries = state.selectedSeries
    val selectedFolder = state.selectedFolder
    val selectedPlaylist = state.selectedPlaylist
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
            if (selectedPlaylist != null) {
                NeoIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to playlists",
                    onClick = onBackPlaylist,
                    containerColor = BrutalTheme.colors.accentCyan,
                    contentColor = BrutalColors.PureBlack,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = selectedPlaylist.name.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BrutalTheme.colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${selectedPlaylist.items.size} VIDEOS • ${FormatUtils.formatDuration(selectedPlaylist.totalDurationMs)}",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (selectedSeries != null) {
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
            if (selectedPlaylist != null) {
                NeoIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to playlists",
                    onClick = onBackPlaylist,
                    containerColor = BrutalTheme.colors.accentCyan,
                    contentColor = BrutalColors.PureBlack,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = selectedPlaylist.name.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BrutalTheme.colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${selectedPlaylist.items.size} VIDEOS • ${FormatUtils.formatDuration(selectedPlaylist.totalDurationMs)}",
                        style = BrutalMonoStyles.CodecTag,
                        color = BrutalTheme.colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (selectedSeries != null) {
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
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        onLongClick = onLongClick,
        backgroundColor = if (isSelected) BrutalTheme.colors.accentYellow.copy(alpha = 0.25f) else BrutalTheme.colors.surface,
        borderColor = if (isSelected) BrutalTheme.colors.accentYellow else BrutalTheme.colors.border,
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
    onMoreClick: () -> Unit,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        onLongClick = onLongClick,
        backgroundColor = if (isSelected) BrutalTheme.colors.accentYellow.copy(alpha = 0.25f) else BrutalTheme.colors.surface,
        borderColor = if (isSelected) BrutalTheme.colors.accentYellow else BrutalTheme.colors.border,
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
                    if (video.isWatched) {
                        OverlayTag(
                            text = "SEEN ✓",
                            bg = BrutalTheme.colors.accentMint,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(4.dp),
                        )
                    }
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(22.dp)
                                .background(BrutalColors.AcidYellow)
                                .border(2.dp, BrutalColors.PureBlack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = BrutalColors.PureBlack,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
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

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                        if (video.isFavorite) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Favourite",
                                tint = BrutalTheme.colors.accentPink,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    if (video.isWatched) {
                        Text(
                            text = "SEEN",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.accentMint,
                        )
                    } else if (video.resumePositionMs > 0L) {
                        Text(
                            text = "RESUME @ ${FormatUtils.formatDuration(video.resumePositionMs)}",
                            style = BrutalMonoStyles.CodecTag,
                            color = BrutalTheme.colors.accentPink,
                        )
                    }
                }

                Spacer(Modifier.width(4.dp))

                NeoIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = "More options for ${video.title}",
                    onClick = onMoreClick,
                    size = 34.dp,
                    iconSize = 18.dp,
                    shadowOffset = 2.dp,
                )
            }

            if (!video.isWatched && video.resumePositionMs > 0L && video.durationMs > 0L) {
                BrutalProgressBar(
                    fraction = (video.resumePositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f),
                    fillColor = BrutalTheme.colors.accentPink,
                )
            }
        }
    }
}

@Composable
private fun PlaylistRowCard(
    playlist: PlaylistGroup,
    onClick: () -> Unit,
) {
    NeoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(BrutalTheme.colors.accentCyan)
                    .border(2.dp, BrutalTheme.colors.border),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.QueueMusic,
                    contentDescription = null,
                    tint = BrutalColors.PureBlack,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = BrutalTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${playlist.items.size} ITEMS • ${FormatUtils.formatDuration(playlist.totalDurationMs)}",
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalTheme.colors.inkMuted,
                )
            }
        }
    }
}

@Composable
internal fun AsyncVideoThumbnail(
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
            BrutalProgressBar(
                fraction = series.progressFraction,
                fillColor = if (series.watchedCount >= series.items.size && series.items.isNotEmpty()) {
                    BrutalTheme.colors.accentMint
                } else {
                    BrutalTheme.colors.accentYellow
                },
            )
            Text(
                text = series.seriesName,
                style = MaterialTheme.typography.titleSmall,
                color = BrutalTheme.colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${series.watchedCount}/${series.items.size} SEEN • ${(series.progressFraction * 100f).roundToInt()}%",
                style = BrutalMonoStyles.CodecTag,
                color = BrutalTheme.colors.inkMuted,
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
                    text = if (series.isMovieCollection) "MOVIES" else "SERIES",
                    bg = if (series.isMovieCollection) BrutalColors.BoostOrange else BrutalTheme.colors.accentMint,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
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
                        text = if (series.isMovieCollection) "${series.items.size} FILMS" else "${series.items.size} EPISODES",
                        selected = true,
                        selectedColor = if (series.isMovieCollection) BrutalColors.BoostOrange else BrutalTheme.colors.accentMint,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    NeoChip(
                        text = "${series.watchedCount}/${series.items.size} SEEN • ${(series.progressFraction * 100f).roundToInt()}%",
                        selected = series.watchedCount > 0 || series.progressFraction > 0f,
                        selectedColor = BrutalTheme.colors.accentYellow,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    )
                    if (!series.isMovieCollection && series.seasonCount > 1) {
                        NeoChip(
                            text = "${series.seasonCount}S",
                            selected = false,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                BrutalProgressBar(
                    fraction = series.progressFraction,
                    fillColor = if (series.watchedCount >= series.items.size && series.items.isNotEmpty()) {
                        BrutalTheme.colors.accentMint
                    } else {
                        BrutalTheme.colors.accentYellow
                    },
                )
                val statusLabel = when {
                    series.watchedCount >= series.items.size && series.items.isNotEmpty() -> "COMPLETED"
                    series.remainingDurationMs > 0L -> "${FormatUtils.formatDuration(series.remainingDurationMs)} LEFT • ${FormatUtils.formatFileSize(series.totalSizeBytes)}"
                    else -> FormatUtils.formatFileSize(series.totalSizeBytes)
                }
                Text(
                    text = statusLabel,
                    style = BrutalMonoStyles.CodecTag,
                    color = BrutalTheme.colors.inkMuted,
                    maxLines = 1,
                )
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
