package com.ettcounter.common.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// Keeps the activity window awake while syncing is active and restores auto-lock when idle or stopped.
fun ComponentActivity.bindKeepScreenOnWhileSyncing(isSyncing: StateFlow<Boolean>) {
    // Step 1: Observe syncing state only while the activity is at least started.
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                isSyncing.collect { syncing ->
                    // Step 2: Add or clear FLAG_KEEP_SCREEN_ON to match the active sync state.
                    if (syncing) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            } finally {
                // Step 3: Clear FLAG_KEEP_SCREEN_ON when leaving STARTED so stopped windows never stay awake.
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}
