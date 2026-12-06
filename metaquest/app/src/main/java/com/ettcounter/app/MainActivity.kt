package com.ettcounter.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.ettcounter.app.ui.MainScreen
import com.ettcounter.common.ui.MainViewModel
import com.ettcounter.common.ui.bindKeepScreenOnWhileSyncing
import com.ettcounter.common.ui.theme.EttCounterTheme

// Main launcher activity hosting the Quest Compose UI and triggering sync when entering the foreground.
class MainActivity : ComponentActivity() {

    // ViewModel driving the today summary, history views, sync, and settings actions.
    private val viewModel: MainViewModel by viewModels()

    // Sets the Compose UI content.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bindKeepScreenOnWhileSyncing(viewModel.isSyncing)

        setContent {
            EttCounterTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    // Automatically syncs ETT logs whenever the app launches or returns to the foreground.
    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    // Cancels any in-flight sync when leaving the foreground so stalled sockets don't block resume.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.onBackground()
        }
    }
}
