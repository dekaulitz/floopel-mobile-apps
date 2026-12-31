package com.floopel.traveler

import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerNavigationFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.math.abs

/** Current APK bindings with synthetic repositories; no backend or real notification acknowledgement. */
@RunWith(AndroidJUnit4::class)
class TravelerNavigationRegressionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerNavigationFixture()
    private val originalLocale = Locale.getDefault()
    private val scale = mutableFloatStateOf(1f)
    private var language = "id"
    @After fun after() { Locale.setDefault(originalLocale) }
    private fun launch(locale: String = "id", globalSearch: Boolean = false, dark: Boolean = false) {
        val runtime = if (globalSearch) f.createRuntime(globalSearch = true) else f.runtime
        language = locale; Locale.setDefault(Locale.forLanguageTag(locale))
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        ui.setContent {
            val config = Configuration(LocalConfiguration.current)
            if (dark) config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            CompositionLocalProvider(LocalConfiguration provides config,
                LocalDensity provides Density(LocalDensity.current.density, scale.floatValue)) {
                TravelerApp(runtime, {}, language = locale, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Quest").fetchSemanticsNodes().isNotEmpty() || ui.onAllNodesWithText("Quests").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun back() { InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); ui.waitForIdle() }
    private fun searchField() = ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("catalog-search")), useUnmergedTree = true)
    private fun query(text: String) {
        searchField().performScrollTo().performTextReplacement(text)
        ui.waitUntil(5_000) { f.reads.any { it == "explorer:$text" || it.startsWith("search:$text:") } }
        ui.waitForIdle()
    }
    private fun assertQuery(text: String) = searchField()
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))
    private fun detailAndBack() {
        ui.onNodeWithText(f.spot.title).performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isEmpty() }
        back()
        if (ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isEmpty()) back()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("catalog-search").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun globalArchive() {
        ui.onNode(hasText("Spot") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performScrollTo().performClick()
        ui.onNodeWithTag("all-spots").assertExists()
    }
    private fun openNotification() {
        ui.onNodeWithContentDescription(if (language == "id") "Notifikasi" else "Notifications").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("notification-card-${f.base.inboxId}").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("notification-card-${f.base.inboxId}").performClick()
    }
    private fun readyOwner() {
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("owner-moderation-status-${f.actionId}").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(5_000) { f.base.ackCalls.get() == 1 }; ui.waitForIdle()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("navigation-regression-audit")); directory.mkdirs()
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        directory.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun openExplorerSearch() {
        ui.onNodeWithTag("navigation-explorer").performClick()
        ui.onNodeWithTag("explorer-search").performClick()
        ui.onNodeWithTag("home-search-type-LOCATION").assertIsSelected()
        ui.onNodeWithTag("home-search-type-SPOT").performClick()
    }
    private fun assertGlobalQuery(text: String) {
        ui.onNodeWithTag("home-search-input").performScrollTo().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text)))
    }
    private fun globalResultAndBack(text: String) {
        val input = ui.onNodeWithTag("home-search-input")
        input.performScrollTo().performTextReplacement(text)
        input.performImeAction()
        val result = "home-search-result-${f.spot.id}"
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(result).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(result).performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty() }
        back()
        if (ui.onAllNodesWithTag("home-search-screen").fetchSemanticsNodes().isEmpty()) back()
        assertGlobalQuery(text)
        ui.onNodeWithTag("home-search-type-SPOT").assertIsSelected()
    }
    @Test fun explorerResultBackKeepsTheBoundQuery() {
        launch(globalSearch = true)
        openExplorerSearch()
        globalResultAndBack("museum")
        capture("explorer-back")
        assertEquals("explorer:museum", f.reads.last { it.startsWith("explorer:") })
    }
    @Test fun globalArchiveResultBackKeepsQueryAndExplicitClearRemainsCleared() {
        launch(); globalArchive(); query("museum"); detailAndBack()
        assertQuery("museum"); capture("global-back")
        searchField().performTextClearance(); detailAndBack()
        assertQuery(""); assertTrue(f.reads.contains("browse:SPOT::1"))
    }
    @Test fun locationArchiveBackKeepsItsQueryAndGeographicScope() {
        launch(); ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-rail-LOCATION"))
        ui.onNodeWithTag("home-location-${f.location.id}").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("location-detail").fetchSemanticsNodes().isNotEmpty() }
        capture("scoped-location-entry")
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-spots-heading"))
        ui.onNodeWithTag("location-spots-heading").performClick()
        ui.waitUntil(5_000) { f.reads.contains("browse:SPOT:${f.location.id}:1") }
        ui.onNodeWithTag("all-spots").assertExists(); query("museum"); detailAndBack()
        assertQuery("museum")
        assertTrue("Requests: ${f.reads}", f.reads.contains("search:museum:${f.location.id}:1"))
        ui.onNodeWithTag("all-spots").performScrollToNode(hasText("Spot di ${f.location.title}"))
        ui.onNodeWithText("Spot di ${f.location.title}").assertExists()
        capture("scoped-back")
    }
    @Test fun explorerAndArchiveOriginsKeepSeparateQueries() {
        launch(globalSearch = true)
        openExplorerSearch()
        globalResultAndBack("museum")
        back()
        ui.onNodeWithTag("navigation-home").performClick()
        globalArchive()
        ui.onNodeWithTag("catalog-search").performClick()
        assertGlobalQuery("")
        globalResultAndBack("garden")
        back()
        back()
        openExplorerSearch()
        assertGlobalQuery("")
    }
    @Test fun searchBackFailureAndRetryKeepTheSameBoundQuery() {
        launch(); globalArchive(); query("museum"); f.searchFails = true; detailAndBack()
        assertQuery("museum")
        ui.onNodeWithText("Coba lagi").performScrollTo().assertExists(); capture("search-error")
        f.searchFails = false; ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText(f.spot.title).fetchSemanticsNodes().isNotEmpty() }
        assertQuery("museum"); assertEquals(0, f.unexpectedWrites.get())
    }
    @Test fun moderationInboxOpensTheOwnerStatusAndPlanBackWithoutDuplicateAck() {
        launch(); openNotification(); readyOwner()
        ui.onNodeWithText("Publikasi disembunyikan").assertExists()
        val bounds = ui.onNodeWithTag("owner-moderation-status-${f.actionId}").getUnclippedBoundsInRoot()
        assertTrue(abs(bounds.left.value - 20f) < .6f)
        val viewport = ui.onNodeWithTag("owner-moderation").getUnclippedBoundsInRoot()
        assertTrue(abs((viewport.right - bounds.right).value - 20f) < .6f)
        ui.onNodeWithTag("owner-moderation-status-${f.actionId}").assertWidthIsEqualTo(viewport.right - viewport.left - 40.dp)
        val openPlan = ui.onNodeWithTag("owner-moderation-open-${f.actionId}")
        openPlan.assertHeightIsEqualTo(40.dp).assertTouchHeightIsEqualTo(48.dp)
        capture("moderation-status")
        // Exercise the padded touch target above the visible outline.
        openPlan.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, -2.dp.toPx())) }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("itinerary-title").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("publication-submit").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-title").assertExists(); back(); readyOwner()
        assertEquals(f.base.inboxId, f.base.lastAcknowledged); assertEquals(1, f.base.ackCalls.get()); assertEquals(0, f.unexpectedWrites.get())
        back(); ui.onNodeWithTag("notification-inbox").assertExists()
    }
    @Test fun publicSpotCountsAlignAcrossNamedAndUnnamedDays() = checkDayCounts("public", "en")
    @Test fun privateSpotCountsAlignAcrossNamedAndUnnamedDays() = checkDayCounts("private", "id")

    private fun checkDayCounts(visibility: String, locale: String) {
        val english = locale == "en"
        val stops = listOf(5, 6, 0).flatMapIndexed { day, total ->
            List(total) { index ->
                val id = "visit-$day-$index"
                OwnedStop(id, "spot-$id", "Spot ${index + 1}", day + 1, index)
            }
        }
        f.base.plan = OwnedItineraryDetail(
            f.base.plan.itinerary.copy(title = "Rencana baru", visibility = visibility, days = 3, stops = stops.size),
            stops, dayTitles = mapOf(1 to "Pesisir", 3 to "Free time"))
        launch(locale, dark = !english)
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText(if (english) "My itineraries" else "Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-1").fetchSemanticsNodes().isNotEmpty() }
        fun top(day: Int, text: String): Float = ui.onNode(
            hasAnyAncestor(hasTestTag("travel-day-$day")) and hasText(text), useUnmergedTree = true
        ).getUnclippedBoundsInRoot().top.value
        fun checkPair(first: Int, a: Int, b: Int) {
            val label = if (english) "Day" else "Hari"
            val unit = if (english) "Spots" else "Spot"
            assertEquals(top(first, "$label $first"), top(first + 1, "$label ${first + 1}"), .01f)
            assertEquals(top(first, "$a $unit"), top(first + 1, "$b $unit"), .01f)
        }
        checkPair(1, 5, 6)
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(5)
        capture("counts-$visibility-1")
        ui.onNodeWithTag("travel-day-2").performClick().assertIsSelected()
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(6)
        checkPair(1, 5, 6)
        capture("counts-$visibility-2")
        ui.onNodeWithTag("travel-days").performScrollToIndex(2)
        ui.onNodeWithTag("travel-day-3").performClick().assertIsSelected()
        checkPair(2, 6, 0)
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(0)
        capture("counts-$visibility-3")
        assertEquals(0, f.unexpectedWrites.get())
    }

    @Test fun publishedOwnerUsesCardsForAllDaysWithoutRevealingWorkingNotes() {
        val photos = ui.activity.getExternalFilesDir("draft-bali")
        val urls = listOf("pasir", "kawi", "kait").mapNotNull { key ->
            photos?.resolve("$key.webp")?.takeIf { it.isFile }?.let { key to it.absolutePath }
        }.toMap()
        val stops = listOf(
            OwnedStop("a", "pasir", "Pantai Tanjung Pasir", 1, 0, note = "Catatan draf pemilik"),
            OwnedStop("b", "kawi", "Gunung Kawi Tampaksiring", 1, 1),
            OwnedStop("c", "kait", "Pantai Tanjung Kait", 1, 2),
        ) + (3..6).map { OwnedStop("a$it", "spot-a$it", "Spot hari pertama ${it + 1}", 1, it) } +
            (0..5).map { OwnedStop("b$it", "spot-b$it", "Spot hari kedua ${it + 1}", 2, it) }
        val detail = OwnedItineraryDetail(
            f.base.plan.itinerary.copy(title = "Rencana baru", description = "Deskripsi di editor", visibility = "public",
                days = 3, stops = stops.size, coverUrl = urls["pasir"]),
            stops, dayTitles = mapOf(1 to "Pesisir", 3 to "Hari bebas"), spotCoverUrls = urls)
        f.base.plan = detail
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("itinerary-visibility").assertTextEquals("Publik")
        ui.onNodeWithTag("itinerary-summary").assertTextEquals("3 hari · 13 tempat")
        ui.onNodeWithText("Draf privat").assertDoesNotExist()
        ui.onNodeWithText("Catatan draf pemilik", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Deskripsi di editor").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-edit-info").assertIsEnabled()
        ui.onNodeWithTag("itinerary-edit-button").assertIsDisplayed().assertTextEquals("Edit").assertHasClickAction()
        ui.onNodeWithTag("travel-day-1").assertIsSelected().assert(hasText("7 Spot"))
        ui.onNodeWithTag("travel-day-2").assert(hasText("6 Spot"))
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(7)
        ui.onAllNodesWithTag("itinerary-stop").onFirst().assert(hasText("Pantai Tanjung Pasir"))
            .assert(hasText("Durasi belum diisi")).assertHasClickAction()
        ui.onNodeWithTag("travel-drag-0-0").assertExists()
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 1")
        ui.onRoot().captureToImage()
        capture("published-owner")
        ui.onNodeWithTag("travel-day-1").performClick()
        val field = ui.onNodeWithTag("day-title-input").assertTextContains("Pesisir").getUnclippedBoundsInRoot()
        val sheet = ui.onNodeWithTag("day-title-editor").getUnclippedBoundsInRoot()
        assertEquals(20f, (field.left - sheet.left).value, 0.5f)
        assertEquals(20f, (sheet.right - field.right).value, 0.5f)
        capture("published-rename")
        ui.onNodeWithTag("day-title-cancel").performClick()
        ui.onNodeWithTag("travel-day-2").performClick().assertIsSelected()
        ui.onNodeWithTag("day-title-editor").assertDoesNotExist()
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(6)
        ui.onNodeWithText("Pantai Tanjung Pasir").assertDoesNotExist()
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 2")
        ui.onNodeWithTag("travel-days").performScrollToIndex(2)
        ui.onNodeWithTag("travel-day-3").performClick().assertIsSelected()
        ui.onAllNodesWithTag("itinerary-stop").assertCountEquals(0)
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 3")
        ui.onNodeWithTag("itinerary-visibility").assertTextEquals("Publik")
        capture("published-empty-day")
        ui.onNodeWithText("Kelola publikasi").assertIsEnabled()
        ui.onNodeWithText("Tautan berbagi").performScrollTo()
        ui.onNodeWithText("Judul, deskripsi & sampul").assertDoesNotExist()
        ui.onNodeWithText("Nama hari perjalanan").assertDoesNotExist()
        ui.onRoot().captureToImage()
        capture("published-actions")
        ui.onNodeWithTag("itinerary-edit-button").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodes(hasSetTextAction() and hasText("Deskripsi di editor")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasSetTextAction() and hasText("Rencana baru")).assertExists()
        capture("published-editor")
        back()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("itinerary-visibility").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("itinerary-visibility").assertTextEquals("Publik")
        assertEquals(detail, f.base.plan)
        assertEquals(0, f.base.publicationCalls.get())
    }

    @Test fun privateSingleDayUsesVisitCardsAndKeepsVisitsWhenAddingAndRemovingAnEmptyDay() {
        val photos = ui.activity.getExternalFilesDir("draft-bali")
        val urls = listOf("kawi", "tirta").mapNotNull { id ->
            photos?.resolve("$id.webp")?.takeIf { it.isFile }?.let { id to it.absolutePath }
        }.toMap()
        val stops = listOf(
            OwnedStop("a", "kawi", "Gunung Kawi Tampaksiring", 1, 0, durationMinutes = 90, arriveTime = "09:00"),
            OwnedStop("b", "tirta", "Pura Tirta Empul", 1, 1, arriveTime = "11:00"),
        )
        val original = f.base.plan
        f.base.plan = OwnedItineraryDetail(original.itinerary.copy(title = "kunjungi bali", description = "",
            days = 1, stops = 2, visibility = "private", coverUrl = null, previewUrls = emptyList()),
            stops, spotCoverUrls = urls)
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        val one = ui.onNodeWithTag("travel-day-1")
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-1").fetchSemanticsNodes().isNotEmpty() }
        one.assertIsSelected()
        assertEquals(ui.onNodeWithTag("travel-days").fetchSemanticsNode().boundsInRoot.width,
            one.fetchSemanticsNode().boundsInRoot.width, 1f)
        ui.onNodeWithTag("itinerary-summary").assertTextEquals("1 hari · 2 tempat")
        ui.onNodeWithText("Hapus Hari 1").assertDoesNotExist()
        ui.onNodeWithText("09.00 · 90 menit").assertExists()
        ui.onNodeWithText("11.00 · Durasi belum diisi").assertExists()
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 1")
        ui.onNodeWithText("Atur urutan").assertExists()
        if (urls.isNotEmpty()) ui.onNodeWithTag("itinerary-cover").assertExists()
        ui.onRoot().captureToImage()
        capture("private-one-day")
        ui.onNodeWithTag("travel-add-day").performClick()
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-2").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("travel-day-2").assertIsSelected()
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 2")
        capture("private-added-day")
        ui.onNodeWithText("Hapus Hari 2").performClick()
        ui.onNodeWithTag("travel-remove-confirm").assertIsEnabled().performClick()
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-2").fetchSemanticsNodes().isEmpty() &&
            ui.onAllNodesWithTag("travel-day-1").fetchSemanticsNodes().isNotEmpty() }
        one.assertIsSelected()
        ui.onNodeWithText("Hapus Hari 1").assertDoesNotExist()
        assertEquals(stops, f.base.plan.stops)
        assertTrue(f.base.plan.dayTitles.isEmpty())
        assertEquals(0, f.base.publicationCalls.get())
        ui.onNodeWithTag("itinerary-create-public").assertIsEnabled()
        ui.onNodeWithText("Tautan berbagi").performScrollTo()
        ui.onNodeWithText("Judul, deskripsi & sampul").assertDoesNotExist()
        ui.onNodeWithText("Nama hari perjalanan").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-edit-info").assertHasClickAction()
        // A compact, coverless plan may already fit. Both controls scroll with the header.
        assertEquals(ui.onNodeWithTag("itinerary-back").isDisplayed(),
            ui.onNodeWithTag("itinerary-edit-button").isDisplayed())
        if (urls.isNotEmpty()) ui.onNodeWithTag("itinerary-back").assertIsNotDisplayed()
        capture("private-one-day-actions")
        ui.onNodeWithTag("itinerary-back").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-list").assertExists()
    }

    @Test fun untitledPrivateDaysUseTheScheduleWhenSummaryCountsAndPhotosAreMissing() {
        val stops = listOf(
            OwnedStop("a", "west", "Gerbang barat", 1, 0, arriveTime = "08:00", note = "Catatan pribadi pertama"),
            OwnedStop("b", "east", "Gerbang timur", 3, 0, arriveTime = "11:00", durationMinutes = 0),
        )
        f.base.plan = OwnedItineraryDetail(f.base.plan.itinerary.copy(days = 0, stops = 0, visibility = "private"),
            stops, dayTitles = emptyMap())
        launch(dark = true)
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performClick()
        ui.waitUntil(12_000) { ui.onAllNodesWithTag("travel-day-1").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("itinerary-summary").assertTextEquals("3 hari · 2 tempat")
        ui.onNodeWithTag("itinerary-cover").assertDoesNotExist()
        ui.onNodeWithText("Catatan pribadi pertama", substring = true).assertExists()
        capture("private-three-days")
        ui.onNodeWithTag("travel-days").performScrollToIndex(2)
        ui.onNodeWithTag("travel-day-3").performClick().assertIsSelected()
        ui.onNodeWithText("Catatan pribadi pertama", substring = true).assertDoesNotExist()
        ui.onNodeWithText("11.00 · 0 menit").assertExists()
        ui.onNodeWithTag("travel-add-spot").assertTextEquals("Tambah Spot ke hari 3")
        capture("private-three-days-last")
        assertEquals(0, f.base.publicationCalls.get())
    }

    @Test fun privateTwoDayCardsFillTheRowAndSelectOnlyTheirVisits() {
        val original = f.base.plan
        val stops = listOf(
            OwnedStop("one", "arch", "Lorong Pintu Lengkung", 1, 0,
                note = "Coba lihat pintu berikutnya dari tengah lorong.", durationMinutes = 30, arriveTime = "09:00"),
            OwnedStop("two", "garden", "Halaman Taman Sari", 1, 1,
                note = "Bawa buku sketsa kecil untuk menggambar siluet dedaunan.", durationMinutes = 30, arriveTime = "10:15"),
            OwnedStop("three", "gate", "Gerbang Taman Sari", 2, 0, durationMinutes = 30, arriveTime = "10:00"),
        )
        val photos = ui.activity.getExternalFilesDir("draft-photos")
        fun photo(key: String) = photos?.resolve("$key.jpg")?.takeIf { it.isFile }?.absolutePath
        f.planSpots = stops.associate { it.spotId to f.spot.copy(id = it.spotId, title = it.label, coverUrl = photo(it.spotId)) }
        f.base.plan = original.copy(itinerary = original.itinerary.copy(
            title = "Rencana ke Lorong Pintu Lengkung", days = 2, stops = 3, coverUrl = photo("arch")),
            stops = stops, dayTitles = mapOf(1 to "Taman Sari", 2 to "Sekitar Yogyakarta"))
        launch(dark = true)
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("travel-day-2").fetchSemanticsNodes().isNotEmpty() }
        val rail = ui.onNodeWithTag("travel-days").fetchSemanticsNode().boundsInRoot
        val first = ui.onNodeWithTag("travel-day-1").assertIsSelected().fetchSemanticsNode().boundsInRoot
        val next = ui.onNodeWithTag("travel-day-2")
        val second = next.fetchSemanticsNode().boundsInRoot
        assertEquals(first.width, second.width, 1f)
        assertEquals(rail.left, first.left, 1f)
        assertEquals(rail.right, second.right, 1f)
        val density = ui.density.density
        val width = ui.onRoot().fetchSemanticsNode().boundsInRoot.width / density
        val compact = width <= 365f
        val margin = if (compact) 13f else 20f
        assertEquals(margin, rail.left / density, 1f)
        assertEquals((width - margin * 2 - 8) / 2, first.width / density, 1f)
        assertEquals(if (compact) 59f else 61f, first.height / density, 1f)
        assertEquals(8f, (second.left - first.right) / density, 1f)
        if (photo("arch") != null) {
            val cover = ui.onNodeWithTag("itinerary-cover").fetchSemanticsNode().boundsInRoot
            assertEquals(if (compact) 242f else 292f, cover.height / density, 1f)
        }
        val firstTitle = ui.onNodeWithText(stops[0].label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(if (compact) 100f else 127f, firstTitle.left / density, 1f)
        ui.onNodeWithText(stops[1].label).assertExists()
        ui.onRoot().captureToImage()
        capture("private-two-day-one")
        next.performClick()
        next.assertIsSelected()
        ui.onNodeWithText(stops[2].label).assertExists()
        ui.onNodeWithText(stops[1].label).assertDoesNotExist()
        capture("private-two-day-two")
        ui.onNodeWithTag("travel-day-1").performClick().assertIsSelected()
        ui.onNodeWithText(stops[0].label).assertExists()
        ui.onNodeWithText(stops[1].label).assertExists()
        ui.onNodeWithText(stops[2].label).assertDoesNotExist()
        capture("private-two-day-return")
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.unexpectedWrites.get())
    }

    private fun openHiddenFromMyItineraries() {
        f.hiddenPublication = true
        f.base.plan = f.base.plan.copy(itinerary = f.base.plan.itinerary.copy(visibility = "public"))
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.base.plan.itinerary.title).performScrollTo().performClick()
        ui.onNodeWithText("Kelola publikasi").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("publication-hidden").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("publication-preview-reader").assertDoesNotExist()
        ui.onNodeWithTag("publication-open").assertDoesNotExist()
        ui.onNodeWithTag("publication-submit").assertDoesNotExist()
    }

    @Test fun hiddenOwnerPreviewShowsOnlyThisDecisionAndOpensAppealWithoutSending() {
        val decision = f.action.copy(reason = ItineraryReportReason.SPAM.wire, appealAvailable = true)
        f.actionsResult = CatalogResult.Ready(listOf(
            f.action.copy(id = "other-action", itineraryId = "other-plan", appealAvailable = true),
            decision,
        ))
        openHiddenFromMyItineraries()
        val button = ui.onNodeWithTag("appeal-start-${f.actionId}")
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("appeal-start-${f.actionId}").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Spam atau informasi menyesatkan", substring = true).assertExists()
        ui.onNodeWithText("Kategori alasan: Privasi", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("appeal-start-other-action").assertDoesNotExist()
        button.performScrollTo().assertIsEnabled()
        capture("owner-hidden-reason")
        button.performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("appeal-reason").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("appeal-send").assertIsNotEnabled()
        capture("owner-hidden-appeal")
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.unexpectedWrites.get())
        assertEquals(0, f.base.ackCalls.get())
    }

    @Test fun hiddenOwnerWithPendingAppealShowsStatusAndKeepsPrivateDraft() {
        f.actionsResult = CatalogResult.Ready(listOf(f.action.copy(appealAvailable = true,
            appeal = TravelerAppeal("review", f.actionId, AppealStatus.UNDER_REVIEW, "2026-11-09T00:00:00Z", null))))
        openHiddenFromMyItineraries()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Banding sedang ditinjau", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Ajukan banding").assertDoesNotExist()
        ui.onNodeWithText("Kategori alasan: Privasi", substring = true).assertExists()
        capture("owner-hidden-review")
        ui.onNodeWithTag("publication-draft").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("itinerary-title").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, f.unexpectedWrites.get())
    }

    @Test fun missingOwnerDecisionNeverOffersAnAppealForAnotherPlan() {
        f.actionsResult = CatalogResult.Ready(listOf(f.action.copy(itineraryId = "other-plan", appealAvailable = true)))
        openHiddenFromMyItineraries()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("publication-decision").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Ajukan banding").assertDoesNotExist()
        ui.onNodeWithText("Kategori alasan", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("publication-draft").assertIsEnabled()
        assertEquals(0, f.unexpectedWrites.get())
    }

    @Test fun currentHideRequiresExplicitDraftChoiceAndBackRetainsTheDecision() {
        f.hiddenPublication = true
        launch()
        openNotification()
        readyOwner()
        ui.onNodeWithTag("owner-moderation-open-${f.actionId}").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("publication-decision").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("publication-submit").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-title").assertDoesNotExist()
        ui.onNodeWithTag("publication-draft").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("itinerary-title").fetchSemanticsNodes().isNotEmpty() }
        back()
        readyOwner()
        assertEquals(1, f.base.ackCalls.get())
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.unexpectedWrites.get())
    }
    @Test fun appealReceiptMatchesConfirmedDecisionAndCannotSendTwice() {
        f.actionsResult = CatalogResult.Ready(listOf(f.action.copy(appealAvailable = true)))
        val writes = java.util.concurrent.atomic.AtomicInteger()
        f.appealResponse = { id ->
            assertEquals(f.actionId, id)
            writes.incrementAndGet()
            CatalogResult.Ready(TravelerAppeal("accepted", id, AppealStatus.SUBMITTED, "2026-11-08T00:00:00Z", null))
        }
        launch(); openNotification(); readyOwner()
        ui.onNodeWithTag("appeal-start-${f.actionId}").performScrollTo().performClick()
        ui.onNodeWithTag("appeal-reason").performTextInput("Mohon periksa kembali keputusan ini.")
        ui.onNodeWithTag("appeal-send").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("appeal-settings").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Banding diajukan").assertIsDisplayed()
        ui.onNodeWithText("Banding sedang ditinjau").assertDoesNotExist()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        readyOwner()
        ui.onNodeWithTag("appeal-start-${f.actionId}").assertDoesNotExist()
        ui.onNodeWithTag("appeal-settings").assertDoesNotExist()
        assertEquals(1, writes.get())
    }

    @Test fun appealInboxDisplaysItsAuthoritativeStateAndCheckIsReadOnly() {
        f.notification = f.notice.copy(kind = "itinerary.appeal_decided")
        f.actionsResult = CatalogResult.Ready(listOf(f.action.copy(appeal = TravelerAppeal("appeal", f.actionId, AppealStatus.UNDER_REVIEW, "2026-11-08T00:00:00Z", null))))
        launch(); openNotification(); readyOwner(); ui.onNodeWithText("Banding sedang ditinjau").assertExists(); capture("appeal-status")
        ui.onNodeWithTag("owner-moderation-check-${f.actionId}").performClick(); readyOwner()
        assertEquals(1, f.base.ackCalls.get()); assertEquals(0, f.unexpectedWrites.get())
    }
    @Test fun loadingAndFailedOwnerReadsDoNotAckAndRetryWaitsForVisibleStatus() {
        val gate = CompletableDeferred<Unit>(); f.beforeActions = { gate.await() }
        launch(); openNotification(); ui.waitUntil(5_000) { f.reads.contains("owner-actions") }
        assertEquals(0, f.base.ackCalls.get()); capture("moderation-loading")
        f.actionsResult = CatalogResult.NetworkError; gate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, f.base.ackCalls.get()); capture("moderation-error")
        f.actionsResult = CatalogResult.Ready(listOf(f.action)); ui.onNodeWithText("Coba lagi").performClick(); readyOwner()
    }
    @Test fun deniedOwnerProjectionDoesNotAcknowledgeOrExposeStatus() {
        f.actionsResult = CatalogResult.HttpError(403); launch(); openNotification()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Kembali ke notifikasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("owner-moderation-status-${f.actionId}").assertDoesNotExist(); capture("moderation-denied")
        assertEquals(0, f.base.ackCalls.get()); ui.onNodeWithText("Kembali ke notifikasi").performClick()
        ui.onNodeWithTag("notification-inbox").assertExists(); assertEquals(0, f.unexpectedWrites.get())
    }
    @Test fun nullAndUnsafeTargetsNeverOpenTheOwnerProjectionOrAcknowledge() {
        f.notification = f.notice.copy(targetUrl = null); launch(); openNotification()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Detail notifikasi").fetchSemanticsNodes().isNotEmpty() }
        assertFalse(f.reads.contains("owner-actions")); assertEquals(0, f.base.ackCalls.get()); back()
        f.notification = f.notice.copy(targetUrl = "https://fixture.invalid/me/itinerary-moderation")
        ui.onNodeWithTag("notification-card-${f.base.inboxId}").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Notifikasi tidak tersedia").fetchSemanticsNodes().isNotEmpty() }
        capture("unsafe-target"); assertFalse(f.reads.contains("owner-actions")); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun actorChangeDuringLoadingDoesNotRestoreTheOwnerPageOrAcknowledge() {
        val gate = CompletableDeferred<Unit>(); f.beforeActions = { gate.await() }; launch(); openNotification()
        ui.waitUntil(5_000) { f.reads.contains("owner-actions") }
        ui.runOnIdle { f.base.identityState.value = TravelerIdentityView(generation = 2) }; gate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Selamat datang kembali").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("owner-moderation").assertDoesNotExist(); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun englishStatusAt130And200PercentKeepsThePinnedToolbarAndReadTargets() {
        f.notification = f.notice.copy(kind = "itinerary.appeal_decided")
        f.actionsResult = CatalogResult.Ready(listOf(f.action.copy(appeal = TravelerAppeal("appeal", f.actionId, AppealStatus.UPHELD, "2026-11-08T00:00:00Z", null))))
        launch("en"); openNotification(); readyOwner(); ui.runOnUiThread { scale.floatValue = 1.3f }; ui.waitForIdle()
        ui.onNodeWithText("Decision upheld").assertExists(); capture("moderation-en-font130")
        ui.runOnUiThread { scale.floatValue = 2f }; ui.waitForIdle()
        val top = ui.onNodeWithTag("traveler-top-bar").getUnclippedBoundsInRoot().top
        ui.onNodeWithTag("owner-moderation-check-${f.actionId}").performScrollTo().assertHeightIsAtLeast(48.dp).performClick(); readyOwner()
        assertEquals(top, ui.onNodeWithTag("traveler-top-bar").getUnclippedBoundsInRoot().top); capture("moderation-en-font200")
        assertEquals(1, f.base.ackCalls.get()); assertEquals(0, f.unexpectedWrites.get())
    }
}
