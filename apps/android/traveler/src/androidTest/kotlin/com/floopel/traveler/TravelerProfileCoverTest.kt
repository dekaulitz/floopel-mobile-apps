package com.floopel.traveler

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import com.floopel.traveler.platform.media.AndroidTripBannerCropper
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerProfileCoverTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFigmaFixture()
    private val owner = f.profile.copy(firstName = "Nara", lastName = "Putri", username = "narajalan")
    private val writes = AtomicInteger()
    private val deletes = AtomicInteger()
    private val polls = AtomicInteger()
    private val galleryReads = AtomicInteger()
    private val release = CompletableDeferred<Unit>()
    private val destination by lazy { ui.activity.cacheDir.resolve("profile-cover-instrumented.jpg") }
    private val upload = "00000000-0000-4000-8000-000000000905"
    private var theme = "light"

    private fun selection(): TravelerImage {
        val data = try {
            InstrumentationRegistry.getInstrumentation().context.assets.open("parangtritis-local.jpg").use { it.readBytes() }
        } catch (_: java.io.FileNotFoundException) {
            val bytes = ByteArrayOutputStream()
            Bitmap.createBitmap(900, 700, Bitmap.Config.ARGB_8888).apply {
                eraseColor(android.graphics.Color.BLUE)
                compress(Bitmap.CompressFormat.JPEG, 95, bytes)
                recycle()
            }
            bytes.toByteArray()
        }
        return TravelerImage(data, "image/jpeg")
    }

    private val covers = object : TravelerProfileBannerRepository {
        override suspend fun uploadBanner(image: TravelerImage, generation: Long): CatalogResult<ProfilePhotoUpload> {
            writes.incrementAndGet()
            val bytes = image.bytes()
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertEquals(400f / 164f, bitmap.width.toFloat() / bitmap.height, .02f)
            bitmap.recycle()
            destination.writeBytes(bytes)
            return CatalogResult.Ready(ProfilePhotoUpload(upload, ProfilePhotoStatus.PROCESSING))
        }
        override suspend fun bannerStatus(id: String, generation: Long): CatalogResult<ProfilePhotoUpload> {
            assertEquals(upload, id)
            release.await()
            if (polls.incrementAndGet() == 1) return CatalogResult.NetworkError
            f.profileResult = CatalogResult.Ready(owner.copy(bannerUrl = Uri.fromFile(destination).toString()))
            return CatalogResult.Ready(ProfilePhotoUpload(id, ProfilePhotoStatus.READY))
        }
        override suspend fun removeBanner(generation: Long): CatalogResult<Unit> {
            deletes.incrementAndGet()
            f.profileResult = CatalogResult.Ready(owner)
            return CatalogResult.Ready(Unit)
        }
    }

    private fun launch(dark: Boolean, restricted: Boolean = false) {
        theme = if (dark) "dark" else "light"
        val image = selection()
        f.profileResult = CatalogResult.Ready(owner)
        val r = f.runtime
        val visitor = object : TravelerPublicRepository by r.publicContent {
            override suspend fun profile(username: String): CatalogResult<TravelerPublicProfile> {
                val data = (f.profileResult as CatalogResult.Ready).value
                return CatalogResult.Ready(TravelerPublicProfile(username, if (restricted) null else "Nara Putri",
                    null, null, null, null, null, null, null, bannerUrl = data.bannerUrl, restricted = restricted))
            }
            override suspend fun profileItineraries(username: String, page: Int): CatalogResult<PublicGalleryPage<PublicItinerarySummary>> {
                galleryReads.incrementAndGet()
                return CatalogResult.Ready(PublicGalleryPage(emptyList(), 1, 0, 1))
            }
            override suspend fun progress(username: String): CatalogResult<PublicProfileProgress> {
                galleryReads.incrementAndGet()
                return CatalogResult.Ready(PublicProfileProgress(1, "Explorer", 0))
            }
        }
        val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips,
            r.notifications, r.account, r.legal, r.registration, visitor, r.savedSpots, r.questGroups, r.newOperationKey,
            r.startup, comments = r.comments, settings = r.settings, profileBanners = covers)
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                val config = Configuration(LocalConfiguration.current)
                if (dark) config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                CompositionLocalProvider(LocalConfiguration provides config) {
                    TravelerApp(runtime, {}, photoPicker = { image }, bannerCropper = AndroidTripBannerCropper,
                        backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        tap("navigation-profile")
        wait("profile-cover-action")
    }

    private fun wait(tag: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(tag: String) {
        wait(tag)
        ui.onNodeWithTag(tag).assertIsEnabled().performClick()
    }
    private fun capture(name: String, dialog: Boolean = true) {
        ui.waitForIdle()
        val dir = requireNotNull(ui.activity.getExternalFilesDir("passport-audit"))
        val root = if (dialog) ui.onNodeWithTag("profile-cover-editor") else ui.onRoot()
        val bitmap = root.captureToImage().asAndroidBitmap()
        dir.resolve("banner-$theme-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun uploadRetryAndRemove() = checkFlow(false)
    @Test fun uploadRetryAndRemoveDark() = checkFlow(true)

    private fun checkFlow(dark: Boolean) {
        launch(dark)
        capture("owner", false)
        tap("profile-cover-action")
        capture("menu")
        tap("cover-primary")
        ui.onNodeWithText("FOTO TERPILIH").assertIsDisplayed()
        capture("selected")
        tap("cover-primary")
        wait("profile-crop-ready")
        tap("cover-plus")
        tap("cover-reset")
        ui.onNodeWithText("100%").assertIsDisplayed()
        repeat(5) { tap("cover-plus") }
        ui.onNodeWithText("150%").assertIsDisplayed()
        ui.onNodeWithTag("profile-crop-ready").performTouchInput { swipeLeft() }
        capture("adjust")
        tap("cover-primary")
        wait("public-profile-cover-image")
        capture("preview")
        tap("cover-secondary")
        wait("profile-crop-ready")
        ui.onNodeWithText("150%").assertIsDisplayed()
        tap("cover-primary")
        wait("public-profile-cover-image")
        assertEquals(0, writes.get())
        tap("cover-primary")
        wait("cover-progress")
        capture("saving")
        release.complete(Unit)
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Sampul belum tersimpan").fetchSemanticsNodes().isNotEmpty() }
        capture("failed")
        tap("cover-primary")
        wait("owner-profile-cover-image")
        assertEquals(1, writes.get())
        capture("saved", false)
        tap("profile-public-action")
        wait("public-profile-cover-image")
        wait("public-profile-level")
        ui.onNodeWithTag("profile-cover-action").assertDoesNotExist()
        capture("visitor", false)
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        wait("profile-cover-action")
        tap("profile-cover-action")
        wait("public-profile-cover-image")
        capture("current")
        tap("cover-secondary")
        wait("public-profile-cover-doodle")
        capture("remove")
        tap("cover-secondary")
        assertEquals(0, deletes.get())
        tap("cover-secondary")
        tap("cover-primary")
        wait("owner-profile-cover-doodle")
        capture("restored", false)
        assertEquals(1, deletes.get())
        assertEquals(0, f.profileWrites.get())
        assertEquals(CatalogResult.Ready(owner), f.profileResult)
    }

    @Test fun restrictedReaderDoesNotLoadPublicContentOrFollowerActions() {
        launch(false, restricted = true)
        tap("profile-public-action")
        wait("public-profile-restricted")
        ui.onNodeWithText("@narajalan").assertIsDisplayed()
        listOf("public-profile-badges", "profile-tab-itineraries", "profile-tab-spots", "public-profile-level",
            "profile-cover-action").forEach { ui.onNodeWithTag(it).assertDoesNotExist() }
        assertEquals(0, galleryReads.get())
        capture("restricted", false)
    }
}
