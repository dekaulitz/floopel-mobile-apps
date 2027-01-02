package com.floopel.feature.traveler.presentation.home

import com.floopel.feature.traveler.presentation.friends.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.LineHeightStyle
import com.floopel.core.designsystem.component.*
import com.floopel.core.designsystem.theme.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.resources.*
import com.floopel.feature.traveler.presentation.trip.homeTitle
import com.floopel.feature.traveler.presentation.trip.stateLabel
import com.floopel.feature.traveler.presentation.trip.tripCatalogDate

@Composable
internal fun TravelerHomeContent(state: TravelerState, model: TravelerViewModel, openSearch: () -> Unit,
    closePartial: (() -> Unit)? = null,
    retry: (HomeSection) -> Unit = model::loadHomeSection) {
    val home = state.home
    val local = home.showAreaSpots(state.deviceLocation.location.value?.catalogLocation?.id)
    val spots = if (local) home.areaSpots else home.spots
    val failures = home.failedRails(local, partial = closePartial != null)
    val grouped = failures.size > 1
    fun showRail(section: HomeSection) = !grouped || section !in failures
    val quests = state.identity.homeQuests()
    val ongoingTrip = state.trips.value?.ongoingTrip()
    val hasStories = closePartial == null && model.friends?.activityAvailable == true &&
        model.friends.visible(state).let { it.loading || it.authors.isNotEmpty() }
    val initialLoading = quests.isEmpty() && ongoingTrip == null && home.awaitingFirstSections(local)
    fun catalog(kind: CatalogKind) = model.open(TravelerRoute(Destination.CATALOG, extra = kind.name))
    LazyColumn(Modifier.fillMaxSize().testTag("home-content"), contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(FloopelSpace.medium)) {
        item(key = "home-cover") {
            if (closePartial != null) JournalToolbar(s(Res.string.home), closePartial)
            HomeHeader(
                profile = state.profile.value,
                unread = state.unread.value ?: 0,
                device = state.deviceLocation,
                cover = home.homeCover(local),
                loading = spots.loading || home.locations.loading,
                onProfile = { model.tab(Destination.PROFILE) },
                onInvitations = { model.open(TravelerRoute(Destination.INVITATIONS)) },
                onNotifications = { model.open(TravelerRoute(Destination.NOTIFICATIONS)) },
                onLocation = {
                    val area = state.deviceLocation.location.value?.catalogLocation
                    if (area == null || area.id.isBlank()) {
                        catalog(CatalogKind.LOCATION)
                    } else {
                        model.open(TravelerRoute(Destination.DETAIL, area.id, CatalogKind.LOCATION.name, slug = area.slug))
                    }
                },
                onSearch = openSearch,
                directoryAvailable = model.directoryAvailable,
                partial = closePartial != null,
            )
            HomeQuickAccess(
                passport = state.identity.passport,
                showShortcuts = closePartial == null && (!initialLoading || hasStories),
                onPassport = { model.open(TravelerRoute(Destination.PASSPORT)) },
                onSpots = { catalog(CatalogKind.SPOT) },
                onLocations = { catalog(CatalogKind.LOCATION) },
                onOpenTrips = { model.tab(Destination.OPEN_TRIPS) },
                onQuests = { model.open(TravelerRoute(Destination.QUESTS)) },
            )
        }
        // The story rail has its own request and can be ready before the catalog.
        if (hasStories) item(key = "friend-stories") {
            HomeStories(state, model)
        }
        if (initialLoading) {
            item(key = "initial-loading") { HomeInitialLoading() }
            return@LazyColumn
        }
        if (closePartial != null) item(key = "pending-sections") {
            HomePendingSections(home.collections.failure?.retryAtMillis ?: 0L) { retry(HomeSection.COLLECTIONS) }
        }
        if (quests.isNotEmpty()) item(key = "quests") {
            HomeQuests(quests, model::continueQuest)
        }
        ongoingTrip?.let { trip -> item(key = "ongoing-trip") { Column(JournalGutter.testTag("home-ongoing-trip"),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val months = travelerMonths()
            SectionTitle(s(trip.homeTitle()))
            Surface(shape = FloopelShape.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val cover = home.ongoingPhoto(trip)
                        val thumbnail = Modifier.size(76.dp, 84.dp).clip(FloopelShape.media)
                        if (cover == null && home.ongoingDetails.loading) LoadingBlock(thumbnail, shape = FloopelShape.media)
                        else Media(cover, thumbnail.testTag("home-trip-photo"),
                            placeholderIcon = com.floopel.core.designsystem.icons.FloopelIcons.Route)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s(trip.stateLabel()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(trip.name, style = MaterialTheme.typography.titleMedium)
                            Body(tripCatalogDate(trip.startsOn, trip.endsOn, months))
                        }
                    }
                    FloopelButton(s(Res.string.continue_trip),
                        { model.open(TravelerRoute(Destination.TRIP, trip.id)) })
                }
            }
        } } }
        if (grouped) item(key = "home-errors") {
            ReadErrors(*failures.values.toTypedArray(), modifier = JournalGutter.testTag("home-errors")) {
                // Keep the dedicated recovery screen for its two supported pairs.
                val first = failures.keys.first()
                if (failures.size == 2 && state.offerHomeRecovery(first)) retry(first)
                else failures.keys.forEach(model::loadHomeSection)
            }
        }
        if (closePartial == null && showRail(HomeSection.SPOTS)) item(key = "spots") {
            JournalSection("SPOT", "01", s(Res.string.home_recommend),
                s(if (local) Res.string.home_local else Res.string.home_world),
                spots, { retry(HomeSection.SPOTS) }, { model.tab(Destination.EXPLORER) }, s(Res.string.home_map)) {
                JournalRail(it, collection = false, model::openEntry)
            }
        }
        if (showRail(HomeSection.WEEKEND)) item(key = "weekend") {
            JournalSection("OPEN_TRIP", "02", weekendLabel(home.weekendQuery), s(Res.string.open_trip),
                home.weekend, { retry(HomeSection.WEEKEND) }, { model.tab(Destination.OPEN_TRIPS) }) {
                WeekendAgenda(it, model::openTrip)
            }
        }
        if (showRail(HomeSection.ROUTES)) item(key = "routes") {
            JournalSection("ITINERARY", "03", s(Res.string.home_curated), s(Res.string.home_routes),
                home.routes, { retry(HomeSection.ROUTES) }, model::openCuratedCommunity) {
                JournalPhotoGrid(it.items.dayRoutes(), routes = true, model::openEntry)
            }
        }
        if (closePartial == null && showRail(HomeSection.COLLECTIONS)) item(key = "collections") {
            JournalSection("COLLECTION", "04", s(Res.string.home_choices), s(Res.string.home_search_collection),
                home.collections, { retry(HomeSection.COLLECTIONS) }, { catalog(CatalogKind.COLLECTION) }) {
                JournalRail(it, collection = true, model::openEntry)
            }
        }
        if (showRail(HomeSection.ARTICLES)) item(key = "articles") {
            JournalSection("STORY", "05", s(Res.string.home_inspiration), s(Res.string.home_reads),
                home.stories, { retry(HomeSection.ARTICLES) }) { entries ->
                val article = entries.firstOrNull()
                if (article == null) JournalEmpty(s(Res.string.home_articles_empty))
                else JournalArticle(article) { model.openEntry(article) }
            }
        }
        if (showRail(HomeSection.LOCATIONS)) item(key = "locations") {
            JournalSection("LOCATION", "06", s(Res.string.home_areas), s(Res.string.map_location_field),
                home.locations, { retry(HomeSection.LOCATIONS) }, { catalog(CatalogKind.LOCATION) }) {
                JournalPhotoGrid(it, routes = false, model::openEntry)
            }
        }
    }
}

@Composable
private fun HomePendingSections(retryAfter: Long, retry: () -> Unit) {
    val line = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val title = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp,
        letterSpacing = (-0.5).sp, lineHeightStyle = line)
    Column(JournalGutter.padding(top = 2.dp).testTag("home-rail-SPOT"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(s(Res.string.journal_surroundings), style = title)
        HomeLoadingCards(1)
        Text(s(Res.string.home_search_collection), style = title)
        ErrorNotice(s(Res.string.home_collections_error), remaining = retrySecondsRemaining(retryAfter),
            retry = retry, retryModifier = Modifier.testTag("home-retry-COLLECTION"))
    }
}

@Composable
private fun HomeInitialLoading() {
    Box(JournalGutter.padding(top = 2.dp).testTag("home-initial-loading")) {
        HomeLoadingCards(2)
    }
}

@Composable
private fun HomeLoadingCards(count: Int) {
        LoadingLayout { phase ->
            repeat(count) { index ->
                if (index > 0) Spacer(Modifier.height(14.dp))
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, FloopelShape.card)
                        .padding(FloopelSpace.medium),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LoadingBlock(Modifier.fillMaxWidth().height(90.dp), phase, journalProgress = true)
                    LoadingBlock(Modifier.fillMaxWidth(.75f).height(14.dp), phase, journalProgress = true)
                    LoadingBlock(Modifier.fillMaxWidth(.59f).height(12.dp), phase, journalProgress = true)
                }
            }
        }
}
