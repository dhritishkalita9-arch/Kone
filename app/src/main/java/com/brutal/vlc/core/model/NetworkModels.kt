package com.brutal.vlc.core.model

enum class NetworkProtocol(
    val scheme: String,
    val label: String,
    val defaultPort: Int?,
    val needsCredentials: Boolean = true,
) {
    SMB("smb", "SMB / LAN", 445, true),
    FTP("ftp", "FTP", 21, true),
    FTPS("ftps", "FTPS", 990, true),
    FTPES("ftpes", "FTPES", 21, true),
    SFTP("sftp", "SFTP", 22, true),
    WEBDAV("http", "WebDAV (HTTP)", 80, true),
    WEBDAVS("https", "WebDAV (HTTPS)", 443, true),
    HTTP("http", "HTTP Stream", 80, false),
    HTTPS("https", "HTTPS Stream", 443, false),
    RTSP("rtsp", "RTSP", 554, false),
    RTMP("rtmp", "RTMP", 1935, false),
    UDP("udp", "UDP / Multicast", null, false),
    ;

    companion object {
        fun fromScheme(scheme: String?): NetworkProtocol =
            entries.firstOrNull { it.scheme.equals(scheme, ignoreCase = true) } ?: HTTP
    }
}

data class NetworkItem(
    val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val protocolLabel: String,
    val sizeBytes: Long = 0L,
    val isDiscoveredHost: Boolean = false,
)

data class OpenSubtitleResult(
    val fileId: Long,
    val fileName: String,
    val language: String,
    val downloadCount: Int,
    val rating: Double,
    val hearingImpaired: Boolean,
    val releaseName: String,
)
