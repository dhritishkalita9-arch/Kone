package com.brutal.vlc.core.model

import java.util.Locale

data class SeriesEpisodeMeta(
    val normalizedKey: String,
    val displayTitle: String,
    val season: Int?,
    val episode: Int?,
    val isExplicitSeries: Boolean,
)

data class SeriesGroup(
    val seriesKey: String,
    val seriesName: String,
    val items: List<VideoItem>,
    val seasonCount: Int,
    val totalDurationMs: Long,
    val totalSizeBytes: Long,
    val latestModifiedSec: Long,
    val previewUri: String?,
    val resumeItem: VideoItem?,
    val watchedCount: Int = 0,
    val progressFraction: Float = 0f,
    val remainingDurationMs: Long = totalDurationMs,
    val isMovieCollection: Boolean = false,
)

data class MovieLibraryResult(
    val collections: List<SeriesGroup> = emptyList(),
    val standaloneMovies: List<VideoItem> = emptyList(),
)

object SeriesGrouper {

    private val leadingBracketGroupRegex = Regex("^\\s*(?:\\[[^\\]]{1,48}\\]\\s*)+")
    private val anyBracketTagRegex = Regex("\\[[^\\]]{1,64}\\]|\\{[^}]{1,64}\\}")
    private val parenYearOrTechRegex = Regex(
        "\\((?:19\\d{2}|20\\d{2}|\\d{3,4}p|10bit|8bit|bd|web[- ]?dl|bluray|dual[- ]?audio|season\\s*\\d+|seasons?\\s*\\d+[\\s\\-–]+\\d+|complete|esubs?|msubs?|hindi|english|japanese|hevc|x26[45]|av1)[^)]*\\)",
        RegexOption.IGNORE_CASE,
    )

    // Pattern A: S01E01, S01E12v2, S1 E04
    private val sxxExxRegex = Regex(
        "(?:^|[\\s.\\-_(\\[])S(\\d{1,2})\\s*[-._ ]?\\s*E(\\d{1,3})(?:v\\d+)?(?:$|[\\s.\\-_\\)\\]])",
        RegexOption.IGNORE_CASE,
    )

    // Pattern B: Season 1 Episode 04 / Season 01 - 04 / 1x04
    private val seasonEpRegex = Regex(
        "(?:^|[\\s.\\-_])(?:Season\\s*(\\d{1,2})[\\s.\\-_]*(?:Episode|Ep|E)?\\s*(\\d{1,3})|(\\d{1,2})x(\\d{1,3}))(?:v\\d+)?(?:$|[\\s.\\-_\\)\\]])",
        RegexOption.IGNORE_CASE,
    )

    // Pattern C: "Show Name - 01" or "Show Name Episode 04" or "Show Name Ep 04" (not 4-digit year / resolution)
    private val bareEpisodeRegex = Regex(
        "(?:\\s+-\\s+|\\s+(?:Episode|Ep)\\s*)(\\d{1,3})(?:v\\d+)?(?=$|[\\s.\\-_(\\[])",
        RegexOption.IGNORE_CASE,
    )

    // Pattern D: Inside a dedicated series folder, e.g. "01.mkv", "01 - Pilot.mkv", "E02.mkv"
    private val leadingFolderEpisodeRegex = Regex(
        "^\\s*(?:Episode\\s*|Ep\\.?\\s*|E)?(\\d{1,3})(?:v\\d+)?(?:$|\\s+[-–:.]|\\s+)",
        RegexOption.IGNORE_CASE,
    )

    private val folderSeasonNumberRegex = Regex(
        "(?:\\bSeason|\\bS)\\s*0?(\\d{1,2})\\b",
        RegexOption.IGNORE_CASE,
    )

    private val genericFolderNames = setOf(
        "", "0", "internal storage", "download", "downloads", "movies", "video", "videos",
        "dcim", "camera", "whatsapp video", "telegram", "telegram video", "instagram",
        "screenrecord", "screenrecords", "recordings", "edits", "kinemaster", "quick share",
    )

    // Folder season cue, e.g. "Game Of Thrones Season 3 ..." or "Loki S02 ..."
    private val folderSeasonSuffixRegex = Regex(
        "\\s*(?:[-–:]\\s*)?(?:\\(?\\s*Seasons?\\s*\\d+(?:\\s*[-–]\\s*\\d+)?\\s*\\)?|\\bS\\d{1,2}(?:\\s*[-–]\\s*S?\\d{1,2})?|\\bComplete)\\b.*$",
        RegexOption.IGNORE_CASE,
    )

    private val trailingJunkTokensRegex = Regex(
        "(?:\\s+[-–:|]+\\s*|\\s+)(?:\\d{3,4}p|4k|uhd|hdr10?|10bit|8bit|web[- ]?dl|webrip|bluray|bdrip|bd|dvd|hdrip|hdtv|hevc|x265|x264|h\\.?264|h\\.?265|av1|aac(?:\\d\\.\\d)?|ddp?(?:5\\.1|2\\.0)?|opus|dual[- ]?audio|multi[- ]?(?:audio|subs?)|esubs?|msubs?|eng[- ]?subs?|hindi|english|japanese|jhs|nf|cr|bili).*$",
        RegexOption.IGNORE_CASE,
    )

    private val cameraOrJunkPrefixRegex = Regex(
        "^(?:vid[-_ ]\\d|img[-_ ]\\d|pxl[-_ ]\\d|screen[-_ ]?\\d|screenrecord|dsc[-_ ]?\\d|ptv[-_ ]\\d|win[-_ ]\\d|km[-_ ]\\d)",
        RegexOption.IGNORE_CASE,
    )

    private val movieReleaseHintRegex = Regex(
        "(?:\\b(?:19\\d{2}|20\\d{2})\\b|bluray|bdrip|web[- ]?dl|webrip|hdrip|dvdrip|1080p|720p|2160p|4k|dual[- ]?audio|esubs?|msubs?)",
        RegexOption.IGNORE_CASE,
    )

    private val movieSequelSuffixRegex = Regex(
        "\\s+(?:part|pt\\.?|chapter|ch\\.?|vol(?:ume)?\\.?)\\s*(?:\\d+|one|two|three|four|five|six|vii?|viii|ix|x|i{1,3}|iv|v)\\s*$|\\s+(?:\\d|ii|iii|iv|vi{0,3})\\s*$",
        RegexOption.IGNORE_CASE,
    )

    private val movieYearRegex = Regex("\\b(19\\d{2}|20\\d{2})\\b")

    fun parseEpisodeMeta(
        title: String,
        fileName: String = "",
        folderName: String = "",
    ): SeriesEpisodeMeta? {
        val primaryRaw = fileName.substringBeforeLast('.').ifBlank { title.substringBeforeLast('.') }
        if (primaryRaw.isBlank()) return null

        val spaced = primaryRaw
            .replace('_', ' ')
            .replace(Regex("(?<![Hh])\\.(?!26[45]\\b|1\\b)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cameraOrJunkPrefixRegex.containsMatchIn(spaced)) return null

        val strippedLead = spaced.replace(leadingBracketGroupRegex, "").trim()

        var season: Int? = null
        var episode: Int? = null
        var explicit = false
        var cutIndex = -1

        val sxxMatch = sxxExxRegex.find(strippedLead)
        if (sxxMatch != null) {
            season = sxxMatch.groupValues[1].toIntOrNull()
            episode = sxxMatch.groupValues[2].toIntOrNull()
            explicit = true
            cutIndex = sxxMatch.range.first
        } else {
            val sepMatch = seasonEpRegex.find(strippedLead)
            if (sepMatch != null) {
                season = (sepMatch.groupValues[1].ifBlank { sepMatch.groupValues[3] }).toIntOrNull()
                episode = (sepMatch.groupValues[2].ifBlank { sepMatch.groupValues[4] }).toIntOrNull()
                explicit = true
                cutIndex = sepMatch.range.first
            } else {
                val bareMatch = bareEpisodeRegex.find(strippedLead)
                if (bareMatch != null) {
                    val epNum = bareMatch.groupValues[1].toIntOrNull()
                    if (epNum != null && epNum in 0..999) {
                        episode = epNum
                        explicit = true
                        cutIndex = bareMatch.range.first
                    }
                } else if (folderName.lowercase(Locale.US).trim() !in genericFolderNames) {
                    val folderEpMatch = leadingFolderEpisodeRegex.find(strippedLead)
                    val epNum = folderEpMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (folderEpMatch != null && epNum != null && epNum in 1..999) {
                        episode = epNum
                        explicit = true
                        cutIndex = 0
                    }
                }
            }
        }

        val rawSeriesHead = if (cutIndex >= 0) {
            strippedLead.substring(0, cutIndex)
        } else {
            strippedLead
        }

        var cleanedSeries = cleanShowName(rawSeriesHead)

        // Fallback to parent folder name if filename didn't yield a clean show title
        if (cleanedSeries.length < 2 && folderName.isNotBlank() &&
            folderName.lowercase(Locale.US).trim() !in genericFolderNames
        ) {
            cleanedSeries = cleanFolderShowName(folderName)
        }
        if (season == null && folderName.isNotBlank()) {
            season = folderSeasonNumberRegex.find(folderName)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        if (cleanedSeries.length < 2) return null
        val key = cleanedSeries.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (key.length < 2) return null

        return SeriesEpisodeMeta(
            normalizedKey = key,
            displayTitle = cleanedSeries,
            season = season,
            episode = episode,
            isExplicitSeries = explicit,
        )
    }

    private fun cleanShowName(raw: String): String {
        var name = raw
            .replace(leadingBracketGroupRegex, "")
            .replace(anyBracketTagRegex, " ")
            .replace(parenYearOrTechRegex, " ")
            .replace(trailingJunkTokensRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim()
        // Strip trailing parenthetical alternate titles only if very long or Season indicator remains
        name = name.replace(Regex("\\s*\\(\\s*Season\\s*\\d+\\s*\\)$", RegexOption.IGNORE_CASE), "")
        name = name.trim(' ', '-', '_', ':', '.', '—', '–')
        return name
    }

    private fun cleanFolderShowName(folderName: String): String {
        val cleaned = folderName
            .replace('_', ' ')
            .replace(leadingBracketGroupRegex, "")
            .replace(folderSeasonSuffixRegex, "")
            .replace(anyBracketTagRegex, " ")
            .replace(parenYearOrTechRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '_', ':', '.')
        return cleaned
    }

    fun groupSeries(
        items: List<VideoItem>,
        sortMode: LibrarySortMode = LibrarySortMode.DATE_DESC,
    ): List<SeriesGroup> {
        val buckets = LinkedHashMap<String, MutableList<Pair<VideoItem, SeriesEpisodeMeta>>>()

        for (item in items) {
            if (item.isAudioOnly) continue
            val meta = parseEpisodeMeta(
                title = item.title,
                fileName = item.fileName,
                folderName = item.folderName,
            ) ?: continue
            buckets.getOrPut(meta.normalizedKey) { ArrayList() }.add(item to meta)
        }

        val groups = ArrayList<SeriesGroup>()
        for ((key, pairs) in buckets) {
            // Strictly require >= 2 episodes so standalone movies with stray tags don't create fake 1-item series
            if (pairs.size < 2) continue

            val sortedPairs = pairs.sortedWith(
                compareBy<Pair<VideoItem, SeriesEpisodeMeta>>(
                    { it.second.season ?: 1 },
                    { it.second.episode ?: Int.MAX_VALUE },
                    { it.first.fileName.lowercase(Locale.US) },
                ),
            )
            val orderedItems = sortedPairs.map { it.first }
            val distinctSeasons = sortedPairs.mapNotNull { it.second.season }.toSet().size.coerceAtLeast(1)

            // Prefer active in-progress episode, otherwise first unwatched episode, otherwise first episode
            val inProgress = orderedItems
                .filter { !it.isWatched && it.resumePositionMs > 0L }
                .maxByOrNull { it.dateModifiedSec }
            val firstUnwatched = orderedItems.firstOrNull { !it.isWatched }
            val displayName = sortedPairs
                .map { it.second.displayTitle }
                .groupBy { it }
                .maxByOrNull { it.value.size }
                ?.key ?: sortedPairs.first().second.displayTitle

            groups.add(
                buildGroupWithProgress(
                    seriesKey = key,
                    seriesName = displayName,
                    orderedItems = orderedItems,
                    seasonCount = distinctSeasons,
                    previewItem = inProgress ?: firstUnwatched ?: orderedItems.firstOrNull(),
                    resumeItem = inProgress ?: firstUnwatched ?: orderedItems.firstOrNull(),
                    isMovieCollection = false,
                ),
            )
        }

        return when (sortMode) {
            LibrarySortMode.NAME_ASC -> groups.sortedBy { it.seriesName.lowercase(Locale.US) }
            LibrarySortMode.DATE_DESC -> groups.sortedByDescending { it.latestModifiedSec }
            LibrarySortMode.DURATION_DESC -> groups.sortedByDescending { it.totalDurationMs }
            LibrarySortMode.SIZE_DESC -> groups.sortedByDescending { it.totalSizeBytes }
            LibrarySortMode.COUNT_DESC -> groups.sortedByDescending { it.items.size }
        }
    }

    private fun buildGroupWithProgress(
        seriesKey: String,
        seriesName: String,
        orderedItems: List<VideoItem>,
        seasonCount: Int,
        previewItem: VideoItem?,
        resumeItem: VideoItem?,
        isMovieCollection: Boolean,
    ): SeriesGroup {
        var watchedCount = 0
        var progressSum = 0.0
        var remainingMs = 0L
        var totalDurMs = 0L
        for (ep in orderedItems) {
            val dur = ep.durationMs.coerceAtLeast(0L)
            totalDurMs += dur
            when {
                ep.isWatched -> {
                    watchedCount++
                    progressSum += 1.0
                }
                dur > 0L && ep.resumePositionMs > 1_500L -> {
                    val frac = (ep.resumePositionMs.toDouble() / dur.toDouble()).coerceIn(0.0, 0.98)
                    progressSum += frac
                    remainingMs += (dur - ep.resumePositionMs).coerceAtLeast(0L)
                }
                else -> remainingMs += dur
            }
        }
        val overallProgress = if (orderedItems.isEmpty()) {
            0f
        } else {
            (progressSum / orderedItems.size.toDouble()).toFloat().coerceIn(0f, 1f)
        }
        return SeriesGroup(
            seriesKey = seriesKey,
            seriesName = seriesName,
            items = orderedItems,
            seasonCount = seasonCount,
            totalDurationMs = totalDurMs,
            totalSizeBytes = orderedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) },
            latestModifiedSec = orderedItems.maxOfOrNull { it.dateModifiedSec } ?: 0L,
            previewUri = previewItem?.uri,
            resumeItem = resumeItem,
            watchedCount = watchedCount,
            progressFraction = overallProgress,
            remainingDurationMs = remainingMs,
            isMovieCollection = isMovieCollection,
        )
    }

    /**
     * Organizes non-series feature-length movies (excluding camera/WhatsApp clips) into
     * multi-movie franchise collections (e.g. Dune / Spider-Man) plus standalone movies.
     */
    fun groupMovies(
        items: List<VideoItem>,
        seriesGroups: List<SeriesGroup>,
        sortMode: LibrarySortMode = LibrarySortMode.NAME_ASC,
    ): MovieLibraryResult {
        val seriesUris = seriesGroups.flatMapTo(HashSet()) { grp -> grp.items.map { it.uri } }
        val candidates = items.filter { item ->
            if (item.isAudioOnly || item.uri in seriesUris) return@filter false
            val base = item.fileName.substringBeforeLast('.').ifBlank { item.title }
            if (cameraOrJunkPrefixRegex.containsMatchIn(base)) return@filter false
            val hasHint = movieReleaseHintRegex.containsMatchIn(base)
            item.durationMs >= 1_500_000L || (hasHint && item.durationMs >= 600_000L)
        }

        val byFranchise = LinkedHashMap<String, MutableList<Pair<VideoItem, String>>>()
        for (movie in candidates) {
            val base = movie.fileName.substringBeforeLast('.').ifBlank { movie.title }
                .replace('_', ' ')
                .replace(Regex("(?<![Hh])\\.(?!26[45]\\b|1\\b)"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val cleaned = cleanShowName(base)
            val franchiseHead = cleaned
                .replace(movieYearRegex, "")
                .replace(movieSequelSuffixRegex, "")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '-', '_', ':', '.', '—', '–')
                .ifBlank { cleaned }
            val key = franchiseHead.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
            if (key.length >= 2) {
                byFranchise.getOrPut(key) { ArrayList() }.add(movie to franchiseHead)
            }
        }

        val collections = ArrayList<SeriesGroup>()
        val standalone = ArrayList<VideoItem>()
        for ((key, pairs) in byFranchise) {
            if (pairs.size >= 2) {
                val ordered = pairs.map { it.first }.sortedWith(
                    compareBy<VideoItem>(
                        { movieYearRegex.find(it.fileName)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE },
                        { it.fileName.lowercase(Locale.US) },
                    ),
                )
                val title = pairs.first().second
                val active = ordered.firstOrNull { !it.isWatched && it.resumePositionMs > 0L }
                    ?: ordered.firstOrNull { !it.isWatched }
                    ?: ordered.first()
                collections.add(
                    buildGroupWithProgress(
                        seriesKey = "movie:$key",
                        seriesName = title,
                        orderedItems = ordered,
                        seasonCount = 1,
                        previewItem = active,
                        resumeItem = active,
                        isMovieCollection = true,
                    ),
                )
            } else {
                standalone.add(pairs.first().first)
            }
        }

        val sortedCollections = when (sortMode) {
            LibrarySortMode.NAME_ASC -> collections.sortedBy { it.seriesName.lowercase(Locale.US) }
            LibrarySortMode.DATE_DESC -> collections.sortedByDescending { it.latestModifiedSec }
            LibrarySortMode.DURATION_DESC -> collections.sortedByDescending { it.totalDurationMs }
            LibrarySortMode.SIZE_DESC -> collections.sortedByDescending { it.totalSizeBytes }
            LibrarySortMode.COUNT_DESC -> collections.sortedByDescending { it.items.size }
        }
        val sortedStandalone = when (sortMode) {
            LibrarySortMode.NAME_ASC -> standalone.sortedBy { it.title.lowercase(Locale.US) }
            LibrarySortMode.DATE_DESC -> standalone.sortedByDescending { it.dateModifiedSec }
            LibrarySortMode.DURATION_DESC -> standalone.sortedByDescending { it.durationMs }
            LibrarySortMode.SIZE_DESC -> standalone.sortedByDescending { it.sizeBytes }
            LibrarySortMode.COUNT_DESC -> standalone.sortedBy { it.title.lowercase(Locale.US) }
        }
        return MovieLibraryResult(collections = sortedCollections, standaloneMovies = sortedStandalone)
    }

    /**
     * Within a single mixed folder (e.g. Download/), splits out multi-episode series groups
     * and leaves standalone movies/clips as loose items, sorted nicely.
     */
    fun partitionFolderContents(
        folderItems: List<VideoItem>,
        sortMode: LibrarySortMode,
    ): Pair<List<SeriesGroup>, List<VideoItem>> {
        val seriesGroups = groupSeries(folderItems, sortMode).filter { it.items.size >= 2 }
        val groupedUris = seriesGroups.flatMapTo(HashSet()) { grp -> grp.items.map { it.uri } }
        val looseItems = folderItems.filter { it.uri !in groupedUris }
        return seriesGroups to looseItems
    }

    fun shortCodecTag(rawCodec: String?): String? {
        val clean = rawCodec?.trim()?.uppercase(Locale.US).orEmpty()
        if (clean.isBlank()) return null
        return when {
            "HEVC" in clean || "H.265" in clean || "H265" in clean || "X265" in clean -> "HEVC"
            "H.264" in clean || "H264" in clean || "AVC" in clean || "X264" in clean -> "H.264"
            "AV1" in clean || "AV01" in clean -> "AV1"
            "VP9" in clean -> "VP9"
            "VP8" in clean -> "VP8"
            "MPEG-4" in clean || "MP4V" in clean -> "MP4V"
            clean.length <= 8 -> clean
            else -> clean.substringBefore(' ').substringBefore('/').take(8)
        }
    }
}
