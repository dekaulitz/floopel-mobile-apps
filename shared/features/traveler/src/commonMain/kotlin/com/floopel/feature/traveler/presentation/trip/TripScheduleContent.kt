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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import kotlinx.datetime.LocalDate

/** A compact cue for the second of two visible visits. The confirmation still uses the full name. */
internal fun compactOrderTarget(name: String, other: String): String {
    val word = name.substringBefore(' ')
    if (word == name || word.length < 4 || !word.all(Char::isLetter) || word.all(Char::isUpperCase) ||
        other.isBlank() || other.contains(word, ignoreCase = true)) return name
    return word.lowercase()
}

@Composable
internal fun dayTotal(count: Int) = if (count == 1) s(Res.string.travel_one_day) else s(Res.string.travel_days, count)

@Composable
internal fun dayLabel(start: String, index: Int): String {
    val day = LocalDate.parse(travelDay(start, index))
    val weeks = stringArrayResource(Res.array.calendar_weekdays_short)
    return weeks[day.dayOfWeek.ordinal] + ", " + day.travelerDate()
}

@Composable
internal fun PlanHeading(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
}

@Composable
internal fun VisitThumb(spot: CatalogEntry?, modifier: Modifier = Modifier) {
    Media(spot?.coverUrl, modifier.size(46.dp).clip(FloopelShape.media), placeholderIcon = FloopelIcons.NearMe)
}

@Composable
internal fun TravelPlus(modifier: Modifier = Modifier.size(16.dp)) {
    val tint = LocalContentColor.current
    Canvas(modifier) {
        drawLine(tint, center.copy(x = 2.dp.toPx()), center.copy(x = size.width - 2.dp.toPx()), 1.5.dp.toPx())
        drawLine(tint, center.copy(y = 2.dp.toPx()), center.copy(y = size.height - 2.dp.toPx()), 1.5.dp.toPx())
    }
}

@Composable
internal fun PlanAction(text: String, enabled: Boolean, modifier: Modifier = Modifier, add: Boolean = false,
    onClick: () -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(FloopelShape.media)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline) {
            if (add) TravelPlus()
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

internal data class Place(val day: Int, val position: Int = -1)
internal class DragBoard {
    val bounds = mutableMapOf<Place, Rect>()
    var dragging by mutableStateOf<Place?>(null)
    var target by mutableStateOf<Place?>(null)
    var delta by mutableStateOf(Offset.Zero)
    private var start = Offset.Zero
    val pointer get() = start + delta
    var scrolled by mutableFloatStateOf(0f)

    fun start(item: Place, pointer: Offset) {
        start = pointer
        dragging = item
        delta = Offset.Zero
    }

    fun dragTo(point: Offset) {
        delta = point - start
        target = bounds.entries.firstOrNull { (place, box) ->
            place != dragging && box.contains(point) && (dragging?.position != -1 || place.position == -1)
        }?.key
    }

    fun reset() {
        dragging = null
        scrolled = 0f
        target = null
        delta = Offset.Zero
    }
}

@Composable
internal fun Modifier.dropZone(place: Place, board: DragBoard): Modifier {
    DisposableEffect(place, board) { onDispose { board.bounds.remove(place) } }
    val active = board.dragging == place
    val highlight = board.target == place && !active
    return onGloballyPositioned { board.bounds[place] = it.boundsInRoot() }
        .zIndex(if (active) 1f else 0f)
        .graphicsLayer {
            translationY = if (active) board.delta.y + board.scrolled else 0f
            shadowElevation = if (active) 6.dp.toPx() else 0f
        }.then(if (highlight) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, FloopelShape.media) else Modifier)
}

@Composable
internal fun VisitMoment(time: String) {
    Row(Modifier.width(76.dp).heightIn(min = 98.dp)) {
        Text(time.replace(':', '.'), Modifier.weight(1f).padding(top = 13.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
                letterSpacing = (-0.225).sp, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary)
        Box(Modifier.width(18.dp).height(98.dp), contentAlignment = Alignment.TopCenter) {
            VerticalDivider(Modifier.fillMaxHeight(), thickness = 2.dp, color = MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.padding(top = 15.dp).size(18.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                .border(5.dp, MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}

@Composable
internal fun Grip(place: Place, board: DragBoard, enabled: Boolean, name: String, tap: () -> Unit,
    timeline: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    drop: (Place) -> Unit) {
    var handle by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val commit by rememberUpdatedState(drop)
    val label = s(Res.string.travel_drag, name)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.then(if (timeline == null) Modifier.width(34.dp).height(52.dp) else Modifier).onGloballyPositioned { handle = it }
        .testTag("travel-drag-${place.day}-${place.position}")
        .semantics { contentDescription = label }
        .clickable(enabled = enabled, role = Role.Button, onClick = tap)
        .pointerInput(place, board, enabled) {
            if (enabled) detectDragGestures(
                onDragStart = { handle?.takeIf { it.isAttached }?.let { board.start(place, it.boundsInRoot().center) } },
                onDragCancel = board::reset,
                onDragEnd = {
                    val destination = board.target
                    board.reset()
                    if (destination != null && destination != place) commit(destination)
                },
                onDrag = { change, _ ->
                    // The first event can already include movement beyond touch slop. Hit-test the
                    // actual pointer in the same root space as the rows, even while scrolling.
                    change.consume()
                    handle?.takeIf { it.isAttached }?.let { board.dragTo(it.localToRoot(change.position)) }
                })
        }, contentAlignment = Alignment.Center) {
        if (timeline != null) timeline() else Canvas(Modifier.size(20.dp)) {
            for (x in listOf(-3, 3)) for (y in listOf(-6, 0, 6)) {
                drawCircle(tint, 1.45.dp.toPx(), center + Offset(x.dp.toPx(), y.dp.toPx()))
            }
        }
    }
}

/** Two complete cards and a sliver of the next one. A swipe scrolls the choices without changing the day. */
internal enum class DraftDayCards(val minHeight: Dp, val gutter: Dp) {
    COMPACT(59.dp, 13.dp), REGULAR(61.dp, 20.dp)
}

@Composable
private fun DayRail(schedule: TripSchedule, selected: Int, start: String, board: DragBoard,
    select: (Int) -> Unit, draftCards: DraftDayCards? = null,
    actionLabel: String? = null, enabled: Boolean = true, tabHeight: Dp = 71.dp) {
    val dayCards = draftCards != null
    val state = rememberLazyListState()
    val days = schedule.days
    // Reserve the same caption line across the whole itinerary, even when its only title is off-screen.
    val reserveTitle = dayCards && start.isBlank() && days.any { it.title.isNotBlank() }
    val reduceMotion = LocalTravelerReduceMotion.current
    LaunchedEffect(selected, days.size) {
        val layout = state.layoutInfo
        if (layout.visibleItemsInfo.none { it.index == selected && it.offset >= 0 &&
                it.offset + it.size <= layout.viewportEndOffset }) {
            if (reduceMotion) state.scrollToItem(selected) else state.animateScrollToItem(selected)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compactCards = draftCards == DraftDayCards.COMPACT
        val width = when {
            days.size == 1 -> maxWidth
            days.size == 2 -> (maxWidth - 8.dp) / 2
            dayCards -> (maxWidth * .398f).coerceIn(124.dp, 158.dp)
            else -> maxOf(120.dp, (maxWidth - 16.dp - (maxWidth * 0.16f).coerceIn(38.dp, 68.dp)) / 2)
        }
        LazyRow(Modifier.fillMaxWidth().testTag("travel-days").semantics { isTraversalGroup = true },
            state = state, horizontalArrangement = Arrangement.spacedBy(8.dp),
            flingBehavior = rememberSnapFlingBehavior(state)) {
            items(days.size, key = { it }) { index ->
                val day = days[index]
                val active = selected == index
                val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                Surface(onClick = { select(index) }, enabled = !active || enabled, shape = FloopelShape.publicationCover,
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    contentColor = tint,
                    border = BorderStroke(1.dp, if (active) tint else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.width(width).heightIn(min = tabHeight).dropZone(Place(index), board)
                        .testTag("travel-day-${index + 1}").semantics {
                            this.selected = active
                            if (active && actionLabel != null) onClick(label = actionLabel, action = null)
                        }) {
                    if (!dayCards && start.isNotBlank() && days.size == 1) {
                        val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                        val caption = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                            letterSpacing = (-0.14).sp, fontWeight = FontWeight.Medium, lineHeightStyle = lines)
                        Row(Modifier.padding(horizontal = 13.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(s(Res.string.day, index + 1), style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.27).sp, lineHeightStyle = lines))
                                Text(dayLabel(start, index), style = caption)
                            }
                            Text(s(Res.string.spot_total, day.visits.size), style = caption)
                        }
                    } else Column(Modifier.padding(horizontal = if (!dayCards) 12.dp else if (!compactCards) 13.dp else 10.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(if (dayCards) 4.dp else 0.dp, Alignment.CenterVertically)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(s(Res.string.day, index + 1), Modifier.weight(1f), style = if (dayCards)
                                MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 19.sp) else MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold))
                            Text(s(Res.string.spot_total, day.visits.size), style = if (dayCards)
                                MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, lineHeight = 17.sp)
                                else MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp))
                        }
                        val caption = if (start.isBlank()) day.title else dayLabel(start, index)
                        if (caption.isNotBlank() || reserveTitle) Text(caption,
                            modifier = if (caption.isBlank()) Modifier.clearAndSetSemantics {} else Modifier,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = if (dayCards) MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 16.sp)
                                else MaterialTheme.typography.bodySmall, color = if (active) tint else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftVisitRow(stop: OwnedStop, coverUrl: String?, name: String, enabled: Boolean, showPrivateNotes: Boolean,
    place: Place, board: DragBoard, cards: DraftDayCards, movable: Boolean,
    open: () -> Unit, arrange: () -> Unit, move: (Place) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Round the combined inset once so fractional densities don't add one pixel per multiline visit.
    val verticalInset = 5.dp
    val bottomInset = with(LocalDensity.current) {
        ((verticalInset * 2).roundToPx() - verticalInset.roundToPx()).toDp()
    }
    val compact = cards == DraftDayCards.COMPACT
    val handleSpace = when {
        !movable -> 0.dp
        compact -> with(LocalDensity.current) {
            // Keep the thumbnail aligned to the page when the gutter and grip both end on half pixels.
            ((cards.gutter + 45.dp).roundToPx() - cards.gutter.roundToPx()).toDp()
        }
        else -> 48.dp
    }
    val imageInset = when {
        !movable -> 9.dp
        compact -> 0.dp
        else -> 1.dp
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 68.dp).testTag("itinerary-visit-card").dropZone(place, board)
        .background(colors.surface, FloopelShape.publicationCover)
        .border(1.dp, colors.outlineVariant, FloopelShape.publicationCover),
        contentAlignment = Alignment.CenterStart) {
        // Keep the full drag target toward the outer margin, clear of the visit's tap area.
        if (movable) Grip(place, board, enabled, name, arrange,
            modifier = Modifier.offset(x = handleSpace - 48.dp).width(48.dp), drop = move)
        // Center the thumbnail once in the entire row. Only the text needs multiline padding.
        Row(Modifier.fillMaxWidth().padding(start = handleSpace).heightIn(min = 68.dp)
            .testTag("itinerary-stop")
            .clickable(enabled = enabled, role = Role.Button, onClick = open)
            .padding(start = imageInset, end = if (compact) 5.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)) {
            val thumb = if (compact) Modifier.size(36.dp, 40.dp) else Modifier.size(48.dp, 46.dp)
            Media(coverUrl, thumb.testTag("itinerary-visit-image").clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
                placeholderIcon = FloopelIcons.NearMe)
            Column(Modifier.weight(1f).padding(top = verticalInset, bottom = bottomInset),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                Text(name, style = MaterialTheme.typography.titleSmall.copy(lineHeightStyle = lines),
                    fontSize = if (compact) 14.sp else 15.sp, lineHeight = if (compact) 18.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold)
                val metadata = listOfNotNull(
                    stop.arriveTime.takeIf(String::isNotBlank)?.replace(':', '.'),
                    stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }
                        ?: s(Res.string.travel_duration_missing),
                    stop.note.takeIf { showPrivateNotes && it.isNotBlank() }?.let { s(Res.string.private) + " · " + it },
                )
                if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeightStyle = lines), fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
internal fun TravelDays(
    schedule: TripSchedule, selected: Int, cards: Map<String, CatalogEntry>, enabled: Boolean,
    select: (Int) -> Unit, change: (TripSchedule, Int) -> Unit, addDay: (() -> Unit)?,
    addSpot: (() -> Unit)?, start: String = "", zone: String? = null, editStop: ((OwnedStop) -> Unit)? = null,
    duplicate: (() -> Unit)? = null, replace: ((Int) -> Unit)? = null,
    manageVisits: (() -> Unit)? = null,
    draftCards: DraftDayCards? = null,
    visitsOnly: Boolean = false,
    dayActionLabel: String? = null,
    coverlessEditor: Boolean = false,
) {
    val dayCards = draftCards != null
    val showPrivateNotes = schedule.source?.itinerary?.let { it.isOwner && it.visibility == "private" } == true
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
        val next = schedule.move(day, index, target, position, keepVisitTime = itinerary)
        if (next == null) failed = true else change(next, target)
    }
    val timelineLayout = itinerary && !dayCards
    val editingTrip = !itinerary && addDay != null
    val gap = when {
        timelineLayout -> 14.dp
        editingTrip -> 0.dp
        else -> 8.dp
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        if (!visitsOnly && draftCards != null && addDay != null) {
            val dayGap = 3.dp
            // Snap both edges together. Rounding the gap and card separately can move all visits down a pixel.
            val dayHeight = if (coverlessEditor) with(LocalDensity.current) {
                ((dayGap + draftCards.minHeight).roundToPx() - dayGap.roundToPx()).toDp()
            } else draftCards.minHeight
            Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(dayGap)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s(Res.string.travel_day_plan), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium, fontSize = 16.sp, lineHeight = 21.sp,
                        letterSpacing = (-.4).sp, fontWeight = FontWeight.Bold)
                    if (multiple) {
                        Text(s(Res.string.travel_day_remove, day + 1), Modifier.widthIn(max = 90.dp).heightIn(min = 48.dp)
                            .clickable(enabled = enabled, role = Role.Button) { remove = true }
                            .wrapContentHeight(), style = MaterialTheme.typography.bodySmall, fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        VerticalDivider(Modifier.height(16.dp))
                    }
                    PlanAction(s(Res.string.travel_day_add), enabled,
                        Modifier.widthIn(max = 120.dp).testTag("travel-add-day"), add = true, onClick = addDay)
                }
                DayRail(schedule, day, start, board, select, draftCards, dayActionLabel,
                    enabled = dayActionLabel == null || enabled, tabHeight = dayHeight)
            }
        } else if (!visitsOnly) Row(Modifier.padding(bottom = if (editingTrip) 12.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PlanHeading(s(if (itinerary) Res.string.travel_day_plan else Res.string.travel_day_schedule), Modifier.weight(1f))
            if (addDay != null) {
                if (multiple) {
                    PlanAction(s(Res.string.travel_day_remove, day + 1), enabled) { remove = true }
                    VerticalDivider(Modifier.height(16.dp))
                }
                Surface(shape = FloopelShape.control, color = MaterialTheme.colorScheme.primaryContainer) {
                    PlanAction(s(Res.string.travel_day_add), enabled,
                        Modifier.widthIn(min = if (!multiple) 136.dp else 0.dp)
                            .padding(horizontal = 8.dp).testTag("travel-add-day"), add = true, onClick = addDay)
                }
            }
        }
        if (!visitsOnly && !dayCards && (!itinerary || multiple)) DayRail(schedule, day, start, board, select)
        if (failed) Text(s(Res.string.travel_drag_error), color = MaterialTheme.colorScheme.error)
        if (editingTrip) Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (movable) Text(s(Res.string.travel_move),
                Modifier.heightIn(min = 48.dp).clickable(enabled, role = Role.Button) { organize = true }
                    .padding(bottom = 8.dp).wrapContentHeight(),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp, lineHeight = 20.sp)
            else Body(s(Res.string.stop_spot_fallback))
            Spacer(Modifier.weight(1f))
            Body(listOfNotNull(s(Res.string.travel_clock), zone?.let(::tripZoneAbbreviation)).joinToString(" · "),
                Modifier.padding(bottom = 8.dp))
        }
        if (visits.isEmpty()) Body(if (addSpot == null) s(Res.string.travel_free) else s(Res.string.travel_day_empty, day + 1))
        visits.forEachIndexed { index, stop ->
            val entry = cards[stop.spotId]
            val name = entry?.title ?: stop.label
            val place = Place(day, index)
            if (draftCards != null) {
                // Never reuse the previous day's image request or drag state for a different visit at the same index.
                key(day, stop.id) {
                    val photo = schedule.source?.spotCoverUrls?.get(stop.spotId) ?: entry?.coverUrl
                    DraftVisitRow(stop, photo, name, enabled, showPrivateNotes, place, board,
                        cards = draftCards, movable = movable,
                        open = { if (editStop != null) editStop(stop) else manage = index },
                        arrange = { manage = index }) { target ->
                        if (target.position >= 0 || target.day != day) move(index, target.day, target.position.takeIf { it >= 0 })
                    }
                }
                return@forEachIndexed
            }
            if (!itinerary && index > 0) HorizontalDivider(if (editingTrip) Modifier.padding(vertical = 8.dp) else Modifier)
            Row(Modifier.fillMaxWidth().heightIn(min = if (itinerary) 98.dp else if (editingTrip) 48.dp else 62.dp).dropZone(place, board)
                .background(MaterialTheme.colorScheme.surface, FloopelShape.publicationCover),
                verticalAlignment = if (itinerary) Alignment.Top else Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (itinerary) 12.dp else 8.dp)) {
                val timeline: (@Composable () -> Unit)? = if (itinerary) {
                    { VisitMoment(stop.arriveTime) }
                } else null
                if (movable) Grip(place, board, enabled, name, { manage = index }, timeline,
                    modifier = if (editingTrip) Modifier.size(22.dp, 48.dp) else Modifier) { target ->
                    if (target.position >= 0 || target.day != day) move(index, target.day, target.position.takeIf { it >= 0 })
                } else timeline?.invoke()
                Row(Modifier.weight(1f).heightIn(min = if (editingTrip) 48.dp else 58.dp).testTag(if (itinerary) "itinerary-stop" else "travel-stop-$index")
                    .clickable(enabled = enabled, role = Role.Button) {
                        if (editStop == null) manage = index else editStop(stop)
                    }, verticalAlignment = if (itinerary) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (itinerary) 12.dp else 8.dp)) {
                    if (editingTrip) Media(entry?.coverUrl, Modifier.size(40.dp, 42.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).align(Alignment.Top), placeholderIcon = FloopelIcons.NearMe)
                    else VisitThumb(entry, if (itinerary) Modifier.padding(top = 7.dp).size(74.dp, 80.dp) else Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(top = if (itinerary) 15.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(if (itinerary) 3.dp else 2.dp)) {
                        Text(name, style = when {
                            itinerary -> FloopelCatalogTypography.toolbar.copy(letterSpacing = (-0.255).sp)
                            editingTrip -> MaterialTheme.typography.titleSmall.copy(fontSize = 18.sp, lineHeight = 24.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = (-0.27).sp)
                            else -> MaterialTheme.typography.titleSmall
                        })
                        if (itinerary || addDay == null) {
                            val timing = listOfNotNull(stop.arriveTime.takeIf { !itinerary && it.isNotBlank() },
                                stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) })
                            if (timing.isNotEmpty() && itinerary) Body(timing.joinToString(" · "))
                            else if (timing.isNotEmpty()) Text(timing.joinToString(" · "), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                            if (itinerary && stop.durationMinutes == null) Body(s(Res.string.travel_duration_missing))
                            if (!itinerary || editStop == null || addDay == null) {
                                if (stop.note.isNotBlank()) Body(stop.note)
                                if (stop.travelNote.isNotBlank()) Body(s(Res.string.travel_notes) + " · " + stop.travelNote)
                                if (stop.tips.isNotBlank()) Body(s(Res.string.tips) + " · " + stop.tips)
                            }
                        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s(if (multiple) Res.string.travel_move_visit else Res.string.stop_settings),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.primary)
                            com.floopel.feature.traveler.presentation.home.JournalIcon("registration_down", 14.dp, MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (!itinerary && addDay != null) VisitClock(stop.arriveTime, name, enabled, alignToPhoto = true) { clock = index }
            }
            if (!itinerary && addDay != null) {
                Spacer(Modifier.height(4.dp))
                VisitNoteAction(stop, enabled) { details = index }
            }
        }
        if (addSpot != null) {
            Box(Modifier.padding(top = if (dayCards) 6.dp else if (editingTrip) 14.dp else 0.dp)) {
                AddVisitButton(day, addSpot, enabled, secondary = !itinerary, dayCards = dayCards)
            }
        }
        if (itinerary && duplicate != null && visits.isNotEmpty()) {
            val order = manageVisits ?: { organize = true }
            val allowOrder = (movable || manageVisits != null) && enabled
            if (dayCards) Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloopelCompactAction(s(Res.string.travel_move), enabled = allowOrder, outlined = true, onClick = order)
                FloopelCompactAction(s(Res.string.travel_day_duplicate), enabled = enabled, outlined = true, onClick = duplicate)
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloopelButton(s(Res.string.journal_manage_stops), order, Modifier.weight(1f),
                    enabled = allowOrder, secondary = true, inset = false)
                FloopelButton(s(Res.string.travel_day_duplicate), duplicate, Modifier.weight(1f),
                    enabled = enabled, secondary = true, inset = false)
            }
        }
    }
    if (!enabled) return
    details?.let { index -> visits.getOrNull(index)?.let { visit ->
        VisitDetailsSheet(visit, cards[visit.spotId]?.title ?: visit.label, zone, { details = null }) { updated ->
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
internal fun AddVisitButton(day: Int, addSpot: () -> Unit, enabled: Boolean, secondary: Boolean, dayCards: Boolean = false) {
    val label = s(Res.string.travel_add_visit, day + 1)
    val target = Modifier.fillMaxWidth().testTag("travel-add-spot")
    if (dayCards) FloopelCompactButton(label, addSpot, target, enabled)
    else FloopelButton(label, addSpot, target, enabled = enabled, secondary = secondary,
        inset = false, leadingIcon = { TravelPlus() })
}

@Composable
internal fun OrderTimelineVisit(visit: OwnedStop, entry: CatalogEntry?, name: String, last: Boolean = false, reviewing: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = if (reviewing) 98.dp else if (last) 110.dp else 112.dp)) {
        Text(com.floopel.feature.traveler.presentation.itinerary.visitClockLabel(visit.arriveTime),
            Modifier.width(58.dp).padding(top = if (reviewing) 13.dp else 18.dp), style = MaterialTheme.typography.labelLarge,
            color = colors.primary, fontSize = 15.sp, lineHeight = 20.sp)
        Box(Modifier.fillMaxHeight().width(18.dp), contentAlignment = Alignment.TopCenter) {
            if (reviewing) {
                Spacer(Modifier.fillMaxSize().drawBehind {
                    val extension = 6.dp.toPx()
                    drawLine(colors.primaryContainer, Offset(center.x, -extension),
                        Offset(center.x, size.height + extension), strokeWidth = 2.dp.toPx())
                })
            } else VerticalDivider(Modifier.fillMaxHeight(), thickness = 2.dp, color = colors.primaryContainer)
            Spacer(Modifier.padding(top = if (reviewing) 14.dp else 21.dp).size(18.dp)
                .background(if (reviewing) colors.primaryContainer else colors.surface, CircleShape)
                .border(5.dp, colors.primary, CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        VisitThumb(entry, Modifier.padding(top = if (reviewing) 7.dp else 13.dp).size(74.dp, 80.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp, top = if (reviewing) 15.dp else 21.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Body(visit.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }
                ?: s(Res.string.travel_duration_missing))
        }
    }
}

@Composable
internal fun OrderSheet(schedule: TripSchedule, selected: Int, cards: Map<String, CatalogEntry>, start: String,
    close: () -> Unit, removeVisit: ((OwnedStop) -> Unit)? = null,
    editArrival: ((OwnedStop) -> Unit)? = null,
    duplicateDay: ((Int) -> Unit)? = null,
    backHandler: (@Composable (Boolean, () -> Unit) -> Unit)? = null,
    apply: (TripSchedule, Int) -> Unit) {
    var working by remember(schedule) { mutableStateOf(schedule) }
    var focus by remember { mutableIntStateOf(selected) }
    var failed by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Place?>(null) }
    val board = remember(working) { DragBoard() }
    fun move(from: Place, to: Place) {
        moving = null
        val result = if (from.position < 0) working.moveDay(from.day, to.day)
            else working.move(from.day, from.position, to.day, to.position.takeIf { it >= 0 }, keepVisitTime = start.isEmpty())
        failed = result == null
        if (result != null) { working = result; focus = to.day }
    }
    val conflict = remember(working, schedule, editArrival != null) {
        if (editArrival != null) working.arrivalConflictAfter(schedule) else null
    }
    if (conflict != null && editArrival != null) {
        val (dayIndex, conflictingStop) = conflict
        val undo = { working = schedule; focus = selected }
        backHandler?.invoke(true, undo)
        Column(Modifier.fillMaxSize().testTag("itinerary-order-review")) {
            JournalToolbar(s(Res.string.visit_order_changed), undo)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(s(Res.string.day, dayIndex + 1), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, lineHeightStyle = FloopelCatalogTypography.metadata.lineHeightStyle))
                working.days[dayIndex].visits.forEachIndexed { index, visit ->
                    val place = Place(dayIndex, index)
                    val card = cards[visit.spotId]
                    val name = card?.title?.takeIf { it.isNotBlank() } ?: visit.label
                    Grip(place, board, true, name, { editArrival(visit) },
                        timeline = { OrderTimelineVisit(visit, card, name, reviewing = true) },
                        modifier = Modifier.fillMaxWidth().dropZone(place, board)) { move(place, it) }
                }
                StatusMessage(s(Res.string.visit_order_clock_warning), letterSpacing = (-0.18).sp,
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated)
                FloopelButton(s(Res.string.visit_order_restore), close,
                    Modifier.fillMaxWidth().testTag("order-restore-clock"), inset = false)
                FloopelButton(s(Res.string.visit_order_change_time), { editArrival(conflictingStop) },
                    Modifier.fillMaxWidth().testTag("order-change-time"), inset = false, secondary = true)
                FloopelButton(s(Res.string.visit_order_confirm), { apply(working, dayIndex) },
                    Modifier.fillMaxWidth().testTag("itinerary-order-save"), inset = false)
            }
        }
        return
    }
    val content: @Composable ColumnScope.() -> Unit = {
        if (removeVisit != null) {
            Text(s(Res.string.journal_order_title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
                    lineHeightStyle = FloopelCatalogTypography.metadata.lineHeightStyle))
        } else Body(s(if (start.isEmpty()) Res.string.journal_order_hint else Res.string.travel_drag_hint))
        if (failed) Text(s(Res.string.travel_drag_error), color = MaterialTheme.colorScheme.error)
        working.days.forEachIndexed { index, day ->
            val label = s(Res.string.day, index + 1)
            val place = Place(index)
            if (removeVisit == null || working.days.size > 1) Row(Modifier.fillMaxWidth().dropZone(place, board).background(MaterialTheme.colorScheme.surfaceContainerLow,
                FloopelShape.media).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (working.days.size > 1) Grip(place, board, true, label, { moving = place }) { move(place, it) }
                Text(listOf(label, if (start.isEmpty()) day.title else dayLabel(start, index))
                    .filter(String::isNotBlank).joinToString(" · "), Modifier.weight(1f).padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleSmall)
                Body(s(Res.string.spot_total, day.visits.size))
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (removeVisit == null) 8.dp else 0.dp)) {
                day.visits.forEachIndexed { position, visit ->
                    val entry = cards[visit.spotId]
                    val name = entry?.title?.takeIf(String::isNotBlank) ?: visit.label
                    val item = Place(index, position)
                    Row(Modifier.fillMaxWidth().dropZone(item, board).background(MaterialTheme.colorScheme.surface),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (removeVisit == null) {
                            Grip(item, board, true, name, { moving = item }) { move(item, it) }
                            VisitThumb(entry)
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Body(visit.arriveTime)
                        } else {
                            Grip(item, board, day.visits.size > 1 || working.days.size > 1, name, { moving = item },
                                timeline = { OrderTimelineVisit(visit, entry, name, last = position == day.visits.lastIndex) },
                                modifier = Modifier.weight(1f)
                            ) { move(item, it) }
                        }
                    }
                }
            }
            // Removal operates on a saved visit. Finish or discard a pending reorder first.
            if (removeVisit != null && working == schedule && day.visits.isNotEmpty()) {
                val counts = day.visits.groupingBy { it.spotId }.eachCount()
                val pair = day.visits.size == 2 && duplicateDay != null && day.visits.all { it.id.isNotBlank() }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val positions = if (pair) day.visits.indices.reversed() else day.visits.indices
                    for (position in positions) {
                        val visit = day.visits[position]
                        if (visit.id.isNotBlank()) {
                            val name = cards[visit.spotId]?.title?.takeIf(String::isNotBlank) ?: visit.label
                            val suffix = if (counts[visit.spotId] == 1) "" else " · " + s(Res.string.stop_order) + " " + (position + 1)
                            val target = Place(index, position)
                            val toTop = pair && position == 1
                            val actionName = if (toTop && suffix.isEmpty()) {
                                val other = day.visits.first()
                                compactOrderTarget(name, cards[other.spotId]?.title?.takeIf(String::isNotBlank) ?: other.label)
                            } else name
                            if (pair) {
                                val moveLabel = if (toTop) Res.string.journal_move_top else Res.string.journal_move_named
                                val fullMoveLabel = s(moveLabel, name + suffix)
                                FloopelButton(s(moveLabel, actionName + suffix),
                                    { if (toTop) move(target, Place(index, 0)) else moving = target },
                                    Modifier.fillMaxWidth().testTag("order-move-${visit.id}").semantics {
                                        if (actionName != name) contentDescription = fullMoveLabel
                                    }, secondary = !toTop, inset = false)
                            }
                            val removeLabel = s(Res.string.journal_remove_named, name) + suffix
                            val removeTag = Modifier.testTag("order-remove-${visit.id}")
                            if (toTop && duplicateDay != null) {
                                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton({ removeVisit(visit) }, removeTag.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                                        .semantics { if (actionName != name) contentDescription = removeLabel },
                                        shape = FloopelShape.action, contentPadding = PaddingValues(8.dp, 4.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer)) {
                                        Text(s(Res.string.journal_remove_named, actionName) + suffix, color = MaterialTheme.colorScheme.primary,
                                            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    }
                                    FloopelButton(s(Res.string.travel_day_duplicate), { duplicateDay(index) },
                                        Modifier.weight(1f).fillMaxHeight().testTag("order-duplicate-$index"), secondary = true, inset = false)
                                }
                            } else {
                                FloopelButton(removeLabel, { removeVisit(visit) }, removeTag.fillMaxWidth(), secondary = true, inset = false)
                            }
                        }
                    }
                }
            }
        }
    }
    if (removeVisit == null) {
        TravelSheet(s(Res.string.travel_move), close, footer = {
            FloopelButton(s(Res.string.save), { apply(working, focus) }, Modifier.fillMaxWidth())
        }, content = content)
    } else {
        Column(Modifier.fillMaxSize().testTag("itinerary-order")) {
            JournalToolbar(s(Res.string.travel_move), close)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
            if (working != schedule) FloopelButton(s(Res.string.save), { apply(working, focus) },
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth()
                    .testTag("itinerary-order-save"), inset = false)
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
