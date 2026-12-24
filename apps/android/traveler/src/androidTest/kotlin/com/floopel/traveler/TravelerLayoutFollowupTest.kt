package com.floopel.traveler

import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
    private fun launch(runtime: TravelerRuntime = runtime(), reduceMotion: Boolean = true) {
        motion = reduceMotion
        ui.runOnUiThread {
            WindowCompat.enableEdgeToEdge(ui.activity.window)
            ui.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(runtime, {}, photoPicker = { null }, reduceMotion = motion,
                    backHandler = { enabled, back -> BackHandler(enabled, back) })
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
        ui.onNodeWithText("Jejak budaya simulasi").performScrollTo().performClick()
        ui.onNodeWithTag("quest-take").performClick()
    }
    private fun questIdentity(completed: Boolean = false, reward: Boolean = false, foreign: Boolean = false,
        kind: QuestActivityKind = QuestActivityKind.GPS): TravelerIdentity {
        val image = photo()
        return object : TravelerIdentity by f.identity {
            override suspend fun takeQuest() { f.identityState.value = f.identityState.value.copy(
                running = QuestRunning(part, "Quest kontekstual", if (completed) "completed" else "active", if (completed) 2 else 0, 2,
                    linkedMapOf("activity" to if (completed) "completed" else "available", "next" to if (completed) "completed" else "locked")),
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
        launch(); builder(); ui.onNodeWithTag("itinerary-cover").assertDoesNotExist(); capture("builder-no-cover")
        ui.onNodeWithText("Judul, deskripsi & sampul").performScrollTo().performClick()
        ui.onNodeWithTag("itinerary-edit-cover").assertDoesNotExist()
        ui.onNodeWithText("Pilih foto sampul").performScrollTo().assertIsEnabled(); capture("builder-cover-editor")
    }
    @Test fun existingBuilderCoverRetainsItsOriginalSlot() {
        f.plan = f.plan.copy(itinerary = f.plan.itinerary.copy(coverUrl = photo()))
        launch(); builder()
        val bounds = ui.onNodeWithTag("itinerary-cover").fetchSemanticsNode().boundsInRoot
        assertEquals(154f * ui.activity.resources.displayMetrics.density, bounds.height, 1f); capture("builder-with-cover")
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
        capture("stop-font100-top-fallback")
        detailGate.complete(Unit)
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Spot terhidrasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Spot terhidrasi").assertIsDisplayed()
        capture("stop-font100-top-hydrated")
        ui.onNodeWithContentDescription("Catatan").performScrollTo().assertTextContains("Jelajah kawasan candi pada pagi hari.")
        ui.onNodeWithContentDescription("Tips").assertTextContains("Siapkan air minum dan gunakan alas kaki nyaman.")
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
        ui.onNodeWithText("Magelang").assertIsDisplayed()
        capture("stop-font100-top-label-fallback")
        assertEquals(0, f.stopCalls.get())
    }
    @Test fun stopDraftSurvivesLatePreviewWithLargeFontAndImeAndSaveRemainsReachable() {
        scale(2f); awaitDetail = true
        imeBefore = shell("settings get secure show_ime_with_hard_keyboard"); shell("settings put secure show_ime_with_hard_keyboard 1")
        handwritingBefore = shell("settings get secure stylus_handwriting_enabled"); shell("settings put secure stylus_handwriting_enabled 0")
        launch(runtime(catalog = catalog())); builder()
        ui.onNodeWithTag("itinerary-stop").performScrollTo().performClick(); waitTag("stop-spot-preview")
        ui.onNode(hasSetTextAction() and hasText("Hari")).performTextReplacement("2")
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
        ui.onNode(hasSetTextAction() and hasText("Hari")).assertTextContains("2")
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
        ui.onNodeWithTag("quest-replay-animation").performClick()
        ui.mainClock.advanceTimeBy(100)
        assertFalse(settled.sameAs(art.captureToImage().asAndroidBitmap()))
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
