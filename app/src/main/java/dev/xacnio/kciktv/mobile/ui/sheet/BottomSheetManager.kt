/**
 * File: BottomSheetManager.kt
 *
 * Description: Manages business logic, state, and UI interactions for Bottom Sheet.
 *
 * Author: Xacnio
 *
 */
package dev.xacnio.kciktv.mobile.ui.sheet

import android.content.res.Configuration
import android.os.Build
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.fragment.app.DialogFragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.xacnio.kciktv.mobile.MobilePlayerActivity
import dev.xacnio.kciktv.shared.ui.theme.AppThemePalette
import dev.xacnio.kciktv.shared.ui.theme.ThemeEngine

/**
 * Manages bottom sheet tracking and dismissal.
 */
class BottomSheetManager(private val activity: MobilePlayerActivity) {

    companion object {
        private const val TAG = "BottomSheetManager"
    }

    /**
     * Dismisses all tracked bottom sheets.
     */
    fun dismissAllBottomSheets() {
        // Dismiss all tracked bottom sheets
        activity.activeBottomSheets.toList().forEach { sheet ->
            try {
                if (sheet.isShowing) {
                    sheet.dismiss()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error dismissing bottom sheet: ${e.message}")
            }
        }
        activity.activeBottomSheets.clear()

        // Also dismiss cached Blerp fragment
        activity.cachedBlerpFragment?.let {
            if (it.isVisible) {
                it.dismissAllowingStateLoss()
            }
        }

        // Dismiss Fragment-based bottom sheets
        val sheetTags = listOf(
            "LoyaltyPointsBottomSheet",
            "create_poll_sheet",
            "create_prediction_sheet"
        )

        sheetTags.forEach { tag ->
            val fragment = activity.supportFragmentManager.findFragmentByTag(tag)
            if (fragment is DialogFragment) {
                try {
                    fragment.dismissAllowingStateLoss()
                } catch (e: Exception) {
                    Log.e(TAG, "Error dismissing fragment sheet $tag: ${e.message}")
                }
            }
        }
    }

    /**
     * Tracks a bottom sheet for later dismissal and applies fullscreen + Material You theme styling.
     */
    fun trackBottomSheet(sheet: BottomSheetDialog) {
        if (!activity.activeBottomSheets.contains(sheet)) {
            activity.activeBottomSheets.add(sheet)
        }
        sheet.setOnDismissListener {
            activity.activeBottomSheets.remove(sheet)
        }
        configureForFullscreen(sheet)
    }

    /**
     * Re-applies the active theme palette to all showing bottom sheets and dialog fragments.
     */
    fun applyThemeToTrackedSheets(
        palette: AppThemePalette = ThemeEngine.resolve(activity, activity.prefs)
    ) {
        activity.activeBottomSheets.toList().forEach { sheet ->
            if (sheet.isShowing) {
                ThemeEngine.styleBottomSheet(sheet, palette)
            }
        }

        activity.supportFragmentManager.fragments.forEach { frag ->
            if (frag is DialogFragment) {
                val dlg = frag.dialog
                if (dlg?.isShowing == true) {
                    if (dlg is BottomSheetDialog) {
                        ThemeEngine.styleBottomSheet(dlg, palette)
                    } else {
                        ThemeEngine.applyToViewTree(dlg.window?.decorView, palette)
                    }
                } else if (frag.isAdded) {
                    ThemeEngine.applyToViewTree(frag.view, palette)
                }
            }
        }

        activity.cachedBlerpFragment?.let { blerp ->
            val dlg = blerp.dialog
            if (dlg?.isShowing == true) {
                if (dlg is BottomSheetDialog) {
                    ThemeEngine.styleBottomSheet(dlg, palette)
                } else {
                    ThemeEngine.applyToViewTree(dlg.window?.decorView, palette)
                }
            } else if (blerp.isAdded) {
                ThemeEngine.applyToViewTree(blerp.view, palette)
            }
        }
    }

    /**
     * Configures a BottomSheetDialog to display properly in fullscreen/landscape mode
     * and unifies show-time styling with ThemeEngine.styleBottomSheet.
     */
    fun configureForFullscreen(sheet: BottomSheetDialog) {
        val isLandscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val needsFullscreen = activity.isFullscreen || isLandscape

        if (needsFullscreen) {
            sheet.window?.let { window ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    window.setDecorFitsSystemWindows(false)
                    window.insetsController?.let { controller ->
                        controller.hide(
                            android.view.WindowInsets.Type.statusBars() or
                                android.view.WindowInsets.Type.navigationBars()
                        )
                        controller.systemBarsBehavior =
                            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility = activity.window.decorView.systemUiVisibility
                }

                // Ensure the dialog is drawn above system bars
                window.setFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                )
            }
        }

        fun onSheetShown(bsDialog: BottomSheetDialog) {
            val currentlyLandscape =
                activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (needsFullscreen || activity.isFullscreen || currentlyLandscape) {
                val bottomSheet = bsDialog.findViewById<View>(
                    com.google.android.material.R.id.design_bottom_sheet
                )
                bottomSheet?.let { view ->
                    val behavior = BottomSheetBehavior.from(view)
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    behavior.skipCollapsed = true

                    val displayMetrics = activity.resources.displayMetrics
                    val screenHeight = displayMetrics.heightPixels
                    view.layoutParams.height = (screenHeight * 0.9).toInt()
                    view.requestLayout()
                }
                bsDialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
            ThemeEngine.styleBottomSheet(bsDialog, ThemeEngine.resolve(activity, activity.prefs))
        }

        sheet.setOnShowListener { dialog ->
            onSheetShown((dialog as? BottomSheetDialog) ?: sheet)
        }

        if (sheet.isShowing) {
            onSheetShown(sheet)
        }
    }
}
