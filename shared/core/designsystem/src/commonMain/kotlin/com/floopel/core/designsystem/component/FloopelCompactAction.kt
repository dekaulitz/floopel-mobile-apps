package com.floopel.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Use within an intrinsic-height row. The full 48 dp including the 4 dp insets accepts input. */
@Composable
fun RowScope.FloopelCompactAction(
    label: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    outlined: Boolean = false, onClick: () -> Unit,
) {
    CompactButtonFace(label, modifier.weight(1f).fillMaxHeight(), enabled, outlined, primary = false,
        paired = true, onClick = onClick)
}

/** A full-width action with the same 40 dp face and 48 dp target as the paired actions. */
@Composable
fun FloopelCompactButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, secondary: Boolean = false,
) {
    CompactButtonFace(label, modifier.fillMaxWidth(), enabled, outlined = secondary, primary = !secondary,
        paired = false, onClick = onClick)
}

@Composable
private fun CompactButtonFace(label: String, modifier: Modifier, enabled: Boolean, outlined: Boolean,
    primary: Boolean, paired: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val colors = MaterialTheme.colorScheme
    val decoration = when {
        outlined -> Modifier.border(1.dp, colors.outlineVariant, shape)
        primary -> Modifier.background(if (enabled) colors.primary else colors.surfaceContainerLow, shape)
        else -> Modifier.background(colors.primaryContainer, shape)
    }
    val source = remember { MutableInteractionSource() }
    Box(modifier.heightIn(min = 48.dp).pressFeedback(source, enabled)
        .clip(shape).clickable(enabled = enabled, role = Role.Button, interactionSource = source, onClick = onClick)
        .padding(vertical = 4.dp).then(decoration).padding(8.dp), contentAlignment = Alignment.Center) {
        Text(label, color = when {
                !enabled -> colors.onSurfaceVariant
                primary -> colors.onPrimary
                else -> colors.primary
            },
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            fontSize = if (paired) 14.sp else 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}
