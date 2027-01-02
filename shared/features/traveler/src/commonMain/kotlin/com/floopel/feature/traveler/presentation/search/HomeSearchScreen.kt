package com.floopel.feature.traveler.presentation.search

import com.floopel.feature.traveler.presentation.catalog.DirectoryLoading
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineHeightStyle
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
import com.floopel.feature.traveler.domain.model.CatalogSearchItem
import com.floopel.feature.traveler.domain.model.searchKey
import com.floopel.feature.traveler.domain.model.SpotCategory
import com.floopel.core.designsystem.component.FloopelTopBar
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelCatalogTypography
import com.floopel.core.designsystem.theme.FloopelControlSize
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.core.designsystem.theme.FloopelSpace
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.catalog.DirectoryRow
import com.floopel.feature.traveler.presentation.catalog.displayCategory
import com.floopel.feature.traveler.presentation.catalog.validMapPoint
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.core.designsystem.component.FloopelCompactAction
import com.floopel.feature.traveler.presentation.EmptyContent
import com.floopel.feature.traveler.presentation.ErrorPanel
import com.floopel.feature.traveler.presentation.s
import com.floopel.feature.traveler.resources.*

/** Opens the shared catalog search from Home or a catalog browser. */
@Composable
internal fun HomeSearchLauncher(
    modifier: Modifier = Modifier.testTag("home-search-launcher"),
    label: String = s(Res.string.home_search_hint),
    directory: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(onClick, modifier.fillMaxWidth(),
        shape = if (directory) androidx.compose.foundation.shape.RoundedCornerShape(15.dp) else FloopelShape.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.heightIn(min = FloopelControlSize.touchTarget).padding(horizontal = if (directory) 14.dp else FloopelSpace.large,
            vertical = FloopelSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(if (directory) 10.dp else FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
            if (directory) com.floopel.feature.traveler.presentation.home.JournalIcon("search_directory", 21.dp, MaterialTheme.colorScheme.primary)
            else Icon(FloopelIcons.Search, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, Modifier.weight(1f), style = FloopelCatalogTypography.detailMetadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val resultTypes = listOf(HomeSearchType.SPOT, HomeSearchType.LOCATION, HomeSearchType.COLLECTION)

@Composable
internal fun HomeSearchScreen(
    state: HomeSearchState,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onType: (HomeSearchType) -> Unit,
    onOpenArea: () -> Unit,
    onClearArea: () -> Unit,
    onEdit: () -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onOpenCategories: () -> Unit,
    onCloseCategories: () -> Unit,
    onCategory: (SpotCategory?) -> Unit,
    onMore: () -> Unit,
    onBrowse: (CatalogKind) -> Unit,
    onQuest: () -> Unit,
    onMap: (CatalogEntry) -> Unit,
    directory: DirectoryActions,
    onTraveler: (String) -> Unit = {},
    onEntry: (CatalogSearchItem) -> Unit,
) {
    if (state.groupedResults) {
        SearchPages(state, onEntry, onMore, onRetry, onEdit, onTraveler, directory)
        return
    }
    val peopleOnly = state.showResults && state.travelers != null && state.fullDirectory
    if (peopleOnly) {
        LazyColumn(Modifier.fillMaxSize().testTag("home-search-screen"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item { SearchInput(state.query, onQuery, onSubmit, true, showClear = false, editResults = onEdit) }
            travelerResults(state, onTraveler, directory)
            if (!state.expandedTravelers) state.results.failure?.let { item { ErrorPanel(it, onRetry) } }
        }
        return
    }
    val results = state.results.value.orEmpty().filterIsInstance<CatalogEntry>()
    val selected = state.type.takeUnless { it == HomeSearchType.ALL }
        ?: resultTypes.firstOrNull { type -> results.any { it.kind == type.kind } } ?: HomeSearchType.SPOT
    val focus = LocalFocusManager.current
    val spot = state.type == HomeSearchType.SPOT
    val activeCategory = state.spotFilter
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val sectionStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 0.72.sp, lineHeightStyle = lines)
    if (spot && state.categoryPickerOpen) CategoryPicker(state.categories, state.spotFilter, onCloseCategories, onOpenCategories, onCategory)
    if (state.rateLimited) {
        val remaining = retrySecondsRemaining(requireNotNull(state.results.failure).retryAtMillis)
        LazyColumn(Modifier.fillMaxSize().testTag("home-search-screen"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
            item {
                Text(s(Res.string.search_rate_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, lineHeightStyle = lines))
                Text(s(Res.string.search_rate_retained), Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                        letterSpacing = (-0.24).sp, lineHeightStyle = lines))
                TextButton(onClick = onRetry, enabled = remaining == 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("search-retry"),
                    colors = ButtonDefaults.textButtonColors(disabledContentColor = MaterialTheme.colorScheme.primary)) {
                    Text(if (remaining > 0) s(Res.string.verification_resend_countdown, remaining) else s(Res.string.retry),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = (-0.225).sp))
                }
            }
        }
        return
    }
    if (state.showResults && state.spotFilter == null && !state.results.loading && state.results.failure == null &&
        state.results.value?.isEmpty() == true) {
        val filtered = state.area != null || state.type != HomeSearchType.ALL
        Box(Modifier.fillMaxSize().testTag("home-search-screen")) {
            Box(Modifier.testTag("home-search-empty")) {
                ActionFeedback(s(Res.string.search_no_places),
                    s(if (filtered) Res.string.search_remove_or_edit else Res.string.home_search_empty_body)) {
                    if (filtered) FloopelButton(s(Res.string.quest_filter_remove), onClearFilters,
                        Modifier.fillMaxWidth().testTag("search-clear-filters"), inset = false)
                    FloopelButton(s(Res.string.map_change_search), onEdit,
                        Modifier.fillMaxWidth().testTag("search-edit"), secondary = filtered, inset = false)
                }
            }
        }
        return
    }
    if (state.showResults && state.offline && state.results.value == null && state.spotFilter == null) {
        Column(Modifier.fillMaxSize().testTag("home-search-screen")) {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp)) {
                SearchInput(state.query, onQuery, onSubmit, false, showClear = false)
            }
            ActionFeedback(s(Res.string.search_disconnected), s(Res.string.search_keep_keyword)) {
                FloopelButton(s(Res.string.retry), onRetry, Modifier.fillMaxWidth().testTag("search-retry"), inset = false)
            }
        }
        return
    }
    val scroll = key(state.showResults) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().testTag("home-search-screen"), state = scroll,
        contentPadding = PaddingValues(20.dp, if (!state.showResults && state.query.isEmpty()) 16.dp else 12.dp, 20.dp, 24.dp)) {
        item(key = "query") {
            SearchInput(state.query, onQuery, onSubmit, state.showResults,
                editResults = onEdit.takeIf { state.showResults }, showClear = !spot && state.results.loading,
                hint = s(when {
                    state.showResults && state.categoryOnly -> Res.string.home_search_show_spots
                    state.hasDirectory && state.type == HomeSearchType.ALL -> Res.string.home_search_with_travelers
                    else -> Res.string.home_search_hint
                }))
            if (state.query.isNotBlank() && state.keywordLength < 3) Text(s(Res.string.home_search_minimum),
                Modifier.padding(top = 8.dp), style = FloopelCatalogTypography.metadata)
            if (!state.showResults) {
                Spacer(Modifier.height(14.dp))
                val canSearch = state.canSubmit
                val action = when {
                    state.categoryOnly -> s(Res.string.home_search_show_spots)
                    state.area != null -> s(Res.string.journal_search_area, state.area.title)
                    else -> s(Res.string.home_search_hint)
                }
                // The disabled 40 dp face is already inset in a 48 dp slot.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides if (canSearch) 48.dp else 40.dp) {
                    FloopelButton(action, { focus.clearFocus(); onSubmit() }, Modifier.fillMaxWidth()
                        .testTag("home-search-submit"), enabled = canSearch, inset = !canSearch)
                }
                var expanded by remember { mutableStateOf(false) }
                FloopelButton(s(if (state.type == HomeSearchType.ALL) Res.string.journal_all_types else state.type.label()),
                    { focus.clearFocus(); expanded = true }, Modifier.padding(vertical = 14.dp).fillMaxWidth()
                        .testTag("home-search-type-${state.type.name}"), secondary = true, inset = false)
                if (expanded) SearchChoiceSheet(s(Res.string.home_search_types), { expanded = false }) {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup(),
                        contentPadding = PaddingValues(bottom = 16.dp)) {
                        items(listOf(HomeSearchType.ALL) + resultTypes, key = { it.name }) { type ->
                            val label = s(if (type == HomeSearchType.ALL) Res.string.journal_all_types else type.label())
                            SearchOption("home-search-choice-${type.name}", label, type == state.type, afterSheetHide {
                                expanded = false
                                onType(type)
                            })
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp).selectableGroup()) {
                    resultTypes.forEach { type ->
                        JournalTab(s(type.label()), selected == type, Modifier.testTag("home-search-type-${type.name}"), indicatorInset = 3.dp) {
                            focus.clearFocus()
                            onType(type)
                        }
                    }
                }
            }
            if (!state.showResults || (state.area != null && state.type != HomeSearchType.ALL)) {
                if (state.showResults) Spacer(Modifier.height(14.dp))
                SearchFilterControl(s(Res.string.home_search_area), state.area?.title ?: s(Res.string.home_search_all_areas),
                    "area", s(Res.string.home_search_clear_area), state.area != null, onOpenArea, onClearArea) {
                    JournalIcon("area_target", 21.dp, MaterialTheme.colorScheme.primary)
                }
            }
            if (spot) {
                Spacer(Modifier.height(14.dp))
                SearchFilterControl(s(Res.string.home_search_category), state.spotFilter?.label ?: s(Res.string.home_search_all_categories),
                    "category", s(Res.string.home_search_clear_category), state.spotFilter != null,
                    { focus.clearFocus(); onOpenCategories() }, { onCategory(null) }) {
                    JournalIcon("filter", 20.dp, MaterialTheme.colorScheme.primary)
                }
            }
        }
        travelerResults(state, onTraveler, directory)
        if (!state.showResults) {
            if (state.recent.isNotEmpty()) {
                item { Text(s(Res.string.journal_recent).uppercase(), Modifier.padding(top = 16.dp, bottom = 6.dp),
                    style = sectionStyle, color = MaterialTheme.colorScheme.primary) }
                items(state.recent, key = { "recent-${it.searchKey}" }) { entry ->
                    val card = entry as? CatalogEntry
                    val subtitle = listOfNotNull(entry.familyLabel(), card?.displayCategory() ?: card?.locationName)
                        .filter { it.isNotBlank() && it != entry.title }.distinct().joinToString("  ·  ")
                    JournalLink(entry.title, "search_directory", subtitle.ifBlank { null }) { onEntry(entry) }
                }
            }
            item {
                Text(s(Res.string.journal_explore), Modifier.padding(top = if (state.recent.isEmpty()) 14.dp else 5.dp,
                    bottom = if (state.recent.isEmpty()) 14.dp else 15.dp),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, lineHeightStyle = lines))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    resultTypes.forEach { type ->
                        FloopelCompactAction(s(type.label()), Modifier.testTag("search-browse-${type.name}")) {
                            type.kind?.let(onBrowse)
                        }
                    }
                }
                Spacer(Modifier.height(7.dp))
                JournalLink(s(Res.string.journal_readings), "settings_book", s(Res.string.journal_readings_sub)) {
                    onBrowse(CatalogKind.STORY)
                }
                JournalLink(s(Res.string.journal_all_quests), "profile_quest", s(Res.string.journal_quest_sub), open = onQuest)
            }
        } else {
            if (state.results.loading && state.results.value == null) item {
                Box(Modifier.testTag("home-search-loading")) { SearchResultsLoading(selected) }
            }
            if (state.results.value == null) state.results.failure?.let { item { ErrorPanel(it, onRetry) } }
            if (state.results.value != null) {
                val group = results.filter { it.kind == selected.kind }.distinctBy { it.id }
                if (group.isEmpty()) item {
                    Box(Modifier.testTag("home-search-empty")) {
                        if (state.spotFilter == null) EmptyContent(s(Res.string.home_search_empty), s(Res.string.home_search_empty_body))
                        else Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                            Text(s(Res.string.home_search_empty), style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, lineHeightStyle = lines))
                            Text(s(Res.string.home_search_category_empty_body), Modifier.padding(top = 6.dp, bottom = 16.dp),
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp,
                                    lineHeightStyle = lines), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            EditSpotSearch(onEdit)
                        }
                    }
                } else {
                    item {
                        val count = state.totalSpots ?: group.size.takeIf { state.continuation == null }
                        val countLabel = listOfNotNull(count, s(selected.label())).joinToString(" ")
                        // A mixed search keeps its scope on the heading. Edit restores the full area picker.
                        val area = state.area?.title?.takeIf { state.type == HomeSearchType.ALL && it.isNotBlank() }
                        Text((if (area != null) s(Res.string.search_count_in_area, countLabel, area) else countLabel).uppercase(),
                            Modifier.padding(vertical = 14.dp).testTag("home-search-results").semantics { heading() },
                            style = sectionStyle, color = MaterialTheme.colorScheme.primary)
                    }
                    items(group, key = { "${it.kind}:${it.id}" }) { entry ->
                        val tag = resultMotion().fillMaxWidth().testTag("home-search-result-${entry.id}")
                        if (entry.kind == CatalogKind.SPOT) {
                            Surface({ onEntry(entry) }, tag) {
                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Media(entry.coverUrl, Modifier.fillMaxWidth().aspectRatio(360f / 186f).clip(RoundedCornerShape(18.dp)))
                                    (activeCategory?.label ?: entry.displayCategory())?.let {
                                        Text(it.uppercase(), style = sectionStyle, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(entry.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp, lineHeight = 24.sp, lineHeightStyle = lines))
                                    val meta = listOfNotNull(entry.locationName?.substringAfterLast(" · "),
                                        entry.visitMinutes?.let { s(Res.string.journal_duration, it) }).joinToString("   ·   ")
                                    if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp, lineHeight = 20.sp, lineHeightStyle = lines),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.geo?.validMapPoint() == true) FloopelButton(s(Res.string.search_show_map), { onMap(entry) },
                                Modifier.fillMaxWidth().padding(vertical = 14.dp), secondary = true, inset = false)
                            else Spacer(Modifier.height(14.dp))
                        } else DirectoryRow(entry, tag) { onEntry(entry) }
                    }
                    state.results.failure?.let { item { ErrorPanel(it, onRetry) } }
                    state.continuation?.let { continuation ->
                        item("more") {
                            key(continuation) { NextPage(continuation, state.results, onMore) { SearchResultsLoading(selected, append = true) } }
                        }
                    }
                    if (activeCategory != null && state.continuation == null && !state.results.loading && state.results.failure == null) {
                        item("edit") { EditSpotSearch(onEdit) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSpotSearch(onEdit: () -> Unit) {
    FloopelButton(s(Res.string.map_change_search), onEdit, Modifier.fillMaxWidth().testTag("search-edit"),
        secondary = true, inset = false)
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
        JournalToolbar(s(Res.string.home_search_area), onClose)
        FloopelSearchField(state.areaQuery, onQuery, s(Res.string.home_search_area_hint),
            Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.large, vertical = FloopelSpace.medium)
                .testTag("home-search-area-input"))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = FloopelSpace.large)) {
            if (state.areaResults.loading && state.areaResults.value == null) item { LoadingTextRows() }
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
internal fun SearchInput(
    query: String, onQuery: (String) -> Unit, onSubmit: () -> Unit, results: Boolean,
    modifier: Modifier = Modifier, hint: String = s(Res.string.home_search_hint), showClear: Boolean = true,
    editResults: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val catalogInput = results && !showClear && editResults == null
    val clear = (showClear || (focused && !catalogInput)) && query.isNotEmpty()
    val inputStyle = if (results) FloopelCatalogTypography.detailMetadata else MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp)
    val shape = when {
        catalogInput -> FloopelShape.publicationCover
        results -> RoundedCornerShape(18.dp)
        else -> FloopelShape.control
    }
    Surface(modifier.fillMaxWidth(), shape = shape, border = BorderStroke(1.dp, colors.outlineVariant)) {
        BasicTextField(query, onQuery, Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.testTag("home-search-input")
            .semantics { contentDescription = hint }, singleLine = true,
            textStyle = inputStyle.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSubmit() }),
            decorationBox = { input ->
                Row(Modifier.heightIn(min = if (results) 56.dp else 74.dp).padding(
                    start = if (catalogInput) FloopelSpace.large else if (results) 18.dp else 15.dp,
                    end = if (clear) 0.dp else if (results) 4.dp else 15.dp),
                    horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                    if (results) Icon(FloopelIcons.Search, null, Modifier.size(22.dp), tint = colors.primary)
                    Column(Modifier.weight(1f).padding(vertical = FloopelSpace.medium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!results) Text(s(Res.string.journal_keyword), style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), color = colors.primary)
                        Box {
                            if (query.isEmpty()) Text(hint, style = inputStyle, color = colors.onSurfaceVariant)
                            input()
                        }
                    }
                    if (results) IconButton({ focus.clearFocus(); (editResults ?: onSubmit)() }, Modifier.testTag("home-search-result-action")) {
                        if (showClear) Icon(FloopelIcons.NearMe, s(Res.string.home_search_title), tint = colors.primary)
                        else Box(Modifier.size(40.dp).background(colors.primaryContainer, FloopelShape.action),
                            contentAlignment = Alignment.Center) {
                            JournalIcon("go", 20.dp, colors.primary, s(if (editResults != null) Res.string.map_change_search else Res.string.search))
                        }
                    }
                    if (clear) IconButton({ onQuery("") }, Modifier.testTag("home-search-clear-query")) {
                        Icon(FloopelIcons.Close, s(Res.string.home_search_clear_query), tint = colors.onSurfaceVariant)
                    }
                }
            })
    }
}

@Composable
internal fun SearchFilterControl(
    title: String, value: String, tag: String, clearLabel: String, hasValue: Boolean,
    onOpen: () -> Unit, onClear: () -> Unit, icon: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onOpen, Modifier.weight(1f).testTag("home-search-$tag"), color = Color.Transparent) {
                Row(Modifier.heightIn(min = 74.dp).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        icon()
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.24).sp))
                        Text(value,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp),
                            color = colors.onSurfaceVariant)
                    }
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(22.dp), tint = colors.primary)
                }
            }
            if (hasValue) IconButton(onClear, Modifier.testTag("home-search-clear-$tag")) {
                Icon(FloopelIcons.Close, clearLabel, tint = colors.onSurfaceVariant)
            }
        }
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

@Composable
private fun SearchResultsLoading(selected: HomeSearchType, append: Boolean = false) {
    val kind = selected.kind ?: CatalogKind.SPOT
    if (kind != CatalogKind.SPOT) {
        DirectoryLoading(kind, heading = false, continuation = append)
        return
    }
    LoadingLayout { phase ->
        if (!append) {
            LoadingBlock(Modifier.padding(vertical = 14.dp).width(100.dp).height(16.dp), phase)
        }
        repeat(if (append) 1 else 2) {
            if (it > 0) Spacer(Modifier.height(14.dp))
            LoadingBlock(Modifier.fillMaxWidth().aspectRatio(360f / 186f), phase, shape = RoundedCornerShape(18.dp))
            Spacer(Modifier.height(7.dp))
            LoadingBlock(Modifier.fillMaxWidth(.35f).height(16.dp), phase)
            Spacer(Modifier.height(7.dp))
            LoadingBlock(Modifier.fillMaxWidth(.84f).height(24.dp), phase)
            Spacer(Modifier.height(7.dp))
            LoadingBlock(Modifier.fillMaxWidth(.62f).height(20.dp), phase)
        }
    }
}
