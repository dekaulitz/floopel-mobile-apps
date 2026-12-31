package com.floopel.traveler

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.maps.model.LatLng
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.core.designsystem.theme.FloopelTheme
import com.floopel.core.model.AppProduct
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.GeoPoint
import android.graphics.RectF
import com.floopel.traveler.platform.maps.AndroidTravelerMap
import com.floopel.traveler.platform.maps.SpotTarget
import com.floopel.traveler.platform.maps.spotAt
import com.floopel.traveler.platform.maps.visiblePinArea
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/** Real Maps SDK layer and lifecycle, with no account, backend write or synthetic catalog position. */
@RunWith(AndroidJUnit4::class)
class TravelerMapLocationLayerTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun findMap(view: View): MapView? = if (view is MapView) view else (view as? ViewGroup)?.let { parent ->
        (0 until parent.childCount).firstNotNullOfOrNull { findMap(parent.getChildAt(it)) }
    }
    @Test fun overlappingLabelRetainsTheNearbySymbolAndOnlyItsIconHitArea() {
        val label = RectF(50f, 140f, 230f, 227f)
        val symbol = RectF(124f, 195f, 156f, 227f)
        val other = RectF(30f, 90f, 185f, 185f)
        assertSame(symbol, visiblePinArea(label, symbol, listOf(other), 400f, 70f, 420f))
        assertSame(label, visiblePinArea(label, symbol, emptyList(), 400f, 70f, 420f))
        assertNull(visiblePinArea(label, symbol, listOf(symbol), 400f, 70f, 420f))
        assertNull(visiblePinArea(label, symbol, emptyList(), 400f, 70f, 210f))
        val targets = listOf(SpotTarget("museum", 140f, 140f, 0f, false))
        assertEquals("museum", targets.spotAt(140f, 211f))
        assertNull(targets.spotAt(140f, 155f))
    }

    @Test fun dragKeepsTheVisibleLabelWhenAnOverlappingNeighbourArrivesFirst() {
        val point = GeoPoint(-7.8, 110.36)
        val first = TravelerMapPin("first", "Taman Sari", point, spotMarker = ExplorerSpotMarker("heritage"))
        val neighbour = first.copy(id = "second", title = "Museum", spotMarker = ExplorerSpotMarker("museum"))
        val pins = mutableStateOf(listOf(first))
        val selected = AtomicReference<String>()
        val gestures = AtomicInteger()
        val settledAfterPan = AtomicReference<TravelerMapViewport>()
        val map = AtomicReference<GoogleMap>()
        val camera = TravelerMapCamera("keep", listOf(point), 15f)
        val events = TravelerMapEvents(selected::set, viewport = { viewport ->
            if (gestures.get() > 0 && abs(viewport.center.longitude - point.longitude) > .00001) {
                settledAfterPan.set(viewport)
            }
        }, gestureStarted = {
            gestures.incrementAndGet()
            pins.value = listOf(neighbour, first)
        })
        ui.setContent {
            FloopelTheme(AppProduct.TRAVELER) {
                AndroidTravelerMap(TravelerMapRequest(camera, pins.value, labels = true),
                    Modifier.fillMaxSize(), events)
            }
        }
        ui.waitUntil(20_000) {
            ui.runOnUiThread { findMap(ui.activity.window.decorView)?.getMapAsync(map::set) }
            map.get() != null
        }
        ui.runOnIdle { map.get().mapType = GoogleMap.MAP_TYPE_NONE }
        ui.waitUntil(10_000) {
            ui.runOnUiThread { map.get().cameraPosition.zoom == camera.zoom }
        }
        val view = ui.runOnIdle { requireNotNull(findMap(ui.activity.window.decorView)) }
        val origin = IntArray(2)
        ui.runOnIdle { view.getLocationOnScreen(origin) }
        fun touch(action: Int, t: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, origin[0] + x, origin[1] + y, 0)
            try { InstrumentationRegistry.getInstrumentation().sendPointerSync(event) }
            finally { event.recycle() }
        }
        val start = SystemClock.uptimeMillis()
        val y = view.height * .65f
        touch(MotionEvent.ACTION_DOWN, start, view.width * .4f, y)
        for (step in 1..15) {
            SystemClock.sleep(32)
            touch(MotionEvent.ACTION_MOVE, start, view.width * (.4f + step * .01f), y)
        }
        SystemClock.sleep(160)
        touch(MotionEvent.ACTION_UP, start, view.width * .55f, y)
        ui.waitUntil(10_000) { gestures.get() > 0 }
        // An idle callback for the initial camera can arrive after the first touch.
        ui.waitUntil(10_000) { settledAfterPan.get() != null }
        val icon = ui.runOnIdle {
            val projected = map.get().projection.toScreenLocation(LatLng(point.latitude, point.longitude))
            assertFalse(map.get().isMyLocationEnabled)
            assertNotEquals(point.longitude, map.get().cameraPosition.target.longitude, .00001)
            Offset(projected.x.toFloat(), projected.y - 16f * ui.activity.resources.displayMetrics.density)
        }
        val tap = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, tap, icon.x, icon.y)
        touch(MotionEvent.ACTION_UP, tap, icon.x, icon.y)
        ui.waitUntil(5_000) { selected.get() != null }
        assertEquals(first.id, selected.get())
    }

    @Test fun userLayerIsEnabledOnlyForExplorerInTheForegroundWithoutAnotherPositionButtonOrCameraReset() {
        assertTrue("Native GPS permission must be granted for this integration case",
            ui.activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ui.activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
        val show = mutableStateOf(true)
        val map = AtomicReference<GoogleMap>()
        val view = AtomicReference<MapView>()
        val camera = TravelerMapCamera("kept-camera", listOf(GeoPoint(-6.3, 106.7)), 14f)
        ui.setContent { FloopelTheme(AppProduct.TRAVELER) { AndroidTravelerMap(TravelerMapRequest(camera, emptyList(), showUserLocation = show.value),
            Modifier.fillMaxSize(), TravelerMapEvents({})) } }
        ui.waitUntil(20_000) {
            ui.runOnUiThread { findMap(ui.activity.window.decorView)?.let { found -> view.set(found); found.getMapAsync(map::set) } }
            map.get() != null
        }
        ui.runOnIdle {
            assertTrue(map.get().isMyLocationEnabled); assertFalse(map.get().uiSettings.isMyLocationButtonEnabled)
            show.value = false
        }
        ui.runOnIdle { assertFalse(map.get().isMyLocationEnabled); show.value = true }
        ui.runOnIdle { assertTrue(map.get().isMyLocationEnabled) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        ui.activityRule.scenario.onActivity { assertFalse(map.get().isMyLocationEnabled) }
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.runOnIdle {
            assertTrue(map.get().isMyLocationEnabled)
            assertSame(view.get(), findMap(ui.activity.window.decorView))
            assertEquals(-6.3, map.get().cameraPosition.target.latitude, .0001)
            assertFalse(map.get().uiSettings.isMyLocationButtonEnabled)
        }
    }
}
