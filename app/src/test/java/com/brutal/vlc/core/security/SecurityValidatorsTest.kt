package com.brutal.vlc.core.security

import com.brutal.vlc.core.data.NetworkRepository
import com.brutal.vlc.core.model.NetworkProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityValidatorsTest {

    @Test
    fun normalizeAndValidateHostBlocksInjectionAndAcceptsValidHosts() {
        assertEquals(
            "192.168.1.25",
            SecurityValidators.normalizeAndValidateHost("smb://192.168.1.25/", "smb"),
        )
        assertEquals(
            "nas.local",
            SecurityValidators.normalizeAndValidateHost("nas.local", "http"),
        )
        assertEquals(
            "[fe80::1]",
            SecurityValidators.normalizeAndValidateHost("[fe80::1]", "http"),
        )

        val badHosts = listOf(
            "",
            "   ",
            "evil.com@nas.local",
            "evil.com/path",
            "evil.com\\share",
            "evil.com?x=1",
            "evil.com#frag",
            "bad host",
            "bad\r\nhost",
        )
        badHosts.forEach { bad ->
            val failed = runCatching {
                SecurityValidators.normalizeAndValidateHost(bad, "smb")
            }.isFailure
            assertTrue("Expected host '$bad' to be rejected", failed)
        }
    }

    @Test
    fun buildServerUrlRejectsInvalidPortAndBuildsSafeDisplayUrl() {
        val displayUrl = NetworkRepository.buildDisplayUrl(
            protocol = NetworkProtocol.SMB,
            host = "192.168.1.10",
            port = 445,
            path = "movies",
        )
        assertEquals("smb://192.168.1.10/movies", displayUrl)

        val badPort = runCatching {
            NetworkRepository.buildServerUrl(
                protocol = NetworkProtocol.FTP,
                host = "192.168.1.10",
                port = 70000,
                path = "",
                username = "user",
                password = "secret",
            )
        }
        assertTrue(badPort.isFailure)
    }

    @Test
    fun streamAndUpdateUrlGuardsEnforceAllowedSchemesAndHosts() {
        assertTrue(SecurityValidators.isSafeStreamUrl("http://192.168.1.5:8080/live.m3u8"))
        assertTrue(SecurityValidators.isSafeStreamUrl("rtsp://cam.local/stream1"))
        assertFalse(SecurityValidators.isSafeStreamUrl("javascript:alert(1)"))
        assertFalse(SecurityValidators.isSafeStreamUrl("file:///data/data/com.brutal.vlc/databases/brutal_vlc.db"))
        assertFalse(SecurityValidators.isSafeStreamUrl("content://com.brutal.vlc.provider/apk_updates/a.apk"))
        assertFalse(SecurityValidators.isSafeStreamUrl("https://evil.com/x\nInjected"))

        assertTrue(
            SecurityValidators.isAllowedUpdateUrl(
                "https://github.com/dhritishkalita9-arch/Kone/releases/download/v1.4.0/app-release.apk",
            ),
        )
        assertTrue(
            SecurityValidators.isAllowedUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-123/app-release.apk",
            ),
        )
        assertFalse(SecurityValidators.isAllowedUpdateUrl("http://github.com/evil.apk"))
        assertFalse(SecurityValidators.isAllowedUpdateUrl("https://evil.com/github.com/app-release.apk"))
    }

    @Test
    fun privatePathAndTraversalChecksBlockInternalAppStorage() {
        val pkg = "com.brutal.vlc"
        val privateDirs = listOf("/data/user/0/com.brutal.vlc/files", "/data/user/0/com.brutal.vlc/cache")
        assertTrue(SecurityValidators.isPrivateAppPath("/data/data/com.brutal.vlc/databases/brutal_vlc.db", pkg, privateDirs))
        assertTrue(SecurityValidators.isPrivateAppPath("/data/user/0/com.brutal.vlc/files/datastore/prefs", pkg, privateDirs))
        assertTrue(SecurityValidators.isPrivateAppPath("/data/user/10/com.brutal.vlc/shared_prefs/x.xml", pkg, privateDirs))
        assertFalse(SecurityValidators.isPrivateAppPath("/storage/emulated/0/Movies/film.mkv", pkg, privateDirs))

        assertTrue(SecurityValidators.isPathInsideDirectory("/data/cache/updates/app.apk", "/data/cache/updates"))
        assertFalse(SecurityValidators.isPathInsideDirectory("/data/cache/updates_evil/app.apk", "/data/cache/updates"))
    }

    @Test
    fun redactCredentialsAndSanitizeExtrasBehaveCorrectly() {
        assertEquals(
            "smb://192.168.1.10/movies",
            SecurityValidators.redactUrlCredentials("smb://admin:s3cr3t@192.168.1.10/movies"),
        )
        assertEquals(
            "https://example.com/stream?token=1",
            SecurityValidators.redactUrlCredentials("https://example.com/stream?token=1"),
        )
        assertEquals("SUBTITLES", SecurityValidators.sanitizeOpenSheet("subtitles"))
        assertNull(SecurityValidators.sanitizeOpenSheet("ADMIN_DEBUG"))
        assertEquals("Clean Title", SecurityValidators.sanitizeControlChars("Clean\r\n Title\u0000", 64))
        assertTrue(SecurityValidators.isEncryptedValue("enc:v1:abc123"))
        assertFalse(SecurityValidators.isEncryptedValue("plaintext-api-key"))
    }
}
