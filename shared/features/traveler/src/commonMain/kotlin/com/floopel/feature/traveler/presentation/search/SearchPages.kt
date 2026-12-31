package com.floopel.feature.traveler.presentation.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun HomeSearchState.searchPageTitle() = when {
    appending -> s(Res.string.search_group_loading)
    results.failure != null -> s(Res.string.search_group_extra)
    else -> s(Res.string.search_group_title, query.trim())
}

@Composable
internal fun CatalogSearchItem.familyLabel() = when (this) {
    is QuestSearchItem -> s(Res.string.quest_singular)
    is OpenTripSearchItem -> s(Res.string.open_trip)
    is CatalogEntry -> s(when (kind) {
        CatalogKind.LOCATION -> Res.string.home_search_location
        CatalogKind.SPOT -> Res.string.home_search_spot
        CatalogKind.COLLECTION -> Res.string.home_search_collection
        CatalogKind.STORY -> Res.string.search_group_article
        CatalogKind.ITINERARY -> Res.string.travel_mine
    })
}

@Composable
private fun SearchNote(value: String, tag: String) {
    Surface(Modifier.fillMaxWidth().testTag(tag), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Text(value, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium.copy(
            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-.36).sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
    }
}

@Composable
internal fun SearchPages(state: HomeSearchState, open: (CatalogSearchItem) -> Unit,
    more: () -> Unit, retry: () -> Unit, edit: () -> Unit,
    openTraveler: (String) -> Unit, moreTravelers: () -> Unit) {
    val rows = state.results.value.orEmpty()
    val failure = state.results.failure
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val pageLabel = when {
        state.appending -> s(Res.string.search_group_busy)
        failure != null -> s(Res.string.search_group_retained, state.page)
        state.page > 1 && state.totalPages != null -> s(Res.string.search_group_count, state.page, state.totalPages)
        else -> s(Res.string.search_group_page, state.page)
    }
    LazyColumn(Modifier.fillMaxSize().testTag("home-search-screen"),
        contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item("heading") {
            Column(Modifier.fillMaxWidth().testTag("home-search-results"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(state.query.trim(), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = (-.5).sp, lineHeightStyle = lines))
                Text(pageLabel, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp,
                        letterSpacing = (-.14).sp, lineHeightStyle = lines), color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.area?.let { Text(it.title, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (state.page <= 1) travelerResults(state, openTraveler, moreTravelers)
        items(rows, key = { it.searchKey }) { entry ->
            val name = entry.familyLabel() + " · " + entry.title
            FloopelButton(name, { open(entry) }, Modifier.fillMaxWidth().testTag("search-hit-" + entry.searchKey),
                secondary = true, inset = false)
        }
        if (state.appending) {
            item("append") {
                Box(Modifier.testTag("home-search-loading-more")) {
                    LoadingLayout { phase -> LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase) }
                }
            }
        } else {
            when {
                failure != null -> item("retry") {
                    val seconds = retrySecondsRemaining(failure.retryAtMillis)
                    val label = when {
                        failure.status == 429 -> s(Res.string.search_retry_later)
                        !state.offline -> s(Res.string.search_group_failed)
                        state.nextPage == 2 -> s(Res.string.search_group_network)
                        else -> s(Res.string.search_group_network_page, state.nextPage ?: (state.page + 1))
                    }
                    SearchNote(label, "home-search-page-failure")
                    Spacer(Modifier.height(14.dp))
                    FloopelButton(if (seconds > 0) s(Res.string.verification_resend_countdown, seconds) else s(Res.string.retry),
                        retry, Modifier.fillMaxWidth().testTag("search-retry"), enabled = seconds == 0, inset = false)
                }
                state.nextPage != null -> item("more") {
                    FloopelButton(s(Res.string.search_group_more), more, Modifier.fillMaxWidth().testTag("home-search-more"), inset = false)
                }
                else -> item("end") {
                    if (state.totalPages != null) {
                        SearchNote(s(Res.string.search_group_complete), "home-search-ended")
                        Spacer(Modifier.height(14.dp))
                    }
                    FloopelButton(s(Res.string.map_change_search), edit, Modifier.fillMaxWidth().testTag("home-search-edit"), inset = false)
                }
            }
        }
    }
}
