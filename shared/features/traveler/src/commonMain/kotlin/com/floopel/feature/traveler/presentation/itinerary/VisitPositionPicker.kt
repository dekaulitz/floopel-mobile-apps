package com.floopel.feature.traveler.presentation.itinerary

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.trip.*
import com.floopel.feature.traveler.resources.*

/** Moving in this preview only changes the draft. Saving stays with the visit editor. */
@Composable
internal fun VisitPositionPicker(
    detail: OwnedItineraryDetail, visit: OwnedStop, day: Int, order: Int, cards: Map<String, CatalogEntry>,
    enabled: Boolean, cancel: () -> Unit, choose: (Int, Int) -> Unit,
) {
    val plan = remember(detail, visit, day, order) {
        val original = detail.schedule()
        original.placeVisit(visit, day - 1, order - 1) ?: original
    }
    val board = remember(plan) { DragBoard() }
    val scroll = rememberScrollState()
    val fallback = s(Res.string.stop_spot_fallback)
    val title = stopPreview(visit, cards[visit.spotId], fallback).title
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    fun pick(target: Place) {
        if (enabled) choose(target.day + 1, target.position + 1)
    }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    // Keep the dragged visit under the pointer while reaching days outside the viewport.
    LaunchedEffect(board.dragging, viewport) {
        if (board.dragging == null || viewport.isEmpty) return@LaunchedEffect
        val edge = with(density) { 48.dp.toPx() }
        while (board.dragging != null) {
            withFrameNanos { }
            val y = board.pointer.y
            val distance = when {
                y < viewport.top + edge -> y - viewport.top - edge
                y > viewport.bottom - edge -> y - viewport.bottom + edge
                else -> 0f
            }
            if (distance != 0f) {
                board.scrolled += scroll.scrollBy(distance.coerceIn(-edge, edge) / 6)
                board.dragTo(board.pointer)
            }
        }
    }
    Column(Modifier.fillMaxSize().testTag("visit-positions").onGloballyPositioned { viewport = it.boundsInRoot() }
        .verticalScroll(scroll).padding(horizontal = FloopelSpace.gutter, vertical = FloopelSpace.medium),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val metadata = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
            letterSpacing = (-0.21).sp, lineHeightStyle = itineraryLines)
        val headingStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 23.sp,
            fontWeight = FontWeight.SemiBold, lineHeightStyle = itineraryLines)
        Text(s(Res.string.journal_pick_hint, title), Modifier.padding(bottom = 14.dp), style = metadata, color = muted)
        plan.days.forEachIndexed { index, group ->
            // Existing visits to the same Spot are independent stops. Only moving to a
            // different day can introduce an additional occurrence there.
            val duplicate = index + 1 != visit.day && group.visits.any { it.spotId == visit.spotId && it.id != visit.id }
            val allowed = enabled && !duplicate
            val dayLabel = listOf(s(Res.string.day, index + 1), group.title).filter(String::isNotBlank).joinToString(" · ")
            Column(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(dayLabel, Modifier.semantics { heading() }, style = headingStyle)
                Text(s(Res.string.spot_total, group.visits.size), style = metadata, color = muted)
                if (duplicate) Text(s(Res.string.travel_day_already), style = MaterialTheme.typography.labelMedium, color = muted)
            }
            group.visits.forEachIndexed { offset, stop ->
                val place = Place(index, offset)
                val selected = stop.id == visit.id
                val entry = stopPreview(stop, cards[stop.spotId], fallback)
                val label = s(Res.string.journal_pick_target, index + 1, offset + 1)
                val timing = listOfNotNull(stop.arriveTime.takeIf(String::isNotBlank)?.replace(':', '.'),
                    stop.durationMinutes?.let { s(Res.string.itinerary_duration_minutes, it) }).joinToString(" · ")
                val colors = MaterialTheme.colorScheme
                val shape = FloopelShape.control
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp)
                    .then(if (allowed) Modifier.dropZone(place, board) else Modifier)
                    .background(if (selected) colors.primaryContainer else colors.surface, shape)
                    .border(1.dp, if (selected) colors.primary else colors.outlineVariant, shape)
                    .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selected && (plan.days.size > 1 || group.visits.size > 1)) {
                        val up = s(Res.string.travel_up)
                        val down = s(Res.string.travel_down)
                        Grip(place, board, allowed, entry.title, { pick(place) },
                            modifier = Modifier.width(48.dp).semantics {
                                if (allowed) customActions = buildList {
                                    if (offset > 0) add(CustomAccessibilityAction(up) { pick(Place(index, offset - 1)); true })
                                    if (offset < group.visits.lastIndex) add(CustomAccessibilityAction(down) { pick(Place(index, offset + 1)); true })
                                }
                            }, drop = ::pick)
                    }
                    Row(Modifier.weight(1f).heightIn(min = 58.dp).testTag("visit-target-$index-$offset")
                        .semantics { stateDescription = label }
                        .selectable(selected, enabled = allowed, role = Role.RadioButton) { pick(place) }
                        .padding(start = if (selected && (plan.days.size > 1 || group.visits.size > 1)) 0.dp else 8.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        VisitThumb(entry, Modifier.size(48.dp, 46.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.title, style = headingStyle)
                            if (timing.isNotEmpty()) Text(timing, style = metadata, color = muted)
                        }
                    }
                }
            }
            if (allowed && index != day - 1) {
                val end = Place(index, group.visits.size)
                val label = s(if (group.visits.isEmpty()) Res.string.journal_drop_day else Res.string.journal_drop_end, index + 1)
                Surface({ pick(end) }, Modifier.fillMaxWidth().heightIn(min = 70.dp).dropZone(end, board)
                    .testTag("visit-end-$index"), shape = FloopelShape.control) {
                    Box(Modifier.drawWithCache {
                        val outline = FloopelShape.control.createOutline(size, layoutDirection, this)
                        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                        // The Surface clips the outer half of the stroke, leaving a 1 dp dashed edge.
                        val stroke = Stroke(2.dp.toPx(), pathEffect = dash)
                        onDrawBehind { drawOutline(outline, muted, style = stroke) }
                    }.padding(8.dp), contentAlignment = Alignment.Center) { Text(label, color = muted) }
                }
            }
        }
        FloopelButton(s(Res.string.cancel), cancel, Modifier.fillMaxWidth().padding(top = 6.dp)
            .testTag("visit-position-cancel"), secondary = true, inset = false)
    }
}
