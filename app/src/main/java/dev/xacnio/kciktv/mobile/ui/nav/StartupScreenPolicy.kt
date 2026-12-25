package dev.xacnio.kciktv.mobile.ui.nav

import java.util.Locale

/**
 * Pure-Kotlin policy for resolving the mobile app's cold-start initial screen.
 * Kept free of Android framework imports so it can be verified directly on the JVM.
 */
object StartupScreenPolicy {

    const val SCREEN_HOME = "home"
    const val SCREEN_FOLLOWING = "following"
    const val SCREEN_BROWSE = "browse"
    const val SCREEN_BROWSE_CATEGORIES = "browse_categories"
    const val SCREEN_BROWSE_CLIPS = "browse_clips"
    const val SCREEN_FEED = "feed"

    const val DEFAULT_SCREEN = SCREEN_HOME

    private const val ACTION_VIEW = "android.intent.action.VIEW"

    /**
     * Supported cold-start screen keys matching the persistent mobile navigation destinations.
     * Search is deliberately excluded because it is a translucent overlay above the active tab.
     */
    val SUPPORTED_SCREENS: List<String> = listOf(
        SCREEN_HOME,
        SCREEN_FOLLOWING,
        SCREEN_BROWSE,
        SCREEN_BROWSE_CATEGORIES,
        SCREEN_BROWSE_CLIPS,
        SCREEN_FEED
    )

    val VALID_SCREENS: Set<String> = SUPPORTED_SCREENS.toSet()

    fun normalize(raw: String?): String {
        val candidate = raw?.trim()?.lowercase(Locale.ROOT) ?: return DEFAULT_SCREEN
        return if (candidate in VALID_SCREENS) candidate else DEFAULT_SCREEN
    }

    fun availableScreens(isStreamFeedEnabled: Boolean): List<String> =
        if (isStreamFeedEnabled) {
            SUPPORTED_SCREENS
        } else {
            SUPPORTED_SCREENS.filterNot { it == SCREEN_FEED }
        }

    fun effectiveScreen(configuredKey: String?, isStreamFeedEnabled: Boolean): String {
        val normalized = normalize(configuredKey)
        return if (normalized == SCREEN_FEED && !isStreamFeedEnabled) {
            DEFAULT_SCREEN
        } else {
            normalized
        }
    }

    /**
     * Resolves which screen should be shown on cold start.
     *
     * Returns `null` when an explicit deep-link or channel notification launch intent is present
     * so the startup preference never overrides incoming navigation intents. Falls back to
     * [SCREEN_HOME] if a feature-gated tab such as [SCREEN_FEED] is configured while disabled.
     */
    fun resolveInitialScreen(
        configuredKey: String?,
        hasExplicitLaunchIntent: Boolean,
        isStreamFeedEnabled: Boolean
    ): String? {
        if (hasExplicitLaunchIntent) return null
        return effectiveScreen(configuredKey, isStreamFeedEnabled)
    }

    /**
     * Detects whether a launch intent targets an explicit channel, notification sheet, or deep-link destination.
     */
    fun hasExplicitLaunchIntent(
        action: String?,
        dataString: String?,
        deepLinkUrl: String?,
        openChannelSlug: String?,
        openMentions: Boolean = false,
        openUpdateCheck: Boolean = false
    ): Boolean {
        if (openMentions || openUpdateCheck) return true
        if (!openChannelSlug.isNullOrBlank()) return true
        if (!deepLinkUrl.isNullOrBlank()) return true
        if (action == ACTION_VIEW && !dataString.isNullOrBlank()) return true
        return false
    }
}
