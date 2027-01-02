package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.androidTravelerRuntime
import com.floopel.feature.traveler.domain.repository.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in only. Use the disposable loopback service with local email sink and no external delivery.
 * The recovery test expects the QA relay to drop the first successful group creation response.
 * Neither test reads the installed user's stores or uses the app's configured service origin.
 */
@RunWith(AndroidJUnit4::class)
class TravelerDisposableHttpTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var runtime: TravelerRuntime? = null
    private val memory = mutableListOf<SessionStore>()
    private val width = mutableIntStateOf(320)
    private class SessionStore : RefreshCredentialStore, ItineraryRecoveryStore, TripRecoveryStore {
        @Volatile private var record: String? = null
        override fun read() = record
        override fun write(record: String) { this.record = record }
        override fun clear() { record = null }
    }

    private fun store() = SessionStore().also(memory::add)
    private val groupJournal = store()
    @After fun release() {
        runtime?.close?.invoke()
        memory.forEach(SessionStore::clear)
    }

    private fun start(scenario: String): JSONObject {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("disposableTraveler") == scenario)
        check(BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".qa44.dev"))
        val file = File(ui.activity.filesDir, "disposable-http-input.json")
        val input = try { JSONObject(file.readText()) } finally { check(file.delete()) }
        check(input.getString("scenario") == scenario && input.getBoolean("localSink"))
        width.intValue = input.getInt("width")
        check(width.intValue in setOf(320, 400))
        val origin = if (scenario == "recover") "http://127.0.0.1:18085" else "http://127.0.0.1:18084"
        val app = androidTravelerRuntime(origin, BuildConfig.VERSION_NAME, store(), store(), store(), store(),
            groupJournal, { UUID.randomUUID().toString() }, mediaStore = store(), creationRouteStore = store(),
            startup = object : TravelerStartupRepository {
                override suspend fun read() = TravelerIntroProgress(completed = true)
                override suspend fun saveStep(step: Int) = Unit
                override suspend fun complete() = Unit
            }).also { runtime = it }
        if (scenario != "verify") {
            val account = input.getJSONObject("account")
            runBlocking {
                withTimeout(30_000) {
                    app.identity.login(account.getString("email"), account.getString("password"))
                    check(app.identity.view.first { !it.busy && (it.signedIn || it.failure != null) }.signedIn)
                }
            }
        }
        val pixels = ui.activity.resources.displayMetrics.widthPixels.toFloat()
        ui.setContent {
            val density = pixels / width.intValue
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                IndonesianTestContent {
                    TravelerApp(app, {}, language = "id", backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        return input
    }

    private fun visible(tag: String) {
        ui.waitUntil(25_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun press(label: String) {
        val match = hasText(label) and hasClickAction()
        ui.waitUntil(20_000) { ui.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodes(match).onFirst().performScrollTo().performClick()
    }

    private fun scrollTo(list: String, item: SemanticsMatcher) {
        ui.onNodeWithTag(list).performScrollToNode(item)
    }

    private fun awaitText(text: String) {
        ui.waitUntil(20_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun back() {
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
    }

    private fun capture(name: String, position: () -> Unit = {}) {
        ui.waitForIdle()
        val folder = requireNotNull(ui.activity.getExternalFilesDir("disposable-http"))
        val initial = width.intValue
        for (size in listOf(initial, 720 - initial)) {
            ui.runOnIdle { width.intValue = size }
            ui.waitForIdle()
            position()
            ui.waitForIdle()
            folder.resolve("$name-$size.png").outputStream().use {
                check(ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        ui.runOnIdle { width.intValue = initial }
    }

    private fun clickTag(tag: String) {
        visible(tag)
        ui.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun profile() {
        visible("home-content")
        ui.onNodeWithTag("navigation-profile").performClick()
        visible("profile-passport")
    }

    @Test fun managerAndRecipientReadOnly() {
        start("groups")
        visible("home-content")
        press("Quest")
        visible("quest-mode-group")
        scrollTo("quest-catalog", hasText("Kelompok Quest"))
        press("Kelompok Quest")
        awaitText("Lingkar Budaya")
        capture("group-list")
        press("Undangan kelompok")
        awaitText("Ragam Kota")
        ui.onNodeWithText("MASUK").assertExists()
        ui.onNodeWithText("TERKIRIM").assertDoesNotExist()
        capture("invitations-in")
        back()
        press("Lingkar Budaya")
        visible("quest-group-manage")
        capture("group-overview")
        clickTag("quest-group-progress")
        ui.waitUntil(12_000) { ui.onAllNodes(hasTestTagPrefix("quest-group-member-")).fetchSemanticsNodes().size == 2 }
        capture("group-progress")
        clickTag("quest-group-manage")
        visible("quest-group-sent-invitations")
        capture("group-admin")
        clickTag("quest-group-sent-invitations")
        awaitText("TERKIRIM")
        ui.onNodeWithText("MASUK").assertDoesNotExist()
        ui.waitUntil(12_000) { ui.onAllNodes(hasTestTagPrefix("quest-group-invitation-")).fetchSemanticsNodes().size >= 2 }
        capture("invitations-out")
    }

    @Test fun toolbarFiltersWithoutOpeningNotifications() {
        start("inbox")
        visible("home-content")
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        visible("notification-inbox")
        val menu = ui.onNodeWithContentDescription("Filter notifikasi")
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Filter notifikasi").fetchSemanticsNodes().isNotEmpty() }
        capture("inbox")
        menu.performClick()
        ui.onNodeWithTag("notification-filter-system").performClick()
        ui.waitForIdle()
        menu.performClick()
        ui.onNodeWithTag("notification-filter-system").assertIsSelected()
        ui.onNodeWithTag("notification-filter-activity").performClick()
        ui.waitForIdle()
        menu.performClick()
        ui.onNodeWithTag("notification-filter-activity").assertIsSelected()
        ui.onNodeWithTag("notification-filter-all").performClick()
        ui.waitUntil(12_000) { ui.onAllNodes(hasTestTagPrefix("notification-card-")).fetchSemanticsNodes().isNotEmpty() }
        capture("inbox-restored")
    }

    @Test fun personalSettingsReadOnly() {
        start("settings")
        profile()
        capture("profile")
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        awaitText("Privasi dan kontak darurat")
        capture("settings")
        press("Privasi dan kontak darurat")
        awaitText("Kontak darurat hanya terlihat oleh pemilik akun.")
        capture("privacy")
        capture("privacy-bottom") { ui.onNodeWithText("Simpan pengaturan").performScrollTo().assertIsDisplayed() }
        back()
        press("Laporan dan banding")
        awaitText("Publikasi disembunyikan")
        awaitText("Ajukan banding")
        capture("moderation")
        press("Ajukan banding")
        visible("appeal-reason")
        ui.onNodeWithTag("appeal-send").assertIsNotEnabled()
        ui.onNodeWithText("Tulis alasan sepanjang 10–2.000 karakter.").assertIsDisplayed()
        capture("appeal")
        back()
        awaitText("Ajukan banding")
        back()
        press("Dokumen legal")
        visible("legal-review")
        ui.onNodeWithTag("legal-accept").assertDoesNotExist()
        capture("documents")
    }

    /** Uses a fresh single-purpose decision and never the organizer's credentials. */
    @Test fun appealDedicatedSyntheticDecisionOnly() {
        val session = start("appeal")
        check(session.getBoolean("dedicatedAppeal"))
        profile()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        press("Laporan dan banding")
        press("Ajukan banding")
        visible("appeal-reason")
        val reason = ui.onNodeWithTag("appeal-reason")
        val send = ui.onNodeWithTag("appeal-send")
        send.assertIsNotEnabled()
        reason.performTextInput("   12345678🗺   ")
        send.assertIsNotEnabled()
        reason.performTextReplacement("  Mohon periksa kembali konteks perjalanan ini.  ")
        send.assertIsEnabled().performClick()
        awaitText("Banding diajukan")
        ui.onNodeWithText("Ajukan banding").assertDoesNotExist()
        capture("appeal-submitted")
    }

    @Test fun privateLinkHasNoSecretInTheStatusView() {
        start("link")
        profile()
        press("Itinerary saya")
        press("Rute terbatas untuk teman")
        press("Tautan berbagi")
        press("Tautan pribadi")
        visible("private-link-active-masked")
        ui.onNodeWithTag("private-link-url").assertDoesNotExist()
        ui.onNodeWithTag("private-link-share").assertDoesNotExist()
        capture("link-status")
    }

    @Test fun activeQuestWithLockedActivity() {
        start("progress")
        visible("home-content")
        visible("home-quests")
        ui.onAllNodes(hasTestTagPrefix("home-quest-") and hasClickAction()).onFirst().performClick()
        awaitText("Aktivitas 2")
        ui.onNodeWithText("Aktivitas 2").assertIsNotEnabled()
        capture("progress")
    }

    @Test fun privateTripMembersReadOnly() {
        start("members")
        profile()
        press("Trip saya")
        press("Jelajah Pagi Bersama")
        clickTag("trip-manage")
        capture("manage")
        val actions = listOf("Anggota dan pengalihan pengelola", "Kelola peserta")
        ui.waitUntil(12_000) { actions.any { ui.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() } }
        press(actions.first { ui.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() })
        awaitText("Anggota Trip privat")
        ui.waitUntil(15_000) { ui.onAllNodesWithText(" · Anggota aktif", substring = true).fetchSemanticsNodes().isNotEmpty() }
        capture("members")
    }

    @Test fun oneDocumentPendingWithoutSubmitting() {
        start("legal")
        visible("legal-acknowledgement-terms")
        ui.onNodeWithTag("legal-acknowledgement-privacy").assertDoesNotExist()
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled()
        capture("legal")
        press("Baca")
        visible("legal-reader-agree")
        capture("reader")
        ui.onNodeWithTag("legal-reader-agree").performClick()
        visible("legal-accept")
        ui.onNodeWithTag("legal-accept").assertIsEnabled()
        capture("legal-selected")
    }

    @Test fun emptyApplicationsAndPrivatelyOwnedPages() {
        start("empty")
        visible("home-content")
        ui.onNodeWithTag("navigation-open_trips").performClick()
        press("Permohonan saya")
        awaitText("Belum ada permohonan")
        ui.onNodeWithText("Jelajahi Open Trip").assertHasClickAction()
        ui.onNodeWithText("Jelajahi perjalanan dan ajukan diri ke organizer.").assertIsDisplayed()
        capture("applications-empty")
    }

    @Test fun catalogAndAccountReadOnly() {
        val input = start("catalog")
        visible("home-content")
        press("Quest")
        visible("quest-mode-group")
        val catalog = "quest-catalog"
        for (key in listOf("covered", "bound", "plain")) {
            val quest = input.getJSONObject(key)
            val card = "quest-available-" + quest.getString("id")
            ui.waitUntil(20_000) { ui.onAllNodes(hasTestTagPrefix("quest-available-")).fetchSemanticsNodes().isNotEmpty() }
            scrollTo(catalog, hasTestTag(card))
            if (key == "covered") capture("catalog")
            ui.onNodeWithTag(card).performClick()
            visible("quest-detail")
            awaitText(quest.getString("title"))
            val cover = ui.onNodeWithTag("quest-cover", useUnmergedTree = true)
            if (key == "covered") {
                cover.assertExists()
                val banner = cover.fetchSemanticsNode().boundsInRoot
                assertEquals(ui.onRoot().fetchSemanticsNode().boundsInRoot.width, banner.width, 1f)
                assertTrue(banner.contains(ui.onNodeWithContentDescription("Kembali").fetchSemanticsNode().boundsInRoot.center))
            } else cover.assertDoesNotExist()
            capture("quest-detail-$key")
            back()
            visible(catalog)
        }
        ui.onNodeWithTag("quest-filter-open").performClick()
        visible("quest-filter-location")
        capture("filter")
    }

    private fun hasTestTagPrefix(prefix: String) = SemanticsMatcher("catalog entry") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    @Test fun registrationStopsBeforeVerification() {
        val account = start("verify").getJSONObject("account")
        press("Buat akun")
        visible("registration-first")
        fun fill(field: String, value: String) {
            ui.onNodeWithTag("registration-$field").performScrollTo().performTextInput(value)
        }
        fill("first", "Nara")
        fill("last", "Jelajah")
        fill("email", account.getString("email"))
        fill("password", account.getString("password"))
        fill("username", account.getString("username"))
        ui.chooseLeapDayBirthday()
        ui.onNodeWithTag("account-nationality").performScrollTo().performClick()
        visible("nationality-query")
        ui.onNodeWithTag("nationality-query").performTextInput("Indonesia")
        visible("nationality-ID")
        ui.onNodeWithTag("nationality-ID").performClick()
        ui.onNodeWithTag("registration-accept-terms").performScrollTo().performClick()
        val submit = ui.onNodeWithTag("registration-continue")
        submit.assertIsNotEnabled()
        ui.onNodeWithTag("registration-accept-privacy").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodes(hasTestTag("registration-continue") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        submit.performScrollTo().performClick()
        visible("verification-code")
        ui.onNodeWithTag("verification-submit").assertIsNotEnabled()
        ui.onNodeWithText(account.getString("email"), substring = true).assertDoesNotExist()
        capture("verify")
    }

    @Test fun groupReviewAfterOneLostCreateResponse() {
        val quest = start("recover").getJSONObject("quest")
        visible("home-content")
        press("Quest")
        visible("quest-mode-group")
        ui.onNodeWithTag("quest-mode-group").performClick()
        visible("choose-group-quest")
        ui.onNodeWithTag("choose-group-quest").performClick()
        val card = "quest-available-" + quest.getString("id")
        ui.waitUntil(20_000) { ui.onAllNodes(hasTestTagPrefix("quest-available-")).fetchSemanticsNodes().isNotEmpty() }
        scrollTo("quest-catalog", hasTestTag(card))
        visible(card)
        capture("group-catalog")
        ui.onNodeWithTag(card).performScrollTo().performClick()
        visible("quest-detail")
        awaitText(quest.getString("title"))
        scrollTo("quest-detail", hasText("Kelompok Quest") and hasClickAction())
        press("Kelompok Quest")
        assertNull(groupJournal.read())
        press("Buat kelompok")
        visible("quest-group-mutation-recovery")
        check(groupJournal.read() != null)
        capture("group-recovery")
        ui.onNodeWithTag("quest-group-recovery-review").performScrollTo().performClick()
        visible("quest-group-recovery-continue")
        ui.onNodeWithText("Status kelompok terbaru").assertExists()
        ui.onNodeWithText(quest.getString("title") + " · ", substring = true).assertExists()
        ui.onNodeWithTag("quest-group-recovery-continue").assertIsEnabled().performClick()
        ui.waitUntil(20_000) { groupJournal.read() == null &&
            ui.onAllNodesWithTag("quest-group-mutation-recovery").fetchSemanticsNodes().isEmpty() }
    }
}
