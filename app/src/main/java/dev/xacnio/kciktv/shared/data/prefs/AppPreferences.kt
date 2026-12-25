/**
 * File: AppPreferences.kt
 *
 * Description: Implementation of App Preferences functionality.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared.data.prefs

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import dev.xacnio.kciktv.shared.util.CryptoManager
import dev.xacnio.kciktv.shared.util.SupportedLanguages
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.ui.nav.StartupScreenPolicy
import dev.xacnio.kciktv.mobile.ui.player.FullscreenSwipeGesturePolicy
import dev.xacnio.kciktv.mobile.ui.player.NetworkQualityPolicy
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy
import dev.xacnio.kciktv.mobile.ui.player.PlayerStallPolicy
import dev.xacnio.kciktv.mobile.ui.player.SleepTimerPolicy
import dev.xacnio.kciktv.mobile.ui.player.VideoCutoutScalingPolicy
import dev.xacnio.kciktv.shared.ui.adapter.ChatSizingMath
import dev.xacnio.kciktv.shared.ui.chat.ChatFlushPolicy
import dev.xacnio.kciktv.shared.ui.following.FavoriteChannelsPolicy
import dev.xacnio.kciktv.shared.ui.settings.SettingsNewBadgePolicy
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.ui.tv.TvModeRoutingPolicy
import dev.xacnio.kciktv.shared.worker.LiveStreamNotificationPolicy

class AppPreferences(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("kick_tv_prefs", Context.MODE_PRIVATE)
    private val cryptoManager = CryptoManager()

    // Shared process-wide cache for decrypted values. Each AES-GCM decrypt involves a KeyStore
    // lookup, Cipher.getInstance/init, and two Base64 decodes — expensive in hot paths like the
    // chat flush loop that reads prefs.username every ~200ms. Sentinel for "key absent" avoids
    // repeated SharedPreferences lookups for missing keys.
    //
    // CRITICAL: This cache MUST be process-wide (companion object), not per-instance. Activities
    // create their own AppPreferences instance; if the cache were per-instance, a write from
    // LoginActivity (e.g. saveAuth) would not invalidate MobilePlayerActivity's cached ABSENT
    // sentinel, leaving the UI stuck showing "Log in" after a successful login.
    companion object {
        const val SIDE_CHAT_WIDTH_MIN = 15
        const val SIDE_CHAT_WIDTH_MAX = 70
        const val SIDE_CHAT_WIDTH_DEFAULT = 35
        const val CHAT_OVERLAY_OPACITY_MIN = 0
        const val CHAT_OVERLAY_OPACITY_MAX = 100
        const val CHAT_OVERLAY_OPACITY_DEFAULT = 50
        const val CHAT_OVERLAY_EDGE_MARGIN_MIN = 0
        const val CHAT_OVERLAY_EDGE_MARGIN_MAX = 30
        const val CHAT_OVERLAY_EDGE_MARGIN_DEFAULT = 0
        const val CHAT_SCALE_MIN = 50
        const val CHAT_SCALE_MAX = 200
        const val CHAT_SCALE_DEFAULT = 100
        const val CHAT_SPACING_MIN = 0
        const val CHAT_SPACING_MAX = 16
        const val CHAT_SPACING_DEFAULT = 4
        const val CHAT_HORIZONTAL_PADDING_MIN = 0
        const val CHAT_HORIZONTAL_PADDING_MAX = 24
        const val CHAT_HORIZONTAL_PADDING_DEFAULT = 24
        const val QUICK_EMOTE_BAR_ENABLED_DEFAULT = true
        const val QUICK_EMOTE_BAR_SCALE_MIN = ChatSizingMath.MIN_QUICK_EMOTE_BAR_SCALE
        const val QUICK_EMOTE_BAR_SCALE_MAX = ChatSizingMath.MAX_QUICK_EMOTE_BAR_SCALE
        const val QUICK_EMOTE_BAR_SCALE_DEFAULT = ChatSizingMath.DEFAULT_QUICK_EMOTE_BAR_SCALE
        const val CHAT_REFRESH_RATE_DEFAULT = ChatFlushPolicy.DEFAULT_REFRESH_RATE_MS
        const val RESIZE_MODE_FIT = "FIT"
        const val RESIZE_MODE_ZOOM = "ZOOM"
        const val RESIZE_MODE_FILL = "FILL"
        const val UI_MODE_AUTO = "auto"
        const val UI_MODE_TV = "tv"
        const val UI_MODE_MOBILE = "mobile"
        const val SYSTEM_PALETTE_ENABLED_DEFAULT = false
        const val SYSTEM_PALETTE_SEED_DEFAULT = ""
        const val UPDATE_CHECK_INTERVAL_HOURS_DEFAULT = 12
        val VALID_UPDATE_CHECK_INTERVAL_HOURS = setOf(0, 6, 12, 24)
        const val LIVE_NOTIFICATIONS_INTERVAL_MINUTES_DEFAULT =
            LiveStreamNotificationPolicy.DEFAULT_INTERVAL_MINUTES
        val VALID_LIVE_NOTIFICATIONS_INTERVAL_MINUTES =
            LiveStreamNotificationPolicy.VALID_INTERVAL_MINUTES.toSet()

        private val decryptCache = java.util.concurrent.ConcurrentHashMap<String, String>()
        private const val ABSENT = "__kick_tv_absent__"
    }

    // Helper to encrypt data transparently
    private fun putStringSafe(key: String, value: String?) {
        if (value == null) {
            prefs.edit().remove(key).apply()
            decryptCache[key] = ABSENT
            return
        }
        val encrypted = cryptoManager.encrypt(value)
        if (encrypted != null) {
            prefs.edit().putString(key, encrypted).apply()
            decryptCache[key] = value
        } else {
            android.util.Log.e("AppPreferences", "Skipping plaintext write for key=$key after encryption failure")
        }
    }

    // Helper to decrypt data transparently (with auto-migration)
    private fun getStringSafe(key: String, defValue: String?): String? {
        decryptCache[key]?.let { cached ->
            return if (cached === ABSENT) defValue else cached
        }

        val storedValue = prefs.getString(key, null)
        if (storedValue == null) {
            decryptCache[key] = ABSENT
            return defValue
        }

        // Check if value looks encrypted (contains our separator)
        val resolved = if (storedValue.contains("|||")) {
            cryptoManager.decrypt(storedValue)
        } else {
            // It's plain text (old version), migrate it to encrypted
            putStringSafe(key, storedValue)
            storedValue
        }

        return if (resolved != null) {
            decryptCache[key] = resolved
            resolved
        } else {
            decryptCache[key] = ABSENT
            defValue
        }
    }

    var infoDelay: Int
        get() = prefs.getInt("info_delay", 5)
        set(value) = prefs.edit().putInt("info_delay", value).apply()

    var isFeedContentFullscreen: Boolean
        get() = prefs.getBoolean("feed_content_fullscreen", false)
        set(value) = prefs.edit().putBoolean("feed_content_fullscreen", value).apply()

    var streamFeedEnabled: Boolean
        get() = prefs.getBoolean("stream_feed_enabled", false)
        set(value) = prefs.edit().putBoolean("stream_feed_enabled", value).apply()

    var startupScreen: String
        get() = StartupScreenPolicy.normalize(
            prefs.getString("startup_screen", StartupScreenPolicy.DEFAULT_SCREEN)
        )
        set(value) = prefs.edit()
            .putString("startup_screen", StartupScreenPolicy.normalize(value))
            .apply()

    var isClipContentFullscreen: Boolean
        get() = prefs.getBoolean("clip_content_fullscreen", false)
        set(value) = prefs.edit().putBoolean("clip_content_fullscreen", value).apply()

    var infoTransparency: Int
        get() = prefs.getInt("info_transparency", 60)
        set(value) = prefs.edit().putInt("info_transparency", value).apply()

    var updateChannel: String
        get() {
            val saved = prefs.getString("update_channel", null)
            if (saved != null) return saved
            
            // Auto-detect based on version name
            return try {
                val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                if (pInfo.versionName.contains("beta", ignoreCase = true)) "beta" else "stable"
            } catch (e: Exception) {
                "stable"
            }
        }
        set(value) = prefs.edit().putString("update_channel", value).apply()

    var language: String
        get() = SupportedLanguages.normalizeLanguageCode(prefs.getString("language", SupportedLanguages.SYSTEM_CODE))
        set(value) = prefs.edit().putString("language", SupportedLanguages.normalizeLanguageCode(value)).apply()

    val languageRaw: String
        get() = language

    var themeColor: Int
        get() = ThemeEngine.resolveAccentColor(context, this)
        set(@Suppress("UNUSED_PARAMETER") value) { /* No-op, theme accent is driven by systemPaletteEnabled / systemPaletteSeed */ }

    var systemPaletteEnabled: Boolean
        get() = prefs.getBoolean("settings_system_palette", SYSTEM_PALETTE_ENABLED_DEFAULT)
        set(value) {
            prefs.edit().putBoolean("settings_system_palette", value).apply()
            ThemeEngine.invalidateCache()
        }

    var systemPaletteSeed: String
        get() {
            val raw = try {
                prefs.getString("settings_palette_seed", SYSTEM_PALETTE_SEED_DEFAULT)
            } catch (_: ClassCastException) {
                null
            }
            return MaterialYouPalette.normalizeSeedHex(raw)
        }
        set(value) {
            val normalized = MaterialYouPalette.normalizeSeedHex(value)
            val editor = prefs.edit()
            if (normalized.isEmpty()) {
                editor.remove("settings_palette_seed")
            } else {
                editor.putString("settings_palette_seed", normalized)
            }
            editor.apply()
            ThemeEngine.invalidateCache()
        }

    var appIconMode: String
        get() = dev.xacnio.kciktv.shared.ui.theme.AppIconManager.normalizeMode(
            prefs.getString("settings_app_icon_mode", dev.xacnio.kciktv.shared.ui.theme.AppIconManager.MODE_DEFAULT)
        )
        set(value) {
            prefs.edit().putString(
                "settings_app_icon_mode",
                dev.xacnio.kciktv.shared.ui.theme.AppIconManager.normalizeMode(value)
            ).apply()
        }

    var blockedCategories: Set<String>
        get() = prefs.getStringSet("blocked_categories", setOf("Pools, Hot Tubs & Beaches")) ?: setOf("Pools, Hot Tubs & Beaches")
        set(value) = prefs.edit().putStringSet("blocked_categories", value).apply()

    var streamLanguages: Set<String>
        get() {
            if (!prefs.contains("stream_languages")) {
                val systemLang = java.util.Locale.getDefault().language
                return setOf(systemLang)
            }
            return prefs.getStringSet("stream_languages", emptySet()) ?: emptySet()
        }
        set(value) = prefs.edit().putStringSet("stream_languages", value).apply()

    fun isCategoryBlocked(categoryName: String?): Boolean {
        if (categoryName == null) return false
        return blockedCategories.contains(categoryName)
    }

    fun toggleCategoryBlock(categoryName: String) {
        val current = blockedCategories.toMutableSet()
        if (current.contains(categoryName)) {
            current.remove(categoryName)
        } else {
            current.add(categoryName)
        }
        blockedCategories = current
    }

    fun addBlockedCategory(categoryName: String) {
        val current = blockedCategories.toMutableSet()
        current.add(categoryName)
        blockedCategories = current
    }

    fun removeBlockedCategory(categoryName: String) {
        val current = blockedCategories.toMutableSet()
        current.remove(categoryName)
        blockedCategories = current
    }

    var appFont: String
        get() = prefs.getString("app_font", "default") ?: "default"
        set(value) = prefs.edit().putString("app_font", value).apply()

    var animationsEnabled: Boolean
        get() = prefs.getBoolean("animations_enabled", true)
        set(value) = prefs.edit().putBoolean("animations_enabled", value).apply()

    var autoRefreshInterval: Int
        get() = prefs.getInt("auto_refresh_interval", 5)
        set(value) = prefs.edit().putInt("auto_refresh_interval", value).apply()

    var lastListMode: String
        get() = prefs.getString("last_list_mode", "GLOBAL") ?: "GLOBAL"
        set(value) = prefs.edit().putString("last_list_mode", value).apply()

    var zapDelay: Int
        get() = prefs.getInt("zap_delay", 700)
        set(value) = prefs.edit().putInt("zap_delay", value).apply()

    var blerpEnabled: Boolean
        get() = prefs.getBoolean("blerp_enabled", false)
        set(value) = prefs.edit().putBoolean("blerp_enabled", value).apply()

    var globalSortMode: String
        get() = prefs.getString("global_sort_mode", "viewer_count_desc") ?: "viewer_count_desc"
        set(value) = prefs.edit().putString("global_sort_mode", value).apply()
    
    var playerEngine: String
        get() = prefs.getString("player_engine", "amazon_ivs") ?: "amazon_ivs"
        set(value) = prefs.edit().putString("player_engine", value).apply()

    var mobileQualityLimit: String
        get() = prefs.getString("mobile_quality_limit", "none") ?: "none"
        set(value) = prefs.edit().putString("mobile_quality_limit", value).apply()

    var qualityLimit: Int
        get() = prefs.getInt("quality_limit", -1)
        set(value) = prefs.edit().putInt("quality_limit", value).apply()

    var dynamicQualityEnabled: Boolean
        get() = prefs.getBoolean("dynamic_quality_enabled", true)
        set(value) = prefs.edit().putBoolean("dynamic_quality_enabled", value).apply()

    var mobileLayoutMode: String
        get() = prefs.getString("mobile_layout_mode", "list") ?: "list"
        set(value) = prefs.edit().putString("mobile_layout_mode", value).apply()

    var catchUpMode: String
        get() = prefs.getString("catch_up_mode", "low") ?: "low"
        set(value) = prefs.edit().putString("catch_up_mode", value).apply()

    var backgroundAudioEnabled: Boolean
        get() = prefs.getBoolean("background_audio_enabled", true)
        set(value) = prefs.edit().putBoolean("background_audio_enabled", value).apply()

    // Noise Reduction (RNNoise) preset: 0=Off, 1=Light, 2=Balanced, 3=Strong, 4=Voice Focus, 5=Max
    var noiseReductionLevel: Int
        get() = prefs.getInt("noise_reduction_level", 0).coerceIn(0, 5)
        set(value) = prefs.edit().putInt("noise_reduction_level", value.coerceIn(0, 5)).apply()
        
    // Custom EQ Settings (Gain in dB)
    var eqBassGain: Float
        get() = prefs.getFloat("eq_bass_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_bass_gain", value).apply()
        
    var eqLowMidGain: Float
        get() = prefs.getFloat("eq_low_mid_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_low_mid_gain", value).apply()
        
    var eqMidGain: Float
        get() = prefs.getFloat("eq_mid_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_mid_gain", value).apply()
        
    var eqHighMidGain: Float
        get() = prefs.getFloat("eq_high_mid_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_high_mid_gain", value).apply()
        
    var eqTrebleGain: Float
        get() = prefs.getFloat("eq_treble_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_treble_gain", value).apply()
        
    var eqPreAmpGain: Float
        get() = prefs.getFloat("eq_pre_amp_gain", 0f)
        set(value) = prefs.edit().putFloat("eq_pre_amp_gain", value).apply()

    var isVirtualizerEnabled: Boolean
        get() = prefs.getBoolean("is_virtualizer_enabled", false)
        set(value) = prefs.edit().putBoolean("is_virtualizer_enabled", value).apply()

    var virtualizerStrength: Int
        get() = prefs.getInt("virtualizer_strength", 1000)
        set(value) = prefs.edit().putInt("virtualizer_strength", value).apply()

    var reverbPreset: Int
        get() = prefs.getInt("reverb_preset", 0) // 0 = None
        set(value) = prefs.edit().putInt("reverb_preset", value).apply()

    var autoPipEnabled: Boolean
        get() = prefs.getBoolean("auto_pip_enabled", true)
        set(value) = prefs.edit().putBoolean("auto_pip_enabled", value).apply()

    var autoUpdateEnabled: Boolean
        get() = prefs.getBoolean("auto_update_enabled", true)
        set(value) = prefs.edit().putBoolean("auto_update_enabled", value).apply()

    var chatShowTimestamps: Boolean
        get() = prefs.getBoolean("chat_show_timestamps", false)
        set(value) = prefs.edit().putBoolean("chat_show_timestamps", value).apply()

    var chatShowSeconds: Boolean
        get() = prefs.getBoolean("chat_show_seconds", false)
        set(value) = prefs.edit().putBoolean("chat_show_seconds", value).apply()

    // Id of the last daily reward challenge whose spin-reveal animation has already played,
    // so reopening the dialog the same day shows the settled result instantly instead of replaying it.
    var lastAnimatedDailyRewardId: String?
        get() = prefs.getString("last_animated_daily_reward_id", null)
        set(value) = prefs.edit().putString("last_animated_daily_reward_id", value).apply()

    var chatTextSize: Float
        get() = prefs.getFloat("chat_text_size", 14f)
        set(value) = prefs.edit().putFloat("chat_text_size", value).apply()

    var chatEmoteSize: Float
        get() = prefs.getFloat("chat_emote_size", 1.8f)
        set(value) = prefs.edit().putFloat("chat_emote_size", value).apply()

    var chatMessageAnimation: String
        get() = prefs.getString("chat_message_animation", "none") ?: "none"
        set(value) = prefs.edit().putString("chat_message_animation", value).apply()
    
    // ==================== Multi-Account Registry ====================

    data class StoredAccount(
        @SerializedName("userId") val userId: Long,
        @SerializedName("username") val username: String,
        @SerializedName("profilePic") val profilePic: String?,
        @SerializedName("slug") val slug: String?,
        @SerializedName("chatColor") val chatColor: String?,
        @SerializedName("authToken") val authToken: String,
        @SerializedName("cookies") val cookies: String?,
        @SerializedName("xsrfToken") val xsrfToken: String?,
        @SerializedName("userJson") val userJson: String?,
        @SerializedName("blerpCookies") val blerpCookies: String?,
        @SerializedName("addedAt") val addedAt: Long = System.currentTimeMillis()
    )

    var activeAccountId: Long
        get() = prefs.getLong("active_account_id", 0L)
        set(value) = prefs.edit().putLong("active_account_id", value).apply()

    private fun getAccountsRaw(): String? = getStringSafe("accounts_json", null)
    private fun putAccountsRaw(json: String?) = putStringSafe("accounts_json", json)

    fun getAccounts(): List<StoredAccount> {
        val raw = getAccountsRaw()
        val parsed = PrefsJsonSanitizer.parseStoredAccounts(raw, gson)
        if (parsed.droppedAny && parsed.items.isNotEmpty()) {
            putAccountsRaw(gson.toJson(parsed.items))
        }

        // Auto-migrate single-account users: if list is empty but active auth exists, seed it.
        if (parsed.items.isEmpty()) {
            val token = getStringSafe("auth_token", null)
            val user = getStringSafe("logged_in_username", null)
            if (token != null && user != null) {
                val acc = StoredAccount(
                    userId = prefs.getLong("logged_in_user_id", 0L),
                    username = user,
                    profilePic = getStringSafe("logged_in_profile_pic", null),
                    slug = getStringSafe("logged_in_slug", null),
                    chatColor = getStringSafe("logged_in_chat_color", null),
                    authToken = token,
                    cookies = getStringSafe("saved_cookies", null),
                    xsrfToken = getStringSafe("xsrf_token", null),
                    userJson = getStringSafe("user_json", null),
                    blerpCookies = getStringSafe("saved_blerp_cookies", null)
                )
                val migrated = listOf(acc)
                putAccountsRaw(gson.toJson(migrated))
                prefs.edit().putLong("active_account_id", acc.userId).apply()
                return migrated
            }
            if (parsed.droppedAny) {
                putAccountsRaw(null)
            }
            return emptyList()
        }
        return parsed.items
    }

    fun commitActiveAccountToList() {
        val token = getStringSafe("auth_token", null) ?: return
        val acc = StoredAccount(
            userId = prefs.getLong("logged_in_user_id", 0L),
            username = getStringSafe("logged_in_username", null) ?: return,
            profilePic = getStringSafe("logged_in_profile_pic", null),
            slug = getStringSafe("logged_in_slug", null),
            chatColor = getStringSafe("logged_in_chat_color", null),
            authToken = token,
            cookies = getStringSafe("saved_cookies", null),
            xsrfToken = getStringSafe("xsrf_token", null),
            userJson = getStringSafe("user_json", null),
            blerpCookies = getStringSafe("saved_blerp_cookies", null)
        )
        val current = PrefsJsonSanitizer.parseStoredAccounts(getAccountsRaw(), gson).items.toMutableList()

        val idx = current.indexOfFirst {
            if (acc.userId > 0L) it.userId == acc.userId else it.username == acc.username
        }
        if (idx >= 0) current[idx] = acc else current.add(0, acc)
        putAccountsRaw(gson.toJson(current))
        prefs.edit().putLong("active_account_id", acc.userId).apply()
    }

    fun applyAccount(acc: StoredAccount) {
        saveAuth(acc.authToken, acc.username, acc.profilePic, acc.userId, acc.slug, acc.chatColor)
        putStringSafe("saved_cookies", acc.cookies)
        putStringSafe("xsrf_token", acc.xsrfToken)
        putStringSafe("user_json", acc.userJson)
        putStringSafe("saved_blerp_cookies", acc.blerpCookies)
        prefs.edit()
            .putLong("active_account_id", acc.userId)
            .remove("notified_live_sessions")
            .apply()
    }

    fun removeAccount(userId: Long) {
        val current = getAccounts().toMutableList()
        current.removeAll { it.userId == userId }
        putAccountsRaw(if (current.isEmpty()) null else gson.toJson(current))
    }

    // ==================== Auth ====================

    var authToken: String?
        get() = getStringSafe("auth_token", null)
        set(value) = putStringSafe("auth_token", value)
    
    var username: String?
        get() = getStringSafe("logged_in_username", null)
        set(value) = putStringSafe("logged_in_username", value)
    
    var profilePic: String?
        get() = getStringSafe("logged_in_profile_pic", null)
        set(value) = putStringSafe("logged_in_profile_pic", value)

    var userId: Long
        get() = prefs.getLong("logged_in_user_id", 0L)
        set(value) = prefs.edit().putLong("logged_in_user_id", value).apply()
    
    val isLoggedIn: Boolean
        get() = authToken != null
    
    var userSlug: String?
        get() = getStringSafe("logged_in_slug", null)
        set(value) = putStringSafe("logged_in_slug", value)

    var chatColor: String?
        get() = getStringSafe("logged_in_chat_color", null)
        set(value) = putStringSafe("logged_in_chat_color", value)

    fun saveAuth(token: String, user: String, pic: String?, id: Long? = null, slug: String? = null, color: String? = null) {
        val authChanged = authToken != token || userId != (id ?: 0L)
        putStringSafe("auth_token", token)
        putStringSafe("logged_in_username", user)
        putStringSafe("logged_in_profile_pic", pic)
        prefs.edit().apply {
            putLong("logged_in_user_id", id ?: 0L)
            if (authChanged) remove("notified_live_sessions")
        }.apply()
        putStringSafe("logged_in_slug", slug)
        putStringSafe("logged_in_chat_color", color)
    }
    
    fun clearAuth() {
        prefs.edit()
            .remove("auth_token")
            .remove("notified_live_sessions")
            .remove("logged_in_username")
            .remove("logged_in_profile_pic")
            .remove("logged_in_user_id")
            .remove("logged_in_slug")
            .remove("logged_in_chat_color")
            .remove("saved_cookies")
            .remove("saved_blerp_cookies")
            .remove("xsrf_token")
            .remove("user_json")
            .apply()
        // Invalidate decrypted cache entries that bypass putStringSafe.
        listOf(
            "auth_token", "logged_in_username", "logged_in_profile_pic",
            "logged_in_chat_color", "saved_cookies", "saved_blerp_cookies",
            "xsrf_token", "user_json", "logged_in_slug"
        ).forEach { decryptCache[it] = ABSENT }
    }
    
    var xsrfToken: String?
        get() = getStringSafe("xsrf_token", null)
        set(value) = putStringSafe("xsrf_token", value)

    var userJson: String?
        get() = getStringSafe("user_json", null)
        set(value) = putStringSafe("user_json", value)

    // Alias for savedCookies to match helper usage
    var cookies: String?
        get() = savedCookies
        set(value) { savedCookies = value }
    
    // ==================== Cookie Storage for WebView ====================
    
    /**
     * Saves all cookies from WebView as a single string (cookies separated by "|||")
     */
    var savedCookies: String?
        get() = getStringSafe("saved_cookies", null)
        set(value) = putStringSafe("saved_cookies", value)
        
    /**
     * Saves cookies specifically for Blerp domains
     */
    var savedBlerpCookies: String?
        get() = getStringSafe("saved_blerp_cookies", null)
        set(value) = putStringSafe("saved_blerp_cookies", value)
    
    /**
     * Extracts session_token from saved cookies and returns it
     */
    fun getSessionTokenFromCookies(): String? {
        val cookies = savedCookies ?: return null
        // Cookies are stored as "name=value; ..." format, separated by "|:|"
        val cookieList = cookies.split("|:|")
        for (cookie in cookieList) {
            if (cookie.contains("session_token=")) {
                // Extract the value
                val parts = cookie.split(";")
                for (part in parts) {
                    val trimmed = part.trim()
                    if (trimmed.startsWith("session_token=")) {
                        return trimmed.substring("session_token=".length)
                    }
                }
            }
        }
        return null
    }
    
    /**
     * Saves cookies for a specific domain
     * @param cookieString The full cookie string from CookieManager.getCookie()
     */
    fun appendCookies(@Suppress("UNUSED_PARAMETER") domain: String, cookieString: String?) {
        if (cookieString.isNullOrEmpty()) return
        val current = savedCookies ?: ""
        val newCookies = if (current.isEmpty()) cookieString else "$current|:|$cookieString"
        savedCookies = newCookies
    }

    var lastKnownLiveChannelIds: Set<String>
        get() = prefs.getStringSet("last_known_live_channels", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("last_known_live_channels", value).apply()

    var modEmoteChannelSlugs: Set<String>
        get() = prefs.getStringSet("mod_emote_channels", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("mod_emote_channels", value).apply()

    var recentEmoteIds: String?
        get() = prefs.getString("recent_emote_ids", null)
        set(value) = prefs.edit().putString("recent_emote_ids", value).apply()

    var lastWatchedChannelSlug: String?
        get() = prefs.getString("last_watched_channel_slug", null)
        set(value) = prefs.edit().putString("last_watched_channel_slug", value).apply()

    // Comma-separated slugs of recently watched channels (from followed list), most recent first.
    private var recentWatchedSlugsRaw: String?
        get() = prefs.getString("recent_watched_slugs", null)
        set(value) = prefs.edit().putString("recent_watched_slugs", value).apply()

    fun getRecentWatchedSlugs(): List<String> =
        recentWatchedSlugsRaw?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    fun saveRecentWatchedSlug(slug: String) {
        val current = getRecentWatchedSlugs().toMutableList()
        current.remove(slug)
        current.add(0, slug)
        recentWatchedSlugsRaw = current.take(30).joinToString(",")
    }

    // ==================== Chat Highlight Settings ====================
    
    var highlightOwnMessages: Boolean
        get() = prefs.getBoolean("highlight_own_messages", true)
        set(value) = prefs.edit().putBoolean("highlight_own_messages", value).apply()

    var highlightMentions: Boolean
        get() = prefs.getBoolean("highlight_mentions", true)
        set(value) = prefs.edit().putBoolean("highlight_mentions", value).apply()

    var highlightMods: Boolean
        get() = prefs.getBoolean("highlight_mods", true)
        set(value) = prefs.edit().putBoolean("highlight_mods", value).apply()

    var highlightVips: Boolean
        get() = prefs.getBoolean("highlight_vips", true)
        set(value) = prefs.edit().putBoolean("highlight_vips", value).apply()

    var highlightOg: Boolean
        get() = prefs.getBoolean("highlight_og", true)
        set(value) = prefs.edit().putBoolean("highlight_og", value).apply()

    var chatUseNameColorForHighlight: Boolean
        get() = prefs.getBoolean("chat_use_name_color_for_highlight", false)
        set(value) = prefs.edit().putBoolean("chat_use_name_color_for_highlight", value).apply()

    // When true, the user's name color randomly changes to a different color after each sent chat message.
    var chatRandomizeNameColorOnSend: Boolean
        get() = prefs.getBoolean("chat_randomize_name_color_on_send", false)
        set(value) = prefs.edit().putBoolean("chat_randomize_name_color_on_send", value).apply()

    // When true, highlighted messages are shown with a translucent filled background of the
    // highlight colour instead of just a coloured border.
    var highlightFillBackground: Boolean
        get() = prefs.getBoolean("highlight_fill_background", false)
        set(value) = prefs.edit().putBoolean("highlight_fill_background", value).apply()

    var vibrateOnMentions: Boolean
        get() = prefs.getBoolean("vibrate_on_mentions", true)
        set(value) = prefs.edit().putBoolean("vibrate_on_mentions", value).apply()

    // Plays a short, soft sound when the user is mentioned. Off by default (opt-in).
    var soundOnMentions: Boolean
        get() = prefs.getBoolean("sound_on_mentions", false)
        set(value) = prefs.edit().putBoolean("sound_on_mentions", value).apply()

    // Posts a system notification on mention/reply, but only while NOT actively watching in
    // the foreground (screen locked, PIP, or background audio). Off by default (opt-in).
    var notifyOnMentions: Boolean
        get() = prefs.getBoolean("notify_on_mentions", false)
        set(value) = prefs.edit().putBoolean("notify_on_mentions", value).apply()

    // When enabled, messages containing the user's username (without the @ prefix) will also
    // be treated as mentions. Fuzzy: leading/trailing word-boundary, underscore ↔ space/nothing
    // variants are all matched. Off by default (opt-in).
    var nickDetectionEnabled: Boolean
        get() = prefs.getBoolean("nick_detection_enabled", false)
        set(value) = prefs.edit().putBoolean("nick_detection_enabled", value).apply()

    var showPinnedGifts: Boolean
        get() = prefs.getBoolean("show_pinned_gifts", true)
        set(value) = prefs.edit().putBoolean("show_pinned_gifts", value).apply()

    var emoteComboEnabled: Boolean
        get() = prefs.getBoolean("emote_combo_enabled", false)
        set(value) = prefs.edit().putBoolean("emote_combo_enabled", value).apply()

    var floatingEmotesEnabled: Boolean
        get() = prefs.getBoolean("floating_emotes_enabled", false)
        set(value) = prefs.edit().putBoolean("floating_emotes_enabled", value).apply()

    var lowBatteryModeEnabled: Boolean
        get() = prefs.getBoolean("low_battery_mode_enabled", false)
        set(value) = prefs.edit().putBoolean("low_battery_mode_enabled", value).apply()

    // --- Battery saver: per-surface animation controls ---
    var chatEmotesAnimated: Boolean
        get() = prefs.getBoolean("chat_emotes_animated", true)
        set(value) = prefs.edit().putBoolean("chat_emotes_animated", value).apply()

    // Frame-rate cap for animated chat emotes. Allowed values: 15, 30, 60.
    var chatEmoteFps: Int
        get() = prefs.getInt("chat_emote_fps", 30)
        set(value) = prefs.edit().putInt("chat_emote_fps", value).apply()

    // How the Active Chatters panel splits its list — a ChatterGrouping name.
    var activeChattersGrouping: String
        get() = prefs.getString("active_chatters_grouping", "ROLE") ?: "ROLE"
        set(value) = prefs.edit().putString("active_chatters_grouping", value).apply()

    // Ordering within each Active Chatters section — a ChatterSort name.
    var activeChattersSort: String
        get() = prefs.getString("active_chatters_sort", "MESSAGES") ?: "MESSAGES"
        set(value) = prefs.edit().putString("active_chatters_sort", value).apply()

    var activeChattersSortDescending: Boolean
        get() = prefs.getBoolean("active_chatters_sort_desc", true)
        set(value) = prefs.edit().putBoolean("active_chatters_sort_desc", value).apply()

    var subscriberBadgesAnimated: Boolean
        get() = prefs.getBoolean("subscriber_badges_animated", true)
        set(value) = prefs.edit().putBoolean("subscriber_badges_animated", value).apply()

    var quickPanelEmotesAnimated: Boolean
        get() = prefs.getBoolean("quick_panel_emotes_animated", true)
        set(value) = prefs.edit().putBoolean("quick_panel_emotes_animated", value).apply()

    // --- Battery saver: individually toggleable effects (only apply while the master
    // lowBatteryModeEnabled is ON). Default true = the master keeps its full behaviour. ---
    var batterySaverLimitQuality: Boolean
        get() = prefs.getBoolean("battery_saver_limit_quality", true)
        set(value) = prefs.edit().putBoolean("battery_saver_limit_quality", value).apply()

    var batterySaverSlowTimers: Boolean
        get() = prefs.getBoolean("battery_saver_slow_timers", true)
        set(value) = prefs.edit().putBoolean("battery_saver_slow_timers", value).apply()

    var batterySaverDisableShimmer: Boolean
        get() = prefs.getBoolean("battery_saver_disable_shimmer", true)
        set(value) = prefs.edit().putBoolean("battery_saver_disable_shimmer", value).apply()

    var batterySaverPauseChatInPip: Boolean
        get() = prefs.getBoolean("battery_saver_pause_chat_pip", true)
        set(value) = prefs.edit().putBoolean("battery_saver_pause_chat_pip", value).apply()

    // ==================== Developer / Mock Mode ====================

    var mockModeEnabled: Boolean
        get() = prefs.getBoolean("mock_mode_enabled", false)
        set(value) = prefs.edit().putBoolean("mock_mode_enabled", value).apply()

    var lastSeenWhatsNewVersion: String
        get() = prefs.getString("last_seen_whats_new_version", "") ?: ""
        set(value) = prefs.edit().putString("last_seen_whats_new_version", value).apply()

    var lastSeenSettingsVersionCode: Int
        get() = prefs.getInt("last_seen_settings_version_code", 0)
        set(value) = prefs.edit().putInt("last_seen_settings_version_code", value).apply()

    var dismissedNewSettingKeys: Set<String>
        get() = prefs.getStringSet("dismissed_new_setting_keys", emptySet())
            ?.map { SettingsNewBadgePolicy.normalizeKey(it) }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()
        set(value) {
            val normalized = value
                .map { SettingsNewBadgePolicy.normalizeKey(it) }
                .filter { it.isNotEmpty() }
                .toCollection(LinkedHashSet())
            prefs.edit().putStringSet("dismissed_new_setting_keys", normalized).apply()
        }

    // Analytics (Privacy-focused - users can opt-out)
    var analyticsEnabled: Boolean
        get() = prefs.getBoolean("analytics_enabled", true)
        set(value) = prefs.edit().putBoolean("analytics_enabled", value).apply()

    var chatRefreshRate: Long
        get() {
            val migratedKey = "chat_refresh_rate_migrated_v259"
            val alreadyMigrated = prefs.getBoolean(migratedKey, false)
            if (!alreadyMigrated) {
                val stored = if (prefs.contains("chat_refresh_rate")) {
                    prefs.getLong("chat_refresh_rate", CHAT_REFRESH_RATE_DEFAULT)
                } else {
                    null
                }
                val migratedValue = ChatFlushPolicy.migrateLegacyDefaultRefreshRateMs(stored, false)
                val editor = prefs.edit().putBoolean(migratedKey, true)
                if (migratedValue != null) {
                    editor.putLong("chat_refresh_rate", migratedValue)
                }
                editor.apply()
                if (migratedValue != null) return migratedValue
            }
            return ChatFlushPolicy.normalizeRefreshRateMs(
                prefs.getLong("chat_refresh_rate", CHAT_REFRESH_RATE_DEFAULT)
            )
        }
        set(value) = prefs.edit()
            .putBoolean("chat_refresh_rate_migrated_v259", true)
            .putLong("chat_refresh_rate", ChatFlushPolicy.normalizeRefreshRateMs(value))
            .apply()

    var quickEmoteBarEnabled: Boolean
        get() = prefs.getBoolean("quick_emote_bar_enabled", QUICK_EMOTE_BAR_ENABLED_DEFAULT)
        set(value) = prefs.edit().putBoolean("quick_emote_bar_enabled", value).apply()

    var quickEmoteBarScale: Int
        get() = prefs.getInt("quick_emote_bar_scale", QUICK_EMOTE_BAR_SCALE_DEFAULT)
            .coerceIn(QUICK_EMOTE_BAR_SCALE_MIN, QUICK_EMOTE_BAR_SCALE_MAX)
        set(value) = prefs.edit().putInt(
            "quick_emote_bar_scale",
            value.coerceIn(QUICK_EMOTE_BAR_SCALE_MIN, QUICK_EMOTE_BAR_SCALE_MAX)
        ).apply()

    var recentCategoriesRaw: String?
        get() = prefs.getString("recent_categories", null)
        set(value) = prefs.edit().putString("recent_categories", value).apply()

    fun getRecentCategories(): List<String> {
        val raw = recentCategoriesRaw ?: return emptyList()
        return raw.split(",").filter { it.isNotBlank() }
    }

    fun addRecentCategory(categoryName: String) {
        val current = getRecentCategories().toMutableList()
        current.remove(categoryName) // Remove if exists to move to top
        current.add(0, categoryName)
        
        // Keep only top 10
        val limited = if (current.size > 10) current.take(10) else current
        recentCategoriesRaw = limited.joinToString(",")
    }

    private var legacySearchHistoryRaw: String?
        get() = prefs.getString("search_history_legacy", null)
        set(value) = prefs.edit().putString("search_history_legacy", value).apply()

    var searchHistoryRaw: String?
        get() = prefs.getString("search_history", null)
        set(value) = prefs.edit().putString("search_history", value).apply()

    fun getSearchHistory(): List<String> {
        val raw = legacySearchHistoryRaw ?: return emptyList()
        return raw.split("|||").filter { it.isNotBlank() }
    }

    fun addSearchHistory(query: String) {
        if (query.isBlank()) return
        val current = getSearchHistory().toMutableList()
        current.remove(query)
        current.add(0, query)
        val limited = if (current.size > 15) current.take(15) else current
        legacySearchHistoryRaw = limited.joinToString("|||")
    }

    fun clearSearchHistory() {
        searchHistoryRaw = null
        legacySearchHistoryRaw = null
    }

    private val gson = Gson()

    data class HistoryEntry(
        @SerializedName("type") val type: String, // "query", "channel", "category"
        @SerializedName("query") val query: String? = null,
        @SerializedName("channelItem") val channelItem: dev.xacnio.kciktv.shared.data.model.SearchResultItem.ChannelResult? = null,
        @SerializedName("categoryItem") val categoryItem: dev.xacnio.kciktv.shared.data.model.SearchResultItem.CategoryResult? = null,
        @SerializedName("timestamp") val timestamp: Long = System.currentTimeMillis()
    )

    fun getSearchHistoryItems(): List<HistoryEntry> {
        val raw = searchHistoryRaw ?: return emptyList()
        val parsed = PrefsJsonSanitizer.parseSearchHistory(raw, gson)
        if (parsed.droppedAny) {
            searchHistoryRaw = if (parsed.items.isEmpty()) null else gson.toJson(parsed.items)
        }
        return parsed.items
    }

    fun addSearchHistoryEntry(entry: HistoryEntry) {
        val current = getSearchHistoryItems().toMutableList()
        
        // Remove duplicates of same content
        current.removeAll { 
            when (entry.type) {
                "query" -> it.type == "query" && it.query == entry.query
                "channel" -> it.type == "channel" && it.channelItem?.slug == entry.channelItem?.slug
                "category" -> it.type == "category" && it.categoryItem?.slug == entry.categoryItem?.slug
                else -> false
            }
        }
        
        current.add(0, entry)
        val limited = if (current.size > 20) current.take(20) else current
        searchHistoryRaw = gson.toJson(limited)
    }
    fun getChannelRecentEmoteIds(channelId: Long): String? {
        return prefs.getString("recent_emote_ids_$channelId", null)
    }

    fun setChannelRecentEmoteIds(channelId: Long, value: String) {
        prefs.edit().putString("recent_emote_ids_$channelId", value).apply()
    }

    fun getAcceptedRuleHash(slug: String): String? {
        return prefs.getString("chat_rules_accepted_$slug", null)
    }

    fun setAcceptedRuleHash(slug: String, hash: String) {
        prefs.edit().putString("chat_rules_accepted_$slug", hash).apply()
    }

    // ==================== VOD Watch History ====================

    data class VodWatchState(
        @SerializedName("videoId") val videoId: String,
        @SerializedName("videoTitle") val videoTitle: String?,
        @SerializedName("thumbnailUrl") val thumbnailUrl: String?,
        @SerializedName("duration") val duration: Long,
        @SerializedName("watchedDuration") val watchedDuration: Long,
        @SerializedName("sourceUrl") val sourceUrl: String?,
        @SerializedName("channelName") val channelName: String?,
        @SerializedName("channelSlug") val channelSlug: String?,
        @SerializedName("profilePic") val profilePic: String?,
        @SerializedName("categoryName") val categoryName: String? = null,
        @SerializedName("categorySlug") val categorySlug: String? = null,
        @SerializedName("channelId") val channelId: String? = null,
        @SerializedName("lastWatchedTimestamp") val lastWatchedTimestamp: Long = System.currentTimeMillis()
    )

    var vodWatchHistoryRaw: String?
        get() = prefs.getString("vod_watch_history", null)
        set(value) = prefs.edit().putString("vod_watch_history", value).apply()

    fun getVodWatchHistory(): List<VodWatchState> {
        val raw = vodWatchHistoryRaw ?: return emptyList()
        val parsed = PrefsJsonSanitizer.parseVodWatchHistory(raw, gson)
        if (parsed.droppedAny) {
            vodWatchHistoryRaw = if (parsed.items.isEmpty()) null else gson.toJson(parsed.items)
        }
        return parsed.items
    }

    fun saveVodProgress(state: VodWatchState) {
        val current = getVodWatchHistory().toMutableList()
        
        // Remove existing entry for same video
        current.removeAll { it.videoId == state.videoId }
        
        // Add new state to top
        current.add(0, state)
        
        // Limit history size (e.g. 50 items)
        val limited = if (current.size > 50) current.take(50) else current
        
        vodWatchHistoryRaw = gson.toJson(limited)
    }

    fun getVodProgress(videoId: String): VodWatchState? {
        return getVodWatchHistory().find { it.videoId == videoId }
    }

    fun clearVodWatchHistory() {
        prefs.edit().remove("vod_watch_history").apply()
    }

    fun removeVodProgress(videoId: String) {
        val current = getVodWatchHistory().toMutableList()
        val removed = current.removeAll { it.videoId == videoId }
        if (removed) {
            vodWatchHistoryRaw = gson.toJson(current)
        }
    }

    // === Trusted Domains for Link Previews ===

    private val defaultTrustedDomains: Set<String>
        get() = dev.xacnio.kciktv.shared.util.Constants.Urls.TRUSTED_DOMAINS.toSet()

    var trustedDomains: Set<String>
        get() {
            val stored = prefs.getStringSet("trusted_domains", null)
            return stored ?: defaultTrustedDomains
        }
        set(value) = prefs.edit().putStringSet("trusted_domains", value).apply()

    fun addTrustedDomain(domain: String) {
        val current = trustedDomains.toMutableSet()
        current.add(domain.lowercase().trim())
        trustedDomains = current
    }

    fun removeTrustedDomain(domain: String) {
        val current = trustedDomains.toMutableSet()
        current.remove(domain.lowercase().trim())
        trustedDomains = current
    }

    fun resetTrustedDomains() {
        prefs.edit().remove("trusted_domains").apply()
    }

    // === Network Proxy (Advanced) ===
    // Only applied to kick.com, web.kick.com and search.kick.com traffic.

    var proxyEnabled: Boolean
        get() = prefs.getBoolean("proxy_enabled", false)
        set(value) = prefs.edit().putBoolean("proxy_enabled", value).apply()

    /** "http" or "socks5" */
    var proxyType: String
        get() = prefs.getString("proxy_type", "socks5") ?: "socks5"
        set(value) = prefs.edit().putString("proxy_type", value).apply()

    /**
     * "critical" (default) routes only the channel/video API endpoints that Kick can
     * geo-block (api/v2/channels, api/v1/channels, api/v1/video) through the proxy.
     * "all" routes every kick.com/web.kick.com/search.kick.com API call through it.
     */
    var proxyScope: String
        get() = prefs.getString("proxy_scope", "critical") ?: "critical"
        set(value) = prefs.edit().putString("proxy_scope", value).apply()

    var proxyHost: String
        get() = prefs.getString("proxy_host", "") ?: ""
        set(value) = prefs.edit().putString("proxy_host", value).apply()

    var proxyPort: Int
        get() = prefs.getInt("proxy_port", 0)
        set(value) = prefs.edit().putInt("proxy_port", value).apply()

    var proxyUsername: String?
        get() = getStringSafe("proxy_username", null)
        set(value) = putStringSafe("proxy_username", value)

    var proxyPassword: String?
        get() = getStringSafe("proxy_password", null)
        set(value) = putStringSafe("proxy_password", value)

    var sideChatWidthPercent: Int
        get() = prefs.getInt("side_chat_width_percent", SIDE_CHAT_WIDTH_DEFAULT).coerceIn(SIDE_CHAT_WIDTH_MIN, SIDE_CHAT_WIDTH_MAX)
        set(value) = prefs.edit().putInt("side_chat_width_percent", value.coerceIn(SIDE_CHAT_WIDTH_MIN, SIDE_CHAT_WIDTH_MAX)).apply()

    var sideChatResizeHandleEnabled: Boolean
        get() = prefs.getBoolean("side_chat_resize_handle_enabled", true)
        set(value) = prefs.edit().putBoolean("side_chat_resize_handle_enabled", value).apply()

    var transparentChatOverlayEnabled: Boolean
        get() = prefs.getBoolean("transparent_chat_overlay_enabled", false)
        set(value) = prefs.edit().putBoolean("transparent_chat_overlay_enabled", value).apply()

    var chatOverlayOpacityPercent: Int
        get() = prefs.getInt("chat_overlay_opacity_percent", CHAT_OVERLAY_OPACITY_DEFAULT)
            .coerceIn(CHAT_OVERLAY_OPACITY_MIN, CHAT_OVERLAY_OPACITY_MAX)
        set(value) = prefs.edit().putInt(
            "chat_overlay_opacity_percent",
            value.coerceIn(CHAT_OVERLAY_OPACITY_MIN, CHAT_OVERLAY_OPACITY_MAX)
        ).apply()

    var chatOverlayEdgeMarginPercent: Int
        get() = prefs.getInt("chat_overlay_edge_margin_percent", CHAT_OVERLAY_EDGE_MARGIN_DEFAULT)
            .coerceIn(CHAT_OVERLAY_EDGE_MARGIN_MIN, CHAT_OVERLAY_EDGE_MARGIN_MAX)
        set(value) = prefs.edit().putInt(
            "chat_overlay_edge_margin_percent",
            value.coerceIn(CHAT_OVERLAY_EDGE_MARGIN_MIN, CHAT_OVERLAY_EDGE_MARGIN_MAX)
        ).apply()

    fun resetChatSettingsToDefaults() {
        val editor = prefs.edit()
        ChatSettingsDefaults.defaults.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
            }
        }
        editor.apply()
    }

    var chatMessageScale: Int
        get() = prefs.getInt("chat_message_scale", CHAT_SCALE_DEFAULT).coerceIn(CHAT_SCALE_MIN, CHAT_SCALE_MAX)
        set(value) = prefs.edit().putInt("chat_message_scale", value.coerceIn(CHAT_SCALE_MIN, CHAT_SCALE_MAX)).apply()

    var chatMessageSpacingDp: Int
        get() = prefs.getInt("chat_message_spacing_dp", CHAT_SPACING_DEFAULT).coerceIn(CHAT_SPACING_MIN, CHAT_SPACING_MAX)
        set(value) = prefs.edit().putInt("chat_message_spacing_dp", value.coerceIn(CHAT_SPACING_MIN, CHAT_SPACING_MAX)).apply()

    var chatHorizontalPaddingDp: Int
        get() = prefs.getInt("chat_horizontal_padding_dp", CHAT_HORIZONTAL_PADDING_DEFAULT)
            .coerceIn(CHAT_HORIZONTAL_PADDING_MIN, CHAT_HORIZONTAL_PADDING_MAX)
        set(value) = prefs.edit().putInt(
            "chat_horizontal_padding_dp",
            value.coerceIn(CHAT_HORIZONTAL_PADDING_MIN, CHAT_HORIZONTAL_PADDING_MAX)
        ).apply()

    var chatPinchToResizeEnabled: Boolean
        get() = prefs.getBoolean("chat_pinch_to_resize_enabled", true)
        set(value) = prefs.edit().putBoolean("chat_pinch_to_resize_enabled", value).apply()

    var fullscreenSensorRotation: Boolean
        get() = prefs.getBoolean("fullscreen_sensor_rotation", true)
        set(value) = prefs.edit().putBoolean("fullscreen_sensor_rotation", value).apply()

    var playerRotationMode: String
        get() {
            val stored = prefs.getString("player_rotation_mode", null)
            return if (stored != null) {
                PlayerOrientationPolicy.normalizeMode(stored)
            } else {
                if (fullscreenSensorRotation) {
                    PlayerOrientationPolicy.MODE_LANDSCAPE_FLIP
                } else {
                    PlayerOrientationPolicy.MODE_OFF
                }
            }
        }
        set(value) {
            val normalized = PlayerOrientationPolicy.normalizeMode(value)
            prefs.edit()
                .putString("player_rotation_mode", normalized)
                .putBoolean("fullscreen_sensor_rotation", normalized != PlayerOrientationPolicy.MODE_OFF)
                .apply()
        }

    var drawUnderCutout: Boolean
        get() = prefs.getBoolean("draw_under_cutout", true)
        set(value) = prefs.edit().putBoolean("draw_under_cutout", value).apply()

    var fullscreenResizeMode: String
        get() = VideoCutoutScalingPolicy.fromPref(
            prefs.getString("fullscreen_resize_mode", RESIZE_MODE_FIT)
        ).prefValue
        set(value) = prefs.edit().putString(
            "fullscreen_resize_mode",
            VideoCutoutScalingPolicy.fromPref(value).prefValue
        ).apply()

    var videoPinchToZoomEnabled: Boolean
        get() = prefs.getBoolean("video_pinch_to_zoom_enabled", true)
        set(value) = prefs.edit().putBoolean("video_pinch_to_zoom_enabled", value).apply()

    var fullscreenSwipeDownMode: String
        get() = FullscreenSwipeGesturePolicy.normalizeMode(
            prefs.getString("fullscreen_swipe_down_mode", FullscreenSwipeGesturePolicy.MODE_ALL)
        )
        set(value) = prefs.edit().putString(
            "fullscreen_swipe_down_mode",
            FullscreenSwipeGesturePolicy.normalizeMode(value)
        ).apply()

    var theatreModeEnabled: Boolean
        get() = prefs.getBoolean("theatre_mode_enabled", true)
        set(value) = prefs.edit().putBoolean("theatre_mode_enabled", value).apply()

    var sleepTimerActionMode: String
        get() = SleepTimerPolicy.normalizeActionMode(
            prefs.getString("sleep_timer_action_mode", SleepTimerPolicy.ACTION_PAUSE)
        )
        set(value) = prefs.edit().putString(
            "sleep_timer_action_mode",
            SleepTimerPolicy.normalizeActionMode(value)
        ).apply()

    // ==================== Stall Recovery & Screen-Off ====================

    var autoReloadOnStallEnabled: Boolean
        get() = prefs.getBoolean("auto_reload_on_stall_enabled", false)
        set(value) = prefs.edit().putBoolean("auto_reload_on_stall_enabled", value).apply()

    var stallTimeoutSeconds: Int
        get() = PlayerStallPolicy.clampStallTimeoutSec(
            prefs.getInt("stall_timeout_seconds", PlayerStallPolicy.DEFAULT_STALL_TIMEOUT_SEC)
        )
        set(value) = prefs.edit().putInt(
            "stall_timeout_seconds",
            PlayerStallPolicy.clampStallTimeoutSec(value)
        ).apply()

    var screenOffWhenStalledEnabled: Boolean
        get() = prefs.getBoolean("screen_off_when_stalled_enabled", true)
        set(value) = prefs.edit().putBoolean("screen_off_when_stalled_enabled", value).apply()

    // ==================== Chat Display & Local Blacklist ====================

    var chatAlternatingRowsEnabled: Boolean
        get() = prefs.getBoolean("chat_alternating_rows_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_alternating_rows_enabled", value).apply()

    var chatColoredMeEnabled: Boolean
        get() = prefs.getBoolean("chat_colored_me_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_colored_me_enabled", value).apply()

    var chatBlacklistWords: String
        get() = prefs.getString("chat_blacklist_words", "") ?: ""
        set(value) = prefs.edit().putString("chat_blacklist_words", value).apply()

    var chatBlacklistUsers: String
        get() = prefs.getString("chat_blacklist_users", "") ?: ""
        set(value) = prefs.edit().putString("chat_blacklist_users", value).apply()

    // ==================== Chat Noise Filters, Highlight Words & QoL ====================

    var chatHideBotsEnabled: Boolean
        get() = prefs.getBoolean("chat_hide_bots_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_hide_bots_enabled", value).apply()

    var chatHideSubNoticesEnabled: Boolean
        get() = prefs.getBoolean("chat_hide_sub_notices_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_hide_sub_notices_enabled", value).apply()

    var chatHideRedemptionsEnabled: Boolean
        get() = prefs.getBoolean("chat_hide_redemptions_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_hide_redemptions_enabled", value).apply()

    var chatHideServiceMessagesEnabled: Boolean
        get() = prefs.getBoolean("chat_hide_service_messages_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_hide_service_messages_enabled", value).apply()

    var chatHighlightWords: String
        get() = prefs.getString("chat_highlight_words", "") ?: ""
        set(value) = prefs.edit().putString("chat_highlight_words", value).apply()

    var chatNoLinkDisclaimerEnabled: Boolean
        get() = prefs.getBoolean("chat_no_link_disclaimer_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_no_link_disclaimer_enabled", value).apply()

    var chatNoCopyToastEnabled: Boolean
        get() = prefs.getBoolean("chat_no_copy_toast_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_no_copy_toast_enabled", value).apply()

    var chatLinkPipEnabled: Boolean
        get() = prefs.getBoolean("chat_link_pip_enabled", false)
        set(value) = prefs.edit().putBoolean("chat_link_pip_enabled", value).apply()

    // ==================== Player Gestures, Startup Quality & QoL ====================

    var playerGesturesEnabled: Boolean
        get() = prefs.getBoolean("player_gestures_enabled", true)
        set(value) = prefs.edit().putBoolean("player_gestures_enabled", value).apply()

    var playerVerticalGesturesEnabled: Boolean
        get() = prefs.getBoolean("player_vertical_gestures_enabled", false)
        set(value) = prefs.edit().putBoolean("player_vertical_gestures_enabled", value).apply()

    var defaultQualityWifi: String
        get() = NetworkQualityPolicy.normalize(
            prefs.getString("default_quality_wifi", NetworkQualityPolicy.AUTO)
        )
        set(value) = prefs.edit()
            .putString("default_quality_wifi", NetworkQualityPolicy.normalize(value))
            .apply()

    var defaultQualityCellular: String
        get() = NetworkQualityPolicy.normalize(
            prefs.getString("default_quality_cellular", NetworkQualityPolicy.AUTO)
        )
        set(value) = prefs.edit()
            .putString("default_quality_cellular", NetworkQualityPolicy.normalize(value))
            .apply()

    var normalLatencyEnabled: Boolean
        get() = prefs.getBoolean("normal_latency_enabled", false)
        set(value) = prefs.edit().putBoolean("normal_latency_enabled", value).apply()

    var latencyLabelEnabled: Boolean
        get() = prefs.getBoolean("latency_label_enabled", false)
        set(value) = prefs.edit().putBoolean("latency_label_enabled", value).apply()

    var playerRefreshButtonEnabled: Boolean
        get() = prefs.getBoolean("player_refresh_button_enabled", false)
        set(value) = prefs.edit().putBoolean("player_refresh_button_enabled", value).apply()

    // ==================== Favorite Channels ====================

    var favoriteChannelSlugs: Set<String>
        get() = FavoriteChannelsPolicy.normalizeSet(
            prefs.getStringSet("favorite_channel_slugs", emptySet())
        )
        set(value) {
            val normalized = LinkedHashSet(FavoriteChannelsPolicy.normalizeSet(value))
            prefs.edit().putStringSet("favorite_channel_slugs", normalized).apply()
        }

    // ==================== Mini-Player & Player Overlays ====================

    var noMiniPlayerEnabled: Boolean
        get() = prefs.getBoolean("no_mini_player_enabled", false)
        set(value) = prefs.edit().putBoolean("no_mini_player_enabled", value).apply()

    var miniPlayerSwipeToCloseEnabled: Boolean
        get() = prefs.getBoolean("mini_player_swipe_to_close_enabled", true)
        set(value) = prefs.edit().putBoolean("mini_player_swipe_to_close_enabled", value).apply()

    var fullscreenBatteryBadgeEnabled: Boolean
        get() = prefs.getBoolean("fullscreen_battery_badge_enabled", false)
        set(value) = prefs.edit().putBoolean("fullscreen_battery_badge_enabled", value).apply()

    var showChattersCountEnabled: Boolean
        get() = prefs.getBoolean("show_chatters_count_enabled", false)
        set(value) = prefs.edit().putBoolean("show_chatters_count_enabled", value).apply()

    var uiMode: String
        get() = TvModeRoutingPolicy.normalizeUiMode(
            prefs.getString("ui_mode", UI_MODE_AUTO)
        )
        set(value) {
            prefs.edit()
                .putString("ui_mode", TvModeRoutingPolicy.normalizeUiMode(value))
                .commit()
        }

    var showMobileUiInTvExitDialog: Boolean
        get() = prefs.getBoolean("tv_exit_show_mobile_ui", false)
        set(value) = prefs.edit().putBoolean("tv_exit_show_mobile_ui", value).apply()

    var hideMatureWarning: Boolean
        get() = prefs.getBoolean("hide_mature_warning", false)
        set(value) = prefs.edit().putBoolean("hide_mature_warning", value).apply()

    // ==================== Notifications & Background Checks ====================

    var updateNotifyEnabled: Boolean
        get() = prefs.getBoolean("update_notify_enabled", true)
        set(value) = prefs.edit().putBoolean("update_notify_enabled", value).apply()

    var updateCheckIntervalHours: Int
        get() {
            val stored = prefs.getInt("update_check_interval_hours", UPDATE_CHECK_INTERVAL_HOURS_DEFAULT)
            return if (stored in VALID_UPDATE_CHECK_INTERVAL_HOURS) stored else UPDATE_CHECK_INTERVAL_HOURS_DEFAULT
        }
        set(value) {
            val normalized = if (value in VALID_UPDATE_CHECK_INTERVAL_HOURS) value else UPDATE_CHECK_INTERVAL_HOURS_DEFAULT
            prefs.edit().putInt("update_check_interval_hours", normalized).apply()
        }

    var lastNotifiedUpdateTag: String?
        get() = prefs.getString("last_notified_update_tag", null)
        set(value) {
            val editor = prefs.edit()
            if (value == null) {
                editor.remove("last_notified_update_tag")
            } else {
                editor.putString("last_notified_update_tag", value)
            }
            editor.apply()
        }

    var liveNotificationsEnabled: Boolean
        get() = prefs.getBoolean("live_notifications_enabled", false)
        set(value) = prefs.edit().putBoolean("live_notifications_enabled", value).apply()

    var liveNotificationsIntervalMinutes: Int
        get() {
            val stored = prefs.getInt("live_notifications_interval_minutes", LIVE_NOTIFICATIONS_INTERVAL_MINUTES_DEFAULT)
            return if (stored in VALID_LIVE_NOTIFICATIONS_INTERVAL_MINUTES) stored else LIVE_NOTIFICATIONS_INTERVAL_MINUTES_DEFAULT
        }
        set(value) {
            val normalized = if (value in VALID_LIVE_NOTIFICATIONS_INTERVAL_MINUTES) value else LIVE_NOTIFICATIONS_INTERVAL_MINUTES_DEFAULT
            prefs.edit().putInt("live_notifications_interval_minutes", normalized).apply()
        }

    var liveNotificationsMutedSlugs: Set<String>
        get() = prefs.getStringSet("live_notifications_muted_slugs", emptySet())
            ?.map { it.trim().lowercase(java.util.Locale.ROOT) }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()
        set(value) {
            val normalized = value
                .map { it.trim().lowercase(java.util.Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .toCollection(LinkedHashSet())
            prefs.edit().putStringSet("live_notifications_muted_slugs", normalized).apply()
        }

    var notifiedLiveSessions: Set<String>
        get() = prefs.getStringSet("notified_live_sessions", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("notified_live_sessions", LinkedHashSet(value)).apply()

    // ==================== Diagnostics & Safe Config Export/Import ====================

    var diagFileLoggingEnabled: Boolean
        get() = prefs.getBoolean("diag_file_logging_enabled", false)
        set(value) = prefs.edit().putBoolean("diag_file_logging_enabled", value).apply()

    var diagStallDetectorEnabled: Boolean
        get() = prefs.getBoolean("diag_stall_detector_enabled", true)
        set(value) = prefs.edit().putBoolean("diag_stall_detector_enabled", value).apply()

    /**
     * Exports ONLY strictly allowlisted, non-secret user preferences.
     * NEVER includes auth tokens, cookies, xsrf tokens, account profiles/secrets,
     * proxy credentials, or ephemeral watch/search history.
     */
    fun exportSafeSettingsMap(): Map<String, Any> {
        val out = LinkedHashMap<String, Any>(104)

        // Player
        out["player_engine"] = playerEngine
        out["mobile_quality_limit"] = mobileQualityLimit
        out["quality_limit"] = qualityLimit
        out["dynamic_quality_enabled"] = dynamicQualityEnabled
        out["catch_up_mode"] = catchUpMode
        out["background_audio_enabled"] = backgroundAudioEnabled
        out["auto_pip_enabled"] = autoPipEnabled
        out["fullscreen_sensor_rotation"] = fullscreenSensorRotation
        out["player_rotation_mode"] = playerRotationMode
        out["draw_under_cutout"] = drawUnderCutout
        out["fullscreen_resize_mode"] = fullscreenResizeMode
        out["video_pinch_to_zoom_enabled"] = videoPinchToZoomEnabled
        out["fullscreen_swipe_down_mode"] = fullscreenSwipeDownMode
        out["theatre_mode_enabled"] = theatreModeEnabled
        out["sleep_timer_action_mode"] = sleepTimerActionMode
        out["auto_reload_on_stall_enabled"] = autoReloadOnStallEnabled
        out["stall_timeout_seconds"] = stallTimeoutSeconds
        out["screen_off_when_stalled_enabled"] = screenOffWhenStalledEnabled
        out["no_mini_player_enabled"] = noMiniPlayerEnabled
        out["mini_player_swipe_to_close_enabled"] = miniPlayerSwipeToCloseEnabled
        out["fullscreen_battery_badge_enabled"] = fullscreenBatteryBadgeEnabled
        out["show_chatters_count_enabled"] = showChattersCountEnabled
        out["player_gestures_enabled"] = playerGesturesEnabled
        out["player_vertical_gestures_enabled"] = playerVerticalGesturesEnabled
        out["default_quality_wifi"] = defaultQualityWifi
        out["default_quality_cellular"] = defaultQualityCellular
        out["normal_latency_enabled"] = normalLatencyEnabled
        out["latency_label_enabled"] = latencyLabelEnabled
        out["player_refresh_button_enabled"] = playerRefreshButtonEnabled
        out["zap_delay"] = zapDelay
        out["hide_mature_warning"] = hideMatureWarning
        out["noise_reduction_level"] = noiseReductionLevel
        out["eq_bass_gain"] = eqBassGain
        out["eq_low_mid_gain"] = eqLowMidGain
        out["eq_mid_gain"] = eqMidGain
        out["eq_high_mid_gain"] = eqHighMidGain
        out["eq_treble_gain"] = eqTrebleGain
        out["eq_pre_amp_gain"] = eqPreAmpGain
        out["is_virtualizer_enabled"] = isVirtualizerEnabled
        out["virtualizer_strength"] = virtualizerStrength
        out["reverb_preset"] = reverbPreset

        // Chat
        out["chat_text_size"] = chatTextSize
        out["chat_emote_size"] = chatEmoteSize
        out["chat_message_scale"] = chatMessageScale
        out["chat_message_spacing_dp"] = chatMessageSpacingDp
        out["chat_horizontal_padding_dp"] = chatHorizontalPaddingDp
        out["side_chat_width_percent"] = sideChatWidthPercent
        out["transparent_chat_overlay_enabled"] = transparentChatOverlayEnabled
        out["chat_overlay_opacity_percent"] = chatOverlayOpacityPercent
        out["chat_overlay_edge_margin_percent"] = chatOverlayEdgeMarginPercent
        out["chat_show_timestamps"] = chatShowTimestamps
        out["chat_show_seconds"] = chatShowSeconds
        out["show_pinned_gifts"] = showPinnedGifts
        out["emote_combo_enabled"] = emoteComboEnabled
        out["floating_emotes_enabled"] = floatingEmotesEnabled
        out["quick_emote_bar_enabled"] = quickEmoteBarEnabled
        out["quick_emote_bar_scale"] = quickEmoteBarScale
        out["chat_pinch_to_resize_enabled"] = chatPinchToResizeEnabled
        out["side_chat_resize_handle_enabled"] = sideChatResizeHandleEnabled
        out["chat_message_animation"] = chatMessageAnimation
        out["highlight_own_messages"] = highlightOwnMessages
        out["highlight_mentions"] = highlightMentions
        out["highlight_mods"] = highlightMods
        out["highlight_vips"] = highlightVips
        out["highlight_og"] = highlightOg
        out["chat_use_name_color_for_highlight"] = chatUseNameColorForHighlight
        out["highlight_fill_background"] = highlightFillBackground
        out["vibrate_on_mentions"] = vibrateOnMentions
        out["sound_on_mentions"] = soundOnMentions
        out["notify_on_mentions"] = notifyOnMentions
        out["nick_detection_enabled"] = nickDetectionEnabled
        out["chat_randomize_name_color_on_send"] = chatRandomizeNameColorOnSend
        out["chat_refresh_rate"] = chatRefreshRate
        out["chat_emotes_animated"] = chatEmotesAnimated
        out["chat_emote_fps"] = chatEmoteFps
        out["subscriber_badges_animated"] = subscriberBadgesAnimated
        out["quick_panel_emotes_animated"] = quickPanelEmotesAnimated
        out["active_chatters_grouping"] = activeChattersGrouping
        out["active_chatters_sort"] = activeChattersSort
        out["active_chatters_sort_desc"] = activeChattersSortDescending
        out["chat_alternating_rows_enabled"] = chatAlternatingRowsEnabled
        out["chat_colored_me_enabled"] = chatColoredMeEnabled
        out["chat_blacklist_words"] = chatBlacklistWords
        out["chat_blacklist_users"] = chatBlacklistUsers
        out["chat_hide_bots_enabled"] = chatHideBotsEnabled
        out["chat_hide_sub_notices_enabled"] = chatHideSubNoticesEnabled
        out["chat_hide_redemptions_enabled"] = chatHideRedemptionsEnabled
        out["chat_hide_service_messages_enabled"] = chatHideServiceMessagesEnabled
        out["chat_highlight_words"] = chatHighlightWords
        out["chat_no_link_disclaimer_enabled"] = chatNoLinkDisclaimerEnabled
        out["chat_no_copy_toast_enabled"] = chatNoCopyToastEnabled
        out["chat_link_pip_enabled"] = chatLinkPipEnabled

        // Appearance / UI
        out["language"] = language
        out["app_font"] = appFont
        out["animations_enabled"] = animationsEnabled
        out["settings_system_palette"] = systemPaletteEnabled
        out["settings_palette_seed"] = systemPaletteSeed
        out["settings_app_icon_mode"] = appIconMode
        out["ui_mode"] = uiMode
        out["tv_exit_show_mobile_ui"] = showMobileUiInTvExitDialog
        out["mobile_layout_mode"] = mobileLayoutMode
        out["feed_content_fullscreen"] = isFeedContentFullscreen
        out["stream_feed_enabled"] = streamFeedEnabled
        out["startup_screen"] = startupScreen
        out["clip_content_fullscreen"] = isClipContentFullscreen
        out["info_delay"] = infoDelay
        out["info_transparency"] = infoTransparency

        // Battery / General
        out["low_battery_mode_enabled"] = lowBatteryModeEnabled
        out["battery_saver_limit_quality"] = batterySaverLimitQuality
        out["battery_saver_slow_timers"] = batterySaverSlowTimers
        out["battery_saver_disable_shimmer"] = batterySaverDisableShimmer
        out["battery_saver_pause_chat_pip"] = batterySaverPauseChatInPip
        out["auto_refresh_interval"] = autoRefreshInterval
        out["last_list_mode"] = lastListMode
        out["blerp_enabled"] = blerpEnabled
        out["global_sort_mode"] = globalSortMode
        out["analytics_enabled"] = analyticsEnabled
        out["blocked_categories"] = blockedCategories.sorted()
        out["stream_languages"] = streamLanguages.sorted()
        out["trusted_domains"] = trustedDomains.sorted()

        // Updates / Notifications
        out["auto_update_enabled"] = autoUpdateEnabled
        out["update_channel"] = updateChannel
        out["update_notify_enabled"] = updateNotifyEnabled
        out["update_check_interval_hours"] = updateCheckIntervalHours
        out["live_notifications_enabled"] = liveNotificationsEnabled
        out["live_notifications_interval_minutes"] = liveNotificationsIntervalMinutes
        out["live_notifications_muted_slugs"] = liveNotificationsMutedSlugs.sorted()
        out["favorite_channel_slugs"] = favoriteChannelSlugs.toList()

        // Non-secret Proxy (NEVER proxy_username / proxy_password)
        out["proxy_enabled"] = proxyEnabled
        out["proxy_type"] = proxyType
        out["proxy_scope"] = proxyScope
        out["proxy_host"] = proxyHost
        out["proxy_port"] = proxyPort

        // Diagnostics
        out["diag_file_logging_enabled"] = diagFileLoggingEnabled
        out["diag_stall_detector_enabled"] = diagStallDetectorEnabled

        return out
    }

    /**
     * Diagnostic-safe settings summary for shared logs: toggles/scalars plus counts only.
     * Personal lists (blocked/highlight words, blocked users, favorites, etc.) are NEVER included.
     * Full backup stays in [exportSafeSettingsMap].
     */
    fun exportDiagnosticSettings(): Map<String, Any?> =
        DiagnosticSettingsRedactor.redact(exportSafeSettingsMap())

    /**
     * Imports ONLY strictly allowlisted, non-secret preferences with type & range validation.
     * Unknown keys, secret keys (auth/cookies/xsrf/accounts/proxy credentials), and mistyped values
     * are ignored. Returns the number of applied preference entries.
     */
    fun importSafeSettingsMap(map: Map<String, Any?>): Int {
        var applied = 0

        fun asBool(v: Any?): Boolean? = v as? Boolean
        fun asStr(v: Any?): String? = v as? String
        fun asInt(v: Any?): Int? = when (v) {
            is Int -> v
            is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else null
            is Short -> v.toInt()
            is Byte -> v.toInt()
            is Number -> {
                val d = v.toDouble()
                if (d.isFinite() && d == kotlin.math.floor(d) && d >= Int.MIN_VALUE && d <= Int.MAX_VALUE) {
                    d.toInt()
                } else {
                    null
                }
            }
            else -> null
        }
        fun asLong(v: Any?): Long? = when (v) {
            is Long -> v
            is Int -> v.toLong()
            is Short -> v.toLong()
            is Byte -> v.toLong()
            is Number -> {
                val d = v.toDouble()
                if (d.isFinite() && d == kotlin.math.floor(d) &&
                    d >= Long.MIN_VALUE.toDouble() && d <= Long.MAX_VALUE.toDouble()
                ) {
                    d.toLong()
                } else {
                    null
                }
            }
            else -> null
        }
        fun asFloat(v: Any?): Float? = when (v) {
            is Float -> if (v.isFinite()) v else null
            is Number -> {
                val f = v.toFloat()
                if (f.isFinite()) f else null
            }
            else -> null
        }
        fun asStringSet(v: Any?): Set<String>? {
            val collection = v as? Collection<*> ?: return null
            val outSet = LinkedHashSet<String>(collection.size)
            for (item in collection) {
                val s = item as? String ?: return null
                outSet.add(s)
            }
            return outSet
        }

        for ((key, rawValue) in map) {
            when (key) {
                // Player
                "player_engine" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { playerEngine = it; applied++ }
                "mobile_quality_limit" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { mobileQualityLimit = it; applied++ }
                "quality_limit" -> asInt(rawValue)?.takeIf { it >= -1 }?.let { qualityLimit = it; applied++ }
                "dynamic_quality_enabled" -> asBool(rawValue)?.let { dynamicQualityEnabled = it; applied++ }
                "catch_up_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { catchUpMode = it; applied++ }
                "background_audio_enabled" -> asBool(rawValue)?.let { backgroundAudioEnabled = it; applied++ }
                "auto_pip_enabled" -> asBool(rawValue)?.let { autoPipEnabled = it; applied++ }
                "fullscreen_sensor_rotation" -> asBool(rawValue)?.let { fullscreenSensorRotation = it; applied++ }
                "player_rotation_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { playerRotationMode = it; applied++ }
                "draw_under_cutout" -> asBool(rawValue)?.let { drawUnderCutout = it; applied++ }
                "fullscreen_resize_mode" -> asStr(rawValue)?.let { fullscreenResizeMode = it; applied++ }
                "video_pinch_to_zoom_enabled" -> asBool(rawValue)?.let { videoPinchToZoomEnabled = it; applied++ }
                "fullscreen_swipe_down_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { fullscreenSwipeDownMode = it; applied++ }
                "theatre_mode_enabled" -> asBool(rawValue)?.let { theatreModeEnabled = it; applied++ }
                "sleep_timer_action_mode" -> asStr(rawValue)?.takeIf { it in SleepTimerPolicy.VALID_ACTION_MODES }?.let { sleepTimerActionMode = it; applied++ }
                "auto_reload_on_stall_enabled" -> asBool(rawValue)?.let { autoReloadOnStallEnabled = it; applied++ }
                "stall_timeout_seconds" -> asInt(rawValue)?.let { stallTimeoutSeconds = it; applied++ }
                "screen_off_when_stalled_enabled" -> asBool(rawValue)?.let { screenOffWhenStalledEnabled = it; applied++ }
                "no_mini_player_enabled" -> asBool(rawValue)?.let { noMiniPlayerEnabled = it; applied++ }
                "mini_player_swipe_to_close_enabled" -> asBool(rawValue)?.let { miniPlayerSwipeToCloseEnabled = it; applied++ }
                "fullscreen_battery_badge_enabled" -> asBool(rawValue)?.let { fullscreenBatteryBadgeEnabled = it; applied++ }
                "show_chatters_count_enabled" -> asBool(rawValue)?.let { showChattersCountEnabled = it; applied++ }
                "player_gestures_enabled" -> asBool(rawValue)?.let { playerGesturesEnabled = it; applied++ }
                "player_vertical_gestures_enabled" -> asBool(rawValue)?.let { playerVerticalGesturesEnabled = it; applied++ }
                "default_quality_wifi" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { defaultQualityWifi = it; applied++ }
                "default_quality_cellular" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { defaultQualityCellular = it; applied++ }
                "normal_latency_enabled" -> asBool(rawValue)?.let { normalLatencyEnabled = it; applied++ }
                "latency_label_enabled" -> asBool(rawValue)?.let { latencyLabelEnabled = it; applied++ }
                "player_refresh_button_enabled" -> asBool(rawValue)?.let { playerRefreshButtonEnabled = it; applied++ }
                "zap_delay" -> asInt(rawValue)?.takeIf { it in 0..5000 }?.let { zapDelay = it; applied++ }
                "hide_mature_warning" -> asBool(rawValue)?.let { hideMatureWarning = it; applied++ }
                "noise_reduction_level" -> asInt(rawValue)?.let { noiseReductionLevel = it; applied++ }
                "eq_bass_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqBassGain = it; applied++ }
                "eq_low_mid_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqLowMidGain = it; applied++ }
                "eq_mid_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqMidGain = it; applied++ }
                "eq_high_mid_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqHighMidGain = it; applied++ }
                "eq_treble_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqTrebleGain = it; applied++ }
                "eq_pre_amp_gain" -> asFloat(rawValue)?.takeIf { it in -24f..24f }?.let { eqPreAmpGain = it; applied++ }
                "is_virtualizer_enabled" -> asBool(rawValue)?.let { isVirtualizerEnabled = it; applied++ }
                "virtualizer_strength" -> asInt(rawValue)?.takeIf { it in 0..1000 }?.let { virtualizerStrength = it; applied++ }
                "reverb_preset" -> asInt(rawValue)?.takeIf { it in 0..6 }?.let { reverbPreset = it; applied++ }

                // Chat
                "chat_text_size" -> asFloat(rawValue)?.takeIf { it in 8f..32f }?.let { chatTextSize = it; applied++ }
                "chat_emote_size" -> asFloat(rawValue)?.takeIf { it in 0.5f..5.0f }?.let { chatEmoteSize = it; applied++ }
                "chat_message_scale" -> asInt(rawValue)?.let { chatMessageScale = it; applied++ }
                "chat_message_spacing_dp" -> asInt(rawValue)?.let { chatMessageSpacingDp = it; applied++ }
                "chat_horizontal_padding_dp" -> asInt(rawValue)?.let { chatHorizontalPaddingDp = it; applied++ }
                "side_chat_width_percent" -> asInt(rawValue)?.let { sideChatWidthPercent = it; applied++ }
                "transparent_chat_overlay_enabled" -> asBool(rawValue)?.let { transparentChatOverlayEnabled = it; applied++ }
                "chat_overlay_opacity_percent" -> asInt(rawValue)?.let { chatOverlayOpacityPercent = it; applied++ }
                "chat_overlay_edge_margin_percent" -> asInt(rawValue)?.let { chatOverlayEdgeMarginPercent = it; applied++ }
                "chat_show_timestamps" -> asBool(rawValue)?.let { chatShowTimestamps = it; applied++ }
                "chat_show_seconds" -> asBool(rawValue)?.let { chatShowSeconds = it; applied++ }
                "show_pinned_gifts" -> asBool(rawValue)?.let { showPinnedGifts = it; applied++ }
                "emote_combo_enabled" -> asBool(rawValue)?.let { emoteComboEnabled = it; applied++ }
                "floating_emotes_enabled" -> asBool(rawValue)?.let { floatingEmotesEnabled = it; applied++ }
                "quick_emote_bar_enabled" -> asBool(rawValue)?.let { quickEmoteBarEnabled = it; applied++ }
                "quick_emote_bar_scale" -> asInt(rawValue)?.let { quickEmoteBarScale = it; applied++ }
                "chat_pinch_to_resize_enabled" -> asBool(rawValue)?.let { chatPinchToResizeEnabled = it; applied++ }
                "side_chat_resize_handle_enabled" -> asBool(rawValue)?.let { sideChatResizeHandleEnabled = it; applied++ }
                "chat_message_animation" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { chatMessageAnimation = it; applied++ }
                "highlight_own_messages" -> asBool(rawValue)?.let { highlightOwnMessages = it; applied++ }
                "highlight_mentions" -> asBool(rawValue)?.let { highlightMentions = it; applied++ }
                "highlight_mods" -> asBool(rawValue)?.let { highlightMods = it; applied++ }
                "highlight_vips" -> asBool(rawValue)?.let { highlightVips = it; applied++ }
                "highlight_og" -> asBool(rawValue)?.let { highlightOg = it; applied++ }
                "chat_use_name_color_for_highlight" -> asBool(rawValue)?.let { chatUseNameColorForHighlight = it; applied++ }
                "highlight_fill_background" -> asBool(rawValue)?.let { highlightFillBackground = it; applied++ }
                "vibrate_on_mentions" -> asBool(rawValue)?.let { vibrateOnMentions = it; applied++ }
                "sound_on_mentions" -> asBool(rawValue)?.let { soundOnMentions = it; applied++ }
                "notify_on_mentions" -> asBool(rawValue)?.let { notifyOnMentions = it; applied++ }
                "nick_detection_enabled" -> asBool(rawValue)?.let { nickDetectionEnabled = it; applied++ }
                "chat_randomize_name_color_on_send" -> asBool(rawValue)?.let { chatRandomizeNameColorOnSend = it; applied++ }
                "chat_refresh_rate" -> asLong(rawValue)?.let { chatRefreshRate = it; applied++ }
                "chat_emotes_animated" -> asBool(rawValue)?.let { chatEmotesAnimated = it; applied++ }
                "chat_emote_fps" -> asInt(rawValue)?.takeIf { it in setOf(15, 30, 60) }?.let { chatEmoteFps = it; applied++ }
                "subscriber_badges_animated" -> asBool(rawValue)?.let { subscriberBadgesAnimated = it; applied++ }
                "quick_panel_emotes_animated" -> asBool(rawValue)?.let { quickPanelEmotesAnimated = it; applied++ }
                "active_chatters_grouping" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { activeChattersGrouping = it; applied++ }
                "active_chatters_sort" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { activeChattersSort = it; applied++ }
                "active_chatters_sort_desc" -> asBool(rawValue)?.let { activeChattersSortDescending = it; applied++ }
                "chat_alternating_rows_enabled" -> asBool(rawValue)?.let { chatAlternatingRowsEnabled = it; applied++ }
                "chat_colored_me_enabled" -> asBool(rawValue)?.let { chatColoredMeEnabled = it; applied++ }
                "chat_blacklist_words" -> asStr(rawValue)?.let { chatBlacklistWords = it; applied++ }
                "chat_blacklist_users" -> asStr(rawValue)?.let { chatBlacklistUsers = it; applied++ }
                "chat_hide_bots_enabled" -> asBool(rawValue)?.let { chatHideBotsEnabled = it; applied++ }
                "chat_hide_sub_notices_enabled" -> asBool(rawValue)?.let { chatHideSubNoticesEnabled = it; applied++ }
                "chat_hide_redemptions_enabled" -> asBool(rawValue)?.let { chatHideRedemptionsEnabled = it; applied++ }
                "chat_hide_service_messages_enabled" -> asBool(rawValue)?.let { chatHideServiceMessagesEnabled = it; applied++ }
                "chat_highlight_words" -> asStr(rawValue)?.let { chatHighlightWords = it; applied++ }
                "chat_no_link_disclaimer_enabled" -> asBool(rawValue)?.let { chatNoLinkDisclaimerEnabled = it; applied++ }
                "chat_no_copy_toast_enabled" -> asBool(rawValue)?.let { chatNoCopyToastEnabled = it; applied++ }
                "chat_link_pip_enabled" -> asBool(rawValue)?.let { chatLinkPipEnabled = it; applied++ }

                // Appearance / UI
                "language" -> asStr(rawValue)?.let { language = it; applied++ }
                "app_font" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { appFont = it; applied++ }
                "animations_enabled" -> asBool(rawValue)?.let { animationsEnabled = it; applied++ }
                "settings_system_palette" -> asBool(rawValue)?.let { systemPaletteEnabled = it; applied++ }
                "settings_palette_seed" -> asStr(rawValue)?.let { systemPaletteSeed = it; applied++ }
                "settings_app_icon_mode" -> asStr(rawValue)?.let { appIconMode = it; applied++ }
                "ui_mode" -> asStr(rawValue)?.let { uiMode = it; applied++ }
                "tv_exit_show_mobile_ui" -> asBool(rawValue)?.let { showMobileUiInTvExitDialog = it; applied++ }
                "mobile_layout_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { mobileLayoutMode = it; applied++ }
                "feed_content_fullscreen" -> asBool(rawValue)?.let { isFeedContentFullscreen = it; applied++ }
                "stream_feed_enabled" -> asBool(rawValue)?.let { streamFeedEnabled = it; applied++ }
                "startup_screen" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { startupScreen = it; applied++ }
                "clip_content_fullscreen" -> asBool(rawValue)?.let { isClipContentFullscreen = it; applied++ }
                "info_delay" -> asInt(rawValue)?.takeIf { it in 1..60 }?.let { infoDelay = it; applied++ }
                "info_transparency" -> asInt(rawValue)?.takeIf { it in 0..100 }?.let { infoTransparency = it; applied++ }

                // Battery / General
                "low_battery_mode_enabled" -> asBool(rawValue)?.let { lowBatteryModeEnabled = it; applied++ }
                "battery_saver_limit_quality" -> asBool(rawValue)?.let { batterySaverLimitQuality = it; applied++ }
                "battery_saver_slow_timers" -> asBool(rawValue)?.let { batterySaverSlowTimers = it; applied++ }
                "battery_saver_disable_shimmer" -> asBool(rawValue)?.let { batterySaverDisableShimmer = it; applied++ }
                "battery_saver_pause_chat_pip" -> asBool(rawValue)?.let { batterySaverPauseChatInPip = it; applied++ }
                "auto_refresh_interval" -> asInt(rawValue)?.takeIf { it in 0..120 }?.let { autoRefreshInterval = it; applied++ }
                "last_list_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { lastListMode = it; applied++ }
                "blerp_enabled" -> asBool(rawValue)?.let { blerpEnabled = it; applied++ }
                "global_sort_mode" -> asStr(rawValue)?.takeIf { it.isNotBlank() }?.let { globalSortMode = it; applied++ }
                "analytics_enabled" -> asBool(rawValue)?.let { analyticsEnabled = it; applied++ }
                "blocked_categories" -> asStringSet(rawValue)?.let { blockedCategories = it; applied++ }
                "stream_languages" -> asStringSet(rawValue)?.let { streamLanguages = it; applied++ }
                "trusted_domains" -> asStringSet(rawValue)?.let { trustedDomains = it; applied++ }

                // Updates / Notifications
                "auto_update_enabled" -> asBool(rawValue)?.let { autoUpdateEnabled = it; applied++ }
                "update_channel" -> asStr(rawValue)?.takeIf { it in setOf("stable", "beta") }?.let { updateChannel = it; applied++ }
                "update_notify_enabled" -> asBool(rawValue)?.let { updateNotifyEnabled = it; applied++ }
                "update_check_interval_hours" -> asInt(rawValue)?.let { updateCheckIntervalHours = it; applied++ }
                "live_notifications_enabled" -> asBool(rawValue)?.let { liveNotificationsEnabled = it; applied++ }
                "live_notifications_interval_minutes" -> asInt(rawValue)?.let { liveNotificationsIntervalMinutes = it; applied++ }
                "live_notifications_muted_slugs" -> asStringSet(rawValue)?.let { liveNotificationsMutedSlugs = it; applied++ }
                "favorite_channel_slugs" -> asStringSet(rawValue)?.let { favoriteChannelSlugs = it; applied++ }

                // Non-secret Proxy (NEVER proxy_username / proxy_password)
                "proxy_enabled" -> asBool(rawValue)?.let { proxyEnabled = it; applied++ }
                "proxy_type" -> asStr(rawValue)?.takeIf { it in setOf("http", "socks5") }?.let { proxyType = it; applied++ }
                "proxy_scope" -> asStr(rawValue)?.takeIf { it in setOf("critical", "all") }?.let { proxyScope = it; applied++ }
                "proxy_host" -> asStr(rawValue)?.let { proxyHost = it.trim(); applied++ }
                "proxy_port" -> asInt(rawValue)?.takeIf { it in 0..65535 }?.let { proxyPort = it; applied++ }

                // Diagnostics
                "diag_file_logging_enabled" -> asBool(rawValue)?.let { diagFileLoggingEnabled = it; applied++ }
                "diag_stall_detector_enabled" -> asBool(rawValue)?.let { diagStallDetectorEnabled = it; applied++ }

                // All other keys (including auth/cookies/xsrf/accounts/proxy credentials) are strictly ignored.
                else -> Unit
            }
        }

        return applied
    }
}

/**
 * Pure-Kotlin registry of chat appearance, layout, overlay, feature, animation,
 * highlight, and refresh preference keys and their default values.
 *
 * Kept free of Android runtime dependencies so JVM unit tests can verify default values
 * and guard against accidental resets of non-chat keys (auth, proxy, player, language, ui_mode, etc.).
 */
object ChatSettingsDefaults {
    const val CHAT_TEXT_SIZE = 14f
    const val CHAT_EMOTE_SIZE = 1.8f
    const val CHAT_MESSAGE_SCALE = AppPreferences.CHAT_SCALE_DEFAULT
    const val CHAT_MESSAGE_SPACING_DP = AppPreferences.CHAT_SPACING_DEFAULT
    const val CHAT_HORIZONTAL_PADDING_DP = AppPreferences.CHAT_HORIZONTAL_PADDING_DEFAULT
    const val SIDE_CHAT_WIDTH_PERCENT = AppPreferences.SIDE_CHAT_WIDTH_DEFAULT
    const val TRANSPARENT_CHAT_OVERLAY_ENABLED = false
    const val CHAT_OVERLAY_OPACITY_PERCENT = AppPreferences.CHAT_OVERLAY_OPACITY_DEFAULT
    const val CHAT_OVERLAY_EDGE_MARGIN_PERCENT = AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_DEFAULT

    const val CHAT_SHOW_TIMESTAMPS = false
    const val CHAT_SHOW_SECONDS = false
    const val SHOW_PINNED_GIFTS = true
    const val EMOTE_COMBO_ENABLED = false
    const val FLOATING_EMOTES_ENABLED = false
    const val QUICK_EMOTE_BAR_ENABLED = AppPreferences.QUICK_EMOTE_BAR_ENABLED_DEFAULT
    const val QUICK_EMOTE_BAR_SCALE = AppPreferences.QUICK_EMOTE_BAR_SCALE_DEFAULT
    const val CHAT_PINCH_TO_RESIZE_ENABLED = true
    const val SIDE_CHAT_RESIZE_HANDLE_ENABLED = true
    const val CHAT_ALTERNATING_ROWS_ENABLED = false
    const val CHAT_COLORED_ME_ENABLED = false
    const val CHAT_BLACKLIST_WORDS = ""
    const val CHAT_BLACKLIST_USERS = ""
    const val CHAT_HIDE_BOTS_ENABLED = false
    const val CHAT_HIDE_SUB_NOTICES_ENABLED = false
    const val CHAT_HIDE_REDEMPTIONS_ENABLED = false
    const val CHAT_HIDE_SERVICE_MESSAGES_ENABLED = false
    const val CHAT_HIGHLIGHT_WORDS = ""
    const val CHAT_NO_LINK_DISCLAIMER_ENABLED = false
    const val CHAT_NO_COPY_TOAST_ENABLED = false
    const val CHAT_LINK_PIP_ENABLED = false

    const val CHAT_MESSAGE_ANIMATION = "none"
    const val HIGHLIGHT_OWN_MESSAGES = true
    const val HIGHLIGHT_MENTIONS = true
    const val HIGHLIGHT_MODS = true
    const val HIGHLIGHT_VIPS = true
    const val HIGHLIGHT_OG = true
    const val CHAT_USE_NAME_COLOR_FOR_HIGHLIGHT = false
    const val HIGHLIGHT_FILL_BACKGROUND = false
    const val VIBRATE_ON_MENTIONS = true
    const val SOUND_ON_MENTIONS = false
    const val NOTIFY_ON_MENTIONS = false
    const val NICK_DETECTION_ENABLED = false
    const val CHAT_RANDOMIZE_NAME_COLOR_ON_SEND = false
    const val CHAT_REFRESH_RATE = AppPreferences.CHAT_REFRESH_RATE_DEFAULT

    val defaults: Map<String, Any> = linkedMapOf(
        // Sizes & Layout (Chat Appearance)
        "chat_text_size" to CHAT_TEXT_SIZE,
        "chat_emote_size" to CHAT_EMOTE_SIZE,
        "chat_message_scale" to CHAT_MESSAGE_SCALE,
        "chat_message_spacing_dp" to CHAT_MESSAGE_SPACING_DP,
        "chat_horizontal_padding_dp" to CHAT_HORIZONTAL_PADDING_DP,
        "side_chat_width_percent" to SIDE_CHAT_WIDTH_PERCENT,
        "transparent_chat_overlay_enabled" to TRANSPARENT_CHAT_OVERLAY_ENABLED,
        "chat_overlay_opacity_percent" to CHAT_OVERLAY_OPACITY_PERCENT,
        "chat_overlay_edge_margin_percent" to CHAT_OVERLAY_EDGE_MARGIN_PERCENT,
        // Features & Gestures
        "chat_show_timestamps" to CHAT_SHOW_TIMESTAMPS,
        "chat_show_seconds" to CHAT_SHOW_SECONDS,
        "show_pinned_gifts" to SHOW_PINNED_GIFTS,
        "emote_combo_enabled" to EMOTE_COMBO_ENABLED,
        "floating_emotes_enabled" to FLOATING_EMOTES_ENABLED,
        "quick_emote_bar_enabled" to QUICK_EMOTE_BAR_ENABLED,
        "quick_emote_bar_scale" to QUICK_EMOTE_BAR_SCALE,
        "chat_pinch_to_resize_enabled" to CHAT_PINCH_TO_RESIZE_ENABLED,
        "side_chat_resize_handle_enabled" to SIDE_CHAT_RESIZE_HANDLE_ENABLED,
        "chat_alternating_rows_enabled" to CHAT_ALTERNATING_ROWS_ENABLED,
        "chat_colored_me_enabled" to CHAT_COLORED_ME_ENABLED,
        "chat_blacklist_words" to CHAT_BLACKLIST_WORDS,
        "chat_blacklist_users" to CHAT_BLACKLIST_USERS,
        "chat_hide_bots_enabled" to CHAT_HIDE_BOTS_ENABLED,
        "chat_hide_sub_notices_enabled" to CHAT_HIDE_SUB_NOTICES_ENABLED,
        "chat_hide_redemptions_enabled" to CHAT_HIDE_REDEMPTIONS_ENABLED,
        "chat_hide_service_messages_enabled" to CHAT_HIDE_SERVICE_MESSAGES_ENABLED,
        "chat_highlight_words" to CHAT_HIGHLIGHT_WORDS,
        "chat_no_link_disclaimer_enabled" to CHAT_NO_LINK_DISCLAIMER_ENABLED,
        "chat_no_copy_toast_enabled" to CHAT_NO_COPY_TOAST_ENABLED,
        "chat_link_pip_enabled" to CHAT_LINK_PIP_ENABLED,
        // Animations, Highlights & Refresh
        "chat_message_animation" to CHAT_MESSAGE_ANIMATION,
        "highlight_own_messages" to HIGHLIGHT_OWN_MESSAGES,
        "highlight_mentions" to HIGHLIGHT_MENTIONS,
        "highlight_mods" to HIGHLIGHT_MODS,
        "highlight_vips" to HIGHLIGHT_VIPS,
        "highlight_og" to HIGHLIGHT_OG,
        "chat_use_name_color_for_highlight" to CHAT_USE_NAME_COLOR_FOR_HIGHLIGHT,
        "highlight_fill_background" to HIGHLIGHT_FILL_BACKGROUND,
        "vibrate_on_mentions" to VIBRATE_ON_MENTIONS,
        "sound_on_mentions" to SOUND_ON_MENTIONS,
        "notify_on_mentions" to NOTIFY_ON_MENTIONS,
        "nick_detection_enabled" to NICK_DETECTION_ENABLED,
        "chat_randomize_name_color_on_send" to CHAT_RANDOMIZE_NAME_COLOR_ON_SEND,
        "chat_refresh_rate" to CHAT_REFRESH_RATE
    )

    val keys: Set<String>
        get() = defaults.keys

    fun applyToMap(store: MutableMap<String, Any?>) {
        defaults.forEach { (key, value) ->
            store[key] = value
        }
    }
}

/** Converts a full settings backup map into a diagnostic-safe map (no personal strings). */
object DiagnosticSettingsRedactor {
    private val countKeys = mapOf(
        "chat_blacklist_words" to "chatBlacklistWordsCount",
        "chat_blacklist_users" to "chatBlacklistUsersCount",
        "chat_highlight_words" to "chatHighlightWordsCount",
        "favorite_channel_slugs" to "favoriteChannelsCount",
        "live_notifications_muted_slugs" to "liveNotificationsMutedCount",
        "blocked_categories" to "blockedCategoriesCount",
        "trusted_domains" to "trustedDomainsCount"
    )
    private val omittedKeys = setOf("proxy_host")

    fun redact(full: Map<String, Any?>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(full.size)
        for ((key, value) in full) {
            val countName = countKeys[key]
            when {
                countName != null -> out[countName] = countItems(value)
                key in omittedKeys -> out["${key}_set"] = (value as? String)?.isNotBlank() == true
                else -> out[key] = value
            }
        }
        return out
    }

    private fun countItems(value: Any?): Int = when (value) {
        null -> 0
        is Collection<*> -> value.size
        is String -> value.split(',', '\n', ';').count { it.isNotBlank() }
        else -> 0
    }
}
