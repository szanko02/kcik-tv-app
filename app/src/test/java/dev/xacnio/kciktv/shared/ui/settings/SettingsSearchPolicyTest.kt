package dev.xacnio.kciktv.shared.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchPolicyTest {

    @Test
    fun search_returnsEmptyForBlankOrWhitespaceQuery() {
        val items = listOf(
            SettingsSearchItem(
                id = "battery",
                categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
                title = "Fullscreen battery badge"
            )
        )

        assertTrue(SettingsSearchPolicy.search("", items).isEmpty())
        assertTrue(SettingsSearchPolicy.search("   \t\n  ", items).isEmpty())
        assertTrue(SettingsSearchPolicy.search("battery", emptyList()).isEmpty())
    }

    @Test
    fun search_matchesCaseInsensitivelyAndRanksExactPrefixSubstringSubtitleKeywords() {
        val keywordItem = SettingsSearchItem(
            id = "screen_off",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Allow screen off when stalled",
            subtitle = "Save power while buffering",
            keywords = "battery drain sleep"
        )
        val subtitleItem = SettingsSearchItem(
            id = "overlay_status",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Status indicator",
            subtitle = "Shows battery percentage in fullscreen"
        )
        val midWordTitleItem = SettingsSearchItem(
            id = "mid_word",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_ADVANCED,
            title = "Rebattery helper"
        )
        val wordSubstringTitleItem = SettingsSearchItem(
            id = "fullscreen_battery",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Fullscreen battery badge"
        )
        val prefixTitleItem = SettingsSearchItem(
            id = "battery_badge",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Battery badge"
        )
        val exactTitleItem = SettingsSearchItem(
            id = "battery_exact",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Battery"
        )

        val results = SettingsSearchPolicy.search(
            query = "  BATTERY  ",
            items = listOf(
                keywordItem,
                subtitleItem,
                midWordTitleItem,
                wordSubstringTitleItem,
                prefixTitleItem,
                exactTitleItem
            )
        )

        assertEquals(
            listOf(
                "battery_exact",
                "battery_badge",
                "fullscreen_battery",
                "mid_word",
                "overlay_status",
                "screen_off"
            ),
            results.map { it.id }
        )
    }

    @Test
    fun search_requiresAllTokensAcrossTitleSubtitleAndKeywords() {
        val bothInTitle = SettingsSearchItem(
            id = "hide_chat_title",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Скрыть чат в полноэкранном режиме"
        )
        val reorderedInTitle = SettingsSearchItem(
            id = "chat_hide_reordered",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Чат: скрыть оверлей"
        )
        val splitTitleAndSubtitle = SettingsSearchItem(
            id = "split_fields",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Чат на экране",
            subtitle = "Можно скрыть свайпом"
        )
        val bothInSubtitle = SettingsSearchItem(
            id = "both_in_subtitle",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_APPEARANCE,
            title = "Режим оверлея",
            subtitle = "Позволяет скрыть чат"
        )
        val onlyInKeywords = SettingsSearchItem(
            id = "only_keywords",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Прозрачный интерфейс",
            keywords = "скрыть чат hide chat"
        )
        val missingSecondToken = SettingsSearchItem(
            id = "only_one_token",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Скрыть предупреждение 18+",
            subtitle = "Не показывать mature warning"
        )

        val results = SettingsSearchPolicy.search(
            query = "СКРЫТЬ   чат",
            items = listOf(
                missingSecondToken,
                onlyInKeywords,
                bothInSubtitle,
                splitTitleAndSubtitle,
                reorderedInTitle,
                bothInTitle
            )
        )

        assertEquals(
            listOf(
                "hide_chat_title",
                "chat_hide_reordered",
                "split_fields",
                "both_in_subtitle",
                "only_keywords"
            ),
            results.map { it.id }
        )
    }

    @Test
    fun search_matchesMultiWordAcrossSubtitleAndKeywordsOnlyWhenAllTokensPresent() {
        val crossSubAndKeywords = SettingsSearchItem(
            id = "proxy_socks",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_ADVANCED,
            title = "Network routing",
            subtitle = "Use SOCKS5 tunnel",
            keywords = "proxy httpvpn"
        )
        val partialOnly = SettingsSearchItem(
            id = "proxy_only",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_ADVANCED,
            title = "Proxy",
            subtitle = "Enable proxy server"
        )

        val results = SettingsSearchPolicy.search(
            query = "socks5 proxy",
            items = listOf(partialOnly, crossSubAndKeywords)
        )

        assertEquals(listOf("proxy_socks"), results.map { it.id })
    }

    @Test
    fun search_handlesHyphenatedWordBoundaryAndPreservesOrderOnTies() {
        val autoReload = SettingsSearchItem(
            id = "auto_reload",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Auto-reload on stall"
        )
        val firstTie = SettingsSearchItem(
            id = "tie_a",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_APP,
            title = "Alpha item",
            keywords = "diagnostic"
        )
        val secondTie = SettingsSearchItem(
            id = "tie_b",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_ADVANCED,
            title = "Beta items",
            keywords = "diagnostic"
        )

        assertEquals(
            listOf("auto_reload"),
            SettingsSearchPolicy.search("reload", listOf(autoReload)).map { it.id }
        )
        assertEquals(
            listOf("tie_a", "tie_b"),
            SettingsSearchPolicy.search("diagnostic", listOf(firstTie, secondTie)).map { it.id }
        )
    }

    @Test
    fun search_handlesDuplicateTokensWithoutFalseExactTitleMatch() {
        val exact = SettingsSearchItem(
            id = "chat_exact",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Chat"
        )
        val repeated = SettingsSearchItem(
            id = "chat_chat",
            categoryKey = SettingsNewBadgePolicy.CATEGORY_PLAYER,
            title = "Chat chat"
        )

        assertEquals(
            listOf("chat_chat", "chat_exact"),
            SettingsSearchPolicy.search("chat chat", listOf(exact, repeated)).map { it.id }
        )
    }

    @Test
    fun search_returnsEmptyWhenNothingMatches() {
        val items = listOf(
            SettingsSearchItem(
                id = "lang",
                categoryKey = SettingsNewBadgePolicy.CATEGORY_APPEARANCE,
                title = "App language",
                keywords = "locale translation"
            )
        )

        assertTrue(SettingsSearchPolicy.search("proxy", items).isEmpty())
    }

    @Test
    fun search_preservesReorganizedCategoryAndSubcategoryKeys() {
        val items = listOf(
            SettingsSearchItem(
                id = "player_gestures",
                categoryKey = SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_GESTURES,
                title = "Brightness & volume gestures",
                keywords = "яркость громкость жесты"
            ),
            SettingsSearchItem(
                id = "fullscreen_battery_badge",
                categoryKey = SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS,
                title = "Battery level in fullscreen",
                keywords = "батарея заряд"
            ),
            SettingsSearchItem(
                id = "draw_under_cutout",
                categoryKey = SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_FULLSCREEN,
                title = "Draw under camera cutout",
                keywords = "вырез чёлка"
            ),
            SettingsSearchItem(
                id = "chat_hide_bots",
                categoryKey = SettingsNewBadgePolicy.CATEGORY_CHAT,
                title = "Hide bot messages",
                keywords = "боты фильтр"
            ),
            SettingsSearchItem(
                id = "live_notifications",
                categoryKey = SettingsNewBadgePolicy.CATEGORY_NOTIFICATIONS,
                title = "Live stream notifications",
                keywords = "уведомления эфиров"
            )
        )

        assertEquals(
            listOf(SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_GESTURES),
            SettingsSearchPolicy.search("яркость", items).map { it.categoryKey }
        )
        assertEquals(
            listOf(SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_BUTTONS),
            SettingsSearchPolicy.search("батарея", items).map { it.categoryKey }
        )
        assertEquals(
            listOf(SettingsNewBadgePolicy.SUBCATEGORY_PLAYER_FULLSCREEN),
            SettingsSearchPolicy.search("вырез", items).map { it.categoryKey }
        )
        assertEquals(
            listOf(SettingsNewBadgePolicy.CATEGORY_CHAT),
            SettingsSearchPolicy.search("боты", items).map { it.categoryKey }
        )
        assertEquals(
            listOf(SettingsNewBadgePolicy.CATEGORY_NOTIFICATIONS),
            SettingsSearchPolicy.search("эфиров", items).map { it.categoryKey }
        )
    }
}
