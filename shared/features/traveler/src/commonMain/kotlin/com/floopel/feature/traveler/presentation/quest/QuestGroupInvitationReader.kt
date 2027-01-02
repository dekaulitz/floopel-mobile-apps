package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal val TravelerState.isSentGroupInvitation: Boolean
    get() {
        val item = groupInvitation.value ?: return false
        return route.destination == Destination.QUEST_GROUP_INVITATION && route.id == item.id &&
            stack.getOrNull(stack.lastIndex - 1)?.let {
                it.destination == Destination.QUEST_GROUP_INVITATIONS && it.id.isNotBlank() && it.id == item.groupId
            } == true && profile.value?.profileId?.let { it != item.profileId && it == group.value?.managerProfileId } == true &&
            group.value?.id == item.groupId && !profile.loading && profile.failure == null &&
            !group.loading && group.failure == null && !groupInvitation.loading && groupInvitation.failure == null
    }

internal val TravelerState.reinvitableUsername: String?
    get() {
        if (!identity.signedIn || !isSentGroupInvitation || questGroupMutationRecovery.required) return null
        val item = groupInvitation.value ?: return null
        val current = group.value ?: return null
        if (!current.available || current.memberCount >= current.sizeLimit || current.questId != item.questId ||
            item.status !in setOf("cancelled", "declined")) return null
        return item.username?.trim()?.removePrefix("@")?.takeIf { it.matches(Regex("[a-zA-Z0-9_]{3,20}")) }
    }

internal val TravelerState.closedReceivedInvitation
    get() = groupInvitation.value?.takeIf {
        route.destination == Destination.QUEST_GROUP_INVITATION && route.id == it.id &&
            !groupInvitation.loading && groupInvitation.failure == null && !profile.loading &&
            profile.failure == null && profile.value?.profileId == it.profileId &&
            it.status in setOf("declined", "cancelled") && !justDeclinedInvitation
    }

internal val TravelerState.justDeclinedInvitation: Boolean
    get() = route.destination == Destination.QUEST_GROUP_INVITATION && route.extra == QuestInvitationDeclined &&
        groupInvitation.value?.let { item ->
            item.id == route.id && item.status == "declined" && item.profileId == profile.value?.profileId &&
                !groupInvitation.loading && groupInvitation.failure == null && !profile.loading && profile.failure == null
        } == true

/** Figma V2, 04 Jurnal Jogja. Recipient 2280:71468 and invitation sent by a manager 2280:71452. */
@Composable
internal fun InvitationPreviewCard(title: String, enabled: Boolean, available: Boolean, open: () -> Unit,
    trip: Boolean = false, tag: String = "quest-group-invitation-preview") {
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Surface(onClick = open, enabled = enabled && available, shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.heightIn(min = 80.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                JournalIcon(if (trip) "profile_route" else "profile_quest", 22.dp, colors.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, Modifier.testTag(if (trip) "invitation-trip-title" else "quest-group-invitation-quest"),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp,
                        lineHeightStyle = lines, letterSpacing = (-.24).sp, fontWeight = FontWeight.SemiBold))
                Text(s(if (trip) Res.string.notice_view_trip else if (!available) Res.string.group_preview_unavailable else Res.string.group_preview_quest),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium, letterSpacing = (-.14).sp, lineHeightStyle = lines),
                    color = if (!available) colors.onSurfaceVariant else colors.primary)
            }
            if (available) JournalIcon("chevron", 18.dp, colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun QuestGroupInvitationReader(state: TravelerState, model: TravelerViewModel, review: (DecisionReview.GroupInvite) -> Unit) {
    val profile = state.profile
    val profileKnown = profile.value?.profileId != null && !profile.loading && profile.failure == null
    if (state.justDeclinedInvitation) {
        ActionFeedback(s(Res.string.group_declined_title), s(Res.string.group_declined_body),
            caution = false, bodyTracking = (-0.24).sp) {
            FloopelButton(s(Res.string.group_return), model::back, Modifier.fillMaxWidth()
                .testTag("quest-declined-return"), enabled = !state.busy, inset = false)
        }
        return
    }
    state.closedReceivedInvitation?.let { invitation ->
        val outcome = if (invitation.status == "declined" && invitation.decidedAt != null)
            s(Res.string.group_decision_saved) else groupInvitationStatus(invitation.status)
        StatusSummary(s(Res.string.group_received_closed), outcome, s(Res.string.group_cannot_accept),
            modifier = Modifier.testTag("quest-group-invitation-reader"),
            headingModifier = Modifier.testTag("quest-group-invitation-status")) {
            FloopelButton(s(Res.string.group_history_title), {
                if (state.stack.dropLast(1).lastOrNull()?.destination == Destination.QUEST_GROUPS) model.back()
                else model.open(TravelerRoute(Destination.QUEST_GROUPS))
            }, Modifier.fillMaxWidth().testTag("quest-closed-groups"), enabled = !state.busy, inset = false)
        }
        return
    }
    if (state.isSentGroupInvitation && state.groupInvitation.value?.status in setOf("cancelled", "declined")) {
        val invitation = checkNotNull(state.groupInvitation.value)
        val handle = invitation.username?.trim()?.removePrefix("@")?.takeIf(String::isNotBlank)
        val reason = groupInvitationStatus(invitation.status)
        StatusSummary(s(Res.string.group_invitation_ended), if (handle == null) reason else "@$handle · $reason",
            headingModifier = Modifier.testTag("quest-group-invitation-status")) {
            if (state.reinvitableUsername != null) {
                FloopelButton(s(Res.string.group_invite_again), model::prepareGroupReinvite, Modifier.fillMaxWidth()
                    .testTag("quest-invitation-reinvite"), enabled = !state.busy, inset = false)
            }
            FloopelButton(s(Res.string.group_return), model::returnToSendingGroup,
                Modifier.fillMaxWidth().testTag("quest-invitation-group"), secondary = true, enabled = !state.busy, inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp).testTag("quest-group-invitation-reader"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (profile.loading && profile.value == null && state.groupInvitation.value != null) LoadingRows(1, avatar = true)
        ReadContent(state.groupInvitation, model::refresh, relatedFailure = profile.failure, loading = { InvitationReaderLoading() }) { invitation ->
            val recipient = profileKnown && profile.value?.profileId == invitation.profileId
            val pending = invitation.status == "pending"
            val showSender = pending && (recipient || !profileKnown)
            val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            if (pending && state.isSentGroupInvitation) {
                val handle = invitation.username?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
                val revoke = DecisionReview.GroupInvite(invitation.groupId, invitation.id)
                if (state.route.extra == QuestInvitationSent) {
                    StatusHeading(handle?.let { "@$it" } ?: s(Res.string.quest_group_invitation_heading),
                        invitation.questTitle?.takeIf(String::isNotBlank) ?: s(Res.string.quest_groups),
                        Modifier.testTag("quest-group-invitation-status"))
                    StatusMessage(s(Res.string.group_invitation_waiting))
                    if (revoke.allowed(state)) FloopelButton(s(Res.string.group_withdraw_invite), { review(revoke) },
                        Modifier.fillMaxWidth().testTag("quest-invitation-revoke"), enabled = !state.busy, inset = false)
                    FloopelButton(s(Res.string.group_history_title), model::returnToSendingGroup,
                        Modifier.fillMaxWidth().testTag("quest-invitation-group"), enabled = !state.busy, secondary = true, inset = false)
                    return@ReadContent
                }
                Text(handle?.let { s(Res.string.review_pending_recipient, "@$it") }
                    ?: groupInvitationStatus(invitation.status),
                    Modifier.fillMaxWidth().testTag("quest-group-invitation-status").semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
                invitation.questTitle?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.testTag("quest-group-invitation-quest"), style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                }
                Text(s(Res.string.group_pending_membership), style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                FloopelButton(s(Res.string.group_return), model::returnToSendingGroup,
                    Modifier.fillMaxWidth().testTag("quest-invitation-group"), enabled = !state.busy, secondary = true, inset = false)
                if (revoke.allowed(state)) FloopelButton(s(Res.string.group_cancel_invite), { review(revoke) },
                    Modifier.fillMaxWidth().testTag("quest-invitation-revoke"), secondary = true, inset = false)
                return@ReadContent
            }
            val authoritative = !state.invitationLink.loading && state.groupInvitation.value?.id == state.route.id &&
                !state.groupInvitation.loading && state.groupInvitation.failure == null
            if (recipient && pending) {
                val sender = invitation.inviterUsername?.trim()?.removePrefix("@")?.takeIf(String::isNotBlank)
                val name = profile.value?.firstName?.takeIf(String::isNotBlank)
                val title = sender?.let { s(Res.string.market_invitation_from, "@$it") }
                    ?: s(Res.string.quest_group_invitation_heading)
                val subtitle = name?.let { s(Res.string.group_invite_recipient, it) }
                    ?: s(Res.string.quest_group_invitation_pending)
                StatusHeading(title, subtitle, Modifier.fillMaxWidth().testTag("quest-group-invitation-inviter"))
                val visibleTitle = invitation.questTitle?.takeIf { it.isNotBlank() &&
                    state.invitationLink.failure?.status !in setOf(401, 403, 404) }
                InvitationPreviewCard(visibleTitle ?: s(Res.string.quest_group_title_hidden),
                    authoritative && !state.busy, visibleTitle != null && !invitation.questSlug.isNullOrBlank(),
                    model::openInvitedQuest)
                if (state.invitationLink.loading) LoadingRows(1, avatar = true)
                state.invitationLink.failure?.takeUnless { it.status in setOf(401, 403, 404) }?.let {
                    ErrorPanel(it, model::openInvitedQuest)
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(invitation.questTitle ?: s(Res.string.quest_groups),
                    Modifier.fillMaxWidth().testTag("quest-group-invitation-quest").semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
                if (showSender) {
                    val handle = invitation.inviterUsername?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
                    Text(if (recipient && handle != null) s(Res.string.quest_group_inviter_heading, "@$handle")
                        else s(Res.string.quest_group_invitation_heading), Modifier.fillMaxWidth().testTag("quest-group-invitation-inviter"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium, letterSpacing = (-0.14).sp, lineHeightStyle = lines),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (showSender) {
                Text(s(Res.string.quest_group_invitation_note), Modifier.fillMaxWidth().testTag("quest-group-invitation-note"),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
            } else {
                Text(groupInvitationStatus(invitation.status), Modifier.testTag("quest-group-invitation-status"))
                Body(s(Res.string.quest_group_note))
            }
            if (pending && recipient) {
                FloopelButton(s(Res.string.invitation_accept), { model.decideGroupInvitation(true) },
                    Modifier.fillMaxWidth().testTag("quest-group-invitation-accept"), inset = false, enabled = authoritative && !state.busy)
                FloopelButton(s(Res.string.invitation_decline), { model.decideGroupInvitation(false) },
                    Modifier.fillMaxWidth().testTag("quest-group-invitation-decline"), secondary = true, inset = false, enabled = authoritative && !state.busy)
            }
            if (invitation.status == "accepted") FloopelButton(s(Res.string.quest_groups), { model.open(TravelerRoute(Destination.QUEST_GROUP, invitation.groupId)) },
                Modifier.fillMaxWidth(), enabled = authoritative && !state.busy)
        }
    }
}
