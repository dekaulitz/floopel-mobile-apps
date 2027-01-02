package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.itinerary.visitClockLabel
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun TripForm(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection? = null,
    language: String = "id") {
    key(state.identity.generation, state.route.operationKey) {
        if (state.route.extra == "edit") TripEditor(state, model, selectPhoto)
        else TripCreationForm(state, model, selectPhoto, language)
    }
}

@Composable
private fun TripCreationForm(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection?, language: String) {
    val recovery = state.tripRecovery.value
    val confirmed = recovery?.trip
    val pending = recovery?.draft ?: confirmed?.let {
        TripDraft(it.name, it.startsOn, it.endsOn, it.timezone, it.capabilities?.visibility ?: TripVisibility.UNKNOWN,
            it.capabilities?.registrationOpensAt?.toString(), it.capabilities?.registrationClosesAt?.toString(),
            publicChanges = it.publicInfo.changesFrom())
    }
    if (pending != null) {
        FrozenTrip(state, model, pending, confirmed != null, selectPhoto)
        return
    }
    val source = state.itinerary.value?.takeIf { it.itinerary.id == state.route.id }
    val planner = model.tripPlanner
    val editor = remember(planner, state.route.operationKey) { planner.editor(state.route.operationKey) }
    val fresh = state.route.id.isBlank()
    if (!fresh && (source == null || !source.stopsLoaded || !source.itinerary.isOwner)) {
        if (state.itinerary.loading) TripFormLoading()
        else ReadErrors(state.itinerary.failure ?: ReadFailure(409), modifier = PageErrorInset, retry = model::refresh)
        return
    }
    LaunchedEffect(editor, source?.itinerary?.id) { editor.start(source, state.route.extra == "public", state.tripTimezone) }
    if (editor.start.isEmpty()) {
        TripFormLoading()
        return
    }
    val schedule = editor.schedule
    val first = schedule.first
    val cards = state.stopCards + editor.cards
    var retryZone by remember { mutableIntStateOf(0) }
    var failedZone by remember(first?.spotId) { mutableStateOf(false) }
    val zone = (cards[first?.spotId]?.timezone ?: state.tripTimezone?.takeIf { source?.stops?.firstOrNull()?.spotId == first?.spotId })
        ?.takeIf { runCatching { TimeZone.of(it) }.isSuccess }
    LaunchedEffect(first?.spotId, retryZone, language) {
        failedZone = false
        if (first != null && zone == null) {
            val read = planner.spot(first, language)
            read.value?.let { editor.rememberCards(listOf(it)) }
            failedZone = runCatching { TimeZone.of(read.value?.timezone.orEmpty()) }.isFailure
        }
    }
    LaunchedEffect(schedule.source?.itinerary?.id, language) {
        if (schedule.source?.itinerary?.id != state.route.id) {
            schedule.stops.distinctBy { it.spotId }.filter { it.spotId != first?.spotId && it.spotId !in cards }.forEach { visit ->
                planner.spot(visit, language).value?.let { editor.rememberCards(listOf(it)) }
            }
        }
    }
    LaunchedEffect(editor.start, zone, editor.isPublic, editor.automatic) {
        if (zone != null && editor.isPublic) editor.registration(zone)
    }
    val months = travelerMonths()
    val focus = LocalFocusManager.current
    val enabled = !state.busy && recovery != null && !state.tripRecovery.loading && state.tripRecovery.failure == null &&
        !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
        (fresh || (!state.itinerary.loading && state.itinerary.failure == null && source?.stopsLoaded == true))
    val dateIssue = zone?.let { tripCreationDateIssue(editor.start, editor.end, it, Clock.System.now()) }
    val periodValid = zone != null && validRegistrationWindow(editor.opens, editor.closes) &&
        registrationEndsWithinTrip(editor.closes, editor.end, zone)
    val validName = visibleCharacterCount(editor.name.trim()) in 1..120
    val publicInputs = rememberPublicTripInputs()
    val ready = enabled && validName && zone != null && first != null && schedule.invalidDay < 0 &&
        dateIssue == null && (!editor.isPublic || periodValid && publicInputs.changes.valid)
    var attempted by rememberSaveable { mutableStateOf(false) }
    var previewId by rememberSaveable(state.route.operationKey) { mutableStateOf<String?>(null) }
    fun chooseRoute() {
        previewId = editor.schedule.source?.itinerary?.id
        model.showTripCreationPanel(TripCreationPanel.SOURCE)
    }
    var chooseVisit by rememberSaveable { mutableStateOf<Int?>(null) }
    var shorten by rememberSaveable { mutableStateOf<String?>(null) }
    val free = s(Res.string.travel_free)
    val toPersist = remember(schedule, free) { schedule.copy(days = schedule.days.map { day ->
        if (day.visits.isEmpty() && day.title.isBlank()) day.copy(title = free) else day
    }) }
    val draft = if (editor.isPublic) TripDraft(editor.name.trim(), editor.start, editor.end, zone.orEmpty(),
        TripVisibility.PUBLIC, editor.opens, editor.closes, publicChanges = publicInputs.changes)
    else TripDraft(editor.name.trim(), editor.start, editor.end, zone.orEmpty())

    fun submit(request: TripDraft, sharing: ScheduleSharing = ScheduleSharing()) {
        if (!ready) return
        if (!sharing.enabled && source != null && source.schedule().days == toPersist.days && source.itinerary.id == toPersist.source?.itinerary?.id)
            model.createTrip(request, state.tripFormBanner)
        else model.submitTripPlan(request, state.tripFormBanner, toPersist, sharing)
    }

    var working by remember(editor) { mutableStateOf<RouteEditor?>(null) }
    fun daily(day: Int, append: Boolean = false) {
        if (!enabled) return
        working = editor.editDays(day, append)
        model.showTripCreationPanel(TripCreationPanel.DAYS)
    }
    when (state.tripCreationPanel) {
        TripCreationPanel.SOURCE -> {
            ChooseRoute(planner, editor, cards, previewId, { previewId = it },
                build = { model.showTripCreationPanel(TripCreationPanel.BUILD_ROUTE) },
                library = { model.open(TravelerRoute(Destination.ITINERARIES)) },
                close = { model.showTripCreationPanel(null) })
            return
        }
        TripCreationPanel.BUILD_ROUTE -> {
            BuildRoute(planner, editor, language) { model.showTripCreationPanel(null) }
            return
        }
        TripCreationPanel.DAYS -> {
            val changes = working
            if (changes == null) {
                LaunchedEffect(editor) { model.back() }
            } else DailyTripSchedule(planner, changes, cards, language, zone, enabled) {
                editor.adoptDays(changes)
                model.back()
            }
            return
        }
        TripCreationPanel.REGISTRATION, TripCreationPanel.INVALID_PERIOD -> {
            if (!editor.isPublic || zone == null) {
                ErrorPanel(ReadFailure(), model::back)
                return
            }
            RegistrationSchedule(editor, zone, enabled, state.tripCalendar,
                invalid = state.tripCreationPanel == TripCreationPanel.INVALID_PERIOD,
                choose = model::tripCalendar, close = model::back,
                showError = { model.showTripCreationPanel(TripCreationPanel.INVALID_PERIOD) })
            return
        }
        TripCreationPanel.PUBLIC_PROFILE -> {
            TripPublicProfileScreen(state, model, editor.name.trim(), s(Res.string.trip_kind_schedule_zone,
                tripCatalogDate(editor.start, editor.end, months), tripZoneLabel(zone.orEmpty())))
            return
        }
        TripCreationPanel.REVIEW -> {
            if (state.writeFailure?.tripDescriptionChanged == true) {
                val failure = state.itinerary.failure
                when {
                    failure != null -> ErrorPanel(failure, model::refresh)
                    source == null || state.itinerary.loading -> LoadingRows()
                    else -> {
                        val latest = source.itinerary.description.orEmpty()
                        StatusSummary(s(Res.string.trip_review_change), s(Res.string.trip_source_updated),
                            latest.ifBlank { s(Res.string.trip_description_empty) }) {
                            FloopelButton(s(Res.string.trip_use_latest), {
                                model.reviewLatestTripDescription(source.itinerary.id, latest)
                            }, Modifier.fillMaxWidth().testTag("trip-use-latest"), enabled = enabled, inset = false)
                            FloopelButton(s(Res.string.trip_edit_schedule), model::back,
                                Modifier.fillMaxWidth(), enabled = !state.busy, secondary = true, inset = false)
                        }
                    }
                }
            } else TripPublicReview(state, draft, schedule, cards, ready, model::back, model::inspectTripSpot, ::submit)
            return
        }
        TripCreationPanel.CONFIRM_PRIVATE -> {
            ActionResultContent(
                title = s(Res.string.trip_private_confirm_title),
                body = s(Res.string.trip_private_confirm_body, draft.name, tripCatalogDate(editor.start, editor.end, months),
                    schedule.source?.itinerary?.title ?: draft.name, schedule.days.size, schedule.stops.size),
                artwork = "trip_confirm.svg", primary = s(Res.string.trip_create_heading), onPrimary = { submit(draft) },
                secondary = s(Res.string.back), onSecondary = model::back, enabled = ready, artworkWidth = 192, artworkHeight = 128f)
            return
        }
        else -> Unit
    }

    state.tripCalendar?.let { field ->
        if (field == TripCalendarField.TRAVEL) {
            TripTravelCalendar(editor.start, editor.end, zone.orEmpty(), { model.tripCalendar(null) }, tripName = draft.name) { start, end ->
                val size = dayCount(start, end)
                if (schedule.days.drop(size).any { it.visits.isNotEmpty() || it.title.isNotEmpty() }) shorten = "$start/$end"
                else editor.dates(start, end)
                model.tripCalendar(null)
            }
            return
        } else {
            val opening = field == TripCalendarField.REGISTRATION_OPEN
            RegistrationDateTimePicker(if (opening) editor.opens else editor.closes, zone.orEmpty(), { model.tripCalendar(null) }) { instant ->
                editor.automatic = false
                if (opening) editor.opens = instant else editor.closes = instant
                model.tripCalendar(null)
            }
            return
        }
    }
    chooseVisit?.let { ChooseVisits(planner, editor, it, language) { chooseVisit = null } }
    shorten?.let { range ->
        val firstDate = range.substringBefore('/')
        val lastDate = range.substringAfter('/')
        val count = dayCount(firstDate, lastDate)
        val lost = schedule.days.drop(count).sumOf { it.visits.size }
        TravelSheet(s(Res.string.travel_shorten), { shorten = null }) {
            Body(if (lost > 0) s(Res.string.travel_shorten_loss, lost, count) else s(Res.string.travel_remove_blank, count))
            FloopelButton(s(Res.string.travel_shorten_confirm), {
                editor.dates(firstDate, lastDate)
                shorten = null
            }, Modifier.fillMaxWidth())
            FloopelButton(s(Res.string.cancel), { shorten = null }, Modifier.fillMaxWidth(), secondary = true)
        }
    }

    TravelerFormLayout(modifier = Modifier.testTag("trip-create-form"), contentSpacing = 12.dp,
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp)) {
        ReadErrors(state.tripRecovery.failure, state.itinerary.failure, retry = model::refresh)
        if (state.writeFailureJournal == MutationJournal.ITINERARY && state.writeFailure != null)
            InfoCard(s(Res.string.travel_recover))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TripDateHeading(s(Res.string.travel_route_title))
            TripOptions(enabled, !editor.fresh,
                TripOption(s(Res.string.travel_scratch), "trip_new", "trip-source-new") { editor.choose(null) },
                TripOption(s(Res.string.travel_existing), "trip_library", "trip-source-existing") { chooseRoute() })
            schedule.source?.itinerary?.let { item ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled) { chooseRoute() }.padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Media(item.coverUrl ?: cards[first?.spotId]?.coverUrl, Modifier.size(48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp)
                        Text(itinerarySummary(item.days, item.stops), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                    if (editor.isPublic) {
                        Surface(shape = FloopelShape.publicationCover, border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer)) {
                            Text(s(Res.string.travel_change), Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s(Res.string.travel_change), style = MaterialTheme.typography.labelLarge,
                                fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.225).sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            JournalIcon("trip_row_arrow", 16.dp, MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TripDateHeading(s(Res.string.travel_audience))
            TripOptions(enabled, editor.isPublic,
                TripOption(s(Res.string.trip_kind_private), "trip_private", "trip-kind-private") { editor.visibility(false) },
                TripOption(s(Res.string.trip_kind_public), "trip_public", "trip-kind-public") { editor.visibility(true) })
            Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                Text(s(if (editor.isPublic) Res.string.travel_public_hint else Res.string.travel_private_hint),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-.39).sp)
            }
        }
        TripNameField(editor.name, { editor.name = it }, enabled, attempted && !validName, "trip-create-name")
        TripDateField(editor.start, editor.end, enabled) {
            focus.clearFocus()
            model.tripCalendar(TripCalendarField.TRAVEL)
        }
        if (dateIssue == TripCreationDateIssue.END_IN_PAST)
            Text(s(Res.string.trip_end_date_past), Modifier.testTag("trip-dates-error"), color = MaterialTheme.colorScheme.error)
        TravelDays(schedule, editor.selected, cards, enabled, select = { daily(it) },
            change = editor::change, addDay = { daily(schedule.days.size, append = true) },
            addSpot = { chooseVisit = -1 }, start = editor.start, zone = zone, replace = { chooseVisit = it })
        if (attempted && first == null) Text(s(Res.string.travel_required), color = MaterialTheme.colorScheme.error)
        if (schedule.invalidDay >= 0)
            Text(s(Res.string.travel_clock_error, schedule.invalidDay + 1), color = MaterialTheme.colorScheme.error)
        if (first != null && zone == null) {
            if (failedZone) ActionRow(s(Res.string.trip_timezone_missing), s(Res.string.retry), { retryZone++ })
            else LoadingTextBlock(1)
        }
        if (editor.isPublic) {
            TripRegistrationWindow(editor.opens, editor.closes, editor.end, zone, enabled && zone != null, false,
                toggle = { model.showTripCreationPanel(TripCreationPanel.REGISTRATION) }, choose = model::tripCalendar)
            PublicTripFields(publicInputs, enabled)
        }
        if (selectPhoto != null) TripBannerField(state, model, selectPhoto, enabled)
        Body(s(if (editor.fresh) Res.string.travel_save_route else Res.string.travel_copy_route))
        FloopelButton(s(if (editor.isPublic) Res.string.travel_review else Res.string.travel_private), {
            attempted = true
            focus.clearFocus()
            when {
                schedule.invalidDay >= 0 -> editor.change(schedule, schedule.invalidDay)
                editor.isPublic && zone != null && !periodValid -> model.showTripCreationPanel(TripCreationPanel.REGISTRATION)
                ready -> model.showTripCreationPanel(if (editor.isPublic) TripCreationPanel.REVIEW else TripCreationPanel.CONFIRM_PRIVATE)
            }
        }, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("trip-create-submit"),
            enabled = enabled && (!editor.isPublic || publicInputs.changes.valid))
    }
}

private data class TripOption(val label: String, val icon: String, val tag: String, val click: () -> Unit)

@Composable
private fun TripOptions(enabled: Boolean, second: Boolean, first: TripOption, other: TripOption) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(first, other).forEachIndexed { index, option ->
            val active = (index == 1) == second
            val face = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
            val label = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(FloopelShape.publicationCover).background(face)
                .testTag(option.tag).selectable(selected = active, enabled = enabled, role = Role.RadioButton, onClick = option.click).padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                CompositionLocalProvider(LocalContentColor provides label) {
                    JournalIcon(option.icon, 17.dp, LocalContentColor.current)
                    Text(option.label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
internal fun TripNameField(name: String, change: (String) -> Unit, enabled: Boolean, invalid: Boolean, tag: String) {
    val focus = LocalFocusManager.current
    val label = s(Res.string.travel_name)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TripDateHeading(label)
        FloopelFormTextField(name, { change(it.replace('\n', ' ').replace('\r', ' ')) },
            Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag(tag).semantics { contentDescription = label },
            trailingIcon = { TripEditIcon(if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) },
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
            enabled = enabled, placeholder = { Text(s(Res.string.travel_name_hint), style = MaterialTheme.typography.bodyMedium) },
            isError = invalid || visibleCharacterCount(name) > 120, shape = FloopelShape.publicationCover,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), maxLines = 3,
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
    }
}

@Composable
internal fun TripDateField(start: String, end: String, enabled: Boolean, open: () -> Unit) {
    val count = dayCount(start, end)
    val reversed = end < start && validTripDates(end, start)
    Column(verticalArrangement = Arrangement.spacedBy(if (reversed) 7.dp else 8.dp)) {
        TripDateHeading(s(Res.string.trip_kind_travel_dates))
        Surface(onClick = open, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("trip-date-field"),
            shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            val action = s(Res.string.trip_choose_dates)
            Row(Modifier.heightIn(min = 54.dp).padding(horizontal = 14.dp).semantics { contentDescription = action },
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                JournalIcon("registration_calendar", 20.dp, MaterialTheme.colorScheme.primary)
                val months = travelerMonths()
                val range = when {
                    count > 0 -> tripCatalogDate(start, end, months)
                    reversed -> tripCatalogDate(start, start, months) + "–" + tripCatalogDate(end, end, months)
                    else -> action
                }
                Text(range, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontSize = 16.sp, lineHeight = 22.sp)
                if (count > 0) Surface(shape = FloopelShape.chip, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(dayTotal(count), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp, lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.primary)
                }
                JournalIcon("registration_down", 17.dp, MaterialTheme.colorScheme.primary)
                // Keep the trailing inset after the disclosure arrow when the duration is invalid.
                if (reversed) Spacer(Modifier.width(11.dp))
            }
        }
    }
}

@Composable
internal fun TripRegistrationWindow(opens: String, closes: String, end: String, zone: String?, enabled: Boolean,
    expanded: Boolean, toggle: () -> Unit, choose: (TripCalendarField) -> Unit) {
    val months = travelerMonths()
    val range = zone?.let { tripRegistrationRange(opens, closes, it, months) }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().testTag("trip-registration-change")
            .clickable(enabled = enabled) { toggle() }.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanHeading(s(Res.string.travel_period), Modifier.weight(1f))
                if (enabled) {
                    Text(s(Res.string.travel_change_period), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp).rotate(if (expanded) -90f else 90f))
                }
            }
            Body(when {
                zone == null -> s(Res.string.travel_zone_unset)
                range.isBlank() -> s(Res.string.market_public_period_missing)
                else -> range
            })
        }
        if (expanded && enabled) {
            RegistrationDateField(s(Res.string.trip_registration_start_label), registrationFieldText(opens, zone, months), true) {
                choose(TripCalendarField.REGISTRATION_OPEN)
            }
            RegistrationDateField(s(Res.string.trip_registration_end_label), registrationFieldText(closes, zone, months), true) {
                choose(TripCalendarField.REGISTRATION_CLOSE)
            }
            Body(s(Res.string.trip_kind_registration_rules))
        }
        if (zone != null && range.isNotBlank()) {
            if (!validRegistrationWindow(opens, closes)) InfoCard(s(Res.string.trip_kind_registration_order))
            else if (!registrationEndsWithinTrip(closes, end, zone)) InfoCard(s(Res.string.trip_kind_registration_after_trip))
        }
        HorizontalDivider()
    }
}

@Composable
private fun TripBannerField(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection, enabled: Boolean) {
    val image = state.tripFormBanner
    val focus = LocalFocusManager.current
    if (image != null) {
        TripBannerPreview(image, null)
        Body(s(Res.string.image_selected))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(FloopelIcons.Image, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        PlanAction(s(if (image == null) Res.string.choose_trip_banner else Res.string.trip_change_banner), enabled) {
            focus.clearFocus()
            selectPhoto(model::stageTripBanner)
        }
        if (image != null) PlanAction(s(Res.string.remove_image), enabled) { model.stageTripBanner(null) }
    }
}

@Composable
private fun FrozenTrip(state: TravelerState, model: TravelerViewModel, draft: TripDraft, created: Boolean,
    selectPhoto: TravelerImageSelection?) {
    val months = travelerMonths()
    val enabled = !state.busy && !state.tripRecovery.loading && state.tripRecovery.failure == null
    TravelerFormLayout(modifier = Modifier.testTag("trip-create-form")) {
        InfoCard(s(if (created) Res.string.trip_already_created else Res.string.trip_frozen_draft))
        Text(draft.name, style = MaterialTheme.typography.titleLarge)
        Text(s(when (draft.visibility) {
            TripVisibility.PUBLIC -> Res.string.trip_kind_public_summary
            TripVisibility.PRIVATE -> Res.string.trip_kind_private_summary
            TripVisibility.UNKNOWN -> Res.string.trip_kind_unknown
        }), Modifier.testTag("trip-kind-value"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Body(tripCatalogDate(draft.startsOn, draft.endsOn, months) + " · " + tripZoneLabel(draft.timezone))
        if (draft.visibility == TripVisibility.PUBLIC) Body(tripRegistrationRange(
            draft.registrationOpensAt.orEmpty(), draft.registrationClosesAt.orEmpty(), draft.timezone, months))
        if (draft.visibility == TripVisibility.PUBLIC) PublicInfoReview(draft.publicChanges)
        if (selectPhoto != null) TripBannerField(state, model, selectPhoto, enabled)
        state.tripRecovery.failure?.let { ErrorPanel(it, model::refresh) }
        FloopelButton(s(if (created) Res.string.trip_resume_created else Res.string.trip_create_heading),
            { model.createTrip(draft, state.tripFormBanner) }, Modifier.fillMaxWidth().testTag("trip-create-submit"), enabled = enabled)
    }
}

@Composable
private fun TripPublicReview(state: TravelerState, draft: TripDraft, schedule: TripSchedule, cards: Map<String, CatalogEntry>,
    ready: Boolean, edit: () -> Unit, inspect: (CatalogEntry) -> Unit, submit: (TripDraft, ScheduleSharing) -> Unit) {
    // A refresh may replace the source while the editor retains the same itinerary and local stop edits.
    val source = schedule.source?.itinerary
    val current = state.itinerary.value?.itinerary?.takeIf { it.id == source?.id } ?: source
    val description = current?.description.orEmpty()
    var share by remember(current?.id, description) { mutableStateOf(false) }
    val stale = scheduleChangedIssue in state.writeFailure?.fields.orEmpty()
    var sharing by remember(schedule, stale) { mutableStateOf(ScheduleSharing()) }
    val hasNotes = schedule.stops.any { it.note.isNotBlank() }
    val months = travelerMonths()
    val opens = runCatching { Instant.parse(draft.registrationOpensAt.orEmpty()) }.getOrNull()
    val later = opens != null && opens > LocalTripCalendarClock.current.now()
    val availableHeight = with(androidx.compose.ui.platform.LocalDensity.current) {
        androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp()
    }
    val footerSpace = (availableHeight - 860.dp).coerceIn(0.dp, 40.dp)
    TravelerFormLayout(modifier = Modifier.testTag("trip-public-review"),
        contentSpacing = 14.dp, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        footerPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp + footerSpace), footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.travel_change_trip), edit, Modifier.weight(1f), enabled = !state.busy, secondary = true, inset = false)
            FloopelButton(s(if (later) Res.string.travel_register_later else Res.string.travel_register),
                { submit(draft.copy(approvedDescription = description.takeIf { share }), sharing) },
                Modifier.weight(2.2f).testTag("trip-public-confirm"), enabled = ready, inset = false)
        }
    }) {
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxWidth(), shape = FloopelShape.publicationCover, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().testTag("trip-review-edit")
                    .clickable(enabled = !state.busy, onClickLabel = s(Res.string.travel_change_trip), role = Role.Button, onClick = edit),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Media(current?.coverUrl ?: cards[schedule.first?.spotId]?.coverUrl,
                        Modifier.size(82.dp, 84.dp).clip(FloopelShape.publicationCover))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PlanHeading(draft.name)
                        Body(tripCatalogDate(draft.startsOn, draft.endsOn, months))
                    }
                    TripEditIcon(colors.primary)
                }
                Row(Modifier.heightIn(min = 26.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    JournalIcon("nav_profile", 19.dp, colors.primary)
                    Text(s(Res.string.travel_capacity), style = MaterialTheme.typography.bodyMedium, fontSize = 15.sp, lineHeight = 20.sp)
                }
                val window = tripRegistrationRange(draft.registrationOpensAt.orEmpty(),
                    draft.registrationClosesAt.orEmpty(), draft.timezone, months)
                if (window.isNotBlank()) Row(Modifier.heightIn(min = 46.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(19.dp)) {
                        val radius = size.width * .41f
                        val stroke = 1.5.dp.toPx()
                        drawCircle(colors.primary, radius, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                        drawLine(colors.primary, center, center.copy(y = center.y - radius * .65f), stroke)
                        drawLine(colors.primary, center, center.copy(x = center.x + radius * .48f), stroke)
                    }
                    val range = window.substringBeforeLast(' ') + "\u00a0" + window.substringAfterLast(' ')
                    val summary = if (!later && opens != null) {
                        // The full window was parsed above. Keep both times visible for scheduled openings.
                        val zone = TimeZone.of(draft.timezone)
                        val closes = Instant.parse(draft.registrationClosesAt.orEmpty())
                        val local = closes.toLocalDateTime(zone)
                        val dates = tripCatalogDate(opens.toLocalDateTime(zone).date.toString(), local.date.toString(),
                            travelerMonths())
                        val time = visitTime(local.hour * 60 + local.minute).replace(':', '.') + "\u00a0" +
                            tripZoneAbbreviation(zone, closes)
                        s(Res.string.trip_review_registration_now, dates, time)
                    } else s(Res.string.trip_kind_registration_summary, range)
                    Text(summary, style = MaterialTheme.typography.bodyMedium,
                        fontSize = 15.sp, lineHeight = 20.sp)
                }
            }
        }
        schedule.days.forEachIndexed { index, day ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanHeading(s(Res.string.day, index + 1) + " · " + dayLabel(draft.startsOn, index))
                if (day.visits.isEmpty()) Body(s(Res.string.travel_free))
                day.visits.forEachIndexed { position, visit ->
                    val spot = cards[visit.spotId]?.takeIf { it.id == visit.spotId && it.kind == CatalogKind.SPOT }
                    val link = if (spot != null) Modifier.clickable(enabled = !state.busy, role = Role.Button) { inspect(spot) } else Modifier
                    Row(Modifier.fillMaxWidth().padding(top = if (position == 0) 10.dp else 0.dp).testTag("trip-review-visit-" + visit.id)
                        .clip(FloopelShape.publicationCover).then(link).heightIn(min = 60.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (visit.arriveTime.isNotBlank()) Text(visitClockLabel(visit.arriveTime),
                            Modifier.widthIn(min = 48.dp, max = 94.dp), style = MaterialTheme.typography.labelLarge,
                            color = colors.primary, fontWeight = FontWeight.SemiBold)
                        Media(spot?.coverUrl, Modifier.size(52.dp, 48.dp).clip(FloopelShape.media))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(spot?.title ?: visit.label, style = MaterialTheme.typography.titleMedium,
                                fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                            visit.durationMinutes?.let { Body(s(Res.string.itinerary_duration_minutes, it)) }
                            if (sharing.notes && visit.note.isNotBlank()) Body(visit.note)
                        }
                        if (spot != null) Icon(FloopelIcons.ChevronRight, null, Modifier.size(17.dp), colors.onSurfaceVariant)
                    }
                }
            }
        }
        val publicBody = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
            letterSpacing = (-0.225).sp, color = colors.onSurfaceVariant)
        Column {
            PlanHeading(s(Res.string.travel_public_options))
            Text(s(Res.string.travel_public_consent), Modifier.padding(top = 4.dp, bottom = 2.dp), style = publicBody)
            FloopelCheckboxRow(sharing.timing, s(Res.string.travel_share_timing), { sharing = sharing.copy(timing = it) },
                Modifier.testTag("trip-share-timing"), enabled = ready && !stale, rounded = true)
            FloopelCheckboxRow(sharing.notes, s(Res.string.travel_share_notes), { sharing = sharing.copy(notes = it) },
                Modifier.testTag("trip-share-notes"), enabled = ready && !stale && hasNotes, rounded = true)
            if (!hasNotes) Body(s(Res.string.travel_no_visit_notes))
            if (stale) InfoCard(s(Res.string.travel_schedule_stale))
        }
        if (description.isNotBlank()) {
            HorizontalDivider(color = colors.outlineVariant)
            Column {
                FloopelCheckboxRow(share, s(Res.string.travel_share_description), { share = it },
                    Modifier.testTag("trip-public-approve"), enabled = ready, rounded = true)
                Text(description, Modifier.padding(start = 36.dp).testTag("trip-public-description"), style = publicBody)
            }
        }
        PublicInfoReview(draft.publicChanges)
        Body(s(Res.string.travel_review_visibility), Modifier.testTag("trip-review-visibility"))
    }
}

@Composable
private fun TripFormLoading() {
    LoadingLayout(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { phase ->
        repeat(2) { section ->
            LoadingBlock(Modifier.width(136.dp).height(22.dp), phase)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) { LoadingBlock(Modifier.weight(1f).height(48.dp), phase) }
            }
            Spacer(Modifier.height(12.dp))
            if (section == 0) {
                Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    LoadingBlock(Modifier.size(48.dp), phase)
                    LoadingLines(phase)
                    LoadingBlock(Modifier.width(62.dp).height(14.dp), phase)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        LoadingBlock(Modifier.fillMaxWidth().height(56.dp), phase)
        Spacer(Modifier.height(12.dp))
        LoadingBlock(Modifier.fillMaxWidth().height(56.dp), phase)
    }
}
