package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.itinerary.visitClockLabel
import com.floopel.feature.traveler.resources.*

@Composable
private fun SourceLabel(label: String) {
    Text(label.uppercase(), color = MaterialTheme.colorScheme.primary, fontSize = 14.sp,
        lineHeight = 19.sp, fontWeight = FontWeight.Normal, letterSpacing = (-.14).sp)
}

@Composable
private fun SourceTitle(title: String, large: Boolean = false) {
    Text(title, fontSize = if (large) 20.sp else 18.sp, lineHeight = 24.sp,
        fontWeight = FontWeight.Bold, letterSpacing = if (large) (-.5).sp else (-.27).sp)
}

@Composable
private fun SourceDescription(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
        lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = (-.15).sp)
}

/** Preview an authorized route. Selecting a different itinerary here never edits the underlying plan. */
@Composable
internal fun ChooseRoute(planner: TripPlanner, editor: RouteEditor, cards: Map<String, CatalogEntry>,
    selected: String?, select: (String) -> Unit, build: () -> Unit, library: () -> Unit, close: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var listing by rememberSaveable { mutableStateOf(false) }
    val plans by produceState<ReadState<List<OwnedItinerary>>>(ReadState(loading = true), reload) {
        value = ReadState(loading = true)
        value = planner.itineraries()
    }
    TravelerFormLayout(contentSpacing = 14.dp,
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp)) {
        ReadContent(plans, { reload++ }, loading = { LoadingRows() }) { all ->
            val useful = all.filter { it.isOwner && it.stops > 0 }
            val item = useful.firstOrNull { it.id == selected } ?: useful.firstOrNull()
            if (item == null) InfoCard(s(Res.string.travel_no_route))
            else key(item.id) {
                var confirm by remember { mutableStateOf(false) }
                val detail by produceState<ReadState<OwnedItineraryDetail>>(ReadState(loading = true), reload) {
                    value = ReadState(loading = true)
                    value = planner.source(item.id)
                }
                val choose = if (useful.size > 1) Modifier.testTag("trip-other-itinerary")
                    .clickable(role = Role.Button, onClickLabel = s(Res.string.trip_route_change)) { listing = true }
                    else Modifier
                Row(Modifier.fillMaxWidth().then(choose), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        SourceLabel(s(Res.string.travel_mine))
                        SourceTitle(item.title, large = true)
                    }
                    if (useful.size > 1) JournalIcon("registration_down", 18.dp, MaterialTheme.colorScheme.primary)
                }
                ReadContent(detail, { reload++ }, loading = { LoadingRows() }) { route ->
                    val days = remember(route) { route.schedule().days }
                    val areas = route.itinerary.locations.map { it.name }.filter(String::isNotBlank).distinct()
                    SourceDescription((listOf(itinerarySummary(days.size, route.stops.size)) + areas).joinToString(" · "))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        days.forEachIndexed { index, day ->
                            if (days.size > 1) PlanHeading(s(Res.string.day, index + 1))
                            day.visits.forEach { visit ->
                                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp),
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    if (visit.arriveTime.isNotBlank()) Text(visitClockLabel(visit.arriveTime),
                                        Modifier.widthIn(min = 48.dp), color = MaterialTheme.colorScheme.primary,
                                        fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                                    Media(cards[visit.spotId]?.coverUrl, Modifier.size(52.dp, 48.dp).clip(RoundedCornerShape(10.dp)))
                                    Text(visit.label, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp,
                                        lineHeight = 24.sp, letterSpacing = (-.27).sp)
                                }
                            }
                        }
                    }
                    FloopelButton(if (route.stops.size == 1) s(Res.string.trip_source_one)
                        else s(Res.string.trip_source_use, route.stops.size), {
                        val previous = editor.schedule.source
                        if (previous != null && previous.itinerary.id != item.id && previous.schedule().days != editor.schedule.days)
                            confirm = true
                        else { editor.choose(route); close() }
                    }, Modifier.fillMaxWidth().testTag("trip-use-itinerary"), inset = false)
                    if (confirm) TravelSheet(s(Res.string.travel_switch), { confirm = false }) {
                        Body(s(Res.string.travel_switch_warning))
                        FloopelButton(s(Res.string.travel_change), { editor.choose(route); close() }, Modifier.fillMaxWidth())
                        FloopelButton(s(Res.string.cancel), { confirm = false }, Modifier.fillMaxWidth(), secondary = true)
                    }
                }
                if (useful.size > 1) {
                    if (listing) TravelSheet(s(Res.string.travel_mine), { listing = false }) {
                        var search by rememberSaveable { mutableStateOf("") }
                        if (useful.size >= 7) FloopelSearchField(search, { search = it }, s(Res.string.search_route),
                            Modifier.fillMaxWidth().testTag("source-search"))
                        val options = useful.filter { it.title.contains(search.trim(), ignoreCase = true) }
                        if (options.isEmpty()) EmptyContent()
                        options.forEach { plan ->
                            ActionRow(plan.title, itinerarySummary(plan.days, plan.stops),
                                onClick = { select(plan.id); listing = false }, leading = {
                                    Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.size(68.dp).clip(FloopelShape.publicationCover))
                                })
                        }
                    }
                }
            }
        }
        editor.previous?.let { old ->
            FloopelButton(s(Res.string.travel_resume), { editor.choose(old); close() }, Modifier.fillMaxWidth(), secondary = true)
        }
        HorizontalDivider()
        SourceTitle(s(Res.string.trip_source_personal))
        SourceDescription(s(Res.string.trip_source_intro))
        FloopelButton(s(Res.string.trip_source_create), build, Modifier.fillMaxWidth().testTag("trip-route-build"), secondary = true, inset = false)
        FloopelButton(s(Res.string.trip_source_list), library, Modifier.fillMaxWidth().testTag("trip-route-list"), secondary = true, inset = false)
    }
}

/** Build a separate first-day draft. The form takes ownership only after explicit confirmation. */
@Composable
internal fun BuildRoute(planner: TripPlanner, editor: RouteEditor, language: String, close: () -> Unit) {
    var picks by remember { mutableStateOf(listOf<CatalogEntry>()) }
    var times by remember { mutableStateOf(emptyList<String>()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var replacing by remember { mutableStateOf(false) }
    val spots = rememberTripSpots(planner, language)
    val template = remember(picks, times) {
        val visits = mutableListOf<OwnedStop>()
        picks.forEachIndexed { index, item ->
            val time = times.getOrNull(index) ?: insertionTime(visits, index, "")
            visits += OwnedStop("", item.id, item.title, 1, index, arriveTime = time)
        }
        visits.toList()
    }
    val first = times.firstOrNull() ?: insertionTime(emptyList(), 0, "")
    val hours = if (template.isNotEmpty()) template.map { it.arriveTime }
        else listOf(first, times.getOrNull(1) ?: visitTime(minOf(1439, (timeMinutes(first) ?: 0) + 120)))
    val draft = TripSchedule().day(0, template)
    fun applyRoute() {
        editor.choose(null)
        editor.rememberCards(picks)
        editor.change(draft.resize(editor.schedule.days.size), 0)
        close()
    }
    LazyColumn(Modifier.fillMaxSize().testTag("trip-build-list"),
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SourceLabel(s(Res.string.trip_build_order))
                if (picks.isEmpty()) {
                    SourceTitle(s(Res.string.trip_pick_first), large = true)
                    SourceDescription(s(Res.string.trip_pick_another))
                } else picks.forEachIndexed { i, spot ->
                    ActionRow(spot.title, visitClockLabel(template[i].arriveTime), onClick = { editing = i })
                }
                HorizontalDivider()
                SourceTitle(s(Res.string.trip_pick_title))
                SourceDescription(s(Res.string.trip_pick_explain))
                if (spots.query.isNotEmpty() || spots.rows.size > 6 || spots.more)
                    FloopelSearchField(spots.query, spots::search, s(Res.string.spot_search),
                        Modifier.fillMaxWidth().testTag("travel-spot-search"))
            }
        }
        items(spots.rows, key = { it.id }) { spot ->
            val position = picks.indexOfFirst { it.id == spot.id }
            FloopelButton(if (position < 0) spot.title else "${position + 1} · ${spot.title}", {
                picks = if (position < 0) picks + spot else picks.filterNot { it.id == spot.id }
            }, Modifier.fillMaxWidth().semantics { selected = position >= 0 }.testTag("trip-pick-" + spot.id),
                secondary = position < 0, inset = false)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (spots.loading) LoadingRows(2)
                spots.failure?.let { ErrorPanel(it, spots::retry) }
                if (!spots.loading && spots.failure == null) {
                    if (spots.rows.isEmpty()) EmptyContent()
                    if (spots.more) FloopelButton(s(Res.string.trip_more_spots), spots::next,
                        Modifier.fillMaxWidth(), secondary = true, inset = false)
                }
                val labels = hours.map { visitClockLabel(it) }
                val summary = if (labels.size == 2) s(Res.string.trip_clock_pair, labels[0], labels[1])
                    else labels.joinToString(" · ")
                SourceTitle(s(Res.string.travel_clock) + " · " + summary)
                FloopelButton(s(Res.string.trip_clock_edit), { editing = 0 },
                    Modifier.fillMaxWidth().testTag("trip-route-clock"), secondary = true, inset = false)
                if (picks.isNotEmpty()) {
                    if (draft.invalidDay >= 0) InfoCard(s(Res.string.travel_clock_error, 1))
                    FloopelButton(s(Res.string.trip_route_clear), { picks = emptyList(); times = emptyList() },
                        Modifier.fillMaxWidth().testTag("trip-route-clear"), secondary = true, inset = false)
                    FloopelButton(s(Res.string.trip_route_accept), {
                        if (editor.hasCustomVisits) replacing = true else applyRoute()
                    }, Modifier.fillMaxWidth().testTag("trip-route-confirm"), enabled = draft.invalidDay < 0, inset = false)
                }
            }
        }
    }
    editing?.let { index ->
        key(index) { VisitTimeSheet(template.getOrNull(index)?.label ?: s(Res.string.trip_visit_order, index + 1),
            hours[index], { editing = null }) { time ->
            times = hours.toMutableList().apply { this[index] = time }
            editing = if (picks.isEmpty() && index == 0) 1 else null
        } }
    }
    if (replacing) TravelSheet(s(Res.string.trip_route_overwrite), { replacing = false }) {
        Body(s(Res.string.trip_route_overwrite_hint))
        FloopelButton(s(Res.string.travel_change), ::applyRoute, Modifier.fillMaxWidth())
        FloopelButton(s(Res.string.cancel), { replacing = false }, Modifier.fillMaxWidth(), secondary = true)
    }
}
