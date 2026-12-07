package com.ettcounter.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ettcounter.common.data.prefs.QuestEndpointStore
import com.ettcounter.common.ui.MainTab
import com.ettcounter.common.ui.PreviewSampleData
import com.ettcounter.common.ui.TodayUiState
import com.ettcounter.common.ui.components.LocalInlineModalOverlay
import com.ettcounter.common.ui.theme.EttCounterTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric Compose tests verifying MetaQuest-only header sync, detail sync, auto-sync preference, and multitasking tip.
@RunWith(RobolectricTestRunner::class)
class MetaQuestMainScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Verifies the MetaQuest header Sync pill triggers sync when idle and disables while syncing.
    @Test
    @Config(sdk = [34], qualifiers = "en-w960dp-h600dp-land-night-xhdpi")
    fun headerSyncButtonTriggersSyncAndShowsSyncingState() {
        var syncClicks = 0
        var isSyncing by mutableStateOf(false)
        composeRule.setContent {
            EttCounterTheme {
                MainScreenContent(
                    connectionState = PreviewSampleData.syncedState,
                    todayState = TodayUiState(localDate = PreviewSampleData.SELECTED_DATE),
                    selectedTab = MainTab.TODAY,
                    history = PreviewSampleData.historyDayUiState,
                    isSyncing = isSyncing,
                    onSyncNow = { syncClicks++ }
                )
            }
        }

        composeRule.onNodeWithText("Sync").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(1, syncClicks)
        composeRule.onNodeWithText("No shots recorded today yet. Play ETT and tap Sync.").assertIsDisplayed()

        composeRule.runOnIdle { isSyncing = true }
        composeRule.onNodeWithText("Syncing…").assertIsDisplayed().assertHasNoClickAction()
    }

    // Verifies MatchDetailView and FreePracticeDetailView expose the MetaQuest header Sync icon button.
    @Test
    @Config(sdk = [34], qualifiers = "en-w960dp-h600dp-land-night-xhdpi")
    fun detailViewsShowSyncButtonOnMetaQuest() {
        var syncClicks = 0
        composeRule.setContent {
            EttCounterTheme {
                CompositionLocalProvider(LocalInlineModalOverlay provides true) {
                    MainScreenContent(
                        connectionState = PreviewSampleData.syncedState,
                        todayState = PreviewSampleData.todayMatchDetailUiState,
                        selectedTab = MainTab.TODAY,
                        history = PreviewSampleData.historyDayUiState,
                        isSyncing = false,
                        onSyncNow = { syncClicks++ }
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("Sync").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(1, syncClicks)
    }

    // Verifies Settings displays Auto Sync (15s) defaulting to off and the English Seamless Multitasking tip.
    @Test
    @Config(sdk = [34], qualifiers = "en-w960dp-h600dp-land-night-xhdpi")
    fun settingsShowsAutoSyncAndMultitaskingTipInEnglish() {
        var toggledValue: Boolean? = null
        composeRule.setContent {
            EttCounterTheme {
                CompositionLocalProvider(LocalInlineModalOverlay provides true) {
                    MainScreenContent(
                        connectionState = PreviewSampleData.syncedState,
                        todayState = PreviewSampleData.todayUiState,
                        selectedTab = MainTab.TODAY,
                        history = PreviewSampleData.historyDayUiState,
                        isSyncing = false,
                        autoSyncEnabled = false,
                        initialShowSettings = true,
                        onToggleAutoSync = { toggledValue = it }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Auto Sync (15s)").assertIsDisplayed()
        composeRule.onNodeWithText("Tip: Display Alongside ETT").assertIsDisplayed()
        composeRule.onNodeWithText("System Settings → Experimental → turn on Seamless Multitasking").assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOff().performClick()
        assertEquals(true, toggledValue)
    }

    // Verifies Settings displays Auto Sync (15s) and the Japanese Seamless Multitasking tip.
    @Test
    @Config(sdk = [34], qualifiers = "ja-w960dp-h600dp-land-night-xhdpi")
    fun settingsShowsAutoSyncAndMultitaskingTipInJapanese() {
        composeRule.setContent {
            EttCounterTheme {
                CompositionLocalProvider(LocalInlineModalOverlay provides true) {
                    MainScreenContent(
                        connectionState = PreviewSampleData.syncedState,
                        todayState = PreviewSampleData.todayUiState,
                        selectedTab = MainTab.TODAY,
                        history = PreviewSampleData.historyDayUiState,
                        isSyncing = false,
                        autoSyncEnabled = true,
                        initialShowSettings = true
                    )
                }
            }
        }

        composeRule.onNodeWithText("自動同期（15秒ごと）").assertIsDisplayed()
        composeRule.onNodeWithText("ヒント: ETTと同時に表示するには").assertIsDisplayed()
        composeRule.onNodeWithText("システム設定 → 試験中 → シムレスマルチタスクをONに").assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOn()
    }

    // Verifies QuestEndpointStore persists autoSyncEnabledFlow with default false.
    @Test
    @Config(sdk = [34])
    fun endpointStorePersistsAutoSyncWithDefaultOff() = runBlocking {
        val store = QuestEndpointStore(composeRule.activity.applicationContext)
        assertFalse(store.autoSyncEnabledFlow.first())

        store.setAutoSyncEnabled(true)
        assertTrue(store.autoSyncEnabledFlow.first())

        store.setAutoSyncEnabled(false)
        assertFalse(store.autoSyncEnabledFlow.first())
    }
}
