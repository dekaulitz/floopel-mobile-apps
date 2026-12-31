package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.PublicVersionPage
import com.floopel.feature.traveler.domain.model.PublicVersionPreview

internal const val VersionHistory = "public-versions"
internal val TravelerRoute.isVersionHistory get() = destination == Destination.PUBLICATION && extra == VersionHistory
internal enum class RestoreNotice { CHANGED, UNAVAILABLE, UNKNOWN, ERROR }

/** Session-only. Neither a snapshot nor a pending confirmation belongs in saved navigation state. */
internal data class VersionHistoryState(
    val page: Int = 1,
    val versions: ReadState<PublicVersionPage> = ReadState(),
    val preview: ReadState<PublicVersionPreview> = ReadState(),
    val confirming: Boolean = false,
    val notice: RestoreNotice? = null,
)

internal val TravelerState.canOpenVersionHistory: Boolean get() {
    val plan = itinerary.value?.itinerary ?: return false
    return identity.signedIn && !busy && !unknownOutcome && !itinerary.loading && itinerary.failure == null &&
        plan.id == route.id && plan.isOwner && !plan.isCurated &&
        route.destination in setOf(Destination.PUBLICATION, Destination.SHARE) &&
        !route.isVersionHistory && !distribution.loading && distribution.failure == null &&
        distribution.value?.id == plan.id && !pendingPublication.loading && pendingPublication.failure == null &&
        pendingPublication.value == null
}
