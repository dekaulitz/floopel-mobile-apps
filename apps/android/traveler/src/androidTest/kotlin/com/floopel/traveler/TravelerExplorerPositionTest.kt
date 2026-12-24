package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.testing.TravelerFixture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Actual Explorer button/navigation wiring; isolated repositories and native-location result, no real account/GPS. */
@RunWith(AndroidJUnit4::class)
class TravelerExplorerPositionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val calls = AtomicInteger()
    private fun launch(status: TravelerMapLocationStatus, point: GeoPoint?) {
        val fixture = TravelerFixture()
        ui.setContent {
            TravelerApp(fixture.runtime, {}, language = "id", mapLocation = { calls.incrementAndGet(); point },
                mapLocationStatus = { status }, mapRenderer = { request, modifier, events ->
                    Box(modifier) { Text(request.camera.points.firstOrNull()?.latitude.toString(), Modifier.testTag("position-test-camera")) }
                    LaunchedEffect(Unit) { events.status(TravelerMapStatus.READY) }
                }, backHandler = { enabled, back -> BackHandler(enabled, back) })
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-explorer").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-explorer").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("explorer-my-location").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        calls.set(0) // This test counts Explorer taps independently of Home's authorized location read.
    }
    private fun staysOnExplorer() {
        ui.onNodeWithTag("explorer-content").assertIsDisplayed()
        ui.onNodeWithTag("traveler-navigation").assertIsDisplayed()
        ui.onNodeWithTag("explorer-overlay").assertDoesNotExist()
    }
    @Test fun pressingPositionTwiceWithLocationEnabledMovesCameraWithoutOpeningActivation() {
        launch(TravelerMapLocationStatus.READY, GeoPoint(-6.12, 107.21))
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.waitUntil(8_000) { calls.get() == 1 }
        ui.onNodeWithTag("position-test-camera").assertTextEquals("-6.12")
        staysOnExplorer()
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.waitUntil(8_000) { calls.get() == 2 }
        staysOnExplorer(); assertEquals(2, calls.get())
    }
    @Test fun firstPermissionRequestAndDeniedResultDoNotNavigateAwayFromExplorer() {
        launch(TravelerMapLocationStatus.PERMISSION_REQUIRED, null)
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.waitUntil(8_000) { calls.get() == 1 }
        staysOnExplorer(); assertEquals(1, calls.get())
    }
}
