package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun VisitDetailsSheet(visit: OwnedStop, title: String, close: () -> Unit, save: (OwnedStop) -> Unit) {
    var note by remember(visit) { mutableStateOf(visit.note) }
    var minutes by remember(visit) { mutableStateOf(visit.durationMinutes?.toString().orEmpty()) }
    val duration = minutes.toIntOrNull()
    val valid = minutes.isEmpty() || (duration != null && duration > 0) ||
        (visit.durationMinutes == 0 && minutes == "0")
    TravelSheet(s(Res.string.travel_visit_details), close, footer = {
        FloopelButton(s(Res.string.save), {
            save(visit.copy(note = note.ifBlank { "" }, durationMinutes = duration))
        }, Modifier.fillMaxWidth().testTag("trip-visit-details-save"), enabled = valid)
    }) {
        PlanHeading(title)
        val label = s(Res.string.travel_note_label)
        Text(label, style = MaterialTheme.typography.labelLarge)
        FloopelMultilineField(note, { note = it }, label, Modifier.fillMaxWidth().testTag("trip-visit-note"))
        if (note.isNotEmpty()) TextButton({ note = "" }, Modifier.testTag("trip-visit-note-clear")) {
            Text(s(Res.string.travel_note_clear))
        }
        FloopelFormTextField(minutes, { minutes = it }, Modifier.fillMaxWidth().testTag("trip-visit-duration"),
            label = { Text(s(Res.string.duration)) }, singleLine = true, isError = !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (!valid) Text(s(Res.string.travel_invalid_duration), color = MaterialTheme.colorScheme.error)
        Body(s(Res.string.travel_note_visibility))
    }
}

@Composable
internal fun VisitReviewValue(text: String, shared: Boolean) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
    Text(s(if (shared) Res.string.travel_shared_value else Res.string.travel_members_value),
        style = MaterialTheme.typography.labelSmall,
        color = if (shared) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

/** An unfinished cursor may still contain visits. Only the complete route can confirm an empty day. */
internal fun OpenTripStopPage.routeDays(start: String, end: String): List<Pair<Int, List<OpenTripStop>>> {
    val visits = items.groupBy { it.day }
    val days = if (nextCursor != null) visits.keys.sorted()
        else ((1..dayCount(start, end)).toSet() + visits.keys).sorted()
    return days.map { day -> day to visits[day].orEmpty().sortedBy { it.position } }
}

@Composable
internal fun PublicTripItinerary(trip: OpenTrip, page: OpenTripStopPage, open: (CatalogEntry) -> Unit) {
    val days = remember(trip.startsOn, trip.endsOn, page) { page.routeDays(trip.startsOn, trip.endsOn) }
    days.forEach { (day, stops) ->
        val date = if (day in 1..dayCount(trip.startsOn, trip.endsOn)) dayLabel(trip.startsOn, day - 1) else null
        Column(Modifier.fillMaxWidth().testTag("open-trip-day-$day"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PlanHeading(listOfNotNull(s(Res.string.day, day), date).joinToString(" · "))
            if (stops.isEmpty()) Body(s(Res.string.travel_free))
            stops.forEachIndexed { index, stop ->
                if (index > 0) HorizontalDivider()
                val timing = listOfNotNull(stop.arriveTime?.let { it + " " + tripZoneAbbreviation(trip.timezone) },
                    stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }).joinToString(" · ")
                val details = listOfNotNull(stop.location.name, timing.takeIf { it.isNotEmpty() }, stop.note)
                ActionRow(stop.spot.title, details.joinToString("\n"), { open(stop.spot) },
                    leading = { VisitThumb(stop.spot) })
            }
        }
    }
}
