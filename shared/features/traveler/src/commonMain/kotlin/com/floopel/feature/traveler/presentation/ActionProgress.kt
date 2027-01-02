package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.domain.model.TripApplicationViewer
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.StringResource

/** Only a foreground action may replace the visible surface. Background reads keep their content. */
internal enum class ForegroundWrite(val heading: StringResource, val text: StringResource) {
    UPLOAD_BANNER(Res.string.progress_trip_banner, Res.string.progress_processing_banner),
    LOGIN(Res.string.sign_in, Res.string.login_restoring),
    START_QUEST(Res.string.quest_progress_start_heading, Res.string.quest_progress_start),
    CHECK_ANSWER(Res.string.quest_progress_answer_heading, Res.string.quest_progress_answer),
    START_PROOF(Res.string.quest_progress_visit_heading, Res.string.quest_progress_visit),
    CHECK_PROOF(Res.string.gps_evidence, Res.string.quest_progress_proof),
    COMMENT(Res.string.journal_plan_discussion, Res.string.discussion_sending),
    REPLY(Res.string.journal_plan_discussion, Res.string.discussion_replying),
    SAVE_SPOT(Res.string.progress_heading_save_spot, Res.string.progress_step_save_spot),
    UNSAVE_SPOT(Res.string.progress_heading_save_spot, Res.string.progress_step_unsave_spot),
    ADD_SPOT(Res.string.progress_heading_add_spot, Res.string.progress_step_save_spot),
    REMOVE_SPOT(Res.string.progress_heading_remove_spot, Res.string.progress_step_remove_spot),
    PUBLISH(Res.string.progress_heading_publish, Res.string.progress_step_publish),
    UNPUBLISH(Res.string.progress_heading_unpublish, Res.string.progress_step_unpublish),
    SHARE(Res.string.progress_heading_share, Res.string.progress_step_share),
    REVOKE(Res.string.progress_heading_revoke, Res.string.progress_step_revoke),
    COPY(Res.string.progress_heading_copy, Res.string.progress_step_copy),
    SEND_APPLICATION(Res.string.trip_apply, Res.string.application_sending),
    APPROVE(Res.string.progress_heading_approve, Res.string.progress_step_approve),
    REJECT(Res.string.progress_heading_approve, Res.string.progress_step_reject),
    WITHDRAW(Res.string.progress_heading_withdraw, Res.string.progress_step_withdraw),
    CREATE_PRIVATE(Res.string.progress_heading_create_private, Res.string.progress_step_create_private),
    CREATE_PUBLIC(Res.string.progress_heading_create_public, Res.string.progress_step_create_public),
    INVITE(Res.string.progress_heading_invite, Res.string.progress_step_invite),
    ACCEPT_INVITE(Res.string.progress_heading_accept_invite, Res.string.progress_step_accept_invite),
    DECLINE_INVITE(Res.string.progress_heading_accept_invite, Res.string.progress_step_reject),
    MANAGE_TRIP(Res.string.progress_heading_manage_trip, Res.string.progress_step_manage_trip),
    CREATE_GROUP(Res.string.progress_heading_create_group, Res.string.progress_step_create_group),
    GROUP_INVITE(Res.string.progress_heading_accept_invite, Res.string.progress_step_invite),
    GROUP_ACCEPT(Res.string.progress_heading_accept_invite, Res.string.progress_step_group_accept),
    GROUP_DECLINE(Res.string.progress_heading_accept_invite, Res.string.progress_step_reject),
    GROUP_CHANGE(Res.string.progress_heading_create_group, Res.string.progress_step_group_change),
    RESET_PASSWORD(Res.string.progress_heading_reset_password, Res.string.progress_step_reset_password),
    PROFILE(Res.string.progress_heading_profile, Res.string.progress_step_profile),
    APPEAL(Res.string.progress_heading_appeal, Res.string.progress_step_appeal)
}

@Composable
internal fun ActionProgress(action: ForegroundWrite, state: TravelerState) {
    val adding = state.planSpot.value?.takeIf { state.route.destination == Destination.PICK_PLAN && it.id == state.route.extra }
    val reviewed = state.application.value?.takeIf {
        state.route.destination == Destination.APPLICATION && state.route.id == it.id &&
            it.viewer == TripApplicationViewer.ORGANIZER && state.application.failure == null
    }
    val heading = when (action) {
        ForegroundWrite.APPROVE, ForegroundWrite.REJECT -> state.profile.value?.firstName?.trim()
            ?.takeIf { reviewed != null && it.isNotEmpty() }
            ?.let { s(Res.string.progress_heading_decision_named, it) } ?: s(action.heading)
        ForegroundWrite.ADD_SPOT -> state.visitActionDay?.let { s(Res.string.day, it) } ?: s(action.heading)
        ForegroundWrite.SAVE_SPOT, ForegroundWrite.UNSAVE_SPOT ->
            state.detail.value?.takeIf { it.id == state.route.id }?.title ?: s(action.heading)
        else -> s(action.heading)
    }
    val text = when (action) {
        ForegroundWrite.APPROVE -> reviewed?.applicantDisplayName?.trim()?.substringBefore(' ')
            ?.takeIf(String::isNotBlank)?.let { s(Res.string.progress_step_approve_named, it) } ?: s(action.text)
        ForegroundWrite.REMOVE_SPOT -> when (val day = state.visitActionDay) {
            null -> s(action.text)
            1 -> s(Res.string.journal_updating_first_day)
            else -> s(Res.string.journal_updating_day, day)
        }
        ForegroundWrite.ADD_SPOT -> adding?.title?.takeIf(String::isNotBlank)?.let { s(Res.string.journal_saving_named, it) } ?: s(action.text)
        ForegroundWrite.SEND_APPLICATION -> state.profile.value?.firstName?.takeIf(String::isNotBlank)
            ?.let { s(Res.string.application_sending_name, it) } ?: s(action.text)
        else -> s(action.text)
    }
    if (action == ForegroundWrite.LOGIN) {
        JournalProgress(heading, text) {
            LoadingLayout(Modifier.width(190.dp)) { phase ->
                LoadingBlock(Modifier.fillMaxWidth().height(8.dp), phase, journalProgress = true)
                Spacer(Modifier.height(14.dp))
                LoadingBlock(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.6f).height(8.dp),
                    phase, journalProgress = true)
            }
        }
    } else JournalProgress(heading, text)
}

@Composable
internal fun JournalProgress(
    heading: String,
    text: String,
    onBack: (() -> Unit)? = null,
    tag: String = "foreground-write",
    indicator: @Composable () -> Unit = {
        TravelerProgressBar(Modifier.width(190.dp).testTag("write-progress"))
    },
) {
    Surface(Modifier.fillMaxSize().testTag(tag)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            JournalToolbar(heading, onBack ?: {}, enabled = onBack != null, tag = "foreground-toolbar", keepBackTint = true)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 38.dp, vertical = 84.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ActionIndicator("profile_route", text)
                indicator()
            }
        }
    }
}

@Composable
internal fun ColumnScope.ActionIndicator(icon: String, title: String, caution: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val fill = if (caution) colors.errorContainer else colors.primaryContainer
    Box(Modifier.size(76.dp).align(Alignment.CenterHorizontally).background(fill, CircleShape),
        contentAlignment = Alignment.Center) {
        JournalIcon(icon, 32.dp, colors.primary)
    }
    Text(title, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
}
