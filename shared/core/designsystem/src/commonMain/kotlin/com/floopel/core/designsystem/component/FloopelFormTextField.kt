package com.floopel.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import org.jetbrains.compose.resources.stringResource
import com.floopel.core.designsystem.resources.Res
import com.floopel.core.designsystem.resources.invalid_input
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.FloopelControlSize
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import kotlin.math.ceil

/**
 * Controlled Material input with compact visuals, a reserved touch target and adaptive text height.
 * Material owns decoration/interaction; callers retain values, validation, keyboard and submission.
 * Labels reserve stable space across their expanded/floating animation, including wrapped labels.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloopelFormTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null, suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null, isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE, minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null, shape: Shape = FloopelShape.control,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        unfocusedLabelColor = MaterialTheme.colorScheme.primary,
    ),
    contentPadding: PaddingValues = PaddingValues(horizontal = FloopelSpace.compact, vertical = FloopelSpace.tiny),
    insetLabel: String? = null, insetLabelStyle: TextStyle = MaterialTheme.typography.labelMedium,
) {
    require(insetLabel == null || label == null)
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val textColor = when {
        !enabled -> colors.disabledTextColor
        isError -> colors.errorTextColor
        focused -> colors.focusedTextColor
        else -> colors.unfocusedTextColor
    }
    val density = LocalDensity.current
    val minimumLabelHeight = with(density) {
        ceil(maxOf(MaterialTheme.typography.bodyLarge.lineHeight.toPx(), MaterialTheme.typography.bodySmall.lineHeight.toPx())).toInt()
    }
    var labelHeight by remember(density, minimumLabelHeight) { mutableIntStateOf(minimumLabelHeight) }
    // The animated label is measured at several sizes. Shrinking this allocation during focus
    // feeds the animation back into field height and moves subsequent inputs up and down.
    val labelSpace = with(density) { labelHeight.toDp() / 2 }
    val editableLineHeight = with(density) {
        val line = textStyle.lineHeight.takeIf { it.type == TextUnitType.Sp } ?: MaterialTheme.typography.bodyLarge.lineHeight
        line.toDp()
    }
    // At large font sizes the decoration can also grow while its label floats. Reserve
    // the expanded label's overlap plus the editable line, without constraining multiline input.
    val minimumInputHeight = if (label != null && singleLine) maxOf(FloopelControlSize.compactInput,
        editableLineHeight + maxOf(contentPadding.calculateTopPadding(), labelSpace) + contentPadding.calculateBottomPadding())
        else FloopelControlSize.compactInput
    // Material top-aligns multiline content. Reserve the editable line's share of the existing
    // container so one line is centered beside icons, while wrapped text can grow naturally.
    val centerExpandableLine = label == null && !singleLine && minLines == 1
    val minimumLineHeight = (if (leadingIcon != null || trailingIcon != null) FloopelControlSize.touchTarget
        else FloopelControlSize.compactInput) - FloopelSpace.tiny * 2
    val errorMessage = stringResource(Res.string.invalid_input)
    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
    BasicTextField(value, onValueChange, enabled = enabled, readOnly = readOnly,
        modifier = modifier.minimumInteractiveComponentSize().then(if (label == null) Modifier else Modifier
            .semantics(mergeDescendants = true) {}.padding(top = labelSpace, bottom = FloopelSpace.tiny))
            .semantics { if (isError) error(errorMessage); if (insetLabel != null) contentDescription = insetLabel }
            .defaultMinSize(minWidth = OutlinedTextFieldDefaults.MinWidth, minHeight = minimumInputHeight),
        textStyle = textStyle.merge(TextStyle(color = textStyle.color.takeOrElse { textColor })),
        cursorBrush = SolidColor(if (isError) colors.errorCursorColor else colors.cursorColor),
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, minLines = minLines, interactionSource = interaction,
        decorationBox = { inner ->
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides FloopelControlSize.compactInput) {
                OutlinedTextFieldDefaults.DecorationBox(value, innerTextField = {
                    if (insetLabel != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(insetLabel, Modifier.clearAndSetSemantics {}, style = insetLabelStyle,
                                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                            if (placeholder == null) inner() else Box {
                                if (value.isEmpty()) placeholder()
                                inner()
                            }
                        }
                    } else if (centerExpandableLine) Box(Modifier.heightIn(min = minimumLineHeight),
                        contentAlignment = Alignment.CenterStart) { inner() }
                    else inner()
                }, enabled, singleLine, visualTransformation, interaction,
                    isError = isError, label = label?.let { content -> {
                        Box(Modifier.onSizeChanged { if (it.height > labelHeight) labelHeight = it.height }) { content() }
                    } }, placeholder = if (insetLabel != null) null else placeholder?.let { content -> {
                        if (centerExpandableLine) Box(Modifier.heightIn(min = minimumLineHeight),
                            contentAlignment = Alignment.CenterStart) { content() }
                        else content()
                    } }, leadingIcon = leadingIcon,
                    trailingIcon = trailingIcon, prefix = prefix, suffix = suffix, supportingText = supportingText, colors = colors,
                    contentPadding = contentPadding,
                    container = { OutlinedTextFieldDefaults.Container(enabled, isError, interaction, colors = colors, shape = shape) })
            }
        })
    }
}

/** Keeps the label above the value inside the border, including while focused or scaled. */
@Composable
fun FloopelInsetField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, label: String,
    enabled: Boolean = true, isError: Boolean = false, multiline: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None, trailingIcon: (@Composable () -> Unit)? = null,
    minLines: Int = if (multiline) 2 else 1, readOnly: Boolean = false,
    labelStyle: TextStyle = MaterialTheme.typography.labelMedium,
    contentPadding: PaddingValues = PaddingValues(horizontal = 15.dp, vertical = 13.dp),
) {
    FloopelFormTextField(value, onValueChange,
        modifier.fillMaxWidth().heightIn(min = if (minLines > 1) 96.dp else 74.dp),
        enabled = enabled, readOnly = readOnly, isError = isError, insetLabel = label, insetLabelStyle = labelStyle,
        singleLine = !multiline, minLines = minLines,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        visualTransformation = visualTransformation, trailingIcon = trailingIcon,
        shape = FloopelShape.publicationCover, contentPadding = contentPadding,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant))
}

/** Outlined multiline input for a form with a separate, visible label. */
@Composable
fun FloopelMultilineField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    minHeight: androidx.compose.ui.unit.Dp = 112.dp,
) {
    FloopelFormTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight).semantics { contentDescription = label },
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.6.sp),
        placeholder = placeholder?.let { hint -> { Text(hint) } },
        minLines = 3,
        isError = isError,
        shape = FloopelShape.thumbnail,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = FloopelSpace.large, vertical = 14.dp),
    )
}
