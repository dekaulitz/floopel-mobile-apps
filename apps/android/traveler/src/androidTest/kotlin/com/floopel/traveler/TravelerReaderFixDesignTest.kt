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
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerReaderFixDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val stop = PublicItineraryStop("first-stop", f.spot, 1, 1, null, null, 0, null, null)
    private val plan = f.base.curatedPlan.copy(isCurated = true, itineraryStops = listOf(stop), commentCount = 5)
    private val article = f.article.copy(bodyHtml = "<p>Isi artikel simulasi yang dibaca dari API.</p>", commentCount = 3,
        locations = listOf(LocationReference(f.location.id, "Magelang", f.location.slug, "city")),
        related = listOf(f.spot, f.location), story = StoryMetadata(null, null, 5, listOf("Budaya")))
    private val commentReads = CopyOnWriteArrayList<Pair<CommentTarget, String>>()
    private val reports = CopyOnWriteArrayList<Pair<ItineraryReportReason, String>>()
    @Volatile private var publicTrip = f.base.openTrip.copy(viewer = OpenTripViewer.VISITOR, canApply = true, applyUnavailableReason = null,
        registrationOpensAt = kotlin.time.Instant.parse("2026-11-01T02:00:00Z"), registrationClosesAt = kotlin.time.Instant.parse("2026-11-12T11:00:00Z"))
    private val catalog = object : TravelerCatalog by f.runtime.catalog {
        override suspend fun searchLocations(query: String, locale: String) = CatalogResult.Ready(listOf(f.location).filter { it.title.contains(query, true) })
        override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int) = CatalogResult.Ready(CatalogPage(listOf(plan), 1, 1))
        override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> = when (item.kind) {
            CatalogKind.ITINERARY -> CatalogResult.Ready(plan)
            CatalogKind.STORY -> CatalogResult.Ready(article)
            else -> f.runtime.catalog.detail(item, locale)
        }
        override suspend fun stories(locale: String, type: StoryType?, perPage: Int) = CatalogResult.Ready(listOf(article))
    }
    private val comments = object : TravelerCommentRepository by requireNotNull(f.runtime.comments) {
        override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?): CatalogResult<CommentPage> {
            commentReads += target to id; return CatalogResult.Ready(CommentPage(emptyList(), null))
        }
    }
    private val moderation = object : TravelerModerationRepository {
        override suspend fun itineraryPreview(id: String) = CatalogResult.Ready(ItineraryReportPreview(id, plan.title, "", 1))
        override suspend fun itineraryReport(id: String, reason: ItineraryReportReason, details: String, key: String): CatalogResult<ReportReceipt> {
            reports += reason to details; return CatalogResult.Ready(ReportReceipt("receipt", "submitted"))
        }
        override suspend fun catalogReport(target: CatalogReportTarget, id: String, reason: CatalogReportReason, details: String, key: String): CatalogResult<ReportReceipt> = CatalogResult.InvalidResponse
        override suspend fun actions(): CatalogResult<List<OwnerModerationAction>> = CatalogResult.Ready(emptyList())
        override suspend fun appeal(actionId: String): CatalogResult<TravelerAppeal> = CatalogResult.InvalidResponse
        override suspend fun submitAppeal(actionId: String, reason: String, key: String): CatalogResult<TravelerAppeal> = CatalogResult.InvalidResponse
    }
    private val trips = object : TravelerTripRepository by f.runtime.trips {
        override suspend fun openTrip(id: String) = CatalogResult.Ready(publicTrip)
        override suspend fun members(tripId: String) = CatalogResult.Ready(listOf(
            TripMember("organizer", "traveler_simulasi", "Pengelola Simulasi", TripRole.ORGANIZER, true),
            TripMember("participant", "teman_simulasi", "Teman Simulasi", TripRole.PARTICIPANT, true)))
    }
    private val public = object : TravelerPublicRepository by f.runtime.publicContent {
        override suspend fun itinerary(slug: String) = CatalogResult.Ready(f.base.publicSnapshot.copy(stops = listOf(stop,
            stop.copy(id = "last-stop", day = 2)), commentCount = 7, dayCount = 2))
    }
    private val runtime = f.runtime.let { r -> TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips, r.notifications,
        r.account, r.legal, r.registration, public, r.savedSpots, r.questGroups, r.newOperationKey, r.startup, comments = comments, moderation = moderation) }
    private fun launch() {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent { TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-content").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun capture(name: String) {
        ui.waitForIdle(); val file = ui.activity.getExternalFilesDir("audit-fixes")!!.resolve("$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    @Test fun curatedReaderCommentsAndReportMenuReachTheActualItineraryContracts() {
        launch(); ui.onNodeWithTag("navigation-community").performClick(); ui.onNodeWithText("Curated Trip").performClick()
        ui.onNodeWithTag("curated-plan-action").performScrollTo().performClick()
        ui.onNodeWithTag("reader-comments").performScrollTo().assertTextEquals("5 komentar").performClick()
        ui.waitUntil(5_000) { commentReads.isNotEmpty() }
        ui.onNodeWithTag("spot-comments-sheet").assertExists(); assertEquals(CommentTarget.ITINERARY to plan.id, commentReads.last())
        ui.onNodeWithContentDescription("Tutup komentar").performClick()
        ui.onNodeWithTag("reader-options").performClick(); ui.onNodeWithText("Laporkan itinerary").performClick()
        ui.onNodeWithText("Panduan tidak aman").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-report-details").performTextInput("Rincian laporan simulasi")
        val detailBounds = ui.onNodeWithTag("itinerary-report-details").fetchSemanticsNode().boundsInRoot
        assertTrue(detailBounds.height >= 112 * ui.activity.resources.displayMetrics.density - 1)
        capture("itinerary-report-review")
        ui.onNodeWithTag("itinerary-report-send").performScrollTo().performClick()
        ui.onNodeWithText("Laporan diterima").assertExists(); assertEquals(listOf(ItineraryReportReason.UNSAFE to "Rincian laporan simulasi"), reports.toList())
    }
    @Test fun articleUsesItsOwnToolbar184DpCoverMetadataCommentsAndRelatedHeadings() {
        launch(); ui.onNodeWithTag("home-content").performScrollToKey("articles")
        ui.onNodeWithTag("home-article-${article.id}").performClick()
        ui.onNodeWithTag("traveler-top-bar").assert(hasAnyDescendant(hasText("Artikel")))
        val cover = ui.onNodeWithTag("article-cover").fetchSemanticsNode().boundsInRoot
        assertEquals(184 * ui.activity.resources.displayMetrics.density, cover.height, 1f)
        ui.onNodeWithText("Magelang · 5 menit baca · 3 komentar").assertExists()
        ui.onNodeWithTag("reader-comments").performScrollTo().performClick()
        ui.waitUntil(5_000) { commentReads.isNotEmpty() }
        assertEquals(CommentTarget.CONTENT to article.id, commentReads.last()); ui.onNodeWithContentDescription("Tutup komentar").performClick()
        ui.onNodeWithTag("article-content").performScrollToNode(hasText("Lokasi terkait"))
        capture("article-related")
    }
    @Test fun publicReaderKeepsTheCopyFooterPinnedWhileScrollingDailyPlaces() {
        launch(); ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithText("Lihat itinerary").onFirst().performScrollTo().performClick()
        ui.onNodeWithTag("reader-comments").performScrollTo().assertTextEquals("7 komentar")
        val before = ui.onNodeWithTag("public-itinerary-action").fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag("public-itinerary-content").performScrollToNode(hasText("Hari 2"))
        assertEquals(before, ui.onNodeWithTag("public-itinerary-action").fetchSemanticsNode().boundsInRoot); capture("public-itinerary-days")
        assertEquals(0, f.base.cloneCalls.get())
    }
    @Test fun ownedTripCardOpens168DpHeroWithOrganizerCapacityAndInlineMembers() {
        launch(); ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-trip-${f.base.trip.id}").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
        val hero = ui.onNodeWithTag("trip-reader-cover").fetchSemanticsNode().boundsInRoot
        assertEquals(hero.width / com.floopel.feature.traveler.domain.model.TripBannerPolicy.AspectRatio, hero.height, 1f)
        ui.onNodeWithText("Pengelola Simulasi · Pengelola").assertExists()
        ui.onNodeWithText("Teman Simulasi · Peserta").performScrollTo().assertIsDisplayed(); capture("trip-members")
    }
    @Test fun calendarSelectionKeepsTheUnsavedTripNameAndDatesWhenReturningToTheForm() {
        launch(); ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-action-${f.base.planId}").performScrollTo().performClick()
        ui.onNodeWithText("Buat Trip dari itinerary").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("Nama Trip")).performTextInput("Trip kalender simulasi")
        ui.onNode(hasClickAction() and hasText("Pilih tanggal mulai dan selesai", substring = true)).performScrollTo().performClick()
        val first = LocalDate.now(java.time.ZoneId.of("Asia/Jakarta")); val last = first.plusDays(1)
        ui.onNodeWithTag("trip-date-$first").performClick()
        if (first.month != last.month) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("trip-date-$last").performClick()
        capture("trip-calendar")
        ui.onNodeWithTag("trip-dates-confirm").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("Trip kalender simulasi")).assertExists()
        ui.onNode(hasClickAction() and hasText("Pilih tanggal mulai dan selesai", substring = true)).performScrollTo().performClick()
        ui.onNodeWithTag("trip-dates-confirm").assertIsEnabled(); back()
        ui.onNode(hasSetTextAction() and hasText("Trip kalender simulasi")).assertExists(); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun openTripShowsTheLocalRegistrationWindowAndUsesServerAdmissionInsteadOfThePhoneClock() {
        launch(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Pendaftaran dibuka")))
        ui.onNode(hasText("1 Nov 2026, 09.00", substring = true)).assertExists()
        ui.onNodeWithText("2026-11-01T02:00:00Z").assertDoesNotExist()
        val hero = ui.onNodeWithTag("open-trip-cover").fetchSemanticsNode().boundsInRoot
        assertEquals(hero.width / com.floopel.feature.traveler.domain.model.TripBannerPolicy.AspectRatio, hero.height, 1f)
        ui.onNodeWithTag("trip-application-open-form").performScrollTo().assertIsEnabled(); capture("open-trip-registration")
        back(); publicTrip = publicTrip.copy(canApply = false, applyUnavailableReason = "full", participantCount = 5, remainingParticipants = 0)
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Kuota peserta penuh")))
        ui.onNodeWithTag("trip-application-open-form").performScrollTo().assertIsNotEnabled()
    }
    @Test fun discoveryLocationPickerAppliesTheRealLocationAndCancelingTheCalendarPreservesItsScope() {
        launch(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("discovery-location-filter").performClick()
        ui.onNodeWithTag("discovery-location-query").performTextInput("Magelang")
        val result = hasText("Magelang") and hasClickAction() and !hasSetTextAction()
        ui.waitUntil(5_000) { ui.onAllNodes(result).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(result).performClick()
        ui.onNodeWithTag("discovery-location-filter").assertTextEquals("Magelang")
        ui.onNodeWithTag("discovery-date-filter").performClick()
        ui.onNodeWithTag("discovery-date-headline").assertTextEquals("Semua tanggal")
        ui.onNodeWithTag("discovery-date-calendar").assertIsDisplayed(); capture("open-trip-date-filter")
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("discovery-location-filter").assertTextEquals("Magelang")
        ui.onNodeWithTag("traveler-navigation").assertIsDisplayed()
    }
}
