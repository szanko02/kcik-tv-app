/**
 * File: KcikApplication.kt
 *
 * Description: Custom Application subclass initializing process-wide diagnostics
 * (in-memory log ring buffer, crash handler, optional rolling file logger, and UI stall watchdog).
 */
package dev.xacnio.kciktv.shared

import android.app.Application
import dev.xacnio.kciktv.shared.util.AppStorageOptimizer
import dev.xacnio.kciktv.shared.util.DiagnosticLogger

class KcikApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        AppStorageOptimizer.cleanupStartupStorageAsync(this)
    }
}
