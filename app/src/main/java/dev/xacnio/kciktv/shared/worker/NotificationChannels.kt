/**
 * File: NotificationChannels.kt
 *
 * Description: Notification channel registration and posting-permission checks for
 * background app update checks and followed live stream notifications.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.xacnio.kciktv.R

object NotificationChannels {
    const val CHANNEL_UPDATES = "kciktv_updates"
    const val CHANNEL_LIVE_STREAMS = "kciktv_live_streams"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
            setShowBadge(false)
        }

        val liveStreamsChannel = NotificationChannel(
            CHANNEL_LIVE_STREAMS,
            context.getString(R.string.notif_channel_live_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_live_desc)
            setShowBadge(true)
        }

        manager.createNotificationChannel(updatesChannel)
        manager.createNotificationChannel(liveStreamsChannel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }
}
