package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.*

/**
 * Optional capability. All reads are scoped to the authenticated viewer. The server owns
 * visibility, follow windows, pagination, limits and delivery. There is no public-list fallback.
 */
interface TravelerFollowRepository {
    suspend fun totals(): CatalogResult<FollowStats>
    suspend fun relation(username: String): CatalogResult<PublicFollow>
    suspend fun people(list: FriendList, cursor: String?): CatalogResult<FriendPage<FollowRow>>
    suspend fun change(person: FriendAccount?, relationId: String?, action: FriendAction, operation: String): CatalogResult<Unit>
}

interface TravelerFeedRepository : TravelerFollowRepository {
    suspend fun feed(kind: FeedKind?, cursor: String?, limit: Int = 20): CatalogResult<FriendPage<FriendPost>>
    suspend fun storyAuthors(cursor: String?): CatalogResult<FriendPage<StoryAuthor>>
    suspend fun storyItems(authorRef: String, cursor: String?): CatalogResult<FriendPage<FriendPost>>
    suspend fun seen(kind: FeedKind, publicationId: String): CatalogResult<Unit>
}

/** Separate capability: a feed never implies permission to deliver social notifications. */
interface TravelerFriendRepository : TravelerFeedRepository {
    suspend fun preferences(): CatalogResult<FriendPush>
    suspend fun savePreferences(push: FriendPush, operation: String): CatalogResult<Unit>
}
