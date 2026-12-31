package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.FloopelShape
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityOptions(state: TravelerState, model: TravelerViewModel, close: () -> Unit) {
    val curated = state.communityTab == 2
    val applied = state.discoveryFilter
    var order by rememberSaveable { mutableStateOf(applied.feed.order.name) }
    var duration by rememberSaveable { mutableIntStateOf(applied.feed.duration) }
    var locationId by rememberSaveable { mutableStateOf(applied.locationId) }
    var locationName by rememberSaveable { mutableStateOf(applied.locationName) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val draft = DiscoveryFilter(locationId, locationName, feed = FeedFilter(FeedOrder.valueOf(order), duration))
    val preview = key(curated, state.query, draft, attempt) {
        produceState(ReadState<Int>(loading = true)) {
            delay(250)
            value = model.feedTotal(curated, state.query, draft)
        }.value
    }
    val locations = if (curated) state.catalog.value?.items.orEmpty().flatMap { it.locations }
        else state.publicPlans.value?.items.orEmpty().flatMap { it.locations }
    // The chips cover the full directory only when the whole, unfiltered feed has loaded.
    val complete = if (curated) state.catalog.value?.let { it.page >= it.totalPages }
        else state.publicPlans.value?.let { page ->
            page.total?.let { page.items.size >= it } ?: page.totalPages?.let { state.publicPage >= it }
        }
    val canLookUp = complete != true || locations.isEmpty() || locations.distinctBy { it.id }.size > 4 ||
        applied.locationId != null || applied.feed.duration != 0 || state.query.isNotBlank()
    val choices = buildList<Pair<String?, String>> {
        add(null to s(Res.string.discovery_all_locations))
        // Result cards can abbreviate a place name. Keep the name selected in the filter.
        locations.distinctBy { it.id }.take(4).forEach { area ->
            val selectedName = locationName?.takeIf { area.id == locationId && it.isNotBlank() }
            add(area.id to (selectedName ?: area.name))
        }
        if (locationId != null && none { it.first == locationId }) locationName?.let { add(locationId to it) }
    }
    val orders = if (curated) listOf(FeedOrder.DEFAULT to s(Res.string.journal_editor), FeedOrder.TITLE to s(Res.string.feed_alphabetical))
        else listOf(FeedOrder.DEFAULT to s(Res.string.journal_newest), FeedOrder.SHORTEST to s(Res.string.journal_shortest),
            FeedOrder.STOPS to s(Res.string.journal_most))
    val density = androidx.compose.ui.platform.LocalDensity.current
    val exit = rememberSheetExit(close)
    ModalBottomSheet(onDismissRequest = exit::hidden, sheetState = exit.state,
        dragHandle = null, containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = if (MaterialTheme.colorScheme.surface.luminance() > .5f)
            MaterialTheme.colorScheme.onSurface.copy(alpha = .44f) else BottomSheetDefaults.ScrimColor) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides density) {
        Column(Modifier.fillMaxWidth().testTag("community-options").imePadding()
            .padding(top = 8.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s(Res.string.journal_sort), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                FloopelNavigationIconButton(exit::close, Modifier.testTag("feed-close")) {
                    Icon(FloopelIcons.Close, s(Res.string.close), Modifier.size(20.dp))
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 9.dp, bottom = 19.dp), verticalArrangement = Arrangement.spacedBy(11.5.dp)) {
                FeedChoices(s(Res.string.journal_sort_key), orders, draft.feed.order) { order = it.name }
                FeedChoices(s(Res.string.journal_where), choices, locationId, trailing = {
                    if (canLookUp) TextButton({ searching = !searching }, Modifier.testTag("feed-locations"),
                        contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Icon(FloopelIcons.Search, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s(Res.string.quest_filter_search_location))
                    }
                }) { id ->
                    locationId = id
                    locationName = if (id == null) null else choices.first { it.first == id }.second
                    searching = false
                }
                if (searching) LocationLookup(model) { entry ->
                    locationId = entry.id
                    locationName = entry.title
                    searching = false
                }
                if (!curated) FeedChoices(s(Res.string.journal_days), listOf(0 to s(Res.string.all),
                    1 to s(Res.string.journal_one), 2 to s(Res.string.journal_two), 3 to s(Res.string.journal_three)),
                    duration) { duration = it }
                if (preview.failure != null) Text(s(Res.string.feed_count_error), color = MaterialTheme.colorScheme.error)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton({
                    order = FeedOrder.DEFAULT.name
                    duration = 0
                    locationId = null
                    locationName = null
                    searching = false
                }, Modifier.weight(100f).testTag("feed-draft-reset"), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(s(Res.string.journal_reset), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 19.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = (-.21).sp))
                }
                val count = preview.value
                if (count == null && preview.failure == null) {
                    LoadingLayout(Modifier.weight(252f)) { phase ->
                        LoadingBlock(Modifier.fillMaxWidth().height(48.dp), phase)
                    }
                    return@Row
                }
                val label = when {
                    count == 1 -> s(if (curated) Res.string.feed_apply_one_curated else Res.string.feed_apply_one_public)
                    count != null -> s(if (curated) Res.string.feed_apply_curated else Res.string.feed_apply_public, count)
                    else -> s(Res.string.retry)
                }
                FloopelButton(label, {
                    if (count != null) {
                        exit.finish {
                            model.applyFeed(draft)
                            close()
                        }
                    } else attempt++
                }, Modifier.weight(252f).testTag("feed-confirm"), enabled = !preview.loading)
            }
        }
        }
    }
}

@Composable
private fun LocationLookup(model: TravelerViewModel, choose: (CatalogEntry) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    FloopelSearchField(text, { text = it }, s(Res.string.home_search_area_hint), Modifier.fillMaxWidth())
    val term = text.trim()
    if (term.length in 1..2) {
        Text(s(Res.string.search_short))
        return
    }
    val read = key(term, attempt) {
        produceState(ReadState<List<CatalogEntry>>(loading = true)) {
            delay(300)
            value = model.feedLocations(term)
        }.value
    }
    when {
        read.failure != null -> TextButton({ attempt++ }) { Text(s(Res.string.retry)) }
        read.loading -> LoadingTextRows()
        read.value.isNullOrEmpty() -> Text(s(Res.string.empty_title))
        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            read.value.forEach { entry -> TextButton({ choose(entry) }) { Text(entry.title) } }
        }
    }
}

@Composable
private fun <T> FeedChoices(title: String, options: List<Pair<T, String>>, current: T,
    trailing: @Composable () -> Unit = {}, select: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-.24).sp, textMotion = androidx.compose.ui.text.style.TextMotion.Animated))
        FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (value, label) ->
                val selected = current == value
                val colors = MaterialTheme.colorScheme
                Box(Modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton) { select(value) }
                    .padding(vertical = 6.dp).clip(FloopelShape.pill)
                    .background(selectionColor(if (selected) colors.primary else Color.Transparent))
                    .heightIn(min = 36.dp).padding(horizontal = 13.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge, fontSize = 13.5.sp, lineHeight = 18.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = selectionColor(if (selected) colors.onPrimary else colors.primary))
                }
            }
            trailing()
        }
    }
}
