package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.trip.*
import com.floopel.feature.traveler.resources.*

internal val OwnedItinerary.isFirstVisit: Boolean
    get() = isOwner && !isCurated && visibility == "private" && days == 1 && stops == 1

@Composable
private fun editorLink(model: TravelerViewModel, id: String, enabled: Boolean) =
    Modifier.fillMaxWidth().testTag("plan-full-editor")
        .clickable(enabled, onClickLabel = s(Res.string.plan_open_editor), role = Role.Button) {
            model.open(TravelerRoute(Destination.ITINERARY, id))
        }

@Composable
internal fun FirstVisitScreen(state: TravelerState, model: TravelerViewModel, detail: OwnedItineraryDetail, stop: OwnedStop) {
    val plan = detail.itinerary
    val schedule = remember(detail) { detail.schedule() }
    val enabled = !state.busy
    val free = s(Res.string.travel_free)
    var removing by remember(plan.id, stop.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(plan.title, model::back, enabled)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cards = if (maxWidth <= 365.dp) DraftDayCards.COMPACT else DraftDayCards.REGULAR
            Column(Modifier.verticalScroll(rememberScrollState())
                .padding(horizontal = cards.gutter).padding(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                TravelDays(schedule, 0, state.stopCards, enabled,
                    select = { model.open(TravelerRoute(Destination.ITINERARY, plan.id)) },
                    dayActionLabel = s(Res.string.plan_open_editor),
                    change = { revised, _ -> model.editItineraryDays(detail, revised) },
                    addDay = { model.editItineraryDays(detail, schedule.copy(days = schedule.days + VisitDay(free))) },
                    addSpot = { model.open(TravelerRoute(Destination.ADD_SPOT, plan.id, CatalogKind.SPOT.name, 1)) },
                    editStop = { model.open(TravelerRoute(Destination.STOP_FORM, plan.id, it.id)) },
                    draftCards = cards)

                // Use only loaded public entries that share a known area with the plan.
                val area = plan.locations.singleOrNull()?.takeIf { it.id.isNotBlank() && it.name.isNotBlank() }
                if (area != null) {
                    val suggestion = listOf(state.home.areaSpots, state.home.spots).asSequence()
                        .filter { it.failure == null }.flatMap { it.value.orEmpty().asSequence() }
                        .firstOrNull { it.kind == CatalogKind.SPOT && it.id.isNotBlank() && it.id != stop.spotId &&
                            (it.locationId == area.id || it.locations.any { region -> region.id == area.id }) }
                    if (suggestion != null) {
                        Row(Modifier.fillMaxWidth().testTag("plan-suggestion").clickable(enabled, role = Role.Button) {
                            model.open(TravelerRoute(Destination.PICK_PLAN, plan.id, suggestion.id, 1, slug = suggestion.slug))
                        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Media(suggestion.coverUrl, Modifier.size(82.dp, 76.dp).clip(FloopelShape.media))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(suggestion.title, style = FloopelCatalogTypography.toolbar.copy(letterSpacing = (-.255).sp))
                                Body(s(Res.string.plan_suggestion_area, area.name))
                            }
                            JournalIcon("chevron", 18.dp, MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                FloopelCompactButton(s(Res.string.plan_back_to_map), { model.tab(Destination.EXPLORER) },
                    Modifier.fillMaxWidth(), enabled = enabled, secondary = true)
                FloopelCompactButton(s(Res.string.journal_remove_last_place), { removing = true },
                    Modifier.fillMaxWidth().testTag("first-visit-remove"), enabled = enabled, secondary = true)
            }
        }
    }
    if (removing) ConfirmationSheet({ removing = false }, title = { Text(s(Res.string.remove_spot)) },
        text = { Text(state.stopCards[stop.spotId]?.title ?: stop.label) }, confirmButton = {
            TextButton(afterSheetHide { removing = false; model.removeStop(stop.id) }, enabled = enabled) { Text(s(Res.string.confirm)) }
        }, dismissButton = { TextButton(afterSheetHide { removing = false }) { Text(s(Res.string.cancel)) } })
}

@Composable
internal fun PrivateCopyScreen(state: TravelerState, model: TravelerViewModel, detail: OwnedItineraryDetail, origin: CopyOrigin) {
    val plan = detail.itinerary
    val enabled = !state.busy
    val owner = state.profile.value?.firstName?.takeIf { it.isNotBlank() }
    val subtitle = listOfNotNull(owner?.let { s(Res.string.copy_owner, it) } ?: s(Res.string.private_plan),
        if (origin.curated) s(Res.string.copy_from_floopel) else null).joinToString(" · ")
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.copy_personal), model::back, enabled)
        StatusSummary(plan.title, subtitle, headingModifier = editorLink(model, plan.id, enabled)) {
            detail.stops.forEach { visit ->
                Surface(onClick = { model.open(TravelerRoute(Destination.STOP_FORM, plan.id, visit.id)) },
                    enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("copy-visit-${visit.id}"),
                    shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(state.stopCards[visit.spotId]?.title ?: visit.label, style = itineraryLabel().copy(letterSpacing = 0.sp),
                            color = MaterialTheme.colorScheme.primary)
                        val timing = listOfNotNull(if (plan.days > 1) s(Res.string.day, visit.day) else null,
                            visitClockLabel(visit.arriveTime).takeIf { it.isNotBlank() },
                            visit.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) })
                        Text(timing.joinToString(" · ").ifEmpty { s(Res.string.travel_duration_missing) },
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                                letterSpacing = (-.24).sp, lineHeightStyle = itineraryLines))
                    }
                }
            }
            StatusMessage(s(Res.string.copy_only_changes))
            // The copy and each confirmed visit edit have already been saved by their respective actions.
            FloopelButton(s(Res.string.save_copy), model::back, Modifier.fillMaxWidth().testTag("copy-finish"),
                enabled = enabled, inset = false)
            FloopelButton(s(Res.string.copy_view_source), { model.open(origin.reader()) },
                Modifier.fillMaxWidth().testTag("copy-source"), enabled = enabled, inset = false, secondary = true)
        }
    }
}
