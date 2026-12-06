package com.ettcounter.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.ettcounter.app.ui.AndroidMainScreen
import com.ettcounter.common.ui.MainViewModel
import com.ettcounter.common.ui.bindKeepScreenOnWhileSyncing
import com.ettcounter.common.ui.theme.EttCounterTheme

// Main launcher activity hosting the adaptive Android Compose UI and triggering sync when entering the foreground.
class MainActivity : ComponentActivity() {

    // ViewModel driving the today summary, history views, Quest IP config, sync, and settings actions.
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        bindKeepScreenOnWhileSyncing(viewModel.isSyncing)

        setContent {
            EttCounterTheme {
                AndroidMainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onForeground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.onBackground()
        }
    }
}
