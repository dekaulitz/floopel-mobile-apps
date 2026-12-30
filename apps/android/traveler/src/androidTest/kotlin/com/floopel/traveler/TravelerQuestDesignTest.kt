package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import com.floopel.feature.traveler.domain.model.QuestCoverVariant
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.domain.model.QuestCatalogItem
import com.floopel.feature.traveler.domain.model.LocationReference
import com.floopel.feature.traveler.domain.model.LocationAncestor
import com.floopel.feature.traveler.testing.TravelerQuestDesignFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Native Figma geometry/interactions with domain repositories; no live gameplay/provider is implied. */
@RunWith(AndroidJUnit4::class)
class TravelerQuestDesignTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private fun launch(f: TravelerQuestDesignFixture = TravelerQuestDesignFixture(), scale: Float = 1f,
        share: (String) -> Unit = {}): TravelerQuestDesignFixture {
        ui.runOnUiThread { WindowCompat.enableEdgeToEdge(ui.activity.window) }
        ui.setContent {
            IndonesianTestContent {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    TravelerApp(f.runtime, share, publicWebOrigin = "https://traveler.example.test",
                        backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        ui.waitUntil(5_000) { ui.onAllNodesWithContentDescription("Notifikasi").fetchSemanticsNodes().isNotEmpty() }
        ui.onAllNodesWithText("Quest").onFirst().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-catalog").fetchSemanticsNodes().isNotEmpty() }
        return f
    }
    @Test fun homeResumesTheFreshAvailableActivityAndReturnsWithoutStartingAQuest() {
        val f = TravelerQuestDesignFixture()
        val cached = f.running.copy(completed = 0, total = 2, steps = mapOf("first" to "available", "next" to "locked"))
        f.takenRows = listOf(cached.copy(completed = 1, steps = mapOf("first" to "completed", "next" to "available")))
        f.base.identityState.value = f.base.identityState.value.copy(
            passport = com.floopel.feature.traveler.domain.model.TravelerPassport(0, 1, "Explorer", emptyList(), listOf(cached)),
            executionConfigured = true)
        ui.setContent {
            IndonesianTestContent {
                TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
            }
        }
        val tag = "home-quest-" + cached.id
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag(tag).performClick()
        ui.waitUntil(5_000) { f.activityCalls.get() == 1 }
        ui.waitForIdle()
        assertEquals(listOf("next"), f.readActivityIds.toList())
        assertEquals(1, f.continueCalls.get())
        assertEquals(0, f.startCalls.get())
        back()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun groupPicker() {
        ui.onNodeWithTag("quest-mode-group").performScrollTo().performClick()
        ui.onNodeWithTag("choose-group-quest").performScrollTo().performClick()
        ui.onNodeWithTag("group-picker-title").assertExists()
        ui.onNodeWithTag("quest-mode-group").assertDoesNotExist()
    }
    private fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() } }
    private fun ready(f: TravelerQuestDesignFixture) {
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText(f.card.title))
        ui.onNodeWithText(f.card.title).performClick()
    }
    private fun applyPersonalFilter(f: TravelerQuestDesignFixture) {
        ui.onNodeWithTag("quest-filter-open").performClick()
        ui.onNodeWithText("Pribadi").performScrollTo().performClick()
        ui.onNodeWithTag("quest-filter-apply").performScrollTo().performClick()
        ui.waitUntil(5_000) { f.catalogCalls.lastOrNull()?.first?.participationMode == "personal" }
        ui.onNodeWithText("Pribadi").assertIsDisplayed()
    }
    private fun capture(name: String) {
        ui.waitForIdle(); val folder = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("quest-design-audit"))
        folder.mkdirs(); val bitmap = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        folder.resolve("$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun sharingForZeroOneAndMultipleLocationsForwardsTheExactLocalizedPayload() {
        val f = TravelerQuestDesignFixture()
        val locations = listOf(LocationReference("location-bandung", "Bandung", "bandung", "city"),
            LocationReference("location-jakarta", "Jakarta", "jakarta", "city"))
        val payloads = mutableListOf<String>()
        f.readyReader = f.readyReader.copy(card = f.card.copy(locations = emptyList()))
        f.extraCards = listOf(QuestCatalogItem(f.card.copy(id = "multiple-locations", slug = "multiple-locations",
            title = "Quest beberapa lokasi", locations = locations), "active", "available", false))
        f.pickerRows = listOf(f.location.copy(ancestors = listOf(LocationAncestor("region", "Jawa Barat", "region"),
            LocationAncestor("country", "Indonesia", "country"))))
        launch(f, share = { payloads += it })
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText("BANDUNG \u00B7 JAKARTA", substring = true))
        ui.onNodeWithText("BANDUNG \u00B7 JAKARTA", substring = true).assertExists()
        ui.onNodeWithTag("quest-filter-open").performClick()
        ui.onNodeWithTag("quest-filter-location").performScrollTo().performClick()
        ui.onNodeWithText("Jawa Barat \u00B7 Indonesia").assertExists()
        back(); back()
        val expected = listOf(f.card.title, f.card.title + "\nBandung", f.card.title + "\nBandung \u00B7 Jakarta")
            .map { it + "\n\nhttps://traveler.example.test/id/quests/" + f.card.slug }
        expected.forEachIndexed { count, text ->
            if (count > 0) {
                back()
                f.readyReader = f.readyReader.copy(card = f.card.copy(locations = locations.take(count)))
            }
            ready(f)
            ui.onNodeWithContentDescription("Bagikan Quest").performClick()
            ui.runOnIdle { assertEquals(text, payloads.last()); assertEquals(count + 1, payloads.size) }
        }
        assertEquals(0, f.startCalls.get())
    }
    @Test fun availableTabsModeChipsAndRewardCardsFollowTheCatalogAndGroupEmptyState() {
        val f = launch(); val density = ui.activity.resources.displayMetrics.density
        ui.onNodeWithTag("traveler-navigation").assertDoesNotExist()
        assertEquals(64f * density, ui.onNodeWithTag("quest-toolbar").fetchSemanticsNode().boundsInRoot.height, 1f)
        ui.onNodeWithTag("quest-mode-all").assertIsSelected()
        ui.onNodeWithTag("quest-filter-open").assertTextContains("Filter")
        ui.onNodeWithText(f.card.title).assertExists()
        ui.onNodeWithTag("quest-cover").assertDoesNotExist()
        capture("catalog-available")
        groupPicker(); ui.onNodeWithText("Belum ada Quest kelompok").assertIsDisplayed(); capture("catalog-group-empty")
        assertEquals("group", f.catalogCalls.last().first.participationMode)
        ui.onNodeWithText("Lihat semua jenis").performClick(); ui.onNodeWithText(f.card.title).assertExists(); assertEquals(0, f.startCalls.get())
    }
    @Test fun groupPickerUsesEligibleRowsAndReturnsToTheSameSourceWithoutCreatingAGroup() {
        val f = TravelerQuestDesignFixture()
        val eligible = f.card.copy(mode = "group", groupSizeLimit = 5)
        f.groupOptions = listOf(QuestCatalogItem(eligible, "active", "available", false),
            QuestCatalogItem(f.activeCard, "active", "available", false))
        launch(f)
        groupPicker()
        ui.onNodeWithTag("group-choice-${f.activeCard.id}").assertDoesNotExist()
        ui.onNodeWithTag("group-personal-hint").assertTextContains(f.activeCard.title, substring = true)
        ui.onNodeWithTag("group-choice-${eligible.id}").performClick()
        ui.onNode(hasText("Buat kelompok") and hasClickAction()).assertIsEnabled()
        back()
        ui.onNodeWithTag("group-choice-${eligible.id}").assertIsDisplayed()
        back()
        ui.onNodeWithTag("choose-group-quest").assertIsDisplayed()
        back()
        ui.onNodeWithTag("quest-mode-all").assertIsSelected()
        assertEquals(0, f.startCalls.get())
        assertTrue(f.readerCalls.isEmpty())
    }

    @Test fun filterUsesNumericDraftAndAPickedRealLocationThenRetainsValuesAfterBack() {
        val f = launch(); ui.onNodeWithTag("quest-filter-open").performClick()
        ui.onNodeWithTag("quest-filter-min").performTextInput("100"); ui.onNodeWithTag("quest-filter-max").performTextInput("250")
        capture("filter-xp-draft")
        ui.onNodeWithTag("quest-filter-location").performScrollTo().performClick()
        ui.onNodeWithText("Magelang").performClick()
        ui.onNodeWithTag("quest-filter-apply").performScrollTo().performClick()
        ui.waitUntil(5_000) { f.catalogCalls.last().first.minXP == 100 }
        assertEquals(f.location.id, f.catalogCalls.last().first.locationId); assertEquals(250, f.catalogCalls.last().first.maxXP)
        ui.onNodeWithTag("quest-filter-open").assertTextContains("Filter")
        ui.onNodeWithText("Magelang · Minimum 100 XP · Maksimum 250 XP").assertIsDisplayed()
        capture("catalog-filtered")
        ready(f); back(); ui.onNodeWithTag("quest-filter-open").performClick()
        ui.onNodeWithTag("quest-filter-min").assertTextContains("100"); ui.onNodeWithTag("quest-filter-max").assertTextContains("250")
        ui.onNodeWithTag("quest-filter-min").performTextReplacement("300"); ui.onNodeWithTag("quest-filter-apply").performScrollTo().assertIsNotEnabled()
        assertEquals(0, f.startCalls.get())
    }
    @Test fun pausedParticipationExplainsSavedProgressWithoutOpeningAnActivity() {
        val f = TravelerQuestDesignFixture()
        f.takenRows = listOf(f.running.copy(executionStatus = "suspended"))
        launch(f)
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasTestTag("quest-tab-taken"))
        ui.onNodeWithTag("quest-tab-taken").performClick()
        ui.onNodeWithTag("quest-taken-" + f.running.id).performClick()
        ui.onNodeWithText("Progres sebelumnya tetap tersimpan.").assertIsDisplayed()
        ui.onNodeWithTag("paused-to-catalog").performClick()
        ui.onNodeWithTag("quest-filter-open").assertIsDisplayed()
        assertEquals(0, f.activityCalls.get())
        assertEquals(0, f.startCalls.get())
    }

    @Test fun endedQuestCannotBeStartedAndReturnsToTheCatalog() {
        val f = TravelerQuestDesignFixture()
        f.readyReader = f.readyReader.copy(availability = "ended")
        launch(f); ready(f)
        ui.onNodeWithText("Periode partisipasi sudah berakhir.").assertIsDisplayed()
        ui.onNodeWithTag("quest-take").assertDoesNotExist()
        ui.onNodeWithTag("ended-to-passport").assertIsDisplayed()
        ui.onNodeWithTag("ended-to-catalog").performClick()
        ui.onNodeWithTag("quest-filter-open").assertIsDisplayed()
        assertEquals(0, f.startCalls.get())
    }

    @Test fun joinedListShowsAllOwnedProgressAndSuspensionWithoutTheCatalogTabs() {
        val f = TravelerQuestDesignFixture()
        f.takenRows = listOf(f.running, f.running.copy(id = "paused", title = "Jalur kedua", executionStatus = "suspended"))
        launch(f)
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasTestTag("quest-tab-taken"))
        ui.onNodeWithTag("quest-tab-taken").performClick()
        ui.onNodeWithTag("quest-mode-all").assertDoesNotExist()
        ui.onNodeWithTag("quest-filter-open").assertDoesNotExist()
        ui.onNodeWithTag("quest-taken-${f.running.id}").assertTextContains("2 dari 4 aktivitas")
        ui.onNodeWithTag("quest-taken-paused").assertTextContains("Ditangguhkan", substring = true)
        ui.onNodeWithTag("quest-taken-${f.running.id}").performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithText("Jejak perjalananmu").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, f.continueCalls.get())
        assertEquals(0, f.startCalls.get())
        back()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-taken-paused").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("quest-taken-paused").assertTextContains("Ditangguhkan", substring = true)
    }

    @Test fun singleGpsPreviewKeepsAdmissionExplicitAndDoesNotCollectLocation() {
        val f = TravelerQuestDesignFixture()
        f.readyReader = f.readyReader.copy(card = f.card.copy(activityCount = 1), steps = listOf(
            f.steps.first().copy(spotId = null)))
        launch(f)
        ready(f)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-checkin-detail").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Verifikasi lokasi").assertIsDisplayed()
        ui.onNodeWithTag("quest-take").performScrollTo().assertTextEquals("Mulai check-in").assertIsEnabled()
        assertEquals(0, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
        back()
        ui.onNodeWithTag("quest-catalog").assertExists()
        assertEquals(0, f.startCalls.get())
    }

    @Test fun coveredQuestionPreservesActivityTitleAndLocationWithoutRepeatingRows() {
        val f = TravelerQuestDesignFixture()
        val step = f.steps[1].copy(ordinal = 1)
        f.readyReader = f.readyReader.copy(card = f.card.copy(activityCount = 1,
            covers = listOf(QuestCoverVariant("file:///floopel-synthetic-fixture/cover.jpg", null))),
            steps = listOf(step))
        launch(f)
        ready(f)
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-cover-step").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("quest-cover-location").assertHasClickAction()
        ui.onNodeWithTag("quest-cover-step").performClick().assertTextContains(step.title, substring = true)
        ui.onNodeWithTag("quest-checkpoint-${step.id}").assertDoesNotExist()
        ui.onNodeWithTag("quest-take").performScrollTo().assertIsEnabled()
        assertTrue(f.detailCalls.isEmpty())
        assertEquals(0, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
    }

    @Test fun checkInUsesFilteredPageWithoutOpeningDetailsOrStartingGps() {
        val f = TravelerQuestDesignFixture()
        val visit = f.card.copy(id = "remote", slug = "gps-only", title = "Kunjungan simulasi")
        f.checkInRows = listOf(QuestCatalogItem(visit, "active", "available", false, hasGps = true))
        launch(f)
        ui.onNodeWithTag("quest-available-remote").assertDoesNotExist()
        ui.onNodeWithTag("quest-mode-checkin").performClick()
        ui.onNodeWithTag("quest-mode-checkin").assertIsSelected()
        ui.onNodeWithTag("quest-checkin-area").assertIsDisplayed()
        ui.onNodeWithTag("quest-available-remote").assertIsDisplayed()
        ui.onNodeWithTag("quest-available-" + f.card.id).assertDoesNotExist()
        assertTrue(f.readerCalls.isEmpty())
        assertEquals(listOf(false, true), f.catalogCalls.map { it.first.checkInOnly })
        ui.onNodeWithTag("quest-checkin-area").performClick()
        ui.onNodeWithTag("nearby-allow").assertIsDisplayed()
        ui.onNodeWithTag("nearby-cancel").performClick()
        ui.onNodeWithTag("quest-mode-checkin").assertIsSelected()
        ui.onNodeWithTag("quest-mode-group").performClick()
        ui.onNodeWithTag("choose-group-quest").assertIsDisplayed()
        back()
        ui.onNodeWithTag("quest-mode-checkin").assertIsSelected()
        ui.onNodeWithTag("quest-available-remote").assertIsDisplayed()
        applyPersonalFilter(f)
        assertTrue(f.catalogCalls.last().first.checkInOnly)
        ui.onNodeWithTag("quest-mode-all").performClick()
        ui.onNodeWithTag("quest-available-" + f.card.id).assertIsDisplayed()
        assertFalse(f.catalogCalls.last().first.checkInOnly)
        f.checkInRows = emptyList()
        ui.onNodeWithTag("quest-mode-checkin").performClick()
        ui.onNodeWithText("Belum ada Quest Check-in yang sesuai.").assertIsDisplayed()
        assertTrue(f.readerCalls.isEmpty())
        assertEquals(0, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
    }

    @Test fun shortcutsAppearOnceBetweenTheFirstAndSecondQuestWithNearbyAfterTheList() {
        val f = launch()
        val catalog = ui.onNodeWithTag("quest-catalog")
        val first = ui.onNodeWithTag("quest-available-" + f.card.id)
        val second = ui.onNodeWithTag("quest-available-" + f.activeCard.id)
        catalog.performScrollToNode(hasTestTag("quest-tab-taken"))
        val links = listOf(ui.onNodeWithText("Kelompok Quest"), ui.onNodeWithText("Passport"),
            ui.onNodeWithTag("quest-tab-taken"))
        val order = (listOf(first) + links + second).map { it.fetchSemanticsNode().positionInRoot.y }
        assertTrue(order.zipWithNext().all { (upper, lower) -> upper < lower })
        catalog.performScrollToNode(hasTestTag("quest-nearby"))
        assertTrue(second.fetchSemanticsNode().boundsInRoot.bottom <=
            ui.onNodeWithTag("quest-nearby").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(0, f.startCalls.get())
    }

    @Test fun exploreOffersActiveGroupsAndReturnsFromTheReaderAndGroupInboxWithoutStartingAnything() {
        val f = TravelerQuestDesignFixture()
        val group = f.card.copy(id = "active-group", mode = "group")
        f.extraCards = listOf(QuestCatalogItem(group, "active", "available", false),
            QuestCatalogItem(group.copy(id = "closed-group"), "ended", "ended", false))
        f.readyReader = f.readyReader.copy(card = group)
        launch(f)
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasTestTag("quest-nearby"))
        ui.onNodeWithTag("quest-nearby").performClick()
        ui.onNodeWithTag("nearby-check").assertIsDisplayed()
        ui.onNodeWithTag("other-quest-closed-group").assertDoesNotExist()
        ui.onNodeWithTag("other-quest-${f.activeCard.id}").assertDoesNotExist()
        ui.onNodeWithTag("other-quest-active-group").performClick()
        ui.waitUntil(5_000) { f.readerCalls.isNotEmpty() }
        assertEquals(listOf(group.slug), f.readerCalls.toList())
        back()
        ui.onNodeWithTag("other-quest-groups").performClick()
        ui.onNodeWithTag("choose-group-quest").assertExists()
        back()
        ui.onNodeWithTag("nearby-catalog").performClick()
        ui.onNodeWithTag("quest-catalog").performScrollToIndex(0)
        ui.onNodeWithTag("quest-mode-all").assertIsSelected()
        assertEquals(0, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
    }

    @Test fun catalogRendersTheSuppliedCoverAtFigmaHeightAndSkipsExpiredCovers() {
        val file = ui.activity.cacheDir.resolve("quest-test-stripes.png")
        val bitmap = Bitmap.createBitmap(360, 186, Bitmap.Config.ARGB_8888)
        val stripe = android.graphics.Color.rgb(51, 128, 111)
        bitmap.eraseColor(stripe)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.rgb(43, 57, 102) }
        android.graphics.Canvas(bitmap).drawRect(0f, 0f, 100f, 186f, paint)
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        try {
            val f = TravelerQuestDesignFixture()
            val image = QuestCoverVariant(file.toURI().toString(), null)
            f.extraCards = listOf(
                QuestCatalogItem(f.card.copy(id = "expired", title = "Kedaluwarsa",
                    covers = listOf(image.copy(expiresAt = kotlin.time.Instant.DISTANT_PAST))), "active", "available", false),
                QuestCatalogItem(f.card.copy(id = "with-photo", title = "Sampul simulasi", covers = listOf(image)), "active", "available", false))
            launch(f)
            ui.onNodeWithTag("quest-catalog").performScrollToNode(hasTestTag("quest-available-with-photo"))
            val cover = ui.onNodeWithTag("quest-cover", useUnmergedTree = true)
            cover.performScrollTo()
            val bounds = cover.fetchSemanticsNode().boundsInRoot
            assertEquals(174f * ui.activity.resources.displayMetrics.density, bounds.height, 1f)
            assertEquals(ui.onNodeWithTag("quest-available-with-photo").fetchSemanticsNode().boundsInRoot.width,
                bounds.width, 1f)
            ui.waitUntil(6_000) {
                val actual = cover.captureToImage().asAndroidBitmap()
                actual.getPixel(actual.width / 2, actual.height / 2) == stripe
            }
            val folder = requireNotNull(ui.activity.getExternalFilesDir("catalog-transition"))
            folder.resolve("quest-test-cover.png").outputStream().use {
                check(ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            file.delete()
        }
    }

    @Test fun emptyJoinedListOnlyOffersReturnToTheCatalog() {
        val f = launch(TravelerQuestDesignFixture().apply { takenRows = emptyList() })
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasTestTag("quest-tab-taken"))
        ui.onNodeWithTag("quest-tab-taken").performClick()
        ui.onNodeWithText("Belum ada Quest yang diikuti").assertIsDisplayed()
        ui.onNodeWithTag("quest-mode-all").assertDoesNotExist()
        ui.onNodeWithText("Jelajahi Quest").performClick()
        ui.onNodeWithTag("quest-filter-open").assertExists()
        ui.onNodeWithText(f.card.title).assertExists()
        assertEquals(0, f.startCalls.get())
    }
    @Test fun returningFromGroupsReloadsTheSameQuestBySlugAndRejectsAReassignedSlug() {
        val f = launch(TravelerQuestDesignFixture().apply {
            readyReader = readyReader.copy(card = card.copy(mode = "group"), sequential = true)
        })
        ready(f)
        ui.onNodeWithTag("quest-sequence-groups").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodes(hasText("Buat kelompok") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        back()
        ui.waitUntil(5_000) { f.readerCalls.size >= 2 }
        ui.onNodeWithTag("quest-sequence").assertIsDisplayed()
        assertEquals(listOf(f.card.slug, f.card.slug), f.readerCalls.toList())
        ui.onNodeWithTag("quest-sequence-groups").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodes(hasText("Buat kelompok") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        f.readyReader = f.readyReader.copy(card = f.readyReader.card.copy(id = "different", title = "Quest pengganti"))
        back()
        ui.waitUntil(5_000) { f.readerCalls.size >= 3 }
        ui.waitForIdle()
        ui.onNodeWithText("Quest pengganti").assertDoesNotExist()
        ui.onNodeWithTag("quest-sequence-groups").assertDoesNotExist()
        assertEquals(0, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
    }

    @Test fun sequentialPreviewOrdersPublicStepsWithoutStartingOrRevealingTheQuestion() {
        val f = launch(TravelerQuestDesignFixture().apply {
            readyReader = readyReader.copy(sequential = true, steps = steps.reversed())
        })
        ready(f)
        ui.onNodeWithTag("quest-sequence").assertIsDisplayed()
        ui.onNodeWithText("1 · ${f.steps.first().title} · Tersedia", substring = true).assertExists()
        ui.onNodeWithText("2 · ${f.steps[1].title} · Terkunci", substring = true).assertExists()
        ui.onNodeWithTag("quest-take").performScrollTo().assertIsEnabled()
        ui.onNodeWithTag("quest-sequence-groups").assertDoesNotExist()
        back()
        ui.onNodeWithTag("quest-catalog").assertExists()
        assertEquals(0, f.activityCalls.get())
        assertEquals(0, f.startCalls.get())
    }

    @Test fun detailRewardPreviewTravelerAvatarsAndCheckpointUseTheFigmaGeometry() {
        val f = launch(); ready(f); ui.onNodeWithText("Pratinjau hadiah").performScrollTo().assertIsDisplayed(); capture("detail-ready-summary")
        ui.onNodeWithText("12 dari 20 kuota tersedia").performScrollTo().assertExists(); ui.onNodeWithTag("quest-take").assertIsEnabled()
        ui.onNodeWithTag("quest-detail").performScrollToNode(hasTestTag("quest-checkpoint-activity-1"))
        ui.onNodeWithTag("quest-checkpoint-spot-${f.spot.id}").assertExists()
        val density = ui.activity.resources.displayMetrics.density
        val stars = ui.onNodeWithTag("checkpoint-stars", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        // Five icons and four gaps round independently: at most 4.5 px accumulated error.
        assertEquals(64f * density, stars.width, 5f); assertEquals(12f * density, stars.height, 1f)
        (0..4).forEach { index -> assertEquals(12f * density, ui.onNodeWithTag("checkpoint-star-$index", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.width, 1f) }
        (1..4).forEach { index ->
            val previous = ui.onNodeWithTag("checkpoint-star-" + (index - 1), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val next = ui.onNodeWithTag("checkpoint-star-$index", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(density, next.left - previous.right, 1f)
        }
        ui.onNodeWithContentDescription("Referensi AI: 4,8, 1200 komentar").assertExists(); capture("detail-ready-checkpoints")
        assertEquals(0, f.activityCalls.get()); ui.onNodeWithTag("quest-checkpoint-spot-${f.spot.id}").performClick()
        ui.onNodeWithTag("spot-gallery-hero").assertIsDisplayed()
        ui.onNodeWithText(f.spot.title).assertExists()
        ui.onNodeWithTag("spot-detail-content").assertExists()
    }
    @Test fun activeDetailUsesBoundProgressAndVerifiedActivityStatusesWithAReadOnlyContinue() {
        val f = launch(); ui.onNodeWithText(f.activeCard.title).performScrollTo().performClick()
        ui.onNodeWithContentDescription("2 dari 4 aktivitas selesai").performScrollTo().assertExists(); capture("detail-active-progress")
        ui.onNodeWithTag("quest-detail").performScrollToNode(hasTestTag("quest-checkpoint-activity-1")); ui.onAllNodesWithText("Selesai").onFirst().assertExists(); capture("detail-active-checkpoints")
        ui.onNodeWithTag("quest-detail").performScrollToNode(hasTestTag("quest-continue"))
        ui.onNodeWithTag("quest-continue").performScrollTo().performClick(); ui.waitUntil(5_000) { f.continueCalls.get() > 0 }
        assertEquals(0, f.startCalls.get()); assertEquals(0, f.activityCalls.get())
    }
    @Test fun quotaLostAfterOpeningDoesNotRetryOrStartProgress() {
        val f = TravelerQuestDesignFixture()
        f.readyReader = f.readyReader.copy(remaining = 1, limit = 5)
        f.admissionFailure = com.floopel.feature.traveler.domain.model.IdentityFailure(409, "QUEST_QUOTA_EXHAUSTED", null)
        launch(f)
        ready(f)
        ui.onNodeWithTag("quest-take").performScrollTo().assertIsEnabled().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("quest-full-catalog").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Kuota penuh").assertIsDisplayed()
        ui.onNodeWithTag("quest-take").assertDoesNotExist()
        ui.onNodeWithTag("quest-full-catalog").performScrollTo().performClick()
        ui.onNodeWithTag("quest-catalog").assertExists()
        ui.onNodeWithTag("quest-full-catalog").assertDoesNotExist()
        assertEquals(1, f.startCalls.get())
        assertEquals(0, f.activityCalls.get())
    }
    @Test fun fullQuotaDisablesAdmissionWithoutHidingTheRewardPreview() {
        val f = TravelerQuestDesignFixture(); f.readyReader = f.readyReader.copy(remaining = 0); launch(f); ready(f)
        ui.onNodeWithTag("quest-take").performScrollTo().assertIsNotEnabled(); ui.onNodeWithText("Pratinjau hadiah").assertExists(); capture("detail-quota-full")
        assertEquals(0, f.startCalls.get())
    }
    @Test fun failedCatalogAndPairedReaderOfferReadRetryWithoutAnEmptyOrSuccessfulPreview() {
        val f = TravelerQuestDesignFixture(); f.catalogFailure = CatalogResult.NetworkError; launch(f)
        ui.onNodeWithText("Belum ada Quest").assertDoesNotExist(); capture("catalog-error")
        f.catalogFailure = null; ui.onNodeWithText("Coba lagi").performClick(); ui.onNodeWithText(f.card.title).assertExists()
        f.readerFailure = CatalogResult.HttpError(503); ready(f)
        ui.onNodeWithTag("quest-reward-preview").assertDoesNotExist(); ui.onNodeWithTag("quest-take").assertDoesNotExist(); capture("detail-read-error")
        f.readerFailure = null; ui.onNodeWithText("Coba lagi").performClick(); ui.onNodeWithTag("quest-reward-preview").assertExists(); assertEquals(0, f.startCalls.get())
    }
    @Test fun largeFontKeepsFilterActionsAndCheckpointNavigationUsable() {
        val f = launch(scale = 2f); capture("catalog-font-200")
        applyPersonalFilter(f); capture("catalog-personal-font-200")
        groupPicker(); capture("catalog-group-font-200")
        back()
        ui.onNodeWithTag("choose-group-quest").assertExists()
        back()
        ui.onNodeWithText("Pribadi").assertExists()
        ui.onNodeWithTag("quest-filter-open").performClick()
        ui.onNodeWithTag("quest-filter-min").performTextInput("0")
        ui.onNodeWithTag("quest-filter-apply").performScrollTo().assertIsDisplayed(); capture("filter-font-200")
        back(); ready(f); ui.onNodeWithTag("quest-detail").performScrollToNode(hasTestTag("quest-checkpoint-activity-1"))
        ui.onNodeWithTag("quest-checkpoint-spot-${f.spot.id}").performScrollTo().assertIsDisplayed(); capture("detail-font-200")
    }
    @Test fun selectedModesRemainLegibleAtIntermediateFontScale() {
        val f = launch(scale = 1.3f); capture("catalog-font-130")
        applyPersonalFilter(f); capture("catalog-personal-font-130")
        groupPicker(); capture("catalog-group-font-130")
    }
    @Test fun retryRepeatsFailedRefreshAndAppendPagesWithCachedRowsIntact() {
        val f = TravelerQuestDesignFixture(); f.totalPages = 2
        f.extraCards = (1..8).map { QuestCatalogItem(f.card.copy(id = "extra-$it", slug = "extra-$it", title = "Quest simulasi $it"), "active", "available", false) }
        launch(f); ready(f); f.catalogFailure = CatalogResult.NetworkError; back()
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText("Coba lagi")); capture("catalog-refresh-error")
        f.catalogFailure = null; ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(5_000) { f.catalogCalls.size >= 3 }; assertEquals(listOf(1, 1), f.catalogCalls.takeLast(2).map { it.second })
        f.catalogFailure = CatalogResult.NetworkError
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText("Quest simulasi 8"))
        ui.waitUntil(5_000) { f.catalogCalls.last().second == 2 }
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText("Coba lagi")); capture("catalog-append-error")
        f.catalogFailure = null; ui.onNodeWithText("Coba lagi").performClick()
        ui.waitUntil(5_000) { f.catalogCalls.count { it.second == 2 } >= 2 }
        assertEquals(listOf(2, 2), f.catalogCalls.takeLast(2).map { it.second }); assertEquals(0, f.startCalls.get())
        ui.onNodeWithTag("quest-catalog").performScrollToNode(hasText(f.card.title)); ui.onNodeWithText(f.card.title).assertExists()
    }
}
