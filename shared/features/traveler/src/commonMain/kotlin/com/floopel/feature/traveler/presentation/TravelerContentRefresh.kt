package com.floopel.feature.traveler.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Restrict gestures to reads. A drag must never replay a mutation, start GPS or discard an editor. */
internal fun TravelerState.canRefreshContent(): Boolean {
    if (!identityRestored || !identity.signedIn || identity.accountRecoveryRequired || busy || identity.busy ||
        unknownOutcome || tripMutationRecovery.required || itineraryMutationRecovery.required ||
        questGroupMutationRecovery.required || tripAction != null || marketDraft != null) return false
    return when (route.destination) {
        Destination.HOME, Destination.COMMUNITY, Destination.OPEN_TRIPS, Destination.PROFILE,
        Destination.CATALOG, Destination.COUNTRIES, Destination.ADD_SPOT, Destination.ITINERARIES,
        Destination.TRIPS, Destination.INVITATIONS, Destination.MEMBERS, Destination.APPLICATIONS,
        Destination.TRIP_APPLICATIONS, Destination.NOTIFICATIONS, Destination.PUBLIC_PROFILE,
        Destination.PUBLIC_PLAN, Destination.SAVED_SPOTS, Destination.QUEST_GROUPS,
        Destination.QUEST_GROUP_INVITATIONS, Destination.PASSPORT -> true
        Destination.QUESTS -> nearbyQuests == null
        Destination.QUEST_GROUP -> !route.isQuestGroupManagement
        Destination.OWNER_MODERATION -> appealDraft == null
        Destination.PICK_PLAN -> route.id.isBlank()
        Destination.APPLY -> route.extra != "form" && applicationStatusTrip == null
        Destination.DETAIL -> !route.markerPreview && spotSaveReview == null
        Destination.TRIP -> route.extra.isBlank()
        Destination.SEARCH, Destination.EXPLORER -> true // These lists have their own state holders.
        else -> false
    }
}

/** Leaves the list composed during a refresh. Only unconsumed downward scroll reaches the indicator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TravelerContentBox(
    modifier: Modifier, refreshKey: Any?, enabled: Boolean,
    onRefresh: suspend () -> Unit, content: @Composable BoxScope.() -> Unit,
) {
    var refreshing by remember(refreshKey) { mutableStateOf(false) }
    val pull = key(refreshKey) { rememberPullToRefreshState() }
    LaunchedEffect(refreshKey, refreshing) {
        if (refreshing) try {
            onRefresh()
        } finally {
            refreshing = false
            // Do not flash the drag arrow again when the read finishes.
            pull.snapTo(0f)
        }
    }
    val gesture = if (enabled || refreshing) Modifier.pullToRefresh(
        isRefreshing = refreshing, state = pull, enabled = enabled && !refreshing,
        onRefresh = { refreshing = true },
    ) else Modifier
    Box(modifier.then(gesture)) {
        content()
        if (!refreshing && enabled && pull.distanceFraction > 0f) {
            // Only the drag affordance. Never delegate a pending read to the Material spinner.
            PullToRefreshDefaults.Indicator(state = pull, isRefreshing = false,
                modifier = Modifier.align(Alignment.TopCenter).testTag("content-refresh-indicator"))
        }
    }
}
