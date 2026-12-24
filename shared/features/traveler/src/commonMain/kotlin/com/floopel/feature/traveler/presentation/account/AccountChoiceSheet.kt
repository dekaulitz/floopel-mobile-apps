package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

@Composable
internal fun AccountChoiceField(
    label: String,
    value: String,
    icon: ImageVector,
    tag: String,
    enabled: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = { focus.clearFocus(); onClick() },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag(tag).semantics { role = Role.Button },
        color = colors.surface,
        shape = FloopelShape.control,
        border = BorderStroke(1.dp, if (expanded) colors.primary else colors.outlineVariant),
    ) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, color = colors.primary, style = MaterialTheme.typography.labelMedium)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            Surface(shape = FloopelShape.action, color = colors.primaryContainer) {
                Icon(icon, null, Modifier.padding(8.dp).size(20.dp), tint = colors.primary)
            }
        }
    }
}

/** Use the native modal window for back, scrim, focus isolation and IME insets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountChoiceSheet(
    title: String,
    tag: String,
    onDismiss: () -> Unit,
    tall: Boolean = false,
    content: @Composable ColumnScope.(compact: Boolean) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = null,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxHeight < 460.dp * LocalDensity.current.fontScale
            val height = if (tall) Modifier.fillMaxHeight(if (maxHeight < 650.dp) .95f else .84f) else Modifier
            Column(Modifier.fillMaxWidth().then(height).testTag(tag).semantics { paneTitle = title }
                .padding(horizontal = FloopelSpace.gutter, vertical = if (compact) 4.dp else 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    IconButton(onDismiss, Modifier.testTag("$tag-close")) {
                        Icon(FloopelIcons.Close, s(Res.string.close))
                    }
                }
                content(compact)
            }
        }
    }
}
