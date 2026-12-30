package com.floopel.feature.traveler.data.repository

import com.floopel.feature.traveler.core.network.ApiFailure
import com.floopel.feature.traveler.core.network.FloopelRestClient
import com.floopel.feature.traveler.data.dto.*
import com.floopel.feature.traveler.data.remote.NativeApi
import com.floopel.feature.traveler.data.remote.googleSignInChallenge
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerIdentity
import com.floopel.feature.traveler.feature.auth.TravelerSession
import com.floopel.feature.traveler.feature.auth.SessionView
import com.floopel.feature.traveler.feature.auth.TravelerScreen
import kotlinx.serialization.json.*
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class NativeTravelerIdentity(private val session: TravelerSession, private val api: NativeApi) : TravelerIdentity {
    private val media = api.catalogTransport()
    private val restoreMutex = Mutex()
    override val generation get() = session.identityGeneration
    override val view = session.view.map { v ->
        // Results survive reader navigation for reconciliation/revisits, but belong to one
        // participation/activity pair. A previous result must never complete another activity.
        val gpsResult = v.gpsResult?.takeIf {
            it.participation.id == v.participation?.id && it.attempt.activityId == v.activity?.activity?.id
        }
        val gpsProof = v.gpsProof?.takeIf {
            it.participationId == v.participation?.id && it.activityId == v.activity?.activity?.id
        }
        val submittedAnswer = v.submittedAnswer?.takeIf {
            it.participationId == v.participation?.id && it.activityId == v.activity?.activity?.id
        }
        val answerResult = v.answerResult?.takeIf {
            submittedAnswer != null && it.participation.id == submittedAnswer.participationId
        }
        TravelerIdentityView(
        v.signedIn, generation, v.busy,
        v.progress?.let { p -> TravelerPassport(p.xpTotal, p.level.level, p.level.name,
            p.badges.map { TravelerPassportBadge(it.id, it.name, it.image?.url) }, p.activeParticipations.map { it.reader(media) }, p.level.xpFloor, p.level.xpToNextLevel,
            p.recentCompletions.map { TravelerPassportCompletion(it.id, it.title, it.slug, it.shareAvailable, it.rewardStatus,
                it.completedAt?.let { value -> try { kotlin.time.Instant.parse(value) } catch (_: IllegalArgumentException) { null } },
                it.xpAwarded?.takeIf { xp -> it.rewardStatus == "granted" && xp > 0 },
                it.badge?.id?.takeIf { _ -> it.rewardStatus == "granted" && it.badgeEffect == "granted" }) }) },
        v.participation?.reader(media) ?: v.questOwner?.activeParticipation?.reader(media),
        v.activity?.let { QuestQuestion(it.activity.id, it.activity.title, when (it.activity.type) {
            "gps" -> QuestActivityKind.GPS; "question" -> QuestActivityKind.QUESTION; else -> QuestActivityKind.UNSUPPORTED },
            it.instructions, it.options.map { option -> option.id to option.text }, it.answerType,
            v.participation?.id, it.spotId, it.activity.ordinal) },
        v.questOwner?.status, answerResult?.outcome, answerResult?.explanation,
        v.failure?.takeUnless { v.screen == TravelerScreen.QUEST_NEARBY }?.let { IdentityFailure(it.status, it.code, it.retryAfterSeconds, when (it.verificationCodeIssue) {
            "otp_invalid" -> VerificationIssue.INVALID
            "otp_expired" -> VerificationIssue.EXPIRED
            else -> null
        }) },
        v.retryAtMillis, session.executionAvailable, v.gpsCollecting && gpsProof != null,
        // Submit ends collection. A recorded observation does not imply a valid radius or dwell time.
        gpsProof?.status == "active" && gpsProof.observationCount > 0 && !v.gpsSubmissionPending && gpsResult == null,
        v.participation?.status == "completed" || v.questOwner?.status == "completed",
        v.accountRecoveryRequired, v.googleOnboardingRequired,
        v.locationUnavailable && gpsProof != null, v.gpsSubmissionPending && gpsProof != null, gpsResult?.attempt?.status,
        gpsCollectionBlocked = v.gpsSubmissionPending && gpsProof == null, submittedAnswer = submittedAnswer?.value,
        completionReward = v.completionReward(), googleRestartRequired = v.googleRestartRequired,
        gpsRetryAvailable = v.gpsSubmissionPending && gpsProof != null && v.gpsRetryAvailable,
        progressUnavailable = v.progressUnavailable, passwordChanged = v.passwordChanged)
    }
    // A background push job and UI startup must await the same refresh rotation.
    override suspend fun restore() = restoreMutex.withLock { session.restore() }
    override suspend fun login(email: String, password: String) = session.login(email, password)
    override suspend fun googleSignInChallenge(): CatalogResult<GoogleSignInChallenge> = readResult { api.googleSignInChallenge() }
    override suspend fun loginGoogle(idToken: String, challengeId: String) = session.loginGoogle(idToken, challengeId)
    override suspend fun completeGoogle(draft: RegistrationDraft) = session.completeGoogle(draft)
    override suspend fun verifyEmail(email: String, code: String) = session.verifyEmail(email, code)
    override suspend fun logout() = session.logout()
    override suspend fun setLanguage(language: String) = session.setLanguage(language)
    override suspend fun passport() = session.loadPassport()
    override suspend fun refreshPassportProgress() = session.refreshPassportProgress()
    override suspend fun questCatalog(filter: QuestDiscoveryFilter, page: Int): CatalogResult<QuestCatalogPage> = readResult {
        val result = session.withIdentity(readOnly = true) { api.quests(page, session.currentLanguage, filter, it) }
        require(result.pagination.page == page && result.pagination.totalPages >= 0 &&
            (page <= result.pagination.totalPages || result.items.isEmpty()))
        QuestCatalogPage(result.items.map { it.reader(media) }, page, result.pagination.totalPages, result.pagination.total)
    }
    override suspend fun takenQuests(mode: String?): CatalogResult<List<QuestRunning>> = readResult {
        require(mode == null || mode in setOf("personal", "group"))
        session.loadTakenQuests(mode)
        val view = session.view.value
        view.failure?.let { throw it }
        val progress = view.progress ?: throw ApiFailure(502, null, null)
        progress.activeParticipations.filter { it.status == "active" && (mode == null || it.participationMode == mode) }.map { it.reader(media) }
    }
    override suspend fun revealNearby(page: Int): CatalogResult<QuestCatalogPage> {
        if (!session.view.value.signedIn) return CatalogResult.HttpError(401)
        if (!session.executionAvailable) return CatalogResult.HttpError(403, code = "DEVICE_UNAVAILABLE")
        val epoch = generation
        if (!session.revealNearby(page)) return CatalogResult.InvalidResponse
        val result = session.view.value
        if (generation != epoch || !result.signedIn || result.screen != TravelerScreen.QUEST_NEARBY ||
            result.requestedPage != page || result.busy) return CatalogResult.InvalidResponse
        if (result.locationUnavailable) return CatalogResult.HttpError(0,
            code = if (result.failure?.code == "LOCATION_DENIED") "LOCATION_DENIED" else "LOCATION_UNAVAILABLE")
        result.failure?.let { return CatalogResult.HttpError(it.status, it.retryAfterSeconds, it.code) }
        val meta = result.nearbyPagination ?: return CatalogResult.InvalidResponse
        val nearby = result.nearby ?: return CatalogResult.InvalidResponse
        if (meta.page != page || meta.totalPages < 0 || (page > meta.totalPages && nearby.isNotEmpty())) {
            return CatalogResult.InvalidResponse
        }
        return CatalogResult.Ready(QuestCatalogPage(nearby.map { item ->
            QuestCatalogItem(item.reader(media).card, item.availability, item.executionStatus, null,
                hasGps = item.activities.any { it.type == "gps" })
        }, page, meta.totalPages))
    }

    override suspend fun quest(slug: String) = readQuest(slug, revealed = false)
    override suspend fun revealedQuest(slug: String) = readQuest(slug, revealed = true)
    private suspend fun readQuest(slug: String, revealed: Boolean): CatalogResult<QuestReader> = try {
        if (session.view.value.signedIn) {
            if (revealed) session.openHidden(slug) else session.openQuest(slug)
            val v = session.view.value
            val failure = v.failure
            when {
                failure != null -> CatalogResult.HttpError(failure.status, failure.retryAfterSeconds, failure.code)
                revealed && (!v.hiddenDetail || v.questDetail?.slug != slug) -> CatalogResult.HttpError(404)
                v.questDetail != null -> CatalogResult.Ready(v.questDetail.reader(media).copy(owner = v.questOwner?.readerOwner(media)))
                // A bound owner snapshot is deliberately lean; never synthesize current public content.
                v.questOwner?.activeParticipation != null -> v.questOwner.activeParticipation.let { p ->
                    CatalogResult.Ready(QuestReader(QuestCard(v.questOwner.questId, slug, p.title, null, null,
                        p.totalCount, v.questOwner.locations.map { LocationReference(it.id, it.name, it.slug, it.level) },
                        p.participationMode ?: "personal", covers = media.questCovers(p.coverImage)), "", "", null, null, null, "owner_snapshot", p.executionStatus,
                        p.activities.mapIndexed { index, a -> QuestStep(a.id, "", "", index + 1, status = a.status) }, emptyList(),
                        owner = v.questOwner.readerOwner(media)))
                }
                else -> CatalogResult.HttpError(404)
            }
        } else if (revealed) CatalogResult.HttpError(401)
        else CatalogResult.Ready(api.quest(slug, session.currentLanguage).reader(media))
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (failure: ApiFailure) { CatalogResult.HttpError(failure.status, failure.retryAfterSeconds, failure.code) }
    catch (_: Exception) { CatalogResult.NetworkError }
    override suspend fun takeQuest() = session.takeQuest()
    override suspend fun continueQuest() = session.continueQuest()
    override suspend fun continueQuest(id: String) = session.continuePassportQuest(id)
    override suspend fun activity(id: String) = session.openActivity(id)
    override suspend fun answer(value: String) = session.answerQuestion(value)
    override suspend fun collectGps() = session.collectGps()
    override suspend fun checkGpsStatus(participationId: String, activityId: String) =
        session.checkGpsStatus(participationId, activityId)
    override suspend fun submitGps() = session.submitGps()
    override suspend fun background() = session.onBackground()
}

internal fun SessionView.completionReward(): QuestCompletionReward? {
    val owner = participation?.takeIf { it.status == "completed" } ?: return null
    val step = activity?.activity?.id ?: return null
    if (owner.activities.isNotEmpty() && owner.activities.none { it.id == step }) return null
    val receipt = gpsResult?.takeIf { result -> result.participation.id == owner.id && result.attempt.activityId == step &&
        result.attempt.status in setOf("verified", "accepted") && gpsReceiptOwner?.let {
            it.participationId == owner.id && it.activityId == step && it.proofSessionId == result.attempt.sessionId } == true }?.completion
        ?: answerResult?.takeIf { it.participation.id == owner.id && it.outcome in setOf("correct", "accepted") &&
            submittedAnswer?.participationId == owner.id && submittedAnswer.activityId == step }?.completion ?: return null
    val badge = receipt.badge?.takeIf { it.id == receipt.grant.badgeId }?.let { TravelerPassportBadge(it.id, it.name, it.image?.url) }
    return QuestCompletionReward(receipt.id, owner.id, step, receipt.grant.status == "granted", receipt.grant.xp,
        receipt.grant.badgeEffect, badge)
}

// Use only the descriptor from this response. Participation and catalog revisions can differ.
private fun FloopelRestClient.questCovers(image: JsonObject?, detail: Boolean = false): List<QuestCoverVariant> {
    val variants = image?.get("variants") as? JsonObject ?: return emptyList()
    val preference = if (detail) listOf("large", "medium", "small", "thumb") else listOf("small", "thumb")
    return preference.mapNotNull { key ->
        val variant = variants[key] as? JsonObject ?: return@mapNotNull null
        val url = resolveMediaUrl((variant["url"] as? JsonPrimitive)?.contentOrNull) ?: return@mapNotNull null
        val expires = when (val value = variant["expires_at"]) {
            null, JsonNull -> null
            is JsonPrimitive -> Instant.parseOrNull(value.content) ?: return@mapNotNull null
            else -> return@mapNotNull null
        }
        QuestCoverVariant(url, expires)
    }
}

internal fun QuestSummary.reader(media: FloopelRestClient) = QuestCatalogItem(
    QuestCard(id, slug, title, reward.xp, reward.badge?.image?.url, activityCount,
        locations.map { LocationReference(it.id, it.name, it.slug, it.level) }, participationMode, reward.badge?.name,
        media.questCovers(coverImage), groupSizeLimit = groupSizeLimit), availability, executionStatus, isTaken, hasGps,
    description = description?.trim()?.takeIf(String::isNotEmpty),
    questionCount = questionCount?.takeIf { it in 0..activityCount })

internal fun QuestParticipation.reader(media: FloopelRestClient? = null) = QuestRunning(id, title, status, completedCount, totalCount,
    activities.associate { it.id to it.status }, participationMode, executionStatus,
    stepTitles = activities.mapNotNull { activity ->
        if (activity.status != "available" && activity.status != "completed") return@mapNotNull null
        activity.title?.trim()?.takeIf(String::isNotEmpty)?.let { activity.id to it }
    }.toMap(), covers = media?.questCovers(coverImage).orEmpty())
private fun QuestOwnerState.readerOwner(media: FloopelRestClient) = QuestReaderOwner(questId, status, activeParticipation?.reader(media))
internal fun QuestDetail.reader(media: FloopelRestClient) = QuestReader(QuestCard(id, slug, title, reward.xp, reward.badge?.image?.url,
    activities.size, locations.map { LocationReference(it.id, it.name, it.slug, it.level) }, participationMode,
    covers = media.questCovers(coverImage, detail = true), groupSizeLimit = groupSizeLimit),
    description, proofSummary, reward.badge?.name, quota?.remainingCount, quota?.limit, availability,
    executionStatus, activities.map { QuestStep(it.id, it.title, it.type, it.ordinal, it.spotId) },
    travelers.map { it.displayName }, travelers.map { QuestTravelerPreview(it.username, it.displayName, it.avatarUrl) },
    startsAt = startsAt?.let { Instant.parseOrNull(it) }, sequential = activityOrder == "sequential")

private suspend fun <T> readResult(call: suspend () -> T): CatalogResult<T> = try { CatalogResult.Ready(call()) }
catch (cancelled: CancellationException) { throw cancelled }
catch (failure: ApiFailure) { if (failure.status == 0) CatalogResult.NetworkError else CatalogResult.HttpError(failure.status, failure.retryAfterSeconds, failure.code) }
catch (_: IllegalArgumentException) { CatalogResult.InvalidResponse }
catch (_: Exception) { CatalogResult.NetworkError }
