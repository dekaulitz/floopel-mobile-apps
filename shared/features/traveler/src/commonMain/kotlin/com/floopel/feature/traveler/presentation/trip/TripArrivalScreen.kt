package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.StringResource

@Composable
private fun MemberVisitDay(day: Int, start: String, scheduledDays: Int) {
    if (day < 1) return
    val date = if (day <= scheduledDays) fullVisitDate(start, day - 1) else null
    Text(listOfNotNull(s(Res.string.day, day), date).joinToString("  ·  "),
        Modifier.testTag("member-visit-day-$day"), color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
}

internal enum class TripLanding(val toolbar: StringResource) {
    APPROVED(Res.string.trip_yours),
    VISITS(Res.string.travel_route_title),
    TRANSFER(Res.string.trip_start_private),
    JOINED(Res.string.trip_start_private),
    ROUTE_SUMMARY(Res.string.journal_active_member),
    DAYS(Res.string.journal_active_member),
    UPDATED(Res.string.arrival_schedule_updated),
}

// An invitation response has no membership payload. Never infer access from the route alone.
internal val TravelerState.tripLanding: TripLanding?
    get() {
        if (route.destination != Destination.TRIP || route.extra.isNotEmpty() || !identity.signedIn ||
            tripAction != null || trip.loading || trip.failure != null) return null
        val current = trip.value?.takeIf { it.id == route.id && it.status == TripStatus.ACTIVE } ?: return null
        val visibility = current.capabilities?.visibility ?: return null
        if (current.role == TripCallerRole.ORGANIZER) {
            return TripLanding.UPDATED.takeIf {
                visibility == TripVisibility.PRIVATE && route.tripArrival == TripArrival.SCHEDULE_SAVED
            }
        }
        if (current.role != TripCallerRole.PARTICIPANT) return null
        return when (route.tripArrival) {
            TripArrival.VISITS -> TripLanding.VISITS
            TripArrival.TRANSFER -> TripLanding.TRANSFER.takeIf { visibility == TripVisibility.PRIVATE }
            TripArrival.ACCEPTED, TripArrival.ACCEPTED_SUMMARY -> when {
                visibility != TripVisibility.PRIVATE -> null
                current.startsOn != current.endsOn -> TripLanding.DAYS
                route.tripArrival == TripArrival.ACCEPTED_SUMMARY -> TripLanding.ROUTE_SUMMARY
                else -> TripLanding.JOINED
            }
            null -> TripLanding.APPROVED.takeIf {
                visibility == TripVisibility.PUBLIC && !openTrip.loading && openTrip.failure == null &&
                    openTrip.value?.let { detail ->
                        detail.id == current.id && detail.viewer == OpenTripViewer.PARTICIPANT &&
                            detail.applicationStatus == TripApplicationStatus.APPROVED
                    } == true
            }
            else -> null
        }
    }

@Composable
internal fun TripArrivalScreen(state: TravelerState, model: TravelerViewModel, landing: TripLanding) {
    val trip = state.trip.value ?: return
    val profile = state.profile.value
    val name = profile?.firstName?.trim()?.takeIf { it.isNotEmpty() }
    val months = travelerMonths()
    val dates = tripCatalogDate(trip.startsOn, trip.endsOn, months)
    val fullRoute = { model.open(TravelerRoute(Destination.TRIP, trip.id, tripArrival = TripArrival.ROUTE)) }
    val trips = { model.open(TravelerRoute(Destination.TRIPS)) }
    val ready = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome
    val tag = Modifier.testTag("trip-arrival-" + landing.name.lowercase())
    if (landing == TripLanding.VISITS) {
        MemberRouteScreen(state, model, trip, tag, fullRoute)
        return
    }
    if (landing == TripLanding.APPROVED) {
        ApprovedMemberTrip(state, model, trip, tag) {
            model.open(TravelerRoute(Destination.TRIP, trip.id, tripArrival = TripArrival.VISITS))
        }
        return
    }
    if (landing == TripLanding.JOINED) {
        ActionFeedback(s(Res.string.journal_active_member), s(Res.string.arrival_joined, name ?: s(Res.string.trip_you), trip.name, dates),
            caution = false) {
            FloopelButton(s(Res.string.trip_yours), trips, Modifier.fillMaxWidth().then(tag), inset = false)
            FloopelButton(s(Res.string.application_view_route), fullRoute, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
        return
    }
    val organizer = state.members.value?.takeIf { !state.members.loading && state.members.failure == null }
        ?.singleOrNull { it.active && it.role == TripRole.ORGANIZER }
        ?.let { tripIdentityLabel(it.displayName, it.username, "") }?.takeIf { it.isNotBlank() }
    val subtitle = when (landing) {
        TripLanding.DAYS -> dates + " · " + s(Res.string.arrival_member_joined, name ?: s(Res.string.trip_you))
        TripLanding.UPDATED -> tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths()) +
            " · " + tripZoneAbbreviation(trip.timezone)
        TripLanding.ROUTE_SUMMARY -> listOfNotNull(tripCatalogDate(trip.startsOn, trip.endsOn, months), organizer).joinToString(" · ")
        else -> dates
    }
    val contentWidth = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
    Column(tag.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusHeading(trip.name, subtitle, contentWidth)
        if (landing == TripLanding.DAYS) {
            FloopelButton(s(Res.string.sent_invite_back), fullRoute, contentWidth, inset = false)
            return@Column
        }
        val lines = mutableListOf<String>()
        if (landing != TripLanding.ROUTE_SUMMARY && organizer != null) lines.add(organizer + " · " + s(Res.string.arrival_organizer))
        if (landing == TripLanding.TRANSFER && profile != null) {
            val person = tripIdentityLabel((profile.firstName + " " + profile.lastName).trim(), profile.username, s(Res.string.trip_you))
            lines.add(person + " · " + s(Res.string.journal_active_member))
        }
        val stops = state.memberStops(trip)
        for ((day, visits) in stops.groupBy { it.day }) {
            val dayTitle = if (landing == TripLanding.UPDATED || trip.startsOn != trip.endsOn) s(Res.string.day, day) + " · " else ""
            lines.add(dayTitle + visits.joinToString(" → ") {
                val time = if (landing == TripLanding.TRANSFER && it.arriveTime.isNotBlank()) it.arriveTime.replace(':', '.') + " " else ""
                time + it.label
            })
        }
        if (lines.isNotEmpty()) {
            Surface(onClick = fullRoute, modifier = contentWidth.testTag("arrival-view-route"), enabled = !state.busy,
                shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                StatusMessage(lines.joinToString("\n"), contentPadding = if (landing == TripLanding.ROUTE_SUMMARY) 15.5.dp else 16.dp)
            }
        } else FloopelButton(s(Res.string.application_view_route), fullRoute, contentWidth, secondary = true, inset = false)
        if (landing == TripLanding.ROUTE_SUMMARY) {
            FloopelButton(s(Res.string.invite_others), { model.back() }, contentWidth, inset = false)
        }
        if (landing == TripLanding.UPDATED) {
            if (trip.capabilities?.canInvite == true) FloopelButton(s(Res.string.journal_view_invite), {
                model.open(TravelerRoute(Destination.INVITATIONS, trip.id))
            }, Modifier.fillMaxWidth(), enabled = ready, inset = false)
        } else {
            FloopelButton(s(Res.string.trip_leave), { model.requestTripLifecycle(TripLifecycleAction.LEAVE) },
                contentWidth, enabled = ready, secondary = landing == TripLanding.ROUTE_SUMMARY, inset = false)
        }
        if (landing != TripLanding.ROUTE_SUMMARY) {
            FloopelButton(s(Res.string.trip_yours), trips, contentWidth, secondary = true, inset = false)
        }
    }
}

internal fun TravelerState.memberStops(trip: TravelerTrip): List<OwnedStop> =
    plan.value?.takeIf {
        !plan.loading && plan.failure == null && it.itineraryId.isNotBlank() && it.itineraryId == trip.workingItineraryId
    }?.stops.orEmpty().sortedWith(compareBy({ it.day }, { it.position }))

@Composable
private fun MemberVisitRow(state: TravelerState, model: TravelerViewModel, trip: TravelerTrip, visit: OwnedStop) {
    val spot = state.stopCards[visit.spotId]?.takeIf { it.id == visit.spotId && it.kind == CatalogKind.SPOT }
    TripRouteRow(spot, visit.label, visit.arriveTime, visit.durationMinutes, visit.note, trip.timezone,
        open = spot?.let { { model.openEntry(it) } })
}

@Composable
private fun MemberRouteScreen(state: TravelerState, model: TravelerViewModel, trip: TravelerTrip,
    modifier: Modifier, openTrip: () -> Unit) {
    val date = if (trip.startsOn == trip.endsOn) fullVisitDate(trip.startsOn)
        else tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    StatusSummary(trip.name, date, modifier = modifier) {
        val visits = state.memberStops(trip)
        val failure = state.plan.failure
        when {
            state.plan.loading -> LoadingRows(2)
            failure != null -> ErrorPanel(failure, model::refresh)
            visits.isEmpty() -> Body(s(Res.string.trip_schedule_unavailable))
            else -> for ((day, stops) in visits.groupBy { it.day }) {
                val count = s(if (stops.size == 1) Res.string.trip_one_spot else Res.string.spot_total, stops.size)
                Text(s(Res.string.day, day) + "  ·  " + count, color = MaterialTheme.colorScheme.primary,
                    fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                for (stop in stops) MemberVisitRow(state, model, trip, stop)
            }
        }
        FloopelButton(s(Res.string.application_open_journey), openTrip, Modifier.fillMaxWidth().testTag("member-route-open"),
            enabled = !state.busy, inset = false)
    }
}

@Composable
private fun ApprovedMemberTrip(state: TravelerState, model: TravelerViewModel, trip: TravelerTrip,
    modifier: Modifier, fullRoute: () -> Unit) {
    val detail = state.openTrip.value ?: return
    val name = state.profile.value?.firstName?.trim()?.takeIf(String::isNotBlank)
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(listOfNotNull(name, s(Res.string.journal_active_member)).joinToString("   /   ").uppercase(),
            style = MaterialTheme.typography.labelMedium, color = colors.primary)
        val cover = trip.bannerPhoto?.url ?: detail.banner?.url ?: detail.previewSpot?.spot?.coverUrl
        if (cover != null) Media(cover, Modifier.fillMaxWidth().height(168.dp).clip(FloopelShape.hero))
        Text(listOfNotNull(s(Res.string.open_trip), detail.locations.firstOrNull()?.name).joinToString("   /   ").uppercase(),
            style = MaterialTheme.typography.labelMedium, color = colors.primary)
        val dates = if (trip.startsOn == trip.endsOn && validTripDates(trip.startsOn, trip.endsOn)) fullVisitDate(trip.startsOn)
            else tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
        StatusHeading(trip.name, dates)
        TripOrganizerRow(detail.organizer) { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, it)) }
        Surface(shape = FloopelShape.publicationCover, color = colors.primaryContainer) {
            Text(s(Res.string.arrival_approved), Modifier.fillMaxWidth().padding(16.dp), color = colors.tertiary,
                fontSize = 15.sp, lineHeight = 20.sp)
        }
        detail.participants?.let { OpenTripParticipants(it, detail.participantLimit) }
        detail.description?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.None)))
        }
        val days = state.memberStops(trip).groupBy { it.day }
        val firstDay = days.keys.firstOrNull()
        val scheduledDays = dayCount(trip.startsOn, trip.endsOn)
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s(Res.string.travel_route_title), fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                if (firstDay != null) MemberVisitDay(firstDay, trip.startsOn, scheduledDays)
            }
            if (days.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                for ((day, visits) in days) {
                    if (day != firstDay) MemberVisitDay(day, trip.startsOn, scheduledDays)
                    for (visit in visits) MemberVisitRow(state, model, trip, visit)
                }
            }
        }
        FloopelButton(s(Res.string.application_view_route), fullRoute, Modifier.fillMaxWidth().testTag("member-view-route"),
            secondary = true, inset = false, enabled = !state.busy)
        FloopelButton(s(Res.string.notice_back_open_trip), { model.tab(Destination.OPEN_TRIPS) },
            Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = !state.busy)
        FloopelButton(s(Res.string.trip_leave), { model.requestTripLifecycle(TripLifecycleAction.LEAVE, fromApprovedApplication = true) },
            Modifier.fillMaxWidth(), enabled = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome,
            secondary = true, inset = false)
    }
}
