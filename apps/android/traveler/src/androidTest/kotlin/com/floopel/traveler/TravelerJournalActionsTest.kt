package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** These controls must be testable without changing an account, a device permission or the system locale. */
@RunWith(AndroidJUnit4::class)
class TravelerJournalActionsTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val languages = mutableListOf<String>()
    private val device = object : TravelerDeviceNotifications {
        override val state = MutableStateFlow(DeviceNotificationState(DeviceNotificationStatus.PERMISSION_REQUIRED))
        override fun refresh() = Unit
        override fun activate() = error("Unexpected activation")
        override fun openSettings() = error("Unexpected system settings")
    }
    @Volatile private var saved: CatalogResult<SavedSpotPage> = CatalogResult.Ready(SavedSpotPage(emptyList(), 1, 0))

    private fun launch() {
        val r = f.runtime
        val account = object : TravelerAccountRepository by r.account {
            override suspend fun security() = CatalogResult.Ready(CredentialCapabilities(hasPassword = true, googleConnected = false))
        }
        val spots = object : TravelerSavedSpotRepository by r.savedSpots {
            override suspend fun savedSpots(page: Int) = saved
        }
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications,
            account, r.legal, r.registration, r.publicContent, spots, r.questGroups, r.newOperationKey, r.startup)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, googleSignIn = { error("Unexpected sign-in") },
                    selectLanguage = { languages += it }, deviceNotifications = device,
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-content").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun settings(label: String) {
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("journal-actions")!!.resolve("$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun pushSwitchStagesOneChoiceUntilSaveAndCannotRequestPermissionWhileUnavailable() {
        settings("Notifikasi perangkat")
        val toggle = ui.onNodeWithText("Notifikasi push")
        ui.onAllNodes(isToggleable()).assertCountEquals(1)
        toggle.assertIsOff().assertHeightIsAtLeast(64.dp)
        val save = ui.onNodeWithText("Simpan pilihan")
        save.assertIsNotEnabled()
        capture("push-off")
        toggle.performClick().assertIsOn()
        save.assertIsEnabled()
        capture("push-on")
        device.state.value = DeviceNotificationState(DeviceNotificationStatus.UNAVAILABLE)
        ui.waitUntil(4_000) { ui.onAllNodes(isNotEnabled() and isToggleable()).fetchSemanticsNodes().isNotEmpty() }
        toggle.assertIsOff()
        save.assertIsNotEnabled()
    }

    @Test fun languageReflectsTheCurrentChoiceAndOnlySendsChanges() {
        settings("Bahasa aplikasi")
        ui.onNodeWithText("Bahasa Indonesia").assertIsSelected().performClick()
        assertEquals(emptyList<String>(), languages)
        capture("language")
        ui.onNodeWithText("English").assertIsNotSelected().performClick()
        assertEquals(listOf("en"), languages)
    }

    @Test fun securityOffersActualMethodsAndRoutesToThePasswordForm() {
        settings("Keamanan dan Google")
        ui.onNodeWithText("Kelola Google").assertIsEnabled()
        ui.onNodeWithText("Akun terhubung Google").assertDoesNotExist()
        capture("security")
        ui.onNodeWithText("Ubah kata sandi").performClick()
        ui.onNodeWithText("Jaga keamanan akunmu").assertIsDisplayed()
    }

    @Test fun savedSpotsFailureCannotMasqueradeAsEmptyAndRetryCanOpenExplorer() {
        saved = CatalogResult.NetworkError
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Spot tersimpan").performScrollTo().performClick()
        ui.onNodeWithText("Belum ada tempat tersimpan").assertDoesNotExist()
        ui.onNodeWithText("Jelajahi tempat").assertDoesNotExist()
        saved = CatalogResult.Ready(SavedSpotPage(emptyList(), 1, 0))
        ui.onNodeWithText("Coba lagi").performClick()
        ui.onNodeWithText("Belum ada tempat tersimpan").assertIsDisplayed()
        capture("saved-empty")
        ui.onNodeWithText("Jelajahi tempat").performClick()
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
    }

    @Test fun partialSavedListDoesNotMistakeASingleLoadedRowForTheEntireCollection() {
        saved = CatalogResult.Ready(SavedSpotPage(listOf(f.spot), 1, 2, 3))
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Spot tersimpan").performScrollTo().performClick()
        ui.onNodeWithText("Koleksi saya").assertIsDisplayed()
        ui.onNodeWithTag("all-saved-spots").assertDoesNotExist()
        ui.onNodeWithText(f.spot.title).assertHasClickAction()
    }

    @Test fun savedSpotKeepsZeroDurationAndOtherPlacesLeadToExplorer() {
        saved = CatalogResult.Ready(SavedSpotPage(listOf(f.spot.copy(visitMinutes = 0)), 1, 1))
        launch()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Spot tersimpan").performScrollTo().performClick()
        ui.onNodeWithText(f.spot.title).assertHasClickAction()
        ui.onNodeWithText("0 menit", substring = true).assertIsDisplayed()
        capture("saved")
        ui.onNodeWithTag("all-saved-spots").performScrollTo().performClick()
        ui.onNodeWithTag("all-saved-spots").assertDoesNotExist()
        ui.onNodeWithText("Koleksi saya").assertIsDisplayed()
        ui.onNodeWithText(f.spot.title).assertHasClickAction()
        ui.onNodeWithText("Temukan tempat lain").performClick()
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
    }

    @Test fun approvedHistoryOnlyShowsEndedAccessAndCanReturnToTheMarketplace() {
        f.noticeResult = CatalogResult.Ready(f.notice.copy(applicationStatus = TripApplicationStatus.APPROVED))
        launch()
        ui.onNodeWithContentDescription("Notifikasi").performClick()
        ui.onNodeWithText("Keanggotaan Trip diakhiri").performScrollTo().performClick()
        ui.onNodeWithText("Permohonan disetujui").assertIsDisplayed()
        ui.onNodeWithText("Keanggotaan sudah berakhir.").assertIsDisplayed()
        ui.onNodeWithText("Akses anggota tidak lagi tersedia.").assertIsDisplayed()
        ui.onNodeWithText("Buka Trip").assertDoesNotExist()
        capture("ended")
        ui.onNodeWithText("Kembali ke Open Trip").performClick()
        ui.onNodeWithTag("market-agenda").assertIsDisplayed()
    }
}
