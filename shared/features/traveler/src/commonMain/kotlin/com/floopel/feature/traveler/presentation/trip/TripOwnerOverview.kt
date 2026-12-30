package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelNavigationIconButton
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.ItineraryDiscussion
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.resources.*

/** A directory links to the organizer overview. Re-check the actual reader after every navigation. */
internal val TravelerState.organizerOverview: TravelerTrip?
    get() = trip.value?.takeIf {
        identity.signedIn && route.destination == Destination.TRIP && route.id == it.id && route.extra.isEmpty() &&
            route.tripArrival == TripArrival.ORGANIZER && !trip.loading && trip.failure == null && tripAction == null &&
            !showOpenTripReceipt && it.role == TripCallerRole.ORGANIZER && it.status == TripStatus.ACTIVE &&
            (it.capabilities?.visibility == TripVisibility.PUBLIC ||
                (it.capabilities?.visibility == TripVisibility.PRIVATE && it.capabilities.schedule == OpenTripSchedule.UPCOMING))
    }

internal fun TravelerTrip.readerFromDirectory() = TravelerRoute(Destination.TRIP, id,
    tripArrival = TripArrival.ORGANIZER.takeIf { role == TripCallerRole.ORGANIZER })

@Composable
internal fun OrganizerOverview(trip: TravelerTrip, state: TravelerState, model: TravelerViewModel) {
    val capabilities = trip.capabilities ?: return
    val privateTrip = capabilities.visibility == TripVisibility.PRIVATE
    val enabled = !state.busy && !state.unknownOutcome && !state.tripMutationRecovery.required
    val organizer = state.members.value?.firstOrNull { it.active && it.role == TripRole.ORGANIZER &&
        !state.members.loading && state.members.failure == null }
    val host = organizer?.let { tripIdentityLabel(it.displayName, it.username, "") }?.takeIf(String::isNotBlank)
    val months = travelerMonths()
    val dates = tripCatalogDate(trip.startsOn, trip.endsOn, months)
    val visits = state.memberStops(trip)
    val route = visits.joinToString(" → ") { visit ->
        listOf(visit.arriveTime.replace(':', '.'), visit.label).filter(String::isNotBlank).joinToString(" ")
    }
    fun open(destination: Destination, extra: String = "") = model.open(TravelerRoute(destination, trip.id, extra))
    fun manage() = open(Destination.TRIP, "manage")
    fun reader() = model.open(TravelerRoute(Destination.TRIP, trip.id, tripArrival = TripArrival.ROUTE))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (privateTrip) {
            val cover = trip.bannerPhoto?.url ?: visits.firstOrNull()?.let { visit ->
                state.stopCards[visit.spotId]?.takeIf { it.id == visit.spotId && it.kind == CatalogKind.SPOT }?.coverUrl
            }
            val ownName = state.profile.value?.takeIf {
                !state.profile.loading && state.profile.failure == null && !it.profileId.isNullOrBlank() &&
                    it.profileId == organizer?.profileId
            }?.firstName?.trim()?.takeIf(String::isNotEmpty)
            PrivateTripHero(cover, trip, ownName ?: host, if (trip.startsOn == trip.endsOn) fullVisitDate(trip.startsOn) else dates,
                !state.busy, model::back)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (privateTrip) 14.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (privateTrip) {
                if (capabilities.canInvite) FloopelButton(s(Res.string.invite), { open(Destination.INVITATIONS) },
                    Modifier.fillMaxWidth().testTag("trip-owner-invite"), enabled = enabled, inset = false)
                if (route.isNotBlank()) Text(route, Modifier.fillMaxWidth().heightIn(min = 19.dp)
                    .clickable(enabled, onClickLabel = s(Res.string.travel_route_title), role = Role.Button, onClick = ::reader)
                    .wrapContentHeight(), style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp,
                    lineHeight = 19.sp, letterSpacing = (-.14).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val area = trip.locations.firstOrNull()?.name
                    OwnerLink(s(Res.string.trip_schedule_banner), listOfNotNull(dates, area).joinToString(" · "),
                        "route", enabled, "trip-owner-schedule") { open(Destination.TRIP_FORM, "edit") }
                    val waiting = trip.participantCount == 0 && !state.invitations.loading &&
                        state.invitations.failure == null && state.invitations.value.orEmpty().any {
                            it.tripId == trip.id && it.status == "pending"
                        }
                    OwnerLink(s(Res.string.journal_members_invites),
                        if (waiting) s(Res.string.quest_group_invitation_pending) else s(Res.string.trip_list_participants, trip.participantCount),
                        "nav_profile", enabled, "trip-owner-roster") { open(Destination.MEMBERS) }
                    OwnerLink(s(Res.string.progress_heading_manage_trip), s(Res.string.trip_owner_settings_hint),
                        "gear", enabled, "trip-manage", ::manage)
                }
            } else {
                StatusHeading(trip.name, dates)
                val role = s(Res.string.journal_org_label)
                val publication = state.openTrip.value?.takeIf {
                    !state.openTrip.loading && state.openTrip.failure == null && it.id == trip.id &&
                        it.viewer == OpenTripViewer.ORGANIZER && it.organizer.profileId == organizer?.profileId
                }
                val publicLabel = if (publication != null) s(Res.string.public_profile) else null
                val summary = listOfNotNull(host, role, publicLabel).joinToString(" · ")
                Box(Modifier.fillMaxWidth().clickable(enabled, onClickLabel = s(Res.string.travel_route_title),
                    role = Role.Button, onClick = ::reader)) {
                    StatusMessage(listOf(summary, route).filter(String::isNotBlank).joinToString("\n"))
                }
                val period = tripRegistrationRange(capabilities.registrationOpensAt?.toString().orEmpty(),
                    capabilities.registrationClosesAt?.toString().orEmpty(), trip.timezone, months)
                val count = s(Res.string.trip_owner_places, trip.participantCount, capabilities.participantLimit)
                val manageLabel = s(Res.string.trip_manage_open)
                Column(Modifier.fillMaxWidth().testTag("trip-manage")
                    .clickable(enabled, onClickLabel = manageLabel, role = Role.Button, onClick = ::manage),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Only the public snapshot can establish what is shared. Never show the private draft here.
                    val notice = when {
                        publication == null -> manageLabel
                        publication.description.isNullOrBlank() -> s(Res.string.trip_description_unshared)
                        else -> s(Res.string.trip_description_shared)
                    }
                    Text(notice, color = if (publication == null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium, fontSize = 15.sp, lineHeight = 20.sp)
                    val status = if (!capabilities.canEditRegistration && period.isNotBlank())
                        s(Res.string.trip_window_locked, count) else count
                    StatusMessage(listOfNotNull(period.takeIf(String::isNotBlank)?.let {
                        s(Res.string.trip_owner_registration_range, it)
                    }, status).joinToString("\n"))
                }
                FloopelButton(s(Res.string.application_applicant), { open(Destination.TRIP_APPLICATIONS) },
                    Modifier.fillMaxWidth().testTag("trip-owner-applicants"), enabled = enabled, inset = false)
                if (model.commentsAvailable && state.discussionTrip != null) {
                    ItineraryDiscussion(null, enabled, model::openReaderComments)
                }
                FloopelButton(s(Res.string.trip_yours), {
                    if (state.stack.dropLast(1).lastOrNull()?.destination == Destination.TRIPS) model.back()
                    else model.open(TravelerRoute(Destination.TRIPS))
                }, Modifier.fillMaxWidth().testTag("trip-owner-list"), enabled = !state.busy, inset = false, secondary = true)
                FloopelButton(s(Res.string.trip_cancel), { model.requestTripLifecycle(TripLifecycleAction.CANCEL) },
                    Modifier.fillMaxWidth().testTag("trip-owner-cancel"), enabled = enabled, secondary = true, inset = false)
            }
            state.plan.failure?.let { ErrorPanel(it, model::refresh) }
            state.members.failure?.let { ErrorPanel(it, model::refresh) }
        }
    }
}

/** The server controls eligibility. A future schedule cannot be completed before its first day. */
internal val TravelerState.upcomingOwnerManagement: Boolean
    get() {
        val current = trip.value ?: return false
        val previous = stack.getOrNull(stack.lastIndex - 1)
        return route.destination == Destination.TRIP && route.extra == "manage" &&
            current.id == route.id && current.role == TripCallerRole.ORGANIZER && current.status == TripStatus.ACTIVE &&
            current.capabilities?.visibility == TripVisibility.PRIVATE &&
            current.capabilities.schedule == OpenTripSchedule.UPCOMING && previous?.id == current.id &&
            previous.tripArrival == TripArrival.ORGANIZER
    }

@Composable
internal fun UpcomingTripManagement(trip: TravelerTrip, model: TravelerViewModel, enabled: Boolean) {
    val dates = tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusHeading(trip.name, dates)
        OwnerLink(s(Res.string.trip_transfer_organizer), s(Res.string.journal_active_only), "nav_profile",
            enabled, "trip-transfer-open") { model.open(TravelerRoute(Destination.MEMBERS, trip.id, "transfer")) }
        OwnerLink(s(Res.string.trip_owner_cancel), s(Res.string.journal_confirm_needed), "route",
            enabled, "trip-owner-cancel") { model.requestTripLifecycle(TripLifecycleAction.CANCEL) }
        StatusMessage(s(Res.string.trip_owner_wait))
        TextButton({ model.open(TravelerRoute(Destination.TRIP_FORM, trip.id, "edit")) },
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("trip-edit-open"), enabled = enabled) {
            Text(s(Res.string.trip_edit))
        }
        FloopelButton(s(Res.string.trip_owner_all), { model.open(TravelerRoute(Destination.TRIPS)) },
            Modifier.fillMaxWidth().testTag("trip-owner-all"), enabled = enabled, secondary = true, inset = false)
    }
}

@Composable
private fun OwnerLink(label: String, subtitle: String, icon: String, enabled: Boolean, tag: String, open: () -> Unit) {
    JournalLinkContent(label, subtitle, enabled, Modifier.testTag(tag), open, compact = true) {
        JournalIcon(icon, 20.dp, MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PrivateTripHero(cover: String?, trip: TravelerTrip, host: String?, date: String, enabled: Boolean, back: () -> Unit) {
    val scheduleStatus = s(trip.stateLabel())
    Box(Modifier.fillMaxWidth().testTag("trip-reader-cover").semantics { stateDescription = scheduleStatus }) {
        Media(cover, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x5C171542), .46f to Color(0x85181637), 1f to Color(0xF011132F))))
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).heightIn(min = 264.dp)
            .padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 35.dp), verticalArrangement = Arrangement.SpaceBetween) {
            FloopelNavigationIconButton(back, Modifier.size(48.dp).background(MaterialTheme.colorScheme.surface, CircleShape), enabled = enabled) {
                Icon(FloopelIcons.ArrowBack, s(Res.string.back), tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(listOfNotNull(host, s(Res.string.journal_org_label)).joinToString("   /   ").uppercase(),
                    color = Color(0xFFEEF0FF), fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = .72.sp)
                Text(trip.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                    lineHeight = 28.sp, letterSpacing = (-.8).sp)
                Text(date, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.15).sp)
            }
        }
    }
}
