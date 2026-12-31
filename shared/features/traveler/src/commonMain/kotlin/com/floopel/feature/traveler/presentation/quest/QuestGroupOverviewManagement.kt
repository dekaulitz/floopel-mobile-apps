package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.core.designsystem.component.FloopelInsetField
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.groupedProfileNumber
import com.floopel.feature.traveler.resources.*

@Composable private fun GroupBody(text:String,modifier:Modifier=Modifier) = Text(text,modifier,
    style=MaterialTheme.typography.bodySmall.copy(fontSize=13.sp,lineHeight=17.55.sp),color=MaterialTheme.colorScheme.onSurfaceVariant)

@Composable private fun GroupMetadata(text: String, modifier: Modifier = Modifier, note: Boolean = false) {
    Box(Modifier.fillMaxWidth().heightIn(min = if (note) 46.dp else 20.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, modifier, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = FontWeight.Normal, letterSpacing = (-0.21).sp, textMotion = TextMotion.Animated,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
            color = if (note) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
    }
}

@Composable private fun GroupContext(state:TravelerState,group:QuestGroup) {
    Box(Modifier.fillMaxWidth().heightIn(min = 29.dp), contentAlignment = Alignment.CenterStart) {
        Text(group.questTitle ?: s(Res.string.quest_groups),Modifier.testTag("quest-group-title").semantics { heading() },
            style=MaterialTheme.typography.titleLarge.copy(fontSize=20.sp,lineHeight=27.sp,fontWeight=FontWeight.Bold,
                letterSpacing = (-0.3).sp))
    }
    val locations=state.quest.value?.takeIf { group.available && it.card.id==group.questId && !state.quest.loading && state.quest.failure==null }
        ?.card?.locations?.map { it.name }?.distinct().orEmpty()
    GroupMetadata((listOf(s(Res.string.quest_group_kind)) + locations).joinToString(" · "), Modifier.testTag("quest-group-context"))
}

internal val TravelerState.activeMemberGroup: QuestGroup?
    get() {
        val self = profile.value?.profileId?.takeUnless { profile.loading || profile.failure != null } ?: return null
        val roster = groupMembers.value?.items?.takeUnless { groupMembers.loading || groupMembers.failure != null } ?: return null
        return group.value?.takeIf { data ->
            route.destination == Destination.QUEST_GROUP && route.extra.isBlank() && !group.loading && group.failure == null &&
                data.available && data.id == route.id && data.managerProfileId != self &&
                roster.any { it.profileId == self && !it.manager } && roster.any { it.profileId == data.managerProfileId && it.manager }
        }
    }

@Composable
private fun MemberOverview(state: TravelerState, group: QuestGroup, model: TravelerViewModel, review: (DecisionReview) -> Unit) {
    val people = requireNotNull(state.groupMembers.value).items
    val manager = people.first { it.manager && it.profileId == group.managerProfileId }
    val current = requireNotNull(state.profile.value)
    val self = people.first { !it.manager && it.profileId == current.profileId }
    var expanded by rememberSaveable(state.identity.generation, group.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val title = group.questTitle?.takeIf(String::isNotBlank) ?: s(Res.string.quest_groups)
    val label = listOfNotNull(current.firstName.takeIf(String::isNotBlank), s(Res.string.group_active_member)).joinToString(" / ")
    fun QuestGroupMember.ratio() = progress?.takeIf { it.total > 0 && it.completed in 0..it.total }
    val lead = manager.ratio()?.let { s(Res.string.group_ratio, it.completed, it.total) }
    val progress = self.ratio()
    val hint = if (progress == null) s(Res.string.quest_progress_unavailable)
        else listOfNotNull(s(Res.string.group_unstarted).takeIf { progress.status == "not_started" },
            s(Res.string.group_ratio, progress.completed, progress.total)).joinToString(" · ")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
        .testTag("quest-group-overview"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(label.uppercase(), color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            lineHeight = 16.8.sp, letterSpacing = 0.72.sp)
        val link = group.questSlug?.takeIf(String::isNotBlank)
        val headingAction = if (link == null) Modifier else Modifier.clickable(enabled = !state.busy,
            onClickLabel = s(Res.string.quest_detail)) { model.open(TravelerRoute(Destination.QUEST, link)) }
        Column(Modifier.fillMaxWidth().then(headingAction).heightIn(min = 50.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, Modifier.testTag("quest-group-title").semantics { heading() },
                fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = (-0.5).sp)
            val count = s(Res.string.group_participant_count, group.memberCount, group.sizeLimit)
            Text(count, Modifier.testTag("quest-group-count"),
                color = colors.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)
        }
        Surface({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("quest-group-progress"),
            shape = FloopelShape.card, color = colors.surfaceContainerLow) {
            Text(listOfNotNull(manager.displayName.takeIf(String::isNotBlank), s(Res.string.quest_group_manager_role), lead)
                .joinToString(" · "), Modifier.padding(horizontal = 16.dp, vertical = 14.dp), fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = (-0.15).sp)
        }
        if (expanded) people.forEach { member ->
            Surface(Modifier.fillMaxWidth().testTag("quest-group-member-${member.id}"), shape = FloopelShape.card,
                color = colors.surfaceContainerLow) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listOfNotNull(member.displayName,
                        s(if (member.manager) Res.string.quest_group_manager_role else Res.string.quest_group_member_role),
                        s(Res.string.quest_group_you).takeIf { member.profileId == current.profileId }).joinToString(" · "))
                    Body(member.progressText())
                }
            }
        }
        QuestShortcut(s(Res.string.group_private_participation), "profile_quest", hint, Modifier.testTag("group-personal-progress")) {
            model.open(TravelerRoute(Destination.PASSPORT))
        }
        FloopelButton(s(Res.string.review_leave), { review(DecisionReview.Leave) },
            Modifier.fillMaxWidth().testTag("quest-group-leave"), secondary = true, enabled = !state.busy,
            outlineColor = colors.outlineVariant)
    }
}

/** The group projection supplies count/capacity and the roster supplies progress. */
@Composable internal fun QuestGroupReader(state:TravelerState,model:TravelerViewModel, review: (DecisionReview) -> Unit) {
    state.activeMemberGroup?.let {
        MemberOverview(state, it, model, review)
        return
    }
    val known=state.profile.value?.profileId?.takeIf { !state.profile.loading && state.profile.failure==null }
    if (state.managesCurrentQuestGroup && state.route.extra in setOf(QuestGroupCreated, QuestGroupRosterMode)) {
        val group = checkNotNull(state.group.value)
        val title = group.questTitle?.takeIf(String::isNotBlank) ?: s(Res.string.quest_groups)
        val owner = state.profile.value?.firstName?.trim()?.takeIf(String::isNotBlank)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("quest-group-overview"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val self = state.groupMembers.value?.items?.singleOrNull()?.takeIf {
                group.memberCount == 1 && it.profileId == known && it.manager &&
                    !state.groupMembers.loading && state.groupMembers.failure == null
            }
            if (state.route.extra == QuestGroupCreated) {
                StatusHeading(title, s(Res.string.group_capacity, group.sizeLimit), Modifier.testTag("quest-group-title"))
                val role = listOfNotNull(owner, s(Res.string.quest_group_manager_role)).joinToString("  /  ")
                Text(role.uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.72.sp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    JournalLink(s(Res.string.journal_roster), "nav_profile", s(Res.string.journal_roster_info),
                        modifier = Modifier.testTag("quest-group-progress"), enabled = !state.busy, compact = true) {
                        model.manageQuestGroup(QuestGroupRosterMode)
                    }
                    FloopelButton(s(Res.string.quest_group_manage), { model.manageQuestGroup() },
                        Modifier.fillMaxWidth().testTag("quest-group-manage"), secondary = true, enabled = !state.busy,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    FloopelButton(s(Res.string.group_invite_member), { model.manageQuestGroup(QuestGroupInviteDraft) },
                        Modifier.fillMaxWidth().testTag("quest-owner-invite"), enabled = !state.busy && group.memberCount < group.sizeLimit, inset = false)
                }
                FloopelButton(s(Res.string.group_transfer_heading), { model.manageQuestGroup(QuestGroupTransferMode) },
                    Modifier.fillMaxWidth().testTag("quest-owner-transfer"), enabled = !state.busy, secondary = true, inset = false)
                TextButton({ review(DecisionReview.Disband) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag("quest-group-disband"), enabled = !state.busy) { Text(s(Res.string.quest_group_disband)) }
            } else if (self != null) {
                val count = s(Res.string.group_participant_count, group.memberCount, group.sizeLimit)
                StatusMessage("$count\n${s(Res.string.group_independent)}")
                val role = listOfNotNull(owner, s(Res.string.quest_group_manager_role)).joinToString("  /  ")
                Text(role.uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.72.sp)
                Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.Bold,
                    fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp)
                val passport = state.identity.passport
                val caption = if (passport != null) {
                    val level = if (passport.levelName.isBlank()) s(Res.string.passport_level_only, passport.level)
                        else s(Res.string.level, passport.level, passport.levelName)
                    val separator = if (s(Res.string.catalog_decimal_separator) == ",") "." else ","
                    s(Res.string.account_profile_passport, level, groupedProfileNumber(passport.xp, separator))
                } else self.progressText()
                JournalLink(self.displayName, "passport", caption, enabled = !state.busy, compact = true) {
                    model.open(TravelerRoute(Destination.PASSPORT))
                }
                StatusMessage(s(Res.string.group_individual_results))
                FloopelButton(s(Res.string.quest_group_manage), model::back, Modifier.fillMaxWidth(), enabled = !state.busy,
                    secondary = true, inset = false)
                FloopelButton(s(Res.string.group_personal_participation), { model.open(TravelerRoute(Destination.QUESTS, extra = QuestParticipationList)) },
                    Modifier.fillMaxWidth().testTag("quest-group-participations"), secondary = true, enabled = !state.busy, inset = false)
            } else {
                StatusHeading(title, s(Res.string.group_participant_count, group.memberCount, group.sizeLimit))
                ReadContent(state.groupMembers, model::refresh, loading = { LoadingRows(avatar = true) }) { roster ->
                    if (roster.items.isEmpty()) GroupBody(s(Res.string.quest_group_members_unavailable))
                    for (member in roster.items) {
                        val role = s(if (member.manager) Res.string.quest_group_manager_role else Res.string.quest_group_member_role)
                        val progress = when (member.progress?.status) {
                            "not_started" -> s(Res.string.group_unstarted)
                            else -> member.progressText()
                        }
                        StatusMessage("${member.displayName} · $role\n$progress")
                    }
                    if (group.memberCount == 1) GroupBody(s(Res.string.group_independent))
                }
                FloopelButton(s(Res.string.group_participations), { model.open(TravelerRoute(Destination.QUESTS, extra = QuestParticipationList)) },
                    Modifier.fillMaxWidth().testTag("quest-group-participations"), enabled = !state.busy, inset = false)
                if (group.memberCount > 1) FloopelButton(s(Res.string.group_transfer_heading),
                    { model.manageQuestGroup(QuestGroupTransferMode) }, Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true, inset = false)
                FloopelButton(s(Res.string.quest_group_manage), model::back, Modifier.fillMaxWidth(), enabled = !state.busy,
                    secondary = true, inset = false)
            }
        }
        return
    }
    if (state.route.extra == QuestAfterTransfer && known != null && !state.group.loading &&
        state.group.failure == null && !state.groupMembers.loading && state.groupMembers.failure == null) {
        val current = state.group.value?.takeIf { it.id == state.route.id && it.available && it.managerProfileId != known }
        val members = state.groupMembers.value?.items.orEmpty()
        val manager = members.firstOrNull { it.manager && it.profileId == current?.managerProfileId }
        val self = members.firstOrNull { !it.manager && it.profileId == known }
        if (current != null && manager != null && self != null) {
            StatusSummary(s(Res.string.quest_groups), "${manager.displayName} · ${s(Res.string.quest_group_manager_role)}",
                "${self.displayName} · ${s(Res.string.quest_group_member_role)}\n${s(Res.string.group_personal_progress)}",
                modifier = Modifier.testTag("quest-group-overview"),
                headingModifier = Modifier.testTag("quest-group-role-summary")) {
                FloopelButton(s(Res.string.group_participations),
                    { model.open(TravelerRoute(Destination.QUESTS, extra = QuestParticipationList)) },
                    Modifier.fillMaxWidth().testTag("quest-group-participations"), enabled = !state.busy, inset = false)
                FloopelButton(s(Res.string.group_leave_action), { review(DecisionReview.Leave) },
                    Modifier.fillMaxWidth().testTag("quest-group-leave"), secondary = true, enabled = !state.busy, inset = false)
            }
            return
        }
    }
    val unavailable = state.group.value?.takeIf {
        !it.available && known != null && known != it.managerProfileId &&
            it.id == state.route.id && !state.group.loading && state.group.failure == null
    }
    if (unavailable != null) {
        StatusSummary(unavailable.questTitle?.takeIf(String::isNotBlank) ?: s(Res.string.quest_groups),
            s(Res.string.quest_group_unavailable), s(Res.string.review_group_history),
            modifier = Modifier.testTag("quest-group-overview")) {
            FloopelButton(s(Res.string.review_leave), { review(DecisionReview.Leave) },
                Modifier.fillMaxWidth().testTag("quest-group-leave"), enabled = !state.busy, inset = false)
            FloopelButton(s(Res.string.group_history_title), {
                if (state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.QUEST_GROUPS) model.back()
                else model.open(TravelerRoute(Destination.QUEST_GROUPS))
            }, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=16.dp,bottom=28.dp)
        .testTag("quest-group-overview"),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        ReadContent(state.group,model::refresh, loading = { LoadingSummary(withAvatar = true) }) { group ->
            GroupContext(state,group)
            GroupMetadata(s(Res.string.quest_group_count,group.memberCount,group.sizeLimit), Modifier.testTag("quest-group-count"))
            val manager=known!=null && known==group.managerProfileId
            val managerName=state.groupMembers.value?.items?.firstOrNull { it.profileId==group.managerProfileId }?.displayName
                ?.takeIf { !state.groupMembers.loading && state.groupMembers.failure==null }
            GroupMetadata(when {
                !group.available -> s(Res.string.quest_group_unavailable)
                manager -> s(Res.string.quest_group_manager_note)
                managerName!=null -> s(Res.string.quest_group_member_note_named,managerName)
                else -> s(Res.string.quest_group_member_note)
            }, note = true)
            if(state.profile.loading) LoadingRows(1, avatar = true)
            state.profile.failure?.let { ErrorPanel(it,model::refresh) }
            var progressOpen by rememberSaveable(state.identity.generation, group.id) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (known != null && group.available) {
                    Box(Modifier.padding(bottom = 2.dp).heightIn(min = 18.dp), contentAlignment = Alignment.CenterStart) {
                        Text(s(if (manager) Res.string.quest_group_manager_role else Res.string.quest_group_member_role).uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = (-0.18).sp),
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
                JournalLink(s(Res.string.journal_roster), "quest_person",
                    s(Res.string.journal_roster_info), modifier = Modifier.testTag("quest-group-progress")) { progressOpen = !progressOpen }
                if (progressOpen || state.groupMembers.failure != null) ReadContent(state.groupMembers,model::refresh, loading = { LoadingRows(avatar = true) }) { members ->
                    Column(Modifier.padding(top = 1.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if(members.items.isEmpty()) GroupBody(s(Res.string.quest_group_members_unavailable))
                        members.items.forEach { member ->
                            Surface(Modifier.fillMaxWidth().heightIn(min=80.dp).testTag("quest-group-member-${member.id}")
                                .semantics(mergeDescendants=true) {},shape=FloopelShape.card,color=MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                                    val label=listOfNotNull(member.displayName,s(if(member.manager) Res.string.quest_group_manager_role else Res.string.quest_group_member_role),
                                        s(Res.string.quest_group_you).takeIf { member.profileId==known }).joinToString(" · ")
                                    Text(label, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 21.sp,
                                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                                    Text(member.progressText(), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                                        fontWeight = FontWeight.Normal, letterSpacing = (-0.21).sp,
                                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                group.questSlug?.let { slug ->
                    JournalLink(s(Res.string.quest_detail), "profile_quest",
                        enabled = !state.busy && !state.group.loading && state.group.failure == null) {
                        model.open(TravelerRoute(Destination.QUEST, slug))
                    }
                }
                if(state.managesCurrentQuestGroup) FloopelButton(s(Res.string.quest_group_manage), { model.manageQuestGroup() },
                    Modifier.fillMaxWidth().padding(top = 2.dp).testTag("quest-group-manage"),enabled=!state.busy)
                else if(group.available && known!=null && !manager && !state.group.loading && state.group.failure==null) {
                    FloopelButton(s(Res.string.quest_group_leave), { review(DecisionReview.Leave) },
                        Modifier.fillMaxWidth().padding(top = 2.dp).testTag("quest-group-leave"), secondary = true, enabled = !state.busy)
                }
            }
        }
    }
}

@Composable
private fun QuestGroupMember.progressText(): String = when (val value = progress) {
    null -> s(Res.string.quest_progress_unavailable)
    else -> when (value.status) {
        "not_started" -> s(Res.string.quest_group_not_started)
        "expired" -> s(Res.string.quest_group_progress_expired)
        else -> s(Res.string.quest_group_member_progress, value.completed, value.total)
    }
}

/** Figma V2, 04 Jurnal Jogja, 2825:93675. Management shares the group route and mutation journal. */
@Composable internal fun QuestGroupManagementScreen(state:TravelerState,model:TravelerViewModel, review: (DecisionReview) -> Unit) {
    val focus = LocalFocusManager.current
    fun sendInvite(username: String) {
        focus.clearFocus()
        model.inviteToGroup(username)
    }
    var transfer by rememberSaveable(state.route.id, state.route.extra, state.identity.generation) { mutableStateOf(false) }
    val transferRoute = state.route.extra == QuestGroupTransferMode
    val rosterReady = !state.groupMembers.loading && state.groupMembers.failure == null && state.groupMembers.value != null
    LaunchedEffect(state.managesCurrentQuestGroup, rosterReady, transferRoute) {
        if (!state.managesCurrentQuestGroup) transfer = false
        else if (transferRoute && rosterReady) transfer = true
    }
    val group = state.group.value
    if (state.managesCurrentQuestGroup && group != null) {
        if (state.route.extra == QuestGroupInviteDraft) {
            val username = state.groupManagementDraft.takeIf { it.groupId == group.id }?.username.orEmpty()
            val valid = username.matches(Regex("[a-zA-Z0-9_]{3,20}"))
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FloopelInsetField(username, model::groupInviteUsername, Modifier.testTag("quest-group-username"),
                    label = s(Res.string.account_username), enabled = !state.busy, isError = username.isNotEmpty() && !valid,
                    labelStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp))
                FloopelButton(s(Res.string.trip_send_invitation), { sendInvite(username) },
                    Modifier.fillMaxWidth().testTag("quest-group-invite"), inset = false,
                    enabled = !state.busy && valid && group.memberCount < group.sizeLimit)
            }
            return
        }
        if (transferRoute && rosterReady && group.memberCount == 1 && state.groupMembers.value?.items?.none { !it.manager } == true) {
            ActionFeedback(s(Res.string.group_need_member), s(Res.string.group_wait_accept), bodyTracking = (-0.24).sp) {
                FloopelButton(s(Res.string.group_invite_member), { model.manageQuestGroup(QuestGroupInviteDraft) },
                    Modifier.fillMaxWidth().testTag("quest-transfer-invite"), enabled = !state.busy && group.memberCount < group.sizeLimit, inset = false)
            }
            return
        }
    }
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
        fontWeight = FontWeight.Normal, letterSpacing = (-0.21).sp, textMotion = TextMotion.Animated,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,top=16.dp,bottom=28.dp)
        .testTag("quest-group-management"),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        ReadContent(state.group,model::refresh, loading = { LoadingSummary(withAvatar = true) }) { group ->
            GroupContext(state,group)
            Box(Modifier.heightIn(min = 72.dp), contentAlignment = Alignment.CenterStart) {
                Text(s(Res.string.quest_group_manage_note), style = bodyStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(state.profile.loading) LoadingRows(1, avatar = true)
            state.profile.failure?.let { ErrorPanel(it,model::refresh) }
            if(state.managesCurrentQuestGroup) {
                val username=state.groupManagementDraft.takeIf { it.groupId==group.id }?.username.orEmpty()
                val valid=username.matches(Regex("[a-zA-Z0-9_]{3,20}"))
                val label = s(Res.string.quest_group_receiver_username)
                FloopelFormTextField(username, model::groupInviteUsername, Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .testTag("quest-group-username").semantics { contentDescription = label },
                    placeholder = { Text(label, style = bodyStyle.copy(fontSize = 16.sp, lineHeight = 21.sp),
                        color = MaterialTheme.colorScheme.primary) }, singleLine = true, enabled = !state.busy,
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = FloopelShape.publicationCover, isError = username.isNotEmpty() && !valid,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.padding(bottom = 4.dp).heightIn(min = 24.dp), contentAlignment = Alignment.CenterStart) {
                        Text(s(Res.string.quest_group_username_help), style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FloopelButton(s(Res.string.quest_group_invite),{ sendInvite(username) },Modifier.fillMaxWidth().testTag("quest-group-invite"),
                        inset=!valid,enabled=!state.busy && valid && group.memberCount<group.sizeLimit)
                    FloopelButton(s(Res.string.quest_group_sent_invitations),{model.open(TravelerRoute(Destination.QUEST_GROUP_INVITATIONS,group.id))},
                        Modifier.fillMaxWidth().testTag("quest-group-sent-invitations"),secondary=true,enabled=!state.busy,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    state.groupMembers.failure?.let { ErrorPanel(it,model::refresh) }
                    FloopelButton(s(Res.string.quest_group_transfer_action), {
                        if (group.memberCount == 1) model.manageQuestGroup(QuestGroupTransferMode) else transfer = true
                    },Modifier.fillMaxWidth().testTag("quest-group-transfer"),
                        secondary=true,enabled=!state.busy && rosterReady, outlineColor = MaterialTheme.colorScheme.outlineVariant)
                    FloopelButton(s(Res.string.quest_group_disband), { review(DecisionReview.Disband) },
                        Modifier.fillMaxWidth().testTag("quest-group-disband"), secondary = true, enabled = !state.busy,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                }
                if(state.saved) InfoCard(s(Res.string.saved))
                val candidates = state.groupMembers.value?.items.orEmpty().filter { !it.manager && it.profileId != group.managerProfileId }
                if (transfer) TravelerSheet(s(Res.string.quest_group_transfer_action), { transfer=false; model.back() }) {
                    var query by remember { mutableStateOf("") }
                    if (candidates.size >= 7) com.floopel.core.designsystem.component.FloopelSearchField(
                        query, { query = it }, s(Res.string.member_search), Modifier.fillMaxWidth())
                    val shown = candidates.filter { it.displayName.contains(query.trim(), ignoreCase = true) }
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (candidates.isEmpty()) GroupBody(s(Res.string.quest_group_transfer_empty))
                        else if (shown.isEmpty()) EmptyContent()
                        shown.forEach { member ->
                            ActionRow(member.displayName, onClick = afterSheetHide { transfer=false; review(DecisionReview.Transfer(member.profileId)) }, enabled = !state.busy)
                        }
                    }
                }
            } else if(!state.group.loading && !state.profile.loading) {
                GroupBody(s(Res.string.quest_group_manage_unavailable))
                FloopelButton(s(Res.string.back),model::back,Modifier.fillMaxWidth(),secondary=true,enabled=!state.busy)
            }
        }
    }
}
