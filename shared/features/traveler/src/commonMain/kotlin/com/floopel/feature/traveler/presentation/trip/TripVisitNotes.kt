package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun VisitDetailsSheet(visit: OwnedStop, title: String, zone: String?, close: () -> Unit, save: (OwnedStop) -> Unit) {
    var note by remember(visit) { mutableStateOf(visit.note) }
    var editingNote by remember(visit) { mutableStateOf(false) }
    var minutes by remember(visit) { mutableStateOf(visit.durationMinutes?.toString().orEmpty()) }
    val duration = minutes.toIntOrNull()
    val valid = minutes.isEmpty() || (duration != null && duration > 0) ||
        (visit.durationMinutes == 0 && minutes == "0")
    val heading = s(Res.string.travel_visit_details)
    val colors = MaterialTheme.colorScheme
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val body = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp, lineHeightStyle = lines,
        fontWeight = FontWeight.Normal)
    val labelStyle = body.copy(fontWeight = FontWeight.SemiBold)
    JournalActionSheet(heading, close, footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FloopelButton(s(Res.string.cancel), close, Modifier.weight(1f), secondary = true, inset = false)
            FloopelButton(s(Res.string.save), {
                save(visit.copy(note = note.ifBlank { "" }, durationMinutes = duration))
            }, Modifier.weight(1f).testTag("trip-visit-details-save"), enabled = valid, inset = false)
        }
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = body, color = colors.onSurfaceVariant)
            if (visit.arriveTime.isNotBlank()) {
                Text(visit.arriveTime.replace(':', '.'), Modifier.testTag("trip-visit-time"),
                    style = labelStyle, color = colors.primary)
                zone?.takeIf(String::isNotBlank)?.let {
                    Text(tripZoneAbbreviation(it), style = body, color = colors.onSurfaceVariant)
                }
            }
        }
        val label = s(Res.string.travel_note_label)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = labelStyle)
            FloopelFormTextField(note, { note = it }, Modifier.fillMaxWidth().heightIn(min = 96.dp)
                .onFocusChanged { editingNote = it.hasFocus }.testTag("trip-visit-note").semantics { contentDescription = label },
                placeholder = { Text(s(Res.string.travel_note_hint)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp, lineHeightStyle = lines),
                minLines = 3, shape = FloopelShape.control, contentPadding = PaddingValues(12.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.onSurfaceVariant),
                trailingIcon = if (!editingNote || note.isEmpty()) null else ({
                    IconButton({ note = "" }, Modifier.testTag("trip-visit-note-clear")) {
                        Icon(FloopelIcons.Close, s(Res.string.travel_note_clear), Modifier.size(18.dp))
                    }
                }))
            Text(s(Res.string.travel_note_visibility), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp,
                    letterSpacing = (-0.14).sp, lineHeightStyle = lines, fontWeight = FontWeight.Medium))
        }
        FloopelFormTextField(minutes, { minutes = it },
            Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("trip-visit-duration"),
            insetLabel = s(Res.string.travel_note_duration),
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surface, unfocusedBorderColor = colors.outlineVariant),
            insetLabelStyle = labelStyle, contentPadding = PaddingValues(12.dp),
            singleLine = true, isError = !valid, shape = FloopelShape.control,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (!valid) Text(s(Res.string.travel_invalid_duration), color = colors.error)
    }
}

@Composable
internal fun TripEditIcon(ink: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(17.dp)) {
        val u = size.width / 20f
        val path = Path().apply {
            moveTo(2.5f * u, 17.5f * u)
            lineTo(3.5f * u, 13f * u)
            lineTo(13.5f * u, 3f * u)
            quadraticTo(15.5f * u, 1f * u, 17f * u, 3f * u)
            quadraticTo(19f * u, 4.5f * u, 17f * u, 6.5f * u)
            lineTo(7f * u, 16.5f * u)
            close()
        }
        drawPath(path, ink, style = Stroke(1.5f * u))
        drawLine(ink, Offset(12f * u, 4.5f * u), Offset(15.5f * u, 8f * u), 1.5f * u)
    }
}

@Composable
internal fun VisitNoteAction(stop: OwnedStop, enabled: Boolean, edit: () -> Unit) {
    val ink = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    // Duration is edited in the same sheet and remains available to screen readers.
    val duration = stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(FloopelShape.publicationCover)
        .semantics { if (duration != null) stateDescription = duration }
        .background(MaterialTheme.colorScheme.surfaceContainerLow)
        .clickable(enabled = enabled, role = Role.Button, onClick = edit).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TripEditIcon(ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (stop.note.isNotBlank()) Text(stop.note, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(s(if (stop.note.isBlank()) Res.string.travel_add_note else Res.string.travel_edit_note),
                color = ink, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun fullVisitDate(start: String, offset: Int = 0, months: List<String> = travelerMonths()): String {
    val date = LocalDate.parse(travelDay(start, offset))
    val weekday = stringArrayResource(Res.array.travel_weekdays_long)[date.dayOfWeek.ordinal]
    return "$weekday, ${date.travelerDate(months)}"
}

@Composable
internal fun TripRouteRow(spot: CatalogEntry?, title: String, time: String?, duration: Int?, note: String?,
    zone: String, location: String? = null, publicRoute: Boolean = false, open: (() -> Unit)? = null) {
    val timing = listOfNotNull(time?.takeIf { it.isNotBlank() }?.let { it.replace(':', '.') + " " + tripZoneAbbreviation(zone) },
        duration?.takeIf { it > 0 }?.let { s(Res.string.itinerary_duration_minutes, it) }).joinToString(" · ")
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val click = if (open == null) Modifier else Modifier.clickable(role = Role.Button, onClick = open)
    val small = if (publicRoute) 13.sp else 15.sp
    val line = if (publicRoute) 18.sp else 20.sp
    val image = if (publicRoute) Modifier.size(76.dp).clip(RoundedCornerShape(12.dp))
        else Modifier.size(width = 58.dp, height = 62.dp).clip(FloopelShape.publicationCover)
    Row(Modifier.fillMaxWidth().clip(FloopelShape.publicationCover).then(click).padding(vertical = if (publicRoute) 0.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(if (publicRoute) 14.dp else 12.dp), verticalAlignment = Alignment.Top) {
        Media(spot?.coverUrl, image,
            placeholderIcon = FloopelIcons.NearMe)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (timing.isNotEmpty()) Text(timing, style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = small, lineHeight = line, lineHeightStyle = lines, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp, lineHeightStyle = lines), fontWeight = FontWeight.SemiBold)
            (note?.takeIf { it.isNotBlank() } ?: location)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = small, lineHeight = line,
                    fontWeight = FontWeight.Normal, lineHeightStyle = lines), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (open != null) Box(Modifier.height(60.dp), contentAlignment = Alignment.Center) {
            JournalIcon("settings_arrow", 16.dp, MaterialTheme.colorScheme.primary)
        }
    }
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
        val date = if (day in 1..dayCount(trip.startsOn, trip.endsOn)) fullVisitDate(trip.startsOn, day - 1) else null
        Column(Modifier.fillMaxWidth().testTag("open-trip-day-$day"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (trip.startsOn != trip.endsOn || days.size > 1) Text(listOfNotNull(s(Res.string.day, day), date).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (stops.isEmpty()) Body(s(Res.string.travel_free))
            stops.forEach { stop ->
                TripRouteRow(stop.spot, stop.spot.title, stop.arriveTime, stop.durationMinutes, stop.note, trip.timezone,
                    location = stop.location.name.takeIf { stop.arriveTime.isNullOrBlank() || stop.spot.title.isBlank() },
                    publicRoute = true
                ) { open(stop.spot) }
            }
        }
    }
}
