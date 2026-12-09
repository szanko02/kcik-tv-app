package dev.xacnio.kciktv.shared.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppStorageOptimizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun pruneWebViewCacheDirsDeletesOnlyAllowlistedCachesAndNeverTouchesCookiesOrStorage() {
        val appWebView = tempFolder.newFolder("app_webview")
        val defaultDir = File(appWebView, "Default").apply { mkdirs() }

        // Protected auth / user storage files & dirs
        val cookies = File(defaultDir, "Cookies").apply { writeText("kick_session=secret") }
        val cookiesJournal = File(defaultDir, "Cookies-journal").apply { writeText("journal") }
        val localStorageFile = File(defaultDir, "Local Storage/leveldb/000003.log").apply {
            parentFile?.mkdirs()
            writeText("kpsdk_token")
        }
        val sessionStorageFile = File(defaultDir, "Session Storage/000003.log").apply {
            parentFile?.mkdirs()
            writeText("session")
        }
        val indexedDbFile = File(defaultDir, "IndexedDB/https_kick.com_0.indexeddb.leveldb/CURRENT").apply {
            parentFile?.mkdirs()
            writeText("db")
        }
        val webData = File(defaultDir, "Web Data").apply { writeText("autofill") }
        val prefs = File(defaultDir, "Preferences").apply { writeText("{}") }

        // Allowlisted disposable caches (> 25 MB total)
        val httpCacheFile = File(defaultDir, "Cache/Cache_Data/f_000001").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(16 * 1024 * 1024))
        }
        val codeCacheFile = File(defaultDir, "Code Cache/js/abc").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10 * 1024 * 1024))
        }
        val swCacheFile = File(defaultDir, "Service Worker/CacheStorage/entry").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(1024))
        }
        val swRegistrationFile = File(defaultDir, "Service Worker/Database/000001.log").apply {
            parentFile?.mkdirs()
            writeText("sw-db")
        }
        val gpuCacheFile = File(defaultDir, "GPUCache/data_0").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(1024))
        }
        val crashReport = File(appWebView, "Crash Reports/dump.dmp").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(512))
        }

        val pruned = AppStorageOptimizer.pruneWebViewCacheDirs(
            appWebViewDir = appWebView,
            thresholdBytes = AppStorageOptimizer.WEBVIEW_CACHE_THRESHOLD_BYTES
        )

        assertTrue(pruned)
        assertFalse(httpCacheFile.exists())
        assertFalse(codeCacheFile.exists())
        assertFalse(swCacheFile.exists())
        assertFalse(gpuCacheFile.exists())
        assertFalse(crashReport.exists())

        // Auth & persistent state MUST remain untouched
        assertTrue(cookies.exists())
        assertEquals("kick_session=secret", cookies.readText())
        assertTrue(cookiesJournal.exists())
        assertTrue(localStorageFile.exists())
        assertTrue(sessionStorageFile.exists())
        assertTrue(indexedDbFile.exists())
        assertTrue(webData.exists())
        assertTrue(prefs.exists())
        assertTrue(swRegistrationFile.exists())
    }

    @Test
    fun pruneWebViewCacheDirsSkipsWhenBelowThreshold() {
        val appWebView = tempFolder.newFolder("app_webview_small")
        val cacheFile = File(appWebView, "Default/Cache/small").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(1024 * 1024))
        }
        val cookies = File(appWebView, "Default/Cookies").apply { writeText("keep") }

        val pruned = AppStorageOptimizer.pruneWebViewCacheDirs(
            appWebViewDir = appWebView,
            thresholdBytes = AppStorageOptimizer.WEBVIEW_CACHE_THRESHOLD_BYTES
        )

        assertFalse(pruned)
        assertTrue(cacheFile.exists())
        assertTrue(cookies.exists())
    }

    @Test
    fun startupCleanupSchedulesSafeWebViewCacheClearWhenOverThresholdWithoutUnlinkingLiveCache() {
        AppStorageOptimizer.resetPendingWebViewCacheClearForTest()
        val cacheDir = tempFolder.newFolder("cache_wv")
        val filesDir = tempFolder.newFolder("files_wv")
        val appWebView = tempFolder.newFolder("app_webview_wv")

        // Protected Cookies / Local Storage in dataDir/app_webview
        val cookies = File(appWebView, "Default/Cookies").apply {
            parentFile?.mkdirs()
            writeText("kick_session=keep")
        }
        val localStorage = File(appWebView, "Default/Local Storage/leveldb/000003.log").apply {
            parentFile?.mkdirs()
            writeText("keep-ls")
        }
        val crashDump = File(appWebView, "Crash Reports/old.dmp").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(512))
        }

        // Android 12-14+ Chromium caches stored inside context.cacheDir (> 25 MB combined)
        val cacheDirWebViewFile = File(cacheDir, "WebView/Default/HTTP Cache/Cache_Data/f_001").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(20 * 1024 * 1024))
        }
        val romWebViewFile = File(cacheDir, "org.chromium.android_webview/Default/Code Cache/js/001").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(7 * 1024 * 1024))
        }
        // Unrelated glide cache must NOT be touched by WebView cache inspection
        val glideFile = File(cacheDir, "glide_cache/keep.0").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(1024))
        }

        AppStorageOptimizer.cleanupStartupStorageInDirs(
            cacheDir = cacheDir,
            filesDir = filesDir,
            appWebViewDir = appWebView,
            nowMs = 10_000_000L,
            processStartMs = 9_000_000L,
            shouldDeleteUpdateApk = { false }
        )

        // Startup cleanup schedules safe main-thread clearCache(true) rather than deleting live files
        assertTrue(AppStorageOptimizer.consumePendingWebViewCacheClear())
        assertFalse(AppStorageOptimizer.consumePendingWebViewCacheClear())
        assertFalse(crashDump.exists())
        assertTrue(cacheDirWebViewFile.exists())
        assertTrue(romWebViewFile.exists())
        assertTrue(glideFile.exists())
        assertTrue(cookies.exists())
        assertEquals("kick_session=keep", cookies.readText())
        assertTrue(localStorage.exists())
    }

    @Test
    fun pruneOtaDirDeletesStalePartsAndObsoleteApksButKeepsFreshDownload() {
        val otaDir = tempFolder.newFolder("ota")
        val now = 10_000_000L
        val processStart = 9_000_000L

        val oldProcessPart = File(otaDir, "update.apk.part").apply {
            writeBytes(ByteArray(100))
            setLastModified(8_500_000L)
        }
        val activePart = File(otaDir, "active.apk.part").apply {
            writeBytes(ByteArray(100))
            setLastModified(9_500_000L)
        }
        val obsoleteApk = File(otaDir, "update.apk").apply {
            writeBytes(ByteArray(2048))
        }

        AppStorageOptimizer.pruneOtaDir(
            otaDir = otaDir,
            nowMs = now,
            processStartMs = processStart,
            shouldDeleteUpdateApk = { true }
        )

        assertFalse(oldProcessPart.exists())
        assertTrue(activePart.exists())
        assertFalse(obsoleteApk.exists())

        // Freshly downloaded newer APK must stay until installed
        val newerApk = File(otaDir, "update.apk").apply { writeBytes(ByteArray(2048)) }
        AppStorageOptimizer.pruneOtaDir(
            otaDir = otaDir,
            nowMs = now,
            processStartMs = processStart,
            shouldDeleteUpdateApk = { false }
        )
        assertTrue(newerApk.exists())
    }

    @Test
    fun startupCleanupPrunesLegacyFontPreviewsOversizedPreviewCacheAndExcessMentions() {
        val cacheDir = tempFolder.newFolder("cache")
        val filesDir = tempFolder.newFolder("files")
        val appWebView = tempFolder.newFolder("app_webview_startup")

        val fontsDir = File(filesDir, "fonts").apply { mkdirs() }
        val legacyPreview = File(fontsDir, "roboto_preview.ttf").apply { writeBytes(ByteArray(512)) }
        val fullFont = File(fontsDir, "inter.ttf").apply { writeBytes(ByteArray(1024)) }

        val previewCacheDir = File(cacheDir, "fonts_preview").apply { mkdirs() }
        val oldestPreview = File(previewCacheDir, "a_preview.ttf").apply {
            writeBytes(ByteArray(3 * 1024 * 1024))
            setLastModified(1000L)
        }
        val newestPreview = File(previewCacheDir, "b_preview.ttf").apply {
            writeBytes(ByteArray(3 * 1024 * 1024))
            setLastModified(2000L)
        }

        // Create 45 mention files; oldest 5 should be pruned
        val mentionFiles = (1..45).map { idx ->
            File(filesDir, "mentions_user_chan$idx.json").apply {
                writeText("[]")
                setLastModified(idx * 1000L)
            }
        }

        // Protected diagnostic log in filesDir/logs must stay
        val diagLog = File(filesDir, "logs/kciktv-current.log").apply {
            parentFile?.mkdirs()
            writeText("log")
        }

        AppStorageOptimizer.cleanupStartupStorageInDirs(
            cacheDir = cacheDir,
            filesDir = filesDir,
            appWebViewDir = appWebView,
            nowMs = 10_000_000L,
            processStartMs = 9_000_000L,
            shouldDeleteUpdateApk = { true }
        )

        assertFalse(legacyPreview.exists())
        assertTrue(fullFont.exists())
        assertFalse(oldestPreview.exists())
        assertTrue(newestPreview.exists())

        mentionFiles.take(5).forEach { assertFalse("Expected ${it.name} pruned", it.exists()) }
        mentionFiles.drop(5).forEach { assertTrue("Expected ${it.name} kept", it.exists()) }
        assertTrue(diagLog.exists())
    }

    @Test
    fun clearAllDisposableCachesPreservesActiveFontCookiesAndLogs() {
        val cacheDir = tempFolder.newFolder("clear_cache")
        val codeCacheDir = tempFolder.newFolder("clear_code_cache")
        val filesDir = tempFolder.newFolder("clear_files")
        val appWebView = tempFolder.newFolder("clear_webview")

        val glideFile = File(cacheDir, "glide_cache/entry").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(128))
        }
        val codeCacheFile = File(codeCacheDir, "jit_cache").apply { writeBytes(ByteArray(64)) }
        val legacyEmote = File(filesDir, "emotes_xqc.json").apply { writeText("{}") }
        val mentionFile = File(filesDir, "mentions_me_xqc.json").apply { writeText("[]") }
        val activeFont = File(filesDir, "fonts/inter.ttf").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(256))
        }
        val inactiveFont = File(filesDir, "fonts/poppins.ttf").apply { writeBytes(ByteArray(256)) }
        val diagLog = File(filesDir, "logs/last_crash.txt").apply {
            parentFile?.mkdirs()
            writeText("crash")
        }

        val webViewCache = File(appWebView, "Default/Cache/data_0").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(512))
        }
        val webViewCookies = File(appWebView, "Default/Cookies").apply {
            parentFile?.mkdirs()
            writeText("auth=1")
        }

        AppStorageOptimizer.clearAllDisposableCachesInDirs(
            cacheDir = cacheDir,
            codeCacheDir = codeCacheDir,
            filesDir = filesDir,
            appWebViewDir = appWebView,
            activeFontFamily = "inter"
        )

        assertFalse(glideFile.exists())
        assertFalse(codeCacheFile.exists())
        assertFalse(legacyEmote.exists())
        assertFalse(mentionFile.exists())
        assertFalse(inactiveFont.exists())
        assertFalse(webViewCache.exists())

        assertTrue(activeFont.exists())
        assertTrue(diagLog.exists())
        assertTrue(webViewCookies.exists())
        assertEquals("auth=1", webViewCookies.readText())
    }
}
