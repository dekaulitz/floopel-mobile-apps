package com.floopel.feature.traveler.presentation.quest

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.presentation.ReadState

internal data class QuestFilterDraft(val minimum: String = "", val maximum: String = "", val location: LocationReference? = null, val personal: Boolean = false) {
    val valid get() = (minimum.isBlank() || minimum.all { it in '0'..'9' } && minimum.toIntOrNull() != null) &&
        (maximum.isBlank() || maximum.all { it in '0'..'9' } && maximum.toIntOrNull() != null) &&
        (minimum.toIntOrNull() == null || maximum.toIntOrNull() == null || minimum.toInt() <= maximum.toInt())
}
internal data class QuestBrowseState(val scope: String? = null, val taken: Boolean = false,
    val filter: QuestDiscoveryFilter = QuestDiscoveryFilter(), val revision: Long = 0, val requestedPage: Int = 1,
    val activities: Map<String, KnownQuestActivities> = emptyMap(),
    val takenRows: ReadState<List<QuestRunning>> = ReadState(), val draft: QuestFilterDraft? = null,
    val pickerOpen: Boolean = false, val pickerQuery: String = "", val pickerRows: ReadState<List<CatalogEntry>> = ReadState())

/** Optional details for older catalogue responses. The server alone filters Check-in results. */
internal data class KnownQuestActivities(val slug: String, val count: Int, val gps: Boolean, val questionsOnly: Boolean)

internal fun QuestBrowseState.withActivities(reader: QuestReader): QuestBrowseState {
    val card = reader.card
    val facts = if (reader.steps.isEmpty() || reader.steps.size != card.activityCount ||
        reader.steps.any { it.kind != "gps" && it.kind != "question" }) null
    else KnownQuestActivities(card.slug, card.activityCount, reader.steps.any { it.kind == "gps" },
        reader.steps.all { it.kind == "question" })
    return copy(activities = if (facts == null) activities - card.id else activities + (card.id to facts))
}

internal fun QuestBrowseState.known(card: QuestCard) =
    activities[card.id]?.takeIf { it.slug == card.slug && it.count == card.activityCount }

internal fun QuestReader.boundOwner() = owner?.takeIf { it.questId == card.id }
internal fun QuestReader.canTake(identity: TravelerIdentityView) = identity.signedIn && identity.executionConfigured && !identity.busy &&
    boundOwner()?.status == "not_completed" && card.mode == "personal" && availability == "active" && executionStatus == "available" && remaining != 0
/** Only a public, complete sequence can preview the order before admission. Never infer live progress. */
internal fun QuestReader.admissionSequence(): List<QuestStep>? {
    val current = boundOwner() ?: return null
    if (!sequential || current.status != "not_completed" || current.participation != null ||
        availability != "active" || executionStatus != "available" || remaining == 0 ||
        card.mode !in setOf("personal", "group") || steps.size < 2 || steps.size != card.activityCount ||
        steps.any { it.status != null || it.title.isBlank() || it.id.isBlank() || it.kind !in setOf("question", "gps") } ||
        steps.distinctBy { it.id }.size != steps.size) return null
    val ordered = steps.sortedBy { it.ordinal }
    return ordered.takeIf { it.indices.all { index -> ordered[index].ordinal == index + 1 } }
}

internal fun QuestRunning.validProgress() = total > 0 && completed in 0..total
