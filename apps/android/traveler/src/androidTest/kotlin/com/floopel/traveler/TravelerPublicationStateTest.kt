package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.testing.TravelerPublicationFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerPublicationStateTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun launch(f: TravelerPublicationFixture) {
        ui.setContent {
            IndonesianTestContent { TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.base.plan.itinerary.title).performClick()
        ui.onNodeWithText("Tinjau publikasi").performScrollTo().performClick()
    }
    @Test fun publicDraftRequiresBothAcknowledgementsAndNeverPreviewsPrivateTips() {
        val f = TravelerPublicationFixture().apply {
            published = true
            publishedSlug = "public-version"
            unpublishedChanges = true
            base.plan = base.plan.copy(stops = base.plan.stops.map { it.copy(tips = "Hanya untuk pemilik", note = "Pribadi") })
        }
        launch(f)
        ui.onNodeWithTag("publication-edit").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").assertIsNotEnabled()
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").assertIsNotEnabled()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithText("Perubahan belum terbit.").assertIsDisplayed()
        ui.onNodeWithText("Hanya untuk pemilik", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Pribadi", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("publication-previous").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("publication-confirm").assertDoesNotExist()
        assertEquals(0, f.base.publicationCalls.get())
        assertEquals(0, f.unpublishCalls.get())
    }

    private fun review() {
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().performClick()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithText("Periksa privasi").assertIsDisplayed()
    }
    private fun publish() {
        review()
        ui.onNodeWithTag("publication-confirm").performScrollTo().performClick()
    }
    @Test fun privacyReviewGoesBackToAcknowledgedPreviewAndCanKeepTheDraftWithoutPublishing() {
        val f = TravelerPublicationFixture()
        launch(f)
        review()
        ui.onNodeWithTag("publication-confirm").assertIsEnabled()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("publication-submit").assertIsEnabled().performScrollTo().performClick()
        ui.onNodeWithTag("publication-keep-draft").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("itinerary-title").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, f.base.publicationCalls.get())
    }
    @Test fun rejectedPublicationRequiresReviewOfTheNewRevisionWithoutAutomaticRetry() {
        val f = TravelerPublicationFixture().apply { rejectOutdatedReview = true }
        launch(f)
        publish()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("publication-reload").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Versi berubah").assertIsDisplayed()
        ui.onNodeWithTag("publication-confirm").assertDoesNotExist()
        ui.onNodeWithTag("publication-submit").assertDoesNotExist()
        val reads = f.ownerReads.get()
        ui.onNodeWithTag("publication-reload").performClick()
        ui.waitUntil(8_000) { f.ownerReads.get() > reads }
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled()
        ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertCountEquals(2).assertAll(isOff())
        assertEquals(1, f.base.publicationCalls.get())
        assertFalse(f.published)
    }
    @Test fun reviewUsesOneCloneSwitchTwoAcknowledgementsAndEnablesPublishOnlyAfterBoth() {
        val f = TravelerPublicationFixture(); launch(f)
        ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertCountEquals(1)
        ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).assertCountEquals(2)
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().performClick()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsEnabled()
        assertEquals(0, f.base.publicationCalls.get()); capture("review-controls")
    }
    @Test fun publishMetadataWithoutStopCountDoesNotRenderThePlanAsEmpty() {
        val f = TravelerPublicationFixture(); launch(f); publish()
        ui.waitUntil(8_000) { f.ownerReads.get() == 2 }
        ui.onNodeWithText("Publikasi dikonfirmasi oleh server.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Rencana kosong belum dapat dipublikasikan. Tambahkan Spot terlebih dahulu.").assertDoesNotExist()
        ui.onNodeWithText("1 hari · 1 Spot · Sampul tersedia").assertExists()
        ui.onNodeWithText("Batalkan publikasi").assertExists()
        assertEquals(1, f.base.publicationCalls.get()); capture("confirmed-not-empty")
    }
    @Test fun confirmedOwnerAndMatchingPublicRowOpenCommunityAndManageWithoutAnotherWrite() {
        val f = TravelerPublicationFixture().apply { publishedSlug = "uji-publikasi" }
        launch(f)
        publish()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("community-published").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("published-read").assertIsEnabled()
        ui.onNodeWithTag("published-manage").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("publication-management").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, f.base.publicationCalls.get())
    }
    @Test fun ownerReadFailureAfterConfirmedPublishOffersOnlyReadRecovery() {
        val f = TravelerPublicationFixture(); f.onPublished = { f.failOwnerRead = true }; launch(f); publish()
        ui.waitUntil(8_000) { f.ownerReads.get() == 2 }
        ui.onNodeWithText("Koneksi belum tersedia. Periksa internet lalu coba lagi.").assertExists()
        // The successful write already transitioned to management. A failed owner read
        // must neither offer another publish nor allow a change to the published version.
        ui.onNodeWithTag("publication-management").assertExists()
        ui.onNodeWithTag("publication-submit").assertDoesNotExist()
        ui.onNodeWithTag("publication-edit").assertIsNotEnabled()
        ui.onNodeWithTag("publication-unpublish").assertIsNotEnabled()
        assertEquals(1, f.base.publicationCalls.get())
        ui.onNodeWithText("Rencana kosong belum dapat dipublikasikan. Tambahkan Spot terlebih dahulu.").assertDoesNotExist()
        capture("owner-read-failed")
        f.failOwnerRead = false; ui.onNodeWithText("Coba lagi").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.ownerReads.get() == 3 }
        ui.onNodeWithText("Koneksi belum tersedia. Periksa internet lalu coba lagi.").assertDoesNotExist()
        ui.onNodeWithText("Batalkan publikasi").performScrollTo().assertIsDisplayed().assertIsEnabled()
        assertEquals(1, f.base.publicationCalls.get()); assertEquals(0, f.unpublishCalls.get()); capture("owner-read-recovered")
    }
    private fun capture(name: String) {
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("audit")!!.resolve("publication-state-$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
