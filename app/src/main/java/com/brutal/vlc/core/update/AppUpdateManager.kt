package com.brutal.vlc.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.brutal.vlc.BuildConfig
import com.brutal.vlc.core.datastore.SettingsRepository
import com.brutal.vlc.core.security.SecurityValidators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String = "",
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

data class UpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?,
    val releasePageUrl: String,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : UpdateCheckState
    data class Available(val info: UpdateInfo) : UpdateCheckState
    data class Downloading(
        val info: UpdateInfo,
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : UpdateCheckState

    data class PermissionRequired(val info: UpdateInfo, val apkFile: File) : UpdateCheckState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateCheckState
    data class Error(val message: String, val info: UpdateInfo? = null) : UpdateCheckState
}

/**
 * Pure JVM parser & semver helper for GitHub Releases JSON payloads.
 */
object AppUpdateParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val versionPrefixRegex = Regex("^[vV]+")
    private val sha256Regex = Regex("""(?i)sha-?256\s*[:*` ]+\s*([0-9a-f]{64})\b""")

    fun normalizeVersion(raw: String): String {
        return raw.trim()
            .replace(versionPrefixRegex, "")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
    }

    private fun parseNumericParts(raw: String): List<Int>? {
        val normalized = normalizeVersion(raw)
        if (normalized.isEmpty()) return null
        val tokens = normalized.split('.')
        val parts = tokens.map { token ->
            token.toIntOrNull() ?: return null
        }
        return parts
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(remoteTag) ?: return false
        val localParts = parseNumericParts(currentVersion) ?: return false
        val maxLen = maxOf(remoteParts.size, localParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val l = localParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    fun extractSha256(releaseBody: String?): String? {
        if (releaseBody.isNullOrBlank()) return null
        return sha256Regex.find(releaseBody)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
    }

    fun selectApkAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) &&
                SecurityValidators.isAllowedUpdateUrl(it.browserDownloadUrl)
        }
        if (apks.isEmpty()) return null
        return apks.firstOrNull { it.name.equals("app-release.apk", ignoreCase = true) }
            ?: apks.firstOrNull { it.name.contains("arm64", ignoreCase = true) }
            ?: apks.first()
    }

    fun parseLatestRelease(jsonText: String, currentVersion: String): UpdateInfo? {
        val release = runCatching { json.decodeFromString<GitHubReleaseDto>(jsonText) }.getOrNull()
            ?: return null
        if (release.draft || release.prerelease) return null
        if (!isNewerVersion(release.tagName, currentVersion)) return null
        val asset = selectApkAsset(release.assets) ?: return null
        val normalized = normalizeVersion(release.tagName)
        return UpdateInfo(
            tagName = release.tagName.trim(),
            versionName = normalized,
            title = release.name.ifBlank { "Kone ${release.tagName}" },
            releaseNotes = release.body.trim(),
            apkUrl = asset.browserDownloadUrl.trim(),
            apkFileName = asset.name.trim(),
            apkSizeBytes = asset.size.coerceAtLeast(0L),
            expectedSha256 = extractSha256(release.body),
            releasePageUrl = release.htmlUrl.trim(),
        )
    }
}

/**
 * Checks GitHub Releases for newer Kone APKs, downloads with SHA-256 verification,
 * and hands off installation to Android's package installer via FileProvider.
 */
class AppUpdateManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private var lastAutoCheckMs: Long = 0L
    private var lastManualCheckMs: Long = 0L

    private val updatesDir: File by lazy {
        File(context.cacheDir, "updates").apply { mkdirs() }
    }

    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    private var activeCheckJob: Job? = null
    private var activeDownloadJob: Job? = null

    fun checkForUpdates(manual: Boolean) {
        if (activeDownloadJob?.isActive == true) return
        if (activeCheckJob?.isActive == true) return

        val now = System.currentTimeMillis()
        if (!manual && now - lastAutoCheckMs < AUTO_CHECK_COOLDOWN_MS) return
        if (manual && now - lastManualCheckMs < MANUAL_CHECK_COOLDOWN_MS) return
        if (manual) lastManualCheckMs = now else lastAutoCheckMs = now

        activeCheckJob = scope.launch {
            if (manual) {
                _state.value = UpdateCheckState.Checking
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(LATEST_RELEASE_URL)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "Kone-Android/${BuildConfig.VERSION_NAME}")
                        .build()
                    httpClient.newCall(req).execute().use { response ->
                        if (!response.request.url.isHttps ||
                            !SecurityValidators.isAllowedUpdateHost(response.request.url.host)
                        ) {
                            error("Blocked unexpected update server redirect.")
                        }
                        if (!response.isSuccessful) {
                            error("GitHub returned HTTP ${response.code}")
                        }
                        val respBody = response.body ?: error("Empty release response")
                        if (respBody.contentLength() > MAX_RELEASE_JSON_BYTES) {
                            error("Release metadata exceeded safety limit.")
                        }
                        val body = respBody.byteStream().use { inp ->
                            val buf = ByteArray(8 * 1024)
                            val out = java.io.ByteArrayOutputStream()
                            var total = 0L
                            while (true) {
                                val r = inp.read(buf)
                                if (r == -1) break
                                total += r
                                if (total > MAX_RELEASE_JSON_BYTES) error("Release metadata exceeded safety limit.")
                                out.write(buf, 0, r)
                            }
                            out.toByteArray().toString(Charsets.UTF_8)
                        }
                        AppUpdateParser.parseLatestRelease(body, BuildConfig.VERSION_NAME)
                    }
                }
            }

            result.onSuccess { info ->
                if (info == null) {
                    if (manual) {
                        _state.value = UpdateCheckState.UpToDate(
                            currentVersion = BuildConfig.VERSION_NAME,
                            checkedAtMs = System.currentTimeMillis(),
                        )
                    }
                } else {
                    val skipped = settingsRepository.settings.first().skippedUpdateTag
                    if (!manual && skipped.equals(info.tagName, ignoreCase = true)) {
                        _state.value = UpdateCheckState.Idle
                    } else {
                        _state.value = UpdateCheckState.Available(info)
                    }
                }
            }.onFailure { err ->
                if (manual) {
                    _state.value = UpdateCheckState.Error(
                        message = err.message ?: "Could not reach GitHub Releases.",
                        info = null,
                    )
                }
            }
        }
    }

    fun downloadUpdate(info: UpdateInfo, launchContext: Context) {
        if (activeDownloadJob?.isActive == true) return
        if (!SecurityValidators.isAllowedUpdateUrl(info.apkUrl)) {
            _state.value = UpdateCheckState.Error("Blocked untrusted or insecure download URL.", info)
            return
        }

        activeDownloadJob = scope.launch {
            _state.value = UpdateCheckState.Downloading(
                info = info,
                progress = 0f,
                bytesRead = 0L,
                totalBytes = info.apkSizeBytes,
            )

            val downloadResult = withContext(Dispatchers.IO) {
                var targetFile: File? = null
                runCatching {
                    // Clean up stale cached APK downloads before writing the new one
                    updatesDir.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.endsWith(".apk", ignoreCase = true)) {
                            f.delete()
                        }
                    }

                    val safeName = info.apkFileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .ifBlank { "kone-${info.versionName}.apk" }
                    val file = File(updatesDir, safeName)
                    if (!SecurityValidators.isPathInsideDirectory(file.canonicalPath, updatesDir.canonicalPath)) {
                        throw SecurityException("Invalid update file path.")
                    }
                    targetFile = file

                    val req = Request.Builder()
                        .url(info.apkUrl)
                        .header("User-Agent", "Kone-Android/${BuildConfig.VERSION_NAME}")
                        .build()

                    val digest = MessageDigest.getInstance("SHA-256")
                    httpClient.newCall(req).execute().use { response ->
                        if (!response.request.url.isHttps ||
                            !SecurityValidators.isAllowedUpdateHost(response.request.url.host)
                        ) {
                            error("Blocked unexpected APK redirect.")
                        }
                        if (!response.isSuccessful) {
                            error("Download failed (HTTP ${response.code})")
                        }
                        val body = response.body ?: error("Empty download response")
                        val declaredLength = body.contentLength()
                        if (declaredLength > MAX_APK_SIZE_BYTES) {
                            error("Update APK exceeds the 150 MB safety limit.")
                        }
                        val total = declaredLength.takeIf { it > 0L } ?: info.apkSizeBytes
                        var bytesRead = 0L
                        var lastUiUpdateMs = 0L
                        val buffer = ByteArray(16 * 1024)

                        body.byteStream().use { input ->
                            FileOutputStream(file).use { output ->
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count == -1) break
                                    bytesRead += count
                                    if (bytesRead > MAX_APK_SIZE_BYTES) {
                                        error("Update APK exceeds the 150 MB safety limit.")
                                    }
                                    output.write(buffer, 0, count)
                                    digest.update(buffer, 0, count)

                                    val now = System.currentTimeMillis()
                                    if (now - lastUiUpdateMs >= 120L || (total > 0L && bytesRead >= total)) {
                                        lastUiUpdateMs = now
                                        val frac = if (total > 0L) {
                                            (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                        } else {
                                            0f
                                        }
                                        _state.value = UpdateCheckState.Downloading(
                                            info = info,
                                            progress = frac,
                                            bytesRead = bytesRead,
                                            totalBytes = total,
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }
                    }

                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    val expected = info.expectedSha256
                    if (expected != null && !actualSha.equals(expected, ignoreCase = true)) {
                        error("Checksum mismatch. Download deleted for safety.")
                    }

                    verifyDownloadedApk(file)
                    file
                }.onFailure {
                    runCatching { targetFile?.delete() }
                }
            }

            downloadResult.onSuccess { apkFile ->
                if (canInstallPackages()) {
                    _state.value = UpdateCheckState.ReadyToInstall(info, apkFile)
                    launchPackageInstaller(launchContext, apkFile)
                } else {
                    _state.value = UpdateCheckState.PermissionRequired(info, apkFile)
                }
            }.onFailure { err ->
                if (err is CancellationException) {
                    _state.value = UpdateCheckState.Available(info)
                } else {
                    _state.value = UpdateCheckState.Error(
                        message = err.message ?: "Download failed.",
                        info = info,
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        val current = _state.value
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        if (current is UpdateCheckState.Downloading) {
            _state.value = UpdateCheckState.Available(current.info)
        }
    }

    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun refreshInstallPermissionState() {
        val current = _state.value
        if (current is UpdateCheckState.PermissionRequired && canInstallPackages()) {
            _state.value = UpdateCheckState.ReadyToInstall(current.info, current.apkFile)
        }
    }

    fun openUnknownSourcesSettings(launchContext: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { launchContext.startActivity(intent) }
    }

    fun triggerInstall(launchContext: Context) {
        val current = _state.value
        val (info, file) = when (current) {
            is UpdateCheckState.ReadyToInstall -> current.info to current.apkFile
            is UpdateCheckState.PermissionRequired -> current.info to current.apkFile
            else -> return
        }
        if (!file.exists()) {
            _state.value = UpdateCheckState.Available(info)
            return
        }
        if (!canInstallPackages()) {
            _state.value = UpdateCheckState.PermissionRequired(info, file)
            openUnknownSourcesSettings(launchContext)
            return
        }
        _state.value = UpdateCheckState.ReadyToInstall(info, file)
        launchPackageInstaller(launchContext, file)
    }

    private fun launchPackageInstaller(launchContext: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            launchContext.startActivity(installIntent)
        }.onFailure { err ->
            val currentInfo = when (val s = _state.value) {
                is UpdateCheckState.ReadyToInstall -> s.info
                is UpdateCheckState.PermissionRequired -> s.info
                else -> null
            }
            _state.value = UpdateCheckState.Error(
                message = err.message ?: "Could not open Android installer.",
                info = currentInfo,
            )
        }
    }

    fun skipUpdate(tagName: String) {
        scope.launch {
            settingsRepository.setSkippedUpdateTag(tagName)
            _state.value = UpdateCheckState.Idle
        }
    }

    fun dismissDialog() {
        if (activeDownloadJob?.isActive == true) {
            cancelDownload()
            return
        }
        _state.value = UpdateCheckState.Idle
    }

    private fun verifyDownloadedApk(apkFile: File) {
        val pm = context.packageManager
        val sigFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(sigFlags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, sigFlags)
        } ?: error("Downloaded file is not a valid Android APK.")

        if (archiveInfo.packageName != context.packageName) {
            error("Update package ID mismatch. Download deleted for safety.")
        }

        val installedInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(sigFlags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, sigFlags)
        }

        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        val installedCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installedInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            installedInfo.versionCode.toLong()
        }
        if (archiveCode < installedCode) {
            error("Blocked update downgrade attempt. Download deleted for safety.")
        }

        val installedDigests = extractSignerSha256Set(installedInfo)
        val archiveDigests = extractSignerSha256Set(archiveInfo)
        if (installedDigests.isEmpty() || archiveDigests.isEmpty() || installedDigests.intersect(archiveDigests).isEmpty()) {
            error("Update signature does not match installed app. Download deleted for safety.")
        }
    }

    private fun extractSignerSha256Set(pkgInfo: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = pkgInfo.signingInfo ?: return emptySet()
            buildList {
                signing.apkContentsSigners?.forEach { add(it.toByteArray()) }
                signing.signingCertificateHistory?.forEach { add(it.toByteArray()) }
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.map { it.toByteArray() }.orEmpty()
        }
        return rawSigs.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    companion object {
        const val GITHUB_OWNER = "dhritishkalita9-arch"
        const val GITHUB_REPO = "Kone"
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val AUTO_CHECK_COOLDOWN_MS = 6L * 60L * 60L * 1000L
        private const val MANUAL_CHECK_COOLDOWN_MS = 10L * 1000L
        private const val MAX_APK_SIZE_BYTES = 150L * 1024L * 1024L
        private const val MAX_RELEASE_JSON_BYTES = 2L * 1024L * 1024L
    }
}
