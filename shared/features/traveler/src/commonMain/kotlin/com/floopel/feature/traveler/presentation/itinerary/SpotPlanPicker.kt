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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Figma 449:12800/12902/13212; Spot context is retained by the route and durable create journal. */
@Composable
internal fun SpotPlanPicker(state: TravelerState, model: TravelerViewModel) {
    val route = state.route
    var day by rememberSaveable(route.id) { mutableIntStateOf(1) }
    LazyColumn(Modifier.fillMaxSize().testTag("spot-plan-picker"), contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { PlanSpotIdentity(state, model) }
        if (route.id.isBlank()) {
            item { Body(s(Res.string.spot_choose_plan_hint)) }
            if (state.itineraries.loading) item { LoadingRows(if (state.itineraries.value == null) 3 else 1) }
            state.itineraries.failure?.let { item { ErrorPanel(it, model::refresh) } }
            items(state.itineraries.value.orEmpty().filter { it.isOwner }, key = { it.id }) { plan ->
                FloopelRadioRow(false, { model.chooseItineraryForSpot(plan) }) {
                    Text(s(Res.string.spot_plan_option, plan.title, plan.days), style = MaterialTheme.typography.bodyLarge)
                }
            }
            item { FloopelButton(s(Res.string.spot_create_plan), model::createPlanForSpot,
                Modifier.fillMaxWidth().testTag("spot-create-plan"), secondary = true, enabled = !state.busy) }
            item { FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy) }
        } else {
            val plan = state.itinerary.value?.takeIf { it.itinerary.id == route.id }
            item { ReadContent(state.itinerary, model::refresh) { Text(it.itinerary.title, style = MaterialTheme.typography.titleLarge) } }
            if (plan != null) {
                val count = maxOf(1, plan.itinerary.days, plan.stops.maxOfOrNull { it.day } ?: 1, plan.dayTitles.keys.maxOrNull() ?: 1)
                val selectedDay = day.coerceIn(1, count)
                if (count == 1) item { Body(s(Res.string.day, 1)) }
                else items(count, key = { "day-$it" }) { index ->
                    val value = index + 1
                    FloopelRadioRow(selectedDay == value, { day = value }, enabled = !state.busy && !state.itinerary.loading && state.itinerary.failure == null) {
                        Text(plan.dayTitles[value]?.takeIf(String::isNotBlank) ?: s(Res.string.day, value), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                item { Body(s(Res.string.spot_append_day_hint, selectedDay)) }
                item { FloopelButton(s(Res.string.spot_add_to_day, selectedDay), { model.addSpot(route.id, route.extra, selectedDay) },
                    Modifier.fillMaxWidth().testTag("spot-confirm-plan"), enabled = !state.busy && plan.itinerary.isOwner && plan.stopsLoaded &&
                        !state.itinerary.loading && state.itinerary.failure == null && state.planSpot.value != null && !state.planSpot.loading && state.planSpot.failure == null) }
                item { FloopelButton(s(Res.string.spot_change_plan), model::back, Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy) }
            }
        }
    }
}

@Composable
internal fun CreatePlanWithSpot(state: TravelerState, model: TravelerViewModel) {
    val pending = state.itineraryDraft.value
    val spot = state.planSpot.value?.takeIf { it.id == state.route.extra }
    val suggested = spot?.let { s(Res.string.spot_plan_default_title, it.title) }.orEmpty()
    var title by rememberSaveable(state.route.extra, suggested, pending) { mutableStateOf(pending?.title ?: suggested) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PlanSpotIdentity(state, model)
        state.itineraryDraft.failure?.let { ErrorPanel(it, model::refresh) }
        FloopelFormTextField(title, { title = it }, Modifier.fillMaxWidth().testTag("spot-new-plan-title"),
            label = { Text(s(Res.string.spot_plan_title)) }, singleLine = true, enabled = !state.busy && pending == null && spot != null)
        Body(s(Res.string.spot_new_plan_day))
        Body(s(Res.string.spot_new_plan_hint))
        FloopelButton(s(Res.string.spot_create_and_add), {
            model.saveItinerary(pending ?: ItineraryDraft(title.trim(), "", initialSpotId = state.route.extra))
        }, Modifier.fillMaxWidth().testTag("spot-create-and-add"), enabled = !state.busy && title.isNotBlank() &&
            spot != null && !state.planSpot.loading && state.planSpot.failure == null && !state.itineraryDraft.loading && state.itineraryDraft.failure == null)
        FloopelButton(s(Res.string.cancel), model::back, Modifier.fillMaxWidth(), secondary = true, enabled = !state.busy)
    }
}

@Composable
private fun PlanSpotIdentity(state: TravelerState, model: TravelerViewModel) {
    ReadContent(state.planSpot, model::refresh) { spot ->
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(spot.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            spot.locationName?.let { Body(it) }
        }
    }
}
