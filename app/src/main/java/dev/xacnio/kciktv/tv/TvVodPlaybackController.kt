/**
 * File: TvVodPlaybackController.kt
 *
 * Description: Self-contained TV VOD playback state and D-pad transport overlay controller.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.tv

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.amazonaws.ivs.player.Player
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.databinding.LayoutTvVodControlsBinding
import dev.xacnio.kciktv.shared.data.model.ChannelItem
import dev.xacnio.kciktv.shared.data.model.ListChannelVideo
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine
import java.util.Locale
import kotlin.math.roundToInt

class TvVodPlaybackController(
    private val activity: FragmentActivity,
    private val binding: LayoutTvVodControlsBinding,
    private val prefs: AppPreferences,
    private val playerProvider: () -> Player?,
    private val accentColorProvider: () -> Int,
    private val onRequestQuality: () -> Unit,
    private val onToggleChat: () -> Unit,
    private val onBackToChannel: () -> Unit,
    private val onSeeked: (Long) -> Unit,
    private val onScrubbingChanged: (Boolean) -> Unit = {}
) {

    var isActive: Boolean = false
        private set

    val isControlsVisible: Boolean
        get() = binding.tvVodControlsOverlay.visibility == View.VISIBLE

    var currentVideo: ListChannelVideo? = null
        private set

    var currentChannel: ChannelItem? = null
        private set

    var isPaused: Boolean = false
        private set
    private var isUserSeeking: Boolean = false
    private var currentSpeedIndex: Int = DEFAULT_SPEED_INDEX
    private var lastSaveElapsedMs: Long = 0L

    private val mainHandler = Handler(Looper.getMainLooper())

    private val autoHideRunnable = Runnable {
        if (isActive && !isPaused && !isUserSeeking) {
            hideControls()
        }
    }

    private val progressTickerRunnable = object : Runnable {
        override fun run() {
            if (!isActive) return
            onProgressTick()
            mainHandler.postDelayed(this, PROGRESS_TICK_MS)
        }
    }

    private val transportButtons: List<View>
        get() = listOf(
            binding.btnTvVodRewind,
            binding.btnTvVodPlayPause,
            binding.btnTvVodForward,
            binding.btnTvVodSpeed,
            binding.btnTvVodQuality,
            binding.btnTvVodChat,
            binding.btnTvVodChannel
        )

    init {
        binding.tvVodSeekBar.max = SEEKBAR_MAX
        binding.tvVodSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || !isActive) return
                val duration = effectiveDurationMs(playerProvider())
                if (duration > 0L) {
                    val targetMs = ((progress.toDouble() / SEEKBAR_MAX.toDouble()) * duration).toLong()
                    binding.tvVodCurrentTime.text = formatTimeMs(targetMs)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                if (!isActive) return
                isUserSeeking = true
                onScrubbingChanged(true)
                cancelAutoHideTimer()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (!isActive) return
                isUserSeeking = false
                onScrubbingChanged(false)
                val player = playerProvider()
                val duration = effectiveDurationMs(player)
                if (player != null && duration > 0L && seekBar != null) {
                    val targetMs = ((seekBar.progress.toDouble() / SEEKBAR_MAX.toDouble()) * duration)
                        .toLong()
                        .coerceIn(0L, duration)
                    try {
                        player.seekTo(targetMs)
                    } catch (_: Exception) {
                    }
                    onSeeked(targetMs)
                    updateTimeViews(targetMs, duration)
                }
                if (!isPaused) {
                    resetAutoHideTimer()
                }
            }
        })

        binding.btnTvVodRewind.setOnClickListener {
            seekBy(-SEEK_STEP_MS)
        }
        binding.btnTvVodPlayPause.setOnClickListener {
            togglePlayPause()
        }
        binding.btnTvVodForward.setOnClickListener {
            seekBy(SEEK_STEP_MS)
        }
        binding.btnTvVodSpeed.setOnClickListener {
            cycleSpeed()
        }
        binding.btnTvVodQuality.setOnClickListener {
            resetAutoHideTimer()
            onRequestQuality()
        }
        binding.btnTvVodChat.setOnClickListener {
            resetAutoHideTimer()
            onToggleChat()
        }
        binding.btnTvVodChannel.setOnClickListener {
            onBackToChannel()
        }

        val focusResetListener = View.OnFocusChangeListener { _, hasFocus ->
            if (hasFocus && isControlsVisible && !isPaused) {
                resetAutoHideTimer()
            }
        }
        binding.tvVodSeekBar.onFocusChangeListener = focusResetListener
        transportButtons.forEach { it.onFocusChangeListener = focusResetListener }

        applyTheme()
    }

    fun startVod(video: ListChannelVideo, channel: ChannelItem): Long {
        mainHandler.removeCallbacks(progressTickerRunnable)
        cancelAutoHideTimer()

        isActive = true
        isPaused = false
        isUserSeeking = false
        currentVideo = video
        currentChannel = channel
        currentSpeedIndex = DEFAULT_SPEED_INDEX
        lastSaveElapsedMs = SystemClock.elapsedRealtime()

        binding.tvVodBadge.text = activity.getString(R.string.vod_title)
        binding.tvVodTitle.text = video.sessionTitle
            ?.takeIf { it.isNotBlank() }
            ?: activity.getString(R.string.untitled_video)
        binding.tvVodChannelName.text = channel.username.ifBlank { channel.slug }
        binding.btnTvVodSpeed.text = formatSpeedLabel(SPEED_STEPS[currentSpeedIndex])
        updatePlayPauseLabel()

        val videoKey = videoKeyFor(video)
        val saved = prefs.getVodProgress(videoKey)
        val knownDuration = (video.duration ?: 0L).takeIf { it > 0L } ?: (saved?.duration ?: 0L)
        val resumePositionMs = if (saved != null && saved.watchedDuration > 0L) {
            if (knownDuration > 0L && knownDuration - saved.watchedDuration <= RESUME_END_MARGIN_MS) {
                0L
            } else {
                saved.watchedDuration
            }
        } else {
            0L
        }

        updateTimeViews(resumePositionMs, knownDuration)
        applyTheme()
        showControls(focusSeekBar = false)

        mainHandler.postDelayed(progressTickerRunnable, PROGRESS_TICK_MS)
        return resumePositionMs
    }

    fun saveProgress() {
        if (isActive) {
            persistWatchProgress()
        }
    }

    fun stopVod() {
        if (isActive) {
            persistWatchProgress()
        }
        mainHandler.removeCallbacks(progressTickerRunnable)
        cancelAutoHideTimer()
        binding.tvVodControlsOverlay.visibility = View.GONE

        isActive = false
        isPaused = false
        isUserSeeking = false
        currentVideo = null
        currentChannel = null
        currentSpeedIndex = DEFAULT_SPEED_INDEX
        onScrubbingChanged(false)
    }

    fun onVodEnded() {
        if (!isActive) return
        currentVideo?.let { prefs.removeVodProgress(videoKeyFor(it)) }
        isPaused = true
        updatePlayPauseLabel()

        val duration = effectiveDurationMs(playerProvider())
        if (duration > 0L) {
            updateTimeViews(duration, duration)
        } else {
            binding.tvVodSeekBar.progress = SEEKBAR_MAX
        }

        cancelAutoHideTimer()
        showControls(focusSeekBar = false)
        Toast.makeText(activity, activity.getString(R.string.tv_vod_ended), Toast.LENGTH_SHORT).show()
    }

    fun showControls(focusSeekBar: Boolean = false) {
        if (!isActive) return
        syncFromPlayer()
        binding.tvVodControlsOverlay.visibility = View.VISIBLE

        val targetFocus = if (focusSeekBar) binding.tvVodSeekBar else binding.btnTvVodPlayPause
        targetFocus.post {
            if (isActive && isControlsVisible) {
                targetFocus.requestFocus()
            }
        }

        if (isPaused) {
            cancelAutoHideTimer()
        } else {
            resetAutoHideTimer()
        }
    }

    fun hideControls() {
        cancelAutoHideTimer()
        binding.tvVodControlsOverlay.visibility = View.GONE
    }

    fun togglePlayPause() {
        if (!isActive) return
        val player = playerProvider() ?: return
        val currentlyPlaying = player.state == Player.State.PLAYING ||
            (player.state == Player.State.BUFFERING && !isPaused)

        if (currentlyPlaying) {
            try {
                player.pause()
            } catch (_: Exception) {
            }
            isPaused = true
            persistWatchProgress()
            updatePlayPauseLabel()
            cancelAutoHideTimer()
        } else {
            if (player.state == Player.State.ENDED) {
                try {
                    player.seekTo(0L)
                } catch (_: Exception) {
                }
                onSeeked(0L)
                updateTimeViews(0L, effectiveDurationMs(player))
            }
            try {
                player.play()
            } catch (_: Exception) {
            }
            isPaused = false
            updatePlayPauseLabel()
            if (isControlsVisible) {
                resetAutoHideTimer()
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        if (!isActive) return
        val player = playerProvider() ?: return
        val duration = effectiveDurationMs(player)
        val currentPos = player.position.coerceAtLeast(0L)
        val targetMs = if (duration > 0L) {
            (currentPos + deltaMs).coerceIn(0L, duration)
        } else {
            (currentPos + deltaMs).coerceAtLeast(0L)
        }

        try {
            player.seekTo(targetMs)
        } catch (_: Exception) {
        }
        onSeeked(targetMs)
        updateTimeViews(targetMs, duration)
        if (isControlsVisible && !isPaused) {
            resetAutoHideTimer()
        }
    }

    fun cycleSpeed() {
        if (!isActive) return
        currentSpeedIndex = (currentSpeedIndex + 1) % SPEED_STEPS.size
        val speed = SPEED_STEPS[currentSpeedIndex]
        try {
            playerProvider()?.playbackRate = speed
        } catch (_: Exception) {
        }
        binding.btnTvVodSpeed.text = formatSpeedLabel(speed)
        if (isControlsVisible && !isPaused) {
            resetAutoHideTimer()
        }
    }

    fun handleKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isActive) return false

        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_SPACE -> {
                togglePlayPause()
                if (!isControlsVisible) {
                    showControls(focusSeekBar = false)
                }
                return true
            }

            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                val player = playerProvider()
                if (isPaused || player?.state != Player.State.PLAYING) {
                    togglePlayPause()
                }
                if (!isControlsVisible) {
                    showControls(focusSeekBar = false)
                }
                return true
            }

            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                val player = playerProvider()
                if (!isPaused && player?.state == Player.State.PLAYING) {
                    togglePlayPause()
                }
                if (!isControlsVisible) {
                    showControls(focusSeekBar = false)
                }
                return true
            }

            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                seekBy(-SEEK_STEP_MS)
                if (!isControlsVisible) {
                    showControls(focusSeekBar = true)
                } else if (!isPaused) {
                    resetAutoHideTimer()
                }
                return true
            }

            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                seekBy(SEEK_STEP_MS)
                if (!isControlsVisible) {
                    showControls(focusSeekBar = true)
                } else if (!isPaused) {
                    resetAutoHideTimer()
                }
                return true
            }
        }

        if (isControlsVisible) {
            if (!isPaused) {
                resetAutoHideTimer()
            }
            if (binding.tvVodSeekBar.hasFocus()) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-SEEK_STEP_MS)
                        return true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(SEEK_STEP_MS)
                        return true
                    }
                }
            }
            return false
        }

        // Controls are hidden
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                seekBy(-SEEK_STEP_MS)
                showControls(focusSeekBar = true)
                true
            }

            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                seekBy(SEEK_STEP_MS)
                showControls(focusSeekBar = true)
                true
            }

            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                showControls(focusSeekBar = false)
                true
            }

            else -> false
        }
    }

    fun applyTheme() {
        val palette = ThemeEngine.resolve(activity, prefs)
        val accent = accentColorProvider()
        val density = activity.resources.displayMetrics.density

        binding.tvVodBadge.background = ThemeEngine.makeRoundedBg(accent, 6f, density)
        binding.tvVodBadge.setTextColor(palette.onAccent)

        binding.tvVodSeekBar.progressTintList = ColorStateList.valueOf(accent)
        binding.tvVodSeekBar.thumbTintList = ColorStateList.valueOf(accent)
        binding.tvVodSeekBar.progressBackgroundTintList =
            ColorStateList.valueOf(Color.parseColor("#4DFFFFFF"))

        transportButtons.forEach { button ->
            button.background = makeTvControlButtonDrawable(accent, 10f, density)
        }
    }

    private fun onProgressTick() {
        val player = playerProvider() ?: return
        val duration = effectiveDurationMs(player)
        val position = player.position.coerceAtLeast(0L)

        // Keep Play/Pause label aligned with actual playback state
        if (player.state == Player.State.PLAYING && isPaused) {
            isPaused = false
            updatePlayPauseLabel()
        } else if (player.state == Player.State.ENDED && !isPaused) {
            isPaused = true
            updatePlayPauseLabel()
        }

        if (!isUserSeeking) {
            updateTimeViews(position, duration)
        }

        if (duration > 0L && position > 0L) {
            val now = SystemClock.elapsedRealtime()
            if (duration - position < COMPLETION_MARGIN_MS) {
                currentVideo?.let { prefs.removeVodProgress(videoKeyFor(it)) }
                lastSaveElapsedMs = now + 60_000L
            } else if (now - lastSaveElapsedMs >= SAVE_INTERVAL_MS) {
                persistWatchProgress()
                lastSaveElapsedMs = now
            }
        }
    }

    private fun syncFromPlayer() {
        val player = playerProvider()
        val duration = effectiveDurationMs(player)
        val position = player?.position?.coerceAtLeast(0L) ?: 0L
        if (!isUserSeeking) {
            updateTimeViews(position, duration)
        }
        updatePlayPauseLabel()
    }

    private fun persistWatchProgress() {
        val video = currentVideo ?: return
        val channel = currentChannel ?: return
        val player = playerProvider() ?: return

        val duration = effectiveDurationMs(player)
        val position = player.position.coerceAtLeast(0L)
        if (duration <= 0L || position <= 0L) return

        val videoKey = videoKeyFor(video)
        if (duration - position < COMPLETION_MARGIN_MS) {
            prefs.removeVodProgress(videoKey)
            return
        }

        val state = AppPreferences.VodWatchState(
            videoId = videoKey,
            videoTitle = video.sessionTitle ?: activity.getString(R.string.vod_title),
            thumbnailUrl = video.thumbnail?.src,
            duration = duration,
            watchedDuration = position,
            sourceUrl = video.source,
            channelName = channel.username,
            channelSlug = channel.slug,
            profilePic = channel.getEffectiveProfilePicUrl(),
            categoryName = video.categories?.firstOrNull()?.name,
            categorySlug = video.categories?.firstOrNull()?.slug,
            channelId = channel.id
        )
        prefs.saveVodProgress(state)
    }

    private fun updateTimeViews(positionMs: Long, durationMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        binding.tvVodCurrentTime.text = formatTimeMs(safePos)
        binding.tvVodDuration.text = formatTimeMs(safeDur)
        binding.tvVodSeekBar.progress = if (safeDur > 0L) {
            ((safePos.toDouble() / safeDur.toDouble()) * SEEKBAR_MAX.toDouble())
                .roundToInt()
                .coerceIn(0, SEEKBAR_MAX)
        } else {
            0
        }
    }

    private fun updatePlayPauseLabel() {
        binding.btnTvVodPlayPause.text = activity.getString(
            if (isPaused) R.string.tv_play else R.string.tv_pause
        )
    }

    private fun effectiveDurationMs(player: Player?): Long {
        val playerDuration = player?.duration ?: 0L
        if (playerDuration > 0L) return playerDuration
        return (currentVideo?.duration ?: 0L).coerceAtLeast(0L)
    }

    private fun videoKeyFor(video: ListChannelVideo): String {
        return video.uuid ?: video.id.toString()
    }

    private fun resetAutoHideTimer() {
        cancelAutoHideTimer()
        mainHandler.postDelayed(autoHideRunnable, AUTO_HIDE_DELAY_MS)
    }

    private fun cancelAutoHideTimer() {
        mainHandler.removeCallbacks(autoHideRunnable)
    }

    private fun makeTvControlButtonDrawable(
        accentColor: Int,
        cornerRadiusDp: Float,
        density: Float
    ): StateListDrawable {
        val focusedFill = (accentColor and 0x00FFFFFF) or 0x4D000000 // 30% accent fill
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

    companion object {
        private val SPEED_STEPS = floatArrayOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        private const val DEFAULT_SPEED_INDEX = 2 // 1.0f
        private const val SEEK_STEP_MS = 15_000L
        private const val AUTO_HIDE_DELAY_MS = 5_000L
        private const val PROGRESS_TICK_MS = 1_000L
        private const val SAVE_INTERVAL_MS = 5_000L
        private const val RESUME_END_MARGIN_MS = 30_000L
        private const val COMPLETION_MARGIN_MS = 10_000L
        private const val SEEKBAR_MAX = 1000

        internal fun formatSpeedLabel(speed: Float): String {
            return if (speed % 1f == 0f) {
                "${speed.toInt()}x"
            } else {
                "${speed}x"
            }
        }

        internal fun formatTimeMs(ms: Long): String {
            val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
