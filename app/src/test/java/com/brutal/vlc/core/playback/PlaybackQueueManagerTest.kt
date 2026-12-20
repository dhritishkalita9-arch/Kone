package com.brutal.vlc.core.playback

import com.brutal.vlc.core.model.SeriesGrouper
import com.brutal.vlc.core.model.VideoItem
import com.brutal.vlc.core.playback.PlaybackQueueManager.Companion.toQueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQueueManagerTest {

    private fun fakeVideo(
        id: Long,
        fileName: String,
        isWatched: Boolean = false,
        resumeMs: Long = 0L,
    ): VideoItem = VideoItem(
        id = id,
        uri = "content://media/external/video/media/$id",
        path = "/storage/emulated/0/Shows/$fileName",
        title = fileName.substringBeforeLast('.'),
        fileName = fileName,
        folderPath = "/storage/emulated/0/Shows",
        folderName = "Shows",
        durationMs = 1_500_000L,
        sizeBytes = 350_000_000L,
        dateModifiedSec = 1000L + id,
        width = 1920,
        height = 1080,
        mimeType = "video/x-matroska",
        extension = ".mkv",
        resumePositionMs = resumeMs,
        isWatched = isWatched,
    )

    @Test
    fun replaceFromSeriesSetsActiveEpisodeAndExposesNextPrevious() {
        val manager = PlaybackQueueManager()
        val ep1 = fakeVideo(1, "Signal.Runners.S01E01.mkv")
        val ep2 = fakeVideo(2, "Signal.Runners.S01E02.mkv")
        val ep3 = fakeVideo(3, "Signal.Runners.S01E03.mkv")
        val group = SeriesGrouper.groupSeries(listOf(ep3, ep1, ep2)).first()

        manager.replaceFromSeries(group, activeUri = ep1.uri)

        val state = manager.state.value
        assertTrue(state.isSeriesQueue)
        assertEquals(3, state.items.size)
        assertEquals(0, state.currentIndex)
        assertEquals("S01E01", state.currentItem?.episodeLabel)
        assertNull(state.previousItem)
        assertEquals(ep2.uri, state.nextItem?.uri)

        manager.setCurrentIndex(1)
        assertEquals(ep1.uri, manager.state.value.previousItem?.uri)
        assertEquals(ep3.uri, manager.state.value.nextItem?.uri)
    }

    @Test
    fun insertNextPlacesItemImmediatelyAfterCurrentWithoutDuplicates() {
        val manager = PlaybackQueueManager()
        val ep1 = fakeVideo(1, "Clip_01.mkv")
        val ep2 = fakeVideo(2, "Clip_02.mkv")
        val ep3 = fakeVideo(3, "Clip_03.mkv")

        manager.replaceFromVideos(listOf(ep1, ep2), startUri = ep1.uri)
        val pos3 = manager.insertNext(ep3.toQueueItem())
        assertEquals(2, pos3)
        assertEquals(listOf(ep1.uri, ep3.uri, ep2.uri), manager.state.value.items.map { it.uri })

        // Re-enqueueing ep2 at end moves it without creating duplicates
        val sizeAfter = manager.enqueueLast(ep2.toQueueItem())
        assertEquals(3, sizeAfter)
        assertEquals(listOf(ep1.uri, ep3.uri, ep2.uri), manager.state.value.items.map { it.uri })
    }

    @Test
    fun syncItemStateUpdatesWatchedFlagAndResumePositionInActiveQueue() {
        val manager = PlaybackQueueManager()
        val ep1 = fakeVideo(1, "Show.S01E01.mkv", resumeMs = 12_000L)
        val ep2 = fakeVideo(2, "Show.S01E02.mkv")

        manager.replaceFromVideos(listOf(ep1, ep2), startUri = ep1.uri, isSeriesQueue = true)
        manager.syncItemState(ep1.uri, resumeMs = 0L, isWatched = true)

        val updated = manager.state.value.items.first()
        assertTrue(updated.isWatched)
        assertEquals(0L, updated.resumePositionMs)
    }
}
