package com.floopel.feature.traveler.presentation.search

import com.floopel.feature.traveler.presentation.LoadingRows
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.floopel.core.designsystem.component.FloopelSearchField
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelControlSize
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.searchKeywordLength
import com.floopel.feature.traveler.presentation.CatalogCard
import com.floopel.feature.traveler.presentation.EmptyContent
import com.floopel.feature.traveler.presentation.ErrorPanel
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

/** Opens the shared catalog search from Home or a catalog browser. */
@Composable
internal fun HomeSearchLauncher(
    modifier: Modifier = Modifier.testTag("home-search-launcher"),
    label: String = s(Res.string.home_search_hint),
    onClick: () -> Unit,
) {
    Surface(onClick, modifier.fillMaxWidth(),
        shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.heightIn(min = FloopelControlSize.touchTarget).padding(horizontal = FloopelSpace.large,
            vertical = FloopelSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
            Icon(FloopelIcons.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, Modifier.weight(1f), style = FloopelCatalogTypography.detailMetadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(FloopelIcons.NearMe, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** 1620:15246. Filters reflect only capabilities supported by this query. */
@Composable
internal fun HomeSearchScreen(
    state: HomeSearchState,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onType: (HomeSearchType) -> Unit,
    onOpenArea: () -> Unit,
    onClearArea: () -> Unit,
    onRetry: () -> Unit,
    onEntry: (CatalogEntry) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().testTag("home-search-screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp)) {
        item {
            SearchInput(state.query, onQuery, onSubmit)
            Spacer(Modifier.height(FloopelSpace.section))
            SearchHeading(s(Res.string.home_search_types))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                HomeSearchType.entries.forEach { type ->
                    SearchTypeTile(type, selected = state.type == type, onClick = { onType(type) },
                        modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(FloopelSpace.section))
            SearchHeading(s(Res.string.home_search_narrow))
            Spacer(Modifier.height(FloopelSpace.small))
            SearchAreaControl(state.area, onOpenArea, onClearArea)
        }
        if (state.results.loading) item {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = FloopelSpace.large)
                .testTag("home-search-loading"))
        }
        state.results.failure?.let { item { ErrorPanel(it, onRetry) } }
        state.results.value?.let { entries ->
            if (entries.isEmpty()) item {
                Box(Modifier.testTag("home-search-empty")) {
                    EmptyContent(s(Res.string.home_search_empty), s(Res.string.home_search_empty_body))
                }
            } else {
                item {
                    Box(Modifier.padding(top = FloopelSpace.section, bottom = FloopelSpace.small).testTag("home-search-results")) {
                        SearchHeading(s(Res.string.home_search_results))
                    }
                }
                if (state.type == HomeSearchType.ALL) {
                    for (type in HomeSearchType.entries.filter { it.kind != null }) {
                        val group = entries.filter { it.kind == type.kind }
                        if (group.isNotEmpty()) {
                            item {
                                Box(Modifier.padding(top = FloopelSpace.small, bottom = FloopelSpace.small)) {
                                    SearchHeading(s(type.label()))
                                }
                            }
                            searchResultItems(group, onEntry)
                        }
                    }
                } else searchResultItems(entries, onEntry)
            }
        }
        if (searchKeywordLength(state.query) in 1..2 && state.results.value == null && state.results.failure == null && !state.results.loading)
            item {
                Text(s(Res.string.home_search_minimum),
                    Modifier.padding(top = FloopelSpace.large),
                    style = FloopelCatalogTypography.metadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
    }
}

@Composable
internal fun HomeSearchAreaPicker(
    state: HomeSearchState,
    onQuery: (String) -> Unit,
    onSelect: (CatalogEntry) -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag("home-search-area-picker")) {
        FloopelTopBar(s(Res.string.home_search_area), navigationIcon = {
            IconButton(onClose, Modifier.size(FloopelControlSize.touchTarget)) {
                Icon(FloopelIcons.ArrowBack, s(Res.string.back))
            }
        })
        FloopelSearchField(state.areaQuery, onQuery, s(Res.string.home_search_area_hint),
            Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.large, vertical = FloopelSpace.medium)
                .testTag("home-search-area-input"))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = FloopelSpace.large)) {
            if (state.areaResults.loading) item { LoadingRows(if (state.areaResults.value == null) 3 else 1) }
            state.areaResults.failure?.let { item { ErrorPanel(it, onRetry) } }
            if (state.areaResults.value?.isEmpty() == true)
                item { EmptyContent(s(Res.string.home_search_empty), s(Res.string.home_search_area_empty_body)) }
            items(state.areaResults.value.orEmpty(), key = { it.id }) { area ->
                Surface(onClick = { onSelect(area) }, modifier = Modifier.fillMaxWidth()
                    .testTag("home-search-area-result-${area.id}"), shape = FloopelShape.locationCard) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = FloopelSpace.medium, vertical = FloopelSpace.small),
                        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium),
                        verticalAlignment = Alignment.CenterVertically) {
                        SearchArtwork("location", 22.dp, MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(area.title, style = MaterialTheme.typography.titleSmall)
                            area.ancestors.joinToString(" · ") { it.name }.ifBlank { area.locationName }
                                ?.takeIf(String::isNotBlank)?.let { Text(it, style = FloopelCatalogTypography.metadata,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Icon(FloopelIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchInput(query: String, onQuery: (String) -> Unit, onSubmit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hint = s(Res.string.home_search_hint)
    val focus = LocalFocusManager.current
    Surface(Modifier.fillMaxWidth(), shape = FloopelShape.pill, color = colors.surfaceContainerLow) {
        BasicTextField(query, onQuery, Modifier.fillMaxWidth().testTag("home-search-input")
            .semantics { contentDescription = hint }, singleLine = true,
            textStyle = FloopelCatalogTypography.detailMetadata.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSubmit() }),
            decorationBox = { input ->
                Row(Modifier.heightIn(min = FloopelControlSize.touchTarget).padding(start = FloopelSpace.large,
                    end = if (query.isEmpty()) FloopelSpace.large else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                    Icon(FloopelIcons.Search, null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
                    Box(Modifier.weight(1f).padding(vertical = FloopelSpace.medium), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(hint, style = FloopelCatalogTypography.detailMetadata,
                            color = colors.onSurfaceVariant)
                        input()
                    }
                    if (query.isNotEmpty()) IconButton({ onQuery("") }, Modifier.testTag("home-search-clear-query")) {
                        Icon(FloopelIcons.Close, s(Res.string.home_search_clear_query), tint = colors.onSurfaceVariant)
                    }
                }
            })
    }
}

@Composable
private fun SearchHeading(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(
        fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold))
}

@Composable
private fun SearchTypeTile(type: HomeSearchType, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val artwork = type.name.lowercase()
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = FloopelShape.locationCard,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().heightIn(min = 65.dp).testTag("home-search-type-${type.name}")
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = FloopelSpace.small),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            SearchArtwork(artwork, 22.dp, if (selected) colors.primary else colors.onSurfaceVariant)
            Text(s(type.label()), color = if (selected) colors.primary else colors.onSurface,
                style = FloopelCatalogTypography.metadata.copy(lineHeight = 17.sp, fontWeight = FontWeight.SemiBold))
        }
    }
}

@Composable
private fun SearchAreaControl(area: CatalogEntry?, onOpen: () -> Unit, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = FloopelShape.locationCard, color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onOpen, Modifier.weight(1f).testTag("home-search-area"), color = Color.Transparent) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = FloopelSpace.medium,
                    vertical = FloopelSpace.small), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    SearchArtwork("area", 22.dp, colors.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(s(Res.string.home_search_area), style = FloopelCatalogTypography.detailMetadata.copy(
                            fontWeight = FontWeight.SemiBold))
                        Text(area?.title ?: s(Res.string.home_search_all_areas),
                            style = FloopelCatalogTypography.metadata.copy(lineHeight = 17.sp), color = colors.onSurfaceVariant)
                    }
                    SearchArtwork("down", 16.dp, colors.onSurfaceVariant)
                }
            }
            if (area != null) IconButton(onClear, Modifier.testTag("home-search-clear-area")) {
                Icon(FloopelIcons.Close, s(Res.string.home_search_clear_area), tint = colors.onSurfaceVariant)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.searchResultItems(
    entries: List<CatalogEntry>,
    onEntry: (CatalogEntry) -> Unit,
) {
    items(entries, key = { "${it.kind}:${it.id}" }) { entry ->
        CatalogCard(entry, { onEntry(entry) },
            Modifier.fillMaxWidth().padding(bottom = FloopelSpace.small)
                .testTag("home-search-result-${entry.id}"))
    }
}

private fun HomeSearchType.label() = when (this) {
    HomeSearchType.ALL -> Res.string.home_search_all
    HomeSearchType.LOCATION -> Res.string.home_search_location
    HomeSearchType.SPOT -> Res.string.home_search_spot
    HomeSearchType.COLLECTION -> Res.string.home_search_collection
}

/** Figma exports are used as packaged Coil SVGs, with native tint for selection and dark theme. */
@Composable
private fun SearchArtwork(name: String, size: Dp, tint: Color) {
    AsyncImage(Res.getUri("files/home_search_${name}.svg"), null, Modifier.size(size),
        colorFilter = ColorFilter.tint(tint))
}
