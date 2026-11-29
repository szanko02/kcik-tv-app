/**
 * File: NotificationWorkScheduler.kt
 *
 * Description: Coordinates WorkManager periodic and one-time scheduling for
 * app update checks and followed live stream notifications.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.worker

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import java.util.concurrent.TimeUnit

object NotificationWorkScheduler {
    private const val TAG = "NotificationWorkScheduler"

    const val WORK_NAME_APP_UPDATE_CHECK = "kciktv_app_update_check"
    const val WORK_NAME_STREAM_LIVE_CHECK = "kciktv_stream_live_check"
    const val WORK_NAME_STREAM_LIVE_CHECK_NOW = "kciktv_stream_live_check_now"
    private const val LEGACY_STREAM_NOTIFICATION_WORK = "StreamNotificationWork"

    fun syncAll(context: Context, prefs: AppPreferences) {
        NotificationChannels.ensureChannels(context)
        syncUpdateCheck(context, prefs)
        syncLiveStreamCheck(context, prefs)
    }

    fun syncUpdateCheck(context: Context, prefs: AppPreferences) {
        try {
            val workManager = WorkManager.getInstance(context.applicationContext)
            val hours = prefs.updateCheckIntervalHours
            if (prefs.autoUpdateEnabled && prefs.updateNotifyEnabled && hours > 0) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(
                    hours.toLong(),
                    TimeUnit.HOURS
                )
                    .setConstraints(constraints)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    WORK_NAME_APP_UPDATE_CHECK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            } else {
                workManager.cancelUniqueWork(WORK_NAME_APP_UPDATE_CHECK)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync app update check work", e)
        }
    }

    fun syncLiveStreamCheck(context: Context, prefs: AppPreferences) {
        try {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork(LEGACY_STREAM_NOTIFICATION_WORK)

            if (prefs.liveNotificationsEnabled && prefs.isLoggedIn) {
                val intervalMinutes = prefs.liveNotificationsIntervalMinutes.coerceAtLeast(15)
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<StreamLiveNotificationWorker>(
                    intervalMinutes.toLong(),
                    TimeUnit.MINUTES
                )
                    .setConstraints(constraints)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    WORK_NAME_STREAM_LIVE_CHECK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            } else {
                workManager.cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync live stream check work", e)
        }
    }

    fun triggerLiveCheckNow(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<StreamLiveNotificationWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME_STREAM_LIVE_CHECK_NOW,
                ExistingWorkPolicy.REPLACE,
                request
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enqueue immediate live check work", e)
        }
    }

    fun seedCurrentLiveSessions(prefs: AppPreferences, channels: List<ChannelItem>) {
        val liveSnapshots = channels
            .filter { it.isLive && it.slug.isNotBlank() }
            .map { it.toLiveChannelSnapshot() }
        prefs.notifiedLiveSessions = LiveStreamNotificationPolicy.seedKeys(liveSnapshots)
    }
}

internal fun ChannelItem.toLiveChannelSnapshot(): LiveChannelSnapshot {
    val cleanSlug = slug.trim()
    return LiveChannelSnapshot(
        slug = cleanSlug,
        username = username.trim().takeIf { it.isNotEmpty() } ?: cleanSlug,
        title = title?.trim().orEmpty(),
        categoryName = categoryName?.trim()?.takeIf { it.isNotEmpty() },
        livestreamId = livestreamId
    )
}
