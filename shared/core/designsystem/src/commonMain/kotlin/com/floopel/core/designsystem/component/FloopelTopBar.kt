package com.floopel.core.designsystem.component

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val ToolbarMinimumHeight = 64.dp
private val ToolbarContentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 4.dp)
private val ToolbarSpacing = 12.dp

/** Toolbar with a text title and optional navigation and actions. */
@Composable
fun FloopelTopBar(
    title: String,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    minimumHeight: Dp = ToolbarMinimumHeight,
    contentPadding: PaddingValues = ToolbarContentPadding,
    spacing: Dp = ToolbarSpacing,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    FloopelTopBar(modifier, minimumHeight, contentPadding, spacing) {
        navigationIcon?.invoke()
        Text(title, Modifier.weight(1f).then(titleModifier), style = titleStyle)
        actions()
    }
}

/** Toolbar for custom content. The product root owns system insets. */
@Composable
fun FloopelTopBar(
    modifier: Modifier = Modifier,
    minimumHeight: Dp = ToolbarMinimumHeight,
    contentPadding: PaddingValues = ToolbarContentPadding,
    spacing: Dp = ToolbarSpacing,
    content: @Composable RowScope.() -> Unit,
) {
    Row(modifier.fillMaxWidth().heightIn(min = minimumHeight).padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing),
        content = content)
}
