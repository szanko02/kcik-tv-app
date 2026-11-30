/**
 * File: StreamLiveNotificationWorker.kt
 *
 * Description: Background WorkManager worker that polls followed live channels
 * and posts notifications when non-muted streamers go live.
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
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import java.util.Locale

class StreamLiveNotificationWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "StreamLiveNotificationWorker"
        const val EXTRA_OPEN_CHANNEL_SLUG = "open_channel_slug"
        private const val MAX_NOTIFICATIONS_PER_CYCLE = 5
        private const val LIVE_GROUP_KEY = "kciktv.live_streams"
    }

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val prefs = AppPreferences(applicationContext)
        val token = prefs.authToken
        if (!prefs.liveNotificationsEnabled || !prefs.isLoggedIn || token.isNullOrBlank()) {
            return Result.success()
        }
        if (!NotificationChannels.canPostNotifications(applicationContext)) {
            return Result.success()
        }

        // Critical for cold background worker process: apply proxy settings before any network call.
        RetrofitClient.refreshProxy(prefs)

        val result = ChannelRepository().getFollowingLiveStreams(token)
        return withContext(Dispatchers.Main.immediate) {
            // A response for an account that was switched out must not affect the new account.
            if (prefs.authToken != token || !prefs.liveNotificationsEnabled) return@withContext Result.success()

            val failure = result.exceptionOrNull()
            if (failure != null) {
                Log.w(TAG, "Following live streams check failed", failure)
                return@withContext when (classifyLiveCheckFailure(failure)) {
                    LiveCheckFailure.UNAUTHORIZED -> {
                        WorkManager.getInstance(applicationContext)
                            .cancelUniqueWork(NotificationWorkScheduler.WORK_NAME_STREAM_LIVE_CHECK)
                        Result.failure()
                    }
                    LiveCheckFailure.TRANSIENT -> Result.retry()
                    LiveCheckFailure.PERMANENT -> Result.failure()
                }
            }

            notifyNewLiveStreams(prefs, result.getOrThrow().channels)
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyNewLiveStreams(
        prefs: AppPreferences,
        allChannels: List<ChannelItem>
    ): Result {

        val liveSnapshots = allChannels
            .filter { it.isLive && it.slug.isNotBlank() }
            .map { it.toLiveChannelSnapshot() }

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = liveSnapshots,
            previouslyNotifiedKeys = prefs.notifiedLiveSessions,
            mutedSlugs = prefs.liveNotificationsMutedSlugs
        )

        prefs.notifiedLiveSessions = diff.nextNotifiedKeys

        if (diff.toNotify.isEmpty()) {
            return Result.success()
        }

        NotificationChannels.ensureChannels(applicationContext)
        val manager = NotificationManagerCompat.from(applicationContext)

        for (snap in diff.toNotify.take(MAX_NOTIFICATIONS_PER_CYCLE)) {
            try {
                val notificationId = notificationIdForSlug(snap.slug)
                val openIntent = Intent(applicationContext, MobilePlayerActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_CHANNEL_SLUG, snap.slug)
                }
                val pendingIntent = PendingIntent.getActivity(
                    applicationContext,
                    notificationId,
                    openIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )

                val title = applicationContext.getString(R.string.notif_live_title, snap.username)
                val body = snap.title.takeIf { it.isNotBlank() }
                    ?: snap.categoryName?.takeIf { it.isNotBlank() }
                    ?: applicationContext.getString(R.string.notif_live_default_text)

                val notification = NotificationCompat.Builder(
                    applicationContext,
                    NotificationChannels.CHANNEL_LIVE_STREAMS
                )
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setGroup(LIVE_GROUP_KEY)
                    .build()

                manager.notify(notificationId, notification)
            } catch (se: SecurityException) {
                Log.w(TAG, "Missing notification permission while posting live alert for ${snap.slug}", se)
                break
            } catch (e: Exception) {
                Log.e(TAG, "Failed to post live notification for ${snap.slug}", e)
            }
        }

        return Result.success()
    }

    private fun notificationIdForSlug(slug: String): Int {
        val hash = slug.trim().lowercase(Locale.ROOT).hashCode()
        return (hash and 0x0FFFFFFF) or 0x10000000
    }
}

internal enum class LiveCheckFailure { UNAUTHORIZED, TRANSIENT, PERMANENT }

internal fun classifyLiveCheckFailure(failure: Throwable): LiveCheckFailure {
    val status = (failure as? HttpException)?.code()
    return when {
        status == 401 -> LiveCheckFailure.UNAUTHORIZED
        (status != null && status in 500..599) || failure is IOException -> LiveCheckFailure.TRANSIENT
        else -> LiveCheckFailure.PERMANENT
    }
}
