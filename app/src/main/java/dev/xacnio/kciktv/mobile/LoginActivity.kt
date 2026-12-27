/**
 * File: LoginActivity.kt
 *
 * Description: Handles the user login process using a hybrid WebView and Retrofit approach.
 * It intercepts specific network requests to capture KPSDK headers, manages cookie synchronization,
 * and performs secure authentication against the backend API.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.activity.ComponentActivity
import androidx.cardview.widget.CardView
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import dev.xacnio.kciktv.shared.data.api.ProxyConfig
import dev.xacnio.kciktv.shared.data.api.RetrofitClient
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.data.util.PreloadCache
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import dev.xacnio.kciktv.shared.util.DiagnosticLogger
import dev.xacnio.kciktv.shared.worker.NotificationWorkScheduler
import dev.xacnio.kciktv.databinding.ActivityLoginBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import dev.xacnio.kciktv.R

/**
 * LoginActivity - Hybrid WebView + Retrofit login
 * 
 * Strategy:
 * 1. Let WebView load kick.com normally - KPSDK will initialize
 * 2. User fills login form, KPSDK generates headers
 * 3. When POST to /mobile/login is detected, intercept and extract KPSDK headers
 * 4. Block WebView request, make the same request via Retrofit/OkHttp (no WebView headers)
 * 5. Handle response and complete login
 */
class LoginActivity : ComponentActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var prefs: AppPreferences
    
    companion object {
        private const val TAG = "LoginActivity"
        private const val KICK_URL = "https://kick.com"
        private const val LOGIN_ENDPOINT = "/mobile/login"
    }
    
    // Captured login body from JavaScript interceptor
    @Volatile
    private var capturedLoginBody: String? = null
    @Volatile
    private var isPureWebViewLoginMode = false
    @Volatile
    private var isDirectWebViewNativeRequestPending = false
    private var is2FaMode = false
    @Volatile
    private var isLoginCompleted = false
    @Volatile
    private var lastCookieVerifyFailureElapsedMs = 0L
    private var pureWebViewCookiePollJob: Job? = null
    private var browserProfile: LoginBrowserProfile = LoginUserAgentHelper.buildProfile(null)

    /**
     * On Android 6-7 (API < 26), platform OkHttp lacks modern TLS 1.3 / BoringSSL cipher suites,
     * causing Kasada to reject OkHttp-replayed /mobile/login requests with HTTP 429 even when
     * the device's own Chromium WebView succeeds. Route native login requests directly through
     * WebView's Chromium stack on API < 26 while leaving Android 8+ completely unchanged.
     */
    private val useDirectWebViewNativeTransport: Boolean
        get() = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O

    private fun currentLoginModeName(): String =
        if (isPureWebViewLoginMode) "pure_webview" else if (useDirectWebViewNativeTransport) "native_webview_direct" else "native"
    
    inner class LoginJsInterface {
        @android.webkit.JavascriptInterface
        fun onKpsdkReady() {
            Log.d(TAG, "🟢 JS reports KPSDK is Ready!")
            runOnUiThread {
                if (!is2FaMode) {
                    binding.loginSubmitButton.isEnabled = true
                    binding.loginSubmitText.text = getString(R.string.login_button_label)
                    binding.loginLoadingSpinner.visibility = View.GONE
                }
            }
        }

        @android.webkit.JavascriptInterface
        fun onDirectNativeLoginResponse(statusCode: Int, responseBody: String) {
            if (isPureWebViewLoginMode || !isDirectWebViewNativeRequestPending) return
            isDirectWebViewNativeRequestPending = false
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    handleNativeLoginResponse(
                        responseCode = statusCode,
                        responseBodyString = responseBody,
                        responseCookies = emptyList(),
                        transportLabel = "webview_direct"
                    )
                } finally {
                    capturedLoginBody = null
                }
            }
        }

        @android.webkit.JavascriptInterface
        fun onDirectNativeLoginError(errorMessage: String) {
            if (isPureWebViewLoginMode || !isDirectWebViewNativeRequestPending) return
            isDirectWebViewNativeRequestPending = false
            capturedLoginBody = null
            DiagnosticLogger.w(TAG, "POST /mobile/login (mode=webview_direct) JS fetch error: ${errorMessage.take(80)}")
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                binding.loginSubmitButton.isEnabled = true
                binding.loginSubmitText.text = getString(R.string.login_button_label)
                binding.loginLoadingSpinner.visibility = View.GONE
                binding.loginErrorText.text = getString(R.string.login_failed_code, 0)
                binding.loginErrorText.visibility = View.VISIBLE
            }
        }
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        val prefs = AppPreferences(newBase)
        val systemLocale = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            android.content.res.Resources.getSystem().configuration.locales.get(0)
        } else {
            @Suppress("DEPRECATION")
            android.content.res.Resources.getSystem().configuration.locale
        }
        val locale = dev.xacnio.kciktv.shared.util.SupportedLanguages.resolveLocale(prefs.language, systemLocale)
        java.util.Locale.setDefault(locale)
        // Only override the locale
        val config = android.content.res.Configuration()
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeEngine.installInflaterFactory(this)
        super.onCreate(savedInstanceState)
        
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Force LTR layout regardless of language
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        
        prefs = AppPreferences(this)
        
        // Apply Theme Color
        val palette = ThemeEngine.resolve(this, prefs)
        val themeColor = palette.accent
        binding.loginSubmitButton.backgroundTintList = ColorStateList.valueOf(themeColor)
        binding.loginSubmitText.setTextColor(palette.onAccent)
        binding.loginLoadingSpinner.indeterminateTintList = ColorStateList.valueOf(palette.onAccent)
        binding.btnSwitchToWebView.setTextColor(themeColor)
        binding.webViewLoading.indeterminateTintList = ColorStateList.valueOf(themeColor)
        try {
            binding.otpLogoP1.setTextColor(themeColor)
            binding.otpLogoP2.setTextColor(themeColor)
        } catch (e: Exception) {
            // Layout mismatch
        }
        if (palette.isMaterialYou) {
            binding.root.setBackgroundColor(palette.background)
            binding.webViewContainer.setBackgroundColor(palette.background)
            binding.loginOtpContainer.setBackgroundColor(palette.background)
            findFirstCardView(binding.root)?.setCardBackgroundColor(palette.surface)
        }
        
        // Apply cursor color to OTP fields
        val fields = listOf(binding.otp1, binding.otp2, binding.otp3, binding.otp4, binding.otp5, binding.otp6)
        fields.forEach { setCursorColor(it, themeColor) }
        
        setupWebViewLogin()
    }

    private fun findFirstCardView(root: View): CardView? {
        if (root is CardView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findFirstCardView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
    
    // Helper to set cursor color programmatically
    private fun setCursorColor(view: android.widget.EditText, color: Int) {
        try {
            // Get the cursor resource id
            var field = android.widget.TextView::class.java.getDeclaredField("mCursorDrawableRes")
            field.isAccessible = true
            val drawableResId = field.getInt(view)

            // Get the editor
            field = android.widget.TextView::class.java.getDeclaredField("mEditor")
            field.isAccessible = true
            val editor = field.get(view)

            // Get the drawable and set a tint
            val drawable = androidx.core.content.ContextCompat.getDrawable(view.context, drawableResId)
            drawable?.setTint(color)
            val drawables = arrayOf(drawable, drawable)

            // Set the drawables
            field = editor.javaClass.getDeclaredField("mCursorDrawable")
            field.isAccessible = true
            field.set(editor, drawables)
        } catch (e: Exception) {
            // Fallback for API 29+ or failure
             if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                 val drawable = view.textCursorDrawable
                 drawable?.setTint(color)
                 view.textCursorDrawable = drawable
             }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebViewLogin() {
        binding.loginBackButton.setOnClickListener {
            finish()
        }
        
        // Definitions must be here
        val webView = binding.loginWebView
        
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPureWebViewLoginMode && webView.canGoBack()) {
                    webView.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        
        val cookieManager = CookieManager.getInstance()
        
        // Always start with a clean slate
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
        
        // Enable WebView debugging only in debug builds
        WebView.setWebContentsDebuggingEnabled(dev.xacnio.kciktv.BuildConfig.DEBUG)
        
        // Enable cookies
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        // Derive sanitized UA & matching Sec-Ch-Ua from the device's actual WebView engine
        val rawDefaultUa = try {
            webView.settings.userAgentString?.takeIf { it.isNotBlank() }
                ?: android.webkit.WebSettings.getDefaultUserAgent(this)
        } catch (_: Throwable) {
            try {
                android.webkit.WebSettings.getDefaultUserAgent(this)
            } catch (_: Throwable) {
                null
            }
        }
        browserProfile = LoginUserAgentHelper.buildProfile(rawDefaultUa)
        DiagnosticLogger.i(
            TAG,
            "Login initialized: mode=${currentLoginModeName()} chromeMajor=${browserProfile.chromeMajorVersion} sdk=${android.os.Build.VERSION.SDK_INT}"
        )

        // Configure WebView Settings
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString = browserProfile.userAgent
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            loadWithOverviewMode = true
            useWideViewPort = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        // Show Form-based Login, Hide WebView (but keep it active for KPSDK)
        binding.loginEmailInput.visibility = View.VISIBLE
        binding.loginPasswordInput.visibility = View.VISIBLE
        binding.loginOtpContainer.visibility = View.GONE
        binding.loginSubmitButton.visibility = View.VISIBLE
        binding.loginErrorText.visibility = View.GONE
        binding.webViewContainer.visibility = View.INVISIBLE // Invisible (not GONE) to keep JS running
        
        // Disable header list for now (handled by proxy)
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
            }
        } catch (e: Exception) {
            // Ignore
        }
        
        // Listen for KPSDK readiness.
        webView.addJavascriptInterface(LoginJsInterface(), "KCIKTVLogin")
        
        // Setup Native Login TextWatchers and Button
        setupNativeLoginFlow(webView)
        
        webView.webViewClient = object : WebViewClient() {
            
            // INTERCEPT LOGIN REQUEST - Extract KPSDK headers and make request via OkHttp
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                if (request == null) return null
                
                val uri = request.url
                if (request.method == "POST" &&
                    isKickLoginEndpoint(uri.scheme, validatedWebHost(uri), uri.path, uri.port)
                ) {
                    if (isPureWebViewLoginMode || isDirectWebViewNativeRequestPending) {
                        val bypassMode = if (isPureWebViewLoginMode) "pure_webview" else "webview_direct"
                        DiagnosticLogger.i(TAG, "POST /mobile/login bypassed (mode=$bypassMode)")
                        return null
                    }

                    Log.d(TAG, "Login request intercepted")
                    
                    // Extract KPSDK and auth headers
                    val headers = request.requestHeaders ?: emptyMap()
                    
                    val kpsdkCd = headers["x-kpsdk-cd"] ?: headers["X-Kpsdk-Cd"]
                    val kpsdkCt = headers["x-kpsdk-ct"] ?: headers["X-Kpsdk-Ct"]
                    val kpsdkH = headers["x-kpsdk-h"] ?: headers["X-Kpsdk-H"]
                    val kpsdkV = headers["x-kpsdk-v"] ?: headers["X-Kpsdk-V"]
                    val xsrfToken = headers["x-xsrf-token"] ?: headers["X-Xsrf-Token"]
                    val referer = headers["referer"] ?: headers["Referer"]
                    val authorization = headers["authorization"] ?: headers["Authorization"]
                    val contentType = headers["content-type"] ?: headers["Content-Type"] ?: "application/json"
                    
                    // Use body directly (set by Native Flow before triggering fetch)
                    // No need to wait/sleep, avoiding thread blocking/freezing.
                    val body = capturedLoginBody ?: return null
                    
                    try {
                        val client = buildLoginHttpClient()
                        
                        val requestBuilder = Request.Builder()
                            .url("$KICK_URL$LOGIN_ENDPOINT")
                            .post(body.toRequestBody(contentType.toMediaType()))
                        
                        // 1. Browser Identifiers / Client Hints (matched to real device WebView Chromium version)
                        requestBuilder.header("sec-ch-ua", browserProfile.secChUa)
                        requestBuilder.header("sec-ch-ua-mobile", "?1")
                        requestBuilder.header("sec-ch-ua-platform", "\"Android\"")
                        requestBuilder.header("Upgrade-Insecure-Requests", "1")
                        
                        // 2. Standard Headers
                        requestBuilder.header("Origin", "https://kick.com")
                        requestBuilder.header("Content-Type", contentType)
                        requestBuilder.header("User-Agent", browserProfile.userAgent)
                        requestBuilder.header("Accept", "application/json, text/plain, */*")
                        
                        // 3. Sec-Fetch Headers
                        requestBuilder.header("Sec-Fetch-Site", "same-origin")
                        requestBuilder.header("Sec-Fetch-Mode", "cors")
                        requestBuilder.header("Sec-Fetch-Dest", "empty")
                        
                        // 4. Context Headers
                        referer?.let { requestBuilder.header("Referer", it) }
                        requestBuilder.header("Accept-Encoding", "gzip, deflate") 
                        requestBuilder.header("Accept-Language", "en-US,en;q=0.9")
                        
                        // 5. Auth & Custom KPSDK Headers
                        // Important: Server might expect these at specific positions, but usually standard headers first is safer
                        kpsdkCd?.let { requestBuilder.header("x-kpsdk-cd", it) }
                        kpsdkCt?.let { requestBuilder.header("x-kpsdk-ct", it) }
                        kpsdkH?.let { requestBuilder.header("x-kpsdk-h", it) }
                        kpsdkV?.let { requestBuilder.header("x-kpsdk-v", it) }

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
                                        extractedXsrf = java.net.URLDecoder.decode(value, "UTF-8")
                                    } else if (key == "kick_session") {
                                        extractedSession = java.net.URLDecoder.decode(value, "UTF-8")
                                    }
                                }
                            }
                        }

                        // XSRF-TOKEN (Manual from Cookie > Intercepted)
                        val finalXsrf = extractedXsrf ?: xsrfToken
                        if (!finalXsrf.isNullOrEmpty()) {
                            requestBuilder.header("X-XSRF-TOKEN", finalXsrf)
                        }

                        // Authorization (Manual Session Bearer > Intercepted)
                        if (!extractedSession.isNullOrEmpty()) {
                            requestBuilder.header("Authorization", "Bearer $extractedSession")
                        } else {
                            authorization?.let { requestBuilder.header("Authorization", it) }
                        }
                        
                        // 6. Cookies (Last)
                        cookieStr?.let { requestBuilder.header("Cookie", it) }

                        val builtRequest = requestBuilder.build()
                        
                        val responseCode: Int
                        val responseMessage: String
                        val contentEncoding: String?
                        val responseCookies: List<String>
                        var responseBodyBytes: ByteArray
                        client.newCall(builtRequest).execute().use { response ->
                            responseCode = response.code
                            responseMessage = response.message
                            contentEncoding = response.header("Content-Encoding")
                            responseCookies = response.headers("Set-Cookie")
                            responseBodyBytes = response.body?.bytes() ?: ByteArray(0)
                        }
                        
                        Log.d(TAG, "✅ OkHttp Login Response: $responseCode")
                        DiagnosticLogger.i(
                            TAG,
                            "POST /mobile/login (mode=native, is2Fa=$is2FaMode) -> HTTP $responseCode"
                        )
                        
                        // Manually decompress GZIP if Header exists (because we disabled OkHttp's transparent GZIP by setting Accept-Encoding)
                        if (contentEncoding?.equals("gzip", ignoreCase = true) == true) {
                            try {
                                val gzipStream = java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(responseBodyBytes))
                                responseBodyBytes = gzipStream.readBytes()
                                gzipStream.close()
                                Log.d(TAG, "📂 Decompressed GZIP response")
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to decompress GZIP", e)
                            }
                        }
                        
                        val responseBodyString = String(responseBodyBytes)

                        handleNativeLoginResponse(
                            responseCode = responseCode,
                            responseBodyString = responseBodyString,
                            responseCookies = responseCookies,
                            transportLabel = "native"
                        )
                        
                        // Return the actual response to WebView
                        return android.webkit.WebResourceResponse(
                            "application/json",
                            "UTF-8",
                            responseCode,
                            responseMessage.ifEmpty { "OK" },
                            mapOf(
                                "Content-Type" to "application/json",
                                "Access-Control-Allow-Origin" to KICK_URL,
                                "Access-Control-Allow-Credentials" to "true"
                            ),
                            java.io.ByteArrayInputStream(responseBodyBytes)
                        )
                        
                    } catch (e: Exception) {
                        capturedLoginBody = null
                        Log.e(TAG, "Login proxy failed: ${e.message}")
                        DiagnosticLogger.w(
                            TAG,
                            "POST /mobile/login (mode=native) network error: ${e.javaClass.simpleName}"
                        )
                        runOnUiThread {
                            binding.loginSubmitButton.isEnabled = true
                            binding.loginSubmitText.text = getString(R.string.login_button_label)
                            binding.loginLoadingSpinner.visibility = View.GONE
                            binding.loginErrorText.text = getString(R.string.login_failed_code, 0)
                            binding.loginErrorText.visibility = View.VISIBLE
                        }
                        return android.webkit.WebResourceResponse(
                            "application/json",
                            "UTF-8",
                            503,
                            "Service Unavailable",
                            mapOf(
                                "Content-Type" to "application/json",
                                "Access-Control-Allow-Origin" to KICK_URL,
                                "Access-Control-Allow-Credentials" to "true"
                            ),
                            java.io.ByteArrayInputStream(ByteArray(0))
                        )
                    } finally {
                        capturedLoginBody = null
                    }
                }
                
                // Let all other requests go through normally
                return null
            }
            
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return shouldOverrideUrlLoading(view, request?.url?.toString())
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                val uri = url?.let(Uri::parse) ?: return true
                return !isAllowedLoginNavigation(uri.scheme, validatedWebHost(uri))
            }
            
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                binding.webViewLoading.visibility = View.VISIBLE
            }
            
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                binding.webViewLoading.visibility = View.GONE
                cookieManager.flush()
                checkCookieForLogin()
                
                Log.d(TAG, "Page loaded: $url")
                
                // Inject basic monitoring, but rely on Kick's own KPSDK loading
                view?.evaluateJavascript("""
                    (function() {
                        // MUTE ALL MEDIA
                        document.querySelectorAll('video, audio').forEach(el => { el.muted = true; el.pause(); });

                        // Auto-click Login Button
                        setTimeout(function() {
                            try {
                                var loginBtn = document.querySelector('[data-testid="login"]');
                                if(loginBtn) {
                                    console.log('[KCIKTV] Auto-clicking login button');
                                    loginBtn.click();
                                }
                            } catch(e) {}
                        }, 1000);

                        if (window._KCIKTVIntercepted) return;
                        window._KCIKTVIntercepted = true;
                        
                        console.log('[KCIKTV] Page loaded, waiting for KPSDK...');
                        
                        // Just check periodically if KPSDK is ready
                        var checkInterval = setInterval(function() {
                            if (window.KPSDK || document.querySelector('script[src*="fp"]')) {
                                console.log('[KCIKTV] KPSDK Found!');
                                clearInterval(checkInterval);
                                try { window.KCIKTVLogin.onKpsdkReady(); } catch(e) {}
                            }
                        }, 500);

                    })();
                """.trimIndent(), null)
            
            // REMOVE WAIT LOOP in shouldInterceptRequest
            // (Wait logic removed in this replacement block via context matching if possible, otherwise next step)
    
                // Check for session_token removed
            }
            
            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (isPureWebViewLoginMode) {
                    cookieManager.flush()
                    checkCookieForLogin()
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: android.webkit.SslErrorHandler?, error: android.net.http.SslError?) {
                Log.w(TAG, "SSL Error: ${error?.primaryError}")
                handler?.cancel()
            }
            
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: android.webkit.WebResourceResponse?) {
                val url = request?.url?.toString() ?: "unknown"
                val statusCode = errorResponse?.statusCode ?: 0
                
                // Ignore 429 for KPSDK fingerprint endpoints - this is expected behavior
                if (statusCode == 429 && (url.contains("/fp?") || url.contains("kpsdk"))) {
                    Log.d(TAG, "KPSDK fingerprint response (429 is normal): $url")
                    return
                }
                
                val safePath = request?.url?.let { "${it.host.orEmpty()}${it.path.orEmpty()}" } ?: "unknown"
                DiagnosticLogger.w(
                    TAG,
                    "WebView HTTP $statusCode on $safePath (mode=${currentLoginModeName()})"
                )
                Log.e(TAG, "HTTP Error: $statusCode for $url")
            }
            
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                val url = request?.url?.toString() ?: "unknown"
                val errorCode = error?.errorCode ?: 0
                val description = error?.description?.toString() ?: "unknown"
                Log.e(TAG, "Load Error: $errorCode - $description for $url")
            }
        }
        
        // WebChromeClient for console logs
        webView.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress == 100) {
                    binding.webViewLoading.visibility = View.GONE
                }
            }
            
            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                Log.d(TAG, "Console: ${consoleMessage?.message()}")
                return true
            }
        }
        
        // Setup close button (return from pure WebView mode to native login form)
        binding.webViewCloseButton.setOnClickListener {
            isPureWebViewLoginMode = false
            isDirectWebViewNativeRequestPending = false
            capturedLoginBody = null
            pureWebViewCookiePollJob?.cancel()
            pureWebViewCookiePollJob = null
            DiagnosticLogger.i(TAG, "Switched login mode: pure_webview -> native")

            // Return WebView to hidden-but-active background state so KPSDK stays warm
            binding.loginWebView.clearFocus()
            binding.webViewContainer.visibility = View.VISIBLE
            binding.webViewContainer.alpha = 0.01f
            binding.webViewContainer.translationZ = -100f
            binding.webViewContainer.isClickable = false
            binding.webViewContainer.isFocusable = false
            binding.loginWebView.alpha = 0.01f
            binding.loginWebView.isClickable = false
            binding.loginWebView.isFocusable = false
            binding.loginWebView.isFocusableInTouchMode = false
        }
        
        binding.btnSwitchToWebView.setOnClickListener {
            isPureWebViewLoginMode = true
            isDirectWebViewNativeRequestPending = false
            capturedLoginBody = null
            is2FaMode = false
            binding.loginOtpContainer.visibility = View.GONE
            binding.loginEmailInput.isEnabled = true
            binding.loginPasswordInput.isEnabled = true
            resetSubmitButtonUi()

            DiagnosticLogger.i(
                TAG,
                "Switched login mode: native -> pure_webview (chromeMajor=${browserProfile.chromeMajorVersion})"
            )

            binding.webViewContainer.visibility = View.VISIBLE
            binding.webViewContainer.alpha = 1.0f
            binding.webViewContainer.translationZ = 100f
            
            binding.loginWebView.visibility = View.VISIBLE
            binding.loginWebView.alpha = 1.0f
            binding.loginWebView.isClickable = true
            binding.loginWebView.isFocusable = true
            binding.loginWebView.isFocusableInTouchMode = true
            binding.webViewContainer.isClickable = true
            binding.webViewContainer.isFocusable = true
            
            // Request focus to enable keyboard input
            binding.loginWebView.requestFocus()
            
            val currentUrl = binding.loginWebView.url
            if (currentUrl == null || currentUrl == "about:blank" || !currentUrl.contains("kick.com")) {
                 binding.loginWebView.loadUrl(KICK_URL)
            }

            checkCookieForLogin()
            startPureWebViewCookiePolling()
        }
        
        // Fetch initial tokens via OkHttp/Retrofit (as requested)
        fetchInitialTokens(webView)
    }
    
    private fun startPureWebViewCookiePolling() {
        pureWebViewCookiePollJob?.cancel()
        pureWebViewCookiePollJob = lifecycleScope.launch {
            while (isPureWebViewLoginMode && !isLoginCompleted && !isFinishing && !isDestroyed) {
                delay(1000L)
                if (isPureWebViewLoginMode && !isLoginCompleted && !isFinishing && !isDestroyed) {
                    checkCookieForLogin()
                }
            }
        }
    }

    private fun resetSubmitButtonUi() {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            binding.loginSubmitButton.isEnabled = true
            binding.loginSubmitText.text = getString(R.string.login_button_label)
            binding.loginLoadingSpinner.visibility = View.GONE
        }
    }

    private fun handleNativeLoginResponse(
        responseCode: Int,
        responseBodyString: String,
        responseCookies: List<String>,
        transportLabel: String
    ) {
        val cookieManager = CookieManager.getInstance()
        DiagnosticLogger.i(
            TAG,
            "POST /mobile/login (mode=$transportLabel, is2Fa=$is2FaMode) -> HTTP $responseCode"
        )

        if (responseCode in 200..299) {
            if (responseBodyString.contains("\"2fa_required\":true") || responseBodyString.contains("\"otp_required\":true")) {
                Log.d(TAG, "🚨 2FA/OTP Required!")
                val isOtp = responseBodyString.contains("\"otp_required\":true")
                DiagnosticLogger.i(TAG, "Native login requires ${if (isOtp) "OTP" else "2FA"} (mode=$transportLabel)")
                runOnUiThread {
                    show2FAInput(isOtp)
                }
                return
            }

            try {
                val json = org.json.JSONObject(responseBodyString)
                if (json.has("token")) {
                    val token = json.getString("token")
                    var userApiStatus = -1

                    var username = "Kick User"
                    var profilePic: String? = null
                    var userId = 0L
                    var slug: String? = null

                    if (json.has("user")) {
                        val userObj = json.getJSONObject("user")
                        username = userObj.optString("username", username)
                        profilePic = userObj.optString("profile_pic").takeIf { it.isNotEmpty() }
                            ?: userObj.optString("profile_picture").takeIf { it.isNotEmpty() }
                        userId = userObj.optLong("id", 0L)
                    }

                    for (c in responseCookies) {
                        cookieManager.setCookie("https://kick.com", c)
                    }
                    cookieManager.flush()
                    val cookieStr = cookieManager.getCookie("https://kick.com")

                    var savedAuth = false
                    try {
                        Log.d(TAG, "🔍 Fetching Full User Details...")
                        val client = buildLoginHttpClient()
                        val userReq = Request.Builder()
                            .url("https://kick.com/api/v1/user")
                            .header("Authorization", "Bearer $token")
                            .header("Accept", "application/json")
                            .header("User-Agent", browserProfile.userAgent)
                            .header("Sec-Ch-Ua", browserProfile.secChUa)
                            .header("Sec-Ch-Ua-Mobile", "?1")
                            .header("Sec-Ch-Ua-Platform", "\"Android\"")
                            .header("Cookie", cookieStr ?: "")
                            .build()

                        client.newCall(userReq).execute().use { userRes ->
                            userApiStatus = userRes.code
                            if (userRes.isSuccessful) {
                                val userBody = userRes.body?.string() ?: "{}"
                                val userJson = org.json.JSONObject(userBody)

                                username = userJson.optString("username", username)
                                userId = userJson.optLong("id", userId)
                                profilePic = if (userJson.has("profilepic") && !userJson.isNull("profilepic")) {
                                    userJson.getString("profilepic")
                                } else {
                                    profilePic
                                }
                                val chatColor = userJson.optString("chat_color").takeIf { it.isNotEmpty() }

                                val streamerChannel = userJson.optJSONObject("streamer_channel")
                                slug = streamerChannel?.optString("slug")
                                if (slug.isNullOrEmpty()) slug = username

                                Log.d(TAG, "✅ User Details Fetched: $username (ID: $userId, Slug: $slug, Color: $chatColor)")
                                prefs.saveAuth(token, username, profilePic, userId, slug, chatColor)
                                savedAuth = true
                            } else {
                                Log.w(TAG, "⚠️ Failed to fetch user details: ${userRes.code}")
                                prefs.saveAuth(token, username, profilePic, userId, slug)
                                savedAuth = true
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error fetching user details", e)
                    }
                    if (!savedAuth) {
                        prefs.saveAuth(token, username, profilePic, userId, slug)
                    }

                    val fullCookieSnapshot = cookieManager.getCookie("https://kick.com")
                    if (!fullCookieSnapshot.isNullOrEmpty()) {
                        prefs.savedCookies = fullCookieSnapshot
                        Log.d(TAG, "🍪 Saved full cookie snapshot (${fullCookieSnapshot.length} chars)")
                    }

                    isLoginCompleted = true
                    DiagnosticLogger.i(TAG, "Native login succeeded (mode=$transportLabel, userApiHttp=$userApiStatus)")

                    runOnUiThread {
                        cookieManager.removeAllCookies(null)
                        cookieManager.flush()
                        Log.d(TAG, "🧹 WebView Cookies cleared for security after login")

                        capturedLoginBody = null
                        pureWebViewCookiePollJob?.cancel()
                        prefs.notifiedLiveSessions = emptySet()
                        prefs.commitActiveAccountToList()
                        PreloadCache.clearFollowing()
                        val newOwnerKey = PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
                        NotificationWorkScheduler.clearAccountState(this@LoginActivity, newOwnerKey)
                        NotificationWorkScheduler.syncLiveStreamCheck(this@LoginActivity, prefs)
                        AppToast.makeText(this@LoginActivity, getString(R.string.login_success_welcome, username), Toast.LENGTH_LONG).show()
                        setResult(android.app.Activity.RESULT_OK)
                        finish()
                    }
                } else {
                    capturedLoginBody = null
                    DiagnosticLogger.w(TAG, "Native login 2xx response missing token (mode=$transportLabel)")
                    resetSubmitButtonUi()
                }
            } catch (e: Exception) {
                capturedLoginBody = null
                Log.e(TAG, "Failed to parse successful login json", e)
                DiagnosticLogger.w(TAG, "Native login response parse error (mode=$transportLabel): ${e.javaClass.simpleName}")
                resetSubmitButtonUi()
            }
        } else {
            capturedLoginBody = null
            Log.e(TAG, "❌ Login Failed ($responseCode)")
            DiagnosticLogger.w(
                TAG,
                "Native login failed: HTTP $responseCode (mode=$transportLabel, is2Fa=$is2FaMode)"
            )

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                binding.loginSubmitButton.isEnabled = true
                binding.loginSubmitText.text = getString(R.string.login_button_label)
                binding.loginLoadingSpinner.visibility = View.GONE

                var errorMsg = getString(R.string.login_failed_code, responseCode)
                try {
                    val json = org.json.JSONObject(responseBodyString)
                    if (json.has("message")) errorMsg = json.getString("message")
                    else if (json.has("error")) errorMsg = json.getString("error")
                    else if (json.has("errors")) {
                        val errors = json.getJSONObject("errors")
                        val keys = errors.keys()
                        if (keys.hasNext()) errorMsg = errors.getJSONArray(keys.next()).getString(0)
                    }
                } catch (_: Exception) {}

                binding.loginErrorText.text = errorMsg
                binding.loginErrorText.visibility = View.VISIBLE

                if (is2FaMode) {
                    AppToast.makeText(this@LoginActivity, errorMsg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun submitLoginPayload(webView: WebView, bodyJson: String) {
        if (isPureWebViewLoginMode) {
            capturedLoginBody = null
            isDirectWebViewNativeRequestPending = false
            return
        }
        val uri = webView.url?.let(Uri::parse) ?: run {
            capturedLoginBody = null
            isDirectWebViewNativeRequestPending = false
            resetSubmitButtonUi()
            return
        }
        if (uri.scheme != "https" || !validatedWebHost(uri).equals("kick.com", ignoreCase = true) ||
            (uri.port != -1 && uri.port != 443)
        ) {
            capturedLoginBody = null
            isDirectWebViewNativeRequestPending = false
            resetSubmitButtonUi()
            return
        }

        capturedLoginBody = bodyJson
        if (useDirectWebViewNativeTransport) {
            // Android 6-7 (API < 26): execute CSRF + /mobile/login directly inside Chromium's
            // TLS/network stack so Kasada does not reject OkHttp's older TLS 1.2 handshake with 429.
            isDirectWebViewNativeRequestPending = true
            webView.evaluateJavascript("""
                (function() {
                    if (location.origin !== '$KICK_URL') {
                        if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectNativeLoginError('bad_origin');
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
                    var doLogin = function() {
                        var headers = {
                            'Content-Type': 'application/json',
                            'Accept': 'application/json, text/plain, */*'
                        };
                        var xsrf = readXsrf();
                        if (xsrf) headers['X-XSRF-TOKEN'] = xsrf;
                        fetch('$KICK_URL$LOGIN_ENDPOINT', {
                            method: 'POST',
                            credentials: 'include',
                            headers: headers,
                            body: JSON.stringify($bodyJson)
                        }).then(function(resp) {
                            return resp.text().then(function(txt) {
                                if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectNativeLoginResponse(resp.status, txt || '');
                            });
                        }).catch(function(err) {
                            if (window.KCIKTVLogin) window.KCIKTVLogin.onDirectNativeLoginError(String(err || 'fetch_error'));
                        });
                    };
                    fetch('$KICK_URL/sanctum/csrf', {
                        method: 'GET',
                        credentials: 'include',
                        headers: { 'Accept': 'application/json' }
                    }).then(doLogin, doLogin);
                })();
            """.trimIndent(), null)
            return
        }

        // Android 8+ (API >= 26): KPSDK needs the real payload to compute its request headers,
        // and shouldInterceptRequest replays it via OkHttp.
        webView.evaluateJavascript("""
            (function() {
                if (location.origin !== '$KICK_URL') return;
                fetch('$KICK_URL$LOGIN_ENDPOINT', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify($bodyJson)
                }).catch(err => console.error(err));
            })();
        """.trimIndent(), null)
    }

    private fun buildLoginHttpClient(): OkHttpClient {
        // Set the redirect policy on the transport that actually sends the credentials.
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

        return builder.connectionSpecs(listOf(okhttp3.ConnectionSpec.MODERN_TLS))
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .followRedirects(false)
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private fun fetchInitialTokens(webView: WebView) {
        if (useDirectWebViewNativeTransport) {
            // Android 6-7 (API < 26): load kick.com directly in Chromium WebView without hitting
            // /kick-token-provider via platform OkHttp TLS 1.2 first.
            DiagnosticLogger.i(TAG, "Skipping OkHttp /kick-token-provider on API ${android.os.Build.VERSION.SDK_INT}; loading WebView directly")
            webView.loadUrl("https://kick.com")
            if (!isPureWebViewLoginMode) {
                binding.webViewContainer.visibility = View.VISIBLE
                binding.webViewContainer.alpha = 0.01f
                binding.webViewContainer.translationZ = -100f
                binding.loginWebView.visibility = View.VISIBLE
                binding.loginWebView.alpha = 0.01f
                binding.webViewContainer.isClickable = false
                binding.webViewContainer.isFocusable = false
                binding.loginWebView.isClickable = false
                binding.loginWebView.isFocusable = false
            }
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "🚀 Fetching initial tokens from provider...")
                
                val client = buildLoginHttpClient()

                val request = Request.Builder()
                    .url("https://kick.com/kick-token-provider")
                    .header("Accept", "application/json")
                    .header("Accept-Language", "en-GB,en;q=0.9")
                    .header("Cache-Control", "no-cache")
                    .header("Pragma", "no-cache")
                    .header("Priority", "u=1, i")
                    .header("Referer", "https://kick.com/")
                    .header("Sec-Ch-Ua", browserProfile.secChUa)
                    .header("Sec-Ch-Ua-Mobile", "?1")
                    .header("Sec-Ch-Ua-Platform", "\"Android\"")
                    .header("Sec-Fetch-Dest", "empty")
                    .header("Sec-Fetch-Mode", "cors")
                    .header("Sec-Fetch-Site", "same-origin")
                    .header("User-Agent", browserProfile.userAgent)
                    .build()

                val responseCode: Int
                val cookies: List<String>
                client.newCall(request).execute().use { response ->
                    responseCode = response.code
                    cookies = response.headers("Set-Cookie")
                }
                Log.d(TAG, "Token Provider Response: $responseCode")
                DiagnosticLogger.i(TAG, "GET /kick-token-provider -> HTTP $responseCode (setCookies=${cookies.size})")

                val cookieManager = CookieManager.getInstance()
                
                if (cookies.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        // Inject Cookies
                        for (cookie in cookies) {
                            cookieManager.setCookie("https://kick.com", cookie)
                        }
                        cookieManager.flush()
                        
                        // NOW load WebView (Load main page to ensure KPSDK loads)
                        webView.loadUrl("https://kick.com") 
                        
                        if (!isPureWebViewLoginMode) {
                            // Setup UI visibility (Hidden but active)
                            binding.webViewContainer.visibility = View.VISIBLE
                            binding.webViewContainer.alpha = 0.01f
                            binding.webViewContainer.translationZ = -100f // Send to back!
                            binding.loginWebView.visibility = View.VISIBLE
                            binding.loginWebView.alpha = 0.01f
                            
                            // Disable interaction
                            binding.webViewContainer.isClickable = false
                            binding.webViewContainer.isFocusable = false
                            binding.loginWebView.isClickable = false
                            binding.loginWebView.isFocusable = false
                        }
                    }
                } else {
                    Log.w(TAG, "⚠️ No cookies received from token provider")
                     withContext(Dispatchers.Main) {
                        // Fallback load
                        webView.loadUrl("https://kick.com")
                     }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to fetch tokens", e)
                DiagnosticLogger.w(TAG, "GET /kick-token-provider failed: ${e.javaClass.simpleName}")
                withContext(Dispatchers.Main) {
                    webView.loadUrl("https://kick.com")
                }
            }
        }
    }
    
    private fun setupNativeLoginFlow(webView: WebView) {
        
        binding.loginSubmitButton.setOnClickListener {
            // 2FA SUBMISSION LOGIC
            // ... (Logic below handles submission)
            // 2FA SUBMISSION LOGIC
            if (is2FaMode) {
                val code = getOtpCode()
                if (code.length != 6) {
                    binding.loginErrorText.setText(getString(R.string.enter_6_digit_code))
                    binding.loginErrorText.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                
                binding.loginSubmitButton.isEnabled = false
                binding.loginSubmitText.text = getString(R.string.verifying)
                binding.loginLoadingSpinner.visibility = View.VISIBLE
                binding.loginErrorText.visibility = View.GONE
                
                // Update payload with OTP (rebuild cleanly from form inputs if capturedLoginBody was cleared)
                try {
                    val json = capturedLoginBody?.let { org.json.JSONObject(it) } ?: org.json.JSONObject().apply {
                        put("email", binding.loginEmailInput.text.toString())
                        put("password", binding.loginPasswordInput.text.toString())
                        put("isMobileRequest", true)
                    }
                    json.put("one_time_password", code)
                    val bodyJson = json.toString()
                    submitLoginPayload(webView, bodyJson)
                } catch (e: Exception) {
                    capturedLoginBody = null
                    Log.e(TAG, "Failed to update 2FA payload", e)
                    resetSubmitButtonUi()
                }
                return@setOnClickListener
            }

            // INITIAL LOGIN LOGIC
            val email = binding.loginEmailInput.text.toString()
            val password = binding.loginPasswordInput.text.toString()
            
            if (email.isBlank() || password.isBlank()) {
                binding.loginErrorText.setText(getString(R.string.fill_all_fields))
                binding.loginErrorText.visibility = View.VISIBLE
                return@setOnClickListener
            }
            
            binding.loginSubmitButton.isEnabled = false
            binding.loginSubmitText.text = getString(R.string.logging_in)
            binding.loginLoadingSpinner.visibility = View.VISIBLE
            
            if (useDirectWebViewNativeTransport) {
                val bodyJson = org.json.JSONObject().apply {
                    put("email", email)
                    put("password", password)
                    put("isMobileRequest", true)
                }.toString()
                try {
                    submitLoginPayload(webView, bodyJson)
                } catch (t: Throwable) {
                    capturedLoginBody = null
                    isDirectWebViewNativeRequestPending = false
                    Log.e(TAG, "Failed to inject direct WebView login script", t)
                    resetSubmitButtonUi()
                }
                return@setOnClickListener
            }

            // Launch background task to hit sanctum/csrf FIRST
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Log.d(TAG, "⚡ Requesting Sanctum CSRF...")
                    val cookieManager = CookieManager.getInstance()
                    val currentCookies = cookieManager.getCookie("https://kick.com")
                    
                    val client = buildLoginHttpClient()

                    val request = Request.Builder()
                        .url("https://kick.com/sanctum/csrf")
                        .header("Accept", "application/json")
                        .header("Accept-Language", "en-GB,en;q=0.9")
                        .header("Cache-Control", "no-cache")
                        .header("Pragma", "no-cache")
                        .header("Priority", "u=1, i")
                        .header("Referer", "https://kick.com/")
                        .header("Sec-Ch-Ua", browserProfile.secChUa)
                        .header("Sec-Ch-Ua-Mobile", "?1")
                        .header("Sec-Ch-Ua-Platform", "\"Android\"")
                        .header("Sec-Fetch-Dest", "empty")
                        .header("Sec-Fetch-Mode", "cors")
                        .header("Sec-Fetch-Site", "same-origin")
                        .header("User-Agent", browserProfile.userAgent)
                        .header("Cookie", currentCookies ?: "")
                        .build()

                    val responseCode: Int
                    val bodyStr: String
                    val newCookies: List<String>
                    client.newCall(request).execute().use { response ->
                        responseCode = response.code
                        bodyStr = response.body?.string().orEmpty()
                        newCookies = response.headers("Set-Cookie")
                    }
                    Log.d(TAG, "Sanctum CSRF Response: $responseCode")
                    DiagnosticLogger.i(TAG, "GET /sanctum/csrf -> HTTP $responseCode (setCookies=${newCookies.size})")
                    
                    // Inject Sanctum JS Config if present (Extract from HTML)
                    if (bodyStr.contains("window.KPSDK")) {
                        try {
                            val scriptRegex = Regex("<script[^>]*>(.*?)</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                            val matches = scriptRegex.findAll(bodyStr)
                            
                            val configScript = matches.map { it.groupValues[1] }.find { it.contains("window.KPSDK") }
                            
                            if (configScript != null) {
                                withContext(Dispatchers.Main) {
                                    if (isFinishing || isDestroyed) return@withContext
                                    Log.d(TAG, "💉 Injecting Extracted Sanctum KPSDK Config...")
                                    try {
                                        webView.evaluateJavascript(configScript, null)
                                    } catch (t: Throwable) {
                                        Log.e(TAG, "Failed to inject Sanctum config script", t)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to extract/inject Sanctum script", e)
                        }
                    }
                    
                    // Update cookies if any
                    if (newCookies.isNotEmpty()) {
                         withContext(Dispatchers.Main) {
                            Log.d(TAG, "🍪 Setting ${newCookies.size} Sanctum cookies...")
                            for (cookie in newCookies) {
                                cookieManager.setCookie("https://kick.com", cookie)
                            }
                            cookieManager.flush()
                        }
                    }
                    
                } catch (e: Exception) {
                    Log.e(TAG, "Sanctum CSRF Check Failed", e)
                    DiagnosticLogger.w(TAG, "GET /sanctum/csrf failed: ${e.javaClass.simpleName}")
                }
                
                // Proceed to Login Flow (Main Thread)
                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed || isPureWebViewLoginMode) return@withContext

                    // Prepare body safely using JSONObject
                    val bodyJson = org.json.JSONObject().apply {
                        put("email", email)
                        put("password", password)
                        put("isMobileRequest", true)
                    }.toString()
                    
                    try {
                        submitLoginPayload(webView, bodyJson)
                    } catch (t: Throwable) {
                        capturedLoginBody = null
                        Log.e(TAG, "Failed to inject login script", t)
                        resetSubmitButtonUi()
                    }
                }
            }
        }
    
        // Simple text watchers to clear error
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.loginErrorText.visibility = View.GONE
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }
        binding.loginEmailInput.addTextChangedListener(watcher)
        binding.loginPasswordInput.addTextChangedListener(watcher)
        
        setupOtpFields()
        
        // 2FA Overlay Listeners
        binding.otpCloseButton.setOnClickListener {
            is2FaMode = false
            capturedLoginBody = null
            binding.loginOtpContainer.visibility = View.GONE
            binding.loginEmailInput.isEnabled = true
            binding.loginPasswordInput.isEnabled = true
            binding.loginSubmitButton.isEnabled = true
            binding.loginSubmitText.text = getString(R.string.login_button_label)
        }
        
        binding.otpTitle.setOnClickListener {
            binding.otpCloseButton.performClick()
        }
    }
    
    private fun checkCookieForLogin() {
        if (isLoginCompleted) return
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (lastCookieVerifyFailureElapsedMs > 0L && nowElapsed - lastCookieVerifyFailureElapsedMs < 2500L) {
            return
        }
        
        val cookieManager = CookieManager.getInstance()
        val cookieStr = cookieManager.getCookie("https://kick.com") ?: return
        
        if (cookieStr.contains("session_token")) {
             val pairs = cookieStr.split(";")
             for (pair in pairs) {
                val parts = pair.trim().split("=")
                if (parts.size >= 2) {
                    val key = parts[0].trim()
                    if (key == "session_token") {
                         val value = parts.drop(1).joinToString("=")
                         val token = try {
                             java.net.URLDecoder.decode(value, "UTF-8")
                         } catch (_: Exception) {
                             value
                         }
                         
                         if (token.isNotEmpty() && !isLoginCompleted) {
                             Log.d(TAG, "🍪 Detected session_token cookie! Initiating login check...")
                             performCookieLogin(token, cookieStr)
                             return
                         }
                    }
                }
             }
        }
    }

    private fun performCookieLogin(token: String, allCookies: String) {
        if (isLoginCompleted) return
        isLoginCompleted = true 
        
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                 Log.d(TAG, "🔍 Verifying session_token with api/v1/user...")
                 val client = buildLoginHttpClient()
                    
                 val request = Request.Builder()
                    .url("https://kick.com/api/v1/user")
                    .header("Authorization", "Bearer $token")
                    .header("Cookie", allCookies)
                    .header("Accept", "application/json")
                    .header("Referer", "https://kick.com/")
                    .header("User-Agent", browserProfile.userAgent)
                    .header("Sec-Ch-Ua", browserProfile.secChUa)
                    .header("Sec-Ch-Ua-Mobile", "?1")
                    .header("Sec-Ch-Ua-Platform", "\"Android\"")
                    .build()
                
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: "{}"
                        val json = org.json.JSONObject(body)
                        
                        val userId = json.optLong("id")
                        val username = json.optString("username")
                        val profilePic = json.optString("profilepic").takeIf { it.isNotEmpty() }
                            ?: json.optString("profile_pic").takeIf { it.isNotEmpty() }
                            ?: json.optString("profile_picture").takeIf { it.isNotEmpty() }
                        val chatColor = json.optString("chat_color").takeIf { it.isNotEmpty() }
                        var slug = json.optJSONObject("streamer_channel")?.optString("slug")
                        if (slug.isNullOrEmpty()) slug = username
                        
                        DiagnosticLogger.i(
                            TAG,
                            "Cookie login succeeded (mode=${currentLoginModeName()}, userApiHttp=${response.code})"
                        )
                         withContext(Dispatchers.Main) {
                            pureWebViewCookiePollJob?.cancel()
                            pureWebViewCookiePollJob = null
                            prefs.saveAuth(token, username, profilePic, userId, slug, chatColor)
                            // Save the full cookie set too
                            prefs.cookies = allCookies
                            capturedLoginBody = null
                            prefs.notifiedLiveSessions = emptySet()
                            prefs.commitActiveAccountToList()
                            PreloadCache.clearFollowing()
                            val newOwnerKey = PreloadCache.accountOwnerKey(prefs.userId, prefs.username, prefs.authToken)
                            NotificationWorkScheduler.clearAccountState(this@LoginActivity, newOwnerKey)
                            NotificationWorkScheduler.syncLiveStreamCheck(this@LoginActivity, prefs)
                            CookieManager.getInstance().apply {
                                removeAllCookies(null)
                                flush()
                            }
                            AppToast.makeText(this@LoginActivity, getString(R.string.login_success_cookie), Toast.LENGTH_LONG).show()
                            setResult(android.app.Activity.RESULT_OK)
                            finish()
                         }
                    } else {
                        Log.w(TAG, "⚠️ session_token found but API returned ${response.code}")
                        DiagnosticLogger.w(
                            TAG,
                            "Cookie login user verification failed: HTTP ${response.code} (mode=${currentLoginModeName()})"
                        )
                        lastCookieVerifyFailureElapsedMs = android.os.SystemClock.elapsedRealtime()
                        isLoginCompleted = false 
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Cookie login check failed", e)
                DiagnosticLogger.w(
                    TAG,
                    "Cookie login verification error: ${e.javaClass.simpleName} (mode=${currentLoginModeName()})"
                )
                lastCookieVerifyFailureElapsedMs = android.os.SystemClock.elapsedRealtime()
                isLoginCompleted = false
            }
        }
    }

    private fun getOtpCode(): String {
        return binding.otp1.text.toString() +
               binding.otp2.text.toString() +
               binding.otp3.text.toString() +
               binding.otp4.text.toString() +
               binding.otp5.text.toString() +
               binding.otp6.text.toString()
    }

    private fun setupOtpFields() {
        val edits = listOf(binding.otp1, binding.otp2, binding.otp3, binding.otp4, binding.otp5, binding.otp6)
        
        // Apply Theme Color to OTP logic
        val themeColor = ThemeEngine.resolve(this, prefs).accent
        
        for (i in edits.indices) {
            val editText = edits[i]
            
            // Dynamic theme color for focus state
            editText.setOnFocusChangeListener { view, hasFocus ->
                val bg = android.graphics.drawable.GradientDrawable()
                bg.cornerRadius = 12f * resources.displayMetrics.density
                
                if (hasFocus) {
                    bg.setStroke((2f * resources.displayMetrics.density).toInt(), themeColor)
                    bg.setColor(0) // Transparent
                } else {
                    if ((view as android.widget.EditText).text.isNotEmpty()) {
                         bg.setStroke((1f * resources.displayMetrics.density).toInt(), android.graphics.Color.WHITE)
                    } else {
                         bg.setStroke((1f * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#444444"))
                    }
                    bg.setColor(0)
                }
                view.background = bg
            }
            
            editText.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    // Paste Detection / Overflow (if length > 1)
                    if (s != null && s.length > 1) {
                         if (i == 0) {
                            val pasted = s.toString()
                            for (j in 0 until minOf(pasted.length, 6)) {
                                if (j < edits.size) edits[j].setText(pasted[j].toString())
                            }
                            val safeIdx = minOf(pasted.length - 1, 5)
                            edits[safeIdx].requestFocus()
                            try { edits[safeIdx].setSelection(edits[safeIdx].text.length) } catch(e:Exception){}
                            
                            if (pasted.length >= 6) handleOtpSubmit()
                        } else {
                            // Keep last char only for other fields
                            try {
                                val lastChar = s.last().toString()
                                editText.setText(lastChar)
                                editText.setSelection(lastChar.length)
                            } catch(e:Exception){}
                        }
                        return
                    }
                    
                    if (s?.length == 1) {
                         binding.loginErrorText.visibility = View.GONE
                        if (i < edits.size - 1) {
                            edits[i + 1].requestFocus()
                        } else {
                            // Last digit filled, hide keyboard or auto-submit
                             val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                             imm?.hideSoftInputFromWindow(editText.windowToken, 0)
                             
                             // Auto Submit
                             handleOtpSubmit()
                        }
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
            
            // Backspace handling
            editText.setOnKeyListener { _, keyCode, event ->
                if (keyCode == android.view.KeyEvent.KEYCODE_DEL && event.action == android.view.KeyEvent.ACTION_DOWN) {
                    if (editText.text.isEmpty() && i > 0) {
                        edits[i - 1].requestFocus()
                        edits[i - 1].setText("") // Clear previous too
                        return@setOnKeyListener true
                    }
                }
                false
            }
        }
    }
    
    private fun hideFormBasedLogin() {
        try {
            binding.loginEmailInput.visibility = View.GONE
            binding.loginPasswordInput.visibility = View.GONE
            binding.loginOtpContainer.visibility = View.GONE
            binding.loginSubmitButton.visibility = View.GONE
            binding.loginErrorText.visibility = View.GONE
            binding.btnSwitchToWebView.visibility = View.GONE
        } catch (e: Exception) {
            // Some views might not exist
        }
    }
    
    private fun show2FAInput(isOtp: Boolean = false) {
        is2FaMode = true
        binding.loginLoadingSpinner.visibility = View.GONE
        
        // Disable form inputs to prevent interaction behind overlay
        binding.loginEmailInput.isEnabled = false
        binding.loginPasswordInput.isEnabled = false
        
        // Show Overlay
        binding.loginOtpContainer.visibility = View.VISIBLE
        binding.otp1.requestFocus()

        if (isOtp) {
            binding.otpTitle.text = getString(R.string.otp_required_title)
            binding.otpSubtitle.text = getString(R.string.otp_required_desc)
        } else {
            binding.otpTitle.text = getString(R.string.verify_2fa_title)
            binding.otpSubtitle.text = getString(R.string.verify_2fa_desc)
        }
        
        AppToast.makeText(this, if(isOtp) getString(R.string.otp_required_title) else getString(R.string.twofa_required), Toast.LENGTH_SHORT).show()
    }
    
    // Check if OTP is full and submit
    private fun handleOtpSubmit() {
        val code = getOtpCode()
        if (code.length == 6) {
            binding.loginSubmitButton.performClick()
        }
    }

    override fun onDestroy() {
        pureWebViewCookiePollJob?.cancel()
        pureWebViewCookiePollJob = null
        isDirectWebViewNativeRequestPending = false
        capturedLoginBody = null
        try {
            binding.loginWebView.apply {
                stopLoading()
                removeJavascriptInterface("KCIKTVLogin")
                loadUrl("about:blank")
                clearHistory()
                onPause()
                (parent as? android.view.ViewGroup)?.removeView(this)
                removeAllViews()
                destroy()
            }
        } catch (_: Exception) {}
        if (!isLoginCompleted) {
            try {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            } catch (_: Exception) {}
        }
        super.onDestroy()
    }
}

private val LOGIN_SUBDOMAIN_SUFFIXES = setOf(
    ".google.com", ".apple.com", ".cloudflare.com", ".hcaptcha.com", ".arkoselabs.com",
    ".funcaptcha.com", ".gstatic.com", ".recaptcha.net"
)

internal fun isAllowedLoginNavigation(scheme: String?, host: String?): Boolean =
    scheme == "https" && host != null && (
        isHostOrSubdomain(host, "kick.com") ||
            LOGIN_SUBDOMAIN_SUFFIXES.any { host.length > it.length && host.endsWith(it, ignoreCase = true) }
        )

internal fun isKickLoginEndpoint(scheme: String?, host: String?, path: String?, port: Int): Boolean =
    scheme == "https" && host.equals("kick.com", ignoreCase = true) && path == "/mobile/login" &&
        (port == -1 || port == 443)
