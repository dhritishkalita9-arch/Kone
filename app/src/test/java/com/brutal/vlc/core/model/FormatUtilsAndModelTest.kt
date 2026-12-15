package com.brutal.vlc.core.model

import com.brutal.vlc.core.data.NetworkRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatUtilsAndModelTest {

    @Test
    fun `formatDuration renders mm_ss under 1h and h_mm_ss at 1h plus`() {
        assertEquals("00:00", FormatUtils.formatDuration(-500L))
        assertEquals("05:09", FormatUtils.formatDuration(309_000L))
        assertEquals("1:02:03", FormatUtils.formatDuration(3_723_000L))
    }

    @Test
    fun `formatSignedDelta and formatSignedMillis format signs accurately`() {
        assertEquals("+15s", FormatUtils.formatSignedDelta(15_400L))
        assertEquals("-10s", FormatUtils.formatSignedDelta(-10_000L))
        assertEquals("+250ms", FormatUtils.formatSignedMillis(250L))
        assertEquals("-50ms", FormatUtils.formatSignedMillis(-50L))
        assertEquals("0ms", FormatUtils.formatSignedMillis(0L))
    }

    @Test
    fun `formatSpeed and formatFileSize format expected Neo-Brutalist strings`() {
        assertEquals("1.50x", FormatUtils.formatSpeed(1.5f))
        assertEquals("2.00x", FormatUtils.formatSpeed(2.0f))
        assertEquals("512B", FormatUtils.formatFileSize(512L))
        assertEquals("12KB", FormatUtils.formatFileSize(12_288L))
        assertEquals("2.5MB", FormatUtils.formatFileSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("1.50GB", FormatUtils.formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `video item badges and decoder or aspect mappings preserve parity`() {
        val uhd = VideoItem(
            id = 1L,
            uri = "content://video/1",
            path = "/Movies/demo.mkv",
            title = "Demo",
            fileName = "demo.mkv",
            folderPath = "/Movies",
            folderName = "Movies",
            durationMs = 120_000L,
            sizeBytes = 10_000L,
            dateModifiedSec = 100L,
            width = 3840,
            height = 2160,
            mimeType = "video/x-matroska",
            extension = ".mkv",
        )
        assertEquals("4K", uhd.resolutionBadge)
        assertEquals("MKV", uhd.containerBadge)
        assertNull(uhd.copy(width = 0, height = 0).resolutionBadge)

        assertEquals(DecoderMode.SW, DecoderMode.fromCode("sw"))
        assertEquals(DecoderMode.HW_PLUS, DecoderMode.fromCode("unknown"))
        assertEquals(AspectMode.CROP_16_9, AspectMode.fromCode("16:9"))
        assertEquals(NetworkProtocol.SMB, NetworkProtocol.fromScheme("SMB"))
    }

    @Test
    fun `vlc media extensions parity includes full video audio sub and playlist sets`() {
        assertEquals(62, MediaExtensions.VIDEO.size)
        assertEquals(53, MediaExtensions.AUDIO.size)
        assertEquals(24, MediaExtensions.SUBTITLES.size)
        assertEquals(6, MediaExtensions.PLAYLISTS.size)
        assertTrue(".mkv" in MediaExtensions.VIDEO)
        assertTrue(".flac" in MediaExtensions.AUDIO)
        assertTrue(".ass" in MediaExtensions.SUBTITLES)
        assertTrue(".m3u" in MediaExtensions.PLAYLISTS)
    }

    @Test
    fun `continue watching progress clamps safely between zero and one`() {
        val cw = ContinueWatchingItem(
            uri = "file:///a.mp4",
            title = "A",
            folderPath = "/",
            positionMs = 60_000L,
            durationMs = 120_000L,
            lastPlayedAtMs = 1L,
            resolutionTag = "1080P",
            codecTag = "HEVC",
            isNetwork = false,
        )
        assertEquals(0.5f, cw.progressFraction, 0.001f)
        assertEquals(1.0f, cw.copy(positionMs = 200_000L).progressFraction, 0.001f)
        assertEquals(0.0f, cw.copy(durationMs = 0L).progressFraction, 0.001f)
    }

    @Test
    fun `network url builder encodes credentials and omits default port`() {
        val smbUrl = NetworkRepository.buildServerUrl(
            protocol = NetworkProtocol.SMB,
            host = "192.168.1.50",
            port = 445,
            path = "Anime/2026",
            username = "media user",
            password = "p@ss",
        )
        assertEquals("smb://media+user:p%40ss@192.168.1.50/Anime/2026", smbUrl)

        val customSftp = NetworkRepository.buildServerUrl(
            protocol = NetworkProtocol.SFTP,
            host = "nas.local",
            port = 2222,
            path = "/mnt/media",
            username = "root",
            password = "",
        )
        assertEquals("sftp://root@nas.local:2222/mnt/media", customSftp)
    }
}
