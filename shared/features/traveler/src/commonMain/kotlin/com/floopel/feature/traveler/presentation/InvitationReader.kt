package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*

/** A label is display-only. Navigation always starts with a fresh read of the recipient's notification. */
internal val TravelerNotification.invitationTarget: TravelerRoute?
    get() {
        if (invitationTitle.isNullOrBlank()) return null
        val target = notificationRoute(targetUrl) ?: return null
        return when (kind) {
            "quest.group_invitation_received" -> target.takeIf {
                it.destination == Destination.QUEST_GROUP_INVITATION || it.destination == Destination.QUEST_GROUP
            }
            "trip.invitation_received" -> target.takeIf {
                it.destination == Destination.TRIP && invitationTripVisibility in setOf(TripVisibility.PUBLIC, TripVisibility.PRIVATE)
            }
            else -> null
        }
    }

internal sealed interface InvitationReader {
    data class Quest(val detail: QuestReader) : InvitationReader
    data class Trip(val access: TravelerTrip, val offer: OpenTrip? = null) : InvitationReader

    fun route(inboxId: String?): TravelerRoute = when (this) {
        is Quest -> TravelerRoute(Destination.QUEST, detail.card.id, slug = detail.card.slug,
            invitedQuestId = detail.card.id, inboxId = inboxId)
        is Trip -> TravelerRoute(if (offer == null) Destination.TRIP else Destination.APPLY, access.id, inboxId = inboxId)
    }
}

internal val TravelerState.invitedReaderReady: Boolean
    get() = route.inboxId != null && when (route.destination) {
        Destination.QUEST -> route.invitedQuestId == route.id && quest.value?.card?.id == route.id &&
            !quest.loading && quest.failure == null
        Destination.APPLY -> openTrip.value?.id == route.id && !openTrip.loading && openTrip.failure == null &&
            openTripAccess.value?.id == route.id && openTripAccess.value.capabilities?.visibility == TripVisibility.PUBLIC &&
            !openTripAccess.loading && openTripAccess.failure == null
        else -> false
    }

private val unavailable = CatalogResult.HttpError(404, code = "TARGET_UNAVAILABLE")

internal suspend fun TravelerRuntime.readInvitedQuest(id: String, slug: String?): CatalogResult<InvitationReader> {
    if (id.isBlank() || slug.isNullOrBlank()) return unavailable
    val result = identity.quest(slug)
    if (result !is CatalogResult.Ready) return result.failure()
    val card = result.value.card
    return if (card.id == id && card.slug == slug) CatalogResult.Ready(InvitationReader.Quest(result.value))
        else unavailable
}

internal suspend fun TravelerRuntime.readInvitationTarget(original: TravelerNotification, language: String): CatalogResult<InvitationReader> {
    val expected = original.invitationTarget ?: return unavailable
    val read = notifications.notification(original.id, language)
    if (read !is CatalogResult.Ready) return read.failure()
    val current = read.value
    if (current.id != original.id || current.kind != original.kind || current.invitationTarget != expected ||
        current.invitationTripVisibility != original.invitationTripVisibility) return unavailable
    return when (expected.destination) {
        Destination.QUEST_GROUP_INVITATION -> {
            val received = questGroups.invitation(expected.id, language)
            if (received !is CatalogResult.Ready) return received.failure()
            val invitation = received.value
            if (invitation.id != expected.id || invitation.status != "pending" || invitation.questTitle.isNullOrBlank())
                return unavailable
            readInvitedQuest(invitation.questId, invitation.questSlug)
        }
        Destination.QUEST_GROUP -> {
            val joined = questGroups.group(expected.id, language)
            if (joined !is CatalogResult.Ready) return joined.failure()
            val group = joined.value
            if (!group.available || group.id != expected.id || group.questTitle.isNullOrBlank()) return unavailable
            readInvitedQuest(group.questId, group.questSlug)
        }
        Destination.TRIP -> {
            val result = trips.detail(expected.id)
            if (result !is CatalogResult.Ready) return result.failure()
            val trip = result.value
            if (trip.id != expected.id || trip.status != TripStatus.ACTIVE ||
                trip.capabilities?.visibility != current.invitationTripVisibility ||
                (trip.role == TripCallerRole.INVITEE && trip.invitationId.isNullOrBlank())) return unavailable
            if (current.invitationTripVisibility == TripVisibility.PRIVATE)
                return CatalogResult.Ready(InvitationReader.Trip(trip))
            val public = trips.openTrip(trip.id)
            if (public !is CatalogResult.Ready) return public.failure()
            if (public.value.id != trip.id) return unavailable
            CatalogResult.Ready(InvitationReader.Trip(trip, public.value))
        }
        else -> unavailable
    }
}
