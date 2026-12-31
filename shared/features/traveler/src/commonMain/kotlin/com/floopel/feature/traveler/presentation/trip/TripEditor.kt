package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.itinerary.VisitPickerField
import com.floopel.feature.traveler.resources.*
import coil3.compose.AsyncImage

/** The date shortcut only edits the working Trip, never the original itinerary. */
internal val TravelerState.privateSchedule: Boolean get() {
    if (route.destination != Destination.TRIP_FORM || route.extra != "edit" || tripRecovery.value?.draft != null) return false
    if (!identity.signedIn || trip.loading || trip.failure != null) return false
    val source = stack.getOrNull(stack.lastIndex - 1) ?: return false
    return source.destination == Destination.TRIP && source.tripArrival == TripArrival.ORGANIZER && source.id == route.id &&
        trip.value?.let { it.id == route.id && it.role == TripCallerRole.ORGANIZER &&
            it.status == TripStatus.ACTIVE && it.capabilities?.visibility == TripVisibility.PRIVATE } == true
}

/** Type and timezone stay frozen. Only a server-authorized registration window can be changed. */
@Composable
internal fun TripEditor(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection?) {
    val trip = state.trip.value?.takeIf { it.id == state.route.id }
    if (trip == null) {
        TravelerFormLayout(contentSpacing = 15.dp) {
            ReadContent(state.trip, model::refresh, loading = { LoadingFormFields(3) }) {}
        }
        return
    }
    val pending = state.tripRecovery.value?.draft
    var editEnd by rememberSaveable(trip.id) { mutableStateOf(false) }
    val capabilities = trip.capabilities
    var name by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.name ?: trip.name) }
    var start by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.startsOn ?: trip.startsOn) }
    var end by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.endsOn ?: trip.endsOn) }
    val originalOpen = capabilities?.registrationOpensAt?.toString().orEmpty()
    val originalClose = capabilities?.registrationClosesAt?.toString().orEmpty()
    var opens by rememberSaveable(trip.id, originalOpen, state.editingRegistration) { mutableStateOf(originalOpen) }
    var closes by rememberSaveable(trip.id, originalClose, state.editingRegistration) { mutableStateOf(originalClose) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(trip.id) { mutableIntStateOf(0) }
    val enabled = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome &&
        !state.trip.loading && state.trip.failure == null && trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE
    val edit = enabled && pending == null
    val publicInputs = key(trip.id) { rememberPublicTripInputs(trip.publicInfo) }
    val publicChanges = if (capabilities?.visibility == TripVisibility.PUBLIC && trip.role == TripCallerRole.ORGANIZER)
        pending?.publicChanges ?: publicInputs.changes else TripPublicChanges()
    val canEditPeriod = capabilities?.visibility == TripVisibility.PUBLIC && capabilities.canEditRegistration
    val changedPeriod = canEditPeriod && (opens != originalOpen || closes != originalClose)
    val validPeriod = !changedPeriod || validRegistrationWindow(opens, closes) && registrationEndsWithinTrip(closes, end, trip.timezone)
    val dayCount = dayCount(start, end)
    val lastVisit = state.plan.value?.stops?.maxOfOrNull { it.day } ?: 0
    val changedDetails = name.trim() != trip.name || start != trip.startsOn || end != trip.endsOn ||
        state.tripFormBanner != null || pending != null || !publicChanges.empty
    val changed = changedDetails || changedPeriod
    if (state.tripAction != null && (state.tripAction.phase != TripActionPhase.CONFIRM || !state.tripMutationRecovery.required)) {
        TripActionScreen(state, model)
        return
    }
    state.tripCalendar?.let { field ->
        if (field == TripCalendarField.TRAVEL) {
            TripTravelCalendar(start, end, trip.timezone, { model.tripCalendar(null) }, tripName = name, selectEnd = editEnd) { first, last ->
                start = first
                end = last
                model.tripCalendar(null)
            }
            return
        } else if (canEditPeriod) {
            val opening = field == TripCalendarField.REGISTRATION_OPEN
            RegistrationDateTimePicker(if (opening) opens else closes, trip.timezone, { model.tripCalendar(null) }) { instant ->
                if (opening) opens = instant else closes = instant
                model.tripCalendar(null)
            }
            return
        }
    }
    if (state.editingRegistration && canEditPeriod && pending == null) {
        val months = travelerMonths()
        StatusSummary(trip.name, s(Res.string.journal_period_upcoming)) {
            VisitPickerField(s(Res.string.journal_period_open), registrationFieldText(opens, trip.timezone, months),
                edit, "trip-period-start", { model.tripCalendar(TripCalendarField.REGISTRATION_OPEN) })
            VisitPickerField(s(Res.string.journal_period_close), registrationFieldText(closes, trip.timezone, months),
                edit, "trip-period-end", { model.tripCalendar(TripCalendarField.REGISTRATION_CLOSE) })
            if (!validPeriod) InfoCard(s(if (!validRegistrationWindow(opens, closes))
                Res.string.trip_kind_registration_order else Res.string.trip_kind_registration_after_trip))
            state.tripRecovery.failure?.let { ErrorPanel(it, model::refresh) }
            FloopelButton(s(Res.string.journal_period_save), {
                model.confirmTripEdit(TripDraft(trip.name, trip.startsOn, trip.endsOn, trip.timezone,
                    TripVisibility.PUBLIC, registrationOpensAt = opens, registrationClosesAt = closes))
            }, Modifier.fillMaxWidth().testTag("trip-period-save"), inset = false,
                enabled = edit && changedPeriod && validPeriod && state.tripRecovery.value != null &&
                    !state.tripRecovery.loading && state.tripRecovery.failure == null)
            FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth().testTag("trip-period-cancel"),
                enabled = !state.busy, secondary = true, inset = false)
        }
        return
    }
    val canSave = enabled && publicChanges.valid && state.tripRecovery.value != null && !state.tripRecovery.loading &&
        state.tripRecovery.failure == null && changed && (pending != null ||
        visibleCharacterCount(name.trim()) in 1..120 && validTripDates(start, end) && dayCount >= lastVisit && validPeriod)
    fun review() = model.confirmTripEdit(pending ?: TripDraft(name.trim(), start, end, trip.timezone,
        capabilities?.visibility ?: TripVisibility.UNKNOWN,
        registrationOpensAt = opens.takeIf { changedPeriod }, registrationClosesAt = closes.takeIf { changedPeriod },
        publicChanges = publicChanges))
    if (state.privateSchedule) {
        val dates = travelerMonths()
        val ready = edit && !state.plan.loading && state.plan.failure == null &&
            state.plan.value?.itineraryId?.let { it.isNotBlank() && it == trip.workingItineraryId } == true
        TravelerFormLayout(contentSpacing = 14.dp, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            TripBannerPreview(state.tripFormBanner, trip.bannerPhoto?.url, height = 162)
            VisitPickerField(s(Res.string.trip_schedule_first), tripCatalogDate(start, start, dates), ready,
                "trip-start-date", { editEnd = false; model.tripCalendar(TripCalendarField.TRAVEL) })
            VisitPickerField(s(Res.string.trip_schedule_last), tripCatalogDate(end, end, dates), ready,
                "trip-end-date", { editEnd = true; model.tripCalendar(TripCalendarField.TRAVEL) })
            if (dayCount < lastVisit) Text(s(Res.string.travel_min_days, lastVisit), color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f)) { PlanHeading(s(Res.string.travel_day_schedule)) }
                Surface(shape = FloopelShape.control, color = MaterialTheme.colorScheme.primaryContainer) {
                    PlanAction(s(Res.string.travel_day_add), ready && dayCount > 0 && end < "$LastCalendarYear-12-31",
                        Modifier.widthIn(max = 132.dp).padding(horizontal = 8.dp).testTag("travel-add-day"), add = true) {
                        end = travelDay(end, 1)
                    }
                }
            }
            FloopelButton(s(Res.string.trip_change_banner), { selectPhoto?.invoke(model::stageTripBanner) },
                Modifier.fillMaxWidth().testTag("trip-schedule-banner"), enabled = ready && selectPhoto != null,
                secondary = true, inset = false)
            if (state.tripFormBanner != null) Body(s(Res.string.image_selected))
            FloopelButton(s(Res.string.trip_window_save), ::review, Modifier.fillMaxWidth().testTag("trip-edit-save"),
                enabled = ready && canSave, inset = false)
            ReadErrors(state.plan.failure, state.tripRecovery.failure, retry = model::refresh)
        }
        return
    }
    TravelerFormLayout(contentSpacing = 15.dp, footer = {
        FloopelButton(s(Res.string.save_changes), ::review, Modifier.fillMaxWidth().testTag("trip-edit-save"), enabled = canSave)
    }) {
        if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
        TripNameField(name, { name = it }, edit, name.isBlank(), "trip-edit-name")
        TripDateField(start, end, edit) { model.tripCalendar(TripCalendarField.TRAVEL) }
        if (dayCount < lastVisit) Text(s(Res.string.travel_min_days, lastVisit), color = MaterialTheme.colorScheme.error)
        ReadContent(state.plan, model::refresh, relatedFailure = state.tripRecovery.failure, loading = { LoadingRows() }) { data ->
            val schedule = remember(data, dayCount) { data.asSchedule(dayCount) }
            TravelDays(schedule, selected, state.stopCards, enabled, select = { selected = it },
                change = { _, _ -> }, addDay = null, addSpot = null, start = start, zone = trip.timezone,
                editStop = { visit ->
                    val spot = state.stopCards[visit.spotId] ?: CatalogEntry(visit.spotId, visit.spotId, visit.label, null, CatalogKind.SPOT, null)
                    model.openEntry(spot)
                })
        }
        if (capabilities?.visibility == TripVisibility.PUBLIC) {
            TripRegistrationWindow(if (canEditPeriod) opens else originalOpen, if (canEditPeriod) closes else originalClose,
                end, trip.timezone, edit && canEditPeriod, expanded, {
                    // Keep a combined edit together when name, dates or cover already have pending changes.
                    if (changed || expanded) expanded = !expanded else model.editRegistration()
                }, model::tripCalendar)
            if (trip.role == TripCallerRole.ORGANIZER) {
                if (pending == null) PublicTripFields(publicInputs, edit) else PublicInfoReview(publicChanges)
            }
        }
        PlanHeading(s(Res.string.trip_banner))
        TripBannerPreview(state.tripFormBanner, trip.bannerPhoto?.url)
        ActionRow(s(Res.string.trip_change_banner), s(Res.string.trip_gallery),
            { selectPhoto?.invoke(model::stageTripBanner) }, enabled = enabled && selectPhoto != null)
        if (state.tripFormBanner != null) Body(s(Res.string.image_selected))
    }
}

internal fun TripWorkingPlan.asSchedule(count: Int): TripSchedule {
    val byDay = stops.groupBy { it.day }
    return TripSchedule(List(maxOf(1, count, byDay.keys.maxOrNull() ?: 0)) { index ->
        VisitDay(visits = byDay[index + 1].orEmpty().sortedBy { it.position })
    })
}

@Composable
internal fun TripBannerPreview(selected: TravelerImage?, fallbackUrl: String?, height: Int = 126) {
    val preview = remember(selected) { selected?.bytes() }
    val frame = Modifier.fillMaxWidth().height(height.dp).clip(FloopelShape.publicationCover).testTag("trip-banner-preview")
    if (preview == null) Media(fallbackUrl, frame)
    else AsyncImage(preview, s(Res.string.trip_banner), frame, contentScale = ContentScale.Crop)
}
