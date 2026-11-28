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
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ettcounter.app.R
import com.ettcounter.app.data.db.PeriodCountStats
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.ui.theme.EttColors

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
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) EttColors.Middle else EttColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

// Shortens a period bucket key (date, ISO week, or month) for compact chart axis labels.
private fun shortPeriodLabel(key: String): String {
    return when {
        key.length == 10 && key[4] == '-' -> key.substring(5) // MM-DD
        key.contains("-W") -> key.substringAfter("-")         // W48
        key.length == 7 && key[4] == '-' -> key.substring(2)  // YY-MM
        else -> key
    }
}
