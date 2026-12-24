package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerTripScheduleDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun launch(schedule: OpenTripSchedule, status: TripStatus = TripStatus.ACTIVE): TravelerFixture {
        val f = TravelerFixture()
        f.trip = f.trip.copy(startsOn = "2030-11-22", endsOn = "2030-11-23", status = status,
            capabilities = TripMemberCapabilities(TripVisibility.PRIVATE, null, null, 5, 5, true, null, false, schedule))
        ui.setContent { TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    @Test fun upcomingTripUsesScheduledInHomeReaderAndOwnedListWithoutChangingLifecycle() {
        val f = launch(OpenTripSchedule.UPCOMING)
        ui.onNodeWithText("Trip akan datang").assertExists(); ui.onNodeWithText("Terjadwal").assertExists()
        ui.onNodeWithText("Lanjutkan trip").assertDoesNotExist(); ui.onNodeWithText("Lihat Trip").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Terjadwal").assertExists()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNode(hasText("Terjadwal") and hasAnyAncestor(hasTestTag("owned-trip-${f.tripId}")), true).assertExists()
        assertEquals(TripStatus.ACTIVE, f.trip.status); assertEquals(0, f.tripCreateCalls.get())
    }
    @Test fun endedScheduleDoesNotPretendTheOrganizerHasCompletedTheTrip() {
        launch(OpenTripSchedule.ENDED)
        ui.onNodeWithText("Trip belum diselesaikan").assertExists()
        ui.onNodeWithText("Menunggu penyelesaian").assertExists(); ui.onNodeWithText("Selesai").assertDoesNotExist()
        ui.onNodeWithText("Lihat Trip").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Menunggu penyelesaian").assertExists()
    }
    @Test fun missingScheduleDoesNotInferAnActiveOrScheduledTripFromThePhoneClock() {
        launch(OpenTripSchedule.UNKNOWN)
        ui.onNodeWithText("Jadwal belum tersedia").assertExists()
        ui.onNodeWithText("Terjadwal").assertDoesNotExist(); ui.onNodeWithText("Sedang berlangsung").assertDoesNotExist()
    }
    @Test fun completedLifecycleTakesPriorityOverAnOngoingScheduleSnapshot() {
        val f = launch(OpenTripSchedule.ONGOING, TripStatus.COMPLETED)
        ui.onNodeWithTag("navigation-profile").performClick(); ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        ui.onNode(hasText("Selesai") and hasAnyAncestor(hasTestTag("owned-trip-${f.tripId}")), true).assertExists()
        ui.onNodeWithTag("owned-trip-${f.tripId}").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-reader-cover").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Selesai").assertExists(); ui.onNodeWithText("Sedang berlangsung").assertDoesNotExist()
    }
}
