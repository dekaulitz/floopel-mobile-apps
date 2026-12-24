package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

/** Curated reader: Community's Figma prototype targets 276:5962. Root owns toolbar/insets. */
@Composable
internal fun CatalogItineraryScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.detail
    val plan = read.value
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("catalog-itinerary-content"),
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (read.loading) item { LoadingRows(if (read.value == null) 3 else 1) }
            read.failure?.let { item { ErrorPanel(it, model::refresh) } }
            if (plan != null) {
                item(key = "cover") { Media(plan.coverUrl,
                    Modifier.fillMaxWidth().height(184.dp).clip(FloopelShape.card), placeholderIcon = FloopelIcons.CollectionsBookmark) }
                item { Text(s(if (plan.isCurated) Res.string.curated_itinerary_type else Res.string.public_itinerary),
                    style = FloopelCatalogTypography.metadata.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary) }
                item { Text(plan.title, Modifier.fillMaxWidth().semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium) }
                if (plan.locations.isNotEmpty()) item { Text(plan.locations.joinToString(" · ") { it.name },
                    style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (plan.isCurated) Text(s(Res.string.app_name), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
                        if (plan.itineraryDays != null && plan.spotCount != null) Text(s(Res.string.catalog_itinerary_summary, plan.itineraryDays, plan.spotCount),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item { ReaderCommentsButton(plan.commentCount, model) }
                plan.subtitle?.takeIf(String::isNotBlank)?.let { description -> item {
                    Text(description, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.6.sp))
                } }
                if (plan.itineraryStops.isEmpty()) item { Text(s(Res.string.itinerary_empty), style = MaterialTheme.typography.bodyLarge) }
                plan.itineraryStops.sortedWith(compareBy(PublicItineraryStop::day, PublicItineraryStop::position)).groupBy { it.day }.forEach { (day, stops) ->
                    item(key = "day-$day") { Text(s(Res.string.day, day), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp)) }
                    items(stops, key = { "stop-${it.id}" }) { stop ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ItineraryStopCard(stop.spot, Modifier.testTag("catalog-itinerary-stop-${stop.id}")) { model.openEntry(stop.spot) }
                            listOfNotNull(stop.note, stop.tips, stop.travelNote).filter(String::isNotBlank).forEach { Body(it, Modifier.padding(horizontal = 12.dp)) }
                        }
                    }
                }
            }
        }
        if (plan?.allowClone == true) Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 16.dp)) {
            FloopelButton(s(Res.string.save_copy), { model.cloneCuratedPlan(plan) }, Modifier.fillMaxWidth().testTag("catalog-itinerary-copy"), enabled = !state.busy)
        }
    }
}

@Composable
private fun ItineraryStopCard(spot: CatalogEntry, modifier: Modifier, open: () -> Unit) {
    val decimal = s(Res.string.catalog_decimal_separator)
    val score = spot.aiReference?.takeUnless { it.suppressed }?.score?.let { catalogScore(it, decimal) }
    val count = spot.commentCount?.takeIf { it >= 0 }
    FloopelDiscoveryCard(spot.title, image = { media ->
        Media(spot.coverUrl, media, description = spot.title, placeholderIcon = FloopelIcons.CollectionsBookmark)
    }, list = true, onClick = open, modifier = modifier.fillMaxWidth(), framed = false,
        category = spot.locationName?.takeIf(String::isNotBlank), listVerticalAlignment = Alignment.Top,
        listImageShape = if (spot.coverUrl.isNullOrBlank()) RectangleShape else FloopelShape.media,
        titleStyle = MaterialTheme.typography.titleSmall.copy(lineHeight = 21.6.sp),
        categoryStyle = FloopelCatalogTypography.metadata.copy(lineHeight = 16.2.sp)) {
        FloopelRatingRow(score ?: s(Res.string.spot_rating_unknown),
            s(Res.string.catalog_comments_label, count?.let { catalogCount(it, decimal) } ?: s(Res.string.spot_rating_unknown)),
            listOfNotNull(score?.let { s(Res.string.reference_rating, it) } ?: s(Res.string.spot_rating_unavailable),
                count?.let { s(Res.string.comments_count, it) }).joinToString(", "), Modifier.fillMaxWidth())
    }
}
