package com.floopel.feature.traveler.presentation.friends

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

@Composable
internal fun FriendController.visible(state: TravelerState): FriendUi {
    val current by this.state.collectAsStateWithLifecycle()
    return current.takeIf { it.source != null && it.source == state.friendSource() } ?: FriendUi(loading = true)
}

@Composable
internal fun FriendFeedback(ui: FriendUi, controller: FriendController) {
    if (ui.unavailable && ui.source?.destination in setOf(Destination.PROFILE, Destination.PUBLIC_PROFILE)) return
    val message = when {
        ui.uncertain -> Res.string.friend_uncertain
        ui.failed -> Res.string.friend_failed
        ui.refused -> Res.string.friend_refused
        ui.saved -> Res.string.friend_saved
        else -> null
    }
    if (ui.saving) TravelerProgressBar()
    if (message != null) Text(s(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        .padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
    if (ui.failed) TextButton(controller::retry, enabled = !ui.saving && !ui.loading) {
        Text(s(Res.string.retry))
    }
}

@Composable
internal fun OwnerFollowStats(state: TravelerState, model: TravelerViewModel) {
    val controller = model.friends ?: return
    val ui = controller.visible(state)
    if (ui.loading && ui.totals == null) {
        LoadingLayout(Modifier.testTag("profile-follow-loading")) { phase ->
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        LoadingBlock(Modifier.width(30.dp).height(18.dp), phase)
                        LoadingBlock(Modifier.fillMaxWidth(.65f).height(12.dp), phase)
                    }
                }
            }
        }
    }
    ui.totals?.let { stats ->
        Row(Modifier.fillMaxWidth()) {
            @Composable fun RowScope.stat(count: Int?, list: FriendList, label: String) {
                Column(Modifier.weight(1f).heightIn(min = 56.dp)
                    .testTag("friend-count-${list.name}").clickable(role = Role.Button) { model.friendList(list) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (count != null) Text(count.toString(), color = MaterialTheme.colorScheme.primary,
                        fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                    Text(label, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            stat(stats.followers, FriendList.FOLLOWERS, s(Res.string.friend_followers))
            stat(stats.following, FriendList.FOLLOWING, s(Res.string.friend_following))
            stat(stats.incoming, FriendList.INCOMING, s(Res.string.friend_requests))
        }
    }
    FriendFeedback(ui, controller)
}

@Composable
private fun actionName(action: FriendAction): String = s(when (action) {
    FriendAction.REQUEST -> Res.string.friend_send
    FriendAction.CANCEL -> Res.string.friend_cancel
    FriendAction.UNFOLLOW -> Res.string.friend_unfollow
    FriendAction.APPROVE -> Res.string.friend_approve
    FriendAction.DECLINE -> Res.string.friend_decline
    FriendAction.REMOVE -> Res.string.friend_remove
    FriendAction.BLOCK -> Res.string.friend_block
    FriendAction.UNBLOCK -> Res.string.friend_unblock
    FriendAction.MUTE -> Res.string.friend_mute
    FriendAction.UNMUTE -> Res.string.friend_unmute
})

@Composable
private fun ConfirmFollow(action: FriendAction, person: FriendAccount, dismiss: () -> Unit,
    block: (() -> Unit)? = null, confirm: () -> Unit) {
    val label = actionName(action)
    val motion = rememberDialogMotion(action to person.id)
    val cancel = motion.exit(dismiss)
    AlertDialog(onDismissRequest = cancel, modifier = motion.layer, title = { Text(label) }, text = {
        Column {
            Text(if (action == FriendAction.REQUEST) s(Res.string.friend_confirm_request, person.name)
                else s(Res.string.friend_confirm, label, person.username))
            if (block != null) TextButton(block, Modifier.testTag("friend-block")) { Text(s(Res.string.friend_block)) }
        }
    }, confirmButton = {
        TextButton(motion.exit { dismiss(); confirm() }, Modifier.testTag("friend-confirm")) { Text(label) }
    }, dismissButton = { TextButton(cancel) { Text(s(Res.string.friend_cancel_dialog)) } })
}

@Composable
internal fun PublicFollowActions(state: TravelerState, model: TravelerViewModel, profile: TravelerPublicProfile) {
    val controller = model.friends ?: return
    // Own profiles have a public count but intentionally never request a relationship to self.
    val ui = if (state.friendSource() != null) controller.visible(state) else FriendUi()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        val follow = ui.public
        if (follow == null) {
            if (ui.loading) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        profile.followers?.let { PublicFollowerCount(it) }
                    }
                    LoadingLayout(Modifier.fillMaxWidth(.43f).testTag("public-follow-loading")) { phase ->
                        LoadingBlock(Modifier.fillMaxWidth().height(44.dp), phase)
                    }
                }
            } else profile.followers?.let { PublicFollowerCount(it, Modifier.padding(top = 10.dp)) }
        } else {
            val account = follow.person.copy(name = profile.displayName?.takeIf(String::isNotBlank)
                ?: follow.person.name)
            var action by remember(ui.source, follow) { mutableStateOf<FriendAction?>(null) }
            val pending = when (follow.state) {
                FollowState.NONE -> FriendAction.REQUEST
                FollowState.PENDING -> FriendAction.CANCEL
                FollowState.FOLLOWING -> FriendAction.UNFOLLOW
            }
            val label = s(when (follow.state) {
                FollowState.NONE -> Res.string.friend_request
                FollowState.PENDING -> Res.string.friend_pending
                FollowState.FOLLOWING -> Res.string.friend_following
            })
            val retryAt = follow.retryAt
            var limited by remember(retryAt) { mutableStateOf(retryAt != null && retryAt > kotlin.time.Clock.System.now()) }
            LaunchedEffect(retryAt) {
                if (retryAt != null) {
                    kotlinx.coroutines.delay((retryAt - kotlin.time.Clock.System.now()).inWholeMilliseconds + 1)
                    limited = false
                }
            }
            val waiting = follow.state == FollowState.NONE && (!follow.canRequest || limited)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    profile.followers?.let { PublicFollowerCount(it) }
                }
                if (controller.notificationsAvailable && follow.state == FollowState.FOLLOWING && follow.muted != null) {
                    val toggle = if (follow.muted) FriendAction.UNMUTE else FriendAction.MUTE
                    val description = s(Res.string.friend_action_label, actionName(toggle), account.username)
                    IconButton({ controller.change(toggle, account, follow.relationId) }, enabled = !ui.locked,
                        modifier = Modifier.testTag("friend-mute")) {
                        JournalIcon("bell", 22.dp, if (follow.muted) MaterialTheme.colorScheme.outline
                            else MaterialTheme.colorScheme.primary, description)
                    }
                }
                val description = s(Res.string.friend_action_label, label, account.username)
                Button({ action = pending }, Modifier.fillMaxWidth(.43f).heightIn(min = 44.dp)
                    .testTag("friend-relation").semantics { contentDescription = description },
                    enabled = !ui.locked && !waiting, shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    colors = if (follow.state == FollowState.NONE) ButtonDefaults.buttonColors()
                        else ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)) {
                    Text(label)
                }
            }
            follow.incoming?.takeIf { it.state == FollowState.PENDING }?.let { incoming ->
                OutlinedButton({ model.reviewIncoming(incoming.requestId) }, enabled = !ui.locked,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("friend-review-incoming"),
                    shape = RoundedCornerShape(12.dp)) { Text(s(Res.string.friend_review_incoming)) }
            }
            if (waiting) {
                val hidden = state.preferences.value?.profileDiscoverable == false && !state.preferences.loading &&
                    state.preferences.failure == null
                Text(s(if (hidden) Res.string.friend_hidden_sender else Res.string.friend_limited),
                    style = MaterialTheme.typography.bodySmall)
                if (hidden) TextButton({ model.open(TravelerRoute(Destination.PROFILE_PREFERENCES)) }) {
                    Text(s(Res.string.friend_open_settings))
                }
            }
            action?.let { confirm -> ConfirmFollow(confirm, account, { action = null }) {
                controller.change(confirm, account, follow.relationId)
            } }
        }
        FriendFeedback(ui, controller)
    }
}

@Composable
private fun PublicFollowerCount(count: Int, modifier: Modifier = Modifier) {
    Text("$count " + s(Res.string.friend_followers), modifier.testTag("public-profile-followers"),
        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun FriendDirectory(state: TravelerState, model: TravelerViewModel) {
    val controller = model.friends ?: return
    val ui = controller.visible(state)
    val list = FriendList.entries.find { it.name == state.route.extra } ?: return
    val requests = list == FriendList.INCOMING || list == FriendList.SENT
    val requested = state.route.id.takeIf { it.isNotBlank() && list == FriendList.INCOMING }
    val target = requested?.let { id -> ui.people.singleOrNull { it.id == id } }
    // A notice can refer to an older page. Only the authorized incoming list can identify its sender.
    LaunchedEffect(requested, ui.next, ui.locked, target) {
        if (requested != null && target == null && !ui.locked && ui.next != null) controller.more()
    }
    val title = s(when (list) {
        FriendList.INCOMING, FriendList.SENT -> Res.string.friend_requests_title
        FriendList.FOLLOWERS -> Res.string.friend_followers
        FriendList.FOLLOWING -> Res.string.friend_following
        FriendList.BLOCKED -> Res.string.friend_blocked
        FriendList.SUSPENDED -> Res.string.friend_suspended
        FriendList.PREFERENCES -> Res.string.friend_notice
    })
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(title, model::back)
        val scroll = key(requested, list) { rememberLazyListState() }
        LazyColumn(Modifier.fillMaxSize().testTag("friend-directory"), state = scroll, contentPadding = PaddingValues(20.dp, 12.dp)) {
            if (requests) item {
                Row(Modifier.fillMaxWidth()) {
                    @Composable fun RowScope.tab(type: FriendList, label: String, count: Int?) {
                        FloopelTab(label + (count?.let { " ($it)" } ?: ""), list == type,
                            { if (!ui.saving) model.friendRequestTab(type) }, Modifier.weight(1f).testTag("friend-tab-${type.name}"))
                    }
                    tab(FriendList.INCOMING, s(Res.string.friend_in), ui.totals?.incoming)
                    tab(FriendList.SENT, s(Res.string.friend_out), ui.totals?.sent)
                }
            } else if (list == FriendList.PREFERENCES) item { FriendPreferences(state, model) }
            else if (list == FriendList.FOLLOWERS || list == FriendList.FOLLOWING) item {
                val count = if (list == FriendList.FOLLOWERS) ui.totals?.followers else ui.totals?.following
                if (count != null) Text("$count " + title.uppercase(), Modifier.padding(top = 9.dp, bottom = 19.dp),
                    color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (list != FriendList.PREFERENCES) {
                val rows = if (requested == null) ui.people else listOfNotNull(target?.takeIf { it.person != null })
                items(rows, key = { it.id }) { row ->
                    if (row.person == null || list == FriendList.BLOCKED || list == FriendList.SUSPENDED)
                        RestrictedRow(row, list, ui.locked, controller)
                    else FriendPerson(row, list, ui.locked, controller, model)
                }
                if (ui.loading) item {
                    LoadingRows(if (rows.isEmpty() && requested == null) 3 else 1,
                        Modifier.padding(vertical = 12.dp).testTag("friend-directory-loading"), avatar = true)
                }
                if (requested != null && rows.isEmpty() && !ui.loading && !ui.failed && (target != null || ui.next == null)) item {
                    Text(s(Res.string.friend_activity_gone), Modifier.padding(vertical = 16.dp))
                }
                if (requested == null && ui.people.isEmpty() && !ui.loading && !ui.failed) item {
                    Text(s(when (list) {
                        FriendList.INCOMING -> Res.string.friend_no_in
                        FriendList.SENT -> Res.string.friend_no_out
                        FriendList.FOLLOWERS -> Res.string.friend_no_followers
                        FriendList.FOLLOWING -> Res.string.friend_no_following
                        else -> Res.string.friend_no_restricted
                    }), Modifier.padding(vertical = 16.dp))
                    if (list == FriendList.FOLLOWING) TextButton({ model.tab(Destination.COMMUNITY) }) {
                        Text(s(Res.string.friend_open_community))
                    }
                }
                if (requests && list == FriendList.INCOMING) item {
                    Text(s(Res.string.friend_privacy), Modifier.fillMaxWidth().background(
                        MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)).padding(14.dp, 10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
                }
                item { FriendFeedback(ui, controller) }
                if (requested == null && ui.next != null && !ui.locked) item {
                    TextButton(controller::more, Modifier.testTag("friend-more")) { Text(s(Res.string.friend_more)) }
                }
            }
        }
    }
}

@Composable
private fun RestrictedRow(row: FollowRow, list: FriendList, locked: Boolean, controller: FriendController) {
    val title = row.person?.let { "@${it.username}" } ?: s(Res.string.friend_redacted)
    val action = when {
        list == FriendList.BLOCKED -> FriendAction.UNBLOCK
        list == FriendList.SUSPENDED && row.suspendedIncoming == true -> FriendAction.REMOVE
        list == FriendList.SUSPENDED && row.suspendedIncoming == false -> FriendAction.UNFOLLOW
        else -> null
    }
    var confirming by remember(row) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        if (action != null) TextButton({ confirming = true }, enabled = !locked,
            modifier = Modifier.testTag("friend-${action.name}-${row.id}")) { Text(actionName(action)) }
    }
    if (confirming && action != null) {
        val motion = rememberDialogMotion(action to row.id)
        val cancel = motion.exit { confirming = false }
        AlertDialog(onDismissRequest = cancel, modifier = motion.layer, title = { Text(actionName(action)) },
            text = { Text(title) }, confirmButton = {
                TextButton(motion.exit {
                    confirming = false
                    controller.change(action, row.person, row.id)
                }, Modifier.testTag("friend-confirm")) { Text(actionName(action)) }
            }, dismissButton = {
                TextButton(cancel) { Text(s(Res.string.friend_cancel_dialog)) }
            })
    }
}

@Composable
private fun FriendPerson(row: FollowRow, list: FriendList, locked: Boolean, controller: FriendController, model: TravelerViewModel) {
    val person = row.person ?: return
    var pending by remember(row.id, person.id) { mutableStateOf<FriendAction?>(null) }
    val requests = list == FriendList.INCOMING || list == FriendList.SENT
    val open = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, person.username)) }
    Row(Modifier.fillMaxWidth().heightIn(min = if (requests) 102.dp else 76.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        TravelerAvatar(profileInitials(person.name), 40.dp, person.avatar, Modifier.clickable(onClick = open))
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(onClick = open)) {
                Column(Modifier.weight(1f)) {
                    Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
                    Text("@${person.username}", fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val timestamp = row.createdAt?.travelerTimestamp() ?: row.timeLabel
                if (requests) timestamp?.let { Text(it, Modifier.widthIn(max = 120.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (requests) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val actions = if (list == FriendList.INCOMING) listOf(FriendAction.APPROVE, FriendAction.DECLINE)
                    else listOf(FriendAction.CANCEL)
                for (action in actions) {
                    val label = actionName(action)
                    val description = s(Res.string.friend_action_label, label, person.username)
                    Button({
                        if (action == FriendAction.APPROVE) controller.change(action, person, row.id)
                        else pending = action
                    }, Modifier.weight(1f).heightIn(min = 40.dp).testTag("friend-${action.name}-${row.id}")
                        .semantics { contentDescription = description }, enabled = !locked, shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(6.dp), colors = if (action == FriendAction.APPROVE)
                            ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)) { Text(label) }
                }
            }
        }
        if (!requests) {
            val action = if (list == FriendList.FOLLOWERS) FriendAction.REMOVE else FriendAction.UNFOLLOW
            val description = s(Res.string.friend_action_label, actionName(action), person.username)
            FilledTonalButton(open, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(12.dp, 5.dp)) {
                Text(s(Res.string.friend_profile))
            }
            IconButton({ pending = action }, enabled = !locked) { JournalIcon("panel_close", 20.dp, description = description) }
        }
    }
    pending?.let { action ->
        val block: (() -> Unit)? = if (action == FriendAction.DECLINE || action == FriendAction.REMOVE)
            ({ pending = FriendAction.BLOCK }) else null
        ConfirmFollow(action, person, { pending = null }, block) { controller.change(action, person, row.id) }
    }
}
