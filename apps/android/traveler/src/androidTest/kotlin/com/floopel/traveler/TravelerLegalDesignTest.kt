package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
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
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Exact-version synthetic documents only; never records a real legal consent. */
@RunWith(AndroidJUnit4::class)
class TravelerLegalDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val terms = LegalDocument("terms", "2.0", "id", "<h2>Syarat dan Ketentuan simulasi</h2><p>Isi dokumen dari server simulasi.</p><h2>1. Tentang aplikasi</h2><p>Paragraf untuk pemeriksaan tampilan.</p>", "served-terms-hash")
    private val privacy = terms.copy(type = "privacy", hash = "served-privacy-hash", contentHtml = "<h1>Kebijakan Privasi simulasi</h1><p>Isi privasi dari server simulasi.</p>")
    @Volatile private var pending: List<LegalDocument> = emptyList()
    @Volatile private var readFailure = false
    private var beforeRead: suspend () -> Unit = {}
    private var beforeWrite: suspend () -> Unit = {}
    private val writes = AtomicInteger()
    private val editionReads = AtomicInteger()
    private val fixture = TravelerFigmaFixture()
    private val repository = object : TravelerLegalRepository, TravelerLegalDocumentRepository {
        override suspend fun pending(locale: String): CatalogResult<List<LegalDocument>> {
            beforeRead(); return if (readFailure) CatalogResult.NetworkError else CatalogResult.Ready(pending)
        }
        override suspend fun current(type: String, locale: String) = CatalogResult.Ready(if (type == "terms") terms else privacy)
        override suspend fun edition(type: String, version: String, locale: String): CatalogResult<LegalDocument> {
            editionReads.incrementAndGet()
            return if (type == privacy.type && version == privacy.version) CatalogResult.Ready(privacy)
                else CatalogResult.HttpError(404)
        }
        override suspend fun accept(document: LegalDocument, key: String, identityGeneration: Long): CatalogResult<Unit> {
            writes.incrementAndGet(); beforeWrite(); pending = pending - document; return CatalogResult.Ready(Unit)
        }
    }
    private fun launch(fromInbox: Boolean = false) {
        val r = fixture.runtime
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications,
            r.account, repository, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey,
            r.startup, comments = r.comments, settings = r.settings, legalDocuments = repository)
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).run {
                isAppearanceLightStatusBars = true; isAppearanceLightNavigationBars = true
            }
        }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        if (pending.isNotEmpty()) {
            ui.waitUntil(8_000) { ui.onAllNodesWithTag("required-document-review").fetchSemanticsNodes().isNotEmpty() }
            return
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithContentDescription("Notifikasi").fetchSemanticsNodes().isNotEmpty() }
        if (fromInbox) {
            ui.onNodeWithContentDescription("Notifikasi").performClick()
            return
        }
        ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Dokumen legal").performScrollTo().performClick()
    }
    private fun awaitDocuments() { ui.waitUntil(5_000) { ui.onAllNodesWithText("Syarat dan Ketentuan").fetchSemanticsNodes().isNotEmpty() } }
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("legal-audit"))
        directory.mkdirs()
        directory.resolve("$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private fun openLegalPreview() {
        val notice = fixture.unread.copy(id = "00000000-0000-8000-8000-000000000042",
            kind = "legal.reconsent_required", classification = NotificationClass.SYSTEM,
            title = "Kebijakan Privasi", body = "Tinjau versi 2.0.", targetUrl = "/legal/privacy/2.0")
        fixture.notificationResult = CatalogResult.Ready(NotificationPage(listOf(notice), 1, 20, 1, 1))
        fixture.lookupResult = CatalogResult.Ready(notice)
        launch(fromInbox = true)
        val tag = "notification-card-" + notice.id
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(tag).performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("notice-read-document").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, editionReads.get())
        assertEquals(0, fixture.base.ackCalls.get())
    }

    @Test fun inboxReadsExactEditionWithoutConsenting() {
        openLegalPreview()
        ui.onNodeWithTag("notice-read-document").performClick()
        ui.waitUntil(5_000) { fixture.base.ackCalls.get() == 1 }
        ui.onNodeWithText("Isi privasi dari server simulasi.").assertIsDisplayed()
        assertEquals(1, editionReads.get())
        assertEquals("00000000-0000-8000-8000-000000000042", fixture.base.lastAcknowledged)
        assertEquals(0, writes.get())
    }

    @Test fun replacedLegalNoticeReturnsToRefreshedInboxWithoutAcknowledgingIt() {
        openLegalPreview()
        fixture.lookupResult = CatalogResult.HttpError(404)
        fixture.notificationResult = CatalogResult.Ready(NotificationPage(emptyList(), 1, 20, 0, 0))
        ui.onNodeWithTag("notice-read-document").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Tujuan sudah tidak tersedia.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Kembali ke inbox", ignoreCase = true).performClick()
        ui.waitUntil(5_000) { fixture.reads.count { it.startsWith("inbox:") } >= 2 }
        ui.onNodeWithTag("notice-document-edition").assertDoesNotExist()
        assertEquals(0, editionReads.get())
        assertEquals(0, fixture.base.ackCalls.get())
        assertEquals(0, writes.get())
    }

    @Test fun settingsKeepsBothCurrentDocumentsReadableWithoutRequestingConsentAgain() {
        launch(); awaitDocuments()
        ui.onNodeWithText("Dokumen").assertExists(); ui.onNodeWithText("Kebijakan Privasi").assertExists()
        ui.onNodeWithTag("legal-accept").assertDoesNotExist(); ui.onNodeWithTag("legal-acknowledgement-terms").assertDoesNotExist(); ui.onNodeWithTag("legal-acknowledgement-privacy").assertDoesNotExist()
        ui.onNodeWithTag("legal-shield").assertDoesNotExist()
        capture("legal-current-read-only")
        ui.onNodeWithText("Syarat dan Ketentuan").performClick()
        ui.onNodeWithText("Syarat dan Ketentuan simulasi").assertExists(); ui.onNodeWithText("Versi 2.0 · Bahasa Indonesia").assertExists()
        ui.onNodeWithTag("legal-reader-agree").assertDoesNotExist()
        val titleLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        ui.onNodeWithText("Syarat dan Ketentuan simulasi").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayouts) }
        assertEquals(20f, titleLayouts.single().layoutInput.style.fontSize.value, .01f)
        assertEquals(24f, titleLayouts.single().layoutInput.style.lineHeight.value, .01f)
        ui.onNodeWithText("Isi dokumen dari server simulasi.").assertExists(); capture("legal-terms-reader")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Kebijakan Privasi").performClick(); ui.onNodeWithText("Isi privasi dari server simulasi.").assertExists()
        capture("legal-privacy-reader"); assertEquals(0, writes.get())
    }
    @Test fun readingAndCheckingOneDocumentNeverSubmitsOrAcceptsTheOtherOne() {
        pending = listOf(terms, privacy)
        launch()
        awaitDocuments()
        ui.onNodeWithText("Syarat dan Ketentuan").performScrollTo().performClick()
        ui.onNodeWithText("Isi dokumen dari server simulasi.").assertExists()
        ui.onNodeWithText("Paragraf untuk pemeriksaan tampilan.").assertExists()
        ui.onNodeWithTag("legal-reader-agree").performScrollTo().assertIsEnabled()
        capture("revised-terms")
        ui.onNodeWithTag("legal-reader-agree").performClick()
        ui.onNodeWithTag("legal-count").assertTextEquals("1 dari 2 disetujui")
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled()
        ui.onNodeWithText("Syarat dan Ketentuan").performScrollTo().performClick()
        ui.onNodeWithTag("legal-reader-agree").assertDoesNotExist()
        ui.onNodeWithTag("legal-reader-back").performScrollTo().performClick()
        ui.onNodeWithText("Kebijakan Privasi").performScrollTo().performClick()
        ui.onNodeWithTag("legal-reader-agree").assertIsEnabled()
        capture("revised-privacy")
        ui.onNodeWithTag("legal-reader-back").performScrollTo().performClick()
        ui.onNodeWithTag("legal-count").assertTextEquals("1 dari 2 disetujui")
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled()
        assertEquals(0, writes.get())
    }

    @Test fun termsOnlyRequiresJustOneExplicitAgreement() = singleRequiredDocument(terms, privacy)

    @Test fun privacyOnlyRequiresJustOneExplicitAgreement() = singleRequiredDocument(privacy, terms)

    private fun singleRequiredDocument(document: LegalDocument, other: LegalDocument) {
        pending = listOf(document)
        launch()
        val tag = "legal-acknowledgement-" + document.type
        ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("legal-acknowledgement-" + other.type).assertDoesNotExist()
        ui.onNodeWithTag("legal-count").assertTextEquals("0 dari 1 disetujui")
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled()
        capture("legal-only-" + document.type)
        ui.onNodeWithTag(tag).performScrollTo().performClick()
        ui.onNodeWithTag("legal-count").assertTextEquals("1 dari 1 disetujui")
        ui.onNodeWithTag("legal-accept").assertIsEnabled()
        assertEquals(0, writes.get())
    }

    @Test fun pendingDocumentsUseTheFigmaListAndRequireExplicitConsentBeforeSaving() {
        pending = listOf(terms, privacy); launch(); awaitDocuments()
        ui.onNodeWithText("Tinjau pembaruan dokumen").assertExists()
        ui.onNodeWithText("Isi dokumen dari server simulasi.").assertExists()
        ui.onNodeWithText("Isi privasi dari server simulasi.").assertExists()
        ui.onNodeWithText("Paragraf untuk pemeriksaan tampilan.").assertDoesNotExist()
        assertEquals(0, writes.get())
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled(); capture("legal-pending-unchecked")
        ui.onNodeWithTag("legal-acknowledgement-terms").performScrollTo().performClick()
        ui.onNodeWithTag("legal-accept").assertIsNotEnabled()
        ui.onNodeWithTag("legal-acknowledgement-privacy").performScrollTo().performClick()
        ui.onNodeWithTag("legal-accept").assertIsEnabled(); capture("legal-pending-checked")
        val gate = CompletableDeferred<Unit>(); beforeWrite = { gate.await() }
        ui.onNodeWithTag("legal-accept").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Menyimpan persetujuan…").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("legal-accept").assertDoesNotExist(); capture("legal-saving"); assertEquals(1, writes.get())
        gate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("legal-review").fetchSemanticsNodes().isEmpty() }
        assertEquals(2, writes.get()); ui.onNodeWithTag("navigation-home").assertIsSelected()
    }
    @Test fun loadingAndFailedReadsCanRetryWithoutShowingAnEmptyConsentForm() {
        val gate = CompletableDeferred<Unit>(); beforeRead = { gate.await() }; launch()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("legal-loading").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("legal-accept").assertDoesNotExist(); capture("legal-loading")
        readFailure = true; gate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Dokumen belum termuat. Periksa koneksi dan coba lagi.").fetchSemanticsNodes().isNotEmpty() }
        capture("legal-read-failed"); assertEquals(0, writes.get())
        readFailure = false; beforeRead = {}; ui.onNodeWithText("Coba lagi").performClick(); awaitDocuments()
        ui.onNodeWithText("Dokumen").assertExists(); assertEquals(0, writes.get())
    }
}
