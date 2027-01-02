package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.rememberSheetExit
import com.floopel.feature.traveler.presentation.LocalSheetExit
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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
    plainIcon: Boolean = false,
    artwork: String? = null,
    showIcon: Boolean = true,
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
        Row(Modifier.heightIn(min = if (plainIcon) 74.dp else 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                Text(label, color = colors.primary, style = if (plainIcon) MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, lineHeightStyle = lines)
                    else MaterialTheme.typography.labelMedium)
                Text(value, style = if (plainIcon) MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines)
                    else MaterialTheme.typography.bodyLarge)
            }
            if (showIcon) Surface(shape = FloopelShape.action, color = if (plainIcon) colors.surface else colors.primaryContainer) {
                if (artwork == null) Icon(icon, null, Modifier.padding(8.dp).size(20.dp), tint = colors.primary)
                else Box(Modifier.padding(8.dp)) {
                    com.floopel.feature.traveler.presentation.home.JournalIcon(artwork, 20.dp, colors.primary)
                }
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
    countryPicker: Boolean = false,
    content: @Composable ColumnScope.(compact: Boolean) -> Unit,
) {
    val exit = rememberSheetExit(onDismiss)
    ModalBottomSheet(
        onDismissRequest = exit::hidden,
        sheetState = exit.state,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = if (countryPicker) 22.dp else 24.dp, topEnd = if (countryPicker) 22.dp else 24.dp),
        dragHandle = null,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxHeight < 460.dp * LocalDensity.current.fontScale
            val height = if (tall) Modifier.fillMaxHeight(when {
                maxHeight < 650.dp -> .95f
                countryPicker -> .815f
                else -> .84f
            }) else Modifier
            Column(Modifier.fillMaxWidth().then(height).testTag(tag).semantics { paneTitle = title }
                .padding(horizontal = FloopelSpace.gutter, vertical = if (compact) 4.dp else 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = if (countryPicker && !compact) 12.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val titleStyle = MaterialTheme.typography.titleLarge
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = if (countryPicker)
                        titleStyle.copy(fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.285).sp, fontWeight = FontWeight.Bold)
                        else titleStyle)
                    FloopelNavigationIconButton(exit::close, Modifier.testTag("$tag-close")) {
                        Icon(FloopelIcons.Close, s(Res.string.close))
                    }
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalSheetExit provides exit) { content(compact) }
            }
        }
    }
}
