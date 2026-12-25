/**
 * File: DiagnosticExportManager.kt
 *
 * Description: Builds sanitized diagnostic bundles and portable settings config JSON,
 * imports validated allowlisted settings JSON, saves exports to Downloads (MediaStore on API 29+
 * with zero runtime permissions, app external Downloads fallback on API 23-28), and prepares
 * FileProvider URIs for sharing.
 */
package dev.xacnio.kciktv.shared.util

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.webkit.WebViewCompat
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import dev.xacnio.kciktv.BuildConfig
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DiagnosticExportManager {

    const val CONFIG_SCHEMA_VERSION = 1

    private const val TAG = "DiagnosticExport"
    private const val ROLLING_LOG_TAIL_BYTES = 150 * 1024
    private const val SHARE_CACHE_SUBDIR = "diag"
    private const val DOWNLOADS_SUBDIR = "KCIKTV"
    private const val SHARE_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    private val prettyGson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    fun defaultBundleFileName(): String = "kciktv-debug-${fileTimestamp()}.txt"

    fun defaultConfigFileName(): String = "kciktv-config-${fileTimestamp()}.json"

    fun buildDiagnosticBundle(context: Context, prefs: AppPreferences): String {
        val now = Date()
        val utcNow = formatUtcIso(now)
        val localNow = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(now)

        val memInfo = ActivityManager.MemoryInfo()
        val memLine = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                am.getMemoryInfo(memInfo)
                val availMb = memInfo.availMem / (1024L * 1024L)
                val totalMb = memInfo.totalMem / (1024L * 1024L)
                "${availMb} MB available / ${totalMb} MB total (lowMemory=${memInfo.lowMemory})"
            } else {
                "unavailable"
            }
        } catch (_: Throwable) {
            "unavailable"
        }

        val tvMode = try {
            val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        } catch (_: Throwable) {
            false
        }

        val webViewInfo = try {
            val pkg = WebViewCompat.getCurrentWebViewPackage(context)
            if (pkg != null) {
                val versionCode = PackageInfoCompat.getLongVersionCode(pkg)
                "${pkg.packageName} ${pkg.versionName ?: "unknown"} ($versionCode)"
            } else {
                "unavailable"
            }
        } catch (_: Throwable) {
            "unavailable"
        }

        val sanitizedSettingsJson = prettyGson.toJson(prefs.exportDiagnosticSettings())
        val lastCrash = DiagnosticLogger.getLastCrashReport()
        val ringLogs = DiagnosticLogger.getRecentLogs(600)
        val rollingLogTail = DiagnosticLogger.getRollingFileLogTail(ROLLING_LOG_TAIL_BYTES)

        return buildString(8192) {
            appendLine("=== KCIKTV DIAGNOSTIC BUNDLE ===")
            appendLine("Generated (UTC): $utcNow")
            appendLine("Generated (Local): $localNow")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Build Type: ${BuildConfig.BUILD_TYPE}")
            appendLine("Package: ${context.packageName}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (device=${Build.DEVICE}, display=${Build.DISPLAY})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("WebView: $webViewInfo")
            appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("Memory: $memLine")
            appendLine("UI Mode: pref=${prefs.uiMode}, systemTvMode=$tvMode")
            appendLine("Proxy: enabled=${prefs.proxyEnabled}, type=${prefs.proxyType}, scope=${prefs.proxyScope}")
            appendLine()

            appendLine("=== SANITIZED SETTINGS ===")
            appendLine(sanitizedSettingsJson)
            appendLine()

            appendLine("=== LAST CRASH REPORT ===")
            if (!lastCrash.isNullOrBlank()) {
                appendLine(lastCrash)
            } else {
                appendLine("(none)")
            }
            appendLine()

            appendLine("=== RECENT RING BUFFER LOGS ===")
            if (ringLogs.isNotBlank()) {
                appendLine(ringLogs)
            } else {
                appendLine("(empty)")
            }

            if (rollingLogTail.isNotBlank()) {
                appendLine()
                appendLine("=== ROLLING FILE LOG (TAIL) ===")
                appendLine(rollingLogTail.trimEnd())
            }
        }
    }

    fun buildConfigJson(context: Context, prefs: AppPreferences): String {
        val versionName = try {
            BuildConfig.VERSION_NAME
        } catch (_: Throwable) {
            try {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
            } catch (_: Throwable) {
                "unknown"
            }
        }

        val root = JsonObject().apply {
            addProperty("schemaVersion", CONFIG_SCHEMA_VERSION)
            addProperty("appVersion", versionName)
            addProperty("exportedAt", formatUtcIso(Date()))
            add("settings", prettyGson.toJsonTree(prefs.exportSafeSettingsMap()))
        }
        return prettyGson.toJson(root)
    }

    fun importConfigJson(prefs: AppPreferences, json: String): Result<Int> = runCatching {
        if (json.isBlank()) {
            throw IllegalArgumentException("Config JSON is empty")
        }

        val parsed: JsonElement = JsonParser.parseString(json)
        if (!parsed.isJsonObject) {
            throw IllegalArgumentException("Config JSON root must be an object")
        }
        val root = parsed.asJsonObject

        val schemaElem = root.get("schemaVersion")
        if (schemaElem != null && !schemaElem.isJsonNull) {
            if (!schemaElem.isJsonPrimitive || !schemaElem.asJsonPrimitive.isNumber) {
                throw IllegalArgumentException("Invalid schemaVersion")
            }
            val rawVersion = schemaElem.asDouble
            if (!rawVersion.isFinite() || rawVersion != kotlin.math.floor(rawVersion)) {
                throw IllegalArgumentException("Invalid non-integer schemaVersion: $rawVersion")
            }
            val schemaVersion = rawVersion.toInt()
            if (schemaVersion < 1 || schemaVersion > CONFIG_SCHEMA_VERSION) {
                throw IllegalArgumentException("Unsupported schemaVersion: $schemaVersion")
            }
        }

        val settingsElem = root.get("settings")
        if (settingsElem == null || !settingsElem.isJsonObject) {
            throw IllegalArgumentException("Missing or invalid 'settings' object")
        }

        val settingsMap = jsonObjectToSafeMap(settingsElem.asJsonObject)
        val appliedCount = prefs.importSafeSettingsMap(settingsMap)

        // Sync runtime diagnostic flags if present in imported config.
        if (settingsMap.containsKey("diag_file_logging_enabled")) {
            DiagnosticLogger.setFileLoggingEnabled(prefs.diagFileLoggingEnabled)
        }
        if (settingsMap.containsKey("diag_stall_detector_enabled")) {
            DiagnosticLogger.setStallDetectorEnabled(prefs.diagStallDetectorEnabled)
        }

        DiagnosticLogger.i(TAG, "Imported $appliedCount safe settings from config JSON")
        appliedCount
    }

    suspend fun saveToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        content: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(fileName)
            val bytes = content.toByteArray(Charsets.UTF_8)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBDIR"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore failed to create Downloads entry")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("Unable to open MediaStore output stream")

                    val readyValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(uri, readyValues, null, null)
                } catch (t: Throwable) {
                    try {
                        resolver.delete(uri, null, null)
                    } catch (_: Throwable) {
                        // ignore cleanup error
                    }
                    throw t
                }

                val displayPath = "Downloads/$DOWNLOADS_SUBDIR/$safeName"
                DiagnosticLogger.i(TAG, "Saved export to $displayPath (${bytes.size} bytes)")
                displayPath
            } else {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?.let { File(it, DOWNLOADS_SUBDIR) }
                    ?: File(context.filesDir, "logs")
                if (!baseDir.exists()) {
                    baseDir.mkdirs()
                }
                val outFile = File(baseDir, safeName)
                FileOutputStream(outFile, false).use { out ->
                    out.write(bytes)
                    out.flush()
                }
                DiagnosticLogger.i(TAG, "Saved export to ${outFile.absolutePath} (${bytes.size} bytes)")
                outFile.absolutePath
            }
        }
    }

    suspend fun prepareShareUri(
        context: Context,
        fileName: String,
        content: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(fileName)
            val diagDir = File(context.cacheDir, SHARE_CACHE_SUBDIR)
            if (!diagDir.exists()) {
                diagDir.mkdirs()
            }

            // Best-effort pruning of stale temporary share exports.
            val cutoff = System.currentTimeMillis() - SHARE_CACHE_MAX_AGE_MS
            diagDir.listFiles()?.forEach { child ->
                if (child.isFile && child.lastModified() < cutoff) {
                    child.delete()
                }
            }

            val targetFile = File(diagDir, safeName)
            FileOutputStream(targetFile, false).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            }

            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                targetFile
            )
        }
    }

    private fun jsonObjectToSafeMap(obj: JsonObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>(obj.size())
        for ((key, element) in obj.entrySet()) {
            result[key] = jsonElementToKotlin(element)
        }
        return result
    }

    private fun jsonElementToKotlin(element: JsonElement?): Any? {
        if (element == null || element.isJsonNull) return null
        return when {
            element.isJsonPrimitive -> jsonPrimitiveToKotlin(element.asJsonPrimitive)
            element.isJsonArray -> jsonArrayToList(element.asJsonArray)
            else -> null
        }
    }

    private fun jsonPrimitiveToKotlin(primitive: JsonPrimitive): Any? = when {
        primitive.isBoolean -> primitive.asBoolean
        primitive.isString -> primitive.asString
        primitive.isNumber -> primitive.asNumber
        else -> null
    }

    private fun jsonArrayToList(array: JsonArray): List<Any?> {
        val list = ArrayList<Any?>(array.size())
        for (item in array) {
            list.add(jsonElementToKotlin(item))
        }
        return list
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace('\\', '_')
            .replace('/', '_')
            .replace("..", "_")
            .trim()
        return cleaned.ifEmpty { "kciktv-export-${fileTimestamp()}.txt" }
    }

    private fun formatUtcIso(date: Date): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(date)
    }

    private fun fileTimestamp(): String {
        return SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    }
}
