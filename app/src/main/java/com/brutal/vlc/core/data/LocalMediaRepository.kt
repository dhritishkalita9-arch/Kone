package com.brutal.vlc.core.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.brutal.vlc.core.database.dao.FavoriteDao
import com.brutal.vlc.core.database.dao.FolderPreferenceDao
import com.brutal.vlc.core.database.dao.PlaylistDao
import com.brutal.vlc.core.database.dao.WatchHistoryDao
import com.brutal.vlc.core.database.entity.FavoriteVideoEntity
import com.brutal.vlc.core.database.entity.FolderPreferenceEntity
import com.brutal.vlc.core.database.entity.PlaylistEntity
import com.brutal.vlc.core.database.entity.PlaylistItemEntity
import com.brutal.vlc.core.database.entity.WatchHistoryEntity
import com.brutal.vlc.core.datastore.AppSettings
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.ContinueWatchingItem
import com.brutal.vlc.core.model.FolderGroup
import com.brutal.vlc.core.model.LibrarySortMode
import com.brutal.vlc.core.model.MediaExtensions
import com.brutal.vlc.core.model.PlaylistGroup
import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class LibrarySnapshot(
    val folders: List<FolderGroup> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val movieCollections: List<SeriesGroup> = emptyList(),
    val movies: List<VideoItem> = emptyList(),
    val playlists: List<PlaylistGroup> = emptyList(),
    val favoriteVideos: List<VideoItem> = emptyList(),
    val allItems: List<VideoItem> = emptyList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
    val sortMode: LibrarySortMode = LibrarySortMode.NAME_ASC,
)

class LocalMediaRepository(
    private val context: Context,
    private val watchHistoryDao: WatchHistoryDao,
    private val folderPreferenceDao: FolderPreferenceDao,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val settingsRepository: SettingsRepository,
) {
    private val scannedMedia = MutableStateFlow<List<VideoItem>>(emptyList())
    private val scanTrigger = MutableStateFlow(0)
    @Volatile
    private var lastScanTimestampMs: Long = 0L

    private data class UserLibraryMeta(
        val history: List<WatchHistoryEntity>,
        val favoriteUris: List<String>,
        val playlists: List<PlaylistEntity>,
        val playlistItems: List<PlaylistItemEntity>,
    )

    private val userMetaFlow: Flow<UserLibraryMeta> = combine(
        watchHistoryDao.observeAll(),
        favoriteDao.observeAllUris(),
        playlistDao.observeAllPlaylists(),
        playlistDao.observeAllItems(),
    ) { history, favUris, playlists, playlistItems ->
        UserLibraryMeta(
            history = history,
            favoriteUris = favUris,
            playlists = playlists,
            playlistItems = playlistItems,
        )
    }

    fun observeLibrary(): Flow<LibrarySnapshot> {
        return combine(
            scannedMedia,
            userMetaFlow,
            folderPreferenceDao.observeHiddenFolders(),
            settingsRepository.settings,
        ) { items, meta, hiddenFolders, settings ->
            val hiddenSet = hiddenFolders.toHashSet()
            val historyMap = meta.history.associateBy { it.uri }
            val favoriteSet = meta.favoriteUris.toHashSet()

            val visibleItems = items
                .filter { it.folderPath !in hiddenSet }
                .map { item ->
                    val hist = historyMap[item.uri]
                    val watched = hist?.isWatched == true
                    item.copy(
                        resumePositionMs = if (hist != null && !watched) hist.positionMs else 0L,
                        isWatched = watched,
                        isFavorite = item.uri in favoriteSet,
                    )
                }

            val itemByUri = visibleItems.associateBy { it.uri }

            val grouped = visibleItems
                .groupBy { it.folderPath }
                .map { (folderPath, groupItems) ->
                    val sortedChildren = sortVideos(groupItems, settings.librarySortMode)
                    FolderGroup(
                        folderPath = folderPath,
                        folderName = sortedChildren.firstOrNull()?.folderName
                            ?: friendlyFolderName(folderPath),
                        itemCount = sortedChildren.size,
                        totalDurationMs = sortedChildren.sumOf { it.durationMs.coerceAtLeast(0L) },
                        totalSizeBytes = sortedChildren.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                        previewUri = sortedChildren.firstOrNull { !it.isAudioOnly }?.uri
                            ?: sortedChildren.firstOrNull()?.uri,
                        items = sortedChildren,
                    )
                }

            val sortedFolders = sortFolders(grouped, settings.librarySortMode)
            val groupedSeries = SeriesGrouper.groupSeries(visibleItems, settings.librarySortMode)
            val movieResult = SeriesGrouper.groupMovies(visibleItems, groupedSeries, settings.librarySortMode)

            val playlistGroups = meta.playlists.map { pl ->
                val plVideos = meta.playlistItems
                    .filter { it.playlistId == pl.id }
                    .mapNotNull { itemByUri[it.mediaUri] }
                PlaylistGroup(
                    id = pl.id,
                    name = pl.name,
                    items = plVideos,
                    totalDurationMs = plVideos.sumOf { it.durationMs.coerceAtLeast(0L) },
                    totalSizeBytes = plVideos.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                )
            }

            val favorites = meta.favoriteUris.mapNotNull { itemByUri[it] }

            val continueItems = meta.history
                .filter { it.folderPath !in hiddenSet && !it.isWatched && it.positionMs > 1_500L }
                .sortedByDescending { it.lastPlayedAtMs }
                .take(20)
                .map { entity ->
                    ContinueWatchingItem(
                        uri = entity.uri,
                        title = entity.title,
                        folderPath = entity.folderPath,
                        positionMs = entity.positionMs,
                        durationMs = entity.durationMs,
                        lastPlayedAtMs = entity.lastPlayedAtMs,
                        resolutionTag = entity.resolutionTag,
                        codecTag = entity.codecTag,
                        isNetwork = entity.isNetwork,
                    )
                }

            LibrarySnapshot(
                folders = sortedFolders,
                series = groupedSeries,
                movieCollections = movieResult.collections,
                movies = movieResult.standaloneMovies,
                playlists = playlistGroups,
                favoriteVideos = favorites,
                allItems = visibleItems,
                continueWatching = continueItems,
                hiddenFolders = hiddenFolders.sorted(),
                sortMode = settings.librarySortMode,
            )
        }.flowOn(Dispatchers.Default)
    }

    suspend fun refreshScan(settings: AppSettings, force: Boolean = true) = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        if (!force && scannedMedia.value.isNotEmpty() && nowMs - lastScanTimestampMs < 30_000L) {
            return@withContext
        }
        val noMediaCache = HashMap<String, Boolean>()
        val results = ArrayList<VideoItem>(256)

        queryMediaStore(
            resolver = context.contentResolver,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isAudio = false,
            respectNoMedia = settings.respectNoMedia,
            noMediaCache = noMediaCache,
            out = results,
        )

        if (settings.showAudioFilesInLibrary) {
            queryMediaStore(
                resolver = context.contentResolver,
                collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                isAudio = true,
                respectNoMedia = settings.respectNoMedia,
                noMediaCache = noMediaCache,
                out = results,
            )
        }

        scannedMedia.value = results
        lastScanTimestampMs = System.currentTimeMillis()
        scanTrigger.value++
    }

    fun registerMediaObserver(onChanged: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                onChanged()
            }
        }
        val resolver = context.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
        return {
            runCatching { resolver.unregisterContentObserver(observer) }
        }
    }

    suspend fun hideFolder(folderPath: String) = withContext(Dispatchers.IO) {
        val existing = folderPreferenceDao.getForFolder(folderPath)
        if (existing != null) {
            folderPreferenceDao.setHiddenDirect(folderPath, true)
        } else {
            folderPreferenceDao.upsert(
                FolderPreferenceEntity(
                    folderPath = folderPath,
                    isHidden = true,
                ),
            )
        }
    }

    suspend fun unhideFolder(folderPath: String) = withContext(Dispatchers.IO) {
        folderPreferenceDao.setHiddenDirect(folderPath, false)
    }

    suspend fun removeContinueWatching(uri: String) = withContext(Dispatchers.IO) {
        watchHistoryDao.deleteByUri(uri)
    }

    suspend fun markVideoSeen(video: VideoItem, seen: Boolean) = withContext(Dispatchers.IO) {
        val existing = watchHistoryDao.getByUri(video.uri)
        if (existing != null) {
            watchHistoryDao.updateWatchedFlag(video.uri, isWatched = seen, positionMs = 0L)
        } else if (seen) {
            watchHistoryDao.upsert(
                WatchHistoryEntity(
                    uri = video.uri,
                    title = video.title,
                    folderPath = video.folderPath,
                    positionMs = 0L,
                    durationMs = video.durationMs,
                    lastPlayedAtMs = System.currentTimeMillis(),
                    resolutionTag = video.resolutionBadge,
                    codecTag = null,
                    isNetwork = false,
                    isWatched = true,
                ),
            )
        }
    }

    suspend fun toggleFavorite(uri: String): Boolean = withContext(Dispatchers.IO) {
        val currentlyFav = favoriteDao.isFavorite(uri)
        if (currentlyFav) {
            favoriteDao.deleteByUri(uri)
            false
        } else {
            favoriteDao.upsert(FavoriteVideoEntity(uri = uri))
            true
        }
    }

    suspend fun createPlaylistAndAdd(name: String, uri: String? = null): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim().ifBlank { "My Playlist" }
        val id = playlistDao.insertPlaylist(PlaylistEntity(name = trimmed))
        if (uri != null && id > 0L) {
            val nextOrder = playlistDao.getMaxOrderIndex(id) + 1
            playlistDao.insertItem(
                PlaylistItemEntity(
                    playlistId = id,
                    mediaUri = uri,
                    orderIndex = nextOrder,
                ),
            )
        }
        id
    }

    suspend fun addToPlaylist(playlistId: Long, uri: String) = withContext(Dispatchers.IO) {
        val nextOrder = playlistDao.getMaxOrderIndex(playlistId) + 1
        playlistDao.insertItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                mediaUri = uri,
                orderIndex = nextOrder,
            ),
        )
    }

    suspend fun removeFromPlaylist(playlistId: Long, uri: String) = withContext(Dispatchers.IO) {
        playlistDao.removeItem(playlistId, uri)
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun cleanupDeletedVideo(uri: String) = withContext(Dispatchers.IO) {
        scannedMedia.value = scannedMedia.value.filterNot { it.uri == uri }
        watchHistoryDao.deleteByUri(uri)
        favoriteDao.deleteByUri(uri)
        playlistDao.deleteMediaFromAll(uri)
    }

    suspend fun ensureScannedAndFindSeries(uri: String): SeriesGroup? {
        if (scannedMedia.value.isEmpty()) {
            runCatching { refreshScan(settingsRepository.settings.first()) }
        }
        val items = scannedMedia.value
        if (items.isEmpty()) return null
        val historyMap = withContext(Dispatchers.IO) { watchHistoryDao.observeAll().first() }.associateBy { it.uri }
        val hydrated = items.map { item ->
            val h = historyMap[item.uri]
            val watched = h?.isWatched == true
            item.copy(
                resumePositionMs = if (h != null && !watched) h.positionMs else 0L,
                isWatched = watched,
            )
        }
        val seriesList = SeriesGrouper.groupSeries(hydrated, LibrarySortMode.NAME_ASC)
        return seriesList.firstOrNull { grp -> grp.items.any { it.uri == uri } }
    }

    suspend fun getPlaylistSummaryList(): List<Pair<Long, String>> = withContext(Dispatchers.IO) {
        playlistDao.observeAllPlaylists().first().map { it.id to it.name }
    }

    suspend fun setSortMode(mode: LibrarySortMode) {
        settingsRepository.setLibrarySortMode(mode)
    }

    private fun queryMediaStore(
        resolver: ContentResolver,
        collection: Uri,
        isAudio: Boolean,
        respectNoMedia: Boolean,
        noMediaCache: MutableMap<String, Boolean>,
        out: MutableList<VideoItem>,
    ) {
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.TITLE)
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.DURATION)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (!isAudio) {
                add(MediaStore.MediaColumns.WIDTH)
                add(MediaStore.MediaColumns.HEIGHT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        resolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val titleIdx = cursor.getColumnIndex(MediaStore.MediaColumns.TITLE)
            val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
            val durIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
            val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val wIdx = if (!isAudio) cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH) else -1
            val hIdx = if (!isAudio) cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT) else -1
            val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val fileName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val relPath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                val duration = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val width = if (wIdx >= 0) cursor.getInt(wIdx) else 0
                val height = if (hIdx >= 0) cursor.getInt(hIdx) else 0

                if (size <= 0L) continue

                val ext = extractDotExtension(fileName.ifBlank { rawPath })
                if (!isAudio && ext.isNotEmpty() && ext !in MediaExtensions.VIDEO && !mime.startsWith("video/")) {
                    continue
                }
                if (isAudio && ext.isNotEmpty() && ext !in MediaExtensions.AUDIO && !mime.startsWith("audio/")) {
                    continue
                }

                val folderPath = resolveFolderPath(rawPath, relPath)
                if (respectNoMedia && isInsideNoMediaFolder(folderPath, noMediaCache)) {
                    continue
                }

                val folderName = friendlyFolderName(folderPath)
                val contentUri = ContentUris.withAppendedId(collection, id).toString()
                val title = (if (titleIdx >= 0) cursor.getString(titleIdx) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: fileName.substringBeforeLast('.').ifBlank { "Untitled" }

                out.add(
                    VideoItem(
                        id = id,
                        uri = contentUri,
                        path = rawPath.ifBlank { contentUri },
                        title = title,
                        fileName = fileName.ifBlank { "$title$ext" },
                        folderPath = folderPath,
                        folderName = folderName,
                        durationMs = duration,
                        sizeBytes = size,
                        dateModifiedSec = modified,
                        width = width,
                        height = height,
                        mimeType = mime,
                        extension = ext,
                        isAudioOnly = isAudio,
                    ),
                )
            }
        }
    }

    private fun extractDotExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot in 0 until name.lastIndex) {
            name.substring(dot).lowercase(Locale.US)
        } else {
            ""
        }
    }

    private fun friendlyFolderName(folderPath: String): String {
        val rawName = File(folderPath).name
        return when {
            folderPath == "/storage/emulated/0" || rawName == "0" || rawName.isBlank() -> "Internal Storage"
            else -> rawName
        }
    }

    private fun resolveFolderPath(rawPath: String, relativePath: String): String {
        if (rawPath.isNotBlank()) {
            val parent = File(rawPath).parent
            if (!parent.isNullOrBlank()) return parent
        }
        if (relativePath.isNotBlank()) {
            return relativePath.trimEnd('/')
        }
        return "/storage/emulated/0"
    }

    private fun isInsideNoMediaFolder(
        folderPath: String,
        cache: MutableMap<String, Boolean>,
    ): Boolean {
        if (!folderPath.startsWith("/")) return false
        cache[folderPath]?.let { return it }

        var cursor: File? = File(folderPath)
        var depth = 0
        val visited = ArrayList<String>(4)
        var suppressed = false

        while (cursor != null && depth < 12) {
            val abs = cursor.absolutePath
            val cached = cache[abs]
            if (cached != null) {
                suppressed = cached
                break
            }
            visited.add(abs)
            if (File(cursor, ".nomedia").exists()) {
                suppressed = true
                break
            }
            if (abs == "/storage/emulated/0" || abs == "/storage" || abs == "/") {
                break
            }
            cursor = cursor.parentFile
            depth++
        }

        for (dir in visited) {
            cache[dir] = suppressed
        }
        return suppressed
    }

    private fun sortFolders(
        folders: List<FolderGroup>,
        mode: LibrarySortMode,
    ): List<FolderGroup> = when (mode) {
        LibrarySortMode.NAME_ASC -> folders.sortedBy { it.folderName.lowercase(Locale.US) }
        LibrarySortMode.DATE_DESC -> folders.sortedByDescending { group ->
            group.items.maxOfOrNull { it.dateModifiedSec } ?: 0L
        }
        LibrarySortMode.DURATION_DESC -> folders.sortedByDescending { it.totalDurationMs }
        LibrarySortMode.SIZE_DESC -> folders.sortedByDescending { it.totalSizeBytes }
        LibrarySortMode.COUNT_DESC -> folders.sortedByDescending { it.itemCount }
    }

    private fun sortVideos(
        videos: List<VideoItem>,
        mode: LibrarySortMode,
    ): List<VideoItem> = when (mode) {
        LibrarySortMode.NAME_ASC -> videos.sortedBy { it.title.lowercase(Locale.US) }
        LibrarySortMode.DATE_DESC -> videos.sortedByDescending { it.dateModifiedSec }
        LibrarySortMode.DURATION_DESC -> videos.sortedByDescending { it.durationMs }
        LibrarySortMode.SIZE_DESC -> videos.sortedByDescending { it.sizeBytes }
        LibrarySortMode.COUNT_DESC -> videos.sortedBy { it.title.lowercase(Locale.US) }
    }
}
