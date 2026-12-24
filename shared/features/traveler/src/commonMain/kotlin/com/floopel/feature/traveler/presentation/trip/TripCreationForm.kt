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
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import kotlinx.datetime.TimeZone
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
            it.capabilities?.registrationOpensAt?.toString(), it.capabilities?.registrationClosesAt?.toString())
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
        ReadContent(state.itinerary, model::refresh) { ErrorPanel(ReadFailure(409), model::refresh) }
        return
    }
    LaunchedEffect(editor, source?.itinerary?.id) { editor.start(source, state.route.extra == "public", state.tripTimezone) }
    if (editor.start.isEmpty()) return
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
    val months = stringArrayResource(Res.array.calendar_months_short)
    val focus = LocalFocusManager.current
    val enabled = !state.busy && recovery != null && !state.tripRecovery.loading && state.tripRecovery.failure == null &&
        !state.unknownOutcome && !state.tripMutationRecovery.required && !state.itineraryMutationRecovery.required &&
        (fresh || (!state.itinerary.loading && state.itinerary.failure == null && source?.stopsLoaded == true))
    val dateIssue = zone?.let { tripCreationDateIssue(editor.start, editor.end, it, Clock.System.now()) }
    val periodValid = zone != null && validRegistrationWindow(editor.opens, editor.closes) &&
        registrationEndsWithinTrip(editor.closes, editor.end, zone)
    val validName = visibleCharacterCount(editor.name.trim()) in 1..120
    val ready = enabled && validName && zone != null && first != null && schedule.invalidDay < 0 &&
        dateIssue == null && (!editor.isPublic || periodValid)
    var attempted by rememberSaveable { mutableStateOf(false) }
    var chooseRoute by rememberSaveable { mutableStateOf(false) }
    var chooseVisit by rememberSaveable { mutableStateOf<Int?>(null) }
    var shorten by rememberSaveable { mutableStateOf<String?>(null) }
    var showPeriod by rememberSaveable { mutableStateOf(false) }
    val free = s(Res.string.travel_free)
    val toPersist = remember(schedule, free) { schedule.copy(days = schedule.days.map { day ->
        if (day.visits.isEmpty() && day.title.isBlank()) day.copy(title = free) else day
    }) }
    val draft = if (editor.isPublic) TripDraft(editor.name.trim(), editor.start, editor.end, zone.orEmpty(),
        TripVisibility.PUBLIC, editor.opens, editor.closes)
    else TripDraft(editor.name.trim(), editor.start, editor.end, zone.orEmpty())

    fun submit(request: TripDraft, sharing: ScheduleSharing = ScheduleSharing()) {
        if (!ready) return
        if (!sharing.enabled && source != null && source.schedule().days == toPersist.days && source.itinerary.id == toPersist.source?.itinerary?.id)
            model.createTrip(request, state.tripFormBanner)
        else model.submitTripPlan(request, state.tripFormBanner, toPersist, sharing)
    }

    when (state.tripCreationPanel) {
        TripCreationPanel.PUBLIC_PROFILE -> {
            TripPublicProfileScreen(state, model, editor.name.trim(), s(Res.string.trip_kind_schedule_zone,
                tripCatalogDate(editor.start, editor.end, months), tripZoneLabel(zone.orEmpty())))
            return
        }
        TripCreationPanel.REVIEW -> {
            TripPublicReview(state, draft, schedule, cards, ready, model::back, ::submit)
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
            TripTravelCalendar(editor.start, editor.end, zone.orEmpty(), { model.tripCalendar(null) }) { start, end ->
                val size = dayCount(start, end)
                if (schedule.days.drop(size).any { it.visits.isNotEmpty() || it.title.isNotEmpty() }) shorten = "$start/$end"
                else editor.dates(start, end)
                model.tripCalendar(null)
            }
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
    if (chooseRoute) ChooseRoute(planner, editor) { chooseRoute = false }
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

    TravelerFormLayout(modifier = Modifier.testTag("trip-create-form"), contentSpacing = 15.dp,
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp)) {
        state.tripRecovery.failure?.let { ErrorPanel(it, model::refresh) }
        state.itinerary.failure?.let { ErrorPanel(it, model::refresh) }
        if (state.writeFailureJournal == MutationJournal.ITINERARY && state.writeFailure != null)
            InfoCard(s(Res.string.travel_recover))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            PlanHeading(s(Res.string.travel_route_title))
            TripOptions(enabled, !editor.fresh,
                TripOption(s(Res.string.travel_scratch), null, "trip-source-new") { editor.choose(null) },
                TripOption(s(Res.string.travel_existing), FloopelIcons.CollectionsBookmark, "trip-source-existing") { chooseRoute = true })
            schedule.source?.itinerary?.let { item ->
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { chooseRoute = true },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Media(item.coverUrl ?: cards[first?.spotId]?.coverUrl, Modifier.size(46.dp).clip(FloopelShape.media))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        Body(s(Res.string.travel_mine))
                    }
                    Text(s(Res.string.travel_change), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(16.dp))
                }
                HorizontalDivider()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            PlanHeading(s(Res.string.travel_audience))
            TripOptions(enabled, editor.isPublic,
                TripOption(s(Res.string.trip_kind_private), FloopelIcons.Shield, "trip-kind-private") { editor.visibility(false) },
                TripOption(s(Res.string.trip_kind_public), FloopelIcons.Language, "trip-kind-public") { editor.visibility(true) })
            Body(s(if (editor.isPublic) Res.string.travel_public_hint else Res.string.travel_private_hint))
        }
        TripNameField(editor.name, { editor.name = it }, enabled, attempted && !validName, "trip-create-name")
        TripDateField(editor.start, editor.end, enabled) {
            focus.clearFocus()
            model.tripCalendar(TripCalendarField.TRAVEL)
        }
        if (dateIssue == TripCreationDateIssue.END_IN_PAST)
            Text(s(Res.string.trip_end_date_past), Modifier.testTag("trip-dates-error"), color = MaterialTheme.colorScheme.error)
        TravelDays(schedule, editor.selected, cards, enabled, select = { editor.change(schedule, it) },
            change = editor::change, addDay = { editor.change(schedule.resize(schedule.days.size + 1), schedule.days.size) },
            addSpot = { chooseVisit = -1 }, start = editor.start, zone = zone, replace = { chooseVisit = it })
        if (attempted && first == null) Text(s(Res.string.travel_required), color = MaterialTheme.colorScheme.error)
        if (schedule.invalidDay >= 0)
            Text(s(Res.string.travel_clock_error, schedule.invalidDay + 1), color = MaterialTheme.colorScheme.error)
        if (first != null && zone == null) {
            if (failedZone) ActionRow(s(Res.string.trip_timezone_missing), s(Res.string.retry), { retryZone++ })
            else LoadingRows(1)
        }
        if (editor.isPublic) {
            TripRegistrationWindow(editor.opens, editor.closes, editor.end, zone, enabled && zone != null, showPeriod,
                toggle = { showPeriod = !showPeriod }, choose = model::tripCalendar,
                auto = { editor.automatic = true; if (zone != null) editor.registration(zone) })
        }
        if (selectPhoto != null) TripBannerField(state, model, selectPhoto, enabled)
        Body(s(if (editor.fresh) Res.string.travel_save_route else Res.string.travel_copy_route))
        FloopelButton(s(if (editor.isPublic) Res.string.travel_review else Res.string.travel_private), {
            attempted = true
            focus.clearFocus()
            when {
                schedule.invalidDay >= 0 -> editor.change(schedule, schedule.invalidDay)
                editor.isPublic && !periodValid -> showPeriod = true
                ready -> model.showTripCreationPanel(if (editor.isPublic) TripCreationPanel.REVIEW else TripCreationPanel.CONFIRM_PRIVATE)
            }
        }, Modifier.fillMaxWidth().testTag("trip-create-submit"), enabled = enabled)
    }
}

private data class TripOption(val label: String, val icon: ImageVector?, val tag: String, val click: () -> Unit)

@Composable
private fun TripOptions(enabled: Boolean, second: Boolean, first: TripOption, other: TripOption) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(MaterialTheme.colorScheme.surfaceContainerLow,
        FloopelShape.tripCover).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(first, other).forEachIndexed { index, option ->
            val active = (index == 1) == second
            val face = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
            val label = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(FloopelShape.publicationCover).background(face)
                .testTag(option.tag).selectable(selected = active, enabled = enabled, role = Role.RadioButton, onClick = option.click).padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                CompositionLocalProvider(LocalContentColor provides label) {
                    if (option.icon != null) Icon(option.icon, null, Modifier.size(17.dp)) else TravelPlus()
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
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        PlanHeading(label)
        FloopelFormTextField(name, change, Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = label },
            enabled = enabled, placeholder = { Text(s(Res.string.travel_name_hint), style = MaterialTheme.typography.bodyMedium) },
            isError = invalid || visibleCharacterCount(name) > 120, shape = FloopelShape.publicationCover,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), singleLine = true,
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
    }
}

@Composable
internal fun TripDateField(start: String, end: String, enabled: Boolean, open: () -> Unit) {
    val count = dayCount(start, end)
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        PlanHeading(s(Res.string.trip_kind_travel_dates))
        Surface(onClick = open, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("trip-date-field"),
            shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            val action = s(Res.string.trip_choose_dates)
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp).semantics { contentDescription = action },
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(FloopelIcons.CalendarMonth, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(if (count == 0) action else tripCatalogDate(start, end, stringArrayResource(Res.array.calendar_months_short)),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (count > 0) Surface(shape = FloopelShape.chip, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(dayTotal(count), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp).rotate(90f), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun TripRegistrationWindow(opens: String, closes: String, end: String, zone: String?, enabled: Boolean,
    expanded: Boolean, toggle: () -> Unit, choose: (TripCalendarField) -> Unit, auto: (() -> Unit)? = null) {
    val months = stringArrayResource(Res.array.calendar_months_short)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().clickable(enabled = enabled) { toggle() }.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlanHeading(s(Res.string.travel_period), Modifier.weight(1f))
                if (enabled) {
                    Text(s(Res.string.travel_change_period), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp).rotate(if (expanded) -90f else 90f))
                }
            }
            if (zone != null) Body(tripRegistrationRange(opens, closes, zone, months))
            else Body(s(Res.string.travel_zone_unset))
        }
        if (expanded && enabled) {
            RegistrationDateField(s(Res.string.trip_registration_start_label), registrationFieldText(opens, zone, months), true) {
                choose(TripCalendarField.REGISTRATION_OPEN)
            }
            RegistrationDateField(s(Res.string.trip_registration_end_label), registrationFieldText(closes, zone, months), true) {
                choose(TripCalendarField.REGISTRATION_CLOSE)
            }
            if (auto != null) PlanAction(s(Res.string.travel_auto_period), true, onClick = auto)
            Body(s(Res.string.trip_kind_registration_rules))
        }
        if (zone != null && !validRegistrationWindow(opens, closes)) InfoCard(s(Res.string.trip_kind_registration_order))
        else if (zone != null && !registrationEndsWithinTrip(closes, end, zone)) InfoCard(s(Res.string.trip_kind_registration_after_trip))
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
    val months = stringArrayResource(Res.array.calendar_months_short)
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
        if (selectPhoto != null) TripBannerField(state, model, selectPhoto, enabled)
        state.tripRecovery.failure?.let { ErrorPanel(it, model::refresh) }
        FloopelButton(s(if (created) Res.string.trip_resume_created else Res.string.trip_create_heading),
            { model.createTrip(draft, state.tripFormBanner) }, Modifier.fillMaxWidth().testTag("trip-create-submit"), enabled = enabled)
    }
}

@Composable
private fun TripPublicReview(state: TravelerState, draft: TripDraft, schedule: TripSchedule, cards: Map<String, CatalogEntry>,
    ready: Boolean, edit: () -> Unit, submit: (TripDraft, ScheduleSharing) -> Unit) {
    val description = schedule.source?.itinerary?.description.orEmpty()
    val changed = state.writeFailure?.tripDescriptionChanged == true
    var share by remember(description, changed) { mutableStateOf(false) }
    val stale = scheduleChangedIssue in state.writeFailure?.fields.orEmpty()
    var sharing by remember(schedule, stale) { mutableStateOf(ScheduleSharing()) }
    val hasNotes = schedule.stops.any { it.note.isNotBlank() }
    val months = stringArrayResource(Res.array.calendar_months_short)
    val later = runCatching { Instant.parse(draft.registrationOpensAt.orEmpty()) > Clock.System.now() }.getOrDefault(false)
    TravelerFormLayout(modifier = Modifier.testTag("trip-public-review"), footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.travel_change_trip), edit, Modifier.weight(1f), enabled = !state.busy, secondary = true)
            FloopelButton(s(if (later) Res.string.travel_register_later else Res.string.travel_register),
                { submit(draft.copy(approvedDescription = description.takeIf { share }), sharing) },
                Modifier.weight(2f).testTag("trip-public-confirm"), enabled = ready && !(changed && share))
        }
    }) {
        Surface(Modifier.fillMaxWidth(), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Media(schedule.source?.itinerary?.coverUrl ?: cards[schedule.first?.spotId]?.coverUrl,
                        Modifier.size(78.dp).clip(FloopelShape.publicationCover))
                    Column(Modifier.weight(1f)) {
                        PlanHeading(draft.name)
                        Body(tripCatalogDate(draft.startsOn, draft.endsOn, months) + " · " + tripZoneAbbreviation(draft.timezone))
                    }
                }
                Text(s(Res.string.travel_capacity), style = MaterialTheme.typography.bodyMedium)
                Body(s(Res.string.trip_kind_registration_summary, tripRegistrationRange(
                    draft.registrationOpensAt.orEmpty(), draft.registrationClosesAt.orEmpty(), draft.timezone, months)))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            PlanHeading(s(Res.string.travel_public_options))
            Body(s(Res.string.travel_public_consent))
            FloopelCheckboxRow(sharing.timing, s(Res.string.travel_share_timing), { sharing = sharing.copy(timing = it) },
                Modifier.testTag("trip-share-timing"), enabled = ready && !stale)
            FloopelCheckboxRow(sharing.notes, s(Res.string.travel_share_notes), { sharing = sharing.copy(notes = it) },
                Modifier.testTag("trip-share-notes"), enabled = ready && !stale && hasNotes)
            if (!hasNotes) Body(s(Res.string.travel_no_visit_notes))
            if (stale) InfoCard(s(Res.string.travel_schedule_stale))
        }
        schedule.days.forEachIndexed { index, day ->
            PlanHeading(s(Res.string.day, index + 1) + " · " + dayLabel(draft.startsOn, index))
            if (day.visits.isEmpty()) Body(s(Res.string.travel_free))
            day.visits.forEach { visit ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    VisitThumb(cards[visit.spotId])
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(cards[visit.spotId]?.title ?: visit.label, style = MaterialTheme.typography.titleSmall)
                        val timing = listOfNotNull(visit.arriveTime.takeIf { it.isNotBlank() },
                            visit.durationMinutes?.takeIf { it > 0 }?.let { s(Res.string.itinerary_duration_minutes, it) })
                        if (timing.isNotEmpty()) VisitReviewValue(timing.joinToString(" · "), sharing.timing)
                        if (visit.note.isNotBlank()) VisitReviewValue(visit.note, sharing.notes)
                    }
                }
            }
        }
        if (description.isNotBlank()) {
            FloopelCheckboxRow(share, s(Res.string.travel_share_description), { share = it },
                Modifier.testTag("trip-public-approve"), enabled = ready && !changed)
            Text(description, Modifier.testTag("trip-public-description"), style = MaterialTheme.typography.bodyMedium)
        }
        if (changed) InfoCard(s(Res.string.trip_public_description_changed))
        Body(s(Res.string.travel_review_visibility))
    }
}
