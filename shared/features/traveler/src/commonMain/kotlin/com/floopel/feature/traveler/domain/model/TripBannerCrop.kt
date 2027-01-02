package com.floopel.feature.traveler.domain.model

import kotlin.math.min

object TripBannerPolicy {
    const val AspectRatio = 400f / 168f
    const val MaxOutputWidth = 1280
}

/** Pan uses viewport widths/heights, after clockwise quarter-turn rotation. */
data class TripBannerCrop(val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f, val quarterTurns: Int = 0,
    val aspectRatio: Float = TripBannerPolicy.AspectRatio) {
    init { require(aspectRatio.isFinite() && aspectRatio > 0f && zoom.isFinite() && zoom in 1f..8f && panX.isFinite() && panY.isFinite() && quarterTurns in 0..3) }
}

data class BannerCropWindow(val left: Float, val top: Float, val width: Float, val height: Float)

/** Geometry is shared by the preview and native export, including source edges and rotation. */
fun bannerCropWindow(sourceWidth: Float, sourceHeight: Float, crop: TripBannerCrop): BannerCropWindow {
    require(sourceWidth.isFinite() && sourceHeight.isFinite() && sourceWidth > 0 && sourceHeight > 0)
    val w = if (crop.quarterTurns % 2 == 0) sourceWidth else sourceHeight
    val h = if (crop.quarterTurns % 2 == 0) sourceHeight else sourceWidth
    val width = min(w, h * crop.aspectRatio) / crop.zoom
    val height = width / crop.aspectRatio
    return BannerCropWindow(((w - width) / 2 - crop.panX * width).coerceIn(0f, (w - width).coerceAtLeast(0f)),
        ((h - height) / 2 - crop.panY * height).coerceIn(0f, (h - height).coerceAtLeast(0f)), width, height)
}

fun clampBannerCrop(sourceWidth: Float, sourceHeight: Float, crop: TripBannerCrop): TripBannerCrop {
    val window = bannerCropWindow(sourceWidth, sourceHeight, crop)
    val w = if (crop.quarterTurns % 2 == 0) sourceWidth else sourceHeight
    val h = if (crop.quarterTurns % 2 == 0) sourceHeight else sourceWidth
    return crop.copy(panX = ((w - window.width) / 2 - window.left) / window.width,
        panY = ((h - window.height) / 2 - window.top) / window.height)
}

sealed interface TripBannerCropResult {
    data class Ready(val image: TravelerImage) : TripBannerCropResult
    data object Invalid : TripBannerCropResult
    data object TooLarge : TripBannerCropResult
    data object ResourceLimited : TripBannerCropResult
}
