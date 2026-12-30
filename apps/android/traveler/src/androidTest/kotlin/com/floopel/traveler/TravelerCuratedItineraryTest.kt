package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerCatalog
import com.floopel.feature.traveler.testing.TravelerFixture
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic public itinerary: no network or account mutations on the user's backend. */
@RunWith(AndroidJUnit4::class)
class TravelerCuratedItineraryTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val spots = (1..3).map { f.spot.copy(id = "spot-$it", slug = "spot-$it", title = "Tempat simulasi $it") }
    private val plan = f.curatedPlan.copy(isCurated = true, spotCount = 3, itineraryDayTitles = mapOf(2 to "Kota lama"), itineraryStops = spots.mapIndexed { index, spot ->
        PublicItineraryStop("stop-$index", spot, if (index < 2) 1 else 2, if (index < 2) index else 0,
            null, null, 0, null, null)
    })
    @Volatile private var result: CatalogResult<CatalogEntry> = CatalogResult.Ready(plan)
    private val openedSpots = CopyOnWriteArrayList<CatalogEntry>()
    private fun launch() {
        val r = f.runtime
        val catalog = object : TravelerCatalog by r.catalog {
            override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int, oneDayOnly: Boolean, sortByTitle: Boolean) =
                CatalogResult.Ready(CatalogPage(listOf(plan.copy(itineraryStops = emptyList())), 1, 1))
            override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
                if (item.kind == CatalogKind.ITINERARY) return result
                if (item.kind == CatalogKind.SPOT) {
                    openedSpots += item
                    return CatalogResult.Ready(spots.first { it.id == item.id })
                }
                return r.catalog.detail(item, locale)
            }
        }
        val runtime = TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, r.trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-content").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onNodeWithText("Kurasi Floopel").performClick()
        ui.onNodeWithTag("curated-plan-action").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-itinerary-content").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun viewingCuratedPlanShowsDailyPlacesAndOpensTheSelectedSpotRatherThanAStory() {
        launch()
        ui.onNodeWithTag("itinerary-cover").assert(hasAnyDescendant(hasText("KURASI FLOOPEL")))
        ui.onNodeWithTag("itinerary-back").assertHasClickAction()
        ui.onNodeWithText("Cerita perjalanan").assertDoesNotExist()
        ui.onNodeWithText(plan.title).assertIsDisplayed()
        ui.onNodeWithText("2 hari", substring = true).assertIsDisplayed()
        ui.onNodeWithTag("catalog-itinerary-content").performScrollToNode(hasText("Hari 1"))
        ui.onNodeWithText("Hari 1").assertIsDisplayed()
        ui.onNodeWithTag("catalog-itinerary-content").performScrollToNode(hasTestTag("catalog-itinerary-stop-stop-2"))
        ui.onNodeWithText("Hari 2 · Kota lama").assertExists()
        val list = ui.onNodeWithTag("catalog-itinerary-content")
        list.performScrollToNode(hasTestTag("reader-comments"))
        ui.onNodeWithTag("catalog-itinerary-all").assertHasClickAction()
        val copy = ui.onNodeWithTag("catalog-itinerary-copy").assertIsDisplayed().assertIsEnabled().fetchSemanticsNode().boundsInRoot
        val discussion = ui.onNodeWithTag("reader-comments").assertTextEquals("Lihat diskusi").fetchSemanticsNode().boundsInRoot
        assertTrue(copy.bottom <= discussion.top)
        list.performScrollToNode(hasTestTag("catalog-itinerary-stop-stop-2"))
        assertEquals(0, f.cloneCalls.get()); capture("daily-places")
        ui.onNodeWithTag("catalog-itinerary-stop-stop-2").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-detail-content").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("spot-3", openedSpots.last().id); assertEquals("spot-3", openedSpots.last().slug)
        ui.onNodeWithContentDescription("Kembali").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-itinerary-content").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("catalog-itinerary-content").performScrollToNode(hasTestTag("catalog-itinerary-copy"))
        ui.onNodeWithTag("catalog-itinerary-copy").assertIsDisplayed()
    }
    @Test fun failedDetailCanRetryWithoutFakePlacesOrAnUnauthorizedCopyAction() {
        result = CatalogResult.NetworkError; launch()
        ui.onNodeWithTag("catalog-itinerary-stop-stop-0").assertDoesNotExist()
        ui.onNodeWithTag("catalog-itinerary-copy").assertDoesNotExist()
        result = CatalogResult.Ready(plan.copy(allowClone = false))
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithTag("catalog-itinerary-content").performScrollToNode(hasTestTag("catalog-itinerary-stop-stop-0"))
        ui.onNodeWithText("01 · Tempat simulasi 1").assertIsDisplayed()
        ui.onNodeWithTag("catalog-itinerary-content").performScrollToNode(hasTestTag("reader-comments"))
        ui.onNodeWithTag("reader-comments").assertIsDisplayed()
        ui.onNodeWithTag("catalog-itinerary-copy").assertDoesNotExist()
        assertEquals(0, f.cloneCalls.get()); capture("retry-read-only")
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("audit")!!.resolve("curated-itinerary-$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
