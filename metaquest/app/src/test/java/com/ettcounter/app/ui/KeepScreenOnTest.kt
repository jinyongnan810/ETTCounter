package com.ettcounter.app.ui

import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import com.ettcounter.common.ui.bindKeepScreenOnWhileSyncing
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

// Robolectric tests verifying FLAG_KEEP_SCREEN_ON tracks syncing and activity lifecycle state on Quest.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeepScreenOnTest {

    // Verifies FLAG_KEEP_SCREEN_ON is enabled while syncing, cleared when idle, and cleared on stop.
    @Test
    fun keepScreenOnTracksSyncStateAndLifecycle() {
        // Step 1: Create a ComponentActivity and bind keep-screen-on tracking before starting.
        val isSyncing = MutableStateFlow(false)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        val activity = controller.get()
        activity.bindKeepScreenOnWhileSyncing(isSyncing)

        // Step 2: Start the activity while idle and verify auto-lock remains enabled.
        controller.start()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(hasKeepScreenOnFlag(activity))

        // Step 3: Start syncing and verify FLAG_KEEP_SCREEN_ON is applied.
        isSyncing.value = true
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hasKeepScreenOnFlag(activity))

        // Step 4: Finish syncing and verify FLAG_KEEP_SCREEN_ON is cleared.
        isSyncing.value = false
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(hasKeepScreenOnFlag(activity))

        // Step 5: Stop the activity while syncing and verify FLAG_KEEP_SCREEN_ON is cleared, then restored on restart.
        isSyncing.value = true
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hasKeepScreenOnFlag(activity))

        controller.stop()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(hasKeepScreenOnFlag(activity))

        controller.start()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hasKeepScreenOnFlag(activity))
    }

    // Returns true when the activity window currently holds FLAG_KEEP_SCREEN_ON.
    private fun hasKeepScreenOnFlag(activity: ComponentActivity): Boolean {
        return (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
    }
}
