package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Production Compose screens, synthetic repository fixtures; no live provider or user account mutation. */
@RunWith(AndroidJUnit4::class)
class TravelerCompletenessDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fixture = TravelerFigmaFixture()
    private val restoration = StateRestorationTester(ui)
    private fun runtime(trips: TravelerTripRepository = fixture.runtime.trips,
        maintenance: TravelerSystemMaintenance? = null, updates: TravelerAppUpdateRepository? = null) = fixture.runtime.let { r ->
        TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup,
            settings = r.settings, comments = r.comments, systemMaintenance = maintenance, appUpdate = updates)
    }
    private fun launch(runtime: TravelerRuntime = runtime(), device: TravelerDeviceNotifications? = null, openUpdate: (String) -> Boolean = { false }) {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        restoration.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, deviceNotifications = device, photoPicker = { null }, openUpdate = openUpdate, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun profile() { ui.onNodeWithTag("navigation-profile").performClick() }
    private fun editProfile() { profile(); ui.onNodeWithText("Edit profil").performScrollTo().performClick() }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun waitTag(tag: String) { ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } }
    private fun capture(name: String, sheet: String? = null) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("completeness-audit"))
        directory.mkdirs()
        directory.resolve("$name.png").outputStream().use {
            (if (sheet == null) ui.onRoot() else ui.onNodeWithTag(sheet)).captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    @Test fun profileDraftSurvivesSavedStateRestorationAndShowsTheMappedSuccessPage() {
        launch(); editProfile()
        ui.onNodeWithTag("profile-edit-username").performTextReplacement("traveler_draft")
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithTag("profile-edit-username").assertTextContains("traveler_draft")
        ui.onNodeWithText("Simpan profil").performScrollTo().performClick()
        waitTag("action-result-heading")
        ui.onNodeWithTag("action-result-heading").assertTextEquals("Perubahan tersimpan.")
        ui.onNodeWithText("Kembali ke pengaturan").assertIsDisplayed()
        assertEquals(1, fixture.profileWrites.get()); capture("profile-saved")
    }
    @Test fun maintenanceChecksDoNotDiscardTheUnderlyingDraftOrReplayASave() {
        val notices = MutableStateFlow<SystemMaintenanceNotice?>(null)
        val gate = CompletableDeferred<Unit>()
        var probes = 0
        val maintenance = object : TravelerSystemMaintenance {
            override val maintenance = notices
            override fun maintenanceRetrySecondsRemaining() = 0L
            override suspend fun recheckSystemMaintenance(): Boolean { probes++; gate.await(); notices.value = null; return true }
        }
        launch(runtime(maintenance = maintenance)); editProfile()
        ui.onNodeWithTag("profile-edit-username").performTextReplacement("retained_draft")
        ui.runOnUiThread { notices.value = SystemMaintenanceNotice(1, 0) }
        waitTag("system-maintenance")
        ui.onNodeWithTag("profile-edit-username").assertDoesNotExist()
        back(); ui.onNodeWithTag("system-maintenance").assertIsDisplayed()
        capture("maintenance-ready")
        ui.onNodeWithTag("system-primary").performScrollTo().performClick()
        ui.waitUntil(5_000) { probes == 1 }
        ui.onNodeWithText("Memeriksa layanan…").assertExists(); capture("maintenance-checking")
        gate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("system-maintenance").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("profile-edit-username").assertTextContains("retained_draft")
        assertEquals(0, fixture.profileWrites.get()); assertEquals(1, probes)
    }
    @Test fun memberTransferIsConfirmedOnceAndRefreshesTheOrganizersCapabilities() = transferAndExit(false)
    @Test fun backAfterMemberTransferOpensTheTripAsParticipant() = transferAndExit(true)

    private fun transferAndExit(systemBack: Boolean) {
        val base = fixture.base
        val member = TripMember("participant", "arif_simulasi", "", TripRole.PARTICIPANT, true)
        var writes = 0
        val trips = object : TravelerTripRepository by base.trips {
            override suspend fun members(id: String) = CatalogResult.Ready(listOf(member))
            override suspend fun transferOrganizer(id: String, profileId: String, key: String): CatalogResult<Unit> {
                writes++; base.trip = base.trip.copy(role = TripCallerRole.PARTICIPANT); return CatalogResult.Ready(Unit)
            }
        }
        launch(runtime(trips)); profile()
        ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithText("Trip simulasi").performClick()
        ui.onNodeWithText("Kelola Trip").performScrollTo().performClick()
        ui.onNodeWithText("Anggota dan pengalihan pengelola").performScrollTo().performClick()
        ui.onNodeWithTag("trip-transfer-participant").performScrollTo().performClick()
        waitTag("action-result-heading")
        ui.onNodeWithTag("action-result-heading").assertTextEquals("Alihkan ke @arif_simulasi?")
        ui.onNodeWithTag("action-result-primary").assertTextEquals("Alihkan ke @arif_simulasi")
        ui.onNodeWithText("Kamu akan menjadi anggota biasa.").assertIsDisplayed()
        assertEquals(0, writes); capture("transfer-confirm")
        ui.onNodeWithTag("action-result-primary").performClick()
        ui.waitUntil(5_000) { writes == 1 && ui.onAllNodesWithText("@arif_simulasi kini menjadi organizer").fetchSemanticsNodes().isNotEmpty() }
        capture("transfer-success")
        waitTag("action-result-secondary")
        ui.onNodeWithTag("action-result-primary").assertTextEquals("Ke profil")
        val memberView = ui.onNodeWithTag("action-result-secondary").assertTextEquals("Lihat sebagai anggota")
        if (systemBack) back() else memberView.performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Keluar dari Trip").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Keluar dari Trip").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-manage").assertDoesNotExist()
        ui.onNodeWithTag("trip-transfer-participant").assertDoesNotExist()
        assertEquals(1, writes)
    }
    @Test fun organizerInvitationCanBeCancelledAndRequiresExplicitSend() {
        val base = fixture.base
        val lookups = AtomicInteger()
        fixture.beforePublicProfile = { lookups.incrementAndGet() }
        base.trip = base.trip.copy(capabilities = TripMemberCapabilities(TripVisibility.PRIVATE, null, null,
            5, 5, true, null, false, OpenTripSchedule.UPCOMING))
        val requests = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
        val trips = object : TravelerTripRepository by base.trips {
            override suspend fun invitations(id: String) = CatalogResult.Ready(emptyList<TripInvitation>())
            override suspend fun invite(id: String, recipient: String, key: String): CatalogResult<Unit> {
                requests.add(id to recipient)
                return CatalogResult.Ready(Unit)
            }
        }
        launch(runtime(trips)); profile()
        ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithText("Trip simulasi").performClick()
        waitTag("trip-owner-invite")
        ui.onNodeWithTag("trip-owner-invite").assertIsEnabled().performScrollTo().performClick()
        fun openForm() {
            waitTag("organizer-invite-open")
            ui.onNodeWithTag("organizer-invite-open").performScrollTo().performClick()
            ui.onNodeWithTag("trip-invite-send").assertIsNotEnabled()
            ui.onNodeWithTag("trip-invite-recipient").performTextInput(" pelancong_uji ")
        }
        openForm()
        val recipient = ui.onNodeWithTag("trip-invite-recipient")
        recipient.performTextReplacement("synthetic@example.invalid")
        recipient.performImeAction()
        ui.onNodeWithTag("trip-invite-profile").assertDoesNotExist()
        assertEquals(0, lookups.get())
        recipient.performTextReplacement("pelancong_uji")
        recipient.performImeAction()
        waitTag("trip-invite-profile")
        assertEquals(1, lookups.get())
        ui.onNodeWithTag("trip-invite-profile").assertTextContains("@pelancong_uji").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-invite-send").fetchSemanticsNodes().isEmpty() }
        back()
        waitTag("trip-invite-profile")
        recipient.assertTextContains("pelancong_uji")
        assertTrue(requests.isEmpty())
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("organizer-invite-open")
        assertTrue(requests.isEmpty())
        openForm()
        ui.onNodeWithTag("trip-invite-send").performClick()
        waitTag("organizer-invite-open")
        assertEquals(listOf(base.trip.id to "pelancong_uji"), requests.toList())
        ui.onNodeWithTag("trip-invite-recipient").assertDoesNotExist()
        ui.onNodeWithText("Undangan sedang diproses.").assertExists()
    }

    @Test fun publicEditorShowsSavedSoloPreferenceAndAllowsItToBeClearedBeforeReview() {
        val base = fixture.base
        base.trip = base.trip.copy(
            capabilities = TripMemberCapabilities(TripVisibility.PUBLIC, null, null, 5, 5, true, null, false),
            publicInfo = TripPublicInfo("Kawasan Candi", "Jalan santai", true),
        )
        launch(runtime(base.trips))
        profile()
        ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithText("Trip simulasi").performScrollTo().performClick()
        waitTag("trip-manage")
        ui.onNodeWithTag("trip-manage").performScrollTo().performClick()
        waitTag("trip-edit-open")
        ui.onNodeWithTag("trip-edit-open").performScrollTo().performClick()
        waitTag("trip-edit-name")
        ui.onNodeWithTag("meeting-area").assertDoesNotExist()
        ui.onNodeWithTag("solo-friendly-true").performScrollTo().assertIsDisplayed().assertIsSelected()
        ui.onNodeWithText("Jadwal pendaftaran belum tersedia.").assertExists()
        ui.onNodeWithText("Waktu tutup harus setelah waktu mulai pendaftaran.").assertDoesNotExist()
        capture("edit-trip-solo")
        ui.onNodeWithTag("solo-friendly-null").performClick().assertIsSelected()
        ui.onNodeWithText("Informasi publik (opsional)").performScrollTo().performClick()
        ui.onNodeWithTag("meeting-area").performScrollTo().assertTextContains("Kawasan Candi")
        ui.onNodeWithTag("activity-label").performScrollTo().assertTextContains("Jalan santai")
        ui.onNodeWithTag("solo-friendly-null").performScrollTo().assertIsSelected()
        ui.onNodeWithTag("trip-edit-save").assertIsEnabled()
        capture("edit-trip-fields")
        assertEquals(true, base.trip.publicInfo.soloFriendly)
    }

    @Test fun editConfirmationBackKeepsTheDraftAndOnlySavingCommitsIt() {
        val base = fixture.base
        var updates = 0
        val trips = object : TravelerTripRepository by base.trips {
            override suspend fun update(id: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                updates++; base.trip = base.trip.copy(name = draft.name); return CatalogResult.Ready(base.trip)
            }
        }
        launch(runtime(trips)); profile()
        ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithText("Trip simulasi").performClick()
        ui.onNodeWithText("Kelola Trip").performScrollTo().performClick()
        waitTag("trip-edit-open")
        ui.onNodeWithTag("trip-edit-open").performScrollTo().performClick()
        waitTag("trip-edit-name")
        ui.onNodeWithTag("public-trip-fields").assertDoesNotExist()
        ui.onNodeWithTag("trip-edit-name").performTextReplacement("Nama Trip yang diedit")
        ui.onNodeWithTag("trip-edit-save").assertIsDisplayed().assertIsEnabled().performClick()
        waitTag("action-result-heading"); capture("edit-trip-confirm")
        ui.onNodeWithTag("action-result-secondary").performClick()
        ui.onNodeWithTag("trip-edit-name").assertTextContains("Nama Trip yang diedit"); assertEquals(0, updates)
        ui.onNodeWithTag("trip-edit-save").assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNodeWithTag("action-result-primary").performClick()
        ui.waitUntil(5_000) { updates == 1 && ui.onAllNodesWithText("Perubahan Trip tersimpan").fetchSemanticsNodes().isNotEmpty() }
        capture("edit-trip-success"); assertEquals(0, base.tripCreateCalls.get())
    }
    @Test fun downwardPullReadsHomeOnceAndRefreshesEmptyInboxWithoutAcknowledging() {
        val profiles = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        fixture.beforeProfile = { if (profiles.incrementAndGet() > 1) gate.await() }
        launch()
        ui.waitUntil(5_000) { profiles.get() == 1 }
        val home = ui.onNodeWithTag("home-content")
        try {
            home.performTouchInput { swipeDown() }
            ui.waitUntil(5_000) { profiles.get() == 2 }
            ui.onNodeWithTag("refresh-skeleton").assertDoesNotExist()
            ui.onNodeWithTag("content-refresh-indicator").assertDoesNotExist()
            ui.onNodeWithTag("action-progress").assertDoesNotExist()
            ui.onNodeWithTag("action-spinner").assertDoesNotExist()
            home.assertIsDisplayed()
            capture("home-refresh-content")
            home.performTouchInput { swipeDown() }
            assertEquals(2, profiles.get())
        } finally { gate.complete(Unit) }
        fixture.notificationResult = CatalogResult.Ready(NotificationPage(emptyList(), 1, 20, 0, 0))
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        waitTag("notification-enable")
        val reads = fixture.reads.count { it.startsWith("inbox:") }
        fixture.notificationResult = CatalogResult.Ready(NotificationPage(listOf(fixture.unread), 1, 20, 1, 1))
        ui.onNodeWithTag("notification-inbox").performTouchInput { swipeDown() }
        ui.waitUntil(6_000) { ui.onAllNodesWithText("Undangan perjalanan simulasi").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(reads + 1, fixture.reads.count { it.startsWith("inbox:") })
        assertEquals(0, fixture.base.ackCalls.get())
    }

    @Test fun emptyInboxWithPushEnabledOpensPreferencesWithoutRequestingPermissionAgain() {
        fixture.notificationResult = CatalogResult.Ready(NotificationPage(emptyList(), 1, 20, 0, 0))
        val device = object : TravelerDeviceNotifications {
            override val state = MutableStateFlow(DeviceNotificationState(DeviceNotificationStatus.ENABLED))
            override fun activate() = error("Opening preferences must not request notification permission")
            override fun openSettings() = error("System settings require an explicit change")
            override fun refresh() = Unit
        }
        launch(device = device)
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        waitTag("notification-enable")
        ui.onNodeWithTag("notification-enable").assertTextEquals("Atur notifikasi").performClick()
        ui.onNodeWithText("Notifikasi push").assertIsOn()
        ui.onNodeWithText("Simpan pilihan").assertIsNotEnabled()
        ui.onNodeWithText("Izinkan notifikasi?").assertDoesNotExist()
        back()
        waitTag("notification-inbox")
        assertEquals(0, fixture.base.ackCalls.get())
    }

    @Test fun devicePermissionStatesKeepTheInboxReadableAndSettingsActionWired() {
        var requests = 0; var settings = 0
        val status = MutableStateFlow(DeviceNotificationState(DeviceNotificationStatus.PERMISSION_REQUIRED))
        val device = object : TravelerDeviceNotifications {
            override val state = status
            override fun activate() { requests++; status.value = DeviceNotificationState(DeviceNotificationStatus.DENIED) }
            override fun openSettings() { settings++ }
            override fun refresh() = Unit
        }
        launch(device = device)
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        waitTag("notification-enable"); ui.onNodeWithTag("notification-enable").performScrollTo().performClick()
        ui.onNodeWithText("Simpan pilihan").assertIsNotEnabled()
        ui.onNodeWithText("Notifikasi push").assertIsOff().performClick()
        ui.onNodeWithText("Simpan pilihan").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithText("Izinkan notifikasi?").assertExists()
        assertEquals(0, requests); capture("push-permission-rationale")
        ui.onNodeWithText("Jangan izinkan").performScrollTo().performClick()
        ui.onNodeWithText("Notifikasi perangkat mati").assertIsDisplayed()
        ui.onNodeWithText("Pesan tetap tersedia di inbox.").assertIsDisplayed()
        ui.onNodeWithText("Coba lagi").performScrollTo().performClick()
        ui.onNodeWithText("Izinkan notifikasi?").assertIsDisplayed()
        assertEquals(0, requests)
        assertEquals(0, settings)
        ui.onNodeWithText("Izinkan").performScrollTo().performClick()
        ui.onNodeWithText("Izinkan notifikasi Floopel di pengaturan perangkat.", substring = true).assertExists()
        ui.onNodeWithText("Notifikasi push").assertIsOff().performClick()
        capture("push-permission-denied")
        ui.onNodeWithText("Buka pengaturan perangkat").performScrollTo().performClick(); assertEquals(1, settings)
        back()
        waitTag("notification-inbox"); assertEquals(1, requests); assertEquals(0, fixture.base.ackCalls.get())
    }
    @Test fun requiredUpdateAndStoreFailureStayBlockingUntilAnAuthoritativeSupportedVerdict() {
        val gate = CompletableDeferred<Unit>()
        var required = true
        val url = "https://play.google.com/store/apps/details?id=com.floopel.traveler.dev"
        var opened: String? = null
        val updates = object : TravelerAppUpdateRepository {
            override suspend fun check(): CatalogResult<AppUpdateEvaluation> {
                gate.await(); return CatalogResult.Ready(AppUpdateEvaluation.Configured(required, if (required) "r1" else "r2", url))
            }
        }
        launch(runtime(updates = updates), openUpdate = { opened = it; false }); editProfile()
        ui.onNodeWithTag("profile-edit-username").performTextReplacement("kept_during_update")
        gate.complete(Unit); waitTag("system-required-update")
        ui.onNodeWithTag("profile-edit-username").assertDoesNotExist(); capture("update-required")
        ui.onNodeWithTag("system-primary").performScrollTo().performClick()
        ui.onNodeWithText("Google Play belum terbuka").assertExists()
        assertEquals(url, opened); capture("update-store-failed"); back()
        ui.onNodeWithTag("system-required-update").assertIsDisplayed()
        required = false
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("system-required-update").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("profile-edit-username").assertTextContains("kept_during_update")
        assertEquals(0, fixture.profileWrites.get())
    }
    @Test fun profileCountrySearchReturnsCodesAndCancelPreservesTheDraft() {
        launch(); editProfile()
        ui.onNodeWithTag("account-nationality").performScrollTo().performClick()
        ui.onNodeWithTag("nationality-ID").assertIsSelected()
        ui.onNodeWithTag("nationality-query").performTextInput("MYS")
        ui.onNodeWithTag("nationality-MY").performClick()
        ui.onNodeWithTag("account-nationality").assertTextContains("Malaysia").performClick()
        ui.onNodeWithTag("nationality-MY").assertIsSelected()
        ui.onNodeWithTag("nationality-sheet-close").performClick()
        ui.onNodeWithTag("account-nationality").assertTextContains("Malaysia")
        ui.onNodeWithText("Simpan profil").performScrollTo().assertIsEnabled()
        assertEquals(0, fixture.profileWrites.get())
    }

    @Test fun googleRegistrationHasSearchableCountriesCalendarAndVersionBoundDocumentReaders() {
        val base = fixture.base
        base.identityState.value = TravelerIdentityView(generation = 1)
        val r = fixture.runtime
        val cancelledChallenge = GoogleSignInChallenge("A".repeat(43), "B".repeat(42) + "A")
        val collisionChallenge = GoogleSignInChallenge("E".repeat(42) + "A", "F".repeat(42) + "A")
        val challenge = GoogleSignInChallenge("C".repeat(42) + "A", "D".repeat(42) + "A")
        val challengesIssued = AtomicInteger()
        val chooserCalls = AtomicInteger()
        val completionCalls = AtomicInteger()
        val identity = object : TravelerIdentity by r.identity {
            override suspend fun googleSignInChallenge() = when (challengesIssued.incrementAndGet()) {
                1 -> CatalogResult.NetworkError
                2 -> CatalogResult.Ready(cancelledChallenge)
                3 -> CatalogResult.Ready(collisionChallenge)
                else -> CatalogResult.Ready(challenge)
            }
            override suspend fun loginGoogle(idToken: String, challengeId: String) {
                assertEquals("synthetic-test-token", idToken)
                base.identityState.value = if (challengeId == collisionChallenge.id)
                    TravelerIdentityView(generation = 1, failure = IdentityFailure(409, "GOOGLE_LINK_REQUIRED", null))
                else {
                    assertEquals(challenge.id, challengeId)
                    TravelerIdentityView(generation = 1, googleOnboardingRequired = true)
                }
            }
            override suspend fun completeGoogle(draft: RegistrationDraft) {
                assertEquals("nadia_simulasi", draft.username)
                assertEquals("KR", draft.nationalityCode)
                assertEquals("2000-02-29", draft.dateOfBirth)
                assertEquals("0".repeat(64), draft.references.terms.hash)
                assertEquals("1".repeat(64), draft.references.privacy.hash)
                assertTrue(draft.email.isEmpty() && draft.password.isEmpty())
                completionCalls.incrementAndGet()
                base.identityState.value = TravelerIdentityView(generation = 1, googleRestartRequired = true,
                    failure = IdentityFailure(401, "UNAUTHORIZED", null))
            }
        }
        val refs = RegistrationReferences(LegalDocument("terms", "v1", "id", "<p>Ketentuan fixture.</p>", "0".repeat(64)),
            LegalDocument("privacy", "v1", "id", "<p>Privasi fixture.</p>", "1".repeat(64)), listOf(
                NationalityOption("ID", "Indonesia"), NationalityOption("KR", "Korea Selatan", "South Korea")))
        val registration = object : TravelerRegistrationRepository by r.registration {
            override suspend fun references(locale: String) = RegistrationResult.Ready(refs)
            override suspend fun usernameAvailable(username: String) =
                RegistrationResult.Ready(UsernameAvailability(username == "nadia_simulasi", emptyList()))
        }
        val runtime = TravelerRuntime(identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications, r.account,
            r.legal, registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        restoration.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, googleSignIn = { nonce ->
                    val call = chooserCalls.incrementAndGet()
                    val expected = when (call) {
                        1 -> cancelledChallenge.nonce
                        2 -> collisionChallenge.nonce
                        else -> challenge.nonce
                    }
                    assertEquals(expected, nonce)
                    if (call == 1) null else "synthetic-test-token"
                }, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        val google = ui.onNodeWithText("Lanjutkan dengan Google")
        google.performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, chooserCalls.get())
        ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(8_000) { chooserCalls.get() == 1 }
        google.assertIsEnabled().performClick()
        val collisionMessage = "Akun Floopel dengan email ini sudah terdaftar. Masuk dengan email dan kata sandi Floopel, lalu tautkan Google di Keamanan akun."
        ui.waitUntil(8_000) { ui.onAllNodesWithText(collisionMessage).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        ui.onNodeWithText("Coba lagi").assertDoesNotExist()
        google.assertIsEnabled().performClick()
        waitTag("registration-first")
        ui.onNodeWithTag("registration-email").assertDoesNotExist()
        ui.onNodeWithTag("registration-password").assertDoesNotExist()
        ui.onNodeWithTag("registration-first").performTextInput("Nadia")
        ui.onNodeWithTag("registration-last").performTextInput("Simulasi")
        ui.onNodeWithTag("registration-username").performScrollTo().performTextInput("nadia_simulasi")
        ui.onNodeWithTag("registration-check-username").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Nama pengguna tersedia.").fetchSemanticsNodes().isNotEmpty() }
        capture("registration-profile")
        ui.chooseLeapDayBirthday()
        ui.onNodeWithTag("account-nationality").performScrollTo().performClick()
        ui.onNodeWithTag("nationality-query").performTextInput("!!!")
        ui.onNodeWithText("Negara tidak ditemukan").assertExists()
        ui.onNodeWithTag("nationality-clear").performClick()
        ui.onNodeWithTag("nationality-query").performTextInput("south korea")
        ui.onNodeWithTag("nationality-KR").assertTextContains("Korea Selatan").performClick()
        ui.onNodeWithTag("registration-continue").performScrollTo().assertIsNotEnabled()
        capture("registration-consent-unread")
        ui.onNodeWithTag("registration-read-terms").performScrollTo().performClick()
        ui.onNodeWithText("Ketentuan fixture.").assertExists()
        capture("registration-terms-reader", "registration-document")
        ui.onNodeWithTag("registration-document-action").performClick()
        ui.onNodeWithTag("registration-accept-terms").assertIsOn()
        ui.onNodeWithTag("registration-consent-count").assertTextEquals("1 dari 2")
        ui.onNodeWithTag("registration-read-privacy").performScrollTo().performClick()
        ui.onNodeWithText("Privasi fixture.").assertExists()
        ui.onNodeWithTag("registration-document-close").performClick()
        ui.onNodeWithTag("registration-accept-privacy").assertIsOff().performScrollTo().performClick()
        ui.onNodeWithTag("registration-consent-count").assertTextEquals("2 dari 2")
        ui.onNodeWithTag("registration-accept-terms").performScrollTo().performClick()
        ui.onNodeWithTag("registration-continue").assertIsNotEnabled()
        ui.onNodeWithTag("registration-accept-terms").performClick()
        ui.onNodeWithTag("registration-continue").performScrollTo().assertIsEnabled()
        capture("registration-consent-ready")
        ui.onNodeWithTag("registration-username").assertTextContains("nadia_simulasi")
        ui.onNodeWithTag("registration-continue").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Selamat datang kembali").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Coba lagi").assertExists()
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        assertEquals(1, completionCalls.get())
    }
}
