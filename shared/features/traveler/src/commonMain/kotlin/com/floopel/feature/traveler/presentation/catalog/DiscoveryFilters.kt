package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.*
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringArrayResource

@Composable
internal fun DiscoveryFilterChips(state: TravelerState, model: TravelerViewModel, dates: Boolean) {
    val filter = state.discoveryFilter
    val months = stringArrayResource(Res.array.calendar_months_short)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            FloopelFilterChip(true, model::openDiscoveryLocations,
                { Text(filter.locationName ?: s(if (filter.locationId == null) Res.string.discovery_all_locations else Res.string.discovery_selected_location)) },
                Modifier.testTag("discovery-location-filter"), showSelectionIcon = true)
        }
        if (dates) Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            FloopelFilterChip(filter.fromDate != null, model::openDiscoveryDates,
                { Text(if (filter.fromDate != null && filter.toDate != null) tripCatalogDate(filter.fromDate, filter.toDate, months) else s(Res.string.discovery_all_dates)) },
                Modifier.testTag("discovery-date-filter"), showSelectionIcon = true)
        }
    }
}

@Composable
internal fun DiscoveryLocationPicker(state: TravelerState, model: TravelerViewModel) {
    TravelerSheet(s(Res.string.location_search_title), model::closeDiscoveryLocations) {
        FloopelSearchField(state.discoveryLocationQuery, model::discoveryLocationQuery,
            s(Res.string.discovery_location_label), Modifier.fillMaxWidth().testTag("discovery-location-query"))
        FloopelRadioRow(state.discoveryFilter.locationId == null, { model.selectDiscoveryLocation(null) }) {
            Text(s(Res.string.discovery_all_locations))
        }
        if (state.discoveryLocationQuery.isBlank()) Body(s(Res.string.discovery_location_hint))
        else LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.discoveryLocationResults.loading) item { LoadingRows() }
            state.discoveryLocationResults.failure?.let { item { ErrorPanel(it, model::loadDiscoveryLocations) } }
            if (state.discoveryLocationResults.value?.isEmpty() == true) item { EmptyContent() }
            items(state.discoveryLocationResults.value.orEmpty(), key = { it.id }) { location ->
                FloopelRadioRow(state.discoveryFilter.locationId == location.id, { model.selectDiscoveryLocation(location) }) {
                    Column {
                        Text(location.title, style = MaterialTheme.typography.titleSmall)
                        if (location.ancestors.isNotEmpty()) Body(location.ancestors.joinToString(" · ") { it.name })
                    }
                }
            }
        }
    }
}

internal fun dateMillis(value: String?): Long? = value?.let { runCatching { LocalDate.parse(it).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() }.getOrNull() }
internal fun dateFromMillis(value: Long?): String? = value?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date.toString() }

@Composable
internal fun DiscoveryDateFilter(state: TravelerState, model: TravelerViewModel) {
    val filter = state.discoveryFilter
    com.floopel.feature.traveler.presentation.trip.TripTravelCalendar(
        filter.fromDate.orEmpty(), filter.toDate.orEmpty(), TimeZone.currentSystemDefault().id,
        model::closeDiscoveryDates, discovery = true,
        clear = if (filter.fromDate == null) null else { { model.selectDiscoveryDates(null, null) } },
    ) { from, to -> model.selectDiscoveryDates(from, to) }
}
