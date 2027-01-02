package com.floopel.feature.traveler.presentation.quest

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.QuestGroupHistoryItem
import com.floopel.feature.traveler.domain.model.QuestCatalogItem
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect

internal const val GroupQuestPicker = "choose-group-quest"

@Composable
private fun GroupInboxLink(model: TravelerViewModel, modifier: Modifier = Modifier) {
    JournalLink(s(Res.string.quest_group_invitations), "settings_mail", modifier = modifier, compact = true) {
        model.open(TravelerRoute(Destination.QUEST_GROUP_INVITATIONS))
    }
}

internal val TravelerState.hasEmptyGroupList: Boolean
    get() = !groups.loading && groups.failure == null &&
        groups.value?.let { it.total == 0 && it.items.isEmpty() } == true

@Composable
internal fun QuestGroupPicker(state: TravelerState, model: TravelerViewModel) {
    val result = state.groupChoices
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        QuestToolbar(s(Res.string.quest_group_kind), model::back, showBackSurface = false)
        LazyColumn(Modifier.fillMaxSize().testTag("quest-catalog"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            item {
                Text(s(Res.string.group_picker_title), Modifier.testTag("group-picker-title").semantics { heading() },
                    fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            }
            val page = result.value
            val options = page?.items.orEmpty().filter { it.card.mode == "group" && it.availability == "active" }
            if (result.loading && page == null) item { LoadingRows(avatar = true) }
            result.failure?.let { failure -> item {
                ErrorPanel(failure, if (page == null) model::refresh else model::more)
            } }
            items(options, key = QuestCatalogItem::id) { option ->
                val card = option.card
                val count = if (card.activityCount == 1) s(Res.string.group_one_activity)
                    else s(Res.string.location_activity_count, card.activityCount)
                val limit = card.groupSizeLimit?.takeIf { it > 0 }?.let { s(Res.string.group_picker_capacity, it) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface({ model.open(TravelerRoute(Destination.QUEST_GROUPS, card.id, card.slug)) },
                        Modifier.weight(1f).testTag("group-choice-${card.id}"), enabled = !state.busy) {
                        Row(Modifier.heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(48.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                JournalIcon("profile_quest", 22.dp, colors.primary)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(card.title, fontSize = 16.8.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.3.sp)
                                Body(listOfNotNull(count, limit).joinToString(" · "))
                            }
                        }
                    }
                    IconButton({ model.open(TravelerRoute(Destination.QUEST, card.slug)) },
                        Modifier.size(48.dp).testTag("quest-available-${card.id}"), enabled = !state.busy) {
                        JournalIcon("settings_arrow", 20.dp, colors.onSurfaceVariant, s(Res.string.group_picker_detail, card.title))
                    }
                }
            }
            if (page != null && !result.loading && result.failure == null) {
                if (options.isEmpty() && page.page >= page.totalPages) item {
                    Text(s(Res.string.quest_catalog_group_empty))
                    TextButton(model::returnToQuestCatalog) { Text(s(Res.string.quest_catalog_all_kinds)) }
                }
                val personal = state.quests.value?.items.orEmpty().firstOrNull {
                    it.card.mode == "personal" && it.availability == "active" && it.card.title.isNotBlank() &&
                        options.none { group -> group.id == it.id }
                }
                if (personal != null && options.isNotEmpty() && !state.quests.loading && state.quests.failure == null &&
                    state.stack.dropLast(1).any { it.destination == Destination.QUESTS && it.extra != GroupQuestPicker }) {
                    item("personal-quest-hint") {
                        Surface(Modifier.fillMaxWidth().padding(top = 10.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
                            Text(s(Res.string.quest_only_personal_hint, personal.card.title),
                                Modifier.testTag("group-personal-hint").padding(16.dp),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.5.sp,
                                    letterSpacing = (-0.15).sp, lineHeightStyle = LineHeightStyle(
                                        LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                        }
                    }
                }
            }
            if (page != null && page.page < page.totalPages) item { NextPage(page.page, result, model::more) { LoadingRows(1, avatar = true) } }
        }
    }
}

@Composable
internal fun QuestGroupList(state: TravelerState, model: TravelerViewModel) {
    val change = state.route.groupChange
    if (change != null) {
        val message = when (change) {
            is QuestGroupChange.Removed -> if (change.disbanded) {
                change.manager?.let { s(Res.string.group_change_disbanded_named, it) }
                    ?: s(Res.string.group_change_disbanded)
            } else {
                change.manager?.let { s(Res.string.group_change_left_named, it) }
                    ?: s(Res.string.group_change_left)
            }
            is QuestGroupChange.Transferred -> change.manager?.let { s(Res.string.group_change_manager, it) }
                ?: s(Res.string.group_change_transferred)
        }
        ActionFeedback(s(Res.string.group_change_saved), message, caution = false, bodyTracking = (-0.24).sp) {
            FloopelButton(s(Res.string.group_change_open), { model.closeGroupChange(openTransferredGroup = true) },
                Modifier.fillMaxWidth().testTag("quest-group-change-close"), enabled = !state.busy, inset = false)
        }
        return
    }
    val list = rememberLazyListState()
    state.groupArchive?.let { entry ->
        GroupArchiveSummary(entry, state.busy, model::returnToQuestCatalog)
        return
    }
    val empty = state.hasEmptyGroupList
    if (empty && state.route.id.isBlank()) {
        val inbox = state.groupInboxPreview
        val showInbox = inbox.failure != null || (inbox.value?.total ?: 0) > 0
        val history = state.groupHistory
        val hasHistory = !history.value?.items.isNullOrEmpty() ||
            (history.failure != null && history.failure.status !in setOf(401, 403, 404))
        if (inbox.loading || (!showInbox && history.loading && !hasHistory)) {
            LoadingRows(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp), avatar = true)
        } else if (!showInbox && !hasHistory) {
            StatusSummary(s(Res.string.group_list_empty), s(Res.string.group_empty_guidance)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FloopelButton(s(Res.string.quest_group_create),
                        { model.open(TravelerRoute(Destination.QUESTS, extra = GroupQuestPicker)) },
                        Modifier.fillMaxWidth().testTag("choose-group-quest"), enabled = !state.busy)
                    FloopelButton(s(Res.string.gps_catalog), model::returnToQuestCatalog,
                        Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true,
                        outlineColor = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().testTag("group-landing"), state = list,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                groupLandingHeader(state, model)
                completedGroups(state, model)
            }
        }
        return
    }
    val selected = state.groupChoices.value?.items?.singleOrNull {
        state.stack.getOrNull(state.stack.lastIndex - 1)?.extra == GroupQuestPicker &&
            state.groupChoices.failure == null && !state.groupChoices.loading && it.card.mode == "group" &&
            it.card.id == state.route.id && it.card.slug == state.route.extra && it.availability == "active"
    }?.card
    val card = selected ?: state.quest.value?.card?.takeIf {
        it.id == state.route.id && it.mode == "group" && !state.quest.loading && state.quest.failure == null
    }
    if (empty && card != null && card.id.isNotBlank()) {
        val steps = if (card.activityCount == 1) s(Res.string.group_one_activity)
            else s(Res.string.location_activity_count, card.activityCount)
        val capacity = card.groupSizeLimit?.takeIf { it > 0 }?.let { s(Res.string.group_capacity, it) }
        StatusSummary(card.title, listOfNotNull(steps, capacity).joinToString(" · ")) {
            StatusMessage(s(Res.string.quest_group_create_hint), contentPadding = 17.dp)
            FloopelButton(s(Res.string.quest_group_create), model::createGroup,
                Modifier.fillMaxWidth(), enabled = !state.busy, inset = false)
            // The picker already came from the groups inbox. A direct Quest link still needs access.
            if (selected == null) GroupInboxLink(model)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val landing = state.route.id.isBlank() && state.groups.value?.items?.isNotEmpty() == true
        if (landing) groupLandingHeader(state, model)
        else item { GroupInboxLink(model, Modifier.padding(bottom = 4.dp)) }
        state.groups.failure?.let { error -> item { ErrorPanel(error, model::refresh) } }
        val batch = state.groups.value
        if (batch == null) {
            if (state.groups.loading && state.groups.value == null) item { LoadingRows(avatar = true) }
        } else {
            if (batch.items.isEmpty()) item {
                if (state.route.id.isBlank()) EmptyContent(s(Res.string.journal_no_group), s(Res.string.journal_group_body))
                else InfoCard(s(Res.string.quest_group_empty))
            }
            items(batch.items, key = { it.id }) { group ->
                JournalLinkContent(group.questTitle ?: s(Res.string.quest_groups),
                    s(Res.string.quest_group_count, group.memberCount, group.sizeLimit), true, Modifier,
                    open = { model.open(TravelerRoute(Destination.QUEST_GROUP, group.id)) }, compact = true) {
                    JournalIcon("nav_community", 22.dp, MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.route.id.isNotBlank() && batch.items.isEmpty()) item {
                FloopelButton(s(Res.string.quest_group_create), model::createGroup,
                    Modifier.fillMaxWidth(), enabled = !state.busy, inset = false)
            }
            if (batch.page < batch.totalPages) item { NextPage(batch.page, state.groups, model::more) { LoadingRows(1, avatar = true) } }
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 68.dp), contentAlignment = Alignment.CenterStart) {
                    Text(s(Res.string.quest_group_note), style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal,
                        letterSpacing = (-0.21).sp, textMotion = TextMotion.Animated),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.route.id.isBlank()) completedGroups(state, model)
        }
    }
}

private fun LazyListScope.groupLandingHeader(state: TravelerState, model: TravelerViewModel) {
    val pending = state.groupInboxPreview.takeIf { it.failure == null && !it.loading }
        ?.value?.items.orEmpty().filter { it.status == "pending" }
    item("group-actions") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FloopelButton(s(Res.string.quest_group_create),
                { model.open(TravelerRoute(Destination.QUESTS, extra = GroupQuestPicker)) },
                Modifier.fillMaxWidth().testTag("choose-group-quest"), enabled = !state.busy)
            FloopelButton(s(Res.string.group_personal_catalog), model::returnToQuestCatalog,
                Modifier.fillMaxWidth().testTag("personal-quest-catalog"), secondary = true,
                enabled = !state.busy, outlineColor = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    item("group-inbox") {
        QuestShortcut(s(Res.string.quest_group_invitations), "settings_mail", s(Res.string.group_incoming),
            Modifier.testTag("group-inbox")) { model.open(TravelerRoute(Destination.QUEST_GROUP_INVITATIONS)) }
    }
    items(pending, key = { "pending-" + it.id }) { invite ->
        QuestShortcut(invite.questTitle ?: s(Res.string.quest_group_invitations), "settings_mail",
            groupInvitationStatus(invite.status), Modifier.testTag("group-invite-${invite.id}"), divided = true) {
            model.openGroupInvitation(invite.id, 0, 0)
        }
    }
}

@Composable
private fun GroupArchiveSummary(entry: QuestGroupHistoryItem, busy: Boolean, openCatalog: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val body = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines, letterSpacing = 0.sp)
    Column(Modifier.fillMaxSize().testTag("group-archive").verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(s(Res.string.quest_archive_role).uppercase(), Modifier.padding(bottom = 2.dp),
            style = body, color = colors.primary, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(entry.questTitle ?: s(Res.string.quest_group_title_hidden), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                fontSize = 20.sp, lineHeight = 22.sp, letterSpacing = (-0.6).sp, fontWeight = FontWeight.Bold)
            Text(entry.groupCompletionLabel(), style = body, fontWeight = FontWeight.Normal,
                fontSize = 14.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant)
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
            Text(s(Res.string.quest_archive_visibility), Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                style = body.copy(textMotion = TextMotion.Animated), fontSize = 15.sp, lineHeight = 22.5.sp,
                letterSpacing = (-0.18).sp,
                fontWeight = FontWeight.Normal, color = colors.onSurface)
        }
        FloopelButton(s(Res.string.quest_archive_catalog), openCatalog, Modifier.fillMaxWidth().testTag("group-archive-catalog"),
            secondary = true, enabled = !busy, inset = false, outlineColor = colors.primaryContainer)
    }
}

@Composable
private fun QuestGroupHistoryItem.groupCompletionLabel(): String {
    return s(Res.string.quest_group_completed_on, completedAt.travelerDate())
}

/** The history response authorizes a snapshot only, never navigation to active membership. */
private fun LazyListScope.completedGroups(state: TravelerState, model: TravelerViewModel) {
    val read = state.groupHistory
    if (read.failure?.status in setOf(401, 403, 404)) return
    val page = read.value
    if (page?.items.isNullOrEmpty() && read.failure == null) return
    item("group-history-header") {
        Text(s(Res.string.quest_group_history),
            Modifier.padding(top = 5.dp, bottom = 3.dp).testTag("group-history").semantics { heading() },
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp))
    }
    if (page != null) {
        itemsIndexed(page.items, key = { _, entry -> "history-${entry.groupId}" }) { index, entry ->
            QuestShortcut(entry.questTitle ?: s(Res.string.quest_group_title_hidden), "profile_quest",
                entry.groupCompletionLabel(), Modifier.testTag("completed-group-${entry.groupId}"),
                divided = index > 0, enabled = read.failure == null && !state.busy) {
                model.openGroupArchive(entry.groupId)
            }
        }
        if (page.page < page.totalPages) item("group-history-more") {
            NextPage(page.page, read, model::moreGroupHistory) { LoadingRows(1, avatar = true) }
        }
    }
    read.failure?.let { failure ->
        item("group-history-error") { ErrorPanel(failure, model::moreGroupHistory) }
    }
}

@Composable
internal fun QuestGroupInvitations(state: TravelerState, model: TravelerViewModel) {
    val list = rememberLazyListState(state.groupInvitationsScrollIndex, state.groupInvitationsScrollOffset)
    val batch = state.groupInvitations.value
    val incoming = state.route.id.isBlank()
    LaunchedEffect(batch?.page, batch?.totalPages, state.groupInvitations.loading, state.groupInvitationsAppending, state.groupInvitationsAppendFailure) {
        if (batch != null && batch.page < batch.totalPages && !state.groupInvitations.loading &&
            !state.groupInvitationsAppending && state.groupInvitationsAppendFailure == null) {
            snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == "next-page" } }.distinctUntilChanged().collect { visible ->
                if (visible) model.more()
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().testTag("quest-group-invitations-list"), state = list,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Surface(shape = com.floopel.core.designsystem.theme.FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Box(Modifier.fillMaxWidth().heightIn(min = 94.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart) {
                    Text(s(Res.string.quest_group_note), style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.3).sp, textMotion = TextMotion.Animated,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
            }
        }
        item(key = "direction") {
            Text(s(if (incoming) Res.string.quest_group_received_label else Res.string.quest_group_sent_label),
                Modifier.semantics { heading() }, style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.18).sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                color = MaterialTheme.colorScheme.primary)
        }
        if (batch == null || batch.items.isEmpty() || state.groupInvitations.failure != null) item {
            ReadContent(state.groupInvitations, model::refresh, loading = { LoadingRows(avatar = true) }) {
                if (it.items.isEmpty()) EmptyContent(s(Res.string.journal_no_invites), s(Res.string.journal_no_invites_body))
            }
        }
        items(batch?.items.orEmpty(), key = { it.id }) { invitation ->
            Box(Modifier.testTag("quest-group-invitation-${invitation.id}")) {
                val handle = (if (incoming) invitation.inviterUsername else invitation.username)?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
                val summary = listOfNotNull(handle?.let { "@$it" }, groupInvitationStatus(invitation.status)).joinToString(" · ")
                ActionRow(invitation.questTitle ?: s(Res.string.quest_groups), summary, {
                    model.openGroupInvitation(invitation.id, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                }, leading = if (!incoming) null else ({
                    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        val initial = handle?.firstOrNull()?.uppercaseChar()
                        if (initial == null) JournalIcon("nav_profile", 20.dp, MaterialTheme.colorScheme.primary)
                        else Text(initial.toString(), style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }), minimumHeight = 76.dp, titleStyle = MaterialTheme.typography.titleSmall.copy(letterSpacing = (-0.24).sp),
                    trailing = { Box(Modifier.size(24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary)
                    } })
            }
        }
        if (batch != null && batch.page < batch.totalPages) item(key = "next-page") {
            Box(Modifier.fillMaxWidth().testTag("quest-group-invitations-next")) {
                state.groupInvitationsAppendFailure?.let { ErrorPanel(it, model::more) }
                    ?: LoadingRows(1, avatar = true)
            }
        }
    }
}
