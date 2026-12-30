package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.*

/** Immutable public projections remain separate from the owner's working itinerary. */
interface TravelerPublicRepository {
    suspend fun questActivities(point: GeoPoint?, locale: String, page: Int, perPage: Int = 20, radiusMeters: Int = TravelerExploreRadius.DEFAULT_METERS): CatalogResult<PublicAchievementPage<PublicQuestActivity>> = CatalogResult.InvalidResponse
    suspend fun progress(username: String): CatalogResult<PublicProfileProgress>
    suspend fun profile(username: String): CatalogResult<TravelerPublicProfile>
    suspend fun profileItineraries(username: String, page: Int = 1): CatalogResult<PublicGalleryPage<PublicItinerarySummary>>
    suspend fun profileSpots(username: String, page: Int = 1): CatalogResult<PublicGalleryPage<CatalogEntry>>
    suspend fun completedQuests(username: String, locale: String, page: Int): CatalogResult<PublicAchievementPage<PublicCompletedQuest>>
    suspend fun badges(username: String, locale: String, page: Int): CatalogResult<PublicAchievementPage<PublicProfileBadge>>
    suspend fun itineraries(page: Int): CatalogResult<List<PublicItinerarySummary>>
    /** Searches the complete public publication catalog before pagination. */
    suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter = FeedFilter()): CatalogResult<PublicFeedPage> {
        if (query.isNotBlank() || locationId != null || filter != FeedFilter()) return CatalogResult.InvalidResponse
        return when (val result = itineraries(page)) {
            is CatalogResult.Ready -> CatalogResult.Ready(PublicFeedPage(result.value))
            is CatalogResult.HttpError -> result
            is CatalogResult.Maintenance -> result
            CatalogResult.NetworkError -> CatalogResult.NetworkError
            CatalogResult.InvalidResponse -> CatalogResult.InvalidResponse
        }
    }
    suspend fun itinerary(slug: String): CatalogResult<PublicItinerarySnapshot>
}
