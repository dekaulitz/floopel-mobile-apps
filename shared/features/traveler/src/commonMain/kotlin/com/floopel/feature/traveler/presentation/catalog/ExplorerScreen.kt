package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class ExplorerSheet { FULL, HALF, COMPACT }

/** Figma 5:284, 16:475, 313:5166: persistent map, three sheet anchors, sticky handle/search. */
@Composable
internal fun ExplorerScreen(explorer: ExplorerViewModel, navigation: TravelerViewModel, language: String,
    renderer: TravelerMapRenderer?, locate: (suspend () -> GeoPoint?)?,
    locationStatus: () -> TravelerMapLocationStatus,
    backHandler: @Composable (Boolean, () -> Unit) -> Unit, openSearch: () -> Unit) {
    DisposableEffect(explorer, language) { explorer.attach(language); onDispose { explorer.detach() } }
    val state by explorer.state.collectAsStateWithLifecycle()
    val sheet = rememberSaveable(saver = AnchoredDraggableState.Saver()) { AnchoredDraggableState(ExplorerSheet.HALF) }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    var lastContext by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.location.value?.id) {
        state.location.value?.id?.let { id ->
            if (lastContext != null && lastContext != id) { list.scrollToItem(0); sheet.animateTo(ExplorerSheet.HALF) }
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
        val half = height * 0.54f
        val compact = (height - with(density) { 180.dp.toPx() }).coerceAtLeast(half + 1f)
        SideEffect { sheet.updateAnchors(DraggableAnchors { ExplorerSheet.FULL at 0f; ExplorerSheet.HALF at half; ExplorerSheet.COMPACT at compact }) }
        val top = sheet.offset.takeUnless { it.isNaN() } ?: half
        val nested = remember(sheet, list, half, compact) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    if (source == NestedScrollSource.UserInput && available.y < 0 && sheet.requireOffset() > 0)
                        Offset(0f, sheet.dispatchRawDelta(available.y)) else Offset.Zero
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (source == NestedScrollSource.UserInput && available.y > 0 && !list.canScrollBackward)
                        Offset(0f, sheet.dispatchRawDelta(available.y)) else Offset.Zero
                override suspend fun onPreFling(available: Velocity): Velocity {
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
                    return available
                }
            }
        }
        Box(Modifier.fillMaxSize().then(if (state.overlay == ExplorerOverlay.NONE) Modifier else Modifier.clearAndSetSemantics {})) {
        val location = state.location.value
        val previewSpot = state.spots.value?.firstOrNull { it.geo?.validMapPoint() == true }
        val spotPhotos = state.spots.value.orEmpty().associateBy { it.id }
        val pins = (state.markers.value?.markers.orEmpty() + listOfNotNull(location)).filter { it.geo?.validMapPoint() == true }
            .distinctBy { it.id }.map { TravelerMapPin(it.id, it.title, it.geo!!, it.kind == CatalogKind.LOCATION,
                it.id == previewSpot?.id, imageUrl = if (it.kind == CatalogKind.SPOT) it.coverUrl ?: spotPhotos[it.id]?.coverUrl else null) }
        TravelerMapContent(TravelerMapRequest(state.camera, pins, bottomPaddingDp = with(density) { (height - top).toDp().value },
            showUserLocation = locate != null), renderer,
            Modifier.fillMaxSize(), selected = { id ->
                if (id == location?.id) location.let(navigation::openEntry)
                else state.markers.value?.markers?.firstOrNull { it.id == id }?.let(navigation::openEntry)
            }, viewport = explorer::viewport)
        if (locate != null && top > with(density) { 64.dp.toPx() }) Surface(
            onClick = { explorer.position(locationStatus(), locate) }, modifier = Modifier.align(Alignment.TopEnd)
                .padding(end = 16.dp).offset { IntOffset(0, (top - with(density) { 64.dp.toPx() }).roundToInt()) }
                .size(48.dp).testTag("explorer-my-location"), shape = FloopelShape.pill,
            color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, enabled = !state.locating) {
            Box(contentAlignment = Alignment.Center) {
                if (state.locating) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(FloopelIcons.MyLocation, s(Res.string.map_my_location), Modifier.size(24.dp))
            }
        }
        Surface(Modifier.fillMaxWidth().height(viewportHeight).offset { IntOffset(0, top.roundToInt()) }
            .nestedScroll(nested).testTag("explorer-sheet"), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface) {
            Column {
                val expand = s(Res.string.map_expand_sheet)
                val collapse = s(Res.string.map_collapse_sheet)
                val expanded = sheet.currentValue == ExplorerSheet.FULL
                Box(Modifier.fillMaxWidth().height(48.dp).anchoredDraggable(sheet, Orientation.Vertical)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) collapse else expand) {
                        scope.launch { sheet.animateTo(if (expanded) ExplorerSheet.COMPACT else ExplorerSheet.FULL) }
                    }.semantics { contentDescription = if (expanded) collapse else expand }.testTag("explorer-sheet-handle"), Alignment.TopCenter) {
                    Spacer(Modifier.padding(top = 18.dp).size(42.dp, 4.dp).clip(FloopelShape.pill).background(MaterialTheme.colorScheme.onSurfaceVariant))
                }
                val searchLabel = s(Res.string.location_search_title)
                Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    FloopelSearchField("", {}, searchLabel, Modifier.fillMaxWidth().clearAndSetSemantics {})
                    Spacer(Modifier.matchParentSize().clickable(role = Role.Button, onClick = openSearch)
                        .semantics { contentDescription = searchLabel }.testTag("explorer-search"))
                }
                if (location != null && sheet.currentValue != ExplorerSheet.COMPACT) {
                    LazyRow(contentPadding = PaddingValues(horizontal = FloopelSpace.gutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val targets = listOf(
                            Res.string.stop_spot_fallback to TravelerRoute(Destination.CATALOG, location.id, CatalogKind.SPOT.name),
                            Res.string.quests to TravelerRoute(Destination.QUESTS, location.id),
                            Res.string.open_trip to TravelerRoute(Destination.OPEN_TRIPS, location.id),
                            Res.string.article_title to TravelerRoute(Destination.CATALOG, location.id, CatalogKind.STORY.name),
                        )
                        items(targets) { (title, route) ->
                            FloopelFilterChip(false, { navigation.open(route) }, { Text(s(title), style = MaterialTheme.typography.labelMedium) })
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("explorer-sheet-content"), state = list,
                    contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        item(key = "identity") { Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (location != null) {
                                Text(location.title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.4.sp, fontWeight = FontWeight.Medium))
                                val parent = location.ancestors.joinToString(", ") { it.name }.ifBlank { location.subtitle.orEmpty() }
                                if (parent.isNotBlank()) Text(parent, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.55.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state.location.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            state.location.failure?.let { ErrorPanel(it, explorer::retry) }
                            if (state.locationUnavailable) Body(s(Res.string.map_location_unavailable))
                        } }
                        if (sheet.currentValue == ExplorerSheet.COMPACT) item { Text(s(Res.string.map_explore_hint), Modifier.padding(horizontal = 16.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        else if (location != null) {
                            if (state.children.value?.isNotEmpty() == true) item { ExplorerSection(s(Res.string.map_subregions), null) {
                                state.children.value.orEmpty().forEach { child -> FloopelDiscoveryCard(child.title, { Media(child.coverUrl, it) }, true,
                                    { explorer.select(child); scope.launch { list.scrollToItem(0) } }, Modifier.fillMaxWidth(),
                                    category = child.ancestors.joinToString(", ") { it.name }, listImageSize = DpSize(64.dp, 64.dp)) }
                            } }
                            item { ExplorerSection(s(Res.string.location_spots, location.title), { navigation.open(TravelerRoute(Destination.CATALOG, location.id, CatalogKind.SPOT.name)) }) {
                                ReadContent(state.spots, explorer::retry) { spots ->
                                    if (spots.isEmpty()) EmptyContent()
                                    val spotRail = rememberLazyListState()
                                    val snap = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(
                                        lazyListState = spotRail, snapPosition = androidx.compose.foundation.gestures.snapping.SnapPosition.Start)
                                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val width = if (spots.size == 1) maxWidth else (maxWidth * .82f).coerceAtMost(312.dp)
                                    LazyRow(Modifier.fillMaxWidth(), state = spotRail, flingBehavior = snap,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(spots, key = { it.id }) { spot ->
                                        val decimal = s(Res.string.catalog_decimal_separator)
                                        val score = spot.aiReference?.takeUnless { it.suppressed }?.score?.takeIf { it.isFinite() && it in 0.0..5.0 }
                                        val reference = listOfNotNull(score?.let { s(Res.string.location_rating, catalogScore(it, decimal)) },
                                            spot.commentCount?.takeIf { it >= 0 }?.let { s(Res.string.catalog_comments_label, catalogCount(it, decimal)) }).joinToString(" · ").takeIf(String::isNotBlank)
                                        FloopelDiscoveryCard(spot.title, { Media(spot.coverUrl, it) }, true, { navigation.openEntry(spot) }, Modifier.width(width),
                                            framed = false, category = location.title, listImageSize = DpSize(80.dp, 80.dp), listPadding = 8.dp, listGap = 8.dp,
                                            listImageShape = FloopelShape.thumbnail, titleStyle = FloopelCatalogTypography.discoveryTitle,
                                            categoryStyle = FloopelCatalogTypography.discoveryCategory,
                                            referenceLabel = reference, referenceStyle = FloopelCatalogTypography.discoveryReference)
                                    } }
                                    }
                                }
                            } }
                            item { ExplorerSection(s(Res.string.location_untaken_quests), { navigation.open(TravelerRoute(Destination.QUESTS, location.id)) }) {
                                ReadContent(state.quests, explorer::retry) { quests ->
                                    if (quests.items.isEmpty()) EmptyContent()
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(quests.items, key = { it.id }) { quest ->
                                        Surface(onClick = { navigation.open(TravelerRoute(Destination.QUEST, quest.slug)) }, Modifier.width(304.dp),
                                            shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Media(quest.badgeImage?.url, Modifier.size(44.dp, 51.dp), placeholderIcon = FloopelIcons.EmojiEvents)
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    ExplorerCardTitle(quest.title)
                                                    ExplorerMetadata(listOfNotNull(location.title, quest.activityCount?.let { s(Res.string.location_activity_count, it) }).joinToString(" · "))
                                                    Text(s(Res.string.map_badge_preview), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    } }
                                }
                            } }
                            item { ExplorerSection(s(Res.string.location_open_trips), { navigation.open(TravelerRoute(Destination.OPEN_TRIPS, location.id)) }) {
                                ReadContent(state.trips, explorer::retry) { trips ->
                                    if (trips.items.isEmpty()) EmptyContent()
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(trips.items, key = { it.id }) { trip ->
                                        ExplorerSmallCard(trip.name, trip.banner?.url ?: trip.previewSpot?.spot?.coverUrl,
                                            s(Res.string.location_seats, trip.remainingParticipants), s(Res.string.location_view_open_trip)) { navigation.openTrip(trip.id) }
                                    } }
                                }
                            } }
                            item { ExplorerSection(s(Res.string.map_stories, location.title), { navigation.open(TravelerRoute(Destination.CATALOG, location.id, CatalogKind.STORY.name)) }) {
                                ReadContent(state.stories, explorer::retry) { stories ->
                                    if (stories.items.isEmpty()) EmptyContent()
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(stories.items, key = { it.id }) { story ->
                                        ExplorerSmallCard(story.title, story.coverUrl, story.story?.readingMinutes?.let { s(Res.string.location_reading_minutes, it) }, null) { navigation.openEntry(story) }
                                    } }
                                }
                            } }
                        }
                        state.markers.failure?.let { failure -> item { Column(Modifier.padding(horizontal = 16.dp)) { ErrorPanel(failure, explorer::retry) } } }
                        if (state.markers.value?.truncated == true) item { Body(s(Res.string.map_zoom_for_spots)) }
                }
            }
        }
        }
        if (state.overlay != ExplorerOverlay.NONE) ExplorerOverlayScreen(state, explorer, locate, openSearch) {
            focus.clearFocus(); explorer.closeOverlay()
        }
    }
}

@Composable private fun ExplorerSection(title: String, more: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp))
            if (more != null) TextButton(more, Modifier.heightIn(min = 48.dp)) { Text(s(Res.string.see_all), style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)) }
        }
        content()
    }
}
@Composable private fun ExplorerSmallCard(title: String, image: String?, metadata: String?, action: String?, open: () -> Unit) {
    Surface(onClick = open, Modifier.width(304.dp), shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Media(image, Modifier.size(64.dp, 80.dp).clip(FloopelShape.thumbnail))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ExplorerCardTitle(title)
                metadata?.let { ExplorerMetadata(it) }
                action?.let { Text(it, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}
@Composable private fun ExplorerCardTitle(text: String) = Text(text, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.25.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
@Composable private fun ExplorerMetadata(text: String) = Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.2.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
