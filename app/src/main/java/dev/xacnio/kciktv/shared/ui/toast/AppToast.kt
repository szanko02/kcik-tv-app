package dev.xacnio.kciktv.shared.ui.toast

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import dev.xacnio.kciktv.R
import dev.xacnio.kciktv.shared.data.prefs.AppPreferences
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

/**
 * Branded Toast helper that renders the app's own Kick icon inside a themed pill when
 * the host Activity is in the foreground (preventing Android 12+ SystemUI from falling
 * back to the generic Android robot icon after in-place updates), and safely falls back
 * to standard system Toast when called from background / PiP / non-Activity contexts.
 */
object AppToast {

    private const val TAG = "AppToast"
    const val LENGTH_SHORT: Int = Toast.LENGTH_SHORT
    const val LENGTH_LONG: Int = Toast.LENGTH_LONG

    @JvmStatic
    fun makeText(context: Context, text: CharSequence, duration: Int): Toast {
        if (!shouldUseCustomView(context)) {
            return Toast.makeText(context.applicationContext, text, duration)
        }
        return try {
            buildCustomToast(context, text, duration)
        } catch (t: Throwable) {
            Log.w(TAG, "Custom toast failed, falling back to system toast", t)
            Toast.makeText(context.applicationContext, text, duration)
        }
    }

    @JvmStatic
    fun makeText(context: Context, @StringRes resId: Int, duration: Int): Toast {
        return makeText(context, context.getString(resId), duration)
    }

    internal fun canRenderCustomToast(
        hasHostActivity: Boolean,
        isActivityFinishingOrDestroyed: Boolean,
        isLifecycleAtLeastStarted: Boolean,
        isInPictureInPictureMode: Boolean
    ): Boolean {
        return hasHostActivity &&
            !isActivityFinishingOrDestroyed &&
            isLifecycleAtLeastStarted &&
            !isInPictureInPictureMode
    }

    private fun shouldUseCustomView(context: Context): Boolean {
        val activity = unwrapActivity(context) ?: return false
        val finishingOrDestroyed = activity.isFinishing || activity.isDestroyed
        val lifecycleReady = if (activity is LifecycleOwner) {
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        } else {
            true
        }
        val inPip = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            activity.isInPictureInPictureMode
        } else {
            false
        }
        return canRenderCustomToast(
            hasHostActivity = true,
            isActivityFinishingOrDestroyed = finishingOrDestroyed,
            isLifecycleAtLeastStarted = lifecycleReady,
            isInPictureInPictureMode = inPip
        )
    }

    private fun unwrapActivity(context: Context): Activity? {
        var current: Context? = context
        var hops = 0
        while (current != null && hops < 10) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
            hops++
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun buildCustomToast(context: Context, text: CharSequence, duration: Int): Toast {
        val appContext = context.applicationContext
        val density = context.resources.displayMetrics.density
        val prefs = AppPreferences(appContext)
        val palette = ThemeEngine.resolve(context, prefs)

        val root = LayoutInflater.from(context).inflate(R.layout.layout_app_toast, null) as LinearLayout
        val iconBadge = root.findViewById<FrameLayout>(R.id.appToastIconBadge)
        val iconView = root.findViewById<ImageView>(R.id.appToastIcon)
        val messageView = root.findViewById<TextView>(R.id.appToastMessage)

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 22f * density
            val fillColor = if (palette.isMaterialYou) {
                ColorUtils.setAlphaComponent(palette.surfaceElevated, 240)
            } else {
                Color.parseColor("#EB1C1C22")
            }
            setColor(fillColor)
            val strokeColor = if (palette.isMaterialYou) {
                ColorUtils.setAlphaComponent(palette.divider, 180)
            } else {
                Color.parseColor("#2AFFFFFF")
            }
            setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
        }
        root.background = pillBg

        val badgeBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 6f * density
            setColor(Color.BLACK)
        }
        iconBadge.background = badgeBg
        iconView.setImageResource(R.drawable.ic_launcher_monochrome)
        iconView.imageTintList = ColorStateList.valueOf(palette.accent)

        messageView.text = text
        messageView.setTextColor(if (palette.isMaterialYou) palette.textPrimary else Color.WHITE)

        return Toast(appContext).apply {
            this.duration = duration
            this.view = root
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, (48f * density).toInt())
        }
    }
}
