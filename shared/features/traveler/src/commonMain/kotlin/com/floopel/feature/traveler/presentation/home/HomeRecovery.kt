package com.floopel.feature.traveler.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.floopel.core.designsystem.component.FloopelButton
import com.floopel.feature.traveler.presentation.*
import com.floopel.feature.traveler.presentation.trip.fullVisitDate
import com.floopel.feature.traveler.resources.*
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringArrayResource

private val ReadState<*>.canRecover: Boolean
    // InvalidResponse uses 502 locally. Keep its contract error in the original section.
    get() = !loading && value == null && failure?.let {
        it.status == 0 || (it.status in 500..599 && it.status != 502)
    } == true

private fun TravelerState.visibleRecommendations() =
    if (home.showAreaSpots(deviceLocation.location.value?.catalogLocation?.id)) home.areaSpots else home.spots

/** Match the reads shown in the feed, including the selected area rather than its fallback. */
internal fun HomeState.failedRails(local: Boolean, partial: Boolean): Map<HomeSection, ReadFailure> = buildMap {
    fun include(section: HomeSection, read: ReadState<*>) {
        if (!read.loading) read.failure?.let { put(section, it) }
    }
    if (!partial) include(HomeSection.SPOTS, if (local) areaSpots else spots)
    include(HomeSection.WEEKEND, weekend)
    include(HomeSection.ROUTES, routes)
    // The partial-Home card already has its own collection message and retry.
    if (!partial) include(HomeSection.COLLECTIONS, collections)
    include(HomeSection.ARTICLES, stories)
    include(HomeSection.LOCATIONS, locations)
}

internal fun TravelerState.partialHomeAvailable(): Boolean {
    if (route.destination != Destination.HOME || !home.collections.canRecover) return false
    val feed = visibleRecommendations()
    return feed.loading && feed.value == null && feed.failure == null
}

/** Single failures, cached results, authorization and rate limits stay in the feed. */
internal fun TravelerState.offerHomeRecovery(section: HomeSection): Boolean = when (section) {
    HomeSection.COLLECTIONS -> partialHomeAvailable() || visibleRecommendations().canRecover && home.collections.canRecover
    HomeSection.SPOTS -> visibleRecommendations().canRecover && home.collections.canRecover
    HomeSection.ARTICLES, HomeSection.WEEKEND -> home.stories.canRecover && home.weekend.canRecover
    else -> false
}

@Composable
internal fun HomeRecovery(state: TravelerState, model: TravelerViewModel, close: () -> Unit) {
    val home = state.home
    val spots = state.visibleRecommendations()
    val sections = listOf(spots, home.locations, home.collections, home.stories, home.weekend, home.routes)
    val complete = sections.all { it.value != null && it.failure == null && !it.loading }
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val weekday = stringArrayResource(Res.array.travel_weekdays_long)[today.dayOfWeek.ordinal]
    val subtitle = if (complete) fullVisitDate(today.toString()) else
        listOfNotNull(state.deviceLocation.label, "$weekday, ${today.travelerDate()}").joinToString(" · ")
    val name = state.profile.value?.firstName?.takeIf(String::isNotBlank)
    val heading = if (name == null) s(Res.string.greeting_guest) else s(Res.string.greeting, name)
    val story = home.stories.value?.firstOrNull()
    val first = spots.value?.firstOrNull()
    val pick = home.collections.value?.firstOrNull()
    @Composable fun link(label: String, open: () -> Unit) {
        FloopelButton(label, open, Modifier.fillMaxWidth(), secondary = true, inset = false)
    }
    @Composable fun retry(label: String, section: HomeSection, read: ReadState<*>, secondary: Boolean = false) {
        val seconds = retrySecondsRemaining(read.failure?.retryAtMillis ?: 0L)
        FloopelButton(label, { model.loadHomeSection(section) },
            Modifier.fillMaxWidth().testTag("recover-$section"), enabled = seconds == 0 && read.canRecover,
            secondary = secondary, inset = false)
    }
    fun agenda() = model.tab(Destination.OPEN_TRIPS)
    Column(Modifier.fillMaxSize().testTag("home-recovery")) {
        JournalToolbar(s(Res.string.home), close)
        StatusSummary(heading, subtitle) {
            link(s(Res.string.passport)) { model.open(TravelerRoute(Destination.PASSPORT)) }
            when {
                complete -> {
                    if (first != null) link(first.title) { model.openEntry(first) }
                    link(s(Res.string.home_recovery_schedule), ::agenda)
                    if (pick != null) link(pick.title) { model.openEntry(pick) }
                    StatusMessage(s(Res.string.home_recovery_complete))
                    FloopelButton(s(Res.string.home), close, Modifier.fillMaxWidth().testTag("recover-home"), inset = false)
                }
                spots.canRecover -> {
                    if (story != null) link(s(Res.string.home_recovery_stories)) { model.openEntry(story) }
                    StatusMessage(s(if (home.collections.canRecover) Res.string.home_recovery_both
                        else Res.string.home_recovery_spots))
                    retry(s(Res.string.home_recovery_load_spots), HomeSection.SPOTS, spots)
                    if (home.collections.canRecover) retry(s(Res.string.home_recovery_load_collections),
                        HomeSection.COLLECTIONS, home.collections, secondary = true)
                    link(s(Res.string.home_recovery_agenda), ::agenda)
                }
                home.collections.canRecover -> {
                    val offline = home.collections.failure?.status == 0
                    if (!offline && first != null) link(first.title) { model.openEntry(first) }
                    link(s(Res.string.home_recovery_schedule), ::agenda)
                    StatusMessage(s(if (offline) Res.string.home_recovery_offline else Res.string.home_recovery_collections))
                    retry(s(if (offline) Res.string.home_recovery_retry_collections else Res.string.retry),
                        HomeSection.COLLECTIONS, home.collections)
                    if (offline) link(s(Res.string.notification_home), close)
                }
                home.stories.canRecover || home.weekend.canRecover -> {
                    if (pick != null) link(s(Res.string.home_recovery_picks)) { model.openEntry(pick) }
                    StatusMessage(s(when {
                        !home.stories.canRecover -> Res.string.home_recovery_trip_down
                        !home.weekend.canRecover -> Res.string.home_recovery_story_down
                        state.identity.progressUnavailable && state.identity.homeQuests().isEmpty() ->
                            Res.string.home_recovery_news_quests
                        else -> Res.string.home_recovery_news
                    }))
                    if (home.stories.canRecover) retry(s(Res.string.home_recovery_retry_news), HomeSection.ARTICLES, home.stories)
                    link(s(Res.string.home_recovery_quests)) { model.open(TravelerRoute(Destination.QUESTS)) }
                    if (home.weekend.canRecover) retry(s(Res.string.home_recovery_trips), HomeSection.WEEKEND,
                        home.weekend, secondary = home.stories.canRecover)
                }
                sections.any { it.loading } -> LoadingTextRows()
                else -> {
                    StatusMessage(s(Res.string.home_recovery_remaining))
                    link(s(Res.string.notification_home), close)
                }
            }
        }
    }
}
