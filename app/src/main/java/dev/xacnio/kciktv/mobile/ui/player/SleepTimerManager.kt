/**
 * File: SleepTimerManager.kt
 *
 * Description: Single-source-of-truth controller and BottomSheetDialog UI for the
 * player sleep timer. Uses SystemClock.elapsedRealtime() deadlines so countdowns stay
 * accurate across background audio, PiP, and screen-off transitions.
 */
package dev.xacnio.kciktv.mobile.ui.player

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import dev.xacnio.kciktv.shared.ui.toast.AppToast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

class SleepTimerManager(
    private val activity: MobilePlayerActivity,
    private val prefs: AppPreferences
) {

    private val handler = Handler(Looper.getMainLooper())
    private var deadlineElapsedMs: Long? = null
    private var activeDialog: BottomSheetDialog? = null
    private var activeDialogView: View? = null
    private var dialogCountdownView: TextView? = null
    private var dialogActiveCard: View? = null
    private var dialogActionSubtitle: TextView? = null
    private val listeners = LinkedHashSet<() -> Unit>()

    private val fireRunnable = Runnable {
        onTimerExpired()
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            val deadline = deadlineElapsedMs ?: return
            val now = SystemClock.elapsedRealtime()
            if (SleepTimerPolicy.isExpired(deadline, now)) {
                onTimerExpired()
                return
            }
            updateUiSurfaces()
            val remaining = SleepTimerPolicy.computeRemainingMs(deadline, now)
            val delay = (remaining % 1000L).let { if (it == 0L) 1000L else it }.coerceAtMost(1000L)
            handler.postDelayed(this, delay)
        }
    }

    val isActive: Boolean
        get() = deadlineElapsedMs != null

    var isPausedBySleepTimer: Boolean = false
        private set

    var isClosingAppForSleepTimer: Boolean = false
        private set

    fun clearSleepTimerPause() {
        isPausedBySleepTimer = false
    }

    fun canResumeFeed(isVisible: Boolean, wasPausedByLifecycle: Boolean): Boolean =
        SleepTimerPolicy.shouldAutoResumeFeedOnResume(
            isVisible, wasPausedByLifecycle, isPausedBySleepTimer, isClosingAppForSleepTimer
        )

    fun getRemainingMs(): Long {
        val deadline = deadlineElapsedMs ?: return 0L
        return SleepTimerPolicy.computeRemainingMs(deadline, SystemClock.elapsedRealtime())
    }

    fun getFormattedRemaining(): String? {
        val deadline = deadlineElapsedMs ?: return null
        val remaining = SleepTimerPolicy.computeRemainingMs(deadline, SystemClock.elapsedRealtime())
        return SleepTimerPolicy.formatRemaining(remaining)
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun start(minutes: Int) {
        val now = SystemClock.elapsedRealtime()
        val deadline = SleepTimerPolicy.computeDeadlineElapsedMs(now, minutes) ?: return
        deadlineElapsedMs = deadline
        scheduleRunnables(now, deadline)
        updateUiSurfaces()
        val formatted = SleepTimerPolicy.formatRemaining(SleepTimerPolicy.computeRemainingMs(deadline, now))
        AppToast.makeText(activity, activity.getString(R.string.sleep_timer_started, formatted), Toast.LENGTH_SHORT).show()
    }

    fun extend(minutes: Int = SleepTimerPolicy.EXTEND_MINUTES) {
        val now = SystemClock.elapsedRealtime()
        val newDeadline = SleepTimerPolicy.extendDeadlineElapsedMs(deadlineElapsedMs, now, minutes)
        deadlineElapsedMs = newDeadline
        scheduleRunnables(now, newDeadline)
        updateUiSurfaces()
    }

    fun cancel(showToast: Boolean = true) {
        if (deadlineElapsedMs == null) return
        deadlineElapsedMs = null
        handler.removeCallbacks(fireRunnable)
        handler.removeCallbacks(tickRunnable)
        updateUiSurfaces()
        if (showToast) {
            AppToast.makeText(activity, R.string.sleep_timer_cancelled, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Re-evaluates the deadline against elapsedRealtime() after screen-on or activity resume,
     * firing immediately if the deadline passed while the CPU was suspended.
     */
    fun reconcileIfExpired() {
        val deadline = deadlineElapsedMs ?: return
        val now = SystemClock.elapsedRealtime()
        if (SleepTimerPolicy.isExpired(deadline, now)) {
            onTimerExpired()
        } else {
            scheduleRunnables(now, deadline)
            updateUiSurfaces()
        }
    }

    fun cleanup() {
        deadlineElapsedMs = null
        handler.removeCallbacks(fireRunnable)
        handler.removeCallbacks(tickRunnable)
        listeners.clear()
        runCatching { activeDialog?.dismiss() }
        clearDialogRefs()
    }

    fun applyThemeIfShowing(palette: AppThemePalette = ThemeEngine.resolve(activity, prefs)) {
        val dialog = activeDialog ?: return
        val view = activeDialogView ?: return
        if (!dialog.isShowing) return
        applyThemeToDialog(dialog, view, palette)
    }

    fun updateTopBarBadge() {
        if (!activity.isPlayerBindingReady()) return
        val badge = activity.binding.sleepTimerBadge
        val badgeText = activity.binding.sleepTimerBadgeText
        val formatted = getFormattedRemaining()
        if (formatted != null) {
            badge.visibility = View.VISIBLE
            badgeText.text = formatted
        } else {
            badge.visibility = View.GONE
        }
    }

    @SuppressLint("InflateParams")
    fun showTimerDialog(onStateChanged: (() -> Unit)? = null) {
        activeDialog?.let { existing ->
            if (existing.isShowing) existing.dismiss()
        }

        val dialog = BottomSheetDialog(activity, R.style.BottomSheetDialogTheme)
        val view = activity.layoutInflater.inflate(R.layout.dialog_sleep_timer, null)
        dialog.setContentView(view)

        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }

        activeDialog = dialog
        activeDialogView = view
        dialogCountdownView = view.findViewById(R.id.sleepTimerCountdownText)
        dialogActiveCard = view.findViewById(R.id.sleepTimerActiveCard)
        dialogActionSubtitle = view.findViewById(R.id.sleepTimerActionSubtitle)

        view.findViewById<View>(R.id.btnCloseSleepTimer).setOnClickListener {
            dialog.dismiss()
        }

        view.findViewById<View>(R.id.btnExtendSleepTimer).setOnClickListener {
            extend()
            onStateChanged?.invoke()
        }

        view.findViewById<View>(R.id.btnCancelSleepTimer).setOnClickListener {
            cancel()
            onStateChanged?.invoke()
            dialog.dismiss()
        }

        val presetButtons = listOf(
            R.id.btnPreset15 to SleepTimerPolicy.PRESET_MINUTES[0],
            R.id.btnPreset30 to SleepTimerPolicy.PRESET_MINUTES[1],
            R.id.btnPreset45 to SleepTimerPolicy.PRESET_MINUTES[2],
            R.id.btnPreset60 to SleepTimerPolicy.PRESET_MINUTES[3],
            R.id.btnPreset90 to SleepTimerPolicy.PRESET_MINUTES[4],
            R.id.btnPreset120 to SleepTimerPolicy.PRESET_MINUTES[5]
        )
        presetButtons.forEach { (viewId, minutes) ->
            val btn = view.findViewById<TextView>(viewId)
            btn.text = activity.getString(R.string.sleep_timer_preset_min, minutes)
            btn.setOnClickListener {
                start(minutes)
                onStateChanged?.invoke()
                dialog.dismiss()
            }
        }

        val inputHours = view.findViewById<EditText>(R.id.inputSleepHours)
        val inputMinutes = view.findViewById<EditText>(R.id.inputSleepMinutes)
        view.findViewById<View>(R.id.btnStartCustomTimer).setOnClickListener {
            val hoursText = inputHours.text?.toString()?.trim().orEmpty()
            val minutesText = inputMinutes.text?.toString()?.trim().orEmpty()
            val hours = if (hoursText.isEmpty()) 0 else hoursText.toIntOrNull() ?: -1
            val minutes = if (minutesText.isEmpty()) 0 else minutesText.toIntOrNull() ?: -1
            val totalMinutes = SleepTimerPolicy.combineHoursAndMinutes(hours, minutes)
            if (totalMinutes == null) {
                AppToast.makeText(activity, R.string.sleep_timer_invalid_duration, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            start(totalMinutes)
            onStateChanged?.invoke()
            dialog.dismiss()
        }

        val switchPauseOnly = view.findViewById<SwitchCompat>(R.id.switchSleepTimerPauseOnly)
        val rowPauseMode = view.findViewById<View>(R.id.rowSleepTimerPauseMode)
        val isPauseMode = SleepTimerPolicy.normalizeActionMode(prefs.sleepTimerActionMode) ==
            SleepTimerPolicy.ACTION_PAUSE
        switchPauseOnly.isChecked = isPauseMode
        updateActionSubtitle()

        fun applyActionMode(pauseOnly: Boolean) {
            prefs.sleepTimerActionMode = if (pauseOnly) {
                SleepTimerPolicy.ACTION_PAUSE
            } else {
                SleepTimerPolicy.ACTION_CLOSE_APP
            }
            updateActionSubtitle()
            onStateChanged?.invoke()
        }

        switchPauseOnly.setOnCheckedChangeListener { _, isChecked ->
            applyActionMode(isChecked)
        }
        rowPauseMode.setOnClickListener {
            switchPauseOnly.isChecked = !switchPauseOnly.isChecked
        }

        activity.bottomSheetManager.trackBottomSheet(dialog)
        dialog.setOnDismissListener {
            activity.activeBottomSheets.remove(dialog)
            if (activeDialog === dialog) {
                clearDialogRefs()
            }
            onStateChanged?.invoke()
        }

        applyThemeToDialog(dialog, view, ThemeEngine.resolve(activity, prefs))
        updateDialogActiveState()
        dialog.show()
    }

    private fun scheduleRunnables(nowElapsedMs: Long, deadlineMs: Long) {
        handler.removeCallbacks(fireRunnable)
        handler.removeCallbacks(tickRunnable)
        val remainingMs = SleepTimerPolicy.computeRemainingMs(deadlineMs, nowElapsedMs)
        handler.postAtTime(fireRunnable, SystemClock.uptimeMillis() + remainingMs)
        handler.post(tickRunnable)
    }

    private fun onTimerExpired() {
        if (deadlineElapsedMs == null) return
        deadlineElapsedMs = null
        handler.removeCallbacks(fireRunnable)
        handler.removeCallbacks(tickRunnable)
        updateUiSurfaces()
        runCatching { activeDialog?.dismiss() }

        val actionMode = SleepTimerPolicy.normalizeActionMode(prefs.sleepTimerActionMode)
        if (actionMode == SleepTimerPolicy.ACTION_CLOSE_APP) {
            isClosingAppForSleepTimer = true
            isPausedBySleepTimer = false
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.stopPlayer()
            activity.chatConnectionManager.disconnect()
            activity.hideNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                activity.finishAndRemoveTask()
            } else {
                activity.finishAffinity()
            }
        } else {
            isPausedBySleepTimer = true
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.ivsPlayer?.pause()
            activity.pauseActiveFeedsForSleepTimer()
            if (activity.isPlayerBindingReady()) {
                activity.binding.playPauseButton.setImageResource(R.drawable.ic_play_arrow)
            }
            activity.isBackgroundAudioEnabled = false
            activity.updateMediaSessionState(false)
            activity.updatePiPUi(false)
            activity.hideNotification()
            AppToast.makeText(activity, R.string.sleep_timer_expired_paused, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateUiSurfaces() {
        updateTopBarBadge()
        updateDialogActiveState()
        listeners.toList().forEach { it.invoke() }
    }

    private fun updateDialogActiveState() {
        val card = dialogActiveCard ?: return
        val countdown = dialogCountdownView ?: return
        val formatted = getFormattedRemaining()
        if (formatted != null) {
            card.visibility = View.VISIBLE
            countdown.text = formatted
        } else {
            card.visibility = View.GONE
        }
    }

    private fun updateActionSubtitle() {
        val subtitle = dialogActionSubtitle ?: return
        val isPause = SleepTimerPolicy.normalizeActionMode(prefs.sleepTimerActionMode) ==
            SleepTimerPolicy.ACTION_PAUSE
        subtitle.text = activity.getString(
            if (isPause) R.string.sleep_timer_action_pause else R.string.sleep_timer_action_close_app
        )
    }

    private fun applyThemeToDialog(dialog: BottomSheetDialog, view: View, palette: AppThemePalette) {
        val density = activity.resources.displayMetrics.density
        ThemeEngine.applyToViewTree(view, palette)
        ThemeEngine.styleBottomSheet(dialog, palette)
        view.background = ThemeEngine.makeTopRoundedSheetBg(palette.surface, 24f, density)

        view.findViewById<ImageView>(R.id.sleepTimerHeaderIcon)?.imageTintList =
            ColorStateList.valueOf(palette.accent)
        view.findViewById<TextView>(R.id.sleepTimerCountdownText)?.setTextColor(palette.accent)
        view.findViewById<View>(R.id.sleepTimerActiveCard)?.background =
            ThemeEngine.makeRoundedBg(palette.surfaceElevated, 14f, density)

        listOf(
            R.id.btnPreset15,
            R.id.btnPreset30,
            R.id.btnPreset45,
            R.id.btnPreset60,
            R.id.btnPreset90,
            R.id.btnPreset120
        ).forEach { id ->
            view.findViewById<TextView>(id)?.apply {
                background = ThemeEngine.makeRoundedBg(palette.surfaceElevated, 12f, density)
                setTextColor(palette.textPrimary)
            }
        }

        listOf(R.id.inputSleepHours, R.id.inputSleepMinutes).forEach { id ->
            view.findViewById<EditText>(id)?.apply {
                background = ThemeEngine.makeRoundedBg(palette.surfaceInput, 10f, density)
                setTextColor(palette.textPrimary)
                setHintTextColor(palette.textMuted)
            }
        }

        view.findViewById<TextView>(R.id.btnStartCustomTimer)?.apply {
            background = ThemeEngine.makeRoundedBg(palette.accent, 10f, density)
            setTextColor(palette.onAccent)
        }

        view.findViewById<SwitchCompat>(R.id.switchSleepTimerPauseOnly)?.apply {
            trackTintList = ThemeEngine.makeSwitchTrackTint(palette)
            thumbTintList = ThemeEngine.makeSwitchThumbTint(palette)
        }
    }

    private fun clearDialogRefs() {
        activeDialog = null
        activeDialogView = null
        dialogCountdownView = null
        dialogActiveCard = null
        dialogActionSubtitle = null
    }
}
