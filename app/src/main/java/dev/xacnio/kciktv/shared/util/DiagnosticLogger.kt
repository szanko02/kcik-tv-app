/**
 * File: DiagnosticLogger.kt
 *
 * Description: Lightweight process-wide diagnostic logger with an in-memory ring buffer,
 * chained uncaught-exception crash reporter, optional background rolling file logger,
 * and foreground-only main-thread UI stall watchdog. Performs zero main-thread I/O during
 * normal operation.
 */
package dev.xacnio.kciktv.shared.util

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dev.xacnio.kciktv.BuildConfig
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object DiagnosticLogger {

    private const val TAG = "DiagnosticLogger"
    private const val MAX_RING_BUFFER_LINES = 600
    private const val MAX_CRASH_BREADCRUMBS = 50
    private const val MAX_LOG_FILE_BYTES = 512L * 1024L // 512 KB per rolling file
    private const val MAX_PENDING_FILE_LINES = 1000
    private const val MAX_THROWABLE_LINES = 25

    private const val WATCHDOG_INTERVAL_MS = 2500L
    private const val WATCHDOG_TIMEOUT_MS = 2000L
    private const val WATCHDOG_RATE_LIMIT_MS = 10_000L
    private const val WATCHDOG_MAX_STACK_FRAMES = 25

    private const val LOGS_DIR_NAME = "logs"
    private const val CURRENT_LOG_FILE_NAME = "kciktv-current.log"
    private const val PREV_LOG_FILE_NAME = "kciktv-prev.log"
    private const val LAST_CRASH_FILE_NAME = "last_crash.txt"

    private val initialized = AtomicBoolean(false)
    private val fileLoggingEnabled = AtomicBoolean(false)
    private val stallDetectorEnabled = AtomicBoolean(true)
    private val handlingCrash = AtomicBoolean(false)

    private val ringLock = Any()
    private val ringBuffer = ArrayDeque<String>(MAX_RING_BUFFER_LINES)

    private val pendingFileQueue = ConcurrentLinkedQueue<String>()
    private val pendingFileCount = AtomicInteger(0)
    private val flushScheduled = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var logsDir: File? = null

    @Volatile
    private var cachedHasCrash: Boolean? = null

    private val clearGeneration = AtomicLong(0L)

    private val fileExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kciktv-diag-log").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    // --- UI Stall Watchdog state ---
    private val startedActivitiesCount = AtomicInteger(0)
    private val watchdogLock = Any()
    private var watchdogThread: HandlerThread? = null
    private var watchdogHandler: Handler? = null
    private var mainHandler: Handler? = null
    private val watchdogRunning = AtomicBoolean(false)
    private val tickAcked = AtomicBoolean(true)
    private val tickPostedElapsedMs = AtomicLong(0L)
    private val lastStallReportElapsedMs = AtomicLong(Long.MIN_VALUE)

    private val mainTickRunnable = Runnable {
        tickAcked.set(true)
    }

    private val probeRunnable = Runnable { runWatchdogProbe() }

    private val checkTimeoutRunnable = Runnable { runWatchdogCheck() }

    private fun runWatchdogProbe() {
        if (!stallDetectorEnabled.get() || startedActivitiesCount.get() <= 0) {
            watchdogRunning.set(false)
            return
        }
        val mh = mainHandler ?: run {
            watchdogRunning.set(false)
            return
        }
        val wh = watchdogHandler ?: run {
            watchdogRunning.set(false)
            return
        }
        tickAcked.set(false)
        tickPostedElapsedMs.set(SystemClock.elapsedRealtime())
        mh.post(mainTickRunnable)
        wh.postDelayed(checkTimeoutRunnable, WATCHDOG_TIMEOUT_MS)
    }

    private fun runWatchdogCheck() {
        if (!stallDetectorEnabled.get() || startedActivitiesCount.get() <= 0) {
            watchdogRunning.set(false)
            return
        }
        if (!tickAcked.get() && !Debug.isDebuggerConnected()) {
            val now = SystemClock.elapsedRealtime()
            val stalledForMs = (now - tickPostedElapsedMs.get()).coerceAtLeast(WATCHDOG_TIMEOUT_MS)
            val lastReport = lastStallReportElapsedMs.get()
            if (lastReport == Long.MIN_VALUE || now - lastReport >= WATCHDOG_RATE_LIMIT_MS) {
                lastStallReportElapsedMs.set(now)
                val stackFrames = try {
                    Looper.getMainLooper().thread.stackTrace.take(WATCHDOG_MAX_STACK_FRAMES)
                } catch (_: Throwable) {
                    emptyList()
                }
                val sb = StringBuilder(512)
                sb.append("Main thread unresponsive for >=${stalledForMs}ms")
                for (frame in stackFrames) {
                    sb.append("\n    at ").append(frame.toString())
                }
                w("UI_STALL", sb.toString())
            }
        }
        val nextDelay = (WATCHDOG_INTERVAL_MS - WATCHDOG_TIMEOUT_MS).coerceAtLeast(500L)
        watchdogHandler?.postDelayed(probeRunnable, nextDelay)
    }

    private val activityLifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) {
            val count = startedActivitiesCount.incrementAndGet()
            if (count == 1) {
                updateWatchdogState()
            }
        }

        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) {
            val count = startedActivitiesCount.decrementAndGet()
            if (count <= 0) {
                startedActivitiesCount.set(0)
                updateWatchdogState()
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /**
     * Idempotent initialization called from [dev.xacnio.kciktv.shared.KcikApplication.onCreate].
     * Performs zero disk I/O on the calling thread.
     */
    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return

        val appCtx = context.applicationContext
        appContext = appCtx
        logsDir = File(appCtx.filesDir, LOGS_DIR_NAME)
        mainHandler = Handler(Looper.getMainLooper())

        try {
            val prefs = AppPreferences(appCtx)
            fileLoggingEnabled.set(prefs.diagFileLoggingEnabled)
            stallDetectorEnabled.set(prefs.diagStallDetectorEnabled)
        } catch (_: Throwable) {
            fileLoggingEnabled.set(false)
            stallDetectorEnabled.set(true)
        }

        if (appCtx is Application) {
            appCtx.registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
        }

        installCrashHandler()

        // Probe existing crash file asynchronously so hasLastCrashReport() is warm without main-thread I/O.
        fileExecutor.execute {
            try {
                val f = getLastCrashFile()
                if (cachedHasCrash == null) {
                    cachedHasCrash = f != null && f.exists() && f.length() > 0L
                }
            } catch (_: Throwable) {
                // ignore
            }
        }

        i(
            TAG,
            "Initialized v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE}) " +
                "fileLog=${fileLoggingEnabled.get()} stallWatchdog=${stallDetectorEnabled.get()}"
        )
    }

    fun d(tag: String, msg: String) {
        log('D', tag, msg, null)
    }

    fun i(tag: String, msg: String) {
        log('I', tag, msg, null)
    }

    fun w(tag: String, msg: String) {
        log('W', tag, msg, null)
    }

    fun e(tag: String, msg: String, throwable: Throwable? = null) {
        log('E', tag, msg, throwable)
    }

    fun setFileLoggingEnabled(enabled: Boolean) {
        val prev = fileLoggingEnabled.getAndSet(enabled)
        if (prev != enabled) {
            i(TAG, "File logging ${if (enabled) "enabled" else "disabled"}")
        }
    }

    fun setStallDetectorEnabled(enabled: Boolean) {
        val prev = stallDetectorEnabled.getAndSet(enabled)
        updateWatchdogState()
        if (prev != enabled) {
            i(TAG, "UI stall watchdog ${if (enabled) "enabled" else "disabled"}")
        }
    }

    fun isFileLoggingEnabled(): Boolean = fileLoggingEnabled.get()

    fun isStallDetectorEnabled(): Boolean = stallDetectorEnabled.get()

    fun getRecentLogs(maxLines: Int = 250): String {
        val limit = maxLines.coerceAtLeast(0)
        if (limit == 0) return ""
        synchronized(ringLock) {
            if (ringBuffer.isEmpty()) return ""
            val start = (ringBuffer.size - limit).coerceAtLeast(0)
            val sb = StringBuilder(limit * 80)
            for (index in start until ringBuffer.size) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(ringBuffer[index])
            }
            return sb.toString()
        }
    }

    fun getLastCrashReport(): String? {
        if (cachedHasCrash == false) return null
        val file = getLastCrashFile() ?: return null
        return try {
            if (!file.exists() || file.length() <= 0L) {
                cachedHasCrash = false
                null
            } else {
                val text = file.readText(Charsets.UTF_8).trim()
                if (text.isEmpty()) {
                    cachedHasCrash = false
                    null
                } else {
                    cachedHasCrash = true
                    text
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun hasLastCrashReport(): Boolean {
        cachedHasCrash?.let { return it }
        val file = getLastCrashFile() ?: return false
        val exists = try {
            file.exists() && file.length() > 0L
        } catch (_: Throwable) {
            false
        }
        cachedHasCrash = exists
        return exists
    }

    fun clearAllLogs() {
        val gen = clearGeneration.incrementAndGet()
        synchronized(ringLock) {
            ringBuffer.clear()
        }
        pendingFileQueue.clear()
        pendingFileCount.set(0)
        cachedHasCrash = false

        val dir = logsDir ?: return
        fileExecutor.execute {
            if (clearGeneration.get() != gen) return@execute
            try {
                File(dir, CURRENT_LOG_FILE_NAME).delete()
                File(dir, PREV_LOG_FILE_NAME).delete()
                File(dir, LAST_CRASH_FILE_NAME).delete()
            } catch (_: Throwable) {
                // best-effort cleanup
            }
        }
    }

    /**
     * Reads the tail of the rolling file logs (`kciktv-prev.log` + `kciktv-current.log`)
     * capped at [maxBytes]. Intended for background diagnostic export.
     */
    fun getRollingFileLogTail(maxBytes: Int = 150 * 1024): String {
        val cap = maxBytes.coerceAtLeast(0)
        if (cap == 0) return ""
        val dir = logsDir ?: return ""
        val currentFile = File(dir, CURRENT_LOG_FILE_NAME)
        val prevFile = File(dir, PREV_LOG_FILE_NAME)

        return try {
            val currentExists = currentFile.exists() && currentFile.length() > 0L
            val prevExists = prevFile.exists() && prevFile.length() > 0L
            if (!currentExists && !prevExists) return ""

            if (currentExists && currentFile.length() >= cap) {
                readFileTailUtf8(currentFile, cap)
            } else {
                val currentText = if (currentExists) currentFile.readText(Charsets.UTF_8) else ""
                val remaining = cap - currentText.toByteArray(Charsets.UTF_8).size
                if (prevExists && remaining > 256) {
                    val prevTail = readFileTailUtf8(prevFile, remaining)
                    if (prevTail.isNotEmpty() && currentText.isNotEmpty()) {
                        "$prevTail\n$currentText"
                    } else {
                        prevTail + currentText
                    }
                } else {
                    currentText
                }
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun log(level: Char, tag: String, msg: String, throwable: Throwable?) {
        val timestamp = timeFormatter.get()?.format(Date()) ?: "00:00:00.000"
        val cleanMsg = msg.replace("\r", "")
        val formatted = if (throwable != null) {
            val trace = formatThrowableCapped(throwable)
            "$timestamp $level/$tag: $cleanMsg\n$trace"
        } else {
            "$timestamp $level/$tag: $cleanMsg"
        }

        synchronized(ringLock) {
            if (ringBuffer.size >= MAX_RING_BUFFER_LINES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(formatted)
        }

        if (fileLoggingEnabled.get() && logsDir != null) {
            enqueueFileLine(formatted)
        }

        forwardToAndroidLog(level, tag, cleanMsg, throwable)
    }

    private fun forwardToAndroidLog(level: Char, tag: String, msg: String, throwable: Throwable?) {
        try {
            when (level) {
                'D' -> if (BuildConfig.DEBUG) Log.d(tag, msg)
                'I' -> Log.i(tag, msg)
                'W' -> Log.w(tag, msg)
                'E' -> if (throwable != null) Log.e(tag, msg, throwable) else Log.e(tag, msg)
            }
        } catch (_: Throwable) {
            // Safe no-op in JVM unit test environments without Android Log stubbing
        }
    }

    private fun enqueueFileLine(line: String) {
        if (pendingFileCount.get() >= MAX_PENDING_FILE_LINES) return
        pendingFileQueue.add(line)
        pendingFileCount.incrementAndGet()
        if (flushScheduled.compareAndSet(false, true)) {
            try {
                fileExecutor.execute(::drainFileQueue)
            } catch (_: Throwable) {
                flushScheduled.set(false)
            }
        }
    }

    private fun drainFileQueue() {
        flushScheduled.set(false)
        val dir = logsDir ?: run {
            pendingFileQueue.clear()
            pendingFileCount.set(0)
            return
        }

        val batch = StringBuilder(4096)
        while (true) {
            val line = pendingFileQueue.poll() ?: break
            pendingFileCount.decrementAndGet()
            batch.append(line).append('\n')
        }
        if (batch.isEmpty()) return

        try {
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val bytes = batch.toString().toByteArray(Charsets.UTF_8)
            val currentFile = File(dir, CURRENT_LOG_FILE_NAME)
            val prevFile = File(dir, PREV_LOG_FILE_NAME)

            if (currentFile.exists() && currentFile.length() + bytes.size > MAX_LOG_FILE_BYTES) {
                if (prevFile.exists()) {
                    prevFile.delete()
                }
                if (!currentFile.renameTo(prevFile)) {
                    currentFile.delete()
                }
            }

            FileOutputStream(currentFile, true).use { fos ->
                fos.write(bytes)
                fos.flush()
            }
        } catch (_: Throwable) {
            // Never crash app due to diagnostic disk write failure
        }

        if (pendingFileQueue.isNotEmpty() && flushScheduled.compareAndSet(false, true)) {
            try {
                fileExecutor.execute(::drainFileQueue)
            } catch (_: Throwable) {
                flushScheduled.set(false)
            }
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (handlingCrash.compareAndSet(false, true)) {
                try {
                    writeCrashReportSync(thread, throwable)
                } catch (_: Throwable) {
                    // Best-effort crash persistence
                } finally {
                    previous?.uncaughtException(thread, throwable)
                }
            } else {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun writeCrashReportSync(thread: Thread, throwable: Throwable) {
        val dir = logsDir ?: return
        if (!dir.exists()) {
            dir.mkdirs()
        }

        val utcFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val localFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US)
        val now = Date()

        val stackTraceWriter = StringWriter()
        throwable.printStackTrace(PrintWriter(stackTraceWriter))

        val breadcrumbs = getRecentLogs(MAX_CRASH_BREADCRUMBS)

        val report = buildString(4096) {
            appendLine("=== KCIKTV CRASH REPORT ===")
            appendLine("Timestamp (UTC): ${utcFormat.format(now)}")
            appendLine("Timestamp (Local): ${localFormat.format(now)}")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
            appendLine("OS: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("Thread: ${thread.name} (id=${thread.id})")
            appendLine()
            appendLine("--- STACK TRACE ---")
            appendLine(stackTraceWriter.toString().trimEnd())
            appendLine()
            appendLine("--- LAST $MAX_CRASH_BREADCRUMBS BREADCRUMBS ---")
            if (breadcrumbs.isNotEmpty()) {
                appendLine(breadcrumbs)
            } else {
                appendLine("(empty)")
            }
        }

        val crashFile = File(dir, LAST_CRASH_FILE_NAME)
        FileOutputStream(crashFile, false).use { fos ->
            fos.write(report.toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        cachedHasCrash = true
    }

    private fun updateWatchdogState() {
        val shouldRun = stallDetectorEnabled.get() && startedActivitiesCount.get() > 0
        synchronized(watchdogLock) {
            if (shouldRun) {
                if (watchdogThread == null || watchdogThread?.isAlive != true) {
                    val thread = HandlerThread("kciktv-ui-watchdog", Process.THREAD_PRIORITY_BACKGROUND)
                    thread.isDaemon = true
                    thread.start()
                    watchdogThread = thread
                    watchdogHandler = Handler(thread.looper)
                }
                if (watchdogRunning.compareAndSet(false, true)) {
                    tickAcked.set(true)
                    watchdogHandler?.removeCallbacksAndMessages(null)
                    watchdogHandler?.postDelayed(probeRunnable, WATCHDOG_INTERVAL_MS)
                }
            } else {
                watchdogRunning.set(false)
                watchdogHandler?.removeCallbacksAndMessages(null)
                mainHandler?.removeCallbacks(mainTickRunnable)
            }
            Unit
        }
    }

    private fun getLastCrashFile(): File? = logsDir?.let { File(it, LAST_CRASH_FILE_NAME) }

    private fun formatThrowableCapped(throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val lines = sw.toString().replace("\r", "").lines()
        return if (lines.size <= MAX_THROWABLE_LINES) {
            lines.joinToString("\n").trimEnd()
        } else {
            val truncated = lines.take(MAX_THROWABLE_LINES).joinToString("\n")
            "$truncated\n... (${lines.size - MAX_THROWABLE_LINES} more lines)"
        }
    }

    private fun readFileTailUtf8(file: File, maxBytes: Int): String {
        val length = file.length()
        if (length <= 0L) return ""
        val toRead = length.coerceAtMost(maxBytes.toLong()).toInt()
        val startOffset = (length - toRead).coerceAtLeast(0L)
        val buffer = ByteArray(toRead)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(startOffset)
            raf.readFully(buffer)
        }
        val text = String(buffer, Charsets.UTF_8)
        if (startOffset > 0L) {
            val firstNewline = text.indexOf('\n')
            if (firstNewline in 0 until text.length - 1) {
                return text.substring(firstNewline + 1)
            }
        }
        return text
    }
}
