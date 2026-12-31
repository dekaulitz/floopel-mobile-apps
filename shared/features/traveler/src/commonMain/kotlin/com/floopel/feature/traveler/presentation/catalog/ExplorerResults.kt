package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.floopel.feature.traveler.presentation.search.CategoryPicker
import com.floopel.feature.traveler.presentation.search.SearchFilterControl
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.*
import com.floopel.feature.traveler.presentation.quest.currentQuestCover
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDate

/** 04, 2361:82537–82615. Reuse the area-scoped catalog reads and their own paging rules. */
@Composable
internal fun ExplorerResults(state: TravelerState, model: TravelerViewModel, area: CatalogEntry?, scroll: LazyListState) {
    val route = state.route
    val title = when (route.destination) {
        Destination.OPEN_TRIPS -> Res.string.area_trips
        Destination.QUESTS -> Res.string.area_quests
        else -> if (route.extra == CatalogKind.SPOT.name) Res.string.area_spots else Res.string.area_articles
    }
    var choosingCategory by remember(route) { mutableStateOf(false) }
    if (route.isSpotArea && choosingCategory) {
        CategoryPicker(state.areaCategories, route.areaCategory, { choosingCategory = false }, model::loadAreaCategories) {
            choosingCategory = false
            model.filterAreaSpots(it)
        }
    }
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(title), model::back, showBackSurface = !route.isSpotArea)
        val name = area?.takeIf { it.id == route.id }?.title
        when (route.destination) {
            Destination.OPEN_TRIPS -> {
                val page = state.openTrips.value
                AreaList(scroll, name, s(Res.string.open_trip), state.openTrips, page?.items.orEmpty(),
                    null, page?.nextCursor != null, model, { it.id }) { trip ->
                    val date = LocalDate.parse(trip.startsOn)
                    val meta = listOfNotNull(date.travelerDate(), trip.previewTime(), trip.previewAvailability())
                    val author = trip.organizer.displayName.ifBlank { trip.organizer.username }
                    val start = trip.routePreview?.spotNames?.firstOrNull()?.takeIf(String::isNotBlank)
                    val summary = listOfNotNull(
                        author.takeIf(String::isNotBlank)?.let { s(Res.string.area_with, it) },
                        start?.let { s(Res.string.area_starts_at, it) },
                    )
                    AreaRow(trip.name, trip.banner?.url, trip.previewRoute(), meta.joinToString(" · "),
                        summary.joinToString(" · ")) { model.openTrip(trip.id) }
                }
            }
            Destination.QUESTS -> {
                val page = state.quests.value
                AreaList(scroll, name, s(Res.string.quests), state.quests, page?.items.orEmpty(), page?.total,
                    page != null && page.page < page.totalPages, model, { it.card.id }) { item ->
                    val card = item.card
                    val count = when {
                        item.questionsOnly && item.questionCount == 1 -> s(Res.string.quest_question_single)
                        item.questionsOnly -> s(Res.string.quest_question_many, requireNotNull(item.questionCount))
                        card.activityCount == 1 -> s(Res.string.group_one_activity)
                        else -> s(Res.string.location_activity_count, card.activityCount)
                    }
                    val xp = card.xp?.takeIf { it > 0 }?.let {
                        s(if (item.questionsOnly) Res.string.quest_awarded_xp else Res.string.xp, it)
                    }
                    AreaRow(card.title, currentQuestCover(card.covers)?.url, card.locations.firstOrNull()?.name,
                        listOfNotNull(count, xp).joinToString(" · "), item.description) { model.open(TravelerRoute(Destination.QUEST, card.slug)) }
                }
            }
            else -> {
                val page = state.catalog.value
                val spots = route.extra == CatalogKind.SPOT.name
                AreaList(scroll, name, s(if (spots) Res.string.stop_spot_fallback else Res.string.article_title),
                    state.catalog, page?.items.orEmpty(), page?.total, page != null && page.page < page.totalPages,
                    model, { it.id }, categoryActive = route.isSpotArea && route.areaCategory != null,
                    beforeCount = if (!route.isSpotArea) null else {
                        {
                            SearchFilterControl(s(Res.string.home_search_category),
                                route.areaCategory?.label ?: s(Res.string.home_search_all_categories),
                                "map-category", s(Res.string.home_search_clear_category), route.areaCategory != null,
                                { model.loadAreaCategories(); choosingCategory = true },
                                { model.filterAreaSpots(null) }) {
                                JournalIcon("filter", 20.dp, MaterialTheme.colorScheme.primary)
                            }
                        }
                    }) { entry ->
                    if (spots) {
                        Column(Modifier.fillMaxWidth().testTag("area-spot-${entry.id}").clickable(role = Role.Button) { model.openEntry(entry) }) {
                            SpotPhoto(entry, Modifier.fillMaxWidth().aspectRatio(360f / 164f).clip(RoundedCornerShape(14.dp)),
                                compactRating = true)
                            Column(Modifier.fillMaxWidth().heightIn(min = 59.dp).padding(top = 7.dp)) {
                                val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
                                Text(entry.title, style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lines),
                                    fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.45).sp)
                                val region = listOfNotNull(entry.nearestAreaName(), entry.category).filter(String::isNotBlank)
                                if (region.isNotEmpty()) {
                                    val color = MaterialTheme.colorScheme.onSurfaceVariant
                                    Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        JournalIcon("pin", 13.dp, color)
                                        Text(region.joinToString(" · "), style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                                            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal, color = color)
                                    }
                                }
                            }
                        }
                    } else {
                        val meta = listOfNotNull(s(Res.string.article_story_label), entry.readingTime())
                        val coverage = entry.locations.map { it.name.trim() }.filter(String::isNotEmpty)
                            .distinct().joinToString(" → ").ifEmpty { null }
                        AreaRow(entry.title, entry.coverUrl, coverage,
                            meta.joinToString(" · "), entry.subtitle) { model.openEntry(entry) }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> AreaList(scroll: LazyListState, name: String?, type: String, read: ReadState<*>, rows: List<T>,
    total: Int?, more: Boolean, model: TravelerViewModel, id: (T) -> String,
    categoryActive: Boolean = false, beforeCount: (@Composable () -> Unit)? = null, row: @Composable (T) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag("area-results"), state = scroll,
        contentPadding = PaddingValues(horizontal = FloopelSpace.gutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (beforeCount != null) 14.dp else 20.dp)) {
        if (beforeCount != null) item { beforeCount() }
        // A cursor or a page count is not an item count.
        val count = total ?: rows.size.takeIf { !more && !read.loading && read.failure == null }
        val summary = listOfNotNull(count?.let { "$it $type" }, name).joinToString(" · ")
        if (summary.isNotBlank()) item { RegionLine(summary, maxLines = 2) }
        items(rows, key = id) { item -> row(item) }
        item {
            when {
                read.failure != null -> ErrorPanel(read.failure, model::refresh)
                read.loading -> if (rows.isEmpty()) LoadingRows() else LoadingRows(1)
                more -> FloopelButton(s(Res.string.more), model::more, Modifier.fillMaxWidth().testTag("area-more"))
                rows.isEmpty() && categoryActive -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Body(s(Res.string.area_category_no_results))
                    TextButton({ model.filterAreaSpots(null) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(s(Res.string.market_clear))
                    }
                }
                rows.isEmpty() -> Body(s(Res.string.area_no_results))
            }
        }
    }
}

@Composable
private fun AreaRow(title: String, image: String?, place: String?, meta: String, text: String?, open: () -> Unit) {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (!image.isNullOrBlank()) {
            Box(Modifier.fillMaxWidth().aspectRatio(360f / 162f).clip(RoundedCornerShape(16.dp))) {
                Media(image, Modifier.matchParentSize())
                if (!place.isNullOrBlank()) {
                    val shade = Brush.verticalGradient(0f to Color(0x000E0F28), .58f to Color(0x000E0F28),
                        1f to Color(0xD90E0F28))
                    Box(Modifier.matchParentSize().background(shade))
                    Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 9.dp)
                        .heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        JournalIcon("pin", 14.dp, Color.White)
                        Text(place, style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines),
                            color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-.14).sp,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        } else if (!place.isNullOrBlank()) RegionLine(place, maxLines = 2)
        Text(meta, style = MaterialTheme.typography.labelMedium.copy(lineHeightStyle = lines), letterSpacing = 0.sp, fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = lines),
                fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.45).sp)
            JournalIcon("chevron", 17.dp, MaterialTheme.colorScheme.primary)
        }
        if (!text.isNullOrBlank() && text != title) Text(text, letterSpacing = (-.15).sp,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeightStyle = lines), fontSize = 15.sp, lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
