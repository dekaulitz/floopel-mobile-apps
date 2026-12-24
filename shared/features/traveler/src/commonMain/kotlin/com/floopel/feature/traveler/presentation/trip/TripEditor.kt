package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import coil3.compose.AsyncImage

/** Type and timezone stay frozen. Only a server-authorized registration window can be changed. */
@Composable
internal fun TripEditor(state: TravelerState, model: TravelerViewModel, selectPhoto: TravelerImageSelection?) {
    val trip = state.trip.value?.takeIf { it.id == state.route.id }
    if (trip == null) { ReadContent(state.trip, model::refresh) {}; return }
    val pending = state.tripRecovery.value?.draft
    val capabilities = trip.capabilities
    var name by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.name ?: trip.name) }
    var start by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.startsOn ?: trip.startsOn) }
    var end by rememberSaveable(trip.id, pending) { mutableStateOf(pending?.endsOn ?: trip.endsOn) }
    val originalOpen = capabilities?.registrationOpensAt?.toString().orEmpty()
    val originalClose = capabilities?.registrationClosesAt?.toString().orEmpty()
    var opens by rememberSaveable(trip.id, originalOpen) { mutableStateOf(originalOpen) }
    var closes by rememberSaveable(trip.id, originalClose) { mutableStateOf(originalClose) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(trip.id) { mutableIntStateOf(0) }
    val enabled = !state.busy && !state.tripMutationRecovery.required && !state.unknownOutcome &&
        !state.trip.loading && state.trip.failure == null && trip.role == TripCallerRole.ORGANIZER && trip.status == TripStatus.ACTIVE
    val edit = enabled && pending == null
    val canEditPeriod = capabilities?.visibility == TripVisibility.PUBLIC && capabilities.canEditRegistration
    val changedPeriod = canEditPeriod && (opens != originalOpen || closes != originalClose)
    val validPeriod = !changedPeriod || validRegistrationWindow(opens, closes) && registrationEndsWithinTrip(closes, end, trip.timezone)
    val dayCount = dayCount(start, end)
    val lastVisit = state.plan.value?.stops?.maxOfOrNull { it.day } ?: 0
    val changed = name.trim() != trip.name || start != trip.startsOn || end != trip.endsOn ||
        state.tripFormBanner != null || pending != null || changedPeriod
    if (state.tripAction != null && (state.tripAction.phase != TripActionPhase.CONFIRM || !state.tripMutationRecovery.required)) {
        TripActionScreen(state, model)
        return
    }
    state.tripCalendar?.let { field ->
        if (field == TripCalendarField.TRAVEL) {
            TripTravelCalendar(start, end, trip.timezone, { model.tripCalendar(null) }) { first, last ->
                start = first
                end = last
                model.tripCalendar(null)
            }
        } else if (canEditPeriod) {
            val opening = field == TripCalendarField.REGISTRATION_OPEN
            RegistrationDateTimePicker(if (opening) opens else closes, trip.timezone, { model.tripCalendar(null) }) { instant ->
                if (opening) opens = instant else closes = instant
                model.tripCalendar(null)
            }
            return
        }
    }
    TravelerFormLayout(contentSpacing = 15.dp, footer = {
        FloopelButton(s(Res.string.save_changes), {
            model.confirmTripEdit(pending ?: TripDraft(name.trim(), start, end, trip.timezone,
                capabilities?.visibility ?: TripVisibility.UNKNOWN,
                registrationOpensAt = opens.takeIf { changedPeriod }, registrationClosesAt = closes.takeIf { changedPeriod }))
        }, Modifier.fillMaxWidth().testTag("trip-edit-save"), enabled = enabled && state.tripRecovery.value != null &&
            !state.tripRecovery.loading && state.tripRecovery.failure == null && changed && (pending != null ||
                visibleCharacterCount(name.trim()) in 1..120 && validTripDates(start, end) && dayCount >= lastVisit && validPeriod))
    }) {
        if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
        TripNameField(name, { name = it }, edit, name.isBlank(), "trip-edit-name")
        TripDateField(start, end, edit) { model.tripCalendar(TripCalendarField.TRAVEL) }
        if (dayCount < lastVisit) Text(s(Res.string.travel_min_days, lastVisit), color = MaterialTheme.colorScheme.error)
        ReadContent(state.plan, model::refresh) { data ->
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
                end, trip.timezone, edit && canEditPeriod, expanded, { expanded = !expanded }, model::tripCalendar)
        }
        PlanHeading(s(Res.string.trip_banner))
        TripBannerPreview(state.tripFormBanner, trip.bannerPhoto?.url)
        ActionRow(s(Res.string.trip_change_banner), s(Res.string.trip_gallery),
            { selectPhoto?.invoke(model::stageTripBanner) }, enabled = enabled && selectPhoto != null)
        if (state.tripFormBanner != null) Body(s(Res.string.image_selected))
        state.tripRecovery.failure?.let { ErrorPanel(it, model::refresh) }
    }
}

internal fun TripWorkingPlan.asSchedule(count: Int): TripSchedule {
    val byDay = stops.groupBy { it.day }
    return TripSchedule(List(maxOf(1, count, byDay.keys.maxOrNull() ?: 0)) { index ->
        VisitDay(visits = byDay[index + 1].orEmpty().sortedBy { it.position })
    })
}

@Composable
internal fun TripBannerPreview(selected: TravelerImage?, fallbackUrl: String?) {
    val preview = remember(selected) { selected?.bytes() }
    val frame = Modifier.fillMaxWidth().height(126.dp).clip(FloopelShape.publicationCover).testTag("trip-banner-preview")
    if (preview == null) Media(fallbackUrl, frame)
    else AsyncImage(preview, s(Res.string.trip_banner), frame, contentScale = ContentScale.Crop)
}
