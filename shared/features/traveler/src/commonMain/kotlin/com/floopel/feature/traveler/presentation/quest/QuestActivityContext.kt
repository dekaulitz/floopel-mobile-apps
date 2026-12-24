package com.floopel.feature.traveler.presentation.quest

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.*

internal data class QuestActivityContext(val running: QuestRunning, val question: QuestQuestion, val ordinal: Int)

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

internal fun TravelerState.confirmedReward(running: QuestRunning): QuestCompletionReward? = identity.completionReward?.takeIf {
    it.participationId == running.id && (it.activityId in running.steps || running.steps.isEmpty() && identity.question?.let { q ->
        q.participationId == running.id && q.id == it.activityId } == true) && it.granted && it.xp >= 0 &&
        (route.destination != Destination.QUEST_ACTIVITY || it.activityId == route.id)
}
