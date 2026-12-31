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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.unit.sp
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.itinerary.visitClockLabel
import kotlinx.coroutines.delay

@Composable
internal fun TravelSheet(title: String, close: () -> Unit, footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    TravelerSheet(title, close) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        footer?.invoke()
    }
}

@Composable
internal fun VisitClock(time: String, name: String, enabled: Boolean, alignToPhoto: Boolean = false, choose: () -> Unit) {
    val label = s(Res.string.travel_clock_label, name)
    val colors = MaterialTheme.colorScheme
    Box(Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }
        .clickable(enabled = enabled, role = Role.Button, onClick = choose),
        contentAlignment = if (alignToPhoto) Alignment.TopCenter else Alignment.Center) {
        val narrow = with(androidx.compose.ui.platform.LocalDensity.current) {
            androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.toDp() < 370.dp
        }
        Row(Modifier.widthIn(min = if (narrow && alignToPhoto) 96.dp else 112.dp).heightIn(min = 42.dp)
            .background(colors.surfaceContainerLow, FloopelShape.publicationCover)
            .border(1.dp, colors.outlineVariant, FloopelShape.publicationCover).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(visitClockLabel(time).ifEmpty { s(Res.string.travel_not_timed) },
                style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, lineHeight = 24.sp,
                fontWeight = FontWeight.Bold)
            JournalIcon("visit_time", 18.dp, colors.primary)
        }
    }
}

@Composable
internal fun VisitTimeSheet(visit: OwnedStop, close: () -> Unit, choose: (String) -> Unit) =
    VisitTimeSheet(visit.label, visit.arriveTime, close, choose = choose)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VisitTimeSheet(label: String, arrival: String, close: () -> Unit, showClear: Boolean = false, choose: (String) -> Unit) {
    val initial = timeMinutes(arrival) ?: 540
    val time = rememberTimePickerState(initialHour = initial / 60, initialMinute = initial % 60, is24Hour = true)
    TravelSheet(s(Res.string.travel_clock), close) {
        PlanHeading(label)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimeInput(time) }
        FloopelButton(s(Res.string.save), { choose(visitTime(time.hour * 60 + time.minute)) },
            Modifier.fillMaxWidth().testTag("travel-time-save"))
        if (showClear && arrival.isNotBlank()) FloopelButton(s(Res.string.travel_clear_time), { choose("") },
            Modifier.fillMaxWidth().testTag("travel-time-clear"), secondary = true)
    }
}

@Composable
internal fun RemoveDaySheet(schedule: TripSchedule, day: Int, start: String, cards: Map<String, CatalogEntry>,
    close: () -> Unit, apply: (TripSchedule, Int) -> Unit) {
    val current = schedule.days[day].visits
    var transfer by remember(schedule, day) { mutableStateOf(current) }
    val choices = schedule.days.indices.filter { it != day }
    val allowed = choices.filter { index -> schedule.days[index].visits.none { spot -> current.any { it.spotId == spot.spotId } } }
    var target by remember(schedule, day) {
        mutableStateOf(if (current.isEmpty()) -1 else allowed.firstOrNull { it > day } ?: allowed.firstOrNull())
    }
    var clock by remember { mutableStateOf<Int?>(null) }
    val move = target?.takeIf { it >= 0 }
    val changed = if (target == null) null else schedule.withoutDay(day, move, transfer)
    val label = when {
        move != null -> s(Res.string.travel_day_keep)
        current.isEmpty() -> s(Res.string.travel_day_remove, day + 1)
        else -> s(Res.string.travel_day_drop, current.size)
    }
    TravelSheet(s(Res.string.travel_day_delete, day + 1), close, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.cancel), close, Modifier.weight(1f), secondary = true)
            FloopelButton(label, {
                if (changed != null) apply(changed, if (move == null) minOf(day, changed.days.lastIndex) else if (move > day) move - 1 else move)
            }, Modifier.weight(2f).testTag("travel-remove-confirm"), enabled = changed != null,
                colors = if (move == null) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError) else null)
        }
    }) {
        if (day < schedule.days.lastIndex) Body(s(Res.string.travel_day_shift))
        val count = schedule.days.lastIndex
        val caption = if (start.isBlank()) schedule.source?.itinerary?.title.orEmpty() else
            tripCatalogDate(start, travelDay(start, count - 1), travelerMonths())
        InfoCard("$caption · " + dayTotal(count))
        transfer.forEachIndexed { i, visit ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VisitThumb(cards[visit.spotId])
                Text(cards[visit.spotId]?.title ?: visit.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (move != null) VisitClock(visit.arriveTime, visit.label, true) { clock = i }
                else Body(visit.arriveTime)
            }
        }
        if (move != null && changed == null) Text(s(Res.string.travel_day_overlap), color = MaterialTheme.colorScheme.error)
        if (current.isNotEmpty()) {
            choices.forEach { index ->
                FloopelRadioRow(target == index, { target = index }, enabled = index in allowed) {
                    Column {
                        Text(s(Res.string.travel_day_move, index + 1))
                        if (index !in allowed) Body(s(Res.string.travel_day_already))
                        else if (start.isNotBlank()) Body(dayLabel(start, if (index > day) index - 1 else index))
                    }
                }
            }
            FloopelRadioRow(target == -1, { target = -1 }) {
                Text(s(Res.string.travel_day_drop, current.size), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    clock?.let { index -> VisitTimeSheet(transfer[index], { clock = null }) { updated ->
        transfer = transfer.toMutableList().apply { this[index] = this[index].copy(arriveTime = updated) }
        clock = null
    } }
}

internal class TripSpotOptions(initial: String = "") {
    var query by mutableStateOf(initial)
        private set
    var rows by mutableStateOf(emptyList<CatalogEntry>())
        private set
    var more by mutableStateOf(false)
        private set
    var failure by mutableStateOf<ReadFailure?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var page by mutableIntStateOf(1)
        private set
    var attempt by mutableIntStateOf(0)
        private set

    fun search(value: String) {
        if (query == value) return
        query = value
        page = 1
        rows = emptyList()
        more = false
        failure = null
        loading = true
    }

    fun next() {
        if (!loading && more && failure == null) {
            loading = true
            page++
        }
    }

    fun retry() { loading = true; attempt++ }

    suspend fun load(planner: TripPlanner, language: String) {
        failure = null
        val requested = query
        val number = page
        if (number == 1 && requested.isNotBlank()) delay(250)
        val result = planner.spots(requested, language, number)
        if (requested != query || number != page) return
        result.value?.let { items ->
            rows = (rows + items.items.filter { it.kind == CatalogKind.SPOT }).distinctBy { it.id }
            more = items.page < items.totalPages
        }
        failure = result.failure
        loading = false
    }
}

@Composable
internal fun rememberTripSpots(planner: TripPlanner, language: String): TripSpotOptions {
    val options = rememberSaveable(planner, language, saver = androidx.compose.runtime.saveable.Saver(
        save = { state: TripSpotOptions -> state.query }, restore = { TripSpotOptions(it) })) { TripSpotOptions() }
    LaunchedEffect(options, options.query, options.page, options.attempt) { options.load(planner, language) }
    return options
}

@Composable
internal fun ChooseVisits(planner: TripPlanner, editor: RouteEditor, index: Int, language: String, close: () -> Unit) {
    val day = editor.selected
    val visits = editor.schedule.days[day].visits
    val replace = visits.getOrNull(index)
    var picks by remember { mutableStateOf(listOf<CatalogEntry>()) }
    val options = rememberTripSpots(planner, language)
    val title = s(if (replace != null) Res.string.travel_swap_visit else Res.string.add_spot)
    TravelSheet(title, close, footer = {
        FloopelButton(if (picks.isEmpty() || replace != null) title else s(Res.string.travel_add_count, picks.size, day + 1), {
            val plan = if (replace == null) editor.schedule.append(day, picks) else {
                val item = picks.single()
                editor.schedule.day(day, visits.toMutableList().apply {
                    this[index] = OwnedStop("", item.id, item.title, day + 1, index, arriveTime = replace.arriveTime)
                })
            }
            editor.rememberCards(picks)
            editor.change(plan, day)
            close()
        }, Modifier.fillMaxWidth().testTag("travel-picks-confirm"), enabled = picks.isNotEmpty())
    }) {
        Body(s(Res.string.day, day + 1) + " · " + if (replace == null) s(Res.string.travel_choose_spots) else replace.label)
        if (replace != null && (replace.note.isNotEmpty() || replace.tips.isNotEmpty() ||
                replace.travelNote.isNotEmpty() || replace.durationMinutes != null)) Body(s(Res.string.travel_replace_warning))
        FloopelSearchField(options.query, options::search, s(Res.string.spot_search), Modifier.fillMaxWidth().testTag("travel-spot-search"))
        LazyColumn(Modifier.heightIn(max = 380.dp).fillMaxWidth()) {
            items(options.rows, key = { it.id }) { item ->
                val exists = visits.any { it.spotId == item.id }
                val position = picks.indexOfFirst { it.id == item.id }
                Row(Modifier.fillMaxWidth().clickable(enabled = !exists, role = Role.Checkbox) {
                    picks = when {
                        position >= 0 -> picks.filterNot { it.id == item.id }
                        replace != null -> listOf(item)
                        else -> picks + item
                    }
                }.semantics { selected = exists || position >= 0 }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    VisitThumb(item)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        if (exists) Body(s(Res.string.travel_day_already)) else item.locationName?.let { Body(it) }
                    }
                    Surface(shape = CircleShape, color = if (position >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                            when {
                                exists -> Icon(FloopelIcons.Check, null, Modifier.size(18.dp))
                                position >= 0 -> Text((position + 1).toString())
                                else -> TravelPlus()
                            }
                        }
                    }
                }
            }
            if (!options.loading && options.failure == null && options.more) item("next-page") { LaunchedEffect(options.page) { options.next() } }
        }
        if (options.loading) LoadingTextRows(2)
        if (!options.loading && options.failure == null && options.rows.isEmpty()) EmptyContent()
        options.failure?.let { ErrorPanel(it, options::retry) }
    }
}
