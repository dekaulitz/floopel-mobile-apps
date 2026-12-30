package com.floopel.traveler

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerPhotoFixture
import com.floopel.traveler.platform.media.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.Locale

/** Production Compose and native codec/picker, with isolated domain doubles for all writes. */
@RunWith(AndroidJUnit4::class)
class TravelerPhotoDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val picked = AtomicInteger()
    private val files = mutableListOf<File>()
    private val originalLocale = Locale.getDefault()
    private var originalFontScale: Float? = null
    private val dialogFontScale = AtomicReference(0f)
    @After fun cleanup() {
        Locale.setDefault(originalLocale)
        originalFontScale?.let { shell("settings put system font_scale $it") }
        files.forEach { check(it.delete()) }
    }
    private fun shell(command: String) {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
    }
    private fun avatar(): String = File.createTempFile("photo-avatar-fixture-", ".png", ui.activity.cacheDir).also {
        files += it; it.writeBytes(image().bytes)
    }.toURI().toString()
    private fun image(): ProfilePhotoImage {
        val bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(Color.rgb(60, 47, 170)); drawRect(0f, 0f, 240f, 320f, android.graphics.Paint().apply { color = Color.rgb(244, 175, 41) }) }
        return try { val bytes = ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes); ProfilePhotoImage(bytes.toByteArray(), "image/png") }
        finally { bitmap.recycle() }
    }
    private fun launch(f: TravelerPhotoFixture = TravelerPhotoFixture(), scale: Float = 1f,
        picker: suspend () -> ProfilePhotoSelection? = { picked.incrementAndGet(); ProfilePhotoSelection.Loaded(image()) },
        bannerPicker: (suspend () -> TravelerImage?)? = null, language: String = "id") {
        if (scale != 1f) {
            originalFontScale = Settings.System.getFloat(ui.activity.contentResolver, Settings.System.FONT_SCALE, 1f)
            shell("settings put system font_scale $scale")
            ui.activityRule.scenario.recreate()
            ui.waitUntil(8_000) { ui.activity.resources.configuration.fontScale == scale }
        }
        Locale.setDefault(Locale.forLanguageTag(language))
        ui.setContent {
            val density = LocalDensity.current.density
            val context = LocalContext.current
            val configuration = LocalConfiguration.current
            val localizedConfiguration = remember(configuration, language) { Configuration(configuration).apply { setLocales(LocaleList.forLanguageTags(language)); fontScale = scale } }
            val localized = remember(context, localizedConfiguration) { context.createConfigurationContext(localizedConfiguration) }
            CompositionLocalProvider(LocalDensity provides Density(density, scale), LocalContext provides localized, LocalConfiguration provides localizedConfiguration) {
                TravelerApp(f.runtime, {}, photoPicker = bannerPicker, profilePhotoPicker = picker,
                    profilePhotoCropper = AndroidProfilePhotoCropper, photoWindowStyle = { dialogFontScale.set(LocalDensity.current.fontScale); PhotoWindowStyle(it) },
                    language = language,
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithText(if (language == "id") "Halo, Traveler" else "Hi, Traveler").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun editProfile() {
        ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.onNodeWithText("Edit profil").performClick()
        ui.onNodeWithTag("profile-edit-photo").assertIsEnabled()
    }
    private fun photo() { ui.onNodeWithTag("profile-edit-photo").performClick(); ui.onNodeWithTag("profile-photo-choose").assertIsDisplayed() }
    private fun select() {
        ui.onNodeWithTag("profile-photo-choose").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-crop-ready").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun done() { ui.onNodeWithTag("profile-photo-crop-done").performScrollTo().performClick() }
    private fun back() {
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        ui.waitForIdle()
    }
    private fun capture(name: String) {
        val file = File(ui.activity.getExternalFilesDir(null), "photo-audit/$name.png"); file.parentFile?.mkdirs()
        file.outputStream().buffered().use { output ->
            check(ui.onNodeWithTag("profile-photo-flow").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output))
        }
    }
    @Test fun chooseAndCropUseFigmaGuttersCenteredPreviewAndExplicitCancel() {
        val f = TravelerPhotoFixture(); launch(f); editProfile(); photo()
        val density = ui.activity.resources.displayMetrics.density
        val flow = ui.onNodeWithTag("profile-photo-flow").fetchSemanticsNode().boundsInRoot
        val choose = ui.onNodeWithTag("profile-photo-choose").fetchSemanticsNode().boundsInRoot
        assertEquals(20f * density, choose.left - flow.left, 1f); assertEquals(166f * density, choose.height, 1f)
        capture("photo-current")
        select()
        val crop = ui.onNodeWithTag("profile-photo-crop-ready").fetchSemanticsNode().boundsInRoot
        assertEquals(crop.width, crop.height, 1f); assertEquals(flow.center.x, crop.center.x, 1f)
        assertEquals(minOf(280f * density, flow.width - 40f * density), crop.width, 2f)
        capture("photo-crop")
        val preview = ui.onNodeWithTag("profile-photo-crop-ready")
        ui.onNodeWithTag("profile-photo-rotate").assertDoesNotExist()
        ui.onNodeWithText("Batal").assertDoesNotExist()
        val before = preview.captureToImage().asAndroidBitmap()
        preview.performTouchInput { click() }
        ui.onNodeWithText("Foto akan diunggah", substring = true).assertIsDisplayed()
        ui.onNodeWithTag("profile-photo-rotate").performScrollTo().performClick()
        preview.performScrollTo()
        assertTrue(!before.sameAs(preview.captureToImage().asAndroidBitmap()))
        preview.performClick()
        ui.onNodeWithTag("profile-photo-rotate").assertDoesNotExist()
        ui.onNode(hasContentDescription("Kembali") and hasAnyAncestor(hasTestTag("profile-photo-flow"))).performClick()
        ui.onNodeWithTag("profile-photo-choose").assertExists(); assertEquals(0, f.uploadCalls.get()); assertEquals(1, picked.get())
    }
    @Test fun readyRequiresStatusAndCanonicalAvatarWhileMetadataDraftSurvives() {
        val f = TravelerPhotoFixture(); f.nextAvatar = avatar()
        launch(f); editProfile()
        ui.onNodeWithContentDescription("Nama depan").performTextReplacement("Draft tetap")
        photo(); select()
        val actions = ui.onNodeWithTag("profile-photo-crop-ready").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        ui.runOnIdle { assertTrue(actions.first { it.label == "Perbesar foto" }.action()) }
        done(); ui.waitUntil(8_000) { f.uploadCalls.get() == 1 }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Foto diproses. Menunggu hasil…").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-photo-progress").assertIsDisplayed()
        ui.onNodeWithTag("profile-photo-return").assertDoesNotExist()
        ui.onNodeWithTag("profile-photo-choose").assertDoesNotExist()
        assertEquals(1, f.uploadCalls.get())
        capture("photo-processing")
        assertNotNull(f.received)
        f.statusResult = CatalogResult.Ready(ProfilePhotoUpload(f.uploadId, ProfilePhotoStatus.READY))
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-return").fetchSemanticsNodes().isNotEmpty() }
        capture("photo-ready")
        back()
        ui.onNodeWithContentDescription("Nama depan").assertTextContains("Draft tetap")
        assertEquals(1, f.uploadCalls.get()); assertEquals(0, f.metadataCalls.get())
    }
    @Test fun closingPhotoWithoutSavingMetadataPreservesTheMountedEditorDraft() {
        val f = TravelerPhotoFixture(); launch(f); editProfile()
        ui.onNodeWithContentDescription("Nama depan").performTextReplacement("Draft belum disimpan")
        photo(); select(); back()
        ui.onNodeWithTag("profile-photo-choose").assertExists()
        back()
        ui.onNodeWithContentDescription("Nama depan").assertTextContains("Draft belum disimpan")
        assertEquals(0, f.uploadCalls.get()); assertEquals(0, f.metadataCalls.get())
    }
    @Test fun cancellingReselectionKeepsTheAdjustedPreviewWithoutUploading() {
        val f = TravelerPhotoFixture()
        launch(f, picker = { if (picked.incrementAndGet() == 1) ProfilePhotoSelection.Loaded(image()) else null })
        editProfile(); photo(); select()
        val preview = ui.onNodeWithTag("profile-photo-crop-ready")
        val actions = preview.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        ui.runOnIdle { assertTrue(actions.first { it.label == "Putar 90°" }.action()) }
        preview.performScrollTo()
        val rotated = preview.captureToImage().asAndroidBitmap()
        ui.onNodeWithTag("profile-photo-reselect").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-crop-ready").fetchSemanticsNodes().isNotEmpty() }
        preview.performScrollTo()
        assertTrue(rotated.sameAs(preview.captureToImage().asAndroidBitmap()))
        assertEquals(2, picked.get())
        assertEquals(0, f.uploadCalls.get())
    }
    @Test fun canceledSystemSelectionReturnsToCurrentWithoutAnyWrite() {
        val f = TravelerPhotoFixture(); launch(f, picker = { picked.incrementAndGet(); null }); editProfile(); photo()
        ui.onNodeWithTag("profile-photo-choose").performClick(); ui.waitForIdle()
        ui.onNodeWithTag("profile-photo-choose").assertIsEnabled(); assertEquals(1, picked.get()); assertEquals(0, f.uploadCalls.get())
    }
    @Test fun changeLimitShowsItsSpecificMessageAndKeepsTheOldPhoto() {
        val f = TravelerPhotoFixture(); f.uploadResult = CatalogResult.HttpError(429, code = ProfilePhotoCodes.ChangeLimited, retryAfterSeconds = 60)
        launch(f); editProfile(); photo(); select(); done()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-choose-again").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-photo-choose-again").assertIsNotEnabled()
        ui.onNodeWithTag("profile-photo-current-avatar").assertExists(); assertEquals(1, f.uploadCalls.get())
        capture("photo-change-limited")
    }
    @Test fun failedProcessingKeepsOldAvatarAndRequiresAnotherExplicitSelection() {
        val f = TravelerPhotoFixture()
        val original = f.profile.copy(avatarUrl = avatar())
        f.profile = original
        f.statusResult = CatalogResult.Ready(ProfilePhotoUpload(f.uploadId, ProfilePhotoStatus.FAILED))
        launch(f); editProfile(); photo(); select(); done()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-choose-again").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Pilih foto lain dan coba lagi.").assertExists()
        ui.onNodeWithText("Foto belum tersimpan").assertExists()
        assertEquals(original, f.profile)
        assertEquals(0, f.metadataCalls.get())
        ui.onNodeWithTag("profile-photo-choose-again").assertIsEnabled()
        assertEquals(1, f.uploadCalls.get())
        assertEquals(1, picked.get())
    }
    @Test fun failedStatusCheckCanRecoverByReadingWithoutUploadingAgain() {
        val f = TravelerPhotoFixture(); f.statusResult = CatalogResult.NetworkError
        launch(f); editProfile(); photo(); select(); done()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-check").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-artwork-ready").fetchSemanticsNodes().isNotEmpty() }
        val art = ui.onNodeWithTag("profile-photo-artwork-ready").fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        assertEquals(176f * density, art.width, 1f); assertEquals(117.333f * density, art.height, 2f)
        capture("photo-review")
        f.nextAvatar = "https://fixture.invalid/new.jpg"; f.statusResult = CatalogResult.Ready(ProfilePhotoUpload(f.uploadId, ProfilePhotoStatus.READY))
        val gate = CompletableDeferred<Unit>(); f.beforeStatus = { gate.await() }
        ui.onNodeWithTag("profile-photo-check").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-artwork-ready").fetchSemanticsNodes().isNotEmpty() }
        val checking = ui.onNodeWithTag("profile-photo-artwork-ready").fetchSemanticsNode().boundsInRoot
        assertEquals(148f * density, checking.width, 1f); assertEquals(98.6667f * density, checking.height, 2f)
        capture("photo-checking"); gate.complete(Unit)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-return").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, f.uploadCalls.get())
    }
    @Test fun twoHundredPercentFontKeepsCropDoneAndCancelReachable() {
        val f = TravelerPhotoFixture(); launch(f, 2f, language = "en")
        ui.onAllNodesWithText("Profile").onLast().performClick(); ui.onNodeWithText("Edit profile").performClick(); photo(); select()
        assertEquals(2f, dialogFontScale.get(), 0f)
        val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        ui.onNodeWithText("Use cropped photo").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertEquals(2f, layout.single().layoutInput.density.fontScale, 0f)
        ui.onNodeWithTag("profile-photo-crop-done").performScrollTo().assertIsDisplayed().assertIsEnabled()
        capture("photo-crop-en-font200")
        ui.onNodeWithTag("profile-photo-crop-ready").performScrollTo().performClick()
        ui.onNodeWithTag("profile-photo-rotate").performScrollTo().assertIsDisplayed().assertIsEnabled()
        ui.onNode(hasContentDescription("Back") and hasAnyAncestor(hasTestTag("profile-photo-flow"))).assertIsDisplayed().performClick()
        ui.onNodeWithTag("profile-photo-choose").assertExists()
        assertEquals(0, f.uploadCalls.get())
    }
    private fun nativePicker(registry: ActivityResultRegistry? = null): AndroidTravelerPhotoPicker {
        val result = AtomicReference<AndroidTravelerPhotoPicker>()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.onActivity { activity -> result.set(if (registry == null) AndroidTravelerPhotoPicker(activity)
            else AndroidTravelerPhotoPicker(activity, registry = registry)) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        return result.get()
    }
    private fun cancelExternalPicker() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val contract = ActivityResultContracts.PickVisualMedia()
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        val intent = contract.createIntent(ui.activity, request)
        val expectedPicker = intent.component ?: intent.resolveActivity(ui.activity.packageManager)
        // The AndroidX backport can live in Play services on older Android images.
        ui.waitUntil(12_000) {
            val pkg = instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString().orEmpty()
            pkg.isNotBlank() && (pkg == expectedPicker?.packageName || pkg.contains("providers.media") || pkg.contains("documentsui"))
        }
        instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        ui.waitForIdle()
    }
    @Test fun realSdkProfilePickerOpensAndCancelDoesNotUpload() {
        val picker = nativePicker(); val f = TravelerPhotoFixture(); launch(f, picker = picker::selectProfile)
        editProfile(); photo(); ui.onNodeWithTag("profile-photo-choose").performClick(); cancelExternalPicker()
        ui.onNodeWithTag("profile-photo-choose").assertIsEnabled(); assertEquals(0, f.uploadCalls.get())
    }
    @Test fun realSdkTripBannerPickerOpensFromTheFirstTap() {
        val picker = nativePicker(); val f = TravelerPhotoFixture(); launch(f, bannerPicker = picker::select)
        ui.onAllNodesWithText("Profile").onLast().performClick(); ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNodeWithText("Trip simulasi").performClick()
        ui.onNodeWithTag("trip-manage").performScrollTo().performClick()
        ui.onNodeWithText("Banner perjalanan").performScrollTo().performClick()
        ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick(); cancelExternalPicker()
        assertEquals(0, f.base.bannerCalls.get()); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun myItineraryCanOpenTripFormAndItsNativeBannerPickerWithoutCreatingATrip() {
        val picker = nativePicker(); val f = TravelerPhotoFixture(); launch(f, bannerPicker = picker::select)
        ui.onAllNodesWithText("Profile").onLast().performClick(); ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.base.plan.itinerary.title).performClick()
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").performScrollTo().assertIsEnabled()
        ui.onNodeWithTag("trip-date-field").performScrollTo().assertIsEnabled()
        ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick(); cancelExternalPicker()
        assertEquals(0, f.base.bannerCalls.get()); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun missingPhotoPickerOpensDocumentsAndCancelAllowsAnotherPick() {
        val attempts = mutableListOf<String>()
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                if (contract is androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia) {
                    attempts.add("media")
                    throw ActivityNotFoundException("Picker unavailable")
                }
                check(contract is androidx.activity.result.contract.ActivityResultContracts.OpenDocument)
                check((input as Array<*>).all { it.toString().startsWith("image/") })
                attempts.add("documents")
                dispatchResult(requestCode, Activity.RESULT_CANCELED, Intent())
            }
        }
        val picker = nativePicker(registry)
        kotlinx.coroutines.runBlocking {
            repeat(2) { assertEquals(null, picker.select()) }
        }
        assertEquals(listOf("media", "documents", "media", "documents"), attempts)
    }

    @Test fun missingPickerActivityDoesNotPermanentlyBlockTheNextLaunch() {
        val launches = AtomicInteger()
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                if (launches.incrementAndGet() <= 2) throw ActivityNotFoundException("Fixture no handler")
                dispatchResult(requestCode, Activity.RESULT_CANCELED, Intent())
            }
        }
        val picker = nativePicker(registry); val f = TravelerPhotoFixture(); launch(f, picker = picker::selectProfile)
        editProfile(); photo(); ui.onNodeWithTag("profile-photo-choose").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("profile-photo-choose-again").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-photo-choose-again").performScrollTo().performClick()
        ui.waitUntil(5_000) { launches.get() == 3 }; assertEquals(0, f.uploadCalls.get())
    }
    @Test fun emptyOwnedItineraryCannotCreateATrip() {
        val f = TravelerPhotoFixture(); f.base.plan = f.base.plan.copy(stops = emptyList(), itinerary = f.base.plan.itinerary.copy(stops = 0))
        launch(f); ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick(); ui.onNodeWithText(f.base.plan.itinerary.title).performClick()
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().assertIsNotEnabled(); assertEquals(0, f.base.tripCreateCalls.get())
    }
    @Test fun ownedItineraryCreatesOneFixtureTripAfterExplicitFormSubmission() {
        val f = TravelerPhotoFixture()
        f.base.plan = f.base.plan.copy(stops = f.base.plan.stops.map { it.copy(arriveTime = "09:00") })
        launch(f)
        ui.onAllNodesWithText("Profile").onLast().performClick(); ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.base.plan.itinerary.title).performClick(); ui.onNodeWithTag("itinerary-create-private").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").performScrollTo().performTextReplacement("Trip fixture baru")
        ui.onNodeWithTag("trip-create-name").performImeAction()
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        val firstDate = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Jakarta")).plusDays(14)
        val lastDate = firstDate.plusDays((f.base.plan.itinerary.days - 1).toLong())
        ui.onNodeWithTag("trip-date-$firstDate").performClick()
        if (firstDate.month != lastDate.month) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("trip-date-$lastDate").performClick()
        ui.onNodeWithTag("trip-dates-confirm").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().performClick()
        ui.onNodeWithTag("action-result-primary").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.base.tripCreateCalls.get() == 1 }
        assertEquals(firstDate.toString(), f.base.createdTripDraft?.startsOn)
        assertEquals(lastDate.toString(), f.base.createdTripDraft?.endsOn)
        assertEquals("Asia/Jakarta", f.base.createdTripDraft?.timezone)
        assertEquals(0, f.base.bannerCalls.get())
    }
    @Test fun ownPublishedCardKeepsItsReaderButDoesNotOfferCopy() {
        val f = TravelerPhotoFixture(); f.profile = f.profile.copy(username = f.base.publicPlan.ownerUsername)
        launch(f); ui.onAllNodesWithText("Profile").onLast().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("@${f.profile.username}").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Community").onLast().performClick()
        ui.onNodeWithTag("public-plan-copy").assertDoesNotExist()
        ui.onNodeWithTag("public-plan-action").performScrollTo().performClick()
        ui.onNodeWithText(f.base.publicPlan.title).assertExists(); assertEquals(0, f.base.cloneCalls.get())
    }
}
