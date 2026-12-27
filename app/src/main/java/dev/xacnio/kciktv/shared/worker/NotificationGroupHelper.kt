package dev.xacnio.kciktv.shared.worker

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.xacnio.kciktv.R

/**
 * Bundles stacked notifications of the same group under a single expandable Android
 * Notification Group summary card once 2 or more child notifications are active.
 */
object NotificationGroupHelper {

    private const val TAG = "NotificationGroupHelper"
    const val MIN_CHILDREN_FOR_SUMMARY = 2
    const val MAX_INBOX_LINES = 5

    data class GroupEntry(
        val title: String,
        val text: String
    )

    internal fun shouldPostGroupSummary(activeChildCount: Int): Boolean {
        return activeChildCount >= MIN_CHILDREN_FOR_SUMMARY
    }

    internal fun formatInboxLines(entries: List<GroupEntry>, maxLines: Int = MAX_INBOX_LINES): List<String> {
        val result = ArrayList<String>(minOf(entries.size, maxLines))
        for (entry in entries) {
            if (result.size >= maxLines) break
            val t = entry.title.trim()
            val b = entry.text.trim()
            val line = when {
                t.isNotEmpty() && b.isNotEmpty() -> "$t — $b"
                t.isNotEmpty() -> t
                b.isNotEmpty() -> b
                else -> ""
            }
            if (line.isNotEmpty()) {
                result.add(line)
            }
        }
        return result
    }

    @SuppressLint("MissingPermission")
    fun postSummaryIfNeeded(
        context: Context,
        channelId: String,
        groupKey: String,
        summaryId: Int,
        summaryTitle: String,
        summaryCountFormatter: (Int) -> String,
        accentColor: Int,
        contentIntent: PendingIntent,
        category: String,
        fallbackEntries: List<GroupEntry> = emptyList()
    ) {
        try {
            val sysManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val activeChildren = sysManager?.activeNotifications
                ?.filter { sbn ->
                    sbn.id != summaryId &&
                        sbn.notification.group == groupKey &&
                        (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
                }
                ?.sortedByDescending { it.postTime }
                .orEmpty()

            val entries = if (activeChildren.isNotEmpty()) {
                activeChildren.map { sbn ->
                    val extras = sbn.notification.extras
                    val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                    val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                    GroupEntry(title = title, text = text)
                }
            } else {
                fallbackEntries
            }

            val totalCount = maxOf(activeChildren.size, entries.size)
            if (!shouldPostGroupSummary(totalCount)) {
                return
            }

            val summaryText = summaryCountFormatter(totalCount)
            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle(summaryTitle)
                .setSummaryText(summaryText)
            formatInboxLines(entries).forEach { line ->
                inboxStyle.addLine(line)
            }

            val summaryNotification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(accentColor)
                .setContentTitle(summaryTitle)
                .setContentText(summaryText)
                .setStyle(inboxStyle)
                .setNumber(totalCount)
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setCategory(category)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setGroup(groupKey)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .build()

            NotificationManagerCompat.from(context).notify(summaryId, summaryNotification)
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing notification permission while posting group summary for $groupKey", se)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post group summary for $groupKey", e)
        }
    }
}
