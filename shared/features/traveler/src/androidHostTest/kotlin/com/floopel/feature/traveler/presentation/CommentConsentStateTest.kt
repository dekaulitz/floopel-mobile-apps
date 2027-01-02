package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.data.repository.CommentFixture
import com.floopel.feature.traveler.domain.model.CommentTarget
import com.floopel.feature.traveler.domain.repository.TravelerCommentRepository
import com.floopel.feature.traveler.testing.TravelerFigmaFixture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class CommentConsentStateTest {
    @Test fun failedReadBeforeCreateAllowsExplicitRetryOfTheSameDraft() = discussion { native, model ->
        native.servedVersion = "3.0" // Different from the pending edition, so the read must fail closed.
        model.sendSpotComment()
        model.state.first { !it.busy }
        advanceUntilIdle()
        assertTrue(native.writes.isEmpty())
        val failed = model.state.value
        assertEquals(502, failed.spotContent.comments.writeFailure?.status)
        assertFalse(failed.unknownOutcome)
        assertFalse(failed.spotContent.comments.awaitingConfirmation)
        native.pending = false
        model.loadSpotComments()
        advanceUntilIdle()
        assertEquals("Hello", model.state.value.spotContent.comments.draft)
        assertTrue(model.state.value.spotContent.comments.canSubmit)
        assertTrue(native.writes.isEmpty())
        model.sendSpotComment()
        model.state.first { !it.busy }
        advanceUntilIdle()
        assertEquals(1, native.writes.size)
        assertEquals("", model.state.value.spotContent.comments.draft)
        assertNull(model.state.value.spotContent.comments.writeFailure)
    }

    @Test fun newlyRequiredConsentOpensOneReviewAndReturnsToTheUnsentDraft() = discussion { native, model ->
        val original = model.state.value.stack
        model.sendSpotComment()
        model.sendSpotComment()
        model.state.first { !it.busy }
        advanceUntilIdle()
        val review = model.state.value
        assertEquals(original + TravelerRoute(Destination.LEGAL), review.stack)
        assertNull(review.writeFailure)
        assertNull(review.spotContent.comments.writeFailure)
        assertFalse(review.unknownOutcome)
        native.pending = false
        model.back()
        advanceUntilIdle()
        val returned = model.state.value
        assertEquals(original, returned.stack)
        assertTrue(returned.spotContent.comments.canSubmit)
        assertEquals("Hello", returned.spotContent.comments.draft)
        assertTrue(native.writes.isEmpty())
    }

    @Test fun onlyAConsentConflictFromTheServerMayOpenReview() = discussion { native, model ->
        native.pending = false
        native.createConflict = "CONFLICT"
        model.sendSpotComment()
        model.state.first { !it.busy }
        advanceUntilIdle()
        assertEquals(Destination.DETAIL, model.state.value.route.destination)
        assertEquals(409, model.state.value.spotContent.comments.writeFailure?.status)
        assertEquals(1, native.writes.size)

        native.createConflict = "LEGAL_CONSENT_REQUIRED"
        model.sendSpotComment()
        model.state.first { !it.busy }
        advanceUntilIdle()
        assertEquals(Destination.LEGAL, model.state.value.route.destination)
        model.back()
        advanceUntilIdle()
        assertNull(model.state.value.spotContent.comments.writeFailure)
        assertEquals("Hello", model.state.value.spotContent.comments.draft)
        assertEquals(2, native.writes.size)
    }

    // The reader's initial check succeeds. Use the runtime gate for the check immediately before POST.
    private fun discussion(test: suspend TestScope.(CommentFixture, TravelerViewModel) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val native = CommentFixture()
        val store = ViewModelStore()
        try {
            native.runtime.identity.login("first@example.invalid", "fixture")
            val f = TravelerFigmaFixture()
            val r = f.runtime
            val comments = object : TravelerCommentRepository by requireNotNull(r.comments) {
                override suspend fun create(target: CommentTarget, id: String, body: String, parentId: String?) =
                    native.comments.create(target, id, body, parentId)
            }
            val runtime = TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, r.trips, r.notifications,
                r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey,
                r.startup, comments = comments)
            val model = TravelerViewModel(runtime, worker = dispatcher)
            store.put("comments", model)
            advanceUntilIdle()
            model.openEntry(f.spot)
            advanceUntilIdle()
            model.openSpotComments()
            advanceUntilIdle()
            model.spotCommentDraft("Hello")
            native.pending = true
            test(native, model)
        } finally {
            store.clear()
            native.runtime.close()
            Dispatchers.resetMain()
        }
    }
}
