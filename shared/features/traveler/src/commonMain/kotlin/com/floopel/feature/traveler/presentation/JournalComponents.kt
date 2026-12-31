package com.floopel.feature.traveler.presentation

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.floopel.core.designsystem.component.FloopelRadioRow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.resources.*

/** Offer only reasons supported by the current target. No default selection or submission. */
@Composable
internal fun <T : Any> ReportReasonField(
    options: List<T>, current: T?, enabled: Boolean, label: @Composable (T) -> String,
    showChangeHint: Boolean = true, showChevron: Boolean = false, select: (T) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    val title = s(Res.string.travel_reason)
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { choosing = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("report-reason"),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant), shape = FloopelShape.publicationCover) {
        Row(Modifier.heightIn(min = 74.dp).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (current == null || !enabled || !showChangeHint) title else s(Res.string.report_change_reason),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    color = colors.primary)
                Text(if (current == null) s(Res.string.journal_choose_reason) else label(current),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                        letterSpacing = (-0.24).sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                            androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                            androidx.compose.ui.text.style.LineHeightStyle.Trim.None)))
            }
            if (showChevron) Icon(FloopelIcons.ChevronRight, null, tint = colors.primary)
        }
    }
    if (choosing && enabled) TravelerSheet(title, { choosing = false }) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { option ->
                FloopelRadioRow(option == current, afterSheetHide { choosing = false; select(option) }) { Text(label(option)) }
            }
        }
    }
}

/** Static toolbar background from Jurnal 04, 2292:106413. The hit target does not change on press. */
@Composable
internal fun JournalBackButton(back: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    keepTint: Boolean = false, showSurface: Boolean = true, neutral: Boolean = false) {
    FloopelNavigationIconButton(back, modifier.size(48.dp), enabled = enabled,
        color = if (showSurface) MaterialTheme.colorScheme.surfaceContainerLow else androidx.compose.ui.graphics.Color.Transparent,
        contentColor = if (neutral) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary) {
        JournalIcon("nav_back", 24.dp, tint = if (keepTint) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
            description = s(Res.string.back))
    }
}

@Composable
internal fun JournalToolbar(title: String, back: () -> Unit, enabled: Boolean = true,
    tag: String = "traveler-top-bar", keepBackTint: Boolean = false, showBackSurface: Boolean = true,
    titleStyle: TextStyle = FloopelCatalogTypography.toolbar, neutralBack: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}) {
    FloopelTopBar(title, Modifier.testTag(tag), titleStyle = titleStyle,
        minimumHeight = 64.dp, spacing = 12.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        navigationIcon = {
            JournalBackButton(back, enabled = enabled, keepTint = keepBackTint, showSurface = showBackSurface, neutral = neutralBack)
        }, actions = actions)
}

@Composable
internal fun JournalLink(title: String, icon: ImageVector, subtitle: String? = null,
    enabled: Boolean = true, modifier: Modifier = Modifier, open: () -> Unit) {
    JournalLinkContent(title, subtitle, enabled, modifier, open) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun JournalLink(title: String, artwork: String, subtitle: String? = null,
    enabled: Boolean = true, modifier: Modifier = Modifier, compact: Boolean = false, open: () -> Unit) {
    JournalLinkContent(title, subtitle, enabled, modifier, open, compact) {
        JournalIcon(artwork, 21.dp, MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun JournalLinkContent(title: String, subtitle: String?, enabled: Boolean, modifier: Modifier,
    open: () -> Unit, compact: Boolean = false, labelStyle: androidx.compose.ui.text.TextStyle? = null,
    subtitleStyle: TextStyle? = null,
    icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        val minHeight = when {
            compact -> 66.dp
            subtitle != null -> 80.dp
            else -> 72.dp
        }
        Row(Modifier.heightIn(min = minHeight).padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                icon()
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = labelStyle ?: if (compact) FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp)
                    else MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp))
                subtitle?.let { Text(it, style = subtitleStyle ?: MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = colors.onSurfaceVariant) }
            }
            JournalIcon("settings_arrow", 20.dp, colors.primary)
        }
    }
}

@Composable
internal fun RowScope.JournalTab(label: String, active: Boolean, modifier: Modifier = Modifier,
    indicatorInset: androidx.compose.ui.unit.Dp = 0.dp, select: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.weight(1f).heightIn(min = 48.dp).selectable(active, role = Role.Tab, onClick = select),
        contentAlignment = Alignment.Center) {
        Text(label, Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Normal),
            color = if (active) colors.primary else colors.onSurfaceVariant)
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = colors.outlineVariant)
        if (active) HorizontalDivider(Modifier.align(Alignment.BottomCenter).padding(horizontal = indicatorInset),
            thickness = 3.dp, color = colors.primary)
    }
}
