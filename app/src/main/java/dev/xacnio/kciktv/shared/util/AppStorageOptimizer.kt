package dev.xacnio.kciktv.shared.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Performs safe, zero-data-loss disk hygiene for transient caches and leftover OTA installers.
 *
 * Strictly preserves user authentication state, WebView cookies/storage, saved accounts,
 * diagnostic logs, and the active custom font.
 */
object AppStorageOptimizer {

    private const val TAG = "AppStorageOptimizer"

    internal const val STARTUP_CLEANUP_DELAY_MS = 3_000L
    internal const val PART_STALE_AGE_MS = 30L * 60L * 1000L
    internal const val WEBVIEW_CACHE_THRESHOLD_BYTES = 25L * 1024L * 1024L
    internal const val FONT_PREVIEW_CACHE_MAX_BYTES = 5L * 1024L * 1024L
    internal const val MAX_MENTION_CHANNEL_FILES = 40

    private val startupScheduled = AtomicBoolean(false)
    private val pendingWebViewCacheClear = AtomicBoolean(false)
    private val processStartMs = System.currentTimeMillis()

    /**
     * Returns true once when startup inspection detected an oversized WebView cache so
     * [WebViewManager] can safely clear it on the main thread via WebView.clearCache(true)
     * when idle, instead of deleting open cache files behind Chromium's back.
     */
    fun consumePendingWebViewCacheClear(): Boolean = pendingWebViewCacheClear.getAndSet(false)

    internal fun resetPendingWebViewCacheClearForTest() {
        pendingWebViewCacheClear.set(false)
    }

    /**
     * Allowlisted Chromium cache-only paths relative to `dataDir/app_webview/`.
     * NEVER includes Cookies, Cookies-journal, Local Storage, Session Storage,
     * IndexedDB, Web Data, or Preferences.
     */
    internal val WEBVIEW_CACHE_ONLY_SUBPATHS = listOf(
        "Default/Cache",
        "Default/Code Cache",
        "Default/GPUCache",
        "Default/DawnCache",
        "Default/GrShaderCache",
        "Default/ShaderCache",
        "Default/Service Worker/CacheStorage",
        "Default/blob_storage",
        "Crash Reports",
        "WebView/Crash Reports"
    )

    fun cleanupStartupStorageAsync(context: Context) {
        if (!startupScheduled.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val thread = Thread({
            try {
                Thread.sleep(STARTUP_CLEANUP_DELAY_MS)
                cleanupStartupStorage(appCtx)
            } catch (_: InterruptedException) {
                // App shutting down
            } catch (t: Throwable) {
                Log.w(TAG, "Startup storage cleanup failed", t)
            }
        }, "kciktv-storage-cleanup")
        thread.isDaemon = true
        thread.priority = Thread.MIN_PRIORITY
        thread.start()
    }

    internal fun cleanupStartupStorage(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val cacheDir = context.cacheDir
        val filesDir = context.filesDir
        val appWebViewDir = File(resolveDataDir(context), "app_webview")

        val shouldDeleteUpdateApk: (File) -> Boolean = { apkFile ->
            isOtaApkObsoleteOrCorrupt(context, apkFile)
        }

        cleanupStartupStorageInDirs(
            cacheDir = cacheDir,
            filesDir = filesDir,
            appWebViewDir = appWebViewDir,
            nowMs = nowMs,
            processStartMs = processStartMs,
            shouldDeleteUpdateApk = shouldDeleteUpdateApk
        )
    }

    internal fun cleanupStartupStorageInDirs(
        cacheDir: File,
        filesDir: File,
        appWebViewDir: File,
        nowMs: Long = System.currentTimeMillis(),
        processStartMs: Long = this.processStartMs,
        shouldDeleteUpdateApk: (File) -> Boolean
    ) {
        pruneOtaDir(
            otaDir = File(cacheDir, "ota"),
            nowMs = nowMs,
            processStartMs = processStartMs,
            shouldDeleteUpdateApk = shouldDeleteUpdateApk
        )
        // Only delete non-locked crash dumps on the background thread; if Chromium's live
        // HTTP/Code cache exceeds threshold, schedule a safe clearCache(true) via WebViewManager
        // when idle rather than deleting files out from under a running Chromium engine.
        pruneWebViewCrashReports(appWebViewDir)
        if (measureWebViewCacheBytes(appWebViewDir, cacheDir) > WEBVIEW_CACHE_THRESHOLD_BYTES) {
            pendingWebViewCacheClear.set(true)
        }
        pruneLegacyFontPreviews(File(filesDir, "fonts"))
        pruneDirToMaxBytes(
            dir = File(cacheDir, "fonts_preview"),
            maxBytes = FONT_PREVIEW_CACHE_MAX_BYTES
        )
        pruneMentionFiles(filesDir, MAX_MENTION_CHANNEL_FILES)
    }

    fun clearAllDisposableCaches(context: Context, activeFontFamily: String? = null) {
        val codeCache = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            context.codeCacheDir
        } else {
            null
        }
        clearAllDisposableCachesInDirs(
            cacheDir = context.cacheDir,
            codeCacheDir = codeCache,
            filesDir = context.filesDir,
            appWebViewDir = File(resolveDataDir(context), "app_webview"),
            activeFontFamily = activeFontFamily
        )
    }

    internal fun clearAllDisposableCachesInDirs(
        cacheDir: File,
        codeCacheDir: File?,
        filesDir: File,
        appWebViewDir: File,
        activeFontFamily: String?
    ) {
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        if (codeCacheDir != null && codeCacheDir != cacheDir) {
            codeCacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }

        // Legacy emote/mention caches and unused fonts in filesDir
        filesDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("emotes_") || file.name.startsWith("mentions_")) {
                file.deleteRecursively()
            }
        }
        pruneUnusedFonts(File(filesDir, "fonts"), activeFontFamily)

        // Allowlisted WebView HTTP/code/GPU caches (never touches Cookies or Local Storage)
        pruneWebViewCacheDirs(appWebViewDir = appWebViewDir, thresholdBytes = 0L)
    }

    internal fun pruneOtaDir(
        otaDir: File,
        nowMs: Long,
        processStartMs: Long,
        shouldDeleteUpdateApk: (File) -> Boolean
    ) {
        if (!otaDir.isDirectory) return
        val files = otaDir.listFiles() ?: return
        for (file in files) {
            if (!file.isFile) continue
            if (file.name.endsWith(".part", ignoreCase = true)) {
                val fromPreviousProcess = file.lastModified() < processStartMs
                val olderThanThreshold = nowMs - file.lastModified() >= PART_STALE_AGE_MS
                if (fromPreviousProcess || olderThanThreshold) {
                    file.delete()
                }
            } else if (file.name.equals("update.apk", ignoreCase = true)) {
                if (shouldDeleteUpdateApk(file)) {
                    file.delete()
                }
            }
        }
    }

    internal fun pruneWebViewCrashReports(appWebViewDir: File) {
        if (!appWebViewDir.isDirectory) return
        listOf("Crash Reports", "WebView/Crash Reports").forEach { subpath ->
            val target = File(appWebViewDir, subpath)
            if (target.exists()) {
                target.deleteRecursively()
            }
        }
    }

    internal fun measureWebViewCacheBytes(
        appWebViewDir: File,
        cacheDir: File? = null
    ): Long {
        val appWebViewTargets = if (appWebViewDir.isDirectory) {
            WEBVIEW_CACHE_ONLY_SUBPATHS.map { subpath -> File(appWebViewDir, subpath) }
        } else {
            emptyList()
        }
        val cacheDirWebViewTargets = if (cacheDir != null && cacheDir.isDirectory) {
            listOf(
                File(cacheDir, "WebView"),
                File(cacheDir, "org.chromium.android_webview")
            )
        } else {
            emptyList()
        }
        return (appWebViewTargets + cacheDirWebViewTargets)
            .filter { it.exists() }
            .sumOf { directorySizeBytes(it) }
    }

    internal fun pruneWebViewCacheDirs(
        appWebViewDir: File,
        cacheDir: File? = null,
        thresholdBytes: Long
    ): Boolean {
        val appWebViewTargets = if (appWebViewDir.isDirectory) {
            WEBVIEW_CACHE_ONLY_SUBPATHS.map { subpath -> File(appWebViewDir, subpath) }
        } else {
            emptyList()
        }
        val cacheDirWebViewTargets = if (cacheDir != null && cacheDir.isDirectory) {
            listOf(
                File(cacheDir, "WebView"),
                File(cacheDir, "org.chromium.android_webview")
            )
        } else {
            emptyList()
        }
        val targets = (appWebViewTargets + cacheDirWebViewTargets).filter { it.exists() }
        if (targets.isEmpty()) return false

        val totalBytes = targets.sumOf { directorySizeBytes(it) }
        if (totalBytes <= thresholdBytes && thresholdBytes > 0L) {
            return false
        }

        var deletedAny = false
        for (target in targets) {
            if (target.deleteRecursively()) {
                deletedAny = true
            }
        }
        return deletedAny
    }

    internal fun pruneLegacyFontPreviews(fontsDir: File) {
        if (!fontsDir.isDirectory) return
        fontsDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith("_preview.ttf", ignoreCase = true)) {
                file.delete()
            }
        }
    }

    internal fun pruneUnusedFonts(fontsDir: File, activeFontFamily: String?) {
        if (!fontsDir.isDirectory) return
        val keepId = activeFontFamily?.trim()?.takeIf { it.isNotEmpty() && !it.equals("default", ignoreCase = true) }
        fontsDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val isPreview = file.name.endsWith("_preview.ttf", ignoreCase = true)
            val isActiveFont = keepId != null && file.name.equals("$keepId.ttf", ignoreCase = true)
            if (isPreview || !isActiveFont) {
                file.delete()
            }
        }
    }

    internal fun pruneDirToMaxBytes(dir: File, maxBytes: Long) {
        if (!dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return

        val oldestFirst = files.sortedBy { it.lastModified() }
        for (file in oldestFirst) {
            if (total <= maxBytes) break
            val len = file.length()
            if (file.delete()) {
                total -= len
            }
        }
    }

    internal fun pruneMentionFiles(filesDir: File, maxFiles: Int = MAX_MENTION_CHANNEL_FILES) {
        if (!filesDir.isDirectory) return
        val mentionFiles = filesDir.listFiles { file ->
            file.isFile && file.name.startsWith("mentions_") && file.name.endsWith(".json")
        } ?: return
        if (mentionFiles.size <= maxFiles) return

        mentionFiles
            .sortedByDescending { it.lastModified() }
            .drop(maxFiles)
            .forEach { it.delete() }
    }

    private fun isOtaApkObsoleteOrCorrupt(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile || apkFile.length() <= 4L) return true
        return try {
            val pm = context.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } ?: return true

            if (archiveInfo.packageName != context.packageName) return true

            val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val archiveCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            val currentCode = PackageInfoCompat.getLongVersionCode(currentInfo)
            archiveCode <= currentCode
        } catch (_: Throwable) {
            true
        }
    }

    private fun resolveDataDir(context: Context): File {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.dataDir
        } else {
            File(context.applicationInfo.dataDir)
        }
    }

    internal fun directorySizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var sum = 0L
        file.listFiles()?.forEach { child ->
            sum += directorySizeBytes(child)
        }
        return sum
    }
}
