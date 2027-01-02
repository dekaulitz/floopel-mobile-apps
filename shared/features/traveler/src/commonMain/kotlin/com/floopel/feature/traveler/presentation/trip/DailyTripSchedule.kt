package com.floopel.feature.traveler.presentation.trip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

private val fullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

@Composable
internal fun DailyTripSchedule(planner: TripPlanner, working: RouteEditor, existing: Map<String, CatalogEntry>,
    language: String, zone: String?, enabled: Boolean, save: () -> Unit) {
    val schedule = working.schedule
    val selected = working.selected
    val day = selected + 1
    val visits = schedule.days[selected].visits
    val cards = existing + working.cards
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val body = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.15).sp,
        fontWeight = FontWeight.Normal, lineHeightStyle = fullLine)
    val heading = type.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.27).sp,
        fontWeight = FontWeight.Bold, lineHeightStyle = fullLine)
    var choosing by rememberSaveable { mutableStateOf<Int?>(null) }
    var remove by rememberSaveable { mutableStateOf(false) }
    var manageDay by rememberSaveable(selected) { mutableStateOf(false) }
    val manageLabel = s(Res.string.journal_manage_day, day)
    val addDay = { working.change(schedule.resize(schedule.days.size + 1), schedule.days.size) }
    val months = travelerMonths()
    Column(Modifier.fillMaxSize().testTag("daily-trip").verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val inset = Modifier.padding(horizontal = FloopelSpace.gutter)
        Text(tripCatalogDate(working.start, working.end, months), inset,
            style = type.titleLarge.copy(lineHeight = 24.sp, lineHeightStyle = fullLine), fontWeight = FontWeight.Bold)
        Text(s(Res.string.trip_days_help), inset, style = body, color = colors.onSurfaceVariant)
        val strip = rememberLazyListState()
        LaunchedEffect(selected) {
            if (strip.layoutInfo.visibleItemsInfo.none { it.index == selected && it.offset >= 0 &&
                    it.offset + it.size <= strip.layoutInfo.viewportEndOffset }) strip.scrollToItem(selected)
        }
        LazyRow(Modifier.fillMaxWidth().testTag("daily-day-strip"), state = strip,
            contentPadding = PaddingValues(horizontal = FloopelSpace.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(schedule.days.size + 1) { index ->
                val active = index == selected
                val add = index == schedule.days.size
                Surface(onClick = {
                    when {
                        add -> addDay()
                        active -> manageDay = true
                        else -> working.change(schedule, index)
                    }
                }, enabled = enabled,
                    color = colors.surfaceContainerLow, shape = FloopelShape.publicationCover,
                    border = BorderStroke(1.dp, colors.outlineVariant),
                    modifier = Modifier.width(143.dp).heightIn(min = 68.dp)
                        .testTag(if (add) "daily-add-day" else "daily-day-${index+1}")
                        .semantics {
                            this.selected = active
                            if (active) onClick(label = manageLabel, action = null)
                        }) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text((if (add) "+ " else "") + s(Res.string.day, index + 1), Modifier.weight(1f),
                                style = heading, color = colors.primary)
                            if (active) Spacer(Modifier.size(9.dp).background(colors.primary, CircleShape))
                        }
                        Text(dayLabel(working.start, index), style = body, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        Column(inset.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s(Res.string.day, day) + " · " + dayLabel(working.start, selected), Modifier.weight(1f), style = heading)
                Text(s(if (visits.size == 1) Res.string.trip_one_spot else Res.string.spot_total, visits.size),
                    color = colors.onSurfaceVariant, style = type.bodySmall)
            }
            if (visits.isEmpty()) {
                Text(s(Res.string.trip_days_empty, day), style = body, color = colors.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = colors.outlineVariant)
                    Text(s(Res.string.trip_days_choose, day), style = heading)
                }
                var retry by remember { mutableIntStateOf(0) }
                var options by remember(planner, language) { mutableStateOf<ReadState<CatalogPage>>(ReadState(loading = true)) }
                LaunchedEffect(planner, language, retry) { options = planner.spots("", language, 1) }
                val candidates = options.value?.items.orEmpty().filter { entry ->
                    entry.kind == CatalogKind.SPOT && schedule.stops.none { it.spotId == entry.id }
                }.distinctBy { it.id }.take(2)
                if (options.loading) LoadingTextRows(2)
                options.failure?.let { ErrorPanel(it, { retry++ }) }
                if (candidates.isEmpty() && !options.loading) {
                    FloopelButton(s(Res.string.spot_search), { choosing = -1 },
                        Modifier.fillMaxWidth().testTag("daily-empty-search"), enabled = enabled, secondary = true, inset = false)
                }
                candidates.forEach { item ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("daily-spot-${item.id}")
                        .clickable(enabled, role = Role.Button) {
                            working.rememberCards(listOf(item))
                            working.change(schedule.append(selected, listOf(item)), selected)
                        }.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Media(item.coverUrl, Modifier.size(54.dp, 50.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = heading)
                            item.locationName?.takeIf { it.isNotBlank() }?.let { Text(it, style = body, color = colors.onSurfaceVariant) }
                        }
                        Box(Modifier.size(42.dp, 48.dp), contentAlignment = Alignment.Center) {
                            CompositionLocalProvider(LocalContentColor provides colors.primary) { TravelPlus() }
                        }
                    }
                }
            } else key(selected) {
                TravelDays(schedule, selected, cards, enabled, select = { working.change(schedule, it) },
                    change = working::change, addDay = addDay, addSpot = { choosing = -1 }, start = working.start,
                    zone = zone, replace = { choosing = it }, visitsOnly = true)
            }
            if (schedule.invalidDay >= 0) Text(s(Res.string.travel_clock_error, schedule.invalidDay + 1), color = colors.error)
            FloopelButton(s(Res.string.trip_window_save), save, Modifier.fillMaxWidth().testTag("daily-save"),
                enabled = enabled && schedule.invalidDay < 0, inset = false)
        }
    }
    if (enabled) {
        if (manageDay) TravelSheet(manageLabel, { manageDay = false }) {
            FloopelButton(s(Res.string.spot_search), {
                manageDay = false
                choosing = -1
            }, Modifier.fillMaxWidth().testTag("daily-search"))
            if (schedule.days.size > 1) FloopelButton(s(Res.string.travel_day_remove, day), {
                manageDay = false
                remove = true
            }, Modifier.fillMaxWidth().testTag("daily-remove"), secondary = true)
        }
        choosing?.let { ChooseVisits(planner, working, it, language) { choosing = null } }
        if (remove && schedule.days.size > 1) RemoveDaySheet(schedule, selected, working.start, cards, { remove = false }) { updated, next ->
            remove = false
            working.change(updated, next)
        }
    }
}
