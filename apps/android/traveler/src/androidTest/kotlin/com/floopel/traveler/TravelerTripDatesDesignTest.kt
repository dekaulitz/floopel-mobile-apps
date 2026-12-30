package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerSettingsRepository
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TravelerTripDatesDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun revealDate(date: LocalDate) {
        // The editor starts two weeks from now, which may be in the next month.
        ui.waitForIdle()
        if (ui.onAllNodesWithTag("trip-date-$date").fetchSemanticsNodes().isEmpty()) {
            ui.onNodeWithTag("trip-calendar-month").performClick()
            ui.onNodeWithText("Bulan sebelumnya").performClick()
            ui.waitForIdle()
        }
        ui.onNodeWithTag("trip-date-$date").assertExists()
    }

    private fun openForm(runtime: TravelerRuntime, f: TravelerFixture) {
        f.plan = f.plan.copy(stops = f.plan.stops.map { it.copy(arriveTime = "09:00") })
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, photoPicker = { TravelerImage(byteArrayOf(1), "image/png") },
                backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithTag("owned-plan-${f.planId}").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-create-private").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").performScrollTo().performTextReplacement("Trip tanggal simulasi")
        ui.onNodeWithTag("trip-create-name").performImeAction()
        ui.onNodeWithTag("trip-create-name").assertIsNotFocused()
    }
    @Test fun earlierEndPreservesDepartureAndOffersOneDayWithoutSubmitting() {
        val f = TravelerFixture()
        openForm(f.runtime, f)
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        val proposed = LocalDate.now(ZoneId.of("Asia/Jakarta")).plusDays(14)
        val start = if (proposed.dayOfMonth == 1) proposed.plusDays(1) else proposed
        revealDate(start)
        ui.onNodeWithTag("trip-date-$start").performClick()
        ui.onNodeWithTag("trip-date-" + start.minusDays(1)).performClick()
        ui.onNodeWithText("Tanggal selesai terlalu awal").assertIsDisplayed()
        ui.onNodeWithTag("trip-dates-confirm").assertDoesNotExist()
        ui.onNodeWithTag("trip-use-departure").performScrollTo().performClick()
        ui.onNodeWithTag("trip-calendar-months").assertDoesNotExist()
        ui.onNodeWithTag("trip-date-field").performScrollTo().assertTextContains("1 hari", substring = true)
        assertEquals(0, f.tripCreateCalls.get())
        assertEquals(0, f.bannerCalls.get())
    }

    @Test fun expiredEndDateExplainsTheProblemAndCorrectedDatesReachBannerUploadOnlyAfterCreation() {
        val f = TravelerFixture()
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(days = 3),
            dayTitles = mapOf(2 to "Jelajah kota", 3 to "Pulang"))
        openForm(f.runtime, f)
        ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick()
        ui.onNodeWithText("Foto telah dipilih. Foto akan diunggah setelah Trip berhasil dibuat.").assertExists()
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        val today = LocalDate.now(ZoneId.of("Asia/Jakarta"))
        val first = today.minusDays(2); val expired = today.minusDays(1)
        revealDate(first)
        ui.onNodeWithTag("trip-date-$first").performClick()
        if (YearMonth.from(expired) != YearMonth.from(first)) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("trip-date-$expired").performClick()
        ui.onNodeWithTag("trip-dates-error").performScrollTo().assertTextContains("Tanggal selesai Trip tidak boleh sebelum hari ini", substring = true)
        ui.onNodeWithTag("trip-dates-confirm").assertIsNotEnabled()
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(0, f.bannerCalls.get())
        // Selecting a past start is allowed; the end, in the itinerary timezone, is what must be current.
        if (YearMonth.from(first) != YearMonth.from(expired)) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeRight() }
        ui.onNodeWithTag("trip-date-$first").performClick()
        if (YearMonth.from(today) != YearMonth.from(first)) ui.onNodeWithTag("trip-calendar-months").performTouchInput { swipeLeft() }
        ui.onNodeWithTag("trip-date-$today").performClick()
        ui.onNodeWithTag("trip-dates-confirm").assertIsDisplayed().assertIsEnabled().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithText("Buat Trip?").assertIsDisplayed()
        assertEquals(0, f.tripCreateCalls.get()); assertEquals(0, f.bannerCalls.get())
        capture("trip-private-confirm")
        ui.onNodeWithTag("action-result-secondary").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-name").assertTextContains("Trip tanggal simulasi")
        ui.onNodeWithTag("trip-banner-preview").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("action-result-primary").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.bannerCalls.get() == 1 }
        assertEquals(1, f.tripCreateCalls.get()); assertEquals(1, f.bannerCalls.get())
    }
    @Test fun authoritativeServerDateIssueUsesALocalizedDateMessageWithoutClaimingThePhotoFailed() {
        val f = TravelerFixture(); val creates = AtomicInteger()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                creates.incrementAndGet(); return CatalogResult.HttpError(422, code = "VALIDATION", fieldIssues = listOf(CatalogFieldIssue("ends_on", "not_in_past")))
            }
        }
        val r = f.runtime
        openForm(TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup), f)
        ui.onNodeWithText("Pilih banner Trip (opsional)").performScrollTo().performClick()
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        val today = LocalDate.now(ZoneId.of("Asia/Jakarta"))
        revealDate(today)
        ui.onNodeWithTag("trip-date-$today").performClick(); ui.onNodeWithTag("trip-date-$today").performClick()
        ui.onNodeWithTag("trip-dates-confirm").assertIsDisplayed().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().performClick()
        ui.onNodeWithTag("action-result-primary").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Tanggal selesai Trip tidak boleh sebelum hari ini dalam zona waktu Trip. Pilih ulang tanggal perjalanan.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Tanggal selesai Trip tidak boleh sebelum hari ini dalam zona waktu Trip. Pilih ulang tanggal perjalanan.").assertExists()
        ui.onNodeWithText("Periksa kembali isianmu.").assertDoesNotExist()
        assertEquals(1, creates.get()); assertEquals(0, f.bannerCalls.get())
    }

    @Test fun publicCreationRequiresRegistrationAndReapprovalOfAChangedSourceDescription() {
        val f = TravelerFixture()
        val originalDescription = "Deskripsi yang disetujui sebelumnya"
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(description = originalDescription))
        val updatedDescription = "Deskripsi yang diperbarui setelah ditinjau"
        val submitted = CopyOnWriteArrayList<TripDraft>()
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                submitted += draft
                if (submitted.size == 1) {
                    f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(description = updatedDescription))
                    return CatalogResult.HttpError(422, code = "VALIDATION",
                        fieldIssues = listOf(CatalogFieldIssue("approved_description", "source_description_changed")))
                }
                return f.trips.create(itineraryId, draft, key)
            }
        }
        val r = f.runtime
        openForm(TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup), f)

        val privateOption = ui.onNodeWithTag("trip-kind-private")
        val publicOption = ui.onNodeWithTag("trip-kind-public")
        privateOption.performScrollTo().assertIsSelected()
        publicOption.assertIsNotSelected().performClick()
        publicOption.assertIsSelected()
        capture("trip-kind-picker")
        privateOption.performClick().assertIsSelected()
        ui.onNodeWithTag("trip-create-name").assertTextContains("Trip tanggal simulasi")

        val today = LocalDate.now(ZoneId.of("Asia/Jakarta"))
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        revealDate(today)
        repeat(2) { ui.onNodeWithTag("trip-date-$today").performClick() }
        ui.onNodeWithTag("trip-dates-confirm").assertIsDisplayed().performClick()
        privateOption.performScrollTo().assertIsSelected()
        publicOption.performScrollTo().performClick()
        ui.onNodeWithTag("trip-registration-change").performScrollTo().performClick()
        selectRegistrationTime("Buka pendaftaran", today, "09")
        selectRegistrationTime("Tutup pendaftaran", today, "09")
        ui.onNodeWithTag("registration-save").performScrollTo().performClick()
        ui.onNodeWithText("Waktu tutup harus setelah waktu mulai pendaftaran.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("trip-create-submit").assertDoesNotExist()
        ui.onNodeWithTag("trip-public-review").assertDoesNotExist()
        assertEquals(0, submitted.size)
        ui.onNodeWithTag("registration-repair").performScrollTo().performClick()
        ui.onNodeWithTag("registration-open").assert(hasContentDescription("09.00", substring = true))
        selectRegistrationTime("Tutup pendaftaran", today, "10")
        capture("trip-public-registration")
        ui.onNodeWithTag("registration-save").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().assertIsEnabled().performClick()
        val confirm = ui.onNodeWithTag("trip-public-confirm")
        val approve = ui.onNodeWithTag("trip-public-approve")
        val description = ui.onNodeWithTag("trip-public-description")
        description.performScrollTo().assertTextEquals(originalDescription)
        ui.onNodeWithTag("trip-review-visit-" + f.plan.stops.single().id).performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("spot-detail-content").fetchSemanticsNodes().isNotEmpty() }
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-public-review").fetchSemanticsNodes().isNotEmpty() }
        description.performScrollTo().assertTextEquals(originalDescription)
        assertEquals(0, submitted.size)
        // Public sharing is opt-in. Returning to the form keeps the window but drops consent.
        approve.performScrollTo().assertIsOff().performClick()
        ui.onNodeWithText("Ubah trip").performClick()
        ui.onNodeWithTag("trip-kind-public").performScrollTo().assertIsSelected()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().performClick()
        ui.onNodeWithTag("trip-public-review").assertIsDisplayed()
        approve.performScrollTo().assertIsOff().performClick()
        assertEquals(0, submitted.size)
        confirm.assertIsDisplayed().assertIsEnabled().performClick()

        ui.waitUntil(8_000) { ui.onAllNodesWithText(updatedDescription).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(originalDescription, submitted.single().approvedDescription)
        ui.onNodeWithText("Deskripsi sumber diperbarui.").assertIsDisplayed()
        confirm.assertDoesNotExist()
        ui.onNodeWithTag("trip-use-latest").performClick()
        description.performScrollTo().assertTextEquals(updatedDescription)
        assertEquals(1, submitted.size)
        capture("trip-public-review")
        approve.performScrollTo().assertIsOff().performClick()
        confirm.assertIsDisplayed().assertIsEnabled().performClick()
        ui.waitUntil(8_000) { f.tripCreateCalls.get() == 1 }
        val accepted = submitted.last()
        val zone = ZoneId.of("Asia/Jakarta")
        assertEquals(TripVisibility.PUBLIC, accepted.visibility)
        assertEquals(today.atTime(9, 0).atZone(zone).toInstant().toString(), accepted.registrationOpensAt)
        assertEquals(today.atTime(10, 0).atZone(zone).toInstant().toString(), accepted.registrationClosesAt)
        assertEquals(updatedDescription, accepted.approvedDescription)
        assertEquals(2, submitted.size)
    }

    @Test fun updatingARequiredPublicProfileChecksAnUncertainWriteAndReturnsToReviewWithoutCreatingATrip() {
        val f = TravelerFixture()
        val profilePublic = AtomicBoolean()
        val checks = AtomicInteger()
        val profileUpdates = CopyOnWriteArrayList<TravelerSettings>()
        val releaseUpdate = CompletableDeferred<Unit>()
        val finishFirstCheck = CompletableDeferred<Unit>()
        val drafts = CopyOnWriteArrayList<TripDraft>()
        val settings = object : TravelerSettingsRepository {
            override suspend fun load(): CatalogResult<TravelerSettings> {
                if (checks.incrementAndGet() == 1) {
                    finishFirstCheck.await()
                    return CatalogResult.NetworkError
                }
                return CatalogResult.Ready(TravelerSettings(false, true, false, profilePublic.get()))
            }
            override suspend fun save(settings: TravelerSettings): CatalogResult<TravelerSettings> {
                profileUpdates += settings
                releaseUpdate.await()
                profilePublic.set(true)
                return CatalogResult.NetworkError
            }
        }
        val trips = object : TravelerTripRepository by f.trips {
            override suspend fun create(itineraryId: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                drafts += draft
                return if (profilePublic.get()) f.trips.create(itineraryId, draft, key)
                else CatalogResult.HttpError(422, code = "VALIDATION",
                    fieldIssues = listOf(CatalogFieldIssue("profile_discoverable", "public_profile_required")))
            }
        }
        val r = f.runtime
        openForm(TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup,
            settings = settings), f)
        val today = LocalDate.now(ZoneId.of("Asia/Jakarta"))
        ui.onNodeWithTag("trip-date-field").performScrollTo().performClick()
        revealDate(today)
        repeat(2) { ui.onNodeWithTag("trip-date-$today").performClick() }
        ui.onNodeWithTag("trip-dates-confirm").assertIsDisplayed().performClick()
        ui.onNodeWithTag("trip-kind-public").performScrollTo().performClick()
        ui.onNodeWithTag("trip-registration-change").performScrollTo().performClick()
        selectRegistrationTime("Buka pendaftaran", today, "09")
        selectRegistrationTime("Tutup pendaftaran", today, "10")
        ui.onNodeWithTag("registration-save").performScrollTo().performClick()
        ui.onNodeWithTag("trip-create-submit").performScrollTo().performClick()
        val approve = ui.onNodeWithTag("trip-public-approve")
        val submit = ui.onNodeWithTag("trip-public-confirm")
        approve.performScrollTo().performClick()
        submit.assertIsDisplayed().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Profil masih dibatasi").fetchSemanticsNodes().isNotEmpty() }
        capture("trip-public-profile-required")
        assertEquals(1, drafts.size)
        assertEquals(0, profileUpdates.size)
        assertEquals(0, f.tripCreateCalls.get())
        val primary = ui.onNodeWithTag("action-result-primary")
        primary.performScrollTo().performClick()
        ui.onNodeWithText("Buka profil publik?").assertIsDisplayed()
        assertEquals(0, profileUpdates.size)
        primary.performScrollTo().performClick()
        ui.onNodeWithText("Membuka profil publik").assertIsDisplayed()
        primary.assertTextEquals("Periksa status").assertIsEnabled().performClick()
        primary.performClick()
        assertEquals(0, checks.get())
        releaseUpdate.complete(Unit)
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Memeriksa profil").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Memeriksa profil").assertIsDisplayed()
        primary.assertTextEquals("Tunggu hasil").assertIsNotEnabled()
        capture("trip-public-profile-checking")
        finishFirstCheck.complete(Unit)
        ui.waitUntil(8_000) {
            checks.get() == 1 && ui.onAllNodesWithText("Status perubahan belum diketahui").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf(TravelerSettings(null, null, null, true)), profileUpdates.toList())
        assertEquals(1, checks.get())
        primary.performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Profil publik sudah aktif").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, checks.get())
        assertEquals(1, profileUpdates.size)
        assertEquals(0, f.tripCreateCalls.get())
        primary.performScrollTo().performClick()
        approve.performScrollTo().assertIsOff().performClick()
        submit.assertIsDisplayed().assertIsEnabled()
        submit.assertIsDisplayed().performClick()
        ui.waitUntil(8_000) { f.tripCreateCalls.get() == 1 }
        assertEquals(2, drafts.size)
        assertEquals(drafts.first(), drafts.last())
    }

    private fun selectRegistrationTime(label: String, date: LocalDate, hour: String) {
        ui.onNodeWithContentDescription(label, substring = true).performScrollTo().performClick()
        revealDate(date)
        ui.onNodeWithTag("trip-date-$date").performClick()
        ui.onNodeWithTag("trip-dates-confirm").assertIsEnabled().performClick()
        val time = ui.onAllNodes(hasSetTextAction()).assertCountEquals(2)
        time[0].performTextReplacement(hour)
        time[1].performTextReplacement("00")
        ui.onNodeWithText("Gunakan tanggal").assertIsDisplayed().performClick()
    }

    private fun capture(name: String) {
        val output = ui.activity.getExternalFilesDir("audit")!!.resolve("$name.png")
        output.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
