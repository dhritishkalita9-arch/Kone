package com.brutal.vlc.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.brutal.vlc.core.data.LibrarySnapshot
import com.brutal.vlc.core.data.LocalMediaRepository
import com.brutal.vlc.core.datastore.AppSettings
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.ContinueWatchingItem
import com.brutal.vlc.core.model.FolderGroup
import com.brutal.vlc.core.model.LibrarySortMode
import com.brutal.vlc.core.model.PlaylistGroup
import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
import com.brutal.vlc.core.playback.PlaybackQueueManager
import com.brutal.vlc.core.playback.PlaybackQueueManager.Companion.toQueueItem
import com.brutal.vlc.core.playback.VideoThumbnailLoader
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

enum class LibraryViewMode(val label: String) {
    FOLDERS("FOLDERS"),
    SERIES("SERIES"),
    MOVIES("MOVIES"),
    VIDEOS("ALL VIDEOS"),
    PLAYLISTS("PLAYLISTS"),
}

data class VideoMenuContext(
    val videoUri: String,
    val contextList: List<VideoItem>,
    val contextTitle: String?,
    val isSeries: Boolean,
)

data class LibraryUiState(
    val isScanning: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val viewMode: LibraryViewMode = LibraryViewMode.FOLDERS,
    val searchQuery: String = "",
    val selectedFolderPath: String? = null,
    val selectedSeriesKey: String? = null,
    val selectedPlaylistId: Long? = null,
    val folders: List<FolderGroup> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val movieCollections: List<SeriesGroup> = emptyList(),
    val movies: List<VideoItem> = emptyList(),
    val playlists: List<PlaylistGroup> = emptyList(),
    val favoriteVideos: List<VideoItem> = emptyList(),
    val recentSeriesStrip: List<SeriesGroup> = emptyList(),
    val selectedFolder: FolderGroup? = null,
    val selectedFolderSubSeries: List<SeriesGroup> = emptyList(),
    val selectedFolderLooseVideos: List<VideoItem> = emptyList(),
    val selectedSeries: SeriesGroup? = null,
    val selectedPlaylist: PlaylistGroup? = null,
    val filteredVideosInSelectedSeries: List<VideoItem> = emptyList(),
    val searchMatchedVideos: List<VideoItem> = emptyList(),
    val allVideos: List<VideoItem> = emptyList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
    val sortMode: LibrarySortMode = LibrarySortMode.NAME_ASC,
    val showSortSheet: Boolean = false,
    val showHiddenFoldersSheet: Boolean = false,
    val showStreamUrlDialog: Boolean = false,
    val activeMenuVideo: VideoItem? = null,
    val activeMenuList: List<VideoItem> = emptyList(),
    val activeMenuTitle: String? = null,
    val activeMenuIsSeries: Boolean = false,
    val infoDialogVideo: VideoItem? = null,
    val playlistPickerVideo: VideoItem? = null,
    val confirmDeleteVideo: VideoItem? = null,
    val selectedVideoUris: Set<String> = emptySet(),
    val selectedFolderPaths: Set<String> = emptySet(),
    val confirmDeleteBatchVideos: List<VideoItem> = emptyList(),
    val batchPlaylistPickerVisible: Boolean = false,
    val statusBanner: String? = null,
    val totalVideoCount: Int = 0,
) {
    val isVideoSelectionMode: Boolean get() = selectedVideoUris.isNotEmpty()
    val isFolderSelectionMode: Boolean get() = selectedFolderPaths.isNotEmpty()
    val isSelectionMode: Boolean get() = isVideoSelectionMode || isFolderSelectionMode
}

class LibraryViewModel(
    private val mediaRepository: LocalMediaRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackQueueManager: PlaybackQueueManager,
    val thumbnailLoader: VideoThumbnailLoader,
) : ViewModel() {

    private val isScanning = MutableStateFlow(false)
    private val hasPermission = MutableStateFlow(false)
    private val viewMode = MutableStateFlow(LibraryViewMode.FOLDERS)
    private val searchQuery = MutableStateFlow("")
    private val selectedFolderPath = MutableStateFlow<String?>(null)
    private val selectedSeriesKey = MutableStateFlow<String?>(null)
    private val selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val showSortSheet = MutableStateFlow(false)
    private val showHiddenSheet = MutableStateFlow(false)
    private val showStreamDialog = MutableStateFlow(false)
    private val activeMenuContext = MutableStateFlow<VideoMenuContext?>(null)
    private val infoDialogUri = MutableStateFlow<String?>(null)
    private val playlistPickerUri = MutableStateFlow<String?>(null)
    private val confirmDeleteUri = MutableStateFlow<String?>(null)
    private val selectedVideoUris = MutableStateFlow<Set<String>>(emptySet())
    private val selectedFolderPaths = MutableStateFlow<Set<String>>(emptySet())
    private val confirmDeleteBatchUris = MutableStateFlow<List<String>?>(null)
    private val batchPlaylistPickerVisible = MutableStateFlow(false)
    private val statusBanner = MutableStateFlow<String?>(null)

    private var mediaObserverUnregister: (() -> Unit)? = null
    private var observerDebounceJob: Job? = null
    private var bannerClearJob: Job? = null

    private data class NavFlags(
        val scanning: Boolean,
        val permission: Boolean,
        val mode: LibraryViewMode,
        val query: String,
        val selectedFolder: String?,
        val selectedSeries: String?,
        val selectedPlaylist: Long?,
    )

    private data class OverlayFlags(
        val sortSheet: Boolean,
        val hiddenSheet: Boolean,
        val streamDialog: Boolean,
        val menuContext: VideoMenuContext?,
        val infoUri: String?,
        val playlistPickerUri: String?,
        val deleteUri: String?,
        val banner: String?,
        val selVideos: Set<String>,
        val selFolders: Set<String>,
        val batchDeleteUris: List<String>?,
        val batchPlaylistPicker: Boolean,
    )

    private val navFlagsFlow: kotlinx.coroutines.flow.Flow<NavFlags> = combine(
        combine(isScanning, hasPermission, viewMode, searchQuery) { sc, perm, mode, q ->
            listOf<Any?>(sc, perm, mode, q)
        },
        combine(selectedFolderPath, selectedSeriesKey, selectedPlaylistId) { f, s, p ->
            Triple(f, s, p)
        },
    ) { first, second ->
        NavFlags(
            scanning = first[0] as Boolean,
            permission = first[1] as Boolean,
            mode = first[2] as LibraryViewMode,
            query = first[3] as String,
            selectedFolder = second.first,
            selectedSeries = second.second,
            selectedPlaylist = second.third,
        )
    }

    private val selectionFlagsFlow = combine(
        selectedVideoUris,
        selectedFolderPaths,
        confirmDeleteBatchUris,
        batchPlaylistPickerVisible,
    ) { sv, sf, bd, bp ->
        listOf<Any?>(sv, sf, bd, bp)
    }

    @Suppress("UNCHECKED_CAST")
    private val overlayFlagsFlow: kotlinx.coroutines.flow.Flow<OverlayFlags> = combine(
        combine(showSortSheet, showHiddenSheet, showStreamDialog, activeMenuContext) { s, h, d, m ->
            listOf<Any?>(s, h, d, m)
        },
        combine(infoDialogUri, playlistPickerUri, confirmDeleteUri, statusBanner) { i, p, del, b ->
            listOf<Any?>(i, p, del, b)
        },
        selectionFlagsFlow,
    ) { sheets, dialogs, sel ->
        OverlayFlags(
            sortSheet = sheets[0] as Boolean,
            hiddenSheet = sheets[1] as Boolean,
            streamDialog = sheets[2] as Boolean,
            menuContext = sheets[3] as VideoMenuContext?,
            infoUri = dialogs[0] as String?,
            playlistPickerUri = dialogs[1] as String?,
            deleteUri = dialogs[2] as String?,
            banner = dialogs[3] as String?,
            selVideos = sel[0] as Set<String>,
            selFolders = sel[1] as Set<String>,
            batchDeleteUris = sel[2] as List<String>?,
            batchPlaylistPicker = sel[3] as Boolean,
        )
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        mediaRepository.observeLibrary(),
        navFlagsFlow,
        overlayFlagsFlow,
    ) { snapshot: LibrarySnapshot, flags: NavFlags, overlays: OverlayFlags ->
        val needle = flags.query.trim().lowercase(Locale.US)
        val itemByUri = snapshot.allItems.associateBy { it.uri }

        val selectedGroup = flags.selectedFolder?.let { path ->
            snapshot.folders.firstOrNull { it.folderPath == path }
        }
        val selectedSeriesGroup = flags.selectedSeries?.let { key ->
            snapshot.series.firstOrNull { it.seriesKey == key }
                ?: snapshot.movieCollections.firstOrNull { it.seriesKey == key }
        }
        val selectedPlaylistGroup = flags.selectedPlaylist?.let { id ->
            snapshot.playlists.firstOrNull { it.id == id }
        }

        val visibleFolders = if (needle.isEmpty()) {
            snapshot.folders
        } else {
            snapshot.folders.filter { folder ->
                folder.folderName.lowercase(Locale.US).contains(needle) ||
                    folder.folderPath.lowercase(Locale.US).contains(needle) ||
                    folder.items.any { item ->
                        item.title.lowercase(Locale.US).contains(needle) ||
                            item.fileName.lowercase(Locale.US).contains(needle)
                    }
            }
        }

        val visibleSeries = if (needle.isEmpty()) {
            snapshot.series
        } else {
            snapshot.series.filter { s ->
                s.seriesName.lowercase(Locale.US).contains(needle) ||
                    s.items.any { item ->
                        item.title.lowercase(Locale.US).contains(needle) ||
                            item.fileName.lowercase(Locale.US).contains(needle)
                    }
            }
        }

        val visibleMovieCollections = if (needle.isEmpty()) {
            snapshot.movieCollections
        } else {
            snapshot.movieCollections.filter { col ->
                col.seriesName.lowercase(Locale.US).contains(needle) ||
                    col.items.any { item ->
                        item.title.lowercase(Locale.US).contains(needle) ||
                            item.fileName.lowercase(Locale.US).contains(needle)
                    }
            }
        }
        val visibleMovies = if (needle.isEmpty()) {
            snapshot.movies
        } else {
            snapshot.movies.filter { m ->
                m.title.lowercase(Locale.US).contains(needle) ||
                    m.fileName.lowercase(Locale.US).contains(needle)
            }
        }

        val recentStrip = snapshot.series
            .sortedByDescending { it.latestModifiedSec }
            .take(16)

        val folderBaseVideos = if (selectedGroup == null) {
            emptyList()
        } else if (needle.isEmpty()) {
            selectedGroup.items
        } else {
            selectedGroup.items.filter { item ->
                item.title.lowercase(Locale.US).contains(needle) ||
                    item.fileName.lowercase(Locale.US).contains(needle) ||
                    item.containerBadge.lowercase(Locale.US).contains(needle)
            }
        }

        val (folderSubSeries, folderLooseVideos) = if (selectedGroup != null && needle.isEmpty()) {
            SeriesGrouper.partitionFolderContents(folderBaseVideos, snapshot.sortMode)
        } else {
            emptyList<SeriesGroup>() to folderBaseVideos
        }

        val seriesVideos = if (selectedSeriesGroup == null) {
            emptyList()
        } else if (needle.isEmpty()) {
            selectedSeriesGroup.items
        } else {
            selectedSeriesGroup.items.filter { item ->
                item.title.lowercase(Locale.US).contains(needle) ||
                    item.fileName.lowercase(Locale.US).contains(needle)
            }
        }

        val topLevelMatches = if (selectedGroup == null && selectedSeriesGroup == null && selectedPlaylistGroup == null && needle.isNotEmpty()) {
            snapshot.allItems.filter { item ->
                item.title.lowercase(Locale.US).contains(needle) ||
                    item.fileName.lowercase(Locale.US).contains(needle) ||
                    item.containerBadge.lowercase(Locale.US).contains(needle)
            }.take(60)
        } else {
            emptyList()
        }

        val allSortedVideos = if (flags.mode == LibraryViewMode.VIDEOS) {
            val base = if (needle.isEmpty()) {
                snapshot.allItems
            } else {
                snapshot.allItems.filter { item ->
                    item.title.lowercase(Locale.US).contains(needle) ||
                        item.fileName.lowercase(Locale.US).contains(needle) ||
                        item.folderName.lowercase(Locale.US).contains(needle)
                }
            }
            when (snapshot.sortMode) {
                LibrarySortMode.NAME_ASC -> base.sortedBy { it.title.lowercase(Locale.US) }
                LibrarySortMode.DATE_DESC -> base.sortedByDescending { it.dateModifiedSec }
                LibrarySortMode.DURATION_DESC -> base.sortedByDescending { it.durationMs }
                LibrarySortMode.SIZE_DESC -> base.sortedByDescending { it.sizeBytes }
                LibrarySortMode.COUNT_DESC -> base.sortedBy { it.title.lowercase(Locale.US) }
            }
        } else {
            emptyList()
        }

        LibraryUiState(
            isScanning = flags.scanning,
            hasMediaPermission = flags.permission,
            viewMode = flags.mode,
            searchQuery = flags.query,
            selectedFolderPath = selectedGroup?.folderPath,
            selectedSeriesKey = selectedSeriesGroup?.seriesKey,
            selectedPlaylistId = selectedPlaylistGroup?.id,
            folders = visibleFolders,
            series = visibleSeries,
            movieCollections = visibleMovieCollections,
            movies = visibleMovies,
            playlists = snapshot.playlists,
            favoriteVideos = snapshot.favoriteVideos,
            recentSeriesStrip = recentStrip,
            selectedFolder = selectedGroup,
            selectedFolderSubSeries = folderSubSeries,
            selectedFolderLooseVideos = folderLooseVideos,
            selectedSeries = selectedSeriesGroup,
            selectedPlaylist = selectedPlaylistGroup,
            filteredVideosInSelectedSeries = seriesVideos,
            searchMatchedVideos = topLevelMatches,
            allVideos = allSortedVideos,
            continueWatching = snapshot.continueWatching,
            hiddenFolders = snapshot.hiddenFolders,
            sortMode = snapshot.sortMode,
            showSortSheet = overlays.sortSheet,
            showHiddenFoldersSheet = overlays.hiddenSheet,
            showStreamUrlDialog = overlays.streamDialog,
            activeMenuVideo = overlays.menuContext?.videoUri?.let { itemByUri[it] },
            activeMenuList = overlays.menuContext?.contextList ?: emptyList(),
            activeMenuTitle = overlays.menuContext?.contextTitle,
            activeMenuIsSeries = overlays.menuContext?.isSeries == true,
            infoDialogVideo = overlays.infoUri?.let { itemByUri[it] },
            playlistPickerVideo = overlays.playlistPickerUri?.let { itemByUri[it] },
            confirmDeleteVideo = overlays.deleteUri?.let { itemByUri[it] },
            selectedVideoUris = overlays.selVideos,
            selectedFolderPaths = overlays.selFolders,
            confirmDeleteBatchVideos = overlays.batchDeleteUris?.mapNotNull { itemByUri[it] } ?: emptyList(),
            batchPlaylistPickerVisible = overlays.batchPlaylistPicker,
            statusBanner = overlays.banner,
            totalVideoCount = snapshot.allItems.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    init {
        viewModelScope.launch {
            var previous: Pair<Boolean, Boolean>? = null
            settingsRepository.settings.collect { settings ->
                val signature = settings.respectNoMedia to settings.showAudioFilesInLibrary
                if (hasPermission.value && previous != null && previous != signature) {
                    refreshLibrary(settings)
                }
                previous = signature
            }
        }
        mediaObserverUnregister = mediaRepository.registerMediaObserver {
            observerDebounceJob?.cancel()
            observerDebounceJob = viewModelScope.launch {
                delay(650L)
                if (hasPermission.value) {
                    refreshLibrary()
                }
            }
        }
    }

    override fun onCleared() {
        observerDebounceJob?.cancel()
        bannerClearJob?.cancel()
        mediaObserverUnregister?.invoke()
        mediaObserverUnregister = null
        super.onCleared()
    }

    fun setViewMode(mode: LibraryViewMode) {
        clearSelection()
        viewMode.value = mode
        selectedFolderPath.value = null
        selectedSeriesKey.value = null
        selectedPlaylistId.value = null
    }

    fun openSeries(seriesKey: String) {
        selectedSeriesKey.value = seriesKey
    }

    fun closeSeries() {
        selectedSeriesKey.value = null
    }

    fun openPlaylist(playlistId: Long) {
        selectedPlaylistId.value = playlistId
    }

    fun closePlaylist() {
        selectedPlaylistId.value = null
    }

    fun onPermissionUpdated(granted: Boolean) {
        val wasGranted = hasPermission.value
        hasPermission.value = granted
        if (granted && (!wasGranted || uiState.value.totalVideoCount == 0)) {
            refreshLibrary()
        }
    }

    fun refreshLibrary(overrideSettings: AppSettings? = null, force: Boolean = true) {
        if (!hasPermission.value) return
        viewModelScope.launch {
            if (force) isScanning.value = true
            try {
                val settings = overrideSettings ?: settingsRepository.settings.first()
                mediaRepository.refreshScan(settings, force = force)
            } finally {
                if (force) isScanning.value = false
            }
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun openFolder(folderPath: String) {
        selectedFolderPath.value = folderPath
        selectedSeriesKey.value = null
        selectedPlaylistId.value = null
    }

    fun closeFolder() {
        selectedFolderPath.value = null
        selectedSeriesKey.value = null
    }

    fun hideFolder(folderPath: String) {
        viewModelScope.launch {
            if (selectedFolderPath.value == folderPath) {
                selectedFolderPath.value = null
            }
            mediaRepository.hideFolder(folderPath)
        }
    }

    fun unhideFolder(folderPath: String) {
        viewModelScope.launch {
            mediaRepository.unhideFolder(folderPath)
        }
    }

    fun removeContinueWatching(uri: String) {
        viewModelScope.launch {
            mediaRepository.removeContinueWatching(uri)
        }
    }

    fun setSortMode(mode: LibrarySortMode) {
        viewModelScope.launch {
            mediaRepository.setSortMode(mode)
            showSortSheet.value = false
        }
    }

    fun setSortSheetVisible(visible: Boolean) {
        showSortSheet.value = visible
    }

    fun setHiddenFoldersSheetVisible(visible: Boolean) {
        showHiddenSheet.value = visible
    }

    fun setStreamUrlDialogVisible(visible: Boolean) {
        showStreamDialog.value = visible
    }

    // --- 3-Dot Video Menu & Queue/Playlist/Seen/Favorite Actions ---
    fun openVideoMenu(
        video: VideoItem,
        contextList: List<VideoItem>,
        contextTitle: String?,
        isSeries: Boolean,
    ) {
        activeMenuContext.value = VideoMenuContext(
            videoUri = video.uri,
            contextList = contextList,
            contextTitle = contextTitle,
            isSeries = isSeries,
        )
    }

    fun closeVideoMenu() {
        activeMenuContext.value = null
    }

    fun prepareQueueForPlay(
        video: VideoItem,
        contextList: List<VideoItem>,
        contextTitle: String?,
        isSeries: Boolean,
        audioOnly: Boolean = false,
    ) {
        // Automatically attach matching SeriesGroup if the video belongs to any grouped series
        val matchingSeries = if (isSeries) {
            null
        } else {
            uiState.value.series.firstOrNull { grp -> grp.items.any { it.uri == video.uri } }
        }

        if (matchingSeries != null) {
            val entries = matchingSeries.items.map { item ->
                item.toQueueItem().let { if (audioOnly) it.copy(isAudioOnly = true) else it }
            }
            val startIdx = entries.indexOfFirst { it.uri == video.uri }.coerceAtLeast(0)
            playbackQueueManager.replaceQueue(
                items = entries,
                startIndex = startIdx,
                contextTitle = matchingSeries.seriesName,
                isSeriesQueue = true,
            )
        } else if (contextList.size > 1) {
            val entries = contextList.map { item ->
                item.toQueueItem().let { if (audioOnly) it.copy(isAudioOnly = true) else it }
            }
            val startIdx = entries.indexOfFirst { it.uri == video.uri }.coerceAtLeast(0)
            playbackQueueManager.replaceQueue(
                items = entries,
                startIndex = startIdx,
                contextTitle = contextTitle ?: video.folderName,
                isSeriesQueue = isSeries,
            )
        } else {
            val entry = video.toQueueItem().let { if (audioOnly) it.copy(isAudioOnly = true) else it }
            playbackQueueManager.replaceQueue(
                items = listOf(entry),
                startIndex = 0,
                contextTitle = contextTitle ?: video.folderName,
                isSeriesQueue = isSeries,
            )
        }
    }

    fun enqueueVideoLast(video: VideoItem) {
        val size = playbackQueueManager.enqueueLast(video.toQueueItem())
        closeVideoMenu()
        showBanner("ADDED TO PLAY QUEUE ($size)")
    }

    fun insertVideoNext(video: VideoItem) {
        val pos = playbackQueueManager.insertNext(video.toQueueItem())
        closeVideoMenu()
        showBanner("INSERTED NEXT AT #$pos")
    }

    fun toggleVideoSeen(video: VideoItem) {
        val targetSeen = !video.isWatched
        viewModelScope.launch {
            mediaRepository.markVideoSeen(video, targetSeen)
            playbackQueueManager.syncItemState(video.uri, resumeMs = 0L, isWatched = targetSeen)
            closeVideoMenu()
            showBanner(if (targetSeen) "MARKED AS SEEN" else "MARKED AS NOT PLAYED")
        }
    }

    fun toggleVideoFavorite(video: VideoItem) {
        viewModelScope.launch {
            val nowFav = mediaRepository.toggleFavorite(video.uri)
            closeVideoMenu()
            showBanner(if (nowFav) "ADDED TO FAVOURITES" else "REMOVED FROM FAVOURITES")
        }
    }

    fun openInfoDialog(video: VideoItem) {
        closeVideoMenu()
        infoDialogUri.value = video.uri
    }

    fun closeInfoDialog() {
        infoDialogUri.value = null
    }

    fun openPlaylistPicker(video: VideoItem) {
        closeVideoMenu()
        playlistPickerUri.value = video.uri
    }

    fun closePlaylistPicker() {
        playlistPickerUri.value = null
    }

    fun addVideoToPlaylist(playlistId: Long, playlistName: String, video: VideoItem) {
        viewModelScope.launch {
            mediaRepository.addToPlaylist(playlistId, video.uri)
            playlistPickerUri.value = null
            showBanner("ADDED TO ${playlistName.uppercase()}")
        }
    }

    fun createPlaylistAndAddVideo(name: String, video: VideoItem) {
        viewModelScope.launch {
            mediaRepository.createPlaylistAndAdd(name, video.uri)
            playlistPickerUri.value = null
            showBanner("CREATED PLAYLIST: ${name.trim().ifBlank { "My Playlist" }.uppercase()}")
        }
    }

    fun createEmptyPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            mediaRepository.createPlaylistAndAdd(name, null)
            showBanner("CREATED PLAYLIST: ${name.trim().uppercase()}")
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, uri: String) {
        viewModelScope.launch {
            mediaRepository.removeFromPlaylist(playlistId, uri)
            showBanner("REMOVED FROM PLAYLIST")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            if (selectedPlaylistId.value == playlistId) {
                selectedPlaylistId.value = null
            }
            mediaRepository.deletePlaylist(playlistId)
            showBanner("PLAYLIST DELETED")
        }
    }

    fun browseParentFolder(video: VideoItem) {
        closeVideoMenu()
        viewMode.value = LibraryViewMode.FOLDERS
        selectedPlaylistId.value = null
        selectedSeriesKey.value = null
        selectedFolderPath.value = video.folderPath
    }

    fun requestDeleteConfirm(video: VideoItem) {
        closeVideoMenu()
        confirmDeleteUri.value = video.uri
    }

    fun dismissDeleteConfirm() {
        confirmDeleteUri.value = null
    }

    fun onVideoDeletedFromDevice(video: VideoItem) {
        viewModelScope.launch {
            confirmDeleteUri.value = null
            mediaRepository.cleanupDeletedVideo(video.uri)
            playbackQueueManager.removeUri(video.uri)
            showBanner("DELETED ${video.fileName}")
        }
    }

    // --- VLC-Style Tap-and-Hold Multi-Select Actions ---
    fun toggleVideoSelection(uri: String) {
        selectedFolderPaths.value = emptySet()
        val cur = selectedVideoUris.value
        selectedVideoUris.value = if (uri in cur) cur - uri else cur + uri
    }

    fun toggleFolderSelection(folderPath: String) {
        selectedVideoUris.value = emptySet()
        val cur = selectedFolderPaths.value
        selectedFolderPaths.value = if (folderPath in cur) cur - folderPath else cur + folderPath
    }

    fun selectAllVideos(videos: List<VideoItem>) {
        selectedFolderPaths.value = emptySet()
        selectedVideoUris.value = videos.mapTo(LinkedHashSet()) { it.uri }
    }

    fun clearSelection() {
        selectedVideoUris.value = emptySet()
        selectedFolderPaths.value = emptySet()
        confirmDeleteBatchUris.value = null
        batchPlaylistPickerVisible.value = false
    }

    fun getSelectedVideos(): List<VideoItem> {
        val uris = selectedVideoUris.value
        if (uris.isEmpty()) return emptyList()
        val byUri = buildMap<String, VideoItem> {
            uiState.value.folders.forEach { f -> f.items.forEach { put(it.uri, it) } }
            uiState.value.allVideos.forEach { put(it.uri, it) }
        }
        return uris.mapNotNull { byUri[it] }
    }

    fun markSelectedSeen(seen: Boolean) {
        val chosen = getSelectedVideos()
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            chosen.forEach { video ->
                mediaRepository.markVideoSeen(video, seen)
                playbackQueueManager.syncItemState(video.uri, 0L, isWatched = seen)
            }
            clearSelection()
            showBanner(if (seen) "MARKED ${chosen.size} AS SEEN" else "MARKED ${chosen.size} AS UNPLAYED")
        }
    }

    fun enqueueSelectedVideos() {
        val chosen = getSelectedVideos()
        if (chosen.isEmpty()) return
        chosen.forEach { video -> playbackQueueManager.enqueueLast(video.toQueueItem()) }
        clearSelection()
        showBanner("QUEUED ${chosen.size} VIDEOS")
    }

    fun prepareSelectedQueue(): VideoItem? {
        val chosen = getSelectedVideos()
        if (chosen.isEmpty()) return null
        playbackQueueManager.replaceFromVideos(
            videos = chosen,
            startUri = chosen.first().uri,
            contextTitle = "${chosen.size} Selected",
            isSeriesQueue = false,
        )
        clearSelection()
        return chosen.first()
    }

    fun openBatchPlaylistPicker() {
        if (selectedVideoUris.value.isNotEmpty()) {
            batchPlaylistPickerVisible.value = true
        }
    }

    fun closeBatchPlaylistPicker() {
        batchPlaylistPickerVisible.value = false
    }

    fun addSelectedToPlaylist(playlistId: Long, playlistName: String) {
        val chosen = getSelectedVideos()
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            chosen.forEach { mediaRepository.addToPlaylist(playlistId, it.uri) }
            clearSelection()
            showBanner("ADDED ${chosen.size} TO ${playlistName.uppercase()}")
        }
    }

    fun createPlaylistAndAddSelected(name: String) {
        val chosen = getSelectedVideos()
        if (chosen.isEmpty()) return
        val cleanName = name.trim().ifBlank { "My Playlist" }
        viewModelScope.launch {
            val first = chosen.first()
            val newId = mediaRepository.createPlaylistAndAdd(cleanName, first.uri)
            chosen.drop(1).forEach { mediaRepository.addToPlaylist(newId, it.uri) }
            clearSelection()
            showBanner("CREATED ${cleanName.uppercase()} (${chosen.size})")
        }
    }

    fun requestBatchDeleteConfirm() {
        val uris = selectedVideoUris.value.toList()
        if (uris.isNotEmpty()) {
            confirmDeleteBatchUris.value = uris
        }
    }

    fun dismissBatchDeleteConfirm() {
        confirmDeleteBatchUris.value = null
    }

    fun onVideosDeletedFromDevice(videos: List<VideoItem>) {
        viewModelScope.launch {
            videos.forEach { video ->
                mediaRepository.cleanupDeletedVideo(video.uri)
                playbackQueueManager.removeUri(video.uri)
            }
            clearSelection()
            showBanner("DELETED ${videos.size} FILES")
        }
    }

    fun hideSelectedFolders() {
        val chosen = selectedFolderPaths.value.toList()
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            chosen.forEach { mediaRepository.hideFolder(it) }
            clearSelection()
            showBanner("HIDDEN ${chosen.size} FOLDERS")
        }
    }

    fun showBanner(message: String) {
        statusBanner.value = message
        bannerClearJob?.cancel()
        bannerClearJob = viewModelScope.launch {
            delay(2_200L)
            statusBanner.value = null
        }
    }

    class Factory(
        private val mediaRepository: LocalMediaRepository,
        private val settingsRepository: SettingsRepository,
        private val playbackQueueManager: PlaybackQueueManager,
        private val thumbnailLoader: VideoThumbnailLoader,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(
                mediaRepository = mediaRepository,
                settingsRepository = settingsRepository,
                playbackQueueManager = playbackQueueManager,
                thumbnailLoader = thumbnailLoader,
            ) as T
        }
    }
}
