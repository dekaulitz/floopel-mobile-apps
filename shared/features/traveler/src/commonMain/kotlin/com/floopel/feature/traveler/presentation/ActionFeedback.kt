package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelInsetField
import com.floopel.feature.traveler.resources.*

@Composable
internal fun ActionFeedback(title: String, body: String, caution: Boolean = true,
    bodyTracking: androidx.compose.ui.unit.TextUnit = MaterialTheme.typography.bodyLarge.letterSpacing,
    bodyInset: androidx.compose.ui.unit.Dp = 18.dp,
    actions: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 60.dp, start = bodyInset, end = bodyInset, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ActionIndicator(if (caution) "action_lock" else "action_check", title, caution)
            Text(body, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge.copy(
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = bodyTracking)
        }
        actions()
    }
}

@Composable
internal fun StatusTitle(title: String) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
        fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
}

@Composable
internal fun StatusHeading(title: String, explanation: String, modifier: Modifier = Modifier) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        StatusTitle(title)
        Text(explanation, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.21).sp)
    }
}

@Composable
internal fun StatusSummary(title: String, subtitle: String, message: String? = null,
    role: String? = null, modifier: Modifier = Modifier, headingModifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (role != null) Text(role.uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.primary)
        StatusHeading(title, subtitle, headingModifier)
        if (!message.isNullOrBlank()) StatusMessage(message)
        actions()
    }
}

@Composable
internal fun StatusMessage(message: String, letterSpacing: androidx.compose.ui.unit.TextUnit = (-0.225).sp,
    contentPadding: androidx.compose.ui.unit.Dp = 16.dp,
    textMotion: androidx.compose.ui.text.style.TextMotion? = MaterialTheme.typography.bodyMedium.textMotion) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.material3.Surface(
        shape = com.floopel.core.designsystem.theme.FloopelShape.publicationCover,
        color = colors.surfaceContainerLow
    ) {
        Text(message, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = contentPadding), color = colors.onSurface,
            style = MaterialTheme.typography.bodyMedium.copy(
                textMotion = textMotion,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, fontSize = 15.sp,
            lineHeight = 20.sp, letterSpacing = letterSpacing)
    }
}

@Composable
internal fun questAnswerLabel() = MaterialTheme.typography.labelMedium.copy(
    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)

@Composable
internal fun IncorrectAnswer(textQuestion: Boolean, answer: String, hint: String?, edit: () -> Unit) {
    ActionFeedback(s(Res.string.quest_incorrect_heading), hint?.takeIf(String::isNotBlank) ?: s(Res.string.quest_result_incorrect)) {
        if (textQuestion) {
            FloopelInsetField(answer, {}, Modifier.fillMaxWidth().heightIn(min = 74.dp), label = s(Res.string.quest_your_answer),
                readOnly = true, multiline = true, minLines = 1, labelStyle = questAnswerLabel())
            StatusMessage(s(Res.string.quest_progress_unchanged))
        }
        FloopelButton(s(Res.string.retry), edit,
            Modifier.fillMaxWidth().testTag("quest-retry-answer"), inset = false)
    }
}

@Composable
internal fun RejectedApplication(tripName: String, enabled: Boolean, explore: () -> Unit) {
    ActionFeedback(s(Res.string.application_declined), s(Res.string.application_declined_body, tripName)) {
        FloopelButton(s(Res.string.application_find_other), explore,
            Modifier.fillMaxWidth().testTag("application-explore"), enabled = enabled, inset = false)
    }
}
