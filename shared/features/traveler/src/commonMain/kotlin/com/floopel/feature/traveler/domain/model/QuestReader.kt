package com.floopel.feature.traveler.domain.model

import kotlin.time.Instant

data class QuestCoverVariant(val url: String, val expiresAt: Instant?) {
    fun availableAt(time: Instant) = expiresAt == null || expiresAt > time
}

/** Presentation-independent projections; no transport DTO or credential reaches a screen. */
data class QuestCard(val id: String, val slug: String, val title: String, val xp: Long?,
    val badgeUrl: String?, val activityCount: Int, val locations: List<LocationReference>, val mode: String,
    val badgeName: String? = null, val covers: List<QuestCoverVariant> = emptyList(),
    val groupSizeLimit: Int? = null)

data class QuestCatalogItem(val card: QuestCard, val availability: String, val executionStatus: String, val isTaken: Boolean?,
    val hasGps: Boolean? = null, val description: String? = null, val questionCount: Int? = null,
) {
    val id get() = card.id
    val questionsOnly: Boolean get() = hasGps != true && card.activityCount > 0 && questionCount == card.activityCount
}
data class QuestCatalogPage(val items: List<QuestCatalogItem>, val page: Int, val totalPages: Int, val total: Int? = null)
/** Owner facts are bound to the reader's stable Quest ID, never inferred from a title. */
data class QuestReaderOwner(val questId: String, val status: String, val participation: QuestRunning?)
data class QuestStep(val id: String, val title: String, val kind: String, val ordinal: Int,
    val spotId: String? = null, val status: String? = null)
data class QuestReader(val card: QuestCard, val description: String, val instructions: String,
    val badgeName: String?, val remaining: Int?, val limit: Int?, val availability: String,
    val executionStatus: String, val steps: List<QuestStep>, val travelers: List<String>,
    val travelerPreviews: List<QuestTravelerPreview> = emptyList(), val owner: QuestReaderOwner? = null,
    val startsAt: Instant? = null, val sequential: Boolean = false)

data class QuestTravelerPreview(val username: String, val displayName: String, val avatarUrl: String?)
data class QuestRunning(val id: String, val title: String, val status: String, val completed: Int,
    val total: Int, val steps: Map<String, String>, val mode: String? = null, val executionStatus: String = "available",
    val stepTitles: Map<String, String> = emptyMap(), val covers: List<QuestCoverVariant> = emptyList())
enum class QuestActivityKind { GPS, QUESTION, UNSUPPORTED }
data class QuestQuestion(val id: String, val title: String, val kind: QuestActivityKind, val instructions: String,
    val options: List<Pair<String, String>>, val answerType: String?,
    val participationId: String? = null, val spotId: String? = null, val ordinal: Int? = null)
/** An in-memory mutation receipt attributed to its actual participation/activity, never a reward preview. */
data class QuestCompletionReward(val completionId: String, val participationId: String, val activityId: String,
    val granted: Boolean, val xp: Long, val badgeEffect: String, val badge: TravelerPassportBadge?)
data class TravelerPassportBadge(val id: String, val name: String, val imageUrl: String?)
data class TravelerPassportCompletion(val id: String, val title: String, val slug: String?,
    val shareAvailable: Boolean?, val rewardStatus: String?,
    val completedAt: kotlin.time.Instant? = null, val xpAwarded: Int? = null, val earnedBadgeId: String? = null)
data class TravelerPassport(val xp: Long, val level: Int, val levelName: String,
    val badges: List<TravelerPassportBadge>, val running: List<QuestRunning>,
    val xpFloor: Long? = null, val xpToNextLevel: Long? = null,
    val completions: List<TravelerPassportCompletion> = emptyList())
enum class VerificationIssue { INVALID, EXPIRED }
data class IdentityFailure(val status: Int, val code: String?, val retryAfterSeconds: Long?,
    val verificationIssue: VerificationIssue? = null)
data class TravelerIdentityView(val signedIn: Boolean = false, val generation: Long = 0,
    val busy: Boolean = false, val passport: TravelerPassport? = null, val running: QuestRunning? = null,
    val question: QuestQuestion? = null, val ownerStatus: String? = null,
    val answerOutcome: String? = null, val explanation: String? = null,
    val failure: IdentityFailure? = null, val retryAtMillis: Long = 0,
    val executionConfigured: Boolean = false, val gpsCollecting: Boolean = false,
    val gpsReady: Boolean = false, val completed: Boolean = false,
    val accountRecoveryRequired: Boolean = false, val googleOnboardingRequired: Boolean = false,
    val locationUnavailable: Boolean = false, val gpsSubmissionPending: Boolean = false,
    val gpsOutcome: String? = null,
    // The Session retains an unresolved submission for another target; do not offer a no-op collect.
    val gpsCollectionBlocked: Boolean = false,
    val submittedAnswer: String? = null, val completionReward: QuestCompletionReward? = null,
    val googleRestartRequired: Boolean = false, val gpsRetryAvailable: Boolean = false,
    val progressUnavailable: Boolean = false, val passwordChanged: Boolean = false)
