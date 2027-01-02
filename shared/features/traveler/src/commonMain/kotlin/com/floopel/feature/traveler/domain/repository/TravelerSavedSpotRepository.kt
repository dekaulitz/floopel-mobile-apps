package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.*

interface TravelerSavedSpotRepository {
    suspend fun savedSpots(page: Int = 1): CatalogResult<SavedSpotPage>
    /** First owner page for the profile count, without resolving display addresses. */
    suspend fun savedSpotSummary(): CatalogResult<SavedSpotPage> = savedSpots(1)
    suspend fun isSaved(spotId: String): CatalogResult<Boolean>
    suspend fun setSaved(spotId: String, saved: Boolean): CatalogResult<Boolean>
}
