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
import org.jetbrains.compose.resources.stringArrayResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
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
internal fun VisitClock(time: String, name: String, enabled: Boolean, choose: () -> Unit) {
    val label = s(Res.string.travel_clock_label, name)
    Surface(onClick = choose, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = label },
        color = MaterialTheme.colorScheme.surfaceContainerLow, shape = FloopelShape.media,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        val tint = MaterialTheme.colorScheme.onSurface
        Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(time.ifEmpty { s(Res.string.travel_not_timed) }, style = MaterialTheme.typography.labelLarge)
            Canvas(Modifier.size(14.dp)) {
                drawCircle(tint, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.25.dp.toPx()))
                drawLine(tint, center, center - Offset(0f, 3.dp.toPx()), 1.25.dp.toPx())
                drawLine(tint, center, center + Offset(2.dp.toPx(), 1.dp.toPx()), 1.25.dp.toPx())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VisitTimeSheet(visit: OwnedStop, close: () -> Unit, choose: (String) -> Unit) {
    val initial = timeMinutes(visit.arriveTime) ?: 540
    val time = rememberTimePickerState(initialHour = initial / 60, initialMinute = initial % 60, is24Hour = true)
    TravelSheet(s(Res.string.travel_clock), close) {
        PlanHeading(visit.label)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimeInput(time) }
        FloopelButton(s(Res.string.save), { choose(visitTime(time.hour * 60 + time.minute)) },
            Modifier.fillMaxWidth().testTag("travel-time-save"))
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
            tripCatalogDate(start, travelDay(start, count - 1), stringArrayResource(Res.array.calendar_months_short))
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

@Composable
internal fun ChooseRoute(planner: TripPlanner, editor: RouteEditor, close: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<OwnedItineraryDetail?>(null) }
    val plans by produceState<ReadState<List<OwnedItinerary>>>(ReadState(loading = true), reload) {
        value = ReadState(loading = true)
        value = planner.itineraries()
    }
    var failed by remember { mutableStateOf<ReadFailure?>(null) }
    LaunchedEffect(selected) {
        val id = selected ?: return@LaunchedEffect
        failed = null
        val response = planner.source(id)
        selected = null
        val detail = response.value
        if (detail == null) failed = response.failure
        else if (!editor.fresh && detail.itinerary.id != editor.schedule.source?.itinerary?.id &&
            editor.schedule.source?.schedule()?.days != editor.schedule.days) confirm = detail
        else { editor.choose(detail); close() }
    }
    TravelSheet(s(Res.string.travel_mine), close) {
        if (selected != null) LoadingRows(1)
        failed?.let { ErrorPanel(it, null) }
        ReadContent(plans, { reload++ }) { all ->
            val useful = all.filter { it.isOwner && it.stops > 0 }
            var search by remember { mutableStateOf("") }
            if (useful.size >= 7) com.floopel.core.designsystem.component.FloopelSearchField(
                search, { search = it }, s(Res.string.search_route), Modifier.fillMaxWidth().testTag("source-search"))
            val matches = useful.filter { it.title.contains(search.trim(), ignoreCase = true) }
            if (useful.isEmpty()) InfoCard(s(Res.string.travel_no_route))
            else if (matches.isEmpty()) EmptyContent()
            matches.forEach { item ->
                ActionRow(item.title, s(Res.string.itinerary_summary, item.days, item.stops),
                    onClick = { selected = item.id }, enabled = selected == null, leading = {
                        Media(item.coverUrl ?: item.previewUrls.firstOrNull(), Modifier.size(68.dp).clip(FloopelShape.publicationCover))
                    })
            }
        }
        editor.previous?.let { old ->
            FloopelButton(s(Res.string.travel_resume), { editor.choose(old); close() },
                Modifier.fillMaxWidth(), secondary = true, enabled = selected == null)
        }
        FloopelButton(s(Res.string.travel_scratch), { editor.choose(null); close() }, Modifier.fillMaxWidth(),
            secondary = true, enabled = selected == null)
    }
    confirm?.let { next ->
        TravelSheet(s(Res.string.travel_switch), { confirm = null }) {
            Body(s(Res.string.travel_switch_warning))
            FloopelButton(s(Res.string.travel_change), { editor.choose(next); close() }, Modifier.fillMaxWidth())
            FloopelButton(s(Res.string.cancel), { confirm = null }, Modifier.fillMaxWidth(), secondary = true)
        }
    }
}

@Composable
internal fun ChooseVisits(planner: TripPlanner, editor: RouteEditor, index: Int, language: String, close: () -> Unit) {
    val day = editor.selected
    val visits = editor.schedule.days[day].visits
    val replace = visits.getOrNull(index)
    var picks by remember { mutableStateOf(listOf<CatalogEntry>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by remember(query) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var more by remember(query) { mutableStateOf(false) }
    var rows by remember(query) { mutableStateOf(emptyList<CatalogEntry>()) }
    var loading by remember(query) { mutableStateOf(true) }
    var failure by remember(query) { mutableStateOf<ReadFailure?>(null) }
    LaunchedEffect(query, page, retry) {
        loading = true
        failure = null
        if (page == 1 && query.isNotBlank()) delay(250)
        val result = planner.spots(query, language, page)
        result.value?.let { items ->
            rows = (rows + items.items.filter { it.kind == CatalogKind.SPOT }).distinctBy { it.id }
            more = items.page < items.totalPages
        }
        failure = result.failure
        loading = false
    }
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
        FloopelSearchField(query, { query = it }, s(Res.string.spot_search), Modifier.fillMaxWidth().testTag("travel-spot-search"))
        LazyColumn(Modifier.heightIn(max = 380.dp).fillMaxWidth()) {
            items(rows, key = { it.id }) { item ->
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
            if (!loading && failure == null && more) item("next-page") { LaunchedEffect(page) { page++ } }
        }
        if (loading) LoadingRows(1)
        if (!loading && failure == null && rows.isEmpty()) EmptyContent()
        failure?.let { ErrorPanel(it, { retry++ }) }
    }
}
