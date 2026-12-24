package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.selected
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelFormTextField
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.domain.model.TripCreationDateIssue
import com.floopel.feature.traveler.domain.model.tripCreationDateIssue
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.*
import kotlin.time.Clock
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringArrayResource

internal fun localRegistrationInstant(date: String, hour: Int, minute: Int, zone: String): String? = runCatching {
    val local = LocalDate.parse(date).atTime(hour, minute)
    val timezone = TimeZone.of(zone)
    val instant = local.toInstant(timezone)
    // A daylight-saving gap must not silently move the requested registration time.
    instant.takeIf { it.toLocalDateTime(timezone) == local }?.toString()
}.getOrNull()

internal fun registrationFieldText(value: String, zone: String?, months: List<String>): String = runCatching {
    if (zone == null) "" else {
        val local = Instant.parse(value).toLocalDateTime(TimeZone.of(zone))
        "${registrationDateTime(local, months, separator = " · ")} ${tripZoneAbbreviation(zone)}"
    }
}.getOrDefault("")

internal fun tripRegistrationRange(opens: String, closes: String, zone: String, months: List<String>): String = runCatching {
    val timeZone = TimeZone.of(zone)
    val start = Instant.parse(opens).toLocalDateTime(timeZone)
    val end = Instant.parse(closes).toLocalDateTime(timeZone)
    val showYear = start.year != end.year
    "${registrationDateTime(start, months, showYear)}–${registrationDateTime(end, months, showYear)} ${tripZoneAbbreviation(zone)}"
}.getOrDefault("")

internal fun tripZoneLabel(zone: String): String {
    val abbreviation = tripZoneAbbreviation(zone)
    return if (abbreviation == zone) zone else "$abbreviation ($zone)"
}

internal fun tripZoneAbbreviation(zone: String): String = when (zone) {
    "Asia/Jakarta", "Asia/Pontianak" -> "WIB"
    "Asia/Makassar" -> "WITA"
    "Asia/Jayapura" -> "WIT"
    else -> zone
}

@Composable
internal fun RegistrationDateField(label: String, value: String, enabled: Boolean, choose: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        FloopelFormTextField(value, {}, Modifier.fillMaxWidth().clearAndSetSemantics {}, label = { Text(label) },
            enabled = enabled, readOnly = true, singleLine = true)
        Box(Modifier.matchParentSize().clickable(enabled = enabled, role = Role.Button, onClick = choose)
            .semantics { contentDescription = listOf(label, value).filter(String::isNotBlank).joinToString(", ") })
    }
}

/** Keep date taps provisional until the user applies the range. */
@Composable
internal fun TripTravelCalendar(start: String, end: String, timezone: String, close: () -> Unit,
    single: Boolean = false, discovery: Boolean = false, clear: (() -> Unit)? = null,
    confirm: (String, String) -> Unit) {
    val months = stringArrayResource(Res.array.calendar_months_long)
    val weekdays = stringArrayResource(Res.array.calendar_weekdays_short)
    val nowDate = remember(timezone) {
        Clock.System.now().toLocalDateTime(runCatching { TimeZone.of(timezone) }.getOrDefault(TimeZone.UTC)).date
    }
    var first by rememberSaveable { mutableStateOf(start) }
    var last by rememberSaveable { mutableStateOf(end) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    val pastEnd = !discovery && !single && validTripDates(first, last) &&
        tripCreationDateIssue(first, last, timezone, Clock.System.now()) == TripCreationDateIssue.END_IN_PAST
    fun pageFor(date: String): Int {
        val month = runCatching { LocalDate.parse(date) }.getOrDefault(nowDate)
        return ((month.year - 1900) * 12 + month.month.ordinal).coerceIn(0, 2411)
    }
    val pager = rememberPagerState(initialPage = pageFor(start), pageCount = { 2412 })
    val scope = rememberCoroutineScope()
    val month = LocalDate(1900 + pager.currentPage / 12, pager.currentPage % 12 + 1, 1)
    val count = dayCount(first, last)
    val confirmation = if (single) s(Res.string.continue_label) else s(Res.string.travel_apply) + if (count > 0) " · " + dayTotal(count) else ""
    TravelSheet(s(Res.string.trip_select_date), close, footer = {
        if (clear != null) TextButton(clear, Modifier.fillMaxWidth()) { Text(s(Res.string.discovery_clear_dates)) }
        FloopelButton(confirmation, { confirm(first, last) }, Modifier.fillMaxWidth().testTag(if (discovery) "discovery-date-apply" else "trip-dates-confirm"),
            enabled = count > 0 && !pastEnd)
    }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (if (single) listOf(first) else listOf(first, last)).forEachIndexed { index, date ->
                Surface(onClick = {
                    step = index
                    scope.launch { pager.scrollToPage(pageFor(date)) }
                }, modifier = Modifier.weight(1f).semantics { selected = step == index },
                    shape = FloopelShape.publicationCover, color = if (step == index) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(10.dp)) {
                        Body(s(if (single) Res.string.trip_select_date else if (index == 0) Res.string.travel_departure else Res.string.travel_arrival))
                        Text(if (date.isEmpty()) s(Res.string.trip_select_date) else dayLabel(date, 0),
                            style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
                Icon(FloopelIcons.ChevronRight, s(Res.string.travel_previous_month), Modifier.rotate(180f))
            }
            Text("${months[month.month.ordinal]} ${month.year}", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < pager.pageCount - 1) {
                Icon(FloopelIcons.ChevronRight, s(Res.string.travel_next_month))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach { Text(it, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(288.dp).testTag(if (discovery) "discovery-date-calendar" else "trip-calendar-months"),
            verticalAlignment = Alignment.Top) { page ->
            val startMonth = LocalDate(1900 + page / 12, page % 12 + 1, 1)
            val total = startMonth.daysUntil(startMonth.plus(1, DateTimeUnit.MONTH))
            Column {
                repeat(6) { week ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { weekday ->
                            val number = week * 7 + weekday - startMonth.dayOfWeek.ordinal + 1
                            Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                                if (number in 1..total) {
                                    val date = LocalDate(startMonth.year, startMonth.month, number).toString()
                                    val edge = date == first || date == last
                                    val between = date > first && date < last
                                    val today = date == nowDate.toString()
                                    val description = "$number ${months[startMonth.month.ordinal]} ${startMonth.year}" +
                                        if (today) ", " + s(Res.string.travel_today) else ""
                                    if (between) Spacer(Modifier.fillMaxWidth().height(38.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer))
                                    Surface(onClick = {
                                        if (single || step != 1 || date < first || first.isBlank()) {
                                            first = date
                                            last = date
                                            step = if (single) 2 else 1
                                        } else { last = date; step = 2 }
                                    }, modifier = Modifier.size(38.dp).testTag("trip-date-$date")
                                        .semantics { contentDescription = description; selected = edge || between },
                                        shape = CircleShape,
                                        border = if (today) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        color = when {
                                            edge -> MaterialTheme.colorScheme.primary
                                            between -> MaterialTheme.colorScheme.primaryContainer
                                            else -> MaterialTheme.colorScheme.surface
                                        }) {
                                        Box(contentAlignment = Alignment.Center) { Text(number.toString(), style = MaterialTheme.typography.labelLarge) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (pastEnd) Text(s(Res.string.trip_end_date_past), Modifier.testTag("trip-dates-error"), color = MaterialTheme.colorScheme.error)
        else if (!single) Body(when (step) {
            0 -> s(Res.string.travel_choose_start)
            1 -> s(Res.string.travel_choose_end)
            else -> tripCatalogDate(first, last, months)
        })
    }
}

/** Registration fields expose local date/time; ISO timestamps remain inside the application contract. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RegistrationDateTimePicker(value: String, timezone: String, close: () -> Unit, confirm: (String) -> Unit) {
    val existing = remember(value, timezone) { runCatching { Instant.parse(value).toLocalDateTime(TimeZone.of(timezone)) }.getOrNull() }
    var date by rememberSaveable(value, timezone) { mutableStateOf(existing?.date?.toString().orEmpty()) }
    val time = rememberTimePickerState(initialHour = existing?.hour ?: 9, initialMinute = existing?.minute ?: 0, is24Hour = true)
    var chooseTime by rememberSaveable(value, timezone) { mutableStateOf(false) }
    if (!chooseTime) {
        TripTravelCalendar(date, date, timezone, close, single = true) { selected, _ ->
            date = selected
            chooseTime = true
        }
    } else {
        val instant = localRegistrationInstant(date, time.hour, time.minute, timezone)
        TravelSheet(s(Res.string.trip_select_time), close, footer = {
            FloopelButton(s(Res.string.trip_use_dates), { instant?.let(confirm) }, Modifier.fillMaxWidth(), enabled = instant != null)
        }) {
            TextButton({ chooseTime = false }) { Text(dayLabel(date, 0) + " · " + timezone) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimeInput(time) }
        }
    }
}
