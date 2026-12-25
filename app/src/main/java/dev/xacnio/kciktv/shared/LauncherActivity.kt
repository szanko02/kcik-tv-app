/**
 * File: LauncherActivity.kt
 *
 * Description: Main Activity class for the Launcher screen.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.shared

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.util.Log
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import android.view.View
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.mobile.ui.settings.qr.QRScannerActivity
import dev.xacnio.kciktv.tv.PlayerActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.repository.ChannelRepository
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.ui.tv.TvLoginPolicy
import dev.xacnio.kciktv.shared.ui.tv.TvModeRoutingPolicy
import dev.xacnio.kciktv.shared.util.KickDeepLinkParser
import kotlinx.coroutines.async
/**
 * LauncherActivity - Preloads initial data and routes users to TV or Mobile UI.
 */
class LauncherActivity : FragmentActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        val tvLinkUri = resolveTvLinkUri(intent)
        if (tvLinkUri != null) {
            super.onCreate(savedInstanceState)
            forwardToQrScanner(tvLinkUri)
            return
        }

        val incomingDeepLink = extractDeepLinkUrl(intent)
        val isLauncherWarmTrampoline = !isTaskRoot &&
            (intent.hasCategory(Intent.CATEGORY_LAUNCHER) || intent.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)) &&
            intent.action == Intent.ACTION_MAIN

        // Fix for "Black Screen" / Delay when returning from PiP or Background,
        // and fast transparent forwarding when a deep link arrives while already running.
        if (isLauncherWarmTrampoline || (!isTaskRoot && incomingDeepLink != null)) {
            // Activity is already transparent from Manifest theme, so just redirect.
            super.onCreate(savedInstanceState)

            val prefs = AppPreferences(this)
            dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
            val targetActivity = resolveTargetActivity(prefs)

            val newIntent = Intent(this, targetActivity).apply {
                if (incomingDeepLink != null) {
                    addFlags(
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                    putExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL, incomingDeepLink)
                    data = intent?.data ?: Uri.parse(incomingDeepLink)
                } else {
                    addFlags(
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
            }

            startActivity(newIntent)
            overridePendingTransition(0, 0)
            finish()
            overridePendingTransition(0, 0)
            return
        }

        // Restore Splash Theme for Cold Start
        setTheme(R.style.Theme_KCIKTV_Splash)
        val splashScreen = installSplashScreen()
        ThemeEngine.installInflaterFactory(this)
        super.onCreate(savedInstanceState)
        
        // Edge-to-edge for perfect black background including status/nav bars
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        setContentView(R.layout.activity_launcher)
        
        splashScreen.setOnExitAnimationListener { it.remove() }

        val initialPalette = ThemeEngine.resolve(this, AppPreferences(this))
        if (initialPalette.isMaterialYou) {
            window.decorView.setBackgroundColor(initialPalette.background)
            (findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0))
                ?.setBackgroundColor(initialPalette.background)
        }

        val k1 = findViewById<View>(R.id.textK1)
        val c = findViewById<View>(R.id.textC)
        val i = findViewById<View>(R.id.textI)
        val k2 = findViewById<View>(R.id.textK2)
        (k1 as? android.widget.TextView)?.setTextColor(initialPalette.accent)
        (c as? android.widget.TextView)?.setTextColor(initialPalette.accent)
        (i as? android.widget.TextView)?.setTextColor(initialPalette.accent)
        (k2 as? android.widget.TextView)?.setTextColor(initialPalette.accent)

        lifecycleScope.launch {
            // Start background tasks immediately in parallel
            val prefs = AppPreferences(this@LauncherActivity)
            dev.xacnio.kciktv.shared.data.api.RetrofitClient.refreshProxy(prefs)
            val repository = ChannelRepository()

            // Propagate mock mode before any network call is made.
            if (dev.xacnio.kciktv.BuildConfig.DEBUG) {
                dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled = prefs.mockModeEnabled
                val mockToken = "mock_bearer_token"
                if (prefs.mockModeEnabled && !prefs.isLoggedIn) {
                    prefs.saveAuth(
                        token = mockToken,
                        user = "MockUser",
                        pic = dev.xacnio.kciktv.shared.data.mock.MockImageUrls.avatar(42),
                        id = 99999L,
                        slug = "mockuser",
                        color = "#FF4500"
                    )
                } else if (!prefs.mockModeEnabled && prefs.authToken == mockToken) {
                    prefs.clearAuth()
                }
            }

            // Propagate battery saver flag to shared singletons that can't easily
            // reach prefs at runtime (EmoteManager.EmoteEntry init runs on bg threads).
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.lowBatteryMode =
                prefs.lowBatteryModeEnabled
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.shimmerDisabled =
                prefs.lowBatteryModeEnabled && prefs.batterySaverDisableShimmer
            dev.xacnio.kciktv.shared.ui.utils.EmoteManager.applyBatterySettings(
                masterEnabled = prefs.lowBatteryModeEnabled,
                chatEmotes = prefs.chatEmotesAnimated,
                badges = prefs.subscriberBadgesAnimated,
                quickPanel = prefs.quickPanelEmotesAnimated,
                chatEmoteFps = prefs.chatEmoteFps
            )

            // Cold start with an incoming deep link: skip splash delays and home preload
            // so the user lands directly on the target screen without waiting.
            if (incomingDeepLink != null) {
                performFinalTransition(incomingDeepLink, intent?.data)
                return@launch
            }
            
            // Task 1: Auth & Following Check
            val authJob = async {
                if (dev.xacnio.kciktv.shared.data.mock.MockConfig.enabled && prefs.isLoggedIn) {
                    // Skip token validation in mock mode — fake token must not be sent to the real API
                    PreloadCache.isAuthValid = true
                    PreloadCache.setFollowingStreams(
                        emptyList(),
                        null,
                        PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
                    )
                } else if (prefs.isLoggedIn) {
                    val requestedToken = prefs.authToken
                    Log.d("Preload", "Launcher - Starting Auth & Following Check")
                    try {
                        val response = RetrofitClient.authService.getUser("Bearer $requestedToken")
                        if (response.isSuccessful && response.body() != null) {
                            val userBody = response.body()
                            val ownerKey = PreloadCache.accountOwnerKey(
                                userBody?.id ?: prefs.userId,
                                userBody?.username ?: prefs.username,
                                requestedToken
                            )
                            Log.d("Preload", "Launcher - Auth Valid: ${userBody?.username}")
                            PreloadCache.isAuthValid = true

                            // If auth is valid, preload following immediately
                            try {
                                val followingResponse = repository.getFollowingLiveStreams(requestedToken!!)
                                val followingData = followingResponse.getOrNull()
                                if (prefs.authToken == requestedToken) {
                                    PreloadCache.setFollowingStreams(
                                        followingData?.channels ?: emptyList(),
                                        followingData?.nextCursor,
                                        ownerKey
                                    )
                                    Log.d("Preload", "Launcher - Following Count: ${PreloadCache.followingStreams?.size}, nextCursor=${PreloadCache.followingStreamsNextCursor != null}")
                                } else {
                                    PreloadCache.clearFollowing()
                                }
                            } catch (e: Exception) {
                                Log.e("Preload", "Launcher - Following pre-fetch failed", e)
                                if (prefs.authToken == requestedToken) {
                                    PreloadCache.setFollowingStreams(emptyList(), null, ownerKey)
                                } else {
                                    PreloadCache.clearFollowing()
                                }
                            }
                        } else if (response.code() == 401) {
                            Log.w("Preload", "Launcher - Auth unauthorized (401), clearing prefs")
                            prefs.clearAuth()
                            PreloadCache.isAuthValid = false
                            PreloadCache.clearFollowing()
                        } else {
                            Log.w("Preload", "Launcher - Auth check transient HTTP ${response.code()}, preserving local auth")
                            PreloadCache.isAuthValid = true
                            PreloadCache.setFollowingStreams(
                                emptyList(),
                                null,
                                PreloadCache.accountOwnerKey(prefs.userId, prefs.username, requestedToken)
                            )
                        }
                    } catch (e: Exception) {
                        Log.e("Preload", "Launcher - Auth check failed", e)
                        PreloadCache.isAuthValid = false
                        PreloadCache.clearFollowing()
                    }
                } else {
                    Log.d("Preload", "Launcher - User not logged in, skipping following pre-fetch")
                    PreloadCache.isAuthValid = false
                    PreloadCache.clearFollowing()
                }
            }

            // Warm up Home Data
            val dataJob = async {
                try {
                    val catTask = async { repository.getTopCategories() }
                    val featuredTask = async {
                        val langs = prefs.streamLanguages.toList()
                        repository.getFilteredLiveStreams(
                            languages = if (langs.isNotEmpty()) langs else null, 
                            sort = "featured"
                        )
                    }
                    
                    val catResult = catTask.await()
                    PreloadCache.categories = catResult.getOrNull()
                    
                    val featuredResult = featuredTask.await()
                    PreloadCache.featuredStreams = featuredResult.getOrNull()
                } catch (e: Exception) {
                    Log.e("Launcher", "Pre-fetch failed", e)
                }
            }

            // Play animation (Balanced sequence)
            delay(100)
            animateLetter(k1, isReversed = true)
            delay(120)
            animateLetter(c)
            delay(120)
            animateLetter(i)
            delay(120)
            animateLetter(k2)
            
            // Wait for background jobs with a max timeout of 4 seconds to prevent stuck splash
            kotlinx.coroutines.withTimeoutOrNull(4000) {
                authJob.await()
                dataJob.await()
            }
            
            Log.d("Preload", "Launcher - Data Ready: Categories=${PreloadCache.categories != null}, Streams=${PreloadCache.featuredStreams != null}, Following=${PreloadCache.followingStreams != null}")
            
            delay(100) 
            performFinalTransition()
        }
    }

    private fun animateLetter(view: View, isReversed: Boolean = false) {
        // Initial state: hidden and small
        view.alpha = 0f
        view.scaleX = if (isReversed) -0.5f else 0.5f
        view.scaleY = 0.5f
        view.visibility = View.VISIBLE

        // Smooth independent animation
        view.animate()
            .alpha(1f)
            .scaleX(if (isReversed) -1f else 1f)
            .scaleY(1f)
            .setDuration(350)
            .setInterpolator(android.view.animation.OvershootInterpolator())
            .start()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tvLinkUri = resolveTvLinkUri(intent)
        if (tvLinkUri != null) {
            forwardToQrScanner(tvLinkUri)
            return
        }
        val deepLinkUrl = extractDeepLinkUrl(intent)
        if (deepLinkUrl != null) {
            forwardDeepLinkToTarget(deepLinkUrl, intent?.data)
        }
    }

    private fun resolveTvLinkUri(sourceIntent: Intent?): Uri? {
        if (sourceIntent?.action != Intent.ACTION_VIEW) return null
        val rawUrl = sourceIntent.data?.toString()
            ?: extractDeepLinkUrl(sourceIntent)
            ?: return null
        if (TvLoginPolicy.parseTvLinkUri(rawUrl) == null) return null
        return sourceIntent.data ?: Uri.parse(rawUrl)
    }

    @Suppress("DEPRECATION")
    private fun forwardToQrScanner(tvLinkUri: Uri) {
        val prefs = AppPreferences(this)
        RetrofitClient.refreshProxy(prefs)
        startActivity(
            Intent(this, QRScannerActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = tvLinkUri
                addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
        )
        overridePendingTransition(0, 0)
        finish()
        overridePendingTransition(0, 0)
    }

    private fun extractDeepLinkUrl(sourceIntent: Intent?): String? {
        if (sourceIntent == null) return null
        sourceIntent.getStringExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        if (sourceIntent.action == Intent.ACTION_VIEW) {
            return sourceIntent.dataString?.takeIf { it.isNotBlank() }
        }
        return null
    }

    private fun resolveTargetActivity(prefs: AppPreferences): Class<*> {
        return if (TvModeRoutingPolicy.shouldRouteToTv(prefs.uiMode, isTvDevice())) {
            PlayerActivity::class.java
        } else {
            MobilePlayerActivity::class.java
        }
    }

    @Suppress("DEPRECATION")
    private fun forwardDeepLinkToTarget(deepLinkUrl: String, sourceData: Uri?) {
        val prefs = AppPreferences(this)
        RetrofitClient.refreshProxy(prefs)
        val targetActivity = resolveTargetActivity(prefs)
        val forwardIntent = Intent(this, targetActivity).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL, deepLinkUrl)
            data = sourceData ?: Uri.parse(deepLinkUrl)
        }
        startActivity(forwardIntent)
        overridePendingTransition(0, 0)
        finish()
        overridePendingTransition(0, 0)
    }

    @Suppress("DEPRECATION")
    private suspend fun performFinalTransition(
        deepLinkUrl: String? = extractDeepLinkUrl(intent),
        sourceData: Uri? = intent?.data
    ) {
        val prefs = AppPreferences(this)
        val targetActivity = resolveTargetActivity(prefs)

        startActivity(Intent(this, targetActivity).apply {
            if (!deepLinkUrl.isNullOrBlank()) {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(KickDeepLinkParser.EXTRA_DEEP_LINK_URL, deepLinkUrl)
                data = sourceData ?: Uri.parse(deepLinkUrl)
            } else {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        })
        
        overridePendingTransition(0, 0)
        finish()
        overridePendingTransition(0, 0)
    }

    /**
     * Check if running on Android TV
     */
    private fun isTvDevice(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        return uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }
}
