package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import com.floopel.feature.traveler.testing.TravelerFixture
import com.floopel.traveler.platform.androidReduceMotion
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Production screens with synthetic owners and imagery. No real Quest/GPS/reward mutation. */
@RunWith(AndroidJUnit4::class)
class TravelerLayoutFollowupTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = TravelerFixture()
    private val part = "participation-followup"
    private val detailGate = CompletableDeferred<Unit>()
    private var awaitDetail = false
    private val gameplayWrites = AtomicInteger()
    private val detailReads = AtomicInteger()
    private var scaleBefore: String? = null
    private var motionBefore: String? = null
    private var imeBefore: String? = null
    private var handwritingBefore: String? = null
    private var motion by mutableStateOf(true)
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
    @After fun cleanup() {
        detailGate.complete(Unit)
        scaleBefore?.let { shell("settings put system font_scale $it") }
        motionBefore?.let { shell("settings put global animator_duration_scale $it") }
        imeBefore?.let { if (it == "null") shell("settings delete secure show_ime_with_hard_keyboard") else shell("settings put secure show_ime_with_hard_keyboard $it") }
        handwritingBefore?.let { if (it == "null") shell("settings delete secure stylus_handwriting_enabled") else shell("settings put secure stylus_handwriting_enabled $it") }
    }
    private fun scale(value: Float) {
        scaleBefore = shell("settings get system font_scale")
        shell("settings put system font_scale $value"); ui.activityRule.scenario.recreate()
        ui.waitUntil(5_000) { ui.activity.resources.configuration.fontScale == value }
    }
    private fun photo(): String {
        val file = ui.activity.cacheDir.resolve("followup-synthetic-photo.png")
        val bitmap = Bitmap.createBitmap(120, 140, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(68, 100, 74)) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        return file.toURI().toString()
    }
    private fun runtime(identity: TravelerIdentity = f.identity, catalog: TravelerCatalog = f.catalog) = f.runtime.let { r ->
        TravelerRuntime(identity, catalog, r.itineraries, r.distribution, r.trips, r.notifications, r.account,
            r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup)
    }
    private fun launch(runtime: TravelerRuntime = runtime(), reduceMotion: Boolean = true, fontScale: Float? = null) {
        motion = reduceMotion
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            ui.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        ui.setContent {
            IndonesianTestContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides (fontScale?.let { Density(density.density, it) } ?: density)) {
                    TravelerApp(runtime, {}, photoPicker = { null }, reduceMotion = motion,
                        backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        waitTag("navigation-profile")
    }
    private fun waitTag(tag: String) { ui.waitUntil(8_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun capture(name: String) {
        ui.waitForIdle()
        val directory = requireNotNull(ui.activity.getExternalFilesDir("layout-followup-audit")); directory.mkdirs()
        directory.resolve("$name.png").outputStream().use {
            val bitmap = if (name == "stop-font200-ime") requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
                else ui.onRoot().captureToImage().asAndroidBitmap()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private fun builder() {
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.plan.itinerary.title).performClick(); waitTag("itinerary-title")
    }
    private fun quest(identity: TravelerIdentity, catalog: TravelerCatalog = f.catalog, reduceMotion: Boolean = true) {
        launch(runtime(identity, catalog), reduceMotion)
        ui.onAllNodesWithText("Quest").onFirst().performClick()
        waitTag("quest-available-quest")
        ui.onNodeWithText("Jejak budaya simulasi").performScrollTo().performClick()
        waitTag("quest-take")
        ui.onNodeWithTag("quest-take").assertTextContains("Mulai Quest").performClick()
    }
    private fun questIdentity(completed: Boolean = false, reward: Boolean = false, foreign: Boolean = false,
        kind: QuestActivityKind = QuestActivityKind.GPS): TravelerIdentity {
        val image = photo()
        return object : TravelerIdentity by f.identity {
            override suspend fun takeQuest() { f.identityState.value = f.identityState.value.copy(
                running = QuestRunning(part, "Quest kontekstual", if (completed) "completed" else "active", if (completed) 2 else 0, 2,
                    linkedMapOf("activity" to if (completed) "completed" else "available", "next" to if (completed) "completed" else "locked"),
                    stepTitles = mapOf("activity" to "Pelajari cerita Spot")),
                ownerStatus = if (completed) "completed" else "active", completed = completed,
                question = if (completed) QuestQuestion("activity", "Final step", kind, "", emptyList(), null, part, f.spotId) else null,
                completionReward = if (reward) QuestCompletionReward("receipt", part, "activity", true, 37, "granted",
                    TravelerPassportBadge("actual-badge", "Badge dari receipt", image)) else null) }
            override suspend fun continueQuest(id: String) = Unit
            override suspend fun activity(id: String) { f.identityState.value = f.identityState.value.copy(question = QuestQuestion(id,
                "Verifikasi kunjungan", kind, "<p>Petunjuk aktivitas dari server.</p>", emptyList(), if (kind == QuestActivityKind.QUESTION) "text" else null,
                if (foreign) "foreign-participation" else part, f.spotId)) }
            override suspend fun answer(value: String) { gameplayWrites.incrementAndGet() }
            override suspend fun collectGps() { gameplayWrites.incrementAndGet() }
        }
    }
    private fun catalog(): TravelerCatalog {
        val image = photo()
        return object : TravelerCatalog by f.catalog {
            override suspend fun detail(entry: CatalogEntry, locale: String): CatalogResult<CatalogEntry> {
                detailReads.incrementAndGet(); if (awaitDetail) detailGate.await()
                return CatalogResult.Ready(f.spot.copy(coverUrl = image, detailLoaded = true, title = "Spot terhidrasi"))
            }
        }
    }
    @Test fun coverlessBuilderHasNoReservedHeroAndTheEditorCanStillAddACover() {
        f.plan = OwnedItineraryDetail(
            f.plan.itinerary.copy(title = "Sehari di Jogja", coverUrl = " ", stops = 2),
            listOf(
                OwnedStop("first", "taman", "Taman Sari", 1, 0, arriveTime = "09:00", durationMinutes = 60),
                OwnedStop("second", "benteng", "Benteng Vredeburg", 1, 1, arriveTime = "11:00"),
            ),
            dayTitles = mapOf(1 to "Jejak sejarah kota"),
        )
        val withoutPhotos = object : TravelerCatalog by f.catalog {
            override suspend fun detail(entry: CatalogEntry, locale: String) =
                CatalogResult.Ready(entry.copy(detailLoaded = true))
        }
        launch(runtime(catalog = withoutPhotos), fontScale = 1f); builder()
        waitTag("travel-day-1")
        ui.onNodeWithTag("itinerary-cover").assertDoesNotExist()
        ui.onNodeWithTag("itinerary-summary").assertTextEquals("1 hari · 2 tempat")
        ui.onNodeWithText("09.00 · 60 menit").assertExists()
        ui.onNodeWithText("11.00 · Durasi belum diisi").assertExists()
        val header = ui.onNodeWithTag("itinerary-edit-info").assertHeightIsEqualTo(184.dp).assertIsEnabled()
            .fetchSemanticsNode().boundsInRoot
        val day = ui.onNodeWithTag("travel-day-1").assertIsSelected().fetchSemanticsNode().boundsInRoot
        val visits = ui.onAllNodesWithTag("itinerary-visit-card").assertCountEquals(2)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val images = ui.onAllNodesWithTag("itinerary-visit-image", useUnmergedTree = true).assertCountEquals(2)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val add = ui.onNodeWithTag("travel-add-spot").assertIsEnabled().fetchSemanticsNode().boundsInRoot
        val density = ui.activity.resources.displayMetrics.density
        val width = ui.activity.resources.configuration.screenWidthDp
        capture("builder-no-cover")
        val edit = ui.onNodeWithTag("itinerary-edit-button").assertIsDisplayed().assertIsEnabled()
            .assertTextEquals("Edit").assertHeightIsEqualTo(48.dp).fetchSemanticsNode().boundsInRoot
        val back = ui.onNodeWithTag("itinerary-back").fetchSemanticsNode().boundsInRoot
        assertEquals(back.center.y, edit.center.y, 1f)
        assertEquals(20f * density, header.right - edit.right, 1f)
        requireNotNull(ui.activity.getExternalFilesDir("layout-followup-audit")).resolve("builder-geometry.txt")
            .writeText("widthDp=$width density=$density fontScale=1.0\nheader=$header\nday=$day\nvisits=$visits\nimages=$images\nadd=$add\n")
        // Figma 04 3419:103573. Use the content origin, independent of system bar height.
        if (width in listOf(320, 400) && density == 1.5f) {
            val compact = width == 320
            fun checkEdge(label: String, dp: Int, y: Float) =
                assertEquals(label, dp * density, y - header.top, .5f)
            checkEdge("Day top", 245, day.top)
            checkEdge("Day bottom", if (compact) 304 else 306, day.bottom)
            checkEdge("First Spot", if (compact) 318 else 320, visits[0].top)
            checkEdge("Second Spot", if (compact) 394 else 396, visits[1].top)
            checkEdge("Add Spot touch area", if (compact) 476 else 478, add.top)
            images.forEachIndexed { index, image ->
                val left = if (compact) 58 else 69
                assertEquals("Image left", left * density, image.left - header.left, .5f)
                checkEdge("Image top", (if (compact) 332 else 331) + index * 76, image.top)
            }
        }
        ui.onNodeWithTag("itinerary-edit-info").performClick()
        ui.onNodeWithTag("itinerary-edit-cover").assertDoesNotExist()
        ui.onNodeWithText("Pilih foto sampul").performScrollTo().assertIsEnabled(); capture("builder-cover-editor")
    }
    @Test fun coverlessTitleExpandsForLargeTextWithoutObscuringNavigation() {
        val title = "Rencana perjalanan keluarga di Yogyakarta dan sekitarnya"
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(title = title))
        launch(fontScale = 1.5f); builder()
        val header = ui.onNodeWithTag("itinerary-edit-info").fetchSemanticsNode().boundsInRoot
        val backButton = ui.onNodeWithTag("itinerary-back").fetchSemanticsNode().boundsInRoot
        val editButton = ui.onNodeWithTag("itinerary-edit-button").assertHasClickAction().fetchSemanticsNode().boundsInRoot
        val name = ui.onNodeWithTag("itinerary-title").assertTextEquals(title).fetchSemanticsNode().boundsInRoot
        val summary = ui.onNodeWithTag("itinerary-summary").fetchSemanticsNode().boundsInRoot
        assertTrue(header.height > 184 * ui.activity.resources.displayMetrics.density)
        assertTrue(backButton.bottom <= name.top && name.bottom <= summary.top && summary.bottom < header.bottom)
        assertTrue(editButton.left > backButton.right && editButton.bottom <= name.top)
        capture("builder-no-cover-large")
        ui.onNodeWithTag("itinerary-back").performClick()
        waitTag("itinerary-list")
    }

    @Test fun existingBuilderCoverRetainsItsOriginalSlot() {
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(coverUrl = photo()))
        launch(); builder()
        // The one-day overview has the full-width hero (Figma 2278:71430).
        val narrow = ui.activity.resources.configuration.screenWidthDp <= 365
        ui.onNodeWithTag("itinerary-cover").assertHeightIsEqualTo(if (narrow) 242.dp else 292.dp)
        capture("builder-with-cover")
        ui.onNodeWithTag("itinerary-edit-info").performClick()
        ui.onNodeWithTag("itinerary-edit-cover").assertHeightIsEqualTo(154.dp)
        capture("builder-edit-cover")
    }
    @Test fun unlistedOwnerCanEditWithoutChangingLinkVisibility() {
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(visibility = "unlisted"))
        launch(); builder()
        waitTag("itinerary-edit-button")
        ui.onNodeWithTag("itinerary-visibility").assertTextEquals("Tautan pribadi")
        capture("builder-unlisted")
        ui.onNodeWithTag("itinerary-edit-button").performTouchInput { click() }
        ui.onNodeWithText("Pilih foto sampul").performScrollTo().assertIsEnabled()
        back()
        waitTag("itinerary-visibility")
        ui.onNodeWithTag("itinerary-visibility").assertTextEquals("Tautan pribadi")
        assertEquals(0, f.publicationCalls.get())
    }
    @Test fun defaultFontStopPreviewShowsFallbackThenHydrationAndFullReviewSaveByScroll() {
        assertEquals(1f, ui.activity.resources.configuration.fontScale)
        awaitDetail = true
        f.plan = f.plan.copy(stops = f.plan.stops.map { it.copy(arriveTime = "08:00", durationMinutes = 120,
            note = "Jelajah kawasan candi pada pagi hari.", tips = "Siapkan air minum dan gunakan alas kaki nyaman.",
            travelNote = "Lanjutkan perjalanan menuju Spot berikutnya.") })
        launch(runtime(catalog = catalog())); builder()
        ui.onNodeWithTag("itinerary-stop").performScrollTo().performClick(); waitTag("stop-spot-preview")
        ui.onNodeWithText("Spot simulasi").assertIsDisplayed()
        val toolbar = ui.onNodeWithTag("traveler-top-bar").fetchSemanticsNode().boundsInRoot
        assertTrue(ui.onNodeWithTag("stop-spot-preview").fetchSemanticsNode().boundsInRoot.top >= toolbar.bottom)
        capture("stop-font100-top-fallback")
        detailGate.complete(Unit)
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Spot terhidrasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Spot terhidrasi").assertIsDisplayed()
        capture("stop-font100-top-hydrated")
        ui.onNodeWithContentDescription("Catatan").performScrollTo().assertTextContains("Jelajah kawasan candi pada pagi hari.")
        ui.onNodeWithContentDescription("Tips kunjungan").assertTextContains("Siapkan air minum dan gunakan alas kaki nyaman.")
        ui.onNodeWithContentDescription("Catatan perjalanan").assertTextContains("Lanjutkan perjalanan menuju Spot berikutnya.")
        ui.onNodeWithTag("stop-save").performScrollTo().assertIsDisplayed().assertIsEnabled()
        capture("stop-font100-review-save")
        ui.onNodeWithText("Hapus Spot").performScrollTo().assertIsDisplayed()
        capture("stop-font100-scroll-end")
        assertEquals(0, f.stopCalls.get())
    }
    @Test fun defaultFontStopWithBlankHydratedTitleKeepsItsStoredLabelAndMatchingImage() {
        assertEquals(1f, ui.activity.resources.configuration.fontScale)
        val image = photo()
        val blankTitleCatalog = object : TravelerCatalog by f.catalog {
            override suspend fun detail(entry: CatalogEntry, locale: String): CatalogResult<CatalogEntry> =
                CatalogResult.Ready(f.spot.copy(title = " ", coverUrl = image, detailLoaded = true))
        }
        launch(runtime(catalog = blankTitleCatalog)); builder()
        ui.onNodeWithTag("itinerary-stop").performScrollTo().performClick(); waitTag("stop-spot-preview")
        ui.onNodeWithText("Spot simulasi").assertIsDisplayed()
        capture("stop-font100-top-label-fallback")
        ui.onNodeWithTag("stop-position").performScrollTo().performClick()
        val bar = ui.onNodeWithTag("traveler-top-bar").fetchSemanticsNode().boundsInRoot
        val hint = ui.onNodeWithText("Seret Spot simulasi ke posisi baru atau ketuk tempat tujuan.")
        assertTrue(hint.fetchSemanticsNode().boundsInRoot.top >= bar.bottom)
        back()
        ui.onNodeWithTag("stop-spot-preview").assertExists()
        assertEquals(0, f.stopCalls.get())
    }
    @Test fun stopDraftSurvivesLatePreviewWithLargeFontAndImeAndSaveRemainsReachable() {
        scale(2f); awaitDetail = true
        imeBefore = shell("settings get secure show_ime_with_hard_keyboard"); shell("settings put secure show_ime_with_hard_keyboard 1")
        handwritingBefore = shell("settings get secure stylus_handwriting_enabled"); shell("settings put secure stylus_handwriting_enabled 0")
        launch(runtime(catalog = catalog())); builder()
        ui.onNodeWithTag("itinerary-stop").performScrollTo().performClick(); waitTag("stop-spot-preview")
        ui.onNodeWithContentDescription("Durasi (menit)").performScrollTo().performTextReplacement("0")
        ui.onNodeWithContentDescription("Catatan").performScrollTo().performClick().performTextInput("Draft tetap ada")
        ui.runOnUiThread { WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView).show(WindowInsetsCompat.Type.ime()) }
        ui.waitUntil(8_000) {
            val insets = ViewCompat.getRootWindowInsets(ui.activity.window.decorView)
            insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0
        }
        ui.onNodeWithTag("stop-save").performScrollTo().assertIsDisplayed()
        val viewport = java.util.concurrent.atomic.AtomicReference<Pair<Int, Int>>()
        ui.runOnUiThread {
            val height = if (android.os.Build.VERSION.SDK_INT >= 30) ui.activity.windowManager.currentWindowMetrics.bounds.height()
                else ui.activity.resources.displayMetrics.heightPixels
            viewport.set(height to (ViewCompat.getRootWindowInsets(ui.activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0))
        }
        val save = ui.onNodeWithTag("stop-save").fetchSemanticsNode().boundsInWindow
        assertTrue("Save must be above the native keyboard: $save, viewport=${viewport.get()}", save.bottom <= viewport.get().first - viewport.get().second + 1)
        capture("stop-font200-ime")
        detailGate.complete(Unit)
        ui.onNodeWithTag("stop-spot-preview").performScrollTo()
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Spot terhidrasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Durasi (menit)").performScrollTo().assertTextContains("0")
        ui.onNodeWithContentDescription("Catatan").performScrollTo().assertTextContains("Draft tetap ada")
        capture("stop-hydrated-draft"); assertEquals(0, f.stopCalls.get())
    }
    @Test fun activityContextAndLateSpotDoNotBlockGpsOrSubmitGameplay() {
        awaitDetail = true; quest(questIdentity(), catalog())
        ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick(); waitTag("quest-activity-context")
        ui.onNodeWithTag("quest-activity-ordinal").assertTextEquals("AKTIVITAS 01 DARI 2")
        ui.onNodeWithTag("quest-activity-spot").assertDoesNotExist(); ui.onNodeWithTag("quest-gps-collect").assertIsEnabled()
        capture("quest-activity-no-spot")
        detailGate.complete(Unit); waitTag("quest-activity-spot")
        ui.onNodeWithText("Spot terhidrasi").assertExists(); capture("quest-activity-hydrated")
        assertEquals(0, gameplayWrites.get())
    }
    @Test fun anotherParticipationsQuestionNeverReceivesCachedQuestContextOrSpot() {
        quest(questIdentity(foreign = true), catalog()); ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick()
        waitTag("quest-gps-collect")
        ui.onNodeWithTag("quest-activity-context").assertDoesNotExist(); ui.onNodeWithTag("quest-activity-spot").assertDoesNotExist()
        assertEquals(0, detailReads.get()); assertEquals(0, gameplayWrites.get()); capture("quest-activity-foreign-context")
    }
    @Test fun continueLaterReturnsHomeForAnActiveQuestionWithoutPostingAnAnswer() {
        quest(questIdentity(kind = QuestActivityKind.QUESTION), catalog())
        ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick()
        waitTag("quest-continue-later")
        ui.onNodeWithTag("quest-continue-later").performScrollTo().assertIsEnabled().performClick()
        waitTag("home-shortcuts")
        assertEquals(0, gameplayWrites.get())
        assertEquals(part, f.identityState.value.running?.id)
    }

    @Test fun completedStepUsesOnlyTheCurrentParticipationAndAnUnsentChoiceCannotBeDiscarded() {
        quest(questIdentity(kind = QuestActivityKind.QUESTION), catalog())
        ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick()
        waitTag("quest-continue-later")
        val state = f.identityState.value
        val step = requireNotNull(state.question).copy(options = listOf("a" to "Satu", "b" to "Dua"))
        val running = requireNotNull(state.running).copy(completed = 1,
            steps = linkedMapOf("previous" to "completed", step.id to "available"),
            stepTitles = mapOf("previous" to "Taman Sari", step.id to "Museum"))
        f.identityState.value = state.copy(running = running, question = step)
        waitTag("quest-answer-option-a")
        ui.onNodeWithText("1 dari 2 · Taman Sari selesai").assertIsDisplayed()
        ui.onNodeWithText("Lanjutkan nanti").assertIsEnabled()
        ui.onNodeWithTag("quest-answer-option-a").performClick().assertIsSelected()
        ui.onNodeWithTag("quest-continue-later").assertDoesNotExist()
        ui.onNodeWithTag("quest-answer-submit").assertIsEnabled()
        assertEquals(0, gameplayWrites.get())
    }

    @Test fun continueLaterNeverDropsAnAnswerOrUsesAnotherParticipation() {
        quest(questIdentity(kind = QuestActivityKind.QUESTION), catalog())
        ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick()
        waitTag("quest-continue-later")
        ui.onNodeWithTag("quest-answer-input").performScrollTo().performTextInput("Belum dikirim")
        ui.onNodeWithTag("quest-continue-later").assertDoesNotExist()
        ui.onNodeWithTag("quest-answer-input").performTextClearance()
        val identity = f.identityState.value
        f.identityState.value = identity.copy(question = identity.question?.copy(participationId = "other"))
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-activity-context").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("quest-continue-later").assertDoesNotExist()
        assertEquals(0, gameplayWrites.get())
    }

    @Test fun readingTheActivitySpotAndReturningPreservesTheUnsubmittedAnswer() {
        quest(questIdentity(kind = QuestActivityKind.QUESTION), catalog()); ui.onNodeWithText("Pelajari cerita Spot").performScrollTo().performClick()
        waitTag("quest-activity-spot")
        ui.onNodeWithTag("quest-answer-input").performScrollTo().performTextInput("Jawaban yang belum dikirim")
        ui.onNodeWithTag("quest-activity-spot").performScrollTo().performClick(); waitTag("spot-detail-content")
        back(); waitTag("quest-answer-input")
        ui.onNodeWithTag("quest-answer-input").assertTextContains("Jawaban yang belum dikirim"); assertEquals(0, gameplayWrites.get())
    }
    @Test fun completedRewardUsesTheReceiptAndReducedMotionKeepsTheArtworkStatic() {
        quest(questIdentity(completed = true, reward = true)); waitTag("quest-completion-reward")
        ui.onNodeWithText("+37 XP").assertExists(); ui.onNodeWithText("+200 XP").assertDoesNotExist()
        ui.onNodeWithText("Badge dari receipt").assertExists()
        ui.onNodeWithTag("quest-replay-animation").assertDoesNotExist()
        val art = ui.onNodeWithTag("quest-celebration-art"); val density = ui.activity.resources.displayMetrics.density
        val toolbar = ui.onNodeWithTag("traveler-top-bar").fetchSemanticsNode().boundsInRoot
        assertEquals(56f * density, toolbar.height, 1f)
        val title = ui.onNodeWithText("Quest selesai").fetchSemanticsNode().boundsInRoot
        assertEquals(72f * density, title.left - toolbar.left, 1f)
        assertEquals(27f * density, title.height, 1f)
        assertEquals(280f * density, art.fetchSemanticsNode().boundsInRoot.width, 1f)
        val halo = ui.onNodeWithTag("quest-celebration-halo", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(184f * density, halo.width, 1f)
        val before = art.captureToImage().asAndroidBitmap(); ui.mainClock.advanceTimeBy(2_000)
        assertTrue(before.sameAs(art.captureToImage().asAndroidBitmap())); capture("quest-completed-receipt-reduced")
        ui.onNodeWithTag("quest-completion-summary").performScrollTo().performClick(); waitTag("passport-screen")
    }
    @Test fun restoredCompletionWithoutReceiptHasNoRewardAndStillReachesItsSummaryAtLargeFont() {
        scale(2f); quest(questIdentity(completed = true))
        waitTag("quest-completion-heading"); ui.onNodeWithTag("quest-completion-heading").assertTextEquals("Quest selesai")
        ui.onNodeWithTag("quest-completion-reward").assertDoesNotExist()
        ui.onNodeWithTag("quest-completion-summary").performScrollTo().assertIsDisplayed(); capture("quest-completed-neutral-font200")
    }
    @Test fun normalMotionUsesFigmaTimelineWhenMotionIsEnabled() {
        quest(questIdentity(completed = true, reward = true)); waitTag("quest-completion-reward")
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread { motion = false }
        ui.mainClock.advanceTimeBy(100)
        val art = ui.onNodeWithTag("quest-celebration-art")
        val before = art.captureToImage().asAndroidBitmap(); ui.mainClock.advanceTimeBy(1_000)
        assertFalse(before.sameAs(art.captureToImage().asAndroidBitmap())); capture("quest-celebration-motion")
        ui.mainClock.advanceTimeBy(1_000)
        val settled = art.captureToImage().asAndroidBitmap()
        ui.mainClock.advanceTimeBy(1_500)
        assertTrue(settled.sameAs(art.captureToImage().asAndroidBitmap()))
        val replay = ui.onNodeWithTag("quest-replay-animation")
            .assertContentDescriptionEquals("Putar ulang animasi")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHasClickAction()
        val bounds = replay.fetchSemanticsNode().boundsInRoot
        assertEquals(art.fetchSemanticsNode().boundsInRoot.center, bounds.center)
        assertEquals(128f * ui.activity.resources.displayMetrics.density, bounds.width, 1f)
        replay.performTouchInput { click(center) }
        ui.mainClock.advanceTimeBy(100)
        assertFalse(settled.sameAs(art.captureToImage().asAndroidBitmap()))
        assertEquals(0, gameplayWrites.get())
        ui.onNodeWithText("+37 XP").assertExists()
        ui.mainClock.autoAdvance = true
    }
}

@RunWith(AndroidJUnit4::class)
class TravelerReducedMotionPreferenceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes().toString(Charsets.UTF_8).trim() }
    @Test fun nativeRemoveAnimationsUpdatesThePreferenceWithoutRestartingTheActivity() {
        val before = shell("settings get global animator_duration_scale")
        try {
            ui.setContent { Text(if (androidReduceMotion()) "reduced" else "animated") }
            shell("settings put global animator_duration_scale 0")
            ui.waitUntil(5_000) { ui.onAllNodesWithText("reduced").fetchSemanticsNodes().isNotEmpty() }
            shell("settings put global animator_duration_scale 1")
            ui.waitUntil(5_000) { ui.onAllNodesWithText("animated").fetchSemanticsNodes().isNotEmpty() }
        } finally { shell("settings put global animator_duration_scale $before") }
    }
}
