package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Figma geometry and native interactions with synthetic domain repositories; no live provider is implied. */
@RunWith(AndroidJUnit4::class)
class TravelerFigmaDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun launch(
        f: TravelerFigmaFixture = TravelerFigmaFixture(),
        scale: Float = 1f,
        width: Int = 800,
        mapLocation: (suspend () -> GeoPoint?)? = null,
        mapLocationStatus: () -> TravelerMapLocationStatus = { TravelerMapLocationStatus.UNAVAILABLE },
    ): TravelerFigmaFixture {
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).run {
                isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true
            }
        }
        ui.setContent {
            IndonesianTestContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    Box(Modifier.widthIn(max = width.dp)) {
                        TravelerApp(f.runtime, {}, mapLocation = mapLocation, mapLocationStatus = mapLocationStatus,
                            backHandler = { enabled, back -> BackHandler(enabled, back) })
                    }
                }
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithContentDescription("Notifikasi").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun profile() { ui.onAllNodesWithText("Profile").onLast().performClick(); ui.onNodeWithTag("profile-avatar").assertExists() }
    private fun publicProfile() {
        profile(); ui.onNodeWithText("Profil publik").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("profile-tab-itineraries").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun publicTripShowsJoinedNamesAndInitialsWithoutPhotoPermission() {
        launch()
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("market-capacity").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("market-capacity").performScrollTo().performClick()
        ui.onNodeWithTag("open-trip-participants").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Mira Sari").assertIsDisplayed()
        ui.onNode(hasText("MS") and hasAnyAncestor(hasTestTag("open-trip-participants")), useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Bayu Aji").assertIsDisplayed()
        capture("open-trip-participants")
    }

    private fun openSpot() {
        ui.onNodeWithTag("home-content").performScrollToKey("spots")
        ui.onAllNodesWithText("Spot simulasi").onFirst().performScrollTo().performClick()
        ui.onNodeWithTag("spot-detail-content").assertIsDisplayed()
    }
    private fun openSpotDiscussion() {
        ui.onNodeWithTag("spot-detail-content").performScrollToKey("discussion")
        ui.onNodeWithText("Diskusi tempat").performScrollTo().performClick()
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        val folder = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("figma-audit"))
        folder.mkdirs()
        val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        folder.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun scrollSpotTo(text: String) {
        ui.onNodeWithTag("spot-detail-content").performScrollToNode(hasText(text))
        ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    @Test fun homeJournalBadgeAndHeaderActionsOpenInvitationsAndNotifications() {
        launch()
        val badge = ui.onNodeWithTag("home-notification-badge", useUnmergedTree = true)
        val envelope = ui.onNodeWithContentDescription("Undangan trip")
        val bell = ui.onNodeWithContentDescription("Notifikasi")
        val density = ui.activity.resources.displayMetrics.density
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-notification-badge", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val bounds = badge.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(20f * density, bounds.width, 1f)
        assertEquals(20f * density, bounds.height, 1f)
        val pixels = badge.captureToImage().toPixelMap()
        assertEquals(Color(0xFFEEF0FF), pixels[pixels.width / 4, pixels.height / 3])
        assertEquals(Color(0xFFEEF0FF), pixels[pixels.width * 3 / 4, pixels.height / 4])
        assertEquals(48f * density, envelope.fetchSemanticsNode().boundsInRoot.width, 1f)
        assertEquals(48f * density, bell.fetchSemanticsNode().boundsInRoot.width, 1f)
        assertTrue(envelope.fetchSemanticsNode().boundsInRoot.right <= bell.fetchSemanticsNode().boundsInRoot.left)
        capture("home-notification-actions")
        envelope.performClick()
        ui.onNodeWithText("Undangan trip").assertIsDisplayed()
        back()
        bell.performClick()
        ui.onNodeWithTag("notification-inbox").assertIsDisplayed()
    }

    @Test fun publicItineraryOverflowAndSeparateMarketOpenTheCorrectDetails() {
        val f = launch()
        ui.onNodeWithTag("navigation-community").performClick()
        val planId = f.base.publicPlan.id
        val planOptions = ui.onNodeWithTag("community-card-options-$planId").performScrollTo().assertIsDisplayed()
        assertEquals(48f * ui.activity.resources.displayMetrics.density, planOptions.fetchSemanticsNode().boundsInRoot.width, 1f)
        capture("community-public-itinerary-options")
        planOptions.performClick()
        ui.onNode(hasAnyAncestor(hasTestTag("community-card-open-$planId")) and hasClickAction())
            .assertTextContains("Lihat itinerary").performClick()
        ui.onNodeWithText(f.base.publicPlan.title).assertIsDisplayed()
        back()
        ui.onNodeWithTag("navigation-open_trips").performClick()
        ui.onNodeWithTag("trip-catalog-action").performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithTag("open-trip-cover").assertIsDisplayed()
    }

    @Test fun inboxSheetPreservesSelectionOnBackAndNeverAcknowledgesItems() {
        val f = launch(); ui.onNodeWithContentDescription("Notifikasi").performClick()
        ui.onNodeWithText("Undangan perjalanan simulasi").assertExists(); ui.onNodeWithText("Sudah dibaca", substring = true).assertExists()
        val density = ui.activity.resources.displayMetrics.density
        val filter = ui.onNodeWithContentDescription("Filter notifikasi")
        filter.performClick()
        ui.onNodeWithTag("notification-filter-all").assertIsSelected()
        assertEquals(48f * density, ui.onNodeWithTag("notification-filter-all").fetchSemanticsNode().boundsInRoot.height, 1f)
        capture("notifications-all")
        ui.onNodeWithTag("notification-filter-system").performClick()
        ui.onNodeWithText("Undangan perjalanan simulasi").assertDoesNotExist(); ui.onNodeWithText("Pembaruan sistem simulasi").assertExists()
        assertEquals(0, f.base.ackCalls.get()); capture("notifications-system")
        filter.performClick()
        ui.onNodeWithTag("notification-filter-system").assertIsSelected()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        ui.waitForIdle()
        ui.onNodeWithTag("notification-filter-all").assertDoesNotExist()
        ui.onNodeWithText("Pembaruan sistem simulasi").assertExists()
        ui.onNodeWithText("Undangan perjalanan simulasi").assertDoesNotExist()
        filter.performClick()
        ui.onNodeWithTag("notification-filter-all").performClick()
        ui.onNodeWithText("Undangan perjalanan simulasi").assertExists()
        assertEquals(0, f.base.ackCalls.get())
        ui.onNodeWithTag("notification-inbox").performScrollToNode(hasTestTag("notification-enable"))
        ui.onNodeWithTag("notification-enable").performClick()
        ui.onNodeWithText("Kabar perjalanan").assertIsDisplayed()
        ui.onNodeWithText("Notifikasi ke perangkat belum tersedia.", substring = true).assertExists()
        capture("notifications-device-unavailable")
        back()
        ui.onNodeWithTag("notification-inbox").assertExists()
    }
    @Test fun emptyInboxOpensPushSettingsAndFailedInboxCanRetry() {
        val f = TravelerFigmaFixture(); f.notificationResult = CatalogResult.Ready(NotificationPage(emptyList(), 1, 20, 0, 0)); launch(f)
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        ui.onNodeWithText("Belum ada kabar").assertIsDisplayed()
        capture("notifications-empty")
        ui.onNodeWithTag("notification-enable").performClick()
        ui.onNodeWithText("Kabar perjalanan").assertIsDisplayed()
        back(); back()
        f.notificationResult = CatalogResult.NetworkError
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Notifikasi belum bisa dimuat").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Notifikasi belum bisa dimuat").assertIsDisplayed(); capture("notifications-error")
        f.notificationResult = CatalogResult.Ready(NotificationPage(listOf(f.unread), 1, 20, 1, 1))
        ui.onNodeWithText("Coba lagi").performClick(); ui.onNodeWithText("Undangan perjalanan simulasi").assertExists(); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun aNullDestinationPreviewStaysUnreadAfterAnActualRenderedFrameAndBack() {
        val f = TravelerFigmaFixture(); f.lookupResult = CatalogResult.Ready(f.unread.copy(targetUrl = null)); launch(f)
        ui.onNodeWithContentDescription("Notifikasi").performClick(); ui.onNodeWithText("Undangan perjalanan simulasi").performClick()
        ui.onNodeWithText("Detail notifikasi").assertIsDisplayed(); capture("notifications-null-target-preview")
        assertEquals(0, f.base.ackCalls.get()); ui.onNodeWithText("Kembali ke notifikasi").performClick(); ui.waitForIdle(); assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun inboxSkeletonWaitsForFirstPageAndRefreshKeepsTheLoadedRows() {
        val f = TravelerFigmaFixture()
        val initial = CompletableDeferred<Unit>()
        val refresh = CompletableDeferred<Unit>()
        val requested = AtomicInteger()
        f.beforeInbox = { if (requested.incrementAndGet() == 1) initial.await() else refresh.await() }
        launch(f)
        try {
            ui.onNodeWithContentDescription("Notifikasi").performClick()
            val loading = ui.onNodeWithTag("loading-rows")
            loading.assertIsDisplayed().assertContentDescriptionEquals("Memuat…")
            ui.onNodeWithText("Memuat notifikasi").assertDoesNotExist()
            ui.onNodeWithText("Belum ada kabar").assertDoesNotExist()
            ui.onNodeWithTag("notification-enable").assertDoesNotExist()
            initial.complete(Unit)
            val row = "notification-card-${f.unread.id}"
            ui.waitUntil(5_000) { ui.onAllNodesWithTag(row).fetchSemanticsNodes().isNotEmpty() }
            loading.assertDoesNotExist()
            ui.onNodeWithTag("notification-inbox").performTouchInput { swipeDown() }
            ui.waitUntil(5_000) { requested.get() > 1 }
            ui.onNodeWithTag(row).assertIsDisplayed()
            loading.assertDoesNotExist()
            assertEquals(2, requested.get())
            assertEquals(0, f.base.ackCalls.get())
        } finally {
            initial.complete(Unit)
            refresh.complete(Unit)
        }
    }

    @Test fun notificationLookupShowsOpeningAndUnavailableWithoutAcknowledgement() {
        val f = TravelerFigmaFixture(); val gate = CompletableDeferred<Unit>(); f.beforeLookup = { gate.await() }; f.lookupResult = CatalogResult.HttpError(404); launch(f)
        ui.onNodeWithContentDescription("Notifikasi").performClick(); ui.onNodeWithText("Undangan perjalanan simulasi").performClick()
        ui.onNodeWithText("Detail notifikasi").assertIsDisplayed()
        ui.onNodeWithTag("loading-rows").assertIsDisplayed().assertContentDescriptionEquals("Memuat…")
        ui.onNodeWithText("Memeriksa pembaruanmu").assertDoesNotExist()
        ui.onNodeWithTag("notification-open-invitation").assertDoesNotExist()
        capture("notifications-opening")
        gate.complete(Unit)
        ui.onNodeWithText("Tujuan tidak tersedia").assertIsDisplayed()
        ui.onNodeWithText("Pesan tetap belum dibaca.").assertIsDisplayed()
        capture("notifications-unavailable")
        assertEquals(0, f.base.ackCalls.get())
        ui.onNodeWithText("Kembali ke inbox").performClick()
        f.lookupResult = CatalogResult.HttpError(403)
        ui.onNodeWithText("Undangan perjalanan simulasi").performClick()
        ui.onNodeWithText("Akses berubah").assertIsDisplayed()
        ui.onNodeWithText("Kamu tidak memiliki akses saat ini.").assertIsDisplayed()
        ui.onNodeWithText("Tujuan sudah tidak tersedia.").assertDoesNotExist()
        ui.onNodeWithText("Kembali ke inbox").performClick()
        ui.onNodeWithTag("notification-inbox").assertExists()
        assertEquals(0, f.base.ackCalls.get())
    }
    @Test fun personalProfileHasCompactPassportSummaryAndPinnedHeader() {
        launch(); profile(); val density = ui.activity.resources.displayMetrics.density
        val avatar = ui.onNodeWithTag("profile-avatar").fetchSemanticsNode().boundsInRoot
        assertEquals(70f * density, avatar.width, 1f); assertEquals(70f * density, avatar.height, 1f)
        ui.onNodeWithText("Edit profil").assertIsDisplayed()
        val passport = ui.onNodeWithTag("profile-passport").assertHasClickAction()
        passport.assert(hasText("1.250 XP", substring = true))
        ui.onNodeWithText("XP menuju level berikutnya", substring = true).assertDoesNotExist()
        ui.onAllNodes(hasAnyAncestor(hasTestTag("profile-passport")) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            .assertCountEquals(0)
        capture("profile-personal")
        ui.onNodeWithText("Edit profil").performClick(); ui.onNodeWithText("Simpan profil").performScrollTo().assertIsNotEnabled(); capture("profile-editor")
    }
    @Test fun personalProfileShowsTheResolvedAreaBelowUsernameAfterPermissionAndStopsShowingItAfterRevocation() {
        val f = TravelerFigmaFixture()
        val point = AtomicReference(GeoPoint(-7.4, 110.2))
        val status = AtomicReference(TravelerMapLocationStatus.PERMISSION_REQUIRED)
        val deviceReads = AtomicInteger()
        f.deviceArea = DeviceAdministrativeArea("Magelang", "Jawa Tengah", "Indonesia", "ID")

        launch(f, mapLocation = { deviceReads.incrementAndGet(); point.get() }, mapLocationStatus = status::get)
        profile()
        val area = ui.onNodeWithTag("profile-device-location")
        area.assertDoesNotExist()
        assertEquals(0, deviceReads.get())
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        status.set(TravelerMapLocationStatus.READY)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("profile-device-location").fetchSemanticsNodes().isNotEmpty() }
        area.assertTextEquals("Magelang, Jawa Tengah").assertIsDisplayed()
        val username = ui.onNodeWithText("@${f.profile.username}").fetchSemanticsNode().boundsInRoot
        assertTrue(area.fetchSemanticsNode().boundsInRoot.top >= username.bottom)
        assertEquals(listOf(point.get()), f.deviceAreaQueries.toList())
        capture("profile-device-area")

        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        point.set(GeoPoint(3.14, 101.69))
        f.deviceArea = DeviceAdministrativeArea(null, null, "Malaysia", "MY")
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Malaysia").fetchSemanticsNodes().isNotEmpty() }
        area.assertTextEquals("Malaysia")
        assertEquals(point.get(), f.deviceAreaQueries.last())

        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        status.set(TravelerMapLocationStatus.PERMISSION_REQUIRED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        area.assertDoesNotExist()
        assertEquals(2, deviceReads.get())
    }
    @Test fun ownPublicProfileShowsPersonalSavedSpotsAndPublishedItineraries() {
        val f = launch()
        publicProfile()
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(50f * density, ui.onNodeWithTag("profile-tab-itineraries").fetchSemanticsNode().boundsInRoot.height, 1f)
        ui.onNodeWithText("Pribadi").assertDoesNotExist()
        ui.onNodeWithText("Saved Spot").assertDoesNotExist()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("private-saved-${f.spot.id}").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-tab-itineraries").performClick()
        ui.onNodeWithTag("profile-itinerary-${f.base.publicPlan.id}").assertIsDisplayed()
    }

    @Test fun allSpotArchiveDisplaysCatalogRowsAndShowsTheExactThousandCommentBoundary() {
        val f = launch()
        ui.onNode(hasText("Spot") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performScrollTo().performClick()
        ui.onNodeWithText("Daftar Spot").assertExists()
        ui.onNodeWithTag("catalog-search").assertHasClickAction()
        ui.onNodeWithText("Semua lokasi").assertDoesNotExist()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        val density = ui.activity.resources.displayMetrics.density
        val photo = ui.onNodeWithTag("all-spot-image-${f.spot.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val row = ui.onNodeWithTag("all-spot-row-${f.spot.id}").fetchSemanticsNode().boundsInRoot
        assertEquals(88 * density, photo.width, 1f); assertEquals(20 * density, photo.left, 1f)
        assertEquals(82 * density, photo.height, 1f)
        assertTrue(row.height >= photo.height + 28 * density - 2f)
        ui.onNodeWithText("1.000 komentar", substring = true, useUnmergedTree = true).assertExists(); capture("all-spots-global")
    }
    @Test fun allSpotsKeepsTheLocationScopeChipAndBackContextWhenChangingScope() {
        val f = launch(); openSpot()
        ui.onNodeWithTag("spot-location-link").performScrollTo().performClick()
        ui.onNodeWithTag("location-detail").performScrollToNode(hasTestTag("location-spots-heading"))
        ui.onNodeWithTag("location-spots-heading").performClick()
        val locationChip = hasText("Magelang") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        ui.onNodeWithTag("all-spots").assertIsDisplayed()
        ui.onNode(locationChip).assertIsSelected()
        assertTrue(f.reads.any { it == "browse:SPOT:${f.location.id}:1" }); capture("all-spots-scoped")
        ui.onNodeWithText("Semua lokasi").performClick()
        ui.onNodeWithText("Semua lokasi").assertIsSelected()
        ui.onNode(locationChip).assertIsNotSelected(); capture("all-spots-global-from-location")
        ui.onNode(locationChip).performClick()
        ui.onNode(locationChip).assertIsSelected()
        back(); ui.onNodeWithTag("location-detail").assertExists()
    }
    @Test fun spotDetailUsesTheGalleryAndHorizontalRelationsWithAVerticalOpenTripList() {
        val f = launch(); openSpot()
        ui.onNodeWithTag("spot-gallery-hero").assertIsDisplayed()
        ui.onNodeWithTag("spot-location-link").assertHasClickAction().assertTextContains("Magelang", substring = true)
        capture("spot-detail-summary")
        ui.onNodeWithTag("spot-detail-content").performScrollToKey("discussion")
        ui.onNodeWithTag("spot-comments-open").assertIsDisplayed()
        val density = ui.activity.resources.displayMetrics.density
        ui.onNodeWithTag("spot-detail-content").performScrollToKey("nearby")
        ui.onNodeWithTag("nearby-spot-image-${f.secondSpot.id}", useUnmergedTree = true).assertIsDisplayed()
        val nearby = ui.onNodeWithTag("nearby-spot-image-${f.secondSpot.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(202 * density, nearby.width, 1f); assertEquals(122 * density, nearby.height, 1f)
        scrollSpotTo(f.quest.title)
        scrollSpotTo("Ada di Open Trip")
        assertEquals(f.spot.id, f.tripQueries.last().spotId); capture("spot-detail-quest-trips")
        ui.onNodeWithTag("spot-trip-image-${f.base.openTrip.id}", useUnmergedTree = true).performScrollTo()
        val trip = ui.onNodeWithTag("spot-trip-image-${f.base.openTrip.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(72 * density, trip.width, 1f); assertEquals(96 * density, trip.height, 1f)
        ui.onNodeWithText("Lihat katalog Open Trip").performScrollTo().assertHasClickAction()
        scrollSpotTo("Buka koleksi"); capture("spot-detail-collections")
        scrollSpotTo("Artikel terkait"); capture("spot-detail-articles")
    }
    @Test fun commentDraftSurvivesNativeSheetCloseAndReplyLikesUseTheConfirmedCount() {
        val f = launch(); openSpot(); openSpotDiscussion()
        val bounds = ui.onNodeWithTag("spot-comments-sheet").fetchSemanticsNode().boundsInWindow
        val metrics = ui.activity.resources.displayMetrics
        assertTrue("The comment sheet must anchor to the bottom of the device", bounds.bottom >= metrics.heightPixels - 50 * metrics.density)
        assertTrue("The comment sheet must leave the Figma scrim above it", bounds.top > 100 * metrics.density)
        ui.onNodeWithText("Komentar untuk pengujian UI.").assertExists()
        ui.onNodeWithTag("discussion-time-comment").assertIsDisplayed()
        capture("spot-comments")
        ui.onNodeWithTag("spot-comment-draft").performTextInput("Draft komentar simulasi")
        ui.onNodeWithContentDescription("Tutup komentar").performClick()
        openSpotDiscussion(); ui.onNodeWithTag("spot-comment-draft").assertTextContains("Draft komentar simulasi")
        assertEquals(0, f.commentCreates.get()); capture("spot-comments-draft-restored")
        ui.onNodeWithText("Lihat 1 balasan").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Balasan simulasi.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("discussion-time-reply").performScrollTo().assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Sukai komentar").onLast().performClick()
        ui.onNodeWithText("4").assertExists(); capture("spot-comments-reply-like")
    }
    @Test fun theProfileAndNotificationControlsRemainUsableAt130PercentFont() {
        launch(scale = 1.3f); profile(); ui.onNodeWithText("Edit profil").assertIsDisplayed(); capture("profile-font-130")
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Notifikasi perangkat").performScrollTo().performClick()
        ui.onNodeWithText("Kabar perjalanan").assertIsDisplayed()
        ui.onNodeWithText("Notifikasi push").performScrollTo().assertIsDisplayed()
        capture("notifications-device-font-130")
    }
    @Test fun anUnknownCommentOutcomeIsVisibleInsideTheModalAndCannotResendTheSameDraft() {
        val f = TravelerFigmaFixture(); f.commentResult = CatalogResult.NetworkError; launch(f); openSpot()
        openSpotDiscussion()
        ui.onNodeWithTag("spot-comment-draft").performTextInput("Komentar simulasi tidak pasti")
        ui.onNodeWithContentDescription("Kirim komentar").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-comment-unknown").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Kirim komentar").assertIsNotEnabled(); assertEquals(1, f.commentCreates.get()); capture("spot-comments-unknown")
    }

    @Test fun allFiveRootTabsUseTheSameFigmaNavigationAndSubpagesUseBack() {
        launch()
        val ids = listOf("home", "community", "explorer", "open_trips", "profile")
        val density = ui.activity.resources.displayMetrics.density
        val first = ui.onNodeWithTag("traveler-navigation").fetchSemanticsNode().boundsInRoot
        // Child dp/sp measurements round separately at non-integer device densities.
        assertEquals(85f * density, first.height, 2 * density)
        ids.forEach { selected ->
            ui.onNodeWithTag("navigation-$selected").performClick()
            assertEquals(first, ui.onNodeWithTag("traveler-navigation").fetchSemanticsNode().boundsInRoot)
            ids.forEach { id ->
                val item = ui.onNodeWithTag("navigation-$id")
                if (id == selected) item.assertIsSelected() else item.assertIsNotSelected()
                assertTrue(item.fetchSemanticsNode().boundsInRoot.width >= 48f * density)
            }
            ids.forEach { id ->
                val target = ui.onNodeWithTag("navigation-$id").fetchSemanticsNode().boundsInRoot
                val icon = ui.onNode(hasTestTag("navigation-icon") and hasAnyAncestor(hasTestTag("navigation-$id")),
                    useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val compass = id == "explorer"
                assertEquals((if (compass) 78f else 68f) * density, target.height, 2f)
                assertEquals((if (compass) 26f else 22f) * density, icon.width, 1f)
                assertEquals(icon.width, icon.height, 1f)
                assertEquals(target.center.x, icon.center.x, 1f)
                assertEquals(first.top + (if (compass) 24f else 34f) * density, icon.center.y, 2f)
            }
            capture("navigation-$selected")
        }
        ui.onNodeWithText("Profil publik").performScrollTo().performClick(); ui.onNodeWithTag("traveler-navigation").assertDoesNotExist(); back()
        ui.onNodeWithContentDescription("Pengaturan").performClick(); ui.onNodeWithTag("traveler-navigation").assertDoesNotExist(); back()
        ui.onNodeWithTag("navigation-home").performClick()
        ui.onNodeWithContentDescription("Notifikasi").performClick(); ui.onNodeWithTag("traveler-navigation").assertDoesNotExist(); back()
        openSpot(); ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
    }

    @Test fun eachMainTabCanOpenEveryOtherTabWithoutMovingNavigation() {
        launch()
        val tabs = listOf("home", "community", "explorer", "open_trips", "profile")
        val bar = ui.onNodeWithTag("traveler-navigation")
        val original = bar.fetchSemanticsNode().boundsInRoot
        for (source in tabs) {
            for (target in tabs.filterNot { it == source }) {
                ui.onNodeWithTag("navigation-$source").performClick().assertIsSelected()
                ui.onNodeWithTag("navigation-$target").performClick().assertIsSelected()
                ui.onNodeWithTag("navigation-$source").assertIsNotSelected()
                assertEquals("$source to $target", original, bar.fetchSemanticsNode().boundsInRoot)
            }
        }
    }

    @Test fun navigationLabelsStayReadableAndIconsStayAlignedAtDoubledFontSize() {
        verifyLabels(400, 2f)
    }
    @Test fun compactNavigationKeepsAllWordsAt150Percent() {
        verifyLabels(320, 1.5f)
    }
    private fun verifyLabels(width: Int, scale: Float) {
        launch(scale = scale, width = width)
        listOf("Home", "Community", "Explorer", "Open Trip", "Profile").forEach { label ->
            val node = ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("traveler-navigation")), useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue("The full navigation label must fit: $label; " + layouts.joinToString { "size=${it.size}, lines=${it.lineCount}, widthOverflow=${it.didOverflowWidth}, heightOverflow=${it.didOverflowHeight}" }, layouts.isNotEmpty() && layouts.none { it.hasVisualOverflow || it.lineCount != 1 })
            node.assertIsDisplayed()
        }
        val icons = ui.onAllNodesWithTag("navigation-icon", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(5, icons.size)
        val density = ui.activity.resources.displayMetrics.density
        val labels = listOf("Home", "Community", "Explorer", "Open Trip", "Profile").map { label ->
            ui.onNode(hasText(label) and hasAnyAncestor(hasTestTag("traveler-navigation")), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
        }
        labels.forEach { assertEquals(labels.first().top, it.top, 2f) }
        icons.forEachIndexed { index, icon ->
            val elevation = if (index == 2) 10f * density else 0f
            assertEquals(icons.first().boundsInRoot.center.y - elevation, icon.boundsInRoot.center.y, 2f)
        }
        capture("navigation-$width-${(scale * 100).toInt()}")
        ui.onNodeWithTag("navigation-community").performClick(); ui.onNodeWithTag("navigation-community").assertIsSelected()
    }
}
