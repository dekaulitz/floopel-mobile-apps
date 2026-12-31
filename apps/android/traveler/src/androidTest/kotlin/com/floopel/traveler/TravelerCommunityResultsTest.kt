package com.floopel.traveler

import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Instant

/** Exercise the actual filter sheet and reader navigation, with no server or account. */
@RunWith(AndroidJUnit4::class)
class TravelerCommunityResultsTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val bandung = LocationReference("bandung", "Kota Bandung", "bandung", "city")
    private val area = LocationReference("yogya", "Yogyakarta", "yogyakarta", "city")
    private val title = "Menyusuri bangunan bersejarah di sepanjang Jalan Asia Afrika"
    private val output get() = requireNotNull(ui.activity.getExternalFilesDir("community-results"))

    private val bantul = LocationReference("bantul", "Kabupaten Bantul", "bantul", "city")
    private fun launch(english: Boolean, coastal: Boolean = false, dark: Boolean = false, reduce: Boolean = true, cover: String? = null) {
        val base = f.runtime
        val image = cover ?: ui.activity.getExternalFilesDir("visual577")?.resolve("media/fort-local.jpg")
            ?.takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }
        fun media(name: String) = ui.activity.getExternalFilesDir("visual577")?.resolve("media/$name")
            ?.takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }
        val coast = listOf(area.copy(name = "Jogja"), bantul.copy(name = "Bantul"))
        val plans = if (coastal) listOf(
            f.publicPlan.copy(title = "Dari gang kota ke pesisir", slug = "ayu", locations = coast, dayCount = 2, stopCount = 4,
                ownerUsername = "ayulestari", ownerDisplayName = "Ayu Lestari", ownerAvatarUrl = media("storyAyu.svg"),
                coverUrl = media("parangtritis2-local.jpg"), publishedAt = Instant.parse("2027-01-08T03:00:00Z")),
            f.publicPlan.copy(id = "nara", slug = "nara", title = "Senja di Parangtritis", locations = coast, dayCount = 1, stopCount = 2,
                ownerUsername = "narajalan", ownerDisplayName = "Nara Putri", ownerAvatarUrl = media("nara.svg"),
                coverUrl = media("parangtritis-local.jpg"), publishedAt = Instant.parse("2027-01-05T03:00:00Z"))
        ) else listOf(f.publicPlan.copy(dayCount = 1, stopCount = 1, title = title,
            locations = listOf(bandung), coverUrl = image, publishedAt = Instant.parse("2026-12-20T00:00:00Z")),
            f.publicPlan.copy(id = "two", slug = "two", title = "Jalan pagi", locations = listOf(area),
                dayCount = 2, stopCount = 2))
        fun regionLabels(items: List<LocationReference>, selected: String?) = items.map {
            if (selected == null && it.id == bantul.id) bantul else it
        }
        val catalog = object : TravelerCatalog by base.catalog {
            override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int,
                oneDayOnly: Boolean, sortByTitle: Boolean): CatalogResult<CatalogPage> {
                if (coastal) {
                    val locations = listOf(area.copy(id = "sleman", name = "Sleman"), coast.last())
                    val matches = listOf(f.curatedPlan.copy(title = "Dari candi ke pantai", itineraryDays = 1, spotCount = 2,
                        locations = regionLabels(locations, locationId), coverUrl = media("parangtritis-local.jpg")))
                        .filter { locationId == null || it.locations.any { place -> place.id == locationId } }
                    return CatalogResult.Ready(CatalogPage(matches, 1, 1, matches.size))
                }
                val items = plans.filter { locationId == null || it.locations.single().id == locationId }.map {
                    f.curatedPlan.copy(id = it.id, slug = it.slug, title = it.title, locations = it.locations,
                        coverUrl = it.coverUrl, itineraryDays = it.dayCount, spotCount = it.stopCount)
                }
                return CatalogResult.Ready(CatalogPage(if (sortByTitle) items.sortedBy { it.title } else items, 1, 1, items.size))
            }
            override suspend fun detail(item: CatalogEntry, locale: String) = CatalogResult.Ready(item)
        }
        val public = object : TravelerPublicRepository by base.publicContent {
            override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter): CatalogResult<PublicFeedPage> {
                val rows = plans.filter { (locationId == null || it.locations.any { place -> place.id == locationId }) &&
                    (filter.duration == 0 || filter.duration == it.dayCount) }
                    .map { it.copy(locations = regionLabels(it.locations, locationId)) }
                return CatalogResult.Ready(PublicFeedPage(rows, rows.size, 1))
            }
            override suspend fun itinerary(slug: String) = CatalogResult.Ready(f.publicSnapshot.copy(slug = slug, title = title, coverUrl = image))
        }
        val runtime = TravelerRuntime(base.identity, catalog, base.itineraries, base.distribution, base.trips,
            base.notifications, base.account, base.legal, base.registration, public, base.savedSpots, base.questGroups,
            base.newOperationKey, base.startup)
        val locales = LocaleList.forLanguageTags(if (english) "en-US" else "id-ID")
        ui.setContent {
            if (LocaleList.getDefault() != locales) LocaleList.setDefault(locales)
            val original = LocalConfiguration.current
            val local = remember(original) { Configuration(original).apply {
                setLocales(locales)
                if (dark) uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            } }
            CompositionLocalProvider(LocalConfiguration provides local) {
                TravelerApp(runtime, {}, reduceMotion = reduce, language = if (english) "en" else "id",
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        waitTag("navigation-community")
        ui.onNodeWithTag("navigation-community").performClick()
        waitTag("community-heading")
    }

    private fun waitTag(name: String) = ui.waitUntil(8_000) { ui.onAllNodesWithTag(name).fetchSemanticsNodes().isNotEmpty() }
    private fun waitText(label: String) = ui.waitUntil(8_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    private fun back() {
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }
    private fun capture(key: String, sheet: Boolean = false) {
        ui.waitForIdle()
        val bitmap = if (sheet) {
            val device = InstrumentationRegistry.getInstrumentation()
            device.waitForIdleSync()
            requireNotNull(device.uiAutomation.takeScreenshot())
        } else ui.onRoot().captureToImage().asAndroidBitmap()
        val width = ui.activity.resources.configuration.screenWidthDp
        output.resolve("$key-$width.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun detailPhotoFillsTheHeaderFromItsFirstVisibleFrame() = checkCoverMotion(false)
    @Test fun reducedMotionOpensTheSameCoverWithoutMovement() = checkCoverMotion(true)

    private fun checkCoverMotion(reduce: Boolean) {
        // Solid blue lets us test the painted photo, not the stationary layout around it.
        val image = ui.activity.cacheDir.resolve("motion-cover.jpg")
        val sample = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        sample.eraseColor(android.graphics.Color.BLUE)
        image.outputStream().use { check(sample.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        sample.recycle()
        launch(english = false, reduce = reduce, cover = Uri.fromFile(image).toString())
        waitTag("public-plan-action")
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            ui.onAllNodesWithTag("public-plan-action")[0].performClick()
            val cover = ui.onNodeWithTag("itinerary-cover")
            fun painted(): Boolean {
                val frame = cover.captureToImage().asAndroidBitmap()
                fun blue(x: Int, y: Int): Int {
                    val pixel = frame.getPixel(frame.width * x / 100, frame.height * y / 100)
                    return android.graphics.Color.blue(pixel) - android.graphics.Color.red(pixel)
                }
                val points = listOf(blue(14, 37), blue(50, 37), blue(86, 37), blue(50, 55))
                // Allow the existing scrim and crossfade to darken the lower sample.
                if (points.max() <= 100) return false
                assertTrue("A partially translated photo was visible: $points", points.min() > 36)
                return true
            }
            ui.waitUntil(8_000) {
                ui.mainClock.advanceTimeByFrame()
                ui.onAllNodesWithTag("itinerary-cover").fetchSemanticsNodes().isNotEmpty() && painted()
            }
            repeat(4) {
                ui.mainClock.advanceTimeBy(80)
                assertTrue(painted())
            }
        } finally {
            ui.mainClock.autoAdvance = true
        }
        ui.onNodeWithTag("public-itinerary-content").assertIsDisplayed()
        back()
        waitTag("community-feed")
    }

    @Test fun applyingFilterWaitsForSheetToCloseAndNavigatesOnce() {
        launch(english = false, coastal = true, reduce = false)
        waitText("Dari gang kota ke pesisir")
        ui.onNodeWithTag("community-filter").performClick()
        ui.onNode(hasText(bantul.name) and isSelectable()).performScrollTo().performClick()
        waitText("Tampilkan 2 itinerary")
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            repeat(2) { ui.onNodeWithTag("feed-confirm").performClick() }
            ui.mainClock.advanceTimeByFrame()
            ui.onNodeWithTag("community-results").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
        waitTag("community-results")
        back()
        waitTag("feed-close")
        ui.onNodeWithTag("feed-close").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("community-results").assertIsDisplayed()
        ui.onNodeWithTag("community-results-reset").performClick()
        waitTag("community-feed")
    }

    @Test fun removingOneOfTwoAppliedFiltersKeepsTheOther() {
        launch(english = false, coastal = true)
        waitText("Dari gang kota ke pesisir")
        ui.onNodeWithTag("community-filter").performClick()
        ui.onNode(hasText(bantul.name) and isSelectable()).performScrollTo().performClick()
        ui.onNode(hasText("2 hari") and isSelectable()).performScrollTo().performClick()
        waitText("Tampilkan 1 itinerary")
        ui.onNodeWithTag("feed-confirm").performClick()
        waitTag("community-results")
        waitText("1 itinerary")
        ui.onNodeWithText("Senja di Parangtritis").assertDoesNotExist()
        ui.onNodeWithTag("community-filter").performClick()
        ui.onNode(hasText(bantul.name) and isSelectable()).assertIsSelected()
        ui.onNode(hasText("Semua") and isSelectable()).performScrollTo().performClick()
        waitText("Tampilkan 2 itinerary")
        ui.onNodeWithTag("feed-confirm").performClick()
        waitText(bantul.name)
        waitText("2 itinerary")
        waitText("Senja di Parangtritis")
    }

    @Test fun bantulPublic() = verifyBantul(curated = false, dark = false)
    @Test fun bantulCurated() = verifyBantul(curated = true, dark = false)
    @Test fun bantulPublicDark() = verifyBantul(curated = false, dark = true)
    @Test fun bantulCuratedDark() = verifyBantul(curated = true, dark = true)

    @Test fun publicGallerySurvivesCancellingAFilterEdit() = cancelFromResults(false)
    @Test fun curatedGallerySurvivesCancellingAFilterEdit() = cancelFromResults(true)

    private fun cancelFromResults(curated: Boolean) {
        launch(english = false, coastal = true)
        if (curated) ui.onNodeWithText("Kurasi Floopel").performClick()
        val title = if (curated) "Dari candi ke pantai" else "Dari gang kota ke pesisir"
        val apply = if (curated) "Tampilkan 1 kurasi" else "Tampilkan 2 itinerary"
        waitText(title)
        ui.onNodeWithTag("community-filter").performClick()
        ui.onNode(hasText(bantul.name) and isSelectable()).performScrollTo().performClick()
        waitText(apply)
        ui.onNodeWithTag("feed-confirm").performClick()
        waitTag("community-results")
        ui.onNodeWithTag("community-filter").performClick()
        waitText(apply)
        ui.onNode(hasText(bantul.name) and isSelectable()).assertIsSelected()
        ui.onNodeWithTag("feed-draft-reset").performClick()
        ui.onNodeWithTag("feed-close").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("community-results").assertIsDisplayed()
        ui.onNodeWithTag("community-feed").assertDoesNotExist()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithText(bantul.name).assertIsDisplayed()
        ui.onNodeWithText(title).assertIsDisplayed()
        capture(if (curated) "curated-after-cancel" else "public-after-cancel")
        back()
        waitText(apply)
        ui.onNode(hasText(bantul.name) and isSelectable()).assertIsSelected()
        ui.onNodeWithTag("feed-close").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("community-results-reset").performClick()
        ui.onNodeWithTag("community-filter-count").assertDoesNotExist()
        waitTag("community-feed")
        ui.onNodeWithTag("traveler-navigation").assertIsDisplayed()
        waitTag(if (curated) "curated-carousel" else "public-plan-action")
    }

    private fun verifyBantul(curated: Boolean, dark: Boolean) {
        launch(english = false, coastal = true, dark = dark)
        if (curated) ui.onNodeWithText("Kurasi Floopel").performClick()
        val count = if (curated) "1 kurasi" else "2 itinerary"
        waitText(count)
        ui.onNodeWithTag("community-filter").performClick()
        ui.onNode(hasText(bantul.name) and isSelectable()).performScrollTo().performClick()
        waitText("Tampilkan $count")
        ui.onNodeWithTag("feed-confirm").performClick()
        waitTag("community-results")
        waitText(count)
        val card = if (curated) "curated-plan-action" else "public-plan-action"
        waitTag(card)
        ui.onNodeWithTag("community-results").assertIsDisplayed()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithTag("community-heading").assertDoesNotExist()
        ui.onNodeWithText(bantul.name).assertIsDisplayed()
        ui.onNodeWithTag("community-results-reset").assertHasClickAction()
        ui.onNodeWithText(count).assertIsDisplayed()
        ui.onAllNodesWithTag(card).assertCountEquals(if (curated) 1 else 2)
        ui.onNodeWithText(if (curated) "Dari candi ke pantai" else "Dari gang kota ke pesisir").assertIsDisplayed()
        if (!curated) ui.onNodeWithText("Senja di Parangtritis").assertExists()
        val screen = ui.onNodeWithTag("community-results").getUnclippedBoundsInRoot()
        val edit = ui.onNodeWithTag("community-filter").getUnclippedBoundsInRoot()
        assertEquals(20f, (edit.left - screen.left).value, .6f)
        assertEquals(48f, (edit.bottom - edit.top).value, .6f)
        assertEquals(((screen.right - screen.left).value - 48f) / 2, (edit.right - edit.left).value, .6f)
        val photo = ui.onAllNodesWithTag("community-result-photo", useUnmergedTree = true).onFirst().getUnclippedBoundsInRoot()
        assertEquals(if (curated) 80f else 84f, (photo.right - photo.left).value, .6f)
        assertEquals(76f, (photo.bottom - photo.top).value, .6f)
        val row = ui.onAllNodesWithTag(card).onFirst().getUnclippedBoundsInRoot()
        assertEquals(212f, (row.top - screen.top).value, .6f)
        // The title and metadata can wrap at 320 dp. The photo stays centred within the taller row.
        assertEquals((row.top + row.bottom).value / 2, (photo.top + photo.bottom).value / 2, .6f)
        if ((screen.right - screen.left).value >= 400f) assertEquals(212f, (photo.top - screen.top).value, .6f)
        val name = if (curated) "editorBybantul" else "feedBybantul"
        capture(name + if (dark) "-dark" else "-light")
        ui.onNodeWithTag("community-filter").performClick()
        waitText("Tampilkan $count")
        ui.onNode(hasText(bantul.name) and isSelectable()).assertIsSelected()
        ui.onNodeWithTag("feed-locations").assertHasClickAction()
    }

    @Test fun bandungPublicEnglishDark() = checkFilter(curated = false, english = true, dark = true)
    @Test fun publicFilterEnglish() = checkFilter(curated = false, english = true)
    @Test fun curatedFilterEnglish() = checkFilter(curated = true, english = true)
    @Test fun publicFilterIndonesian() = checkFilter(curated = false, english = false)
    @Test fun curatedFilterIndonesian() = checkFilter(curated = true, english = false)

    private fun checkFilter(curated: Boolean, english: Boolean, dark: Boolean = false) {
        launch(english, dark = dark)
        fun label(id: String, en: String) = if (english) en else id
        val screen = (if (curated) "curated" else "public") + label("-id", "-en") + if (dark) "-dark" else ""
        val single = if (curated) label("Tampilkan 1 kurasi", "Show 1 curated trip") else label("Tampilkan 1 itinerary", "Show 1 itinerary")
        val pair = if (curated) label("Tampilkan 2 kurasi", "Show 2 curated trips") else label("Tampilkan 2 itinerary", "Show 2 itineraries")
        val feed = if (curated) "curated-carousel" else "public-plan-action"
        if (curated) ui.onNodeWithText(label("Kurasi Floopel", "Floopel picks")).performClick()
        waitTag(feed)
        waitText(if (curated) label("2 kurasi", "2 curated plans") else label("2 itinerary", "2 itineraries"))
        capture("$screen-before")
        ui.onNodeWithTag("community-filter").performClick()
        waitText(pair)
        fun city() = ui.onNode(hasText(bandung.name) and isSelectable())
        city().performScrollTo().performClick()
        waitText(single)
        if (!curated) {
            val twoDays = ui.onNode(hasText(label("2 hari", "2 days")) and isSelectable())
            twoDays.performScrollTo().performClick()
            waitText(label("Tampilkan 0 itinerary", "Show 0 itineraries"))
            ui.onNode(hasText(label("Semua", "All")) and isSelectable()).performClick()
            waitText(single)
        }
        city().assertIsSelected()
        capture("$screen-sheet", sheet = true)
        ui.onNodeWithTag("feed-confirm").performClick()
        val card = if (curated) "curated-plan-action" else "public-plan-action"
        waitTag("community-results")
        waitText(if (curated) label("1 kurasi", "1 curated plan") else "1 itinerary")
        ui.onAllNodesWithTag(card).assertCountEquals(1)
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithTag("community-heading").assertDoesNotExist()
        ui.onNodeWithTag("catalog-search").assertDoesNotExist()
        ui.onNodeWithText(bandung.name).assertIsDisplayed()
        val tag = ui.onNodeWithTag("community-results-reset")
        tag.assertHasClickAction()
        val summary = (label("1 hari", "1 day") + if (curated) "" else " Ã‚Â· 1 Spot").replace("1 ", "1\u00a0")
        ui.onNodeWithText(summary, substring = true).assertExists()
        ui.onNodeWithText(title).assertExists()
        val edit = ui.onNodeWithTag("community-filter")
        assertEquals(48f, (edit.getUnclippedBoundsInRoot().bottom - edit.getUnclippedBoundsInRoot().top).value, .6f)
        capture("$screen-results")
        ui.onNodeWithTag(card).performScrollTo().performClick()
        waitTag(if (curated) "catalog-itinerary-content" else "public-itinerary-content")
        back()
        waitTag(card)
        ui.onNodeWithText(summary, substring = true).assertExists()
        edit.performScrollTo()
        edit.performClick()
        waitText(single)
        city().assertIsSelected()
        ui.onNodeWithTag("feed-draft-reset").performClick()
        waitText(pair)
        ui.onNodeWithTag("feed-close").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText(summary, substring = true).assertExists()
        edit.performClick()
        waitText(single)
        city().assertIsSelected()
        ui.onNodeWithTag("feed-confirm").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("feed-close").fetchSemanticsNodes().isEmpty() }
        tag.performClick()
        tag.assertDoesNotExist()
        waitTag(feed)
        ui.onNodeWithTag("community-results").assertDoesNotExist()
        ui.onNodeWithTag("traveler-navigation").assertExists()
        waitText(if (curated) label("2 kurasi", "2 curated plans") else label("2 itinerary", "2 itineraries"))
    }
}
