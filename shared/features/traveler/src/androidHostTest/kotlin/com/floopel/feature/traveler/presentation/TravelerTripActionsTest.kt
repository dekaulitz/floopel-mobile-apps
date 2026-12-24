package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerTripActionsTest {
    private val dispatcher = StandardTestDispatcher()
    private val owners = mutableListOf<ViewModelStore>()
    @BeforeTest fun before() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun after() { owners.forEach(ViewModelStore::clear); Dispatchers.resetMain() }
    private class Fixture {
        val base = TravelerFixture()
        var writes = 0
        var updates = 0
        var beforeWrite: suspend () -> Unit = {}
        var lifecycleResult: CatalogResult<Unit> = CatalogResult.Ready(Unit)
        var transferResult: CatalogResult<Unit> = CatalogResult.Ready(Unit)
        val participant = TripMember("participant", "public_username", "", TripRole.PARTICIPANT, true)
        val trips = object : TravelerTripRepository by base.trips {
            override suspend fun members(id: String) = CatalogResult.Ready(listOf(participant))
            override suspend fun transferOrganizer(id: String, profileId: String, key: String): CatalogResult<Unit> {
                writes++; beforeWrite()
                assertEquals(participant.profileId, profileId)
                if (transferResult is CatalogResult.Ready) base.trip = base.trip.copy(role = TripCallerRole.PARTICIPANT)
                return transferResult
            }
            override suspend fun lifecycle(id: String, action: TripLifecycleAction, key: String): CatalogResult<Unit> {
                writes++; beforeWrite(); return lifecycleResult
            }
            override suspend fun update(id: String, draft: TripDraft, key: String): CatalogResult<TravelerTrip> {
                updates++; beforeWrite()
                base.trip = base.trip.copy(name = draft.name, startsOn = draft.startsOn, endsOn = draft.endsOn)
                return CatalogResult.Ready(base.trip)
            }
        }
        val runtime = base.runtime.let { r -> TravelerRuntime(r.identity, r.catalog, r.itineraries, r.distribution, trips,
            r.notifications, r.account, r.legal, r.registration, r.publicContent, r.savedSpots, r.questGroups, r.newOperationKey, r.startup) }
    }
    private fun model(f: Fixture) = TravelerViewModel(f.runtime, worker = dispatcher).also {
        owners += ViewModelStore().apply { put("test", it) }
    }
    @Test fun transferRequiresExplicitConfirmationAndDuplicateTapsCannotIssueAnotherWrite() = runTest {
        val f = Fixture(); val model = model(f); advanceUntilIdle()
        model.open(TravelerRoute(Destination.MEMBERS, f.base.tripId)); advanceUntilIdle()
        model.requestTripTransfer(f.participant.profileId, "@public_username"); assertEquals(0, f.writes)
        val gate = CompletableDeferred<Unit>(); f.beforeWrite = { gate.await() }
        model.confirmTripAction(); model.confirmTripAction(); runCurrent()
        assertEquals(1, f.writes); assertTrue(model.state.value.busy)
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(TripActionPhase.SUCCESS, model.state.value.tripAction?.phase)
        assertEquals(TripCallerRole.PARTICIPANT, model.state.value.trip.value?.role)
        model.closeTripAction(); assertEquals(Destination.MEMBERS, model.state.value.route.destination)
        assertEquals(1, f.writes)
    }
    @Test fun completionBeforeTheServerStartDateUsesTheDedicatedDenialAndNeverChangesLifecycle() = runTest {
        val f = Fixture(); f.lifecycleResult = CatalogResult.HttpError(422, code = "TRIP_NOT_STARTED")
        val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.TRIP, f.base.tripId)); advanceUntilIdle()
        model.requestTripLifecycle(TripLifecycleAction.COMPLETE); model.confirmTripAction(); advanceUntilIdle()
        assertEquals(TripActionPhase.DENIED, model.state.value.tripAction?.phase)
        assertEquals(TripStatus.ACTIVE, model.state.value.trip.value?.status); assertNull(model.state.value.writeFailure)
        assertEquals(1, f.writes)
    }
    @Test fun aTransferWithUnknownOutcomeIsReconciledByReadsAndNeverReplayedByRefresh() = runTest {
        val f = Fixture(); f.transferResult = CatalogResult.NetworkError
        val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.MEMBERS, f.base.tripId)); advanceUntilIdle()
        model.requestTripTransfer(f.participant.profileId, "@public_username"); model.confirmTripAction(); advanceUntilIdle()
        assertTrue(model.state.value.tripMutationRecovery.required); assertTrue(model.state.value.unknownOutcome)
        assertNull(model.state.value.tripAction, "An unresolved confirmation must not cover the read-back capabilities")
        model.confirmTripAction(); model.refresh(); advanceUntilIdle()
        assertEquals(1, f.writes); assertEquals(TripCallerRole.ORGANIZER, model.state.value.trip.value?.role)
    }
    @Test fun participantCannotStageOrganizerOnlyCommands() = runTest {
        val f = Fixture(); f.base.trip = f.base.trip.copy(role = TripCallerRole.PARTICIPANT)
        val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.TRIP, f.base.tripId)); advanceUntilIdle()
        model.requestTripLifecycle(TripLifecycleAction.CANCEL); assertNull(model.state.value.tripAction)
        model.open(TravelerRoute(Destination.MEMBERS, f.base.tripId)); advanceUntilIdle()
        model.requestTripTransfer(f.participant.profileId, "@public_username"); assertNull(model.state.value.tripAction)
        assertEquals(0, f.writes)
    }
    @Test fun editCommitsMetadataOnceAndReportsBannerFailureAsPartialInsteadOfRecreatingTheTrip() = runTest {
        val f = Fixture(); f.base.bannerResult = CatalogResult.NetworkError
        val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.TRIP_FORM, f.base.tripId, "edit")); advanceUntilIdle()
        model.stageTripBanner(TravelerImage(byteArrayOf(1), "image/jpeg"))
        model.confirmTripEdit(TripDraft("Changed", "2026-12-01", "2026-12-03", "Asia/Jakarta")); model.confirmTripAction(); advanceUntilIdle()
        assertEquals(1, f.updates); assertEquals(0, f.base.tripCreateCalls.get()); assertEquals(1, f.base.bannerCalls.get())
        assertEquals("Changed", model.state.value.trip.value?.name); assertTrue(model.state.value.mediaPartial)
        assertTrue(model.state.value.unknownOutcome); assertTrue(model.state.value.tripMutationRecovery.required)
        assertEquals(TripActionPhase.SUCCESS, model.state.value.tripAction?.phase)
        model.closeTripAction(); advanceUntilIdle(); assertEquals(Destination.TRIP, model.state.value.route.destination)
        assertEquals(1, f.updates)
    }
    @Test fun aLateEditCannotRestoreAnotherAccountsTripOrSuccessState() = runTest {
        val f = Fixture(); val model = model(f); advanceUntilIdle(); model.open(TravelerRoute(Destination.TRIP_FORM, f.base.tripId, "edit")); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); f.beforeWrite = { withContext(NonCancellable) { gate.await() } }
        model.confirmTripEdit(TripDraft("Changed", "2026-12-01", "2026-12-03", "Asia/Jakarta")); model.confirmTripAction(); runCurrent()
        f.base.identityState.value = TravelerIdentityView(generation = 2); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertEquals(Destination.LOGIN, model.state.value.route.destination); assertNull(model.state.value.tripAction)
        assertNull(model.state.value.trip.value); assertEquals(1, f.updates)
    }
}
