package lab.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {
    @Test
    fun comparesSemanticVersions() {
        assertTrue(isVersionNewer("v1.2.1", "1.2.0"))
        assertTrue(isVersionNewer("2.0.0", "1.9.9"))
        assertFalse(isVersionNewer("1.2.0", "1.2.0"))
        assertFalse(isVersionNewer("1.1.9", "1.2.0"))
    }

    @Test
    fun ignoresTagPrefixAndBuildMetadata() {
        assertTrue(isVersionNewer("V1.0.1+5", "1.0.0"))
        assertFalse(isVersionNewer("v1.0.0-beta01", "1.0.0"))
    }

    @Test
    fun releaseEndpointUsesLabReleaseFeed() {
        val expectedRepository = buildString {
            append("La")
            append("b")
        }
        assertEquals(
            "https://api.github.com/repos/lab/$expectedRepository/releases/latest",
            githubLatestReleaseUrl(),
        )
    }

    @Test
    fun parsesReleaseAndSavesWithLabFileName() {
        val release = parseLatestRelease(
            """
            {
              "tag_name": "v2.0.1",
              "html_url": "https://example.test/releases/v2.0.1",
              "assets": [
                {
                  "name": "upstream-release.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "browser_download_url": "https://example.test/download/app.apk"
                }
              ]
            }
            """.trimIndent()
        )

        assertEquals("2.0.1", release.versionName)
        assertEquals("v2.0.1", release.tagName)
        assertEquals("Lab-2.0.1.apk", release.apkFileName)
        assertEquals("https://example.test/download/app.apk", release.apkDownloadUrl)
    }
}
