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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.appcompat.app.AlertDialog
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
    private val onScrubbingChanged: (Boolean) -> Unit = {},
    private val onReturnToLive: () -> Unit = {}
) {

    enum class PlaybackMode { VOD, LIVE_DVR }

    var isActive: Boolean = false
        private set

    var playbackMode: PlaybackMode = PlaybackMode.VOD
        private set

    val isLiveDvr: Boolean
        get() = isActive && playbackMode == PlaybackMode.LIVE_DVR

    val isControlsVisible: Boolean
        get() = binding.tvVodControlsOverlay.visibility == View.VISIBLE

    var currentVideo: ListChannelVideo? = null
        private set

    var currentChannel: ChannelItem? = null
        private set

    var isPaused: Boolean = false
        private set
    private var liveDvrStartTimeMs: Long? = null
    private var liveDvrEnteredElapsedMs: Long = 0L
    private var isUserSeeking: Boolean = false
    private var isDpadScrubbing: Boolean = false
    private var dpadScrubTargetMs: Long? = null
    private var pendingAppliedSeekTargetMs: Long? = null
    private var pendingAppliedSeekUntilElapsedMs: Long = 0L
    private var jumpToTimeDialog: AlertDialog? = null
    private var currentSpeedIndex: Int = DEFAULT_SPEED_INDEX
    private var lastSaveElapsedMs: Long = 0L

    private val mainHandler = Handler(Looper.getMainLooper())

    private val dpadSeekCommitRunnable = Runnable {
        commitDpadScrubSeek()
    }

    private val autoHideRunnable = Runnable {
        if (isActive && !isPaused && !isUserSeeking && !isDpadScrubbing && jumpToTimeDialog == null) {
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
            binding.btnTvVodJumpToTime,
            binding.btnTvVodSpeed,
            binding.btnTvVodQuality,
            binding.btnTvVodChat,
            binding.btnTvVodChannel
        )

    init {
        binding.tvVodSeekBar.max = SEEKBAR_MAX
        // Intercept D-pad Left/Right BEFORE AbsSeekBar.onKeyDown() consumes them.
        // AbsSeekBar updates progress on key presses without calling onStopTrackingTouch(),
        // which previously prevented player.seekTo() from ever running on TV remotes.
        binding.tvVodSeekBar.setOnKeyListener { _, keyCode, event ->
            if (!isActive || !isControlsVisible) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    when (event?.action) {
                        KeyEvent.ACTION_DOWN -> {
                            val direction = if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                            onDpadScrubStep(direction, event.repeatCount)
                            true
                        }
                        KeyEvent.ACTION_UP -> {
                            if (isDpadScrubbing) {
                                commitDpadScrubSeek()
                            }
                            true
                        }
                        else -> true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (event?.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        if (isDpadScrubbing) {
                            commitDpadScrubSeek()
                        } else {
                            togglePlayPause()
                        }
                        true
                    } else {
                        event?.action == KeyEvent.ACTION_UP
                    }
                }
                else -> false
            }
        }
        binding.tvVodSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || !isActive) return
                val duration = effectiveDurationMs(playerProvider())
                if (duration > 0L) {
                    val targetMs = ((progress.toDouble() / SEEKBAR_MAX.toDouble()) * duration)
                        .toLong()
                        .coerceIn(0L, duration)
                    binding.tvVodCurrentTime.text = formatTimeMs(targetMs)
                    // Fallback for accessibility / non-touch user input that never calls onStopTrackingTouch
                    if (!isUserSeeking && !isDpadScrubbing) {
                        isDpadScrubbing = true
                        dpadScrubTargetMs = targetMs
                        onScrubbingChanged(true)
                        cancelAutoHideTimer()
                        mainHandler.removeCallbacks(dpadSeekCommitRunnable)
                        mainHandler.postDelayed(dpadSeekCommitRunnable, DPAD_SEEK_COMMIT_DELAY_MS)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                if (!isActive) return
                cancelPendingDpadScrub(notifyEnd = false)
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
                    applySeekToPlayer(player, targetMs, duration)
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
        binding.btnTvVodJumpToTime.setOnClickListener {
            showJumpToTimeDialog()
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
            if (playbackMode == PlaybackMode.LIVE_DVR) {
                onReturnToLive()
            } else {
                onBackToChannel()
            }
        }

        val focusResetListener = View.OnFocusChangeListener { view, hasFocus ->
            if (view === binding.tvVodSeekBar && !hasFocus && isDpadScrubbing) {
                commitDpadScrubSeek()
            }
            if (hasFocus && isControlsVisible && !isPaused && !isDpadScrubbing) {
                resetAutoHideTimer()
            }
        }
        binding.tvVodSeekBar.onFocusChangeListener = focusResetListener
        transportButtons.forEach { it.onFocusChangeListener = focusResetListener }

        applyTheme()
    }

    fun startVod(video: ListChannelVideo, channel: ChannelItem): Long {
        mainHandler.removeCallbacks(progressTickerRunnable)
        dismissJumpToTimeDialog()
        cancelPendingDpadScrub(notifyEnd = false)
        pendingAppliedSeekTargetMs = null
        pendingAppliedSeekUntilElapsedMs = 0L
        cancelAutoHideTimer()

        isActive = true
        playbackMode = PlaybackMode.VOD
        liveDvrStartTimeMs = null
        liveDvrEnteredElapsedMs = 0L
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
        binding.btnTvVodChannel.text = activity.getString(R.string.tv_vod_back_to_channel)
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

    fun startLiveDvr(
        channel: ChannelItem,
        streamStartTimeMs: Long?,
        initialPositionMs: Long = 0L,
        knownDurationMs: Long = 0L
    ) {
        mainHandler.removeCallbacks(progressTickerRunnable)
        dismissJumpToTimeDialog()
        cancelPendingDpadScrub(notifyEnd = false)
        pendingAppliedSeekTargetMs = initialPositionMs.takeIf { it > 0L }
        pendingAppliedSeekUntilElapsedMs = if (initialPositionMs > 0L) {
            SystemClock.elapsedRealtime() + SEEK_HOLD_MS
        } else {
            0L
        }
        cancelAutoHideTimer()

        isActive = true
        playbackMode = PlaybackMode.LIVE_DVR
        liveDvrStartTimeMs = streamStartTimeMs
        liveDvrEnteredElapsedMs = SystemClock.elapsedRealtime()
        isPaused = false
        isUserSeeking = false
        currentVideo = null
        currentChannel = channel
        currentSpeedIndex = DEFAULT_SPEED_INDEX
        lastSaveElapsedMs = liveDvrEnteredElapsedMs

        binding.tvVodBadge.text = TvVodScrubPolicy.formatDvrBadgeText(
            badgeLabel = activity.getString(R.string.tv_dvr_badge),
            positionMs = initialPositionMs,
            durationMs = knownDurationMs
        )
        binding.tvVodTitle.text = channel.title
            ?.takeIf { it.isNotBlank() }
            ?: channel.username.ifBlank { channel.slug }
        binding.tvVodChannelName.text = channel.username.ifBlank { channel.slug }
        binding.btnTvVodSpeed.text = formatSpeedLabel(SPEED_STEPS[currentSpeedIndex])
        binding.btnTvVodChannel.text = activity.getString(R.string.tv_dvr_return_to_live)
        updatePlayPauseLabel()

        updateTimeViews(initialPositionMs, knownDurationMs)
        applyTheme()
        showControls(focusSeekBar = true)

        mainHandler.postDelayed(progressTickerRunnable, PROGRESS_TICK_MS)
    }

    fun onExternalSeekApplied(targetMs: Long, durationMs: Long) {
        if (!isActive) return
        val clampedTarget = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        pendingAppliedSeekTargetMs = clampedTarget
        pendingAppliedSeekUntilElapsedMs = SystemClock.elapsedRealtime() + SEEK_HOLD_MS
        updateTimeViews(clampedTarget, durationMs)
    }

    fun saveProgress() {
        if (isActive && playbackMode == PlaybackMode.VOD) {
            persistWatchProgress()
        }
    }

    fun stopVod() {
        if (isActive && playbackMode == PlaybackMode.VOD) {
            persistWatchProgress()
        }
        mainHandler.removeCallbacks(progressTickerRunnable)
        dismissJumpToTimeDialog()
        cancelPendingDpadScrub(notifyEnd = false)
        pendingAppliedSeekTargetMs = null
        pendingAppliedSeekUntilElapsedMs = 0L
        cancelAutoHideTimer()
        binding.tvVodControlsOverlay.visibility = View.GONE

        isActive = false
        playbackMode = PlaybackMode.VOD
        liveDvrStartTimeMs = null
        liveDvrEnteredElapsedMs = 0L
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
        AppToast.makeText(activity, activity.getString(R.string.tv_vod_ended), Toast.LENGTH_SHORT).show()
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
        if (isDpadScrubbing) {
            commitDpadScrubSeek()
        }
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
        cancelPendingDpadScrub(notifyEnd = true)
        val duration = effectiveDurationMs(player)
        val currentPos = resolveCurrentBasePositionMs(player)
        val targetMs = TvVodScrubPolicy.computeNextPositionMs(currentPos, deltaMs, duration)

        applySeekToPlayer(player, targetMs, duration)
        if (isControlsVisible && !isPaused) {
            resetAutoHideTimer()
        }
    }

    private fun onDpadScrubStep(direction: Int, repeatCount: Int) {
        if (!isActive) return
        val player = playerProvider() ?: return
        val duration = effectiveDurationMs(player)
        val stepMs = TvVodScrubPolicy.computeStepMs(repeatCount, duration)
        val basePos = dpadScrubTargetMs ?: resolveCurrentBasePositionMs(player)
        val targetMs = TvVodScrubPolicy.computeNextPositionMs(basePos, direction * stepMs, duration)

        if (!isDpadScrubbing) {
            isDpadScrubbing = true
            onScrubbingChanged(true)
        }
        dpadScrubTargetMs = targetMs
        cancelAutoHideTimer()
        updateTimeViews(targetMs, duration)

        mainHandler.removeCallbacks(dpadSeekCommitRunnable)
        mainHandler.postDelayed(dpadSeekCommitRunnable, DPAD_SEEK_COMMIT_DELAY_MS)
    }

    private fun commitDpadScrubSeek() {
        mainHandler.removeCallbacks(dpadSeekCommitRunnable)
        if (!isDpadScrubbing) return
        val targetMs = dpadScrubTargetMs
        isDpadScrubbing = false
        dpadScrubTargetMs = null
        onScrubbingChanged(false)

        if (isActive && targetMs != null) {
            val player = playerProvider()
            if (player != null) {
                val duration = effectiveDurationMs(player)
                applySeekToPlayer(player, targetMs, duration)
            }
        }
        if (isActive && isControlsVisible && !isPaused) {
            resetAutoHideTimer()
        }
    }

    private fun cancelPendingDpadScrub(notifyEnd: Boolean) {
        mainHandler.removeCallbacks(dpadSeekCommitRunnable)
        val wasScrubbing = isDpadScrubbing
        isDpadScrubbing = false
        dpadScrubTargetMs = null
        if (notifyEnd && wasScrubbing) {
            onScrubbingChanged(false)
        }
    }

    private fun resolveCurrentBasePositionMs(player: Player): Long {
        val held = pendingAppliedSeekTargetMs
        if (held != null && SystemClock.elapsedRealtime() <= pendingAppliedSeekUntilElapsedMs) {
            return held
        }
        return player.position.coerceAtLeast(0L)
    }

    private fun applySeekToPlayer(player: Player, targetMs: Long, durationMs: Long) {
        val clampedTarget = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        pendingAppliedSeekTargetMs = clampedTarget
        pendingAppliedSeekUntilElapsedMs = SystemClock.elapsedRealtime() + SEEK_HOLD_MS
        try {
            player.seekTo(clampedTarget)
        } catch (_: Exception) {
        }
        onSeeked(clampedTarget)
        updateTimeViews(clampedTarget, durationMs)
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

    private fun dismissJumpToTimeDialog() {
        val dlg = jumpToTimeDialog
        jumpToTimeDialog = null
        if (dlg != null && dlg.isShowing) {
            try {
                dlg.dismiss()
            } catch (_: Exception) {
            }
        }
    }

    fun showJumpToTimeDialog() {
        if (!isActive || activity.isFinishing || activity.isDestroyed) return
        val player = playerProvider() ?: return
        dismissJumpToTimeDialog()
        cancelPendingDpadScrub(notifyEnd = true)
        cancelAutoHideTimer()

        val durationMs = effectiveDurationMs(player)
        val initialPosMs = resolveCurrentBasePositionMs(player)
        val (initH, initM, initS) = TvVodScrubPolicy.splitTimeMs(initialPosMs)
        val showHours = durationMs <= 0L || durationMs >= 3_600_000L
        val maxHours = if (durationMs > 0L) (durationMs / 3_600_000L).toInt() else 99

        var hours = initH.coerceIn(0, maxHours)
        var minutes = initM.coerceIn(0, 59)
        var seconds = initS.coerceIn(0, 59)

        val density = activity.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).roundToInt() }
        val palette = ThemeEngine.resolve(activity, prefs)
        val accent = accentColorProvider()
        val textPrimary = if (palette.isMaterialYou) palette.textPrimary else Color.WHITE
        val textSecondary = if (palette.isMaterialYou) palette.textSecondary else Color.parseColor("#B3FFFFFF")

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }

        val previewView = TextView(activity).apply {
            textSize = 15f
            typeface = Typeface.MONOSPACE
            setTextColor(accent)
            gravity = Gravity.CENTER
        }
        val hintView = TextView(activity).apply {
            text = activity.getString(R.string.tv_vod_jump_to_time_hint)
            textSize = 12f
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(14))
        }
        root.addView(previewView)
        root.addView(hintView)

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        lateinit var dialog: AlertDialog
        var hoursValueView: TextView? = null
        lateinit var minutesValueView: TextView
        lateinit var secondsValueView: TextView

        fun updateDisplays() {
            hoursValueView?.text = String.format(Locale.US, "%02d", hours)
            minutesValueView.text = String.format(Locale.US, "%02d", minutes)
            secondsValueView.text = String.format(Locale.US, "%02d", seconds)
            val targetMs = TvVodScrubPolicy.computeJumpToTimeMs(hours, minutes, seconds, durationMs)
            previewView.text = if (durationMs > 0L) {
                "${formatTimeMs(targetMs)} / ${formatTimeMs(durationMs)}"
            } else {
                formatTimeMs(targetMs)
            }
        }

        fun confirmJump() {
            val targetMs = TvVodScrubPolicy.computeJumpToTimeMs(hours, minutes, seconds, durationMs)
            val currentPlayer = playerProvider()
            dismissJumpToTimeDialog()
            if (isActive && currentPlayer != null) {
                applySeekToPlayer(currentPlayer, targetMs, effectiveDurationMs(currentPlayer))
            }
        }

        fun createColumn(
            labelRes: Int,
            onStep: (delta: Int) -> Unit
        ): Pair<LinearLayout, TextView> {
            val col = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), 0, dp(6), 0)
            }
            val label = TextView(activity).apply {
                text = activity.getString(labelRes)
                textSize = 11f
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(4))
            }
            val upBtn = TextView(activity).apply {
                text = "▲"
                textSize = 14f
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(4), dp(12), dp(4))
                isFocusable = false
                setOnClickListener {
                    onStep(1)
                    updateDisplays()
                }
            }
            val valueBox = TextView(activity).apply {
                textSize = 26f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(textPrimary)
                gravity = Gravity.CENTER
                minWidth = dp(68)
                minHeight = dp(52)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = makeTvControlButtonDrawable(accent, 10f, density)
                isFocusable = true
                isFocusableInTouchMode = false
                isClickable = true
                setOnClickListener { confirmJump() }
                setOnKeyListener { _, keyCode, event ->
                    if (event?.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                    val step = if (event.repeatCount >= 8) 5 else 1
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            onStep(step)
                            updateDisplays()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            onStep(-step)
                            updateDisplays()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (event.repeatCount == 0) {
                                confirmJump()
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
            val downBtn = TextView(activity).apply {
                text = "▼"
                textSize = 14f
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(4), dp(12), dp(4))
                isFocusable = false
                setOnClickListener {
                    onStep(-1)
                    updateDisplays()
                }
            }
            col.addView(label)
            col.addView(upBtn)
            col.addView(valueBox)
            col.addView(downBtn)
            return col to valueBox
        }

        fun createColon(): TextView = TextView(activity).apply {
            text = ":"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(18), dp(2), 0)
        }

        val focusOrder = mutableListOf<View>()
        if (showHours) {
            val (hCol, hBox) = createColumn(R.string.tv_vod_jump_hours) { delta ->
                hours = TvVodScrubPolicy.stepField(hours, delta, 0, maxHours, wrap = false)
            }
            hoursValueView = hBox
            focusOrder.add(hBox)
            row.addView(hCol)
            row.addView(createColon())
        }

        val (mCol, mBox) = createColumn(R.string.tv_vod_jump_minutes) { delta ->
            minutes = TvVodScrubPolicy.stepField(minutes, delta, 0, 59, wrap = true)
        }
        minutesValueView = mBox
        focusOrder.add(mBox)
        row.addView(mCol)
        row.addView(createColon())

        val (sCol, sBox) = createColumn(R.string.tv_vod_jump_seconds) { delta ->
            seconds = TvVodScrubPolicy.stepField(seconds, delta, 0, 59, wrap = true)
        }
        secondsValueView = sBox
        focusOrder.add(sBox)
        row.addView(sCol)

        val goBtn = TextView(activity).apply {
            text = activity.getString(R.string.tv_vod_jump_action)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textPrimary)
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = makeTvControlButtonDrawable(accent, 10f, density)
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(14)
                topMargin = dp(18)
            }
            setOnClickListener { confirmJump() }
        }
        focusOrder.add(goBtn)
        row.addView(goBtn)

        // Wire clean horizontal D-pad chain inside the dialog
        for (i in focusOrder.indices) {
            focusOrder[i].id = View.generateViewId()
        }
        for (i in focusOrder.indices) {
            val v = focusOrder[i]
            v.nextFocusLeftId = focusOrder[(i - 1).coerceAtLeast(0)].id
            v.nextFocusRightId = focusOrder[(i + 1).coerceAtMost(focusOrder.lastIndex)].id
            v.nextFocusUpId = v.id
            v.nextFocusDownId = v.id
        }

        root.addView(row)
        updateDisplays()

        dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.tv_vod_jump_to_time_title))
            .setView(root)
            .setNegativeButton(android.R.string.cancel) { d, _ -> d.dismiss() }
            .create()

        dialog.setOnDismissListener {
            if (jumpToTimeDialog === dialog) {
                jumpToTimeDialog = null
            }
            if (isActive && isControlsVisible) {
                binding.btnTvVodJumpToTime.post {
                    if (isActive && isControlsVisible) {
                        binding.btnTvVodJumpToTime.requestFocus()
                    }
                }
                if (!isPaused) {
                    resetAutoHideTimer()
                }
            }
        }

        jumpToTimeDialog = dialog
        dialog.show()
        ThemeEngine.styleAlertDialog(dialog, palette)
        val initialFocus = focusOrder.firstOrNull()
        initialFocus?.post { initialFocus.requestFocus() }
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
            if (!isPaused && !isDpadScrubbing) {
                resetAutoHideTimer()
            }
            if (binding.tvVodSeekBar.hasFocus()) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        onDpadScrubStep(-1, event?.repeatCount ?: 0)
                        return true
                    }

                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        onDpadScrubStep(1, event?.repeatCount ?: 0)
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
        binding.tvVodSeekBar.background = makeTvSeekBarFocusDrawable(accent, density)

        transportButtons.forEach { button ->
            button.background = makeTvControlButtonDrawable(accent, 10f, density)
        }
    }

    private fun onProgressTick() {
        val player = playerProvider() ?: return
        val duration = effectiveDurationMs(player)
        val rawPosition = player.position.coerceAtLeast(0L)
        val nowElapsed = SystemClock.elapsedRealtime()
        val position = resolveDisplayedPositionMs(rawPosition, nowElapsed)

        // Keep Play/Pause label aligned with actual playback state
        if (player.state == Player.State.PLAYING && isPaused) {
            isPaused = false
            updatePlayPauseLabel()
        } else if (player.state == Player.State.ENDED && !isPaused) {
            isPaused = true
            updatePlayPauseLabel()
        }

        if (!isUserSeeking && !isDpadScrubbing) {
            updateTimeViews(position, duration)
        }

        if (playbackMode == PlaybackMode.LIVE_DVR) {
            val hasHeldSeek = pendingAppliedSeekTargetMs != null &&
                nowElapsed <= pendingAppliedSeekUntilElapsedMs
            if (TvVodScrubPolicy.shouldAutoReturnToLiveFromDvr(
                    isLiveDvr = true,
                    isPaused = isPaused,
                    isScrubbing = isUserSeeking || isDpadScrubbing,
                    hasPendingSeek = hasHeldSeek,
                    durationMs = duration,
                    positionMs = rawPosition,
                    elapsedSinceStartMs = (nowElapsed - liveDvrEnteredElapsedMs).coerceAtLeast(0L)
                )
            ) {
                onReturnToLive()
            }
            return
        }

        if (duration > 0L && rawPosition > 0L) {
            if (duration - rawPosition < COMPLETION_MARGIN_MS) {
                currentVideo?.let { prefs.removeVodProgress(videoKeyFor(it)) }
                lastSaveElapsedMs = nowElapsed + 60_000L
            } else if (nowElapsed - lastSaveElapsedMs >= SAVE_INTERVAL_MS) {
                persistWatchProgress()
                lastSaveElapsedMs = nowElapsed
            }
        }
    }

    private fun resolveDisplayedPositionMs(rawPlayerPosMs: Long, nowElapsedMs: Long): Long {
        val held = pendingAppliedSeekTargetMs ?: return rawPlayerPosMs
        val converged = kotlin.math.abs(rawPlayerPosMs - held) <= SEEK_CONVERGE_TOLERANCE_MS
        if (converged || nowElapsedMs > pendingAppliedSeekUntilElapsedMs) {
            pendingAppliedSeekTargetMs = null
            pendingAppliedSeekUntilElapsedMs = 0L
            return rawPlayerPosMs
        }
        return held
    }

    private fun syncFromPlayer() {
        val player = playerProvider()
        val duration = effectiveDurationMs(player)
        val rawPos = player?.position?.coerceAtLeast(0L) ?: 0L
        val position = resolveDisplayedPositionMs(rawPos, SystemClock.elapsedRealtime())
        if (!isUserSeeking && !isDpadScrubbing) {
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
        if (playbackMode == PlaybackMode.LIVE_DVR) {
            binding.tvVodBadge.text = TvVodScrubPolicy.formatDvrBadgeText(
                badgeLabel = activity.getString(R.string.tv_dvr_badge),
                positionMs = safePos,
                durationMs = safeDur
            )
        }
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
        if (playbackMode == PlaybackMode.LIVE_DVR) {
            return liveDvrStartTimeMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L
        }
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

    private fun makeTvSeekBarFocusDrawable(
        accentColor: Int,
        density: Float
    ): StateListDrawable {
        val focusedFill = (accentColor and 0x00FFFFFF) or 0x26000000 // 15% accent fill
        val focused = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f * density
            setColor(focusedFill)
            setStroke((2f * density).roundToInt().coerceAtLeast(1), accentColor)
        }
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.TRANSPARENT)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), normal)
        }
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
        private const val DPAD_SEEK_COMMIT_DELAY_MS = 350L
        private const val SEEK_HOLD_MS = 1_800L
        private const val SEEK_CONVERGE_TOLERANCE_MS = 4_000L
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

internal object TvVodScrubPolicy {
    const val BASE_STEP_MS = 15_000L
    const val MEDIUM_STEP_MS = 30_000L
    const val FAST_STEP_MS = 60_000L
    const val TURBO_STEP_MS = 120_000L
    const val MIN_SHORT_VOD_STEP_MS = 5_000L

    fun computeStepMs(repeatCount: Int, durationMs: Long): Long {
        val rawStep = when {
            repeatCount >= 25 -> TURBO_STEP_MS
            repeatCount >= 13 -> FAST_STEP_MS
            repeatCount >= 5 -> MEDIUM_STEP_MS
            else -> BASE_STEP_MS
        }
        if (durationMs <= 0L) return rawStep
        val proportionalCap = (durationMs / 10L).coerceAtLeast(MIN_SHORT_VOD_STEP_MS)
        return minOf(rawStep, proportionalCap).coerceAtMost(durationMs)
    }

    fun computeNextPositionMs(currentMs: Long, deltaMs: Long, durationMs: Long): Long {
        val rawTarget = currentMs.coerceAtLeast(0L) + deltaMs
        return if (durationMs > 0L) {
            rawTarget.coerceIn(0L, durationMs)
        } else {
            rawTarget.coerceAtLeast(0L)
        }
    }

    fun splitTimeMs(ms: Long): Triple<Int, Int, Int> {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = (totalSeconds / 3600L).toInt()
        val minutes = ((totalSeconds % 3600L) / 60L).toInt()
        val seconds = (totalSeconds % 60L).toInt()
        return Triple(hours, minutes, seconds)
    }

    fun computeJumpToTimeMs(hours: Int, minutes: Int, seconds: Int, durationMs: Long): Long {
        val safeH = hours.coerceAtLeast(0).toLong()
        val safeM = minutes.coerceIn(0, 59).toLong()
        val safeS = seconds.coerceIn(0, 59).toLong()
        val rawMs = ((safeH * 3600L) + (safeM * 60L) + safeS) * 1000L
        return if (durationMs > 0L) {
            rawMs.coerceIn(0L, durationMs)
        } else {
            rawMs.coerceAtLeast(0L)
        }
    }

    fun stepField(value: Int, delta: Int, min: Int, max: Int, wrap: Boolean): Int {
        if (max <= min) return min
        val raw = value + delta
        if (!wrap) return raw.coerceIn(min, max)
        val range = (max - min) + 1
        val offset = ((raw - min) % range + range) % range
        return min + offset
    }

    const val DVR_AUTO_RETURN_EDGE_MS = 3_000L
    const val DVR_AUTO_RETURN_MIN_DURATION_MS = 30_000L
    const val DVR_AUTO_RETURN_GRACE_MS = 15_000L

    fun resolveInitialDvrSeekMs(
        durationMs: Long,
        rewindSeconds: Int,
        explicitTargetMs: Long?
    ): Long? {
        if (durationMs <= 0L) return null
        if (explicitTargetMs != null) {
            return explicitTargetMs.coerceIn(0L, durationMs)
        }
        if (rewindSeconds > 0) {
            return (durationMs - rewindSeconds * 1000L).coerceAtLeast(0L)
        }
        return null
    }

    fun shouldAutoReturnToLiveFromDvr(
        isLiveDvr: Boolean,
        isPaused: Boolean,
        isScrubbing: Boolean,
        hasPendingSeek: Boolean,
        durationMs: Long,
        positionMs: Long,
        elapsedSinceStartMs: Long
    ): Boolean {
        if (!isLiveDvr || isPaused || isScrubbing || hasPendingSeek) return false
        if (elapsedSinceStartMs < DVR_AUTO_RETURN_GRACE_MS) return false
        if (durationMs < DVR_AUTO_RETURN_MIN_DURATION_MS || positionMs <= 0L) return false
        val remainingMs = durationMs - positionMs
        return remainingMs <= DVR_AUTO_RETURN_EDGE_MS
    }

    fun formatDvrBadgeText(badgeLabel: String, positionMs: Long, durationMs: Long): String {
        if (durationMs <= 0L) return badgeLabel
        val behindMs = (durationMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        return if (behindMs >= 1_000L) {
            "$badgeLabel • -${TvVodPlaybackController.formatTimeMs(behindMs)}"
        } else {
            badgeLabel
        }
    }
}
