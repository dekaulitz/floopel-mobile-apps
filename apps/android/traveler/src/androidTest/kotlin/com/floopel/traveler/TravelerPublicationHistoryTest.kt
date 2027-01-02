package com.floopel.traveler

import android.graphics.Bitmap
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerItineraryDistributionRepository
import com.floopel.feature.traveler.testing.TravelerPublicationFixture
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

internal fun Configuration.publicationTestTheme() {
    if (InstrumentationRegistry.getArguments().getString("publicationDark") == "true") {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
    }
}

@Composable
private fun PublicationTestContent(content: @Composable () -> Unit) {
    IndonesianTestContent {
        val config = Configuration(LocalConfiguration.current).apply { publicationTestTheme() }
        CompositionLocalProvider(LocalConfiguration provides config, content = content)
    }
}

internal fun capturePublicationProof(name: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val file = File(instrumentation.targetContext.getExternalFilesDir("publication-proof"), "$name.png")
    val bitmap = instrumentation.uiAutomation.takeScreenshot()
    try {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        bitmap.recycle()
    }
}

@RunWith(AndroidJUnit4::class)
class TravelerPublicationHistoryTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerPublicationFixture()
    private val writes = AtomicInteger()
    private val earlier = PublicVersion(f.base.planId, "prior", 2, Instant.parse("2026-12-19T04:10:00Z"),
        "Museum dan pasar tradisional", 1, false)
    private val latest = earlier.copy(publicationId = "current", version = 4, title = "Jelajah museum",
        publishedAt = Instant.parse("2026-12-27T06:00:00Z"), current = true)
    @Volatile private var token = "a".repeat(64)
    @Volatile private var missing = false
    private val snapshot get() = PublicVersionPreview(earlier, "Sehari di Yogyakarta", mapOf(1 to "Museum"),
        listOf(PublicItineraryStop("stop", f.base.spot.copy(title = "Museum Sonobudoyo"), 1, 0,
            "Masuk dari gerbang utara.", null, 45, "09:00", null)), token)
    private fun awaitTag(tag: String) = ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun click(tag: String) {
        awaitTag(tag)
        ui.onNodeWithTag(tag).performScrollTo().performClick()
    }
    private fun preview(published: Boolean = true, failure: CatalogResult<ItineraryDistribution>? = null) {
        f.published = published
        f.publishedSlug = "jelajah-museum"
        f.base.plan = f.base.plan.copy(stops = f.base.plan.stops.map { it.copy(note = "Catatan rahasia") })
        f.history = object : TravelerItineraryDistributionRepository by f.base.distribution {
            override suspend fun versions(id: String, page: Int) = CatalogResult.Ready(
                PublicVersionPage(listOf(if (page == 1) latest else earlier), page, 2, 2))
            override suspend fun version(id: String, publicationId: String): CatalogResult<PublicVersionPreview> =
                if (missing || id != earlier.itineraryId || publicationId != earlier.publicationId)
                    CatalogResult.HttpError(404) else CatalogResult.Ready(snapshot)
            override suspend fun restoreVersion(preview: PublicVersionPreview, key: String): CatalogResult<ItineraryDistribution> {
                assertEquals(snapshot, preview)
                assertTrue(key.isNotBlank())
                writes.incrementAndGet()
                if (failure != null) return failure
                f.base.plan = f.base.plan.copy(itinerary = f.base.plan.itinerary.copy(title = earlier.title))
                return CatalogResult.Ready(f.owner())
            }
        }
        ui.setContent {
            PublicationTestContent {
                TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        awaitTag("navigation-profile")
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.base.plan.itinerary.title).performClick()
        ui.onNodeWithText("Tinjau publikasi").performScrollTo().performClick()
        click("version-history-open")
        awaitTag("history-version-4")
        ui.onNodeWithText("Versi terbaru", substring = true).assertExists()
        capturePublicationProof("history")
        click("version-next")
        awaitTag("history-version-2")
        ui.onNodeWithText(earlier.title).performClick()
        awaitTag("restore-version")
        ui.onNodeWithText("Catatan rahasia", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Museum Sonobudoyo").assertExists()
        capturePublicationProof("preview")
    }

    @Test fun publicRevisionShowsDistinctTimesOnTheSameDate() = checkDates(revised = true)
    @Test fun firstPublicReleaseHasNoRevisionLabel() = checkDates(revised = false)

    private fun checkDates(revised: Boolean) {
        f.snapshot = f.base.publicSnapshot.copy(publishedAt = earlier.publishedAt, version = 5,
            lastPublishedAt = if (revised) Instant.parse("2026-12-19T04:10:39Z") else earlier.publishedAt)
        ui.setContent { PublicationTestContent { TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) } }
        awaitTag("navigation-community")
        ui.onNodeWithTag("navigation-community").performClick()
        click("public-plan-action")
        awaitTag("publication-first")
        ui.onNodeWithTag("publication-first").assert(hasText("Dipublikasikan", substring = true))
        if (revised) {
            ui.onNodeWithTag("publication-first").assert(hasText(".10.00", substring = true))
            ui.onNodeWithTag("publication-revised").assert(hasText(".10.39", substring = true))
            capturePublicationProof("dates")
        } else ui.onNodeWithTag("publication-revised").assertDoesNotExist()
    }

    @Test fun restoreOnlyChangesDraftAfterExplicitConfirmation() {
        preview()
        click("restore-version")
        awaitTag("restore-confirm")
        ui.mainClock.advanceTimeBy(700)
        ui.waitForIdle()
        ui.onNodeWithTag("restore-confirm").assertIsDisplayed()
        ui.onNodeWithTag("restore-cancel").assertIsDisplayed()
        // The sheet is a separate Android window. Wait for its compositor frame as well.
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(250, 3_000)
        capturePublicationProof("confirm")
        ui.onNodeWithTag("restore-cancel").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("restore-confirm").fetchSemanticsNodes().isEmpty() }
        assertEquals(0, writes.get())
        click("restore-version")
        awaitTag("restore-confirm")
        ui.onNodeWithTag("restore-confirm").performClick()
        ui.waitUntil(10_000) { writes.get() == 1 && ui.onAllNodesWithTag("version-history").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText(earlier.title).assertExists()
        assertTrue(f.published)
        assertEquals("jelajah-museum", f.publishedSlug)
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.unpublishCalls.get())
        assertEquals(1, writes.get())
    }

    @Test fun withdrawnVersionDetectsConcurrentEditsAndAccessLoss() {
        preview(published = false)
        token = "b".repeat(64)
        click("restore-version")
        awaitTag("version-reload")
        ui.onNodeWithTag("restore-confirm").assertDoesNotExist()
        missing = true
        click("version-reload")
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Versi ini tidak tersedia", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(earlier.title).assertDoesNotExist()
        assertEquals(0, writes.get())
    }

    @Test fun lostReplyDoesNotRepeatRestore() = verifyRejectedRestore(CatalogResult.NetworkError, "Hasil pemulihan")
    @Test fun staleDraftKeepsPrivateNotes() = verifyRejectedRestore(CatalogResult.HttpError(409), "Draf berubah")

    private fun verifyRejectedRestore(failure: CatalogResult<ItineraryDistribution>, message: String) {
        preview(failure = failure)
        click("restore-version")
        awaitTag("restore-confirm")
        ui.onNodeWithTag("restore-confirm").performClick()
        awaitTag("version-reload")
        ui.onNodeWithText(message, substring = true).assertExists()
        ui.onNodeWithText("Lihat draf").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText(f.base.plan.itinerary.title).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Catatan rahasia", f.base.plan.stops.single().note)
        assertEquals(1, writes.get())
    }

    @Test fun sessionChangeDiscardsConfirmation() {
        preview()
        click("restore-version")
        awaitTag("restore-confirm")
        f.base.identityState.value = f.base.identityState.value.copy(signedIn = false, generation = 2)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("restore-confirm").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText(earlier.title).assertDoesNotExist()
        assertEquals(0, writes.get())
    }
}
