package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.presentation.trip.dayTotal
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Shared cover and route for the curated and public readers in Jurnal Jogja 04. */
@Composable
internal fun ItineraryCover(
    title: String,
    image: String?,
    locations: List<LocationReference>,
    days: Int?,
    count: Int,
    publication: Boolean,
    curated: Boolean = false,
) {
    val area = locations.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" · ")
    val summary = if (publication) {
        if (days != null) itinerarySummary(days, count) else s(Res.string.spot_total, count)
    } else {
        listOfNotNull(days?.let { dayTotal(it) }, s(Res.string.journal_places, count),
            area.takeIf(String::isNotEmpty)).joinToString("  ·  ")
    }
    Box(Modifier.fillMaxWidth().testTag("itinerary-cover")) {
        Media(image, Modifier.matchParentSize(), placeholderIcon = FloopelIcons.CollectionsBookmark)
        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color(0x220D102C), .4f to Color(0x440D102C), 1f to Color(0xF50D102C))))
        Column(Modifier.fillMaxWidth().heightIn(min = if (publication) 260.dp else 284.dp)
            .padding(horizontal = if (publication) 16.dp else 20.dp)
            .padding(top = 14.dp, bottom = if (publication) 17.dp else 36.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 56.dp), contentAlignment = Alignment.TopEnd) {
                if (publication) Text(summary, Modifier.background(Color(0xCC0D102C), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp), color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp))
            }
            Column {
                if (curated) Text(s(Res.string.feed_curated).uppercase(), Modifier.padding(bottom = 4.dp), color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold))
                Text(title, Modifier.semantics { heading() }, color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.792).sp))
                if (!publication || area.isNotEmpty()) Row(Modifier.padding(top = if (publication) 6.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (publication) JournalIcon("feed_pin", 16.dp, Color.White)
                    Text(if (publication) area else summary, color = Color.White,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp))
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.ItineraryBack(model: TravelerViewModel, enabled: Boolean) {
    FloopelNavigationIconButton(model::back, Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 14.dp)
        .size(48.dp).testTag("itinerary-back"), enabled = enabled, color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary) {
        JournalIcon("nav_back", 24.dp, description = s(Res.string.back))
    }
}

@Composable
internal fun RouteHeading(title: String) {
    Text(title, Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp))
}

@Composable
internal fun CatalogItineraryScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.detail
    val plan = read.value
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("catalog-itinerary-content"),
            contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (plan == null) item {
                if (read.loading) CatalogDetailLoading(284.dp, fullBleed = true) else Spacer(Modifier.height(64.dp))
            }
            if (plan != null) item(key = "cover") {
                ItineraryCover(plan.title, plan.coverUrl, plan.locations, plan.itineraryDays, plan.itineraryStops.size,
                    publication = false, curated = plan.isCurated)
            }
            read.failure?.let { item { ErrorPanel(it, model::refresh) } }
            if (plan != null) {
                plan.subtitle?.takeIf(String::isNotBlank)?.let { description ->
                    item { Text(description, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp)) }
                }
                item { RouteHeading(s(Res.string.travel_route_title)) }
                if (plan.itineraryStops.isEmpty()) item { Text(s(Res.string.itinerary_empty), Modifier.padding(horizontal = 20.dp)) }
                val days = plan.itineraryStops.sortedWith(compareBy(PublicItineraryStop::day, PublicItineraryStop::position)).groupBy { it.day }
                val finalDay = days.keys.lastOrNull()
                days.forEach { (day, stops) ->
                    val title = plan.itineraryDayTitles[day]
                    if (title != null || (plan.itineraryDays ?: days.size) > 1 || days.size > 1 || day != 1) item(key = "day-$day") {
                        RouteHeading(listOfNotNull(s(Res.string.day, day), title).joinToString(" · "))
                    }
                    itemsIndexed(stops, key = { _, stop -> "stop-${stop.id}" }) { index, stop ->
                        val lastStop = day == finalDay && index == stops.lastIndex
                        PublishedStop(stop, index + 1, Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp,
                            bottom = if (lastStop) 0.dp else 2.dp)
                            .testTag("catalog-itinerary-stop-${stop.id}"), publication = false) { model.openEntry(stop.spot) }
                    }
                }
                item(key = "actions") {
                    val ready = !state.busy && read.failure == null && !read.loading
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (plan.isCurated) FloopelButton(s(Res.string.journal_all_curated), model::openCuratedCommunity,
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("catalog-itinerary-all"), enabled = !state.busy,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary))
                        if (plan.allowClone == true) {
                            FloopelButton(s(Res.string.journal_allow_copy), { model.cloneCuratedPlan(plan) },
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("catalog-itinerary-copy"), enabled = ready)
                        }
                        ItineraryDiscussion(plan.commentCount, enabled = ready && model.commentsAvailable,
                            inset = true, open = model::openReaderComments)
                        if (model.itineraryReportsAvailable) FloopelButton(s(Res.string.itinerary_report_action), model::openItineraryReport,
                            Modifier.fillMaxWidth().heightIn(min = 56.dp), secondary = true, enabled = ready)
                    }
                }
            }
        }
        ItineraryBack(model, !state.busy)
    }
}

@Composable
internal fun PublishedStop(stop: PublicItineraryStop, number: Int, modifier: Modifier, publication: Boolean, open: () -> Unit) {
    val place = stop.spot
    val time = stop.arriveTime?.takeIf(String::isNotBlank)?.take(5)?.replace(':', '.')
    val marker = if (publication && time != null) time else number.toString().padStart(2, '0')
    Column(modifier.fillMaxWidth()) {
        Surface(open, Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Media(place.coverUrl, Modifier.size(if (publication) 80.dp else 78.dp, if (publication) 76.dp else 74.dp)
                    .clip(RoundedCornerShape(14.dp)), placeholderIcon = FloopelIcons.NearMe)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("$marker · ${place.title}", style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (publication) 18.sp else 17.sp, lineHeight = if (publication) 24.sp else 23.sp,
                        fontWeight = if (publication) FontWeight.Bold else FontWeight.SemiBold,
                        letterSpacing = if (publication) (-0.27).sp else (-0.2).sp))
                    val region = place.locationName?.takeIf(String::isNotBlank)
                        ?: place.locations.firstOrNull()?.name?.takeIf(String::isNotBlank)
                    val meta = listOfNotNull(region, time?.takeUnless { publication },
                        stop.durationMinutes?.let { s(Res.string.journal_duration, it) }).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (publication) 15.sp else 14.sp,
                            lineHeight = if (publication) 20.sp else 19.sp))
                }
                Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp),
                    tint = if (publication) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
            }
        }
        listOfNotNull(stop.note, stop.tips, stop.travelNote).filter(String::isNotBlank).forEach { Body(it) }
    }
}
