package com.floopel.traveler

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.domain.model.CatalogPhoto
import com.floopel.feature.traveler.domain.model.LocationAncestor
import com.floopel.feature.traveler.domain.model.LocationQuest
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.testing.TravelerLocationFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Production VM/Compose with explicit domain doubles; photos/providers/backend are not inferred from these captures. */
@RunWith(AndroidJUnit4::class)
class TravelerLocationDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    @Test fun noLocalScheduleLeadsToUnscopedOpenTrips() {
        val f = TravelerLocationFixture().apply { visibleTrips = emptyList() }
        launch(f)
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-all-trips"))
        ui.onNodeWithTag("location-all-trips").performScrollTo().assertIsDisplayed()
            .assert(hasText("Belum ada jadwal di Magelang", substring = true))
        assertTrue(f.tripQueries.any { it.locationId == f.magelang.id })
        val before = f.tripQueries.size
        ui.onNodeWithTag("location-all-trips").assertIsEnabled().performClick()
        ui.waitUntil(8_000) { f.tripQueries.drop(before).any { it.locationId == null } }
        ui.onNodeWithTag("navigation-open_trips").assertIsSelected()
        assertEquals(0, f.base.tripCreateCalls.get())
    }

    @Test fun locationUsesTheFirstPublishedTimeWithoutNeedingASpotPreview() {
        val f = TravelerLocationFixture()
        f.visibleTrips = listOf(f.base.openTrip.copy(id = "route-preview", previewSpot = null, timezone = "Asia/Jakarta",
            routePreview = com.floopel.feature.traveler.domain.model.OpenTripRoutePreview(listOf("Candi", "Pasar"), "10:30")))
        launch(f)
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trip-route-preview"))
        ui.onNodeWithTag("location-trip-meta-route-preview", true).assertTextContains("10.30 WIB", substring = true)
        ui.onNodeWithTag("location-all-trips").assertDoesNotExist()
        assertEquals(0, f.base.tripCreateCalls.get())
    }

    @Test fun openTripRowsUseJournalLineBoxesAndDateColumn() {
        val f = TravelerLocationFixture()
        f.visibleTrips = (1..3).map { index -> f.base.openTrip.copy(id = "spacing-trip-$index", name =
            "Open Trip Tangerang Selatan 0$index: Situ Gintung dan Situ Pondok Jagung") }
        launch(f)
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trip-spacing-trip-1"))
        ui.onNodeWithTag("location-trip-spacing-trip-1").performScrollTo()
        val title = ui.onNodeWithTag("location-trip-title-spacing-trip-1", true)
        val metadata = ui.onNodeWithTag("location-trip-meta-spacing-trip-1", true)
        val action = ui.onNodeWithTag("location-trip-seats-spacing-trip-1", true)
        val date = ui.onNodeWithTag("location-trip-date-spacing-trip-1", true).getUnclippedBoundsInRoot()
        assertEquals(48f, (date.right - date.left).value, .6f)
        assertEquals(56f, (date.bottom - date.top).value, .6f)
        val titleBounds = title.getUnclippedBoundsInRoot()
        val metadataBounds = metadata.getUnclippedBoundsInRoot()
        val actionBounds = action.getUnclippedBoundsInRoot()
        val titleHeight = titleBounds.bottom.value - titleBounds.top.value
        val metadataHeight = metadataBounds.bottom.value - metadataBounds.top.value
        val actionHeight = actionBounds.bottom.value - actionBounds.top.value
        // Jurnal Jogja 2350:82522. Two lines of title, organizer, availability, date on the right.
        assertEquals(46f, titleHeight, 1f)
        assertEquals(19f, metadataHeight, .8f)
        assertEquals(20f, actionHeight, .8f)
        assertEquals(3f, metadataBounds.top.value - titleBounds.bottom.value, .6f)
        assertEquals(3f, actionBounds.top.value - metadataBounds.bottom.value, .6f)
        assertEquals(12f, date.left.value - titleBounds.right.value, .6f)
        for (index in 1..2) {
            val row = ui.onNodeWithTag("location-trip-spacing-trip-$index").getUnclippedBoundsInRoot()
            val next = ui.onNodeWithTag("location-trip-spacing-trip-${index + 1}").getUnclippedBoundsInRoot()
            assertEquals(29f, next.top.value - row.bottom.value, 1f)
        }
        ui.onNodeWithTag("location-trip-spacing-trip-3").performScrollTo()
        capture("location-three-trips-line-spacing")
        assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun threeLongOpenTripRowsKeepTheirGuttersAtLargerFontSize() {
        val f = TravelerLocationFixture()
        f.visibleTrips = (1..3).map { index -> f.base.openTrip.copy(id = "padding-trip-$index", name =
            "Open Trip Banten 0$index: Pantai Tanjung Kait & Pantai Tanjung Pasir dan Pulau Cangkir") }
        launch(f, 1.3f); visible("home-location-${f.magelang.id}"); ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        val density = ui.activity.resources.displayMetrics.density
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trips-heading"))
        for (trip in requireNotNull(f.visibleTrips)) {
            ui.onNodeWithTag("location-trip-${trip.id}").performScrollTo()
            val row = ui.onNodeWithTag("location-trip-${trip.id}").fetchSemanticsNode().boundsInRoot
            val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
            val photo = ui.onNodeWithTag("location-trip-image-${trip.id}", true).fetchSemanticsNode().boundsInRoot
            val title = ui.onNodeWithTag("location-trip-title-${trip.id}", true).fetchSemanticsNode().boundsInRoot
            assertEquals(20f * density, row.left - viewport.left, 1f); assertEquals(20f * density, viewport.right - row.right, 1f)
            assertEquals(76f * density, photo.width, 1f); assertEquals(76f * density, photo.height, 1f)
            assertEquals(12f * density, title.left - photo.right, 1f); assertTrue(title.right <= row.right)
        }
        ui.onNodeWithTag("location-trip-padding-trip-3").performScrollTo()
        capture("location-three-trips-font130-padding")
        assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun openTripRowsKeepTheTwentyDpGuttersAndLongTitlesInsideTheirTextColumn() {
        val f = TravelerLocationFixture(); f.tripTitle = "Open Trip Bali 01: Air Terjun Tegenungan, Goa Gajah, Mandala Suci Wenara Wana dan Tampaksiring"
        launch(f); visible("home-location-${f.magelang.id}"); ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        val id = f.base.openTrip.id
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trip-$id"))
        ui.onNodeWithTag("location-trip-$id").performScrollTo()
        val density = ui.activity.resources.displayMetrics.density
        val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
        val row = ui.onNodeWithTag("location-trip-$id").fetchSemanticsNode().boundsInRoot
        val photo = ui.onNodeWithTag("location-trip-image-$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val title = ui.onNodeWithTag("location-trip-title-$id", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(20f * density, row.left - viewport.left, 1f); assertEquals(20f * density, viewport.right - row.right, 1f)
        assertEquals(76f * density, photo.width, 1f); assertEquals(76f * density, photo.height, 1f)
        assertEquals(12f * density, title.left - photo.right, 1f); assertTrue(title.right <= row.right)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        ui.onNodeWithTag("location-trip-title-$id", useUnmergedTree = true).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(2, layouts.single().lineCount); assertTrue(layouts.single().isLineEllipsized(1))
        capture("location-trip-long-title-padding")
    }
    private fun launch(f: TravelerLocationFixture = TravelerLocationFixture(), scale: Float = 1f): TravelerLocationFixture {
        ui.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = scale)) {
                IndonesianTestContent {
                    TravelerApp(f.runtime, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("home-shortcuts").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    private fun allLocations() {
        ui.onNode(hasText("Lokasi") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performScrollTo().performClick()
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun search(text: String) {
        val field = ui.onNode(hasSetTextAction() and (hasTestTag("location-search") or hasAnyAncestor(hasTestTag("location-search"))), useUnmergedTree = true)
        field.performTextReplacement(text)
        field.performImeAction()
    }
    private fun visible(tag: String) {
        repeat(7) {
            ui.waitForIdle()
            val node = ui.onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
            val view = ui.onNodeWithTag("traveler-viewport").getBoundsInRoot()
            val rect = if (node != null) ui.onNodeWithTag(tag).getUnclippedBoundsInRoot() else null
            if (rect != null && rect.bottom > rect.top && rect.top >= view.top && rect.bottom <= view.bottom) return
            ui.onNodeWithTag("traveler-viewport").performTouchInput {
                if (rect != null && rect.bottom > rect.top && rect.top < view.top) swipeDown() else swipeUp()
            }
        }
        throw AssertionError("$tag did not become fully visible")
    }

    @Test fun homeRatingAndLocationCardsUseTheirOwnFigmaGeometry() {
        val f = launch(); val density = ui.activity.resources.displayMetrics.density
        visible("home-spot-${f.spot.id}")
        val spot = ui.onNodeWithTag("home-spot-${f.spot.id}").fetchSemanticsNode().boundsInRoot
        assertEquals(166f * density, spot.width, 1f)
        assertTrue(spot.height >= 188f * density - 1f)
        ui.onNodeWithTag("catalog-rating-${f.spot.id}", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("4,8 · Referensi AI sementara")))
        capture("home-rating-compact")
        visible("home-location-${f.magelang.id}")
        val card = ui.onNodeWithTag("home-location-${f.magelang.id}").fetchSemanticsNode().boundsInRoot
        val grid = ui.onNodeWithTag("home-rail-LOCATION").fetchSemanticsNode().boundsInRoot
        assertEquals((grid.width - 52f * density) / 2, card.width, 2f)
        assertTrue(card.height >= 140f * density - 1f)
        ui.onNodeWithTag("home-location-${f.magelang.id}").assert(hasText("Magelang")).assert(hasText("Jawa Tengah"))
        capture("home-location-parent")
    }
    @Test fun countryRegionCityAndLocationReaderKeepTheirContextOnBack() {
        val f = launch(); allLocations()
        ui.onNodeWithText("Provinsi & wilayah").assertIsDisplayed(); capture("locations-regions")
        ui.onNodeWithTag("location-row-${f.centralJava.id}").performClick()
        ui.onNodeWithText("Kota & Kabupaten").assertIsDisplayed(); capture("locations-cities")
        ui.onNodeWithTag("location-row-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-detail").assertExists()
        ui.onNodeWithTag("location-ancestors").assertTextEquals("Indonesia › Jawa Tengah").assertIsDisplayed()
        ui.onNodeWithTag("traveler-top-bar").assert(hasAnyDescendant(hasText("Magelang")))
        val cover = ui.onNodeWithTag("location-map").getUnclippedBoundsInRoot()
        assertEquals(192f, cover.bottom.value - cover.top.value, .6f)
        val quest = ui.onNodeWithTag("location-quest-quest-1").getUnclippedBoundsInRoot()
        val spot = ui.onNodeWithTag("location-spot-${f.spot.id}").getUnclippedBoundsInRoot()
        assertTrue(spot.top > quest.bottom)
        val heading = ui.onNodeWithTag("location-spots-heading").getUnclippedBoundsInRoot()
        assertEquals(heading.bottom.value, spot.top.value, 1f)
        assertEquals(110f, spot.bottom.value - spot.top.value, 1f)
        ui.onNodeWithText("Tentang Spot").assertDoesNotExist(); capture("location-detail-identity-and-spots")
        back(); ui.onNodeWithText("Kota & Kabupaten").assertIsDisplayed()
        ui.onNodeWithText("Indonesia").performClick()
        ui.onNodeWithText("Provinsi & wilayah").assertIsDisplayed()
        back(); ui.onAllNodesWithText("Home").onLast().assertIsDisplayed()
    }
    @Test fun countryPickerCanSearchACountryOnTheSecondServerPage() {
        val f = launch(); allLocations(); ui.onNodeWithTag("location-row-${f.indonesia.id}").performClick()
        ui.onNodeWithTag("country-picker").assertExists(); ui.onNodeWithTag("location-row-${f.malaysia.id}").assertExists()
        search("Malay"); ui.onNodeWithTag("location-row-${f.indonesia.id}").assertDoesNotExist(); capture("locations-country-picker")
        ui.onNodeWithTag("location-row-${f.malaysia.id}").performClick()
        ui.onNodeWithTag("location-row-${f.selangor.id}").assertIsDisplayed()
        ui.onNodeWithTag("location-row-${f.malaysia.id}").assert(hasText("Negara dipilih · Ubah negara")); capture("locations-selected-malaysia")
    }
    @Test fun locationSearchReturnsToTheSameQueryAfterTheReader() {
        val f = launch(); allLocations(); search("Magelang")
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("location-row-${f.magelang.id}").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Hasil lokasi").assertIsDisplayed(); capture("locations-search")
        ui.onNodeWithTag("location-row-${f.magelang.id}").performClick(); back()
        ui.onNodeWithText("Hasil lokasi").assertIsDisplayed(); ui.onNodeWithTag("location-row-${f.cityMagelang.id}").assertIsDisplayed()
        assertEquals("search:Magelang", f.reads.last { it.startsWith("search:") })
    }
    @Test fun aCountryBreadcrumbAfterGlobalSearchUsesTheCountryShownOnScreen() {
        val f = launch(); allLocations(); search("Selangor")
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("location-row-${f.selangor.id}").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("location-row-${f.selangor.id}").performClick()
        ui.onNodeWithText("Kota & Kabupaten").assertIsDisplayed()
        ui.onNodeWithText("Malaysia").performClick()
        ui.onNodeWithTag("location-row-${f.malaysia.id}").assert(hasText("Negara dipilih · Ubah negara"))
        ui.onNodeWithTag("location-row-${f.selangor.id}").assertIsDisplayed(); capture("locations-cross-country-breadcrumb")
        back(); ui.onAllNodesWithText("Home").onLast().assertIsDisplayed()
    }
    @Test fun unavailableCountriesShowRetryAndRecoverAfterTheServerDelay() {
        val f = TravelerLocationFixture(); f.failCountries = true; launch(f); allLocations()
        ui.onNodeWithText("Layanan sedang tidak tersedia. Coba lagi nanti.").assertExists()
        ui.onNodeWithText("Coba lagi").assertExists(); capture("locations-country-error")
        f.failCountries = false
        ui.waitUntil(6_000) { runCatching { ui.onNodeWithText("Coba lagi").assertIsEnabled() }.isSuccess }
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithTag("location-row-${f.centralJava.id}").assertIsDisplayed(); capture("locations-country-recovered")
        assertEquals(0, f.base.createCalls.get()); assertEquals(0, f.base.publicationCalls.get())
    }
    @Test fun anApprovedCountryWithNoChildrenShowsAnEmptyResult() {
        val f = TravelerLocationFixture(); f.emptyChildren = true; launch(f); allLocations()
        ui.onNodeWithText("Belum ada hasil").assertExists(); ui.onNodeWithText("Coba lagi").assertDoesNotExist(); capture("locations-empty")
    }
    @Test fun failureOfTwoLocationSectionsHasOneRetryAndKeepsTheLoadedLocation() {
        val f = TravelerLocationFixture()
        f.failSpots = true
        f.failArticles = true
        launch(f)
        visible("home-location-${f.magelang.id}"); ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-ancestors").assertTextEquals("Indonesia › Jawa Tengah")
        ui.onAllNodesWithTag("error-panel").assertCountEquals(1)
        ui.onAllNodesWithText("Coba lagi").assertCountEquals(1)
        ui.onNodeWithTag("error-message", true).assertTextEquals("Koneksi belum tersedia. Periksa internet lalu coba lagi.")
        capture("location-two-errors")
        f.failSpots = false
        f.failArticles = false
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onAllNodesWithTag("error-panel").assertCountEquals(0)
        ui.onNodeWithText("Candi Borobudur").assertExists()
        visible("location-article-${f.article.id}")
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.base.tripCreateCalls.get())
    }

    @Test fun aFailedSpotRailKeepsTheLocationAndItsRetryOnlyReads() {
        val f = TravelerLocationFixture(); f.failSpots = true; launch(f)
        visible("home-location-${f.magelang.id}"); ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-ancestors").assertTextEquals("Indonesia › Jawa Tengah")
        ui.onNodeWithText("Koneksi belum tersedia. Periksa internet lalu coba lagi.").assertExists(); capture("location-spot-rail-error")
        f.failSpots = false; ui.onNodeWithText("Coba lagi").performScrollTo().performClick()
        ui.onNodeWithText("Candi Borobudur").assertExists(); capture("location-spot-rail-recovered")
        assertEquals(0, f.base.publicationCalls.get()); assertEquals(0, f.base.tripCreateCalls.get())
        ui.onNodeWithTag("location-trips-heading").performScrollTo(); capture("location-trip-rail")
        visible("location-article-${f.article.id}"); capture("location-article-rail")
    }
    @Test fun unknownAndSuppressedScoresNeverBecomeAFakeZeroRating() {
        val f = launch(TravelerLocationFixture(score = null, suppressed = true, comments = 0))
        visible("home-spot-${f.spot.id}")
        ui.onNodeWithTag("catalog-rating-${f.spot.id}", useUnmergedTree = true).assertDoesNotExist()
        capture("home-without-score")
        ui.onNodeWithTag("home-spot-${f.spot.id}").performClick()
        ui.onNodeWithTag("catalog-rating-${f.spot.id}").performScrollTo().assert(hasContentDescription("0 komentar"))
    }
    @Test fun largeFontKeepsLongLocationNamesInsideTheRows() {
        val f = launch(scale = 2f); allLocations()
        ui.onNodeWithTag("location-row-${f.yogyakarta.id}").performScrollTo()
        val row = ui.onNodeWithTag("location-row-${f.yogyakarta.id}").fetchSemanticsNode().boundsInRoot
        val title = ui.onNodeWithText("Daerah Istimewa Yogyakarta", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(title.left >= row.left && title.right <= row.right && title.top >= row.top && title.bottom <= row.bottom)
        capture("location-long-name-font-200")
    }
    @Test fun spotDetailUsesTheDetailRatingAndRemainsReadableAtFont130() {
        val f = launch(scale = 1.3f); visible("home-spot-${f.spot.id}"); ui.onNodeWithTag("home-spot-${f.spot.id}").performClick()
        ui.onNodeWithTag("catalog-rating-${f.spot.id}").performScrollTo().assert(hasContentDescription("Referensi AI: 4,8", substring = true))
        ui.onNodeWithText("Tambah ke itinerary").assertExists(); capture("spot-detail-rating-font-130")
    }
    @Test fun spotDetailRatingUsesTheNineteenDpLineAndFullContentWidth() {
        val f = launch(); visible("home-spot-${f.spot.id}"); ui.onNodeWithTag("home-spot-${f.spot.id}").performClick()
        ui.onNodeWithTag("catalog-rating-${f.spot.id}").performScrollTo()
        val line = ui.onNodeWithTag("catalog-rating-${f.spot.id}").fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
        assertEquals(19f * density, line.height, 1f)
        assertEquals(viewport.width - 40f * density, line.width, 1f)
        capture("spot-detail-rating")
    }
    @Test fun locationContentAndQuestActionRemainReadableAtFont130() {
        val f = launch(scale = 1.3f); visible("home-location-${f.magelang.id}")
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-quest-quest-1").performScrollTo().assertIsDisplayed().assertHasClickAction()
        capture("location-quest-rail-font-130")
        val button = ui.onNodeWithTag("location-quest-quest-1").fetchSemanticsNode().boundsInRoot
        val label = ui.onNodeWithText("Jejak budaya Magelang", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(label.left >= button.left && label.right <= button.right && label.top >= button.top && label.bottom <= button.bottom)
    }
    @Test fun journalCityWithMultipleQuestsAndSpotRowsUsesOnlyTheSelectedArea() {
        val f = TravelerLocationFixture()
        val dir = ui.activity.getExternalFilesDir("profile-audit")!!
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        fun image(file: String) = if (images) Uri.fromFile(dir.resolve(file)).toString() else null
        f.areaDetail = f.magelang.copy(title = "Kota Yogyakarta", coverUrl = image("cover.jpg"),
            ancestors = listOf(LocationAncestor(f.yogyakarta.id, "DI Yogyakarta", "region"),
                LocationAncestor(f.indonesia.id, f.indonesia.title, "country")),
            bodyHtml = "Susuri jejak kerajaan, museum, dan jalan belanja di pusat kota.")
        f.areaQuests = listOf(LocationQuest("one", "one", "Mengenal Taman Sari", 100, activityCount = 1),
            LocationQuest("two", "two", "Sandi di balik diorama", 0, activityCount = 1))
        f.areaSpots = listOf("Taman Sari", "Benteng Vredeburg", "Jalan Malioboro").mapIndexed { i, title ->
            f.spot.copy(id = "area-$i", title = title, locationName = "Kota Yogyakarta", category = listOf("Warisan budaya", "Museum", "Jalan kota")[i],
                coverUrl = image("spot-$i.png"), visitMinutes = if (i == 0) 60 else null)
        }
        f.visibleTrips = listOf("Jalan pagi di Jogja", "Minggu ke museum", "Potret Malioboro").mapIndexed { i, name ->
            f.base.openTrip.copy(id = "trip-$i", name = name, banner = image("spot-$i.png")?.let { CatalogPhoto(it, name) })
        }
        launch(f)
        visible("home-location-${f.magelang.id}")
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-ancestors").assertTextEquals("Indonesia › DI Yogyakarta").assertIsDisplayed()
        ui.onNodeWithTag("location-quest-one").assert(hasText("1 aktivitas · +100 XP"))
        ui.onNodeWithTag("location-quest-two").assert(!hasText("XP", substring = true))
        ui.onNodeWithTag("location-spots-heading").assert(hasText("Spot di sini (3)"))
        capture("journal-city")
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-trip-trip-2"))
        ui.onNodeWithTag("location-trip-trip-2").performScrollTo().assertIsDisplayed()
        capture("journal-city-trips")
        assertTrue(f.reads.contains("untaken:${f.magelang.id}:1"))
    }

    @Test fun cityWithOnlyOneParentKeepsItsOriginalCaseWithoutRepeatingTheCity() {
        val f = TravelerLocationFixture()
        f.areaDetail = f.magelang.copy(ancestors = listOf(
            LocationAncestor(f.magelang.id, f.magelang.title, "city"),
            LocationAncestor(f.centralJava.id, "Jawa Tengah", "region")))
        launch(f)
        visible("home-location-${f.magelang.id}")
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-ancestors").assertTextEquals("Jawa Tengah")
    }

    @Test fun cityWithNoParentsHasNoBreadcrumb() {
        val f = TravelerLocationFixture()
        f.areaDetail = f.magelang.copy(ancestors = emptyList())
        launch(f)
        visible("home-location-${f.magelang.id}")
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-map").assertIsDisplayed()
        ui.onNodeWithTag("location-ancestors").assertDoesNotExist()
    }

    @Test fun areaWithoutPointKeepsMapAfterAllLocations() {
        val f = launch()
        visible("home-location-${f.magelang.id}")
        ui.onNodeWithTag("home-location-${f.magelang.id}").performClick()
        ui.onNodeWithTag("location-map").assertIsDisplayed()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-area-map"))
        ui.onNodeWithTag("location-area-map").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(8_000) { f.reads.contains("untaken:${f.magelang.id}:1") &&
            ui.onAllNodesWithTag("explorer-search").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
    }

    @Test fun mapOpensExplorerOnTheSelectedArea() {
        val f = launch()
        visible("home-location-${f.centralJava.id}")
        ui.onNodeWithTag("home-location-${f.centralJava.id}").performClick()
        ui.onNodeWithTag("location-map").performClick()
        ui.waitUntil(5_000) { f.reads.contains("untaken:${f.centralJava.id}:1") && ui.onAllNodesWithTag("explorer-search").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("explorer-search").assert(hasText("Cari di Jawa Tengah"))
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val output = ui.activity.getExternalFilesDir("audit")!!.resolve("location-rating-$name.png")
        output.parentFile?.mkdirs()
        output.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
