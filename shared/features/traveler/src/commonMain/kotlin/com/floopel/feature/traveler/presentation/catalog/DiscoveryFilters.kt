package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.datetime.*
import kotlin.time.Instant

@Composable
internal fun DiscoveryLocationPicker(state: TravelerState, model: TravelerViewModel) {
    TravelerSheet(s(Res.string.location_search_title), model::closeDiscoveryLocations) {
        FloopelSearchField(state.discoveryLocationQuery, model::discoveryLocationQuery,
            s(Res.string.discovery_location_label), Modifier.fillMaxWidth().testTag("discovery-location-query"))
        state.marketDraft?.let { draft ->
            FloopelSearchField(draft.query, model::marketQuery, s(Res.string.market_title_query),
                Modifier.fillMaxWidth().testTag("catalog-search"))
        }
        val filter = state.marketDraft?.filter ?: state.discoveryFilter
        FloopelRadioRow(filter.locationId == null, afterSheetHide { model.selectDiscoveryLocation(null) }) {
            Text(s(Res.string.discovery_all_locations))
        }
        if (state.discoveryLocationQuery.isBlank()) Body(s(Res.string.discovery_location_hint))
        else LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.discoveryLocationResults.loading) item { LoadingTextRows() }
            state.discoveryLocationResults.failure?.let { item { ErrorPanel(it, model::loadDiscoveryLocations) } }
            if (state.discoveryLocationResults.value?.isEmpty() == true) item { EmptyContent() }
            items(state.discoveryLocationResults.value.orEmpty(), key = { it.id }) { location ->
                FloopelRadioRow(filter.locationId == location.id, afterSheetHide { model.selectDiscoveryLocation(location) },
                    Modifier.testTag("discovery-location-option")) {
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
    val filter = state.marketDraft?.filter ?: state.discoveryFilter
    com.floopel.feature.traveler.presentation.trip.TripTravelCalendar(
        filter.fromDate.orEmpty(), filter.toDate.orEmpty(), TimeZone.currentSystemDefault().id,
        model::closeDiscoveryDates, discovery = true,
        clear = if (filter.fromDate == null) null else { { model.selectDiscoveryDates(null, null) } },
    ) { from, to -> model.selectDiscoveryDates(from, to) }
}
