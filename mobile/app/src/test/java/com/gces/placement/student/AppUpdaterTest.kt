package com.gces.placement.student

import com.gces.placement.student.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdaterTest {

    private fun release(tag: String, name: String = "Mobile app $tag", draft: Boolean = false, apk: Boolean = true) = """
        {"tag_name":"$tag","name":"$name","draft":$draft,"body":"Notes for $tag",
         "assets":[${if (apk) """{"name":"gces-placement.apk","size":2700000,"browser_download_url":"https://example.com/$tag.apk"}""" else ""}]}
    """.trimIndent()

    @Test
    fun picksTheNewestAppBuildAboveTheInstalledOne() {
        val json = "[${release("mobile-b1004", "Mobile app 1.2.4")},${release("mobile-b1007", "Mobile app 1.2.7")},${release("v2.0.0")}]"
        val info = AppUpdater.pickLatest(json, currentCode = 1004)!!
        assertEquals(1007, info.versionCode)
        assertEquals("1.2.7", info.versionName)
        assertEquals("https://example.com/mobile-b1007.apk", info.apkUrl)
        assertEquals(2700000L, info.sizeBytes)
        assertEquals("Notes for mobile-b1007", info.notes)
    }

    @Test
    fun nothingWhenUpToDate() {
        assertNull(AppUpdater.pickLatest("[${release("mobile-b1007")}]", currentCode = 1007))
    }

    @Test
    fun ignoresDraftsReleasesWithoutApkAndBadInput() {
        val json = "[${release("mobile-b1010", draft = true)},${release("mobile-b1009", apk = false)},${release("mobile-bX")}]"
        assertNull(AppUpdater.pickLatest(json, currentCode = 3))
        assertNull(AppUpdater.pickLatest("not json", currentCode = 3))
        assertNull(AppUpdater.pickLatest("{\"message\":\"rate limited\"}", currentCode = 3))
    }
}
