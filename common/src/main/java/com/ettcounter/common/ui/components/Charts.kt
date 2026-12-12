package com.ettcounter.common.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ettcounter.common.R
import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.data.db.computeNormalizedPercentages
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.sync.QuestDiscoveryState
import com.ettcounter.common.ui.theme.EttColors
import com.ettcounter.common.util.TimeBucketFormatter
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// Displays troubleshooting instructions, a retry action, and an optional manual Wi-Fi re-scan button.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupDiagnosticsCard(
    connectionState: ServerConnectionState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    remoteEndpoint: String? = null,
    discoveryState: QuestDiscoveryState = QuestDiscoveryState.Idle,
    onRescan: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val isUnreachable = connectionState is ServerConnectionState.Unreachable
    val scanFeedbackText = when (discoveryState) {
        QuestDiscoveryState.NotFound -> stringResource(R.string.discovery_not_found)
        QuestDiscoveryState.NoWifiNetwork -> stringResource(R.string.discovery_no_wifi)
        else -> null
    }
    val title = if (remoteEndpoint != null) {
        stringResource(
            if (isUnreachable) R.string.diag_title_remote_unreachable else R.string.diag_title_remote_no_logs,
            remoteEndpoint
        )
    } else {
        stringResource(
            if (isUnreachable) R.string.diag_title_unreachable else R.string.diag_title_no_logs
        )
    }
    val detail = if (remoteEndpoint != null) {
        stringResource(
            if (isUnreachable) R.string.diag_detail_remote_unreachable else R.string.diag_detail_remote_no_logs,
            remoteEndpoint
        )
    } else {
        stringResource(
            if (isUnreachable) R.string.diag_detail_unreachable else R.string.diag_detail_no_logs
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isCompact = maxWidth < 520.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(EttColors.Warning.copy(alpha = 0.12f))
                .border(1.dp, EttColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isCompact) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = EttColors.Warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Warning
                        )
                    }
                    if (onDismiss != null) {
                        QuestIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            onClick = onDismiss,
                            size = 30.dp
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = EttColors.Warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.Warning
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isUnreachable && onRescan != null) {
                            QuestPillButton(
                                text = stringResource(R.string.action_rescan),
                                onClick = onRescan,
                                variant = QuestButtonVariant.Secondary
                            )
                        }
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EttColors.Warning,
                                contentColor = Color(0xFF1E293B)
                            )
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_retry), fontWeight = FontWeight.SemiBold)
                        }
                        if (onDismiss != null) {
                            QuestIconButton(
                                icon = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                onClick = onDismiss,
                                size = 30.dp
                            )
                        }
                    }
                }
            }

            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextPrimary
            )

            if (scanFeedbackText != null) {
                Text(
                    text = scanFeedbackText,
                    style = MaterialTheme.typography.bodySmall,
                    color = EttColors.Error
                )
            }

            if (isCompact) {
                ConnectionStepPills(
                    includeNetworkStep = remoteEndpoint != null,
                    isCompact = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isUnreachable && onRescan != null) {
                        QuestPillButton(
                            text = stringResource(R.string.action_rescan),
                            onClick = onRescan,
                            variant = QuestButtonVariant.Secondary
                        )
                    }
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EttColors.Warning,
                            contentColor = Color(0xFF1E293B)
                        )
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_retry), fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                ConnectionStepPills(
                    includeNetworkStep = remoteEndpoint != null,
                    isCompact = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// Renders the concise 2-step (local Quest) or 3-step (remote phone/tablet) ETT connection checklist.
@Composable
fun ConnectionStepPills(
    includeNetworkStep: Boolean,
    isCompact: Boolean,
    modifier: Modifier = Modifier
) {
    if (isCompact) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StepPill(
                label = stringResource(R.string.diag_step_logging_label),
                path = stringResource(R.string.diag_step_logging_path),
                modifier = Modifier.fillMaxWidth()
            )
            StepPill(
                label = stringResource(R.string.diag_step_sharing_label),
                path = stringResource(R.string.diag_step_sharing_path),
                modifier = Modifier.fillMaxWidth()
            )
            if (includeNetworkStep) {
                StepPill(
                    label = stringResource(R.string.diag_step_wifi_label),
                    path = stringResource(R.string.diag_step_wifi_path),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        Row(
            modifier = modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StepPill(
                label = stringResource(R.string.diag_step_logging_label),
                path = stringResource(R.string.diag_step_logging_path),
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            StepPill(
                label = stringResource(R.string.diag_step_sharing_label),
                path = stringResource(R.string.diag_step_sharing_path),
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            if (includeNetworkStep) {
                StepPill(
                    label = stringResource(R.string.diag_step_wifi_label),
                    path = stringResource(R.string.diag_step_wifi_path),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

// Renders a single labeled setup instruction pill inside diagnostics and Quest IP setup cards.
@Composable
fun StepPill(label: String, path: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(EttColors.Surface)
            .border(1.dp, EttColors.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = EttColors.TextPrimary
        )
        Text(
            text = path,
            style = MaterialTheme.typography.bodySmall,
            color = EttColors.Middle
        )
    }
}

// Segment item rendered in StackedRatioBar with optional interactive tooltip text.
data class RatioSegment(
    // Short display label for the legend.
    val name: String,
    // Shot count for this segment.
    val count: Int,
    // Accent color for the bar slice and legend dot.
    val color: Color,
    // Optional tooltip explanation shown on tap, hover, or long-press.
    val tooltip: String? = null
)

// Wraps a stat UI element with an interactive Material 3 tooltip supporting tap, hover, and long-press.
// Wraps TooltipBox inside a Box so parent layout modifiers (such as RowScope.weight) apply reliably.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatTooltipBox(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable (onToggle: () -> Unit) -> Unit
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()

    Box(modifier = modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
            state = tooltipState,
            tooltip = {
                Column(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(EttColors.ModalSurface)
                        .border(1.dp, EttColors.GlassBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = EttColors.Middle
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = EttColors.TextPrimary
                    )
                }
            }
        ) {
            content {
                scope.launch {
                    if (tooltipState.isVisible) {
                        tooltipState.dismiss()
                    } else {
                        tooltipState.show()
                    }
                }
            }
        }
    }
}

// Renders a horizontal proportional stacked bar with a color-coded legend and optional stat tooltips.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackedRatioBar(
    segments: List<RatioSegment>,
    modifier: Modifier = Modifier
) {
    val total = segments.sumOf { it.count }.coerceAtLeast(1)
    val hasData = segments.sumOf { it.count } > 0

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(EttColors.SurfaceVariant)
        ) {
            if (hasData) {
                segments.forEach { segment ->
                    if (segment.count > 0) {
                        Box(
                            modifier = Modifier
                                .weight(segment.count.toFloat() / total.toFloat())
                                .fillMaxHeight()
                                .background(segment.color)
                        )
                    }
                }
            }
        }
        val normalizedPcts = computeNormalizedPercentages(segments.map { it.count })
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            segments.forEachIndexed { index, segment ->
                val pct = normalizedPcts.getOrElse(index) { 0 }
                val legendRow: @Composable (Modifier) -> Unit = { rowModifier ->
                    Row(
                        modifier = rowModifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(segment.color)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.ratio_segment_format, segment.name, segment.count, pct),
                            style = MaterialTheme.typography.labelMedium,
                            color = EttColors.TextSecondary
                        )
                    }
                }
                if (segment.tooltip != null) {
                    StatTooltipBox(
                        title = segment.name,
                        description = segment.tooltip
                    ) { onToggle ->
                        legendRow(
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onToggle)
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        )
                    }
                } else {
                    legendRow(Modifier)
                }
            }
        }
    }
}

private const val BAR_PAGE_SIZE = 7
private const val MIN_SEVEN_BAR_PAGES = 12

private fun zeroPeriodCountStats(periodKey: String): PeriodCountStats = PeriodCountStats(
    periodKey = periodKey,
    totalRallyShots = 0,
    forehandCount = 0,
    backhandCount = 0,
    middleCount = 0,
    serveCount = 0,
    topspinCount = 0,
    chopCount = 0,
    flatCount = 0,
    matchCount = 0,
    activeDaysCount = 0,
    avgSpeedMps = 0f,
    maxSpeedMps = 0f,
    maxTopRevPerSec = 0f,
    maxBackRevPerSec = 0f,
    maxSideRevPerSec = 0f
)

// Builds chronological 7-bar pages (including zero-shot periods) ordered oldest page -> newest page.
internal fun buildSevenBarPages(
    granularity: PeriodGranularity,
    items: List<PeriodCountStats>,
    selectedKey: String?,
    referenceDate: LocalDate = LocalDate.now()
): List<List<PeriodCountStats>> {
    val byKey = items.associateBy { it.periodKey }
    val currentKey = TimeBucketFormatter.currentPeriodKey(granularity, referenceDate)
    val latestKey = listOfNotNull(
        currentKey,
        items.maxOfOrNull { it.periodKey },
        selectedKey
    ).maxOrNull() ?: currentKey
    val earliestCandidate = listOfNotNull(
        items.minOfOrNull { it.periodKey },
        selectedKey
    ).minOrNull() ?: latestKey

    val pagesNewestFirst = mutableListOf<List<PeriodCountStats>>()
    var pageEndKey = latestKey
    var pageCount = 0
    while (pageCount < MIN_SEVEN_BAR_PAGES || pageEndKey >= earliestCandidate) {
        val pageKeys = (0 until BAR_PAGE_SIZE).mapNotNull { offset ->
            TimeBucketFormatter.stepPeriodKey(granularity, pageEndKey, -(BAR_PAGE_SIZE - 1 - offset))
        }
        if (pageKeys.isEmpty()) break
        pagesNewestFirst.add(pageKeys.map { key -> byKey[key] ?: zeroPeriodCountStats(key) })
        pageCount++
        val prevEnd = TimeBucketFormatter.stepPeriodKey(granularity, pageKeys.first(), -1) ?: break
        if (prevEnd >= pageEndKey) break
        pageEndKey = prevEnd
        if (pageCount >= 200) break
    }
    return pagesNewestFirst.reversed()
}

// Renders an interactive swipeable 7-bar stacked chart of forehand/middle/backhand/serve counts across periods.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodStackedBarChart(
    granularity: PeriodGranularity,
    items: List<PeriodCountStats>,
    selectedKey: String?,
    onSelectPeriod: (String) -> Unit,
    modifier: Modifier = Modifier,
    referenceDate: LocalDate = if (LocalInspectionMode.current || LocalInlineModalOverlay.current) {
        LocalDate.of(2026, 11, 28)
    } else {
        LocalDate.now()
    }
) {
    val pages = remember(granularity, items, selectedKey, referenceDate) {
        buildSevenBarPages(
            granularity = granularity,
            items = items,
            selectedKey = selectedKey,
            referenceDate = referenceDate
        )
    }
    val maxTotal = remember(items) {
        (items.maxOfOrNull { it.totalShots } ?: 0).coerceAtLeast(1)
    }
    val targetPageForSelected = remember(pages, selectedKey) {
        if (selectedKey == null) {
            (pages.size - 1).coerceAtLeast(0)
        } else {
            val found = pages.indexOfFirst { page -> page.any { it.periodKey == selectedKey } }
            if (found >= 0) found else (pages.size - 1).coerceAtLeast(0)
        }
    }
    val pagerState = rememberPagerState(
        initialPage = targetPageForSelected,
        pageCount = { pages.size }
    )

    LaunchedEffect(selectedKey, targetPageForSelected) {
        if (selectedKey != null && targetPageForSelected in pages.indices && pagerState.currentPage != targetPageForSelected) {
            pagerState.animateScrollToPage(targetPageForSelected)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant.copy(alpha = 0.65f))
        ) { pageIndex ->
            val displayItems = pages[pageIndex]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                displayItems.forEach { item ->
                    val isSelected = item.periodKey == selectedKey
                    val hasShots = item.totalShots > 0
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isSelected) EttColors.Middle.copy(alpha = 0.14f) else Color.Transparent
                            )
                            .clickable { onSelectPeriod(item.periodKey) }
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Text(
                            text = formatCompactShotCount(item.totalShots),
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isSelected -> EttColors.TextPrimary
                                hasShots -> EttColors.TextSecondary
                                else -> EttColors.TextSecondary.copy(alpha = 0.55f)
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .weight(1f)
                        ) {
                            if (!hasShots) {
                                val stubH = 4f
                                drawRoundRect(
                                    color = EttColors.Border,
                                    topLeft = Offset(0f, size.height - stubH),
                                    size = Size(size.width, stubH),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            } else {
                                val ratio = item.totalShots.toFloat() / maxTotal.toFloat()
                                val totalBarH = (size.height * ratio).coerceAtLeast(4f)
                                val topY = size.height - totalBarH
                                val denom = item.totalShots.toFloat()
                                val serveH = totalBarH * (item.serveCount.toFloat() / denom)
                                val fhH = totalBarH * (item.forehandCount.toFloat() / denom)
                                val bhH = totalBarH * (item.backhandCount.toFloat() / denom)
                                val midH = (totalBarH - serveH - fhH - bhH).coerceAtLeast(0f)

                                // Bottom: Forehand, Middle: Middle, Upper-Mid: Backhand, Top: Serve
                                if (serveH > 0f) {
                                    drawRoundRect(
                                        color = EttColors.Flat,
                                        topLeft = Offset(0f, topY),
                                        size = Size(size.width, serveH),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                }
                                if (bhH > 0f) {
                                    drawRect(
                                        color = EttColors.Backhand,
                                        topLeft = Offset(0f, topY + serveH),
                                        size = Size(size.width, bhH)
                                    )
                                }
                                if (midH > 0f) {
                                    drawRect(
                                        color = EttColors.Middle,
                                        topLeft = Offset(0f, topY + serveH + bhH),
                                        size = Size(size.width, midH)
                                    )
                                }
                                if (fhH > 0f) {
                                    drawRoundRect(
                                        color = EttColors.Forehand,
                                        topLeft = Offset(0f, topY + serveH + bhH + midH),
                                        size = Size(size.width, fhH),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = shortPeriodLabel(item.periodKey),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = when {
                                isSelected -> EttColors.Middle
                                hasShots -> EttColors.TextSecondary
                                else -> EttColors.TextSecondary.copy(alpha = 0.65f)
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                stringResource(R.string.wing_fh_short) to EttColors.Forehand,
                stringResource(R.string.wing_mid_short) to EttColors.Middle,
                stringResource(R.string.wing_bh_short) to EttColors.Backhand,
                stringResource(R.string.period_badge_serves) to EttColors.Flat
            ).forEach { (label, color) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = EttColors.TextSecondary
                    )
                }
            }
        }
    }
}

// Grid geometry derived for a Sunday-first month calendar display.
internal data class MonthCalendarGridSpec(
    val leadingEmptyCells: Int,
    val daysInMonth: Int,
    val weekCount: Int
)

// Computes leading empty cells, day count, and week row count for a Sunday-first calendar grid.
internal fun buildMonthCalendarGridSpec(month: YearMonth): MonthCalendarGridSpec {
    val leadingEmpty = month.atDay(1).dayOfWeek.value % 7
    val daysInMonth = month.lengthOfMonth()
    val weekCount = (leadingEmpty + daysInMonth + 6) / 7
    return MonthCalendarGridSpec(
        leadingEmptyCells = leadingEmpty,
        daysInMonth = daysInMonth,
        weekCount = weekCount
    )
}

// Computes a 0..3 relative heatmap intensity tier for a day's rally shot volume within its month.
internal fun computeCalendarHeatLevel(shots: Int, maxMonthShots: Int): Int {
    if (shots <= 0 || maxMonthShots <= 0) return 0
    val ratio = shots.toFloat() / maxMonthShots.toFloat()
    return when {
        ratio <= 0.33f -> 1
        ratio <= 0.66f -> 2
        else -> 3
    }
}

// Formats daily rally shot totals compactly for calendar cell labels without text overflow.
internal fun formatCompactShotCount(count: Int): String {
    if (count < 1000) return count.toString()
    if (count >= 9950) return "${(count + 500) / 1000}K"
    return String.format(Locale.US, "%.1fK", count / 1000f)
}

// Builds ordered YearMonth list from minMonth through maxMonth inclusive for swipeable calendar paging.
internal fun buildCalendarMonths(minMonth: YearMonth, maxMonth: YearMonth): List<YearMonth> {
    if (maxMonth.isBefore(minMonth)) return listOf(maxMonth)
    val months = mutableListOf<YearMonth>()
    var cursor = minMonth
    while (!cursor.isAfter(maxMonth)) {
        months.add(cursor)
        cursor = cursor.plusMonths(1)
    }
    return months
}

// Renders a horizontally scrollable Sunday-first month heatmap calendar highlighting active volume and selected day.
@Composable
fun MonthCalendarChart(
    items: List<PeriodCountStats>,
    selectedKey: String?,
    onSelectPeriod: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val statsByDate = remember(items) {
        items.mapNotNull { item ->
            runCatching { LocalDate.parse(item.periodKey) to item }.getOrNull()
        }.toMap()
    }
    val selectedDate = remember(selectedKey) {
        selectedKey?.let { key -> runCatching { LocalDate.parse(key) }.getOrNull() }
    }
    val todayDate = remember { LocalDate.now() }
    val latestDataMonth = remember(statsByDate) {
        statsByDate.keys.maxOrNull()?.let { YearMonth.from(it) }
    }
    val minAllowedMonth = remember { YearMonth.of(2020, 1) }
    val maxAllowedMonth = remember(latestDataMonth, todayDate) {
        val currentMonth = YearMonth.from(todayDate)
        if (latestDataMonth != null && latestDataMonth.isAfter(currentMonth)) latestDataMonth else currentMonth
    }
    val months = remember(minAllowedMonth, maxAllowedMonth) {
        buildCalendarMonths(minAllowedMonth, maxAllowedMonth)
    }
    val initialMonth = remember(selectedDate, minAllowedMonth, maxAllowedMonth) {
        val target = selectedDate?.let { YearMonth.from(it) } ?: maxAllowedMonth
        when {
            target.isBefore(minAllowedMonth) -> minAllowedMonth
            target.isAfter(maxAllowedMonth) -> maxAllowedMonth
            else -> target
        }
    }
    val initialPage = remember(months, initialMonth) {
        months.indexOf(initialMonth).let { if (it >= 0) it else months.lastIndex }
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { months.size }
    )
    val coroutineScope = rememberCoroutineScope()
    val displayedMonth = months.getOrElse(pagerState.currentPage) { maxAllowedMonth }

    LaunchedEffect(selectedDate, months) {
        if (selectedDate != null) {
            val targetIdx = months.indexOf(YearMonth.from(selectedDate))
            if (targetIdx >= 0 && targetIdx != pagerState.currentPage) {
                pagerState.animateScrollToPage(targetIdx)
            }
        }
    }

    val monthFormatPattern = stringResource(R.string.calendar_month_format)
    val locale = Locale.getDefault()
    val monthFormatter = remember(monthFormatPattern, locale) {
        DateTimeFormatter.ofPattern(monthFormatPattern, locale)
    }
    val weekdays = stringArrayResource(R.array.calendar_weekdays)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Month navigation header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val canGoPrev = pagerState.currentPage > 0
            QuestIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.cd_previous_month),
                onClick = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                    }
                },
                enabled = canGoPrev,
                size = 28.dp
            )

            Text(
                text = displayedMonth.format(monthFormatter),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )

            val canGoNext = pagerState.currentPage < months.lastIndex
            QuestIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_next_month),
                onClick = {
                    coroutineScope.launch {
                        pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(months.lastIndex))
                    }
                },
                enabled = canGoNext,
                size = 28.dp
            )
        }

        // Weekday headers (Sunday -> Saturday)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            weekdays.forEach { dayName ->
                Text(
                    text = dayName,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        letterSpacing = 0.4.sp
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = EttColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Horizontally swipeable month heatmap grid (fixed 6-row height prevents jumps across months)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(171.dp),
            verticalAlignment = Alignment.Top
        ) { pageIndex ->
            val pageMonth = months[pageIndex]
            val gridSpec = remember(pageMonth) { buildMonthCalendarGridSpec(pageMonth) }
            val maxMonthShots = remember(pageMonth, statsByDate) {
                (1..pageMonth.lengthOfMonth()).maxOfOrNull { day ->
                    statsByDate[pageMonth.atDay(day)]?.totalShots ?: 0
                } ?: 0
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                for (week in 0 until gridSpec.weekCount) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (dow in 0 until 7) {
                            val cellIndex = week * 7 + dow
                            val dayNum = cellIndex - gridSpec.leadingEmptyCells + 1
                            if (dayNum < 1 || dayNum > gridSpec.daysInMonth) {
                                Spacer(modifier = Modifier.weight(1f).height(26.dp))
                            } else {
                                val date = pageMonth.atDay(dayNum)
                                val dayStats = statsByDate[date]
                                val isSelected = selectedDate == date
                                val isToday = todayDate == date
                                val heatLevel = computeCalendarHeatLevel(
                                    shots = dayStats?.totalShots ?: 0,
                                    maxMonthShots = maxMonthShots
                                )
                                CalendarDayCell(
                                    dayNumber = dayNum,
                                    heatLevel = heatLevel,
                                    isSelected = isSelected,
                                    isToday = isToday,
                                    onClick = if (dayStats != null || isToday) {
                                        {
                                            onSelectPeriod(
                                                dayStats?.periodKey ?: TimeBucketFormatter.fromLocalDate(date).localDate
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Renders a single 26dp heatmap day tile inside MonthCalendarChart.
@Composable
private fun CalendarDayCell(
    dayNumber: Int,
    heatLevel: Int,
    isSelected: Boolean,
    isToday: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        heatLevel == 1 -> EttColors.Forehand.copy(alpha = 0.20f)
        heatLevel == 2 -> EttColors.Forehand.copy(alpha = 0.42f)
        heatLevel >= 3 -> EttColors.Forehand.copy(alpha = 0.68f)
        else -> Color.Transparent
    }
    val borderColor = when {
        isSelected -> Color.White
        heatLevel == 1 -> EttColors.Forehand.copy(alpha = 0.35f)
        heatLevel == 2 -> EttColors.Forehand.copy(alpha = 0.55f)
        heatLevel >= 3 -> EttColors.Forehand.copy(alpha = 0.85f)
        isToday -> EttColors.Border
        else -> null
    }
    val textColor = when {
        isSelected || heatLevel > 0 || isToday -> EttColors.TextPrimary
        else -> EttColors.TextSecondary.copy(alpha = 0.5f)
    }

    Box(
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(6.dp)
                    )
                } else {
                    Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = dayNumber.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = when {
                isSelected -> FontWeight.ExtraBold
                heatLevel > 0 -> FontWeight.Bold
                else -> FontWeight.Medium
            },
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

// Shortens a period bucket key (date, ISO week, or month) for compact chart axis labels.
private fun shortPeriodLabel(key: String): String {
    return when {
        key.length == 10 && key[4] == '-' -> {
            val month = key.substring(5, 7).toIntOrNull() ?: key.substring(5, 7)
            val day = key.substring(8, 10).toIntOrNull() ?: key.substring(8, 10)
            "$month/$day"
        }
        key.contains("-W") -> key.substringAfter("-")         // W48
        key.length == 7 && key[4] == '-' -> key.substring(2)  // YY-MM
        else -> key
    }
}
