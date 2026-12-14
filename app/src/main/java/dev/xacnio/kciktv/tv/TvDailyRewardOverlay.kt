/**
 * File: TvDailyRewardOverlay.kt
 *
 * Description: Self-contained 16:9 widescreen D-pad overlay for TV Daily Reward / Case Opening.
 * Handles login-required, loading, error+retry, locked countdown, ready-to-claim showcase,
 * inline horizontal roulette spin (skippable via BACK/OK and respecting animationsEnabled),
 * resolved winner display with rarity badge & consolation XP, and inline rarity odds.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.tv

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.model.ChallengeDropTableEntry
import dev.xacnio.kciktv.shared.data.model.ClaimChallengeData
import dev.xacnio.kciktv.shared.data.model.CollectibleCard
import dev.xacnio.kciktv.shared.data.model.DailyChallenge
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.ui.tv.TvDailyRewardPolicy
import dev.xacnio.kciktv.shared.util.CardImageUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

class TvDailyRewardOverlay(
    private val activity: FragmentActivity,
    private val rootView: View,
    private val repository: ChannelRepository,
    private val prefs: AppPreferences,
    private val onRequestLogin: () -> Unit,
    private val onClose: () -> Unit,
    private val onAvailabilityChanged: (Boolean) -> Unit
) {

    private companion object {
        const val TAG = "TvDailyRewardOverlay"

        const val MARQUEE_CARD_COUNT = 32
        const val MARQUEE_MAX_ITEM_HEIGHT_DP = 180
        const val CARD_ASPECT = 128f / 169f

        const val ROULETTE_ITEM_HEIGHT_DP = 156
        const val ROULETTE_ITEM_MARGIN_DP = 6
        const val REEL_CDN_WIDTH = 256
        const val PRELOAD_TIMEOUT_MS = 6000L
        const val MIN_SCALE = 0.78f
        const val MAX_SCALE = 1.18f
        const val SPIN_DURATION_MS = 5200L
        const val SPIN_LANDING_HOLD_MS = 750L
        const val REPEATS = 4
        const val LANDING_REPEAT = 2
        const val LANDING_OFFSET_MIN = 0.16f
        const val LANDING_OFFSET_MAX = 0.36f

        const val SHINE_ROTATION_DEG = 35f
        const val CARD_SHINE_RETRY_MS = 120L
        const val CARD_SHINE_MAX_ATTEMPTS = 12
        const val CARD_CAMERA_DISTANCE = 12000f
    }

    private enum class PrimaryMode {
        HIDDEN,
        LOGIN,
        RETRY,
        LOCKED,
        CLAIM,
        CLAIMING,
        CLAIMED
    }

    // Resolve overlay root whether caller passes <include>'s root directly or a parent container
    private val overlayRoot: View = rootView.findViewById(R.id.tvDailyRewardOverlay) ?: rootView

    // Header
    private val headerIcon: ImageView = overlayRoot.findViewById(R.id.tvDailyRewardHeaderIcon)
    private val titleText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardTitle)
    private val resetText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardResetText)
    private val btnClose: TextView = overlayRoot.findViewById(R.id.btnDailyRewardClose)

    // Stage frame & mutually-exclusive state containers
    private val stageFrame: View = overlayRoot.findViewById(R.id.tvDailyRewardStageFrame)
    private val marqueeViewport: View = overlayRoot.findViewById(R.id.tvDailyRewardMarqueeViewport)
    private val marqueeStrip: LinearLayout = overlayRoot.findViewById(R.id.tvDailyRewardMarqueeStrip)
    private val readyOverlay: View = overlayRoot.findViewById(R.id.tvDailyRewardReadyOverlay)
    private val readyIcon: ImageView = overlayRoot.findViewById(R.id.tvDailyRewardReadyIcon)
    private val lockedOverlay: View = overlayRoot.findViewById(R.id.tvDailyRewardLockedOverlay)
    private val lockedProgressText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardLockedProgressText)
    private val lockedProgressBar: ProgressBar = overlayRoot.findViewById(R.id.tvDailyRewardLockedProgressBar)

    // Inline Roulette stage
    private val rouletteGroup: View = overlayRoot.findViewById(R.id.tvDailyRewardRouletteGroup)
    private val rouletteViewport: View = overlayRoot.findViewById(R.id.tvDailyRewardRouletteViewport)
    private val rouletteStrip: LinearLayout = overlayRoot.findViewById(R.id.tvDailyRewardRouletteStrip)
    private val roulettePointer: View = overlayRoot.findViewById(R.id.tvDailyRewardRoulettePointer)
    private val skipHintText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardSkipHint)

    // Resolved winner stage
    private val resolvedGroup: View = overlayRoot.findViewById(R.id.tvDailyRewardResolvedGroup)
    private val winnerImage: ImageView = overlayRoot.findViewById(R.id.tvDailyRewardWinnerImage)
    private val cardShineClip: View = overlayRoot.findViewById(R.id.tvDailyRewardCardShineClip)
    private val cardShine: View = overlayRoot.findViewById(R.id.tvDailyRewardCardShine)
    private val winnerRarityBadge: View = overlayRoot.findViewById(R.id.tvDailyRewardWinnerRarityBadge)
    private val winnerRarityDot: View = overlayRoot.findViewById(R.id.tvDailyRewardWinnerRarityDot)
    private val winnerRarityText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardWinnerRarityText)
    private val resultTitleText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardResultTitle)
    private val consolationRow: View = overlayRoot.findViewById(R.id.tvDailyRewardConsolationRow)
    private val consolationText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardConsolationText)
    private val consolationBadge: ImageView = overlayRoot.findViewById(R.id.tvDailyRewardConsolationBadge)
    private val duplicateNoteText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardDuplicateNote)

    // Login / Error / Loading states
    private val loginGroup: View = overlayRoot.findViewById(R.id.tvDailyRewardLoginGroup)
    private val loginIcon: ImageView = overlayRoot.findViewById(R.id.tvDailyRewardLoginIcon)
    private val errorGroup: View = overlayRoot.findViewById(R.id.tvDailyRewardErrorGroup)
    private val loadingGroup: View = overlayRoot.findViewById(R.id.tvDailyRewardLoadingGroup)
    private val loadingProgress: ProgressBar = overlayRoot.findViewById(R.id.tvDailyRewardLoadingProgress)
    private val loadingText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardLoadingText)

    // Right panel
    private val rightPanel: View = overlayRoot.findViewById(R.id.tvDailyRewardRightPanel)
    private val descriptionText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardDescription)
    private val btnPrimary: TextView = overlayRoot.findViewById(R.id.btnDailyRewardPrimary)
    private val btnRefresh: TextView = overlayRoot.findViewById(R.id.btnDailyRewardRefresh)
    private val raritySection: View = overlayRoot.findViewById(R.id.tvDailyRewardRaritySection)
    private val rarityDivider: View = overlayRoot.findViewById(R.id.tvDailyRewardRarityDivider)
    private val rarityTitleText: TextView = overlayRoot.findViewById(R.id.tvDailyRewardRarityTitle)
    private val rarityRowsContainer: LinearLayout = overlayRoot.findViewById(R.id.tvDailyRewardRarityRows)

    val isVisible: Boolean
        get() = overlayRoot.visibility == View.VISIBLE

    var isClaimInProgress: Boolean = false
        private set

    var isSpinning: Boolean = false
        private set

    private var currentPalette: AppThemePalette = ThemeEngine.resolve(activity, prefs)
    private var primaryMode: PrimaryMode = PrimaryMode.CLAIM
    private var currentChallenge: DailyChallenge? = null
    private var pendingResolvedChallenge: DailyChallenge? = null
    private var cachedCollectibles: List<CollectibleCard>? = null

    private var loadJob: Job? = null
    private var claimJob: Job? = null
    private var collectiblesJob: Job? = null
    private var availabilityJob: Job? = null

    private var marqueeAnimator: ValueAnimator? = null
    private var spinAnimator: ValueAnimator? = null
    private var shineRunnable: Runnable? = null
    private var landingHoldRunnable: Runnable? = null
    private var preloadTimeoutRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var loadGeneration: Int = 0
    private var spinGeneration: Int = 0

    init {
        btnClose.setOnClickListener {
            if (isClaimInProgress) return@setOnClickListener
            if (isSpinning) {
                skipSpinToReveal()
                return@setOnClickListener
            }
            hide()
            onClose()
        }

        btnPrimary.setOnClickListener {
            if (isSpinning) {
                skipSpinToReveal()
                return@setOnClickListener
            }
            when (primaryMode) {
                PrimaryMode.LOGIN -> {
                    hide()
                    onRequestLogin()
                }
                PrimaryMode.RETRY -> {
                    loadChallenge()
                }
                PrimaryMode.CLAIM -> {
                    val challenge = currentChallenge
                    if (challenge != null && !isClaimInProgress) {
                        performClaim(challenge)
                    }
                }
                else -> Unit
            }
        }

        btnRefresh.setOnClickListener {
            if (isClaimInProgress || isSpinning) return@setOnClickListener
            if (!prefs.isLoggedIn) {
                showLoginRequiredState()
            } else {
                loadChallenge()
            }
        }

        rouletteGroup.setOnClickListener {
            if (isSpinning) {
                skipSpinToReveal()
            }
        }

        val spinSkipKeyListener = View.OnKeyListener { _, keyCode, event ->
            if (!isSpinning) return@OnKeyListener false
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_SPACE -> {
                        skipSpinToReveal()
                        return@OnKeyListener true
                    }
                }
            }
            false
        }
        rouletteGroup.setOnKeyListener(spinSkipKeyListener)
        btnPrimary.setOnKeyListener(spinSkipKeyListener)
        btnRefresh.setOnKeyListener(spinSkipKeyListener)
        btnClose.setOnKeyListener(spinSkipKeyListener)

        applyTheme(currentPalette)
    }

    fun show() {
        overlayRoot.visibility = View.VISIBLE
        applyTheme(ThemeEngine.resolve(activity, prefs))

        if (!prefs.isLoggedIn || prefs.authToken.isNullOrBlank()) {
            showLoginRequiredState()
        } else {
            loadChallenge()
        }
    }

    fun hide() {
        cancelOverlayWork()
        overlayRoot.visibility = View.GONE
    }

    fun handleBackPressed(): Boolean {
        if (!isVisible) return false
        if (isClaimInProgress) return true
        if (isSpinning) {
            skipSpinToReveal()
            return true
        }
        hide()
        onClose()
        return true
    }

    fun skipSpin(): Boolean {
        if (!isVisible || !isSpinning) return false
        skipSpinToReveal()
        return true
    }

    fun applyTheme(palette: AppThemePalette) {
        currentPalette = palette
        val density = activity.resources.displayMetrics.density

        val scrimBg = if (palette.isMaterialYou) {
            ColorUtils.setAlphaComponent(palette.background, 0xF0)
        } else {
            Color.parseColor("#F20B0E0F")
        }
        overlayRoot.setBackgroundColor(scrimBg)

        val panelBg = if (palette.isMaterialYou) {
            ColorUtils.setAlphaComponent(palette.surfaceCard, 0xEB)
        } else {
            Color.parseColor("#CC16191D")
        }
        val stageBg = if (palette.isMaterialYou) {
            ColorUtils.setAlphaComponent(palette.surface, 0xE6)
        } else {
            Color.parseColor("#CC111418")
        }

        stageFrame.background = ThemeEngine.makeRoundedBg(stageBg, 14f, density, palette.divider, 1f)
        rightPanel.background = ThemeEngine.makeRoundedBg(panelBg, 14f, density, palette.divider, 1f)

        val circleFill = if (palette.isMaterialYou) palette.surfaceElevated else Color.parseColor("#2A2A2A")
        val circleDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(circleFill)
        }
        headerIcon.background = circleDrawable
        headerIcon.imageTintList = ColorStateList.valueOf(palette.accent)

        readyIcon.background = circleDrawable.constantState?.newDrawable()?.mutate() ?: circleDrawable
        readyIcon.imageTintList = ColorStateList.valueOf(palette.accent)

        loginIcon.background = circleDrawable.constantState?.newDrawable()?.mutate() ?: circleDrawable
        loginIcon.imageTintList = ColorStateList.valueOf(palette.accent)

        titleText.setTextColor(palette.textPrimary)
        resetText.setTextColor(palette.textSecondary)
        descriptionText.setTextColor(palette.textSecondary)
        rarityTitleText.setTextColor(palette.textPrimary)
        rarityDivider.setBackgroundColor(palette.divider)

        loadingProgress.indeterminateTintList = ColorStateList.valueOf(palette.accent)
        lockedProgressBar.progressTintList = ColorStateList.valueOf(palette.accent)
        roulettePointer.setBackgroundColor(palette.accent)
        consolationText.setTextColor(palette.accent)

        btnClose.background = makeSecondaryButtonDrawable(palette.accent, 10f, density)
        btnClose.setTextColor(Color.WHITE)

        btnRefresh.background = makeSecondaryButtonDrawable(palette.accent, 10f, density)
        btnRefresh.setTextColor(Color.WHITE)

        stylePrimaryButton()

        currentChallenge?.dropTable?.takeIf { it.isNotEmpty() }?.let { buildRarityOddsRows(it) }
    }

    fun refreshAvailability() {
        val token = prefs.authToken
        if (!prefs.isLoggedIn || token.isNullOrBlank()) {
            availabilityJob?.cancel()
            availabilityJob = null
            notifyAvailability(false)
            return
        }

        availabilityJob?.cancel()
        availabilityJob = activity.lifecycleScope.launch {
            repository.getChallenges(token)
                .onSuccess { challenges ->
                    val challenge = TvDailyRewardPolicy.selectDailyChallenge(challenges)
                    val available = TvDailyRewardPolicy.isRewardAvailable(challenge, prefs.isLoggedIn)
                    notifyAvailability(available)
                }
                .onFailure { err ->
                    Log.w(TAG, "Failed to refresh daily reward availability", err)
                    notifyAvailability(false)
                }
        }
    }

    fun cleanup() {
        availabilityJob?.cancel()
        availabilityJob = null
        cancelOverlayWork()
        cachedCollectibles = null
    }

    // ------------------------------------------------------------------
    // Data loading & state routing
    // ------------------------------------------------------------------

    private fun loadChallenge() {
        val token = prefs.authToken
        if (!prefs.isLoggedIn || token.isNullOrBlank()) {
            showLoginRequiredState()
            return
        }

        cancelOverlayWork()
        val generation = ++loadGeneration
        showLoadingState(message = null)

        loadJob = activity.lifecycleScope.launch {
            val result = repository.getChallenges(token)
            if (!isVisible || generation != loadGeneration) return@launch

            result.onSuccess { challenges ->
                val challenge = TvDailyRewardPolicy.selectDailyChallenge(challenges)
                if (challenge == null) {
                    notifyAvailability(false)
                    showErrorState()
                } else {
                    currentChallenge = challenge
                    notifyAvailability(TvDailyRewardPolicy.isRewardAvailable(challenge, prefs.isLoggedIn))
                    populateChallenge(challenge)
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to load daily challenge", err)
                showErrorState()
            }
        }
    }

    private fun populateChallenge(challenge: DailyChallenge) {
        updateResetTime(challenge.window.endsAt)
        buildRarityOddsRows(challenge.dropTable)

        when (TvDailyRewardPolicy.resolveState(challenge, prefs.isLoggedIn)) {
            TvDailyRewardPolicy.RewardState.LOGIN_REQUIRED -> showLoginRequiredState()
            TvDailyRewardPolicy.RewardState.CLAIMED -> {
                val shouldAnimate = TvDailyRewardPolicy.shouldAutoAnimateSpin(
                    challengeId = challenge.id,
                    lastAnimatedId = prefs.lastAnimatedDailyRewardId,
                    animationsEnabled = prefs.animationsEnabled
                )
                showResolvedState(challenge, animate = shouldAnimate)
            }
            TvDailyRewardPolicy.RewardState.READY -> showReadyToClaimState(challenge)
            TvDailyRewardPolicy.RewardState.LOCKED -> showLockedState(challenge)
            TvDailyRewardPolicy.RewardState.EMPTY -> showErrorState()
        }
    }

    // ------------------------------------------------------------------
    // State renderers
    // ------------------------------------------------------------------

    private fun resetStageViews() {
        stopMarquee()
        stopCardShine()
        stopSpinOnly()

        loadingGroup.visibility = View.GONE
        loadingText.visibility = View.GONE
        loginGroup.visibility = View.GONE
        errorGroup.visibility = View.GONE
        marqueeViewport.visibility = View.GONE
        readyOverlay.visibility = View.GONE
        lockedOverlay.visibility = View.GONE
        rouletteGroup.visibility = View.GONE
        resolvedGroup.visibility = View.GONE
    }

    private fun showLoginRequiredState() {
        cancelOverlayWork()
        currentChallenge = null
        resetStageViews()
        notifyAvailability(false)

        resetText.visibility = View.GONE
        raritySection.visibility = View.GONE
        loginGroup.visibility = View.VISIBLE

        btnClose.isEnabled = true
        btnClose.isFocusable = true
        btnClose.alpha = 1f
        btnRefresh.visibility = View.GONE
        btnRefresh.isEnabled = false
        btnRefresh.isFocusable = false

        setPrimaryState(PrimaryMode.LOGIN)
        updateFocusLinks()
        requestInitialFocus(btnPrimary)
    }

    private fun showLoadingState(message: String?) {
        resetStageViews()
        loadingGroup.visibility = View.VISIBLE
        if (!message.isNullOrBlank()) {
            loadingText.text = message
            loadingText.visibility = View.VISIBLE
        } else {
            loadingText.visibility = View.GONE
        }

        btnClose.isEnabled = !isClaimInProgress
        btnClose.isFocusable = !isClaimInProgress
        btnClose.alpha = if (isClaimInProgress) 0.45f else 1f
        btnRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = false
        btnRefresh.isFocusable = false
        btnRefresh.alpha = 0.45f

        setPrimaryState(if (isClaimInProgress) PrimaryMode.CLAIMING else PrimaryMode.HIDDEN)
        updateFocusLinks()
        if (isClaimInProgress) {
            requestInitialFocus(loadingGroup)
        } else {
            requestInitialFocus(btnClose)
        }
    }

    private fun showErrorState() {
        resetStageViews()
        errorGroup.visibility = View.VISIBLE
        resetText.visibility = View.GONE
        raritySection.visibility = View.GONE

        btnClose.isEnabled = true
        btnClose.isFocusable = true
        btnClose.alpha = 1f
        btnRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = true
        btnRefresh.isFocusable = true
        btnRefresh.alpha = 1f

        setPrimaryState(PrimaryMode.RETRY)
        updateFocusLinks()
        requestInitialFocus(btnPrimary)
    }

    private fun showLockedState(challenge: DailyChallenge) {
        resetStageViews()
        lockedOverlay.visibility = View.VISIBLE

        val summary = TvDailyRewardPolicy.computeProgressSummary(challenge.condition)
        lockedProgressText.text = if (summary.remainingMinutes >= 60L) {
            activity.getString(
                R.string.daily_reward_locked_progress_hours_minutes,
                summary.remainingHours,
                summary.remainingRemainderMinutes
            )
        } else {
            activity.getString(R.string.daily_reward_locked_progress_minutes, summary.remainingMinutes)
        }
        lockedProgressBar.progress = summary.percent

        btnClose.isEnabled = true
        btnClose.isFocusable = true
        btnClose.alpha = 1f
        btnRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = true
        btnRefresh.isFocusable = true
        btnRefresh.alpha = 1f

        setPrimaryState(PrimaryMode.LOCKED)
        updateFocusLinks()
        requestInitialFocus(btnRefresh)

        showCardsMarquee(aboveOverlay = true, stripAlpha = 0.36f)
    }

    private fun showReadyToClaimState(challenge: DailyChallenge) {
        resetStageViews()
        readyOverlay.visibility = View.VISIBLE

        btnClose.isEnabled = true
        btnClose.isFocusable = true
        btnClose.alpha = 1f
        btnRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = true
        btnRefresh.isFocusable = true
        btnRefresh.alpha = 1f

        setPrimaryState(PrimaryMode.CLAIM)
        updateFocusLinks()
        requestInitialFocus(btnPrimary)

        showCardsMarquee(aboveOverlay = false, stripAlpha = 0.72f)
    }

    private fun showResolvedState(challenge: DailyChallenge, animate: Boolean) {
        resetStageViews()
        currentChallenge = challenge
        pendingResolvedChallenge = null
        isClaimInProgress = false
        isSpinning = false
        prefs.lastAnimatedDailyRewardId = challenge.id
        notifyAvailability(false)

        resolvedGroup.visibility = View.VISIBLE

        val winner = challenge.winner
        val cardUrl = winner?.cardUrl
        if (!cardUrl.isNullOrBlank() && canUseGlide()) {
            Glide.with(activity)
                .load(cardUrl)
                .into(winnerImage)
        } else {
            winnerImage.setImageDrawable(null)
        }

        val rarity = winner?.rarity?.lowercase(Locale.US)
        if (!rarity.isNullOrBlank()) {
            winnerRarityBadge.visibility = View.VISIBLE
            applyRarityBackground(winnerRarityDot, rarity)
            winnerRarityText.text = activity.getString(rarityNameRes(rarity))
        } else {
            winnerRarityBadge.visibility = View.GONE
        }

        val consolation = challenge.consolation
        if (consolation != null) {
            resultTitleText.text = activity.getString(R.string.daily_reward_already_have)
            consolationRow.visibility = View.VISIBLE
            val minutes = consolation.watchTimeMinutes
            consolationText.text = if (minutes >= 60L) {
                activity.getString(
                    R.string.daily_reward_consolation_hours_minutes,
                    minutes / 60L,
                    minutes % 60L
                )
            } else {
                activity.getString(R.string.daily_reward_consolation_minutes, minutes)
            }
            val badgeUrl = consolation.nextLevelBadge?.imageUrl
            if (!badgeUrl.isNullOrBlank() && canUseGlide()) {
                consolationBadge.visibility = View.VISIBLE
                Glide.with(activity).load(badgeUrl).into(consolationBadge)
            } else {
                consolationBadge.visibility = View.GONE
            }
            duplicateNoteText.visibility = View.VISIBLE
        } else {
            resultTitleText.text = activity.getString(R.string.daily_reward_congrats)
            consolationRow.visibility = View.GONE
            duplicateNoteText.visibility = View.GONE
        }

        winnerImage.animate().cancel()
        if (animate && prefs.animationsEnabled) {
            winnerImage.alpha = 0f
            winnerImage.scaleX = 0.8f
            winnerImage.scaleY = 0.8f
            winnerImage.rotationY = -90f
            winnerImage.cameraDistance = CARD_CAMERA_DISTANCE * activity.resources.displayMetrics.density
            winnerImage.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .rotationY(0f)
                .setDuration(460L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (isVisible && resolvedGroup.visibility == View.VISIBLE) {
                        startCardShine()
                    }
                }
                .start()
        } else {
            winnerImage.alpha = 1f
            winnerImage.scaleX = 1f
            winnerImage.scaleY = 1f
            winnerImage.rotationY = 0f
            if (prefs.animationsEnabled) {
                startCardShine()
            } else {
                cardShineClip.visibility = View.INVISIBLE
            }
        }

        btnClose.isEnabled = true
        btnClose.isFocusable = true
        btnClose.alpha = 1f
        btnRefresh.visibility = View.VISIBLE
        btnRefresh.isEnabled = true
        btnRefresh.isFocusable = true
        btnRefresh.alpha = 1f

        setPrimaryState(PrimaryMode.CLAIMED)
        updateFocusLinks()
        requestInitialFocus(btnClose)
    }

    // ------------------------------------------------------------------
    // Claim & Inline Horizontal Roulette Spin
    // ------------------------------------------------------------------

    private fun performClaim(challenge: DailyChallenge) {
        val token = prefs.authToken
        if (!prefs.isLoggedIn || token.isNullOrBlank()) {
            showLoginRequiredState()
            return
        }

        isClaimInProgress = true
        showLoadingState(message = activity.getString(R.string.daily_reward_claiming_button))

        val generation = loadGeneration
        claimJob?.cancel()
        claimJob = activity.lifecycleScope.launch {
            val result = repository.claimChallenge(challenge.id, token)
            if (!isVisible || generation != loadGeneration) {
                isClaimInProgress = false
                return@launch
            }

            result.onSuccess { claimData ->
                isClaimInProgress = false
                notifyAvailability(false)
                val resolved = challenge.copy(
                    winner = claimData.winner,
                    consolation = claimData.consolation
                )
                currentChallenge = resolved

                if (!prefs.animationsEnabled || claimData.roulette.isEmpty()) {
                    showResolvedState(resolved, animate = false)
                } else {
                    startInlineRoulette(resolved, claimData)
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to claim daily challenge", err)
                isClaimInProgress = false
                showReadyToClaimState(challenge)
            }
        }
    }

    private fun startInlineRoulette(resolved: DailyChallenge, claimData: ClaimChallengeData) {
        stopMarquee()
        stopCardShine()
        stopSpinOnly()

        val mySpinGen = ++spinGeneration
        pendingResolvedChallenge = resolved
        isSpinning = true

        // Lock controls during spin; rouletteGroup holds focus so OK/BACK skips immediately
        btnClose.isEnabled = false
        btnClose.isFocusable = false
        btnClose.alpha = 0.45f
        btnRefresh.isEnabled = false
        btnRefresh.isFocusable = false
        btnRefresh.alpha = 0.45f
        setPrimaryState(PrimaryMode.CLAIMING)
        updateFocusLinks()

        // Keep spinner visible while preloading reel art; skip hint stays at the bottom of rouletteGroup
        loadingGroup.visibility = View.VISIBLE
        loadingText.text = activity.getString(R.string.daily_reward_claiming_button)
        loadingText.visibility = View.VISIBLE
        rouletteGroup.visibility = View.VISIBLE
        rouletteViewport.visibility = View.INVISIBLE
        roulettePointer.visibility = View.INVISIBLE
        skipHintText.visibility = View.VISIBLE
        requestInitialFocus(rouletteGroup)

        preloadReel(claimData, mySpinGen) {
            if (!isVisible || !isSpinning || spinGeneration != mySpinGen) return@preloadReel
            loadingGroup.visibility = View.GONE
            loadingText.visibility = View.GONE
            rouletteViewport.visibility = View.VISIBLE
            roulettePointer.visibility = View.VISIBLE
            runHorizontalReelSpin(resolved, claimData, mySpinGen)
        }
    }

    private fun preloadReel(
        claimData: ClaimChallengeData,
        mySpinGen: Int,
        onReady: () -> Unit
    ) {
        if (!canUseGlide()) {
            onReady()
            return
        }

        val itemHeight = dpToPx(ROULETTE_ITEM_HEIGHT_DP)
        val itemWidth = (itemHeight * CARD_ASPECT).toInt().coerceAtLeast(1)

        val requests = claimData.roulette
            .map { CardImageUrl.sized(it.itemUrl, width = REEL_CDN_WIDTH) }
            .distinct()
            .map { Triple(it, itemWidth, itemHeight) }
            .toMutableList()
        claimData.winner.cardUrl?.takeIf { it.isNotBlank() }?.let {
            requests.add(Triple(it, (itemWidth * 1.4f).toInt(), (itemHeight * 1.4f).toInt()))
        }

        if (requests.isEmpty()) {
            onReady()
            return
        }

        var remaining = requests.size
        var settled = false
        fun finish() {
            if (settled) return
            settled = true
            preloadTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            preloadTimeoutRunnable = null
            if (isVisible && isSpinning && spinGeneration == mySpinGen) {
                onReady()
            }
        }

        val timeout = Runnable {
            if (!settled) {
                Log.w(TAG, "TV roulette preload timed out with $remaining image(s) left — spinning anyway")
                finish()
            }
        }
        preloadTimeoutRunnable = timeout
        mainHandler.postDelayed(timeout, PRELOAD_TIMEOUT_MS)

        val listener = object : RequestListener<Drawable> {
            private fun step(): Boolean {
                remaining--
                if (remaining <= 0 && !settled) {
                    finish()
                }
                return false
            }

            override fun onLoadFailed(
                e: GlideException?,
                model: Any?,
                target: Target<Drawable>,
                isFirstResource: Boolean
            ): Boolean = step()

            override fun onResourceReady(
                resource: Drawable,
                model: Any,
                target: Target<Drawable>?,
                dataSource: DataSource,
                isFirstResource: Boolean
            ): Boolean = step()
        }

        requests.forEach { (url, width, height) ->
            Glide.with(activity).load(url).listener(listener).preload(width, height)
        }
    }

    private fun runHorizontalReelSpin(
        resolved: DailyChallenge,
        claimData: ClaimChallengeData,
        mySpinGen: Int
    ) {
        val roulette = claimData.roulette
        val winner = claimData.winner
        if (roulette.isEmpty()) {
            skipSpinToReveal()
            return
        }

        val itemHeight = dpToPx(ROULETTE_ITEM_HEIGHT_DP)
        val itemWidth = (itemHeight * CARD_ASPECT).toInt().coerceAtLeast(1)
        val itemMargin = dpToPx(ROULETTE_ITEM_MARGIN_DP)
        val pitch = itemWidth + itemMargin * 2

        val extended = (0 until REPEATS).flatMap { roulette }
        val winnerOffset = TvDailyRewardPolicy.resolveWinnerIndex(roulette, winner.id).coerceAtLeast(0)
        val targetIndex = (roulette.size * LANDING_REPEAT + winnerOffset)
            .coerceIn(0, extended.lastIndex)

        rouletteStrip.removeAllViews()
        extended.forEach { item ->
            val cardView = ImageView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(itemWidth, itemHeight).apply {
                    marginStart = itemMargin
                    marginEnd = itemMargin
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            if (canUseGlide()) {
                Glide.with(activity)
                    .load(CardImageUrl.sized(item.itemUrl, width = REEL_CDN_WIDTH))
                    .override(itemWidth, itemHeight)
                    .into(cardView)
            }
            rouletteStrip.addView(cardView)
        }

        rouletteStrip.layoutParams = rouletteStrip.layoutParams.apply {
            width = extended.size * pitch
        }
        rouletteStrip.requestLayout()

        rouletteViewport.post {
            if (!isVisible || !isSpinning || spinGeneration != mySpinGen) return@post
            if (rouletteViewport.width <= 0) {
                skipSpinToReveal()
                return@post
            }

            val viewportCenter = rouletteViewport.width / 2f
            val offsetSign = if (Math.random() < 0.5) -1f else 1f
            val offsetFraction = LANDING_OFFSET_MIN +
                Math.random().toFloat() * (LANDING_OFFSET_MAX - LANDING_OFFSET_MIN)
            val jitter = offsetSign * itemWidth * offsetFraction
            val endX = viewportCenter - (targetIndex * pitch + pitch / 2f) + jitter
            val startX = viewportCenter - (pitch + pitch / 2f)

            rouletteStrip.translationX = startX
            applyProximityScales(rouletteStrip, rouletteViewport, pitch)

            var cancelled = false
            val animator = ValueAnimator.ofFloat(startX, endX).apply {
                duration = SPIN_DURATION_MS
                interpolator = PathInterpolator(0.12f, 0.62f, 0.08f, 1f)
                addUpdateListener { anim ->
                    rouletteStrip.translationX = anim.animatedValue as Float
                    applyProximityScales(rouletteStrip, rouletteViewport, pitch)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        spinAnimator = null
                        if (cancelled || !isVisible || !isSpinning || spinGeneration != mySpinGen) return
                        val hold = Runnable {
                            if (!isVisible || !isSpinning || spinGeneration != mySpinGen) return@Runnable
                            isSpinning = false
                            pendingResolvedChallenge = null
                            showResolvedState(resolved, animate = true)
                        }
                        landingHoldRunnable = hold
                        mainHandler.postDelayed(hold, SPIN_LANDING_HOLD_MS)
                    }
                })
            }
            spinAnimator = animator
            animator.start()
        }
    }

    private fun applyProximityScales(strip: LinearLayout, viewport: View, pitch: Int) {
        if (pitch <= 0) return
        val pointerInStrip = viewport.width / 2f - strip.translationX
        for (i in 0 until strip.childCount) {
            val child = strip.getChildAt(i)
            val childCenter = child.left + child.width / 2f
            val distance = abs(childCenter - pointerInStrip)
            val t = (1f - distance / pitch).coerceIn(0f, 1f)
            val eased = t * t * (3f - 2f * t)
            val scale = MIN_SCALE + (MAX_SCALE - MIN_SCALE) * eased
            child.scaleX = scale
            child.scaleY = scale
        }
    }

    private fun skipSpinToReveal() {
        val resolved = pendingResolvedChallenge ?: currentChallenge
        stopSpinOnly()
        if (resolved != null && isVisible) {
            showResolvedState(resolved, animate = false)
        }
    }

    private fun stopSpinOnly() {
        spinGeneration++
        isSpinning = false
        pendingResolvedChallenge = null
        preloadTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        preloadTimeoutRunnable = null
        landingHoldRunnable?.let { mainHandler.removeCallbacks(it) }
        landingHoldRunnable = null
        spinAnimator?.cancel()
        spinAnimator = null
        rouletteStrip.removeAllViews()
    }

    // ------------------------------------------------------------------
    // Collectible cards marquee (Locked / Ready teaser)
    // ------------------------------------------------------------------

    private fun showCardsMarquee(aboveOverlay: Boolean, stripAlpha: Float) {
        marqueeViewport.visibility = View.VISIBLE
        marqueeStrip.alpha = stripAlpha

        val cached = cachedCollectibles
        if (cached != null) {
            buildCardsMarquee(cached, aboveOverlay)
            return
        }

        val token = prefs.authToken ?: return
        val generation = loadGeneration
        collectiblesJob?.cancel()
        collectiblesJob = activity.lifecycleScope.launch {
            repository.getCollectibles(token)
                .onSuccess { cards ->
                    cachedCollectibles = cards
                    if (isVisible &&
                        generation == loadGeneration &&
                        marqueeViewport.visibility == View.VISIBLE
                    ) {
                        buildCardsMarquee(cards, aboveOverlay)
                    }
                }
                .onFailure { err ->
                    Log.w(TAG, "Failed to load collectibles for TV marquee", err)
                }
        }
    }

    private fun buildCardsMarquee(cards: List<CollectibleCard>, aboveOverlay: Boolean) {
        val urls = cards.mapNotNull { it.cardUrl }
            .filter { it.isNotBlank() }
            .shuffled()
            .take(MARQUEE_CARD_COUNT)
        if (urls.isEmpty() || !canUseGlide()) return

        marqueeViewport.post {
            stopMarquee()
            if (!isVisible || marqueeViewport.visibility != View.VISIBLE || marqueeViewport.height <= 0) {
                return@post
            }
            marqueeStrip.removeAllViews()

            val topInset = dpToPx(14)
            val maxItemHeight = dpToPx(MARQUEE_MAX_ITEM_HEIGHT_DP)
            val usableHeight = if (aboveOverlay) {
                (marqueeViewport.height * 0.56f).toInt()
            } else {
                (marqueeViewport.height * 0.70f).toInt()
            }
            val itemHeight = (usableHeight - topInset).coerceIn(dpToPx(72), maxItemHeight)
            val itemWidth = (itemHeight * CARD_ASPECT).toInt().coerceAtLeast(1)
            val itemMargin = dpToPx(6)
            val pitch = itemWidth + itemMargin * 2

            repeat(2) {
                urls.forEach { url ->
                    val itemView = ImageView(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(itemWidth, itemHeight).apply {
                            marginStart = itemMargin
                            marginEnd = itemMargin
                        }
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    Glide.with(activity)
                        .load(CardImageUrl.sized(url))
                        .into(itemView)
                    marqueeStrip.addView(itemView)
                }
            }

            val singlePassWidth = urls.size * pitch
            if (singlePassWidth <= 0) return@post

            marqueeStrip.layoutParams = marqueeStrip.layoutParams.apply {
                width = singlePassWidth * 2
            }
            marqueeStrip.requestLayout()

            val offsetY = if (aboveOverlay) {
                -(marqueeViewport.height * 0.14f)
            } else {
                -(marqueeViewport.height * 0.08f)
            }
            marqueeStrip.translationY = offsetY
            marqueeStrip.translationX = 0f

            if (!prefs.animationsEnabled) return@post

            val pxPerSecond = dpToPx(64).coerceAtLeast(1)
            val durationMs = (singlePassWidth.toFloat() / pxPerSecond * 1000f).toLong().coerceAtLeast(1000L)
            val animator = ValueAnimator.ofFloat(0f, -singlePassWidth.toFloat()).apply {
                duration = durationMs
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    marqueeStrip.translationX = anim.animatedValue as Float
                }
            }
            marqueeAnimator = animator
            animator.start()
        }
    }

    private fun stopMarquee() {
        marqueeAnimator?.cancel()
        marqueeAnimator = null
    }

    // ------------------------------------------------------------------
    // Winner card light sweep
    // ------------------------------------------------------------------

    private fun startCardShine(attempt: Int = 0) {
        stopCardShine()
        if (!prefs.animationsEnabled || !isVisible) return

        val availWidth = winnerImage.width - winnerImage.paddingLeft - winnerImage.paddingRight
        val availHeight = winnerImage.height - winnerImage.paddingTop - winnerImage.paddingBottom
        if (availWidth <= 0 || availHeight <= 0) {
            if (attempt < CARD_SHINE_MAX_ATTEMPTS) {
                val retry = Runnable { startCardShine(attempt + 1) }
                shineRunnable = retry
                mainHandler.postDelayed(retry, CARD_SHINE_RETRY_MS)
            }
            return
        }

        val drawable = winnerImage.drawable
        if (drawable == null || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) {
            if (attempt < CARD_SHINE_MAX_ATTEMPTS) {
                val retry = Runnable { startCardShine(attempt + 1) }
                shineRunnable = retry
                mainHandler.postDelayed(retry, CARD_SHINE_RETRY_MS)
            }
            return
        }

        val scale = minOf(
            availWidth.toFloat() / drawable.intrinsicWidth,
            availHeight.toFloat() / drawable.intrinsicHeight
        )
        val drawnWidth = (drawable.intrinsicWidth * scale).toInt()
        val drawnHeight = (drawable.intrinsicHeight * scale).toInt()
        if (drawnWidth <= 0 || drawnHeight <= 0) return

        cardShineClip.layoutParams = cardShineClip.layoutParams.apply {
            width = drawnWidth
            height = drawnHeight
        }
        cardShineClip.requestLayout()
        cardShineClip.visibility = View.VISIBLE

        sweepCardShine(drawnWidth, drawnHeight)
    }

    private fun sweepCardShine(clipWidth: Int, clipHeight: Int) {
        if (!isVisible || !prefs.animationsEnabled) return
        val radians = Math.toRadians(SHINE_ROTATION_DEG.toDouble())
        val travel = clipWidth / 2f + clipHeight / 2f * tan(radians).toFloat()
        if (travel <= 0f) return

        cardShine.animate().cancel()
        cardShine.translationX = -travel
        cardShine.visibility = View.VISIBLE
        cardShine.animate()
            .translationX(travel)
            .setDuration(850L)
            .setInterpolator(LinearInterpolator())
            .withEndAction {
                cardShine.visibility = View.INVISIBLE
                if (!isVisible || resolvedGroup.visibility != View.VISIBLE) return@withEndAction
                val next = Runnable { sweepCardShine(clipWidth, clipHeight) }
                shineRunnable = next
                mainHandler.postDelayed(next, 2200L)
            }
            .start()
    }

    private fun stopCardShine() {
        shineRunnable?.let { mainHandler.removeCallbacks(it) }
        shineRunnable = null
        cardShine.animate().cancel()
        cardShine.visibility = View.INVISIBLE
        cardShineClip.visibility = View.INVISIBLE
    }

    // ------------------------------------------------------------------
    // Right panel: Rarity odds, primary button styling, focus trap
    // ------------------------------------------------------------------

    private fun buildRarityOddsRows(dropTable: List<ChallengeDropTableEntry>) {
        rarityRowsContainer.removeAllViews()
        if (dropTable.isEmpty()) {
            raritySection.visibility = View.GONE
            return
        }

        raritySection.visibility = View.VISIBLE
        val sortedEntries = TvDailyRewardPolicy.sortDropTable(dropTable)
        val dotSize = dpToPx(11)
        val dotMarginEnd = dpToPx(8)
        val rowVerticalMargin = dpToPx(3)

        sortedEntries.forEach { entry ->
            val rarity = entry.rarity.lowercase(Locale.US)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = rowVerticalMargin
                    bottomMargin = rowVerticalMargin
                }
            }
            val dot = View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    marginEnd = dotMarginEnd
                }
            }
            applyRarityBackground(dot, rarity)

            val label = TextView(activity).apply {
                text = activity.getString(rarityNameRes(rarity))
                setTextColor(currentPalette.textPrimary)
                textSize = 12f
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val percent = TextView(activity).apply {
                text = TvDailyRewardPolicy.formatPercent(entry.percent)
                setTextColor(currentPalette.textSecondary)
                textSize = 12f
                maxLines = 1
            }

            row.addView(dot)
            row.addView(label)
            row.addView(percent)
            rarityRowsContainer.addView(row)
        }
    }

    private fun setPrimaryState(mode: PrimaryMode) {
        primaryMode = mode
        when (mode) {
            PrimaryMode.HIDDEN -> {
                btnPrimary.visibility = View.INVISIBLE
                btnPrimary.isEnabled = false
                btnPrimary.isFocusable = false
            }
            PrimaryMode.LOGIN -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.login_button)
                btnPrimary.isEnabled = true
                btnPrimary.isFocusable = true
            }
            PrimaryMode.RETRY -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.retry)
                btnPrimary.isEnabled = true
                btnPrimary.isFocusable = true
            }
            PrimaryMode.LOCKED -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.daily_reward_locked_button)
                btnPrimary.isEnabled = false
                btnPrimary.isFocusable = false
            }
            PrimaryMode.CLAIM -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.daily_reward_claim_button)
                btnPrimary.isEnabled = true
                btnPrimary.isFocusable = true
            }
            PrimaryMode.CLAIMING -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.daily_reward_claiming_button)
                btnPrimary.isEnabled = false
                btnPrimary.isFocusable = false
            }
            PrimaryMode.CLAIMED -> {
                btnPrimary.visibility = View.VISIBLE
                btnPrimary.text = activity.getString(R.string.daily_reward_claimed_button)
                btnPrimary.isEnabled = false
                btnPrimary.isFocusable = false
            }
        }
        stylePrimaryButton()
    }

    private fun stylePrimaryButton() {
        val density = activity.resources.displayMetrics.density
        if (btnPrimary.isEnabled) {
            btnPrimary.background = makeTvButtonStateDrawable(currentPalette.accentFill, 10f, density)
            btnPrimary.setTextColor(currentPalette.onAccentFill)
        } else {
            btnPrimary.background = ThemeEngine.makeRoundedBg(Color.parseColor("#333333"), 10f, density)
            btnPrimary.setTextColor(Color.parseColor("#99FFFFFF"))
        }
    }

    private fun updateFocusLinks() {
        if (isSpinning) {
            loadingGroup.isFocusable = false
            rouletteGroup.isFocusable = true
            rouletteGroup.isFocusableInTouchMode = false
            rouletteGroup.nextFocusUpId = rouletteGroup.id
            rouletteGroup.nextFocusDownId = rouletteGroup.id
            rouletteGroup.nextFocusLeftId = rouletteGroup.id
            rouletteGroup.nextFocusRightId = rouletteGroup.id
            return
        }
        rouletteGroup.isFocusable = false

        if (isClaimInProgress) {
            loadingGroup.isFocusable = true
            loadingGroup.isFocusableInTouchMode = false
            loadingGroup.nextFocusUpId = loadingGroup.id
            loadingGroup.nextFocusDownId = loadingGroup.id
            loadingGroup.nextFocusLeftId = loadingGroup.id
            loadingGroup.nextFocusRightId = loadingGroup.id
            return
        }
        loadingGroup.isFocusable = false

        val primaryCanFocus = btnPrimary.visibility == View.VISIBLE && btnPrimary.isEnabled && btnPrimary.isFocusable
        val refreshCanFocus = btnRefresh.visibility == View.VISIBLE && btnRefresh.isEnabled && btnRefresh.isFocusable
        val closeCanFocus = btnClose.visibility == View.VISIBLE && btnClose.isEnabled && btnClose.isFocusable

        btnClose.nextFocusUpId = btnClose.id
        btnClose.nextFocusLeftId = btnClose.id
        btnClose.nextFocusRightId = btnClose.id
        btnClose.nextFocusDownId = when {
            primaryCanFocus -> btnPrimary.id
            refreshCanFocus -> btnRefresh.id
            else -> btnClose.id
        }

        btnPrimary.nextFocusLeftId = btnPrimary.id
        btnPrimary.nextFocusRightId = btnPrimary.id
        btnPrimary.nextFocusUpId = if (closeCanFocus) btnClose.id else btnPrimary.id
        btnPrimary.nextFocusDownId = if (refreshCanFocus) btnRefresh.id else btnPrimary.id

        btnRefresh.nextFocusLeftId = btnRefresh.id
        btnRefresh.nextFocusRightId = btnRefresh.id
        btnRefresh.nextFocusUpId = when {
            primaryCanFocus -> btnPrimary.id
            closeCanFocus -> btnClose.id
            else -> btnRefresh.id
        }
        btnRefresh.nextFocusDownId = btnRefresh.id
    }

    private fun requestInitialFocus(target: View) {
        target.post {
            if (isVisible && target.visibility == View.VISIBLE && target.isFocusable && target.isEnabled) {
                target.requestFocus()
            } else if (isVisible && btnClose.isFocusable && btnClose.isEnabled) {
                btnClose.requestFocus()
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun cancelOverlayWork() {
        loadGeneration++
        loadJob?.cancel()
        loadJob = null
        claimJob?.cancel()
        claimJob = null
        collectiblesJob?.cancel()
        collectiblesJob = null
        isClaimInProgress = false
        stopMarquee()
        stopCardShine()
        stopSpinOnly()
        winnerImage.animate().cancel()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun notifyAvailability(available: Boolean) {
        if (activity.isDestroyed) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onAvailabilityChanged(available)
        } else {
            activity.runOnUiThread {
                if (!activity.isDestroyed) {
                    onAvailabilityChanged(available)
                }
            }
        }
    }

    private fun updateResetTime(endsAtIso: String?) {
        val formatted = formatResetTime(endsAtIso)
        if (formatted != null) {
            resetText.text = activity.getString(R.string.daily_reward_resets_at, formatted)
            resetText.visibility = View.VISIBLE
        } else {
            resetText.text = ""
            resetText.visibility = View.GONE
        }
    }

    private fun formatResetTime(iso: String?): String? {
        if (iso.isNullOrBlank()) return null
        val patterns = arrayOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
        for (pattern in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val date = parser.parse(iso)
                if (date != null) {
                    return SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(date)
                }
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return null
    }

    private fun applyRarityBackground(view: View, rarity: String) {
        view.tag = "theme_ignore"
        if (rarity == "mythic") {
            view.setBackgroundResource(R.drawable.bg_rarity_mythic)
        } else {
            view.setBackgroundResource(R.drawable.bg_rarity_square)
            (view.background?.mutate() as? GradientDrawable)?.setColor(rarityColor(rarity))
        }
    }

    private fun rarityColor(rarity: String): Int = when (rarity.lowercase(Locale.US)) {
        "common" -> Color.parseColor("#9E9E9E")
        "uncommon" -> Color.parseColor("#4CAF50")
        "rare" -> Color.parseColor("#2D9CDB")
        "epic" -> Color.parseColor("#F5455C")
        "legendary" -> Color.parseColor("#FF9800")
        "mythic" -> Color.parseColor("#7B61FF")
        else -> Color.parseColor("#9E9E9E")
    }

    private fun rarityNameRes(rarity: String): Int = when (rarity.lowercase(Locale.US)) {
        "common" -> R.string.rarity_common
        "uncommon" -> R.string.rarity_uncommon
        "rare" -> R.string.rarity_rare
        "epic" -> R.string.rarity_epic
        "legendary" -> R.string.rarity_legendary
        "mythic" -> R.string.rarity_mythic
        else -> R.string.rarity_common
    }

    private fun makeTvButtonStateDrawable(
        fillColor: Int,
        cornerRadiusDp: Float,
        density: Float
    ): StateListDrawable {
        val focused = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density, Color.WHITE, 2.5f)
        val normal = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun makeSecondaryButtonDrawable(
        accentColor: Int,
        cornerRadiusDp: Float,
        density: Float
    ): StateListDrawable {
        val focusedFill = (accentColor and 0x00FFFFFF) or 0x4D000000
        val focused = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusDp * density
            setColor(focusedFill)
            setStroke((2.5f * density).roundToInt().coerceAtLeast(1), accentColor)
        }
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerRadiusDp * density
            setColor(Color.parseColor("#26FFFFFF"))
            setStroke(0, Color.TRANSPARENT)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun canUseGlide(): Boolean = !activity.isDestroyed && !activity.isFinishing

    private fun dpToPx(dp: Int): Int = (dp * activity.resources.displayMetrics.density).roundToInt()
}
