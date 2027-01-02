package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TravelerNearbyTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()

    private fun runtime(catalog: TravelerCatalog = f.catalog, trips: TravelerTripRepository = f.trips) = with(f.runtime) {
        TravelerRuntime(identity, catalog, itineraries, distribution, trips, notifications, account, legal,
            registration, publicContent, savedSpots, questGroups, newOperationKey, startup)
    }

    private fun waitTag(tag: String) {
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String) {
        val image = ui.onRoot().captureToImage().asAndroidBitmap()
        ui.activity.getExternalFilesDir("audit")!!.resolve("$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun panReplacesTheCityCarouselAndClearsItWhenLeavingTheCatalog() {
        val area = CatalogEntry("city", "bandung", "Bandung", null, CatalogKind.LOCATION, null,
            geo = GeoPoint(-6.9179137, 107.609448), locationLevel = "city")
        val braga = CatalogEntry("braga", "braga", "Jalan Braga", null, CatalogKind.SPOT, null,
            locationName = area.title, geo = area.geo)
        val museum = braga.copy(id = "museum", slug = "museum", title = "Museum Gedung Sate", geo = GeoPoint(-6.902459, 107.61873))
        val catalog = object : TravelerCatalog by f.catalog {
            override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean) = CatalogResult.Ready(listOf(area))
            override suspend fun detail(item: CatalogEntry, locale: String) = CatalogResult.Ready(item)
            override suspend fun nearestLocation(point: GeoPoint) = CatalogResult.Ready(area)
            override suspend fun spots(locale: String, locationId: String?, perPage: Int) = CatalogResult.Ready(listOf(braga))
            override suspend fun mapMarkers(bbox: String): CatalogResult<CatalogMapPage> {
                val west = bbox.substringBefore(',').toDouble()
                val items = when {
                    west < 107.61 -> listOf(braga)
                    west < 107.63 -> listOf(museum)
                    else -> emptyList()
                }
                return CatalogResult.Ready(CatalogMapPage(items, false))
            }
        }
        var callbacks: TravelerMapEvents? = null
        var pins = emptyList<TravelerMapPin>()
        val app = runtime(catalog)
        ui.setContent {
            TravelerApp(app, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) }, mapRenderer = { request, modifier, events ->
                Box(modifier)
                SideEffect {
                    callbacks = events
                    pins = request.pins
                }
            })
        }
        waitTag("navigation-explorer")
        ui.onNodeWithTag("navigation-explorer").performClick()
        waitTag("explorer-spot-braga")
        fun pan(point: GeoPoint) = ui.runOnIdle {
            val events = requireNotNull(callbacks)
            events.gestureStarted()
            events.viewport(TravelerMapViewport(point, 15f, point.longitude - .004, point.latitude - .004,
                point.longitude + .004, point.latitude + .004))
        }
        pan(museum.geo!!)
        waitTag("explorer-spot-museum")
        ui.runOnIdle { assertEquals("museum", pins.single { it.selected }.id) }
        ui.onNodeWithTag("explorer-spot-museum").assertIsDisplayed()
        ui.onNodeWithTag("explorer-spot-braga").assertDoesNotExist()
        capture("nearby-museum")
        pan(GeoPoint(-6.89, 107.67))
        waitTag("map-widen")
        ui.runOnIdle { assertTrue(pins.isEmpty()) }
        ui.onNodeWithTag("explorer-spot-museum").assertDoesNotExist()
        pan(braga.geo!!)
        waitTag("explorer-spot-braga")
        ui.runOnIdle { assertEquals("braga", pins.single { it.selected }.id) }
        ui.onNodeWithTag("map-widen").assertDoesNotExist()
    }

    @Test fun ongoingTripLeavesSpaceAndRendersItsOwnPreview() {
        val trip = f.trip.copy(capabilities = TripMemberCapabilities(TripVisibility.PUBLIC, null, null,
            5, 5, false, null, false, schedule = OpenTripSchedule.ONGOING))
        val image = ui.activity.cacheDir.resolve("trip-preview-test.png")
        val color = Color.rgb(11, 152, 121)
        image.outputStream().use { stream ->
            Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
                eraseColor(color)
                compress(Bitmap.CompressFormat.PNG, 100, stream)
                recycle()
            }
        }
        val calls = AtomicInteger()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun mine() = CatalogResult.Ready(listOf(trip))
            override suspend fun openTrip(id: String): CatalogResult<OpenTrip> {
                calls.incrementAndGet()
                if (id != trip.id) return CatalogResult.HttpError(404)
                val preview = OpenTripStop(f.spot.copy(coverUrl = image.absolutePath), f.publicPlan.locations.first(), 1, 1)
                return CatalogResult.Ready(f.openTrip.copy(id = trip.id, banner = null, previewSpot = preview))
            }
        }
        val app = runtime(trips = trips)
        ui.setContent { IndonesianTestContent { TravelerApp(app, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) }) } }
        waitTag("home-content")
        ui.waitUntil(8_000) { calls.get() > 0 }
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-ongoing-trip"))
        waitTag("home-trip-photo")
        val photo = ui.onNodeWithTag("home-trip-photo")
        val title = ui.onNodeWithText("Trip berlangsung").getUnclippedBoundsInRoot()
        // 14 dp title gap plus 14 dp inside the card.
        assertEquals(28f, (photo.getUnclippedBoundsInRoot().top - title.bottom).value, 1f)
        ui.waitUntil(6_000) {
            val bitmap = photo.captureToImage().asAndroidBitmap()
            bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) == color
        }
        assertEquals(1, calls.get())
        capture("ongoing-photo")
    }
}
