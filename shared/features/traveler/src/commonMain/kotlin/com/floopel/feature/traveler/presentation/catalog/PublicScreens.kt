package com.floopel.feature.traveler.presentation.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.icons.FloopelIcons
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*

@Composable
internal fun CommunityScreen(state: TravelerState, model: TravelerViewModel) {
    var headerHeight by remember { mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val curated = state.communityTab == 2
    var filters by remember { mutableStateOf(false) }
    var alphabetic by androidx.compose.runtime.saveable.rememberSaveable(state.communityTab) { mutableStateOf(false) }
    if (filters) TravelerSheet(s(Res.string.feed_filter), { filters = false }) {
        ActionRow(s(Res.string.discovery_location_label), state.discoveryFilter.locationName ?: s(Res.string.discovery_all_locations),
            onClick = { filters = false; model.openDiscoveryLocations() })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Body(s(Res.string.feed_sort))
        FloopelRadioRow(!alphabetic, { alphabetic = false; filters = false }) { Text(s(Res.string.feed_default)) }
        FloopelRadioRow(alphabetic, { alphabetic = true; filters = false }) { Text(s(Res.string.feed_alphabetical)) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = (maxHeight - with(density) { headerHeight.toDp() } - 28.dp).coerceAtLeast(200.dp)
        key(state.communityTab) {
            LazyColumn(Modifier.fillMaxSize().testTag("community-feed"),
                contentPadding = PaddingValues(horizontal = FloopelSpace.gutter, vertical = FloopelSpace.medium),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item(key = "community-header") {
                    Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height },
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s(Res.string.community), Modifier.weight(1f).testTag("community-heading"),
                                style = MaterialTheme.typography.headlineMedium)
                            state.profile.value?.let { profile ->
                                TextButton({ model.open(TravelerRoute(Destination.PUBLIC_PROFILE, profile.username)) }) {
                                    Icon(FloopelIcons.CollectionsBookmark, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(s(Res.string.feed_mine), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FloopelTab(s(Res.string.public_itinerary), !curated, { model.communityTab(0) }, Modifier.weight(1f))
                            FloopelTab(s(Res.string.feed_curated), curated, { model.communityTab(2) }, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FloopelSearchField(state.query, model::query, s(Res.string.search_route),
                                Modifier.weight(1f).testTag("catalog-search"))
                            FilledTonalButton({ filters = true }, shape = FloopelShape.control,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("community-filter"),
                                contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Text(s(Res.string.feed_filter), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (curated) Body(s(Res.string.curated_body))
                        val scope = listOfNotNull(state.discoveryFilter.locationName,
                            s(Res.string.feed_alphabetical).takeIf { alphabetic }).joinToString(" · ")
                        if (scope.isNotBlank()) Body(scope)
                    }
                }
                item {
                    if (curated) CuratedTripList(state, model, available, alphabetic)
                    else PublicPlanList(state, model, available, alphabetic)
                }
            }
        }
    }
}

@Composable
private fun PublicPlanList(state: TravelerState, model: TravelerViewModel, statusHeight: androidx.compose.ui.unit.Dp, alphabetic: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CommunityFeedContent(state.publicPlans, { it.isEmpty() }, s(Res.string.community_no_public), statusHeight, model::refresh) { plans ->
            val rows = if (alphabetic) plans.sortedBy { it.title.lowercase() } else plans
            rows.forEach { plan -> key(plan.id) { PublicPlanCard(plan, model, state.busy, state.profile.value?.username) } }
            if (state.publicCanRequestNext) NextPage(state.publicPage, state.publicPlans, model::more)
        }
    }
}

@Composable
private fun <T> CommunityFeedContent(read: ReadState<T>, empty: (T) -> Boolean, emptyLabel: String,
    statusHeight: androidx.compose.ui.unit.Dp, retry: () -> Unit, content: @Composable (T) -> Unit) {
    val networkFailure = read.failure?.let { it.retryAtMillis == 0L && (it.status == 0 || it.status >= 500) } == true
    val emptyValue = read.value?.let(empty) == true && !read.loading && read.failure == null
    if ((read.value == null && networkFailure) || emptyValue) {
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
    } else ReadContent(read, retry, content)
}

@Composable
private fun CuratedTripList(state: TravelerState, model: TravelerViewModel, statusHeight: androidx.compose.ui.unit.Dp, alphabetic: Boolean) {
    Column(Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FloopelSpace.large)) {
        CommunityFeedContent(state.catalog, { it.items.isEmpty() }, s(Res.string.community_no_curated), statusHeight, model::refresh) { page ->
            val rows = if (alphabetic) page.items.sortedBy { it.title.lowercase() } else page.items
            rows.forEach { plan ->
                Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(FloopelSpace.large), verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(FloopelSpace.small), verticalAlignment = Alignment.CenterVertically) {
                            Icon(FloopelIcons.Shield, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(s(Res.string.app_name), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                                Text(s(Res.string.curated_by_floopel), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(),
                            Modifier.fillMaxWidth().height(FloopelMediaSize.curatedCover).clip(FloopelShape.publicationCover))
                        Text(plan.title, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (plan.locations.isNotEmpty()) Text(plan.locations.joinToString(" · ") { it.name },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        plan.subtitle?.takeIf(String::isNotBlank)?.let { Text(it, style = FloopelCatalogTypography.detailMetadata,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("curated-plan-preview")) }
                        if (plan.itineraryDays != null && plan.spotCount != null) Text(s(Res.string.catalog_itinerary_summary, plan.itineraryDays, plan.spotCount),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        FloopelButton(s(Res.string.view_public_itinerary), { model.openEntry(plan) },
                            Modifier.fillMaxWidth().testTag("curated-plan-action"))
                        if (plan.allowClone == true) FloopelButton(s(Res.string.save_copy), { model.cloneCuratedPlan(plan) },
                            Modifier.fillMaxWidth().testTag("curated-plan-copy"), enabled = !state.busy, secondary = true)
                    }
                }
            }
            if (page.page < page.totalPages) NextPage(page.page, state.catalog, model::more)
        }
    }
}

@Composable
private fun PublicationIdentity(id: String, name: String, username: String, avatarUrl: String?, openProfile: () -> Unit,
    viewLabel: String, openContent: () -> Unit) {
    var menuOpen by remember(id) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(onClick = openProfile, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth().heightIn(min = FloopelControlSize.touchTarget),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TravelerAvatar(profileInitials(name), FloopelMediaSize.publicationAvatar, avatarUrl)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.labelLarge)
                    Text("@$username", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Box {
            IconButton({ menuOpen = true }, Modifier.size(48.dp).testTag("community-card-options-$id")) {
                Icon(FloopelIcons.MoreVert, s(Res.string.reader_options), Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (menuOpen) TravelerSheet(s(Res.string.reader_options), { menuOpen = false }) {
                Box(Modifier.testTag("community-card-open-$id")) {
                    ActionRow(viewLabel, onClick = { menuOpen = false; openContent() })
                }
                ActionRow(s(Res.string.public_profile), onClick = { menuOpen = false; openProfile() })
            }
        }
    }
}

@Composable
private fun PublicPlanCard(plan: PublicItinerarySummary, model: TravelerViewModel, busy: Boolean, currentUsername: String?) {
    val owner = plan.ownerDisplayName?.takeIf(String::isNotBlank) ?: plan.ownerUsername
    Column(Modifier.fillMaxWidth().padding(bottom = FloopelSpace.gutter), verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        val openPlan = { model.open(TravelerRoute(Destination.PUBLIC_PLAN, plan.slug)) }
        PublicationIdentity(plan.id, owner, plan.ownerUsername, plan.ownerAvatarUrl,
            openProfile = { model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername)) },
            viewLabel = s(Res.string.view_public_itinerary), openContent = openPlan)
        Box(Modifier.fillMaxWidth().heightIn(min = FloopelMediaSize.publicationCover).clip(FloopelShape.card)
            .clickable(onClick = openPlan).testTag("public-plan-action")) {
            Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(), Modifier.matchParentSize())
            Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEC0E1230)))))
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                plan.dayCount?.let { days ->
                    Surface(modifier = Modifier.align(Alignment.End), shape = FloopelShape.chip, color = Color(0xD91A1F41)) {
                        Text(s(Res.string.catalog_itinerary_summary, days, plan.stopCount), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
                Spacer(Modifier.height(42.dp))
                Text(plan.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (plan.locations.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(FloopelIcons.NearMe, null, Modifier.size(15.dp), tint = Color.White)
                    Text(plan.locations.joinToString(" · ") { it.name }, style = MaterialTheme.typography.bodySmall, color = Color.White)
                }
            }
        }
        if (plan.allowClone == true && currentUsername != plan.ownerUsername) {
            TextButton({ model.clonePublicPlan(plan) }, Modifier.align(Alignment.End).testTag("public-plan-copy"), enabled = !busy) {
                Icon(FloopelIcons.CollectionsBookmark, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(s(Res.string.save_copy), style = MaterialTheme.typography.labelMedium)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun PublicPlanScreen(state: TravelerState, model: TravelerViewModel) {
    val read = state.publicPlan
    val plan = read.value
    val owner = plan != null && state.profile.value?.username == plan.ownerUsername
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("public-itinerary-content"),
            contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (read.loading) item { LoadingRows(if (read.value == null) 3 else 1) }
            read.failure?.let { item { ErrorPanel(it, model::refresh) } }
            state.profile.failure?.takeIf { state.profile.value == null }?.let { item { ErrorPanel(it, model::refresh) } }
            if (plan != null) {
                item { Media(plan.coverUrl, if (owner) Modifier.fillMaxWidth().height(184.dp)
                    else Modifier.padding(start = 20.dp, top = 20.dp, end = 20.dp).fillMaxWidth().height(184.dp).clip(FloopelShape.card)) }
                item { Text(s(if (owner) Res.string.reader_own_publication else Res.string.reader_public_itinerary),
                    Modifier.padding(horizontal = 20.dp), style = FloopelCatalogTypography.metadata, color = MaterialTheme.colorScheme.primary) }
                item { Text(plan.title, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.headlineMedium) }
                item {
                    val summary = plan.dayCount?.let { s(Res.string.itinerary_summary, it, plan.stops.size) }
                    if (owner) Body(listOfNotNull(plan.ownerDisplayName, summary).joinToString(" · "), Modifier.padding(horizontal = 20.dp))
                    else Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (plan.locations.isNotEmpty()) Body(plan.locations.joinToString(" · ") { it.name })
                        ActionRow(plan.ownerDisplayName, summary, {
                            model.open(TravelerRoute(Destination.PUBLIC_PROFILE, plan.ownerUsername))
                        }, leading = { Icon(FloopelIcons.PersonOutline, null) })
                    }
                }
                if (!owner) item { Box(Modifier.padding(horizontal = 20.dp)) { ReaderCommentsButton(plan.commentCount, model) } }
                if (plan.description.isNotBlank()) item { Text(plan.description, Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 21.6.sp)) }
                plan.stops.sortedWith(compareBy(PublicItineraryStop::day, PublicItineraryStop::position)).groupBy { it.day }.forEach { (day, stops) ->
                    item(key = "day-$day") { Text(s(Res.string.day, day), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge) }
                    items(stops, key = { it.id }) { stop ->
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CatalogCard(stop.spot, { model.openEntry(stop.spot) }, framed = false)
                            listOfNotNull(stop.note, stop.arriveTime, stop.tips, stop.travelNote).filter(String::isNotBlank).forEach { Body(it, Modifier.padding(horizontal = 12.dp)) }
                        }
                    }
                }
            }
        }
        if (plan != null && (owner || plan.allowClone)) Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) {
            FloopelButton(s(if (owner) Res.string.manage_publication else Res.string.save_copy),
                { if (owner) model.open(TravelerRoute(Destination.SHARE, plan.id)) else model.clonePlan() },
                Modifier.fillMaxWidth().testTag("public-itinerary-action"), enabled = !state.busy && read.failure == null && state.profile.value != null)
        }
    }
}

/** Profile publications have a different anatomy and action role from the Community feed. */
@Composable
internal fun ProfileItineraryCard(plan: PublicItinerarySummary, model: TravelerViewModel, visitor: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FloopelSpace.small)) {
        Media(plan.coverUrl ?: plan.previewUrls.firstOrNull(),
            Modifier.fillMaxWidth().height(FloopelMediaSize.profileItineraryCover).clip(FloopelShape.publicationCover))
        Text(plan.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 26.sp))
        if (plan.locations.isNotEmpty()) Body(plan.locations.joinToString(" · ") { it.name })
        plan.dayCount?.let { Text((if (visitor) s(Res.string.profile_published) + " · " else "") + s(Res.string.catalog_itinerary_summary, it, plan.stopCount),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.primary) }
        FloopelButton(s(Res.string.view_public_itinerary), { model.open(TravelerRoute(Destination.PUBLIC_PLAN, plan.slug)) },
            Modifier.fillMaxWidth().testTag("profile-itinerary-action"), secondary = true)
    }
}

@Composable
internal fun SavedSpotScreen(state: TravelerState, model: TravelerViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ReadContent(state.savedSpots, model::refresh) { page ->
            if (page.spots.isEmpty()) EmptyContent()
            page.spots.forEach { CatalogCard(it, { model.openEntry(it) }) }
            if (page.page < page.totalPages) NextPage(page.page, state.savedSpots, model::more)
        }
    }
}
