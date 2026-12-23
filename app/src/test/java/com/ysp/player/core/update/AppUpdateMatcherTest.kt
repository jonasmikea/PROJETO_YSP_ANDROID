package com.ysp.player.core.update

import com.ysp.player.core.engine.YoutubeDLEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateMatcherTest {

    @Test
    fun parsesAndComparesSemverTagsWithDebugSuffixes() {
        assertEquals(Triple(1, 2, 3), AppUpdateMatcher.normalizeSemver("ysp-android-v1.2.3"))
        assertEquals(Triple(1, 0, 0), AppUpdateMatcher.normalizeSemver("1.0.0-debug"))
        assertTrue(AppUpdateMatcher.compareSemver("ysp-android-v1.0.1", "1.0.0-debug") > 0)
        assertEquals(0, AppUpdateMatcher.compareSemver("ysp-android-v1.0.0", "1.0.0-debug"))
        assertTrue(AppUpdateMatcher.compareSemver("1.0.0", "1.1.0") < 0)
    }

    @Test
    fun selectsNewestAndroidReleaseAndIgnoresDesktopOrDraftReleases() {
        val payload = """
            [
              {
                "tag_name": "ysp-desktop-v2.0.0",
                "name": "YSP Windows v2.0.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "YSP-Setup-2.0.0.exe",
                    "size": 84000000,
                    "browser_download_url": "https://example.com/YSP-Setup-2.0.0.exe"
                  }
                ]
              },
              {
                "tag_name": "ysp-android-v1.2.0",
                "name": "YSP Android Draft",
                "draft": true,
                "prerelease": false,
                "assets": [
                  {
                    "name": "ysp-1.2.0.apk",
                    "size": 180000000,
                    "browser_download_url": "https://example.com/draft.apk"
                  }
                ]
              },
              {
                "tag_name": "ysp-android-v1.1.0",
                "name": "YSP Android v1.1.0",
                "body": "Melhorias no player e auto-update",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/jonasmikea/Projetos_DEV_JM/releases/tag/ysp-android-v1.1.0",
                "assets": [
                  {
                    "name": "YSP-Android-1.1.0.apk",
                    "size": 190000000,
                    "browser_download_url": "https://example.com/YSP-Android-1.1.0.apk"
                  }
                ]
              },
              {
                "tag_name": "ysp-android-v1.0.0",
                "name": "YSP Android v1.0.0",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {
                    "name": "app-debug.apk",
                    "size": 190000000,
                    "browser_download_url": "https://example.com/app-debug.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val found = AppUpdateMatcher.selectAndroidRelease(payload, "1.0.0-debug")
        assertNotNull(found)
        assertEquals("1.1.0", found?.latestVersion)
        assertEquals("YSP-Android-1.1.0.apk", found?.fileName)
        assertEquals("https://example.com/YSP-Android-1.1.0.apk", found?.downloadUrl)

        assertNull(AppUpdateMatcher.selectAndroidRelease(payload, "1.1.0"))
        assertNull(AppUpdateMatcher.selectAndroidRelease(payload, "1.1.0-debug"))
    }

    @Test
    fun verifiesSha256DigestAndRejectsNonHttpArgumentInjectionUrls() {
        val validHash = "a".repeat(64)
        assertTrue(AppUpdateMatcher.verifySha256Hex(validHash, "sha256:$validHash"))
        assertFalse(AppUpdateMatcher.verifySha256Hex("b".repeat(64), "sha256:$validHash"))
        assertTrue(AppUpdateMatcher.verifySha256Hex(validHash, null))

        assertEquals("https://youtube.com/watch?v=abc", YoutubeDLEngine.assertHttpUrl("  https://youtube.com/watch?v=abc  "))
        val rejected = runCatching { YoutubeDLEngine.assertHttpUrl("--exec calc") }.isFailure
        assertTrue(rejected)
    }
}
