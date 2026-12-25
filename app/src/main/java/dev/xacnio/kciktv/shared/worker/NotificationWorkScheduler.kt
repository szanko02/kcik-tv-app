/**
 * File: NotificationWorkScheduler.kt
 *
 * Description: Coordinates WorkManager periodic/one-time scheduling and inexact
 * AlarmManager.setAndAllowWhileIdle wakeups for app update checks and fast
 * battery-friendly followed live stream notifications.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.worker

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import java.util.concurrent.TimeUnit

object NotificationWorkScheduler {
    private const val TAG = "NotificationWorkScheduler"

    const val WORK_NAME_APP_UPDATE_CHECK = "kciktv_app_update_check"
    const val WORK_NAME_STREAM_LIVE_CHECK = "kciktv_stream_live_check"
    const val WORK_NAME_STREAM_LIVE_CHECK_ALARM = "kciktv_stream_live_check_alarm"
    const val WORK_NAME_STREAM_LIVE_CHECK_NOW = "kciktv_stream_live_check_now"
    const val KEY_TRIGGER_SOURCE = "trigger_source"

    private const val LEGACY_STREAM_NOTIFICATION_WORK = "StreamNotificationWork"
    private const val ALARM_REQUEST_CODE = 4205
    private const val MIN_ALARM_DELAY_MS = 60_000L

    private const val STATE_PREFS_NAME = "kciktv_live_notif_scheduler_state"
    private const val KEY_OWNER_KEY = "owner_key"
    private const val KEY_CONSECUTIVE_FAILURES = "consecutive_failures"
    private const val KEY_BACKOFF_UNTIL_MS = "backoff_until_ms"
    private const val KEY_LAST_ATTEMPT_MS = "last_attempt_ms"
    private const val KEY_HAS_FOLLOWED_KNOWN = "has_followed_known"
    private const val KEY_HAS_FOLLOWED = "has_followed"
    private const val KEY_HAS_FOLLOWED_UPDATED_AT_MS = "has_followed_updated_at_ms"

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
        val appContext = context.applicationContext
        try {
            val workManager = WorkManager.getInstance(appContext)
            workManager.cancelUniqueWork(LEGACY_STREAM_NOTIFICATION_WORK)

            if (!prefs.liveNotificationsEnabled || !prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
                cancelLiveStreamChecks(appContext)
                return
            }

            ensureOwnerState(appContext, prefs)
            val nowMs = System.currentTimeMillis()
            val powerSave = isPowerSaveMode(appContext)
            val effectiveInterval = LiveStreamNotificationPolicy.effectiveIntervalMinutes(
                requestedMinutes = prefs.liveNotificationsIntervalMinutes,
                isPowerSaveMode = powerSave
            )

            // Always keep a WorkManager periodic safety net (>= 15 min) so checks survive
            // reboots and OEM alarm throttling without needing RECEIVE_BOOT_COMPLETED.
            val periodicMinutes = effectiveInterval
                .coerceAtLeast(LiveStreamNotificationPolicy.WORK_MANAGER_MIN_INTERVAL_MINUTES)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodicRequest = PeriodicWorkRequestBuilder<StreamLiveNotificationWorker>(
                periodicMinutes.toLong(),
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_TRIGGER_SOURCE to CheckTriggerSource.PERIODIC.wireValue))
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME_STREAM_LIVE_CHECK,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest
            )

            if (LiveStreamNotificationPolicy.usesFastAlarm(effectiveInterval) &&
                NotificationChannels.canPostNotifications(appContext) &&
                getKnownHasFollowedChannels(appContext, nowMs) != false
            ) {
                scheduleNextFastAlarm(appContext, effectiveInterval, delayOverrideMs = null)
            } else {
                cancelFastAlarm(appContext)
                workManager.cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK_ALARM)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync live stream check work", e)
        }
    }

    fun cancelLiveStreamChecks(context: Context) {
        val appContext = context.applicationContext
        try {
            val workManager = WorkManager.getInstance(appContext)
            workManager.cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK)
            workManager.cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK_ALARM)
            workManager.cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK_NOW)
            cancelFastAlarm(appContext)
            clearBackoffState(appContext)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cancel live stream checks", e)
        }
    }

    fun triggerLiveCheckNow(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<StreamLiveNotificationWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_TRIGGER_SOURCE to CheckTriggerSource.MANUAL.wireValue))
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

    /**
     * Records whether the signed-in account follows at least one channel so polling
     * can be skipped when the user explicitly has zero followed channels.
     * Unknown state (never set or expired) continues polling normally.
     */
    fun updateHasFollowedChannels(context: Context, hasFollowed: Boolean) {
        val appContext = context.applicationContext
        updateHasFollowedChannels(appContext, hasFollowed, AppPreferences(appContext))
    }

    @SuppressLint("ApplySharedPref")
    fun updateHasFollowedChannels(context: Context, hasFollowed: Boolean, prefs: AppPreferences) {
        val appContext = context.applicationContext
        if (!prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) return
        val nowMs = System.currentTimeMillis()
        ensureOwnerState(appContext, prefs)
        val sp = statePrefs(appContext)
        val prevState = getKnownHasFollowedChannels(appContext, nowMs)
        sp.edit()
            .putBoolean(KEY_HAS_FOLLOWED_KNOWN, true)
            .putBoolean(KEY_HAS_FOLLOWED, hasFollowed)
            .putLong(KEY_HAS_FOLLOWED_UPDATED_AT_MS, nowMs)
            .apply()
        if (!hasFollowed) {
            cancelFastAlarm(appContext)
            try {
                WorkManager.getInstance(appContext)
                    .cancelUniqueWork(WORK_NAME_STREAM_LIVE_CHECK_ALARM)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to cancel alarm work for zero followed channels", e)
            }
        } else if (prevState == false && prefs.liveNotificationsEnabled) {
            syncLiveStreamCheck(appContext, prefs)
        }
    }

    @SuppressLint("ApplySharedPref")
    fun clearAccountState(context: Context, ownerKey: String? = null) {
        val editor = statePrefs(context.applicationContext).edit().clear()
        if (!ownerKey.isNullOrBlank()) {
            editor.putString(KEY_OWNER_KEY, ownerKey)
        }
        editor.commit()
    }

    internal fun shouldResetOwnerState(storedOwner: String?, currentOwner: String?): Boolean =
        storedOwner != currentOwner

    @SuppressLint("ApplySharedPref")
    internal fun ensureOwnerState(context: Context, prefs: AppPreferences): String? {
        val currentOwner = if (prefs.isLoggedIn) {
            PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
        } else {
            null
        }
        val sp = statePrefs(context.applicationContext)
        val storedOwner = sp.getString(KEY_OWNER_KEY, null)
        if (shouldResetOwnerState(storedOwner, currentOwner)) {
            val editor = sp.edit().clear()
            if (!currentOwner.isNullOrBlank()) {
                editor.putString(KEY_OWNER_KEY, currentOwner)
            }
            editor.commit()
        }
        return currentOwner
    }

    internal fun onFastAlarmFired(context: Context) {
        val appContext = context.applicationContext
        val prefs = AppPreferences(appContext)
        if (!prefs.liveNotificationsEnabled || !prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
            cancelLiveStreamChecks(appContext)
            return
        }
        ensureOwnerState(appContext, prefs)
        val nowMs = System.currentTimeMillis()
        if (!NotificationChannels.canPostNotifications(appContext) ||
            getKnownHasFollowedChannels(appContext, nowMs) == false
        ) {
            cancelFastAlarm(appContext)
            return
        }

        val effectiveInterval = LiveStreamNotificationPolicy.effectiveIntervalMinutes(
            requestedMinutes = prefs.liveNotificationsIntervalMinutes,
            isPowerSaveMode = isPowerSaveMode(appContext)
        )
        if (!LiveStreamNotificationPolicy.usesFastAlarm(effectiveInterval)) {
            cancelFastAlarm(appContext)
            return
        }

        val decision = evaluatePollState(
            context = appContext,
            prefs = prefs,
            triggerSource = CheckTriggerSource.ALARM,
            nowMs = nowMs,
            effectiveIntervalMinutes = effectiveInterval
        )
        if (!decision.shouldPoll) {
            if (decision.skipReason == SkipReason.BACKOFF_ACTIVE ||
                decision.skipReason == SkipReason.DUPLICATE_COOLDOWN
            ) {
                scheduleNextFastAlarm(
                    appContext,
                    effectiveInterval,
                    delayOverrideMs = decision.retryAfterMs
                )
            }
            return
        }

        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<StreamLiveNotificationWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_TRIGGER_SOURCE to CheckTriggerSource.ALARM.wireValue))
                .build()
            // Do not reschedule here: the worker re-arms the next alarm after executing so
            // offline periods wait silently on NetworkType.CONNECTED instead of waking every 5 min.
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                WORK_NAME_STREAM_LIVE_CHECK_ALARM,
                ExistingWorkPolicy.KEEP,
                request
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enqueue alarm-triggered live check", e)
            scheduleNextFastAlarm(appContext, effectiveInterval, delayOverrideMs = null)
        }
    }

    internal fun evaluatePollState(
        context: Context,
        prefs: AppPreferences,
        triggerSource: CheckTriggerSource,
        nowMs: Long,
        effectiveIntervalMinutes: Int
    ): PollDecision {
        ensureOwnerState(context, prefs)
        val sp = statePrefs(context)
        val hasFollowed = getKnownHasFollowedChannels(context, nowMs)
        return LiveStreamNotificationPolicy.evaluatePoll(
            enabled = prefs.liveNotificationsEnabled,
            isLoggedIn = prefs.isLoggedIn,
            hasAuthToken = !prefs.authToken.isNullOrBlank(),
            hasFollowedChannels = hasFollowed,
            triggerSource = triggerSource,
            nowMs = nowMs,
            lastAttemptMs = sp.getLong(KEY_LAST_ATTEMPT_MS, 0L),
            backoffUntilMs = sp.getLong(KEY_BACKOFF_UNTIL_MS, 0L),
            effectiveIntervalMinutes = effectiveIntervalMinutes
        )
    }

    @SuppressLint("ApplySharedPref")
    internal fun recordAttempt(context: Context, nowMs: Long, expectedOwnerKey: String? = null) {
        val sp = statePrefs(context.applicationContext)
        if (!expectedOwnerKey.isNullOrBlank() && sp.getString(KEY_OWNER_KEY, null) != expectedOwnerKey) {
            return
        }
        sp.edit()
            .putLong(KEY_LAST_ATTEMPT_MS, nowMs)
            .commit()
    }

    internal fun recordSuccess(context: Context, expectedOwnerKey: String? = null) {
        val sp = statePrefs(context.applicationContext)
        if (!expectedOwnerKey.isNullOrBlank() && sp.getString(KEY_OWNER_KEY, null) != expectedOwnerKey) {
            return
        }
        sp.edit()
            .putInt(KEY_CONSECUTIVE_FAILURES, 0)
            .putLong(KEY_BACKOFF_UNTIL_MS, 0L)
            .apply()
    }

    internal fun recordTransientFailure(
        context: Context,
        nowMs: Long,
        baseIntervalMinutes: Int,
        expectedOwnerKey: String? = null
    ): Long {
        val sp = statePrefs(context.applicationContext)
        if (!expectedOwnerKey.isNullOrBlank() && sp.getString(KEY_OWNER_KEY, null) != expectedOwnerKey) {
            return baseIntervalMinutes.toLong() * LiveStreamNotificationPolicy.MILLIS_PER_MINUTE
        }
        val nextFailures = sp.getInt(KEY_CONSECUTIVE_FAILURES, 0) + 1
        val backoffUntilMs = LiveStreamNotificationPolicy.nextBackoffUntilMs(
            nowMs = nowMs,
            baseIntervalMinutes = baseIntervalMinutes,
            consecutiveFailures = nextFailures
        )
        sp.edit()
            .putInt(KEY_CONSECUTIVE_FAILURES, nextFailures)
            .putLong(KEY_BACKOFF_UNTIL_MS, backoffUntilMs)
            .apply()
        return (backoffUntilMs - nowMs).coerceAtLeast(MIN_ALARM_DELAY_MS)
    }

    internal fun rescheduleAfterWork(
        context: Context,
        prefs: AppPreferences,
        delayOverrideMs: Long? = null
    ) {
        val appContext = context.applicationContext
        if (!prefs.liveNotificationsEnabled ||
            !prefs.isLoggedIn ||
            prefs.authToken.isNullOrBlank()
        ) {
            cancelFastAlarm(appContext)
            return
        }
        ensureOwnerState(appContext, prefs)
        if (!NotificationChannels.canPostNotifications(appContext) ||
            getKnownHasFollowedChannels(appContext, System.currentTimeMillis()) == false
        ) {
            cancelFastAlarm(appContext)
            return
        }

        val effectiveInterval = LiveStreamNotificationPolicy.effectiveIntervalMinutes(
            requestedMinutes = prefs.liveNotificationsIntervalMinutes,
            isPowerSaveMode = isPowerSaveMode(appContext)
        )
        if (LiveStreamNotificationPolicy.usesFastAlarm(effectiveInterval)) {
            scheduleNextFastAlarm(appContext, effectiveInterval, delayOverrideMs = delayOverrideMs)
        } else {
            cancelFastAlarm(appContext)
        }
    }

    internal fun isPowerSaveMode(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)
    }

    private fun scheduleNextFastAlarm(
        context: Context,
        effectiveIntervalMinutes: Int,
        delayOverrideMs: Long?
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val nowMs = System.currentTimeMillis()
        val sp = statePrefs(context)
        val storedBackoffRemaining = (sp.getLong(KEY_BACKOFF_UNTIL_MS, 0L) - nowMs)
            .takeIf { it in 1L..(LiveStreamNotificationPolicy.MAX_BACKOFF_MINUTES * LiveStreamNotificationPolicy.MILLIS_PER_MINUTE) }
        val defaultDelayMs = effectiveIntervalMinutes.toLong() * LiveStreamNotificationPolicy.MILLIS_PER_MINUTE
        val delayMs = (delayOverrideMs ?: storedBackoffRemaining ?: defaultDelayMs)
            .coerceAtLeast(MIN_ALARM_DELAY_MS)
        val triggerAtElapsed = SystemClock.elapsedRealtime() + delayMs
        val pendingIntent = buildAlarmPendingIntent(context)
        try {
            // Inexact Doze-friendly wakeup: requires no SCHEDULE_EXACT_ALARM permission on API 23-35.
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsed,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule live notification alarm", e)
        }
    }

    internal fun cancelFastAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            alarmManager.cancel(buildAlarmPendingIntent(context))
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel live notification alarm", e)
        }
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LiveNotificationAlarmReceiver::class.java).apply {
            action = LiveNotificationAlarmReceiver.ACTION_LIVE_CHECK_ALARM
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getKnownHasFollowedChannels(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean? {
        val sp = statePrefs(context)
        return LiveStreamNotificationPolicy.resolveHasFollowedState(
            known = sp.getBoolean(KEY_HAS_FOLLOWED_KNOWN, false),
            hasFollowed = sp.getBoolean(KEY_HAS_FOLLOWED, true),
            updatedAtMs = sp.getLong(KEY_HAS_FOLLOWED_UPDATED_AT_MS, 0L),
            nowMs = nowMs
        )
    }

    private fun clearBackoffState(context: Context) {
        statePrefs(context).edit()
            .putInt(KEY_CONSECUTIVE_FAILURES, 0)
            .putLong(KEY_BACKOFF_UNTIL_MS, 0L)
            .putLong(KEY_LAST_ATTEMPT_MS, 0L)
            .apply()
    }

    private fun statePrefs(context: Context) =
        context.getSharedPreferences(STATE_PREFS_NAME, Context.MODE_PRIVATE)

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
