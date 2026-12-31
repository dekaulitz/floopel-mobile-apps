package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class TravelerCatalogTransitionTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val calls = CopyOnWriteArrayList<Pair<String, FeedFilter>>()
    private val refreshed = CompletableDeferred<Unit>()
    private val release = CompletableDeferred<Unit>()
    private val browse = CompletableDeferred<Unit>()
    @Volatile private var hold = false
    @Volatile private var fail = false
    private var density = 1f

    private fun launch(width: Int = 320, scale: Float = 1f) {
        val r = f.runtime
        val account = object : TravelerAccountRepository by r.account {
            override suspend fun profile(): CatalogResult<PersonalProfile> {
                if (hold) { refreshed.complete(Unit); release.await() }
                return r.account.profile()
            }
        }
        val catalog = object : TravelerCatalog by r.catalog {
            override suspend fun spotCategories(locale: String) = CatalogResult.Ready(listOf(
                SpotCategory("heritage", "Warisan budaya"), SpotCategory("museum", "Museum")
            ))
            override suspend fun browse(kind: CatalogKind, locale: String, page: Int, storyType: StoryType?, locationId: String?, parentId: String?): CatalogResult<CatalogPage> {
                if (hold) browse.await()
                val rows = when (kind) {
                    CatalogKind.SPOT -> listOf(f.spot, f.spot.copy(id = "stop-2", title = "Spot dengan kategori",
                        category = "heritage", commentCount = 2))
                    else -> listOf(f.spot.copy(kind = kind, spotCount = 3))
                }
                return CatalogResult.Ready(CatalogPage(rows, 1, 1, rows.size))
            }
            override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int,
                oneDayOnly: Boolean, sortByTitle: Boolean) = CatalogResult.Ready(CatalogPage(emptyList(), 1, 0, 0))
        }
        val public = object : TravelerPublicRepository by r.publicContent {
            override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter): CatalogResult<PublicFeedPage> {
                calls += query to filter
                if (fail) return CatalogResult.NetworkError
                return CatalogResult.Ready(if (filter.duration == 2) PublicFeedPage(emptyList(), 0, 0)
                    else PublicFeedPage(listOf(f.publicPlan), 39, 2))
            }
        }
        val runtime = TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, r.trips, r.notifications,
            account, r.legal, r.registration, public, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        density = ui.activity.resources.displayMetrics.widthPixels.toFloat() / width
        ui.setContent {
            IndonesianTestContent {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        waitTag("home-content")
    }

    private fun waitTag(tag: String) = ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun waitText(text: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun back() = ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
    private fun capture(name: String) {
        ui.waitForIdle()
        val bitmap = if (name.startsWith("close-") || name == "filter-large") {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            android.os.SystemClock.sleep(300)
            requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        } else ui.onRoot().captureToImage().asAndroidBitmap()
        val folder = requireNotNull(ui.activity.getExternalFilesDir("catalog-transition"))
        folder.resolve("$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun measure(vararg tags: String) = tags.map { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }

    private fun profile(width: Int) {
        launch(width)
        ui.onNodeWithTag("navigation-profile").performClick()
        waitTag("profile-avatar")
        val buttons = arrayOf("profile-edit-action", "profile-public-action")
        val all = arrayOf("traveler-top-bar", "profile-avatar", "profile-passport", *buttons, "traveler-navigation")
        val initial = measure(*all)
        assertEquals(84f, measure("profile-passport").single().height / density, 1f)
        ui.onNodeWithTag("profile-passport").assert(hasText("100 XP", substring = true))
        measure(*buttons).forEach { assertEquals(48f, it.height / density, 1f) }
        capture("profile-$width")
        hold = true
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.waitUntil(5_000) { refreshed.isCompleted }
        try {
            assertEquals(initial, measure(*all))
            capture("profile-refresh-$width")
        } finally { release.complete(Unit) }
        ui.waitForIdle()
        assertEquals(initial, measure(*all))
        ui.onNodeWithTag(buttons.first()).performTouchInput { click(Offset(center.x, 2f)) }
        waitTag("profile-edit-username")
        back()
        waitTag(buttons.last())
        ui.onNodeWithTag(buttons.last()).performTouchInput { click(Offset(center.x, height - 2f)) }
        waitTag("public-profile-content")
    }

    @Test fun profile320() = profile(320)
    @Test fun profile400() = profile(400)

    private fun firstProfileLoad(width: Int) {
        hold = true
        launch(width)
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodesWithTag("profile-identity-loading", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val anchors = arrayOf("traveler-top-bar", "profile-passport", "profile-edit-action",
            "profile-public-action", "traveler-navigation")
        ui.mainClock.advanceTimeBy(400)
        val before = measure(*anchors)
        try {
            capture("profile-loading-$width")
            ui.mainClock.advanceTimeBy(800)
            assertEquals(before, measure(*anchors))
        } finally { release.complete(Unit) }
        waitTag("profile-avatar")
        assertEquals(before, measure(*anchors))
    }

    @Test fun firstProfileLoad320() = firstProfileLoad(320)
    @Test fun firstProfileLoad400() = firstProfileLoad(400)

    private fun browse(kind: String, target: String, width: Int) {
        launch(width)
        ui.onNodeWithTag("home-search-launcher").performClick()
        waitTag("search-browse-SPOT")
        val tags = listOf("SPOT", "LOCATION", "COLLECTION").map { "search-browse-$it" }
        val boxes = measure(*tags.toTypedArray())
        boxes.forEach { assertEquals(48f, it.height / density, 1f); assertEquals(boxes[0].width, it.width, 1f) }
        capture("browse-$width")
        hold = true
        ui.onNodeWithTag("search-browse-$kind").performTouchInput { click(Offset(center.x, height - 2f)) }
        waitTag(target)
        if (kind == "LOCATION") return
        ui.waitUntil(5000) { ui.onAllNodesWithTag("directory-loading-media", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        ui.mainClock.advanceTimeBy(400)
        val header = measure("traveler-top-bar", "catalog-search")
        val placeholders = ui.onAllNodesWithTag("directory-loading-media", useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        capture("loading-$kind")
        browse.complete(Unit)
        waitText(f.spot.title)
        assertEquals(header, measure("traveler-top-bar", "catalog-search"))
        if (kind == "SPOT") {
            listOf(f.spot.id, "stop-2").forEachIndexed { index, id ->
                val image = ui.onNodeWithTag("all-spot-image-${id}", useUnmergedTree = true).fetchSemanticsNode()
                val placeholder = placeholders[index]
                assertEquals(placeholder.size, image.boundsInRoot.size)
                assertEquals(placeholder.left, image.boundsInRoot.left, 0f)
                // The row with four text baselines can center its image on the next physical pixel.
                assertEquals(placeholder.top, image.boundsInRoot.top, if (index == 0) 0f else 1f)
            }
        }
        capture("loaded-$kind")
    }

    @Test fun browseSpot() = browse("SPOT", "all-spots", 400)
    @Test fun browseRegion() = browse("LOCATION", "location-browser", 320)
    @Test fun browseCollection() = browse("COLLECTION", "catalog-search", 320)

    @Test fun cancelPreservesFeedAndResetOnlyChangesTheDraft() {
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        waitTag("public-plan-action")
        val before = measure("community-filter", "traveler-navigation")
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan 39 itinerary")
        ui.onNodeWithText("2 hari").performScrollTo().performClick()
        waitText("Tampilkan 0 itinerary")
        ui.onNodeWithTag("feed-close").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        assertEquals(before, measure("community-filter", "traveler-navigation"))
        ui.onNodeWithTag("public-plan-action").assertExists()
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan 39 itinerary")
        ui.onNodeWithText("2 hari").performScrollTo().performClick()
        waitText("Tampilkan 0 itinerary")
        ui.onNodeWithTag("feed-confirm").performClick()
        waitTag("community-feed-status")
        assertEquals(2, calls.last().second.duration)
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan 0 itinerary")
        ui.onNodeWithTag("feed-draft-reset").performClick()
        waitText("Tampilkan 39 itinerary")
        ui.onNodeWithTag("feed-close").performClick()
        ui.onNodeWithTag("community-feed-status").assertExists()
        ui.onNodeWithTag("community-results").assertIsDisplayed()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithText("2 hari").assertIsDisplayed()
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan 0 itinerary")
        ui.onNodeWithTag("feed-confirm").performClick()
        waitTag("community-results-reset")
        ui.onNodeWithTag("community-results-reset").performClick()
        waitTag("public-plan-action")
        ui.onNodeWithTag("community-results").assertDoesNotExist()
        ui.onNodeWithTag("traveler-navigation").assertExists()
        assertEquals(0, calls.last().second.duration)
    }

    @Test fun authorAndLargeTextDoNotLoseTheConfirmationOrMisrepresentErrors() {
        launch(320, 1.7f)
        ui.onNodeWithTag("navigation-community").performClick()
        waitTag("community-filter")
        ui.onNode(hasSetTextAction()).performTextInput("@penulis")
        ui.waitUntil(5000) { calls.lastOrNull()?.second?.author == "penulis" }
        assertEquals("", calls.last().first)
        fail = true
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Coba lagi")
        ui.onNodeWithText("Tampilkan 0 itinerary").assertDoesNotExist()
        fail = false
        ui.onNodeWithTag("feed-confirm").performClick()
        waitText("Tampilkan 39 itinerary")
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("catalog-search"))).assertIsNotFocused()
        val duration = ui.onNodeWithText("3+ hari")
        ui.waitForIdle()
        duration.performScrollTo()
        ui.waitUntil(5_000) { duration.isDisplayed() }
        duration.assertIsDisplayed()
        ui.onNodeWithTag("feed-confirm").assertIsDisplayed()
        capture("filter-large")
        duration.performClick().assertIsSelected()
        ui.waitUntil(5_000) { calls.lastOrNull()?.second?.duration == 3 }
        waitText("Tampilkan 39 itinerary")
        ui.onNodeWithTag("feed-confirm").assertIsDisplayed().assertIsEnabled()
    }

    @Test fun navigationDoesNotPaintAnExtraPressedBackground() {
        launch(400)
        ui.onNodeWithTag("navigation-profile").performClick()
        waitTag("profile-avatar")
        val target = ui.onNodeWithTag("navigation-community")
        fun press(node: SemanticsNodeInteraction, label: String) {
            ui.waitForIdle()
            capture("$label-idle")
            val before = node.captureToImage().asAndroidBitmap()
            node.performTouchInput { down(center) }
            ui.mainClock.advanceTimeBy(240)
            capture("$label-pressed")
            val pressed = node.captureToImage().asAndroidBitmap()
            node.performTouchInput { up() }
            assertTrue("Pressed background changed for $label", before.sameAs(pressed))
        }
        press(target, "nav")
        waitTag("community-filter")
        capture("nav-after")
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan 39 itinerary")
        press(ui.onNodeWithTag("feed-close"), "close")
        waitTag("community-filter")
        capture("close-after")
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithTag("profile-edit-action").performClick()
        waitTag("profile-edit-username")
        press(ui.onNodeWithContentDescription("Kembali"), "back")
        waitTag("profile-edit-action")
        capture("back-after")
        ui.onNodeWithTag("navigation-home").performClick()
        waitTag("home-search-launcher")
        ui.onNodeWithTag("home-search-launcher").performClick()
        waitTag("search-browse-SPOT")
        val searchBack = ui.onNodeWithContentDescription("Kembali")
        val bounds = searchBack.fetchSemanticsNode().boundsInRoot
        assertEquals(48f, bounds.width / density, 1f)
        assertEquals(48f, bounds.height / density, 1f)
        press(searchBack, "search-back")
        waitTag("home-search-launcher")
        capture("search-back-after")
    }
}
