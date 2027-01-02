package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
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
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val stop = PublicItineraryStop("first-stop", f.spot, 1, 1, null, null, 0, null, null)
    private val plan = f.base.curatedPlan.copy(isCurated = true, itineraryStops = listOf(stop), commentCount = 5)
    private val article = f.article.copy(bodyHtml = "<p>Isi artikel simulasi yang dibaca dari API.</p>", commentCount = 3,
        locations = listOf(LocationReference(f.location.id, "Magelang", f.location.slug, "city")),
        related = listOf(f.spot, f.location), story = StoryMetadata(null, null, 5, listOf("Budaya")))
    private var withThread = false
    private var commentsFail = false
    private val commentReads = CopyOnWriteArrayList<Pair<CommentTarget, String>>()
    private val postedParents = CopyOnWriteArrayList<String?>()
    private val reports = CopyOnWriteArrayList<Pair<ItineraryReportReason, String>>()
    @Volatile private var publicTrip = f.base.openTrip.copy(viewer = OpenTripViewer.VISITOR, canApply = true, applyUnavailableReason = null,
        registrationOpensAt = kotlin.time.Instant.parse("2026-11-01T02:00:00Z"), registrationClosesAt = kotlin.time.Instant.parse("2026-11-12T11:00:00Z"))
    private val catalog = object : TravelerCatalog by f.runtime.catalog {
        override suspend fun searchLocations(query: String, locale: String) = CatalogResult.Ready(listOf(f.location).filter { it.title.contains(query, true) })
        override suspend fun curatedItineraries(query: String, locationId: String?, locale: String, page: Int, oneDayOnly: Boolean, sortByTitle: Boolean) = CatalogResult.Ready(CatalogPage(listOf(plan), 1, 1))
        override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> = when (item.kind) {
            CatalogKind.ITINERARY -> CatalogResult.Ready(plan)
            CatalogKind.STORY -> CatalogResult.Ready(article)
            else -> f.runtime.catalog.detail(item, locale)
        }
        override suspend fun stories(locale: String, type: StoryType?, perPage: Int) = CatalogResult.Ready(listOf(article))
    }
    private val comments = object : TravelerCommentRepository by requireNotNull(f.runtime.comments) {
        override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?): OperationResult<TravelerComment> {
            assertEquals(CommentTarget.ITINERARY, target)
            assertEquals(f.base.publicSnapshot.id, id)
            postedParents += parentId
            return requireNotNull(f.runtime.comments).create(target, id, body, parentId)
        }
        override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?, focusId: String?): CatalogResult<CommentPage> {
            commentReads += target to id
            if (commentsFail) return CatalogResult.NetworkError
            return if (withThread) requireNotNull(f.runtime.comments).page(target, id, cursor, parentId)
                else CatalogResult.Ready(CommentPage(emptyList(), null))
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
    private var ownPublication = false
    private val public = object : TravelerPublicRepository by f.runtime.publicContent {
        override suspend fun itinerary(slug: String) = CatalogResult.Ready(f.base.publicSnapshot.copy(
            ownerUsername = if (ownPublication) f.profile.username else f.base.publicSnapshot.ownerUsername,
            allowClone = true, stops = listOf(stop.copy(id = "last-stop", day = 3, arriveTime = "13:00"),
                stop, stop.copy(id = "middle-stop", day = 2)), commentCount = 7, dayCount = 3))
    }
    private val runtime = f.runtime.let { r -> TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips, r.notifications,
        r.account, r.legal, r.registration, public, r.savedSpots, r.questGroups, r.newOperationKey, r.startup, comments = comments, moderation = moderation) }
    private fun launch() {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent { IndonesianTestContent { TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) } }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-content").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun capture(name: String) {
        ui.waitForIdle(); val file = ui.activity.getExternalFilesDir("audit-fixes")!!.resolve("$name.png")
        val frame = when (name) {
            "itinerary-thread" -> ui.onNodeWithTag("itinerary-discussion")
            "trip-calendar" -> ui.onNode(isRoot() and hasAnyDescendant(hasTestTag("trip-calendar-months")))
            else -> ui.onRoot()
        }
        file.outputStream().use { frame.captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    @Test fun curatedDiscussionAndReportFollowTheVisitsAndReachTheItineraryContracts() {
        launch(); ui.onNodeWithTag("navigation-community").performClick(); ui.onNodeWithText("Kurasi Floopel").performClick()
        ui.onNodeWithTag("curated-plan-action").performScrollTo().performClick()
        val content = ui.onNodeWithTag("catalog-itinerary-content")
        content.performScrollToNode(hasText("Laporkan itinerary"))
        val discussion = ui.onNodeWithTag("reader-comments").assertTextEquals("Lihat diskusi")
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "5 komentar"))
        assertTrue(discussion.fetchSemanticsNode().boundsInRoot.bottom <=
            ui.onNodeWithText("Laporkan itinerary").fetchSemanticsNode().boundsInRoot.top)
        capture("curated-actions")
        discussion.performClick()
        ui.waitUntil(5_000) { commentReads.isNotEmpty() }
        ui.onNodeWithTag("itinerary-discussion").assertIsDisplayed()
        assertEquals(CommentTarget.ITINERARY to plan.id, commentReads.last())
        ui.onNodeWithTag("discussion-empty").assertIsDisplayed().assertHeightIsAtLeast(200.dp)
        ui.onNodeWithText("Belum ada komentar").assertIsDisplayed()
        ui.onNodeWithText("Jadilah yang pertama memulai diskusi.").assertIsDisplayed()
        ui.onNodeWithTag("discussion-send").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Tutup komentar").performClick()
        content.performScrollToNode(hasText("Laporkan itinerary"))
        ui.onNodeWithText("Laporkan itinerary").performClick()
        ui.onNodeWithTag("report-reason").performClick()
        ui.onNodeWithText("Panduan tidak aman").performScrollTo().performClick()
        val details = "Rincian laporan simulasi\nHari pertama\nLokasi kedua\nJalur ditutup"
        val field = ui.onNodeWithTag("itinerary-report-details")
        ui.onNodeWithTag("report-reason").assertTextContains("Alasan")
        field.assertContentDescriptionEquals("Rincian laporan (opsional)").assertTextEquals("")
        ui.onNodeWithText("Tambahkan keterangan (opsional)").assertDoesNotExist()
        field.performScrollTo().performTextInput(details)
        field.assertContentDescriptionEquals("Rincian laporan (opsional)").assertTextContains(details)
        ui.onNodeWithText("Tambahkan keterangan (opsional)").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-report-details").assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(112f))
        capture("itinerary-report-review")
        ui.onNodeWithTag("itinerary-report-send").performScrollTo().performClick()
        ui.onNodeWithText("Laporan diterima").assertExists()
        ui.onNodeWithText(plan.title).assertExists()
        ui.onNodeWithTag("itinerary-report-send").assertDoesNotExist()
        assertEquals(listOf(ItineraryReportReason.UNSAFE to details), reports.toList())
    }
    @Test fun articleHasJournalCoverBylineCommentsAndRelatedHeadings() {
        launch(); ui.onNodeWithTag("home-content").performScrollToKey("articles")
        ui.onNodeWithTag("home-article-${article.id}").performClick()
        ui.onNodeWithTag("article-back").assertHasClickAction()
        val cover = ui.onNodeWithTag("article-cover").fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag("article-coverage").assertTextContains("Magelang", substring = true)
        assertEquals(284 * ui.activity.resources.displayMetrics.density, cover.height, 1f)
        ui.onNodeWithText("CERITA FLOOPEL   /   5 MENIT").assertExists()
        ui.onNodeWithText("Penulis anonim").assertExists()
        ui.onNodeWithTag("article-published").assertDoesNotExist()
        ui.onNodeWithTag("article-content").performScrollToNode(hasTestTag("reader-comments"))
        ui.onNodeWithTag("reader-comments").performScrollTo().assertTextEquals("Lihat diskusi").performClick()
        ui.waitUntil(5_000) { commentReads.isNotEmpty() }
        assertEquals(CommentTarget.CONTENT to article.id, commentReads.last()); ui.onNodeWithContentDescription("Tutup komentar").performClick()
        ui.onNodeWithTag("article-content").performScrollToNode(hasText("Lokasi terkait"))
        capture("article-related")
    }
    private fun publicDiscussion(): SemanticsNodeInteraction {
        ui.onNodeWithTag("public-itinerary-content").performScrollToNode(hasTestTag("reader-comments"))
        return ui.onNodeWithTag("reader-comments").performScrollTo().assertTextEquals("Lihat diskusi")
    }

    @Test fun commentReportIsSeparateFromItineraryReportAndPreservesTheComposerOnReturn() {
        withThread = true
        f.reportComment = { target, reason, details, key ->
            assertEquals(f.comment.id, target)
            assertEquals(CommentReportReason.SPAM, reason)
            assertEquals("", details)
            check(key.isNotBlank())
            CatalogResult.Ready(ReportReceipt("receipt", "new"))
        }
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        publicDiscussion().performClick()
        val flag = "report-comment-${f.comment.id}"
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(flag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("spot-comment-draft").performTextInput("Draf komentar")
        ui.onNodeWithTag(flag).performClick()
        ui.onNodeWithTag("comment-report-cancel").performClick()
        ui.onNodeWithTag("spot-comment-draft").assertTextContains("Draf komentar")
        assertEquals(0, f.commentReports.get())
        ui.onNodeWithTag(flag).performClick()
        ui.onNodeWithTag("comment-report-submit").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        ui.waitUntil(8_000) { f.commentReports.get() == 1 }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("comment-report-return").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Laporan diterima").assertIsDisplayed()
        ui.onNodeWithTag("comment-report-return").performClick()
        ui.onNodeWithTag(flag).assertDoesNotExist()
        ui.onNodeWithTag("spot-comment-draft").assertTextContains("Draf komentar")
        assertEquals(1, f.commentReports.get())
        assertEquals(0, f.commentCreates.get())
        assertTrue(reports.isEmpty())
    }

    @Test fun publicReaderKeepsAuthorDiscussionAndCopyAfterDailyPlaces() {
        launch(); ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        ui.onNodeWithTag("public-itinerary-author").assertHasClickAction()
        val discussion = publicDiscussion()
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "7 komentar"))
        val copy = ui.onNodeWithTag("public-itinerary-action").fetchSemanticsNode().boundsInRoot
        val button = discussion.fetchSemanticsNode().boundsInRoot
        assertEquals(copy.width, button.width, 1f)
        assertEquals(copy.bottom + 14f * ui.activity.resources.displayMetrics.density, button.top, 1f)
        capture("public-discussion")
        discussion.performClick()
        ui.waitUntil(5_000) { commentReads.isNotEmpty() }
        assertEquals(CommentTarget.ITINERARY to f.base.publicSnapshot.id, commentReads.last())
        ui.onNodeWithContentDescription("Tutup komentar").performClick()
        val content = ui.onNodeWithTag("public-itinerary-content")
        content.performScrollToNode(hasText("Hari 2"))
        content.performScrollToNode(hasText("Hari 3"))
        content.performScrollToNode(hasText("13.00 · ${stop.spot.title}"))
        content.performScrollToNode(hasTestTag("public-itinerary-action"))
        ui.onNodeWithTag("public-itinerary-action").assertTextEquals("Salin ke itinerary saya").assertIsDisplayed()
        ui.onNodeWithTag("itinerary-back").assertIsDisplayed()
        capture("public-itinerary-days")
        content.performScrollToNode(hasTestTag("reader-options"))
        ui.onNodeWithTag("reader-options").assertTextEquals("Laporkan itinerary").assertIsEnabled()
        assertEquals(0, f.base.cloneCalls.get())
    }
    @Test fun publicationOwnerSeesManagementEvenWhenOthersCanCopy() {
        ownPublication = true
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        ui.onNodeWithTag("public-itinerary-content").performScrollToNode(hasTestTag("public-itinerary-action"))
        ui.onNodeWithTag("public-itinerary-action").assertTextEquals("Kelola publikasi").assertHasClickAction()
        publicDiscussion().assertIsDisplayed()
        ui.onNodeWithText("Salin ke itinerary saya").assertDoesNotExist()
        ui.onNodeWithTag("reader-options").assertDoesNotExist()
        ui.onNodeWithText("Laporkan itinerary").assertDoesNotExist()
        assertTrue(reports.isEmpty())
        assertEquals(0, f.base.cloneCalls.get())
    }

    @Test fun successfulCommentAndReplyClearTheComposerOnlyAfterConfirmation() {
        withThread = true
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        publicDiscussion().performClick()
        val draft = ui.onNodeWithTag("spot-comment-draft")
        val send = ui.onNodeWithTag("discussion-send")
        fun submit(body: String, expectedCount: Int) {
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            f.beforeCreateComment = { release.await() }
            draft.performTextReplacement(body)
            try {
                send.assertIsEnabled().performClick()
                ui.waitUntil(8_000) { f.commentCreates.get() == expectedCount }
                ui.onNodeWithText(if (expectedCount == 1) "Mengirim komentar…" else "Mengirim balasan…").assertIsDisplayed()
                send.assertDoesNotExist()
                ui.onNodeWithContentDescription("Tutup komentar").assertDoesNotExist()
                ui.onNodeWithContentDescription("Batalkan balasan").assertDoesNotExist()
                ui.onNodeWithTag("itinerary-discussion").performTouchInput { swipeDown() }
                back()
                ui.onNodeWithTag("itinerary-discussion").assertIsDisplayed()
            } finally {
                release.complete(Unit)
            }
            ui.waitUntil(8_000) { ui.onAllNodesWithTag("spot-comment-draft").fetchSemanticsNodes().isNotEmpty() }
            draft.assertTextContains("")
            send.assertIsNotEnabled()
        }
        submit("a".repeat(100), 1)
        ui.onNodeWithText("Balas").performScrollTo().performClick()
        val cancel = ui.onNodeWithContentDescription("Batalkan balasan")
        cancel.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        send.assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        assertTrue("Reply controls must not overlap", cancel.fetchSemanticsNode().boundsInRoot.bottom <=
            send.fetchSemanticsNode().boundsInRoot.top)
        submit("Balasan uji", 2)
        ui.onNodeWithContentDescription("Batalkan balasan").assertDoesNotExist()
        assertEquals(listOf(null, f.comment.id), postedParents.toList())
    }

    @Test fun draggingTheSheetDownReturnsToTheSameReaderPositionWithoutPosting() {
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        val discussion = publicDiscussion()
        val before = discussion.fetchSemanticsNode().boundsInRoot
        discussion.performClick()
        ui.onNodeWithTag("itinerary-discussion").assertIsDisplayed()
            .performTouchInput { swipeDown(startY = 8f, endY = bottom - 8f, durationMillis = 200) }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("itinerary-discussion").fetchSemanticsNodes().isEmpty() }
        assertEquals(before, discussion.fetchSemanticsNode().boundsInRoot)
        assertEquals(0, f.commentCreates.get())
    }

    @Test fun discussionRetryKeepsTheSourceAndOnlyCommentsCanBeLikedOrRepliedTo() {
        withThread = true
        commentsFail = true
        launch()
        ui.onNodeWithTag("navigation-community").performClick()
        ui.onAllNodesWithTag("public-plan-action").onFirst().performScrollTo().performClick()
        publicDiscussion().performClick()
        ui.onNodeWithTag("discussion-empty").assertDoesNotExist()
        ui.onNodeWithText("Jadilah yang pertama memulai diskusi.").assertDoesNotExist()
        ui.onNodeWithTag("discussion-send").assertDoesNotExist()
        commentsFail = false
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithText(f.comment.body).assertIsDisplayed()
        ui.onNodeWithTag("discussion-send").assertIsNotEnabled()
        ui.onNodeWithText("Suka").assertIsOff().performClick()
        ui.onNodeWithText("Suka").assertIsOn()
        ui.onNodeWithText("4").assertIsDisplayed()
        capture("itinerary-thread")
        ui.onNodeWithText("Balas").performClick()
        ui.onNodeWithText("Membalas @" + f.comment.username).assertIsDisplayed()
        val draft = ui.onNodeWithTag("spot-comment-draft")
        draft.performTextInput("x".repeat(101))
        ui.onNodeWithTag("discussion-send").assertIsNotEnabled()
        draft.performTextReplacement("Balasan belum terkirim")
        ui.onNodeWithTag("discussion-send").assertIsEnabled()
        back()
        ui.onNodeWithTag("reader-comments").performClick()
        ui.onNodeWithTag("spot-comment-draft").assertTextContains("Balasan belum terkirim")
        assertEquals(0, f.commentCreates.get())
    }
    @Test fun ownedTripCardOpensOriginalBannerWithOrganizerCapacityAndInlineMembers() {
        f.base.trip = f.base.trip.copy(bannerPhoto = CatalogPhoto("https://fixture.invalid/trip.jpg", "Trip simulasi"))
        launch(); ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-trip-${f.base.trip.id}").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
        val hero = ui.onNodeWithTag("trip-reader-cover").fetchSemanticsNode().boundsInRoot
        assertEquals(hero.width / com.floopel.feature.traveler.domain.model.TripBannerPolicy.AspectRatio, hero.height, 1f)
        ui.onNodeWithTag("traveler-top-bar").assertIsDisplayed()
        ui.onNodeWithContentDescription("Kembali").assertIsDisplayed()
        ui.onAllNodesWithText("Pengelola Simulasi", substring = true).assertCountEquals(1)
        ui.onNodeWithText("Pengelola Simulasi · Pengelola · Kamu").assertExists()
        ui.onNodeWithText("Teman Simulasi · Peserta").performScrollTo().assertIsDisplayed(); capture("trip-members")
    }
    @Test fun calendarSelectionKeepsTheUnsavedTripNameAndDatesWhenReturningToTheForm() {
        launch(); ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").performScrollTo().performTextReplacement("Trip kalender simulasi")
        ui.onNodeWithTag("trip-create-name").performImeAction()
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        // The editor opens the month containing the suggested start two weeks from today.
        val first = LocalDate.now(java.time.ZoneId.of("Asia/Jakarta")).plusDays(14)
        val last = first.plusDays(1)
        ui.onNodeWithTag("trip-date-$first").performClick()
        if (first.month != last.month) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("trip-date-$last").performClick()
        capture("trip-calendar")
        ui.onNodeWithTag("trip-dates-confirm").assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNode(hasSetTextAction() and hasText("Trip kalender simulasi")).assertExists()
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        ui.onNodeWithTag("trip-dates-confirm").assertIsEnabled(); back()
        ui.onNode(hasSetTextAction() and hasText("Trip kalender simulasi")).assertExists(); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun openTripShowsTheLocalRegistrationWindowAndUsesServerAdmissionInsteadOfThePhoneClock() {
        launch(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Pendaftaran", substring = true)))
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Pendaftaran 1–12 November")))
        ui.onNodeWithText("Tutup pukul 18.00 WIB pada 12 November.").assertExists()
        ui.onNodeWithText("2026-11-01T02:00:00Z").assertDoesNotExist()
        val hero = ui.onNodeWithTag("open-trip-cover").fetchSemanticsNode().boundsInRoot
        assertTrue(hero.height >= 232 * ui.activity.resources.displayMetrics.density - 1f)
        ui.onNodeWithTag("traveler-top-bar").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-back").assertIsDisplayed()
        ui.onNodeWithTag("trip-application-open-form").assertIsDisplayed().assertIsEnabled(); capture("open-trip-registration")
        val roster = listOf("Ayu Lestari", "Mira Sari", "Bayu Aji", "Fajar Wibowo", "Traveler 5")
            .map { OpenTripParticipant(it, null) }
        back(); publicTrip = publicTrip.copy(canApply = false, applyUnavailableReason = "full",
            participantCount = 5, remainingParticipants = 0, participants = roster)
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Kuota penuh")))
            .assert(hasAnyDescendant(hasText("Kelima tempat sudah terisi.")))
        ui.onNodeWithTag("open-trip-participants").assert(hasAnyDescendant(hasText("5 / 5")))
        ui.onNodeWithText("Traveler 5").assertExists()
        ui.onNodeWithText("Semua kursi sudah terisi.").assertIsDisplayed()
        capture("registration-full")
        ui.onNodeWithText("Periode pendaftaran sudah berakhir.", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-other").assertTextEquals("Cari Open Trip lain").assertIsDisplayed().performClick()
        publicTrip = publicTrip.copy(applyUnavailableReason = "registration_closed", participantCount = 2,
            remainingParticipants = 3, participants = roster.take(2))
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Pendaftaran ditutup")))
            .assert(hasAnyDescendant(hasText("Periode pendaftaran sudah berakhir.")))
        ui.onNodeWithTag("market-capacity").assert(hasText("Ditutup"))
        ui.onNodeWithText("Pendaftaran sudah berakhir.").assertIsDisplayed()
        capture("registration-closed")
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-other").assertTextEquals("Cari Open Trip lain").assertIsDisplayed().performClick()
        publicTrip = publicTrip.copy(applyUnavailableReason = "registration_not_open", registrationClosesAt = null,
            registrationOpensAt = null)
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-registration").assert(hasAnyDescendant(hasText("Pendaftaran belum dibuka")))
        ui.onNodeWithText("Tutup pukul", substring = true).assertDoesNotExist()
        capture("registration-missing")
    }
    @Test fun discoveryLocationPickerAppliesTheRealLocationAndCancelingTheCalendarPreservesItsScope() {
        launch(); ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("market-filter").performClick()
        ui.onNodeWithTag("discovery-location-filter").performClick()
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("discovery-location-query"))).performTextInput("Magelang")
        val result = hasText("Magelang") and hasTestTag("discovery-location-option")
        ui.waitUntil(5_000) { ui.onAllNodes(result).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(result).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("discovery-location-query").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("market-agenda").assertDoesNotExist()
        ui.onNodeWithTag("discovery-location-filter").assertTextContains("Magelang")
        ui.onNodeWithTag("discovery-date-filter").performClick()
        ui.onNodeWithTag("discovery-date-apply").assertIsNotEnabled()
        ui.onNodeWithTag("discovery-date-calendar").assertIsDisplayed()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("discovery-date-calendar").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("discovery-location-filter").assertTextContains("Magelang")
        ui.onNodeWithTag("discovery-date-filter").assertTextContains("Semua tanggal")
        ui.onNodeWithTag("market-apply").performClick()
        ui.onNodeWithTag("market-agenda").assertIsDisplayed()
        ui.onNodeWithTag("market-filter").performClick()
        ui.onNodeWithTag("discovery-location-filter").assertTextContains("Magelang")
        ui.onNodeWithTag("market-clear").performClick()
        ui.onNodeWithTag("market-filter").performClick()
        ui.onNodeWithTag("discovery-location-filter").assertTextContains("Semua lokasi")
        ui.onNodeWithTag("market-filter-back").performClick()
        ui.onNodeWithTag("traveler-navigation").assertIsDisplayed()
    }
}
