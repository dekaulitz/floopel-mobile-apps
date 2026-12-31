package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.trip.PlanAction
import com.floopel.feature.traveler.presentation.trip.TravelSheet
import com.floopel.feature.traveler.presentation.trip.VisitTimeSheet
import com.floopel.feature.traveler.presentation.trip.PlanAction
import com.floopel.feature.traveler.presentation.trip.PlanHeading
import com.floopel.feature.traveler.presentation.trip.VisitDay
import com.floopel.feature.traveler.presentation.trip.schedule
import com.floopel.feature.traveler.presentation.trip.tripZoneAbbreviation
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.catalog.nearestAreaName
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

internal val itineraryLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
internal fun itineraryLabel() = MaterialTheme.typography.labelMedium.copy(
    fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.195).sp,
    lineHeightStyle = itineraryLines
)

@Composable
internal fun ItineraryInfo(text: String) {
    Surface(Modifier.fillMaxWidth(), shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp,
            lineHeightStyle = itineraryLines
        ), color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Jurnal Jogja 2278:71400, 2278:71402 and 2278:71404; The picker keeps the Spot until the user confirms a day. */
@Composable
internal fun SpotPlanPicker(state: TravelerState, model: TravelerViewModel) {
    val route = state.route
    val session = state.identity.generation
    if (route.choosingSpotDay && route.id.isNotBlank()) {
        ChooseSpotDay(state, model)
        return
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var day by rememberSaveable(session, route.id, route.extra, route.day) { mutableIntStateOf(route.day) }
    var arrival by rememberSaveable(session, route.id, route.extra) { mutableStateOf("") }
    var note by remember(session, route.id, route.extra) { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().testTag("spot-plan-picker"), contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (route.id.isBlank()) {
            item { PlanSpotIdentity(state, model) }
            item { PickerHeading(s(Res.string.choose_plan)) }
            if (state.itineraries.loading && state.itineraries.value == null) item { LoadingRows() }
            state.itineraries.failure?.let { item { ErrorPanel(it, model::refresh) } }
            items(state.itineraries.value.orEmpty().filter { it.isOwner }, key = { it.id }) { plan ->
                ActionRow(plan.title, itinerarySummary(plan.days, plan.stops),
                    onClick = { model.chooseItineraryForSpot(plan) }, enabled = !state.busy, minimumHeight = 66.dp,
                    trailing = { PlanChevron() }, leading = { Surface(shape = FloopelShape.pill, color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            JournalIcon("route", 22.dp, MaterialTheme.colorScheme.primary)
                        }
                    } })
            }
            item { FloopelButton(s(Res.string.journal_create_itinerary), model::createPlanForSpot,
                Modifier.fillMaxWidth().testTag("spot-create-plan"), enabled = !state.busy, inset = false) }
        } else {
            val plan = state.itinerary.value?.takeIf { it.itinerary.id == route.id }
            val spot = state.planSpot.value?.takeIf { it.id == route.extra }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReadErrors(state.planSpot.failure, state.itinerary.failure, retry = model::refresh)
                    ReadValue(state.planSpot, loading = { LoadingTextBlock(1) }) { if (it.id == route.extra) PickerHeading(it.title) }
                    ReadValue(state.itinerary, loading = { LoadingTextRows() }) {
                        if (plan != null) {
                            val draft = if (plan.itinerary.visibility == "private") s(Res.string.journal_plan_draft) else null
                            Text(listOfNotNull(plan.itinerary.title, draft).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (plan != null) {
                val count = maxOf(1, plan.itinerary.days, plan.stops.maxOfOrNull { it.day } ?: 1, plan.dayTitles.keys.maxOrNull() ?: 1)
                val selectedDay = day.coerceIn(1, count)
                val unsaved = state.firstDayRetry?.takeIf { it.itineraryId == route.id && plan.dayTitles[1] != it.value }
                if (unsaved != null) item {
                    InfoCard(s(Res.string.journal_day_unsaved, unsaved.value))
                    FloopelButton(s(Res.string.journal_retry_day), model::retryFirstDayTitle,
                        Modifier.fillMaxWidth().testTag("spot-retry-day"),
                        enabled = !state.busy && !state.itinerary.loading && state.itinerary.failure == null)
                }
                val editable = !state.busy && plan.itinerary.isOwner && plan.stopsLoaded &&
                    !state.itinerary.loading && state.itinerary.failure == null && spot != null &&
                    !state.planSpot.loading && state.planSpot.failure == null
                item { AppendDayField(plan, selectedDay, count, editable) { day = it } }
                item {
                    VisitArrivalField(spot?.title.orEmpty(), arrival, editable, spotZone = spot?.timezone,
                        clearInPicker = true) { arrival = it }
                }
                item {
                    FloopelInsetField(note, { note = it }, Modifier.testTag("spot-add-note"),
                        s(Res.string.journal_private_note), enabled = editable, multiline = true, minLines = 1,
                        labelStyle = itineraryLabel())
                }
                item {
                    FloopelButton(s(Res.string.journal_save_day, selectedDay),
                        {
                            focus.clearFocus()
                            keyboard?.hide()
                            model.addSpot(route.id, route.extra, selectedDay, arrival, note)
                        },
                        Modifier.fillMaxWidth().testTag("spot-confirm-plan"), enabled = editable && unsaved == null, inset = false)
                }
                item { FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(),
                    secondary = true, enabled = !state.busy, inset = false) }
            }
        }
    }
}

@Composable
private fun PickerHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontSize = 20.sp, lineHeight = 24.sp,
        letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold)
}

/** 2278:71404. Only a later confirmation in the visit form adds the selected Spot. */
@Composable
private fun ChooseSpotDay(state: TravelerState, model: TravelerViewModel) {
    val route = state.route
    val free = s(Res.string.travel_free)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.planSpot, model::refresh, loading = { LoadingTextBlock(1) }) {}
        ReadContent(state.itinerary, model::refresh, loading = { LoadingFormFields(2) }) { detail ->
            val plan = detail.itinerary
            if (plan.id != route.id || !plan.isOwner) return@ReadContent
            val schedule = remember(detail) { detail.schedule() }
            val enabled = !state.busy && !state.unknownOutcome && !state.itineraryMutationRecovery.required &&
                !state.itinerary.loading && state.itinerary.failure == null && detail.stopsLoaded &&
                state.planSpot.value?.id == route.extra && state.planSpot.failure == null && !state.planSpot.loading
            val days = schedule.days.size
            val count = s(if (days == 1) Res.string.pick_spot_day_single else Res.string.pick_spot_day_plural, days)
            StatusHeading(plan.title, if (plan.visibility == "private") s(Res.string.pick_spot_day_owner, count) else count)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlanHeading(s(Res.string.travel_day_plan), Modifier.weight(1f))
                Surface(shape = FloopelShape.control, color = MaterialTheme.colorScheme.primaryContainer) {
                    PlanAction(s(Res.string.travel_day_add), enabled,
                        Modifier.widthIn(min = 136.dp).padding(horizontal = 8.dp).testTag("spot-day-new"), add = true) {
                        model.editItineraryDays(detail, schedule.copy(days = schedule.days + VisitDay(free)))
                    }
                }
            }
            schedule.days.forEachIndexed { index, item ->
                ActionRow(s(Res.string.day, index + 1), item.title.takeIf(String::isNotBlank), {
                    model.open(route.copy(day = index + 1, choosingSpotDay = false))
                }, enabled = enabled, minimumHeight = 66.dp, titleStyle = MaterialTheme.typography.titleMedium,
                    trailing = { PlanChevron() }, leading = {
                        Surface(shape = FloopelShape.pill, color = MaterialTheme.colorScheme.primaryContainer) {
                            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                JournalIcon("route", 22.dp, MaterialTheme.colorScheme.primary)
                            }
                        }
                    })
            }
            FloopelButton(s(Res.string.travel_move), {
                model.open(TravelerRoute(Destination.ITINERARY, plan.id, extra = "order-from-picker"))
            }, Modifier.fillMaxWidth().testTag("spot-day-order"), secondary = true, enabled = enabled, inset = false)
        }
    }
}

@Composable
private fun AppendDayField(plan: OwnedItineraryDetail, day: Int, count: Int, enabled: Boolean, select: (Int) -> Unit) {
    var choosing by remember(plan.itinerary.id) { mutableStateOf(false) }
    val label = s(Res.string.journal_append_slot)
    val order = plan.stops.count { it.day == day } + 1
    val value = listOf(s(Res.string.day, day), s(Res.string.stop_order) + " " + order).joinToString(" · ")
    VisitPickerField(label, value, enabled, "spot-add-day", { choosing = true })
    if (choosing) TravelerSheet(label, { choosing = false }) {
        Body(s(Res.string.spot_append_day_hint, day))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(count) { index ->
                val number = index + 1
                FloopelRadioRow(day == number, afterSheetHide { select(number); choosing = false }, enabled = enabled) {
                    Text(listOfNotNull(s(Res.string.day, number), plan.dayTitles[number]?.takeIf(String::isNotBlank))
                        .joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
internal fun visitClockLabel(value: String): String =
    if (androidx.compose.ui.text.intl.Locale.current.language in setOf("id", "in")) value.replace(':', '.') else value

@Composable
internal fun VisitArrivalField(title: String, arrival: String, enabled: Boolean, spotZone: String? = null,
    clearInPicker: Boolean = false, clockInput: Boolean = false, update: (String) -> Unit) {
    var choosing by rememberSaveable(title) { mutableStateOf(false) }
    // Keep the API value in local HH:mm. The Spot supplies the zone, never the device.
    val zone = spotZone?.trim()?.takeIf(String::isNotEmpty)?.let(::tripZoneAbbreviation)
    val label = if (arrival.isBlank()) "--:--" else listOfNotNull(if (clockInput) arrival else visitClockLabel(arrival), zone).joinToString(" ")
    VisitPickerField(s(Res.string.arrival_time), label, enabled, "visit-arrival", { choosing = true }) {
        if (!clearInPicker && arrival.isNotEmpty()) PlanAction(s(Res.string.travel_clear_time), enabled) { update("") }
    }
    if (choosing) VisitTimeSheet(title, arrival, { choosing = false }, showClear = clearInPicker) {
        if (enabled) update(it)
        choosing = false
    }
}

@Composable
internal fun VisitPickerField(label: String, value: String, enabled: Boolean, tag: String, pick: () -> Unit,
    trailing: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = pick, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag(tag),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant), shape = FloopelShape.publicationCover) {
        Row(Modifier.heightIn(min = 74.dp).padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = itineraryLabel(), color = colors.primary)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            trailing()
        }
    }
}

@Composable
internal fun CreatePlanWithSpot(state: TravelerState, model: TravelerViewModel) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val pending = state.itineraryDraft.value
    val spot = state.planSpot.value?.takeIf { it.id == state.route.extra }
    val suggested = spot?.let { s(Res.string.spot_plan_default_title, it.title) }.orEmpty()
    var title by rememberSaveable(state.route.extra, suggested, pending) { mutableStateOf(pending?.title ?: suggested) }
    var description by rememberSaveable(state.route.extra, pending) { mutableStateOf(pending?.description.orEmpty()) }
    var firstDay by rememberSaveable(state.identity.generation, state.route.extra) { mutableStateOf("") }
    val legacy = pending?.initialSpotId != null
    val invalidDay = visibleCharacterCount(firstDay.trim()) > 200
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(state.planSpot, model::refresh, loading = { LoadingTextBlock() }) { selected ->
            Media(selected.coverUrl, Modifier.fillMaxWidth().height(142.dp).clip(FloopelShape.card), selected.title)
        }
        state.itineraryDraft.failure?.let { ErrorPanel(it, model::refresh) }
        val editable = !state.busy && pending == null && spot != null
        ItineraryField(s(Res.string.itinerary_title), title, { title = it }, editable, Modifier.testTag("spot-new-plan-title"))
        ItineraryField(s(Res.string.description), description, { description = it }, editable, Modifier.testTag("spot-new-plan-description"), multiline = true)
        if (!legacy) {
            ItineraryField(s(Res.string.journal_first_day), firstDay, { firstDay = it }, !state.busy,
                Modifier.testTag("spot-first-day"), invalid = invalidDay)
            if (invalidDay) Text(s(Res.string.journal_day_limit), color = MaterialTheme.colorScheme.error)
        }
        ItineraryInfo(s(Res.string.journal_private_only))
        if (pending != null) InfoCard(s(Res.string.trip_frozen_draft))
        FloopelButton(s(if (legacy) Res.string.spot_create_and_add else Res.string.journal_choose_day), {
            focus.clearFocus()
            keyboard?.hide()
            if (pending?.initialSpotId != null) model.saveItinerary(pending)
            else model.createForDayPicker(pending ?: ItineraryDraft(title.trim(), description.trim()), firstDay)
        }, Modifier.fillMaxWidth().testTag("spot-create-and-add"), inset = false,
            enabled = !state.busy && title.isNotBlank() && !invalidDay && (!legacy || pending?.initialSpotId == spot?.id) &&
                spot != null && !state.planSpot.loading && state.planSpot.failure == null && !state.itineraryDraft.loading && state.itineraryDraft.failure == null)
    }
}

@Composable
private fun PlanChevron() {
    Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun PlanSpotIdentity(state: TravelerState, model: TravelerViewModel) {
    ReadContent(state.planSpot, model::refresh, loading = { LoadingFormFields(2) }) { spot ->
        val caption = listOfNotNull(spot.nearestAreaName(), spot.visitMinutes?.let { s(Res.string.home_time, it) })
            .joinToString("  ·  ")
        ActionRow(spot.title, caption, onClick = model::back,
            leading = { Media(spot.coverUrl, Modifier.size(82.dp, 76.dp).clip(FloopelShape.media)) },
            titleStyle = FloopelCatalogTypography.toolbar, verticalPadding = 0.dp, trailing = { PlanChevron() })
    }
}

@Composable
internal fun ItineraryField(label: String, value: String, change: (String) -> Unit, enabled: Boolean,
    modifier: Modifier = Modifier, multiline: Boolean = false, invalid: Boolean = false) {
    FloopelInsetField(value, change, modifier, label, enabled = enabled, isError = invalid, multiline = multiline,
        labelStyle = itineraryLabel())
}
