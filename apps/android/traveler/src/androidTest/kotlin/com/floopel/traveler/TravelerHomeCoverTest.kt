package com.floopel.traveler

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerMapLocationStatus
import com.floopel.feature.traveler.domain.model.DeviceAdministrativeArea
import com.floopel.feature.traveler.domain.model.GeoPoint
import com.floopel.feature.traveler.domain.model.LocationReference
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerHomeCoverTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun checkCover(width: Int, fontScale: Float, name: String) {
        val folder = requireNotNull(ui.activity.getExternalFilesDir("audit-fixes"))
        val coverFile = folder.resolve("home-journal-local.png")
        val f = TravelerFigmaFixture(coverFile.takeIf { width == 400 && it.isFile }?.let { listOf(it.toURI().toString()) })
        f.deviceArea = DeviceAdministrativeArea("Yogyakarta", "DI Yogyakarta", "Indonesia", "ID",
            LocationReference(f.location.id, "Yogyakarta", "yogyakarta", "city"))
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        // A width modifier alone cannot expand a 320 dp device window to 400 dp.
        val viewportDensity = ui.activity.resources.displayMetrics.widthPixels.toFloat() / width
        ui.setContent {
            IndonesianTestContent {
                val density = minOf(LocalDensity.current.density, viewportDensity)
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    Box(Modifier.width(width.dp)) {
                        TravelerApp(f.runtime, {}, language = "id",
                            mapLocation = { GeoPoint(-7.81, 110.36) }, mapLocationStatus = { TravelerMapLocationStatus.READY },
                            backHandler = { enabled, back -> BackHandler(enabled, back) })
                    }
                }
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-cover-photo", true).fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(5_000) { ui.onAllNodes(hasTestTag("home-device-location") and hasText("Yogyakarta")).fetchSemanticsNodes().isNotEmpty() }
        val cover = ui.onNodeWithTag("home-cover", true).getUnclippedBoundsInRoot()
        val art = ui.onNodeWithTag("home-cover-photo", true).getUnclippedBoundsInRoot()
        assertEquals(cover, art)
        assertEquals(width.toFloat(), (cover.right - cover.left).value, .6f)
        val launcher = ui.onNodeWithTag("home-search-launcher").assertHasClickAction().getUnclippedBoundsInRoot()
        assertEquals(20f, (launcher.left - cover.left).value, .6f)
        assertEquals(20f, (cover.right - launcher.right).value, .6f)
        assertEquals(56f, (launcher.bottom - launcher.top).value, .6f)
        assertEquals(28f, (cover.bottom - launcher.top).value, .6f)
        val passport = ui.onNodeWithTag("home-passport").assertHasClickAction()
        passport.assert(hasText("1250 XP", substring = true))
        val row = passport.getUnclippedBoundsInRoot()
        val shortcuts = ui.onNodeWithTag("home-shortcuts", true).getUnclippedBoundsInRoot()
        assertEquals(12f, (row.top - launcher.bottom).value, .6f)
        assertEquals(12f, (shortcuts.top - row.bottom).value, .6f)
        assertEquals(launcher.left.value, shortcuts.left.value, .6f)
        assertEquals(launcher.right.value, shortcuts.right.value, .6f)
        if (fontScale == 1f) {
            // Text rows and padding are independently rounded at fractional emulator densities.
            val pixel = 1f / minOf(ui.activity.resources.displayMetrics.density, viewportDensity)
            assertEquals(225f, (cover.bottom - cover.top).value, maxOf(.6f, pixel))
            assertEquals(48f, (row.bottom - row.top).value, .6f)
            assertEquals(70f, (shortcuts.bottom - shortcuts.top).value, .6f)
        }
        ui.onNodeWithTag("home-profile").assertHasClickAction()
        listOf("Spot", "Lokasi", "Open Trip", "Quest").forEach { label ->
            ui.onNode(hasAnyAncestor(hasTestTag("home-shortcuts")) and hasText(label)).assertHasClickAction()
        }
        ui.waitForIdle()
        val file = folder.resolve("$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun coverFollowsViewportOnRegularPhone() = checkCover(400, 1f, "home-cover-400")
    @Test fun coverGrowsWithLargeTextOnNarrowPhone() = checkCover(320, 1.5f, "home-cover-320-large-text")

    @Test fun missingAreaOpensLocationDirectoryWithoutGuessing() {
        val f = TravelerFigmaFixture().apply { deviceArea = null }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(f.runtime, {}, language = "id",
                    mapLocation = { null }, mapLocationStatus = { TravelerMapLocationStatus.PERMISSION_REQUIRED },
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(15_000) { ui.onNodeWithTag("home-device-location").isDisplayed() }
        ui.onNodeWithTag("home-device-location").performClick()
        ui.waitUntil(8_000) { ui.onNodeWithTag("location-browser").isDisplayed() }
        ui.onNodeWithTag("location-detail").assertDoesNotExist()
        ui.waitUntil(12_000) { ui.onNodeWithText("Magelang").isDisplayed() }
        assertEquals(emptyList<String>(), f.locationReadIds.toList())
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("home-shortcuts").assertIsDisplayed()
    }

    @Test fun coverActionsSelectTheCorrespondingMainTab() {
        val f = TravelerFigmaFixture()
        f.deviceArea = DeviceAdministrativeArea("Magelang", "Jawa Tengah", "Indonesia", "ID",
            LocationReference(f.location.id, "Magelang", "magelang", "city"))
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(f.runtime, {}, language = "id",
                    mapLocation = { GeoPoint(-7.4, 110.2) }, mapLocationStatus = { TravelerMapLocationStatus.READY },
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("home-device-location") and hasText("Magelang")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("home-device-location").performClick()
        ui.waitUntil(12_000) { ui.onNodeWithTag("location-detail").isDisplayed() }
        assertEquals(listOf(f.location.id), f.locationReadIds.toList())
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(8_000) { ui.onNodeWithTag("home-shortcuts").isDisplayed() }
        ui.onNodeWithTag("home-content").performScrollToNode(hasText("Lihat peta"))
        ui.onNodeWithText("Lihat peta").performClick()
        ui.onNodeWithTag("navigation-explorer").assertIsSelected()
        ui.onNodeWithTag("navigation-home").performClick()
        ui.onNodeWithTag("home-content").performScrollToIndex(0)
        ui.onNodeWithTag("home-profile").performClick()
        ui.onNodeWithTag("navigation-profile").assertIsSelected()
        ui.onNodeWithTag("navigation-home").performClick()
        ui.onNode(hasAnyAncestor(hasTestTag("home-shortcuts")) and hasText("Open Trip")).performClick()
        ui.onNodeWithTag("navigation-open_trips").assertIsSelected()
        ui.onNodeWithTag("home-search-screen").assertDoesNotExist()
    }
}
