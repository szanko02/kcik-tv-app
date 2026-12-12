package dev.xacnio.kciktv.shared.ui.tv

/**
 * Pure-Kotlin policy for the Android TV 18+ mature content warning gate and pending zap/resume reconciliation.
 */
object TvMatureGatePolicy {
    enum class ResumePlaybackAction {
        NONE,
        SHOW_MATURE_WARNING,
        LOAD_SELECTED_CHANNEL,
        RESUME_LOADED_PLAYER
    }

    fun shouldShowMatureWarning(
        isChannelMature: Boolean,
        hideMatureWarningPref: Boolean,
        isAcceptedForSession: Boolean
    ): Boolean = isChannelMature && !hideMatureWarningPref && !isAcceptedForSession

    fun shouldSkipMatureOnInitialLoad(
        hideMatureWarningPref: Boolean,
        isAcceptedForSession: Boolean
    ): Boolean = !hideMatureWarningPref && !isAcceptedForSession

    /**
     * Only the transient channel info banner may be auto-dismissed by the info hide timer.
     * Modal states such as MATURE_WARNING must never be dismissed by it.
     */
    fun shouldAutoHideInfoOverlay(activeMenuName: String): Boolean = activeMenuName == "INFO"

    /**
     * Returns true only when CH+/CH- from the mature warning screen resolves to a different
     * channel (or exits VOD back to live), preventing premature dismissal in Search or single-channel lists.
     */
    fun canZapFromMatureWarning(
        targetChannelIndex: Int?,
        currentChannelIndex: Int,
        isVodPlaybackActive: Boolean
    ): Boolean = targetChannelIndex != null && (targetChannelIndex != currentChannelIndex || isVodPlaybackActive)

    /**
     * Reconciles TV Activity resume state when an in-flight zap delay or mature gate was cancelled by onStop().
     */
    fun resolveResumePlaybackAction(
        isVodPlaybackActive: Boolean,
        isMatureWarningVisible: Boolean,
        isUserPaused: Boolean,
        selectedChannelSlug: String?,
        selectedChannelIsLive: Boolean,
        selectedChannelIsMature: Boolean,
        hideMatureWarningPref: Boolean,
        isMatureAcceptedForSession: Boolean,
        loadedLiveSourceSlug: String?,
        pendingChannelSlug: String?,
        pendingMatureGateSlug: String?
    ): ResumePlaybackAction {
        if (isVodPlaybackActive) {
            return if (!isMatureWarningVisible && !isUserPaused) {
                ResumePlaybackAction.RESUME_LOADED_PLAYER
            } else {
                ResumePlaybackAction.NONE
            }
        }
        if (selectedChannelSlug.isNullOrBlank()) return ResumePlaybackAction.NONE

        val requiresMatureGate = shouldShowMatureWarning(
            isChannelMature = selectedChannelIsMature,
            hideMatureWarningPref = hideMatureWarningPref,
            isAcceptedForSession = isMatureAcceptedForSession
        )
        if (requiresMatureGate) {
            return if (isMatureWarningVisible) {
                ResumePlaybackAction.NONE
            } else {
                ResumePlaybackAction.SHOW_MATURE_WARNING
            }
        }

        if (isMatureWarningVisible) return ResumePlaybackAction.NONE
        if (!selectedChannelIsLive) return ResumePlaybackAction.NONE

        val needsSourceLoad = pendingChannelSlug != null ||
            pendingMatureGateSlug == selectedChannelSlug ||
            loadedLiveSourceSlug != selectedChannelSlug
        if (needsSourceLoad) {
            return ResumePlaybackAction.LOAD_SELECTED_CHANNEL
        }

        return if (!isUserPaused) {
            ResumePlaybackAction.RESUME_LOADED_PLAYER
        } else {
            ResumePlaybackAction.NONE
        }
    }
}
