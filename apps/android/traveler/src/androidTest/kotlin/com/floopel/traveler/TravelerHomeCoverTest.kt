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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerHomeCoverTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun checkCover(width: Int, fontScale: Float, name: String) {
        val f = TravelerFigmaFixture()
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                Box(Modifier.width(width.dp)) { TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) }) }
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("home-cover-photo", true).fetchSemanticsNodes().isNotEmpty() }
        val cover = ui.onNodeWithTag("home-cover", true).getUnclippedBoundsInRoot()
        val art = ui.onNodeWithTag("home-cover-photo", true).getUnclippedBoundsInRoot()
        assertEquals(cover, art)
        assertEquals(width.toFloat(), (cover.right - cover.left).value, .6f)
        ui.waitForIdle()
        val file = ui.activity.getExternalFilesDir("audit-fixes")!!.resolve("$name.png")
        file.outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun coverFollowsViewportOnRegularPhone() = checkCover(400, 1f, "home-cover-400")
    @Test fun coverGrowsWithLargeTextOnNarrowPhone() = checkCover(320, 1.5f, "home-cover-320-large-text")
}
