package com.floopel.feature.traveler.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal fun OwnerModerationAction.statusText() = when (appeal?.status) {
    AppealStatus.SUBMITTED -> Res.string.moderation_submitted to Res.string.moderation_submitted_body
    AppealStatus.UNDER_REVIEW -> Res.string.moderation_review to Res.string.moderation_review_body
    AppealStatus.CHANGES_REQUESTED -> Res.string.moderation_appeal_changes to Res.string.moderation_changes_body
    AppealStatus.UPHELD -> Res.string.moderation_upheld to Res.string.moderation_upheld_body
    AppealStatus.RESTORED -> Res.string.moderation_restored to Res.string.moderation_restored_body
    null -> when (action) {
        ModerationActionKind.HIDE -> Res.string.moderation_hidden to Res.string.moderation_hidden_body
        ModerationActionKind.REQUEST_CHANGES -> Res.string.moderation_changes to Res.string.moderation_changes_body
        ModerationActionKind.RESTORE -> Res.string.moderation_restored to Res.string.moderation_restored_body
    }
}

@Composable
internal fun OwnerModerationAction.reasonText(): String {
    val category = when (reason) {
        ItineraryReportReason.PRIVACY.wire -> Res.string.moderation_reason_privacy
        ItineraryReportReason.UNSAFE.wire -> Res.string.moderation_reason_unsafe
        ItineraryReportReason.HARASSMENT.wire -> Res.string.moderation_reason_abuse
        ItineraryReportReason.FRAUD.wire -> Res.string.moderation_reason_fraud
        ItineraryReportReason.SPAM.wire -> Res.string.moderation_reason_spam
        ItineraryReportReason.INTELLECTUAL_PROPERTY.wire -> Res.string.moderation_reason_ip
        else -> Res.string.moderation_reason_other
    }
    return s(Res.string.moderation_reason, s(category))
}

/** Figma 2280:71628 and 2280:71630. Only decisions from the current owner projection can be appealed. */
@Composable
internal fun OwnerModerationScreen(state: TravelerState, model: TravelerViewModel) {
    val receipt = state.submittedAppeal
    if (receipt != null) {
        val reviewing = receipt.status == AppealStatus.UNDER_REVIEW
        ActionFeedback(s(if (reviewing) Res.string.moderation_review else Res.string.moderation_submitted),
            s(if (reviewing) Res.string.appeal_receipt_body else Res.string.moderation_submitted_body),
            caution = false, bodyTracking = (-0.24).sp) {
            FloopelButton(s(Res.string.appeal_receipt_settings), model::settingsFromAppeal,
                Modifier.fillMaxWidth().testTag("appeal-settings"), enabled = !state.busy, inset = false)
        }
        return
    }
    val read = state.ownerModeration
    val draft = state.appealDraft
    val hasDecision = read.value.orEmpty().any { it.appeal?.status != AppealStatus.SUBMITTED }
    val detailed = if (draft != null) draft.reason.isNotEmpty() else hasDecision
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val heading = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeightStyle = lines)
    val body = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
        fontWeight = FontWeight.Normal, letterSpacing = (-0.21).sp, lineHeightStyle = lines)
    LazyColumn(Modifier.fillMaxSize().testTag("owner-moderation"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = if (detailed) 12.dp else 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (read.loading && read.value == null) item {
            LoadingLayout { phase ->
                repeat(if (detailed) 1 else 2) {
                    if (it > 0) Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth(.68f).height(22.dp), phase)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth(.42f).height(14.dp), phase)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(74.dp), phase)
                    Spacer(Modifier.height(14.dp))
                    LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                }
            }
        }
        else if (read.failure != null) item {
            ErrorPanel(read.failure, model::refresh)
            if (state.route.inboxId != null) FloopelButton(s(Res.string.notification_return), model::returnToNotifications,
                Modifier.fillMaxWidth(), secondary = true)
        }
        else read.value?.let { actions ->
            if (draft != null && actions.singleOrNull { it.id == draft.actionId }?.canAppeal == true) {
                item {
                    val enabled = !read.loading && !state.busy && !state.unknownOutcome
                    val invalid = draft.reason.isNotEmpty() && !draft.valid
                    Column(Modifier.fillMaxWidth().imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        JournalTextArea(draft.reason, model::changeAppealReason, Modifier.testTag("appeal-reason"),
                            label = s(Res.string.appeal_reason), minLines = 2, enabled = enabled, isError = invalid)
                        Text(s(Res.string.appeal_limits), Modifier.padding(top = 4.dp, bottom = if (draft.valid) 4.dp else 0.dp),
                            style = body.copy(lineHeight = 21.sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated),
                            color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        FloopelButton(s(Res.string.appeal_send), model::submitAppeal,
                            Modifier.fillMaxWidth().testTag("appeal-send"), inset = !draft.valid, enabled = enabled && draft.valid)
                    }
                }
                return@let
            }
            item {
                val compact = !hasDecision && actions.isNotEmpty()
                val height = when {
                    compact -> 27.dp
                    actions.isEmpty() -> 29.dp
                    else -> 24.dp
                }
                Box(Modifier.heightIn(min = height), contentAlignment = Alignment.CenterStart) {
                    Text(s(Res.string.journal_decision), Modifier.semantics { heading() }, style = heading.copy(
                        fontSize = if (compact) 19.sp else 20.sp, lineHeight = if (compact) 25.sp else 24.sp,
                        letterSpacing = if (hasDecision) (-0.5).sp else (-0.3).sp))
                }
            }
            if (actions.isEmpty()) item {
                Box(Modifier.heightIn(min = 28.dp), contentAlignment = Alignment.CenterStart) {
                    Text(s(Res.string.moderation_empty), Modifier.testTag("owner-moderation-empty"),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 21.sp,
                            letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                }
            }
            items(actions.distinctBy { it.id }, key = { it.id }) { action ->
                Column(Modifier.fillMaxWidth().testTag("owner-moderation-action-${action.id}")) {
                    val withReason = action.appeal == null && action.action != ModerationActionKind.RESTORE
                    val statusHeading = heading.copy(fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = (-0.33).sp)
                    Text(action.title, Modifier.fillMaxWidth().padding(bottom = 14.dp).semantics { heading() }, style = statusHeading.copy(lineHeight = 32.sp))
                    Surface(Modifier.fillMaxWidth().testTag("owner-moderation-status-${action.id}"),
                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = if (withReason) 14.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (withReason) 8.dp else 4.dp)) {
                            val status = action.statusText()
                            Text(s(status.first), Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.primary,
                                style = statusHeading.copy(lineHeight = if (withReason) 31.sp else 30.sp))
                            Text(s(status.second), Modifier.heightIn(min = if (withReason) 46.dp else 40.dp),
                                style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (withReason) {
                                Text(action.reasonText(), Modifier.heightIn(min = 43.dp),
                                    style = body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (action.canAppeal) FloopelButton(s(Res.string.appeal_start), { model.openAppeal(action.id) },
                        Modifier.fillMaxWidth().padding(top = 14.dp).testTag("appeal-start-${action.id}"), inset = false, enabled = !state.busy && !read.loading)
                    FloopelButton(s(Res.string.moderation_open_plan), {
                        val checkVisibility = action.action == ModerationActionKind.HIDE && action.appeal?.status != AppealStatus.RESTORED
                        model.open(if (checkVisibility) TravelerRoute(Destination.PUBLICATION, action.itineraryId, "check-moderation")
                            else TravelerRoute(Destination.ITINERARY, action.itineraryId))
                    },
                        Modifier.fillMaxWidth().padding(top = 10.dp).testTag("owner-moderation-open-${action.id}"), secondary = true,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    if (action.appeal != null) FloopelButton(s(Res.string.moderation_check), model::refresh,
                        Modifier.fillMaxWidth().padding(top = 6.dp).testTag("owner-moderation-check-${action.id}"), secondary = true,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
