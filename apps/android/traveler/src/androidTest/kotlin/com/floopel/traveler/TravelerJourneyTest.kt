package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.CoverProcessing
import com.floopel.feature.traveler.domain.model.QuestActivityKind
import com.floopel.feature.traveler.domain.model.TripMemberCapabilities
import com.floopel.feature.traveler.domain.model.TripVisibility
import kotlin.time.Instant
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Native Compose interaction tests with explicit domain doubles; no backend/provider success is implied. */
@RunWith(AndroidJUnit4::class)
class TravelerJourneyTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var fixture: TravelerFixture
    private var sharedText: String? = null
    @Before fun launch() {
        fixture = TravelerFixture()
        ui.setContent { IndonesianTestContent { TravelerApp(fixture.runtime, { sharedText = it }, publicWebOrigin = "https://traveler.example.test",
            backHandler = { enabled, back -> BackHandler(enabled, back) }) } }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("navigation-community").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openPlan() {
        ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText("Rencana budaya simulasi").performClick()
        ui.onNodeWithTag("itinerary-title").assertTextEquals("Rencana budaya simulasi")
    }

    @Test fun communitySearchKeepsItsGeometryAcrossAllTabsAndTheOpenTripCatalog() {
        ui.onAllNodesWithText("Community").onLast().performClick()
        val publicSearch = ui.onNodeWithTag("catalog-search").fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(48f * density, publicSearch.height, 1f)
        capture("community-public-search")
        ui.onNodeWithText("Kurasi Floopel").performClick()
        val curatedSearch = ui.onNodeWithTag("catalog-search").fetchSemanticsNode().boundsInRoot
        assertEquals(publicSearch, curatedSearch)
        capture("community-curated-search")
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-catalog-action").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("market-week").assertExists()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().assert(hasText("Jelajah Magelang bersama"))
        ui.onNodeWithTag("trip-catalog-schedule", useUnmergedTree = true).assertExists()
        ui.onNodeWithTag("community-trip-share").assertDoesNotExist()
        capture("open-trip-card")
        ui.onNodeWithTag("trip-catalog-action").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("open-trip-share").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("trip-report").assertDoesNotExist()
        val share = ui.onNodeWithTag("open-trip-share").fetchSemanticsNode().boundsInRoot
        assertEquals(20f * density, ui.activity.resources.displayMetrics.widthPixels - share.right, 1f)
        ui.onNodeWithTag("open-trip-share").performClick()
        assertTrue(sharedText.orEmpty().contains("Jelajah Magelang bersama"))
        assertTrue(sharedText.orEmpty().contains("14–16 Nov 2026"))
        assertTrue(sharedText.orEmpty().contains("https://traveler.example.test/id/open-trips/" + fixture.tripId))
    }

    @Test fun curatedCardUsesItsOwnPublicationLayoutAndFullWidthActions() {
        ui.onAllNodesWithText("Community").onLast().performClick()
        ui.onNodeWithText("Curated Trip").performClick()
        ui.onNodeWithText("Dikurasi Floopel").assertExists()
        ui.onNodeWithTag("curated-plan-copy").performScrollTo()
        val view = ui.onNodeWithTag("curated-plan-action").fetchSemanticsNode().boundsInRoot
        val copy = ui.onNodeWithTag("curated-plan-copy").fetchSemanticsNode().boundsInRoot
        assertEquals(view.width, copy.width, 1f)
        assertEquals(view.height, copy.height, 1f)
        capture("community-curated-actions")
        ui.onNodeWithTag("curated-plan-copy").performClick()
        ui.waitUntil(5_000) { fixture.cloneCalls.get() == 1 }
        assertEquals(fixture.curatedPlan.id, fixture.lastCloneId)
        ui.onNodeWithTag("itinerary-title").assertExists()
    }

    @Test fun publicCardKeepsCopyInThePublicationMenu() {
        ui.onAllNodesWithText("Community").onLast().performClick()
        val navigationBefore = ui.onNodeWithTag("traveler-navigation").fetchSemanticsNode().boundsInRoot
        val card = ui.onNodeWithTag("public-plan-action").performScrollTo().fetchSemanticsNode().boundsInRoot
        assertTrue(card.height >= 184f * ui.activity.resources.displayMetrics.density - 1f)
        ui.onNodeWithTag("public-plan-copy").assertDoesNotExist()
        assertEquals(navigationBefore, ui.onNodeWithTag("traveler-navigation").fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithTag("community-card-options-${fixture.publicPlan.id}").performScrollTo().performClick()
        ui.onNodeWithTag("public-plan-copy").assertIsDisplayed().performClick()
        ui.waitUntil(5_000) { fixture.cloneCalls.get() == 1 }
        ui.onNodeWithTag("itinerary-title").assertExists()
        assertEquals(fixture.publicPlan.id, fixture.lastCloneId)
    }

    @Test fun profilePublicationKeepsItsOwnCardWhenFeedCopyIsAllowed() {
        ui.onAllNodesWithText("Community").onLast().performClick()
        ui.onNodeWithText("Arif Simulasi").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("profile-itinerary-second-public-plan").fetchSemanticsNodes().size == 1 }
        ui.onNodeWithTag("public-plan-action").assertDoesNotExist()
        ui.onNodeWithTag("public-plan-copy").assertDoesNotExist()
        ui.onNodeWithText(fixture.publicPlan.description).assertDoesNotExist()
        ui.onNodeWithTag("profile-itinerary-public-plan").assertIsDisplayed()
        capture("public-profile-itinerary-card")
        ui.onNodeWithTag("profile-itinerary-public-plan").performClick()
        ui.onNodeWithText(fixture.publicPlan.title).assertExists()
        assertEquals(0, fixture.cloneCalls.get())
    }

    @Test fun coversUseViewportWidthAndTitleKeepsItsOwnGutter() {
        fixture.plan = fixture.plan.copy(itinerary = fixture.plan.itinerary.copy(coverUrl = "https://fixture.invalid/cover.jpg"))
        openPlan()
        val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
        val cover = ui.onNodeWithTag("itinerary-cover").fetchSemanticsNode().boundsInRoot
        val title = ui.onNodeWithTag("itinerary-title").fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(viewport.left, cover.left, 1f)
        assertEquals(viewport.width, cover.width, 1f)
        assertEquals(20f * density, title.left - cover.left, 2f)
        capture("itinerary-builder")
    }

    @Test fun emptyPlanCannotEnterPublication() {
        ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText("Buat itinerary").performClick()
        ui.onNode(hasSetTextAction() and hasText("Judul itinerary")).performTextInput("Rencana kosong simulasi")
        ui.onAllNodesWithText("Buat itinerary").onLast().performClick()
        ui.waitUntil(5_000) { fixture.createCalls.get() == 1 }
        ui.onNodeWithText("Tinjau publikasi").performScrollTo().assertIsNotEnabled()
        assertEquals(0, fixture.publicationCalls.get())
        capture("empty-plan-guard")
    }

    @Test fun confirmedPublicTripRecoveryKeepsItsTypeAndRegistrationWindow() {
        val opens = Instant.parse("2026-11-07T01:00:00Z")
        val closes = Instant.parse("2026-11-13T01:00:00Z")
        fixture.trip = fixture.trip.copy(capabilities = TripMemberCapabilities(TripVisibility.PUBLIC, opens, closes, 5, 5, true, null, true))
        fixture.pendingCreatedTrip = fixture.trip
        openPlan()
        ui.onNodeWithText("Buat Trip dari itinerary").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Trip ini sudah dibuat. Lanjutkan tanpa membuat Trip kedua.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("trip-kind-value").performScrollTo().assertTextEquals("Publik · Pengajuan bergabung")
        ui.onNodeWithTag("trip-kind-open").assertDoesNotExist()
        ui.onNodeWithText("Pendaftaran: 7 Nov, 08.00–13 Nov, 08.00 WIB").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(opens.toString()).assertDoesNotExist()
        ui.onNodeWithText(closes.toString()).assertDoesNotExist()
        assertEquals(0, fixture.tripCreateCalls.get())
        capture("public-trip-recovery")
    }

    @Test fun processingCoverBlocksPublishEvenAfterBothAcknowledgements() {
        fixture.coverProcessing = CoverProcessing.PROCESSING
        openPlan()
        ui.onNodeWithText("Tinjau publikasi").performScrollTo().performClick()
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().performClick()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().performClick()
        ui.onNodeWithText("Publikasikan").assertIsNotEnabled()
        assertEquals(0, fixture.publicationCalls.get())
        capture("publication-processing-guard")
    }

    @Test fun invalidArrivalIsRetainedAndZeroMinutesAreSavedAsZero() {
        openPlan()
        ui.onNodeWithText("Spot simulasi").performScrollTo().performClick()
        val arrival = ui.onNode(hasSetTextAction() and hasText("Waktu tiba"))
        arrival.performScrollTo().performTextReplacement("24:00")
        ui.onNode(hasSetTextAction() and hasText("Durasi (menit)")).performScrollTo().performTextReplacement("0")
        ui.onNodeWithText("Simpan Spot").performScrollTo().performClick()
        ui.onNodeWithText("Gunakan hari/urutan mulai 1, waktu HH:mm yang sah, dan durasi bilangan bulat minimal 0 atau kosong.").performScrollTo().assertIsDisplayed()
        arrival.performScrollTo().assertTextContains("24:00")
        capture("stop-validation")
        arrival.performTextReplacement("08:00")
        ui.onNodeWithText("Simpan Spot").performScrollTo().performClick()
        ui.waitUntil(5_000) { fixture.plan.stops.first().arriveTime == "08:00" }
        assertEquals(0, fixture.plan.stops.first().durationMinutes)
    }

    @Test fun addFeedbackReservesViewportAndReturnsToTheChosenPlan() {
        fixture.plan = fixture.plan.copy(itinerary = fixture.plan.itinerary.copy(days = 3))
        ui.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-spot-${fixture.spotId}"))
        ui.onNodeWithTag("home-spot-${fixture.spotId}").performClick()
        ui.onNodeWithText("Tambah ke itinerary").performScrollTo().performClick()
        ui.onNodeWithText("Rencana budaya simulasi").performClick()
        ui.onNodeWithTag("spot-add-day").performClick()
        ui.onNodeWithText("Hari 3").performClick()
        ui.onNodeWithTag("visit-arrival").performClick()
        ui.onNodeWithTag("travel-time-save").performClick()
        ui.onNodeWithTag("visit-arrival").assertTextContains("09.00 WIB").performClick()
        ui.onNodeWithTag("travel-time-clear").performClick()
        ui.onNodeWithTag("visit-arrival").assertTextContains("--:--").performClick()
        ui.onNodeWithTag("travel-time-save").performClick()
        ui.onNodeWithTag("spot-add-note").performTextReplacement("Bawa air")
        ui.onNodeWithTag("spot-add-day").performClick()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.onNodeWithTag("spot-add-note").assertTextContains("Bawa air")
        assertEquals(0, fixture.stopCalls.get())
        ui.onNodeWithTag("spot-confirm-plan").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(5_000) { fixture.stopCalls.get() == 1 }
        ui.onNodeWithText("Spot ditambahkan ke Rencana budaya simulasi · Hari 3").assertIsDisplayed()
        val viewport = ui.onNodeWithTag("traveler-viewport").fetchSemanticsNode().boundsInRoot
        val feedback = ui.onNodeWithTag("spot-feedback").fetchSemanticsNode().boundsInRoot
        assertTrue(viewport.bottom <= feedback.top + 1)
        capture("spot-added-footer")
        ui.onNodeWithText("Buka rencana").performClick()
        ui.onNodeWithTag("itinerary-title").assertTextEquals("Rencana budaya simulasi")
        assertEquals(3, fixture.plan.stops.last().day)
        assertEquals("09:00", fixture.plan.stops.last().arriveTime)
        assertEquals("Bawa air", fixture.plan.stops.last().note)
    }

    @Test fun removedMemberReadsOwnNoticeAndAcknowledgesOnlyTheInboxId() {
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        assertEquals(0, fixture.ackCalls.get())
        ui.onNodeWithText("Keanggotaan Trip diakhiri").performScrollTo().performClick()
        ui.onNodeWithText("Keanggotaanmu telah diakhiri").assertIsDisplayed()
        ui.onNodeWithText("Kelola peserta").assertDoesNotExist()
        ui.onNodeWithText("Buka Trip").assertDoesNotExist()
        ui.waitUntil(5_000) { fixture.ackCalls.get() == 1 }
        assertEquals(fixture.inboxId, fixture.lastAcknowledged)
        assertNotEquals(fixture.noticeId, fixture.lastAcknowledged)
        ui.onNodeWithText("Permohonan disetujui").assertDoesNotExist()
        ui.onNodeWithText("Akses anggota tidak lagi tersedia.").assertIsDisplayed()
        capture("removed-member-notice")
        ui.onNodeWithText("Kembali ke Open Trip").performClick()
        ui.onNodeWithTag("market-agenda").assertIsDisplayed()
    }

    @Test fun forbiddenTargetRemainsUnread() {
        fixture.noticeResult = CatalogResult.HttpError(403)
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        ui.onNodeWithText("Keanggotaan Trip diakhiri").performScrollTo().performClick()
        ui.onNodeWithText("Halaman ini belum tersedia atau aksesmu telah berubah.").assertIsDisplayed()
        assertEquals(0, fixture.ackCalls.get())
        capture("notice-forbidden")
    }

    @Test fun uncertainGpsSubmissionOffersReadOnlyCheckWithoutAQuestionForm() {
        fixture.activityKind = QuestActivityKind.GPS
        fixture.gpsSubmissionPending = true
        ui.onAllNodesWithText("Quest").onFirst().performClick()
        ui.onNodeWithText("Jejak budaya simulasi").performClick()
        ui.onNodeWithTag("quest-take").performScrollTo().performClick()
        ui.onNodeWithText("Aktivitas 1").performScrollTo().performClick()
        ui.onNodeWithTag("quest-gps-check").performScrollTo().assertIsEnabled()
        ui.onNodeWithTag("quest-gps-submit").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        capture("gps-uncertain-check")
    }

    private fun capture(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = context.getExternalFilesDir("audit") ?: context.filesDir.resolve("audit")
        folder.mkdirs()
        folder.resolve("$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
