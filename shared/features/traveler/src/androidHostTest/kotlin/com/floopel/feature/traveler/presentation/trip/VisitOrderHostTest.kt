package com.floopel.feature.traveler.presentation.trip

import com.floopel.feature.traveler.domain.model.*
import com.floopel.feature.traveler.testing.VisitOrderFixture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.*
import kotlin.test.*

class VisitOrderHostTest {
    private val f = VisitOrderFixture()
    private val source = f.initial
    private val a = source.stops.first()
    private fun TestScope.editor() = TripPlanner(f.runtime, backgroundScope, StandardTestDispatcher(testScheduler))
    private fun draft(day: Int, slot: Int, stop: OwnedStop = a) =
        assertNotNull(source.schedule().placeVisit(stop, day - 1, slot))

    @Test fun movingDownAndBackKeepsTimeDurationAndNotesWithEachStop() = runTest {
        val plan = draft(1, 1)
        val saved = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(editor().revise(source, plan)).value
        assertEquals(listOf("PUT"), f.calls.toList())
        assertEquals(listOf(source.stops[1].copy(position = 0), a.copy(position = 1), source.stops[2]), saved.stops)
        val reverse = assertNotNull(saved.schedule().placeVisit(saved.stops[1], 0, 0))
        assertEquals(source.stops, reverse.stops)
    }

    @Test fun repeatedVisitsAreOrderedByStopIdEvenWithTheSameSpotOnTheSameDay() = runTest {
        val other = source.stops[1].copy(spotId = a.spotId, label = a.label)
        val repeated = source.copy(stops = listOf(a, other, source.stops[2]))
        f.base.plan = repeated
        val plan = assertNotNull(repeated.schedule().placeVisit(a, 0, 1))
        val result = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(editor().revise(repeated, plan)).value
        assertEquals(listOf(other.copy(position = 0), a.copy(position = 1), source.stops[2]), result.stops)
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    @Test fun movingAcrossDaysShiftsTheOccupantAndPatchesOnlyExplicitChangesAfterConfirmation() = runTest {
        val edited = a.copy(note = "Baru", durationMinutes = null)
        val saved = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(editor().revise(source, draft(2, 0, edited))).value
        assertEquals(listOf("PUT", "PATCH"), f.calls.toList())
        assertEquals(listOf(source.stops[1].copy(position = 0), edited.copy(day = 2), source.stops[2].copy(position = 1)), saved.stops)
        assertEquals(source.dayTitles, saved.dayTitles)
    }

    @Test fun emptyDayAndEndOfDayAcceptVisitsWithoutInventingTimes() = runTest {
        assertEquals(a.copy(day = 2, position = 1), draft(2, 1).stops.last())
        val last = source.stops.last()
        val saved = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(editor().revise(source, draft(3, 0, last))).value
        assertEquals(last.copy(day = 3), saved.stops.last())
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    @Test fun invalidOrDuplicateDestinationsCannotProduceAWrite() {
        val plan = source.schedule()
        assertNull(plan.placeVisit(a, 3, 0))
        assertNull(plan.placeVisit(a, 0, 2))
        assertNull(plan.placeVisit(a, 1, 2))
        assertNull(plan.placeVisit(a.copy(spotId = "other"), 0, 1))
        assertNull(plan.day(1, listOf(a.copy(id = "other"))).placeVisit(a, 1, 0))
        assertTrue(f.calls.isEmpty())
    }

    @Test fun denseDayDoesNotNeedAFreeSlotOrMinute() = runTest {
        val stops = List(100) { n -> a.copy(id = "id$n", spotId = "spot$n", position = n, arriveTime = "09:00", note = "note$n") }
        val full = source.copy(itinerary = source.itinerary.copy(stops = 100), stops = stops)
        f.base.plan = full
        val next = assertNotNull(full.schedule().placeVisit(stops.last(), 0, 0))
        val saved = assertIs<CatalogResult.Ready<OwnedItineraryDetail>>(editor().revise(full, next)).value
        assertEquals(listOf("PUT"), f.calls.toList())
        assertEquals(listOf(stops.last()) + stops.dropLast(1), saved.stops.map { moved -> moved.copy(position = moved.id.drop(2).toInt()) })
    }

    @Test fun noMoveLeavesSparsePositionsAlone() = runTest {
        val sparse = source.copy(stops = source.stops.map { it.copy(position = it.position + 5) })
        f.base.plan = sparse
        val plan = assertNotNull(sparse.schedule().placeVisit(sparse.stops.first().copy(tips = "Info"), 0, 0))
        assertIs<CatalogResult.Ready<*>>(editor().revise(sparse, plan))
        assertEquals(listOf("PATCH"), f.calls.toList())
        assertEquals(5, f.base.plan.stops.first().position)
    }

    @Test fun changedSourceAndConflictingPutDoNotPatch() = runTest {
        val plan = draft(1, 1, a.copy(note = "changed"))
        f.base.plan = source.copy(stops = source.stops.reversed())
        assertEquals(409, assertIs<CatalogResult.HttpError>(editor().revise(source, plan)).status)
        assertTrue(f.calls.isEmpty())
        f.base.plan = source
        f.putFailure = CatalogResult.HttpError(409)
        assertEquals(409, assertIs<CatalogResult.HttpError>(editor().revise(source, plan)).status)
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    @Test fun inconsistentConfirmationNeverWritesIntoAnotherSlot() = runTest {
        f.afterPut = { it.copy(stops = it.stops.map { visit -> visit.copy(position = visit.position + 1) }) }
        assertEquals(409, assertIs<CatalogResult.HttpError>(editor().revise(source, draft(2, 0, a.copy(note = "new")))).status)
        assertEquals(listOf("PUT"), f.calls.toList())
    }

    @Test fun patchFailureAfterReorderDoesNotReplayOrUndoTheMove() = runTest {
        f.patchFailure = CatalogResult.NetworkError
        assertEquals(CatalogResult.NetworkError, editor().revise(source, draft(2, 0, a.copy(note = "new"))))
        assertEquals(listOf("PUT", "PATCH"), f.calls.toList())
        assertEquals(a.copy(day = 2), f.base.plan.stops[1])
    }

    @Test fun staleOwnerAndCancellationPreventTheNextWrite() = runTest {
        val plan = draft(2, 0, a.copy(note = "new"))
        assertFailsWith<CancellationException> { editor().revise(source, plan, f.runtime.identity.generation + 1) }
        assertTrue(f.calls.isEmpty())
        f.afterPut = { throw CancellationException() }
        assertFailsWith<CancellationException> { editor().revise(source, plan) }
        assertEquals(listOf("PUT"), f.calls.toList())
    }
}
