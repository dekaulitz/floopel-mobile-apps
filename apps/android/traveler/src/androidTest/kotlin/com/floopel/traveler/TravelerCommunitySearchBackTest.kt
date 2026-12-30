package com.floopel.traveler

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.testing.TravelerCommunitySearchFixture
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** Exercises real search/navigation bindings with isolated read-only repositories. */
@RunWith(AndroidJUnit4::class)
class TravelerCommunitySearchBackTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerCommunitySearchFixture()
    private val originalLocale = Locale.getDefault()
    @After fun after() { Locale.setDefault(originalLocale) }
    private fun launch() {
        Locale.setDefault(Locale.forLanguageTag("id"))
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).run {
                isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true
            }
        }
        ui.setContent { TravelerApp(f.runtime, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Quest").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun field() = ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("catalog-search")), useUnmergedTree = true)
    private fun assertQuery(value: String) = field()
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value)))

    private fun marketField() {
        ui.onNodeWithTag("market-agenda").performScrollToNode(hasTestTag("market-filter"))
        ui.onNodeWithTag("market-filter").performClick()
        ui.onNodeWithTag("discovery-location-filter").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun closePicker() {
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isEmpty() }
    }

    private fun assertTripQuery(value: String) {
        marketField()
        assertQuery(value)
        closePicker()
        ui.onNodeWithTag("market-filter-back").performClick()
    }

    private fun query(value: String, public: Boolean = false) {
        val previous = if (public) f.publicQueries.size else f.tripQueries.size
        if (!public) marketField()
        field().performTextReplacement(value)
        if (!public) {
            closePicker()
            assertEquals("Editing the draft must not reload the agenda", previous, f.tripQueries.size)
            ui.onNodeWithTag("market-apply").performScrollTo().performClick()
        }
        ui.waitUntil(5_000) {
            if (public) f.publicQueries.size > previous && f.publicQueries.last().query == value
            else f.tripQueries.size > previous && f.tripQueries.last().query == value
        }
        ui.waitForIdle()
    }

    private fun global() {
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("market-agenda").assertExists()
    }

    private fun community() {
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onNodeWithTag("community-heading").assertExists()
        ui.onNodeWithText("Itinerary publik").performClick()
        assertQuery("")
    }

    private fun readerAndBack(public: Boolean = false, viaDispatcher: Boolean = false) {
        val tag = if (public) "public-plan-action" else "trip-catalog-action"
        ui.onNodeWithTag(tag).performScrollTo().performClick()
        val title = if (public) f.base.publicSnapshot.title else f.base.openTrip.name
        ui.waitUntil(5_000) {
            ui.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() &&
                (!public || ui.onAllNodesWithTag("public-itinerary-author").fetchSemanticsNodes().isNotEmpty())
        }
        ui.waitForIdle()
        // The system IME closes asynchronously, outside Compose's idle clock.
        run {
            // Ignore the first pre-layout frame, before Android has delivered the pending IME insets.
            var hiddenSince = 0L
            ui.waitUntil(8_000) {
                val hidden = ui.runOnUiThread {
                    val view = ui.activity.window.decorView
                    val insets = ViewCompat.getRootWindowInsets(view)
                    view.hasWindowFocus() && insets?.isVisible(WindowInsetsCompat.Type.ime()) == false
                }
                val now = android.os.SystemClock.uptimeMillis()
                if (!hidden) hiddenSince = 0L else if (hiddenSince == 0L) hiddenSince = now
                hidden && now - hiddenSince >= 500L
            }
            capture(if (public) "community-reader-before-back" else "open-trip-reader-before-back")
        }
        if (viaDispatcher) ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        else {
            // Dispatch one device Back through Android's input service, outside the test Activity.
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent KEYCODE_BACK"))
                .use { it.readBytes() }
        }
        val anchor = if (public) "community-feed" else "market-agenda"
        try {
            ui.waitUntil(8_000) { ui.onAllNodesWithTag(anchor).fetchSemanticsNodes().isNotEmpty() }
        } catch (timeout: ComposeTimeoutException) {
            capture(if (public) "community-reader-back-timeout" else "open-trip-back-timeout")
            throw timeout
        }
        if (public) {
            // The feed keeps its scroll position. The search input is inside the lazy header.
            ui.onNodeWithTag(anchor).performScrollToIndex(0)
            field().assertExists()
        }
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("community-search-audit"))
        directory.mkdirs()
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        directory.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun globalOpenTripReaderBackRetainsFieldRequestAndResults() {
        launch(); global(); query("bromo"); readerAndBack(); assertTripQuery("bromo")
        assertEquals("bromo", f.tripQueries.last().query); assertNull(f.tripQueries.last().locationId)
        ui.onNodeWithText("Trip hasil bromo").assertExists(); capture("global-open-trip-back")
    }
    @Test fun locationOpenTripReaderBackRetainsQueryAndLocation() = checkLocationReaderBack(false)
    @Test fun locationOpenTripReaderDispatcherRetainsQueryAndLocation() = checkLocationReaderBack(true)

    private fun checkLocationReaderBack(viaDispatcher: Boolean) {
        launch(); ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        ui.onNodeWithTag("home-location-${f.location.id}").performClick()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trips-heading"))
        ui.onNodeWithTag("location-trips-heading").performClick()
        try {
            ui.waitUntil(5_000) { f.tripQueries.any { it.locationId == f.location.id && it.limit == 20 } }
        } catch (failure: ComposeTimeoutException) {
            throw AssertionError("Fixture queries: ${f.tripQueries}; " +
                ui.onRoot(useUnmergedTree = true).printToString().take(10_000), failure)
        }
        query("bromo"); readerAndBack(viaDispatcher = viaDispatcher); assertTripQuery("bromo")
        assertEquals(f.location.id, f.tripQueries.last().locationId); assertEquals("bromo", f.tripQueries.last().query)
        capture("location-open-trip-back")
    }
    @Test fun leavingCommunityForOpenTripUsesAnIndependentQuery() {
        launch(); community(); query("temple", public = true)
        global(); assertTripQuery("")
        query("bromo"); readerAndBack(); assertTripQuery("bromo")
        ui.onNodeWithTag("trip-catalog-action").assertExists()
        assertEquals("bromo", f.tripQueries.last().query); assertNull(f.tripQueries.last().locationId)
        assertEquals("temple", f.publicQueries.last().query)
        capture("community-open-trip-back")
    }
    @Test fun communityPublicPlanReaderBackRetainsItsTabQueryAndResults() {
        launch(); community(); query("bromo", public = true); readerAndBack(public = true); assertQuery("bromo")
        ui.onNodeWithTag("public-plan-action").assertExists()
        assertEquals(TravelerCommunitySearchFixture.PublicQuery("bromo", null, 1), f.publicQueries.last())
        capture("community-public-plan-back")
    }
    @Test fun explicitTabResetAndClearDoNotBorrowOrResurrectOtherOriginQueries() {
        launch(); global(); query("global"); readerAndBack(); community(); query("public", public = true)
        ui.onNodeWithText("Kurasi Floopel").performScrollTo().performClick()
        assertQuery("")
        field().performTextReplacement("community")
        assertQuery("community")
        ui.onNodeWithText("Itinerary publik").performScrollTo().performClick(); assertQuery("")
        query("public-new", public = true); query("", public = true); readerAndBack(public = true); assertQuery("")
        global(); readerAndBack(); assertTripQuery(""); assertEquals("", f.tripQueries.last().query)
        capture("explicit-clear-and-reset")
    }
    private fun failureAndRetry(public: Boolean) {
        launch(); if (public) community() else global(); query("bromo", public)
        f.tripSearchFails = true; f.publicSearchFails = true; readerAndBack(public)
        if (public) assertQuery("bromo") else assertTripQuery("bromo")
        ui.onNodeWithText("Coba lagi").performScrollTo().assertExists(); capture(if (public) "public-plan-back-error" else "open-trip-back-error")
        f.tripSearchFails = false; f.publicSearchFails = false; ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText(if (public) "Rencana hasil bromo" else "Trip hasil bromo").fetchSemanticsNodes().isNotEmpty() }
        if (public) assertQuery("bromo") else assertTripQuery("bromo")
        assertEquals("bromo", if (public) f.publicQueries.last().query else f.tripQueries.last().query)
        assertEquals(0, f.navigation.unexpectedWrites.get())
    }
    @Test fun failedTripReadAndRetryKeepTheBoundQuery() = failureAndRetry(false)
    @Test fun failedPublicReadAndRetryKeepTheBoundQuery() = failureAndRetry(true)
    @Test fun actorGenerationResetClearsSearchBeforeAnotherReaderVisit() {
        launch(); global(); query("private-search-term"); readerAndBack()
        ui.runOnIdle { f.base.identityState.value = f.base.identityState.value.copy(generation = 2) }
        ui.waitForIdle()
        global(); readerAndBack(); assertTripQuery(""); assertEquals("", f.tripQueries.last().query)
        capture("actor-reset")
    }
}
