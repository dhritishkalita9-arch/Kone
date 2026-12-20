package com.brutal.vlc.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesGrouperTest {

    private fun fakeVideo(
        id: Long,
        fileName: String,
        folderName: String = "Download",
        modifiedSec: Long = 1000L + id,
        resumePositionMs: Long = 0L,
        isWatched: Boolean = false,
    ): VideoItem = VideoItem(
        id = id,
        uri = "content://media/external/video/media/$id",
        path = "/storage/emulated/0/$folderName/$fileName",
        title = fileName.substringBeforeLast('.'),
        fileName = fileName,
        folderPath = "/storage/emulated/0/$folderName",
        folderName = folderName,
        durationMs = 1_420_000L,
        sizeBytes = 400_000_000L,
        dateModifiedSec = modifiedSec,
        width = 1920,
        height = 1080,
        mimeType = "video/x-matroska",
        extension = ".mkv",
        resumePositionMs = resumePositionMs,
        isWatched = isWatched,
    )

    @Test
    fun groupsBracketedEpisodeReleasesInsideDownload() {
        val items = listOf(
            fakeVideo(12, "[Sample] Alpha Quest - S01E12v2.mkv"),
            fakeVideo(1, "[Sample] Alpha Quest - S01E01.mkv"),
            fakeVideo(10, "[Sample] Alpha Quest - S01E10.mkv"),
            fakeVideo(2, "[Sample] Alpha Quest - S01E02.mkv"),
            fakeVideo(99, "Weekend Story (2005) Dual Audio 1080p BluRay [Sample].mkv"),
        )

        val series = SeriesGrouper.groupSeries(items)
        assertEquals(1, series.size)
        val group = series.first()
        assertEquals("Alpha Quest", group.seriesName)
        assertEquals(4, group.items.size)
        assertEquals(
            listOf(
                "[Sample] Alpha Quest - S01E01.mkv",
                "[Sample] Alpha Quest - S01E02.mkv",
                "[Sample] Alpha Quest - S01E10.mkv",
                "[Sample] Alpha Quest - S01E12v2.mkv",
            ),
            group.items.map { it.fileName },
        )
    }

    @Test
    fun groupsDottedAndSpacedSeriesNamesAcrossFolders() {
        val items = listOf(
            fakeVideo(1, "Signal.Runners.S01E02.1080p.WEB-DL.H.264.mkv", folderName = "0"),
            fakeVideo(2, "Signal.Runners.S01E01.1080p.WEB-DL.H.264.mkv", folderName = "0"),
            fakeVideo(3, "Desert Lab S01E06 Dual Audio 720p BluRay.mkv", folderName = "Desert Lab S01E06"),
            fakeVideo(4, "Desert Lab S02E01 Dual Audio 720p BluRay.mkv", folderName = "Desert Lab S02E01"),
        )

        val series = SeriesGrouper.groupSeries(items, LibrarySortMode.NAME_ASC)
        assertEquals(2, series.size)
        assertEquals("Desert Lab", series[0].seriesName)
        assertEquals(2, series[0].seasonCount)
        assertEquals("Signal Runners", series[1].seriesName)
        assertEquals("Signal.Runners.S01E01.1080p.WEB-DL.H.264.mkv", series[1].items.first().fileName)
    }

    @Test
    fun groupsBareDashNumberedEpisodesAndSkipsWhatsAppCamera() {
        val items = listOf(
            fakeVideo(1, "[Group] Neon Resonance - 10.mkv"),
            fakeVideo(2, "[Group] Neon Resonance - 01.mkv"),
            fakeVideo(3, "VID-20261208-WA0082.mp4", folderName = "WhatsApp Video"),
            fakeVideo(4, "VID-20261208-WA0083.mp4", folderName = "WhatsApp Video"),
        )

        val series = SeriesGrouper.groupSeries(items)
        assertEquals(1, series.size)
        assertEquals("Neon Resonance", series.first().seriesName)
        assertEquals("[Group] Neon Resonance - 01.mkv", series.first().items.first().fileName)
    }

    @Test
    fun standaloneMovieAndShortCodecTagHandledCleanly() {
        val movie = fakeVideo(55, "Weekend Story (2005) Dual Audio 1080p BluRay [Sample].mkv")
        val meta = SeriesGrouper.parseEpisodeMeta(movie.title, movie.fileName, movie.folderName)
        assertNotNull(meta)
        assertFalse(meta!!.isExplicitSeries)
        assertTrue(SeriesGrouper.groupSeries(listOf(movie)).isEmpty())
        assertEquals("HEVC", SeriesGrouper.shortCodecTag("MPEG-H Part2/HEVC (H.265)"))
    }

    @Test
    fun seriesResumeSkipsWatchedEpisodesAndPicksNextUnwatchedOrInProgress() {
        val ep1 = fakeVideo(1, "Show.S01E01.mkv", isWatched = true)
        val ep2 = fakeVideo(2, "Show.S01E02.mkv", isWatched = false, resumePositionMs = 0L)
        val ep3 = fakeVideo(3, "Show.S01E03.mkv", isWatched = false, resumePositionMs = 45_000L)

        val groupAll = SeriesGrouper.groupSeries(listOf(ep1, ep2, ep3)).first()
        // Prefers in-progress ep3 over unwatched ep2 when resuming mid-series
        assertEquals(ep3.uri, groupAll.resumeItem?.uri)

        val groupFromStart = SeriesGrouper.groupSeries(
            listOf(ep1, ep2, ep3.copy(resumePositionMs = 0L)),
        ).first()
        // Skips watched ep1 and advances cleanly to unwatched ep2
        assertEquals(ep2.uri, groupFromStart.resumeItem?.uri)

        val allWatched = SeriesGrouper.groupSeries(
            listOf(ep1, ep2.copy(isWatched = true)),
        ).first()
        assertEquals(ep1.uri, allWatched.resumeItem?.uri)
    }
}
