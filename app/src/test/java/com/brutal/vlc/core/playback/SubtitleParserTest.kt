package com.brutal.vlc.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun `parses multiline SRT and strips HTML tags cleanly`() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,250
            <i>First line</i>
            Second line

            2
            00:00:06.000 --> 00:00:08.500
            <b>Action!</b>
        """.trimIndent()

        val cues = SubtitleParser.parse(srt, "srt")
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(4_250L, cues[0].endMs)
        assertEquals("First line\nSecond line", cues[0].text)
        assertEquals("Action!", cues[1].text)
    }

    @Test
    fun `parses WebVTT short timestamps and skips WEBVTT notes`() {
        val vtt = """
            WEBVTT

            NOTE
            This comment block should be skipped

            00:12.250 --> 00:15.500
            Hello WebVTT
        """.trimIndent()

        val cues = SubtitleParser.parse(vtt, "vtt")
        assertEquals(1, cues.size)
        assertEquals(12_250L, cues[0].startMs)
        assertEquals(15_500L, cues[0].endMs)
        assertEquals("Hello WebVTT", cues[0].text)
    }

    @Test
    fun `parses ASS dialogue events strips override tags and converts linebreaks`() {
        val ass = """
            [Script Info]
            Title: Test ASS

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:01:02.50,0:01:05.75,Default,,0,0,0,,{\an8\pos(320,40)}Top\NLine
        """.trimIndent()

        val cues = SubtitleParser.parse(ass, "ass")
        assertEquals(1, cues.size)
        assertEquals(62_500L, cues[0].startMs)
        assertEquals(65_750L, cues[0].endMs)
        assertEquals("Top\nLine", cues[0].text)
    }

    @Test
    fun `findActiveText handles positive and negative millisecond sync delays`() {
        val cues = SubtitleParser.parse(
            """
            1
            00:00:10,000 --> 00:00:12,000
            Delayed cue
            """.trimIndent(),
            "srt",
        )

        // No delay -> active at 10.5s
        assertEquals("Delayed cue", SubtitleParser.findActiveText(cues, 10_500L, delayMs = 0L))
        assertNull(SubtitleParser.findActiveText(cues, 9_900L, delayMs = 0L))

        // Positive +1000ms delay -> subtitle waits until 11.0s
        assertNull(SubtitleParser.findActiveText(cues, 10_500L, delayMs = 1_000L))
        assertEquals("Delayed cue", SubtitleParser.findActiveText(cues, 11_500L, delayMs = 1_000L))

        // Negative -500ms delay -> subtitle appears earlier at 9.5s
        assertEquals("Delayed cue", SubtitleParser.findActiveText(cues, 9_600L, delayMs = -500L))
    }
}
