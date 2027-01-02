package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.testing.TravelerLocationFixture
import com.floopel.traveler.platform.maps.labelBounds
import com.floopel.traveler.platform.maps.pinBitmap
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerCategoryMarkerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val point = GeoPoint(-7.8, 110.36)
    private fun render(pin: TravelerMapPin) =
        pinBitmap(pin, true, 2f, 0xFF3730A3.toInt(), 0xFF202333.toInt(), Color.WHITE, Color.WHITE, testSpotLabel)

    @Test fun explorerRetainsCategoriesAndUsesTheMatchingSelectedMarker() {
        val fixture = TravelerLocationFixture()
        val spots = listOf(
            fixture.spot.copy(id = "taman", title = "Taman Sari", geo = point, categorySlug = "heritage",
                markerStyle = SpotMarkerStyle("heritage", "#A95416")),
            fixture.spot.copy(id = "fort", title = "Benteng Vredeburg", geo = GeoPoint(-7.802, 110.38), categorySlug = "museum"),
        )
        fixture.areaSpots = spots
        val catalog = object : TravelerCatalog by fixture.catalog {
            override suspend fun mapMarkers(bbox: String) = CatalogResult.Ready(CatalogMapPage(spots, false))
        }
        val runtime = fixture.runtime.let { r -> TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution,
            r.trips, r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups,
            r.newOperationKey, r.startup) }
        var latest = emptyList<TravelerMapPin>()
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) },
                    mapRenderer = { request, modifier, events ->
                    Box(modifier)
                    SideEffect { latest = request.pins }
                    LaunchedEffect(request.camera.key) {
                        events.status(TravelerMapStatus.READY)
                        events.viewport(TravelerMapViewport(point, 14f, 110.3, -7.9, 110.5, -7.7))
                    }
                })
            }
        }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("navigation-explorer").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-explorer").performClick()
        ui.waitUntil(10_000) { latest.size == 2 }
        val pins = ui.runOnIdle { latest }
        assertEquals(spots.map { it.id }, pins.map { it.id })
        assertEquals(listOf("heritage", "museum"), pins.map { it.spotMarker?.categorySlug })
        assertEquals(SpotMarkerStyle("heritage", "#A95416"), pins.first().spotMarker?.style)
        assertEquals("taman", pins.single { it.selected }.id)
        // Use the app's actual bitmap renderer, with no network tiles or Google Maps key.
        val sheet = Bitmap.createBitmap(800, 672, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xFFEEF0EA.toInt())
        val unknown = pins.first().copy(title = "Spot", selected = false, spotMarker = ExplorerSpotMarker(null))
        val future = unknown.copy(spotMarker = ExplorerSpotMarker("unknown-category"))
        assertTrue(render(unknown).sameAs(render(future)))
        val rows = listOf(pins, pins.map { it.copy(selected = !it.selected) }, listOf(unknown, future))
        rows.forEachIndexed { row, items ->
            items.forEachIndexed { column, pin ->
                val marker = render(pin)
                val size = if (pin.selected) 40 else 32
                assertEquals((14 + 55 + size) * 2, marker.height)
                assertEquals(marker.height - 2f, marker.height * pin.labelBounds(0f).anchorRatio, .01f)
                val color = when (pin.spotMarker?.categorySlug) {
                    "heritage" -> 0xFFA95416.toInt()
                    "museum" -> 0xFF865295.toInt()
                    else -> 0xFF586568.toInt()
                }
                assertEquals(color, marker.getPixel(marker.width / 2, marker.height - size / 3))
                canvas.drawBitmap(marker, column * 400f + (400 - marker.width) / 2f, (row + 1) * 224f - marker.height - 14f, null)
            }
        }
        val location = unknown.copy(location = true, spotMarker = null)
        assertTrue(render(location).sameAs(render(location.copy(spotMarker = ExplorerSpotMarker("museum")))))
        val file = requireNotNull(ui.activity.getExternalFilesDir("audit")).resolve("explorer-markers.png")
        file.outputStream().use { check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
