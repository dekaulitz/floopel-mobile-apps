package com.floopel.feature.traveler.presentation.trip

import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun OpenTripHeader(state: TravelerState, model: TravelerViewModel, trip: OpenTrip, language: String,
    windowStyle: @Composable (Boolean) -> Unit, onShare: (() -> Unit)?) {
    val first = state.openTripStops.value?.items?.minWithOrNull(compareBy(OpenTripStop::day, OpenTripStop::position))
    val photo = trip.banner ?: trip.previewSpot?.spot?.coverPhoto ?: first?.spot?.coverPhoto
    val area = trip.locations.firstOrNull()?.name ?: trip.previewSpot?.location?.name ?: first?.location?.name
    val months = stringArrayResource(Res.array.calendar_months_long)
    val dates = if (trip.startsOn == trip.endsOn && validTripDates(trip.startsOn, trip.endsOn))
        fullVisitDate(trip.startsOn, months = months)
        else tripCatalogDate(trip.startsOn, trip.endsOn, months)
    val time = first?.takeIf { it.day == 1 }?.arriveTime?.replace(':', '.')
    val location = s(Res.string.open_trip).uppercase() + (area?.let { "   /   " + it.uppercase() } ?: "")
    var showLocations by remember(trip.id) { mutableStateOf(false) }
    fun open(place: LocationReference) {
        showLocations = false
        model.open(TravelerRoute(Destination.DETAIL, place.id, CatalogKind.LOCATION.name))
    }
    Box(Modifier.fillMaxWidth().testTag("open-trip-cover")) {
        Media(photo?.url ?: trip.previewSpot?.spot?.coverUrl ?: first?.spot?.coverUrl, Modifier.matchParentSize(),
            photo?.alt?.takeIf { it.isNotBlank() }, FloopelIcons.Image)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x0A06071F), .35f to Color(0x3006071F), 1f to Color(0xEB06071F))))
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).heightIn(min = 232.dp)
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FloopelNavigationIconButton(model::back, Modifier.size(48.dp).background(MaterialTheme.colorScheme.surface, CircleShape)
                    .testTag("open-trip-back"), enabled = !state.busy) {
                    Icon(FloopelIcons.ArrowBack, s(Res.string.back), tint = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onShare != null) FloopelNavigationIconButton(onShare, Modifier.size(48.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape).testTag("open-trip-share"),
                        enabled = !state.busy) {
                        JournalIcon("trip_share", 23.dp, MaterialTheme.colorScheme.primary, s(Res.string.share_trip))
                    }
                    TripReportAction(state, model, language, windowStyle, floating = true)
                }
            }
            Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                val action = if (trip.locations.isEmpty()) Modifier else Modifier.clickable(role = Role.Button) {
                    if (trip.locations.size == 1) open(trip.locations.first()) else showLocations = true
                }
                Text(location, action, style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp, lineHeight = 16.sp, lineHeightStyle = lines, letterSpacing = 0.72.sp,
                    fontWeight = FontWeight.Bold), color = Color(0xFFEEF0FF))
                Text(trip.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 24.sp, lineHeight = 28.sp, lineHeightStyle = lines, letterSpacing = (-0.79).sp,
                    fontWeight = FontWeight.Bold), color = Color.White)
                Text(if (time.isNullOrBlank()) dates else "$dates · $time ${tripZoneAbbreviation(trip.timezone)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
                        letterSpacing = (-0.15).sp, lineHeightStyle = lines, fontWeight = FontWeight.SemiBold), color = Color.White)
            }
        }
    }
    if (showLocations) TravelSheet(s(Res.string.travel_route_title), { showLocations = false }) {
        trip.locations.forEach { place -> ActionRow(place.name, onClick = { open(place) }) }
    }
}

@Composable
internal fun TripOrganizerRow(organizer: OpenTripOrganizer, open: (String) -> Unit) {
    val name = tripIdentityLabel(organizer.displayName, organizer.username, s(Res.string.trip_organizer))
    val username = organizer.username.trim().removePrefix("@")
    val subtitle = listOfNotNull(s(Res.string.journal_org_label), username.takeIf { it.isNotEmpty() }?.let { "@$it" }).joinToString(" · ")
    ActionRow(name, subtitle, { open(username) }, enabled = username.isNotBlank(), minimumHeight = 66.dp, verticalPadding = 8.dp,
        titleStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
        leading = {
            val avatar = organizer.appearance?.avatarUrl
            if (avatar.isNullOrBlank()) {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center) {
                    com.floopel.feature.traveler.presentation.home.JournalIcon("nav_profile", 21.dp, MaterialTheme.colorScheme.primary)
                }
            } else TravelerAvatar(profileInitials(name).uppercase(), 40.dp, avatar)
        },
        trailing = {
            if (username.isNotBlank()) Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                com.floopel.feature.traveler.presentation.home.JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary)
            }
        })
}
