package com.brutal.vlc.core.playback

import com.brutal.vlc.core.model.SeriesGroup
import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class QueueMediaItem(
    val uri: String,
    val title: String,
    val fileName: String = "",
    val folderPath: String = "",
    val folderName: String = "",
    val durationMs: Long = 0L,
    val isAudioOnly: Boolean = false,
    val resumePositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeLabel: String? = null,
)

data class PlaybackQueueState(
    val items: List<QueueMediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val contextTitle: String? = null,
    val isSeriesQueue: Boolean = false,
) {
    val currentItem: QueueMediaItem?
        get() = items.getOrNull(currentIndex)

    val previousItem: QueueMediaItem?
        get() = if (currentIndex > 0) items.getOrNull(currentIndex - 1) else null

    val nextItem: QueueMediaItem?
        get() = if (currentIndex >= 0 && currentIndex + 1 < items.size) {
            items.getOrNull(currentIndex + 1)
        } else {
            null
        }
}

/**
 * Shared in-memory playback queue & active series episode tracker across Library and PlayerActivity.
 * Supports "Play all", "Add to play queue", "Insert next", and instant episode switching inside Player.
 */
class PlaybackQueueManager {

    private val _state = MutableStateFlow(PlaybackQueueState())
    val state: StateFlow<PlaybackQueueState> = _state.asStateFlow()

    fun replaceQueue(
        items: List<QueueMediaItem>,
        startIndex: Int = 0,
        contextTitle: String? = null,
        isSeriesQueue: Boolean = false,
    ) {
        if (items.isEmpty()) {
            _state.value = PlaybackQueueState()
            return
        }
        val clampedIndex = startIndex.coerceIn(0, items.lastIndex)
        _state.value = PlaybackQueueState(
            items = items,
            currentIndex = clampedIndex,
            contextTitle = contextTitle,
            isSeriesQueue = isSeriesQueue,
        )
    }

    fun replaceFromSeries(series: SeriesGroup, activeUri: String) {
        val queueItems = series.items.map { it.toQueueItem() }
        val idx = queueItems.indexOfFirst { it.uri == activeUri }.coerceAtLeast(0)
        replaceQueue(
            items = queueItems,
            startIndex = idx,
            contextTitle = series.seriesName,
            isSeriesQueue = true,
        )
    }

    fun replaceFromVideos(
        videos: List<VideoItem>,
        startUri: String,
        contextTitle: String? = null,
        isSeriesQueue: Boolean = false,
    ) {
        val queueItems = videos.map { it.toQueueItem() }
        val idx = queueItems.indexOfFirst { it.uri == startUri }.coerceAtLeast(0)
        replaceQueue(
            items = queueItems,
            startIndex = idx,
            contextTitle = contextTitle,
            isSeriesQueue = isSeriesQueue,
        )
    }

    fun enqueueLast(item: QueueMediaItem): Int {
        var resultSize = 0
        _state.update { cur ->
            val deduped = cur.items.filterNot { it.uri == item.uri }.toMutableList()
            val prevCurrentUri = cur.currentItem?.uri
            deduped.add(item)
            val newIdx = if (prevCurrentUri != null) {
                deduped.indexOfFirst { it.uri == prevCurrentUri }.coerceAtLeast(0)
            } else if (cur.currentIndex >= 0) {
                cur.currentIndex.coerceIn(0, deduped.lastIndex)
            } else {
                0
            }
            resultSize = deduped.size
            cur.copy(items = deduped, currentIndex = newIdx)
        }
        return resultSize
    }

    fun insertNext(item: QueueMediaItem): Int {
        var insertedPos = 0
        _state.update { cur ->
            if (cur.items.isEmpty()) {
                insertedPos = 1
                return@update cur.copy(items = listOf(item), currentIndex = 0)
            }
            val currentUri = cur.currentItem?.uri
            if (currentUri == item.uri) {
                insertedPos = (cur.currentIndex + 1).coerceAtLeast(1)
                return@update cur
            }
            val filtered = cur.items.filterNot { it.uri == item.uri }.toMutableList()
            val anchorIdx = currentUri?.let { u -> filtered.indexOfFirst { it.uri == u } }
                ?.takeIf { it >= 0 }
                ?: cur.currentIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0))
            val insertAt = (anchorIdx + 1).coerceIn(0, filtered.size)
            filtered.add(insertAt, item)
            insertedPos = insertAt + 1
            cur.copy(items = filtered, currentIndex = anchorIdx)
        }
        return insertedPos
    }

    fun setCurrentIndex(index: Int): QueueMediaItem? {
        val list = _state.value.items
        if (index !in list.indices) return null
        _state.update { it.copy(currentIndex = index) }
        return list[index]
    }

    fun setCurrentUri(uri: String): Boolean {
        val idx = _state.value.items.indexOfFirst { it.uri == uri }
        if (idx < 0) return false
        _state.update { it.copy(currentIndex = idx) }
        return true
    }

    fun syncItemState(uri: String, resumeMs: Long, isWatched: Boolean) {
        _state.update { cur ->
            if (cur.items.none { it.uri == uri }) return@update cur
            cur.copy(
                items = cur.items.map { item ->
                    if (item.uri == uri) {
                        item.copy(resumePositionMs = resumeMs, isWatched = isWatched)
                    } else {
                        item
                    }
                },
            )
        }
    }

    fun removeUri(uri: String) {
        _state.update { cur ->
            if (cur.items.none { it.uri == uri }) return@update cur
            val activeUri = cur.currentItem?.uri
            val updated = cur.items.filterNot { it.uri == uri }
            val nextIdx = when {
                updated.isEmpty() -> -1
                activeUri == uri -> cur.currentIndex.coerceIn(0, updated.lastIndex)
                activeUri != null -> updated.indexOfFirst { it.uri == activeUri }.coerceAtLeast(0)
                else -> -1
            }
            cur.copy(items = updated, currentIndex = nextIdx)
        }
    }

    companion object {
        fun VideoItem.toQueueItem(): QueueMediaItem {
            val meta = SeriesGrouper.parseEpisodeMeta(title, fileName, folderName)
            val epLabel = if (meta != null && meta.episode != null) {
                val season = meta.season ?: 1
                String.format(Locale.US, "S%02dE%02d", season, meta.episode)
            } else {
                null
            }
            return QueueMediaItem(
                uri = uri,
                title = title,
                fileName = fileName,
                folderPath = folderPath,
                folderName = folderName,
                durationMs = durationMs,
                isAudioOnly = isAudioOnly,
                resumePositionMs = resumePositionMs,
                isWatched = isWatched,
                seasonNumber = meta?.season,
                episodeNumber = meta?.episode,
                episodeLabel = epLabel,
            )
        }
    }
}
