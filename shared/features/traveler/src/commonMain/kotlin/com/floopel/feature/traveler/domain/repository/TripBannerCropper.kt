package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.*

/** Native decoding/export only; the selected bytes never enter saved state or network until confirmation. */
fun interface TripBannerCropper {
    suspend fun crop(image: TravelerImage, crop: TripBannerCrop): TripBannerCropResult
}
