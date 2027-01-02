package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.home.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val ExplorerPhotoRatio = 2.2f
private enum class ExplorerSheet { FULL, HALF, COMPACT }

/** Jurnal Jogja 2278:71342 and 2351:82373 share the same area and horizontal Quest position. */
@Composable
internal fun ExplorerScreen(explorer: ExplorerViewModel, navigation: TravelerViewModel, language: String,
    renderer: TravelerMapRenderer?, locate: (suspend () -> GeoPoint?)?,
    automaticLocation: (suspend () -> GeoPoint?)?,
    locationStatus: () -> TravelerMapLocationStatus,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit, openSearch: () -> Unit,
    canRefresh: Boolean, refresh: suspend () -> Unit) {
    val startAtDevice = remember(explorer, language) {
        automaticLocation != null && locationStatus() == TravelerMapLocationStatus.READY
    }
    DisposableEffect(explorer, language) {
        explorer.attach(language, automaticLocation?.takeIf { startAtDevice })
        onDispose { explorer.detach() }
    }
    val state by explorer.state.collectAsStateWithLifecycle()
    val sheet = rememberSaveable(saver = AnchoredDraggableState.Saver()) { AnchoredDraggableState(ExplorerSheet.HALF) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // Keep horizontal positions outside the lazy sheet, including across a detail round trip.
    val spotRow = rememberLazyListState()
    val questPager = rememberPagerState { state.quests.value?.items?.size ?: 0 }
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    // Inserting a leading status item normally keeps the previously visible row anchored.
    // Bring new feedback into view without changing the position on a routine refresh.
    LaunchedEffect(state.locationUnavailable, state.zoomRequired, state.viewportOnly) {
        if (state.locationUnavailable || state.zoomRequired || state.viewportOnly) {
            list.scrollToItem(0)
            if (sheet.currentValue == ExplorerSheet.COMPACT) sheet.animateTo(ExplorerSheet.HALF)
        }
    }
    // Only present a full result for an explicit location request. Panning stays on the map.
    var awaitingPosition by rememberSaveable { mutableStateOf(false) }
    fun position() {
        if (locate == null) return
        val status = locationStatus()
        awaitingPosition = status == TravelerMapLocationStatus.READY
        explorer.position(status, locate)
    }
    LaunchedEffect(awaitingPosition, state.locating, state.locationUnavailable, state.location, state.markers, state.zoomRequired) {
        if (!awaitingPosition || state.locating || state.location.loading) return@LaunchedEffect
        when {
            state.locationUnavailable -> {
                if (locationStatus() == TravelerMapLocationStatus.PERMISSION_REQUIRED) explorer.showPositionFeedback(true)
            }
            state.location.failure != null || !state.viewportOnly || state.zoomRequired -> Unit
            state.markers.loading -> return@LaunchedEffect
            state.markers.value?.markers?.isEmpty() == true && state.markers.failure == null ->
                explorer.showPositionFeedback(false)
        }
        awaitingPosition = false
    }
    var lastContext by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.location.value?.id) {
        state.location.value?.id?.let { id ->
            if (lastContext != null && lastContext != id) {
                list.scrollToItem(0)
                spotRow.requestScrollToItem(0)
                questPager.requestScrollToPage(0)
                sheet.animateTo(ExplorerSheet.HALF)
            }
            lastContext = id
        }
    }
    backHandler(state.overlay != ExplorerOverlay.NONE || sheet.currentValue == ExplorerSheet.FULL) {
        focus.clearFocus()
        if (state.overlay != ExplorerOverlay.NONE) explorer.closeOverlay()
        else scope.launch { sheet.animateTo(ExplorerSheet.HALF) }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)).testTag("explorer-content")) {
        val viewportHeight = maxHeight
        val height = with(density) { viewportHeight.toPx() }
        val narrow = maxWidth <= 365.dp
        val available = (maxWidth - FloopelSpace.gutter * 2).coerceAtLeast(1.dp)
        val spotWidth = if (state.spots.value?.size == 1) available
            else (available * .68f).coerceIn(180.dp, 246.dp).coerceAtMost(available)
        // Keep the Quest rail below a full-width single photo inside the half sheet.
        val panelHeight = 265.dp + spotWidth / ExplorerPhotoRatio
        val half = (height - with(density) { panelHeight.toPx() }).coerceAtLeast(height * .25f)
        val compact = (height - with(density) { 180.dp.toPx() }).coerceAtLeast(half + 1f)
        SideEffect { sheet.updateAnchors(DraggableAnchors { ExplorerSheet.FULL at 0f; ExplorerSheet.HALF at half; ExplorerSheet.COMPACT at compact }) }
        val top = sheet.offset.takeUnless { it.isNaN() } ?: half
        val pullEnabled = canRefresh && state.overlay == ExplorerOverlay.NONE && !state.locating
        val nested = remember(sheet, list, half, compact, pullEnabled) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    if (source == NestedScrollSource.UserInput && available.y < 0 && sheet.requireOffset() > 0)
                        Offset(0f, sheet.dispatchRawDelta(available.y)) else Offset.Zero
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (!pullEnabled && source == NestedScrollSource.UserInput && available.y > 0 && !list.canScrollBackward)
                        Offset(0f, sheet.dispatchRawDelta(available.y)) else Offset.Zero
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (abs(available.x) > abs(available.y)) return Velocity.Zero
                    // The list owns downward pulls. Only a drag on the handle should collapse it.
                    if (pullEnabled && available.y > 0 && sheet.requireOffset() == 0f) return Velocity.Zero
                    if (sheet.requireOffset() <= 0 && list.canScrollBackward) return Velocity.Zero
                    if (sheet.requireOffset() == 0f && available.y < 0) return Velocity.Zero
                    val positions = listOf(ExplorerSheet.FULL to 0f, ExplorerSheet.HALF to half, ExplorerSheet.COMPACT to compact)
                    val current = sheet.requireOffset()
                    val target = when {
                        available.y < -500 -> positions.lastOrNull { it.second < current - 1 }?.first ?: ExplorerSheet.FULL
                        available.y > 500 -> positions.firstOrNull { it.second > current + 1 }?.first ?: ExplorerSheet.COMPACT
                        else -> positions.minBy { abs(it.second - current) }.first
                    }
                    sheet.animateTo(target)
                    return Velocity(0f, available.y)
                }
            }
        }
        Box(Modifier.fillMaxSize().then(if (state.overlay == ExplorerOverlay.NONE) Modifier else Modifier.clearAndSetSemantics {})) {
            val location = state.location.value.takeUnless { state.viewportOnly }
            val spotsOnMap = remember(state.markers.value) {
                state.markers.value?.markers.orEmpty().filter { it.geo?.validMapPoint() == true }
            }
            val nearby = remember(state.markers.value, state.spots.value, state.camera, state.focusedSpot,
                state.viewportOnly, state.zoomRequired) { state.nearbySpots() }
            val previewId = nearby.firstOrNull()?.id
            var lastFirstSpot by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(previewId) {
                if (lastFirstSpot != null && lastFirstSpot != previewId) {
                    spotRow.requestScrollToItem(0)
                    list.scrollToItem(0)
                }
                lastFirstSpot = previewId
            }
            // The sheet offset can change every frame without changing any pin.
            val pins = remember(spotsOnMap, state.focusedSpot, previewId, state.fallbackMarkerId, location, state.markers.value == null, state.zoomRequired) {
                val selectedId = sequenceOf(state.focusedSpot, previewId, state.fallbackMarkerId)
                    .filterNotNull().firstOrNull { id -> spotsOnMap.any { it.id == id } }
                    ?: spotsOnMap.firstOrNull()?.id
                spotsOnMap.map {
                    TravelerMapPin(it.id, it.title, it.geo!!, selected = it.id == selectedId,
                        spotMarker = ExplorerSpotMarker(it.categorySlug, it.markerStyle))
                }.ifEmpty {
                    listOfNotNull(location?.takeIf { state.markers.value == null && !state.zoomRequired &&
                        it.geo?.validMapPoint() == true }?.let {
                        TravelerMapPin(it.id, it.title, it.geo!!, location = true)
                    })
                }
            }
            val camera = state.camera
            // The first flow collection can arrive after the effect. Never hand the SDK a
            // world camera while a permitted first fix is still being resolved.
            if (camera.key == "initial" && startAtDevice && !state.locationUnavailable &&
                state.location.value == null && state.location.failure == null) {
                Spacer(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow))
            } else TravelerMapContent(TravelerMapRequest(camera, pins, labels = true, bottomPaddingDp = with(density) { (height - top).toDp().value + 12f },
                // Search occupies 17 + 56 dp. Reserve the target row only when it is drawn.
                topPaddingDp = if (location == null) 78f else 126f, showUserLocation = locate != null), renderer,
                Modifier.fillMaxSize(), selected = { id ->
                    if (id == location?.id) location.let(navigation::openEntry)
                    else spotsOnMap.firstOrNull { it.id == id && it.kind == CatalogKind.SPOT }?.let { spot ->
                        navigation.open(TravelerRoute(Destination.DETAIL, spot.id, CatalogKind.SPOT.name,
                            slug = spot.slug, markerPreview = true))
                    }
                }, gestureStarted = explorer::gestureStarted, viewport = { explorer.viewport(it, cameraKey = camera.key) })
            val expanded = sheet.currentValue == ExplorerSheet.FULL
            if (!expanded) Column(Modifier.fillMaxWidth().padding(top = 17.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                JournalSearch(Modifier.padding(horizontal = FloopelSpace.gutter), openSearch,
                    location?.let { s(Res.string.journal_search_area, it.title) } ?: s(Res.string.location_search_title), "explorer-search")
                if (location != null) ExplorerTargets(location, navigation, narrow, onMap = true)
            }
            if (locate != null && top > with(density) { 64.dp.toPx() }) Surface(
                onClick = ::position, modifier = Modifier.align(Alignment.TopEnd)
                    .padding(end = 16.dp).zIndex(1f).offset { IntOffset(0, (top - with(density) { 36.dp.toPx() }).roundToInt()) }
                    .size(48.dp).testTag("explorer-my-location"), shape = FloopelShape.pill,
                color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, enabled = !state.locating) {
                Box(contentAlignment = Alignment.Center) {
                    if (state.locating) LoadingBlock(Modifier.size(24.dp), shape = androidx.compose.foundation.shape.CircleShape)
                    else Icon(FloopelIcons.MyLocation, s(Res.string.map_my_location), Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Surface(Modifier.fillMaxWidth().height(viewportHeight).offset { IntOffset(0, top.roundToInt()) }
                .nestedScroll(nested).testTag("explorer-sheet"), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface) {
                Column {
                    val expand = s(Res.string.map_expand_sheet)
                    val collapse = s(Res.string.map_collapse_sheet)
                    Box(Modifier.fillMaxWidth().height(if (expanded) 48.dp else 58.dp).anchoredDraggable(sheet, Orientation.Vertical)
                        .clickable(role = Role.Button, onClickLabel = if (expanded) collapse else expand) {
                            scope.launch { list.scrollToItem(0); sheet.animateTo(if (expanded) ExplorerSheet.HALF else ExplorerSheet.FULL) }
                        }.semantics { contentDescription = if (expanded) collapse else expand }.testTag("explorer-sheet-handle"), Alignment.TopCenter) {
                        Spacer(Modifier.padding(top = 22.dp).size(40.dp, 4.dp).clip(FloopelShape.pill).background(MaterialTheme.colorScheme.outlineVariant))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter).heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(s(Res.string.journal_nearby), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp)
                        TextButton({
                            scope.launch { list.scrollToItem(0); sheet.animateTo(if (expanded) ExplorerSheet.HALF else ExplorerSheet.FULL) }
                        }, Modifier.testTag("explorer-sheet-toggle")) {
                            Text(s(if (expanded) Res.string.journal_map else Res.string.see_all))
                            Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp).rotate(if (expanded) 90f else -90f))
                        }
                    }
                    if (expanded) Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { if (location != null) ExplorerTargets(location, navigation, narrow, onMap = false) }
                        IconButton(openSearch, Modifier.testTag("explorer-search")) {
                            JournalIcon("search", 22.dp, MaterialTheme.colorScheme.primary, s(Res.string.location_search_title))
                        }
                    }
                    // The handle drags the sheet. Overscroll in the list refreshes only the visible area.
                    TravelerContentBox(Modifier.weight(1f).fillMaxWidth(), location?.id,
                        pullEnabled, refresh) {
                    LazyColumn(Modifier.fillMaxSize().testTag("explorer-sheet-content"), state = list,
                        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 14.dp)) {
                        val failures = listOfNotNull(state.location.failure, state.markers.failure) +
                            if (location == null) emptyList() else listOfNotNull(state.spots.failure,
                                state.quests.failure, state.trips.failure, state.stories.failure, state.children.failure)
                        if (failures.isNotEmpty()) item("read-errors") {
                            ReadErrors(*failures.toTypedArray(), modifier = Modifier.padding(horizontal = FloopelSpace.gutter),
                                retry = explorer::retry)
                        }
                        if (state.location.failure == null && (state.location.loading || state.locationUnavailable)) item("location-status") {
                            Column(Modifier.padding(horizontal = FloopelSpace.gutter)) {
                                if (state.location.loading) LoadingTextBlock(1)
                                else Body(s(Res.string.map_location_unavailable))
                            }
                        }
                        if (state.zoomRequired || (state.markers.value?.truncated == true &&
                            !state.markers.loading && state.markers.failure == null)) {
                            item("zoom-required") {
                                TextButton(explorer::showLimit, Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                                    .testTag("map-limit-notice")) {
                                    Text(s(if (state.zoomRequired) Res.string.map_zoom_required else Res.string.map_zoom_for_spots))
                                }
                            }
                        }
                        if (!state.zoomRequired && state.markers.failure == null) {
                            item("nearby-spots") {
                                when {
                                    state.markers.loading && nearby.isEmpty() -> ExplorerSpotsLoading(spotWidth, expanded)
                                    state.markers.value != null && nearby.isEmpty() -> MapEmptyActions(
                                        state.camera.zoom, explorer::widenArea, openSearch)
                                    nearby.isNotEmpty() -> ExplorerSpots(nearby, spotWidth, navigation::openEntry, expanded, spotRow)
                                    state.spots.loading && location != null -> ExplorerSpotsLoading(spotWidth, expanded)
                                }
                            }
                        }
                        if (location != null) {
                            if (state.quests.loading || !state.quests.value?.items.isNullOrEmpty()) {
                                item("quests-${location.id}") {
                                    ReadValue(state.quests, loading = { ExplorerQuestsLoading() }) { page ->
                                        Spacer(Modifier.height(if (expanded) 5.dp else 6.dp))
                                        ExplorerQuestCarousel(page.items, questPager) { navigation.open(TravelerRoute(Destination.QUEST, it.slug)) }
                                    }
                                }
                            }
                            if (state.trips.loading || !state.trips.value?.items.isNullOrEmpty()) {
                                item("trips-${location.id}") {
                                    ExplorerPreviewSection("trips", s(Res.string.open_trip), state.trips,
                                        { navigation.open(TravelerRoute(Destination.OPEN_TRIPS, location.id, mapArea = true)) },
                                        { page -> page.items.distinctBy { it.id } }, loading = { ExplorerRowsLoading(trips = true) }) { trip ->
                                        ExplorerTripRow(trip) { navigation.openTrip(trip.id) }
                                    }
                                }
                            }
                            if (state.stories.loading || !state.stories.value?.items.isNullOrEmpty()) {
                                item("articles-${location.id}") {
                                    ExplorerPreviewSection("articles", s(Res.string.location_articles), state.stories,
                                        { navigation.open(TravelerRoute(Destination.CATALOG, location.id, CatalogKind.STORY.name, mapArea = true)) },
                                        { page -> page.items.distinctBy { it.id } }, loading = { ExplorerRowsLoading(trips = false) }) { article ->
                                        ExplorerArticleRow(article) { navigation.openEntry(article) }
                                    }
                                }
                            }
                            if (state.children.value?.isNotEmpty() == true) item("children-${location.id}") {
                                Column(Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(s(Res.string.map_subregions), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp))
                                    state.children.value.orEmpty().forEach { child ->
                                        FloopelDiscoveryCard(child.title, { Media(child.coverUrl, it) }, true,
                                            { explorer.select(child); scope.launch { list.scrollToItem(0) } }, Modifier.fillMaxWidth(),
                                            category = child.ancestors.joinToString(", ") { it.name }, listImageSize = DpSize(64.dp, 64.dp))
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
        if (state.overlay == ExplorerOverlay.LIMITED) {
            val area = state.location.value?.title?.takeIf { !state.viewportOnly && state.location.failure == null &&
                !state.location.loading && it.isNotBlank() }
            val current = state.markers
            val pins = current.value?.markers.orEmpty().filter {
                it.kind == CatalogKind.SPOT && it.id.isNotBlank() && it.title.isNotBlank() && it.geo?.validMapPoint() == true
            }
            val spot = (pins.firstOrNull { it.id == state.focusedSpot } ?: pins.firstOrNull())
                ?.takeIf { !current.loading && current.failure == null && current.value?.truncated == true }
            Surface(Modifier.fillMaxSize().testTag("explorer-overlay")) {
                Column {
                    JournalToolbar(area?.let { s(Res.string.map_named_area, it) } ?: s(Res.string.map_area), explorer::closeOverlay)
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        StatusHeading(s(Res.string.map_limit_title), s(Res.string.map_limit_help))
                        if (spot != null) FloopelButton(s(Res.string.map_open_spot, spot.title), {
                            explorer.closeOverlay()
                            navigation.open(TravelerRoute(Destination.DETAIL, spot.id, CatalogKind.SPOT.name,
                                slug = spot.slug, markerPreview = true))
                        }, Modifier.fillMaxWidth().testTag("map-limit-preview"), secondary = true, inset = false)
                        FloopelButton(s(Res.string.map_smaller_area), explorer::narrowArea,
                            Modifier.fillMaxWidth().testTag("map-limit-narrow"), inset = false,
                            enabled = state.camera.points.size == 1 && state.camera.zoom < 21f)
                        FloopelButton(s(Res.string.map_places), {
                            explorer.closeOverlay()
                            navigation.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.SPOT.name))
                        }, Modifier.fillMaxWidth().testTag("map-limit-places"), secondary = true, inset = false)
                    }
                }
            }
        } else if (state.overlay == ExplorerOverlay.PERMISSION) {
            Surface(Modifier.fillMaxSize().testTag("explorer-overlay")) {
                Column {
                    JournalToolbar(s(Res.string.explorer_permission_title), explorer::closeOverlay)
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp, 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        StatusTitle(s(Res.string.explorer_permission_ask))
                        Text(s(Res.string.explorer_permission_manual), style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                            lineHeightStyle = FloopelCatalogTypography.metadata.lineHeightStyle))
                        FloopelButton(s(Res.string.gps_ask_allow), {
                            if (locate != null) {
                                val status = locationStatus()
                                awaitingPosition = status == TravelerMapLocationStatus.READY ||
                                    status == TravelerMapLocationStatus.PERMISSION_REQUIRED
                                explorer.confirmPosition(status, locate)
                            }
                        }, Modifier.fillMaxWidth().testTag("map-allow"), enabled = locate != null, inset = false)
                        FloopelButton(s(Res.string.journal_deny), explorer::declinePosition,
                            Modifier.fillMaxWidth().testTag("map-decline"), secondary = true, inset = false)
                    }
                }
            }
        } else if (state.overlay == ExplorerOverlay.DENIED || state.overlay == ExplorerOverlay.EMPTY) {
            val denied = state.overlay == ExplorerOverlay.DENIED
            Surface(Modifier.fillMaxSize().testTag("explorer-overlay")) {
                Column {
                    JournalToolbar(s(if (denied) Res.string.map_location_field else Res.string.map_area), explorer::closeOverlay)
                    if (denied) {
                        ActionFeedback(s(Res.string.map_denied), s(Res.string.map_denied_body)) {
                            FloopelButton(s(Res.string.quest_filter_choose_location), openSearch,
                                Modifier.fillMaxWidth().testTag("map-manual"), inset = false)
                            FloopelButton(s(Res.string.retry), { explorer.closeOverlay(); position() },
                                Modifier.fillMaxWidth().testTag("map-retry"), secondary = true, inset = false)
                        }
                    } else Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
                        MapEmptyActions(state.camera.zoom, explorer::widenArea, openSearch)
                    }
                }
            }
        } else if (state.overlay != ExplorerOverlay.NONE) ExplorerOverlayScreen(state, explorer, locate, openSearch) {
            focus.clearFocus(); explorer.closeOverlay()
        }
    }
}

@Composable
private fun MapEmptyActions(zoom: Float, widen: () -> Unit, search: () -> Unit) {
    Column(Modifier.padding(horizontal = FloopelSpace.gutter), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        StatusHeading(s(Res.string.map_empty_title), s(Res.string.map_empty_explainer))
        FloopelButton(s(Res.string.map_widen), widen, Modifier.fillMaxWidth().testTag("map-widen"),
            enabled = zoom > 2f, inset = false)
        FloopelButton(s(Res.string.journal_search), search, Modifier.fillMaxWidth(), secondary = true, inset = false)
    }
}

@Composable
private fun ExplorerTargets(location: CatalogEntry, navigation: TravelerViewModel, narrow: Boolean, onMap: Boolean) {
    val regularSheet = !narrow && !onMap
    val targets = listOf(
        Res.string.stop_spot_fallback to TravelerRoute(Destination.CATALOG, location.id, CatalogKind.SPOT.name),
        Res.string.quests to TravelerRoute(Destination.QUESTS, location.id),
        Res.string.open_trip to TravelerRoute(Destination.OPEN_TRIPS, location.id),
        Res.string.article_title to TravelerRoute(Destination.CATALOG, location.id, CatalogKind.STORY.name),
    )
    LazyRow(contentPadding = PaddingValues(start = FloopelSpace.gutter, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp)) {
        items(targets) { (title, route) ->
            val minimumWidth = if (!regularSheet) 0.dp else when (title) {
                Res.string.stop_spot_fallback -> 55.dp
                Res.string.quests -> 63.dp
                Res.string.open_trip -> 88.dp
                else -> 66.dp
            }
            Box(Modifier.testTag("explorer-target-${route.destination}-${route.extra}")
                .clickable(role = Role.Button) { navigation.open(route.copy(mapArea = true)) }
                .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(min = minimumWidth).heightIn(min = 32.dp)
                    .background(if (onMap) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
                        FloopelShape.pill)
                    .padding(horizontal = if (narrow) 6.dp else 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center) {
                    Text(s(title), fontSize = if (narrow) 12.sp else 13.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = if (regularSheet) 0.sp else MaterialTheme.typography.labelMedium.letterSpacing,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium.copy(lineHeight = 18.sp,
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                }
            }
        }
    }
}

@Composable
private fun ExplorerSpotsLoading(width: Dp, expanded: Boolean) {
    LoadingLayout(Modifier.testTag("explorer-spots-loading")) { phase ->
        Row(Modifier.fillMaxWidth().padding(start = FloopelSpace.gutter),
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
            repeat(2) {
                Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(if (expanded) 8.dp else 6.dp)) {
                    LoadingBlock(Modifier.fillMaxWidth().height(width / ExplorerPhotoRatio), phase, shape = FloopelShape.control)
                    LoadingBlock(Modifier.fillMaxWidth(.86f).height(18.dp), phase)
                    LoadingBlock(Modifier.fillMaxWidth(.54f).height(14.dp), phase)
                }
            }
        }
    }
}

@Composable
private fun ExplorerQuestsLoading() {
    LoadingLayout { phase ->
        Row(Modifier.fillMaxWidth().padding(start = FloopelSpace.gutter),
            horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
            LoadingBlock(Modifier.weight(1f).height(78.dp), phase, shape = RoundedCornerShape(16.dp))
            LoadingBlock(Modifier.width(60.dp - FloopelSpace.medium).height(78.dp), phase, shape = RoundedCornerShape(16.dp))
        }
    }
}

@Composable
private fun ExplorerSpots(spots: List<CatalogEntry>, width: Dp, open: (CatalogEntry) -> Unit, expanded: Boolean,
    scroll: LazyListState) {
    LazyRow(Modifier.fillMaxWidth().testTag("explorer-spots"), state = scroll, contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
        horizontalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        items(spots, key = { it.id }) { spot ->
            Column(Modifier.width(width).testTag("explorer-spot-${spot.id}").clickable(role = Role.Button) { open(spot) },
                verticalArrangement = Arrangement.spacedBy(if (expanded) 8.dp else 6.dp)) {
                SpotPhoto(spot, Modifier.aspectRatio(ExplorerPhotoRatio).clip(FloopelShape.control).testTag("explorer-photo-${spot.id}"))
                Text(spot.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val area = listOfNotNull(spot.nearestAreaName(), spot.category)
                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                if (area.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    JournalIcon("pin", 12.dp, MaterialTheme.colorScheme.primary)
                    Text(area, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun ExplorerQuestCarousel(quests: List<LocationQuest>, pager: PagerState = rememberPagerState { quests.size },
    markerPreview: Boolean = false, open: (LocationQuest) -> Unit) {
    if (quests.isEmpty()) return
    // A full-width swipe can already move one whole card during the drag. In that case
    // leave the pager to settle at the nearest page without another velocity-based jump.
    val oneCard = remember(pager) {
        object : NestedScrollConnection {
            private var start: Int? = null
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.x != 0f && start == null) start = pager.currentPage
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                val origin = start
                start = null
                return if (origin != null && pager.currentPage != origin) Velocity(available.x, 0f) else Velocity.Zero
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth - if (quests.size == 1) 40.dp else 80.dp
        HorizontalPager(pager, Modifier.fillMaxWidth().testTag("explorer-quests").nestedScroll(oneCard),
            pageSize = PageSize.Fixed(width.coerceAtLeast(1.dp)), pageSpacing = FloopelSpace.medium,
            contentPadding = PaddingValues(start = FloopelSpace.gutter, end = if (quests.size == 1) 20.dp else 60.dp),
            key = { quests[it].id }) { index ->
            val quest = quests[index]
            val highlighted = index == 0 && !(markerPreview && quest.participationMode == "group")
            AreaQuestCard(quest, Modifier.fillMaxWidth(), explorer = true, primary = highlighted) { open(quest) }
        }
    }
}


/** The same authorized Spot reader feeds both this marker preview and the detailed destination.
 * A marker has no authority over related items. Only use results scoped to the selected Spot. */
@Composable
internal fun ExplorerMarkerSummary(state: TravelerState, model: TravelerViewModel,
    renderer: TravelerMapRenderer?, nearby: List<CatalogEntry>) {
    val spot = state.detail.value?.takeIf { it.id == state.route.id && it.kind == CatalogKind.SPOT }
    val content = state.spotContent.takeIf { it.id == spot?.id }
    val failures = listOfNotNull(state.detail.failure, content?.quests?.failure, content?.trips?.failure,
        content?.articles?.failure)
    val sectionTitle = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp,
        fontWeight = FontWeight.Bold, letterSpacing = (-0.45).sp)
    val gutter = Modifier.fillMaxWidth().padding(horizontal = FloopelSpace.gutter)
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(spot?.title ?: s(Res.string.spot_detail), model::back)
        LazyColumn(Modifier.fillMaxSize().testTag("marker-preview"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (failures.isNotEmpty()) item("read-errors") {
                ReadErrors(*failures.toTypedArray(), modifier = gutter, retry = model::refresh)
            }
            if (spot == null) {
                if (state.detail.loading) item {
                    LoadingLayout(gutter) { phase ->
                        LoadingListItems(phase, 1)
                        Spacer(Modifier.height(14.dp))
                        LoadingBlock(Modifier.fillMaxWidth(.94f).height(16.dp), phase)
                        Spacer(Modifier.height(8.dp))
                        LoadingBlock(Modifier.fillMaxWidth(.6f).height(16.dp), phase)
                    }
                }
                return@LazyColumn
            }
            val open = { model.openEntry(spot) }
            item("marker-spot") {
                Box(gutter) {
                    ExplorerPreviewRow("marker-spot", spot.title, 76.dp, open, leading = {
                        Media(spot.coverUrl, Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(12.dp)))
                    }, subtitle = listOfNotNull(spot.category, spot.nearestAreaName() ?: content?.location?.value?.title)
                        .filter(String::isNotBlank).distinct().joinToString(" · "), marker = true)
                }
            }
            spot.subtitle?.takeIf(String::isNotBlank)?.let { summary ->
                item { Text(summary, gutter, style = MaterialTheme.typography.bodyLarge) }
            }
            item {
                Box(gutter) {
                    FloopelButton(s(Res.string.review_spot), open, Modifier.fillMaxWidth().testTag("marker-detail"), inset = false)
                }
            }
            if (content == null) return@LazyColumn
            item("marker-quests") {
                ReadValue(content.quests, loading = { ExplorerQuestsLoading() }) { page ->
                    ExplorerQuestCarousel(page.items, markerPreview = true) { model.open(TravelerRoute(Destination.QUEST, it.slug)) }
                }
            }
            item("marker-trips") {
                Column(gutter) {
                    ReadValue(content.trips, loading = { ExplorerRowsLoading(trips = true, heading = true) }) { page ->
                        if (page.items.isNotEmpty()) {
                            Text(s(Res.string.open_trip), Modifier.padding(top = 10.dp, bottom = 22.5.dp).heightIn(min = 22.dp), style = sectionTitle)
                            page.items.take(2).forEachIndexed { index, trip ->
                                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 14.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant)
                                ExplorerTripRow(trip) { model.openTrip(trip.id) }
                            }
                        }
                    }
                }
            }
            item("marker-articles") {
                Column(gutter) {
                    ReadValue(content.articles, loading = { ExplorerRowsLoading(trips = false, heading = true) }) { page ->
                        if (page.items.isNotEmpty()) {
                            Text(s(Res.string.location_articles), Modifier.padding(top = 10.dp, bottom = 22.dp).heightIn(min = 22.dp), style = sectionTitle)
                            page.items.take(2).forEachIndexed { index, article ->
                                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 14.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant)
                                ExplorerArticleRow(article) { model.openEntry(article) }
                            }
                        }
                    }
                }
            }
            val point = spot.geo?.takeIf { it.validMapPoint() }
            if (renderer != null && point != null && state.detail.failure == null && !state.detail.loading) {
                item("marker-map") {
                    // Spot detail has no marker fields. Keep the style from this Spot's viewport.
                    val marker = nearby.firstOrNull { it.kind == CatalogKind.SPOT && it.id == spot.id }
                    val selected = if (marker == null) spot else spot.copy(
                        categorySlug = marker.categorySlug, markerStyle = marker.markerStyle)
                    val entries = (listOf(selected) + nearby).distinctBy { it.id }
                    val pins = entries.mapNotNull { entry ->
                        entry.geo?.takeIf { it.validMapPoint() }?.let {
                            TravelerMapPin(entry.id, entry.title, it, selected = entry.id == spot.id,
                                spotMarker = if (entry.kind == CatalogKind.SPOT) ExplorerSpotMarker(entry.categorySlug, entry.markerStyle) else null)
                        }
                    }
                    val camera = TravelerMapCamera("marker-${spot.id}", listOf(point), zoom = 15f)
                    TravelerMapContent(TravelerMapRequest(camera, pins, labels = true), renderer,
                        Modifier.fillMaxWidth().height(332.dp).testTag("marker-map"),
                        selected = { id -> entries.firstOrNull { it.id == id }?.let(model::openEntry) })
                }
            }
        }
    }
}
