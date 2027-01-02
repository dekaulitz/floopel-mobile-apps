package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.ProfilePhotoUpload
import com.floopel.feature.traveler.domain.model.TravelerImage

/** Owner-only cover operations. An accepted upload has not yet replaced the public cover. */
interface TravelerProfileBannerRepository {
    suspend fun uploadBanner(image: TravelerImage, generation: Long): CatalogResult<ProfilePhotoUpload>
    suspend fun bannerStatus(id: String, generation: Long): CatalogResult<ProfilePhotoUpload>
    suspend fun removeBanner(generation: Long): CatalogResult<Unit>
}
