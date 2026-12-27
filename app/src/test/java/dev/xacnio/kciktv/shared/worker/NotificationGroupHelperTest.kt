package dev.xacnio.kciktv.shared.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationGroupHelperTest {

    @Test
    fun shouldPostGroupSummary_requiresAtLeastTwoChildren() {
        assertFalse(NotificationGroupHelper.shouldPostGroupSummary(0))
        assertFalse(NotificationGroupHelper.shouldPostGroupSummary(1))
        assertTrue(NotificationGroupHelper.shouldPostGroupSummary(2))
        assertTrue(NotificationGroupHelper.shouldPostGroupSummary(5))
    }

    @Test
    fun formatInboxLines_formatsTrimsAndCapsToMaxLines() {
        val entries = listOf(
            NotificationGroupHelper.GroupEntry("Alpha is live", "Playing CS2"),
            NotificationGroupHelper.GroupEntry("Beta is live", ""),
            NotificationGroupHelper.GroupEntry("", "Just chatting"),
            NotificationGroupHelper.GroupEntry("   ", "   "),
            NotificationGroupHelper.GroupEntry("Gamma is live", "IRL"),
            NotificationGroupHelper.GroupEntry("Delta is live", "Dota 2"),
            NotificationGroupHelper.GroupEntry("Epsilon is live", "Overflow")
        )

        val lines = NotificationGroupHelper.formatInboxLines(entries, maxLines = 5)
        assertEquals(
            listOf(
                "Alpha is live — Playing CS2",
                "Beta is live",
                "Just chatting",
                "Gamma is live — IRL",
                "Delta is live — Dota 2"
            ),
            lines
        )
    }

    @Test
    fun summaryIds_doNotCollideWithChildIdRanges() {
        val liveSummary = StreamLiveNotificationWorker.LIVE_SUMMARY_NOTIFICATION_ID
        val mentionSummary = dev.xacnio.kciktv.mobile.ui.chat.MentionsManager.MENTION_SUMMARY_NOTIFICATION_ID
        assertNotEquals(liveSummary, mentionSummary)
        assertTrue(liveSummary < 0x10000000)
        assertTrue(mentionSummary < 0x10000000)
    }
}
