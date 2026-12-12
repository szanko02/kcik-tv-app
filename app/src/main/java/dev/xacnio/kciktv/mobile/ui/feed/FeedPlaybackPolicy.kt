package dev.xacnio.kciktv.mobile.ui.feed

/**
 * Pure-Kotlin lifecycle/session guards for StreamFeedManager (FEED-1) and
 * one-shot clip resume tracking for ClipFeedManager (FEED-2).
 */
object FeedPlaybackPolicy {

    fun shouldApplyStreamFetchResult(
        requestSessionId: Long,
        currentSessionId: Long,
        isFeedVisible: Boolean,
        requestedPosition: Int,
        currentPosition: Int,
        requestedSlug: String,
        currentSlugAtPosition: String?,
        isSamePlayerInstance: Boolean,
        isPlayerAssignedToPosition: Boolean
    ): Boolean =
        requestSessionId == currentSessionId &&
            isFeedVisible &&
            requestedPosition == currentPosition &&
            requestedSlug == currentSlugAtPosition &&
            isSamePlayerInstance &&
            isPlayerAssignedToPosition

    fun shouldApplyStreamPreloadResult(
        requestSessionId: Long,
        currentSessionId: Long,
        isFeedVisible: Boolean,
        requestedPosition: Int,
        requestedSlug: String,
        currentSlugAtPosition: String?,
        isSamePlayerInstance: Boolean,
        playerAssignedPosition: Int
    ): Boolean =
        requestSessionId == currentSessionId &&
            isFeedVisible &&
            requestedSlug == currentSlugAtPosition &&
            isSamePlayerInstance &&
            playerAssignedPosition == requestedPosition

    /**
     * Tracks a single pending resume position across pauseAndHideFeed() -> resumeFeed()
     * so clips resume where the user left off instead of restarting from 0ms.
     */
    class ClipFeedResumeTracker {
        var pendingClipId: String? = null
            private set
        var pendingPositionMs: Long = 0L
            private set

        fun save(clipId: String?, positionMs: Long) {
            if (!clipId.isNullOrBlank() && positionMs > 0L) {
                pendingClipId = clipId
                pendingPositionMs = positionMs
            } else {
                clear()
            }
        }

        fun onActiveClipChanged(activeClipId: String?) {
            if (pendingClipId != null && pendingClipId != activeClipId) {
                clear()
            }
        }

        fun consumeForClip(clipId: String?): Long? {
            if (clipId != null && clipId == pendingClipId && pendingPositionMs > 0L) {
                val pos = pendingPositionMs
                clear()
                return pos
            }
            return null
        }

        fun clear() {
            pendingClipId = null
            pendingPositionMs = 0L
        }
    }
}
