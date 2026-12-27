/**
 * File: StreamLiveNotificationWorker.kt
 *
 * Description: Background WorkManager worker that polls followed live channels
 * via a single lightweight API call, adapts to Battery Saver and consecutive
 * errors with exponential backoff, and posts notifications when non-muted
 * streamers go live.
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
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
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
        internal const val LIVE_SUMMARY_NOTIFICATION_ID = 900_100
        private val pollMutex = Mutex()
    }

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result = pollMutex.withLock {
        val prefs = AppPreferences(applicationContext)
        val token = prefs.authToken
        if (!prefs.liveNotificationsEnabled || !prefs.isLoggedIn || token.isNullOrBlank()) {
            NotificationWorkScheduler.cancelLiveStreamChecks(applicationContext)
            return@withLock Result.success()
        }
        if (!NotificationChannels.canPostNotifications(applicationContext)) {
            NotificationWorkScheduler.rescheduleAfterWork(applicationContext, prefs)
            return@withLock Result.success()
        }

        val triggerSource = CheckTriggerSource.fromWireValue(
            inputData.getString(NotificationWorkScheduler.KEY_TRIGGER_SOURCE)
        )
        val effectiveInterval = LiveStreamNotificationPolicy.effectiveIntervalMinutes(
            requestedMinutes = prefs.liveNotificationsIntervalMinutes,
            isPowerSaveMode = NotificationWorkScheduler.isPowerSaveMode(applicationContext)
        )
        val nowMs = System.currentTimeMillis()
        val pollDecision = NotificationWorkScheduler.evaluatePollState(
            context = applicationContext,
            prefs = prefs,
            triggerSource = triggerSource,
            nowMs = nowMs,
            effectiveIntervalMinutes = effectiveInterval
        )
        if (!pollDecision.shouldPoll) {
            if (triggerSource == CheckTriggerSource.ALARM) {
                val override = pollDecision.retryAfterMs.takeIf { it > 0L }
                NotificationWorkScheduler.rescheduleAfterWork(applicationContext, prefs, override)
            } else if (pollDecision.skipReason != SkipReason.BACKOFF_ACTIVE &&
                pollDecision.skipReason != SkipReason.DUPLICATE_COOLDOWN
            ) {
                NotificationWorkScheduler.cancelFastAlarm(applicationContext)
            }
            return@withLock Result.success()
        }

        if (prefs.authToken != token || !prefs.liveNotificationsEnabled) {
            NotificationWorkScheduler.rescheduleAfterWork(applicationContext, prefs)
            return@withLock Result.success()
        }

        val ownerKey = PreloadCache.accountOwnerKey(prefs.userId, prefs.username, token)
        NotificationWorkScheduler.recordAttempt(applicationContext, nowMs, ownerKey)

        // Critical for cold background worker process: apply proxy settings before any network call.
        RetrofitClient.refreshProxy(prefs)

        val result = ChannelRepository().getFollowingLiveStreamsForNotifications(token)
        withContext(Dispatchers.Main.immediate) {
            // A response for an account that was switched out must not affect the new account.
            if (prefs.authToken != token || !prefs.liveNotificationsEnabled) {
                NotificationWorkScheduler.rescheduleAfterWork(applicationContext, prefs)
                return@withContext Result.success()
            }

            val failure = result.exceptionOrNull()
            if (failure != null) {
                Log.w(TAG, "Following live streams check failed", failure)
                return@withContext when (resolveLiveCheckFailureAction(failure)) {
                    LiveCheckFailureAction.CANCEL_ALL -> {
                        NotificationWorkScheduler.cancelLiveStreamChecks(applicationContext)
                        Result.failure()
                    }
                    LiveCheckFailureAction.BACKOFF_AND_RESCHEDULE_ALARM -> {
                        val backoffDelayMs = NotificationWorkScheduler.recordTransientFailure(
                            context = applicationContext,
                            nowMs = System.currentTimeMillis(),
                            baseIntervalMinutes = effectiveInterval,
                            expectedOwnerKey = ownerKey
                        )
                        // Return success so WorkManager does not run its 30s retry loop and drain battery.
                        NotificationWorkScheduler.rescheduleAfterWork(
                            applicationContext,
                            prefs,
                            delayOverrideMs = backoffDelayMs
                        )
                        Result.success()
                    }
                    LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY -> {
                        // Do not re-arm the fast alarm chain on permanent/ambiguous HTTP errors (400/403/404);
                        // keep WorkManager's periodic safety net alive with exponential backoff.
                        NotificationWorkScheduler.recordTransientFailure(
                            context = applicationContext,
                            nowMs = System.currentTimeMillis(),
                            baseIntervalMinutes = effectiveInterval.coerceAtLeast(
                                LiveStreamNotificationPolicy.WORK_MANAGER_MIN_INTERVAL_MINUTES
                            ),
                            expectedOwnerKey = ownerKey
                        )
                        NotificationWorkScheduler.cancelFastAlarm(applicationContext)
                        Result.failure()
                    }
                }
            }

            NotificationWorkScheduler.recordSuccess(applicationContext, ownerKey)
            notifyNewLiveStreams(prefs, token, result.getOrThrow())
            NotificationWorkScheduler.rescheduleAfterWork(applicationContext, prefs)
            Result.success()
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyNewLiveStreams(
        prefs: AppPreferences,
        expectedToken: String,
        allChannels: List<ChannelItem>
    ) {
        if (prefs.authToken != expectedToken || !prefs.liveNotificationsEnabled) {
            return
        }
        val liveSnapshots = allChannels
            .filter { it.isLive && it.slug.isNotBlank() }
            .map { it.toLiveChannelSnapshot() }

        val diff = LiveStreamNotificationPolicy.diffNewlyLive(
            liveChannels = liveSnapshots,
            previouslyNotifiedKeys = prefs.notifiedLiveSessions,
            mutedSlugs = prefs.liveNotificationsMutedSlugs
        )

        if (prefs.authToken != expectedToken || !prefs.liveNotificationsEnabled) {
            return
        }
        prefs.notifiedLiveSessions = diff.nextNotifiedKeys

        if (diff.toNotify.isEmpty()) {
            return
        }

        NotificationChannels.ensureChannels(applicationContext)
        val manager = NotificationManagerCompat.from(applicationContext)
        val accentColor = ThemeEngine.resolveAccentColor(applicationContext, prefs)
        val postedEntries = mutableListOf<NotificationGroupHelper.GroupEntry>()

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
                    .setColor(accentColor)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setGroup(LIVE_GROUP_KEY)
                    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .build()

                manager.notify(notificationId, notification)
                postedEntries.add(NotificationGroupHelper.GroupEntry(title = title, text = body))
            } catch (se: SecurityException) {
                Log.w(TAG, "Missing notification permission while posting live alert for ${snap.slug}", se)
                break
            } catch (e: Exception) {
                Log.e(TAG, "Failed to post live notification for ${snap.slug}", e)
            }
        }

        if (postedEntries.isNotEmpty()) {
            val summaryIntent = Intent(applicationContext, MobilePlayerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val summaryPendingIntent = PendingIntent.getActivity(
                applicationContext,
                LIVE_SUMMARY_NOTIFICATION_ID,
                summaryIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            NotificationGroupHelper.postSummaryIfNeeded(
                context = applicationContext,
                channelId = NotificationChannels.CHANNEL_LIVE_STREAMS,
                groupKey = LIVE_GROUP_KEY,
                summaryId = LIVE_SUMMARY_NOTIFICATION_ID,
                summaryTitle = applicationContext.getString(R.string.notif_live_group_title),
                summaryCountFormatter = { count ->
                    applicationContext.getString(R.string.notif_live_group_summary, count)
                },
                accentColor = accentColor,
                contentIntent = summaryPendingIntent,
                category = NotificationCompat.CATEGORY_RECOMMENDATION,
                fallbackEntries = postedEntries
            )
        }
    }

    internal fun notificationIdForSlug(slug: String): Int {
        val hash = slug.trim().lowercase(Locale.ROOT).hashCode()
        return (hash and 0x0FFFFFFF) or 0x10000000
    }
}

internal enum class LiveCheckFailure { UNAUTHORIZED, TRANSIENT, PERMANENT }

internal enum class LiveCheckFailureAction {
    CANCEL_ALL,
    BACKOFF_AND_RESCHEDULE_ALARM,
    BACKOFF_AND_KEEP_PERIODIC_ONLY
}

internal fun classifyLiveCheckFailure(failure: Throwable): LiveCheckFailure {
    val status = (failure as? HttpException)?.code()
    return when {
        status == 401 -> LiveCheckFailure.UNAUTHORIZED
        status == 408 || status == 429 || (status != null && status in 500..599) || failure is IOException ->
            LiveCheckFailure.TRANSIENT
        else -> LiveCheckFailure.PERMANENT
    }
}

internal fun resolveLiveCheckFailureAction(failure: Throwable): LiveCheckFailureAction =
    when (classifyLiveCheckFailure(failure)) {
        LiveCheckFailure.UNAUTHORIZED -> LiveCheckFailureAction.CANCEL_ALL
        LiveCheckFailure.TRANSIENT -> LiveCheckFailureAction.BACKOFF_AND_RESCHEDULE_ALARM
        LiveCheckFailure.PERMANENT -> LiveCheckFailureAction.BACKOFF_AND_KEEP_PERIODIC_ONLY
    }
