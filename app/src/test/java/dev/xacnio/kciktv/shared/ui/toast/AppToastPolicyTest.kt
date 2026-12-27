package dev.xacnio.kciktv.shared.ui.toast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppToastPolicyTest {

    @Test
    fun canRenderCustomToast_allowsActiveForegroundActivity() {
        assertTrue(
            AppToast.canRenderCustomToast(
                hasHostActivity = true,
                isActivityFinishingOrDestroyed = false,
                isLifecycleAtLeastStarted = true,
                isInPictureInPictureMode = false
            )
        )
    }

    @Test
    fun canRenderCustomToast_fallsBackWhenBackgroundOrPipOrNoActivity() {
        assertFalse(
            AppToast.canRenderCustomToast(
                hasHostActivity = false,
                isActivityFinishingOrDestroyed = false,
                isLifecycleAtLeastStarted = true,
                isInPictureInPictureMode = false
            )
        )
        assertFalse(
            AppToast.canRenderCustomToast(
                hasHostActivity = true,
                isActivityFinishingOrDestroyed = true,
                isLifecycleAtLeastStarted = true,
                isInPictureInPictureMode = false
            )
        )
        assertFalse(
            AppToast.canRenderCustomToast(
                hasHostActivity = true,
                isActivityFinishingOrDestroyed = false,
                isLifecycleAtLeastStarted = false,
                isInPictureInPictureMode = false
            )
        )
        assertFalse(
            AppToast.canRenderCustomToast(
                hasHostActivity = true,
                isActivityFinishingOrDestroyed = false,
                isLifecycleAtLeastStarted = true,
                isInPictureInPictureMode = true
            )
        )
    }
}
