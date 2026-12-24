package com.floopel.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.luminance
import com.floopel.core.designsystem.theme.FloopelBrand
import com.floopel.core.designsystem.theme.FloopelSpace

@Composable
fun FloopelBottomNavigation(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inset = if (maxWidth < 360.dp) 8.dp else FloopelSpace.gutter
        Surface(modifier.padding(start = inset, end = inset, top = 10.dp, bottom = 7.dp),
            color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f)
                MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp), shadowElevation = 8.dp) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

@Composable
fun RowScope.FloopelBottomNavigationItem(label: String, icon: ImageVector, selected: Boolean,
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    featured: Boolean = false, share: Float = 1f) {
    val palette = MaterialTheme.colorScheme
    val color = if (selected) palette.primary else palette.onSurfaceVariant
    val fill = when {
        featured && selected -> FloopelBrand.travelerStartup
        featured -> Color(0xFFEEF0FF)
        selected -> palette.primaryContainer
        else -> Color.Transparent
    }
    val tint = if (!featured) color else if (selected) Color.White else FloopelBrand.travelerStartup
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Column(modifier.weight(share).fillMaxHeight().heightIn(min = 68.dp)
        .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Top) {
        Box(Modifier.padding(top = 5.dp).height(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.offset(y = when { !featured -> 0.dp; largeText -> 2.dp; else -> (-3).dp })
                .size(if (featured) 42.dp else 46.dp, if (featured) 42.dp else 30.dp)
                .clip(RoundedCornerShape(50)).background(fill).testTag("navigation-indicator"),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(if (featured) 26.dp else 22.dp).testTag("navigation-icon"), tint = tint)
            }
        }
        Text(label, Modifier.fillMaxWidth(), color = color, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium))
    }
}
