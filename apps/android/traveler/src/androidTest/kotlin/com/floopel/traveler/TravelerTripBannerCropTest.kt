package com.floopel.traveler

import android.graphics.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import com.floopel.traveler.platform.media.AndroidTripBannerCropper
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerTripBannerCropTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val files = mutableListOf<File>()
    @After fun cleanup() { files.forEach { check(it.delete()) } }
    private fun portrait(): TravelerImage {
        val bitmap = Bitmap.createBitmap(480, 960, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
        Canvas(bitmap).apply { drawColor(Color.rgb(60, 47, 170)); drawRect(0f, 0f, 480f, 320f, Paint().apply { color = Color.rgb(244, 175, 41) }) }
        val out = ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out); bitmap.recycle()
        return TravelerImage(out.toByteArray(), "image/jpeg")
    }
    private fun form(f: TravelerFixture, uploaded: AtomicReference<ByteArray>) {
        val triples = object : TravelerTripRepository by f.trips {
            override suspend fun uploadBanner(id: String, bytes: ByteArray, mimeType: String, key: String): CatalogResult<TripBannerStatus> {
                uploaded.set(bytes)
                val file = File.createTempFile("cropped-trip-", ".jpg", ui.activity.cacheDir).also { it.writeBytes(bytes); files += it }
                f.trip = f.trip.copy(bannerPhoto = CatalogPhoto(file.toURI().toString(), "Synthetic crop"))
                return f.trips.uploadBanner(id, bytes, mimeType, key)
            }
        }
        f.plan = f.plan.copy(stops = f.plan.stops.map { it.copy(arriveTime = "09:00") })
        val r = f.runtime
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, triples, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
        val source = portrait()
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, photoPicker = { source }, bannerCropper = AndroidTripBannerCropper,
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.planId}").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").performScrollTo().performTextReplacement("Trip crop fixture")
        ui.onNodeWithTag("trip-create-name").performImeAction()
        ui.onNodeWithTag("trip-create-name").assertIsNotFocused()
        ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick()
        try { ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-banner-crop-ready").fetchSemanticsNodes().isNotEmpty() } }
        catch (failure: Throwable) {
            val node = if (ui.onAllNodesWithTag("trip-banner-crop").fetchSemanticsNodes().isNotEmpty()) ui.onNodeWithTag("trip-banner-crop") else ui.onRoot()
            ui.activity.getExternalFilesDir("audit-crop")!!.resolve("preview-failure.png").outputStream().use {
                node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            throw failure
        }
    }
    @Test fun movingPortraitToItsTopIsPreviewedAndOnlyTheConfirmedCropIsUploaded() {
        val f = TravelerFixture(); val uploaded = AtomicReference<ByteArray>(); form(f, uploaded)
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(0, f.bannerCalls.get())
        repeat(4) { ui.onNodeWithTag("trip-banner-crop-ready").performTouchInput {
            swipe(Offset(center.x, height * .2f), Offset(center.x, height * .85f), 500)
        } }
        val proof = ui.activity.getExternalFilesDir("audit-crop")!!.resolve("portrait-selection.png")
        proof.outputStream().use { ui.onNodeWithTag("trip-banner-crop").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        ui.onNodeWithTag("trip-banner-crop-apply").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-banner-crop").fetchSemanticsNodes().isEmpty() }
        val banner = ui.onNodeWithTag("trip-banner-preview").performScrollTo().assertIsDisplayed()
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(126f * density, banner.fetchSemanticsNode().boundsInRoot.height, 1f)
        ui.onNodeWithText("Ganti banner").performScrollTo().assertIsDisplayed()
        banner.performScrollTo()
        val preview = banner.captureToImage().asAndroidBitmap()
        preview.getPixel(preview.width / 2, preview.height / 2).let { pixel ->
            assertTrue("Form preview must show the selected crop", Color.red(pixel) > 190 && Color.green(pixel) > 120 && Color.blue(pixel) < 100)
        }
        val previewProof = ui.activity.getExternalFilesDir("audit-crop")!!.resolve("portrait-form.png")
        previewProof.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(0, f.bannerCalls.get()); assertNull(uploaded.get())
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        val departure = LocalDate.now(ZoneId.of("Asia/Jakarta")).plusDays(14)
        repeat(2) { ui.onNodeWithTag("trip-date-$departure").performClick() }
        ui.onNodeWithTag("trip-dates-confirm").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().performClick()
        ui.onNodeWithTag("action-result-primary").performScrollTo().performClick()
        ui.waitUntil(8_000) { uploaded.get() != null && f.bannerCalls.get() == 1 && f.tripCreateCalls.get() == 1 }
        val bitmap = BitmapFactory.decodeByteArray(uploaded.get(), 0, uploaded.get().size)
        assertEquals(TripBannerPolicy.AspectRatio, bitmap.width.toFloat() / bitmap.height, .01f)
        val pixel = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
        assertTrue("Top region must survive crop export", Color.red(pixel) > 190 && Color.green(pixel) > 120 && Color.blue(pixel) < 100)
        bitmap.recycle(); assertEquals(1, f.tripCreateCalls.get()); assertEquals(1, f.bannerCalls.get())
    }
    @Test fun cancelingThePreviewKeepsTheFormAndDoesNotCreateOrUploadAnything() {
        val f = TravelerFixture(); val uploaded = AtomicReference<ByteArray>(); form(f, uploaded)
        val photo = ui.onNodeWithTag("trip-banner-crop-ready")
        fun assertPreviewEdges(editing: Boolean) {
            val image = photo.captureToImage().asAndroidBitmap()
            for (y in listOf(image.height / 20, image.height * 19 / 20)) {
                val blue = Color.blue(image.getPixel(image.width / 2, y))
                assertTrue("Only crop mode shades the preview edges ($blue)", if (editing) blue < 110 else blue > 140)
            }
        }
        assertPreviewEdges(false)
        photo.performClick()
        ui.onNodeWithTag("trip-banner-rotate").assertExists()
        assertPreviewEdges(true)
        photo.performClick()
        ui.onNodeWithTag("trip-banner-rotate").assertDoesNotExist()
        assertPreviewEdges(false)
        ui.onNodeWithTag("trip-banner-crop-cancel").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("Trip crop fixture")).assertExists()
        ui.onNodeWithText("Foto telah dipilih. Foto akan diunggah setelah Trip berhasil dibuat.").assertDoesNotExist()
        ui.onNodeWithTag("trip-banner-preview").assertDoesNotExist()
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(0, f.bannerCalls.get()); assertNull(uploaded.get())
    }
    @Test fun rotatedNativeExportIsBoundedAndMalformedJpegDoesNotBecomeAnUpload() = runBlocking {
        val result = AndroidTripBannerCropper.crop(portrait(), TripBannerCrop(quarterTurns = 1))
        assertTrue(result is TripBannerCropResult.Ready)
        val bytes = (result as TripBannerCropResult.Ready).image.bytes()
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(TripBannerPolicy.AspectRatio, image.width.toFloat() / image.height, .01f)
        assertTrue(image.width <= TripBannerPolicy.MaxOutputWidth); image.recycle()
        assertEquals(TripBannerCropResult.Invalid, AndroidTripBannerCropper.crop(TravelerImage(byteArrayOf(1, 2, 3), "image/jpeg"), TripBannerCrop()))
    }
}
