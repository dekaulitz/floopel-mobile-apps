package com.floopel.feature.traveler.domain.model

import kotlin.time.Instant

enum class FriendList { INCOMING, SENT, FOLLOWERS, FOLLOWING, BLOCKED, SUSPENDED, PREFERENCES }
enum class FollowState { NONE, PENDING, FOLLOWING }
enum class FriendAction { REQUEST, CANCEL, APPROVE, DECLINE, UNFOLLOW, REMOVE, BLOCK, UNBLOCK, MUTE, UNMUTE }
enum class FeedKind { ITINERARY, OPEN_TRIP }

data class FriendAccount(val id: String, val username: String, val name: String, val avatar: String? = null)
data class FollowStats(val followers: Int?, val following: Int?, val incoming: Int?, val sent: Int?)
data class FollowDirection(val requestId: String, val state: FollowState)
data class PublicFollow(
    val person: FriendAccount, val followers: Int?, val state: FollowState, val muted: Boolean? = null,
    val relationId: String? = null, val canRequest: Boolean = true, val retryAt: Instant? = null,
    val incoming: FollowDirection? = null,
)
data class FollowRow(
    val id: String, val person: FriendAccount?, val timeLabel: String? = null,
    val createdAt: Instant? = null, val suspendedIncoming: Boolean? = null,
)
data class FriendPage<T>(val items: List<T>, val next: String? = null)
/** The Home projection contains author summaries only. Resolve publications on demand. */
data class StoryAuthor(val author: FriendAccount, val count: Int, val unseen: Boolean, val latest: Instant)
data class FriendPush(val incoming: Boolean, val approved: Boolean, val itinerary: Boolean, val tripOpen: Boolean)

/** Only an authorized, current public snapshot. Each new publication has a distinct identity. */
data class FriendPost(
    val publicationId: String, val kind: FeedKind, val author: FriendAccount,
    val destination: String, val title: String, val publishedAt: Instant,
    val place: String, val details: String, val badge: String,
    val summary: String? = null, val cover: String? = null, val seen: Boolean = false,
    val tripDate: String? = null,
) {
    val key get() = kind.name + "/" + publicationId
}

enum class FriendEvent { REQUEST, APPROVED, ITINERARY, TRIP }
data class FriendNotice(val event: FriendEvent, val subject: String, val target: String?, val avatar: String? = null)
