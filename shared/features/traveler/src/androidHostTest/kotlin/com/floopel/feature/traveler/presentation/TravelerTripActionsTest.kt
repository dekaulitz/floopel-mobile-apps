package com.floopel.feature.traveler.presentation

import androidx.lifecycle.ViewModelStore
import com.floopel.feature.traveler.TravelerRuntime
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.domain.repository.TravelerTripRepository
import com.floopel.feature.traveler.testing.TravelerFixture
import com.floopel.feature.traveler.presentation.trip.TripLanding
import com.floopel.feature.traveler.presentation.trip.tripLanding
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
    @Test fun aConfirmedPrivateScheduleChangeRefreshesTheTripBeforeOfferingInvitations() = runTest {
        val f = Fixture()
        f.base.trip = f.base.trip.copy(capabilities = TripMemberCapabilities(
            TripVisibility.PRIVATE, null, null, 5, 4, true, null, false))
        val model = model(f)
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.TRIP_FORM, f.base.tripId, "edit"))
        advanceUntilIdle()
        val draft = TripDraft("Perjalanan", "2027-01-23", "2027-01-24", "Asia/Jakarta")
        model.confirmTripEdit(draft)
        assertNull(model.state.value.tripLanding)
        assertEquals(0, f.updates)
        model.confirmTripAction()
        advanceUntilIdle()
        assertEquals(TripLanding.UPDATED, model.state.value.tripLanding)
        assertEquals(draft.endsOn, model.state.value.trip.value?.endsOn)
        f.base.trip = f.base.trip.copy(role = TripCallerRole.PARTICIPANT)
        model.refresh()
        advanceUntilIdle()
        assertNull(model.state.value.tripLanding)
        assertEquals(1, f.updates)
    }

    @Test fun transferRequiresExplicitConfirmationAndDuplicateTapsCannotIssueAnotherWrite() = runTest {
        val f = Fixture()
        f.base.trip = f.base.trip.copy(capabilities = TripMemberCapabilities(
            TripVisibility.PRIVATE, null, null, 5, 4, false, null, false))
        val model = model(f)
        advanceUntilIdle()
        model.open(TravelerRoute(Destination.MEMBERS, f.base.tripId)); advanceUntilIdle()
        model.requestTripTransfer(f.participant.profileId, "@public_username"); assertEquals(0, f.writes)
        val gate = CompletableDeferred<Unit>(); f.beforeWrite = { gate.await() }
        model.confirmTripAction(); model.confirmTripAction(); runCurrent()
        assertEquals(1, f.writes); assertTrue(model.state.value.busy)
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(TripActionPhase.SUCCESS, model.state.value.tripAction?.phase)
        assertEquals(TripCallerRole.PARTICIPANT, model.state.value.trip.value?.role)
        model.closeTripAction(); advanceUntilIdle()
        assertEquals(TravelerRoute(Destination.TRIP, f.base.tripId, tripArrival = TripArrival.TRANSFER), model.state.value.route)
        assertEquals(TripLanding.TRANSFER, model.state.value.tripLanding)
        assertEquals(TripCallerRole.PARTICIPANT, model.state.value.trip.value?.role)
        assertEquals(1, f.writes)
    }

    @Test fun transferReceiptBackRemovesManagerPagesAndProfileButtonGoesStraightToProfile() = runTest {
        for (toProfile in listOf(false, true)) {
            val f = Fixture()
            val model = model(f)
            advanceUntilIdle()
            val id = f.base.tripId
            model.open(TravelerRoute(Destination.TRIPS)); advanceUntilIdle()
            model.open(TravelerRoute(Destination.TRIP, id)); advanceUntilIdle()
            model.open(TravelerRoute(Destination.TRIP, id, "manage")); advanceUntilIdle()
            model.open(TravelerRoute(Destination.MEMBERS, id)); advanceUntilIdle()
            model.requestTripTransfer(f.participant.profileId, "@public_username")
            model.confirmTripAction(); advanceUntilIdle()
            if (toProfile) model.tripReceiptToProfile() else model.back()
            advanceUntilIdle()
            assertNull(model.state.value.tripAction)
            if (toProfile) {
                assertEquals(listOf(TravelerRoute(Destination.PROFILE)), model.state.value.stack)
            } else {
                assertEquals(TravelerRoute(Destination.TRIP, id, tripArrival = TripArrival.TRANSFER), model.state.value.route)
                assertEquals(TripCallerRole.PARTICIPANT, model.state.value.trip.value?.role)
                model.back(); advanceUntilIdle()
                assertEquals(Destination.TRIPS, model.state.value.route.destination)
            }
            assertEquals(1, f.writes)
        }
    }

    @Test fun cancelledOrCompletedTripReceiptBackAndProfileButtonBothReturnToProfile() = runTest {
        for (action in listOf(TripLifecycleAction.CANCEL, TripLifecycleAction.COMPLETE)) {
            for (toProfile in listOf(false, true)) {
                val f = Fixture()
                val model = model(f)
                advanceUntilIdle()
                model.open(TravelerRoute(Destination.TRIP, f.base.tripId)); advanceUntilIdle()
                model.requestTripLifecycle(action)
                model.confirmTripAction(); advanceUntilIdle()
                assertEquals(TripActionPhase.SUCCESS, model.state.value.tripAction?.phase)
                if (toProfile) model.tripReceiptToProfile() else model.back()
                advanceUntilIdle()
                assertEquals(listOf(TravelerRoute(Destination.PROFILE)), model.state.value.stack)
                assertNull(model.state.value.tripAction)
                assertEquals(1, f.writes)
            }
        }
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
    @Test fun aRoleChangeAfterOpeningConfirmationCannotCancelCompleteOrLeaveTheTrip() = runTest {
        for (action in listOf(TripLifecycleAction.CANCEL, TripLifecycleAction.COMPLETE, TripLifecycleAction.LEAVE)) {
            val f = Fixture()
            val leaving = action == TripLifecycleAction.LEAVE
            f.base.trip = f.base.trip.copy(role = if (leaving) TripCallerRole.PARTICIPANT else TripCallerRole.ORGANIZER)
            val model = model(f)
            advanceUntilIdle()
            model.open(TravelerRoute(Destination.TRIP, f.base.tripId))
            advanceUntilIdle()
            model.requestTripLifecycle(action)
            assertEquals(TripActionPhase.CONFIRM, model.state.value.tripAction?.phase)
            val newRole = if (leaving) TripCallerRole.ORGANIZER else TripCallerRole.PARTICIPANT
            f.base.trip = f.base.trip.copy(role = newRole)
            model.refresh()
            advanceUntilIdle()
            assertEquals(newRole, model.state.value.trip.value?.role)
            model.confirmTripAction()
            advanceUntilIdle()
            assertEquals(0, f.writes, action.name)
        }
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
