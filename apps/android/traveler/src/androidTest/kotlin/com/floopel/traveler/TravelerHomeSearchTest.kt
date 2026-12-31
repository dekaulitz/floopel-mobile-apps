package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.CatalogEntry
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.CatalogSearchPage
import com.floopel.feature.traveler.domain.model.OpenTripSearchItem
import com.floopel.feature.traveler.domain.model.QuestSearchItem
import com.floopel.feature.traveler.testing.TravelerHomeSearchFixture
import com.floopel.feature.traveler.domain.repository.TravelerDirectory
import com.floopel.feature.traveler.domain.repository.TravelerHit
import com.floopel.feature.traveler.domain.repository.TravelerHits
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Read-only deterministic fixture: validates bindings/Back/layout, not live provider availability. */
@RunWith(AndroidJUnit4::class)
class TravelerHomeSearchTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var f: TravelerHomeSearchFixture
    private val originalLocale = Locale.getDefault()
    @After fun after() { Locale.setDefault(originalLocale) }
    private fun launch(directory: TravelerDirectory? = null) {
        f = TravelerHomeSearchFixture(directory)
        Locale.setDefault(Locale.forLanguageTag("id"))
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent { TravelerApp(f.runtime, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-search-launcher").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun scrollHomeToSearch() {
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-search-launcher"))
    }
    private fun openSearch() {
        scrollHomeToSearch()
        ui.onNodeWithTag("home-search-launcher").performClick()
        ui.onNodeWithTag("home-search-screen").assertExists()
    }
    @Test fun findsTravelerByUsernameWithoutPublications() {
        launch(TravelerDirectory { _, _ ->
            CatalogResult.Ready(TravelerHits(listOf(TravelerHit("ayu", "Ayu", null, 0),
                TravelerHit("ayulestari", "Ayu Lestari", null, 2)), null))
        })
        openSearch()
        field().performTextReplacement("@ayu")
        field().performImeAction()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("traveler-result").fetchSemanticsNodes().size == 2 }
        ui.onNodeWithText("0 Pengikut").assertIsDisplayed()
        ui.onNodeWithText("@ayulestari").assertIsDisplayed()
        assertTrue(f.requests.isEmpty())
        capture("traveler-results")
        ui.onAllNodesWithTag("traveler-result")[0].performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty() }
        back()
        assertQuery("@ayu")
    }
    @Test fun categorySheetSelectsOneTypeAndBackPreservesIt() {
        launch()
        openSearch()
        val submit = ui.onNodeWithTag("home-search-submit").assertIsNotEnabled()
        submit.assertHeightIsEqualTo(androidx.compose.ui.unit.Dp(40f))
        ui.onNodeWithTag("home-search-type-ALL").performClick()
        ui.onNodeWithTag("home-search-choice-ALL").assertIsSelected()
        ui.onNodeWithTag("home-search-choice-SPOT").performClick()
        ui.onNodeWithTag("home-search-choice-ALL").assertDoesNotExist()
        ui.onNodeWithTag("home-search-type-SPOT").performClick()
        ui.onNodeWithTag("home-search-choice-SPOT").assertIsSelected()
        back()
        ui.onNodeWithTag("home-search-choice-SPOT").assertDoesNotExist()
        ui.onNodeWithTag("home-search-type-SPOT").assertExists()
        assertTrue(f.requests.isEmpty())
    }

    @Test fun categorySheetRetainsAreaKeywordAndSelectionUntilCleared() {
        launch(); openSearch()
        ui.onNodeWithTag("home-search-category").assertDoesNotExist()
        ui.onNodeWithTag("home-search-area").performClick()
        val area = "home-search-area-result-${f.area.id}"
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(area).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(area).performClick()
        ui.onNodeWithTag("home-search-type-ALL").performClick()
        ui.onNodeWithTag("home-search-choice-SPOT").performClick()
        fun picker() {
            ui.onNodeWithTag("home-search-category").performScrollTo().performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithTag("home-search-category-input").fetchSemanticsNodes().isNotEmpty() }
        }
        picker()
        ui.onNodeWithTag("home-search-category-all").assertIsSelected()
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("home-search-category-input"))).performTextReplacement("wari")
        ui.onNodeWithTag("home-search-category-museum").assertDoesNotExist()
        ui.onNodeWithTag("home-search-category-heritage").performClick()
        picker()
        ui.onNodeWithTag("home-search-category-heritage").assertIsSelected().assertIsDisplayed()
        back()
        ui.waitUntil(5_000) {
            ui.onAllNodesWithTag("home-search-category-sheet").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithTag("home-search-category-sheet").assertDoesNotExist()
        ui.onNodeWithTag("home-search-submit").performScrollTo().assertIsEnabled().assertTextEquals("Tampilkan Spot")
        field().performTextReplacement("Br")
        ui.onNodeWithTag("home-search-submit").assertIsNotEnabled()
        query("Braga")
        assertEquals("heritage", f.requests.last().category); assertEquals(f.area.id, f.requests.last().area)
        ui.onNodeWithTag("home-search-category").assertTextContains("Warisan")
        ui.onNodeWithTag("home-search-result-action").performScrollTo().performClick()
        assertQuery("Braga")
        ui.onNodeWithTag("home-search-category").assertTextContains("Warisan")
        ui.onNodeWithTag("home-search-submit").performScrollTo().performClick()
        ui.onNodeWithTag("home-search-screen").performScrollToNode(hasTestTag("search-edit"))
        ui.onNodeWithTag("search-edit").performClick()
        ui.onNodeWithTag("home-search-submit").assertIsDisplayed()
        ui.onNodeWithTag("home-search-submit").performClick()
        ui.onNodeWithTag("home-search-clear-category").performScrollTo().performClick()
        ui.waitUntil(5000) { f.requests.last().category == null }
        assertQuery("Braga"); assertEquals(f.area.id, f.requests.last().area)
        ui.onNodeWithTag("home-search-type-LOCATION").performClick()
        ui.onNodeWithTag("home-search-category").assertDoesNotExist()
    }

    @Test fun categoryWithoutKeywordHasEmptyStateAndResetNeverSubmitsAnEmptySearch() {
        launch(); openSearch(); f.empty = true
        ui.onNodeWithTag("home-search-type-ALL").performClick()
        ui.onNodeWithTag("home-search-choice-SPOT").performClick()
        ui.onNodeWithTag("home-search-category").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("home-search-category-museum").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("home-search-category-museum").performScrollTo().performClick()
        ui.onNodeWithTag("home-search-submit").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("home-search-empty").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("search-edit").performScrollTo().performClick()
        ui.onNodeWithTag("home-search-category").assertTextContains("Museum")
        ui.onNodeWithTag("home-search-submit").performClick()
        ui.onNodeWithTag("home-search-clear-category").performScrollTo().performClick()
        ui.onNodeWithTag("home-search-type-SPOT").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("home-search-submit").assertIsNotEnabled()
        assertEquals("museum", f.requests.single().category)
        assertEquals(1, f.requests.single().page)
    }

    private fun field() = ui.onNodeWithTag("home-search-input")
    private fun query(value: String) {
        field().performScrollTo().performTextReplacement(value); field().performImeAction()
        ui.waitUntil(5_000) { f.requests.lastOrNull()?.query == value.trim() }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-loading").fetchSemanticsNodes().isEmpty() }
    }
    private fun assertQuery(value: String) = field().performScrollTo().assert(
        SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value)))
    private fun back() {
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("home-search-audit"))
        directory.mkdirs()
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        directory.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun fourTypesUseSameQueryAndAreaAndNativeBackPreservesSearchAndHomeScroll() {
        launch()
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        scrollHomeToSearch()
        val homeScroll = ui.onNodeWithTag("home-content").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        openSearch()
        ui.onNodeWithTag("traveler-top-bar").assertIsDisplayed()
        capture("initial")
        ui.onNodeWithText("Open Trip").assertDoesNotExist()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithTag("home-search-area").performClick()
        ui.onNodeWithTag("home-search-area-picker").assertExists()
        back()
        ui.onNodeWithTag("home-search-area-picker").assertDoesNotExist()
        ui.onNodeWithTag("home-search-screen").assertExists()
        ui.onNodeWithTag("home-search-area").performClick()
        val areaResultTag = "home-search-area-result-${f.area.id}"
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(areaResultTag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(areaResultTag).performClick()
        query("museum")
        ui.onNodeWithTag("home-search-results").assertTextContains("DI MAGELANG", substring = true)
        ui.onNodeWithTag("home-search-area").assertDoesNotExist()
        ui.onNodeWithTag("home-search-result-action").performClick()
        assertQuery("museum")
        ui.onNodeWithTag("home-search-area").assertTextContains("Magelang")
        ui.onNodeWithTag("home-search-submit").performClick()
        for ((type,kind) in listOf("LOCATION" to CatalogKind.LOCATION, "COLLECTION" to CatalogKind.COLLECTION, "SPOT" to CatalogKind.SPOT)) {
            ui.onNodeWithTag("home-search-type-$type").performScrollTo().performClick()
            ui.waitUntil(5_000) { f.requests.last().kind == kind }
            assertEquals("museum", f.requests.last().query); assertEquals(f.area.id, f.requests.last().area)
        }
        assertEquals(0, f.marketplaceReads.get())
        capture("scoped-spot")
        ui.onNodeWithTag("home-search-result-${f.base.spot.id}").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty() }
        ui.waitUntil(5_000) { f.marketplaceReads.get() > 0 }
        ui.waitForIdle()
        val detailReads = f.marketplaceReads.get()
        back(); if (ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty()) back()
        assertQuery("museum")
        ui.onNodeWithTag("home-search-type-SPOT").assertIsSelected()
        ui.onNode(hasTestTag("home-search-area") and hasText("Magelang")).assertExists()
        assertEquals(detailReads, f.marketplaceReads.get())
        ui.onNodeWithTag("home-search-clear-area").performClick()
        ui.waitUntil(5_000) { f.requests.last().area == null }
        ui.onNodeWithTag("home-search-area").assertDoesNotExist()
        back()
        assertQuery("museum")
        ui.onNode(hasTestTag("home-search-area") and hasText("Semua wilayah")).assertExists()
        capture("area-cleared")
        back()
        ui.onNodeWithTag("home-content").assertExists()
        val restored = ui.onNodeWithTag("home-content").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertEquals(homeScroll, restored, 0.01f)
        openSearch(); assertQuery("")
        ui.onNodeWithTag("home-search-type-ALL").assertHasClickAction()
        ui.onNode(hasTestTag("home-search-area") and hasText("Semua wilayah")).assertExists()
        ui.onNodeWithTag("home-search-results").assertDoesNotExist()
    }
    @Test fun emptyAndErrorHaveDifferentStatesAndRetryKeepsKeyword() {
        launch(); openSearch(); f.empty = true; query("nomatch")
        ui.onNodeWithTag("home-search-empty").assertIsDisplayed(); capture("no-match")
        ui.onNodeWithTag("search-edit").performClick()
        assertQuery("nomatch")
        f.fails = true; query("failure")
        ui.onNodeWithTag("home-search-empty").assertDoesNotExist()
        ui.onNodeWithText("Coba lagi").performScrollTo().assertExists(); capture("error")
        f.empty = false; f.fails = false; ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-results").fetchSemanticsNodes().isNotEmpty() }
        assertQuery("failure"); assertEquals(0, f.marketplaceReads.get())
    }
    @Test fun marketplaceTabRemainsAnIndependentFlow() {
        launch(); openSearch(); query("museum")
        assertEquals(0, f.marketplaceReads.get())
        back(); back(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.waitUntil(5_000) { f.marketplaceReads.get() > 0 }
        ui.onNodeWithTag("home-search-screen").assertDoesNotExist()
    }

    @Test fun directoryCategoryCarriesIntoSearchAndClearingItRestoresGlobalResults() {
        launch()
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-shortcuts"))
        ui.onNode(hasText("Spot") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-category-heritage").fetchSemanticsNodes().isNotEmpty() }
        val all = ui.onNodeWithTag("spot-category-all")
        all.assertIsSelected()
        val category = ui.onNodeWithTag("spot-category-heritage")
        category.assertHeightIsAtLeast(48.dp).performClick()
        ui.waitUntil(5_000) { f.requests.any { it.category == "heritage" && it.page == 2 } }
        category.assertIsSelected()
        ui.onNodeWithTag("all-spot-row-spot-2").assertExists()
        ui.onNodeWithTag("catalog-search").performClick()
        ui.onNodeWithTag("home-search-type-SPOT").assertExists()
        query("taman")
        assertEquals("heritage", f.requests.last().category)
        back(); back()
        category.assertIsSelected()
        f.empty = true
        ui.onNodeWithTag("spot-category-museum").performClick()
        ui.waitUntil(5_000) { f.requests.lastOrNull()?.category == "museum" }
        assertEquals(1, f.requests.last().page)
        ui.onNodeWithText("0 Spot").assertExists()
        all.performClick()
        all.assertIsSelected()
        ui.onNodeWithText("0 Spot").assertDoesNotExist()
    }

    @Test fun journalHomeAndCatalogLaunchersShareSearchWithTheirOwnFilters() {
        launch()
        ui.onNodeWithTag("home-cover").assertExists()
        openSearch()
        ui.onNodeWithTag("home-search-type-ALL").assertHasClickAction()
        query("museum")
        back(); back()

        for (kind in listOf(CatalogKind.SPOT, CatalogKind.LOCATION, CatalogKind.COLLECTION)) {
            val label = when (kind) {
                CatalogKind.SPOT -> "Spot"
                CatalogKind.LOCATION -> "Lokasi"
                else -> null
            }
            if (label != null) {
                ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-shortcuts"))
                ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("home-shortcuts"))).performClick()
            } else {
                ui.onNodeWithTag("home-content").performScrollToKey("collections")
                ui.onNode(hasText("Lihat semua") and hasAnyAncestor(hasTestTag("home-rail-COLLECTION"))).performClick()
            }
            ui.onNodeWithTag(if (kind == CatalogKind.LOCATION) "location-search" else "catalog-search")
                .performClick()
            ui.onNodeWithTag("home-search-type-${kind.name}").assertHasClickAction()
            assertQuery("")
            back()
            back()
        }

        openSearch()
        assertQuery("")
    }

    @Test fun explorerLocationResultReturnsToTheMap() {
        launch()
        ui.onNodeWithTag("navigation-explorer").performClick()
        ui.onNodeWithTag("explorer-search").performClick()
        ui.onNodeWithTag("home-search-type-LOCATION").assertHasClickAction()
        query("museum")
        ui.onNodeWithTag("home-search-result-location-result").performScrollTo().performClick()
        ui.waitUntil(5_000) {
            ui.onAllNodes(hasTestTag("explorer-search") and hasText("Cari di Lokasi hasil museum")).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("explorer-sheet").assertExists()
        ui.onNodeWithTag("home-search-screen").assertDoesNotExist()
    }

    @Test fun infiniteSearchKeepsEarlierHitsThroughRetryAndBackReturnsToQuery() {
        launch()
        openSearch()
        val pending = CompletableDeferred<Unit>()
        val first = listOf(f.base.spot.copy(title = "Museum kota"), f.area,
            CatalogEntry("collection", "museum", "Museum", null, CatalogKind.COLLECTION, null),
            QuestSearchItem("quest", "keliling", "Keliling"), OpenTripSearchItem(f.base.openTrip.id, "Jalan pagi"))
        f.pagedSearch = { cursor ->
            when {
                cursor == null -> CatalogResult.Ready(CatalogSearchPage(first, "mixed-2", 7))
                f.requests.count { it.cursor == "mixed-2" } == 1 -> {
                    pending.await()
                    CatalogResult.NetworkError
                }
                else -> CatalogResult.Ready(CatalogSearchPage(listOf(
                    f.base.spot.copy(id = "second", title = "Museum seni"),
                    CatalogEntry("story", "sejarah", "Sejarah", null, CatalogKind.STORY, null)), null, 7))
            }
        }
        fun show(label: String) {
            ui.onNodeWithTag("home-search-screen").performScrollToNode(hasText(label))
            ui.onNodeWithText(label).assertIsDisplayed()
        }
        fun click(tag: String) {
            ui.onNodeWithTag("home-search-screen").performScrollToNode(hasTestTag(tag))
            ui.onNodeWithTag(tag).performClick()
        }
        query("museum")
        show("Open Trip · Jalan pagi")
        ui.onNodeWithTag("home-search-more").assertDoesNotExist()
        ui.onNodeWithText("Halaman", substring = true).assertDoesNotExist()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-loading-more").fetchSemanticsNodes().isNotEmpty() }
        capture("catalog-append")
        ui.onNodeWithTag("home-search-loading-more").assertIsDisplayed()
        ui.onNodeWithText("Open Trip · Jalan pagi").assertIsDisplayed()
        ui.onNodeWithTag("action-progress", useUnmergedTree = true).assertDoesNotExist()
        pending.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-page-failure").fetchSemanticsNodes().isNotEmpty() }
        show("Quest · Keliling")
        click("search-retry")
        ui.waitUntil(5_000) { f.requests.size == 3 && ui.onAllNodesWithTag("home-search-loading-more").fetchSemanticsNodes().isEmpty() }
        show("Spot · Museum seni")
        show("Artikel · Sejarah")
        ui.onNodeWithTag("home-search-more").assertDoesNotExist()
        ui.onNodeWithContentDescription("Kembali").performClick()
        assertQuery("museum")
        assertEquals(listOf(null, "mixed-2", "mixed-2"), f.requests.map { it.cursor })
    }

    @Test fun mixedListOnlyRequestsAnotherCursorWhenItsTailBecomesVisible() {
        launch()
        openSearch()
        f.pagedSearch = { cursor ->
            val start = when (cursor) {
                null -> 1
                "second" -> 21
                "third" -> 41
                else -> error("Unexpected continuation")
            }
            val rows = (start until start + 20).map {
                f.base.spot.copy(id = "item-$it", title = "Pantai $it")
            }
            val next = when (cursor) { null -> "second"; "second" -> "third"; else -> null }
            CatalogResult.Ready(CatalogSearchPage(rows, next))
        }
        query("pantai")
        val screen = ui.onNodeWithTag("home-search-screen")
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("search-hit-SPOT:item-1").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        assertEquals(1, f.requests.size)
        screen.performScrollToIndex(20)
        ui.waitUntil(5_000) { f.requests.size >= 2 }
        ui.waitForIdle()
        assertEquals(listOf(null, "second"), f.requests.map { it.cursor })
        screen.performScrollToIndex(40)
        ui.waitUntil(5_000) { f.requests.size >= 3 }
        screen.performScrollToNode(hasTestTag("home-search-ended"))
        assertEquals(listOf(null, "second", "third"), f.requests.map { it.cursor })
        ui.onNodeWithTag("search-hit-SPOT:item-60").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty() }
        back()
        ui.onNodeWithTag("search-hit-SPOT:item-60").assertIsDisplayed()
        assertEquals(3, f.requests.size)
    }

    @Test fun travelerListAppendsOnScrollAndKeepsPositionAfterOpeningProfile() {
        val pending = CompletableDeferred<Unit>()
        val requests = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val people = (1..20).map { TravelerHit("ayu$it", "Ayu $it", null, 0) }
        launch(TravelerDirectory { _, cursor ->
            requests += cursor
            if (cursor == null) CatalogResult.Ready(TravelerHits(people, "directory-2"))
            else {
                pending.await()
                CatalogResult.Ready(TravelerHits(listOf(people.last(), TravelerHit("ayu21", "Ayu 21", null, 0)), null))
            }
        })
        openSearch()
        field().performTextReplacement("@ayu")
        field().performImeAction()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("traveler-result").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, requests.size)
        val screen = ui.onNodeWithTag("home-search-screen")
        screen.performScrollToNode(hasText("@ayu20"))
        screen.performScrollToNode(hasTestTag("list-continuation"))
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("traveler-loading").fetchSemanticsNodes().isNotEmpty() }
        screen.performScrollToNode(hasTestTag("traveler-loading"))
        capture("directory-append")
        pending.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("traveler-loading").fetchSemanticsNodes().isEmpty() }
        screen.performScrollToNode(hasText("@ayu21"))
        ui.onNodeWithText("@ayu21").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty() }
        back()
        ui.onNodeWithText("@ayu21").assertIsDisplayed()
        assertEquals(listOf(null, "directory-2"), requests.toList())
    }

    @Test fun typingShowsLoadingAndClearDoesNotLeaveOldResultsOrStartMarketplace() {
        launch(); openSearch()
        val pending = CompletableDeferred<Unit>()
        f.beforeSearch = { pending.await() }
        field().performTextReplacement("museum"); field().performImeAction()
        ui.onNodeWithTag("home-search-loading").assertIsDisplayed()
        ui.onNodeWithTag("action-progress", useUnmergedTree = true).assertDoesNotExist()
        capture("loading")
        ui.onNodeWithTag("home-search-clear-query").performClick()
        pending.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-loading").fetchSemanticsNodes().isEmpty() }
        assertQuery(""); ui.onNodeWithTag("home-search-results").assertDoesNotExist()
        assertEquals(0, f.marketplaceReads.get())
    }
}
