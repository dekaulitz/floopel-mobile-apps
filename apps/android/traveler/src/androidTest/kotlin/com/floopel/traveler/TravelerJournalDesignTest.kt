package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/** Jurnal Jogja 2278:71338. Optional images live only in the test device's external files. */
@RunWith(AndroidJUnit4::class)
class TravelerJournalDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val folder get() = requireNotNull(ui.activity.getExternalFilesDir("audit-fixes"))
    private val area = LocationReference("area", "Kota Yogyakarta", "yogyakarta", "city")
    private val loads = CopyOnWriteArrayList<String>()
    @Volatile private var areaFails = false
    private val home get() = ui.onNodeWithTag("home-content")

    private fun launch(active: Int, local: Boolean = true, narrow: Boolean = false) {
        val photos = (0..14).map { folder.resolve("jogja-$it.png").toURI().toString() }
        val f = TravelerFigmaFixture()
        f.deviceArea = DeviceAdministrativeArea(area.name, null, "Indonesia", "ID", area)
        val r = f.runtime
        val running = listOf("Jejak Kota", "Mengenal Taman Sari", "Kunjungan ke benteng").take(active)
            .mapIndexed { i, title -> QuestRunning("part-$i", title, "active", if (i == 0) 1 else 0,
                if (i == 0) 2 else 1, emptyMap(), executionStatus = if (i == 2) "suspended" else "available") }
        f.base.identityState.value = f.base.identityState.value.let { it.copy(passport = it.passport!!.copy(running = running)) }
        val catalog = object : TravelerCatalog by r.catalog {
            override suspend fun discoverySpots(locale: String, center: GeoPoint?, locationId: String?): CatalogResult<List<CatalogEntry>> {
                loads += locationId ?: "global"
                if (locationId != null && areaFails) return CatalogResult.NetworkError
                val names = listOf("Taman Sari", "Benteng Vredeburg", "Jalan Malioboro")
                return CatalogResult.Ready(names.mapIndexed { i, title ->
                    f.spot.copy(id = "s$i", title = title, locationName = area.name,
                        coverUrl = if (locationId == null && i == 0) folder.resolve("home-journal-local.png").toURI().toString() else photos[i],
                        aiReference = if (i == 1) AiReferenceRating(4.6, false) else null)
                })
            }
            override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int, oneDayOnly: Boolean, sortByTitle: Boolean): CatalogResult<CatalogPage> {
                loads += if (oneDayOnly) "one-day" else "all-durations"
                val plans = listOf("Dari candi ke pantai", "Dua candi, dua cerita").mapIndexed { i, title ->
                    f.base.curatedPlan.copy(id = "r$i", title = title, coverUrl = photos[8 + i], itineraryDays = 1,
                        isCurated = true, spotCount = 2, locations = listOf(area.copy(name = "Sleman")))
                }
                return CatalogResult.Ready(CatalogPage(listOf(f.base.curatedPlan) + plans, 1, 1))
            }
            override suspend fun collections(locale: String, perPage: Int): CatalogResult<List<CatalogEntry>> {
                loads += "collections"
                return CatalogResult.Ready(listOf("Jejak sejarah kota", "Menunggu senja").mapIndexed { i, name ->
                    f.collection.copy(id = "c$i", title = name, locations = listOf(area), spotCount = 2 + i,
                        previewUrls = if (i == 0) listOf(photos[5], photos[1]) else photos.subList(2, 5))
                })
            }
            override suspend fun stories(locale: String, type: StoryType?, perPage: Int) =
                CatalogResult.Ready(listOf(f.article.copy(title = "Pagi di jantung Jogja", coverUrl = photos[14],
                    story = StoryMetadata(null, null, 2, emptyList()))))
            override suspend fun topLocations(locale: String, perPage: Int, citiesOnly: Boolean): CatalogResult<List<CatalogEntry>> {
                loads += if (citiesOnly) "cities" else "all-areas"
                return CatalogResult.Ready(listOf(area.name, "Kabupaten Sleman", "Kabupaten Bantul", "Kabupaten Magelang")
                    .mapIndexed { i, name -> f.location.copy(id = "city$i", title = name, coverUrl = photos[10 + i], spotCount = 3 - i) })
            }
        }
        val trips = object : TravelerTripRepository by r.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                loads += "weekend"
                val names = listOf("Jalan pagi di Jogja", "Senja di selatan", "Potret Malioboro")
                return CatalogResult.Ready(OpenTripPage(names.mapIndexed { i, name ->
                    val day = if (i == 0) query.fromDate else query.toDate
                    f.base.openTrip.copy(id = "trip$i", name = name, banner = CatalogPhoto(photos[5+i], name),
                        startsOn = requireNotNull(day), endsOn = day, remainingParticipants = 3-i)
                }, null))
            }
        }
        val runtime = TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (narrow) 1.5f else 1f)) {
                Box(Modifier.width(if (narrow) 320.dp else 400.dp)) {
                    TravelerApp(runtime, {}, language = "id", mapLocation = { GeoPoint(-7.81, 110.36) },
                        mapLocationStatus = { if (local) TravelerMapLocationStatus.READY else TravelerMapLocationStatus.PERMISSION_REQUIRED },
                        backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        ui.waitUntil(8_000) { "cities" in loads && "collections" in loads && "one-day" in loads && "weekend" in loads &&
            (!local || "area" in loads) && ui.onAllNodesWithTag("home-shortcuts").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        folder.resolve("journal-$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun journalUsesRegisteredGeometryAndCatalogOrder() {
        launch(3)
        val quest = ui.onNodeWithTag("home-quest-part-0").getUnclippedBoundsInRoot()
        val next = ui.onNodeWithTag("home-quest-part-1").getUnclippedBoundsInRoot()
        assertEquals(320f, (quest.right - quest.left).value, .6f)
        assertEquals(124f, (quest.bottom - quest.top).value, .6f)
        assertEquals(12f, (next.left - quest.right).value, .6f)
        assertEquals(48f, (home.getUnclippedBoundsInRoot().right - next.left).value, .6f)
        ui.onNodeWithText("1 dari 2 aktivitas").assertIsDisplayed()
        ui.onNodeWithText("Dekat sini").assertIsDisplayed()
        capture("header")
        home.performScrollToKey("spots")
        ui.onNodeWithTag("catalog-rating-s0", true).assertDoesNotExist()
        ui.onNodeWithTag("catalog-rating-s1", true).assertIsDisplayed()
        ui.onNodeWithTag("home-trip-trip2").assertIsDisplayed()
        capture("nearby")
        home.performScrollToKey("routes")
        ui.onNodeWithTag("home-route-curated-plan").assertDoesNotExist()
        ui.onNodeWithTag("home-route-r1").assertIsDisplayed()
        ui.onNodeWithTag("home-mosaic-c0-1", true).assertIsDisplayed()
        ui.onNodeWithTag("home-mosaic-c0-2", true).assertDoesNotExist()
        capture("routes")
        home.performScrollToKey("locations")
        ui.onNodeWithTag("home-location-city3").assert(hasText("0 Spot"))
        capture("locations")
    }

    @Test fun globalShowsItsScopeAndMapOpensExplorerWithoutPermissionPrompt() {
        launch(0, local = false)
        ui.onNodeWithTag("home-quests").assertDoesNotExist()
        ui.onNodeWithText("Semua wilayah").assertIsDisplayed()
        assertFalse("area" in loads)
        capture("global")
        ui.onNodeWithText("Lihat peta").performClick()
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
    }

    @Test fun unavailableAreaIsRecoverableWithoutReloadingCollectionsOrWeekend() {
        areaFails = true
        launch(1)
        val card = ui.onNodeWithTag("home-quest-part-0").getUnclippedBoundsInRoot()
        assertEquals(360f, (card.right - card.left).value, .6f)
        ui.onNodeWithText("Semua wilayah").assertDoesNotExist()
        ui.onNodeWithText("Belum ada rekomendasi Spot.").assertDoesNotExist()
        capture("retry")
        areaFails = false
        ui.onNode(hasText("Coba lagi") and hasAnyAncestor(hasTestTag("home-rail-SPOT"))).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-spot-s0").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, loads.count { it == "area" })
        assertEquals(1, loads.count { it == "collections" })
        assertEquals(1, loads.count { it == "weekend" })
    }

    @Test fun narrowLargeTextPreservesActionsAndOpensCuratedCommunity() {
        launch(3, narrow = true)
        home.performScrollToKey("quests")
        ui.onNodeWithTag("home-quest-part-0").assertHasClickAction()
        capture("large")
        home.performScrollToKey("routes")
        ui.onNode(hasText("Lihat semua") and hasAnyAncestor(hasTestTag("home-rail-ITINERARY"))).performClick()
        ui.onNodeWithTag("navigation-community").assertIsSelected()
        ui.waitUntil(5_000) { "all-durations" in loads }
    }
}
