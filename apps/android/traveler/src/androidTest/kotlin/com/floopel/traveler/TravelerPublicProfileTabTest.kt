package com.floopel.traveler

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.links.TravelerIncomingLink
import com.floopel.feature.traveler.links.TravelerPublicLink
import com.floopel.feature.traveler.links.TravelerPublicTarget
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerPublicRepository
import com.floopel.feature.traveler.domain.repository.TravelerSavedSpotRepository
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class TravelerPublicProfileTabTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fixture = TravelerFigmaFixture().apply {
        saved = false
        preferences = preferences.copy(showSavedSpots = false)
    }
    private val profileReads = AtomicInteger()
    private val publicReads = AtomicInteger()
    private val progressReads = AtomicInteger()
    private var ownerSavedReads = 0

    @Volatile private var beforeSpots: suspend (Int) -> Unit = {}
    @Volatile private var restricted = false
    @Volatile private var denySpots = false
    private var plans = 1
    private var publishedCover: String? = null
    private var spots = 1
    private var showSavedSpots: Boolean? = true
    private var savedRepository = fixture.runtime.savedSpots
    private val incoming = androidx.compose.runtime.mutableStateOf<TravelerIncomingLink?>(null)

    /** Optional reference media is accessible to instrumentation only. No fixture ships with the app. */
    private fun profileRuntime(images: Boolean, journal: Boolean): TravelerRuntime {
        val r = fixture.runtime
        val dir = requireNotNull(ui.activity.getExternalFilesDir("profile-audit"))
        fun uri(file: String) = if (images) Uri.fromFile(dir.resolve(file).also { require(it.isFile) }).toString() else null
        val photos = listOf("Taman Sari", "Benteng Vredeburg", "Jalan Malioboro", "Candi Prambanan", "Pantai Parangtritis", "Candi Borobudur")
        val routes = listOf("Senja di Parangtritis", "Malioboro selepas hujan", "Pagi di Prambanan", "Dari Borobudur ke kota")
        val locations = listOf("Kota Yogyakarta", "Kota Yogyakarta", "Kota Yogyakarta", "Sleman", "Bantul", "Magelang")
        fun area(index: Int) = listOf(LocationReference("id-$index", locations[index], "area-$index", "city"))
        fun <T> gallery(page: Int, count: Int, item: (Int) -> T): CatalogResult<PublicGalleryPage<T>> {
            val range = (page - 1) * 20 until minOf(page * 20, count)
            return CatalogResult.Ready(PublicGalleryPage(range.map(item), page, count, (count + 19) / 20))
        }
        if (journal) fixture.profileResult = CatalogResult.Ready(fixture.profile.copy(firstName = "Nara", lastName = "Putri", username = "narajalan"))
        val published = object : TravelerPublicRepository by r.publicContent {
            override suspend fun progress(username: String) = if (journal) CatalogResult.Ready(PublicProfileProgress(1, "Explorer", 0))
                else r.publicContent.progress(username)
            override suspend fun profile(username: String): CatalogResult<TravelerPublicProfile> {
                if (restricted) return CatalogResult.HttpError(404)
                return when (val result = r.publicContent.profile(username)) {
                    is CatalogResult.Ready -> CatalogResult.Ready(result.value.copy(
                        displayName = if (journal) "Nara Putri" else result.value.displayName, avatarUrl = uri("avatar.svg"),
                        bannerUrl = publishedCover ?: uri(if (journal) "spot-0.png" else "cover.jpg"),
                        bio = if (journal) "Aku suka memotret bangunan tua dan mencatat rute sehari di sekitar Jogja." else null,
                        itineraries = plans, spots = spots, savedSpotsVisible = showSavedSpots))
                    else -> result
                }
            }
            override suspend fun profileItineraries(username: String, page: Int): CatalogResult<PublicGalleryPage<PublicItinerarySummary>> {
                fixture.reads += "plans:$page"
                return gallery(page, plans) { i ->
                    val index = listOf(4, 2, 3, 5)[i % 4]
                    fixture.base.publicPlan.copy(id = "plan-$i", ownerUsername = username, stopCount = i % 3 + 2,
                        title = if (journal) routes[i % 4] else fixture.base.publicPlan.title,
                        locations = area(index), coverUrl = uri(if (journal) "spot-$index.png" else "cover.jpg"))
                }
            }
            override suspend fun profileSpots(username: String, page: Int): CatalogResult<PublicGalleryPage<CatalogEntry>> {
                fixture.reads += "spots:$page"
                beforeSpots(page)
                if (denySpots) return CatalogResult.HttpError(404)
                return gallery(page, spots) { i ->
                    val index = i % 6
                    fixture.spot.copy(id = if (i == spots - 1) fixture.spot.id else "spot-$i",
                        title = if (journal) photos[index] else "Spot $i", locations = area(index), coverUrl = uri("spot-$index.png"))
                }
            }
        }
        return TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications, r.account,
            r.legal, r.registration, published, savedRepository, r.questGroups, r.newOperationKey, r.startup,
            comments = r.comments, settings = r.settings)
    }

    private fun launch(dark: Boolean = false, images: Boolean = false, width: Int = 800, journal: Boolean = images,
        personalOnly: Boolean = false, visitor: Boolean = false) {
        val runtime = profileRuntime(images, journal)
        fixture.beforeProfile = { profileReads.incrementAndGet() }
        fixture.beforePublicProfile = { publicReads.incrementAndGet() }
        fixture.beforePublicProgress = { progressReads.incrementAndGet() }
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                val config = Configuration(LocalConfiguration.current)
                if (dark) config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                CompositionLocalProvider(LocalConfiguration provides config) {
                    Box(Modifier.widthIn(max = width.dp)) {
                        TravelerApp(runtime, {}, publicWebOrigin = "https://example.com", incomingLink = incoming.value, onLinkConsumed = { incoming.value = null },
                            backHandler = { enabled, back -> BackHandler(enabled, back) })
                    }
                }
            }
        }
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("navigation-profile").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("navigation-profile").performClick()
        waitTag("profile-public-action")
        if (personalOnly) return
        if (visitor) {
            // The personal profile reads its own saved count before opening the visitor's public link.
            ui.waitUntil(8_000) { fixture.reads.contains("saved-spots:1") }
            ownerSavedReads = fixture.reads.count { it.startsWith("saved-spots:") }
            ui.runOnUiThread { incoming.value = TravelerIncomingLink(1, TravelerPublicLink("id", TravelerPublicTarget.Profile("arif_simulasi"))) }
        } else ui.onNodeWithText("Profil publik").performScrollTo().performClick()
        waitTag(if (restricted) "public-profile-restricted" else "profile-tab-itineraries")
        ui.onNodeWithContentDescription("Bagikan profil").assertDoesNotExist()
        if (plans > 0 && !restricted) waitTag("profile-itinerary-plan-0")
    }
    private fun waitTag(tag: String) {
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun readCounts() = listOf(profileReads.get(), publicReads.get(), progressReads.get())
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("passport-audit"))
        directory.mkdirs()
        val bitmap = ui.onRoot().captureToImage().asAndroidBitmap()
        directory.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun personalProfileLinksAt320Light() = personalProfileLinks(320, false)
    @Test fun personalProfileLinksAt320Dark() = personalProfileLinks(320, true)
    @Test fun personalProfileLinksAt400Light() = personalProfileLinks(400, false)
    @Test fun personalProfileLinksAt400Dark() = personalProfileLinks(400, true)

    private fun personalProfileLinks(width: Int, dark: Boolean) {
        launch(dark = dark, width = width, journal = true, personalOnly = true)
        val last = ui.onNodeWithTag("profile-quest-groups")
        ui.onNodeWithTag("personal-profile-content").performTouchInput { swipeUp() }
        last.performScrollTo().assertIsDisplayed()
        for (title in listOf("Pengaturan", "Keamanan", "Minat perjalanan"))
            ui.onNodeWithText(title).assertDoesNotExist()
        capture("profile-bottom-$width-" + if (dark) "dark" else "light")
        fun back() = ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("profile-invitations").performScrollTo().performClick()
        ui.onNodeWithText("Undangan").assertIsDisplayed()
        ui.onNodeWithTag("profile-invitations").assertDoesNotExist()
        back()
        last.performScrollTo().performClick()
        ui.onNodeWithText("Kelompok Quest").assertIsDisplayed()
        ui.onNodeWithTag("profile-quest-groups").assertDoesNotExist()
        back()
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Keamanan dan Google").performScrollTo().performClick()
        ui.onNodeWithText("Keamanan").assertIsDisplayed()
        back()
        ui.onNodeWithText("Minat perjalanan").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Simpan minat").fetchSemanticsNodes().isNotEmpty() }
        back()
        ui.onNodeWithText("Pengaturan").assertIsDisplayed()
        back()
        waitTag("profile-heading")
        assertEquals(0, fixture.profileWrites.get())
    }

    @Test fun publicLevelAppearsBelowTheHandleWithoutPassportXp() = checkPublicIdentity(dark = false)

    @Test fun darkPublicIdentityUsesTheSameGeometry() = checkPublicIdentity(dark = true)

    private fun checkPublicIdentity(dark: Boolean) {
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        launch(dark, images)
        if (images) ui.waitUntil(5_000) { ui.onAllNodesWithTag("public-profile-cover-image").fetchSemanticsNodes().isNotEmpty() }
        else ui.onNodeWithTag("public-profile-cover-image").assertDoesNotExist()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("public-profile-level").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(if (images) "Level 1 · Explorer" else "Level 8 · Penjelajah").assertIsDisplayed()
        ui.onNodeWithText(" XP", substring = true).assertDoesNotExist()
        val density = ui.activity.resources.displayMetrics.density
        val avatar = ui.onNodeWithTag("public-profile-avatar").fetchSemanticsNode().boundsInRoot
        val handle = ui.onNodeWithText(if (images) "@narajalan" else "@${fixture.profile.username}").fetchSemanticsNode().boundsInRoot
        val chip = ui.onNodeWithTag("public-profile-level").fetchSemanticsNode().boundsInRoot
        val cover = ui.onNodeWithTag("public-profile-cover").fetchSemanticsNode().boundsInRoot
        val name = ui.onNodeWithTag("public-profile-name").fetchSemanticsNode().boundsInRoot
        val compact = cover.width / density <= 365f
        assertEquals((if (compact) 146f else 164f) * density, cover.height, 1f)
        assertEquals(20f * density, avatar.left - cover.left, 1f)
        assertEquals((if (compact) 84f else 96f) * density, avatar.width, 1f)
        assertEquals((if (compact) 27f else 34f) * density, cover.bottom - avatar.top, 1f)
        assertEquals((if (compact) 10f else 14f) * density, name.left - avatar.right, 1f)
        assertEquals(12f * density, name.top - cover.bottom, 1f)
        if (ui.activity.resources.configuration.fontScale == 1f && !compact)
            assertEquals(24f * density, name.height, 2f)
        if (images && ui.activity.resources.configuration.fontScale == 1f) {
            assertEquals(39f * density, handle.top - cover.bottom, 2f)
            assertEquals(64f * density, chip.top - cover.bottom, 2f)
        }
        assertEquals(name.left, handle.left, 1f)
        assertTrue(chip.right <= cover.right - 20f * density + 1f)
        assertTrue(chip.left > avatar.right)
        assertEquals(handle.left, chip.left, 1f)
        assertEquals(6f * density, chip.top - handle.bottom, 1f)
        assertEquals(24f * density, chip.height, 2f)
        assertTrue(chip.bottom < ui.onNodeWithTag("profile-tab-itineraries").fetchSemanticsNode().boundsInRoot.top)
        capture(if (dark) "public-profile-level-dark" else "public-profile-level")
        ui.onNodeWithTag("public-profile-badges").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("public-badge-gallery").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun galleryAt400Light() = verifyGallery(400, false)
    @Test fun galleryAt320Light() = verifyGallery(320, false)
    @Test fun galleryAt400Dark() = verifyGallery(400, true)
    @Test fun galleryAt320Dark() = verifyGallery(320, true)

    @Test fun brokenPublishedCoverUsesTheLocalDoodle() {
        publishedCover = Uri.fromFile(ui.activity.cacheDir.resolve("missing-cover.png")).toString()
        launch(dark = true, width = 320, journal = true, visitor = true)
        waitTag("public-profile-cover-doodle")
        ui.onNodeWithTag("public-profile-cover-doodle").assertIsDisplayed()
        ui.onNodeWithTag("public-profile-cover-image").assertDoesNotExist()
        capture("profile-broken-cover")
    }

    @Test fun availablePublishedPhotoReplacesTheDoodle() {
        val file = ui.activity.cacheDir.resolve("profile-cover-test.png")
        try {
            val photo = android.graphics.Bitmap.createBitmap(20, 8, android.graphics.Bitmap.Config.ARGB_8888)
            photo.eraseColor(android.graphics.Color.BLUE)
            file.outputStream().use { photo.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            publishedCover = Uri.fromFile(file).toString()
            launch(visitor = true)
            waitTag("public-profile-cover-image")
            ui.onNodeWithTag("public-profile-cover-image").assertIsDisplayed()
            ui.onNodeWithTag("public-profile-cover-doodle").assertDoesNotExist()
        } finally {
            file.delete()
        }
    }

    private fun verifyGallery(width: Int, dark: Boolean) {
        plans = 4
        spots = 6
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        launch(dark, images, width, journal = true, visitor = true)
        val density = ui.activity.resources.displayMetrics.density
        val itinerary = ui.onNodeWithTag("profile-tab-itineraries").assertIsSelected().fetchSemanticsNode().boundsInRoot
        val spot = ui.onNodeWithTag("profile-tab-spots").fetchSemanticsNode().boundsInRoot
        assertEquals(50f * density, itinerary.height, 1.5f)
        assertEquals((width - 40) * density / 2, spot.width, 1.5f)
        assertEquals(spot.width, itinerary.width, 1.5f)
        ui.onNodeWithTag("profile-tab-itineraries").assert(hasText("4"))
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("6"))
        val first = ui.onNodeWithTag("profile-itinerary-plan-0").fetchSemanticsNode().boundsInRoot
        val second = ui.onNodeWithTag("profile-itinerary-plan-1").fetchSemanticsNode().boundsInRoot
        assertEquals(20f * density, first.left, 1.5f)
        assertEquals((if (width == 400) 12f else 9f) * density, second.left - first.right, 1.5f)
        assertEquals((if (width == 400) 198f else 186f) * density, first.height, 1.5f)
        assertEquals(12f * density, first.top - itinerary.bottom, 1.5f)
        val suffix = "$width-" + if (dark) "dark" else "light"
        val banner = if (images) "public-profile-cover-image" else "public-profile-cover-doodle"
        waitTag(banner)
        assertEquals(ui.onNodeWithTag("public-profile-cover").fetchSemanticsNode().boundsInRoot,
            ui.onNodeWithTag(banner).assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        ui.waitForIdle()
        capture("profile-itinerary-$suffix")
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("profile-spot-spot-0")
        ui.onNodeWithTag("profile-tab-spots").assertIsSelected()
        assertEquals(first, ui.onNodeWithTag("profile-spot-spot-0").fetchSemanticsNode().boundsInRoot)
        capture("profile-spot-$suffix")
    }

    @Test fun switchingDuringLoadingAndRetryPreservesHeaderAndScroll() {
        launch(visitor = true)
        val counts = readCounts()
        val density = ui.activity.resources.displayMetrics.density
        ui.onNodeWithTag("public-profile-content").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 70f * density) }
        val before = ui.onNodeWithTag("profile-tab-spots").fetchSemanticsNode().boundsInRoot
        val gate = CompletableDeferred<Unit>()
        beforeSpots = { gate.await(); error("Synthetic offline response") }
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("loading-rows")
        assertEquals(before, ui.onNodeWithTag("profile-tab-spots").fetchSemanticsNode().boundsInRoot)
        ui.onNodeWithTag("profile-tab-itineraries").performClick()
        gate.complete(Unit)
        ui.onNodeWithTag("profile-itinerary-plan-0").assertIsDisplayed()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        beforeSpots = {}
        ui.onNodeWithText("Coba lagi").performClick()
        waitTag("profile-spot-${fixture.spot.id}")
        assertEquals(before, ui.onNodeWithTag("profile-tab-spots").fetchSemanticsNode().boundsInRoot)
        assertEquals(counts, readCounts())
        assertEquals(0, fixture.savedWrites.get())
    }

    @Test fun emptyPublicTabsKeepPrivateSavesSeparate() {
        plans = 0
        spots = 0
        launch()
        ui.onNodeWithText("Belum ada itinerary publik.").assertIsDisplayed()
        ui.onNodeWithTag("public-profile-cover-doodle").assertIsDisplayed()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Belum ada tempat tersimpan").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("0"))
        waitTag("profile-open-saved-spots")
        ui.onNodeWithTag("profile-private-saves").assertDoesNotExist()
        assertTrue(fixture.reads.none { it == "private-plans" })
        capture("profile-empty")
    }

    @Test fun ownerSeesAllSavedRowsEvenWhenThePublicSpotGalleryIsOffline() {
        plans = 0
        spots = 0
        beforeSpots = { error("Public gallery offline") }
        val saved = listOf("Prambanan", "Taman Sari", "Malioboro").mapIndexed { i, name ->
            fixture.spot.copy(id = "save-$i", title = name)
        }
        savedRepository = object : TravelerSavedSpotRepository by fixture.runtime.savedSpots {
            override suspend fun savedSpots(page: Int) = CatalogResult.Ready(SavedSpotPage(saved, 1, 1))
        }
        launch()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("private-saved-save-0")
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("3"))
        ui.onNodeWithTag("public-profile-content").performScrollToNode(hasTestTag("private-saved-save-2"))
        ui.onNodeWithText("Malioboro").assertIsDisplayed()
        capture("saved-owner-third")
        assertEquals(0, fixture.savedWrites.get())
    }

    @Test fun savedReadFailureIsNotAnEmptyGalleryAndCanRetryIndependently() {
        plans = 0
        spots = 0
        val calls = AtomicInteger()
        savedRepository = object : TravelerSavedSpotRepository by fixture.runtime.savedSpots {
            override suspend fun savedSpots(page: Int): CatalogResult<SavedSpotPage> =
                if (calls.incrementAndGet() == 1) CatalogResult.NetworkError
                else CatalogResult.Ready(SavedSpotPage(listOf(fixture.spot), 1, 1))
        }
        launch()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Coba lagi").performClick()
        waitTag("private-saved-${fixture.spot.id}")
        assertEquals(2, calls.get())
        assertEquals(0, fixture.reads.count { it == "spots:1" })
        assertEquals(0, fixture.savedWrites.get())
    }

    @Test fun savedSpotsOpenPrivatelyAndNeverChangeThePublishedCount() {
        plans = 0
        spots = 0
        fixture.saved = true
        launch()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("profile-tab-spots") and hasText("1")).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("profile-open-saved-spots")
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("1"))
        ui.onNodeWithTag("private-saved-${fixture.spot.id}").assertIsDisplayed()
        ui.onNodeWithTag("profile-spot-${fixture.spot.id}").assertDoesNotExist()
        ui.onNodeWithText("Belum ada tempat tersimpan").assertDoesNotExist()
        capture("saved-owner-preview")
        ui.onNodeWithTag("profile-open-saved-spots").performScrollTo().performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText(fixture.spot.title).fetchSemanticsNodes().isNotEmpty() }
        capture("saved-private")
        ui.onNodeWithText(fixture.spot.title).performClick()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("spot-save") and isOn() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("spot-save").performClick()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("spot-save") and isOff() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.waitUntil(8_000) {
            ui.onAllNodesWithText("Temukan tempat lain").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText(fixture.spot.title).fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("Koleksi saya").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("profile-open-saved-spots")
        ui.onNodeWithTag("profile-private-saves").assertDoesNotExist()
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("0")).assertIsSelected()
        assertEquals(1, fixture.savedWrites.get())
        assertTrue(fixture.reads.count { it == "saved-spots:1" } >= 2)
    }

    @Test fun savingFromThePublicGalleryUpdatesTheOwnerPreviewButNotThePublicCount() {
        fixture.saved = false
        launch(visitor = true)
        ui.onNodeWithTag("profile-tab-spots").performClick()
        val card = "profile-spot-${fixture.spot.id}"
        waitTag(card)
        ui.onNodeWithTag(card).performClick()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("spot-save") and isOff() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("spot-save").performClick()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("spot-save") and isOn() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag(card)
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("1"))
        ui.onNodeWithTag("private-saved-${fixture.spot.id}").assertDoesNotExist()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("profile-public-action")
        ui.onNodeWithTag("profile-public-action").performClick()
        waitTag("profile-tab-spots")
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("private-saved-${fixture.spot.id}")
        ui.onNodeWithTag("profile-tab-spots").assert(hasText("1"))
        assertEquals(1, fixture.savedWrites.get())
        assertTrue(fixture.reads.any { it == "saved-spots:1" })
    }

    @Test fun visitingAnotherProfileHidesTheOwnerShortcutEvenWithLocalAccountLoaded() {
        plans = 0
        spots = 0
        showSavedSpots = false
        fixture.saved = true
        launch()
        ui.waitUntil(8_000) { ui.onAllNodes(hasTestTag("profile-tab-spots") and hasText("1")).fetchSemanticsNodes().isNotEmpty() }
        val ownReads = fixture.reads.count { it.startsWith("saved-spots:") }
        ui.runOnUiThread { incoming.value = TravelerIncomingLink(1, TravelerPublicLink("id", TravelerPublicTarget.Profile("arif_simulasi"))) }
        ui.waitUntil(8_000) { ui.onAllNodesWithText("@arif_simulasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Bagikan profil").assertDoesNotExist()
        ui.onNodeWithTag("public-profile-badges").assertIsDisplayed()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Spot tersimpan bersifat pribadi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-open-saved-spots").assertDoesNotExist()
        ui.onNodeWithTag("profile-tab-spots").assert(!hasText("0"))
        ui.onNodeWithTag("private-saved-${fixture.spot.id}").assertDoesNotExist()
        assertEquals(ownReads, fixture.reads.count { it.startsWith("saved-spots:") })
        assertTrue(fixture.reads.none { it.startsWith("spots:") })
        capture("public-spots-visitor")
    }

    @Test fun visibleEmptyGalleryHasAZeroCountAndUsesOnlyPublicReads() {
        spots = 0
        showSavedSpots = true
        launch(visitor = true)
        ui.onNodeWithTag("profile-tab-spots").performClick().assert(hasText("0"))
        ui.waitUntil(8_000) { fixture.reads.contains("spots:1") }
        ui.onNodeWithText("Spot tersimpan bersifat pribadi").assertDoesNotExist()
        assertEquals(ownerSavedReads, fixture.reads.count { it.startsWith("saved-spots:") })
    }

    @Test fun legacyPublishedCountDoesNotExposeAnOptInGallery() {
        showSavedSpots = null
        spots = 9
        launch(visitor = true)
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.onNodeWithTag("profile-tab-spots").assert(!hasText("9"))
        ui.onNodeWithText("Spot tersimpan bersifat pribadi").assertIsDisplayed()
        assertTrue(fixture.reads.none { it.startsWith("spots:") })
        assertEquals(ownerSavedReads, fixture.reads.count { it.startsWith("saved-spots:") })
    }

    @Test fun savedSpotVisibilityIsOffByDefaultAndOnlyChangedWhenSaved() {
        launch(personalOnly = true)
        ui.onNodeWithContentDescription("Pengaturan").performClick()
        ui.onNodeWithText("Privasi dan kontak darurat").performScrollTo().performClick()
        val label = "Tampilkan Spot tersimpan di profil publik"
        ui.waitUntil(8_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        val toggle = ui.onNodeWithText(label)
        toggle.assertIsOff()
        capture("profile-privacy-off")
        toggle.performClick().assertIsOn()
        assertEquals(0, fixture.preferencesWrites.get())
        capture("profile-privacy-draft")
        ui.onNodeWithText("Simpan pengaturan").performScrollTo().performClick()
        ui.waitUntil(8_000) { fixture.preferencesWrites.get() == 1 }
        assertEquals(true, fixture.savedPreferenceInput?.showSavedSpots)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("privacy-review").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("privacy-review").assertTextEquals("Periksa privasi").performClick()
        ui.onNodeWithText(label).performScrollTo().assertIsOn().performClick()
        ui.onNodeWithText("Simpan pengaturan").performScrollTo().performClick()
        ui.waitUntil(8_000) { fixture.preferencesWrites.get() == 2 }
        assertEquals(false, fixture.savedPreferenceInput?.showSavedSpots)
        ui.waitUntil(8_000) { ui.onAllNodesWithTag("privacy-review").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("privacy-review").assertTextEquals("Periksa privasi").performClick()
        ui.onNodeWithText(label).performScrollTo().assertIsOff()
    }

    @Test fun ownerGridIsReadyBeforeRefreshAndKeepsTheSameCountAfterRefresh() {
        plans = 4
        spots = 9 // A different public count must never drive this owner's saved gallery.
        val images = InstrumentationRegistry.getArguments().getString("profileImages") == "true"
        val names = listOf("Candi Prambanan", "Pantai Parangtritis", "Candi Borobudur")
        val areas = listOf("Kabupaten Sleman", "Kabupaten Bantul", "Kabupaten Magelang")
        val cards = names.mapIndexed { i, name ->
            val cover = if (images) Uri.fromFile(requireNotNull(ui.activity.getExternalFilesDir("profile-audit"))
                .resolve("spot-${i + 3}.png")).toString() else null
            fixture.spot.copy(id = "saved-$i", title = name,
                coverUrl = cover, locationName = areas[i])
        }
        val responses = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        savedRepository = object : TravelerSavedSpotRepository by fixture.runtime.savedSpots {
            override suspend fun savedSpots(page: Int): CatalogResult<SavedSpotPage> {
                responses.incrementAndGet()
                gate.await()
                return CatalogResult.Ready(SavedSpotPage(cards, page, 1, cards.size))
            }
        }
        launch(images = images, journal = true)
        waitTag("profile-itinerary-plan-0")
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.onNodeWithTag("profile-tab-itineraries").performClick()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        gate.complete(Unit)
        fun checkGrid() {
            waitTag("private-saved-saved-2")
            ui.onNodeWithTag("profile-tab-spots").assertIsSelected().assert(hasText("3"))
            ui.onNodeWithTag("profile-tab-itineraries").assert(hasText("4"))
            ui.onNodeWithTag("profile-spot-${fixture.spot.id}").assertDoesNotExist()
            val first = ui.onNodeWithTag("private-saved-saved-0").fetchSemanticsNode().boundsInRoot
            val notice = ui.onNodeWithText("Hanya kamu yang bisa melihat Spot tersimpan.").fetchSemanticsNode().boundsInRoot
            assertTrue(notice.bottom <= first.top)
            val second = ui.onNodeWithTag("private-saved-saved-1").fetchSemanticsNode().boundsInRoot
            assertEquals(first.top, second.top, 1f)
            assertEquals(first.size, second.size)
            assertTrue(first.right < second.left)
        }
        checkGrid()
        assertEquals(1, responses.get())
        assertTrue(fixture.reads.none { it.startsWith("spots:") })
        capture("owner-saved-grid")
        ui.onNodeWithTag("public-profile-content").performTouchInput { swipeDown() }
        ui.waitUntil(8_000) { responses.get() >= 2 }
        checkGrid()
        capture("owner-saved-refreshed")
        assertEquals(0, fixture.savedWrites.get())
    }

    @Test fun hiddenOwnProfileHasNoPublicIdentityActionsOrGalleryRequests() {
        restricted = true
        launch()
        assertRestricted()
        assertTrue(fixture.reads.none { it.startsWith("plans:") || it.startsWith("spots:") })
        capture("profile-restricted")
    }

    @Test fun accessRevokedOnSpotReadDropsLoadedCoverAndLevel() {
        launch(visitor = true)
        waitTag("public-profile-level")
        denySpots = true
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("public-profile-restricted")
        assertRestricted()
    }

    private fun assertRestricted() {
        ui.onNodeWithTag("profile-open-saved-spots").assertDoesNotExist()
        ui.onNodeWithText("Profil tidak tersedia").assertIsDisplayed()
        for (tag in listOf("public-profile-cover", "public-profile-level", "public-profile-badges",
            "profile-tab-itineraries", "public-profile-avatar", "public-profile-name")) ui.onNodeWithTag(tag).assertDoesNotExist()
    }

    @Test fun secondSpotPageRetriesAndReturnsToTheSameRowAfterOpeningDetail() {
        spots = 21
        beforeSpots = { if (it == 2) error("Offline") }
        launch(visitor = true)
        ui.onNodeWithTag("profile-tab-spots").performClick()
        waitTag("profile-spot-spot-0")
        ui.onNodeWithTag("public-profile-content").performScrollToIndex(12)
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("profile-spot-spot-19").assertExists()
        beforeSpots = {}
        ui.onNodeWithText("Coba lagi").performScrollTo().performClick()
        val last = "profile-spot-${fixture.spot.id}"
        waitTag(last)
        ui.onNodeWithTag(last).performScrollTo()
        val position = ui.onNodeWithTag(last).fetchSemanticsNode().boundsInRoot
        ui.onNodeWithTag(last).performClick()
        waitTag("spot-detail-content")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag(last)
        assertEquals(position, ui.onNodeWithTag(last).fetchSemanticsNode().boundsInRoot)
        assertEquals(3, fixture.reads.count { it == "spots:2" })
    }

    @Test fun itineraryGalleryLoadsUntilLastPage() {
        plans = 21
        launch()
        ui.onNodeWithTag("public-profile-content").performScrollToIndex(12)
        waitTag("profile-itinerary-plan-20")
        ui.onNodeWithTag("profile-itinerary-plan-20").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("plans:1", "plans:2"), fixture.reads.filter { it.startsWith("plans:") })
    }

    @Test fun publicBadgeGalleryShowsPublishedAwardsAndReturnsToTheSameProfile() {
        launch()
        ui.onNodeWithTag("profile-tab-spots").performClick()
        ui.onNodeWithTag("public-profile-badges").performClick()
        ui.onNodeWithText("Lencana publik").assertIsDisplayed()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Badge simulasi 1").fetchSemanticsNodes().isNotEmpty() }
        capture("public-badges")
        ui.onNodeWithText("Badge simulasi 1").performClick()
        ui.onNodeWithTag("public-badge-detail").assertIsDisplayed()
        ui.onNodeWithContentDescription("Tutup").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("public-badge-detail").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("public-badge-gallery").assertIsDisplayed()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        waitTag("profile-tab-spots")
        ui.onNodeWithTag("profile-tab-spots").assertIsSelected()
    }
}
