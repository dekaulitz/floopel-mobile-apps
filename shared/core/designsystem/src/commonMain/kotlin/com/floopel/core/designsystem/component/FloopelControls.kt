package com.floopel.core.designsystem.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.LocalSecondaryButtonOutline
import androidx.compose.ui.graphics.takeOrElse
import com.floopel.core.designsystem.icons.FloopelIcons

/** Native 48dp target; a growing label never clips under font scaling. */
@Composable
fun FloopelButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, secondary: Boolean = false, colors: ButtonColors? = null,
    leadingIcon: (@Composable () -> Unit)? = null, inset: Boolean = true,
    outlineColor: androidx.compose.ui.graphics.Color = LocalSecondaryButtonOutline.current.takeOrElse { MaterialTheme.colorScheme.outlineVariant },
    horizontalContentPadding: Dp = 15.dp,
    trailingIcon: (@Composable () -> Unit)? = null) {
    val source = remember { MutableInteractionSource() }
    Button(onClick, modifier.heightIn(min = 48.dp).pressFeedback(source, enabled)
        .padding(vertical = if (inset) 4.dp else 0.dp), enabled = enabled, interactionSource = source,
        shape = FloopelShape.action, contentPadding = PaddingValues(horizontal = horizontalContentPadding, vertical = 8.dp),
        border = if (secondary && colors == null) androidx.compose.foundation.BorderStroke(1.dp, outlineColor) else null,
        colors = colors ?: ButtonDefaults.buttonColors(
            containerColor = if (secondary) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.primary,
            contentColor = if (secondary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
        if (leadingIcon != null) { leadingIcon(); Spacer(Modifier.width(8.dp)) }
        Text(label, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
        if (trailingIcon != null) { Spacer(Modifier.width(8.dp)); trailingIcon() }
    }
}

/** Adapted from the mapped FloopelAvatar; URL and identity policy belong to the consumer. */
@Composable
fun FloopelAvatar(initials: String, size: Dp, modifier: Modifier = Modifier,
    image: (@Composable () -> Unit)? = null, contentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onPrimaryContainer,
    labelStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = contentColor) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            if (image != null) image()
            else if (initials.isBlank()) Icon(FloopelIcons.PersonOutline, null)
            else Text(initials.take(2), style = labelStyle)
        }
    }
}

/** Code Connect signature retained, with Material-owned selection and accessibility semantics. */
@Composable
fun FloopelFilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, showSelectionIcon: Boolean = false) {
    val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
    val source = remember { MutableInteractionSource() }
    FilterChip(selected, onClick, label, modifier.heightIn(min = maxOf(32.dp, labelHeight + 12.dp))
        .pressFeedback(source, enabled), enabled, interactionSource = source,
        shape = FloopelShape.pill,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary),
        border = FilterChipDefaults.filterChipBorder(enabled, selected, borderColor = MaterialTheme.colorScheme.outlineVariant),
        leadingIcon = if (selected && showSelectionIcon) { { Icon(FloopelIcons.Check, null, Modifier.size(18.dp)) } } else null)
}
