package com.floopel.traveler

import android.Manifest
import android.content.pm.PackageManager
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.core.designsystem.theme.FloopelTheme
import com.floopel.core.model.AppProduct
import com.floopel.feature.traveler.*
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.traveler.platform.maps.AndroidTravelerMap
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
