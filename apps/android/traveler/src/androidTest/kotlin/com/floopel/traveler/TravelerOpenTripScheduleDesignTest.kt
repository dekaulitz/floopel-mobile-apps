package com.floopel.traveler

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlin.math.roundToInt
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Optional device-local design photos stay outside the application and test APKs. */
@RunWith(AndroidJUnit4::class)
class TravelerOpenTripScheduleDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val folder get() = requireNotNull(ui.activity.getExternalFilesDir("audit-schedule"))
    private val note = "Bertemu di pintu utama."

    private var shared: String? = null
    private val reports = java.util.concurrent.atomic.AtomicInteger()
    private val releasePage = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val answerId = "00000000-0000-4000-8000-0000000000a2"

    private fun launch(firstNote: String? = note, origin: String = "", waiting: Boolean = false,
        showcase: Boolean = false, paged: Boolean = false, dark: Boolean = false, prambanan: Boolean = false,
        reduceMotion: Boolean = true,
        market: (suspend (OpenTripQuery, OpenTrip) -> CatalogResult<OpenTripPage>)? = null): TravelerFigmaFixture {
        val photos = listOf("borobudur-local.jpg", "borobudur1-local.jpg").map { folder.resolve(it).toURI().toString() }
        val f = TravelerFigmaFixture(photos)
        val city = LocationReference(f.location.id, "Magelang", "magelang", "city")
        val first = f.spot.copy(title = "Candi Borobudur")
        val second = f.secondSpot.copy(title = "Museum Karmawibhangga", coverUrl = photos.last())
        val stops = listOf(OpenTripStop(first, city, 1, 0, "08:30", 75, firstNote),
            OpenTripStop(second, city, 1, 1, "10:00", 45, "Masuk lewat sisi utara."))
        val available = f.base.openTrip.copy(name = "Jelajah Borobudur", startsOn = "2027-01-16", endsOn = "2027-01-16",
            organizer = OpenTripOrganizer("organizer", "raniputri", "Rani Putri"), locations = listOf(city),
            banner = CatalogPhoto(photos.first(), "Borobudur"), previewSpot = stops.first().copy(note = null, arriveTime = null, durationMinutes = null),
            registrationOpensAt = Instant.parse("2027-01-05T02:00:00Z"), registrationClosesAt = Instant.parse("2027-01-15T11:00:00Z"),
            participants = listOf(OpenTripParticipant("Ayu Lestari", null), OpenTripParticipant("Mira Sari", null)),
            description = "Jalan pagi mengelilingi candi dan melihat relief di museum.")
        val yoga = LocationReference(f.location.id, "Yogyakarta", "yogyakarta", "city")
        val cityWalk = listOf(
            OpenTripStop(first.copy(title = "Taman Sari", coverUrl = folder.resolve("taman-local.jpg").toURI().toString()),
                yoga, 1, 0, "08:00", 60, "Bertemu di loket utama, lalu berjalan ke kolam."),
            OpenTripStop(second.copy(title = "Benteng Vredeburg", coverUrl = folder.resolve("fort-local.jpg").toURI().toString()),
                yoga, 1, 1, null, null, null))
        val sleman = LocationReference(f.location.id, "Sleman", "sleman", "regency")
        val templePhoto = folder.resolve("prambanan-local.jpg").toURI().toString()
        val route = when {
            showcase -> cityWalk
            prambanan -> listOf(
                OpenTripStop(first.copy(title = "Candi Prambanan", coverUrl = templePhoto), sleman, 1, 0, "07:00", 60, null),
                OpenTripStop(second.copy(title = "Selasar", coverUrl = templePhoto), sleman, 1, 1, null, null, null))
            else -> stops
        }
        val trip = if (showcase) available.copy(name = "Jalan pagi di Jogja", locations = listOf(yoga),
            organizer = OpenTripOrganizer("organizer", "dimasaruna", "Dimas Aruna"),
            banner = null, previewSpot = null, publicInfo = TripPublicInfo("Taman Sari", "Jalan santai", true),
            description = null, routePreview = null)
        else if (prambanan) available.copy(name = "Pagi di Candi Prambanan", locations = listOf(sleman),
            banner = CatalogPhoto(templePhoto, "Prambanan"), previewSpot = route.first(),
            organizer = OpenTripOrganizer("organizer", "dimasaruna", "Dimas Aruna"),
            publicInfo = TripPublicInfo(), description = "Jalan pagi mengelilingi kompleks candi dan berburu foto bersama.")
        else if (waiting) available.copy(canApply = false, applyUnavailableReason = "registration_not_open",
            viewer = OpenTripViewer.VISITOR, applicationId = null, applicationStatus = null, timezone = "Asia/Jakarta") else available
        f.base.plan = f.base.plan.copy(itinerary = f.base.plan.itinerary.copy(title = trip.name, stops = 2),
            stops = stops.mapIndexed { i, stop -> OwnedStop("stop-$i", stop.spot.id, stop.spot.title, stop.day, stop.position,
                note = if (i == 0) "" else stop.note.orEmpty(), durationMinutes = stop.durationMinutes,
                arriveTime = stop.arriveTime.orEmpty(), tips = "Tip pribadi", travelNote = "Arahan pribadi") })
        val trips = object : TravelerTripRepository by f.runtime.trips {
            override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
                f.tripQueries += query
                val row = trip.copy(previewSpot = route.first(), routePreview = OpenTripRoutePreview(
                    route.map { it.spot.title }, route.first().arriveTime))
                if (market != null) return market(query, row)
                val other = row.copy(id = "other", name = "Mencari motif satwa", publicInfo = TripPublicInfo(),
                    banner = CatalogPhoto(folder.resolve("prambanan-local.jpg").toURI().toString(), "Candi"),
                    organizer = OpenTripOrganizer("second-host", "bayuaji", "Bayu"),
                    routePreview = OpenTripRoutePreview(listOf("Candi Prambanan", "Panel Pohon dan Satwa"), "09:00"),
                    remainingParticipants = 5, participantCount = 0)
                return CatalogResult.Ready(OpenTripPage(if (showcase && !query.soloFriendly) listOf(row, other) else listOf(row), null))
            }
            override suspend fun openTrip(id: String) = if (id == trip.id) CatalogResult.Ready(trip) else CatalogResult.HttpError(404)
            override suspend fun openTripStops(id: String, cursor: String?) = CatalogResult.Ready(when {
                !paged -> OpenTripStopPage(route, null)
                cursor == null -> OpenTripStopPage(route.take(1), "second")
                cursor == "second" -> { releasePage.await(); OpenTripStopPage(route.drop(1), null) }
                else -> error("Unexpected cursor")
            })
        }
        val catalog = object : TravelerCatalog by f.runtime.catalog {
            override suspend fun detail(item: CatalogEntry, locale: String): CatalogResult<CatalogEntry> =
                if (item.kind == CatalogKind.SPOT) CatalogResult.Ready(if (item.id == second.id) second else first)
                else f.runtime.catalog.detail(item, locale)
        }
        val moderation = object : TravelerModerationRepository {
            override suspend fun itineraryPreview(id: String) = CatalogResult.InvalidResponse
            override suspend fun itineraryReport(id: String, reason: ItineraryReportReason, details: String, key: String) = CatalogResult.InvalidResponse
            override suspend fun catalogReport(target: CatalogReportTarget, id: String, reason: CatalogReportReason, details: String, key: String) = CatalogResult.InvalidResponse
            override suspend fun actions() = CatalogResult.InvalidResponse
            override suspend fun appeal(actionId: String) = CatalogResult.InvalidResponse
            override suspend fun submitAppeal(actionId: String, reason: String, key: String) = CatalogResult.InvalidResponse
        }
        val r = f.runtime
        val comments = object : TravelerCommentRepository by requireNotNull(r.comments) {
            override suspend fun report(id: String, reason: CommentReportReason, details: String, key: String): CatalogResult<ReportReceipt> {
                reports.incrementAndGet()
                return CatalogResult.InvalidResponse
            }
            override suspend fun page(target: CommentTarget, id: String, cursor: String?, parentId: String?, focusId: String?): CatalogResult<CommentPage> {
                if (target != CommentTarget.OPEN_TRIP || id != trip.id) return CatalogResult.InvalidResponse
                val host = f.comment.copy(id = "host", username = trip.organizer.username, isOrganizer = true,
                    body = "Kita mulai dari pintu utama.", replyCount = 0)
                val question = f.comment.copy(username = "ayulestari", body = "Kumpul jam berapa, Kak?")
                if (focusId == answerId) {
                    val answer = host.copy(id = answerId, parentId = question.id, body = "Pukul 08.00 WIB, ya.")
                    return CatalogResult.Ready(CommentPage(listOf(question.copy(replies = listOf(answer))), null))
                }
                val rows = if (parentId == null) listOf(host, question)
                    else listOf(host.copy(id = "answer", parentId = question.id, body = "Pukul 08.00 WIB, ya."))
                return CatalogResult.Ready(CommentPage(rows, null))
            }
            override suspend fun total(target: CommentTarget, id: String) = CatalogResult.Ready(3L)
        }
        val replyNotice = f.unread.copy(kind = "trip.comment_replied", title = "raniputri membalas komentarmu",
            body = "Open Trip · Jelajah Borobudur\n“Pukul 08.00 WIB, ya.”",
            targetUrl = "/open-trips/${trip.id}/comments/$answerId")
        val notifications = object : TravelerNotificationRepository by f.base.notifications {
            override suspend fun notifications(page: Int, classification: NotificationClass?, locale: String) =
                CatalogResult.Ready(NotificationPage(listOf(replyNotice), 1, 20, 1, 1))
            override suspend fun notification(id: String, locale: String) = CatalogResult.Ready(replyNotice)
        }
        val runtime = TravelerRuntime(r.identity, catalog, r.itineraries, r.distribution, trips, notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup,
            moderation = moderation, comments = comments)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                val config = Configuration(LocalConfiguration.current)
                if (dark) config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                CompositionLocalProvider(LocalConfiguration provides config) {
                    TravelerApp(runtime, { shared = it }, publicWebOrigin = origin, reduceMotion = reduceMotion, backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        waitFor("navigation-profile")
        return f
    }

    private fun waitFor(tag: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String, tag: String) {
        ui.waitForIdle()
        val photo = if (tag == "trip-visit-note" || tag == "open-trip-discussion") {
            ui.onNodeWithTag(tag).assertIsDisplayed()
            // ModalBottomSheet can occupy a separate Android window above the Compose root.
            checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        } else {
            ui.onNode(isRoot() and hasAnyDescendant(hasTestTag(tag)), useUnmergedTree = true)
                .captureToImage().asAndroidBitmap()
        }
        folder.resolve("$name.png").outputStream().use {
            check(photo.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun publicCatalogAndVisitorDetailReflectExplicitDataWithoutApplying() = checkCatalog(false)
    @Test fun darkCatalogKeepsSoloChoiceAndApplicationAboveNavigation() = checkCatalog(true)

    private fun checkCatalog(dark: Boolean) {
        val f = launch(showcase = true, dark = dark, origin = "https://traveler.example.test")
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        val offset = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), java.time.LocalDate.parse("2027-01-16"))
        if (offset in 0..365) {
            ui.onNodeWithTag("market-week").performScrollToIndex((offset.toInt() - 3).coerceAtLeast(0))
            ui.onNodeWithTag("market-day-2027-01-16").performClick().assertIsSelected()
            ui.waitUntil(8_000) { f.tripQueries.lastOrNull()?.fromDate == "2027-01-16" }
        }
        val walk = hasText("Jalan pagi di Jogja") and hasTestTag("trip-catalog-action")
        ui.waitUntil(8_000) { ui.onAllNodes(walk).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(walk).assert(hasText("Bisa ikut sendiri")).assert(hasText("08.00 WIB"))
        capture(if (dark) "market-list-dark" else "market-list", "market-week")
        ui.onNodeWithTag("market-solo").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.tripQueries.lastOrNull()?.soloFriendly == true }
        ui.onNodeWithTag("market-solo").assertIsSelected()
        if (offset in 0..365) assertEquals("2027-01-16", f.tripQueries.last().toDate)
        ui.onNodeWithText("Mencari motif satwa").assertDoesNotExist()
        ui.onNode(walk).performScrollTo().performClick()
        waitFor("market-route-count")
        ui.onNodeWithTag("market-route-count").assertTextEquals("2 tempat")
        ui.onNodeWithText("Bertemu di area Taman Sari").assertExists()
        ui.onNodeWithText("Jalan santai  ·  Bisa ikut sendiri").assertExists()
        ui.onNodeWithText("Sabtu, 16 Januari 2027 · 08.00 WIB").assertExists()
        ui.onNodeWithText("Pendaftaran 5–15 Januari").assertIsDisplayed()
        ui.onNodeWithText("Tutup pukul 18.00 WIB pada 15 Januari.").assertIsDisplayed()
        ui.onNodeWithTag("reader-comments").assertTextEquals("Tanya")
        ui.onNodeWithTag("trip-application-open-form").assertTextEquals("Minta bergabung").assertIsDisplayed().assertIsEnabled()
        capture(if (dark) "market-detail-dark" else "market-detail", "open-trip-cover")
        ui.onNodeWithText("Benteng Vredeburg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-application-open-form").assertIsDisplayed()
        ui.onNodeWithTag("open-trip-back").performScrollTo().performClick()
        waitFor("market-week")
        ui.onNodeWithTag("market-solo").assertIsSelected()
        ui.onNodeWithTag("market-all").performClick()
        ui.waitUntil(8_000) { f.tripQueries.lastOrNull()?.soloFriendly == false }
        ui.onNodeWithTag("market-all").assertIsSelected()
    }

    @Test fun firstMarketPageShimmersAcrossTheReservedCover() = verifyMarketLoading(false)
    @Test fun reducedMotionKeepsDarkMarketPlaceholdersStill() = verifyMarketLoading(true)

    private fun verifyMarketLoading(reduced: Boolean) {
        val firstPage = kotlinx.coroutines.CompletableDeferred<Unit>()
        launch(dark = reduced, reduceMotion = reduced, market = { _, trip ->
            firstPage.await()
            CatalogResult.Ready(OpenTripPage(listOf(trip), null))
        })
        val name = if (reduced) "market-still" else "market-shimmer"
        val screen = ui.activity.resources.displayMetrics
        val reservedCover: androidx.compose.ui.geometry.Rect
        ui.mainClock.autoAdvance = false
        try {
            ui.onNodeWithTag("navigation-open_trips").performClick()
            ui.waitUntil(8_000) {
                ui.mainClock.advanceTimeBy(32)
                ui.onAllNodesWithTag("market-loading-cover", true).fetchSemanticsNodes().isNotEmpty()
            }
            ui.mainClock.advanceTimeBy(450)
            val cover = ui.onAllNodesWithTag("market-loading-cover", true)[0]
            val box = cover.fetchSemanticsNode().boundsInRoot
            reservedCover = box
            assertEquals(20f, box.left / screen.density, 1f)
            assertEquals(20f, (screen.widthPixels - box.right) / screen.density, 1f)
            assertEquals(120f, box.height / screen.density, 1f)
            ui.onNodeWithTag("loading-rows").assertIsDisplayed().assert(hasNoClickAction())
            val before = cover.captureToImage().asAndroidBitmap()
            capture("$name-start", "market-loading-cover")
            ui.mainClock.advanceTimeBy(450)
            assertEquals(box, cover.fetchSemanticsNode().boundsInRoot)
            val after = cover.captureToImage().asAndroidBitmap()
            capture("$name-end", "market-loading-cover")
            assertEquals("Only normal motion should move the highlight", reduced, before.sameAs(after))
            if (!reduced && InstrumentationRegistry.getArguments().getString("captureShimmer") == "true") {
                repeat(30) { frame ->
                    capture("shimmer-frame-$frame", "market-loading-cover")
                    ui.mainClock.advanceTimeBy(48)
                }
            }
        } finally {
            firstPage.complete(Unit)
            ui.mainClock.autoAdvance = true
        }
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("loading-rows").assertDoesNotExist()
        val card = ui.onNodeWithTag("trip-catalog-action").fetchSemanticsNode().boundsInRoot
        assertEquals(reservedCover.top, card.top, 1f)
        assertEquals(reservedCover.width, card.width, 0f)
        capture("$name-ready", "trip-catalog-action")
    }

    @Test fun continuationAddsASkeletonOnlyBelowTheExistingTrips() {
        val more = kotlinx.coroutines.CompletableDeferred<Unit>()
        launch(market = { query, trip ->
            if (query.cursor == null) CatalogResult.Ready(OpenTripPage(listOf(trip), "next"))
            else {
                more.await()
                CatalogResult.Ready(OpenTripPage(listOf(trip.copy(id = "another", name = "Tujuan kedua")), null))
            }
        })
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        try {
            ui.onNodeWithTag("market-agenda").performScrollToNode(hasTestTag("list-continuation"))
            waitFor("append-skeleton")
            val card = ui.onNodeWithTag("trip-catalog-action").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val placeholder = ui.onNodeWithTag("append-skeleton").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(placeholder.top >= card.bottom)
            ui.onNodeWithTag("market-loading-cover", true).assertIsDisplayed()
            ui.onNodeWithTag("loading-rows").assertContentDescriptionEquals("Memuat…")
            capture("market-next", "append-skeleton")
        } finally {
            more.complete(Unit)
        }
        ui.onNodeWithTag("market-agenda").performScrollToNode(hasText("Tujuan kedua"))
        ui.onNodeWithTag("append-skeleton").assertDoesNotExist()
    }

    @Test fun soloFilterResetsCursorAndRecoversFromFailureToEmptyList() {
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val f = launch(market = { query, trip ->
            when {
                !query.soloFriendly && query.cursor == null -> CatalogResult.Ready(OpenTripPage(listOf(trip), "next"))
                !query.soloFriendly && query.cursor == "next" -> CatalogResult.Ready(
                    OpenTripPage(listOf(trip.copy(id = "later", name = "Tujuan kedua")), null))
                query.cursor != null -> error("A new filter must not reuse a cursor")
                attempts.incrementAndGet() == 1 -> CatalogResult.NetworkError
                else -> CatalogResult.Ready(OpenTripPage(emptyList(), null))
            }
        })
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("market-agenda").performScrollToNode(hasText("Tujuan kedua"))
        ui.onNodeWithTag("market-agenda").performScrollToIndex(0)
        ui.onNodeWithTag("market-solo").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("trip-catalog-action").assertDoesNotExist()
        ui.onNodeWithText("Coba lagi").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Belum ada hasil").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("market-solo").assertIsSelected()
        assertEquals(2, attempts.get())
        assertEquals(f.tripQueries.last(), f.tripQueries[f.tripQueries.lastIndex - 1])
        ui.onNodeWithTag("market-all").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("market-all").assertIsSelected()
    }

    @Test fun incompleteScheduleNeverClaimsACompleteCount() {
        launch(paged = true)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("open-trip-day-1")
        ui.onNodeWithTag("market-route-count").assertDoesNotExist()
        ui.onNodeWithTag("list-continuation").performScrollTo()
        releasePage.complete(Unit)
        waitFor("market-route-count")
        ui.onNodeWithTag("market-route-count").assertTextEquals("2 tempat")
    }

    @Test fun organizerReplyInInboxHighlightsAnswerBeforeMarkingRead() {
        val f = launch(waiting = true)
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        val card = "notification-card-${f.unread.id}"
        waitFor(card)
        assertEquals(0, f.base.ackCalls.get())
        ui.onNodeWithTag(card).performClick()
        waitFor("discussion-focus-$answerId")
        ui.onNodeWithTag("discussion-focus-$answerId", true).assertIsDisplayed()
        ui.onNodeWithTag("discussion-organizer-$answerId", true).assertTextEquals("Pengelola").assertIsDisplayed()
        ui.waitUntil(10_000) { f.base.ackCalls.get() == 1 }
        assertEquals(f.unread.id, f.base.lastAcknowledged)
        capture("open-trip-discussion-reply", "open-trip-discussion")
        ui.onNodeWithTag("discussion-all-comments").performScrollTo().performClick()
        waitFor("discussion-organizer-host")
        ui.onNodeWithTag("discussion-focus-$answerId", true).assertDoesNotExist()
    }

    @Test fun tripReportReasonCanBeReviewedAndCancelledWithoutSending() {
        launch(waiting = true, reduceMotion = false)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("reader-comments")
        ui.onNodeWithTag("reader-comments").performScrollTo().performClick()
        waitFor("report-comment-host")
        ui.onNodeWithTag("report-comment-host").performScrollTo().performClick()
        waitFor("trip-report-PRIVACY")
        ui.onNodeWithTag("comment-report-submit").assertDoesNotExist()
        ui.onNodeWithTag("trip-report-PRIVACY").performScrollTo().performClick()
        waitFor("comment-report-submit")
        ui.onNodeWithText("Privasi").assertExists()
        ui.onNodeWithTag("comment-report-cancel").performScrollTo().performClick()
        ui.waitForIdle()
        ui.onNodeWithTag("comment-report-form").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-discussion").assertIsDisplayed()
        assertEquals(0, reports.get())
    }

    @Test fun discussionAuthorWaitsForSheetExitBeforeOpeningOneProfile() {
        launch(waiting = true, reduceMotion = false)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("reader-comments")
        ui.onNodeWithTag("reader-comments").performScrollTo().performClick()
        waitFor("discussion-organizer-host")
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        try {
            repeat(2) { ui.onNodeWithText("ayulestari").performClick() }
            ui.mainClock.advanceTimeByFrame()
            ui.onNodeWithTag("open-trip-discussion").assertExists()
            ui.onNodeWithTag("public-profile-content").assertDoesNotExist()
        } finally {
            ui.mainClock.autoAdvance = true
        }
        waitFor("public-profile-content")
        ui.onNodeWithText("@ayulestari").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("reader-comments")
        ui.onNodeWithTag("open-trip-discussion").assertDoesNotExist()
    }

    @Test fun discussionShowsOrganizerOnPostsAndRepliesWhileRegistrationIsClosed() {
        launch(waiting = true)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("reader-comments")
        ui.onNodeWithTag("reader-comments").performScrollTo().assertTextEquals("Tanya").performClick()
        waitFor("discussion-organizer-host")
        ui.onNodeWithTag("discussion-organizer-host").assertTextEquals("Pengelola").assertIsDisplayed()
        ui.onNode(hasText("Rani Putri") and hasAnyAncestor(hasTestTag("open-trip-discussion"))).assertIsDisplayed()
        ui.onNodeWithTag("discussion-organizer-comment").assertDoesNotExist()
        ui.onAllNodesWithText("Pengelola").assertCountEquals(1)
        ui.onNodeWithText("Lihat 1 balasan").performScrollTo().performClick()
        waitFor("discussion-organizer-answer")
        ui.onNodeWithTag("discussion-organizer-answer").performScrollTo().assertTextEquals("Pengelola").assertIsDisplayed()
        ui.onNodeWithTag("spot-comment-draft").assertIsDisplayed()
        capture("open-trip-discussion", "open-trip-discussion")
    }

    @Test fun shareIsOnThePublicCoverAndKeepsReportAndBackIndependent() {
        val fixture = launch(origin = "https://traveler.example.test")
        val density = ui.activity.resources.displayMetrics.density
        val width = ui.activity.resources.displayMetrics.widthPixels / density
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        val card = ui.onNodeWithTag("trip-catalog-action").performScrollTo()
        ui.onNodeWithTag("community-trip-share").assertDoesNotExist()
        ui.onNodeWithTag("open-trip-share").assertDoesNotExist()
        capture("open-trip-list-${width.toInt()}", "trip-catalog-action")
        card.performClick()
        waitFor("open-trip-share")
        val back = ui.onNodeWithTag("open-trip-back").fetchSemanticsNode().boundsInRoot
        val share = ui.onNodeWithTag("open-trip-share").fetchSemanticsNode().boundsInRoot
        val report = ui.onNodeWithTag("trip-report").fetchSemanticsNode().boundsInRoot
        assertEquals(20f, back.left / density, .5f)
        assertEquals(width - 124f, share.left / density, .5f)
        assertEquals(48f, share.width / density, .5f)
        assertEquals(48f, share.height / density, .5f)
        assertEquals(8f, (report.left - share.right) / density, .5f)
        assertEquals(back.top, share.top, 1f)
        assertEquals(report.top, share.top, 1f)
        ui.onNodeWithTag("open-trip-share").performClick()
        assertEquals("Jelajah Borobudur\n16 Jan 2027\nMagelang\n\nhttps://traveler.example.test/id/open-trips/" + fixture.base.tripId, shared)
        capture("open-trip-header-${width.toInt()}", "open-trip-cover")
        ui.onNodeWithTag("trip-report").performClick()
        waitFor("trip-report-submit")
        ui.onNodeWithTag("trip-report-submit").assertIsNotEnabled()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        waitFor("open-trip-share")
        ui.onNodeWithTag("open-trip-back").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("open-trip-share").assertDoesNotExist()
    }

    @Test fun scheduledVisitWithoutNotesKeepsTheTimeAndTitleWithoutRepeatingTheArea() {
        launch(firstNote = null)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("open-trip-day-1")
        val onRoute = hasAnyAncestor(hasTestTag("open-trip-day-1"))
        ui.onNode(onRoute and hasText("Candi Borobudur"), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNode(onRoute and hasText("08.30 WIB · 75 menit"), useUnmergedTree = true).assertExists()
        ui.onNode(onRoute and hasText("Magelang"), useUnmergedTree = true).assertDoesNotExist()
        ui.onNode(onRoute and hasText("Masuk lewat sisi utara."), useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Arahan pribadi", substring = true).assertDoesNotExist()
    }

    @Test fun registrationNotOpenUsesTripLocalDateAndReturnsToAgendaWithoutApplying() {
        launch(waiting = true)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("trip-visitor-status")
        ui.onNodeWithTag("trip-application-open-form").assertIsNotEnabled()
        ui.onNodeWithTag("trip-visitor-status").performScrollTo().performClick()
        waitFor("trip-status-browse")
        ui.onNodeWithText("16 Jan 2027 · Pendaftaran mulai 5 Jan 2027.").assertIsDisplayed()
        ui.onNodeWithTag("trip-application-open-form").assertDoesNotExist()
        ui.onNodeWithTag("trip-status-browse").performClick()
        waitFor("market-week")
        ui.onNodeWithTag("trip-status-browse").assertDoesNotExist()
    }

    @Test fun prambananShowsRegistrationDirectlyBelowHostWithoutExtraPublicFields() {
        launch(prambanan = true)
        ui.onNodeWithTag("navigation-open_trips").performClick()
        waitFor("trip-catalog-action")
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("open-trip-day-1")
        ui.onNodeWithText("Sabtu, 16 Januari 2027 · 07.00 WIB").assertIsDisplayed()
        ui.onNodeWithText("Pendaftaran 5–15 Januari").assertIsDisplayed()
        ui.onNodeWithText("Tutup pukul 18.00 WIB pada 15 Januari.").assertIsDisplayed()
        val host = ui.onNodeWithTag("market-organizer").fetchSemanticsNode().boundsInRoot
        val row = ui.onNodeWithTag("open-trip-registration").fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        check((row.top - host.bottom) / density in 30f..40f)
        ui.onNodeWithText("Bisa ikut sendiri", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Bertemu di area", substring = true).assertDoesNotExist()
        capture("detail-prambanan", "open-trip-cover")
    }

    @Test fun publicRouteShowsApprovedStopsAndOrganizer() {
        launch()
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        waitFor("open-trip-day-1")
        ui.onNodeWithText("Sabtu, 16 Januari 2027 · 08.30 WIB").assertExists()
        ui.onNodeWithTag("traveler-top-bar").assertDoesNotExist()
        ui.onNodeWithTag("trip-report").assertIsDisplayed()
        ui.onNodeWithText("Rani Putri").assertIsDisplayed()
        ui.onNodeWithTag("market-capacity").assert(hasText("2 dari 5 peserta"))
        ui.onNodeWithText("Pendaftaran 5–15 Januari").assertIsDisplayed()
        ui.onNodeWithText("Tutup pukul 18.00 WIB pada 15 Januari.").assertIsDisplayed()
        ui.onNodeWithText("Bisa ikut sendiri", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Bertemu di area", substring = true).assertDoesNotExist()
        capture("open-trip-header", "open-trip-cover")
        ui.onNodeWithText("Masuk lewat sisi utara.", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(note, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("08.30 WIB · 75 menit", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Arahan pribadi", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Tip pribadi", substring = true).assertDoesNotExist()
        capture("open-trip-route", "open-trip-day-1")
    }

    @Test fun multiDayOwnerKeepsTripSummaryAndAddsToTheSelectedOccupiedDay() {
        val f = launch().base
        val first = f.plan.stops.first().copy(note = note)
        val next = f.plan.stops.last().copy(day = 2, position = 0)
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(visibility = "private", isOwner = true,
            days = 3, stops = 3), stops = listOf(first, next, first.copy(id = "another-stop", day = 3)))
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        waitFor("owned-plan-${f.planId}")
        ui.onNodeWithTag("owned-plan-${f.planId}").performClick()
        waitFor("itinerary-summary")
        val summary = ui.onNodeWithTag("itinerary-summary")
        summary.assertTextEquals("3 hari \u00b7 3 tempat")
        ui.onNodeWithText(note, substring = true).assertExists()
        ui.onNodeWithTag("travel-day-2").performClick()
        ui.onNodeWithTag("travel-day-2").assertIsSelected()
        summary.assertTextEquals("3 hari \u00b7 3 tempat")
        ui.onNodeWithText(note, substring = true).assertDoesNotExist()
        val add = ui.onNodeWithTag("travel-add-spot").performScrollTo()
            .assertIsEnabled().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
            .assertTextEquals("Tambah Spot ke hari 2")
        val image = add.captureToImage().asAndroidBitmap()
        val x = image.width / 8
        val primary = image.getPixel(x, image.height / 2)
        val filled = (0 until image.height).count { image.getPixel(x, it) == primary }
        // Compose rounds the two 4 dp insets separately on fractional-density screens.
        val density = ui.activity.resources.displayMetrics.density
        val inset = (4f * density).roundToInt()
        assertEquals((48f * density).roundToInt(), image.height)
        assertEquals((image.height - 2 * inset).toFloat(), filled.toFloat(), 1f)
        // The transparent area immediately above the face is also tappable.
        add.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x, 2f)) }
        waitFor("catalog-search")
        assertEquals(0, f.stopCalls.get())
        assertEquals(0, f.publicationCalls.get())
    }

    @Test fun myItineraryGroupsOwnedPlansAndOpensTheScheduleWithoutCreatingATrip() {
        val f = launch().base
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(visibility = "private", isOwner = true))
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        waitFor("owned-plan-${f.planId}")
        ui.onNodeWithTag("owned-plan-create").assertIsDisplayed()
        ui.onNodeWithText("Privat").assertIsDisplayed()
        ui.onNodeWithText("Publik").assertIsDisplayed()
        ui.onAllNodesWithText("1 itinerary").assertCountEquals(2)
        ui.onNodeWithText("2 itinerary").assertDoesNotExist()
        ui.onNodeWithTag("owned-plan-${f.planId}").performClick()
        waitFor("itinerary-create-private")
        ui.onNodeWithTag("itinerary-title").assertTextEquals(f.plan.itinerary.title)
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().assertIsEnabled()
        ui.onNodeWithTag("itinerary-create-public").performScrollTo().assertIsEnabled()
        val addSpot = ui.onNodeWithTag("travel-add-spot").performScrollTo().assertIsEnabled()
        // Single-day drafts use the same compact filled button with a 48 dp hit area.
        addSpot.assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
        val face = addSpot.captureToImage().asAndroidBitmap()
        val x = face.width / 8
        val fill = face.getPixel(x, face.height / 2)
        val painted = (0 until face.height).count { face.getPixel(x, it) == fill }
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(48f * density, face.height.toFloat(), 1f)
        assertEquals((face.height - 2 * (4f * density).roundToInt()).toFloat(), painted.toFloat(), 1f)
        addSpot.performClick()
        waitFor("catalog-search")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("itinerary-back")
        ui.onNodeWithTag("itinerary-back").performScrollTo().performClick()
        waitFor("itinerary-list")
        ui.onAllNodesWithText("1 itinerary").assertCountEquals(2)
    }

    @Test fun organizerEditsSpotNotesAndChoosesPublicFields() {
        val f = launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.base.planId}").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-create-public").performScrollTo().performClick()
        waitFor("trip-create-form")
        ui.onNodeWithText("Buat Open Trip").assertIsDisplayed()
        ui.onNodeWithText("Masuk lewat sisi utara.", useUnmergedTree = true).performScrollTo()
        val add = ui.onNodeWithText("Tambah catatan", substring = true)
        add.performScrollTo().assertIsDisplayed()
        capture("create-trip-notes", "trip-create-form")
        add.performClick()
        waitFor("trip-visit-note")
        val field = ui.onNodeWithTag("trip-visit-note")
        field.performClick().performTextReplacement("Draf sementara")
        ui.onNodeWithTag("trip-visit-note-clear").performClick()
        ui.onNodeWithTag("trip-visit-note-clear").assertDoesNotExist()
        field.performTextReplacement(note)
        capture("trip-note-field", "trip-visit-note")
        ui.onNodeWithTag("trip-visit-details-save").performClick()
        ui.onNodeWithText(note, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        // The optional meeting point and activity stay collapsed. Solo participation is always discoverable.
        ui.onNodeWithTag("meeting-area").assertDoesNotExist()
        ui.onNodeWithTag("solo-friendly-null").performScrollTo().assertIsDisplayed().assertIsSelected()
        ui.onNodeWithTag("solo-friendly-false").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithTag("solo-friendly-true").performScrollTo().performClick().assertIsSelected()
        capture("public-trip-solo", "public-trip-fields")
        ui.onNodeWithText("Informasi publik (opsional)").performScrollTo().performClick()
        ui.onNodeWithTag("meeting-area").performScrollTo().performTextReplacement("a".repeat(121))
        ui.onNodeWithTag("trip-create-submit").assertIsNotEnabled()
        ui.onNodeWithTag("meeting-area").performTextReplacement("Kawasan Candi")
        ui.onNodeWithTag("activity-label").performScrollTo().performTextReplacement("Jalan santai")
        // Close the IME before capturing the fields so the window is back at its normal height.
        val ime = androidx.core.view.WindowInsetsCompat.Type.ime()
        ui.runOnUiThread {
            val window = ui.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(ime)
        }
        ui.waitUntil(5_000) {
            ui.runOnUiThread {
                androidx.core.view.ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.isVisible(ime) == false
            }
        }
        ui.waitForIdle()
        ui.onNodeWithTag("solo-friendly-true").performScrollTo().assertIsSelected()
        capture("public-trip-fields", "public-trip-fields")
        ui.onNodeWithTag("trip-create-submit").performScrollTo().assertIsEnabled().performClick()
        waitFor("trip-share-timing")
        ui.onNodeWithTag("trip-public-info-review").assertExists()
        ui.onNodeWithText("Kawasan Candi", substring = true).assertExists()
        ui.onNodeWithText("Tinjau Open Trip").assertIsDisplayed()
        val timing = ui.onNodeWithTag("trip-share-timing")
        val notes = ui.onNodeWithTag("trip-share-notes")
        timing.performScrollTo().assertIsOff()
        notes.performScrollTo().assertIsOff()
        capture("trip-review-private", "trip-share-notes")
        timing.performClick().assertIsOn()
        notes.assertIsOff().performClick().assertIsOn()
        notes.performScrollTo().assertIsOn()
        capture("trip-review-approved", "trip-share-notes")
        ui.onNodeWithText("Tip pribadi", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Arahan pribadi", substring = true).assertDoesNotExist()
    }
}
