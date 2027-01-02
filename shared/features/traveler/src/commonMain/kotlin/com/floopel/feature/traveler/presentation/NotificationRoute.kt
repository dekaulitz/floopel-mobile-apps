package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.focusedMessage
import com.floopel.feature.traveler.domain.model.NotificationClass
import com.floopel.feature.traveler.domain.model.TravelerNotification

internal const val LegalNoticeOrigin = "legal-notice"
internal const val ReconsentNoticeKind = "legal.reconsent_required"
private val editionTarget = Regex("/legal/(terms|privacy)/([0-9]+[.][0-9]+)")

/** Only a recipient's current system notice can select a published legal edition. */
internal val TravelerNotification.legalReader: TravelerRoute?
    get() {
        if (kind != ReconsentNoticeKind || classification != NotificationClass.SYSTEM) return null
        val match = editionTarget.matchEntire(targetUrl ?: return null) ?: return null
        return TravelerRoute(Destination.LEGAL, match.groupValues[1], LegalNoticeOrigin,
            inboxId = id, slug = match.groupValues[2])
    }

internal fun TravelerRoute.matchesNotice(item: TravelerNotification): Boolean {
    val reader = item.legalReader ?: return false
    return destination == Destination.NOTIFICATION_DETAIL && extra == LegalNoticeOrigin &&
        id == item.id && slug == reader.id + "/" + reader.slug
}

internal val TravelerState.visibleNoticeDocument
    get() = noticeDocument.value?.takeIf {
        identity.signedIn && route.destination == Destination.LEGAL && route.extra == LegalNoticeOrigin &&
            route.inboxId != null && !noticeDocument.loading && noticeDocument.failure == null &&
            it.type == route.id && it.version == route.slug
    }

internal const val PreviewInboxTarget = "inbox-preview"

internal val TravelerRoute.checkingGroupInvitation: Boolean
    get() = destination == Destination.NOTIFICATION_OPEN && extra.isNotEmpty() && extra != PreviewInboxTarget

/** Server registry destinations only. An inbox UUID is never substituted for a source UUID. */
internal fun notificationRoute(target: String?): TravelerRoute? {
    if (target == null || '?' in target || '#' in target || '%' in target) return null
    if (target == "/me/itinerary-moderation") return TravelerRoute(Destination.OWNER_MODERATION)
    val id = "([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})"
    val routes = listOf("/me/trip-notices/" to Destination.NOTICE,
        "/trip-applications/" to Destination.APPLICATION, "/trips/" to Destination.TRIP,
        "/quest-groups/" to Destination.QUEST_GROUP, "/quest-group-invitations/" to Destination.QUEST_GROUP_INVITATION)
    for ((prefix, destination) in routes) {
        Regex("^$prefix$id$").matchEntire(target)?.let { return TravelerRoute(destination, it.groupValues[1]) }
    }
    return null
}

private const val discussionId = "([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})"
private val discussionTarget = Regex("/open-trips/$discussionId/comments/$discussionId")

internal val TravelerNotification.isDiscussionNotice: Boolean
    get() = kind == "trip.comment_received" || kind == "trip.comment_replied"

internal val TravelerNotification.discussionReader: TravelerRoute?
    get() {
        if (!isDiscussionNotice || classification != NotificationClass.ACTIVITY) return null
        val (trip, message) = discussionTarget.matchEntire(targetUrl ?: return null)?.destructured ?: return null
        if (listOf(trip, message).any { it == "00000000-0000-0000-0000-000000000000" }) return null
        return TravelerRoute(Destination.APPLY, trip, "reader", inboxId = id, discussionMessageId = message)
    }

internal val TravelerState.focusedDiscussionReady: Boolean
    get() {
        val message = route.discussionMessageId ?: return false
        val comments = spotContent.comments
        return discussionTrip != null && comments.open && comments.scope?.route == route &&
            comments.focusId == message && !comments.page.loading && comments.page.failure == null &&
            comments.page.value?.focusedMessage(message) != null
    }
