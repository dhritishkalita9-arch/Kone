package com.brutal.vlc.core.security

import java.net.URI
import java.util.Locale

/**
 * Pure JVM input, URL, scheme, and path security validators shared across
 * network browsing, OpenSubtitles, in-app updates, and intent handling.
 */
object SecurityValidators {

    const val ENCRYPTED_VALUE_PREFIX = "enc:v1:"

    private val controlCharsRegex = Regex("[\\u0000-\\u001F\\u007F]")
    private val whitespaceRegex = Regex("\\s")
    private val allowedHostCharsRegex = Regex("^[A-Za-z0-9.:\\[\\]-]+$")

    private val allowedMediaSchemes = setOf(
        "file",
        "content",
        "http",
        "https",
        "rtsp",
        "rtmp",
        "rtmpe",
        "rtmps",
        "rtp",
        "mms",
        "mmsh",
        "icyx",
        "httplive",
        "udp",
        "vlc",
        "smb",
        "ftp",
        "ftps",
        "ftpes",
        "sftp",
        "webdav",
        "webdavs",
        "dav",
        "davs",
    )

    private val allowedStreamSchemes = allowedMediaSchemes - setOf("file", "content")

    private val allowedUpdateHosts = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    private val allowedOpenSheets = setOf("SUBTITLES")

    fun isEncryptedValue(value: String): Boolean = value.startsWith(ENCRYPTED_VALUE_PREFIX)

    fun sanitizeControlChars(value: String, maxLen: Int = 256): String {
        return value.replace(controlCharsRegex, "").trim().take(maxLen)
    }

    fun isSafeMediaScheme(scheme: String?): Boolean {
        if (scheme == null) return true
        return scheme.lowercase(Locale.US) in allowedMediaSchemes
    }

    fun isSafeStreamUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048) return false
        if (controlCharsRegex.containsMatchIn(trimmed)) return false
        val scheme = trimmed.substringBefore("://", missingDelimiterValue = "")
            .lowercase(Locale.US)
        if (scheme.isEmpty() || scheme !in allowedStreamSchemes) return false
        val afterScheme = trimmed.substringAfter("://")
        return afterScheme.isNotBlank()
    }

    fun isHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (controlCharsRegex.containsMatchIn(trimmed)) return false
        return trimmed.startsWith("https://", ignoreCase = true)
    }

    fun extractHost(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        return runCatching { URI(rawUrl.trim()).host?.lowercase(Locale.US) }.getOrNull()
    }

    fun isAllowedUpdateHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase(Locale.US) ?: return false
        if (normalized.isEmpty()) return false
        return normalized in allowedUpdateHosts || normalized.endsWith(".githubusercontent.com")
    }

    fun isAllowedUpdateUrl(rawUrl: String?): Boolean {
        if (!isHttpsUrl(rawUrl)) return false
        return isAllowedUpdateHost(extractHost(rawUrl))
    }

    fun normalizeAndValidateHost(rawHost: String, protocolScheme: String): String {
        val stripped = rawHost.trim()
            .removePrefix("$protocolScheme://")
            .trimEnd('/')
        require(stripped.isNotEmpty()) { "Server host cannot be empty." }
        require(stripped.length <= 253) { "Server host is too long." }
        require(!controlCharsRegex.containsMatchIn(stripped)) { "Host contains invalid control characters." }
        require(!whitespaceRegex.containsMatchIn(stripped)) { "Host cannot contain spaces." }
        require(
            !stripped.contains('@') &&
                !stripped.contains('/') &&
                !stripped.contains('\\') &&
                !stripped.contains('?') &&
                !stripped.contains('#'),
        ) {
            "Host cannot contain @, /, \\, ?, or # characters."
        }
        require(allowedHostCharsRegex.matches(stripped)) { "Host contains unsupported characters." }
        return stripped
    }

    fun isValidPort(port: Int?): Boolean = port == null || port in 1..65535

    fun sanitizeOpenSheet(raw: String?): String? {
        val upper = raw?.trim()?.uppercase(Locale.US) ?: return null
        return upper.takeIf { it in allowedOpenSheets }
    }

    fun isPathInsideDirectory(targetCanonicalPath: String, dirCanonicalPath: String): Boolean {
        val normalizedDir = dirCanonicalPath.trimEnd('/', '\\')
        val normalizedTarget = targetCanonicalPath.trimEnd('/', '\\')
        if (normalizedTarget == normalizedDir) return true
        val separator = if (normalizedDir.contains('\\') && !normalizedDir.contains('/')) '\\' else '/'
        return normalizedTarget.startsWith(normalizedDir + separator)
    }

    fun isPrivateAppPath(
        path: String?,
        packageName: String,
        privateDirs: List<String> = emptyList(),
    ): Boolean {
        if (path.isNullOrBlank()) return false
        val normalized = path.replace('\\', '/').trim()
        val dataPrefix = "/data/data/$packageName"
        if (normalized == dataPrefix || normalized.startsWith("$dataPrefix/")) return true

        val userDataRegex = Regex("^/data/user/\\d+/${Regex.escape(packageName)}(/|$)")
        if (userDataRegex.containsMatchIn(normalized)) return true

        return privateDirs.any { dir ->
            dir.isNotBlank() && isPathInsideDirectory(normalized, dir.replace('\\', '/'))
        }
    }

    fun redactUrlCredentials(rawUrl: String): String {
        val schemeEnd = rawUrl.indexOf("://")
        if (schemeEnd < 0) return rawUrl
        val authorityStart = schemeEnd + 3
        val authorityEnd = rawUrl.indexOfAny(charArrayOf('/', '?', '#'), startIndex = authorityStart)
            .takeIf { it >= 0 } ?: rawUrl.length
        val authority = rawUrl.substring(authorityStart, authorityEnd)
        val atIndex = authority.lastIndexOf('@')
        if (atIndex < 0) return rawUrl
        val hostPart = authority.substring(atIndex + 1)
        return rawUrl.substring(0, authorityStart) + hostPart + rawUrl.substring(authorityEnd)
    }
}
