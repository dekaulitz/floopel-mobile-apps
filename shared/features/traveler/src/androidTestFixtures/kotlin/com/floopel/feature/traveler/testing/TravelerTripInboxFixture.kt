package com.floopel.feature.traveler.testing

import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant

/** All mutations are synthetic; recipient history deliberately exceeds the existing server page size. */
class TravelerTripInboxFixture {
    val base = TravelerFixture()
    val marketRequests = CopyOnWriteArrayList<OpenTripQuery>()
    var marketPage: ((OpenTripQuery) -> OpenTripPage)? = null
    val cursors = CopyOnWriteArrayList<String?>()
    val applicationReads = AtomicInteger()
    var applicationPage: ((String?) -> TripApplicationPage)? = null
    val applyCalls = AtomicInteger()
    val offerReads = AtomicInteger()
    var beforeOffer: suspend () -> Unit = {}
    var applyFailure: CatalogResult<TripApplication>? = null
    val decisions = CopyOnWriteArrayList<TripApplicationDecision>()
    val invitationDecisions = CopyOnWriteArrayList<Pair<String, InvitationDecision>>()
    val groupInboxReads = AtomicInteger()
    var incomingGroupInvite: QuestGroupInvitation? = null
    val groupDetailReads = CopyOnWriteArrayList<String>()
    val groupDecisions = CopyOnWriteArrayList<String>()
    @Volatile var invitationDecisionResult: CatalogResult<Unit> = CatalogResult.Ready(Unit)
    var beforeInvitations: suspend (String?) -> Unit = {}
    var beforeApplication: suspend () -> Unit = {}
    @Volatile var appendFailure: CatalogResult<TripInvitationPage>? = null
    @Volatile var applicationFailure: CatalogResult<TripApplication>? = null
    @Volatile var publicTrip = base.openTrip
    @Volatile var publicFailure: CatalogResult<OpenTrip>? = null
    @Volatile var tripAccess: CatalogResult<TravelerTrip>? = null
    @Volatile var routePlan: CatalogResult<TripWorkingPlan>? = null
    val routeReads = CopyOnWriteArrayList<String>()
    val accessReads = CopyOnWriteArrayList<String>()
    var beforeAccess: suspend () -> Unit = {}
    var beforeRoute: suspend () -> Unit = {}
    @Volatile var invitations = (1..21).map { index -> TripInvitation(
        "00000000-0000-4000-8000-${(1000 + index).toString().padStart(12, '0')}", base.tripId, "traveler_simulasi",
        if (index == 21) "pending" else "accepted", "2099-01-01T00:00:00Z", "Trip undangan $index", "arif_simulasi", "2026-11-14", "2026-11-16") }
    @Volatile var application = TripApplication(id = "00000000-0000-4000-8000-000000001201", tripId = base.tripId,
        profileId = "fixture-person", applicantUsername = "traveler_simulasi", applicantDisplayName = "Traveler Simulasi",
        tripName = base.openTrip.name, startsOn = "2026-11-14", endsOn = "2026-11-16", timezone = "Asia/Jakarta",
        tripStatus = TripStatus.ACTIVE, registrationOpensAt = null, registrationClosesAt = null,
        status = TripApplicationStatus.PENDING, message = "Catatan privat simulasi", membershipId = null, closedReason = null,
        currentMember = false, canApprove = false, approvalUnavailableReason = null, canWithdraw = true, admissionClosed = false,
        createdAt = Instant.parse("2026-11-08T00:00:00Z"), updatedAt = Instant.parse("2026-11-08T00:00:00Z"), decidedAt = null,
        viewer = TripApplicationViewer.APPLICANT)
    val trips = object : TravelerTripRepository by base.trips {
        override suspend fun openTrips(query: OpenTripQuery): CatalogResult<OpenTripPage> {
            marketRequests += query
            return marketPage?.let { CatalogResult.Ready(it(query)) } ?: base.trips.openTrips(query)
        }
        override suspend fun myInvitations(cursor: String?, limit: Int): CatalogResult<TripInvitationPage> {
            cursors += cursor; beforeInvitations(cursor)
            if (cursor != null) appendFailure?.let { return it }
            val start = if (cursor == null) 0 else invitations.indexOfFirst { it.id == cursor }.takeIf { it >= 0 }?.plus(1) ?: invitations.size
            val page = invitations.drop(start).take(limit)
            return CatalogResult.Ready(TripInvitationPage(page, page.lastOrNull()?.id?.takeIf { page.size == limit }))
        }
        override suspend fun detail(id: String): CatalogResult<TravelerTrip> {
            accessReads += id
            beforeAccess()
            return tripAccess ?: base.trips.detail(id)
        }
        override suspend fun workingPlan(id: String): CatalogResult<TripWorkingPlan> {
            routeReads += id
            beforeRoute()
            return routePlan ?: base.trips.workingPlan(id)
        }
        override suspend fun openTrip(id: String): CatalogResult<OpenTrip> {
            offerReads.incrementAndGet()
            beforeOffer()
            return publicFailure ?: CatalogResult.Ready(publicTrip)
        }
        override suspend fun tripApplication(id: String): CatalogResult<TripApplication> {
            applicationReads.incrementAndGet(); beforeApplication(); return applicationFailure ?: CatalogResult.Ready(application)
        }
        override suspend fun myTripApplications(tripId: String?, cursor: String?): CatalogResult<TripApplicationPage> =
            CatalogResult.Ready(applicationPage?.invoke(cursor) ?: TripApplicationPage(listOf(application), null))
        override suspend fun applyToOpenTrip(tripId: String, message: String, key: String): CatalogResult<TripApplication> {
            applyCalls.incrementAndGet()
            applyFailure?.let { return it }
            application = application.copy(message = message.trim().ifBlank { null })
            publicTrip = publicTrip.copy(applicationId = application.id, canApply = false)
            return CatalogResult.Ready(application)
        }
        override suspend fun decideTripApplication(id: String, decision: TripApplicationDecision, key: String): CatalogResult<TripApplication> {
            decisions += decision
            application = application.copy(status = TripApplicationStatus.WITHDRAWN, canWithdraw = false)
            return CatalogResult.Ready(application)
        }
        override suspend fun decide(invitationId: String, decision: InvitationDecision, key: String): CatalogResult<Unit> {
            invitationDecisions += invitationId to decision
            return invitationDecisionResult
        }
    }
    val runtime = base.runtime.let { r ->
        val account = object : TravelerAccountRepository by r.account {
            override suspend fun profile(): CatalogResult<PersonalProfile> {
                val profile = r.account.profile()
                return if (profile is CatalogResult.Ready && incomingGroupInvite != null)
                    CatalogResult.Ready(profile.value.copy(profileId = "fixture-person")) else profile
            }
        }
        val groups = object : TravelerQuestGroupRepository by r.questGroups {
            override suspend fun invitation(id: String, locale: String): CatalogResult<QuestGroupInvitation> {
                groupDetailReads += id
                val item = incomingGroupInvite?.takeIf { it.id == id && it.profileId == "fixture-person" }
                    ?: return CatalogResult.HttpError(404)
                return CatalogResult.Ready(item)
            }
            override suspend fun decideInvitation(id: String, accept: Boolean, locale: String, key: String): CatalogResult<QuestGroupInvitation> {
                groupDecisions += id
                return CatalogResult.InvalidResponse
            }
            override suspend fun invitations(page: Int, locale: String, groupId: String?): CatalogResult<QuestGroupBatch<QuestGroupInvitation>> {
                check(page == 1 && groupId == null)
                groupInboxReads.incrementAndGet()
                val items = listOfNotNull(incomingGroupInvite)
                return CatalogResult.Ready(QuestGroupBatch(items, page, items.size, items.size))
            }
        }
        TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips,
            r.notifications, account, r.legal, r.registration, r.publicContent, r.savedSpots, groups, r.newOperationKey, r.startup)
    }
}
