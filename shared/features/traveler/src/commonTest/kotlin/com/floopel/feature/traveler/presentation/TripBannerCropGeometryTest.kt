package com.floopel.feature.traveler.presentation

import com.floopel.feature.traveler.domain.model.*
import kotlin.test.*

class TripBannerCropGeometryTest {
    @Test fun portraitCanBeMovedFromTheCenterToItsTopWithoutAnyBlankArea() {
        val center = bannerCropWindow(480f, 960f, TripBannerCrop())
        val top = bannerCropWindow(480f, 960f, TripBannerCrop(panY = 10f))
        assertTrue(center.top > 300f); assertEquals(0f, top.top)
        assertEquals(480f, top.width); assertEquals(TripBannerPolicy.AspectRatio, top.width / top.height, .0001f)
    }
    @Test fun everyRotationAndZoomKeepsTheRequestedWindowInsideTheOrientedSource() {
        for ((width, height) in listOf(480f to 960f, 1600f to 600f, 900f to 900f)) {
            for (turn in 0..3) for (zoom in listOf(1f, 2f, 8f)) for (pan in listOf(-10f, 0f, 10f)) {
                val crop = TripBannerCrop(zoom, pan, -pan, turn)
                val rect = bannerCropWindow(width, height, crop)
                val w = if (turn % 2 == 0) width else height; val h = if (turn % 2 == 0) height else width
                assertTrue(rect.left >= 0 && rect.top >= 0)
                assertTrue(rect.left + rect.width <= w + .001f && rect.top + rect.height <= h + .001f)
                assertEquals(TripBannerPolicy.AspectRatio, rect.width / rect.height, .0001f)
            }
        }
    }
    @Test fun zoomingOutClampsAFormerPanToTheVisibleEdgesAndMatchesExportGeometry() {
        val clamped = clampBannerCrop(480f, 960f, TripBannerCrop(panX = 8f, panY = 8f))
        assertEquals(0f, clamped.panX)
        assertTrue(clamped.panY in 1f..2f)
        assertEquals(bannerCropWindow(480f, 960f, TripBannerCrop(panX = 8f, panY = 8f)), bannerCropWindow(480f, 960f, clamped))
    }
    @Test fun invalidCoordinatesAndUnboundedZoomCannotEnterTheCropState() {
        assertFailsWith<IllegalArgumentException> { TripBannerCrop(zoom = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { TripBannerCrop(zoom = 9f) }
        assertFailsWith<IllegalArgumentException> { TripBannerCrop(panY = Float.POSITIVE_INFINITY) }
        assertFailsWith<IllegalArgumentException> { bannerCropWindow(0f, 960f, TripBannerCrop()) }
    }
}
