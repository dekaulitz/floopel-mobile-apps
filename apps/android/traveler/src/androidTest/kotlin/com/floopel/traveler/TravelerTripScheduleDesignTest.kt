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
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun launch(schedule: OpenTripSchedule, status: TripStatus = TripStatus.ACTIVE): TravelerFixture {
        val f = TravelerFixture()
        f.trip = f.trip.copy(startsOn = "2030-11-22", endsOn = "2030-11-23", status = status,
            capabilities = TripMemberCapabilities(TripVisibility.PRIVATE, null, null, 5, 5, true, null, false, schedule))
        ui.setContent { IndonesianTestContent { TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) } }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    private fun openOwned(f: TravelerFixture, status: String) {
        ui.onNodeWithText("Lanjutkan trip").assertDoesNotExist()
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Trip saya").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Trip saya").performScrollTo().performClick()
        val row = ui.onNodeWithTag("owned-trip-${f.tripId}")
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("owned-trip-${f.tripId}").fetchSemanticsNodes().isNotEmpty() }
        row.assertTextContains(status, substring = true).performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-manage").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun onlyAnOngoingActiveTripOffersContinuationOnHome() {
        launch(OpenTripSchedule.ONGOING)
        ui.onNodeWithTag("home-content").performScrollToNode(hasText("Lanjutkan trip"))
        ui.onNodeWithText("Lanjutkan trip").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("trip-manage").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Sedang berlangsung").assertExists()
    }

    @Test fun upcomingTripUsesScheduledInHomeReaderAndOwnedListWithoutChangingLifecycle() {
        val f = launch(OpenTripSchedule.UPCOMING)
        openOwned(f, "Terjadwal")
        ui.onNodeWithTag("trip-reader-cover").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Terjadwal"))
        ui.onNodeWithTag("trip-owner-schedule").assertIsEnabled()
        assertEquals(TripStatus.ACTIVE, f.trip.status)
        assertEquals(0, f.tripCreateCalls.get())
    }

    @Test fun endedScheduleDoesNotPretendTheOrganizerHasCompletedTheTrip() {
        val f = launch(OpenTripSchedule.ENDED)
        openOwned(f, "Menunggu penyelesaian")
        ui.onNodeWithText("Menunggu penyelesaian").assertExists()
        ui.onNodeWithText("Selesai").assertDoesNotExist()
    }

    @Test fun missingScheduleDoesNotInferAnActiveOrScheduledTripFromThePhoneClock() {
        val f = launch(OpenTripSchedule.UNKNOWN)
        openOwned(f, "Jadwal belum tersedia")
        ui.onNodeWithText("Jadwal belum tersedia").assertExists()
        ui.onNodeWithText("Terjadwal").assertDoesNotExist()
        ui.onNodeWithText("Sedang berlangsung").assertDoesNotExist()
    }

    @Test fun completedLifecycleTakesPriorityOverAnOngoingScheduleSnapshot() {
        val f = launch(OpenTripSchedule.ONGOING, TripStatus.COMPLETED)
        openOwned(f, "Selesai")
        ui.onNodeWithText("Selesai").assertExists(); ui.onNodeWithText("Sedang berlangsung").assertDoesNotExist()
    }
}
