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
import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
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
    VIDEOS("ALL VIDEOS"),
}

data class LibraryUiState(
    val isScanning: Boolean = false,
    val hasMediaPermission: Boolean = false,
    val viewMode: LibraryViewMode = LibraryViewMode.FOLDERS,
    val searchQuery: String = "",
    val selectedFolderPath: String? = null,
    val selectedSeriesKey: String? = null,
    val folders: List<FolderGroup> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val recentSeriesStrip: List<SeriesGroup> = emptyList(),
    val selectedFolder: FolderGroup? = null,
    val selectedFolderSubSeries: List<SeriesGroup> = emptyList(),
    val selectedFolderLooseVideos: List<VideoItem> = emptyList(),
    val selectedSeries: SeriesGroup? = null,
    val filteredVideosInSelectedSeries: List<VideoItem> = emptyList(),
    val searchMatchedVideos: List<VideoItem> = emptyList(),
    val allVideos: List<VideoItem> = emptyList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
    val sortMode: LibrarySortMode = LibrarySortMode.NAME_ASC,
    val showSortSheet: Boolean = false,
    val showHiddenFoldersSheet: Boolean = false,
    val showStreamUrlDialog: Boolean = false,
    val totalVideoCount: Int = 0,
)

class LibraryViewModel(
    private val mediaRepository: LocalMediaRepository,
    private val settingsRepository: SettingsRepository,
    val thumbnailLoader: VideoThumbnailLoader,
) : ViewModel() {

    private val isScanning = MutableStateFlow(false)
    private val hasPermission = MutableStateFlow(false)
    private val viewMode = MutableStateFlow(LibraryViewMode.FOLDERS)
    private val searchQuery = MutableStateFlow("")
    private val selectedFolderPath = MutableStateFlow<String?>(null)
    private val selectedSeriesKey = MutableStateFlow<String?>(null)
    private val showSortSheet = MutableStateFlow(false)
    private val showHiddenSheet = MutableStateFlow(false)
    private val showStreamDialog = MutableStateFlow(false)
    private var mediaObserverUnregister: (() -> Unit)? = null
    private var observerDebounceJob: Job? = null

    private data class UiFlags(
        val scanning: Boolean,
        val permission: Boolean,
        val mode: LibraryViewMode,
        val query: String,
        val selectedFolder: String?,
        val selectedSeries: String?,
        val sortSheet: Boolean,
        val hiddenSheet: Boolean,
        val streamDialog: Boolean,
    )

    private val uiFlagsFlow = combine(
        isScanning,
        hasPermission,
        searchQuery,
        selectedFolderPath,
        selectedSeriesKey,
    ) { scanning, perm, q, folder, seriesKey ->
        UiFlags(
            scanning = scanning,
            permission = perm,
            mode = LibraryViewMode.FOLDERS,
            query = q,
            selectedFolder = folder,
            selectedSeries = seriesKey,
            sortSheet = false,
            hiddenSheet = false,
            streamDialog = false,
        )
    }.combine(viewMode) { flags, m ->
        flags.copy(mode = m)
    }.combine(showSortSheet) { flags, sortS ->
        flags.copy(sortSheet = sortS)
    }.combine(showHiddenSheet) { flags, hiddenS ->
        flags.copy(hiddenSheet = hiddenS)
    }.combine(showStreamDialog) { flags, streamD ->
        flags.copy(streamDialog = streamD)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        mediaRepository.observeLibrary(),
        uiFlagsFlow,
    ) { snapshot: LibrarySnapshot, flags: UiFlags ->
        val needle = flags.query.trim().lowercase(Locale.US)
        val selectedGroup = flags.selectedFolder?.let { path ->
            snapshot.folders.firstOrNull { it.folderPath == path }
        }
        val selectedSeriesGroup = flags.selectedSeries?.let { key ->
            snapshot.series.firstOrNull { it.seriesKey == key }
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

        val topLevelMatches = if (selectedGroup == null && selectedSeriesGroup == null && needle.isNotEmpty()) {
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
            folders = visibleFolders,
            series = visibleSeries,
            recentSeriesStrip = recentStrip,
            selectedFolder = selectedGroup,
            selectedFolderSubSeries = folderSubSeries,
            selectedFolderLooseVideos = folderLooseVideos,
            selectedSeries = selectedSeriesGroup,
            filteredVideosInSelectedSeries = seriesVideos,
            searchMatchedVideos = topLevelMatches,
            allVideos = allSortedVideos,
            continueWatching = snapshot.continueWatching,
            hiddenFolders = snapshot.hiddenFolders,
            sortMode = snapshot.sortMode,
            showSortSheet = flags.sortSheet,
            showHiddenFoldersSheet = flags.hiddenSheet,
            showStreamUrlDialog = flags.streamDialog,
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
        mediaObserverUnregister?.invoke()
        mediaObserverUnregister = null
        super.onCleared()
    }

    fun setViewMode(mode: LibraryViewMode) {
        viewMode.value = mode
        selectedFolderPath.value = null
        selectedSeriesKey.value = null
    }

    fun openSeries(seriesKey: String) {
        selectedSeriesKey.value = seriesKey
    }

    fun closeSeries() {
        selectedSeriesKey.value = null
    }

    fun onPermissionUpdated(granted: Boolean) {
        val wasGranted = hasPermission.value
        hasPermission.value = granted
        if (granted && (!wasGranted || uiState.value.totalVideoCount == 0)) {
            refreshLibrary()
        }
    }

    fun refreshLibrary(overrideSettings: AppSettings? = null) {
        if (!hasPermission.value) return
        viewModelScope.launch {
            isScanning.value = true
            try {
                val settings = overrideSettings ?: settingsRepository.settings.first()
                mediaRepository.refreshScan(settings)
            } finally {
                isScanning.value = false
            }
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun openFolder(folderPath: String) {
        selectedFolderPath.value = folderPath
        selectedSeriesKey.value = null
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

    class Factory(
        private val mediaRepository: LocalMediaRepository,
        private val settingsRepository: SettingsRepository,
        private val thumbnailLoader: VideoThumbnailLoader,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(
                mediaRepository = mediaRepository,
                settingsRepository = settingsRepository,
                thumbnailLoader = thumbnailLoader,
            ) as T
        }
    }
}
