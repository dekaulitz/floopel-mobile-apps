package com.floopel.feature.traveler.presentation.friends

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*

internal fun TravelerViewModel.friendList(list: FriendList) {
    if (friends != null) open(TravelerRoute(Destination.FRIENDS, extra = list.name))
}

internal fun TravelerViewModel.reviewIncoming(requestId: String) {
    val current = state.value
    val ui = friends?.state?.value ?: return
    val incoming = ui.public?.incoming ?: return
    if (ui.locked || ui.source != current.friendSource() || incoming.state != FollowState.PENDING ||
        requestId.isBlank() || incoming.requestId != requestId) return
    // The private directory rechecks the ID and may find it on a later page.
    // There is no inbox event to acknowledge when entering from a profile.
    open(TravelerRoute(Destination.FRIENDS, requestId, FriendList.INCOMING.name))
}

internal fun TravelerViewModel.openPost(post: FriendPost) {
    if (post.kind == FeedKind.OPEN_TRIP) openTrip(post.destination)
    else open(TravelerRoute(Destination.PUBLIC_PLAN, post.destination))
}

internal fun FriendNotice.routeOrNull(): TravelerRoute? {
    val id = target?.takeIf { it.isNotBlank() && it.length <= 200 && it.none { c -> c.isWhitespace() || c in "/?#%" } }
        ?: return null
    return when (event) {
        FriendEvent.REQUEST -> TravelerRoute(Destination.FRIENDS, id, FriendList.INCOMING.name)
        FriendEvent.APPROVED -> TravelerRoute(Destination.PUBLIC_PROFILE, id)
        FriendEvent.ITINERARY -> TravelerRoute(Destination.PUBLIC_PLAN, id)
        FriendEvent.TRIP -> TravelerRoute(Destination.APPLY, id, "reader")
    }
}

internal fun TravelerState.friendTargetReady(ui: FriendUi?): Boolean {
    if (route.inboxId == null || ui == null) return false
    val current = notification.value?.takeIf { it.id == route.inboxId && notification.failure == null && !notification.loading }
        ?.friend ?: return false
    if (current.routeOrNull()?.copy(inboxId = route.inboxId) != route) return false
    return when (current.event) {
        FriendEvent.REQUEST -> ui.source == friendSource() && !ui.failed && !ui.loading &&
            ui.people.any { it.id == route.id && it.person != null }
        FriendEvent.APPROVED -> publicProfile.value?.username == route.id && publicProfile.failure == null && !publicProfile.loading
        FriendEvent.ITINERARY -> publicPlan.value?.slug == route.id && publicPlan.failure == null && !publicPlan.loading
        FriendEvent.TRIP -> openTrip.value?.id == route.id && openTrip.failure == null && !openTrip.loading
    }
}
