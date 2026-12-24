package com.floopel.traveler

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.CatalogKind
import com.floopel.feature.traveler.testing.TravelerHomeSearchFixture
import kotlinx.coroutines.delay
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
    private fun launch() {
        f = TravelerHomeSearchFixture()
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
    private fun field() = ui.onNodeWithTag("home-search-input")
    private fun query(value: String) {
        field().performScrollTo().performTextReplacement(value); field().performImeAction()
        ui.waitUntil(5_000) { f.requests.lastOrNull()?.query == value.trim() }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-loading").fetchSemanticsNodes().isEmpty() }
    }
    private fun assertQuery(value: String) = field().performScrollTo().assert(
        SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value)))
    private fun back() { InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); ui.waitForIdle() }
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
        ui.onNode(hasTestTag("home-search-area") and hasText("Semua wilayah")).assertExists()
        capture("area-cleared")
        back()
        ui.onNodeWithTag("home-content").assertExists()
        val restored = ui.onNodeWithTag("home-content").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertEquals(homeScroll, restored, 0.01f)
        openSearch(); assertQuery("")
        ui.onNodeWithTag("home-search-type-ALL").assertIsSelected()
        ui.onNode(hasTestTag("home-search-area") and hasText("Semua wilayah")).assertExists()
        ui.onNodeWithTag("home-search-results").assertDoesNotExist()
    }
    @Test fun emptyAndErrorHaveDifferentStatesAndRetryKeepsKeyword() {
        launch(); openSearch(); f.empty = true; query("nomatch")
        ui.onNodeWithTag("home-search-empty").performScrollTo().assertExists(); capture("no-match")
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
        back(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.waitUntil(5_000) { f.marketplaceReads.get() > 0 }
        ui.onNodeWithTag("home-search-screen").assertDoesNotExist()
    }

    @Test fun classicHomeAndCatalogLaunchersShareSearchWithTheirOwnFilters() {
        launch()
        ui.onNodeWithTag("home-cover").assertExists()
        openSearch()
        ui.onNodeWithTag("home-search-type-ALL").assertIsSelected()
        query("museum")
        back()

        for (kind in listOf(CatalogKind.SPOT, CatalogKind.LOCATION, CatalogKind.COLLECTION)) {
            val rail = "home-rail-${kind.name}"
            ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag(rail))
            ui.onNode(hasText("Lihat semua") and hasAnyAncestor(hasTestTag(rail)), useUnmergedTree = true)
                .performClick()
            ui.onNodeWithTag(if (kind == CatalogKind.LOCATION) "location-search" else "catalog-search")
                .performClick()
            ui.onNodeWithTag("home-search-type-${kind.name}").assertIsSelected()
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
        ui.onNodeWithTag("home-search-type-LOCATION").assertIsSelected()
        query("museum")
        ui.onNodeWithTag("home-search-result-location-result").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Lokasi hasil museum").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("explorer-sheet").assertExists()
        ui.onNodeWithTag("home-search-screen").assertDoesNotExist()
    }

    @Test fun typingShowsLoadingAndClearDoesNotLeaveOldResultsOrStartMarketplace() {
        launch(); openSearch(); f.beforeSearch = { delay(1_500) }
        field().performTextReplacement("museum"); field().performImeAction()
        ui.onNodeWithTag("home-search-loading").assertExists(); capture("loading")
        ui.onNodeWithTag("home-search-clear-query").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-loading").fetchSemanticsNodes().isEmpty() }
        assertQuery(""); ui.onNodeWithTag("home-search-results").assertDoesNotExist()
        assertEquals(0, f.marketplaceReads.get())
    }
}
