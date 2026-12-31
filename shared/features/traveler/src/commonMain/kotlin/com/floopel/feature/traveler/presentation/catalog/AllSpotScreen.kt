package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.search.HomeSearchLauncher
import com.floopel.feature.traveler.resources.*

/** Category and geographic scope are both applied before the server counts and pages Spots. */
@Composable
internal fun AllSpotScreen(state: TravelerState, model: TravelerViewModel, onSearch: (() -> Unit)?) {
    val scoped = state.route.id.isNotBlank()
    val location = state.spotScopeLocation.value?.takeIf { it.id == state.route.locationContextId }
    val page = state.catalog.value
    val categories = state.areaCategories
    val selected = state.route.areaCategory
    val gutter = Modifier.padding(horizontal = FloopelSpace.gutter)
    LazyColumn(Modifier.fillMaxSize().testTag("all-spots"), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
        item(key = "search") {
            val searchModifier = gutter.fillMaxWidth().testTag("catalog-search")
            if (onSearch != null && !scoped) HomeSearchLauncher(searchModifier.heightIn(min = 52.dp), s(Res.string.journal_spots_hint), directory = true, onClick = onSearch)
            else FloopelSearchField(state.query, model::query, s(Res.string.spot_search), searchModifier)
        }
        item(key = "categories") {
            SpotCategoryChoices(categories, selected, model::filterAreaSpots, model::loadAreaCategories)
        }
        if (state.route.locationContextId.isNotBlank()) item(key = "scope") {
            FlowRow(gutter, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloopelFilterChip(scoped, { model.spotScope(true) },
                    { Text(location?.title ?: s(Res.string.spot_selected_location)) }, enabled = location != null, showSelectionIcon = true)
                FloopelFilterChip(!scoped, { model.spotScope(false) }, { Text(s(Res.string.spot_all_locations_filter)) }, showSelectionIcon = true)
            }
        }
        if (page != null) item {
            val count = page.total ?: page.items.size.takeIf { page.page >= page.totalPages }
            Box(gutter) {
                DirectoryHeading(count?.let { s(Res.string.spot_total, it) } ?: s(Res.string.journal_spots),
                    s(Res.string.journal_locations), belowFilters = true) {
                    model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name))
                }
            }
        }
        if (state.catalog.loading && page == null) item(key = "loading") { Box(gutter) { DirectoryLoading(CatalogKind.SPOT, belowFilters = true) } }
        state.catalog.failure?.let { item(key = "failure") { Box(gutter) { ErrorPanel(it, model::refresh) } } }
        if (page != null && page.items.isEmpty() && !state.catalog.loading) item(key = "empty") {
            Box(gutter) { EmptyContent(body = if (scoped) s(Res.string.spot_location_empty) else s(Res.string.empty_body)) }
        }
        if (page != null) items(page.items, key = { "spot-${it.id}" }) { spot ->
            Column(resultMotion().then(gutter)) {
                DirectoryRow(spot, Modifier.testTag("all-spot-row-${spot.id}"), showDivider = spot != page.items.last()) {
                    model.openEntry(spot)
                }
            }
        }
        if (page != null && page.page < page.totalPages) item(key = "more") {
            Box(gutter) { NextPage(page.page, state.catalog, model::more) { DirectoryLoading(CatalogKind.SPOT, continuation = true) } }
        }
    }
}

@Composable
private fun SpotCategoryChoices(options: ReadState<List<SpotCategory>>, current: SpotCategory?,
    select: (SpotCategory?) -> Unit, retry: () -> Unit) {
    val choices = options.value.orEmpty()
    val selected = current?.slug
    LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup().testTag("spot-categories"),
        contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "all") { SpotCategoryChoice(null, selected == null, select) }
        if (current != null && choices.none { it.slug == selected }) {
            item(key = "slug:$selected") { SpotCategoryChoice(current, true, select) }
        }
        items(choices, key = { "slug:" + it.slug }) { option ->
            SpotCategoryChoice(option, selected == option.slug, select)
        }
        if (options.failure != null) item(key = "retry") {
            TextButton(retry, Modifier.testTag("spot-category-retry")) { Text(s(Res.string.retry)) }
        }
    }
}

@Composable
private fun SpotCategoryChoice(option: SpotCategory?, selected: Boolean, select: (SpotCategory?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.testTag("spot-category-" + (option?.slug ?: "all"))
        .selectable(selected, role = Role.RadioButton) { select(option) }
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.heightIn(min = 32.dp)
            .background(selectionColor(if (selected) colors.primary else colors.primaryContainer), FloopelShape.pill)
            .padding(horizontal = 15.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
            Text(option?.label ?: s(Res.string.all), color = selectionColor(if (selected) colors.onPrimary else colors.primary),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 0.sp, lineHeight = 18.sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
        }
    }
}
