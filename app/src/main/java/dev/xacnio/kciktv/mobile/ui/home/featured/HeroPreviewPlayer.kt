package dev.xacnio.kciktv.mobile.ui.home.featured

import android.content.Context
import android.graphics.SurfaceTexture
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.net.toUri
import com.amazonaws.ivs.player.Cue
import com.amazonaws.ivs.player.Player
import com.amazonaws.ivs.player.PlayerException
import com.amazonaws.ivs.player.Quality
import java.nio.ByteBuffer

class HeroPreviewPlayer(private val context: Context) {

    private val TAG = "HeroPreviewPlayer"
    private val mainHandler = Handler(Looper.getMainLooper())

    // Always VISIBLE so its hardware layer stays alive (GONE breaks surface creation).
    // Use alpha to hide/show video content over the thumbnail.
    val textureView: TextureView = TextureView(context).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        visibility = View.VISIBLE
        alpha = 0f
    }

    private var player1: Player? = null
    private var qualityCapApplied = false

    private var currentUrl: String? = null
    private var currentContainer: FrameLayout? = null
    private var currentSurface: Surface? = null

    var isMuted: Boolean = true
        set(value) {
            field = value
            player1?.isMuted = value
        }

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
            currentSurface?.release()
            currentSurface = Surface(st)
            player1?.setSurface(currentSurface)
            // Player may have reached PLAYING before the surface was ready
            if (player1?.state == Player.State.PLAYING) {
                textureView.alpha = 1f
            }
        }
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
            player1?.setSurface(null)
            currentSurface?.release()
            currentSurface = null
            return true
        }
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
    }

    private val player1Listener = object : Player.Listener() {
        override fun onStateChanged(state: Player.State) {
            mainHandler.post {
                val p = player1 ?: return@post
                if (!qualityCapApplied && (state == Player.State.READY || state == Player.State.PLAYING)) {
                    applyPreviewQualityCap(p)
                }
                if (state == Player.State.PLAYING) {
                    textureView.alpha = 1f
                }
            }
        }
        override fun onError(error: PlayerException) {
            Log.w(TAG, "player1 error: ${error.errorMessage}")
            mainHandler.post { showThumbnailFallback() }
        }
        override fun onCue(cue: Cue) = Unit
        override fun onDurationChanged(duration: Long) = Unit
        override fun onMetadata(type: String, data: ByteBuffer) = Unit
        override fun onQualityChanged(quality: Quality) {
            mainHandler.post {
                val p = player1 ?: return@post
                if (!qualityCapApplied || minOf(quality.width, quality.height) > MAX_PREVIEW_QUALITY_HEIGHT) {
                    applyPreviewQualityCap(p)
                }
            }
        }
        override fun onRebuffering() = Unit
        override fun onSeekCompleted(position: Long) = Unit
        override fun onVideoSizeChanged(width: Int, height: Int) = Unit
    }

    init {
        textureView.surfaceTextureListener = surfaceListener
    }

    private fun ensurePlayer(): Player {
        player1?.let { return it }
        return Player.Factory.create(context).apply {
            isMuted = this@HeroPreviewPlayer.isMuted
            setRebufferToLive(true)
            addListener(player1Listener)
            currentSurface?.let { setSurface(it) }
            player1 = this
        }
    }

    private fun applyPreviewQualityCap(player: Player) {
        val qualities = player.qualities ?: return
        if (qualities.isEmpty()) return
        val target = qualities
            .filter { minOf(it.width, it.height) <= MAX_PREVIEW_QUALITY_HEIGHT }
            .maxByOrNull { it.height }
            ?: qualities.minByOrNull { it.height }
            ?: return
        try {
            player.setAutoMaxQuality(target)
            qualityCapApplied = true
        } catch (e: Exception) {
            Log.w(TAG, "setAutoMaxQuality failed: ${e.message}")
        }
    }

    fun attachTo(container: FrameLayout) {
        if (textureView.parent != null) {
            (textureView.parent as? ViewGroup)?.removeView(textureView)
        }
        container.visibility = View.VISIBLE  // Container starts GONE in XML; must be visible for surface creation
        container.addView(textureView)
        currentContainer = container
        if (textureView.isAvailable) {
            if (currentSurface == null) {
                currentSurface = Surface(textureView.surfaceTexture)
            }
            player1?.setSurface(currentSurface)
        }
    }

    fun detach() {
        pause()
        if (textureView.parent != null) {
            (textureView.parent as? ViewGroup)?.removeView(textureView)
        }
        currentContainer = null
    }

    @Suppress("UNUSED_PARAMETER")
    fun preloadNext(url: String?) {
        // Intentionally a no-op: never run a second concurrent live hardware decoder
        // alongside the active preview stream (causes OMX/RAM exhaustion on TV boxes & phones).
    }

    fun activateOrLoad(url: String?) {
        loadAndPlay(url)
    }

    fun loadAndPlay(url: String?) {
        if (url.isNullOrEmpty()) {
            showThumbnailFallback()
            return
        }
        if (!isWifi()) {
            showThumbnailFallback()
            registerWifiCallback()
            return
        }
        val wasReleased = player1 == null
        val player = ensurePlayer()
        if (!wasReleased && url == currentUrl) {
            try { player.play() } catch (e: Exception) {}
            return
        }
        textureView.alpha = 0f  // Hide previous frame while new channel loads
        currentUrl = url
        qualityCapApplied = false
        try {
            player.load(url.toUri())
            player.play()
        } catch (e: Exception) {
            Log.w(TAG, "loadAndPlay error: ${e.message}")
            showThumbnailFallback()
        }
    }

    fun pause() {
        try { player1?.pause() } catch (e: Exception) {}
    }

    fun resume() {
        val url = currentUrl ?: return
        if (isWifi()) {
            if (player1 == null) {
                loadAndPlay(url)
            } else {
                try { player1?.play() } catch (e: Exception) {}
            }
        }
    }

    fun reset() {
        currentUrl = null
        qualityCapApplied = false
        try { player1?.pause() } catch (e: Exception) {}
        showThumbnailFallback()
    }

    /**
     * Releases the underlying IVS [Player] instance (and its native decoder memory) while
     * preserving [currentUrl] and [textureView]/[currentSurface] so [ensurePlayer] can recreate
     * playback cleanly when Home becomes active again.
     */
    fun releasePlayerOnly() {
        unregisterWifiCallback()
        mainHandler.removeCallbacksAndMessages(null)
        try {
            player1?.removeListener(player1Listener)
            player1?.pause()
            player1?.setSurface(null)
            player1?.release()
        } catch (e: Exception) {}
        player1 = null
        qualityCapApplied = false
        showThumbnailFallback()
    }

    fun release() {
        unregisterWifiCallback()
        mainHandler.removeCallbacksAndMessages(null)
        try {
            player1?.removeListener(player1Listener)
            player1?.setSurface(null)
            player1?.release()
        } catch (e: Exception) {}
        player1 = null
        qualityCapApplied = false
        if (textureView.parent != null) {
            (textureView.parent as? ViewGroup)?.removeView(textureView)
        }
        currentSurface?.release()
        currentSurface = null
        currentContainer = null
    }

    companion object {
        private const val MAX_PREVIEW_QUALITY_HEIGHT = 480
    }

    fun isWifi(): Boolean {
        val caps = connectivityManager.getNetworkCapabilities(
            connectivityManager.activeNetwork
        ) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun showThumbnailFallback() {
        textureView.alpha = 0f
    }

    private fun registerWifiCallback() {
        if (networkCallback != null) return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    val url = currentUrl
                    if (url != null && currentContainer != null) {
                        loadAndPlay(url)
                    }
                    unregisterWifiCallback()
                }
            }
        }
        try {
            connectivityManager.registerNetworkCallback(req, networkCallback!!)
        } catch (e: Exception) {
            Log.w(TAG, "registerWifiCallback failed: ${e.message}")
            networkCallback = null
        }
    }

    private fun unregisterWifiCallback() {
        networkCallback?.let {
            try { connectivityManager.unregisterNetworkCallback(it) } catch (e: Exception) {}
            networkCallback = null
        }
    }
}
