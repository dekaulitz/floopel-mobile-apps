package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import com.floopel.feature.traveler.presentation.search.SearchInput
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.search.HomeSearchLauncher
import com.floopel.feature.traveler.presentation.search.HomeSearchType
import com.floopel.feature.traveler.resources.*

@Composable
internal fun CatalogScreen(state: TravelerState, model: TravelerViewModel, onSearch: ((HomeSearchType) -> Unit)? = null) {
    val collectionArchive = state.route.destination == Destination.CATALOG && state.route.extra == CatalogKind.COLLECTION.name
    if (collectionArchive &&
        state.query.isBlank() && state.catalog.value?.items?.isEmpty() == true && !state.catalog.loading && state.catalog.failure == null) {
        Column {
            if (onSearch != null) HomeSearchLauncher(Modifier.padding(FloopelSpace.gutter).testTag("catalog-search")) {
                onSearch(HomeSearchType.COLLECTION)
            }
            EmptyCollection { model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name)) }
        }
        return
    }
    if (state.route.destination == Destination.CATALOG && state.route.extra == CatalogKind.SPOT.name) {
        AllSpotScreen(state, model, onSearch?.let { search -> { search(HomeSearchType.SPOT) } })
        return
    }
    val adding = state.route.destination == Destination.ADD_SPOT
    var chosen by remember(state.route, state.query) { mutableStateOf<String?>(null) }
    if (adding) JournalToolbar(s(Res.string.journal_add_place), model::back, !state.busy)
    val gutter = if (adding) 20.dp else if (state.route.destination == Destination.COMMUNITY) FloopelSpace.large else FloopelSpace.gutter
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(gutter, if (collectionArchive || adding) 12.dp else gutter),
        verticalArrangement = Arrangement.spacedBy(if (collectionArchive || adding) 0.dp else FloopelSpace.large)) {
        item {
            val searchModifier = Modifier.fillMaxWidth().testTag("catalog-search")
            if (collectionArchive && onSearch != null) HomeSearchLauncher(searchModifier.heightIn(min = 52.dp), s(Res.string.journal_collections_hint), directory = true) { onSearch(HomeSearchType.COLLECTION) }
            else if (adding) SearchInput(state.query, model::query, model::submitSpotSearch, results = true,
                modifier = searchModifier, hint = s(Res.string.journal_spots_hint), showClear = false)
            else FloopelSearchField(state.query, model::query, s(Res.string.search), searchModifier)
        }
        if (state.catalog.loading && state.catalog.value == null) item {
            when {
                collectionArchive -> DirectoryLoading(CatalogKind.COLLECTION)
                adding -> DirectoryLoading(CatalogKind.SPOT, heading = false)
                else -> LoadingRows()
            }
        }
        state.catalog.failure?.let { item { ErrorPanel(it, model::refresh) } }
        val page = state.catalog.value
        if (page != null) {
            if (page.items.isEmpty()) item { EmptyContent(body = if (state.query.isNotBlank() && state.query.length < 3) s(Res.string.search_short) else s(Res.string.empty_body)) }
            if (collectionArchive) item {
                val count = page.total ?: page.items.size.takeIf { page.page >= page.totalPages }
                DirectoryHeading(count?.let { s(Res.string.journal_collections_count, it) } ?: s(Res.string.journal_collections_title),
                    s(Res.string.journal_spots)) { model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name)) }
            }
            if (adding && page.items.isNotEmpty()) item {
                Text(s(Res.string.journal_place_suggestions).uppercase(), Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 0.72.sp,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                    color = MaterialTheme.colorScheme.primary)
            }
            items(page.items, key = { it.id }) { entry ->
                if (collectionArchive) DirectoryRow(entry, showDivider = entry != page.items.last()) { model.openEntry(entry) }
                else if (adding && entry.kind == CatalogKind.SPOT) {
                    val selected = chosen == entry.id || (chosen == null && page.items.singleOrNull() == entry)
                    DirectoryRow(entry, Modifier.padding(top = 14.dp), suggestion = true) {
                        if (selected) model.openEntry(entry) else chosen = entry.id
                    }
                    if (selected) FloopelButton(s(Res.string.journal_choose_place, entry.title),
                        { model.addSpot(state.route.id, entry.id, state.route.day) },
                        Modifier.fillMaxWidth().padding(top = 14.dp).testTag("choose-spot-${entry.id}"), inset = false,
                        enabled = !state.busy && !state.catalog.loading && state.catalog.failure == null)
                } else CatalogCard(entry, { model.openEntry(entry) })
            }
            if (page.page < page.totalPages) item { NextPage(page.page, state.catalog, model::more) {
                    when {
                        collectionArchive -> DirectoryLoading(CatalogKind.COLLECTION, continuation = true)
                        adding -> DirectoryLoading(CatalogKind.SPOT, continuation = true)
                        else -> LoadingRows(1)
                    }
                } }
        }
    }
}

@Composable
internal fun CatalogDetail(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ReadContent(state.detail, model::refresh, errorModifier = PageErrorInset, loading = { CatalogDetailLoading(240.dp, fullBleed = true) }) { entry ->
            var selectedPhoto by remember(entry.id) { mutableStateOf<String?>(null) }
            Media(selectedPhoto ?: entry.coverUrl, Modifier.fillMaxWidth().height(240.dp))
            if (entry.photos.size > 1) LazyRow(contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entry.photos, key = { it.url }) { photo ->
                    Surface(onClick = { selectedPhoto = photo.url }, shape = FloopelShape.media) {
                        Media(photo.url, Modifier.size(96.dp), photo.alt.takeIf(String::isNotBlank))
                    }
                }
            }
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                entry.category?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                Text(entry.title, style = MaterialTheme.typography.headlineLarge)
                if (entry.kind !in setOf(CatalogKind.SPOT, CatalogKind.LOCATION)) entry.subtitle?.let { Body(it) }
                entry.locationId?.let { id -> ActionRow(entry.locationName ?: s(Res.string.location_detail), onClick = {
                    model.open(TravelerRoute(Destination.DETAIL, id, CatalogKind.LOCATION.name))
                }) }
                Rating(entry, detail = true)
                if (entry.kind == CatalogKind.SPOT) {
                    FloopelButton(s(Res.string.add_to_plan), {
                        model.open(TravelerRoute(if (state.identity.signedIn) Destination.PICK_PLAN else Destination.LOGIN, extra = entry.id))
                    }, Modifier.fillMaxWidth())
                    SectionTitle(s(Res.string.about_spot))
                }
                entry.bodyHtml?.let { RichBody(it) }
                entry.visitNotes?.let { Body(it) }
                if (entry.related.isNotEmpty()) {
                    SectionTitle(s(Res.string.nearby))
                    entry.related.forEach { related -> CatalogCard(related, { model.openEntry(related) }) }
                }
                if (entry.collections.isNotEmpty()) {
                    SectionTitle(s(Res.string.collections))
                    entry.collections.forEach { related -> CatalogCard(related, { model.openEntry(related) }) }
                }
            }
        }
    }
}
