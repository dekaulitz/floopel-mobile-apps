package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.RestMethod
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerFeedRepository
import com.floopel.feature.traveler.domain.repository.TravelerFriendRepository
import com.floopel.feature.traveler.feature.auth.TravelerSession
import kotlinx.serialization.json.*

/** Apps 5.11. Preferences belong to the viewer, mute to one active outgoing relationship. */
internal class NativeTravelerSocialApi(
    private val follow: NativeFollowApi,
    private val feed: TravelerFeedRepository,
    private val session: TravelerSession,
) : TravelerFriendRepository, TravelerFeedRepository by feed {
    override suspend fun preferences(): CatalogResult<FriendPush> =
        follow.request("/preferences", "FOLLOW_PREFERENCES") { it.preferences() }

    override suspend fun savePreferences(push: FriendPush, operation: String): CatalogResult<Unit> {
        if (!validNotificationId(operation)) return CatalogResult.InvalidResponse
        val body = buildJsonObject {
            put("follow_requests", push.incoming)
            put("follow_approvals", push.approved)
            put("public_itineraries", push.itinerary)
            put("open_trips", push.tripOpen)
        }
        return follow.request("/preferences", "FOLLOW_PREFERENCES", RestMethod.PUT, body, operation) {
            require(it.preferences() == push)
        }
    }

    override suspend fun relation(username: String): CatalogResult<PublicFollow> {
        val owner = session.identityGeneration
        val result = feed.relation(username)
        if (result !is CatalogResult.Ready) return result
        val profile = result.value
        val id = profile.relationId?.takeIf { profile.state == FollowState.FOLLOWING } ?: return result
        if (owner != session.identityGeneration || !validNotificationId(id)) return CatalogResult.InvalidResponse
        val muted = follow.request("/requests/$id/mute", "FOLLOW_MUTE") { it.data().flag("muted") }
        if (owner != session.identityGeneration) return CatalogResult.InvalidResponse
        return when {
            muted is CatalogResult.Ready -> CatalogResult.Ready(profile.copy(muted = muted.value))
            muted is CatalogResult.HttpError && muted.status in setOf(401, 403, 404) -> muted
            // A temporary preference failure must not invent a bell state or disable unfollow.
            else -> result
        }
    }

    override suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction,
        operation: String): CatalogResult<Unit> {
        if (action != FriendAction.MUTE && action != FriendAction.UNMUTE)
            return feed.change(person, relationId, action, operation)
        if (person == null || relationId == null || !validNotificationId(relationId) || !validNotificationId(operation))
            return CatalogResult.InvalidResponse
        val muted = action == FriendAction.MUTE
        val body = buildJsonObject { put("muted", muted) }
        return follow.request("/requests/$relationId/mute", "FOLLOW_MUTE", RestMethod.PUT, body, operation) {
            require(it.data().flag("muted") == muted)
        }
    }

    private fun JsonObject.data() = getValue("data").jsonObject
    private fun JsonObject.flag(key: String) = getValue(key).jsonPrimitive.also { require(!it.isString) }.boolean
    private fun JsonObject.preferences() = data().run {
        FriendPush(flag("follow_requests"), flag("follow_approvals"), flag("public_itineraries"), flag("open_trips"))
    }
}
