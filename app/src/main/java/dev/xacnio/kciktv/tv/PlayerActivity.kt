/**
 * File: PlayerActivity.kt
 *
 * Description: Main Activity class for the Player screen.
 *
 * Author: Xacnio
 *
 */

package dev.xacnio.kciktv.tv



import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.util.Log
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.amazonaws.ivs.player.Cue
import com.amazonaws.ivs.player.Player
import com.amazonaws.ivs.player.PlayerException
import com.amazonaws.ivs.player.Quality
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import jp.wasabeef.glide.transformations.BlurTransformation
import dev.xacnio.kciktv.shared.util.CategoryUtils
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import dev.xacnio.kciktv.shared.data.chat.KcikChatWebSocket
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ChatMessage
import dev.xacnio.kciktv.shared.data.model.MessageType
import dev.xacnio.kciktv.shared.data.model.LivestreamResponse
import dev.xacnio.kciktv.shared.data.model.LiveStreamsResponse
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.AuthRepository
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.data.repository.UpdateRepository
import dev.xacnio.kciktv.shared.data.repository.LoginResult
import dev.xacnio.kciktv.shared.data.model.GithubRelease
import dev.xacnio.kciktv.databinding.ActivityPlayerBinding
import dev.xacnio.kciktv.shared.data.api.StreamerChannelData
import dev.xacnio.kciktv.shared.util.Constants


import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import dev.xacnio.kciktv.shared.ui.adapter.ChannelSidebarAdapter
import dev.xacnio.kciktv.shared.ui.adapter.ChatAdapter
import dev.xacnio.kciktv.shared.ui.adapter.ChatQuoteFilter
import dev.xacnio.kciktv.shared.ui.adapter.GenericSelectionAdapter
import dev.xacnio.kciktv.shared.ui.adapter.SelectionItem
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import dev.xacnio.kciktv.shared.util.QRUtils
import dev.xacnio.kciktv.shared.util.SupportedLanguages
import dev.xacnio.kciktv.shared.util.WhatsNewParser
import java.net.NetworkInterface
import java.net.InetAddress
import java.util.Collections
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.TimeZone
import java.util.Locale
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import kotlin.math.abs
import android.app.PendingIntent
import android.app.RemoteAction
import android.app.PictureInPictureParams
import android.util.Rational
import android.content.res.Configuration
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.app.Service
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CompletableDeferred
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.activity.OnBackPressedCallback
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.support.v4.media.MediaMetadataCompat
import androidx.media.session.MediaButtonReceiver
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import android.app.Notification
import dev.xacnio.kciktv.mobile.LoginBrowserProfile
import dev.xacnio.kciktv.mobile.LoginUserAgentHelper
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.mobile.isAllowedLoginNavigation
import dev.xacnio.kciktv.mobile.validatedWebHost
import dev.xacnio.kciktv.shared.PlaybackService
import dev.xacnio.kciktv.shared.data.api.ProxyConfig
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.api.UserResponse
import dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.model.ListChannelVideoDetail
import dev.xacnio.kciktv.shared.data.repository.ChannelListData
import dev.xacnio.kciktv.shared.data.repository.UpdateReleaseSelector
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.mobile.ui.player.PlayerStallPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatBlacklistPolicy
import dev.xacnio.kciktv.shared.ui.chat.ChatFlushPolicy
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.MaterialYouPalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.ui.tv.TvLoginPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvMatureGatePolicy
import dev.xacnio.kciktv.shared.ui.tv.TvModeRoutingPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvPlaybackAbrPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvQrLoginStateMachine
import dev.xacnio.kciktv.shared.ui.tv.TvViewerSessionPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvVodChatPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import dev.xacnio.kciktv.shared.util.DiagnosticExportManager
import dev.xacnio.kciktv.shared.util.DiagnosticLogger
import dev.xacnio.kciktv.shared.util.KickDeepLink
import dev.xacnio.kciktv.shared.util.KickDeepLinkParser
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.BuildConfig

class PlayerActivity : FragmentActivity() {
    
    private var lastSettingsFocusId: String? = null
    private var lastSubSettingsFocusId: String? = null
    private var isLoginWebViewInitialized = false
    private var pendingInstallApkFile: File? = null
    private var exitConfirmDialog: android.app.AlertDialog? = null
    private var activeUpdateDialog: android.app.AlertDialog? = null
    private var activeUpdateDownloadJob: Job? = null
    private var chatMarginAnimator: ValueAnimator? = null
    private var isCleanedUpForExit = false
    private var lastBackNavigationTimeMs = 0L
    private var lastSafeChannelIndex: Int = -1
    private var isUserPaused: Boolean = false

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var prefs: AppPreferences
    private var ivsPlayer: Player? = null
    private lateinit var tvChannelProfileOverlay: TvChannelProfileOverlay
    private lateinit var tvVodPlaybackController: TvVodPlaybackController
    private lateinit var tvVodChatReplayController: TvVodChatReplayController
    private lateinit var tvDailyRewardOverlay: TvDailyRewardOverlay
    private lateinit var tvViewerSessionController: TvViewerSessionController
    private var isActivityStarted: Boolean = false
    private var activeViewerChannelSlug: String? = null
    private var activeViewerChannelId: Long? = null
    private var activeViewerLivestreamId: Long? = null
    private var pendingVodResumePos: Long = 0L
    private var vodLoadJob: Job? = null
    private var tvLiveDvrUrl: String? = null
    private var tvLiveDvrSlug: String? = null
    private var tvLiveDvrPrefetchJob: Job? = null
    private var tvLiveDvrLoadJob: Job? = null
    private var pendingTvDvrRewindSeconds: Int = 0
    private var pendingTvDvrTargetMs: Long? = null
    private var initialChannelsJob: Job? = null
    private var deepLinkJob: Job? = null
    private val revealVideoHandler = Handler(Looper.getMainLooper())
    private var revealVideoRunnable: Runnable? = null

    private fun cancelRevealVideoRunnable() {
        revealVideoRunnable?.let { revealVideoHandler.removeCallbacks(it) }
        revealVideoRunnable = null
    }

    private fun findPlayerSurfaceView(view: View): SurfaceView? {
        if (view is SurfaceView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findPlayerSurfaceView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private suspend fun awaitPlayerSurfaceReady(timeoutMs: Long = 500L): Boolean {
        if (binding.playerView.visibility != View.VISIBLE) {
            binding.playerView.visibility = View.VISIBLE
        }
        val surfaceView = findPlayerSurfaceView(binding.playerView)
        if (surfaceView == null) {
            DiagnosticLogger.w("TvPlayer", "awaitPlayerSurfaceReady: no SurfaceView found under playerView")
            return false
        }
        val holder = surfaceView.holder
        if (holder.surface?.isValid == true) {
            DiagnosticLogger.i("TvPlayer", "awaitPlayerSurfaceReady: surface already valid")
            return true
        }

        val ready = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val callback = object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) {
                        h.removeCallback(this)
                        if (cont.isActive) {
                            cont.resume(true)
                        }
                    }

                    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {}
                    override fun surfaceDestroyed(h: SurfaceHolder) {}
                }
                holder.addCallback(callback)
                cont.invokeOnCancellation {
                    holder.removeCallback(callback)
                }
                if (holder.surface?.isValid == true) {
                    holder.removeCallback(callback)
                    if (cont.isActive) {
                        cont.resume(true)
                    }
                }
            }
        } ?: (holder.surface?.isValid == true)

        if (ready) {
            DiagnosticLogger.i("TvPlayer", "awaitPlayerSurfaceReady: surface ready after wait")
        } else {
            DiagnosticLogger.w(
                "TvPlayer",
                "awaitPlayerSurfaceReady: timed out after ${timeoutMs}ms (valid=${holder.surface?.isValid == true})"
            )
        }
        return ready
    }

    private fun drawerWidthPx(): Float = 268f * resources.displayMetrics.density

    private val isPipMode: Boolean
        get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N && isInPictureInPictureMode

    companion object {
        private const val TAG = "PlayerActivity"
    }

    private var mediaSession: MediaSessionCompat? = null
    
    private var streamCreatedAtMillis: Long? = null
    private var serverClockOffset: Long = 0L // Offset to sync local clock with server
    private val uptimeHandler = Handler(Looper.getMainLooper())
    private val uptimeRunnable = object : Runnable {
        override fun run() {
            updateUptimeDisplay()
            uptimeHandler.postDelayed(this, 1000L)
        }
    }
    private val repository = ChannelRepository()
    private val authRepository = AuthRepository()
    private val updateRepository = UpdateRepository()
    private sealed class TvLoginAttemptOutcome {
        data class HttpResponse(
            val code: Int,
            val body: String,
            val responseCookies: List<String>,
            val transport: String
        ) : TvLoginAttemptOutcome()

        object MissingKpsdkHeaders : TvLoginAttemptOutcome()

        data class JsOrNetworkError(
            val reason: String,
            val transport: String
        ) : TvLoginAttemptOutcome()
    }

    @Volatile
    private var capturedLoginBody: String? = null
    private var tvLoginBrowserProfile: LoginBrowserProfile = LoginUserAgentHelper.buildProfile(null)
    @Volatile
    private var isKpsdkReady: Boolean = false
    @Volatile
    private var tvLoginMainFrameError: Boolean = false
    @Volatile
    private var isDirectTvWebViewRequestPending: Boolean = false
    @Volatile
    private var tvLoginWarmupStartElapsedMs: Long = 0L
    @Volatile
    private var kpsdkReadyDeferred: CompletableDeferred<Unit>? = null
    private var tvLoginWarmupJob: Job? = null
    private var tvEmailLoginJob: Job? = null
    @Volatile
    private var tvLoginAttemptDeferred: CompletableDeferred<TvLoginAttemptOutcome>? = null
    @Volatile
    private var activeTvLoginAttemptId: Long = 0L
    private val tvLoginAttemptIdGenerator = java.util.concurrent.atomic.AtomicLong(0L)
    private var pendingResumeAfterLoginClose: Boolean = false
    private val tvQrLoginStateMachine = TvQrLoginStateMachine()
    private var tvQrSetupJob: Job? = null
    private var tvQrTimeoutJob: Job? = null
    private var tvQrExchangeJob: Job? = null
    private var pendingTvQrBitmap: Bitmap? = null
    private var tvQrSessionStartElapsedMs: Long = 0L
    private var loadingJob: Job? = null
    
    private var allChannels = mutableListOf<ChannelItem>()
    private var currentChannelIndex = 0
    private var nextCursor: String? = null
    private var isChatVisible = false
    private var isStatsVisible = false
    
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable {
        if (TvMatureGatePolicy.shouldAutoHideInfoOverlay(currentState.name)) {
            hideAllOverlays()
        }
    }
    private val statsHandler = Handler(Looper.getMainLooper())
    
    private enum class MenuState { NONE, INFO, QUICK_MENU, SIDEBAR, DRAWER, LOGIN, QUALITY, SEARCH, MATURE_WARNING, CHANNEL_PROFILE, VOD_CONTROLS, DAILY_REWARD }
    
    // Flags
    private var lastIsMobile: Boolean? = null
    private var currentState = MenuState.NONE
    private var isChannelMenu = false
    
    private enum class ListMode { GLOBAL, FOLLOWING, SEARCH }
    private var currentListMode = ListMode.GLOBAL
    
    private var sidebarContext: String = ""
    private var channelSidebarAdapter: ChannelSidebarAdapter? = null
    private var isMatureAcceptedForSession = false
    private var tagScrollAnimator: ValueAnimator? = null
    private var currentProfileBitmap: Bitmap? = null

    private val refreshHandler = Handler(Looper.getMainLooper())
    
    // Channel number input
    private var channelInputBuffer = StringBuilder()
    private val channelInputHandler = Handler(Looper.getMainLooper())
    private val channelInputRunnable = Runnable { processChannelInput() }
    
    // Retry mechanism
    private var retryCount = 0
    private val maxRetryCount = 10
    private val retryDelayMs = 3000L
    private val retryHandler = Handler(Looper.getMainLooper())
    private var isManualQualitySelected = false
    private var preferredManualQuality: TvPlaybackAbrPolicy.ManualQualityPreference? = null
    private var isMobileQualityLimitApplied = false
    private var lastAppliedAutoMaxQualityKey: String? = null
    private var playbackSourceGeneration: Long = 0L
    private var appliedQualitySourceGeneration: Long = -1L
    private var waitingForSourceManifest = false
    private var pendingChannelSlug: String? = null
    private var pendingMatureGateSlug: String? = null
    private var loadedLiveSourceSlug: String? = null
    private var appliedLiveHighStabilityBuffer: Boolean? = null
    private var isSessionPromotedToHighStability = false
    private val recentRebufferTimestampsMs = mutableListOf<Long>()
    private var isNetworkCallbackRegistered = false
    private var matureFocusGuardRunnable: Runnable? = null

    private val tvNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            stabilityHandler.post { onActiveNetworkChanged() }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            stabilityHandler.post { onActiveNetworkChanged() }
        }

        override fun onLost(network: Network) {
            stabilityHandler.post { onActiveNetworkChanged() }
        }
    }

    // Buffering Stall Auto-Reload & Screen-Off Policy
    private val stallHandler = Handler(Looper.getMainLooper())
    private var stallBufferingStartElapsedMs: Long? = null
    private var consecutiveStallAutoReloads = 0
    private var lastStallAutoReloadElapsedMs: Long? = null
    private var isTvAutoReloadInFlight = false
    private var stallAutoReloadRunnable: Runnable? = null
    private var stallScreenOffRunnable: Runnable? = null
    private var stallBackoffResetRunnable: Runnable? = null

    // Stability Watchdog
    private val stabilityHandler = Handler(Looper.getMainLooper())
    private var consecutiveStallTicks = 0
    private var lastWatchdogDecodedFrames = -1
    private var lastWatchdogRenderedFrames = -1
    private var lastWatchdogPositionMs = -1L
    private var isStabilityWatchdogRunning = false
    private val stabilityRunnable = object : Runnable {
        override fun run() {
            if (!isStabilityWatchdogRunning || isVodPlaybackActive()) {
                isStabilityWatchdogRunning = false
                return
            }

            // Re-check network state in case NetworkCallback was unavailable on older OEM builds
            val currentIsMobile = isMobileDataActive()
            if (lastIsMobile != currentIsMobile) {
                lastIsMobile = currentIsMobile
                checkAndApplyTrafficLimits(currentIsMobile)
                applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle = false)
            }

            val player = ivsPlayer
            if (player != null && player.state == Player.State.PLAYING) {
                val recentRebuffers = TvPlaybackAbrPolicy.pruneAndCountRecentRebuffers(
                    recentRebufferTimestampsMs,
                    SystemClock.elapsedRealtime()
                )
                val highStability = TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(
                    isMeteredHotspot = currentIsMobile,
                    recentRebufferCount = recentRebuffers
                ) || isSessionPromotedToHighStability

                val bufferHealthMs = (player.bufferedPosition - player.position).coerceAtLeast(0L)
                val targetRate = TvPlaybackAbrPolicy.computeCatchUpPlaybackRate(
                    catchUpMode = prefs.catchUpMode,
                    highStability = highStability,
                    liveLatencyMs = player.liveLatency,
                    bufferHealthMs = bufferHealthMs,
                    currentRate = player.playbackRate
                )
                if (abs(player.playbackRate - targetRate) > 0.005f) {
                    Log.d(
                        "PlayerActivity",
                        "IVS Catch-up (${prefs.catchUpMode}, highStability=$highStability): latency=${player.liveLatency}ms buffer=${bufferHealthMs}ms -> ${targetRate}x"
                    )
                    player.playbackRate = targetRate
                }

                val stats = player.statistics
                val decoded = stats.decodedFrames
                val rendered = stats.renderedFrames
                val posMs = player.position

                if (lastWatchdogDecodedFrames >= 0 && lastWatchdogPositionMs >= 0L) {
                    val decodedDelta = decoded - lastWatchdogDecodedFrames
                    val renderedDelta = rendered - lastWatchdogRenderedFrames
                    val posDelta = posMs - lastWatchdogPositionMs

                    if (TvPlaybackAbrPolicy.isPlaybackFrozenTick(
                            isPlayingState = true,
                            decodedFramesDelta = decodedDelta,
                            renderedFramesDelta = renderedDelta,
                            positionDeltaMs = posDelta
                        )
                    ) {
                        consecutiveStallTicks++
                        if (TvPlaybackAbrPolicy.shouldTriggerStallRetry(
                                isPlayingState = true,
                                decodedFramesDelta = decodedDelta,
                                renderedFramesDelta = renderedDelta,
                                positionDeltaMs = posDelta,
                                consecutiveStallTicks = consecutiveStallTicks
                            )
                        ) {
                            Log.w(
                                "PlayerActivity",
                                "IVS Stability watchdog triggered: frozen frames & playhead for ${consecutiveStallTicks}s. Retrying..."
                            )
                            resetWatchdogProgressBaseline()
                            isSessionPromotedToHighStability = true
                            scheduleRetry()
                            return
                        }
                    } else {
                        consecutiveStallTicks = 0
                    }
                }

                lastWatchdogDecodedFrames = decoded
                lastWatchdogRenderedFrames = rendered
                lastWatchdogPositionMs = posMs
            } else {
                resetWatchdogProgressBaseline()
            }

            if (isStabilityWatchdogRunning && !isVodPlaybackActive()) {
                stabilityHandler.postDelayed(this, 1000L)
            }
        }
    }
    private val zapHandler = Handler(Looper.getMainLooper())
    private val zapDelayMs: Long get() = prefs.zapDelay.toLong()
    
    // Tier 1: Active Channel Refresh (Every 30 seconds - Hardcoded for "more frequent")
    private val activeChannelRefreshRunnable = object : Runnable {
        override fun run() {
            refreshActiveChannelDetails()
            refreshHandler.postDelayed(this, 30000L) // 30 seconds
        }
    }
    
    // Tier 2: Global List Refresh (User defined interval)
    private val globalListRefreshRunnable = object : Runnable {
        override fun run() {
            refreshGlobalList()
            if (prefs.autoRefreshInterval != -1) {
                val interval = prefs.autoRefreshInterval * 60000L
                refreshHandler.postDelayed(this, interval)
            }
        }
    }
    
    // Chat
    private var chatAdapter: ChatAdapter? = null
    @Volatile
    private var cachedBlockedWords: List<String> = emptyList()
    @Volatile
    private var cachedBlockedUsers: Set<String> = emptySet()
    private var chatWebSocket: KcikChatWebSocket? = null
    private var mockChatSource: dev.xacnio.kciktv.shared.data.mock.MockChatSource? = null
    private val chatHandler = Handler(Looper.getMainLooper())
    private val pendingChatMessages = mutableListOf<ChatMessage>()
    private var isChatFlushScheduled = false
    private var lastChatFlushUptimeMs = 0L
    private val flushChatRunnable = Runnable {
        isChatFlushScheduled = false
        flushPendingTvChatMessages()
    }
    private var chatConnectJob: Job? = null
    private var lastSubscribedSlug: String? = null
    
    // Quick Recovery Polling (For short disconnects)
    private val recoveryHandler = Handler(Looper.getMainLooper())
    private var recoveryAttempts = 0
    private val maxRecoveryAttempts = 12 // 12 * 5s = 60s
    private val recoveryRunnable: Runnable = object : Runnable {
        override fun run() {
            val self = this
            if (recoveryAttempts >= maxRecoveryAttempts) {
                Log.d("PlayerActivity", "Recovery polling timed out after 1 minute.")
                stopRecoveryPolling()
                return
            }
            
            recoveryAttempts++
            val channel = allChannels.getOrNull(currentChannelIndex) ?: return
            
            Log.d("PlayerActivity", "Recovery attempt $recoveryAttempts/12 for: ${channel.slug}")
            
            lifecycleScope.launch {
                repository.getChannelDetails(channel.slug).onSuccess { details ->
                    if (details.livestream != null) {
                        // Stream is BACK!
                        Log.d("PlayerActivity", "Recovery successful! Stream is back online.")
                        stopRecoveryPolling()
                        chatHandler.post {
                            // Update local state and play
                            val updatedChannel = channel.copy(isLive = true)
                            val targetIdx = allChannels.indexOfFirst { it.slug == channel.slug }
                                .takeIf { it != -1 } ?: currentChannelIndex
                            if (targetIdx in allChannels.indices) {
                                allChannels[targetIdx] = updatedChannel
                            }
                            playCurrentChannel(useZapDelay = false, showInfo = true, keepBanner = true)
                        }
                    } else {
                        // Still offline, check if we should keep polling
                        // The user said: "If livestream is null, stop immediately"
                        // But wait, if it's brief disconnect, it might be null for 2 seconds.
                        // Actually, 'livestream' being null in API usually means it's officially over.
                        // I'll follow user's strict rule: stop immediately if null.
                        Log.d("PlayerActivity", "Recovery: Channel is officially offline (livestream null). Stopping polling.")
                        stopRecoveryPolling()
                    }
                }.onFailure {
                    // Network error or something, keep trying
                    recoveryHandler.postDelayed(self, 5000L)
                }
            }
        }
    }
    
    // Touch Gesture Support
    private lateinit var gestureDetector: GestureDetector
    private lateinit var scaleGestureDetector: ScaleGestureDetector
    private var isFitToScreen = false // false = 16:9 (FIT), true = Fill screen (FILL)
    
    // Video Pan Support (for FILL mode)
    private var videoPanX = 0f
    private var videoPanY = 0f
    private var isPanning = false
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    
    // PIP & Background Support
    private var isBackgroundAudioEnabled = false
    private val PIP_CONTROL_ACTION = "dev.xacnio.kciktv.PIP_CONTROL"
    private val EXTRA_CONTROL_TYPE = "type"
    private val CONTROL_TYPE_PLAY_PAUSE = 1
    private val CONTROL_TYPE_LIVE = 2
    private val CONTROL_TYPE_AUDIO_ONLY = 3
    private val CONTROL_TYPE_NEXT = 4
    private val CONTROL_TYPE_PREVIOUS = 5
    
    private val CHANNEL_ID = "kciktv_playback"
    private val NOTIFICATION_ID = 42
    
    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || intent.action != PIP_CONTROL_ACTION) return
            
            when (intent.getIntExtra(EXTRA_CONTROL_TYPE, 0)) {
                CONTROL_TYPE_PLAY_PAUSE -> {
                    if (isVodPlaybackActive()) {
                        tvVodPlaybackController.togglePlayPause()
                    } else if (ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING) {
                        isUserPaused = true
                        ivsPlayer?.pause()
                    } else {
                        isUserPaused = false
                        ivsPlayer?.seekTo(ivsPlayer?.duration ?: 0L)
                        ivsPlayer?.play()
                    }
                    updatePictureInPictureParams()
                    updateMediaSessionState()
                }
                CONTROL_TYPE_LIVE -> {
                    if (!isVodPlaybackActive()) {
                        ivsPlayer?.seekTo(ivsPlayer?.duration ?: 0L)
                        ivsPlayer?.play()
                        updateMediaSessionState()
                    }
                }
                CONTROL_TYPE_AUDIO_ONLY -> {
                    isBackgroundAudioEnabled = true
                    setPowerSavingPlayback(true)
                    // Move to back to exit PIP and hide app
                    moveTaskToBack(true)
                    AppToast.makeText(this@PlayerActivity, getString(R.string.background_audio_active), Toast.LENGTH_SHORT).show()
                    updateMediaSessionState()
                }
                CONTROL_TYPE_NEXT -> {
                    nextChannel()
                    updateMediaSessionState()
                }
                CONTROL_TYPE_PREVIOUS -> {
                    previousChannel()
                    updateMediaSessionState()
                }
            }
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                // Screen turned off - service is already running, just ensure power saving mode
                if (ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING) {
                    Log.d("PlayerActivity", "Screen turned off - ensuring power saving mode")
                    setPowerSavingPlayback(true)
                }
            }
        }
    }

    private val stopPlaybackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PlaybackService.ACTION_STOP_PLAYBACK) {
                Log.d("PlayerActivity", "Received stop playback broadcast - stopping player")
                isUserPaused = true
                ivsPlayer?.pause()
                isBackgroundAudioEnabled = false
                if (::tvViewerSessionController.isInitialized) {
                    tvViewerSessionController.disconnect()
                }
            }
        }
    }

    private val powerSavingHandler = Handler(Looper.getMainLooper())
    private var powerSavingRunnable: Runnable? = null

    private fun setPowerSavingPlayback(enabled: Boolean) {
        // Cancel any pending power saving change
        powerSavingRunnable?.let { powerSavingHandler.removeCallbacks(it) }
        
        // Don't change quality - this causes audio interruption
        // Just log the state change. Audio will continue at current quality.
        // This uses more data but provides seamless background playback.
        if (enabled) {
            Log.d("PlayerActivity", "Background mode: Keeping current quality for seamless audio")
        } else {
            Log.d("PlayerActivity", "Foreground mode: Resuming normal playback")
        }
    }

    private fun setupMediaSession() {
        mediaSession = MediaSessionCompat(this, "KCIKTV").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    ivsPlayer?.play()
                    updateMediaSessionState()
                    updatePictureInPictureParams()
                }
                override fun onPause() {
                    ivsPlayer?.pause()
                    updateMediaSessionState()
                    updatePictureInPictureParams()
                }
                override fun onSkipToNext() {
                    nextChannel()
                }
                override fun onSkipToPrevious() {
                    previousChannel()
                }
            })
            isActive = true
        }
    }

    private fun updateMediaSessionState() {
        val isPlaying = ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING
        val state = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        
        // Update Metadata (Channel & Title)
        allChannels.getOrNull(currentChannelIndex)?.let { channel ->
            val metadataBuilder = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, channel.username)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, channel.title ?: "")
            
            currentProfileBitmap?.let {
                metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it)
                metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, it)
            }
            
            mediaSession?.setMetadata(metadataBuilder.build())
        }

        val stateBuilder = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SEEK_TO or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
            )
            .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1.0f)
        
        mediaSession?.setPlaybackState(stateBuilder.build())
        
        // Push notification if in Background or PIP
        if (isBackgroundAudioEnabled || isPipMode) {
            showNotification()
        } else {
            // Dismiss notification when in foreground
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(NOTIFICATION_ID)
            // Also stop the service
            stopService(Intent(this, PlaybackService::class.java))
        }
    }

    private fun showNotification() {
        val isPlaying = ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING
        val channel = allChannels.getOrNull(currentChannelIndex)
        
        val notificationIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)

        // Previous channel action
        val previousAction = NotificationCompat.Action(android.R.drawable.ic_media_previous, getString(R.string.action_previous),
            PendingIntent.getBroadcast(this, CONTROL_TYPE_PREVIOUS,
            Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PREVIOUS) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        val playPauseAction = if (isPlaying) {
            NotificationCompat.Action(android.R.drawable.ic_media_pause, getString(R.string.pause), 
                PendingIntent.getBroadcast(this, CONTROL_TYPE_PLAY_PAUSE, 
                Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PLAY_PAUSE) }, 
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            NotificationCompat.Action(android.R.drawable.ic_media_play, getString(R.string.play), 
                PendingIntent.getBroadcast(this, CONTROL_TYPE_PLAY_PAUSE, 
                Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PLAY_PAUSE) }, 
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }

        // Next channel action
        val nextAction = NotificationCompat.Action(android.R.drawable.ic_media_next, getString(R.string.action_next),
            PendingIntent.getBroadcast(this, CONTROL_TYPE_NEXT,
            Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_NEXT) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        // Delete intent - when notification is dismissed, stop playback
        val deleteIntent = Intent(this, PlaybackService::class.java).apply {
            action = "STOP"
        }
        val deletePendingIntent = PendingIntent.getService(this, 100, deleteIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(channel?.username ?: "KCIKTV")
            .setContentText(channel?.title ?: getString(R.string.live_stream))
            .setContentIntent(pendingIntent)
            .setDeleteIntent(deletePendingIntent)
            .setOngoing(isPlaying)
            .setPriority(NotificationCompat.PRIORITY_LOW) // Required for background media
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLargeIcon(currentProfileBitmap)
            .addAction(previousAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(MediaNotificationCompat.MediaStyle()
                .setMediaSession(mediaSession?.sessionToken)
                .setShowActionsInCompactView(0, 1, 2)) // Show all 3 buttons in compact view
            .build()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
        
        // Start Foreground Service to prevent background kill
        if (isBackgroundAudioEnabled && isPlaying && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            PlaybackService.pendingNotification = notification
            PlaybackService.pendingNotificationId = NOTIFICATION_ID
            val serviceIntent = Intent(this, PlaybackService::class.java).apply {
                putExtra("notificationId", NOTIFICATION_ID)
            }
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    startForegroundService(serviceIntent)
                } else {
                    startService(serviceIntent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start PlaybackService in updateNotification", e)
            }
        }
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val name = "KCIKTV Playback"
            val descriptionText = "Media controls for background playback"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(false)
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * Start foreground service immediately when playback begins.
     * This ensures seamless audio when screen is locked (no interruption).
     * The notification will show, but this is necessary for uninterrupted background playback.
     */
    private fun startBackgroundPlayback() {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
        val isPlaying = ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING
        if (!isPlaying) return
        
        val channel = allChannels.getOrNull(currentChannelIndex)
        
        val notificationIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)

        // Previous channel action
        val previousAction = NotificationCompat.Action(android.R.drawable.ic_media_previous, getString(R.string.action_previous),
            PendingIntent.getBroadcast(this, CONTROL_TYPE_PREVIOUS,
            Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PREVIOUS) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        val playPauseAction = NotificationCompat.Action(android.R.drawable.ic_media_pause, getString(R.string.pause), 
            PendingIntent.getBroadcast(this, CONTROL_TYPE_PLAY_PAUSE, 
            Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PLAY_PAUSE) }, 
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        // Next channel action
        val nextAction = NotificationCompat.Action(android.R.drawable.ic_media_next, getString(R.string.action_next),
            PendingIntent.getBroadcast(this, CONTROL_TYPE_NEXT,
            Intent(PIP_CONTROL_ACTION).apply { setPackage(packageName); putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_NEXT) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

        // Delete intent - when notification is dismissed, stop playback
        val deleteIntent = Intent(this, PlaybackService::class.java).apply {
            action = "STOP"
        }
        val deletePendingIntent = PendingIntent.getService(this, 100, deleteIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(channel?.username ?: "KCIKTV")
            .setContentText(channel?.title ?: getString(R.string.live_stream))
            .setContentIntent(pendingIntent)
            .setDeleteIntent(deletePendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLargeIcon(currentProfileBitmap)
            .addAction(previousAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(MediaNotificationCompat.MediaStyle()
                .setMediaSession(mediaSession?.sessionToken)
                .setShowActionsInCompactView(0, 1, 2))
            .build()

        // Start Foreground Service immediately
        PlaybackService.pendingNotification = notification
        PlaybackService.pendingNotificationId = NOTIFICATION_ID
        val serviceIntent = Intent(this, PlaybackService::class.java).apply {
            putExtra("notificationId", NOTIFICATION_ID)
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            Log.d("PlayerActivity", "Background playback service started immediately")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start background PlaybackService", e)
        }
    }
    
    // JavaScript Interface for TV WebView login KPSDK readiness and direct WebView fallback responses
    inner class LoginJsInterface {
        @JavascriptInterface
        fun onKpsdkReady() {
            val elapsedMs = if (tvLoginWarmupStartElapsedMs > 0L) {
                (SystemClock.elapsedRealtime() - tvLoginWarmupStartElapsedMs).coerceAtLeast(0L)
            } else {
                0L
            }
            val wasReady = isKpsdkReady
            isKpsdkReady = true
            kpsdkReadyDeferred?.complete(Unit)
            if (!wasReady) {
                DiagnosticLogger.i("TvEmailLogin", "KPSDK ready (elapsedMs=$elapsedMs)")
            }
        }

        @JavascriptInterface
        fun onDirectLoginResponse(attemptId: Long, statusCode: Int, responseBody: String) {
            if (attemptId != activeTvLoginAttemptId || !isDirectTvWebViewRequestPending) return
            val deferred = tvLoginAttemptDeferred ?: return
            isDirectTvWebViewRequestPending = false
            capturedLoginBody = null
            deferred.complete(
                TvLoginAttemptOutcome.HttpResponse(
                    code = statusCode,
                    body = responseBody,
                    responseCookies = emptyList(),
                    transport = "webview_direct"
                )
            )
        }

        @JavascriptInterface
        fun onDirectLoginError(attemptId: Long, reason: String) {
            if (attemptId != activeTvLoginAttemptId) return
            val deferred = tvLoginAttemptDeferred ?: return
            val transport = if (isDirectTvWebViewRequestPending) "webview_direct" else "okhttp_intercept"
            isDirectTvWebViewRequestPending = false
            capturedLoginBody = null
            deferred.complete(
                TvLoginAttemptOutcome.JsOrNetworkError(
                    reason = reason.take(64),
                    transport = transport
                )
            )
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val basePrefs = AppPreferences(newBase)
        val systemLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            android.content.res.Resources.getSystem().configuration.locales.get(0)
        } else {
            @Suppress("DEPRECATION")
            android.content.res.Resources.getSystem().configuration.locale
        }
        val locale = SupportedLanguages.resolveLocale(basePrefs.language, systemLocale)
        Locale.setDefault(locale)
        val config = Configuration()
        config.setLocale(locale)
        val localizedContext = newBase.createConfigurationContext(config)
        super.attachBaseContext(localizedContext)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = AppPreferences(this)
        dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
        applyLocale()
        ThemeEngine.installInflaterFactory(this)
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })
        
        // Force LTR layout regardless of language
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        
        // Enable immersive fullscreen mode
        enableImmersiveMode()
        
        // Keep screen on while watching video
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        // Restore last list mode
        try {
            currentListMode = ListMode.valueOf(prefs.lastListMode)
            // If Following but not logged in, fallback to Global
            if (currentListMode == ListMode.FOLLOWING && !prefs.isLoggedIn) {
                currentListMode = ListMode.GLOBAL
            }
        } catch (e: Exception) {
            currentListMode = ListMode.GLOBAL
        }

        // Register PIP receiver early
        val filter = IntentFilter(PIP_CONTROL_ACTION)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pipReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(pipReceiver, filter)
        }
        
        // Register Screen State Receiver
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenStateReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenStateReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        }
        
        // Register Stop Playback Receiver (when notification is dismissed)
        val stopFilter = IntentFilter(PlaybackService.ACTION_STOP_PLAYBACK)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stopPlaybackReceiver, stopFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stopPlaybackReceiver, stopFilter)
        }

        createNotificationChannel()
        setupMediaSession()
        
        setupGestureDetectors()
        setupQuickMenu()
        setupRecyclerView()
        setupChat()
        // Always use IVS Player
        binding.playerView.visibility = View.VISIBLE
        initializeIVSPlayer()
        setupTvProfileAndVod()
        tvViewerSessionController = TvViewerSessionController(
            repository = repository,
            prefs = prefs,
            scope = lifecycleScope
        )
        tvDailyRewardOverlay = TvDailyRewardOverlay(
            activity = this,
            rootView = binding.tvDailyRewardInclude.root,
            repository = repository,
            prefs = prefs,
            onRequestLogin = { showLoginPanel() },
            onClose = { hideAllOverlays() },
            onAvailabilityChanged = { ready -> updateDailyRewardBadge(ready) }
        )
        applySettings() // Call after setup
        setupDrawer()
        setupSearch()
        setupMatureWarning()
        updateLanguageFilterButtonText()
        
        if (!handleIncomingDeepLinkInternal(intent)) {
            loadInitialChannels()
        }
        
        checkForUpdates()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingDeepLink(intent)
    }

    private fun handleIncomingDeepLink(intent: Intent?) {
        handleIncomingDeepLinkInternal(intent)
    }

    private fun handleIncomingDeepLinkInternal(intent: Intent?): Boolean {
        val rawUrl = extractAndConsumeDeepLinkUrl(intent) ?: return false
        val deepLink = KickDeepLinkParser.parse(rawUrl) ?: return false

        when (deepLink) {
            is KickDeepLink.Home -> {
                if (allChannels.isEmpty()) {
                    return false
                }
                if (isVodPlaybackActive()) {
                    stopVodPlaybackIfActive()
                    playCurrentChannel(useZapDelay = false, showInfo = true)
                }
                hideAllOverlays()
                return true
            }
            is KickDeepLink.Following -> {
                deepLinkJob?.cancel()
                initialChannelsJob?.cancel()
                if (!prefs.isLoggedIn) {
                    AppToast.makeText(this, getString(R.string.not_logged_in), Toast.LENGTH_SHORT).show()
                    if (allChannels.isEmpty()) {
                        currentListMode = ListMode.GLOBAL
                        return false
                    }
                    return true
                }
                stopVodPlaybackIfActive()
                hideAllOverlays()
                currentListMode = ListMode.FOLLOWING
                prefs.lastListMode = ListMode.FOLLOWING.name
                updateDrawerUserInfo()
                allChannels.clear()
                currentChannelIndex = 0
                channelSidebarAdapter?.replaceChannels(allChannels, 0, nextCursor != null)
                loadInitialChannels()
                return true
            }
            is KickDeepLink.Channel -> {
                deepLinkJob?.cancel()
                initialChannelsJob?.cancel()
                when (deepLink.tab) {
                    KickDeepLink.ChannelTab.HOME,
                    KickDeepLink.ChannelTab.ABOUT,
                    KickDeepLink.ChannelTab.VIDEOS,
                    KickDeepLink.ChannelTab.CLIPS -> {
                        stopVodPlaybackIfActive()
                        openChannelProfileBySlug(deepLink.slug)
                    }
                    KickDeepLink.ChannelTab.LIVE_OR_PROFILE -> {
                        binding.sidebarLoadingBar.visibility = View.VISIBLE
                        deepLinkJob = lifecycleScope.launch {
                            val result = repository.getChannelDetails(deepLink.slug)
                            if (isFinishing || isDestroyed) return@launch
                            binding.sidebarLoadingBar.visibility = View.GONE
                            result.onSuccess { detail ->
                                val channelItem = ChannelItem.fromChannelDetailResponse(detail)
                                stopVodPlaybackIfActive()
                                if (channelItem.isLive) {
                                    playLiveFromProfile(channelItem)
                                } else {
                                    openChannelProfileBySlug(
                                        deepLink.slug,
                                        channelItem.username.takeIf { it.isNotBlank() }
                                    )
                                }
                            }.onFailure {
                                stopVodPlaybackIfActive()
                                openChannelProfileBySlug(deepLink.slug)
                            }
                        }
                    }
                }
                return true
            }
            is KickDeepLink.Video -> {
                deepLinkJob?.cancel()
                initialChannelsJob?.cancel()
                binding.sidebarLoadingBar.visibility = View.VISIBLE
                deepLinkJob = lifecycleScope.launch {
                    val resolvedVideo = repository.getVideo(deepLink.videoId, null, deepLink.channelSlug).getOrNull()
                    if (isFinishing || isDestroyed) return@launch
                    val playbackSource = resolvedVideo?.source?.takeIf { it.isNotBlank() }
                        ?: resolvedVideo?.let { video ->
                            val slug = deepLink.channelSlug?.takeIf { it.isNotBlank() }
                                ?: video.livestream?.channel?.slug?.takeIf { it.isNotBlank() }
                            val channelId = video.livestream?.channel?.id?.takeIf { it > 0L }
                            val uuid = video.uuid?.takeIf { it.isNotBlank() } ?: deepLink.videoId
                            if (channelId != null || slug != null) {
                                repository.resolveVideoPlaybackUrl(channelId, uuid, slug)
                                    .getOrNull()
                                    ?.takeIf { it.isNotBlank() }
                            } else {
                                null
                            }
                        }
                    binding.sidebarLoadingBar.visibility = View.GONE
                    if (resolvedVideo != null && playbackSource != null) {
                        val listVideo = buildListChannelVideoFromChannelVideo(
                            video = resolvedVideo.copy(source = playbackSource),
                            videoId = deepLink.videoId,
                            channelSlug = deepLink.channelSlug
                        )
                        val channelItem = buildChannelItemFromChannelVideo(
                            video = resolvedVideo,
                            channelSlug = deepLink.channelSlug
                        )
                        playVodInTv(listVideo, channelItem, startTimeMs = deepLink.startTimeMs)
                    } else {
                        val fallbackSlug = deepLink.channelSlug?.takeIf { it.isNotBlank() }
                            ?: resolvedVideo?.livestream?.channel?.slug?.takeIf { it.isNotBlank() }
                        if (fallbackSlug != null) {
                            stopVodPlaybackIfActive()
                            openChannelProfileBySlug(fallbackSlug)
                        } else {
                            AppToast.makeText(
                                this@PlayerActivity,
                                getString(R.string.deeplink_unsupported),
                                Toast.LENGTH_SHORT
                            ).show()
                            if (allChannels.isEmpty()) {
                                loadInitialChannels()
                            }
                        }
                    }
                }
                return true
            }
            is KickDeepLink.Clip -> {
                val slug = deepLink.channelSlug?.takeIf { it.isNotBlank() }
                if (slug != null) {
                    deepLinkJob?.cancel()
                    initialChannelsJob?.cancel()
                    stopVodPlaybackIfActive()
                    openChannelProfileBySlug(slug)
                    return true
                }
                AppToast.makeText(this, getString(R.string.deeplink_unsupported), Toast.LENGTH_SHORT).show()
                return allChannels.isNotEmpty()
            }
            is KickDeepLink.Browse,
            is KickDeepLink.Category,
            is KickDeepLink.Search,
            is KickDeepLink.WebFallback -> {
                AppToast.makeText(this, getString(R.string.deeplink_unsupported), Toast.LENGTH_SHORT).show()
                return allChannels.isNotEmpty()
            }
        }
    }

    private fun extractAndConsumeDeepLinkUrl(intent: Intent?): String? {
        if (intent == null) return null
        val extraUrl = intent.getStringExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL)
            ?.takeIf { it.isNotBlank() }
        if (extraUrl != null) {
            intent.removeExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL)
            intent.data = null
            return extraUrl
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val dataUrl = intent.dataString?.takeIf { it.isNotBlank() }
            if (dataUrl != null) {
                intent.data = null
                return dataUrl
            }
        }
        return null
    }

    private fun buildListChannelVideoFromChannelVideo(
        video: dev.xacnio.kciktv.shared.data.model.ChannelVideo,
        videoId: String,
        channelSlug: String?
    ): ListChannelVideo {
        val vChannel = video.livestream?.channel
        return ListChannelVideo(
            id = video.id ?: video.liveStreamId ?: 0L,
            slug = video.livestream?.slug ?: channelSlug,
            channelId = vChannel?.id,
            createdAt = video.createdAt,
            sessionTitle = video.sessionTitle,
            isLive = video.isLive,
            startTime = video.livestream?.startTime,
            source = video.source,
            duration = video.duration,
            language = video.language,
            viewerCount = video.viewerCount,
            thumbnail = video.thumbnail,
            views = video.views,
            video = ListChannelVideoDetail(
                id = video.id ?: 0L,
                liveStreamId = video.liveStreamId,
                slug = video.livestream?.slug,
                uuid = video.uuid?.takeIf { it.isNotBlank() } ?: videoId,
                createdAt = video.createdAt,
                updatedAt = video.updatedAt
            ),
            channel = vChannel,
            categories = video.categories
        )
    }

    private fun buildChannelItemFromChannelVideo(
        video: dev.xacnio.kciktv.shared.data.model.ChannelVideo,
        channelSlug: String?
    ): ChannelItem {
        val vChannel = video.livestream?.channel
        val resolvedSlug = vChannel?.slug?.takeIf { it.isNotBlank() }
            ?: channelSlug?.takeIf { it.isNotBlank() }
            ?: ""
        val resolvedUsername = vChannel?.user?.username?.takeIf { it.isNotBlank() }
            ?: resolvedSlug
        val firstCategory = video.categories?.firstOrNull()
        return ChannelItem(
            id = vChannel?.id?.toString() ?: "",
            slug = resolvedSlug,
            username = resolvedUsername,
            title = video.sessionTitle,
            viewerCount = video.viewerCount ?: 0,
            thumbnailUrl = video.thumbnail?.src,
            profilePicUrl = vChannel?.user?.profilePic,
            playbackUrl = null,
            categoryName = firstCategory?.name,
            categorySlug = firstCategory?.slug,
            language = video.language,
            isLive = false
        )
    }

    private fun enableImmersiveMode() {
        @Suppress("DEPRECATION")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isPipMode) {
            enableImmersiveMode()
        }
    }

    /**
     * Check if running on Android TV
     */
    private fun isTvDevice(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager
        return uiModeManager.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    }

    // ==================== Picture-in-Picture (PIP) Support ====================
    
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On mobile: Enter PIP when user presses home button IF auto-pip is enabled
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !isTvDevice() && prefs.autoPipEnabled) {
            val isPlaying = ivsPlayer?.state == Player.State.PLAYING
            if (isPlaying) {
                enterPipMode()
            }
        }
    }

    private fun enterPipMode() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            try {
                // Receiver is now registered in onCreate
                getPipParams()?.let { params ->
                    enterPictureInPictureMode(params)
                }
            } catch (e: Exception) {
                Log.e("PlayerActivity", "Failed to enter PIP mode: ${e.message}")
            }
        }
    }

    private fun getPipParams(): PictureInPictureParams? {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val aspectRatio = Rational(16, 9)
            val actions = mutableListOf<RemoteAction>()
            
            // 1. Live Action (Left)
            val liveIntent = Intent(PIP_CONTROL_ACTION).apply {
                setPackage(packageName)
                putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_LIVE)
            }
            val livePendingIntent = PendingIntent.getBroadcast(this, CONTROL_TYPE_LIVE, liveIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            
            actions.add(RemoteAction(
                Icon.createWithResource(this, R.drawable.ic_pip_live),
                getString(R.string.live),
                getString(R.string.pip_action_return_to_live),
                livePendingIntent
            ))

            // 2. Play/Pause Action (Center)
            val isPlaying = ivsPlayer?.state == com.amazonaws.ivs.player.Player.State.PLAYING
            val iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            val title = getString(if (isPlaying) R.string.pause else R.string.play)
            
            val intent = Intent(PIP_CONTROL_ACTION).apply {
                setPackage(packageName)
                putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PLAY_PAUSE)
            }
            val pendingIntent = PendingIntent.getBroadcast(this, CONTROL_TYPE_PLAY_PAUSE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            
            actions.add(RemoteAction(
                Icon.createWithResource(this, iconRes),
                title,
                title,
                pendingIntent
            ))
            
            // 3. Audio Only Action (Right) — handheld only
            if (!isTvDevice()) {
                val audioIntent = Intent(PIP_CONTROL_ACTION).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_AUDIO_ONLY)
                }
                val audioPendingIntent = PendingIntent.getBroadcast(this, CONTROL_TYPE_AUDIO_ONLY, audioIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val audioTitle = getString(R.string.setting_background_audio)
                
                actions.add(RemoteAction(
                    Icon.createWithResource(this, R.drawable.ic_pip_headset),
                    audioTitle,
                    audioTitle,
                    audioPendingIntent
                ))
            }

            return PictureInPictureParams.Builder()
                .setAspectRatio(aspectRatio)
                .setActions(actions)
                .build()
        }
        return null
    }

    private fun updatePictureInPictureParams() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            if (isPipMode) {
                getPipParams()?.let { setPictureInPictureParams(it) }
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        } else {
            @Suppress("DEPRECATION")
            super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        }
        
        if (isInPictureInPictureMode) {
            val wasMatureWarning = currentState == MenuState.MATURE_WARNING
            cancelMatureFocusGuard()
            clearPendingTvChatBuffer()
            setInfoOverlayMarqueeActive(false)
            chatMarginAnimator?.cancel()
            chatMarginAnimator = null
            binding.chatPanel.animate().withEndAction(null).cancel()
            (binding.playerContainer.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                if (lp.marginEnd != 0) {
                    lp.marginEnd = 0
                    binding.playerContainer.layoutParams = lp
                }
            }
            if (isChatVisible) {
                chatWebSocket?.unsubscribeFromChat()
                chatAdapter?.clearMessages()
            }
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = false,
                    isPipMode = true,
                    isActivityStarted = isActivityStarted
                )
            }

            // Hide UI elements in PIP mode without affecting player state
            binding.channelInfoOverlay.visibility = View.GONE
            binding.quickMenuOverlay.visibility = View.GONE
            binding.sidebarMenu.visibility = View.GONE
            binding.menuScrim.visibility = View.GONE
            binding.drawerPanel.visibility = View.GONE
            binding.loginPanel.visibility = View.GONE
            binding.qualityPopup.visibility = View.GONE
            binding.chatPanel.visibility = View.GONE
            binding.statsOverlay.visibility = View.GONE
            binding.searchPanel.visibility = View.GONE
            binding.matureWarningOverlay.visibility = View.GONE
            binding.errorPanel.visibility = View.GONE
            binding.channelInputOverlay.visibility = View.GONE
            binding.btnOfflineOpenChannel.visibility = View.GONE
            if (::tvChannelProfileOverlay.isInitialized) {
                tvChannelProfileOverlay.hide()
            }
            if (::tvVodPlaybackController.isInitialized) {
                tvVodPlaybackController.hideControls()
            }
            if (::tvDailyRewardOverlay.isInitialized && tvDailyRewardOverlay.isVisible) {
                tvDailyRewardOverlay.hide()
            }
            if (currentState == MenuState.LOGIN ||
                tvQrLoginStateMachine.state.phase != TvQrLoginStateMachine.Phase.IDLE ||
                binding.webViewContainer.visibility == View.VISIBLE
            ) {
                pendingResumeAfterLoginClose = false
                cleanupTvLoginSession(unloadWebView = true)
            }
            binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            isChatVisible = false
            isStatsVisible = false
            currentState = MenuState.NONE
            
            if (!wasMatureWarning && !isUserPaused && ivsPlayer?.state != Player.State.PLAYING) {
                ivsPlayer?.play()
            }
        } else {
            // Restore immersive mode when exiting PIP
            enableImmersiveMode()
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = isChatVisible,
                    isPipMode = false,
                    isActivityStarted = isActivityStarted
                )
            }
            
            // User requirement: If background audio is OFF, stop playback when PIP ends
            if (!prefs.backgroundAudioEnabled && !isBackgroundAudioEnabled && !isTvDevice()) {
                ivsPlayer?.pause()
                isBackgroundAudioEnabled = false
                if (::tvViewerSessionController.isInitialized) {
                    tvViewerSessionController.disconnect()
                }
                stopService(Intent(this, PlaybackService::class.java))
            }
        }
    }

    private fun setupSearch() {
        binding.searchEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                performSearch(binding.searchEditText.text.toString())
                true
            } else false
        }
    }

    private fun setupGestureDetectors() {
        // Swipe gesture detector
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            private val SWIPE_THRESHOLD = 100
            private val SWIPE_VELOCITY_THRESHOLD = 100
            private val EDGE_DEADZONE_DP = 24 // Reduced from 48 for better mobile responsiveness
            private val TOP_DEADZONE_DP = 80 // Top edge deadzone for notification panel



            private fun isInDeadzone(x: Float): Boolean {
                val deadzonePx = EDGE_DEADZONE_DP * resources.displayMetrics.density
                val screenWidth = resources.displayMetrics.widthPixels
                return x < deadzonePx || x > screenWidth - deadzonePx
            }
            
            private fun isInTopDeadzone(y: Float): Boolean {
                val deadzonePx = TOP_DEADZONE_DP * resources.displayMetrics.density
                return y < deadzonePx
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (scaleGestureDetector.isInProgress || isPanning) return false
                if (e1 == null) return false
                
                // If touch starts inside an active menu area, ignore it (let the menu itself handle it)
                val insideMenu = isInsideMenu(e1.x, e1.y)
                val inDeadzone = isInDeadzone(e1.x)
                val inTopDeadzone = isInTopDeadzone(e1.y)
                
                if (insideMenu || inDeadzone || inTopDeadzone) {
                    return false
                }
                
                val diffX = e2.x - e1.x
                val diffY = e2.y - e1.y
                
                // Determine if it's a horizontal or vertical swipe
                if (TvModeRoutingPolicy.isHorizontalSwipe(
                        diffX = diffX,
                        diffY = diffY,
                        velocityX = velocityX,
                        velocityY = velocityY,
                        distanceThreshold = SWIPE_THRESHOLD.toFloat(),
                        velocityThreshold = SWIPE_VELOCITY_THRESHOLD.toFloat()
                    )
                ) {
                    if (diffX > 0) {
                        // Swipe right -> Chat (in NONE) or BACK (if menu open)
                        if (currentState == MenuState.NONE) {
                            onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, null)
                        } else {
                            handleBackNavigation()
                        }
                    } else {
                        // Swipe left
                        if (currentState == MenuState.SEARCH) return true // Disable Swipe Left in Search

                        // Swipe left -> Progression logic and not settings
                        if (currentState == MenuState.SIDEBAR && isChannelMenu) {
                            showDrawer()
                        } else if (currentState == MenuState.NONE || currentState == MenuState.INFO) {
                            showChannelSidebar()
                        } else {
                            onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, null)
                        }
                    }
                    return true
                } else if (kotlin.math.abs(diffY) >= kotlin.math.abs(diffX)) {
                    // Vertical swipe (Context-aware: Channel change if NONE, Navigation if Menu open)
                    if (currentState == MenuState.SEARCH) return true // Disable Vertical Swipe in Search

                    if (kotlin.math.abs(diffY) > SWIPE_THRESHOLD && kotlin.math.abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffY > 0) {
                            onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, null)
                        } else {
                            onKeyDown(KeyEvent.KEYCODE_DPAD_UP, null)
                        }
                        return true
                    }
                }
                return false
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (scaleGestureDetector.isInProgress) return false
                if (System.currentTimeMillis() - lastBackNavigationTimeMs < 450L) return true
                
                val insideMenu = isInsideMenu(e.x, e.y)
                if (insideMenu) return false

                if (::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible) {
                    return false
                }

                if (isVodPlaybackActive()) {
                    if (tvVodPlaybackController.isControlsVisible) {
                        tvVodPlaybackController.hideControls()
                        currentState = MenuState.NONE
                    } else {
                        tvVodPlaybackController.showControls(focusSeekBar = false)
                        currentState = MenuState.VOD_CONTROLS
                    }
                    return true
                }
                
                // Tapping outside an open menu or chat dismisses/steps back cleanly
                if (currentState != MenuState.NONE && currentState != MenuState.INFO) {
                    handleBackNavigation()
                    return true
                }
                
                // Otherwise (NONE or INFO), handle the Remote OK logic (Info -> Quick Menu)
                if (binding.channelInfoOverlay.visibility == View.VISIBLE) {
                    showQuickMenu()
                } else {
                    showInfoOverlay()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (scaleGestureDetector.isInProgress) return false
                if (currentState != MenuState.NONE) return false
                // Double tap -> Toggle video format
                toggleVideoFormat()
                return true
            }
        })

        // Pinch zoom gesture detector for video format toggle
        scaleGestureDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private var scaleFactor = 1f

            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                scaleFactor = 1f
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                scaleFactor *= detector.scaleFactor
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                // If significant scale change occurred, toggle format
                if (scaleFactor > 1.3f || scaleFactor < 0.7f) {
                    toggleVideoFormat()
                }
            }
        })
    }

    private fun toggleVideoFormat() {
        isFitToScreen = !isFitToScreen
        // Reset pan when changing format
        resetVideoPan()
        
        if (isFitToScreen) {
            // Fit to screen (default) - video fills screen, may crop edges
            binding.playerView.resizeMode = com.amazonaws.ivs.player.ResizeMode.FILL
            AppToast.makeText(this, getString(R.string.format_fit), Toast.LENGTH_SHORT).show()
        } else {
            // 16:9 format (may have black bars, no cropping)
            binding.playerView.resizeMode = com.amazonaws.ivs.player.ResizeMode.FIT
            AppToast.makeText(this, "16:9", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetVideoPan() {
        videoPanX = 0f
        videoPanY = 0f
        binding.playerView.translationX = 0f
        binding.playerView.translationY = 0f
    }

    private fun isViewHit(view: View, x: Float, y: Float): Boolean {
        if (view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0) return false
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        return x >= loc[0] && x <= loc[0] + view.width &&
            y >= loc[1] && y <= loc[1] + view.height
    }

    private fun isInsideMenu(x: Float, y: Float): Boolean {
        return isViewHit(binding.drawerPanel, x, y) ||
            isViewHit(binding.sidebarMenu, x, y) ||
            isViewHit(binding.quickMenuOverlay, x, y) ||
            isViewHit(binding.qualityPopup, x, y) ||
            isViewHit(binding.loginPanel, x, y) ||
            isViewHit(binding.searchPanel, x, y) ||
            isViewHit(binding.matureWarningOverlay, x, y) ||
            isViewHit(binding.chatPanel, x, y) ||
            isViewHit(binding.btnOfflineOpenChannel, x, y) ||
            isViewHit(binding.tvChannelProfileInclude.tvChannelProfileOverlay, x, y) ||
            isViewHit(binding.tvVodControlsInclude.tvVodControlsOverlay, x, y) ||
            isViewHit(binding.tvDailyRewardInclude.tvDailyRewardOverlay, x, y)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Feed both gesture detectors
        scaleGestureDetector.onTouchEvent(ev)
        val handledByGesture = gestureDetector.onTouchEvent(ev)
        
        val insideMenu = isInsideMenu(ev.x, ev.y)
        
        // If it's a gesture in the empty area, consume it here to prevent 
        // underlying views (like RecyclerView or Player) from reacting.
        if (!insideMenu && handledByGesture && currentState == MenuState.NONE) {
            handlePanning(ev)
            return true 
        }

        handlePanning(ev)
        
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            isPanning = false
        }
        
        return super.dispatchTouchEvent(ev)
    }

    private fun handlePanning(ev: MotionEvent) {
        if (isFitToScreen && ev.pointerCount == 2) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    isPanning = true
                    lastTouchX = (ev.getX(0) + ev.getX(1)) / 2
                    lastTouchY = (ev.getY(0) + ev.getY(1)) / 2
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isPanning && ev.pointerCount >= 2) {
                        val currentX = (ev.getX(0) + ev.getX(1)) / 2
                        val currentY = (ev.getY(0) + ev.getY(1)) / 2
                        
                        val deltaX = currentX - lastTouchX
                        val deltaY = currentY - lastTouchY
                        
                        val screenWidth = binding.playerContainer.width.toFloat()
                        val screenHeight = binding.playerContainer.height.toFloat()
                        if (screenWidth <= 0f || screenHeight <= 0f) return
                        
                        val quality = ivsPlayer?.quality
                        val qW = quality?.width?.takeIf { it > 0 }?.toFloat() ?: 1920f
                        val qH = quality?.height?.takeIf { it > 0 }?.toFloat() ?: 1080f
                        val videoAspect = qW / qH
                        val screenAspect = screenWidth / screenHeight
                        
                        var maxPanX = 0f
                        var maxPanY = 0f
                        
                        if (videoAspect > screenAspect) {
                            val scaledVideoWidth = screenHeight * videoAspect
                            maxPanX = ((scaledVideoWidth - screenWidth) / 2f).coerceAtLeast(0f)
                        } else {
                            val scaledVideoHeight = screenWidth / videoAspect
                            maxPanY = ((scaledVideoHeight - screenHeight) / 2f).coerceAtLeast(0f)
                        }
                        
                        videoPanX = (videoPanX + deltaX).coerceIn(-maxPanX, maxPanX)
                        videoPanY = (videoPanY + deltaY).coerceIn(-maxPanY, maxPanY)
                        
                        binding.playerView.translationX = videoPanX
                        binding.playerView.translationY = videoPanY
                        
                        lastTouchX = currentX
                        lastTouchY = currentY
                    }
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return super.onTouchEvent(event)
    }

    private fun setupRecyclerView() {
        val palette = ThemeEngine.resolve(this, prefs)
        binding.sidebarRecyclerView.layoutManager = LinearLayoutManager(this)
        channelSidebarAdapter = ChannelSidebarAdapter(
            channels = mutableListOf(),
            currentIndex = 0,
            themeColor = palette.accent,
            languageCode = java.util.Locale.getDefault().language,
            hasMore = nextCursor != null,
            onChannelSelected = { pos ->
                val channel = allChannels.getOrNull(pos) ?: return@ChannelSidebarAdapter
                if (!channel.isLive) {
                    hideAllOverlays()
                    openChannelProfile(channel)
                } else {
                    currentChannelIndex = pos
                    playCurrentChannelInternal()
                }
            },
            onLoadMore = { loadMoreChannels() },
            onChannelLongClick = { pos ->
                val channel = allChannels.getOrNull(pos) ?: return@ChannelSidebarAdapter
                hideAllOverlays()
                openChannelProfile(channel)
            }
        )
        binding.sidebarRecyclerView.adapter = channelSidebarAdapter
    }
    
    private fun setupDrawer() {
        val drawerWidth = drawerWidthPx()
        binding.drawerPanel.translationX = -drawerWidth
        binding.drawerPanel.visibility = View.GONE
        
        binding.btnTogglePassword.setOnClickListener {
            val isPassword = binding.loginPasswordInput.inputType and android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD != 0
            if (isPassword) {
                binding.loginPasswordInput.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                binding.btnTogglePassword.setImageResource(R.drawable.ic_eye)
            } else {
                binding.loginPasswordInput.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                binding.btnTogglePassword.setImageResource(R.drawable.ic_eye_off)
            }
            // Move cursor to end
            binding.loginPasswordInput.setSelection(binding.loginPasswordInput.text.length)
        }
        
        binding.btnSortViewersDesc.setOnClickListener { switchGlobalSortMode("viewer_count_desc") }
        binding.btnSortViewersAsc.setOnClickListener { switchGlobalSortMode("viewer_count_asc") }
        binding.btnSortFeatured.setOnClickListener { switchGlobalSortMode("featured") }
        binding.btnListFollowing.setOnClickListener { switchListMode(ListMode.FOLLOWING) }
        binding.btnDrawerMyChannel.setOnClickListener { playMyChannel() }
        binding.btnDrawerSearch.setOnClickListener { showSearchPanel() }
        binding.btnDrawerLanguageFilter.setOnClickListener { showLanguageFilterSidebar() }
        binding.btnDrawerDailyReward.setOnClickListener {
            hideDrawer(immediate = true)
            showDailyRewardOverlay()
        }
        binding.btnDrawerSettings.setOnClickListener { 
            hideDrawer(immediate = true)
            showSettingsSidebar() 
        }
        binding.btnDrawerSwitchMobile.setOnClickListener {
            switchToMobileUi()
        }
        binding.btnDrawerBoosty.setOnClickListener {
            showBoostySupportDialog()
        }
        
        binding.drawerUserContainer.setOnClickListener {
            if (prefs.isLoggedIn) {
                // Show logout confirmation dialog
                val logoutDlg = android.app.AlertDialog.Builder(this)
                    .setTitle(getString(R.string.logout_confirm_title))
                    .setMessage(getString(R.string.logout_confirm_message))
                    .setPositiveButton(getString(R.string.yes)) { _, _ ->
                        // Logout logic
                        prefs.clearAuth()
                        dev.xacnio.kciktv.shared.worker.NotificationWorkScheduler.clearAccountState(this)
                        dev.xacnio.kciktv.shared.worker.NotificationWorkScheduler.syncLiveStreamCheck(this, prefs)
                        if (::tvViewerSessionController.isInitialized) {
                            tvViewerSessionController.disconnect()
                        }
                        if (::tvDailyRewardOverlay.isInitialized) {
                            tvDailyRewardOverlay.refreshAvailability()
                        }
                        
                        // Clear Cookies
                        val cookieManager = android.webkit.CookieManager.getInstance()
                        cookieManager.removeAllCookies(null)
                        cookieManager.flush()
                        
                        updateDrawerUserInfo()
                        AppToast.makeText(this, getString(R.string.logged_out), Toast.LENGTH_SHORT).show()
                        if (currentListMode == ListMode.FOLLOWING) {
                            switchListMode(ListMode.GLOBAL)
                        }
                    }
                    .setNegativeButton(getString(R.string.no), null)
                    .create()
                logoutDlg.show()
                listOf(
                    logoutDlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE),
                    logoutDlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                ).forEach { btn ->
                    btn?.isFocusable = true
                    btn?.isFocusableInTouchMode = false
                }
                ThemeEngine.styleAlertDialog(logoutDlg, ThemeEngine.resolve(this, prefs))
                logoutDlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
            } else {
                hideDrawer(immediate = true)
                showLoginPanel()
            }
        }
        
        // Login panel setup
        binding.loginSubmitBtn.setOnClickListener { performLogin() }
        binding.loginCancelBtn.setOnClickListener { hideLoginPanel() }
        binding.qrRetryBtn.setOnClickListener {
            if (binding.qrRetryBtn.hasFocus()) {
                binding.loginSubmitBtn.requestFocus()
            }
            DiagnosticLogger.i("TvQrLogin", "retry_clicked")
            startTvLoginFlow(reason = "retry")
        }
        
        updateDrawerUserInfo()

        // Scrim click dismisses/steps back out of open menus
        binding.menuScrim.setOnClickListener { handleBackNavigation() }
    }

    private fun switchListMode(mode: ListMode) {
        if (currentListMode == mode && allChannels.isNotEmpty()) {
            hideDrawer()
            return
        }
        
        if (mode == ListMode.FOLLOWING && !prefs.isLoggedIn) {
            AppToast.makeText(this, getString(R.string.not_logged_in), Toast.LENGTH_SHORT).show()
            return
        }
        
        currentListMode = mode
        prefs.lastListMode = mode.name 
        updateDrawerUserInfo()
        allChannels.clear()
        currentChannelIndex = 0
        channelSidebarAdapter?.replaceChannels(allChannels, 0, nextCursor != null)
        
        hideDrawer()
        loadInitialChannels()
    }

    private fun switchGlobalSortMode(sortMode: String) {
        if (currentListMode == ListMode.GLOBAL && prefs.globalSortMode == sortMode && allChannels.isNotEmpty()) {
            hideDrawer()
            return
        }

        currentListMode = ListMode.GLOBAL
        prefs.lastListMode = ListMode.GLOBAL.name
        prefs.globalSortMode = sortMode
        
        updateDrawerUserInfo()
        allChannels.clear()
        currentChannelIndex = 0
        channelSidebarAdapter?.replaceChannels(allChannels, 0, nextCursor != null)
        
        hideDrawer()
        loadInitialChannels()
    }


    private fun updateDrawerUserInfo() {
        val isLoggedIn = prefs.isLoggedIn
        val palette = ThemeEngine.resolve(this, prefs)
        val themeColor = palette.accent

        if (isLoggedIn) {
            binding.drawerUsername.text = prefs.username ?: getString(R.string.guest)
            binding.btnDrawerLogin.text = getString(R.string.logout)
            binding.btnDrawerLogin.setTextColor(Color.parseColor("#FF4444")) // Soft Red for Logout
            
            val effectivePic = if (prefs.profilePic.isNullOrEmpty()) {
                val hash = (prefs.username ?: "Guest").hashCode()
                val index = (if (hash < 0) -hash else hash) % 6 + 1
                "https://kick.com/img/default-profile-pictures/default-avatar-$index.webp"
            } else {
                prefs.profilePic
            }

            Glide.with(this)
                .load(effectivePic)
                .placeholder(R.drawable.ic_user)
                .error(R.drawable.ic_user)
                .circleCrop()
                .into(binding.drawerProfileImage)
            
            binding.drawerProfileImage.strokeColor = android.content.res.ColorStateList.valueOf(themeColor)

            // If profile pic is missing, try to fetch it from channel API as fallback
            if (prefs.profilePic.isNullOrEmpty() && !prefs.username.isNullOrEmpty()) {
                lifecycleScope.launch {
                    repository.getChannelDetails(prefs.username!!).onSuccess { details ->
                        val pic = details.user?.profilePic
                        if (!pic.isNullOrEmpty()) {
                            prefs.profilePic = pic
                            Glide.with(this@PlayerActivity)
                                .load(pic as String?)
                                .placeholder(R.drawable.ic_user)
                                .circleCrop()
                                .into(binding.drawerProfileImage)
                        }
                    }
                }
            }
                
            binding.btnListFollowing.visibility = View.VISIBLE
        } else {
            binding.drawerUsername.text = getString(R.string.guest)
            binding.btnDrawerLogin.text = getString(R.string.login)
            binding.btnDrawerLogin.setTextColor(themeColor) // Theme color for Login
            
            binding.drawerProfileImage.setImageResource(R.drawable.ic_user)
            binding.drawerProfileImage.strokeColor = android.content.res.ColorStateList.valueOf(themeColor)
            
            binding.btnListFollowing.visibility = View.VISIBLE
            
            if (currentListMode == ListMode.FOLLOWING) {
                currentListMode = ListMode.GLOBAL
                prefs.lastListMode = ListMode.GLOBAL.name
            }
        }

        // Apply theme and focus behavior to all buttons
        val sort = prefs.globalSortMode
        applyThemeToDynamicButton(binding.btnSortViewersDesc, themeColor, currentListMode == ListMode.GLOBAL && sort == "viewer_count_desc")
        applyThemeToDynamicButton(binding.btnSortViewersAsc, themeColor, currentListMode == ListMode.GLOBAL && sort == "viewer_count_asc")
        applyThemeToDynamicButton(binding.btnSortFeatured, themeColor, currentListMode == ListMode.GLOBAL && sort == "featured")
        
        applyThemeToDynamicButton(binding.btnListFollowing, themeColor, currentListMode == ListMode.FOLLOWING)
        applyThemeToDynamicButton(binding.btnDrawerMyChannel, themeColor, false)
        applyThemeToDynamicButton(binding.btnDrawerSearch, themeColor, currentListMode == ListMode.SEARCH)
        applyThemeToDynamicButton(binding.btnDrawerLanguageFilter, themeColor, sidebarContext == "LANGUAGE_FILTER")
        applyThemeToDynamicButton(binding.btnDrawerDailyReward, themeColor, false)
        applyThemeToDynamicButton(binding.btnDrawerSettings, themeColor, false)
        applyThemeToDynamicButton(binding.btnDrawerSwitchMobile, themeColor, false)
        applyThemeToDynamicButton(binding.btnDrawerBoosty, themeColor, false, preserveIconColors = true)
        applyThemeToDynamicButton(binding.drawerUserContainer, themeColor, false)
    }

    private fun applyThemeToDynamicButton(
        view: View,
        color: Int,
        isActive: Boolean = false,
        preserveIconColors: Boolean = false
    ) {
        view.setOnFocusChangeListener { v, hasFocus ->
            updateButtonStyle(v, color, isActive, hasFocus, preserveIconColors)
        }
        updateButtonStyle(view, color, isActive, view.hasFocus(), preserveIconColors)
    }

    private fun updateButtonStyle(
        view: View,
        color: Int,
        isActive: Boolean,
        isFocused: Boolean,
        preserveIconColors: Boolean = false
    ) {
        val bg = GradientDrawable()
        val density = resources.displayMetrics.density
        bg.cornerRadius = 14f * density // Consistent with others
        
        if (isFocused) {
            // Background: 30% alpha of theme color
            val alphaColor = (color and 0x00FFFFFF) or 0x4D000000 
            bg.setColor(alphaColor)
            // Border: Solid theme color
            bg.setStroke((2.5f * density).toInt(), color)
            
            if (preserveIconColors) {
                view.setAllTextChildrenColor(Color.WHITE)
            } else {
                view.setAllChildrenColor(Color.WHITE)
            }
            // Bold text on focus if it's a menu item using children coloring
            (view as? ViewGroup)?.let { group ->
                for (i in 0 until group.childCount) {
                    val child = group.getChildAt(i)
                    if (child is TextView) child.typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
            }
        } else {
            bg.setStroke(0, Color.TRANSPARENT)
            if (isActive) {
                // Subtle indicator for current selection (15% alpha)
                val alphaColor = (color and 0x00FFFFFF) or 0x26000000 
                bg.setColor(alphaColor)
                if (preserveIconColors) {
                    view.setAllTextChildrenColor(color)
                } else {
                    view.setAllChildrenColor(color)
                }
            } else {
                bg.setColor(Color.TRANSPARENT)
                val unfocusedColor = Color.parseColor("#BBBBBB") // greyColor
                if (preserveIconColors) {
                    view.setAllTextChildrenColor(unfocusedColor)
                } else {
                    view.setAllChildrenColor(unfocusedColor)
                }
            }
            
            // Normal weight text
            (view as? ViewGroup)?.let { group ->
                for (i in 0 until group.childCount) {
                    val child = group.getChildAt(i)
                    if (child is TextView) child.typeface = android.graphics.Typeface.DEFAULT
                }
            }
        }
        
        view.background = bg
    }

    private fun View.setAllTextChildrenColor(color: Int) {
        if (this is ViewGroup) {
            for (i in 0 until childCount) {
                getChildAt(i).setAllTextChildrenColor(color)
            }
        } else if (this is TextView) {
            this.setTextColor(color)
        } else if (this is ImageView) {
            this.clearColorFilter()
        }
    }

    private fun showDrawer(focusType: String = "default") {
        val drawerWidth = drawerWidthPx()
        val isSidebarVisible = binding.sidebarMenu.visibility == View.VISIBLE
        
        // Hide only non-menu overlays
        binding.quickMenuOverlay.visibility = View.GONE
        binding.channelInfoOverlay.visibility = View.GONE
        setInfoOverlayMarqueeActive(false)
        binding.qualityPopup.visibility = View.GONE
        binding.searchPanel.visibility = View.GONE
        binding.errorPanel.visibility = View.GONE
        
        binding.menuScrim.visibility = View.VISIBLE
        binding.drawerPanel.visibility = View.VISIBLE
        currentState = MenuState.DRAWER
        
        if (prefs.animationsEnabled) {
            binding.menuScrim.animate().withEndAction(null).alpha(1f).setDuration(300).start()
            binding.drawerPanel.animate()
                .translationX(0f)
                .setDuration(300)
                .setInterpolator(DecelerateInterpolator())
                .start()
            
            if (isSidebarVisible) {
                binding.sidebarMenu.animate().translationX(drawerWidth).setDuration(300).start()
            }
        } else {
            binding.menuScrim.alpha = 1f
            binding.drawerPanel.translationX = 0f
            if (isSidebarVisible) {
                binding.sidebarMenu.translationX = drawerWidth
            }
        }
        
        binding.drawerPanel.postDelayed({
            if (currentState != MenuState.DRAWER) return@postDelayed
            val target = when (focusType) {
                "settings" -> binding.btnDrawerSettings
                "login" -> binding.drawerUserContainer
                else -> {
                    when (currentListMode) {
                        ListMode.GLOBAL -> binding.btnSortViewersDesc
                        ListMode.FOLLOWING -> binding.btnListFollowing
                        ListMode.SEARCH -> binding.btnDrawerSearch
                    }
                }
            }
            
            // Focus target for UP/DOWN D-pad navigation without enabling touch-mode focus trap
            target.isFocusableInTouchMode = false
            target.requestFocus()
        }, 100)
    }

    private fun hideDrawer(immediate: Boolean = false, animateSidebar: Boolean = true) {
        val drawerWidth = drawerWidthPx()
        val sidebarVisible = binding.sidebarMenu.visibility == View.VISIBLE
        
        if (immediate || !prefs.animationsEnabled) {
            binding.drawerPanel.visibility = View.GONE
            binding.drawerPanel.translationX = -drawerWidth
            if (animateSidebar && sidebarVisible) binding.sidebarMenu.translationX = 0f
            else if (!sidebarVisible) binding.menuScrim.visibility = View.GONE
        } else {
            binding.drawerPanel.animate()
                .translationX(-drawerWidth)
                .setDuration(250)
                .withEndAction { 
                    binding.drawerPanel.visibility = View.GONE 
                    if (!sidebarVisible) binding.menuScrim.visibility = View.GONE
                }
                .start()
            if (animateSidebar && sidebarVisible) {
                binding.sidebarMenu.animate().translationX(0f).setDuration(250).start()
            } else if (!sidebarVisible) {
                binding.menuScrim.animate().alpha(0f).setDuration(250).start()
            }
        }
        
        if (binding.drawerLanguageContent.visibility == View.VISIBLE) {
            hideLanguageFilter()
        }
        
        if (sidebarVisible) {
            currentState = MenuState.SIDEBAR
            isChannelMenu = true
            binding.sidebarRecyclerView.requestFocus()
        } else {
            currentState = MenuState.NONE
            sidebarContext = ""
        }
    }

    private fun showLoginPanel() {
        hideAllOverlays()
        currentState = MenuState.LOGIN
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        if (!isLoginWebViewInitialized) {
            setupWebViewLogin()
        } else {
            setTvLoginWebViewActive(true)
            try {
                binding.loginWebView.onResume()
            } catch (_: Exception) {}
            if ((tvLoginMainFrameError || !TvLoginPolicy.isValidWebViewLoginOrigin(binding.loginWebView.url)) &&
                tvLoginWarmupJob?.isActive != true
            ) {
                warmupAndLoadLoginWebView()
            }
        }
        binding.loginPanel.visibility = View.VISIBLE
        binding.loginEmailInput.requestFocus()

        // Reset form
        binding.loginErrorText.visibility = View.GONE
        binding.loginOtpContainer.visibility = View.GONE
        binding.loginLoadingSpinner.visibility = View.GONE
        binding.loginSubmitText.visibility = View.VISIBLE

        // Setup and start TV Login
        startTvLoginFlow(reason = "open")

        if (prefs.animationsEnabled) {
            binding.loginPanel.alpha = 0f
            binding.loginPanel.animate().alpha(1f).setDuration(200).start()
        } else {
            binding.loginPanel.alpha = 1f
        }
    }

    private fun buildTvLoginHttpClient(): OkHttpClient {
        val builder = if (ProxyConfig.isConfigured && ProxyConfig.scope == ProxyConfig.SCOPE_ALL) {
            val type = if (ProxyConfig.type == ProxyConfig.TYPE_SOCKS5) {
                java.net.Proxy.Type.SOCKS
            } else {
                java.net.Proxy.Type.HTTP
            }
            val address = java.net.InetSocketAddress.createUnresolved(ProxyConfig.host, ProxyConfig.port)
            val proxy = java.net.Proxy(type, address)
            RetrofitClient.buildProxyTestClient(proxy, ProxyConfig.username, ProxyConfig.password).newBuilder()
        } else {
            OkHttpClient.Builder()
        }

        return builder
            .connectionSpecs(listOf(okhttp3.ConnectionSpec.MODERN_TLS))
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .followRedirects(false)
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun setTvLoginWebViewActive(active: Boolean) {
        if (!::binding.isInitialized) return
        if (active) {
            binding.webViewContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            binding.webViewContainer.isFocusable = false
            binding.webViewContainer.isFocusableInTouchMode = false
            binding.webViewContainer.isClickable = false
            binding.webViewContainer.alpha = 0.01f
            binding.webViewContainer.translationZ = -100f
            binding.webViewContainer.visibility = View.VISIBLE

            binding.loginWebView.isFocusable = false
            binding.loginWebView.isFocusableInTouchMode = false
            binding.loginWebView.isClickable = false
            binding.loginWebView.isLongClickable = false
            binding.loginWebView.alpha = 0.01f
            binding.loginWebView.visibility = View.VISIBLE
        } else {
            activeTvLoginAttemptId = 0L
            isDirectTvWebViewRequestPending = false
            capturedLoginBody = null
            tvLoginAttemptDeferred?.cancel()
            tvLoginAttemptDeferred = null
            if (isLoginWebViewInitialized) {
                try {
                    binding.loginWebView.stopLoading()
                    binding.loginWebView.loadUrl("about:blank")
                    binding.loginWebView.onPause()
                } catch (_: Exception) {}
            }
            binding.webViewContainer.visibility = View.GONE
        }
    }

    private fun resetKpsdkReadiness() {
        isKpsdkReady = false
        kpsdkReadyDeferred?.cancel()
        kpsdkReadyDeferred = CompletableDeferred()
    }

    private fun warmupAndLoadLoginWebView() {
        if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return
        tvLoginWarmupJob?.cancel()
        tvLoginMainFrameError = false
        tvLoginWarmupStartElapsedMs = SystemClock.elapsedRealtime()
        resetKpsdkReadiness()
        setTvLoginWebViewActive(true)
        val webView = binding.loginWebView
        val profile = tvLoginBrowserProfile
        val isScopeAllProxy = ProxyConfig.isConfigured && ProxyConfig.scope == ProxyConfig.SCOPE_ALL
        val secChUaMobile = TvLoginPolicy.resolveSecChUaMobile(profile.userAgent)

        if (TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(Build.VERSION.SDK_INT, isScopeAllProxy)) {
            DiagnosticLogger.i(
                "TvEmailLogin",
                "Skipping OkHttp /kick-token-provider on API ${Build.VERSION.SDK_INT}; loading WebView directly"
            )
            tvLoginWarmupJob = lifecycleScope.launch(Dispatchers.Main) {
                if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return@launch
                try {
                    webView.onResume()
                    webView.loadUrl("https://kick.com")
                } catch (_: Exception) {}
            }
            return
        }

        tvLoginWarmupJob = lifecycleScope.launch(Dispatchers.IO) {
            val cookieManager = CookieManager.getInstance()
            try {
                val client = buildTvLoginHttpClient()
                val request = Request.Builder()
                    .url("https://kick.com/kick-token-provider")
                    .header("Accept", "application/json")
                    .header("Accept-Language", "en-GB,en;q=0.9")
                    .header("Cache-Control", "no-cache")
                    .header("Pragma", "no-cache")
                    .header("Priority", "u=1, i")
                    .header("Referer", "https://kick.com/")
                    .header("Sec-Ch-Ua", profile.secChUa)
                    .header("Sec-Ch-Ua-Mobile", secChUaMobile)
                    .header("Sec-Ch-Ua-Platform", "\"Android\"")
                    .header("Sec-Fetch-Dest", "empty")
                    .header("Sec-Fetch-Mode", "cors")
                    .header("Sec-Fetch-Site", "same-origin")
                    .header("User-Agent", profile.userAgent)
                    .build()

                val cookies: List<String>
                val responseCode: Int
                client.newCall(request).execute().use { response ->
                    responseCode = response.code
                    cookies = response.headers("Set-Cookie")
                }
                DiagnosticLogger.i(
                    "TvEmailLogin",
                    "GET /kick-token-provider -> HTTP $responseCode (setCookies=${cookies.size})"
                )

                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return@withContext
                    if (cookies.isNotEmpty()) {
                        for (cookie in cookies) {
                            cookieManager.setCookie("https://kick.com", cookie)
                        }
                        cookieManager.flush()
                    }
                    try {
                        webView.onResume()
                        webView.loadUrl("https://kick.com")
                    } catch (_: Exception) {}
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagnosticLogger.w(
                    "TvEmailLogin",
                    "GET /kick-token-provider failed: ${e.javaClass.simpleName}"
                )
                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return@withContext
                    try {
                        webView.onResume()
                        webView.loadUrl("https://kick.com")
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun cleanupTvLoginSession(unloadWebView: Boolean = false) {
        tvQrSetupJob?.cancel()
        tvQrSetupJob = null
        tvQrTimeoutJob?.cancel()
        tvQrTimeoutJob = null
        tvQrExchangeJob?.cancel()
        tvQrExchangeJob = null
        tvQrLoginStateMachine.state.uuid?.let { uuid ->
            chatWebSocket?.unsubscribeFromTvSetup(uuid)
        }
        tvQrLoginStateMachine.reset()
        pendingTvQrBitmap = null
        if (::binding.isInitialized) {
            binding.loginQrImage.setImageBitmap(null)
            binding.loginQrImage.visibility = View.INVISIBLE
            binding.loginSubmitBtn.isEnabled = true
            binding.loginLoadingSpinner.visibility = View.GONE
            binding.loginSubmitText.visibility = View.VISIBLE
        }
        tvEmailLoginJob?.cancel()
        tvEmailLoginJob = null
        tvLoginWarmupJob?.cancel()
        tvLoginWarmupJob = null
        activeTvLoginAttemptId = 0L
        isDirectTvWebViewRequestPending = false
        tvLoginAttemptDeferred?.cancel()
        tvLoginAttemptDeferred = null
        capturedLoginBody = null
        isKpsdkReady = false
        tvLoginMainFrameError = false
        kpsdkReadyDeferred?.cancel()
        kpsdkReadyDeferred = null
        if (unloadWebView) {
            setTvLoginWebViewActive(false)
        } else if (::binding.isInitialized) {
            binding.webViewContainer.visibility = View.GONE
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebViewLogin() {
        if (isLoginWebViewInitialized) return
        isLoginWebViewInitialized = true
        val webView = binding.loginWebView
        val cookieManager = CookieManager.getInstance()

        cookieManager.removeAllCookies(null)
        cookieManager.flush()

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        val rawDefaultUa = try {
            android.webkit.WebSettings.getDefaultUserAgent(this).takeIf { it.isNotBlank() }
                ?: webView.settings.userAgentString
        } catch (_: Throwable) {
            try {
                webView.settings.userAgentString
            } catch (_: Throwable) {
                null
            }
        }
        tvLoginBrowserProfile = LoginUserAgentHelper.buildProfile(rawDefaultUa)
        val isScopeAllProxy = ProxyConfig.isConfigured && ProxyConfig.scope == ProxyConfig.SCOPE_ALL
        val initSecChUaMobile = TvLoginPolicy.resolveSecChUaMobile(tvLoginBrowserProfile.userAgent)
        DiagnosticLogger.i(
            "TvEmailLogin",
            "Init: chromeMajor=${tvLoginBrowserProfile.chromeMajorVersion} mobileUa=${initSecChUaMobile == "?1"} sdk=${Build.VERSION.SDK_INT} proxyAll=$isScopeAllProxy"
        )

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = tvLoginBrowserProfile.userAgent
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            allowContentAccess = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true
        }

        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
            }
        } catch (_: Exception) {}

        webView.addJavascriptInterface(LoginJsInterface(), "KCIKTVLogin")
        setTvLoginWebViewActive(true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                if (request == null) return null
                val uri = request.url ?: return null
                val url = uri.toString()
                val method = request.method.uppercase(Locale.ROOT)

                if (method != "POST") return null
                if (!TvLoginPolicy.isValidWebViewLoginOrigin(url)) return null
                if ((uri.path ?: "").trimEnd('/') != "/mobile/login") return null

                if (isDirectTvWebViewRequestPending) {
                    Log.d(TAG, "Bypassing shouldInterceptRequest for direct WebView /mobile/login")
                    return null
                }

                val body = capturedLoginBody?.takeIf { it.isNotBlank() } ?: return null
                val attemptDeferred = tvLoginAttemptDeferred
                capturedLoginBody = null

                val headers = request.requestHeaders ?: emptyMap()
                val kpsdkCd = TvLoginPolicy.findHeaderIgnoreCase(headers, "x-kpsdk-cd")
                val kpsdkCt = TvLoginPolicy.findHeaderIgnoreCase(headers, "x-kpsdk-ct")
                val kpsdkH = TvLoginPolicy.findHeaderIgnoreCase(headers, "x-kpsdk-h")
                val kpsdkV = TvLoginPolicy.findHeaderIgnoreCase(headers, "x-kpsdk-v")
                val xsrfToken = TvLoginPolicy.findHeaderIgnoreCase(headers, "x-xsrf-token")
                val referer = TvLoginPolicy.findHeaderIgnoreCase(headers, "referer")
                val authorization = TvLoginPolicy.findHeaderIgnoreCase(headers, "authorization")
                val contentType = TvLoginPolicy.findHeaderIgnoreCase(headers, "content-type") ?: "application/json"
                val profile = tvLoginBrowserProfile
                val secChUaMobile = TvLoginPolicy.resolveSecChUaMobile(profile.userAgent)

                if (kpsdkCt.isNullOrBlank()) {
                    DiagnosticLogger.w(
                        "TvEmailLogin",
                        "Intercepted /mobile/login missing x-kpsdk-ct; skipping unsigned OkHttp replay"
                    )
                    attemptDeferred?.complete(TvLoginAttemptOutcome.MissingKpsdkHeaders)
                    return android.webkit.WebResourceResponse(
                        "application/json",
                        "UTF-8",
                        428,
                        "Precondition Required",
                        mapOf(
                            "Content-Type" to "application/json",
                            "Access-Control-Allow-Origin" to "https://kick.com",
                            "Access-Control-Allow-Credentials" to "true"
                        ),
                        java.io.ByteArrayInputStream("{\"error\":\"missing_kpsdk\"}".toByteArray(Charsets.UTF_8))
                    )
                }

                try {
                    val client = buildTvLoginHttpClient()

                    val requestBuilder = Request.Builder()
                        .url("https://kick.com/mobile/login")
                        .post(body.toRequestBody(contentType.toMediaType()))

                    requestBuilder.header("Sec-Ch-Ua", profile.secChUa)
                    requestBuilder.header("Sec-Ch-Ua-Mobile", secChUaMobile)
                    requestBuilder.header("Sec-Ch-Ua-Platform", "\"Android\"")
                    requestBuilder.header("Upgrade-Insecure-Requests", "1")
                    requestBuilder.header("Origin", "https://kick.com")
                    requestBuilder.header("Content-Type", contentType)
                    requestBuilder.header("User-Agent", profile.userAgent)
                    requestBuilder.header("Accept", "application/json, text/plain, */*")
                    requestBuilder.header("Sec-Fetch-Site", "same-origin")
                    requestBuilder.header("Sec-Fetch-Mode", "cors")
                    requestBuilder.header("Sec-Fetch-Dest", "empty")
                    requestBuilder.header("Referer", referer ?: "https://kick.com/")
                    requestBuilder.header("Accept-Encoding", "gzip, deflate")
                    requestBuilder.header("Accept-Language", "en-US,en;q=0.9")

                    // Parse Cookies to extract Manual Valid Tokens
                    val cookieStr = cookieManager.getCookie("https://kick.com")
                    var extractedXsrf: String? = null
                    var extractedSession: String? = null

                    if (cookieStr != null) {
                        val pairs = cookieStr.split(";")
                        for (pair in pairs) {
                            val parts = pair.trim().split("=")
                            if (parts.size >= 2) {
                                val key = parts[0].trim()
                                val value = parts.drop(1).joinToString("=")
                                if (key == "XSRF-TOKEN") {
                                    extractedXsrf = try { java.net.URLDecoder.decode(value, "UTF-8") } catch (_: Exception) { value }
                                } else if (key == "kick_session") {
                                    extractedSession = try { java.net.URLDecoder.decode(value, "UTF-8") } catch (_: Exception) { value }
                                }
                            }
                        }
                    }

                    val finalXsrf = extractedXsrf ?: xsrfToken
                    if (!finalXsrf.isNullOrEmpty()) {
                        requestBuilder.header("X-XSRF-TOKEN", finalXsrf)
                    }

                    if (!extractedSession.isNullOrEmpty()) {
                        requestBuilder.header("Authorization", "Bearer $extractedSession")
                    } else if (authorization != null) {
                        requestBuilder.header("Authorization", authorization)
                    }
                    if (kpsdkCd != null) requestBuilder.header("x-kpsdk-cd", kpsdkCd)
                    requestBuilder.header("x-kpsdk-ct", kpsdkCt)
                    if (kpsdkH != null) requestBuilder.header("x-kpsdk-h", kpsdkH)
                    if (kpsdkV != null) requestBuilder.header("x-kpsdk-v", kpsdkV)

                    if (!cookieStr.isNullOrBlank()) requestBuilder.header("Cookie", cookieStr)

                    val responseCode: Int
                    val responseMessage: String
                    val contentEncoding: String?
                    val responseCookies: List<String>
                    var responseBodyBytes: ByteArray
                    client.newCall(requestBuilder.build()).execute().use { response ->
                        responseCode = response.code
                        responseMessage = response.message
                        contentEncoding = response.header("Content-Encoding")
                        responseCookies = response.headers("Set-Cookie")
                        responseBodyBytes = response.body?.bytes() ?: ByteArray(0)
                    }

                    if (contentEncoding?.equals("gzip", ignoreCase = true) == true) {
                        try {
                            java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(responseBodyBytes)).use { gzipStream ->
                                responseBodyBytes = gzipStream.readBytes()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to decompress GZIP login response: ${e.javaClass.simpleName}")
                        }
                    }

                    val responseBodyString = String(responseBodyBytes, Charsets.UTF_8)
                    attemptDeferred?.complete(
                        TvLoginAttemptOutcome.HttpResponse(
                            code = responseCode,
                            body = responseBodyString,
                            responseCookies = responseCookies,
                            transport = "okhttp_intercept"
                        )
                    )

                    return android.webkit.WebResourceResponse(
                        "application/json",
                        "UTF-8",
                        responseCode,
                        responseMessage.ifEmpty { "OK" },
                        mapOf(
                            "Content-Type" to "application/json",
                            "Access-Control-Allow-Origin" to "https://kick.com",
                            "Access-Control-Allow-Credentials" to "true"
                        ),
                        java.io.ByteArrayInputStream(responseBodyBytes)
                    )
                } catch (e: Exception) {
                    attemptDeferred?.complete(
                        TvLoginAttemptOutcome.JsOrNetworkError(
                            reason = e.javaClass.simpleName,
                            transport = "okhttp_intercept"
                        )
                    )
                    return android.webkit.WebResourceResponse(
                        "application/json",
                        "UTF-8",
                        503,
                        "Service Unavailable",
                        mapOf(
                            "Content-Type" to "application/json",
                            "Access-Control-Allow-Origin" to "https://kick.com",
                            "Access-Control-Allow-Credentials" to "true"
                        ),
                        java.io.ByteArrayInputStream(ByteArray(0))
                    )
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return shouldOverrideUrlLoading(view, request?.url?.toString())
            }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                val uri = url?.let(Uri::parse) ?: return true
                return !isAllowedLoginNavigation(uri.scheme, validatedWebHost(uri))
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                isKpsdkReady = false
                if (kpsdkReadyDeferred == null || kpsdkReadyDeferred?.isCompleted == true) {
                    kpsdkReadyDeferred = CompletableDeferred()
                }
                if (TvLoginPolicy.isValidWebViewLoginOrigin(url)) {
                    tvLoginMainFrameError = false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url.isNullOrBlank() || url == "about:blank" || !TvLoginPolicy.isValidWebViewLoginOrigin(url)) {
                    isKpsdkReady = false
                    return
                }
                val settleMs = TvLoginPolicy.TV_KPSDK_SETTLE_DELAY_MS
                view?.evaluateJavascript("""
                    (function() {
                        document.querySelectorAll('video, audio').forEach(function(el) { el.muted = true; el.pause(); });
                        if (window._KCIKTVKpsdkNotified) {
                            try {
                                if (window.KCIKTVLogin) window.KCIKTVLogin.onKpsdkReady();
                            } catch (e) {}
                            return;
                        }
                        if (window._KCIKTVKpsdkWatcherActive) return;
                        window._KCIKTVKpsdkWatcherActive = true;
                        var ticks = 0;
                        var maxTicks = 120;
                        var notified = false;
                        var settleTimer = null;
                        var notifyReady = function() {
                            if (notified) return;
                            notified = true;
                            window._KCIKTVKpsdkWatcherActive = false;
                            window._KCIKTVKpsdkNotified = true;
                            clearInterval(checkInterval);
                            if (settleTimer) {
                                clearTimeout(settleTimer);
                                settleTimer = null;
                            }
                            try {
                                if (window.KCIKTVLogin) window.KCIKTVLogin.onKpsdkReady();
                            } catch (e) {}
                        };
                        var checkInterval = setInterval(function() {
                            ticks++;
                            if (ticks > maxTicks) {
                                clearInterval(checkInterval);
                                window._KCIKTVKpsdkWatcherActive = false;
                                return;
                            }
                            var sdk = window.KPSDK || window._kpsdk;
                            if (!sdk) return;
                            try {
                                if (typeof sdk.isReady === 'function') {
                                    if (sdk.isReady()) {
                                        notifyReady();
                                    }
                                    return;
                                }
                            } catch (e) {}
                            if ((document.readyState === 'interactive' || document.readyState === 'complete') && !settleTimer) {
                                settleTimer = setTimeout(notifyReady, $settleMs);
                            }
                        }, 250);
                    })();
                """.trimIndent(), null)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: android.webkit.WebResourceError?
            ) {
                val errorCode = error?.errorCode ?: 0
                if (request?.isForMainFrame == true) {
                    tvLoginMainFrameError = true
                    isKpsdkReady = false
                    kpsdkReadyDeferred?.complete(Unit)
                    DiagnosticLogger.w("TvEmailLogin", "WebView main-frame error: code=$errorCode")
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: android.webkit.WebResourceResponse?
            ) {
                val statusCode = errorResponse?.statusCode ?: 0
                val rawUrl = request?.url?.toString()
                if (TvLoginPolicy.isIgnorableKpsdkHttpError(statusCode, rawUrl)) {
                    return
                }
                val isMainFrame = request?.isForMainFrame == true
                val rawHostPath = request?.url?.let { "${it.host.orEmpty()}${it.path.orEmpty()}" } ?: "unknown"
                val safeHostPath = TvQrLoginStateMachine.redactSensitivePath(rawHostPath)
                DiagnosticLogger.w(
                    "TvEmailLogin",
                    "WebView HTTP $statusCode on $safeHostPath (mainFrame=$isMainFrame)"
                )
                if (isMainFrame) {
                    tvLoginMainFrameError = true
                    isKpsdkReady = false
                    kpsdkReadyDeferred?.complete(Unit)
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: android.webkit.SslErrorHandler?,
                error: android.net.http.SslError?
            ) {
                tvLoginMainFrameError = true
                isKpsdkReady = false
                kpsdkReadyDeferred?.complete(Unit)
                DiagnosticLogger.w("TvEmailLogin", "WebView SSL error: primary=${error?.primaryError}")
                handler?.cancel()
            }
        }

        warmupAndLoadLoginWebView()
    }

    private suspend fun executeInterceptedTvWebViewAttempt(
        webView: WebView,
        payload: String,
        jsPayload: String
    ): TvLoginAttemptOutcome {
        val profile = tvLoginBrowserProfile
        val secChUaMobile = TvLoginPolicy.resolveSecChUaMobile(profile.userAgent)
        var activeDeferred: CompletableDeferred<TvLoginAttemptOutcome>? = null
        var attemptId = 0L
        return try {
            withTimeout(TvLoginPolicy.TV_LOGIN_ATTEMPT_TIMEOUT_MS) {
                // Hit sanctum/csrf before posting credentials without clobbering already-initialized KPSDK
                withContext(Dispatchers.IO) {
                    try {
                        val cookieManager = CookieManager.getInstance()
                        val currentCookies = cookieManager.getCookie("https://kick.com")
                        val client = buildTvLoginHttpClient()

                        val requestBuilder = Request.Builder()
                            .url("https://kick.com/sanctum/csrf")
                            .header("Accept", "application/json")
                            .header("Accept-Language", "en-GB,en;q=0.9")
                            .header("Cache-Control", "no-cache")
                            .header("Pragma", "no-cache")
                            .header("Priority", "u=1, i")
                            .header("Referer", "https://kick.com/")
                            .header("Sec-Ch-Ua", profile.secChUa)
                            .header("Sec-Ch-Ua-Mobile", secChUaMobile)
                            .header("Sec-Ch-Ua-Platform", "\"Android\"")
                            .header("Sec-Fetch-Dest", "empty")
                            .header("Sec-Fetch-Mode", "cors")
                            .header("Sec-Fetch-Site", "same-origin")
                            .header("User-Agent", profile.userAgent)
                        if (!currentCookies.isNullOrBlank()) {
                            requestBuilder.header("Cookie", currentCookies)
                        }

                        val responseCode: Int
                        val newCookies: List<String>
                        client.newCall(requestBuilder.build()).execute().use { response ->
                            responseCode = response.code
                            newCookies = response.headers("Set-Cookie")
                        }
                        DiagnosticLogger.i(
                            "TvEmailLogin",
                            "GET /sanctum/csrf -> HTTP $responseCode (setCookies=${newCookies.size})"
                        )
                        if (newCookies.isNotEmpty()) {
                            withContext(Dispatchers.Main) {
                                for (cookie in newCookies) {
                                    cookieManager.setCookie("https://kick.com", cookie)
                                }
                                cookieManager.flush()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        DiagnosticLogger.w(
                            "TvEmailLogin",
                            "GET /sanctum/csrf failed: ${e.javaClass.simpleName}"
                        )
                    }
                }

                if (!TvLoginPolicy.isValidWebViewLoginOrigin(webView.url)) {
                    return@withTimeout TvLoginAttemptOutcome.JsOrNetworkError("bad_origin", "okhttp_intercept")
                }

                attemptId = tvLoginAttemptIdGenerator.incrementAndGet()
                val deferred = CompletableDeferred<TvLoginAttemptOutcome>()
                activeDeferred = deferred
                activeTvLoginAttemptId = attemptId
                tvLoginAttemptDeferred = deferred
                isDirectTvWebViewRequestPending = false
                capturedLoginBody = payload

                webView.evaluateJavascript("""
                    (function() {
                        if (location.origin !== 'https://kick.com') {
                            if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectLoginError($attemptId, 'bad_origin');
                            return;
                        }
                        var loginPayload = $jsPayload;
                        fetch('https://kick.com/mobile/login', {
                            method: 'POST',
                            headers: { 'Content-Type': 'application/json' },
                            body: JSON.stringify(loginPayload)
                        }).catch(function() {
                            if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectLoginError($attemptId, 'js_fetch_error');
                        });
                    })();
                """.trimIndent(), null)

                deferred.await()
            }
        } finally {
            if (attemptId != 0L && activeTvLoginAttemptId == attemptId) {
                activeTvLoginAttemptId = 0L
                capturedLoginBody = null
            }
            if (activeDeferred != null && tvLoginAttemptDeferred === activeDeferred) {
                tvLoginAttemptDeferred = null
            }
        }
    }

    private suspend fun executeDirectTvWebViewAttempt(
        webView: WebView,
        jsPayload: String
    ): TvLoginAttemptOutcome {
        if (!TvLoginPolicy.isValidWebViewLoginOrigin(webView.url)) {
            return TvLoginAttemptOutcome.JsOrNetworkError("bad_origin", "webview_direct")
        }
        val attemptId = tvLoginAttemptIdGenerator.incrementAndGet()
        val deferred = CompletableDeferred<TvLoginAttemptOutcome>()
        activeTvLoginAttemptId = attemptId
        tvLoginAttemptDeferred = deferred
        capturedLoginBody = null
        isDirectTvWebViewRequestPending = true
        return try {
            withTimeout(TvLoginPolicy.TV_LOGIN_ATTEMPT_TIMEOUT_MS) {
                webView.evaluateJavascript("""
                    (function() {
                        if (location.origin !== 'https://kick.com') {
                            if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectLoginError($attemptId, 'bad_origin');
                            return;
                        }
                        var readXsrf = function() {
                            try {
                                var parts = (document.cookie || '').split(';');
                                for (var i = 0; i < parts.length; i++) {
                                    var p = parts[i].trim();
                                    if (p.indexOf('XSRF-TOKEN=') === 0) {
                                        return decodeURIComponent(p.substring('XSRF-TOKEN='.length));
                                    }
                                }
                            } catch (e) {}
                            return '';
                        };
                        var loginPayload = $jsPayload;
                        var doLogin = function() {
                            var headers = {
                                'Content-Type': 'application/json',
                                'Accept': 'application/json, text/plain, */*'
                            };
                            var xsrf = readXsrf();
                            if (xsrf) headers['X-XSRF-TOKEN'] = xsrf;
                            fetch('https://kick.com/mobile/login', {
                                method: 'POST',
                                credentials: 'include',
                                headers: headers,
                                body: JSON.stringify(loginPayload)
                            }).then(function(resp) {
                                return resp.text().then(function(txt) {
                                    if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectLoginResponse($attemptId, resp.status, txt || '');
                                });
                            }).catch(function() {
                                if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectLoginError($attemptId, 'js_fetch_error');
                            });
                        };
                        fetch('https://kick.com/sanctum/csrf', {
                            method: 'GET',
                            credentials: 'include',
                            headers: { 'Accept': 'application/json' }
                        }).then(doLogin, doLogin);
                    })();
                """.trimIndent(), null)

                deferred.await()
            }
        } finally {
            if (activeTvLoginAttemptId == attemptId) {
                activeTvLoginAttemptId = 0L
                isDirectTvWebViewRequestPending = false
                capturedLoginBody = null
            }
            if (tvLoginAttemptDeferred === deferred) {
                tvLoginAttemptDeferred = null
            }
        }
    }

    private suspend fun processTvEmailLoginOutcome(outcome: TvLoginAttemptOutcome): LoginResult {
        return when (outcome) {
            is TvLoginAttemptOutcome.MissingKpsdkHeaders -> {
                DiagnosticLogger.w(
                    "TvEmailLogin",
                    "Login result: failed (kind=${TvLoginPolicy.EmailLoginFailureKind.SECURITY_WARMUP_TIMEOUT}, http=0, mode=okhttp_intercept)"
                )
                LoginResult.Error(getString(R.string.tv_login_error_security_warmup))
            }
            is TvLoginAttemptOutcome.JsOrNetworkError -> {
                DiagnosticLogger.w(
                    "TvEmailLogin",
                    "Login result: failed (kind=${TvLoginPolicy.EmailLoginFailureKind.PAGE_NOT_READY}, http=0, mode=${outcome.transport})"
                )
                if (outcome.reason == "bad_origin" && currentState == MenuState.LOGIN && tvLoginWarmupJob?.isActive != true) {
                    warmupAndLoadLoginWebView()
                }
                LoginResult.Error(getString(R.string.tv_login_error_page_not_ready))
            }
            is TvLoginAttemptOutcome.HttpResponse -> {
                if (outcome.code in 200..299) {
                    if (outcome.body.contains("\"2fa_required\":true") || outcome.body.contains("\"otp_required\":true")) {
                        DiagnosticLogger.i("TvEmailLogin", "Login result: 2fa_required (mode=${outcome.transport})")
                        LoginResult.TwoFARequired("OTP Verification Required")
                    } else {
                        withContext(Dispatchers.IO) {
                            try {
                                val json = org.json.JSONObject(outcome.body)
                                val token = json.optString("token").takeIf { it.isNotBlank() }
                                if (token == null) {
                                    DiagnosticLogger.w(
                                        "TvEmailLogin",
                                        "Login result: failed (kind=${TvLoginPolicy.EmailLoginFailureKind.SERVER_OR_CREDENTIALS}, http=${outcome.code}, mode=${outcome.transport})"
                                    )
                                    return@withContext LoginResult.Error(
                                        TvLoginPolicy.extractLoginErrorMessage(outcome.code, outcome.body)
                                    )
                                }

                                var username = "Kick User"
                                var profilePic: String? = null
                                var userEmail = ""
                                var userId: Long? = null
                                var slug: String? = null

                                if (json.has("user")) {
                                    val u = json.getJSONObject("user")
                                    username = u.optString("username", username)
                                    profilePic = u.optString("profile_pic").takeIf { it.isNotEmpty() }
                                        ?: u.optString("profile_picture").takeIf { it.isNotEmpty() }
                                        ?: u.optString("profilepic").takeIf { it.isNotEmpty() }
                                    userEmail = u.optString("email", "")
                                    userId = u.optLong("id").takeIf { it > 0 }
                                }

                                val cookieManager = CookieManager.getInstance()
                                for (c in outcome.responseCookies) {
                                    cookieManager.setCookie("https://kick.com", c)
                                }
                                cookieManager.flush()
                                val fallbackCookies = outcome.responseCookies
                                    .mapNotNull { header ->
                                        header.substringBefore(';').trim().takeIf { it.contains('=') }
                                    }
                                    .joinToString("; ")
                                    .takeIf { it.isNotBlank() }
                                val fullCookieSnapshot = cookieManager.getCookie("https://kick.com")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: fallbackCookies

                                var userApiStatus = -1
                                try {
                                    val client = buildTvLoginHttpClient()
                                    val userReqBuilder = Request.Builder()
                                        .url("https://kick.com/api/v1/user")
                                        .header("Authorization", "Bearer $token")
                                        .header("Accept", "application/json")
                                        .header("User-Agent", tvLoginBrowserProfile.userAgent)
                                    if (!fullCookieSnapshot.isNullOrBlank()) {
                                        userReqBuilder.header("Cookie", fullCookieSnapshot)
                                    }

                                    client.newCall(userReqBuilder.build()).execute().use { userRes ->
                                        userApiStatus = userRes.code
                                        if (userRes.isSuccessful) {
                                            val userBody = userRes.body?.string() ?: "{}"
                                            val userJson = org.json.JSONObject(userBody)

                                            username = userJson.optString("username", username)
                                            userId = userJson.optLong("id", userId ?: 0L).takeIf { it > 0 }
                                            if (userJson.has("profilepic") && !userJson.isNull("profilepic")) {
                                                profilePic = userJson.getString("profilepic")
                                            } else if (userJson.has("profile_picture") && !userJson.isNull("profile_picture")) {
                                                profilePic = userJson.getString("profile_picture")
                                            } else if (userJson.has("profile_pic") && !userJson.isNull("profile_pic")) {
                                                profilePic = userJson.getString("profile_pic")
                                            }
                                            val streamerChannel = userJson.optJSONObject("streamer_channel")
                                            slug = streamerChannel?.optString("slug")
                                            if (slug.isNullOrEmpty()) slug = username
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w(TAG, "TV email login user fetch failed: ${e.javaClass.simpleName}")
                                }

                                val userObj = UserResponse(
                                    id = userId,
                                    username = username,
                                    email = userEmail.ifEmpty { null },
                                    bio = null,
                                    profilePic = profilePic,
                                    streamerChannel = slug?.let {
                                        StreamerChannelData(
                                            id = null,
                                            userId = userId,
                                            slug = it,
                                            playbackUrl = null,
                                            isBanned = false,
                                            vodEnabled = null
                                        )
                                    }
                                )

                                withContext(Dispatchers.Main) {
                                    if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) {
                                        LoginResult.Error(getString(R.string.tv_login_error_page_not_ready))
                                    } else {
                                        if (!fullCookieSnapshot.isNullOrBlank()) {
                                            prefs.savedCookies = fullCookieSnapshot
                                        }
                                        DiagnosticLogger.i(
                                            "TvEmailLogin",
                                            "Login result: success (mode=${outcome.transport}, userApiHttp=$userApiStatus)"
                                        )
                                        LoginResult.Success(token, userObj)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                DiagnosticLogger.w(
                                    "TvEmailLogin",
                                    "Login result: failed (kind=${TvLoginPolicy.EmailLoginFailureKind.SERVER_OR_CREDENTIALS}, http=${outcome.code}, mode=${outcome.transport})"
                                )
                                LoginResult.Error(
                                    TvLoginPolicy.extractLoginErrorMessage(outcome.code, outcome.body)
                                )
                            }
                        }
                    }
                } else {
                    val kind = TvLoginPolicy.classifyEmailLoginHttpFailure(outcome.code)
                    DiagnosticLogger.w(
                        "TvEmailLogin",
                        "Login result: failed (kind=$kind, http=${outcome.code}, mode=${outcome.transport})"
                    )
                    val message = when (kind) {
                        TvLoginPolicy.EmailLoginFailureKind.RATE_LIMITED_429 ->
                            getString(R.string.tv_login_error_rate_limited)
                        TvLoginPolicy.EmailLoginFailureKind.PAGE_NOT_READY ->
                            getString(R.string.tv_login_error_page_not_ready)
                        else ->
                            TvLoginPolicy.extractLoginErrorMessage(outcome.code, outcome.body)
                    }
                    LoginResult.Error(message)
                }
            }
        }
    }

    private suspend fun performWebViewLogin(email: String, pass: String, otp: String?): LoginResult {
        return withContext(Dispatchers.Main) {
            if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) {
                return@withContext LoginResult.Error(getString(R.string.tv_login_error_page_not_ready))
            }
            if (!isLoginWebViewInitialized) {
                setupWebViewLogin()
            } else {
                setTvLoginWebViewActive(true)
                try {
                    binding.loginWebView.onResume()
                } catch (_: Exception) {}
                if ((tvLoginMainFrameError || !TvLoginPolicy.isValidWebViewLoginOrigin(binding.loginWebView.url)) &&
                    tvLoginWarmupJob?.isActive != true
                ) {
                    warmupAndLoadLoginWebView()
                }
            }
            val webView = binding.loginWebView

            val waitStartMs = SystemClock.elapsedRealtime()
            val readyDeadlineMs = waitStartMs + TvLoginPolicy.TV_KPSDK_READY_TIMEOUT_MS
            withTimeoutOrNull(TvLoginPolicy.TV_KPSDK_READY_TIMEOUT_MS) {
                tvLoginWarmupJob?.join()
                while (!tvLoginMainFrameError && !TvLoginPolicy.isValidWebViewLoginOrigin(webView.url)) {
                    delay(100L)
                }
                if (!tvLoginMainFrameError && !isKpsdkReady) {
                    val remainingMs = (readyDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(200L)
                    withTimeoutOrNull(remainingMs) {
                        kpsdkReadyDeferred?.await()
                    }
                }
            }
            val waitMs = (SystemClock.elapsedRealtime() - waitStartMs).coerceAtLeast(0L)

            val preflightDecision = TvLoginPolicy.evaluateEmailLoginPreflight(
                currentUrl = webView.url,
                isKpsdkReady = isKpsdkReady,
                mainFrameLoadError = tvLoginMainFrameError
            )
            if (preflightDecision != TvLoginPolicy.EmailLoginPreflightDecision.READY) {
                DiagnosticLogger.w("TvEmailLogin", "Preflight blocked: decision=$preflightDecision elapsedMs=$waitMs")
                return@withContext when (preflightDecision) {
                    TvLoginPolicy.EmailLoginPreflightDecision.PAGE_NOT_READY -> {
                        if (currentState == MenuState.LOGIN && tvLoginWarmupJob?.isActive != true) {
                            warmupAndLoadLoginWebView()
                        }
                        LoginResult.Error(getString(R.string.tv_login_error_page_not_ready))
                    }
                    TvLoginPolicy.EmailLoginPreflightDecision.KPSDK_NOT_READY -> {
                        LoginResult.Error(getString(R.string.tv_login_error_security_warmup))
                    }
                    TvLoginPolicy.EmailLoginPreflightDecision.READY -> {
                        LoginResult.Error(getString(R.string.tv_login_error_page_not_ready))
                    }
                }
            }

            val json = org.json.JSONObject()
            json.put("email", email)
            json.put("password", pass)
            json.put("isMobileRequest", true)
            if (!otp.isNullOrEmpty()) json.put("one_time_password", otp)

            val payload = json.toString()
            val jsPayload = payload.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            val hasOtp = !otp.isNullOrEmpty()
            val isScopeAllProxy = ProxyConfig.isConfigured && ProxyConfig.scope == ProxyConfig.SCOPE_ALL
            val useDirectPrimary = TvLoginPolicy.shouldUseDirectWebViewLoginPrimary(Build.VERSION.SDK_INT, isScopeAllProxy)
            var usedDirectTransport = useDirectPrimary

            try {
                var outcome = if (useDirectPrimary) {
                    executeDirectTvWebViewAttempt(webView, jsPayload)
                } else {
                    executeInterceptedTvWebViewAttempt(webView, payload, jsPayload)
                }

                val primaryHttpCode = (outcome as? TvLoginAttemptOutcome.HttpResponse)?.code
                val primaryHasKpsdkCt = outcome !is TvLoginAttemptOutcome.MissingKpsdkHeaders
                if (outcome is TvLoginAttemptOutcome.HttpResponse) {
                    DiagnosticLogger.i(
                        "TvEmailLogin",
                        "POST /mobile/login (mode=${outcome.transport}, hasOtp=$hasOtp, hasKpsdkCt=${outcome.transport == "okhttp_intercept" || isKpsdkReady}) -> HTTP ${outcome.code}"
                    )
                }

                val shouldFallback = (outcome is TvLoginAttemptOutcome.MissingKpsdkHeaders || primaryHttpCode == 429) &&
                    TvLoginPolicy.shouldFallbackToDirectWebViewLogin(
                        httpCode = primaryHttpCode,
                        hasKpsdkTokenHeader = primaryHasKpsdkCt,
                        isScopeAllProxy = isScopeAllProxy,
                        alreadyUsedDirectTransport = usedDirectTransport
                    )
                if (shouldFallback) {
                    val trigger = if (outcome is TvLoginAttemptOutcome.MissingKpsdkHeaders) "missing_kpsdk_ct" else "http_429"
                    DiagnosticLogger.i("TvEmailLogin", "Fallback /mobile/login -> webview_direct (trigger=$trigger)")
                    delay(400L)
                    usedDirectTransport = true
                    outcome = executeDirectTvWebViewAttempt(webView, jsPayload)
                    if (outcome is TvLoginAttemptOutcome.HttpResponse) {
                        DiagnosticLogger.i(
                            "TvEmailLogin",
                            "POST /mobile/login (mode=${outcome.transport}, hasOtp=$hasOtp, hasKpsdkCt=$isKpsdkReady) -> HTTP ${outcome.code}"
                        )
                    }
                }

                processTvEmailLoginOutcome(outcome)
            } catch (_: TimeoutCancellationException) {
                val mode = if (usedDirectTransport) "webview_direct" else "okhttp_intercept"
                DiagnosticLogger.w(
                    "TvEmailLogin",
                    "Login result: failed (kind=${TvLoginPolicy.EmailLoginFailureKind.REQUEST_TIMEOUT}, http=0, mode=$mode)"
                )
                LoginResult.Error(getString(R.string.tv_login_error_timeout))
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private fun startTvLoginFlow(reason: String = "open") {
        tvQrSetupJob?.cancel()
        tvQrSetupJob = null
        tvQrTimeoutJob?.cancel()
        tvQrTimeoutJob = null
        tvQrExchangeJob?.cancel()
        tvQrExchangeJob = null

        tvQrLoginStateMachine.state.uuid?.let { previousUuid ->
            chatWebSocket?.unsubscribeFromTvSetup(previousUuid)
        }
        pendingTvQrBitmap = null
        binding.loginQrImage.setImageBitmap(null)
        binding.loginQrImage.visibility = View.INVISIBLE

        val uuid = java.util.UUID.randomUUID().toString().uppercase(Locale.ROOT)
        val code = (100000..999999).random().toString()
        val state = tvQrLoginStateMachine.startSession(uuid, code)
        val sessionId = state.sessionId
        tvQrSessionStartElapsedMs = SystemClock.elapsedRealtime()
        DiagnosticLogger.i("TvQrLogin", "session_start reason=$reason")
        renderTvQrLoginUi()

        if (chatWebSocket == null && !dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled) {
            setupWebSocket()
        }
        val ws = chatWebSocket
        if (ws == null) {
            DiagnosticLogger.w("TvQrLogin", "ws_unavailable reason=$reason")
            tvQrLoginStateMachine.onWebSocketUnavailable(sessionId)
            renderTvQrLoginUi()
            return
        }

        // Register channel in publicChannels before manualReconnect() so reconnect replays it cleanly
        ws.subscribeToTvSetup(uuid)
        if (!ws.isConnected()) {
            DiagnosticLogger.i("TvQrLogin", "ws_manual_reconnect")
            ws.manualReconnect()
        }
        launchTvQrSubscribeTimeout(sessionId, uuid)

        val loginUrl = "https://kick.com/tv/login?uuid=$uuid&code=$code"
        tvQrSetupJob = lifecycleScope.launch(Dispatchers.IO) {
            val qrBitmap = try {
                QRUtils.generateQRCode(loginUrl, 512, margin = 2)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagnosticLogger.w("TvQrLogin", "qr_generate_exception err=${e.javaClass.simpleName}")
                null
            }

            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed || !tvQrLoginStateMachine.isActiveSession(sessionId)) return@withContext
                pendingTvQrBitmap = qrBitmap
                val prevPhase = tvQrLoginStateMachine.state.phase
                val nextState = tvQrLoginStateMachine.onQrBitmapResult(sessionId, qrBitmap != null)
                if (qrBitmap == null) {
                    tvQrTimeoutJob?.cancel()
                    tvQrTimeoutJob = null
                    chatWebSocket?.unsubscribeFromTvSetup(uuid)
                    DiagnosticLogger.w("TvQrLogin", "qr_generate_failed")
                } else if (prevPhase != TvQrLoginStateMachine.Phase.READY && nextState.phase == TvQrLoginStateMachine.Phase.READY) {
                    tvQrTimeoutJob?.cancel()
                    tvQrTimeoutJob = null
                    val elapsedMs = (SystemClock.elapsedRealtime() - tvQrSessionStartElapsedMs).coerceAtLeast(0L)
                    DiagnosticLogger.i("TvQrLogin", "qr_ready elapsedMs=$elapsedMs")
                }
                renderTvQrLoginUi()
            }
        }
    }

    private fun launchTvQrSubscribeTimeout(sessionId: Long, uuid: String) {
        tvQrTimeoutJob?.cancel()
        tvQrTimeoutJob = lifecycleScope.launch {
            delay(TvQrLoginStateMachine.SUBSCRIBE_ACK_TIMEOUT_MS)
            if (isFinishing || isDestroyed || !tvQrLoginStateMachine.isActiveSession(sessionId)) return@launch
            val prevPhase = tvQrLoginStateMachine.state.phase
            val nextState = tvQrLoginStateMachine.onSubscribeTimeout(sessionId)
            if (prevPhase != TvQrLoginStateMachine.Phase.FAILED && nextState.phase == TvQrLoginStateMachine.Phase.FAILED) {
                chatWebSocket?.unsubscribeFromTvSetup(uuid)
                val elapsedMs = (SystemClock.elapsedRealtime() - tvQrSessionStartElapsedMs).coerceAtLeast(0L)
                DiagnosticLogger.w("TvQrLogin", "subscribe_timeout elapsedMs=$elapsedMs")
                renderTvQrLoginUi()
            }
        }
    }

    private fun handleTvQrSubscribeResult(uuid: String, success: Boolean, errorCode: Int?) {
        if (isFinishing || isDestroyed) return
        val prevState = tvQrLoginStateMachine.state
        val nextState = tvQrLoginStateMachine.onSubscribeResult(uuid, success, errorCode)
        if (nextState == prevState) return
        if (nextState.subscribeAcked) {
            tvQrTimeoutJob?.cancel()
            tvQrTimeoutJob = null
        }
        if (prevState.phase != TvQrLoginStateMachine.Phase.READY && nextState.phase == TvQrLoginStateMachine.Phase.READY) {
            val elapsedMs = (SystemClock.elapsedRealtime() - tvQrSessionStartElapsedMs).coerceAtLeast(0L)
            DiagnosticLogger.i("TvQrLogin", "qr_ready elapsedMs=$elapsedMs")
        } else if (prevState.phase != TvQrLoginStateMachine.Phase.FAILED && nextState.phase == TvQrLoginStateMachine.Phase.FAILED) {
            tvQrTimeoutJob?.cancel()
            tvQrTimeoutJob = null
            chatWebSocket?.unsubscribeFromTvSetup(uuid)
            DiagnosticLogger.w("TvQrLogin", "subscribe_rejected code=${errorCode ?: -1}")
        }
        renderTvQrLoginUi()
    }

    private fun handleTvQrWebSocketDisconnected() {
        if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return
        val restarted = tvQrLoginStateMachine.onWebSocketDisconnected()
        if (restarted) {
            val state = tvQrLoginStateMachine.state
            DiagnosticLogger.w("TvQrLogin", "ws_disconnected_while_ready")
            state.uuid?.let { uuid ->
                launchTvQrSubscribeTimeout(state.sessionId, uuid)
            }
            renderTvQrLoginUi()
        }
    }

    private fun handleTvQrServerUnsubscribed(uuid: String) {
        if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return
        if (tvQrLoginStateMachine.onServerUnsubscribed(uuid)) {
            val state = tvQrLoginStateMachine.state
            DiagnosticLogger.w("TvQrLogin", "ws_server_unsubscribed_reconnecting")
            state.uuid?.let { activeUuid ->
                launchTvQrSubscribeTimeout(state.sessionId, activeUuid)
            }
            renderTvQrLoginUi()
        }
    }

    private fun handleTvQrWsMaxRetries() {
        if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return
        val prevState = tvQrLoginStateMachine.state
        val nextState = tvQrLoginStateMachine.onWebSocketMaxRetries()
        if (prevState.phase != TvQrLoginStateMachine.Phase.FAILED && nextState.phase == TvQrLoginStateMachine.Phase.FAILED) {
            tvQrTimeoutJob?.cancel()
            tvQrTimeoutJob = null
            nextState.uuid?.let { chatWebSocket?.unsubscribeFromTvSetup(it) }
            DiagnosticLogger.w("TvQrLogin", "ws_max_retries_failed")
            renderTvQrLoginUi()
        }
    }

    private fun renderTvQrLoginUi() {
        if (!::binding.isInitialized) return
        val state = tvQrLoginStateMachine.state
        val palette = ThemeEngine.resolve(this, prefs)

        if (state.showQrBitmap && pendingTvQrBitmap != null) {
            binding.loginQrImage.setImageBitmap(pendingTvQrBitmap)
            binding.loginQrImage.visibility = View.VISIBLE
        } else {
            binding.loginQrImage.visibility = View.INVISIBLE
        }

        binding.qrLoadingSpinner.visibility = if (state.showLoadingSpinner) View.VISIBLE else View.GONE

        val displayCode = state.code
        if (state.showVerificationCode && !displayCode.isNullOrEmpty()) {
            binding.tvLoginCode.text = TvQrLoginStateMachine.formatDisplayCode(displayCode)
            binding.tvLoginCode.setTextColor(palette.accent)
        } else {
            binding.tvLoginCode.text = "--- ---"
            binding.tvLoginCode.setTextColor(palette.textMuted)
        }

        val statusText: String
        val statusColor: Int
        when (state.phase) {
            TvQrLoginStateMachine.Phase.IDLE,
            TvQrLoginStateMachine.Phase.CONNECTING -> {
                statusText = if (state.isReconnect) {
                    getString(R.string.tv_qr_status_reconnecting)
                } else {
                    getString(R.string.tv_qr_status_connecting)
                }
                statusColor = palette.textSecondary
            }
            TvQrLoginStateMachine.Phase.READY -> {
                statusText = getString(R.string.tv_qr_status_ready)
                statusColor = palette.textSecondary
            }
            TvQrLoginStateMachine.Phase.COMPLETING -> {
                statusText = getString(R.string.tv_qr_status_completing)
                statusColor = palette.textSecondary
            }
            TvQrLoginStateMachine.Phase.FAILED -> {
                statusText = when (state.failureStage) {
                    TvQrLoginStateMachine.FailureStage.WS_UNAVAILABLE,
                    TvQrLoginStateMachine.FailureStage.WS_MAX_RETRIES ->
                        getString(R.string.tv_qr_error_ws_disconnected)
                    TvQrLoginStateMachine.FailureStage.SUBSCRIBE_TIMEOUT ->
                        getString(R.string.tv_qr_error_connect_timeout)
                    TvQrLoginStateMachine.FailureStage.SUBSCRIBE_REJECTED ->
                        getString(R.string.tv_qr_error_subscribe_failed, state.errorCode ?: 0)
                    TvQrLoginStateMachine.FailureStage.QR_GENERATE_FAILED ->
                        getString(R.string.tv_qr_error_qr_generate)
                    TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_HTTP ->
                        getString(R.string.tv_qr_error_exchange_http, state.errorCode ?: 0)
                    TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_NETWORK ->
                        getString(R.string.tv_qr_error_exchange_network)
                    TvQrLoginStateMachine.FailureStage.TOKEN_MISSING ->
                        getString(R.string.tv_login_exchange_failed)
                    TvQrLoginStateMachine.FailureStage.USER_FETCH_HTTP ->
                        getString(R.string.tv_qr_error_user_fetch_http, state.errorCode ?: 0)
                    TvQrLoginStateMachine.FailureStage.USER_FETCH_NETWORK ->
                        getString(R.string.tv_qr_error_user_fetch_network)
                    null ->
                        getString(R.string.tv_login_exchange_failed)
                }
                statusColor = Color.parseColor("#FF6B6B")
            }
        }
        binding.qrLoginStatusText.text = statusText
        binding.qrLoginStatusText.setTextColor(statusColor)

        if (state.showRetryButton) {
            val wasVisible = binding.qrRetryBtn.visibility == View.VISIBLE
            binding.qrRetryBtn.visibility = View.VISIBLE
            if (!wasVisible &&
                currentState == MenuState.LOGIN &&
                binding.loginEmailInput.text.isNullOrEmpty() &&
                binding.loginPasswordInput.text.isNullOrEmpty() &&
                !binding.loginPasswordInput.hasFocus() &&
                !binding.loginOtpInput.hasFocus()
            ) {
                binding.qrRetryBtn.requestFocus()
            }
        } else {
            if (binding.qrRetryBtn.hasFocus()) {
                binding.loginSubmitBtn.requestFocus()
            }
            binding.qrRetryBtn.visibility = View.GONE
        }
    }

    private fun handleTvSetupEvent(channel: String?) {
        if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return
        when (val action = tvQrLoginStateMachine.onSetupTvEvent(channel)) {
            is TvQrLoginStateMachine.EventAction.Ignore -> {
                DiagnosticLogger.d("TvQrLogin", "setup_event_ignored reason=${action.reason}")
            }
            is TvQrLoginStateMachine.EventAction.StartTokenExchange -> {
                tvQrTimeoutJob?.cancel()
                tvQrTimeoutJob = null
                renderTvQrLoginUi()
                DiagnosticLogger.i("TvQrLogin", "setup_event_accepted")
                performTvTokenExchange(action.sessionId, action.uuid, action.code)
            }
        }
    }

    private fun performTvTokenExchange(sessionId: Long, uuid: String, code: String) {
        tvQrExchangeJob?.cancel()
        tvQrExchangeJob = lifecycleScope.launch(Dispatchers.IO) {
            suspend fun reportFailure(
                stage: TvQrLoginStateMachine.FailureStage,
                httpCode: Int? = null,
                errClass: String? = null
            ) {
                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed || !tvQrLoginStateMachine.isActiveSession(sessionId)) return@withContext
                    chatWebSocket?.unsubscribeFromTvSetup(uuid)
                    tvQrLoginStateMachine.onTokenExchangeFailed(sessionId, stage, httpCode)
                    renderTvQrLoginUi()
                    DiagnosticLogger.w(
                        "TvQrLogin",
                        "token_exchange_failed stage=${stage.name} http=${httpCode ?: 0} err=${errClass ?: "none"}"
                    )
                }
            }

            try {
                DiagnosticLogger.i("TvQrLogin", "token_exchange_start")
                val client = RetrofitClient.proxiedOkHttpClient
                val jsonBody = org.json.JSONObject().apply {
                    put("key", code)
                }

                val request = Request.Builder()
                    .url("https://kick.com/api/tv/link/authenticate/$uuid")
                    .post(jsonBody.toString().toRequestBody("application/json".toMediaType()))
                    .addHeader("x-kick-auth", "pancho_moiqwmiodwqn89du180e9j1920ej190ej12")
                    .addHeader("x-ks-token", "d7f48984-086b-4694-8e65-bd2b8e2fc0c")
                    .build()

                val authHttpCode: Int
                val authSuccessful: Boolean
                val responseBody: String?
                client.newCall(request).execute().use { response ->
                    authHttpCode = response.code
                    authSuccessful = response.isSuccessful
                    responseBody = response.body?.string()
                }

                if (!authSuccessful || responseBody == null) {
                    reportFailure(TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_HTTP, authHttpCode)
                    return@launch
                }

                val token = try {
                    org.json.JSONObject(responseBody).optString("token").takeIf { it.isNotBlank() }
                } catch (_: Exception) {
                    null
                }
                if (token == null) {
                    reportFailure(TvQrLoginStateMachine.FailureStage.TOKEN_MISSING)
                    return@launch
                }

                val userResponse = try {
                    RetrofitClient.authService.getUser("Bearer $token")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reportFailure(
                        TvQrLoginStateMachine.FailureStage.USER_FETCH_NETWORK,
                        null,
                        e.javaClass.simpleName
                    )
                    return@launch
                }

                if (!userResponse.isSuccessful || userResponse.body() == null) {
                    reportFailure(
                        TvQrLoginStateMachine.FailureStage.USER_FETCH_HTTP,
                        userResponse.code()
                    )
                    return@launch
                }

                val user = userResponse.body()
                val userId = user?.id ?: 0L
                val username = user?.username ?: "User"
                val profilePic = user?.profilePic
                val slug = user?.streamerChannel?.slug ?: username
                val userApiHttp = userResponse.code()

                withContext(Dispatchers.Main) {
                    if (isFinishing ||
                        isDestroyed ||
                        currentState != MenuState.LOGIN ||
                        !tvQrLoginStateMachine.isActiveSession(sessionId)
                    ) {
                        return@withContext
                    }
                    DiagnosticLogger.i("TvQrLogin", "token_exchange_success userApiHttp=$userApiHttp")
                    prefs.saveAuth(token, username, profilePic, userId, slug)
                    prefs.commitActiveAccountToList()
                    updateDrawerUserInfo()
                    AppToast.makeText(this@PlayerActivity, getString(R.string.login_success, username), Toast.LENGTH_SHORT).show()
                    tvQrExchangeJob = null
                    hideLoginPanel()

                    chatWebSocket?.unsubscribeFromTvSetup(uuid)
                    reconnectViewerSessionAfterAuthChange()
                    if (::tvDailyRewardOverlay.isInitialized) {
                        tvDailyRewardOverlay.refreshAvailability()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportFailure(
                    TvQrLoginStateMachine.FailureStage.TOKEN_EXCHANGE_NETWORK,
                    null,
                    e.javaClass.simpleName
                )
            }
        }
    }

    private fun hideLoginPanel() {
        cleanupTvLoginSession(unloadWebView = true)

        if (currentState != MenuState.LOGIN) return
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS

        showChannelSidebar(requestFocus = false)

        if (prefs.animationsEnabled) {
            binding.loginPanel.animate().alpha(0f).setDuration(200).withEndAction {
                binding.loginPanel.visibility = View.GONE
                showDrawer(focusType = "login")
                reconcileDeferredResumeAfterLoginClose()
            }.start()
        } else {
            binding.loginPanel.visibility = View.GONE
            showDrawer(focusType = "login")
            reconcileDeferredResumeAfterLoginClose()
        }
    }

    private fun performLogin() {
        if (!binding.loginSubmitBtn.isEnabled) return
        val email = binding.loginEmailInput.text.toString()
        val password = binding.loginPasswordInput.text.toString()
        val otp = binding.loginOtpInput.text.toString().takeIf { binding.loginOtpContainer.visibility == View.VISIBLE }

        if (email.isEmpty() || password.isEmpty()) {
            binding.loginErrorText.text = getString(R.string.login_fields_required)
            binding.loginErrorText.visibility = View.VISIBLE
            return
        }

        binding.loginSubmitBtn.isEnabled = false
        binding.loginLoadingSpinner.visibility = View.VISIBLE
        binding.loginSubmitText.visibility = View.GONE
        binding.loginErrorText.visibility = View.GONE

        tvEmailLoginJob?.cancel()
        tvEmailLoginJob = lifecycleScope.launch {
            try {
                val result = performWebViewLogin(email, password, otp)
                if (isFinishing || isDestroyed || currentState != MenuState.LOGIN) return@launch
                when (result) {
                    is LoginResult.Success -> {
                        val token = result.token
                        val user = result.user
                        val username = user?.username ?: email

                        prefs.saveAuth(
                            token,
                            username,
                            user?.profilePic,
                            user?.id,
                            user?.streamerChannel?.slug ?: username
                        )
                        prefs.commitActiveAccountToList()

                        updateDrawerUserInfo()
                        AppToast.makeText(this@PlayerActivity, getString(R.string.login_success, username), Toast.LENGTH_SHORT).show()
                        tvEmailLoginJob = null
                        hideLoginPanel()
                        reconnectViewerSessionAfterAuthChange()
                        if (::tvDailyRewardOverlay.isInitialized) {
                            tvDailyRewardOverlay.refreshAvailability()
                        }
                    }
                    is LoginResult.TwoFARequired -> {
                        binding.loginOtpContainer.visibility = View.VISIBLE
                        binding.loginOtpInput.requestFocus()
                        binding.loginErrorText.text = getString(R.string.two_fa_required)
                        binding.loginErrorText.visibility = View.VISIBLE
                    }
                    is LoginResult.Error -> {
                        binding.loginErrorText.text = result.message
                        binding.loginErrorText.visibility = View.VISIBLE
                    }
                }
            } finally {
                if (tvEmailLoginJob === coroutineContext[Job]) {
                    tvEmailLoginJob = null
                }
                binding.loginSubmitBtn.isEnabled = true
                binding.loginLoadingSpinner.visibility = View.GONE
                binding.loginSubmitText.visibility = View.VISIBLE
            }
        }
    }

    private fun setupChat() {
        refreshTvBlacklistCache()
        chatAdapter = ChatAdapter().apply {
            setMaxMessageLimit(TvVodChatPolicy.TV_CHAT_MESSAGE_LIMIT)
            alternatingRowBackgroundEnabled = prefs.chatAlternatingRowsEnabled
            coloredMeEnabled = prefs.chatColoredMeEnabled
            setQuoteFilters(cachedBlockedWords, cachedBlockedUsers, hideBots = false)
        }
        binding.chatRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@PlayerActivity).apply {
                stackFromEnd = true
            }
            adapter = chatAdapter
            itemAnimator = null // Disable animations for performance
        }
        
        // Initialize chat panel as hidden (translated off screen)
        binding.chatPanel.translationX = 280f * resources.displayMetrics.density
        binding.chatPanel.visibility = View.GONE
        
        // Initialize WebSocket early to listen for channel events (even if chat is closed)
        setupWebSocket()
    }

    private fun setupWebSocket() {
        if (dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled) return
        val ws = KcikChatWebSocket(
            applicationContext,
            onMessageReceived = { message ->
                chatHandler.post {
                    addChatMessage(message)
                }
            },
            onEventReceived = { event, data ->
                chatHandler.post {
                    handleChannelEvent(event, data)
                }
            },
            onConnectionStateChanged = { isConnected ->
                chatHandler.post {
                    updateChatConnectionIndicator()
                    if (!isConnected && currentState == MenuState.LOGIN) {
                        handleTvQrWebSocketDisconnected()
                    }
                }
            },
            onMaxRetriesReached = {
                chatHandler.post {
                    handleTvQrWsMaxRetries()
                }
            }
        )
        ws.onTvSetupSubscribeResult = { uuid, success, errorCode ->
            handleTvQrSubscribeResult(uuid, success, errorCode)
        }
        ws.onTvSetupUnsubscribed = { uuid ->
            handleTvQrServerUnsubscribed(uuid)
        }
        ws.onTvSetupEvent = { channel, _ ->
            handleTvSetupEvent(channel)
        }
        chatWebSocket = ws
        ws.connect()
    }

    private fun handleChannelEvent(event: String, @Suppress("UNUSED_PARAMETER") data: String? = null) {
        if (event == "App\\Events\\SetupTvEvent" || event == "SetupTvEvent") {
            return
        }
        
        if (event.contains("StreamerIsLive")) {
            if (isVodSessionOrLoading()) return
            Log.d("PlayerActivity", "Received StreamerIsLive event! Refreshing channel to start playback...")
            stopRecoveryPolling() // Event is better than polling
            // Small delay to ensure HLS playlist is fully ready on server after event
            hideHandler.postDelayed({
                if (currentState == MenuState.LOGIN) return@postDelayed
                if (isVodSessionOrLoading()) return@postDelayed
                val channel = allChannels.getOrNull(currentChannelIndex) ?: return@postDelayed
                // Update local state so playCurrentChannel doesn't return early
                val updatedChannel = channel.copy(isLive = true)
                allChannels[currentChannelIndex] = updatedChannel
                
                playCurrentChannel(useZapDelay = false, showInfo = true)
                // Stream just went live — reset uptime to 0; getChatInfo will refine later
                streamCreatedAtMillis = System.currentTimeMillis()
                updateUptimeDisplay()
            }, 2500L)
        }
    }

    private fun applySettings() {
        val alphaFloat = prefs.infoTransparency / 100f
        val alphaInt = (alphaFloat * 255).toInt()
        
        // Background alpha (only gradient)
        binding.channelInfoOverlay.background?.mutate()?.alpha = alphaInt
        binding.quickMenuOverlay.background?.mutate()?.alpha = alphaInt
        
        // Ensure View itself is opaque so text/images are crystal clear
        binding.channelInfoOverlay.alpha = 1.0f
        binding.quickMenuOverlay.alpha = 1.0f
        
        val palette = ThemeEngine.resolve(this, prefs)
        val themeColor = palette.accent
        val density = resources.displayMetrics.density

        binding.channelNumber.setTextColor(themeColor)
        binding.sidebarTitle.setTextColor(themeColor)
        binding.channelInputText.setTextColor(themeColor)
        
        // Info Overlay Tints
        binding.qualityBadge.backgroundTintList = ColorStateList.valueOf(themeColor)
        binding.qualityBadge.setTextColor(palette.onAccent)
        binding.fpsBadge.backgroundTintList = ColorStateList.valueOf(themeColor)
        binding.fpsBadge.setTextColor(palette.onAccent)
        binding.viewerIcon.setColorFilter(themeColor)
        binding.sidebarLoadingBar.indeterminateTintList = ColorStateList.valueOf(themeColor)

        // Sidebar, Drawer, Popup, Stats, Error & Channel Input Surfaces (keep video surfaces #000000 untouched)
        ThemeEngine.applyToViewTree(binding.drawerLanguageContent, palette)
        if (palette.isMaterialYou) {
            val panelSurface = MaterialYouPalette.withAlpha(palette.surface, 0.94f)
            binding.sidebarMenu.setBackgroundColor(panelSurface)
            binding.drawerPanel.setBackgroundColor(panelSurface)
            binding.qualityPopup.background = ThemeEngine.makeRoundedBg(panelSurface, 0f, density, palette.divider, 1f)
            binding.channelInputOverlay.background = ThemeEngine.makeRoundedBg(panelSurface, 0f, density, palette.divider, 1f)
            binding.statsOverlay.background = ThemeEngine.makeRoundedBg(panelSurface, 0f, density, palette.divider, 1f)
            binding.errorPanel.background = ThemeEngine.makeRoundedBg(panelSurface, 0f, density, palette.divider, 1f)
            binding.chatPanel.setBackgroundColor(panelSurface)
            binding.tvVodChatHeader.setBackgroundColor(MaterialYouPalette.withAlpha(palette.surfaceElevated, 0.95f))
            binding.tvVodChatHeader.setTextColor(palette.textSecondary)
        } else {
            binding.sidebarMenu.setBackgroundResource(R.drawable.sidebar_background)
            binding.drawerPanel.setBackgroundResource(R.drawable.sidebar_background)
            binding.qualityPopup.setBackgroundResource(R.drawable.sidebar_background)
            binding.channelInputOverlay.setBackgroundResource(R.drawable.sidebar_background)
            binding.statsOverlay.setBackgroundResource(R.drawable.sidebar_background)
            binding.errorPanel.setBackgroundResource(R.drawable.sidebar_background)
            binding.chatPanel.setBackgroundResource(R.drawable.chat_panel_background)
            binding.tvVodChatHeader.setBackgroundColor(Color.parseColor("#1AFFFFFF"))
            binding.tvVodChatHeader.setTextColor(Color.parseColor("#CCFFFFFF"))
        }

        // Login, QR, Search & Mature Warning Overlays
        ThemeEngine.applyToViewTree(binding.loginPanel, palette)
        binding.loginPanel.setBackgroundColor(if (palette.isMaterialYou) palette.background else Color.BLACK)
        binding.qrLoginTitle.setTextColor(themeColor)
        binding.qrLoadingSpinner.indeterminateTintList = ColorStateList.valueOf(themeColor)
        binding.tvLoginCode.setTextColor(themeColor)
        binding.qrRetryBtn.background = makeTvButtonStateDrawable(themeColor, 8f, density)
        binding.qrRetryBtn.setTextColor(palette.onAccent)
        binding.loginSubmitBtn.background = makeTvButtonStateDrawable(themeColor, 0f, density)
        binding.loginSubmitText.setTextColor(palette.onAccent)
        binding.loginLoadingSpinner.indeterminateTintList = ColorStateList.valueOf(palette.onAccent)
        if (currentState == MenuState.LOGIN) {
            renderTvQrLoginUi()
        }

        ThemeEngine.applyToViewTree(binding.searchPanel, palette)
        binding.searchLoading.indeterminateTintList = ColorStateList.valueOf(themeColor)

        binding.btnMatureAccept.background = makeTvButtonStateDrawable(themeColor, 12f, density)
        binding.btnMatureAccept.setTextColor(palette.onAccent)
        if (palette.isMaterialYou) {
            binding.btnMatureExit.background = makeTvButtonStateDrawable(palette.surfaceElevated, 12f, density)
            binding.btnMatureExit.setTextColor(palette.textPrimary)
        } else {
            binding.btnMatureExit.setBackgroundResource(R.drawable.bg_button_mature_exit)
            binding.btnMatureExit.setTextColor(Color.WHITE)
        }

        styleTagViews(palette)
        
        // Apply to Quick Menu Buttons
        applyThemeToQuickButton(binding.btnChannelsQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnQuickMenuChannel, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnRewindQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnQualityQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnRefreshQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnStatsQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnPipQuick, themeColor, Color.parseColor("#1976D2"), palette.onAccent) // Distinct Blue for PIP
        applyThemeToQuickButton(binding.btnDailyRewardQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnSettingsQuick, themeColor, onAccent = palette.onAccent)
        applyThemeToQuickButton(binding.btnMobileUiQuick, themeColor, onAccent = palette.onAccent)

        // Offline Banner Past Broadcasts CTA + Channel Profile, VOD & Daily Reward Overlays
        binding.btnOfflineOpenChannel.background = makeTvButtonStateDrawable(themeColor, 12f, density)
        binding.btnOfflineOpenChannel.setTextColor(palette.onAccent)
        if (::tvChannelProfileOverlay.isInitialized) {
            tvChannelProfileOverlay.applyTheme()
        }
        if (::tvVodPlaybackController.isInitialized) {
            tvVodPlaybackController.applyTheme()
        }
        if (::tvDailyRewardOverlay.isInitialized) {
            tvDailyRewardOverlay.applyTheme(palette)
        }
        
        // Update Adapter Themes
        // Update Sidebar themes
        channelSidebarAdapter?.updateThemeColor(themeColor)
        (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateThemeColor(themeColor)
        chatAdapter?.updatePalette(palette)
        
        // Update Drawer theme
        updateDrawerUserInfo()
        
        // Update language adapter if visible
        if (binding.drawerLanguageContent.visibility == View.VISIBLE) {
            (binding.drawerLanguageRecyclerView.adapter as? GenericSelectionAdapter)?.updateThemeColor(themeColor)
        }
    }

    private fun makeTvButtonStateDrawable(fillColor: Int, cornerRadiusDp: Float, density: Float): StateListDrawable {
        val focused = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density, Color.WHITE, 2.5f)
        val normal = ThemeEngine.makeRoundedBg(fillColor, cornerRadiusDp, density)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun styleTagViews(palette: AppThemePalette) {
        val density = resources.displayMetrics.density
        for (i in 0 until binding.tagContainer.childCount) {
            val tagView = binding.tagContainer.getChildAt(i) as? TextView ?: continue
            if (palette.isMaterialYou) {
                tagView.background = ThemeEngine.makeRoundedBg(
                    MaterialYouPalette.withAlpha(palette.surfaceElevated, 0.85f),
                    4f,
                    density
                )
                tagView.setTextColor(palette.textSecondary)
            } else {
                ThemeEngine.applyToViewTree(tagView, palette)
            }
        }
    }

    private fun applyThemeToQuickButton(
        view: View,
        themeColor: Int,
        focusColor: Int? = null,
        onAccent: Int = MaterialYouPalette.contrastTextColor(themeColor)
    ) {
        view.background = null // Remove any legacy rectangle background
        val greyColor = Color.parseColor("#BBBBBB")
        val finalFocusColor = focusColor ?: themeColor
        val focusedChildColor = if (focusColor == null) onAccent else Color.WHITE
        
        view.setOnFocusChangeListener { v, hasFocus ->
            // Find the FrameLayout (selection background) which is the first child in our new XML
            val selectionBg = (v as? ViewGroup)?.getChildAt(0) as? FrameLayout
            if (selectionBg != null) {
                val bg = GradientDrawable()
                bg.shape = GradientDrawable.OVAL
                if (hasFocus) {
                    bg.setColor(finalFocusColor)
                    v.setAllChildrenColor(focusedChildColor)
                } else {
                    bg.setColor(Color.TRANSPARENT)
                    v.setAllChildrenColor(greyColor)
                }
                selectionBg.background = bg
            }
        }
        // Sync current state
        val hasFocusNow = view.hasFocus()
        val selectionBg = (view as? ViewGroup)?.getChildAt(0) as? FrameLayout
        if (selectionBg != null) {
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (hasFocusNow) finalFocusColor else Color.TRANSPARENT)
            }
            selectionBg.background = bg
        }
        view.setAllChildrenColor(if (hasFocusNow) focusedChildColor else greyColor)
    }

    private fun View.setAllChildrenColor(color: Int) {
        if (this is android.view.ViewGroup) {
            for (i in 0 until childCount) {
                getChildAt(i).setAllChildrenColor(color)
            }
        } else if (this is TextView) {
            this.setTextColor(color)
        } else if (this is ImageView) {
            this.setColorFilter(color)
        }
    }

    private fun hideInternalSpinners(view: View) {
        if (view is android.widget.ProgressBar) {
            view.visibility = View.GONE
        } else if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                hideInternalSpinners(view.getChildAt(i))
            }
        }
    }

    private fun setupQuickMenu() {
        binding.btnChannelsQuick.setOnClickListener { showChannelSidebar() }
        binding.btnQuickMenuChannel.setOnClickListener {
            val channel = allChannels.getOrNull(currentChannelIndex)
            hideAllOverlays()
            if (channel != null) {
                openChannelProfile(channel)
            }
        }
        binding.btnRewindQuick.setOnClickListener {
            hideAllOverlays()
            enterTvLiveDvrMode(rewindSeconds = 20)
        }
        binding.btnQualityQuick.setOnClickListener { toggleQualityMenu() }
        binding.btnRefreshQuick.setOnClickListener {
            hideAllOverlays()
            if (isLiveDvrActive()) {
                returnToLiveFromTvDvr()
            } else if (isVodPlaybackActive()) {
                val activeVideo = tvVodPlaybackController.currentVideo
                val activeChannel = tvVodPlaybackController.currentChannel
                if (activeVideo != null && activeChannel != null) {
                    tvVodPlaybackController.saveProgress()
                    playVodInTv(activeVideo.copy(source = null), activeChannel)
                }
            } else {
                playCurrentChannel()
            }
        }
        binding.btnStatsQuick.setOnClickListener { toggleStats() }
        binding.btnPipQuick.setOnClickListener {
            hideAllOverlays()
            enterPipMode()
        }
        binding.btnDailyRewardQuick.setOnClickListener { showDailyRewardOverlay() }
        binding.btnSettingsQuick.setOnClickListener { showSettingsSidebar() }
        binding.btnMobileUiQuick.setOnClickListener { switchToMobileUi() }
    }

    internal fun isVodPlaybackActive(): Boolean {
        return ::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isActive
    }

    internal fun isLiveDvrActive(): Boolean {
        return ::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isLiveDvr
    }

    private fun isVodSessionOrLoading(): Boolean {
        return isVodPlaybackActive() || vodLoadJob?.isActive == true || tvLiveDvrLoadJob?.isActive == true
    }

    private fun setupTvProfileAndVod() {
        tvChannelProfileOverlay = TvChannelProfileOverlay(
            activity = this,
            binding = binding.tvChannelProfileInclude,
            repository = repository,
            prefs = prefs,
            accentColorProvider = { ThemeEngine.resolve(this, prefs).accent },
            onWatchLive = { liveChannel ->
                stopVodPlaybackIfActive()
                playLiveFromProfile(liveChannel)
            },
            onPlayVod = { video, channel ->
                playVodInTv(video, channel)
            },
            onClose = {
                binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                if (currentState == MenuState.CHANNEL_PROFILE) {
                    currentState = if (isVodPlaybackActive() && tvVodPlaybackController.isControlsVisible) {
                        MenuState.VOD_CONTROLS
                    } else {
                        MenuState.NONE
                    }
                }
                if (binding.btnOfflineOpenChannel.visibility == View.VISIBLE && !isVodPlaybackActive()) {
                    binding.btnOfflineOpenChannel.requestFocus()
                } else {
                    binding.focusSink.requestFocus()
                }
                if (allChannels.isEmpty() && !isVodPlaybackActive() && initialChannelsJob?.isActive != true) {
                    loadInitialChannels()
                } else if (shouldRestoreLiveAfterChannelProfileClose()) {
                    playCurrentChannel(useZapDelay = false, showInfo = true)
                }
            }
        )

        tvVodChatReplayController = TvVodChatReplayController(
            scope = lifecycleScope,
            repository = repository,
            prefs = prefs,
            okHttpClient = RetrofitClient.okHttpClient,
            playerProvider = { ivsPlayer },
            hasPendingInitialSeekProvider = {
                pendingVodResumePos > 0L || pendingTvDvrRewindSeconds > 0 || pendingTvDvrTargetMs != null
            },
            isPausedProvider = {
                isUserPaused || (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isPaused)
            },
            chatAdapterProvider = { chatAdapter },
            onScrollChatToBottom = {
                if (isChatVisible && !isPipMode) {
                    val count = chatAdapter?.itemCount ?: 0
                    if (count > 0) {
                        binding.chatRecyclerView.scrollToPosition(count - 1)
                    }
                }
            },
            onHeaderStateChanged = { state ->
                updateVodChatHeader(state)
            },
            messageFilter = ::filterBlacklistedTvMessages
        )

        tvVodPlaybackController = TvVodPlaybackController(
            activity = this,
            binding = binding.tvVodControlsInclude,
            prefs = prefs,
            playerProvider = { ivsPlayer },
            accentColorProvider = { ThemeEngine.resolve(this, prefs).accent },
            onRequestQuality = {
                toggleQualityMenu()
            },
            onToggleChat = {
                toggleChat()
            },
            onBackToChannel = {
                val ch = tvVodPlaybackController.currentChannel
                stopVodPlaybackIfActive()
                if (ch != null) {
                    openChannelProfile(ch, refreshProgress = true)
                }
            },
            onSeeked = { targetMs ->
                if (::tvVodChatReplayController.isInitialized) {
                    tvVodChatReplayController.onExplicitSeek(targetMs)
                }
                updateMediaSessionState()
            },
            onScrubbingChanged = { sliding ->
                if (::tvVodChatReplayController.isInitialized) {
                    tvVodChatReplayController.onScrubbingChanged(sliding)
                }
            },
            onReturnToLive = {
                returnToLiveFromTvDvr()
            }
        )

        binding.btnOfflineOpenChannel.setOnClickListener {
            val channel = allChannels.getOrNull(currentChannelIndex) ?: return@setOnClickListener
            openChannelProfile(channel)
        }
    }

    private fun updateVodChatHeader(state: TvVodChatReplayController.HeaderState) {
        when (state) {
            TvVodChatReplayController.HeaderState.HIDDEN -> {
                binding.tvVodChatHeader.visibility = View.GONE
            }
            TvVodChatReplayController.HeaderState.REPLAYING -> {
                binding.tvVodChatHeader.text = getString(
                    if (isLiveDvrActive()) R.string.tv_dvr_chat_replay else R.string.tv_vod_chat_replay
                )
                binding.tvVodChatHeader.visibility = View.VISIBLE
            }
            TvVodChatReplayController.HeaderState.UNAVAILABLE -> {
                binding.tvVodChatHeader.text = getString(R.string.tv_vod_chat_unavailable)
                binding.tvVodChatHeader.visibility = View.VISIBLE
            }
        }
    }

    private fun shouldRestoreLiveAfterChannelProfileClose(): Boolean {
        if (isVodPlaybackActive() || allChannels.isEmpty()) return false
        if (loadedLiveSourceSlug != null || pendingChannelSlug != null || pendingMatureGateSlug != null) {
            return false
        }
        val selected = allChannels.getOrNull(currentChannelIndex) ?: return false
        return selected.isLive || binding.offlineBannerView.visibility != View.VISIBLE
    }

    private fun updateDailyRewardBadge(ready: Boolean) {
        val dotVisibility = if (ready) View.VISIBLE else View.GONE
        binding.dailyRewardDrawerDot.visibility = dotVisibility
        binding.dailyRewardQuickDot.visibility = dotVisibility
    }

    private fun showDailyRewardOverlay() {
        hideHandler.removeCallbacks(hideRunnable)
        hideAllOverlays()
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        currentState = MenuState.DAILY_REWARD
        tvDailyRewardOverlay.show()
    }

    private fun syncViewerSessionForCurrentChannel(
        resolvedSlug: String? = null,
        resolvedChannelId: Long? = null,
        resolvedLivestreamId: Long? = null
    ) {
        if (!::tvViewerSessionController.isInitialized) return
        val currentChannel = allChannels.getOrNull(currentChannelIndex)
        if (currentChannel == null) {
            tvViewerSessionController.disconnect()
            return
        }
        if (resolvedSlug != null && !resolvedSlug.equals(currentChannel.slug, ignoreCase = true)) {
            return
        }
        if (resolvedSlug != null) {
            activeViewerChannelSlug = currentChannel.slug
            activeViewerChannelId = TvViewerSessionPolicy.resolveNumericChannelId(resolvedChannelId, currentChannel.id)
            activeViewerLivestreamId = resolvedLivestreamId
        }
        val sameChannel = activeViewerChannelSlug.equals(currentChannel.slug, ignoreCase = true)
        val channelId = if (sameChannel) {
            TvViewerSessionPolicy.resolveNumericChannelId(activeViewerChannelId, currentChannel.id)
        } else {
            TvViewerSessionPolicy.resolveNumericChannelId(null, currentChannel.id)
        }
        val livestreamId = if (sameChannel) activeViewerLivestreamId else null

        tvViewerSessionController.connectOrUpdate(
            isActivityStarted = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
            isPipMode = isPipMode,
            isBackgroundAudioEnabled = isBackgroundAudioEnabled,
            isVodPlaybackActive = isVodPlaybackActive(),
            isMatureWarningVisible = currentState == MenuState.MATURE_WARNING || pendingMatureGateSlug != null,
            isChannelLive = currentChannel.isLive,
            channelId = channelId,
            livestreamId = livestreamId,
            authToken = prefs.authToken
        )
    }

    private fun reconnectViewerSessionAfterAuthChange() {
        if (!::tvViewerSessionController.isInitialized) return
        val selectedChannel = allChannels.getOrNull(currentChannelIndex)
        if (isVodPlaybackActive() ||
            selectedChannel == null ||
            !selectedChannel.isLive ||
            currentState == MenuState.MATURE_WARNING ||
            pendingMatureGateSlug != null
        ) {
            tvViewerSessionController.disconnect()
            return
        }
        if (activeViewerChannelSlug.equals(selectedChannel.slug, ignoreCase = true) && activeViewerLivestreamId != null) {
            syncViewerSessionForCurrentChannel()
        } else {
            connectToChat(selectedChannel.slug)
        }
    }

    private fun openChannelProfile(channel: ChannelItem, refreshProgress: Boolean = false) {
        hideAllOverlays()
        if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isControlsVisible) {
            tvVodPlaybackController.hideControls()
        }
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        currentState = MenuState.CHANNEL_PROFILE
        tvChannelProfileOverlay.show(channel)
        if (refreshProgress) {
            tvChannelProfileOverlay.refreshVodProgress()
        }
    }

    private fun openChannelProfileBySlug(slug: String, fallbackTitle: String? = null) {
        hideAllOverlays()
        if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isControlsVisible) {
            tvVodPlaybackController.hideControls()
        }
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        currentState = MenuState.CHANNEL_PROFILE
        tvChannelProfileOverlay.showBySlug(slug, fallbackTitle)
    }

    private fun playLiveFromProfile(liveChannel: ChannelItem) {
        if (::tvChannelProfileOverlay.isInitialized) {
            tvChannelProfileOverlay.hide()
        }
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (currentState == MenuState.CHANNEL_PROFILE) {
            currentState = MenuState.NONE
        }
        val existingIndex = allChannels.indexOfFirst { it.slug.equals(liveChannel.slug, ignoreCase = true) }
        if (existingIndex != -1) {
            allChannels[existingIndex] = liveChannel.copy(isLive = true)
            currentChannelIndex = existingIndex
            channelSidebarAdapter?.notifyItemChanged(existingIndex)
        } else {
            allChannels.add(0, liveChannel.copy(isLive = true))
            currentChannelIndex = 0
            channelSidebarAdapter?.replaceChannels(allChannels, currentChannelIndex, nextCursor != null)
        }
        playCurrentChannel(useZapDelay = false, showInfo = true)
    }

    private fun stopVodPlaybackIfActive() {
        vodLoadJob?.cancel()
        vodLoadJob = null
        tvLiveDvrLoadJob?.cancel()
        tvLiveDvrLoadJob = null
        pendingVodResumePos = 0L
        pendingTvDvrRewindSeconds = 0
        pendingTvDvrTargetMs = null
        val wasVodActive = (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isActive) ||
            (::tvVodChatReplayController.isInitialized && tvVodChatReplayController.isVodActive)
        if (::tvVodChatReplayController.isInitialized && wasVodActive) {
            tvVodChatReplayController.stopVod()
        }
        if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isActive) {
            tvVodPlaybackController.stopVod()
            ivsPlayer?.pause()
            ivsPlayer?.playbackRate = 1.0f
            appliedLiveHighStabilityBuffer = null
            applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle = true)
            if (currentState == MenuState.VOD_CONTROLS) {
                currentState = MenuState.NONE
            }
        }
    }

    private fun prefetchLiveDvrUrl(channel: ChannelItem) {
        tvLiveDvrPrefetchJob?.cancel()
        tvLiveDvrPrefetchJob = null
        if (!channel.isLive) {
            tvLiveDvrUrl = null
            tvLiveDvrSlug = null
            return
        }
        val slug = channel.slug
        val channelId = activeViewerChannelId ?: channel.id.toLongOrNull()
        tvLiveDvrPrefetchJob = lifecycleScope.launch {
            val resolved = repository.getLiveDvrPlaybackUrl(slug, channelId)
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            val current = allChannels.getOrNull(currentChannelIndex)
            if (current?.slug.equals(slug, ignoreCase = true) && current?.isLive == true) {
                tvLiveDvrUrl = resolved
                tvLiveDvrSlug = slug
            }
        }
    }

    private fun enterTvLiveDvrMode(rewindSeconds: Int = 20) {
        val channel = allChannels.getOrNull(currentChannelIndex) ?: return
        if (!channel.isLive) {
            AppToast.makeText(this, getString(R.string.dvr_not_available), Toast.LENGTH_SHORT).show()
            return
        }
        if (isLiveDvrActive()) {
            tvVodPlaybackController.seekBy(-rewindSeconds * 1000L)
            tvVodPlaybackController.showControls(focusSeekBar = true)
            currentState = MenuState.VOD_CONTROLS
            return
        }
        if (tvLiveDvrLoadJob?.isActive == true) return

        val slug = channel.slug
        val cachedUrl = tvLiveDvrUrl?.takeIf {
            it.isNotBlank() && tvLiveDvrSlug.equals(slug, ignoreCase = true)
        }
        AppToast.makeText(this, getString(R.string.dvr_mode_activating), Toast.LENGTH_SHORT).show()

        tvLiveDvrLoadJob = lifecycleScope.launch {
            val resolvedChannelId = activeViewerChannelId ?: channel.id.toLongOrNull()
            val dvrUrl = cachedUrl ?: repository
                .getLiveDvrPlaybackUrl(slug, resolvedChannelId)
                .getOrNull()
                ?.takeIf { it.isNotBlank() }

            if (coroutineContext[kotlinx.coroutines.Job]?.isActive != true || isFinishing || isDestroyed) return@launch
            val activeChannel = allChannels.getOrNull(currentChannelIndex)
            if (activeChannel == null || !activeChannel.slug.equals(slug, ignoreCase = true) || !activeChannel.isLive) {
                tvLiveDvrLoadJob = null
                return@launch
            }

            if (dvrUrl == null) {
                tvLiveDvrLoadJob = null
                AppToast.makeText(this@PlayerActivity, getString(R.string.dvr_not_available), Toast.LENGTH_SHORT).show()
                return@launch
            }

            tvLiveDvrUrl = dvrUrl
            tvLiveDvrSlug = slug

            DiagnosticLogger.i("TvPlayer", "enterTvLiveDvrMode: slug=$slug rewindSec=$rewindSeconds")
            cancelRevealVideoRunnable()
            vodLoadJob?.cancel()
            vodLoadJob = null
            loadingJob?.cancel()
            loadingJob = null
            zapHandler.removeCallbacksAndMessages(null)
            stopRecoveryPolling()
            stopStabilityWatchdog()
            resetRetryCount()
            hideError()
            refreshHandler.removeCallbacks(activeChannelRefreshRunnable)
            uptimeHandler.removeCallbacks(uptimeRunnable)

            // Disconnect live Pusher chat & viewer session before switching to historical DVR chat replay
            chatConnectJob?.cancel()
            chatConnectJob = null
            clearPendingTvChatBuffer()
            mockChatSource?.stop()
            mockChatSource = null
            chatWebSocket?.disconnect()
            lastSubscribedSlug = null
            activeViewerChannelSlug = null
            activeViewerChannelId = null
            activeViewerLivestreamId = null
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.stopVod()
            }
            chatAdapter?.clearMessages()

            if (::tvChannelProfileOverlay.isInitialized) {
                tvChannelProfileOverlay.hide()
            }
            binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            hideAllOverlays()
            binding.offlineBannerView.visibility = View.GONE
            binding.btnOfflineOpenChannel.visibility = View.GONE
            binding.loadingThumbnailView.visibility = View.GONE
            binding.sidebarLoadingBar.visibility = View.VISIBLE

            isUserPaused = false
            binding.playerView.visibility = View.VISIBLE
            ivsPlayer?.pause()
            appliedLiveHighStabilityBuffer = null
            ivsPlayer?.setRebufferToLive(false)
            ivsPlayer?.setLiveLowLatencyEnabled(false)
            ivsPlayer?.playbackRate = 1.0f

            val startMs = streamCreatedAtMillis ?: activeChannel.startTimeMillis
            val estDurationMs = startMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L
            val estTargetMs = if (estDurationMs > 0L) {
                (estDurationMs - rewindSeconds * 1000L).coerceAtLeast(0L)
            } else {
                0L
            }
            pendingVodResumePos = 0L
            pendingTvDvrRewindSeconds = rewindSeconds
            pendingTvDvrTargetMs = null

            tvVodPlaybackController.startLiveDvr(
                channel = activeChannel,
                streamStartTimeMs = startMs,
                initialPositionMs = estTargetMs,
                knownDurationMs = estDurationMs
            )

            val isoStartTime = startMs?.let { ts ->
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.format(java.util.Date(ts))
            }
            val syntheticDvrVideo = ListChannelVideo(
                id = activeViewerLivestreamId ?: 0L,
                slug = activeChannel.slug,
                channelId = resolvedChannelId,
                createdAt = isoStartTime,
                sessionTitle = activeChannel.title,
                isLive = true,
                startTime = isoStartTime,
                source = dvrUrl,
                duration = estDurationMs.takeIf { it > 0L },
                language = activeChannel.language,
                viewerCount = activeChannel.viewerCount,
                thumbnail = null,
                views = null,
                video = null,
                channel = null,
                categories = null
            )

            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = isChatVisible,
                    isPipMode = isPipMode,
                    isActivityStarted = isActivityStarted
                )
                tvVodChatReplayController.bindVod(
                    video = syntheticDvrVideo,
                    channel = activeChannel,
                    playbackUrl = dvrUrl,
                    initialOffsetMs = estTargetMs
                )
            }

            currentState = if (tvVodPlaybackController.isControlsVisible) {
                MenuState.VOD_CONTROLS
            } else {
                MenuState.NONE
            }

            awaitPlayerSurfaceReady()
            if (isFinishing || isDestroyed) {
                tvLiveDvrLoadJob = null
                return@launch
            }
            onNewPlaybackSourceLoading(liveSlug = null)
            ivsPlayer?.load(Uri.parse(dvrUrl))
            ivsPlayer?.play()
            tvLiveDvrLoadJob = null
        }
    }

    private fun applyPendingTvDvrSeekIfNeeded(durationOverrideMs: Long? = null) {
        if (!isLiveDvrActive()) return
        if (pendingTvDvrRewindSeconds <= 0 && pendingTvDvrTargetMs == null) return
        val effectiveDuration = durationOverrideMs?.takeIf { it > 0L } ?: (ivsPlayer?.duration ?: 0L)
        val targetMs = TvVodScrubPolicy.resolveInitialDvrSeekMs(
            durationMs = effectiveDuration,
            rewindSeconds = pendingTvDvrRewindSeconds,
            explicitTargetMs = pendingTvDvrTargetMs
        ) ?: return

        pendingTvDvrRewindSeconds = 0
        pendingTvDvrTargetMs = null
        try {
            ivsPlayer?.seekTo(targetMs)
        } catch (_: Exception) {}
        tvVodPlaybackController.onExternalSeekApplied(targetMs, effectiveDuration)
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.onExplicitSeek(targetMs)
        }
    }

    private fun returnToLiveFromTvDvr(automatic: Boolean = false) {
        if (!isLiveDvrActive()) return
        if (!automatic) {
            AppToast.makeText(this, getString(R.string.returning_to_live), Toast.LENGTH_SHORT).show()
        }
        DiagnosticLogger.i("TvPlayer", "returnToLiveFromTvDvr: automatic=$automatic slug=${allChannels.getOrNull(currentChannelIndex)?.slug}")
        playCurrentChannel(useZapDelay = false, showInfo = !automatic)
    }

    private fun playVodInTv(video: ListChannelVideo, channel: ChannelItem, startTimeMs: Long = 0L) {
        DiagnosticLogger.i("TvPlayer", "playVodInTv: slug=${channel.slug} videoId=${video.id}")
        cancelRevealVideoRunnable()
        vodLoadJob?.cancel()
        tvLiveDvrLoadJob?.cancel()
        tvLiveDvrLoadJob = null
        pendingTvDvrRewindSeconds = 0
        pendingTvDvrTargetMs = null
        loadingJob?.cancel()
        loadingJob = null
        zapHandler.removeCallbacksAndMessages(null)
        stopRecoveryPolling()
        stopStabilityWatchdog()
        resetRetryCount()
        hideError()
        refreshHandler.removeCallbacks(activeChannelRefreshRunnable)
        uptimeHandler.removeCallbacks(uptimeRunnable)

        // Stop live chat & viewer watch-time WebSockets
        chatConnectJob?.cancel()
        chatConnectJob = null
        clearPendingTvChatBuffer()
        mockChatSource?.stop()
        mockChatSource = null
        chatWebSocket?.disconnect()
        lastSubscribedSlug = null
        activeViewerChannelSlug = null
        activeViewerChannelId = null
        activeViewerLivestreamId = null
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.disconnect()
        }
        // Preserve isChatVisible across Live->VOD and VOD->VOD transitions; stop prior VOD replay and clear live messages.
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.stopVod()
        }
        chatAdapter?.clearMessages()

        // Hide profile overlay, banners, and menus
        if (::tvChannelProfileOverlay.isInitialized) {
            tvChannelProfileOverlay.hide()
        }
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        hideAllOverlays()
        binding.offlineBannerView.visibility = View.GONE
        binding.btnOfflineOpenChannel.visibility = View.GONE
        binding.loadingThumbnailView.visibility = View.GONE
        binding.sidebarLoadingBar.visibility = View.VISIBLE

        vodLoadJob = lifecycleScope.launch {
            var resolvedVideo = video
            var source = video.source?.takeIf { it.isNotBlank() }
            if (source == null) {
                val channelId = video.channelId?.takeIf { it > 0L }
                    ?: channel.id.toLongOrNull()?.takeIf { it > 0L }
                val videoUuid = video.video?.uuid?.takeIf { it.isNotBlank() } ?: video.id.toString()
                val fetchedSource = repository
                    .resolveVideoPlaybackUrl(channelId, videoUuid, channel.slug)
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                if (fetchedSource != null) {
                    source = fetchedSource
                    resolvedVideo = video.copy(source = fetchedSource)
                }
            }

            val playbackSource = source?.takeIf { it.isNotBlank() }
            if (playbackSource == null) {
                DiagnosticLogger.w("TvPlayer", "playVodInTv: missing source for slug=${channel.slug} videoId=${video.id}")
                vodLoadJob = null
                if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isActive) {
                    tvVodPlaybackController.stopVod()
                }
                binding.sidebarLoadingBar.visibility = View.GONE
                AppToast.makeText(
                    this@PlayerActivity,
                    getString(R.string.error_network_unavailable),
                    Toast.LENGTH_SHORT
                ).show()
                openChannelProfile(channel)
                return@launch
            }

            isUserPaused = false
            binding.playerView.visibility = View.VISIBLE
            ivsPlayer?.pause()
            appliedLiveHighStabilityBuffer = null
            ivsPlayer?.setRebufferToLive(false)
            ivsPlayer?.setLiveLowLatencyEnabled(false)
            ivsPlayer?.playbackRate = 1.0f

            val savedResumePos = tvVodPlaybackController.startVod(resolvedVideo, channel)
            pendingVodResumePos = if (startTimeMs > 0L) startTimeMs else savedResumePos
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = isChatVisible,
                    isPipMode = isPipMode,
                    isActivityStarted = isActivityStarted
                )
                tvVodChatReplayController.bindVod(
                    video = resolvedVideo,
                    channel = channel,
                    playbackUrl = playbackSource,
                    initialOffsetMs = pendingVodResumePos
                )
            }
            currentState = if (tvVodPlaybackController.isControlsVisible) {
                MenuState.VOD_CONTROLS
            } else {
                MenuState.NONE
            }

            awaitPlayerSurfaceReady()
            if (isFinishing || isDestroyed) return@launch
            DiagnosticLogger.i("TvPlayer", "playVodInTv: loading VOD slug=${channel.slug} videoId=${resolvedVideo.id} resumeMs=$pendingVodResumePos")
            onNewPlaybackSourceLoading(liveSlug = null)
            ivsPlayer?.load(Uri.parse(playbackSource))
            ivsPlayer?.play()
        }
    }
    
    private fun toggleStats() {
        isStatsVisible = !isStatsVisible
        binding.statsOverlay.visibility = if (isStatsVisible) View.VISIBLE else View.GONE
        if (isStatsVisible) {
            startStatsUpdate()
        } else {
            stopStatsUpdate()
        }
    }
    
    private val statsRunnable = object : Runnable {
        override fun run() {
            updateStats()
            if (isStatsVisible) {
                statsHandler.postDelayed(this, 1000L)
            }
        }
    }
    
    private fun startStatsUpdate() {
        statsHandler.removeCallbacks(statsRunnable)
        statsHandler.post(statsRunnable)
    }
    
    private fun stopStatsUpdate() {
        statsHandler.removeCallbacks(statsRunnable)
    }
    
    private fun updateStats() {
        val player = ivsPlayer ?: return
        val quality = player.quality
        val stats = player.statistics

        val resolution = "${quality.width}x${quality.height}"
        val rawBitrate = stats.videoBitRate.toDouble()
        val bitrate = String.format("%.2f Mbps", rawBitrate / 1000000.0)
        val frameRate = stats.frameRate.toString()
        val decoded = stats.decodedFrames.toLong()
        val dropped = stats.droppedFrames.toLong()
        val rendered = stats.renderedFrames.toLong()
        
        val dropPercent = if (decoded > 0) String.format("%.2f%%", (dropped.toDouble() / (decoded + dropped).toDouble()) * 100.0) else "0.00%"
        val latency = String.format("%.2fs", player.liveLatency / 1000.0)
        
        // Calculate buffer health: bufferedPosition - current position
        val bufferMs = player.bufferedPosition - player.position
        val buffer = String.format("%.2fs", (if (bufferMs > 0) bufferMs else 0L) / 1000.0)
        
        val yesStr = getString(R.string.yes)
        val noStr = getString(R.string.no)

        val content = """
            ${getString(R.string.stat_resolution)}:      $resolution
            ${getString(R.string.stat_fps)}:             $frameRate fps
            ${getString(R.string.stat_bitrate)}:         $bitrate
            ${getString(R.string.stat_codec)}:           H.264
            
            ${getString(R.string.stat_dropped_frames)}:  $dropped / $decoded ($dropPercent)
            ${getString(R.string.stat_decoded_frames)}:  $decoded
            ${getString(R.string.stat_rendered_frames)}: $rendered
            
            ${getString(R.string.stat_buffer_health)}:   $buffer
            ${getString(R.string.stat_latency)}:         $latency
            ${getString(R.string.stat_playback_rate)}:   ${player.playbackRate}x
            
            ${getString(R.string.stat_ready_state)}:     ${player.state}
            ${getString(R.string.stat_volume)}:          ${(player.volume * 100).toInt()}%
            ${getString(R.string.stat_muted)}:           ${if (player.isMuted) yesStr else noStr}
        """.trimIndent()
        
        binding.statsContent.text = content
    }
    
    private fun initializeIVSPlayer() {
        binding.playerView.setControlsEnabled(false)
        // Set initial video format to match isFitToScreen variable
        binding.playerView.resizeMode = if (isFitToScreen) {
            com.amazonaws.ivs.player.ResizeMode.FILL
        } else {
            com.amazonaws.ivs.player.ResizeMode.FIT
        }
        // Disable auto-pause when surface visibility changes (for PIP support)
        ivsPlayer = binding.playerView.player
        ivsPlayer?.setAutoQualityMode(true)
        ivsPlayer?.playbackRate = 1.0f
        appliedLiveHighStabilityBuffer = null
        applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle = true)
        
        ivsPlayer?.addListener(object : Player.Listener() {
            override fun onStateChanged(state: Player.State) {
                DiagnosticLogger.i(
                    "TvPlayer",
                    "onStateChanged: state=$state vod=${isVodPlaybackActive()} slug=${allChannels.getOrNull(currentChannelIndex)?.slug}"
                )
                // Force hide any sub-views (like IVS's own ProgressBar)
                if (state == Player.State.BUFFERING) {
                    binding.playerView.visibility = View.VISIBLE
                    hideInternalSpinners(binding.playerView)
                    binding.sidebarLoadingBar.visibility = View.VISIBLE
                    stopStabilityWatchdog()
                    scheduleTvBufferingStallWatchdog(resetStart = true)
                } else if (state == Player.State.PLAYING) {
                    binding.playerView.visibility = View.VISIBLE
                    binding.offlineBannerView.visibility = View.GONE
                    binding.btnOfflineOpenChannel.visibility = View.GONE
                    binding.sidebarLoadingBar.visibility = View.GONE
                    cancelTvStallTimers(clearBufferingStart = true)
                    setTvKeepScreenOn(true)
                    scheduleTvStallBackoffReset()

                    if (isLiveDvrActive()) {
                        applyPendingTvDvrSeekIfNeeded()
                    } else if (isVodPlaybackActive() && pendingVodResumePos > 0L) {
                        val seekPos = pendingVodResumePos
                        pendingVodResumePos = 0L
                        try {
                            ivsPlayer?.seekTo(seekPos)
                        } catch (_: Exception) {}
                        if (::tvVodChatReplayController.isInitialized) {
                            tvVodChatReplayController.onExplicitSeek(seekPos)
                        }
                    }
                    
                    // Check Manual Quality / Mobile Data ABR Limit once new source manifest is available
                    waitingForSourceManifest = false
                    val isMetered = isMobileDataActive()
                    applyQualityPolicyForCurrentSource(isMetered)
                    lastIsMobile = isMetered

                    hideError()
                    resetRetryCount()
                    if (!isVodPlaybackActive()) {
                        startStabilityWatchdog()
                    }
                    
                    // Start background audio service immediately when playback starts (like a music player)
                    // This prevents audio interruption when screen is locked
                    // Start background audio service if enabled
                    if (!isBackgroundAudioEnabled && prefs.backgroundAudioEnabled && !isTvDevice()) {
                        isBackgroundAudioEnabled = true
                        startBackgroundPlayback()
                    }
                    
                    // Give the player a short window (100ms) to swap the first frame into the surface
                    // before hiding the blurred loading cover, avoiding previous-channel ghost frames
                    cancelRevealVideoRunnable()
                    val runnable = Runnable {
                        revealVideoRunnable = null
                        if (ivsPlayer?.state == Player.State.PLAYING) {
                            binding.loadingThumbnailView.visibility = View.GONE
                        }
                    }
                    revealVideoRunnable = runnable
                    revealVideoHandler.postDelayed(runnable, 100L)
                } else if (state == Player.State.READY) {
                    binding.playerView.visibility = View.VISIBLE
                    binding.sidebarLoadingBar.visibility = View.GONE
                    stopStabilityWatchdog()
                    cancelTvStallTimers(clearBufferingStart = true)
                    setTvKeepScreenOn(true)
                    waitingForSourceManifest = false
                    val isMetered = isMobileDataActive()
                    applyQualityPolicyForCurrentSource(isMetered)
                    lastIsMobile = isMetered
                    if (isLiveDvrActive()) {
                        applyPendingTvDvrSeekIfNeeded()
                    } else if (isVodPlaybackActive() && pendingVodResumePos > 0L) {
                        val seekPos = pendingVodResumePos
                        pendingVodResumePos = 0L
                        try {
                            ivsPlayer?.seekTo(seekPos)
                        } catch (_: Exception) {}
                        if (::tvVodChatReplayController.isInitialized) {
                            tvVodChatReplayController.onExplicitSeek(seekPos)
                        }
                    }
                } else if (state == Player.State.ENDED) {
                    cancelRevealVideoRunnable()
                    stopStabilityWatchdog()
                    cancelTvStallTimers(clearBufferingStart = true)
                    if (PlayerStallPolicy.shouldClearKeepScreenOn(
                            state = PlayerStallPolicy.PlaybackState.ENDED,
                            stalledDurationMs = 0L,
                            screenOffWhenStalledEnabled = prefs.screenOffWhenStalledEnabled
                        )
                    ) {
                        setTvKeepScreenOn(false)
                    }
                    if (isLiveDvrActive()) {
                        returnToLiveFromTvDvr(automatic = true)
                        return
                    }
                    if (isVodPlaybackActive()) {
                        tvVodPlaybackController.onVodEnded()
                        currentState = MenuState.VOD_CONTROLS
                        updatePictureInPictureParams()
                        updateMediaSessionState()
                        return
                    }
                    allChannels.getOrNull(currentChannelIndex)?.let { updateChannelUIForOffline(it) }
                    startRecoveryPolling()
                } else {
                    stopStabilityWatchdog()
                    cancelTvStallTimers(clearBufferingStart = true)
                    if (PlayerStallPolicy.shouldClearKeepScreenOn(
                            state = PlayerStallPolicy.PlaybackState.IDLE,
                            stalledDurationMs = 0L,
                            screenOffWhenStalledEnabled = prefs.screenOffWhenStalledEnabled
                        )
                    ) {
                        setTvKeepScreenOn(false)
                    }
                }
                // Update PIP and Notification controls when state changes
                updatePictureInPictureParams()
                updateMediaSessionState()
            }
            override fun onError(exception: PlayerException) {
                cancelTvStallTimers(clearBufferingStart = true)
                DiagnosticLogger.e(
                    "TvPlayer",
                    "onError: code=${exception.code} vod=${isVodPlaybackActive()} slug=${allChannels.getOrNull(currentChannelIndex)?.slug} msg=${exception.message}",
                    exception
                )
                if (isLiveDvrActive()) {
                    binding.sidebarLoadingBar.visibility = View.GONE
                    Log.e(TAG, "Live DVR playback error: ${exception.message}")
                    AppToast.makeText(
                        this@PlayerActivity,
                        getString(R.string.dvr_not_available),
                        Toast.LENGTH_SHORT
                    ).show()
                    returnToLiveFromTvDvr(automatic = true)
                    return
                }
                if (isVodPlaybackActive()) {
                    binding.sidebarLoadingBar.visibility = View.GONE
                    Log.e(TAG, "VOD playback error: ${exception.message}")
                    AppToast.makeText(
                        this@PlayerActivity,
                        getString(R.string.error_network_unavailable),
                        Toast.LENGTH_SHORT
                    ).show()
                    return
                }
                scheduleRetry()
            }
            override fun onQualityChanged(quality: Quality) {
                // Resolution Badge (deduplicated to avoid redundant layout passes during ABR steps)
                val qText = TvPlaybackAbrPolicy.formatQualityBadge(quality.width, quality.height)
                if (qText != null) {
                    if (binding.qualityBadge.text?.toString() != qText) {
                        binding.qualityBadge.text = qText
                    }
                    if (binding.qualityBadge.visibility != View.VISIBLE) {
                        binding.qualityBadge.visibility = View.VISIBLE
                    }
                } else {
                    if (binding.qualityBadge.visibility != View.GONE) {
                        binding.qualityBadge.visibility = View.GONE
                    }
                }

                // FPS Badge
                val fpsVisibility = if (quality.framerate > 0 && qText != null) View.VISIBLE else View.GONE
                val fpsText = String.format("%.0f FPS", quality.framerate)
                if (binding.fpsBadge.text?.toString() != fpsText) {
                    binding.fpsBadge.text = fpsText
                }
                if (binding.fpsBadge.visibility != fpsVisibility) {
                    binding.fpsBadge.visibility = fpsVisibility
                }
            }
            override fun onCue(cue: Cue) {}
            override fun onDurationChanged(duration: Long) {
                if (duration > 0L) {
                    runOnUiThread {
                        if (isLiveDvrActive()) {
                            applyPendingTvDvrSeekIfNeeded(durationOverrideMs = duration)
                        }
                    }
                }
            }
            override fun onMetadata(type: String, data: ByteBuffer) {
                // Optimization: Parse metadata on a background thread to avoid UI jank
                val dataCopy = data.duplicate()
                lifecycleScope.launch(Dispatchers.Default) {
                    try {
                        val metadataString = java.nio.charset.StandardCharsets.UTF_8.decode(dataCopy).toString()
                        if (metadataString.trim().startsWith("{")) {
                            val json = org.json.JSONObject(metadataString)
                            
                            // 1. Sync System Clock with Server Time
                            val serverTimeSec = when {
                                json.has("X-SERVER-TIME") -> json.optDouble("X-SERVER-TIME", 0.0)
                                json.has("X-TIMESTAMP") -> json.optDouble("X-TIMESTAMP", 0.0)
                                else -> 0.0
                            }
                            
                            var serverTimeFromDate = 0L
                            if (json.has("START-DATE")) {
                                parseIsoDate(json.getString("START-DATE"))?.let { serverTimeFromDate = it }
                            }
                            
                            val finalServerTimeMillis = if (serverTimeSec > 0) (serverTimeSec * 1000).toLong() else serverTimeFromDate
                            
                            if (finalServerTimeMillis > 0) {
                                serverClockOffset = finalServerTimeMillis - System.currentTimeMillis()
                            }
                            
                            // 2. Direct Uptime Update
                            val streamTime = when {
                                json.has("STREAM-TIME") -> json.optDouble("STREAM-TIME", -1.0)
                                json.has("X-STREAM-TIME") -> json.optDouble("X-STREAM-TIME", -1.0)
                                else -> -1.0
                            }
                            
                            if (streamTime >= 0.0) {
                                withContext(Dispatchers.Main) {
                                    binding.streamTimeBadge.text = formatStreamTime(streamTime.toLong())
                                    binding.streamTimeBadge.visibility = View.VISIBLE
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("PlayerActivity", "Metadata parse error", e)
                    }
                }
            }
            override fun onRebuffering() {
                if (isVodPlaybackActive()) return
                ivsPlayer?.let { player ->
                    if (player.playbackRate > TvPlaybackAbrPolicy.CATCH_UP_RATE_NORMAL) {
                        player.playbackRate = TvPlaybackAbrPolicy.CATCH_UP_RATE_NORMAL
                    }
                }
                val nowMs = SystemClock.elapsedRealtime()
                recentRebufferTimestampsMs.add(nowMs)
                val recentCount = TvPlaybackAbrPolicy.pruneAndCountRecentRebuffers(
                    recentRebufferTimestampsMs,
                    nowMs
                )
                if (!isSessionPromotedToHighStability &&
                    TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(
                        isMeteredHotspot = isMobileDataActive(),
                        recentRebufferCount = recentCount
                    )
                ) {
                    isSessionPromotedToHighStability = true
                    DiagnosticLogger.i(
                        "TvPlayer",
                        "Deferring high-stability buffer settings until next load (recentRebuffers=$recentCount)"
                    )
                    // IVS restarts a playing stream if low latency changes. The watchdog already
                    // respects the session flag. Apply the new buffer profile before the next load.
                }
            }
            override fun onSeekCompleted(position: Long) {
                runOnUiThread {
                    if (isVodPlaybackActive() && ::tvVodChatReplayController.isInitialized) {
                        tvVodChatReplayController.onSeekCompleted(position)
                    }
                }
            }
            override fun onVideoSizeChanged(width: Int, height: Int) {}
            override fun onAnalyticsEvent(name: String, properties: String) {}
        })
    }




    
    private fun loadInitialChannels(cursor: String? = null, hopCount: Int = 0) {
        if (cursor == null) {
            nextCursor = null
            initialChannelsJob?.cancel()
        }
        val languages = prefs.streamLanguages.toList().takeIf { it.isNotEmpty() }
        initialChannelsJob = lifecycleScope.launch {
            val result: Result<ChannelListData> = if (currentListMode == ListMode.FOLLOWING && prefs.authToken != null) {
                val preloadedFollowing = if (cursor == null && hopCount == 0) {
                    PreloadCache.followingStreams?.takeIf { it.isNotEmpty() }?.let { streams ->
                        val cachedCursor = PreloadCache.followingStreamsNextCursor
                        PreloadCache.followingStreams = null
                        PreloadCache.followingStreamsNextCursor = null
                        ChannelListData(streams, cachedCursor)
                    }
                } else null
                if (preloadedFollowing != null) {
                    Result.success(preloadedFollowing)
                } else {
                    repository.getFollowingLiveStreams(prefs.authToken!!, cursor)
                }
            } else {
                val preloadedFeatured = if (cursor == null && hopCount == 0 && prefs.globalSortMode == "featured") {
                    PreloadCache.featuredStreams?.also {
                        PreloadCache.featuredStreams = null
                    }
                } else null
                if (preloadedFeatured != null) {
                    Result.success(preloadedFeatured)
                } else {
                    repository.getFilteredLiveStreams(languages, cursor, prefs.globalSortMode)
                }
            }

            result.onSuccess { data: ChannelListData ->
                val filtered = data.channels.filter { !prefs.isCategoryBlocked(it.categoryName) }
                nextCursor = data.nextCursor
                if (filtered.isNotEmpty()) {
                    allChannels.clear()
                    allChannels.addAll(filtered)
                    
                    // On initial load, prefer the first live non-mature channel if mature warning is active
                    currentChannelIndex = 0
                    if (TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(prefs.hideMatureWarning, isMatureAcceptedForSession)) {
                        val firstLiveNonMature = allChannels.indexOfFirst { it.isLive && !it.isMature }
                        val firstNonMature = allChannels.indexOfFirst { !it.isMature }
                        if (firstLiveNonMature != -1) {
                            currentChannelIndex = firstLiveNonMature
                        } else if (firstNonMature != -1) {
                            currentChannelIndex = firstNonMature
                        }
                    } else {
                        val firstLive = allChannels.indexOfFirst { it.isLive }
                        if (firstLive != -1) {
                            currentChannelIndex = firstLive
                        }
                    }
                
                    channelSidebarAdapter?.replaceChannels(allChannels, currentChannelIndex, nextCursor != null)
                    playCurrentChannel(useZapDelay = false)
                    if (currentState != MenuState.MATURE_WARNING) {
                        showInfoOverlay() // Show info for the first channel automatically
                    }
                } else if (data.nextCursor != null && currentListMode == ListMode.GLOBAL && hopCount < 3) {
                    loadInitialChannels(cursor = data.nextCursor, hopCount = hopCount + 1)
                } else {
                    showError(getString(R.string.list_empty))
                }
            }.onFailure {
                showError(getString(R.string.channels_load_failed))
            }
        }
    }

    private fun loadMoreChannels(hopCount: Int = 0) {
        if (currentListMode == ListMode.SEARCH || nextCursor == null) return
        val currentCursor = nextCursor
        val languages = prefs.streamLanguages.toList().takeIf { it.isNotEmpty() }
        lifecycleScope.launch {
            val result = if (currentListMode == ListMode.FOLLOWING && prefs.authToken != null) {
                repository.getFollowingLiveStreams(prefs.authToken!!, currentCursor)
            } else {
                // Use same language logic for pagination
                val resolvedLanguages = if (prefs.globalSortMode == "featured" && (languages == null || languages.isEmpty())) {
                    val currentLang = prefs.language
                    val resolved = if (currentLang == "system") java.util.Locale.getDefault().language else currentLang
                    listOf(resolved)
                } else {
                    languages
                }
                repository.getFilteredLiveStreams(resolvedLanguages, currentCursor, prefs.globalSortMode)
            }

            result.onSuccess { data: ChannelListData ->
                val filtered = data.channels.filter { !prefs.isCategoryBlocked(it.categoryName) }
                val firstNewItemIndex = allChannels.size
                nextCursor = data.nextCursor
                if (filtered.isNotEmpty()) {
                    allChannels.addAll(filtered)
                    channelSidebarAdapter?.addChannels(filtered, nextCursor != null)
                    
                    // Focus on the first newly loaded item
                    binding.sidebarRecyclerView.post {
                        binding.sidebarRecyclerView.scrollToPosition(firstNewItemIndex)
                        binding.sidebarRecyclerView.postDelayed({
                            binding.sidebarRecyclerView.findViewHolderForAdapterPosition(firstNewItemIndex)?.itemView?.requestFocus()
                        }, 100)
                    }
                } else if (nextCursor != null && hopCount < 3) {
                    loadMoreChannels(hopCount = hopCount + 1)
                }
            }
        }
    }
    
    private fun playCurrentChannel(useZapDelay: Boolean = false, showInfo: Boolean = true, keepBanner: Boolean = false, isRetry: Boolean = false) {
        if (allChannels.isEmpty()) return

        stopVodPlaybackIfActive()
        cancelRevealVideoRunnable()
        tvLiveDvrPrefetchJob?.cancel()
        tvLiveDvrPrefetchJob = null
        tvLiveDvrUrl = null
        tvLiveDvrSlug = null

        zapHandler.removeCallbacksAndMessages(null)
        loadingJob?.cancel()
        loadingJob = null
        
        stopRecoveryPolling()
        if (!isRetry) {
            hideError()
            resetRetryCount()
            if (!isTvAutoReloadInFlight) {
                resetTvStallState()
            } else {
                isTvAutoReloadInFlight = false
            }
            recentRebufferTimestampsMs.clear()
            isSessionPromotedToHighStability = false
        } else {
            isTvAutoReloadInFlight = false
            isSessionPromotedToHighStability = true
        }
        
        // Reset refresh timer
        refreshHandler.removeCallbacks(activeChannelRefreshRunnable)
        refreshHandler.postDelayed(activeChannelRefreshRunnable, 30000L)
        
        // Update selection in sidebar
        channelSidebarAdapter?.setCurrentIndex(currentChannelIndex)
        
        // Safety check for index
        if (currentChannelIndex < 0 || currentChannelIndex >= allChannels.size) {
            currentChannelIndex = 0
        }
        
        val channel = allChannels.getOrNull(currentChannelIndex) ?: return
        DiagnosticLogger.i(
            "TvPlayer",
            "playCurrentChannel: slug=${channel.slug} live=${channel.isLive} mature=${channel.isMature} zap=$useZapDelay retry=$isRetry"
        )

        // Mature Content Check: pause active stream and cover SurfaceView with black placeholder
        // without setting playerView = GONE (preserves ANativeWindow Surface for HW decoders like Allwinner H616).
        if (TvMatureGatePolicy.shouldShowMatureWarning(channel.isMature, prefs.hideMatureWarning, isMatureAcceptedForSession)) {
            stopStabilityWatchdog()
            pendingChannelSlug = null
            pendingMatureGateSlug = channel.slug
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }
            ivsPlayer?.pause()
            binding.playerView.visibility = View.VISIBLE
            Glide.with(this).clear(binding.loadingThumbnailView)
            binding.loadingThumbnailView.visibility = View.VISIBLE
            binding.loadingThumbnailView.setImageDrawable(ColorDrawable(Color.BLACK))
            updateChannelUI(channel)
            if (useZapDelay) {
                if (showInfo) showInfoOverlay()
                zapHandler.postDelayed({ showMatureWarning() }, zapDelayMs)
            } else {
                showMatureWarning()
            }
            return
        }

        pendingMatureGateSlug = null
        pendingChannelSlug = if (channel.isLive) channel.slug else null
        lastSafeChannelIndex = currentChannelIndex
        isUserPaused = false
        
        ivsPlayer?.pause()
        // Keep playerView VISIBLE so SurfaceView preserves a valid ANativeWindow Surface for HW decoding;
        // loadingThumbnailView (match_parent, elevation=2dp, black background) fully covers it during load.
        binding.playerView.visibility = View.VISIBLE
        if (!keepBanner) {
            binding.offlineBannerView.visibility = View.GONE
            binding.btnOfflineOpenChannel.visibility = View.GONE
        }
        
        // Reset uptime
        streamCreatedAtMillis = null
        binding.streamTimeBadge.visibility = View.GONE
        uptimeHandler.removeCallbacks(uptimeRunnable)
        
        // Ensure thumbnail is visible as placeholder
        binding.loadingThumbnailView.visibility = View.VISIBLE
        
        // Show Info Overlay so user sees where they are
        updateChannelUI(channel)
        if (showInfo) showInfoOverlay() // Show info immediately on explicit play/list change

        // Connect/Subscribe to channel events (StreamerIsLive) and Chat if needed
        connectToChat(channel.slug)

        if (!channel.isLive) {
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }
            updateChannelUIForOffline(channel)
            return
        }

        // Show thumbnail as placeholder immediately with Blur Effect
        val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
        val thumbUrl = channel.thumbnailUrl ?: defaultThumb
        
        binding.loadingThumbnailView.visibility = View.VISIBLE
        Glide.with(this)
            .load(thumbUrl)
            .apply(RequestOptions.bitmapTransform(BlurTransformation(25, 4)))
            .placeholder(ColorDrawable(Color.BLACK))
            .error(Glide.with(this).load(defaultThumb).apply(RequestOptions.bitmapTransform(BlurTransformation(25, 4))))
            .into(binding.loadingThumbnailView)

        val playAction = Runnable {
            loadingJob?.cancel()
            lastIsMobile = null // Reset network state tracking
            loadingJob = lifecycleScope.launch {
                val fetchedUrl = repository.getStreamUrl(channel.slug).getOrNull()?.takeIf { it.isNotBlank() }
                val resolvedUrl = fetchedUrl ?: channel.getStreamUrl()?.takeIf { it.isNotBlank() }
                if (resolvedUrl != null) {
                    if (isFinishing || isDestroyed ||
                        (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                            !isBackgroundAudioEnabled &&
                            !isPipMode)
                    ) {
                        return@launch
                    }
                    binding.playerView.visibility = View.VISIBLE
                    awaitPlayerSurfaceReady()
                    if (isFinishing || isDestroyed ||
                        (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                            !isBackgroundAudioEnabled &&
                            !isPipMode)
                    ) {
                        return@launch
                    }
                    DiagnosticLogger.i("TvPlayer", "playCurrentChannel: loading stream slug=${channel.slug} fromApi=${fetchedUrl != null}")
                    appliedLiveHighStabilityBuffer = null
                    applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle = true)
                    val isMetered = isMobileDataActive()
                    lastIsMobile = isMetered
                    onNewPlaybackSourceLoading(liveSlug = channel.slug)
                    ivsPlayer?.pause()
                    ivsPlayer?.load(Uri.parse(resolvedUrl))
                    ivsPlayer?.play()
                    prefetchLiveDvrUrl(channel)
                } else {
                    DiagnosticLogger.w("TvPlayer", "playCurrentChannel: stream URL unavailable for ${channel.slug}, scheduling retry")
                    scheduleRetry()
                }
            }
        }

        if (useZapDelay) {
            zapHandler.postDelayed(playAction, zapDelayMs)
        } else {
            playAction.run()
        }
    }
    
    private fun updateChannelUI(channel: ChannelItem) {
        binding.channelName.text = channel.username
        binding.streamTitle.text = channel.title ?: getString(R.string.stream_offline)
        binding.channelNumber.text = String.format("%02d", currentChannelIndex + 1)
        binding.viewerCount.text = formatViewerCount(channel.viewerCount)
        
        // Localized Category Name
        val rawCategory = channel.categoryName ?: getString(R.string.live_stream)
        binding.categoryName.text = CategoryUtils.getLocalizedCategoryName(this, rawCategory, channel.categorySlug)
        
        // Load Profile Image as Bitmap for Notifications & UI
        currentProfileBitmap = null
        Glide.with(this)
            .asBitmap()
            .load(channel.getEffectiveProfilePicUrl())
            .override(256, 256)
            .circleCrop()
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    currentProfileBitmap = resource
                    binding.profileImage.setImageBitmap(resource)
                    // Refresh notification if needed
                    if (isPipMode || isBackgroundAudioEnabled) {
                        updateMediaSessionState()
                    }
                }
                override fun onLoadCleared(placeholder: Drawable?) {
                    currentProfileBitmap = null
                    binding.profileImage.setImageDrawable(placeholder)
                }
            })
        
        // Restore visibility after offline state
        binding.viewerCount.visibility = View.VISIBLE
        binding.categoryName.visibility = View.VISIBLE
        binding.qualityBadge.visibility = View.VISIBLE
        binding.viewerIcon.visibility = View.VISIBLE
        binding.tagContainer.visibility = View.VISIBLE
        
        // Initialize Quality/FPS badges from current player state
        ivsPlayer?.quality?.let { quality ->
            val qText = TvPlaybackAbrPolicy.formatQualityBadge(quality.width, quality.height)
            binding.qualityBadge.text = qText ?: "AUTO"
            binding.fpsBadge.text = String.format("%.0f FPS", quality.framerate)
            binding.fpsBadge.visibility = if (quality.framerate > 0 && qText != null) View.VISIBLE else View.GONE
        } ?: run {
            binding.qualityBadge.text = "AUTO"
            binding.fpsBadge.visibility = View.GONE
        }

        // Update tags
        binding.tagContainer.removeAllViews()
        val tagsToShow = mutableListOf<String>()
        
        // Add language as first tag
        channel.language?.let { code ->
            val langName = getStreamLanguages().find { it.first == code }?.second ?: code.uppercase()
            tagsToShow.add(langName)
        }
        
        // Add other tags
        channel.tags?.let { tagsToShow.addAll(it) }
        
        val tagPalette = ThemeEngine.resolve(this, prefs)
        tagsToShow.forEach { tag ->
            val tagView = LayoutInflater.from(this).inflate(R.layout.item_tag, binding.tagContainer, false) as TextView
            tagView.text = tag
            binding.tagContainer.addView(tagView)
        }
        styleTagViews(tagPalette)

        // Start tag scroll marquee if needed
        startTagMarquee()
        
        // Enable Marquee only while info overlay is visible (avoids perpetual Choreographer invalidation on hidden views)
        setInfoOverlayMarqueeActive(binding.channelInfoOverlay.visibility == View.VISIBLE)

        // Initialize uptime from initial channel data if available
        channel.startTimeMillis?.let {
            streamCreatedAtMillis = it
            updateUptimeDisplay()
        } ?: run {
            binding.streamTimeBadge.visibility = View.GONE
        }
        
        // Ensure MediaSession metadata and state are updated immediately
        updateMediaSessionState()
    }

    // ... formatViewerCount ...

    // ... showInfoOverlay ...

    // ... showQuickMenu ...

    // ... showChannelSidebar ...

    // ... playCurrentChannelInternal ...

    // ... showSidebar ...
    
    // ... setupMatureWarning ...
    
    // ... showMatureWarning ...
    
    // ... hideAllOverlays ...
    
    // ... resetHideTimer ...

    // ... toggleQualityMenu ...
    
    // ... showSettingsSidebar ... (lines 2342-2490)
    
    // Update showFilterSidebar
    private fun showFilterSidebar() {
        // List of categories (slugs or common names)
        val categories = listOf(
            "Just Chatting", "Knight Online", "Pools, Hot Tubs & Bikinis", "Counter-Strike 2", 
            "League of Legends", "Grand Theft Auto V", "Slots & Casino", 
            "Art", "Music", "Sports"
        )
        
        val items = categories.map { cat -> 
            // Display localized name, but save/check using the original English name/Slug
            val displayName = CategoryUtils.getLocalizedCategoryName(this, cat, null)
            SelectionItem(cat, displayName, prefs.isCategoryBlocked(cat), cat, showCheckbox = true) 
        }
        
        // Pass animate = false if already in settings_sub context to prevent flicker
        val shouldAnimate = sidebarContext != "settings_sub"
        
        showSidebar(getString(R.string.sidebar_title_filter_hide), items, "settings_sub", shouldAnimate, initialFocusId = lastSubSettingsFocusId ?: items.firstOrNull()?.id) { item ->
            lastSubSettingsFocusId = item.id
            // Toggle blocking
            val isBlocked = prefs.isCategoryBlocked(item.id)
            if (isBlocked) prefs.removeBlockedCategory(item.id) else prefs.addBlockedCategory(item.id)
            
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.toggleItemSelection(item.id)
        }
    }

    private fun formatViewerCount(count: Int): String {
        val ltrMark = "\u200E"
        return when {
            count >= 1000000 -> ltrMark + String.format("%.1fM", count / 1000000.0)
            count >= 1000 -> ltrMark + String.format("%.1fK", count / 1000.0)
            else -> ltrMark + count.toString()
        }
    }

    private fun showInfoOverlay() {
        if (TvQrLoginStateMachine.shouldSuppressInfoOverlay(currentState.name)) return
        hideHandler.removeCallbacks(hideRunnable)

        val wasShowingInfo = currentState == MenuState.INFO &&
            binding.channelInfoOverlay.visibility == View.VISIBLE

        // Don't close sidebar/drawer for info overlay, they can coexist
        val isMenuOpen = currentState == MenuState.SIDEBAR || currentState == MenuState.DRAWER
        if (!isMenuOpen && currentState != MenuState.INFO) {
            hideAllOverlays()
        }

        // Cancel any in-flight hide animation and its stale GONE end action before revealing
        binding.channelInfoOverlay.animate().withEndAction(null).cancel()
        binding.channelInfoOverlay.visibility = View.VISIBLE
        setInfoOverlayMarqueeActive(true)
        binding.channelInfoOverlay.translationX = 0f

        uptimeHandler.removeCallbacks(uptimeRunnable)
        uptimeHandler.post(uptimeRunnable)

        if (wasShowingInfo) {
            if (prefs.animationsEnabled &&
                (binding.channelInfoOverlay.translationY != 0f || binding.channelInfoOverlay.alpha < 1f)
            ) {
                binding.channelInfoOverlay.animate()
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(180)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .withEndAction(null)
                    .start()
            } else {
                binding.channelInfoOverlay.translationY = 0f
                binding.channelInfoOverlay.alpha = 1f
            }
        } else if (prefs.animationsEnabled) {
            binding.channelInfoOverlay.translationY = 36.toPx()
            binding.channelInfoOverlay.alpha = 0f
            binding.channelInfoOverlay.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(240)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction(null)
                .start()
        } else {
            binding.channelInfoOverlay.translationY = 0f
            binding.channelInfoOverlay.alpha = 1f
        }

        // Only change state if we are not in a menu (Sidebar/Drawer has higher priority for keys)
        if (!isMenuOpen) {
            currentState = MenuState.INFO
        }
        resetHideTimer()
    }

    private fun getVisibleQuickMenuButtons(): List<View> {
        val visible = mutableListOf<View>()
        for (i in 0 until binding.quickMenuOverlay.childCount) {
            val child = binding.quickMenuOverlay.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.isFocusable) {
                visible.add(child)
            }
        }
        return visible
    }

    private fun showQuickMenu() {
        hideHandler.removeCallbacks(hideRunnable) 
        hideAllOverlays()
        binding.quickMenuOverlay.visibility = View.VISIBLE
        // No bringToFront, rely on XML elevation (10dp)
        
        currentState = MenuState.QUICK_MENU
        
        // Quality available only for live streams
        val currentChannel = allChannels.getOrNull(currentChannelIndex)
        val isLive = currentChannel?.isLive == true
        
        binding.btnChannelsQuick.visibility = View.VISIBLE
        binding.btnQuickMenuChannel.visibility = if (currentChannel != null) View.VISIBLE else View.GONE
        binding.btnRewindQuick.visibility = if (isLive) View.VISIBLE else View.GONE
        binding.btnQualityQuick.visibility = if (isLive) View.VISIBLE else View.GONE
        binding.btnStatsQuick.visibility = if (isLive) View.VISIBLE else View.GONE
        binding.btnRefreshQuick.visibility = View.VISIBLE
        binding.btnDailyRewardQuick.visibility = View.VISIBLE
        binding.btnSettingsQuick.visibility = View.VISIBLE
        binding.btnMobileUiQuick.visibility = View.VISIBLE
        
        // Show PIP button: Always on TV, only for "Manual" mode on Mobile
        val showPipButton = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && 
                           (isTvDevice() || !prefs.autoPipEnabled)
        binding.btnPipQuick.visibility = if (showPipButton) View.VISIBLE else View.GONE
        
        // Dynamically link Left/Right focus across visible quick menu buttons
        val visibleButtons = getVisibleQuickMenuButtons()
        visibleButtons.forEachIndexed { index, button ->
            button.nextFocusLeftId = if (index > 0) visibleButtons[index - 1].id else button.id
            button.nextFocusRightId = if (index < visibleButtons.lastIndex) visibleButtons[index + 1].id else button.id
        }
        
        val targetButton = when {
            isLive && binding.btnQualityQuick.visibility == View.VISIBLE -> binding.btnQualityQuick
            binding.btnRefreshQuick.visibility == View.VISIBLE -> binding.btnRefreshQuick
            else -> visibleButtons.firstOrNull()
        }
        
        binding.quickMenuOverlay.animate().withEndAction(null).cancel()
        if (prefs.animationsEnabled) {
            binding.quickMenuOverlay.translationY = 36.toPx()
            binding.quickMenuOverlay.alpha = 0f
            binding.quickMenuOverlay.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(240)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .withEndAction {
                    if (currentState == MenuState.QUICK_MENU) {
                        targetButton?.requestFocus()
                    }
                }
                .start()
        } else {
            binding.quickMenuOverlay.translationY = 0f
            binding.quickMenuOverlay.alpha = 1f
            targetButton?.requestFocus()
        }
    }

    private fun showChannelSidebar(requestFocus: Boolean = true) {
        hideHandler.removeCallbacks(hideRunnable)
        
        // Auto-hide chat when sidebar is opened (for mobile usability)
        if (isChatVisible) {
            hideChat()
        }
        
        // Hide only non-menu overlays
        binding.quickMenuOverlay.visibility = View.GONE
        binding.channelInfoOverlay.visibility = View.GONE
        setInfoOverlayMarqueeActive(false)
        binding.qualityPopup.visibility = View.GONE
        binding.searchPanel.visibility = View.GONE
        
        sidebarContext = "channels"
        binding.sidebarTitle.text = getString(R.string.sidebar_channels)
        
        val drawerWidth = drawerWidthPx()
        val isDrawerVisible = binding.drawerPanel.visibility == View.VISIBLE
        val targetX = if (isDrawerVisible) drawerWidth else 0f
        
        channelSidebarAdapter?.setCurrentIndex(currentChannelIndex)
        
        if (prefs.animationsEnabled) {
            binding.sidebarMenu.translationX = targetX - 100f
            binding.sidebarMenu.alpha = 0f
            binding.menuScrim.alpha = binding.menuScrim.alpha // Keep current alpha if already visible
        } else {
            binding.sidebarMenu.translationX = targetX
            binding.sidebarMenu.alpha = 1f
            binding.menuScrim.alpha = 1f
        }
        
        binding.sidebarMenu.visibility = View.VISIBLE
        binding.menuScrim.visibility = View.VISIBLE
        currentState = MenuState.SIDEBAR
        isChannelMenu = true
        
        if (prefs.animationsEnabled) {
            binding.sidebarMenu.animate().translationX(targetX).alpha(1f).setDuration(200).start()
            binding.menuScrim.animate().withEndAction(null).alpha(1f).setDuration(200).start()
        }

        binding.sidebarRecyclerView.apply {
            if (adapter != channelSidebarAdapter) adapter = channelSidebarAdapter
            
            val lm = layoutManager as? LinearLayoutManager
            lm?.scrollToPositionWithOffset(currentChannelIndex, 200)
            
            if (requestFocus) {
                post {
                    if (currentState != MenuState.SIDEBAR) return@post
                    val vh = findViewHolderForAdapterPosition(currentChannelIndex)
                    if (vh != null) {
                        vh.itemView.requestFocus()
                    } else {
                        postDelayed({
                            if (currentState != MenuState.SIDEBAR) return@postDelayed
                            findViewHolderForAdapterPosition(currentChannelIndex)?.itemView?.requestFocus()
                        }, 50)
                    }
                }
            }
        }
    }

    private fun playCurrentChannelInternal() {
        // From sidebar, don't show info as sidebar is already open/closing
        playCurrentChannel(useZapDelay = false, showInfo = false)
    }

    private fun showSidebar(title: String, items: List<SelectionItem>, context: String, animate: Boolean = true, initialFocusId: String? = null, onFocused: ((SelectionItem) -> Unit)? = null, onSelected: (SelectionItem) -> Unit) {
        hideHandler.removeCallbacks(hideRunnable)
        if (sidebarContext != context) hideAllOverlays() // Only hide if context changed to prevent flicker
        
        sidebarContext = context
        binding.sidebarTitle.text = title
        
        // Preserve scroll position if refreshing same context
        val layoutManager = binding.sidebarRecyclerView.layoutManager as? LinearLayoutManager
        val savedState = if (!animate && currentState == MenuState.SIDEBAR) layoutManager?.onSaveInstanceState() else null

        val drawerWidth = drawerWidthPx()
        val targetX = if (binding.drawerPanel.visibility == View.VISIBLE) drawerWidth else 0f

        if (animate && prefs.animationsEnabled) {
            binding.sidebarMenu.translationX = targetX - 100f
            binding.sidebarMenu.alpha = 0f
            binding.sidebarMenu.animate().translationX(targetX).alpha(1f).setDuration(300).start()
            
            binding.menuScrim.animate().cancel()
            binding.menuScrim.alpha = 0f
            binding.menuScrim.animate().withEndAction(null).alpha(1f).setDuration(300).start()
        } else {
            binding.sidebarMenu.translationX = targetX
            binding.sidebarMenu.alpha = 1f
            binding.menuScrim.alpha = 1f
        }
        
        binding.sidebarMenu.visibility = View.VISIBLE
        binding.menuScrim.visibility = View.VISIBLE
        
        currentState = MenuState.SIDEBAR
        isChannelMenu = false
        val effectiveFocusId = initialFocusId
            ?: items.firstOrNull { it.isSelected && !it.isHeader }?.id
            ?: items.firstOrNull { !it.isHeader }?.id
        binding.sidebarRecyclerView.apply {
            val currentAdapter = this.adapter as? GenericSelectionAdapter
            val isRefresh = !animate && sidebarContext == context && currentAdapter != null
            
            if (!isRefresh) {
                this.layoutManager = LinearLayoutManager(this@PlayerActivity)
                val accentColor = ThemeEngine.resolve(this@PlayerActivity, prefs).accent
                this.adapter = GenericSelectionAdapter(items, accentColor, onFocused) { onSelected(it) }
            } else {
                currentAdapter?.updateItems(items)
                // Critical: Update listeners because we might be in a different sub-menu sharing the same context ID
                currentAdapter?.setOnItemSelectListener { onSelected(it) }
                currentAdapter?.setOnItemFocusListener(onFocused)
            }
            
            if (savedState != null) {
                (this.layoutManager as LinearLayoutManager).onRestoreInstanceState(savedState)
            }
            
            if (effectiveFocusId != null) {
                val index = items.indexOfFirst { it.id == effectiveFocusId }
                if (index != -1) {
                    val lm = this.layoutManager as LinearLayoutManager
                    lm.scrollToPositionWithOffset(index, 200)
                    
                    post {
                        if (currentState != MenuState.SIDEBAR) return@post
                        val holder = findViewHolderForAdapterPosition(index)
                        if (holder != null) {
                            holder.itemView.requestFocus()
                        } else {
                            postDelayed({
                                if (currentState != MenuState.SIDEBAR) return@postDelayed
                                findViewHolderForAdapterPosition(index)?.itemView?.requestFocus()
                            }, 50)
                        }
                    }
                } else {
                    requestFocus()
                }
            } else if (savedState == null && !isRefresh) {
                requestFocus()
            }
        }
    }

    private fun setInfoOverlayMarqueeActive(active: Boolean) {
        if (binding.channelName.isSelected != active) binding.channelName.isSelected = active
        if (binding.streamTitle.isSelected != active) binding.streamTitle.isSelected = active
        if (binding.categoryName.isSelected != active) binding.categoryName.isSelected = active
    }

    private fun cancelMatureFocusGuard() {
        matureFocusGuardRunnable?.let { hideHandler.removeCallbacks(it) }
        matureFocusGuardRunnable = null
    }

    private fun dismissMatureWarningAndRestoreSafeChannel() {
        cancelMatureFocusGuard()
        binding.matureWarningOverlay.animate().withEndAction(null).cancel()
        binding.matureWarningOverlay.visibility = View.GONE
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        currentState = MenuState.NONE
        val skipMature = TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
            prefs.hideMatureWarning,
            isMatureAcceptedForSession
        )
        val restored = lastSafeChannelIndex.takeIf {
            it in allChannels.indices && (!skipMature || !allChannels[it].isMature)
        } ?: allChannels.indexOfFirst { it.isLive && (!skipMature || !it.isMature) }
            .takeIf { it >= 0 }
            ?: allChannels.indexOfFirst { !skipMature || !it.isMature }
        currentChannelIndex = if (restored >= 0) restored else -1
        channelSidebarAdapter?.setCurrentIndex(currentChannelIndex)
        if (currentChannelIndex in allChannels.indices) {
            playCurrentChannel(useZapDelay = false, showInfo = false)
        }
        showChannelSidebar()
    }

    private fun setupMatureWarning() {
        binding.btnMatureAccept.setOnClickListener {
            val channel = allChannels.getOrNull(currentChannelIndex)
            if (channel != null) {
                isMatureAcceptedForSession = true
                hideAllOverlays()
                playCurrentChannel()
            }
        }
        
        binding.btnMatureExit.setOnClickListener {
            dismissMatureWarningAndRestoreSafeChannel()
        }
    }



    private fun showMatureWarning() {
        hideHandler.removeCallbacks(hideRunnable)
        cancelMatureFocusGuard()
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.disconnect()
        }
        hideAllOverlays()
        if (::tvDailyRewardOverlay.isInitialized && tvDailyRewardOverlay.isVisible) {
            tvDailyRewardOverlay.hide()
        }
        // Force-cancel any ongoing hide fade animations so no stale view/withEndAction steals focus
        listOf(
            binding.sidebarMenu,
            binding.quickMenuOverlay,
            binding.drawerPanel,
            binding.qualityPopup,
            binding.channelInfoOverlay,
            binding.menuScrim
        ).forEach { overlay ->
            overlay.animate().withEndAction(null).cancel()
            overlay.visibility = View.GONE
        }
        setInfoOverlayMarqueeActive(false)
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        binding.btnMatureAccept.isFocusable = true
        binding.btnMatureAccept.isFocusableInTouchMode = false
        binding.btnMatureExit.isFocusable = true
        binding.btnMatureExit.isFocusableInTouchMode = false

        binding.matureWarningOverlay.animate().withEndAction(null).cancel()
        binding.matureWarningOverlay.visibility = View.VISIBLE
        currentState = MenuState.MATURE_WARNING

        if (prefs.animationsEnabled) {
            binding.matureWarningOverlay.alpha = 0f
            binding.matureWarningOverlay.animate().alpha(1f).setDuration(300).start()
        } else {
            binding.matureWarningOverlay.alpha = 1f
        }

        binding.btnMatureAccept.requestFocus()
        binding.matureWarningOverlay.post {
            if (currentState == MenuState.MATURE_WARNING) {
                binding.btnMatureAccept.requestFocus()
            }
        }
        val guard = Runnable {
            matureFocusGuardRunnable = null
            if (currentState == MenuState.MATURE_WARNING && binding.matureWarningOverlay.findFocus() == null) {
                binding.btnMatureAccept.requestFocus()
            }
        }
        matureFocusGuardRunnable = guard
        hideHandler.postDelayed(guard, 320L)
    }

    internal fun hideAllOverlays() {
        cancelMatureFocusGuard()
        setInfoOverlayMarqueeActive(false)
        val profileVisible = ::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible
        val vodControlsVisible = ::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isControlsVisible
        val dailyRewardVisible = ::tvDailyRewardOverlay.isInitialized && tvDailyRewardOverlay.isVisible
        val loginActive = binding.loginPanel.visibility == View.VISIBLE ||
            currentState == MenuState.LOGIN ||
            tvQrLoginStateMachine.state.phase != TvQrLoginStateMachine.Phase.IDLE ||
            binding.webViewContainer.visibility == View.VISIBLE
        if (currentState == MenuState.NONE && !profileVisible && !vodControlsVisible && !dailyRewardVisible && !loginActive) {
            sidebarContext = ""
            tagScrollAnimator?.cancel()
            binding.tagScrollView.scrollTo(0, 0)
            binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            return
        }

        if (loginActive) {
            cleanupTvLoginSession(unloadWebView = true)
        }
        
        tagScrollAnimator?.cancel()
        binding.tagScrollView.scrollTo(0, 0)
        
        val animDuration = 220L
        if (prefs.animationsEnabled) {
            binding.menuScrim.animate().withEndAction(null).cancel()
            binding.menuScrim.animate().alpha(0f).setDuration(animDuration).withEndAction { binding.menuScrim.visibility = View.GONE }.start()

            if (binding.sidebarMenu.visibility == View.VISIBLE) {
                binding.sidebarMenu.animate().withEndAction(null).cancel()
                binding.sidebarMenu.animate().translationX(-400f).alpha(0f).setDuration(animDuration).withEndAction { binding.sidebarMenu.visibility = View.GONE }.start()
            }

            if (binding.channelInfoOverlay.visibility == View.VISIBLE) {
                binding.channelInfoOverlay.animate().withEndAction(null).cancel()
                binding.channelInfoOverlay.animate().translationY(36.toPx()).alpha(0f).setDuration(200L).withEndAction {
                    binding.channelInfoOverlay.visibility = View.GONE
                    binding.channelInfoOverlay.translationY = 0f
                }.start()
            }

            if (binding.quickMenuOverlay.visibility == View.VISIBLE) {
                binding.quickMenuOverlay.animate().withEndAction(null).cancel()
                binding.quickMenuOverlay.animate().translationY(36.toPx()).alpha(0f).setDuration(200L).withEndAction {
                    binding.quickMenuOverlay.visibility = View.GONE
                    binding.quickMenuOverlay.translationY = 0f
                }.start()
            }

            if (binding.drawerPanel.visibility == View.VISIBLE) {
                binding.drawerPanel.animate().withEndAction(null).cancel()
                binding.drawerPanel.animate().translationX(-drawerWidthPx()).setDuration(animDuration).withEndAction { binding.drawerPanel.visibility = View.GONE }.start()
            }

            if (binding.loginPanel.visibility == View.VISIBLE) {
                binding.loginPanel.animate().withEndAction(null).cancel()
                binding.loginPanel.animate().alpha(0f).setDuration(animDuration).withEndAction { binding.loginPanel.visibility = View.GONE }.start()
            }

            if (binding.qualityPopup.visibility == View.VISIBLE) {
                binding.qualityPopup.animate().withEndAction(null).cancel()
                binding.qualityPopup.animate().alpha(0f).translationY(20f).setDuration(animDuration).withEndAction { binding.qualityPopup.visibility = View.GONE }.start()
            }

            if (binding.matureWarningOverlay.visibility == View.VISIBLE) {
                binding.matureWarningOverlay.animate().withEndAction(null).cancel()
                binding.matureWarningOverlay.animate().alpha(0f).setDuration(animDuration).withEndAction { binding.matureWarningOverlay.visibility = View.GONE }.start()
            }
        } else {
            binding.channelInfoOverlay.animate().withEndAction(null).cancel()
            binding.quickMenuOverlay.animate().withEndAction(null).cancel()
            binding.channelInfoOverlay.visibility = View.GONE
            binding.channelInfoOverlay.translationY = 0f
            binding.quickMenuOverlay.visibility = View.GONE
            binding.quickMenuOverlay.translationY = 0f
            binding.sidebarMenu.visibility = View.GONE
            binding.menuScrim.visibility = View.GONE
            binding.drawerPanel.visibility = View.GONE
            binding.loginPanel.visibility = View.GONE
            binding.qualityPopup.visibility = View.GONE
            binding.matureWarningOverlay.visibility = View.GONE
            binding.sidebarMenu.translationX = 0f
        }
        
        if (::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible) {
            tvChannelProfileOverlay.hide()
        }
        if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isControlsVisible) {
            tvVodPlaybackController.hideControls()
        }
        if (::tvDailyRewardOverlay.isInitialized && tvDailyRewardOverlay.isVisible) {
            tvDailyRewardOverlay.hide()
        }
        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS

        uptimeHandler.removeCallbacks(uptimeRunnable)
        currentState = MenuState.NONE
        sidebarContext = ""
        if (binding.btnOfflineOpenChannel.visibility == View.VISIBLE && !isVodPlaybackActive()) {
            binding.btnOfflineOpenChannel.requestFocus()
        } else {
            binding.focusSink.requestFocus()
        }
        if (loginActive) {
            reconcileDeferredResumeAfterLoginClose()
        }
    }
    
    private fun resetHideTimer() {
        hideHandler.removeCallbacks(hideRunnable)
        if (currentState == MenuState.INFO && prefs.infoDelay > 0) {
            hideHandler.postDelayed(hideRunnable, prefs.infoDelay * 1000L)
        }
    }

    private fun toggleQualityMenu() {
        if (currentState == MenuState.QUALITY) {
            hideAllOverlays()
            return
        }

        val qList = ivsPlayer?.qualities ?: return
        val currentQ = ivsPlayer?.quality
        val isAuto = ivsPlayer?.isAutoQualityMode == true
        
        val items = mutableListOf<SelectionItem>()
        items.add(SelectionItem("auto", getString(R.string.auto), isAuto))
        qList.toList().sortedByDescending { it.height }.forEach { q ->
            items.add(SelectionItem(q.name, q.name.uppercase(), !isAuto && currentQ?.name == q.name, q))
        }

        binding.qualityRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@PlayerActivity)
            val accentColor = ThemeEngine.resolve(this@PlayerActivity, prefs).accent
            adapter = GenericSelectionAdapter(items, accentColor) { item ->
                if (item.id == "auto") {
                    isManualQualitySelected = false
                    preferredManualQuality = null
                    isMobileQualityLimitApplied = false
                    lastAppliedAutoMaxQualityKey = null
                    appliedQualitySourceGeneration = -1L
                    ivsPlayer?.setAutoMaxQuality(null)
                    ivsPlayer?.setAutoQualityMode(true)
                    applyQualityPolicyForCurrentSource(isMobileDataActive(), forceReapply = true)
                    DiagnosticLogger.i("TvPlayer", "Quality set to Auto")
                } else {
                    (item.payload as? Quality)?.let { quality ->
                        isManualQualitySelected = true
                        preferredManualQuality = TvPlaybackAbrPolicy.ManualQualityPreference(
                            name = quality.name,
                            shortEdge = TvPlaybackAbrPolicy.qualityShortEdge(quality.width, quality.height),
                            framerate = quality.framerate
                        )
                        isMobileQualityLimitApplied = false
                        lastAppliedAutoMaxQualityKey = null
                        appliedQualitySourceGeneration = playbackSourceGeneration
                        ivsPlayer?.setAutoMaxQuality(null)
                        ivsPlayer?.setAutoQualityMode(false)
                        ivsPlayer?.setQuality(quality)
                        DiagnosticLogger.i("TvPlayer", "Manual quality selected: ${quality.name} (${quality.width}x${quality.height}@${quality.framerate})")
                    }
                }
                hideAllOverlays()
            }
        }

        binding.qualityPopup.visibility = View.VISIBLE
        if (prefs.animationsEnabled) {
            binding.qualityPopup.alpha = 0f
            binding.qualityPopup.translationY = 20f
            binding.qualityPopup.animate().alpha(1f).translationY(0f).setDuration(200).start()
        } else {
            binding.qualityPopup.alpha = 1f
            binding.qualityPopup.translationY = 0f
        }

        currentState = MenuState.QUALITY
        
        binding.qualityRecyclerView.post {
            val lm = binding.qualityRecyclerView.layoutManager as? LinearLayoutManager
            lm?.scrollToPositionWithOffset(0, 0)
            binding.qualityRecyclerView.post {
                val vh = binding.qualityRecyclerView.findViewHolderForAdapterPosition(0)
                if (vh != null) {
                    vh.itemView.requestFocus()
                } else {
                    binding.qualityRecyclerView.postDelayed({
                        binding.qualityRecyclerView.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                    }, 50)
                }
            }
        }
    }

    private fun showSettingsSidebar() {
        val items = listOf(
            SelectionItem("switch_mobile", getString(R.string.switch_to_mobile_ui)),
            SelectionItem("cat_general", getString(R.string.settings_category_general)),
            SelectionItem("cat_player", getString(R.string.settings_category_player)),
            SelectionItem("cat_chat", getString(R.string.chat_settings_title)),
            SelectionItem("cat_appearance", getString(R.string.settings_category_appearance)),
            SelectionItem("cat_diagnostics", getString(R.string.settings_diagnostics)),
            // Direct items for faster access
            SelectionItem("update_channel", getString(R.string.setting_update_channel)),
            SelectionItem("about", getString(R.string.setting_about))
        )
        
        showSidebar(getString(R.string.settings), items, "settings", animate = true, initialFocusId = lastSettingsFocusId) { item ->
            lastSettingsFocusId = item.id
            when (item.id) {
                "switch_mobile" -> switchToMobileUi()
                "cat_general" -> showGeneralSettings()
                "cat_player" -> showPlayerSettings()
                "cat_chat" -> { lastSubSettingsFocusId = null; showChatSettingsSidebar() }
                "cat_appearance" -> showAppearanceSettings()
                "cat_diagnostics" -> { lastSubSettingsFocusId = null; showDiagnosticsSidebar() }
                "update_channel" -> { lastSubSettingsFocusId = null; showUpdateChannelSidebar() }
                "about" -> { lastSubSettingsFocusId = null; showAboutSidebar() }
            }
        }
    }

    private fun showDiagnosticsSidebar() {
        val items = listOf(
            SelectionItem(
                id = "diag_file_logging",
                title = getString(R.string.diag_file_logging),
                isSelected = prefs.diagFileLoggingEnabled,
                showCheckbox = true
            ),
            SelectionItem(
                id = "diag_stall_detector",
                title = getString(R.string.diag_stall_detector),
                isSelected = prefs.diagStallDetectorEnabled,
                showCheckbox = true
            ),
            SelectionItem("diag_view_logs", getString(R.string.diag_view_logs)),
            SelectionItem("diag_view_last_crash", getString(R.string.diag_view_last_crash)),
            SelectionItem("diag_save_bundle", getString(R.string.diag_save_bundle)),
            SelectionItem("diag_export_config", getString(R.string.diag_export_config)),
            SelectionItem("diag_clear_logs", getString(R.string.diag_clear_logs))
        )

        showSidebar(
            getString(R.string.settings_diagnostics),
            items,
            "settings_sub",
            animate = sidebarContext != "settings_sub",
            initialFocusId = lastSubSettingsFocusId ?: items.firstOrNull()?.id
        ) { item ->
            lastSubSettingsFocusId = item.id
            when (item.id) {
                "diag_file_logging" -> {
                    val enabled = !prefs.diagFileLoggingEnabled
                    prefs.diagFileLoggingEnabled = enabled
                    DiagnosticLogger.setFileLoggingEnabled(enabled)
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.toggleItemSelection(item.id)
                }
                "diag_stall_detector" -> {
                    val enabled = !prefs.diagStallDetectorEnabled
                    prefs.diagStallDetectorEnabled = enabled
                    DiagnosticLogger.setStallDetectorEnabled(enabled)
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.toggleItemSelection(item.id)
                }
                "diag_view_logs" -> {
                    val logs = DiagnosticLogger.getRecentLogs(300).ifBlank {
                        getString(R.string.diag_no_logs)
                    }
                    showDiagnosticTextDialog(
                        title = getString(R.string.diag_view_logs),
                        content = logs,
                        scrollToBottom = true
                    )
                }
                "diag_view_last_crash" -> {
                    lifecycleScope.launch {
                        val crash = withContext(Dispatchers.IO) {
                            DiagnosticLogger.getLastCrashReport()
                        }?.takeIf { it.isNotBlank() } ?: getString(R.string.diag_no_crash)
                        if (isFinishing || isDestroyed) return@launch
                        showDiagnosticTextDialog(
                            title = getString(R.string.diag_view_last_crash),
                            content = crash,
                            scrollToBottom = false
                        )
                    }
                }
                "diag_save_bundle" -> {
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val bundle = DiagnosticExportManager.buildDiagnosticBundle(this@PlayerActivity, prefs)
                            DiagnosticExportManager.saveToDownloads(
                                this@PlayerActivity,
                                DiagnosticExportManager.defaultBundleFileName(),
                                "text/plain",
                                bundle
                            )
                        }
                        if (isFinishing || isDestroyed) return@launch
                        result.onSuccess { savedPath ->
                            AppToast.makeText(
                                this@PlayerActivity,
                                getString(R.string.diag_saved_to, savedPath),
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            AppToast.makeText(
                                this@PlayerActivity,
                                getString(R.string.diag_save_failed, err.message ?: "unknown"),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                "diag_export_config" -> {
                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val configJson = DiagnosticExportManager.buildConfigJson(this@PlayerActivity, prefs)
                            DiagnosticExportManager.saveToDownloads(
                                this@PlayerActivity,
                                DiagnosticExportManager.defaultConfigFileName(),
                                "application/json",
                                configJson
                            )
                        }
                        if (isFinishing || isDestroyed) return@launch
                        result.onSuccess { savedPath ->
                            AppToast.makeText(
                                this@PlayerActivity,
                                getString(R.string.diag_saved_to, savedPath),
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            AppToast.makeText(
                                this@PlayerActivity,
                                getString(R.string.diag_save_failed, err.message ?: "unknown"),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                "diag_clear_logs" -> {
                    DiagnosticLogger.clearAllLogs()
                    AppToast.makeText(this, getString(R.string.diag_logs_cleared), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showDiagnosticTextDialog(
        title: String,
        content: String,
        scrollToBottom: Boolean = false
    ) {
        if (isFinishing || isDestroyed) return
        val palette = ThemeEngine.resolve(this, prefs)
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val textView = TextView(this).apply {
            text = content
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 11f
            setTextColor(palette.textPrimary)
            isFocusable = false
            setPadding(pad, pad, pad, pad)
        }
        val scrollView = ScrollView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = false
            isVerticalScrollBarEnabled = true
            addView(
                textView,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scrollView)
            .setPositiveButton(android.R.string.ok, null)
            .create()

        dlg.setOnDismissListener {
            enableImmersiveMode()
        }
        dlg.show()
        dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.apply {
            isFocusable = true
            isFocusableInTouchMode = false
        }
        ThemeEngine.styleAlertDialog(dlg, palette)
        scrollView.post {
            if (scrollToBottom) {
                scrollView.fullScroll(View.FOCUS_DOWN)
            }
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.requestFocus()
        }
    }

    private fun showGeneralSettings() {
        val items = mutableListOf(
            SelectionItem("switch_mobile", getString(R.string.switch_to_mobile_ui)),
            SelectionItem(
                "tv_exit_mobile_btn",
                getString(R.string.tv_exit_show_mobile_ui),
                isSelected = prefs.showMobileUiInTvExitDialog,
                showCheckbox = true
            ),
            SelectionItem("lang", getString(R.string.setting_language)),
            SelectionItem("filter", getString(R.string.setting_filter)),
            SelectionItem("refresh", getString(R.string.setting_refresh_interval)),
            SelectionItem("auto_update", getString(R.string.setting_auto_update))
        )
        
        showSidebar(getString(R.string.settings_category_general), items, "settings_sub") { item ->
            when (item.id) {
                "switch_mobile" -> switchToMobileUi()
                "tv_exit_mobile_btn" -> {
                    prefs.showMobileUiInTvExitDialog = !prefs.showMobileUiInTvExitDialog
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.toggleItemSelection(item.id)
                }
                "lang" -> { lastSubSettingsFocusId = null; showLanguageSidebar() }
                "filter" -> { lastSubSettingsFocusId = null; showFilterSidebar() }
                "refresh" -> { lastSubSettingsFocusId = null; showRefreshIntervalSidebar() }
                "auto_update" -> { lastSubSettingsFocusId = null; showAutoUpdateSidebar() }
            }
        }
    }

    private fun showPlayerSettings() {
        val items = mutableListOf(

            SelectionItem("catch_up", getString(R.string.setting_catch_up)),
            SelectionItem("mobile_quality", getString(R.string.setting_mobile_quality)),
            SelectionItem("zap", getString(R.string.setting_zap_delay)),
            SelectionItem(
                "hide_mature_warning",
                getString(R.string.setting_hide_mature_warning),
                isSelected = prefs.hideMatureWarning,
                showCheckbox = true
            ),
            SelectionItem(
                "auto_reload_stall",
                getString(R.string.setting_auto_reload_stall),
                isSelected = prefs.autoReloadOnStallEnabled,
                showCheckbox = true
            ),
            SelectionItem(
                "stall_timeout",
                "${getString(R.string.setting_stall_timeout)} (${getString(R.string.stall_timeout_seconds_value, prefs.stallTimeoutSeconds)})"
            ),
            SelectionItem(
                "screen_off_stalled",
                getString(R.string.setting_screen_off_stalled),
                isSelected = prefs.screenOffWhenStalledEnabled,
                showCheckbox = true
            )
        )
        
        if (!isTvDevice()) {
            items.add(SelectionItem("background", getString(R.string.setting_background_audio)))
            items.add(SelectionItem("auto_pip", getString(R.string.setting_auto_pip)))
        }
        
        showSidebar(
            getString(R.string.settings_category_player),
            items,
            "settings_sub",
            animate = sidebarContext != "settings_sub",
            initialFocusId = lastSubSettingsFocusId
        ) { item ->
            lastSubSettingsFocusId = item.id
            when (item.id) {

                "catch_up" -> { lastSubSettingsFocusId = null; showCatchUpSidebar() }
                "mobile_quality" -> { lastSubSettingsFocusId = null; showMobileQualitySidebar() }
                "zap" -> { lastSubSettingsFocusId = null; showZapDelaySidebar() }
                "hide_mature_warning" -> {
                    prefs.hideMatureWarning = !prefs.hideMatureWarning
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)
                        ?.toggleItemSelection("hide_mature_warning")
                    if (prefs.hideMatureWarning &&
                        (currentState == MenuState.MATURE_WARNING || binding.matureWarningOverlay.visibility == View.VISIBLE)
                    ) {
                        cancelMatureFocusGuard()
                        binding.matureWarningOverlay.animate().withEndAction(null).cancel()
                        binding.matureWarningOverlay.visibility = View.GONE
                        binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                        playCurrentChannel(useZapDelay = false, showInfo = false)
                    }
                }
                "auto_reload_stall" -> {
                    prefs.autoReloadOnStallEnabled = !prefs.autoReloadOnStallEnabled
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)
                        ?.toggleItemSelection("auto_reload_stall")
                    onTvStallSettingsChanged()
                }
                "stall_timeout" -> { lastSubSettingsFocusId = null; showStallTimeoutSidebar() }
                "screen_off_stalled" -> {
                    prefs.screenOffWhenStalledEnabled = !prefs.screenOffWhenStalledEnabled
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)
                        ?.toggleItemSelection("screen_off_stalled")
                    onTvStallSettingsChanged()
                }
                "background" -> { lastSubSettingsFocusId = null; showBackgroundAudioSidebar() }
                "auto_pip" -> { lastSubSettingsFocusId = null; showAutoPipSidebar() }
            }
        }
    }

    private fun showStallTimeoutSidebar() {
        val current = PlayerStallPolicy.clampStallTimeoutSec(prefs.stallTimeoutSeconds)
        val options = listOf(10, 20, 30, 60)
        val items = options.map { seconds ->
            SelectionItem(
                id = seconds.toString(),
                title = getString(R.string.stall_timeout_seconds_value, seconds),
                isSelected = current == seconds,
                payload = seconds
            )
        }
        showSidebar(
            getString(R.string.setting_stall_timeout),
            items,
            "settings_stall_timeout",
            animate = sidebarContext != "settings_stall_timeout",
            initialFocusId = items.find { it.isSelected }?.id ?: items.firstOrNull()?.id
        ) { item ->
            val clamped = PlayerStallPolicy.clampStallTimeoutSec(item.payload as Int)
            prefs.stallTimeoutSeconds = clamped
            onTvStallSettingsChanged()
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun showChatSettingsSidebar(initialFocusId: String? = null) {
        val wordsCount = ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords).size
        val usersCount = ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers).size
        val wordsTitle = if (wordsCount > 0) {
            "${getString(R.string.chat_blacklist_words)} ($wordsCount)"
        } else {
            getString(R.string.chat_blacklist_words)
        }
        val usersTitle = if (usersCount > 0) {
            "${getString(R.string.chat_blacklist_users)} ($usersCount)"
        } else {
            getString(R.string.chat_blacklist_users)
        }
        val items = listOf(
            SelectionItem(
                id = "chat_alternating_rows",
                title = getString(R.string.chat_alternating_rows),
                isSelected = prefs.chatAlternatingRowsEnabled,
                showCheckbox = true
            ),
            SelectionItem(
                id = "chat_colored_me",
                title = getString(R.string.chat_colored_me),
                isSelected = prefs.chatColoredMeEnabled,
                showCheckbox = true
            ),
            SelectionItem(
                id = "chat_blacklist_words",
                title = wordsTitle
            ),
            SelectionItem(
                id = "chat_blacklist_users",
                title = usersTitle
            )
        )
        showSidebar(
            getString(R.string.chat_settings_title),
            items,
            "settings_chat",
            animate = sidebarContext != "settings_chat",
            initialFocusId = initialFocusId ?: lastSubSettingsFocusId ?: items.firstOrNull()?.id
        ) { item ->
            lastSubSettingsFocusId = item.id
            when (item.id) {
                "chat_alternating_rows" -> {
                    val enabled = !prefs.chatAlternatingRowsEnabled
                    prefs.chatAlternatingRowsEnabled = enabled
                    chatAdapter?.alternatingRowBackgroundEnabled = enabled
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)
                        ?.toggleItemSelection("chat_alternating_rows")
                }
                "chat_colored_me" -> {
                    val enabled = !prefs.chatColoredMeEnabled
                    prefs.chatColoredMeEnabled = enabled
                    chatAdapter?.coloredMeEnabled = enabled
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)
                        ?.toggleItemSelection("chat_colored_me")
                }
                "chat_blacklist_words" -> {
                    showTvBlacklistEditorDialog(
                        titleRes = R.string.chat_blacklist_words,
                        hintRes = R.string.chat_blacklist_words_hint,
                        currentRaw = prefs.chatBlacklistWords,
                        focusId = "chat_blacklist_words"
                    ) { updatedRaw ->
                        prefs.chatBlacklistWords = updatedRaw
                        refreshTvBlacklistCache()
                    }
                }
                "chat_blacklist_users" -> {
                    showTvBlacklistEditorDialog(
                        titleRes = R.string.chat_blacklist_users,
                        hintRes = R.string.chat_blacklist_users_hint,
                        currentRaw = prefs.chatBlacklistUsers,
                        focusId = "chat_blacklist_users"
                    ) { updatedRaw ->
                        prefs.chatBlacklistUsers = updatedRaw
                        refreshTvBlacklistCache()
                    }
                }
            }
        }
    }

    private fun showTvBlacklistEditorDialog(
        titleRes: Int,
        hintRes: Int,
        currentRaw: String,
        focusId: String,
        onSave: (String) -> Unit
    ) {
        if (isFinishing || isDestroyed) return
        val palette = ThemeEngine.resolve(this, prefs)
        val density = resources.displayMetrics.density
        val padH = (24 * density).toInt()
        val padTop = (16 * density).toInt()

        val container = FrameLayout(this).apply {
            setPadding(padH, padTop, padH, 0)
        }
        val editText = EditText(this).apply {
            setText(currentRaw)
            setSelection(currentRaw.length)
            hint = getString(hintRes)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            minLines = 4
            maxLines = 8
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            val padInput = (12 * density).toInt()
            setPadding(padInput, padInput, padInput, padInput)
            background = ThemeEngine.makeRoundedBg(palette.surfaceInput, 10f, density, palette.divider, 1f)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        container.addView(editText)

        var savedOrCleared = false
        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                savedOrCleared = true
                onSave(editText.text?.toString()?.trim().orEmpty())
                AppToast.makeText(this, R.string.chat_blacklist_saved, Toast.LENGTH_SHORT).show()
                showChatSettingsSidebar(initialFocusId = focusId)
            }
            .setNeutralButton(R.string.chat_blacklist_clear) { _, _ ->
                savedOrCleared = true
                onSave("")
                AppToast.makeText(this, R.string.chat_blacklist_cleared, Toast.LENGTH_SHORT).show()
                showChatSettingsSidebar(initialFocusId = focusId)
            }
            .setNegativeButton(R.string.cancel, null)
            .create()

        dlg.setOnDismissListener {
            enableImmersiveMode()
            if (!savedOrCleared && currentState == MenuState.SIDEBAR && sidebarContext == "settings_chat") {
                showChatSettingsSidebar(initialFocusId = focusId)
            }
        }
        dlg.show()
        listOf(
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE),
            dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL),
            dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
        ).forEach { btn ->
            btn?.isFocusable = true
            btn?.isFocusableInTouchMode = false
        }
        ThemeEngine.styleAlertDialog(dlg, palette)
        editText.requestFocus()
    }

    private fun showMobileQualitySidebar() {
        val currentHeight = TvPlaybackAbrPolicy.parseQualityLimitHeight(prefs.mobileQualityLimit)
        val items = listOf(
            SelectionItem("none", getString(R.string.quality_unlimited), isSelected = currentHeight == null),
            SelectionItem("1080p", "1080p", isSelected = currentHeight == 1080),
            SelectionItem("720p", "720p", isSelected = currentHeight == 720),
            SelectionItem("480p", "480p", isSelected = currentHeight == 480),
            SelectionItem("360p", "360p", isSelected = currentHeight == 360)
        )
        
        showSidebar(getString(R.string.sidebar_title_mobile_quality), items, "settings_sub") { item ->
            prefs.mobileQualityLimit = item.id
            checkAndApplyTrafficLimits(isMobileDataActive())
            showMobileQualitySidebar()
        }
    }

    private fun showCatchUpSidebar() {
        val items = listOf(
            SelectionItem("off", getString(R.string.catch_up_off), isSelected = prefs.catchUpMode == "off"),
            SelectionItem("low", getString(R.string.catch_up_low), isSelected = prefs.catchUpMode == "low"),
            SelectionItem("high", getString(R.string.catch_up_high), isSelected = prefs.catchUpMode == "high")
        )
        
        showSidebar(getString(R.string.sidebar_title_catch_up), items, "settings_sub") { item ->
            prefs.catchUpMode = item.id
            // Update IVS immediately
            if (item.id == "off") {
                ivsPlayer?.playbackRate = 1.0f
            }
            showCatchUpSidebar()
        }
    }

    private fun showBackgroundAudioSidebar() {
        val items = listOf(
            SelectionItem("on", getString(R.string.yes), isSelected = prefs.backgroundAudioEnabled),
            SelectionItem("off", getString(R.string.no), isSelected = !prefs.backgroundAudioEnabled)
        )
        
        showSidebar(getString(R.string.sidebar_title_background_audio), items, "settings_background") { item ->
            prefs.backgroundAudioEnabled = item.id == "on"
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun showAutoPipSidebar() {
        val items = listOf(
            SelectionItem("on", getString(R.string.pip_automatic), isSelected = prefs.autoPipEnabled),
            SelectionItem("off", getString(R.string.pip_manual), isSelected = !prefs.autoPipEnabled)
        )
        
        showSidebar(getString(R.string.sidebar_title_auto_pip), items, "settings_auto_pip") { item ->
            prefs.autoPipEnabled = item.id == "on"
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun showAutoUpdateSidebar() {
        val items = listOf(
            SelectionItem("on", getString(R.string.on), isSelected = prefs.autoUpdateEnabled),
            SelectionItem("off", getString(R.string.off), isSelected = !prefs.autoUpdateEnabled)
        )
        
        showSidebar(getString(R.string.sidebar_title_auto_update), items, "settings_sub") { item ->
            prefs.autoUpdateEnabled = item.id == "on"
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }



    private fun showAppearanceSettings(initialFocusId: String? = null) {
        val items = listOf(
            SelectionItem(
                "material_you",
                getString(R.string.setting_material_you_theme),
                isSelected = prefs.systemPaletteEnabled,
                showCheckbox = true
            ),
            SelectionItem(
                "material_you_palette",
                getString(R.string.setting_color_palette)
            ),
            SelectionItem("trans", getString(R.string.setting_transparency)),
            SelectionItem("delay", getString(R.string.setting_info_delay)),
            SelectionItem("anim", getString(R.string.setting_animations), prefs.animationsEnabled, showCheckbox = true)
        )
        
        showSidebar(
            getString(R.string.settings_category_appearance),
            items,
            "settings_sub",
            animate = sidebarContext != "settings_sub",
            initialFocusId = initialFocusId ?: lastSubSettingsFocusId
        ) { item ->
            lastSubSettingsFocusId = item.id
            when (item.id) {
                "material_you" -> {
                    prefs.systemPaletteEnabled = !prefs.systemPaletteEnabled
                    ThemeEngine.invalidateCache()
                    applySettings()
                    showAppearanceSettings(initialFocusId = "material_you")
                }
                "material_you_palette" -> {
                    showMaterialYouPaletteSidebar()
                }
                "trans" -> { lastSubSettingsFocusId = null; showTransparencySidebar() }
                "delay" -> { lastSubSettingsFocusId = null; showDelaySidebar() }
                "anim" -> {
                    prefs.animationsEnabled = !prefs.animationsEnabled
                    (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.toggleItemSelection(item.id)
                }
            }
        }
    }

    private fun showMaterialYouPaletteSidebar(initialFocusId: String? = null) {
        val wallpaperSupported = ThemeEngine.isWallpaperColorsSupported()
        val savedSeed = prefs.systemPaletteSeed
        val normalizedSaved = MaterialYouPalette.normalizeSeedHex(savedSeed)
        val isWallpaperSelected = savedSeed.isEmpty() && wallpaperSupported
        val effectiveSeed = if (savedSeed.isEmpty() && !wallpaperSupported) {
            MaterialYouPalette.DEFAULT_FALLBACK_SEED_HEX
        } else {
            normalizedSaved
        }
        val matchedPreset = if (isWallpaperSelected) null else MaterialYouPalette.findPresetBySeed(effectiveSeed)
        val isCustomSelected = !isWallpaperSelected && matchedPreset == null && normalizedSaved.isNotEmpty()

        val items = mutableListOf<SelectionItem>()
        if (wallpaperSupported) {
            items.add(
                SelectionItem(
                    id = "wallpaper",
                    title = getString(R.string.palette_wallpaper_colors),
                    isSelected = isWallpaperSelected,
                    payload = ""
                )
            )
        }

        MaterialYouPalette.PRESETS.forEach { preset ->
            val labelRes = when (preset.id) {
                "blue" -> R.string.palette_preset_blue
                "teal" -> R.string.palette_preset_teal
                "amber" -> R.string.palette_preset_amber
                "rose" -> R.string.palette_preset_rose
                "lilac" -> R.string.palette_preset_lilac
                else -> R.string.palette_custom_color
            }
            items.add(
                SelectionItem(
                    id = "preset_${preset.id}",
                    title = getString(labelRes),
                    isSelected = matchedPreset?.id == preset.id,
                    payload = preset.seedHex
                )
            )
        }

        val customTitle = if (isCustomSelected) {
            "${getString(R.string.palette_custom_color)} ($normalizedSaved)"
        } else {
            getString(R.string.palette_custom_color)
        }
        items.add(
            SelectionItem(
                id = "custom_color",
                title = customTitle,
                isSelected = isCustomSelected
            )
        )

        showSidebar(
            getString(R.string.setting_color_palette),
            items,
            "settings_palette",
            animate = sidebarContext != "settings_palette",
            initialFocusId = initialFocusId ?: items.firstOrNull { it.isSelected }?.id
        ) { item ->
            if (item.id == "custom_color") {
                showCustomHexPaletteDialog()
            } else {
                val chosenSeed = item.payload as? String ?: ""
                prefs.systemPaletteSeed = chosenSeed
                prefs.systemPaletteEnabled = true
                ThemeEngine.invalidateCache()
                applySettings()
                showMaterialYouPaletteSidebar(initialFocusId = item.id)
            }
        }
    }

    private fun showCustomHexPaletteDialog() {
        val palette = ThemeEngine.resolve(this, prefs)
        val density = resources.displayMetrics.density
        val padH = (24 * density).toInt()
        val padTop = (16 * density).toInt()

        val container = FrameLayout(this).apply {
            setPadding(padH, padTop, padH, 0)
        }
        val initialHex = MaterialYouPalette.normalizeSeedHex(prefs.systemPaletteSeed)
        val editText = EditText(this).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = getString(R.string.palette_custom_hex_hint)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            val padInput = (12 * density).toInt()
            setPadding(padInput, padInput, padInput, padInput)
            background = ThemeEngine.makeRoundedBg(palette.surfaceInput, 10f, density, palette.divider, 1f)
            isFocusable = true
            isFocusableInTouchMode = true
            if (initialHex.isNotEmpty()) {
                setText(initialHex)
                setSelection(initialHex.length)
            }
        }
        container.addView(editText)

        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.palette_custom_color))
            .setView(container)
            .setPositiveButton(getString(R.string.save), null)
            .setNegativeButton(getString(R.string.cancel), null)
            .create()

        dlg.show()
        val posBtn = dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        val negBtn = dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
        listOf(posBtn, negBtn).forEach { btn ->
            btn?.isFocusable = true
            btn?.isFocusableInTouchMode = false
        }
        posBtn?.setOnClickListener {
            val raw = editText.text?.toString()
            if (MaterialYouPalette.parseSeedHex(raw) == null) {
                editText.error = getString(R.string.palette_custom_hex_error)
                AppToast.makeText(this, getString(R.string.palette_custom_hex_error), Toast.LENGTH_SHORT).show()
                editText.requestFocus()
                return@setOnClickListener
            }
            prefs.systemPaletteSeed = MaterialYouPalette.normalizeSeedHex(raw)
            prefs.systemPaletteEnabled = true
            ThemeEngine.invalidateCache()
            applySettings()
            dlg.dismiss()
            showMaterialYouPaletteSidebar(initialFocusId = "custom_color")
        }
        ThemeEngine.styleAlertDialog(dlg, palette)
        editText.requestFocus()
    }

    private fun showAboutSidebar() {
        val version = BuildConfig.VERSION_NAME
        val items = listOf(
            SelectionItem("app_name", getString(R.string.app_name), false),
            SelectionItem("version", getString(R.string.app_version_label, version), false),
            SelectionItem("check_update", getString(R.string.check_update), false),
            SelectionItem("dev", getString(R.string.developer_name), false),
            SelectionItem("github", getString(R.string.about_github_label), false),
            SelectionItem("coffee", getString(R.string.about_coffee_label), false)
        )
        // Pass false to animate to keep same context without flicker
        showSidebar(getString(R.string.setting_about), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId) { item ->
            lastSubSettingsFocusId = item.id
            if (item.id == "github") {
                val url = getString(R.string.url_github)
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                try {
                    startActivity(intent)
                } catch (_: android.content.ActivityNotFoundException) {
                    AppToast.makeText(this, getString(R.string.tv_no_browser_found), Toast.LENGTH_SHORT).show()
                }
            } else if (item.id == "coffee") {
                showBoostySupportDialog()
            } else if (item.id == "version" || item.id == "check_update") {
                checkForUpdates(manual = true)
            }
        }
    }

    private fun showBoostySupportDialog() {
        if (isFinishing || isDestroyed) return
        val url = getString(R.string.url_coffee)
        val palette = ThemeEngine.resolve(this, prefs)
        val density = resources.displayMetrics.density
        val padH = (24f * density).toInt()
        val padTop = (16f * density).toInt()
        val padBottom = (8f * density).toInt()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(padH, padTop, padH, padBottom)
        }

        val qrBitmap = QRUtils.generateQRCode(url, 380)
        if (qrBitmap != null) {
            val qrPad = (12f * density).toInt()
            val qrSize = (200f * density).toInt()
            val qrContainer = FrameLayout(this).apply {
                tag = "theme_ignore"
                background = ThemeEngine.makeRoundedBg(Color.WHITE, 12f, density)
                setPadding(qrPad, qrPad, qrPad, qrPad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val qrImage = ImageView(this).apply {
                setImageBitmap(qrBitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = getString(R.string.support_developer)
                layoutParams = FrameLayout.LayoutParams(qrSize, qrSize)
            }
            qrContainer.addView(qrImage)
            content.addView(qrContainer)
        }

        val hintText = TextView(this).apply {
            text = getString(R.string.tv_boosty_qr_hint)
            textSize = 14f
            gravity = android.view.Gravity.CENTER
            setTextColor(if (palette.isMaterialYou) palette.textPrimary else Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (16f * density).toInt()
            }
        }
        content.addView(hintText)

        val urlText = TextView(this).apply {
            text = url.removePrefix("https://").removePrefix("http://")
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            setTextColor(palette.accent)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6f * density).toInt()
            }
        }
        content.addView(urlText)

        val dialog = android.app.AlertDialog.Builder(this)
            .setIcon(R.drawable.ic_boosty)
            .setTitle(getString(R.string.support_developer))
            .setView(content)
            .setPositiveButton(getString(R.string.tv_boosty_open_browser)) { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                try {
                    startActivity(intent)
                } catch (_: android.content.ActivityNotFoundException) {
                    AppToast.makeText(this, getString(R.string.tv_no_browser_found), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(getString(R.string.close), null)
            .create()

        dialog.setOnDismissListener {
            enableImmersiveMode()
        }
        dialog.show()

        listOf(
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE),
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        ).forEach { btn ->
            btn?.isFocusable = true
            btn?.isFocusableInTouchMode = false
        }
        ThemeEngine.styleAlertDialog(dialog, palette)
        val initialFocusBtn = dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)
            ?: dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        initialFocusBtn?.requestFocus()
        initialFocusBtn?.post { initialFocusBtn.requestFocus() }
    }
    private fun showRefreshIntervalSidebar() {
        val options = listOf(
            -1 to getString(R.string.only_manual),
            1 to getString(R.string.x_minutes, 1),
            2 to getString(R.string.x_minutes, 2),
            5 to getString(R.string.x_minutes, 5),
            10 to getString(R.string.x_minutes, 10)
        )
        val items = options.map { (min, label) -> 
            SelectionItem(min.toString(), label, prefs.autoRefreshInterval == min, min) 
        }
        showSidebar(getString(R.string.sidebar_title_refresh), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item ->
            lastSubSettingsFocusId = item.id
            prefs.autoRefreshInterval = item.payload as Int
            startRefreshTimer()
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun showLanguageSidebar() {
        val items = mutableListOf(
            SelectionItem("system", getString(R.string.system_default), prefs.languageRaw == "system")
        )
        
        // Dynamically add all supported languages
        SupportedLanguages.getAll().forEach { lang ->
            items.add(SelectionItem(lang.code, lang.nativeName, prefs.languageRaw == lang.code))
        }
        
        showSidebar(getString(R.string.sidebar_title_language), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item -> 
            lastSubSettingsFocusId = item.id
            setLanguage(item.id)
        }
    }
    private fun showDelaySidebar() {
        val delays = listOf(3, 5, 10, 20, 0)
        val items = delays.map { SelectionItem(it.toString(), if (it == 0) getString(R.string.only_manual) else getString(R.string.x_seconds, it), prefs.infoDelay == it, it) }
        showSidebar(getString(R.string.sidebar_title_delay), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item -> 
            lastSubSettingsFocusId = item.id
            prefs.infoDelay = item.payload as Int
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }
    private fun showTransparencySidebar() {
        val levels = listOf(50, 60, 70, 80, 90, 100)
        val items = levels.map { SelectionItem(it.toString(), "%$it", prefs.infoTransparency == it, it) }
        showSidebar(getString(R.string.sidebar_title_transparency), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item -> 
            lastSubSettingsFocusId = item.id
            prefs.infoTransparency = item.payload as Int
            applySettings()
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }
    private fun showZapDelaySidebar() {
        val current = prefs.zapDelay
        val items = listOf(
            SelectionItem("0", getString(R.string.instant_ms), current == 0),
            SelectionItem("300", getString(R.string.fast_ms), current == 300),
            SelectionItem("700", getString(R.string.normal_ms), current == 700),
            SelectionItem("1200", getString(R.string.slow_ms), current == 1200)
        )
        showSidebar(getString(R.string.sidebar_title_zap), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item ->
            lastSubSettingsFocusId = item.id
            prefs.zapDelay = item.id.toInt()
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun showUpdateChannelSidebar() {
        val items = listOf(
            SelectionItem("stable", getString(R.string.stable), prefs.updateChannel == "stable"),
            SelectionItem("beta", getString(R.string.beta), prefs.updateChannel == "beta")
        )
        showSidebar(getString(R.string.sidebar_title_update_channel), items, "settings_sub", animate = sidebarContext != "settings_sub", initialFocusId = lastSubSettingsFocusId ?: items.find { it.isSelected }?.id) { item ->
            lastSubSettingsFocusId = item.id
            prefs.updateChannel = item.id
            (binding.sidebarRecyclerView.adapter as? GenericSelectionAdapter)?.updateSingleSelection(item.id)
        }
    }

    private fun checkForUpdates(manual: Boolean = false) {
        if (manual) showError(getString(R.string.checking_updates))
        
        lifecycleScope.launch {
            // Skip auto-checks in Debug mode
            if ((!prefs.autoUpdateEnabled || BuildConfig.DEBUG) && !manual) return@launch
            
            updateRepository.getLatestRelease(prefs.updateChannel, forceRefresh = manual).onSuccess { release ->
                val releaseTag = release?.safeTagName.orEmpty()
                if (release != null && releaseTag.isNotBlank()) {
                    val currentVersion = BuildConfig.VERSION_NAME
                    if (UpdateReleaseSelector.isNewerRelease(currentVersion, releaseTag)) {
                        val friendlyNotes = updateRepository.getFriendlyReleaseNotes(this@PlayerActivity, release)
                        if (isFinishing || isDestroyed) return@launch
                        if (manual) hideError()
                        showUpdateDialog(release, friendlyNotes)
                    } else if (manual) {
                        showError(getString(R.string.up_to_date))
                        hideHandler.postDelayed({ hideError() }, 2000)
                    }
                } else if (manual) {
                    showError(getString(R.string.up_to_date))
                    hideHandler.postDelayed({ hideError() }, 2000)
                }
            }.onFailure {
                if (manual) {
                    showError(getString(R.string.tv_update_check_failed_format, it.message ?: ""))
                    hideHandler.postDelayed({ hideError() }, 2000)
                }
            }
        }
    }

    private fun showUpdateDialog(
        release: GithubRelease,
        friendlyNotes: String = release.safeBody
    ) {
        if (isFinishing || isDestroyed) return
        activeUpdateDialog?.takeIf { it.isShowing }?.dismiss()

        // Wrap context with Material Theme to support MaterialButton in shared layout
        val palette = ThemeEngine.resolve(this, prefs)
        val contextWrapper = android.view.ContextThemeWrapper(this, com.google.android.material.R.style.Theme_MaterialComponents_DayNight_NoActionBar)
        val dialogView = LayoutInflater.from(contextWrapper).inflate(R.layout.dialog_update, null)
        ThemeEngine.applyToViewTree(dialogView, palette)
        val titleText = dialogView.findViewById<TextView>(R.id.updateTitle)
        val versionText = dialogView.findViewById<TextView>(R.id.updateVersion)
        val whatsNewHeader = dialogView.findViewById<TextView>(R.id.whatsNewHeader)
        val changelogText = dialogView.findViewById<TextView>(R.id.updateChangelog)
        val btnUpdate = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUpdateNow)
        val btnLater = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnUpdateLater)
        val progressSection = dialogView.findViewById<android.widget.LinearLayout>(R.id.progressSection)
        val progressBar = dialogView.findViewById<android.widget.ProgressBar>(R.id.updateProgressBar)
        val progressPercent = dialogView.findViewById<TextView>(R.id.progressPercent)

        whatsNewHeader?.setTextColor(palette.accent)
        progressPercent.setTextColor(palette.accent)
        progressBar.progressTintList = ColorStateList.valueOf(palette.accent)
        progressBar.progressBackgroundTintList = ColorStateList.valueOf(palette.divider)
        btnUpdate.backgroundTintList = ColorStateList.valueOf(palette.accent)
        btnUpdate.setTextColor(palette.onAccent)
        btnUpdate.iconTint = ColorStateList.valueOf(palette.onAccent)
        val tvFocusStroke = androidx.core.content.ContextCompat.getColorStateList(this, R.color.selector_tv_focus_stroke)
        if (tvFocusStroke != null) {
            btnUpdate.strokeColor = tvFocusStroke
            btnLater.strokeColor = tvFocusStroke
        }
        
        val currentVersion = BuildConfig.VERSION_NAME
        val newVersion = UpdateReleaseSelector.normalizeVersion(release.safeTagName)
        
        titleText.text = getString(R.string.update_available_title)
        versionText.text = getString(R.string.update_version_format, currentVersion, newVersion)
        
        // Parse user-friendly changelog (falling back to GitHub release body)
        val formattedChangelog = WhatsNewParser.formatForDialogSpanned(
            markdown = friendlyNotes,
            headingColor = palette.accent,
            boldColor = palette.textPrimary
        )
        if (formattedChangelog.isNotEmpty()) {
            changelogText.text = formattedChangelog
        } else {
            changelogText.text = getString(R.string.update_available_msg, newVersion)
        }
        dev.xacnio.kciktv.mobile.util.DialogUtils.setupClickableLinks(changelogText)
        
        val dialog = android.app.AlertDialog.Builder(this, R.style.TransparentAlertDialog)
            .setView(dialogView)
            .setCancelable(true)
            .create()
        activeUpdateDialog = dialog

        dialog.setOnDismissListener {
            activeUpdateDownloadJob?.cancel()
            activeUpdateDownloadJob = null
            if (activeUpdateDialog === dialog) {
                activeUpdateDialog = null
            }
        }
        
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            
        btnLater.setOnClickListener { dialog.dismiss() }
        
        var isDownloading = false
        
        btnUpdate.setOnClickListener {
            if (isDownloading) return@setOnClickListener
            isDownloading = true
            btnUpdate.isEnabled = false
            btnLater.isEnabled = false
            btnUpdate.alpha = 0.5f
            btnLater.alpha = 0.5f
            
            progressSection.visibility = View.VISIBLE
            progressBar.progress = 0
            progressPercent.text = "0%"
            
            // Start download
            val asset = release.safeAssets.firstOrNull {
                it.safeName.endsWith(".apk", ignoreCase = true) && it.safeDownloadUrl.isNotBlank()
            }
            if (asset != null) {
                downloadAndInstallApk(asset.safeDownloadUrl, asset.size) { progress ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed || !dialog.isShowing) return@runOnUiThread
                        if (progress >= 0) {
                            progressBar.progress = progress
                            progressPercent.text = "$progress%"
                            if (progress >= 100) {
                                isDownloading = false
                                btnUpdate.isEnabled = true
                                btnLater.isEnabled = true
                                btnUpdate.alpha = 1f
                                btnLater.alpha = 1f
                            }
                        } else if (progress == -1) {
                            isDownloading = false
                            btnUpdate.isEnabled = true
                            btnLater.isEnabled = true
                            btnUpdate.alpha = 1f
                            btnLater.alpha = 1f
                            dialog.dismiss()
                        }
                    }
                }
            } else {
                isDownloading = false
                btnUpdate.isEnabled = true
                btnLater.isEnabled = true
                btnUpdate.alpha = 1f
                btnLater.alpha = 1f
                AppToast.makeText(this, getString(R.string.apk_not_found), Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        
        dialog.show()
        
        // Limit width on TV screens to avoid stretching
        val widthPx = (600 * resources.displayMetrics.density).toInt()
        dialog.window?.setLayout(widthPx, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        
        btnUpdate.requestFocus()
    }

    private fun hasZipMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return try {
            val header = ByteArray(4)
            val read = java.io.FileInputStream(file).use { it.read(header) }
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
        val pm = packageManager
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                file.absolutePath,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        } ?: throw java.io.IOException("Corrupted APK archive")

        if (archiveInfo.packageName != packageName) {
            throw java.io.IOException("APK package mismatch (${archiveInfo.packageName})")
        }

        val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        val archiveCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(archiveInfo)
        val currentCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(currentInfo)
        if (archiveCode < currentCode) {
            throw java.io.IOException("APK version downgrade blocked ($archiveCode < $currentCode)")
        }
    }

    private fun downloadAndInstallApk(url: String, totalSize: Long = 0L, onProgress: (Int) -> Unit) {
        activeUpdateDownloadJob?.cancel()
        activeUpdateDownloadJob = lifecycleScope.launch(Dispatchers.IO) {
            val otaDir = File(cacheDir, "ota").apply { mkdirs() }
            val partFile = File(otaDir, "update.apk.part")
            val apkFile = File(otaDir, "update.apk")
            try {
                if (partFile.exists()) partFile.delete()
                val request = Request.Builder().url(url).build()
                RetrofitClient.githubHttpClient.newCall(request).execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null) {
                        withContext(Dispatchers.Main) {
                            showError(getString(R.string.download_failed))
                            onProgress(-1)
                        }
                        return@use
                    }

                    val responseLength = body.contentLength()
                    val expectedLength = if (responseLength > 0L) responseLength else totalSize
                    var totalBytesRead = 0L
                    var lastEmitTimeMs = 0L
                    var lastEmittedProgress = -1

                    body.byteStream().use { inputStream ->
                        FileOutputStream(partFile).use { outputStream ->
                            val buffer = ByteArray(16 * 1024)
                            var bytesRead: Int
                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                outputStream.write(buffer, 0, bytesRead)
                                totalBytesRead += bytesRead
                                if (expectedLength > 0L) {
                                    val progress = ((totalBytesRead * 100L) / expectedLength).toInt().coerceIn(0, 99)
                                    val nowMs = System.currentTimeMillis()
                                    if (lastEmittedProgress < 0 || (nowMs - lastEmitTimeMs >= 250L && progress != lastEmittedProgress) || (progress == 99 && lastEmittedProgress != 99)) {
                                        lastEmitTimeMs = nowMs
                                        lastEmittedProgress = progress
                                        onProgress(progress)
                                    }
                                }
                            }
                            outputStream.flush()
                        }
                    }

                    if (totalBytesRead <= 4L || (expectedLength > 0L && totalBytesRead != expectedLength) || !hasZipMagicHeader(partFile)) {
                        partFile.delete()
                        withContext(Dispatchers.Main) {
                            showError(getString(R.string.download_failed))
                            onProgress(-1)
                        }
                        return@use
                    }

                    validateDownloadedApk(partFile)

                    if (apkFile.exists()) apkFile.delete()
                    if (!partFile.renameTo(apkFile)) {
                        partFile.copyTo(apkFile, overwrite = true)
                        partFile.delete()
                    }

                    withContext(Dispatchers.Main) {
                        hideError()
                        onProgress(100)
                        installApk(apkFile)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                apkFile.delete()
                withContext(Dispatchers.Main) { 
                    showError("${getString(R.string.download_failed)}: ${e.message}")
                    onProgress(-1)
                }
            }
        }
    }

    private fun resumePendingApkInstallIfAllowed() {
        val pendingFile = pendingInstallApkFile ?: return
        if (!pendingFile.exists() || pendingFile.length() <= 4L) {
            pendingInstallApkFile = null
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()) {
            pendingInstallApkFile = null
            installApk(pendingFile)
        }
    }

    private fun installApk(file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            pendingInstallApkFile = file
            try {
                val settingsIntent = Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                )
                startActivity(settingsIntent)
                return
            } catch (_: Exception) {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
                    return
                } catch (_: Exception) {
                    pendingInstallApkFile = null
                    showError(getString(R.string.tv_unknown_sources_unavailable))
                    return
                }
            }
        }

        pendingInstallApkFile = null
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            showError("${getString(R.string.download_failed)}: ${e.message}")
        }
    }

    private fun applyLocale() {
        val systemLocale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            android.content.res.Resources.getSystem().configuration.locales.get(0)
        } else {
            @Suppress("DEPRECATION")
            android.content.res.Resources.getSystem().configuration.locale
        }
        val locale = SupportedLanguages.resolveLocale(prefs.language, systemLocale)
        Log.d("PlayerActivity", "Applying locale: ${locale.language} (Raw: ${prefs.languageRaw})")
        
        java.util.Locale.setDefault(locale)
        
        val resources = resources
        val config = resources.configuration
        config.setLocale(locale)
        
        // Update both activity and application context resources
        @Suppress("DEPRECATION")
        resources.updateConfiguration(config, resources.displayMetrics)
        @Suppress("DEPRECATION")
        applicationContext.resources.updateConfiguration(config, resources.displayMetrics)
    }

    private fun setLanguage(lang: String) {
        prefs.language = lang
        applyLocale()
        recreate()
    }

    private fun cleanupBeforeExit() {
        activeUpdateDownloadJob?.cancel()
        activeUpdateDownloadJob = null
        activeUpdateDialog?.takeIf { it.isShowing }?.dismiss()
        activeUpdateDialog = null

        chatMarginAnimator?.cancel()
        chatMarginAnimator = null

        exitConfirmDialog?.takeIf { it.isShowing }?.dismiss()
        exitConfirmDialog = null

        loadingJob?.cancel()
        loadingJob = null
        vodLoadJob?.cancel()
        vodLoadJob = null
        tvLiveDvrPrefetchJob?.cancel()
        tvLiveDvrPrefetchJob = null
        tvLiveDvrLoadJob?.cancel()
        tvLiveDvrLoadJob = null
        if (::tvVodPlaybackController.isInitialized && tvVodPlaybackController.isActive) {
            tvVodPlaybackController.stopVod()
        }
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.release()
        }
        chatConnectJob?.cancel()
        chatConnectJob = null
        cleanupTvLoginSession(unloadWebView = false)
        if (::tvDailyRewardOverlay.isInitialized) {
            tvDailyRewardOverlay.cleanup()
        }
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.disconnect()
        }

        tagScrollAnimator?.cancel()
        tagScrollAnimator = null

        cancelMatureFocusGuard()
        clearPendingTvChatBuffer()
        unregisterTvNetworkCallback()
        stopStabilityWatchdog()
        resetTvStallState()
        stallHandler.removeCallbacksAndMessages(null)

        hideHandler.removeCallbacksAndMessages(null)
        channelInputHandler.removeCallbacksAndMessages(null)
        powerSavingHandler.removeCallbacksAndMessages(null)
        retryHandler.removeCallbacksAndMessages(null)
        chatHandler.removeCallbacksAndMessages(null)
        refreshHandler.removeCallbacksAndMessages(null)
        stabilityHandler.removeCallbacksAndMessages(null)
        statsHandler.removeCallbacksAndMessages(null)
        uptimeHandler.removeCallbacksAndMessages(null)
        zapHandler.removeCallbacksAndMessages(null)
        recoveryHandler.removeCallbacksAndMessages(null)
        cancelRevealVideoRunnable()

        if (!isCleanedUpForExit) {
            isCleanedUpForExit = true
            isBackgroundAudioEnabled = false
            try {
                stopService(Intent(this, PlaybackService::class.java))
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.cancel(NOTIFICATION_ID)
            } catch (_: Exception) {}

            mockChatSource?.stop()
            mockChatSource = null
            chatWebSocket?.onTvSetupSubscribeResult = null
            chatWebSocket?.onTvSetupUnsubscribed = null
            chatWebSocket?.onTvSetupEvent = null
            chatWebSocket?.disconnect()
            chatWebSocket = null

            try {
                ivsPlayer?.pause()
                ivsPlayer?.release()
            } catch (_: Exception) {}
            ivsPlayer = null
        }
    }

    private fun performSwitchToMobileUi() {
        DiagnosticLogger.i("TvPlayer", "performSwitchToMobileUi: switching from TV to Mobile UI")
        prefs.uiMode = AppPreferences.UI_MODE_MOBILE
        cleanupBeforeExit()
        startActivity(Intent(this, MobilePlayerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        })
        finish()
    }

    private fun switchToMobileUi() {
        if (isTvDevice() && !packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)) {
            val dlg = android.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.tv_switch_mobile_confirm_title))
                .setMessage(getString(R.string.tv_switch_mobile_confirm_message))
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton(getString(R.string.switch_to_mobile_ui)) { _, _ ->
                    performSwitchToMobileUi()
                }
                .create()
            dlg.show()
            dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.apply {
                isFocusable = true
                isFocusableInTouchMode = false
            }
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.apply {
                isFocusable = true
                isFocusableInTouchMode = false
            }
            ThemeEngine.styleAlertDialog(dlg, ThemeEngine.resolve(this, prefs))
            dlg.getButton(android.app.AlertDialog.BUTTON_NEGATIVE)?.requestFocus()
        } else {
            performSwitchToMobileUi()
        }
    }

    private fun showExitTvDialog() {
        if (isFinishing || isDestroyed) return
        if (exitConfirmDialog?.isShowing == true) return

        val builder = android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.tv_exit_dialog_title))
            .setMessage(getString(R.string.tv_exit_dialog_message))
            .setNegativeButton(getString(R.string.cancel)) { dlg, _ ->
                dlg.dismiss()
            }
            .setPositiveButton(getString(R.string.tv_exit_app_action)) { _, _ ->
                cleanupBeforeExit()
                finishAffinity()
            }
        if (prefs.showMobileUiInTvExitDialog) {
            builder.setNeutralButton(getString(R.string.switch_to_mobile_ui)) { _, _ ->
                switchToMobileUi()
            }
        }
        val dialog = builder.create()

        exitConfirmDialog = dialog
        dialog.setOnDismissListener {
            if (exitConfirmDialog === dialog) {
                exitConfirmDialog = null
            }
            enableImmersiveMode()
        }
        dialog.show()

        listOf(
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL),
            dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE),
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        ).forEach { btn ->
            btn?.isFocusable = true
            btn?.isFocusableInTouchMode = false
        }
        ThemeEngine.styleAlertDialog(dialog, ThemeEngine.resolve(this, prefs))
        val positiveBtn = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
        positiveBtn?.requestFocus()
        positiveBtn?.post { positiveBtn.requestFocus() }
    }

    private fun handleBackNavigation() {
        lastBackNavigationTimeMs = System.currentTimeMillis()

        if (binding.drawerLanguageContent.visibility == View.VISIBLE) {
            hideLanguageFilter()
            return
        }

        when (currentState) {
            MenuState.DRAWER -> {
                hideDrawer()
                return
            }
            MenuState.LOGIN -> {
                hideLoginPanel()
                return
            }
            MenuState.SEARCH -> {
                hideSearchPanel()
                return
            }
            MenuState.MATURE_WARNING -> {
                dismissMatureWarningAndRestoreSafeChannel()
                return
            }
            MenuState.DAILY_REWARD -> {
                if (::tvDailyRewardOverlay.isInitialized) {
                    tvDailyRewardOverlay.handleBackPressed()
                } else {
                    hideAllOverlays()
                }
                return
            }
            MenuState.QUALITY -> {
                if (prefs.animationsEnabled) {
                    binding.qualityPopup.animate().alpha(0f).translationY(20f).setDuration(200).withEndAction {
                        binding.qualityPopup.visibility = View.GONE
                    }.start()
                } else {
                    binding.qualityPopup.visibility = View.GONE
                }
                if (isVodPlaybackActive()) {
                    if (!tvVodPlaybackController.isControlsVisible) {
                        tvVodPlaybackController.showControls(focusSeekBar = false)
                    }
                    currentState = MenuState.VOD_CONTROLS
                    binding.tvVodControlsInclude.btnTvVodQuality.requestFocus()
                } else {
                    currentState = MenuState.QUICK_MENU
                    binding.btnQualityQuick.requestFocus()
                }
                return
            }
            MenuState.SIDEBAR -> {
                if (sidebarContext == "settings_sub" ||
                    sidebarContext == "settings_chat" ||
                    sidebarContext == "settings_engine" ||
                    sidebarContext == "settings_background" ||
                    sidebarContext == "settings_auto_pip" ||
                    sidebarContext == "settings_stall_timeout" ||
                    sidebarContext == "settings_palette"
                ) {
                    if (sidebarContext == "settings_engine" ||
                        sidebarContext == "settings_background" ||
                        sidebarContext == "settings_auto_pip" ||
                        sidebarContext == "settings_stall_timeout"
                    ) {
                        lastSubSettingsFocusId = if (sidebarContext == "settings_stall_timeout") "stall_timeout" else null
                        showPlayerSettings()
                    } else if (sidebarContext == "settings_palette") {
                        showAppearanceSettings(initialFocusId = "material_you_palette")
                    } else {
                        showSettingsSidebar()
                    }
                } else if (sidebarContext == "settings") {
                    showChannelSidebar(requestFocus = false)
                    showDrawer(focusType = "settings")
                } else {
                    hideAllOverlays()
                }
                return
            }
            else -> {}
        }

        if (::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible) {
            tvChannelProfileOverlay.hide()
            binding.playerContainer.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            currentState = if (isVodPlaybackActive() && tvVodPlaybackController.isControlsVisible) {
                MenuState.VOD_CONTROLS
            } else {
                MenuState.NONE
            }
            if (binding.btnOfflineOpenChannel.visibility == View.VISIBLE && !isVodPlaybackActive()) {
                binding.btnOfflineOpenChannel.requestFocus()
            } else {
                binding.focusSink.requestFocus()
            }
            if (allChannels.isEmpty() && !isVodPlaybackActive() && initialChannelsJob?.isActive != true) {
                loadInitialChannels()
            } else if (shouldRestoreLiveAfterChannelProfileClose()) {
                playCurrentChannel(useZapDelay = false, showInfo = true)
            }
            return
        }

        if (isVodPlaybackActive()) {
            if (tvVodPlaybackController.isControlsVisible) {
                tvVodPlaybackController.hideControls()
                currentState = MenuState.NONE
                binding.focusSink.requestFocus()
            } else if (isChatVisible) {
                hideChat()
            } else if (isLiveDvrActive()) {
                returnToLiveFromTvDvr()
            } else {
                val ch = tvVodPlaybackController.currentChannel
                stopVodPlaybackIfActive()
                if (ch != null) {
                    openChannelProfile(ch, refreshProgress = true)
                } else {
                    currentState = MenuState.NONE
                }
            }
            return
        }

        when (currentState) {
            MenuState.QUICK_MENU, MenuState.INFO -> {
                hideAllOverlays()
            }
            MenuState.CHANNEL_PROFILE, MenuState.VOD_CONTROLS -> {
                hideAllOverlays()
            }
            MenuState.NONE -> {
                if (isChatVisible) {
                    hideChat()
                } else {
                    showExitTvDialog()
                }
            }
            else -> {}
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            handleBackNavigation()
            return true
        }

        // Dedicated D-pad focus trap & zap escape for the 18+ Mature Warning overlay
        if (currentState == MenuState.MATURE_WARNING) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    binding.btnMatureAccept.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    binding.btnMatureExit.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!binding.btnMatureAccept.hasFocus() && !binding.btnMatureExit.hasFocus()) {
                        binding.btnMatureAccept.requestFocus()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if ((event?.repeatCount ?: 0) == 0) {
                        val targetBtn = if (binding.btnMatureExit.hasFocus()) {
                            binding.btnMatureExit
                        } else {
                            binding.btnMatureAccept
                        }
                        targetBtn.performClick()
                    }
                    true
                }
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    val targetIdx = resolveAdjacentChannelIndex(forward = true)
                    if (TvMatureGatePolicy.canZapFromMatureWarning(targetIdx, currentChannelIndex, isVodPlaybackActive())) {
                        hideAllOverlays()
                        currentChannelIndex = targetIdx!!
                        playCurrentChannel(useZapDelay = true)
                    }
                    true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    val targetIdx = resolveAdjacentChannelIndex(forward = false)
                    if (TvMatureGatePolicy.canZapFromMatureWarning(targetIdx, currentChannelIndex, isVodPlaybackActive())) {
                        hideAllOverlays()
                        currentChannelIndex = targetIdx!!
                        playCurrentChannel(useZapDelay = true)
                    }
                    true
                }
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> {
                    super.onKeyDown(keyCode, event)
                }
                else -> true
            }
        }

        // Dedicated D-pad focus trap & spin skip for TV Daily Reward overlay
        if (currentState == MenuState.DAILY_REWARD) {
            if (::tvDailyRewardOverlay.isInitialized && tvDailyRewardOverlay.isSpinning) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_SPACE -> {
                        if ((event?.repeatCount ?: 0) == 0) {
                            tvDailyRewardOverlay.skipSpin()
                        }
                        return true
                    }
                }
            }
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val root = binding.tvDailyRewardInclude.tvDailyRewardOverlay
                    val focused = root.findFocus()
                    if (focused != null) {
                        val direction = when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
                            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
                            KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
                            else -> View.FOCUS_RIGHT
                        }
                        val nextFocus = android.view.FocusFinder.getInstance()
                            .findNextFocus(root, focused, direction)
                        nextFocus?.requestFocus()
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE -> super.onKeyDown(keyCode, event)
                else -> true
            }
        }

        // Isolate Drawer, Login, and Quality states from global interactions
        if (currentState == MenuState.DRAWER || currentState == MenuState.LOGIN || currentState == MenuState.QUALITY || currentState == MenuState.SEARCH) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    if (currentState == MenuState.DRAWER) {
                        hideDrawer()
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (currentState == MenuState.DRAWER || currentState == MenuState.QUALITY) return true // Trap/Ignore
                    if (currentState == MenuState.LOGIN) {
                        val focused = binding.loginPanel.findFocus()
                        if (focused != null) {
                            android.view.FocusFinder.getInstance()
                                .findNextFocus(binding.loginPanel, focused, View.FOCUS_LEFT)
                                ?.requestFocus()
                        } else {
                            binding.loginEmailInput.requestFocus()
                        }
                        return true
                    }
                    return super.onKeyDown(keyCode, event)
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (currentState == MenuState.DRAWER || currentState == MenuState.QUALITY || currentState == MenuState.SEARCH) {
                        if (currentState == MenuState.DRAWER) {
                            if (binding.sidebarMenu.visibility == View.VISIBLE) {
                                hideDrawer()
                            } else {
                                showChannelSidebar()
                            }
                        }
                        return true
                    }
                    if (currentState == MenuState.LOGIN) {
                        val focused = binding.loginPanel.findFocus()
                        if (focused != null) {
                            android.view.FocusFinder.getInstance()
                                .findNextFocus(binding.loginPanel, focused, View.FOCUS_RIGHT)
                                ?.requestFocus()
                        } else {
                            binding.loginEmailInput.requestFocus()
                        }
                        return true
                    }
                    return super.onKeyDown(keyCode, event)
                }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val activeRecycler: androidx.recyclerview.widget.RecyclerView? = when {
                        currentState == MenuState.DRAWER && binding.drawerLanguageContent.visibility == View.VISIBLE ->
                            binding.drawerLanguageRecyclerView
                        currentState == MenuState.QUALITY ->
                            binding.qualityRecyclerView
                        else -> null
                    }
                    if (activeRecycler != null) {
                        val lm = activeRecycler.layoutManager as? LinearLayoutManager
                        val focusedChild = activeRecycler.focusedChild
                        val totalCount = activeRecycler.adapter?.itemCount ?: 0
                        if (lm != null && focusedChild != null && totalCount > 0) {
                            val pos = lm.getPosition(focusedChild)
                            if (pos >= 0) {
                                val nextPos = if (keyCode == KeyEvent.KEYCODE_DPAD_UP) pos - 1 else pos + 1
                                if (nextPos in 0 until totalCount) {
                                    activeRecycler.scrollToPosition(nextPos)
                                    activeRecycler.post {
                                        val vh = activeRecycler.findViewHolderForAdapterPosition(nextPos)
                                        if (vh != null) {
                                            vh.itemView.requestFocus()
                                        } else {
                                            activeRecycler.postDelayed({
                                                activeRecycler.findViewHolderForAdapterPosition(nextPos)?.itemView?.requestFocus()
                                            }, 50)
                                        }
                                    }
                                    return true
                                } else if (activeRecycler === binding.drawerLanguageRecyclerView && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                                    // Let FocusFinder move up to drawer back button if present
                                    val upTarget = android.view.FocusFinder.getInstance().findNextFocus(
                                        binding.drawerPanel, focusedChild, View.FOCUS_UP
                                    )
                                    if (upTarget != null) {
                                        upTarget.requestFocus()
                                    }
                                    return true
                                } else {
                                    return true
                                }
                            }
                        }
                    }

                    val root = when (currentState) {
                        MenuState.DRAWER -> binding.drawerPanel
                        MenuState.LOGIN -> binding.loginPanel
                        MenuState.QUALITY -> binding.qualityPopup
                        MenuState.SEARCH -> binding.searchPanel
                        else -> binding.root
                    }
                    val focused = root.findFocus()
                    if (focused != null) {
                        val direction = if (keyCode == KeyEvent.KEYCODE_DPAD_UP) View.FOCUS_UP else View.FOCUS_DOWN
                        val nextFocus = android.view.FocusFinder.getInstance().findNextFocus(
                            root, focused, direction
                        )
                        if (nextFocus != null) {
                            nextFocus.requestFocus()
                            return true // Consume event: successfully moved focus within panel
                        } else {
                            return true // Consume event: trap focus at boundaries
                        }
                    } else if (currentState == MenuState.LOGIN) {
                        binding.loginEmailInput.requestFocus()
                        return true
                    }
                    return super.onKeyDown(keyCode, event)
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    return super.onKeyDown(keyCode, event)
                }
                // Block all other keys (Channel switch, numbers, volume etc)
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN -> return true
            }
        }

        // Isolate TV Channel Profile overlay: let D-pad & Enter navigate GridLayoutManager/buttons cleanly
        if (::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible) {
            return when (keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_INFO,
                KeyEvent.KEYCODE_GUIDE,
                KeyEvent.KEYCODE_PROG_RED -> true
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9,
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> true
                else -> super.onKeyDown(keyCode, event)
            }
        }

        if (currentState == MenuState.SIDEBAR) {
            val layoutManager = binding.sidebarRecyclerView.layoutManager as? LinearLayoutManager
            val focusView = binding.sidebarRecyclerView.focusedChild
            if (focusView != null && layoutManager != null) {
                val position = layoutManager.getPosition(focusView)
                val totalCount = binding.sidebarRecyclerView.adapter?.itemCount ?: 0
                val repeatCount = event?.repeatCount ?: 0
                
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!isChannelMenu)
                            return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (position == 0) {
                            // At the beginning: only wrap-around on first press
                            if (repeatCount == 0) {
                                binding.sidebarRecyclerView.scrollToPosition(totalCount - 1)
                                binding.sidebarRecyclerView.post { 
                                    val vh = binding.sidebarRecyclerView.findViewHolderForAdapterPosition(totalCount - 1)
                                    if (vh != null) {
                                        vh.itemView.requestFocus()
                                    } else {
                                        binding.sidebarRecyclerView.postDelayed({
                                            binding.sidebarRecyclerView.findViewHolderForAdapterPosition(totalCount - 1)?.itemView?.requestFocus()
                                        }, 50)
                                    }
                                }
                            }
                            // Even if held down, consume event (prevent sticking)
                            return true
                        } else {
                            // Normal up movement
                            val newPos = position - 1
                            binding.sidebarRecyclerView.scrollToPosition(newPos)
                            binding.sidebarRecyclerView.post { 
                                val vh = binding.sidebarRecyclerView.findViewHolderForAdapterPosition(newPos)
                                if (vh != null) {
                                    vh.itemView.requestFocus()
                                } else {
                                    binding.sidebarRecyclerView.postDelayed({
                                        binding.sidebarRecyclerView.findViewHolderForAdapterPosition(newPos)?.itemView?.requestFocus()
                                    }, 50)
                                }
                            }
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (position == totalCount - 1) {
                            // At the end: only wrap-around on first press
                            if (repeatCount == 0) {
                                binding.sidebarRecyclerView.scrollToPosition(0)
                                binding.sidebarRecyclerView.post { 
                                    val vh = binding.sidebarRecyclerView.findViewHolderForAdapterPosition(0)
                                    if (vh != null) {
                                        vh.itemView.requestFocus()
                                    } else {
                                        binding.sidebarRecyclerView.postDelayed({
                                            binding.sidebarRecyclerView.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                                        }, 50)
                                    }
                                }
                            }
                            // Even if held down, consume event (prevent sticking)
                            return true
                        } else {
                            // Normal down movement
                            val newPos = position + 1
                            binding.sidebarRecyclerView.scrollToPosition(newPos)
                            binding.sidebarRecyclerView.post { 
                                val vh = binding.sidebarRecyclerView.findViewHolderForAdapterPosition(newPos)
                                if (vh != null) {
                                    vh.itemView.requestFocus()
                                } else {
                                    binding.sidebarRecyclerView.postDelayed({
                                        binding.sidebarRecyclerView.findViewHolderForAdapterPosition(newPos)?.itemView?.requestFocus()
                                    }, 50)
                                }
                            }
                            return true
                        }
                    }
                }
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (sidebarContext == "channels") {
                    showDrawer()
                }
                return true
            }
        }

        // Route media and D-pad keys to TV VOD controller when VOD playback is active
        if (isVodPlaybackActive()) {
            if (tvVodPlaybackController.handleKeyDown(keyCode, event)) {
                currentState = if (tvVodPlaybackController.isControlsVisible) {
                    MenuState.VOD_CONTROLS
                } else {
                    MenuState.NONE
                }
                return true
            }
            if (tvVodPlaybackController.isControlsVisible) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val root = binding.tvVodControlsInclude.tvVodControlsOverlay
                        val focused = root.findFocus()
                        if (focused != null) {
                            val direction = when (keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP
                                KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN
                                KeyEvent.KEYCODE_DPAD_LEFT -> View.FOCUS_LEFT
                                else -> View.FOCUS_RIGHT
                            }
                            val nextFocus = android.view.FocusFinder.getInstance()
                                .findNextFocus(root, focused, direction)
                            if (nextFocus != null) {
                                nextFocus.requestFocus()
                            }
                            return true
                        }
                        return super.onKeyDown(keyCode, event)
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> return super.onKeyDown(keyCode, event)
                    KeyEvent.KEYCODE_MENU -> {
                        showDrawer()
                        return true
                    }
                    else -> return true
                }
            }
            return when (keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    showDrawer()
                    true
                }
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (isLiveDvrActive()) {
                        nextChannel()
                    }
                    true
                }
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (isLiveDvrActive()) {
                        previousChannel()
                    }
                    true
                }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9,
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> true
                else -> super.onKeyDown(keyCode, event)
            }
        }
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (currentState == MenuState.INFO) {
                    nextChannel()
                    return true
                }
                if (currentState == MenuState.NONE) {
                    nextChannel()
                    return true
                }
                // Trap up in Quick Menu to prevent focus escaping
                if (currentState == MenuState.QUICK_MENU) {
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (currentState == MenuState.INFO) {
                    previousChannel()
                    return true
                }
                if (currentState == MenuState.NONE) {
                    previousChannel()
                    return true
                }
                // Trap down in Quick Menu to prevent focus escaping
                if (currentState == MenuState.QUICK_MENU) {
                    return true
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (currentState == MenuState.NONE || currentState == MenuState.INFO) {
                    if (!isChatVisible) showChat() else hideChat()
                    return true
                }
                // In Quick Menu: allow right navigation between buttons, trap only at last visible button
                if (currentState == MenuState.QUICK_MENU) {
                    val visibleButtons = getVisibleQuickMenuButtons()
                    if (visibleButtons.isNotEmpty() && currentFocus == visibleButtons.last()) {
                        return true // At last button, trap
                    }
                    // Otherwise let default focus handling move to next button
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (currentState == MenuState.NONE || currentState == MenuState.INFO) {
                    showChannelSidebar()
                    return true
                }
                // In Quick Menu: allow left navigation between buttons, trap only at first visible button
                if (currentState == MenuState.QUICK_MENU) {
                    val visibleButtons = getVisibleQuickMenuButtons()
                    if (visibleButtons.isNotEmpty() && currentFocus == visibleButtons.first()) {
                        return true // At first button, trap
                    }
                    // Otherwise let default focus handling move to previous button
                }
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (event != null && event.repeatCount > 0) return true
                if (currentState == MenuState.NONE) {
                    showInfoOverlay()
                    return true
                } else if (currentState == MenuState.INFO) {
                    showQuickMenu() // OK while info is visible opens Quick Menu
                    return true
                } else {
                    // In menus, simulate click on focused item (useful for mobile touch)
                    val focused = currentFocus
                    if (focused != null && focused.isFocusable) {
                        focused.performClick()
                        return true
                    }
                }
            }
            // CH+ / CH- and Media Next/Previous buttons
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                nextChannel()
                return true
            }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                previousChannel()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (currentState == MenuState.NONE || currentState == MenuState.INFO || currentState == MenuState.QUICK_MENU) {
                    hideAllOverlays()
                    enterTvLiveDvrMode(rewindSeconds = 20)
                    return true
                }
            }
            // Numeric keys (0-9)
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                val digit = keyCode - KeyEvent.KEYCODE_0
                handleChannelNumberInput(digit)
                return true
            }
            KeyEvent.KEYCODE_NUMPAD_0, KeyEvent.KEYCODE_NUMPAD_1, KeyEvent.KEYCODE_NUMPAD_2,
            KeyEvent.KEYCODE_NUMPAD_3, KeyEvent.KEYCODE_NUMPAD_4, KeyEvent.KEYCODE_NUMPAD_5,
            KeyEvent.KEYCODE_NUMPAD_6, KeyEvent.KEYCODE_NUMPAD_7, KeyEvent.KEYCODE_NUMPAD_8,
            KeyEvent.KEYCODE_NUMPAD_9 -> {
                val digit = keyCode - KeyEvent.KEYCODE_NUMPAD_0
                handleChannelNumberInput(digit)
                return true
            }

            // Menu button toggles Drawer; Info / Guide toggles Info -> Quick Menu
            KeyEvent.KEYCODE_MENU -> {
                if (currentState == MenuState.DRAWER) hideDrawer() else showDrawer()
                return true
            }
            KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_PROG_RED -> {
                when (currentState) {
                    MenuState.NONE -> showInfoOverlay()
                    MenuState.INFO -> showQuickMenu()
                    else -> hideAllOverlays()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        // Handle right click as BACK (ESC)
        if (event.action == android.view.MotionEvent.ACTION_BUTTON_PRESS &&
            event.buttonState == android.view.MotionEvent.BUTTON_SECONDARY) {
            handleBackNavigation()
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun resolveAdjacentChannelIndex(forward: Boolean): Int? {
        if (currentListMode == ListMode.SEARCH || allChannels.isEmpty()) return null
        val hasLive = allChannels.any { it.isLive }
        var candidate = currentChannelIndex
        for (step in 0 until allChannels.size) {
            candidate = if (forward) {
                TvModeRoutingPolicy.nextChannelIndex(
                    currentIndex = candidate,
                    channelCount = allChannels.size,
                    isSearchMode = false
                )
            } else {
                TvModeRoutingPolicy.previousChannelIndex(
                    currentIndex = candidate,
                    channelCount = allChannels.size,
                    isSearchMode = false
                )
            } ?: return null
            if (!hasLive || allChannels[candidate].isLive) {
                return candidate
            }
        }
        return null
    }

    private fun nextChannel() {
        val resolvedIdx = resolveAdjacentChannelIndex(forward = true) ?: return
        if (resolvedIdx == currentChannelIndex && !isVodPlaybackActive()) return
        currentChannelIndex = resolvedIdx
        playCurrentChannel(useZapDelay = true)
    }

    private fun previousChannel() {
        val resolvedIdx = resolveAdjacentChannelIndex(forward = false) ?: return
        if (resolvedIdx == currentChannelIndex && !isVodPlaybackActive()) return
        currentChannelIndex = resolvedIdx
        playCurrentChannel(useZapDelay = true)
    }

    private fun refreshActiveChannelDetails() {
        if (isVodPlaybackActive()) return
        val activeChannel = allChannels.getOrNull(currentChannelIndex) ?: return
        lifecycleScope.launch {
            repository.getLiveStreamDetails(activeChannel.slug).onSuccess { details: LivestreamResponse ->
                // Check safety again inside coroutine as list might have cleared during API call
                if (currentChannelIndex !in allChannels.indices) return@onSuccess
                
                // Use details.viewers if available, otherwise keep current count
                val viewers = details.viewers ?: activeChannel.viewerCount
                binding.viewerCount.text = formatViewerCount(viewers)
                binding.streamTitle.text = details.sessionTitle ?: activeChannel.title
                
                // Update underlying data list
                val newStartTime = details.createdAt?.let { parseIsoDate(it) } ?: activeChannel.startTimeMillis
                val updatedChannel = activeChannel.copy(
                    viewerCount = viewers,
                    title = details.sessionTitle ?: activeChannel.title,
                    startTimeMillis = newStartTime
                )
                allChannels[currentChannelIndex] = updatedChannel
                
                // Update UI elements directly for current channel
                binding.viewerCount.text = formatViewerCount(viewers)
                binding.streamTitle.text = updatedChannel.title
                
                // Parse created_at for uptime
                details.createdAt?.let { dateStr ->
                    streamCreatedAtMillis = parseIsoDate(dateStr)
                }

                // Re-enable Marquee only when info overlay is currently visible
                binding.streamTitle.isSelected = binding.channelInfoOverlay.visibility == View.VISIBLE
            }
        }
    }

    private fun refreshGlobalList() {
        if (isVodSessionOrLoading() || currentListMode == ListMode.SEARCH || allChannels.isEmpty()) return
        
        // Save the slug of the currently watched channel
        val currentSlug = allChannels.getOrNull(currentChannelIndex)?.slug
        
        val languages = prefs.streamLanguages.toList().takeIf { it.isNotEmpty() }
        lifecycleScope.launch {
            val result = if (currentListMode == ListMode.FOLLOWING && prefs.authToken != null) {
                repository.getFollowingLiveStreams(prefs.authToken!!)
            } else {
                repository.getFilteredLiveStreams(languages, null, prefs.globalSortMode)
            }

            result.onSuccess { data: dev.xacnio.kciktv.shared.data.repository.ChannelListData ->
                if (isVodSessionOrLoading()) return@onSuccess
                val filtered = data.channels.filter { !prefs.isCategoryBlocked(it.categoryName) }
                if (filtered.isNotEmpty()) {
                    // Check if the watched channel is in the new data
                    val newIndex = if (currentSlug != null) {
                        filtered.indexOfFirst { it.slug == currentSlug }
                    } else -1
                    
                    // CRITICAL FIX: 
                    // If the watched channel is NOT on the first page and we have already loaded more (paginated)
                    // channels, we don't reset the list completely and throw the user to the beginning.
                    if (newIndex == -1 && allChannels.size > filtered.size) {
                        Log.d("PlayerActivity", "Active channel not in first page, skipping global list reset to preserve position.")
                        return@onSuccess
                    }

                    // Update the list completely
                    allChannels.clear()
                    allChannels.addAll(filtered)
                    nextCursor = data.nextCursor
                    
                    if (newIndex != -1) {
                        currentChannelIndex = newIndex
                        val currentChannel = allChannels.getOrNull(currentChannelIndex) ?: return@onSuccess
                        
                        // Update UI
                        binding.viewerCount.text = formatViewerCount(currentChannel.viewerCount)
                        binding.streamTitle.text = currentChannel.title
                        binding.categoryName.text = currentChannel.categoryName ?: getString(R.string.live_stream)
                        binding.channelNumber.text = String.format("%02d", currentChannelIndex + 1)
                    } else {
                        // Find first safe channel (respecting hideMatureWarning & session acceptance)
                        val skipMature = TvMatureGatePolicy.shouldSkipMatureOnInitialLoad(
                            prefs.hideMatureWarning,
                            isMatureAcceptedForSession
                        )
                        val safeIndex = if (skipMature) {
                            allChannels.indexOfFirst { !it.isMature }
                        } else {
                            allChannels.indexOfFirst { it.isLive }
                        }
                        currentChannelIndex = if (safeIndex != -1) safeIndex else 0
                        
                        if (allChannels.isNotEmpty()) {
                            playCurrentChannel()
                        }
                    }
                    
                    // Update adapter
                    channelSidebarAdapter?.replaceChannels(allChannels, currentChannelIndex, nextCursor != null)

                    // If sidebar is visible (e.g. user just switched list mode), shift focus to the new channel
                    if (binding.sidebarMenu.visibility == View.VISIBLE && allChannels.isNotEmpty()) {
                        binding.sidebarRecyclerView.post {
                            val lm = binding.sidebarRecyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
                            lm?.scrollToPositionWithOffset(currentChannelIndex, 200)
                            
                            binding.sidebarRecyclerView.post {
                                val vh = binding.sidebarRecyclerView.findViewHolderForAdapterPosition(currentChannelIndex)
                                if (vh != null) {
                                    vh.itemView.requestFocus()
                                } else {
                                    // Retry if viewholder not ready
                                    binding.sidebarRecyclerView.postDelayed({
                                        binding.sidebarRecyclerView.findViewHolderForAdapterPosition(currentChannelIndex)?.itemView?.requestFocus()
                                    }, 100)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startRefreshTimer() {
        refreshHandler.removeCallbacks(activeChannelRefreshRunnable)
        refreshHandler.removeCallbacks(globalListRefreshRunnable)
        
        // Always refresh active channel every 30s while player is active
        refreshHandler.postDelayed(activeChannelRefreshRunnable, 30000L)
        
        // Refresh list based on settings
        if (prefs.autoRefreshInterval != -1) {
            val interval = prefs.autoRefreshInterval * 60000L
            refreshHandler.postDelayed(globalListRefreshRunnable, interval)
        }
    }

    private fun showError(msg: String) {
        binding.errorPanel.visibility = View.VISIBLE
        binding.errorText.text = msg
    }
    
    private fun hideError() {
        binding.errorPanel.visibility = View.GONE
    }
    
    private fun scheduleRetry() {
        // Cancel previous retry
        retryHandler.removeCallbacksAndMessages(null)
        
        // Check maximum retry count
        if (retryCount >= maxRetryCount) {
            showError(getString(R.string.connection_failed))
            cancelTvStallTimers(clearBufferingStart = true)
            setTvKeepScreenOn(false)
            markCurrentChannelOffline()
            return
        }
        
        retryCount++
        showError(getString(R.string.stream_error_retrying, retryCount, maxRetryCount))
        
        // Retry after 3 seconds
        retryHandler.postDelayed({
            retryCurrentChannel()
        }, retryDelayMs)
    }
    
    private fun resetRetryCount() {
        retryCount = 0
        retryHandler.removeCallbacksAndMessages(null)
    }
    
    private fun retryCurrentChannel() {
        val channel = allChannels.getOrNull(currentChannelIndex) ?: return
        
        lifecycleScope.launch {
            // First get the current details of the channel (for Offline banner etc.)
            repository.getChannelDetails(channel.slug).onSuccess { fullDetails ->
                val isLive = fullDetails.livestream != null
                
                if (isLive) {
                    // standardize retry to use playCurrentChannel
                    playCurrentChannel(useZapDelay = false, showInfo = false, keepBanner = true, isRetry = true)
                } else {
                    // Channel is truly offline
                    resetRetryCount()
                    markCurrentChannelWithOfflineBanner(fullDetails)
                }
            }.onFailure {
                // If we get an API error, fall back to default offline state
                resetRetryCount()
                markCurrentChannelOffline()
            }
        }
    }

    private fun markCurrentChannelWithOfflineBanner(details: dev.xacnio.kciktv.shared.data.model.ChannelDetailResponse) {
        val currentIndex = currentChannelIndex
        val channel = allChannels.getOrNull(currentIndex) ?: return
        
        // Preserve current banner if API returns null
        val offlineBanner = details.offlineBannerImage?.src ?: details.offlineBannerImage?.url ?: channel.offlineBannerUrl
        
        val offlineChannel = channel.copy(
            isLive = false,
            viewerCount = 0,
            title = details.livestream?.sessionTitle ?: getString(R.string.stream_offline),
            categoryName = details.livestream?.categories?.firstOrNull()?.name,
            offlineBannerUrl = offlineBanner
        )
        allChannels[currentIndex] = offlineChannel
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.disconnect()
        }
        updateChannelUIForOffline(offlineChannel)
        
        ivsPlayer?.pause()
        binding.playerView.visibility = View.GONE
        channelSidebarAdapter?.notifyItemChanged(currentIndex)
        showError(getString(R.string.stream_offline))
    }
    
    private fun markCurrentChannelOffline() {
        val currentIndex = currentChannelIndex
        val channel = allChannels.getOrNull(currentIndex) ?: return
        
        // Update channel as offline
        val offlineChannel = channel.copy(
            isLive = false,
            viewerCount = 0,
            title = "",
            categoryName = null
        )
        allChannels[currentIndex] = offlineChannel
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.disconnect()
        }
        
        // Update UI - Show offline state
        updateChannelUIForOffline(offlineChannel)
        
        // Stop player
        ivsPlayer?.pause()
        binding.playerView.visibility = View.GONE
        
        // Update adapter if sidebar is open
        channelSidebarAdapter?.notifyItemChanged(currentIndex)
        
        showError(getString(R.string.stream_offline))
    }
    private fun updateChannelUIForOffline(channel: ChannelItem) {
        cancelRevealVideoRunnable()
        binding.channelName.text = channel.username
        binding.streamTitle.text = getString(R.string.stream_offline)
        binding.streamTitle.isSelected = false
        binding.channelNumber.text = String.format("%02d", currentChannelIndex + 1)
        
        // Hide ALL live-only components explicitly
        binding.viewerCount.visibility = View.GONE
        binding.viewerIcon.visibility = View.GONE
        binding.categoryName.visibility = View.GONE
        binding.qualityBadge.visibility = View.GONE
        binding.fpsBadge.visibility = View.GONE
        binding.tagContainer.visibility = View.GONE
        
        binding.sidebarLoadingBar.visibility = View.GONE
        binding.loadingThumbnailView.visibility = View.GONE 
        
        Glide.with(this).load(channel.getEffectiveProfilePicUrl()).circleCrop().into(binding.profileImage)
        
        // Ensure banner is behind menus (Menus are 10dp, Banner 1dp is fine)
        binding.playerView.visibility = View.GONE
        binding.offlineBannerView.visibility = View.VISIBLE
        binding.btnOfflineOpenChannel.visibility = View.VISIBLE
        if (currentState == MenuState.NONE && !(::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible)) {
            binding.btnOfflineOpenChannel.post {
                if (binding.btnOfflineOpenChannel.visibility == View.VISIBLE &&
                    currentState == MenuState.NONE &&
                    !(::tvChannelProfileOverlay.isInitialized && tvChannelProfileOverlay.isVisible)
                ) {
                    binding.btnOfflineOpenChannel.requestFocus()
                }
            }
        }
        
        val bannerUrl = channel.getEffectiveOfflineBannerUrl()
        val defaultThumb = Constants.Urls.DEFAULT_LIVESTREAM_THUMBNAIL
        val currentBannerUrl = binding.offlineBannerView.tag as? String
        
        // Only reload if the URL has actually changed
        if (currentBannerUrl != bannerUrl) {
            binding.offlineBannerView.tag = bannerUrl
            Glide.with(this)
                .load(bannerUrl)
                .centerCrop()
                .placeholder(binding.offlineBannerView.drawable ?: ColorDrawable(Color.BLACK))
                .error(Glide.with(this).load(defaultThumb).centerCrop())
                .into(binding.offlineBannerView)
        }
    }
    private fun Int.toPx(): Float = this * resources.displayMetrics.density
    
    // ==================== Channel Number Input ====================
    
    private fun handleChannelNumberInput(digit: Int) {
        channelInputBuffer.append(digit)
        updateChannelInputOverlay()
        
        // Cancel previous timer
        channelInputHandler.removeCallbacks(channelInputRunnable)
        
        // Process after 1.5 seconds (no digit limit)
        channelInputHandler.postDelayed(channelInputRunnable, 1500)
    }
    
    private fun updateChannelInputOverlay() {
        binding.channelInputOverlay.visibility = View.VISIBLE
        binding.channelInputText.text = channelInputBuffer.toString()
        
        // Animation
        if (prefs.animationsEnabled) {
            binding.channelInputOverlay.alpha = 0f
            binding.channelInputOverlay.scaleX = 1.2f
            binding.channelInputOverlay.scaleY = 1.2f
            binding.channelInputOverlay.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150)
                .start()
        } else {
            binding.channelInputOverlay.alpha = 1f
        }
    }
    
    private fun processChannelInput() {
        channelInputHandler.removeCallbacks(channelInputRunnable)
        
        val input = channelInputBuffer.toString()
        channelInputBuffer.clear()
        
        val targetChannel = input.toIntOrNull()
        if (targetChannel != null && targetChannel in 1..allChannels.size) {
            currentChannelIndex = targetChannel - 1
            playCurrentChannel()
        } else {
            AppToast.makeText(this, getString(R.string.channel_not_found, input), Toast.LENGTH_SHORT).show()
        }
        
        hideChannelInputOverlay()
    }
    
    private fun hideChannelInputOverlay() {
        if (prefs.animationsEnabled) {
            binding.channelInputOverlay.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction { binding.channelInputOverlay.visibility = View.GONE }
                .start()
        } else {
            binding.channelInputOverlay.visibility = View.GONE
        }
    }
    
    // ==================== Chat ====================
    
    private fun toggleChat() {
        hideAllOverlays()
        if (isChatVisible) {
            hideChat()
        } else {
            showChat()
        }
    }
    
    private fun showChat() {
        val channel = (if (isVodPlaybackActive()) tvVodPlaybackController.currentChannel else null)
            ?: allChannels.getOrNull(currentChannelIndex)
            ?: return
        
        chatMarginAnimator?.cancel()
        chatMarginAnimator = null
        binding.chatPanel.animate().withEndAction(null).cancel()

        isChatVisible = true
        
        // Make panel visible
        binding.chatPanel.visibility = View.VISIBLE
        
        // Animation values
        val chatWidthPx = (300f * resources.displayMetrics.density).toInt()
        
        if (prefs.animationsEnabled) {
            // Chat slide in from right
            binding.chatPanel.translationX = chatWidthPx.toFloat()
            binding.chatPanel.animate()
                .translationX(0f)
                .setDuration(300)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
            
            // Player container smooth shrink with margin animation
            val marginAnimator = ValueAnimator.ofInt(0, chatWidthPx)
            marginAnimator.duration = 300
            marginAnimator.interpolator = AccelerateDecelerateInterpolator()
            marginAnimator.addUpdateListener { animation ->
                val animatedValue = animation.animatedValue as Int
                val lp = binding.playerContainer.layoutParams as FrameLayout.LayoutParams
                lp.marginEnd = animatedValue
                binding.playerContainer.layoutParams = lp
            }
            chatMarginAnimator = marginAnimator
            marginAnimator.start()
        } else {
            binding.chatPanel.translationX = 0f
            val lp = binding.playerContainer.layoutParams as FrameLayout.LayoutParams
            lp.marginEnd = chatWidthPx
            binding.playerContainer.layoutParams = lp
        }
        
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.updateEnvironment(
                isChatVisible = true,
                isPipMode = isPipMode,
                isActivityStarted = isActivityStarted
            )
        }
        if (!isVodSessionOrLoading()) {
            // Start/Update live chat session (will subscribe to chat since isChatVisible is now true)
            connectToChat(channel.slug)
        }
    }
    
    private fun hideChat() {
        chatMarginAnimator?.cancel()
        chatMarginAnimator = null
        binding.chatPanel.animate().withEndAction(null).cancel()

        isChatVisible = false
        clearPendingTvChatBuffer()

        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.updateEnvironment(
                isChatVisible = false,
                isPipMode = isPipMode,
                isActivityStarted = isActivityStarted
            )
        }

        if (!isVodPlaybackActive()) {
            // Unsubscribe from chat to save data, but keep connection for channel events
            chatWebSocket?.unsubscribeFromChat()
            chatAdapter?.clearMessages()
        }
        
        val chatWidthPx = (300f * resources.displayMetrics.density).toInt()
        val currentMargin = (binding.playerContainer.layoutParams as FrameLayout.LayoutParams).marginEnd
        
        if (prefs.animationsEnabled) {
            // Chat slide out to right
            binding.chatPanel.animate()
                .translationX(chatWidthPx.toFloat())
                .setDuration(250)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .withEndAction {
                    binding.chatPanel.visibility = View.GONE
                    if (!isChatVisible) {
                        chatAdapter?.clearMessages()
                    }
                }
                .start()
            
            // Player container smooth grow with margin animation
            val marginAnimator = ValueAnimator.ofInt(currentMargin, 0)
            marginAnimator.duration = 250
            marginAnimator.interpolator = AccelerateDecelerateInterpolator()
            marginAnimator.addUpdateListener { animation ->
                val animatedValue = animation.animatedValue as Int
                val lp = binding.playerContainer.layoutParams as FrameLayout.LayoutParams
                lp.marginEnd = animatedValue
                binding.playerContainer.layoutParams = lp
            }
            chatMarginAnimator = marginAnimator
            marginAnimator.start()
        } else {
            binding.chatPanel.visibility = View.GONE
            binding.chatPanel.translationX = chatWidthPx.toFloat()
            chatAdapter?.clearMessages()
            val lp = binding.playerContainer.layoutParams as FrameLayout.LayoutParams
            lp.marginEnd = 0
            binding.playerContainer.layoutParams = lp
        }
    }
    
    private fun connectToChat(slug: String) {
        if (isVodSessionOrLoading()) {
            Log.d("PlayerActivity", "connectToChat: skipping live chat while VOD playback is active (slug=$slug)")
            return
        }
        val slugChanged = lastSubscribedSlug != slug
        val chatMessagesEmpty = chatAdapter?.currentList?.isEmpty() != false
        Log.d("PlayerActivity", "connectToChat - slug: $slug, changed: $slugChanged, chatVisible: $isChatVisible, messagesEmpty: $chatMessagesEmpty, lastSlug: $lastSubscribedSlug")
        
        // Cancel any previous connection attempt for other slugs
        chatConnectJob?.cancel()
        
        // If slug changed, disconnect WebSocket completely and clear messages
        if (slugChanged) {
            Log.d("PlayerActivity", "Slug changed - disconnecting WebSocket and clearing messages")
            clearPendingTvChatBuffer()
            mockChatSource?.stop()
            mockChatSource = null
            chatWebSocket?.disconnect()
            activeViewerChannelSlug = null
            activeViewerChannelId = null
            activeViewerLivestreamId = null
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }
            if (isChatVisible) {
                chatHandler.post {
                    chatAdapter?.clearMessages()
                }
            }
        }

        // Update lastSubscribedSlug BEFORE API call to prevent race conditions
        lastSubscribedSlug = slug

        // Connect WebSocket (will be a fresh connection if we just disconnected)
        chatWebSocket?.connect()
        
        chatConnectJob = lifecycleScope.launch {
            repository.getChatInfo(slug).onSuccess { chatInfo ->
                if (isVodSessionOrLoading()) return@onSuccess
                Log.d("PlayerActivity", "getChatInfo success - chatroomId: ${chatInfo.chatroomId}, channelId: ${chatInfo.channelId}")
                
                // Update uptime from chatInfo if available
                chatInfo.startTimeMillis?.let {
                    streamCreatedAtMillis = it
                    chatHandler.post {
                        updateUptimeDisplay()
                    }
                }

                // 1. Subscribe to channel events (e.g., StreamerIsLive)
                chatWebSocket?.subscribeToChannelEvents(chatInfo.channelId)

                // Connect/update TV watch-time tracking session when live, non-VOD, non-mature-gated
                if (lastSubscribedSlug == slug) {
                    syncViewerSessionForCurrentChannel(
                        resolvedSlug = slug,
                        resolvedChannelId = chatInfo.channelId,
                        resolvedLivestreamId = chatInfo.livestreamId
                    )
                }

                // Mock live chat
                if (dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled && isChatVisible && mockChatSource == null) {
                    mockChatSource = dev.xacnio.kciktv.shared.data.mock.MockChatSource(chatInfo.chatroomId) { message ->
                        chatHandler.post { addChatMessage(message) }
                    }
                    mockChatSource?.start(lifecycleScope)
                }

                // 2. Manage Chat Subscription
                if (isChatVisible) {
                    chatHandler.post {
                        chatAdapter?.setSubscriberBadges(chatInfo.subscriberBadges)
                    }

                    // Subscribe to chat
                    chatWebSocket?.subscribeToChat(chatInfo.chatroomId)
                    
                    // Fetch history if:
                    // 1. Slug changed (new channel), OR
                    // 2. Chat was empty (chat just opened)
                    val shouldFetchHistory = slugChanged || chatMessagesEmpty
                    Log.d("PlayerActivity", "shouldFetchHistory: $shouldFetchHistory (slugChanged: $slugChanged, messagesEmpty: $chatMessagesEmpty)")
                    
                    if (shouldFetchHistory) {
                        repository.getChatHistory(chatInfo.channelId).onSuccess { historyResult ->
                            // Double-check we're still on the same slug (user might have switched again)
                            if (lastSubscribedSlug == slug && !isVodSessionOrLoading()) {
                                val historyMessages = filterBlacklistedTvMessages(historyResult.messages)
                                chatHandler.post {
                                    if (historyMessages.isNotEmpty()) {
                                        Log.d("PlayerActivity", "Merging ${historyMessages.size} history messages for $slug")
                                        chatAdapter?.addMessages(historyMessages)
                                        // Scroll to bottom after adding history
                                        binding.chatRecyclerView.postDelayed({
                                            binding.chatRecyclerView.scrollToPosition(chatAdapter?.itemCount?.minus(1) ?: 0)
                                        }, 100)
                                    }
                                }
                            } else {
                                Log.d("PlayerActivity", "Discarding history for $slug - user switched to $lastSubscribedSlug")
                            }
                        }.onFailure { error ->
                            Log.e("PlayerActivity", "Chat history failed: ${error.message}")
                        }
                    }
                } else {
                    // Chat hidden: Don't subscribe to chat, but keep connection for channel events
                    Log.d("PlayerActivity", "Chat not visible - not subscribing to chat")
                }
                
                chatHandler.post {
                    updateChatConnectionIndicator()
                }
            }.onFailure { error ->
                Log.e("PlayerActivity", "getChatInfo failed: ${error.message}")
                chatHandler.post {
                    updateChatConnectionIndicator()
                }
            }
        }
    }
    
    private fun refreshTvBlacklistCache() {
        cachedBlockedWords = ChatBlacklistPolicy.parseBlockedWords(prefs.chatBlacklistWords)
        cachedBlockedUsers = ChatBlacklistPolicy.parseBlockedUsers(prefs.chatBlacklistUsers)
        val blockedWords = cachedBlockedWords
        val blockedUsers = cachedBlockedUsers
        val hasFilters = blockedWords.isNotEmpty() || blockedUsers.isNotEmpty()

        if (hasFilters) {
            synchronized(pendingChatMessages) {
                val iterator = pendingChatMessages.listIterator()
                while (iterator.hasNext()) {
                    val msg = iterator.next()
                    if (isTvMessageBlacklisted(msg)) {
                        iterator.remove()
                    } else {
                        val sanitized = ChatQuoteFilter.sanitizeMessage(msg, blockedWords, blockedUsers, hideBots = false)
                        if (sanitized !== msg) {
                            iterator.set(sanitized)
                        }
                    }
                }
            }
        }

        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                chatAdapter?.setQuoteFilters(blockedWords, blockedUsers, hideBots = false)
                if (hasFilters) {
                    chatAdapter?.removeMatching { isTvMessageBlacklisted(it) }
                }
            }
        }
    }

    private fun isTvMessageBlacklisted(message: ChatMessage): Boolean {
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

    private fun filterBlacklistedTvMessages(messages: List<ChatMessage>): List<ChatMessage> {
        val blockedWords = cachedBlockedWords
        val blockedUsers = cachedBlockedUsers
        if (blockedWords.isEmpty() && blockedUsers.isEmpty()) return messages
        return messages.mapNotNull { msg ->
            if (isTvMessageBlacklisted(msg)) {
                null
            } else {
                ChatQuoteFilter.sanitizeMessage(msg, blockedWords, blockedUsers, hideBots = false)
            }
        }
    }

    private fun clearPendingTvChatBuffer() {
        chatHandler.removeCallbacks(flushChatRunnable)
        isChatFlushScheduled = false
        synchronized(pendingChatMessages) {
            pendingChatMessages.clear()
        }
    }

    private fun enqueueTvChatMessage(message: ChatMessage) {
        if (!isChatVisible || isPipMode || isVodPlaybackActive()) return
        if (isTvMessageBlacklisted(message)) return
        val sanitizedMessage = ChatQuoteFilter.sanitizeMessage(
            message = message,
            blockedWords = cachedBlockedWords,
            blockedUsers = cachedBlockedUsers,
            hideBots = false
        )
        synchronized(pendingChatMessages) {
            pendingChatMessages.add(sanitizedMessage)
            if (pendingChatMessages.size > 120) {
                pendingChatMessages.subList(0, pendingChatMessages.size - 120).clear()
            }
        }
        if (!isChatFlushScheduled) {
            val intervalMs = maxOf(
                ChatFlushPolicy.DEFAULT_REFRESH_RATE_MS,
                ChatFlushPolicy.normalizeRefreshRateMs(prefs.chatRefreshRate)
            )
            val delayMs = ChatFlushPolicy.computeNextFlushDelayMs(
                effectiveIntervalMs = intervalMs,
                nowMs = SystemClock.uptimeMillis(),
                lastFlushMs = lastChatFlushUptimeMs
            )
            isChatFlushScheduled = true
            chatHandler.postDelayed(flushChatRunnable, delayMs)
        }
    }

    private fun flushPendingTvChatMessages() {
        if (!isChatVisible || isPipMode || isVodPlaybackActive()) {
            synchronized(pendingChatMessages) { pendingChatMessages.clear() }
            return
        }
        val batch = synchronized(pendingChatMessages) {
            if (pendingChatMessages.isEmpty()) return
            val copy = ArrayList(pendingChatMessages)
            pendingChatMessages.clear()
            copy
        }
        lastChatFlushUptimeMs = SystemClock.uptimeMillis()
        chatAdapter?.addMessages(batch, onCommit = {
            if (isChatVisible && !isPipMode) {
                val count = chatAdapter?.itemCount ?: 0
                if (count > 0) {
                    binding.chatRecyclerView.scrollToPosition(count - 1)
                }
            }
        })
    }

    private fun addChatMessage(message: ChatMessage) {
        enqueueTvChatMessage(message)
    }
    
    private fun updateChatConnectionIndicator() {
        // UI element removed
    }
    
    private fun reconnectChatIfNeeded() {
        val channel = allChannels.getOrNull(currentChannelIndex) ?: return
        connectToChat(channel.slug)
    }
    
    override fun onStart() {
        super.onStart()
        isActivityStarted = true
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.updateEnvironment(
                isChatVisible = isChatVisible,
                isPipMode = isPipMode,
                isActivityStarted = true
            )
        }
    }

    override fun onResume() { 
        super.onResume()
        isActivityStarted = true
        registerTvNetworkCallback()
        resumePendingApkInstallIfAllowed()
        // Restore high quality when returning to foreground (service keeps running)
        setPowerSavingPlayback(false)
        // Don't handle resume if in PIP mode (handled in onPictureInPictureModeChanged)
        if (isPipMode) {
            return
        }
        val selectedChannel = allChannels.getOrNull(currentChannelIndex)
        val rawResumeAction = TvMatureGatePolicy.resolveResumePlaybackAction(
            isVodPlaybackActive = isVodPlaybackActive(),
            isMatureWarningVisible = currentState == MenuState.MATURE_WARNING,
            isUserPaused = isUserPaused,
            selectedChannelSlug = selectedChannel?.slug,
            selectedChannelIsLive = selectedChannel?.isLive == true,
            selectedChannelIsMature = selectedChannel?.isMature == true,
            hideMatureWarningPref = prefs.hideMatureWarning,
            isMatureAcceptedForSession = isMatureAcceptedForSession,
            loadedLiveSourceSlug = loadedLiveSourceSlug,
            pendingChannelSlug = pendingChannelSlug,
            pendingMatureGateSlug = pendingMatureGateSlug
        )
        val resumeAction = if (currentState == MenuState.LOGIN) {
            pendingResumeAfterLoginClose = true
            if (rawResumeAction == TvMatureGatePolicy.ResumePlaybackAction.RESUME_LOADED_PLAYER) {
                rawResumeAction
            } else {
                TvMatureGatePolicy.ResumePlaybackAction.NONE
            }
        } else {
            pendingResumeAfterLoginClose = false
            rawResumeAction
        }
        when (resumeAction) {
            TvMatureGatePolicy.ResumePlaybackAction.SHOW_MATURE_WARNING -> {
                ivsPlayer?.pause()
                binding.playerView.visibility = View.VISIBLE
                binding.loadingThumbnailView.visibility = View.VISIBLE
                binding.loadingThumbnailView.setImageDrawable(ColorDrawable(Color.BLACK))
                showMatureWarning()
            }
            TvMatureGatePolicy.ResumePlaybackAction.LOAD_SELECTED_CHANNEL -> {
                playCurrentChannel(useZapDelay = false, showInfo = true)
            }
            TvMatureGatePolicy.ResumePlaybackAction.RESUME_LOADED_PLAYER -> {
                ivsPlayer?.play()
            }
            TvMatureGatePolicy.ResumePlaybackAction.NONE -> Unit
        }
        if (currentState == MenuState.LOGIN) {
            if (isLoginWebViewInitialized) {
                setTvLoginWebViewActive(true)
                try {
                    binding.loginWebView.onResume()
                } catch (_: Exception) {}
            }
            val ws = chatWebSocket
            val activeUuid = tvQrLoginStateMachine.state.uuid
            val isWsConnected = ws?.isConnected() == true
            val isSubscribed = activeUuid?.let { ws?.isTvSetupSubscribed(it) } == true
            if (tvQrLoginStateMachine.shouldRestartOnResume(isWsConnected, isSubscribed)) {
                startTvLoginFlow(reason = "resume")
            }
        }
        startRefreshTimer()
        if (::tvDailyRewardOverlay.isInitialized) {
            tvDailyRewardOverlay.refreshAvailability()
        }
        // Reconnect chat if it was visible
        var reconnectedChatForLive = false
        if (isVodSessionOrLoading()) {
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = isChatVisible,
                    isPipMode = isPipMode,
                    isActivityStarted = true
                )
            }
        } else if (isChatVisible && currentState != MenuState.LOGIN) {
            val activeChannel = allChannels.getOrNull(currentChannelIndex)
            activeChannel?.let { channel ->
                connectToChat(channel.slug)
                if (channel.slug == selectedChannel?.slug) {
                    reconnectedChatForLive = true
                }
            }
        }
        // Reconnect live watch-time session on resume even if chat is hidden
        if (!isVodSessionOrLoading() &&
            selectedChannel?.isLive == true &&
            resumeAction != TvMatureGatePolicy.ResumePlaybackAction.SHOW_MATURE_WARNING &&
            resumeAction != TvMatureGatePolicy.ResumePlaybackAction.LOAD_SELECTED_CHANNEL &&
            currentState != MenuState.MATURE_WARNING &&
            currentState != MenuState.LOGIN &&
            pendingMatureGateSlug == null
        ) {
            if (activeViewerChannelSlug.equals(selectedChannel.slug, ignoreCase = true) && activeViewerLivestreamId != null) {
                syncViewerSessionForCurrentChannel()
            } else if (!reconnectedChatForLive) {
                connectToChat(selectedChannel.slug)
            }
        }
    }

    private fun reconcileDeferredResumeAfterLoginClose() {
        if (!pendingResumeAfterLoginClose) return
        if (isFinishing || isDestroyed || isPipMode || currentState == MenuState.LOGIN) return
        pendingResumeAfterLoginClose = false

        val selectedChannel = allChannels.getOrNull(currentChannelIndex)
        val resumeAction = TvMatureGatePolicy.resolveResumePlaybackAction(
            isVodPlaybackActive = isVodPlaybackActive(),
            isMatureWarningVisible = currentState == MenuState.MATURE_WARNING,
            isUserPaused = isUserPaused,
            selectedChannelSlug = selectedChannel?.slug,
            selectedChannelIsLive = selectedChannel?.isLive == true,
            selectedChannelIsMature = selectedChannel?.isMature == true,
            hideMatureWarningPref = prefs.hideMatureWarning,
            isMatureAcceptedForSession = isMatureAcceptedForSession,
            loadedLiveSourceSlug = loadedLiveSourceSlug,
            pendingChannelSlug = pendingChannelSlug,
            pendingMatureGateSlug = pendingMatureGateSlug
        )
        when (resumeAction) {
            TvMatureGatePolicy.ResumePlaybackAction.SHOW_MATURE_WARNING -> {
                ivsPlayer?.pause()
                binding.loadingThumbnailView.visibility = View.VISIBLE
                binding.loadingThumbnailView.setImageDrawable(ColorDrawable(Color.BLACK))
                showMatureWarning()
            }
            TvMatureGatePolicy.ResumePlaybackAction.LOAD_SELECTED_CHANNEL -> {
                playCurrentChannel(useZapDelay = false, showInfo = false)
            }
            TvMatureGatePolicy.ResumePlaybackAction.RESUME_LOADED_PLAYER -> {
                ivsPlayer?.play()
            }
            TvMatureGatePolicy.ResumePlaybackAction.NONE -> Unit
        }

        var reconnectedChatForLive = false
        if (isVodSessionOrLoading()) {
            if (::tvVodChatReplayController.isInitialized) {
                tvVodChatReplayController.updateEnvironment(
                    isChatVisible = isChatVisible,
                    isPipMode = isPipMode,
                    isActivityStarted = isActivityStarted
                )
            }
        } else if (isChatVisible) {
            val activeChannel = allChannels.getOrNull(currentChannelIndex)
            activeChannel?.let { channel ->
                connectToChat(channel.slug)
                if (channel.slug == selectedChannel?.slug) {
                    reconnectedChatForLive = true
                }
            }
        }

        if (!isVodSessionOrLoading() &&
            selectedChannel?.isLive == true &&
            resumeAction != TvMatureGatePolicy.ResumePlaybackAction.SHOW_MATURE_WARNING &&
            resumeAction != TvMatureGatePolicy.ResumePlaybackAction.LOAD_SELECTED_CHANNEL &&
            currentState != MenuState.MATURE_WARNING &&
            pendingMatureGateSlug == null
        ) {
            if (activeViewerChannelSlug.equals(selectedChannel.slug, ignoreCase = true) && activeViewerLivestreamId != null) {
                syncViewerSessionForCurrentChannel()
            } else if (!reconnectedChatForLive) {
                connectToChat(selectedChannel.slug)
            }
        }
    }

    override fun onDestroy() { 
        super.onDestroy()
        try {
            unregisterReceiver(pipReceiver)
            unregisterReceiver(screenStateReceiver)
            unregisterReceiver(stopPlaybackReceiver)
        } catch (_: Exception) {}
        chatWebSocket?.onTvSetupSubscribeResult = null
        chatWebSocket?.onTvSetupUnsubscribed = null
        chatWebSocket?.onTvSetupEvent = null
        mediaSession?.release()
        mediaSession = null
        cleanupBeforeExit()
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.release()
        }
        if (::tvViewerSessionController.isInitialized) {
            tvViewerSessionController.release()
        }
        if (::tvDailyRewardOverlay.isInitialized) {
            tvDailyRewardOverlay.cleanup()
        }
        if (::binding.isInitialized) {
            try {
                if (isLoginWebViewInitialized) {
                    binding.loginWebView.stopLoading()
                    binding.loginWebView.removeJavascriptInterface("KCIKTVLogin")
                    binding.loginWebView.loadUrl("about:blank")
                    binding.loginWebView.clearHistory()
                }
                (binding.loginWebView.parent as? ViewGroup)?.removeView(binding.loginWebView)
                binding.loginWebView.removeAllViews()
                binding.loginWebView.destroy()
            } catch (_: Exception) {}
        }
    }

    private fun formatStreamTime(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return String.format("%02d:%02d:%02d", h, m, s)
    }

    private fun parseIsoDate(dateStr: String): Long? {
        return try {
            // Kick uses ISO-8601 (e.g., 2026-01-08T20:06:13.629Z)
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            sdf.parse(dateStr)?.time
        } catch (e: Exception) {
            null
        }
    }

    private fun updateUptimeDisplay() {
        val start = streamCreatedAtMillis ?: return
        val now = System.currentTimeMillis()
        val diffSeconds = (now - start) / 1000
        
        if (diffSeconds >= -60) {
            val displaySeconds = if (diffSeconds < 0) 0L else diffSeconds
            binding.streamTimeBadge.text = formatStreamTime(displaySeconds)
            binding.streamTimeBadge.visibility = View.VISIBLE
        }
    }

    private fun resetWatchdogProgressBaseline() {
        consecutiveStallTicks = 0
        lastWatchdogDecodedFrames = -1
        lastWatchdogRenderedFrames = -1
        lastWatchdogPositionMs = -1L
    }

    private fun setTvKeepScreenOn(keepOn: Boolean) {
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun cancelTvStallTimers(clearBufferingStart: Boolean = true) {
        stallAutoReloadRunnable?.let { stallHandler.removeCallbacks(it) }
        stallAutoReloadRunnable = null
        stallScreenOffRunnable?.let { stallHandler.removeCallbacks(it) }
        stallScreenOffRunnable = null
        stallBackoffResetRunnable?.let { stallHandler.removeCallbacks(it) }
        stallBackoffResetRunnable = null
        if (clearBufferingStart) {
            stallBufferingStartElapsedMs = null
        }
    }

    private fun resetTvStallState() {
        cancelTvStallTimers(clearBufferingStart = true)
        consecutiveStallAutoReloads = 0
        lastStallAutoReloadElapsedMs = null
        isTvAutoReloadInFlight = false
    }

    private fun onTvStallSettingsChanged() {
        val state = ivsPlayer?.state ?: return
        if (state == Player.State.BUFFERING) {
            scheduleTvBufferingStallWatchdog(resetStart = false)
        }
    }

    private fun scheduleTvStallBackoffReset() {
        stallBackoffResetRunnable?.let { stallHandler.removeCallbacks(it) }
        stallBackoffResetRunnable = null
        if (consecutiveStallAutoReloads == 0 && lastStallAutoReloadElapsedMs == null) return
        val runnable = Runnable {
            stallBackoffResetRunnable = null
            if (PlayerStallPolicy.shouldResetReloadBackoff(
                    state = if (ivsPlayer?.state == Player.State.PLAYING) {
                        PlayerStallPolicy.PlaybackState.PLAYING
                    } else {
                        PlayerStallPolicy.PlaybackState.IDLE
                    },
                    playingDurationMs = PlayerStallPolicy.STABLE_PLAYBACK_RESET_MS
                )
            ) {
                consecutiveStallAutoReloads = 0
                lastStallAutoReloadElapsedMs = null
            }
        }
        stallBackoffResetRunnable = runnable
        stallHandler.postDelayed(runnable, PlayerStallPolicy.STABLE_PLAYBACK_RESET_MS)
    }

    private fun scheduleTvBufferingStallWatchdog(resetStart: Boolean) {
        stallAutoReloadRunnable?.let { stallHandler.removeCallbacks(it) }
        stallAutoReloadRunnable = null
        stallScreenOffRunnable?.let { stallHandler.removeCallbacks(it) }
        stallScreenOffRunnable = null
        stallBackoffResetRunnable?.let { stallHandler.removeCallbacks(it) }
        stallBackoffResetRunnable = null

        val nowElapsedMs = SystemClock.elapsedRealtime()
        val startMs = if (resetStart || stallBufferingStartElapsedMs == null) {
            nowElapsedMs.also { stallBufferingStartElapsedMs = it }
        } else {
            stallBufferingStartElapsedMs!!
        }
        val elapsedBufferingMs = (nowElapsedMs - startMs).coerceAtLeast(0L)

        // Screen-off after 30s of BUFFERING when enabled
        val screenOffDelayMs = PlayerStallPolicy.remainingMsUntilScreenOff(
            state = PlayerStallPolicy.PlaybackState.BUFFERING,
            stalledDurationMs = elapsedBufferingMs,
            screenOffWhenStalledEnabled = prefs.screenOffWhenStalledEnabled
        )
        if (screenOffDelayMs != null) {
            if (screenOffDelayMs == 0L) {
                setTvKeepScreenOn(false)
            } else {
                setTvKeepScreenOn(true)
                val runnable = Runnable {
                    stallScreenOffRunnable = null
                    if (ivsPlayer?.state == Player.State.BUFFERING && prefs.screenOffWhenStalledEnabled) {
                        val stalledMs = (SystemClock.elapsedRealtime() - (stallBufferingStartElapsedMs ?: nowElapsedMs)).coerceAtLeast(0L)
                        if (PlayerStallPolicy.shouldClearKeepScreenOn(
                                state = PlayerStallPolicy.PlaybackState.BUFFERING,
                                stalledDurationMs = stalledMs,
                                screenOffWhenStalledEnabled = prefs.screenOffWhenStalledEnabled
                            )
                        ) {
                            setTvKeepScreenOn(false)
                        }
                    }
                }
                stallScreenOffRunnable = runnable
                stallHandler.postDelayed(runnable, screenOffDelayMs)
            }
        } else {
            setTvKeepScreenOn(true)
        }

        // Live-only auto-reload on prolonged buffering stall (never exits VOD back to live)
        if (isVodPlaybackActive() ||
            currentState == MenuState.MATURE_WARNING ||
            binding.errorPanel.visibility == View.VISIBLE
        ) {
            return
        }
        val decision = PlayerStallPolicy.evaluateAutoReload(
            autoReloadEnabled = prefs.autoReloadOnStallEnabled,
            state = PlayerStallPolicy.PlaybackState.BUFFERING,
            stallTimeoutSec = prefs.stallTimeoutSeconds,
            consecutiveReloads = consecutiveStallAutoReloads,
            lastReloadElapsedMs = lastStallAutoReloadElapsedMs,
            nowElapsedMs = nowElapsedMs,
            isErrorStateActive = binding.errorPanel.visibility == View.VISIBLE
        )
        if (!decision.shouldReload) return
        val backoffMs = PlayerStallPolicy.computeReloadDelayMs(
            stallTimeoutSec = prefs.stallTimeoutSeconds,
            consecutiveReloads = consecutiveStallAutoReloads
        ) ?: return
        val remainingCooldownMs = PlayerStallPolicy.computeRemainingCooldownMs(
            lastReloadElapsedMs = lastStallAutoReloadElapsedMs,
            nowElapsedMs = nowElapsedMs
        )
        val remainingDelayMs = maxOf((backoffMs - elapsedBufferingMs).coerceAtLeast(0L), remainingCooldownMs)
        val runnable = Runnable {
            stallAutoReloadRunnable = null
            if (isFinishing || isDestroyed || isVodPlaybackActive() ||
                currentState == MenuState.MATURE_WARNING ||
                !isActivityStarted ||
                ivsPlayer?.state != Player.State.BUFFERING
            ) {
                return@Runnable
            }
            val fireNowMs = SystemClock.elapsedRealtime()
            val stalledMs = (fireNowMs - (stallBufferingStartElapsedMs ?: fireNowMs)).coerceAtLeast(0L)
            if (!PlayerStallPolicy.shouldTriggerAutoReloadNow(
                    autoReloadEnabled = prefs.autoReloadOnStallEnabled,
                    state = PlayerStallPolicy.PlaybackState.BUFFERING,
                    stalledDurationMs = stalledMs,
                    stallTimeoutSec = prefs.stallTimeoutSeconds,
                    consecutiveReloads = consecutiveStallAutoReloads,
                    lastReloadElapsedMs = lastStallAutoReloadElapsedMs,
                    nowElapsedMs = fireNowMs,
                    isErrorStateActive = binding.errorPanel.visibility == View.VISIBLE
                )
            ) {
                scheduleTvBufferingStallWatchdog(resetStart = false)
                return@Runnable
            }
            consecutiveStallAutoReloads++
            lastStallAutoReloadElapsedMs = fireNowMs
            isTvAutoReloadInFlight = true
            isSessionPromotedToHighStability = true
            DiagnosticLogger.w(
                "TvPlayer",
                "Buffering stall auto-reload triggered (attempt=$consecutiveStallAutoReloads, stalledMs=$stalledMs, timeout=${prefs.stallTimeoutSeconds}s)"
            )
            playCurrentChannel(useZapDelay = false, showInfo = false, keepBanner = true, isRetry = true)
        }
        stallAutoReloadRunnable = runnable
        stallHandler.postDelayed(runnable, remainingDelayMs)
    }

    private fun startStabilityWatchdog() {
        if (isVodPlaybackActive()) return
        stabilityHandler.removeCallbacks(stabilityRunnable)
        resetWatchdogProgressBaseline()
        isStabilityWatchdogRunning = true
        stabilityHandler.postDelayed(stabilityRunnable, 5000L) // Wait 5s before first check
    }

    private fun stopStabilityWatchdog() {
        isStabilityWatchdogRunning = false
        stabilityHandler.removeCallbacks(stabilityRunnable)
        resetWatchdogProgressBaseline()
    }

    private fun getStreamLanguages(): List<Pair<String, String>> {
        val codes = resources.getStringArray(R.array.stream_language_codes)
        val names = resources.getStringArray(R.array.stream_language_names)
        return codes.zip(names)
    }

    private fun handleLanguageToggle(code: String) {
        val current = prefs.streamLanguages.toMutableSet()
        if (current.contains(code)) {
            current.remove(code)
        } else {
            current.add(code)
        }
        prefs.streamLanguages = current
        showLanguageFilterSidebar(keepFocusId = code) // Re-populate with updated selections
        updateLanguageFilterButtonText()
        if (currentListMode == ListMode.GLOBAL || prefs.globalSortMode == "featured") {
            loadInitialChannels()
        }
    }

    private fun showLanguageFilterSidebar(keepFocusId: String? = null) {
        // We stay in MenuState.DRAWER but switch sub-views
        sidebarContext = "LANGUAGE_FILTER"
        val savedScrollState = if (keepFocusId != null) {
            (binding.drawerLanguageRecyclerView.layoutManager as? LinearLayoutManager)?.onSaveInstanceState()
        } else null
        
        val selectedCodes = prefs.streamLanguages
        val items = getStreamLanguages().map { (code, name) ->
            SelectionItem(
                id = code,
                title = name,
                isSelected = selectedCodes.contains(code),
                showCheckbox = true
            )
        }

        val targetIndex = if (keepFocusId != null) {
            items.indexOfFirst { it.id == keepFocusId }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }

        binding.drawerLanguageRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@PlayerActivity)
            val accentColor = ThemeEngine.resolve(this@PlayerActivity, prefs).accent
            adapter = GenericSelectionAdapter(items, accentColor) { item ->
                handleLanguageToggle(item.id)
            }
            if (savedScrollState != null) {
                (layoutManager as? LinearLayoutManager)?.onRestoreInstanceState(savedScrollState)
            } else {
                (layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(targetIndex, 120)
            }
        }

        binding.drawerMainContent.visibility = View.GONE
        binding.drawerLanguageContent.visibility = View.VISIBLE
        
        binding.drawerLanguageRecyclerView.post {
            val vh = binding.drawerLanguageRecyclerView.findViewHolderForAdapterPosition(targetIndex)
            if (vh != null) {
                vh.itemView.requestFocus()
            } else {
                binding.drawerLanguageRecyclerView.postDelayed({
                    binding.drawerLanguageRecyclerView.findViewHolderForAdapterPosition(targetIndex)?.itemView?.requestFocus()
                }, 50)
            }
        }
    }

    private fun hideLanguageFilter() {
        binding.drawerLanguageContent.visibility = View.GONE
        binding.drawerMainContent.visibility = View.VISIBLE
        sidebarContext = ""
        binding.btnDrawerLanguageFilter.requestFocus()
    }

    private fun updateLanguageFilterButtonText() {
        val count = prefs.streamLanguages.size
        val baseText = getString(R.string.stream_language)
        binding.txtDrawerLanguageFilter.text = if (count > 0) {
            getString(R.string.language_selected_format, baseText, count)
        } else {
            baseText
        }
    }

    private fun showSearchPanel() {
        hideAllOverlays()
        binding.searchPanel.visibility = View.VISIBLE
        binding.searchPanel.alpha = 0f
        binding.searchPanel.animate().alpha(1f).setDuration(300).start()
        binding.searchEditText.requestFocus()
        currentState = MenuState.SEARCH
    }

    private fun hideSearchPanel() {
        binding.searchPanel.animate().alpha(0f).setDuration(300).withEndAction { 
            binding.searchPanel.visibility = View.GONE 
        }.start()
        currentState = MenuState.NONE
        // Hide keyboard
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(binding.searchEditText.windowToken, 0)
    }

    private fun performSearch(slug: String) {
        if (slug.isBlank()) return
        
        binding.searchLoading.visibility = View.VISIBLE
        binding.searchErrorText.visibility = View.GONE
        
        lifecycleScope.launch {
            repository.getChannelDetails(slug.trim().lowercase()).onSuccess { detail ->
                val channelItem = ChannelItem(
                    id = detail.id?.toString() ?: "0",
                    slug = detail.slug ?: slug,
                    username = detail.user?.username ?: slug,
                    title = detail.livestream?.sessionTitle,
                    viewerCount = detail.livestream?.viewerCount ?: 0,
                    thumbnailUrl = detail.livestream?.thumbnail?.src,
                    profilePicUrl = detail.user?.profilePic,
                    playbackUrl = detail.playbackUrl,
                    categoryName = detail.livestream?.categories?.firstOrNull()?.name,
                    categorySlug = detail.livestream?.categories?.firstOrNull()?.slug,
                    language = detail.livestream?.language,
                    isMature = detail.livestream?.isMature == true,
                    isLive = detail.livestream != null,
                    offlineBannerUrl = detail.offlineBannerImage?.src,
                    startTimeMillis = detail.livestream?.createdAt?.let { parseIsoDate(it) },
                    tags = detail.livestream?.tags
                )
                
                currentListMode = ListMode.SEARCH
                allChannels.clear()
                allChannels.add(channelItem)
                currentChannelIndex = 0
                channelSidebarAdapter?.replaceChannels(allChannels, 0, false) // Search usually has no 'more' button here
                
                binding.searchLoading.visibility = View.GONE
                hideSearchPanel()
                hideDrawer(immediate = true)
                if (channelItem.isLive) {
                    playCurrentChannel(showInfo = true)
                } else {
                    playCurrentChannel(showInfo = false)
                    openChannelProfile(channelItem)
                }
                
            }.onFailure {
                binding.searchLoading.visibility = View.GONE
                binding.searchErrorText.text = getString(R.string.search_no_result)
                binding.searchErrorText.visibility = View.VISIBLE
            }
        }
    }

    private fun playMyChannel() {
        val mySlug = prefs.userSlug?.takeIf { it.isNotBlank() } ?: prefs.username
        if (mySlug.isNullOrBlank()) {
            AppToast.makeText(this, getString(R.string.not_logged_in), Toast.LENGTH_SHORT).show()
            return
        }
        val normalizedSlug = mySlug.trim().lowercase()
        hideDrawer(immediate = true)
        lifecycleScope.launch {
            repository.getChannelDetails(normalizedSlug).onSuccess { detail ->
                val channelItem = ChannelItem(
                    id = detail.id?.toString() ?: "0",
                    slug = detail.slug ?: normalizedSlug,
                    username = detail.user?.username ?: mySlug,
                    title = detail.livestream?.sessionTitle,
                    viewerCount = detail.livestream?.viewerCount ?: 0,
                    thumbnailUrl = detail.livestream?.thumbnail?.src,
                    profilePicUrl = detail.user?.profilePic,
                    playbackUrl = detail.playbackUrl,
                    categoryName = detail.livestream?.categories?.firstOrNull()?.name,
                    categorySlug = detail.livestream?.categories?.firstOrNull()?.slug,
                    language = detail.livestream?.language,
                    isMature = detail.livestream?.isMature == true,
                    isLive = detail.livestream != null,
                    offlineBannerUrl = detail.offlineBannerImage?.src,
                    startTimeMillis = detail.livestream?.createdAt?.let { parseIsoDate(it) },
                    tags = detail.livestream?.tags
                )
                currentListMode = ListMode.SEARCH
                allChannels.clear()
                allChannels.add(channelItem)
                currentChannelIndex = 0
                channelSidebarAdapter?.replaceChannels(allChannels, 0, false)

                if (channelItem.isLive) {
                    playCurrentChannel(useZapDelay = false, showInfo = true)
                } else {
                    playCurrentChannel(useZapDelay = false, showInfo = false)
                    openChannelProfileBySlug(channelItem.slug, channelItem.username)
                }
            }.onFailure {
                openChannelProfileBySlug(normalizedSlug, prefs.username)
            }
        }
    }

    private fun startTagMarquee() {
        tagScrollAnimator?.cancel()
        binding.tagScrollView.scrollTo(0, 0)
        
        binding.tagScrollView.post {
            val contentWidth = binding.tagContainer.width
            val viewWidth = binding.tagScrollView.width
            
            if (contentWidth > viewWidth) {
                val scrollRange = contentWidth - viewWidth
                tagScrollAnimator = ValueAnimator.ofInt(0, scrollRange).apply {
                    duration = (scrollRange * 35L).coerceAtLeast(3000L)
                    startDelay = 2000L
                    interpolator = android.view.animation.LinearInterpolator()
                    
                    addUpdateListener { animator ->
                        binding.tagScrollView.scrollTo(animator.animatedValue as Int, 0)
                    }
                    
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        private var isCancelled = false
                        override fun onAnimationCancel(animation: android.animation.Animator) {
                            isCancelled = true
                        }
                        
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            if (!isCancelled) {
                                binding.tagScrollView.postDelayed({
                                    if (!isCancelled && currentState == MenuState.INFO) {
                                        startTagMarquee()
                                    }
                                }, 2000L)
                            }
                        }
                    })
                    
                    start()
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()

        if (isVodPlaybackActive()) {
            tvVodPlaybackController.saveProgress()
        }
        
        // Don't do anything if entering PIP mode - player continues seamlessly
        if (isPipMode) {
            Log.d("PlayerActivity", "onPause: In PIP mode, doing nothing")
            return
        }
        
        // If activity is finishing, clean up
        if (isFinishing) {
            ivsPlayer?.pause()

            refreshHandler.removeCallbacks(activeChannelRefreshRunnable)
            refreshHandler.removeCallbacks(globalListRefreshRunnable)
            retryHandler.removeCallbacksAndMessages(null)
            chatHandler.removeCallbacksAndMessages(null)
            stopRecoveryPolling()
            mockChatSource?.stop()
            mockChatSource = null
            chatWebSocket?.disconnect()
            activeViewerChannelSlug = null
            activeViewerChannelId = null
            activeViewerLivestreamId = null
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }
            return
        }

        // Background audio - nothing to do, service is already running
        Log.d("PlayerActivity", "onPause: Background mode active, audio continues")
    }

    override fun onStop() {
        super.onStop()
        isActivityStarted = false
        if (::tvVodChatReplayController.isInitialized) {
            tvVodChatReplayController.updateEnvironment(
                isChatVisible = isChatVisible,
                isPipMode = isPipMode,
                isActivityStarted = false
            )
        }
        
        if (!isPipMode && (isTvDevice() || !isBackgroundAudioEnabled)) {
            Log.d("PlayerActivity", "onStop: stopping playback, timers, and chat (tv=${isTvDevice()}, bgAudio=$isBackgroundAudioEnabled)")
            ivsPlayer?.pause()

            refreshHandler.removeCallbacksAndMessages(null)
            stopRecoveryPolling()
            stopStabilityWatchdog()
            cancelTvStallTimers(clearBufferingStart = true)
            unregisterTvNetworkCallback()
            clearPendingTvChatBuffer()
            setInfoOverlayMarqueeActive(false)
            stabilityHandler.removeCallbacksAndMessages(null)
            statsHandler.removeCallbacksAndMessages(null)
            uptimeHandler.removeCallbacksAndMessages(null)
            zapHandler.removeCallbacksAndMessages(null)
            retryHandler.removeCallbacksAndMessages(null)
            cancelRevealVideoRunnable()

            mockChatSource?.stop()
            mockChatSource = null
            chatWebSocket?.disconnect()
            activeViewerChannelSlug = null
            activeViewerChannelId = null
            activeViewerLivestreamId = null
            if (::tvViewerSessionController.isInitialized) {
                tvViewerSessionController.disconnect()
            }

            if (isTvDevice()) {
                isBackgroundAudioEnabled = false
                stopService(Intent(this, PlaybackService::class.java))
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.cancel(NOTIFICATION_ID)
            }
        }
    }

    private fun startRecoveryPolling() {
        stopRecoveryPolling()
        recoveryAttempts = 0
        Log.d("PlayerActivity", "Starting quick recovery polling for 1 minute...")
        recoveryHandler.postDelayed(recoveryRunnable, 5000L)
    }

    private fun stopRecoveryPolling() {
        recoveryHandler.removeCallbacks(recoveryRunnable)
    }
    private fun registerTvNetworkCallback() {
        if (isNetworkCallbackRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(tvNetworkCallback)
            isNetworkCallbackRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "registerDefaultNetworkCallback failed: ${e.message}")
        }
    }

    private fun unregisterTvNetworkCallback() {
        if (!isNetworkCallbackRegistered) return
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(tvNetworkCallback)
        } catch (_: Exception) {
        } finally {
            isNetworkCallbackRegistered = false
        }
    }

    private fun onNewPlaybackSourceLoading(liveSlug: String?) {
        playbackSourceGeneration++
        waitingForSourceManifest = true
        appliedQualitySourceGeneration = -1L
        lastAppliedAutoMaxQualityKey = null
        isMobileQualityLimitApplied = false
        loadedLiveSourceSlug = liveSlug
        if (liveSlug != null) {
            pendingChannelSlug = null
            pendingMatureGateSlug = null
        }
    }

    private fun onActiveNetworkChanged() {
        if (isFinishing || isDestroyed) return
        val currentIsMobile = isMobileDataActive()
        if (lastIsMobile == currentIsMobile) return
        lastIsMobile = currentIsMobile
        DiagnosticLogger.i("TvPlayer", "Active network metered/mobile changed -> $currentIsMobile")
        applyQualityPolicyForCurrentSource(currentIsMobile)
        if (!isVodPlaybackActive()) {
            applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle = false)
        }
    }

    private fun applyLiveBufferConfigForCurrentSession(allowLowLatencyToggle: Boolean) {
        if (isVodPlaybackActive()) return
        val player = ivsPlayer ?: return
        val recentRebuffers = TvPlaybackAbrPolicy.pruneAndCountRecentRebuffers(
            recentRebufferTimestampsMs,
            SystemClock.elapsedRealtime()
        )
        val highStability = isSessionPromotedToHighStability || TvPlaybackAbrPolicy.shouldUseHighStabilityBuffer(
            isMeteredHotspot = isMobileDataActive(),
            recentRebufferCount = recentRebuffers
        )
        val config = TvPlaybackAbrPolicy.resolveLiveBufferConfig(highStability)
        val modeChanged = appliedLiveHighStabilityBuffer != highStability

        player.setRebufferToLive(config.rebufferToLive)
        player.setNetworkRecoveryMode(
            if (config.resumeNetworkRecovery) Player.NetworkRecoveryMode.RESUME
            else Player.NetworkRecoveryMode.NONE
        )

        if (modeChanged) {
            player.setInitialBufferDuration(config.initialBufferDurationMs)
            if (allowLowLatencyToggle) {
                player.setLiveLowLatencyEnabled(config.liveLowLatencyEnabled)
                appliedLiveHighStabilityBuffer = highStability
                DiagnosticLogger.i(
                    "TvPlayer",
                    "Applied live buffer config: highStability=$highStability lowLatency=${config.liveLowLatencyEnabled} initialBufferMs=${config.initialBufferDurationMs} rebufferToLive=${config.rebufferToLive}"
                )
            }
            if (highStability && player.playbackRate > TvPlaybackAbrPolicy.CATCH_UP_RATE_NORMAL) {
                player.playbackRate = TvPlaybackAbrPolicy.CATCH_UP_RATE_NORMAL
            }
        }
    }

    private fun isMobileDataActive(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            TvPlaybackAbrPolicy.isMeteredMobileOrHotspot(
                hasCellularTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                isActiveNetworkMetered = cm.isActiveNetworkMetered,
                hasNotMeteredCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            )
        } catch (e: Exception) {
            false
        }
    }

    private fun applyQualityPolicyForCurrentSource(isMobile: Boolean, forceReapply: Boolean = false) {
        // Network callbacks can arrive during load while IVS still exposes the last source's tracks.
        if (waitingForSourceManifest) return
        val player = ivsPlayer ?: return

        // Respect explicit manual quality selection by the user (v2.6.4 invariant):
        // keep manual quality across network changes, and reapply on retry/new source manifest.
        if (isManualQualitySelected) {
            if (!forceReapply && appliedQualitySourceGeneration == playbackSourceGeneration) {
                return
            }
            val qualities = player.qualities
            if (qualities.isEmpty()) return
            val pref = preferredManualQuality
            val matchedQuality = if (pref != null) {
                val candidates = qualities.map {
                    TvPlaybackAbrPolicy.QualityCandidate(it.name, it.width, it.height, it.bitrate, it.framerate)
                }
                val resolved = TvPlaybackAbrPolicy.resolveManualQuality(candidates, pref)
                resolved?.let { target ->
                    qualities.firstOrNull {
                        it.name == target.name &&
                            it.width == target.width &&
                            it.height == target.height &&
                            it.bitrate == target.bitrate &&
                            it.framerate == target.framerate
                    }
                }
            } else {
                null
            }

            if (matchedQuality != null) {
                player.setAutoMaxQuality(null)
                player.setAutoQualityMode(false)
                player.setQuality(matchedQuality)
                isMobileQualityLimitApplied = false
                lastAppliedAutoMaxQualityKey = null
                appliedQualitySourceGeneration = playbackSourceGeneration
                DiagnosticLogger.i("TvPlayer", "Reapplied manual quality for source gen=$playbackSourceGeneration: ${matchedQuality.name}")
                return
            }

            // Requested manual rendition does not exist on the new source: cleanly fall back to Auto.
            DiagnosticLogger.i("TvPlayer", "Manual quality '${pref?.name}' unavailable on source gen=$playbackSourceGeneration; falling back to Auto")
            isManualQualitySelected = false
            preferredManualQuality = null
            player.setAutoMaxQuality(null)
            player.setAutoQualityMode(true)
        }

        checkAndApplyTrafficLimits(isMobile, forceReapply)
    }

    private fun checkAndApplyTrafficLimits(isMobile: Boolean, forceReapply: Boolean = false) {
        if (waitingForSourceManifest) return
        val player = ivsPlayer ?: return
        val limitHeight = TvPlaybackAbrPolicy.parseQualityLimitHeight(prefs.mobileQualityLimit)

        // Respect explicit manual quality selection by the user (v2.6.4 invariant)
        if (isManualQualitySelected) return

        // If not metered/mobile OR limit is unlimited, clear any ABR ceiling we previously applied.
        if (!isMobile || limitHeight == null) {
            if (isMobileQualityLimitApplied || lastAppliedAutoMaxQualityKey != null || !player.isAutoQualityMode) {
                isMobileQualityLimitApplied = false
                lastAppliedAutoMaxQualityKey = null
                player.setAutoMaxQuality(null)
                if (!player.isAutoQualityMode) {
                    Log.d("PlayerActivity", "Network WiFi/Unlimited: Restoring Auto Quality")
                    player.setAutoQualityMode(true)
                }
            }
            appliedQualitySourceGeneration = playbackSourceGeneration
            return
        }

        val qualities = player.qualities
        if (qualities.isEmpty()) return

        // Cap ABR ceiling using setAutoMaxQuality while keeping Auto ABR active so IVS can still
        // step down smoothly on cellular jitter spikes instead of pinning a fixed rendition.
        val candidates = qualities.map {
            TvPlaybackAbrPolicy.QualityCandidate(it.name, it.width, it.height, it.bitrate, it.framerate)
        }
        val bestCandidate = TvPlaybackAbrPolicy.selectVideoAutoMaxQuality(candidates, limitHeight)
        if (bestCandidate == null) {
            if (isMobileQualityLimitApplied || lastAppliedAutoMaxQualityKey != null) {
                isMobileQualityLimitApplied = false
                lastAppliedAutoMaxQualityKey = null
                player.setAutoMaxQuality(null)
            }
            appliedQualitySourceGeneration = playbackSourceGeneration
            return
        }

        val best = qualities.firstOrNull {
            it.name == bestCandidate.name &&
                it.width == bestCandidate.width &&
                it.height == bestCandidate.height &&
                it.bitrate == bestCandidate.bitrate &&
                it.framerate == bestCandidate.framerate
        } ?: return

        val bestKey = TvPlaybackAbrPolicy.qualityIdentityKey(bestCandidate)
        val sourceChanged = appliedQualitySourceGeneration != playbackSourceGeneration
        val ceilingChanged = lastAppliedAutoMaxQualityKey != bestKey
        if (forceReapply || sourceChanged || ceilingChanged || !isMobileQualityLimitApplied || !player.isAutoQualityMode) {
            Log.d(
                "PlayerActivity",
                "Metered/Mobile ABR ceiling: ${best.name} (${best.width}x${best.height}@${best.bitrate}, limit=${limitHeight}p, autoABR=true)"
            )
            isMobileQualityLimitApplied = true
            lastAppliedAutoMaxQualityKey = bestKey
            appliedQualitySourceGeneration = playbackSourceGeneration
            player.setAutoMaxQuality(best)
            if (!player.isAutoQualityMode) {
                player.setAutoQualityMode(true)
            }
        }
    }
}
