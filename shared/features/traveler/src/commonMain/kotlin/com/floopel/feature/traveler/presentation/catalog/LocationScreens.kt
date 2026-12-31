package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.search.HomeSearchLauncher
import com.floopel.feature.traveler.presentation.trip.OpenTripAgenda
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.presentation.home.JournalArticle
import com.floopel.feature.traveler.presentation.home.JournalIcon

@Composable
internal fun LocationBrowser(state: TravelerState, model: TravelerViewModel, onSearch: (() -> Unit)? = null) {
    val read = state.locationBrowser
    val page = read.value?.takeIf { it.query == state.query.trim() }
    if (state.regionPickerOpen && page?.directory == true) {
        RegionPicker(page, model::selectDirectoryRegion)
        return
    }
    if (page?.directory == true || (page == null && onSearch != null && state.route.id.isBlank())) {
        LazyColumn(Modifier.fillMaxSize().testTag("location-browser"), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 24.dp)) {
            item {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                    val compact = maxWidth < 340.dp
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        DirectoryFilter(page?.country?.title ?: s(Res.string.location_choose_country),
                            Modifier.width(if (compact) 124.dp else 133.dp).testTag("directory-country"),
                            true, !read.loading, compact, model::chooseLocationCountry)
                        DirectoryFilter(page?.region?.title ?: s(Res.string.home_search_all_areas),
                            Modifier.weight(1f).testTag("directory-region"), false, page?.country != null && !read.loading,
                            compact, model::chooseDirectoryRegion)
                    }
                }
            }
            if (onSearch != null) item {
                HomeSearchLauncher(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("location-search"), s(Res.string.journal_cities_hint), directory = true, onClick = onSearch)
            }
            if (read.loading && page == null) item { DirectoryLoading(CatalogKind.LOCATION) }
            read.failure?.let { item { ErrorPanel(it, model::refresh) } }
            if (page != null) {
                val visible = page.region?.let { region -> page.entries.filter { it.parentLocationId == region.id } } ?: page.entries
                item {
                    val count = if (page.region != null) visible.size else page.total ?: visible.size.takeIf { page.page >= page.totalPages }
                    DirectoryHeading(count?.let { s(if (it == 1) Res.string.directory_one_location else Res.string.journal_locations_count, it) } ?: s(Res.string.journal_locations),
                        s(Res.string.journal_spots)) { model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name)) }
                }
                if (visible.isEmpty() && read.failure == null && !read.loading) item { EmptyContent() }
                visible.groupBy { it.parentLocationId }.forEach { (parent, cities) ->
                    cities.firstNotNullOfOrNull { it.locationName }?.let { region ->
                        item(key = "province-$parent") {
                            Text(region, Modifier.padding(top = 12.dp, bottom = 10.dp),
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(cities, key = { it.id }) { city ->
                        DirectoryRow(city, showDivider = city != cities.last()) { model.openEntry(city) }
                    }
                }
                if (page.page < page.totalPages) item { NextPage(page.page, read, model::moreLocations) { DirectoryLoading(CatalogKind.LOCATION, continuation = true) } }
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("location-browser"), contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            val searchModifier = Modifier.fillMaxWidth().testTag("location-search")
            if (onSearch != null) HomeSearchLauncher(searchModifier, s(Res.string.location_search), onClick = onSearch)
            else FloopelSearchField(state.query, model::query, s(Res.string.location_search), searchModifier)
        }
        if (read.loading && page == null) item { LoadingTextRows() }
        read.failure?.let { item { ErrorPanel(it, model::refresh) } }
        if (state.query.isNotBlank()) {
            item { Text(s(Res.string.location_results), style = MaterialTheme.typography.headlineMedium) }
            item { LocationBody(s(if (state.query.trim().length < 3) Res.string.search_short else Res.string.location_search_body)) }
        } else if (page != null) {
            if (page.region == null) {
                item { val country = page.country
                    if (country != null) LocationRow(country, s(Res.string.location_country_change), selected = true,
                        onClick = model::chooseLocationCountry)
                    else FloopelButton(s(Res.string.location_choose_country), model::chooseLocationCountry, secondary = true)
                }
                item { Text(s(Res.string.location_regions), style = MaterialTheme.typography.headlineMedium) }
                item { LocationBody(s(Res.string.location_regions_body)) }
            } else {
                item { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(model::locationCountriesRoot, Modifier.heightIn(min = 48.dp).widthIn(min = 116.dp),
                        shape = FloopelShape.pill, colors = ButtonDefaults.textButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Text(page.country?.title.orEmpty())
                    }
                    Icon(FloopelIcons.ChevronRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(page.region.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                } }
                item { Text(s(Res.string.location_cities), style = MaterialTheme.typography.headlineMedium) }
                item { LocationBody(s(Res.string.location_cities_body, page.region.title)) }
            }
        }
        if (page != null) {
            if (page.entries.isEmpty() && !read.loading && read.failure == null) item { EmptyContent() }
            items(page.entries, key = { it.id }) { entry ->
                val parent = entry.ancestors.joinToString(" · ") { it.name }.ifBlank { entry.locationName.orEmpty() }
                val caption = if (state.query.isNotBlank()) listOf(s(when (entry.locationLevel) {
                    "country" -> Res.string.location_country; "region" -> Res.string.location_region
                    "district" -> Res.string.location_district; "village" -> Res.string.location_village; else -> Res.string.location_city
                }), parent).filter(String::isNotBlank).joinToString(" · ")
                else if (page.region == null) s(Res.string.location_region_explore)
                else parent.ifBlank { listOfNotNull(page.region.title, page.country?.title).joinToString(" · ") }
                LocationRow(entry, caption, onClick = { model.browseLocation(entry) })
            }
            if (page.page < page.totalPages) item { NextPage(page.page, read, model::moreLocations) { LoadingTextRows(1) } }
        }
    }
}

@Composable
private fun DirectoryFilter(label: String, modifier: Modifier, country: Boolean, enabled: Boolean, compact: Boolean, click: () -> Unit) {
    val gap = if (compact) 4.dp else 6.dp
    Surface(click, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.primary) {
        Row(Modifier.padding(horizontal = gap, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            if (country) Icon(FloopelIcons.Language, null, Modifier.size(18.dp)) else JournalIcon("pin", 18.dp)
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontSize = 14.sp,
                lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Icon(FloopelIcons.ChevronRight, null, Modifier.rotate(90f).size(16.dp))
        }
    }
}

@Composable
private fun RegionPicker(page: LocationBrowserPage, select: (String?) -> Unit) {
    val query = rememberSaveable(page.country?.id) { mutableStateOf("") }
    val filter = query.value.trim()
    val counts = page.entries.groupingBy { it.parentLocationId }.eachCount()
    val regions = page.regions.filter { it.title.contains(filter, ignoreCase = true) }
    LazyColumn(Modifier.fillMaxSize().testTag("region-picker"), contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FloopelSearchField(query.value, { query.value = it }, s(Res.string.directory_region_search),
                Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("region-search"),
                shape = RoundedCornerShape(15.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                leadingIcon = { JournalIcon("search_directory", 21.dp, MaterialTheme.colorScheme.primary) })
        }
        item {
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                Text(s(Res.string.directory_region_hint, page.country?.title.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (filter.isEmpty()) item {
            RegionOption(s(Res.string.home_search_all_areas), page.entries.size, "directory-region-all") { select(null) }
        }
        items(regions, key = { it.id }) { region ->
            RegionOption(region.title, counts[region.id] ?: 0, "directory-region-${region.id}") { select(region.id) }
        }
        if (filter.isNotEmpty() && regions.isEmpty()) item { EmptyContent() }
    }
}

@Composable
private fun RegionOption(label: String, count: Int, tag: String, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(click, Modifier.fillMaxWidth().heightIn(min = 74.dp).testTag(tag),
        shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(Modifier.size(40.dp), shape = androidx.compose.foundation.shape.CircleShape,
                color = colors.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { JournalIcon("area_target", 21.dp, colors.primary) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(s(if (count == 1) Res.string.directory_one_location else Res.string.journal_locations_count, count),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            JournalIcon("directory_arrow", 18.dp, colors.primary)
        }
    }
}

@Composable
internal fun CountryPicker(state: TravelerState, model: TravelerViewModel) {
    LazyColumn(Modifier.fillMaxSize().testTag("country-picker"), contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FloopelSearchField(state.query, model::query, s(Res.string.location_country_search),
                Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("location-search"),
                shape = RoundedCornerShape(15.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                leadingIcon = { JournalIcon("search_directory", 21.dp, MaterialTheme.colorScheme.primary) })
        }
        item {
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                Text(s(Res.string.location_country_body), style = MaterialTheme.typography.bodyMedium,
                    fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.21).sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.locationCountries.loading && state.locationCountries.value == null) item { LoadingTextRows() }
        state.locationCountries.failure?.let { item { ErrorPanel(it, model::refresh) } }
        val entries = state.locationCountries.value?.filter { it.title.contains(state.query.trim(), ignoreCase = true) }
        if (entries != null) {
            if (entries.isEmpty() && !state.locationCountries.loading) item { EmptyContent() }
            items(entries, key = { it.id }) { entry ->
                val selected = entry.id == state.route.countryId
                LocationRow(entry, s(if (selected) Res.string.location_country_selected else Res.string.location_country_explore),
                    selected = selected, country = true, onClick = { model.selectLocationCountry(entry) })
            }
        }
    }
}

@Composable
private fun LocationRow(entry: CatalogEntry, caption: String, selected: Boolean = false, country: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, Modifier.fillMaxWidth().heightIn(min = if (country) 74.dp else 68.dp).testTag("location-row-${entry.id}"),
        shape = FloopelShape.card, color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(start = if (country) 8.dp else 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (country) Surface(Modifier.size(40.dp), shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) { JournalIcon("area_target", 21.dp, MaterialTheme.colorScheme.primary) }
            } else Box(Modifier.size(40.dp), Alignment.Center) {
                Icon(if (entry.locationLevel in setOf("city", "district", "village")) FloopelIcons.LocationCity else FloopelIcons.Map,
                    null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(caption, style = if (country) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(FloopelIcons.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun LocationBody(text: String) = Text(text, style = FloopelCatalogTypography.detailMetadata,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Location identity/content is a separate consumer from the Spot reader. */
@Composable
internal fun LocationDetail(state: TravelerState, model: TravelerViewModel, openMap: (CatalogEntry) -> Unit) {
    val entry = state.detail.value?.takeIf { it.id == state.route.id && it.kind == CatalogKind.LOCATION }
    if (entry == null) {
        Column(Modifier.padding(horizontal = FloopelSpace.gutter, vertical = 12.dp)) {
            if (state.detail.loading) CatalogDetailLoading(192.dp)
            state.detail.failure?.let { ErrorPanel(it, model::refresh) }
        }
        return
    }
    val content = state.locationContent.takeIf { it.id == entry.id } ?: LocationContentState()
    val failures = listOfNotNull(state.detail.failure, content.children.failure, content.quests.failure,
        content.spots.failure, content.trips.failure, content.articles.failure)
    val hasMapPoint = entry.geo?.validMapPoint() == true
    val mapLabel = s(Res.string.journal_open_map)
    LazyColumn(Modifier.fillMaxSize().testTag("location-detail"), contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (failures.isNotEmpty()) item("read-errors") {
            ReadErrors(*failures.toTypedArray(), modifier = Modifier.padding(horizontal = FloopelSpace.gutter),
                retry = model::refresh)
        }
        item("map") {
            Box(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter).height(192.dp)
                .clip(RoundedCornerShape(18.dp)).testTag("location-map").clickable(role = Role.Button, onClickLabel = mapLabel) { openMap(entry) }) {
                Media(entry.coverUrl, Modifier.matchParentSize())
                if (hasMapPoint) Surface(Modifier.align(Alignment.BottomEnd).padding(12.dp), color = Color.White,
                    shape = FloopelShape.pill, contentColor = FloopelBrand.travelerStartup) {
                    Row(Modifier.sizeIn(minWidth = 118.dp, minHeight = 40.dp).padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically) {
                        JournalIcon("pin", 16.dp)
                        Text(mapLabel, style = FloopelCatalogTypography.detailScore)
                    }
                }
            }
        }
        val parents = entry.ancestors.asReversed()
            .filterNot { it.id == entry.id || it.name.isBlank() || it.name.trim().equals(entry.title.trim(), ignoreCase = true) }
            .joinToString(" › ") { it.name.trim() }
        if (parents.isNotEmpty()) item("ancestors") {
            Text(parents, Modifier.padding(horizontal = FloopelSpace.gutter).testTag("location-ancestors"),
                style = FloopelCatalogTypography.locationCategory, color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold, letterSpacing = .72.sp)
        }
        entry.bodyHtml?.takeIf(String::isNotBlank)?.let { body ->
            item { Column(Modifier.padding(horizontal = FloopelSpace.gutter)) { RichBody(body, MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp,
                    letterSpacing = (-0.24).sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))) } }
        }
        val children = content.children
        if (entry.locationLevel in setOf("city", "district") &&
            (children.loading || children.failure != null || !children.value?.items.isNullOrEmpty())) {
            item("subdivisions") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(s(if (entry.locationLevel == "city") Res.string.location_district else Res.string.location_village))
                    ReadValue(children, loading = { LoadingTextRows() }) { page ->
                        page.items.forEach { child -> LocationRow(child, entry.title, onClick = { model.browseLocation(child) }) }
                        if (page.page < page.totalPages) NextPage(page.page, children, model::moreLocationChildren) { LoadingTextRows(1) }
                    }
                }
            }
        }
        if (content.quests.value?.items?.isEmpty() != true || content.quests.failure != null) item("quests") {
            val page = content.quests.value
            val all = { model.open(TravelerRoute(Destination.QUESTS, entry.id)) }
            LocationSection(s(Res.string.quests), "quests", all,
                page?.total ?: page?.takeIf { it.totalPages <= 1 }?.items?.size, page != null && (page.totalPages > 1 || page.items.size > 2)) {
                ReadValue(content.quests, loading = {
                        LoadingLayout { phase ->
                            repeat(2) {
                                if (it > 0) Spacer(Modifier.height(14.dp))
                                LoadingBlock(Modifier.fillMaxWidth().height(72.dp), phase, shape = RoundedCornerShape(16.dp))
                            }
                        }
                    }) { quests ->
                    quests.items.take(2).forEachIndexed { index, quest ->
                        AreaQuestCard(quest, Modifier.fillMaxWidth(), explorer = false, primary = index == 0) {
                            model.open(TravelerRoute(Destination.QUEST, quest.slug))
                        }
                    }
                }
            }
        }
        item("spots") {
            val page = content.spots.value
            val all = { model.open(TravelerRoute(Destination.CATALOG, entry.id, CatalogKind.SPOT.name)) }
            LocationSection(s(Res.string.journal_spots_here), "spots", all,
                page?.total ?: page?.takeIf { it.totalPages <= 1 }?.items?.size, page != null && (page.totalPages > 1 || page.items.size > 3),
                contentGap = 0.dp) {
                ReadValue(content.spots, loading = { DirectoryLoading(CatalogKind.SPOT, heading = false, rows = 3) }) { spots ->
                    if (spots.items.isEmpty()) EmptyContent()
                    else Column {
                        spots.items.take(3).forEachIndexed { i, spot ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            LocationSpot(spot) { model.openEntry(spot) }
                        }
                    }
                }
            }
        }
        item("trips") {
            val page = content.trips.value
            val all = { model.open(TravelerRoute(Destination.OPEN_TRIPS, entry.id)) }
            LocationSection(s(Res.string.open_trip), "trips", all,
                page?.takeIf { it.nextCursor == null && it.items.isNotEmpty() }?.items?.distinctBy { it.id }?.size,
                page != null && (page.nextCursor != null || page.items.size > 3), divider = true) {
                ReadValue(content.trips, loading = { LoadingRows() }) { trips ->
                    when {
                        trips.items.isNotEmpty() -> OpenTripAgenda(trips.items, "location-trip", model::openTrip)
                        trips.nextCursor != null -> EmptyContent()
                        else -> LocationWithoutTrips(entry.title) { model.tab(Destination.OPEN_TRIPS) }
                    }
                }
            }
        }
        item("articles") {
            val all = { model.open(TravelerRoute(Destination.CATALOG, entry.id, CatalogKind.STORY.name)) }
            val page = content.articles.value
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LocationSection(s(Res.string.location_articles), "articles", all, null,
                    page != null && (page.totalPages > 1 || page.items.size > 2), divider = true) {
                    if (page == null || page.items.isEmpty() || content.articles.failure != null || content.articles.loading)
                        ReadValue(content.articles, loading = { LoadingRows(2) }) { if (it.items.isEmpty()) EmptyContent() }
                }
                page?.items?.take(2)?.forEach { article -> JournalArticle(article, "location") { model.openEntry(article) } }
            }
        }
        item("all") {
            FloopelButton(s(Res.string.discovery_all_locations),
                { model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.LOCATION.name)) },
                Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter).testTag("location-all"),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary), inset = false)
        }
        if (!hasMapPoint) item("area-map") {
            // Explorer can resolve the selected area by id without a point on the cover.
            FloopelButton(mapLabel, { openMap(entry) }, Modifier.fillMaxWidth()
                .padding(horizontal = FloopelSpace.gutter).padding(top = 16.dp)
                .testTag("location-area-map"), secondary = true, inset = false,
                leadingIcon = { JournalIcon("pin", 18.dp) })
        }
        if (model.commentsAvailable) item("discussion") {
            Box(Modifier.padding(horizontal = FloopelSpace.gutter)) {
                ItineraryDiscussion(entry.commentCount, !state.busy, model::openReaderComments)
            }
        }
    }
}

@Composable
private fun LocationWithoutTrips(location: String, showAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = location.removePrefix("Kabupaten ").removePrefix("Kota ").ifBlank { location }
    Surface(onClick = showAll, modifier = Modifier.fillMaxWidth().testTag("location-all-trips"),
        color = colors.surfaceContainerLow, shape = FloopelShape.card) {
        Row(Modifier.heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalIcon("route", 21.dp, colors.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s(Res.string.location_no_schedule, name), style = FloopelCatalogTypography.detailScore,
                    fontWeight = FontWeight.SemiBold)
                Text(s(Res.string.location_all_open_trips), style = FloopelCatalogTypography.detailMetadata,
                    color = colors.primary, fontWeight = FontWeight.Normal)
            }
            JournalIcon("chevron", 18.dp, colors.primary)
        }
    }
}

@Composable
private fun LocationSection(title: String, key: String, all: () -> Unit, total: Int?, more: Boolean,
    divider: Boolean = false, contentGap: androidx.compose.ui.unit.Dp = if (divider) 14.dp else 10.dp,
    content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter),
        verticalArrangement = Arrangement.spacedBy(contentGap)) {
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().testTag("location-$key-heading")
            .clickable(role = Role.Button, onClickLabel = s(Res.string.see_all)) { all() },
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (total == null) title else "$title ($total)", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(lineHeightStyle = LineHeightStyle(
                    LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)), fontWeight = FontWeight.Bold,
                fontSize = 18.sp, letterSpacing = (-0.45).sp, lineHeight = if (divider || key == "quests") 22.sp else 24.sp)
            if (more) Text(s(Res.string.see_all), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        content()
    }
}

/** Catalog hydration orders an individual Spot's ancestors from the closest area outwards. */
internal fun CatalogEntry.directoryAreaName(): String? =
    locations.firstOrNull { it.level == "city" && it.name.isNotBlank() }?.name ?: nearestAreaName()

internal fun CatalogEntry.nearestAreaName(): String? =
    locationName?.substringBefore(" · ")?.trim()?.takeIf(String::isNotEmpty)
        ?: locations.firstOrNull { it.id == locationId }?.name ?: locations.firstOrNull()?.name

@Composable
private fun LocationSpot(spot: CatalogEntry, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 110.dp).testTag("location-spot-${spot.id}")
        .clickable(role = Role.Button, onClick = open).padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Media(spot.coverUrl, Modifier.size(88.dp, 82.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val duration = spot.visitMinutes?.takeIf { it >= 0 }?.let { s(Res.string.home_time, it) }
            val meta = listOfNotNull(spot.category?.takeIf(String::isNotBlank), duration).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.primary, style = FloopelCatalogTypography.sectionAction)
            Text(spot.title, style = FloopelCatalogTypography.toolbar, maxLines = 2, overflow = TextOverflow.Ellipsis)
            spot.directoryAreaName()?.let { LocationBody(it) }
        }
        JournalIcon("chevron", 18.dp, MaterialTheme.colorScheme.primary)
    }
}
