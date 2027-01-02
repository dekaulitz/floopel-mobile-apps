package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.visibleCharacterCount
import com.floopel.feature.traveler.resources.*

private val reportLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
internal fun ReportHeader(title: String, subtitle: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(
            fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold,
            lineHeightStyle = reportLines))
        if (!subtitle.isNullOrBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                letterSpacing = (-0.21).sp, fontWeight = FontWeight.Medium, lineHeightStyle = reportLines))
    }
}

@Composable
internal fun OptionalReportDetails(
    value: String, change: (String) -> Unit, enabled: Boolean, modifier: Modifier, optionalInLabel: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val inputStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
        letterSpacing = (-0.24).sp, lineHeightStyle = reportLines)
    FloopelFormTextField(value, change, modifier.fillMaxWidth().heightIn(min = 106.dp),
        textStyle = inputStyle, insetLabel = s(if (optionalInLabel) Res.string.itinerary_report_details else Res.string.report_details),
        insetLabelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Bold, lineHeightStyle = reportLines),
        placeholder = if (optionalInLabel) null else {
            { Text(s(Res.string.report_optional_hint), style = inputStyle, color = colors.onSurfaceVariant) }
        },
        minLines = 2, enabled = enabled, isError = visibleCharacterCount(value) > 1000,
        shape = FloopelShape.publicationCover, contentPadding = PaddingValues(15.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant))
    Text(s(Res.string.itinerary_report_privacy_hint), Modifier.fillMaxWidth().padding(vertical = 4.dp),
        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.21).sp, fontWeight = FontWeight.Normal,
            textMotion = if (optionalInLabel) androidx.compose.ui.text.style.TextMotion.Animated
                else MaterialTheme.typography.bodyMedium.textMotion,
            lineHeightStyle = reportLines))
}
