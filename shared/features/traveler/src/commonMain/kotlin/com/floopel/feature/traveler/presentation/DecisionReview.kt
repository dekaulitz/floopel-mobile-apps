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
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.trip.ApplicationRole
import com.floopel.feature.traveler.resources.*

/** A short-lived choice. Resolve labels and permissions from the current reader, never from a previous route. */
internal sealed interface DecisionReview {
    data class RemoveMember(val profileId: String) : DecisionReview
    data class TripInvite(val id: String, val resend: Boolean) : DecisionReview
    data class GroupInvite(val groupId: String, val id: String) : DecisionReview
    data object Disband : DecisionReview
    data object Leave : DecisionReview
    data object SignOut : DecisionReview
    data class Transfer(val profileId: String) : DecisionReview
    data class Application(val decision: TripApplicationDecision) : DecisionReview
}

internal fun DecisionReview.allowed(state: TravelerState): Boolean {
    if (!state.identity.signedIn || state.busy || state.unknownOutcome) return false
    if (this == DecisionReview.SignOut) return state.route.destination == Destination.PROFILE_SETTINGS &&
        state.route.extra.isEmpty() && !state.identity.busy
    if (this is DecisionReview.RemoveMember) {
        val trip = state.trip.value ?: return false
        return state.route.destination == Destination.MEMBERS && state.route.id == trip.id &&
            trip.status == TripStatus.ACTIVE && trip.role == TripCallerRole.ORGANIZER &&
            !state.trip.loading && state.trip.failure == null && !state.tripMutationRecovery.required &&
            !state.members.loading && state.members.failure == null && state.tripAction == null &&
            profileId.isNotBlank() && state.members.value?.any {
                it.profileId == profileId && it.active && it.role == TripRole.PARTICIPANT
            } == true
    }
    if (this is DecisionReview.TripInvite) {
        val trip = state.trip.value ?: return false
        if (state.route.destination != Destination.INVITATIONS || state.route.id != trip.id ||
            trip.role != TripCallerRole.ORGANIZER || state.trip.loading || state.trip.failure != null ||
            state.tripMutationRecovery.required || state.invitations.loading || state.invitations.failure != null) return false
        val item = state.invitations.value?.firstOrNull { it.id == id && it.tripId == trip.id } ?: return false
        return item.status == "pending" && (!resend || trip.status == TripStatus.ACTIVE &&
            trip.capabilities?.schedule in setOf(OpenTripSchedule.UPCOMING, OpenTripSchedule.ONGOING) &&
            runCatching { kotlin.time.Instant.parse(item.expiresAt) }.getOrNull()?.let { it > kotlin.time.Clock.System.now() } == true)
    }
    if (this is DecisionReview.GroupInvite) {
        val invitation = state.groupInvitation.value ?: return false
        val group = state.group.value ?: return false
        val profile = state.profile.value?.profileId ?: return false
        return state.route.destination == Destination.QUEST_GROUP_INVITATION && id == state.route.id &&
            state.stack.getOrNull(state.stack.lastIndex - 1)?.let {
                it.destination == Destination.QUEST_GROUP_INVITATIONS && it.id == groupId && it.id.isNotBlank()
            } == true && invitation.id == id && invitation.status == "pending" && invitation.groupId == groupId &&
            group.id == groupId && group.managerProfileId == profile && profile != invitation.profileId &&
            !state.questGroupMutationRecovery.required && !state.groupInvitation.loading && state.groupInvitation.failure == null &&
            !state.profile.loading && state.profile.failure == null && !state.group.loading && state.group.failure == null
    }
    if (this is DecisionReview.Application) {
        val item = state.application.value ?: return false
        if (state.route.destination != Destination.APPLICATION || item.id != state.route.id ||
            state.applicationNeedsReload || state.application.loading || state.application.failure != null || state.tripMutationRecovery.required ||
            item.status != TripApplicationStatus.PENDING) return false
        val organizer = item.viewer == TripApplicationViewer.ORGANIZER && !item.admissionClosed
        return when (decision) {
            TripApplicationDecision.APPROVE -> organizer && item.canApprove
            TripApplicationDecision.REJECT -> organizer
            TripApplicationDecision.WITHDRAW -> item.viewer == TripApplicationViewer.APPLICANT && item.canWithdraw
        }
    }
    val group = state.group.value ?: return false
    val me = state.profile.value?.profileId ?: return false
    if (state.route.destination != Destination.QUEST_GROUP || state.route.id != group.id ||
        state.group.loading || state.group.failure != null || state.profile.loading ||
        state.profile.failure != null || state.questGroupMutationRecovery.required) return false
    if (this == DecisionReview.Leave) return !state.route.isQuestGroupManagement && me != group.managerProfileId
    val ownerDisband = this == DecisionReview.Disband && state.route.extra == QuestGroupCreated
    if ((!state.route.isQuestGroupManagement && !ownerDisband) || !state.managesCurrentQuestGroup) return false
    return this == DecisionReview.Disband || this is DecisionReview.Transfer &&
        !state.groupMembers.loading && state.groupMembers.failure == null && profileId != me &&
        state.groupMembers.value?.items?.any { !it.manager && it.profileId == profileId } == true
}

private data class DecisionText(val toolbar: String, val title: String, val body: String, val action: String, val cancel: String,
    val compactWithdrawal: Boolean = false)

@Composable
private fun DecisionReview.labels(state: TravelerState): DecisionText {
    val cancel = s(Res.string.cancel)
    if (this == DecisionReview.SignOut) return DecisionText(s(Res.string.review_logout_heading),
        s(Res.string.review_logout_title), "", s(Res.string.review_logout_action), s(Res.string.review_logout_stay))
    if (this is DecisionReview.RemoveMember) {
        val member = requireNotNull(state.members.value).first { it.profileId == profileId }
        val name = com.floopel.feature.traveler.presentation.trip.tripIdentityLabel(
            member.displayName, member.username, s(Res.string.trip_participant))
        return DecisionText(s(Res.string.review_member_heading), s(Res.string.review_member_name, name),
            s(Res.string.review_member_access), s(Res.string.review_member_action), cancel)
    }
    if (this is DecisionReview.TripInvite) {
        val recipient = requireNotNull(state.invitations.value).first { it.id == id }.targetLabel
        return if (resend) DecisionText(s(Res.string.review_resend), s(Res.string.review_send_to, recipient),
            s(Res.string.review_resend_body), s(Res.string.review_resend), cancel)
        else DecisionText(s(Res.string.review_revoke), s(Res.string.review_revoke_for, recipient),
            s(Res.string.review_revoke_body), s(Res.string.review_revoke), cancel)
    }
    if (this is DecisionReview.GroupInvite) {
        val label = state.groupInvitation.value?.username?.trim()?.takeIf(String::isNotBlank)
            ?.let { "@" + it.removePrefix("@") }
        return DecisionText(s(Res.string.review_revoke), label?.let { s(Res.string.review_revoke_for, it) }
            ?: s(Res.string.review_question, s(Res.string.review_revoke)),
            s(Res.string.review_revoke_body), s(Res.string.review_revoke), cancel)
    }
    if (this is DecisionReview.Application) {
        val item = requireNotNull(state.application.value)
        val name = item.applicantDisplayName.trim().ifBlank { item.applicantUsername.trim() }
            .ifBlank { s(Res.string.journal_applicant) }
        return when (decision) {
            TripApplicationDecision.APPROVE -> DecisionText(s(Res.string.review_accept),
                s(Res.string.review_accept_person, name), s(Res.string.review_accept_body, name, item.tripName),
                s(Res.string.review_accept_action), s(Res.string.review_again))
            TripApplicationDecision.REJECT -> DecisionText(s(Res.string.review_decline),
                s(Res.string.review_decline_person, name), s(Res.string.review_decline_body, name),
                s(Res.string.review_decline_action), s(Res.string.back))
            TripApplicationDecision.WITHDRAW -> {
                val host = state.openTrip.value?.takeIf {
                    !state.openTrip.loading && state.openTrip.failure == null && it.id == item.tripId
                }?.organizer?.displayName?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank)
                val title = s(Res.string.journal_withdraw)
                if (host == null) DecisionText(title, item.tripName, s(Res.string.review_withdraw_body),
                    s(Res.string.review_withdraw_action), cancel, compactWithdrawal = true)
                else DecisionText(s(Res.string.review_question, title), item.tripName,
                    s(Res.string.withdraw_named_body, host), s(Res.string.withdraw_confirm), s(Res.string.withdraw_stay))
            }
        }
    }
    val action = when (this) {
        DecisionReview.Disband -> s(Res.string.quest_group_disband)
        is DecisionReview.Application, is DecisionReview.GroupInvite, is DecisionReview.TripInvite, is DecisionReview.RemoveMember, DecisionReview.SignOut -> error("Already resolved")
        DecisionReview.Leave -> s(Res.string.review_leave)
        is DecisionReview.Transfer -> s(Res.string.review_transfer,
            requireNotNull(state.groupMembers.value).items.first { it.profileId == profileId }.displayName)
    }
    return DecisionText(s(Res.string.review_group), s(Res.string.review_question, action),
        s(Res.string.review_group_body), action, cancel)
}

@Composable
internal fun DecisionReviewScreen(review: DecisionReview, state: TravelerState, cancel: () -> Unit, confirm: () -> Unit) {
    val text = review.labels(state)
    val motion = rememberDialogMotion(review)
    val dismiss = motion.exit(cancel)
    JournalToolbar(text.toolbar, dismiss)
    Column(motion.layer.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp).testTag("decision-review"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val application = state.application.value?.takeIf {
            review is DecisionReview.Application && review.decision != TripApplicationDecision.APPROVE && it.id == state.route.id
        }
        val viewerName = when (application?.viewer) {
            TripApplicationViewer.APPLICANT -> application.applicantDisplayName.trim().substringBefore(' ')
                .takeUnless { text.compactWithdrawal }
            TripApplicationViewer.ORGANIZER -> state.profile.value?.firstName?.takeIf {
                !state.profile.loading && state.profile.failure == null &&
                    state.profile.value.username != application.applicantUsername
            }
            else -> null
        }
        if (!viewerName.isNullOrBlank()) {
            val role = s(if (application?.viewer == TripApplicationViewer.ORGANIZER)
                Res.string.journal_org_label else Res.string.application_applicant)
            ApplicationRole("$viewerName   /   $role")
        }
        val compact = review is DecisionReview.RemoveMember || review is DecisionReview.TripInvite ||
            (review is DecisionReview.Application && review.decision == TripApplicationDecision.WITHDRAW && viewerName.isNullOrBlank())
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        if (compact) StatusHeading(text.title, text.body)
        else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                lineHeightStyle = lines))
            if (text.body.isNotBlank()) Text(text.body, style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
        }
        FloopelButton(text.action, confirm, Modifier.fillMaxWidth().testTag("decision-submit"), inset = false)
        FloopelButton(text.cancel, dismiss, Modifier.fillMaxWidth().testTag("decision-cancel"), secondary = true, inset = false)
    }
}
