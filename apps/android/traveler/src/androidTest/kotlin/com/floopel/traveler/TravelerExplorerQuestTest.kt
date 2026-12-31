package com.floopel.traveler

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerMapStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerLocationFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerExplorerQuestTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fixture = TravelerLocationFixture()
    private val quests = listOf(
        LocationQuest("first", "taman-sari", "Mengenal Taman Sari", 100),
        LocationQuest("second", "quest-simulasi", "Sandi di balik diorama", 0),
        LocationQuest("third", "ketiga", "Jelajah kota", 50),
    )

    @Test fun pendingAreaReadReservesSpotCardsWithoutCoveringTheMapWithProgress() {
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fixture.beforeAreaSpots = { release.await() }
        try {
            launch(400, 2) {
                waitTag("explorer-spots-loading")
                ui.onNodeWithTag("explorer-spots-loading").assertIsDisplayed()
                ui.onNodeWithTag("explorer-spot-spot-0").assertDoesNotExist()
                ui.onNodeWithTag("action-progress").assertDoesNotExist()
                ui.onNodeWithTag("action-spinner").assertDoesNotExist()
                capture("spots-loading")
                release.complete(Unit)
            }
            ui.onNodeWithTag("explorer-spots-loading").assertDoesNotExist()
        } finally {
            release.complete(Unit)
        }
    }

    private fun launch(width: Int, count: Int, spotCount: Int = 2, onOpened: () -> Unit = {}) {
        val dir = requireNotNull(ui.activity.getExternalFilesDir("profile-audit"))
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        fixture.areaQuests = quests.take(count)
        fixture.areaSpots = listOf("Taman Sari", "Benteng Vredeburg").take(spotCount).mapIndexed { i, name ->
            fixture.spot.copy(id = "spot-$i", title = name, category = if (i == 0) "Warisan budaya" else "Museum",
                aiReference = fixture.spot.aiReference.takeIf { i == 1 }, locationName = if (i == 0) "Kraton" else "Malioboro",
                coverUrl = if (images) Uri.fromFile(dir.resolve("spot-$i.png")).toString() else null)
        }
        ui.setContent {
            IndonesianTestContent {
                Box(Modifier.widthIn(max = width.dp)) {
                    TravelerApp(fixture.runtime, {}, language = "id", mapRenderer = { _, modifier, events ->
                        Box(modifier)
                        LaunchedEffect(Unit) { events.status(TravelerMapStatus.READY) }
                    }, backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        waitTag("navigation-explorer")
        ui.onNodeWithTag("navigation-explorer").performClick()
        onOpened()
        waitTag("explorer-spot-spot-0")
        ui.waitUntil(5_000) { fixture.reads.contains("untaken:${fixture.magelang.id}:1") }
        if (count > 0) waitTag("explorer-quest-first")
    }

    private fun prepareAreaRows() {
        val dir = ui.activity.getExternalFilesDir("profile-audit")!!
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        val area = LocationReference(fixture.magelang.id, "Kota Yogyakarta", "yogyakarta", "city")
        fixture.areaDetail = fixture.magelang.copy(title = area.name)
        fixture.areaArticles = listOf("Pantulan menara air", "Pagi di jantung Jogja", "Bacaan lainnya").mapIndexed { index, title ->
            fixture.article.copy(id = "read-$index", slug = "cerita-$index", title = title, locations = listOf(area),
                coverUrl = if (images) Uri.fromFile(dir.resolve(if (index == 0) "spot-0.png" else "cover.jpg")).toString() else null,
                story = fixture.article.story?.copy(readingMinutes = index + 1))
        }
        fixture.visibleTrips = listOf("Jalan pagi di Jogja", "Minggu ke museum", "Perjalanan lainnya").mapIndexed { index, title ->
            fixture.base.openTrip.copy(id = "tour-$index", name = title, startsOn = "2027-01-${16 + index}", endsOn = "2027-01-${16 + index}",
                participantCount = if (index == 0) 2 else 0, remainingParticipants = if (index == 0) 3 else 5, locations = listOf(area),
                routePreview = when (index) {
                    0 -> OpenTripRoutePreview(listOf("Taman Sari", "Benteng Vredeburg"), "08:00")
                    1 -> OpenTripRoutePreview(listOf("Benteng Vredeburg", "Titik Nol"), "09:00")
                    else -> null
                })
        }
    }

    private fun waitTag(tag: String) {
        ui.waitUntil(6_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("audit")!!.resolve("explorer-quests-$name.png")
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun twoSheetSizesAt400() = checkCarousel(400)
    @Test fun twoSheetSizesAt320() = checkCarousel(320)

    private fun checkCarousel(width: Int) {
        prepareAreaRows()
        launch(width, 3)
        val rail = ui.onNodeWithTag("explorer-quests")
        fun bounds(id: String) = ui.onNodeWithTag("explorer-quest-$id").getUnclippedBoundsInRoot()
        val first = bounds("first")
        assertEquals(20f, first.left.value, 1f)
        assertEquals(width - 80f, first.right.value - first.left.value, 1f)
        assertEquals(78f, first.bottom.value - first.top.value, 1f)
        assertEquals(12f, bounds("second").left.value - first.right.value, 1f)
        assertEquals(48f, width - bounds("second").left.value, 1f)
        assertTrue(first.top > ui.onNodeWithTag("explorer-spot-spot-0").getUnclippedBoundsInRoot().bottom)
        val viewport = ui.onNodeWithTag("explorer-content").getUnclippedBoundsInRoot()
        assertTrue(first.bottom <= viewport.bottom)
        assertTrue(viewport.bottom - first.bottom < 32.dp)
        ui.onNodeWithTag("explorer-quest-first").assert(hasText("+100 XP", substring = true))
        val spot = ui.onNodeWithTag("explorer-spot-spot-0")
        val photo = ui.onNodeWithTag("explorer-photo-spot-0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(if (width == 400) 245f else 190f, (photo.right - photo.left).value, 1f)
        assertEquals((photo.right - photo.left).value / 2.2f, (photo.bottom - photo.top).value, 1f)
        val next = ui.onNodeWithTag("explorer-spot-spot-1")
        assertEquals(12f, next.getUnclippedBoundsInRoot().left.value - spot.getUnclippedBoundsInRoot().right.value, 1f)
        assertTrue(next.getUnclippedBoundsInRoot().left.value < width)
        assertFalse(fixture.reads.any { it.startsWith("route:") })
        capture("$width-half")
        ui.onNodeWithTag("explorer-spots").performTouchInput { swipeLeft() }
        ui.waitForIdle()
        assertEquals(width - 20f, next.getUnclippedBoundsInRoot().right.value, 1f)
        val top = ui.onNodeWithTag("explorer-sheet").getUnclippedBoundsInRoot().top
        rail.performTouchInput { swipeLeft() }
        ui.waitForIdle()
        assertEquals(20f, bounds("second").left.value, 1f)
        assertEquals(top, ui.onNodeWithTag("explorer-sheet").getUnclippedBoundsInRoot().top)
        ui.onNodeWithTag("explorer-quest-second").assert(!hasText("XP", substring = true))
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        ui.waitForIdle()
        assertTrue(ui.onNodeWithTag("explorer-sheet").getUnclippedBoundsInRoot().top < top)
        assertEquals(20f, bounds("second").left.value, 1f)
        ui.onNodeWithTag("explorer-quest-second").performClick()
        waitTag("quest-detail")
        assertTrue(fixture.reads.contains("quest:quest-simulasi"))
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("explorer-quest-second")
        assertEquals(20f, bounds("second").left.value, 1f)
        rail.performTouchInput { swipeRight() }
        ui.waitForIdle()
        assertEquals(20f, bounds("first").left.value, 1f)
        val shortcut = ui.onNodeWithTag("explorer-target-CATALOG-STORY").getUnclippedBoundsInRoot()
        assertTrue(shortcut.right <= ui.onNodeWithTag("explorer-search").getUnclippedBoundsInRoot().left)
        for (target in listOf("CATALOG-SPOT", "QUESTS-", "OPEN_TRIPS-", "CATALOG-STORY")) {
            val pill = hasTestTag("explorer-target-$target")
            val hit = ui.onNode(pill).assertHasClickAction().assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
            val text = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)
            val label = ui.onNode(hasAnyAncestor(pill) and text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(hit.center.y, label.center.y, 1f)
            assertEquals(hit.center.x, label.center.x, 1f)
        }
        assertEquals(width - 20f, next.getUnclippedBoundsInRoot().right.value, 1f)
        ui.onNodeWithTag("explorer-spots").performTouchInput { swipeRight() }
        ui.waitForIdle()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("08.00 WIB · 3 tempat tersisa").fetchSemanticsNodes().isNotEmpty() }
        capture("$width-full")
    }

    @Test fun pullRefreshKeepsTheExpandedSheetInTheSelectedArea() {
        prepareAreaRows()
        launch(400, 3)
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        val sheet = ui.onNodeWithTag("explorer-sheet")
        val before = sheet.getUnclippedBoundsInRoot().top
        val key = "untaken:${fixture.magelang.id}:1"
        val prior = fixture.reads.count { it == key }
        ui.onNodeWithTag("explorer-sheet-content").performTouchInput { swipeDown() }
        ui.waitUntil(6_000) { fixture.reads.count { it == key } > prior }
        assertEquals(prior + 1, fixture.reads.count { it == key })
        assertEquals(before, sheet.getUnclippedBoundsInRoot().top)
        ui.onNodeWithTag("explorer-target-QUESTS-").assertIsDisplayed()
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        assertTrue(sheet.getUnclippedBoundsInRoot().top > before)
    }

    @Test fun oneTakesFullWidthAndSwipingUpOnItOpensTheSheet() {
        launch(400, 1, spotCount = 1)
        val photo = ui.onNodeWithTag("explorer-photo-spot-0", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(360f, (photo.right - photo.left).value, 1f)
        assertEquals(360f / 2.2f, (photo.bottom - photo.top).value, 1f)
        val card = ui.onNodeWithTag("explorer-quest-first")
        val bounds = card.getUnclippedBoundsInRoot()
        assertEquals(360f, bounds.right.value - bounds.left.value, 1f)
        val before = ui.onNodeWithTag("explorer-sheet").getUnclippedBoundsInRoot().top
        card.performTouchInput { swipeUp(durationMillis = 90) }
        ui.waitForIdle()
        assertTrue(ui.onNodeWithTag("explorer-sheet").getUnclippedBoundsInRoot().top < before)
    }

    @Test fun areaCategoryAt320() = checkAreaCategory(320)
    @Test fun areaCategoryAt400() = checkAreaCategory(400)

    private fun checkAreaCategory(width: Int) {
        prepareAreaRows()
        launch(width, 2)
        ui.onNodeWithTag("explorer-target-CATALOG-SPOT").performClick()
        val category = "home-search-map-category"
        val clear = "home-search-clear-map-category"
        val rows = ui.onNodeWithTag("area-results")
        fun resetScroll() { rows.performScrollToIndex(0); ui.waitForIdle() }
        fun select(slug: String) {
            resetScroll()
            ui.onNodeWithTag(category).performClick()
            val option = "home-search-category-$slug"
            waitTag(option)
            ui.onNodeWithTag(option).performScrollTo().performClick()
            ui.waitUntil(8_000) { fixture.reads.contains("area:${fixture.magelang.id}:$slug:1:") }
            waitTag(clear)
        }
        waitTag("area-spot-spot-0")
        capture("categories-all-$width")
        select("museum")
        waitTag("area-spot-spot-1")
        ui.onNodeWithTag(category).assertTextContains("Museum")
        ui.onNodeWithTag("area-spot-spot-0").assertDoesNotExist()
        capture("categories-selected-$width")
        rows.performScrollToNode(hasTestTag("area-more"))
        ui.onNodeWithTag("area-more").performClick()
        waitTag("area-spot-second-museum")
        assertTrue(fixture.reads.contains("area:${fixture.magelang.id}:museum:2:"))
        resetScroll()
        ui.onNodeWithTag("area-spot-spot-1").performClick()
        waitTag("spot-detail-content")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("area-spot-spot-1")
        ui.onNodeWithTag(category).assertTextContains("Museum")
        select("cafe")
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("area-spot-spot-1").fetchSemanticsNodes().isEmpty() }
        ui.waitUntil(8_000) { ui.onNodeWithText("Hapus filter").isDisplayed() }
        ui.onNodeWithText("Belum ada Spot dengan kategori ini di area peta.").assertIsDisplayed()
        capture("categories-empty-$width")
        if (width == 400) ui.onNodeWithText("Hapus filter").performClick() else ui.onNodeWithTag(clear).performClick()
        waitTag("area-spot-spot-0")
        ui.onNodeWithTag(category).assertTextContains("Semua kategori")
        ui.onNodeWithTag(clear).assertDoesNotExist()
        assertTrue(fixture.reads.last { it.startsWith("browse:SPOT:") }.startsWith("browse:SPOT:${fixture.magelang.id}:1:"))
    }

    @Test fun areaRowsAt320() = checkRows(320)
    @Test fun areaRowsAt400() = checkRows(400)

    private fun checkRows(width: Int) {
        prepareAreaRows()
        launch(width, 2)
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        ui.waitForIdle()
        val list = ui.onNodeWithTag("explorer-sheet-content")
        val last = "explorer-article-read-1"
        list.performScrollToNode(hasTestTag(last))
        ui.onNodeWithTag(last).performScrollTo()
        ui.waitUntil(6_000) { ui.onAllNodesWithText("09.00 WIB · 5 tempat tersisa").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("explorer-trip-tour-0").assert(hasText("Taman Sari → Benteng Vredeburg"))
        ui.onNodeWithTag("explorer-trip-tour-1").assert(hasText("Benteng Vredeburg → Titik Nol"))
        ui.onNodeWithTag("explorer-article-read-0").assert(hasText("Cerita Floopel · 1 menit"))
        ui.onNodeWithTag(last).assert(hasText("Cerita Floopel · 2 menit"))
        ui.onNodeWithTag("explorer-article-read-2").assertDoesNotExist()
        ui.onNodeWithTag("explorer-trip-tour-2").assertDoesNotExist()
        assertFalse(fixture.reads.any { it.startsWith("route:") })
        fun bounds(tag: String) = ui.onNodeWithTag(tag, true).getUnclippedBoundsInRoot()
        val calendar = bounds("explorer-calendar-tour-0")
        val cover = bounds("explorer-article-cover-read-1")
        assertEquals(52f, (calendar.right - calendar.left).value, 1f)
        assertEquals(60f, (calendar.bottom - calendar.top).value, 1f)
        assertEquals(90f, (cover.right - cover.left).value, 1f)
        assertEquals(70f, (cover.bottom - cover.top).value, 1f)
        assertEquals(20f, cover.left.value, 1f)
        assertEquals(width - 20f, bounds(last).right.value, 1f)
        assertEquals(10f, (bounds("explorer-articles").top - bounds("explorer-trips").bottom).value, 1f)
        assertEquals(21f, (bounds("explorer-trip-tour-1").top - bounds("explorer-trip-tour-0").bottom).value, 1f)
        assertEquals(21f, (bounds(last).top - bounds("explorer-article-read-0").bottom).value, 1f)
        capture("$width-rows")
        if (width == 400) {
            val sheetTop = bounds("explorer-sheet").top
            var anchor = last
            var anchorTop = bounds(last).top
            fun revealAction(tag: String) {
                // On a short display the section title is composed but outside the viewport.
                ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
                ui.waitForIdle()
                anchor = tag
                anchorTop = bounds(tag).top
            }
            fun back() {
                ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
                waitTag(anchor)
                ui.waitForIdle()
                assertEquals(sheetTop, bounds("explorer-sheet").top)
                assertEquals(anchorTop.value, bounds(anchor).top.value, 1f)
            }
            ui.onNodeWithTag(last).performClick()
            waitTag("article-cover")
            assertTrue(fixture.reads.contains("story:cerita-1"))
            back()
            ui.onNodeWithTag("explorer-trip-tour-1").performClick()
            waitTag("open-trip-cover")
            assertTrue(fixture.reads.contains("trip:tour-1"))
            back()
            revealAction("explorer-trips-all")
            ui.onNodeWithTag("explorer-trips-all").performClick()
            ui.waitUntil(6_000) { fixture.tripQueries.any { it.locationId == fixture.magelang.id && it.limit == 20 } }
            ui.waitForIdle()
            back()
            val read = "browse:STORY:${fixture.magelang.id}:1:article"
            val count = fixture.reads.count { it == read }
            revealAction("explorer-articles-all")
            ui.onNodeWithTag("explorer-articles-all").performClick()
            ui.waitUntil(6_000) { fixture.reads.count { it == read } > count }
            ui.waitForIdle()
            back()
        }
    }

    @Test fun noRelatedFeedsHideBothSections() {
        fixture.visibleTrips = emptyList()
        fixture.areaArticles = emptyList()
        launch(320, 1)
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        ui.waitUntil(5_000) { fixture.tripQueries.any { it.locationId == fixture.magelang.id } &&
            fixture.reads.contains("browse:STORY:${fixture.magelang.id}:1:article") }
        ui.waitForIdle()
        ui.onNodeWithTag("explorer-trips").assertDoesNotExist()
        ui.onNodeWithTag("explorer-articles").assertDoesNotExist()
        assertFalse(fixture.reads.any { it.startsWith("route:") })
    }

    @Test fun unpublishedTimeAndMissingReadDurationAreOmitted() {
        prepareAreaRows()
        val tour = fixture.visibleTrips!!.first()
        fixture.visibleTrips = listOf(tour.copy(canApply = false, applyUnavailableReason = "registration_closed",
            routePreview = tour.routePreview!!.copy(firstArriveTime = null)))
        fixture.areaArticles = listOf(fixture.article.copy(story = fixture.article.story?.copy(readingMinutes = null)))
        launch(400, 1)
        ui.onNodeWithTag("explorer-sheet-toggle").performClick()
        waitTag("explorer-article-article")
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Taman Sari → Benteng Vredeburg").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("explorer-trip-tour-0").assert(hasText("Pendaftaran ditutup")).assert(!hasText("WIB", substring = true))
        ui.onNodeWithTag("explorer-article-article").assert(hasText("Cerita Floopel")).assert(!hasText("menit", substring = true))
    }

    @Test fun emptyAreaHasOnlyQuestShortcut() {
        launch(320, 0)
        ui.onNodeWithTag("explorer-quests").assertDoesNotExist()
        ui.onNodeWithTag("explorer-target-QUESTS-").performClick()
        ui.waitUntil(5_000) { fixture.reads.count { it == "untaken:${fixture.magelang.id}:1" } >= 2 }
    }
}
