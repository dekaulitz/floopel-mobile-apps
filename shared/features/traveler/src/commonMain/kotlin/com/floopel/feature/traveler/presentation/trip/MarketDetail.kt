package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
internal fun MarketOrganizer(host: OpenTripOrganizer, enabled: Boolean, discuss: (() -> Unit)?, open: (String) -> Unit) {
    val name = tripIdentityLabel(host.displayName, host.username, s(Res.string.trip_organizer))
    val username = host.username.trim().removePrefix("@")
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).testTag("market-organizer")
            .clickable(enabled && username.isNotBlank(), role = Role.Button, onClickLabel = s(Res.string.journal_open_public_profile)) {
                open(username)
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TravelerAvatar(profileInitials(name).uppercase(), 46.dp, host.photoUrl ?: host.appearance?.avatarUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, style = type.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold))
                Text(listOfNotNull(s(Res.string.market_public_host), username.takeIf(String::isNotBlank)?.let { "@$it" })
                    .joinToString("  ·  "), style = type.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    color = colors.onSurfaceVariant)
            }
        }
        if (discuss != null) Surface(discuss, Modifier.heightIn(min = 48.dp).testTag("reader-comments"), enabled = enabled,
            shape = FloopelShape.pill, color = colors.primaryContainer, contentColor = colors.primary) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                JournalIcon("settings_chat", 20.dp, colors.onSurfaceVariant)
                Text(s(Res.string.market_public_ask), style = type.labelLarge)
            }
        }
    }
}

@Composable
private fun MarketInfo(icon: String, title: String, subtitle: String?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            JournalIcon(icon, 20.dp, colors.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp,
                lineHeight = 20.sp, fontWeight = FontWeight.SemiBold))
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp))
        }
    }
}

@Composable
internal fun MarketDetails(trip: OpenTrip, page: OpenTripStopPage?, months: List<String>) {
    val info = trip.publicInfo
    val zone = remember(trip.timezone) { runCatching { TimeZone.of(trip.timezone) }.getOrNull() }
    val start = zone?.let { trip.registrationOpensAt?.toLocalDateTime(it) }
    val end = zone?.let { trip.registrationClosesAt?.toLocalDateTime(it) }
    info.meetingArea?.let {
        MarketInfo("pin", s(Res.string.market_public_meeting, it), trip.locations.joinToString(" · ") { place -> place.name })
    }
    val activity = listOfNotNull(info.activityLabel, if (info.soloFriendly == true) s(Res.string.market_public_solo) else null)
    if (activity.isNotEmpty()) {
        val stops = page?.items?.sortedWith(compareBy(OpenTripStop::day, OpenTripStop::position))
        MarketInfo("route", activity.joinToString("  ·  "), stops?.take(2)?.joinToString(" → ") { it.spot.title })
    }
    if (trip.canApply && zone != null && start != null && end != null && start < end) {
        val range = tripCatalogDate(start.date.toString(), end.date.toString(), months)
        val clock = end.hour.toString().padStart(2, '0') + "." + end.minute.toString().padStart(2, '0') +
            " " + tripZoneAbbreviation(zone, requireNotNull(trip.registrationClosesAt))
        MarketInfo("registration_calendar", s(Res.string.market_public_registration, range),
            s(Res.string.market_public_deadline, clock, end.date.travelerDate(months)),
            Modifier.testTag("open-trip-registration").semantics { stateDescription = registrationDateTime(start, months) })
    } else OpenTripRegistrationPanel(trip, months)
}

@Composable
internal fun MarketCapacity(trip: OpenTrip) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val people = trip.participants.orEmpty()
    var expanded by rememberSaveable(trip.id) { mutableStateOf(false) }
    val names = people.take(2).map { it.displayName.trim().substringBefore(' ') }.filter(String::isNotBlank)
    val caption = when (names.size) {
        2 -> s(Res.string.market_public_joined, s(Res.string.market_public_two, names.first(), names.last()))
        1 -> s(Res.string.market_public_joined, names.first())
        else -> if (trip.participantCount == 0) s(Res.string.trip_no_participants) else null
    }
    val more = if (people.isEmpty()) Modifier else Modifier.clickable(role = Role.Button,
        onClickLabel = s(Res.string.trip_joined_people)) { expanded = !expanded }
    Surface(Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow) {
        Row(Modifier.testTag("market-capacity").then(more).heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (people.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                people.take(2).forEach {
                    TravelerAvatar(profileInitials(it.displayName).uppercase(), 40.dp, it.photoUrl,
                        modifier = Modifier.border(2.dp, colors.surface, CircleShape), labelStyle = type.labelSmall.copy(fontSize = 13.sp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(s(Res.string.market_public_participants, trip.participantCount, trip.participantLimit),
                    style = type.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold))
                if (caption != null) Text(caption, color = colors.onSurfaceVariant,
                    style = type.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp))
            }
            Text(s(Res.string.market_public_left, trip.remainingParticipants), color = colors.tertiary,
                style = type.labelSmall.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))
        }
    }
    if (expanded && people.isNotEmpty()) OpenTripParticipants(people, trip.participantLimit)
}

@Composable
internal fun MarketApply(host: OpenTripOrganizer, enabled: Boolean, apply: () -> Unit) {
    val name = host.displayName.trim().substringBefore(' ')
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FloopelButton(s(Res.string.market_public_apply), apply, Modifier.fillMaxWidth().testTag("trip-application-open-form"),
            enabled = enabled, inset = false)
        Text(if (name.isBlank()) s(Res.string.market_public_apply_generic) else s(Res.string.market_public_apply_note, name),
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp))
    }
}
