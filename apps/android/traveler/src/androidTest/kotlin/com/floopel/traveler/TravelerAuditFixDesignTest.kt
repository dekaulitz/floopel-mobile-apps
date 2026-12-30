package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic data only. Production UI, real Compose layout, no backend/account writes. */
@RunWith(AndroidJUnit4::class)
class TravelerAuditFixDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val quest = QuestRunning("participation", "Jejak budaya Magelang", "active", 2, 4, emptyMap())
    private fun launch(runtime: TravelerRuntime = f.runtime, home: Boolean = true) {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(if (home) "home-content" else "traveler-viewport").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun runtime(identity: TravelerIdentity = f.runtime.identity, catalog: TravelerCatalog = f.runtime.catalog,
        itineraries: TravelerItineraryRepository = f.runtime.itineraries, public: TravelerPublicRepository = f.runtime.publicContent,
        registration: TravelerRegistrationRepository = f.runtime.registration) = f.runtime.let { r ->
        TravelerRuntime(identity, catalog, itineraries, r.distribution, r.trips, r.notifications, r.account, r.legal,
            registration, public, r.savedSpots, r.questGroups, r.newOperationKey, r.startup, comments = r.comments)
    }
    private fun withQuests(vararg items: QuestRunning) {
        val identity = f.base.identityState.value
        f.base.identityState.value = identity.copy(passport = identity.passport!!.copy(running = items.toList()))
        launch()
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("audit-fixes")!!.resolve("$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun carouselPreservesAllActiveParticipationsIncludingSuspendedOnes() {
        withQuests(quest, quest.copy(id = "paused", executionStatus = "suspended"), quest.copy(id = "last"))
        val rail = ui.onNodeWithTag("home-quests")
        ui.onNodeWithTag("home-quest-participation").assertIsEnabled().assert(hasText("2 dari 4 aktivitas", substring = true))
        rail.performScrollToKey("paused")
        ui.onNodeWithTag("home-quest-paused").assert(hasText("Lihat status"))
            .assert(hasText("Ditangguhkan", substring = true)).performClick()
        ui.onNodeWithTag("home-quest-status").assertIsDisplayed()
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("home-quest-status").fetchSemanticsNodes().isEmpty() }
        rail.performScrollToKey("last")
        ui.onNodeWithTag("home-quest-last").assertIsEnabled().assertIsDisplayed()
        capture("home-quest-carousel")
    }
    @Test fun singleQuestLinksToParticipationProgressWithoutInventingRewards() {
        withQuests(quest)
        ui.onNodeWithText("QUEST HARIAN", substring = true).assertDoesNotExist()
        val card = ui.onNodeWithTag("home-quest-participation").assert(hasText("Lanjutkan Quest"))
        capture("home-quest-running")
        card.performClick()
        ui.onNodeWithTag("home-content").assertDoesNotExist()
    }
    @Test fun noQuestsHideTheCarouselAndKeepTheShortcut() {
        withQuests()
        ui.onNodeWithTag("home-quests").assertDoesNotExist()
        ui.onNode(hasText("Quest") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performClick()
        ui.onNodeWithTag("quest-catalog").assertExists()
    }
    @Test fun allSpotsShowKnownRatingsAndExplicitUnknownValuesWithoutFakeZero() {
        val unknown = f.secondSpot.copy(aiReference = null, commentCount = null)
        val catalog = object : TravelerCatalog by f.runtime.catalog {
            override suspend fun browse(kind: CatalogKind, locale: String, page: Int, storyType: StoryType?, locationId: String?, parentId: String?) =
                if (kind == CatalogKind.SPOT) CatalogResult.Ready(CatalogPage(listOf(f.spot, unknown), 1, 1, 2))
                else f.runtime.catalog.browse(kind, locale, page, storyType, locationId, parentId)
        }
        launch(runtime(catalog = catalog))
        ui.onNode(hasText("Spot") and hasAnyAncestor(hasTestTag("home-shortcuts"))).performClick()
        ui.onNodeWithTag("catalog-rating-${f.spot.id}", useUnmergedTree = true).assert(hasAnyDescendant(hasText("4,8")))
        ui.onNodeWithTag("catalog-rating-${unknown.id}", useUnmergedTree = true).assert(hasAnyDescendant(hasText("—")))
        ui.onNodeWithTag("catalog-rating-${unknown.id}", useUnmergedTree = true).assert(hasAnyDescendant(hasText("— komentar")))
        ui.onNodeWithText("0,0", useUnmergedTree = true).assertDoesNotExist(); capture("all-spot-ratings")
    }
    @Test fun anEmptyOwnedPlanListStillAllowsCreatingAPlanAndAddingTheSelectedSpot() {
        createPlanFromSpot(failFirstTitle = true)
    }

    @Test fun chooseDayAfterCreatingPlanRequiresSeparateVisitConfirmation() {
        createPlanFromSpot(failFirstTitle = false)
    }

    @Test fun firstSavedVisitUsesOneDayCardWithoutDragAndKeepsEditorAndRemoval() {
        createPlanFromSpot(failFirstTitle = false)
        ui.onNodeWithTag("spot-confirm-plan").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("added-visit-more").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("added-visit-more").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("first-visit-remove").fetchSemanticsNodes().isNotEmpty() }
        val day = ui.onNodeWithTag("travel-day-1").assertIsSelected()
        ui.onAllNodesWithText("Hari 1").assertCountEquals(1)
        day.assert(hasText("Jelajah kota")).assert(hasText("1 Spot"))
        assertEquals(ui.onNodeWithTag("travel-days").fetchSemanticsNode().boundsInRoot.width,
            day.fetchSemanticsNode().boundsInRoot.width, 1f)
        ui.onNodeWithTag("travel-drag-0-0").assertDoesNotExist()
        ui.onNodeWithTag("travel-add-spot").assertIsEnabled().assertTextEquals("Tambah Spot ke hari 1")
        ui.onNodeWithTag("plan-suggestion").assertHasClickAction()
        ui.onNodeWithText("Kembali ke peta").assertHasClickAction()
        ui.onNodeWithTag("itinerary-stop").assert(hasText("Spot simulasi"))
        ui.runOnIdle {
            val insets = ViewCompat.getRootWindowInsets(ui.activity.window.decorView)
            assertFalse("The keyboard obscures the saved visit", insets?.isVisible(WindowInsetsCompat.Type.ime()) == true)
        }
        ui.onRoot().captureToImage()
        capture("first-visit")
        ui.onNodeWithTag("first-visit-remove").performScrollTo().performClick()
        ui.onNodeWithText("Batal").performClick()
        ui.onNodeWithTag("itinerary-stop").performScrollTo().performClick()
        ui.onNodeWithTag("stop-editor").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("first-visit-remove").fetchSemanticsNodes().isNotEmpty() }
        day.performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("itinerary-summary").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("first-visit-remove").assertDoesNotExist()
        ui.onNodeWithTag("travel-drag-0-0").assertDoesNotExist()
        assertEquals(1, f.base.stopCalls.get())
        assertEquals(f.spot.id, f.base.plan.stops.single().spotId)
    }

    private fun createPlanFromSpot(failFirstTitle: Boolean) {
        val created = CopyOnWriteArrayList<ItineraryDraft>()
        val dayTitles = CopyOnWriteArrayList<String>()
        val photos = ui.activity.getExternalFilesDir("draft-photos")
        val cover = photos?.resolve("arch.jpg")?.takeIf { it.isFile }?.absolutePath
        val suggestion = photos?.resolve("gate.jpg")?.takeIf { it.isFile }?.absolutePath
        val catalog = object : TravelerCatalog by f.runtime.catalog {
            private val places = listOf(f.spot.copy(coverUrl = cover), f.secondSpot.copy(coverUrl = suggestion))
            override suspend fun spots(locale: String, locationId: String?, perPage: Int) = CatalogResult.Ready(places)
            override suspend fun discoverySpots(locale: String, center: GeoPoint?, locationId: String?) = CatalogResult.Ready(places)
        }
        val itineraries = object : TravelerItineraryRepository by f.runtime.itineraries {
            override suspend fun mine(): CatalogResult<List<OwnedItinerary>> = CatalogResult.Ready(emptyList())
            override suspend fun create(draft: ItineraryDraft): ItineraryWriteResult<OwnedItineraryDetail> {
                created += draft
                f.base.plan = f.base.plan.copy(itinerary = f.base.plan.itinerary.copy(
                    title = draft.title, stops = 0, isOwner = true,
                    locations = listOf(LocationReference(f.location.id, f.location.title, f.location.slug, "city"))),
                    stops = emptyList(), spotCoverUrls = cover?.let { mapOf(f.spot.id to it) }.orEmpty())
                return ItineraryWriteResult.Completed(f.base.plan)
            }
            override suspend fun titleDay(id: String, day: Int, title: String): CatalogResult<OwnedItineraryDetail> {
                dayTitles += title
                if (failFirstTitle && dayTitles.size == 1) return CatalogResult.NetworkError
                f.base.plan = f.base.plan.copy(dayTitles = mapOf(day to title))
                return CatalogResult.Ready(f.base.plan)
            }
        }
        launch(runtime(catalog = catalog, itineraries = itineraries))
        ui.onAllNodesWithText("Spot simulasi").onFirst().performClick()
        ui.onNodeWithText("Tambah ke itinerary").performScrollTo().performClick()
        ui.onNodeWithTag("spot-create-plan").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("spot-new-plan-title").assertExists()
        ui.onNodeWithTag("spot-first-day").performScrollTo().performTextReplacement("Jelajah kota")
        capture("create-plan-with-spot")
        ui.onNodeWithTag("spot-create-and-add").performScrollTo().performClick()
        ui.waitUntil(5_000) { created.size == 1 }
        assertNull(created.single().initialSpotId)
        if (!failFirstTitle) {
            ui.waitUntil(8_000) { ui.onAllNodesWithText("Jelajah kota").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithTag("spot-day-order").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Pilih hari").assertExists()
            ui.onNodeWithTag("spot-day-order").assertIsEnabled()
            ui.onNodeWithTag("spot-day-new").assertIsEnabled()
            ui.onNodeWithTag("spot-confirm-plan").assertDoesNotExist()
            ui.onNodeWithText("Jelajah kota").performClick()
            ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("spot-confirm-plan") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("Jelajah kota"), dayTitles.toList())
            assertEquals(0, f.base.stopCalls.get())
            return
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-retry-day").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("spot-confirm-plan").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("spot-retry-day").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-retry-day").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("spot-add-day").performScrollTo().performClick()
        ui.onNodeWithText("Hari 1 · Jelajah kota").performClick()
        assertEquals(listOf("Jelajah kota", "Jelajah kota"), dayTitles.toList())
        assertEquals(0, f.base.stopCalls.get())
        ui.onNodeWithTag("spot-confirm-plan").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("added-visit").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("added-visit-remove").performClick()
        ui.onNodeWithText("Batal").performClick()
        ui.onNodeWithTag("added-visit-edit").assertIsDisplayed()
        assertEquals(1, f.base.plan.stops.size)
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("spot-detail-content").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, created.size)
        assertEquals(1, f.base.stopCalls.get())
        assertEquals(f.spot.id, f.base.plan.stops.single().spotId)
    }
    @Test fun communityNetworkStateUsesTheFigmaArtworkAndRetryRestoresTheFeed() {
        var result: CatalogResult<PublicFeedPage> = CatalogResult.NetworkError
        val public = object : TravelerPublicRepository by f.runtime.publicContent {
            override suspend fun searchItineraries(query: String, locationId: String?, page: Int, filter: FeedFilter) = result
        }
        launch(runtime(public = public)); ui.onNodeWithTag("navigation-community").performClick()
        ui.onNodeWithText("Periksa koneksi internet dan coba lagi.").assertExists()
        val density = ui.activity.resources.displayMetrics.density
        val artwork = ui.onNodeWithTag("community-status-illustration").fetchSemanticsNode().boundsInRoot
        assertEquals(192 * density, artwork.width, 1f); assertEquals(128 * density, artwork.height, 1f)
        capture("community-network")
        result = CatalogResult.Ready(PublicFeedPage(emptyList(), 0, 0)); ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithText("Belum ada itinerary publik.").assertExists(); capture("community-empty")
        ui.onNodeWithTag("community-filter").assertHasClickAction()
    }
    @Test fun verificationHasSixDigitPasteResendCooldownAndNeverVerifiesAutomatically() {
        f.base.identityState.value = f.base.identityState.value.copy(signedIn = false)
        val verify = CopyOnWriteArrayList<String>(); val resend = AtomicInteger()
        val identity = object : TravelerIdentity by f.runtime.identity { override suspend fun verifyEmail(email: String, code: String) { verify += code } }
        val registration = object : TravelerRegistrationRepository by f.runtime.registration {
            override suspend fun references(locale: String) = RegistrationResult.Ready(RegistrationReferences(
                LegalDocument("terms", "1", "id", "<p>Dokumen syarat simulasi.</p>", "terms"),
                LegalDocument("privacy", "1", "id", "<p>Dokumen privasi simulasi.</p>", "privacy"), listOf(NationalityOption("ID", "Indonesia"))))
            override suspend fun register(draft: RegistrationDraft, key: String): RegistrationResult<String> {
                assertEquals("FixtureTesting123", draft.password)
                assertEquals("traveler_fixture", draft.username)
                assertEquals("ID", draft.nationalityCode)
                assertEquals("2000-02-29", draft.dateOfBirth)
                return RegistrationResult.Ready("fixture-registration")
            }
            override suspend fun resend(email: String): RegistrationResult<Int> { resend.incrementAndGet(); return RegistrationResult.Ready(60) }
        }
        launch(runtime(identity = identity, registration = registration), home = false)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("login-register").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("login-register").performScrollTo().assertHasClickAction().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("registration-first").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("registration-first").performTextInput("Traveler")
        ui.onNodeWithTag("registration-last").performTextInput("Simulasi")
        ui.onNodeWithTag("registration-email").performScrollTo().performTextInput("fixture@example.invalid")
        ui.onNodeWithTag("registration-password").performScrollTo().performTextInput("FixtureTesting123")
        ui.onNodeWithTag("registration-username").performScrollTo().performTextInput("Traveler_Fixture")
        ui.chooseLeapDayBirthday()
        ui.onNodeWithTag("account-nationality").performScrollTo().performClick()
        ui.onNodeWithTag("nationality-ID").performClick()
        ui.onNodeWithTag("registration-read-terms").performScrollTo().performClick()
        ui.onNodeWithTag("registration-document-action").performClick()
        ui.onNodeWithTag("registration-continue").assertIsNotEnabled()
        ui.onNodeWithTag("registration-accept-privacy").performScrollTo().performClick()
        ui.onNodeWithTag("registration-continue").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("verification-code").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("verification-submit").assertIsNotEnabled()
        ui.onNodeWithTag("verification-code").performTextInput("12a34567")
        ui.onNodeWithTag("verification-submit").assertIsEnabled(); assertTrue(verify.isEmpty())
        ui.onNodeWithTag("verification-resend").performScrollTo().performClick()
        ui.onNodeWithTag("verification-secondary").performClick()
        assertEquals(0, resend.get())
        ui.onNodeWithTag("verification-submit").assertIsEnabled()
        ui.onNodeWithTag("verification-resend").performScrollTo().performClick()
        ui.onNodeWithTag("verification-primary").performClick()
        ui.waitUntil(5000) { resend.get() == 1 && ui.onAllNodesWithTag("verification-code").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(5_000) {
            androidx.core.view.ViewCompat.getRootWindowInsets(ui.activity.window.decorView)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) != true
        }
        ui.onNodeWithTag("verification-resend").assertIsNotEnabled(); assertEquals(1, resend.get()); capture("verification-ready")
        ui.onNodeWithTag("verification-submit").assertIsNotEnabled()
        ui.onNodeWithTag("verification-code").performTextInput("123456")
        ui.onNodeWithTag("verification-submit").assertIsEnabled()
        ui.onNodeWithTag("verification-resend").assertIsNotEnabled()
        assertTrue(verify.isEmpty())
        ui.onNodeWithTag("verification-submit").performScrollTo().performClick()
        ui.waitUntil(5_000) { verify.size == 1 }; assertEquals("123456", verify.single())
    }
}
