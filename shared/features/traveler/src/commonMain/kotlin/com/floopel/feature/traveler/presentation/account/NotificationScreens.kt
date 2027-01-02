package com.floopel.feature.traveler.presentation.account

import com.floopel.feature.traveler.presentation.friends.*

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.quest.InvitationPreviewCard
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.feature.traveler.domain.repository.TravelerDeviceNotifications
import com.floopel.feature.traveler.domain.repository.DeviceNotificationState
import com.floopel.feature.traveler.domain.repository.DeviceNotificationStatus
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelSwitchRow
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.flow.distinctUntilChanged

/** Inbox reads and OS/provider delivery are separate capabilities; delivery never acknowledges an item. */
@Composable
internal fun NotificationScreen(state: TravelerState, model: TravelerViewModel, device: TravelerDeviceNotifications? = null) {
    if (state.route.destination == Destination.NOTIFICATION_DETAIL && state.route.extra == LegalNoticeOrigin) {
        LegalNoticePreview(state, model)
        return
    }
    if (state.route.checkingGroupInvitation && state.notification.failure == null) {
        Column(Modifier.fillMaxSize().testTag("notification-invitation-wait")) {
            JournalToolbar(s(Res.string.profile_invitation_hub), model::back)
            Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { InvitationReaderLoading() }
        }
        return
    }
    val deviceState = device?.state?.collectAsStateWithLifecycle()?.value ?: DeviceNotificationState()
    val asking = state.route.destination == Destination.NOTIFICATION_DEVICE && state.route.extra == "permission"
    // Declining the explanation is local. It does not change Android's permission state.
    var declined by rememberSaveable(asking, state.identity.generation) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        val opening = state.route.destination == Destination.NOTIFICATION_OPEN
        val unavailable = opening && state.notification.failure?.status in setOf(403, 404)
        val title = when (state.route.destination) {
            Destination.NOTIFICATION_DEVICE -> when {
                !asking -> Res.string.notification_device
                declined -> Res.string.journal_push_off
                else -> Res.string.journal_permission
            }
            Destination.NOTIFICATION_DETAIL -> Res.string.notification_detail
            Destination.NOTIFICATION_OPEN -> when {
                state.notification.failure == null -> Res.string.notification_detail
                !unavailable -> Res.string.notification_opening
                state.notification.failure?.status == 403 -> Res.string.journal_notice_access
                state.notification.failure?.code == "TARGET_UNAVAILABLE" -> Res.string.notification_unavailable_title
                else -> Res.string.journal_notice_missing
            }
            else -> if (state.notifications.value?.items?.isEmpty() == true && state.notificationClass == null && state.notifications.failure == null) Res.string.journal_inbox else Res.string.notifications
        }
        JournalToolbar(s(title), model::back,
            showBackSurface = state.route.destination != Destination.NOTIFICATION_DETAIL ||
                state.notification.value?.targetUrl != null,
            actions = {
                if (state.route.destination == Destination.NOTIFICATIONS &&
                    (state.notificationClass != null || !state.notifications.value?.items.isNullOrEmpty())) {
                    var menu by remember { mutableStateOf(false) }
                    FloopelNavigationIconButton({ menu = true }) {
                        Icon(FloopelIcons.MoreVert, s(Res.string.journal_inbox_filter))
                    }
                    if (menu) TravelerChoiceSheet(
                        title = s(Res.string.journal_inbox_filter),
                        options = listOf(null, NotificationClass.ACTIVITY, NotificationClass.SYSTEM),
                        selected = state.notificationClass,
                        label = { kind ->
                            s(when (kind) {
                                NotificationClass.ACTIVITY -> Res.string.filter_activity
                                NotificationClass.SYSTEM -> Res.string.filter_system
                                null -> Res.string.all
                            })
                        },
                        optionTag = { "notification-filter-${it?.wireValue ?: "all"}" },
                        dismiss = { menu = false },
                        select = model::notificationFilter,
                    )
                }
            },
        )
        when (state.route.destination) {
            Destination.NOTIFICATIONS -> NotificationInbox(state, model)
            Destination.NOTIFICATION_DEVICE -> when {
                !asking -> DevicePreferences(deviceState.status, device, model, state)
                declined -> StatusSummary(s(Res.string.journal_device_push_off), s(Res.string.journal_inbox_available)) {
                    FloopelButton(s(Res.string.retry), { declined = false }, Modifier.fillMaxWidth(), inset = false)
                    FloopelButton(s(Res.string.profile_settings), {
                        model.open(TravelerRoute(Destination.PROFILE_SETTINGS))
                    }, Modifier.fillMaxWidth(), secondary = true, inset = false)
                }
                else -> StatusSummary(s(Res.string.journal_push_ask), s(Res.string.journal_push_explain)) {
                    FloopelButton(s(Res.string.journal_allow), {
                        model.back()
                        device?.activate()
                    }, Modifier.fillMaxWidth(), inset = false)
                    FloopelButton(s(Res.string.journal_deny), { declined = true },
                        Modifier.fillMaxWidth(), secondary = true, inset = false)
                }
            }
            Destination.NOTIFICATION_DETAIL -> NotificationDetail(state, model)
            else -> {
                when {
                    unavailable -> {
                        val original = state.notifications.value?.items?.firstOrNull { it.id == state.route.id }
                            ?: state.notification.value?.takeIf { it.id == state.route.id }
                        UnavailableNotice(original, state.notification.failure?.status == 403, model::returnToNotifications)
                    }
                    state.notification.failure != null -> FullNotificationStatus(
                        s(Res.string.notification_load_error), s(Res.string.notification_load_error_body),
                        s(Res.string.retry), model::refresh)
                    else -> NotificationDetailSkeleton()
                }
            }
        }
    }
}

@Composable
private fun DevicePreferences(status: DeviceNotificationStatus, device: TravelerDeviceNotifications?,
    model: TravelerViewModel, state: TravelerState) {
    val enabled = status == DeviceNotificationStatus.ENABLED
    var wanted by remember(status) { mutableStateOf(enabled) }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(s(Res.string.journal_push_title), style = MaterialTheme.typography.titleLarge.copy(
            lineHeightStyle = lines, fontSize = 20.sp, lineHeight = 24.sp,
            letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold))
        val ready = device != null && status != DeviceNotificationStatus.UNAVAILABLE && status != DeviceNotificationStatus.REGISTERING
        FloopelSwitchRow(s(Res.string.journal_push), wanted, ready) { wanted = it }
        Text(s(Res.string.journal_push_body), style = MaterialTheme.typography.bodyLarge.copy(
            lineHeightStyle = lines, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp))
        when (status) {
            DeviceNotificationStatus.UNAVAILABLE -> Body(s(Res.string.notification_device_unavailable_body))
            DeviceNotificationStatus.REGISTERING -> Body(s(Res.string.notification_registering))
            DeviceNotificationStatus.DENIED -> Body(s(Res.string.notification_permission_denied_body))
            DeviceNotificationStatus.REGISTRATION_FAILED -> Body(s(Res.string.notification_device_unavailable))
            else -> Unit
        }
        val system = enabled || status == DeviceNotificationStatus.DENIED
        FloopelButton(s(if (system && wanted != enabled) Res.string.notification_open_settings
            else Res.string.journal_save_choice), {
            when {
                system -> device?.openSettings()
                status == DeviceNotificationStatus.PERMISSION_REQUIRED ->
                    model.open(TravelerRoute(Destination.NOTIFICATION_DEVICE, extra = "permission"))
                else -> device?.activate()
            }
            wanted = enabled
        }, Modifier.fillMaxWidth(), inset = false, enabled = ready && wanted != enabled,
            colors = ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = .38f),
                disabledContentColor = MaterialTheme.colorScheme.onPrimary,
            ))
        FriendPreferences(state, model)
    }
}

@Composable
private fun NotificationInbox(state: TravelerState, model: TravelerViewModel) {
    val page = state.notifications.value
    val socialInbox = model.friends?.notificationsAvailable == true &&
        page?.items?.let { it.isNotEmpty() && it.all { item -> item.friend != null } } == true
    val scroll = rememberLazyListState()
    LaunchedEffect(state.notificationClass) { scroll.scrollToItem(0) }
    LaunchedEffect(page?.page, state.notifications.loading, state.notifications.failure, state.notificationClass) {
        if (page != null && page.page < page.totalPages && !state.notifications.loading && state.notifications.failure == null) {
            snapshotFlow { (scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= scroll.layoutInfo.totalItemsCount - 3 }
                .distinctUntilChanged().collect { if (it) model.more() }
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("notification-inbox"), state = scroll,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (page != null && page.items.isNotEmpty() && state.unread.failure == null) state.unread.value?.let { count ->
                item("unread") {
                    Text(if (count == 0) s(Res.string.notification_read).uppercase()
                        else "$count ${s(Res.string.notification_unread_summary).uppercase()}", color = MaterialTheme.colorScheme.primary,
                        modifier = if (socialInbox) Modifier.padding(top = 10.dp, bottom = 12.dp)
                            else Modifier.padding(bottom = 5.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = 0.72.sp, lineHeight = 16.sp, style = MaterialTheme.typography.labelMedium.copy(
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
            }
            if (page == null || page.items.isEmpty() && (state.notifications.loading || state.notifications.failure != null)) {
                if (state.notifications.failure != null) item("error") {
                    NotificationStatus(647.dp, s(Res.string.notification_load_error),
                        s(Res.string.notification_load_error_body), s(Res.string.retry), model::refresh)
                } else item("loading") { NotificationInboxSkeleton() }
            } else if (page.items.isEmpty()) item(key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(s(Res.string.journal_no_news), style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                            fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                        Text(s(Res.string.journal_no_news_body), style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                            fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FloopelButton(s(Res.string.journal_setup_push), { model.open(TravelerRoute(Destination.NOTIFICATION_DEVICE)) },
                        Modifier.fillMaxWidth().testTag("notification-enable"), inset = false)
                    FloopelButton(s(Res.string.home), { model.tab(Destination.HOME) }, Modifier.fillMaxWidth(), secondary = true, inset = false)
                }
            } else {
                if (state.invitationLink.failure != null)
                    item("notification-target") { InvitationReadStatus(state, model) }
                items(page.items, key = { "notification-${it.id}" }) { NotificationCard(it, model) }
                item("push") {
                    FloopelButton(s(Res.string.journal_push_button), { model.open(TravelerRoute(Destination.NOTIFICATION_DEVICE)) },
                        Modifier.padding(top = if (socialInbox) 0.dp else 7.dp).fillMaxWidth().testTag("notification-enable"),
                        secondary = true, inset = false, colors = if (socialInbox) ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ) else null)
                }
                if (state.notificationAppending && state.notifications.loading) item(key = "append-loading") {
                    LoadingRows(1, avatar = true)
                }
                state.notifications.failure?.let { failure -> item(key = "append-error") {
                    Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(s(Res.string.notification_append_error), style = MaterialTheme.typography.titleSmall)
                            Text(s(Res.string.notification_append_error_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (failure.retryAtMillis > 0) ErrorPanel(failure, if (state.notificationAppending) model::more else model::refresh)
                            else FloopelButton(s(Res.string.retry), if (state.notificationAppending) model::more else model::refresh, Modifier.fillMaxWidth())
                        }
                    }
                } }
            }
        }
        if (state.invitationLink.loading) LoadingTextBlock()
    }
}

/** Match the count, circular icons and two-line rows in the inbox without exposing fake actions. */
@Composable
private fun NotificationInboxSkeleton() {
    LoadingLayout { phase ->
        LoadingBlock(Modifier.padding(vertical = 2.dp).width(112.dp).height(12.dp), phase)
        Spacer(Modifier.height(7.dp))
        repeat(4) { index ->
            if (index > 0) Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(Modifier.size(40.dp).clip(CircleShape), phase)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth(if (index % 2 == 0) .81f else .65f).height(16.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.55f).height(12.dp), phase)
                }
                Spacer(Modifier.width(20.dp))
            }
        }
    }
}

@Composable
private fun NotificationDetailSkeleton() {
    LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) { phase ->
        LoadingBlock(Modifier.fillMaxWidth(.65f).height(20.dp), phase)
        Spacer(Modifier.height(20.dp))
        LoadingBlock(Modifier.fillMaxWidth().height(14.dp), phase)
        Spacer(Modifier.height(8.dp))
        LoadingBlock(Modifier.fillMaxWidth(.8f).height(14.dp), phase)
    }
}

/** The list can explain an unread invitation, but cannot restore or authorize its target. */
@Composable
internal fun UnavailableNotice(original: TravelerNotification?, denied: Boolean, back: () -> Unit) {
    val invitation = original?.kind == "trip.invitation_received"
    StatusSummary(
        s(when {
            original?.friend != null -> Res.string.friend_activity_gone
            invitation -> Res.string.journal_notice_invitation
            else -> Res.string.journal_notice_cannot_open
        }),
        s(if (denied) Res.string.journal_notice_denied else Res.string.journal_notice_gone),
        if (original != null && original.readAt == null) s(Res.string.journal_notice_still_unread) else null,
    ) {
        FloopelButton(s(Res.string.journal_back_to_inbox), back, Modifier.fillMaxWidth(), inset = false)
    }
}

@Composable
private fun TravelerNotification.invitationHeading() = s(when {
    kind == "quest.group_invitation_received" -> Res.string.invitation_notice_group
    invitationTripVisibility == TripVisibility.PUBLIC -> Res.string.invitation_notice_public
    invitationTripVisibility == TripVisibility.PRIVATE -> Res.string.invitation_notice_private
    else -> Res.string.invitation_notice_trip
})

@Composable
private fun InvitationReadStatus(state: TravelerState, model: TravelerViewModel) {
    when {
        state.invitationLink.loading -> LoadingTextBlock()
        state.invitationLink.failure != null -> ErrorPanel(state.invitationLink.failure, model::refresh)
    }
}

@Composable
private fun NotificationCard(notification: TravelerNotification, model: TravelerViewModel) {
    val time = notification.occurredAt.travelerTimestamp()
    if (model.friends?.notificationsAvailable == true && notification.friend != null) {
        FriendNotification(notification, time, model)
        return
    }
    val status = s(if (notification.readAt == null) Res.string.notification_unread else Res.string.notification_read)
    val icon = if (notification.classification == NotificationClass.SYSTEM) "notification_settings" else "mail"
    if (notification.isDiscussionNotice) {
        val colors = MaterialTheme.colorScheme
        Surface(onClick = { model.previewInboxItem(notification.id) },
            modifier = Modifier.fillMaxWidth().testTag("notification-card-${notification.id}")) {
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    JournalIcon("settings_chat", 21.dp, colors.primary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(notification.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(notification.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("$time · $status", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                if (notification.readAt == null) Box(Modifier.padding(top = 6.dp).size(8.dp).background(colors.primary, CircleShape))
            }
        }
        return
    }
    if (notification.invitationTarget != null && notification.invitationTitle != null) {
        val colors = MaterialTheme.colorScheme
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        val openContent = { model.openInvitationTitle(notification.id) }
        val trip = notification.invitationTarget?.destination == Destination.TRIP
        Surface(onClick = { if (trip) openContent() else model.previewInboxItem(notification.id) },
            modifier = Modifier.fillMaxWidth().testTag("notification-card-${notification.id}")) {
            Row(Modifier.heightIn(min = 98.dp).padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    JournalIcon(icon, 21.dp, colors.primary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(notification.invitationHeading(), fontSize = 17.sp, lineHeight = 23.sp,
                        style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lines),
                        letterSpacing = (-.255).sp, fontWeight = FontWeight.SemiBold)
                    val label = Modifier.fillMaxWidth().testTag("notification-title-${notification.id}")
                    Text(notification.invitationTitle, if (trip) label else label.clickable(role = Role.Button, onClick = openContent),
                        color = colors.primary, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines), letterSpacing = (-.225).sp)
                    Text("$time · $status", color = colors.onSurfaceVariant, fontSize = 14.sp, lineHeight = 19.sp,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines))
                }
                JournalIcon("settings_arrow", 20.dp, colors.primary)
            }
        }
        return
    }
    JournalLink(notification.title.ifBlank { s(Res.string.notification_unavailable_title) }, icon, "$time · $status",
        modifier = Modifier.testTag("notification-card-${notification.id}")) {
        model.previewInboxItem(notification.id)
    }
}

@Composable
private fun NotificationDetail(state: TravelerState, model: TravelerViewModel) {
    if (state.notification.value == null && state.notification.failure == null) {
        NotificationDetailSkeleton()
        return
    }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val invitation = state.notification.value?.takeIf { notice ->
        notice.id == state.route.id && (notice.invitationTarget != null ||
            notificationRoute(notice.targetUrl)?.destination == Destination.QUEST_GROUP_INVITATION)
    }
    if (invitation != null && !state.notification.loading && state.notification.failure == null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val target = invitation.invitationTarget
            Text(if (target == null) invitation.title else invitation.invitationHeading(),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
            Text(invitation.body, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                letterSpacing = (-0.24).sp, lineHeightStyle = lines))
            if (target != null && invitation.invitationTitle != null) {
                InvitationPreviewCard(invitation.invitationTitle, !state.busy && !state.invitationLink.loading,
                    true, { model.openInvitationTitle(invitation.id) }, trip = target.destination == Destination.TRIP,
                    tag = "notification-content-link")
            }
            InvitationReadStatus(state, model)
            if (target == null || target.destination == Destination.QUEST_GROUP_INVITATION) {
                FloopelButton(s(Res.string.notification_open_invitation), model::checkGroupInvitation,
                    Modifier.fillMaxWidth().testTag("notification-open-invitation"),
                    enabled = !state.busy && !state.invitationLink.loading, inset = false)
            }
        }
        return
    }
    val metadata = MaterialTheme.typography.bodySmall.copy(
        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal,
        letterSpacing = (-0.21).sp, lineHeightStyle = lines)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.notification, model::refresh, loading = { LoadingTextBlock(4) }) { notice ->
            Text(s(if (notice.classification == NotificationClass.SYSTEM) Res.string.filter_system else Res.string.filter_activity),
                Modifier.heightIn(min = 20.dp).wrapContentHeight(), style = metadata, color = MaterialTheme.colorScheme.primary)
            Text(notice.title.ifBlank { s(Res.string.notification_unavailable_title) }, Modifier.heightIn(min = 34.dp).wrapContentHeight(),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.36).sp, lineHeightStyle = lines))
            Text(notice.occurredAt.travelerTimestamp(),
                Modifier.heightIn(min = 21.dp).wrapContentHeight(), style = metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The compact button contributes another 4 dp above its touch target.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(notice.body.ifBlank { s(Res.string.notification_unavailable_body) }, Modifier.heightIn(min = 48.dp).wrapContentHeight(),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                FloopelButton(s(Res.string.notification_return), model::returnToNotifications, Modifier.fillMaxWidth(), secondary = true,
                    outlineColor = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun NotificationStatus(minHeight: Dp, title: String?, body: String, action: String? = null, onAction: () -> Unit = {},
    secondaryAction: String? = null, onSecondary: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().heightIn(min = minHeight).padding(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(Res.getUri("files/notification_status.svg"), null, Modifier.size(176.dp, 117.333.dp), contentScale = ContentScale.Fit)
        if (title != null) Text(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
        Text(body, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) FloopelButton(action, onAction, Modifier.fillMaxWidth())
        if (secondaryAction != null) FloopelButton(secondaryAction, onSecondary, Modifier.fillMaxWidth(), secondary = true)
    }
}

@Composable
private fun FullNotificationStatus(title: String?, body: String, action: String? = null, onAction: () -> Unit = {},
    secondaryAction: String? = null, onSecondary: () -> Unit = {}) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            NotificationStatus(height, title, body, action, onAction, secondaryAction, onSecondary)
        }
    }
}
