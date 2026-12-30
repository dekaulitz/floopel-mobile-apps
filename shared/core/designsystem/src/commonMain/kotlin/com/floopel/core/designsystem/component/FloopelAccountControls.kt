package com.floopel.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons

/** Mapped checkbox row: one accessible target, with a wrapping label and host-owned value. */
@Composable
fun FloopelCheckboxRow(checked: Boolean, label: String, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, rounded: Boolean = false,
    compact: Boolean = false, labelStyle: TextStyle? = null, uncheckedBorder: BorderStroke? = null) {
    val smallIndicator = rounded && compact
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox,
        onValueChange = onCheckedChange).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (smallIndicator) 10.dp else 12.dp)) {
        if (rounded) {
            val scheme = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(6.dp)
            val outline = if (!enabled) scheme.outlineVariant else if (smallIndicator) scheme.onSurface else scheme.outline
            val fill = if (enabled) scheme.primary else scheme.onSurface.copy(alpha = .38f)
            Box(Modifier.size(if (smallIndicator) 21.dp else 24.dp).then(
                when {
                    checked -> Modifier.background(fill, shape)
                    enabled && uncheckedBorder != null -> Modifier.border(uncheckedBorder, shape)
                    else -> Modifier.border(1.dp, outline, shape)
                }
            ), contentAlignment = Alignment.Center) {
                if (checked) Icon(FloopelIcons.Check, null, Modifier.size(18.dp), tint = scheme.onPrimary)
            }
            Text(label, Modifier.weight(1f), style = labelStyle ?: MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
        } else {
            Checkbox(checked, null, enabled = enabled, modifier = Modifier.size(24.dp))
            Text(label, Modifier.weight(1f), style = labelStyle ?: MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Mapped radio row: host-owned selection, a single 48dp target, and wrapping content. */
@Composable
fun FloopelRadioRow(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RadioButton(selected, null, Modifier.size(24.dp), enabled = enabled)
        Row(Modifier.weight(1f), content = content)
    }
}

/** Mapped password input. Only visibility is local; credentials are never saved by the control. */
@Composable
fun FloopelPasswordField(label: String, value: String, onValueChange: (String) -> Unit,
    showPasswordLabel: String, hidePasswordLabel: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    iconModifier: Modifier = Modifier, outlinedVisibility: Boolean = false, visibilityWhileEditing: Boolean = false,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium) {
    var visible by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val field = if (!visibilityWhileEditing) modifier else modifier.onFocusChanged {
        editing = it.hasFocus
        if (!editing) visible = false
    }
    FloopelInsetField(value, onValueChange, field, enabled = enabled,
        label = label, labelStyle = labelStyle, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = if (visibilityWhileEditing && !editing) null else ({ IconButton({ visible = !visible }, modifier = iconModifier, enabled = enabled) {
            val image = if (outlinedVisibility) {
                if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility
            } else if (visible) FloopelIcons.VisibilityOff else FloopelIcons.Visibility
            Icon(image, if (visible) hidePasswordLabel else showPasswordLabel,
                if (outlinedVisibility) Modifier.size(22.dp) else Modifier)
        } }))
}
