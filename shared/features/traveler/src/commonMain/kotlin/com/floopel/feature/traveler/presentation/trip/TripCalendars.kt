package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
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
        "${registrationDateTime(local, months)} ${tripZoneAbbreviation(zone)}"
    }
}.getOrDefault("")

internal fun tripRegistrationRange(opens: String, closes: String, zone: String, months: List<String>): String = runCatching {
    val timeZone = TimeZone.of(zone)
    val start = Instant.parse(opens).toLocalDateTime(timeZone)
    val end = Instant.parse(closes).toLocalDateTime(timeZone)
    "${start.travelerTimestamp(months)} – ${end.travelerTimestamp(months)} ${tripZoneAbbreviation(zone)}"
}.getOrDefault("")

internal fun tripZoneLabel(zone: String): String {
    val abbreviation = tripZoneAbbreviation(zone)
    return if (abbreviation == zone) zone else "$abbreviation ($zone)"
}

/** Localized Indonesian zones and an unambiguous offset for any other device zone. */
internal fun tripZoneAbbreviation(zone: TimeZone, at: Instant): String {
    val abbreviation = tripZoneAbbreviation(zone.id)
    if (abbreviation != zone.id) return abbreviation
    val offset = zone.offsetAt(at).toString()
    return if (offset == "Z") "UTC" else "UTC$offset"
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

private const val FirstCalendarYear = 1900
internal const val LastCalendarYear = 2100
private const val CalendarMonths = (LastCalendarYear - FirstCalendarYear + 1) * 12

/** Keep date taps provisional until the user applies the range. */
internal val LocalTripCalendarClock = androidx.compose.runtime.staticCompositionLocalOf<Clock> { Clock.System }

@Composable
internal fun TripTravelCalendar(start: String, end: String, timezone: String, close: () -> Unit,
    single: Boolean = false, discovery: Boolean = false, clear: (() -> Unit)? = null,
    tripName: String? = null, selectEnd: Boolean = false,
    confirm: (String, String) -> Unit) {
    val months = travelerMonths()
    val calendarMonths = stringArrayResource(Res.array.calendar_months_long)
    val weekdays = stringArrayResource(Res.array.calendar_weekdays_short)
    val clock = LocalTripCalendarClock.current
    val nowDate = remember(timezone, clock) {
        clock.now().toLocalDateTime(runCatching { TimeZone.of(timezone) }.getOrDefault(TimeZone.UTC)).date
    }
    var first by rememberSaveable { mutableStateOf(start) }
    var last by rememberSaveable { mutableStateOf(end) }
    val fullPage = tripName != null && !single && !discovery
    var invalidEnd by rememberSaveable(start, end) { mutableStateOf<String?>(null) }
    var step by rememberSaveable { mutableIntStateOf(if (selectEnd) 1 else 0) }
    val pastEnd = !discovery && !single && validTripDates(first, last) &&
        tripCreationDateIssue(first, last, timezone, clock.now()) == TripCreationDateIssue.END_IN_PAST
    fun pageFor(date: String): Int {
        val month = runCatching { LocalDate.parse(date) }.getOrDefault(nowDate)
        return ((month.year - FirstCalendarYear) * 12 + month.month.ordinal).coerceIn(0, CalendarMonths - 1)
    }
    val pager = rememberPagerState(initialPage = pageFor(if (selectEnd) end else start), pageCount = { CalendarMonths })
    val scope = rememberCoroutineScope()
    val month = LocalDate(FirstCalendarYear + pager.currentPage / 12, pager.currentPage % 12 + 1, 1)
    val count = dayCount(first, last)
    val confirmation = if (single) s(Res.string.continue_label) else s(Res.string.travel_apply) + if (count > 0) " · " + dayTotal(count) else ""
    val rejected = invalidEnd
    val lineBox = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    if (fullPage && rejected != null) {
        val day = tripCatalogDate(first, first, travelerMonths())
        Column(Modifier.fillMaxSize()) {
            JournalToolbar(s(Res.string.trip_review_dates), close)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!tripName.isNullOrBlank()) {
                    Text(tripName, style = MaterialTheme.typography.titleLarge.copy(lineHeightStyle = lineBox), fontWeight = FontWeight.Bold,
                        fontSize = 20.sp, lineHeight = 24.sp)
                }
                TripDateField(first, rejected, true) { invalidEnd = null }
                TripDateHeading(s(Res.string.trip_end_early))
                Text(s(Res.string.trip_end_early_help, tripCatalogDate(first, first, months)),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lineBox), fontSize = 15.sp, lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FloopelButton(s(Res.string.trip_use_day, day), { confirm(first, first) },
                    Modifier.fillMaxWidth().testTag("trip-use-departure"), inset = false)
            }
        }
        return
    }
    val footer: @Composable () -> Unit = {
        if (clear != null) TextButton(clear, Modifier.fillMaxWidth()) { Text(s(Res.string.discovery_clear_dates)) }
        FloopelButton(confirmation, { confirm(first, last) }, Modifier.fillMaxWidth().testTag(if (discovery) "discovery-date-apply" else "trip-dates-confirm"),
            enabled = count > 0 && !pastEnd, inset = !fullPage)
    }
    val content: @Composable ColumnScope.() -> Unit = {
        if (fullPage) {
            TravelDateRange(first, last) { index ->
                step = index
                scope.launch { pager.scrollToPage(pageFor(if (index == 0) first else last)) }
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        Column(verticalArrangement = Arrangement.spacedBy(if (fullPage) 0.dp else 8.dp)) {
            if (fullPage) {
                // Swipe the month grid or use the heading for keyboard and single-tap navigation.
                var chooseMonth by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box {
                        Box(Modifier.heightIn(min = 48.dp).testTag("trip-calendar-month")
                            .clickable(role = Role.Button) { chooseMonth = true }
                            .padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("${calendarMonths[month.month.ordinal]} ${month.year}", style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        }
                        DropdownMenu(expanded = chooseMonth, onDismissRequest = { chooseMonth = false }) {
                            for (delta in listOf(-1, 1)) {
                                val target = pager.currentPage + delta
                                DropdownMenuItem(text = { Text(s(if (delta < 0) Res.string.travel_previous_month
                                    else Res.string.travel_next_month)) }, enabled = target in 0 until pager.pageCount,
                                    onClick = {
                                        chooseMonth = false
                                        scope.launch { pager.animateScrollToPage(target) }
                                    })
                            }
                        }
                    }
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
                    Icon(FloopelIcons.ChevronRight, s(Res.string.travel_previous_month), Modifier.rotate(180f))
                }
                Text("${calendarMonths[month.month.ordinal]} ${month.year}", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                IconButton({ scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < pager.pageCount - 1) {
                    Icon(FloopelIcons.ChevronRight, s(Res.string.travel_next_month))
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = if (fullPage) 38.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                weekdays.forEach {
                    Text(it, Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = if (fullPage) MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp)
                            else MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val grid = if (fullPage) Modifier.heightIn(max = 300.dp) else Modifier.height(288.dp)
            HorizontalPager(pager, Modifier.fillMaxWidth().then(grid).testTag(if (discovery) "discovery-date-calendar" else "trip-calendar-months"),
                verticalAlignment = Alignment.Top) { page ->
                val startMonth = LocalDate(FirstCalendarYear + page / 12, page % 12 + 1, 1)
                val total = startMonth.daysUntil(startMonth.plus(1, DateTimeUnit.MONTH))
                val weeks = (startMonth.dayOfWeek.ordinal + total + 6) / 7
                Column {
                    repeat(if (fullPage) weeks else 6) { week ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { weekday ->
                                val number = week * 7 + weekday - startMonth.dayOfWeek.ordinal + 1
                                Box(Modifier.weight(1f).height(if (fullPage) 50.dp else 48.dp), contentAlignment = Alignment.Center) {
                                    if (number in 1..total) {
                                        val cell = LocalDate(startMonth.year, startMonth.month, number)
                                        val date = cell.toString()
                                        val edge = date == first || date == last
                                        val between = date > first && date < last
                                        val today = date == nowDate.toString()
                                        val description = cell.travelerDate(months) +
                                            if (today) ", " + s(Res.string.travel_today) else ""
                                        if (between) Spacer(Modifier.fillMaxWidth().height(38.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer))
                                        Surface(onClick = {
                                            if (fullPage && step == 1 && first.isNotBlank() && date < first &&
                                                tripCreationDateIssue(first, first, timezone, clock.now()) == null) {
                                                invalidEnd = date
                                            } else if (single || step != 1 || date < first || first.isBlank()) {
                                                first = date
                                                last = date
                                                step = if (single) 2 else 1
                                            } else { last = date; step = 2 }
                                        }, modifier = Modifier.size(if (fullPage) 42.dp else 38.dp).testTag("trip-date-$date")
                                            .semantics { contentDescription = description; selected = edge || between },
                                            shape = CircleShape,
                                            border = if (today) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                            color = when {
                                                edge -> MaterialTheme.colorScheme.primary
                                                between -> MaterialTheme.colorScheme.primaryContainer
                                                else -> MaterialTheme.colorScheme.surface
                                            }) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(number.toString(),
                                                    color = if (fullPage && !edge && !between && date < nowDate.toString())
                                                        MaterialTheme.colorScheme.onSurface.copy(alpha = .46f)
                                                    else androidx.compose.ui.graphics.Color.Unspecified,
                                                    style = if (fullPage) MaterialTheme.typography.bodyLarge.copy(
                                                    fontSize = if (edge) 15.sp else 16.sp, lineHeight = if (edge) 20.sp else 22.sp,
                                                    letterSpacing = if (edge) (-0.225).sp else (-0.24).sp,
                                                    fontWeight = if (edge) FontWeight.SemiBold else FontWeight.Normal
                                                ) else MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (fullPage) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (pastEnd) Text(s(Res.string.trip_end_date_past), Modifier.testTag("trip-dates-error"), color = MaterialTheme.colorScheme.error)
        else if (fullPage) {
            val text = when {
                first.isBlank() -> s(Res.string.travel_choose_start)
                first == last || last.isBlank() -> s(Res.string.travel_choose_end)
                else -> tripCatalogDate(first, last, months)
            }
            Text(text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lineBox), fontSize = 15.sp, lineHeight = 20.sp)
        } else if (!single) Body(when (step) {
            0 -> s(Res.string.travel_choose_start)
            1 -> s(Res.string.travel_choose_end)
            else -> tripCatalogDate(first, last, months)
        })
    }
    if (fullPage) {
        Column(Modifier.fillMaxSize()) {
            JournalToolbar(s(Res.string.trip_select_date), close)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                content()
                footer()
            }
        }
    } else TravelSheet(s(Res.string.trip_select_date), close, footer, content)
}

@Composable
internal fun TripDateHeading(label: String) {
    Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    ), fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp)
}

@Composable
private fun TravelDateRange(first: String, last: String, select: (Int) -> Unit) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Surface(shape = FloopelShape.publicationCover, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            listOf(first, last).forEachIndexed { index, date ->
                if (index == 1) Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).heightIn(min = 72.dp).clickable(role = Role.Button) { select(index) }
                    .padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                    Text(s(if (index == 0) Res.string.travel_departure else Res.string.travel_arrival),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp, lineHeightStyle = lines))
                    Text(if (date.isBlank()) s(Res.string.trip_select_date) else dayLabel(date, 0),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = (-0.27).sp, lineHeightStyle = lines))
                }
            }
        }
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
