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
import androidx.compose.ui.graphics.Brush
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
internal fun FriendPreferences(state: TravelerState, model: TravelerViewModel) {
    val controller = model.friends?.takeIf { it.notificationsAvailable } ?: return
    val ui = controller.visible(state)
    Column(Modifier.fillMaxWidth()) {
        Text(s(Res.string.friend_notice).uppercase(), Modifier.padding(vertical = 8.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        if (ui.loading && ui.preferences == null) {
            LoadingLayout(Modifier.testTag("friend-settings-loading")) { phase ->
                repeat(4) {
                    Row(Modifier.fillMaxWidth().height(66.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        LoadingBlock(Modifier.fillMaxWidth(.62f).height(16.dp), phase)
                        LoadingBlock(Modifier.size(52.dp, 32.dp), phase, shape = CircleShape)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        ui.preferences?.let { prefs ->
            @Composable fun setting(label: String, on: Boolean, change: (Boolean) -> FriendPush) {
                Box(Modifier.fillMaxWidth().heightIn(min = 66.dp), contentAlignment = Alignment.CenterStart) {
                    FloopelSwitchRow(label, on, !ui.locked) { controller.save(change(it)) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            setting(s(Res.string.friend_requests_title), prefs.incoming) { prefs.copy(incoming = it) }
            setting(s(Res.string.friend_approved), prefs.approved) { prefs.copy(approved = it) }
            setting(s(Res.string.friend_new_plan), prefs.itinerary) { prefs.copy(itinerary = it) }
            setting(s(Res.string.friend_trip_open), prefs.tripOpen) { prefs.copy(tripOpen = it) }
            Text(s(Res.string.friend_push_hint), Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FriendFeedback(ui, controller)
    }
}

@Composable
internal fun FriendNotification(notification: TravelerNotification, time: String, model: TravelerViewModel) {
    val event = notification.friend ?: return
    val available = event.routeOrNull() != null
    val unread = notification.readAt == null
    val status = s(if (unread) Res.string.notification_unread else Res.string.notification_read)
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { model.openNotification(notification.id) },
        modifier = Modifier.fillMaxWidth().testTag("notification-card-${notification.id}").semantics { stateDescription = status }) {
        Row(Modifier.heightIn(min = 96.dp).padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (available && !event.avatar.isNullOrBlank()) {
                val ring = Brush.linearGradient(0f to Color(0xff7d75ff), .53f to Color(0xff4738c7), 1f to Color(0xfffa807a))
                TravelerAvatar("", 34.dp, event.avatar, Modifier.size(40.dp).border(1.5.dp, ring, CircleShape).padding(3.dp))
            } else Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                val icon = when (event.event.takeIf { available }) {
                    FriendEvent.REQUEST -> "nav_community"
                    FriendEvent.APPROVED -> "action_check"
                    FriendEvent.ITINERARY -> "feed_book"
                    FriendEvent.TRIP -> "trip_public"
                    null -> "bell"
                }
                JournalIcon(icon, 20.dp, colors.primary)
            }
            Column(Modifier.weight(1f).align(Alignment.Top), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (available) notification.title else s(Res.string.friend_activity_gone),
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp)
                if (available && event.subject.isNotBlank()) Text(event.subject, color = colors.primary,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
                Text(time, fontSize = 13.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
            }
            if (unread) Box(Modifier.align(Alignment.Top).padding(top = 10.dp).size(8.dp).background(colors.primary, CircleShape))
        }
    }
}
