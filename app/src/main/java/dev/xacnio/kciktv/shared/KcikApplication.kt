/**
 * File: KcikApplication.kt
 *
 * Description: Custom Application subclass initializing process-wide diagnostics
 * (in-memory log ring buffer, crash handler, optional rolling file logger, and UI stall watchdog).
 */
package dev.xacnio.kciktv.shared

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Handler
import android.os.Looper
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.ui.utils.ApngBadgeManager
import dev.xacnio.kciktv.shared.ui.utils.EmoteManager
import dev.xacnio.kciktv.shared.util.AppStorageOptimizer
import dev.xacnio.kciktv.shared.util.DiagnosticLogger

class KcikApplication : Application() {
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        AppStorageOptimizer.cleanupStartupStorageAsync(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runOnMainThread {
            runCatching { Glide.get(this).trimMemory(level) }
        }
        runCatching { EmoteManager.trimMemory(level) }
        runCatching { ApngBadgeManager.trimMemory(level) }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            PreloadCache.trimMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runOnMainThread {
            runCatching { Glide.get(this).clearMemory() }
        }
        runCatching { EmoteManager.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE) }
        runCatching { ApngBadgeManager.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE) }
        PreloadCache.trimMemory()
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
