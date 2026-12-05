package com.ettcounter.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.ui.MainTab
import com.ettcounter.common.ui.PreviewSampleData
import com.ettcounter.common.ui.TodayUiState
import com.ettcounter.common.ui.WinRateDetailTab
import com.ettcounter.common.ui.theme.EttCounterTheme

@Preview(name = "Phone EN", widthDp = 412, heightDp = 915, showBackground = true)
@Preview(name = "Phone JP", locale = "ja", widthDp = 412, heightDp = 915, showBackground = true)
annotation class PreviewPhoneEnJp

@Preview(name = "Foldable EN", widthDp = 700, heightDp = 840, showBackground = true)
@Preview(name = "Foldable JP", locale = "ja", widthDp = 700, heightDp = 840, showBackground = true)
annotation class PreviewFoldableEnJp

@Preview(name = "Tablet EN", widthDp = 1280, heightDp = 800, showBackground = true)
@Preview(name = "Tablet JP", locale = "ja", widthDp = 1280, heightDp = 800, showBackground = true)
annotation class PreviewTabletEnJp

@PreviewPhoneEnJp
@Composable
fun PhoneIpSetupPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = ServerConnectionState.HostNotConfigured,
            todayState = TodayUiState(localDate = PreviewSampleData.SELECTED_DATE),
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "",
            resolvedEndpointDisplay = null
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneTodayDashboardPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090"
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneUnreachableDiagnosticsPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.unreachableState,
            todayState = TodayUiState(localDate = PreviewSampleData.SELECTED_DATE),
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090"
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneHistoryDayPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.HISTORY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090",
            scrollFraction = 0f
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneMatchDetailPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayMatchDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090",
            initialWinRateTab = WinRateDetailTab.ZONE_SPIN,
            scrollFraction = 0.45f
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneSettingsModalPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090",
            initialShowSettings = true
        )
    }
}

@PreviewFoldableEnJp
@Composable
fun FoldableTodayDashboardPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090"
        )
    }
}

@PreviewTabletEnJp
@Composable
fun TabletMasterDetailMatchPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayMatchDetailUiState,
            selectedTab = MainTab.TODAY,
            history = PreviewSampleData.historyDayUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090",
            initialWinRateTab = WinRateDetailTab.ZONE_SPIN,
            scrollFraction = 0f
        )
    }
}

@PreviewPhoneEnJp
@Composable
fun PhoneCollectionPreview() {
    EttCounterTheme {
        AndroidMainScreenContent(
            connectionState = PreviewSampleData.syncedState,
            todayState = PreviewSampleData.todayUiState,
            selectedTab = MainTab.COLLECTION,
            history = PreviewSampleData.historyDayUiState,
            collectionState = PreviewSampleData.collectionUiState,
            isSyncing = false,
            questHostInput = "192.168.1.45",
            resolvedEndpointDisplay = "192.168.1.45:8090"
        )
    }
}
