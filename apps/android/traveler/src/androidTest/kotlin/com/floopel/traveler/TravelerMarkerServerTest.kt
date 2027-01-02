package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.ExplorerSpotMarker
import com.floopel.feature.traveler.TravelerMapPin
import com.floopel.feature.traveler.TravelerMapCamera
import com.floopel.feature.traveler.TravelerMapRequest
import com.floopel.feature.traveler.androidTravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.traveler.platform.maps.SpotLabel
import com.floopel.traveler.platform.maps.SpotTarget
import com.floopel.traveler.platform.maps.spotAt
import com.floopel.traveler.platform.maps.pinBitmap
import com.floopel.traveler.platform.maps.cameraTopInset
import com.floopel.traveler.platform.maps.labelBounds
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

internal val testSpotLabel by lazy {
    val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
    SpotLabel(android.graphics.Typeface.createFromAsset(assets,
        "composeResources/com.floopel.core.designsystem.resources/font/inter_semibold.ttf"), 30f)
}

@RunWith(AndroidJUnit4::class)
class TravelerMarkerServerTest {
    private fun render(pin: TravelerMapPin) =
        pinBitmap(pin, true, 2f, 0xFF3730A3.toInt(), 0xFF202333.toInt(), Color.WHITE, Color.WHITE, testSpotLabel)

    @Test fun visibleMuseumPinWinsOverNearbySelectedPalace() {
        // SM-A276B, 450 dpi. Coordinates relative to MapView, without the 104 px status bar.
        val scale = 450f / 160f
        val visible = listOf(
            SpotTarget("palace", 540f / scale, 1032f / scale, 170f, true),
            SpotTarget("museum", 536f / scale, 759f / scale, 184f, false),
        )
        fun hit(x: Int, y: Int) = visible.spotAt(x / scale, y / scale)
        assertEquals("museum", hit(535, 1055 - 104))
        assertEquals("museum", hit(536, 823))
        assertEquals("museum", hit(596, 959)) // 48 dp target beyond the drawn icon
        assertEquals("palace", hit(540, 1045))
        assertEquals("palace", hit(540, 1240))
        assertNull(hit(346, 1008)) // empty background below the label
        assertNull(emptyList<SpotTarget>().spotAt(0f, 0f))
    }

    @Test fun repeatedSearchKeepsSelectedSpotVisibleWhenCompactSheetReturnsToHalf() {
        val pin = TravelerMapPin("gallery", "Galeri Nasional Indonesia", GeoPoint(-6.1783, 106.8327),
            selected = true, spotMarker = ExplorerSpotMarker("culture"))
        val bounds = pin.labelBounds(146f)
        // 384 dp Samsung. The prior camera position survives the compact-to-half animation.
        val initialTip = 344f
        assertEquals(0f, bounds.verticalCorrection(initialTip, 78f, 471f), 0f)
        for (header in listOf(78f, 126f)) {
            val tip = initialTip - bounds.verticalCorrection(initialTip, header, 279f)
            assertTrue(tip - bounds.anchor >= header)
            assertTrue(tip + bounds.height - bounds.anchor <= 279f)
            assertEquals(0f, bounds.verticalCorrection(tip, header, 279f), 0f)
            assertEquals(0f, bounds.verticalCorrection(tip, header, 471f), 0f)
        }
        // A full sheet cannot fit a marker. Do not move the map behind it.
        assertEquals(0f, bounds.verticalCorrection(initialTip, 126f, 0f), 0f)
    }

    @Test fun initialSearchKeepsTheWholeSelectedMarkerAboveTheHalfSheet() {
        val spot = TravelerMapPin("fort", "Museum Benteng Vredeburg", GeoPoint(-7.8004, 110.3664),
            selected = true, spotMarker = ExplorerSpotMarker("museum"))
        val camera = TravelerMapCamera("search", listOf(spot.point), 16f)
        val bounds = spot.labelBounds(146f)
        for (header in listOf(78f, 126f)) {
            val request = TravelerMapRequest(camera, emptyList(), labels = true, topPaddingDp = header)
            val sheetTop = 279f // Samsung 384 dp, half sheet, excluding the 12 dp gap.
            val tip = (request.cameraTopInset() + sheetTop) / 2
            assertTrue(tip - bounds.anchor >= header)
            assertTrue(tip + bounds.height - bounds.anchor <= sheetTop)
            assertEquals(request.cameraTopInset(), request.copy(pins = listOf(spot)).cameraTopInset(), 0f)
        }
        assertEquals(0f, TravelerMapRequest(camera, listOf(spot), labels = true).cameraTopInset(), 0f)
    }

    @Test fun serverStyleOverridesSlugAndInvalidFieldsFallBackIndependently() {
        val spot = TravelerMapPin("id", "Spot", GeoPoint(-7.8, 110.36))
        fun pin(slug: String?, key: String? = null, color: String? = null) =
            spot.copy(spotMarker = ExplorerSpotMarker(slug,
                if (key == null && color == null) null else SpotMarkerStyle(key, color)))
        val old = pin("heritage")
        val updated = pin("heritage", "museum", "#A95416")
        assertNotEquals(old, updated)
        assertFalse(render(old).sameAs(render(updated)))
        assertTrue(render(updated).sameAs(render(pin("museum", color = "#A95416"))))
        assertFalse(render(updated).sameAs(render(pin("museum"))))
        assertTrue(render(old).sameAs(render(pin("heritage", "unknown", "not-rgb"))))
        assertTrue(render(pin("museum")).sameAs(render(pin("heritage", "museum", "#0FFFFF00"))))
        assertTrue(render(pin(null)).sameAs(render(pin(null, "museum", "#123456"))))
        assertTrue(render(pin(null)).sameAs(render(pin("future", "unknown", "#123456"))))
    }

    // Public read-only QA over adb reverse. No activity, location, credentials or persistent stores.
    @Test fun localAppsDefaultsReachTheNativeRenderer() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("qaMarkers") == "true")
        check(BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".qamarkers.dev"))
        val startup = object : TravelerStartupRepository {
            override suspend fun read() = TravelerIntroProgress(completed = true)
            override suspend fun saveStep(step: Int) = Unit
            override suspend fun complete() = Unit
        }
        val app = androidTravelerRuntime("http://127.0.0.1:18062", BuildConfig.VERSION_NAME, EmptyStore,
            EmptyStore, EmptyStore, EmptyStore, EmptyStore, { UUID.randomUUID().toString() },
            mediaStore = EmptyStore, creationRouteStore = EmptyStore, startup = startup)
        try {
            val (categories, markers) = runBlocking {
                withTimeout(30_000) {
                    val categories = app.catalog.spotCategories("id")
                    val page = app.catalog.mapMarkers("110.44,-7.82,110.50,-7.74")
                    check(categories is CatalogResult.Ready) { "Categories unavailable" }
                    check(page is CatalogResult.Ready) { "Viewport unavailable" }
                    assertFalse(page.value.truncated)
                    categories.value.associateBy { it.slug } to page.value.markers
                }
            }
            assertEquals(20, categories.size)
            assertEquals(21, markers.size)
            assertEquals(categories.keys, markers.mapNotNull { it.categorySlug }.toSet())
            assertNull(markers.single { it.categorySlug == null }.markerStyle)
            val rows = markers.sortedWith(compareByDescending<CatalogEntry> { it.geo?.latitude }
                .thenBy { it.geo?.longitude })
            for (selected in listOf(false, true)) {
                val sheet = Bitmap.createBitmap(1600, 6 * 224, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(sheet)
                canvas.drawColor(0xFFEEF0EA.toInt())
                val glyphs = mutableListOf<Bitmap>()
                rows.forEachIndexed { index, entry ->
                    val slug = entry.categorySlug
                    if (slug != null) {
                        assertEquals(slug, entry.markerStyle?.iconKey)
                        assertNotNull(entry.markerStyle?.color)
                        assertEquals(categories.getValue(slug).markerStyle, entry.markerStyle)
                    }
                    val pin = TravelerMapPin(entry.id, entry.title, requireNotNull(entry.geo), selected = selected,
                        spotMarker = ExplorerSpotMarker(slug, entry.markerStyle))
                    val image = render(pin)
                    assertEquals(if (selected) 218 else 202, image.height)
                    assertTrue(image.sameAs(render(pin.copy(spotMarker = ExplorerSpotMarker(slug)))))
                    val fill = entry.markerStyle?.color ?: "#586568"
                    assertEquals(Color.parseColor(fill), image.getPixel(image.width / 2, image.height - if (selected) 13 else 10))
                    // Identical title and tint isolate the glyph from the varying label and palette.
                    val glyph = render(pin.copy(title = "Spot",
                        spotMarker = ExplorerSpotMarker(slug, SpotMarkerStyle(slug, "#586568"))))
                    assertFalse("Duplicate glyph for $slug", glyphs.any { it.sameAs(glyph) })
                    glyphs += glyph
                    val center = if (index == 20) 800f else (index % 4) * 400f + 200f
                    canvas.drawBitmap(image, center - image.width / 2, (index / 4 + 1) * 224f - image.height - 14f, null)
                }
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val name = if (selected) "selected" else "normal"
                val file = requireNotNull(context.getExternalFilesDir("audit")).resolve("markers-$name.png")
                file.outputStream().use { check(sheet.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
        } finally { app.close() }
    }

    private object EmptyStore : RefreshCredentialStore, ItineraryRecoveryStore, TripRecoveryStore {
        override fun read(): String? = null
        override fun write(record: String) = error("Public marker reads must not persist credentials")
        override fun clear() = Unit
    }
}
