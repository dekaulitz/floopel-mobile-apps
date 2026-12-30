package com.floopel.feature.traveler.presentation.quest

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*

internal data class QuestActivityContext(val running: QuestRunning, val question: QuestQuestion, val ordinal: Int)

/** Resume only an unambiguous step in the freshly loaded owner revision. */
internal fun QuestRunning.resumeStep(): String? {
    if (status != "active" || executionStatus != "available" || completed !in 0 until total ||
        steps.size != total || steps.values.count { it == "completed" } != completed) return null
    return steps.entries.singleOrNull { it.value == "available" }?.key?.takeIf(String::isNotBlank)
}

/** Context is optional; an old reader/catalog entry cannot attach a Spot to another participation. */
internal fun TravelerState.activityContext(): QuestActivityContext? {
    if (route.destination != Destination.QUEST_ACTIVITY) return null
    val active = identity.running?.takeIf { it.id == route.extra } ?: return null
    val question = identity.question?.takeIf { it.id == route.id && it.participationId == active.id } ?: return null
    val index = active.steps.keys.indexOf(question.id)
    if (index < 0 || active.total <= 0 || index >= active.total) return null
    if (question.ordinal != null && question.ordinal !in 1..active.total) return null
    return QuestActivityContext(active, question, question.ordinal ?: index + 1)
}

internal fun TravelerState.completedQuest(): QuestRunning? = identity.running?.takeIf { running ->
    identity.completed && running.status == "completed" && when (route.destination) {
        Destination.QUEST_PROGRESS -> route.id == running.id
        Destination.QUEST_ACTIVITY -> route.extra == running.id && (running.steps.isEmpty() || route.id in running.steps) &&
            identity.question?.let { it.id == route.id && it.participationId == running.id } == true
        else -> false
    }
}

private fun TravelerState.matchingReceipt(running: QuestRunning): QuestCompletionReward? = identity.completionReward?.takeIf {
    it.participationId == running.id && (it.activityId in running.steps || running.steps.isEmpty() && identity.question?.let { q ->
        q.participationId == running.id && q.id == it.activityId } == true) &&
        (route.destination != Destination.QUEST_ACTIVITY || it.activityId == route.id)
}

internal fun TravelerState.revokedReceipt(running: QuestRunning): QuestCompletionReward? =
    matchingReceipt(running)?.takeIf { receipt ->
        receipt.completionId.isNotBlank() && identity.passport?.completions?.any {
            it.id == receipt.completionId && it.rewardStatus == "revoked"
        } == true
    }

internal fun TravelerState.rewardRevoked(running: QuestRunning) = revokedReceipt(running) != null

/** A stale active entry is positive evidence of a mismatch. A missing receipt alone is not. */
internal fun TravelerState.rewardNeedsSync(running: QuestRunning): Boolean =
    running.status == "completed" && matchingReceipt(running) == null &&
        identity.passport?.running?.any { it.id == running.id && it.status == "active" } == true

internal fun TravelerState.confirmedReward(running: QuestRunning): QuestCompletionReward? =
    matchingReceipt(running)?.takeIf { it.granted && it.xp >= 0 && !rewardRevoked(running) }

internal fun TravelerState.pausedParticipation(): QuestRunning? = identity.running?.takeIf {
    it.status == "active" && it.executionStatus == "suspended" && when (route.destination) {
        Destination.QUEST_PROGRESS -> route.id == it.id
        Destination.QUEST_ACTIVITY -> route.extra == it.id
        else -> false
    }
}

internal fun TravelerState.expiredParticipation() = identity.running?.let {
    it.status == "expired" && when (route.destination) {
        Destination.QUEST_PROGRESS -> it.id == route.id
        Destination.QUEST_ACTIVITY -> it.id == route.extra
        else -> false
    }
} == true

internal fun TravelerState.questActivityWrite(): ForegroundWrite? {
    if (!identity.busy || route.destination != Destination.QUEST_ACTIVITY) return null
    val question = identity.question ?: return null
    if (route.id != question.id || route.extra != question.participationId || route.extra != identity.running?.id) return null
    return when (question.kind) {
        QuestActivityKind.GPS if identity.gpsSubmissionPending -> ForegroundWrite.CHECK_PROOF
        QuestActivityKind.GPS if identity.gpsCollecting -> ForegroundWrite.START_PROOF
        QuestActivityKind.QUESTION if identity.submittedAnswer != null && identity.answerOutcome == null -> ForegroundWrite.CHECK_ANSWER
        else -> null
    }
}
