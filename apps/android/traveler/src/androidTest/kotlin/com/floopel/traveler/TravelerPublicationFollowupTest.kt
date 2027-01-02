package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import com.floopel.traveler.platform.media.AndroidTravelerPhotoPicker
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Extends FC-10 evidence; does not reproduce/reapply its layout implementation. */
@RunWith(AndroidJUnit4::class)
class TravelerPublicationFollowupTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val uploads = AtomicInteger()
    private val picks = AtomicInteger()
    private val uploadGate = CompletableDeferred<Unit>()
    private var gated = false
    private var published = false
    private var status: CatalogResult<ItineraryCoverStatus> = CatalogResult.Ready(ItineraryCoverStatus("cover", CoverProcessing.READY, false))
    private var uploadResult: CatalogResult<ItineraryCoverStatus> = CatalogResult.Ready(ItineraryCoverStatus("cover", CoverProcessing.PROCESSING, false))
    private var fontBefore: String? = null
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
    @After fun cleanup() { uploadGate.complete(Unit); fontBefore?.let { shell("settings put system font_scale $it") } }
    private fun image(): TravelerImage {
        val bitmap = Bitmap.createBitmap(480, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(70, 65, 145)) }
        return try { val stream = ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream); TravelerImage(stream.toByteArray(), "image/png") }
        finally { bitmap.recycle() }
    }
    private fun runtime(): TravelerRuntime {
        val distribution = object : TravelerItineraryDistributionRepository by f.distribution {
            override suspend fun read(id: String): CatalogResult<ItineraryDistribution> {
                val result = f.distribution.read(id)
                return if (published && result is CatalogResult.Ready)
                    CatalogResult.Ready(result.value.copy(visibility = "public")) else result
            }
            override suspend fun cover(id: String) = status
            override suspend fun uploadCover(id: String, bytes: ByteArray, mimeType: String, key: String): CatalogResult<ItineraryCoverStatus> {
                uploads.incrementAndGet(); assertTrue(bytes.isNotEmpty()); assertEquals("image/png", mimeType)
                if (gated) uploadGate.await()
                if (uploadResult is CatalogResult.Ready) status = uploadResult
                return uploadResult
            }
        }
        val r = f.runtime
        return TravelerRuntime(r.identity, r.catalog, r.itineraries, distribution, r.trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
    }
    private fun launch(picker: suspend () -> TravelerImage? = { picks.incrementAndGet(); image() }) {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        val runtime = runtime()
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, photoPicker = picker, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Itinerary saya").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.plan.itinerary.title).performClick(); ui.onNodeWithText("Tinjau publikasi").performScrollTo().performClick()
    }
    private fun acknowledge() {
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().performClick()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().performClick()
    }
    private fun capture(name: String) {
        ui.waitForIdle(); val folder = requireNotNull(ui.activity.getExternalFilesDir("layout-followup-audit")); folder.mkdirs()
        folder.resolve("publication-$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    @Test fun uploadControlUsesTheSelectedPhotoDisablesDuringTransferAndRetainsAcknowledgementsWhileProcessing() {
        gated = true; launch(); acknowledge()
        ui.onNodeWithText("Unggah sampul").performScrollTo().performClick()
        ui.waitUntil(5_000) { uploads.get() == 1 }
        ui.onNodeWithText("Unggah sampul").assertIsNotEnabled(); capture("upload-busy")
        uploadGate.complete(Unit)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Foto sedang diproses. Periksa statusnya sebelum melanjutkan.").fetchSemanticsNodes().isNotEmpty() ||
            ui.onAllNodesWithText("Periksa status foto").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Saya telah meninjau catatan untuk publik.").performScrollTo().assertIsOn()
        ui.onNodeWithText("Saya memahami konten ini akan terbuka untuk publik.").performScrollTo().assertIsOn()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled(); capture("upload-processing")
        assertEquals(1, picks.get()); assertEquals(1, uploads.get()); assertEquals(0, f.publicationCalls.get())
    }
    @Test fun knownUploadFailureIsVisibleAndAPlanWithoutReadyCoverCannotPublish() {
        status = CatalogResult.HttpError(404); uploadResult = CatalogResult.HttpError(422)
        launch(); ui.onNodeWithText("Unggah sampul").performScrollTo().performClick()
        ui.waitUntil(5_000) { uploads.get() == 1 && ui.onAllNodesWithText("Periksa kembali isianmu.").fetchSemanticsNodes().isNotEmpty() }
        capture("upload-error"); acknowledge()
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled(); assertEquals(0, f.publicationCalls.get())
    }
    @Test fun anUnknownReplacementUploadCannotPublishDifferentContentOrChooseAnotherPhoto() {
        uploadResult = CatalogResult.NetworkError
        launch(); acknowledge(); ui.onNodeWithText("Unggah sampul").performScrollTo().performClick()
        ui.waitUntil(5_000) { uploads.get() == 1 && ui.onAllNodesWithText("Koneksi belum tersedia. Periksa internet lalu coba lagi.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("publication-submit").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("Unggah sampul").performScrollTo().assertIsNotEnabled(); capture("upload-unknown")
        assertEquals(1, uploads.get()); assertEquals(0, f.publicationCalls.get())
    }
    @Test fun largeOsFontKeepsUploadAcknowledgementsAndBottomPublishReachableByScroll() {
        fontBefore = shell("settings get system font_scale"); shell("settings put system font_scale 2")
        ui.activityRule.scenario.recreate(); ui.waitUntil(5_000) { ui.activity.resources.configuration.fontScale == 2f }
        launch(); ui.onNodeWithText("Unggah sampul").performScrollTo().assertIsDisplayed(); capture("font200-upload")
        acknowledge(); ui.onNodeWithTag("publication-submit").performScrollTo().assertIsDisplayed().assertIsEnabled(); capture("font200-bottom")
        assertEquals(0, uploads.get()); assertEquals(0, f.publicationCalls.get())
    }
    @Test fun publishedOwnerCanTapTheCoverControlTwiceAfterCancelWithoutPublishing() {
        published = true
        launch { picks.incrementAndGet(); null }
        ui.onNodeWithTag("publication-management").assertIsDisplayed()
        repeat(2) { attempt ->
            ui.onNodeWithTag("choose-cover").performScrollTo().assertIsEnabled().performTouchInput { click() }
            ui.waitUntil(5_000) { picks.get() == attempt + 1 }
        }
        ui.onNodeWithTag("publication-edit").performScrollTo().performClick()
        ui.onNodeWithTag("publication-cover").performScrollTo().assertIsEnabled().performTouchInput { click() }
        ui.waitUntil(5_000) { picks.get() == 3 }
        assertEquals(0, uploads.get())
        assertEquals(0, f.publicationCalls.get())
    }

    @Test fun publicationOpensTheNativePhotoPickerAndCancelDoesNotUpload() {
        published = true
        val reference = AtomicReference<AndroidTravelerPhotoPicker>()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.onActivity { reference.set(AndroidTravelerPhotoPicker(it)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        val picker = reference.get()
        // AndroidX can use a system picker, the Play services backport or DocumentsUI.
        val intent = ActivityResultContracts.PickVisualMedia().createIntent(
            ui.activity, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
        val pickerPackage = requireNotNull(intent.component ?: intent.resolveActivity(ui.activity.packageManager)).packageName
        check(pickerPackage != ui.activity.packageName)
        launch(picker::select)
        ui.onNodeWithTag("choose-cover").performScrollTo().assertIsEnabled().performTouchInput { click() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.toString() == pickerPackage }
        assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        val appPackage = ui.activity.packageName
        ui.waitUntil(8_000) { automation.rootInActiveWindow?.packageName?.toString() == appPackage }
        ui.waitForIdle()
        ui.onNodeWithText("Unggah sampul").assertIsEnabled(); assertEquals(0, uploads.get()); capture("native-picker-cancelled")
    }
}
