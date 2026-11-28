package com.ettcounter.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ettcounter.app.R
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.ui.theme.EttColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// Displays troubleshooting instructions and a retry action when the ETT HTTP server is offline or empty.
@Composable
fun SetupDiagnosticsCard(
    connectionState: ServerConnectionState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isUnreachable = connectionState is ServerConnectionState.Unreachable
    val title = stringResource(
        if (isUnreachable) R.string.diag_title_unreachable else R.string.diag_title_no_logs
    )
    val detail = stringResource(
        if (isUnreachable) R.string.diag_detail_unreachable else R.string.diag_detail_no_logs
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(EttColors.Warning.copy(alpha = 0.12f))
            .border(1.dp, EttColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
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
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = EttColors.TextPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StepPill(
                label = stringResource(R.string.diag_step_logging_label),
                path = stringResource(R.string.diag_step_logging_path),
                modifier = Modifier.weight(1f)
            )
            StepPill(
                label = stringResource(R.string.diag_step_sharing_label),
                path = stringResource(R.string.diag_step_sharing_path),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// Renders a single labeled setup instruction pill inside the diagnostics card.
@Composable
private fun StepPill(label: String, path: String, modifier: Modifier = Modifier) {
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

    TooltipBox(
        positionProvider = TooltipDefaults.rememberRichTooltipPositionProvider(),
        state = tooltipState,
        modifier = modifier,
        tooltip = {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0B1220))
                    .border(1.dp, EttColors.Middle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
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

// Renders a horizontal proportional stacked bar with a color-coded legend and optional stat tooltips.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackedRatioBar(
    segments: List<RatioSegment>,
    modifier: Modifier = Modifier
) {
    val total = segments.sumOf { it.count }.coerceAtLeast(1)
    val hasData = segments.sumOf { it.count } > 0

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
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
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            segments.forEach { segment ->
                val pct = if (hasData) (segment.count * 100f / total) else 0f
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
                        if (segment.tooltip != null) {
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                                contentDescription = null,
                                tint = EttColors.TextSecondary.copy(alpha = 0.7f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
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

// Renders an interactive stacked bar chart of forehand/middle/backhand counts across periods.
@Composable
fun PeriodStackedBarChart(
    items: List<PeriodCountStats>,
    selectedKey: String?,
    onSelectPeriod: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayItems = items.takeLast(14)
    val maxTotal = displayItems.maxOfOrNull { it.totalRallyShots }?.coerceAtLeast(1) ?: 1

    if (displayItems.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(EttColors.SurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.empty_chart_history),
                style = MaterialTheme.typography.bodySmall,
                color = EttColors.TextSecondary
            )
        }
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.65f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        displayItems.forEach { item ->
            val isSelected = item.periodKey == selectedKey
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
                    text = item.totalRallyShots.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) EttColors.TextPrimary else EttColors.TextSecondary,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(4.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .weight(1f)
                ) {
                    val ratio = item.totalRallyShots.toFloat() / maxTotal.toFloat()
                    val totalBarH = (size.height * ratio).coerceAtLeast(4f)
                    val topY = size.height - totalBarH
                    val fhFrac = if (item.totalRallyShots > 0) {
                        item.forehandCount.toFloat() / item.totalRallyShots
                    } else 0f
                    val bhFrac = if (item.totalRallyShots > 0) {
                        item.backhandCount.toFloat() / item.totalRallyShots
                    } else 0f

                    val fhH = totalBarH * fhFrac
                    val bhH = totalBarH * bhFrac
                    val midH = (totalBarH - fhH - bhH).coerceAtLeast(0f)

                    // Bottom: Forehand, Middle: Middle, Top: Backhand
                    if (bhH > 0f) {
                        drawRoundRect(
                            color = EttColors.Backhand,
                            topLeft = Offset(0f, topY),
                            size = Size(size.width, bhH),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                    if (midH > 0f) {
                        drawRect(
                            color = EttColors.Middle,
                            topLeft = Offset(0f, topY + bhH),
                            size = Size(size.width, midH)
                        )
                    }
                    if (fhH > 0f) {
                        drawRoundRect(
                            color = EttColors.Forehand,
                            topLeft = Offset(0f, topY + bhH + midH),
                            size = Size(size.width, fhH),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = shortPeriodLabel(item.periodKey),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (displayItems.size > 8) 9.sp else 11.sp
                    ),
                    color = if (isSelected) EttColors.Middle else EttColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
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

// Formats daily rally shot totals compactly for calendar cell labels without text overflow.
internal fun formatCompactShotCount(count: Int): String {
    if (count < 1000) return count.toString()
    if (count >= 9950) return "${(count + 500) / 1000}K"
    return String.format(Locale.US, "%.1fK", count / 1000f)
}

// Renders an interactive Sunday-first month calendar highlighting active days and daily shot volume.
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

    var displayedMonth by remember {
        mutableStateOf(selectedDate?.let { YearMonth.from(it) } ?: maxAllowedMonth)
    }

    LaunchedEffect(selectedDate) {
        if (selectedDate != null) {
            displayedMonth = YearMonth.from(selectedDate)
        }
    }

    val monthFormatPattern = stringResource(R.string.calendar_month_format)
    val locale = Locale.getDefault()
    val monthFormatter = remember(monthFormatPattern, locale) {
        DateTimeFormatter.ofPattern(monthFormatPattern, locale)
    }
    val weekdays = stringArrayResource(R.array.calendar_weekdays)
    val gridSpec = remember(displayedMonth) { buildMonthCalendarGridSpec(displayedMonth) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EttColors.SurfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Month navigation header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val canGoPrev = displayedMonth.isAfter(minAllowedMonth)
            IconButton(
                onClick = { displayedMonth = displayedMonth.minusMonths(1) },
                enabled = canGoPrev,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(EttColors.SurfaceVariant)
                    .border(
                        width = 1.dp,
                        color = if (canGoPrev) EttColors.Border else EttColors.Border.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.cd_previous_month),
                    tint = if (canGoPrev) EttColors.TextPrimary else EttColors.TextSecondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = displayedMonth.format(monthFormatter),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = EttColors.TextPrimary,
                maxLines = 1,
                softWrap = false
            )

            val canGoNext = displayedMonth.isBefore(maxAllowedMonth)
            IconButton(
                onClick = { displayedMonth = displayedMonth.plusMonths(1) },
                enabled = canGoNext,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(EttColors.SurfaceVariant)
                    .border(
                        width = 1.dp,
                        color = if (canGoNext) EttColors.Border else EttColors.Border.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.cd_next_month),
                    tint = if (canGoNext) EttColors.TextPrimary else EttColors.TextSecondary.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Weekday headers (Sunday -> Saturday)
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdays.forEach { dayName ->
                Text(
                    text = dayName,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        letterSpacing = 0.5.sp
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = EttColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Day rows
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (week in 0 until gridSpec.weekCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    for (dow in 0 until 7) {
                        val cellIndex = week * 7 + dow
                        val dayNum = cellIndex - gridSpec.leadingEmptyCells + 1
                        if (dayNum < 1 || dayNum > gridSpec.daysInMonth) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            val date = displayedMonth.atDay(dayNum)
                            val dayStats = statsByDate[date]
                            val isSelected = selectedDate == date
                            val isToday = todayDate == date
                            CalendarDayCell(
                                dayNumber = dayNum,
                                stats = dayStats,
                                isSelected = isSelected,
                                isToday = isToday,
                                onClick = if (dayStats != null) {
                                    { onSelectPeriod(dayStats.periodKey) }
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

// Renders a single day cell inside MonthCalendarChart with active/selected states and compact shot count.
@Composable
private fun CalendarDayCell(
    dayNumber: Int,
    stats: PeriodCountStats?,
    isSelected: Boolean,
    isToday: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val hasActivity = stats != null
    val cellModifier = modifier
        .clip(RoundedCornerShape(8.dp))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 2.dp)

    Column(
        modifier = cellModifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                isSelected -> {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, EttColors.TextPrimary.copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(EttColors.Middle),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dayNumber.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = EttColors.Background,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                hasActivity -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(EttColors.Middle.copy(alpha = 0.22f))
                            .border(1.dp, EttColors.Middle.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = dayNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = EttColors.TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                isToday -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .border(1.dp, EttColors.Border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = dayNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = EttColors.TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                else -> {
                    Text(
                        text = dayNumber.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = EttColors.TextSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Box(
            modifier = Modifier.height(13.dp),
            contentAlignment = Alignment.Center
        ) {
            if (stats != null) {
                Text(
                    text = formatCompactShotCount(stats.totalRallyShots),
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) EttColors.TextPrimary else EttColors.Middle,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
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
