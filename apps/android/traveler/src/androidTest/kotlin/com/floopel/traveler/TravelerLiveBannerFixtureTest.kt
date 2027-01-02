package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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

/** Explicit opt-in only. Real native adapters/backend/worker; all session and journal state stays in memory. */
@RunWith(AndroidJUnit4::class)
class TravelerLiveBannerFixtureTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var runtime: TravelerRuntime? = null
    private var inputFile: File? = null
    private val stores = mutableListOf<MemoryStore>()
    private val creates = AtomicInteger()
    private val uploads = AtomicInteger()
    private val ready = AtomicBoolean()
    private val photo = AtomicBoolean()
    private val createOutcome = AtomicReference("not_called")
    private val uploadOutcome = AtomicReference("not_called")

    private class MemoryStore : RefreshCredentialStore, ItineraryRecoveryStore, TripRecoveryStore {
        @Volatile private var value: String? = null
        override fun read() = value
        override fun write(record: String) { value = record }
        override fun clear() { value = null }
    }
    private fun memory() = MemoryStore().also(stores::add)
    @After fun close() {
        runtime?.close?.invoke()
        stores.forEach(MemoryStore::clear)
        inputFile?.let { check(!it.exists() || it.delete()) }
    }
    private fun CatalogResult<*>.safeOutcome(): String = when (this) {
        is CatalogResult.Ready -> "ready"
        is CatalogResult.HttpError -> "http_$status"
        is CatalogResult.Maintenance -> "maintenance"
        CatalogResult.NetworkError -> "network_error"
        CatalogResult.InvalidResponse -> "invalid_response"
    }
    private fun syntheticImage(): TravelerImage {
        val bitmap = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(60, 47, 170))
            drawRect(0f, 0f, 320f, 320f, Paint().apply { color = Color.rgb(244, 175, 41) })
        }
        val bytes = ByteArrayOutputStream().use { buffer -> bitmap.compress(Bitmap.CompressFormat.JPEG, 95, buffer); buffer.toByteArray() }
        bitmap.recycle()
        return TravelerImage(bytes, "image/jpeg")
    }
    @Test fun nativeCreateAndBannerUploadReachReadyAndRenderTheActualRemoteImage(): Unit {
        assumeTrue("Requires a separately provisioned disposable local fixture",
            InstrumentationRegistry.getArguments().getString("floopelLiveBannerFixture") == "true")
        check(BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".dev"))
        val input = File(ui.activity.getExternalFilesDir("audit"), "banner-fixture-input.json").also { inputFile = it }
        val fixture = JSONObject(input.readText())
        check(fixture.optBoolean("fixture_only") && fixture.getString("origin") == BuildConfig.API_ORIGIN)
        val native = androidTravelerRuntime(BuildConfig.API_ORIGIN, BuildConfig.VERSION_NAME, memory(), memory(), memory(), memory(), memory(),
            { UUID.randomUUID().toString() }, mediaStore = memory(), creationRouteStore = memory(), startup = object : TravelerStartupRepository {
                override suspend fun read() = TravelerIntroProgress(completed = true)
                override suspend fun saveStep(step: Int) {}
                override suspend fun complete() {}
            }).also { runtime = it }
        runBlocking {
            withTimeout(30_000) {
                native.identity.login(fixture.getString("identifier"), fixture.getString("password"))
                val identity = native.identity.view.first { !it.busy && (it.signedIn || it.failure != null) }
                assertTrue("Synthetic fixture must authenticate through the real native adapter", identity.signedIn)
            }
        }
        val observedTrips = object : TravelerTripRepository by native.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                creates.incrementAndGet()
                return native.trips.create(itineraryId, draft, key).also { createOutcome.set(it.safeOutcome()) }
            }
            override suspend fun uploadBanner(id: String, bytes: ByteArray, mimeType: String, key: String): CatalogResult<TripBannerStatus> {
                uploads.incrementAndGet()
                return native.trips.uploadBanner(id, bytes, mimeType, key).also { uploadOutcome.set(it.safeOutcome()) }
            }
            override suspend fun bannerStatus(id: String): CatalogResult<TripBannerStatus> = native.trips.bannerStatus(id).also {
                if (it is CatalogResult.Ready && it.value.processing == CoverProcessing.READY) ready.set(true)
            }
            override suspend fun detail(id: String): CatalogResult<TravelerTrip> = native.trips.detail(id).also {
                if (it is CatalogResult.Ready && it.value.bannerPhoto != null) photo.set(true)
            }
        }
        val r = native
        val observed = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, observedTrips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup, r.close,
            r.comments, r.settings, r.erasure, r.moderation, r.legalDocuments, r.profilePhotos)
        val image = syntheticImage()
        ui.setContent { TravelerApp(observed, {}, language = "id", photoPicker = { image },
            backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        try {
            ui.waitUntil(30_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("navigation-profile").performClick()
            ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
            ui.waitUntil(30_000) { ui.onAllNodesWithTag("owned-plan-action-${fixture.getString("itinerary_id")}").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("owned-plan-action-${fixture.getString("itinerary_id")}").performScrollTo().performClick()
            ui.onNodeWithText("Buat Trip dari itinerary").performScrollTo().performClick()
            ui.onNode(hasSetTextAction() and hasText("Nama Trip")).performTextInput("Android banner smoke")
            ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick()
            ui.waitUntil(5_000) { ui.onAllNodesWithText("Foto telah dipilih. Foto akan diunggah setelah Trip berhasil dibuat.").fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(hasClickAction() and hasText("Pilih tanggal mulai dan selesai", substring = true)).performScrollTo().performClick()
            val date = LocalDate.now(ZoneId.of(fixture.getString("timezone")))
            ui.onNodeWithTag("trip-date-$date").performClick(); ui.onNodeWithTag("trip-date-$date").performClick()
            ui.onNodeWithTag("trip-dates-confirm").performScrollTo().performClick()
            ui.onNodeWithTag("trip-create-submit").performScrollTo().assertIsEnabled().performClick()
            ui.onNodeWithTag("action-result-primary").performScrollTo().performClick()
            ui.waitUntil(90_000) { ready.get() && photo.get() && ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
            ui.waitUntil(30_000) {
                val bitmap = ui.onNodeWithTag("trip-reader-cover").captureToImage().asAndroidBitmap()
                val left = bitmap.getPixel(bitmap.width / 4, bitmap.height / 2)
                val right = bitmap.getPixel(bitmap.width * 3 / 4, bitmap.height / 2)
                Color.red(left) > 190 && Color.green(left) > 120 && Color.blue(left) < 100 &&
                    Color.blue(right) > 120 && Color.red(right) < 120 && Color.green(right) < 100
            }
            assertEquals(1, creates.get()); assertEquals(1, uploads.get())
            File(ui.activity.getExternalFilesDir("audit-live-banner"), "rendered.png").outputStream().use {
                ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            // Only booleans/counts/status categories leave memory; never a credential, identity or signed media URL.
            val report = JSONObject().put("application_id", BuildConfig.APPLICATION_ID).put("synthetic_fixture", true)
                .put("native_create_calls", creates.get()).put("native_banner_upload_calls", uploads.get())
                .put("create_outcome", createOutcome.get()).put("upload_outcome", uploadOutcome.get())
                .put("worker_ready_observed", ready.get()).put("trip_photo_declared", photo.get())
            File(ui.activity.getExternalFilesDir("audit-live-banner"), "report.json").writeText(report.toString(2))
        }
    }
}
