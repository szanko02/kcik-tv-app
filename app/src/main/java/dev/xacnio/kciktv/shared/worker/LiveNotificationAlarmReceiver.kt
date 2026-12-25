/**
 * File: LiveNotificationAlarmReceiver.kt
 *
 * Description: Lightweight non-exported BroadcastReceiver triggered by inexact
 * AlarmManager.setAndAllowWhileIdle wakeups for sub-15-minute (5/10 min) followed
 * live stream notification checks without requiring SCHEDULE_EXACT_ALARM.
 */
package dev.xacnio.kciktv.shared.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class LiveNotificationAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_LIVE_CHECK_ALARM = "dev.xacnio.kciktv.action.LIVE_STREAM_CHECK_ALARM"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_LIVE_CHECK_ALARM) return
        NotificationWorkScheduler.onFastAlarmFired(context.applicationContext)
    }
}
