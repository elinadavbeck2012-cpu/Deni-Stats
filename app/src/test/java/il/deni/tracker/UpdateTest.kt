package il.deni.tracker

import il.deni.tracker.update.*
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun versionComparison() {
        assertTrue(Versions.isNewer("1.6", "1.5")); assertTrue(Versions.isNewer("v1.10", "1.9")); assertTrue(Versions.isNewer("2.0", "1.99"))
        assertFalse(Versions.isNewer("1.5", "1.5")); assertFalse(Versions.isNewer("1.4", "1.5")); assertFalse(Versions.isNewer("1.5.0", "1.5"))
        assertTrue(Versions.isNewer("1.5.1", "1.5"))
    }

    @Test fun parsesGithubLatestRelease() {
        val json = "{\"tag_name\":\"v1.6\",\"body\":\"- חדש\",\"assets\":[{\"name\":\"notes.txt\",\"url\":\"u0\",\"browser_download_url\":\"b0\"},{\"name\":\"deni-1.6.apk\",\"size\":35000000,\"url\":\"https://api.github.com/repos/o/r/releases/assets/7\",\"browser_download_url\":\"https://github.com/o/r/releases/download/v1.6/deni-1.6.apk\"}]}"
        val u = UpdateParser.parse(json)!!
        assertEquals("1.6", u.versionName); assertEquals("- חדש", u.notes)
        assertEquals("https://github.com/o/r/releases/download/v1.6/deni-1.6.apk", u.apkUrl)
        assertEquals("https://api.github.com/repos/o/r/releases/assets/7", u.apiAssetUrl); assertEquals(35000000L, u.apkSizeBytes)
    }

    @Test fun parsesSimpleManifestAndRejectsGarbage() {
        val u = UpdateParser.parse("{\"versionName\":\"1.7\",\"notes\":\"x\",\"apk\":\"https://example.com/a.apk\"}")!!
        assertEquals("1.7", u.versionName); assertEquals("https://example.com/a.apk", u.apkUrl)
        assertNull(UpdateParser.parse("not json")); assertNull(UpdateParser.parse("{\"tag_name\":\"v2\",\"assets\":[]}"))
    }

    @Test fun changelogTopEntryIsTheCurrentVersion() {
        assertEquals(BuildConfig.VERSION_NAME, Changelog.all.first().version)
        assertEquals(Changelog.all.map { it.version }.distinct().size, Changelog.all.size)
        assertTrue(Changelog.all.zipWithNext().all { (a, b) -> Versions.compare(a.version, b.version) > 0 }) // newest first
    }
}
