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
    private var automaticCalls = 0
    private var mapEvents: TravelerMapEvents? = null
    private val cameras = java.util.concurrent.CopyOnWriteArrayList<TravelerMapCamera>()
    private fun launch(status: TravelerMapLocationStatus, point: GeoPoint?) {
        val fixture = TravelerFixture()
        ui.setContent {
            TravelerApp(fixture.runtime, {}, language = "id", mapLocation = { calls.incrementAndGet(); point },
                mapLocationStatus = { status }, mapRenderer = { request, modifier, events ->
                    Box(modifier) { Text(request.camera.points.firstOrNull()?.latitude.toString(), Modifier.testTag("position-test-camera")) }
                    LaunchedEffect(request.camera.key) {
                        mapEvents = events
                        cameras += request.camera
                        events.status(TravelerMapStatus.READY)
                    }
                }, backHandler = { enabled, back -> BackHandler(enabled, back) })
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-explorer").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-explorer").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("explorer-my-location").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        automaticCalls = calls.getAndSet(0)
    }
    private fun staysOnExplorer() {
        ui.onNodeWithTag("explorer-content").assertIsDisplayed()
        ui.onNodeWithTag("traveler-navigation").assertIsDisplayed()
        ui.onNodeWithTag("explorer-overlay").assertDoesNotExist()
    }
    @Test fun pressingPositionTwiceWithLocationEnabledMovesCameraWithoutOpeningActivation() {
        launch(TravelerMapLocationStatus.READY, GeoPoint(-6.12, 107.21))
        ui.waitUntil(8_000) { cameras.isNotEmpty() }
        assertEquals(GeoPoint(-6.12, 107.21), cameras.first().points.single())
        assertEquals(16f, cameras.first().zoom)
        staysOnExplorer()
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.waitUntil(8_000) { calls.get() == 1 }
        ui.onNodeWithTag("position-test-camera").assertTextEquals("-6.12")
        assertEquals(16f, cameras.last().zoom)
        staysOnExplorer()
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.waitUntil(8_000) { calls.get() == 2 }
        staysOnExplorer(); assertEquals(2, calls.get())
    }
    @Test fun narrowingAnOversizedMapKeepsTheCurrentCenterAndNeverAsksForAnotherLocation() {
        launch(TravelerMapLocationStatus.READY, GeoPoint(-6.12, 107.21))
        ui.waitUntil(8_000) { mapEvents != null }
        val viewed = GeoPoint(-7.81, 110.36)
        ui.runOnIdle {
            checkNotNull(mapEvents).viewport(TravelerMapViewport(viewed, 3f, 85.0, -30.0, 135.0, 15.0))
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("map-limit-notice").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("map-limit-notice").performScrollTo().performClick()
        ui.onNodeWithTag("map-limit-preview").assertDoesNotExist()
        ui.onNodeWithTag("map-limit-narrow").performScrollTo().performClick()
        ui.waitUntil(8_000) { cameras.last().zoom == 4f }
        assertEquals(viewed, cameras.last().points.single())
        assertEquals(0, calls.get())
        staysOnExplorer()
    }

    @Test fun firstPermissionRequestAndDeniedResultDoNotNavigateAwayFromExplorer() {
        launch(TravelerMapLocationStatus.PERMISSION_REQUIRED, null)
        assertEquals(0, automaticCalls)
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.onNodeWithTag("map-allow").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        staysOnExplorer()
        ui.onNodeWithTag("explorer-my-location").performClick()
        ui.onNodeWithTag("map-decline").performClick()
        ui.onNodeWithTag("map-retry").performClick()
        ui.onNodeWithTag("map-allow").assertIsDisplayed()
        ui.runOnIdle { assertEquals(0, calls.get()) }
        ui.onNodeWithTag("map-allow").performClick()
        ui.waitUntil(8_000) { calls.get() == 1 }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("map-manual").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("map-manual").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithTag("map-retry").assertIsEnabled()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitForIdle()
        staysOnExplorer(); assertEquals(1, calls.get())
    }
}
