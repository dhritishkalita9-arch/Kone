package com.brutal.vlc.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun isNewerVersionComparesSemanticSegmentsNumerically() {
        assertTrue(AppUpdateParser.isNewerVersion("v1.3.0", "1.2.0"))
        assertTrue(AppUpdateParser.isNewerVersion("1.2.10", "1.2.9"))
        assertTrue(AppUpdateParser.isNewerVersion("v2.0", "1.9.9"))
        assertFalse(AppUpdateParser.isNewerVersion("v1.2.0", "1.2.0"))
        assertFalse(AppUpdateParser.isNewerVersion("v1.1.9", "1.2.0"))
        assertFalse(AppUpdateParser.isNewerVersion("invalid-tag", "1.2.0"))
    }

    @Test
    fun extractSha256HandlesMarkdownAndPlainFormats() {
        val hash = "74ABA8F3971BFD3BA24CAC0F28DFFC2FD33D90FEA9315B1C350A9D95368F5E87"
        val bodyMarkdown = "- **SHA-256:** `$hash`\n"
        val bodyPlain = "SHA256: $hash"

        assertEquals(hash.lowercase(), AppUpdateParser.extractSha256(bodyMarkdown))
        assertEquals(hash.lowercase(), AppUpdateParser.extractSha256(bodyPlain))
        assertNull(AppUpdateParser.extractSha256("No checksum listed here."))
    }

    @Test
    fun parseLatestReleaseSelectsReleaseApkAndSkipsDraftsOrOlderVersions() {
        val hash = "74aba8f3971bfd3ba24cac0f28dffc2fd33d90fea9315b1c350a9d95368f5e87"
        val json = """
            {
              "tag_name": "v1.4.0",
              "name": "Kone v1.4.0",
              "body": "## Notes\n- **SHA-256:** `$hash`",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/dhritishkalita9-arch/Kone/releases/tag/v1.4.0",
              "assets": [
                {
                  "name": "other-universal.apk",
                  "browser_download_url": "https://github.com/dhritishkalita9-arch/Kone/releases/download/v1.4.0/other-universal.apk",
                  "size": 30000000
                },
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/dhritishkalita9-arch/Kone/releases/download/v1.4.0/app-release.apk",
                  "size": 25019187
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdateParser.parseLatestRelease(json, currentVersion = "1.3.0")
        assertNotNull(info)
        assertEquals("v1.4.0", info!!.tagName)
        assertEquals("1.4.0", info.versionName)
        assertEquals("app-release.apk", info.apkFileName)
        assertEquals(25019187L, info.apkSizeBytes)
        assertEquals(hash, info.expectedSha256)

        assertNull(AppUpdateParser.parseLatestRelease(json, currentVersion = "1.4.0"))
        assertNull(AppUpdateParser.parseLatestRelease(json.replace("\"prerelease\": false", "\"prerelease\": true"), "1.3.0"))
        assertNull(AppUpdateParser.parseLatestRelease(json.replace("\"draft\": false", "\"draft\": true"), "1.3.0"))
    }
}
