package com.floopel.traveler

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.floopel.feature.traveler.TravelerApp
import com.floopel.feature.traveler.domain.model.CatalogResult
import com.floopel.feature.traveler.testing.VisitOrderFixture
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TravelerVisitOrderTest {
    @get:Rule val locale: org.junit.rules.TestRule = IndonesianLocaleRule()
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val f = VisitOrderFixture()

    private fun await(tag: String) = ui.waitUntil(10_000) {
        ui.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun capture(name: String) {
        val target = requireNotNull(ui.activity.getExternalFilesDir("visit-order-audit"))
        target.resolve("$name.png").outputStream().use {
            check(ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun openPlan(width: Int) {
        val density = Density(ui.activity.resources.displayMetrics.widthPixels.toFloat() / width)
        ui.setContent {
            IndonesianTestContent {
                CompositionLocalProvider(LocalDensity provides density) {
                    TravelerApp(f.runtime, {}, backHandler = { enabled, back -> BackHandler(enabled, back) })
                }
            }
        }
        await("navigation-profile")
        ui.onNodeWithTag("navigation-profile").performClick()
        ui.onNodeWithText("Itinerary saya").performScrollTo().performClick()
        ui.onNodeWithText(f.initial.itinerary.title).performClick()
        await("itinerary-title")
    }

    private fun openEditor(width: Int) {
        openPlan(width)
        ui.onAllNodesWithTag("itinerary-stop").onFirst().performScrollTo().performClick()
        await("stop-editor")
    }

    @Test fun secondVisitRefreshShowsDayOnlyAfterTheWriteAndNeverResubmits() {
        openPlan(400)
        ui.onAllNodesWithTag("itinerary-stop")[1].performScrollTo().performClick()
        await("stop-editor")
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        f.beforeRead = { if (f.calls.isNotEmpty()) release.await() }
        ui.onNode(hasSetTextAction() and hasText("Catatan B")).performScrollTo().performTextReplacement("Draf kedua")
        ui.onNodeWithTag("stop-save").performScrollTo().performClick()
        try {
            await("visit-day-loading")
            ui.onNodeWithTag("write-progress").assertDoesNotExist()
            ui.onNodeWithTag("loading-rows").assertIsDisplayed()
            ui.onNodeWithTag("action-progress", useUnmergedTree = true).assertDoesNotExist()
            assertEquals("Draf kedua", f.base.plan.stops[1].note)
            assertEquals(f.initial.stops.first(), f.base.plan.stops.first())
        } finally { release.complete(Unit) }
        await("itinerary-title")
        ui.onNodeWithTag("visit-day-loading").assertDoesNotExist()
        assertEquals(listOf("PATCH"), f.calls.toList())
    }

    @Test fun cancellingRemovalAndSystemBackPreserveTheUnsubmittedEditor() {
        openEditor(320)
        val note = ui.onNode(hasSetTextAction() and hasText("Catatan A"))
        note.performScrollTo().performTextReplacement("Draf belum disimpan")
        repeat(2) { index ->
            ui.onNodeWithText("Hapus Spot").performScrollTo().performClick()
            await("visit-removal")
            ui.onNodeWithText("Benteng Vredeburg tetap di jadwal.").assertIsDisplayed()
            if (index == 0) ui.onNodeWithTag("visit-remove-cancel").performClick()
            else ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
            await("stop-editor")
            ui.onNode(hasSetTextAction() and hasText("Draf belum disimpan")).assertExists()
            assertEquals(f.initial, f.base.plan)
            assertTrue(f.calls.isEmpty())
        }
    }

    @Test fun copiedDayUsesNewVisitIdsAndCancellingAnEditLeavesBothDaysIntact() {
        f.base.plan = f.initial.copy(itinerary = f.initial.itinerary.copy(days = 1, stops = 2, visibility = "private"),
            dayTitles = emptyMap(), stops = f.initial.stops.take(2))
        val original = f.base.plan.stops
        openPlan(400)
        ui.onNodeWithText("Duplikasi hari").performScrollTo().performClick()
        ui.onNodeWithTag("duplicate-day-confirm").performClick()
        await("copy-open-original")
        ui.onNodeWithTag("copied-visit-new-visit-a").performClick()
        await("stop-save")
        ui.onNodeWithText("Batal").performScrollTo().performClick()
        await("copy-open-original")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("copy-overview")
        ui.onNodeWithTag("copy-review").assertIsEnabled()
        ui.onNodeWithTag("copy-manage").performScrollTo().performClick()
        await("copy-open-original")
        ui.onNodeWithTag("copy-open-original").performScrollTo().performClick()
        await("itinerary-title")
        ui.onNodeWithTag("travel-day-1").assertIsSelected()
        ui.onNodeWithTag("travel-day-2").performScrollTo().performClick()
        ui.onAllNodesWithTag("itinerary-stop")[0].performScrollTo().performClick()
        await("stop-spot-preview")
        ui.onNodeWithTag("stop-save").assertIsEnabled()
        assertEquals(listOf("DUPLICATE 1"), f.calls.toList())
        assertEquals(original, f.base.plan.stops.filter { it.day == 1 })
        assertEquals(original.map { it.copy(id = "new-" + it.id, day = 2) }, f.base.plan.stops.filter { it.day == 2 })
    }

    @Test fun removingLastVisitOffersAddingAPlaceWithoutAnotherMutation() {
        f.base.plan = f.initial.copy(itinerary = f.initial.itinerary.copy(days = 1, stops = 1, visibility = "private"),
            dayTitles = emptyMap(), stops = f.initial.stops.take(1))
        openPlan(400)
        ui.onNodeWithTag("itinerary-stop").performClick()
        await("stop-save")
        ui.onNodeWithText("Hapus Spot").performScrollTo().performClick()
        ui.onNodeWithTag("visit-remove-confirm").performScrollTo().performClick()
        await("travel-add-spot")
        ui.onNodeWithText("Jadwal hari ini kosong.").assertIsDisplayed()
        ui.onNodeWithTag("travel-add-spot").assertIsEnabled()
        assertEquals(listOf("DELETE visit-a"), f.calls.toList())
    }

    @Test fun savingAndRemovingTheCopyOnlyWritesNewVisitIds() {
        val original = f.initial.stops.take(2)
        f.base.plan = f.initial.copy(itinerary = f.initial.itinerary.copy(days = 1, stops = 2, visibility = "private"),
            dayTitles = emptyMap(), stops = original)
        openPlan(400)
        ui.onNodeWithText("Duplikasi hari").performScrollTo().performClick()
        ui.onNodeWithTag("duplicate-day-confirm").performClick()
        await("copy-open-original")
        ui.onNodeWithTag("copied-visit-new-visit-a").performClick()
        await("stop-save")
        ui.onNodeWithText("Tips A").performTextReplacement("Pintu timur")
        ui.onNodeWithTag("visit-arrival").performScrollTo().performClick()
        await("travel-time-clear")
        ui.onNodeWithTag("travel-time-clear").performScrollTo().performClick()
        ui.onNodeWithTag("visit-arrival").assert(hasText("--:--"))
        ui.onNodeWithTag("stop-save").performScrollTo().performClick()
        await("copy-overview")
        ui.onNodeWithTag("copy-manage").assertHasClickAction()
        assertEquals(original.first().copy(id = "new-visit-a", day = 2, tips = "Pintu timur", arriveTime = ""),
            f.base.plan.stops.single { it.id == "new-visit-a" })
        assertEquals(original, f.base.plan.stops.filter { it.day == 1 })
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasTestTag("copy-remove") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithTag("copy-remove").performScrollTo().assertIsEnabled().performClick()
        await("travel-remove-confirm")
        val drop = hasText("Hapus juga 2 Spot") and isSelectable()
        ui.onNode(drop).performScrollTo().performClick()
        ui.onNode(drop).assertIsSelected()
        ui.onNodeWithTag("travel-remove-confirm").assertIsEnabled().performClick()
        await("itinerary-title")
        assertEquals(original, f.base.plan.stops)
        assertEquals(listOf("DELETE new-visit-a", "DELETE new-visit-b"), f.calls.filter { it.startsWith("DELETE") })
        assertEquals(1, f.calls.count { it == "PATCH" })
    }

    @Test fun removingARepeatFromOrderDeletesOnlyTheConfirmedVisit() {
        val first = f.initial.stops.first()
        val repeat = f.initial.stops[1].copy(spotId = first.spotId, label = first.label)
        f.base.plan = f.initial.copy(stops = listOf(first, repeat, f.initial.stops.last()))
        openPlan(400)
        ui.onNodeWithText("Atur urutan").performScrollTo().performClick()
        await("itinerary-order")
        ui.onNodeWithTag("order-remove-visit-b").performScrollTo().performClick()
        await("visit-removal")
        ui.onNodeWithText("12.30", substring = true).assertIsDisplayed()
        assertTrue(f.calls.isEmpty())
        ui.onNodeWithTag("visit-remove-confirm").performClick()
        ui.waitUntil(8_000) { f.base.plan.stops.size == 2 }
        await("itinerary-title")
        assertEquals(listOf("DELETE visit-b"), f.calls.toList())
        assertEquals(listOf(first, f.initial.stops.last()), f.base.plan.stops)
    }

    @Test fun visibleOrderActionsKeepChangesLocalUntilConfirmed() {
        openPlan(320)
        ui.onNodeWithText("Atur urutan").performScrollTo().performClick()
        await("itinerary-order")
        ui.onNodeWithTag("order-duplicate-0").performScrollTo().performClick()
        await("duplicate-day-confirm")
        ui.onNodeWithTag("duplicate-day-cancel").performScrollTo().performClick()
        ui.waitUntil(5_000) { ui.onAllNodesWithTag("duplicate-day-confirm").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithTag("order-move-visit-b").performScrollTo().performClick()
        await("itinerary-order-review")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("itinerary-order")
        ui.onNodeWithTag("order-move-visit-a").performScrollTo().performClick()
        ui.onNodeWithText("Turun satu posisi").performClick()
        await("itinerary-order-review")
        assertTrue(f.calls.isEmpty())
        assertEquals(f.initial.stops, f.base.plan.stops)
    }

    private fun reverseOnFirstDay() {
        ui.onNodeWithText("Atur urutan").performScrollTo().performClick()
        await("itinerary-order")
        ui.onNodeWithTag("travel-drag-0-1").performScrollTo().performClick()
        ui.onNodeWithText("Naik satu posisi").performClick()
        await("itinerary-order-review")
        assertTrue(f.calls.isEmpty())
    }

    @Test fun undoAndRestoreClockDoNotWriteOrReorderOtherDays() {
        openPlan(320)
        reverseOnFirstDay()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("itinerary-order")
        ui.onNodeWithTag("itinerary-order-save").assertDoesNotExist()
        ui.onNodeWithTag("travel-drag-0-1").performScrollTo().performClick()
        ui.onNodeWithText("Naik satu posisi").performClick()
        await("order-restore-clock")
        ui.onNodeWithTag("order-restore-clock").performScrollTo().performClick()
        await("itinerary-title")
        assertTrue(f.calls.isEmpty())
        assertEquals(f.initial, f.base.plan)
    }

    @Test fun editArrivalFromClockReviewOpensTheExactSavedVisitWithoutWritingTheOrder() {
        openPlan(400)
        reverseOnFirstDay()
        ui.onNodeWithTag("order-change-time").performScrollTo().performClick()
        await("stop-editor")
        ui.onNodeWithTag("stop-spot-preview").assert(hasText(f.initial.stops[1].label, substring = true))
        assertTrue(f.calls.isEmpty())
        assertEquals(f.initial, f.base.plan)
    }

    @Test fun orderScreenAllowsMovingWithoutDraggingAndRequiresExplicitSave() {
        openPlan(320)
        ui.onNodeWithText("Atur urutan").performScrollTo().performClick()
        await("itinerary-order")
        ui.onNodeWithTag("travel-drag-0-1").performScrollTo().performClick()
        ui.onNodeWithText("Naik satu posisi").performClick()
        await("itinerary-order-save")
        ui.onNodeWithTag("order-remove-visit-a").assertDoesNotExist()
        assertTrue(f.calls.isEmpty())
        ui.onNodeWithTag("itinerary-order-save").performScrollTo().performClick()
        ui.waitUntil(8_000) { f.calls.isNotEmpty() }
        ui.waitForIdle()
        assertEquals(listOf("PUT"), f.calls.toList())
        assertEquals(listOf("visit-b", "visit-a", "visit-c"), f.base.plan.stops.map { it.id })
        assertEquals(f.initial.stops[1].arriveTime, f.base.plan.stops.first().arriveTime)
        await("order-saved")
        ui.onNodeWithTag("order-again").performScrollTo().assertIsEnabled().performClick()
        await("itinerary-order")
        ui.onNodeWithTag("itinerary-order-save").assertDoesNotExist()
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    private fun edit(width: Int = 320) {
        openEditor(width)
        openPositions()
    }

    private fun openPositions() {
        ui.onNodeWithTag("stop-position").performScrollTo().assertIsEnabled().performClick()
        await("visit-positions")
    }

    private fun drop(target: String, cancelDrag: Boolean = false) {
        val handle = ui.onNodeWithTag("travel-drag-0-0")
        val origin = handle.fetchSemanticsNode().boundsInRoot
        val to = ui.onNodeWithTag(target).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center
        handle.performTouchInput {
            down(center)
            moveTo(center + (to - origin.center) * .3f)
            moveTo(to - origin.topLeft)
            if (cancelDrag) cancel() else up()
        }
        ui.waitForIdle()
    }

    private fun save() {
        assertTrue(f.calls.isEmpty())
        ui.onNodeWithTag("stop-save").performScrollTo().assertIsEnabled().performClick()
        await("itinerary-title")
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    private fun checkNoteFields(visibility: String?, width: Int) {
        val plan = f.initial.copy(itinerary = f.initial.itinerary.copy(visibility = visibility))
        f.base.plan = plan
        openEditor(width)
        ui.onNodeWithText("Jam tiba").assertIsDisplayed()
        ui.onNodeWithText("Hapus jam").assertHasClickAction()
        val privateDraft = visibility == "private"
        val note = if (privateDraft) "Catatan pribadi" else "Catatan"
        ui.onNodeWithContentDescription(note).assert(hasSetTextAction()).assertTextContains("Catatan A")
        ui.onNodeWithContentDescription("Tips kunjungan").assert(hasSetTextAction()).assertTextContains("Tips A")
        ui.onNodeWithContentDescription("Catatan perjalanan").assert(hasSetTextAction()).assertTextContains("Jalan kaki")
        capture("visit-labels-$visibility-$width")
        ui.onNodeWithTag("stop-position").performScrollTo().assertIsEnabled()
        ui.onNodeWithText("Catatan perjalanan menjelaskan cara menuju Spot berikutnya.", substring = true).assertIsDisplayed()
        val explanation = ui.onNodeWithText("Catatan dan tips tidak otomatis dibagikan.", substring = true)
        if (privateDraft) {
            explanation.assertIsDisplayed()
        } else {
            ui.onNodeWithContentDescription("Catatan pribadi").assertDoesNotExist()
            explanation.assertDoesNotExist()
        }
        capture("visit-help-$visibility-$width")
        ui.onNodeWithContentDescription("Kembali").performClick()
        await("itinerary-title")
        ui.onNodeWithTag("itinerary-summary").assertTextEquals("3 hari · 3 tempat")
        val label = ui.onNodeWithTag("itinerary-visibility")
        when (visibility) {
            "private" -> label.assertTextEquals("Draf privat")
            "public" -> label.assertTextEquals("Publik")
            "unlisted" -> label.assertTextEquals("Tautan pribadi")
            else -> label.assertDoesNotExist()
        }
        val inlineNote = ui.onNodeWithText("Catatan A", substring = true)
        if (privateDraft) inlineNote.assertExists() else inlineNote.assertDoesNotExist()
        assertEquals(plan, f.base.plan)
        assertTrue(f.calls.isEmpty())
    }

    @Test fun privateDraftExplainsDefaultsAndKeepsAllThreeNoteFieldsSeparate() = checkNoteFields("private", 320)
    @Test fun publishedVisitsDoNotClaimTheirContentsArePrivate() = checkNoteFields("public", 400)
    @Test fun unlistedVisitsDoNotClaimTheirContentsArePrivate() = checkNoteFields("unlisted", 320)
    @Test fun missingDistributionInformationDoesNotImplyPrivacy() = checkNoteFields(null, 400)

    @Test fun readingSpotAndReturningPreservesUnsavedVisitButLeavingEditorDiscardsIt() {
        f.base.plan = f.initial.copy(itinerary = f.initial.itinerary.copy(visibility = "private"))
        openEditor(400)
        val draft = "Catatan sementara"
        ui.onNodeWithContentDescription("Catatan pribadi").performScrollTo().performTextReplacement(draft)
        ui.onNodeWithTag("stop-spot-preview").performScrollTo().assertHasClickAction().performClick()
        await("spot-detail-content")
        ui.onNodeWithText("Taman Sari").assertExists()
        ui.onNodeWithText(draft).assertDoesNotExist()
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("stop-editor")
        ui.onNodeWithContentDescription("Catatan pribadi").assertTextContains(draft)
        ui.onNodeWithContentDescription("Tips kunjungan").assertTextContains("Tips A")
        ui.onNodeWithContentDescription("Catatan perjalanan").assertTextContains("Jalan kaki")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("itinerary-title")
        ui.onAllNodesWithTag("itinerary-stop").onFirst().performScrollTo().performClick()
        await("stop-editor")
        ui.onNodeWithContentDescription("Catatan pribadi").assertTextContains("Catatan A")
        assertTrue(f.calls.isEmpty())
    }

    @Test fun dragWithinDayKeepsTimeAndZeroMinutes() {
        edit()
        capture("positions-320")
        drop("visit-target-0-1")
        await("stop-editor")
        ui.onNodeWithTag("stop-spot-preview").performScrollTo()
        ui.onNodeWithText("Hari 1 · Urutan 2").assertIsDisplayed()
        capture("move-draft-320")
        save()
        assertEquals(f.initial.stops.first().copy(position = 1), f.base.plan.stops[1])
        assertEquals(f.initial.stops[1].copy(position = 0), f.base.plan.stops[0])
        ui.onAllNodesWithTag("itinerary-stop").onFirst().performScrollTo()
        capture("move-saved-320")
    }

    @Test fun repeatedVisitsOnTheSameDayRemainSelectableByPosition() {
        val first = f.initial.stops.first()
        val second = f.initial.stops[1].copy(spotId = first.spotId, label = first.label)
        f.base.plan = f.initial.copy(itinerary = f.initial.itinerary.copy(days = 1, stops = 2),
            stops = listOf(first, second), dayTitles = emptyMap())
        edit()
        ui.onNodeWithText("Spot sudah ada di hari ini.").assertDoesNotExist()
        ui.onNodeWithTag("visit-target-0-0").assertIsSelected().assertIsEnabled()
        ui.onNodeWithTag("visit-target-0-1").assertIsEnabled()
        capture("repeated-320")
        drop("visit-target-0-1")
        await("stop-editor")
        openPositions()
        ui.onNodeWithTag("visit-target-0-1").assertIsSelected()
        capture("repeated-moved-320")
        ui.onNodeWithTag("visit-position-cancel").performScrollTo().performClick()
        save()
        assertEquals(listOf(second.copy(position = 0), first.copy(position = 1)), f.base.plan.stops)
    }

    @Test fun crossDayDragInsertsBeforeExistingVisit() {
        edit(400)
        capture("positions-400")
        drop("visit-target-1-0")
        await("stop-editor")
        openPositions()
        ui.onNodeWithTag("visit-target-1-0").assertIsSelected()
        capture("cross-day-draft-400")
        ui.onNodeWithTag("visit-position-cancel").performScrollTo().performClick()
        save()
        assertEquals(f.initial.stops.first().copy(day = 2), f.base.plan.stops[1])
        assertEquals(f.initial.stops.last().copy(position = 1), f.base.plan.stops.last())
    }

    @Test fun accessibleActionsAndEmptyDayWorkWithoutDragging() {
        edit()
        val handle = ui.onNodeWithTag("travel-drag-0-0")
        val actions = handle.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        ui.runOnIdle { assertTrue(actions.single().action()) }
        await("stop-editor")
        openPositions()
        ui.onNodeWithTag("visit-target-0-1").assertIsSelected()
        ui.onNodeWithTag("visit-end-1").performScrollTo().performClick()
        await("stop-editor")
        openPositions()
        ui.onNodeWithTag("visit-target-1-1").assertIsSelected()
        ui.onNodeWithTag("visit-end-2").performScrollTo().assertHasClickAction()
        capture("empty-destination-320")
        ui.onNodeWithTag("visit-end-2").performClick()
        save()
        assertEquals(f.initial.stops.first().copy(day = 3), f.base.plan.stops.last())
    }

    @Test fun cancelledGestureAndBackLeaveOriginalItineraryUnchanged() {
        edit()
        drop("visit-target-1-0", cancelDrag = true)
        ui.onNodeWithTag("visit-target-0-0").assertIsSelected()
        ui.onNodeWithTag("visit-position-cancel").performScrollTo().performClick()
        await("stop-editor")
        ui.onNodeWithText("Hari 1 · Urutan 1").assertExists()
        openPositions()
        ui.onNodeWithTag("visit-target-1-0").performClick()
        await("stop-editor")
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        await("itinerary-title")
        assertTrue(f.calls.isEmpty())
        assertEquals(f.initial, f.base.plan)
    }

    @Test fun conflictStaysInEditorAndNeverPatchesAnOccupiedPosition() {
        f.putFailure = CatalogResult.HttpError(409)
        edit()
        ui.onNodeWithTag("visit-target-0-1").performClick()
        ui.onNodeWithTag("stop-save").performScrollTo().performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("Coba lagi").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("stop-editor").assertExists()
        capture("order-conflict-320")
        assertEquals(listOf("PUT"), f.calls.toList())
        assertEquals(f.initial, f.base.plan)
    }
}
