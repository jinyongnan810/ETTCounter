package com.ettcounter.common.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ettcounter.common.R
import com.ettcounter.common.ui.theme.EttColors

// Visual variants for Meta Quest-styled pill action buttons.
enum class QuestButtonVariant {
    Primary,
    Accent,
    Secondary,
    DestructiveTonal,
    DestructiveSolid
}

// Horizon OS style segmented pill switcher without Android filter-chip checkmarks.
@Composable
fun <T> QuestSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(EttColors.SurfaceVariant)
            .border(1.dp, EttColors.Border, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier
                                .background(EttColors.Middle.copy(alpha = 0.22f))
                                .border(1.dp, EttColors.Middle.copy(alpha = 0.65f), CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) EttColors.TextPrimary else EttColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// Circular subtle-filled icon button sized for VR laser-pointer targeting.
@Composable
fun QuestIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 38.dp,
    tint: Color = EttColors.TextPrimary
) {
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(EttColors.SurfaceVariant)
            .border(1.dp, EttColors.Border, CircleShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

// Pill-shaped Horizon OS action button supporting primary, accent, tonal, and destructive variants.
@Composable
fun QuestPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    variant: QuestButtonVariant = QuestButtonVariant.Primary
) {
    val containerColor: Color
    val contentColor: Color
    val borderColor: Color?

    when (variant) {
        QuestButtonVariant.Primary -> {
            containerColor = EttColors.Forehand
            contentColor = Color(0xFF052E16)
            borderColor = null
        }
        QuestButtonVariant.Accent -> {
            containerColor = EttColors.Middle.copy(alpha = 0.2f)
            contentColor = EttColors.Middle
            borderColor = EttColors.Middle.copy(alpha = 0.6f)
        }
        QuestButtonVariant.Secondary -> {
            containerColor = EttColors.SurfaceVariant
            contentColor = EttColors.TextPrimary
            borderColor = EttColors.Border
        }
        QuestButtonVariant.DestructiveTonal -> {
            containerColor = EttColors.Error.copy(alpha = 0.14f)
            contentColor = EttColors.Error
            borderColor = EttColors.Error.copy(alpha = 0.5f)
        }
        QuestButtonVariant.DestructiveSolid -> {
            containerColor = EttColors.Error
            contentColor = Color.White
            borderColor = null
        }
    }

    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(containerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

// CompositionLocal enabling inline modal overlay rendering for previews and screenshot tests.
val LocalInlineModalOverlay = staticCompositionLocalOf { false }

// Spatial dark-glass modal shell proportioned for Quest landscape panels with a circular close button.
@Composable
fun QuestModalDialog(
    title: String,
    onDismiss: () -> Unit,
    maxWidth: Dp = 540.dp,
    titleAccessory: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val renderInline = LocalInspectionMode.current || LocalInlineModalOverlay.current
    if (renderInline) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB8040812))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            QuestModalCard(
                title = title,
                onDismiss = onDismiss,
                maxWidth = maxWidth,
                titleAccessory = titleAccessory,
                modifier = Modifier.clickable(enabled = false) {},
                content = content
            )
        }
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            QuestModalCard(
                title = title,
                onDismiss = onDismiss,
                maxWidth = maxWidth,
                titleAccessory = titleAccessory,
                content = content
            )
        }
    }
}

@Composable
private fun QuestModalCard(
    title: String,
    onDismiss: () -> Unit,
    maxWidth: Dp,
    titleAccessory: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = maxWidth)
            .clip(RoundedCornerShape(24.dp))
            .background(EttColors.ModalSurface)
            .border(1.dp, EttColors.GlassBorder, RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = EttColors.TextPrimary,
                    modifier = Modifier.weight(1f, fill = false)
                )
                titleAccessory?.invoke()
            }
            QuestIconButton(
                icon = Icons.Default.Close,
                contentDescription = stringResource(R.string.cd_close),
                onClick = onDismiss,
                size = 36.dp
            )
        }
        content()
    }
}

// Compact 3-segment proportional zone bar (FH Side / Middle / BH Side) for session and period rows.
@Composable
fun MiniZoneBar(
    forehand: Int,
    middle: Int,
    backhand: Int,
    modifier: Modifier = Modifier
        .width(56.dp)
        .height(6.dp)
) {
    val total = (forehand + middle + backhand).coerceAtLeast(1)
    val hasData = (forehand + middle + backhand) > 0
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(EttColors.Surface)
    ) {
        if (hasData) {
            if (forehand > 0) {
                Box(
                    modifier = Modifier
                        .weight(forehand.toFloat() / total.toFloat())
                        .fillMaxHeight()
                        .background(EttColors.Forehand)
                )
            }
            if (middle > 0) {
                Box(
                    modifier = Modifier
                        .weight(middle.toFloat() / total.toFloat())
                        .fillMaxHeight()
                        .background(EttColors.Middle)
                )
            }
            if (backhand > 0) {
                Box(
                    modifier = Modifier
                        .weight(backhand.toFloat() / total.toFloat())
                        .fillMaxHeight()
                        .background(EttColors.Backhand)
                )
            }
        }
    }
}
