package com.ettcounter.common.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ettcounter.common.R
import com.ettcounter.common.data.db.CategoryShareStat
import com.ettcounter.common.data.db.FreePracticeSummaryRow
import com.ettcounter.common.data.db.MatchShotWinRateSummary
import com.ettcounter.common.data.db.MatchSummaryRow
import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.data.db.SessionDistributionSummary
import com.ettcounter.common.data.db.ShotTypeWinRate
import com.ettcounter.common.data.db.computeNormalizedPercentages
import com.ettcounter.common.data.db.formatRatePctText
import com.ettcounter.common.model.DominantHand
import com.ettcounter.common.model.DoublesPlayerRole
import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.model.SpinType
import com.ettcounter.common.model.StrokeTier
import com.ettcounter.common.model.Wing
import com.ettcounter.common.sync.QuestDiscoveryState
import com.ettcounter.common.sync.QuestEndpointFormatter
import com.ettcounter.common.ui.components.ConnectionStepPills
import com.ettcounter.common.ui.components.MiniZoneBar
import com.ettcounter.common.ui.components.QuestButtonVariant
import com.ettcounter.common.ui.components.QuestIconButton
import com.ettcounter.common.ui.components.QuestModalDialog
import com.ettcounter.common.ui.components.QuestPillButton
import com.ettcounter.common.ui.components.QuestSegmentedControl
import com.ettcounter.common.ui.components.RatioSegment
import com.ettcounter.common.ui.components.SetupDiagnosticsCard
import com.ettcounter.common.ui.components.StackedRatioBar
import com.ettcounter.common.ui.components.StatTooltipBox
import com.ettcounter.common.ui.components.StepPill
import com.ettcounter.common.ui.theme.EttColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

const val COLLAPSED_LIST_LIMIT = 8

// Category tabs shown inside the expanded win-rate and practice breakdown panels.
enum class WinRateDetailTab(@StringRes val labelRes: Int) {
    ZONE_SPIN(R.string.winrate_tab_zone_spin),
    SERVE_TYPES(R.string.winrate_tab_serve),
    STROKE_TIERS(R.string.winrate_tab_tier),
    RALLY_LENGTH(R.string.winrate_tab_length)
}

// Point-of-view selector inside MatchDetailView.
enum class MatchPov {
    YOU,
    OPPONENT
}

@Composable
fun rememberPreviewableScrollState(scrollFraction: Float): ScrollState {
    val initialOffset = when {
        scrollFraction <= 0f -> 0
        scrollFraction >= 1f -> 10_000
        else -> (scrollFraction * 900f).roundToInt()
    }
    val state = rememberScrollState(initialOffset)
    if (scrollFraction > 0f) {
        LaunchedEffect(scrollFraction, state.maxValue) {
            if (state.maxValue in 1 until Int.MAX_VALUE) {
                state.scrollTo((state.maxValue * scrollFraction.coerceIn(0f, 1f)).roundToInt())
            }
        }
    }
    return state
}

// Wraps scrollable screen content with Material 3 swipe-down pull-to-refresh for manual log sync.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = EttColors.SurfaceVariant,
                color = EttColors.Forehand
            )
        },
        content = content
    )
}

// Wraps content in SyncPullToRefreshBox when pull-to-refresh is enabled, or a plain Box otherwise.
@Composable
private fun OptionalPullToRefreshContainer(
    enabled: Boolean,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (enabled) {
        SyncPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = modifier,
            content = content
        )
    } else {
        Box(modifier = modifier, content = content)
    }
}

// Renders setup diagnostics, Quest LAN discovery onboarding card, or scan/sync progress banner.
@Composable
fun ConnectionStatusBanner(
    connectionState: ServerConnectionState,
    onRetry: () -> Unit,
    isSyncing: Boolean = false,
    remoteEndpointDisplay: String? = null,
    discoveryState: QuestDiscoveryState = QuestDiscoveryState.Idle,
    onScanForQuest: (() -> Unit)? = null,
    diagnosticsDismissed: Boolean = false,
    onDismissDiagnostics: (() -> Unit)? = null,
    ipSetupDismissed: Boolean = false,
    onDismissIpSetup: (() -> Unit)? = null
) {
    if (discoveryState is QuestDiscoveryState.Scanning &&
        connectionState !is ServerConnectionState.HostNotConfigured
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(EttColors.Middle.copy(alpha = 0.14f))
                .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.banner_scanning_quest),
                style = MaterialTheme.typography.labelLarge,
                color = EttColors.Middle,
                fontWeight = FontWeight.SemiBold
            )
        }
        return
    }
    when (connectionState) {
        ServerConnectionState.HostNotConfigured -> {
            if (onScanForQuest != null && !ipSetupDismissed) {
                QuestDiscoverySetupCard(
                    discoveryState = discoveryState,
                    onScanForQuest = onScanForQuest,
                    onDismiss = onDismissIpSetup
                )
            }
        }
        is ServerConnectionState.Unreachable,
        is ServerConnectionState.NoLogsFound -> {
            if (!isSyncing && !diagnosticsDismissed) {
                SetupDiagnosticsCard(
                    connectionState = connectionState,
                    onRetry = onRetry,
                    remoteEndpoint = remoteEndpointDisplay,
                    discoveryState = discoveryState,
                    onRescan = onScanForQuest,
                    onDismiss = onDismissDiagnostics
                )
            }
        }
        is ServerConnectionState.Syncing -> {
            val syncingText = if (connectionState.totalFiles <= 1) {
                stringResource(R.string.action_syncing)
            } else {
                stringResource(
                    R.string.banner_syncing,
                    connectionState.fileIndex,
                    connectionState.totalFiles
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(EttColors.Middle.copy(alpha = 0.14f))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = syncingText,
                    style = MaterialTheme.typography.labelLarge,
                    color = EttColors.Middle,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        else -> Unit
    }
}

// Onboarding card guiding Android users to enable ETT settings and scan Wi-Fi for Meta Quest.
@Composable
fun QuestDiscoverySetupCard(
    discoveryState: QuestDiscoveryState,
    onScanForQuest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null
) {
    val isScanning = discoveryState is QuestDiscoveryState.Scanning
    val feedbackText = when (discoveryState) {
        QuestDiscoveryState.NotFound -> stringResource(R.string.discovery_not_found)
        QuestDiscoveryState.NoWifiNetwork -> stringResource(R.string.discovery_no_wifi)
        else -> null
    }
    val buttonLabel = when (discoveryState) {
        QuestDiscoveryState.Scanning -> stringResource(R.string.action_scanning_quest)
        QuestDiscoveryState.NotFound,
        QuestDiscoveryState.NoWifiNetwork -> stringResource(R.string.action_rescan)
        else -> stringResource(R.string.action_find_quest)
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 520.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(EttColors.Surface)
                .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(EttColors.Middle.copy(alpha = 0.16f))
                        .border(1.dp, EttColors.Middle.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = EttColors.Middle,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.quest_setup_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (onDismiss != null) {
                    QuestIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        onClick = onDismiss,
                        size = 30.dp
                    )
                }
            }
            Text(
                text = stringResource(R.string.quest_setup_desc),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )

            ConnectionStepPills(
                includeNetworkStep = true,
                isCompact = isCompact,
                modifier = Modifier.fillMaxWidth()
            )

            if (feedbackText != null) {
                Text(
                    text = feedbackText,
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.Error
                )
            }

            QuestPillButton(
                text = buttonLabel,
                onClick = onScanForQuest,
                enabled = !isScanning,
                variant = QuestButtonVariant.Primary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Renders a compact clickable status dot indicating the current ETT log server sync state.
@Composable
fun ConnectionStatusPill(
    state: ServerConnectionState,
    endpointDisplay: String? = null,
    onClick: (() -> Unit)? = null
) {
    val shortHost = endpointDisplay?.removeSuffix(":${QuestEndpointFormatter.DEFAULT_ETT_PORT}")
    val (label, dotColor) = when (state) {
        is ServerConnectionState.Synced -> {
            if (shortHost != null) {
                stringResource(R.string.status_host_synced, shortHost) to EttColors.Forehand
            } else {
                stringResource(R.string.status_synced) to EttColors.Forehand
            }
        }
        is ServerConnectionState.Syncing -> {
            val label = if (state.totalFiles <= 1) {
                stringResource(R.string.action_syncing)
            } else {
                stringResource(R.string.status_sync_progress, state.fileIndex, state.totalFiles)
            }
            label to EttColors.Middle
        }
        is ServerConnectionState.NoLogsFound -> {
            if (shortHost != null) {
                stringResource(R.string.status_host_empty, shortHost) to EttColors.Warning
            } else {
                stringResource(R.string.status_port_empty) to EttColors.Warning
            }
        }
        is ServerConnectionState.Unreachable -> {
            if (shortHost != null) {
                stringResource(R.string.status_host_offline, shortHost) to EttColors.Error
            } else {
                stringResource(R.string.status_port_offline) to EttColors.Error
            }
        }
        ServerConnectionState.HostNotConfigured ->
            stringResource(R.string.status_quest_not_connected) to EttColors.Warning
        ServerConnectionState.Idle ->
            stringResource(R.string.status_idle) to EttColors.TextSecondary
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

// Lays out weighted cards in a single row at their exact natural max height (safe with FlowRow wrapping).
@Composable
private fun EqualHeightCardRow(
    weights: List<Float>,
    spacing: Dp = 10.dp,
    modifier: Modifier = Modifier,
    cards: List<@Composable () -> Unit>
) {
    SubcomposeLayout(modifier = modifier.fillMaxWidth()) { constraints ->
        val spacingPx = spacing.roundToPx()
        val totalSpacingPx = spacingPx * (cards.size - 1).coerceAtLeast(0)
        val availableWidth = (constraints.maxWidth - totalSpacingPx).coerceAtLeast(0)
        val totalWeight = weights.sum().coerceAtLeast(0.001f)
        val widths = weights.mapIndexed { idx, w ->
            if (idx == weights.lastIndex) {
                val used = weights.dropLast(1).sumOf { (availableWidth * (it / totalWeight)).roundToInt() }
                (availableWidth - used).coerceAtLeast(0)
            } else {
                (availableWidth * (w / totalWeight)).roundToInt().coerceAtLeast(0)
            }
        }
        val rowHeight = cards.mapIndexed { idx, content ->
            val w = widths[idx]
            subcompose("measure_$idx", content).maxOfOrNull {
                it.measure(Constraints(minWidth = w, maxWidth = w)).height
            } ?: 0
        }.maxOrNull() ?: 0
        val placeables = cards.mapIndexed { idx, content ->
            val w = widths[idx]
            subcompose("place_$idx", content).map {
                it.measure(Constraints.fixed(width = w, height = rowHeight))
            }
        }
        layout(constraints.maxWidth, rowHeight) {
            var x = 0
            placeables.forEachIndexed { idx, list ->
                list.forEach { it.placeRelative(x, 0) }
                x += widths[idx] + spacingPx
            }
        }
    }
}

// Displays 4 glanceable hero cards in a 4-column row on wide screens or a 2x2 grid on narrow phones.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroZoneSummaryRow(
    totalRally: Int,
    serves: Int,
    forehand: Int,
    middle: Int,
    backhand: Int,
    matchesCount: Int? = null,
    wins: Int = 0,
    losses: Int = 0,
    ballMachine: Int = 0
) {
    val nonServeTotal = totalRally + ballMachine
    val denom = nonServeTotal.coerceAtLeast(1)
    val totalShots = serves + nonServeTotal
    val servesRalliesCapsules: @Composable () -> Unit = {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatCountChip(
                label = stringResource(R.string.period_badge_serves),
                valueText = serves.toString()
            )
            StatCountChip(
                label = stringResource(R.string.period_badge_rallies),
                valueText = totalRally.toString()
            )
            if (ballMachine > 0) {
                StatCountChip(
                    label = stringResource(R.string.period_badge_ball_machine),
                    valueText = ballMachine.toString()
                )
            }
            if (matchesCount != null) {
                val matchValue = if (wins + losses > 0) {
                    stringResource(R.string.period_badge_matches_record_value, matchesCount, wins, losses)
                } else {
                    matchesCount.toString()
                }
                StatCountChip(
                    label = stringResource(R.string.period_badge_matches),
                    valueText = matchValue
                )
            }
        }
    }

    val servesRalliesCard: @Composable () -> Unit = {
        HeroCounterCard(
            title = stringResource(R.string.card_serves_rallies_title),
            count = totalShots,
            subtitleContent = servesRalliesCapsules,
            accent = EttColors.TextPrimary,
            tooltip = stringResource(R.string.tooltip_serves_rallies),
            progress = null,
            modifier = Modifier.fillMaxSize()
        )
    }
    val wingPcts = computeNormalizedPercentages(listOf(forehand, middle, backhand))
    val forehandCard: @Composable () -> Unit = {
        HeroCounterCard(
            title = stringResource(R.string.card_forehand_title),
            count = forehand,
            pct = wingPcts[0].toFloat(),
            accent = EttColors.Forehand,
            tooltip = stringResource(Wing.FOREHAND.tooltipRes),
            progress = if (nonServeTotal > 0) forehand.toFloat() / denom else 0f,
            modifier = Modifier.fillMaxSize()
        )
    }
    val middleCard: @Composable () -> Unit = {
        HeroCounterCard(
            title = stringResource(R.string.card_middle_title),
            count = middle,
            pct = wingPcts[1].toFloat(),
            accent = EttColors.Middle,
            tooltip = stringResource(Wing.MIDDLE.tooltipRes),
            progress = if (nonServeTotal > 0) middle.toFloat() / denom else 0f,
            modifier = Modifier.fillMaxSize()
        )
    }
    val backhandCard: @Composable () -> Unit = {
        HeroCounterCard(
            title = stringResource(R.string.card_backhand_title),
            count = backhand,
            pct = wingPcts[2].toFloat(),
            accent = EttColors.Backhand,
            tooltip = stringResource(Wing.BACKHAND.tooltipRes),
            progress = if (nonServeTotal > 0) backhand.toFloat() / denom else 0f,
            modifier = Modifier.fillMaxSize()
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= 560.dp) {
            EqualHeightCardRow(
                weights = listOf(1.2f, 1f, 1f, 1f),
                cards = listOf(servesRalliesCard, forehandCard, middleCard, backhandCard)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EqualHeightCardRow(
                    weights = listOf(1f, 1f),
                    cards = listOf(servesRalliesCard, forehandCard)
                )
                EqualHeightCardRow(
                    weights = listOf(1f, 1f),
                    cards = listOf(middleCard, backhandCard)
                )
            }
        }
    }
}

// Renders the period summary headline, styled serve/rally/match count chips, and shot profile bars.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodSummaryCardContent(stats: PeriodCountStats) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(
                R.string.period_summary_total_headline,
                stats.totalShots
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = EttColors.TextPrimary
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatCountChip(
                label = stringResource(R.string.period_badge_serves),
                valueText = stats.serveCount.toString()
            )
            StatCountChip(
                label = stringResource(R.string.period_badge_rallies),
                valueText = stats.totalRallyShots.toString()
            )
            if (stats.ballMachineCount > 0) {
                StatCountChip(
                    label = stringResource(R.string.period_badge_ball_machine),
                    valueText = stats.ballMachineCount.toString()
                )
            }
            StatCountChip(
                label = stringResource(R.string.period_badge_matches),
                valueText = if (stats.matchWins + stats.matchLosses > 0) {
                    stringResource(
                        R.string.period_badge_matches_record_value,
                        stats.matchCount,
                        stats.matchWins,
                        stats.matchLosses
                    )
                } else {
                    stats.matchCount.toString()
                }
            )
        }

        ShotProfileContent(
            forehandCount = stats.forehandCount,
            middleCount = stats.middleCount,
            backhandCount = stats.backhandCount,
            topspinCount = stats.topspinCount,
            chopCount = stats.chopCount,
            flatCount = stats.flatCount,
            avgSpeedMps = stats.avgSpeedMps,
            maxSpeedMps = stats.maxSpeedMps,
            maxTopRevPerSec = stats.maxTopRevPerSec,
            maxBackRevPerSec = stats.maxBackRevPerSec,
            maxSideRevPerSec = stats.maxSideRevPerSec
        )
    }
}

@Composable
private fun StatCountChip(label: String, valueText: String) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(EttColors.SurfaceVariant.copy(alpha = 0.8f))
            .border(1.dp, EttColors.Border, CircleShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EttColors.TextSecondary,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = EttColors.TextPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Renders Contact Zone bar, Spin bar, and compact Speed & Peak Spin tiles.
@Composable
fun ShotProfileContent(
    forehandCount: Int,
    middleCount: Int,
    backhandCount: Int,
    topspinCount: Int,
    chopCount: Int,
    flatCount: Int,
    avgSpeedMps: Float,
    maxSpeedMps: Float,
    maxTopRevPerSec: Float,
    maxBackRevPerSec: Float,
    maxSideRevPerSec: Float,
    showContactZoneBar: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showContactZoneBar) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.section_contact_zone),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextSecondary
                )
                StackedRatioBar(
                    segments = listOf(
                        RatioSegment(stringResource(R.string.wing_fh_short), forehandCount, EttColors.Forehand, stringResource(Wing.FOREHAND.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_mid_short), middleCount, EttColors.Middle, stringResource(Wing.MIDDLE.tooltipRes)),
                        RatioSegment(stringResource(R.string.wing_bh_short), backhandCount, EttColors.Backhand, stringResource(Wing.BACKHAND.tooltipRes))
                    )
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.section_spin_profile),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
            StackedRatioBar(
                segments = listOf(
                    RatioSegment(stringResource(R.string.spin_topspin), topspinCount, EttColors.Topspin, stringResource(SpinType.TOPSPIN.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_chop_push), chopCount, EttColors.Chop, stringResource(SpinType.CHOP.tooltipRes)),
                    RatioSegment(stringResource(R.string.spin_flat), flatCount, EttColors.Flat, stringResource(SpinType.FLAT.tooltipRes))
                )
            )
        }

        SpeedSpinMetricsRow(
            avgSpeedMps = avgSpeedMps,
            maxSpeedMps = maxSpeedMps,
            maxTopRevPerSec = maxTopRevPerSec,
            maxBackRevPerSec = maxBackRevPerSec,
            maxSideRevPerSec = maxSideRevPerSec
        )
    }
}

// Displays glanceable match win-rate KPIs with an always-visible categorized detail panel.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchShotWinRatesCard(
    winRates: MatchShotWinRateSummary,
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    showOpponentServeFault: Boolean = true,
    onShowHelp: () -> Unit = {}
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }

    val hasData = winRates.totalMatchShots > 0 || winRates.receive.totalShots > 0
    val hasDecidedData = winRates.totalDecidedShots > 0 || winRates.receive.decidedShots > 0

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 560.dp

        SectionCard(
            title = stringResource(R.string.section_match_winrates),
            modifier = Modifier.fillMaxWidth(),
            titleAccessory = {
                QuestIconButton(
                    icon = Icons.AutoMirrored.Outlined.HelpOutline,
                    contentDescription = stringResource(R.string.cd_winrate_help),
                    onClick = onShowHelp,
                    size = 28.dp,
                    tint = EttColors.TextSecondary
                )
            },
            trailing = if (hasDecidedData) {
                { MatchWinRateOverallBadge(winRates = winRates) }
            } else null
        ) {
            when {
                !hasData -> {
                    Text(
                        text = stringResource(R.string.empty_match_winrates),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
                !hasDecidedData -> {
                    Text(
                        text = stringResource(R.string.empty_match_winrates_undecided, winRates.totalMatchShots),
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextSecondary
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 4 Glanceable KPI Tiles (Row on wide, 2x2 on compact phones)
                        if (isCompact) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WinRateKpiTile(
                                        label = stringResource(R.string.winrate_kpi_serve),
                                        stats = winRates.serve,
                                        subtitle = null,
                                        subtitleContent = if (winRates.serve.decidedShots > 0) {
                                            {
                                                ServeUnreturnedFaultSubtitle(
                                                    unreturnedCount = winRates.serveUnreturned.wonShots,
                                                    faultCount = winRates.serveFault.wonShots
                                                )
                                            }
                                        } else null,
                                        tooltip = stringResource(R.string.tooltip_serve),
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    WinRateKpiTile(
                                        label = stringResource(R.string.winrate_kpi_receive),
                                        stats = winRates.receive,
                                        subtitle = null,
                                        subtitleContent = if (winRates.receive.decidedShots > 0) {
                                            {
                                                ReceiveErrorFaultSubtitle(
                                                    errorCount = winRates.receiveError.wonShots,
                                                    oppFaultCount = winRates.receiveOpponentFault.wonShots,
                                                    showOpponentServeFault = showOpponentServeFault
                                                )
                                            }
                                        } else null,
                                        tooltip = stringResource(R.string.tooltip_receive),
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WinRateKpiTile(
                                        label = stringResource(R.string.winrate_kpi_short_rally),
                                        stats = winRates.within3Shots,
                                        subtitle = null,
                                        tooltip = stringResource(R.string.tooltip_within_3),
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                    ZoneWinRateKpiTile(
                                        fh = winRates.byWing.getValue(Wing.FOREHAND),
                                        mid = winRates.byWing.getValue(Wing.MIDDLE),
                                        bh = winRates.byWing.getValue(Wing.BACKHAND),
                                        useTinyLabels = true,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WinRateKpiTile(
                                    label = stringResource(R.string.winrate_kpi_serve),
                                    stats = winRates.serve,
                                    subtitle = null,
                                    subtitleContent = if (winRates.serve.decidedShots > 0) {
                                        {
                                            ServeUnreturnedFaultSubtitle(
                                                unreturnedCount = winRates.serveUnreturned.wonShots,
                                                faultCount = winRates.serveFault.wonShots
                                            )
                                        }
                                    } else null,
                                    tooltip = stringResource(R.string.tooltip_serve),
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                WinRateKpiTile(
                                    label = stringResource(R.string.winrate_kpi_receive),
                                    stats = winRates.receive,
                                    subtitle = null,
                                    subtitleContent = if (winRates.receive.decidedShots > 0) {
                                        {
                                            ReceiveErrorFaultSubtitle(
                                                errorCount = winRates.receiveError.wonShots,
                                                oppFaultCount = winRates.receiveOpponentFault.wonShots,
                                                showOpponentServeFault = showOpponentServeFault
                                            )
                                        }
                                    } else null,
                                    tooltip = stringResource(R.string.tooltip_receive),
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                WinRateKpiTile(
                                    label = stringResource(R.string.winrate_kpi_short_rally),
                                    stats = winRates.within3Shots,
                                    subtitle = null,
                                    tooltip = stringResource(R.string.tooltip_within_3),
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                ZoneWinRateKpiTile(
                                    fh = winRates.byWing.getValue(Wing.FOREHAND),
                                    mid = winRates.byWing.getValue(Wing.MIDDLE),
                                    bh = winRates.byWing.getValue(Wing.BACKHAND),
                                    modifier = Modifier.weight(1.25f).fillMaxHeight()
                                )
                            }
                        }

                        // Detailed Breakdown with Segmented Category Switcher
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(EttColors.Background.copy(alpha = 0.55f))
                                .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    QuestSegmentedControl(
                                        options = WinRateDetailTab.entries,
                                        selected = selectedTab,
                                        onSelect = { selectedTab = it },
                                        label = { stringResource(it.labelRes) }
                                    )
                                }

                                when (selectedTab) {
                                    WinRateDetailTab.ZONE_SPIN -> {
                                        val wingGroup: @Composable () -> Unit = {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_wing),
                                                rows = Wing.entries.map { wing ->
                                                    WinRateItem(
                                                        label = localizedWingName(wing.name),
                                                        accent = wingAccentColor(wing),
                                                        stats = winRates.byWing.getValue(wing),
                                                        tooltip = stringResource(wing.tooltipRes)
                                                    )
                                                }
                                            )
                                        }
                                        val spinGroup: @Composable () -> Unit = {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_spin),
                                                rows = SpinType.entries.map { spin ->
                                                    WinRateItem(
                                                        label = localizedSpinLabel(spin),
                                                        accent = spinAccentColor(spin),
                                                        stats = winRates.bySpin.getValue(spin),
                                                        tooltip = stringResource(spin.tooltipRes)
                                                    )
                                                }
                                            )
                                        }
                                        if (isCompact) {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                wingGroup()
                                                spinGroup()
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Box(modifier = Modifier.weight(1f)) { wingGroup() }
                                                Box(modifier = Modifier.weight(1f)) { spinGroup() }
                                            }
                                        }
                                    }
                                    WinRateDetailTab.SERVE_TYPES -> {
                                        @Composable
                                        fun serveItem(serveType: ServeType): WinRateItem = WinRateItem(
                                            label = stringResource(serveType.labelRes),
                                            accent = serveTypeAccentColor(serveType),
                                            stats = winRates.byServeType.getValue(serveType),
                                            tooltip = stringResource(serveType.tooltipRes)
                                        )

                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = stringResource(R.string.winrate_group_serve_type),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = EttColors.TextSecondary
                                            )
                                            val pendulumGroup: @Composable () -> Unit = {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_pendulum),
                                                    rows = listOf(
                                                        serveItem(ServeType.PENDULUM_TOPSPIN),
                                                        serveItem(ServeType.PENDULUM_SIDESPIN),
                                                        serveItem(ServeType.PENDULUM_BACKSPIN)
                                                    )
                                                )
                                            }
                                            val revPendulumGroup: @Composable () -> Unit = {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_rev_pendulum),
                                                    rows = listOf(
                                                        serveItem(ServeType.REV_PENDULUM_TOPSPIN),
                                                        serveItem(ServeType.REV_PENDULUM_SIDESPIN),
                                                        serveItem(ServeType.REV_PENDULUM_BACKSPIN)
                                                    )
                                                )
                                            }
                                            val straightGroup: @Composable () -> Unit = {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_subgroup_straight),
                                                    rows = listOf(
                                                        serveItem(ServeType.TOPSPIN),
                                                        serveItem(ServeType.BACKSPIN),
                                                        serveItem(ServeType.FLAT)
                                                    )
                                                )
                                            }
                                            if (isCompact) {
                                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    pendulumGroup()
                                                    revPendulumGroup()
                                                    straightGroup()
                                                }
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                                ) {
                                                    Box(modifier = Modifier.weight(1f)) { pendulumGroup() }
                                                    Box(modifier = Modifier.weight(1f)) { revPendulumGroup() }
                                                    Box(modifier = Modifier.weight(1f)) { straightGroup() }
                                                }
                                            }

                                            HorizontalDivider(thickness = 1.dp, color = EttColors.Border)

                                            Text(
                                                text = stringResource(R.string.winrate_group_serve_tier),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = EttColors.TextSecondary
                                            )
                                            if (isCompact) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    ServeSpinTier.entries.forEach { tier ->
                                                        WinRateRow(
                                                            item = WinRateItem(
                                                                label = stringResource(tier.labelRes),
                                                                accent = serveSpinTierAccentColor(tier),
                                                                stats = winRates.byServeSpinTier.getValue(tier),
                                                                tooltip = stringResource(tier.tooltipRes)
                                                            )
                                                        )
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                                ) {
                                                    ServeSpinTier.entries.forEach { tier ->
                                                        Box(modifier = Modifier.weight(1f)) {
                                                            WinRateRow(
                                                                item = WinRateItem(
                                                                    label = stringResource(tier.labelRes),
                                                                    accent = serveSpinTierAccentColor(tier),
                                                                    stats = winRates.byServeSpinTier.getValue(tier),
                                                                    tooltip = stringResource(tier.tooltipRes)
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    WinRateDetailTab.STROKE_TIERS -> {
                                        val allTierItems = StrokeTier.entries.map { tier ->
                                            WinRateItem(
                                                label = stringResource(tier.labelRes),
                                                accent = strokeTierAccentColor(tier),
                                                stats = winRates.byStrokeTier.getValue(tier),
                                                tooltip = stringResource(tier.tooltipRes)
                                            )
                                        }
                                        if (isCompact) {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_tier),
                                                rows = allTierItems
                                            )
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Box(modifier = Modifier.weight(1f)) {
                                                    WinRateGroup(
                                                        title = stringResource(R.string.winrate_group_tier),
                                                        rows = allTierItems.take(3)
                                                    )
                                                }
                                                Box(modifier = Modifier.weight(1f)) {
                                                    WinRateGroup(
                                                        title = "",
                                                        rows = allTierItems.drop(3)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    WinRateDetailTab.RALLY_LENGTH -> {
                                        val phaseRows = listOf(
                                            WinRateItem(
                                                label = stringResource(R.string.winrate_label_serve),
                                                accent = EttColors.Middle,
                                                stats = winRates.serve,
                                                tooltip = stringResource(R.string.tooltip_serve)
                                            ),
                                            WinRateItem(
                                                label = stringResource(R.string.winrate_label_receive),
                                                accent = EttColors.Backhand,
                                                stats = winRates.receive,
                                                tooltip = stringResource(R.string.tooltip_receive)
                                            ),
                                            WinRateItem(
                                                label = stringResource(R.string.winrate_label_rally),
                                                accent = EttColors.TextPrimary,
                                                stats = winRates.rally,
                                                tooltip = stringResource(R.string.tooltip_rally)
                                            )
                                        )
                                        val outcomeRows = buildList {
                                            add(
                                                WinRateItem(
                                                    label = stringResource(R.string.winrate_label_serve_unreturned),
                                                    accent = EttColors.Forehand,
                                                    stats = winRates.serveUnreturned,
                                                    tooltip = stringResource(R.string.tooltip_serve_unreturned),
                                                    overrideBarColor = EttColors.Forehand
                                                )
                                            )
                                            if (showOpponentServeFault) {
                                                add(
                                                    WinRateItem(
                                                        label = stringResource(R.string.winrate_label_receive_opp_fault),
                                                        accent = EttColors.Forehand,
                                                        stats = winRates.receiveOpponentFault,
                                                        tooltip = stringResource(R.string.tooltip_receive_opp_fault),
                                                        overrideBarColor = EttColors.Forehand
                                                    )
                                                )
                                            }
                                            add(
                                                WinRateItem(
                                                    label = stringResource(R.string.winrate_label_serve_fault),
                                                    accent = EttColors.Error,
                                                    stats = winRates.serveFault,
                                                    tooltip = stringResource(R.string.tooltip_serve_fault),
                                                    overrideBarColor = if (winRates.serveFault.wonShots > 0) EttColors.Error else EttColors.TextSecondary
                                                )
                                            )
                                            add(
                                                WinRateItem(
                                                    label = stringResource(R.string.winrate_label_receive_error),
                                                    accent = EttColors.Error,
                                                    stats = winRates.receiveError,
                                                    tooltip = stringResource(R.string.tooltip_receive_error),
                                                    overrideBarColor = if (winRates.receiveError.wonShots > 0) EttColors.Error else EttColors.TextSecondary
                                                )
                                            )
                                        }
                                        val phaseGroup: @Composable () -> Unit = {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_group_phase),
                                                    rows = phaseRows
                                                )
                                                WinRateGroup(
                                                    title = stringResource(R.string.winrate_group_serve_receive_outcomes),
                                                    rows = outcomeRows
                                                )
                                            }
                                        }
                                        val rallyLengthGroup: @Composable () -> Unit = {
                                            WinRateGroup(
                                                title = stringResource(R.string.winrate_group_rally_length),
                                                rows = listOf(
                                                    WinRateItem(
                                                        label = stringResource(R.string.winrate_label_within_3),
                                                        accent = EttColors.Middle,
                                                        stats = winRates.within3Shots,
                                                        tooltip = stringResource(R.string.tooltip_within_3)
                                                    ),
                                                    WinRateItem(
                                                        label = stringResource(R.string.winrate_label_within_5),
                                                        accent = EttColors.Topspin,
                                                        stats = winRates.within5Shots,
                                                        tooltip = stringResource(R.string.tooltip_within_5)
                                                    ),
                                                    WinRateItem(
                                                        label = stringResource(R.string.winrate_label_6_to_9),
                                                        accent = EttColors.Warning,
                                                        stats = winRates.sixToNineShots,
                                                        tooltip = stringResource(R.string.tooltip_6_to_9)
                                                    ),
                                                    WinRateItem(
                                                        label = stringResource(R.string.winrate_label_10_plus),
                                                        accent = EttColors.Chop,
                                                        stats = winRates.tenPlusShots,
                                                        tooltip = stringResource(R.string.tooltip_10_plus)
                                                    )
                                                )
                                            )
                                        }
                                        if (isCompact) {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                phaseGroup()
                                                rallyLengthGroup()
                                            }
                                        } else {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Box(modifier = Modifier.weight(1f)) { phaseGroup() }
                                                Box(modifier = Modifier.weight(1f)) { rallyLengthGroup() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun MatchWinRateOverallBadge(winRates: MatchShotWinRateSummary) {
    val overallStats = winRates.pointOverall
    val overallColor = winRateColor(overallStats)
    StatTooltipBox(
        title = stringResource(R.string.section_match_winrates),
        description = stringResource(R.string.tooltip_overall_point_win)
    ) { onToggle ->
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(overallColor.copy(alpha = 0.14f))
                .border(1.dp, overallColor.copy(alpha = 0.45f), CircleShape)
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.match_winrate_overall_badge, overallStats.winRatePct),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = overallColor
            )
        }
    }
}

@Composable
private fun ServeUnreturnedFaultSubtitle(
    unreturnedCount: Int,
    faultCount: Int
) = KpiTwoStatSubtitle(
    firstText = stringResource(R.string.winrate_kpi_serve_unreturned_count, unreturnedCount),
    firstColor = if (unreturnedCount > 0) EttColors.Forehand else EttColors.TextSecondary,
    secondText = stringResource(R.string.winrate_kpi_serve_fault_count, faultCount),
    secondColor = if (faultCount > 0) EttColors.Error else EttColors.TextSecondary
)

@Composable
private fun ReceiveErrorFaultSubtitle(
    errorCount: Int,
    oppFaultCount: Int,
    showOpponentServeFault: Boolean
) {
    val errorText = stringResource(R.string.winrate_kpi_receive_error_count, errorCount)
    val errorColor = if (errorCount > 0) EttColors.Error else EttColors.TextSecondary
    if (showOpponentServeFault) {
        KpiTwoStatSubtitle(
            firstText = errorText,
            firstColor = errorColor,
            secondText = stringResource(R.string.winrate_kpi_receive_opp_fault_count, oppFaultCount),
            secondColor = if (oppFaultCount > 0) EttColors.Forehand else EttColors.TextSecondary
        )
    } else {
        Text(
            text = errorText,
            style = MaterialTheme.typography.labelSmall,
            color = errorColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun KpiTwoStatSubtitle(
    firstText: String,
    firstColor: Color,
    secondText: String,
    secondColor: Color
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = firstText,
            style = MaterialTheme.typography.labelSmall,
            color = firstColor,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = "·",
            style = MaterialTheme.typography.labelSmall,
            color = EttColors.TextSecondary,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = secondText,
            style = MaterialTheme.typography.labelSmall,
            color = secondColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Glanceable KPI tile showing win percentage, ratio, and optional secondary highlight.
@Composable
private fun WinRateKpiTile(
    label: String,
    stats: ShotTypeWinRate,
    subtitle: String?,
    tooltip: String,
    modifier: Modifier = Modifier,
    subtitleContent: (@Composable () -> Unit)? = null
) {
    val color = winRateColor(stats)
    StatTooltipBox(
        title = label,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = EttColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (stats.decidedShots > 0) "${stats.winRatePct.roundToInt()}%" else "—",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (stats.decidedShots > 0) color else EttColors.TextSecondary
                )
                Text(
                    text = stringResource(R.string.winrate_kpi_ratio, stats.wonShots, stats.decidedShots),
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.Forehand,
                    maxLines = 1
                )
            }
        }
    }
}

// Glanceable KPI tile summarizing rally win rates across FH Side, Middle, and BH Side contact zones.
@Composable
private fun ZoneWinRateKpiTile(
    fh: ShotTypeWinRate,
    mid: ShotTypeWinRate,
    bh: ShotTypeWinRate,
    modifier: Modifier = Modifier,
    useTinyLabels: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.winrate_kpi_zones),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = EttColors.TextSecondary,
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (useTinyLabels) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZoneMiniStat(
                label = stringResource(if (useTinyLabels) R.string.wing_fh_tiny else R.string.wing_fh_short),
                stats = fh,
                accent = EttColors.Forehand,
                modifier = Modifier.weight(1f)
            )
            ZoneMiniStat(
                label = stringResource(if (useTinyLabels) R.string.wing_mid_tiny else R.string.wing_mid_short),
                stats = mid,
                accent = EttColors.Middle,
                modifier = Modifier.weight(1f)
            )
            ZoneMiniStat(
                label = stringResource(if (useTinyLabels) R.string.wing_bh_tiny else R.string.wing_bh_short),
                stats = bh,
                accent = EttColors.Backhand,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ZoneMiniStat(
    label: String,
    stats: ShotTypeWinRate,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (stats.decidedShots > 0) "${stats.winRatePct.roundToInt()}%" else "—",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = if (stats.decidedShots > 0) winRateColor(stats) else EttColors.TextSecondary
        )
    }
}

// Spatial modal explaining how match shot win-rate percentages are calculated.
@Composable
fun WinRateHelpDialog(
    scrollFraction: Float = 0f,
    onDismiss: () -> Unit
) {
    QuestModalDialog(
        title = stringResource(R.string.winrate_help_title),
        onDismiss = onDismiss,
        maxWidth = 580.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberPreviewableScrollState(scrollFraction)),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WinRateHelpSectionsContent()
        }
    }
}

@Composable
fun WinRateHelpSectionsContent() {
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_scope_title),
        body = stringResource(R.string.winrate_help_scope_body)
    )
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_rally_title),
        body = stringResource(R.string.winrate_help_rally_body)
    )
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_serve_title),
        body = stringResource(R.string.winrate_help_serve_body)
    )
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_receive_title),
        body = stringResource(R.string.winrate_help_receive_body)
    )
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_serve_type_title),
        body = stringResource(R.string.winrate_help_serve_type_body)
    )
    WinRateHelpSection(
        title = stringResource(R.string.winrate_help_rally_length_title),
        body = stringResource(R.string.winrate_help_rally_length_body)
    )
}

@Composable
private fun WinRateHelpSection(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = EttColors.Middle
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = EttColors.TextSecondary
        )
    }
}

// Modal showing the same connection instructions as the diagnostics panel, accessible from Settings (?).
@Composable
fun ConnectionHelpDialog(
    isRemoteQuest: Boolean,
    remoteEndpoint: String?,
    onDismiss: () -> Unit
) {
    val bodyText = if (isRemoteQuest) {
        if (remoteEndpoint != null) {
            stringResource(R.string.connection_help_body_remote, remoteEndpoint)
        } else {
            stringResource(R.string.connection_help_body_remote_unconfigured)
        }
    } else {
        stringResource(R.string.connection_help_body_local)
    }
    QuestModalDialog(
        title = stringResource(R.string.connection_help_title),
        onDismiss = onDismiss,
        maxWidth = 540.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextPrimary
            )
            ConnectionStepPills(
                includeNetworkStep = isRemoteQuest,
                isCompact = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// Modal explaining what ETTCounter does and declaring that it is an unofficial, non-profit project.
@Composable
fun AboutAppDialog(
    versionName: String,
    onDismiss: () -> Unit
) {
    QuestModalDialog(
        title = stringResource(R.string.about_app_title),
        onDismiss = onDismiss,
        maxWidth = 540.dp
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WinRateHelpSection(
                title = stringResource(R.string.about_app_desc_title),
                body = stringResource(R.string.about_app_desc_body)
            )
            WinRateHelpSection(
                title = stringResource(R.string.about_app_disclaimer_title),
                body = stringResource(R.string.about_app_disclaimer_body)
            )
            Text(
                text = stringResource(R.string.settings_version_format, versionName),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
    }
}

// Shared bottom section for Settings dialogs: Check for Updates, About This App, Privacy Policy, and Version footer.
@Composable
fun SettingsInfoSection(
    versionName: String,
    onOpenAbout: () -> Unit,
    updateStatusText: String? = null,
    isCheckingForUpdate: Boolean = false,
    hasAvailableUpdate: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null
) {
    val uriHandler = LocalUriHandler.current
    val privacyUrl = stringResource(R.string.privacy_policy_url)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onCheckForUpdates != null) {
            QuestPillButton(
                text = stringResource(
                    if (isCheckingForUpdate) R.string.settings_checking_updates else R.string.settings_check_updates
                ),
                icon = Icons.Default.SystemUpdate,
                onClick = onCheckForUpdates,
                enabled = !isCheckingForUpdate,
                variant = if (hasAvailableUpdate) QuestButtonVariant.Accent else QuestButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth()
            )
            if (!updateStatusText.isNullOrBlank()) {
                Text(
                    text = updateStatusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasAvailableUpdate) EttColors.Middle else EttColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        QuestPillButton(
            text = stringResource(R.string.settings_about_button),
            icon = Icons.Outlined.Info,
            onClick = onOpenAbout,
            variant = QuestButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth()
        )
        QuestPillButton(
            text = stringResource(R.string.settings_privacy_policy),
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            onClick = { runCatching { uriHandler.openUri(privacyUrl) } },
            variant = QuestButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.settings_version_format, versionName),
            style = MaterialTheme.typography.labelSmall,
            color = EttColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
    }
}

private data class WinRateItem(
    val label: String,
    val accent: Color,
    val stats: ShotTypeWinRate,
    val tooltip: String,
    val overrideBarColor: Color? = null
)

@Composable
private fun WinRateGroup(
    title: String,
    rows: List<WinRateItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
        rows.forEach { item ->
            WinRateRow(item = item)
        }
    }
}

@Composable
private fun WinRateRow(item: WinRateItem) {
    val stats = item.stats
    val barColor = if (stats.decidedShots > 0) {
        item.overrideBarColor ?: winRateColor(stats)
    } else {
        EttColors.TextSecondary
    }
    MetricBarRow(
        label = item.label,
        accent = item.accent,
        primaryText = formatRatePctText(stats.wonShots, stats.decidedShots, stats.winRatePct),
        secondaryText = "(${stats.wonShots}/${stats.decidedShots})",
        fraction = if (stats.decidedShots > 0 && stats.wonShots > 0) (stats.winRatePct / 100f).coerceIn(0f, 1f) else 0f,
        primaryColor = if (stats.decidedShots > 0) barColor else EttColors.TextSecondary,
        barColor = barColor,
        tooltip = item.tooltip
    )
}

@Composable
private fun MetricBarRow(
    label: String,
    accent: Color,
    primaryText: String,
    secondaryText: String,
    fraction: Float,
    primaryColor: Color,
    barColor: Color,
    tooltip: String
) {
    StatTooltipBox(
        title = label,
        description = tooltip
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor
                    )
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(EttColors.SurfaceVariant)
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

private fun winRateColor(stats: ShotTypeWinRate): Color = when {
    stats.decidedShots == 0 -> EttColors.TextSecondary
    stats.winRatePct >= 50f -> EttColors.Forehand
    stats.winRatePct >= 40f -> EttColors.Warning
    else -> EttColors.Error
}

private fun wingAccentColor(wing: Wing): Color = when (wing) {
    Wing.FOREHAND -> EttColors.Forehand
    Wing.BACKHAND -> EttColors.Backhand
    Wing.MIDDLE -> EttColors.Middle
}

private fun spinAccentColor(spin: SpinType): Color = when (spin) {
    SpinType.TOPSPIN -> EttColors.Topspin
    SpinType.CHOP -> EttColors.Chop
    SpinType.FLAT -> EttColors.Flat
}

private fun strokeTierAccentColor(tier: StrokeTier): Color = when (tier) {
    StrokeTier.HEAVY_LOOP, StrokeTier.LIGHT_TOPSPIN -> EttColors.Topspin
    StrokeTier.FAST_DRIVE, StrokeTier.FLAT_BLOCK -> EttColors.Flat
    StrokeTier.PUSH_LIGHT_CHOP, StrokeTier.HEAVY_CHOP -> EttColors.Chop
}

private fun serveTypeAccentColor(serveType: ServeType): Color = when (serveType) {
    ServeType.PENDULUM_TOPSPIN,
    ServeType.REV_PENDULUM_TOPSPIN,
    ServeType.TOPSPIN -> EttColors.Topspin
    ServeType.PENDULUM_SIDESPIN,
    ServeType.REV_PENDULUM_SIDESPIN -> EttColors.Middle
    ServeType.PENDULUM_BACKSPIN,
    ServeType.REV_PENDULUM_BACKSPIN,
    ServeType.BACKSPIN -> EttColors.Chop
    ServeType.FLAT -> EttColors.Flat
}

private fun serveSpinTierAccentColor(tier: ServeSpinTier): Color = when (tier) {
    ServeSpinTier.HEAVY -> EttColors.Warning
    ServeSpinTier.LIGHT -> EttColors.Middle
    ServeSpinTier.FLAT -> EttColors.Flat
}

@Composable
private fun localizedSpinLabel(spin: SpinType): String = stringResource(
    when (spin) {
        SpinType.TOPSPIN -> R.string.spin_topspin
        SpinType.CHOP -> R.string.spin_chop_push
        SpinType.FLAT -> R.string.spin_flat
    }
)

// Renders a scannable period row inside Week/Month/All-Time selector lists.
@Composable
fun PeriodSummaryRow(
    period: PeriodCountStats,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) EttColors.Middle.copy(alpha = 0.16f) else EttColors.SurfaceVariant)
            .border(
                width = 1.dp,
                color = if (isSelected) EttColors.Middle.copy(alpha = 0.5f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = period.periodKey,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = if (period.matchWins + period.matchLosses > 0) {
                    stringResource(
                        R.string.period_row_subtitle_record,
                        period.matchCount,
                        period.matchWins,
                        period.matchLosses,
                        period.serveCount
                    )
                } else {
                    stringResource(R.string.period_row_subtitle, period.matchCount, period.serveCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = period.forehandCount,
                middle = period.middleCount,
                backhand = period.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, period.totalShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
        }
    }
}

// Renders a clickable summary card row representing all free-hit practice for the selected day.
@Composable
fun FreePracticeCardRow(
    practice: FreePracticeSummaryRow,
    onClick: () -> Unit,
    isSelected: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) EttColors.Middle.copy(alpha = 0.16f) else EttColors.SurfaceVariant)
            .border(
                width = 1.dp,
                color = if (isSelected) EttColors.Middle.copy(alpha = 0.55f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(R.string.free_practice_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(EttColors.Middle.copy(alpha = 0.18f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.free_practice_badge),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.Middle,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = practice.forehandCount,
                middle = practice.middleCount,
                backhand = practice.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, practice.totalShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Renders a scannable clickable summary card row representing one multiplayer match.
@Composable
fun MatchCardRow(
    match: MatchSummaryRow,
    onClick: () -> Unit,
    isSelected: Boolean = false,
    showDate: Boolean = false
) {
    val timePattern = stringResource(if (showDate) R.string.match_date_time_format else R.string.match_time_format)
    val locale = Locale.getDefault()
    val fmt = remember(timePattern, locale) { SimpleDateFormat(timePattern, locale) }
    val (resultTag, resultColor) = resolveMatchResultBadge(match)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) EttColors.Middle.copy(alpha = 0.16f) else EttColors.SurfaceVariant)
            .border(
                width = 1.dp,
                color = if (isSelected) EttColors.Middle.copy(alpha = 0.55f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (showDate) {
                Text(
                    text = fmt.format(Date(match.startedAtMs)),
                    style = MaterialTheme.typography.labelMedium,
                    color = EttColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = stringResource(R.string.match_vs_no_elo, match.opponentName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = fmt.format(Date(match.startedAtMs)),
                        style = MaterialTheme.typography.labelMedium,
                        color = EttColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = stringResource(R.string.match_vs_no_elo, match.opponentName),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val baseMode = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge)
                val modeText = if (match.isDoubles) {
                    "$baseMode · ${stringResource(R.string.match_doubles_badge)}"
                } else {
                    baseMode
                }
                Text(
                    text = modeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(resultColor.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = resultTag,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = resultColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = match.forehandCount,
                middle = match.middleCount,
                backhand = match.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, match.totalShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Wraps MatchCardRow with an end-to-start swipe-to-remove gesture for the Collection list.
@Composable
fun SwipeableMatchCardRow(
    match: MatchSummaryRow,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    showDate: Boolean = false,
    isSelected: Boolean = false
) {
    val currentOnRemove by rememberUpdatedState(onRemove)

    key(match.matchId) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == SwipeToDismissBoxValue.EndToStart) {
                    currentOnRemove()
                    true
                } else {
                    false
                }
            }
        )

        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            enableDismissFromEndToStart = true,
            backgroundContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(EttColors.Error.copy(alpha = 0.22f))
                        .border(1.dp, EttColors.Error.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = EttColors.Error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_remove_from_collection),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Error,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        ) {
            MatchCardRow(
                match = match,
                onClick = onClick,
                isSelected = isSelected,
                showDate = showDate
            )
        }
    }
}

// Displays the simple scrollable list of starred matches saved in the user's Collection.
@Composable
fun CollectionContent(
    matches: List<MatchSummaryRow>,
    statusBanner: @Composable () -> Unit,
    scrollFraction: Float = 0f,
    selectedMatchId: String? = null,
    onSelectMatch: (String) -> Unit,
    onRemoveFromCollection: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberPreviewableScrollState(scrollFraction))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusBanner()

        SectionCard(
            title = stringResource(R.string.section_collection, matches.size),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (matches.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_collection),
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matches.forEach { match ->
                        SwipeableMatchCardRow(
                            match = match,
                            onClick = { onSelectMatch(match.matchId) },
                            onRemove = { onRemoveFromCollection(match.matchId) },
                            showDate = true,
                            isSelected = selectedMatchId == match.matchId
                        )
                    }
                }
            }
        }
    }
}

// Renders a clickable day row inside Week, Month, or All-Time views to jump directly to that day.
@Composable
fun DayInPeriodCardRow(day: PeriodCountStats, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = day.periodKey,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary
            )
            Text(
                text = if (day.matchWins + day.matchLosses > 0) {
                    stringResource(
                        R.string.period_row_subtitle_record,
                        day.matchCount,
                        day.matchWins,
                        day.matchLosses,
                        day.serveCount
                    )
                } else {
                    stringResource(R.string.period_row_subtitle, day.matchCount, day.serveCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniZoneBar(
                forehand = day.forehandCount,
                middle = day.middleCount,
                backhand = day.backhandCount
            )
            Text(
                text = stringResource(R.string.shots_count_short, day.totalShots),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.Middle
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = EttColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// Displays detailed zone cards, spin, speed, spin rate, and share-based breakdowns for a day's grouped free-hit practice.
@Composable
fun FreePracticeDetailView(
    localDate: String,
    freePractice: FreePracticeSummaryRow?,
    statusBanner: @Composable () -> Unit,
    isSyncing: Boolean = false,
    onSyncNow: () -> Unit = {},
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    scrollFraction: Float = 0f,
    showBackButton: Boolean = true,
    enablePullToRefresh: Boolean = true,
    showSyncButton: Boolean = false,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = EttColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EttColors.Surface)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showBackButton) {
                        QuestIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            onClick = onBack,
                            size = 36.dp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.free_practice_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = localDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = EttColors.TextSecondary
                        )
                    }
                    if (showSyncButton) {
                        QuestIconButton(
                            icon = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_sync),
                            onClick = onSyncNow,
                            enabled = !isSyncing,
                            size = 36.dp
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
            }
        }
    ) { innerPadding ->
        OptionalPullToRefreshContainer(
            enabled = enablePullToRefresh,
            isRefreshing = isSyncing,
            onRefresh = onSyncNow,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1200.dp)
                        .verticalScroll(rememberPreviewableScrollState(scrollFraction))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    statusBanner()

                    if (freePractice == null || !freePractice.hasShots) {
                        SectionCard(
                            title = stringResource(R.string.free_practice_title),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.empty_day_activity),
                                style = MaterialTheme.typography.bodySmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    } else {
                        HeroZoneSummaryRow(
                            totalRally = freePractice.totalRallyShots,
                            serves = freePractice.serveCount,
                            forehand = freePractice.forehandCount,
                            middle = freePractice.middleCount,
                            backhand = freePractice.backhandCount,
                            ballMachine = freePractice.ballMachineCount
                        )

                        SectionCard(
                            title = if (freePractice.ballMachineCount > 0) {
                                stringResource(
                                    R.string.activity_breakdown_ball_machine_title,
                                    freePractice.totalRallyShots,
                                    freePractice.serveCount,
                                    freePractice.ballMachineCount
                                )
                            } else {
                                stringResource(
                                    R.string.activity_breakdown_title,
                                    freePractice.totalRallyShots,
                                    freePractice.serveCount
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ShotProfileContent(
                                forehandCount = freePractice.forehandCount,
                                middleCount = freePractice.middleCount,
                                backhandCount = freePractice.backhandCount,
                                topspinCount = freePractice.topspinCount,
                                chopCount = freePractice.chopCount,
                                flatCount = freePractice.flatCount,
                                avgSpeedMps = freePractice.avgSpeedMps,
                                maxSpeedMps = freePractice.maxSpeedMps,
                                maxTopRevPerSec = freePractice.maxTopRevPerSec,
                                maxBackRevPerSec = freePractice.maxBackRevPerSec,
                                maxSideRevPerSec = freePractice.maxSideRevPerSec,
                                showContactZoneBar = false
                            )
                        }

                        FreePracticeBreakdownCard(
                            distribution = freePractice.distribution,
                            initialTab = initialTab
                        )
                    }
                }
            }
        }
    }
}

private data class ShareRateItem(
    val label: String,
    val accent: Color,
    val stats: CategoryShareStat,
    val tooltip: String
)

@Composable
private fun ShareRateGroup(
    title: String,
    rows: List<ShareRateItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextSecondary
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }
        rows.forEach { item ->
            val stats = item.stats
            MetricBarRow(
                label = item.label,
                accent = item.accent,
                primaryText = formatRatePctText(stats.count, stats.total, stats.sharePct),
                secondaryText = "(${stats.count}/${stats.total})",
                fraction = if (stats.total > 0 && stats.count > 0) (stats.sharePct / 100f).coerceIn(0f, 1f) else 0f,
                primaryColor = if (stats.total > 0) item.accent else EttColors.TextSecondary,
                barColor = if (stats.total > 0) item.accent else EttColors.TextSecondary,
                tooltip = item.tooltip
            )
        }
    }
}

@Composable
private fun ShareKpiTile(
    label: String,
    headline: String,
    ratioText: String?,
    subtitle: String?,
    accent: Color,
    tooltip: String,
    modifier: Modifier = Modifier
) {
    StatTooltipBox(
        title = label,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = EttColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = headline,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                if (ratioText != null) {
                    Text(
                        text = ratioText,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.Middle,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ZoneShareKpiTile(
    fh: CategoryShareStat,
    mid: CategoryShareStat,
    bh: CategoryShareStat,
    modifier: Modifier = Modifier,
    useTinyLabels: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
            .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = stringResource(R.string.practice_kpi_zones),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = EttColors.TextSecondary,
            maxLines = 1
        )
        val zonePcts = computeNormalizedPercentages(listOf(fh.count, mid.count, bh.count))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (useTinyLabels) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun miniShare(label: String, stat: CategoryShareStat, pct: Int, accent: Color) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (stat.total > 0) "${pct}%" else "—",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (stat.total > 0) accent else EttColors.TextSecondary
                    )
                }
            }
            miniShare(stringResource(if (useTinyLabels) R.string.wing_fh_tiny else R.string.wing_fh_short), fh, zonePcts[0], EttColors.Forehand)
            miniShare(stringResource(if (useTinyLabels) R.string.wing_mid_tiny else R.string.wing_mid_short), mid, zonePcts[1], EttColors.Middle)
            miniShare(stringResource(if (useTinyLabels) R.string.wing_bh_tiny else R.string.wing_bh_short), bh, zonePcts[2], EttColors.Backhand)
        }
    }
}

// Displays glanceable Free Practice KPIs and the 4-tab share/count breakdown (Zone & Spin, Serve, Stroke, Rally).
@Composable
fun FreePracticeBreakdownCard(
    distribution: SessionDistributionSummary,
    initialTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val totalStrokes = distribution.totalRallyShots + distribution.serveCount + distribution.ballMachineCount
    val heavyServeShare = distribution.byServeSpinTier.getValue(ServeSpinTier.HEAVY)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 560.dp

        SectionCard(
            title = stringResource(R.string.section_practice_breakdown),
            modifier = Modifier.fillMaxWidth(),
            trailing = {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(EttColors.Middle.copy(alpha = 0.14f))
                        .border(1.dp, EttColors.Middle.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.practice_total_strokes_badge, totalStrokes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Middle
                    )
                }
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isCompact) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ShareKpiTile(
                                label = stringResource(R.string.practice_kpi_serves),
                                headline = "${distribution.serveCount}",
                                ratioText = null,
                                subtitle = if (distribution.serveCount > 0) {
                                    stringResource(R.string.practice_kpi_serves_sub, heavyServeShare.sharePct)
                                } else null,
                                accent = EttColors.Middle,
                                tooltip = stringResource(R.string.tooltip_practice_serves),
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            ShareKpiTile(
                                label = stringResource(R.string.practice_kpi_rallies),
                                headline = if (distribution.totalRallies > 0) "${distribution.totalRallies}" else "—",
                                ratioText = null,
                                subtitle = null,
                                accent = if (distribution.totalRallies > 0) EttColors.TextPrimary else EttColors.TextSecondary,
                                tooltip = stringResource(R.string.tooltip_practice_rallies),
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ShareKpiTile(
                                label = stringResource(R.string.practice_kpi_short_rally),
                                headline = if (distribution.within3Rallies.total > 0) "${distribution.within3Rallies.sharePct.roundToInt()}%" else "—",
                                ratioText = stringResource(
                                    R.string.practice_kpi_rallies_unit,
                                    distribution.within3Rallies.count
                                ),
                                subtitle = null,
                                accent = if (distribution.within3Rallies.total > 0) EttColors.Topspin else EttColors.TextSecondary,
                                tooltip = stringResource(R.string.tooltip_practice_within_3),
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            ZoneShareKpiTile(
                                fh = distribution.byWing.getValue(Wing.FOREHAND),
                                mid = distribution.byWing.getValue(Wing.MIDDLE),
                                bh = distribution.byWing.getValue(Wing.BACKHAND),
                                useTinyLabels = true,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ShareKpiTile(
                            label = stringResource(R.string.practice_kpi_serves),
                            headline = "${distribution.serveCount}",
                            ratioText = null,
                            subtitle = if (distribution.serveCount > 0) {
                                stringResource(R.string.practice_kpi_serves_sub, heavyServeShare.sharePct)
                            } else null,
                            accent = EttColors.Middle,
                            tooltip = stringResource(R.string.tooltip_practice_serves),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShareKpiTile(
                            label = stringResource(R.string.practice_kpi_rallies),
                            headline = if (distribution.totalRallies > 0) "${distribution.totalRallies}" else "—",
                            ratioText = null,
                            subtitle = null,
                            accent = if (distribution.totalRallies > 0) EttColors.TextPrimary else EttColors.TextSecondary,
                            tooltip = stringResource(R.string.tooltip_practice_rallies),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ShareKpiTile(
                            label = stringResource(R.string.practice_kpi_short_rally),
                            headline = if (distribution.within3Rallies.total > 0) "${distribution.within3Rallies.sharePct.roundToInt()}%" else "—",
                            ratioText = stringResource(
                                R.string.practice_kpi_rallies_unit,
                                distribution.within3Rallies.count
                            ),
                            subtitle = null,
                            accent = if (distribution.within3Rallies.total > 0) EttColors.Topspin else EttColors.TextSecondary,
                            tooltip = stringResource(R.string.tooltip_practice_within_3),
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        ZoneShareKpiTile(
                            fh = distribution.byWing.getValue(Wing.FOREHAND),
                            mid = distribution.byWing.getValue(Wing.MIDDLE),
                            bh = distribution.byWing.getValue(Wing.BACKHAND),
                            modifier = Modifier.weight(1.25f).fillMaxHeight()
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(EttColors.Background.copy(alpha = 0.55f))
                        .border(1.dp, EttColors.Border, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        QuestSegmentedControl(
                            options = WinRateDetailTab.entries,
                            selected = selectedTab,
                            onSelect = { selectedTab = it },
                            label = { stringResource(it.labelRes) }
                        )
                    }

                    when (selectedTab) {
                        WinRateDetailTab.ZONE_SPIN -> {
                            val wingGroup: @Composable () -> Unit = {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_wing),
                                    rows = Wing.entries.map { wing ->
                                        ShareRateItem(
                                            label = localizedWingName(wing.name),
                                            accent = wingAccentColor(wing),
                                            stats = distribution.byWing.getValue(wing),
                                            tooltip = stringResource(wing.tooltipRes)
                                        )
                                    }
                                )
                            }
                            val spinGroup: @Composable () -> Unit = {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_spin),
                                    rows = SpinType.entries.map { spin ->
                                        ShareRateItem(
                                            label = localizedSpinLabel(spin),
                                            accent = spinAccentColor(spin),
                                            stats = distribution.bySpin.getValue(spin),
                                            tooltip = stringResource(spin.tooltipRes)
                                        )
                                    }
                                )
                            }
                            if (isCompact) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    wingGroup()
                                    spinGroup()
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) { wingGroup() }
                                    Box(modifier = Modifier.weight(1f)) { spinGroup() }
                                }
                            }
                        }
                        WinRateDetailTab.SERVE_TYPES -> {
                            @Composable
                            fun serveItem(serveType: ServeType): ShareRateItem = ShareRateItem(
                                label = stringResource(serveType.labelRes),
                                accent = serveTypeAccentColor(serveType),
                                stats = distribution.byServeType.getValue(serveType),
                                tooltip = stringResource(serveType.tooltipRes)
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = stringResource(R.string.winrate_group_serve_type),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EttColors.TextSecondary
                                )
                                val pendulumGroup: @Composable () -> Unit = {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_pendulum),
                                        rows = listOf(
                                            serveItem(ServeType.PENDULUM_TOPSPIN),
                                            serveItem(ServeType.PENDULUM_SIDESPIN),
                                            serveItem(ServeType.PENDULUM_BACKSPIN)
                                        )
                                    )
                                }
                                val revPendulumGroup: @Composable () -> Unit = {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_rev_pendulum),
                                        rows = listOf(
                                            serveItem(ServeType.REV_PENDULUM_TOPSPIN),
                                            serveItem(ServeType.REV_PENDULUM_SIDESPIN),
                                            serveItem(ServeType.REV_PENDULUM_BACKSPIN)
                                        )
                                    )
                                }
                                val straightGroup: @Composable () -> Unit = {
                                    ShareRateGroup(
                                        title = stringResource(R.string.winrate_subgroup_straight),
                                        rows = listOf(
                                            serveItem(ServeType.TOPSPIN),
                                            serveItem(ServeType.BACKSPIN),
                                            serveItem(ServeType.FLAT)
                                        )
                                    )
                                }
                                if (isCompact) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        pendulumGroup()
                                        revPendulumGroup()
                                        straightGroup()
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) { pendulumGroup() }
                                        Box(modifier = Modifier.weight(1f)) { revPendulumGroup() }
                                        Box(modifier = Modifier.weight(1f)) { straightGroup() }
                                    }
                                }

                                HorizontalDivider(thickness = 1.dp, color = EttColors.Border)

                                Text(
                                    text = stringResource(R.string.winrate_group_serve_tier),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EttColors.TextSecondary
                                )
                                if (isCompact) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ServeSpinTier.entries.forEach { tier ->
                                            val stat = distribution.byServeSpinTier.getValue(tier)
                                            val accent = serveSpinTierAccentColor(tier)
                                            MetricBarRow(
                                                label = stringResource(tier.labelRes),
                                                accent = accent,
                                                primaryText = formatRatePctText(stat.count, stat.total, stat.sharePct),
                                                secondaryText = "(${stat.count}/${stat.total})",
                                                fraction = if (stat.total > 0 && stat.count > 0) (stat.sharePct / 100f).coerceIn(0f, 1f) else 0f,
                                                primaryColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                                barColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                                tooltip = stringResource(tier.tooltipRes)
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        ServeSpinTier.entries.forEach { tier ->
                                            val stat = distribution.byServeSpinTier.getValue(tier)
                                            val accent = serveSpinTierAccentColor(tier)
                                            Box(modifier = Modifier.weight(1f)) {
                                                MetricBarRow(
                                                    label = stringResource(tier.labelRes),
                                                    accent = accent,
                                                    primaryText = formatRatePctText(stat.count, stat.total, stat.sharePct),
                                                    secondaryText = "(${stat.count}/${stat.total})",
                                                    fraction = if (stat.total > 0 && stat.count > 0) (stat.sharePct / 100f).coerceIn(0f, 1f) else 0f,
                                                    primaryColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                                    barColor = if (stat.total > 0) accent else EttColors.TextSecondary,
                                                    tooltip = stringResource(tier.tooltipRes)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        WinRateDetailTab.STROKE_TIERS -> {
                            val allTierItems = StrokeTier.entries.map { tier ->
                                ShareRateItem(
                                    label = stringResource(tier.labelRes),
                                    accent = strokeTierAccentColor(tier),
                                    stats = distribution.byStrokeTier.getValue(tier),
                                    tooltip = stringResource(tier.tooltipRes)
                                )
                            }
                            if (isCompact) {
                                ShareRateGroup(
                                    title = stringResource(R.string.winrate_group_tier),
                                    rows = allTierItems
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        ShareRateGroup(
                                            title = stringResource(R.string.winrate_group_tier),
                                            rows = allTierItems.take(3)
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        ShareRateGroup(
                                            title = "",
                                            rows = allTierItems.drop(3)
                                        )
                                    }
                                }
                            }
                        }
                        WinRateDetailTab.RALLY_LENGTH -> {
                            val volumeRows = buildList {
                                add(
                                    ShareRateItem(
                                        label = stringResource(R.string.winrate_label_serve),
                                        accent = EttColors.Middle,
                                        stats = CategoryShareStat(distribution.serveCount, totalStrokes),
                                        tooltip = stringResource(R.string.tooltip_practice_serves)
                                    )
                                )
                                add(
                                    ShareRateItem(
                                        label = stringResource(R.string.winrate_label_rally),
                                        accent = EttColors.TextPrimary,
                                        stats = CategoryShareStat(distribution.totalRallyShots, totalStrokes),
                                        tooltip = stringResource(R.string.tooltip_rally)
                                    )
                                )
                                if (distribution.ballMachineCount > 0) {
                                    add(
                                        ShareRateItem(
                                            label = stringResource(R.string.practice_label_ball_machine),
                                            accent = EttColors.Topspin,
                                            stats = CategoryShareStat(distribution.ballMachineCount, totalStrokes),
                                            tooltip = stringResource(R.string.tooltip_practice_ball_machine)
                                        )
                                    )
                                }
                            }
                            val volumeGroup: @Composable () -> Unit = {
                                ShareRateGroup(
                                    title = stringResource(R.string.practice_group_volume),
                                    rows = volumeRows
                                )
                            }
                            val rallyLengthGroup: @Composable () -> Unit = {
                                if (distribution.totalRallies == 0) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = stringResource(R.string.practice_group_rally_length),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EttColors.TextSecondary
                                        )
                                        Text(
                                            text = stringResource(R.string.practice_empty_rallies),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = EttColors.TextSecondary
                                        )
                                    }
                                } else {
                                    ShareRateGroup(
                                        title = stringResource(R.string.practice_group_rally_length),
                                        rows = listOf(
                                            ShareRateItem(
                                                label = stringResource(R.string.practice_label_1_to_3),
                                                accent = EttColors.Middle,
                                                stats = distribution.within3Rallies,
                                                tooltip = stringResource(R.string.tooltip_practice_within_3)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.practice_label_4_to_5),
                                                accent = EttColors.Topspin,
                                                stats = distribution.fourToFiveRallies,
                                                tooltip = stringResource(R.string.tooltip_practice_4_to_5)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_6_to_9),
                                                accent = EttColors.Warning,
                                                stats = distribution.sixToNineRallies,
                                                tooltip = stringResource(R.string.tooltip_practice_6_to_9)
                                            ),
                                            ShareRateItem(
                                                label = stringResource(R.string.winrate_label_10_plus),
                                                accent = EttColors.Chop,
                                                stats = distribution.tenPlusRallies,
                                                tooltip = stringResource(R.string.tooltip_practice_10_plus)
                                            )
                                        )
                                    )
                                }
                            }
                            if (isCompact) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    volumeGroup()
                                    rallyLengthGroup()
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(modifier = Modifier.weight(1f)) { volumeGroup() }
                                    Box(modifier = Modifier.weight(1f)) { rallyLengthGroup() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Displays detailed zone cards, shot breakdown, POV switcher, and expanded per-shot winrates for a selected match.
@Composable
fun MatchDetailView(
    match: MatchSummaryRow?,
    winRates: MatchShotWinRateSummary,
    statusBanner: @Composable () -> Unit,
    isSyncing: Boolean = false,
    onSyncNow: () -> Unit = {},
    initialWinRateTab: WinRateDetailTab = WinRateDetailTab.ZONE_SPIN,
    initialMatchPov: MatchPov = MatchPov.YOU,
    scrollFraction: Float = 0f,
    showBackButton: Boolean = true,
    enablePullToRefresh: Boolean = true,
    showSyncButton: Boolean = false,
    onBack: () -> Unit,
    onShowWinRateHelp: () -> Unit,
    onToggleCollection: (() -> Unit)? = null
) {
    BackHandler(onBack = onBack)

    val datePattern = stringResource(R.string.match_detail_date_format)
    val locale = Locale.getDefault()
    val fmt = remember(datePattern, locale) { SimpleDateFormat(datePattern, locale) }
    var selectedPov by remember(match?.matchId, initialMatchPov) { mutableStateOf(initialMatchPov) }
    var selectedDoublesPlayerId by remember(match?.matchId) {
        mutableStateOf(
            match?.doublesPlayers?.firstOrNull { it.role == DoublesPlayerRole.LOCAL }?.playerId
                ?: match?.doublesPlayers?.firstOrNull()?.playerId
        )
    }
    var showScoreDialog by remember(match?.matchId) { mutableStateOf(false) }

    Scaffold(
        containerColor = EttColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EttColors.Surface)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        if (showBackButton) {
                            QuestIconButton(
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                onClick = onBack,
                                size = 36.dp
                            )
                        }
                        if (match != null) {
                            val baseModeBadge = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge)
                            val modeBadge = if (match.isDoubles) {
                                "$baseModeBadge · ${stringResource(R.string.match_doubles_badge)}"
                            } else {
                                baseModeBadge
                            }
                            Column {
                                Text(
                                    text = if (match.opponentElo != null) {
                                        stringResource(R.string.match_vs_with_elo, match.opponentName, match.opponentElo)
                                    } else {
                                        stringResource(R.string.match_vs_no_elo, match.opponentName)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EttColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${fmt.format(Date(match.startedAtMs))} · $modeBadge",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EttColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (match != null || showSyncButton) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (match != null) {
                                MatchResultCapsule(
                                    match = match,
                                    onClick = { showScoreDialog = true }
                                )
                                if (onToggleCollection != null) {
                                    QuestIconButton(
                                        icon = if (match.isCollected) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                        contentDescription = stringResource(
                                            if (match.isCollected) {
                                                R.string.cd_remove_from_collection
                                            } else {
                                                R.string.cd_add_to_collection
                                            }
                                        ),
                                        onClick = onToggleCollection,
                                        size = 36.dp,
                                        tint = if (match.isCollected) EttColors.Warning else EttColors.TextSecondary
                                    )
                                }
                            }
                            if (showSyncButton) {
                                QuestIconButton(
                                    icon = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.cd_sync),
                                    onClick = onSyncNow,
                                    enabled = !isSyncing,
                                    size = 36.dp
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = EttColors.Border)
            }
        }
    ) { innerPadding ->
        OptionalPullToRefreshContainer(
            enabled = enablePullToRefresh,
            isRefreshing = isSyncing,
            onRefresh = onSyncNow,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 1200.dp)
                        .verticalScroll(rememberPreviewableScrollState(scrollFraction))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    statusBanner()

                    if (match == null) {
                        SectionCard(
                            title = stringResource(R.string.label_no_data),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.empty_day_activity),
                                style = MaterialTheme.typography.bodySmall,
                                color = EttColors.TextSecondary
                            )
                        }
                    } else {
                        val isDoublesWithPlayers = match.isDoubles && match.doublesPlayers.isNotEmpty()
                        val selectedDoublesPlayer = if (isDoublesWithPlayers) {
                            match.doublesPlayers.firstOrNull { it.playerId == selectedDoublesPlayerId }
                                ?: match.doublesPlayers.firstOrNull { it.role == DoublesPlayerRole.LOCAL }
                                ?: match.doublesPlayers.first()
                        } else {
                            null
                        }

                        if (isDoublesWithPlayers && selectedDoublesPlayer != null) {
                            // 4-player POV switcher for doubles matches: You, Partner, Opp 1, Opp 2.
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                QuestSegmentedControl(
                                    options = match.doublesPlayers,
                                    selected = selectedDoublesPlayer,
                                    onSelect = { selectedDoublesPlayerId = it.playerId },
                                    label = { player ->
                                        val pHand = when (player.hand) {
                                            DominantHand.RIGHT.name -> stringResource(R.string.hand_right_short)
                                            DominantHand.LEFT.name -> stringResource(R.string.hand_left_short)
                                            else -> null
                                        }
                                        val rolePrefix = when (player.role) {
                                            DoublesPlayerRole.LOCAL -> stringResource(R.string.match_pov_you)
                                            DoublesPlayerRole.PARTNER -> "${stringResource(R.string.match_role_partner)}: ${player.playerName}"
                                            DoublesPlayerRole.OPPONENT_1 -> "${stringResource(R.string.match_role_opponent_1)}: ${player.playerName}"
                                            DoublesPlayerRole.OPPONENT_2 -> "${stringResource(R.string.match_role_opponent_2)}: ${player.playerName}"
                                        }
                                        if (pHand != null && player.role != DoublesPlayerRole.LOCAL) {
                                            "$rolePrefix ($pHand)"
                                        } else {
                                            rolePrefix
                                        }
                                    }
                                )
                            }
                        } else {
                            val handBadge = when (match.opponentHand) {
                                DominantHand.RIGHT.name -> stringResource(R.string.hand_right_short)
                                DominantHand.LEFT.name -> stringResource(R.string.hand_left_short)
                                else -> null
                            }
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                QuestSegmentedControl(
                                    options = MatchPov.entries,
                                    selected = selectedPov,
                                    onSelect = { selectedPov = it },
                                    label = { pov ->
                                        when (pov) {
                                            MatchPov.YOU -> stringResource(R.string.match_pov_you)
                                            MatchPov.OPPONENT -> if (handBadge != null) {
                                                stringResource(R.string.match_pov_opponent_hand, match.opponentName, handBadge)
                                            } else {
                                                stringResource(R.string.match_pov_opponent, match.opponentName)
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        val activeStats = when {
                            selectedDoublesPlayer != null -> selectedDoublesPlayer.stats
                            selectedPov == MatchPov.YOU -> match.stats
                            else -> match.opponentStats
                        }
                        val activeWinRates = when {
                            selectedDoublesPlayer != null -> selectedDoublesPlayer.winRates
                            selectedPov == MatchPov.YOU -> {
                                if (winRates.totalMatchShots > 0 || winRates.receive.totalShots > 0) winRates else match.localWinRates
                            }
                            else -> match.opponentWinRates
                        }

                        HeroZoneSummaryRow(
                            totalRally = activeStats.totalRallyShots,
                            serves = activeStats.serveCount,
                            forehand = activeStats.forehandCount,
                            middle = activeStats.middleCount,
                            backhand = activeStats.backhandCount
                        )

                        SectionCard(
                            title = stringResource(
                                R.string.activity_breakdown_title,
                                activeStats.totalRallyShots,
                                activeStats.serveCount
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ShotProfileContent(
                                forehandCount = activeStats.forehandCount,
                                middleCount = activeStats.middleCount,
                                backhandCount = activeStats.backhandCount,
                                topspinCount = activeStats.topspinCount,
                                chopCount = activeStats.chopCount,
                                flatCount = activeStats.flatCount,
                                avgSpeedMps = activeStats.avgSpeedMps,
                                maxSpeedMps = activeStats.maxSpeedMps,
                                maxTopRevPerSec = activeStats.maxTopRevPerSec,
                                maxBackRevPerSec = activeStats.maxBackRevPerSec,
                                maxSideRevPerSec = activeStats.maxSideRevPerSec,
                                showContactZoneBar = false
                            )
                        }

                        MatchShotWinRatesCard(
                            winRates = activeWinRates,
                            initialTab = initialWinRateTab,
                            showOpponentServeFault = true,
                            onShowHelp = onShowWinRateHelp
                        )
                    }
                }
            }
        }
    }

    if (showScoreDialog && match != null) {
        MatchScoreDialog(
            match = match,
            onDismiss = { showScoreDialog = false }
        )
    }
}

// Resolves the localized result badge text and semantic accent color for a match row.
@Composable
private fun resolveMatchResultBadge(match: MatchSummaryRow): Pair<String, Color> {
    if (match.isInvalid) {
        return stringResource(R.string.match_result_invalid) to EttColors.TextSecondary
    }
    val hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
    val tag = when (match.isWinner) {
        true -> if (hasSets) {
            stringResource(R.string.match_result_win_sets, match.localSetsWon, match.opponentSetsWon)
        } else {
            stringResource(R.string.match_result_win)
        }
        false -> if (hasSets) {
            stringResource(R.string.match_result_loss_sets, match.localSetsWon, match.opponentSetsWon)
        } else {
            stringResource(R.string.match_result_loss)
        }
        null -> stringResource(R.string.match_result_incomplete)
    }
    val color = when (match.isWinner) {
        true -> EttColors.Forehand
        false -> EttColors.Error
        null -> EttColors.Warning
    }
    return tag to color
}

@Composable
private fun MatchResultCapsule(
    match: MatchSummaryRow,
    onClick: (() -> Unit)? = null
) {
    val (resultTag, resultColor) = resolveMatchResultBadge(match)
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(resultColor.copy(alpha = 0.16f))
            .border(1.dp, resultColor.copy(alpha = 0.5f), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = resultTag,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = resultColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Modal dialog displaying per-set scores when tapping the Win/Loss capsule in MatchDetailView.
@Composable
fun MatchScoreDialog(
    match: MatchSummaryRow,
    onDismiss: () -> Unit
) {
    val sets = remember(match.roundScores) {
        match.roundScores
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }
    val modeBadge = stringResource(if (match.isRanked) R.string.match_ranked_badge else R.string.match_casual_badge)

    QuestModalDialog(
        title = stringResource(R.string.match_score_dialog_title),
        onDismiss = onDismiss,
        maxWidth = 420.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = if (match.opponentElo != null) {
                        stringResource(R.string.match_vs_with_elo, match.opponentName, match.opponentElo)
                    } else {
                        stringResource(R.string.match_vs_no_elo, match.opponentName)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = modeBadge,
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.TextSecondary
                )
            }
            MatchResultCapsule(match = match)
        }

        if (sets.isEmpty()) {
            Text(
                text = stringResource(R.string.match_score_empty),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sets.forEachIndexed { index, setScore ->
                    val parts = setScore.split("-", "–")
                    val localPts = parts.getOrNull(0)?.trim()?.toIntOrNull()
                    val oppPts = parts.getOrNull(1)?.trim()?.toIntOrNull()
                    val scoreColor = when {
                        localPts != null && oppPts != null && localPts > oppPts -> EttColors.Forehand
                        localPts != null && oppPts != null && localPts < oppPts -> EttColors.Error
                        else -> EttColors.TextPrimary
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EttColors.Surface)
                            .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.match_score_set_label, index + 1),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = EttColors.TextSecondary
                        )
                        Text(
                            text = setScore,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = scoreColor
                        )
                    }
                }
            }
        }
    }
}

// Renders two compact stat tiles (Speed and Peak Spin) paired with an interactive explanation tooltip.
@Composable
fun SpeedSpinMetricsRow(
    avgSpeedMps: Float,
    maxSpeedMps: Float,
    maxTopRevPerSec: Float,
    maxBackRevPerSec: Float,
    maxSideRevPerSec: Float
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 400.dp
        StatTooltipBox(
            title = stringResource(R.string.tooltip_speed_spin_title),
            description = stringResource(R.string.tooltip_speed_spin_desc)
        ) { onToggle ->
            val speedTile: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod
                        .clip(RoundedCornerShape(10.dp))
                        .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.metric_speed_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary
                    )
                    Text(
                        text = stringResource(R.string.metric_speed_value, avgSpeedMps, maxSpeedMps),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val spinTile: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod
                        .clip(RoundedCornerShape(10.dp))
                        .background(EttColors.SurfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, EttColors.Border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.metric_spin_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.metric_spin_top, maxTopRevPerSec),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Topspin
                        )
                        Text(
                            text = stringResource(R.string.metric_spin_back, maxBackRevPerSec),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Chop
                        )
                        Text(
                            text = stringResource(R.string.metric_spin_side, maxSideRevPerSec),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Middle
                        )
                    }
                }
            }
            if (isCompact) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggle),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedTile(Modifier.fillMaxWidth())
                    spinTile(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggle),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    speedTile(Modifier.weight(1f))
                    spinTile(Modifier.weight(1.25f))
                }
            }
        }
    }
}

// Renders a prominent numeric counter card for Total Rally or Contact Zones (FH Side, Middle, BH Side).
@Composable
fun HeroCounterCard(
    title: String,
    count: Int,
    accent: Color,
    tooltip: String,
    modifier: Modifier = Modifier,
    pct: Float? = null,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    progress: Float? = null
) {
    val borderColor = if (progress != null) accent.copy(alpha = 0.42f) else EttColors.Border
    val titleColor = if (progress != null) accent else EttColors.TextSecondary

    StatTooltipBox(
        title = title,
        description = tooltip,
        modifier = modifier
    ) { onToggle ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(EttColors.Surface)
                .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = count.toString(),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = EttColors.TextPrimary,
                    maxLines = 1
                )
                if (pct != null) {
                    Text(
                        text = "${pct.roundToInt()}%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }

            if (progress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(EttColors.SurfaceVariant)
                ) {
                    if (progress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(accent)
                        )
                    }
                }
            } else if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = EttColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// Reusable bordered dark surface card container with a header title, optional inline accessory, and trailing slot.
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    titleAccessory: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = EttColors.TextPrimary
                )
                titleAccessory?.invoke()
            }
            trailing?.invoke()
        }
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

// Compact 4-tier heatmap legend + selected indicator for MonthCalendarChart header.
@Composable
fun CalendarLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = stringResource(R.string.calendar_legend_less),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextSecondary,
                maxLines = 1,
                softWrap = false
            )
            listOf(
                EttColors.SurfaceVariant,
                EttColors.Forehand.copy(alpha = 0.20f),
                EttColors.Forehand.copy(alpha = 0.42f),
                EttColors.Forehand.copy(alpha = 0.68f)
            ).forEach { swatchColor ->
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(swatchColor)
                )
            }
            Text(
                text = stringResource(R.string.calendar_legend_more),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EttColors.SurfaceVariant)
                    .border(1.dp, Color.White, RoundedCornerShape(2.dp))
            )
            Text(
                text = stringResource(R.string.calendar_legend_selected),
                style = MaterialTheme.typography.labelSmall,
                color = EttColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun localizedWingName(wingName: String): String = when (wingName) {
    Wing.FOREHAND.name -> stringResource(R.string.wing_forehand)
    Wing.BACKHAND.name -> stringResource(R.string.wing_backhand)
    Wing.MIDDLE.name -> stringResource(R.string.wing_middle)
    else -> wingName
}
