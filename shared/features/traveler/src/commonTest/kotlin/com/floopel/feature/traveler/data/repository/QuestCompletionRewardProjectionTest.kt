package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.data.dto.*
import com.floopel.feature.traveler.feature.auth.*
import kotlin.test.*

class QuestCompletionRewardProjectionTest {
    private val owner = QuestParticipation("owner", "completed", "Quest", "revision", "available", 1, 1,
        listOf(QuestActivityProgress("step", "completed")))
    private val content = QuestActivityContent(QuestActivitySummary("step", "Visit", "question", 1), "", emptyList(), "text", null)
    private val receipt = QuestCompletionReceipt("completion", "2026-11-15T00:00:00Z",
        QuestRewardGrant("grant", "completion", "granted", 37, "badge", "granted"),
        PassportBadge("badge", "trail", "Actual badge", PassportBadgeImage("https://fixture.invalid/badge.png")))
    private fun state() = SessionView(participation = owner, activity = content,
        submittedAnswer = SubmittedQuestAnswer("owner", "step", "fixture answer"),
        answerResult = QuestAnswerResult("correct", null, owner, receipt))
    @Test fun projectionKeepsOnlyActualGrantedAmountAndMatchingBadgeArtwork() {
        val reward = assertNotNull(state().completionReward())
        assertEquals(37L, reward.xp); assertEquals("owner", reward.participationId); assertEquals("step", reward.activityId)
        assertEquals("Actual badge", reward.badge?.name); assertTrue(reward.granted)
        val wrongBadge = receipt.copy(badge = PassportBadge("other-badge", "other", "Foreign badge"))
        assertNull(state().copy(answerResult = QuestAnswerResult("correct", null, owner, wrongBadge)).completionReward()?.badge)
    }
    @Test fun anotherParticipationActivityAndFreshReadCannotReuseAnOldReceipt() {
        assertNull(state().copy(participation = owner.copy(id = "other")).completionReward())
        assertNull(state().copy(submittedAnswer = SubmittedQuestAnswer("owner", "other-step", "fixture answer")).completionReward())
        assertNull(state().copy(answerResult = null, submittedAnswer = null).completionReward())
        assertNull(state().copy(participation = owner.copy(status = "active")).completionReward())
        assertNull(state().copy(answerResult = state().answerResult?.copy(outcome = "incorrect")).completionReward())
    }
    @Test fun gpsReceiptHasTheSameAttributionAndRevokedGrantIsNeverReportedAsGranted() {
        val proof = QuestProofResult(QuestProofAttempt("attempt", "verified", "proof", "step"), owner, receipt)
        val value = state().copy(answerResult = null, submittedAnswer = null, gpsResult = proof,
            gpsReceiptOwner = GpsReceiptOwner("owner", "step", "proof"))
        assertEquals(37L, value.completionReward()?.xp)
        assertNull(value.copy(gpsResult = proof.copy(attempt = proof.attempt.copy(activityId = "other-step"))).completionReward())
        assertNull(value.copy(gpsResult = proof.copy(participation = owner.copy(id = "foreign"))).completionReward())
        assertNull(value.copy(gpsResult = proof.copy(attempt = proof.attempt.copy(status = "rejected"))).completionReward())
        assertNull(value.copy(gpsReceiptOwner = GpsReceiptOwner("foreign", "step", "proof")).completionReward())
        assertNull(value.copy(gpsReceiptOwner = GpsReceiptOwner("owner", "step", "other-proof")).completionReward())
        assertFalse(assertNotNull(value.copy(gpsResult = proof.copy(completion = receipt.copy(grant = receipt.grant.copy(status = "revoked")))).completionReward()).granted)
    }
    @Test fun aLeanMutationProjectionStillUsesItsBoundCurrentActivityWithoutInventingProgress() {
        val lean = owner.copy(activities = emptyList())
        val value = state().copy(participation = lean, answerResult = QuestAnswerResult("correct", null, lean, receipt))
        assertEquals(37L, value.completionReward()?.xp)
    }
}
