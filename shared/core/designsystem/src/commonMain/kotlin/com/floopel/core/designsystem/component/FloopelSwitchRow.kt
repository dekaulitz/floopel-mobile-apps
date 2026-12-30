package com.floopel.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.theme.FloopelShape

/** Port of the mapped switch row. Label and switch share one target and one change callback. */
@Composable
fun FloopelSwitchRow(label: String, checked: Boolean, enabled: Boolean,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    compact: Boolean = false,
    onChange: (Boolean) -> Unit) {
    Surface(shape = FloopelShape.card, color = containerColor) {
        Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = if (compact) 56.dp else 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val colors = MaterialTheme.colorScheme
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium))
            Box(Modifier.size(58.dp, 32.dp).alpha(if (enabled) 1f else .5f)
                .background(if (checked) colors.primary else if (compact) colors.onSurfaceVariant else colors.outlineVariant, CircleShape).padding(4.dp),
                contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
                Box(Modifier.size(24.dp).background(if (checked) colors.onPrimary else colors.surface, CircleShape))
            }
        }
    }
}
