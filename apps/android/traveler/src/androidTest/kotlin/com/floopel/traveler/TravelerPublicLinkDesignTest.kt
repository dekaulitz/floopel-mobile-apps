package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.TravelerIdentityView
import com.floopel.feature.traveler.links.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import org.junit.Assert.*
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compose delivery of validated links; domain doubles do not prove live domain association. */
@RunWith(AndroidJUnit4::class)
class TravelerPublicLinkDesignTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private var incoming by mutableStateOf<TravelerIncomingLink?>(null)
    private val consumed = mutableListOf<Long>()
    @After fun discardSyntheticAutofillSession() {
        if (android.os.Build.VERSION.SDK_INT >= 26) ui.runOnUiThread {
            ui.activity.getSystemService(android.view.autofill.AutofillManager::class.java)?.cancel()
        }
    }
    private fun launch(f: TravelerFigmaFixture) {
        ui.setContent { TravelerApp(f.runtime, {}, publicWebOrigin = "https://traveler.example.test",
            incomingLink = incoming, onLinkConsumed = { consumed += it; incoming = null },
            backHandler = { enabled, back -> BackHandler(enabled, back) }) }
    }
    private fun request(id: Long, target: TravelerPublicTarget) = TravelerIncomingLink(id, TravelerPublicLink("id", target))

    @Test fun aColdLinkWaitsForLoginThenReadsThePublicTripWithoutApplying() {
        val f = TravelerFigmaFixture()
        f.base.identityState.value = TravelerIdentityView(generation = 1)
        incoming = request(1, TravelerPublicTarget.OpenTrip(f.base.tripId))
        launch(f)
        ui.waitUntil(10_000) { ui.onAllNodesWithText("Masuk").fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { assertTrue(consumed.isEmpty()); assertEquals(0, f.base.workingPlanCalls.get()) }
        ui.onNodeWithTag("login-email").performTextInput("fixture@example.test")
        ui.onNodeWithTag("login-password").performTextInput("synthetic-password")
        ui.onNodeWithTag("login-submit").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText(f.base.openTrip.name).fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { assertEquals(listOf(1L), consumed); assertEquals(0, f.base.tripCreateCalls.get()); assertEquals(0, f.base.workingPlanCalls.get()) }
        ui.onNodeWithTag("trip-application-open-form").assertExists()
    }

    @Test fun aWarmLinkChangesTheReaderOnceAndDoesNotReplayOnRecomposition() {
        val f = TravelerFigmaFixture()
        incoming = request(1, TravelerPublicTarget.Spot(f.spot.slug)); launch(f)
        ui.waitUntil(10_000) { ui.onAllNodesWithText(f.spot.title).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("spot-detail-content").assertExists()
        ui.onNodeWithTag("spot-share").assertDoesNotExist()
        ui.runOnIdle { incoming = request(2, TravelerPublicTarget.Quest("quest-simulasi")) }
        ui.waitUntil(10_000) { ui.onAllNodesWithContentDescription("Bagikan Quest").fetchSemanticsNodes().isNotEmpty() }
        ui.runOnIdle { assertEquals(listOf(1L, 2L), consumed); assertNull(f.base.identityState.value.running) }
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("spot-detail-content").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(f.spot.title).assertExists()
        ui.runOnIdle { assertEquals(listOf(1L, 2L), consumed) }
    }
}
