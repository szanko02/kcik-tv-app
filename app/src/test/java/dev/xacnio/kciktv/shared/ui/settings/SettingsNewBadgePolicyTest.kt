package dev.xacnio.kciktv.shared.ui.settings

import dev.xacnio.kciktv.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsNewBadgePolicyTest {

    @Test
    fun currentReleaseVersionCode_doesNotExceedBuildVersionCode() {
        assertTrue(
            "CURRENT_RELEASE_VERSION_CODE (${SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE}) " +
                "must be <= BuildConfig.VERSION_CODE (${BuildConfig.VERSION_CODE})",
            SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE <= BuildConfig.VERSION_CODE
        )
    }

    @Test
    fun defaultRegistry_containsAllExpectedCurrentReleaseFeatures() {
        val expectedKeys = setOf(
            "startup_screen",
            "auto_reload_stall",
            "screen_off_stalled",
            "no_mini_player",
            "mini_player_swipe_close",
            "fullscreen_battery_badge",
            "show_chatters_count",
            "player_gestures",
            "default_quality_network",
            "normal_latency",
            "latency_label",
            "player_refresh_button",
            "live_notifications_5m",
            "chat_alternating_rows",
            "chat_colored_me",
            "chat_blacklist",
            "chat_noise_filters",
            "chat_highlight_words",
            "chat_link_qol"
        )
        val actualKeys = SettingsNewBadgePolicy.DEFAULT_REGISTRY.map { it.featureKey }.toSet()
        assertEquals(expectedKeys, actualKeys)
        assertEquals(expectedKeys.size, SettingsNewBadgePolicy.DEFAULT_REGISTRY.size)
    }

    @Test
    fun isFeatureNew_showsFeaturesIntroducedAfterLastSeenVersion() {
        val key = SettingsNewBadgePolicy.FEATURE_AUTO_RELOAD_STALL
        val wave = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = key,
                lastSeenVersionCode = wave - 1,
                dismissedKeys = emptySet()
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = key,
                lastSeenVersionCode = wave - 1,
                dismissedKeys = emptySet(),
                currentVersionCode = wave
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = key,
                lastSeenVersionCode = wave,
                dismissedKeys = emptySet()
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = key,
                lastSeenVersionCode = wave + 1,
                dismissedKeys = emptySet()
            )
        )
    }

    @Test
    fun isFeatureNew_hidesDismissedFeaturesAndNormalizesCaseAndWhitespace() {
        val key = SettingsNewBadgePolicy.FEATURE_CHAT_BLACKLIST
        val prev = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE - 1
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = key,
                lastSeenVersionCode = prev,
                dismissedKeys = setOf(key)
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "  CHAT_BLACKLIST  ",
                lastSeenVersionCode = prev,
                dismissedKeys = setOf(" chat_blacklist ")
            )
        )
    }

    @Test
    fun isFeatureNew_respectsFreshInstallFlagWithoutSpammingOlderReleases() {
        val customRegistry = listOf(
            FeatureBadgeSpec("old_feature", "player", 300),
            FeatureBadgeSpec("current_feature", "player", 310),
            FeatureBadgeSpec("future_feature", "player", 320)
        )

        // Default fresh install behavior suppresses badges
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "current_feature",
                lastSeenVersionCode = 0,
                dismissedKeys = emptySet(),
                currentVersionCode = 310,
                registry = customRegistry
            )
        )

        // Opt-in fresh install highlights show only the latest shipped release wave
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "old_feature",
                lastSeenVersionCode = 0,
                dismissedKeys = emptySet(),
                currentVersionCode = 310,
                showCurrentReleaseOnFreshInstall = true,
                registry = customRegistry
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "current_feature",
                lastSeenVersionCode = 0,
                dismissedKeys = emptySet(),
                currentVersionCode = 310,
                showCurrentReleaseOnFreshInstall = true,
                registry = customRegistry
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "future_feature",
                lastSeenVersionCode = 0,
                dismissedKeys = emptySet(),
                currentVersionCode = 310,
                showCurrentReleaseOnFreshInstall = true,
                registry = customRegistry
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "current_feature",
                lastSeenVersionCode = -1,
                dismissedKeys = setOf("current_feature"),
                currentVersionCode = 310,
                showCurrentReleaseOnFreshInstall = true,
                registry = customRegistry
            )
        )
    }

    @Test
    fun isFeatureNew_hidesUnknownBlankOrFutureFeatures() {
        val wave = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE
        assertFalse(SettingsNewBadgePolicy.isFeatureNew("", wave - 1, emptySet()))
        assertFalse(SettingsNewBadgePolicy.isFeatureNew("does_not_exist", wave - 1, emptySet()))
        assertFalse(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = SettingsNewBadgePolicy.FEATURE_STARTUP_SCREEN,
                lastSeenVersionCode = wave - 2,
                dismissedKeys = emptySet(),
                currentVersionCode = wave - 1
            )
        )
    }

    @Test
    fun isCategoryNew_aggregatesChildrenAndClearsOnlyWhenAllSeen() {
        val prev = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE - 1
        val playerCategory = SettingsNewBadgePolicy.CATEGORY_PLAYER
        assertTrue(SettingsNewBadgePolicy.isCategoryNew(playerCategory, prev, emptySet()))

        // Dismissing only one child keeps category badge visible
        val partial = setOf(SettingsNewBadgePolicy.FEATURE_AUTO_RELOAD_STALL)
        assertTrue(SettingsNewBadgePolicy.isCategoryNew(playerCategory, prev, partial))

        // Empty categories (no registered features) never show NEW
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_ADVANCED,
                lastSeenVersionCode = prev,
                dismissedKeys = emptySet()
            )
        )
        assertFalse(SettingsNewBadgePolicy.isCategoryNew("unknown_cat", prev, emptySet()))

        // Marking category seen clears that category and its subcategories
        // while leaving other categories (Chat, Notifications, Appearance) unseen
        val afterPlayerSeen = SettingsNewBadgePolicy.markCategorySeen(
            categoryKey = playerCategory,
            dismissedKeys = partial,
            currentVersionCode = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE
        )
        assertFalse(SettingsNewBadgePolicy.isCategoryNew(playerCategory, prev, afterPlayerSeen))
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS,
                prev,
                afterPlayerSeen
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_GESTURES,
                prev,
                afterPlayerSeen
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                SettingsNewBadgePolicy.FEATURE_CHAT_NOISE_FILTERS,
                prev,
                afterPlayerSeen
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                SettingsNewBadgePolicy.FEATURE_CHAT_HIGHLIGHT_WORDS,
                prev,
                afterPlayerSeen
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                SettingsNewBadgePolicy.FEATURE_CHAT_LINK_QOL,
                prev,
                afterPlayerSeen
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_CHAT,
                lastSeenVersionCode = prev,
                dismissedKeys = afterPlayerSeen
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_NOTIFICATIONS,
                lastSeenVersionCode = prev,
                dismissedKeys = afterPlayerSeen
            )
        )
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_APP,
                lastSeenVersionCode = prev,
                dismissedKeys = afterPlayerSeen
            )
        )
    }

    @Test
    fun playerSubcategories_bubbleUpToParentAndDismissIndependently() {
        val prev = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE - 1

        // Dismissing only direct Player items leaves Player NEW while sub-pages remain unseen
        val afterDirectPlayerOnly = SettingsNewBadgePolicy.markCategorySeen(
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            dismissedKeys = emptySet(),
            currentVersionCode = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE,
            includeSubcategories = false
        )
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
                lastSeenVersionCode = prev,
                dismissedKeys = afterDirectPlayerOnly,
                includeSubcategories = false
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
                lastSeenVersionCode = prev,
                dismissedKeys = afterDirectPlayerOnly
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS,
                prev,
                afterDirectPlayerOnly
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_GESTURES,
                prev,
                afterDirectPlayerOnly
            )
        )

        // Visiting Buttons & readouts clears that sub-page, Gestures still keeps Player NEW
        val afterButtons = SettingsNewBadgePolicy.markCategorySeen(
            categoryKey = SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS,
            dismissedKeys = afterDirectPlayerOnly,
            currentVersionCode = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE,
            includeSubcategories = false
        )
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS,
                prev,
                afterButtons
            )
        )
        assertTrue(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_PLAYER,
                prev,
                afterButtons
            )
        )

        // Visiting Gestures & mini-player clears Player completely
        val afterAllPlayer = SettingsNewBadgePolicy.markCategorySeen(
            categoryKey = SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_GESTURES,
            dismissedKeys = afterButtons,
            currentVersionCode = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE,
            includeSubcategories = false
        )
        assertFalse(
            SettingsNewBadgePolicy.isCategoryNew(
                SettingsNewBadgePolicy.CATEGORY_PLAYER,
                prev,
                afterAllPlayer
            )
        )
    }

    @Test
    fun markCategorySeen_doesNotMutateInputAndDoesNotDismissFutureFeatures() {
        val customRegistry = listOf(
            FeatureBadgeSpec("shipped_a", "player", 310),
            FeatureBadgeSpec("future_b", "player", 315)
        )
        val input = setOf("existing_key")

        val updated = SettingsNewBadgePolicy.markCategorySeen(
            categoryKey = "PLAYER",
            dismissedKeys = input,
            currentVersionCode = 310,
            registry = customRegistry
        )

        assertEquals(setOf("existing_key"), input)
        assertEquals(setOf("existing_key", "shipped_a"), updated)
        assertTrue(
            SettingsNewBadgePolicy.isFeatureNew(
                featureKey = "future_b",
                lastSeenVersionCode = 310,
                dismissedKeys = updated,
                currentVersionCode = 315,
                registry = customRegistry
            )
        )
    }

    @Test
    fun unseenFeaturesInCategory_returnsExactRemainingKeys() {
        val prev = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE - 1
        val initial = SettingsNewBadgePolicy.unseenFeaturesInCategory(
            categoryKey = SettingsNewBadgePolicy.CATEGORY_CHAT,
            lastSeenVersionCode = prev,
            dismissedKeys = emptySet()
        )
        assertEquals(
            listOf(
                SettingsNewBadgePolicy.FEATURE_CHAT_NOISE_FILTERS,
                SettingsNewBadgePolicy.FEATURE_CHAT_HIGHLIGHT_WORDS,
                SettingsNewBadgePolicy.FEATURE_CHAT_LINK_QOL,
                SettingsNewBadgePolicy.FEATURE_CHAT_ALTERNATING_ROWS,
                SettingsNewBadgePolicy.FEATURE_CHAT_COLORED_ME,
                SettingsNewBadgePolicy.FEATURE_CHAT_BLACKLIST
            ),
            initial
        )

        val playerUnseen = SettingsNewBadgePolicy.unseenFeaturesInCategory(
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            lastSeenVersionCode = prev,
            dismissedKeys = emptySet()
        )
        assertTrue(SettingsNewBadgePolicy.FEATURE_DEFAULT_QUALITY_NETWORK in playerUnseen)
        assertTrue(SettingsNewBadgePolicy.FEATURE_PLAYER_REFRESH_BUTTON in playerUnseen)
        assertTrue(SettingsNewBadgePolicy.FEATURE_PLAYER_GESTURES in playerUnseen)
        assertFalse(SettingsNewBadgePolicy.FEATURE_CHAT_NOISE_FILTERS in playerUnseen)

        val notificationsUnseen = SettingsNewBadgePolicy.unseenFeaturesInCategory(
            categoryKey = SettingsNewBadgePolicy.CATEGORY_NOTIFICATIONS,
            lastSeenVersionCode = prev,
            dismissedKeys = emptySet()
        )
        assertEquals(
            listOf(SettingsNewBadgePolicy.FEATURE_LIVE_NOTIFICATIONS_5M),
            notificationsUnseen
        )

        val afterOne = SettingsNewBadgePolicy.markFeatureSeen(
            SettingsNewBadgePolicy.FEATURE_CHAT_COLORED_ME,
            emptySet()
        )
        val remaining = SettingsNewBadgePolicy.unseenFeaturesInCategory(
            categoryKey = SettingsNewBadgePolicy.CATEGORY_CHAT,
            lastSeenVersionCode = prev,
            dismissedKeys = afterOne
        )
        assertEquals(
            listOf(
                SettingsNewBadgePolicy.FEATURE_CHAT_NOISE_FILTERS,
                SettingsNewBadgePolicy.FEATURE_CHAT_HIGHLIGHT_WORDS,
                SettingsNewBadgePolicy.FEATURE_CHAT_LINK_QOL,
                SettingsNewBadgePolicy.FEATURE_CHAT_ALTERNATING_ROWS,
                SettingsNewBadgePolicy.FEATURE_CHAT_BLACKLIST
            ),
            remaining
        )
    }

    @Test
    fun resolveBaselineVersionCodeForLaunch_distinguishesFreshInstallUpgradeAndExisting() {
        val wave = SettingsNewBadgePolicy.CURRENT_RELEASE_VERSION_CODE
        // Already tracked
        assertEquals(
            wave - 1,
            SettingsNewBadgePolicy.resolveBaselineVersionCodeForLaunch(
                storedLastSeenVersionCode = wave - 1,
                currentVersionCode = wave,
                isExistingInstallUpgrade = true
            )
        )
        // Fresh install -> currentVersionCode (no spam)
        assertEquals(
            wave,
            SettingsNewBadgePolicy.resolveBaselineVersionCodeForLaunch(
                storedLastSeenVersionCode = 0,
                currentVersionCode = wave,
                isExistingInstallUpgrade = false
            )
        )
        // Upgrade from version without this pref -> wave - 1 so current wave is NEW on wave and wave + 1
        assertEquals(
            wave - 1,
            SettingsNewBadgePolicy.resolveBaselineVersionCodeForLaunch(
                storedLastSeenVersionCode = 0,
                currentVersionCode = wave,
                isExistingInstallUpgrade = true
            )
        )
        assertEquals(
            wave - 1,
            SettingsNewBadgePolicy.resolveBaselineVersionCodeForLaunch(
                storedLastSeenVersionCode = 0,
                currentVersionCode = wave + 1,
                isExistingInstallUpgrade = true
            )
        )
        // Floor safeguard
        assertEquals(
            1,
            SettingsNewBadgePolicy.resolveBaselineVersionCodeForLaunch(
                storedLastSeenVersionCode = 0,
                currentVersionCode = 1,
                isExistingInstallUpgrade = true
            )
        )
    }
}
