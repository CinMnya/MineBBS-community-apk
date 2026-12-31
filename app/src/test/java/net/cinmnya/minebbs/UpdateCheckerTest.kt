package net.cinmnya.minebbs

import net.cinmnya.minebbs.data.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun comparesVersions() {
        assertTrue(UpdateChecker.isNewerVersion("v0.9.0", "0.8.0"))
        assertTrue(UpdateChecker.isNewerVersion("0.10.0", "0.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewerVersion("0.9.0", "0.9.0"))
        assertFalse(UpdateChecker.isNewerVersion("0.8.0", "0.8.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.9.0", "0.10.0"))
        assertFalse(UpdateChecker.isNewerVersion("", "0.9.0"))
    }

    @Test
    fun parsesPagesManifest() {
        val body = """
            {
              "version": "0.10.0",
              "notes": "修复了更新检查",
              "apk": "MineBBS-Community-v0.10.0.apk",
              "size": 11234567,
              "sha256": "ABCDEF1234",
              "page": "https://github.com/CinMnya/MineBBS-community-apk/releases/tag/v0.10.0"
            }
        """.trimIndent()
        val r = UpdateChecker.parsePagesManifest(body, "0.9.0", "https://example.pages.dev")
        assertNotNull(r)
        r!!
        assertTrue(r.ok)
        assertTrue(r.newer)
        assertEquals("0.10.0", r.version)
        assertEquals("修复了更新检查", r.notes)
        assertEquals("https://example.pages.dev/MineBBS-Community-v0.10.0.apk", r.downloadUrl)
        assertEquals(11234567L, r.size)
        assertEquals("ABCDEF1234", r.sha256)
        assertTrue(r.urls.contains("https://example.pages.dev/MineBBS-Community-v0.10.0.apk"))
        assertTrue(r.urls.any { it.contains("github.com") && it.endsWith("MineBBS-Community-v0.10.0.apk") })
    }

    @Test
    fun pagesManifestHandlesMissingOptionalFields() {
        val r = UpdateChecker.parsePagesManifest("""{"version":"0.9.0"}""", "0.9.0")
        assertNotNull(r)
        r!!
        assertTrue(r.ok)
        assertFalse(r.newer)
        assertEquals(null, r.size)
        assertEquals(null, r.downloadUrl)
        assertEquals("https://github.com/CinMnya/MineBBS-community-apk/releases/tag/v0.9.0", r.pageUrl)
    }

    @Test
    fun rejectsBrokenPagesManifest() {
        assertEquals(null, UpdateChecker.parsePagesManifest("not json", "0.9.0"))
        assertEquals(null, UpdateChecker.parsePagesManifest("{}", "0.9.0"))
        assertEquals(null, UpdateChecker.parsePagesManifest("""{"version":"  "}""", "0.9.0"))
    }

    @Test
    fun parsesGithubRelease() {
        val body = """
            {
              "tag_name": "v0.10.0",
              "html_url": "https://github.com/CinMnya/MineBBS-community-apk/releases/tag/v0.10.0",
              "body": "更新说明",
              "assets": [
                {"name": "notes.txt", "size": 10, "browser_download_url": "https://example.com/notes.txt"},
                {"name": "MineBBS-Community-v0.10.0.apk", "size": 11234567, "browser_download_url": "https://example.com/app.apk"}
              ]
            }
        """.trimIndent()
        val r = UpdateChecker.parseGithubRelease(body, "0.9.0")
        assertNotNull(r)
        r!!
        assertTrue(r.newer)
        assertEquals("0.10.0", r.version)
        assertEquals("https://example.com/app.apk", r.downloadUrl)
        assertEquals(11234567L, r.size)
        assertEquals("更新说明", r.notes)
        assertEquals("https://github.com/CinMnya/MineBBS-community-apk/releases/tag/v0.10.0", r.pageUrl)
        assertTrue(r.urls.contains("https://example.com/app.apk"))
        assertTrue(r.urls.any { it.contains("pages.dev") })
    }
}
