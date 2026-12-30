package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.theme.FloopelShape

/** Inset journal labels and values retain their full line boxes, including at large font scales. */
@Composable
internal fun JournalTextArea(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String,
    enabled: Boolean = true,
    isError: Boolean = false,
    minLines: Int = 1,
) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    FloopelFormTextField(
        value, onValueChange,
        modifier.fillMaxWidth().heightIn(min = 74.dp + 22.dp * (minLines - 1)),
        enabled = enabled, isError = isError, minLines = minLines,
        insetLabel = label,
        insetLabelStyle = MaterialTheme.typography.labelMedium.copy(
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp, lineHeightStyle = lines,
        ),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
            lineHeightStyle = lines, textMotion = TextMotion.Animated,
        ),
        shape = FloopelShape.publicationCover,
        contentPadding = PaddingValues(15.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}
