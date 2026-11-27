package com.ettcounter.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.ettcounter.app.ui.MainScreen
import com.ettcounter.app.ui.MainViewModel
import com.ettcounter.app.ui.theme.EttCounterTheme

// Main launcher activity hosting the Compose UI and requesting notification permissions.
class MainActivity : ComponentActivity() {

    // ViewModel driving the live counter, history views, and settings actions.
    private val viewModel: MainViewModel by viewModels()

    // Activity result launcher for requesting runtime notification permission on Android 13+.
    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    // Initializes permissions, triggers an initial log sync, and sets the Compose content.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestNotificationsIfNeeded()
        viewModel.syncAndBackfillNow()

        setContent {
            EttCounterTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    // Prompts for POST_NOTIFICATIONS permission on Android 13+ if not already granted.
    private fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
