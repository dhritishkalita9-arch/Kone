package com.brutal.vlc.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.brutal.vlc.core.database.dao.ExternalSubtitleDao
import com.brutal.vlc.core.database.entity.ExternalSubtitleEntity
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.model.OpenSubtitleResult
import com.brutal.vlc.core.model.SubtitleCue
import com.brutal.vlc.core.playback.SubtitleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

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
        .build()

    private val subtitleCacheDir: File by lazy {
        File(context.filesDir, "subtitles").apply { mkdirs() }
    }

    suspend fun searchSubtitles(
        query: String,
        language: String = "en",
    ): Result<List<OpenSubtitleResult>> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a movie or episode title to search."))
        }

        val apiKey = settingsRepository.settings.first().openSubtitlesApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "OpenSubtitles REST v1 requires an API key. Add your free Api-Key in Settings > Subtitles, or load local .srt/.ass/.vtt files directly.",
                ),
            )
        }

        val encodedQuery = URLEncoder.encode(cleanQuery, "UTF-8")
        val encodedLang = URLEncoder.encode(language.ifBlank { "en" }, "UTF-8")
        val url = "https://api.opensubtitles.com/api/v1/subtitles?query=$encodedQuery&languages=$encodedLang"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "VLSub v0.9")
            .header("Api-Key", apiKey)
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = if (resp.code == 401 || resp.code == 403) {
                        "OpenSubtitles API key rejected (HTTP ${resp.code}). Verify your key in Settings."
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
            val payload = JSONObject().put("file_id", item.fileId).toString()
            val req = Request.Builder()
                .url("https://api.opensubtitles.com/api/v1/download")
                .header("User-Agent", "VLSub v0.9")
                .header("Api-Key", apiKey)
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val downloadLink = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download link failed (HTTP ${resp.code}).")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("link").takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("OpenSubtitles returned an empty download link.")
            }

            val rawBytes = client.newCall(Request.Builder().url(downloadLink).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Subtitle file download failed (HTTP ${resp.code}).")
                }
                resp.body?.bytes() ?: throw IllegalStateException("Empty subtitle body.")
            }

            val sanitized = item.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(subtitleCacheDir, "${item.fileId}_$sanitized")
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
            val rawText = when (subUri.scheme?.lowercase()) {
                "file", null -> File(subUri.path ?: subUri.toString()).readText(Charsets.UTF_8)
                else -> context.contentResolver.openInputStream(subUri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: throw IllegalStateException("Unable to read selected subtitle file.")
            }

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
            val text = when (uri.scheme?.lowercase()) {
                "file", null -> File(uri.path ?: uri.toString()).readText(Charsets.UTF_8)
                else -> context.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().toString(Charsets.UTF_8)
                } ?: return null
            }
            val ext = entity.displayName.substringAfterLast('.', "srt")
            LoadedSubtitle(
                uri = uri,
                displayName = entity.displayName,
                language = entity.language,
                cues = SubtitleParser.parse(text, ext),
            )
        }.getOrNull()
    }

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
}
