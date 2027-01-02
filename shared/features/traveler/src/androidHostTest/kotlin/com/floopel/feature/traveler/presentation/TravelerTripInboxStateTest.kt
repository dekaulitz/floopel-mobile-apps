package com.floopel.feature.traveler.presentation

import androidx.lifecycle.viewModelScope
import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.TravelerTripInboxFixture
import com.floopel.feature.traveler.presentation.trip.TripLanding
import com.floopel.feature.traveler.presentation.trip.tripLanding
import com.floopel.feature.traveler.presentation.trip.organizerOverview
import com.floopel.feature.traveler.presentation.trip.readerFromDirectory
import com.floopel.feature.traveler.presentation.trip.showTripDirectory
import com.floopel.feature.traveler.presentation.trip.privateSchedule
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TravelerTripInboxStateTest {
    private fun runCase(block: suspend TestScope.(TravelerTripInboxFixture, TravelerViewModel) -> Unit) = runTest {
        val ui = StandardTestDispatcher(testScheduler); Dispatchers.setMain(ui)
        val f = TravelerTripInboxFixture(); val m = TravelerViewModel(f.runtime, worker = ui, now = { testScheduler.currentTime })
        try { advanceUntilIdle(); block(f, m) } finally { m.viewModelScope.cancel(); Dispatchers.resetMain() }
    }
    private fun inbox(m: TravelerViewModel) = m.open(TravelerRoute(Destination.INVITATIONS))
    private val capabilities = TripMemberCapabilities(TripVisibility.PRIVATE, null, null, 5, 4, false, null, false)

    @Test fun anIncompleteDirectoryNeverHidesUnclassifiedTripsOrTheNextPage() = runCase { f, m ->
        val owner = f.base.trip.copy(capabilities = capabilities)
        val open = owner.copy(id = "open", capabilities = capabilities.copy(visibility = TripVisibility.PUBLIC))
        val member = owner.copy(id = "member", role = TripCallerRole.PARTICIPANT)
        val rows = listOf(open, member, owner)
        val directory = m.state.value.copy(stack = listOf(TravelerRoute(Destination.TRIPS)), trips = ReadState(rows))
        assertTrue(directory.showTripDirectory)
        assertFalse(directory.copy(tripListCursor = "more").showTripDirectory)
        assertFalse(directory.copy(trips = ReadState(rows + owner.copy(id = "unknown", capabilities = null))).showTripDirectory)
        assertFalse(directory.copy(trips = ReadState(listOf(owner, member))).showTripDirectory)
    }

    @Test fun directoryCannotAuthorizeAnOrganizerAfterTransferOrFailedRefresh() = runCase { f, m ->
        val trip = f.base.trip.copy(capabilities = capabilities.copy(canInvite = true, schedule = OpenTripSchedule.UPCOMING))
        f.tripAccess = CatalogResult.Ready(trip)
        m.open(trip.readerFromDirectory())
        advanceUntilIdle()
        val current = m.state.value
        assertEquals(trip, current.organizerOverview)
        assertNull(current.copy(trip = ReadState(trip, loading = true)).organizerOverview)
        assertNull(current.copy(trip = ReadState(trip.copy(id = "another"))).organizerOverview)
        val schedule = current.copy(stack = current.stack + TravelerRoute(Destination.TRIP_FORM, trip.id, "edit"))
        assertTrue(schedule.privateSchedule)
        val member = trip.copy(role = TripCallerRole.PARTICIPANT, capabilities = capabilities)
        assertFalse(schedule.copy(trip = ReadState(member)).privateSchedule)
        f.tripAccess = CatalogResult.Ready(member)
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.organizerOverview)
        assertEquals(TripCallerRole.PARTICIPANT, m.state.value.trip.value?.role)
        f.tripAccess = CatalogResult.HttpError(404)
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.organizerOverview)
        assertNotNull(m.state.value.trip.failure)
    }

    @Test fun acceptingTheSelectedInvitationOnlyShowsMembershipAfterReadingTheNewRole() = runCase { f, m ->
        val trip = f.base.trip.copy(role = TripCallerRole.PARTICIPANT, capabilities = capabilities, endsOn = f.base.trip.startsOn)
        f.invitations = listOf(f.invitations.last())
        f.tripAccess = CatalogResult.Ready(trip)
        inbox(m)
        advanceUntilIdle()
        m.invitationDecision("unrelated", InvitationDecision.ACCEPT)
        assertTrue(f.invitationDecisions.isEmpty())
        repeat(2) { m.invitationDecision(f.invitations.single().id, InvitationDecision.ACCEPT, routeShown = true) }
        assertNull(m.state.value.tripLanding)
        advanceUntilIdle()
        assertEquals(1, f.invitationDecisions.size)
        assertEquals(listOf(trip.id), f.accessReads.toList())
        assertEquals(TripLanding.ROUTE_SUMMARY, m.state.value.tripLanding)
        f.tripAccess = CatalogResult.Ready(trip.copy(role = TripCallerRole.INVITEE))
        m.refresh()
        assertNull(m.state.value.tripLanding)
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
        assertNull(m.state.value.plan.value)
        assertEquals(1, f.invitationDecisions.size)
    }

    @Test fun acceptanceWithADifferentOrUnavailableTripCannotShowARouteOrMembership() = runCase { f, m ->
        f.invitations = listOf(f.invitations.last())
        f.tripAccess = CatalogResult.Ready(f.base.trip.copy(id = "wrong", role = TripCallerRole.PARTICIPANT, capabilities = capabilities))
        inbox(m)
        advanceUntilIdle()
        m.invitationDecision(f.invitations.single().id, InvitationDecision.ACCEPT)
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
        assertNotNull(m.state.value.trip.failure)
        assertTrue(f.routeReads.isEmpty())
        f.tripAccess = CatalogResult.HttpError(404)
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
        assertEquals(1, f.invitationDecisions.size)
    }

    @Test fun approvalNeedsTheSamePublicTripAndCurrentMembership() = runCase { f, m ->
        val trip = f.base.trip.copy(role = TripCallerRole.PARTICIPANT,
            capabilities = capabilities.copy(visibility = TripVisibility.PUBLIC))
        f.tripAccess = CatalogResult.Ready(trip)
        f.publicTrip = f.publicTrip.copy(viewer = OpenTripViewer.PARTICIPANT, applicationStatus = TripApplicationStatus.APPROVED)
        m.open(TravelerRoute(Destination.TRIP, trip.id))
        advanceUntilIdle()
        assertEquals(TripLanding.APPROVED, m.state.value.tripLanding)
        f.publicTrip = f.publicTrip.copy(id = "different")
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
        f.publicTrip = f.publicTrip.copy(id = trip.id, viewer = OpenTripViewer.VISITOR)
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
        f.publicTrip = f.publicTrip.copy(viewer = OpenTripViewer.PARTICIPANT)
        f.tripAccess = CatalogResult.Ready(trip.copy(status = TripStatus.COMPLETED))
        m.refresh()
        advanceUntilIdle()
        assertNull(m.state.value.tripLanding)
    }

    @Test fun historyOnPageOneDoesNotHideTheOlderPendingRecipientRow() = runCase { f, m ->
        inbox(m); advanceUntilIdle(); assertEquals(20, m.state.value.recipientInvitations.value?.items?.size)
        m.more(); advanceUntilIdle()
        assertEquals(f.invitations, m.state.value.recipientInvitations.value?.items)
        assertEquals(listOf(null, f.invitations[19].id), f.cursors.toList()); assertNull(m.state.value.recipientInvitations.value?.nextCursor)
        assertTrue(f.invitationDecisions.isEmpty()); m.more(); advanceUntilIdle(); assertEquals(2, f.cursors.size)
    }
    @Test fun appendFailureKeepsRowsAndCursorAndRetryUsesExactlyThatCursor() = runCase { f, m ->
        inbox(m); advanceUntilIdle(); val before = m.state.value.recipientInvitations.value
        f.appendFailure = CatalogResult.HttpError(429, retryAfterSeconds = 2)
        m.more(); advanceUntilIdle(); assertEquals(before, m.state.value.recipientInvitations.value)
        assertNotNull(m.state.value.recipientInvitationsAppendFailure)
        m.retryRecipientInvitations(); runCurrent(); assertEquals(2, f.cursors.size)
        advanceTimeBy(2_001); f.appendFailure = null; m.retryRecipientInvitations(); advanceUntilIdle()
        assertEquals(listOf(null, before?.nextCursor, before?.nextCursor), f.cursors.toList())
        assertEquals(21, m.state.value.recipientInvitations.value?.items?.size); assertTrue(f.invitationDecisions.isEmpty())
    }
    @Test fun aFullFinalPageEndsWithAnEmptyReadAndRepeatedMoreIsIgnoredWhileBusy() = runCase { f, m ->
        f.invitations = f.invitations.take(20); inbox(m); advanceUntilIdle()
        val gate = CompletableDeferred<Unit>(); f.beforeInvitations = { if (it != null) gate.await() }
        m.more(); m.more(); runCurrent(); assertEquals(2, f.cursors.size)
        gate.complete(Unit); advanceUntilIdle(); assertEquals(20, m.state.value.recipientInvitations.value?.items?.size)
        assertNull(m.state.value.recipientInvitations.value?.nextCursor)
    }
    @Test fun appendingOverlappingRowsKeepsServerOrderAndDistinctIds() = runCase { f, m ->
        inbox(m); advanceUntilIdle(); val first = f.invitations.take(20); val older = f.invitations.last()
        f.invitations = first + first.first() + older
        m.more(); advanceUntilIdle()
        assertEquals(first + older, m.state.value.recipientInvitations.value?.items)
        assertTrue(f.invitationDecisions.isEmpty())
    }
    @Test fun backDiscardsLateAppendAndOrganizerListNeverUsesRecipientCursor() = runCase { f, m ->
        inbox(m); advanceUntilIdle(); val gate = CompletableDeferred<Unit>()
        f.beforeInvitations = { withContext(NonCancellable) { gate.await() } }
        m.more(); runCurrent(); m.back(); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertEquals(Destination.HOME, m.state.value.route.destination); assertEquals(20, m.state.value.recipientInvitations.value?.items?.size)
        m.open(TravelerRoute(Destination.INVITATIONS, f.base.tripId)); advanceUntilIdle(); m.more(); advanceUntilIdle()
        assertEquals(2, f.cursors.size); assertTrue(f.invitationDecisions.isEmpty())
    }
    @Test fun actorChangeClearsRowsAndCannotAdoptTheOldPage() = runCase { f, m ->
        inbox(m); advanceUntilIdle(); val gate = CompletableDeferred<Unit>()
        f.beforeInvitations = { withContext(NonCancellable) { gate.await() } }
        m.more(); runCurrent(); f.base.identity.logout(); runCurrent(); gate.complete(Unit); advanceUntilIdle()
        assertNull(m.state.value.recipientInvitations.value); assertEquals(Destination.LOGIN, m.state.value.route.destination)
        assertTrue(f.invitationDecisions.isEmpty())
    }
    @Test fun admissionConflictReadsTheCurrentOfferOnceWithoutReplayingOrLosingTheDraft() = runCase { f, m ->
        m.open(TravelerRoute(Destination.APPLY, f.base.tripId, "form")); advanceUntilIdle()
        m.changeApplicationMessage("Pesan singkat")
        m.reviewApplication()
        assertNotNull(m.state.value.applicationEditor.review)
        val reads = f.offerReads.get()
        val gate = CompletableDeferred<Unit>()
        f.beforeOffer = { gate.await() }
        f.applyFailure = CatalogResult.HttpError(409, code = "CONFLICT")
        f.publicTrip = f.publicTrip.copy(canApply = false, applyUnavailableReason = "registration_closed")
        m.sendApplication(); runCurrent()
        assertEquals(ApplicationSummary.CONFLICT, m.state.value.applicationSummary)
        assertFalse(m.state.value.registrationClosedAfterConflict)
        gate.complete(Unit); advanceUntilIdle()
        val closed = m.state.value
        assertTrue(closed.registrationClosedAfterConflict)
        assertNull(closed.applicationEditor.review)
        assertFalse(closed.canReviewApplication)
        assertEquals("Pesan singkat", closed.applicationMessage)
        assertFalse(closed.copy(openTrip = ReadState(f.publicTrip.copy(id = "other"))).registrationClosedAfterConflict)
        assertFalse(closed.copy(openTrip = ReadState(f.publicTrip.copy(applyUnavailableReason = "full"))).registrationClosedAfterConflict)
        assertFalse(closed.copy(openTrip = closed.openTrip.copy(failure = ReadFailure(404))).registrationClosedAfterConflict)
        m.sendApplication(); advanceUntilIdle()
        assertEquals(1, f.applyCalls.get())
        assertEquals(reads + 1, f.offerReads.get())
        assertTrue(f.accessReads.isEmpty())
    }

    @Test fun pendingApplicantReturnsOnlyToItsActualCatalogAndKeepsItsQuery() = runCase { f, m ->
        m.open(TravelerRoute(Destination.OPEN_TRIPS)); m.query("Magelang"); advanceUntilIdle()
        m.openTrip(f.base.tripId); advanceUntilIdle(); m.open(TravelerRoute(Destination.APPLY, f.base.tripId, "form")); advanceUntilIdle()
        m.sendApplication()
        m.changeApplicationMessage("x".repeat(501))
        m.reviewApplication()
        assertFalse(m.state.value.applicationEditor.review != null)
        m.changeApplicationMessage("fixture")
        m.reviewApplication()
        assertTrue(m.state.value.applicationEditor.review != null)
        m.back()
        assertEquals("fixture", m.state.value.applicationMessage)
        m.changeApplicationMessage("final")
        m.sendApplication()
        advanceUntilIdle()
        assertEquals(0, f.applyCalls.get())
        m.reviewApplication()
        m.sendApplication()
        m.sendApplication()
        advanceUntilIdle(); assertTrue(m.state.value.pendingOwnApplication)
        assertEquals("final", f.application.message)
        assertEquals(1, f.applyCalls.get()); assertTrue(m.state.value.applicationCatalogIndex != null)
        m.returnApplicationCatalog(); advanceUntilIdle()
        assertEquals(Destination.OPEN_TRIPS, m.state.value.route.destination); assertEquals("Magelang", m.state.value.query)
        assertTrue(f.decisions.isEmpty()); assertEquals(1, f.applyCalls.get())
    }
    @Test fun profileNotificationAndOrganizerEntriesCannotResetTheirOriginToACatalog() = runCase { f, m ->
        for (origin in listOf(Destination.PROFILE, Destination.NOTIFICATIONS, Destination.TRIP_APPLICATIONS)) {
            m.tab(Destination.PROFILE); m.open(TravelerRoute(origin, if (origin == Destination.TRIP_APPLICATIONS) f.base.tripId else ""))
            m.open(TravelerRoute(Destination.APPLICATION, f.application.id)); advanceUntilIdle()
            val stack = m.state.value.stack; assertNull(m.state.value.applicationCatalogIndex)
            m.returnApplicationCatalog(); advanceUntilIdle(); assertEquals(stack, m.state.value.stack)
        }
        m.tab(Destination.OPEN_TRIPS); m.open(TravelerRoute(Destination.NOTIFICATIONS))
        m.open(TravelerRoute(Destination.APPLICATION, f.application.id)); advanceUntilIdle()
        val fromNotification = m.state.value.stack
        assertNull(m.state.value.applicationCatalogIndex); m.returnApplicationCatalog(); advanceUntilIdle()
        assertEquals(fromNotification, m.state.value.stack)
        assertTrue(f.decisions.isEmpty()); assertEquals(0, f.applyCalls.get())
    }
    @Test fun recheckingAnUnavailableSeatKeepsOnlyThePermittedDecisionAndRechecksTheReason() = runCase { f, m ->
        val full = f.application.copy(viewer = TripApplicationViewer.ORGANIZER,
            status = TripApplicationStatus.PENDING, admissionClosed = false, canApprove = false,
            approvalUnavailableReason = "full", canWithdraw = false)
        f.application = full
        m.open(TravelerRoute(Destination.APPLICATION, full.id))
        advanceUntilIdle()
        assertEquals(ApplicationSummary.FULL, m.state.value.applicationSummary)
        m.back()
        advanceUntilIdle()
        m.open(full.reviewRoute())
        advanceUntilIdle()
        assertNull(m.state.value.applicationSummary)
        assertTrue(DecisionReview.Application(TripApplicationDecision.REJECT).allowed(m.state.value))
        assertFalse(DecisionReview.Application(TripApplicationDecision.APPROVE).allowed(m.state.value))
        f.application = full.copy(admissionClosed = true, approvalUnavailableReason = "registration_closed")
        m.refresh()
        advanceUntilIdle()
        assertEquals(ApplicationSummary.CLOSED, m.state.value.applicationSummary)
        assertFalse(DecisionReview.Application(TripApplicationDecision.REJECT).allowed(m.state.value))
        assertTrue(f.decisions.isEmpty())
    }

    @Test fun currentMembershipTerminalAndOrganizerReadersNeverUseThePendingVariant() = runCase { f, m ->
        m.open(TravelerRoute(Destination.APPLICATION, f.application.id)); advanceUntilIdle(); assertTrue(m.state.value.pendingOwnApplication)
        for (item in listOf(f.application.copy(currentMember = true), f.application.copy(status = TripApplicationStatus.APPROVED),
            f.application.copy(viewer = TripApplicationViewer.ORGANIZER), f.application.copy(viewer = TripApplicationViewer.UNKNOWN))) {
            f.application = item; m.refresh(); advanceUntilIdle(); assertFalse(m.state.value.pendingOwnApplication)
        }
        assertTrue(f.decisions.isEmpty())
    }
}
