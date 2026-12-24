package com.brutal.vlc.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.brutal.vlc.BuildConfig
import com.brutal.vlc.core.database.dao.ExternalSubtitleDao
import com.brutal.vlc.core.database.entity.ExternalSubtitleEntity
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.OpenSubtitleResult
import com.brutal.vlc.core.model.SubtitleCue
import com.brutal.vlc.core.playback.SubtitleParser
import com.brutal.vlc.core.security.SecurityValidators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class LoadedSubtitle(
    val uri: Uri,
    val displayName: String,
    val language: String,
    val cues: List<SubtitleCue>,
)

class OpenSubtitlesRepository(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val externalSubtitleDao: ExternalSubtitleDao,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private val lastSearchAtMs = AtomicLong(0L)

    private val subtitleCacheDir: File by lazy {
        File(context.filesDir, "subtitles").apply { mkdirs() }
    }

    suspend fun searchSubtitles(
        query: String,
        language: String = "en",
    ): Result<List<OpenSubtitleResult>> = withContext(Dispatchers.IO) {
        val cleanQuery = SecurityValidators.sanitizeControlChars(query, maxLen = 120)
        if (cleanQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a movie or episode title to search."))
        }

        val now = System.currentTimeMillis()
        val prev = lastSearchAtMs.get()
        if (now - prev < MIN_SEARCH_INTERVAL_MS) {
            return@withContext Result.failure(
                IllegalStateException("Please wait a moment before searching again."),
            )
        }
        lastSearchAtMs.set(now)

        val apiKey = settingsRepository.settings.first().openSubtitlesApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "OpenSubtitles REST v1 requires an API key. Add your free Api-Key in Settings > Subtitles, or load local .srt/.ass/.vtt files directly.",
                ),
            )
        }

        val encodedQuery = URLEncoder.encode(cleanQuery, "UTF-8")
        val cleanLang = SecurityValidators.sanitizeControlChars(language, maxLen = 16).ifBlank { "en" }
        val encodedLang = URLEncoder.encode(cleanLang, "UTF-8")
        val url = "https://api.opensubtitles.com/api/v1/subtitles?query=$encodedQuery&languages=$encodedLang"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Api-Key", apiKey)
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.request.url.isHttps) {
                    throw IllegalStateException("Blocked insecure redirect during subtitle search.")
                }
                val bodyStr = resp.body?.byteStream()?.use {
                    readBoundedBytes(it, MAX_JSON_RESPONSE_BYTES).toString(Charsets.UTF_8)
                }.orEmpty()
                if (!resp.isSuccessful) {
                    val msg = if (resp.code == 401 || resp.code == 403) {
                        "OpenSubtitles API key rejected (HTTP ${resp.code}). Verify your key in Settings."
                    } else if (resp.code == 429) {
                        "OpenSubtitles rate limit reached. Try again shortly."
                    } else {
                        "OpenSubtitles request failed (HTTP ${resp.code})."
                    }
                    throw IllegalStateException(msg)
                }

                val json = JSONObject(bodyStr)
                val dataArr = json.optJSONArray("data") ?: return@use emptyList()
                val out = ArrayList<OpenSubtitleResult>(dataArr.length())

                for (i in 0 until dataArr.length()) {
                    val obj = dataArr.optJSONObject(i) ?: continue
                    val attrs = obj.optJSONObject("attributes") ?: continue
                    val files = attrs.optJSONArray("files") ?: continue
                    val firstFile = files.optJSONObject(0) ?: continue
                    val fileId = firstFile.optLong("file_id", -1L)
                    if (fileId <= 0L) continue

                    val fileName = firstFile.optString("file_name", "subtitle_$fileId.srt")
                    val lang = attrs.optString("language", language)
                    val downloads = attrs.optInt("download_count", 0)
                    val rating = attrs.optDouble("ratings", 0.0)
                    val hi = attrs.optBoolean("hearing_impaired", false)
                    val release = attrs.optString("release", fileName)

                    out.add(
                        OpenSubtitleResult(
                            fileId = fileId,
                            fileName = fileName,
                            language = lang,
                            downloadCount = downloads,
                            rating = rating,
                            hearingImpaired = hi,
                            releaseName = release,
                        ),
                    )
                }
                out
            }
        }
    }

    suspend fun downloadSubtitle(
        item: OpenSubtitleResult,
        mediaUri: String,
        isSecondary: Boolean,
    ): Result<LoadedSubtitle> = withContext(Dispatchers.IO) {
        val apiKey = settingsRepository.settings.first().openSubtitlesApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("OpenSubtitles Api-Key is required in Settings."),
            )
        }

        runCatching {
            if (item.fileId <= 0L) {
                throw IllegalArgumentException("Invalid subtitle file ID.")
            }
            val payload = JSONObject().put("file_id", item.fileId).toString()
            val req = Request.Builder()
                .url("https://api.opensubtitles.com/api/v1/download")
                .header("User-Agent", userAgent)
                .header("Api-Key", apiKey)
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val downloadLink = client.newCall(req).execute().use { resp ->
                if (!resp.request.url.isHttps) {
                    throw IllegalStateException("Blocked insecure redirect during subtitle download.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download link failed (HTTP ${resp.code}).")
                }
                val jsonBody = resp.body?.byteStream()?.use {
                    readBoundedBytes(it, MAX_JSON_RESPONSE_BYTES).toString(Charsets.UTF_8)
                }.orEmpty()
                val json = JSONObject(jsonBody)
                val link = json.optString("link").trim()
                if (!SecurityValidators.isHttpsUrl(link)) {
                    throw IllegalStateException("Blocked non-HTTPS subtitle download URL.")
                }
                link
            }

            val rawBytes = client.newCall(Request.Builder().url(downloadLink).get().build()).execute().use { resp ->
                if (!resp.request.url.isHttps) {
                    throw IllegalStateException("Blocked insecure redirect while downloading subtitle file.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Subtitle file download failed (HTTP ${resp.code}).")
                }
                val body = resp.body ?: throw IllegalStateException("Empty subtitle body.")
                if (body.contentLength() > MAX_SUBTITLE_BYTES) {
                    throw IllegalStateException("Subtitle file exceeds the 5 MB safety limit.")
                }
                body.byteStream().use { readBoundedBytes(it, MAX_SUBTITLE_BYTES) }
            }

            val sanitized = item.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(120)
                .ifBlank { "subtitle_${item.fileId}.srt" }
            val targetFile = File(subtitleCacheDir, "${item.fileId}_$sanitized")
            if (!SecurityValidators.isPathInsideDirectory(targetFile.canonicalPath, subtitleCacheDir.canonicalPath)) {
                throw SecurityException("Blocked invalid subtitle cache path.")
            }
            targetFile.writeBytes(rawBytes)

            val ext = targetFile.extension.ifBlank { "srt" }
            val text = rawBytes.toString(Charsets.UTF_8)
            val cues = SubtitleParser.parse(text, ext)
            val localUri = Uri.fromFile(targetFile)

            externalSubtitleDao.deleteSlot(mediaUri, isSecondary)
            externalSubtitleDao.upsert(
                ExternalSubtitleEntity(
                    mediaUri = mediaUri,
                    subUri = localUri.toString(),
                    displayName = item.fileName,
                    language = item.language,
                    isSecondary = isSecondary,
                ),
            )

            LoadedSubtitle(
                uri = localUri,
                displayName = item.fileName,
                language = item.language,
                cues = cues,
            )
        }
    }

    suspend fun loadSubtitleFromUri(
        subUri: Uri,
        mediaUri: String,
        isSecondary: Boolean,
        language: String = "local",
    ): Result<LoadedSubtitle> = withContext(Dispatchers.IO) {
        runCatching {
            val rawText = readSubtitleTextSafely(subUri)

            val displayName = resolveDisplayName(subUri)
            val ext = displayName.substringAfterLast('.', "srt")
            val cues = SubtitleParser.parse(rawText, ext)

            externalSubtitleDao.deleteSlot(mediaUri, isSecondary)
            externalSubtitleDao.upsert(
                ExternalSubtitleEntity(
                    mediaUri = mediaUri,
                    subUri = subUri.toString(),
                    displayName = displayName,
                    language = language,
                    isSecondary = isSecondary,
                ),
            )

            LoadedSubtitle(
                uri = subUri,
                displayName = displayName,
                language = language,
                cues = cues,
            )
        }
    }

    suspend fun restoreSavedSubtitles(mediaUri: String): Pair<LoadedSubtitle?, LoadedSubtitle?> =
        withContext(Dispatchers.IO) {
            val saved = externalSubtitleDao.getForMedia(mediaUri)
            val primaryEntity = saved.firstOrNull { !it.isSecondary }
            val secondaryEntity = saved.firstOrNull { it.isSecondary }
            val primary = primaryEntity?.let { loadSavedEntity(it) }
            val secondary = secondaryEntity?.let { loadSavedEntity(it) }
            primary to secondary
        }

    private fun loadSavedEntity(entity: ExternalSubtitleEntity): LoadedSubtitle? {
        return runCatching {
            val uri = Uri.parse(entity.subUri)
            val text = readSubtitleTextSafely(uri)
            val ext = entity.displayName.substringAfterLast('.', "srt")
            LoadedSubtitle(
                uri = uri,
                displayName = entity.displayName,
                language = entity.language,
                cues = SubtitleParser.parse(text, ext),
            )
        }.getOrNull()
    }

    private fun readSubtitleTextSafely(uri: Uri): String {
        return when (uri.scheme?.lowercase()) {
            "file", null -> {
                val rawPath = uri.path ?: uri.toString()
                val file = File(rawPath)
                val canonical = file.canonicalPath
                val allowedCache = subtitleCacheDir.canonicalPath
                val privateDirs = listOfNotNull(
                    context.filesDir.canonicalPath,
                    context.cacheDir.canonicalPath,
                    context.dataDir.canonicalPath,
                )
                val isInsideSubCache = SecurityValidators.isPathInsideDirectory(canonical, allowedCache)
                if (!isInsideSubCache && SecurityValidators.isPrivateAppPath(canonical, context.packageName, privateDirs)) {
                    throw SecurityException("Blocked subtitle read from private app storage.")
                }
                if (file.length() > MAX_SUBTITLE_BYTES) {
                    throw IllegalStateException("Subtitle file exceeds the 5 MB safety limit.")
                }
                file.inputStream().use { readBoundedBytes(it, MAX_SUBTITLE_BYTES).toString(Charsets.UTF_8) }
            }
            "content" -> {
                if (uri.authority.equals("${context.packageName}.provider", ignoreCase = true)) {
                    throw SecurityException("Blocked subtitle read from internal FileProvider.")
                }
                context.contentResolver.openInputStream(uri)?.use {
                    readBoundedBytes(it, MAX_SUBTITLE_BYTES).toString(Charsets.UTF_8)
                } ?: throw IllegalStateException("Unable to read selected subtitle file.")
            }
            else -> throw SecurityException("Unsupported subtitle URI scheme.")
        }
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("Response exceeded the safety size limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private val userAgent: String = "Kone-Android/${BuildConfig.VERSION_NAME}"

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "subtitle.srt" } ?: "subtitle.srt"
    }

    companion object {
        private const val MIN_SEARCH_INTERVAL_MS = 1_500L
        private const val MAX_JSON_RESPONSE_BYTES = 2L * 1024L * 1024L
        private const val MAX_SUBTITLE_BYTES = 5L * 1024L * 1024L
    }
}
