package com.floopel.feature.traveler.presentation.quest

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*
import kotlin.test.*

class QuestActivityContextTest {
    private val running = QuestRunning("participation", "Owner Quest", "active", 1, 2,
        linkedMapOf("first" to "completed", "second" to "available"))
    private fun state() = TravelerState(stack = listOf(TravelerRoute(Destination.QUEST_ACTIVITY, "second", "participation")),
        identity = TravelerIdentityView(signedIn = true, running = running,
            question = QuestQuestion("second", "Current step", QuestActivityKind.GPS, "", emptyList(), null, "participation", "spot")))
    @Test fun resumeOnlyTheSingleAvailableStepOfTheCurrentRevision() {
        assertEquals("second", running.resumeStep())
        assertEquals("only", running.copy(completed = 0, total = 1, steps = mapOf("only" to "available")).resumeStep())
        assertNull(running.copy(executionStatus = "suspended").resumeStep())
        assertNull(running.copy(status = "expired").resumeStep())
        assertNull(running.copy(status = "completed").resumeStep())
        assertNull(running.copy(steps = mapOf("first" to "completed", "second" to "locked")).resumeStep())
        assertNull(running.copy(completed = 0, steps = mapOf("a" to "available", "b" to "available")).resumeStep())
        assertNull(running.copy(steps = mapOf("a" to "available")).resumeStep())
        assertNull(running.copy(steps = mapOf("first" to "completed", " " to "available")).resumeStep())
    }

    @Test fun progressAndSpotAreBoundToTheCurrentStepAndParticipation() {
        val context = assertNotNull(state().activityContext())
        assertEquals(2, context.ordinal); assertEquals("spot", context.question.spotId)
        assertEquals(1, state().copy(identity = state().identity.copy(question = state().identity.question?.copy(ordinal = 1))).activityContext()?.ordinal)
        assertNull(state().copy(stack = listOf(TravelerRoute(Destination.QUEST_ACTIVITY, "first", "participation"))).activityContext())
        assertNull(state().copy(identity = state().identity.copy(question = state().identity.question?.copy(participationId = "foreign"))).activityContext())
        assertNull(state().copy(identity = state().identity.copy(running = running.copy(total = 0))).activityContext())
    }
    @Test fun absentContextDoesNotInferASpotFromAnUnrelatedCachedQuest() {
        assertNull(state().copy(identity = state().identity.copy(question = null)).activityContext())
        assertNull(state().copy(identity = state().identity.copy(question = state().identity.question?.copy(participationId = null))).activityContext())
    }
    @Test fun passportRestoreWithoutReceiptKeepsCompletionNeutralDespiteRewardPreviewAndTotalXp() {
        val complete = state().copy(stack = listOf(TravelerRoute(Destination.QUEST_PROGRESS, running.id)),
            identity = state().identity.copy(completed = true, running = running.copy(status = "completed", completed = 2),
                passport = TravelerPassport(9999, 10, "Explorer", listOf(TravelerPassportBadge("existing", "Existing badge", null)), emptyList())))
        val owned = assertNotNull(complete.completedQuest())
        assertNull(complete.confirmedReward(owned))
    }
    @Test fun staleRevokedAndForeignReceiptsAreNotCelebrated() {
        val complete = state().copy(identity = state().identity.copy(completed = true, running = running.copy(status = "completed", completed = 2)))
        val receipt = QuestCompletionReward("completion", running.id, "second", true, 37, "none", null)
        val owned = assertNotNull(complete.completedQuest())
        assertEquals(37L, complete.copy(identity = complete.identity.copy(completionReward = receipt)).confirmedReward(owned)?.xp)
        for (other in listOf(receipt.copy(participationId = "foreign"), receipt.copy(activityId = "first"), receipt.copy(granted = false)))
            assertNull(complete.copy(identity = complete.identity.copy(completionReward = other)).confirmedReward(owned))
    }
}
