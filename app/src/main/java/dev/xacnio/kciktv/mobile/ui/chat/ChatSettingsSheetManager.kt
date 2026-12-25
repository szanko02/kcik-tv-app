/**
 * File: ChatSettingsSheetManager.kt
 *
 * Description: Controls the Chat Settings panel, allowing users to customize their chat experience.
 * It manages preferences for message sizing, timestamp display, and animation styles,
 * and provides an interface for users to customize their profile identity and badges for the channel.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.chat

import dev.xacnio.kciktv.shared.ui.chat.ChatBlacklistPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatFlushPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatNoiseFilterPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatRulesManager
import dev.xacnio.kciktv.shared.data.model.ChannelItem

import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.mobile.ui.player.ChatOverlayStyleUtils
import dev.xacnio.kciktv.mobile.ui.player.LandscapeChatMode
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChatIdentityBadge
import dev.xacnio.kciktv.shared.data.model.UserLevelData
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.adapter.ChatSizingMath
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

import kotlinx.coroutines.CoroutineScope
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ChatSettingsSheetManager(
    private val activity: MobilePlayerActivity,
    private val prefs: AppPreferences,
    private val chatRulesManager: ChatRulesManager,
    private val chatUiManager: ChatUiManager,
    private val chatStateManager: ChatStateManager,
    private val repository: ChannelRepository,
    private val lifecycleScope: CoroutineScope
) {
    // Profile Identity State
    private var profileSelectedBadges = mutableListOf<String>()
    private var profileSelectedBadgesV2 = mutableListOf<String>()
    private var availableBadgesV2 = mutableListOf<dev.xacnio.kciktv.shared.data.model.ChatIdentityBadgeV2>()
    private var profileSelectedColor: String = "#53fc18"
    internal var hasProfileChanges: Boolean = false
    private var currentIdentityChannelId: Long = 0L
    private var availableProfileBadges = mutableListOf<ChatIdentityBadge>()
    private var isProfileIdentityLoaded = false

    private val profileColors = ChatIdentityManager.PROFILE_COLORS

    private var currentTextSize: Float = 14f
    private var currentEmoteScale: Float = 1.0f
    private var showTimestamps = false
    private var showSeconds = false

    private var currentPanelView: View? = null
    private var scrimView: View? = null
    private var pendingRulesChannel: ChannelItem? = null
    private var isTrackingSideChatWidth: Boolean = false
    private var isTrackingEdgeMargin: Boolean = false
    private var isMountedOnPlayerScreen: Boolean = false
    private var isSyncingControls: Boolean = false
    private var syncCurrentPanelControls: (() -> Unit)? = null
    private var renderBatteryRefreshChipsAction: (() -> Unit)? = null
    private var renderAppearanceRefreshChipsAction: (() -> Unit)? = null
    private var renderBatteryFpsChipsAction: (() -> Unit)? = null
    private var renderLandscapeChatModeAction: (() -> Unit)? = null
    private var currentPage: Int = PAGE_ROOT
    private var navigateBackAction: (() -> Boolean)? = null

    private companion object {
        const val PAGE_ROOT = 0
        const val PAGE_PROFILE = 1
        const val PAGE_CHAT_SETTINGS = 2
        const val PAGE_HIGHLIGHTS = 3
        const val PAGE_ANIMATIONS = 4
        const val PAGE_BATTERY = 5
    }

    fun isPanelShowing(): Boolean = currentPanelView != null

    fun handleBackPress(): Boolean {
        if (currentPanelView == null) return false
        val handled = navigateBackAction?.invoke() ?: false
        if (!handled) {
            dismissPanel()
        }
        return true
    }

    fun dismissPanel() {
        isTrackingSideChatWidth = false
        isTrackingEdgeMargin = false
        activity.fullscreenToggleManager.clearSideChatWidthPreview()
        val view = currentPanelView ?: return
        currentPanelView = null
        currentPage = PAGE_ROOT
        navigateBackAction = null
        syncCurrentPanelControls = null
        renderBatteryRefreshChipsAction = null
        renderAppearanceRefreshChipsAction = null
        renderBatteryFpsChipsAction = null
        renderLandscapeChatModeAction = null
        isMountedOnPlayerScreen = false
        if (hasProfileChanges) saveProfileIdentity()
        scrimView?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        scrimView = null
        view.animate().alpha(0f).setDuration(150).withEndAction {
            (view.parent as? android.view.ViewGroup)?.removeView(view)
        }.start()
        pendingRulesChannel?.let { channel ->
            chatRulesManager.forceShowRules(channel)
            pendingRulesChannel = null
        }
    }

    internal fun resetChatSettingsAndApplyLive() {
        prefs.resetChatSettingsToDefaults()

        // Apply to ChatAdapter immediately
        chatUiManager.chatAdapter.setChatTextSize(prefs.chatTextSize)
        chatUiManager.chatAdapter.setChatEmoteSize(prefs.chatEmoteSize)
        chatUiManager.chatAdapter.setChatMessageScale(prefs.chatMessageScale)
        chatUiManager.chatAdapter.setChatMessageSpacing(prefs.chatMessageSpacingDp)
        chatUiManager.applyChatHorizontalPadding(prefs.chatHorizontalPaddingDp)
        chatUiManager.chatAdapter.setShowTimestamps(prefs.chatShowTimestamps)
        chatUiManager.chatAdapter.setShowSeconds(prefs.chatShowSeconds)
        chatUiManager.chatAdapter.alternatingRowBackgroundEnabled = prefs.chatAlternatingRowsEnabled
        chatUiManager.chatAdapter.coloredMeEnabled = prefs.chatColoredMeEnabled
        chatUiManager.refreshBlacklistCache()
        chatUiManager.chatAdapter.setAnimationType(prefs.chatMessageAnimation)
        chatUiManager.chatAdapter.setHighlightSettings(
            prefs.highlightOwnMessages,
            prefs.highlightMentions,
            prefs.highlightMods,
            prefs.highlightVips,
            prefs.highlightOg,
            prefs.chatUseNameColorForHighlight,
            prefs.highlightFillBackground,
            ChatNoiseFilterPolicy.parseHighlightWords(prefs.chatHighlightWords)
        )

        // Apply to ChatUiManager (animation + flush interval)
        chatUiManager.updateChatMessageAnimation()
        chatUiManager.stopFlushing()
        chatUiManager.startFlushing()

        // Apply to FullscreenToggleManager (width, transparent overlay, opacity, edge offset)
        activity.fullscreenToggleManager.clearSideChatWidthPreview()
        activity.fullscreenToggleManager.applyChatDefaultsReset()

        // Apply to Overlay & Emote managers
        activity.overlayManager.updatePinnedGiftsUI()
        activity.emoteComboManager.clear()
        activity.floatingEmoteManager.clear()
        activity.quickEmoteBarManager.applyBarSize(prefs.quickEmoteBarScale)
        activity.quickEmoteBarManager.setBarEnabled(prefs.quickEmoteBarEnabled)

        // Sync open ChatSettings controls if currently visible
        syncCurrentPanelControls?.invoke()

        android.widget.Toast.makeText(
            activity,
            R.string.chat_reset_defaults_toast,
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    @SuppressLint("InflateParams")
    internal fun showChatSettingsSheet(startOnProfile: Boolean = false) {
        if (currentPanelView != null) return
        activity.videoSettingsDialogManager.dismissPanelImmediate()

        val view = activity.layoutInflater.inflate(R.layout.bottom_sheet_chat_settings, null)
        currentPanelView = view

        // Header views
        val panelBackButton = view.findViewById<ImageButton>(R.id.panelBackButton)
        val panelBackSpacer = view.findViewById<View>(R.id.panelBackSpacer)
        val panelTitleText = view.findViewById<TextView>(R.id.panelTitleText)
        val btnDismiss = view.findViewById<View>(R.id.btnDismissSettings)

        // Sub-page containers
        val rootMenu = view.findViewById<View>(R.id.chatSettingsRootMenu)
        val profileView = view.findViewById<View>(R.id.profileViewContainer)
        val chatSettingsView = view.findViewById<View>(R.id.chatSettingsViewContainer)
        val mainScrollView = view.findViewById<View>(R.id.mainSettingsScrollView)
        val highlightContainer = view.findViewById<View>(R.id.highlightSettingsScrollView)
        val animContainer = view.findViewById<View>(R.id.animationSettingsContainer)
        val batteryContainer = view.findViewById<View>(R.id.batterySettingsContainer)

        // Sync prefs
        currentTextSize = prefs.chatTextSize
        currentEmoteScale = prefs.chatEmoteSize
        showTimestamps = prefs.chatShowTimestamps
        showSeconds = prefs.chatShowSeconds

        hasProfileChanges = false
        isProfileIdentityLoaded = false
        availableProfileBadges.clear()
        availableBadgesV2.clear()
        profileSelectedBadgesV2.clear()

        currentPage = PAGE_ROOT

        fun updateHeader(titleRes: Int, showBack: Boolean) {
            panelTitleText.text = activity.getString(titleRes)
            panelBackButton.visibility = if (showBack) View.VISIBLE else View.GONE
            panelBackSpacer.visibility = if (showBack) View.GONE else View.VISIBLE
        }

        fun navigate(page: Int) {
            if (page != PAGE_CHAT_SETTINGS) {
                isTrackingSideChatWidth = false
                isTrackingEdgeMargin = false
                activity.fullscreenToggleManager.clearSideChatWidthPreview()
            }
            currentPage = page
            val targetHeight = when (page) {
                PAGE_ROOT    -> computePanelHeight()
                PAGE_PROFILE -> getSubPageHeight(0.88f)
                PAGE_BATTERY -> getSubPageHeight(0.92f)
                else         -> getSubPageHeight()
            }
            animatePanelToHeight(targetHeight)
            when (page) {
                PAGE_ROOT -> {
                    rootMenu.visibility = View.VISIBLE
                    profileView.visibility = View.GONE
                    chatSettingsView.visibility = View.GONE
                    updateHeader(R.string.chat_settings_title, false)
                }
                PAGE_PROFILE -> {
                    rootMenu.visibility = View.GONE
                    profileView.visibility = View.VISIBLE
                    chatSettingsView.visibility = View.GONE
                    updateHeader(R.string.chat_identity_title, true)
                }
                PAGE_CHAT_SETTINGS -> {
                    rootMenu.visibility = View.GONE
                    profileView.visibility = View.GONE
                    chatSettingsView.visibility = View.VISIBLE
                    mainScrollView.visibility = View.VISIBLE
                    highlightContainer.visibility = View.GONE
                    animContainer.visibility = View.GONE
                    batteryContainer.visibility = View.GONE
                    updateHeader(R.string.chat_appearance_title, true)
                }
                PAGE_HIGHLIGHTS -> {
                    mainScrollView.visibility = View.GONE
                    highlightContainer.visibility = View.VISIBLE
                    animContainer.visibility = View.GONE
                    batteryContainer.visibility = View.GONE
                    updateHeader(R.string.chat_setting_highlights, true)
                }
                PAGE_ANIMATIONS -> {
                    mainScrollView.visibility = View.GONE
                    highlightContainer.visibility = View.GONE
                    animContainer.visibility = View.VISIBLE
                    batteryContainer.visibility = View.GONE
                    updateHeader(R.string.setting_chat_animation, true)
                    setupAnimationSettings(view)
                }
                PAGE_BATTERY -> {
                    // Reached directly from the root menu, so toggle the outer containers too.
                    rootMenu.visibility = View.GONE
                    profileView.visibility = View.GONE
                    chatSettingsView.visibility = View.VISIBLE
                    mainScrollView.visibility = View.GONE
                    highlightContainer.visibility = View.GONE
                    animContainer.visibility = View.GONE
                    batteryContainer.visibility = View.VISIBLE
                    updateHeader(R.string.battery_saver_settings, true)
                    setupBatterySettings(view)
                }
            }
        }

        navigateBackAction = {
            when (currentPage) {
                PAGE_PROFILE -> {
                    if (hasProfileChanges) saveProfileIdentity()
                    navigate(PAGE_ROOT)
                    true
                }
                PAGE_CHAT_SETTINGS, PAGE_BATTERY -> {
                    navigate(PAGE_ROOT)
                    true
                }
                PAGE_HIGHLIGHTS, PAGE_ANIMATIONS -> {
                    navigate(PAGE_CHAT_SETTINGS)
                    true
                }
                else -> {
                    dismissPanel()
                    true
                }
            }
        }

        panelBackButton.setOnClickListener { handleBackPress() }

        btnDismiss.setOnClickListener { dismissPanel() }

        // Root menu navigation
        val btnProfile = view.findViewById<View>(R.id.btnMenuProfile)
        val menuProfileAvatar = view.findViewById<android.widget.ImageView>(R.id.menuProfileAvatar)
        val menuProfileIconFallback = view.findViewById<View>(R.id.menuProfileIconFallback)

        if (!prefs.isLoggedIn) {
            btnProfile.isEnabled = false
            btnProfile.alpha = 0.4f
        } else {
            btnProfile.isEnabled = true
            btnProfile.alpha = 1.0f
            btnProfile.setOnClickListener { navigate(PAGE_PROFILE) }

            // Load profile avatar in the row icon
            val picUrl = if (prefs.profilePic.isNullOrEmpty()) {
                val hash = (prefs.username ?: "").hashCode()
                val index = (if (hash < 0) -hash else hash) % 6 + 1
                "https://kick.com/img/default-profile-pictures/default-avatar-$index.webp"
            } else prefs.profilePic

            Glide.with(activity)
                .load(picUrl)
                .circleCrop()
                .placeholder(R.drawable.default_avatar)
                .into(menuProfileAvatar)

            menuProfileAvatar.visibility = View.VISIBLE
            menuProfileIconFallback.visibility = View.GONE
        }

        // Switch Account shortcut — only visible when 2+ accounts are saved
        val btnSwitchAccount = view.findViewById<View>(R.id.btnMenuSwitchAccount)
        if (prefs.isLoggedIn && prefs.getAccounts().size > 1) {
            btnSwitchAccount.visibility = View.VISIBLE
            btnSwitchAccount.setOnClickListener {
                dismissPanel()
                dev.xacnio.kciktv.mobile.ui.sheet.AccountSwitcherSheetManager(activity).show()
            }
        } else {
            btnSwitchAccount.visibility = View.GONE
        }

        view.findViewById<View>(R.id.btnMenuChatSettings).setOnClickListener {
            navigate(PAGE_CHAT_SETTINGS)
        }

        view.findViewById<View>(R.id.btnMenuChatRules).setOnClickListener {
            pendingRulesChannel = activity.currentChannel
            dismissPanel()
        }

        setupProfileSettings(view)

        // --- Theme color ---
        val palette = ThemeEngine.resolve(activity, prefs)
        val themeColorStateList = ThemeEngine.makeSwitchTrackTint(palette)
        val thumbColorStateList = ThemeEngine.makeSwitchThumbTint(palette)

        val switchTimestamps = view.findViewById<SwitchCompat>(R.id.switchTimestamps)
        val switchSeconds = view.findViewById<SwitchCompat>(R.id.switchSeconds)
        val containerSeconds = view.findViewById<View>(R.id.containerSeconds)
        val textSeconds = view.findViewById<TextView>(R.id.textSeconds)
        val seekBarMessageSize = view.findViewById<SeekBar>(R.id.seekBarMessageSize)
        val textValueMessageSize = view.findViewById<TextView>(R.id.textValueMessageSize)
        val seekBarEmoteSize = view.findViewById<SeekBar>(R.id.seekBarEmoteSize)
        val textValueEmoteSize = view.findViewById<TextView>(R.id.textValueEmoteSize)
        val seekBarMessageScale = view.findViewById<SeekBar>(R.id.seekBarMessageScale)
        val textValueMessageScale = view.findViewById<TextView>(R.id.textValueMessageScale)
        val seekBarMessageSpacing = view.findViewById<SeekBar>(R.id.seekBarMessageSpacing)
        val textValueMessageSpacing = view.findViewById<TextView>(R.id.textValueMessageSpacing)
        val seekBarChatHorizontalPadding = view.findViewById<SeekBar>(R.id.seekBarChatHorizontalPadding)
        val textValueChatHorizontalPadding = view.findViewById<TextView>(R.id.textValueChatHorizontalPadding)
        val switchQuickEmoteBar = view.findViewById<SwitchCompat>(R.id.switchQuickEmoteBar)
        val layoutQuickEmoteBarSize = view.findViewById<View>(R.id.layoutQuickEmoteBarSize)
        val seekBarQuickEmoteBarSize = view.findViewById<SeekBar>(R.id.seekBarQuickEmoteBarSize)
        val textValueQuickEmoteBarSize = view.findViewById<TextView>(R.id.textValueQuickEmoteBarSize)
        val seekBarSideChatWidth = view.findViewById<SeekBar>(R.id.seekBarSideChatWidth)
        val textValueSideChatWidth = view.findViewById<TextView>(R.id.textValueSideChatWidth)
        val textLandscapeChatModeDesc = view.findViewById<TextView>(R.id.textLandscapeChatModeDesc)
        val btnLandscapeChatSideBySide = view.findViewById<LinearLayout>(R.id.btnLandscapeChatSideBySide)
        val iconLandscapeChatSideBySide = view.findViewById<ImageView>(R.id.iconLandscapeChatSideBySide)
        val labelLandscapeChatSideBySide = view.findViewById<TextView>(R.id.labelLandscapeChatSideBySide)
        val btnLandscapeChatOverlay = view.findViewById<LinearLayout>(R.id.btnLandscapeChatOverlay)
        val iconLandscapeChatOverlay = view.findViewById<ImageView>(R.id.iconLandscapeChatOverlay)
        val labelLandscapeChatOverlay = view.findViewById<TextView>(R.id.labelLandscapeChatOverlay)
        val layoutChatOverlayOpacity = view.findViewById<View>(R.id.layoutChatOverlayOpacity)
        val seekBarChatOverlayOpacity = view.findViewById<SeekBar>(R.id.seekBarChatOverlayOpacity)
        val textValueChatOverlayOpacity = view.findViewById<TextView>(R.id.textValueChatOverlayOpacity)
        val layoutChatOverlayEdgeMargin = view.findViewById<View>(R.id.layoutChatOverlayEdgeMargin)
        val seekBarChatOverlayEdgeMargin = view.findViewById<SeekBar>(R.id.seekBarChatOverlayEdgeMargin)
        val textValueChatOverlayEdgeMargin = view.findViewById<TextView>(R.id.textValueChatOverlayEdgeMargin)
        val switchPinnedGifts = view.findViewById<SwitchCompat>(R.id.switchPinnedGifts)
        val switchEmoteCombo = view.findViewById<SwitchCompat>(R.id.switchEmoteCombo)
        val switchFloatingEmotes = view.findViewById<SwitchCompat>(R.id.switchFloatingEmotes)
        val switchChatPinchResize = view.findViewById<SwitchCompat>(R.id.switchChatPinchResize)
        val switchSideChatHandle = view.findViewById<SwitchCompat>(R.id.switchSideChatHandle)
        val switchAlternatingRows = view.findViewById<SwitchCompat>(R.id.switchAlternatingRows)
        val switchColoredMe = view.findViewById<SwitchCompat>(R.id.switchColoredMe)
        val textChatBlacklistWordsValue = view.findViewById<TextView>(R.id.textChatBlacklistWordsValue)
        val textChatBlacklistUsersValue = view.findViewById<TextView>(R.id.textChatBlacklistUsersValue)
        val switchChatHideBots = view.findViewById<SwitchCompat>(R.id.switchChatHideBots)
        val switchChatHideSubNotices = view.findViewById<SwitchCompat>(R.id.switchChatHideSubNotices)
        val switchChatHideRedemptions = view.findViewById<SwitchCompat>(R.id.switchChatHideRedemptions)
        val switchChatHideServiceMessages = view.findViewById<SwitchCompat>(R.id.switchChatHideServiceMessages)
        val switchChatNoLinkDisclaimer = view.findViewById<SwitchCompat>(R.id.switchChatNoLinkDisclaimer)
        val switchChatLinkPip = view.findViewById<SwitchCompat>(R.id.switchChatLinkPip)
        val switchChatNoCopyToast = view.findViewById<SwitchCompat>(R.id.switchChatNoCopyToast)
        val textChatHighlightWordsValue = view.findViewById<TextView>(R.id.textChatHighlightWordsValue)
        val chatAppearanceRefreshOptions = view.findViewById<LinearLayout>(R.id.chatAppearanceRefreshOptions)
        val btnResetChatDefaults = view.findViewById<View>(R.id.btnResetChatDefaults)

        listOf(
            switchTimestamps,
            switchSeconds,
            switchQuickEmoteBar,
            switchPinnedGifts,
            switchEmoteCombo,
            switchFloatingEmotes,
            switchChatPinchResize,
            switchSideChatHandle,
            switchAlternatingRows,
            switchColoredMe,
            switchChatHideBots,
            switchChatHideSubNotices,
            switchChatHideRedemptions,
            switchChatHideServiceMessages,
            switchChatNoLinkDisclaimer,
            switchChatLinkPip,
            switchChatNoCopyToast
        ).forEach { switch ->
            switch.trackTintList = themeColorStateList
            switch.thumbTintList = thumbColorStateList
        }

        val themeColorStateListSingle = ThemeEngine.makeSeekBarTint(palette)
        val seekBarBgTint = ColorStateList.valueOf(palette.divider)
        listOf(
            seekBarMessageSize,
            seekBarEmoteSize,
            seekBarMessageScale,
            seekBarMessageSpacing,
            seekBarChatHorizontalPadding,
            seekBarQuickEmoteBarSize,
            seekBarSideChatWidth,
            seekBarChatOverlayOpacity,
            seekBarChatOverlayEdgeMargin
        ).forEach { seekBar ->
            seekBar.progressTintList = themeColorStateListSingle
            seekBar.thumbTintList = themeColorStateListSingle
            seekBar.progressBackgroundTintList = seekBarBgTint
        }

        // Message Size Slider (10sp to 30sp)
        val minSize = 10
        seekBarMessageSize.max = 20
        seekBarMessageSize.progress = (currentTextSize - minSize).toInt().coerceIn(0, 20)
        textValueMessageSize.text = "${currentTextSize.toInt()}sp"

        seekBarMessageSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val size = (minSize + progress).toFloat()
                textValueMessageSize.text = "${size.toInt()}sp"
                currentTextSize = size
                if (fromUser) chatUiManager.chatAdapter.setChatTextSize(size)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.chatTextSize = currentTextSize
                chatUiManager.chatAdapter.setChatTextSize(currentTextSize)
            }
        })

        // Emote Size Slider (1.0x to 3.0x)
        seekBarEmoteSize.max = 20
        seekBarEmoteSize.progress = ((currentEmoteScale - 1.0f) * 10f).roundToInt().coerceIn(0, 20)
        textValueEmoteSize.text = String.format("%.1fx", currentEmoteScale)

        seekBarEmoteSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val scale = 1.0f + (progress / 10.0f)
                textValueEmoteSize.text = String.format("%.1fx", scale)
                currentEmoteScale = scale
                if (fromUser) chatUiManager.chatAdapter.setChatEmoteSize(scale)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.chatEmoteSize = currentEmoteScale
                chatUiManager.chatAdapter.setChatEmoteSize(currentEmoteScale)
            }
        })

        // Message Scale Slider (50% to 200%, step 5%)
        var currentMessageScale = ChatSizingMath.clampScale(prefs.chatMessageScale)
        seekBarMessageScale.max = 30
        seekBarMessageScale.progress = ((currentMessageScale - ChatSizingMath.MIN_SCALE) / ChatSizingMath.SCALE_STEP).coerceIn(0, 30)
        textValueMessageScale.text = "${currentMessageScale}%"

        seekBarMessageScale.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val scale = ChatSizingMath.MIN_SCALE + progress * ChatSizingMath.SCALE_STEP
                textValueMessageScale.text = "${scale}%"
                currentMessageScale = scale
                if (fromUser) chatUiManager.chatAdapter.setChatMessageScale(scale)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.chatMessageScale = currentMessageScale
                chatUiManager.chatAdapter.setChatMessageScale(currentMessageScale)
            }
        })

        // Message Spacing Slider (0dp to 16dp)
        var currentMessageSpacing = ChatSizingMath.clampSpacingDp(prefs.chatMessageSpacingDp)
        seekBarMessageSpacing.max = AppPreferences.CHAT_SPACING_MAX
        seekBarMessageSpacing.progress = currentMessageSpacing.coerceIn(0, AppPreferences.CHAT_SPACING_MAX)
        textValueMessageSpacing.text = "${currentMessageSpacing}dp"

        seekBarMessageSpacing.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                textValueMessageSpacing.text = "${progress}dp"
                currentMessageSpacing = progress
                if (fromUser) chatUiManager.chatAdapter.setChatMessageSpacing(progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.chatMessageSpacingDp = currentMessageSpacing
                chatUiManager.chatAdapter.setChatMessageSpacing(currentMessageSpacing)
            }
        })

        // Chat Horizontal Padding Slider (0dp to 24dp)
        var currentHorizontalPadding = ChatSizingMath.clampHorizontalPaddingDp(prefs.chatHorizontalPaddingDp)
        seekBarChatHorizontalPadding.max = AppPreferences.CHAT_HORIZONTAL_PADDING_MAX
        seekBarChatHorizontalPadding.progress = currentHorizontalPadding.coerceIn(0, AppPreferences.CHAT_HORIZONTAL_PADDING_MAX)
        textValueChatHorizontalPadding.text = "${currentHorizontalPadding}dp"

        seekBarChatHorizontalPadding.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val clamped = ChatSizingMath.clampHorizontalPaddingDp(progress)
                textValueChatHorizontalPadding.text = "${clamped}dp"
                currentHorizontalPadding = clamped
                if (fromUser) chatUiManager.applyChatHorizontalPadding(clamped)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.chatHorizontalPaddingDp = currentHorizontalPadding
                chatUiManager.applyChatHorizontalPadding(currentHorizontalPadding)
            }
        })

        // Quick Emote Bar Toggle & Size Slider (50% to 150%, step 5%)
        fun updateQuickEmoteBarControlsEnabledState() {
            val barOn = switchQuickEmoteBar.isChecked
            seekBarQuickEmoteBarSize.isEnabled = barOn
            layoutQuickEmoteBarSize.alpha = if (barOn) 1.0f else 0.45f
        }

        switchQuickEmoteBar.isChecked = prefs.quickEmoteBarEnabled
        switchQuickEmoteBar.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.quickEmoteBarEnabled = isChecked
            updateQuickEmoteBarControlsEnabledState()
            activity.quickEmoteBarManager.setBarEnabled(isChecked)
        }

        val quickEmoteScaleSteps =
            (ChatSizingMath.MAX_QUICK_EMOTE_BAR_SCALE - ChatSizingMath.MIN_QUICK_EMOTE_BAR_SCALE) /
                ChatSizingMath.QUICK_EMOTE_BAR_SCALE_STEP
        var currentQuickEmoteBarScale = ChatSizingMath.clampQuickEmoteBarScale(prefs.quickEmoteBarScale)
        seekBarQuickEmoteBarSize.max = quickEmoteScaleSteps
        seekBarQuickEmoteBarSize.progress =
            ((currentQuickEmoteBarScale - ChatSizingMath.MIN_QUICK_EMOTE_BAR_SCALE) /
                ChatSizingMath.QUICK_EMOTE_BAR_SCALE_STEP).coerceIn(0, quickEmoteScaleSteps)
        textValueQuickEmoteBarSize.text = "${currentQuickEmoteBarScale}%"

        seekBarQuickEmoteBarSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val scale = ChatSizingMath.clampQuickEmoteBarScale(
                    ChatSizingMath.MIN_QUICK_EMOTE_BAR_SCALE +
                        progress * ChatSizingMath.QUICK_EMOTE_BAR_SCALE_STEP
                )
                textValueQuickEmoteBarSize.text = "${scale}%"
                currentQuickEmoteBarScale = scale
                if (fromUser) activity.quickEmoteBarManager.applyBarSize(scale)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                prefs.quickEmoteBarScale = currentQuickEmoteBarScale
                activity.quickEmoteBarManager.applyBarSize(currentQuickEmoteBarScale)
            }
        })
        updateQuickEmoteBarControlsEnabledState()

        // Side Chat Width Slider (15% to 70%)
        isTrackingSideChatWidth = false
        var currentSideChatWidth = prefs.sideChatWidthPercent.coerceIn(
            AppPreferences.SIDE_CHAT_WIDTH_MIN,
            AppPreferences.SIDE_CHAT_WIDTH_MAX
        )
        seekBarSideChatWidth.max = 55
        seekBarSideChatWidth.progress = (currentSideChatWidth - AppPreferences.SIDE_CHAT_WIDTH_MIN).coerceIn(0, 55)
        textValueSideChatWidth.text = "${currentSideChatWidth}%"

        seekBarSideChatWidth.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val pct = AppPreferences.SIDE_CHAT_WIDTH_MIN + progress
                textValueSideChatWidth.text = "${pct}%"
                currentSideChatWidth = pct
                if (fromUser) {
                    if (isTrackingSideChatWidth) {
                        activity.fullscreenToggleManager.previewSideChatWidthPercent(pct)
                    } else {
                        activity.fullscreenToggleManager.applySideChatWidthPercent(pct, persist = true)
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                isTrackingSideChatWidth = true
                activity.fullscreenToggleManager.previewSideChatWidthPercent(currentSideChatWidth)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                isTrackingSideChatWidth = false
                activity.fullscreenToggleManager.clearSideChatWidthPreview()
                activity.fullscreenToggleManager.applySideChatWidthPercent(currentSideChatWidth, persist = true)
            }
        })

        fun updateOverlayControlsEnabledState() {
            val transparentOn = prefs.transparentChatOverlayEnabled
            val isTheatre = activity.fullscreenToggleManager.isTheatreMode
            val opacityActive = transparentOn || isTheatre
            seekBarChatOverlayOpacity.isEnabled = opacityActive
            layoutChatOverlayOpacity.alpha = if (opacityActive) 1.0f else 0.45f
            seekBarChatOverlayEdgeMargin.isEnabled = transparentOn
            layoutChatOverlayEdgeMargin.alpha = if (transparentOn) 1.0f else 0.45f
        }

        fun renderLandscapeChatModeSelector() {
            val density = activity.resources.displayMetrics.density
            val activePalette = ThemeEngine.resolve(activity, prefs)
            val mode = ChatOverlayStyleUtils.modeFromTransparentOverlay(prefs.transparentChatOverlayEnabled)
            val isSideBySide = mode == LandscapeChatMode.SIDE_BY_SIDE

            textLandscapeChatModeDesc.setText(
                if (isSideBySide) R.string.landscape_chat_mode_side_by_side_desc
                else R.string.landscape_chat_mode_overlay_desc
            )

            fun styleOption(
                container: LinearLayout,
                icon: ImageView,
                label: TextView,
                selected: Boolean
            ) {
                val bgColor = if (selected) activePalette.accent else activePalette.surfaceElevated
                val fgColor = if (selected) activePalette.onAccent else activePalette.textSecondary
                val stroke = if (selected) null else activePalette.divider
                container.background = makeChipBg(
                    density = density,
                    fillColor = bgColor,
                    strokeColor = stroke,
                    palette = activePalette
                )
                label.setTextColor(fgColor)
                icon.imageTintList = ColorStateList.valueOf(fgColor)
                container.isSelected = selected
            }

            styleOption(
                btnLandscapeChatSideBySide,
                iconLandscapeChatSideBySide,
                labelLandscapeChatSideBySide,
                selected = isSideBySide
            )
            styleOption(
                btnLandscapeChatOverlay,
                iconLandscapeChatOverlay,
                labelLandscapeChatOverlay,
                selected = !isSideBySide
            )
        }

        fun applyLandscapeChatModeSelection(targetMode: LandscapeChatMode) {
            if (isSyncingControls) return
            val targetOverlay = ChatOverlayStyleUtils.isTransparentOverlay(targetMode)
            if (prefs.transparentChatOverlayEnabled == targetOverlay) return
            prefs.transparentChatOverlayEnabled = targetOverlay
            renderLandscapeChatModeSelector()
            updateOverlayControlsEnabledState()
            activity.fullscreenToggleManager.onTransparentChatOverlaySettingChanged()
        }

        renderLandscapeChatModeAction = ::renderLandscapeChatModeSelector
        btnLandscapeChatSideBySide.setOnClickListener {
            applyLandscapeChatModeSelection(LandscapeChatMode.SIDE_BY_SIDE)
        }
        btnLandscapeChatOverlay.setOnClickListener {
            applyLandscapeChatModeSelection(LandscapeChatMode.OVERLAY)
        }
        renderLandscapeChatModeSelector()

        // Overlay Background Opacity Slider (0% to 100%)
        val initialOverlayOpacity = prefs.chatOverlayOpacityPercent.coerceIn(
            AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
            AppPreferences.CHAT_OVERLAY_OPACITY_MAX
        )
        seekBarChatOverlayOpacity.max = AppPreferences.CHAT_OVERLAY_OPACITY_MAX
        seekBarChatOverlayOpacity.progress = initialOverlayOpacity
        textValueChatOverlayOpacity.text = "${initialOverlayOpacity}%"

        seekBarChatOverlayOpacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val clamped = progress.coerceIn(
                    AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
                    AppPreferences.CHAT_OVERLAY_OPACITY_MAX
                )
                textValueChatOverlayOpacity.text = "${clamped}%"
                if (fromUser) {
                    activity.fullscreenToggleManager.applyChatOverlayAppearance(clamped)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                val finalOpacity = (seekBar?.progress ?: prefs.chatOverlayOpacityPercent).coerceIn(
                    AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
                    AppPreferences.CHAT_OVERLAY_OPACITY_MAX
                )
                prefs.chatOverlayOpacityPercent = finalOpacity
                activity.fullscreenToggleManager.applyChatOverlayAppearance()
            }
        })

        // Chat Edge Offset Slider (0% to 30%)
        isTrackingEdgeMargin = false
        var currentEdgeMargin = prefs.chatOverlayEdgeMarginPercent.coerceIn(
            AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MIN,
            AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
        )
        seekBarChatOverlayEdgeMargin.max = AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
        seekBarChatOverlayEdgeMargin.progress = currentEdgeMargin
        textValueChatOverlayEdgeMargin.text = "${currentEdgeMargin}%"

        seekBarChatOverlayEdgeMargin.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (isSyncingControls) return
                val clamped = progress.coerceIn(
                    AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MIN,
                    AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
                )
                textValueChatOverlayEdgeMargin.text = "${clamped}%"
                currentEdgeMargin = clamped
                if (fromUser) {
                    if (isTrackingEdgeMargin) {
                        activity.fullscreenToggleManager.previewSideChatLayout(edgeMarginPercent = clamped)
                    } else {
                        prefs.chatOverlayEdgeMarginPercent = clamped
                        activity.fullscreenToggleManager.onTransparentChatOverlaySettingChanged()
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                isTrackingEdgeMargin = true
                activity.fullscreenToggleManager.previewSideChatLayout(edgeMarginPercent = currentEdgeMargin)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isSyncingControls) return
                isTrackingEdgeMargin = false
                activity.fullscreenToggleManager.clearSideChatWidthPreview()
                prefs.chatOverlayEdgeMarginPercent = currentEdgeMargin
                activity.fullscreenToggleManager.onTransparentChatOverlaySettingChanged()
            }
        })

        updateOverlayControlsEnabledState()

        // Chat Animation button
        val textChatAnimationValue = view.findViewById<TextView>(R.id.textChatAnimationValue)
        textChatAnimationValue.text = getChatAnimationValue()
        view.findViewById<View>(R.id.btnChatAnimation).setOnClickListener {
            navigate(PAGE_ANIMATIONS)
        }

        view.findViewById<View>(R.id.btnMenuBattery).setOnClickListener {
            navigate(PAGE_BATTERY)
        }

        // Timestamps
        switchTimestamps.isChecked = showTimestamps
        switchSeconds.isChecked = showSeconds

        fun updateSecondsEnabledState() {
            val isEnabled = switchTimestamps.isChecked
            switchSeconds.isEnabled = isEnabled
            containerSeconds.alpha = if (isEnabled) 1.0f else 0.5f
            textSeconds.alpha = if (isEnabled) 1.0f else 0.5f
        }
        updateSecondsEnabledState()

        switchTimestamps.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            showTimestamps = isChecked
            prefs.chatShowTimestamps = isChecked
            chatUiManager.chatAdapter.setShowTimestamps(isChecked)
            updateSecondsEnabledState()
        }

        switchSeconds.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            showSeconds = isChecked
            prefs.chatShowSeconds = isChecked
            chatUiManager.chatAdapter.setShowSeconds(isChecked)
        }

        // Pinned Gifts
        switchPinnedGifts.isChecked = prefs.showPinnedGifts
        switchPinnedGifts.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.showPinnedGifts = isChecked
            if (isChecked) activity.overlayManager.updatePinnedGiftsUI()
            else activity.binding.pinnedGiftsScroll.visibility = View.GONE
        }

        // Emote Combo
        switchEmoteCombo.isChecked = prefs.emoteComboEnabled
        switchEmoteCombo.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.emoteComboEnabled = isChecked
            if (!isChecked) activity.emoteComboManager.clear()
        }

        // Floating Emotes
        switchFloatingEmotes.isChecked = prefs.floatingEmotesEnabled
        switchFloatingEmotes.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.floatingEmotesEnabled = isChecked
            if (!isChecked) activity.floatingEmoteManager.clear()
        }

        // Pinch to Resize Chat
        switchChatPinchResize.isChecked = prefs.chatPinchToResizeEnabled
        switchChatPinchResize.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatPinchToResizeEnabled = isChecked
        }

        // Side Chat Resize Handle
        switchSideChatHandle.isChecked = prefs.sideChatResizeHandleEnabled
        switchSideChatHandle.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.sideChatResizeHandleEnabled = isChecked
            activity.fullscreenToggleManager.updateSideChatHandleVisibility()
        }

        // Alternating Row Shading
        switchAlternatingRows.isChecked = prefs.chatAlternatingRowsEnabled
        switchAlternatingRows.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatAlternatingRowsEnabled = isChecked
            chatUiManager.chatAdapter.alternatingRowBackgroundEnabled = isChecked
        }

        // Colored /me Messages
        switchColoredMe.isChecked = prefs.chatColoredMeEnabled
        switchColoredMe.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatColoredMeEnabled = isChecked
            chatUiManager.chatAdapter.coloredMeEnabled = isChecked
        }

        // Local Blacklist & Highlight Words Editors
        fun updateBlacklistSummaries() {
            val wordsCount = ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords).size
            textChatBlacklistWordsValue.text =
                if (wordsCount > 0) wordsCount.toString() else activity.getString(R.string.off)
            val usersCount = ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers).size
            textChatBlacklistUsersValue.text =
                if (usersCount > 0) usersCount.toString() else activity.getString(R.string.off)
            val highlightCount = ChatNoiseFilterPolicy.parseHighlightWords(prefs.chatHighlightWords).size
            textChatHighlightWordsValue.text =
                if (highlightCount > 0) highlightCount.toString() else activity.getString(R.string.off)
        }
        updateBlacklistSummaries()

        view.findViewById<View>(R.id.btnChatBlacklistWords).setOnClickListener {
            showBlacklistEditorDialog(
                titleRes = R.string.chat_blacklist_words,
                hintRes = R.string.chat_blacklist_words_hint,
                currentRaw = prefs.chatBlacklistWords
            ) { updatedRaw ->
                prefs.chatBlacklistWords = updatedRaw
                chatUiManager.refreshBlacklistCache()
                updateBlacklistSummaries()
            }
        }

        view.findViewById<View>(R.id.btnChatBlacklistUsers).setOnClickListener {
            showBlacklistEditorDialog(
                titleRes = R.string.chat_blacklist_users,
                hintRes = R.string.chat_blacklist_users_hint,
                currentRaw = prefs.chatBlacklistUsers
            ) { updatedRaw ->
                prefs.chatBlacklistUsers = updatedRaw
                chatUiManager.refreshBlacklistCache()
                updateBlacklistSummaries()
            }
        }

        // Chat Noise Filters (live purge on toggle)
        switchChatHideBots.isChecked = prefs.chatHideBotsEnabled
        switchChatHideBots.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatHideBotsEnabled = isChecked
            chatUiManager.refreshBlacklistCache()
        }

        switchChatHideSubNotices.isChecked = prefs.chatHideSubNoticesEnabled
        switchChatHideSubNotices.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatHideSubNoticesEnabled = isChecked
            chatUiManager.refreshBlacklistCache()
        }

        switchChatHideRedemptions.isChecked = prefs.chatHideRedemptionsEnabled
        switchChatHideRedemptions.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatHideRedemptionsEnabled = isChecked
            chatUiManager.refreshBlacklistCache()
        }

        switchChatHideServiceMessages.isChecked = prefs.chatHideServiceMessagesEnabled
        switchChatHideServiceMessages.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatHideServiceMessagesEnabled = isChecked
            chatUiManager.refreshBlacklistCache()
        }

        // Chat Link & Clipboard QoL
        switchChatNoLinkDisclaimer.isChecked = prefs.chatNoLinkDisclaimerEnabled
        switchChatNoLinkDisclaimer.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatNoLinkDisclaimerEnabled = isChecked
        }

        switchChatLinkPip.isChecked = prefs.chatLinkPipEnabled
        switchChatLinkPip.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatLinkPipEnabled = isChecked
        }

        switchChatNoCopyToast.isChecked = prefs.chatNoCopyToastEnabled
        switchChatNoCopyToast.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatNoCopyToastEnabled = isChecked
        }

        view.findViewById<View>(R.id.btnChatHighlightWords).setOnClickListener {
            showBlacklistEditorDialog(
                titleRes = R.string.chat_highlight_words,
                hintRes = R.string.chat_highlight_words_hint,
                currentRaw = prefs.chatHighlightWords,
                savedToastRes = R.string.chat_highlight_words_saved,
                clearedToastRes = R.string.chat_highlight_words_cleared
            ) { updatedRaw ->
                prefs.chatHighlightWords = updatedRaw
                chatUiManager.refreshHighlightWords()
                updateBlacklistSummaries()
            }
        }

        // Chat Refresh Rate chips inside Chat Appearance -> Features
        renderAppearanceRefreshChipsAction = { renderRefreshRateChips(chatAppearanceRefreshOptions) }
        renderRefreshRateChips(chatAppearanceRefreshOptions)

        // Low Battery Mode (master) is wired in setupBatterySettings() on the Battery page.

        // Highlight Settings
        view.findViewById<View>(R.id.btnHighlightedMessages).setOnClickListener {
            navigate(PAGE_HIGHLIGHTS)
        }

        val switchHighlightOwn = view.findViewById<SwitchCompat>(R.id.switchHighlightOwn)
        val switchHighlightMentions = view.findViewById<SwitchCompat>(R.id.switchHighlightMentions)
        val switchHighlightMods = view.findViewById<SwitchCompat>(R.id.switchHighlightMods)
        val switchHighlightVips = view.findViewById<SwitchCompat>(R.id.switchHighlightVips)
        val switchHighlightOg = view.findViewById<SwitchCompat>(R.id.switchHighlightOg)
        val switchHighlightUseNameColor = view.findViewById<SwitchCompat>(R.id.switchHighlightUseNameColor)
        val switchHighlightBackground = view.findViewById<SwitchCompat>(R.id.switchHighlightBackground)
        val switchVibrateOnMentions = view.findViewById<SwitchCompat>(R.id.switchVibrateOnMentions)
        val switchSoundOnMentions = view.findViewById<SwitchCompat>(R.id.switchSoundOnMentions)
        val switchNotifyOnMentions = view.findViewById<SwitchCompat>(R.id.switchNotifyOnMentions)
        val switchNickDetection = view.findViewById<SwitchCompat>(R.id.switchNickDetection)

        switchHighlightOwn.isChecked = prefs.highlightOwnMessages
        switchHighlightMentions.isChecked = prefs.highlightMentions
        switchHighlightMods.isChecked = prefs.highlightMods
        switchHighlightVips.isChecked = prefs.highlightVips
        switchHighlightOg.isChecked = prefs.highlightOg
        switchHighlightUseNameColor.isChecked = prefs.chatUseNameColorForHighlight
        switchHighlightBackground.isChecked = prefs.highlightFillBackground
        switchVibrateOnMentions.isChecked = prefs.vibrateOnMentions
        switchSoundOnMentions.isChecked = prefs.soundOnMentions
        switchNotifyOnMentions.isChecked = prefs.notifyOnMentions
        switchNickDetection.isChecked = prefs.nickDetectionEnabled

        listOf(switchHighlightOwn, switchHighlightMentions, switchHighlightMods, switchHighlightVips, switchHighlightOg, switchHighlightUseNameColor, switchHighlightBackground, switchVibrateOnMentions, switchSoundOnMentions, switchNotifyOnMentions, switchNickDetection).forEach { switch ->
            switch.trackTintList = themeColorStateList
            switch.thumbTintList = thumbColorStateList
        }

        switchVibrateOnMentions.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.vibrateOnMentions = isChecked
        }

        switchSoundOnMentions.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.soundOnMentions = isChecked
        }

        switchNotifyOnMentions.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.notifyOnMentions = isChecked
            // Ask for the notification permission when enabling (Android 13+).
            if (isChecked && android.os.Build.VERSION.SDK_INT >= 33 &&
                activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        switchNickDetection.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.nickDetectionEnabled = isChecked
        }

        val onHighlightUpdate = {
            if (!isSyncingControls) {
                prefs.highlightOwnMessages = switchHighlightOwn.isChecked
                prefs.highlightMentions = switchHighlightMentions.isChecked
                prefs.highlightMods = switchHighlightMods.isChecked
                prefs.highlightVips = switchHighlightVips.isChecked
                prefs.highlightOg = switchHighlightOg.isChecked
                prefs.chatUseNameColorForHighlight = switchHighlightUseNameColor.isChecked
                prefs.highlightFillBackground = switchHighlightBackground.isChecked
                chatUiManager.chatAdapter.setHighlightSettings(
                    prefs.highlightOwnMessages,
                    prefs.highlightMentions,
                    prefs.highlightMods,
                    prefs.highlightVips,
                    prefs.highlightOg,
                    prefs.chatUseNameColorForHighlight,
                    prefs.highlightFillBackground
                )
            }
        }

        switchHighlightOwn.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightMentions.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightMods.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightVips.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightOg.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightUseNameColor.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }
        switchHighlightBackground.setOnCheckedChangeListener { _, _ -> onHighlightUpdate() }

        fun syncChatSettingsControls() {
            isSyncingControls = true
            try {
                currentTextSize = prefs.chatTextSize
                seekBarMessageSize.progress = (currentTextSize - minSize).toInt().coerceIn(0, 20)
                textValueMessageSize.text = "${currentTextSize.toInt()}sp"

                currentEmoteScale = prefs.chatEmoteSize
                seekBarEmoteSize.progress = ((currentEmoteScale - 1.0f) * 10f).roundToInt().coerceIn(0, 20)
                textValueEmoteSize.text = String.format("%.1fx", currentEmoteScale)

                currentMessageScale = ChatSizingMath.clampScale(prefs.chatMessageScale)
                seekBarMessageScale.progress = ((currentMessageScale - ChatSizingMath.MIN_SCALE) / ChatSizingMath.SCALE_STEP).coerceIn(0, 30)
                textValueMessageScale.text = "${currentMessageScale}%"

                currentMessageSpacing = ChatSizingMath.clampSpacingDp(prefs.chatMessageSpacingDp)
                seekBarMessageSpacing.progress = currentMessageSpacing.coerceIn(0, AppPreferences.CHAT_SPACING_MAX)
                textValueMessageSpacing.text = "${currentMessageSpacing}dp"

                currentHorizontalPadding = ChatSizingMath.clampHorizontalPaddingDp(prefs.chatHorizontalPaddingDp)
                seekBarChatHorizontalPadding.progress = currentHorizontalPadding.coerceIn(0, AppPreferences.CHAT_HORIZONTAL_PADDING_MAX)
                textValueChatHorizontalPadding.text = "${currentHorizontalPadding}dp"

                switchQuickEmoteBar.isChecked = prefs.quickEmoteBarEnabled
                currentQuickEmoteBarScale = ChatSizingMath.clampQuickEmoteBarScale(prefs.quickEmoteBarScale)
                seekBarQuickEmoteBarSize.progress =
                    ((currentQuickEmoteBarScale - ChatSizingMath.MIN_QUICK_EMOTE_BAR_SCALE) /
                        ChatSizingMath.QUICK_EMOTE_BAR_SCALE_STEP).coerceIn(0, quickEmoteScaleSteps)
                textValueQuickEmoteBarSize.text = "${currentQuickEmoteBarScale}%"
                updateQuickEmoteBarControlsEnabledState()

                currentSideChatWidth = prefs.sideChatWidthPercent.coerceIn(
                    AppPreferences.SIDE_CHAT_WIDTH_MIN,
                    AppPreferences.SIDE_CHAT_WIDTH_MAX
                )
                seekBarSideChatWidth.progress = (currentSideChatWidth - AppPreferences.SIDE_CHAT_WIDTH_MIN).coerceIn(0, 55)
                textValueSideChatWidth.text = "${currentSideChatWidth}%"

                renderLandscapeChatModeSelector()

                val opacity = prefs.chatOverlayOpacityPercent.coerceIn(
                    AppPreferences.CHAT_OVERLAY_OPACITY_MIN,
                    AppPreferences.CHAT_OVERLAY_OPACITY_MAX
                )
                seekBarChatOverlayOpacity.progress = opacity
                textValueChatOverlayOpacity.text = "${opacity}%"

                currentEdgeMargin = prefs.chatOverlayEdgeMarginPercent.coerceIn(
                    AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MIN,
                    AppPreferences.CHAT_OVERLAY_EDGE_MARGIN_MAX
                )
                seekBarChatOverlayEdgeMargin.progress = currentEdgeMargin
                textValueChatOverlayEdgeMargin.text = "${currentEdgeMargin}%"

                updateOverlayControlsEnabledState()

                showTimestamps = prefs.chatShowTimestamps
                showSeconds = prefs.chatShowSeconds
                switchTimestamps.isChecked = showTimestamps
                switchSeconds.isChecked = showSeconds
                updateSecondsEnabledState()

                switchPinnedGifts.isChecked = prefs.showPinnedGifts
                switchEmoteCombo.isChecked = prefs.emoteComboEnabled
                switchFloatingEmotes.isChecked = prefs.floatingEmotesEnabled
                switchChatPinchResize.isChecked = prefs.chatPinchToResizeEnabled
                switchSideChatHandle.isChecked = prefs.sideChatResizeHandleEnabled
                switchAlternatingRows.isChecked = prefs.chatAlternatingRowsEnabled
                switchColoredMe.isChecked = prefs.chatColoredMeEnabled
                switchChatHideBots.isChecked = prefs.chatHideBotsEnabled
                switchChatHideSubNotices.isChecked = prefs.chatHideSubNoticesEnabled
                switchChatHideRedemptions.isChecked = prefs.chatHideRedemptionsEnabled
                switchChatHideServiceMessages.isChecked = prefs.chatHideServiceMessagesEnabled
                switchChatNoLinkDisclaimer.isChecked = prefs.chatNoLinkDisclaimerEnabled
                switchChatLinkPip.isChecked = prefs.chatLinkPipEnabled
                switchChatNoCopyToast.isChecked = prefs.chatNoCopyToastEnabled
                updateBlacklistSummaries()

                textChatAnimationValue.text = getChatAnimationValue()

                switchHighlightOwn.isChecked = prefs.highlightOwnMessages
                switchHighlightMentions.isChecked = prefs.highlightMentions
                switchHighlightMods.isChecked = prefs.highlightMods
                switchHighlightVips.isChecked = prefs.highlightVips
                switchHighlightOg.isChecked = prefs.highlightOg
                switchHighlightUseNameColor.isChecked = prefs.chatUseNameColorForHighlight
                switchHighlightBackground.isChecked = prefs.highlightFillBackground
                switchVibrateOnMentions.isChecked = prefs.vibrateOnMentions
                switchSoundOnMentions.isChecked = prefs.soundOnMentions
                switchNotifyOnMentions.isChecked = prefs.notifyOnMentions
                switchNickDetection.isChecked = prefs.nickDetectionEnabled

                view.findViewById<SwitchCompat?>(R.id.switchRandomNameColor)?.isChecked =
                    prefs.chatRandomizeNameColorOnSend

                renderAppearanceRefreshChipsAction?.invoke()
                renderBatteryRefreshChipsAction?.invoke()
            } finally {
                isSyncingControls = false
            }
        }
        syncCurrentPanelControls = ::syncChatSettingsControls

        // Reset Chat to Defaults button
        btnResetChatDefaults.setOnClickListener {
            ThemeEngine.styleAlertDialog(
                androidx.appcompat.app.AlertDialog.Builder(activity)
                    .setTitle(R.string.chat_reset_defaults_dialog_title)
                    .setMessage(R.string.chat_reset_defaults_dialog_message)
                    .setPositiveButton(R.string.chat_reset_defaults_confirm) { _, _ ->
                        resetChatSettingsAndApplyLive()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show(),
                ThemeEngine.resolve(activity, prefs)
            )
        }

        // Mount on playerScreenContainer when landscape side chat is visible (avoids cramping
        // inside a narrow side chat container), or when chatContainer is hidden (e.g. opened
        // from Video Settings gear in fullscreen).
        val mountOnPlayerScreen = activity.fullscreenToggleManager.isSideChatVisible ||
            activity.binding.chatContainer.visibility != View.VISIBLE
        isMountedOnPlayerScreen = mountOnPlayerScreen

        val container = if (mountOnPlayerScreen) {
            activity.binding.playerScreenContainer
        } else {
            activity.binding.chatContainer
        }

        val scrimElevation = if (mountOnPlayerScreen) {
            maxOf(1200f, dpToPx(240).toFloat())
        } else {
            dpToPx(15).toFloat()
        }
        val panelElevation = if (mountOnPlayerScreen) {
            scrimElevation + dpToPx(4).toFloat()
        } else {
            dpToPx(16).toFloat()
        }

        // Full-container click-catcher behind the panel: a tap anywhere outside the panel
        // dismisses it (the panel consumes its own taps via isClickable below).
        val scrim = View(activity).apply {
            layoutParams = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(0, 0).apply {
                topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            }
            if (mountOnPlayerScreen) {
                setBackgroundColor(Color.argb(90, 0, 0, 0))
            }
            isClickable = true
            isFocusable = true
            elevation = scrimElevation
            setOnClickListener { dismissPanel() }
        }
        container.addView(scrim)
        scrimView = scrim

        val panelHeight = computePanelHeight()
        val lp = if (mountOnPlayerScreen) {
            val containerW = container.width.takeIf { it > 0 }
                ?: activity.resources.displayMetrics.widthPixels
            val cardWidth = minOf(dpToPx(380), (containerW - dpToPx(32)).coerceAtLeast(dpToPx(240)))
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(cardWidth, panelHeight).apply {
                topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            }
        } else {
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.MATCH_PARENT,
                panelHeight
            ).apply {
                topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            }
        }
        view.layoutParams = lp
        // Consume stray taps on the panel's own (transparent corner) areas so they don't fall
        // through to the scrim and dismiss it.
        view.isClickable = true
        container.addView(view)
        view.elevation = panelElevation
        applyPanelTheme(view, palette)
        renderLandscapeChatModeAction?.invoke()

        // Fade in
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(180).start()

        if (startOnProfile) navigate(PAGE_PROFILE)
        else navigate(PAGE_ROOT)
    }

    private fun computePanelHeight(): Int {
        val desired = dpToPx(320)
        if (!isMountedOnPlayerScreen) return desired
        val containerH = activity.binding.playerScreenContainer.height.takeIf { it > 0 }
            ?: activity.resources.displayMetrics.heightPixels
        val maxAllowed = (containerH * 0.85f).toInt().coerceAtLeast(dpToPx(200))
        return minOf(desired, maxAllowed)
    }

    private fun getSubPageHeight(ratio: Float = 0.70f): Int {
        if (isMountedOnPlayerScreen) {
            val containerH = activity.binding.playerScreenContainer.height.takeIf { it > 0 }
                ?: activity.resources.displayMetrics.heightPixels
            val clampedRatio = minOf(ratio, 0.85f)
            return (containerH * clampedRatio).toInt().coerceAtLeast(dpToPx(220))
        }
        val container = activity.binding.chatListContainer
        val containerHeight = container.height.takeIf { it > 0 }
            ?: (activity.resources.displayMetrics.heightPixels * 0.55).toInt()
        return (containerHeight * ratio).toInt()
    }

    private fun animatePanelToHeight(targetH: Int) {
        val view = currentPanelView ?: return
        val startH = view.layoutParams.height
        if (startH == targetH) return
        android.animation.ValueAnimator.ofInt(startH, targetH).apply {
            duration = 220
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { anim ->
                val lp = view.layoutParams
                lp.height = anim.animatedValue as Int
                view.layoutParams = lp
            }
            start()
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * activity.resources.displayMetrics.density).toInt()

    private fun setupProfileSettings(view: View) {
        val rvBadges = view.findViewById<RecyclerView>(R.id.rvProfileBadges)
        val gridColors = view.findViewById<GridLayout>(R.id.gridNameColors)
        val previewUsername = view.findViewById<TextView>(R.id.previewUsername)
        val previewBadgeLayout = view.findViewById<LinearLayout>(R.id.previewBadgeLayout)
        val labelGlobalBadges = view.findViewById<TextView>(R.id.labelGlobalBadges)
        val globalBadgesContainer = view.findViewById<LinearLayout>(R.id.globalBadgesContainer)
        val emptyGlobalBadges = view.findViewById<TextView>(R.id.emptyGlobalBadges)
        val emptyChannelBadges = view.findViewById<TextView>(R.id.emptyChannelBadges)
        val profileLevelCard = view.findViewById<View>(R.id.profileLevelCard)
        val profileLevelBadge = view.findViewById<android.widget.ImageView>(R.id.profileLevelBadge)
        val profileLevelText = view.findViewById<TextView>(R.id.profileLevelText)
        val profileLevelProgress = view.findViewById<android.widget.ProgressBar>(R.id.profileLevelProgress)
        val profileLevelProgressText = view.findViewById<TextView>(R.id.profileLevelProgressText)
        val profileWatchTimeText = view.findViewById<TextView>(R.id.profileWatchTimeText)
        val switchRandomNameColor = view.findViewById<SwitchCompat>(R.id.switchRandomNameColor)

        val channelId = activity.currentChannel?.id?.toLongOrNull() ?: 0L
        val userId = prefs.userId
        val token = prefs.authToken

        val palette = ThemeEngine.resolve(activity, prefs)
        gridColors.tag = "theme_ignore"
        switchRandomNameColor.trackTintList = ThemeEngine.makeSwitchTrackTint(palette)
        switchRandomNameColor.thumbTintList = ThemeEngine.makeSwitchThumbTint(palette)
        profileLevelProgress.progressTintList = ColorStateList.valueOf(palette.accent)
        profileLevelProgress.progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
        switchRandomNameColor.setOnCheckedChangeListener(null)
        switchRandomNameColor.isChecked = prefs.chatRandomizeNameColorOnSend
        switchRandomNameColor.setOnCheckedChangeListener { _, isChecked ->
            if (isSyncingControls) return@setOnCheckedChangeListener
            prefs.chatRandomizeNameColorOnSend = isChecked
        }

        if (channelId == 0L || userId == 0L || token == null) return
        currentIdentityChannelId = channelId

        // The color may have changed outside this sheet (e.g. randomized after sending a
        // message) — resync from the live identity so the grid highlights the true current color.
        if (!hasProfileChanges) {
            chatStateManager.currentUserSender?.color?.let { profileSelectedColor = it }
        }

        val viewerUsername = prefs.username ?: "User"
        previewUsername.text = viewerUsername

        fun updatePreview() {
            previewUsername.setTextColor(
                ThemeEngine.resolveChatterColor(profileSelectedColor, ThemeEngine.resolve(activity, prefs))
            )
            updatePreviewBadges(previewBadgeLayout, profileSelectedBadges, availableProfileBadges, profileSelectedBadgesV2, availableBadgesV2)
        }

        fun refreshColorGridCheckmarks() {
            val targetColor = try { Color.parseColor(profileSelectedColor) } catch (e: Exception) { null }
            for (i in 0 until gridColors.childCount) {
                val child = gridColors.getChildAt(i) as android.widget.FrameLayout
                val bgColor = child.getChildAt(0).backgroundTintList?.defaultColor
                child.getChildAt(1).visibility = if (targetColor != null && bgColor == targetColor) View.VISIBLE else View.GONE
            }
        }

        // Color grid
        gridColors.removeAllViews()
        val density = activity.resources.displayMetrics.density
        val size = (36 * density).toInt()
        val margin = (4 * density).toInt()

        profileColors.forEach { color ->
            val colorInt = Color.parseColor(color)
            val frame = android.widget.FrameLayout(activity)
            val params = GridLayout.LayoutParams()
            params.width = size
            params.height = size
            params.setMargins(margin, margin, margin, margin)
            frame.layoutParams = params

            val bg = View(activity)
            bg.layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            bg.setBackgroundResource(R.drawable.bg_rounded_circle)
            bg.backgroundTintList = android.content.res.ColorStateList.valueOf(colorInt)
            frame.addView(bg)

            val check = ImageView(activity)
            check.layoutParams = android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            check.setImageResource(R.drawable.ic_check)
            check.imageTintList = android.content.res.ColorStateList.valueOf(
                MaterialYouPalette.contrastTextColor(colorInt)
            )
            check.setPadding(8, 8, 8, 8)
            check.visibility = View.GONE
            frame.addView(check)

            frame.setOnClickListener {
                profileSelectedColor = color
                hasProfileChanges = true
                updatePreview()
                refreshColorGridCheckmarks()
            }

            gridColors.addView(frame)
        }

        refreshColorGridCheckmarks()

        // Badges adapter
        val adapter = object : RecyclerView.Adapter<ProfileBadgeViewHolder>() {
            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ProfileBadgeViewHolder {
                val v = activity.layoutInflater.inflate(R.layout.item_profile_badge_selection, parent, false)
                return ProfileBadgeViewHolder(v)
            }

            override fun onBindViewHolder(holder: ProfileBadgeViewHolder, position: Int) {
                val badge = availableProfileBadges[position]
                val iv = holder.itemView.findViewById<ImageView>(R.id.ivBadgeIcon)
                val check = holder.itemView.findViewById<View>(R.id.badgeSelectionOverlay)
                val curPalette = ThemeEngine.resolve(activity, prefs)
                check.background = ThemeEngine.makeRoundedBg(Color.TRANSPARENT, 4f, density, curPalette.accent, 2f)

                val badgeIcon = getBadgeUrl(badge.type, badge.count)
                if (badgeIcon != null) Glide.with(iv).load(badgeIcon).into(iv)

                val isSelected = profileSelectedBadges.contains(badge.type)
                check.visibility = if (isSelected) View.VISIBLE else View.GONE

                val isLocked = badge.type == "broadcaster" || badge.type == "moderator"
                holder.itemView.alpha = if (isLocked) 0.5f else 1.0f

                holder.itemView.setOnClickListener {
                    if (isLocked) return@setOnClickListener
                    if (isSelected) {
                        profileSelectedBadges.remove(badge.type)
                    } else {
                        val total = profileSelectedBadges.size + profileSelectedBadgesV2.size
                        if (total < 4) {
                            badge.type?.let { t -> profileSelectedBadges.add(t) }
                        } else {
                            android.widget.Toast.makeText(activity, activity.getString(R.string.max_badges_reached, 4), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    hasProfileChanges = true
                    notifyDataSetChanged()
                    updatePreview()
                }
            }

            override fun getItemCount() = availableProfileBadges.size
        }

        rvBadges.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity, RecyclerView.HORIZONTAL, false)
        rvBadges.adapter = adapter

        if (!isProfileIdentityLoaded) {
            lifecycleScope.launch {
                try {
                    repository.getChatIdentity(channelId, userId, token).onSuccess { response ->
                        activity.runOnUiThread {
                            val identity = response.data?.identity
                            profileSelectedColor = identity?.color ?: "#53fc18"
                            profileSelectedBadges.clear()
                            identity?.badges?.forEach { badge: ChatIdentityBadge ->
                                if (badge.active == true) badge.type?.let { profileSelectedBadges.add(it) }
                            }

                            availableProfileBadges.clear()
                            identity?.badges?.let { availableProfileBadges.addAll(it) }

                            // Populate selectable global badges from badges_v2
                            val allBadgesV2 = identity?.badgesV2
                                ?.sortedBy { it.sortOrder ?: Int.MAX_VALUE }
                                ?: emptyList()

                            if (allBadgesV2.isNotEmpty()) {
                                availableBadgesV2.clear()
                                availableBadgesV2.addAll(allBadgesV2)
                                profileSelectedBadgesV2.clear()
                                allBadgesV2.filter { it.selected == true }
                                    .mapNotNull { it.name }
                                    .forEach { profileSelectedBadgesV2.add(it) }

                                globalBadgesContainer.removeAllViews()

                                fun refreshGlobalBadgeOverlays() {
                                    for (i in 0 until globalBadgesContainer.childCount) {
                                        val frame = globalBadgesContainer.getChildAt(i) as? FrameLayout ?: continue
                                        val name = frame.tag as? String ?: continue
                                        frame.findViewById<View>(R.id.badgeSelectionOverlay)?.visibility =
                                            if (profileSelectedBadgesV2.contains(name)) View.VISIBLE else View.GONE
                                    }
                                }

                                allBadgesV2.forEach { badge ->
                                    val name = badge.name ?: return@forEach

                                    val item = activity.layoutInflater.inflate(
                                        R.layout.item_profile_badge_selection,
                                        globalBadgesContainer,
                                        false
                                    ) as FrameLayout
                                    item.tag = name

                                    val iv = item.findViewById<ImageView>(R.id.ivBadgeIcon)
                                    val overlay = item.findViewById<View>(R.id.badgeSelectionOverlay)
                                    val curPalette = ThemeEngine.resolve(activity, prefs)
                                    overlay.background = ThemeEngine.makeRoundedBg(Color.TRANSPARENT, 4f, density, curPalette.accent, 2f)
                                    overlay.visibility = if (profileSelectedBadgesV2.contains(name)) View.VISIBLE else View.GONE

                                    when (name) {
                                        "verified"   -> iv.setImageResource(R.drawable.ic_badge_verified)
                                        "staff"      -> iv.setImageResource(R.drawable.ic_badge_staff)
                                        "og"         -> iv.setImageResource(R.drawable.ic_badge_og)
                                        "sub_gifter" -> iv.setImageResource(
                                            dev.xacnio.kciktv.shared.ui.utils.BadgeRenderUtils
                                                .subGifterBadge(subGifterGiftCount())
                                        )
                                        "sidekick"   -> iv.setImageResource(R.drawable.ic_badge_sidekick)
                                        "bot"        -> iv.setImageResource(R.drawable.ic_badge_bot)
                                        else         -> {
                                            if (!badge.imageUrl.isNullOrEmpty()) {
                                                Glide.with(activity).load(badge.imageUrl).into(iv)
                                            }
                                        }
                                    }

                                    item.setOnClickListener {
                                        if (profileSelectedBadgesV2.contains(name)) {
                                            profileSelectedBadgesV2.remove(name)
                                        } else {
                                            val total = profileSelectedBadges.size + profileSelectedBadgesV2.size
                                            if (total < 4) {
                                                profileSelectedBadgesV2.add(name)
                                            } else {
                                                android.widget.Toast.makeText(activity, activity.getString(R.string.max_badges_reached, 4), android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        hasProfileChanges = true
                                        refreshGlobalBadgeOverlays()
                                        updatePreview()
                                    }

                                    globalBadgesContainer.addView(item)
                                }

                                labelGlobalBadges.visibility = View.VISIBLE
                                globalBadgesContainer.visibility = View.VISIBLE
                                emptyGlobalBadges.visibility = View.GONE
                            } else {
                                labelGlobalBadges.visibility = View.VISIBLE
                                emptyGlobalBadges.visibility = View.VISIBLE
                            }

                            isProfileIdentityLoaded = true
                            adapter.notifyDataSetChanged()
                            emptyChannelBadges.visibility =
                                if (availableProfileBadges.isEmpty()) View.VISIBLE else View.GONE
                            updatePreview()
                            refreshColorGridCheckmarks()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("ChatSettings", "Profile identity error: ${e.message}")
                }
            }
        } else {
            updatePreview()
        }

        // Load level progress
        if (!token.isNullOrEmpty()) {
            val cached = activity.cachedUserLevel
            if (cached != null) {
                applyLevelData(cached, profileLevelCard, profileLevelBadge, profileLevelText, profileLevelProgress, profileLevelProgressText, profileWatchTimeText)
            }

            lifecycleScope.launch {
                repository.getUserLevel(token).onSuccess { newData ->
                    activity.runOnUiThread {
                        val oldData = activity.cachedUserLevel
                        activity.cachedUserLevel = newData
                        if (oldData == null) {
                            applyLevelData(newData, profileLevelCard, profileLevelBadge, profileLevelText, profileLevelProgress, profileLevelProgressText, profileWatchTimeText)
                        } else {
                            animateLevelUpdate(oldData, newData, profileLevelCard, profileLevelBadge, profileLevelText, profileLevelProgress, profileLevelProgressText, profileWatchTimeText)
                        }
                    }
                }
            }
        }
    }

    private fun updatePreviewBadges(
        layout: LinearLayout,
        selectedTypes: List<String>,
        allBadges: List<ChatIdentityBadge>,
        selectedV2Names: List<String> = emptyList(),
        allBadgesV2: List<dev.xacnio.kciktv.shared.data.model.ChatIdentityBadgeV2> = emptyList()
    ) {
        layout.removeAllViews()
        val size = (20 * activity.resources.displayMetrics.density).toInt()
        val margin = (2 * activity.resources.displayMetrics.density).toInt()

        // Build a unified list of (sortOrder, render lambda) and sort together
        val entries = mutableListOf<Pair<Int, () -> Unit>>()

        allBadgesV2
            .filter { it.name != null && selectedV2Names.contains(it.name) }
            .forEach { badge ->
                entries.add(Pair(badge.sortOrder ?: Int.MAX_VALUE) {
                    val iv = ImageView(activity)
                    val params = LinearLayout.LayoutParams(size, size)
                    params.setMargins(0, 0, margin, 0)
                    iv.layoutParams = params
                    iv.scaleType = ImageView.ScaleType.FIT_CENTER
                    val drawableRes = when (badge.name) {
                        "verified"   -> R.drawable.ic_badge_verified
                        "staff"      -> R.drawable.ic_badge_staff
                        "og"         -> R.drawable.ic_badge_og
                        "sub_gifter" -> dev.xacnio.kciktv.shared.ui.utils.BadgeRenderUtils
                            .subGifterBadge(subGifterGiftCount())
                        "sidekick"   -> R.drawable.ic_badge_sidekick
                        "bot"        -> R.drawable.ic_badge_bot
                        else         -> null
                    }
                    if (drawableRes != null) {
                        iv.setImageResource(drawableRes)
                        layout.addView(iv)
                    } else if (!badge.imageUrl.isNullOrEmpty()) {
                        Glide.with(iv).load(badge.imageUrl).into(iv)
                        layout.addView(iv)
                    }
                })
            }

        selectedTypes.forEach { type ->
            val badge = allBadges.find { it.type == type }
            entries.add(Pair(badge?.sortOrder ?: Int.MAX_VALUE) {
                val iv = ImageView(activity)
                val params = LinearLayout.LayoutParams(size, size)
                params.setMargins(0, 0, margin, 0)
                iv.layoutParams = params
                val badgeIcon = getBadgeUrl(type, badge?.count)
                Glide.with(iv).load(badgeIcon).into(iv)
                layout.addView(iv)
            })
        }

        entries.sortBy { it.first }
        entries.forEach { it.second() }
    }

    /** badges_v2 carries no gift count, so recover it from the v1 badge list for the same identity. */
    private fun subGifterGiftCount(): Int? =
        availableProfileBadges.find { it.type == "sub_gifter" }?.count

    private fun getBadgeUrl(type: String?, count: Int?): Any? {
        if (type == null) return null
        return when (type) {
            "broadcaster" -> R.drawable.ic_badge_broadcaster
            "moderator" -> R.drawable.ic_badge_moderator
            "vip" -> R.drawable.ic_badge_vip
            "og" -> R.drawable.ic_badge_og
            "verified" -> R.drawable.ic_badge_verified
            "founder" -> R.drawable.ic_badge_founder
            "staff" -> R.drawable.ic_badge_staff
            // Without a case here these fell through to the kick.com/badges URL below, which 404s.
            "sub_gifter" -> dev.xacnio.kciktv.shared.ui.utils.BadgeRenderUtils.subGifterBadge(count)
            "sidekick" -> R.drawable.ic_badge_sidekick
            "bot" -> R.drawable.ic_badge_bot
            "subscriber" -> {
                val months = count ?: 1
                chatStateManager.subscriberBadges.keys.filter { it <= months }
                    .maxOrNull()?.let { chatStateManager.subscriberBadges[it] }
                    ?: R.drawable.ic_badge_subscriber_default
            }
            else -> "https://kick.com/badges/$type/default.png"
        }
    }

    private fun saveProfileIdentity() {
        if (!hasProfileChanges) return
        val channelId = currentIdentityChannelId
        val userId = prefs.userId
        val token = prefs.authToken ?: return
        if (channelId == 0L || userId == 0L) return

        val badges = profileSelectedBadges.toList()
        val badgesV2 = profileSelectedBadgesV2.toList()
        val color = profileSelectedColor

        lifecycleScope.launch {
            try {
                repository.updateChatIdentity(channelId, userId, token, badges, badgesV2, color)
                hasProfileChanges = false
                chatStateManager.currentUserSender = chatStateManager.currentUserSender?.copy(color = color)
                Log.d("ChatSettings", "Profile identity saved successfully")
            } catch (e: Exception) {
                Log.e("ChatSettings", "Failed to save profile identity: ${e.message}")
            }
        }
    }

    private fun setupAnimationSettings(view: View) {
        val optionsContainer = view.findViewById<LinearLayout>(R.id.animationOptionsContainer)
        val textChatAnimationValue = view.findViewById<TextView>(R.id.textChatAnimationValue)

        val density = activity.resources.displayMetrics.density
        val paddingH = (16 * density).toInt()
        val paddingV = (12 * density).toInt()

        optionsContainer.removeAllViews()
        val animations = listOf(
            "none" to R.string.animation_none,
            "fade_in" to R.string.animation_fade_in,
            "slide_left" to R.string.animation_slide_left,
            "slide_right" to R.string.animation_slide_right,
            "slide_bottom" to R.string.animation_slide_bottom,
            "scale" to R.string.animation_scale,
            "typewriter" to R.string.animation_typewriter,
            "curtain" to R.string.animation_curtain,
            "flip" to R.string.animation_flip,
            "rotate" to R.string.animation_rotate,
            "zoom_out" to R.string.animation_zoom_out,
            "swing" to R.string.animation_swing
        )

        val animPalette = ThemeEngine.resolve(activity, prefs)
        animations.forEach { (key, nameRes) ->
            val itemLayout = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(paddingH, paddingV, paddingH, paddingV)
                background = ThemeEngine.remapDrawable(
                    activity.getDrawable(R.drawable.bg_ripple_rounded),
                    animPalette
                )
            }

            val textView = TextView(activity).apply {
                text = activity.getString(nameRes)
                textSize = 14f
                setTextColor(if (prefs.chatMessageAnimation == key) animPalette.textPrimary else animPalette.textSecondary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val checkIcon = ImageView(activity).apply {
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(animPalette.accent)
                layoutParams = LinearLayout.LayoutParams(48, 48)
                visibility = if (prefs.chatMessageAnimation == key) View.VISIBLE else View.GONE
            }

            itemLayout.addView(textView)
            itemLayout.addView(checkIcon)

            itemLayout.setOnClickListener {
                val clickPalette = ThemeEngine.resolve(activity, prefs)
                prefs.chatMessageAnimation = key
                chatUiManager.chatAdapter.setAnimationType(key)
                textChatAnimationValue.text = getChatAnimationValue()

                for (i in 0 until optionsContainer.childCount) {
                    val child = optionsContainer.getChildAt(i) as LinearLayout
                    child.getChildAt(1).visibility = View.GONE
                    (child.getChildAt(0) as TextView).setTextColor(clickPalette.textSecondary)
                }
                checkIcon.visibility = View.VISIBLE
                textView.setTextColor(clickPalette.textPrimary)
            }

            optionsContainer.addView(itemLayout)
        }
    }

    private fun setupBatterySettings(view: View) {
        val palette = ThemeEngine.resolve(activity, prefs)
        val themeColorStateList = ThemeEngine.makeSwitchTrackTint(palette)
        val thumbColorStateList = ThemeEngine.makeSwitchThumbTint(palette)

        val switchMaster = view.findViewById<SwitchCompat>(R.id.switchLowBatteryMode)
        val switchBadges = view.findViewById<SwitchCompat>(R.id.switchAnimatedBadges)
        val switchChatEmotes = view.findViewById<SwitchCompat>(R.id.switchAnimatedChatEmotes)
        val switchQuickPanel = view.findViewById<SwitchCompat>(R.id.switchAnimatedQuickPanel)
        val switchLimitQuality = view.findViewById<SwitchCompat>(R.id.switchEffectLimitQuality)
        val switchSlowTimers = view.findViewById<SwitchCompat>(R.id.switchEffectSlowTimers)
        val switchShimmer = view.findViewById<SwitchCompat>(R.id.switchEffectShimmer)
        val switchPauseChatPip = view.findViewById<SwitchCompat>(R.id.switchEffectPauseChatPip)
        val fpsOptions = view.findViewById<LinearLayout>(R.id.batteryFpsOptions)
        val refreshOptions = view.findViewById<LinearLayout>(R.id.batteryRefreshOptions)

        listOf(
            switchMaster, switchBadges, switchChatEmotes, switchQuickPanel,
            switchLimitQuality, switchSlowTimers, switchShimmer, switchPauseChatPip
        ).forEach {
            it.trackTintList = themeColorStateList
            it.thumbTintList = thumbColorStateList
        }

        switchMaster.isChecked = prefs.lowBatteryModeEnabled
        switchBadges.isChecked = prefs.subscriberBadgesAnimated
        switchChatEmotes.isChecked = prefs.chatEmotesAnimated
        switchQuickPanel.isChecked = prefs.quickPanelEmotesAnimated
        switchLimitQuality.isChecked = prefs.batterySaverLimitQuality
        switchSlowTimers.isChecked = prefs.batterySaverSlowTimers
        switchShimmer.isChecked = prefs.batterySaverDisableShimmer
        switchPauseChatPip.isChecked = prefs.batterySaverPauseChatInPip

        // Every sub-setting only applies while the Battery Saver master is ON; gate their
        // editability accordingly. FPS/refresh stay adjustable regardless.
        val masterGated = listOf(
            switchBadges, switchChatEmotes,
            switchLimitQuality, switchSlowTimers, switchShimmer, switchPauseChatPip
        )
        fun updateSubTogglesEnabled() {
            val masterOn = switchMaster.isChecked
            masterGated.forEach { sw ->
                sw.isEnabled = masterOn
                (sw.parent as? View)?.alpha = if (masterOn) 1f else 0.4f
            }
            // The quick bar shares the animation master with chat emotes, so it can only
            // animate when chat emotes do. Gate it on both master and chat-emote state.
            val quickEnabled = masterOn && switchChatEmotes.isChecked
            switchQuickPanel.isEnabled = quickEnabled
            (switchQuickPanel.parent as? View)?.alpha = if (quickEnabled) 1f else 0.4f
        }
        updateSubTogglesEnabled()

        val density = activity.resources.displayMetrics.density

        // Accent for selected, yellow for default, grey for unselected.
        val defaultYellow = Color.parseColor("#FFD700")

        // FPS default is 30.
        val fpsDef = 30
        // FPS — independent of the master; applies whenever emotes animate.
        val fpsValues = listOf("15" to 15, "30" to 30, "60" to 60)
        fun renderFpsChips() {
            fpsOptions.removeAllViews()
            val chipPalette = ThemeEngine.resolve(activity, prefs)
            val chipNormal = chipPalette.textSecondary
            val cur = prefs.chatEmoteFps
            fpsValues.forEachIndexed { index, (label, value) ->
                val selected = value == cur
                val isDefault = value == fpsDef && !selected
                val chipBgColor: Int = when {
                    selected  -> chipPalette.accent
                    else      -> chipPalette.surfaceElevated
                }
                val chipStroke: Int? = when {
                    isDefault -> defaultYellow
                    else      -> null
                }
                val textColor = when {
                    selected  -> chipPalette.onAccent // solid accent chip — contrast text
                    isDefault -> defaultYellow        // yellow border chip — yellow text
                    else      -> chipNormal
                }
                val chip = TextView(activity).apply {
                    text = label
                    textSize = 13f
                    setTextColor(textColor)
                    setPadding((14 * density).toInt(), (6 * density).toInt(), (14 * density).toInt(), (6 * density).toInt())
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    lp.marginStart = if (index == 0) 0 else (6 * density).toInt()
                    layoutParams = lp
                    background = makeChipBg(density, fillColor = chipBgColor, strokeColor = chipStroke, palette = chipPalette)
                    setOnClickListener {
                        prefs.chatEmoteFps = value
                        dev.xacnio.kciktv.shared.ui.utils.EmoteManager.setChatEmoteFps(value)
                        renderFpsChips()
                    }
                }
                fpsOptions.addView(chip)
            }
        }
        renderBatteryFpsChipsAction = { renderFpsChips() }
        renderFpsChips()

        // Chat refresh rate — independent of the master; applied live to the flush loop.
        renderBatteryRefreshChipsAction = { renderRefreshRateChips(refreshOptions) }
        renderRefreshRateChips(refreshOptions)

        switchBadges.setOnCheckedChangeListener { _, isChecked ->
            prefs.subscriberBadgesAnimated = isChecked
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.setBadgesAnimated(isChecked)
        }

        switchChatEmotes.setOnCheckedChangeListener { _, isChecked ->
            prefs.chatEmotesAnimated = isChecked
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.setChatEmotesAnimated(isChecked)
            // Linked: the quick bar can't animate without chat emotes (shared master), so
            // turning chat emotes off also turns the quick bar off. Its listener applies it.
            if (!isChecked && switchQuickPanel.isChecked) {
                switchQuickPanel.isChecked = false
            }
            updateSubTogglesEnabled()
        }

        switchQuickPanel.setOnCheckedChangeListener { _, isChecked ->
            prefs.quickPanelEmotesAnimated = isChecked
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.quickPanelEmotesAnimated = isChecked
            // Rebind the quick bar so emotes switch between animated (shared) and static.
            activity.quickEmoteBarManager.updateQuickEmoteBar()
        }

        // --- Battery Saver effect toggles (gated by master) ---
        switchLimitQuality.setOnCheckedChangeListener { _, isChecked ->
            prefs.batterySaverLimitQuality = isChecked
            activity.playerManager.checkAndApplyQualityLimit()
        }

        switchSlowTimers.setOnCheckedChangeListener { _, isChecked ->
            prefs.batterySaverSlowTimers = isChecked
            chatUiManager.stopFlushing()
            chatUiManager.startFlushing()
            renderAppearanceRefreshChipsAction?.invoke()
            renderBatteryRefreshChipsAction?.invoke()
        }

        switchShimmer.setOnCheckedChangeListener { _, isChecked ->
            prefs.batterySaverDisableShimmer = isChecked
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.shimmerDisabled =
                prefs.lowBatteryModeEnabled && isChecked
        }

        switchPauseChatPip.setOnCheckedChangeListener { _, isChecked ->
            prefs.batterySaverPauseChatInPip = isChecked
        }

        // Master Battery Saver: gates all the sub-toggles (not FPS/refresh) and applies
        // every effect's live state.
        switchMaster.setOnCheckedChangeListener { _, isChecked ->
            prefs.lowBatteryModeEnabled = isChecked
            chatUiManager.stopFlushing()
            chatUiManager.startFlushing()
            activity.playerManager.checkAndApplyQualityLimit()
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.applyBatterySettings(
                masterEnabled = isChecked,
                chatEmotes = prefs.chatEmotesAnimated,
                badges = prefs.subscriberBadgesAnimated,
                quickPanel = prefs.quickPanelEmotesAnimated,
                chatEmoteFps = prefs.chatEmoteFps
            )
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.shimmerDisabled =
                isChecked && prefs.batterySaverDisableShimmer
            updateSubTogglesEnabled()
            activity.quickEmoteBarManager.updateQuickEmoteBar()
            renderAppearanceRefreshChipsAction?.invoke()
            renderBatteryRefreshChipsAction?.invoke()
        }
    }

    private fun makeChipBg(
        density: Float,
        fillColor: Int? = null,
        strokeColor: Int? = null,
        palette: AppThemePalette = ThemeEngine.resolve(activity, prefs)
    ): android.graphics.drawable.Drawable {
        val base = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = (20 * density)
            setColor(fillColor ?: palette.surfaceElevated)
            if (strokeColor != null) setStroke((2 * density).toInt(), strokeColor)
        }
        return android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(MaterialYouPalette.withAlpha(palette.textPrimary, 0.16f)),
            base,
            null
        )
    }

    fun applyThemeIfShowing() {
        val view = currentPanelView ?: return
        val palette = ThemeEngine.resolve(activity, prefs)
        applyPanelTheme(view, palette)
        renderBatteryFpsChipsAction?.invoke()
        renderAppearanceRefreshChipsAction?.invoke()
        renderBatteryRefreshChipsAction?.invoke()
        renderLandscapeChatModeAction?.invoke()
        if (currentPage == PAGE_ANIMATIONS) {
            setupAnimationSettings(view)
        }
    }

    private fun applyPanelTheme(view: View, palette: AppThemePalette) {
        val density = activity.resources.displayMetrics.density
        ThemeEngine.applyToViewTree(view, palette)
        if (palette.isMaterialYou) {
            val radius = 18f * density
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(MaterialYouPalette.withAlpha(palette.surface, 0.96f))
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, radius, radius, radius, radius)
            }
        } else {
            view.setBackgroundResource(R.drawable.bg_chat_settings_panel)
        }

        val trackTint = ThemeEngine.makeSwitchTrackTint(palette)
        val thumbTint = ThemeEngine.makeSwitchThumbTint(palette)
        val seekBarTint = ThemeEngine.makeSeekBarTint(palette)
        val dividerTint = ColorStateList.valueOf(palette.divider)
        fun applyTints(v: View) {
            when (v) {
                is SwitchCompat -> {
                    v.trackTintList = trackTint
                    v.thumbTintList = thumbTint
                }
                is SeekBar -> {
                    v.progressTintList = seekBarTint
                    v.thumbTintList = seekBarTint
                    v.progressBackgroundTintList = dividerTint
                }
                is android.view.ViewGroup -> {
                    for (i in 0 until v.childCount) {
                        applyTints(v.getChildAt(i))
                    }
                }
            }
        }
        applyTints(view)

        view.findViewById<ProgressBar>(R.id.profileLevelProgress)?.apply {
            progressTintList = ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList = dividerTint
        }

        if (prefs.isLoggedIn) {
            view.findViewById<TextView>(R.id.previewUsername)?.setTextColor(
                ThemeEngine.resolveChatterColor(profileSelectedColor, palette)
            )
            view.findViewById<RecyclerView>(R.id.rvProfileBadges)?.adapter?.notifyDataSetChanged()
            view.findViewById<LinearLayout>(R.id.globalBadgesContainer)?.let { container ->
                for (i in 0 until container.childCount) {
                    container.getChildAt(i)?.findViewById<View>(R.id.badgeSelectionOverlay)?.background =
                        ThemeEngine.makeRoundedBg(Color.TRANSPARENT, 4f, density, palette.accent, 2f)
                }
            }
        }

        listOf(
            R.id.textValueMessageSize,
            R.id.textValueEmoteSize,
            R.id.textValueMessageScale,
            R.id.textValueMessageSpacing,
            R.id.textValueChatHorizontalPadding,
            R.id.textValueQuickEmoteBarSize,
            R.id.textValueSideChatWidth,
            R.id.textValueChatOverlayOpacity,
            R.id.textValueChatOverlayEdgeMargin,
            R.id.textChatAnimationValue,
            R.id.textChatBlacklistWordsValue,
            R.id.textChatBlacklistUsersValue,
            R.id.textChatHighlightWordsValue
        ).forEach { id ->
            view.findViewById<TextView>(id)?.setTextColor(palette.accent)
        }
    }

    private fun showBlacklistEditorDialog(
        titleRes: Int,
        hintRes: Int,
        currentRaw: String,
        savedToastRes: Int = R.string.chat_blacklist_saved,
        clearedToastRes: Int = R.string.chat_blacklist_cleared,
        onSave: (String) -> Unit
    ) {
        val palette = ThemeEngine.resolve(activity, prefs)
        val density = activity.resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (12 * density).toInt()

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, (4 * density).toInt())
        }

        val editText = android.widget.EditText(activity).apply {
            setText(currentRaw)
            setSelection(currentRaw.length)
            hint = activity.getString(hintRes)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            minLines = 5
            maxLines = 10
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = GradientDrawable().apply {
                setColor(palette.surfaceInput)
                cornerRadius = 10f * density
                setStroke((1 * density).toInt().coerceAtLeast(1), palette.divider)
            }
            val innerPad = (12 * density).toInt()
            setPadding(innerPad, innerPad, innerPad, innerPad)
        }
        container.addView(editText)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(titleRes)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                onSave(editText.text?.toString()?.trim().orEmpty())
                android.widget.Toast.makeText(
                    activity,
                    savedToastRes,
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            .setNeutralButton(R.string.chat_blacklist_clear) { _, _ ->
                onSave("")
                android.widget.Toast.makeText(
                    activity,
                    clearedToastRes,
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()

        ThemeEngine.styleAlertDialog(dialog, palette)
    }

    private fun renderRefreshRateChips(container: LinearLayout) {
        container.removeAllViews()
        val density = activity.resources.displayMetrics.density
        val palette = ThemeEngine.resolve(activity, prefs)
        val defaultYellow = Color.parseColor("#FFD700")
        val chipNormal = palette.textSecondary
        val refreshDef = AppPreferences.CHAT_REFRESH_RATE_DEFAULT
        val refreshValues = listOf(
            activity.getString(R.string.chat_refresh_rate_instant) to ChatFlushPolicy.REFRESH_RATE_REALTIME_MS,
            "50" to 50L,
            "100" to 100L,
            "200" to 200L,
            "500" to 500L,
            "1000" to 1000L,
            "1500" to 1500L
        )
        val cur = prefs.chatRefreshRate
        val slowOn = prefs.lowBatteryModeEnabled && prefs.batterySaverSlowTimers
        refreshValues.forEachIndexed { index, (label, value) ->
            val isLocked1500 = value == 1500L && slowOn
            val selected = value == cur && !isLocked1500
            val isDefault = value == refreshDef && !selected && !isLocked1500
            val chipBgColor: Int = when {
                isLocked1500 -> Color.parseColor("#E53935")
                selected -> palette.accent
                else -> palette.surfaceElevated
            }
            val chipStroke: Int? = if (isDefault) defaultYellow else null
            val textColor = when {
                isLocked1500 -> Color.WHITE
                selected -> palette.onAccent
                isDefault -> defaultYellow
                else -> chipNormal
            }
            val chip = TextView(activity).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                setPadding(
                    (14 * density).toInt(),
                    (6 * density).toInt(),
                    (14 * density).toInt(),
                    (6 * density).toInt()
                )
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginStart = if (index == 0) 0 else (6 * density).toInt()
                layoutParams = lp
                background = makeChipBg(density, fillColor = chipBgColor, strokeColor = chipStroke, palette = palette)
                setOnClickListener {
                    if (isLocked1500) {
                        android.widget.Toast.makeText(
                            activity,
                            activity.getString(R.string.battery_refresh_locked_by_slow_timers),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }
                    prefs.chatRefreshRate = value
                    chatUiManager.stopFlushing()
                    chatUiManager.startFlushing()
                    renderAppearanceRefreshChipsAction?.invoke()
                    renderBatteryRefreshChipsAction?.invoke()
                }
            }
            container.addView(chip)
        }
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
            "rotate" -> activity.getString(R.string.animation_rotate)
            "zoom_out" -> activity.getString(R.string.animation_zoom_out)
            "swing" -> activity.getString(R.string.animation_swing)
            else -> activity.getString(R.string.animation_none)
        }
    }

    private fun formatWatchTime(totalXp: Int, xpToNextLevel: Int): String {
        val watchedMinutes = totalXp / 2
        val wHours = watchedMinutes / 60
        val wMins = watchedMinutes % 60
        val watchedStr = if (wHours > 0)
            activity.getString(R.string.watch_time_hours_minutes, wHours, wMins)
        else
            activity.getString(R.string.watch_time_minutes, watchedMinutes)

        val remainingMinutes = xpToNextLevel / 2
        val rHours = remainingMinutes / 60
        val rMins = remainingMinutes % 60
        val remainingStr = if (rHours > 0)
            activity.getString(R.string.time_to_level_up_hours_minutes, rHours, rMins)
        else
            activity.getString(R.string.time_to_level_up_minutes, remainingMinutes)

        return "$watchedStr  •  $remainingStr"
    }

    private fun applyLevelData(
        data: UserLevelData,
        levelCard: View,
        badgeView: ImageView,
        levelText: TextView,
        progressBar: ProgressBar,
        progressText: TextView,
        watchTimeText: TextView
    ) {
        levelText.text = activity.getString(R.string.level_format, data.level)
        progressBar.progress = data.progressPercent
        progressText.text = activity.getString(
            R.string.xp_progress_format,
            data.progressXp,
            data.progressXp + data.xpToNextLevel
        )
        watchTimeText.text = formatWatchTime(data.totalXp, data.xpToNextLevel)
        val badgeUrl = data.badge?.imageUrl
        if (!badgeUrl.isNullOrEmpty()) {
            Glide.with(activity).load(badgeUrl).into(badgeView)
        }
        levelCard.visibility = View.VISIBLE
    }

    private fun animateLevelUpdate(
        oldData: UserLevelData,
        newData: UserLevelData,
        levelCard: View,
        badgeView: ImageView,
        levelText: TextView,
        progressBar: ProgressBar,
        progressText: TextView,
        watchTimeText: TextView
    ) {
        levelCard.visibility = View.VISIBLE
        val leveledUp = newData.level > oldData.level

        val badgeUrl = newData.badge?.imageUrl
        if (!badgeUrl.isNullOrEmpty() && badgeUrl != oldData.badge?.imageUrl) {
            Glide.with(activity).load(badgeUrl).into(badgeView)
        }

        progressText.text = activity.getString(
            R.string.xp_progress_format,
            newData.progressXp,
            newData.progressXp + newData.xpToNextLevel
        )
        watchTimeText.text = formatWatchTime(newData.totalXp, newData.xpToNextLevel)

        if (leveledUp) {
            levelText.text = activity.getString(R.string.level_format, newData.level)

            ValueAnimator.ofInt(oldData.progressPercent, 100).apply {
                duration = 400
                interpolator = DecelerateInterpolator()
                addUpdateListener { progressBar.progress = it.animatedValue as Int }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        progressBar.progress = 0
                        ValueAnimator.ofInt(0, newData.progressPercent).apply {
                            duration = 600
                            interpolator = DecelerateInterpolator()
                            addUpdateListener { progressBar.progress = it.animatedValue as Int }
                            start()
                        }
                    }
                })
                start()
            }

            levelText.animate().scaleX(1.35f).scaleY(1.35f).setDuration(200).withEndAction {
                levelText.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
            }.start()
            badgeView.animate().scaleX(1.25f).scaleY(1.25f).setDuration(200).withEndAction {
                badgeView.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
            }.start()
        } else {
            levelText.text = activity.getString(R.string.level_format, newData.level)

            ValueAnimator.ofInt(oldData.progressPercent, newData.progressPercent).apply {
                duration = 600
                interpolator = DecelerateInterpolator()
                addUpdateListener { progressBar.progress = it.animatedValue as Int }
                start()
            }
        }
    }

    private class ProfileBadgeViewHolder(view: View) : RecyclerView.ViewHolder(view)
}
