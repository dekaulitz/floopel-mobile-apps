package com.floopel.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.FloopelSpace

data class FloopelNavigationTab(
    val label: String,
    val width: Int,
    val selected: Boolean,
    val onClick: () -> Unit,
    val modifier: Modifier = Modifier,
    val featured: Boolean = false,
    val icon: @Composable (Modifier, Color) -> Unit,
)

/** The active tab uses the brand tint on the icon and label, with selection semantics. */
@Composable
fun FloopelBottomNavigation(tabs: List<FloopelNavigationTab>, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val palette = MaterialTheme.colorScheme
    val surface = if (palette.surface.luminance() < 0.5f) palette.surfaceContainerLow else palette.surface
    val shape = RoundedCornerShape(24.dp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val base = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inset = if (maxWidth < 360.dp) 8.dp else FloopelSpace.gutter
        val width = maxWidth - inset * 2 - 8.dp
        // Grow all labels together up to the widest word that fits. Selection must never move a tab.
        val metrics = tabs.map { it.label to it.width }
        val labelStyle = remember(metrics, width, density, base, measurer) {
            val pixels = with(density) { width.roundToPx() }
            val sum = metrics.sumOf { it.second }
            var size = 11f
            var style = base
            while (size > 5f && metrics.any { (text, share) ->
                measurer.measure(text, style, softWrap = false).size.width > pixels * share / sum - 2
            }) {
                size -= .25f
                style = base.copy(fontSize = size.sp, lineHeight = (size * 15 / 11).sp)
            }
            style
        }
        Box(modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = 7.dp)) {
            // Keep the space above the surface tappable for the raised compass.
            Box(Modifier.matchParentSize().padding(top = 10.dp)
                .dropShadow(shape, Shadow(radius = 7.dp, color = Color(0x2617183A), offset = DpOffset(0.dp, 4.dp)))
                .background(surface, shape))
            Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 4.dp)) {
                tabs.forEach { tab ->
                    FloopelBottomNavigationItem(tab, enabled, labelStyle)
                }
            }
        }
    }
}

@Composable
private fun RowScope.FloopelBottomNavigationItem(tab: FloopelNavigationTab, enabled: Boolean, style: TextStyle) {
    val palette = MaterialTheme.colorScheme
    val color = if (tab.selected) palette.primary else palette.onSurfaceVariant
    val source = remember { MutableInteractionSource() }
    val lift = if (tab.featured) 10.dp else 0.dp
    Box(Modifier.weight(tab.width.toFloat()).padding(top = 10.dp - lift)
        .then(tab.modifier).heightIn(min = 68.dp + lift).navigationFocus(source)
        .selectable(selected = tab.selected, enabled = enabled, role = Role.Tab,
            interactionSource = source, indication = null, onClick = tab.onClick), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            tab.icon(Modifier.pressFeedback(source, enabled, icon = true).size(if (tab.featured) 26.dp else 22.dp).testTag("navigation-icon"), color)
        }
        Text(tab.label, Modifier.fillMaxWidth().padding(top = 41.dp + lift, bottom = 5.dp), color = color,
            style = style, maxLines = 1, softWrap = false)
    }
}
