/**
 * File: ChatUiManager.kt
 *
 * Description: Orchestrates the overall Chat UI within the MobilePlayerActivity.
 * It coordinates the RecyclerView, input area, interactions with other chat managers,
 * and handles the sending of messages and execution of chat commands.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.LinearLayoutManager
import dev.xacnio.kciktv.mobile.LoginActivity
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.model.*
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.databinding.ActivityMobilePlayerBinding
import dev.xacnio.kciktv.shared.ui.adapter.ChatAdapter
import dev.xacnio.kciktv.shared.ui.adapter.ChatQuoteFilter
import dev.xacnio.kciktv.shared.ui.adapter.ChatSizingMath
import dev.xacnio.kciktv.shared.ui.adapter.CommandSuggestionsAdapter
import dev.xacnio.kciktv.shared.ui.adapter.UserSuggestionAdapter
import dev.xacnio.kciktv.shared.ui.chat.ChatBlacklistPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatNoiseFilterPolicy
import kotlin.math.roundToInt
import com.google.android.material.snackbar.Snackbar
import dev.xacnio.kciktv.mobile.ui.dialog.LoyaltyPointsBottomSheet
import dev.xacnio.kciktv.shared.util.getLocalizedChatError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import dev.xacnio.kciktv.shared.data.model.ChatCommands
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.PinnedMessage
import dev.xacnio.kciktv.shared.ui.dialog.GiftShopBottomSheet
import dev.xacnio.kciktv.mobile.ui.chat.ChatEventHandler
import dev.xacnio.kciktv.shared.ui.chat.ChatFlushPolicy
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.util.ThermalMonitor

class ChatUiManager(
    private val activity: MobilePlayerActivity,
    private val binding: ActivityMobilePlayerBinding,
    private val prefs: AppPreferences,
    private val repository: ChannelRepository,
    private val chatStateManager: ChatStateManager,
    private val lifecycleScope: LifecycleCoroutineScope
) {
    private val TAG = "ChatUiManager"
    private val MENTION_SUGGESTION_LIMIT = 5
    private val mainHandler = Handler(Looper.getMainLooper())
    
    val chatAdapter: ChatAdapter
    private lateinit var commandSuggestionsAdapter: CommandSuggestionsAdapter
    private lateinit var userSuggestionAdapter: UserSuggestionAdapter
    private val activeChattersStore get() = activity.activeChattersStore

    internal var isChatAutoScrollEnabled = true
    private var clearedMessages = listOf<ChatMessage>()
    private var emoteNameToId = mapOf<String, String>() // This should be populated if needed
    private var newMessageCount = 0 // Count of new messages while scrolled up
    private var bufferCount = 0     // Count of messages currently in buffer
    private var lastItemCount = 0   // Track last item count to calculate batch sizes
    
    private val incomingMessageBuffer = java.util.Collections.synchronizedList(mutableListOf<ChatMessage>())
    var isChatUiPaused = false
    private var isFlushingActive = false
    private var isFlushScheduled = false
    private var isFlushFrameCallbackScheduled = false
    private var lastFlushUptimeMs = 0L
    private var lastJumpToBottomText: CharSequence? = null

    private val baseChatListPadding by lazy {
        intArrayOf(
            binding.chatRecyclerView.paddingLeft,
            binding.chatRecyclerView.paddingTop,
            binding.chatRecyclerView.paddingRight,
            binding.chatRecyclerView.paddingBottom
        )
    }

    init {
        chatAdapter = ChatAdapter(
            onReplyClick = { originalId -> scrollToRepliedMessage(originalId) },
            onSwipeToReply = { message -> prepareReply(message) },
            onEmoteClick = null,
            onMessageLongClick = { message -> copyMessageToClipboard(message) },
            onMessageClick = { message -> handleMessageClick(message) },
            onRestoreClick = { restoreClearedMessages() },
            onRestoreDismiss = { dismissRestoreButton() },
            onMessageAdded = { handleMessageAdded() },
            onEmptySpaceClick = { activity.handleScreenTap() },
            onClipUrlFound = { clipId -> fetchClipDetails(clipId) },
            onClipClick = { clipId -> handleClipClick(clipId) },
            onLoadMissedClick = { message -> handleLoadMissedClick(message) },
            onLoadMissedDismiss = { message -> handleLoadMissedDismiss(message) }
        ).apply {
            setChatTextSize(prefs.chatTextSize)
            setChatEmoteSize(prefs.chatEmoteSize)
            setChatMessageScale(prefs.chatMessageScale)
            setChatMessageSpacing(prefs.chatMessageSpacingDp)
            setChatHorizontalPadding(prefs.chatHorizontalPaddingDp)
            setShowTimestamps(prefs.chatShowTimestamps)
            setShowSeconds(prefs.chatShowSeconds)
            alternatingRowBackgroundEnabled = prefs.chatAlternatingRowsEnabled
            coloredMeEnabled = prefs.chatColoredMeEnabled
            setCurrentUser(prefs.username)
            setHighlightSettings(
                prefs.highlightOwnMessages,
                prefs.highlightMentions,
                prefs.highlightMods,
                prefs.highlightVips,
                prefs.highlightOg,
                prefs.chatUseNameColorForHighlight,
                prefs.highlightFillBackground,
                ChatNoiseFilterPolicy.parseHighlightWords(prefs.chatHighlightWords)
            )
            setQuoteFilters(
                ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords),
                ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers),
                prefs.chatHideBotsEnabled
            )
            val initPalette = ThemeEngine.resolve(activity, prefs)
            updatePalette(initPalette)
            // Note: chatAdapter is passed to ChatEventHandler in Activity logic, 
            // so we expose it here.
        }
    }

    fun setup() {
        setupRecyclerView()
        setupInputLogic()
        setupCommandSuggestions()
        setupUserSuggestions()
        setupClickListeners()
        setupCelebrationListeners()
        applyTheme(ThemeEngine.resolve(activity, prefs))
    }

    fun applyTheme(palette: AppThemePalette) {
        val density = activity.resources.displayMetrics.density
        val accentTint = ColorStateList.valueOf(palette.accent)

        ThemeEngine.applyToViewTree(binding.chatContainer, palette)
        ThemeEngine.applyToViewTree(binding.emotePanelContainer, palette)
        if (binding.emotePanelContainer.isVisible) {
            runCatching { activity.emotePanelManager.applyTheme(palette) }
        }
        chatAdapter.updatePalette(palette)

        binding.chatSendButton.background = ThemeEngine.makeRoundedBg(palette.accent, 22f, density)
        binding.chatSendButton.imageTintList = ColorStateList.valueOf(palette.onAccent)
        binding.chatSendLoading.indeterminateTintList = accentTint

        binding.chatLoginButton.setTextColor(palette.accent)

        val jumpBg = GradientDrawable(
            GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(
                MaterialYouPalette.withAlpha(palette.surface, 0.90f),
                MaterialYouPalette.withAlpha(palette.surfaceElevated, 0.90f)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * density
            setStroke(
                (1f * density).roundToInt().coerceAtLeast(1),
                MaterialYouPalette.withAlpha(palette.accent, 0.25f)
            )
        }
        binding.chatJumpToBottom.background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            jumpBg,
            null
        )
        binding.chatJumpToBottom.setTextColor(palette.textPrimary)
        TextViewCompat.setCompoundDrawableTintList(binding.chatJumpToBottom, accentTint)

        binding.chatModeIndicator.imageTintList = accentTint
        binding.chatSlowModeCountdown.setTextColor(palette.accent)
        binding.chatSlowModeCountdown.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(palette.surface)
            setStroke((2f * density).roundToInt().coerceAtLeast(1), palette.accent)
        }

        binding.loyaltyPointsIcon.imageTintList = accentTint
        binding.loyaltyPointsText.setTextColor(palette.accent)
        binding.loyaltyInfinityIcon.imageTintList = accentTint
        binding.floatingPointsText.setTextColor(palette.accent)

        binding.restorePinnedMessage.imageTintList = accentTint
        binding.restorePoll.imageTintList = accentTint
        binding.restorePrediction.imageTintList = accentTint
        binding.rewardQueueIcon.imageTintList = accentTint
        binding.modMenuButton.imageTintList = accentTint
        binding.pinnedHeaderIcon.imageTintList = accentTint
        binding.pinnedHeaderText.setTextColor(palette.accent)

        binding.chatStatusContainer.setBackgroundColor(MaterialYouPalette.withAlpha(palette.accent, 0.20f))
        binding.chatStatusIcon.imageTintList = accentTint
        binding.chatStatusText.setTextColor(palette.accent)
        if (binding.emptyChatText.isVisible && binding.emptyChatText.isClickable) {
            binding.emptyChatText.setTextColor(palette.accent)
        }
    }

    private fun setupRecyclerView() {
        // Snapshot XML baseline paddings (12dp horizontal, 8dp top/bottom) before any setVodMode call
        baseChatListPadding
        applyChatHorizontalPadding(prefs.chatHorizontalPaddingDp)
        val lowRamOrTv = activity.isTvOrLowRamDevice()
        binding.chatRecyclerView.apply {
            layoutManager = LinearLayoutManager(activity).apply {
                isItemPrefetchEnabled = true
                initialPrefetchItemCount = if (lowRamOrTv) 2 else 6
            }
            adapter = chatAdapter
            applyChatMessageAnimator()
            // chatRecyclerView is match_parent x match_parent inside chatListContainer;
            // adapter updates never alter its own bounds, so avoiding parent relayouts keeps 120Hz smooth.
            setHasFixedSize(true)
            setItemViewCacheSize(if (lowRamOrTv) 4 else 20)
            recycledViewPool.setMaxRecycledViews(0, if (lowRamOrTv) 10 else 30)
            // Allow animations to draw outside bounds (fixes slide_left visibility)
            clipChildren = false
            clipToPadding = false
        }
        
        val swipeCallback = ChatAdapter.SwipeToReplyCallback(chatAdapter, activity)
        val itemTouchHelper = androidx.recyclerview.widget.ItemTouchHelper(swipeCallback)
        itemTouchHelper.attachToRecyclerView(binding.chatRecyclerView)

        binding.chatRecyclerView.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: androidx.recyclerview.widget.RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                if (newState == androidx.recyclerview.widget.RecyclerView.SCROLL_STATE_DRAGGING) {
                    if (recyclerView.canScrollVertically(1)) {
                        if (isChatAutoScrollEnabled) {
                            // Just started scrolling up - reset counter
                            newMessageCount = 0
                        }
                        isChatAutoScrollEnabled = false
                        chatAdapter.isAutoScrollEnabled = false
                        updateJumpToBottomButton()
                    }
                    val layoutManager = recyclerView.layoutManager as? LinearLayoutManager
                    val firstVisible = layoutManager?.findFirstVisibleItemPosition() ?: -1
                    if (firstVisible >= 0 && firstVisible <= 5) {
                        loadOlderChatHistory()
                    }
                }
            }

            override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)

                if (dy < 0) {
                    if (isChatAutoScrollEnabled) {
                        isChatAutoScrollEnabled = false
                        chatAdapter.isAutoScrollEnabled = false
                    }
                    val layoutManager = recyclerView.layoutManager as? LinearLayoutManager
                    val firstVisible = layoutManager?.findFirstVisibleItemPosition() ?: -1
                    if (firstVisible >= 0 && firstVisible <= 5) {
                        loadOlderChatHistory()
                    }
                }

                if (!recyclerView.canScrollVertically(1)) {
                    if (!isChatAutoScrollEnabled) {
                        isChatAutoScrollEnabled = true
                        chatAdapter.isAutoScrollEnabled = true
                    }
                    newMessageCount = 0
                    if (binding.chatJumpToBottom.visibility != View.GONE) {
                        binding.chatJumpToBottom.visibility = View.GONE
                    }
                } else if (!isChatAutoScrollEnabled && binding.chatJumpToBottom.visibility != View.VISIBLE) {
                    updateJumpToBottomButton()
                }
            }
        })
        
        binding.chatJumpToBottom.setOnClickListener {
            isChatAutoScrollEnabled = true
            chatAdapter.isAutoScrollEnabled = true
            newMessageCount = 0
            scrollToBottom()
            binding.chatJumpToBottom.visibility = View.GONE
            
            // Fix theatre mode auto-collapse
            activity.fullscreenToggleManager.onChatJumpToBottomClicked()
        }
        
        binding.chatRecyclerView.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom < oldBottom && isChatAutoScrollEnabled) {
                scrollToBottom()
            }
        }
    }

    private fun applyChatMessageAnimator() {
        // We now handle animations directly in the adapter to ensure they only apply to truly new messages
        // and not every time the list refreshes or scrolls.
        val animKey = prefs.chatMessageAnimation
        chatAdapter.setAnimationType(animKey)
        
        // Disable default item animator to prevent conflicts and double animations
        binding.chatRecyclerView.itemAnimator = null
    }

    /**
     * Called from settings when the user changes the chat message animation type.
     */
    fun updateChatMessageAnimation() {
        applyChatMessageAnimator()
    }

    private fun setupInputLogic() {
        binding.chatInput.isEnabled = prefs.isLoggedIn
        binding.chatSendButton.isEnabled = prefs.isLoggedIn
        if (!prefs.isLoggedIn) {
            binding.chatInput.hint = activity.getString(R.string.login_to_chat)
        }

        binding.chatInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                activity.chatInputStateManager.updateInputState()
                // For now, let's call Activity method if it exists and exposes logic, otherwise replicate.
                // Activity's updateChatInputState is public/internal? It is currently internal from previous edit step?
                // Let's assume we can call it or replicate it. It depends on `isUserLockedByChatMode` which is in StateManager now.
                // The Activity likely has one.
                // Removed redundant call

                updateCommandSuggestions(s?.toString() ?: "")
                updateMentionSuggestions(s?.toString() ?: "", binding.chatInput.selectionStart)
                if (binding.chatErrorContainer.isVisible) {
                    binding.chatErrorContainer.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                updateSendButtonState()
                updateChatModeIndicators()
            }
        })

        binding.chatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendChatMessage()
                true
            } else false
        }
    }

    private fun updateSendButtonState() {
        activity.chatInputStateManager.updateInputState()
    }

    private fun setupCommandSuggestions() {
        commandSuggestionsAdapter = CommandSuggestionsAdapter { command ->
            val text = if (command.requiresArg) "/${command.name} " else "/${command.name}"
            binding.chatInput.setText(text)
            binding.chatInput.setSelection(text.length)
            binding.commandSuggestionsRecycler.visibility = View.GONE
        }
        // Initially set command adapter, but it will be swapped dynamically
        binding.commandSuggestionsRecycler.layoutManager = LinearLayoutManager(activity)
        binding.commandSuggestionsRecycler.adapter = commandSuggestionsAdapter
    }

    private fun setupUserSuggestions() {
        userSuggestionAdapter = UserSuggestionAdapter { username ->
            completeMention(username)
        }
    }

    private fun showChatError(message: String) {
        binding.chatErrorText.text = message
        binding.chatErrorContainer.visibility = View.VISIBLE
        chatStateManager.currentChatErrorMessage = message
    }

    private fun setupClickListeners() {
        val openLogin = View.OnClickListener {
            activity.startActivity(Intent(activity, LoginActivity::class.java))
        }
        binding.chatLoginButton.setOnClickListener(openLogin)
        binding.chatLoginOverlay.setOnClickListener(openLogin)

        binding.chatSendButton.setOnClickListener {
            sendChatMessage()
        }

        binding.chatSettingsButton.setOnClickListener {
            activity.showChatSettingsSheet()
        }
        
        binding.chatErrorClose.setOnClickListener {
            chatStateManager.currentChatErrorMessage = null
            binding.chatErrorContainer.visibility = View.GONE
        }

        binding.chatEmoteButton.setOnClickListener {
            toggleEmotePanel()
        }

        binding.chatInput.setOnClickListener {
            if (binding.emotePanelContainer.isVisible) activity.emotePanelManager.toggleEmotePanel(showKeyboardOnClose = false)
        }
        
        binding.chatInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && binding.emotePanelContainer.isVisible) activity.emotePanelManager.toggleEmotePanel(showKeyboardOnClose = false)
        }

        binding.chatRecyclerView.setOnTouchListener { view, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                if (binding.emotePanelContainer.isVisible) binding.emotePanelContainer.visibility = View.GONE
                if (binding.chatInput.hasFocus()) {
                    val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(activity.currentFocus?.windowToken ?: binding.chatInput.windowToken, 0)
                    binding.chatInput.clearFocus()
                }
            } else if (event.action == android.view.MotionEvent.ACTION_UP) {
                view.performClick()
            }
            false
        }
        
        // Loyalty Points & Store
        binding.loyaltyPointsText.text = "0"
        
        binding.loyaltyPointsButton.setOnClickListener {
              try {
                  val channel = activity.currentChannel
                  val slug = channel?.slug ?: return@setOnClickListener
                  val sheet = LoyaltyPointsBottomSheet.newInstance(slug)
                  sheet.show(activity.supportFragmentManager, "LoyaltyPointsBottomSheet")
              } catch (e: Exception) {
                  e.printStackTrace()
              }
        }
        
        binding.loyaltyStoreButton.setOnClickListener {
            try {
                val channelId = activity.currentChannel?.id?.toLongOrNull() ?: 0L
                if (channelId == 0L) return@setOnClickListener
                
                val sheet = dev.xacnio.kciktv.shared.ui.dialog.GiftShopBottomSheet.newInstance(channelId)
                sheet.show(activity.supportFragmentManager, "GiftShopBottomSheet")
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        binding.chatModeIndicator.setOnClickListener { view ->
            showChatModeTooltip(view)
        }

        binding.emptyChatText.setOnClickListener {
            if (ChatHistoryPaginator.canLoadMoreFromEmptyState(
                    itemCount = chatAdapter.itemCount,
                    hasMoreHistory = hasMoreHistory,
                    lastRequestedCursor = lastRequestedCursor,
                    isHistoryLoading = isHistoryLoading
                )
            ) {
                loadOlderChatHistory()
            }
        }
    }
    
    private fun showChatModeTooltip(anchorView: View) {
        val room = chatStateManager.currentChatroom
        val sb = StringBuilder()
        
        // Slow Mode
        if (room?.slowMode == true) {
             val interval = room.slowModeInterval ?: 0
             if (chatStateManager.isModeratorOrOwner) {
                 sb.append(activity.getString(R.string.slow_mode_exempt, interval) + "\n")
             } else {
                 sb.append(activity.getString(R.string.slow_mode_active, interval) + "\n")
             }
        }
        
        // Sub Only
        if (room?.subscribersMode == true) {
             sb.append(activity.getString(R.string.subscribers_only_mode) + "\n")
        }
        
        // Follow Only
        if (room?.followersMode == true) {
             val minDur = room.followersMinDuration ?: 0
             if (minDur > 0) {
                 sb.append(activity.getString(R.string.followers_only_mode_min, minDur) + "\n")
             } else {
                 sb.append(activity.getString(R.string.followers_only_mode) + "\n")
             }
        }
        
        // Emote Only
        if (room?.emotesMode == true) {
             sb.append(activity.getString(R.string.emotes_only_mode) + "\n")
        }
        
        val message = sb.toString().trim()
        if (message.isEmpty()) return

        val context = activity
        val palette = ThemeEngine.resolve(context, prefs)
        val density = context.resources.displayMetrics.density
        val popupView = android.widget.TextView(context).apply {
            text = message
            setTextColor(palette.textPrimary)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
            if (palette.isMaterialYou) {
                background = ThemeEngine.makeRoundedBg(palette.surfaceElevated, 6f, density, palette.divider, 1f)
            } else {
                setBackgroundResource(R.drawable.bg_tooltip)
            }
            setPadding(24, 16, 24, 16) // Padding in pixels
            elevation = 10f
        }
        
        val popupWindow = android.widget.PopupWindow(
            popupView, 
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )
        popupWindow.isOutsideTouchable = true
        popupWindow.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        
        popupView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val popupWidth = popupView.measuredWidth
        val popupHeight = popupView.measuredHeight
        
        val location = IntArray(2)
        anchorView.getLocationOnScreen(location)
        
        val x = location[0] + (anchorView.width / 2) - (popupWidth / 2)
        val y = location[1] - popupHeight - 20 // 20px above icon
        
        popupWindow.showAtLocation(anchorView, android.view.Gravity.NO_GRAVITY, x, y)
    }
    
    fun updateChatModeIndicators() {
        val text = binding.chatInput.text?.toString() ?: ""
        
        if (text.isNotEmpty() || !activity.chatInputResponsiveController.allowModeIndicator) {
            binding.chatModeIndicator.visibility = View.GONE
            return
        }

        val room = chatStateManager.currentChatroom
        val isSlow = room?.slowMode == true
        val isSub = room?.subscribersMode == true
        val isFollow = room?.followersMode == true
        val isEmote = room?.emotesMode == true

        // Determine the appropriate icon
        // Priority: Sub > Emote > Follow for mode type
        val iconRes: Int = when {
            // Combined icons (Slow + Mode) - priority order
            isSlow && isSub -> R.drawable.ic_slow_mode_indicator_subsonly
            isSlow && isEmote -> R.drawable.ic_slow_mode_indicator_emotesonly
            isSlow && isFollow -> R.drawable.ic_slow_mode_indicator_followersonly
            // Slow Mode only
            isSlow -> R.drawable.ic_slow_mode_indicator
            // Single mode icons - priority order
            isSub -> R.drawable.ic_subsonly
            isEmote -> R.drawable.ic_emotesonly
            isFollow -> R.drawable.ic_followersonly
            // Nothing active
            else -> 0
        }
        
        if (iconRes != 0) {
            binding.chatModeIndicator.setImageResource(iconRes)
            binding.chatModeIndicator.visibility = View.VISIBLE
        } else {
            binding.chatModeIndicator.visibility = View.GONE
        }
    }

    private fun currentDestination(): ChatSendDestination? {
        val slug = activity.currentChannel?.slug ?: return null
        val session = activity.sessionManager
        val generation = session.currentSessionGeneration
        return chatStateManager.sendDestination(generation, session.isSessionActive(generation, slug))
    }

    fun sendChatMessage(
        overrideMessage: String? = null,
        allowCommands: Boolean = true,
        preserveReplyAndCelebration: Boolean = false
    ) {
        val isOverride = overrideMessage != null
        val useReplyAndCelebration = !preserveReplyAndCelebration
        val existingInput = binding.chatInput.text?.toString() ?: ""
        val hasExistingDraft = isOverride && existingInput.isNotBlank()
        var message = overrideMessage ?: existingInput
        
        // Celebration: If empty, send default emote
        if (useReplyAndCelebration && isCelebrationMode && message.trim().isEmpty()) {
            message = "🎉"
        }

        val destination = when (
            ChatSendPolicy.resolveSendAction(
                message = message,
                allowCommands = allowCommands,
                isKnownCommand = ::isInputACommand,
                hasExistingDraft = hasExistingDraft
            )
        ) {
            ChatSendAction.IGNORE_EMPTY -> return
            ChatSendAction.EXECUTE_COMMAND -> {
                if (currentDestination() == null) return
                executeCommand(message)
                return
            }
            ChatSendAction.INSERT_INTO_EDITOR -> {
                insertCopiedCommandIntoEditor(message)
                if (!prefs.chatNoCopyToastEnabled) {
                    AppToast.makeText(activity, activity.getString(R.string.message_copied), Toast.LENGTH_SHORT).show()
                }
                return
            }
            ChatSendAction.KEEP_DRAFT_COPIED_ONLY -> {
                showDraftPreservedForCopiedCommand(message)
                return
            }
            // Leave the draft, reply and celebration intact until the room is known.
            ChatSendAction.SEND_MESSAGE -> currentDestination() ?: return
        }
        val chatroomId = destination.chatroomId

        // Client-side slow mode check
        if (chatStateManager.isSlowModeActive()) return

        // Check if user is mod/owner (exempt from restrictions)
        val isModOrOwner = chatStateManager.isModeratorOrOwner
        
        // Check follower requirement
        val room = chatStateManager.currentChatroom
        if (!isModOrOwner && room?.followersMode == true) {
            val isFollowing = chatStateManager.isFollowingCurrentChannel
            val followingSince = chatStateManager.followingSince
            val followersMinDuration = room.followersMinDuration ?: 0
            
            val followDurationMinutes: Long = if (isFollowing && followingSince != null) {
                dev.xacnio.kciktv.shared.util.IsoTimeUtils.minutesSinceIso(followingSince)
            } else {
                0L
            }
            
            val meetsFollowRequirement = isFollowing && (followersMinDuration == 0 || followDurationMinutes >= followersMinDuration)
            
            if (!meetsFollowRequirement) {
                AppToast.makeText(activity, activity.getString(R.string.chat_error_followers_only), Toast.LENGTH_SHORT).show()
                return
            }
        }
        
        // Check subscriber requirement
        if (!isModOrOwner && room?.subscribersMode == true) {
            if (!chatStateManager.isSubscribedToCurrentChannel) {
                AppToast.makeText(activity, activity.getString(R.string.chat_error_subscribers_only), Toast.LENGTH_SHORT).show()
                return
            }
        }

        // Emote processing would go here if needed (Activity had simple mapping code)
        // Ignoring complicated emote map construction for now as it relies on emoteNameToId which is seemingly empty in Activity snippet
        // or populated elsewhere. Activity snippet showed "emoteNameToId[word]" usage.
        // I'll keep the logic simple or assume it's passed.
        // For line reduction, we can assume bare text sending or implement later.
        // Let's implement basic emoji tagging if map was available, but since I can't see where it's populated,
        // I will copy the logic but emoteNameToId will be empty.

        // Emote processing and Recent Emote Tracking
        val usedEmotes = mutableListOf<dev.xacnio.kciktv.shared.data.model.Emote>()

        // Use a simpler regex or manual parsing for reliability
        val words = message.split(" ")
        val processedWords = words.map { word ->
            if (word.startsWith("[emote:") && word.endsWith("]")) {
                // Case 1: Tagged emote (e.g. from clipboard or suggestion) -> [emote:123:Name]
                try {
                    val parts = word.removePrefix("[emote:").removeSuffix("]").split(":")
                    if (parts.size >= 2) {
                        val id = parts[0].toLongOrNull()
                        val name = parts[1]
                        if (id != null) {
                             usedEmotes.add(dev.xacnio.kciktv.shared.data.model.Emote(id, null, name))
                        }
                    }
                } catch(e: Exception) {
                    // Ignore parse errors
                }
                word
            } else {
                // Case 2: Typed emote name (e.g. KEKW) -> Check map
                val emoteId = emoteNameToId[word]
                if (emoteId != null) {
                     val idLong = emoteId.toLongOrNull()
                     if (idLong != null) {
                         usedEmotes.add(dev.xacnio.kciktv.shared.data.model.Emote(idLong, null, word))
                     }
                     "[emote:$emoteId:$word]"
                } else word
            }
        }
        
        // Add collected emotes to Quick Emote Bar history
        usedEmotes.distinctBy { it.id }.forEach { 
             try {
                 activity.quickEmoteBarManager.addRecentEmote(it)
             } catch(e: Exception) {
                 e.printStackTrace()
             }
        }
        
        message = joinPreservingEmoteRuns(processedWords)
        message = message.trim()
        
        val token = prefs.authToken ?: return
        val messageRef = System.currentTimeMillis().toString()
        
        // Celebration Interception
        if (useReplyAndCelebration && isCelebrationMode && currentCelebration != null && currentCelebrationSlug != null) {
             val celebrationId = currentCelebration!!.id

             // Consume immediately with message
             lifecycleScope.launch {
                 if (destination != currentDestination()) return@launch
                 val originalText = message
                 
                 // Optimistic or waiting? Let's clear input first
                 if (!isOverride) {
                    binding.chatInput.text?.clear()
                 }
                 exitCelebrationMode()
                 
                 // Perform generic action with message
                 val result = repository.performCelebrationAction(chatroomId, celebrationId, "consume", message, token)
                 if (destination != currentDestination()) return@launch
                 
                 result.onFailure { _ ->
                     // If failed, restore the message to input so user doesn't lose it
                     if (!isOverride) {
                         binding.chatInput.setText(originalText)
                         try {
                             binding.chatInput.setSelection(originalText.length)
                         } catch (e: Exception) {}
                     }
                     // Show error
                     activity.addSystemMessage(activity.getString(R.string.error_generic), R.drawable.ic_error)
                     
                     // Improve: Re-enter celebration mode so they can try again immediately?
                     // For now, allow them to initiate again via the restored button.
                 }
             }
             return
        }

        if (!isOverride) {
            binding.chatInput.text?.clear()
            binding.chatInput.clearFocus()
            // Hide keyboard
            val imm = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(binding.chatInput.windowToken, 0)
        }

        // === Synchronous: Show local message IMMEDIATELY on main thread ===
        val sender = chatStateManager.currentUserSender ?: ChatSender(0, prefs.username ?: "Me", "#53fc18", emptyList())
        
        val replyId = if (useReplyAndCelebration) chatStateManager.currentReplyMessageId else null
        val replyMessage = if (replyId != null) chatAdapter.currentList.find { it.id == replyId } else null

        val localMessage = ChatMessage(
            id = "local_$messageRef",
            content = message,
            sender = sender,
            messageRef = messageRef,
            status = MessageStatus.SENDING,
            createdAt = System.currentTimeMillis(),
            metadata = if (replyId != null) ChatMetadata(
                originalSender = replyMessage?.sender,
                originalMessageContent = replyMessage?.content,
                originalMessageId = replyId
            ) else null
        )
        // Add directly to chat adapter for instant display (bypass buffer/flush path)
        chatAdapter.addMessages(listOf(localMessage), onCommit = {
            handleMessageAdded()
            if (binding.chatRecyclerView.visibility != View.VISIBLE) {
                binding.chatRecyclerView.visibility = View.VISIBLE
            }
            binding.emptyChatText.visibility = View.GONE
        })
        
        binding.emptyChatText.visibility = View.GONE
        if (binding.chatRecyclerView.visibility != View.VISIBLE) {
            binding.chatRecyclerView.visibility = View.VISIBLE
        }
        
        chatStateManager.onMessageSent(messageRef)

        if (!isOverride) {
            activity.chatInputResponsiveController.reapply()
        }

        if (replyId != null) cancelReply()

        // === Async: Send API request in background without blocking ===
        lifecycleScope.launch {
            if (destination != currentDestination()) return@launch
            val result = repository.sendChatMessage(token, chatroomId, message, messageRef, replyMessage)
            if (destination != currentDestination()) return@launch
            
            if (result.isSuccess) {
                // Log analytics event (anonymous - just counts, no content)
                activity.analytics.logChatMessageSent()
                
                // Update timestamp from server response if available for accurate slow mode
                result.getOrNull()?.let { serverMessage ->
                    if (serverMessage.createdAt > 0) {
                        chatStateManager.updateLastMessageSent(serverMessage.createdAt)
                    }
                }

                chatAdapter.updateMessageStatus(messageRef, MessageStatus.SENT)
                activity.currentChannel?.id?.toLongOrNull()?.let { activity.chatIdentityManager.randomizeNameColorAfterMessage(it) }
            } else {
                chatAdapter.updateMessageStatus(messageRef, MessageStatus.FAILED)
                result.onFailure { e ->
                    val errorCode = e.message ?: "Unknown"
                    val errorMessage = activity.getLocalizedChatError(errorCode)
                    
                    if (errorCode == "BANNED_USER_ERROR") {
                        chatStateManager.setBanStatus(true, false, 0)
                        activity.updateChatLoginState()
                    }
                    
                    chatStateManager.currentChatErrorMessage = errorMessage
                    binding.chatErrorText.text = errorMessage
                    binding.chatErrorContainer.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun insertCopiedCommandIntoEditor(message: String) {
        binding.chatInput.setText(message)
        binding.chatInput.setSelection(binding.chatInput.text?.length ?: 0)
        binding.chatInput.requestFocus()
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.chatInput, InputMethodManager.SHOW_IMPLICIT)
        updateSendButtonState()
        activity.chatInputResponsiveController.reapply()
    }

    private fun showDraftPreservedForCopiedCommand(copiedCommand: String) {
        val copiedLabel = activity.getString(R.string.diag_copied)
        try {
            val snackbar = Snackbar.make(binding.chatContainer, copiedLabel, Snackbar.LENGTH_LONG)
                .setAction(android.R.string.paste) {
                    insertCopiedCommandIntoEditor(copiedCommand)
                }
                .setActionTextColor(ThemeEngine.resolve(activity, prefs).accent)
            if (binding.chatInputContainer.isVisible && binding.chatInputContainer.isAttachedToWindow) {
                snackbar.anchorView = binding.chatInputContainer
            }
            snackbar.show()
        } catch (_: Exception) {
            AppToast.makeText(activity, copiedLabel, Toast.LENGTH_SHORT).show()
        }
    }

    // --- Private Helpers ---
    fun forceScrollToBottomIfEnabled() {
        if (isChatAutoScrollEnabled) {
            // Use post to allow layout to settle if called during layout change
            binding.chatRecyclerView.postDelayed({
                scrollToBottom()
            }, 100)
        }
    }

    private fun fetchClipDetails(clipId: String) {
        lifecycleScope.launch {
            try {
                val result = repository.getClipPlayDetails(clipId)
                result.getOrNull()?.clip?.let { clip ->
                    val channelName = clip.channel?.username ?: clip.creator?.username ?: "Unknown"
                    val channelAvatar = clip.channel?.profilePicture ?: clip.creator?.profilePicture
                    
                    // Run on main thread to update UI
                    mainHandler.post {
                        chatAdapter.updateClipInfo(
                            clipId = clipId, 
                            title = clip.title ?: "", 
                            thumbnail = clip.thumbnailUrl ?: "",
                            channelName = channelName,
                            channelAvatar = channelAvatar,
                            views = clip.viewCount ?: 0,
                            duration = clip.duration ?: 0
                        )
                    }
                }
            } catch (e: Exception) {
                // Ignore errors
            }
        }
    }

    private fun scrollToBottom() {
        if (chatAdapter.itemCount > 0) {
            val lm = binding.chatRecyclerView.layoutManager as? LinearLayoutManager
            lm?.scrollToPositionWithOffset(chatAdapter.itemCount - 1, 0)
        }
    }

    private fun handleClipClick(clipId: String) {
        activity.vodManager.playClipById(clipId)
    }

    /**
     * Rejoins the outgoing message, dropping the space only between two adjacent emote tags so a
     * run of them renders as one unbroken strip. Runs after words are turned into
     * [emote:id:name] tags, since that's what makes an emote recognisable here.
     */
    private fun joinPreservingEmoteRuns(words: List<String>): String {
        fun isEmoteTag(word: String) = word.startsWith("[emote:") && word.endsWith("]")

        val builder = StringBuilder()
        words.forEachIndexed { index, word ->
            if (index > 0) {
                val previous = words[index - 1]
                // Empty entries come from runs of spaces the user actually typed; leave those be.
                val bothEmotes = isEmoteTag(previous) && isEmoteTag(word)
                if (!bothEmotes) builder.append(' ')
            }
            builder.append(word)
        }
        return builder.toString()
    }

    private fun scrollToRepliedMessage(originalId: String) {
        val position = chatAdapter.currentList.indexOfFirst { it.id == originalId }
        if (position != -1) {
            binding.chatRecyclerView.smoothScrollToPosition(position)
            chatAdapter.highlightMessage(originalId)
        }
    }

    private fun prepareReply(message: ChatMessage) {
        if (!prefs.isLoggedIn) return
        chatStateManager.currentReplyMessageId = message.id
        chatStateManager.currentReplyMessage = message
        
        binding.replyContainer.visibility = View.VISIBLE
        binding.replyUsername.text = activity.getString(R.string.replying_to, message.sender.username)
        // binding.replyMessage.text = message.content
        binding.replyCloseButton.setOnClickListener { cancelReply() }
        
        binding.chatInput.requestFocus()
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.chatInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun cancelReply() {
        chatStateManager.currentReplyMessageId = null
        chatStateManager.currentReplyMessage = null
        binding.replyContainer.visibility = View.GONE
    }
    
    private fun copyMessageToClipboard(message: ChatMessage) {
        try {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Kick Message", message.content)
            clipboard.setPrimaryClip(clip)
            if (!prefs.chatNoCopyToastEnabled) {
                AppToast.makeText(activity, activity.getString(R.string.message_copied), Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy message", e)
        }
    }
    
    private fun showCommandLoading(show: Boolean) {
        binding.chatSendLoading.visibility = if (show) View.VISIBLE else View.GONE
        binding.chatInput.isEnabled = !show
        activity.chatInputResponsiveController.reapply()
    }

    private fun handleMessageClick(message: ChatMessage) {
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEmotePanelOpen = binding.emotePanelContainer.visibility == View.VISIBLE
        val isKeyboardOpen = binding.chatInput.hasFocus()

        if (isEmotePanelOpen || isKeyboardOpen) {
            binding.emotePanelContainer.visibility = View.GONE
            imm.hideSoftInputFromWindow(binding.chatInput.windowToken, 0)
            binding.chatInput.clearFocus()
        } else {
            activity.showMessageActionsSheet(message)
        }
    }
    
    private fun restoreClearedMessages() {
        if (clearedMessages.isNotEmpty()) {
            val messagesToRestore = filterBlacklistedMessages(clearedMessages)
            clearedMessages = emptyList()
            chatAdapter.clearMessages()
            if (messagesToRestore.isNotEmpty()) {
                chatAdapter.addMessages(messagesToRestore)
                if (isChatAutoScrollEnabled) {
                    binding.chatRecyclerView.postDelayed({
                        scrollToBottom()
                    }, 50)
                }
            }
        }
    }
    
    private fun dismissRestoreButton() {
        // Discard cleared messages and remove restore button from chat
        clearedMessages = emptyList()
        val currentList = chatAdapter.currentList.toMutableList()
        val restoreButtonIndex = currentList.indexOfFirst { it.type == MessageType.RESTORE_BUTTON }
        if (restoreButtonIndex >= 0) {
            currentList.removeAt(restoreButtonIndex)
            chatAdapter.submitList(currentList)
        }
    }
    
    private fun handleMessageAdded() {
        val totalItems = chatAdapter.itemCount
        
        // Ensure empty state is hidden when any message (including system msg) is added
        if (totalItems > 0) {
            if (binding.emptyChatText.visibility != View.GONE) {
                binding.emptyChatText.visibility = View.GONE
            }
            if (binding.chatRecyclerView.visibility != View.VISIBLE) {
                binding.chatRecyclerView.visibility = View.VISIBLE
            }
        }
        
        // Calculate how many messages were added (diff)
        var added = 1
        if (lastItemCount > 0 && totalItems > lastItemCount) {
             added = totalItems - lastItemCount
        }
        lastItemCount = totalItems
        
        val lastMessage = chatAdapter.currentList.lastOrNull()

        val isOwnMessage = lastMessage?.sender?.username?.equals(prefs.username, ignoreCase = true) == true
        
        val shouldScroll = isOwnMessage || isChatAutoScrollEnabled
        
        if (shouldScroll) {
            scrollToBottom()
        } else {
            // User is scrolled up - increment new message counter
            newMessageCount += added
            updateJumpToBottomButton()
        }
    }

    fun updateBufferCount(count: Int) {
        if (bufferCount == count) return
        bufferCount = count
        if (!isChatAutoScrollEnabled) {
            updateJumpToBottomButton()
        }
    }
    
    private fun updateJumpToBottomButton() {
        val totalCount = newMessageCount + bufferCount
        val desiredText: String = if (totalCount > 0) {
            val countText = if (totalCount > 99) "99+" else totalCount.toString()
            activity.getString(R.string.chat_new_messages_count, countText)
        } else {
            activity.getString(R.string.chat_jump_to_bottom)
        }
        if (lastJumpToBottomText != desiredText || binding.chatJumpToBottom.text != desiredText) {
            lastJumpToBottomText = desiredText
            binding.chatJumpToBottom.text = desiredText
        }
        if (binding.chatJumpToBottom.visibility != View.VISIBLE) {
            binding.chatJumpToBottom.visibility = View.VISIBLE
        }
    }

    private fun updateCommandSuggestions(input: String) {
        if (input.startsWith("/")) {
            val matchingCommands = dev.xacnio.kciktv.shared.data.model.ChatCommands.findMatchingCommands(input, chatStateManager.isModeratorOrOwner)
            if (matchingCommands.isNotEmpty() && input.length <= 20) {
                commandSuggestionsAdapter.updateCommands(matchingCommands)
                binding.commandSuggestionsRecycler.adapter = commandSuggestionsAdapter
                binding.commandSuggestionsRecycler.visibility = View.VISIBLE
            } else {
                binding.commandSuggestionsRecycler.visibility = View.GONE
            }
        } else {
             // If not a command, we might be showing mentions, so don't hide blindly unless mentions logic handles it
             // Current logic calls updateMentionSuggestions right after this, so we rely on that for hiding if needed
             // But to avoid flicker:
             if (binding.commandSuggestionsRecycler.adapter == commandSuggestionsAdapter) {
                 binding.commandSuggestionsRecycler.visibility = View.GONE
             }
        }
    }
    
    private fun updateMentionSuggestions(input: String, cursor: Int) {
        val wordRange = getWordRangeAtCursor(input, cursor)
        val word = if (wordRange != null) input.substring(wordRange.first, wordRange.second) else ""
        
        if (word.startsWith("@")) {
            val query = word.substring(1).lowercase()

            // Build candidates list: Recent chatters (newest first) + Channel Owner at the bottom
            val recents = activeChattersStore.mentionCandidates(query, MENTION_SUGGESTION_LIMIT)
            val owner = activity.currentChannel?.username ?: activity.currentChannel?.slug

            val ownerMatches = !owner.isNullOrEmpty() &&
                owner.lowercase().startsWith(query) &&
                recents.none { it.equals(owner, ignoreCase = true) }
            val candidates = if (ownerMatches) recents + owner!! else recents

            val matches = candidates.take(MENTION_SUGGESTION_LIMIT)

            if (matches.isNotEmpty()) {
                userSuggestionAdapter.updateUsers(matches)
                binding.commandSuggestionsRecycler.adapter = userSuggestionAdapter
                binding.commandSuggestionsRecycler.visibility = View.VISIBLE
            } else {
                binding.commandSuggestionsRecycler.visibility = View.GONE
            }
        } else {
            // Only hide if we are currently showing mentions (to avoid hiding command suggestions if logic overlaps)
            // But since commands start with / and mentions with @, they shouldn't overlap.
             if (binding.commandSuggestionsRecycler.adapter == userSuggestionAdapter) {
                 binding.commandSuggestionsRecycler.visibility = View.GONE
             }
        }
    }
    
    private fun completeMention(username: String) {
        val fullText = binding.chatInput.text?.toString() ?: ""
        val cursor = binding.chatInput.selectionStart
        val range = getWordRangeAtCursor(fullText, cursor) ?: return
        
        val newText = fullText.replaceRange(range.first, range.second, "@$username ")
        binding.chatInput.setText(newText)
        binding.chatInput.setSelection(range.first + username.length + 2) // @ + name + space
        
        binding.commandSuggestionsRecycler.visibility = View.GONE
    }

    fun appendMention(username: String) {
        val currentText = binding.chatInput.text?.toString() ?: ""
        val newText = if (currentText.isEmpty() || currentText.endsWith(" ")) {
            "$currentText@$username "
        } else {
            "$currentText @$username "
        }
        binding.chatInput.setText(newText)
        binding.chatInput.setSelection(newText.length)
        
        binding.chatInput.requestFocus()
        binding.chatInput.postDelayed({
            val imm = binding.chatInput.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.chatInput, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }
    
    private fun getWordRangeAtCursor(text: String, cursor: Int): Pair<Int, Int>? {
        if (cursor < 0 || cursor > text.length) return null
        
        // Find start
        var start = cursor
        while (start > 0 && !text[start - 1].isWhitespace()) {
            start--
        }
        
        // Find end
        var end = cursor
        while (end < text.length && !text[end].isWhitespace()) {
            end++
        }
        
        if (start < end) return Pair(start, end)
        return null
    }

    private fun isInputACommand(input: String): Boolean {
        val trimmed = input.trim()
        if (!trimmed.startsWith("/")) return false
        val commandName = trimmed.split(" ", limit = 2)[0].drop(1).lowercase()
        val allCommands = dev.xacnio.kciktv.shared.data.model.ChatCommands.getCommandsForUser(chatStateManager.isModeratorOrOwner)
        return allCommands.any { it.name == commandName }
    }

    private fun executeCommand(input: String) {
        val parts = input.trim().split(" ", limit = 2)
        val commandName = parts[0].drop(1).lowercase()
        val argument = if (parts.size > 1) parts[1] else null
        
        val channelSlug = activity.currentChannel?.slug ?: return
        val token = prefs.authToken ?: return
        
        if (commandName == "user" && !argument.isNullOrEmpty()) {
            val username = argument.trim().removePrefix("@")
            val dummySender = ChatSender(0, username, null, null)
            activity.showUserActionsSheet(dummySender)
            binding.chatInput.text?.clear()
            binding.commandSuggestionsRecycler.visibility = View.GONE
            return
        }

        if (commandName == "poll") {
            activity.overlayManager.openCreatePollSheet()
            binding.chatInput.text?.clear()
            binding.commandSuggestionsRecycler.visibility = View.GONE
            return
        }

        if (commandName == "prediction") {
            activity.overlayManager.openPredictionSheet()
            binding.chatInput.text?.clear()
            binding.commandSuggestionsRecycler.visibility = View.GONE
            return
        }

        if (commandName == "category") {
            activity.modActionsManager.openCategoryPicker()
            binding.chatInput.text?.clear()
            binding.commandSuggestionsRecycler.visibility = View.GONE
            return
        }

        if (commandName == "ban" || commandName == "unban" || commandName == "timeout") {
            if (argument.isNullOrBlank()) {
                showChatError("Input a username")
                return
            }

            lifecycleScope.launch {
                val argParts = argument.trim().split(" ", limit = 2)
                val targetUsername = argParts[0].removePrefix("@")
                val extraArg = if (argParts.size > 1) argParts[1] else null

                showCommandLoading(true)
                try {
                    val response = when (commandName) {
                        "ban" -> {
                            val json = JSONObject().put("banned_username", targetUsername).put("permanent", true)
                            extraArg?.let { json.put("reason", it) }
                            RetrofitClient.channelService.banUser(channelSlug, "Bearer $token", json.toString().toRequestBody("application/json".toMediaType()))
                        }
                        "unban" -> {
                            RetrofitClient.channelService.unbanUser(channelSlug, targetUsername, "Bearer $token")
                        }
                        "timeout" -> {
                            // Default 10 mins if not specified, otherwise parse
                            val duration = extraArg?.toIntOrNull() ?: 10
                            val json = JSONObject().put("banned_username", targetUsername).put("duration", duration).put("permanent", false)
                            RetrofitClient.channelService.timeoutUser(channelSlug, "Bearer $token", json.toString().toRequestBody("application/json".toMediaType()))
                        }
                        else -> null
                    }

                    if (response != null && response.isSuccessful) {
                        binding.chatInput.text?.clear()
                        binding.commandSuggestionsRecycler.visibility = View.GONE
                    } else {
                        val errorBody = response?.errorBody()?.string()
                        if (response?.code() == 400 && !errorBody.isNullOrBlank()) {
                            try {
                                val json = JSONObject(errorBody)
                                val errorMessage = json.optString("message")
                                if (errorMessage == "User does not exists") {
                                    showChatError(activity.getString(R.string.error_user_not_exists))
                                    return@launch
                                } else if (errorMessage == "You can not ban a moderator") {
                                    showChatError(activity.getString(R.string.error_cannot_ban_moderator))
                                    return@launch
                                } else if (errorMessage == "You can not ban the channel owner") {
                                    showChatError(activity.getString(R.string.error_cannot_ban_owner))
                                    return@launch
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Error parsing mod action error", e)
                            }
                        }
                        showChatError("Error: ${response?.code() ?: "Unknown"}")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Command error", e)
                    showChatError("Error: ${e.message}")
                } finally {
                    showCommandLoading(false)
                }
            }
            return
        }

        lifecycleScope.launch {
            showCommandLoading(true)
            try {
                val body = buildCommandBody(commandName, argument)
                if (body == null) {
                    AppToast.makeText(activity, activity.getString(R.string.unknown_command, commandName), Toast.LENGTH_SHORT).show()
                    return@launch
                }
                
                val response = if (commandName == "clear") {
                    RetrofitClient.channelService.executeChatCommand(channelSlug, "Bearer $token", body)
                } else {
                    RetrofitClient.channelService.updateChatroomSettings(channelSlug, "Bearer $token", body)
                }
                
                if (response.isSuccessful) {
                    binding.chatInput.text?.clear()
                    binding.commandSuggestionsRecycler.visibility = View.GONE
                } else {
                    AppToast.makeText(activity, activity.getString(R.string.command_failed), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Command execution error", e)
            } finally {
                showCommandLoading(false)
            }
        }
    }
    
    private fun buildCommandBody(commandName: String, argument: String?): okhttp3.RequestBody? {
         val json = JSONObject()
         return when (commandName) {
            "clear" -> json.put("command", "clear")
            "slow" -> json.put("slow_mode", true).put("message_interval", argument?.toIntOrNull() ?: 5)
            "slowoff" -> json.put("slow_mode", false)
            "subscribers" -> json.put("subscribers_mode", true)
            "subscribersoff" -> json.put("subscribers_mode", false)
            "followers" -> json.put("followers_mode", true).put("min_duration", argument?.toIntOrNull() ?: 0)
            "followersoff" -> json.put("followers_mode", false)
            "emoteonly" -> json.put("emotes_mode", true)
            "emoteonlyoff" -> json.put("emotes_mode", false)
            else -> return null
        }.toString().toRequestBody("application/json".toMediaType())
    }

    private fun toggleEmotePanel() {
        activity.toggleEmotePanel()
    }
    
    fun clearChatMessages() {
        val current = chatAdapter.currentList
        if (current.isNotEmpty()) {
            clearedMessages = current.toList()
            lastItemCount = 0
            chatAdapter.clearMessages()
        }
    }
    
    fun setEmoteMap(map: Map<String, String>) {
         emoteNameToId = map
    }
    
    fun clearIncomingBuffer() {
        incomingMessageBuffer.clear()
        updateBufferCount(0)
    }
    
    fun reset() {
        cancelHistoryJobs()
        chatHistorySessionGuard.invalidate()
        isHistoryLoading = false
        hasMoreHistory = true
        lastRequestedCursor = null
        lastItemCount = 0
        newMessageCount = 0
        bufferCount = 0
        lastFlushUptimeMs = 0L
        lastJumpToBottomText = null
        cancelPendingFlushCallbacks()
        // Reset Chat List
        chatAdapter.clearMessages()
        clearedMessages = emptyList()
        incomingMessageBuffer.clear()
        activeChattersStore.clear()
        lastSyncedChattersCount = 0
        activity.viewerCountManager.refreshLiveViewerCountDisplay()
        binding.emptyChatText.isClickable = false
        binding.emptyChatText.isFocusable = false
        binding.emptyChatText.visibility = View.GONE

        // Reset Input
        binding.chatInput.text?.clear()
        activity.chatInputResponsiveController.reapply()
        
        // Reset Celebration
        exitCelebrationMode()
        currentCelebration = null
        currentCelebrationSlug = null
        hideCelebration(defer = false)
        
        // Reset Errors
        binding.chatErrorContainer.visibility = View.GONE
        
        // Reset Overlays
        binding.replyContainer.visibility = View.GONE
        chatStateManager.currentReplyMessageId = null
    }
    
    fun applyChatHorizontalPadding(paddingDp: Int) {
        val clamped = ChatSizingMath.clampHorizontalPaddingDp(paddingDp)
        val density = binding.chatRecyclerView.resources.displayMetrics.density
        val listSidePx = (ChatSizingMath.listHorizontalPaddingDp(clamped) * density).roundToInt()
        binding.chatRecyclerView.setPadding(
            listSidePx,
            baseChatListPadding[1],
            listSidePx,
            baseChatListPadding[3]
        )
        chatAdapter.setChatHorizontalPadding(clamped)
    }

    fun setVodMode(enabled: Boolean) {
        chatAdapter.isVodMode = enabled

        applyChatHorizontalPadding(prefs.chatHorizontalPaddingDp)
        binding.chatRecyclerView.clipToPadding = false

        if (enabled) {
            // Ensure interactions are hidden
            binding.chatInputContainer.visibility = View.GONE
        } else {
            binding.chatInputContainer.visibility = if (activity.isBannedFromCurrentChannel) View.GONE else View.VISIBLE
            activity.chatInputResponsiveController.reapply()
        }
    }

    fun setCurrentUserSender(sender: ChatSender?) {
        chatStateManager.currentUserSender = sender
        sender?.let {
            chatAdapter.setCurrentUser(it.username)
        }
    }
    
    fun setModeratorStatus(isMod: Boolean) {
        chatStateManager.setModeratorStatus(isMod)
    }
    @Volatile
    private var cachedBlockedWords: List<String> = ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords)
    @Volatile
    private var cachedBlockedUsers: Set<String> = ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers)
    @Volatile
    private var cachedHideBots: Boolean = prefs.chatHideBotsEnabled
    @Volatile
    private var cachedHideSubNotices: Boolean = prefs.chatHideSubNoticesEnabled
    @Volatile
    private var cachedHideRedemptions: Boolean = prefs.chatHideRedemptionsEnabled
    @Volatile
    private var cachedHideServiceMessages: Boolean = prefs.chatHideServiceMessagesEnabled
    private var lastSyncedChattersCount = -1

    private fun hasAnyChatFilterEnabled(): Boolean =
        cachedBlockedWords.isNotEmpty() ||
            cachedBlockedUsers.isNotEmpty() ||
            cachedHideBots ||
            cachedHideSubNotices ||
            cachedHideRedemptions ||
            cachedHideServiceMessages

    fun refreshHighlightWords() {
        val parsed = ChatNoiseFilterPolicy.parseHighlightWords(prefs.chatHighlightWords)
        activity.runOnUiThread {
            chatAdapter.setHighlightWords(parsed)
        }
    }

    fun refreshBlacklistCache() {
        cachedBlockedWords = ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords)
        cachedBlockedUsers = ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers)
        cachedHideBots = prefs.chatHideBotsEnabled
        cachedHideSubNotices = prefs.chatHideSubNoticesEnabled
        cachedHideRedemptions = prefs.chatHideRedemptionsEnabled
        cachedHideServiceMessages = prefs.chatHideServiceMessagesEnabled
        val blockedWords = cachedBlockedWords
        val blockedUsers = cachedBlockedUsers
        val hideBots = cachedHideBots
        val hasFilters = hasAnyChatFilterEnabled()

        val remainingBuffered = if (hasFilters) {
            synchronized(incomingMessageBuffer) {
                val iterator = incomingMessageBuffer.listIterator()
                while (iterator.hasNext()) {
                    val msg = iterator.next()
                    if (isMessageBlacklisted(msg)) {
                        iterator.remove()
                    } else {
                        val sanitized = sanitizeMessage(msg)
                        if (sanitized !== msg) {
                            iterator.set(sanitized)
                        }
                    }
                }
                incomingMessageBuffer.size
            }
        } else {
            synchronized(incomingMessageBuffer) { incomingMessageBuffer.size }
        }

        activity.runOnUiThread {
            chatAdapter.setQuoteFilters(blockedWords, blockedUsers, hideBots)
            if (hasFilters) {
                updateBufferCount(remainingBuffered)
                val removedCount = chatAdapter.removeMatching { isMessageBlacklisted(it) }
                if (chatStateManager.currentReplyMessage?.let { isMessageBlacklisted(it) } == true) {
                    cancelReply()
                }
                if (removedCount > 0) {
                    binding.chatRecyclerView.post {
                        if (chatAdapter.itemCount == 0) {
                            updateEmptyChatState()
                        }
                    }
                }
            }
            activity.overlayManager.refreshPinnedMessageFilter()
        }
    }

    fun isPinnedMessageBlocked(pinnedMessage: PinnedMessage, pinnedByUsername: String? = null): Boolean {
        return PinnedMessageFilterPolicy.shouldHidePinnedMessage(
            senderUsername = pinnedMessage.sender.username,
            content = pinnedMessage.content,
            pinnedByUsername = pinnedByUsername,
            blockedWords = cachedBlockedWords,
            blockedUsers = cachedBlockedUsers,
            hideBots = cachedHideBots
        )
    }

    private fun applyPinnedMessageFromHistory(pinnedMsg: ChatMessage?) {
        if (pinnedMsg == null) {
            activity.overlayManager.handlePinnedMessageFromHistory(null)
            return
        }
        val sanitized = sanitizeMessage(pinnedMsg)
        val pinnedMessage = PinnedMessage(
            id = sanitized.id,
            content = sanitized.content,
            sender = sanitized.sender,
            createdAt = sanitized.createdAt
        )
        activity.overlayManager.handlePinnedMessageFromHistory(pinnedMessage)
    }

    fun sanitizeMessage(message: ChatMessage): ChatMessage {
        if (cachedBlockedWords.isEmpty() && cachedBlockedUsers.isEmpty() && !cachedHideBots) {
            return message
        }
        return ChatQuoteFilter.sanitizeMessage(
            message = message,
            blockedWords = cachedBlockedWords,
            blockedUsers = cachedBlockedUsers,
            hideBots = cachedHideBots
        )
    }

    fun isMessageBlacklisted(message: ChatMessage): Boolean {
        if (ChatNoiseFilterPolicy.shouldHideMessage(
                senderUsername = message.sender.username,
                messageTypeName = message.type.name,
                hideBots = cachedHideBots,
                hideSubNotices = cachedHideSubNotices,
                hideRedemptions = cachedHideRedemptions,
                hideServiceMessages = cachedHideServiceMessages,
                messageId = message.id
            )
        ) {
            return true
        }
        if (cachedBlockedWords.isEmpty() && cachedBlockedUsers.isEmpty()) return false
        if (message.type != MessageType.CHAT &&
            message.type != MessageType.REWARD &&
            message.type != MessageType.CELEBRATION &&
            message.type != MessageType.GIFT
        ) return false
        return ChatBlacklistPolicy.shouldFilterParsed(
            senderUsername = message.sender.username,
            content = message.content,
            blockedWords = cachedBlockedWords,
            blockedUsers = cachedBlockedUsers
        )
    }

    fun filterBlacklistedMessages(messages: List<ChatMessage>): List<ChatMessage> {
        if (!hasAnyChatFilterEnabled()) return messages
        return messages.mapNotNull { msg ->
            if (isMessageBlacklisted(msg)) null else sanitizeMessage(msg)
        }
    }

    fun activeChattersCount(): Int = activeChattersStore.count()

    private fun syncChattersCountBadgeIfChanged(force: Boolean = false) {
        if (!prefs.showChattersCountEnabled) return
        val count = activeChattersStore.count()
        if (force || count != lastSyncedChattersCount) {
            lastSyncedChattersCount = count
            activity.viewerCountManager.refreshLiveViewerCountDisplay()
        }
    }

    private var missedMessagesCount = 0
    private var isHistoryLoading = false
    private var hasMoreHistory = true
    private var lastRequestedCursor: String? = null
    private var chatHistoryJob: Job? = null
    private var olderChatHistoryJob: Job? = null
    private var reconnectHistoryJob: Job? = null
    private var loadMissedJob: Job? = null
    private val chatHistorySessionGuard = ChatHistorySessionGuard()

    private fun cancelHistoryJobs() {
        chatHistoryJob?.cancel()
        chatHistoryJob = null
        olderChatHistoryJob?.cancel()
        olderChatHistoryJob = null
        reconnectHistoryJob?.cancel()
        reconnectHistoryJob = null
        loadMissedJob?.cancel()
        loadMissedJob = null
    }

    private fun isHistorySessionActive(sessionGeneration: Long, channelId: Long): Boolean {
        return chatHistorySessionGuard.isValid(
            expectedGeneration = sessionGeneration,
            expectedChannelId = channelId,
            currentActivityChannelId = activity.currentChannelId
        )
    }

    private fun updateEmptyChatState(isError: Boolean = false) {
        val state = ChatHistoryPaginator.resolveEmptyStateAction(
            itemCount = chatAdapter.itemCount,
            hasMoreHistory = hasMoreHistory,
            lastRequestedCursor = lastRequestedCursor,
            isHistoryLoading = isHistoryLoading
        )
        val density = activity.resources.displayMetrics.density
        val padH = (16 * density).roundToInt()
        val padV = (12 * density).roundToInt()
        when (state) {
            ChatEmptyStateAction.HIDDEN -> {
                binding.emptyChatText.isClickable = false
                binding.emptyChatText.isFocusable = false
                binding.emptyChatText.visibility = View.GONE
            }
            ChatEmptyStateAction.LOADING_MORE -> {
                binding.emptyChatText.text = activity.getString(R.string.history_loading)
                binding.emptyChatText.gravity = android.view.Gravity.CENTER
                binding.emptyChatText.setTextColor(ThemeEngine.resolve(activity, prefs).textSecondary)
                binding.emptyChatText.isClickable = false
                binding.emptyChatText.isFocusable = false
                binding.emptyChatText.setPadding(padH, padV, padH, padV)
                binding.emptyChatText.visibility = View.VISIBLE
            }
            ChatEmptyStateAction.LOAD_MORE -> {
                binding.emptyChatText.text = if (isError) {
                    "${activity.getString(R.string.history_load_failed)}\n${activity.getString(R.string.load_more)}"
                } else {
                    activity.getString(R.string.load_more)
                }
                binding.emptyChatText.gravity = android.view.Gravity.CENTER
                binding.emptyChatText.setTextColor(ThemeEngine.resolve(activity, prefs).accent)
                binding.emptyChatText.isClickable = true
                binding.emptyChatText.isFocusable = true
                binding.emptyChatText.setPadding(padH, padV, padH, padV)
                binding.emptyChatText.visibility = View.VISIBLE
            }
            ChatEmptyStateAction.NO_MESSAGES -> {
                binding.emptyChatText.text = if (isError) {
                    activity.getString(R.string.history_load_failed)
                } else {
                    activity.getString(R.string.no_messages)
                }
                binding.emptyChatText.gravity = android.view.Gravity.CENTER
                binding.emptyChatText.setTextColor(android.graphics.Color.parseColor("#666666"))
                binding.emptyChatText.isClickable = false
                binding.emptyChatText.isFocusable = false
                binding.emptyChatText.visibility = View.VISIBLE
            }
        }
    }
    fun pauseChatUi() {
        if (isChatUiPaused) return
        isChatUiPaused = true
    }

    fun resumeChatUi() {
        if (!isChatUiPaused) return
        isChatUiPaused = false
        
        // If low battery mode was active, we don't flush the buffer because we didn't buffer anything
        if (activity.isChatPausedForLowBattery) {
            startFlushing()
            return
        }
        
        // Flush buffered messages with potential "Load Missed Messages" button
        flushBufferedMessagesOnResume()
        startFlushing()
    }

    private fun flushBufferedMessagesOnResume() {
        val messages = synchronized(incomingMessageBuffer) {
            val list = ArrayList(incomingMessageBuffer)
            incomingMessageBuffer.clear()
            list
        }
        
        if (messages.isEmpty()) return
        
        val toAdd = mutableListOf<ChatMessage>()
        
        if (missedMessagesCount > 0) {
            val oldestMsg = messages.firstOrNull()
            val cursor = oldestMsg?.let { (it.createdAt * 1000).toString() }
            
            val buttonMsg = ChatMessage(
                id = "load_missed_${System.currentTimeMillis()}",
                content = activity.getString(R.string.chat_load_missed_messages),
                sender = ChatSender(0, "", null, null),
                type = dev.xacnio.kciktv.shared.data.model.MessageType.LOAD_MISSED,
                messageRef = cursor, // Store cursor in messageRef
                createdAt = (oldestMsg?.createdAt ?: System.currentTimeMillis()) - 1
            )
            toAdd.add(buttonMsg)
            missedMessagesCount = 0 // Reset counter
        }
        
        toAdd.addAll(messages)

        // Process emotes/combos for flushed messages
        toAdd.forEach { msg ->
            if (msg.type == dev.xacnio.kciktv.shared.data.model.MessageType.CHAT) {
                activity.emoteComboManager.processMessage(msg.content)
                activity.floatingEmoteManager.processMessage(msg.content)
            }
        }
        
        activity.runOnUiThread {
            chatAdapter.addMessages(toAdd, onCommit = {
                handleMessageAdded()
                if (binding.chatRecyclerView.visibility != View.VISIBLE) {
                    binding.chatRecyclerView.visibility = View.VISIBLE
                }
                binding.emptyChatText.visibility = View.GONE
            })
            syncChattersCountBadgeIfChanged()
        }
    }
    fun handleLoadMissedClick(buttonMessage: ChatMessage) {
        val cursor = buttonMessage.messageRef ?: return
        val channelId = activity.currentChannelId ?: chatStateManager.currentChatroomId ?: activity.currentChannel?.id?.toLongOrNull() ?: return
        val sessionGeneration = chatHistorySessionGuard.generation

        loadMissedJob?.cancel()
        loadMissedJob = lifecycleScope.launch {
            try {
                val result = repository.getChatHistory(channelId, cursor)
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                result.onSuccess { history ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onSuccess
                    val nextCursor = history.cursor
                    val filteredMessages = filterBlacklistedMessages(history.messages)
                    if (nextCursor != null && nextCursor != cursor) {
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            val oldestLoadedMsg = history.messages.minByOrNull { it.createdAt }
                            
                            val updatedButton = buttonMessage.copy(
                                content = activity.getString(R.string.chat_load_missed_messages_more),
                                messageRef = nextCursor,
                                createdAt = if (oldestLoadedMsg != null) oldestLoadedMsg.createdAt - 1 else buttonMessage.createdAt
                            )
                            
                            chatAdapter.removeMessage(buttonMessage.id)
                            
                            val toAdd = filteredMessages.toMutableList()
                            toAdd.add(updatedButton)
                            
                            chatAdapter.addMessages(toAdd, deduplicate = true, animate = false)
                        }
                    } else {
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            if (filteredMessages.isNotEmpty()) {
                                chatAdapter.addMessages(filteredMessages, deduplicate = true, animate = false)
                            }
                            chatAdapter.removeMessage(buttonMessage.id)
                        }
                    }
                }.onFailure { e ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onFailure
                    Log.e(TAG, "Failed to load missed messages", e)
                    activity.runOnUiThread {
                        if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                        AppToast.makeText(activity, activity.getString(R.string.history_load_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleLoadMissedClick", e)
            }
        }
    }

    fun handleLoadMissedDismiss(buttonMessage: ChatMessage) {
        activity.runOnUiThread {
            chatAdapter.removeMessage(buttonMessage.id)
        }
    }
    
    fun loadOlderChatHistory() {
        if (isHistoryLoading || !hasMoreHistory) return
        val channelId = activity.currentChannelId ?: chatStateManager.currentChatroomId ?: activity.currentChannel?.id?.toLongOrNull() ?: return

        val oldestChatCreatedAt = chatAdapter.currentList.firstOrNull {
            it.type == MessageType.CHAT ||
            it.type == MessageType.REWARD ||
            it.type == MessageType.CELEBRATION ||
            it.type == MessageType.GIFT
        }?.createdAt
        val currentCursor = ChatHistoryPaginator.resolveOlderCursor(
            lastRequestedCursor = lastRequestedCursor,
            oldestMessageCreatedAt = oldestChatCreatedAt
        ) ?: return

        val sessionGeneration = chatHistorySessionGuard.generation
        isHistoryLoading = true
        if (chatAdapter.itemCount == 0) {
            activity.runOnUiThread {
                if (isHistorySessionActive(sessionGeneration, channelId)) {
                    updateEmptyChatState()
                }
            }
        }

        olderChatHistoryJob?.cancel()
        olderChatHistoryJob = lifecycleScope.launch {
            var latestCursor: String? = null
            try {
                val fetchResult = ChatHistoryPaginator.fetchUntilVisible(
                    initialCursor = currentCursor,
                    maxPages = ChatHistoryPaginator.DEFAULT_MAX_PAGES,
                    fetchPage = { cursor ->
                        if (!isHistorySessionActive(sessionGeneration, channelId)) {
                            throw CancellationException("Stale chat session")
                        }
                        repository.getChatHistory(channelId, cursor).map { history ->
                            latestCursor = history.cursor
                            ChatHistoryPageResult(
                                messages = history.messages,
                                nextCursor = history.cursor,
                                rawCount = history.messages.size
                            )
                        }
                    },
                    filterMessages = ::filterBlacklistedMessages
                )
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                fetchResult.onSuccess { pageResult ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onSuccess
                    lastRequestedCursor = pageResult.lastCursor
                    hasMoreHistory = pageResult.hasMore
                    val messages = pageResult.messages
                    if (messages.isNotEmpty()) {
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            val layoutManager = binding.chatRecyclerView.layoutManager as? LinearLayoutManager
                            val firstVisiblePos = layoutManager?.findFirstVisibleItemPosition() ?: 0
                            val offset = layoutManager?.findViewByPosition(firstVisiblePos)?.top ?: 0

                            val originalItemCount = chatAdapter.itemCount
                            activeChattersStore.recordAll(messages)
                            syncChattersCountBadgeIfChanged(force = true)
                            chatAdapter.addMessages(messages, deduplicate = true, animate = false, onCommit = {
                                activity.runOnUiThread {
                                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                                    val newItemCount = chatAdapter.itemCount
                                    val addedCount = newItemCount - originalItemCount
                                    if (addedCount > 0) {
                                        binding.emptyChatText.isClickable = false
                                        binding.emptyChatText.isFocusable = false
                                        binding.emptyChatText.visibility = View.GONE
                                        binding.chatRecyclerView.visibility = View.VISIBLE
                                        if (originalItemCount == 0) {
                                            scrollToBottom()
                                        } else {
                                            val newFirstVisiblePos = firstVisiblePos + addedCount
                                            layoutManager?.scrollToPositionWithOffset(newFirstVisiblePos, offset)
                                        }
                                    }
                                }
                            })
                        }
                    } else {
                        isHistoryLoading = false
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            if (chatAdapter.itemCount == 0) {
                                updateEmptyChatState()
                            }
                        }
                    }
                }.onFailure { e ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onFailure
                    if (latestCursor != null) {
                        lastRequestedCursor = latestCursor
                    }
                    isHistoryLoading = false
                    Log.e(TAG, "Failed to load older chat history", e)
                    activity.runOnUiThread {
                        if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                        if (chatAdapter.itemCount == 0) {
                            updateEmptyChatState(isError = true)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                isHistoryLoading = false
                Log.e(TAG, "Error in loadOlderChatHistory", e)
                activity.runOnUiThread {
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                    if (chatAdapter.itemCount == 0) {
                        updateEmptyChatState(isError = true)
                    }
                }
            } finally {
                if (chatHistorySessionGuard.generation == sessionGeneration) {
                    isHistoryLoading = false
                }
            }
        }
    }

    fun handleIncomingMessage(message: ChatMessage) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { handleIncomingMessage(message) }
            return
        }
        if (isMessageBlacklisted(message)) {
            return
        }
        val sanitizedMessage = sanitizeMessage(message)
        // Before the paused/dropped paths below, so counts stay right while chat is hidden
        activeChattersStore.record(sanitizedMessage)

        val isPip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N)
            activity.isInPictureInPictureMode else false
        val isPaused = activity.miniPlayerManager.isMiniPlayerMode || isPip || isChatUiPaused

        if (isPaused) {
            // If low battery mode is active and chat is paused, we don't buffer at all (completely drop)
            if (activity.isChatPausedForLowBattery) {
                return
            }
            
            synchronized(incomingMessageBuffer) {
                incomingMessageBuffer.add(sanitizedMessage)
                if (incomingMessageBuffer.size > 200) {
                    incomingMessageBuffer.removeAt(0)
                    missedMessagesCount++
                }
            }
            updateBufferCount(incomingMessageBuffer.size)

            // The UI is paused (mini/PIP/background) but we still surface mentions in real
            // time: add to the Mentions tab and fire the badge + vibrate + sound. The later
            // flush re-checks with dedup, so this never double-notifies.
            if (detectAndRegisterMentions(listOf(sanitizedMessage))) {
                activity.updateMentionsBadge()
            }
            return
        }

        val bufSize = synchronized(incomingMessageBuffer) {
            incomingMessageBuffer.add(sanitizedMessage)
            while (incomingMessageBuffer.size > 500) {
                incomingMessageBuffer.removeAt(0)
            }
            incomingMessageBuffer.size
        }
        updateBufferCount(bufSize)
        scheduleFlushIfNeeded()
    }

    private fun cancelPendingFlushCallbacks() {
        isFlushScheduled = false
        mainHandler.removeCallbacks(flushMessagesRunnable)
        if (isFlushFrameCallbackScheduled) {
            isFlushFrameCallbackScheduled = false
            if (Looper.myLooper() == Looper.getMainLooper()) {
                try {
                    Choreographer.getInstance().removeFrameCallback(flushFrameCallback)
                } catch (_: Exception) {}
            } else {
                mainHandler.post {
                    try {
                        Choreographer.getInstance().removeFrameCallback(flushFrameCallback)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private val flushFrameCallback = Choreographer.FrameCallback {
        isFlushFrameCallbackScheduled = false
        if (isFlushScheduled) {
            flushMessagesRunnable.run()
        }
    }

    fun startFlushing() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { startFlushing() }
            return
        }
        isFlushingActive = true
        cancelPendingFlushCallbacks()
        if (incomingMessageBuffer.isNotEmpty()) {
            isFlushScheduled = true
            isFlushFrameCallbackScheduled = true
            Choreographer.getInstance().postFrameCallback(flushFrameCallback)
        }
    }

    fun stopFlushing() {
        isFlushingActive = false
        cancelPendingFlushCallbacks()
    }

    private fun scheduleFlushIfNeeded() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { scheduleFlushIfNeeded() }
            return
        }
        if (!isFlushingActive || isFlushScheduled) return
        val isPip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N)
            activity.isInPictureInPictureMode else false
        if (activity.miniPlayerManager.isMiniPlayerMode || isPip || isChatUiPaused) return

        val effectiveInterval = ChatFlushPolicy.effectiveIntervalMs(
            prefs.chatRefreshRate,
            prefs.lowBatteryModeEnabled,
            prefs.batterySaverSlowTimers,
            ThermalMonitor.level
        )
        val delay = ChatFlushPolicy.computeNextFlushDelayMs(
            effectiveInterval,
            SystemClock.uptimeMillis(),
            lastFlushUptimeMs
        )
        isFlushScheduled = true
        if (delay <= ChatFlushPolicy.REALTIME_FRAME_COALESCE_MS) {
            // Align immediate/realtime flushes to the display's native vsync (8.3ms @ 120Hz)
            isFlushFrameCallbackScheduled = true
            Choreographer.getInstance().postFrameCallback(flushFrameCallback)
        } else {
            mainHandler.postDelayed(flushMessagesRunnable, delay)
        }
    }

    private val flushMessagesRunnable = Runnable {
        isFlushScheduled = false
        val isPip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N)
            activity.isInPictureInPictureMode else false

        // No chat surface is visible (mini player, PIP, or background-audio pause).
        // handleIncomingMessage already buffers/drops incoming messages in these states, so
        // there is nothing to flush until resume (startFlushing() on onStart).
        if (!isFlushingActive || activity.miniPlayerManager.isMiniPlayerMode || isPip || isChatUiPaused) {
            return@Runnable
        }

        flushPendingMessages()
        updateBufferCount(incomingMessageBuffer.size)

        if (incomingMessageBuffer.isNotEmpty()) {
            scheduleFlushIfNeeded()
        }
    }

    /**
     * Scans [messages] for ones that mention or reply-to the current user and registers any
     * not already in the Mentions tab (deduped by id). Returns true if at least one NEW
     * mention was added. Reused by the live flush path, the background buffer path, and the
     * post-reconnect history load — so mentions are caught even while the chat UI is paused
     * or was disconnected, and never double-counted.
     */
    fun detectAndRegisterMentions(messages: List<ChatMessage>): Boolean {
        val currentUser = prefs.username ?: return false
        var hasNew = false

        // Build a nick-detection regex once per call (cheap – only when the feature is enabled).
        val nickRegex: Regex? = if (prefs.nickDetectionEnabled && currentUser.isNotBlank()) {
            try {
                // Split on underscores and escape each part; join with "(_| )?" so the separator
                // is optional or can be a space.
                val parts = currentUser.split("_").map { Regex.escape(it) }
                val inner = if (parts.size > 1) parts.joinToString("(_| )?") else parts[0]
                Regex("(?i)(?<![\\w])$inner(?![\\w])")
            } catch (_: Exception) { null }
        } else null

        for (msg in messages) {
            if (msg.type != dev.xacnio.kciktv.shared.data.model.MessageType.CHAT) continue
            if (msg.sender.username.equals(currentUser, ignoreCase = true)) continue
            val isMention = msg.content.contains("@$currentUser", ignoreCase = true)
            val isReplyToMe = msg.metadata?.originalSender?.username.equals(currentUser, ignoreCase = true)
            // Nick detection: bare username present in message (no @ required)
            val isNickMention = nickRegex != null && !isMention &&
                nickRegex.containsMatchIn(msg.content)
            if (isMention || isReplyToMe || isNickMention) {
                if (activity.mentionMessages.none { it.id == msg.id }) {
                    activity.mentionMessages.add(msg)
                    hasNew = true
                    activity.mentionsManager.onMentionAdded(msg)
                }
            }
        }
        return hasNew
    }

    fun flushPendingMessages() {
        val messages = synchronized(incomingMessageBuffer) {
            val list = ArrayList(incomingMessageBuffer)
            incomingMessageBuffer.clear()
            list
        }

        if (messages.isEmpty()) return
        lastFlushUptimeMs = SystemClock.uptimeMillis()

        val toAdd = ArrayList<ChatMessage>()
        val currentUser = prefs.username
        var anyUpdated = false

        messages.forEach { msg ->
            // Process recurring emote logic
            activity.emoteComboManager.processMessage(msg.content)
            activity.floatingEmoteManager.processMessage(msg.content)

            var handled = false
            // Check if this message is from current user and might be a duplicate/echo
            if (currentUser != null && msg.sender.username.equals(currentUser, ignoreCase = true)) {
                // Update slow mode timestamp only for own messages
                if (msg.createdAt > 0) {
                    chatStateManager.updateLastMessageSent(msg.createdAt)
                }
                // Try to confirm an existing pending message by content if ID matching failed earlier
                if (chatAdapter.confirmSentMessageByContent(msg)) {
                    handled = true
                    anyUpdated = true
                }
            }

            if (!handled) {
                toAdd.add(msg)
            }
        }

        // Register mentions (deduped). Anything already surfaced while buffered in the
        // background returns false here, so the badge/sound never fires twice.
        if (detectAndRegisterMentions(messages)) {
            activity.updateMentionsBadge()
        }
        
        if (toAdd.isNotEmpty()) {
            chatAdapter.addMessages(toAdd, onCommit = {
                handleMessageAdded()
                if (binding.chatRecyclerView.visibility != View.VISIBLE) {
                    binding.chatRecyclerView.visibility = View.VISIBLE
                }
                binding.emptyChatText.visibility = View.GONE
            })
        } else if (anyUpdated) {
            // If we updated messages but didn't add new ones, still update scroll state if needed
            handleMessageAdded()
        }
        syncChattersCountBadgeIfChanged()
    }

    fun loadChatHistory(channelId: Long) {
        cancelHistoryJobs()
        val sessionGeneration = chatHistorySessionGuard.nextSession(channelId)
        isHistoryLoading = false
        hasMoreHistory = true
        lastRequestedCursor = null
        chatHistoryJob = lifecycleScope.launch {
            var capturedFirstPage = false
            var capturedPinnedMessage: ChatMessage? = null
            var latestCursor: String? = null
            try {
                activity.runOnUiThread {
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                    // Stay INVISIBLE so we can layout in background without glitching
                    chatAdapter.clearMessages()
                    binding.chatShimmer.root.visibility = View.VISIBLE
                    binding.chatRecyclerView.visibility = View.INVISIBLE
                    binding.emptyChatText.isClickable = false
                    binding.emptyChatText.isFocusable = false
                    binding.emptyChatText.visibility = View.GONE
                }

                val result = ChatHistoryPaginator.fetchUntilVisible(
                    initialCursor = null,
                    maxPages = ChatHistoryPaginator.DEFAULT_MAX_PAGES,
                    fetchPage = { cursor ->
                        if (!isHistorySessionActive(sessionGeneration, channelId)) {
                            throw CancellationException("Stale chat session")
                        }
                        repository.getChatHistory(channelId, cursor).map { history ->
                            if (!capturedFirstPage) {
                                capturedFirstPage = true
                                capturedPinnedMessage = history.pinnedMessage
                            }
                            latestCursor = history.cursor
                            ChatHistoryPageResult(
                                messages = history.messages,
                                nextCursor = history.cursor,
                                rawCount = history.messages.size
                            )
                        }
                    },
                    filterMessages = ::filterBlacklistedMessages
                )
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                result.onSuccess { pageResult ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onSuccess
                    lastRequestedCursor = pageResult.lastCursor
                    hasMoreHistory = pageResult.hasMore
                    val messages = pageResult.messages

                    if (messages.isNotEmpty()) {
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            if (chatStateManager.currentUserSender == null) {
                                messages.findLast { it.sender.username == prefs.username }?.let {
                                    chatStateManager.currentUserSender = it.sender
                                }
                            }

                            // Submit messages while RV is still INVISIBLE to avoid flickering
                            chatAdapter.addMessages(messages, deduplicate = true, animate = false, onCommit = {
                                activity.runOnUiThread {
                                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                                    // Give it a tiny bit of time to settle layout
                                    binding.chatRecyclerView.post {
                                        if (!isHistorySessionActive(sessionGeneration, channelId)) return@post
                                        scrollToBottom()
                                        binding.chatRecyclerView.postDelayed({
                                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@postDelayed
                                            binding.chatShimmer.root.visibility = View.GONE
                                            binding.chatRecyclerView.visibility = View.VISIBLE
                                            scrollToBottom()
                                        }, 50)
                                    }
                                }
                            })

                            // History seeds the chatter list too, not just live messages
                            activeChattersStore.recordAll(messages)
                            syncChattersCountBadgeIfChanged(force = true)

                            binding.chatJumpToBottom.visibility = View.GONE
                            binding.emptyChatText.isClickable = false
                            binding.emptyChatText.isFocusable = false
                            binding.emptyChatText.visibility = View.GONE
                            applyPinnedMessageFromHistory(capturedPinnedMessage)
                        }
                    } else {
                        activity.runOnUiThread {
                            if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                            binding.chatShimmer.root.visibility = View.GONE
                            binding.chatRecyclerView.visibility = View.VISIBLE
                            updateEmptyChatState()
                            applyPinnedMessageFromHistory(capturedPinnedMessage)
                        }
                    }
                }.onFailure { e ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onFailure
                    if (latestCursor != null) {
                        lastRequestedCursor = latestCursor
                    }
                    Log.e(TAG, "Failed loading history", e)
                    activity.runOnUiThread {
                        if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                        binding.chatShimmer.root.visibility = View.GONE
                        updateEmptyChatState(isError = true)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                Log.e(TAG, "Error in loadChatHistory", e)
                activity.runOnUiThread {
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                    binding.chatShimmer.root.visibility = View.GONE
                    updateEmptyChatState(isError = true)
                }
            }
        }
    }

    /**
     * Called after the chat websocket is re-subscribed following a Battery Saver pause
     * (mini-player / PIP). Unlike [loadChatHistory] this does NOT clear the existing
     * messages — the user keeps what they were reading. It appends the latest history
     * below a "Load Missed Messages" button so the gap created while disconnected can be
     * pulled in on demand, then live messages continue underneath.
     */
    fun loadHistoryAfterReconnect(channelId: Long) {
        reconnectHistoryJob?.cancel()
        val sessionGeneration = chatHistorySessionGuard.generation
        isHistoryLoading = false
        hasMoreHistory = true
        lastRequestedCursor = null
        reconnectHistoryJob = lifecycleScope.launch {
            try {
                val result = repository.getChatHistory(channelId, null)
                if (!isHistorySessionActive(sessionGeneration, channelId)) return@launch
                result.onSuccess { history ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onSuccess
                    val rawMessages = history.messages
                    val messages = filterBlacklistedMessages(rawMessages)
                    activity.runOnUiThread {
                        if (!isHistorySessionActive(sessionGeneration, channelId)) return@runOnUiThread
                        if (rawMessages.isNotEmpty()) {
                            if (chatStateManager.currentUserSender == null) {
                                rawMessages.findLast { it.sender.username == prefs.username }?.let {
                                    chatStateManager.currentUserSender = it.sender
                                }
                            }

                            val oldestNew = rawMessages.minByOrNull { it.createdAt }
                            val cursor = oldestNew?.let { (it.createdAt * 1000).toString() }

                            // Sits just above the freshly loaded batch so the user can pull
                            // the gap left while chat was disconnected.
                            val buttonMsg = ChatMessage(
                                id = "load_missed_${System.currentTimeMillis()}",
                                content = activity.getString(R.string.chat_load_missed_messages),
                                sender = ChatSender(0, "", null, null),
                                type = MessageType.LOAD_MISSED,
                                messageRef = cursor,
                                createdAt = (oldestNew?.createdAt ?: System.currentTimeMillis()) - 1
                            )

                            // End marker: brackets the disconnected section. createdAt = now
                            // so it sorts below the (older) loaded history but above live messages.
                            val resumedDivider = ChatMessage(
                                id = "chat_resumed_${System.currentTimeMillis()}",
                                content = activity.getString(R.string.chat_resumed),
                                sender = ChatSender(0, "", null, null),
                                type = MessageType.DIVIDER,
                                createdAt = System.currentTimeMillis()
                            )

                            val toAdd = mutableListOf<ChatMessage>()
                            toAdd.add(buttonMsg)
                            toAdd.addAll(messages)
                            toAdd.add(resumedDivider)

                            messages.forEach { msg ->
                                if (msg.type == MessageType.CHAT) {
                                    activity.emoteComboManager.processMessage(msg.content)
                                    activity.floatingEmoteManager.processMessage(msg.content)
                                }
                            }
                            activeChattersStore.recordAll(messages)
                            syncChattersCountBadgeIfChanged(force = true)

                            chatAdapter.addMessages(toAdd, deduplicate = true, animate = false, onCommit = {
                                if (!isHistorySessionActive(sessionGeneration, channelId)) return@addMessages
                                handleMessageAdded()
                                if (binding.chatRecyclerView.visibility != View.VISIBLE) {
                                    binding.chatRecyclerView.visibility = View.VISIBLE
                                }
                                binding.emptyChatText.isClickable = false
                                binding.emptyChatText.isFocusable = false
                                binding.emptyChatText.visibility = View.GONE
                                binding.chatShimmer.root.visibility = View.GONE
                            })

                            // Chat was disconnected while paused, so any mentions in this gap
                            // were never seen. Surface them now: Mentions tab + badge + sound.
                            if (detectAndRegisterMentions(messages)) {
                                activity.updateMentionsBadge()
                            }
                        }

                        applyPinnedMessageFromHistory(history.pinnedMessage)
                    }
                }.onFailure { e ->
                    if (!isHistorySessionActive(sessionGeneration, channelId)) return@onFailure
                    Log.e(TAG, "Failed loading history after reconnect", e)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error in loadHistoryAfterReconnect", e)
            }
        }
    }
    // Celebration Logic
    private var pendingCelebrations: MutableList<ChannelCelebration> = mutableListOf()
    private var currentCelebration: ChannelCelebration? = null
    private var currentCelebrationSlug: String? = null
    private var celebrationAnimatorSet: android.animation.AnimatorSet? = null

    fun handleCelebrations(celebrations: List<ChannelCelebration>, slug: String) {
        pendingCelebrations.clear()
        pendingCelebrations.addAll(celebrations)
        currentCelebrationSlug = slug
        
        if (pendingCelebrations.isNotEmpty()) {
            showCelebration(pendingCelebrations[0])
        }
    }

    private fun showCelebration(celebration: ChannelCelebration) {
        currentCelebration = celebration
        val container = binding.celebrationContainer
        
        container.root.visibility = View.VISIBLE
        activity.chatInputResponsiveController.setCelebrationAvailable(false)

        container.celebrationBannerUser.text = prefs.username
        
        if (celebration.type == "subscription_renewed") {
             container.celebrationBannerTitle.text = activity.getString(R.string.celebration_banner_sub_renew_title)
             val months = celebration.metadata?.months ?: 1
             container.celebrationBannerSubtitle.text = activity.getString(R.string.celebration_banner_sub_renew_duration, months)
        } else {
             container.celebrationBannerTitle.text = activity.getString(R.string.chat_celebration_generic_title)
             container.celebrationBannerSubtitle.text = ""
        }
        
        // Continuous Loop Animation (Swing + Scale)
        // Reset state
        container.celebrationBannerIcon.rotation = 0f
        container.celebrationBannerIcon.scaleX = 0.9f
        container.celebrationBannerIcon.scaleY = 0.9f
        
        // Cancel any existing animation on this view
        container.celebrationBannerIcon.clearAnimation()

        val rotationAnim = android.animation.ObjectAnimator.ofFloat(container.celebrationBannerIcon, "rotation", -15f, 15f).apply {
            duration = 800
            repeatCount = android.animation.ObjectAnimator.INFINITE
            repeatMode = android.animation.ObjectAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        
        val scaleXAnim = android.animation.ObjectAnimator.ofFloat(container.celebrationBannerIcon, "scaleX", 0.9f, 1.1f).apply {
            duration = 600
            repeatCount = android.animation.ObjectAnimator.INFINITE
            repeatMode = android.animation.ObjectAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }

        val scaleYAnim = android.animation.ObjectAnimator.ofFloat(container.celebrationBannerIcon, "scaleY", 0.9f, 1.1f).apply {
            duration = 600
            repeatCount = android.animation.ObjectAnimator.INFINITE
            repeatMode = android.animation.ObjectAnimator.REVERSE
             interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        
        // Cancel any previously running celebration animation before starting a new one
        celebrationAnimatorSet?.cancel()
        val animatorSet = android.animation.AnimatorSet()
        animatorSet.playTogether(rotationAnim, scaleXAnim, scaleYAnim)
        celebrationAnimatorSet = animatorSet
        animatorSet.start()

        container.celebrationBannerShare.setOnClickListener {
             // Instead of direct consume, enter context mode
             enterCelebrationMode(celebration)
        }
        
        container.celebrationBannerClose.setOnClickListener {
            // Treat X as Defer (Share Later)
            hideCelebration(defer = true)
        }
    }
    
    fun hideCelebration(defer: Boolean = false) {
        celebrationAnimatorSet?.cancel()
        celebrationAnimatorSet = null
        binding.celebrationContainer.celebrationBannerIcon.clearAnimation()
        binding.celebrationContainer.root.visibility = View.GONE
        if (defer && currentCelebration != null) {
            activity.chatInputResponsiveController.setCelebrationAvailable(true)
        } else {
            currentCelebration = null
            activity.chatInputResponsiveController.setCelebrationAvailable(false)
        }
    }

    private fun performCelebrationAction(id: String, action: String) {
        val destination = currentDestination() ?: return
        val token = prefs.authToken ?: return
        
        lifecycleScope.launch {
            if (destination != currentDestination()) return@launch
            repository.performCelebrationAction(destination.chatroomId, id, action, null, token)
            if (destination != currentDestination()) return@launch
            
            if (action == "consume" || action == "dismiss") {
                hideCelebration(defer = false)
            }
        }
    }

    private fun setupCelebrationListeners() {
        binding.chatInputCelebrationButton.setOnClickListener {
            currentCelebration?.let { showCelebration(it) }
        }
    }

    // Celebration Context Logic
    var isCelebrationMode = false

    private fun enterCelebrationMode(celebration: ChannelCelebration) {
        // Hide banner
        hideCelebration(defer = false)
        
        isCelebrationMode = true
        currentCelebration = celebration
        
        // Show Context UI
        val ctxContainer = binding.celebrationContextContainer
        ctxContainer.root.visibility = View.VISIBLE
        
        // Force Send Button Visible immediately
        updateSendButtonState()
        
        // Update context text
        val channelName = currentCelebrationSlug ?: ""
        val months = celebration.metadata?.months ?: 1
        val formatted = activity.getString(R.string.celebration_context_info_sub, channelName, months)
        ctxContainer.celebrationContextInfo.text = formatted
        
        // Setup Close Button
        ctxContainer.celebrationContextClose.setOnClickListener {
            exitCelebrationMode()
        }
        
        // Focus input
        binding.chatInput.requestFocus()
        try {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.chatInput, InputMethodManager.SHOW_IMPLICIT)
        } catch(e:Exception){}
    }

    private fun exitCelebrationMode() {
        isCelebrationMode = false
        binding.celebrationContextContainer.root.visibility = View.GONE
        
        // Restore correct button visibility
        updateSendButtonState()
        
        if (currentCelebration != null) {
            hideCelebration(defer = true)
        }
    }

    fun cleanup() {
        cancelHistoryJobs()
        chatHistorySessionGuard.invalidate()
        stopFlushing()
        celebrationAnimatorSet?.cancel()
        celebrationAnimatorSet = null
        try {
            binding.celebrationContainer.celebrationBannerIcon.clearAnimation()
        } catch (_: Exception) {}
        mainHandler.removeCallbacksAndMessages(null)
    }
}

internal enum class ChatSendAction {
    IGNORE_EMPTY,
    EXECUTE_COMMAND,
    INSERT_INTO_EDITOR,
    KEEP_DRAFT_COPIED_ONLY,
    SEND_MESSAGE
}

internal object ChatSendPolicy {
    fun resolveSendAction(
        message: String,
        allowCommands: Boolean,
        isKnownCommand: (String) -> Boolean,
        hasExistingDraft: Boolean = false
    ): ChatSendAction {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return ChatSendAction.IGNORE_EMPTY
        if (trimmed.startsWith("/")) {
            if (!allowCommands) {
                return if (hasExistingDraft) {
                    ChatSendAction.KEEP_DRAFT_COPIED_ONLY
                } else {
                    ChatSendAction.INSERT_INTO_EDITOR
                }
            }
            if (isKnownCommand(trimmed)) return ChatSendAction.EXECUTE_COMMAND
        }
        return ChatSendAction.SEND_MESSAGE
    }
}

internal object PinnedMessageFilterPolicy {
    fun shouldHidePinnedMessage(
        senderUsername: String?,
        content: String?,
        pinnedByUsername: String? = null,
        blockedWords: List<String>,
        blockedUsers: Set<String>,
        hideBots: Boolean
    ): Boolean {
        if (hideBots && ChatNoiseFilterPolicy.isKnownBot(senderUsername)) return true
        if (ChatBlacklistPolicy.shouldFilterParsed(
                senderUsername = senderUsername,
                content = content,
                blockedWords = blockedWords,
                blockedUsers = blockedUsers
            )
        ) {
            return true
        }
        if (!pinnedByUsername.isNullOrBlank() &&
            ChatBlacklistPolicy.isUserBlocked(pinnedByUsername, blockedUsers)
        ) {
            return true
        }
        return false
    }

    fun filterPinnedMessage(
        message: ChatMessage?,
        pinnedByUsername: String? = null,
        blockedWords: List<String>,
        blockedUsers: Set<String>,
        hideBots: Boolean
    ): ChatMessage? {
        if (message == null) return null
        if (shouldHidePinnedMessage(
                senderUsername = message.sender.username,
                content = message.content,
                pinnedByUsername = pinnedByUsername,
                blockedWords = blockedWords,
                blockedUsers = blockedUsers,
                hideBots = hideBots
            )
        ) {
            return null
        }
        return ChatQuoteFilter.sanitizeMessage(
            message = message,
            blockedWords = blockedWords,
            blockedUsers = blockedUsers,
            hideBots = hideBots
        )
    }
}

internal enum class ChatEmptyStateAction {
    HIDDEN,
    NO_MESSAGES,
    LOAD_MORE,
    LOADING_MORE
}

internal class ChatHistorySessionGuard {
    @Volatile
    var generation: Long = 0L
        private set

    @Volatile
    var activeChannelId: Long? = null
        private set

    fun nextSession(channelId: Long? = null): Long {
        val next = generation + 1L
        generation = next
        activeChannelId = channelId
        return next
    }

    fun invalidate(): Long {
        val next = generation + 1L
        generation = next
        activeChannelId = null
        return next
    }

    fun isValid(
        expectedGeneration: Long,
        expectedChannelId: Long,
        currentActivityChannelId: Long?
    ): Boolean {
        if (expectedGeneration != generation) return false
        if (activeChannelId != null && activeChannelId != expectedChannelId) return false
        if (currentActivityChannelId != null && currentActivityChannelId != expectedChannelId) return false
        return true
    }
}

internal data class ChatHistoryPageResult<T>(
    val messages: List<T>,
    val nextCursor: String?,
    val rawCount: Int
)

internal data class ChatHistoryFetchResult<T>(
    val messages: List<T>,
    val lastCursor: String?,
    val hasMore: Boolean,
    val pagesFetched: Int
)

internal object ChatHistoryPaginator {
    const val DEFAULT_MAX_PAGES = 5

    fun canLoadMoreFromEmptyState(
        itemCount: Int,
        hasMoreHistory: Boolean,
        lastRequestedCursor: String?,
        isHistoryLoading: Boolean = false
    ): Boolean {
        return itemCount == 0 &&
            !isHistoryLoading &&
            hasMoreHistory &&
            !lastRequestedCursor.isNullOrBlank()
    }

    fun resolveEmptyStateAction(
        itemCount: Int,
        hasMoreHistory: Boolean,
        lastRequestedCursor: String?,
        isHistoryLoading: Boolean
    ): ChatEmptyStateAction {
        if (itemCount > 0) return ChatEmptyStateAction.HIDDEN
        if (isHistoryLoading) return ChatEmptyStateAction.LOADING_MORE
        if (hasMoreHistory && !lastRequestedCursor.isNullOrBlank()) {
            return ChatEmptyStateAction.LOAD_MORE
        }
        return ChatEmptyStateAction.NO_MESSAGES
    }

    fun resolveOlderCursor(
        lastRequestedCursor: String?,
        oldestMessageCreatedAt: Long?
    ): String? {
        return lastRequestedCursor?.takeIf { it.isNotBlank() }
            ?: oldestMessageCreatedAt?.let { (it * 1000).toString() }
    }

    suspend fun <T> fetchUntilVisible(
        initialCursor: String?,
        maxPages: Int = DEFAULT_MAX_PAGES,
        fetchPage: suspend (cursor: String?) -> Result<ChatHistoryPageResult<T>>,
        filterMessages: (List<T>) -> List<T>
    ): Result<ChatHistoryFetchResult<T>> {
        val safeMaxPages = maxPages.coerceAtLeast(1)
        val visitedCursors = HashSet<String>()
        if (initialCursor != null) {
            visitedCursors.add(initialCursor)
        }

        var cursor = initialCursor
        var lastCursor: String? = initialCursor
        var hasMore = true
        var pagesFetched = 0

        while (pagesFetched < safeMaxPages) {
            val page = fetchPage(cursor).getOrElse { error ->
                return Result.failure(error)
            }
            pagesFetched++
            lastCursor = page.nextCursor

            val visible = filterMessages(page.messages)
            val nextCursor = page.nextCursor

            if (page.rawCount == 0 || nextCursor.isNullOrBlank() || !visitedCursors.add(nextCursor)) {
                hasMore = false
                return Result.success(
                    ChatHistoryFetchResult(
                        messages = visible,
                        lastCursor = nextCursor,
                        hasMore = false,
                        pagesFetched = pagesFetched
                    )
                )
            }

            if (visible.isNotEmpty()) {
                return Result.success(
                    ChatHistoryFetchResult(
                        messages = visible,
                        lastCursor = nextCursor,
                        hasMore = true,
                        pagesFetched = pagesFetched
                    )
                )
            }

            cursor = nextCursor
        }

        return Result.success(
            ChatHistoryFetchResult(
                messages = emptyList(),
                lastCursor = lastCursor,
                hasMore = hasMore,
                pagesFetched = pagesFetched
            )
        )
    }
}
