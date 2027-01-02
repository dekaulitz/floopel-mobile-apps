package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.presentation.travelerMonths
import com.floopel.feature.traveler.presentation.travelerDate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.OpenTrip
import com.floopel.feature.traveler.domain.model.OpenTripSchedule
import com.floopel.feature.traveler.presentation.Media
import com.floopel.feature.traveler.presentation.LoadingBlock
import com.floopel.feature.traveler.presentation.LoadingLayout
import com.floopel.feature.traveler.presentation.LoadingLines
import com.floopel.feature.traveler.presentation.ReadValue
import com.floopel.feature.traveler.presentation.ReadState
import com.floopel.feature.traveler.presentation.home.JournalIcon
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.presentation.trip.tripZoneAbbreviation
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.LocalDate

/** Jurnal Jogja 2351:82373. The two public feeds share the same heading and row spacing. */
@Composable
internal fun <P, T> ExplorerPreviewSection(
    key: String, title: String, read: ReadState<P>, all: () -> Unit,
    entries: (P) -> List<T>, loading: @Composable () -> Unit, row: @Composable (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter).testTag("explorer-$key"),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
            Row(Modifier.sizeIn(minWidth = 106.dp, minHeight = 48.dp).testTag("explorer-$key-all")
                .clickable(role = Role.Button, onClickLabel = title, onClick = all),
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(s(Res.string.see_all), color = MaterialTheme.colorScheme.primary,
                    style = FloopelCatalogTypography.sectionAction, fontWeight = FontWeight.Bold)
                JournalIcon("chevron", 16.dp, MaterialTheme.colorScheme.primary)
            }
        }
        ReadValue(read, loading = loading) { page ->
            entries(page).take(ExplorerPreviewCount).forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                row(item)
            }
        }
    }
}

@Composable
internal fun ExplorerPreviewRow(
    tag: String, title: String, height: Dp, open: () -> Unit, leading: @Composable () -> Unit,
    subtitle: String?, status: String? = null, marker: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = height).testTag(tag).clickable(role = Role.Button, onClick = open),
        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (status == null) 4.dp else 3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                fontSize = if (marker) 17.sp else 15.sp, lineHeight = if (marker) 23.sp else 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = FloopelCatalogTypography.sectionAction, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (status != null) Text(status, color = MaterialTheme.colorScheme.primary,
                style = FloopelCatalogTypography.sectionAction, fontWeight = FontWeight.Bold)
        }
        JournalIcon("chevron", 17.dp, MaterialTheme.colorScheme.primary)
    }
}

internal fun OpenTrip.previewRoute() = routePreview?.spotNames?.joinToString(" → ")
        ?: previewSpot?.spot?.title ?: locations.joinToString(" · ") { it.name }

internal fun OpenTrip.previewTime() = routePreview?.firstArriveTime?.let { it.replace(':', '.') + " " + tripZoneAbbreviation(timezone) }

@Composable
internal fun OpenTrip.previewAvailability() = when {
        schedule == OpenTripSchedule.ENDED || schedule == OpenTripSchedule.UNAVAILABLE ||
            applyUnavailableReason in setOf("trip_closed", "schedule_ended", "trip_unavailable") -> s(Res.string.trip_registration_unavailable)
        applyUnavailableReason == "registration_closed" -> s(Res.string.trip_registration_closed)
        applyUnavailableReason == "registration_not_open" -> s(Res.string.trip_registration_not_open)
        applyUnavailableReason == "pending_application" -> s(Res.string.trip_registration_pending)
        remainingParticipants == 0 || applyUnavailableReason == "full" -> s(Res.string.trip_registration_full)
        else -> s(Res.string.home_left, remainingParticipants)
    }

@Composable
internal fun ExplorerTripRow(trip: OpenTrip, open: () -> Unit) {
    val day = LocalDate.parse(trip.startsOn)
    val dateDescription = day.travelerDate()
    val month = travelerMonths()[day.month.ordinal].uppercase()
    val stops = trip.previewRoute()
    val time = trip.previewTime()
    val availability = trip.previewAvailability()
    ExplorerPreviewRow("explorer-trip-${trip.id}", trip.name, 78.dp, open, leading = {
        Column(Modifier.sizeIn(minWidth = 52.dp, minHeight = 60.dp).testTag("explorer-calendar-${trip.id}")
        .clearAndSetSemantics { contentDescription = dateDescription }
            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(day.day.toString(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
                fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
            Text(month, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }, subtitle = stops, status = listOfNotNull(time, availability).joinToString(" · "))
}

@Composable
internal fun CatalogEntry.readingTime() = story?.readingMinutes?.takeIf { it > 0 }?.let { s(Res.string.home_time, it) }

@Composable
internal fun ExplorerArticleRow(article: CatalogEntry, open: () -> Unit) {
    val minutes = article.readingTime()
    ExplorerPreviewRow("explorer-article-${article.id}", article.title, 76.dp, open, leading = {
        Media(article.coverUrl, Modifier.size(90.dp, 70.dp).testTag("explorer-article-cover-${article.id}").clip(RoundedCornerShape(12.dp)))
    }, subtitle = listOfNotNull(s(Res.string.article_story_label), minutes).joinToString(" · "))
}

@Composable
internal fun ExplorerRowsLoading(trips: Boolean, heading: Boolean = false) {
    LoadingLayout { phase ->
        if (heading) LoadingBlock(Modifier.padding(top = 10.dp, bottom = 22.dp).width(124.dp).height(22.dp), phase)
        repeat(2) { index ->
            if (index > 0) HorizontalDivider(
                Modifier.padding(vertical = if (heading) 14.dp else 0.dp),
                color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().height(if (trips) 78.dp else 76.dp),
                horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium),
                verticalAlignment = Alignment.CenterVertically) {
                LoadingBlock(if (trips) Modifier.size(52.dp, 60.dp) else Modifier.size(90.dp, 70.dp), phase)
                LoadingLines(phase, metadata = trips)
                Spacer(Modifier.width(17.dp))
            }
        }
    }
}
