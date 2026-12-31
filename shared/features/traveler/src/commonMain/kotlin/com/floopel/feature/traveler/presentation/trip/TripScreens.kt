package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import com.floopel.feature.traveler.presentation.home.JournalIcon
import kotlin.time.Clock
import kotlinx.datetime.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.ItineraryDiscussion
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun OpenTripCatalog(state: TravelerState, model: TravelerViewModel, agenda: androidx.compose.foundation.lazy.LazyListState) {
    val months = stringArrayResource(Res.array.calendar_months_long)
    val filter = state.discoveryFilter
    val entries = state.openTrips.value?.items.orEmpty()
    // Use the device's civil date even if the first available trip is months away.
    val clock = LocalTripCalendarClock.current
    val deviceDates = remember(clock) {
        flow {
            while (true) {
                val zone = TimeZone.currentSystemDefault()
                val now = clock.now()
                val date = now.toLocalDateTime(zone).date
                emit(date)
                val midnight = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
                delay((midnight - now).inWholeMilliseconds.coerceIn(100L, 60_000L))
            }
        }
    }
    val today by deviceDates.collectAsStateWithLifecycle(clock.todayIn(TimeZone.currentSystemDefault()))
    val week = key(today) { rememberLazyListState() }
    val start by remember(today, week) {
        derivedStateOf { today.plus(week.firstVisibleItemIndex, DateTimeUnit.DAY) }
    }
    val area = filter.locationName ?: entries.asSequence().flatMap { it.locations }.firstOrNull { it.id == filter.locationId }?.name
        ?: s(if (filter.locationId == null) Res.string.discovery_all_locations else Res.string.discovery_selected_location)
    val days = stringArrayResource(Res.array.travel_weekdays_long)
    val short = travelerMonths()
    LazyColumn(Modifier.fillMaxSize().testTag("market-agenda"), state = agenda,
        contentPadding = PaddingValues(horizontal = FloopelSpace.gutter, vertical = 6.dp)) {
        item("filters") {
            Column {
                MarketHeading(state.route.id.isBlank(), area, start, months, !state.busy,
                    model::openDiscoveryLocations, model::openMarketFilters,
                    applications = { model.open(TravelerRoute(Destination.APPLICATIONS)) },
                    create = { model.open(TravelerRoute(Destination.TRIP_FORM, extra = "public")) })
                if (state.query.isNotBlank()) Body(state.query)
                MarketWeek(today, week, filter, model::selectDiscoveryDates)
                Spacer(Modifier.height(8.dp))
                MarketFilters(filter.soloFriendly, !state.busy, model::openMarketFilters, model::filterSoloTrips)
                if (state.route.id.isBlank() && state.identity.signedIn) TripInviteSummary(state, model)
            }
        }
        if (state.openTrips.failure != null || entries.isEmpty()) {
            item("status") {
                when {
                    state.openTrips.failure != null -> Box(Modifier.padding(vertical = 16.dp)) {
                        ErrorPanel(state.openTrips.failure, model::refresh)
                    }
                    state.openTrips.loading -> MarketLoadingCards()
                    state.openTrips.value != null -> Box(Modifier.padding(vertical = 16.dp)) { EmptyContent() }
                }
            }
        }
        entries.sortedBy { it.startsOn }.groupBy { it.startsOn }.forEach { (dateKey, group) ->
            val local = LocalDate.parse(dateKey)
            item("date-$dateKey") {
                Row(resultMotion().fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${days[local.dayOfWeek.ordinal]}, ${local.travelerDate(short)}", Modifier.weight(1f), style = marketDateStyle())
                    if (state.openTrips.value?.nextCursor == null) Body(s(Res.string.journal_trip_count, group.size))
                }
            }
            items(group, key = { "market-" + it.id }) { trip ->
                val dates = tripCatalogDate(trip.startsOn, trip.endsOn, short)
                Box(resultMotion()) { MarketTripRow(trip, dates) { model.openTrip(trip.id) } }
            }
        }
        state.openTrips.value?.nextCursor?.let { cursor ->
            item("more") { NextPage(cursor, state.openTrips, model::more) { MarketLoadingCards(continuation = true) } }
        }
    }
}


@Composable
private fun MarketWeek(today: LocalDate, week: LazyListState, filter: DiscoveryFilter, select: (String?, String?) -> Unit) {
    val names = stringArrayResource(Res.array.calendar_weekdays_short)
    val start = filter.fromDate?.let(LocalDate::parse)
    val end = filter.toDate?.let(LocalDate::parse)
    val todayLabel = s(Res.string.travel_today)
    val type = MaterialTheme.typography
    val dayStyle = type.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val textWidth = maxOf(names.maxOf { measurer.measure(it, type.labelMedium).size.width },
        measurer.measure("88", dayStyle).size.width)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 4.dp
        val minCell = maxOf(48.dp, with(LocalDensity.current) { textWidth.toDp() } + 8.dp)
        // Fit whole weekday cells, even when seven touch targets cannot fit on the screen.
        val columns = ((maxWidth + gap) / (minCell + gap)).toInt().coerceIn(1, 7)
        val width = (maxWidth - gap * (columns - 1)) / columns
        val count = today.daysUntil(LocalDate(9999, 12, 31)) + 1
        LaunchedEffect(today, start, week, columns) {
            if (start == null || start <= today) week.scrollToItem(0)
            else {
                val index = today.daysUntil(start)
                val visible = week.layoutInfo.visibleItemsInfo
                if (visible.none { it.index == index && it.offset >= 0 && it.offset + it.size <= week.layoutInfo.viewportEndOffset })
                    week.scrollToItem((index - columns / 2).coerceAtLeast(0))
            }
        }
        LazyRow(Modifier.fillMaxWidth().testTag("market-week"), state = week,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            items(count) { index ->
                val date = today.plus(index, DateTimeUnit.DAY)
                val selected = start != null && end != null && date in start..end
                val isToday = index == 0
                Surface({
                    if (selected && start == end) select(null, null) else select(date.toString(), date.toString())
                }, Modifier.width(width).testTag("market-day-$date").semantics {
                    this.selected = selected
                    if (isToday) stateDescription = todayLabel
                }, shape = RoundedCornerShape(16.dp),
                    color = selectionColor(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface),
                    contentColor = selectionColor(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)) {
                    Box(Modifier.heightIn(min = 62.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.padding(top = 9.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(names[date.dayOfWeek.ordinal], style = type.labelMedium, softWrap = false,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(date.day.toString(), style = dayStyle, softWrap = false)
                        }
                        if (isToday) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                            .size(6.dp).testTag("market-today-indicator")
                            .background(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary, CircleShape))
                    }
                }
            }
        }
    }
}


/** Use only the public projection. Never resolve a private member or look up an avatar by name. */
@Composable
internal fun OpenTripParticipants(people: List<OpenTripParticipant>, limit: Int) {
    Column(Modifier.fillMaxWidth().testTag("open-trip-participants"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s(Res.string.trip_joined_people), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.255).sp,
                textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text("${people.size} / $limit", Modifier.widthIn(min = 54.dp).padding(horizontal = 11.dp, vertical = 4.dp),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                        letterSpacing = (-0.15).sp, fontWeight = FontWeight.SemiBold,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        if (people.isEmpty()) Text(s(Res.string.trip_no_participants), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
        else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 300.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                people.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        group.forEach { person ->
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TravelerAvatar(profileInitials(person.displayName).uppercase(), 32.dp, person.photoUrl,
                                    labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 18.sp,
                                        fontWeight = FontWeight.Medium))
                                Text(person.displayName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp))
                            }
                        }
                        if (group.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenTripInvitationSheet(
    trip: OpenTrip,
    host: String,
    first: OpenTripStop?,
    dismiss: () -> Unit,
    decide: (InvitationDecision) -> Unit,
) {
    val title = if (host.isNotBlank()) s(Res.string.invitation_from_host, host.substringBefore(' ')) else s(Res.string.journal_invite_title)
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val headingStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
        letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, lineHeightStyle = lines)
    val exit = rememberSheetExit(dismiss)
    ModalBottomSheet(
        onDismissRequest = exit::hidden,
        sheetState = exit.state,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().testTag("open-trip-invitation-sheet").semantics { paneTitle = title }
            .verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = headingStyle)
                FloopelNavigationIconButton(exit::close) {
                    Box(Modifier.size(40.dp).background(colors.surfaceContainerLow, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(FloopelIcons.Close, s(Res.string.close), Modifier.size(20.dp), tint = colors.primary)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(trip.name, style = headingStyle)
                    val time = first?.takeIf { it.day == 1 }?.arriveTime?.takeIf { it.isNotBlank() }
                    Text(listOfNotNull(fullVisitDate(trip.startsOn), time?.let { it.replace(':', '.') + " " + tripZoneAbbreviation(trip.timezone) })
                        .joinToString(" · "), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp,
                            lineHeightStyle = lines, letterSpacing = (-0.225).sp), color = colors.onSurfaceVariant)
                }
                val spot = first?.spot?.title?.takeIf(String::isNotBlank)
                Text(if (host.isNotBlank() && spot != null) s(Res.string.invitation_join_place, host, spot)
                    else s(Res.string.invitation_join_hint), style = MaterialTheme.typography.bodyLarge.copy(
                        lineHeight = 22.sp, lineHeightStyle = lines, letterSpacing = (-0.32).sp))
                FloopelButton(s(Res.string.invitation_accept), { decide(InvitationDecision.ACCEPT) },
                    Modifier.fillMaxWidth().testTag("open-trip-invitation-accept"), inset = false)
                FloopelButton(s(Res.string.invitation_decline), { decide(InvitationDecision.DECLINE) },
                    Modifier.fillMaxWidth().testTag("open-trip-invitation-decline"), secondary = true, inset = false)
            }
        }
    }
}

@Composable
internal fun OpenTripDetail(state: TravelerState, model: TravelerViewModel, language: String,
    share: (String) -> Unit, publicLinks: com.floopel.feature.traveler.links.TravelerPublicLinks,
    windowStyle: @Composable (Boolean) -> Unit, backHandler: @Composable (Boolean, () -> Unit) -> Unit) {
    if (state.applicationNeedsReload) {
        state.applicationSummary?.let { ApplicationSummaryContent(it, state, model) }
        return
    }
    val months = travelerMonths()
    val trip = state.openTrip.value
    if (trip == null) {
        ReadContent(state.openTrip, model::refresh, errorModifier = PageErrorInset, loading = { MarketDetailLoading() }) {}
        return
    }
    if (state.route.extra == "form") {
        TripApplicationForm(state, model, trip)
        return
    }
    val readerScroll = key(state.identity.generation, trip.id) { rememberScrollState() }
    state.applicationStatusTrip?.let {
        VisitorApplicationStatus(it, state, model)
        return
    }
    val invitationId = state.openTripInvitationId
    val checkingAccess = state.identity.signedIn && trip.viewer == OpenTripViewer.VISITOR &&
        (state.openTripAccess.loading || state.openTrip.loading)
    val contextLabel = when (trip.applyUnavailableReason.takeUnless { trip.canApply }) {
        "full" -> Res.string.trip_registration_full_title
        "registration_closed" -> Res.string.trip_registration_closed
        else -> null
    }
    val host = trip.organizer
    // An organizer and an inviter are separate identities. A row may no longer have a visible sender.
    val inviter = if (state.route.recipientInvitationId == null) host else state.recipientInvitations.value?.items
        ?.singleOrNull { it.id == invitationId && it.tripId == trip.id }?.invitingOrganizer(trip)
    var showingHost by rememberSaveable(state.identity.generation, trip.id, host.username, contextLabel) { mutableStateOf(false) }
    if (showingHost && contextLabel != null && state.route.id == trip.id && host.username.isNotBlank()) {
        val name = tripIdentityLabel(host.displayName, host.username, s(Res.string.journal_org_label))
        val date = tripCatalogDate(trip.startsOn, trip.endsOn, months)
        val closeHost = { showingHost = false }
        backHandler(true, closeHost)
        Column(Modifier.fillMaxSize().testTag("open-trip-host")) {
            JournalToolbar(name, closeHost)
            StatusSummary(name, "@" + host.username.removePrefix("@") + " · " + s(Res.string.journal_org_label),
                trip.name + " · " + date + "\n" + s(contextLabel),
                headingModifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open-trip-host-profile")
                    .clickable(enabled = !state.busy, role = Role.Button, onClickLabel = s(Res.string.journal_open_public_profile)) {
                        model.open(TravelerRoute(Destination.PUBLIC_PROFILE, host.username.removePrefix("@")))
                    }) {
                FloopelButton(s(Res.string.trip_host_view_trip), closeHost,
                    Modifier.fillMaxWidth().testTag("open-trip-host-return"), inset = false)
                FloopelButton(s(Res.string.notice_back_open_trip), { model.tab(Destination.OPEN_TRIPS) },
                    Modifier.fillMaxWidth().testTag("open-trip-host-catalog"), secondary = true, inset = false)
            }
        }
        return
    }
    var showInvitation by rememberSaveable(state.identity.generation, trip.id, invitationId) { mutableStateOf(false) }
    if (showInvitation && invitationId != null) {
        OpenTripInvitationSheet(trip, inviter?.let { it.displayName.trim().ifBlank { it.username } }.orEmpty(),
            state.openTripStops.takeIf { it.failure == null && !it.loading }?.value?.items?.firstOrNull(),
            dismiss = { showInvitation = false }) { decision ->
            showInvitation = false
            model.decideOpenTripInvitation(invitationId, decision)
        }
    }
    val shareText = if (trip.id == state.route.id && state.identity.signedIn &&
        !state.openTrip.loading && state.openTrip.failure == null) {
        val dates = tripCatalogDate(trip.startsOn, trip.endsOn, months)
        publicLinks.text(com.floopel.feature.traveler.links.TravelerPublicTarget.OpenTrip(trip.id), language,
            listOf(trip.name, dates, trip.locations.joinToString(" · ") { it.name }).filter(String::isNotBlank).joinToString("\n"))
    } else null
    // A missing private relationship is normal. Only the current public projection can allow an application.
    val footerTrip = state.tripWithoutApplication?.takeIf { it.canApply || contextLabel != null }
    val browseOthers: () -> Unit = {
        if (state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.OPEN_TRIPS) model.back()
        else model.tab(Destination.OPEN_TRIPS)
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(readerScroll)) {
            OpenTripHeader(state, model, trip, language, windowStyle, shareText?.let { text -> { share(text) } })
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val discuss: (() -> Unit)? = if (model.commentsAvailable && state.discussionTrip != null) model::openReaderComments else null
                MarketOrganizer(trip.organizer, !state.busy, discuss) { username ->
                    if (contextLabel != null) showingHost = true
                    else model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username, organizerPreview = true))
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val stops = state.openTripStops.takeIf { it.failure == null && !it.loading }?.value
                MarketDetails(trip, stops)
                MarketCapacity(trip)
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s(Res.string.travel_route_title), Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold))
                        if (stops != null && stops.nextCursor == null) {
                            val count = stops.items.size
                            Text(if (count == 1) s(Res.string.market_public_location) else s(Res.string.market_public_locations, count),
                                Modifier.testTag("market-route-count"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp))
                        }
                    }
                    ReadContent(state.openTripStops, model::refresh, loading = { LoadingRows(2) }) { page ->
                        PublicTripItinerary(trip, page) { model.openEntry(it) }
                        if (page.nextCursor != null) NextPage(page.nextCursor, state.openTripStops, model::more) { LoadingRows(1) }
                    }
                }
                trip.description?.takeIf(String::isNotBlank)?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.32).sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
                if (!state.identity.signedIn) FloopelButton(s(Res.string.sign_in), { model.open(TravelerRoute(Destination.LOGIN)) }, Modifier.fillMaxWidth())
                else when {
                    checkingAccess -> Box(Modifier.fillMaxWidth().height(48.dp).testTag("trip-access-loading"),
                        contentAlignment = Alignment.Center) { LoadingTextBlock(1) }
                    invitationId != null -> {
                        val name = inviter?.displayName.orEmpty().trim().substringBefore(' ')
                        val label = if (name.isNotBlank()) s(Res.string.open_trip_invite_by, name)
                            else s(Res.string.journal_view_invite)
                        FloopelButton(label, { showInvitation = true }, Modifier.fillMaxWidth().testTag("open-trip-invitation"),
                            enabled = !state.busy, inset = false)
                    }
                    trip.viewer == OpenTripViewer.ORGANIZER || trip.viewer == OpenTripViewer.PARTICIPANT ->
                        FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, trip.id)) }, Modifier.fillMaxWidth())
                    trip.applicationId != null -> FloopelButton(s(Res.string.trip_application), {
                        model.open(TravelerRoute(Destination.APPLICATION, trip.applicationId))
                    }, Modifier.fillMaxWidth().testTag("open-trip-application-status"))
                    model.friends?.activityAvailable == true && !trip.canApply &&
                        trip.applyUnavailableReason == "registration_not_open" -> Unit
                    footerTrip == null -> FloopelButton(s(Res.string.market_public_apply), {},
                        Modifier.fillMaxWidth().testTag("trip-application-open-form"), enabled = false, inset = false)
                }
                if (invitationId != null || (state.tripWithoutApplication != null && trip.canApply)) {
                    FloopelButton(s(Res.string.trip_another_open), browseOthers,
                        Modifier.fillMaxWidth().testTag("open-trip-other"), enabled = !state.busy, inset = false,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer))
                }
                if (state.tripWithoutApplication != null) {
                    FloopelButton(s(Res.string.application_status_heading), model::showVisitorApplicationStatus,
                        Modifier.fillMaxWidth().testTag("trip-visitor-status"), enabled = !state.busy, secondary = true, inset = false)
                } else if (!checkingAccess && invitationId == null && !trip.canApply && trip.applicationId == null && trip.viewer == OpenTripViewer.VISITOR) {
                    InfoCard(s(Res.string.trip_apply_unavailable))
                }
            }
        }
        if (footerTrip != null) MarketFooter(footerTrip, !state.busy) {
            if (footerTrip.canApply) model.open(TravelerRoute(Destination.APPLY, trip.id, "form"))
            else browseOthers()
        }
    }
}

@Composable
private fun TripInviteSummary(state: TravelerState, model: TravelerViewModel) {
    if (state.recipientInvitations.loading || state.recipientInvitations.failure != null) return
    val page = state.recipientInvitations.value ?: return
    // Public and private Trip invitations share this inbox. A partial page has no exact total.
    val pending = page.pendingTrips()
    val complete = page.nextCursor == null
    if (pending.isEmpty() && complete) return
    val single = pending.singleOrNull()?.takeIf { complete }
    val sender = single?.inviterUsername?.trim()?.removePrefix("@").orEmpty()
    val title = when {
        single != null && sender.isNotBlank() -> s(Res.string.market_invitation_from, "@$sender")
        complete && pending.size > 1 -> s(Res.string.trip_list_invitation_count, pending.size)
        else -> s(Res.string.market_invitation_title)
    }
    val subtitle = when {
        single != null -> listOf(single.tripName, tripCatalogDate(single.startsOn, single.endsOn,
            travelerMonths()))
            .filter(String::isNotBlank).joinToString(" · ")
        pending.isEmpty() -> s(Res.string.trip_list_invitation_hint)
        else -> s(Res.string.market_invitation_waiting)
    }
    val faces = pending.distinctBy { it.inviterUsername.trim().removePrefix("@").lowercase() }.take(3)
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    // Keep a 14 dp gap after the agenda's 12.5 dp spacing without affecting the empty state.
    Surface(onClick = { model.open(TravelerRoute(Destination.INVITATIONS, extra = single?.id.orEmpty(), pendingTripsOnly = single == null)) },
        enabled = !state.busy, modifier = Modifier.fillMaxWidth().padding(top = 1.5.dp).testTag("market-trip-invitations"),
        shape = RoundedCornerShape(14.dp), color = colors.primaryContainer) {
        Row(Modifier.padding(start = if (single == null) 11.dp else 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (faces.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy((-9).dp)) {
                faces.forEachIndexed { index, invite ->
                    Box(Modifier.testTag("market-inviter-$index").background(colors.primaryContainer, CircleShape)
                        .padding(if (single == null) 2.dp else 0.dp)) {
                        TravelerAvatar(profileInitials(invite.inviterUsername).uppercase(),
                            if (single != null) 42.dp else 30.dp, invite.inviterAvatarUrl,
                            labelStyle = MaterialTheme.typography.labelMedium,
                            modifier = if (invite.inviterAvatarUrl.isNullOrBlank())
                                Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = colors.primary, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp,
                    lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.15).sp, lineHeightStyle = lines))
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp,
                    lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.13).sp, lineHeightStyle = lines))
            }
            JournalIcon("settings_arrow", 17.dp, colors.primary)
        }
    }
}

@Composable
private fun TripMenuRow(title: String, icon: String, subtitle: String? = null, enabled: Boolean = true, open: () -> Unit) {
    val compact = subtitle == null
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = if (compact) 68.dp else 76.dp).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(if (compact) 40.dp else 48.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                JournalIcon(icon, if (compact) 21.dp else 22.dp, colors.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (compact) 16.sp else 18.sp, lineHeight = if (compact) 21.sp else 24.sp,
                    letterSpacing = if (compact) (-0.24).sp else (-0.27).sp, lineHeightStyle = lines,
                    fontWeight = if (compact) FontWeight.SemiBold else FontWeight.Bold))
                if (subtitle != null) Text(subtitle, color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                        letterSpacing = (-0.15).sp, lineHeightStyle = lines, fontWeight = FontWeight.Normal))
            }
            Box(Modifier.width(if (compact) 24.dp else 18.dp), contentAlignment = Alignment.Center) {
                if (compact) JournalIcon("settings_arrow", 20.dp, colors.primary)
                else JournalIcon("trip_row_arrow", 16.dp, colors.onSurfaceVariant)
            }
        }
    }
}

// These filters select already authorized rows. Opening a Trip still reloads its current role.
internal enum class TripDirectory(val routeKey: String) {
    PUBLIC("managed-open"), PRIVATE("managed-private"), MEMBER("as-member");
    fun includes(trip: TravelerTrip): Boolean = when (this) {
        PUBLIC -> trip.role == TripCallerRole.ORGANIZER && trip.capabilities?.visibility == TripVisibility.PUBLIC
        PRIVATE -> trip.role == TripCallerRole.ORGANIZER && trip.capabilities?.visibility == TripVisibility.PRIVATE
        MEMBER -> trip.role == TripCallerRole.PARTICIPANT
    }
}

internal val TravelerState.tripDirectory: TripDirectory?
    get() = if (route.destination == Destination.TRIPS) TripDirectory.entries.firstOrNull { it.routeKey == route.extra } else null

internal val TravelerState.showTripDirectory: Boolean
    get() {
        if (route.destination != Destination.TRIPS || route.extra.isNotEmpty() || !identity.signedIn ||
            trips.loading || trips.failure != null || tripListCursor != null) return false
        val all = trips.value ?: return false
        return TripDirectory.entries.all { section -> all.any(section::includes) } &&
            all.all { row -> TripDirectory.entries.any { it.includes(row) } }
    }

@Composable
private fun TripShortcuts(state: TravelerState, model: TravelerViewModel) {
    val firstName = state.profile.value?.firstName?.trim()?.takeIf {
        it.isNotBlank() && !state.profile.loading && state.profile.failure == null
    }
    val title = firstName?.let { s(Res.string.trip_directory_name, it) } ?: s(Res.string.account_profile_journeys)
    StatusSummary(title, s(Res.string.trip_directory_hint)) {
        TripDirectory.entries.forEach { section ->
            val label = when (section) {
                TripDirectory.PUBLIC -> Res.string.trip_owned_open
                TripDirectory.PRIVATE -> Res.string.trip_owned_private
                TripDirectory.MEMBER -> Res.string.trip_member_list
            }
            FloopelButton(s(label), { model.open(TravelerRoute(Destination.TRIPS, extra = section.routeKey)) },
                Modifier.fillMaxWidth().testTag("trips-" + section.routeKey),
                enabled = !state.busy, secondary = section != TripDirectory.PUBLIC, inset = false)
        }
        FloopelButton(s(Res.string.trip_start_invites), { model.open(TravelerRoute(Destination.INVITATIONS)) },
            Modifier.fillMaxWidth(), enabled = !state.busy, inset = false, secondary = true)
        FloopelButton(s(Res.string.applications_yours), { model.open(TravelerRoute(Destination.APPLICATIONS)) },
            Modifier.fillMaxWidth(), enabled = !state.busy, inset = false, secondary = true)
    }
}

@Composable
private fun TripDirectoryList(state: TravelerState, model: TravelerViewModel, section: TripDirectory) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.trips, model::refresh, loading = { LoadingRows() }) { rows ->
            val visible = rows.filter(section::includes)
            if (section == TripDirectory.MEMBER) StatusHeading(s(Res.string.notice_membership), s(Res.string.trip_member_hint))
            for (trip in visible) {
                val open = { model.open(trip.readerFromDirectory()) }
                if (section == TripDirectory.MEMBER) FloopelButton(trip.name, open,
                    Modifier.fillMaxWidth().testTag("owned-trip-" + trip.id), secondary = true,
                    inset = false, enabled = !state.busy)
                else OwnedTripCard(trip, open = open)
            }
            if (visible.isEmpty() && state.tripListCursor == null && !state.trips.loading && state.trips.failure == null)
                Body(s(Res.string.trip_directory_empty))
            state.tripListCursor?.let { NextPage(it, state.trips, model::more) { LoadingRows(1) } }
            if (section == TripDirectory.PRIVATE) FloopelButton(s(Res.string.journal_private_trip),
                { model.open(TravelerRoute(Destination.TRIP_FORM)) }, Modifier.fillMaxWidth(), inset = false)
        }
    }
}

@Composable
internal fun TripList(state: TravelerState, model: TravelerViewModel) {
    if (state.showTripDirectory) {
        TripShortcuts(state, model)
        return
    }
    state.tripDirectory?.let {
        TripDirectoryList(state, model, it)
        return
    }
    val trips = state.trips.value
    if (trips != null && !state.trips.loading && state.trips.failure == null && state.tripListCursor == null &&
        trips.any { it.isHistory && it.role != TripCallerRole.INVITEE }) {
        MyTripHistory(state, trips, model)
        return
    }
    if (state.trips.value?.isEmpty() == true && !state.trips.loading && state.trips.failure == null && state.tripListCursor == null) {
        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(s(Res.string.trip_start_new), style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp, lineHeightStyle = lines))
                Text(s(Res.string.trip_start_who), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                        letterSpacing = (-0.15).sp, lineHeightStyle = lines))
            }
            TripMenuRow(s(Res.string.trip_start_private), "trip_shield", s(Res.string.trip_start_private_body)) {
                model.open(TravelerRoute(Destination.TRIP_FORM))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TripMenuRow(s(Res.string.open_trip), "trip_world", s(Res.string.trip_start_public_body)) {
                model.open(TravelerRoute(Destination.TRIP_FORM, extra = "public"))
            }
            Text(s(Res.string.filter_activity).uppercase(), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal, letterSpacing = (-0.14).sp, lineHeightStyle = lines))
            TripMenuRow(s(Res.string.trip_start_invites), "mail", s(Res.string.trip_start_invites_body)) {
                model.open(TravelerRoute(Destination.INVITATIONS))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TripMenuRow(s(Res.string.applications_yours), "profile_route", s(Res.string.trip_start_applications_body)) {
                model.open(TravelerRoute(Destination.APPLICATIONS))
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.trips, model::refresh, loading = { LoadingRows() }) { trips ->
            Column { trips.forEach { trip -> OwnedTripCard(trip, compact = true) { model.open(trip.readerFromDirectory()) } } }
            state.tripListCursor?.let { NextPage(it, state.trips, model::more) { LoadingRows(1) } }
        }
        FloopelButton(s(Res.string.journal_invite), { model.open(TravelerRoute(Destination.INVITATIONS)) },
            Modifier.fillMaxWidth(), secondary = true, inset = false)
        FloopelButton(s(Res.string.journal_private_trip), { model.open(TravelerRoute(Destination.TRIP_FORM)) },
            Modifier.fillMaxWidth(), inset = false)
        if (state.trips.failure == null && !state.trips.loading) {
            val items = state.trips.value.orEmpty()
            if (items.any(TripDirectory.PUBLIC::includes)) FloopelButton(s(Res.string.trip_owned_open), {
                model.open(TravelerRoute(Destination.TRIPS, extra = TripDirectory.PUBLIC.routeKey))
            }, Modifier.fillMaxWidth().testTag("trips-managed-open"), inset = false)
            if (items.any(TripDirectory.MEMBER::includes)) FloopelButton(s(Res.string.trip_member_list), {
                model.open(TravelerRoute(Destination.TRIPS, extra = TripDirectory.MEMBER.routeKey))
            }, Modifier.fillMaxWidth().testTag("trips-as-member"), inset = false, secondary = true)
            // A shortcut is safe only if the whole inbox resolves to one current invitation.
            val single = state.recipientInvitations.takeIf { !it.loading && it.failure == null }
                ?.value?.takeIf { it.nextCursor == null }?.items?.singleOrNull { it.status == "pending" }
            val inviter = single?.inviterUsername?.trim()?.removePrefix("@")
            if (single != null && !inviter.isNullOrBlank() && single.id.isNotBlank() &&
                single.tripId.isNotBlank() && runCatching { kotlin.time.Instant.parse(single.expiresAt) > Clock.System.now() }.getOrDefault(false)) {
                FloopelButton(s(Res.string.invitation_from_host, "@$inviter"), {
                    model.open(TravelerRoute(Destination.INVITATIONS, extra = single.id))
                }, Modifier.fillMaxWidth().testTag("trips-incoming-single"), enabled = !state.busy,
                    inset = false, secondary = true)
            }
        }
    }
}

@Composable
private fun MyTripHistory(state: TravelerState, trips: List<TravelerTrip>, model: TravelerViewModel) {
    val rows = trips.filter { it.role != TripCallerRole.INVITEE }
    val (archive, current) = rows.partition { it.isHistory }
    val owner = rows.singleManagedOpenTrip()
    val totals = state.profileTotals.value
    val waiting = state.recipientInvitations.takeIf { !it.loading && it.failure == null }
        ?.value?.takeIf { it.nextCursor == null }?.pendingTrips()?.size
    val invitations = totals?.groupInvitations?.let { waiting?.plus(it) }
    val months = travelerMonths()
    LazyColumn(Modifier.fillMaxSize().testTag("trips-overview"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            JournalLink(s(Res.string.trip_start_invites), "mail",
                invitations?.let { s(Res.string.pending_invite_total, it) }, compact = true,
                enabled = !state.busy, modifier = Modifier.testTag("trips-incoming")) {
                model.open(TravelerRoute(Destination.INVITATIONS))
            }
        }
        if (owner != null) item {
            val count = totals?.takeIf { it.managedTripId == owner.id }?.incoming
            JournalLink(s(Res.string.manage_applications), "profile_route",
                count?.let { s(Res.string.trip_waiting_total, it, owner.name) } ?: owner.name, compact = true,
                enabled = !state.busy, modifier = Modifier.testTag("trips-incoming-applications")) {
                model.open(TravelerRoute(Destination.TRIP_APPLICATIONS, owner.id))
            }
        }
        for (section in listOf(current, archive)) {
            val past = section === archive
            item {
                TripSectionCount(s(if (past) Res.string.journey_archive_heading else Res.string.account_profile_journeys),
                    section.size)
            }
            items(section, key = { it.id }) { trip ->
                val kind = when (trip.capabilities?.visibility) {
                    TripVisibility.PUBLIC -> s(if (past) Res.string.open_trip else Res.string.trip_kind_public)
                    TripVisibility.PRIVATE -> s(if (past) Res.string.trip_start_private else Res.string.trip_kind_private)
                    else -> null
                }
                val status = s(when {
                    trip.status == TripStatus.CANCELLED -> Res.string.trip_cancelled
                    trip.status == TripStatus.COMPLETED -> Res.string.trip_completed
                    past -> Res.string.journey_ended_label
                    trip.role == TripCallerRole.ORGANIZER -> Res.string.arrival_organizer
                    else -> Res.string.trip_member_label
                })
                val date = tripCatalogDate(trip.startsOn, trip.endsOn, months)
                TripPhotoRow(trip.name, listOfNotNull(kind, status, date).joinToString(" · "),
                    trip.bannerPhoto?.url, trip.id, !state.busy) {
                    model.open(trip.readerFromDirectory())
                }
            }
        }
        item {
            FloopelButton(s(Res.string.journal_private_trip), { model.open(TravelerRoute(Destination.TRIP_FORM)) },
                Modifier.fillMaxWidth(), inset = false)
        }
        item {
            FloopelButton(s(Res.string.applications_yours), { model.open(TravelerRoute(Destination.APPLICATIONS)) },
                Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
        for (section in TripDirectory.entries.filter { rows.any(it::includes) }) item {
            val label = when (section) {
                TripDirectory.PUBLIC -> Res.string.trip_owned_open
                TripDirectory.PRIVATE -> Res.string.trip_owned_private
                TripDirectory.MEMBER -> Res.string.trip_member_list
            }
            FloopelButton(s(label), { model.open(TravelerRoute(Destination.TRIPS, extra = section.routeKey)) },
                Modifier.fillMaxWidth().testTag("trips-" + section.routeKey), secondary = true, inset = false)
        }
    }
}

@Composable
internal fun TripDetail(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null) {
    if (state.tripAction != null) { TripActionScreen(state, model); return }
    state.tripLanding?.let { landing ->
        TripArrivalScreen(state, model, landing)
        return
    }
    val months = travelerMonths()
    val owned = state.ownOpenTrip
    if (owned != null && state.showOpenTripReceipt) {
        val active = owned.capabilities?.registrationOpenAtRead == true
        val dates = tripCatalogDate(owned.startsOn, owned.endsOn, months)
        val empty = state.emptyApplicationsForReceipt
        ActionFeedback(s(if (active) Res.string.trip_created_registration_open else Res.string.trip_open_created),
            if (active && !empty.loading && empty.failure == null && empty.value == true)
                s(Res.string.trip_created_no_applications, owned.name, dates)
            else s(Res.string.trip_open_manage_hint, owned.name + " · " + dates),
            caution = false) {
            FloopelButton(s(Res.string.trip_manage_open), model::back, Modifier.fillMaxWidth().testTag("trip-created-manage"), enabled = !state.busy, inset = false)
            FloopelButton(s(Res.string.notice_back_open_trip), { model.tab(Destination.OPEN_TRIPS) },
                Modifier.fillMaxWidth().testTag("trip-created-catalog"), enabled = !state.busy, inset = false)
        }
        return
    }
    state.organizerOverview?.let { trip ->
        OrganizerOverview(trip, state, model)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ReadContent(state.trip, model::refresh, errorModifier = PageErrorInset, loading = {
            LoadingLayout { phase ->
                if (state.route.extra != "manage") {
                    LoadingBlock(Modifier.fillMaxWidth().aspectRatio(TripBannerPolicy.AspectRatio), phase,
                        shape = androidx.compose.ui.graphics.RectangleShape)
                }
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth(.32f).height(16.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.83f).height(28.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.6f).height(18.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.76f).height(18.dp), phase)
                    LoadingListItems(phase, 2, avatar = true)
                }
            }
        }) { trip ->
            if (state.route.extra == "manage" && trip.role == TripCallerRole.ORGANIZER && trip.id == state.route.id) {
                TripManagement(trip, state, model, selectPhoto)
                return@ReadContent
            }
            val firstSpotId = state.plan.value?.takeIf {
                trip.role != TripCallerRole.INVITEE && !state.plan.loading && state.plan.failure == null &&
                    it.itineraryId.isNotBlank() && it.itineraryId == trip.workingItineraryId
            }?.stops?.firstOrNull()?.spotId
            val cover = trip.bannerPhoto?.url?.takeIf(String::isNotBlank)
                ?: state.stopCards[firstSpotId]?.takeIf { it.id == firstSpotId && it.kind == CatalogKind.SPOT }?.coverUrl
            if (cover != null) Media(cover, Modifier.fillMaxWidth().aspectRatio(TripBannerPolicy.AspectRatio).testTag("trip-reader-cover"))
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(s(trip.stateLabel()),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(trip.name, style = MaterialTheme.typography.headlineMedium)
                val organizer = state.members.value?.firstOrNull { it.active && it.role == TripRole.ORGANIZER }
                organizer?.let {
                    val role = s(Res.string.trip_organizer)
                    val name = tripIdentityLabel(it.displayName, it.username, role)
                    val self = it.username.isNotBlank() && it.username.equals(state.profile.value?.username, ignoreCase = true)
                    Body(listOfNotNull(name, role, s(Res.string.trip_you).takeIf { self }).distinct().joinToString(" · "))
                }
                Body(tripCatalogDate(trip.startsOn, trip.endsOn, months) + " · " + trip.timezone)
                if (trip.role != TripCallerRole.INVITEE) Body(s(Res.string.trip_capacity, trip.participantCount, trip.capabilities?.participantLimit ?: 5, 1) + " · " +
                    s(Res.string.trip_your_role, s(if (trip.role == TripCallerRole.ORGANIZER) Res.string.trip_organizer else Res.string.trip_participant).lowercase()))
                if (trip.role == TripCallerRole.ORGANIZER) {
                    if (owned != null) {
                        val opens = owned.capabilities?.registrationOpensAt
                        val closes = owned.capabilities?.registrationClosesAt
                        if (opens != null && closes != null) Body(s(Res.string.trip_kind_registration_summary,
                            tripRegistrationRange(opens.toString(), closes.toString(), trip.timezone, months)))
                        JournalLink(s(Res.string.manage_applications), FloopelIcons.Groups, enabled = !state.busy) {
                            model.open(TravelerRoute(Destination.TRIP_APPLICATIONS, trip.id))
                        }
                    }
                    FloopelButton(s(if (owned == null) Res.string.journal_manage_trip else Res.string.trip_manage_open), {
                        model.open(TravelerRoute(Destination.TRIP, trip.id, "manage"))
                    }, Modifier.fillMaxWidth().testTag("trip-manage"), enabled = !state.busy)
                }
                if (trip.role != TripCallerRole.INVITEE) {
                ReadErrors(state.members.failure, state.plan.failure, retry = model::refresh)
                ReadValue(state.members, loading = { LoadingRows(avatar = true) }) { members ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        members.filter { it.active && it.role == TripRole.PARTICIPANT }.forEach { member ->
                            val label = if (member.username.isNotBlank() && member.username.equals(state.profile.value?.username, ignoreCase = true))
                                s(Res.string.trip_you) else s(Res.string.trip_participant)
                            Body(tripIdentityLabel(member.displayName, member.username, s(Res.string.trip_participant)) + " · " + label)
                        }
                    }
                }
                ReadValue(state.plan, loading = { LoadingRows() }) { plan ->
                    var day by rememberSaveable(trip.id) { mutableIntStateOf(0) }
                    val route = remember(plan, trip.startsOn, trip.endsOn) { plan.asSchedule(dayCount(trip.startsOn, trip.endsOn)) }
                    TravelDays(route, day, state.stopCards, enabled = !state.busy, select = { day = it },
                        change = { _, _ -> }, addDay = null, addSpot = null, start = trip.startsOn, zone = trip.timezone,
                        editStop = { visit -> model.openEntry(state.stopCards[visit.spotId]
                            ?: CatalogEntry(visit.spotId, visit.spotId, visit.label, null, CatalogKind.SPOT, null)) })
                }
                } else FloopelButton(s(Res.string.manage_invitations), { model.open(TravelerRoute(Destination.INVITATIONS)) }, Modifier.fillMaxWidth())
                if (model.commentsAvailable && state.discussionTrip != null) {
                    ItineraryDiscussion(null, !state.busy, model::openReaderComments)
                }
                if (trip.status == TripStatus.ACTIVE && trip.role == TripCallerRole.PARTICIPANT)
                    FloopelButton(s(Res.string.trip_leave), { model.requestTripLifecycle(TripLifecycleAction.LEAVE) },
                        Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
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
private fun TripManagement(trip: TravelerTrip, state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection?) {
    val active = trip.status == TripStatus.ACTIVE
    val enabled = !state.busy && !state.trip.loading && state.trip.failure == null
    if (state.upcomingOwnerManagement) {
        UpcomingTripManagement(trip, model, enabled && !state.unknownOutcome && !state.tripMutationRecovery.required)
        return
    }
    var banner by rememberSaveable(state.identity.generation, trip.id) { mutableStateOf(false) }
    fun open(destination: Destination, extra: String = "") = model.open(TravelerRoute(destination, trip.id, extra))
    @Composable
    fun action(title: String, artwork: String, subtitle: String? = null,
        modifier: Modifier = Modifier, onClick: () -> Unit) {
        JournalLinkContent(title, subtitle, enabled, modifier, onClick, compact = subtitle == null,
            labelStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = (-0.24).sp)) {
            JournalIcon(artwork, 20.dp, MaterialTheme.colorScheme.primary)
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(trip.name, Modifier.heightIn(min = 29.dp).wrapContentHeight(), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 27.sp, letterSpacing = (-0.3).sp)
        Text(tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths()),
            Modifier.heightIn(min = 21.dp).wrapContentHeight(), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Normal, fontSize = 14.sp,
            lineHeight = 19.sp, letterSpacing = (-0.21).sp)
        action(s(if (active) Res.string.journal_member_actions else Res.string.manage_members),
            "nav_profile", if (active) s(Res.string.journal_active_only) else null) {
            open(Destination.MEMBERS, if (active) "transfer" else "")
        }
        if (active) action(s(Res.string.trip_cancel), "route", s(Res.string.journal_confirm_needed)) {
            model.requestTripLifecycle(TripLifecycleAction.CANCEL)
        }
        action(s(Res.string.manage_invitations), "mail") { open(Destination.INVITATIONS) }
        if (trip.capabilities?.visibility != TripVisibility.PRIVATE)
            action(s(Res.string.manage_applications), "nav_profile") { open(Destination.TRIP_APPLICATIONS) }
        if (active) {
            action(s(Res.string.trip_edit), "registration_calendar",
                modifier = Modifier.testTag("trip-edit-open")) { open(Destination.TRIP_FORM, "edit") }
            if (trip.workingItineraryId.isNotBlank()) action(s(Res.string.travel_change_route), "route") {
                model.open(TravelerRoute(Destination.ITINERARY, trip.workingItineraryId))
            }
            action(s(Res.string.journal_change_banner), "photo_attach") { banner = !banner }
            if (banner) ImageEditor(state, selectPhoto, model::refresh, chooseLabel = Res.string.choose_trip_banner) {
                model.uploadImage(it, banner = true)
            }
            FloopelCompactButton(s(Res.string.trip_complete), { model.requestTripLifecycle(TripLifecycleAction.COMPLETE) },
                Modifier.fillMaxWidth(), enabled = enabled)
        }
        if (state.stack.size == 1) FloopelButton(s(Res.string.trip_yours),
            { model.open(TravelerRoute(Destination.TRIPS)) }, Modifier.fillMaxWidth(), secondary = true)
    }
}

@Composable
internal fun Applications(state: TravelerState, model: TravelerViewModel) {
    if (state.noApplicants) {
        ReadContent(state.trip, model::refresh, loading = { LoadingSummary() }) { trip ->
            if (state.trip.failure == null && trip.id == state.route.id && trip.role == TripCallerRole.ORGANIZER) {
                StatusSummary(s(Res.string.journal_incoming_empty), trip.name, s(Res.string.journal_incoming_hint)) {
                    FloopelButton(s(Res.string.return_to_trip), model::back, Modifier.fillMaxWidth()
                        .testTag("no-applicants-back"), inset = false)
                }
            } else ErrorPanel(ReadFailure(403), model::refresh)
        }
        return
    }
    val organizer = state.route.destination == Destination.TRIP_APPLICATIONS
    val applications = state.applications
    // A returning applicant has already seen a request, even if the refreshed list is empty.
    // Reuse the list footer there. First-time visitors still get the empty-state guidance.
    val fromHistory = state.route.extra == ApplicantHistoryOrigin &&
        state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.APPLICATION
    if (!organizer && !fromHistory && !applications.loading && applications.failure == null &&
        applications.value?.let { it.items.isEmpty() && it.nextCursor == null } == true) {
        StatusSummary(s(Res.string.journal_no_applications), s(Res.string.journal_applications_body)) {
            FloopelButton(s(Res.string.journal_browse_trips), { model.tab(Destination.OPEN_TRIPS) },
                Modifier.fillMaxWidth().testTag("no-applications-explore"), inset = false)
        }
        return
    }
    if (!organizer) {
        MyApplications(state, model)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.trip, model::refresh, loading = { LoadingTextBlock() }) { trip ->
            if (trip.id == state.route.id && trip.role == TripCallerRole.ORGANIZER) {
                Text(trip.name, style = MaterialTheme.typography.titleLarge)
                Body(tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths()) +
                    " · " + s(Res.string.home_left, (5 - trip.participantCount).coerceAtLeast(0)))
            }
        }
        ReadContent(state.applications, model::refresh, loading = { LoadingRows(avatar = true) }) { page ->
            page.items.forEach { application ->
                val name = application.applicantDisplayName.ifBlank { application.applicantUsername }
                val detail = application.message?.trim()?.takeIf(String::isNotEmpty)
                ActionRow(name.ifBlank { application.tripName },
                    listOfNotNull(s(application.status.label()), detail).joinToString("\n"),
                    { model.open(application.reviewRoute()) },
                    leading = { TravelerAvatar(profileInitials(name), 40.dp, null) })
            }
            if (page.nextCursor != null) NextPage(page.nextCursor, state.applications, model::more) { LoadingRows(1, avatar = true) }
        }
    }
}

private const val ApplicantHistoryOrigin = "applicant-history"

@Composable
private fun MyApplications(state: TravelerState, model: TravelerViewModel) {
    val read = state.applications
    val colors = MaterialTheme.colorScheme
    val months = travelerMonths()
    // The application endpoint has no media. Reuse a matching public catalog entry, never fetch per row.
    val catalog = state.openTrips.value?.items.takeIf { state.openTrips.failure == null && !state.openTrips.loading }
        ?: state.applicationOffers.value?.items.takeIf { state.applicationOffers.failure == null && !state.applicationOffers.loading }
    val byId = remember(catalog) { catalog.orEmpty().associateBy { it.id } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(read, model::refresh, loading = { ApplicationRowsLoading(3) }) { page ->
            if (page.items.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s(Res.string.applications_all), Modifier.weight(1f).semantics { heading() }
                        .layout { measurable, constraints ->
                            val title = measurable.measure(constraints)
                            // The font can round ascent and descent separately. Absorb only extra leading
                            // on one line, never constrain a wrapped or enlarged heading.
                            val line = 24.sp.roundToPx().coerceAtLeast(constraints.minHeight)
                            val height = if (title.height == line + 1) line else title.height
                            layout(title.width, height) { title.placeRelative(0, 0) }
                        }, style = MaterialTheme.typography.titleLarge, fontSize = 20.sp,
                        lineHeight = 24.sp, letterSpacing = (-0.30).sp, fontWeight = FontWeight.Bold)
                    if (page.nextCursor == null) Text(page.items.size.toString(),
                        Modifier.testTag("applications-count"), style = MaterialTheme.typography.bodyMedium,
                        fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal,
                        letterSpacing = (-0.14).sp, color = colors.onSurfaceVariant)
                }
            }
            page.items.forEach { item ->
                val trip = byId[item.tripId]
                val photo = trip?.banner?.url ?: trip?.previewSpot?.spot?.coverUrl
                val status = when (item.status) {
                    TripApplicationStatus.PENDING -> Res.string.journal_pending
                    TripApplicationStatus.APPROVED -> if (item.currentMember) Res.string.application_row_accepted else Res.string.application_membership_ended
                    TripApplicationStatus.REJECTED -> Res.string.application_row_declined
                    TripApplicationStatus.WITHDRAWN -> Res.string.application_withdrawn
                    TripApplicationStatus.CLOSED -> Res.string.trip_apply_closed
                    TripApplicationStatus.UNKNOWN -> Res.string.application_status_heading
                }
                val membership = if (item.status == TripApplicationStatus.APPROVED && item.currentMember)
                    s(Res.string.journal_active_member) else null
                Row(Modifier.fillMaxWidth().testTag("my-application-${item.id}")
                    .semantics { membership?.let { stateDescription = it } }.clickable(role = Role.Button) {
                    model.open(TravelerRoute(Destination.APPLICATION, item.id))
                }.heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val thumbnail = Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(13.dp))
                    var failed by remember(item.tripId, photo) { mutableStateOf(false) }
                    if (!photo.isNullOrBlank() && !failed) {
                        Media(photo, thumbnail.testTag("application-photo-${item.id}"), onImageReady = { failed = !it })
                    } else {
                        Box(thumbnail.testTag("application-route-${item.id}").background(colors.primaryContainer),
                            contentAlignment = Alignment.Center) {
                            JournalIcon("profile_route", 24.dp, colors.primary)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.tripName, style = MaterialTheme.typography.titleMedium, fontSize = 16.sp,
                            lineHeight = 21.sp, letterSpacing = (-0.24).sp, fontWeight = FontWeight.SemiBold)
                        val dates = tripCatalogDate(item.startsOn, item.endsOn, months).takeIf(String::isNotBlank)
                        Text(listOfNotNull(s(status), dates).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                            fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.14).sp, fontWeight = FontWeight.Normal)
                    }
                }
            }
            if (page.nextCursor != null) NextPage(page.nextCursor, read, model::more) { ApplicationRowsLoading(1) }
            FloopelButton(s(Res.string.journal_browse_trips), { model.tab(Destination.OPEN_TRIPS) },
                Modifier.fillMaxWidth().testTag("applications-explore"), secondary = true, inset = false)
        }
    }
}

@Composable
private fun ApplicationRowsLoading(count: Int) {
    LoadingLayout { phase ->
        repeat(count) { index ->
            if (index > 0) Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LoadingBlock(Modifier.size(82.dp, 76.dp), phase, shape = RoundedCornerShape(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth(.82f).height(18.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.63f).height(14.dp), phase)
                }
            }
        }
    }
}

@Composable
internal fun ApplicationReader(state: TravelerState, model: TravelerViewModel, review: (TripApplicationDecision) -> Unit) {
    state.applicationSummary?.let {
        ApplicationSummaryContent(it, state, model)
        return
    }
    if (state.applicationNeedsReload) return
    state.applicationParticipant?.let { trip ->
        val item = requireNotNull(state.approvedMembership)
        val context = state.applicationTrip
        val organizer = context?.organizer?.let { tripIdentityLabel(it.displayName, it.username, "") }?.takeIf(String::isNotBlank)
        val capacity = trip.capabilities?.remainingParticipants ?: context?.remainingParticipants
        val summary = listOfNotNull(organizer, organizer?.let { s(Res.string.application_host) },
            capacity?.let { s(Res.string.home_left, it) }).joinToString(" · ")
        val routeNames = context?.let(state::visibleRoutePreview)?.spotNames?.joinToString(" → ")
            ?: context?.previewSpot?.spot?.title
        val applicant = tripIdentityLabel(item.applicantDisplayName, item.applicantUsername, "").takeIf(String::isNotBlank)
        val idle = !state.busy && !state.tripMutationRecovery.required
        StatusSummary(trip.name, listOfNotNull(applicant, s(Res.string.application_accepted)).joinToString(" · "),
            listOfNotNull(summary.takeIf(String::isNotBlank), routeNames).joinToString("\n")) {
            FloopelButton(s(Res.string.application_view_route), { model.open(TravelerRoute(Destination.TRIP, trip.id)) },
                Modifier.fillMaxWidth().testTag("application-member-route"), enabled = idle, inset = false)
            FloopelButton(s(Res.string.open_trip), { model.openTrip(trip.id) },
                Modifier.fillMaxWidth(), secondary = true, enabled = idle, inset = false)
            FloopelButton(s(Res.string.trip_leave), { model.open(TravelerRoute(Destination.TRIP, trip.id, "review-leave")) },
                Modifier.fillMaxWidth().testTag("application-member-leave"), secondary = true, enabled = idle, inset = false)
        }
        return
    }
    state.pastApplication?.let { item ->
        val withdrawn = item.status == TripApplicationStatus.WITHDRAWN
        val explore: () -> Unit = { model.tab(Destination.OPEN_TRIPS) }
        if (state.showApplicationReceipt) {
            if (withdrawn) ActionFeedback(s(Res.string.review_withdrawn), s(Res.string.review_no_member_trip), caution = false) {
                FloopelButton(s(Res.string.view_open_trip), explore, Modifier.fillMaxWidth(), enabled = !state.busy, inset = false)
            } else RejectedApplication(item.tripName, !state.busy, explore)
        } else {
            ApplicationHistory(item, state.applicationTrip, !state.busy, explore) {
                if (state.stack.getOrNull(state.stack.lastIndex - 1)?.destination == Destination.APPLICATIONS) model.back()
                else model.open(TravelerRoute(Destination.APPLICATIONS, extra = ApplicantHistoryOrigin))
            }
        }
        return
    }
    if (state.pendingOwnApplication) {
        PendingTripApplication(state, model, requireNotNull(state.application.value)) { review(TripApplicationDecision.WITHDRAW) }
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.application, model::refresh, loading = { LoadingSummary(withAvatar = true) }) { item ->
            val reviewing = item.viewer == TripApplicationViewer.ORGANIZER && item.status == TripApplicationStatus.PENDING
            val dates = tripCatalogDate(item.startsOn, item.endsOn, travelerMonths())
            val remaining = state.organizerReviewTrip?.capabilities?.remainingParticipants
            val compact = reviewing && remaining != null
            val visibleCapacity = remaining ?: state.applicationTrip?.remainingParticipants?.takeIf {
                reviewing && !state.trip.loading && state.trip.failure == null && state.trip.value == null
            }
            if (!compact) ApplicationRole(s(if (reviewing) Res.string.trip_organizer else item.status.label()))
            val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(item.tripName, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)
                val schedule = listOfNotNull(dates, visibleCapacity?.let { s(Res.string.home_left, it) }).joinToString(" · ")
                val organizer = state.profile.value?.takeIf {
                    compact && !state.profile.loading && state.profile.failure == null && it.username.isNotBlank() &&
                        !it.username.equals(item.applicantUsername, ignoreCase = true) &&
                        (it.profileId == null || it.profileId != item.profileId)
                }?.let { tripIdentityLabel("${it.firstName} ${it.lastName}", it.username, "") }
                Text(if (organizer == null || !item.canApprove) schedule else "$organizer · " + s(Res.string.journal_org_label),
                    modifier = if (organizer == null || !item.canApprove) Modifier else Modifier.semantics { stateDescription = schedule },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)
            }
            if (compact) {
                val username = item.applicantUsername.trim().removePrefix("@")
                val name = item.applicantDisplayName.trim().takeIf { it.isNotBlank() }
                val handle = username.takeIf { it.isNotBlank() }?.let { "@$it" }
                val label = listOfNotNull(name, handle).joinToString(" · ").ifBlank { s(Res.string.journal_applicant) }
                val profileAction = if (handle == null) Modifier else Modifier.clickable(
                    enabled = !state.busy, role = Role.Button, onClickLabel = s(Res.string.public_profile),
                ) { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username, applicantPreview = true)) }
                Row(Modifier.fillMaxWidth().clip(FloopelShape.publicationCover)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow).then(profileAction)
                    .testTag("application-reader-profile").padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(listOfNotNull(label, item.message?.trim()?.takeIf(String::isNotBlank)).joinToString("\n"),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                        fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurface)
                }
            } else if (item.viewer == TripApplicationViewer.ORGANIZER) {
                val username = item.applicantUsername.trim()
                val name = item.applicantDisplayName.ifBlank { username }
                if (username.isNotEmpty()) {
                    Surface(onClick = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username, applicantPreview = true)) },
                        enabled = !state.busy, modifier = Modifier.fillMaxWidth().testTag("application-reader-profile")) {
                        Row(Modifier.heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(40.dp).clip(FloopelShape.pill).background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center) {
                                Icon(FloopelIcons.PersonOutline, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                Body("@$username · " + s(Res.string.journal_applicant))
                            }
                            Box(Modifier.padding(end = 4.dp)) {
                                JournalIcon("settings_arrow", 20.dp, MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                } else if (name.isNotBlank()) Text(name, style = MaterialTheme.typography.titleMedium)
            }
            if (!compact) item.message?.takeIf(String::isNotBlank)?.let { StatusMessage(it) }
            if (item.status == TripApplicationStatus.PENDING && (!reviewing ||
                    !item.canApprove || !item.approvalUnavailableReason.isNullOrBlank())) {
                val explanation = when (item.approvalUnavailableReason) {
                    "full" -> Res.string.trip_registration_full
                    "registration_closed" -> Res.string.trip_registration_closed
                    "trip_closed", "schedule_ended", "trip_unavailable" -> Res.string.trip_registration_unavailable
                    else -> Res.string.trip_admission_body
                }
                InfoCard(s(explanation))
            }
            if (item.currentMember) FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, item.tripId)) }, Modifier.fillMaxWidth())
            else if (item.status == TripApplicationStatus.APPROVED) InfoCard(s(Res.string.trip_application_history))
            fun allowed(value: TripApplicationDecision) = DecisionReview.Application(value).allowed(state)
            val applicant = item.applicantDisplayName.trim().substringBefore(' ')
            if (allowed(TripApplicationDecision.APPROVE)) FloopelButton(
                if (applicant.isBlank()) s(Res.string.approve) else s(Res.string.accept_applicant_named, applicant),
                { review(TripApplicationDecision.APPROVE) }, Modifier.fillMaxWidth().testTag("application-approve"), inset = false)
            if (allowed(TripApplicationDecision.REJECT)) FloopelButton(s(Res.string.reject_applicant),
                { review(TripApplicationDecision.REJECT) }, Modifier.fillMaxWidth().testTag("application-reject"), secondary = true, inset = false)
            if (allowed(TripApplicationDecision.WITHDRAW)) FloopelButton(s(Res.string.withdraw),
                { review(TripApplicationDecision.WITHDRAW) }, Modifier.fillMaxWidth(), secondary = true, inset = false)
        }
    }
}

@Composable
internal fun TripNoticeReader(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.notice, model::refresh, loading = { LoadingSummary() }) { item ->
            val removed = item.outcome == TripNoticeOutcome.MEMBER_REMOVED
            val ended = removed && !item.currentMember
            val approved = ended && item.applicationStatus == TripApplicationStatus.APPROVED
            Text(s(when (item.outcome) {
                TripNoticeOutcome.MEMBER_REMOVED -> if (approved) Res.string.notice_application_approved else Res.string.notice_removed
                TripNoticeOutcome.CANCELLED -> Res.string.notice_cancelled
                TripNoticeOutcome.SCHEDULE_CHANGED -> Res.string.notice_schedule
                TripNoticeOutcome.UNKNOWN -> Res.string.trip_notice
            }), style = MaterialTheme.typography.titleLarge)
            if (approved) Body(s(Res.string.notice_membership_ended))
            Body(listOf(item.tripName, tripCatalogDate(item.startsOn, item.endsOn,
                travelerMonths())).filter(String::isNotBlank).joinToString(" · "))
            InfoCard(s(if (ended) Res.string.notice_access_ended else Res.string.notice_own_only))
            if (ended) FloopelButton(s(Res.string.notice_back_open_trip), { model.tab(Destination.OPEN_TRIPS) },
                Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !state.busy)
            if (item.currentMember) FloopelButton(s(Res.string.trip_open), { model.open(TravelerRoute(Destination.TRIP, item.tripId)) }, Modifier.fillMaxWidth())
            item.applicationId?.let { applicationId -> FloopelButton(s(Res.string.trip_application), {
                model.open(TravelerRoute(Destination.APPLICATION, applicationId))
            }, Modifier.fillMaxWidth(), secondary = true) }
        }
    }
}

@Composable
internal fun Members(state: TravelerState, model: TravelerViewModel, review: (DecisionReview) -> Unit) {
    if (state.tripAction != null) { TripActionScreen(state, model); return }
    if (state.noTransferTarget) {
        ActionFeedback(s(Res.string.trip_no_transfer_target), s(Res.string.trip_no_transfer_help)) {
            FloopelButton(s(Res.string.trip_open_members), {
                model.open(TravelerRoute(Destination.INVITATIONS, state.route.id))
            }, Modifier.fillMaxWidth().testTag("transfer-open-members"), enabled = !state.busy, inset = false)
        }
        return
    }
    val trip = state.trip.value
    val active = state.members.value?.filter { it.active }
    if (state.choosingTransferTarget && trip != null && active != null) {
        TransferTargets(state, model, trip, active, review)
        return
    }
    if (trip != null && trip.id == state.route.id && trip.role != TripCallerRole.INVITEE &&
        trip.capabilities?.visibility == TripVisibility.PUBLIC && active != null &&
        !state.members.loading && state.members.failure == null && !state.trip.loading && state.trip.failure == null) {
        OpenTripRoster(trip, active, state, model)
        return
    }
    val privateTrip = trip?.capabilities?.visibility == TripVisibility.PRIVATE
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = if (privateTrip) 16.dp else 12.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ReadContent(state.trip, model::refresh, loading = { LoadingRows(avatar = true) }) { trip ->
                val manager = trip.role == TripCallerRole.ORGANIZER && trip.id == state.route.id
                if (trip.id != state.route.id || trip.role == TripCallerRole.INVITEE || state.trip.failure != null) return@ReadContent
                Text(trip.name, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = if (privateTrip) 29.sp else 24.sp)
                ReadErrors(state.members.failure, state.plan.failure, retry = model::refresh)
                ReadValue(state.members, loading = { LoadingRows(avatar = true) }) { members ->
                    val active = members.filter { it.active }
                    val participants = active.filter { it.role == TripRole.PARTICIPANT }
                    active.firstOrNull { it.role == TripRole.ORGANIZER }?.let { organizer ->
                        val name = tripIdentityLabel(organizer.displayName, organizer.username, s(Res.string.trip_organizer))
                        val role = s(Res.string.trip_organizer)
                        Text(listOf(name, role).distinct().joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                            fontSize = 14.sp, lineHeight = if (privateTrip && !manager) 21.sp else if (privateTrip) 20.sp else 19.sp,
                            fontWeight = if (privateTrip) FontWeight.Normal else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (participants.isEmpty()) Body(s(Res.string.trip_no_participants))
                    else Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        val panelInsets = when {
                            privateTrip && manager -> PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)
                            privateTrip -> PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            else -> PaddingValues(16.dp)
                        }
                        Column(Modifier.fillMaxWidth().heightIn(min = if (privateTrip && !manager) 82.dp else 0.dp)
                            .padding(panelInsets),
                            verticalArrangement = Arrangement.spacedBy(if (manager) 10.dp else 0.dp, Alignment.CenterVertically)) {
                            participants.forEach { member ->
                                val name = tripIdentityLabel(member.displayName, member.username, s(Res.string.trip_participant))
                                Text(name + " · " + s(Res.string.journal_active_member),
                                    modifier = if (manager && privateTrip) Modifier.padding(bottom = 1.dp) else Modifier,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                                    fontSize = if (manager) 16.sp else 15.sp,
                                    lineHeight = if (manager) 24.sp else if (privateTrip) 20.sp else 22.sp, fontWeight = FontWeight.Normal)
                                if (manager && trip.status == TripStatus.ACTIVE && state.members.failure == null &&
                                    !state.members.loading && state.trip.failure == null && !state.trip.loading) {
                                    MemberActions(member, name, model, state.busy, privateTrip, review)
                                }
                            }
                        }
                    }
                    if (manager && trip.capabilities?.visibility != TripVisibility.PUBLIC) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            TripMenuRow(s(Res.string.journal_manage_trip), "manage_route", enabled = !state.busy) {
                                model.open(TravelerRoute(Destination.TRIP, trip.id, "manage"))
                            }
                            TripMenuRow(s(Res.string.manage_invitations), "settings_mail", enabled = !state.busy) {
                                model.open(TravelerRoute(Destination.INVITATIONS, trip.id))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenTripRoster(trip: TravelerTrip, active: List<TripMember>, state: TravelerState, model: TravelerViewModel) {
    val organizer = s(Res.string.journal_org_label)
    val memberLabel = s(Res.string.journal_active_member)
    val host = active.firstOrNull { it.role == TripRole.ORGANIZER }?.let {
        tripIdentityLabel(it.displayName, it.username, "")
    }
    val subtitle = listOfNotNull(host?.takeIf(String::isNotBlank), organizer).joinToString("  ·  ")
    val participants = active.filter { it.role == TripRole.PARTICIPANT }
    var expanded by rememberSaveable(state.identity.generation, trip.id) { mutableStateOf(false) }
    StatusSummary(trip.name, subtitle) {
        if (participants.isEmpty()) StatusMessage(s(Res.string.trip_no_participants))
        else {
            val visible = if (expanded) participants else participants.take(1)
            val labels = visible.map { person ->
                tripIdentityLabel(person.displayName, person.username, memberLabel) + "   ·   " + memberLabel
            }
            val others = participants.size - visible.size
            val rest = if (others > 0) s(if (others == 1) Res.string.trip_other_member else Res.string.trip_other_members, others) else null
            StatusMessage((labels + listOfNotNull(rest)).joinToString("\n"))
            if (others > 0) FloopelButton(s(Res.string.trip_see_members), { expanded = true },
                Modifier.fillMaxWidth().testTag("trip-members-see-all"), secondary = true, inset = false)
        }
        if ((participants.size <= 1 || expanded) && trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE) {
            FloopelButton(s(Res.string.manage_members), {
                model.open(TravelerRoute(Destination.MEMBERS, trip.id, "transfer"))
            }, Modifier.fillMaxWidth().testTag("trip-open-member-management"), secondary = true,
                enabled = !state.busy, inset = false)
        }
    }
}

@Composable
private fun TransferTargets(state: TravelerState, model: TravelerViewModel, trip: TravelerTrip,
    active: List<TripMember>, review: (DecisionReview) -> Unit) {
    val organizer = s(Res.string.journal_org_label)
    val participant = s(Res.string.trip_member_label)
    val participants = active.filter { it.role == TripRole.PARTICIPANT }
    val canManage = !state.busy && !state.unknownOutcome && !state.tripMutationRecovery.required
    val dates = tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    val host = active.firstOrNull { it.role == TripRole.ORGANIZER }?.let {
        tripIdentityLabel(it.displayName, it.username, "")
    }?.takeIf(String::isNotBlank)
    StatusSummary(trip.name, dates) {
        participants.forEach { member ->
            key(member.profileId) {
                val name = tripIdentityLabel(member.displayName, member.username, participant)
                val label = "$name · $participant"
                StatusMessage(if (participants.size == 1 && host != null) "$host · $organizer\n$label" else label)
                val transfer = if (participants.size == 1) s(Res.string.trip_transfer_organizer)
                    else s(Res.string.trip_transfer_named, name)
                FloopelButton(transfer, { model.requestTripTransfer(member.profileId, name) },
                    Modifier.fillMaxWidth().testTag("trip-transfer-${member.profileId}"), inset = false,
                    enabled = canManage && member.profileId.isNotBlank())
                val remove = DecisionReview.RemoveMember(member.profileId)
                FloopelButton(s(Res.string.trip_remove_target, name), { review(remove) },
                    Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = remove.allowed(state))
            }
        }
        FloopelButton(s(Res.string.journal_manage_trip), {
            val manage = TravelerRoute(Destination.TRIP, trip.id, "manage")
            if (state.stack.getOrNull(state.stack.lastIndex - 1) == manage) model.back() else model.open(manage)
        }, Modifier.fillMaxWidth(), secondary = true, inset = false, enabled = !state.busy)
    }
}

@Composable
private fun MemberActions(member: TripMember, name: String, model: TravelerViewModel, busy: Boolean,
    privateTrip: Boolean, review: (DecisionReview) -> Unit) {
    val colors = MaterialTheme.colorScheme
    @Composable fun Action(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
        if (privateTrip) {
            OutlinedButton(onClick = onClick, enabled = !busy, modifier = modifier.fillMaxWidth(),
                shape = FloopelShape.action, border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.primary),
                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp)) {
                Text(label, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = LocalContentColor.current,
                    fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
            }
        } else {
            FloopelButton(label, onClick, modifier.fillMaxWidth(), secondary = true, enabled = !busy)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Action(s(Res.string.trip_remove_named, name)) { review(DecisionReview.RemoveMember(member.profileId)) }
        Action(s(Res.string.trip_transfer_named, name), Modifier.testTag("trip-transfer-${member.profileId}")) {
            model.requestTripTransfer(member.profileId, name)
        }
    }
}

@Composable
internal fun Invitations(state: TravelerState, model: TravelerViewModel, backHandler: @Composable (Boolean, () -> Unit) -> Unit,
    review: (DecisionReview.TripInvite) -> Unit) {
    if (state.route.recipientDeclineConfirmed && state.route.id.isBlank() && state.identity.signedIn) {
        Column(Modifier.fillMaxSize()) {
            JournalToolbar(s(Res.string.profile_invitation_hub), model::back, !state.busy)
            ActionFeedback(s(Res.string.invite_status_declined), s(Res.string.invite_declined_body), caution = false) {
                FloopelButton(s(Res.string.invite_others), model::back,
                    Modifier.fillMaxWidth().testTag("invitation-declined-back"), enabled = !state.busy, inset = false)
            }
        }
        return
    }
    val direct = state.route.extra.takeIf { state.route.id.isBlank() && it.isNotBlank() }
    var selected by rememberSaveable(state.identity.generation, state.route.id, direct) { mutableStateOf(direct) }
    val item = state.recipientInvitations.value?.items?.firstOrNull { it.id == selected }
    val agendaList = rememberLazyListState()
    val mixedList = rememberLazyListState()
    val listState = if (state.route.pendingTripsOnly) agendaList else mixedList
    val canRead = item?.status == "pending" && !state.busy && !state.recipientInvitations.loading &&
        state.recipientInvitations.failure == null && state.route.id.isBlank() && state.identity.signedIn
    // A missing preview is a real outcome. Never show that layout (or its decision buttons)
    // while the permission check and the route request are still running.
    val previewState = key(item, canRead, state.identity.generation) {
        var current by remember { mutableStateOf(ReadState<InvitationRoutePreview>(loading = canRead)) }
        if (item != null && canRead) LaunchedEffect(Unit) {
            val route = model.invitationRoute(item, preferPublic = direct == null)
            if (model.state.value.route != state.route) {
                // The verified public reader is now on the stack. Back must restore the list.
                selected = direct
                return@LaunchedEffect
            }
            current = ReadState(route)
            if (route != null) {
                val expiry = kotlin.time.Instant.parse(item.expiresAt).toEpochMilliseconds()
                kotlinx.coroutines.delay((expiry - Clock.System.now().toEpochMilliseconds()).coerceAtLeast(0))
                current = ReadState()
            }
        }
        current
    }
    val preview = previewState.value
    val opening = selected != null && state.route.id.isBlank() &&
        (state.recipientInvitations.loading || previewState.loading)
    var showRoute by remember(item, preview) { mutableStateOf(false) }
    val composing = state.inviteRecipient != null && state.canInviteTraveler
    val terminal = state.closedSentInvitation()
    // The organizer's direct link after editing a schedule returns to that same Trip.
    val origin = state.stack.getOrNull(state.stack.lastIndex - 1)
    val declinedTrip = state.trip.value?.takeIf { trip ->
        terminal?.status == "declined" && trip.status == TripStatus.ACTIVE &&
            trip.capabilities?.visibility == TripVisibility.PRIVATE &&
            origin?.destination == Destination.TRIP && origin.id == trip.id &&
            origin.tripArrival == TripArrival.SCHEDULE_SAVED
    }
    var history by rememberSaveable(state.identity.generation, state.route.id, terminal?.id, terminal?.status) {
        mutableStateOf(false)
    }
    val revoked = !history && (terminal?.status == "cancelled" || terminal?.status == "revoked")
    val close: () -> Unit = {
        if (!state.busy) when {
            showRoute -> showRoute = false
            selected != null && selected != direct -> selected = null
            else -> model.back()
        }
    }
    backHandler(selected != null || composing, close)
    Column(Modifier.fillMaxSize()) {
        val title = when {
            composing -> Res.string.trip_invite_participant
            declinedTrip != null -> Res.string.invite_status_declined
            revoked -> Res.string.sent_invite_revoked
            terminal?.status == "expired" -> Res.string.sent_invite_expired
            terminal != null -> Res.string.trip_invitation_history
            state.route.id.isNotBlank() -> Res.string.journal_members_invites
            showRoute -> Res.string.invite_route_heading
            opening -> Res.string.journal_invite_title
            item == null && state.route.pendingTripsOnly -> Res.string.market_invitation_title
            item == null -> Res.string.profile_invitation_hub
            item.status == "declined" -> Res.string.invite_status_declined
            item.status == "expired" -> Res.string.invite_status_expired
            item.status == "pending" && preview?.photoUrl == null -> Res.string.trip_start_invites
            else -> Res.string.journal_invite_title
        }
        val recipient = state.profile.value?.firstName?.trim()?.takeIf {
            it.isNotBlank() && !state.profile.loading && state.profile.failure == null &&
                item?.status == "pending" && !showRoute && preview?.photoUrl == null &&
                (preview?.days?.size ?: 0) > 1
        }
        JournalToolbar(if (recipient == null) s(title) else s(Res.string.invite_recipient_heading, recipient), close, !state.busy)
        when {
            declinedTrip != null && terminal != null && !composing -> {
                val dates = tripCatalogDate(declinedTrip.startsOn, declinedTrip.endsOn,
                    travelerMonths())
                val target = terminal.targetLabel.trim().takeIf { it.isNotBlank() && '@' !in it }
                val status = target?.let { s(Res.string.trip_recipient_declined, it) } ?: invitationStatus(terminal.status)
                StatusSummary(declinedTrip.name, listOf(dates, status).filter(String::isNotBlank).joinToString(" · ")) {
                    FloopelButton(s(Res.string.sent_invite_back), close,
                        Modifier.fillMaxWidth().testTag("invitation-declined-trip"), inset = false, enabled = !state.busy)
                }
            }
            terminal != null && !composing -> EndedInvitation(state, terminal, revoked, close,
                showHistory = { history = true }, invite = { model.editInviteRecipient("") })
            state.route.id.isNotBlank() -> OrganizerInvitations(state, model, review)
            opening -> InvitationLoading()
            item == null -> RecipientInvitations(state, model, listState) { selected = it }
            item.status == "declined" || item.status == "expired" -> Box(
                Modifier.fillMaxSize().testTag("trip-invitation-${item.id}")) {
                val dates = tripCatalogDate(item.startsOn, item.endsOn, travelerMonths())
                StatusSummary(item.tripName, listOf(dates, invitationStatus(item.status)).joinToString(" · ")) {
                    FloopelButton(s(Res.string.invite_others), close, Modifier.fillMaxWidth().testTag("invitation-others"),
                        inset = false, enabled = !state.busy)
                }
            }
            else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (preview != null) {
                    InvitationRouteContent(item, preview, showRoute, { showRoute = !showRoute }) {
                        model.invitationDecision(item.id, it, routeShown = showRoute || preview.photoUrl == null)
                    }
                } else {
                    ApplicationRole(s(Res.string.journal_guest_label))
                    RecipientInvitationItem(item, !canRead) { model.invitationDecision(item.id, it) }
                }
                state.recipientInvitations.failure?.let { ErrorPanel(it, model::retryRecipientInvitations) }
            }
        }
    }
}

private fun TravelerState.closedSentInvitation(): TripInvitation? {
    if (!identity.signedIn || route.id.isBlank() || trip.loading || trip.failure != null ||
        invitations.loading || invitations.failure != null) return null
    val owner = trip.value?.takeIf { it.id == route.id && it.role == TripCallerRole.ORGANIZER } ?: return null
    return invitations.value?.singleOrNull()?.takeIf { it.tripId == owner.id && it.status in closedInvitationStatuses }
}

@Composable
private fun EndedInvitation(state: TravelerState, item: TripInvitation, revoked: Boolean,
    close: () -> Unit, showHistory: () -> Unit, invite: () -> Unit) {
    val expired = item.status == "expired"
    val target = item.targetLabel.trim().takeIf(String::isNotBlank)
    val title = if (revoked || expired) target ?: item.tripName else s(Res.string.sent_invite_ended)
    val summary = when {
        revoked -> s(Res.string.sent_invite_access_ended)
        expired -> s(Res.string.sent_invite_not_valid)
        target == null -> invitationStatus(item.status)
        else -> s(Res.string.sent_invite_not_joined, target)
    }
    StatusSummary(title, summary, when {
        revoked -> null
        expired -> s(Res.string.sent_invite_expired_reason)
        else -> s(Res.string.trip_invitation_ended)
    }) {
        if (revoked) FloopelButton(s(Res.string.trip_invitation_history), showHistory,
            Modifier.fillMaxWidth().testTag("invitation-history"), enabled = !state.busy, inset = false)
        if (state.canInviteTraveler) FloopelButton(
            s(if (expired) Res.string.group_invite_again else Res.string.trip_invite_new), invite,
            Modifier.fillMaxWidth().testTag("organizer-invite-open"), secondary = revoked, inset = false,
            enabled = !state.busy && !state.unknownOutcome && !state.tripMutationRecovery.required)
        if (!revoked) FloopelButton(s(Res.string.sent_invite_back), close,
            Modifier.fillMaxWidth().testTag("invitation-back"), secondary = state.canInviteTraveler,
            inset = false, enabled = !state.busy)
    }
}

@Composable
private fun OrganizerInvitations(state: TravelerState, model: TravelerViewModel, review: (DecisionReview.TripInvite) -> Unit) {
    val trip = state.trip.value
    if (state.trip.loading || state.trip.failure != null || trip == null ||
        trip.id != state.route.id || trip.role != TripCallerRole.ORGANIZER) {
        Column(Modifier.padding(20.dp)) {
            when {
                state.trip.failure != null -> ErrorPanel(state.trip.failure, model::refresh)
                state.trip.loading || trip == null -> LoadingTextBlock(1)
                else -> InfoCard(s(Res.string.journal_notice_access))
            }
        }
        return
    }
    val dates = tripCatalogDate(trip.startsOn, trip.endsOn, travelerMonths())
    val canWrite = !state.busy && !state.unknownOutcome && !state.tripMutationRecovery.required
    val recipient = state.inviteRecipient
    if (recipient != null && state.canInviteTraveler) {
        var focused by remember { mutableStateOf(false) }
        val focus = LocalFocusManager.current
        val username = state.inviteUsername?.takeIf { !focused && canWrite }
        val preview = key(username, trip.id, state.identity.generation) {
            produceState<TravelerPublicProfile?>(null) {
                if (username != null) value = model.inviteRecipientProfile()
            }.value
        }
        StatusSummary(trip.name, dates) {
            FloopelInsetField(recipient, model::editInviteRecipient,
                Modifier.fillMaxWidth().heightIn(min = 74.dp).testTag("trip-invite-recipient")
                    .onFocusChanged { focused = it.hasFocus },
                label = s(if (preview != null) Res.string.invite_recipient_username else Res.string.invite_recipient),
                labelStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                enabled = canWrite, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
            if (preview != null && preview.username == username) {
                val handle = "@${preview.username}"
                JournalLink(preview.displayName?.takeIf(String::isNotBlank) ?: handle, "nav_profile",
                    handle.takeUnless { preview.displayName.isNullOrBlank() },
                    modifier = Modifier.testTag("trip-invite-profile"), compact = true) {
                    model.open(TravelerRoute(Destination.PUBLIC_PROFILE, preview.username))
                }
            }
            FloopelButton(s(Res.string.trip_send_invitation), model::invite,
                Modifier.fillMaxWidth().testTag("trip-invite-send"), enabled = canWrite && recipient.isNotBlank(), inset = false)
        }
        return
    }
    val roster = state.members.value?.takeIf { !state.members.loading && state.members.failure == null }
        ?.filter { it.active }.orEmpty()
    val host = roster.firstOrNull { it.role == TripRole.ORGANIZER }?.let {
        tripIdentityLabel(it.displayName, it.username, "")
    }?.takeIf(String::isNotBlank)
    val sent = state.invitations
    val rows = sent.value?.takeIf { sent.failure == null && !sent.loading }?.filter { it.tripId == trip.id }
    val titleStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp,
        lineHeight = 24.sp, letterSpacing = (-0.5).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val manage = { model.open(TravelerRoute(Destination.TRIP, trip.id, "manage")) }
    @Composable
    fun directoryActions() {
        if (state.canInviteTraveler) FloopelButton(s(Res.string.invite),
            { model.editInviteRecipient("") }, Modifier.fillMaxWidth().testTag("organizer-invite-open"), enabled = canWrite, inset = false)
        FloopelButton(s(Res.string.journal_manage_trip), manage, Modifier.fillMaxWidth().testTag("invitation-manage"),
            secondary = true, inset = false, enabled = !state.busy)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val processing = state.processingInvitationTripId == trip.id && rows?.isEmpty() == true
        when {
            sent.failure != null -> ErrorPanel(sent.failure, model::refresh)
            rows == null -> LoadingRows(avatar = true)
            rows.isEmpty() -> {
                val by = host?.let { s(Res.string.trip_host_subtitle, it) }
                StatusHeading(trip.name, listOfNotNull(dates, by).joinToString(" · "))
                StatusMessage(s(if (processing) Res.string.trip_invite_processing else Res.string.trip_no_sent_invitations))
            }
            else -> {
                ApplicationRole(listOfNotNull(host?.trim()?.substringBefore(' '), s(Res.string.journal_org_label)).joinToString(" / "))
                Text(s(Res.string.journal_active_member), style = titleStyle)
                state.members.failure?.let { ErrorPanel(it, model::refresh) }
                if (state.members.loading && roster.isEmpty()) LoadingRows(1, avatar = true)
                roster.forEach { person ->
                    val name = tripIdentityLabel(person.displayName, person.username, s(Res.string.trip_participant))
                    val organizer = person.role == TripRole.ORGANIZER
                    if (organizer) {
                        JournalLinkContent(name, s(Res.string.journal_org_label), !state.busy,
                            Modifier.testTag("invitation-organizer"), manage, compact = true) {
                            if (person.avatarUrl.isNullOrBlank()) JournalIcon("nav_profile", 20.dp, MaterialTheme.colorScheme.primary)
                            else TravelerAvatar(profileInitials(name).uppercase(), 40.dp, person.avatarUrl)
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TravelerAvatar(profileInitials(name).uppercase(), 40.dp, person.avatarUrl)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(name, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                                Body(s(Res.string.trip_participant))
                            }
                        }
                    }
                }
                rows.forEach { invitation ->
                    key(invitation.id) {
                        // Keep the complete identifier when several recipients must be distinguished.
                        val recipient = invitation.targetLabel.trim().let {
                            if (rows.size == 1 && '@' !in it) it.substringBefore(' ') else it
                        }
                        Text(s(Res.string.trip_sent_status, recipient.ifBlank { trip.name }),
                            Modifier.testTag("trip-invitation-${invitation.id}"), style = titleStyle)
                        StatusMessage(invitationStatus(invitation.status))
                        // With multiple recipients keep the decision controls beside their own status.
                        if (rows.size == 1) directoryActions()
                        val revoke = DecisionReview.TripInvite(invitation.id, resend = false)
                        val resend = revoke.copy(resend = true)
                        if (resend.allowed(state)) FloopelButton(s(Res.string.trip_resend_invitation), { review(resend) },
                            Modifier.fillMaxWidth().testTag("trip-resend-${invitation.id}"), secondary = true, inset = false)
                        if (revoke.allowed(state)) FloopelButton(s(Res.string.review_revoke), { review(revoke) },
                            Modifier.fillMaxWidth().testTag("trip-revoke-${invitation.id}"), secondary = true, inset = false)
                    }
                }
            }
        }
        if (rows?.size != 1) directoryActions()
    }
}

private val closedInvitationStatuses = setOf("expired", "cancelled", "revoked", "declined")

@Composable
private fun RecipientInvitations(state: TravelerState, model: TravelerViewModel, listState: androidx.compose.foundation.lazy.LazyListState, select: (String) -> Unit) {
    val page = state.recipientInvitations
    // Keep the list position while Back revalidates access instead of measuring a one-row list.
    if (page.loading) {
        LoadingRows(if (state.route.pendingTripsOnly) 1 else 2, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
        return
    }
    val appendFailure = state.recipientInvitationsAppendFailure.takeIf { page.failure == null }
    val offers = state.recipientOffers.takeIf { !it.loading && it.failure == null }?.value?.items
        ?: state.openTrips.takeIf { state.recipientOffers == ReadState<OpenTripPage>() && !it.loading && it.failure == null }
            ?.value?.items
    val publicById = remember(offers) { offers.orEmpty().associateBy { it.id } }
    if (state.route.pendingTripsOnly) {
        LazyColumn(Modifier.fillMaxSize().testTag("trip-invitation-list"), state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                page.failure != null -> item { ErrorPanel(page.failure, model::retryRecipientInvitations) }
                page.value != null -> {
                    val pending = page.value.pendingTrips()
                    item { TripSectionCount(s(Res.string.quest_group_invitation_pending), pending.size) }
                    items(pending, key = { it.id }) { invitation ->
                        IncomingTripRow(invitation, invitation.publicPreview(publicById), !state.busy, pendingList = true) {
                            select(invitation.id)
                        }
                    }
                }
            }
            item {
                FloopelButton(s(Res.string.all_received_invitations), { model.open(TravelerRoute(Destination.INVITATIONS)) },
                    Modifier.fillMaxWidth().testTag("all-received-invitations"), secondary = true, inset = false, enabled = !state.busy)
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("trip-invitation-list"), state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The inbox owns row order. Optional public artwork can arrive independently.
        page.failure?.let { failure -> item("failure") { ErrorPanel(failure, model::retryRecipientInvitations) } }
        val rows = page.value?.items.orEmpty()
        if (page.value != null && rows.isEmpty()) item("empty") {
            EmptyContent(s(Res.string.journal_no_invites), s(Res.string.journal_no_invites_body))
        }
        // Preserve the cursor order. Missing public metadata is never evidence that a Trip is private.
        val previews = page.value?.pendingTrips().orEmpty().take(2)
        items(previews, key = { it.id }) { invitation ->
            IncomingTripRow(invitation, invitation.publicPreview(publicById), enabled = !state.busy) { select(invitation.id) }
        }
        item("group-invitations") {
            val group = state.groupInboxPreview.takeIf { !it.loading && it.failure == null }?.value?.takeIf { it.total == 1 }
                ?.items?.singleOrNull()?.takeIf { it.status == "pending" && it.id.isNotBlank() && it.profileId.isNotBlank() &&
                    it.profileId == state.profile.value?.profileId && !state.profile.loading && state.profile.failure == null &&
                    state.identity.signedIn }
            val label = group?.questTitle?.takeIf(String::isNotBlank)
            val sender = group?.inviterUsername?.trim()?.removePrefix("@")?.takeIf(String::isNotBlank)
            JournalLink(label ?: s(Res.string.quest_group_invitations), "profile_quest",
                subtitle = if (label == null) null else listOfNotNull(s(Res.string.quest_groups), sender?.let { "@$it" }).joinToString("  ·  "),
                enabled = !state.busy, compact = true, modifier = Modifier.testTag("open-group-invitations")) {
                if (group != null && label != null) model.open(TravelerRoute(Destination.QUEST_GROUP_INVITATION, group.id))
                else model.open(TravelerRoute(Destination.QUEST_GROUP_INVITATIONS))
            }
        }
        item("private-trips") {
            JournalLink(s(Res.string.trip_start_private), "route", s(Res.string.invitation_trips_hint), enabled = !state.busy,
                compact = true, modifier = Modifier.testTag("invitation-trips")) {
                model.open(TravelerRoute(Destination.TRIPS))
            }
        }
        items(rows.filterNot { it in previews }, key = { it.id }) { invitation ->
            IncomingTripRow(invitation, invitation.publicPreview(publicById), enabled = !state.busy) { select(invitation.id) }
        }
        if (appendFailure != null || page.value?.nextCursor != null) item("continuation") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                appendFailure?.let { ErrorPanel(it, model::retryRecipientInvitations) }
                if (page.value?.nextCursor != null && appendFailure == null && !state.busy)
                    NextPage(page.value.nextCursor, page.copy(loading = page.loading || state.recipientInvitationsAppending), model::more) { LoadingRows(1) }
            }
        }
    }
}

@Composable
private fun TripSectionCount(label: String, total: Int) {
    Row(Modifier.fillMaxWidth().semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(
            fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp))
        Text(total.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp))
    }
}

@Composable
private fun TripPhotoRow(
    title: String,
    detail: String,
    photo: String?,
    id: String,
    enabled: Boolean,
    invitation: Boolean = false,
    status: String? = null,
    open: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tag = if (invitation) "trip-invitation-$id" else "owned-trip-$id"
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Surface(onClick = open, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val cover = Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(12.dp))
            var failed by remember(photo) { mutableStateOf(false) }
            if (!photo.isNullOrBlank() && !failed) {
                Media(photo, if (invitation) cover.testTag("invitation-cover-$id") else cover,
                    onImageReady = { failed = !it })
            } else {
                val fallback = if (invitation) cover.testTag("invitation-route-$id") else cover
                Box(fallback.background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                    JournalIcon("profile_route", 24.dp, colors.primary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val metadata = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal, letterSpacing = (-0.14).sp, lineHeightStyle = lines)
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp,
                    lineHeight = if (status == null) 21.sp else 23.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                if (detail.isNotBlank()) Text(detail, color = colors.onSurfaceVariant, style = metadata)
                if (status != null) Text(status, color = colors.onSurfaceVariant, style = metadata)
            }
        }
    }
}

private fun TripInvitation.publicPreview(offers: Map<String, OpenTrip>) =
    offers[tripId]?.takeIf { status == "pending" && tripId.isNotBlank() && it.id == tripId &&
        it.startsOn == startsOn && it.endsOn == endsOn }

private fun TripInvitation.invitingOrganizer(offer: OpenTrip?): OpenTripOrganizer? {
    val user = inviterUsername.trim().removePrefix("@")
    return offer?.organizer?.takeIf { user.isNotBlank() && it.username.removePrefix("@").equals(user, true) }
}

@Composable
private fun IncomingTripRow(
    invitation: TripInvitation,
    offer: OpenTrip?,
    enabled: Boolean,
    pendingList: Boolean = false,
    open: () -> Unit,
) {
    val user = invitation.inviterUsername.trim().removePrefix("@").takeIf(String::isNotBlank)
    val sender = invitation.invitingOrganizer(offer)?.displayName?.trim()?.takeIf(String::isNotBlank)
        ?: user?.let { "@$it" }
    val date = tripCatalogDate(invitation.startsOn, invitation.endsOn,
        travelerMonths())
    val hour = offer?.routePreview?.firstArriveTime?.takeIf(String::isNotBlank)?.let {
        it.take(5).replace(':', '.') + " " + tripZoneAbbreviation(offer.timezone)
    }
    // Only the dedicated pending list already states the status in its heading.
    val status = if (pendingList) null else listOfNotNull(
        offer?.let { s(Res.string.open_trip) }, invitationStatus(invitation.status)
    ).joinToString(" · ")
    val detail = listOfNotNull(sender, date.replace(' ', '\u00A0'), hour).filter(String::isNotBlank).joinToString(" · ")
    TripPhotoRow(invitation.tripName, detail, offer?.banner?.url, invitation.id, enabled,
        invitation = true, status = status, open = open)
}

@Composable
private fun invitationStatus(value: String) = s(when (value) {
    "pending" -> Res.string.quest_group_invitation_pending
    "accepted" -> Res.string.quest_group_invitation_accepted
    "declined" -> Res.string.quest_group_invitation_declined
    "cancelled", "revoked" -> Res.string.quest_group_invitation_cancelled
    "expired" -> Res.string.trip_invite_expired
    else -> Res.string.invitations
})

@Composable
private fun InvitationLoading() {
    LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
        LoadingBlock(Modifier.fillMaxWidth(.65f).height(22.dp), phase)
        Spacer(Modifier.height(8.dp))
        LoadingBlock(Modifier.fillMaxWidth(.45f).height(14.dp), phase)
        Spacer(Modifier.height(16.dp))
        LoadingBlock(Modifier.fillMaxWidth().height(76.dp), phase)
    }
}

@Composable
private fun InvitationRouteContent(
    invitation: TripInvitation, preview: InvitationRoutePreview, expanded: Boolean,
    toggle: () -> Unit, decide: (InvitationDecision) -> Unit,
) {
    val dates = tripCatalogDate(invitation.startsOn, invitation.endsOn, travelerMonths())
    val sender = invitation.inviterUsername.trim().removePrefix("@").takeIf { it.isNotBlank() }?.let { "@$it" }
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val colors = MaterialTheme.colorScheme
    val routeLines = mutableListOf<String>()
    for ((day, names) in preview.days) {
        val prefix = if (expanded || preview.days.size > 1 || day != 1) s(Res.string.day, day) + " · " else ""
        routeLines.add(prefix + names.joinToString(" → "))
    }
    Column(Modifier.fillMaxWidth().testTag("trip-invitation-" + invitation.id),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!expanded && preview.photoUrl != null) {
            ApplicationRole(s(Res.string.journal_guest_label))
            Surface(onClick = toggle, modifier = Modifier.fillMaxWidth().testTag("invitation-open-route")) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Media(preview.photoUrl, Modifier.size(82.dp, 76.dp).clip(FloopelShape.publicationCover))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(invitation.tripName, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp, lineHeight = 23.sp)
                        Body(dates)
                    }
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp), tint = colors.primary)
                }
            }
            val summary = when {
                sender != null && preview.city != null -> s(Res.string.invite_trip_city, sender, preview.city)
                sender != null -> s(Res.string.invite_trip_by, sender)
                else -> invitationStatus(invitation.status)
            }
            Text(summary, style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = lines),
                fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp)
        } else {
            val meta = when {
                expanded -> dates
                preview.days.size > 1 -> listOf(tripCatalogDate(invitation.startsOn, invitation.endsOn,
                    travelerMonths()),
                    tripZoneAbbreviation(preview.zone))
                    .filter(String::isNotBlank).joinToString(" · ")
                else -> listOfNotNull(sender, dates, tripZoneAbbreviation(preview.zone))
                    .filter(String::isNotBlank).joinToString(" · ")
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(invitation.tripName, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lines),
                    fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp)
                Text(meta, style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                    color = colors.onSurfaceVariant, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)
            }
            if (expanded) {
                Text(routeLines.joinToString("\n"), Modifier.testTag("invitation-route-detail"),
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = lines), fontSize = 16.sp, lineHeight = 22.sp)
                FloopelButton(s(Res.string.invite_route_back), toggle,
                    Modifier.fillMaxWidth().testTag("invitation-route-back"), secondary = true, inset = false)
            } else Box(Modifier.fillMaxWidth().testTag("invitation-route-summary")) {
                StatusMessage(routeLines.joinToString("\n"))
            }
        }
        if (!expanded) InvitationActions(true, decide, preview.photoUrl == null && preview.days.size > 1)
    }
}

@Composable
private fun InvitationActions(enabled: Boolean, decide: (InvitationDecision) -> Unit, viewTrip: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FloopelButton(s(if (viewTrip) Res.string.invite_accept_and_view else Res.string.invitation_accept), { decide(InvitationDecision.ACCEPT) },
            Modifier.fillMaxWidth(), enabled = enabled, inset = false)
        FloopelButton(s(Res.string.invitation_decline), { decide(InvitationDecision.DECLINE) },
            Modifier.fillMaxWidth().testTag("invitation-decline"), secondary = true, enabled = enabled, inset = false)
    }
}

@Composable
private fun RecipientInvitationItem(invitation: TripInvitation, busy: Boolean, decide: (InvitationDecision) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("trip-invitation-${invitation.id}"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val months = travelerMonths()
        val who = "@" + invitation.inviterUsername.removePrefix("@")
        val status = invitationStatus(invitation.status)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TravelerAvatar(profileInitials(invitation.inviterUsername).uppercase(), 48.dp, invitation.inviterAvatarUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(invitation.tripName, style = MaterialTheme.typography.titleMedium)
                Body(listOf(who, tripCatalogDate(invitation.startsOn, invitation.endsOn, months))
                    .filter { it.isNotBlank() && it != "@" }.joinToString(" · "))
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        invitation.itinerary?.let { plan ->
            if (!plan.title.trim().equals(invitation.tripName.trim(), ignoreCase = true) && plan.title.isNotBlank())
                Text(plan.title, style = MaterialTheme.typography.titleMedium)
            Body(itinerarySummary(plan.days, plan.stops, places = true))
        }
        if (invitation.status == "pending") InvitationActions(!busy, decide)
    }
}

private fun TripApplicationStatus.label() = when (this) {
    TripApplicationStatus.PENDING -> Res.string.trip_apply_pending
    TripApplicationStatus.APPROVED -> Res.string.trip_apply_approved
    TripApplicationStatus.REJECTED -> Res.string.trip_apply_rejected
    TripApplicationStatus.WITHDRAWN -> Res.string.trip_apply_withdrawn
    else -> Res.string.trip_apply_closed
}
