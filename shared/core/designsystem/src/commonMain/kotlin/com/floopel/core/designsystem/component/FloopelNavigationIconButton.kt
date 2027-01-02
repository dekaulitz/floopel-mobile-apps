package com.floopel.core.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Navigation uses tint for selection. Keep a visible focus ring for keyboard and D-pad users. */
@Composable
internal fun Modifier.navigationFocus(source: MutableInteractionSource): Modifier =
    if (source.collectIsFocusedAsState().value) border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
    else this

@Composable
fun FloopelNavigationIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    color: Color = Color.Transparent,
    contentColor: Color = LocalContentColor.current,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).navigationFocus(source).pressFeedback(source, enabled, icon = true)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        shape = shape, color = color,
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = .38f),
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}
