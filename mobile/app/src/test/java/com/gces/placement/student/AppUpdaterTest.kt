package com.gces.placement.student

import com.gces.placement.student.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Uses the build's own tag family (mobile-b for sandbox builds, mobile-prod-b for production ones). */
class AppUpdaterTest {

    private val p = AppUpdater.TAG_PREFIX
    private val other = if (p == "mobile-b") "mobile-prod-b" else "mobile-b"

    private fun release(tag: String, name: String = "Mobile app $tag", draft: Boolean = false, apk: Boolean = true) = """
        {"tag_name":"$tag","name":"$name","draft":$draft,"body":"Notes for $tag",
         "assets":[${if (apk) """{"name":"gces-placement.apk","size":2700000,"browser_download_url":"https://example.com/$tag.apk"}""" else ""}]}
    """.trimIndent()

    @Test
    fun picksTheNewestAppBuildAboveTheInstalledOne() {
        val json = "[${release("${p}1004", "Mobile app 1.2.4")},${release("${p}1007", "Mobile app 1.2.7")},${release("v2.0.0")}]"
        val info = AppUpdater.pickLatest(json, currentCode = 1004)!!
        assertEquals(1007, info.versionCode)
        assertEquals("1.2.7", info.versionName)
        assertEquals("https://example.com/${p}1007.apk", info.apkUrl)
        assertEquals(2700000L, info.sizeBytes)
        assertEquals("Notes for ${p}1007", info.notes)
    }

    @Test
    fun nothingWhenUpToDate() {
        assertNull(AppUpdater.pickLatest("[${release("${p}1007")}]", currentCode = 1007))
    }

    @Test
    fun ignoresDraftsReleasesWithoutApkAndBadInput() {
        val json = "[${release("${p}1010", draft = true)},${release("${p}1009", apk = false)},${release("${p}X")}]"
        assertNull(AppUpdater.pickLatest(json, currentCode = 3))
        assertNull(AppUpdater.pickLatest("not json", currentCode = 3))
        assertNull(AppUpdater.pickLatest("{\"message\":\"rate limited\"}", currentCode = 3))
    }

    @Test
    fun ignoresTheOtherAppFamily() {
        // A sandbox phone never jumps to production builds, and the other way round.
        assertNull(AppUpdater.pickLatest("[${release("${other}9999")}]", currentCode = 3))
    }
}
