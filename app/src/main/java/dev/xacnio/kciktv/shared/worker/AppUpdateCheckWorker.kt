/**
 * File: AppUpdateCheckWorker.kt
 *
 * Description: Background WorkManager worker that periodically checks GitHub releases
 * and posts a system notification when a newer version is available.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.worker

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.xacnio.kciktv.BuildConfig
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.UpdateReleaseSelector
import dev.xacnio.kciktv.shared.data.repository.UpdateRepository

class AppUpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "AppUpdateCheckWorker"
        const val EXTRA_OPEN_UPDATE_CHECK = "open_update_check"
        private const val NOTIFICATION_ID_UPDATE = 41001
        private const val PENDING_INTENT_REQUEST_CODE = 41001
        private const val MAX_RETRY_ATTEMPTS = 2
    }

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val prefs = AppPreferences(applicationContext)
        if (!prefs.autoUpdateEnabled || !prefs.updateNotifyEnabled) {
            return Result.success()
        }
        if (!NotificationChannels.canPostNotifications(applicationContext)) {
            return Result.success()
        }

        // Critical for cold background worker process: apply proxy settings before any network call.
        RetrofitClient.refreshProxy(prefs)

        val releaseResult = UpdateRepository().getLatestRelease(prefs.updateChannel)
        if (releaseResult.isFailure) {
            Log.w(TAG, "Update check failed: ${releaseResult.exceptionOrNull()?.message}")
            return if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.success()
        }

        val release = releaseResult.getOrNull() ?: return Result.success()
        val tag = release.safeTagName.trim()
        if (tag.isEmpty()) return Result.success()

        if (!UpdateReleaseSelector.isNewerRelease(BuildConfig.VERSION_NAME, tag)) {
            return Result.success()
        }
        if (tag.equals(prefs.lastNotifiedUpdateTag, ignoreCase = true)) {
            return Result.success()
        }

        return try {
            NotificationChannels.ensureChannels(applicationContext)

            val openIntent = Intent(applicationContext, MobilePlayerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_UPDATE_CHECK, true)
            }
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                PENDING_INTENT_REQUEST_CODE,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(
                applicationContext,
                NotificationChannels.CHANNEL_UPDATES
            )
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(applicationContext.getString(R.string.notif_update_title))
                .setContentText(applicationContext.getString(R.string.notif_update_text, tag))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID_UPDATE, notification)
            prefs.lastNotifiedUpdateTag = tag
            Result.success()
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing notification permission while posting update notification", se)
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post update notification", e)
            Result.success()
        }
    }
}
