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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import kotlinx.datetime.LocalDate

@Composable
internal fun dayTotal(count: Int) = if (count == 1) s(Res.string.travel_one_day) else s(Res.string.travel_days, count)

@Composable
internal fun dayLabel(start: String, index: Int): String {
    val day = LocalDate.parse(travelDay(start, index))
    val weeks = stringArrayResource(Res.array.calendar_weekdays_short)
    val months = stringArrayResource(Res.array.calendar_months_short)
    return weeks[day.dayOfWeek.ordinal] + ", " + day.day + " " + months[day.month.ordinal]
}

@Composable
internal fun PlanHeading(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun VisitThumb(spot: CatalogEntry?, modifier: Modifier = Modifier) {
    Media(spot?.coverUrl, modifier.size(46.dp).clip(FloopelShape.media), placeholderIcon = FloopelIcons.NearMe)
}

@Composable
internal fun TravelPlus() {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(16.dp)) {
        drawLine(tint, center.copy(x = 2.dp.toPx()), center.copy(x = size.width - 2.dp.toPx()), 1.5.dp.toPx())
        drawLine(tint, center.copy(y = 2.dp.toPx()), center.copy(y = size.height - 2.dp.toPx()), 1.5.dp.toPx())
    }
}

@Composable
internal fun PlanAction(text: String, enabled: Boolean, modifier: Modifier = Modifier, add: Boolean = false,
    onClick: () -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(FloopelShape.media)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) {
            if (add) TravelPlus()
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private data class Place(val day: Int, val position: Int = -1)
private class DragBoard {
    val bounds = mutableMapOf<Place, Rect>()
    var dragging by mutableStateOf<Place?>(null)
    var target by mutableStateOf<Place?>(null)
    var delta by mutableStateOf(Offset.Zero)
    private var start = Offset.Zero

    fun start(item: Place, pointer: Offset) {
        start = pointer
        dragging = item
        delta = Offset.Zero
    }

    fun drag(change: Offset) {
        delta += change
        val point = start + delta
        target = bounds.entries.firstOrNull { (place, box) ->
            box.contains(point) && (dragging?.position != -1 || place.position == -1)
        }?.key
    }

    fun reset() {
        dragging = null
        target = null
        delta = Offset.Zero
    }
}

@Composable
private fun Modifier.dropZone(place: Place, board: DragBoard): Modifier {
    DisposableEffect(place, board) { onDispose { board.bounds.remove(place) } }
    val active = board.dragging == place
    val highlight = board.target == place && !active
    return onGloballyPositioned { board.bounds[place] = it.boundsInRoot() }
        .zIndex(if (active) 1f else 0f)
        .graphicsLayer {
            translationY = if (active) board.delta.y else 0f
            shadowElevation = if (active) 6.dp.toPx() else 0f
        }.then(if (highlight) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, FloopelShape.media) else Modifier)
}

@Composable
private fun Grip(place: Place, board: DragBoard, enabled: Boolean, name: String, tap: () -> Unit,
    drop: (Place) -> Unit) {
    var base by remember { mutableStateOf(Offset.Zero) }
    val commit by rememberUpdatedState(drop)
    val label = s(Res.string.travel_drag, name)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.width(34.dp).height(52.dp).onGloballyPositioned { base = it.boundsInRoot().topLeft }
        .testTag("travel-drag-${place.day}-${place.position}")
        .semantics { contentDescription = label }
        .clickable(enabled = enabled, role = Role.Button, onClick = tap)
        .pointerInput(place, board, enabled) {
            if (enabled) detectDragGestures(
                onDragStart = { board.start(place, base + it) }, onDragCancel = board::reset,
                onDragEnd = {
                    val destination = board.target
                    board.reset()
                    if (destination != null && destination != place) commit(destination)
                },
                onDrag = { change, distance -> change.consume(); board.drag(distance) })
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp)) {
            for (x in listOf(-3, 3)) for (y in listOf(-6, 0, 6)) {
                drawCircle(tint, 1.45.dp.toPx(), center + Offset(x.dp.toPx(), y.dp.toPx()))
            }
        }
    }
}

/** Two complete cards and a sliver of the next one. A swipe scrolls the choices without changing the day. */
@Composable
private fun DayRail(schedule: TripSchedule, selected: Int, start: String, board: DragBoard,
    select: (Int) -> Unit) {
    val state = rememberLazyListState()
    val days = schedule.days
    val reduceMotion = LocalTravelerReduceMotion.current
    LaunchedEffect(selected, days.size) {
        val layout = state.layoutInfo
        if (layout.visibleItemsInfo.none { it.index == selected && it.offset >= 0 &&
                it.offset + it.size <= layout.viewportEndOffset }) {
            if (reduceMotion) state.scrollToItem(selected) else state.animateScrollToItem(selected)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = when (days.size) {
            1 -> maxWidth
            2 -> (maxWidth - 8.dp) / 2
            else -> maxOf(120.dp, (maxWidth - 16.dp - (maxWidth * 0.16f).coerceIn(38.dp, 68.dp)) / 2)
        }
        LazyRow(Modifier.fillMaxWidth().testTag("travel-days").semantics { isTraversalGroup = true },
            state = state, horizontalArrangement = Arrangement.spacedBy(8.dp),
            flingBehavior = rememberSnapFlingBehavior(state)) {
            items(days.size, key = { it }) { index ->
                val day = days[index]
                val active = selected == index
                val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                Surface(onClick = { select(index) }, shape = FloopelShape.publicationCover,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    contentColor = tint,
                    border = BorderStroke(1.dp, if (active) tint else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.width(width).heightIn(min = 60.dp).dropZone(Place(index), board)
                        .testTag("travel-day-${index + 1}").semantics { this.selected = active }) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(s(Res.string.day, index + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(s(Res.string.spot_total, day.visits.size), style = MaterialTheme.typography.labelSmall)
                        }
                        val caption = if (start.isBlank()) day.title else dayLabel(start, index)
                        if (caption.isNotBlank()) Text(caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = if (active) tint else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TravelDays(
    schedule: TripSchedule, selected: Int, cards: Map<String, CatalogEntry>, enabled: Boolean,
    select: (Int) -> Unit, change: (TripSchedule, Int) -> Unit, addDay: (() -> Unit)?,
    addSpot: (() -> Unit)?, start: String = "", zone: String? = null, editStop: ((OwnedStop) -> Unit)? = null,
    editTitle: (() -> Unit)? = null, duplicate: (() -> Unit)? = null, replace: ((Int) -> Unit)? = null,
) {
    val day = selected.coerceIn(schedule.days.indices)
    val visits = schedule.days[day].visits
    val board = remember(schedule, day) { DragBoard() }
    var remove by rememberSaveable { mutableStateOf(false) }
    var organize by rememberSaveable { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf<Int?>(null) }
    var clock by rememberSaveable { mutableStateOf<Int?>(null) }
    var details by rememberSaveable(day) { mutableStateOf<Int?>(null) }
    var delete by rememberSaveable { mutableStateOf<Int?>(null) }
    var failed by remember(schedule, day) { mutableStateOf(false) }
    val multiple = schedule.days.size > 1
    val movable = addDay != null && (visits.size > 1 || multiple)
    val itinerary = start.isEmpty()
    fun move(index: Int, target: Int, position: Int?) {
        val next = schedule.move(day, index, target, position)
        if (next == null) failed = true else change(next, target)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PlanHeading(s(if (itinerary) Res.string.travel_day_plan else Res.string.travel_day_schedule), Modifier.weight(1f))
            if (addDay != null) {
                if (multiple) {
                    PlanAction(s(Res.string.travel_day_remove, day + 1), enabled) { remove = true }
                    VerticalDivider(Modifier.height(16.dp))
                }
                PlanAction(s(Res.string.travel_day_add), enabled, Modifier.testTag("travel-add-day"), add = true, onClick = addDay)
            }
        }
        DayRail(schedule, day, start, board, select)
        if (failed) Text(s(Res.string.travel_drag_error), color = MaterialTheme.colorScheme.error)
        if (!itinerary && addDay != null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (movable) PlanAction(s(Res.string.travel_move), enabled) { organize = true }
            else Body(s(Res.string.stop_spot_fallback))
            Spacer(Modifier.weight(1f))
            Body(listOfNotNull(s(Res.string.travel_clock), zone?.let(::tripZoneAbbreviation)).joinToString(" · "))
        }
        if (visits.isEmpty()) Body(if (addSpot == null) s(Res.string.travel_free) else s(Res.string.travel_day_empty, day + 1))
        visits.forEachIndexed { index, stop ->
            val entry = cards[stop.spotId]
            val name = entry?.title ?: stop.label
            val place = Place(day, index)
            if (!itinerary && index > 0) HorizontalDivider()
            val container = if (itinerary) Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant,
                FloopelShape.publicationCover).padding(end = 8.dp) else Modifier
            Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).dropZone(place, board)
                .background(MaterialTheme.colorScheme.surface, FloopelShape.publicationCover).then(container),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (movable) Grip(place, board, enabled, name, { manage = index }) { target ->
                    if (target.position >= 0 || target.day != day) move(index, target.day, target.position.takeIf { it >= 0 })
                } else if (itinerary) Spacer(Modifier.width(4.dp))
                Row(Modifier.weight(1f).heightIn(min = 58.dp).testTag(if (itinerary) "itinerary-stop" else "travel-stop-$index")
                    .clickable(enabled = enabled, role = Role.Button) {
                        if (editStop == null) manage = index else editStop(stop)
                    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    VisitThumb(entry)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, style = MaterialTheme.typography.titleSmall)
                        if (itinerary || addDay == null) {
                            val timing = listOfNotNull(stop.arriveTime.takeIf(String::isNotBlank),
                                stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) })
                            if (timing.isNotEmpty()) Text(timing.joinToString(" · "), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                            if (itinerary && stop.durationMinutes == null) Body(s(Res.string.travel_duration_missing))
                            if (stop.note.isNotBlank()) Body(stop.note)
                            if (stop.travelNote.isNotBlank()) Body(s(Res.string.travel_notes) + " · " + stop.travelNote)
                            if (stop.tips.isNotBlank()) Body(s(Res.string.tips) + " · " + stop.tips)
                        } else if (addDay != null) Text(s(if (multiple) Res.string.travel_move_visit else Res.string.stop_settings),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (!itinerary && addDay != null) VisitClock(stop.arriveTime, name, enabled) { clock = index }
            }
            if (!itinerary && addDay != null) {
                val caption = s(if (stop.note.isBlank()) Res.string.travel_add_note else Res.string.travel_edit_note)
                val duration = stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }
                ActionRow(listOfNotNull(caption, duration).joinToString(" · "), stop.note.takeIf { it.isNotBlank() },
                    { details = index }, enabled = enabled, titleStyle = MaterialTheme.typography.labelLarge,
                    minimumHeight = 48.dp, verticalPadding = 5.dp)
            }
        }
        if (addSpot != null) FloopelButton(s(Res.string.travel_add_visit, day + 1), addSpot,
            Modifier.fillMaxWidth().testTag("travel-add-spot"), enabled = enabled, secondary = !itinerary,
            leadingIcon = { TravelPlus() })
        if (itinerary && editTitle != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PlanAction(s(Res.string.edit), enabled, onClick = editTitle)
                PlanAction(s(Res.string.travel_move), movable && enabled) { organize = true }
                if (duplicate != null) PlanAction(s(Res.string.travel_day_duplicate), enabled && visits.isNotEmpty(), onClick = duplicate)
            }
        }
    }
    if (!enabled) return
    details?.let { index -> visits.getOrNull(index)?.let { visit ->
        VisitDetailsSheet(visit, cards[visit.spotId]?.title ?: visit.label, { details = null }) { updated ->
            details = null
            change(schedule.day(day, visits.toMutableList().apply { this[index] = updated }), day)
        }
    } }
    if (remove && multiple) RemoveDaySheet(schedule, day, start, cards, { remove = false }) { plan, target ->
        remove = false
        change(plan, target)
    }
    if (organize) OrderSheet(schedule, day, cards, start, { organize = false }) { updated, focus ->
        organize = false
        if (updated != schedule) change(updated, focus) else select(focus)
    }
    manage?.let { index -> visits.getOrNull(index)?.let { stop ->
        TravelSheet(cards[stop.spotId]?.title ?: stop.label, { manage = null }) {
            if (index > 0) ActionRow(s(Res.string.travel_up), onClick = { manage = null; move(index, day, index - 1) })
            if (index < visits.lastIndex) ActionRow(s(Res.string.travel_down), onClick = { manage = null; move(index, day, index + 1) })
            if (replace != null) ActionRow(s(Res.string.travel_swap_visit), onClick = { manage = null; replace(index) })
            schedule.days.forEachIndexed { other, candidate ->
                if (day != other) {
                    val exists = candidate.visits.any { it.spotId == stop.spotId }
                    ActionRow(s(Res.string.travel_day_move, other + 1),
                        if (exists) s(Res.string.travel_day_already) else s(Res.string.spot_total, candidate.visits.size),
                        onClick = { manage = null; move(index, other, null) }, enabled = !exists)
                }
            }
            TextButton({ manage = null; delete = index }) { Text(s(Res.string.remove_spot), color = MaterialTheme.colorScheme.error) }
        }
    } }
    delete?.let { index -> visits.getOrNull(index)?.let { stop ->
        TravelSheet(s(Res.string.travel_delete_visit), { delete = null }) {
            Body(s(Res.string.travel_delete_warning, cards[stop.spotId]?.title ?: stop.label, day + 1))
            FloopelButton(s(Res.string.remove_spot), {
                delete = null
                change(schedule.day(day, visits.filterIndexed { i, _ -> i != index }), day)
            }, Modifier.fillMaxWidth())
            FloopelButton(s(Res.string.cancel), { delete = null }, Modifier.fillMaxWidth(), secondary = true)
        }
    } }
    clock?.let { index -> visits.getOrNull(index)?.let { visit ->
        VisitTimeSheet(visit, { clock = null }) { time ->
            clock = null
            change(schedule.day(day, visits.toMutableList().apply { this[index] = visit.copy(arriveTime = time) }), day)
        }
    } }
}

@Composable
private fun OrderSheet(schedule: TripSchedule, selected: Int, cards: Map<String, CatalogEntry>, start: String,
    close: () -> Unit, apply: (TripSchedule, Int) -> Unit) {
    var working by remember(schedule) { mutableStateOf(schedule) }
    var focus by remember { mutableIntStateOf(selected) }
    var failed by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Place?>(null) }
    val board = remember(working) { DragBoard() }
    fun move(from: Place, to: Place) {
        moving = null
        val result = if (from.position < 0) working.moveDay(from.day, to.day)
            else working.move(from.day, from.position, to.day, to.position.takeIf { it >= 0 })
        failed = result == null
        if (result != null) { working = result; focus = to.day }
    }
    TravelSheet(s(Res.string.travel_move), close, footer = {
        FloopelButton(s(Res.string.save), { apply(working, focus) }, Modifier.fillMaxWidth())
    }) {
        Body(s(Res.string.travel_drag_hint))
        if (failed) Text(s(Res.string.travel_drag_error), color = MaterialTheme.colorScheme.error)
        working.days.forEachIndexed { index, day ->
            val label = s(Res.string.day, index + 1)
            val place = Place(index)
            Row(Modifier.fillMaxWidth().dropZone(place, board).background(MaterialTheme.colorScheme.surfaceContainerLow,
                FloopelShape.media).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (working.days.size > 1) Grip(place, board, true, label, { moving = place }) { move(place, it) }
                Text(listOf(label, if (start.isEmpty()) day.title else dayLabel(start, index))
                    .filter(String::isNotBlank).joinToString(" · "), Modifier.weight(1f).padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleSmall)
                Body(s(Res.string.spot_total, day.visits.size))
            }
            day.visits.forEachIndexed { position, visit ->
                val entry = cards[visit.spotId]
                val name = entry?.title ?: visit.label
                val item = Place(index, position)
                Row(Modifier.fillMaxWidth().dropZone(item, board).background(MaterialTheme.colorScheme.surface),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Grip(item, board, true, name, { moving = item }) { move(item, it) }
                    VisitThumb(entry)
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Body(visit.arriveTime)
                }
            }
        }
    }
    moving?.let { from ->
        TravelSheet(s(Res.string.travel_move), { moving = null }) {
            working.days.forEachIndexed { day, model ->
                if (day != from.day) ActionRow(s(Res.string.travel_day_move, day + 1), onClick = { move(from, Place(day)) })
                else if (from.position >= 0) {
                    if (from.position > 0) ActionRow(s(Res.string.travel_up), onClick = { move(from, Place(day, from.position - 1)) })
                    if (from.position < model.visits.lastIndex) ActionRow(s(Res.string.travel_down), onClick = { move(from, Place(day, from.position + 1)) })
                }
            }
        }
    }
}
