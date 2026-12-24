package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.account.LoginGate
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun OpenTripCatalog(state: TravelerState, model: TravelerViewModel, share: (String) -> Unit,
    publicLinks: com.floopel.feature.traveler.links.TravelerPublicLinks, language: String) {
    val months = stringArrayResource(Res.array.calendar_months_short)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = FloopelSpace.large, end = FloopelSpace.large, top = FloopelSpace.medium, bottom = FloopelSpace.section),
        verticalArrangement = Arrangement.spacedBy(FloopelSpace.large)) {
        if (state.route.id.isBlank()) Text(s(Res.string.open_trip), style = MaterialTheme.typography.headlineMedium)
        FloopelSearchField(state.query, model::query, s(Res.string.search_trip), Modifier.fillMaxWidth().testTag("catalog-search"))
        com.floopel.feature.traveler.presentation.catalog.DiscoveryFilterChips(state, model, dates = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.applications_yours), { model.open(TravelerRoute(Destination.APPLICATIONS)) },
                Modifier.weight(1f), secondary = true, enabled = !state.busy)
            FloopelButton(s(Res.string.trip_create_heading), { model.open(TravelerRoute(Destination.TRIP_FORM, extra = "public")) },
                Modifier.weight(1f).testTag("open-trip-new"), enabled = !state.busy, leadingIcon = { TravelPlus() })
        }
        if (state.route.id.isBlank() && state.identity.signedIn) TripInviteSummary(state, model, onlyPending = true)
        SectionTitle(s(Res.string.trip_explore))
        ReadContent(state.openTrips, model::refresh) { page ->
            if (page.items.isEmpty()) EmptyContent()
            page.items.forEach { trip ->
                val organizer = tripIdentityLabel(trip.organizer.displayName, trip.organizer.username, s(Res.string.trip_organizer))
                Column(Modifier.fillMaxWidth().padding(bottom = FloopelSpace.large), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Media(trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl,
                        Modifier.fillMaxWidth().height(FloopelMediaSize.tripCover).clip(FloopelShape.tripCover))
                    Text(trip.name, style = MaterialTheme.typography.titleLarge)
                    if (trip.locations.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(FloopelIcons.NearMe, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Body(trip.locations.joinToString(" · ") { it.name }, Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FloopelSpace.small)) {
                        TravelerAvatar(profileInitials(organizer), FloopelMediaSize.organizerAvatar, trip.organizer.appearance?.avatarUrl)
                        Body(s(Res.string.trip_with_organizer, organizer), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(FloopelSpace.small)) {
                        Icon(FloopelIcons.Route, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(tripCatalogDate(trip.startsOn, trip.endsOn, months) + " · " +
                            s(Res.string.catalog_trip_capacity, trip.participantCount, trip.participantLimit, trip.organizerCount),
                            Modifier.weight(1f).testTag("trip-catalog-schedule"),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloopelButton(s(Res.string.view_trip), { model.openTrip(trip.id) }, Modifier.weight(1f).testTag("trip-catalog-action"))
                        val shareText = publicLinks.text(com.floopel.feature.traveler.links.TravelerPublicTarget.OpenTrip(trip.id),
                            language, listOf(trip.name, tripCatalogDate(trip.startsOn, trip.endsOn, months),
                                trip.locations.joinToString(" · ") { it.name }).filter(String::isNotBlank).joinToString("\n"))
                        IconButton({ shareText?.let(share) }, Modifier.testTag("community-trip-share"), enabled = shareText != null) {
                            Icon(FloopelIcons.Share, s(Res.string.share_trip))
                        }
                    }
                }
            }
            if (page.nextCursor != null) NextPage(page.nextCursor, state.openTrips, model::more)
        }
    }
}

/** Use only the public projection. Never resolve a private member or look up an avatar by name. */
@Composable
private fun OpenTripParticipants(people: List<OpenTripParticipant>, limit: Int) {
    Column(Modifier.fillMaxWidth().testTag("open-trip-participants"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s(Res.string.trip_joined_people), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Surface(shape = FloopelShape.chip, color = MaterialTheme.colorScheme.primaryContainer) {
                Text("${people.size} / $limit", Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (people.isEmpty()) Body(s(Res.string.trip_no_participants))
        else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 300.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                people.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.forEach { person ->
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TravelerAvatar(profileInitials(person.displayName).uppercase(), 36.dp, person.photoUrl)
                                Text(person.displayName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (group.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun OpenTripDetail(state: TravelerState, model: TravelerViewModel) {
    val months = stringArrayResource(Res.array.calendar_months_short)
    val trip = state.openTrip.value
    if (trip == null) { ReadContent(state.openTrip, model::refresh) {}; return }
    if (state.route.extra == "form") {
        if (!state.identity.signedIn) { LoginGate(model); return }
        val pending = state.applicationDraft.value
        var message by rememberSaveable(trip.id, pending) { mutableStateOf(pending.orEmpty()) }
        TravelerFormLayout(footer = {
            FloopelButton(s(Res.string.trip_apply), { model.apply(message) }, Modifier.fillMaxWidth().testTag("trip-application-send"),
                enabled = trip.canApply && !state.busy && visibleCharacterCount(message) <= 500 && !state.applicationDraft.loading && state.applicationDraft.failure == null)
        }) {
            Text(trip.name, style = MaterialTheme.typography.headlineMedium)
            InfoCard(s(Res.string.trip_admission_body))
            if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
            state.applicationDraft.failure?.let { ErrorPanel(it, model::refresh) }
            FloopelFormTextField(message, { message = it }, Modifier.fillMaxWidth(), label = { Text(s(Res.string.trip_apply_message)) },
                minLines = 4, isError = visibleCharacterCount(message) > 500, enabled = !state.busy && pending == null)
            if (!trip.canApply) InfoCard(s(Res.string.trip_apply_unavailable))
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Media(trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl, Modifier.fillMaxWidth().aspectRatio(TripBannerPolicy.AspectRatio).testTag("open-trip-cover"))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(trip.name, style = MaterialTheme.typography.headlineMedium)
            Body(tripIdentityLabel(trip.organizer.displayName, trip.organizer.username, s(Res.string.trip_organizer)) + " · " + s(Res.string.trip_organizer))
            OpenTripRegistrationPanel(trip, months)
            Body(tripCatalogDate(trip.startsOn, trip.endsOn, months) + " · " + trip.timezone)
            Body(s(Res.string.trip_capacity_available, trip.participantCount, trip.participantLimit, trip.organizerCount, trip.remainingParticipants))
            trip.participants?.let { OpenTripParticipants(it, trip.participantLimit) }
            trip.description?.let { Text(it) }
            trip.locations.forEach { location -> ActionRow(location.name, onClick = {
                model.open(TravelerRoute(Destination.DETAIL, location.id, CatalogKind.LOCATION.name))
            }) }
            SectionTitle(s(Res.string.trip_itinerary))
            Body(s(Res.string.travel_visible_schedule))
            ReadContent(state.openTripStops, model::refresh) { page ->
                PublicTripItinerary(trip, page) { model.openEntry(it) }
                if (page.nextCursor != null) NextPage(page.nextCursor, state.openTripStops, model::more)
            }
            if (!state.identity.signedIn) FloopelButton(s(Res.string.sign_in), { model.open(TravelerRoute(Destination.LOGIN)) }, Modifier.fillMaxWidth())
            else when {
                trip.viewer == OpenTripViewer.ORGANIZER || trip.viewer == OpenTripViewer.PARTICIPANT ->
                    FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, trip.id)) }, Modifier.fillMaxWidth())
                trip.applicationId != null -> FloopelButton(s(Res.string.trip_application), {
                    model.open(TravelerRoute(Destination.APPLICATION, trip.applicationId))
                }, Modifier.fillMaxWidth().testTag("open-trip-application-status"))
                else -> FloopelButton(s(Res.string.trip_apply), { model.open(TravelerRoute(Destination.APPLY, trip.id, "form")) },
                    Modifier.fillMaxWidth().testTag("trip-application-open-form"), enabled = trip.canApply && !state.busy)
            }
            if (!trip.canApply && trip.applicationId == null && trip.viewer == OpenTripViewer.VISITOR) InfoCard(s(Res.string.trip_apply_unavailable))
        }
    }
}

@Composable
private fun TripInviteSummary(state: TravelerState, model: TravelerViewModel, onlyPending: Boolean = false) {
    val page = state.recipientInvitations.value
    val pending = page?.items?.count { it.status == "pending" }
    if (onlyPending && (page == null || (pending == 0 && page.nextCursor == null))) return
    // A page can include answered invitations. An exact total requires the last page.
    val hint = if (pending != null && page?.nextCursor == null)
        s(Res.string.trip_list_invitation_count, pending) else s(Res.string.trip_list_invitation_hint)
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = FloopelShape.card) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            ActionRow(s(Res.string.invitations), hint, { model.open(TravelerRoute(Destination.INVITATIONS)) },
                leading = { Icon(FloopelIcons.MailOutline, null, Modifier.size(24.dp)) })
        }
    }
}

@Composable
internal fun TripList(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TripInviteSummary(state, model)
        SectionTitle(s(Res.string.trip_list_heading))
        ReadContent(state.trips, model::refresh) { trips ->
            if (trips.isEmpty()) EmptyContent()
            trips.forEach { trip -> OwnedTripCard(trip) { model.open(TravelerRoute(Destination.TRIP, trip.id)) } }
            state.tripListCursor?.let { NextPage(it, state.trips, model::more) }
        }
    }
}

@Composable
internal fun TripDetail(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null) {
    if (state.tripAction != null) { TripActionScreen(state, model); return }
    val months = stringArrayResource(Res.array.calendar_months_short)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ReadContent(state.trip, model::refresh) { trip ->
            Media(trip.bannerPhoto?.url ?: state.plan.value?.coverPhoto?.url
                ?: state.stopCards[state.plan.value?.stops?.firstOrNull()?.spotId]?.coverUrl,
                Modifier.fillMaxWidth().aspectRatio(TripBannerPolicy.AspectRatio).testTag("trip-reader-cover"))
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(s(trip.stateLabel()),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(trip.name, style = MaterialTheme.typography.headlineMedium)
                val organizer = state.members.value?.firstOrNull { it.active && it.role == TripRole.ORGANIZER }
                organizer?.let { Body(tripIdentityLabel(it.displayName, it.username, s(Res.string.trip_organizer)) + " · " + s(Res.string.trip_organizer)) }
                Body(tripCatalogDate(trip.startsOn, trip.endsOn, months) + " · " + trip.timezone)
                if (trip.role != TripCallerRole.INVITEE) Body(s(Res.string.trip_capacity, trip.participantCount, 5, 1) + " · " +
                    s(Res.string.trip_your_role, s(if (trip.role == TripCallerRole.ORGANIZER) Res.string.trip_organizer else Res.string.trip_participant).lowercase()))
                if (trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE) {
                    ImageEditor(state, selectPhoto, model::refresh, chooseLabel = Res.string.choose_trip_banner) {
                        model.uploadImage(it, banner = true)
                    }
                }
                if (trip.role != TripCallerRole.INVITEE) {
                ReadContent(state.members, model::refresh) { members ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        members.filter { it.active }.forEach { member ->
                            val label = if (member.username == state.profile.value?.username) s(Res.string.trip_you)
                                else s(if (member.role == TripRole.ORGANIZER) Res.string.trip_organizer else Res.string.trip_participant)
                            Body(tripIdentityLabel(member.displayName, member.username, s(Res.string.trip_participant)) + " · " + label)
                        }
                    }
                }
                ReadContent(state.plan, model::refresh) { plan ->
                    var day by rememberSaveable(trip.id) { mutableIntStateOf(0) }
                    val route = remember(plan, trip.startsOn, trip.endsOn) { plan.asSchedule(dayCount(trip.startsOn, trip.endsOn)) }
                    TravelDays(route, day, state.stopCards, enabled = !state.busy, select = { day = it },
                        change = { _, _ -> }, addDay = null, addSpot = null, start = trip.startsOn, zone = trip.timezone,
                        editStop = { visit -> model.openEntry(state.stopCards[visit.spotId]
                            ?: CatalogEntry(visit.spotId, visit.spotId, visit.label, null, CatalogKind.SPOT, null)) })
                }
                if (trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE && trip.workingItineraryId.isNotBlank())
                    ActionRow(s(Res.string.travel_change_route), onClick = {
                        model.open(TravelerRoute(Destination.ITINERARY, trip.workingItineraryId))
                    }, enabled = !state.busy)
                if (trip.role == TripCallerRole.ORGANIZER) FloopelButton(s(Res.string.manage_members), { model.open(TravelerRoute(Destination.MEMBERS, trip.id)) }, Modifier.fillMaxWidth(), secondary = true)
                } else FloopelButton(s(Res.string.manage_invitations), { model.open(TravelerRoute(Destination.INVITATIONS)) }, Modifier.fillMaxWidth())
                if (trip.role == TripCallerRole.ORGANIZER) {
                    FloopelButton(s(Res.string.manage_invitations), { model.open(TravelerRoute(Destination.INVITATIONS, trip.id)) }, Modifier.fillMaxWidth(), secondary = true)
                    FloopelButton(s(Res.string.manage_applications), { model.open(TravelerRoute(Destination.TRIP_APPLICATIONS, trip.id)) }, Modifier.fillMaxWidth(), secondary = true)
                }
                if (trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE)
                    FloopelButton(s(Res.string.trip_edit), { model.open(TravelerRoute(Destination.TRIP_FORM, trip.id, "edit")) },
                        Modifier.fillMaxWidth().testTag("trip-edit-open"), secondary = true, enabled = !state.busy)

                if (trip.status == TripStatus.ACTIVE) {
                    if (trip.role == TripCallerRole.ORGANIZER) {
                        FloopelButton(s(Res.string.trip_complete), { model.requestTripLifecycle(TripLifecycleAction.COMPLETE) }, Modifier.fillMaxWidth())
                        FloopelButton(s(Res.string.trip_cancel), { model.requestTripLifecycle(TripLifecycleAction.CANCEL) }, Modifier.fillMaxWidth(), secondary = true)
                    } else if (trip.role == TripCallerRole.PARTICIPANT) FloopelButton(s(Res.string.trip_leave), { model.requestTripLifecycle(TripLifecycleAction.LEAVE) }, Modifier.fillMaxWidth(), secondary = true)
                }

            }
        }
    }
}

internal fun validTripDates(start: String, end: String): Boolean = runCatching {
    val pattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    pattern.matches(start) && pattern.matches(end) &&
        kotlin.time.Instant.parse("${start}T00:00:00Z") <= kotlin.time.Instant.parse("${end}T00:00:00Z")
}.getOrDefault(false)

internal fun validRegistrationWindow(opens: String, closes: String): Boolean = runCatching {
    kotlin.time.Instant.parse(opens) < kotlin.time.Instant.parse(closes)
}.getOrDefault(false)

@Composable
internal fun Applications(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.applications, model::refresh) { page ->
            if (page.items.isEmpty()) EmptyContent()
            val organizer = state.route.destination == Destination.TRIP_APPLICATIONS
            val months = stringArrayResource(Res.array.calendar_months_short)
            page.items.forEach { application ->
                val name = application.applicantDisplayName.ifBlank { application.applicantUsername }
                val detail = if (organizer) application.message?.trim()?.takeIf(String::isNotEmpty)
                    else tripCatalogDate(application.startsOn, application.endsOn, months)
                ActionRow(if (organizer) name.ifBlank { application.tripName } else application.tripName,
                    listOfNotNull(s(application.status.label()), detail).joinToString(if (organizer) "\n" else " · "),
                    { model.open(TravelerRoute(Destination.APPLICATION, application.id)) },
                    leading = if (organizer) ({ TravelerAvatar(profileInitials(name), 40.dp, null) }) else null)
            }
            if (page.nextCursor != null) NextPage(page.nextCursor, state.applications, model::more)
        }
    }
}

@Composable
internal fun ApplicationReader(state: TravelerState, model: TravelerViewModel) {
    if (state.pendingOwnApplication) {
        PendingTripApplication(state, model, requireNotNull(state.application.value))
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.application, model::refresh) { item ->
            Text(item.tripName, style = MaterialTheme.typography.headlineMedium)
            Text(s(item.status.label()), style = MaterialTheme.typography.titleLarge)
            Body("${item.startsOn} – ${item.endsOn} · ${item.timezone}")
            item.message?.let { Text(it) }
            InfoCard(s(Res.string.trip_admission_body))
            if (item.currentMember) FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, item.tripId)) }, Modifier.fillMaxWidth())
            else if (item.status == TripApplicationStatus.APPROVED) InfoCard(s(Res.string.trip_application_history))
            var decision by remember { mutableStateOf<TripApplicationDecision?>(null) }
            if (item.canApprove) FloopelButton(s(Res.string.approve), { decision = TripApplicationDecision.APPROVE }, Modifier.fillMaxWidth())
            if (item.viewer == TripApplicationViewer.ORGANIZER && item.status == TripApplicationStatus.PENDING && !item.admissionClosed)
                FloopelButton(s(Res.string.reject), { decision = TripApplicationDecision.REJECT }, Modifier.fillMaxWidth(), secondary = true)
            if (item.canWithdraw) FloopelButton(s(Res.string.withdraw), { decision = TripApplicationDecision.WITHDRAW }, Modifier.fillMaxWidth(), secondary = true)
            decision?.let { value -> ConfirmationSheet({ decision = null }, title = { Text(s(Res.string.confirm)) }, text = { Text(s(Res.string.confirm_body)) },
                confirmButton = { TextButton({ model.decision(value); decision = null }) { Text(s(Res.string.confirm)) } },
                dismissButton = { TextButton({ decision = null }) { Text(s(Res.string.cancel)) } }) }
        }
    }
}

@Composable
internal fun TripNoticeReader(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.notice, model::refresh) { item ->
            Text(s(when (item.outcome) { TripNoticeOutcome.MEMBER_REMOVED -> Res.string.notice_removed; TripNoticeOutcome.CANCELLED -> Res.string.notice_cancelled;
                TripNoticeOutcome.SCHEDULE_CHANGED -> Res.string.notice_schedule; TripNoticeOutcome.UNKNOWN -> Res.string.trip_notice }), style = MaterialTheme.typography.headlineMedium)
            Text(item.tripName, style = MaterialTheme.typography.titleLarge)
            Body("${item.startsOn} – ${item.endsOn} · ${item.timezone}")
            InfoCard(s(Res.string.notice_own_only))
            if (item.currentMember) FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, item.tripId)) }, Modifier.fillMaxWidth())
            item.applicationId?.let { applicationId -> FloopelButton(s(Res.string.trip_application), {
                model.open(TravelerRoute(Destination.APPLICATION, applicationId))
            }, Modifier.fillMaxWidth(), secondary = true) }
        }
    }
}

@Composable
internal fun Members(state: TravelerState, model: TravelerViewModel) {
    if (state.tripAction != null) { TripActionScreen(state, model); return }
    val months = stringArrayResource(Res.array.calendar_months_short)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        state.trip.value?.let { trip ->
            Media(trip.bannerPhoto?.url, Modifier.fillMaxWidth().height(132.dp).testTag("trip-members-banner"))
        }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ReadContent(state.trip, model::refresh) { trip ->
                Text(s(trip.stateLabel()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(trip.name, style = MaterialTheme.typography.headlineMedium)
                Body(tripCatalogDate(trip.startsOn, trip.endsOn, months) + " · " + trip.timezone)
                state.members.value?.firstOrNull { it.active && it.role == TripRole.ORGANIZER }?.let { organizer ->
                    val label = tripIdentityLabel(organizer.displayName, organizer.username, s(Res.string.trip_organizer))
                    Body(listOfNotNull(label, s(Res.string.trip_you).takeIf { trip.role == TripCallerRole.ORGANIZER }, s(Res.string.trip_organizer)).joinToString(" · "))
                }
            }
            ReadContent(state.members, model::refresh) { members ->
                members.filter { it.active && it.role == TripRole.PARTICIPANT }.forEach { member ->
                    val memberLabel = tripIdentityLabel(member.displayName, member.username, s(Res.string.trip_participant))
                    if (state.trip.value?.role == TripCallerRole.ORGANIZER && state.trip.value?.status == TripStatus.ACTIVE) {
                        var confirm by remember(member.profileId) { mutableStateOf(false) }
                        FloopelButton(s(Res.string.trip_remove_named, memberLabel), { confirm = true }, Modifier.fillMaxWidth(),
                            secondary = true, enabled = !state.busy)
                        FloopelButton(s(Res.string.trip_transfer_named, memberLabel), { model.requestTripTransfer(member.profileId, memberLabel) },
                            Modifier.fillMaxWidth().testTag("trip-transfer-${member.profileId}"), secondary = true, enabled = !state.busy)
                        if (confirm) ConfirmationSheet({ confirm = false }, title = { Text(s(Res.string.trip_remove_member)) }, text = { Text(memberLabel) },
                            confirmButton = { TextButton({ model.removeMember(member.profileId); confirm = false }) { Text(s(Res.string.confirm)) } },
                            dismissButton = { TextButton({ confirm = false }) { Text(s(Res.string.cancel)) } })
                    } else {
                        Text(memberLabel, style = MaterialTheme.typography.titleMedium)
                        Body(s(Res.string.trip_participant))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Invitations(state: TravelerState, model: TravelerViewModel) {
    if (state.route.id.isBlank()) {
        RecipientInvitations(state, model)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.route.id.isNotBlank()) {
            var recipient by remember { mutableStateOf("") }
            FloopelFormTextField(recipient, { recipient = it }, Modifier.fillMaxWidth(), label = { Text(s(Res.string.invite_recipient)) })
            FloopelButton(s(Res.string.invite), { model.invite(recipient) }, enabled = !state.busy && recipient.isNotBlank() &&
                state.trip.value?.role == TripCallerRole.ORGANIZER && !state.trip.loading && state.trip.failure == null && state.trip.value?.capabilities?.canInvite == true)
        }
        ReadContent(state.invitations, model::refresh) { items ->
            if (items.isEmpty()) EmptyContent()
            items.forEach { invitation ->
                TripInvitationItem(invitation, state.busy, false) { model.invitationDecision(invitation.id, it) }
            }
        }
    }
}

@Composable
private fun RecipientInvitations(state: TravelerState, model: TravelerViewModel) {
    val page = state.recipientInvitations
    val appendFailure = state.recipientInvitationsAppendFailure.takeIf { page.failure == null }
    LazyColumn(Modifier.fillMaxSize().testTag("trip-invitation-list"), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (page.loading) item("loading") { LoadingRows(1) }
        page.failure?.let { failure -> item("failure") { ErrorPanel(failure, model::retryRecipientInvitations) } }
        page.value?.let { data ->
            if (data.items.isEmpty()) item("empty") { EmptyContent() }
            items(data.items, key = { it.id }) { invitation ->
                TripInvitationItem(invitation, state.busy, true) { model.invitationDecision(invitation.id, it) }
            }
        }
        if (appendFailure != null || page.value?.nextCursor != null) item("continuation") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                appendFailure?.let { ErrorPanel(it, model::retryRecipientInvitations) }
                if (page.value?.nextCursor != null && appendFailure == null && !state.busy)
                    NextPage(page.value.nextCursor, page.copy(loading = page.loading || state.recipientInvitationsAppending), model::more)
            }
        }
    }
}

@Composable
private fun TripInvitationItem(invitation: TripInvitation, busy: Boolean, recipient: Boolean, decide: (InvitationDecision) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("trip-invitation-${invitation.id}"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val months = stringArrayResource(Res.array.calendar_months_short)
        val who = if (recipient) "@" + invitation.inviterUsername.removePrefix("@") else invitation.targetLabel
        val status = when (invitation.status) {
            "pending" -> s(Res.string.quest_group_invitation_pending)
            "accepted" -> s(Res.string.quest_group_invitation_accepted)
            "declined" -> s(Res.string.quest_group_invitation_declined)
            "cancelled", "revoked" -> s(Res.string.quest_group_invitation_cancelled)
            "expired" -> s(Res.string.trip_invite_expired)
            else -> invitation.status
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (recipient) TravelerAvatar(profileInitials(invitation.inviterUsername), 40.dp, invitation.inviterAvatarUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(invitation.tripName, style = MaterialTheme.typography.titleMedium)
                Body(listOf(who, tripCatalogDate(invitation.startsOn, invitation.endsOn, months))
                    .filter { it.isNotBlank() && it != "@" }.joinToString(" · "))
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (recipient && invitation.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.invitation_accept), { decide(InvitationDecision.ACCEPT) }, enabled = !busy)
            FloopelButton(s(Res.string.invitation_decline), { decide(InvitationDecision.DECLINE) }, secondary = true, enabled = !busy)
        }
    }
}

private fun TripApplicationStatus.label() = when (this) {
    TripApplicationStatus.PENDING -> Res.string.trip_apply_pending
    TripApplicationStatus.APPROVED -> Res.string.trip_apply_approved
    TripApplicationStatus.REJECTED -> Res.string.trip_apply_rejected
    TripApplicationStatus.WITHDRAWN -> Res.string.trip_apply_withdrawn
    else -> Res.string.trip_apply_closed
}
