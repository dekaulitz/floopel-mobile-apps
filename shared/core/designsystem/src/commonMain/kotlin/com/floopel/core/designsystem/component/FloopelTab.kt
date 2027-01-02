package com.floopel.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.floopel.core.designsystem.theme.FloopelControlSize
import com.floopel.core.designsystem.theme.FloopelSpace

/** One tab treatment for Community and owned/public profile feeds. */
@Composable
fun FloopelTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    emphasized: Boolean = false, horizontalPadding: Dp = FloopelSpace.medium,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium,
    selectedWeight: FontWeight = FontWeight.SemiBold) {
    val palette = MaterialTheme.colorScheme
    val animate = LocalFloopelPressMotion.current
    val ink = if (selected) palette.primary else palette.onSurfaceVariant
    val line = if (selected) palette.primary else palette.outlineVariant
    val thickness = if (selected) 3.dp else 1.dp
    Box(modifier.heightIn(min = FloopelControlSize.touchTarget).semantics { this.selected = selected }
        .clickable(role = Role.Tab, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, Modifier.padding(horizontal = horizontalPadding, vertical = 10.dp),
            style = labelStyle.copy(fontWeight = if (selected || emphasized) selectedWeight else FontWeight.Medium),
            color = if (animate) animateColorAsState(ink, tween(160), label = "tab ink").value else ink)
        Box(Modifier.matchParentSize(), Alignment.BottomCenter) {
            Spacer(Modifier.fillMaxWidth()
                .height(if (animate) animateDpAsState(thickness, tween(160), label = "indicator").value else thickness)
                .background(if (animate) animateColorAsState(line, tween(160), label = "tab line").value else line))
        }
    }
}
