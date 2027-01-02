package com.floopel.feature.traveler.presentation.catalog

import com.floopel.feature.traveler.presentation.friends.*

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.floopel.feature.traveler.presentation.home.JournalIcon
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun CommunityScreen(state: TravelerState, model: TravelerViewModel, filters: Boolean, closeList: () -> Unit, showFilters: (Boolean) -> Unit) {
    var headerHeight by remember { mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val curated = state.communityTab == 2
    val hasFeed = model.friends?.activityAvailable == true
    val following = state.communityTab == FollowingTab && hasFeed
    val label = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp)
    val tabLabel = if (!hasFeed) label else label.copy(fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    val tabInset = if (!hasFeed) FloopelSpace.medium else 2.dp
    val control = RoundedCornerShape(13.dp)
    var searching by remember { mutableStateOf(false) }
    val searchHint = when {
        curated -> Res.string.feed_search_curated
        searching -> Res.string.feed_search_public
        else -> Res.string.feed_search_idle
    }
    val filter = state.discoveryFilter
    val filterCount = filter.communityFilterCount
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (filters) key(state.communityTab) { CommunityOptions(state, model) { showFilters(false) } }
    if (state.route.communityPage != CommunityPage.FEED) {
        holder.SaveableStateProvider("${state.route.communityPage}-${state.communityTab}") {
            CommunityResultList(state, model, closeList) { showFilters(true) }
        }
        return
    }
    val feedEntrance = Modifier.travelerEntrance(state.communityTab)
    holder.SaveableStateProvider("feed-${state.communityTab}") {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = if (filterCount > 0) 0.dp else 9.dp
        val outerSpacing = if (following) 9.dp + gap + FloopelSpace.medium else 28.dp
        val available = (maxHeight - with(density) { headerHeight.toDp() } - outerSpacing).coerceAtLeast(200.dp)
        key(state.communityTab) {
            LazyColumn(Modifier.fillMaxSize().testTag("community-feed"),
                contentPadding = PaddingValues(start = FloopelSpace.gutter, end = FloopelSpace.gutter,
                    top = 9.dp, bottom = FloopelSpace.medium),
                verticalArrangement = Arrangement.spacedBy(gap)) {
                item(key = "community-header") {
                    Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height },
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.SpaceBetween,
                            itemVerticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.community), Modifier.testTag("community-heading"),
                                style = MaterialTheme.typography.headlineMedium)
                            state.profile.value?.let { profile ->
                                TextButton({ model.open(TravelerRoute(Destination.PUBLIC_PROFILE, profile.username, "my-publications")) }) {
                                    JournalIcon("feed_book", 17.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(s(Res.string.feed_mine), style = label)
                                }
                            }
                        }
                        val compactTabs = hasFeed && this@BoxWithConstraints.maxWidth < 360.dp
                        Row(Modifier.fillMaxWidth().padding(top = 7.dp).height(IntrinsicSize.Min)) {
                            FloopelTab(s(Res.string.public_itinerary), !curated && !following, { model.communityTab(0) },
                                Modifier.weight(if (compactTabs) 1.13f else 1f).fillMaxHeight().testTag("community-public-tab"),
                                horizontalPadding = tabInset, labelStyle = tabLabel, selectedWeight = FontWeight.Bold)
                            FloopelTab(s(Res.string.feed_curated), curated, { model.communityTab(2) },
                                Modifier.weight(if (compactTabs) 1.06f else 1f).fillMaxHeight().testTag("community-curated-tab"),
                                horizontalPadding = tabInset, labelStyle = tabLabel, selectedWeight = FontWeight.Bold)
                            if (hasFeed) FloopelTab(s(Res.string.friend_following), following,
                                { model.communityTab(FollowingTab) }, Modifier.weight(if (compactTabs) .81f else 1f).fillMaxHeight().testTag("friend-tab"),
                                horizontalPadding = tabInset, labelStyle = tabLabel, selectedWeight = FontWeight.Bold)
                        }
                        if (!following) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FloopelSearchField(state.query, model::query, s(searchHint),
                                Modifier.weight(1f).testTag("catalog-search").onFocusChanged { searching = it.hasFocus },
                                shape = control,
                                textStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal,
                                    fontSize = if (this@BoxWithConstraints.maxWidth < 360.dp) 12.6.sp else 13.7.sp),
                                leadingIcon = { JournalIcon("feed_search", 19.dp, MaterialTheme.colorScheme.primary) })
                            CommunityFilterButton(filterCount, compact = this@BoxWithConstraints.maxWidth < 360.dp, enabled = !state.busy) {
                                focusManager.clearFocus()
                                showFilters(true)
                            }
                        }
                        if (curated) Text(s(Res.string.curated_body), Modifier.padding(top = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.225).sp,
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                        if (!following && filterCount > 0) ActiveCommunityFilters(filter, !state.busy, model::applyFeed)
                    }
                }
                item(key = "community-body") {
                    Box(Modifier.fillMaxWidth().then(feedEntrance)) {
                        when {
                            following -> if (headerHeight > 0) FollowingFeed(state, model, available)
                            curated -> CuratedTripList(state, model, available)
                            else -> PublicPlanList(state, model, available)
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
internal fun MyPublications(state: TravelerState, model: TravelerViewModel) {
    val username = state.route.id
    val visible = !state.publicProfile.loading && state.publicProfile.failure == null &&
        state.publicProfile.value?.username == username && state.profile.value?.username == username
    val plans = state.profilePlans
    val page = plans.value.takeIf { visible }
    Column(Modifier.fillMaxSize()) {
        JournalToolbar(s(Res.string.feed_mine), model::back)
        LazyColumn(Modifier.fillMaxSize().testTag("my-publications"),
            contentPadding = PaddingValues(horizontal = FloopelSpace.gutter, vertical = 12.dp)) {
            item { Text(s(Res.string.journal_published_plans), style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))) }
            val failure = state.publicProfile.failure
            when {
                failure?.status in setOf(401, 403, 404) -> item { InfoCard(s(Res.string.public_profile_restricted)) }
                failure != null -> item { ErrorPanel(failure, model::refresh) }
                state.publicProfile.loading -> item { LoadingRows(2) }
                !visible -> item { InfoCard(s(Res.string.public_profile_missing)) }
                else -> {
                    val publications = page?.items.orEmpty().filter { it.ownerUsername == username }
                    itemsIndexed(publications, key = { _, plan -> plan.id }) { index, plan ->
                        Surface(onClick = { model.open(TravelerRoute(Destination.PUBLIC_PLAN, plan.slug)) },
                            modifier = resultMotion().fillMaxWidth().testTag("publication-${plan.id}")) {
                            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Media(plan.coverUrl, Modifier.size(100.dp, 96.dp).clip(RoundedCornerShape(15.dp)))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    plan.publishedAt?.let {
                                        Text(it.travelerDate(),
                                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(plan.title, style = MaterialTheme.typography.titleMedium)
                                    val area = plan.locations.map { it.name }.filter(String::isNotBlank).distinct().joinToString(" & ")
                                    Body(listOf(placeCount(plan.stopCount, places = true), area).filter(String::isNotBlank).joinToString(" · "))
                                }
                                Icon(FloopelIcons.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (index < publications.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    item {
                        when {
                            plans.failure != null -> ErrorPanel(plans.failure, model::refreshPublicProfileTab)
                            plans.loading || page == null -> LoadingRows(1)
                            page.items.isEmpty() -> Body(s(Res.string.public_plans_empty))
                            page.page < page.totalPages -> NextPage(page.page, plans, model::more) { LoadingRows(1) }
                        }
                    }
                }
            }
            if (visible) item {
                FloopelButton(s(Res.string.journal_open_public_profile), {
                    model.open(TravelerRoute(Destination.PUBLIC_PROFILE, username))
                }, Modifier.fillMaxWidth().padding(top = 14.dp), secondary = true, inset = false)
            }
            item {
                TextButton({ model.open(TravelerRoute(Destination.ITINERARIES)) }, Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Text(s(Res.string.journal_open_my_plans))
                }
            }
        }
    }
}

private val DiscoveryFilter.communityFilterCount: Int
    get() = listOf(locationId != null, feed.duration > 0, feed.order != FeedOrder.DEFAULT).count { it }

@Composable
private fun CommunityFilterButton(count: Int, compact: Boolean, enabled: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val active = count > 0
    val description = if (active) s(Res.string.feed_filter_count, count) else s(Res.string.feed_filter)
    Surface(onClick = open, enabled = enabled, shape = RoundedCornerShape(13.dp),
        modifier = Modifier.testTag("community-filter").semantics { contentDescription = description }
            .widthIn(min = if (compact) 78.dp else 90.dp).heightIn(min = 48.dp),
        color = selectionColor(if (active) colors.primary else colors.primaryContainer),
        contentColor = selectionColor(if (active) colors.onPrimary else colors.primary)) {
        Row(Modifier.padding(horizontal = if (compact) 9.dp else 13.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            JournalIcon("filter", 17.dp)
            Text(s(Res.string.feed_filter), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp)
            if (active) Box(Modifier.testTag("community-filter-count").sizeIn(minWidth = 19.dp, minHeight = 19.dp)
                .background(colors.onPrimary, CircleShape), contentAlignment = Alignment.Center) {
                Text(count.toString(), color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun ActiveCommunityFilters(filter: DiscoveryFilter, enabled: Boolean, apply: (DiscoveryFilter) -> Unit) {
    val place = filter.locationName?.takeIf { filter.locationId != null && it.isNotBlank() }
    val length = when (filter.feed.duration) {
        1 -> s(Res.string.journal_one)
        2 -> s(Res.string.journal_two)
        3 -> s(Res.string.journal_three)
        else -> null
    }
    if (place == null && length == null) return
    FlowRow(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (place != null) CommunityTag(place, "community-remove-area", enabled) {
            apply(filter.copy(locationId = null, locationName = null))
        }
        if (length != null) CommunityTag(length, "community-remove-duration", enabled) {
            apply(filter.copy(feed = filter.feed.copy(duration = 0)))
        }
    }
}

@Composable
private fun CommunityTag(label: String, tag: String, enabled: Boolean, remove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val removeLabel = s(Res.string.feed_remove_filter, label)
    // Keep the entire 48 dp row interactive around the visible 34 dp pill.
    Box(Modifier.testTag(tag).heightIn(min = 48.dp)
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = removeLabel, onClick = remove)
        .padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 34.dp).background(colors.primaryContainer, RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.weight(1f, fill = false), fontSize = 12.8.sp, letterSpacing = (-0.192).sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold, color = colors.primary)
            Icon(FloopelIcons.Close, null, Modifier.size(14.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun FeedCount(label: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 36.dp), contentAlignment = Alignment.CenterStart) {
        Text(label, style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.14).sp, fontWeight = FontWeight.Normal,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
    }
}

@Composable
private fun PublicPlanList(state: TravelerState, model: TravelerViewModel, statusHeight: androidx.compose.ui.unit.Dp) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        CommunityFeedContent(state.publicPlans, { it.items.isEmpty() }, s(Res.string.community_no_public), statusHeight, model::refresh,
            clearFilters = model::resetCommunityResults.takeIf { state.hasCommunitySearch }) { plans ->
            val rows = plans.items
            val receipt = state.confirmedPublication
            val published = rows.firstOrNull { it.id == receipt?.id && it.slug == receipt.slug }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(
                if (state.discoveryFilter.communityFilterCount > 0 && published == null) 0.dp else 9.dp)) {
                if (rows.isEmpty()) Body(s(Res.string.journal_no_matches))
                else Box(Modifier.padding(vertical = if (published == null) 2.dp else 0.dp)) {
                    FeedCount(publicPlanCount(plans.total, rows.size))
                }
                if (published != null) {
                    val firstName = published.ownerDisplayName?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank)
                    Surface(Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("community-published"), shape = FloopelShape.control,
                        color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(if (firstName == null) s(Res.string.publication_done) else s(Res.string.journal_published_by, firstName),
                            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal,
                                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                            color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            rows.forEach { plan -> key(plan.id) {
                PublicPlanCard(plan, model, state.busy, state.profile.value?.username, plan == published)
            } }
            if (state.publicCanRequestNext) NextPage(state.publicPage, state.publicPlans, model::more) { LoadingLayout { phase -> PublicationLoadingCard(phase) } }
        }
    }
}

private val TravelerState.hasCommunitySearch get() = query.isNotBlank() || discoveryFilter.communityFilterCount > 0

@Composable
internal fun <T> CommunityFeedContent(read: ReadState<T>, empty: (T) -> Boolean, emptyLabel: String,
    statusHeight: androidx.compose.ui.unit.Dp, retry: () -> Unit, curated: Boolean = false,
    clearFilters: (() -> Unit)? = null, resultsLoading: (@Composable () -> Unit)? = null,
    content: @Composable (T) -> Unit) {
    val networkFailure = read.failure?.let { it.retryAtMillis == 0L && (it.status == 0 || it.status >= 500) } == true
    val emptyValue = read.value?.let(empty) == true && !read.loading && read.failure == null
    if (emptyValue && clearFilters != null) {
        Column(Modifier.fillMaxWidth().testTag("community-feed-status"), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FeedCount(if (curated) curatedPlanCount(0) else publicPlanCount(0, 0))
            JournalIcon("feed_search", 27.dp, MaterialTheme.colorScheme.primary)
            Text(s(Res.string.feed_no_routes), style = MaterialTheme.typography.titleLarge)
            Text(s(Res.string.feed_change_search), color = MaterialTheme.colorScheme.onSurfaceVariant)
            FloopelButton(s(Res.string.feed_clear_search), clearFilters, Modifier.fillMaxWidth().testTag("community-results-reset"),
                inset = false, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary))
        }
    } else if ((read.value == null && networkFailure) || emptyValue) {
        Column(Modifier.fillMaxWidth().heightIn(min = statusHeight).testTag("community-feed-status"),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Media(Res.getUri(if (networkFailure) "files/community_search_alert.svg" else "files/community_search.svg"),
                    Modifier.size(192.dp, 128.dp).testTag("community-status-illustration"), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            Text(if (networkFailure) s(Res.string.community_network_retry) else emptyLabel, Modifier.fillMaxWidth(),
                textAlign = if (networkFailure) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center,
                style = FloopelCatalogTypography.detailMetadata, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (networkFailure) FloopelButton(s(Res.string.retry), retry)
        }
    } else ReadContent(read, retry, loading = resultsLoading ?: {
        LoadingLayout { phase ->
            if (curated) {
                LoadingBlock(Modifier.width(98.dp).height(18.dp), phase)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingBlock(Modifier.weight(1f).height(294.dp), phase)
                    LoadingBlock(Modifier.width(24.dp).height(294.dp), phase)
                }
            } else {
                Box(Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) {
                    LoadingBlock(Modifier.width(80.dp).height(14.dp), phase)
                }
                Spacer(Modifier.height(9.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                repeat(2) { PublicationLoadingCard(phase) }
            }
        }
    }, content = content)
}

@Composable
private fun CuratedTripList(state: TravelerState, model: TravelerViewModel, statusHeight: androidx.compose.ui.unit.Dp) {
    Column(Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        CommunityFeedContent(state.catalog, { it.items.isEmpty() }, s(Res.string.community_no_curated), statusHeight, model::refresh, curated = true,
            clearFilters = model::resetCommunityResults.takeIf { state.hasCommunitySearch }) { page ->
            val rows = page.items
            val total = page.total ?: rows.size.takeIf { page.page >= page.totalPages }
            total?.let { FeedCount(curatedPlanCount(it)) }
            val badge = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp, letterSpacing = 0.72.sp,
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = if (rows.size == 1) maxWidth else maxWidth - 36.dp
                val rail = rememberLazyListState()
                LazyRow(Modifier.fillMaxWidth().testTag("curated-carousel"), state = rail,
                    flingBehavior = rememberSnapFlingBehavior(rail), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(rows, key = { _, plan -> plan.id }) { index, plan ->
                        Box(resultMotion().width(width).heightIn(min = 294.dp).clip(FloopelShape.hero)
                            .clickable { model.openEntry(plan) }.testTag("curated-plan-action")) {
                            Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.matchParentSize())
                            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = .86f)))))
                            FlowRow(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(shape = RoundedCornerShape(9.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(s(Res.string.feed_curated).uppercase(), Modifier.padding(12.dp, 8.dp),
                                        style = badge, color = MaterialTheme.colorScheme.onSurface)
                                }
                                if (total != null) Surface(shape = FloopelShape.pill, color = Color.Black.copy(alpha = .75f)) {
                                    Text("${index + 1} / $total", Modifier.padding(10.dp, 7.dp), color = Color.White,
                                        style = badge)
                                }
                            }
                            Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, top = 76.dp, bottom = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(plan.title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp,
                                    lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.792).sp,
                                    lineHeightStyle = badge.lineHeightStyle), color = Color.White,
                                    maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(listOfNotNull(if (plan.itineraryDays != null && plan.spotCount != null)
                                    itinerarySummary(plan.itineraryDays, plan.spotCount, places = true) else null,
                                    resultAreas(plan.locations.map { it.name }).takeIf(String::isNotBlank)).joinToString(" · "), color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                        lineHeight = 19.sp, letterSpacing = (-0.14).sp, lineHeightStyle = badge.lineHeightStyle))
                            }
                        }
                    }
                }
            }
            FloopelButton(s(Res.string.journal_list), model::showCuratedList,
                Modifier.fillMaxWidth(), inset = false, colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.primary))
            FloopelButton(s(Res.string.journal_explore_collections), {
                model.open(TravelerRoute(Destination.CATALOG, extra = CatalogKind.COLLECTION.name))
            }, Modifier.fillMaxWidth(), inset = false, secondary = true)
            if (page.page < page.totalPages) NextPage(page.page, state.catalog, model::more) { LoadingLayout { phase -> PublicationLoadingCard(phase) } }
        }
    }
}

@Composable
private fun PublicationIdentity(id: String, name: String, username: String, avatarUrl: String?, openProfile: () -> Unit,
    viewLabel: String, openContent: () -> Unit, publishedAt: kotlin.time.Instant?, copyPlan: (() -> Unit)?, busy: Boolean) {
    var menuOpen by remember(id) { mutableStateOf(false) }
    val metadataStyle = CommunityCardText.metadata
    val authorStyle = CommunityCardText.author
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(onClick = openProfile, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth().heightIn(min = FloopelControlSize.touchTarget),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TravelerAvatar(profileInitials(name), FloopelMediaSize.publicationAvatar, avatarUrl)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = authorStyle)
                    Text("@$username", style = metadataStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val options = s(Res.string.reader_options)
        Box {
            val menu = Modifier.testTag("community-card-options-$id")
            if (publishedAt != null) {
                Box(menu.heightIn(min = 48.dp).clickable(onClickLabel = options) { menuOpen = true }.padding(start = 10.dp),
                    contentAlignment = Alignment.CenterEnd) {
                    Text(publishedAt.travelerDate(), Modifier.testTag("community-published-$id"),
                        style = metadataStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else IconButton({ menuOpen = true }, menu.size(48.dp)) {
                Icon(FloopelIcons.MoreVert, options, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (menuOpen) TravelerSheet(s(Res.string.reader_options), { menuOpen = false }) {
                Box(Modifier.testTag("community-card-open-$id")) {
                    ActionRow(viewLabel, onClick = afterSheetHide { menuOpen = false; openContent() })
                }
                ActionRow(s(Res.string.public_profile), onClick = afterSheetHide { menuOpen = false; openProfile() })
                if (copyPlan != null) TextButton({ menuOpen = false; copyPlan() },
                    Modifier.fillMaxWidth().testTag("public-plan-copy"), enabled = !busy) {
                    Text(s(Res.string.save_copy))
                }
            }
        }
    }
}

@Composable
private fun PublicPlanCard(plan: PublicItinerarySummary, model: TravelerViewModel, busy: Boolean, currentUsername: String?,
    justPublished: Boolean = false) {
    val owner = plan.ownerDisplayName?.takeIf(String::isNotBlank) ?: plan.ownerUsername
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val openPlan = {
            keyboard?.hide()
            focus.clearFocus(force = true)
            model.open(TravelerRoute(Destination.PUBLIC_PLAN, plan.slug))
        }
        PublicationIdentity(plan.id, owner, plan.ownerUsername, plan.ownerAvatarUrl,
            openProfile = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername)) },
            viewLabel = s(Res.string.view_public_itinerary), openContent = openPlan, publishedAt = plan.publishedAt, busy = busy,
            copyPlan = if (!justPublished && plan.allowClone == true && !currentUsername.equals(plan.ownerUsername, ignoreCase = true)) ({ model.clonePublicPlan(plan) }) else null)
        Box(Modifier.fillMaxWidth().heightIn(min = FloopelMediaSize.publicationCover).clip(RoundedCornerShape(17.dp))
            .clickable(onClick = openPlan).testTag("public-plan-action")) {
            Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.matchParentSize())
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
                .18f to Color(0x0A0B0D25), .39f to Color(0x33101128), .92f to Color(0xD90E102B))))
            Column(Modifier.fillMaxWidth().align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 16.dp, top = 60.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(plan.title, style = CommunityCardText.title, color = Color.White)
                val area = resultAreas(plan.locations.map { it.name })
                if (area.isNotBlank()) Row(Modifier.heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    JournalIcon("feed_pin", 16.dp, Color.White)
                    Text(area, style = CommunityCardText.location, color = Color.White)
                }
            }
            plan.dayCount?.let { days ->
                Surface(modifier = Modifier.align(Alignment.TopEnd).padding(13.dp),
                    shape = RoundedCornerShape(10.dp), color = Color(0xD610142B)) {
                    Box(Modifier.heightIn(min = 29.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(itinerarySummary(days, plan.stopCount), style = CommunityCardText.badge, color = Color.White)
                    }
                }
            }
        }
        if (justPublished) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FloopelButton(s(Res.string.journal_view_published), openPlan,
                Modifier.weight(1f).testTag("published-read"), enabled = !busy, secondary = true, inset = false)
            FloopelButton(s(Res.string.journal_manage_published), { model.open(TravelerRoute(Destination.PUBLICATION, plan.id)) },
                Modifier.weight(1f).testTag("published-manage"), enabled = !busy, secondary = true, inset = false)
        }
        HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun PublicPlanScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.publicPlan
    val plan = read.value
    val profile = state.profile.value?.takeIf { !state.profile.loading && state.profile.failure == null }
    val preview = state.ownerPublicationView
    if (plan != null && preview != null) {
        PublicationSnapshotScreen(plan, preview, state.confirmedShareVersion, !state.busy, model::back) {
            model.open(TravelerRoute(Destination.SHARE_LINK, plan.id))
        }
        return
    }
    val owner = plan != null && profile?.username.equals(plan.ownerUsername, ignoreCase = true)
    val ready = !state.busy && !read.loading && read.failure == null
    Box(Modifier.fillMaxSize()) {
        val scroll = key(state.route.id) { rememberLazyListState() }
        LazyColumn(Modifier.fillMaxSize().testTag("public-itinerary-content"), state = scroll,
            contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (plan == null) item {
                if (read.loading) CatalogDetailLoading(260.dp, fullBleed = true) else Spacer(Modifier.height(64.dp))
            }
            if (plan != null) item("cover") {
                ItineraryCover(plan.title, plan.coverUrl, plan.locations,
                    plan.dayCount ?: plan.stops.maxOfOrNull { it.day }, plan.stops.size, publication = true)
            }
            if (read.failure != null || state.profile.failure != null) item("error") {
                ReadErrors(read.failure, state.profile.failure, modifier = Modifier.padding(horizontal = 20.dp),
                    retry = model::refresh)
            }
            if (plan != null) {
                item("author") {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Row(Modifier.fillMaxWidth().testTag("public-itinerary-author")
                            .clickable(enabled = ready) { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername)) }
                            .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TravelerAvatar(profileInitials(plan.ownerDisplayName), 40.dp, plan.ownerAvatarUrl)
                            Column(Modifier.weight(1f)) {
                                Text(plan.ownerDisplayName, style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold))
                                Text("@${plan.ownerUsername}", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        PublicationDates(plan)
                    }
                }
                if (plan.description.isNotBlank()) item {
                    Text(plan.description, Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                            textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                        ))
                }
                plan.stops.sortedWith(compareBy(PublicItineraryStop::day, PublicItineraryStop::position)).groupBy { it.day }.forEach { (day, stops) ->
                    item(key = "day-$day") { RouteHeading(s(Res.string.day, day)) }
                    itemsIndexed(stops, key = { _, stop -> stop.id }) { index, stop ->
                        PublishedStop(stop, index + 1, Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                            .testTag("public-stop-${stop.id}"), publication = true) { model.openEntry(stop.spot) }
                    }
                }
                item("actions") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        val returnToProfile = state.openedFromOwnPublicProfile
                        if (!returnToProfile && (owner || plan.allowClone && profile != null)) FloopelButton(
                            s(if (owner) Res.string.manage_publication else Res.string.journal_allow_copy),
                            { if (owner) model.open(TravelerRoute(Destination.PUBLICATION, plan.id)) else model.clonePlan() },
                            Modifier.fillMaxWidth().testTag("public-itinerary-action"),
                            secondary = owner, enabled = ready, inset = false)
                        if (returnToProfile || (profile != null && !owner && !plan.allowClone)) FloopelButton(s(Res.string.journal_open_public_profile),
                            { if (returnToProfile) model.back() else model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername)) },
                            Modifier.fillMaxWidth().testTag("public-itinerary-profile"), enabled = ready, inset = false,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary))
                        ItineraryDiscussion(plan.commentCount, enabled = model.commentsAvailable && ready,
                            open = model::openReaderComments)
                        if (model.itineraryReportsAvailable && state.canRequestPublicReport) FloopelButton(s(Res.string.itinerary_report_action), model::openItineraryReport,
                            Modifier.fillMaxWidth().testTag("reader-options"), enabled = ready, secondary = true, inset = false)
                    }
                }
            }
        }
        ItineraryBack(model, !state.busy)
    }
}

@Composable
internal fun SavedSpotScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.savedSpots
    // Keep the collection context when a refresh removes its last entry.
    val cleared = state.route.extra == "collection" && read.value?.spots?.isEmpty() == true &&
        !read.loading && read.failure == null
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(
        horizontal = if (cleared) 0.dp else 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ReadContent(read, model::refresh, loading = { LoadingRows() }) { page ->
            val empty = page.spots.isEmpty() && !cleared
            val single = page.spots.size == 1 && page.page >= page.totalPages && (page.total ?: 1) == 1 &&
                state.route.extra != "collection"
            if (empty) {
                if (read.failure != null) return@ReadContent
                if (read.loading) {
                    LoadingRows()
                    return@ReadContent
                }
                Text(s(Res.string.journal_no_saved), style = MaterialTheme.typography.titleLarge.copy(
                    lineHeight = 24.sp, letterSpacing = (-0.5).sp,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                Text(s(Res.string.journal_no_saved_body), style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.24).sp,
                    textMotion = androidx.compose.ui.text.style.TextMotion.Animated,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
            } else {
                if (!single) Column(Modifier.padding(horizontal = if (cleared) 20.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(s(Res.string.saved_collection_title), style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)))
                    Text(s(Res.string.saved_collection_hint), style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                page.spots.forEach { spot ->
                    DirectoryRow(spot, saved = true, showDivider = false) { model.openEntry(spot) }
                }
            }
            FloopelButton(s(if (empty) Res.string.journal_browse_spots else Res.string.journal_find_places),
                { model.tab(Destination.EXPLORER) }, Modifier.fillMaxWidth(), secondary = !empty, inset = false)
            if (single) FloopelButton(s(Res.string.saved_collection_all), model::showAllSavedSpots,
                Modifier.fillMaxWidth().testTag("all-saved-spots"), secondary = true, inset = false)
            if (page.page < page.totalPages) NextPage(page.page, read, model::more) { LoadingRows(1) }
        }
    }
}
