package app.circlet.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private fun release(tag: String, draft: Boolean = false, prerelease: Boolean = false, assets: String = APK) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"## What's new\r\n- **Faster** sync\r\n- Fixes","assets":[$assets]}"""

    @Test fun readsTheApkAssetAndItsDigest() {
        val parsed = Releases.parse(release("v0.9.1"))!!
        assertEquals("0.9.1", parsed.version)
        assertEquals("https://github.com/Aditya190803/circlet/releases/download/v0.9.1/circlet-0.9.1.apk", parsed.apkUrl)
        assertEquals(4_800_000L, parsed.apkBytes)
        assertEquals("ab12", parsed.sha256)
        assertEquals("What's new\n• Faster sync\n• Fixes", parsed.notes)
    }

    @Test fun skipsDraftsPreReleasesAndReleasesWithoutAnApk() {
        assertNull(Releases.parse(release("v0.9.1", draft = true)))
        assertNull(Releases.parse(release("v0.9.1", prerelease = true)))
        assertNull(Releases.parse(release("v0.9.1", assets = """{"name":"Circlet.ipa","browser_download_url":"https://x/Circlet.ipa"}""")))
        assertNull(Releases.parse(release("nightly")))
    }

    @Test fun refusesPlainHttpDownloads() {
        assertNull(Releases.parse(release("v0.9.1", assets = """{"name":"a.apk","browser_download_url":"http://x/a.apk"}""")))
    }

    @Test fun comparesVersionsNumerically() {
        assertTrue(Releases.isNewer("0.10.0", "0.9.0"))
        assertTrue(Releases.isNewer("0.9.1", "0.9.0-dev"))
        assertTrue(Releases.isNewer("1.0", "0.9.9"))
        assertFalse(Releases.isNewer("0.9.0", "0.9.0"))
        assertFalse(Releases.isNewer("0.9", "0.9.0"))
        assertFalse(Releases.isNewer("0.8.3", "0.9.0"))
        assertFalse(Releases.isNewer("junk", "0.9.0"))
    }

    private companion object {
        const val APK = """{"name":"Circlet.ipa","browser_download_url":"https://x/Circlet.ipa"},{"name":"circlet-0.9.1.apk","size":4800000,"digest":"sha256:AB12","browser_download_url":"https://github.com/Aditya190803/circlet/releases/download/v0.9.1/circlet-0.9.1.apk"}"""
    }
}
