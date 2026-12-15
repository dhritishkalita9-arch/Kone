package com.brutal.vlc.core.playback

import com.brutal.vlc.core.model.SubtitleCue

/**
 * Pure Kotlin parser supporting SRT, WebVTT (.vtt), and ASS/SSA (.ass/.ssa) subtitle files.
 * Provides fast binary-search cue lookup for live drag, ms sync offsets, and dual subtitles.
 */
object SubtitleParser {

    private val assTagRegex = Regex("""\{[^}]*\}""")
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val srtTimeRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""",
    )
    private val vttShortTimeRegex = Regex(
        """(\d{2}):(\d{2})\.(\d{1,3})\s*-->\s*(\d{2}):(\d{2})\.(\d{1,3})""",
    )

    fun parse(content: String, extensionHint: String = "srt"): List<SubtitleCue> {
        if (content.isBlank()) return emptyList()
        val normalized = content.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n')
        val hint = extensionHint.lowercase().removePrefix(".")
        val cues = when {
            hint == "ass" || hint == "ssa" || normalized.contains("[Events]", ignoreCase = true) -> {
                parseAss(normalized)
            }
            hint == "vtt" || normalized.trimStart().startsWith("WEBVTT", ignoreCase = true) -> {
                parseSrtOrVtt(normalized)
            }
            else -> parseSrtOrVtt(normalized)
        }
        return cues.sortedBy { it.startMs }
    }

    fun findActiveText(
        cues: List<SubtitleCue>,
        mediaPositionMs: Long,
        delayMs: Long = 0L,
    ): String? {
        if (cues.isEmpty()) return null
        // Positive delay means subtitles appear later, so query earlier timestamp in cue table
        val targetMs = mediaPositionMs - delayMs
        if (targetMs < 0L) return null

        // Binary search last cue with startMs <= targetMs, then scan nearby overlapping cues
        var low = 0
        var high = cues.lastIndex
        var anchor = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= targetMs) {
                anchor = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (anchor < 0) return null

        val activeLines = ArrayList<String>(2)
        // Walk backwards slightly to catch multi-line overlapping cues starting earlier
        var i = anchor
        var scanned = 0
        while (i >= 0 && scanned < 12) {
            val cue = cues[i]
            if (targetMs in cue.startMs..cue.endMs) {
                activeLines.add(0, cue.text)
            } else if (cue.endMs < targetMs - 15_000L) {
                break
            }
            i--
            scanned++
        }
        return if (activeLines.isEmpty()) null else activeLines.joinToString("\n")
    }

    private fun parseSrtOrVtt(input: String): List<SubtitleCue> {
        val result = ArrayList<SubtitleCue>(128)
        val blocks = input.split(Regex("\n\\s*\n"))
        for (rawBlock in blocks) {
            val lines = rawBlock.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            if (lines.first().startsWith("WEBVTT", ignoreCase = true) ||
                lines.first().startsWith("NOTE", ignoreCase = true) ||
                lines.first().startsWith("STYLE", ignoreCase = true)
            ) {
                continue
            }

            var timeLineIdx = -1
            var startMs = -1L
            var endMs = -1L

            for (idx in lines.indices.take(3)) {
                val line = lines[idx]
                val fullMatch = srtTimeRegex.find(line)
                if (fullMatch != null) {
                    val g = fullMatch.groupValues
                    startMs = hmsToMs(g[1].toLong(), g[2].toLong(), g[3].toLong(), normalizeMillis(g[4]))
                    endMs = hmsToMs(g[5].toLong(), g[6].toLong(), g[7].toLong(), normalizeMillis(g[8]))
                    timeLineIdx = idx
                    break
                }
                val shortMatch = vttShortTimeRegex.find(line)
                if (shortMatch != null) {
                    val g = shortMatch.groupValues
                    startMs = hmsToMs(0L, g[1].toLong(), g[2].toLong(), normalizeMillis(g[3]))
                    endMs = hmsToMs(0L, g[4].toLong(), g[5].toLong(), normalizeMillis(g[6]))
                    timeLineIdx = idx
                    break
                }
            }

            if (timeLineIdx < 0 || startMs < 0L || endMs < startMs) continue
            val textLines = lines.drop(timeLineIdx + 1)
            if (textLines.isEmpty()) continue
            val cleanText = textLines.joinToString("\n")
                .replace(htmlTagRegex, "")
                .trim()
            if (cleanText.isNotEmpty()) {
                result.add(SubtitleCue(startMs = startMs, endMs = endMs, text = cleanText))
            }
        }
        return result
    }

    private fun parseAss(input: String): List<SubtitleCue> {
        val result = ArrayList<SubtitleCue>(128)
        var inEvents = false
        var startCol = 1
        var endCol = 2
        var textCol = 9
        var columnCount = 10

        for (rawLine in input.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(":").split(",").map { it.trim().lowercase() }
                columnCount = cols.size.coerceAtLeast(4)
                cols.indexOf("start").takeIf { it >= 0 }?.let { startCol = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endCol = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
                continue
            }

            if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(":").trimStart()
                val parts = payload.split(",", limit = columnCount)
                if (parts.size <= maxOf(startCol, endCol, textCol)) continue

                val startMs = parseAssTimestamp(parts[startCol].trim()) ?: continue
                val endMs = parseAssTimestamp(parts[endCol].trim()) ?: continue
                if (endMs < startMs) continue

                val rawText = parts[textCol]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                    .replace(assTagRegex, "")
                    .trim()
                if (rawText.isNotEmpty()) {
                    result.add(SubtitleCue(startMs = startMs, endMs = endMs, text = rawText))
                }
            }
        }
        return result
    }

    private fun parseAssTimestamp(ts: String): Long? {
        val segs = ts.split(':')
        if (segs.size != 3) return null
        val hours = segs[0].toLongOrNull() ?: return null
        val mins = segs[1].toLongOrNull() ?: return null
        val secParts = segs[2].split('.')
        val secs = secParts.getOrNull(0)?.toLongOrNull() ?: return null
        val csStr = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2) ?: "00"
        val ms = (csStr.toLongOrNull() ?: 0L) * 10L
        return hmsToMs(hours, mins, secs, ms)
    }

    private fun normalizeMillis(raw: String): Long {
        return raw.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
    }

    private fun hmsToMs(h: Long, m: Long, s: Long, ms: Long): Long {
        return (h * 3_600_000L) + (m * 60_000L) + (s * 1_000L) + ms
    }
}
