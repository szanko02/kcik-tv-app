/**
 * File: SettingsNewBadgePolicy.kt
 *
 * Description: Pure Kotlin policy for ReTwitch-style "NEW" badges on settings categories and items.
 * Tracks which versionCode introduced each setting and computes unseen state without Android deps.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.ui.settings

import java.util.Locale

data class FeatureBadgeSpec(
    val featureKey: String,
    val categoryKey: String,
    val introducedVersionCode: Int
)

object SettingsNewBadgePolicy {

    /**
     * Baseline versionCode for the current feature release wave.
     * Keep `<= BuildConfig.VERSION_CODE` so NEW badges render and dismiss cleanly.
     */
    const val CURRENT_RELEASE_VERSION_CODE = 309

    // Settings categories matching SettingsPanelManager (ReTwitch-style hierarchy)
    const val CATEGORY_PLAYER = "player"
    const val SUBCATEGORY_PLAYER_BUTTONS = "player_buttons"
    const val SUBCATEGORY_PLAYER_GESTURES = "player_gestures"
    const val SUBCATEGORY_PLAYER_FULLSCREEN = "player_fullscreen"
    const val CATEGORY_CHAT = "chat"
    const val CATEGORY_APPEARANCE = "appearance"
    const val CATEGORY_NOTIFICATIONS = "notifications"
    const val CATEGORY_THIRD_PARTY = "third_party"
    const val CATEGORY_APP = "app"
    const val CATEGORY_ADVANCED = "advanced"

    val SUBCATEGORIES_BY_PARENT: Map<String, List<String>> = mapOf(
        CATEGORY_PLAYER to listOf(
            SUBCATEGORY_PLAYER_BUTTONS,
            SUBCATEGORY_PLAYER_GESTURES,
            SUBCATEGORY_PLAYER_FULLSCREEN
        )
    )

    // Feature keys introduced in the current release wave
    const val FEATURE_STARTUP_SCREEN = "startup_screen"
    const val FEATURE_AUTO_RELOAD_STALL = "auto_reload_stall"
    const val FEATURE_SCREEN_OFF_STALLED = "screen_off_stalled"
    const val FEATURE_NO_MINI_PLAYER = "no_mini_player"
    const val FEATURE_MINI_PLAYER_SWIPE_CLOSE = "mini_player_swipe_close"
    const val FEATURE_FULLSCREEN_BATTERY_BADGE = "fullscreen_battery_badge"
    const val FEATURE_SHOW_CHATTERS_COUNT = "show_chatters_count"
    const val FEATURE_PLAYER_GESTURES = "player_gestures"
    const val FEATURE_DEFAULT_QUALITY_NETWORK = "default_quality_network"
    const val FEATURE_NORMAL_LATENCY = "normal_latency"
    const val FEATURE_LATENCY_LABEL = "latency_label"
    const val FEATURE_PLAYER_REFRESH_BUTTON = "player_refresh_button"
    const val FEATURE_LIVE_NOTIFICATIONS_5M = "live_notifications_5m"
    const val FEATURE_CHAT_ALTERNATING_ROWS = "chat_alternating_rows"
    const val FEATURE_CHAT_COLORED_ME = "chat_colored_me"
    const val FEATURE_CHAT_BLACKLIST = "chat_blacklist"
    const val FEATURE_CHAT_NOISE_FILTERS = "chat_noise_filters"
    const val FEATURE_CHAT_HIGHLIGHT_WORDS = "chat_highlight_words"
    const val FEATURE_CHAT_LINK_QOL = "chat_link_qol"

    val DEFAULT_REGISTRY: List<FeatureBadgeSpec> = listOf(
        // Appearance & Navigation
        FeatureBadgeSpec(FEATURE_STARTUP_SCREEN, CATEGORY_APPEARANCE, CURRENT_RELEASE_VERSION_CODE),

        // Player (root: Quality on start & Playback)
        FeatureBadgeSpec(FEATURE_DEFAULT_QUALITY_NETWORK, CATEGORY_PLAYER, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_NORMAL_LATENCY, CATEGORY_PLAYER, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_AUTO_RELOAD_STALL, CATEGORY_PLAYER, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_SCREEN_OFF_STALLED, CATEGORY_PLAYER, CURRENT_RELEASE_VERSION_CODE),

        // Player -> Buttons & readouts
        FeatureBadgeSpec(FEATURE_PLAYER_REFRESH_BUTTON, SUBCATEGORY_PLAYER_BUTTONS, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_LATENCY_LABEL, SUBCATEGORY_PLAYER_BUTTONS, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_FULLSCREEN_BATTERY_BADGE, SUBCATEGORY_PLAYER_BUTTONS, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_SHOW_CHATTERS_COUNT, SUBCATEGORY_PLAYER_BUTTONS, CURRENT_RELEASE_VERSION_CODE),

        // Player -> Gestures & mini-player
        FeatureBadgeSpec(FEATURE_PLAYER_GESTURES, SUBCATEGORY_PLAYER_GESTURES, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_NO_MINI_PLAYER, SUBCATEGORY_PLAYER_GESTURES, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_MINI_PLAYER_SWIPE_CLOSE, SUBCATEGORY_PLAYER_GESTURES, CURRENT_RELEASE_VERSION_CODE),

        // Chat
        FeatureBadgeSpec(FEATURE_CHAT_NOISE_FILTERS, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_CHAT_HIGHLIGHT_WORDS, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_CHAT_LINK_QOL, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_CHAT_ALTERNATING_ROWS, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_CHAT_COLORED_ME, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),
        FeatureBadgeSpec(FEATURE_CHAT_BLACKLIST, CATEGORY_CHAT, CURRENT_RELEASE_VERSION_CODE),

        // Notifications
        FeatureBadgeSpec(FEATURE_LIVE_NOTIFICATIONS_5M, CATEGORY_NOTIFICATIONS, CURRENT_RELEASE_VERSION_CODE)
    )

    private val defaultByFeatureKey: Map<String, FeatureBadgeSpec> =
        DEFAULT_REGISTRY.associateBy { normalizeKey(it.featureKey) }

    fun normalizeKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().lowercase(Locale.ROOT)
    }

    /**
     * Resolves the stored `last_seen_settings_version_code` baseline on app launch.
     * - If already persisted (> 0), keeps it unchanged so unseen badges stay visible until dismissed.
     * - On a fresh install, returns [currentVersionCode] so users are not spammed with NEW badges.
     * - On an upgrade from an older app version that lacked this pref, returns
     *   `(currentVersionCode - 1).coerceAtLeast(1)` so only the new release's features light up.
     */
    fun resolveBaselineVersionCodeForLaunch(
        storedLastSeenVersionCode: Int,
        currentVersionCode: Int,
        isExistingInstallUpgrade: Boolean,
        registry: List<FeatureBadgeSpec> = DEFAULT_REGISTRY
    ): Int {
        if (storedLastSeenVersionCode > 0) return storedLastSeenVersionCode
        val safeCurrent = currentVersionCode.coerceAtLeast(1)
        return if (isExistingInstallUpgrade) {
            val anchor = latestIntroducedVersionCode(safeCurrent, registry) ?: safeCurrent
            (minOf(safeCurrent, anchor) - 1).coerceAtLeast(1)
        } else {
            safeCurrent
        }
    }

    /**
     * Returns true when [featureKey] should display a "NEW" badge.
     *
     * Rules:
     * - Unknown or dismissed keys always return false.
     * - Features with `introducedVersionCode > currentVersionCode` return false.
     * - On fresh install (`lastSeenVersionCode <= 0`), returns false by default to avoid spamming
     *   badges, or true only for the latest shipped release wave if [showCurrentReleaseOnFreshInstall] is true.
     * - On upgrade (`lastSeenVersionCode > 0`), returns true iff `introducedVersionCode > lastSeenVersionCode`.
     */
    fun isFeatureNew(
        featureKey: String,
        lastSeenVersionCode: Int,
        dismissedKeys: Set<String>,
        currentVersionCode: Int = Int.MAX_VALUE,
        showCurrentReleaseOnFreshInstall: Boolean = false,
        registry: List<FeatureBadgeSpec> = DEFAULT_REGISTRY
    ): Boolean {
        val normalizedFeature = normalizeKey(featureKey)
        if (normalizedFeature.isEmpty()) return false

        val spec = findSpec(normalizedFeature, registry) ?: return false
        if (spec.introducedVersionCode > currentVersionCode) return false
        if (isDismissed(normalizedFeature, dismissedKeys)) return false

        return if (lastSeenVersionCode <= 0) {
            if (!showCurrentReleaseOnFreshInstall) {
                false
            } else {
                val latestVersion = latestIntroducedVersionCode(currentVersionCode, registry)
                latestVersion != null && spec.introducedVersionCode == latestVersion
            }
        } else {
            spec.introducedVersionCode > lastSeenVersionCode
        }
    }

    /**
     * Returns true if any feature registered under [categoryKey] (and optionally its subcategories)
     * should currently display a "NEW" badge.
     */
    fun isCategoryNew(
        categoryKey: String,
        lastSeenVersionCode: Int,
        dismissedKeys: Set<String>,
        currentVersionCode: Int = Int.MAX_VALUE,
        showCurrentReleaseOnFreshInstall: Boolean = false,
        registry: List<FeatureBadgeSpec> = DEFAULT_REGISTRY,
        includeSubcategories: Boolean = true
    ): Boolean {
        val normalizedCategory = normalizeKey(categoryKey)
        if (normalizedCategory.isEmpty()) return false
        val scope = resolveCategoryScope(normalizedCategory, includeSubcategories)

        return registry.any { spec ->
            normalizeKey(spec.categoryKey) in scope &&
                isFeatureNew(
                    featureKey = spec.featureKey,
                    lastSeenVersionCode = lastSeenVersionCode,
                    dismissedKeys = dismissedKeys,
                    currentVersionCode = currentVersionCode,
                    showCurrentReleaseOnFreshInstall = showCurrentReleaseOnFreshInstall,
                    registry = registry
                )
        }
    }

    /**
     * Returns the list of unseen feature keys belonging to [categoryKey] (and optionally its subcategories)
     * in registry order.
     */
    fun unseenFeaturesInCategory(
        categoryKey: String,
        lastSeenVersionCode: Int,
        dismissedKeys: Set<String>,
        currentVersionCode: Int = Int.MAX_VALUE,
        showCurrentReleaseOnFreshInstall: Boolean = false,
        registry: List<FeatureBadgeSpec> = DEFAULT_REGISTRY,
        includeSubcategories: Boolean = true
    ): List<String> {
        val normalizedCategory = normalizeKey(categoryKey)
        if (normalizedCategory.isEmpty()) return emptyList()
        val scope = resolveCategoryScope(normalizedCategory, includeSubcategories)

        return registry
            .filter { spec ->
                normalizeKey(spec.categoryKey) in scope &&
                    isFeatureNew(
                        featureKey = spec.featureKey,
                        lastSeenVersionCode = lastSeenVersionCode,
                        dismissedKeys = dismissedKeys,
                        currentVersionCode = currentVersionCode,
                        showCurrentReleaseOnFreshInstall = showCurrentReleaseOnFreshInstall,
                        registry = registry
                    )
            }
            .map { it.featureKey }
    }

    /**
     * Returns a new set containing [dismissedKeys] plus all shipped features in [categoryKey]
     * (and optionally its subcategories). Features scheduled above [currentVersionCode] are not
     * dismissed prematurely.
     */
    fun markCategorySeen(
        categoryKey: String,
        dismissedKeys: Set<String>,
        currentVersionCode: Int = Int.MAX_VALUE,
        registry: List<FeatureBadgeSpec> = DEFAULT_REGISTRY,
        includeSubcategories: Boolean = true
    ): Set<String> {
        val normalizedCategory = normalizeKey(categoryKey)
        if (normalizedCategory.isEmpty()) return LinkedHashSet(dismissedKeys)
        val scope = resolveCategoryScope(normalizedCategory, includeSubcategories)

        val updated = LinkedHashSet(dismissedKeys)
        for (spec in registry) {
            if (normalizeKey(spec.categoryKey) in scope &&
                spec.introducedVersionCode <= currentVersionCode
            ) {
                updated.add(normalizeKey(spec.featureKey))
            }
        }
        return updated
    }

    private fun resolveCategoryScope(
        normalizedCategory: String,
        includeSubcategories: Boolean
    ): Set<String> {
        if (!includeSubcategories) return setOf(normalizedCategory)
        val scope = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        queue.add(normalizedCategory)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!scope.add(current)) continue
            SUBCATEGORIES_BY_PARENT[current]?.forEach { child ->
                val normalizedChild = normalizeKey(child)
                if (normalizedChild.isNotEmpty() && normalizedChild !in scope) {
                    queue.add(normalizedChild)
                }
            }
        }
        return scope
    }

    /**
     * Returns a new set containing [dismissedKeys] plus the normalized [featureKey].
     */
    fun markFeatureSeen(
        featureKey: String,
        dismissedKeys: Set<String>
    ): Set<String> {
        val normalizedFeature = normalizeKey(featureKey)
        val updated = LinkedHashSet(dismissedKeys)
        if (normalizedFeature.isNotEmpty()) {
            updated.add(normalizedFeature)
        }
        return updated
    }

    private fun findSpec(normalizedFeature: String, registry: List<FeatureBadgeSpec>): FeatureBadgeSpec? {
        return if (registry === DEFAULT_REGISTRY) {
            defaultByFeatureKey[normalizedFeature]
        } else {
            registry.firstOrNull { normalizeKey(it.featureKey) == normalizedFeature }
        }
    }

    private fun isDismissed(normalizedFeature: String, dismissedKeys: Set<String>): Boolean {
        if (dismissedKeys.isEmpty()) return false
        if (normalizedFeature in dismissedKeys) return true
        return dismissedKeys.any { normalizeKey(it) == normalizedFeature }
    }

    private fun latestIntroducedVersionCode(
        currentVersionCode: Int,
        registry: List<FeatureBadgeSpec>
    ): Int? {
        return registry
            .asSequence()
            .map { it.introducedVersionCode }
            .filter { it <= currentVersionCode }
            .maxOrNull()
    }
}
