/**
 * File: SettingsPanelManager.kt
 *
 * Description: Manages business logic, state, and UI interactions for Settings Panel.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.widget.ScrollView
import dev.xacnio.kciktv.shared.ui.tv.TvPlaybackAbrPolicy
import dev.xacnio.kciktv.shared.util.DiagnosticExportManager
import dev.xacnio.kciktv.shared.util.DiagnosticLogger
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.net.Uri
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.xacnio.kciktv.BuildConfig
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.mobile.ui.player.FullscreenSwipeGesturePolicy
import dev.xacnio.kciktv.mobile.ui.player.PlayerOrientationPolicy
import dev.xacnio.kciktv.mobile.ui.player.VideoCutoutScalingPolicy
import dev.xacnio.kciktv.mobile.ui.player.VideoScaleMode
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.UpdateReleaseSelector
import dev.xacnio.kciktv.shared.data.repository.UpdateRepository
import dev.xacnio.kciktv.databinding.ActivityMobilePlayerBinding
import dev.xacnio.kciktv.shared.util.AppStorageOptimizer
import dev.xacnio.kciktv.shared.util.SupportedLanguages
import dev.xacnio.kciktv.shared.util.WhatsNewParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.xacnio.kciktv.mobile.InternalBrowserSheet
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.ui.font.FontManager
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.worker.NotificationWorkScheduler
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import dev.xacnio.kciktv.mobile.isHostOrSubdomain
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Manages the settings panel UI as a bottom sheet with category navigation.
 */
class SettingsPanelManager(
    private val activity: MobilePlayerActivity,
    private val binding: ActivityMobilePlayerBinding,
    private val prefs: AppPreferences,
    private val updateRepository: UpdateRepository
) {
    var isSettingsVisible = false
        private set

    private var pendingInstallApkFile: File? = null
    private var activeUpdateJob: kotlinx.coroutines.Job? = null
    private var activeUpdateDialog: AlertDialog? = null
    
    private var currentDialog: BottomSheetDialog? = null
    private var detailDialog: BottomSheetDialog? = null
    private var categoriesSheetView: View? = null
    private var detailSheetView: View? = null
    private var detailContainerView: LinearLayout? = null

    /**
     * Shows the settings bottom sheet with categories.
     */
    fun showSettingsPanel() {
        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        currentDialog = dialog
        
        val view = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_settings_categories, null)
        categoriesSheetView = view
        dialog.setContentView(view)
        
        // Configure bottom sheet behavior
        val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let {
            val behavior = BottomSheetBehavior.from(it)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }
        applyCategoriesSheetTheme()
        
        // Setup category click listeners
        view.findViewById<View>(R.id.categoryPlayer)?.setOnClickListener {
            showPlayerSettings()
        }
        
        view.findViewById<View>(R.id.categoryAppearance)?.setOnClickListener {
            showAppearanceSettings()
        }
        
        view.findViewById<View>(R.id.categoryThirdParty)?.setOnClickListener {
            showThirdPartySettings()
        }
        
        view.findViewById<View>(R.id.categoryApp)?.setOnClickListener {
            showAppSettings()
        }

        view.findViewById<View>(R.id.categoryAdvanced)?.setOnClickListener {
            showAdvancedSettings()
        }

        if (dev.xacnio.kciktv.BuildConfig.DEBUG) {
            view.findViewById<View>(R.id.categoryDeveloper)?.visibility = View.VISIBLE
            view.findViewById<View>(R.id.categoryDeveloper)?.setOnClickListener {
                showDeveloperSettings()
            }
        }

        if (!activity.activeBottomSheets.contains(dialog)) {
            activity.activeBottomSheets.add(dialog)
        }
        activity.bottomSheetManager.configureForFullscreen(dialog)
        dialog.setOnDismissListener {
            activity.activeBottomSheets.remove(dialog)
            isSettingsVisible = false
            currentDialog = null
            categoriesSheetView = null
        }
        
        dialog.show()
        isSettingsVisible = true
    }

    private fun showThemedAlertDialog(builder: AlertDialog.Builder): AlertDialog {
        val dialog = builder.create()
        ThemeEngine.styleAlertDialog(dialog, ThemeEngine.resolve(activity, prefs))
        dialog.show()
        return dialog
    }

    private fun applyCategoriesSheetTheme() {
        val dialog = currentDialog ?: return
        val root = categoriesSheetView ?: return
        val palette = ThemeEngine.resolve(activity, prefs)
        val density = activity.resources.displayMetrics.density
        ThemeEngine.applyToViewTree(root, palette)
        root.background = ThemeEngine.makeTopRoundedSheetBg(palette.surface, 24f, density)
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.background =
            ThemeEngine.makeTopRoundedSheetBg(palette.surface, 24f, density)
        ThemeEngine.styleBottomSheet(dialog, palette)
        root.findViewById<TextView>(R.id.settingsTitle)?.setTextColor(palette.textPrimary)

        val accentTint = ColorStateList.valueOf(palette.accent)
        listOf(
            R.id.categoryPlayer,
            R.id.categoryAppearance,
            R.id.categoryThirdParty,
            R.id.categoryApp,
            R.id.categoryAdvanced,
            R.id.categoryDeveloper
        ).forEach { categoryId ->
            val row = root.findViewById<ViewGroup>(categoryId) ?: return@forEach
            for (i in 0 until row.childCount) {
                val child = row.getChildAt(i)
                if (child is ImageView) {
                    child.imageTintList = accentTint
                    break
                }
            }
        }
    }
    
    /**
     * Hides the settings panel.
     */
    fun hideSettingsPanel() {
        currentDialog?.dismiss()
        detailDialog?.dismiss()
        isSettingsVisible = false
    }
    
    // === Category Detail Screens ===
    
    private fun showPlayerSettings() {
        showDetailSheet(activity.getString(R.string.settings_category_player)) { container ->
            populatePlayerSettings(container)
        }
    }

    private fun populatePlayerSettings(container: LinearLayout) {
            // Quality Setting
            addSettingItem(container, R.drawable.ic_hd, 
                activity.getString(R.string.setting_mobile_quality),
                getQualityLimitValue()) {
                showQualityLimitDialog()
            }
            
            // Dynamic Quality Toggle
            addToggleSetting(container, R.drawable.ic_settings,
                activity.getString(R.string.setting_dynamic_quality),
                activity.getString(R.string.dynamic_quality_desc),
                prefs.dynamicQualityEnabled) { isEnabled ->
                prefs.dynamicQualityEnabled = isEnabled
            }
            
            // Background Audio Toggle
            addToggleSetting(container, R.drawable.ic_headphones,
                activity.getString(R.string.setting_background_audio),
                if (prefs.backgroundAudioEnabled) activity.getString(R.string.on) else activity.getString(R.string.off),
                prefs.backgroundAudioEnabled) { isEnabled ->
                prefs.backgroundAudioEnabled = isEnabled
            }

            // Sleep Timer
            addSettingItem(container, R.drawable.ic_timer,
                activity.getString(R.string.sleep_timer),
                getSleepTimerSummaryValue()) {
                activity.sleepTimerManager.showTimerDialog {
                    refreshPlayerSettingsSheet()
                }
            }

            // Picture-in-Picture (Auto PiP on Home) Toggle
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
            ) {
                addToggleSetting(container, R.drawable.ic_pip,
                    activity.getString(R.string.setting_auto_pip),
                    activity.getString(R.string.setting_auto_pip_desc),
                    prefs.autoPipEnabled) { isEnabled ->
                    prefs.autoPipEnabled = isEnabled
                    activity.updatePiPUi()
                }
            }

            // Vertical Stream Feed Toggle (Default OFF)
            addToggleSetting(container, R.drawable.ic_browse,
                activity.getString(R.string.setting_stream_feed),
                activity.getString(R.string.setting_stream_feed_desc),
                prefs.streamFeedEnabled) { isEnabled ->
                prefs.streamFeedEnabled = isEnabled
            }

            // Theatre Mode Toggle
            addToggleSetting(container, R.drawable.ic_theatre_mode,
                activity.getString(R.string.setting_theatre_mode),
                activity.getString(R.string.setting_theatre_mode_desc),
                prefs.theatreModeEnabled) { isEnabled ->
                prefs.theatreModeEnabled = isEnabled
                activity.fullscreenToggleManager.onTheatreModeSettingChanged(isEnabled)
            }

            // Hide 18+ Mature Content Warning Toggle
            addToggleSetting(container, R.drawable.ic_visibility,
                activity.getString(R.string.setting_hide_mature_warning),
                activity.getString(R.string.setting_hide_mature_warning_desc),
                prefs.hideMatureWarning) { isEnabled ->
                prefs.hideMatureWarning = isEnabled
            }

            // Player Screen Rotation Mode
            addSettingItem(container, R.drawable.ic_fullscreen,
                activity.getString(R.string.setting_player_rotation_mode),
                getPlayerRotationModeValue()) {
                showPlayerRotationModeDialog()
            }

            // Fullscreen Swipe-Down Exit Mode
            addSettingItem(container, R.drawable.ic_fullscreen,
                activity.getString(R.string.setting_fullscreen_swipe_down_mode),
                getFullscreenSwipeDownModeValue()) {
                showFullscreenSwipeDownModeDialog()
            }

            // Draw Under Camera Cutout Toggle
            addToggleSetting(container, R.drawable.ic_fullscreen,
                activity.getString(R.string.setting_draw_under_cutout),
                activity.getString(R.string.setting_draw_under_cutout_desc),
                prefs.drawUnderCutout) { isEnabled ->
                prefs.drawUnderCutout = isEnabled
                activity.fullscreenToggleManager.applyDisplayCutoutMode()
            }

            // Fullscreen Video Scaling Mode
            addSettingItem(container, R.drawable.ic_video_scale,
                activity.getString(R.string.setting_fullscreen_scale_mode),
                getFullscreenScaleModeValue()) {
                showFullscreenScaleModeDialog()
            }

            // Free Video Pinch-to-Zoom & Pan Toggle
            addToggleSetting(container, R.drawable.ic_video_scale,
                activity.getString(R.string.setting_video_pinch_zoom),
                activity.getString(R.string.setting_video_pinch_zoom_desc),
                prefs.videoPinchToZoomEnabled) { isEnabled ->
                prefs.videoPinchToZoomEnabled = isEnabled
                if (!isEnabled) {
                    activity.videoZoomController.resetZoom(animate = false)
                }
            }

            // Landscape Chat Layout (Side-by-side vs Transparent Overlay)
            addSettingItem(container, R.drawable.ic_chat,
                activity.getString(R.string.setting_landscape_chat_mode),
                getLandscapeChatModeValue()) {
                showLandscapeChatModeDialog()
            }

            // Overlay Background Opacity
            val overlayOpacity = prefs.chatOverlayOpacityPercent.coerceIn(
                AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
                AppPreferences.CHAT_OVERLAY_OPACITY_MAX
            )
            addSettingItem(container, R.drawable.ic_visibility,
                activity.getString(R.string.setting_chat_overlay_opacity),
                "${overlayOpacity}%") {
                showChatOverlayOpacityDialog()
            }

            // Chat Edge Offset
            val edgeMargin = prefs.chatOverlayEdgeMarginPercent.coerceIn(
                AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MIN,
                AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
            )
            addSettingItem(container, R.drawable.ic_fullscreen,
                activity.getString(R.string.setting_chat_overlay_edge_margin),
                "${edgeMargin}%") {
                showChatOverlayEdgeMarginDialog()
            }

            // Reset Chat to Defaults
            addSettingItem(container, R.drawable.ic_restore,
                activity.getString(R.string.chat_reset_defaults),
                activity.getString(R.string.chat_reset_defaults_desc)) {
                showResetChatDefaultsDialog()
            }
    }

    private fun refreshPlayerSettingsSheet() {
        val dialog = detailDialog ?: return
        val root = detailSheetView ?: return
        val container = detailContainerView ?: return
        applyDetailSheetTheme(dialog, root)
        container.removeAllViews()
        populatePlayerSettings(container)
        activity.currentAppTypeface?.let { FontManager.applyToView(root, it) }
    }

    private fun getSleepTimerSummaryValue(): String {
        val remaining = activity.sleepTimerManager.getFormattedRemaining()
        val actionLabel = activity.getString(
            if (dev.xacnio.kciktv.mobile.ui.player.SleepTimerPolicy.normalizeActionMode(prefs.sleepTimerActionMode) ==
                dev.xacnio.kciktv.mobile.ui.player.SleepTimerPolicy.ACTION_PAUSE
            ) {
                R.string.sleep_timer_action_pause
            } else {
                R.string.sleep_timer_action_close_app
            }
        )
        return if (remaining != null) {
            "${activity.getString(R.string.sleep_timer_remaining, remaining)} • $actionLabel"
        } else {
            "${activity.getString(R.string.sleep_timer_off)} • $actionLabel"
        }
    }

    private fun getLandscapeChatModeValue(): String = activity.getString(
        if (prefs.transparentChatOverlayEnabled) {
            R.string.landscape_chat_mode_overlay
        } else {
            R.string.landscape_chat_mode_side_by_side
        }
    )

    private fun showLandscapeChatModeDialog() {
        val options = listOf(
            Triple(
                "side_by_side",
                R.string.landscape_chat_mode_side_by_side,
                R.string.landscape_chat_mode_side_by_side_desc
            ),
            Triple(
                "overlay",
                R.string.landscape_chat_mode_overlay,
                R.string.landscape_chat_mode_overlay_desc
            )
        )
        val currentMode = if (prefs.transparentChatOverlayEnabled) "overlay" else "side_by_side"
        showModeSelectionDialog(
            titleRes = R.string.setting_landscape_chat_mode,
            introRes = R.string.setting_transparent_chat_overlay_desc,
            options = options,
            currentMode = currentMode
        ) { mode ->
            prefs.transparentChatOverlayEnabled = (mode == "overlay")
            activity.fullscreenToggleManager.onTransparentChatOverlaySettingChanged()
            refreshPlayerSettingsSheet()
        }
    }
    
    private fun showAppearanceSettings() {
        showDetailSheet(activity.getString(R.string.settings_category_appearance)) { container ->
            populateAppearanceSettings(container)
        }
    }

    private fun populateAppearanceSettings(container: LinearLayout) {
        // App Language
        addSettingItem(container, R.drawable.ic_language,
            activity.getString(R.string.setting_app_language),
            getAppLanguageValue()) {
            showAppLanguageDialog()
        }

        // App Font
        addSettingItem(container, R.drawable.ic_text_fields,
            activity.getString(R.string.setting_app_font),
            getAppFontValue()) {
            showFontPickerSheet()
        }

        // Material You Theme
        val materialYouDesc = if (ThemeEngine.isWallpaperColorsSupported()) {
            activity.getString(R.string.setting_material_you_theme_desc)
        } else {
            activity.getString(R.string.setting_material_you_theme_desc_legacy)
        }
        addToggleSetting(
            container,
            R.drawable.ic_palette,
            activity.getString(R.string.setting_material_you_theme),
            materialYouDesc,
            prefs.systemPaletteEnabled
        ) { isEnabled ->
            prefs.systemPaletteEnabled = isEnabled
            ThemeEngine.invalidateCache()
            activity.applyThemeLive()
            dev.xacnio.kciktv.shared.ui.theme.AppIconManager.syncWithPreferences(activity, prefs)
            refreshAppearanceSheet()
            applyCategoriesSheetTheme()
        }

        // Color Palette (only visible when Material You Theme is enabled)
        if (prefs.systemPaletteEnabled) {
            addSettingItem(
                container,
                R.drawable.ic_palette,
                activity.getString(R.string.setting_color_palette),
                PalettePickerSheetHelper.formatCurrentPaletteLabel(activity, prefs)
            ) {
                PalettePickerSheetHelper.show(activity, prefs) {
                    ThemeEngine.invalidateCache()
                    activity.applyThemeLive()
                    dev.xacnio.kciktv.shared.ui.theme.AppIconManager.syncWithPreferences(activity, prefs)
                    refreshAppearanceSheet()
                    applyCategoriesSheetTheme()
                }
            }
        }

        // App Icon (ReTwitch-style <activity-alias> + Android 13+ monochrome support)
        addSettingItem(
            container,
            R.drawable.ic_palette,
            activity.getString(R.string.setting_app_icon),
            getAppIconLabel(prefs.appIconMode)
        ) {
            showAppIconDialog()
        }
    }

    private fun getAppIconLabel(mode: String): String = when (mode) {
        dev.xacnio.kciktv.shared.ui.theme.AppIconManager.MODE_FOLLOW_THEME ->
            activity.getString(R.string.app_icon_follow_theme)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.BLUE.id ->
            activity.getString(R.string.palette_preset_blue)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.TEAL.id ->
            activity.getString(R.string.palette_preset_teal)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.AMBER.id ->
            activity.getString(R.string.palette_preset_amber)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.ROSE.id ->
            activity.getString(R.string.palette_preset_rose)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.LILAC.id ->
            activity.getString(R.string.palette_preset_lilac)
        dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.DYNAMIC.id ->
            activity.getString(R.string.app_icon_dynamic)
        else -> activity.getString(R.string.app_icon_green)
    }

    private fun showAppIconDialog() {
        val options = mutableListOf(
            dev.xacnio.kciktv.shared.ui.theme.AppIconManager.MODE_FOLLOW_THEME to activity.getString(R.string.app_icon_follow_theme),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.GREEN.id to activity.getString(R.string.app_icon_green),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.BLUE.id to activity.getString(R.string.palette_preset_blue),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.TEAL.id to activity.getString(R.string.palette_preset_teal),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.AMBER.id to activity.getString(R.string.palette_preset_amber),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.ROSE.id to activity.getString(R.string.palette_preset_rose),
            dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.LILAC.id to activity.getString(R.string.palette_preset_lilac)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            options.add(
                dev.xacnio.kciktv.shared.ui.theme.AppIconVariant.DYNAMIC.id to activity.getString(R.string.app_icon_dynamic)
            )
        }
        val labels = options.map { it.second }.toTypedArray()
        val currentIdx = options.indexOfFirst { it.first == prefs.appIconMode }.coerceAtLeast(0)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.setting_app_icon)
            .setSingleChoiceItems(labels, currentIdx) { d, which ->
                val selectedMode = options[which].first
                prefs.appIconMode = selectedMode
                dev.xacnio.kciktv.shared.ui.theme.AppIconManager.syncWithPreferences(activity, prefs)
                d.dismiss()
                refreshAppearanceSheet()
                Toast.makeText(activity, R.string.app_icon_updated_toast, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        ThemeEngine.styleAlertDialog(dialog)
        dialog.show()
    }

    private fun refreshAppearanceSheet() {
        val dialog = detailDialog ?: return
        val root = detailSheetView ?: return
        val container = detailContainerView ?: return
        applyDetailSheetTheme(dialog, root)
        container.removeAllViews()
        populateAppearanceSettings(container)
        activity.currentAppTypeface?.let { FontManager.applyToView(root, it) }
    }
    
    private fun showThirdPartySettings() {
        showDetailSheet(activity.getString(R.string.settings_category_third_party)) { container ->
            // Blerp Toggle
            addToggleSetting(container, R.drawable.ic_blerp,
                activity.getString(R.string.blerp_title),
                activity.getString(R.string.blerp_desc),
                prefs.blerpEnabled) { isEnabled ->
                prefs.blerpEnabled = isEnabled
                // Update button visibility immediately
                if (isEnabled && !activity.currentBlerpUrl.isNullOrEmpty()) {
                    binding.blerpButtonContainer.visibility = View.VISIBLE
                    activity.ensureBlerpEarnTicker()
                } else {
                    binding.blerpButtonContainer.visibility = View.GONE
                    activity.stopBlerpEarnTicker()
                }
            }
        }
    }
    
    private fun showAppSettings() {
        showDetailSheet(activity.getString(R.string.settings_category_app)) { container ->
            populateAppSettings(container)
        }
    }

    private fun populateAppSettings(container: LinearLayout) {
        // Switch to TV UI
        addSettingItem(container, R.drawable.ic_tv,
            activity.getString(R.string.switch_to_tv_ui), null) {
            prefs.uiMode = AppPreferences.UI_MODE_TV
            detailDialog?.dismiss()
            currentDialog?.dismiss()
            activity.stopPlaybackForUiSwitch()
            val intent = Intent(activity, dev.xacnio.kciktv.tv.PlayerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            activity.startActivity(intent)
            activity.finish()
        }

        // Open Kick links in app (Android 12+ Open by default / App details)
        addSettingItem(
            container,
            R.drawable.ic_link,
            activity.getString(R.string.setting_open_supported_links),
            activity.getString(R.string.setting_open_supported_links_desc)
        ) {
            openSupportedLinksSettings()
        }

        // Auto-update Toggle
        addToggleSetting(container, R.drawable.ic_update,
            activity.getString(R.string.setting_auto_update),
            activity.getString(R.string.setting_auto_update_desc),
            prefs.autoUpdateEnabled) { isEnabled ->
            prefs.autoUpdateEnabled = isEnabled
            NotificationWorkScheduler.syncUpdateCheck(activity, prefs)
        }

        // Update Notifications Toggle
        addToggleSetting(container, R.drawable.ic_notification,
            activity.getString(R.string.setting_update_notify),
            activity.getString(R.string.setting_update_notify_desc),
            prefs.updateNotifyEnabled) { isEnabled ->
            prefs.updateNotifyEnabled = isEnabled
            if (isEnabled && Build.VERSION.SDK_INT >= 33 &&
                activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
            NotificationWorkScheduler.syncUpdateCheck(activity, prefs)
        }

        // Update Check Interval
        addSettingItem(container, R.drawable.ic_timer,
            activity.getString(R.string.setting_update_check_interval),
            formatUpdateIntervalLabel(prefs.updateCheckIntervalHours)) {
            showUpdateCheckIntervalDialog()
        }

        // Update Channel
        val channelSubtitle = if (prefs.updateChannel == "beta")
            activity.getString(R.string.beta)
        else
            activity.getString(R.string.stable)

        addSettingItem(container, R.drawable.ic_settings,
            activity.getString(R.string.setting_update_channel),
            channelSubtitle) {
            showUpdateChannelDialog()
        }

        // Check for Updates
        addSettingItem(container, R.drawable.ic_update,
            activity.getString(R.string.check_update), null) {
            checkForUpdates()
        }

        // Live Stream Notifications section
        addDetailSectionHeader(container, activity.getString(R.string.settings_section_live_notifications))

        addToggleSetting(container, R.drawable.ic_notifications,
            activity.getString(R.string.setting_live_notifications),
            activity.getString(R.string.setting_live_notifications_desc),
            prefs.liveNotificationsEnabled) { isEnabled ->
            prefs.liveNotificationsEnabled = isEnabled
            if (isEnabled) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
                }
                enableAndSeedLiveNotifications()
            } else {
                NotificationWorkScheduler.syncLiveStreamCheck(activity, prefs)
            }
        }

        addSettingItem(container, R.drawable.ic_timer,
            activity.getString(R.string.setting_live_notifications_interval),
            activity.getString(R.string.interval_minutes_format, prefs.liveNotificationsIntervalMinutes)) {
            showLiveNotificationsIntervalDialog()
        }

        val mutedCount = prefs.liveNotificationsMutedSlugs.size
        val mutedSubtitle = if (mutedCount == 0) {
            activity.getString(R.string.live_notifications_muted_none)
        } else {
            activity.getString(R.string.live_notifications_muted_count, mutedCount)
        }
        addSettingItem(container, R.drawable.ic_volume_off,
            activity.getString(R.string.setting_live_notifications_muted),
            mutedSubtitle) {
            showLiveNotificationsMutedDialog()
        }

        addSettingItem(container, R.drawable.ic_refresh,
            activity.getString(R.string.setting_live_notifications_check_now),
            activity.getString(R.string.setting_live_notifications_check_now_desc)) {
            if (!prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
                Toast.makeText(activity, R.string.login_required, Toast.LENGTH_SHORT).show()
            } else if (!prefs.liveNotificationsEnabled) {
                Toast.makeText(activity, R.string.live_notifications_enable_first, Toast.LENGTH_SHORT).show()
            } else {
                NotificationWorkScheduler.triggerLiveCheckNow(activity)
                Toast.makeText(activity, R.string.live_notifications_checking_now, Toast.LENGTH_SHORT).show()
            }
        }

        // What's New
        addSettingItem(container, null,
            activity.getString(R.string.setting_whats_new), null,
            emojiIcon = "🎉") {
            WhatsNewSheetManager(activity, updateRepository).show()
        }

        // Privacy Policy
        addSettingItem(container, R.drawable.ic_security,
            activity.getString(R.string.privacy_policy), null) {
            val policyUrl = "https://github.com/szanko02/kcik-tv-app#readme"
            dev.xacnio.kciktv.mobile.InternalBrowserSheet.newInstance(policyUrl).show(activity.supportFragmentManager, "PrivacyPolicy")
            hideSettingsPanel()
        }

        // Support on Boosty
        addSettingItem(container, R.drawable.ic_boosty,
            activity.getString(R.string.support_developer),
            "boosty.to/rekick",
            preserveIconColors = true) {
            runCatching {
                activity.startActivity(Intent(Intent.ACTION_VIEW, activity.getString(R.string.url_coffee).toUri()))
            }
        }

        // About
        addSettingItem(container, R.drawable.ic_info,
            activity.getString(R.string.setting_about),
            "v${getVersionName()}") {
            activity.showAboutDialog()
        }
    }

    private fun openSupportedLinksSettings() {
        val packageUri = Uri.fromParts("package", activity.packageName, null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val openByDefaultIntent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, packageUri)
            val launched = runCatching {
                activity.startActivity(openByDefaultIntent)
                true
            }.getOrDefault(false)
            if (launched) return
        }
        runCatching {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
        }.onFailure {
            Toast.makeText(activity, R.string.link_open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAppSettingsSheet() {
        val dialog = detailDialog ?: return
        val root = detailSheetView ?: return
        val container = detailContainerView ?: return
        applyDetailSheetTheme(dialog, root)
        container.removeAllViews()
        populateAppSettings(container)
        activity.currentAppTypeface?.let { FontManager.applyToView(root, it) }
    }

    private fun addDetailSectionHeader(container: LinearLayout, title: String) {
        val density = activity.resources.displayMetrics.density
        val palette = ThemeEngine.resolve(activity, prefs)
        val header = TextView(activity).apply {
            textSize = 11f
            setTextColor(if (palette.isMaterialYou) palette.accent else 0xFF888888.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (14 * density).toInt()
                bottomMargin = (4 * density).toInt()
                marginStart = (20 * density).toInt()
            }
            text = title.uppercase(Locale.getDefault())
        }
        container.addView(header)
    }

    private fun formatUpdateIntervalLabel(hours: Int): String {
        return if (hours <= 0) {
            activity.getString(R.string.update_interval_startup_only)
        } else {
            activity.getString(R.string.interval_hours_format, hours)
        }
    }

    private fun showUpdateCheckIntervalDialog() {
        val values = intArrayOf(0, 6, 12, 24)
        val options = values.map { formatUpdateIntervalLabel(it) }.toTypedArray()
        val currentIndex = values.indexOf(prefs.updateCheckIntervalHours).takeIf { it >= 0 } ?: 2

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_update_check_interval)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.updateCheckIntervalHours = values[which]
                    NotificationWorkScheduler.syncUpdateCheck(activity, prefs)
                    dialog.dismiss()
                    refreshAppSettingsSheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun enableAndSeedLiveNotifications() {
        val cached = PreloadCache.followingStreams ?: PreloadCache.followingStreamsForTab
        if (cached != null) {
            NotificationWorkScheduler.seedCurrentLiveSessions(prefs, cached)
            NotificationWorkScheduler.syncLiveStreamCheck(activity, prefs)
            return
        }

        val token = prefs.authToken
        if (!prefs.isLoggedIn || token.isNullOrBlank()) {
            NotificationWorkScheduler.syncLiveStreamCheck(activity, prefs)
            return
        }

        activity.lifecycleScope.launch {
            val channels = withContext(Dispatchers.IO) {
                activity.repository.getFollowingLiveStreams(token).getOrNull()?.channels
            }
            if (!channels.isNullOrEmpty()) {
                NotificationWorkScheduler.seedCurrentLiveSessions(prefs, channels)
            }
            if (prefs.liveNotificationsEnabled) {
                NotificationWorkScheduler.syncLiveStreamCheck(activity, prefs)
            }
        }
    }

    private fun showLiveNotificationsIntervalDialog() {
        val values = intArrayOf(15, 30, 60)
        val options = values.map { activity.getString(R.string.interval_minutes_format, it) }.toTypedArray()
        val currentIndex = values.indexOf(prefs.liveNotificationsIntervalMinutes).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_live_notifications_interval)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.liveNotificationsIntervalMinutes = values[which]
                    NotificationWorkScheduler.syncLiveStreamCheck(activity, prefs)
                    dialog.dismiss()
                    refreshAppSettingsSheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showLiveNotificationsMutedDialog() {
        val cached = PreloadCache.followingStreamsForTab ?: PreloadCache.followingStreams
        if (cached != null) {
            presentMutedChannelsDialog(cached)
            return
        }

        val token = prefs.authToken
        if (!prefs.isLoggedIn || token.isNullOrBlank()) {
            presentMutedChannelsDialog(emptyList())
            return
        }

        activity.lifecycleScope.launch {
            val channels = withContext(Dispatchers.IO) {
                activity.repository.getFollowingLiveStreams(token).getOrNull()?.channels.orEmpty()
            }
            if (!activity.isFinishing && !activity.isDestroyed) {
                presentMutedChannelsDialog(channels)
            }
        }
    }

    private fun presentMutedChannelsDialog(channels: List<dev.xacnio.kciktv.shared.data.model.ChannelItem>) {
        val currentMuted = prefs.liveNotificationsMutedSlugs
        val channelMap = linkedMapOf<String, String>()
        channels.forEach { ch ->
            val slugKey = ch.slug.trim().lowercase(Locale.ROOT)
            if (slugKey.isNotEmpty()) {
                val label = ch.username.trim().ifEmpty { ch.slug.trim() }
                channelMap[slugKey] = label
            }
        }
        currentMuted.forEach { slug ->
            val slugKey = slug.trim().lowercase(Locale.ROOT)
            if (slugKey.isNotEmpty() && !channelMap.containsKey(slugKey)) {
                channelMap[slugKey] = slugKey
            }
        }

        if (channelMap.isEmpty()) {
            Toast.makeText(activity, R.string.live_notifications_muted_empty, Toast.LENGTH_SHORT).show()
            return
        }

        val entries = channelMap.entries.sortedBy { it.value.lowercase(Locale.ROOT) }
        val slugs = entries.map { it.key }
        val labels = entries.map { it.value }.toTypedArray()
        val checked = BooleanArray(entries.size) { idx -> currentMuted.contains(slugs[idx]) }

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_live_notifications_muted)
                .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setPositiveButton(R.string.save) { _, _ ->
                    val nextMuted = LinkedHashSet<String>()
                    for (i in slugs.indices) {
                        if (checked[i]) nextMuted.add(slugs[i])
                    }
                    prefs.liveNotificationsMutedSlugs = nextMuted
                    refreshAppSettingsSheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showAdvancedSettings() {
        showDetailSheet(activity.getString(R.string.settings_category_advanced)) { container ->
            // Kick WebView
            addSettingItem(container, null,
                activity.getString(R.string.settings_kick_webview),
                activity.getString(R.string.settings_kick_webview_desc),
                emojiIcon = "🌐") {
                
                val sheet = dev.xacnio.kciktv.mobile.InternalBrowserSheet.newInstance()
                sheet.show(activity.supportFragmentManager, "InternalBrowserSheet")
                hideSettingsPanel()
            }

            // Trusted Domains
            addSettingItem(container, null,
                activity.getString(R.string.settings_trusted_domains),
                activity.getString(R.string.trusted_domains_count, prefs.trustedDomains.size),
                emojiIcon = "🔗") {
                showTrustedDomainsSheet()
            }
            
            // Clear Cache
            addSettingItem(container, null,
                activity.getString(R.string.settings_clear_cache),
                activity.getString(R.string.settings_clear_cache_desc),
                emojiIcon = "🗑️") {
                clearAppCache()
            }
            
            // Clear Blerp Auth
            addSettingItem(container, null,
                activity.getString(R.string.settings_clear_blerp_auth),
                activity.getString(R.string.settings_clear_blerp_auth_desc),
                emojiIcon = "🔐") {
                clearBlerpAuth()
            }

            // Proxy
            addSettingItem(container, null,
                activity.getString(R.string.settings_proxy),
                getProxyStatusValue(),
                emojiIcon = "🛡️") {
                showProxySettingsSheet()
            }

            // Diagnostics & Logs (available in all builds including Release)
            addSettingItem(container, null,
                activity.getString(R.string.settings_diagnostics),
                activity.getString(R.string.settings_diagnostics_desc),
                emojiIcon = "🩺") {
                showDiagnosticsSettings()
            }
        }
    }

    private fun showDiagnosticsSettings() {
        showDetailSheet(activity.getString(R.string.settings_diagnostics)) { container ->
            // View Last Crash Report (only if present)
            if (DiagnosticLogger.hasLastCrashReport()) {
                addSettingItem(
                    container,
                    R.drawable.ic_info,
                    activity.getString(R.string.diag_view_last_crash),
                    null
                ) {
                    showLastCrashDialog()
                }
            }

            // View Recent Logs
            addSettingItem(
                container,
                R.drawable.ic_info,
                activity.getString(R.string.diag_view_logs),
                null
            ) {
                showRecentLogsDialog()
            }

            // Save Logs to File Toggle
            addToggleSetting(
                container,
                R.drawable.ic_settings,
                activity.getString(R.string.diag_file_logging),
                activity.getString(R.string.diag_file_logging_desc),
                prefs.diagFileLoggingEnabled
            ) { isEnabled ->
                prefs.diagFileLoggingEnabled = isEnabled
                DiagnosticLogger.setFileLoggingEnabled(isEnabled)
            }

            // UI Stall Detector Toggle
            addToggleSetting(
                container,
                R.drawable.ic_settings,
                activity.getString(R.string.diag_stall_detector),
                activity.getString(R.string.diag_stall_detector_desc),
                prefs.diagStallDetectorEnabled
            ) { isEnabled ->
                prefs.diagStallDetectorEnabled = isEnabled
                DiagnosticLogger.setStallDetectorEnabled(isEnabled)
            }

            // Save Debug Bundle to Downloads
            addSettingItem(
                container,
                R.drawable.ic_download,
                activity.getString(R.string.diag_save_bundle),
                null
            ) {
                saveDiagnosticBundleToDownloads()
            }

            // Share Debug Bundle
            addSettingItem(
                container,
                null,
                activity.getString(R.string.diag_share_bundle),
                null,
                emojiIcon = "📤"
            ) {
                shareDiagnosticBundle()
            }

            // Export Settings Config (JSON)
            addSettingItem(
                container,
                R.drawable.ic_download,
                activity.getString(R.string.diag_export_config),
                null
            ) {
                exportConfigToDownloads()
            }

            // Import Settings Config (JSON)
            addSettingItem(
                container,
                R.drawable.ic_restore,
                activity.getString(R.string.diag_import_config),
                null
            ) {
                activity.launchConfigImportPicker()
            }

            // Clear Logs and Crash Data
            addSettingItem(
                container,
                null,
                activity.getString(R.string.diag_clear_logs),
                null,
                emojiIcon = "🗑️"
            ) {
                DiagnosticLogger.clearAllLogs()
                Toast.makeText(activity, activity.getString(R.string.diag_logs_cleared), Toast.LENGTH_SHORT).show()
                detailDialog?.dismiss()
                showDiagnosticsSettings()
            }
        }
    }

    private fun buildMonospaceScrollView(initialText: String): Pair<ScrollView, TextView> {
        val palette = ThemeEngine.resolve(activity, prefs)
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val textView = TextView(activity).apply {
            text = initialText
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(palette.textPrimary)
            setTextIsSelectable(true)
            setPadding(pad, pad, pad, pad)
        }
        val scrollView = ScrollView(activity).apply {
            addView(
                textView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        return scrollView to textView
    }

    private fun copyTextToClipboard(label: String, text: String) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(activity, activity.getString(R.string.diag_copied), Toast.LENGTH_SHORT).show()
    }

    private fun showLastCrashDialog() {
        val report = DiagnosticLogger.getLastCrashReport()
        val displayText = if (!report.isNullOrBlank()) report else activity.getString(R.string.diag_no_crash)
        val (scrollView, textView) = buildMonospaceScrollView(displayText)

        val builder = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.diag_view_last_crash))
            .setView(scrollView)
            .setPositiveButton(android.R.string.copy) { _, _ ->
                copyTextToClipboard("KCIKTV Crash Report", textView.text.toString())
            }
            .setNeutralButton(R.string.clip_share) { _, _ ->
                shareTextFile("kciktv-last-crash.txt", textView.text.toString())
            }
            .setNegativeButton(R.string.close, null)

        showThemedAlertDialog(builder)
    }

    private fun showRecentLogsDialog() {
        val initialLogs = DiagnosticLogger.getRecentLogs(300).ifBlank {
            activity.getString(R.string.diag_no_logs)
        }
        val (scrollView, textView) = buildMonospaceScrollView(initialLogs)

        val builder = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.diag_view_logs))
            .setView(scrollView)
            .setPositiveButton(android.R.string.copy) { _, _ ->
                copyTextToClipboard("KCIKTV Logs", textView.text.toString())
            }
            .setNeutralButton(R.string.refresh, null)
            .setNegativeButton(R.string.clear_action, null)

        val dialog = showThemedAlertDialog(builder)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            textView.text = DiagnosticLogger.getRecentLogs(300).ifBlank {
                activity.getString(R.string.diag_no_logs)
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
            DiagnosticLogger.clearAllLogs()
            textView.text = activity.getString(R.string.diag_no_logs)
            Toast.makeText(activity, activity.getString(R.string.diag_logs_cleared), Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveDiagnosticBundleToDownloads() {
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bundle = DiagnosticExportManager.buildDiagnosticBundle(activity, prefs)
                DiagnosticExportManager.saveToDownloads(
                    activity,
                    DiagnosticExportManager.defaultBundleFileName(),
                    "text/plain",
                    bundle
                )
            }
            result.onSuccess { path ->
                Toast.makeText(activity, activity.getString(R.string.diag_saved_to, path), Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    activity.getString(R.string.diag_save_failed, err.message ?: err.javaClass.simpleName),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun shareDiagnosticBundle() {
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val bundle = DiagnosticExportManager.buildDiagnosticBundle(activity, prefs)
                DiagnosticExportManager.prepareShareUri(
                    activity,
                    DiagnosticExportManager.defaultBundleFileName(),
                    bundle
                )
            }
            result.onSuccess { uri ->
                try {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(shareIntent, activity.getString(R.string.share_via)))
                } catch (e: Exception) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.diag_save_failed, e.message ?: e.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    activity.getString(R.string.diag_save_failed, err.message ?: err.javaClass.simpleName),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun shareTextFile(fileName: String, content: String) {
        activity.lifecycleScope.launch {
            val result = DiagnosticExportManager.prepareShareUri(activity, fileName, content)
            result.onSuccess { uri ->
                try {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    activity.startActivity(Intent.createChooser(shareIntent, activity.getString(R.string.share_via)))
                } catch (e: Exception) {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.diag_save_failed, e.message ?: e.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    activity.getString(R.string.diag_save_failed, err.message ?: err.javaClass.simpleName),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun exportConfigToDownloads() {
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val json = DiagnosticExportManager.buildConfigJson(activity, prefs)
                DiagnosticExportManager.saveToDownloads(
                    activity,
                    DiagnosticExportManager.defaultConfigFileName(),
                    "application/json",
                    json
                )
            }
            result.onSuccess { path ->
                Toast.makeText(activity, activity.getString(R.string.diag_saved_to, path), Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    activity.getString(R.string.diag_save_failed, err.message ?: err.javaClass.simpleName),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun getProxyStatusValue(): String {
        return if (prefs.proxyEnabled && prefs.proxyHost.isNotBlank() && prefs.proxyPort in 1..65535) {
            val typeLabel = if (prefs.proxyType == dev.xacnio.kciktv.shared.data.api.ProxyConfig.TYPE_SOCKS5) "SOCKS5" else "HTTP"
            activity.getString(R.string.proxy_status_enabled, typeLabel, prefs.proxyHost, prefs.proxyPort)
        } else {
            activity.getString(R.string.proxy_status_disabled)
        }
    }

    private fun refreshProxySheet() {
        detailDialog?.dismiss()
        showProxySettingsSheet()
    }

    private fun showProxySettingsSheet() {
        showDetailSheet(activity.getString(R.string.settings_proxy)) { container ->
            // Enable Toggle
            addToggleSetting(container, R.drawable.ic_security,
                activity.getString(R.string.proxy_enable),
                activity.getString(R.string.proxy_enable_desc),
                prefs.proxyEnabled) { isEnabled ->
                prefs.proxyEnabled = isEnabled
                dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
            }

            // Protocol
            val typeLabel = if (prefs.proxyType == dev.xacnio.kciktv.shared.data.api.ProxyConfig.TYPE_SOCKS5)
                activity.getString(R.string.proxy_protocol_socks5)
            else
                activity.getString(R.string.proxy_protocol_http)

            addSettingItem(container, null,
                activity.getString(R.string.proxy_protocol),
                typeLabel,
                emojiIcon = "🔀") {
                showProxyProtocolDialog()
            }

            // Scope
            val scopeLabel = if (prefs.proxyScope == dev.xacnio.kciktv.shared.data.api.ProxyConfig.SCOPE_ALL)
                activity.getString(R.string.proxy_scope_all)
            else
                activity.getString(R.string.proxy_scope_critical)

            addSettingItem(container, null,
                activity.getString(R.string.proxy_scope),
                scopeLabel,
                emojiIcon = "🎯") {
                showProxyScopeDialog()
            }

            TextView(activity).apply {
                text = activity.getString(R.string.proxy_scope_desc)
                textSize = 12f
                setTextColor(0xFF888888.toInt())
                val density = activity.resources.displayMetrics.density
                setPadding((20 * density).toInt(), (2 * density).toInt(), (20 * density).toInt(), (12 * density).toInt())
                container.addView(this)
            }

            // Host
            addSettingItem(container, null,
                activity.getString(R.string.proxy_host),
                prefs.proxyHost.ifBlank { activity.getString(R.string.proxy_not_set) },
                emojiIcon = "🌐") {
                showProxyTextInputDialog(
                    title = activity.getString(R.string.proxy_host),
                    hint = activity.getString(R.string.proxy_host_hint),
                    initialValue = prefs.proxyHost,
                    isPassword = false
                ) { value ->
                    val host = value.trim()
                        .removePrefix("http://")
                        .removePrefix("https://")
                        .removePrefix("socks5://")
                        .trimEnd('/')
                    if (host.isBlank()) {
                        Toast.makeText(activity, R.string.proxy_invalid_host, Toast.LENGTH_SHORT).show()
                        return@showProxyTextInputDialog
                    }
                    prefs.proxyHost = host
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    refreshProxySheet()
                }
            }

            // Port
            addSettingItem(container, null,
                activity.getString(R.string.proxy_port),
                if (prefs.proxyPort in 1..65535) prefs.proxyPort.toString() else activity.getString(R.string.proxy_not_set),
                emojiIcon = "🔢") {
                showProxyTextInputDialog(
                    title = activity.getString(R.string.proxy_port),
                    hint = activity.getString(R.string.proxy_port_hint),
                    initialValue = if (prefs.proxyPort > 0) prefs.proxyPort.toString() else "",
                    isPassword = false,
                    isNumeric = true
                ) { value ->
                    val port = value.trim().toIntOrNull()
                    if (port == null || port !in 1..65535) {
                        Toast.makeText(activity, R.string.proxy_invalid_port, Toast.LENGTH_SHORT).show()
                        return@showProxyTextInputDialog
                    }
                    prefs.proxyPort = port
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    refreshProxySheet()
                }
            }

            // Username (optional)
            addSettingItem(container, null,
                activity.getString(R.string.proxy_username),
                prefs.proxyUsername?.takeIf { it.isNotBlank() } ?: activity.getString(R.string.proxy_username_desc),
                emojiIcon = "👤") {
                showProxyTextInputDialog(
                    title = activity.getString(R.string.proxy_username),
                    hint = activity.getString(R.string.proxy_username),
                    initialValue = prefs.proxyUsername ?: "",
                    isPassword = false
                ) { value ->
                    prefs.proxyUsername = value.trim().ifBlank { null }
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    refreshProxySheet()
                }
            }

            // Password (optional)
            addSettingItem(container, null,
                activity.getString(R.string.proxy_password),
                if (!prefs.proxyPassword.isNullOrBlank()) activity.getString(R.string.proxy_password_set) else activity.getString(R.string.proxy_password_desc),
                emojiIcon = "🔑") {
                showProxyTextInputDialog(
                    title = activity.getString(R.string.proxy_password),
                    hint = activity.getString(R.string.proxy_password),
                    initialValue = prefs.proxyPassword ?: "",
                    isPassword = true
                ) { value ->
                    prefs.proxyPassword = value.ifBlank { null }
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    refreshProxySheet()
                }
            }

            // Test connection
            addSettingItem(container, null,
                activity.getString(R.string.proxy_test),
                null,
                emojiIcon = "🧪") {
                testProxyConnection()
            }
        }
    }

    private fun testProxyConnection() {
        val host = prefs.proxyHost.trim()
        val port = prefs.proxyPort
        if (host.isBlank() || port !in 1..65535) {
            Toast.makeText(activity, R.string.proxy_invalid_host, Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(activity, R.string.proxy_testing, Toast.LENGTH_SHORT).show()

        activity.lifecycleScope.launch(Dispatchers.IO) {
            dev.xacnio.kciktv.shared.data.api.ProxyConfig.syncFrom(prefs)
            val proxyType = if (prefs.proxyType == dev.xacnio.kciktv.shared.data.api.ProxyConfig.TYPE_SOCKS5) {
                java.net.Proxy.Type.SOCKS
            } else {
                java.net.Proxy.Type.HTTP
            }
            val proxy = java.net.Proxy(proxyType, java.net.InetSocketAddress.createUnresolved(host, port))
            val testClient = dev.xacnio.kciktv.shared.data.api.RetrofitClient.buildProxyTestClient(
                proxy = proxy,
                username = prefs.proxyUsername,
                password = prefs.proxyPassword
            )

            val startTime = System.currentTimeMillis()
            try {
                val request = Request.Builder()
                    .url("https://kick.com/")
                    .head()
                    .build()
                testClient.newCall(request).execute().use { response ->
                    val elapsedMs = System.currentTimeMillis() - startTime
                    withContext(Dispatchers.Main) {
                        if (response.code in 200..399 || response.code == 404 || response.code == 405) {
                            Toast.makeText(activity, activity.getString(R.string.proxy_test_success, elapsedMs), Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(activity, activity.getString(R.string.proxy_test_failed, "HTTP ${response.code}"), Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(activity, activity.getString(R.string.proxy_test_failed, e.message ?: e.javaClass.simpleName), Toast.LENGTH_LONG).show()
                }
            } finally {
                testClient.connectionPool.evictAll()
                testClient.dispatcher.executorService.shutdown()
            }
        }
    }

    private fun showProxyProtocolDialog() {
        val options = arrayOf(
            activity.getString(R.string.proxy_protocol_socks5),
            activity.getString(R.string.proxy_protocol_http)
        )
        val values = arrayOf(
            dev.xacnio.kciktv.shared.data.api.ProxyConfig.TYPE_SOCKS5,
            dev.xacnio.kciktv.shared.data.api.ProxyConfig.TYPE_HTTP
        )
        val currentIndex = values.indexOf(prefs.proxyType).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.proxy_protocol)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.proxyType = values[which]
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    dialog.dismiss()
                    refreshProxySheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showProxyScopeDialog() {
        val options = arrayOf(
            activity.getString(R.string.proxy_scope_critical),
            activity.getString(R.string.proxy_scope_all)
        )
        val values = arrayOf(
            dev.xacnio.kciktv.shared.data.api.ProxyConfig.SCOPE_CRITICAL,
            dev.xacnio.kciktv.shared.data.api.ProxyConfig.SCOPE_ALL
        )
        val currentIndex = values.indexOf(prefs.proxyScope).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.proxy_scope)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.proxyScope = values[which]
                    dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
                    dialog.dismiss()
                    refreshProxySheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showProxyTextInputDialog(
        title: String,
        hint: String,
        initialValue: String,
        isPassword: Boolean,
        isNumeric: Boolean = false,
        onSave: (String) -> Unit
    ) {
        val inputLayout = FrameLayout(activity).apply {
            setPadding(
                (24 * activity.resources.displayMetrics.density).toInt(),
                (16 * activity.resources.displayMetrics.density).toInt(),
                (24 * activity.resources.displayMetrics.density).toInt(),
                0
            )
        }
        val editText = android.widget.EditText(activity).apply {
            this.hint = hint
            setText(initialValue)
            setSingleLine(true)
            inputType = when {
                isPassword -> android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                isNumeric -> android.text.InputType.TYPE_CLASS_NUMBER
                else -> android.text.InputType.TYPE_TEXT_VARIATION_URI
            }
            setSelection(text.length)
        }
        inputLayout.addView(editText)
        ThemeEngine.applyToViewTree(inputLayout, ThemeEngine.resolve(activity, prefs))

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(inputLayout)
                .setPositiveButton(R.string.confirm) { dialog, _ ->
                    onSave(editText.text.toString())
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showTrustedDomainsSheet() {
        showDetailSheet(activity.getString(R.string.settings_trusted_domains)) { container ->
            val domains = prefs.trustedDomains.toSortedSet()

            // Add Domain button
            addSettingItem(container, null,
                activity.getString(R.string.trusted_domain_add_title),
                activity.getString(R.string.settings_trusted_domains_desc),
                emojiIcon = "➕") {
                showAddDomainDialog()
            }

            // Reset to Defaults button
            addSettingItem(container, null,
                activity.getString(R.string.trusted_domains_reset),
                null,
                emojiIcon = "🔄") {
                showThemedAlertDialog(
                    AlertDialog.Builder(activity)
                        .setTitle(R.string.trusted_domains_reset)
                        .setMessage(R.string.trusted_domains_reset_confirm)
                        .setPositiveButton(R.string.confirm) { dialog, _ ->
                            prefs.resetTrustedDomains()
                            Toast.makeText(activity, R.string.trusted_domains_reset_done, Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                            // Refresh the sheet
                            detailDialog?.dismiss()
                            showTrustedDomainsSheet()
                        }
                        .setNegativeButton(R.string.cancel, null)
                )
            }

            // Separator-like spacing via a divider view
            val divider = android.view.View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (1 * activity.resources.displayMetrics.density).toInt()
                ).apply {
                    topMargin = (8 * activity.resources.displayMetrics.density).toInt()
                    bottomMargin = (8 * activity.resources.displayMetrics.density).toInt()
                    marginStart = (16 * activity.resources.displayMetrics.density).toInt()
                    marginEnd = (16 * activity.resources.displayMetrics.density).toInt()
                }
                setBackgroundColor(ThemeEngine.resolve(activity, prefs).divider)
            }
            container.addView(divider)

            // List each domain
            for (domain in domains) {
                addSettingItem(container, null,
                    domain,
                    null,
                    emojiIcon = "🌐") {
                    showThemedAlertDialog(
                        AlertDialog.Builder(activity)
                            .setTitle(R.string.remove)
                            .setMessage(activity.getString(R.string.trusted_domain_remove_confirm, domain))
                            .setPositiveButton(R.string.remove) { dialog, _ ->
                                prefs.removeTrustedDomain(domain)
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.trusted_domain_removed, domain),
                                    Toast.LENGTH_SHORT
                                ).show()
                                dialog.dismiss()
                                // Refresh the sheet
                                detailDialog?.dismiss()
                                showTrustedDomainsSheet()
                            }
                            .setNegativeButton(R.string.cancel, null)
                    )
                }
            }
        }
    }

    private fun showDeveloperSettings() {
        showDetailSheet("Developer") { container ->
            val isMockEnabled = prefs.mockModeEnabled
            addToggleSetting(
                container,
                R.drawable.ic_settings,
                "Mock Data Mode",
                if (isMockEnabled) "Active — restart app to apply" else "Inactive — restart app to apply",
                isMockEnabled
            ) { enabled ->
                prefs.mockModeEnabled = enabled
                dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled = enabled
                Toast.makeText(
                    activity,
                    if (enabled) "Mock mode ON — restart the app" else "Mock mode OFF — restart the app",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showAddDomainDialog() {
        val inputLayout = android.widget.FrameLayout(activity).apply {
            setPadding(
                (24 * activity.resources.displayMetrics.density).toInt(),
                (16 * activity.resources.displayMetrics.density).toInt(),
                (24 * activity.resources.displayMetrics.density).toInt(),
                0
            )
        }
        val editText = android.widget.EditText(activity).apply {
            hint = activity.getString(R.string.trusted_domain_add_hint)
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        inputLayout.addView(editText)
        ThemeEngine.applyToViewTree(inputLayout, ThemeEngine.resolve(activity, prefs))

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.trusted_domain_add_title)
                .setView(inputLayout)
                .setPositiveButton(R.string.add) { dialog, _ ->
                    val domain = editText.text.toString().lowercase().trim()
                        .removePrefix("http://")
                        .removePrefix("https://")
                        .removePrefix("www.")
                        .trimEnd('/')

                    if (domain.isBlank() || !domain.contains('.')) {
                        Toast.makeText(activity, R.string.trusted_domain_invalid, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    if (prefs.trustedDomains.contains(domain)) {
                        Toast.makeText(activity, R.string.trusted_domain_exists, Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    prefs.addTrustedDomain(domain)
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.trusted_domain_added, domain),
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    // Refresh the sheet
                    detailDialog?.dismiss()
                    showTrustedDomainsSheet()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }
    
    private fun clearAppCache() {
        activity.lifecycleScope.launch(Dispatchers.IO) {
            try {
                AppStorageOptimizer.clearAllDisposableCaches(activity, prefs.appFont)
                withContext(Dispatchers.Main) {
                    if (activity.isFinishing || activity.isDestroyed) return@withContext
                    runCatching {
                        android.webkit.WebView(activity).apply {
                            clearCache(true)
                            destroy()
                        }
                    }
                    android.widget.Toast.makeText(
                        activity,
                        activity.getString(R.string.cache_cleared),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                android.util.Log.e("SettingsPanelManager", "Error clearing cache", e)
            }
        }
    }
    
    private fun clearBlerpAuth() {
        try {
            // Clear Blerp cookies
            val cookieManager = android.webkit.CookieManager.getInstance()
            cookieManager.removeAllCookies { success ->
                android.util.Log.d("SettingsPanelManager", "Cookies cleared: $success")
            }
            cookieManager.flush()
            
            // Dismiss cached Blerp fragment
            activity.cachedBlerpFragment?.let {
                if (it.isAdded) it.dismissAllowingStateLoss()
            }
            activity.cachedBlerpFragment = null
            
            android.widget.Toast.makeText(
                activity,
                activity.getString(R.string.blerp_auth_cleared),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            android.util.Log.e("SettingsPanelManager", "Error clearing Blerp auth", e)
        }
    }
    
    private fun showDetailSheet(title: String, setupContent: (LinearLayout) -> Unit) {
        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        detailDialog = dialog
        
        val view = LayoutInflater.from(activity).inflate(R.layout.bottom_sheet_settings_detail, null)
        detailSheetView = view
        dialog.setContentView(view)
        
        // Configure bottom sheet behavior
        val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let {
            val behavior = BottomSheetBehavior.from(it)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }
        applyDetailSheetTheme(dialog, view)
        
        // Set title
        view.findViewById<TextView>(R.id.settingsDetailTitle)?.text = title
        
        // Back button
        view.findViewById<View>(R.id.settingsDetailBackButton)?.setOnClickListener {
            dialog.dismiss()
        }
        
        // Setup content
        val container = view.findViewById<LinearLayout>(R.id.settingsDetailContainer)
        detailContainerView = container
        setupContent(container)
        applyDetailSheetTheme(dialog, view)

        if (!activity.activeBottomSheets.contains(dialog)) {
            activity.activeBottomSheets.add(dialog)
        }
        activity.bottomSheetManager.configureForFullscreen(dialog)
        dialog.setOnDismissListener {
            activity.activeBottomSheets.remove(dialog)
            detailDialog = null
            detailSheetView = null
            detailContainerView = null
        }
        
        dialog.show()
    }

    private fun applyDetailSheetTheme(dialog: BottomSheetDialog, root: View) {
        val palette = ThemeEngine.resolve(activity, prefs)
        val density = activity.resources.displayMetrics.density
        ThemeEngine.applyToViewTree(root, palette)
        root.background = ThemeEngine.makeTopRoundedSheetBg(palette.surface, 24f, density)
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.background =
            ThemeEngine.makeTopRoundedSheetBg(palette.surface, 24f, density)
        ThemeEngine.styleBottomSheet(dialog, palette)
        root.findViewById<TextView>(R.id.settingsDetailTitle)?.setTextColor(palette.textPrimary)
        root.findViewById<ImageView>(R.id.settingsDetailBackButton)?.imageTintList =
            ColorStateList.valueOf(palette.textPrimary)
    }
    
    // === Helper Methods for Building Settings Items ===
    
    private fun addSettingItem(
        container: LinearLayout,
        iconRes: Int?,
        title: String,
        subtitle: String?,
        emojiIcon: String? = null,
        preserveIconColors: Boolean = false,
        onClick: () -> Unit
    ) {
        val itemView = LayoutInflater.from(activity).inflate(R.layout.item_settings_row, container, false)
        
        val iconView = itemView.findViewById<android.widget.ImageView>(R.id.settingIcon)
        val emojiView = itemView.findViewById<TextView>(R.id.settingEmojiIcon)
        val titleView = itemView.findViewById<TextView>(R.id.settingTitle)
        val subtitleView = itemView.findViewById<TextView>(R.id.settingSubtitle)
        val chevron = itemView.findViewById<android.widget.ImageView>(R.id.settingChevron)
        
        if (emojiIcon != null) {
            iconView?.visibility = View.GONE
            emojiView?.visibility = View.VISIBLE
            emojiView?.text = emojiIcon
        } else if (iconRes != null) {
            iconView?.setImageResource(iconRes)
            if (preserveIconColors) {
                iconView?.imageTintList = null
            }
            iconView?.visibility = View.VISIBLE
            emojiView?.visibility = View.GONE
        } else {
            iconView?.visibility = View.GONE
            emojiView?.visibility = View.GONE
        }
        
        titleView?.text = title
        
        if (subtitle != null) {
            subtitleView?.text = subtitle
            subtitleView?.visibility = View.VISIBLE
        } else {
            subtitleView?.visibility = View.GONE
        }
        
        chevron?.visibility = View.VISIBLE

        val palette = ThemeEngine.resolve(activity, prefs)
        if (palette.isMaterialYou) {
            titleView?.setTextColor(palette.textPrimary)
            subtitleView?.setTextColor(palette.textSecondary)
            if (!preserveIconColors) {
                iconView?.imageTintList = ColorStateList.valueOf(palette.textSecondary)
            }
            chevron?.imageTintList = ColorStateList.valueOf(palette.textMuted)
        }
        
        itemView.setOnClickListener { onClick() }
        container.addView(itemView)
    }
    
    private fun addToggleSetting(
        container: LinearLayout,
        iconRes: Int,
        title: String,
        subtitle: String,
        initialState: Boolean,
        onToggle: (Boolean) -> Unit
    ) {
        val itemView = LayoutInflater.from(activity).inflate(R.layout.item_settings_toggle, container, false)
        
        val iconView = itemView.findViewById<android.widget.ImageView>(R.id.settingIcon)
        val titleView = itemView.findViewById<TextView>(R.id.settingTitle)
        val subtitleView = itemView.findViewById<TextView>(R.id.settingSubtitle)
        val toggleBg = itemView.findViewById<FrameLayout>(R.id.toggleBackground)
        val toggleThumb = itemView.findViewById<View>(R.id.toggleThumb)
        
        iconView?.setImageResource(iconRes)
        titleView?.text = title
        subtitleView?.text = subtitle

        val initialPalette = ThemeEngine.resolve(activity, prefs)
        if (initialPalette.isMaterialYou) {
            titleView?.setTextColor(initialPalette.textPrimary)
            subtitleView?.setTextColor(initialPalette.textSecondary)
            iconView?.imageTintList = ColorStateList.valueOf(initialPalette.textSecondary)
        }
        
        var isEnabled = initialState
        
        fun updateToggleState(animate: Boolean = true) {
            val palette = ThemeEngine.resolve(activity, prefs)
            val density = activity.resources.displayMetrics.density
            val endX = if (isEnabled) 24f * density else 0f
            
            if (animate) {
                toggleThumb?.animate()?.translationX(endX)?.setDuration(150)?.start()
            } else {
                toggleThumb?.translationX = endX
            }
            
            if (isEnabled) {
                toggleBg?.background = ThemeEngine.makeRoundedBg(palette.accent, 14f, density)
            } else if (palette.isMaterialYou) {
                toggleBg?.background = ThemeEngine.makeRoundedBg(palette.divider, 14f, density)
            } else {
                toggleBg?.setBackgroundResource(R.drawable.bg_toggle_off)
            }
        }
        
        updateToggleState(false)
        
        itemView.setOnClickListener {
            isEnabled = !isEnabled
            updateToggleState()
            onToggle(isEnabled)
        }
        
        container.addView(itemView)
    }
    
    // === Value Getters ===
    
    private fun getQualityLimitValue(): String {
        return when (TvPlaybackAbrPolicy.canonicalMobileQualityLimit(prefs.mobileQualityLimit)) {
            "none" -> activity.getString(R.string.quality_unlimited)
            "1080p" -> "1080p"
            "720p" -> "720p"
            "480p" -> "480p"
            "360p" -> "360p"
            "160p" -> "160p"
            else -> activity.getString(R.string.quality_unlimited)
        }
    }
    
    private fun getAppLanguageValue(): String {
        val savedLangRaw = SupportedLanguages.normalizeLanguageCode(prefs.languageRaw)
        return when (savedLangRaw) {
            SupportedLanguages.SYSTEM_CODE -> activity.getString(R.string.system_default)
            else -> SupportedLanguages.getDisplayName(savedLangRaw, activity.getString(R.string.system_default))
        }
    }

    private fun getAppFontValue(): String {
        val fontId = prefs.appFont
        return FontManager.getOption(fontId)?.displayName
            ?: activity.getString(R.string.font_default)
    }
    
    private fun getVersionName(): String {
        return try {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "?"
        } catch (_: Exception) { "?" }
    }
    
    private fun getChatAnimationValue(): String {
        return when (prefs.chatMessageAnimation) {
            "none" -> activity.getString(R.string.animation_none)
            "fade_in" -> activity.getString(R.string.animation_fade_in)
            "slide_left" -> activity.getString(R.string.animation_slide_left)
            "slide_right" -> activity.getString(R.string.animation_slide_right)
            "slide_bottom" -> activity.getString(R.string.animation_slide_bottom)
            "scale" -> activity.getString(R.string.animation_scale)
            "typewriter" -> activity.getString(R.string.animation_typewriter)
            "curtain" -> activity.getString(R.string.animation_curtain)
            "flip" -> activity.getString(R.string.animation_flip)
            else -> activity.getString(R.string.animation_none)
        }
    }
    
    // === Dialogs ===
    
    private fun showQualityLimitDialog() {
        val qualities = arrayOf(activity.getString(R.string.quality_unlimited), "1080p", "720p", "480p", "360p")
        val qualityValues = arrayOf("none", "1080p", "720p", "480p", "360p")
        val normalized = TvPlaybackAbrPolicy.canonicalMobileQualityLimit(prefs.mobileQualityLimit)
        val currentIndex = qualityValues.indexOf(normalized).takeIf { it >= 0 } ?: 0
        
        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_mobile_quality)
                .setSingleChoiceItems(qualities, currentIndex) { dialog, which ->
                    prefs.mobileQualityLimit = qualityValues[which]
                    activity.checkAndApplyQualityLimit()
                    dialog.dismiss()
                    // Refresh detail sheet
                    detailDialog?.dismiss()
                    showPlayerSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun getPlayerRotationModeValue(): String {
        return when (PlayerOrientationPolicy.normalizeMode(prefs.playerRotationMode)) {
            PlayerOrientationPolicy.MODE_OFF -> activity.getString(R.string.rotation_mode_off)
            PlayerOrientationPolicy.MODE_FULL_SENSOR -> activity.getString(R.string.rotation_mode_full_sensor)
            else -> activity.getString(R.string.rotation_mode_landscape_flip)
        }
    }

    private fun getFullscreenSwipeDownModeValue(): String {
        return when (FullscreenSwipeGesturePolicy.normalizeMode(prefs.fullscreenSwipeDownMode)) {
            FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP -> activity.getString(R.string.swipe_down_mode_ignore_top)
            FullscreenSwipeGesturePolicy.MODE_OFF -> activity.getString(R.string.swipe_down_mode_off)
            else -> activity.getString(R.string.swipe_down_mode_all)
        }
    }

    private fun showPlayerRotationModeDialog() {
        val options = listOf(
            Triple(
                PlayerOrientationPolicy.MODE_OFF,
                R.string.rotation_mode_off,
                R.string.rotation_mode_off_desc
            ),
            Triple(
                PlayerOrientationPolicy.MODE_LANDSCAPE_FLIP,
                R.string.rotation_mode_landscape_flip,
                R.string.rotation_mode_landscape_flip_desc
            ),
            Triple(
                PlayerOrientationPolicy.MODE_FULL_SENSOR,
                R.string.rotation_mode_full_sensor,
                R.string.rotation_mode_full_sensor_desc
            )
        )
        showModeSelectionDialog(
            titleRes = R.string.setting_player_rotation_mode,
            introRes = R.string.setting_player_rotation_mode_desc,
            options = options,
            currentMode = PlayerOrientationPolicy.normalizeMode(prefs.playerRotationMode)
        ) { mode ->
            prefs.playerRotationMode = mode
            activity.setOrientationLockMode(PlayerOrientationPolicy.OrientationLockMode.FOLLOW_SYSTEM)
        }
    }

    private fun showFullscreenSwipeDownModeDialog() {
        val options = listOf(
            Triple(
                FullscreenSwipeGesturePolicy.MODE_ALL,
                R.string.swipe_down_mode_all,
                R.string.swipe_down_mode_all_desc
            ),
            Triple(
                FullscreenSwipeGesturePolicy.MODE_IGNORE_TOP,
                R.string.swipe_down_mode_ignore_top,
                R.string.swipe_down_mode_ignore_top_desc
            ),
            Triple(
                FullscreenSwipeGesturePolicy.MODE_OFF,
                R.string.swipe_down_mode_off,
                R.string.swipe_down_mode_off_desc
            )
        )
        showModeSelectionDialog(
            titleRes = R.string.setting_fullscreen_swipe_down_mode,
            introRes = R.string.setting_fullscreen_swipe_down_mode_desc,
            options = options,
            currentMode = FullscreenSwipeGesturePolicy.normalizeMode(prefs.fullscreenSwipeDownMode)
        ) { mode ->
            prefs.fullscreenSwipeDownMode = mode
        }
    }

    private fun showModeSelectionDialog(
        titleRes: Int,
        introRes: Int,
        options: List<Triple<String, Int, Int>>,
        currentMode: String,
        onSelect: (String) -> Unit
    ) {
        val palette = ThemeEngine.resolve(activity, prefs)
        val density = activity.resources.displayMetrics.density

        val scrollView = ScrollView(activity)
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val hPad = (16 * density).toInt()
            val vPad = (8 * density).toInt()
            setPadding(hPad, vPad, hPad, vPad)
        }
        scrollView.addView(container)

        val introView = TextView(activity).apply {
            text = activity.getString(introRes)
            textSize = 13f
            setTextColor(palette.textSecondary)
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (12 * density).toInt())
        }
        container.addView(introView)

        var dialog: AlertDialog? = null
        val radioTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.accent, palette.textSecondary)
        )

        options.forEach { (mode, itemTitleRes, itemDescRes) ->
            val isSelected = mode == currentMode
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val rowH = (12 * density).toInt()
                val rowV = (12 * density).toInt()
                setPadding(rowH, rowV, rowH, rowV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (6 * density).toInt()
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 12f * density
                    if (isSelected) {
                        setColor(MaterialYouPalette.withAlpha(palette.accent, 0.14f))
                        setStroke((1f * density).toInt().coerceAtLeast(1), MaterialYouPalette.withAlpha(palette.accent, 0.45f))
                    } else {
                        setColor(MaterialYouPalette.withAlpha(palette.textPrimary, 0.04f))
                    }
                }
                isClickable = true
                isFocusable = true
            }

            val radio = RadioButton(activity).apply {
                isChecked = isSelected
                isClickable = false
                isFocusable = false
                buttonTintList = radioTint
            }

            val textCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = (10 * density).toInt()
                }
            }

            val titleView = TextView(activity).apply {
                text = activity.getString(itemTitleRes)
                textSize = 15f
                setTextColor(if (isSelected) palette.accent else palette.textPrimary)
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
            }
            val descView = TextView(activity).apply {
                text = activity.getString(itemDescRes)
                textSize = 12f
                setTextColor(palette.textSecondary)
                setPadding(0, (2 * density).toInt(), 0, 0)
            }
            textCol.addView(titleView)
            textCol.addView(descView)

            row.addView(radio)
            row.addView(textCol)
            row.setOnClickListener {
                onSelect(mode)
                dialog?.dismiss()
                detailDialog?.dismiss()
                showPlayerSettings()
            }
            container.addView(row)
        }

        activity.currentAppTypeface?.let { FontManager.applyToView(scrollView, it) }

        dialog = showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(titleRes)
                .setView(scrollView)
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun getFullscreenScaleModeValue(): String {
        return when (VideoCutoutScalingPolicy.fromPref(prefs.fullscreenResizeMode)) {
            VideoScaleMode.FIT -> activity.getString(R.string.video_scale_fit)
            VideoScaleMode.ZOOM -> activity.getString(R.string.video_scale_zoom)
            VideoScaleMode.FILL -> activity.getString(R.string.video_scale_fill)
        }
    }

    private fun showFullscreenScaleModeDialog() {
        val options = arrayOf(
            activity.getString(R.string.video_scale_fit),
            activity.getString(R.string.video_scale_zoom),
            activity.getString(R.string.video_scale_fill)
        )
        val modes = arrayOf(VideoScaleMode.FIT, VideoScaleMode.ZOOM, VideoScaleMode.FILL)
        val currentMode = VideoCutoutScalingPolicy.fromPref(prefs.fullscreenResizeMode)
        val currentIndex = modes.indexOf(currentMode).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_fullscreen_scale_mode)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.fullscreenResizeMode = modes[which].prefValue
                    activity.fullscreenToggleManager.applyEffectiveVideoResizeMode()
                    dialog.dismiss()
                    detailDialog?.dismiss()
                    showPlayerSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showChatOverlayOpacityDialog() {
        val presets = intArrayOf(0, 25, 40, 50, 65, 80, 100)
        val labels = presets.map { "$it%" }.toTypedArray()
        val currentOpacity = prefs.chatOverlayOpacityPercent.coerceIn(
            AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
            AppPreferences.CHAT_OVERLAY_OPACITY_MAX
        )
        val currentIndex = presets.indexOf(currentOpacity)

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_chat_overlay_opacity)
                .setSingleChoiceItems(labels, currentIndex) { dialog, which ->
                    prefs.chatOverlayOpacityPercent = presets[which]
                    activity.fullscreenToggleManager.applyChatOverlayAppearance()
                    dialog.dismiss()
                    detailDialog?.dismiss()
                    showPlayerSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showChatOverlayEdgeMarginDialog() {
        val presets = intArrayOf(0, 5, 10, 15, 20, 25, 30)
        val labels = presets.map { "$it%" }.toTypedArray()
        val currentMargin = prefs.chatOverlayEdgeMarginPercent.coerceIn(
            AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MIN,
            AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
        )
        val currentIndex = presets.indexOf(currentMargin)

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_chat_overlay_edge_margin)
                .setSingleChoiceItems(labels, currentIndex) { dialog, which ->
                    prefs.chatOverlayEdgeMarginPercent = presets[which]
                    activity.fullscreenToggleManager.onTransparentChatOverlaySettingChanged()
                    dialog.dismiss()
                    detailDialog?.dismiss()
                    showPlayerSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showResetChatDefaultsDialog() {
        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.chat_reset_defaults_dialog_title)
                .setMessage(R.string.chat_reset_defaults_dialog_message)
                .setPositiveButton(R.string.chat_reset_defaults_confirm) { dialog, _ ->
                    activity.chatSettingsSheetManager.resetChatSettingsAndApplyLive()
                    dialog.dismiss()
                    detailDialog?.dismiss()
                    showPlayerSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }
    
    private fun showFontPickerSheet() {
        showDetailSheet(activity.getString(R.string.setting_app_font)) { container ->
            val density = activity.resources.displayMetrics.density

            fun addSectionHeader(title: String) {
                val header = TextView(activity).apply {
                    textSize = 11f
                    setTextColor(0xFF888888.toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (12 * density).toInt()
                        bottomMargin = (4 * density).toInt()
                        marginStart = (20 * density).toInt()
                    }
                    text = title.uppercase()
                }
                container.addView(header)
            }

            fun addFontItem(opt: dev.xacnio.kciktv.shared.ui.font.FontOption) {
                val isGoogleFont = !opt.isSystem
                val itemView = LayoutInflater.from(activity)
                    .inflate(R.layout.item_font_option, container, false)
                val previewText  = itemView.findViewById<TextView>(R.id.fontPreview)
                val nameText     = itemView.findViewById<TextView>(R.id.fontName)
                val sourceText   = itemView.findViewById<TextView>(R.id.fontSource)
                val spinner      = itemView.findViewById<ProgressBar>(R.id.fontLoadingSpinner)
                val statusIcon   = itemView.findViewById<ImageView>(R.id.fontStatusIcon)
                val deleteButton = itemView.findViewById<ImageView>(R.id.fontDeleteButton)

                nameText.text = opt.displayName
                sourceText.text = if (isGoogleFont)
                    activity.getString(R.string.font_source_google)
                else
                    activity.getString(R.string.font_source_system)

                val fullTypeface: android.graphics.Typeface? = if (!isGoogleFont) {
                    FontManager.getSystemTypeface(opt.id)
                } else {
                    FontManager.getCachedGoogleFont(activity, opt.id)
                }
                var previewTypeface: android.graphics.Typeface? = fullTypeface
                    ?: if (isGoogleFont) FontManager.getCachedPreviewTypeface(activity, opt.id) else null

                fun applyPreview(tf: android.graphics.Typeface) {
                    previewText.typeface = tf
                    nameText.typeface = tf
                }
                previewTypeface?.let { applyPreview(it) }

                fun refreshStatus() {
                    val isSelected = opt.id == prefs.appFont
                    val isFullCached = isGoogleFont && FontManager.isGoogleFontCached(activity, opt.id)
                    when {
                        isSelected -> {
                            statusIcon.setImageResource(R.drawable.ic_check)
                            statusIcon.imageTintList = ColorStateList.valueOf(ThemeEngine.resolve(activity, prefs).accent)
                            statusIcon.visibility = View.VISIBLE
                            deleteButton.visibility = View.GONE
                        }
                        isGoogleFont && isFullCached -> {
                            statusIcon.visibility = View.GONE
                            deleteButton.visibility = View.VISIBLE
                        }
                        isGoogleFont -> {
                            statusIcon.setImageResource(R.drawable.ic_download)
                            statusIcon.imageTintList = ColorStateList.valueOf(0xFF888888.toInt())
                            statusIcon.visibility = View.VISIBLE
                            deleteButton.visibility = View.GONE
                        }
                        else -> {
                            statusIcon.visibility = View.GONE
                            deleteButton.visibility = View.GONE
                        }
                    }
                }
                refreshStatus()

                // Auto-download subset preview if not yet cached
                if (isGoogleFont && previewTypeface == null) {
                    FontManager.downloadGoogleFontPreview(activity, opt.id) { tf ->
                        if (tf != null && previewTypeface == null) {
                            previewTypeface = tf
                            applyPreview(tf)
                        }
                    }
                }

                deleteButton.setOnClickListener {
                    if (opt.id == prefs.appFont) {
                        // Switch back to default before deleting
                        prefs.appFont = "default"
                        activity.currentAppTypeface = null
                        FontManager.applyToView(activity.binding.root, android.graphics.Typeface.DEFAULT)
                        activity.chatAdapter.setAppTypeface(null)
                    }
                    FontManager.deleteGoogleFont(activity, opt.id)
                    previewTypeface = null
                    previewText.typeface = android.graphics.Typeface.DEFAULT
                    nameText.typeface = android.graphics.Typeface.DEFAULT
                    refreshStatus()
                    // Re-trigger background preview download
                    FontManager.downloadGoogleFontPreview(activity, opt.id) { tf ->
                        if (tf != null) {
                            previewTypeface = tf
                            applyPreview(tf)
                        }
                    }
                }

                itemView.setOnClickListener {
                    when {
                        opt.id == prefs.appFont -> {
                            detailDialog?.dismiss()
                            showAppearanceSettings()
                        }
                        fullTypeface != null -> {
                            prefs.appFont = opt.id
                            applyFontToActivity(fullTypeface)
                            detailDialog?.dismiss()
                            showAppearanceSettings()
                        }
                        else -> {
                            statusIcon.visibility = View.GONE
                            deleteButton.visibility = View.GONE
                            spinner.visibility = View.VISIBLE
                            itemView.isClickable = false
                            FontManager.downloadGoogleFont(activity, opt.id) { typeface ->
                                spinner.visibility = View.GONE
                                itemView.isClickable = true
                                if (typeface != null) {
                                    applyPreview(typeface)
                                    prefs.appFont = opt.id
                                    applyFontToActivity(typeface)
                                    detailDialog?.dismiss()
                                    showAppearanceSettings()
                                } else {
                                    refreshStatus()
                                    Toast.makeText(activity, R.string.font_download_failed, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }

                container.addView(itemView)
            }

            addSectionHeader(activity.getString(R.string.font_section_system))
            FontManager.systemFonts.forEach { addFontItem(it) }

            val googleByCategory = FontManager.googleFonts.groupBy { it.category }
            val categoryLabels = mapOf(
                "sans"    to activity.getString(R.string.font_category_sans),
                "serif"   to activity.getString(R.string.font_category_serif),
                "display" to activity.getString(R.string.font_category_display),
                "mono"    to activity.getString(R.string.font_category_mono)
            )
            listOf("sans", "serif", "display", "mono").forEach { cat ->
                googleByCategory[cat]?.let { fonts ->
                    addSectionHeader(categoryLabels[cat] ?: cat)
                    fonts.forEach { addFontItem(it) }
                }
            }
        }
    }

    private fun applyFontToActivity(typeface: android.graphics.Typeface) {
        // Update factory reference so all future inflations use the new font
        activity.currentAppTypeface = typeface
        // Apply to current view hierarchy immediately
        FontManager.applyToView(activity.binding.root, typeface)
        // Update chat adapter for recycled ViewHolders
        activity.chatAdapter.setAppTypeface(typeface)
    }

    private fun showAppLanguageDialog() {
        val languages = SupportedLanguages.getDisplayNamesForDialog(
            activity, 
            activity.getString(R.string.system_default)
        )
        val locales = SupportedLanguages.getCodesForDialog()
        val currentIndex = SupportedLanguages.getDialogIndex(prefs.languageRaw)
        
        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_app_language)
                .setSingleChoiceItems(languages, currentIndex) { dialog, which ->
                    val selectedLocale = SupportedLanguages.normalizeLanguageCode(locales[which])
                    
                    // Save to SharedPreferences
                    prefs.language = selectedLocale
                    
                    val systemLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        android.content.res.Resources.getSystem().configuration.locales.get(0)
                    } else {
                        @Suppress("DEPRECATION")
                        android.content.res.Resources.getSystem().configuration.locale
                    }
                    val locale = SupportedLanguages.resolveLocale(selectedLocale, systemLocale)
                    
                    java.util.Locale.setDefault(locale)
                    val config = activity.resources.configuration
                    config.setLocale(locale)
                    @Suppress("DEPRECATION")
                    activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
                    
                    dialog.dismiss()
                    
                    // Restart activity to apply language change
                    activity.recreate()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun showUpdateChannelDialog() {
        val options = arrayOf(
            activity.getString(R.string.stable),
            activity.getString(R.string.beta)
        )
        val values = arrayOf("stable", "beta")
        val currentIndex = values.indexOf(prefs.updateChannel).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_update_channel)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.updateChannel = values[which]
                    dialog.dismiss()
                    // Refresh detail sheet
                    detailDialog?.dismiss()
                    showAppSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }
    
    private fun showChatAnimationDialog() {
        val options = arrayOf(
            activity.getString(R.string.animation_none),
            activity.getString(R.string.animation_fade_in),
            activity.getString(R.string.animation_slide_left),
            activity.getString(R.string.animation_slide_right),
            activity.getString(R.string.animation_slide_bottom),
            activity.getString(R.string.animation_scale),
            activity.getString(R.string.animation_typewriter),
            activity.getString(R.string.animation_curtain),
            activity.getString(R.string.animation_flip)
        )
        val values = arrayOf("none", "fade_in", "slide_left", "slide_right", "slide_bottom", "scale", "typewriter", "curtain", "flip")
        val currentIndex = values.indexOf(prefs.chatMessageAnimation).takeIf { it >= 0 } ?: 0

        showThemedAlertDialog(
            AlertDialog.Builder(activity)
                .setTitle(R.string.setting_chat_animation)
                .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                    prefs.chatMessageAnimation = values[which]
                    // Live-update the chat animator
                    try {
                        activity.chatUiManager.updateChatMessageAnimation()
                    } catch (_: Exception) { }
                    dialog.dismiss()
                    // Refresh detail sheet
                    detailDialog?.dismiss()
                    showAppearanceSettings()
                }
                .setNegativeButton(R.string.cancel, null)
        )
    }
    
    internal fun checkForUpdates(isSilent: Boolean = false) {
        if (!isSilent) {
            Toast.makeText(activity, R.string.checking_updates, Toast.LENGTH_SHORT).show()
        }

        val channel = prefs.updateChannel

        activity.lifecycleScope.launch {
            val result = try {
                updateRepository.getLatestRelease(channel, forceRefresh = !isSilent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }

            if (activity.isFinishing || activity.isDestroyed) return@launch

            result.onSuccess { release ->
                if (release != null) {
                    val currentVersion = BuildConfig.VERSION_NAME
                    val releaseTag = release.safeTagName
                    val newVersion = UpdateReleaseSelector.normalizeVersion(releaseTag)

                    if (UpdateReleaseSelector.isNewerRelease(currentVersion, releaseTag)) {
                        val friendlyNotes = updateRepository.getFriendlyReleaseNotes(activity, release)
                        if (activity.isFinishing || activity.isDestroyed) return@launch
                        try {
                            showModernUpdateDialog(release, currentVersion, newVersion, friendlyNotes)
                        } catch (uiError: Exception) {
                            android.util.Log.e("SettingsPanelManager", "Failed to render update dialog for $releaseTag", uiError)
                            if (!isSilent) {
                                val errSummary = summarizeUpdateError(uiError)
                                Toast.makeText(
                                    activity,
                                    "${activity.getString(R.string.update_check_failed)} ($errSummary)",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    } else if (!isSilent) {
                        Toast.makeText(activity, R.string.no_updates, Toast.LENGTH_SHORT).show()
                    }
                } else if (!isSilent) {
                    Toast.makeText(activity, R.string.no_updates, Toast.LENGTH_SHORT).show()
                }
            }.onFailure { error ->
                android.util.Log.e(
                    "SettingsPanelManager",
                    "Update check failed (channel=$channel, silent=$isSilent)",
                    error
                )
                if (!isSilent) {
                    val errSummary = summarizeUpdateError(error)
                    Toast.makeText(
                        activity,
                        "${activity.getString(R.string.update_check_failed)} ($errSummary)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun summarizeUpdateError(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        return if (raw.isNotEmpty()) {
            if (raw.length > 90) raw.take(87) + "..." else raw
        } else {
            error.javaClass.simpleName
        }
    }

    private fun showModernUpdateDialog(
        release: dev.xacnio.kciktv.shared.data.model.GithubRelease,
        currentVersion: String,
        newVersion: String,
        friendlyNotes: String = release.safeBody
    ) {
        activeUpdateJob?.cancel()
        activeUpdateJob = null
        activeUpdateDialog?.dismiss()

        val palette = ThemeEngine.resolve(activity, prefs)
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_update, null)
        ThemeEngine.applyToViewTree(dialogView, palette)

        val dialog = AlertDialog.Builder(activity, R.style.TransparentAlertDialog)
            .setView(dialogView)
            .setCancelable(true)
            .create()
        activeUpdateDialog = dialog
        dialog.setOnDismissListener {
            activeUpdateJob?.cancel()
            activeUpdateJob = null
            if (activeUpdateDialog === dialog) {
                activeUpdateDialog = null
            }
        }

        // Setup views
        val titleView = dialogView.findViewById<TextView>(R.id.updateTitle)
        val versionView = dialogView.findViewById<TextView>(R.id.updateVersion)
        val whatsNewHeader = dialogView.findViewById<TextView>(R.id.whatsNewHeader)
        val changelogView = dialogView.findViewById<TextView>(R.id.updateChangelog)
        val btnLater = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUpdateLater)
        val btnUpdateNow = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUpdateNow)
        val progressSection = dialogView.findViewById<LinearLayout>(R.id.progressSection)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.updateProgressBar)
        val progressPercent = dialogView.findViewById<TextView>(R.id.progressPercent)
        val downloadSize = dialogView.findViewById<TextView>(R.id.downloadSize)
        val downloadSpeed = dialogView.findViewById<TextView>(R.id.downloadSpeed)

        whatsNewHeader?.setTextColor(palette.accent)
        progressPercent?.setTextColor(palette.accent)
        progressBar?.progressTintList = ColorStateList.valueOf(palette.accent)
        progressBar?.progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
        btnUpdateNow?.backgroundTintList = ColorStateList.valueOf(palette.accent)
        btnUpdateNow?.setTextColor(palette.onAccent)
        btnUpdateNow?.iconTint = ColorStateList.valueOf(palette.onAccent)

        // Set content
        titleView.text = activity.getString(R.string.update_available_title)
        versionView.text = activity.getString(R.string.update_version_format, currentVersion, newVersion)

        // Parse and format user-friendly changelog (falling back to GitHub release body)
        val formattedChangelog = WhatsNewParser.formatForDialogSpanned(
            markdown = friendlyNotes,
            headingColor = palette.accent,
            boldColor = palette.textPrimary
        )
        if (formattedChangelog.isNotEmpty()) {
            changelogView.text = formattedChangelog
        } else {
            changelogView.text = activity.getString(R.string.update_available_msg, newVersion)
        }
        dev.xacnio.kciktv.mobile.util.DialogUtils.setupClickableLinks(changelogView)

        // Button actions
        btnLater.setOnClickListener {
            dialog.dismiss()
        }

        var isDownloading = false

        fun setButtonsEnabled(enabled: Boolean) {
            isDownloading = !enabled
            btnUpdateNow.isEnabled = enabled
            btnLater.isEnabled = enabled
            val alpha = if (enabled) 1.0f else 0.5f
            btnUpdateNow.alpha = alpha
            btnLater.alpha = alpha
        }

        btnUpdateNow.setOnClickListener {
            if (isDownloading) return@setOnClickListener

            val asset = release.safeAssets.firstOrNull {
                it.safeName.endsWith(".apk", ignoreCase = true) && it.safeDownloadUrl.isNotBlank()
            }
            if (asset == null) {
                Toast.makeText(activity, activity.getString(R.string.apk_not_found), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setButtonsEnabled(false)
            progressSection.visibility = View.VISIBLE
            progressBar.progress = 0
            progressPercent.text = "0%"
            downloadSize.text = ""
            downloadSpeed.text = ""

            downloadAndInstallApk(asset.safeDownloadUrl, asset.size) { progress, downloadedBytes, totalBytes, speed ->
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    when {
                        progress >= 0 -> {
                            progressBar.progress = progress
                            progressPercent.text = "$progress%"
                            downloadSize.text = if (totalBytes > 0) {
                                "${formatFileSize(downloadedBytes)} / ${formatFileSize(totalBytes)}"
                            } else {
                                formatFileSize(downloadedBytes)
                            }
                            if (speed > 0) {
                                downloadSpeed.text = "${formatFileSize(speed.toLong())}/s"
                            }
                            if (progress >= 100) {
                                setButtonsEnabled(true)
                            }
                        }
                        progress == -1 -> {
                            // Keep dialog open and re-enable buttons so user can retry immediately
                            setButtonsEnabled(true)
                            progressSection.visibility = View.GONE
                        }
                    }
                }
            }
        }

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun downloadAndInstallApk(
        url: String,
        totalSize: Long,
        onProgress: (progress: Int, downloadedBytes: Long, totalBytes: Long, speed: Float) -> Unit
    ) {
        activeUpdateJob?.cancel()
        activeUpdateJob = activity.lifecycleScope.launch(Dispatchers.IO) {
            val otaDir = File(activity.cacheDir, "ota").apply { mkdirs() }
            val partFile = File(otaDir, "update.apk.part")
            val apkFile = File(otaDir, "update.apk")
            try {
                if (partFile.exists()) {
                    partFile.delete()
                }

                val downloadUrl = url.toHttpUrlOrNull()?.takeIf(::isTrustedOtaDownloadUrl)
                    ?: throw IOException("Untrusted APK download URL")
                val request = Request.Builder().url(downloadUrl).build()
                RetrofitClient.githubHttpClient.newCall(request).execute().use { response ->
                    val redirects = generateSequence(response) { it.priorResponse }
                    if (redirects.any { !isTrustedOtaDownloadUrl(it.request.url) }) {
                        throw IOException("Untrusted APK download redirect")
                    }
                    val body = response.body
                    if (!response.isSuccessful || body == null) {
                        throw IOException("HTTP ${response.code}")
                    }

                    val responseLength = body.contentLength()
                    val expectedLength = if (responseLength > 0L) responseLength else totalSize
                    var totalBytesRead = 0L
                    var lastProgressTime = System.currentTimeMillis()
                    var lastBytesRead = 0L
                    var currentSpeed = 0f

                    body.byteStream().use { inputStream ->
                        FileOutputStream(partFile).use { outputStream ->
                            val buffer = ByteArray(16 * 1024)
                            var bytesRead: Int
                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                currentCoroutineContext().ensureActive()
                                outputStream.write(buffer, 0, bytesRead)
                                totalBytesRead += bytesRead

                                val currentTime = System.currentTimeMillis()
                                val elapsedTime = currentTime - lastProgressTime
                                if (elapsedTime >= 500) {
                                    val bytesInInterval = totalBytesRead - lastBytesRead
                                    currentSpeed = (bytesInInterval * 1000f) / elapsedTime
                                    lastProgressTime = currentTime
                                    lastBytesRead = totalBytesRead

                                    if (expectedLength > 0L) {
                                        val progress = ((totalBytesRead * 100L) / expectedLength).toInt().coerceIn(0, 99)
                                        onProgress(progress, totalBytesRead, expectedLength, currentSpeed)
                                    } else {
                                        onProgress(0, totalBytesRead, 0L, currentSpeed)
                                    }
                                }
                            }
                            outputStream.flush()
                        }
                    }

                    if (totalBytesRead <= 4L) {
                        throw IOException("Downloaded APK is empty")
                    }
                    if (expectedLength > 0L && totalBytesRead != expectedLength) {
                        throw IOException("Incomplete APK ($totalBytesRead / $expectedLength bytes)")
                    }
                    if (!hasZipMagicHeader(partFile)) {
                        throw IOException("Downloaded file is not a valid APK archive")
                    }
                    validateDownloadedApk(partFile)

                    if (apkFile.exists() && !apkFile.delete()) {
                        android.util.Log.w("SettingsPanelManager", "Failed to delete previous update.apk before replace")
                    }
                    if (!partFile.renameTo(apkFile)) {
                        partFile.copyTo(apkFile, overwrite = true)
                        partFile.delete()
                    }

                    val finalTotal = if (expectedLength > 0L) expectedLength else totalBytesRead
                    withContext(Dispatchers.Main) {
                        onProgress(100, totalBytesRead, finalTotal, currentSpeed)
                        installApk(apkFile)
                    }
                }
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                apkFile.delete()
                android.util.Log.e("SettingsPanelManager", "APK download failed from $url", e)
                withContext(Dispatchers.Main) {
                    val summary = summarizeUpdateError(e)
                    Toast.makeText(
                        activity,
                        "${activity.getString(R.string.download_failed)}: $summary",
                        Toast.LENGTH_LONG
                    ).show()
                    onProgress(-1, 0, 0, 0f)
                }
            }
        }
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return try {
            val header = ByteArray(4)
            val read = FileInputStream(file).use { it.read(header) }
            read == 4 &&
                header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        } catch (_: Exception) {
            false
        }
    }

    private fun validateDownloadedApk(file: File) {
        val pm = activity.packageManager
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                file.absolutePath,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        } ?: throw IOException("Corrupted APK archive")

        if (archiveInfo.packageName != activity.packageName) {
            throw IOException("APK package mismatch (${archiveInfo.packageName})")
        }

        val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                activity.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(activity.packageName, 0)
        }
        val archiveCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(archiveInfo)
        val currentCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(currentInfo)
        if (archiveCode < currentCode) {
            throw IOException("APK version downgrade blocked ($archiveCode < $currentCode)")
        }
    }

    internal fun resumePendingApkInstallIfAllowed() {
        val pendingFile = pendingInstallApkFile ?: return
        if (!pendingFile.exists() || pendingFile.length() <= 4L) {
            pendingInstallApkFile = null
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            activity.packageManager.canRequestPackageInstalls()
        ) {
            pendingInstallApkFile = null
            installApk(pendingFile)
        }
    }

    private fun installApk(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            pendingInstallApkFile = file
            try {
                val settingsIntent = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(settingsIntent)
                return
            } catch (e: Exception) {
                android.util.Log.w("SettingsPanelManager", "Package-scoped unknown sources settings failed, trying generic", e)
                try {
                    activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
                    return
                } catch (fallbackError: Exception) {
                    android.util.Log.e("SettingsPanelManager", "Unable to open unknown app sources settings", fallbackError)
                }
            }
        }

        pendingInstallApkFile = null
        try {
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("SettingsPanelManager", "Failed to launch package installer for ${file.absolutePath}", e)
            Toast.makeText(
                activity,
                "${activity.getString(R.string.download_failed)}: ${summarizeUpdateError(e)}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    
    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024f)
            bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024f * 1024f))
            else -> String.format("%.2f GB", bytes / (1024f * 1024f * 1024f))
        }
    }
}

internal fun isTrustedOtaDownloadUrl(url: HttpUrl): Boolean =
    url.isHttps && (
        isHostOrSubdomain(url.host, "github.com") || isHostOrSubdomain(url.host, "githubusercontent.com")
    )
