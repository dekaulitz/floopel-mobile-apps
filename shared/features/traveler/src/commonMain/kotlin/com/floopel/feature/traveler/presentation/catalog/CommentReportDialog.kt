package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

private val reportLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** The sheet remains mounted underneath, including the current scroll and reply drafts. */
@Composable
internal fun CommentReportDialog(form: CommentReportForm, state: TravelerState, model: TravelerViewModel,
    windowStyle: @Composable (Boolean) -> Unit) {
    val close = model::closeCommentReport
    val scope = state.spotContent.comments.scope
    var reviewing by rememberSaveable(scope?.id, form.target.id) {
        mutableStateOf(form.details.isNotBlank() || form.failure != null)
    }
    TravelerDialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false,
        dismissOnBackPress = !state.busy, dismissOnClickOutside = false, decorFitsSystemWindows = false)) { dismiss ->
        windowStyle(MaterialTheme.colorScheme.surface.luminance() < .5f)
        if (state.busy) {
            JournalProgress(s(Res.string.comment_report_heading), s(Res.string.comment_report_sending))
            return@TravelerDialog
        }
        Surface(Modifier.fillMaxSize().testTag("comment-report-form")) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                val unavailable = !state.canReportComment(form.target) || form.failure?.status in listOf(403, 404)
                if (scope?.target == CommentTarget.OPEN_TRIP && !form.sent && !unavailable && !reviewing) {
                    TripReportReasons(scope.title, dismiss) { reason ->
                        model.editCommentReport(reason = reason)
                        reviewing = true
                    }
                    return@Column
                }
                JournalToolbar(s(if (form.sent) Res.string.comment_report_heading else Res.string.comment_report_title),
                    dismiss, tag = "comment-report-toolbar")
                if (form.sent) {
                    ActionFeedback(s(Res.string.report_received), s(Res.string.plan_report_wait), caution = false) {
                        FloopelButton(s(Res.string.comment_report_return), dismiss,
                            Modifier.fillMaxWidth().testTag("comment-report-return"), inset = false)
                    }
                } else if (unavailable) {
                    ActionFeedback(s(Res.string.journal_comment_unavailable), s(Res.string.comment_report_unavailable)) {
                        FloopelButton(s(Res.string.comment_report_return), dismiss, Modifier.fillMaxWidth(), inset = false)
                    }
                } else CommentReportFields(form, state, model, dismiss)
            }
        }
    }
}

@Composable
private fun TripReportReasons(title: String, dismiss: () -> Unit, choose: (CommentReportReason) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp)) {
        Row(Modifier.testTag("comment-report-toolbar"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(dismiss) { Icon(FloopelIcons.Close, s(Res.string.comment_report_return)) }
            Text(s(Res.string.trip_report_message), fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (title.isNotBlank()) Text(title, color = colors.primary, fontSize = 16.sp, lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold)
            Text(s(Res.string.trip_report_instruction), color = colors.onSurfaceVariant, fontSize = 15.sp, lineHeight = 22.sp)
            CommentReportReason.entries.forEach { reason ->
                val label = when (reason) {
                    CommentReportReason.SPAM -> Res.string.comment_report_spam
                    CommentReportReason.HARASSMENT -> Res.string.trip_report_harassment
                    CommentReportReason.PRIVACY -> Res.string.itinerary_report_privacy
                    CommentReportReason.OTHER -> Res.string.trip_report_other
                }
                FloopelButton(s(label), { choose(reason) }, Modifier.fillMaxWidth().testTag("trip-report-${reason.name}"),
                    secondary = true, inset = false, outlineColor = colors.primaryContainer)
            }
        }
    }
}

@Composable
private fun CommentReportFields(form: CommentReportForm, state: TravelerState, model: TravelerViewModel, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val value = form.details
    val tooLong = codePointCount(value) > 1000
    val failure = form.failure ?: state.writeFailure
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = FloopelShape.publicationCover, color = colors.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s(if (form.target.parentId == null) Res.string.comment_report_by else Res.string.reply_report_by,
                    form.target.username), style = type.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold, lineHeightStyle = reportLines))
                Text(s(Res.string.comment_report_quote, form.target.body), color = colors.onSurfaceVariant,
                    style = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, lineHeightStyle = reportLines))
            }
        }
        ReportReasonField(CommentReportReason.entries, form.reason, true, { reason ->
            s(when (reason) {
                CommentReportReason.SPAM -> Res.string.comment_report_spam
                CommentReportReason.HARASSMENT -> Res.string.itinerary_report_harassment
                CommentReportReason.PRIVACY -> Res.string.itinerary_report_privacy
                CommentReportReason.OTHER -> Res.string.itinerary_report_other
            })
        }, showChangeHint = false) { model.editCommentReport(reason = it) }
        val style = type.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp, lineHeightStyle = reportLines)
        FloopelFormTextField(value, { model.editCommentReport(details = it) },
            Modifier.fillMaxWidth().heightIn(min = 118.dp).testTag("comment-report-details"),
            textStyle = style, insetLabel = s(Res.string.itinerary_report_details),
            insetLabelStyle = type.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp),
            placeholder = { Text(s(Res.string.comment_report_hint), style = style) },
            minLines = 2, isError = tooLong, contentPadding = PaddingValues(15.dp),
            shape = FloopelShape.publicationCover,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant))
        if (tooLong || failure != null) {
            Text(s(when {
                tooLong -> Res.string.comment_report_limit
                failure?.status == 422 -> Res.string.comment_report_invalid
                failure?.status == 429 -> Res.string.comment_report_busy
                failure?.status == 409 -> Res.string.comment_report_conflict
                else -> Res.string.comment_report_uncertain
            }), color = colors.error, modifier = Modifier.testTag("comment-report-error"))
        }
        FloopelButton(s(Res.string.report_submit), model::submitCommentReport,
            Modifier.fillMaxWidth().testTag("comment-report-submit"), enabled = !tooLong, inset = false)
        FloopelButton(s(Res.string.cancel), dismiss,
            Modifier.fillMaxWidth().testTag("comment-report-cancel"), secondary = true, inset = false)
    }
}
